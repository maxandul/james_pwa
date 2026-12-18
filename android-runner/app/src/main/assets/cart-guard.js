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
    const candidates = Array.from(document.querySelectorAll('[data-product-basic-info][data-productid]'));
    const exactRoots = candidates.filter(el => el.getAttribute('data-productid') === p.sku);
    const productHeadings = parent => all(parent, 'h1,h2,[role="heading"]')
      .filter(e => norm(e.innerText) === p.name);
    // A real tablet probe found the exact SKU container with CSS display:contents:
    // the container generates no layout box, but its descendants are rendered.
    // Make this exception ONLY for the exact product scope, not for any control.
    // A visible exact heading supplies evidence that the structural scope is
    // rendered; the existing unique-heading, pack and control checks still apply.
    const roots = exactRoots.filter(el => visible(el) ||
      (el.isConnected && getComputedStyle(el).display === 'contents' &&
        productHeadings(el).length > 0));
    if (roots.length !== 1) {
      // Diagnose the tablet's actual DOM without accepting a weaker identity
      // or returning any element text, attributes, HTML or account information.
      const cap = n => Math.min(n, 99);
      const exactIdCount = attribute => Array.from(document.querySelectorAll('[' + attribute + ']'))
        .filter(e => e.getAttribute(attribute) === p.sku).length;
      const exactHeadingCount = parent => productHeadings(parent).length;
      const diagnostic = [
        'R='+cap(candidates.length), 'E='+cap(exactRoots.length), 'V='+cap(exactRoots.filter(visible).length),
        'I='+cap(exactIdCount('data-productid')), 'J='+cap(exactIdCount('data-product-id')),
        'B='+cap(document.querySelectorAll('[data-product-basic-info]').length),
        'H='+cap(exactHeadingCount(document)),
        'A='+cap(all(document, 'button[data-cs-override-id]')
          .filter(e => e.getAttribute('data-cs-override-id') === 'add-to-basket-' + p.sku).length),
        'D='+cap(exactRoots.filter(e => getComputedStyle(e).display === 'contents').length),
        'Z='+cap(exactRoots.filter(e => {const r=e.getBoundingClientRect();return !(r.width>0&&r.height>0);}).length),
        'K='+cap(exactRoots.filter(e => exactHeadingCount(e) > 0).length)
      ].join(',');
      return {ok:false, code:'PRODUCT_SCOPE_UNKNOWN', diagnostic};
    }
    const root = roots[0];
    const headings = productHeadings(root);
    if (headings.length !== 1) return fail('PRODUCT_NAME_NOT_EXACT');
    const parts = p.pack.split(' ');
    if (parts.length !== 2 || !/^\d+$/.test(parts[0]) || !/^(g|kg|l|ml|cl)$/.test(parts[1])) return fail('INVALID_PACK');
    const pattern = new RegExp('(^|[^0-9.,])' + parts[0] + '\\s*' + parts[1] + '(?![\\w])', 'i');
    const packVisible = all(root, 'span,p,div,dd,dt,strong,small,li').some(el => {
      const text = norm(el.innerText);
      return text.length <= 60 && pattern.test(text);
    });
    if (!packVisible) return fail('PACK_NOT_VISIBLE');

    const buttons = all(root, 'button');
    const adds = buttons.filter(e => e.getAttribute('data-add-to-basket') !== null
      && e.getAttribute('data-testauto') === 'productbasket'
      && e.getAttribute('data-cs-override-id') === 'add-to-basket-' + p.sku
      && labels(e).some(s => /^(?:In den Warenkorb|Produkt in den Warenkorb legen)$/i.test(s)));
    const fields = all(root, 'input,[role="spinbutton"]');
    const cartLabel = /^(?:Anzahl|Menge|Stückzahl) im Warenkorb(?:\s*:\s*([1-9]\d{0,2}))?$/i;
    const inputs = fields.filter(e => labels(e).some(x => cartLabel.test(x)));
    const widgets = fields.filter(e => inputs.includes(e) || e.getAttribute('role') === 'spinbutton' ||
      e.getAttribute('type') === 'number' || /^(numeric|decimal)$/i.test(norm(e.getAttribute('inputmode'))) ||
      /^\d+$/.test(String(e.value)));

    // Only fixed, shop-specific semantic patterns; never guess from arbitrary button position.
    const semantic = e => ['data-testauto','data-testid','data-cs-override-id','id','class']
      .map(k => norm(e.getAttribute(k)).replace(/([a-z])([A-Z])/g,'$1 $2').toLowerCase()).join(' ');
    const cartMarker = e => /(?:basket|cart|warenkorb)/i.test(semantic(e)) ||
      labels(e).some(x => /(?:^|\s)(?:Warenkorb|im Warenkorb)(?:\b|[.:])/i.test(x));
    const hasQuantityMarker = e => /(?:quantity|qty|amount|count|stepper|basket|cart|warenkorb|menge|anzahl)/i.test(semantic(e));
    const forbidden = e => labels(e).some(x => /(?:kasse|checkout|bestellen|zahlung|bezahlen)/i.test(x)) ||
      /(?:checkout|payment|placeorder|place-order)/i.test(semantic(e));
    const plusLabel = /^(?:(?:Menge|Anzahl|Stückzahl)(?: um 1)? erhöhen|\+)$/i;
    const minusLabel = /^(?:(?:Menge|Anzahl|Stückzahl)(?: um 1)? (?:verringern|reduzieren|senken|verkleinern)|(?:Produkt |Artikel )?(?:aus (?:dem )?)Warenkorb entfernen|Entfernen|[-−–])$/i;
    const strongPlus = e => labels(e).some(x => plusLabel.test(x) && x !== '+');
    const strongMinus = e => labels(e).some(x => minusLabel.test(x) && !/^(?:Entfernen|[-−–])$/i.test(x));
    const plus = e => !forbidden(e) && (labels(e).some(x => plusLabel.test(x)) ||
      (hasQuantityMarker(e) && /(?:^|[\s_-])(?:increment|increase|plus)(?:$|[\s_-])/.test(semantic(e))));
    const minus = e => !forbidden(e) && (labels(e).some(x => minusLabel.test(x)) ||
      (hasQuantityMarker(e) && /(?:^|[\s_-])(?:decrement|decrease|minus|remove)(?:$|[\s_-])/.test(semantic(e))));
    const pluses = buttons.filter(plus);
    const minuses = buttons.filter(minus);
    // Reject alternate visible add controls as well; a quantity selector before adding
    // to the basket is not proof that a product is already in the basket.
    const otherAdds = buttons.filter(e => !adds.includes(e) && (
      labels(e).some(x => /^(?:In den Warenkorb|Produkt in den Warenkorb legen|Zum Warenkorb hinzufügen)$/i.test(x)) ||
      (e.getAttribute('data-add-to-basket') !== null && !plus(e)) ||
      /(?:^|[\s_-])add-to-basket(?:$|[\s_-])/.test(semantic(e)) && !plus(e)));
    const amount = input => {
      const aria = input.getAttribute('aria-valuenow'), native = input.tagName === 'INPUT';
      const value = native ? String(input.value) : String(aria);
      if (!/^[1-9]\d{0,2}$/.test(value)) return {code:'QUANTITY_VALUE_INVALID'};
      if (native && aria !== null && aria !== value) return {code:'QUANTITY_VALUE_CONFLICT'};
      if (labels(input).map(x=>x.match(cartLabel)).filter(Boolean).some(m=>m[1] && m[1]!==value))
        return {code:'QUANTITY_VALUE_CONFLICT'};
      return {quantity:Number(value)};
    };

    // A reloaded product can expose an unlabelled numeric input. Accept it only
    // inside a small, unique +/- control with explicit cart or quantity evidence,
    // not somewhere else in the product page. Never click the minus/remove control.
    let localPair = null, localButtons = 0, localCart = false, localStrong = false, localForbidden = false;
    if (widgets.length === 1) {
      const input = widgets[0];
      for (let parent = input.parentElement, depth = 0;
          parent && parent !== root && depth < 4; parent = parent.parentElement, depth++) {
        const nearby = buttons.filter(e => parent.contains(e));
        localButtons = Math.max(localButtons,nearby.length);
        if (nearby.some(forbidden)) { localForbidden = true; break; }
        const inc = nearby.filter(plus), dec = nearby.filter(minus);
        if (nearby.length !== 2 || inc.length !== 1 || dec.length !== 1 || inc[0] === dec[0]) continue;
        // Checkout and other action buttons are excluded. Require either an
        // explicit cart marker on this compact widget or the exact paired
        // quantity labels used by a quantity stepper (not bare glyphs).
        const marked = [input,parent,inc[0],dec[0]].some(cartMarker);
        const strong = strongPlus(inc[0]) && strongMinus(dec[0]);
        localCart = marked; localStrong = strong;
        if (marked || strong) localPair = inc[0];
        break;
      }
    }
    const capped = n => Math.min(n,99);
    // Export only bounded counters/booleans for this exact product, no raw
    // labels, HTML, selectors, passwords, account data or other cart contents.
    const diag = () => [
      'W='+capped(widgets.length), 'L='+capped(inputs.length), 'A='+capped(adds.length),
      'O='+capped(otherAdds.length), 'P='+capped(pluses.length), 'M='+capped(minuses.length),
      'B='+capped(localButtons), 'C='+Number(localCart), 'S='+Number(localStrong),
      'F='+Number(localForbidden), 'V='+capped(widgets.filter(w=>amount(w).quantity!==undefined).length)
    ].join(',');
    const bad = code => ({ok:false,code,diagnostic:diag()});
    let quantity, button, readCode;
    if (inputs.length > 1) return bad('QUANTITY_MULTIPLE_WIDGETS');
    if (adds.length > 1) return bad('QUANTITY_MULTIPLE_ADD_CONTROLS');
    if (inputs.length === 1) {
      if (adds.length !== 0 || otherAdds.length !== 0) return bad('QUANTITY_ADD_CONFLICT');
      const got = amount(inputs[0]);
      if (got.code) return bad(got.code);
      quantity = got.quantity;
      readCode = 'READ_CART_INPUT';
      if (pluses.length === 1 && enabled(pluses[0])) button = pluses[0];
    } else if (adds.length === 1 && otherAdds.length === 0 && pluses.length === 0 && minuses.length === 0 &&
      enabled(adds[0]) && widgets.length === 0) {
      // No quantity is interpreted as zero ONLY with the identified primary add control.
      quantity = 0; button = adds[0]; readCode = 'READ_ZERO_ADD_PRESENT';
    } else if (widgets.length === 1 && adds.length === 0 && otherAdds.length === 0 &&
        localPair && !localForbidden && pluses.length === 1 && minuses.length === 1) {
      const got = amount(widgets[0]);
      if (got.code) return bad(got.code);
      quantity = got.quantity;
      readCode = 'READ_CART_STEPPER';
      if (enabled(localPair)) button = localPair;
    } else {
      if (widgets.length > 0) return bad('QUANTITY_WIDGET_LABEL_UNKNOWN');
      if (pluses.length > 0) return bad('QUANTITY_PLUS_WITHOUT_WIDGET');
      if (adds.length === 1) return bad('QUANTITY_ADD_DISABLED');
      return bad('QUANTITY_WIDGET_MISSING');
    }

    if (mode === 'read') return success(readCode, quantity);
    if (mode !== 'click') return fail('INVALID_MODE');
    if (!Number.isInteger(p.before) || p.before < 0 || p.before >= p.target || quantity !== p.before)
      return fail('PRECONDITION_CHANGED');
    if (!button || !enabled(button)) return bad('ADD_CONTROL_UNKNOWN');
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
