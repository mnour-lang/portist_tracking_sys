/* ===== تجربة الاستخدام: لوحة الشحنات (كانبان) + لوحة التفاصيل الجانبية + لوحة الأوامر ===== */

/* ---------- لوحة الشحنات ---------- */
let SHV=LS.get('pst_shv',navigator.webdriver?'t':'b'),DRW='';
const SHB_ST=['ld','tr','ar','cu','fs','dn'],DR_ST=['ld','tr','ar','cu','dn','fs'];
function shCard(h,today){
  const st=shStage(h),n=h.cons.length,dn=h.cons.filter(c=>dlKey(c)==='full').length,
    days=h.eta?Math.floor((new Date(today)-new Date(h.eta))/864e5):0,late=!!h.eta&&days>0&&(st==='ld'||st==='tr'),
    pct=n?Math.round(dn/n*100):0,mv=can('ship')&&!shLocked(h)&&shStat(h)!=='dn';
  return `<article class="kbK${late?' late':''}${DRW===h.code?' sel':''}" tabindex="0" role="button" draggable="${mv?'true':'false'}" data-kk="${esc(h.code)}" aria-label="${esc(h.code)}">`+
    `<div class="kbT"><b dir="ltr">${esc(h.code)}</b>${late?`<span class="kbLt">${_t("متأخرة")} ${days} ${_t("يوم")}</span>`:''}${h.posted?UIC('lock'):''}</div>`+
    (dcMissOf(h.code).length?`<div><i class="dcM">${_t("ينقصها مستندات")}</i></div>`:'')+
    `<div class="kbC1">${n?esc(h.cons[0].cust||'—')+(n>1?` <span class="mu">+${n-1}</span>`:''):`<span class="mu">${_t("لا حمولات")}</span>`}</div>`+
    `<div class="kbR">${routeH(h)}</div>`+
    `<div class="kbM"><span dir="ltr">${h.eta?esc(h.eta):'—'}</span><span>${esc(SHM[h.mode]||'')}</span></div>`+
    (n?`<div class="kbP" title="${dn}/${n}"><i style="width:${pct}%"></i></div>`:'')+`</article>`}

function shBoardSync(all,q){
  const on=SHV==='b';
  $('shBoard').hidden=!on;$('shList').style.display=on?'none':'';$('shChips').style.display=on?'none':'';$('shfs').style.display=on?'none':'';
  document.querySelectorAll('#shView [data-sv]').forEach(b=>b.setAttribute('aria-pressed',b.dataset.sv===SHV?'true':'false'));
  if(!on)return;
  const today=shToday(),by={ld:[],tr:[],ar:[],cu:[],fs:[],dn:[]};
  all.filter(h=>!q||nk([h.code,h.bl,h.cont,h.from,h.to,h.cons.map(c=>c.cust).join(' ')].join(' ')).includes(q))
    .sort((a,b)=>b.code.localeCompare(a.code)).forEach(h=>by[shStage(h)].push(h));
  $('shBoard').innerHTML=SHB_ST.map(k=>{const L=by[k],shown=k==='dn'?L.slice(0,12):L;
    return `<section class="kbC" data-kc="${k}" aria-label="${esc(SHN[k])}"><header><i class="kbD" style="background:${DSC[k]}"></i><b>${esc(SHN[k])}</b><span class="kbN">${L.length}</span></header><div class="kbL">`+
      (shown.length?shown.map(h=>shCard(h,today)).join(''):`<div class="kbE">${_t("لا شحنات")}</div>`)+
      (L.length>shown.length?`<div class="kbE">+${L.length-shown.length} ${_t("أخرى")}</div>`:'')+`</div></section>`}).join('')}

async function shMove(code,k){
  if(!can('ship')){need('ship');return false}
  const h=SHS.get()[code];if(!h)return false;
  if(shLocked(h)){toast(shLockWhy(h),'err');return false}
  if(k==='dn'||k==='fs'){toast(k==='fs'?_t("تنتقل الشحنة لتخليص الذمم بعد تسليم كل حمولاتها"):_t("تُسلَّم الشحنة بتسليم حمولاتها"),'err');return false}
  if(shStat(h)==='dn'){toast(_t("الشحنة سُلّمت بالكامل"),'err');return false}
  if(shStat(h)===k)return true;
  SH=JSON.parse(JSON.stringify(h));SH.cons=SH.cons||[];SH.hist=SH.hist||[];SH.costs=SH.costs||[];
  shFill();shSetSt(k);
  let ok=false;try{await shSave(true);ok=shStat(SHS.get()[code]||h)===k}finally{shShowList();if(S.mode==='h')shDraw()}
  if(ok){toast(code+' — '+SHN[k]);if(DRW===code)drwDraw()}else toast(_t("تعذّر نقل الشحنة — افتحها وراجع الحقول"),'err')
  return ok}

