/* ===== مستندات الحمولات والشحنات =====
   فاتورة البضاعة والبيان الجمركي وبوليصة الشحن… لكل حمولة (في المستودع أو في الشحنة) وللشحنة كلها.
   كل مستند ملف PDF، أو صورة، أو صفحات مصوّرة تُجمع هنا في PDF واحد. يُرفع ويُنزَّل على أجزاء لأن الطلب إلى الخادم لا يتجاوز 4.5 ميغابايت.
   من يرى ومن يضيف قرار الخادم (lib/docs.js)، وما هنا إخفاء للأزرار فقط. */
var DC={l:{},bad:{},miss:[],w:null,f:null,v:null,nd:''};   // var: قد تُستدعى dcBtn وdcTodo قبل وصول التحميل إلى هنا
const DCK=[['inv','فاتورة البضاعة'],['dec','البيان الجمركي'],['pl','قائمة التعبئة'],['bl','بوليصة الشحن'],['coo','شهادة المنشأ'],['oth','مستند آخر']];
const DCP=3000000,DCMAX=15000000;
const dcK=k=>_t((DCK.find(x=>x[0]===k)||DCK[5])[1]),dcN=x=>x.k==='oth'&&x.t?x.t:dcK(x.k);
const dcOffice=()=>can('ship')||can('inv')||can('cost');
function dcCan(){return SRV.on&&!!ME&&ME.role!=='cust'&&(dcOffice()||can('wh'))}
const dcW=(ship,wid)=>can('ship')||(can('wh')&&(ship==='WH'||!!wid));
const dcAt=ship=>DC.l[ship]||{items:[],need:[]},dcOf=(ship,cid)=>dcAt(ship).items.filter(x=>x.cid===cid),dcNeed=(ship,cid)=>(dcAt(ship).need.find(x=>x.cid===cid)||{k:[]}).k;
const dcLack=(ship,cid)=>{const h=dcOf(ship,cid).map(x=>x.k);return dcNeed(ship,cid).filter(k=>!h.includes(k))};
const dcSep=()=>_t("،")+' ';

/* ---------- الجلب، والأعداد على الأزرار ---------- */
const dcSig=ship=>ship==='WH'?'':((SHS.get()[ship]||{}).cons||[]).map(c=>c.id).join();   // حمولة دخلت الشحنة أو خرجت: القائمة تُجلب من جديد
async function dcLoad(ship,force){const of=dcSig(ship);if(!dcCan()||!ship||(DC.l[ship]&&DC.l[ship].of===of&&!force))return;
  try{const j=await api('dclist',{ship:ship});DC.l[ship]={items:j.items||[],need:j.need||[],of:of};delete DC.bad[ship]}catch(e){DC.bad[ship]=1;if(force)toast(e.net?_t("تعذر الاتصال بالخادم"):_t(e.message),'err')}dcMarks()}
const dcTxt=(n,m)=>_t("مستندات")+(n?' ('+n+')':'')+(m?` <i class="dcM">${_t("ينقص")} ${m}</i>`:'');
function dcBtn(c){if(!DC||!dcCan()||!(dcOffice()||c.wid))return'';
  return `<button class="b2" type="button" data-dco="open" data-dcc="${esc(c.id)}" title="${_t("مستندات الحمولة: الفاتورة والبيان الجمركي وغيرهما")}">${UIC('file')}<span data-dcn="${esc(c.id)}">${dcTxt(dcOf(SH.code,c.id).length,dcLack(SH.code,c.id).length)}</span></button>`}
