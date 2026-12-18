const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const path=require('node:path');
const js=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/cart-page-guard.js'),'utf8');
const product={sku:'3032108',name:'Barilla Spaghetti No. 5',pack:'500 g',quantity:3};
const other={sku:'3033241',name:'Barilla Spaghetti No. 5',pack:'1 kg',quantity:1};
function fixture(options={}) {
  const {url='https://www.coop.ch/de/cart',targets=[product],quantity=3,wrongTitle=false,wrongPack=false,
    wrongSku=false,unmarked=false,missingRow=false,duplicate=false,outside=false,hidden=false,
    unknownLabel=false,extraQuantity=false,wrongId=false,dialog=false,login=false,unrelated=true,
    conflict=false,notReady=false,noHeading=false, noLink=false,noId=false,childId=false,
    queryLink=false,hiddenLink=false,conflictingChild=false,outsideId=false,
    combined=false,combinedSpace=false,conflictingPack=false,extraTitle='',paired=false,
    missingMinus=false,removeInstead=false,extraButton=false,hiddenPlus=false,rowPair=false,semanticPair=false}=options;
  function node(tag,innerText='',attrs={}) {
    return {tagName:tag.toUpperCase(),nodeType:1,innerText,attrs,isConnected:true,style:{},children:[],parentElement:null,
      getAttribute(k){return Object.hasOwn(this.attrs,k)?this.attrs[k]:null},
      getBoundingClientRect(){return {width:100,height:20,left:1,top:1}},
      contains(n){return this===n||this.children.some(c=>c.contains(n))},
      append(n){this.children.push(n);n.parentElement=this;return n},
      click(){throw Error('MUTATION')},scrollIntoView(){throw Error('MUTATION')},
      querySelectorAll(selector){
        const list=this.children.flatMap(c=>[c,...c.querySelectorAll('*')]);if(selector==='*')return list;
        return list.filter(n=>selector.split(',').some(raw=>{
          const t=raw.trim(),tag=t.match(/^[a-z][a-z0-9-]*/i);
          if(tag&&n.tagName.toLowerCase()!==tag[0].toLowerCase())return false;
          for(const m of t.matchAll(/\[([^=\]]+)(?:="([^"]*)")?\]/g))
            if(n.getAttribute(m[1])===null||(m[2]!==undefined&&n.getAttribute(m[1])!==m[2]))return false;
          return true;
        }));
      }
    };
  }
  const body=node('body');
  body.append(node('a','Warenkorb',{'data-testauto':'basket',href:login?'/de/login/popup':'/de/cart'}));
  if(dialog)body.append(node('div','Dialog',{role:'dialog'}));
  const main=body.append(node('main'));
  if(!noHeading)main.append(node('h1','Warenkorb'));
  const row=(p,q,opts={})=>{
    const e=main.append(node('div','',opts.unmarked?{}:{'data-cart-item':'',
      ...(opts.noId||opts.childId?{}:{'data-productid':opts.wrongId?'9999999':p.sku})}));
    const sku=opts.wrongSku?'9999999':p.sku;
    const pack=opts.wrongPack?'900 g':p.pack;
    const title=(opts.wrongTitle?'Falscher Artikel':p.name)+
      (opts.combined?' ('+(opts.combinedSpace?pack:pack.replace(' ',''))+')':'')+(opts.extraTitle||'');
    const titleNode=e.append(node(opts.noLink?'span':'a',title,{
      ...(opts.noLink?{}:{href:'/de/p/'+sku+(opts.queryLink?'?tracking=1':'')}),
      ...(opts.childId?{'data-product-id':p.sku}:{})
    }));
    if(opts.hiddenLink) {titleNode.hidden=true; e.append(node('span',title));}
    if(opts.conflictingChild)e.append(node('span','',{'data-product-id':'9999999'}));
    if(!opts.combined||opts.conflictingPack)e.append(node('span',opts.conflictingPack?p.pack:pack));
    // The cart's item removal button is outside the compact quantity widget.
    const widget=opts.paired&&!opts.rowPair?e.append(node('div')):e;
    if(opts.paired&&!opts.missingMinus)widget.append(node('button',opts.removeInstead?'Entfernen':opts.semanticPair?'':'−',opts.semanticPair?{'data-testauto':'quantity-minus'}:{}));
    const f=widget.append(node('input','',{type:'number',...(opts.unknownLabel?{}:{'aria-label':'Anzahl im Warenkorb'}),...(opts.conflict?{'aria-valuenow':'99'}:{})}));
    f.value=String(q);
    if(opts.paired){
      const b=widget.append(node('button',opts.semanticPair?'':'+',opts.semanticPair?{'data-testauto':'quantity-plus'}:{}));
      b.hidden=!!opts.hiddenPlus;
      if(opts.extraButton)widget.append(node('button','Kasse'));
      if(!opts.rowPair)e.append(node('button','Artikel entfernen'));
    }
    if(opts.extraQuantity){const f2=e.append(node('input','',{type:'number'}));f2.value='1';}
    e.hidden=!!opts.hidden;
    return e;
  };
  if(!missingRow)row(product,quantity,{wrongTitle,wrongPack,wrongSku,unmarked,hidden,unknownLabel,extraQuantity,wrongId,conflict,noLink,noId,childId,queryLink,hiddenLink,conflictingChild,combined,combinedSpace,conflictingPack,extraTitle,paired,missingMinus,removeInstead,extraButton,hiddenPlus,rowPair,semanticPair});
  if(duplicate)row(product,quantity);
  if(outside)main.append(node('a',product.name,{href:'/de/p/'+product.sku}));
  if(outsideId)main.append(node('span',product.name,{'data-product-id':product.sku}));
  if(targets.some(t=>t.sku===other.sku))row(other,1);
  if(unrelated)row({sku:'9999998',name:'Anderer Artikel',pack:'200 g'},7);
  const document={readyState:notReady?'loading':'complete',querySelectorAll:s=>body.querySelectorAll(s),getElementById:()=>null};
  const context=vm.createContext({URL,document,location:{href:url},getComputedStyle:e=>({display:'block',visibility:'visible',opacity:'1',...e.style})});
  return JSON.parse(JSON.stringify(vm.runInContext(js+'('+JSON.stringify(targets)+')',context)));
}
test('separate cart page reads exact target rows and ignores unrelated cart contents',()=>{
  const r=fixture({targets:[product,other]});
  assert.equal(r.code,'CART_MATCH');
  assert.equal(r.ok,true);
  assert.deepEqual(r.quantities,[{sku:product.sku,quantity:3},{sku:other.sku,quantity:1}]);
  assert.equal(JSON.stringify(r).includes('9999998'),false);
  assert.equal(fixture({quantity:2}).code,'CART_MISMATCH');
});
test('no false verification from unsupported page, missing identity, ambiguity, conflict or hidden rows',()=>{
  for(const [options,code] of [
    [{url:'https://www.coop.ch/de/checkout'},'CART_URL_NOT_SUPPORTED'],
    [{url:'https://www.coop.ch.evil.example/de/cart'},'CART_URL_NOT_SUPPORTED'],
    [{url:'https://www.coop.ch/de/cart?x=1'},'CART_URL_NOT_SUPPORTED'],
    [{login:true},'CART_ACCOUNT_UNVERIFIED'],[{dialog:true},'CART_DIALOG_VISIBLE'],
    [{noHeading:true},'CART_SCOPE_UNKNOWN'],[{notReady:true},'CART_PAGE_NOT_READY'],
    [{unmarked:true},'CART_ITEM_SCOPE_UNKNOWN'],[{missingRow:true},'CART_ITEM_SCOPE_UNKNOWN'],
    [{duplicate:true},'CART_ITEM_SCOPE_UNKNOWN'],[{outside:true},'CART_ITEM_SCOPE_UNKNOWN'],
    [{hidden:true},'CART_ITEM_SCOPE_UNKNOWN'],[{wrongSku:true},'CART_ITEM_ID_CONFLICT'],
    [{wrongId:true},'CART_ITEM_ID_CONFLICT'],[{wrongTitle:true},'CART_ITEM_NAME_UNKNOWN'],
    [{wrongPack:true},'CART_ITEM_PACK_UNKNOWN'],[{unknownLabel:true},'CART_QUANTITY_LABEL_UNKNOWN'],
    [{extraQuantity:true},'CART_QUANTITY_UNKNOWN'],[{conflict:true},'CART_QUANTITY_CONFLICT']
  ]){
    const r=fixture(options);assert.equal(r.ok,false,JSON.stringify(options));assert.equal(r.code,code,JSON.stringify(options));
    assert.equal(Object.hasOwn(r,'quantities'),false);
  }
});
test('bounded targets and numbers only; no unknown product or malformed target accepted',()=>{
  assert.equal(fixture({targets:[product,product]}).code,'CART_TARGETS_INVALID');
  assert.equal(fixture({targets:[{...product,quantity:9}]}).code,'CART_TARGETS_INVALID');
  assert.match(fixture({missingRow:true}).diagnostic,/^M=\d{1,2},R=\d{1,2},L=\d{1,2},T=\d{1,2},Q=\d{1,2},I=\d{1,2},J=\d{1,2},H=\d{1,2},U=\d{1,2},N=\d{1,2},P=\d{1,2},W=\d{1,2},F=\d{1,2},S=\d{1,2}$/);
});

test('explicit SKU attributes provide identity without product links; conflicts and ambiguous scopes stop',()=>{
  for(const options of [{noLink:true},{noLink:true,childId:true},{queryLink:true}]){
    assert.equal(fixture(options).code,'CART_MATCH',JSON.stringify(options));
  }
  for(const [options,code] of [
    [{noLink:true,noId:true},'CART_ITEM_SCOPE_UNKNOWN'],
    [{queryLink:true,noId:true},'CART_ITEM_SCOPE_UNKNOWN'],
    [{hiddenLink:true,noId:true},'CART_ITEM_SCOPE_UNKNOWN'],
    [{noLink:true,wrongId:true},'CART_ITEM_SCOPE_UNKNOWN'],
    [{noLink:true,conflictingChild:true},'CART_ITEM_ID_CONFLICT'],
    [{noLink:true,outsideId:true},'CART_ITEM_SCOPE_UNKNOWN'],
    [{noLink:true,wrongTitle:true},'CART_ITEM_NAME_UNKNOWN'],
    [{noLink:true,wrongPack:true},'CART_ITEM_PACK_UNKNOWN'],
    [{noLink:true,unknownLabel:true},'CART_QUANTITY_LABEL_UNKNOWN']
  ]){
    const r=fixture(options);assert.equal(r.ok,false,JSON.stringify(options));assert.equal(r.code,code,JSON.stringify(options));
    assert.equal(Object.hasOwn(r,'quantities'),false);
  }
});
test('diagnostics distinguish missing link from ID and quantity candidates without exposing their content',()=>{
  const r=fixture({noLink:true,noId:true,unrelated:false});
  assert.equal(r.diagnostic,'M=1,R=1,L=0,T=0,Q=0,I=0,J=0,H=0,U=0,N=1,P=1,W=1,F=1,S=0');
  assert.match(fixture({queryLink:true,noId:true,unrelated:false}).diagnostic,/,H=1,U=1,/);
  assert.match(fixture({hiddenLink:true,noId:true,unrelated:false}).diagnostic,/,H=0,U=1,/);
  assert.equal(JSON.stringify(r).includes(product.name),false);
});

test('observed Coop cart title includes exact parenthesized compact pack; wrong size or name stops',()=>{
  const actual={combined:true,queryLink:true,childId:true};
  for(const opts of [actual,{...actual,combinedSpace:true}]) {
    assert.equal(fixture(opts).code,'CART_MATCH',JSON.stringify(opts));
  }
  for(const [opts,code] of [
    [{...actual,wrongPack:true},'CART_ITEM_PACK_UNKNOWN'],
    [{...actual,wrongPack:true,conflictingPack:true},'CART_ITEM_PACK_UNKNOWN'],
    [{...actual,wrongTitle:true},'CART_ITEM_NAME_UNKNOWN'],
    [{...actual,extraTitle:' extra'},'CART_ITEM_NAME_UNKNOWN'],
    [{...actual,noId:true,childId:false},'CART_ITEM_SCOPE_UNKNOWN']
  ]) {
    const r=fixture(opts);assert.equal(r.ok,false,JSON.stringify(opts));assert.equal(r.code,code,JSON.stringify(opts));
    assert.equal(Object.hasOwn(r,'quantities'),false);
  }
});
test('unlabelled quantity accepted only in a compact +/- widget within the exact cart row',()=>{
  const actual={combined:true,queryLink:true,paired:true,unknownLabel:true};
  const r=fixture(actual);
  assert.equal(r.code,'CART_MATCH');
  assert.match(r.diagnostic,/,F=0,S=1$/);
  assert.equal(fixture({...actual,semanticPair:true}).code,'CART_MATCH');
  assert.equal(fixture({...actual,quantity:2}).code,'CART_MISMATCH');
  for(const [opts,code] of [
    [{...actual,missingMinus:true},'CART_QUANTITY_LABEL_UNKNOWN'],
    [{...actual,removeInstead:true},'CART_QUANTITY_LABEL_UNKNOWN'],
    [{...actual,extraButton:true},'CART_QUANTITY_LABEL_UNKNOWN'],
    [{...actual,hiddenPlus:true},'CART_QUANTITY_LABEL_UNKNOWN'],
    [{...actual,rowPair:true},'CART_QUANTITY_LABEL_UNKNOWN'],
    [{...actual,extraQuantity:true},'CART_QUANTITY_UNKNOWN'],
    [{...actual,conflict:true},'CART_QUANTITY_CONFLICT']
  ]){
    const r=fixture(opts);assert.equal(r.ok,false,JSON.stringify(opts));assert.equal(r.code,code,JSON.stringify(opts));
    assert.equal(Object.hasOwn(r,'quantities'),false);
  }
});
