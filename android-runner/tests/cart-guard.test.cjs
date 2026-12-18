const {test} = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const path = require('node:path');
const js = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/cart-guard.js'), 'utf8');
const product = {sku:'3032108', name:'Barilla Spaghetti No. 5', pack:'500 g', target:2, before:0};

function environment(options={}) {
  const {url='https://www.coop.ch/de/spaghetti/p/3032108', title=product.name,
    pack='500 g', sku=product.sku, quantity=null, noAdd=false, extraAdd=false,
    extraInput=false, wrongAdd=false, hidden=false, disabled=false, obscured=false,
    login=false, loginLink=false, missingCart=false, dialog=false, ready='complete',
    plusCount=1, simultaneousAdd=false, outsideAdd=false, quantityKind="input", linkedLabel=false, labelledBy=false, unknownWidget=false, ariaValue=null, unlabelled=false, minusCount=0,
    bareGlyphs=false, cartMarker=false, separateMinus=false, alternateAdd=false,
    quantityLabel='Anzahl im Warenkorb', minusLabel='Menge um 1 verringern', checkoutControl=false,
    plusSemantic=null, minusSemantic=null, rootNoBasic=false, rootNoId=false,
    alternateId=false, rootHidden=false, rootDuplicate=false, rootZeroRect=false, rootDisplayContents=false, rootAncestorHidden=false, rootHeadingHidden=false, duplicateHeading=false, duplicateContentsRoot=false} = options;
  function node(tag, innerText='', attrs={}) {
    return {nodeType:1, tagName:tag.toUpperCase(), innerText, attrs, isConnected:true, style:{},
      children:[], parentElement:null, clicks:0,
      getAttribute(k){return Object.hasOwn(this.attrs,k)?this.attrs[k]:null},
      getBoundingClientRect(){return {left:10,top:10,width:100,height:40}},
      contains(n){return this===n || this.children.some(c=>c.contains(n))},
      append(n){this.children.push(n); n.parentElement=this;return n},
      scrollIntoView(){}, click(){this.clicks++},
      querySelectorAll(selector){
        const list = this.children.flatMap(c=>[c,...c.querySelectorAll('*')]);
        if(selector==='*') return list;
        return list.filter(n=>selector.split(',').some(raw=>{
          let t=raw.trim(), tag=t.match(/^[a-z][a-z0-9-]*/i);
          if(tag && n.tagName.toLowerCase()!==tag[0].toLowerCase()) return false;
          for(const m of t.matchAll(/\[([^=\]]+)(?:="([^"]*)")?\]/g)){
            if(n.getAttribute(m[1])===null || (m[2]!==undefined && n.getAttribute(m[1])!==m[2])) return false;
          }
          return true;
        }));
      }
    };
  }
  const body=node('body');
  if (!missingCart) body.append(node('a','Warenkorb',{'data-testauto':'basket','aria-label':'Warenkorb. Wert 0 CHF. Öffnet Mini-Warenkorb im rechten Bereich der Website','href':login?'/de/login/popup?source=cartbutton':'/de/cart'}));
  if (loginLink) body.append(node('a','Anmelden',{href:'/de/login/popup'}));
  if (dialog) body.append(node('div','Dialog',{'role':'dialog'}));
  const rootAttrs={};
  if (!rootNoBasic) rootAttrs['data-product-basic-info']='';
  if (!rootNoId) rootAttrs['data-productid']=sku;
  if (alternateId) rootAttrs['data-product-id']=sku;
  const parent = rootAncestorHidden ? body.append(node('div','',{'aria-hidden':'true'})) : body;
  const root=parent.append(node('div','',rootAttrs));
  if (rootHidden) root.hidden=true;
  if (rootDisplayContents) root.style.display='contents';
  if (rootZeroRect || rootDisplayContents) root.getBoundingClientRect=()=>({left:10,top:10,width:0,height:0});
  if (rootDuplicate) body.append(node('div','',{'data-product-basic-info':'','data-productid':sku}));
  const head=root.append(node('h1',title));
  if (rootHeadingHidden) head.hidden=true;
  if (duplicateHeading) root.append(node('h2',title));
  if (duplicateContentsRoot) {
    const dup=body.append(node('div','',{'data-product-basic-info':'','data-productid':sku}));
    dup.style.display='contents';
    dup.getBoundingClientRect=()=>({left:10,top:10,width:0,height:0});
    dup.append(node('h1',title));
  }
  root.append(node('span',pack));
  const panel=root.append(node('div','',cartMarker?{'data-testauto':'basket-quantity'}:{}));
  const buttons=[];
  const add=(container,wrong=false)=>{
    const b=container.append(node('button','In den Warenkorb',{'data-add-to-basket':'','data-testauto':'productbasket','data-cs-override-id':'add-to-basket-'+(wrong?'9999999':product.sku),'aria-label':'Produkt in den Warenkorb legen'}));
    buttons.push(b);return b;
  };
  if ((quantity===null && !noAdd)||simultaneousAdd) add(panel,wrongAdd);
  if (extraAdd) add(panel);
  if (outsideAdd) add(body.append(node('div')),false);
  function input(value) {
    const attrs={};
    if (!unlabelled && !linkedLabel && !labelledBy) attrs['aria-label']=quantityLabel;
    if (labelledBy) {
      const label=panel.append(node('span','Anzahl im Warenkorb',{id:'qty-label'}));
      attrs['aria-labelledby']=label.attrs.id;
    }
    if (quantityKind==='spinbutton') {attrs.role='spinbutton'; attrs['aria-valuenow']=String(value)}
    else if (unlabelled) attrs.type='number';
    if (ariaValue!==null) attrs['aria-valuenow']=String(ariaValue);
    const el=panel.append(node(quantityKind==='spinbutton'?'div':'input','',attrs));
    el.value=String(value);
    if (linkedLabel) el.labels=[panel.append(node('label','Anzahl im Warenkorb'))];
    return el;
  }
  if (unknownWidget) panel.append(node('input','',{type:'number'}));
  let qtyInput=null;
  if (quantity!==null) {
    qtyInput=input(quantity);
    if(extraInput) input(quantity);
    for(let i=0;i<plusCount;i++)buttons.push(panel.append(node('button',plusSemantic?'':'+',plusSemantic?{'data-testauto':plusSemantic}:bareGlyphs?{}:{'aria-label':'Menge um 1 erhöhen','title':'Menge erhöhen'})));
    for(let i=0;i<minusCount;i++)buttons.push((separateMinus?root:panel).append(node('button',minusSemantic?'':'−',minusSemantic?{'data-testauto':minusSemantic}:bareGlyphs?{}:{'aria-label':minusLabel})));
    if (alternateAdd) buttons.push(root.append(node('button','In den Warenkorb',{})));
    if (checkoutControl) buttons.push(panel.append(node('button','Zur Kasse',{})));
  }
  for(const b of buttons){b.hidden=hidden;b.disabled=disabled}
  const document={readyState:ready,querySelectorAll:s=>body.querySelectorAll(s),getElementById:id=>body.querySelectorAll('[id]').find(n=>n.attrs.id===id),elementFromPoint:()=>obscured ? head : buttons[0]};
  const context=vm.createContext({location:{href:url},URL,document,getComputedStyle:el=>({display:'block',visibility:'visible',opacity:'1',...el.style})});
  const call=(mode,p=product)=>JSON.parse(JSON.stringify(vm.runInContext(js+'('+JSON.stringify(p)+','+JSON.stringify(mode)+')',context)));
  return {call,buttons,head,qtyInput,totalClicks:()=>buttons.reduce((n,b)=>n+b.clicks,0)};
}