function dcTag(id){if(!DC||!dcCan())return'';const n=dcOf('WH',id).length,m=dcLack('WH',id).length;return(n?`<span>${plA(n,_t("مستند واحد"),_t("مستندان"),_t("مستندات"),_t("مستنداً"))}</span>`:'')+(m?`<i class="dcM">${_t("ينقص")} ${plA(m,_t("مستند واحد"),_t("مستندان"),_t("مستندات"),_t("مستنداً"))}</i>`:'')}
function dcMarks(){const ed=S.mode==='h'&&SH&&$('shEd').style.display!=='none',code=ed&&!SH._new?SH.code:'';
  document.querySelectorAll('#shCons [data-dcn]').forEach(el=>{el.innerHTML=dcTxt(dcOf(code,el.dataset.dcn).length,dcLack(code,el.dataset.dcn).length)});
  const L=code?dcShipLack(code):[],b=$('sh_dc');b.style.display=dcCan()&&dcOffice()?'':'none';b.innerHTML=UIC('file')+' '+dcTxt(code?dcAt(code).items.length:0,L.reduce((a,x)=>a+x.k.length,0));
  $('shDcW').innerHTML=L.length?`<div class="shWarn dcWr"><span>${_t("مستندات مطلوبة لم تُضف بعد")}: ${L.map(x=>`<b>${esc(x.n)}</b> (${x.k.map(dcK).join(dcSep())})`).join(dcSep())}</span><button type="button" class="b2" data-dco="all">${_t("فتح المستندات")}</button></div>`:'';
  if(S.mode==='w'&&$('whDc')&&WH.ed)$('whDc').innerHTML=dcWhBody(WH.ed)}
/* ما ينقص الشحنة، باسم كل حمولة */
function dcShipLack(code){const h=SHS.get()[code];return[{cid:'',n:_t("الشحنة كاملة")}].concat(((h&&h.cons)||[]).map(c=>({cid:c.id,n:c.cust||'—'}))).map(x=>Object.assign(x,{k:dcLack(code,x.cid)})).filter(x=>x.k.length)}

/* ---------- كل ما ينقص: «يحتاج إجراء»، وبطاقات اللوحة، والتنبيه عند الانطلاق ---------- */
async function dcPull(){if(!dcCan())return;DC.on=1;try{const was=JSON.stringify(DC.miss);DC.miss=(await api('dcmiss')).items||[];if(JSON.stringify(DC.miss)===was)return;
    if(S.mode==='d')dashDraw();else if(S.mode==='h'&&$('shLst').style.display!=='none')shDraw()}catch(e){}}
const dcOpenShip=h=>h&&!(h.posted&&shStat(Object.assign({cons:[]},h))==='dn');   // الشحنة المقفلة لا يُطلب لها شيء بعد
function dcTodo(){if(!DC||!dcCan())return[];const H=SHS.get(),M=WHS();
  return DC.miss.map(m=>{const s=m.k.map(dcK).join(dcSep()),k='dc:'+m.ship+'|'+m.cid;if(m.ship==='WH'){const r=M[m.cid];return r?{k:k,t:r.cu||r.code,s:s+' · '+iso(r.code||'')+' · '+_t("المستودع")}:null}
    const h=H[m.ship];if(!dcOpenShip(h))return null;const c=(h.cons||[]).find(x=>x.id===m.cid);return m.cid&&!c?null:{k:k,t:c?c.cust||'—':_t("الشحنة كاملة"),s:s+' · '+iso(m.ship)}}).filter(Boolean)}
const dcMissOf=code=>DC&&dcCan()&&dcOpenShip(SHS.get()[code])?DC.miss.filter(m=>m.ship===code):[];
async function dcWarn(code){if(!dcCan())return;if(!DC.l[code]||DC.l[code].of!==dcSig(code))await dcLoad(code);const L=dcShipLack(code);
  if(L.length)toast(_t("مستندات مطلوبة لم تُضف بعد")+': '+L.slice(0,3).map(x=>x.n+' ('+x.k.map(dcK).join(dcSep())+')').join(dcSep())+(L.length>3?'…':''),'err')}
async function dcLive(){if(!dcCan())return;const w=$('mDc').classList.contains('on')&&DC.w?DC.w.ship:'',L=new Set([w,S.mode==='w'?'WH':'',S.mode==='h'&&SH&&!SH._new&&$('shEd').style.display!=='none'?SH.code:''].filter(Boolean));
  Object.keys(DC.l).forEach(k=>{if(!L.has(k))delete DC.l[k]});for(const s of L)await dcLoad(s,true);if(w&&!DC.f)dcDraw();if(S.mode==='w'&&!WH.ed)whDraw();await dcPull()}
/* مستندات تُحذف مع الشحنة: ما كُتب فيها مباشرة. مستندات حمولات المستودع تعود معها */
const dcOwn=(code,cid)=>{const h=SHS.get()[code]||{},wh=new Set((h.cons||[]).filter(c=>c.wid).map(c=>c.id));return DC&&DC.l[code]?DC.l[code].items.filter(x=>!wh.has(x.cid)&&(cid===undefined||x.cid===cid)).length:0};

