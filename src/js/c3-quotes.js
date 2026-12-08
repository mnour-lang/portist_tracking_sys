/* ===== عروض الأسعار =====
   مستند مستقل عن الفواتير: لا يدخل في المبيعات ولا الأرصدة ولا كشف الحساب ولا ترقيم الفواتير.
   كل عرض سجل في مفتاح KV مشترك pst_qt (id → سجل). الطباعة وPDF والواتساب عبر نفس ورقة المستندات (shSheet).
   التحويل إلى فاتورة يتم بنفس مسار «الفاتورة السريعة» (أعمدة: الاسم، الكمية، السعر، المبلغ). */
const QT_K='pst_qt',QTS=()=>LS.get(QT_K,{});
const QT={q:'',f:'all',ed:null};
const QTL=[['draft','مسودة'],['sent','مُرسَل'],['accepted','مقبول'],['rejected','مرفوض']],QTX=[...QTL,['expired','منتهي']];
const qtLab=k=>_t((QTX.find(x=>x[0]===k)||['',''])[1]);
const qtBlankLine=()=>({n:'',q:'1',u:'',p:''});
function qtNext(){let m=0;Object.values(QTS()).forEach(r=>{const x=/^QT-(\d+)$/i.exec((r&&r.code)||'');if(x)m=Math.max(m,+x[1])});return 'QT-'+pad(m+1)}
function qtBank0(){let p=null;try{p=JSON.parse(localStorage.getItem('pst_bankpref'))}catch(e){}return p&&Array.isArray(p.bk)&&p.bk.some(Boolean)?p.bk.map(Boolean):BANKS.map((b,i)=>i===0)}
function qtBlank(){const d=new Date();d.setDate(d.getDate()+15);const v=d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0');
  return{id:newCid(),code:qtNext(),date:todayStr(),valid:v,cu:'',cc:'',ph:'',ad:'',ml:'',tx:'',ref:'',cur:(curList().find(c=>c.on!==0)||{tok:'$'}).tok,lines:[qtBlankLine(),qtBlankLine()],disc:'',taxp:'',notes:'',terms:'',sb:true,bk:qtBank0(),lang:(S.lang||'ar'),st:'draft',inv:'',_new:true}}
const qtLineT=l=>r2(num(l.q)*num(l.p));
function qtCalc(r){const sub=r2((r.lines||[]).reduce((a,l)=>a+qtLineT(l),0)),disc=Math.min(Math.max(0,num(r.disc)),sub),net=r2(sub-disc),tax=r2(net*Math.max(0,num(r.taxp))/100);return{sub:sub,disc:disc,net:net,tax:tax,total:r2(net+tax),n:(r.lines||[]).filter(l=>String(l.n||'').trim()).length}}
const qtExpired=r=>(r.st==='draft'||r.st==='sent')&&r.valid&&r.valid<todayStr();
const qtSt=r=>qtExpired(r)?'expired':(r.st||'draft');
const qtEd=()=>can('qt');
/* ---------- القائمة ---------- */
function qtList(){const M=Object.values(QTS()).filter(r=>r&&r.id),q=nk(QT.q);
  const A=M.map(r=>({r:r,st:qtSt(r)})),cnt=k=>k==='all'?A.length:A.filter(x=>x.st===k).length;
  const L=A.filter(x=>(QT.f==='all'||x.st===QT.f)&&(!q||nk([x.r.code,x.r.cu,x.r.cc,x.r.ref].join(' ')).includes(q))).sort((a,b)=>(b.r.date||'').localeCompare(a.r.date||'')||(b.r.code||'').localeCompare(a.r.code||''));
  const chip=(k,t)=>`<button type="button" class="chip${QT.f===k?' on':''}" data-qf="f_${k}">${t}<small>${cnt(k)}</small></button>`;
  const open=A.filter(x=>x.st==='sent'||x.st==='draft'),tot={};open.forEach(x=>{const c=x.r.cur||'$';tot[c]=(tot[c]||0)+qtCalc(x.r).total});
  return `<div class="xsHd"><div><h2>${_t("عروض الأسعار")}</h2><p class="hint">${_t("مستند مستقل عن الفواتير: لا يدخل في المبيعات ولا في أرصدة العملاء")}.</p></div><div class="xsAct"><button class="b1" type="button" data-qf="new">+ ${_t("عرض سعر جديد")}</button></div></div>`+
   `<div class="kpi"><div class="k"><span>${_t("عروض مفتوحة")}</span><b>${open.length}</b></div><div class="k"><span>${_t("مقبولة")}</span><b>${cnt('accepted')}</b></div><div class="k"><span>${_t("قيمة العروض المفتوحة")}</span><b dir="ltr">${Object.keys(tot).length?Object.entries(tot).map(([c,v])=>fm(v,esc(c))).join(' + '):'—'}</b></div></div>`+
   `<div class="whQ"><input id="qtQ" type="search" value="${esc(QT.q)}" placeholder="${esc(_t("ابحث بالرقم أو العميل أو الموضوع"))}" autocomplete="off"></div>`+
   `<div class="chips">${chip('all',_t("الكل"))}${chip('draft',_t("مسودة"))}${chip('sent',_t("مُرسَل"))}${chip('accepted',_t("مقبول"))}${chip('rejected',_t("مرفوض"))}${chip('expired',_t("منتهي"))}</div>`+
   (L.length?`<div class="qtG">${L.map(x=>qtCard(x.r,x.st)).join('')}</div>`:`<p class="xsEmpty">${M.length?_t("لا نتائج مطابقة"):_t("لا توجد عروض أسعار بعد. اضغط «عرض سعر جديد» لإنشاء أول عرض")}.</p>`)}
