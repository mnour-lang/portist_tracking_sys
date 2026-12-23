/* ===== تخليص الذمم المالية: آخر مرحلة — مراجعة القيم ثم تثبيتها وترحيل الشحنة ===== */
let FCARM='';
const fcView=()=>{const o=SHS.get()[SH.code]||{};return Object.assign({},o,SH,{costs:o.costs||SH.costs||[],fin:o.fin,cons:SH.cons||[]})};
function fcCheck(h){const F=shFin(h),block=[],warn=[];
  const dr=Object.entries(shLinks(h)).filter(([k,e])=>(e.d.st||'draft')==='draft').map(x=>x[0]);
  if(dr.length)block.push(_t("فواتير مسودة — أصدرها أو احذفها")+': '+dr.map(iso).join('، '));
  if(F.lines.some(x=>x.miss&&!x.auto))block.push(_t("تكلفة بعملة أخرى بلا سعر صرف — أدخل السعر من صفحة التكاليف"));
  if(F.fxInv.some(f=>!(f.rate>0)))block.push(_t("فاتورة بعملة أخرى بلا سعر صرف — أدخل السعر من صفحة التكاليف"));
  const drT=_t("فواتير مسودة لم تُصدر");shPending(h).forEach(x=>{if(x.indexOf(drT)!==0)warn.push(x)});
  if(can('rc')||can('deliver')||can('bal')){const L=codList().filter(r=>r.ship===h.code&&codHeld(r)>.004);if(L.length)warn.push(_t("تحصيلات لم تُورَّد")+': '+L.map(r=>codHolder(r)+' '+fm(codHeld(r),r.cur)).join(' · '))}
  if(can('cost')&&!(h.costs||[]).length)warn.push(_t("لا توجد تكاليف مسجلة لهذه الشحنة"));
  return{F:F,block:block,warn:warn}}
function fcNums(h,F){const T=F.T,cu=F.cur,c=(l,v)=>`<div><span>${l}</span><b dir="ltr">${fm(v,esc(cu))}</b></div>`;
  let x=c(_t("أجرة الشحن"),num(h.freight));
  if(can('bal'))x+=c(_t("المفوتر"),T.inv)+c(_t("المحصَّل"),T.col)+c(_t("المتبقي على العملاء"),T.out);
  if(can('cost'))x+=c(_t("التكاليف"),T.cost)+c(_t("غير مدفوع للموردين"),T.unpaidM)+c(_t("صافي الربح"),T.net);
  return `<div class="fcN">${x}</div>`+(F.other.length?`<p class="hint">${_t("مبالغ بعملات أخرى غير مشمولة")}: ${esc(F.other.join(' · '))}</p>`:'')}
const fcList=(t,L,cl)=>L.length?`<div class="fcL ${cl}"><b>${t}</b><ul>${L.map(x=>`<li>${esc(x)}</li>`).join('')}</ul></div>`:'';
function shCloseBox(){const box=$('shClose');if(!box||!SH)return;
  if(SH._new||!SH.cons.length||shStat(SH)!=='dn'){box.innerHTML='';return}
  const h=fcView(),C=fcCheck(h),re=(SH.reopen||[]).slice(-1)[0];
  if(SH.posted){const cl=shClosed(SH),P=shPending(h);
    box.innerHTML=`<section class="fcBox done"><h4>${UIC('lock')} ${cl?_t("القيم المالية مثبتة والشحنة مُرحَّلة"):_t("الشحنة مُرحَّلة دون تخليص ذممها")}</h4>`+
      (cl?`<p class="hint">${_t("ثبّتها")} ${esc(SH.fc.by||'')} — <bdi dir="ltr">${esc(SH.fc.at||'')}</bdi></p>`:`<p class="hint">${_t("رُحِّلت قبل إضافة مرحلة التخليص. لتثبيت قيمها يعيد المدير فتحها ثم تُخلَّص")}.</p>`)+
      fcNums(h,C.F)+fcList(_t("ما بقي للتحصيل أو السداد"),P,'warn')+`</section>`;return}
  const armed=FCARM===SH.code;
  box.innerHTML=`<section class="fcBox"><h4>${_t("تخليص الذمم المالية")}</h4><p class="hint">${_t("عدّل أجرة الشحن وحصص العملاء والفواتير والتكاليف كما يلزم، ثم ثبّت القيم لترحيل الشحنة")}.</p>`+
    (re?`<p class="hint">${_t("أعاد فتحها")} ${esc(re.by||'')} — <bdi dir="ltr">${esc(re.at||'')}</bdi></p>`:'')+
    fcNums(h,C.F)+fcList(_t("يجب معالجته قبل الترحيل"),C.block,'bad')+fcList(_t("للمراجعة، ولا يمنع الترحيل"),C.warn,'warn')+
    (!C.block.length&&!C.warn.length?`<p class="fcOk">✓ ${_t("لا معلّقات، القيم جاهزة للتثبيت")}</p>`:'')+
    (can('post')?`<button type="button" class="b1" id="sh_fc"${C.block.length?' disabled':''}>${armed?_t("تأكيد: تثبيت القيم وترحيل الشحنة؟"):_t("تثبيت القيم وترحيل الشحنة")}</button>`:`<p class="hint">${_t("الترحيل يحتاج صلاحية الترحيل")}.</p>`)+`</section>`}
