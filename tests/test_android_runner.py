import re
from datetime import timedelta
from uuid import uuid4

import pytest
from sqlalchemy import select

from james.android_runner import digest
from james.coop_pilot import prepare_pilot
from james.extensions import db
from james.models import PurchasePlan, RunnerDevice, RunnerJob, User, utcnow
from test_app import csrf, login, seed_item
from test_shop_browser_pwa import enabled, record  # fixture and synthetic browser only


@pytest.fixture
def setup(enabled, client):
    _,home,_=seed_item(enabled)
    record(enabled, shop_key='coop', state='idle', session_id=None, context_id='synthetic-test-only')
    enabled.config.update(ANDROID_RUNNER_ENABLED=True, ANDROID_RUNNER_HOUSEHOLD_ID=str(home))
    with enabled.app_context():
        plan,_=prepare_pilot(str(uuid4()),queue=False)
        db.session.commit()
        plan_id=plan.id
    enabled.config['SHOP_BROWSER_ENABLED']=False  # Runner does not use Browserbase.
    return enabled,client,home,plan_id


def issue(client):
    r=client.post('/runner',data={'csrf_token':csrf(client,'/runner'),'action':'issue'})
    assert r.status_code==200
    token=re.search(r'jr1_[A-Za-z0-9_-]{43}',r.text).group()
    return token,{'Authorization':'Bearer '+token}


def queue(setup):
    app,client,home,pid=setup
    path=f'/runner/plan/{pid}'
    with app.app_context():
        version=db.session.get(PurchasePlan,pid).version
    r=client.post(path,data={'csrf_token':csrf(client,path),'version':version,'consent':'yes'})
    assert r.status_code==200,r.text
    with app.app_context():
        job=db.session.scalar(select(RunnerJob).where(RunnerJob.plan_id==pid))
        assert job.state=='queued'
        return job.id


def test_owner_only_and_token_is_hash_only(setup):
    app,client,home,pid=setup
    assert client.get('/api/runner/v1/device').status_code==401
    assert client.post('/runner',data={'action':'issue'}).status_code==400
    token,headers=issue(client)
    with app.app_context():
        device=db.session.scalar(select(RunnerDevice))
        assert device.token_digest==digest(token) and token not in device.token_digest
    assert token not in client.get('/runner').text
    assert client.get('/api/runner/v1/device',headers=headers).status_code==200
    assert client.get('/api/runner/v1/device',headers=headers).headers['Cache-Control']=='no-store'
    member=app.test_client();login(member,'member@example.test')
    assert member.get('/runner').status_code==403
    other=app.test_client();login(other,'other@example.test')
    assert other.get('/runner').status_code==404


def test_dynamic_plan_claim_success_replay_and_no_purchase(setup):
    app,client,home,pid=setup
    _,headers=issue(client)
    jid=queue(setup)
    device=app.test_client()
    next_response=device.get('/api/runner/v1/next',headers=headers)
    data=next_response.json['job']
    assert data['id']==jid and data['shop']=='coop'
    assert {t['sku']:t['quantity'] for t in data['targets']}=={'3032108':2,'6492579':1,'3020051':1}
    assert all(set(t)=={'sku','name','pack','url','quantity'} for t in data['targets'])
    claim=f'/api/runner/v1/jobs/{jid}/claim'
    assert device.post(claim,headers=headers,json={'protocol':True}).status_code==400
    assert device.post(claim,headers=headers,json={'protocol':1}).json==data
    assert device.post(claim,headers=headers,json={'protocol':1}).status_code==409
    assert device.get('/api/runner/v1/next',headers=headers).json['state']=='review_required'
    result=f'/api/runner/v1/jobs/{jid}/result'
    receipt={'protocol':1,'status':'verified','attempts':4,'code':'AUTO_PRODUCT_QUANTITIES_VERIFIED',
             'quantities':[{'sku':t['sku'],'quantity':t['quantity']} for t in data['targets']]}
    assert device.post(result,headers=headers,json={**receipt,'quantities':[]}).status_code==400
    assert device.post(result,headers=headers,json=receipt).json['accepted']
    assert device.post(result,headers=headers,json=receipt).json['accepted']
    assert device.post(result,headers=headers,json={**receipt,'attempts':0}).status_code==409
    with app.app_context():
        plan=db.session.get(PurchasePlan,pid); job=db.session.get(RunnerJob,jid)
        assert plan.state=='draft' and plan.cart_state=='RUNNER_VERIFIED' and plan.cart_actions==4
        assert job.state=='verified' and job.result==receipt


def test_changed_plan_or_expired_job_cannot_be_claimed(setup):
    app,client,home,pid=setup
    _,headers=issue(client);jid=queue(setup)
    with app.app_context():
        job=db.session.get(RunnerJob,jid);job.expires_at=utcnow()-timedelta(seconds=1);db.session.commit()
    assert client.get('/api/runner/v1/next',headers=headers).json['state']=='expired'
    endpoint=f'/api/runner/v1/jobs/{jid}/claim'
    assert client.post(endpoint,headers=headers,json={'protocol':1}).status_code==409
    with app.app_context():
        job=db.session.get(RunnerJob,jid);job.expires_at=utcnow()+timedelta(minutes=10)
        plan=db.session.get(PurchasePlan,pid);plan.lines=[{**line,'reserved':0} for line in plan.lines];db.session.commit()
    assert client.post(endpoint,headers=headers,json={'protocol':1}).json['error']=='PLAN_CHANGED'