function qtCard(r,st){const T=qtCalc(r);
  return `<article class="qtC" data-id="${esc(r.id)}" tabindex="0"><div class="whT"><b dir="ltr">${esc(r.code)}</b><span class="qtS ${st}">${esc(qtLab(st))}</span></div>`+
   `<div class="whR"><span>${_t("العميل")}</span><b>${esc(r.cu||'—')}</b>${r.cc?` <small dir="ltr">${esc(r.cc)}</small>`:''}</div>`+
   (r.ref?`<div class="whR"><span>${_t("الموضوع")}</span>${esc(r.ref)}</div>`:'')+
   `<div class="whN"><span dir="ltr">${esc(r.date||'')}</span><span>${_t("صالح حتى")} <bdi dir="ltr">${esc(r.valid||'—')}</bdi></span><span class="qtT" dir="ltr">${fm(T.total,esc(r.cur||''))}</span></div>`+
   (r.inv?`<div class="whR"><span>${_t("الفاتورة")}</span><b dir="ltr">${esc(r.inv)}</b></div>`:'')+
   `<div class="whA"><button type="button" class="b2" data-qa="open">${_t("فتح")}</button><button type="button" class="b2" data-qa="prev">${_t("معاينة / PDF")}</button>${can('inv')&&!r.inv&&st!=='rejected'?`<button type="button" class="b2" data-qa="conv">${_t("تحويل إلى فاتورة")}</button>`:''}</div></article>`}