/* ---------- لوحة التفاصيل الجانبية ---------- */
function drwOpen(code){if(!SHS.get()[code])return;DRW=code;drwDraw();$('shDrw').hidden=false;requestAnimationFrame(()=>{$('shDrw').classList.add('on');const x=$('shDrw').querySelector('[data-dx]');x&&x.focus()});if(S.mode==='h')shDraw()}
function drwClose(){DRW='';const d=$('shDrw');d.classList.remove('on');setTimeout(()=>{if(!DRW)d.hidden=true},180);if(S.mode==='h')shDraw()}
function drwDraw(){
  const h=SHS.get()[DRW];if(!h){drwClose();return}
  const st=shStage(h),idx=st==='dn'&&h.posted?DR_ST.length:DR_ST.indexOf(st),H={};(h.hist||[]).forEach(x=>H[x.st]=x.date);H.fs=shStat(h)==='dn'&&h.posted?h.postedAt:'';
  const lk=shLocked(h),mv=can('ship')&&!lk&&shStat(h)!=='dn';
  $('drwT').textContent=h.code;$('drwSt').innerHTML=shBadge(st)+(h.posted?` <span class="bd s-paid">${UIC('lock')}${_t("مُرحَّلة")}</span>`:'');
  const stepper=`<ol class="drS">${DR_ST.map((k,i)=>`<li class="${i<idx?'done':i===idx?'cur':''}"><i></i><b>${esc(SHN[k])}</b><small dir="ltr">${esc(H[k]||'')}</small></li>`).join('')}</ol>`;
  const row=(l,v)=>v?`<div><dt>${l}</dt><dd>${v}</dd></div>`:'';
  const info=`<dl class="drI">${row(_t("النقل"),esc(SHM[h.mode]||''))}${row(_t("المسار"),routeH(h)==='—'?'':routeH(h))}${row(_t("البوليصة"),h.bl?`<bdi dir="ltr">${esc(h.bl)}</bdi>`:'')}${row(_t("الحاوية"),h.cont?`<bdi dir="ltr">${esc(h.cont)}</bdi>`:'')}${row(_t("الوصول المتوقع"),h.eta?`<bdi dir="ltr">${esc(h.eta)}</bdi>`:'')}</dl>`;
  let cons='';try{cons=`<h4>${_t("الحمولات")} <small>${h.cons.length}</small></h4>`+(h.cons.length?h.cons.map(c=>{const d=pkDone(c),pk=num(c.pk);let bal='';try{if(can('bal'))bal=balTxt(consBal(h,c))}catch(e){}
    return `<div class="drC"><div><b>${esc(c.cust||'—')}</b><small>${esc(c.goods||'')}${pk?' · '+pk+' '+_t("طرد"):''}</small></div><div class="drCr"><span class="bd ${dlCls(c)}">${dlTxt(c)}${pk?` ${d}/${pk}`:''}</span>${bal}</div></div>`}).join(''):`<p class="hint">${_t("لا حمولات")}</p>`)}catch(e){}
  $('drwB').innerHTML=stepper+info+cons;
  const prev=mv&&idx>0?DR_ST[idx-1]:'',next=mv&&idx<3?DR_ST[idx+1]:'';
  $('drwF').innerHTML=`<button type="button" class="b1" data-dopen="${esc(h.code)}">${_t("فتح الشحنة كاملة")}</button>`+
    (next&&next!=='dn'?`<button type="button" class="b2" data-dmv="${next}">${_t("نقل إلى")} «${esc(SHN[next])}»</button>`:'')+
    (prev?`<button type="button" class="b2" data-dmv="${prev}">${_t("إرجاع إلى")} «${esc(SHN[prev])}»</button>`:'')+
    `<button type="button" class="b2" data-drep="${esc(h.code)}">${_t("تقرير")}</button>`}

document.addEventListener('click',e=>{const t=e.target;if(!t.closest)return;
  const sv=t.closest('#shView [data-sv]');if(sv){SHV=sv.dataset.sv;LS.set('pst_shv',SHV);shDraw();return}
  const kk=t.closest('[data-kk]');if(kk){drwOpen(kk.dataset.kk);return}
  if(t.closest('#shDrw [data-dx]')){drwClose();return}
  const op=t.closest('[data-dopen]');if(op){const c=op.dataset.dopen;drwClose();shEdit(c);return}
  const mv=t.closest('[data-dmv]');if(mv){mv.disabled=true;shMove(DRW,mv.dataset.dmv).finally(()=>{mv.disabled=false});return}
  const rp=t.closest('[data-drep]');if(rp){if(!can('ship')&&!can('deliver')){toast(_t("لا تملك صلاحية عرض تقرير التسليم"),'err');return}const h=SHS.get()[rp.dataset.drep];h&&shSheet(()=>shOpsReport(h),(_t("تقرير حالة وتسليم الشحنة")+" ")+h.code,()=>shOpen());return}});
document.addEventListener('keydown',e=>{
  if(e.key==='Escape'&&DRW&&!document.querySelector('.modal.on')){drwClose();return}
  const kk=e.target&&e.target.closest&&e.target.closest('[data-kk]');if(kk&&(e.key==='Enter'||e.key===' ')){e.preventDefault();drwOpen(kk.dataset.kk)}});