/* ---------- النافذة: مستندات حمولة واحدة، أو الشحنة كلها بحمولاتها ---------- */
function dcOwners(w){if(w.ship==='WH'){const r=WHS()[w.cid]||{};return[{cid:w.cid,wid:w.cid,n:r.cu||'—',s:[r.code,r.goods]}]}
  const h=SHS.get()[w.ship]||{},L=(h.cons||[]).map(c=>({cid:c.id,wid:c.wid,n:c.cust||'—',s:[c.wcode,c.goods]}));return w.all?[{cid:'',n:_t("الشحنة كاملة"),s:[h.bl,h.cont]}].concat(L):L.filter(x=>x.cid===w.cid)}
const dcOwner=(ship,cid)=>dcOwners({ship:ship,cid:cid,all:ship!=='WH'}).find(x=>x.cid===cid)||{cid:cid,n:'',s:[]};
const dcRef=(ship,cid)=>{const o=dcOwner(ship,cid);return ship==='WH'?(o.s[0]||'')+' · '+o.n:ship+(cid?' · '+o.n:'')};
function dcGroup(ship,o){const L=dcOf(ship,o.cid),need=dcNeed(ship,o.cid),lack=dcLack(ship,o.cid),ed=dcW(ship,o.wid),pick=DC.nd===ship+'|'+o.cid;
  return `<section class="dcG" data-dcs="${esc(ship)}" data-dcc="${esc(o.cid)}"><header><div><b>${esc(o.n)}</b>${o.s.some(Boolean)?`<small>${o.s.filter(Boolean).map(x=>`<bdi>${esc(x)}</bdi>`).join(' · ')}</small>`:''}</div>${ed?`<button type="button" class="b2" data-dco="need" aria-expanded="${pick}">${_t("تحديد المطلوب")}</button><button type="button" class="b2 dcAdd" data-dco="add">+ ${_t("إضافة مستند")}</button>`:''}</header>`+
   (pick?`<div class="dcP"><p class="hint">${_t("اختر المستندات التي يجب أن تكون موجودة قبل انطلاق الشحنة. يظهر تنبيه إلى أن تُضاف، ولا يمنع العمل")}.</p><div class="dcC">${DCK.slice(0,5).map(([k])=>`<button type="button" class="chip${need.includes(k)?' on':''}" aria-pressed="${need.includes(k)}" data-dco="tog" data-k="${k}">${dcK(k)}</button>`).join('')}</div></div>`:'')+
   lack.map(k=>`<div class="dcR lack"><span class="dcI">${UIC('warn')}</span><div class="dcT"><b>${dcK(k)}</b><small>${_t("مطلوب، لم يُضف بعد")}</small></div>${ed?`<button type="button" class="b2" data-dco="add" data-k="${k}">${_t("إضافة")}</button>`:''}</div>`).join('')+
   L.map(x=>`<button type="button" class="dcR" data-dco="view" data-id="${esc(x.id)}"><span class="dcI">${x.mime==='application/pdf'?'PDF':UIC('img')}</span><span class="dcT"><b>${esc(dcN(x))}</b>${x.no||x.date?`<span>${[x.no?`<bdi dir="ltr">${esc(x.no)}</bdi>`:'',x.date?`<bdi dir="ltr">${esc(x.date)}</bdi>`:''].filter(Boolean).join(' · ')}</span>`:''}<small>${[x.by?esc(x.by):'',`<bdi dir="ltr">${shDate(x.ts)}</bdi>`,`<bdi dir="ltr">${xsKB(x.size)}</bdi>`].filter(Boolean).join(' · ')}</small></span><span class="dcGo">${_t("عرض")}</span></button>`).join('')+
   (L.length||lack.length?'':`<p class="dcE">${DC.l[ship]?_t("لا مستندات بعد"):DC.bad[ship]?_t("تعذر الاتصال بالخادم"):_t("جارٍ التحميل")+'…'}</p>`)+`</section>`}
async function dcOpen(ship,cid,all){if(!dcCan()){toast(_t("المستندات تحتاج الاتصال بالخادم"),'err');return}
  const w=DC.w={ship:ship,cid:cid||'',all:!!all};DC.nd='';if(DC.f&&!(DC.f.ship===ship&&(all||DC.f.cid===w.cid)))DC.f=null;
  $('mDc').classList.add('on');dcDraw();await dcLoad(ship,true);if(DC.w===w&&!DC.f)dcDraw()}
