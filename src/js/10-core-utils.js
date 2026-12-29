const ICP={"check": "<path d=\"M5 12.5l4.5 4.5L19 7.5\"/>", "msg": "<path d=\"M4 5h16v11H9l-5 4z\"/>", "cog": "<circle cx=\"12\" cy=\"12\" r=\"3\"/><path d=\"M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1\"/>", "bolt": "<path d=\"M13 2 4 14h7l-1 8 9-12h-7z\"/>", "lock": "<rect x=\"5\" y=\"11\" width=\"14\" height=\"9\" rx=\"2\"/><path d=\"M8 11V8a4 4 0 0 1 8 0v3\"/>", "link": "<path d=\"M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1\"/><path d=\"M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1\"/>", "clip": "<path d=\"M20 11.5 12 19.5a5 5 0 0 1-7-7l8-8a3.3 3.3 0 0 1 4.7 4.7l-8 8a1.7 1.7 0 0 1-2.4-2.4l7.3-7.3\"/>", "cam": "<path d=\"M4 8h3l1.5-2h7L17 8h3v11H4z\"/><circle cx=\"12\" cy=\"13\" r=\"3.2\"/>", "pin": "<path d=\"M9 3h6l-1 6 3 3H7l3-3z\"/><path d=\"M12 12v8\"/>", "bell": "<path d=\"M6 16V11a6 6 0 0 1 12 0v5l2 2H4z\"/><path d=\"M10 21h4\"/>", "bellx": "<path d=\"M6 16V11a6 6 0 0 1 9-5.2M18 11v5l2 2H4\"/><path d=\"M10 21h4M3 3l18 18\"/>", "users": "<circle cx=\"9\" cy=\"8\" r=\"3.2\"/><path d=\"M3 20a6 6 0 0 1 12 0M16 5.2a3.2 3.2 0 0 1 0 5.6M18 20a5 5 0 0 0-3-4.6\"/>", "file": "<path d=\"M6 3h9l4 4v14H6z\"/><path d=\"M14 3v5h5\"/>", "img": "<rect x=\"3\" y=\"5\" width=\"18\" height=\"14\" rx=\"2\"/><circle cx=\"9\" cy=\"10\" r=\"1.6\"/><path d=\"m4 18 5-5 4 4 3-3 4 4\"/>", "warn": "<path d=\"M12 4 2.5 20h19z\"/><path d=\"M12 10v4M12 17v.5\"/>"};const UIC=n=>'<svg class="ic" viewBox="0 0 24 24" aria-hidden="true">'+ICP[n]+'</svg>';
/* مبلغ + عملة بصيغة موحّدة واتجاه ثابت (LTR معزول) فلا ينعكس السالب في الواجهة العربية */
const fm=(v,cu)=>'\u2066'+f(v)+(cu?' '+cu:'')+'\u2069',iso=t=>'\u2066'+t+'\u2069';
const plA=(n,o,t,fw,mn)=>CURL!=='ar'?(n===1?o:n+' '+mn):n===1?o:n===2?t:n<=10?n+' '+fw:n+' '+mn;
function normNum(v){if(typeof v==='number')return isFinite(v)?String(v):'';let s=String(v==null?'':v).trim();if(!s)return '';
  s=s.replace(/[٠-٩]/g,d=>d.charCodeAt(0)-1632).replace(/[۰-۹]/g,d=>d.charCodeAt(0)-1776).replace(/[٫]/g,'.').replace(/[٬،]/g,',').replace(/[\s\u00A0\u202F']/g,'');
  const hc=s.includes(','),hd=s.includes('.');
  if(hc&&hd){s=s.lastIndexOf(',')>s.lastIndexOf('.')?s.replace(/\./g,'').replace(/,/g,'.'):s.replace(/,/g,'')}
  else if(hc){s=/^-?0+,\d+$/.test(s)?s.replace(',','.')/* «0,025» كسر دائماً: لا فاصل آلاف بعد الصفر */:/^-?\d{1,3}(,\d{3})+$/.test(s)?s.replace(/,/g,''):((s.match(/,/g)||[]).length===1?s.replace(',','.'):s.replace(/,/g,''))}
  else if(hd&&/^-?\d{1,3}(\.\d{3}){2,}$/.test(s))s=s.replace(/\./g,'');
  return s}
const num=v=>typeof v==='number'?(isFinite(v)?v:0):(parseFloat(normNum(v))||0);
document.addEventListener('change',e=>{const t=e.target;if(t&&t.tagName==='INPUT'&&t.type!=='number'&&/^(decimal|numeric)$/.test(t.inputMode||'')){const n=normNum(t.value);if(n!==t.value&&n!==''&&/^-?\d*\.?\d+$/.test(n)){t.value=n;t.dispatchEvent(new Event('input',{bubbles:true}))}}},true);
const esc=v=>String(v==null?'':v).replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
/* سطر أسفل الأوراق: رقم الهاتف داخل سطر عربي تنعكس مجموعاته، فيُعزل من اليسار. الرقم الملتصق بحروف لاتينية (رابط أو IBAN) سليم فيُترك */
const footT=()=>esc($('foot').value).replace(/\+?\d[\d ()-]{6,}\d/g,(m,o,s)=>/[A-Za-z]\S*$/.test(s.slice(0,o))?m:'<bdi dir="ltr">'+m+'</bdi>'),footH=()=>{const t=footT();return t&&t+'<br>'},footShow=()=>{$('footV').innerHTML=footT()};
var KPULL=false,KSINCE=0,KBUSY=false,LSIG='',LPB=false,LQUIET=false;
var KV_MAP={pst_cust:1,pst_prod:1,pst_tpl:1,pst_curr:1,pst_icost:1,pst_wh:1,pst_qt:1,pst_cod:1},KV_SC={pst_foot:1,pst_stamp:1,pst_dseq:1,pst_revpol:1};
function KVA(){try{return SRV.on&&!!ME&&!KPULL}catch(e){return false}}
const LS={get(k,d){try{const v=JSON.parse(localStorage.getItem(k));return v==null?d:v}catch(e){return d}},set(k,v){if(k==='pst_cols'&&document.body.classList.contains('quick'))return true;try{const sh=KV_MAP[k]||KV_SC[k],old=sh?localStorage.getItem(k):null;localStorage.setItem(k,JSON.stringify(v));if(k==='pst_inv'||k==='pst_cust')IXV++;if(sh&&KVA())kvDiff(k,old,v);return true}catch(e){lsFail(k,e);return false}}};
let IXV=0;
function lsUsage(){let n=0;try{for(let i=0;i<localStorage.length;i++){const k=localStorage.key(i);n+=k.length+(localStorage.getItem(k)||'').length}}catch(e){}return n}
function lsFail(k,e){try{let b=document.getElementById('lsBanner');if(!b){b=document.createElement('div');b.id='lsBanner';b.style.cssText='position:fixed;top:0;left:0;right:0;z-index:9999;background:#c93650;color:#fff;padding:10px 16px;font:600 11pt Cairo,sans-serif;display:flex;gap:12px;align-items:center;justify-content:center;flex-wrap:wrap;direction:rtl';b.innerHTML=("<span>"+UIC('warn')+_t("مساحة التخزين على هذا الجهاز ممتلئة")+" — <u>"+_t("لم تُحفظ آخر عملية")+"</u>. "+_t("صدّر نسخة احتياطية الآن، ثم امسح الشعار/الختم الكبير أو بيانات قديمة")+".</span><button id=\"lsBx\" style=\"background:#fff;color:#c93650;border:0;border-radius:8px;padding:5px 12px;font:inherit;cursor:pointer\">"+_t("تصدير نسخة احتياطية")+"</button><button id=\"lsBc\" style=\"background:none;color:#fff;border:1px solid #fff;border-radius:8px;padding:5px 12px;font:inherit;cursor:pointer\">"+_t("إغلاق")+"</button>");document.body.appendChild(b);b.querySelector('#lsBc').onclick=()=>b.remove();b.querySelector('#lsBx').onclick=()=>{try{bkExport()}catch(_){}}}}catch(_){}}
const OPS={'*':'×','%':("% "+_t("من")),'+':'+','-':'−','/':'÷'};
const DEF=()=>[
{id:'name',l:'اسم المنتج',t:'text',v:1,s:0},{id:'qty',l:'الكمية',t:'num',v:0,s:0},{id:'w',l:'الوزن (كغ)',t:'num',v:1,s:0},
{id:'unit',l:'سعر الوحدة',t:'num',v:0,s:0,ns:1},{id:'amt',l:'المبلغ',t:'calc',a:'qty',o:'*',b:'unit',v:0,s:1},
{id:'ship',l:'أجور الشحن',t:'num',v:1,s:1},{id:'cus',l:'الجمارك',t:'num',v:1,s:1},
{id:'exp',l:'رسم الإنفاق الاستهلاكي',t:'num',v:1,s:1},{id:'tax',l:'السلفة الضريبية',t:'num',v:1,s:1},{id:'disc',l:'الخصم',t:'num',v:1,s:-1}];
const TY={text:'Aa',num:'#',pct:'%',calc:'ƒ'};
const badge=c=>{const b=S.cols.find(x=>x.id===c.a);return `<small class="ty" title="${c.t==='pct'?(_t("نسبة من")+" ")+esc(b?b.l:''):''}">${TY[c.t]}</small>`};
const sv=d=>'<svg viewBox="0 0 24 24" aria-hidden="true">'+d+'</svg>';
const IC={dup:sv('<rect x="9" y="9" width="11" height="11" rx="2.5"/><path d="M5 15V6.5A2.5 2.5 0 0 1 7.5 4H15"/>'),up:sv('<path d="m6 15 6-6 6 6"/>'),dn:sv('<path d="m6 9 6 6 6-6"/>'),del:sv('<path d="M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3"/>')};
const TRN={name:['Product','Ürün'],qty:['Qty','Adet'],w:['Weight (kg)','Ağırlık (kg)'],unit:['Unit price','Birim fiyat'],amt:['Amount','Tutar'],ship:['Shipping','Nakliye'],cus:['Customs','Gümrük'],exp:['Consumption spending fee','Tüketim harcama vergisi'],tax:['Tax advance','Vergi avansı'],disc:['Discount','İndirim']};
const sub=x=>x?'<small class="sb">'+esc(x)+'</small>':'';
function L(a,e,t){const m=S.lang;return m==='ar'?esc(a):m==='ae'?esc(a)+sub(e):m==='at'?esc(a)+sub(t):m==='en'?esc(e||a):esc(t||a)}
function Lt(x){const m=S.lang;return m==='ar'?x[0]:m==='ae'?x[0]+' / '+x[1]:m==='at'?x[0]+' / '+x[2]:m==='en'?x[1]:x[2]}
const TX={offno:['رقم الفاتورة الرسمية','Official invoice no.','Resmi fatura no'],rcv:['المستلم','Consignee','Alıcı'],tlink:['مرتبطة بشحنة','Linked shipment','Bağlı sevkiyat'],tlinkc:['الحمولة','Consignment','Yük'],tbill:['بيانات الجهة المستلمة','Bill to','Alıcı bilgileri'],tname:['الاسم التجاري','Trade name','Ticari unvan'],raddr:['العنوان','Address','Adres'],rphone:['الهاتف','Phone','Telefon'],rmail:['البريد الإلكتروني','Email','E-posta'],rtax:['الرقم الضريبي','Tax no.','Vergi no'],code:['رقم الفاتورة','Invoice No','Fatura No'],cref:['كود العميل','Customer code','Müşteri kodu'],date:['التاريخ','Date','Tarih'],pk:['عدد الطرود','Packages','Koli adedi'],cbm:['CBM','CBM','CBM'],due:['تاريخ الاستحقاق','Due date','Vade tarihi'],st:['الحالة','Status','Durum'],paid:['المدفوع','Paid','Ödenen'],grand:['المبلغ الإجمالي المستحق','Total due','Ödenecek toplam'],notes:['ملاحظات','Notes','Notlar'],sig:['التوقيع','Signature','İmza'],stamp:['الختم','Stamp','Kaşe'],thx:['شكراً لثقتكم بنا','Thank you for your business','Bizi tercih ettiğiniz için teşekkürler']};
const STN={draft:['مسودة','Draft','Taslak'],sent:['مرسلة','Sent','Gönderildi'],partial:['مدفوعة جزئياً','Partially paid','Kısmen ödendi'],paid:['مدفوعة','Paid','Ödendi'],void:['ملغاة','Canceled','İptal']};
const PS={paid:['مدفوع','PAID','ÖDENDİ'],partial:['مدفوع جزئياً','PARTIAL','KISMİ']};
const S={mode:'i',lang:'ar',cols:DEF(),rows:[{},{}],land:false,total:0,key:{}};
/* S.key هوية الفاتورة المعروضة: الرقم الذي حُفظت به (opened)، ونسختها على الخادم (bv)، ووقت النسخة التي بُني عليها ما على الشاشة (sv)، وإشعاراتها الدائنة (cr).
   حفظ ينتهي بعد فتح غيرها يكتب في هويتها هي، والتراجع يعيدها معها */
[['opened',''],['bv',0],['sv',0],['cr',0]].forEach(([k,v])=>Object.defineProperty(S,k,{get:()=>S.key[k]||v,set:x=>{S.key[k]=x}}));
function val(r,id,seen){seen=seen||{};const c=S.cols.find(x=>x.id===id);if(!c)return 0;
  if(c.t==='pct'){if(seen[id])return 0;return val(r,c.a,Object.assign({},seen,{[id]:1}))*num(r[id])/100}if(c.t!=='calc')return num(r[id]);if(seen[id])return 0;const n=Object.assign({},seen,{[id]:1});
  const A=val(r,c.a,n),B=c.b==='#'?num(c.bc):val(r,c.b,n);
  switch(c.o){case'*':return A*B;case'%':return A*B/100;case'+':return A+B;case'-':return A-B;default:return B?A/B:0}}
function render(){
  S.cols.forEach(c=>{const t=TRN[c.id];if(t){c.e=c.e||t[0];c.tr=c.tr||t[1]}});
  const V=S.cols.filter(c=>c.v),n=V.length+1;
  $('tbl').style.fontSize=n>10?'7pt':n>8?'8pt':'9pt';
  $('thead').innerHTML='<tr>'+V.map(c=>`<th${c.t==='text'?' class="tn"':''}>${L(c.l,c.e,c.tr)}${badge(c)}</th>`).join('')+'<th>'+L('الإجمالي','Total','Toplam')+'</th><th class="x"></th></tr>';
  $('rows').innerHTML=S.rows.map((r,i)=>'<tr>'+V.map(c=>c.t==='calc'?`<td class="tot c" data-k="${c.id}"></td>`:c.t==='pct'?`<td><div class="pr"><input data-i="${i}" data-k="${c.id}" type="number" step="any" inputmode="decimal" placeholder="%" value="${esc(r[c.id])}"><i>%</i></div><b class="c" data-k="${c.id}"></b></td>`:c.t==='text'?`<td class="n"><input data-i="${i}" data-k="${c.id}"${c.id==='name'?' list="prods"':''} placeholder="${esc(_t(c.l))}" value="${esc(r[c.id])}"></td>`:`<td><input data-i="${i}" data-k="${c.id}" type="number" step="any" inputmode="decimal" placeholder="0" value="${esc(r[c.id])}"></td>`).join('')+`<td class="tot t"></td><td class="x"><span class="acts"><button class="ib" data-dup="${i}" title="${_t("تكرار البند")}">${IC.dup}</button><button class="ib" data-up="${i}" title="${_t("نقل لأعلى")}">${IC.up}</button><button class="ib" data-dn="${i}" title="${_t("نقل لأسفل")}">${IC.dn}</button><button class="ib dl" data-del="${i}" title="${_t("حذف البند")}">${IC.del}</button></span></td></tr>`).join('');
  LS.set('pst_cols',S.cols);calc();
}
function calc(){
  const V=S.cols.filter(c=>c.v),cnt=V.filter(c=>c.s&&c.t!=='text'),sum={};let T=0;
  [...$('rows').rows].forEach((tr,i)=>{const r=S.rows[i];
    tr.querySelectorAll('.c').forEach(td=>{const v=val(r,td.dataset.k);td.textContent=v?f(v):''});
    const t=cnt.reduce((a,c)=>a+c.s*val(r,c.id),0);tr.querySelector('.t').textContent=cnt.some(c=>val(r,c.id))?f(t):'';T+=t;
    V.forEach(c=>{if(c.t!=='text')sum[c.id]=(sum[c.id]||0)+val(r,c.id)});});
  $('sums').innerHTML=V.map((c,i)=>c.t==='text'?(i?'<td></td>':'<td>'+L('المجموع','Total','Toplam')+'</td>'):c.ns?'<td></td>':`<td>${f(sum[c.id]||0)}</td>`).join('')+`<td>${f(T)}</td><td class="x"></td>`;
  const hid=S.cols.filter(c=>!c.v&&c.s&&c.t!=='text'&&S.rows.some(r=>val(r,c.id)));
  $('warn').textContent=hid.length?(_t("أعمدة مخفية لا تدخل في الإجمالي")+": ")+hid.map(c=>c.l).join((_t("،")+" ")):'';
  S.total=r2(T);$('grand').textContent=f(S.total)+' '+$('cur').value;extras(S.total);if(document.body.classList.contains('paper'))paperFill();
}
const sel=(a,b)=>a===b?' selected':'';
function colPanel(){
  const N=S.cols.filter(c=>c.t!=='text'),opt=(L,x)=>L.map(c=>`<option value="${c.id}"${sel(c.id,x)}>${esc(_t(c.l))}</option>`).join('');
  $('colList').innerHTML=S.cols.map((c,i)=>{
    let h=`<div class="cr" data-c="${i}"><span class="acts" style="opacity:1"><button class="ib" data-mu="${i}" title="${_t("نقل لليمين/أعلى")}">${IC.up}</button><button class="ib" data-md="${i}" title="${_t("نقل لليسار/أسفل")}">${IC.dn}</button></span><input type="checkbox" data-k="v"${c.v?' checked':''}><input data-k="l" value="${esc(c.l)}"><input data-k="e" placeholder="English" style="width:80px" value="${esc(c.e)}"><input data-k="tr" placeholder="Türkçe" style="width:80px" value="${esc(c.tr)}"><select data-k="t"><option value="text"${sel(c.t,'text')}>Aa · ${_t("نص")}</option><option value="num"${sel(c.t,'num')}># · ${_t("رقم")}</option><option value="pct"${sel(c.t,'pct')}>% · ${_t("نسبة من عمود آخر")}</option><option value="calc"${sel(c.t,'calc')}>ƒ · ${_t("معادلة بين عمودين")}</option></select>`;
    if(c.t==='calc'){const O=N.filter(x=>x.id!==c.id);
      h+=`<span class="fx"><select data-k="a">${opt(O,c.a)}</select><select data-k="o">${Object.entries(OPS).map(([k,v])=>`<option value="${k}"${sel(k,c.o)}>${v}</option>`).join('')}</select><select data-k="b">${opt(O,c.b)}<option value="#"${sel(c.b,'#')}>${_t("قيمة ثابتة")}</option></select>${c.b==='#'?`<input data-k="bc" type="number" step="any" style="width:70px" value="${esc(c.bc)}">`:''}</span>`}
    if(c.t==='pct'){const O=N.filter(x=>x.id!==c.id);h+=`<span class="fx">% ${_t("من")} <select data-k="a">${opt(O,c.a)}</select></span><small class="hint">${_t("تُدخل النسبة في كل بند داخل الفاتورة")}</small>`}
    if(c.t!=='text')h+=`<select data-k="s"><option value="1"${sel(String(c.s),'1')}>${_t("يُجمع")} +</option><option value="-1"${sel(String(c.s),'-1')}>${_t("يُطرح")} −</option><option value="0"${sel(String(c.s),'0')}>${_t("لا يدخل")}</option></select>`;
    if(c.custom)h+=`<button class="ib dl" data-rm="${i}" title="${_t("حذف العمود")}">${IC.del}</button>`;
    return h+'</div>'}).join('');
}
function colEv(e,ch){const el=e.target,k=el.dataset.k;if(!k)return;const c=S.cols[el.closest('.cr').dataset.c];
  if(k==='v')c.v=el.checked?1:0;else if(k==='l'||k==='e'||k==='tr')c[k]=el.value;else if(k==='bc')c.bc=el.value;else if(!ch)return;
  else if(k==='s')c.s=+el.value;
  else if(k==='t'){c.t=el.value;if(c.t==='text')c.s=0;else if(c.t==='calc'&&!c.a){const n=S.cols.find(x=>x!==c&&x.t!=='text');c.a=n?n.id:'';c.o='*';c.b='#';c.bc=1}if(c.t==='pct'){const n=S.cols.find(x=>x!==c&&x.t!=='text');if(!S.cols.some(x=>x.id===c.a)||c.a===c.id)c.a=n?n.id:'';c.bc=''}}
  else{c[k]=el.value;if(k==='b'&&el.value==='#'&&c.bc==null)c.bc=1}
  render();if(ch&&!['v','l','s','e','tr'].includes(k))colPanel();}
function presets(){const T=LS.get('pst_tpl',{});
  $('preset').innerHTML=("<button class=\"b2\" data-p=\"full\">"+_t("كل الأعمدة")+"</button><button class=\"b2\" data-p=\"client\">"+_t("مبسطة للعميل")+"</button>")+Object.keys(T).map(n=>`<button class="b2" data-t="${esc(n)}">${esc(n)}</button><button class="ib dl" data-dt="${esc(n)}" title="${_t("حذف القالب")}">${IC.del}</button>`).join('')+("<input id=\"tplName\" placeholder=\""+_t("اسم القالب")+"\"><button class=\"b1\" data-save>"+_t("حفظ الإعداد كقالب")+"</button>");}
const pad=n=>String(n).padStart(4,'0'),nextCode=()=>{let n=LS.get('pst_seq',0)+1;const I=LS.get('pst_inv',{});while(I['PST-'+pad(n)])n++;return 'PST-'+pad(n)};
function msg(t){$('msg').textContent=t;$('cHint').textContent=t;toast(t);clearTimeout(msg.t);msg.t=setTimeout(()=>$('msg').textContent=$('cHint').textContent='',3500)}
function snap(){return{code:$('code').value,cref:$('cref').value.trim(),offno:$('offno').value.trim(),rcv:$('rcv').value,raddr:$('raddr').value.trim(),rphone:$('rphone').value.trim(),rmail:$('rmail').value.trim(),rtax:$('rtax').value.trim(),date:$('date').value,notes:$('notes').value,cur:$('cur').value,land:S.land,cols:S.cols,rows:S.rows,sb:$('showBank').checked,bk:[...document.querySelectorAll('.bk')].map(c=>c.checked),t:S.total,ts:Date.now(),pk:$('pk').value,cbm:$('cbm').value,st:$('st').value,pd:num($('paid').value),due:$('due').value,cur2:$('cur2').value,rate:fxIn($('rate').value),lang:S.lang,rcs:S.rcs||[],ship:S.ship||'',cons:S.cons||'',ul:S.ul||''}}
function curLand(){return S.mode==='r'?false:S.land}
function activeSheet(){return S.mode==='r'?$('rsheet'):S.mode==='s'?$('ssheet'):$('sheet')}
function docName(){return S.mode==='s'?(S.sheetFn?S.docT:(_t("كشف حساب")+" - ")+(S.stmt?S.stmt.c.name:'')):S.mode==='r'?rv('no')+' - '+rv('from'):$('code').value+' - '+$('rcv').value}
docName=withDoc(docName);
function setLand(b){S.land=!!b;fitZoom();document.body.classList.toggle('land',curLand());$('orient').value=S.land?'l':'p';$('pg').textContent='@page{size:A4 '+(curLand()?'landscape':'portrait')+';margin:8mm 0}'}
function load(d){S.key={bv:+d.ver||0,sv:d.ts||0,cr:d.cr!=null?d.cr:invCr(d.code)};UNDO.length=0;iOpen('');S.ship=d.ship||'';S.cons=d.cons||'';S.ul=d.ul||'';try{lkDraw()}catch(e){}setILock((d.st||'draft')!=='draft');S.cols=JSON.parse(JSON.stringify(d.cols));S.rows=JSON.parse(JSON.stringify(d.rows));
  ['code','cref','rcv','raddr','rphone','rmail','rtax','date','notes','cur','pk','cbm','due','cur2','rate','offno'].forEach(k=>$(k).value=d[k]||'');S.auto=null;$('rate').value=fxOut(d.rate||'');$('paid').value=d.pd||'';setLang(d.lang||S.lang);$('st').value=d.st||'draft';S.rcs=d.rcs||[];setLand(d.land);
  $('showBank').checked=!!d.sb;document.querySelectorAll('.bk').forEach((c,i)=>c.checked=!!(d.bk||[])[i]);renderBank();render();grow();}
const BT=[['raddr','addr'],['rphone','phone'],['rmail','email'],['rtax','tax']];
/* تعبئة بيانات الجهة من سجل العميل: لا نكتب فوق ما أدخله المستخدم بيده، ونستبدل فقط ما عبّأناه تلقائياً لعميل سابق (حتى لا يبقى عنوان عميل آخر) */
function fillBill(c){const A=S.auto||{id:'',v:{}},nv={};let ch=false;
  BT.forEach(([f,k])=>{const el=$(f),cur=el.value.trim(),mine=c&&c[k]?String(c[k]):'';
    if(!cur||(A.id&&cur===A.v[f])){if(cur!==mine){el.value=mine;ch=true}nv[f]=mine}});
  S.auto={id:c?c.id:'',v:nv};if(ch)DIRTY.i=true}
function fillCref(){const v=$('rcv').value.trim();let c=findCust(v);if(!c){const bc=byCode(v);if(bc){$('rcv').value=bc.name;$('cref').value=bc.code;DIRTY.i=true;fillBill(bc);if(typeof calc==='function')calc();return}}if(c&&c.code&&!$('cref').value.trim()){$('cref').value=c.code;DIRTY.i=true}fillBill(c||null)}
$('rcv').addEventListener('change',fillCref);$('rcv').addEventListener('blur',fillCref);
$('r_from').addEventListener('change',()=>{const v=$('r_from').value.trim();if(v&&!findCust(v)){const bc=byCode(v);if(bc)$('r_from').value=bc.name}});
function newInv(){S.key={};UNDO.length=0;S.rows=[{},{}];S.cons='';S.auto=null;['rcv','cref','raddr','rphone','rmail','rtax','notes','pk','cbm','due','paid','offno'].forEach(k=>$(k).value='');$('st').value='draft';S.rcs=[];S.ship='';S.ul='';setILock(false);try{lkDraw()}catch(e){}iNum();$('date').value=todayStr();$('showBank').checked=false;if(!bkPrefApply())document.querySelectorAll('.bk').forEach((c,k)=>c.checked=k===0);renderBank();render();grow();}

const U0=['','واحد','اثنان','ثلاثة','أربعة','خمسة','ستة','سبعة','ثمانية','تسعة','عشرة','أحد عشر','اثنا عشر','ثلاثة عشر','أربعة عشر','خمسة عشر','ستة عشر','سبعة عشر','ثمانية عشر','تسعة عشر'],T0=['','','عشرون','ثلاثون','أربعون','خمسون','ستون','سبعون','ثمانون','تسعون'],H0=['','مئة','مئتان','ثلاثمئة','أربعمئة','خمسمئة','ستمئة','سبعمئة','ثمانمئة','تسعمئة'];
function w3(n){const h=Math.floor(n/100),r=n%100,p=[];if(h)p.push(H0[h]);if(r){if(r<20)p.push(U0[r]);else{const o=r%10,t=Math.floor(r/10);p.push(o?U0[o]+(" "+_t("و"))+T0[t]:T0[t])}}return p.join((" "+_t("و")))}
w3=withDoc(w3);
function wordsAr(n){if(!n)return 'صفر';const sc=[['',''],['ألف','آلاف'],['مليون','ملايين'],['مليار','مليارات']],P=[];let i=0;
  while(n>0&&i<4){const g=n%1000;n=Math.floor(n/1000);if(g){P.unshift(i===0?w3(g):g===1?sc[i][0]:g===2?sc[i][0]+'ان':w3(g)+' '+(g<=10?sc[i][1]:sc[i][0]))}i++}return P.join(' و')}
const CN={'$':'دولاراً أمريكياً','€':'يورو','₺':'ليرة تركية'};
function hash(d){let h=2166136261;const x='PST|'+d.code+'|'+d.date+'|'+(+d.t).toFixed(2)+'|'+d.cur;for(let i=0;i<x.length;i++){h^=x.charCodeAt(i);h=Math.imul(h,16777619)}return (h>>>0).toString(36).toUpperCase()}
function extras(T){
  rateLbl();const cur=$('cur').value,paid=num($('paid').value),rate=num(fxIn($('rate').value)),c2=$('cur2').value.trim(),st=$('st').value;
  $('g2').textContent=rate&&c2?'≈ '+fm(T*rate,c2):'';
  if(S.lang[0]==='a'&&T>0){const i=Math.floor(T+1e-9),c=Math.round((T-i)*100);$('words').innerHTML=("<b>"+_t("المبلغ كتابةً")+":</b> ")+wordsAr(i)+' '+(CN[cur]||cur)+(c?(" "+_t("و"))+c+'/100':'')+(" "+_t("فقط لا غير"))}else $('words').innerHTML='';
  const py=$('pay'),cr=num(S.cr),on=paid>0||cr>.004,pi=(l,v)=>'<span>'+l+': <b>'+fm(v,esc(cur))+'</b></span>';py.classList.toggle('on',on);py.innerHTML=on?(paid>0?pi(L('المدفوع','Paid','Ödenen'),paid):'')+(cr>.004?pi(L('إشعارات دائنة','Credit notes','Alacak dekontları'),cr):'')+pi(L('المتبقي','Balance','Kalan'),r2(T-paid-cr))+(S.rcs&&S.rcs.length?"<span>"+L('الوصولات','Receipts','Makbuzlar')+": <b dir=\"ltr\">"+S.rcs.map(esc).join(', ')+'</b></span>':''):'';
  const ps=$('paidStamp');ps.style.display=(st==='paid'||st==='partial')?'block':'none';ps.classList.toggle('part',st==='partial');ps.textContent=PS[st]?Lt(PS[st]):'';
  try{const q=qrcode(0,'M');q.addData('PORTIST|'+$('code').value+'|'+$('date').value+'|'+T.toFixed(2)+cur+'|'+hash({code:$('code').value,date:$('date').value,t:T,cur:cur}));q.make();$('qr').innerHTML=q.createSvgTag(2,0)}catch(e){$('qr').innerHTML='';qrRetry(()=>{try{calc()}catch(_){}})}
}
function applyLang(){document.querySelectorAll('[data-t]').forEach(e=>{const t=TX[e.dataset.t];if(t)e.innerHTML=L(t[0],t[1],t[2])});
  const v=$('st').value||'draft';$('st').innerHTML=Object.keys(STN).filter(k=>k!=='void').map(k=>`<option value="${k}">${esc(Lt(STN[k]))}</option>`).join('');$('st').value=v;render();if(S.mode==='r')rdraw();if(S.mode==='s')sDraw()}
function setLang(m){S.lang=m;LS.set('pst_lang',m);$('lang').value=m;const dd=(m==='en'||m==='tr')?'ltr':'rtl';['sheet','rsheet','ssheet'].forEach(i=>{const e=$(i);if(e)e.dir=dd});applyLang()}
const UNDO=[];function pushUndo(){UNDO.push({d:JSON.stringify(snap()),k:S.key,lk:ILOCK,dy:DIRTY.i});if(UNDO.length>20)UNDO.shift()}
/* التراجع يعيد المحتوى وحده: رقم الفاتورة وحالتها ودفعاتها تبقى كما هي الآن. وبعد «فاتورة جديدة» يعيد التي كانت معروضة بهويتها، وإلا حُفظت فاتورة ثانية */
function undo(){const x=UNDO.pop();if(!x){msg(_t("لا يوجد ما يُتراجع عنه"));return}
  const d=JSON.parse(x.d),same=x.k===S.key,rest=UNDO.splice(0);if(same&&ILOCK){UNDO.push(...rest,x);toast(_t("الفاتورة مقفلة")+" — "+_t("فُكَّ القفل أولاً للتعديل"),'err');return}
  if(same)Object.assign(d,{code:$('code').value,st:$('st').value,pd:num($('paid').value),rcs:S.rcs});load(d);S.key=x.k;UNDO.push(...rest);iOpen(S.opened);setILock(!same&&x.lk);calc();if(same||x.dy)markDirty();else setClean('i',!!S.opened);msg(_t("تم التراجع"))}
function fitZoom(){document.documentElement.style.setProperty('--z',Math.min(1,innerWidth/((curLand()?1122.5:793.7)+32)))}
function fitPrint(){
  const sh=activeSheet(),root=document.documentElement,oz=root.style.getPropertyValue('--z'),mm=96/25.4;
  root.style.setProperty('--z',1);sh.style.zoom='';sh.style.width='';
  if(rfit()){const hh=Math.ceil(sh.getBoundingClientRect().height/mm)+3;$('pg').textContent='@page{size:198mm '+hh+'mm;margin:0}';root.style.setProperty('--ph',hh+'mm');root.style.setProperty('--z',oz||1);return}
  const cs=getComputedStyle(sh);let h=(parseFloat(cs.paddingTop)||0)+(parseFloat(cs.paddingBottom)||0);
  [...sh.children].forEach(c=>{const s2=getComputedStyle(c);if(s2.position==='absolute'||s2.position==='fixed'||s2.display==='none'||c.classList.contains('cur')||c.classList.contains('addrow'))return;
    h+=c.offsetHeight+(c.tagName==='FOOTER'?6*mm:(parseFloat(s2.marginTop)||0)+(parseFloat(s2.marginBottom)||0))});
  const P=(curLand()?210:297)-16,W=curLand()?297:210,one=(P-4)*mm/h;let z=Math.min(1,one);
  /* لا تكفي صفحة واحدة: لا نصغّر إلا بقدر ما يوفّر صفحات (التقدير متحفّظ بفارق 3% في الجهتين) */
  if(one<.72){const n=(k,s)=>{sh.style.width=W/k+'mm';const c=P*s*mm/k;return pageCuts(sh,c,c).length},m=n(.72,1.03);z=[1,.9,.8].find(k=>n(k,.97)<=m)||.72;sh.style.width=''}
  if(z<1){sh.style.zoom=z;sh.style.width=W/z+'mm'}
  root.style.setProperty('--z',oz||1)}
function afterPrintFix(){['sheet','rsheet','ssheet'].forEach(id=>{const e=$(id);e.style.zoom='';e.style.width=''});document.documentElement.style.removeProperty('--ph');setLand(S.land);fitZoom()}
let _qrT=0;function qrRetry(fn){if(typeof qrcode!=='undefined'||_qrT>=6)return;_qrT++;setTimeout(fn,700)}
const loadJS=u=>new Promise((ok,no)=>{if(document.querySelector('script[src="'+u+'"]'))return ok();const e=document.createElement('script');e.src=u;e.onload=ok;e.onerror=()=>no(new Error((_t("تعذر تحميل المكتبة (تحقق من الإنترنت)"))));document.head.appendChild(e)});
/* ورقة الفاتورة: نكتب قيم الخانات نصوصاً عادية بجانبها ونخفي الخانات (الأنماط .paper في 10-base.css)، للطباعة وملف المشاركة ومعاينة الجوال */
function paperFill(){const sh=$('sheet');sh.querySelectorAll('.pv').forEach(e=>e.remove());
  sh.querySelectorAll('.bt-g input,.meta input,.meta select,#rows input,#notes').forEach(e=>{const s=document.createElement('span'),se=e.tagName==='SELECT',v=(se?(e.options[e.selectedIndex]||{}).text:e.value)||'\u00a0';
    s.className=se?'pv s':'pv';if(e.dir==='ltr'||e.type==='number'||e.type==='date'){const b=document.createElement('bdi');b.dir='ltr';b.textContent=v;s.appendChild(b)}else s.textContent=v;e.before(s)})}
function paper(on){on=!!on&&S.mode==='i';document.body.classList.toggle('paper',on);if(on)paperFill();else $('sheet').querySelectorAll('.pv').forEach(e=>e.remove());
  /* تدرّج العنوان حرفاً حرفاً: التدرّج داخل النص لا ترسمه مكتبة الملف، ويترك في الطباعة خطاً رفيعاً حوله */
  const h=document.querySelector('#sheet .title h1'),t=h.textContent,mix=k=>[0x2b,0xb5,0xa6].map((a,i)=>Math.round(a+([0xe5,0x48,0x5f][i]-a)*k)).join(',');
  if(on)h.innerHTML=[...t].map((ch,i,a)=>`<span style="color:rgb(${mix(i/(a.length-1))})">${ch}</span>`).join('');else h.textContent=t}
const inPrev=()=>document.body.classList.contains('mfPrev');
const boxIn=sh=>{const R=sh.getBoundingClientRect();return e=>{const r=e.getBoundingClientRect();return{l:r.left-R.left,t:r.top-R.top,w:r.width,h:r.height,b:r.bottom-R.top}}};
/* أين تنقسم الورقة بين الصفحات (first سعة الأولى وfull سعة ما بعدها): لا يُقصّ سطر ولا صفّ ولا صندوق، ويبقى العنوان مع ما تحته، ويتكرر رأس الجدول (hd) في الصفحة التالية، لا رأس التقرير كله */
function pageCuts(sh,first,full){
  const win=sh.ownerDocument.defaultView,bx=boxIn(sh),R=sh.getBoundingClientRect(),B=[],K=[],T=[],rg=sh.ownerDocument.createRange(),add=(a,b)=>{if(b-a>.5)B.push([a,b])};
  const walk=e=>{for(const c of e.childNodes){
    if(c.nodeType===3){if(c.data.trim()){rg.selectNodeContents(c);for(const r of rg.getClientRects())add(r.top-R.top,r.bottom-R.top)}continue}
    if(c.nodeType!==1)continue;const s=win.getComputedStyle(c);if(s.display==='none'||s.position==='absolute'||s.position==='fixed')continue;
    const r=bx(c),tg=c.tagName.toUpperCase(),line=s.display==='inline';
    if(!line&&(/^H[1-6]$|^THEAD$/.test(tg)||/^avoid/.test(s.breakAfter)))K.push([r.t,r.b]);
    if(tg==='TABLE'&&c.tHead)T.push({b:r.b,h:bx(c.tHead)});
    const box=!line&&(s.backgroundImage!=='none'||!/^(transparent|rgba\(.*, 0\))$/.test(s.backgroundColor)||(parseFloat(s.borderTopWidth)&&parseFloat(s.borderBottomWidth)));
    if(r.h<full*.95&&(tg==='TR'||/^(IMG|SVG|CANVAS)$/.test(tg)||/^avoid/.test(s.breakInside))||box&&r.h<full*.3)add(r.t,r.b);else walk(c)}};
  walk(sh);if(!B.length)return[{a:0,b:R.height,hd:[]}];
  K.forEach(([a,b])=>{let n=null;for(const x of B)if(x[0]>=b-1&&(!n||x[0]<n[0]))n=x;if(n&&n[1]-a<full*.5)B.push([a,n[1]])});
  B.sort((x,y)=>x[0]-y[0]);const end=Math.max(...B.map(x=>x[1])),pg=[];let y=0,cap=first,hd=[];
  for(let k=0;k<300;k++){let c=y+cap;if(end<=c){pg.push({a:y,b:Math.min(R.height,c),hd});break}
    for(;;){const x=B.find(x=>x[0]<c-.5&&x[1]>c+.5);if(!x)break;if(x[0]<=y+1){c=y+cap;break}c=x[0]}
    pg.push({a:y,b:c,hd});hd=T.filter(t=>t.h.h<full*.1&&t.h.b<c+.5&&t.b>c+1).map(t=>t.h);y=c;cap=full-hd.reduce((s,h)=>s+h.h,0)}
  return pg}
/* هندسة ملف المشاركة بمقاس الورقة على الشاشة: الروابط ونص الحسابات البنكية والصفحات */
function pdfGeo(sh,land){
  const R=sh.getBoundingClientRect(),bx=boxIn(sh);
  const g={w:R.width,h:R.height,ov:[],pg:[{a:0,b:R.height,hd:[]}]},asc=t=>t.normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/ı/g,'i').replace(/İ/g,'I').replace(/\s+/g,' ').trim();
  sh.querySelectorAll('a[href]').forEach(a=>{const r=bx(a);if(r.h>0)g.ov.push(Object.assign({k:'link',url:a.href},r))});
  sh.querySelectorAll('#bank h4,#bank .acc,#bank .bcard b,#bank .bcard span').forEach(e=>{const t=asc(e.textContent),r=bx(e);if(t&&r.h>0&&/^[\x20-\x7E]+$/.test(t))g.ov.push(Object.assign({k:'txt',txt:t},r))});
  if(rfit())return g;
  const W=land?297:210,H=land?210:297,mm=g.w/W;g.top=10*mm;
  if(H*mm/g.h>=.72||g.h<=(H+.5)*mm)return g;
  g.pg=pageCuts(sh,(H-8)*mm,(H-18)*mm);return g}
/* أطول لوحة رسم يقدر عليها هذا الجهاز بهذا العرض. ما زاد عليها يخرج أبيض بلا أي خطأ: نحو 4 صفحات على آيفون ونحو 28 على غيره، فالورقة الأطول تُرسم على دفعات */
function canvasMax(w,h){const lo=Math.floor(167e5/w),hi=Math.min(h,32e3);if(hi<=lo)return lo;const c=document.createElement('canvas');
  try{c.width=w;c.height=hi;const x=c.getContext('2d');x.fillRect(w-1,hi-1,1,1);return x.getImageData(w-1,hi-1,1,1).data[3]?hi:lo}catch(e){return lo}finally{c.width=c.height=0}}
async function makePdf(){
  await loadJS('https://cdnjs.cloudflare.com/ajax/libs/html2canvas/1.4.1/html2canvas.min.js');
  await loadJS('https://cdnjs.cloudflare.com/ajax/libs/jspdf/2.5.1/jspdf.umd.min.js');
  const root=document.documentElement,oz=root.style.getPropertyValue('--z'),q=2;
  root.style.setProperty('--z',1);document.body.classList.add('cap');paper(1);window.scrollTo(0,0);
  try{
    if(document.fonts&&document.fonts.ready)await document.fonts.ready;
    const sh=activeSheet(),wm=[...sh.children].find(e=>e.classList.contains('wm')),fit=rfit(),land=fit?false:curLand();let g=pdfGeo(sh,land),k=0,n=1,y0=0,lim=0;
    /* القياس على النسخة التي ترسمها المكتبة بعرض شاشة كمبيوتر: على الجوال قد تختلف عن الظاهر. وفي الملف متعدد الصفحات تُرسم العلامة المائية وحدها وسط كل صفحة.
       الدفعة: الصفحات من k إلى n، تبدأ من ارتفاع y0 */
    const o={scale:q,backgroundColor:null,useCORS:true,scrollX:0,scrollY:0,windowWidth:1400,onclone:(d,el)=>{if(!k)g=pdfGeo(el,land);if(g.pg.length<2)return;
      el.style.background='none';const w=[...el.children].find(e=>e.classList.contains('wm'));if(w)w.style.display='none';
      if(!k)lim=canvasMax(Math.ceil(g.w)*q,Math.ceil(g.h+1)*q)/q;y0=at(g.pg[k].a)/q;n=k+1;while(n<g.pg.length&&g.pg[n].b-y0<=lim-1)n++;o.y=y0;o.height=Math.ceil(g.pg[n-1].b-y0)}};
    const at=v=>Math.floor(v*q+.01);let cv=await html2canvas(sh,o);
    const W=fit?g.w*25.4/96:land?297:210,H=fit?W*cv.height/cv.width:land?210:297,doc=new window.jspdf.jsPDF({unit:'mm',format:fit?[W,H]:'a4',orientation:W>H?'l':'p'/* 'p' لصفحة أعرض من ارتفاعها يقلب مقاسها، فيُقصّ الوصل */,compress:true}),hMM=W*cv.height/cv.width;
    const page=(h,draw)=>{const c=document.createElement('canvas');c.width=cv.width;c.height=Math.round(h);const x=c.getContext('2d');x.fillStyle='#fff';x.fillRect(0,0,c.width,c.height);draw(x,c);const u=c.toDataURL('image/jpeg',.93);c.width=c.height=0;return u};
    const place=(L,u,ox,dy)=>L.forEach(o=>{const x=ox+o.l*u,y=(o.t+dy)*u,w=o.w*u,h=o.h*u;if(o.k==='link')doc.link(x,y,w,h,{url:o.url});else{doc.setFontSize(Math.max(4,h*2.835*.75));doc.text(o.txt,x,y+h*.78,{renderingMode:'invisible'})}});
    if(g.pg.length<2){const k=Math.min(1,H/hMM),w=k<1&&hMM>H+.5?W*k:W,h=w<W?H:hMM;doc.addImage(page(cv.height,x=>x.drawImage(cv,0,0)),'JPEG',(W-w)/2,0,w,h);place(g.ov,w/g.w,(W-w)/2,0)}
    else for(;;){
      /* رأس جدول يتكرر في صفحات لاحقة: تُحفظ صورته ما دامت دفعته بين أيدينا */
      new Set(g.pg.flatMap(p=>p.hd)).forEach(h=>{if(h.im||h.t<y0-.5||h.b>g.pg[n-1].b+.5)return;const c=h.im=document.createElement('canvas');c.width=cv.width;c.height=at(h.b)-at(h.t);c.getContext('2d').drawImage(cv,0,at(h.t)-y0*q,c.width,c.height,0,0,c.width,c.height)});
      for(;k<n;k++){const p=g.pg[k];let y=k?g.top:0;if(k)doc.addPage();
      doc.addImage(page(cv.width*H/W,(x,c)=>{
        if(wm&&wm.naturalWidth){const w=Math.min(105/W,.7)*c.width,h=w*wm.naturalHeight/wm.naturalWidth;x.globalAlpha=.07;x.drawImage(wm,(c.width-w)/2,(c.height-h)/2,w,h);x.globalAlpha=1}
        const cut=(a,b,im)=>{const t=at(a),h=at(b)-t;x.drawImage(im||cv,0,im?0:t-y0*q,cv.width,h,0,Math.round(y*q),cv.width,h);y+=b-a};
        p.hd.forEach(h=>cut(h.t,h.b,h.im));p.dy=y-p.a;cut(p.a,p.b)}),'JPEG',0,0,W,H);
      place(g.ov.filter(o=>o.t+o.h/2>=p.a&&o.t+o.h/2<p.b),W/g.w,0,p.dy)}
      cv.width=cv.height=0;if(k>=g.pg.length)break;cv=await html2canvas(sh,o)}
    return doc;
  }finally{document.body.classList.remove('cap');paper(inPrev());root.style.setProperty('--z',oz||1)}
}
let pendingPdf=null,pendingKey='';
