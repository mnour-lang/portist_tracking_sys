/* ===== إشعارات التسليم =====
   إشعار مستقل لكل حمولة يُرسل لموظف التسليم النهائي ليتواصل مع المستلم ويسلّمه.
   البيانات والحالة المالية تأتي جاهزة من الخادم (dlvlist) ولا يُحسب هنا شيء مالي: موظف التسليم لا يقرأ الفواتير.
   الحالة المالية النهائية تظهر دائماً، والمبالغ تظهر فقط إن أرسلها الخادم (اختار إظهارها من أصدر الإشعار). */
var DN={items:[],sh:[],ship:'',at2:0,tab:'open',who:'',q:''},DNP=null,DNA=null;   // var: قد تُستدعى dnCan وdnTodo قبل وصول التحميل إلى هنا
ICP.phone='<path d="M6 3h3l2 5-2.4 1.6a12 12 0 0 0 5.8 5.8L16 13l5 2v3a3 3 0 0 1-3 3A15 15 0 0 1 3 6a3 3 0 0 1 3-3z"/>';
function dnCan(){return SRV.on&&!!ME&&ME.role!=='cust'&&(can('deliver')||can('ship')||can('bal'))}
const dnL=(a,e,t)=>CURL==='en'?e:CURL==='tr'?t:a;
const DNK={new:['لم يُفتح بعد','w'],seen:['اطّلع عليه الموظف','i'],call:['تم التواصل مع المستلم','i'],part:['تسليم جزئي','w'],done:['سُلّمت','ok'],void:['أُلغي','x']};
const DNF={paid:['مدفوعة بالكامل','ok'],part:['باقي جزء لم يُدفع','w'],unpaid:['غير مدفوعة','due'],none:['لم تصدر فاتورة بعد','w']};
const DNI={ship:'فواتير الحمولة',goods:'ثمن البضاعة'};
const dnSt=n=>n.mine&&n.k==='new'?['جديد','w']:n.mine&&n.k==='seen'?['بانتظار التواصل مع المستلم','w']:DNK[n.k];   // للموظف: ما المطلوب منه، ولغيره: أين وصل الإشعار
const dnEnd=n=>n.k==='done'||n.k==='void';
const dnTime=ts=>ts?shDate(ts)+' '+chTime(ts):'';
const dnAmt=d=>!!d&&d.it.some(x=>x.t!=null);   // هل أرسل الخادم المبالغ؟
const dnLeft=d=>{const M={};d.it.forEach(x=>{if(x.rem>.004)M[x.cur]=r2((M[x.cur]||0)+x.rem)});return Object.entries(M).map(([cu,v])=>fm(v,cu)).join(' + ')};
const dnFin=d=>d&&DNF[d.k]?`<span class="dnF ${DNF[d.k][1]}">${_t(DNF[d.k][0])}${dnAmt(d)&&dnLeft(d)?` <b dir="ltr">${esc(dnLeft(d))}</b>`:''}</span>`:'';
const dnAddr=c=>[c.rcC,c.rcA].map(x=>String(x||'').trim()).filter(Boolean).join(' — ');
const dnPk=c=>wf(c.left,0)+(c.got>0?' / '+wf(c.pk,0):'');
const dnMiss=c=>[['rcN',"اسم المستلم"],['rcP',"هاتف المستلم"],['rcC',"مدينة التسليم"],['rcA',"العنوان التفصيلي"]].filter(([k])=>!String(c[k]||'').trim()).map(x=>_t(x[1]));
const dnWhy=n=>{const v=n.void||{};return v.k==='repl'?_t("حلّ محله الإشعار")+' '+esc(v.no||''):v.k==='gone'?_t("حُذفت الحمولة من الشحنة"):v.why?esc(v.why):''};
const dnFind=no=>DN.items.concat(DN.sh).find(x=>x.no===no);
/* الرقم المكتوب مع رمز الدولة تُفتح محادثته مباشرة، وغيره يختار المستخدم جهة الاتصال بنفسه */
const dnDig=p=>String(p||'').replace(/[٠-٩]/g,d=>d.charCodeAt(0)-1632).replace(/[۰-۹]/g,d=>d.charCodeAt(0)-1776).replace(/[^\d+]/g,'');
const dnIntl=p=>{const s=dnDig(p),d=s.replace(/^\+|^00/,'').replace(/\D/g,'');return /^(\+|00)/.test(s)&&d.length>=8?d:''};
const dnWa=(p,text)=>window.open('https://wa.me/'+dnIntl(p)+'?text='+encodeURIComponent(text),'_blank','noopener');

/* ---------- نص واتساب: للموظف (بلغة الواجهة)، وللمستلم (بلغة الوثائق) ---------- */
function dnMsg(n){const c=n.c,h=n.h,d=n.due,G=[],add=(k,v)=>{if(String(v||'').trim())G[G.length-1].push(k+': '+String(v).trim())},gap=()=>G.push([]);
  G.push([_t("إشعار تسليم")+' '+n.no]);add(_t("موجَّه إلى"),n.to.n);
  gap();add(_t("المستلم"),c.rcN);add(_t("الهاتف"),c.rcP);add(_t("العنوان"),dnAddr(c));
  gap();add(_t("العميل"),c.cust);add(_t("البضاعة"),c.goods);add(_t("الطرود للتسليم"),dnPk(c));add(_t("الحجم"),c.cbm?c.cbm+' '+_t("م")+'³':'');add(_t("الوزن"),c.kg?c.kg+' '+_t("كغ"):'');add(_t("كود الحمولة"),c.wcode);add(_t("ملاحظات الحمولة"),c.nt);
  gap();add(_t("الشحنة"),h.code+' ('+(SHN[h.st]||'')+')');add(_t("الحاوية"),h.cont);add(_t("البوليصة"),h.bl);
  if(d){gap();add(_t("الحالة المالية النهائية"),_t(DNF[d.k][0]));if(dnAmt(d))add(_t("المتبقي للتحصيل"),dnLeft(d));else if(d.it.length>1)d.it.forEach(x=>add(_t(DNI[x.k]),_t(DNF[x.st][0])))}
  if(n.note){gap();add(_t("ملاحظة"),n.note)}
  G.push([_t("تواصل مع المستلم لتحديد الموعد، ثم سجّل التسليم في النظام بعد إتمامه")+'.']);return G.filter(x=>x.length).map(x=>x.join('\n')).join('\n\n')}