/* ---------- النموذج ---------- */
function qtForm(){const r=QT.ed,T=qtCalc(r),c=findCust(r.cu)||byCode(r.cu);
  const fld=(k,lab,ex,full)=>`<label class="xsF${full?' full':''}"><span>${lab}</span><input data-k="${k}" value="${esc(r[k])}"${ex||''}></label>`,
   P=LS.get('pst_prod',{});
  return `<div class="xsHd"><div><h2>${r._new?_t("عرض سعر جديد"):esc(r.code)}</h2><p class="hint">${_t("كل الحقول والبنود قابلة للتعديل في أي وقت")}.</p></div></div>`+
  `<datalist id="qtCusts">${Object.values(CU.get()).map(x=>`<option value="${esc(x.name)}">${esc(x.code||'')}</option>`).join('')}</datalist><datalist id="qtProds">${Object.keys(P).map(n=>`<option value="${esc(n)}"></option>`).join('')}</datalist>`+
  `<div class="xsSec"><b>${_t("العرض")}</b><div class="xsGrid">${fld('code',_t("رقم العرض"),' dir="ltr" autocomplete="off"')}${fld('date',_t("التاريخ"),' type="date" dir="ltr"')}${fld('valid',_t("صالح حتى"),' type="date" dir="ltr"')}`+
  `<label class="xsF"><span>${_t("العملة")}</span><select data-k="cur">${curOpts(r.cur||'')}</select></label>`+
  `<label class="xsF"><span>${_t("لغة المستند")}</span><select data-k="lang">${[['ar','العربية'],['ae','عربي / English'],['at','عربي / Türkçe'],['en','English'],['tr','Türkçe']].map(([k,t])=>`<option value="${k}"${r.lang===k?' selected':''}>${esc(t)}</option>`).join('')}</select></label>`+
  `<label class="xsF"><span>${_t("الحالة")}</span><select data-k="st">${QTL.map(([k,t])=>`<option value="${k}"${r.st===k?' selected':''}>${esc(_t(t))}</option>`).join('')}</select></label>${fld('ref',_t("موضوع العرض / المرجع"),'',1)}</div></div>`+
  `<div class="xsSec"><b>${_t("العميل")}</b><div class="xsGrid"><label class="xsF"><span>${_t("اسم العميل")}</span><input data-k="cu" list="qtCusts" value="${esc(r.cu)}" placeholder="${esc(_t("اختر عميلاً مسجلاً أو اكتب اسماً"))}" autocomplete="off"></label>${fld('cc',_t("كود العميل"),' dir="ltr" autocomplete="off"')}${fld('ph',_t("الهاتف"),' inputmode="tel" dir="ltr"')}${fld('ml',_t("البريد الإلكتروني"),' inputmode="email" dir="ltr"')}${fld('ad',_t("العنوان"))}${fld('tx',_t("الرقم الضريبي"),' dir="ltr"')}</div></div>`+
  `<div class="xsSec"><b>${_t("البنود")}</b><p class="hint" style="margin:2px 0 8px">${_t("اكتب الوصف بحرية، أو اختر من المنتجات المحفوظة")}.</p><div id="qtLines">${r.lines.map((l,i)=>qtLine(l,i)).join('')}</div><button type="button" class="addrow" data-qf="addl">+ ${_t("إضافة بند")}</button></div>`+
  `<div class="xsSec"><b>${_t("الإجماليات")}</b><div class="xsGrid">${fld('disc',_t("الخصم (مبلغ)"),' inputmode="decimal" dir="ltr"')}${fld('taxp',_t("الضريبة %"),' inputmode="decimal" dir="ltr"')}</div><div class="whTot qtTot" id="qtTot">${qtTotHtml(r,T)}</div></div>`+
  `<div class="xsSec"><b>${_t("ملاحظات وشروط")}</b><div class="xsGrid"><label class="xsF full"><span>${_t("ملاحظات")}</span><textarea data-k="notes" rows="2">${esc(r.notes)}</textarea></label><label class="xsF full"><span>${_t("شروط العرض (الدفع، التسليم، …)")}</span><textarea data-k="terms" rows="3">${esc(r.terms)}</textarea></label></div></div>`+
  `<div class="xsSec"><b>${_t("الحساب البنكي")}</b><label class="qtBk"><input type="checkbox" id="qtSb"${r.sb?' checked':''}> ${_t("إظهار معلومات البنك في العرض")}</label><div class="qtBkL" id="qtBkL"${r.sb?'':' style="display:none"'}>${BANKS.map((b,i)=>`<label><input type="checkbox" data-bk="${i}"${r.bk[i]?' checked':''}> ${esc(b.n)}</label>`).join('')}</div></div>`+
  `<div class="whFt"><button class="b1" type="button" data-qf="save">${_t("حفظ")}</button><button class="b2" type="button" data-qf="prev">${_t("معاينة / طباعة / PDF")}</button>${r._new||!can('inv')||r.inv?'':`<button class="b2" type="button" data-qf="conv">${_t("تحويل إلى فاتورة")}</button>`}${r.inv?`<button class="b2" type="button" data-qf="goinv">${_t("فتح الفاتورة")} ${esc(r.inv)}</button>`:''}<button class="b2" type="button" data-qf="back">${_t("رجوع")}</button>${r._new?'':`<button class="b3" type="button" data-qf="del">${_t("حذف")}</button>`}</div>`}
