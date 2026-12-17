// Only the native app calls this local, bundled code. No remote script or bridge.
(function(p, mode, token) {
  'use strict';
  const result = (ok, code) => ({ok, code});
  try {
    const u = new URL(location.href);
    if (u.protocol !== 'https:' || !['coop.ch', 'www.coop.ch'].includes(u.hostname)
      || (u.port && u.port !== '443') || u.username || u.password
      || !u.pathname.replace(/\/$/, '').endsWith('/p/' + p.sku)
      || u.search || u.hash) return result(false, 'URL_NOT_EXACT');
    const normalize = x => String(x || '').replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim();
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
    const mains = Array.from(document.querySelectorAll('main,[role="main"]')).filter(visible);
    const scope = mains.length === 1 ? mains[0] : document;
    const headings = Array.from(scope.querySelectorAll('h1,h2,[role="heading"]'))
      .filter(el => visible(el) && normalize(el.innerText) === p.name);
    if (headings.length !== 1) return result(false, 'PRODUCT_NAME_NOT_EXACT');
    // Exact displayed pack as an element or part of a short text node. No 1500g/1.500g match.
    const parts = p.pack.split(' ');
    const packPattern = new RegExp('(^|[^0-9.,])' + parts[0] + '\\s*' + parts[1] + '(?![\\w])', 'i');
    const packVisible = Array.from(scope.querySelectorAll('span,p,div,dd,dt,strong,small,li'))
      .some(el => visible(el) && normalize(el.innerText).length <= 60 && packPattern.test(normalize(el.innerText)));
    if (!packVisible) return result(false, 'PACK_NOT_VISIBLE');

    const firstLabel = /^In den Warenkorb$/i;
    const plusLabel = /^(?:\+|Menge erhöhen|Anzahl erhöhen|Menge vergrössern|Produkt hinzufügen|Increase quantity|Add one more)$/i;
    const allowed = p.before === 0 ? firstLabel : plusLabel;
    const labels = el => [el.getAttribute('aria-label'), el.getAttribute('title'), el.innerText].map(normalize);
    const forbidden = /(?:kasse|checkout|bestellen|zahlung|bezahlen|buy now|place order)/i;
    // Reject a button in a recommendation/card belonging to another product.
    const belongsToHeading = el => {
      for (let a = el; a && a.nodeType === 1; a = a.parentElement) {
        if (a.contains(headings[0])) return true;
        const foreign = Array.from(a.querySelectorAll('a[href]')).some(link => {
          try {
            const path = new URL(link.getAttribute('href'), location.href).pathname;
            const match = path.match(/\/p\/(\d+)\/?$/);
            return match && match[1] !== p.sku;
          } catch (_) { return true; }
        });
        if (foreign) return false;
      }
      return false;
    };
    const candidates = Array.from(scope.querySelectorAll('button,[role="button"]')).filter(el => {
      const ls = labels(el);
      return visible(el) && !el.disabled && el.getAttribute('aria-disabled') !== 'true'
        && !ls.some(x => forbidden.test(x))
        && ls.some(x => allowed.test(x)) && belongsToHeading(el)
        && (el.tagName === 'BUTTON' || !['A','INPUT'].includes(el.tagName));
    });
    if (candidates.length !== 1) return result(false, candidates.length ? 'BUTTON_AMBIGUOUS' : 'BUTTON_NOT_FOUND');
    const button = candidates[0];
    if (mode === 'preview') {
      button.scrollIntoView({block:'center', inline:'center', behavior:'instant'});
      // Verify the button is not behind a modal or other control.
      const r = button.getBoundingClientRect();
      const top = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
      if (!(top === button || button.contains(top))) return result(false, 'BUTTON_OBSCURED');
      button.style.outline = '4px solid #078F80';
      button.style.outlineOffset = '4px';
      // The identity is checked again immediately before the single click.
      window.__jamesRunnerPreview = {token, button};
      return result(true, 'PREVIEW_READY');
    }
    if (mode === 'click') {
      const prev = window.__jamesRunnerPreview;
      if (!prev || prev.token !== token || prev.button !== button) return result(false, 'PREVIEW_STALE');
      delete window.__jamesRunnerPreview;
      const r = button.getBoundingClientRect();
      const top = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
      if (!(top === button || button.contains(top))) return result(false, 'BUTTON_OBSCURED');
      button.style.outline = '';
      button.style.outlineOffset = '';
      // Exactly one DOM click. This result is an acknowledgement, not a cart receipt.
      button.click();
      return result(true, 'CLICK_DISPATCHED');
    }
    return result(false, 'INVALID_MODE');
  } catch (_) {
    return result(false, 'DOM_CHECK_FAILED');
  }
})