def test_stopped_job_requires_explicit_review_and_revocation_is_effective(setup):
    app,client,home,pid=setup
    _,headers=issue(client);jid=queue(setup)
    prefix=f'/api/runner/v1/jobs/{jid}'
    assert client.post(prefix+'/claim',headers=headers,json={'protocol':1}).status_code==200
    result={'protocol':1,'status':'stopped','attempts':1,'code':'USER_STOP','quantities':[]}
    assert client.post(prefix+'/result',headers=headers,json=result).status_code==200
    assert client.get('/api/runner/v1/next',headers=headers).json['state']=='review_required'
    assert client.post('/runner',data={'csrf_token':csrf(client,'/runner'),'action':'review','job_id':jid}).status_code==409
    assert client.post('/runner',data={'csrf_token':csrf(client,'/runner'),'action':'review','job_id':jid,'confirmed':'yes'}).status_code==200
    with app.app_context():
        job=db.session.get(RunnerJob,jid);device=db.session.scalar(select(RunnerDevice))
        assert job.state=='reviewed' and job.plan.state=='draft'
        did=device.id
    assert client.post('/runner',data={'csrf_token':csrf(client,'/runner'),'action':'revoke','device_id':did}).status_code==200
    assert client.get('/api/runner/v1/device',headers=headers).status_code==401


def test_auth_version_and_feature_switch(setup):
    app,client,home,pid=setup
    _,headers=issue(client)
    app.config['ANDROID_RUNNER_ENABLED']=False
    assert client.get('/api/runner/v1/device',headers=headers).status_code==404
    app.config['ANDROID_RUNNER_ENABLED']=True
    with app.app_context():
        device=db.session.scalar(select(RunnerDevice))
        user=db.session.get(User,device.user_id)
        user.auth_version+=1
        db.session.commit()
    assert client.get('/api/runner/v1/device',headers=headers).status_code==401


def expanded_preview(quantities):
    return {'ready':True,'problems':[], 'targets':[
        {'sku':str(3000000+i),'product':f'Testprodukt {i}','package':'500 g',
         'url':f'https://www.coop.ch/de/test/p/{3000000+i}','quantity':q}
        for i,q in enumerate(quantities)]}


def test_expanded_job_old_runner_cannot_claim(setup, monkeypatch):
    from james import android_runner as runner
    app,client,home,pid=setup
    _,headers=issue(client)
    def preview(plan, *, max_lines=3):
        assert max_lines == 12
        return expanded_preview([8,4,3,3,2,2,1,1,1,1,1,1])
    monkeypatch.setattr(runner,'coop_preview',preview)
    jid=queue(setup)
    endpoint=f'/api/runner/v1/jobs/{jid}'
    assert client.get('/api/runner/v1/next',headers=headers).json == {
        'protocol':1,'job':None,'state':'update_required'}
    assert client.post(endpoint+'/claim',headers=headers,json={'protocol':1}).json['error']=='RUNNER_UPDATE_REQUIRED'
    with app.app_context():
        assert db.session.get(RunnerJob,jid).state=='queued'
    modern={**headers,'X-James-Runner-Capability':'expanded-cart-v1'}
    job=client.get('/api/runner/v1/next',headers=modern).json['job']
    assert len(job['targets'])==12 and sum(t['quantity'] for t in job['targets'])==28
    assert client.post(endpoint+'/claim',headers=modern,json={'protocol':1}).json==job
    receipt={'protocol':1,'status':'verified','attempts':28,'code':'AUTO_PRODUCT_QUANTITIES_VERIFIED',
             'quantities':[{'sku':t['sku'],'quantity':t['quantity']} for t in job['targets']]}
    assert client.post(endpoint+'/result',headers=modern,json={**receipt,'attempts':29}).status_code==400
    assert client.post(endpoint+'/result',headers=modern,json=receipt).json['accepted']


@pytest.mark.parametrize('quantities',[[1]*13,[9],[8,8,8,8],[0],[True]])
def test_expanded_limits_remain_bounded(setup, monkeypatch, quantities):
    from james import android_runner as runner
    app,client,home,pid=setup
    monkeypatch.setattr(runner,'coop_preview',lambda plan,**kwargs:expanded_preview(quantities))
    _,headers=issue(client)
    path=f'/runner/plan/{pid}'
    with app.app_context():
        version=db.session.get(PurchasePlan,pid).version
    r=client.post(path,data={'csrf_token':csrf(client,path),'version':version,'consent':'yes'})
    assert r.status_code==409
    assert client.get('/api/runner/v1/next',headers=headers).json['state']=='idle'
