/* ===== المستودع: استلام الحمولات وحفظها قبل تحميلها في شحنة =====
   كل حمولة مستودع سجل مستقل في مفتاح KV مشترك pst_wh (id → سجل) فلا تتعارض مع تعديل الشحنات.
   الصور في جدول photos بشحنة وهمية 'WH' وتنتقل مع الحمولة عند تحميلها في شحنة (وتعود عند إزالتها منها).
   الحالة تُشتقّ من الشحنة نفسها (whState) فلا تبقى حمولة «محمّلة» إن حُذفت من الشحنة. */
const WH_K='pst_wh',WHU=['كرتون','باليت','كيس','صندوق','برميل','لفة','قطعة'];
const WHS=()=>LS.get(WH_K,{});
const WH={nc:null,q:'',f:'in',ed:null,pc:{},th:{},pv:null,pend:[]};
const r3=x=>Math.round((+x||0)*1000)/1000,wf=(v,d)=>(+v||0).toLocaleString('en-US',{maximumFractionDigits:d==null?3:d});
const whVol=l=>r3(num(l.n)*num(l.l)*num(l.w)*num(l.h)/1e6);
function whCalc(r){let pk=0,cbm=0,kg=0;(r.lines||[]).forEach(l=>{pk+=num(l.n);cbm+=num(l.n)*num(l.l)*num(l.w)*num(l.h)/1e6;kg+=num(l.kg)});return{pk:pk,cbm:r3(cbm),kg:r2(kg)}}
const whBlankLine=()=>({n:'',u:'',l:'',w:'',h:'',kg:''});
const whBlank=()=>({id:newCid(),code:'',date:shToday(),cu:'',cc:'',ci:'',snP:'',snA:'',rcN:'',rcP:'',rcC:'',rcA:'',nt:'',goods:'',lines:[whBlankLine()],pr:'',pcu:(curList().find(c=>c.on!==0)||{tok:'$'}).tok,pd:'',ship:'',cons:'',_new:true});
function whState(r){if(!r.ship)return'in';const h=SHS.get()[r.ship];return h&&(h.cons||[]).some(c=>c.wid===r.id)?'ld':'in'}
const whEd=()=>can('wh'),whPk=r=>whState(r)==='ld'?{ship:r.ship,cid:r.cons}:{ship:'WH',cid:r.id};
const whPhList=r=>{const k=whPk(r);return(WH.pc[k.ship]||[]).filter(x=>x.cid===k.cid)};
async function whPhFetch(ship,force){if(!SRV.on)return;if(WH.pc[ship]&&!force)return;try{const j=await api('phlist',{ship:ship});WH.pc[ship]=j.items||[]}catch(e){}}
/* ---------- الصفحة ---------- */
async function whOpen(){if(!need('wh'))return;setMode('w');WH.ed=null;{const d=whDraftLoad();if(d&&whEd()){WH.ed=d;toast(_t("تمت استعادة الحمولة غير المحفوظة"))}}whDraw();await shLoad();await whReconcile();await whPhFetch('WH',true);if(S.mode==='w')whDraw()}
function whDraw(){const box=$('wh');if(!box||S.mode!=='w')return;
  if(!can('wh')){box.innerHTML='<p class="hint">'+esc(_t("لا تملك صلاحية"))+'</p>';return}
  box.innerHTML=WH.ed?whForm():whList();if(WH.ed)whPhDraw()}
function whList(){const M=Object.values(WHS()).filter(r=>r&&r.id),q=nk(WH.q);
  const A=M.map(r=>({r:r,st:whState(r)})),inn=A.filter(x=>x.st==='in'),T=inn.reduce((a,x)=>{a.pk+=num(x.r.pk);a.cbm+=num(x.r.cbm);a.kg+=num(x.r.kg);return a},{pk:0,cbm:0,kg:0});
  const L=A.filter(x=>(WH.f==='all'||x.st===WH.f)&&(!q||nk([x.r.code,x.r.cu,x.r.cc,x.r.rcN,x.r.rcP,x.r.rcC,x.r.goods].join(' ')).includes(q))).sort((a,b)=>(b.r.date||'').localeCompare(a.r.date||'')||(b.r.code||'').localeCompare(a.r.code||''));
  const chip=(k,t,n)=>`<button type="button" class="chip${WH.f===k?' on':''}" data-wf="${k}">${t}<small>${n}</small></button>`;
  return `<div class="xsHd"><div><h2>${_t("المستودع")}</h2><p class="hint">${_t("حمولات مستلمة وبانتظار تحميلها في شحنة")}.</p></div><div class="xsAct"><button class="b1" type="button" data-wf="new">+ ${_t("استلام حمولة")}</button></div></div>`+
   `<div class="kpi"><div class="k"><span>${_t("حمولات في المستودع")}</span><b>${inn.length}</b></div><div class="k"><span>${_t("القطع")}</span><b>${wf(T.pk,0)}</b></div><div class="k"><span>${_t("الحجم م³")}</span><b>${wf(T.cbm)}</b></div><div class="k"><span>${_t("الوزن كغ")}</span><b>${wf(T.kg,1)}</b></div></div>`+
   `<div class="chips">${chip('in',_t("في المستودع"),inn.length)}${chip('ld',_t("محمّلة في شحنة"),A.length-inn.length)}${chip('all',_t("الكل"),A.length)}</div>`+
   `<div class="whQ"><input type="search" id="whQ" value="${esc(WH.q)}" placeholder="${esc(_t("بحث بالكود أو العميل أو المستلم"))}" autocomplete="off"></div>`+
   (L.length?`<div class="whG">${L.map(x=>whCard(x.r,x.st)).join('')}</div>`:`<div class="xsEmpty">${A.length?_t("لا نتائج مطابقة"):_t("لا توجد حمولات في المستودع بعد. اضغط «استلام حمولة» لإضافة أول حمولة")}.</div>`)}
/* المالية: سعر البيع والمبلغ المستلم. حالة المستحقات تُشتقّ منهما، ولا تُرسل الأرقام في الواتساب بل الحالة فقط */
function whPay(r){const P=num(r.pr),D=num(r.pd);if(!(P>0))return{k:'none',P:P,D:D,rem:0};if(!(D>0))return{k:'unpaid',P:P,D:0,rem:P};if(D>=P-.005)return{k:'paid',P:P,D:D,rem:0};return{k:'part',P:P,D:D,rem:r3(P-D)}}
const whPayTxt=y=>y.k==='paid'?_t("مدفوعة بالكامل"):y.k==='part'?_t("مدفوع جزء والمتبقي جزء"):y.k==='unpaid'?_t("غير مدفوعة"):'';
function whPayHtml(r){const y=whPay(r);if(y.k==='none')return`<span class="whPy">${_t("لم يُحدَّد سعر البيع")}</span>`;const cu=r.pcu||'';
  return`<span class="whPy ${y.k}">${esc(whPayTxt(y))}</span>`+(y.k==='part'?`<span>${_t("المتبقي")}: <b dir="ltr">${fm(y.rem,cu)}</b></span>`:y.k==='unpaid'?`<span>${_t("المتبقي")}: <b dir="ltr">${fm(y.rem,cu)}</b></span>`:'')}
