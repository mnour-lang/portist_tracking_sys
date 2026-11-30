/* ===== الرموز الجمركية (HS) — تبويب ضمن نظام ستوك التصديرات ===== */
const XH={items:[],loaded:false,loading:false,q:'',rep:null,err:''};
const XH_MAX=300;
const xhDig=s=>String(s==null?'':s).replace(/[٠-٩]/g,d=>'٠١٢٣٤٥٦٧٨٩'.indexOf(d)).replace(/[۰-۹]/g,d=>'۰۱۲۳۴۵۶۷۸۹'.indexOf(d));
const xhId=s=>xhDig(s).replace(/[^0-9]/g,'');
const xhNm=s=>String(s==null?'':s).normalize('NFKC').replace(/[\u064B-\u065F\u0640]/g,'').replace(/[أإآٱ]/g,'ا').replace(/ى/g,'ي').replace(/ة/g,'ه').replace(/\s+/g,' ').trim().toLowerCase();
const xhKey=(c,n)=>xhId(c)+'|'+xhNm(String(n==null?'':n).slice(0,200));
async function xhLoad(force){if(!SRV.on||!can('xs')||XH.loading||(XH.loaded&&!force))return;XH.loading=true;XH.err='';
  try{XH.items=(await api('xshslist')).items||[];XH.loaded=true}catch(e){XH.err=e.net?_t("تعذر الاتصال بالخادم"):e.message}
  XH.loading=false;if(S.mode==='x'&&XS.tab==='hs')xsDraw()}
function xhTab(){if(!XH.loaded&&!XH.loading&&!XH.err)xhLoad();
  const q=xhDig(XH.q).trim().toLowerCase(),qd=xhId(q);
  const L=XH.items.filter(x=>!q||(qd&&x.id.indexOf(qd)===0)||[x.code,x.name,x.nameEn,x.unit,x.notes].join(' ').toLowerCase().includes(q));
  let h=`<div class="xsFl"><input data-xf="hq" value="${esc(XH.q)}" placeholder="${_t("بحث: رمز، وصف، وحدة")}"><button class="b1" data-xa="nh">+ ${_t("رمز جمركي")}</button><button class="b2" data-xa="hi">${_t("استيراد CSV")}</button><button class="b2" data-xa="hc">${_t("تصدير CSV")}</button><button class="b3" data-xa="ht">${_t("نموذج الاستيراد")}</button>${XH.items.length?`<button class="b3" data-xa="da" style="color:var(--coral-t)">${_t("حذف كل الرموز")}</button>`:''}</div>`;
  if(XH.err)h+=`<div class="xsErr">${esc(XH.err)}</div>`;
  if(XH.rep){const r=XH.rep;h+=`<div class="xsNote" style="max-width:none;background:var(--tint);border-radius:10px;padding:10px 14px;margin-bottom:10px"><b>${_t("نتيجة الاستيراد")}</b>: ${_t("أُضيف")} ${r.added} · ${_t("حُدّث")} ${r.updated} · ${_t("تُجوهل")} ${r.skipped}${r.dup?` · ${_t("مكرر داخل الملف")} ${r.dup}`:''}${r.badN?` · ${_t("مرفوض")} ${r.badN}`:''} <button class="b3 sm" data-xa="hx" type="button">×</button>${(r.bad||[]).length?'<br>'+r.bad.slice(0,10).map(b=>_t("سطر")+' '+b.row+': '+esc(_t(b.why))).join('<br>')+(r.badN>10?'<br>…':''):''}</div>`}
  if(!XH.loaded&&!XH.err)return h+`<p class="hint">${_t("جارٍ التحميل")}...</p>`;
  if(!L.length)return h+`<div class="xsEmpty">${XH.items.length?_t("لا نتائج"):_t("لا توجد رموز بعد. أضِف رمزاً أو استورد ملف CSV")}.</div>`;
  return h+`<p class="hint">${XH.items.length} ${_t("رمز")}${L.length>XH_MAX?' — '+_t("عرض أول")+' '+XH_MAX+' '+_t("استخدم البحث لتضييق النتائج"):''}</p><div class="shScroll"><table class="ccT"><thead><tr><th>${_t("الرمز الجمركي")}</th><th>${_t("وصف المادة")}</th><th>${_t("الوصف بالإنكليزية")}</th><th>${_t("الوحدة")}</th><th>${_t("ملاحظات")}</th><th></th></tr></thead><tbody>`+L.slice(0,XH_MAX).map(x=>`<tr><td dir="ltr"><b>${esc(x.code)}</b></td><td>${esc(x.name)}</td><td dir="ltr">${esc(x.nameEn||'')}</td><td>${esc(x.unit||'')}</td><td class="xsNote">${esc(x.notes||'')}</td><td class="xsBt"><button class="b2 sm" data-xa="eh" data-id="${esc(x.id)}">${_t("تعديل")}</button><button class="b3 sm" data-xa="dh" data-id="${esc(x.id)}">${_t("حذف")}</button></td></tr>`).join('')+`</tbody></table></div>`}