function qtLine(l,i){const inp=(k,lab,ex,cls)=>`<label class="xsF${cls?' '+cls:''}"><span>${lab}</span><input data-li="${i}" data-lk="${k}" value="${esc(l[k])}"${ex||''}></label>`,dec=' inputmode="decimal" dir="ltr"';
  return `<div class="whL qtL" data-i="${i}"><div class="whLh"><b>${i+1}</b>${QT.ed.lines.length<2?'':`<button type="button" class="b3 sm" data-qf="dell" data-i="${i}" aria-label="${esc(_t("حذف البند"))}">✕</button>`}</div>`+
   `<div class="qtLg">${inp('n',_t("الوصف"),' list="qtProds" autocomplete="off"','full')}${inp('q',_t("الكمية"),dec)}${inp('u',_t("الوحدة"),' placeholder="'+esc(_t("اختياري"))+'"')}${inp('p',_t("سعر الوحدة"),dec)}<div class="xsF"><span>${_t("الإجمالي")}</span><b class="qtLT" id="qtLT${i}" dir="ltr">${qtLineT(l)?f(qtLineT(l)):'—'}</b></div></div></div>`}
function qtTotHtml(r,T){const cu=esc(r.cur||'');return `<span>${_t("المجموع")}: <b dir="ltr">${fm(T.sub,cu)}</b></span>`+(T.disc?`<span>${_t("الخصم")}: <b dir="ltr">${fm(T.disc,cu)}</b></span>`:'')+(T.tax?`<span>${_t("الضريبة")}: <b dir="ltr">${fm(T.tax,cu)}</b></span>`:'')+`<span class="qtGT">${_t("الإجمالي")}: <b dir="ltr">${fm(T.total,cu)}</b></span>`}
/* ---------- الرسم ---------- */
function qtDraw(){const h=$('qt');if(!h)return;h.innerHTML=QT.ed?qtForm():qtList()}
function qtOpen(){if(!can('qt')){need('qt');return}QT.ed=null;qtDraw()}
function qtEdit(id){const r=QTS()[id];if(!r)return;QT.ed=JSON.parse(JSON.stringify(r));QT.ed.lines=QT.ed.lines&&QT.ed.lines.length?QT.ed.lines:[qtBlankLine()];QT.ed.bk=BANKS.map((b,i)=>!!(r.bk||[])[i]);qtDraw();window.scrollTo(0,0)}
/* ---------- الحفظ ---------- */
function qtCheck(r){const code=String(r.code||'').trim();
  if(!code)return['code',_t("اكتب رقم العرض")];
  if(Object.values(QTS()).some(x=>x&&x.id!==r.id&&String(x.code||'').trim().toLowerCase()===code.toLowerCase()))return['code',_t("رقم العرض مستخدم لعرض آخر")];
  if(!String(r.cu||'').trim())return['cu',_t("اكتب اسم العميل")];
  if(!(r.lines||[]).some(l=>String(l.n||'').trim()))return[null,_t("أضف بنداً واحداً على الأقل (الوصف)")];
  if(num(r.disc)<0||num(r.taxp)<0)return['disc',_t("الخصم والضريبة لا يكونان سالبين")];
  if(num(r.disc)>qtCalc(r).sub+.005)return['disc',_t("الخصم أكبر من مجموع البنود")];return null}
function qtSave(silent){const r=QT.ed;if(!r||!need('qt'))return false;
  const bad=qtCheck(r);if(bad){toast(bad[1],'err');const e=bad[0]&&document.querySelector('#qt [data-k='+bad[0]+']');e&&e.focus();return false}
  const c=findCust(r.cu)||byCode(r.cu);if(c){r.cu=c.name;if(!r.cc)r.cc=c.code||''}
  r.code=String(r.code).trim();r.lines=r.lines.filter(l=>String(l.n||'').trim()||num(l.p)||String(l.u||'').trim());if(!r.lines.length)r.lines=[qtBlankLine()];
  r.t=qtCalc(r).total;r.by=ME?ME.name:'';r.ts=Date.now();
  const d=JSON.parse(JSON.stringify(r));delete d._new;const M=QTS();M[d.id]=d;if(!LS.set(QT_K,M)){toast(_t("لم يُحفظ العرض: مساحة التخزين ممتلئة"),'err');return false}
  r._new=false;logAct('حفظ عرض سعر',r.code);if(!silent)toast(_t("تم حفظ العرض")+' '+r.code);return true}