function dnHello(n){const c=n.c,g=[c.goods,wf(c.left,0)+' '+_t("طرد")].filter(Boolean).join(_t("،")+' '),a=dnAddr(c),me=ME?ME.name:'';
  return dnL(`السلام عليكم ${c.rcN}،\nمعكم ${me} من Portist Lojistik. لديكم بضاعة جاهزة للتسليم: ${g}.${a?`\nالعنوان المسجّل لدينا: ${a}.`:''}\nنرجو تأكيد العنوان والوقت المناسب للتسليم.`,
    `Hello ${c.rcN},\nthis is ${me} from Portist Lojistik. Your goods are ready for delivery: ${g}.${a?`\nThe address we have: ${a}.`:''}\nPlease confirm the address and a suitable time for the delivery.`,
    `Merhaba ${c.rcN},\nben Portist Lojistik'ten ${me}. Teslime hazır yükünüz var: ${g}.${a?`\nKayıtlı adres: ${a}.`:''}\nLütfen adresi ve size uygun teslim saatini onaylayın.`)}
dnHello=withDoc(dnHello);

/* ---------- ورقة الإشعار (طباعة / PDF / مشاركة) ---------- */
function dnPaper(n){const c=n.c,h=n.h,d=n.due,ltr=v=>v?'<bdi dir="ltr">'+esc(v)+'</bdi>':'';
  let x=shHdr('DELIVERY NOTICE',_t("إشعار تسليم"))+`<div class="st-cu">${shKV(_t("رقم الإشعار"),ltr(n.no))}${shKV(_t("رقم الشحنة"),ltr(n.ship))}${shKV(_t("تاريخ الإصدار"),ltr(dnTime(n.ts)))}${shKV(_t("موجَّه إلى"),esc(n.to.n))}${shKV(_t("هاتف موظف التسليم"),ltr(n.to.p))}${shKV(_t("أصدره"),esc(n.byn))}</div>`;
  if(dnEnd(n)){const w=n.k==='void'?dnWhy(n):n.dl?[n.dl.no,n.dl.date].filter(Boolean).map(esc).join(' · '):'';x+=`<div class="fin-strip ${n.k==='done'?'ok':'due'}"><span>${_t("حالة الإشعار")}</span><b>${_t(DNK[n.k][0])}${w?' <bdi>('+w+')</bdi>':''}</b></div>`}
  if(!c)return x+shFt(_t("وثيقة داخلية لموظف التسليم")+'.');
  x+=`<div class="dn-to"><span>${_t("المستلم")}</span><b>${esc(c.rcN||'—')}</b><p>${c.rcP?ltr(c.rcP):`<i>${_t("الهاتف غير مسجَّل")}</i>`}</p><p>${dnAddr(c)?esc(dnAddr(c)):`<i>${_t("العنوان غير مسجَّل")}</i>`}</p></div>`;
  x+=`<div class="st-cards"><div class="st-c"><span>${_t("الطرود للتسليم")}</span><b><bdi dir="ltr">${dnPk(c)}</bdi></b></div><div class="st-c"><span>${_t("الحجم")}</span><b>${c.cbm?esc(c.cbm)+` <small>${_t("م")}³</small>`:'—'}</b></div><div class="st-c"><span>${_t("الوزن")}</span><b>${c.kg?esc(c.kg)+` <small>${_t("كغ")}</small>`:'—'}</b></div></div>`;
  x+=`<h3 class="st-h">${_t("البضاعة والشحنة")}</h3><div class="st-cu">${shKV(_t("العميل"),esc(c.cust))}${shKV(_t("البضاعة"),esc(c.goods))}${shKV(_t("كود الحمولة"),ltr(c.wcode))}${shKV(_t("حالة الشحنة"),esc(SHN[h.st]||''))}${shKV(h.ar?_t("تاريخ الوصول"):_t("الوصول المتوقع"),ltr(h.ar||h.eta))}${shKV(_t("طريقة الشحن"),SHM[h.mode]||'')}${shKV(_t("المسار"),routeH(h))}${shKV(_t("الحاوية"),ltr(h.cont))}${shKV(_t("البوليصة"),ltr(h.bl))}${c.nt?`<div class="dn-w3"><span>${_t("ملاحظات الحمولة")}</span><b>${esc(c.nt)}</b></div>`:''}</div>`;
  if(d){const am=dnAmt(d),L=d.it;x+=`<h3 class="st-h">${_t("الحالة المالية النهائية")}</h3><div class="fin-strip dn-fin ${DNF[d.k][1]}"><b>${_t(DNF[d.k][0])}</b><span>${d.k==='none'?_t("راجع الإدارة قبل التسليم"):am&&dnLeft(d)?`${_t("المتبقي للتحصيل")}: <b dir="ltr">${esc(dnLeft(d))}</b>`:''}</span></div>`;
    if(L.length&&(am||L.length>1))x+=`<table class="rc-tb dn-tb"><thead><tr><th>${_t("البند")}</th>${am?`<th>${_t("الإجمالي")}</th><th>${_t("المدفوع")}</th><th>${_t("المتبقي")}</th>`:''}<th>${_t("الحالة")}</th></tr></thead><tbody>${L.map(i=>`<tr><td>${_t(DNI[i.k])}</td>${am?`<td>${fm(i.t,esc(i.cur))}</td><td>${fm(i.pd,esc(i.cur))}</td><td><b>${fm(i.rem,esc(i.cur))}</b></td>`:''}<td>${_t(DNF[i.st][0])}</td></tr>`).join('')}</tbody></table>`}
  if(n.note)x+=`<div class="dn-note"><b>${_t("ملاحظة لموظف التسليم")}</b><p>${esc(n.note).replace(/\n/g,'<br>')}</p></div>`;
  return x+shFt((d?_t("الحالة المالية كما في النظام بتاريخ")+' '+ltr(dnTime(d.at))+'.<br>':'')+_t("تواصل مع المستلم لتحديد الموعد، ثم سجّل التسليم في النظام بعد إتمامه")+'.')}