/* سحب وإفلات بين الأعمدة (سطح المكتب) */
document.addEventListener('dragstart',e=>{const k=e.target.closest&&e.target.closest('[data-kk]');if(!k)return;e.dataTransfer.setData('text/plain',k.dataset.kk);e.dataTransfer.effectAllowed='move';k.classList.add('drag')});
document.addEventListener('dragend',e=>{document.querySelectorAll('.kbK.drag,.kbC.over').forEach(x=>x.classList.remove('drag','over'))});
document.addEventListener('dragover',e=>{const c=e.target.closest&&e.target.closest('.kbC');if(c&&c.dataset.kc!=='dn'){e.preventDefault();document.querySelectorAll('.kbC.over').forEach(x=>x!==c&&x.classList.remove('over'));c.classList.add('over')}});
document.addEventListener('drop',e=>{const c=e.target.closest&&e.target.closest('.kbC');if(!c)return;e.preventDefault();c.classList.remove('over');const code=e.dataTransfer.getData('text/plain');if(code&&c.dataset.kc!=='dn')shMove(code,c.dataset.kc)});

/* ---------- لوحة الأوامر (Ctrl+K) ---------- */
function cmdList(){
  const vis=id=>{const b=$(id);return !!b&&b.style.display!=='none'&&!b.hidden},go=id=>()=>{const b=$(id);b&&b.click()};
  const C=[];
  if(can('ship'))C.push({n:_t("شحنة جديدة"),k:'new shipment',a:'+',f:()=>shOpen().then(()=>$('shNew').click())});
  if(can('inv'))C.push({n:_t("فاتورة جديدة"),k:'new invoice',a:'+',f:()=>routeTo('#/invoice/new')});
  if(can('rc'))C.push({n:_t("وصل جديد"),k:'new receipt',a:'+',f:()=>routeTo('#/receipt/new')});
  if(can('wh'))C.push({n:_t("استلام حمولة"),k:'receive cargo warehouse',a:'+',f:()=>whOpen().then(()=>{if(S.mode==='w'&&!WH.ed){const n=document.querySelector('[data-wf=new]');n&&n.click()}})});
  if(can('cust'))C.push({n:_t("عميل جديد"),k:'new customer',a:'+',f:()=>{go('sd_c')();setTimeout(()=>{try{cEdit('')}catch(e){}},450)}});
  if(can('rc')||can('deliver')||can('bal'))C.push({n:_t("تحصيلات التسليم"),k:'cod collections carrier',a:'→',f:codOpen});
  [['sd_d',"الرئيسية"],['sd_h',"الشحنات"],['sd_w',"المستودع"],['sd_n',"إشعارات التسليم"],['sd_k',"المهام"],['sd_j',"الدردشة"],['sd_ai',"الفواتير"],['sd_ar',"الوصولات"],['sd_aq',"عروض الأسعار"],['sd_c',"العملاء"],['sd_p',"التكاليف والأرباح"],['sd_x',"نظام ستوك التصديرات"],['sd_g',"الإعدادات"]]
    .forEach(([id,n])=>{if(vis(id))C.push({n:_t(n),k:id,a:'→',f:go(id)})});
  return C}
let CMDF=[];
const gsDoBase=gsDo;
gsDo=function(){
  const q=nk($('gs').value),box=$('gsBox');
  CMDF=cmdList().filter(c=>!q||nk(c.n+' '+c.k).includes(q)).slice(0,q?5:9);
  if(q.length>=2)gsDoBase();else{box.innerHTML='';box.hidden=true}
  if(!CMDF.length)return;
  box.querySelectorAll('.gsE').forEach(x=>x.remove());
  box.insertAdjacentHTML('afterbegin',`<div class="gsH">${q?_t("الأوامر"):_t("اقتراحات")}</div>`+CMDF.map((c,i)=>`<button class="gsI" type="button" data-gc="${i}"><span>${esc(c.n)}</span><small>${c.a}</small></button>`).join(''));
  box.hidden=false};
$('gsBox').addEventListener('click',e=>{const b=e.target.closest('[data-gc]');if(!b)return;const c=CMDF[+b.dataset.gc];$('gsBox').hidden=true;$('gs').value='';$('gs').blur();c&&c.f()});
$('gs').addEventListener('focus',()=>gsDo());
$('gs').addEventListener('keydown',e=>{
  const box=$('gsBox');if(box.hidden)return;const I=[...box.querySelectorAll('.gsI')];if(!I.length)return;
  let i=I.findIndex(x=>x.classList.contains('act'));
  if(e.key==='ArrowDown'||e.key==='ArrowUp'){e.preventDefault();I.forEach(x=>x.classList.remove('act'));i=e.key==='ArrowDown'?(i+1)%I.length:(i<=0?I.length-1:i-1);I[i].classList.add('act');I[i].scrollIntoView({block:'nearest'})}
  else if(e.key==='Enter'){const t=i>=0?I[i]:I[0];if(t){e.preventDefault();t.click()}}});
