"""Owner-approved Coop jobs for a locally authenticated Android Runner.

The API is separate from the PWA session. No shop credentials, web content,
arbitrary commands, order placement or automated retries cross this boundary.
"""
import hashlib
import re
import secrets
from datetime import timedelta
from uuid import uuid4

from flask import Blueprint, abort, current_app, g, jsonify, render_template, request
from flask_login import current_user
from sqlalchemy import select

from .assortment import lock_household, version_matches
from .extensions import csrf, db
from .models import PurchasePlan, RunnerDevice, RunnerJob, User, utcnow
from .planning import coop_preview
from .services import Conflict, membership_for
from .shops import coop_product_id
from .views import household_required

runner_ui = Blueprint('runner_ui', __name__)
runner_api = Blueprint('runner_api', __name__, url_prefix='/api/runner/v1')
csrf.exempt(runner_api)

TOKEN = re.compile(r'jr1_[A-Za-z0-9_-]{43}\Z')
JOB_ID = re.compile(r'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\Z')
SKU = re.compile(r'\d{7}\Z', re.ASCII)
PACK = re.compile(r'[1-9]\d{0,4} (?:g|kg|l|ml|cl)\Z', re.ASCII)
MAX_PRODUCTS = 12
MAX_PER_PRODUCT = 8
MAX_TOTAL = 30
CAPABILITY_HEADER = 'X-James-Runner-Capability'
CAPABILITY = 'expanded-cart-v1'
ACTIVE = ('queued', 'running', 'stopped')
RUNNER_ACTIVE = ('RUNNER_QUEUED', 'RUNNER_RUNNING', 'RUNNER_STOPPED')
STATUS = {'queued':'Wartet auf Tablet', 'running':'In Bearbeitung / Ergebnis offen',
          'verified':'Zielmengen auf Produktseiten bestätigt', 'stopped':'Gestoppt – Warenkorb prüfen',
          'cancelled':'Verworfen', 'reviewed':'Manuell geprüft und beendet'}


def permitted(household_id):
    return (current_app.config.get('ANDROID_RUNNER_ENABLED') and
            str(current_app.config.get('ANDROID_RUNNER_HOUSEHOLD_ID')) == str(household_id))


@runner_ui.app_context_processor
def runner_link():
    member = getattr(g, 'membership', None)
    return {'runner_available': bool(member and member.role == 'owner' and permitted(member.household_id))}


def owner():
    if not permitted(g.household.id):
        abort(404)
    if g.membership.role != 'owner':
        abort(403)


def digest(token):
    return hashlib.sha256(token.encode('ascii')).hexdigest()


def valid_device(device):
    if not device or device.revoked_at or not permitted(device.household_id):
        return False
    user = db.session.get(User, device.user_id, populate_existing=True)
    member = membership_for(device.user_id)
    return bool(user and user.active and user.auth_version == device.auth_version and
                member and member.household_id == device.household_id and member.role == 'owner')


def device_for(home):
    return db.session.scalar(select(RunnerDevice).where(RunnerDevice.household_id == home,
        RunnerDevice.revoked_at.is_(None)).order_by(RunnerDevice.id.desc()).limit(1))


def pending(home):
    return db.session.scalar(select(RunnerJob).where(RunnerJob.household_id == home,
                                          RunnerJob.state.in_(ACTIVE)))


def plan_for(home, plan_id):
    return db.session.scalar(select(PurchasePlan).where(PurchasePlan.id == plan_id,
        PurchasePlan.household_id == home).execution_options(populate_existing=True))


def targets_for(plan):
    preview = coop_preview(plan, max_lines=MAX_PRODUCTS)
    if not preview['ready']:
        raise Conflict(' '.join(preview['problems']))
    targets = []
    for item in preview['targets']:
        sku, name, pack, url, n = (item[k] for k in ('sku','product','package','url','quantity'))
        if (not isinstance(sku,str) or not SKU.fullmatch(sku) or
            not isinstance(name,str) or not 1 <= len(name) <= 160 or name != name.strip() or
            any(ord(c) < 32 for c in name) or not isinstance(pack,str) or not PACK.fullmatch(pack) or
            not isinstance(url,str) or len(url) > 500 or not url.startswith('https://www.coop.ch/de/') or
            coop_product_id(url) != sku or type(n) is not int or not 1 <= n <= MAX_PER_PRODUCT):
            raise Conflict('Für den Android-Test bitte einen eindeutigen deutschen Coop-Produktlink, '
                           'den exakten Produkttitel und eine Packung wie 500 g, 1 kg oder 1 l speichern. '
                           f'Erlaubt sind höchstens {MAX_PER_PRODUCT} Packungen pro Produkt.')
        targets.append({'sku':sku,'name':name,'pack':pack,'url':url,'quantity':n})
    if not 1 <= len(targets) <= MAX_PRODUCTS or sum(t['quantity'] for t in targets) > MAX_TOTAL:
        raise Conflict(f'Der Runner ist auf {MAX_PRODUCTS} Produkte und {MAX_TOTAL} Packungen begrenzt.')
    if len({t['sku'] for t in targets}) != len(targets):
        raise Conflict('Dieselbe Coop-Artikelnummer ist mehrfach vorhanden.')
    return targets


