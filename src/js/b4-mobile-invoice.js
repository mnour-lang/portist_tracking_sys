/* محرّر الفاتورة على الموبايل: بطاقات قابلة للطي فوق جدول البنود نفسه (لا تغيير في البيانات ولا في الطباعة) */
const MO=new WeakSet(),MC=new WeakSet(),mfM=()=>matchMedia('(max-width:700px)').matches;
const MF_CH='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 9 6 6 6-6"/></svg>';
function mhOpen(r){if(MO.has(r))return true;if(MC.has(r))return false;if(!((r.name||'').trim())){MO.add(r);return true}return false}
function mhDecorate(){
  const V=S.cols.filter(c=>c.v),T=_t("الإجمالي");
  [...$('rows').rows].forEach((tr,i)=>{
    const r=S.rows[i];if(!r)return;tr.classList.add('mc');
    const tds=[...tr.cells];
    V.forEach((c,j)=>{if(tds[j])tds[j].dataset.l=_t(c.l)});
    if(tds[V.length])tds[V.length].dataset.l=T;
    const o=mhOpen(r);tr.dataset.o=o?'1':'0';
    const td=document.createElement('td');td.className='mfh';
    td.innerHTML='<button type="button" class="mhb" data-mh="'+i+'" aria-expanded="'+o+'"><span class="mhi">'+(i+1)+'</span><span class="mhn"></span><span class="mht"></span>'+MF_CH+'</button>';
    tr.insertBefore(td,tr.firstChild)});
  mfPv.querySelector('span').textContent=_t("معاينة الفاتورة");mfBk.textContent=_t("رجوع للتعديل");mhSync()}
function mhSync(){
  [...$('rows').rows].forEach((tr,i)=>{const r=S.rows[i],b=tr.querySelector('.mhb');if(!b||!r)return;
    const nm=(r.name||'').trim(),n=b.querySelector('.mhn');n.textContent=nm||_t("بند جديد");n.classList.toggle('e',!nm);
    const t=tr.querySelector('td.t');b.querySelector('.mht').textContent=t?t.textContent:''})}
const _mfRender=render;render=function(){_mfRender.apply(this,arguments);mhDecorate()};
const _mfCalc=calc;calc=function(){_mfCalc.apply(this,arguments);mhSync()};
$('rows').addEventListener('click',e=>{const b=e.target.closest('.mhb');if(!b)return;
  const i=+b.dataset.mh,r=S.rows[i],tr=b.closest('tr'),o=tr.dataset.o!=='1';
  if(o){MC.delete(r);MO.add(r)}else{MO.delete(r);MC.add(r)}
  tr.dataset.o=o?'1':'0';b.setAttribute('aria-expanded',o);
  if(o){const f=tr.querySelector('input');if(f&&mfM()&&!ILOCK)f.focus({preventScroll:true});tr.scrollIntoView({block:'nearest',behavior:'smooth'})}});
$('bAdd').addEventListener('click',()=>{if(!mfM())return;const n=S.rows.length-1,tr=$('rows').rows[n];if(!tr)return;
  [...$('rows').rows].forEach((x,i)=>{if(i===n)return;const r=S.rows[i];MO.delete(r);MC.add(r);x.dataset.o='0';const b=x.querySelector('.mhb');b&&b.setAttribute('aria-expanded','false')});
  const f=tr.querySelector('input');tr.scrollIntoView({block:'center',behavior:'smooth'});f&&f.focus({preventScroll:true})});
/* معاينة */
var mfPv=document.createElement('button');mfPv.type='button';mfPv.id='mfPv';
mfPv.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/></svg><span></span>';
mfPv.querySelector('span').textContent=_t("معاينة الفاتورة");
var mfBk=document.createElement('button');mfBk.type='button';mfBk.id='mfBack';mfBk.textContent=_t("رجوع للتعديل");
$('sheet').querySelector('.grand').after(mfPv);document.body.appendChild(mfBk);
function mfPrev(on){document.body.classList.toggle('mfPrev',on);paper(on);fitZoom();window.scrollTo(0,0)}
mfPv.addEventListener('click',()=>mfPrev(true));mfBk.addEventListener('click',()=>mfPrev(false));
const _mfSet=setMode;setMode=function(){document.body.classList.remove('mfPrev');paper(0);return _mfSet.apply(this,arguments)};
const _mfFp=fitPrint;fitPrint=function(){const p=document.body.classList.contains('mfPrev');document.body.classList.add('mfPrev');try{return _mfFp.apply(this,arguments)}finally{if(!p)document.body.classList.remove('mfPrev')}};