dnPaper=withDoc(dnPaper);
{const _h=shSheet;shSheet=function(fn,title,back,no){S.dn=no||'';return _h.apply(this,arguments)}}   // رابط الورقة المعروضة إن كانت إشعار تسليم
async function dnView(no){let n=null;try{n=(await api('dlvlist',{no:no})).items[0]}catch(e){if(!e.net){toast(_t(e.message),'err');return}n=dnFind(no)}
  if(!n){toast(_t("الإشعار غير موجود أو ليس مرسلاً إليك"),'err');return}
  dnSeen([n]);const code=S.mode==='h'&&$('shEd').style.display!=='none'&&SH&&!SH._new?SH.code:'';
  shSheet(()=>dnPaper(n),_t("إشعار تسليم")+' '+n.no+(n.c?' - '+(n.c.rcN||n.c.cust):''),()=>code?shEdit(code):dnOpenPage(),n.no);dnSyncNav()}

/* ---------- الصفحة: إشعاراتي (لموظف التسليم)، وكل الإشعارات لمن يدير الشحنات ---------- */
async function dnPull(){const j=await api('dlvlist');DN.items=j.items||[]}
async function dnOpenPage(){if(!dnCan())return;setMode('n');await dnLoad()}
async function dnLoad(quiet){try{await dnPull()}catch(e){if(!quiet)toast(_t(e.message),'err')}DN.on=1;dnDraw();if(S.mode==='n'&&!document.hidden)dnSeen(DN.items)}
async function dnSeen(L){const nos=L.filter(x=>x.mine&&!x.seen&&!dnEnd(x)).map(x=>x.no);if(!nos.length)return;
  try{await api('dlvseen',{nos:nos});L.forEach(x=>{if(nos.includes(x.no)){x.seen=Date.now();if(x.k==='new')x.k='seen'}});CO.box.dlv=Math.max(0,(CO.box.dlv||0)-nos.length);dnBadge()}catch(e){}}
function dnCard(n){const c=n.c,k=dnSt(n),me=n.mine,mg=can('ship'),op=!dnEnd(n),no=esc(n.no);
  const st=_t(k[0])+(n.k==='call'&&n.call&&n.call.note?': '+esc(n.call.note):n.k==='part'?' <bdi dir="ltr">'+wf(c.got,0)+' / '+wf(c.pk,0)+'</bdi>':n.k==='done'&&n.dl&&n.dl.date?' <bdi dir="ltr">'+esc(n.dl.date)+'</bdi>':'');
  const head=`<div class="dnH"><button type="button" class="dnNo" data-dnv="${no}" dir="ltr">${no}</button><span class="dnS ${k[1]}">${st}</span><span class="dnW">${me?(n.by&&n.by===ME.id?'':_t("من")+': '+esc(n.byn||'—')+' · '):_t("إلى")+': '+esc(n.to.n)+' · '}${coAgo(n.ts)}</span></div>`;
  if(!c)return `<article class="dnX end">${head}<p class="hint">${dnWhy(n)}</p></article>`;
  const b=[];
  if(op&&me&&c.rcP)b.push(`<a class="b1" href="tel:${esc(dnDig(c.rcP))}">${UIC('phone')}${_t("اتصال بالمستلم")}</a>`,`<button type="button" class="b2" data-dnh="${no}">${_t("واتساب المستلم")}</button>`);
  if(op&&!me&&mg)b.push(`<button type="button" class="b1" data-dnw="${no}">${_t("واتساب للموظف")}</button>`);
  if(op&&(me||(mg&&!n.to.id))&&n.k!=='call')b.push(`<button type="button" class="b2" data-dnc="${no}">${_t("تم التواصل")}</button>`);
  if(op&&can('deliver')&&(me||mg))b.push(`<button type="button" class="b2" data-dnd="${no}">${_t("تسجيل التسليم")}</button>`);
  b.push(`<button type="button" class="b2" data-dnv="${no}">${_t("عرض وطباعة")}</button>`);
  if(op&&mg)b.push(`<button type="button" class="b2" data-dnr="${no}">${_t("تعديل أو تغيير الموظف")}</button>`,`<button type="button" class="b3" data-dnx="${no}">${_t("إلغاء")}</button>`);
  return `<article class="dnX${op?'':' end'}">${head}<div class="dnB"><div class="dnR"><small>${_t("المستلم")}</small><b>${c.rcN?esc(c.rcN):`<i>${_t("الاسم غير مسجَّل")}</i>`}</b><span>${c.rcP?`<bdi dir="ltr">${esc(c.rcP)}</bdi>`:`<i>${_t("الهاتف غير مسجَّل")}</i>`}</span><span>${dnAddr(c)?esc(dnAddr(c)):`<i>${_t("العنوان غير مسجَّل")}</i>`}</span></div>
   <div class="dnR"><small>${_t("الحمولة")}</small><b>${esc(c.cust)}</b><span>${[esc(c.goods),`<bdi dir="ltr">${op?dnPk(c):wf(c.pk,0)}</bdi> ${_t("طرد")}`,c.cbm?esc(c.cbm)+' '+_t("م")+'³':'',c.kg?esc(c.kg)+' '+_t("كغ"):''].filter(Boolean).join(' · ')}</span><span><bdi dir="ltr">${esc(n.ship)}</bdi> · ${esc(SHN[n.h.st]||'')}</span></div>
   <div class="dnR">${n.due?`<small>${_t("الحالة المالية النهائية")}</small>${dnFin(n.due)}`:`<small>${_t("سبب الإلغاء")}</small><span>${dnWhy(n)||'—'}</span>`}</div></div>${n.note?`<p class="dnN">${esc(n.note)}</p>`:''}<div class="dnA">${b.join('')}</div></article>`}
