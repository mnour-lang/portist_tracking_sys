/* ===== التعليقات والمهام (للموظفين فقط — لا تظهر لحساب العميل أبداً) ===== */
const CO={tab:'mine',tasks:[],staff:[],box:{men:0,tk:{open:0,over:0,today:0},tcm:0},rules:null,ref:null,pend:{},msgs:[],sig:''};
const coCan=()=>!!ME&&ME.role!=='cust'&&(can('cm')||can('tk')||can('tkm'));
const coRt={shipment:'شحنة',wh:'حمولة مستودع',invoice:'فاتورة',receipt:'وصل',customer:'عميل',task:'مهمة'};
const coAgo=ts=>{const d=Date.now()-ts,m=Math.floor(d/6e4);if(m<1)return _t('الآن');if(m<60)return m+' '+_t('د');const h=Math.floor(m/60);if(h<24)return h+' '+_t('س');return new Date(ts).toISOString().slice(0,10)};
const coToday=()=>new Date().toISOString().slice(0,10);
async function coStaff(){if(CO.staff.length)return CO.staff;try{CO.staff=(await api('tkstaff')).items||[]}catch(e){}return CO.staff}
const coName=id=>{const s=CO.staff.find(x=>x.id===id);return s?s.name:''};
/* ---- الشارة والاستعلام الدوري ---- */
function coBadge(){const b=CO.box,n=(b.men||0)+(b.tcm||0)+(b.tk.over||0)+(b.tk.today||0),e=$('kBadge');if(e){e.textContent=n>99?'99+':n;e.style.display=n?'':'none'}const s=$('sd_k');if(s)s.title=n?(_t('لديك')+' '+n+' '+_t('تنبيه')):''}
async function coPoll(){if((!coCan()&&!chCan()&&!dnCan())||document.hidden)return;try{const r=await api('inbox');if(r&&r.tk){const k=JSON.stringify(r);if(k!==CO.sig){CO.sig=k;CO.box=r;coBadge();if(typeof chBadge==='function')chBadge();dnBadge();if(S.mode==='k'&&!$('mTk').classList.contains('on'))coDraw();if($('mCo').classList.contains('on')&&CO.ref)coThread(true)}}}catch(e){}}
function coSyncNav(){const v=coCan();['sd_k'].forEach(id=>{const e=$(id);if(e)e.style.display=v?'':'none'});const on=S.mode==='k';$('sd_k')&&$('sd_k').classList.toggle('on',on);if(typeof mnSync==='function')mnSync()}
setInterval(coPoll,20000);document.addEventListener('visibilitychange',()=>{if(!document.hidden)coPoll()});
/* ---- صفحة المهام ---- */
async function coOpen(){if(!coCan())return;setMode('k');CO.tab=CO.tab||'mine';await coStaff();await coLoad()}
async function coLoad(){try{CO.tasks=(await api('tklist',{scope:CO.tab==='team'?'all':'mine'})).items||[]}catch(e){CO.tasks=[];toast(e.message,'err')}try{CO.box=await api('inbox');coBadge()}catch(e){}coDraw()}
const coDue=t=>!t.due?'none':t.due<coToday()?'over':t.due===coToday()?'today':'soon';
function coCard(t){const dn=t.st==='done',d=coDue(t),pr=['منخفضة','عادية','عالية'][t.prio]||'';
  return `<article class="tkC${dn?' dn':''} d-${dn?'done':d}" data-tk="${esc(t.id)}"><div class="tkT"><button type="button" class="tkChk" data-tkdone="${esc(t.id)}" aria-label="${esc(_t(dn?'إعادة فتح':'إنجاز'))}">${dn?'✓':''}</button><b>${esc(t.title)}</b>${t.auto?`<span class="tkA">${_t('تلقائية')}</span>`:''}${t.prio===2&&!dn?`<span class="tkP">${_t('عالية')}</span>`:''}</div>
  <div class="tkM">${t.due?`<span class="tkD">${d==='over'&&!dn?_t('متأخرة')+' · ':''}<bdi dir="ltr">${esc(t.due)}</bdi></span>`:''}<span>${_t('المسؤول')}: ${esc(coName(t.who)||t.wn||'—')}</span>${t.by&&t.by!==t.who&&t.byn?`<span>${_t('من')}: ${esc(t.byn)}</span>`:''}${t.rt?`<button type="button" class="tkL" data-cogo="${esc(t.rt)}|${esc(t.rid)}">${esc(_t(coRt[t.rt]||''))} <bdi dir="ltr">${esc(t.rid)}</bdi></button>`:''}</div></article>`}
