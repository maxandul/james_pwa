// Read-only, conservative second source of evidence. This adapter must be
// validated against the actual signed-in Coop cart on the tablet.
// Never clicks, submits, sets input values, collects unrelated rows or exports HTML.
(function(targets) {
  'use strict';
  const fail = code => ({ok:false,code});
  try {
    if (!Array.isArray(targets) || targets.length<1 || targets.length>12 ||
        targets.some(t=>!t || !/^\d{7}$/.test(t.sku) || typeof t.name!=='string' ||
          !/^[1-9]\d{0,4} (g|kg|l|ml|cl)$/.test(t.pack) ||
          !Number.isInteger(t.quantity) || t.quantity<1 || t.quantity>8) ||
        new Set(targets.map(t=>t.sku)).size!==targets.length ||
        targets.reduce((n,t)=>n+t.quantity,0)>30) return fail('CART_TARGETS_INVALID');
    const u = new URL(location.href);
    if (u.protocol!=='https:' || !['coop.ch','www.coop.ch'].includes(u.hostname) ||
        (u.port && u.port!=='443') || u.username || u.password ||
        !/^\/de\/(?:cart|warenkorb)\/?$/.test(u.pathname) || u.search || u.hash)
      return fail('CART_URL_NOT_SUPPORTED');
    if (document.readyState!=='complete') return fail('CART_PAGE_NOT_READY');
    const norm = x=>String(x||'').replace(/\u00a0/g,' ').replace(/\s+/g,' ').trim();
    const visible = e=>{
      if(!e || !e.isConnected) return false;
      const r=e.getBoundingClientRect();
      if(!(r.width>0 && r.height>0)) return false;
      for(let a=e;a && a.nodeType===1;a=a.parentElement) {
        const s=getComputedStyle(a);
        if(s.display==='none'||s.visibility!=='visible'||Number(s.opacity)===0||
           a.hidden||a.getAttribute('aria-hidden')==='true') return false;
      }
      return true;
    };
    const all=(parent,selector)=>Array.from(parent.querySelectorAll(selector)).filter(visible);
    const labels=e=>[e.getAttribute('aria-label'),e.getAttribute('title'),e.innerText,
      ...norm(e.getAttribute('aria-labelledby')).split(' ').filter(Boolean)
        .map(id=>document.getElementById(id)).filter(Boolean).filter(visible).map(x=>x.innerText),
      ...Array.from(e.labels||[]).filter(visible).map(x=>x.innerText)].map(norm);
    if (all(document,'[role="dialog"],[aria-modal="true"]').length) return fail('CART_DIALOG_VISIBLE');
    const baskets=all(document,'[data-testauto="basket"]').filter(e=>labels(e).some(x=>/^Warenkorb(?:\b|[.:])/i.test(x)));
    if(baskets.length!==1 || /\/(?:login|oauth2|signin|anmelden)(?:[/?#]|$)/i.test(baskets[0].getAttribute('href')||'') ||
       all(document,'a[href]').some(e=>/\/login\/popup(?:[/?#]|$)/i.test(e.getAttribute('href')||'') && labels(e).some(x=>/\bAnmelden\b/i.test(x))))
      return fail('CART_ACCOUNT_UNVERIFIED');
    const heading=/^(?:Mein )?Warenkorb(?:\s*\(\d+\))?$/i;
    const mains=all(document,'main,[role="main"]').filter(e=>all(e,'h1,h2,[role="heading"]').filter(h=>heading.test(norm(h.innerText))).length===1);
    const marker='[data-cart-item],[data-basket-item],[data-testauto="cart-item"],[data-testauto="basket-item"],[data-testauto="cartitem"],[data-testauto="basketitem"]';
    const rows=mains.length===1 ? all(mains[0],marker) : [];
    const skuLink=e=>{
      try {
        const v=new URL(e.getAttribute('href'),u);
        if(v.protocol==='https:'&&['coop.ch','www.coop.ch'].includes(v.hostname)&&
           (!v.port||v.port==='443')&&!v.username&&!v.password&&!v.search&&!v.hash)
          return (v.pathname.match(/\/p\/(\d{7})\/?$/)||[])[1]||'';
      } catch(_) {}
      return '';
    };
    const links=mains.length===1 ? all(mains[0],'a[href]').filter(e=>targets.some(t=>skuLink(e)===t.sku)) : [];
    const cap=n=>Math.min(n,99);
    let recognized=0, quantityFields=0;
    const diag=()=>['M='+cap(mains.length),'R='+cap(rows.length),'L='+cap(links.length),
      'T='+cap(recognized),'Q='+cap(quantityFields)].join(',');
    const bad=code=>({ok:false,code,diagnostic:diag()});
    if(mains.length!==1||!rows.length) return bad('CART_SCOPE_UNKNOWN');
    const quantities=[];
    for(const p of targets) {
      const exactLinks=links.filter(a=>skuLink(a)===p.sku);
      // All occurrences of the target's exact product link in the cart scope
      // must belong to exactly one identified row. Ignore other products.
      const matches=rows.filter(row=>exactLinks.some(a=>row.contains(a)));
      if(matches.length!==1 || !exactLinks.length || !exactLinks.every(a=>matches[0].contains(a)))
        return bad('CART_ITEM_SCOPE_UNKNOWN');
      const row=matches[0];
      if(rows.some(other=>other!==row && (other.contains(row)||row.contains(other))))
        return bad('CART_ITEM_SCOPE_UNKNOWN');
      const ids=[row.getAttribute('data-productid'),row.getAttribute('data-product-id')].filter(x=>x!==null);
      if(ids.some(x=>x!==p.sku)||all(row,'a[href]').some(a=>skuLink(a)&&skuLink(a)!==p.sku))
        return bad('CART_ITEM_ID_CONFLICT');
      if(!all(row,'a,h2,h3,span,strong,[role="heading"]').some(e=>norm(e.innerText)===p.name))
        return bad('CART_ITEM_NAME_UNKNOWN');
      const parts=p.pack.split(' ');
      const pack=new RegExp('(^|[^0-9.,])'+parts[0]+'\\s*'+parts[1]+'(?![\\w])','i');
      if(!all(row,'span,p,div,dd,dt,strong,small,li').some(e=>{
        const t=norm(e.innerText);return t.length<=60&&pack.test(t);
      })) return bad('CART_ITEM_PACK_UNKNOWN');
      recognized++;
      const fields=all(row,'input,[role="spinbutton"]');
      const label=/^(?:Anzahl|Menge|Stückzahl) im Warenkorb(?:\s*:\s*([1-9]\d{0,2}))?$/i;
      const candidates=fields.filter(e=>labels(e).some(x=>label.test(x))||e.getAttribute('type')==='number'||e.getAttribute('role')==='spinbutton'||/^\d+$/.test(String(e.value)));
      quantityFields+=candidates.length;
      if(candidates.length!==1) return bad('CART_QUANTITY_UNKNOWN');
      const field=candidates[0], matchesLabel=labels(field).map(x=>x.match(label)).filter(Boolean);
      if(!matchesLabel.length) return bad('CART_QUANTITY_LABEL_UNKNOWN');
      const aria=field.getAttribute('aria-valuenow'), value=field.tagName==='INPUT'?String(field.value):String(aria);
      if(!/^[1-9]\d{0,2}$/.test(value)||(aria!==null&&aria!==value)||
         matchesLabel.some(m=>m[1]&&m[1]!==value)) return bad('CART_QUANTITY_CONFLICT');
      quantities.push({sku:p.sku,quantity:Number(value)});
    }
    return {ok:quantities.every((q,i)=>q.quantity===targets[i].quantity),
      code:quantities.every((q,i)=>q.quantity===targets[i].quantity)?'CART_MATCH':'CART_MISMATCH',
      quantities, diagnostic:diag()};
  } catch(_) { return fail('CART_DOM_CHECK_FAILED'); }
})