/* ---------- المعاينة والطباعة ---------- */
const qtPick=(q,a,e,t)=>q.lang==='en'?e:q.lang==='tr'?t:a;
function qtBankHtml(q){const sel=BANKS.filter((b,i)=>(q.bk||[])[i]);if(!q.sb||!sel.length)return'';
  const hasBank=sel.some(b=>!b.sham),cols=hasBank?'repeat('+sel.length+',1fr)':'repeat('+sel.length+',minmax(0,72mm))';
  return '<div class="bank qt-bank" style="display:block"><h4>'+(hasBank?'Hesap Bilgileri · Bank Details':(_t("معلومات الدفع · Payment Details")))+'</h4>'+(hasBank?'<div class="acc">Account Name: PORTIST LOJISTIK DIS TICARET LIMITED SIRKETI</div>':'')+'<div class="bgrid" style="justify-content:center;grid-template-columns:'+cols+'">'+
   sel.map(b=>b.sham?'<div class="bcard sham"><b>'+b.n+'</b><img src="'+b.qr+'" alt="QR"><span dir="rtl" style="font-weight:700">'+b.name+'</span><span class="cd">'+b.code+'</span>'+shamLink()+'</div>':'<div class="bcard"><b>'+b.n+'</b><span><i>Swift:</i> '+b.sw+'</span>'+Object.entries(b.i).map(([c,v])=>'<span><i>IBAN '+c+':</i> '+v+'</span>').join('')+'</div>').join('')+'</div></div>'}