test('read zero from exact primary add only; read never clicks',()=>{
  const e=environment();
  assert.deepEqual(e.call('read'),{ok:true,code:'READ_ZERO_ADD_PRESENT',quantity:0});
  assert.equal(e.totalClicks(),0);
  assert.equal(environment({noAdd:true}).call('read').code,'QUANTITY_WIDGET_MISSING');
  assert.equal(environment({wrongAdd:true}).call('read').code,'QUANTITY_WIDGET_MISSING');
  assert.equal(environment({extraAdd:true}).call('read').code,'QUANTITY_MULTIPLE_ADD_CONTROLS');
});
test('positive count is the exact product quantity input',()=>{
  const e=environment({quantity:2});
  assert.deepEqual(e.call('read'),{ok:true,code:'READ_CART_INPUT',quantity:2});
  assert.equal(e.totalClicks(),0);
  for(const quantity of ['0','1.5','5 kg','', '01','1000'])
    assert.equal(environment({quantity}).call('read').code,'QUANTITY_VALUE_INVALID');
});
test('signed-out or dialog state cannot even read a quantity',()=>{
  assert.equal(environment({login:true}).call('read').code,'ACCOUNT_NOT_VERIFIED');
  assert.equal(environment({loginLink:true}).call('click').code,'ACCOUNT_NOT_VERIFIED');
  assert.equal(environment({missingCart:true}).call('read').code,'CART_HEADER_UNKNOWN');
  assert.equal(environment({dialog:true}).call('click').code,'DIALOG_VISIBLE');
  assert.equal(environment({ready:'loading'}).call('click').code,'PAGE_NOT_READY');
});
test('exact article URL, product root, name and pack are required',()=>{
  for(const url of ['http://www.coop.ch/de/p/3032108','https://www.coop.ch.evil.tld/de/p/3032108',
    'https://www.coop.ch/de/p/3033241','https://www.coop.ch/de/p/3032108?x=1','https://www.coop.ch/de/p/3032108#checkout']){
    const e=environment({url}); assert.equal(e.call('click').code,'URL_NOT_EXACT');assert.equal(e.totalClicks(),0);
  }
  assert.equal(environment({sku:'3033241'}).call('click').code,'PRODUCT_SCOPE_UNKNOWN');
  assert.equal(environment({title:'Other spaghetti'}).call('click').code,'PRODUCT_NAME_NOT_EXACT');
  for(const pack of ['1500 g','1 kg','1.500 g','500 Gramm']) assert.equal(environment({pack}).call('read').code,'PACK_NOT_VISIBLE');
});
test('read rejects conflicting controls and missing identity',()=>{
  assert.equal(environment({quantity:1,extraInput:true}).call('click',{...product,before:1}).code,'QUANTITY_MULTIPLE_WIDGETS');
  assert.equal(environment({quantity:1,simultaneousAdd:true}).call('read').code,'QUANTITY_ADD_CONFLICT');
  assert.equal(environment({disabled:true}).call('click').code,'QUANTITY_ADD_DISABLED');
  assert.equal(environment({hidden:true}).call('click').code,'QUANTITY_WIDGET_MISSING');
  assert.equal(environment({quantity:1,plusCount:2}).call('click',{...product,before:1}).code,'ADD_CONTROL_UNKNOWN');
});
test('click only the unique primary add, ignoring recommendations',()=>{
  const e=environment({outsideAdd:true});
  assert.equal(e.call('click').code,'CLICK_DISPATCHED');
  assert.equal(e.buttons[0].clicks,1);assert.equal(e.buttons[1].clicks,0);
});
test('plus only if observed count exactly equals expected and target is not reached',()=>{
  const e=environment({quantity:1});
  assert.equal(e.call('click').code,'PRECONDITION_CHANGED');assert.equal(e.totalClicks(),0);
  assert.equal(e.call('click',{...product,before:1}).code,'CLICK_DISPATCHED');
  e.qtyInput.value='2';
  assert.equal(e.call('click',{...product,before:1}).code,'PRECONDITION_CHANGED');
  assert.equal(e.call('click',{...product,before:2}).code,'PRECONDITION_CHANGED');
  assert.equal(e.totalClicks(),1);
});
test('obscured control never clicks',()=>{
  const e=environment({obscured:true});assert.equal(e.call('click').code,'BUTTON_OBSCURED');assert.equal(e.totalClicks(),0);
});
test('no click if target invalid or plan mode invalid',()=>{
  const e=environment();
  assert.equal(e.call('click',{...product,target:9}).code,'INVALID_JOB');
  assert.equal(e.call('pay').code,'INVALID_MODE');assert.equal(e.totalClicks(),0);
});