async function fcPost(){if(!need('post')||!SH||SH.posted||shStat(SH)!=='dn')return;const code=SH.code;
  if(FCARM!==code){FCARM=code;shCloseBox();setTimeout(()=>{if(FCARM===code){FCARM='';if(SH&&SH.code===code)shCloseBox()}},5000);return}
  FCARM='';await loadAll();if(!await shSave(true))return;
  const h=fcView(),C=fcCheck(h);if(C.block.length){toast(C.block[0],'err');shCloseBox();return}
  const T=C.F.T,fc={at:shToday(),by:ME?ME.name:'',cur:C.F.cur,freight:num(h.freight),inv:T.inv,col:T.col,invs:Object.keys(shLinks(h))};
  if(can('cost')){fc.cost=T.cost;fc.net=T.net}
  const hist=SH.hist;SH.posted=true;SH.postedAt=fc.at;SH.postedBy=fc.by;SH.fc=fc;SH.hist=(SH.hist||[]).filter(x=>x.st!=='fs').concat([{st:'fs',date:fc.at}]);
  if(await shSave(true)){logAct('تخليص وترحيل شحنة',code);toast(_t("ثُبِّتت القيم المالية ورُحِّلت الشحنة")+' '+code)}
  const s=SHS.get()[code];
  if(!s||!s.fc){SH.posted=false;delete SH.postedAt;delete SH.postedBy;delete SH.fc;SH.hist=hist;shRender()}}
$('shClose').addEventListener('click',e=>{if(e.target.closest('#sh_fc'))fcPost()});
/* فواتير الشحنة المثبتة: يمنعها الخادم أيضاً، وهذا للتنبيه المبكر والعمل دون اتصال */
function fcInvWhy(code,d){const old=shAI()[code]||LS.get('pst_inv',{})[code]||null,L=Object.values(SHS.get()).filter(shClosed);if(!L.length)return'';
  const ships=[d&&d.ship,old&&old.ship].filter(Boolean);[d,old].forEach(x=>{if(x&&x.note&&x.ref){const r=shAI()[x.ref];if(r&&r.ship)ships.push(r.ship)}});
  const hit=L.find(s=>ships.indexOf(s.code)>=0||(s.fc.invs||[]).indexOf(code)>=0);if(!hit)return'';
  if(d&&old){const dead=x=>x.st==='void'?2:(x.st||'draft')==='draft'?1:0;if(num(d.t)===num(old.t)&&(d.cur||'')===(old.cur||'')&&(d.ship||'')===(old.ship||'')&&(d.cons||'')===(old.cons||'')&&dead(d)===dead(old))return''}
  return _t("الشحنة مُرحَّلة — القيم المالية مثبتة، ويعيد فتحها المدير")+' ('+hit.code+')'}
