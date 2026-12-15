/* ===== بوابة العميل: صفحة قراءة فقط. الخادم يرسل بيانات العملاء المربوطين بالحساب فقط ===== */
const PT={d:null,tab:'s',q:'',ph:{},busy:false};
const ptStN=k=>({ld:'محمّلة',tr:'في الطريق',ar:'وصلت',cu:'تخليص جمركي',dn:'سُلّمت'}[k]||'');
function portalEnter(u){ME=u;sessionStorage.setItem('pst_sess',u.id);document.body.classList.add('out','ptlOn');$('login').style.display='none';$('ptl').hidden=false;PT.tab='s';PT.q='';ptLoad()}
function portalOut(why){const U=US.get();if(ME&&U[ME.id]){delete U[ME.id];US.set(U)}sessionStorage.removeItem('pst_sess');localStorage.removeItem('pst_rem');if(why)sessionStorage.setItem('pst_lgm',why);ME=null;location.reload()}
async function ptLoad(){PT.busy=true;ptDraw();try{PT.d=await api('ptl');PT.err=''}catch(e){PT.err=e.message}PT.busy=false;ptDraw()}
const ptRem=x=>Math.round((x.t-x.pd)*100)/100;
function ptSteps(st){const K=['ld','tr','ar','cu','dn'],i=K.indexOf(st);return '<ol class="ptSt">'+K.map((k,j)=>`<li class="${j<i?'d':j===i?'n':''}"><i></i><span>${esc(_t(ptStN(k)))}</span></li>`).join('')+'</ol>'}
function ptShip(h){const D=PT.d,fin=D.fin;
  return `<article class="ptC"><header><b dir="ltr">${esc(h.code)}</b><span class="ptB b-${esc(h.st)}">${esc(_t(ptStN(h.st)))}</span></header>
  ${ptSteps(h.st)}
  <dl class="ptI">${h.from||h.to?`<div><dt>${_t('المسار')}</dt><dd>${esc(h.from||'—')} ← ${esc(h.to||'—')}</dd></div>`:''}${h.sd?`<div><dt>${_t('تاريخ الشحن')}</dt><dd dir="ltr">${esc(h.sd)}</dd></div>`:''}${h.eta?`<div><dt>${_t('الوصول المتوقع')}</dt><dd dir="ltr">${esc(h.eta)}</dd></div>`:''}${h.bl?`<div><dt>${_t('بوليصة الشحن')}</dt><dd dir="ltr">${esc(h.bl)}</dd></div>`:''}${h.cont?`<div><dt>${_t('الحاوية')}</dt><dd dir="ltr">${esc(h.cont)}</dd></div>`:''}${h.car?`<div><dt>${_t('الناقل')}</dt><dd>${esc(h.car)}</dd></div>`:''}</dl>
  ${(h.hist||[]).length?`<p class="ptH">${(h.hist||[]).slice().sort((a,b)=>String(a.date).localeCompare(String(b.date))).map(x=>`<span>${esc(_t(ptStN(x.st)))} <bdi dir="ltr">${esc(x.date||'')}</bdi></span>`).join('')}</p>`:''}
  ${h.cons.map(c=>{const pk=num(c.pk),left=Math.max(0,pk-c.done);return `<section class="ptK"><h4>${esc(c.goods||'—')}${PT.d.cust.length>1?` <small>${esc(c.cust)}</small>`:''}</h4>
   <div class="ptG"><span><i>${_t('الطرود')}</i><b>${esc(c.pk||'—')}</b></span>${c.cbm?`<span><i>CBM</i><b>${esc(c.cbm)}</b></span>`:''}${c.kg?`<span><i>${_t('الوزن (كغ)')}</i><b>${esc(c.kg)}</b></span>`:''}<span><i>${_t('المُسلَّم')}</i><b>${c.done}/${esc(c.pk||'0')}</b></span>${fin&&c.share?`<span><i>${_t('أجور الحمولة')}</i><b>${fm(r2(c.share),c.cur)}</b></span>`:''}</div>
   ${c.rcN||c.rcC?`<p class="mu">${_t('المستلم')}: <b>${esc(c.rcN||'—')}</b>${c.rcC?' — '+esc(c.rcC):''}</p>`:''}
   ${c.wcode?`<p class="mu">${_t('كود الحمولة')}: <bdi dir="ltr">${esc(c.wcode)}</bdi></p>`:''}${fin&&c.inv?`<p class="mu">${_t('الفاتورة')}: <bdi dir="ltr">${esc(c.inv)}</bdi></p>`:''}
   ${c.dl.length?`<ul class="ptD">${c.dl.map(x=>`<li><bdi dir="ltr">${esc(x.date)}</bdi> — ${x.n} ${_t('طرد')}${x.by?' — '+esc(x.by):''}</li>`).join('')}</ul>`:''}
   <button class="b2 ptPb" type="button" data-ptph="${esc(h.code)}|${esc(c.id)}">${_t('الصور')}</button><div class="ptPh" data-pph="${esc(h.code)}|${esc(c.id)}"></div></section>`}).join('')}</article>`}