function coDraw(){const el=$('tkPage');if(!el||S.mode!=='k')return;const team=can('tkm'),B=CO.box;
  const tabs=`<nav class="ptTabs coTabs"><button type="button" data-cot="mine" class="${CO.tab==='mine'?'on':''}">${_t('مهامي')}${B.tk.open?` <i>${B.tk.open}</i>`:''}</button>${team?`<button type="button" data-cot="team" class="${CO.tab==='team'?'on':''}">${_t('مهام الفريق')}</button><button type="button" data-cot="rules" class="${CO.tab==='rules'?'on':''}">${_t('قواعد تلقائية')}</button>`:''}</nav>`;
  let body='';
  if(CO.tab==='rules')body=coRulesHtml();
  else{const T=CO.tasks,gr=[['over','متأخرة',T.filter(t=>t.st!=='done'&&coDue(t)==='over')],['today','اليوم',T.filter(t=>t.st!=='done'&&coDue(t)==='today')],['soon','القادمة',T.filter(t=>t.st!=='done'&&coDue(t)==='soon')],['none','بلا موعد',T.filter(t=>t.st!=='done'&&coDue(t)==='none')],['done','المنجزة (آخر 14 يوماً)',T.filter(t=>t.st==='done')]];
    body=gr.filter(g=>g[2].length).map(g=>`<h3 class="tkH h-${g[0]}">${_t(g[1])} <small>${g[2].length}</small></h3>${g[2].map(coCard).join('')}`).join('')||`<p class="hint">${_t('لا توجد مهام')}.</p>`}
  el.innerHTML=`<div class="xsHd"><div><h2>${_t('المهام والمتابعة')}</h2><p class="hint">${B.men?`<b>${B.men}</b> ${_t('إشارة إليك بانتظار القراءة')} · `:''}${B.tcm?`<b>${B.tcm}</b> ${_t('تعليق جديد على مهامك')}`:''}</p></div><div class="xsAct">${pushBtn()}<button class="b1" type="button" id="tkNew">+ ${_t('مهمة')}</button></div></div>${tabs}${body}`;pushRefresh()}
function coRulesHtml(){const R=CO.rules;if(!R){api('tkcfg').then(j=>{CO.rules=j.rules;coDraw()}).catch(e=>toast(e.message,'err'));return `<p class="hint">${_t('جارٍ التحميل')}…</p>`}
  const sel=k=>`<select data-rw="${k}"><option value="">${_t('المدير الأعلى / أول مدير')}</option>${CO.staff.map(s=>`<option value="${esc(s.id)}"${R[k].who===s.id?' selected':''}>${esc(s.name)}</option>`).join('')}</select>`;
  const row=(k,t,d,x)=>`<div class="rlR"><label class="rlT"><input type="checkbox" data-ron="${k}"${R[k].on?' checked':''}> <b>${_t(t)}</b></label><p class="hint">${_t(d)}</p><div class="rlC"><span>${_t('المسؤول')}</span>${sel(k)}${x||''}</div></div>`;
  return `<p class="hint">${_t('تُنشأ المهام تلقائياً مرة واحدة لكل حالة، ولا تتكرر بعد إنجازها. كل القواعد معطّلة افتراضياً. تُنظر الحالات الحديثة فقط (آخر 60 يوماً).')}</p>
  ${row('ar','وصول شحنة','تُنشأ مهمة «تخليص الشحنة» عند وصولها أو دخولها التخليص الجمركي.')}${row('ov','فاتورة متأخرة','مهمة متابعة تحصيل عند تجاوز تاريخ استحقاق فاتورة غير مسددة.')}${row('wh','حمولة راكدة في المستودع','مهمة عند بقاء حمولة في المستودع دون تحميلها مدة معينة.',`<span>${_t('بعد')}</span><input type="number" min="1" max="365" data-rdays value="${R.wh.days}" style="width:70px"><span>${_t('يوماً')}</span>`)}${row('dl','مبلغ غير مسدد بعد التسليم','مهمة تحصيل عند تسليم حمولة وعليها مبلغ متبقٍّ.')}
  <div class="cr" style="border:0"><button class="b1" type="button" id="rlSave">${_t('حفظ وتشغيل الآن')}</button><span class="hint" id="rlMsg"></span></div>`}