function xhOpen(id){const x=id?XH.items.find(i=>i.id===id):null;
  $('mXhB').innerHTML=`<h3>${x?_t("تعديل رمز جمركي"):_t("رمز جمركي جديد")}</h3><div class="xsGrid"><label class="xsF"><span>${_t("الرمز الجمركي")} *</span><input id="xhCode" dir="ltr" value="${esc(x?x.code:'')}" placeholder="6109.10.00"></label><label class="xsF"><span>${_t("الوحدة")}</span><input id="xhUnit" value="${esc(x?x.unit||'':'')}" placeholder="kg / pcs / m"></label><label class="xsF xsW"><span>${_t("وصف المادة")} *</span><input id="xhName" value="${esc(x?x.name:'')}"></label><label class="xsF xsW"><span>${_t("الوصف بالإنكليزية")}</span><input id="xhEn" dir="ltr" value="${esc(x?x.nameEn||'':'')}"></label><label class="xsF xsW"><span>${_t("ملاحظات")}</span><textarea id="xhNotes" rows="2">${esc(x?x.notes||'':'')}</textarea></label></div><p class="hint" id="xhErr" style="color:var(--coral-t)"></p><div class="row" style="justify-content:flex-end;gap:8px"><button class="b3" data-close type="button">${_t("إلغاء")}</button><button class="b1" id="xhSave" data-id="${esc(x?x.id:'')}" type="button">${_t("حفظ")}</button></div>`;
  $('mXh').classList.add('on');setTimeout(()=>$(x?'xhName':'xhCode').focus(),50)}
async function xhSave(btn){const g=i=>$(i).value.trim(),er=$('xhErr');er.textContent='';
  if(!/^\d{4,14}$/.test(xhId(g('xhCode')))){er.textContent=_t("الرمز الجمركي يجب أن يتكون من 4 إلى 14 رقماً");return}
  if(!g('xhName')){er.textContent=_t("وصف المادة مطلوب");return}
  btn.disabled=true;
  try{const j=await api('xshssave',{id:btn.dataset.id,code:g('xhCode'),name:g('xhName'),nameEn:g('xhEn'),unit:g('xhUnit'),notes:g('xhNotes')});
    const i=XH.items.findIndex(x=>x.id===btn.dataset.id);if(i>=0)XH.items.splice(i,1);XH.items.push(j.item);XH.items.sort((a,b)=>a.id.localeCompare(b.id));
    $('mXh').classList.remove('on');xsDraw();toast(_t("تم الحفظ"))}
  catch(e){er.textContent=_t(e.message)}finally{btn.disabled=false}}
async function xhDel(id){const x=XH.items.find(i=>i.id===id);if(!x||!confirm(_t("حذف الرمز")+' '+x.code+'؟'))return;
  try{await api('xshsdel',{id:id});XH.items=XH.items.filter(i=>i.id!==id);xsDraw()}catch(e){toast(e.message,'err')}}
/* CSV: تحليل يدعم الاقتباس و الفاصلة/الفاصلة المنقوطة/Tab، وترميز UTF-8 مع/بدون BOM */
function xhParse(text){text=String(text).replace(/^﻿/,'');const first=text.split(/\r?\n/,1)[0]||'',cnt=c=>first.split(c).length-1,d=cnt('\t')>=1?'\t':cnt(';')>cnt(',')?';':',';
  const rows=[];let row=[],f='',q=false;
  for(let i=0;i<text.length;i++){const c=text[i];
    if(q){if(c==='"'){if(text[i+1]==='"'){f+='"';i++}else q=false}else f+=c}
    else if(c==='"')q=true;else if(c===d){row.push(f);f=''}
    else if(c==='\n'||c==='\r'){if(c==='\r'&&text[i+1]==='\n')i++;row.push(f);f='';if(row.some(x=>x.trim()!==''))rows.push(row);row=[]}
    else f+=c}
  row.push(f);if(row.some(x=>x.trim()!==''))rows.push(row);return rows}
const XH_HDR={code:['code','hs','hscode','hs code','tariff','الرمز','الرمز الجمركي','رمز','البند الجمركي','البند'],name:['name','description','desc','الوصف','وصف المادة','المادة','اسم المادة','البيان'],nameEn:['nameen','name_en','name en','english','description en','الوصف بالإنكليزية','الوصف بالانجليزي','الوصف بالانكليزي'],unit:['unit','uom','الوحدة'],notes:['notes','note','remarks','ملاحظات','ملاحظة']};
function xhMap(rows){const norm=s=>String(s).trim().toLowerCase().replace(/\s+/g,' '),h=rows[0].map(norm),map={};
  Object.keys(XH_HDR).forEach(k=>{const i=h.findIndex(x=>XH_HDR[k].map(norm).includes(x));if(i>=0)map[k]=i});
  if(map.code!=null&&map.name!=null)return{map:map,start:1};
  return{map:{code:0,name:1,nameEn:2,unit:3,notes:4},start:/^[\d٠-٩۰-۹.\s-]{2,}$/.test(String(rows[0][0]).trim())?0:1}}