const qtNl=s=>esc(s).replace(/\r?\n/g,'<br>');
function qtDoc(q){const T=qtCalc(q),cu=esc(q.cur||''),ls=(q.lang||'ar');
  const P=S.lang;S.lang=ls;try{
  let x=shHdr('PRICE QUOTATION',L('عرض سعر','Price quotation','Fiyat teklifi'));
  x+=`<div class="st-cu">${shKV(L('رقم العرض','Quotation no.','Teklif no'),'<span dir="ltr">'+esc(q.code)+'</span>')}${shKV(L('التاريخ','Date','Tarih'),'<span dir="ltr">'+esc(q.date||'')+'</span>')}${shKV(L('صالح حتى','Valid until','Geçerlilik'),'<span dir="ltr">'+esc(q.valid||'')+'</span>')}`+
   `${shKV(L('العميل','Customer','Müşteri'),esc(q.cu),1)}${q.cc?shKV(L('كود العميل','Customer code','Müşteri kodu'),'<span dir="ltr">'+esc(q.cc)+'</span>'):''}${q.ph?shKV(L('الهاتف','Phone','Telefon'),'<span dir="ltr">'+esc(q.ph)+'</span>'):''}${q.ml?shKV(L('البريد الإلكتروني','Email','E-posta'),'<span dir="ltr">'+esc(q.ml)+'</span>'):''}${q.tx?shKV(L('الرقم الضريبي','Tax no.','Vergi no'),'<span dir="ltr">'+esc(q.tx)+'</span>'):''}${q.ad?shKV(L('العنوان','Address','Adres'),esc(q.ad),1):''}${q.ref?shKV(L('الموضوع','Subject','Konu'),esc(q.ref),1):''}</div>`;
  const rows=q.lines.filter(l=>String(l.n||'').trim()||num(l.p));
  x+=`<table class="rc-tb qt-tb"><thead><tr><th style="width:7mm">#</th><th>${L('الوصف','Description','Açıklama')}</th><th>${L('الكمية','Qty','Miktar')}</th><th>${L('الوحدة','Unit','Birim')}</th><th>${L('سعر الوحدة','Unit price','Birim fiyat')}</th><th>${L('الإجمالي','Total','Toplam')}</th></tr></thead><tbody>`+
   rows.map((l,i)=>`<tr><td>${i+1}</td><td>${qtNl(l.n)}</td><td dir="ltr">${num(l.q)?String(+num(l.q).toFixed(3)):''}</td><td>${esc(l.u||'')}</td><td dir="ltr">${num(l.p)?f(num(l.p)):''}</td><td dir="ltr"><b>${qtLineT(l)?f(qtLineT(l)):''}</b></td></tr>`).join('')+`</tbody></table>`;
  x+=`<div class="qt-sum">${T.disc||T.tax?`<div><span>${L('المجموع','Subtotal','Ara toplam')}</span><b dir="ltr">${fm(T.sub,cu)}</b></div>`:''}${T.disc?`<div><span>${L('الخصم','Discount','İndirim')}</span><b dir="ltr">− ${fm(T.disc,cu)}</b></div>`:''}${T.tax?`<div><span>${L('الضريبة','Tax','Vergi')} <bdi dir="ltr">${num(q.taxp)}%</bdi></span><b dir="ltr">${fm(T.tax,cu)}</b></div>`:''}</div>`;
  x+=`<div class="grand"><span>${L('إجمالي العرض','Quotation total','Teklif toplamı')}</span><b dir="ltr">${fm(T.total,cu)}</b></div>`;
  if(ls[0]==='a'&&T.total>0){const i=Math.floor(T.total+1e-9),c=Math.round((T.total-i)*100);x+=`<p class="words"><b>${_t("المبلغ كتابةً")}:</b> ${wordsAr(i)} ${esc(CN[q.cur]||q.cur||'')}${c?' '+_t("و")+c+'/100':''} ${_t("فقط لا غير")}</p>`}
  x+=`<div class="qt-valid">${L('هذا العرض صالح حتى','This quotation is valid until','Bu teklif şu tarihe kadar geçerlidir')} <b dir="ltr">${esc(q.valid||'—')}</b></div>`;
  if(String(q.notes||'').trim())x+=`<h3 class="st-h">${L('ملاحظات','Notes','Notlar')}</h3><p class="qt-p">${qtNl(q.notes)}</p>`;
  if(String(q.terms||'').trim())x+=`<h3 class="st-h">${L('شروط العرض','Terms','Şartlar')}</h3><p class="qt-p">${qtNl(q.terms)}</p>`;
  x+=qtBankHtml(q);
  return x+shFt(L('هذا المستند عرض سعر وليس فاتورة، والأسعار قابلة للتغيير بعد انتهاء مدة الصلاحية.','This document is a price quotation, not an invoice. Prices may change after the validity date.','Bu belge bir fiyat teklifidir, fatura değildir. Geçerlilik süresi sonrasında fiyatlar değişebilir.'))
  }finally{S.lang=P}}