/* ---- نافذة المهمة ---- */
async function coTaskOpen(t,ref){await coStaff();const x=t||{id:'',title:'',body:'',who:ME.id,due:'',prio:1,st:'open',rt:ref?ref.rt:'',rid:ref?ref.rid:''},mine=!t||t.by===ME.id||can('tkm')||ME.admin,onlySt=t&&!mine&&t.who===ME.id;CO.ed=x;
  const dis=onlySt?' disabled':'';
  $('tkBody').innerHTML=`<div class="rg"><label class="w4">${_t('العنوان')}<input id="tk_t" value="${esc(x.title)}" maxlength="200"${dis}></label><label class="w2">${_t('المسؤول')}<select id="tk_w"${dis}>${CO.staff.map(s=>`<option value="${esc(s.id)}"${x.who===s.id?' selected':''}>${esc(s.name)}</option>`).join('')}</select></label><label class="w2">${_t('الاستحقاق')}<input id="tk_d" type="date" dir="ltr" value="${esc(x.due)}"${dis}></label><label class="w2">${_t('الأولوية')}<select id="tk_p"${dis}><option value="0"${x.prio===0?' selected':''}>${_t('منخفضة')}</option><option value="1"${x.prio===1?' selected':''}>${_t('عادية')}</option><option value="2"${x.prio===2?' selected':''}>${_t('عالية')}</option></select></label><label class="w2">${_t('الحالة')}<select id="tk_s"><option value="open"${x.st==='open'?' selected':''}>${_t('مفتوحة')}</option><option value="doing"${x.st==='doing'?' selected':''}>${_t('قيد التنفيذ')}</option><option value="done"${x.st==='done'?' selected':''}>${_t('منجزة')}</option></select></label><label class="w4">${_t('تفاصيل')}<textarea id="tk_b" rows="3"${dis}>${esc(x.body)}</textarea></label></div>${x.rt?`<p class="hint">${_t('مرتبطة بـ')} <button type="button" class="tkL" data-cogo="${esc(x.rt)}|${esc(x.rid)}">${esc(_t(coRt[x.rt]||''))} <bdi dir="ltr">${esc(x.rid)}</bdi></button></p>`:''}
  <div class="cr" style="border:0"><button class="b1" type="button" id="tkSave">${_t('حفظ')}</button>${x.id&&mine?`<button class="b3" type="button" id="tkDel">${_t('حذف')}</button>`:''}${x.id&&can('cm')?`<button class="b2" type="button" data-co="task|${esc(x.id)}|${esc(x.title)}">${UIC('msg')}${_t('تعليقات المهمة')}</button>`:''}</div>`;
  $('mTk').classList.add('on')}
async function coTaskSave(){const x=CO.ed,d={id:x.id||undefined,title:$('tk_t').value.trim(),body:$('tk_b').value,who:$('tk_w').value,due:$('tk_d').value,prio:+$('tk_p').value,st:$('tk_s').value,rt:x.rt,rid:x.rid};if(!d.title&&!$('tk_t').disabled){bad($('tk_t'),_t('عنوان المهمة مطلوب'));return}
  try{await api('tksave',{task:d});$('mTk').classList.remove('on');toast(_t('تم حفظ المهمة'));if(S.mode==='k')await coLoad();else coPoll();if(CO.ref&&$('mCo').classList.contains('on'))coTasksBox()}catch(e){toast(e.message,'err')}}
/* ---- نافذة التعليقات على سجل ---- */
async function coPanel(rt,rid,title){if(!coCan())return;await coStaff();CO.ref={rt,rid,title:title||rid};CO.pend={};$('coTitle').textContent=_t(coRt[rt]||'')+' — '+(title||rid);$('coMsgs').innerHTML='';$('coTxt').value='';$('mCo').classList.add('on');
  $('coComposer').style.display=can('cm')?'':'none';$('coTasks').style.display=(can('tk')||can('tkm'))&&rt!=='task'?'':'none';
  $('coMen').innerHTML=`<option value="">@ ${_t('أشِر إلى زميل')}</option>`+CO.staff.filter(s=>s.id!==ME.id).map(s=>`<option value="${esc(s.id)}">${esc(s.name)}</option>`).join('');
  await coThread();if(rt!=='task')coTasksBox()}