function ptFin(){const D=PT.d;if(!D.fin)return '';const B=Object.keys(D.bal||{});
  return `<div class="ptBal">${B.length?B.map(cu=>{const b=D.bal[cu];return `<div><i>${esc(_t('رصيد'))} ${esc(cu)}</i><b>${fm(r2(b.t-b.pd),cu)}</b><small>${_t('إجمالي الفواتير')} ${fm(r2(b.t),cu)} · ${_t('المدفوع')} ${fm(r2(b.pd),cu)}</small></div>`}).join(''):`<p class="mu">${_t('لا توجد فواتير')}</p>`}</div>
  <h3>${_t('الفواتير')}</h3><div class="ptT">${D.inv.length?D.inv.map(x=>`<button type="button" class="ptR" data-ptinv="${esc(x.code)}"><b dir="ltr">${esc(x.code)}</b><span dir="ltr">${esc(x.date)}</span><span>${fm(x.t,x.cur)}</span><span class="${ptRem(x)>0.009?'dn':'ok'}">${ptRem(x)>0.009?_t('المتبقي')+' '+fm(ptRem(x),x.cur):_t('مدفوعة')}</span></button>`).join(''):`<p class="mu">${_t('لا توجد فواتير')}</p>`}</div>
  <h3>${_t('الوصولات')}</h3><div class="ptT">${D.rc.length?D.rc.map(x=>`<div class="ptR"><b dir="ltr">${esc(x.code)}</b><span dir="ltr">${esc(x.date)}</span><span>${fm(x.t,x.cur)}</span></div>`).join(''):`<p class="mu">${_t('لا توجد وصولات')}</p>`}</div>`}
function ptDraw(){const el=$('ptl'),D=PT.d;if(!el||el.hidden)return;
  const top=`<header class="ptTop"><div><b>${esc(ME?ME.name:'')}</b><small>${D?D.cust.map(c=>esc(c.name)+(c.code?` (<bdi dir="ltr">${esc(c.code)}</bdi>)`:'')).join('، '):''}</small></div><div class="ptAct"><button class="b2" type="button" id="ptRef">${_t('تحديث')}</button><button class="b2" type="button" id="ptPw">${_t('كلمة السر')}</button><button class="b2" type="button" id="ptOut">${_t('خروج')}</button></div></header>`;
  if(!D){el.innerHTML=top+`<main class="ptM">${PT.busy?`<p class="mu">${_t('جارٍ التحميل')}…</p>`:`<p class="ptE">${esc(PT.err||'')}</p>`}</main>`;return}
  const q=nk(PT.q),ships=D.ships.filter(h=>!q||nk([h.code,h.bl,h.cont,h.from,h.to].concat(h.cons.map(c=>c.goods+' '+c.cust+' '+c.wcode)).join(' ')).includes(q));
  el.innerHTML=top+`<main class="ptM">${D.fin?`<nav class="ptTabs"><button type="button" data-pt="s" class="${PT.tab==='s'?'on':''}">${_t('شحناتي')}</button><button type="button" data-pt="f" class="${PT.tab==='f'?'on':''}">${_t('الحسابات')}</button></nav>`:''}
  ${PT.tab==='f'&&D.fin?ptFin():`<input id="ptQ" type="search" placeholder="${esc(_t('بحث برقم الشحنة أو البضاعة'))}" value="${esc(PT.q)}">${ships.length?ships.map(ptShip).join(''):`<p class="mu">${_t('لا توجد شحنات')}</p>`}`}</main>`;
  if(PT.q&&$('ptQ')){const i=$('ptQ');i.focus();i.setSelectionRange(i.value.length,i.value.length)}}
async function ptPhotos(key){const [code,cid]=key.split('|'),box=document.querySelector(`[data-pph="${CSS.escape(key)}"]`);if(!box)return;if(box.dataset.on){box.innerHTML='';box.dataset.on='';return}box.dataset.on='1';box.innerHTML=`<span class="mu">${_t('جارٍ التحميل')}…</span>`;
  try{if(!PT.ph[code])PT.ph[code]=(await api('ptlph',{ship:code})).items;const L=PT.ph[code].filter(x=>x.cid===cid);if(!L.length){box.innerHTML=`<span class="mu">${_t('لا توجد صور')}</span>`;return}
    box.innerHTML='';for(const p of L){const im=document.createElement('img');im.alt=p.name||'';im.dataset.pid=p.id;box.appendChild(im);api('ptlphget',{id:p.id,th:1}).then(j=>{im.src=j.d}).catch(()=>{})}}
  catch(e){box.innerHTML=`<span class="ptE">${esc(e.message)}</span>`}}