function qtDocDir(q){$('ssheet').dir=(q.lang==='en'||q.lang==='tr')?'ltr':'rtl'}
function qtPreview(id,fromEd){const r=fromEd?QT.ed:QTS()[id];if(!r)return;
  if(fromEd){if(!qtSave(true))return}
  const q=JSON.parse(JSON.stringify(QTS()[r.id]||r)),rid=q.id;
  shSheet(()=>qtDoc(q),q.code+' - '+q.cu,()=>{ACT='q';setMode('a');qtEdit(rid)});qtDocDir(q)}
{const _s=shSheet;shSheet=function(){$('ssheet').dir=(S.lang==='en'||S.lang==='tr')?'ltr':'rtl';return _s.apply(this,arguments)}}
/* ---------- التحويل إلى فاتورة ---------- */
async function qtToInv(id,fromEd){if(!need('inv'))return;let q;
  if(fromEd){if(!qtSave(true))return;q=QT.ed}else q=QTS()[id];if(!q)return;
  q=JSON.parse(JSON.stringify(QTS()[q.id]||q));
  if(q.inv){toast(_t("حُوِّل هذا العرض إلى الفاتورة")+' '+q.inv,'err');return}
  if(!(qtCalc(q).total>0)){toast(_t("لا يمكن التحويل: إجمالي العرض صفر"),'err');return}
  if(DIRTY.i&&!confirm(_t('في الصفحة تعديلات غير محفوظة. هل تغادرها؟')))return;
  if(!confirm(_t("سيُنشأ من هذا العرض فاتورة جديدة (مسودة) بنفس البنود. متابعة؟")))return;
  const B=document.querySelector('#qt [data-qf=conv]');if(B)B.disabled=true;
  try{
  newInv();if(CL.u()){try{$('code').value=(await api('next')).code}catch(e){}}
  const T=qtCalc(q),rows=q.lines.filter(l=>String(l.n||'').trim()).map(l=>({name:String(l.n).trim()+(l.u&&String(l.u).trim()?' ('+String(l.u).trim()+')':''),qty:String(num(l.q)||1),unit:String(num(l.p))}));
  if(T.disc)rows.push({name:qtPick(q,'خصم','Discount','İndirim'),qty:'1',unit:String(-T.disc)});
  if(T.tax)rows.push({name:qtPick(q,'ضريبة','Tax','Vergi')+' '+num(q.taxp)+'%',qty:'1',unit:String(T.tax)});
  S.cols=quickCols();S.rows=rows;
  $('rcv').value=q.cu;$('cref').value=q.cc||'';$('raddr').value=q.ad||'';$('rphone').value=q.ph||'';$('rmail').value=q.ml||'';$('rtax').value=q.tx||'';
  $('cur').value=q.cur||'$';$('notes').value=[q.ref,q.notes].filter(x=>String(x||'').trim()).join('\n');$('st').value='draft';
  $('showBank').checked=!!q.sb;document.querySelectorAll('.bk').forEach((c,i)=>c.checked=!!(q.bk||[])[i]);try{setLang(q.lang||S.lang)}catch(e){}
  renderBank();render();
  const code=$('code').value;S.issueOk=true;await saveInv();S.issueOk=false;
  if(S.opened!==code){toast(_t("لم تُحفظ الفاتورة — العرض لم يتغير"),'err');return}
  const M=QTS(),rec=M[q.id];if(rec){rec.inv=code;rec.st='accepted';rec.ts=Date.now();M[q.id]=rec;LS.set(QT_K,M)}
  logAct('تحويل عرض سعر إلى فاتورة',q.code+' → '+code);QT.ed=null;setMode('i');window.scrollTo(0,0);toast(_t("أُنشئت الفاتورة")+' '+code+' '+_t("من العرض")+' '+q.code)
  }finally{if(B)B.disabled=false}}
/* ---------- الأحداث ---------- */
function qtLive(){const r=QT.ed;if(!r)return;const T=qtCalc(r);const t=$('qtTot');if(t)t.innerHTML=qtTotHtml(r,T);r.lines.forEach((l,i)=>{const e=$('qtLT'+i);if(e)e.textContent=qtLineT(l)?f(qtLineT(l)):'—'})}
$('qt').addEventListener('input',e=>{const t=e.target;
  if(t.id==='qtQ'){QT.q=t.value;const p=t.selectionStart;qtDraw();const x=$('qtQ');x.focus();x.setSelectionRange(p,p);return}
  if(!QT.ed)return;
  if(t.dataset.k){QT.ed[t.dataset.k]=t.value;qtLive()}
  else if(t.dataset.lk){QT.ed.lines[+t.dataset.li][t.dataset.lk]=t.value;qtLive()}});
$('qt').addEventListener('change',e=>{const t=e.target;if(!QT.ed)return;
  if(t.id==='qtSb'){QT.ed.sb=t.checked;$('qtBkL').style.display=t.checked?'':'none';return}
  if(t.dataset.bk!=null){QT.ed.bk[+t.dataset.bk]=t.checked;return}
  if(t.dataset.k==='cu'){const c=findCust(t.value)||byCode(t.value);if(c){QT.ed.cu=c.name;t.value=c.name;[['cc','code'],['ph','phone'],['ad','addr'],['ml','email'],['tx','tax']].forEach(([k,s])=>{if(!String(QT.ed[k]||'').trim()&&c[s]){QT.ed[k]=String(c[s]);const el=document.querySelector('#qt [data-k='+k+']');if(el)el.value=QT.ed[k]}})}}
  if(t.dataset.lk==='n'){const l=QT.ed.lines[+t.dataset.li],P=LS.get('pst_prod',{})[String(t.value).trim()];if(P&&P.unit&&!num(l.p)){l.p=String(P.unit);const el=document.querySelector('#qt [data-li="'+t.dataset.li+'"][data-lk="p"]');if(el)el.value=l.p;qtLive()}}});