/* من صفحة الشحنة: الخادم يعرف الشحنة المحفوظة فقط */
async function dcFromShip(cid,all){const o=SHS.get()[SH.code];if(SH._new||!o||(cid&&!(o.cons||[]).some(c=>c.id===cid))){if(!(await shSave(true)))return}dcOpen(SH.code,cid,all)}
function dcDraw(){const w=DC.w;if(!w)return;const f=DC.f;
  $('dcT').textContent=f?(f.ed?_t("تعديل بيانات المستند"):_t("إضافة مستند")):(w.all?_t("مستندات الشحنة"):_t("مستندات الحمولة"))+(w.ship==='WH'?'':' — '+w.ship);
  $('dcBody').innerHTML=f?dcFormHtml(f):dcOwners(w).map(o=>dcGroup(w.ship,o)).join('')+`<p class="hint">${_t("للاستعمال الداخلي: لا تظهر للعميل ولا لمن يسجّل التسليم فقط")}.</p>`}
/* في نموذج المستودع: القائمة نفسها داخل الصفحة */
const dcWhBody=r=>dcGroup('WH',{cid:r.id,wid:r.id,n:_t("مستندات الحمولة"),s:[]});
function dcWhHtml(r){if(!DC||!dcCan())return'';dcLoad('WH');return `<div class="xsSec" id="whDc">${dcWhBody(r)}</div>`}
async function dcReady(ship,cid){if(ship!=='WH')return true;if(WH.ed&&WH.ed.id===cid&&(WH.ed._new||!WHS()[cid])&&!(await whSave(true)))return false;
  if(await whPush())return true;toast(_t("تعذّرت مزامنة الحمولة مع الخادم — حاول مجدداً"),'err');return false}
async function dcToggle(ship,cid,k){if(!(await dcReady(ship,cid)))return;const l=DC.l[ship]=dcAt(ship),was=dcNeed(ship,cid),now=was.includes(k)?was.filter(x=>x!==k):was.concat(k),put=v=>{l.need=l.need.filter(x=>x.cid!==cid).concat(v.length?[{cid:cid,k:v}]:[]);dcDraw();dcMarks()};put(now);
  try{const j=await api('dcneed',{ship:ship,cid:cid,k:now});put(j.k);logAct('تحديد المستندات المطلوبة',dcRef(ship,cid)+(j.k.length?' · '+j.k.map(x=>DCK.find(y=>y[0]===x)[1]).join('، '):''));dcPull()}catch(e){put(was);toast(e.net?_t("تعذر الاتصال بالخادم"):_t(e.message),'err')}}

/* ---------- الإضافة والتعديل ---------- */
const dcId=()=>'DC-'+Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,10).padEnd(6,'0');
function dcForm(ship,cid,k,x){const o=DC.f;if(!x&&o&&!o.ed&&o.ship===ship&&o.cid===cid&&(o.pdf||o.pg.length)){if(k)o.k=k}   // أُغلقت النافذة قبل الحفظ: الملف المختار ما زال هنا
  else DC.f=x?{ship:ship,cid:cid,ed:x.id,k:x.k,t:x.t,no:x.no,date:x.date}:{ship:ship,cid:cid,id:dcId(),k:k||'',t:'',no:'',date:'',pg:[],pdf:null,sent:0};
  if(!DC.w||DC.w.ship!==ship)DC.w={ship:ship,cid:cid};$('mDc').classList.add('on');dcDraw()}
