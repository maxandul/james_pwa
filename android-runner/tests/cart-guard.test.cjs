const {test} = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const path = require('node:path');
const js = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/cart-guard.js'), 'utf8');
const product = {sku:'3032108', name:'Barilla Spaghetti No. 5', pack:'500 g', before:0};

function environment({url='https://www.coop.ch/de/spaghetti/p/3032108', title=product.name,
                      pack='500 g', labels=['In den Warenkorb'], hidden=false,
                      disabled=false, obscured=false, foreign=false}={}) {
  function node(tag, innerText='', attrs={}) {
    return {nodeType:1, tagName:tag.toUpperCase(), innerText, attrs, isConnected:true, style:{},
      children:[], parentElement:null, clicks:0,
      getAttribute(k){return this.attrs[k] ?? null},
      getBoundingClientRect(){return {left:10,top:10,width:100,height:40}},
      contains(n){return this===n || this.children.some(c=>c.contains(n))},
      append(n){this.children.push(n); n.parentElement=this;return n},
      scrollIntoView(){}, click(){this.clicks++},
      querySelectorAll(selector){
        const list = this.children.flatMap(c=>[c,...c.querySelectorAll('*')]);
        if(selector==='*')return list;
        const tags = selector.split(',').map(x=>x.trim());
        return list.filter(n=>tags.some(t=>t==='[role="heading"]' ? n.attrs.role==='heading' :
                                           t==='[role="button"]' ? n.attrs.role==='button' :
                                           t==='[role="main"]' ? n.attrs.role==='main' :
                                           t==='a[href]' ? n.tagName==='A' && n.attrs.href :
                                           n.tagName.toLowerCase()===t));
      }
    };
  }
  const body=node('body');
  const main=body.append(node('main'));
  const head=main.append(node('h1',title));
  main.append(node('span',pack));
  const holder=main.append(node('div'));
  if(foreign) holder.append(node('a','Andere Ware',{href:'/de/anders/p/9999999'}));
  const buttons=labels.map(text=>holder.append(node('button',text)));
  for(const button of buttons) {button.hidden=hidden;button.disabled=disabled}
  const document={querySelectorAll:s=>body.querySelectorAll(s), elementFromPoint:()=>obscured ? head : buttons[0]};
  const context=vm.createContext({location:{href:url},URL,document,window:{},
      getComputedStyle:()=>({display:'block',visibility:'visible',opacity:'1'})});
  const call=(mode,p=product,token='nonce')=>{
    const r=vm.runInContext(js+'('+JSON.stringify(p)+','+JSON.stringify(mode)+','+JSON.stringify(token)+')',context);
    return JSON.parse(JSON.stringify(r));
  };
  return {call,buttons,head};
}
test('preview never clicks; same token allows only one click',()=>{
  const e=environment();
  assert.deepEqual(e.call('preview'),{ok:true,code:'PREVIEW_READY'});
  assert.equal(e.buttons[0].clicks,0);
  assert.equal(e.call('click').code,'CLICK_DISPATCHED');
  assert.equal(e.call('click').code,'PREVIEW_STALE');
  assert.equal(e.buttons[0].clicks,1);
});
test('exact article URL and HTTPS are required',()=>{
  for(const url of ['http://www.coop.ch/de/p/3032108','https://www.coop.ch.evil.tld/de/p/3032108',
    'https://www.coop.ch/de/p/3033241','https://www.coop.ch/de/p/3032108?x=1',
    'https://www.coop.ch/de/p/3032108#checkout','https://someone@www.coop.ch/de/p/3032108']){
    const e=environment({url}); assert.equal(e.call('preview').code,'URL_NOT_EXACT'); assert.equal(e.buttons[0].clicks,0);
  }
});
test('wrong product name or pack stops',()=>{
  assert.equal(environment({title:'Other spaghetti'}).call('preview').code,'PRODUCT_NAME_NOT_EXACT');
  for(const pack of ['1500 g','1 kg','1.500 g','500 Gramm']) assert.equal(environment({pack}).call('preview').code,'PACK_NOT_VISIBLE');
});
test('ambiguous, disabled, hidden or obscured controls stop',()=>{
  assert.equal(environment({labels:['In den Warenkorb','In den Warenkorb']}).call('preview').code,'BUTTON_AMBIGUOUS');
  assert.equal(environment({disabled:true}).call('preview').code,'BUTTON_NOT_FOUND');
  assert.equal(environment({hidden:true}).call('preview').code,'BUTTON_NOT_FOUND');
  assert.equal(environment({obscured:true}).call('preview').code,'BUTTON_OBSCURED');
});
test('foreign recommendation and checkout control excluded',()=>{
  assert.equal(environment({foreign:true}).call('preview').code,'BUTTON_NOT_FOUND');
  assert.equal(environment({labels:['Zur Kasse']}).call('preview').code,'BUTTON_NOT_FOUND');
});
test('plus only after previous quantity and without obsolete token',()=>{
  const e=environment({labels:['+']});
  assert.equal(e.call('preview').code,'BUTTON_NOT_FOUND');
  const p={...product,before:1};
  assert.equal(e.call('preview',p).code,'PREVIEW_READY');
  assert.equal(e.call('click',p,'different').code,'PREVIEW_STALE');
  assert.equal(e.buttons[0].clicks,0);
  assert.equal(e.call('click',p).code,'CLICK_DISPATCHED');
});
test('page identity and button visibility are checked again before clicking',()=>{
  const e=environment();
  assert.equal(e.call('preview').code,'PREVIEW_READY');
  e.buttons[0].disabled=true;
  assert.equal(e.call('click').code,'BUTTON_NOT_FOUND');
  assert.equal(e.buttons[0].clicks,0);
  const f=environment();
  f.call('preview'); f.head.innerText='Wrong';
  assert.equal(f.call('click').code,'PRODUCT_NAME_NOT_EXACT');
  assert.equal(f.buttons[0].clicks,0);
});