test('recognize exact accessible quantity labels after a fresh page render',()=>{
  for (const options of [{linkedLabel:true},{labelledBy:true},{quantityKind:'spinbutton'}]) {
    const e=environment({quantity:1,...options});
    assert.deepEqual(e.call('read'),{ok:true,code:'READ_CART_INPUT',quantity:1});
    assert.equal(e.totalClicks(),0);
    assert.equal(e.call('click',{...product,before:1}).code,'CLICK_DISPATCHED');
    assert.equal(e.totalClicks(),1);
  }
});
test('never infer zero from an unidentified input widget or a conflicting value',()=>{
  const e=environment({unknownWidget:true});
  assert.equal(e.call('click').code,'QUANTITY_WIDGET_LABEL_UNKNOWN');
  assert.equal(e.totalClicks(),0);
  const f=environment({quantity:1,ariaValue:2});
  assert.equal(f.call('click',{...product,before:1}).code,'QUANTITY_VALUE_CONFLICT');
  assert.equal(f.totalClicks(),0);
});

test('unlabelled positive quantity must belong to exactly one compact quantity stepper',()=>{
  const e=environment({quantity:1,unlabelled:true,minusCount:1});
  assert.deepEqual(e.call('read'),{ok:true,code:'READ_CART_STEPPER',quantity:1});
  assert.equal(e.totalClicks(),0);
  assert.equal(e.call('click',{...product,before:1}).code,'CLICK_DISPATCHED');
  assert.equal(e.buttons[0].clicks,1);
  assert.equal(e.buttons[1].clicks,0);
  e.qtyInput.value='2';
  assert.equal(e.call('click',{...product,before:1}).code,'PRECONDITION_CHANGED');
  assert.equal(e.totalClicks(),1);
});
test('bare glyphs or semantic markers require explicit cart evidence',()=>{
  const bare=environment({quantity:1,unlabelled:true,minusCount:1,bareGlyphs:true});
  assert.equal(bare.call('read').code,'QUANTITY_WIDGET_LABEL_UNKNOWN');
  assert.equal(bare.totalClicks(),0);
  for (const options of [{bareGlyphs:true},{plusSemantic:'quantity-increment',minusSemantic:'quantity-decrement'}]) {
    const e=environment({quantity:1,unlabelled:true,minusCount:1,cartMarker:true,...options});
    assert.equal(e.call('read').code,'READ_CART_STEPPER');
    assert.equal(e.call('click',{...product,before:1}).code,'CLICK_DISPATCHED');
    assert.equal(e.buttons[1].clicks,0);
  }
});
test('uncertain stepper scopes, add conflicts, checkout controls and duplicate candidates never mutate',()=>{
  for (const options of [
    {minusCount:0},{minusCount:2},{minusCount:1,extraInput:true},{minusCount:1,separateMinus:true},
    {minusCount:1,alternateAdd:true},{minusCount:1,simultaneousAdd:true},{minusCount:1,checkoutControl:true},
    {minusCount:1,plusCount:2}
  ]) {
    const e=environment({quantity:1,unlabelled:true,...options});
    const result=e.call('click',{...product,before:1});
    assert.equal(result.ok,false,JSON.stringify(options));
    assert.match(result.diagnostic,/^W=\d{1,2},L=\d{1,2},A=\d{1,2},O=\d{1,2},P=\d{1,2},M=\d{1,2},B=\d{1,2},C=[01],S=[01],F=[01],V=\d{1,2}$/);
    assert.equal(e.totalClicks(),0);
  }
});
test('explicit cart quantity labels with an embedded count must agree with actual value',()=>{
  const e=environment({quantity:1,quantityLabel:'Menge im Warenkorb: 1'});
  assert.equal(e.call('read').code,'READ_CART_INPUT');
  e.qtyInput.value='2';
  assert.equal(e.call('read').code,'QUANTITY_VALUE_CONFLICT');
});