function dcKeep(){const f=DC.f;if(!f)return;[['t','dc_t'],['no','dc_no'],['date','dc_date']].forEach(([k,i])=>{if($(i))f[k]=$(i).value.trim()})}
function dcFormHtml(f){const o=dcOwner(f.ship,f.cid),cam=matchMedia('(pointer:coarse)').matches,pdf=f.pdf;
  return `<div class="dcFm"><p class="hint">${[o.n,...o.s].filter(Boolean).map(x=>`<bdi>${esc(x)}</bdi>`).join(' · ')}</p>
  <div class="dcC" role="group" aria-label="${_t("نوع المستند")}">${DCK.map(([k])=>`<button type="button" class="chip${f.k===k?' on':''}" aria-pressed="${f.k===k}" data-dco="kind" data-k="${k}">${dcK(k)}</button>`).join('')}</div>
  <div class="dcFl">${f.k==='oth'?`<label class="dnFld full"><span>${_t("اسم المستند")}</span><input id="dc_t" maxlength="80" autocomplete="off" value="${esc(f.t)}"></label>`:''}<label class="dnFld"><span>${_t("رقم المستند (اختياري)")}</span><input id="dc_no" dir="ltr" maxlength="60" autocomplete="off" value="${esc(f.no)}"></label><label class="dnFld"><span>${_t("تاريخ المستند (اختياري)")}</span><input id="dc_date" type="date" value="${esc(f.date)}"></label></div>`+
  (f.ed?'':`<div class="dcFz">${pdf?`<div class="dcPf"><span class="dcI">PDF</span><span class="dcT"><b><bdi>${esc(pdf.name)}</bdi></b><small dir="ltr">${xsKB(pdf.size)}</small></span><button type="button" class="ib" data-dco="nopdf" aria-label="${_t("حذف")}">✕</button></div>`:''}${f.pg.length?`<div class="phGrid">${f.pg.map((p,i)=>`<div class="ph"><img src="${p.u}" alt="${_t("صفحة")} ${i+1}"><small>${_t("صفحة")} ${i+1}</small><button type="button" class="dcX" data-dco="nopg" data-i="${i}" aria-label="${_t("حذف")} ${i+1}">✕</button></div>`).join('')}</div>`:''}
   <div class="dcPb">${cam?`<button type="button" class="b2" data-dco="cam">${UIC('cam')}${f.pg.length?_t("تصوير صفحة أخرى"):_t("تصوير الورقة")}</button>`:''}<button type="button" class="b2" data-dco="file">${UIC('clip')}${f.pg.length?_t("إضافة صور أخرى"):pdf?_t("اختيار ملف آخر"):_t("اختيار ملف PDF أو صور")}</button></div>
   <p class="hint">${_t("ملف PDF واحد حتى 15 ميغابايت، أو صور صفحات المستند نفسه وتُجمع في ملف واحد")}.</p></div>`)+
  `<div class="cr dnFt"><button class="b1" type="button" id="dc_go" data-dco="save">${_t("حفظ المستند")}</button><button class="b2" type="button" data-dco="back">${_t("رجوع")}</button></div></div>`}