async function coThread(quiet){if(!CO.ref||!can('cm'))return;try{const j=await api('cmlist',{rt:CO.ref.rt,rid:CO.ref.rid}),sig=JSON.stringify(j.items.map(m=>[m.id,m.ed,m.pin]));if(quiet&&sig===CO.msig)return;CO.msig=sig;CO.msgs=j.items;coMsgsDraw();coPoll()}catch(e){$('coMsgs').innerHTML=`<p class="ptE">${esc(e.message)}</p>`}}
function coMsgsDraw(){const L=CO.msgs.slice().sort((a,b)=>(b.pin-a.pin)||(a.ts-b.ts)),el=$('coMsgs'),keep=el.scrollHeight-el.scrollTop-el.clientHeight<60;
  el.innerHTML=L.length?L.map(m=>{const mine=m.uid===ME.id,can15=mine&&Date.now()-m.ts<9e5;return `<div class="coM${mine?' me':''}${m.pin?' pin':''}"><div class="coH"><b>${esc(m.un||'')}</b><span>${coAgo(m.ts)}${m.ed?' · '+_t('معدّل'):''}</span>${m.pin?`<span class="coPn">${UIC('pin')}</span>`:''}</div><div class="coB">${esc(m.body).replace(/\n/g,'<br>').replace(/@([^\s@]+)/g,'<mark>@$1</mark>')}</div><div class="coA">${can15||ME.admin?`<button type="button" data-coe="${esc(m.id)}">${_t('تعديل')}</button><button type="button" data-cod="${esc(m.id)}">${_t('حذف')}</button>`:''}${can('tkm')?`<button type="button" data-cop="${esc(m.id)}|${m.pin?0:1}">${m.pin?_t('إلغاء التثبيت'):_t('تثبيت')}</button>`:''}</div></div>`}).join(''):`<p class="hint">${_t('لا توجد تعليقات بعد. اكتب أول ملاحظة.')}</p>`;
  if(keep)el.scrollTop=el.scrollHeight}
async function coSend(){const t=$('coTxt').value.trim();if(!t||!CO.ref)return;const men=Object.keys(CO.pend).filter(id=>t.includes('@'+CO.pend[id]));
  try{if(CO.editId){await api('cmedit',{id:CO.editId,body:t});CO.editId=''}else await api('cmadd',{rt:CO.ref.rt,rid:CO.ref.rid,body:t,men:men});$('coTxt').value='';CO.pend={};$('coSend').textContent=_t('إرسال');CO.msig='';await coThread()}catch(e){toast(e.message,'err')}}