test('missing, ambiguous and non-visible product roots report numeric-only diagnostics without weakening the guard',()=>{
  for (const [options,expected] of [
    [{rootNoBasic:true},'R=0,E=0,V=0,I=1,J=0,B=0,H=1,A=1,D=0,Z=0,K=0'],
    [{rootNoId:true,alternateId:true},'R=0,E=0,V=0,I=0,J=1,B=1,H=1,A=1,D=0,Z=0,K=0'],
    [{sku:'3033241'},'R=1,E=0,V=0,I=0,J=0,B=1,H=1,A=1,D=0,Z=0,K=0'],
    [{rootDuplicate:true},'R=2,E=2,V=2,I=2,J=0,B=2,H=1,A=1,D=0,Z=0,K=1'],
    [{rootHidden:true},'R=1,E=1,V=0,I=1,J=0,B=1,H=0,A=0,D=0,Z=0,K=0'],
    [{rootZeroRect:true},'R=1,E=1,V=0,I=1,J=0,B=1,H=1,A=1,D=0,Z=1,K=1'],
    [{rootDisplayContents:true,rootHeadingHidden:true},'R=1,E=1,V=0,I=1,J=0,B=1,H=0,A=1,D=1,Z=1,K=0'],
    [{rootDisplayContents:true,duplicateContentsRoot:true},'R=2,E=2,V=0,I=2,J=0,B=2,H=2,A=1,D=2,Z=2,K=2']
  ]) {
    const e=environment(options);
    for (const mode of ['read','click']) {
      assert.deepEqual(e.call(mode),{ok:false,code:'PRODUCT_SCOPE_UNKNOWN',diagnostic:expected},JSON.stringify(options));
    }
    assert.equal(e.totalClicks(),0);
  }
});
test('a successful read never clicks, even when the observed quantity exceeds a diagnostic target',()=>{
  const e=environment({quantity:3});
  assert.deepEqual(e.call('read',{...product,target:1}),{ok:true,code:'READ_CART_INPUT',quantity:3});
  assert.equal(e.totalClicks(),0);
});

