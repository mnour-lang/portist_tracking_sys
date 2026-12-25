/* ===== تنقل الموبايل: شريط سفلي بأيقونات + ورقة «المزيد» ===== */
const MN={ico:{mn_d:'sd_d',mn_h:'sd_h',mn_w:'sd_w',mn_n:'sd_n',mn_a:'sd_a',mn_p:'sd_p'},
  more:'<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="4" width="6.5" height="6.5" rx="1.6"/><rect x="13.5" y="4" width="6.5" height="6.5" rx="1.6"/><rect x="4" y="13.5" width="6.5" height="6.5" rx="1.6"/><rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.6"/></svg>'};
const mnTxt=id=>{const e=$(id),s=e&&e.querySelector('span');return s?s.textContent.trim():''};
function mnBuild(){/* أيقونات وتسميات (للقارئ والتلميح فقط) من أزرار الشريط الجانبي: مصدر واحد للأيقونات واللغة */
  Object.keys(MN.ico).forEach(k=>{const src=$(MN.ico[k]),b=$(k);if(!src||!b)return;const sv=src.querySelector('svg');if(sv&&!b.dataset.ok){b.innerHTML=sv.outerHTML;b.dataset.ok=1}const t=mnTxt(MN.ico[k]);b.setAttribute('aria-label',t);b.title=t});
  const m=$('mn_m');if(!m.dataset.ok){m.innerHTML=MN.more;m.dataset.ok=1}const t=_t("المزيد");m.setAttribute('aria-label',t);m.title=t;
  const g=$('gsBtn');if(g){const s=_t("بحث");g.setAttribute('aria-label',s);g.title=s}}
function mnSync(){const m=S.mode,on=(id,v)=>{const e=$(id);e&&e.classList.toggle('on',!!v);e&&(v?e.setAttribute('aria-current','page'):e.removeAttribute('aria-current'))};
  on('mn_d',m==='d');on('mn_h',m==='h');on('mn_w',m==='w');on('mn_n',m==='n'||(m==='s'&&!!S.dn));on('mn_a',m==='a'||m==='i'||m==='r');on('mn_p',m==='p');on('mn_m',m==='c'||(m==='s'&&!S.dn)||m==='x'||m==='g'||m==='q');
  $('mn_p').style.display=can('cost')?'':'none';$('mn_w').style.display=can('wh')?'':'none';$('mn_a').style.display=(can('inv')||can('rc')||can('qt'))?'':'none';mnBuild()}
function mnClose(){const s=$('mnSheet');s.hidden=true;$('mn_m').setAttribute('aria-expanded','false')}
function mnOpen(){const L=$('mnList'),vis=id=>{const e=$(id);return e&&e.style.display!=='none'};
  const item=(id)=>vis(id)?`<button type="button" class="mnI" data-go="${id}">${$(id).querySelector('svg')?$(id).querySelector('svg').outerHTML:''}<span>${esc(mnTxt(id))}</span></button>`:'';
  const ic=p=>`<svg viewBox="0 0 24 24" aria-hidden="true">${p}</svg>`;
  const opts=[['ar','العربية'],['en','English'],['tr','Türkçe']].map(o=>`<option value="${o[0]}"${UIL===o[0]?' selected':''}>${o[1]}</option>`).join('');
  L.innerHTML=`<div class="mnU"><span>${esc(ME?ME.name:'')}</span><select id="mnLang" data-noi18n aria-label="Language">${opts}</select></div>`+
   (vis('mn_n')?'':item('sd_n'))+item('sd_j')+item('sd_k')+item('sd_c')+item('sd_x')+item('sd_q')+item('sd_g')+'<div class="mnSep"></div>'+
   `<button type="button" class="mnI" data-b="bPass">${ic('<rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>')}<span>${esc($('bPass').textContent.trim())}</span></button>`+
   `<button type="button" class="mnI out" data-b="bLogout">${ic('<path d="M9 4H5v16h4M16 8l4 4-4 4M20 12H9"/>')}<span>${esc($('bLogout').textContent.trim())}</span></button>`;
  $('mnSheet').hidden=false;$('mn_m').setAttribute('aria-expanded','true');const f=L.querySelector('.mnI');f&&f.focus({preventScroll:true})}
$('mn_m').addEventListener('click',()=>{$('mnSheet').hidden?mnOpen():mnClose()});
$('mnBk').addEventListener('click',mnClose);
$('mnList').addEventListener('click',e=>{const b=e.target.closest('[data-go],[data-b]');if(!b)return;mnClose();const t=$(b.dataset.go||b.dataset.b);t&&t.click()});
$('mnList').addEventListener('change',e=>{if(e.target.id==='mnLang'){mnClose();setUi(e.target.value)}});
document.addEventListener('keydown',e=>{if(e.key==='Escape'&&!$('mnSheet').hidden)mnClose()});
Object.keys(MN.ico).forEach(k=>$(k).addEventListener('click',()=>$(MN.ico[k]).click()));
/* البحث العام: أيقونة تفتح الحقل وتغلقه عند الفراغ */
$('gsBtn').addEventListener('click',()=>{const o=document.body.classList.toggle('gsOpen');if(o)setTimeout(()=>$('gs').focus(),30)});
$('gs').addEventListener('blur',()=>setTimeout(()=>{if(!$('gs').value.trim()&&!$('gsBox').matches(':hover'))document.body.classList.remove('gsOpen')},250));
{const _ss=sideSync;sideSync=function(){_ss.apply(this,arguments);try{mnSync()}catch(e){}}}
try{mnSync()}catch(e){}