function whCard(r,st){const n=(WH.pc.WH||[]).filter(x=>x.cid===r.id).length,sh=SHS.get()[r.ship];
  return `<article class="whC" data-id="${esc(r.id)}" tabindex="0"><div class="whT"><b dir="ltr">${esc(r.code)}</b><span class="whB ${st}">${st==='ld'?esc(_t("محمّلة"))+' <bdi dir="ltr">'+esc(r.ship)+'</bdi>':esc(_t("في المستودع"))}</span></div>`+
   `<div class="whR"><span>${_t("المرسل")}</span><b>${esc(r.cu)}</b>${r.cc?` <small dir="ltr">${esc(r.cc)}</small>`:''}</div>`+
   `<div class="whR"><span>${_t("المستلم")}</span><b>${esc(r.rcN||'—')}</b>${r.rcC?' · '+esc(r.rcC):''}</div>`+
   (whPay(r).k==='none'?'':`<div class="whR"><span>${_t("المستحقات")}</span>${whPayHtml(r)}</div>`)+
   `<div class="whN"><span>${wf(r.pk,0)} ${_t("قطعة")}</span><span dir="ltr">${wf(r.cbm)} m³</span><span dir="ltr">${wf(r.kg,1)} kg</span>${n?`<span>${n} ${_t("صور")}</span>`:''}${dcTag(r.id)}</div>`+
   `<div class="whA"><button type="button" class="b2" data-wa="open">${_t("فتح")}</button><button type="button" class="b2" data-wa="share">${_t("واتساب")}</button>${st==='in'&&can('ship')?`<button type="button" class="b2" data-wa="load">${_t("تحميل في شحنة")}</button>`:''}</div></article>`}
/* ---------- نموذج الاستلام ---------- */
const WHK=['code','date','cu','snP','snA','rcN','rcP','rcC','rcA','nt','goods','pr','pcu','pd'];
const whLn=r=>(r.lines||[]).filter(l=>num(l.n)||num(l.kg)||num(l.l)||String(l.u||'').trim());
/* الحمولة «غير محفوظة» إن كانت جديدة أو عُدّلت بعد آخر حفظ أو فيها صور بانتظار الرفع: المشاركة لا تُفعَّل إلا للنسخة المحفوظة */
function whDirty(r){if(!r||r._new)return true;if(WH.pend&&WH.pend.length)return true;const s=WHS()[r.id];if(!s)return true;if(WHK.some(k=>String(r[k]==null?'':r[k])!==String(s[k]==null?'':s[k])))return true;return JSON.stringify(whLn(r))!==JSON.stringify(whLn(s))}
function whShareSync(){const b=document.querySelector('#wh [data-wf=share]');if(!b||!WH.ed)return;const d=whDirty(WH.ed);b.disabled=d;const h=$('whShHint');if(h)h.hidden=!d}
function whForm(){const r=WH.ed,ro=whState(r)==='ld',dis=ro?' disabled':'',T=whCalc(r),c=findCust(r.cu)||byCode(r.cu);
  const fld=(k,lab,ex,full)=>`<label class="xsF${full?' full':''}"><span>${lab}</span><input data-k="${k}" value="${esc(r[k])}"${ex||''}${dis}></label>`;
  return `<div class="xsHd"><div><h2>${r._new?_t("استلام حمولة جديدة"):esc(r.code)}</h2>${ro?`<p class="hint">${_t("هذه الحمولة محمّلة في الشحنة")} <b dir="ltr">${esc(r.ship)}</b> — ${_t("عدّل بياناتها من الشحنة")}.</p>`:`<p class="hint">${_t("الحجم يُحسب تلقائياً من الأبعاد والعدد")}.</p>`}</div><div class="xsAct"><button class="b2" type="button" data-wf="back">${_t("رجوع")}</button></div></div>`+
  `<datalist id="whCusts">${Object.values(CU.get()).map(x=>`<option value="${esc(x.name)}">${esc(x.code||'')}</option>`).join('')}</datalist><datalist id="whRcv">${rcvOpts(c)}</datalist><datalist id="whUnits">${WHU.map(u=>`<option value="${esc(_t(u))}"></option>`).join('')}</datalist>`+
  `<div class="xsSec"><b>${_t("الحمولة")}</b><div class="xsGrid">${fld('code',_t("كود الحمولة"),' dir="ltr" placeholder="'+esc(_t("كود العميل"))+'-001" autocomplete="off"'+(!r._new&&!(ME&&ME.admin)?' readonly':''))}${fld('date',_t("تاريخ الاستلام"),' type="date" dir="ltr"')}</div><p class="hint">${_t("يُولَّد تلقائياً عند اختيار العميل بالصيغة كود العميل-رقم، ويُقفل بعد الحفظ")}.</p></div>`+
  `<div class="xsSec"><b>${_t("المرسل")}</b><div class="xsGrid"><label class="xsF"><span>${_t("العميل (المرسل)")}</span><input data-k="cu" list="whCusts" value="${esc(r.cu)}" placeholder="${esc(_t("اختر عميلاً مسجلاً"))}" autocomplete="off"${dis}></label>`+
  `<div class="xsF"><span>${_t("كود العميل")}</span><div class="whCc" id="whCc">${whCustChip(c,r)}</div></div>${fld('snP',_t("هاتف المرسل"),' inputmode="tel" dir="ltr"')}${fld('snA',_t("عنوان المرسل"))}<div class="xsF full" id="whNc">${whNcHtml()}</div></div></div>`+
  `<div class="xsSec"><b>${_t("المستلم")}</b><div class="xsGrid">${fld('rcN',_t("اسم المستلم"),' list="whRcv" autocomplete="off"')}${fld('rcP',_t("هاتف المستلم"),' inputmode="tel" dir="ltr"')}${fld('rcC',_t("المدينة / الدولة"))}${fld('rcA',_t("عنوان المستلم"))}</div></div>`+
  `<div class="xsSec"><b>${_t("البضاعة")}</b><div class="xsGrid">${fld('goods',_t("وصف البضاعة"),'',1)}${fld('nt',_t("ملاحظات"),'',1)}</div></div>`+
  `<div class="xsSec"><b>${_t("المالية")}</b><p class="hint" style="margin:2px 0 8px">${_t("تظهر في واتساب حالة المستحقات فقط دون الأرقام")}.</p><div class="whMy"><label class="xsF"><span>${_t("سعر البيع")}</span><input data-k="pr" value="${esc(r.pr)}" inputmode="decimal" dir="ltr" autocomplete="off"></label><label class="xsF"><span>${_t("العملة")}</span><select data-k="pcu">${curOpts(r.pcu||'')}</select></label><label class="xsF full"><span>${_t("المبلغ المستلم")}</span><span class="whMr"><input data-k="pd" value="${esc(r.pd)}" inputmode="decimal" dir="ltr" autocomplete="off"><button type="button" class="b2" data-wf="payall">${_t("مدفوع بالكامل")}</button></span></label></div><div class="whPr" id="whPay">${whPayHtml(r)}</div></div>`+
  `<div class="xsSec"><b>${_t("القطع")}</b><p class="hint" style="margin:2px 0 8px">${_t("الأبعاد بالسنتيمتر، والوزن هو وزن السطر كله")}.</p><div id="whLines">${r.lines.map((l,i)=>whLine(l,i,ro)).join('')}</div>${ro?'':`<button type="button" class="addrow" data-wf="addl">+ ${_t("إضافة سطر")}</button>`}`+
  `<div class="whTot" id="whTot">${whTotHtml(T)}</div></div>`+
  `<div class="xsSec"><b>${_t("صور البضاعة")}</b> <span class="whPb"><button class="b2" type="button" data-wf="cam">${_t("التقاط صورة")}</button><button class="b2" type="button" data-wf="gal">${_t("من المعرض")}</button></span><p class="hint" id="whPh0" style="margin:6px 0"></p><div id="whPh" class="phGrid"></div></div>`+dcWhHtml(r)+
  `<div class="whFt"><button class="b1" type="button" data-wf="save">${_t(ro?"حفظ المبالغ":"حفظ")}</button><button class="b2" type="button" data-wf="share"${whDirty(r)?' disabled':''}>${_t("مشاركة عبر واتساب")}</button>${r._new||ro||!can('ship')?'':`<button class="b2" type="button" data-wf="load">${_t("تحميل في شحنة")}</button>`}${r._new||!can('cm')?'':`<button class="b2" type="button" data-co="wh|${esc(r.id)}|${esc(r.code||r.id)}">${UIC('msg')}${_t("تعليقات")}</button>`}${r._new||ro?'':`<button class="b3" type="button" data-wf="del">${_t("حذف")}</button>`}</div><p class="hint" id="whShHint"${whDirty(r)?'':' hidden'}>${_t("احفظ الحمولة أولاً لتفعيل المشاركة عبر واتساب")}.</p>`}
