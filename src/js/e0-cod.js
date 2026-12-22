/* ===== القبض عند التسليم (تحصيلات الناقلين والموظفين) =====
   المبلغ المقبوض = دفعة من العميل (وصل استلام على فواتيره) + أمانة عند من قبضه حتى يورّدها.
   كل تحصيل سجل في مفتاح KV مشترك pst_cod. يُورَّد على دفعة أو أكثر، وأجرة الناقل المخصومة تُسجَّل تكلفة على الشحنة.
   المبلغ وأجرة الناقل بعملة القبض؛ لكل فاتورة: amt بعملة القبض و cv ما يعادله بعملة الفاتورة. */
const COD_K='pst_cod',CODS=()=>LS.get(COD_K,{});
function codSet(r){const M=CODS();M[r.id]=r;LS.set(COD_K,M)}
const codRems=r=>Array.isArray(r.rems)?r.rems:[];
const codHeld=r=>r2(num(r.amt)-codRems(r).reduce((a,x)=>a+num(x.net)+num(x.fee),0));
const codList=()=>Object.values(CODS()).filter(r=>r&&r.id);
function codRcDoc(r){if(!r.rc)return null;return (typeof ALL!=='undefined'&&ALL&&ALL.Rc&&ALL.Rc[r.rc])||RCL()[r.rc]||null}
const codRcVoid=r=>{const d=codRcDoc(r);return !!(d&&!rcValid(d))};
const codNoRc=r=>!r.rc||codRcVoid(r);
const codHolder=r=>r.holder==='car'?(r.car||_t("الناقل")):(r.by||_t("الموظف"));
const codSum=(L,fn)=>{const M={};L.forEach(r=>{const v=fn(r);if(v>.004)M[r.cur]=r2((M[r.cur]||0)+v)});return Object.entries(M).map(([c,v])=>fm(v,c)).join(' · ')};

/* ---------- توزيع المقبوض على فواتير الحمولة ---------- */
function codInvs(h,c){const L=shLinks(h),i=consIdx(h,c),out=[];
  Object.keys(L).forEach(code=>{if(!L[code].t.some(x=>x.i===i))return;const d=L[code].d,st=d.st||'draft';if(st==='draft'||st==='void')return;const rem=invRem(code,d);if(rem>.004)out.push({code:code,cur:d.cur||'$',rem:rem,date:d.date||''})});
  return out.sort((a,b)=>String(a.date).localeCompare(String(b.date))||a.code.localeCompare(b.code))}
/* eq: ما يعادله كامل المقبوض بعملة الفاتورة الأولى المختلفة (اختياري) */
function codAlloc(invs,amt,cur,eq){let left=r2(amt);const A=[];const icu0=(invs.find(x=>x.cur!==cur)||{}).cur;
  for(const x of invs){if(left<=.004)break;const same=x.cur===cur;let rate=same?1:(x.cur===icu0&&eq>0?eq/amt:curRate(cur,x.cur));if(!(rate>0))continue;
    let take=Math.min(left,r2(x.rem/rate)),cv=same?take:r2(take*rate);
    if(!same&&Math.abs(cv-x.rem)<=Math.max(.01,x.rem*.002))cv=x.rem;cv=Math.min(cv,x.rem);
    const e={inv:x.code,amt:r2(take),icu:x.cur,cv:r2(cv)};if(!same){if(x.cur===icu0&&eq>0&&take>=amt-.004)e.eq=String(eq);else e.rate=String(rate)}
    A.push(e);left=r2(left-take)}
  return A}

