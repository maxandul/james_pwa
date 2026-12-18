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
    const skuLink=(e,strict=true)=>{
      try {
        const v=new URL(e.getAttribute('href'),u);
        if(v.protocol==='https:'&&['coop.ch','www.coop.ch'].includes(v.hostname)&&
           (!v.port||v.port==='443')&&!v.username&&!v.password&&(!strict||(!v.search&&!v.hash)))
          return (v.pathname.match(/\/p\/(\d{7})\/?$/)||[])[1]||'';
      } catch(_) {}
      return '';
    };
    const main=mains.length===1?mains[0]:null;
    const visibleLinks=main?all(main,'a[href]'):[];
    const links=visibleLinks.filter(e=>targets.some(t=>skuLink(e)===t.sku));
    const idSelector='[data-productid],[data-product-id]';
    const ids=e=>[e.getAttribute('data-productid'),e.getAttribute('data-product-id')].filter(x=>x!==null);
    const idNodes=main?all(main,idSelector):[];
    // The real Coop cart displays e.g. "Barilla Spaghetti No. 5 (500g)".
    // Match the entire base name and a single parenthesized numeric pack size,
    // not substrings, fuzzy labels or arbitrary prefixes.
    const titleEvidence=(row,p)=>{
      const texts=all(row,'a,h2,h3,span,strong,p,div,[role="heading"]').map(e=>norm(e.innerText));
      const suffixes=texts.filter(t=>t.startsWith(p.name))
        .map(t=>t.slice(p.name.length).trim().match(/^\(([1-9]\d{0,4})\s*(g|kg|l|ml|cl)\)$/i))
        .filter(Boolean).map(m=>m[1]+' '+m[2].toLowerCase());
      return {name:texts.includes(p.name)||suffixes.length>0,
        combined:suffixes.includes(p.pack),conflict:suffixes.some(pack=>pack!==p.pack)};
    };
    const nameMatches=(row,p)=>titleEvidence(row,p).name;
    const packMatches=(row,p)=>{
      const title=titleEvidence(row,p);
      if(title.conflict) return false;
      if(title.combined) return true;
      const parts=p.pack.split(' ');
      const pack=new RegExp('(^|[^0-9.,])'+parts[0]+'\\s*'+parts[1]+'(?![\\w])','i');
      return all(row,'span,p,div,dd,dt,strong,small,li').some(e=>{
        const t=norm(e.innerText);return t.length<=60&&pack.test(t);
      });
    };
    const label=/^(?:Anzahl|Menge|Stückzahl) im Warenkorb(?:\s*:\s*([1-9]\d{0,2}))?$/i;
    const widgets=row=>all(row,'input,[role="spinbutton"]').filter(e=>labels(e).some(x=>label.test(x))||
      e.getAttribute('type')==='number'||e.getAttribute('role')==='spinbutton'||
      /^(numeric|decimal)$/i.test(norm(e.getAttribute('inputmode')))||/^\d+$/.test(String(e.value)));
    // The real cart also visibly uses a +/- stepper. In an already identified
    // item row, a single numeric field enclosed with exactly one increment
    // and one decrement control is independent quantity evidence. No click.
    const semantic=e=>['data-testauto','data-testid','data-cs-override-id','id','class']
      .map(k=>norm(e.getAttribute(k)).replace(/([a-z])([A-Z])/g,'$1 $2').toLowerCase()).join(' ');
    const quantityMarker=e=>/(?:quantity|qty|amount|count|stepper|basket|cart|warenkorb|menge|anzahl)/i.test(semantic(e));
    const forbidden=e=>labels(e).some(x=>/(?:kasse|checkout|bestellen|zahlung|bezahlen)/i.test(x))||
      /(?:checkout|payment|placeorder|place-order)/i.test(semantic(e));
    const plusLabel=/^(?:(?:Menge|Anzahl|Stückzahl)(?: um 1)? erhöhen|\+)$/i;
    const minusLabel=/^(?:(?:Menge|Anzahl|Stückzahl)(?: um 1)? (?:verringern|reduzieren|senken|verkleinern)|[-−–])$/i;
    const plus=e=>!forbidden(e)&&(labels(e).some(x=>plusLabel.test(x))||
      (quantityMarker(e)&&/(?:^|[\s_-])(?:increment|increase|plus)(?:$|[\s_-])/.test(semantic(e))));
    const minus=e=>!forbidden(e)&&(labels(e).some(x=>minusLabel.test(x))||
      (quantityMarker(e)&&/(?:^|[\s_-])(?:decrement|decrease|minus)(?:$|[\s_-])/.test(semantic(e))));
    const stepper=(row,field)=>{
      // Not the entire product row: the separate remove-item or checkout
      // control must never be mistaken for a quantity decrement.
      for(let parent=field.parentElement,depth=0;parent&&parent!==row&&depth<4;parent=parent.parentElement,depth++){
        const buttons=all(parent,'button,[role="button"]');
        if(buttons.some(forbidden))return false;
        if(buttons.length!==2)continue;
        const inc=buttons.filter(plus),dec=buttons.filter(minus);
        if(inc.length===1&&dec.length===1&&inc[0]!==dec[0])return true;
      }
      return false;
    };
    // Numeric diagnostic of the *current target*, never arbitrary cart contents.
    // Links with query/hash and hidden links are diagnostic only, not proof.
    const cap=n=>Math.min(n,99);
    let recognized=0, quantityFields=0, stepperFields=0, probeTarget=targets[0];
    const diag=()=>{
      const p=probeTarget;
      const named=rows.filter(row=>nameMatches(row,p));
      const packed=named.filter(row=>packMatches(row,p));
      const candidateFields=[...new Set(packed.flatMap(widgets))];
      return ['M='+cap(mains.length),'R='+cap(rows.length),'L='+cap(links.length),
        'T='+cap(recognized),'Q='+cap(quantityFields),
        'I='+cap(rows.filter(r=>ids(r).includes(p.sku)).length),
        'J='+cap(idNodes.filter(e=>ids(e).includes(p.sku)).length),
        'H='+cap(visibleLinks.filter(e=>skuLink(e,false)===p.sku).length),
        'U='+cap(main?Array.from(main.querySelectorAll('a[href]')).filter(e=>skuLink(e,false)===p.sku).length:0),
        'N='+cap(named.length),'P='+cap(packed.length),'W='+cap(candidateFields.length),
        'F='+cap(candidateFields.filter(e=>labels(e).some(x=>label.test(x))).length),'S='+cap(stepperFields)].join(',');
    };
    const bad=code=>({ok:false,code,diagnostic:diag()});
    if(mains.length!==1||!rows.length) return bad('CART_SCOPE_UNKNOWN');
    const quantities=[];
    for(const p of targets) {
      probeTarget=p;
      const exactLinks=links.filter(a=>skuLink(a)===p.sku);
      const exactIds=idNodes.filter(e=>ids(e).includes(p.sku));
      // Require a unique marked, visible cart row with explicit product identity.
      // Exact SKU attributes are an alternative when a shop renders no product
      // link. Neither title, pack, row position nor a numeric cart-line ID is
      // sufficient by itself. All visible identity evidence must agree.
      const evidence=[...exactLinks,...exactIds];
      const matches=rows.filter(row=>evidence.some(e=>row.contains(e)));
      if(matches.length!==1 || !evidence.length || !evidence.every(e=>matches[0].contains(e)))
        return bad('CART_ITEM_SCOPE_UNKNOWN');
      const row=matches[0];
      if(rows.some(other=>other!==row && (other.contains(row)||row.contains(other))))
        return bad('CART_ITEM_SCOPE_UNKNOWN');
      if([row,...Array.from(row.querySelectorAll(idSelector))].flatMap(ids).some(x=>x!==p.sku)||
         all(row,'a[href]').some(a=>skuLink(a,false)&&skuLink(a,false)!==p.sku))
        return bad('CART_ITEM_ID_CONFLICT');
      // A visible product link with query/hash cannot establish identity, but
      // an independently identified row must not disagree with any such link.
      if(visibleLinks.some(a=>skuLink(a,false)===p.sku&&!row.contains(a)))
        return bad('CART_ITEM_SCOPE_UNKNOWN');
      if(!nameMatches(row,p)) return bad('CART_ITEM_NAME_UNKNOWN');
      if(!packMatches(row,p)) return bad('CART_ITEM_PACK_UNKNOWN');
      recognized++;
      const candidates=widgets(row);
      quantityFields+=candidates.length;
      if(candidates.length!==1) return bad('CART_QUANTITY_UNKNOWN');
      const field=candidates[0], matchesLabel=labels(field).map(x=>x.match(label)).filter(Boolean);
      const paired=stepper(row,field);
      if(paired) stepperFields++;
      if(!matchesLabel.length&&!paired) return bad('CART_QUANTITY_LABEL_UNKNOWN');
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