function whCustChip(c,r){
  if(c&&String(c.code||'').trim())return `<span class="whCk ok" dir="ltr">${esc(c.code)}</span><small>${esc(c.name)}</small>`;
  if(c)return `<span class="whCk no">${esc(_t("بلا كود"))}</span>${whEd()&&whState(r)!=='ld'?`<button type="button" class="b2 whNcB" data-wf="nc">+ ${esc(_t("تعيين كود للعميل"))}</button>`:''}`;
  return String(r.cu||'').trim()?`<span class="whCk no">${esc(_t("غير مسجّل"))}</span>${whEd()&&whState(r)!=='ld'?`<button type="button" class="b2 whNcB" data-wf="nc">+ ${esc(_t("إضافة إلى العملاء"))}</button>`:''}`:'<span class="whCk">—</span>'}
/* كود الحمولة = كود العميل-رقم تسلسلي لكل عميل (NR-01-001، NR-01-002…) */
function whCodeNum(cc,exId){const p=String(cc||'').trim();if(!p)return 0;const re=new RegExp('^'+p.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')+'-(\\d+)$','i');let m=0;Object.values(WHS()).forEach(x=>{if(!x||x.id===exId)return;const k=re.exec(String(x.code||'').trim());if(k)m=Math.max(m,+k[1])});return m+1}
const whCodeFmt=(cc,n)=>String(cc).trim()+'-'+String(n).padStart(3,'0');
async function whAutoCode(){const r=WH.ed;if(!r||!r._new||(r.code&&!r._auto))return;const c=findCust(r.cu)||byCode(r.cu);if(!c||!String(c.code||'').trim())return;
  let n=whCodeNum(c.code,r.id);
  if(SRV.on){try{const j=await api('whnext',{cc:c.code});if(j&&+j.n>n)n=+j.n}catch(e){}}
  if(WH.ed!==r||!r._new||(r.code&&!r._auto))return;r.code=whCodeFmt(c.code,n);r._auto=true;const i=document.querySelector('#wh [data-k=code]');if(i)i.value=r.code;whDraftSave()}
/* لا نستبدل الشريحة إن لم يتغيّر محتواها: استبدال الزر أثناء الضغط عليه (عند فقدان التركيز) يُضيّع النقرة */
function whChipSet(c,r){const el=$('whCc');if(!el)return;const h=whCustChip(c,r);if(el._h!==h){el.innerHTML=h;el._h=h}}
function whSnFill(c,changed){/* بيانات المرسل من بطاقة العميل: تُعبَّأ إن كانت فارغة، أو تُستبدل عند تغيير العميل */
  [['snP','phone'],['snA','addr']].forEach(([k,f])=>{const v=String(c[f]||'').trim();if(!v)return;if(changed||!String(WH.ed[k]||'').trim()){WH.ed[k]=v;const i=document.querySelector('#wh [data-k='+k+']');if(i)i.value=v}})}
function whNcHtml(){const x=WH.nc;if(!x)return'';const f=(k,l,a)=>`<label class="xsF"><span>${esc(l)}</span><input data-nc="${k}" value="${esc(x[k]||'')}"${a||''} autocomplete="off"></label>`;
  return `<div class="whNc"><b>${esc(x.id?_t("تعيين كود للعميل"):_t("إضافة عميل جديد إلى قائمة العملاء"))}</b><div class="xsGrid">${f('n',_t("اسم العميل"),x.id?' disabled':'')}${f('ph',_t("الهاتف"),' dir="ltr" inputmode="tel"'+(x.id?' disabled':''))}${f('code',_t("كود العميل (إلزامي)"),' dir="ltr"')}${f('ad',_t("العنوان"),x.id?' disabled':'')}</div><div class="xsErr" id="whNcE" hidden></div><div class="whNcA"><button type="button" class="b1" data-wf="ncs">${esc(_t("حفظ العميل واختياره"))}</button><button type="button" class="b2" data-wf="ncx">${esc(_t("إلغاء"))}</button></div></div>`}
function whNcOpen(){const r=WH.ed;if(!r)return;const c=findCust(r.cu)||byCode(r.cu);WH.nc={id:c?c.id:'',n:c?c.name:String(r.cu||'').trim(),ph:c?c.phone||'':r.snP||'',code:c&&c.code||custCodeNext(),ad:c?c.addr||'':r.snA||''};const b=$('whNc');if(b){b.innerHTML=whNcHtml();const i=b.querySelector(WH.nc.id?'[data-nc=code]':'[data-nc=ph]');i&&i.focus()}}
function whNcSave(){const x=WH.nc,r=WH.ed;if(!x||!r)return;const er=m=>{const e=$('whNcE');if(e){e.textContent=m;e.hidden=false}},n=String(x.n||'').trim(),code=String(x.code||'').trim();
  if(!n){er(_t("اسم العميل مطلوب"));return}
  if(!code){er(_t("كود العميل مطلوب"));return}
  let c=x.id?CU.get()[x.id]:findCust(n);
  const bc=byCode(code);if(bc&&(!c||bc.id!==c.id)){er(_t("كود العميل مستخدم لعميل آخر")+": «"+bc.name+"»");return}
  const D=CU.get();
  if(c){D[c.id].code=code;if(!CU.set(D))return;refCust();c=CU.get()[c.id];logAct('تعيين كود عميل (من المستودع)',c.name+' = '+code)}
  else{const id=newCid();D[id]={id:id,name:n,aliases:[],phone:String(x.ph||'').trim(),code:code,addr:String(x.ad||'').trim(),email:'',tax:'',notes:'',ts:Date.now()};
    if(!CU.set(D))return;refCust();c=D[id];logAct('إضافة عميل (من المستودع)',n)}
  r.cu=c.name;r.cc=c.code||'';r.ci=c.id;if(!String(r.snP||'').trim())r.snP=c.phone||'';if(!String(r.snA||'').trim())r.snA=c.addr||'';
  WH.nc=null;whDraftSave();whDraw();whAutoCode();toast(x.id?_t("تم تعيين كود العميل"):_t("تمت إضافة العميل واختياره"))}
const whTotHtml=T=>`<span>${_t("إجمالي القطع")}: <b>${wf(T.pk,0)}</b></span><span>${_t("الحجم")}: <b dir="ltr">${wf(T.cbm)} m³</b></span><span>${_t("الوزن")}: <b dir="ltr">${wf(T.kg,1)} kg</b></span>`;
function whLine(l,i,ro){const d=ro?' disabled':'',inp=(k,lab,ex)=>`<label class="xsF"><span>${lab}</span><input data-li="${i}" data-lk="${k}" value="${esc(l[k])}"${ex||''}${d}></label>`,dec=' inputmode="decimal" dir="ltr"';
  return `<div class="whL" data-i="${i}"><div class="whLh"><b>${i+1}</b>${ro||WH.ed.lines.length<2?'':`<button type="button" class="b3 sm" data-wf="dell" data-i="${i}" aria-label="${esc(_t("حذف السطر"))}">✕</button>`}</div><div class="whLg">${inp('n',_t("العدد"),' inputmode="numeric" dir="ltr"')}<label class="xsF"><span>${_t("نوع الوحدة")}</span><input data-li="${i}" data-lk="u" list="whUnits" value="${esc(l.u)}"${d}></label>${inp('l',_t("الطول"),dec)}${inp('w',_t("العرض"),dec)}${inp('h',_t("الارتفاع"),dec)}${inp('kg',_t("الوزن كغ"),dec)}<div class="xsF"><span>${_t("الحجم م³")}</span><div class="whV" id="whV${i}" dir="ltr">${wf(whVol(l))}</div></div></div></div>`}
/* ---------- الحفظ ---------- */
/* يعيد رسالة الخطأ الأولى (أو '') دون أي أثر جانبي؛ يُستعمل للحفظ ولقرار الحفظ التلقائي قبل رفع الصور */
function whCheck(r){const c=findCust(r.cu)||byCode(r.cu),code=String(r.code||'').trim();
  if(!code)return['code',_t("اكتب كود الحمولة")];
  if(Object.values(WHS()).some(x=>x&&x.id!==r.id&&String(x.code||'').trim().toLowerCase()===code.toLowerCase()))return['code',_t("كود الحمولة مستخدم لحمولة أخرى")];
  if(!c)return['cu',_t("اختر العميل المرسل من العملاء المسجلين")];
  if(!String(c.code||'').trim())return['cu',_t("العميل بلا كود: عيّن له كوداً أولاً")];
  if(!String(r.rcN||'').trim())return['rcN',_t("اكتب اسم المستلم")];
  if(!(whCalc(r).pk>0))return[null,_t("أدخل عدد القطع (أكبر من صفر)")];
  if(num(r.pr)<0||num(r.pd)<0)return['pr',_t("المبالغ لا تكون سالبة")];
  if(num(r.pd)>0&&!(num(r.pr)>0))return['pr',_t("اكتب سعر البيع قبل المبلغ المستلم")];
  if(num(r.pr)>0&&num(r.pd)>num(r.pr)+.005)return['pd',_t("المبلغ المستلم أكبر من سعر البيع")];return null}
async function whSave(silent){const r=WH.ed;if(!r||!need('wh'))return false;
  const bad=whCheck(r);if(bad){toast(bad[1],'err');if(bad[0]==='cu'&&String(r.cu||'').trim()&&!WH.nc){whNcOpen();const nb=$('whNc');nb&&nb.scrollIntoView({block:'center'});return false}const e=bad[0]&&document.querySelector('#wh [data-k='+bad[0]+']');e&&e.focus();return false}
  const c=findCust(r.cu)||byCode(r.cu),T=whCalc(r);r.cu=c.name;r.cc=c.code||'';r.ci=c.id;r.code=String(r.code).trim();
  r.lines=r.lines.filter(l=>num(l.n)||num(l.kg)||num(l.l)||String(l.u||'').trim());Object.assign(r,T);r.by=ME?ME.name:'';r.ts=Date.now();
  const d=JSON.parse(JSON.stringify(r));delete d._new;const M=WHS();M[d.id]=d;if(!LS.set(WH_K,M)){toast(_t("لم تُحفظ الحمولة: مساحة التخزين ممتلئة"),'err');return false}
  r._new=false;whDraftClear();if(rcvSave(c,{n:r.rcN,p:r.rcP,c:r.rcC,a:r.rcA})){const dl=$('whRcv');if(dl)dl.innerHTML=rcvOpts(custOf(c.name))}logAct('حفظ حمولة مستودع',r.code);if(!silent)toast(_t("تم حفظ الحمولة")+' '+r.code);
  if(WH.pend.length)await whFlush();return true}
/* مسودة النموذج في sessionStorage: بعض متصفحات الجوال تعيد تحميل الصفحة عند فتح الكاميرا فتضيع البيانات المكتوبة */
const whDraftKey='pst_whdraft';
function whDraftSave(){try{if(WH.ed&&whEd())sessionStorage.setItem(whDraftKey,JSON.stringify(WH.ed));localStorage.setItem(whDraftKey,JSON.stringify({t:Date.now(),d:WH.ed}))}catch(e){}}
function whDraftClear(){try{sessionStorage.removeItem(whDraftKey);localStorage.removeItem(whDraftKey)}catch(e){}}
function whDraftLoad(){try{let d=JSON.parse(sessionStorage.getItem(whDraftKey)||'null');if(!d){const l=JSON.parse(localStorage.getItem(whDraftKey)||'null');if(l&&Date.now()-l.t<36e5)d=l.d}return d&&d.id?d:null}catch(e){return null}}
function whEdit(id){const r=WHS()[id];if(!r)return;WH.pend=[];WH.ed=JSON.parse(JSON.stringify(r));if(!WH.ed.lines||!WH.ed.lines.length)WH.ed.lines=[whBlankLine()];whDraw();whPhFetch(whPk(WH.ed).ship,true).then(()=>{if(WH.ed&&WH.ed.id===id)whPhDraw()});window.scrollTo(0,0)}
/* ---------- الصور ---------- */
function whPhDraw(){const r=WH.ed,g=$('whPh');if(!r||!g)return;setTimeout(whShareSync,0);const l=whPhList(r),pd=WH.pend.filter(x=>x.rid===r.id),h=$('whPh0');
  if(h)h.textContent=!SRV.on?_t("صور البضاعة تحتاج الاتصال بالخادم"):(pd.length?_t("صور بانتظار الحفظ — تُرفع عند حفظ الحمولة"):'');
  g.innerHTML=(l.length||pd.length)?pd.map(x=>`<button type="button" class="ph pd" data-pid="${esc(x.id)}"><img alt="" src="${x.t}"><small>${esc(_t("بانتظار الحفظ"))}</small></button>`).join('')+l.map(x=>`<button type="button" class="ph ld" data-pid="${esc(x.id)}"><img alt=""><small>${esc(shDate(x.ts))}${x.by?' · '+esc(x.by):''}</small></button>`).join(''):'<div class="empty">'+esc(_t("لا توجد صور لهذه الحمولة بعد"))+'</div>';
  g.querySelectorAll('.ph.ld').forEach(async b=>{const id=b.dataset.pid;try{if(!WH.th[id]){const j=await api('phget',{id:id,th:1});WH.th[id]=j.d}b.querySelector('img').src=WH.th[id];b.classList.remove('ld')}catch(e){}})}
/* الصور تُضغط فوراً وتُحفظ في الذاكرة؛ تُرفع حالاً إن كانت الحمولة صالحة للحفظ، وإلا تنتظر حتى تكتمل البيانات (لا نُفشل التقاط الصورة) */
async function whPush(){for(let i=0;i<24;i++){clearTimeout(kvAdd.t);await kvFlush();if(!Object.keys(LS.get('pst_kq',{})).some(k=>k.indexOf(WH_K+'|')===0))return true;await new Promise(r=>setTimeout(r,250))}return false}
async function whFlush(){const r=WH.ed;if(!r||!SRV.on)return false;const L=WH.pend.filter(x=>x.rid===r.id);if(!L.length)return true;if(!WHS()[r.id])return false;
  if(!(await whPush())){toast(_t("تعذّرت مزامنة الحمولة مع الخادم — حاول مجدداً"),'err');return false}
  const k=whPk(r);let n=0;
  for(const x of L){try{const j=await api('phadd',{ship:k.ship,cid:k.cid,name:x.name,d:x.d,t:x.t});if(j.err)throw new Error(j.err);WH.th[j.item.id]=x.t;(WH.pc[k.ship]=WH.pc[k.ship]||[]).push(j.item);WH.pend=WH.pend.filter(y=>y!==x);n++}catch(e){toast(e.message,'err')}}
  whPhDraw();if(n){logAct('إضافة صور حمولة مستودع',r.code);toast(_t("تمت إضافة الصور")+' ('+n+')')}return !WH.pend.some(x=>x.rid===r.id)}
async function whUpload(files){const r=WH.ed;if(!r)return;if(!SRV.on){toast(_t("صور البضاعة تحتاج الاتصال بالخادم"),'err');return}
  let bad=0;
  for(const f of files){if(f.type&&!/^image\//.test(f.type)){bad++;continue}
    try{let full=await phShrink(f,1280,.8);if(full.length>700000)full=await phShrink(f,1280,.6);if(full.length>700000)full=await phShrink(f,1000,.5);const th=await phShrink(f,240,.7);WH.pend.push({id:'p'+Date.now().toString(36)+Math.random().toString(36).slice(2,6),rid:r.id,name:f.name||'',d:full,t:th})}
    catch(e){bad++}}
  if(bad)toast(_t("تعذّرت قراءة بعض الصور"),'err');
  whPhDraw();if(WH.ed!==r||!files.length)return;
  if(!WHS()[r.id]&&!whCheck(r))await whSave(true);
  if(WHS()[r.id])await whFlush();else if(WH.pend.some(x=>x.rid===r.id))toast(_t("حُفظت الصورة مؤقتاً وستُرفع عند حفظ الحمولة"))}
async function whPhFull(id){const j=await api('phget',{id:id});return j.d}
function whPhOpen(id){const r=WH.ed,pd=WH.pend.find(p=>p.id===id),x=pd?{}:(whPhList(r).find(p=>p.id===id)||{});WH.pv=id;$('wpImg').src=pd?pd.d:(WH.th[id]||'');$('wpCap').textContent=pd?_t("بانتظار الحفظ"):shDate(x.ts)+(x.by?' · '+x.by:'');
  $('wpDel').style.display=can('wh')?'':'none';$('wpDel').textContent=_t("حذف");$('wpDl').style.display=pd?'none':'';$('wpDl').textContent=_t("تنزيل");$('mWpV').querySelector('[data-close]').textContent=_t("إغلاق");$('mWpV').classList.add('on');
  if(!pd)whPhFull(id).then(d=>{if(WH.pv===id)$('wpImg').src=d}).catch(()=>{})}
/* ---------- مشاركة واتساب ---------- */
const whStLabel=h=>{const k=shStage(h),x=SHST.find(y=>y[0]===k);return x?x[1]:''};
const whDlLine=c=>{const d=pkDone(c),p=num(c.pk),k=dlKey(c);return k==='full'?_t("سُلّمت بالكامل"):k==='part'?_t("سُلّمت جزئياً")+' ('+wf(d,0)+' / '+wf(p,0)+' '+_t("طرد")+')':''};
function whStLine(r){const h=whState(r)==='ld'?SHS.get()[r.ship]:null;if(!h)return _t("في المستودع");const c=(h.cons||[]).find(x=>x.wid===r.id);return whStLabel(h)+' — '+_t("الشحنة")+' '+h.code+(c&&whDlLine(c)?' — '+whDlLine(c):'')}
function whMsg(r,st){const T=whCalc(r),c=findCust(r.cu)||byCode(r.cu),u=r.lines.filter(l=>num(l.n)).map(l=>wf(num(l.n),0)+' '+(l.u||_t("قطعة"))).join('، '),ln=[];
  const add=(k,v)=>{if(String(v||'').trim())ln.push(k+': '+String(v).trim())};
  ln.push(_t("حمولة")+' '+(r.code||''));add(_t("الحالة"),st||whStLine(r));add(_t("المرسل"),r.cu+((c&&c.code)||r.cc?' — '+_t("كود العميل")+': '+((c&&c.code)||r.cc):''));
  add(_t("المستلم"),r.rcN);add(_t("هاتف المستلم"),r.rcP);add(_t("المدينة / الدولة"),r.rcC);add(_t("عنوان المستلم"),r.rcA);add(_t("البضاعة"),r.goods);
  add(_t("عدد القطع"),wf(T.pk,0)+(u?' ('+u+')':''));add(_t("الوزن الإجمالي"),wf(T.kg,1)+' '+_t("كغ"));add(_t("الحجم"),wf(T.cbm)+' '+_t("م")+'³');add(_t("ملاحظات"),r.nt);add(_t("المستحقات"),whPayTxt(whPay(r)));return ln.join('\n')}
const whDataFile=(d,name)=>{const b=atob(d.split(',')[1]),u=new Uint8Array(b.length);for(let i=0;i<b.length;i++)u[i]=b.charCodeAt(i);return new File([u],name,{type:'image/jpeg'})};
async function whShare(r){return whShareX(whMsg(r),r.code||'WH',whPk(r))}
/* مشاركة حمولة من داخل الشحنة: تستعمل سجل المستودع إن وُجد (أبعاد ووحدات) وإلا بيانات الحمولة نفسها */
function whMsgCons(h,c){const r=c.wid&&WHS()[c.wid],st=whStLabel(h)+' — '+_t("الشحنة")+' '+h.code+(whDlLine(c)?' — '+whDlLine(c):'');
  if(r)return whMsg(r,st);
  const cu=findCust(c.cust)||byCode(c.cust),ln=[],add=(k,v)=>{if(String(v||'').trim())ln.push(k+': '+String(v).trim())};
  ln.push(_t("حمولة")+' '+(c.wcode||c.cust||''));add(_t("الحالة"),st);add(_t("المرسل"),(c.snN||c.cust)+((cu&&cu.code)||c.wcc?' — '+_t("كود العميل")+': '+((cu&&cu.code)||c.wcc):''));
  add(_t("المستلم"),c.rcN);add(_t("هاتف المستلم"),c.rcP);add(_t("المدينة / الدولة"),c.rcC);add(_t("عنوان المستلم"),c.rcA);add(_t("البضاعة"),c.goods);
  add(_t("عدد القطع"),c.pk?wf(num(c.pk),0):'');add(_t("الوزن الإجمالي"),c.kg?wf(num(c.kg),1)+' '+_t("كغ"):'');add(_t("الحجم"),c.cbm?wf(num(c.cbm))+' '+_t("م")+'³':'');add(_t("ملاحظات"),c.nt);return ln.join('\n')}
async function whShareCons(h,i){const c=h.cons[i];if(!c)return;if(!String(c.cust||'').trim()){toast(_t("اكتب بيانات الحمولة أولاً"),'err');return}
  return whShareX(whMsgCons(h,c),c.wcode||h.code,{ship:h.code,cid:c.id})}
async function whShareX(text,code,k){let files=[];
  if(SRV.on){try{const j=await api('phlist',{ship:k.ship}),l=(j.items||[]).filter(x=>x.cid===k.cid).slice(0,10);for(let i=0;i<l.length;i++)files.push(whDataFile(await whPhFull(l[i].id),code+'-'+(i+1)+'.jpg'))}catch(e){files=[]}}
  try{if(files.length&&navigator.canShare&&navigator.canShare({files:files})){await navigator.share({text:text,files:files,title:code});return}
    if(!files.length&&navigator.share&&matchMedia('(pointer:coarse)').matches){await navigator.share({text:text,title:code});return}}catch(e){if(e&&e.name==='AbortError')return}
  window.open('https://wa.me/?text='+encodeURIComponent(text),'_blank','noopener');
  if(files.length)toast(_t("هذا المتصفح لا يرفق الصور مع واتساب — أُرسل النص فقط. استعمل «مشاركة» من الجوال أو نزّل الصور"))}
/* ---------- التحميل في الشحنة ---------- */
const whToCons=r=>({id:newCid(),cust:r.cu,custOk:true,goods:r.goods||'',pk:String(num(r.pk)||''),cbm:r.cbm?String(r.cbm):'',kg:r.kg?String(r.kg):'',sm:'',inv:'',dl:[],snN:r.cu,snP:r.snP||'',snA:r.snA||'',rcN:r.rcN||'',rcP:r.rcP||'',rcC:r.rcC||'',rcA:r.rcA||'',wid:r.id,wcode:r.code,wcc:r.cc||''});
function whAddToOpen(ids){const M=WHS(),L=ids.map(i=>M[i]).filter(r=>r&&whState(r)==='in');if(!L.length)return false;
  L.forEach(r=>{if(!SH.cons.some(c=>c.wid===r.id))SH.cons.push(whToCons(r))});shConsDraw();shUpd();return true}
async function whLoadInto(code,ids){if(!need('ship'))return;shEdit(code);if(!SH||SH.code!==code)return;
  if(!whAddToOpen(ids))return;const ok=await shSave(true);if(ok){toast(_t("حُمّلت في الشحنة")+' '+code);cmOpen(SH.cons[SH.cons.length-1].id)}}
async function whMove(from,to){if(!SRV.on)return true;try{const j=await api('phmove',{fs:from.ship,fc:from.cid,ts:to.ship,tc:to.cid});return !j.err}catch(e){return false}}
let whRec=false;
async function whReconcile(){if(whRec||!can('wh')&&!can('ship'))return;whRec=true;
  try{const M=WHS(),H=SHS.get();let ch=false;
    for(const code of Object.keys(H)){for(const c of (H[code].cons||[])){const r=c.wid&&M[c.wid];if(!r)continue;if(r.ship===code&&r.cons===c.id)continue;
      const from=r.ship?{ship:r.ship,cid:r.cons}:{ship:'WH',cid:r.id};if(await whMove(from,{ship:code,cid:c.id})){r.ship=code;r.cons=c.id;ch=true}}}
    for(const id of Object.keys(M)){const r=M[id];if(!r||!r.ship||!H[r.ship])continue;if((H[r.ship].cons||[]).some(c=>c.wid===r.id))continue;
      if(await whMove({ship:r.ship,cid:r.cons},{ship:'WH',cid:r.id})){r.ship='';r.cons='';ch=true}}
    if(ch)LS.set(WH_K,M)}catch(e){}finally{whRec=false}}
function whPickOpen(){if(!need('ship'))return;const L=Object.values(WHS()).filter(r=>r&&r.id&&whState(r)==='in').sort((a,b)=>(a.code||'').localeCompare(b.code||'')),B=$('wpkBody');
  $('wpkT').textContent=_t("حمولات المستودع");$('wpk_ok').textContent=_t("إضافة المحدد");$('mWpick').querySelector('[data-close]').textContent=_t("إغلاق");
  B.innerHTML=L.length?L.map(r=>`<label class="whP"><input type="checkbox" value="${esc(r.id)}"><span><b dir="ltr">${esc(r.code)}</b> · ${esc(r.cu)}<small>${esc(r.rcN||'')}${r.rcC?' · '+esc(r.rcC):''} — ${wf(r.pk,0)} ${_t("قطعة")} · ${wf(r.cbm)} m³ · ${wf(r.kg,1)} kg</small></span></label>`).join(''):`<p class="hint">${_t("لا توجد حمولات في المستودع")}.</p>`;
  $('mWpick').classList.add('on')}
function whShipPick(id){const L=Object.values(SHS.get()).filter(h=>h&&h.code&&!shLocked(h)&&shStat(h)==='ld').sort((a,b)=>String(b.code).localeCompare(String(a.code))),B=$('wshBody');
  $('wshT').textContent=_t("اختر الشحنة");$('mWship').querySelector('[data-close]').textContent=_t("إغلاق");
  B.innerHTML=L.length?L.map(h=>`<button type="button" class="whS" data-code="${esc(h.code)}" data-id="${esc(id)}"><b dir="ltr">${esc(h.code)}</b><small>${(h.cons||[]).length} ${_t("حمولات")}</small></button>`).join(''):`<p class="hint">${_t("لا توجد شحنة مفتوحة للتحميل. أنشئ شحنة جديدة أولاً")}.</p>`;
  $('mWship').classList.add('on')}
/* ---------- الأحداث ---------- */
const whCl=id=>$(id).classList.remove('on');
$('wh').addEventListener('click',async e=>{const b=e.target.closest('[data-wf],[data-wa],[data-pid],.whC');if(!b)return;const d=b.dataset;
  if(d.pid){whPhOpen(d.pid);return}
  if(d.wa){e.stopPropagation();const r=WHS()[b.closest('.whC').dataset.id];if(!r)return;if(d.wa==='open')whEdit(r.id);else if(d.wa==='share')whShare(r);else if(d.wa==='load')whShipPick(r.id);return}
  if(!d.wf){if(b.classList.contains('whC'))whEdit(b.dataset.id);return}
  const a=d.wf;setTimeout(whShareSync,0);
  if(a==='nc'){whNcOpen();return}
  else if(a==='ncx'){WH.nc=null;const x=$('whNc');if(x)x.innerHTML='';return}
  else if(a==='ncs'){whNcSave();return}
  if(a==='in'||a==='ld'||a==='all'){WH.f=a;whDraw()}
  else if(a==='new'){if(!need('wh'))return;WH.ed=whBlank();WH.pend=[];whDraftSave();whDraw();window.scrollTo(0,0)}
  else if(a==='back'){WH.ed=null;WH.pend=[];whDraftClear();whDraw()}
  else if(a==='save'){if(await whSave()){WH.ed=null;whDraftClear();whDraw()}}
  else if(a==='addl'){WH.ed.lines.push(whBlankLine());$('whLines').innerHTML=WH.ed.lines.map((l,i)=>whLine(l,i,false)).join('');const x=$('whLines').querySelector('.whL:last-child input');x&&x.focus()}
  else if(a==='dell'){WH.ed.lines.splice(+d.i,1);$('whLines').innerHTML=WH.ed.lines.map((l,i)=>whLine(l,i,false)).join('');$('whTot').innerHTML=whTotHtml(whCalc(WH.ed))}
  else if(a==='payall'){const y=whPay(WH.ed);if(!(y.P>0)){toast(_t("اكتب سعر البيع أولاً"),'err');const e=document.querySelector('#wh [data-k=pr]');e&&e.focus();return}WH.ed.pd=String(y.P);const e=document.querySelector('#wh [data-k=pd]');if(e)e.value=WH.ed.pd;$('whPay').innerHTML=whPayHtml(WH.ed);whDraftSave()}
  else if(a==='cam')whCamOpen();else if(a==='gal')$('whFile').click();
  else if(a==='share'){if(whDirty(WH.ed)){toast(_t("احفظ الحمولة أولاً لتفعيل المشاركة عبر واتساب"),'err');return}whShare(WH.ed)}
  else if(a==='load'){if(!(await whSave(true)))return;whShipPick(WH.ed.id)}
  else if(a==='del'){if(!b.dataset.arm){b.dataset.arm='1';b.textContent=_t("تأكيد الحذف؟");{const n=dcCan()?dcOf('WH',WH.ed.id).length:0;if(n)toast(_t("تُحذف مع الحمولة مستنداتها")+' ('+n+')','err')}setTimeout(()=>{b.dataset.arm='';b.textContent=_t("حذف")},3000);return}
    const r=WH.ed;if(!need('wh'))return;if(whState(r)==='ld'){toast(_t("الحمولة محمّلة في شحنة"),'err');return}
    if(SRV.on)for(const p of whPhList(r)){try{await api('phdel',{id:p.id})}catch(er){}}
    delete WH.pc.WH;WH.pend=[];whDraftClear();const M=WHS();delete M[r.id];LS.set(WH_K,M);logAct('حذف حمولة مستودع',r.code);WH.ed=null;await whPhFetch('WH',true);whDraw();toast(_t("حُذفت الحمولة"))}});
$('wh').addEventListener('keydown',e=>{if((e.key==='Enter'||e.key===' ')&&e.target.classList&&e.target.classList.contains('whC')){e.preventDefault();whEdit(e.target.dataset.id)}});
$('wh').addEventListener('input',e=>{const t=e.target;setTimeout(whShareSync,0);clearTimeout(whDraftSave.t);whDraftSave.t=setTimeout(whDraftSave,300);
  if(t.id==='whQ'){WH.q=t.value;const p=t.selectionStart;whDraw();const x=$('whQ');x.focus();x.setSelectionRange(p,p);return}
  if(!WH.ed)return;
  if(t.dataset.nc&&WH.nc){WH.nc[t.dataset.nc]=t.value;const e=$('whNcE');if(e)e.hidden=true;return}
  if(t.dataset.k){WH.ed[t.dataset.k]=t.value;if(t.dataset.k==='code')WH.ed._auto=false;if(t.dataset.k==='pr'||t.dataset.k==='pd'||t.dataset.k==='pcu'){const y=$('whPay');if(y)y.innerHTML=whPayHtml(WH.ed)}if(t.dataset.k==='cu')whChipSet(findCust(t.value)||byCode(t.value),WH.ed)}
  else if(t.dataset.lk){const i=+t.dataset.li;WH.ed.lines[i][t.dataset.lk]=t.value;const v=$('whV'+i);if(v)v.textContent=wf(whVol(WH.ed.lines[i]));$('whTot').innerHTML=whTotHtml(whCalc(WH.ed))}});
$('wh').addEventListener('change',e=>{whShareSync();const t=e.target;if(WH.ed&&t.dataset.k==='cu'){const c=findCust(t.value)||byCode(t.value);if(c){const chg=WH.ed.ci!==c.id;WH.ed.cu=c.name;WH.ed.cc=c.code||'';WH.ed.ci=c.id;t.value=c.name;whSnFill(c,chg);const dl=$('whRcv');if(dl)dl.innerHTML=rcvOpts(c)}whChipSet(c,WH.ed);if(c)whAutoCode()}
  if(WH.ed&&t.dataset.k==='rcN'){const c=custOf(WH.ed.cu),x=c&&rcvFind(c,t.value);if(x){WH.ed.rcN=x.n;t.value=x.n;[['rcP','p'],['rcC','c'],['rcA','a']].forEach(([k,f])=>{if(x[f]&&(!String(WH.ed[k]||'').trim()||WH.rcAuto===x.n)){WH.ed[k]=x[f];const i=document.querySelector('#wh [data-k='+k+']');if(i)i.value=x[f]}});WH.rcAuto=x.n;whShareSync()}}});
['whFile','whCam'].forEach(id=>$(id).addEventListener('change',e=>{const fs=[...e.target.files];e.target.value='';if(fs.length)whUpload(fs)}));
$('wpDel').addEventListener('click',async()=>{const b=$('wpDel');if(!b.dataset.arm){b.dataset.arm='1';b.textContent=_t("تأكيد الحذف؟");setTimeout(()=>{b.dataset.arm='';b.textContent=_t("حذف")},3000);return}
  b.dataset.arm='';const id=WH.pv,k=whPk(WH.ed);if(WH.pend.some(p=>p.id===id)){WH.pend=WH.pend.filter(p=>p.id!==id);whCl('mWpV');whPhDraw();return}try{await api('phdel',{id:id});WH.pc[k.ship]=(WH.pc[k.ship]||[]).filter(x=>x.id!==id);delete WH.th[id];whCl('mWpV');whPhDraw();toast(_t("حُذفت الصورة"))}catch(e){toast(e.message,'err')}});
$('wpDl').addEventListener('click',async()=>{try{const d=await whPhFull(WH.pv),a=document.createElement('a');a.href=d;a.download=(WH.ed.code||'WH')+'-'+WH.pv+'.jpg';document.body.appendChild(a);a.click();a.remove()}catch(e){toast(e.message,'err')}});
$('wpk_ok').addEventListener('click',async()=>{const ids=[...$('wpkBody').querySelectorAll('input:checked')].map(x=>x.value);if(!ids.length){toast(_t("حدّد حمولة واحدة على الأقل"),'err');return}
  if(shLocked(SH)){toast(shLockWhy(SH),'err');return}if(!whAddToOpen(ids))return;whCl('mWpick');const ok=await shSave(true);if(ok)toast(_t("أُضيفت الحمولات من المستودع")+' ('+ids.length+')')});
$('wshBody').addEventListener('click',async e=>{const b=e.target.closest('.whS');if(!b)return;whCl('mWship');await whLoadInto(b.dataset.code,[b.dataset.id])});
$('cm_wh').addEventListener('click',whPickOpen);
/* ---------- ربط بالنظام: الوضع w، الشريط، المسار، الحفظ ---------- */
{const _s=setMode;setMode=function(m){_s.apply(this,arguments);$('wwrap').style.display=m==='w'?'':'none';$('tabW').classList.toggle('on',m==='w');if(m==='w')document.body.classList.add('mode-h');whSyncNav()}}
{const _s=shSave;shSave=async function(){const ok=await _s.apply(this,arguments);if(ok){try{await whReconcile()}catch(e){}}return ok}}
{const _s=cmOpen;cmOpen=function(){const r=_s.apply(this,arguments);const b=$('cm_wh');if(b)b.style.display=(can('ship')&&can('wh')&&!shLocked(SH))?'':'none';return r}}
function whSyncNav(){const v=can('wh');['sd_w','tabW','mn_w'].forEach(id=>{const e=$(id);if(e)e.style.display=v?'':'none'});const on=S.mode==='w';$('sd_w').classList.toggle('on',on);if(typeof mnSync==='function')mnSync()}
{const _s=sideSync;sideSync=function(){_s.apply(this,arguments);whSyncNav()}}
$('sd_w').addEventListener('click',whOpen);$('tabW').addEventListener('click',whOpen);

/* كاميرا داخل الصفحة: تطبيق الكاميرا الخارجي يجعل كروم على بعض الأجهزة يُنهي الصفحة فتضيع الجلسة */
let WCS=null;
function whCamStop(){if(WCS){WCS.getTracks().forEach(t=>t.stop());WCS=null}const v=$('wcVid');if(v)v.srcObject=null;whCl('mWcam')}
function whCamFallback(){try{localStorage.setItem('pst_camret',JSON.stringify({id:ME&&ME.id,t:Date.now()}))}catch(e){}$('whCam').click()}
async function whCamOpen(){
  if(!(navigator.mediaDevices&&navigator.mediaDevices.getUserMedia&&window.isSecureContext))return whCamFallback();
  try{WCS=await navigator.mediaDevices.getUserMedia({video:{facingMode:{ideal:'environment'},width:{ideal:1920}},audio:false})}catch(e){return whCamFallback()}
  $('wcSnap').textContent=_t("التقاط");$('wcX').textContent=_t("إغلاق");$('wcErr').textContent='';
  const v=$('wcVid');v.srcObject=WCS;$('mWcam').classList.add('on');try{await v.play()}catch(e){}}
$('wcX').addEventListener('click',whCamStop);
$('wcSnap').addEventListener('click',()=>{const v=$('wcVid');if(!v.videoWidth){$('wcErr').textContent=_t("الكاميرا غير جاهزة بعد");return}
  const c=document.createElement('canvas');c.width=v.videoWidth;c.height=v.videoHeight;c.getContext('2d').drawImage(v,0,0);
  c.toBlob(b=>{if(!b)return;whCamStop();whUpload([new File([b],'cam-'+Date.now()+'.jpg',{type:'image/jpeg'})])},'image/jpeg',.9)});