async function ptInv(code){let d;try{d=(await api('ptlinv',{code:code})).d}catch(e){toast(e.message,'err');return}
  const sv=S.cols;let rows='',T=0,head='',V=[];try{S.cols=JSON.parse(JSON.stringify(d.cols||DEF()));V=S.cols.filter(c=>c.v);const cnt=V.filter(c=>c.s&&c.t!=='text');
    head='<tr>'+V.map(c=>`<th>${esc(_t(c.l))}</th>`).join('')+`<th>${_t('الإجمالي')}</th></tr>`;
    rows=(d.rows||[]).filter(r=>r&&Object.keys(r).length).map(r=>{const t=cnt.reduce((a,c)=>a+c.s*val(r,c.id),0);T+=t;return '<tr>'+V.map(c=>c.t==='text'?`<td class="n">${esc(r[c.id]||'')}</td>`:`<td>${val(r,c.id)?f(val(r,c.id)):''}</td>`).join('')+`<td>${cnt.some(c=>val(r,c.id))?f(t):''}</td></tr>`}).join('')}finally{S.cols=sv}
  const rem=Math.round(((+d.t||0)-(+d.pd||0))*100)/100,m=$('ptM2');
  m.innerHTML=`<div class="ptMd"><div class="ptMh"><b dir="ltr">${esc(d.code)}</b><button class="b2" type="button" data-ptx>${_t('إغلاق')}</button></div><dl class="ptI"><div><dt>${_t('التاريخ')}</dt><dd dir="ltr">${esc(d.date||'')}</dd></div><div><dt>${_t('الإجمالي')}</dt><dd>${fm(+d.t||0,d.cur)}</dd></div><div><dt>${_t('المدفوع')}</dt><dd>${fm(+d.pd||0,d.cur)}</dd></div><div><dt>${_t('المتبقي')}</dt><dd>${fm(rem,d.cur)}</dd></div>${d.due?`<div><dt>${_t('الاستحقاق')}</dt><dd dir="ltr">${esc(d.due)}</dd></div>`:''}${d.ship?`<div><dt>${_t('الشحنة')}</dt><dd dir="ltr">${esc(d.ship)}</dd></div>`:''}</dl>
  ${rows?`<div class="ptTw"><table class="ptTb"><thead>${head}</thead><tbody>${rows}</tbody></table></div>`:''}${d.notes?`<p class="mu" style="white-space:pre-wrap">${esc(d.notes)}</p>`:''}</div>`;m.hidden=false}
document.addEventListener('click',async e=>{if(!document.body.classList.contains('ptlOn'))return;const t=e.target;
  if(t.closest('#ptOut')){portalOut('');return}if(t.closest('#ptRef')){PT.ph={};ptLoad();return}
  if(t.closest('#ptPw')){$('ptM2').innerHTML=`<div class="ptMd"><div class="ptMh"><b>${_t('تغيير كلمة السر')}</b><button class="b2" type="button" data-ptx>${_t('إغلاق')}</button></div><div class="ptF"><label>${_t('كلمة السر الحالية')}<input id="ptpo" type="password" dir="ltr" autocomplete="current-password"></label><label>${_t('الجديدة (6 أحرف على الأقل)')}<input id="ptpn" type="password" dir="ltr" autocomplete="new-password"></label><label>${_t('تأكيد الجديدة')}<input id="ptpn2" type="password" dir="ltr" autocomplete="new-password"></label><p class="ptE" id="ptpe"></p><button class="b1" type="button" id="ptpS">${_t('تغيير')}</button></div></div>`;$('ptM2').hidden=false;return}
  if(t.closest('#ptpS')){const er=x=>{$('ptpe').textContent=x},o=$('ptpo').value,n=$('ptpn').value;if(pwHash(ME.salt,o)!==ME.hash){er(_t('كلمة السر الحالية غير صحيحة'));return}if(n.length<6){er('6 '+_t('أحرف على الأقل'));return}if(n!==$('ptpn2').value){er(_t('غير متطابقة'));return}
    const U=US.get(),u=Object.assign({},U[ME.id]);u.salt=newSalt();u.hash=pwHash(u.salt,n);u.ts=Date.now();try{const j=await api('usave',{user:u,self:1});if(j&&j.tok)u.tok=j.tok}catch(x){er(x.message);return}U[u.id]=u;US.set(U);ME=u;$('ptM2').hidden=true;toast(_t('تم تغيير كلمة السر'));return}
  if(t.closest('[data-ptx]')||t.id==='ptM2'){$('ptM2').hidden=true;return}
  const tb=t.closest('[data-pt]');if(tb){PT.tab=tb.dataset.pt;ptDraw();return}
  const iv=t.closest('[data-ptinv]');if(iv){ptInv(iv.dataset.ptinv);return}
  const ph=t.closest('[data-ptph]');if(ph){ptPhotos(ph.dataset.ptph);return}
  const im=t.closest('.ptPh img');if(im&&im.dataset.pid){try{const j=await api('ptlphget',{id:im.dataset.pid});$('ptM2').innerHTML=`<div class="ptMd ptImg"><div class="ptMh"><span></span><button class="b2" type="button" data-ptx>${_t('إغلاق')}</button></div><img src="${j.d}" alt=""></div>`;$('ptM2').hidden=false}catch(x){toast(x.message,'err')}}});
document.addEventListener('input',e=>{if(e.target&&e.target.id==='ptQ'){PT.q=e.target.value;ptDraw()}});