function dnDraw(){const el=$('dnPage');if(!el||S.mode!=='n')return;const all=DN.items,mg=can('ship')||can('bal'),W={},wk=n=>n.to.id||'x:'+nk(n.to.n);all.forEach(n=>{if(!n.mine)W[wk(n)]=n.to.n});
  const q=nk(DN.q),L=all.filter(n=>(!DN.who||(DN.who==='me'?n.mine:wk(n)===DN.who))&&(!q||nk([n.no,n.ship,n.to.n].concat(n.c?[n.c.cust,n.c.rcN,n.c.rcP,n.c.rcC,n.c.goods,n.c.wcode]:[]).join(' ')).includes(q)));
  const T=[['open','بانتظار التسليم',n=>!dnEnd(n)],['done','سُلّمت',n=>n.k==='done'],['void','ملغاة',n=>n.k==='void']],cur=T.find(t=>t[0]===DN.tab)||T[0],R=L.filter(cur[2]);
  const list=`<nav class="ptTabs coTabs">${T.map(t=>{const c=L.filter(t[2]).length;return `<button type="button" data-dnt="${t[0]}" class="${cur[0]===t[0]?'on':''}">${_t(t[1])}${c?` <i>${c}</i>`:''}</button>`}).join('')}</nav>`+(R.length?R.map(dnCard).join(''):`<p class="empty">${!DN.on?_t("جارٍ التحميل")+'…':all.length?_t("لا إشعارات في هذه القائمة")+'.':mg?_t("لم يصدر أي إشعار بعد. أصدر إشعاراً من هنا، أو من صف الحمولة داخل الشحنة")+'.':_t("لا إشعارات تسليم مرسلة إليك")+'.'}</p>`);
  if($('dnList')&&document.activeElement===$('dn_q')){$('dnList').innerHTML=list;return}   // لا يُعاد رسم حقل البحث أثناء الكتابة
  el.innerHTML=`<div class="xsHd"><div><h2>${_t("إشعارات التسليم")}</h2><p class="hint">${mg?_t("إشعار لكل حمولة يصل موظف التسليم النهائي ليتواصل مع المستلم ويسلّمه"):_t("الحمولات المطلوب منك تسليمها: تواصل مع المستلم، ثم سجّل التسليم بعد إتمامه")}.</p></div><div class="xsAct">${pushBtn()}${can('ship')?`<button class="b1" type="button" id="dn_new">+ ${_t("إشعار تسليم")}</button>`:''}</div></div>
   <div class="xsFl"><input id="dn_q" type="search" aria-label="${_t("بحث")}" placeholder="${_t("ابحث بالمستلم أو العميل أو رقم الشحنة")}" value="${esc(DN.q)}">${mg&&Object.keys(W).length?`<select id="dn_who" aria-label="${_t("موظف التسليم")}"><option value="">${_t("كل الموظفين")}</option>${all.some(n=>n.mine)?`<option value="me"${DN.who==='me'?' selected':''}>${_t("إشعاراتي")}</option>`:''}${Object.entries(W).map(([k,v])=>`<option value="${esc(k)}"${DN.who===k?' selected':''}>${esc(v)}</option>`).join('')}</select>`:''}</div><div id="dnList">${list}</div>`;pushRefresh()}
/* الشارة، وزر القائمة، وزر الشريط السفلي في الجوال حين يتسع له (موظف التسليم لا يرى المستودع والمحاسبة) */
function dnBadge(){const n=(CO.box&&CO.box.dlv)||0,e=$('nBadge');if(e){e.textContent=n>99?'99+':n;e.style.display=n?'':'none'}const m=$('mn_n'),x=$('mn_m'),up=m&&m.style.display!=='none';if(m)m.classList.toggle('dot',!!n&&up);if(x)x.classList.toggle('dot',!!n&&!up)}
function dnSyncNav(){const v=dnCan(),e=$('sd_n'),s=S.mode==='s'&&!!S.dn;if(e){e.style.display=v?'':'none';e.classList.toggle('on',S.mode==='n'||s)}if(s)$('sd_c').classList.remove('on');
  const m=$('mn_n');if(m)m.style.display=v&&['mn_d','mn_h','mn_w','mn_a','mn_p','mn_m'].filter(i=>$(i).style.display!=='none').length<5?'':'none';try{mnSync()}catch(x){}dnBadge()}
/* «يحتاج إجراء»: إشعاراتي التي لم تُسلَّم بعد */
function dnTodo(){return DN&&dnCan()?DN.items.filter(n=>n.mine&&!dnEnd(n)).map(n=>({k:'dn:'+n.no,t:n.c.rcN||n.c.cust,s:[iso(n.no),n.c.rcC,_t(dnSt(n)[0])].filter(Boolean).join(' · ')})):[]}