/* ---------- إنشاء وصل الاستلام ---------- */
async function codMakeRc(r){
  if(!can('rc'))return false;
  if(CL.u()){try{await loadAll()}catch(e){}}
  const h=SHS.get()[r.ship],c=h&&(h.cons||[]).find(x=>x.id===r.cid);
  const invs=c?codInvs(h,c):[],A=codAlloc(invs,num(r.amt),r.cur,num(r.eq));
  const mk=no=>{const al=A.map(e=>{const o={inv:e.inv,amt:e.amt};if(e.icu!==r.cur){o.icu=e.icu;o.cv=e.cv;if(e.eq)o.eq=e.eq;else if(e.rate)o.rate=e.rate}const f0=rcFxSv(e.inv,e.amt,r.cur);if(f0){o.sv=f0.sv;o.scu=f0.scu;if(f0.est)o.est=1}return o});
    return{no:no,date:r.date,from:r.cust,phone:(findCust(r.cust)||{}).phone||'',type:'money',amt:String(r.amt),cur:r.cur,method:'cash',ref:r.dl,for:_t("تحصيل عند التسليم")+' — '+r.ship,inv:al.map(e=>e.inv).join(', '),bl:(h&&h.bl)||'',emp:(ME&&ME.name)||'',notes:r.holder==='car'?_t("قبضه الناقل")+': '+codHolder(r):'',why:'',void:false,items:[{}],alApplied:al,applied:al.length>0,lang:S.lang,ts:Date.now(),code:no,rcv:r.cust,t:r2(num(r.amt)),st:'valid',pd:0}};
  let no=rnextNo(),d;
  if(CL.u()){
    for(let a=0;a<3;a++){try{no=(await api('rnext')).code;d=mk(no);await api('rsave',{code:no,d:d,isNew:true});break}
      catch(e){d=null;if(e.message!=='exists')break}}
    if(!d){toast(_t("تعذّر إنشاء وصل الاستلام — أنشئه لاحقاً من «تحصيلات التسليم»"),'err');return false}
  }else d=mk(no);
  const D=RCL();D[no]=d;LS.set('pst_rc',D);const m=no.match(/^RC-(\d+)$/i);if(m&&+m[1]>LS.get('pst_rseq',0))LS.set('pst_rseq',+m[1]);
  r.rc=no;codSet(r);
  const done=[];for(const e of d.alApplied){if(await adjInvoice(e.inv,e.cv!=null?e.cv:e.amt,no,true))done.push(e)}
  if(done.length!==d.alApplied.length){d.alApplied=done;d.applied=done.length>0;d.inv=done.map(e=>e.inv).join(', ');d.ts=Date.now();const D2=RCL();D2[no]=d;LS.set('pst_rc',D2);if(CL.u()){try{await api('rsave',{code:no,d:d,isNew:false})}catch(e){if(e.net)qAdd('rsave',no,{d:d,isNew:false})}}}
  if(typeof ALL!=='undefined'&&ALL&&ALL.Rc)ALL.Rc[no]=d;try{refInv()}catch(e){}
  logAct('حفظ وصل',no+' · '+fm(num(r.amt),r.cur));return true}

/* ---------- خانة القبض داخل نافذة التسليم ---------- */
const codCarNames=()=>[...new Set(codList().map(r=>r.car).filter(Boolean))];
function codBoxHtml(h,c){const invs=codInvs(h,c),due={};invs.forEach(x=>due[x.cur]=r2((due[x.cur]||0)+x.rem));
  const dk=Object.keys(due),cur=dk[0]||h.cur||'$',cars=codCarNames();
  return `<div class="cod" id="codBox"><label class="codSw"><input type="checkbox" id="cod_on"><b>${_t("تم قبض مبلغ عند التسليم")}</b>${dk.length&&can('bal')?`<small>${_t("المطلوب")}: ${dk.map(k=>fm(due[k],k)).join(' + ')}</small>`:''}</label>
  <div class="rg" id="cod_f" hidden><label>${_t("المبلغ المقبوض")}<input id="cod_amt" inputmode="decimal" dir="ltr" placeholder="0.00"></label><label>${_t("العملة")}<select id="cod_cur" class="curSel">${curOpts(cur)}</select></label>
  <label id="cod_eqw" hidden><span id="cod_eql"></span><input id="cod_eq" inputmode="decimal" dir="ltr"></label>
  <label>${_t("من قبضه")}<select id="cod_holder"><option value="car">${_t("الناقل")}</option><option value="staff">${_t("موظف الشركة")}</option></select></label>
  <label class="w2" id="cod_carw">${_t("اسم الناقل")}<input id="cod_car" list="codCars" autocomplete="off" value="${esc(cars[cars.length-1]||'')}"></label><datalist id="codCars">${cars.map(n=>`<option value="${esc(n)}">`).join('')}</datalist></div>
  <p class="hint" id="cod_hint" hidden></p></div>`}