def needs_expanded_runner(targets):
    return (len(targets) > 3 or any(t['quantity'] > 3 for t in targets) or
            sum(t['quantity'] for t in targets) > 6)


def supports_job(job):
    return not needs_expanded_runner(job.targets) or request.headers.get(CAPABILITY_HEADER) == CAPABILITY


def payload(job):
    return {'protocol':1, 'id':job.id, 'shop':'coop', 'targets':job.targets,
            'expires_at':job.expires_at.isoformat(timespec='seconds')+'Z'}


def private(response):
    response.headers['Cache-Control'] = 'no-store'
    response.headers['Referrer-Policy'] = 'no-referrer'
    return response


runner_ui.after_request(private)
runner_api.after_request(private)


@runner_ui.route('/runner', methods=['GET','POST'])
@household_required
def index():
    owner()
    token, error = None, None
    home = g.household.id
    if request.method == 'POST':
        lock_household(home)
        device = device_for(home)
        action = request.form.get('action')
        try:
            if action == 'issue':
                if device or pending(home):
                    raise Conflict('Bitte die bisherige Geräteverbindung widerrufen und offene Aufträge prüfen.')
                token = 'jr1_' + secrets.token_urlsafe(32)
                db.session.add(RunnerDevice(household_id=home, user_id=current_user.id,
                    auth_version=current_user.auth_version, token_digest=digest(token)))
            elif action == 'revoke':
                if not device or request.form.get('device_id',type=int) != device.id:
                    raise Conflict('Die Geräteverbindung hat sich geändert. Bitte neu laden.')
                device.revoked_at = utcnow()
            elif action in ('cancel','review'):
                jid = request.form.get('job_id','')
                job = db.session.scalar(select(RunnerJob).where(RunnerJob.id==jid,
                                                               RunnerJob.household_id==home))
                if not job or request.form.get('confirmed')!='yes':
                    raise Conflict('Bitte den konkreten Auftrag und den Warenkorbzustand bestätigen.')
                if action == 'cancel' and job.state == 'queued':
                    job.state = 'cancelled'
                    job.finished_at = utcnow()
                    job.plan.cart_state = 'RUNNER_CANCELLED'
                elif action == 'review' and job.state in ('running','stopped'):
                    # Explicitly acknowledge possible partial effects. Never requeue.
                    job.state = 'reviewed'
                    job.reviewed_at = utcnow()
                    job.plan.cart_state = 'RUNNER_REVIEWED'
                else:
                    raise Conflict('Diese Statusänderung ist nicht möglich.')
            else:
                raise Conflict('Unbekannte Aktion.')
            db.session.commit()
        except ValueError as exc:
            db.session.rollback()
            token = None
            error = str(exc)
    return render_template('runner.html', device=device_for(home), token=token,
        error=error, jobs=db.session.scalars(select(RunnerJob).where(RunnerJob.household_id==home)
                                            .order_by(RunnerJob.created_at.desc()).limit(20)).all(),
        statuses=STATUS, origin=current_app.config['PUBLIC_BASE_URL'].rstrip('/')), 409 if error else 200


@runner_ui.route('/runner/plan/<int:plan_id>', methods=['GET','POST'])
@household_required
def prepare(plan_id):
    owner()
    home = g.household.id
    if request.method == 'POST':
        lock_household(home)
    plan = plan_for(home,plan_id)
    if not plan:
        abort(404)
    error, targets = None, []
    try:
        targets = targets_for(plan)
        if request.method == 'POST':
            version_matches(plan, request.form.get('version'))
            if request.form.get('consent') != 'yes':
                raise Conflict('Bitte die exakten Zielmengen bestätigen.')
            device = device_for(home)
            if not valid_device(device):
                raise Conflict('Verbinde zuerst den James Runner.')
            if (plan.cart_state is not None or pending(home) or
                db.session.scalar(select(PurchasePlan.id).where(PurchasePlan.household_id==home,
                   PurchasePlan.cart_state.in_(('queued','running'))).limit(1))):
                raise Conflict('Ein Warenkorbauftrag besteht bereits. Bitte zuerst das Ergebnis prüfen.')
            job = RunnerJob(id=str(uuid4()), household_id=home, device_id=device.id, plan_id=plan.id,
                           targets=targets, state='queued', expires_at=utcnow()+timedelta(minutes=30))
            db.session.add(job)
            plan.cart_state = 'RUNNER_QUEUED'
            plan.cart_requested_at = utcnow()
            plan.cart_actions = 0
            db.session.commit()
    except ValueError as exc:
        db.session.rollback()
        error = str(exc)
    job = db.session.scalar(select(RunnerJob).where(RunnerJob.plan_id==plan.id))
    return render_template('runner_plan.html', plan=plan, targets=targets, job=job,
                           statuses=STATUS, error=error), 409 if error else 200