$('qt').addEventListener('click',async e=>{const b=e.target.closest('[data-qf],[data-qa],.qtC');if(!b)return;
  if(b.dataset.qa){const id=b.closest('.qtC').dataset.id;
    if(b.dataset.qa==='open')qtEdit(id);else if(b.dataset.qa==='prev')qtPreview(id,false);else if(b.dataset.qa==='conv')qtToInv(id,false);return}
  if(!b.dataset.qf){if(e.target.closest('button'))return;qtEdit(b.dataset.id);return}
  const a=b.dataset.qf;
  if(a.startsWith('f_')){QT.f=a.slice(2);qtDraw();return}
  if(a==='new'){if(!need('qt'))return;QT.ed=qtBlank();qtDraw();window.scrollTo(0,0);return}
  if(!QT.ed)return;
  if(a==='back'){QT.ed=null;qtDraw()}
  else if(a==='save'){if(qtSave()){QT.ed=null;qtDraw()}}
  else if(a==='prev')qtPreview(null,true);
  else if(a==='conv')qtToInv(null,true);
  else if(a==='goinv'){try{qOpen('i',QT.ed.inv)}catch(x){toast(x.message,'err')}}
  else if(a==='addl'){QT.ed.lines.push(qtBlankLine());$('qtLines').innerHTML=QT.ed.lines.map((l,i)=>qtLine(l,i)).join('');const x=$('qtLines').querySelector('.qtL:last-child input');x&&x.focus()}
  else if(a==='dell'){QT.ed.lines.splice(+b.dataset.i,1);$('qtLines').innerHTML=QT.ed.lines.map((l,i)=>qtLine(l,i)).join('');qtLive()}
  else if(a==='del'){if(!b.dataset.arm){b.dataset.arm='1';b.textContent=_t("تأكيد الحذف؟");setTimeout(()=>{if(b.isConnected){b.dataset.arm='';b.textContent=_t("حذف")}},3000);return}
    const M=QTS();delete M[QT.ed.id];LS.set(QT_K,M);logAct('حذف عرض سعر',QT.ed.code);toast(_t("حُذف العرض"));QT.ed=null;qtDraw()}});
$('qt').addEventListener('keydown',e=>{if(e.key==='Enter'&&e.target.classList&&e.target.classList.contains('qtC')){qtEdit(e.target.dataset.id)}});
/* ---------- الربط بصفحة المحاسبة ---------- */
{const _a=accTab;accTab=function(t){_a.apply(this,arguments);const q=t==='q';$('aTQ').classList.toggle('on',q);$('aQtP').style.display=q?'':'none';$('aKpi').style.display=q?'none':'';$('aNewQt').style.display=q&&can('qt')?'':'none';
  if(q&&$('aNewInv'))$('aNewInv').style.display='none'}}
{const _i=accInit;accInit=function(){if(!can('inv')&&!can('rc')&&can('qt'))ACT='q';if(ACT==='q'&&!can('qt'))ACT=can('inv')?'i':'r';_i.apply(this,arguments);$('aTQ').style.display=can('qt')?'':'none';if(ACT==='q'){QT.ed=null;qtDraw()}}}
$('aTQ').addEventListener('click',()=>{if(!can('qt')){need('qt');return}ACT='q';accTab('q');QT.ed=null;qtDraw();try{history.pushState(null,'',stateHash())}catch(e){}});
$('aNewQt').addEventListener('click',()=>{if(!need('qt'))return;QT.ed=qtBlank();qtDraw();window.scrollTo(0,0)});
$('sd_aq').addEventListener('click',()=>{if(!can('qt')){need('qt');return}ACT='q';setMode('a')});
{const _s=sideSync;sideSync=function(){_s.apply(this,arguments);const m=S.mode;$('sd_a').style.display=(can('inv')||can('rc')||can('qt'))?'':'none';$('sd_aq').style.display=can('qt')?'':'none';$('sd_aq').classList.toggle('on',m==='a'&&ACT==='q');if(m==='a'&&ACT==='q')$('sd_a').classList.add('on')}}