/* ---------- نافذة الإصدار ---------- */
const dnDirty=()=>{shReadHead();const o=SHS.get()[SH.code];return !o||['st','mode','bl','cont','car','from','to','sd','eta','freight','cur','notes'].some(k=>String(SH[k]||'')!==String(o[k]||''))||JSON.stringify([SH.cons,SH.hist])!==JSON.stringify([o.cons||[],o.hist||[]])};
async function dnOpen(ship,cid){if(!need('ship'))return;if(!SRV.on){toast(_t("إشعارات التسليم تحتاج الاتصال بالخادم"),'err');return}
  if(ship&&S.mode==='h'&&$('shEd').style.display!=='none'&&SH&&SH.code===ship){if(dnDirty()&&!(await shSave(true)))return}else await shLoad();   // الخادم يقرأ الشحنة المحفوظة
  DNP={ship:ship||'',pick:!ship,sel:new Set(),cid:cid||'',P:null,done:null,to:'',n:'',p:'',fin:!!LS.get('pst_dnfin',0),note:''};
  $('mDn').classList.add('on');dnWin();if(ship)await dnPrep()}
const dnCons=w=>(SHS.get()[w.ship]||{}).cons||[],dnOk=c=>dlKey(c)!=='full'&&num(c.pk)>0,dnInfo=(w,id)=>w.P.cons.find(x=>x.id===id)||{};
async function dnPrep(){const w=DNP;if(!w||!w.ship)return;let P;try{P=await api('dlvprep',{ship:w.ship})}catch(e){if(DNP===w)$('mDn').classList.remove('on');toast(_t(e.message),'err');return}if(DNP!==w)return;w.P=P;
  const L=dnCons(w).filter(dnOk);w.sel=new Set(L.filter(c=>w.cid?c.id===w.cid:!dnInfo(w,c.id).open).map(c=>c.id));
  const o=w.cid&&dnInfo(w,w.cid).open,v=o&&dnFind(o.no),last=LS.get('pst_dnto',''),st=P.staff;   // إعادة الإصدار تبدأ بما في الإشعار المفتوح، وغيرها بآخر موظف اختير
  if(o){w.to=o.to.id||'x';w.n=o.to.id?'':o.to.n;w.p=o.to.p||'';if(v){w.fin=!!v.fin;w.note=v.note||''}}
  else{w.to=st.some(s=>s.id===last)?last:st.length===1?st[0].id:st.length?'':'x';w.p=(st.find(s=>s.id===w.to)||{}).p||''}
  if(!P.bal)w.fin=false;dnWin()}