function codBoxSync(prefill){const on=$('cod_on');if(!on||!SH||!SH.cons[SH.dlOpen])return;$('cod_f').hidden=!on.checked;$('cod_hint').hidden=!on.checked;$('dl_save').textContent=on.checked?_t("تسجيل التسليم والقبض"):_t("تسجيل التسليم وإنشاء وصل");if(!on.checked)return;
  const invs=codInvs(SH,SH.cons[SH.dlOpen]),cur=$('cod_cur').value,amt=num($('cod_amt').value),icu=(invs.find(x=>x.cur!==cur)||{}).cur;
  $('cod_eqw').hidden=!icu;$('cod_carw').hidden=$('cod_holder').value!=='car';
  if(icu){$('cod_eql').textContent=_t("يعادل بعملة الفاتورة")+' ('+icu+')';const e=$('cod_eq');if(prefill||!e.dataset.u){const rt=curRate(cur,icu);e.value=rt>0&&amt>0?r2(amt*rt):''}}else $('cod_eq').value='';
  $('cod_hint').textContent=!can('rc')?_t("يُحفظ التحصيل الآن، ويُنشئ المحاسب وصل الاستلام"):!invs.length?_t("لا توجد فاتورة صادرة غير مسددة لهذه الحمولة — يُسجَّل المبلغ رصيداً دائناً للعميل"):_t("سيُنشأ وصل استلام للعميل تلقائياً، ويبقى المبلغ أمانة عند من قبضه حتى يورّده")}
/* قراءة الخانة قبل حفظ التسليم: null = لا قبض، false = خطأ في الإدخال */
function codRead(){const on=$('cod_on');if(!on||!on.checked)return null;
  const amt=r2(num($('cod_amt').value)),cur=$('cod_cur').value,holder=$('cod_holder').value,car=$('cod_car').value.trim();
  if(!(amt>0)){bad($('cod_amt'),_t("اكتب مبلغاً أكبر من صفر"));return false}
  if(holder==='car'&&!car){bad($('cod_car'),_t("اكتب اسم الناقل"));return false}
  const invs=codInvs(SH,SH.cons[SH.dlOpen]),need_=invs.some(x=>x.cur!==cur),eq=need_?r2(num($('cod_eq').value)):0;
  if(need_&&!(eq>0)){bad($('cod_eq'),_t("اكتب ما يعادل المبلغ بعملة الفاتورة"));return false}
  return{amt:amt,cur:cur,holder:holder,car:holder==='car'?car:'',eq:eq||''}}
function codDueAfter(h,c,F){const invs=codInvs(h,c),A=F?codAlloc(invs,F.amt,F.cur,num(F.eq)):[],M={};
  invs.forEach(x=>{const paid=A.filter(e=>e.inv===x.code).reduce((a,e)=>a+e.cv,0),v=r2(x.rem-paid);if(v>.004)M[x.cur]=r2((M[x.cur]||0)+v)});return Object.entries(M)}
async function codCreate(F,x){const c=SH.cons.find(k=>(k.dl||[]).some(y=>y.no===x.no));if(!c)return;
  const r=Object.assign({id:'cod'+Date.now().toString(36)+Math.random().toString(36).slice(2,5),ship:SH.code,cid:c.id,cust:c.cust,dl:x.no,date:x.date,by:(ME&&ME.name)||'',rc:'',rems:[],ts:Date.now()},F);
  codSet(r);logAct('قبض عند التسليم',x.no+' · '+SH.code+' · '+fm(r.amt,r.cur)+' · '+codHolder(r));
  if(can('rc'))await codMakeRc(r)}

