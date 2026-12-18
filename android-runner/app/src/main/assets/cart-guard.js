// Bundled, deterministic Coop UI adapter. No credentials, API calls or remote scripts.
(function(p, mode) {
  'use strict';
  const fail = code => ({ok:false, code});
  const success = (code, quantity) => ({ok:true, code, quantity});
  try {
    if (!/^\d{7}$/.test(p.sku) || !Number.isInteger(p.target) || p.target < 1 || p.target > 6)
      return fail('INVALID_JOB');
    const u = new URL(location.href);
    if (u.protocol !== 'https:' || !['coop.ch', 'www.coop.ch'].includes(u.hostname)
      || (u.port && u.port !== '443') || u.username || u.password
      || !u.pathname.replace(/\/$/, '').endsWith('/p/' + p.sku)
      || u.search || u.hash) return fail('URL_NOT_EXACT');
    if (document.readyState !== 'complete') return fail('PAGE_NOT_READY');

    const norm = x => String(x || '').replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim();
    const visible = el => {
      if (!el || !el.isConnected) return false;
      const r = el.getBoundingClientRect();
      if (!(r.width > 0 && r.height > 0)) return false;
      for (let a = el; a && a.nodeType === 1; a = a.parentElement) {
        const style = getComputedStyle(a);
        if (style.display === 'none' || style.visibility !== 'visible'
          || Number(style.opacity) === 0 || a.hidden || a.getAttribute('aria-hidden') === 'true') return false;
      }
      return true;
    };
    const all = (parent, selector) => Array.from(parent.querySelectorAll(selector)).filter(visible);
    const labels = el => {
      const referenced = norm(el.getAttribute('aria-labelledby')).split(' ').filter(Boolean)
        .map(id => document.getElementById(id)).filter(Boolean).map(n => norm(n.innerText)).join(' ');
      const linked = Array.from(el.labels || []).map(n => norm(n.innerText)).join(' ');
      return [el.getAttribute('aria-label'), referenced, linked, el.getAttribute('title'), el.innerText].map(norm);
    };
    const enabled = el => !el.disabled && el.getAttribute('aria-disabled') !== 'true';

    // Public Coop product page observation: logged-out cart points to /de/login/popup.
    // A valid cart control avoids treating a signed-out, optimistic product UI as a cart.
    const baskets = all(document, '[data-testauto="basket"]')
      .filter(e => labels(e).some(s => /^Warenkorb(?:\b|[.:])/i.test(s)));
    if (baskets.length !== 1) return fail('CART_HEADER_UNKNOWN');
    const href = baskets[0].getAttribute('href') || '';
    if (/\/(?:login|oauth2|signin|anmelden)(?:[/?#]|$)/i.test(href)) return fail('ACCOUNT_NOT_VERIFIED');
    if (all(document, 'a[href]').some(e => {
      const h = e.getAttribute('href') || '';
      return /\/login\/popup(?:[/?#]|$)/i.test(h) && labels(e).some(s => /(?:^|\s)Anmelden(?:\s|$)/i.test(s));
    })) return fail('ACCOUNT_NOT_VERIFIED');
    if (all(document, '[role="dialog"],[aria-modal="true"]').length) return fail('DIALOG_VISIBLE');

    // Primary product container and primary heading, never recommendations.
    const roots = all(document, '[data-product-basic-info][data-productid]')
      .filter(el => el.getAttribute('data-productid') === p.sku);
    if (roots.length !== 1) return fail('PRODUCT_SCOPE_UNKNOWN');
    const root = roots[0];
    const headings = all(root, 'h1,h2,[role="heading"]').filter(e => norm(e.innerText) === p.name);
    if (headings.length !== 1) return fail('PRODUCT_NAME_NOT_EXACT');
    const parts = p.pack.split(' ');
    if (parts.length !== 2 || !/^\d+$/.test(parts[0]) || !/^(g|kg|l)$/.test(parts[1])) return fail('INVALID_PACK');
    const pattern = new RegExp('(^|[^0-9.,])' + parts[0] + '\\s*' + parts[1] + '(?![\\w])', 'i');
    const packVisible = all(root, 'span,p,div,dd,dt,strong,small,li').some(el => {
      const text = norm(el.innerText);
      return text.length <= 60 && pattern.test(text);
    });
    if (!packVisible) return fail('PACK_NOT_VISIBLE');

    const adds = all(root, 'button[data-add-to-basket][data-testauto="productbasket"]')
      .filter(e => e.getAttribute('data-cs-override-id') === 'add-to-basket-' + p.sku &&
        labels(e).some(s => /^(?:In den Warenkorb|Produkt in den Warenkorb legen)$/i.test(s)));
    const fields = all(root, 'input,[role="spinbutton"]');
    const inputs = fields.filter(e => labels(e).some(x => /^Anzahl im Warenkorb$/i.test(x)));
    const widgets = fields.filter(e => inputs.includes(e) || e.getAttribute('role') === 'spinbutton' ||
      e.getAttribute('type') === 'number' || /^(numeric|decimal)$/i.test(norm(e.getAttribute('inputmode'))) ||
      /^\d+$/.test(String(e.value)));
    const pluses = all(root, 'button').filter(e =>
      labels(e).some(x => /^(?:Menge um 1 erhöhen|Menge erhöhen|Anzahl erhöhen|\+)$/i.test(x)) &&
      !labels(e).some(x => /(?:kasse|checkout|bestellen|zahlung|bezahlen)/i.test(x)));

    let quantity, button;
    if (inputs.length > 1) return fail('QUANTITY_MULTIPLE_WIDGETS');
    if (adds.length > 1) return fail('QUANTITY_MULTIPLE_ADD_CONTROLS');
    if (inputs.length === 1) {
      if (adds.length !== 0) return fail('QUANTITY_ADD_CONFLICT');
      const input = inputs[0], aria = input.getAttribute('aria-valuenow');
      const native = input.tagName === 'INPUT';
      const value = native ? String(input.value) : String(aria);
      if (!/^[1-9]\d{0,2}$/.test(value)) return fail('QUANTITY_VALUE_INVALID');
      if (native && aria !== null && aria !== value) return fail('QUANTITY_VALUE_CONFLICT');
      quantity = Number(value);
      if (pluses.length === 1 && enabled(pluses[0])) button = pluses[0];
    } else if (adds.length === 1 && pluses.length === 0 && enabled(adds[0]) && widgets.length === 0) {
      // No quantity is interpreted as zero ONLY with the identified primary add control,
      // with no other visible quantity-shaped widget or conflicting add/increment control.
      quantity = 0; button = adds[0];
    } else {
      if (widgets.length > 0) return fail('QUANTITY_WIDGET_LABEL_UNKNOWN');
      if (pluses.length > 0) return fail('QUANTITY_PLUS_WITHOUT_WIDGET');
      if (adds.length === 1) return fail('QUANTITY_ADD_DISABLED');
      return fail('QUANTITY_WIDGET_MISSING');
    }

    if (mode === 'read') return success(quantity === 0 ? 'READ_ZERO_ADD_PRESENT' : 'READ_CART_INPUT', quantity);
    if (mode !== 'click') return fail('INVALID_MODE');
    if (!Number.isInteger(p.before) || p.before < 0 || p.before >= p.target || quantity !== p.before)
      return fail('PRECONDITION_CHANGED');
    if (!button || !enabled(button)) return fail('ADD_CONTROL_UNKNOWN');
    // In one evaluation, re-check product, current count, unique control, visibility and obstruction,
    // then dispatch exactly one click. Native code writes the attempt before calling this script.
    button.scrollIntoView({block:'center', inline:'center', behavior:'instant'});
    const r = button.getBoundingClientRect();
    const top = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
    if (!(top === button || button.contains(top))) return fail('BUTTON_OBSCURED');
    button.style.outline = '4px solid #078F80';
    button.click();
    return success('CLICK_DISPATCHED', quantity);
  } catch (_) {
    return fail('DOM_CHECK_FAILED');
  }
})