async function coTasksBox(){if(!CO.ref||CO.ref.rt==='task')return;try{const L=(await api('tklist',{rt:CO.ref.rt,rid:CO.ref.rid})).items||[];$('coTasksL').innerHTML=L.length?L.map(t=>`<button type="button" class="coT${t.st==='done'?' dn':''}" data-tkopen="${esc(t.id)}"><span>${t.st==='done'?'✓':'○'}</span><b>${esc(t.title)}</b><small>${esc(coName(t.who)||t.wn)}${t.due?' · '+esc(t.due):''}</small></button>`).join(''):`<span class="hint">${_t('لا توجد مهام على هذا السجل')}</span>`}catch(e){}}
function coGo(rt,rid){if(rt==='shipment')gsGo('sh',rid);else if(rt==='invoice')gsGo('iv',rid);else if(rt==='receipt')gsGo('rc',rid);else if(rt==='customer')gsGo('cu',rid);else if(rt==='wh'){whOpen().then(()=>whEdit(rid))}else if(rt==='task'){const t=CO.tasks.find(x=>x.id===rid);t&&coTaskOpen(t)}}
/* ---- الأحداث ---- */
document.addEventListener('click',async e=>{const t=e.target;if(!coCan()&&!t.closest('[data-co]'))return;
  const g=t.closest('[data-cogo]');if(g){const [rt,rid]=g.dataset.cogo.split('|');$('mTk').classList.remove('on');$('mCo').classList.remove('on');coGo(rt,rid);return}
  const c=t.closest('[data-co]');if(c){const [rt,rid,ti]=c.dataset.co.split('|');coPanel(rt,rid,ti);return}
  if(t.closest('#sh_co')){if(SH&&SH.code&&!SH._new)coPanel('shipment',SH.code,SH.code);else toast(_t('احفظ الشحنة أولاً'),'err');return}
  if(t.closest('#bCo')){const k=($('code').value||'').trim();if(k&&S.opened===k)coPanel('invoice',k,k);else toast(_t('احفظ الفاتورة أولاً'),'err');return}
  if(t.closest('#cf_co')){const id=$('cf_id').value;if(id)coPanel('customer',id,$('cf_name').value);else toast(_t('احفظ العميل أولاً'),'err');return}
  const tb=t.closest('[data-cot]');if(tb){CO.tab=tb.dataset.cot;if(CO.tab==='rules'){CO.rules=null;coDraw()}else coLoad();return}
  if(t.closest('#tkNew')){coTaskOpen(null);return}
  const tc=t.closest('[data-tk]');if(tc&&!t.closest('[data-tkdone],[data-cogo]')&&S.mode==='k'){const x=CO.tasks.find(y=>y.id===tc.dataset.tk);x&&coTaskOpen(x);return}
  const dn=t.closest('[data-tkdone]');if(dn){const x=CO.tasks.find(y=>y.id===dn.dataset.tkdone);if(x){try{await api('tksave',{task:{id:x.id,st:x.st==='done'?'open':'done'}});coLoad()}catch(er){toast(er.message,'err')}}return}
  const to=t.closest('[data-tkopen]');if(to){const L=(await api('tklist',{rt:CO.ref.rt,rid:CO.ref.rid})).items,x=L.find(y=>y.id===to.dataset.tkopen);x&&coTaskOpen(x);return}
  if(t.closest('#tkSave')){coTaskSave();return}
  if(t.closest('#tkDel')){if(!confirm(_t('حذف المهمة؟')))return;try{await api('tkdel',{id:CO.ed.id});$('mTk').classList.remove('on');toast(_t('تم الحذف'));S.mode==='k'?coLoad():coTasksBox()}catch(er){toast(er.message,'err')}return}
  if(t.closest('#coSend')){coSend();return}
  if(t.closest('#coNewTask')){if(CO.ref)coTaskOpen(null,{rt:CO.ref.rt,rid:CO.ref.rid});return}
  const ed=t.closest('[data-coe]');if(ed){const m=CO.msgs.find(x=>x.id===ed.dataset.coe);if(m){CO.editId=m.id;$('coTxt').value=m.body;$('coTxt').focus();$('coSend').textContent=_t('حفظ التعديل')}return}
  const dl=t.closest('[data-cod]');if(dl){if(!confirm(_t('حذف التعليق؟')))return;try{await api('cmdel',{id:dl.dataset.cod});CO.msig='';coThread()}catch(er){toast(er.message,'err')}return}
  const pn=t.closest('[data-cop]');if(pn){const [id,v]=pn.dataset.cop.split('|');try{await api('cmpin',{id,pin:v==='1'});CO.msig='';coThread()}catch(er){toast(er.message,'err')}return}
  if(t.closest('#rlSave')){const R={};['ar','ov','wh','dl'].forEach(k=>{R[k]={on:document.querySelector('[data-ron='+k+']').checked?1:0,who:document.querySelector('[data-rw='+k+']').value}});R.wh.days=+document.querySelector('[data-rdays]').value||14;
    try{const j=await api('tkcfg',{set:R,run:1});CO.rules=j.rules;$('rlMsg').textContent=j.made?(_t('أُنشئت')+' '+j.made+' '+_t('مهمة')):_t('تم الحفظ');coLoad()}catch(er){toast(er.message,'err')}return}
  if(t.closest('#sd_k')){coOpen();return}
  if(t.matches('#mTk,#mCo')||t.closest('#mTk [data-close],#mCo [data-close]')){t.closest('.modal').classList.remove('on');CO.editId='';if(S.mode==='k')coLoad()}});
document.addEventListener('change',e=>{const t=e.target;if(t&&t.id==='coMen'&&t.value){const s=CO.staff.find(x=>x.id===t.value);if(s){const a=$('coTxt');a.value=(a.value+(a.value&&!/\s$/.test(a.value)?' ':'')+'@'+s.name+' ');CO.pend[s.id]=s.name;a.focus()}t.value=''}});
document.addEventListener('keydown',e=>{if(e.target&&e.target.id==='coTxt'&&e.key==='Enter'&&(e.ctrlKey||e.metaKey)){e.preventDefault();coSend()}});
{const _s=setMode;setMode=function(m){_s.apply(this,arguments);const w=$('kwrap');if(w)w.style.display=m==='k'?'':'none';if(m==='k')document.body.classList.add('mode-h');coSyncNav();if(m==='k'){coDraw();pushRefresh()}}}
{const _ss=sideSync;sideSync=function(){_ss.apply(this,arguments);coSyncNav();if(coCan())coPoll()}}
setTimeout(()=>{coSyncNav();coPoll()},1500);