/* ---------- سجل التحصيلات والتوريد ---------- */
let CODF='open',CODR='';
function codOpen(){if(!(can('rc')||can('deliver')||can('bal'))){need('rc');return}CODR='';CODF='open';$('mCod').classList.add('on');codDraw();if(CL.u())loadAll().then(()=>{if($('mCod').classList.contains('on')&&!CODR)codDraw()}).catch(()=>{})}
const codFeePending=r=>codRems(r).some(x=>num(x.fee)>0&&!x.costed);
function codDraw(){const L=codList().sort((a,b)=>(b.ts||0)-(a.ts||0)),open=L.filter(r=>codHeld(r)>.004||codNoRc(r)||codFeePending(r)),V=CODF==='open'?open:L;
  const by={};L.forEach(r=>{if(codHeld(r)>.004)(by[codHolder(r)]=by[codHolder(r)]||[]).push(r)});
  $('codSum').innerHTML=Object.keys(by).length?Object.entries(by).map(([n,l])=>`<div class="codT"><small>${_t("في ذمة")} ${esc(n)}</small><b>${codSum(l,codHeld)}</b></div>`).join(''):`<p class="hint">${_t("لا توجد مبالغ بانتظار التوريد")}</p>`;
  document.querySelectorAll('#codSeg button').forEach(b=>b.setAttribute('aria-pressed',b.dataset.cf2===CODF?'true':'false'));
  $('codList').innerHTML=V.length?V.map(r=>{const held=codHeld(r),nr=codNoRc(r);
    return `<article class="codR" data-cr="${esc(r.id)}"><div class="codH"><div><b>${esc(r.cust)}</b><small><bdi dir="ltr">${esc(r.ship)} · ${esc(r.dl)} · ${esc(r.date)}</bdi></small></div><div class="codA"><b>${fm(num(r.amt),r.cur)}</b><span class="bd ${held>.004?'s-partial':'s-paid'}">${held>.004?_t("لم يُورَّد")+(held<num(r.amt)-.004?' '+fm(held,r.cur):''):_t("وُرِّد")}</span></div></div>
    <div class="codI">${_t("قبضه")}: ${esc(codHolder(r))}${r.rc&&!codRcVoid(r)?` · ${_t("الوصل")} <bdi dir="ltr">${esc(r.rc)}</bdi>`:` · <span class="codW">${codRcVoid(r)?_t("الوصل ملغى"):_t("بلا وصل استلام")}</span>`}</div>
    ${codRems(r).map(x=>`<div class="codI">${_t("توريد")} <bdi dir="ltr">${esc(x.date)}</bdi>: ${fm(num(x.net),r.cur)}${num(x.fee)>0?` · ${_t("أجرة الناقل")} ${fm(num(x.fee),r.cur)}${x.costed?'':` <span class="codW">(${_t("لم تُسجَّل تكلفة")})</span>`}`:''}</div>`).join('')}
    ${CODR===r.id?codRemForm(r):`<div class="codB">${held>.004&&can('rc')?`<button type="button" class="b1" data-ca="rem">${_t("استلمت المبلغ")}</button>`:''}${nr&&can('rc')?`<button type="button" class="b2" data-ca="rc">${_t("إنشاء وصل استلام")}</button>`:''}${codFeePending(r)&&can('cost')?`<button type="button" class="b2" data-ca="fee">${_t("تسجيل الأجرة تكلفة")}</button>`:''}</div>`}</article>`}).join(''):`<div class="kbE">${_t("لا توجد تحصيلات")}</div>`}
function codRemForm(r){const held=codHeld(r);
  return `<div class="codF"><div class="rg">${r.holder==='car'?`<label>${_t("أجرة الناقل المخصومة")}<input id="cr_fee" inputmode="decimal" dir="ltr" placeholder="0"></label>`:''}<label>${_t("المبلغ المستلم فعلياً")}<input id="cr_net" inputmode="decimal" dir="ltr" value="${held}"></label><label>${_t("طريقة الاستلام")}<select id="cr_method">${Object.keys(RM).map(k=>`<option value="${k}">${esc(Lt(RM[k]))}</option>`).join('')}</select></label><label>${_t("التاريخ")}<input type="date" id="cr_date" value="${shToday()}"></label></div>
  <p class="hint" id="cr_hint"></p><div class="codB"><button type="button" class="b1" data-ca="remsave">${_t("حفظ التوريد")}</button><button type="button" class="b2" data-ca="remx">${_t("إلغاء")}</button></div></div>`}