function dnKeep(){const w=DNP;if(!w||!$('dn_to'))return;w.to=$('dn_to').value;w.n=$('dn_n').value;w.p=$('dn_p').value;w.note=$('dn_note').value;if($('dn_fin'))w.fin=$('dn_fin').checked}
function dnWin(){const w=DNP,B=$('dnBody');if(!w)return;$('dnT').textContent=_t("إشعار تسليم")+(w.ship?' — '+w.ship:'');if(w.done){dnDone();return}
  const rk=h=>({ar:0,cu:0})[shStat(h)]===0?0:1,cand=w.pick?Object.values(SHS.get()).filter(h=>(h.cons||[]).some(dnOk)).sort((a,b)=>rk(a)-rk(b)||String(b.code).localeCompare(String(a.code))):[];
  const pick=w.pick&&cand.length?`<label class="dnFld"><span>${_t("الشحنة")}</span><select id="dn_sh"><option value="">${_t("اختر الشحنة")}…</option>${cand.map(h=>`<option value="${esc(h.code)}"${h.code===w.ship?' selected':''}>${esc(h.code+' · '+SHN[shStat(h)]+' · '+h.cons.map(c=>c.cust).slice(0,2).join(_t("،")+' ')+(h.cons.length>2?' …':''))}</option>`).join('')}</select></label>`:'';
  if(!w.P){B.innerHTML=pick+(w.ship?`<p class="hint">${_t("جارٍ التحميل")}…</p>`:cand.length||!w.pick?'':`<p class="empty">${_t("لا شحنات فيها حمولات بانتظار التسليم")}.</p>`);return}
  const h=SHS.get()[w.ship]||{},st=shStat(Object.assign({cons:[]},h)),staff=w.P.staff,n=w.sel.size;
  const rows=dnCons(w).map((c,i)=>{const x=dnInfo(w,c.id),full=dlKey(c)==='full',ok=dnOk(c),miss=ok?dnMiss(c):[];
    return `<div class="dnRow${ok?'':' off'}"><input type="checkbox" id="dnk${i}" data-dns="${esc(c.id)}"${w.sel.has(c.id)?' checked':''}${ok?'':' disabled'}><label for="dnk${i}"><b>${esc(c.cust)}</b><small>${esc(c.goods||'—')} · ${full?_t("سُلّمت"):!ok?_t("عدد الطرود غير مكتوب"):wf(Math.max(0,num(c.pk)-pkDone(c)),0)+' '+_t("طرد")}</small>${x.open?`<small>${_t("أُرسل إلى")} ${esc(x.open.to.n)} <bdi dir="ltr">(${esc(x.open.no)})</bdi></small>`:''}</label>
     <div class="dnRc">${!ok?'':(c.rcN||c.rcP?`<span>${esc(c.rcN||'')}${c.rcN&&c.rcP?' · ':''}<bdi dir="ltr">${esc(c.rcP||'')}</bdi></span>`:'')+(dnAddr(c)?`<small>${esc(dnAddr(c))}</small>`:'')+(miss.length?`<small class="dnMs">${_t("ينقص")}: ${esc(miss.join(_t("،")+' '))}</small>${shLocked(h)?'':`<button type="button" class="b2" data-dnp="${i}">${_t("أكمل بيانات المستلم")}</button>`}`:'')}</div><div class="dnFc">${full?'':dnFin(x.due)}</div></div>`}).join('');
  const mv=dnCons(w).filter(c=>w.sel.has(c.id)).map(c=>dnInfo(w,c.id).open).filter(o=>o&&w.to&&((o.to.id||'x')!==w.to||(!o.to.id&&nk(w.n)&&nk(o.to.n)!==nk(w.n))));
  B.innerHTML=pick+(st==='ld'||st==='tr'?`<div class="shWarn">${_t("الشحنة لم تصل بعد (حالتها")} «${esc(SHN[st])}»)</div>`:'')+
   `<h3 class="shH">${_t("الحمولات")}</h3><p class="hint">${_t("يصدر لكل حمولة إشعار مستقل برقمه")}.</p><div class="dnRows">${rows||`<p class="hint">${_t("لا توجد حمولات في هذه الشحنة")}.</p>`}</div>
   <h3 class="shH">${_t("موظف التسليم")}</h3><div class="rg"><label class="w2">${_t("إرسال إلى")}<select id="dn_to"><option value="">${_t("اختر الموظف")}…</option>${staff.map(s=>`<option value="${esc(s.id)}"${w.to===s.id?' selected':''}>${esc(s.name)}${s.id===ME.id?' ('+_t("أنت")+')':''}</option>`).join('')}<option value="x"${w.to==='x'?' selected':''}>${_t("شخص آخر ليس له حساب")}</option></select></label><label class="w2"${w.to==='x'?'':' hidden'}>${_t("اسم الشخص")}<input id="dn_n" list="dnOut" maxlength="80" autocomplete="off" value="${esc(w.n)}"></label><datalist id="dnOut">${w.P.out.map(o=>`<option value="${esc(o.n)}">`).join('')}</datalist><label class="w2">${_t("رقم واتساب مع رمز الدولة")}<input id="dn_p" dir="ltr" inputmode="tel" maxlength="40" value="${esc(w.p)}" placeholder="+963…"></label><label class="w4">${_t("ملاحظة لموظف التسليم")}<input id="dn_note" maxlength="1000" autocomplete="off" value="${esc(w.note)}"></label></div>
   ${staff.length?'':`<p class="hint">${_t("لا يوجد موظف يملك صلاحية تسجيل التسليم. فعّلها له من الإعدادات ليصله الإشعار في حسابه")}.</p>`}${mv.length?`<div class="shWarn">${_t("سيُلغى الإشعار السابق ويحل محله إشعار جديد")}: ${esc(mv.map(o=>o.no+' ('+o.to.n+')').join(_t("،")+' '))}</div>`:''}
   <h3 class="shH">${_t("المعلومات المالية")}</h3>${w.P.bal?`<label class="dnTg"><input type="checkbox" id="dn_fin"${w.fin?' checked':''}><span>${_t("إظهار المبالغ في الإشعار: الإجمالي والمدفوع والمتبقي")}</span></label>`:''}<p class="hint">${_t("الحالة المالية النهائية تظهر دائماً في الإشعار (مدفوعة بالكامل، أو باقي جزء، أو غير مدفوعة) وتتحدّث مع كل دفعة")}.</p>
   <div class="cr dnFt"><button class="b1" type="button" id="dn_go"${n?'':' disabled'}>${n>1?_t("إصدار الإشعارات")+' ('+n+')':_t("إصدار إشعار التسليم")}</button></div>`}
async function dnGo(){dnKeep();const w=DNP;if(!w||!w.P)return;const ids=dnCons(w).map(c=>c.id).filter(id=>w.sel.has(id));if(!ids.length)return;
  if(!w.to){bad($('dn_to'),_t("اختر موظف التسليم"));return}if(w.to==='x'&&!w.n.trim()){bad($('dn_n'),_t("اكتب اسم الشخص"));return}
  const b=$('dn_go');b.disabled=true;
  try{const j=await api('dlvsend',{ship:w.ship,cids:ids,to:w.to==='x'?{n:w.n.trim(),p:w.p.trim()}:{id:w.to,p:w.p.trim()},fin:w.fin,note:w.note});
    if(w.to!=='x')LS.set('pst_dnto',w.to);if(w.P.bal)LS.set('pst_dnfin',w.fin?1:0);logAct('إصدار إشعار تسليم',j.items.map(x=>x.no).join(' ')+' · '+w.ship+' · '+j.items[0].to.n);w.done=j.items;if(DNP===w)dnWin();
    if(DN.ship===w.ship)DN.sh=j.items.concat(DN.sh.filter(x=>!j.items.some(y=>y.no===x.no)));if(S.mode==='n')dnLoad(true);else dnShip(w.ship,true)}
  catch(e){b.disabled=false;toast(_t(e.message),'err')}}