def err(code,status):
    return jsonify(error=code),status


@runner_api.before_request
def authenticate():
    if not current_app.config.get('ANDROID_RUNNER_ENABLED'):
        return err('DISABLED',404)
    header = request.headers.get('Authorization','')
    if not header.startswith('Bearer ') or not TOKEN.fullmatch(header[7:]):
        return err('UNAUTHORIZED',401)
    device = db.session.scalar(select(RunnerDevice).where(RunnerDevice.token_digest==digest(header[7:])))
    if not valid_device(device):
        return err('UNAUTHORIZED',401)
    g.runner_device = device


def lock_device():
    device = g.runner_device
    lock_household(device.household_id)
    db.session.refresh(device)
    return valid_device(device)


def job_for(job_id):
    if not JOB_ID.fullmatch(job_id):
        return None
    device = g.runner_device
    return db.session.scalar(select(RunnerJob).where(RunnerJob.id==job_id,
        RunnerJob.household_id==device.household_id, RunnerJob.device_id==device.id)
        .execution_options(populate_existing=True))


@runner_api.get('/device')
def check_device():
    return jsonify(protocol=1, device='Küchentablet')


@runner_api.get('/next')
def next_job():
    device = g.runner_device
    job = pending(device.household_id)
    if not job:
        return jsonify(protocol=1,job=None,state='idle')
    if job.device_id != device.id or job.state != 'queued':
        return jsonify(protocol=1,job=None,state='review_required')
    if job.expires_at <= utcnow():
        return jsonify(protocol=1,job=None,state='expired')
    if not supports_job(job):
        return jsonify(protocol=1,job=None,state='update_required')
    return jsonify(protocol=1,job=payload(job),state='queued')


@runner_api.post('/jobs/<job_id>/claim')
def claim(job_id):
    if not lock_device():
        return err('UNAUTHORIZED',401)
    data = request.get_json(silent=True)
    if data != {'protocol':1} or type(data['protocol']) is not int:
        return err('INVALID_REQUEST',400)
    job = job_for(job_id)
    if not job:
        return err('NOT_FOUND',404)
    if job.state != 'queued' or job.expires_at <= utcnow() or job.plan.cart_state != 'RUNNER_QUEUED':
        return err('NOT_CLAIMABLE',409)
    if not supports_job(job):
        return err('RUNNER_UPDATE_REQUIRED',409)
    try:
        if targets_for(job.plan) != job.targets:
            raise Conflict('Geänderte Produktzuordnung.')
    except ValueError:
        return err('PLAN_CHANGED',409)
    if db.session.scalar(select(PurchasePlan.id).where(PurchasePlan.household_id==job.household_id,
                     PurchasePlan.cart_state.in_(('queued','running'))).limit(1)):
        return err('BROWSER_JOB_ACTIVE',409)
    job.state = 'running'
    job.claimed_at = utcnow()
    job.plan.cart_state = 'RUNNER_RUNNING'
    db.session.commit()
    return jsonify(payload(job))


def check_result(job, data):
    if not isinstance(data,dict) or set(data) != {'protocol','status','attempts','code','quantities'} or type(data['protocol']) is not int or data['protocol'] != 1:
        return False
    status, n, code, quantities = (data[k] for k in ('status','attempts','code','quantities'))
    if type(n) is not int or not 0 <= n <= sum(t['quantity'] for t in job.targets):
        return False
    if not isinstance(code,str) or not re.fullmatch(r'[A-Z0-9_]{1,80}',code):
        return False
    if status == 'verified':
        expected = [{'sku':t['sku'],'quantity':t['quantity']} for t in job.targets]
        return (code == 'AUTO_PRODUCT_QUANTITIES_VERIFIED' and quantities == expected and
                all(type(q.get('quantity')) is int for q in quantities))
    return status == 'stopped' and quantities == [] and code != 'AUTO_PRODUCT_QUANTITIES_VERIFIED'


@runner_api.post('/jobs/<job_id>/result')
def result(job_id):
    if not lock_device():
        return err('UNAUTHORIZED',401)
    job = job_for(job_id)
    if not job:
        return err('NOT_FOUND',404)
    data = request.get_json(silent=True)
    if not check_result(job,data):
        return err('INVALID_RESULT',400)
    if job.result == data and job.state in ('verified','stopped','reviewed'):
        return jsonify(accepted=True)
    if job.state != 'running' or job.plan.cart_state != 'RUNNER_RUNNING':
        return err('NOT_RUNNING',409)
    job.result = data
    job.state = data['status']
    job.finished_at = utcnow()
    job.plan.cart_state = 'RUNNER_VERIFIED' if job.state=='verified' else 'RUNNER_STOPPED'
    job.plan.cart_actions = data['attempts']
    db.session.commit()
    return jsonify(accepted=True)