function codRemSync(r,fromFee){const held=codHeld(r),fe=$('cr_fee');if(fromFee&&fe)$('cr_net').value=Math.max(0,r2(held-num(fe.value)));
  const left=r2(held-num($('cr_net').value)-(fe?num(fe.value):0));$('cr_hint').textContent=left>.004?_t("يبقى بذمته")+' '+fm(left,r.cur):left<-.004?_t("المجموع أكبر من المبلغ المقبوض"):_t("يُغلق التحصيل بالكامل")}
/* أجرة الناقل → بند تكلفة على الشحنة ومسدَّد (خُصم من المقبوض) */
async function codCostFee(r,x){if(!can('cost')||!(num(x.fee)>0)||x.costed)return false;
  const h=SHS.get()[r.ship];if(!h)return false;const sc=h.cur||'$',rt=r.cur===sc?0:curRate(r.cur,sc),id='kc'+x.id;
  const ok=await shPatch(r.ship,d=>{if(d.costs.some(c=>c.id===id))return;const o={id:id,type:'نقل داخلي',desc:_t("أجرة الناقل (خُصمت من التحصيل)")+' — '+r.dl,sup:codHolder(r),date:x.date,amt:String(num(x.fee)),cur:r.cur,cid:(d.cons||[]).some(c=>c.id===r.cid)?r.cid:'',pays:[]};if(rt>0)o.fx=String(rt);cstSetPaid(o,true,x.date);d.costs.push(o)});
  if(ok){x.costed=true;codSet(r)}return ok}
async function codRemSave(r){if(!need('rc'))return;const held=codHeld(r),fee=$('cr_fee')?r2(num($('cr_fee').value)):0,net=r2(num($('cr_net').value));
  if(fee<0||net<0||!(fee+net>0)){bad($('cr_net'),_t("اكتب مبلغاً أكبر من صفر"));return}if(fee+net>held+.004){bad($('cr_net'),_t("المجموع أكبر من المبلغ المقبوض"));return}
  const x={id:Date.now().toString(36),date:$('cr_date').value||shToday(),net:net,fee:fee,method:$('cr_method').value,by:(ME&&ME.name)||''};
  r.rems=codRems(r).concat([x]);codSet(r);CODR='';logAct('توريد تحصيل',r.ship+' · '+r.cust+' · '+fm(net,r.cur)+(fee?' + '+fm(fee,r.cur):''));
  if(fee>0&&!(await codCostFee(r,x)))toast(_t("حُفظ التوريد، وأجرة الناقل لم تُسجَّل تكلفة بعد"),'err');else toast(_t("تم حفظ التوريد"));codDraw()}

document.addEventListener('click',async e=>{const t=e.target;if(!t.closest)return;
  if(t.closest('[data-cod]')){codOpen();return}
  if(!t.closest('#mCod'))return;
  const sg=t.closest('[data-cf2]');if(sg){CODF=sg.dataset.cf2;CODR='';codDraw();return}
  const b=t.closest('[data-ca]');if(!b)return;const r=CODS()[b.closest('[data-cr]').dataset.cr];if(!r)return;const a=b.dataset.ca;
  if(a==='rem'){CODR=r.id;codDraw();codRemSync(r);const i=$('cr_fee')||$('cr_net');i.focus()}
  else if(a==='remx'){CODR='';codDraw()}
  else if(a==='remsave'){b.disabled=true;await codRemSave(r)}
  else if(a==='rc'){b.disabled=true;if(await codMakeRc(r))toast(_t("تم حفظ الوصل")+' '+r.rc);codDraw()}
  else if(a==='fee'){b.disabled=true;for(const x of codRems(r))if(num(x.fee)>0&&!x.costed)await codCostFee(r,x);codDraw()}});
document.addEventListener('input',e=>{const id=e.target.id;
  if(id==='cod_amt')codBoxSync(false);else if(id==='cod_eq')e.target.dataset.u='1';
  else if((id==='cr_fee'||id==='cr_net')&&CODR){const r=CODS()[CODR];r&&codRemSync(r,id==='cr_fee')}});
document.addEventListener('change',e=>{const id=e.target.id;if(id==='cod_on'||id==='cod_holder')codBoxSync(false);else if(id==='cod_cur'){$('cod_eq').dataset.u='';codBoxSync(true)}});