function dnDone(){const L=DNP.done,to=L[0].to,me=to.id===ME.id;$('dnBody').innerHTML=`<div class="fin-strip ok"><b>${L.length>1?_t("صدرت الإشعارات")+' ('+L.length+')':_t("صدر الإشعار")}</b><span>${esc(to.n)}</span></div><p class="hint">${me?_t("تجد الإشعار في صفحة «إشعارات التسليم»"):to.id?_t("ظهر الإشعار في حساب الموظف على الموقع والتطبيق. أرسله على واتساب أيضاً ليراه فوراً"):_t("ليس لهذا الشخص حساب في النظام: أرسل له الإشعار على واتساب أو اطبعه")}.</p>
  <div class="dnRows">${L.map(n=>`<div class="dnRow ok"><label><b>${esc(n.c.rcN||n.c.cust)}</b><small><bdi dir="ltr">${esc(n.no)}</bdi> · ${[n.c.rcN?esc(n.c.cust):'',dnPk(n.c)+' '+_t("طرد"),esc(n.c.rcC)].filter(Boolean).join(' · ')}</small></label><div class="dnFc">${dnFin(n.due)}</div><div class="dnA">${me?'':`<button type="button" class="b1" data-dnw="${esc(n.no)}">${_t("واتساب للموظف")}</button>`}<button type="button" class="b2" data-dnv="${esc(n.no)}">${_t("عرض وطباعة")}</button></div></div>`).join('')}</div><div class="cr" style="border:0"><button class="b2" type="button" data-close>${_t("تم")}</button></div>`}
/* بيانات المستلم المكمَّلة من نافذة الإصدار تُحفظ في الشحنة عند إغلاق «المرسل والمستلم» */
async function dnPtySave(w){if(S.mode==='h'&&$('shEd').style.display!=='none')return shSave(true);
  const D=SHS.get(),d=JSON.parse(JSON.stringify(D[w.ship])),by={};SH.cons.forEach(c=>by[c.id]=c);d.cons=(d.cons||[]).map(c=>by[c.id]?Object.assign({},c,Object.fromEntries(PTYK.map(k=>[k,by[c.id][k]||'']))):c);d.ts=Date.now();
  try{const j=await api('shsave',{code:w.ship,d:d});d.ver=j.ver;d.ts=j.ts||d.ts;D[w.ship]=d;SHS.set(D)}catch(e){if(e.message==='conflict')await shLoad();toast(e.message==='conflict'?_t("عُدّلت الشحنة من جهاز آخر وحُمّلت نسختها الأحدث. أعد إكمال بيانات المستلم"):_t(e.message),'err')}}
new MutationObserver(async()=>{const w=DNP;if(!w||!w.pty||$('mPty').classList.contains('on'))return;w.pty=false;await dnPtySave(w);if(DNP===w)dnWin()}).observe($('mPty'),{attributes:true,attributeFilter:['class']});

/* ---------- تم التواصل / إلغاء: نافذة بسطر واحد ---------- */
function dnAsk(k,n){DNA={k:k,no:n.no};const c=k==='call',b=$('dna_go');$('dnaT').textContent=(c?_t("تم التواصل مع المستلم"):_t("إلغاء الإشعار"))+' — '+n.no;$('dnaL').textContent=c?_t("الموعد المتفق عليه أو ملاحظة (اختياري)"):_t("سبب الإلغاء (اختياري)");$('dna_v').value='';b.textContent=c?_t("حفظ"):_t("إلغاء الإشعار");b.className=c?'b1':'b3';$('mDna').classList.add('on');setTimeout(()=>$('dna_v').focus(),60)}
async function dnAskGo(){const a=DNA;if(!a)return;const b=$('dna_go'),v=$('dna_v').value.trim(),c=a.k==='call';b.disabled=true;
  try{const j=await api(c?'dlvcall':'dlvvoid',c?{no:a.no,note:v}:{no:a.no,why:v}),put=L=>L.map(x=>x.no===a.no?j.d:x);DN.items=put(DN.items);DN.sh=put(DN.sh);logAct(c?'تواصل مع مستلم':'إلغاء إشعار تسليم',a.no+(v?' · '+v:''));$('mDna').classList.remove('on');toast(c?_t("سُجّل التواصل مع المستلم"):_t("أُلغي الإشعار"));if(S.mode==='n')dnDraw();else if(S.mode==='h')dnMark()}
  catch(e){toast(_t(e.message),'err')}finally{b.disabled=false}}
/* تسجيل التسليم من الإشعار: نموذج التسليم المعتاد مفتوحاً على هذه الحمولة، ومعه اسم المستلم وهاتفه */
async function dnDeliver(n){if(!need('deliver'))return;await shLoad();const h=SHS.get()[n.ship],i=h?(h.cons||[]).findIndex(c=>c.id===n.cid):-1;if(i<0){toast(_t("حُذفت الحمولة من الشحنة"),'err');return}
  shEdit(n.ship);SH.dlOpen=i;shDlDraw();const c=h.cons[i];if($('dl_by'))$('dl_by').value=c.rcN||'';if($('dl_id'))$('dl_id').value=c.rcP||'';$('shDl').scrollIntoView({block:'center'})}

/* ---------- داخل الشحنة: حالة الإشعار المفتوح في صف كل حمولة ---------- */
async function dnShip(code,force){if(!dnCan()||!code)return;if(!force&&DN.ship===code&&Date.now()-DN.at2<15000){dnMark();return}if(DN.ship!==code)DN.sh=[];DN.ship=code;DN.at2=Date.now();
  try{const j=await api('dlvlist',{ship:code});if(DN.ship===code){DN.sh=j.items||[];dnMark();dnDlBox()}}catch(e){}}
function dnMark(){if(!SH)return;$('shCons').querySelectorAll('tbody tr[data-i]').forEach(r=>{const c=SH.cons[+r.dataset.i],o=r.querySelector('[data-o=dl]'),e=r.querySelector('.dnC'),n=c&&DN.ship===SH.code?DN.sh.find(x=>x.cid===c.id&&!dnEnd(x)):null;if(e)e.remove();
  if(n&&o)o.insertAdjacentHTML('beforeend',`<button type="button" class="dnC" data-dnv="${esc(n.no)}"><bdi dir="ltr">${esc(n.no)}</bdi> · ${esc(n.to.n)}<small>${_t(dnSt(n)[0])}</small></button>`)})}