const dcBytes=s=>{const b=atob(s),u=new Uint8Array(b.length);for(let i=0;i<b.length;i++)u[i]=b.charCodeAt(i);return u};
async function dcPick(files){const f=DC.f;if(!f||f.ed||f.busy)return;dcKeep();const pdf=files.filter(x=>x.type==='application/pdf'||/\.pdf$/i.test(x.name||'')),im=files.filter(x=>/^image\//.test(x.type)&&!pdf.includes(x));
  if(pdf.length+im.length<files.length){toast(_t("ملف غير مدعوم (PDF أو صورة فقط)"),'err');return}
  if(pdf.length>1||(pdf.length&&im.length)){toast(_t("اختر ملف PDF واحداً، أو صور صفحات المستند نفسه"),'err');return}
  f.id=dcId();f.sent=0;   // محتوى آخر، فمستند آخر على الخادم
  if(pdf.length){if(pdf[0].size>DCMAX){toast(_t("الملف أكبر من 15 ميغابايت"),'err');return}f.pdf=pdf[0];f.pg=[];dcDraw();return}
  f.pdf=null;let bad=0;for(const x of im){try{const u=await phShrink(x,2200,.75);f.pg.push({u:u,b:dcBytes(u.split(',')[1])})}catch(e){bad++}if(DC.f!==f)return;dcKeep();dcDraw()}
  if(bad)toast(_t("تعذّرت قراءة بعض الصور"),'err')}
/* مقاس صورة JPEG وعدد ألوانها من ترويستها */
function jpgSize(b){let i=2;while(i+9<b.length){if(b[i]!==255){i++;continue}const m=b[i+1];if(m===255){i++;continue}if(m===1||(m>=0xD0&&m<=0xD8)){i+=2;continue}
    if(m>=0xC0&&m<=0xCF&&m!==0xC4&&m!==0xC8&&m!==0xCC)return{h:b[i+5]<<8|b[i+6],w:b[i+7]<<8|b[i+8],n:b[i+9]};i+=2+(b[i+2]<<8|b[i+3])}return null}
/* صفحات JPEG في ملف PDF واحد: كل صورة صفحة A4 باتجاهها، كما هي دون إعادة ضغط */
function pdfPages(L){const enc=new TextEncoder(),out=[],at=[];let n=0;const put=x=>{const b=typeof x==='string'?enc.encode(x):x;out.push(b);n+=b.length},obj=(i,s)=>{at[i]=n;put(i+' 0 obj\n'+s)};
  put('%PDF-1.4\n%âãÏÓ\n');obj(1,'<</Type/Catalog/Pages 2 0 R>>\nendobj\n');obj(2,'<</Type/Pages/Kids['+L.map((_,i)=>(3+i*3)+' 0 R').join(' ')+']/Count '+L.length+'>>\nendobj\n');
  L.forEach((b,i)=>{const s=jpgSize(b),o=3+i*3,W=s.w>s.h?842:595,H=s.w>s.h?595:842,k=Math.min(W/s.w,H/s.h),w=s.w*k,h=s.h*k,c=`q ${w.toFixed(2)} 0 0 ${h.toFixed(2)} ${((W-w)/2).toFixed(2)} ${((H-h)/2).toFixed(2)} cm /I Do Q`;
    obj(o,`<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${W} ${H}]/Resources<</XObject<</I ${o+1} 0 R>>>>/Contents ${o+2} 0 R>>\nendobj\n`);
    obj(o+1,`<</Type/XObject/Subtype/Image/Width ${s.w}/Height ${s.h}/ColorSpace/${s.n===1?'DeviceGray':'DeviceRGB'}/BitsPerComponent 8/Filter/DCTDecode/Length ${b.length}>>\nstream\n`);put(b);put('\nendstream\nendobj\n');
    obj(o+2,`<</Length ${c.length}>>\nstream\n${c}\nendstream\nendobj\n`)});
  const x=n,N=3+L.length*3;put('xref\n0 '+N+'\n0000000000 65535 f \n'+Array.from({length:N-1},(_,i)=>String(at[i+1]).padStart(10,'0')+' 00000 n \n').join('')+`trailer\n<</Size ${N}/Root 1 0 R>>\nstartxref\n${x}\n%%EOF\n`);
  return new Blob(out,{type:'application/pdf'})}
async function dcSave(){const f=DC.f;if(!f||f.busy)return;dcKeep();if(!f.k){toast(_t("اختر نوع المستند"),'err');return}
  const b=$('dc_go'),say=t=>{if(DC.f===f&&$('dc_go'))$('dc_go').textContent=t},m={cid:f.cid,k:f.k,t:f.k==='oth'?f.t:'',no:f.no,date:f.date},done=(x,act,msg)=>{const l=DC.l[f.ship]=dcAt(f.ship);l.items=l.items.filter(y=>y.id!==x.id).concat(x).sort((p,q)=>p.ts-q.ts);if(DC.f===f)DC.f=null;dcDraw();dcMarks();logAct(act,dcRef(f.ship,f.cid)+' · '+(x.k==='oth'&&x.t?x.t:DCK.find(y=>y[0]===x.k)[1])+(x.no?' '+x.no:''));toast(msg);dcPull()};
  let file=null;if(!f.ed){if(!f.pdf&&!f.pg.length){toast(_t("أضف ملف المستند أو صوره أولاً"),'err');return}
    file=f.pdf||(f.pg.length===1?new Blob([f.pg[0].b],{type:'image/jpeg'}):pdfPages(f.pg.map(p=>p.b)));if(file.size>DCMAX){toast(_t("الملف أكبر من 15 ميغابايت"),'err');return}}
  f.busy=true;b.disabled=true;try{
    if(f.ed){done((await api('dcset',Object.assign({id:f.ed},m))).item,'تعديل مستند',_t("تم حفظ بيانات المستند"));return}
    if(!(await dcReady(f.ship,f.cid)))return;const n=Math.ceil(file.size/DCP);let j=null;
    for(let i=f.sent;i<n;i++){say(_t("جارٍ الرفع")+(n>1?' '+(i+1)+'/'+n:'')+'…');j=await api('dcadd',Object.assign({ship:f.ship,id:f.id,name:f.pdf?f.pdf.name:'',mime:f.pdf||f.pg.length>1?'application/pdf':'image/jpeg',size:file.size,parts:n,n:i,d:await xsB64(file.slice(i*DCP,(i+1)*DCP))},m));f.sent=i+1}
    done(j.item,'إضافة مستند',_t("تمت إضافة المستند"))
  }catch(e){if(!e.net)f.sent=0;toast(e.net?_t("تعذر الاتصال بالخادم")+' — '+_t("لم يُحفظ المستند، اضغط «حفظ المستند» للمتابعة"):_t(e.message),'err')}finally{f.busy=false;if($('dc_go')){$('dc_go').disabled=false;say(_t("حفظ المستند"))}}}

/* ---------- العرض والتنزيل والمشاركة ---------- */
async function dcBlob(x,on){const out=[];for(let i=0;i<x.parts;i++){on&&on(i);const j=await api('dcget',{id:x.id,n:i});out.push(dcBytes(j.d))}return new Blob(out,{type:x.mime})}
const dcExt=x=>x.mime==='application/pdf'?'.pdf':x.mime==='image/png'?'.png':'.jpg',dcFn=x=>[DC.w?x.cid?dcOwner(DC.w.ship,x.cid).n:DC.w.ship:'',dcN(x),x.no].filter(Boolean).join(' - ').replace(/[\\/:*?"<>|]+/g,'-').slice(0,110)+dcExt(x);
function dcFree(){if(DC.v&&DC.v.u)URL.revokeObjectURL(DC.v.u);DC.v=null}
async function dcView(id){const x=dcAt(DC.w.ship).items.find(y=>y.id===id);if(!x)return;dcFree();const v=DC.v={x:x},B=$('dcVB'),ed=dcW(DC.w.ship,dcOwner(DC.w.ship,x.cid).wid);$('dcVT').textContent=dcN(x)+(x.no?' '+x.no:'');
  $('dcVA').innerHTML=(ed?`<button type="button" class="b2" data-dco="edit">${_t("تعديل البيانات")}</button><button type="button" class="b3" data-dco="del">${_t("حذف")}</button>`:'')+`<button type="button" class="b2" data-dco="share" hidden>${_t("مشاركة")}</button><button type="button" class="b1" data-dco="dl" disabled>${_t("تنزيل")}</button>`;
  B.innerHTML=`<p class="empty">${_t("جارٍ التحميل")}…</p>`;$('mDcV').classList.add('on');
  try{v.b=await dcBlob(x,i=>{if(i&&DC.v===v)B.innerHTML=`<p class="empty">${_t("جارٍ التحميل")} ${i+1}/${x.parts}…</p>`});if(DC.v!==v)return;v.u=URL.createObjectURL(v.b);
    const fl=v.f=new File([v.b],dcFn(x),{type:x.mime}),sh=$('dcVA').querySelector('[data-dco=share]');$('dcVA').querySelector('[data-dco=dl]').disabled=false;try{sh.hidden=!(navigator.canShare&&navigator.canShare({files:[fl]}))}catch(e){}
    B.innerHTML=x.mime!=='application/pdf'?`<img src="${v.u}" alt="${esc(dcN(x))}">`:navigator.pdfViewerEnabled&&!matchMedia('(pointer:coarse)').matches?`<iframe src="${v.u}" title="${esc(dcN(x))}"></iframe>`:`<div class="empty"><p>${esc(fl.name)}<br><small dir="ltr">${xsKB(v.b.size)}</small></p><a class="b1" href="${v.u}" target="_blank" rel="noopener">${_t("فتح الملف")}</a></div>`}
  catch(e){if(DC.v===v)B.innerHTML=`<p class="empty">${e.net?_t("تعذر الاتصال بالخادم"):esc(_t(e.message))}</p>`}}
function dcDown(){const v=DC.v;if(!v||!v.u)return;const a=document.createElement('a');a.href=v.u;a.download=v.f.name;document.body.appendChild(a);a.click();a.remove()}
async function dcDel(b){const v=DC.v;if(!v)return;if(!b.dataset.arm){b.dataset.arm='1';b.textContent=_t("تأكيد الحذف؟");setTimeout(()=>{b.dataset.arm='';b.textContent=_t("حذف")},3000);return}
  b.disabled=true;try{await api('dcdel',{id:v.x.id});Object.values(DC.l).forEach(l=>l.items=l.items.filter(y=>y.id!==v.x.id));logAct('حذف مستند',dcRef(DC.w.ship,v.x.cid)+' · '+(v.x.k==='oth'&&v.x.t?v.x.t:DCK.find(y=>y[0]===v.x.k)[1])+(v.x.no?' '+v.x.no:''));dcFree();$('mDcV').classList.remove('on');dcDraw();dcMarks();toast(_t("حُذف المستند"));dcPull()}catch(e){b.disabled=false;toast(e.net?_t("تعذر الاتصال بالخادم"):_t(e.message),'err')}}

/* ---------- الأحداث والربط ببقية الصفحات ---------- */
document.addEventListener('click',async e=>{const t=e.target,b=t.closest&&t.closest('[data-dco],[data-tq^="dc:"]');if(!b)return;
  if(b.dataset.tq){const [s,c]=b.dataset.tq.slice(3).split('|');dcOpen(s,c,!c);return}
  const a=b.dataset.dco,g=b.closest('.dcG'),ship=g?g.dataset.dcs:'',cid=g?g.dataset.dcc:'',f=DC.f;
  if(a==='open')dcFromShip(b.dataset.dcc);
  else if(a==='all')dcFromShip('',true);
  else if(a==='need'){const k=ship+'|'+cid;DC.nd=DC.nd===k?'':k;dcDraw();dcMarks()}
  else if(a==='tog')dcToggle(ship,cid,b.dataset.k);
  else if(a==='add'){if(await dcReady(ship,cid))dcForm(ship,cid,b.dataset.k)}
  else if(a==='view'){if(!DC.w||DC.w.ship!==ship)DC.w={ship:ship,cid:cid};dcView(b.dataset.id)}
  else if(a==='kind'){dcKeep();f.k=b.dataset.k;dcDraw();if(f.k==='oth')$('dc_t').focus()}
  else if(a==='file')$('dcFile').click();else if(a==='cam')$('dcCam').click();
  else if(a==='nopdf'){dcKeep();f.pdf=null;dcDraw()}
  else if(a==='nopg'){dcKeep();f.pg.splice(+b.dataset.i,1);f.id=dcId();f.sent=0;dcDraw()}
  else if(a==='save')dcSave();
  else if(a==='back'){DC.f=null;dcDraw()}
  else if(a==='edit'){const x=DC.v.x;$('mDcV').classList.remove('on');dcForm(DC.w.ship,x.cid,'',x)}
  else if(a==='del')dcDel(b);else if(a==='dl')dcDown();
  else if(a==='share'){try{await navigator.share({files:[DC.v.f],title:DC.v.f.name})}catch(x){}}});
$('sh_dc').addEventListener('click',()=>{if(SH)dcFromShip('',true)});
['dcFile','dcCam'].forEach(id=>$(id).addEventListener('change',e=>{const fs=[...e.target.files];e.target.value='';if(fs.length)dcPick(fs)}));
/* إفلات ملف فوق النافذة يفتح الإضافة لصاحب المكان */
$('mDc').addEventListener('dragover',e=>{if(e.dataTransfer&&[...e.dataTransfer.types].includes('Files'))e.preventDefault()});
$('mDc').addEventListener('drop',e=>{const fs=e.dataTransfer?[...e.dataTransfer.files]:[];if(!fs.length)return;e.preventDefault();const w=DC.w;if(!DC.f){const g=e.target.closest('.dcG'),cid=g?g.dataset.dcc:w.cid;if(!dcW(w.ship,dcOwner(w.ship,cid).wid))return;dcForm(w.ship,cid)}dcPick(fs)});
{const _r=shRender;shRender=function(){_r.apply(this,arguments);dcMarks();if(SH&&!SH._new)dcLoad(SH.code)}}
{const _d=dashLoad;dashLoad=async function(){if(!DC.on)dcPull();await _d.apply(this,arguments)}}
{const _o=shOpen;shOpen=async function(){await _o.apply(this,arguments);if(!DC.on)dcPull()}}
{const _o=whOpen;whOpen=async function(){await _o.apply(this,arguments);if(!DC.on)dcPull();await dcLoad('WH',true);if(S.mode==='w'&&!WH.ed)whDraw()}}
{const _m=shMove;shMove=async function(code,k){const ok=await _m.apply(this,arguments);if(ok&&k==='tr')dcWarn(code);return ok}}