async function xhImportFile(file){if(!file)return;
  if(file.size>3e6){toast(_t("الملف كبير جداً (الحد 3 ميغابايت)"),'err');return}
  let rows;try{rows=xhParse(await file.text())}catch(e){toast(_t("تعذرت قراءة الملف"),'err');return}
  if(!rows.length){toast(_t("الملف فارغ"),'err');return}
  const m=xhMap(rows),data=rows.slice(m.start).map(r=>({code:r[m.map.code]||'',name:r[m.map.name]||'',nameEn:m.map.nameEn!=null?r[m.map.nameEn]||'':'',unit:m.map.unit!=null?r[m.map.unit]||'':'',notes:m.map.notes!=null?r[m.map.notes]||'':''}));
  if(!data.length){toast(_t("لا توجد صفوف بيانات في الملف"),'err');return}
  const have=new Set(XH.items.map(x=>x.id)),uq=new Map();let dup=0;data.forEach(r=>{const k=xhKey(r.code,r.name);if(uq.has(k))dup++;uq.set(k,r)});
  const rowsU=[...uq.values()],ex=new Set([...uq.keys()].filter(id=>have.has(id))).size;
  if(!confirm(_t("سيُستورد")+' '+rowsU.length+' '+_t("صفاً")+(ex?' ('+ex+' '+_t("منها موجود مسبقاً")+')':'')+(dup?' — '+dup+' '+_t("صفاً مكرراً تماماً (نفس الرمز والوصف) سيُدمج"):'')+'. '+_t("متابعة؟")))return;
  const upd=ex?confirm(_t("الرموز الموجودة مسبقاً: موافق = تحديثها من الملف، إلغاء = تجاهلها")):true;
  const T={added:0,updated:0,skipped:0,dup:dup,bad:[],badN:0};
  try{for(let i=0;i<rowsU.length;i+=1000){const j=await api('xshsimport',{rows:rowsU.slice(i,i+1000),update:upd});T.added+=j.added;T.updated+=j.updated;T.skipped+=j.skipped;T.badN+=j.badN;(j.bad||[]).forEach(b=>{if(T.bad.length<50)T.bad.push({row:b.row+i+(m.start),why:b.why})})}}
  catch(e){toast(e.message,'err')}
  XH.rep=T;await xhLoad(true);xsDraw()}
const xhRows=()=>XH.items.map(x=>[x.code,x.name,x.nameEn||'',x.unit||'',x.notes||'']);
function xhCsv(){xsCsv('hs-codes.csv',[['Code','Name','Name EN','Unit','Notes']].concat(xhRows()))}
function xhTemplate(){xsCsv('hs-codes-template.csv',[['Code','Name','Name EN','Unit','Notes'],['6109.10.00','قمصان قطنية','Cotton T-shirts','pcs',''],['5208.11.00','نسيج قطني غير مبيّض','Unbleached cotton fabric','kg','']])}
function xhPick(){const i=document.createElement('input');i.type='file';i.accept='.csv,.txt,text/csv,text/plain';i.onchange=()=>xhImportFile(i.files[0]);i.click()}
async function xhDelAll(){const n=XH.items.length;if(!n)return;
  if(!confirm(_t("سيُحذف")+' '+n+' '+_t("رمزاً جمركياً نهائياً. تؤخذ نسخة أمان على الخادم قبل الحذف. متابعة؟")))return;
  if((prompt(_t("للتأكيد اكتب كلمة: حذف"))||'').trim()!=='حذف'){toast(_t("لم يُنفَّذ الحذف"),'err');return}
  try{const j=await api('xshsclear',{confirm:true});XH.items=[];XH.rep=null;xsDraw();toast(_t("حُذفت")+' '+j.deleted+' '+_t("رمزاً"))}catch(e){toast(_t(e.message),'err')}}
function xhAct(a,b){if(a==='nh')xhOpen();else if(a==='eh')xhOpen(b.dataset.id);else if(a==='dh')xhDel(b.dataset.id);else if(a==='hi')xhPick();else if(a==='hc')xhCsv();else if(a==='ht')xhTemplate();else if(a==='da')xhDelAll();else if(a==='hx'){XH.rep=null;xsDraw()}else return false;return true}
$('mXh').addEventListener('click',e=>{const b=e.target.closest('#xhSave');if(b)xhSave(b)});