/* نموذج التسليم: الحالة المالية النهائية من إشعار الحمولة، ليراها موظف التسليم قبل التسليم وهو لا يقرأ الفواتير */
function dnDlBox(){const b=$('shDl'),c=SH&&SH.cons[SH.dlOpen],o=b.querySelector('.dnDue'),n=c&&DN.ship===SH.code?DN.sh.find(x=>x.cid===c.id&&!dnEnd(x)):null;if(o)o.remove();if(n&&n.due&&b.firstElementChild)b.firstElementChild.insertAdjacentHTML('afterend',`<div class="dnDue"><span>${_t("الحالة المالية النهائية")}</span>${dnFin(n.due)}</div>`)}

/* ---------- الأحداث والربط ببقية الصفحات ---------- */
document.addEventListener('click',async e=>{const t=e.target;if(!t.closest)return;let b;const on=s=>b=t.closest(s),it=k=>dnFind(b.dataset[k])||(DNP&&DNP.done||[]).find(x=>x.no===b.dataset[k]);
  if(on('#sd_n')){dnOpenPage();return}
  if(on('#sh_dn')){if(!SH||SH._new||!SH.cons.length){toast(_t("أضف حمولات الشحنة واحفظها أولاً"),'err');return}dnOpen(SH.code);return}
  if(on('[data-dna]')){dnOpen(SH.code,b.dataset.dna);return}
  if(on('#dn_new')){dnOpen();return}
  if(on('[data-dnt]')){DN.tab=b.dataset.dnt;dnDraw();return}
  if(on('[data-dnv]')){$('mDn').classList.remove('on');dnView(b.dataset.dnv);return}
  if(on('[data-tq^="dn:"]')){dnOpenPage();return}
  if(on('[data-dnh]')){const n=it('dnh');n&&dnWa(n.c.rcP,dnHello(n));return}
  if(on('[data-dnw]')){const n=it('dnw');n&&dnWa(n.to.p,dnMsg(n));return}
  if(on('[data-dnc]')){const n=it('dnc');n&&dnAsk('call',n);return}
  if(on('[data-dnx]')){const n=it('dnx');n&&dnAsk('void',n);return}
  if(on('[data-dnd]')){const n=it('dnd');n&&dnDeliver(n);return}
  if(on('[data-dnr]')){const n=it('dnr');n&&dnOpen(n.ship,n.cid);return}
  if(on('[data-dnp]')){dnKeep();const w=DNP;if(!(S.mode==='h'&&$('shEd').style.display!=='none')){SH=JSON.parse(JSON.stringify(SHS.get()[w.ship]));SH.cons=SH.cons||[]}w.pty=true;ptyOpen(+b.dataset.dnp);return}
  if(on('#dn_go')){dnGo();return}
  if(on('#dna_go'))dnAskGo()});
document.addEventListener('change',e=>{const t=e.target,w=DNP;if(!t||!t.id)return;
  if(t.id==='dn_who'){DN.who=t.value;dnDraw();return}
  if(!w)return;
  if(t.id==='dn_sh'){w.ship=t.value;w.P=null;w.cid='';dnWin();dnPrep()}
  else if(t.dataset.dns){dnKeep();t.checked?w.sel.add(t.dataset.dns):w.sel.delete(t.dataset.dns);dnWin();const x=$(t.id);x&&x.focus()}
  else if(t.id==='dn_to'){dnKeep();const s=w.P.staff.find(x=>x.id===t.value);w.p=s?s.p:'';w.n='';dnWin();$(t.value==='x'?'dn_n':'dn_to').focus()}
  else if(t.id==='dn_n'){dnKeep();const o=w.P.out.find(x=>nk(x.n)===nk(t.value));if(o&&!w.p){w.p=o.p;$('dn_p').value=o.p}}});
document.addEventListener('input',e=>{if(e.target&&e.target.id==='dn_q'){DN.q=e.target.value;dnDraw()}});
$('dna_v').addEventListener('keydown',e=>{if(e.key==='Enter'&&!e.isComposing){e.preventDefault();dnAskGo()}});
{const _s=setMode;setMode=function(m){if(m!=='s')S.dn='';_s.apply(this,arguments);$('nwrap').style.display=m==='n'?'':'none';if(m==='n'){document.body.classList.add('mode-h');dnDraw()}dnSyncNav()}}
{const _ss=sideSync;sideSync=function(){_ss.apply(this,arguments);dnSyncNav();if(dnCan()&&!coCan())coPoll()}}
{const _r=shRender;shRender=function(){_r.apply(this,arguments);if(SH&&!SH._new)dnShip(SH.code)}}
{const _u=shUpd;shUpd=function(){_u.apply(this,arguments);dnMark()}}
{const _w=shDlDraw;shDlDraw=function(){_w.apply(this,arguments);dnDlBox()}}
{const _d=shDlSave;shDlSave=async function(){await _d.apply(this,arguments);if(SH)dnShip(SH.code,true)}}
{const _d=dashLoad;dashLoad=async function(){const was=JSON.stringify(dnTodo()),p=dnCan()&&can('deliver')?dnPull().catch(()=>{}):null;await _d.apply(this,arguments);if(p){await p;if(S.mode==='d'&&JSON.stringify(dnTodo())!==was)dashDraw()}}}
{const _l=liveView;liveView=async function(){await _l.apply(this,arguments);if(S.mode==='n')await dnLoad(true);else if(S.mode==='h'&&SH&&!SH._new&&$('shEd').style.display!=='none')await dnShip(SH.code,true)}}
setTimeout(dnSyncNav,1700);