test('exact rendered display:contents product scopes work for the verified add and both quantity controls',()=>{
  const e=environment({rootDisplayContents:true,outsideAdd:true});
  assert.deepEqual(e.call('read'),{ok:true,code:'READ_ZERO_ADD_PRESENT',quantity:0});
  assert.equal(e.totalClicks(),0);
  assert.equal(e.call('click').code,'CLICK_DISPATCHED');
  assert.equal(e.buttons[0].clicks,1);
  assert.equal(e.buttons[1].clicks,0);
  for(const [options,code] of [
    [{quantity:1},'READ_CART_INPUT'],
    [{quantity:1,unlabelled:true,minusCount:1},'READ_CART_STEPPER']
  ]) {
    const f=environment({rootDisplayContents:true,...options});
    assert.deepEqual(f.call('read'),{ok:true,code,quantity:1});
    assert.equal(f.totalClicks(),0);
    assert.equal(f.call('click',{...product,before:1}).code,'CLICK_DISPATCHED');
    assert.equal(f.buttons[0].clicks,1);
    assert.equal(f.totalClicks(),1);
  }
});
test('display:contents is not a bypass for hidden, wrong or ambiguous product identity and controls',()=>{
  for(const [options,code] of [
    [{rootHidden:true},'PRODUCT_SCOPE_UNKNOWN'],
    [{rootAncestorHidden:true},'PRODUCT_SCOPE_UNKNOWN'],
    [{sku:'3033241'},'PRODUCT_SCOPE_UNKNOWN'],
    [{title:'Other spaghetti'},'PRODUCT_SCOPE_UNKNOWN'],
    [{duplicateHeading:true},'PRODUCT_NAME_NOT_EXACT'],
    [{rootDuplicate:true},'PRODUCT_SCOPE_UNKNOWN'],
    [{duplicateContentsRoot:true},'PRODUCT_SCOPE_UNKNOWN'],
    [{pack:'1 kg'},'PACK_NOT_VISIBLE'],
    [{hidden:true},'QUANTITY_WIDGET_MISSING'],
    [{disabled:true},'QUANTITY_ADD_DISABLED'],
    [{extraAdd:true},'QUANTITY_MULTIPLE_ADD_CONTROLS'],
    [{wrongAdd:true},'QUANTITY_WIDGET_MISSING'],
    [{obscured:true},'BUTTON_OBSCURED'],
    [{login:true},'ACCOUNT_NOT_VERIFIED'],
    [{dialog:true},'DIALOG_VISIBLE'],
    [{noAdd:true,outsideAdd:true},'QUANTITY_WIDGET_MISSING']
  ]) {
    const e=environment({rootDisplayContents:true,...options});
    assert.equal(e.call('click').code,code,JSON.stringify(options));
    assert.equal(e.totalClicks(),0);
  }
});

test('expanded per-product bound is accepted without weakening the single-click guard',()=>{
  const e=environment({quantity:7});
  assert.deepEqual(e.call('read',{...product,target:8}),{ok:true,code:'READ_CART_INPUT',quantity:7});
  assert.equal(e.totalClicks(),0);
  assert.equal(e.call('click',{...product,target:8,before:7}).code,'CLICK_DISPATCHED');
  assert.equal(e.totalClicks(),1);
  assert.equal(e.call('click',{...product,target:9,before:7}).code,'INVALID_JOB');
  assert.equal(e.totalClicks(),1);
});
