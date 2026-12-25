/* ===== الدردشة الداخلية + الإشعارات الخارجية (Web Push) =====
   الدردشة للموظفين فقط (صلاحية ch) ولا تصل لحساب العميل أبداً؛ الإشعارات تعمل للموظفين وللعملاء. */
const CH={list:[],staff:[],cur:'',msgs:[],sig:'',lsig:'',un:0,ref:null,busy:false};
const PUSH={ep:'',on:false};
const chCan=()=>!!ME&&ME.role!=='cust'&&can('ch');
const chTime=ts=>{const d=new Date(ts);return String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0')};
const chDay=ts=>{const d=new Date(ts),t=new Date(),y=new Date(Date.now()-864e5);const k=x=>x.toISOString().slice(0,10),l=x=>new Date(x.getTime()-x.getTimezoneOffset()*6e4).toISOString().slice(0,10);return l(d)===l(t)?_t('اليوم'):l(d)===l(y)?_t('أمس'):l(d)};
/* ---------- الإشعارات الخارجية ---------- */
const pushOk=()=>'serviceWorker' in navigator&&'PushManager' in window&&'Notification' in window&&/^https:$/.test(location.protocol);
const b64u=s=>{const p='='.repeat((4-s.length%4)%4),b=(s+p).replace(/-/g,'+').replace(/_/g,'/'),r=atob(b);return Uint8Array.from([...r].map(c=>c.charCodeAt(0)))};
async function pushSub(){try{const reg=await navigator.serviceWorker.ready;return await reg.pushManager.getSubscription()}catch(e){return null}}
async function pushRefresh(){const b=document.querySelectorAll('[data-push]');if(!b.length&&!ME)return;let on=false,denied=false;if(pushOk()){denied=Notification.permission==='denied';const s=await pushSub();on=!!s&&Notification.permission==='granted';PUSH.ep=s?s.endpoint:PUSH.ep}PUSH.on=on;
  b.forEach(x=>{x.style.display=pushOk()?'':'none';x.innerHTML=UIC(on?'bell':'bellx')+(on?_t('الإشعارات مفعّلة'):denied?_t('الإشعارات محظورة في المتصفح'):_t('تفعيل الإشعارات'));x.classList.toggle('on',on)})}
async function pushEnable(){if(!pushOk()){toast(_t('هذا المتصفح لا يدعم الإشعارات. على الآيفون أضف التطبيق إلى الشاشة الرئيسية أولاً.'),'err');return}
  try{const perm=await Notification.requestPermission();if(perm!=='granted'){toast(_t('لم يُسمح بالإشعارات. فعّلها من إعدادات الموقع في المتصفح.'),'err');pushRefresh();return}
    const reg=await navigator.serviceWorker.ready;let s=await reg.pushManager.getSubscription();if(!s){const k=(await api('pushkey')).key;s=await reg.pushManager.subscribe({userVisibleOnly:true,applicationServerKey:b64u(k)})}
    await api('pushsub',{sub:s.toJSON()});PUSH.ep=s.endpoint;toast(_t('تم تفعيل الإشعارات على هذا الجهاز'));try{await api('pushtest')}catch(e){}}catch(e){toast(_t('تعذر تفعيل الإشعارات')+': '+(e.message||''),'err')}pushRefresh()}
async function pushDisable(){try{const s=await pushSub();if(s){const ep=s.endpoint;await s.unsubscribe();await api('pushunsub',{ep})}PUSH.ep='';toast(_t('أُوقفت الإشعارات على هذا الجهاز'))}catch(e){toast(e.message,'err')}pushRefresh()}
function pushDetach(){if(PUSH.ep){try{api('pushunsub',{ep:PUSH.ep}).catch(()=>{})}catch(e){}}}   // عند الخروج: لا تصل إشعارات الحساب السابق لهذا الجهاز
async function pushRebind(){if(!pushOk()||!ME||Notification.permission!=='granted'||PUSH.rb===ME.id)return;PUSH.rb=ME.id;const s=await pushSub();if(!s)return;PUSH.ep=s.endpoint;try{await api('pushsub',{sub:s.toJSON()})}catch(e){}}
function pushBtn(){return '<button type="button" class="b2 pushB" data-push></button>'}
document.addEventListener('click',e=>{const b=e.target.closest&&e.target.closest('[data-push]');if(b){PUSH.on?pushDisable():pushEnable()}});
try{navigator.serviceWorker&&navigator.serviceWorker.addEventListener('message',e=>{const d=e.data||{};if(d.push)pushGo(d.push,d.tag||'')})}catch(e){}
function pushGo(url,tag){if(!ME)return;const h=(String(url).split('#')[1]||'');if(ME.role==='cust')return;if(/^\/(chat|notice)/.test(h)){routeTo('#'+h,true)}else if(coCan&&coCan())coOpen()}
/* ---------- الدردشة ---------- */
async function chOpen(id){if(!chCan())return;setMode('j');if(id)CH.cur=id;await chLoad();if(CH.cur)chSelect(CH.cur,true)}
async function chLoad(){try{const j=await api('chlist');CH.staff=j.staff||[];const sig=JSON.stringify(j.items.map(c=>[c.id,c.un,c.lastts,c.name]));CH.list=j.items;CH.un=j.items.reduce((a,c)=>a+c.un,0);if(sig!==CH.lsig){CH.lsig=sig;chDrawList()}chBadge()}catch(e){if($('chList'))$('chList').innerHTML=`<p class="ptE">${esc(e.message)}</p>`}}
function chBadge(){const e=$('jBadge');if(!e)return;const n=S.mode==='j'?CH.un:(CO.box&&CO.box.ch)||0;e.textContent=n>99?'99+':n;e.style.display=n?'':'none'}
function chName(c){return c.kind==='gen'?_t('عام'):c.name||''}
function chDrawList(){const el=$('chList');if(!el)return;el.innerHTML=CH.list.map(c=>`<button type="button" class="chI${c.id===CH.cur?' on':''}" data-chi="${esc(c.id)}"><span class="chAv">${c.kind==='gen'?'#':c.kind==='gp'?UIC('users'):esc(chName(c).slice(0,1))}</span><span class="chT"><b>${esc(chName(c))}</b><small>${c.last?esc((c.kind==='dm'?'':c.last.by+': ')+c.last.b):_t('لا رسائل بعد')}</small></span>${c.un?`<i class="chN">${c.un}</i>`:''}</button>`).join('')||`<p class="hint">${_t('لا توجد محادثات')}</p>`}
async function chSelect(id,keep){CH.cur=id;CH.sig='';CH.msgs=[];CH.ref=null;chDrawList();const c=CH.list.find(x=>x.id===id);$('chMain').classList.add('open');$('chHd').innerHTML=`<button type="button" class="b2 chBk" id="chBack">←</button><b>${esc(c?chName(c):'')}</b>${c&&c.kind==='gp'?`<small>${(c.mem||[]).map(m=>esc((CH.staff.find(s=>s.id===m)||{}).name||'')).filter(Boolean).join('، ')}</small>`:''}`;$('chRefRow').hidden=true;$('chMsgs').innerHTML='';await chMsgs(true)}
async function chMsgs(force){if(!CH.cur)return;try{const j=await api('chmsgs',{id:CH.cur}),sig=JSON.stringify(j.items.map(m=>m.id));if(!force&&sig===CH.sig)return;const first=!CH.sig;CH.sig=sig;CH.msgs=j.items;chDrawMsgs(first);const c=CH.list.find(x=>x.id===CH.cur);if(c&&c.un){CH.un-=c.un;c.un=0;chDrawList();chBadge()}if(typeof coPoll==='function')coPoll()}catch(e){$('chMsgs').innerHTML=`<p class="ptE">${esc(e.message)}</p>`}}
function chRefFind(){const rt=$('chRefT').value,q=nk($('chRefTx').value),hit=x=>!q||nk(x).includes(q);let L=[];
  if(rt==='shipment'){L=Object.values(SHS.get()).filter(h=>hit([h.code,h.bl,h.cont,(h.cons||[]).map(c=>c.cust).join(' ')].join(' '))).map(h=>[h.code,h.code,(h.cons||[]).map(c=>c.cust).slice(0,2).join('، ')])}
  else if(rt==='invoice'){const I=Object.assign({},lsInv(),LISTD||{});L=Object.keys(I).filter(k=>hit(k+' '+(I[k].rcv||''))).sort().reverse().map(k=>[k,k,I[k].rcv||''])}
  else if(rt==='receipt'){const R=Object.assign({},RCL(),RLISTD||{});L=Object.keys(R).filter(k=>hit(k+' '+(R[k].rcv||R[k].from||''))).sort().reverse().map(k=>[k,k,R[k].rcv||R[k].from||''])}
  else if(rt==='customer'){L=Object.values(CU.get()).filter(c=>hit([c.name,(c.aliases||[]).join(' '),c.phone].join(' '))).map(c=>[c.id,c.name,c.phone||''])}
  return L.slice(0,8)}
function chRefDraw(){const L=chRefFind(),b=$('chRefBox');CH.rp=null;b.innerHTML=L.length?L.map(x=>`<button type="button" class="chRi" data-rid="${esc(x[0])}" data-rl="${esc(x[1])}"><span dir="auto">${esc(x[1])}</span><small dir="auto">${esc(x[2])}</small></button>`).join(''):`<div class="chRe">${_t('لا نتائج مطابقة')}</div>`;b.hidden=false}
function chRefChip(r){if(!r)return '';const [rt,id]=r.split('|');return `<button type="button" class="tkL chRf" data-cogo="${esc(rt)}|${esc(id)}">${UIC('link')}${esc(_t(coRt[rt]||''))} <bdi dir="ltr">${esc(id)}</bdi></button>`}
function chDrawMsgs(scroll){const el=$('chMsgs'),near=el.scrollHeight-el.scrollTop-el.clientHeight<80;let day='',h='';CH.msgs.forEach(m=>{const d=chDay(m.ts);if(d!==day){day=d;h+=`<div class="chD">${esc(d)}</div>`}const me=m.uid===ME.id;h+=`<div class="chM${me?' me':''}">${me?'':`<b>${esc(m.un)}</b>`}<div class="chB">${esc(m.b).replace(/\n/g,'<br>')}</div>${chRefChip(m.ref)}<small>${chTime(m.ts)}${me?` · <button type="button" class="chX" data-chdel="${esc(m.id)}">${_t('حذف')}</button>`:''}</small></div>`});el.innerHTML=h||`<p class="hint" style="text-align:center">${_t('ابدأ المحادثة')}</p>`;if(scroll||near)el.scrollTop=el.scrollHeight}
async function chSend(){const t=$('chTxt').value.trim();if(!t||!CH.cur||CH.busy)return;CH.busy=true;const ref=CH.ref;try{await api('chsend',{id:CH.cur,body:t,ref:ref||undefined});$('chTxt').value='';CH.ref=null;$('chRefRow').hidden=true;$('chRefTx').value='';await chMsgs(true);chLoad()}catch(e){toast(e.message,'err')}CH.busy=false}
function chNewOpen(){$('chnKind').value='dm';$('chnName').value='';chnDraw();$('mChN').classList.add('on')}
function chnDraw(){const gp=$('chnKind').value==='gp';$('chnNameL').style.display=gp?'':'none';$('chnWho').innerHTML=CH.staff.filter(s=>s.id!==ME.id).map(s=>`<label class="chnW"><input type="${gp?'checkbox':'radio'}" name="chnw" value="${esc(s.id)}"> ${esc(s.name)}</label>`).join('')||`<p class="hint">${_t('لا يوجد زملاء')}</p>`}
async function chnGo(){const gp=$('chnKind').value==='gp',mem=[...document.querySelectorAll('#chnWho input:checked')].map(x=>x.value);if(!mem.length){toast(_t('اختر زميلاً'),'err');return}
  try{const j=await api('chnew',{kind:gp?'gp':'dm',name:$('chnName').value,mem});$('mChN').classList.remove('on');await chLoad();chSelect(j.id)}catch(e){toast(e.message,'err')}}
document.addEventListener('click',async e=>{const t=e.target;if(!t.closest)return;
  if(t.closest('#sd_j')){chOpen();return}
  const i=t.closest('[data-chi]');if(i){chSelect(i.dataset.chi);return}
  if(t.closest('#chBack')){$('chMain').classList.remove('open');CH.cur='';chDrawList();return}
  if(t.closest('#chNew')){chNewOpen();return}
  if(t.closest('#chSend')){chSend();return}
  if(t.closest('#chRefB')){const r=$('chRefRow');r.hidden=!r.hidden;if(!r.hidden)setTimeout(()=>{$('chRefTx').focus();chRefDraw()},0);return}
  {const it=t.closest('.chRi');if(it){CH.rp={rid:it.dataset.rid,l:it.dataset.rl};$('chRefTx').value=it.dataset.rl;$('chRefBox').hidden=true;return}}
  if(!t.closest('#chRefRow'))$('chRefBox').hidden=true;
  if(t.closest('#chRefOk')){const v=$('chRefTx').value.trim(),rid=CH.rp&&CH.rp.l===v?CH.rp.rid:v;if(v){CH.ref={rt:$('chRefT').value,rid:rid};toast(_t('سيُرفق السجل مع رسالتك'))}else CH.ref=null;$('chRefRow').hidden=true;return}
  const dl=t.closest('[data-chdel]');if(dl){if(!confirm(_t('حذف الرسالة؟')))return;try{await api('chdel',{id:CH.cur,mid:dl.dataset.chdel});chMsgs(true)}catch(er){toast(er.message,'err')}return}
  if(t.closest('#chnGo')){chnGo();return}
  if(t.matches('#mChN')||t.closest('#mChN [data-close]')){$('mChN').classList.remove('on')}});
document.addEventListener('change',e=>{if(e.target&&e.target.id==='chnKind')chnDraw();if(e.target&&e.target.id==='chRefT'){$('chRefTx').value='';chRefDraw()}});
document.addEventListener('input',e=>{if(e.target&&e.target.id==='chRefTx')chRefDraw()});
document.addEventListener('focusin',e=>{if(e.target&&e.target.id==='chRefTx')chRefDraw()});
document.addEventListener('keydown',e=>{if(e.target&&e.target.id==='chTxt'&&e.key==='Enter'&&!e.shiftKey&&!e.isComposing){e.preventDefault();chSend()}});
setInterval(()=>{if(document.hidden||S.mode!=='j'||!chCan())return;chMsgs(false);chLoad()},4000);
function chSyncNav(){const v=chCan();['sd_j'].forEach(id=>{const e=$(id);if(e)e.style.display=v?'':'none'});$('sd_j')&&$('sd_j').classList.toggle('on',S.mode==='j');if(typeof mnSync==='function')mnSync();chBadge()}
{const _s=setMode;setMode=function(m){_s.apply(this,arguments);const w=$('jwrap');if(w)w.style.display=m==='j'?'':'none';if(m==='j')document.body.classList.add('mode-h');chSyncNav();if(m==='j')pushRefresh()}}
{const _ss=sideSync;sideSync=function(){_ss.apply(this,arguments);chSyncNav();pushRebind();pushRefresh()}}
setTimeout(()=>{chSyncNav();pushRefresh()},1600);
