/* ===== ربط الفاتورة بالحمولة: واجهة صفحة الفاتورة + لوحة مراجعة الفواتير القديمة =====
   الربط الأساسي بمعرّف الحمولة (d.cons) وليس بالاسم التجاري؛ المحرك في shLinks (40-shipments.js). */
function lkDraw(){const sel=$('lkShip');if(!sel)return;const D=SHS.get(),codes=Object.keys(D).sort().reverse();
  sel.innerHTML='<option value="">'+esc(_t("بدون شحنة"))+'</option>'+codes.map(c=>`<option value="${esc(c)}">${esc(c)}</option>`).join('')+(S.ship&&!D[S.ship]?`<option value="${esc(S.ship)}">${esc(S.ship)}</option>`:'');
  sel.value=S.ship||'';lkCons()}
function lkCons(){const h=SHS.get()[$('lkShip').value],cs=$('lkCons'),legacy=!!(h&&!S.cons);
  cs.innerHTML='<option value="">'+esc(h?_t("غير محددة (مطابقة بالاسم)"):'—')+'</option>'+((h&&h.cons)||[]).map(c=>`<option value="${esc(c.id)}">${esc(c.cust||'—')}${c.goods?' · '+esc(c.goods):''}</option>`).join('');
  cs.value=S.cons||'';if(cs.value!==(S.cons||''))cs.value='';cs.disabled=!h;
  $('lkHint').textContent=!h?_t("اختياري: اربط الفاتورة بحمولة لتدخل في ربحية الشحنة. الفاتورة غير المرتبطة بشحنة تُسجَّل عليها التكاليف مباشرة من قسم التكاليف"):legacy?_t("الربط بالاسم فقط: اختر الحمولة لتثبيت الربط حتى لو تغيّر الاسم التجاري"):''}
$('lkShip').addEventListener('change',()=>{S.ship=$('lkShip').value;S.cons='';lkCons();markDirty()});
$('lkCons').addEventListener('change',()=>{S.cons=$('lkCons').value;const h=SHS.get()[S.ship],c=h&&(h.cons||[]).find(x=>x.id===S.cons);if(c&&!$('rcv').value.trim()){$('rcv').value=c.cust||''}lkCons();markDirty()});
{const _sm=setMode;setMode=function(m){_sm.apply(this,arguments);if(m==='i')lkDraw()}}

/* حفظ الربط على فاتورة موجودة (حتى المصدرة) دون المساس بمحتواها */
async function lkSave(code,ship,cons){let d;
  if(CL.u()){const j=await api('get',{code});d=j&&j.d}else d=lsInv()[code];
  if(!d)return false;d.ship=ship;d.cons=cons;let r=null;
  if(CL.u())r=await api('save',{code:code,d:d,isNew:false,bv:d.ver});
  const D=LS.get('pst_inv',{});if(D[code]){D[code].ship=ship;D[code].cons=cons;if(r&&r.ver!=null)D[code].ver=r.ver;LS.set('pst_inv',D)}
  if(ALL&&ALL.I&&ALL.I[code]){ALL.I[code].ship=ship;ALL.I[code].cons=cons;if(r&&r.ver!=null)ALL.I[code].ver=r.ver}
  IXV++;return true}
function lkReview(){const AI=shAI(),SH_=SHS.get(),A=[],B=[],ids={};
  Object.values(SH_).forEach(h=>(h.cons||[]).forEach(c=>{if(c.id)ids[c.id]=1}));
  Object.keys(AI).forEach(code=>{const d=AI[code];if(!d||(d.st||'draft')==='void')return;
    if(d.cons){if(!ids[d.cons])B.push({code:code,d:d,h:SH_[d.ship]||null,why:'dangling'});return}
    const h=SH_[d.ship];if(!d.ship||!h)return;const e=shLinks(h)[code];
    if(e&&e.how==='inv')return;
    if(e&&e.how==='name'&&e.t.length===1)A.push({code:code,d:d,h:h,ci:e.t[0].i});else B.push({code:code,d:d,h:h,why:e?'multi':'none'})});
  return{A:A,B:B}}
function lkPanel(){if(!can('inv'))return '';const R=lkReview();if(!R.A.length&&!R.B.length)return '';
  const why={dangling:_t("الحمولة المرتبطة لم تعد موجودة"),multi:_t("أكثر من حمولة لنفس العميل"),none:_t("لا حمولة بهذا الاسم في الشحنة")};
  const opts=h=>'<option value="">—</option>'+((h&&h.cons)||[]).map(c=>`<option value="${esc(c.id)}">${esc(c.cust||'—')}${c.goods?' · '+esc(c.goods):''}</option>`).join('');
  return `<details class="lkRv" open style="margin:0 0 14px;border:1px solid var(--line);border-radius:10px;padding:10px 14px;background:#fffbea"><summary style="cursor:pointer;font-weight:700">${_t("مراجعة ربط الفواتير بالحمولات")} — ${R.A.length+R.B.length}</summary>`+
   (R.A.length?`<p style="margin:8px 0">${R.A.length} ${_t("فاتورة مرتبطة بالاسم فقط وتطابق حمولة واحدة بوضوح")} <button type="button" class="b1" data-lk="fix" style="padding:3px 12px">${_t("تثبيت الربط للكل")}</button></p>`:'')+
   (R.B.length?`<p style="margin:8px 0 4px">${_t("فواتير تحتاج تحديد الحمولة يدوياً")}:</p><div class="shScroll"><table class="ccT"><thead><tr><th>${_t("الفاتورة")}</th><th>${_t("العميل")}</th><th>${_t("الشحنة")}</th><th>${_t("السبب")}</th><th>${_t("الحمولة")}</th><th></th></tr></thead><tbody>`+R.B.map(r=>`<tr data-lkc="${esc(r.code)}"><td dir="ltr"><b>${esc(r.code)}</b></td><td>${esc(r.d.rcv||'—')}</td><td dir="ltr">${esc(r.d.ship||'—')}</td><td>${why[r.why]}</td><td>${r.h?`<select data-lksel>${opts(r.h)}</select>`:'—'}</td><td>${r.h?`<button type="button" class="b2" data-lk="one" style="padding:3px 10px">${_t("ربط")}</button>`:''}</td></tr>`).join('')+'</tbody></table></div>':'')+'</details>'}
$('cc').addEventListener('click',async e=>{const b=e.target.closest('[data-lk]');if(!b)return;if(!need('inv'))return;
  if(b.dataset.lk==='fix'){const R=lkReview();let n=0;b.disabled=true;
    try{for(const r of R.A){const c=r.h.cons[r.ci];if(await lkSave(r.code,r.d.ship,c.id))n++}}catch(er){toast(er.message,'err')}
    if(n){logAct('تثبيت ربط الفواتير بالحمولات',String(n));toast(_t("تم تثبيت الربط")+' '+n)}ccDraw()}
  else if(b.dataset.lk==='one'){const tr=b.closest('tr[data-lkc]'),v=tr.querySelector('[data-lksel]').value;if(!v){bad(tr.querySelector('[data-lksel]'),_t("اختر الحمولة"));return}
    const code=tr.dataset.lkc,d=shAI()[code];b.disabled=true;
    try{if(await lkSave(code,d.ship,v)){logAct('ربط فاتورة بحمولة',code);toast(_t("تم الربط"))}}catch(er){toast(er.message,'err')}ccDraw()}});
