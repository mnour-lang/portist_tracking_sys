/* ===== تكاليف على فاتورة بحد ذاتها (بدون شحنة) =====
   تُخزَّن كسجلات مستقلة في مفتاح KV مشترك pst_icost (id → سجل) فلا تتعارض مع تعديل الفاتورة نفسها ولا مع الشحنات.
   تظهر في سجل التكاليف والموردين والدفعات كأي تكلفة، وفي الربحية ضمن جدول «فواتير بدون شحنة». */
const IC_K='pst_icost';
const icMap=()=>LS.get(IC_K,{});
function icInvCur(code){const d=shAI()[code]||lsInv()[code];return d?(d.cur||'$'):'$'}
function icLinked(){const s={};Object.values(SHS.get()).forEach(h=>(h.cons||[]).forEach(c=>consInvs(h,c).forEach(d=>{s[d.code]=1})));return s}
function icPick(){const AI=shAI(),L=icLinked();return Object.keys(AI).filter(c=>{const d=AI[c];if(!d||isNote(d))return false;const st=d.st||'draft';return st!=='draft'&&st!=='void'&&!L[c]}).sort().reverse()}
async function ccPatch(code,mut){if(String(code).slice(0,4)!=='inv:')return shPatch(code,mut);
  const inv=code.slice(4),M=Object.assign({},icMap()),d={costs:Object.values(M).filter(x=>x&&x.inv===inv).map(x=>JSON.parse(JSON.stringify(x)))};
  if(mut(d)===false)return false;const keep={};
  d.costs.forEach(x=>{x.inv=inv;keep[x.id]=x;M[x.id]=x});Object.keys(M).forEach(id=>{if(M[id]&&M[id].inv===inv&&!keep[id])delete M[id]});
  return !!LS.set(IC_K,M)}
function ccBase(){return $('cc_tg').value==='i'?icInvCur($('cc_inv').value.trim()):((SHS.get()[$('cc_ship').value]||{}).cur||'$')}
function icTgUI(){const i=$('cc_tg').value==='i',ed=CCS.ed&&CCS.ed.id;
  $('cc_ship').parentNode.style.display=i?'none':'';$('cc_invw').style.display=i?'':'none';
  $('cc_cidC').parentNode.style.display=i?'none':'';$('cc_rb').closest('.ccm-pay').style.display=i?'none':'';if(i)$('cc_rb').checked=false;ccRbUI();
  $('cc_tgw').style.display=ed?'none':'';$('cc_inv').disabled=!!ed;
  $('cc_tg').innerHTML=`<option value="s" data-s="${esc(_t("شحنة"))}">${esc(_t("شحنة"))}</option><option value="i" data-s="${esc(_t("فاتورة (بدون شحنة)"))}">${esc(_t("فاتورة (بدون شحنة)"))}</option>`;$('cc_tg').value=i?'i':'s';ccChips('cc_tg');ccFxUI()}
function icModalInit(code,id,x){const i=String(code||'').slice(0,4)==='inv:'||(!id&&code==='@inv');
  $('cc_tg').innerHTML='<option value="s"></option><option value="i"></option>';$('cc_tg').value=i?'i':'s';
  $('ccInvL').innerHTML=icPick().map(c=>{const d=shAI()[c]||{};return `<option value="${esc(c)}">${esc(d.rcv||'')}</option>`}).join('');
  $('cc_inv').value=i&&String(code).slice(0,4)==='inv:'?code.slice(4):'';
  if(i&&!x)$('cc_cur').value=icInvCur($('cc_inv').value.trim());icTgUI()}
$('mCost').addEventListener('click',e=>{const b=e.target.closest('#cc_tgC button');if(!b)return;e.stopPropagation();$('cc_tg').value=b.dataset.v;$('cc_cur').value=ccBase();icTgUI()},true);
$('cc_inv').addEventListener('input',()=>{const c=$('cc_inv').value.trim();if(icPick().includes(c)){$('cc_cur').value=icInvCur(c);ccFxUI()}});
function icProfit(){const cu=CCS.cu,R=dRange(CCS.per),q=nk(CCS.q),AI=shAI(),cash=revPol()==='cash',by={};
  ccLines().filter(x=>x._i&&x._c===cu).forEach(x=>(by[x._i]=by[x._i]||[]).push(x));
  const rows=Object.keys(by).map(code=>{const d=AI[code]||lsInv()[code]||{},L=by[code],E=x=>{const e=ccEq(x);return e==null?0:e},
    cost=r2(L.reduce((a,x)=>a+E(x),0)),miss=L.some(x=>ccEq(x)==null),unp=r2(L.reduce((a,x)=>a+(num(x.amt)?E(x)*cstRem(x)/num(x.amt):0),0)),
    inv=Math.max(num(d.t),0),col=Math.min(Math.max(num(d.pd),0),inv),rev=cash?col:inv;
    return{code:code,d:d,cost:cost,miss:miss,unp:unp,inv:inv,col:col,rev:rev,net:r2(rev-cost)}})
    .filter(r=>(!R.from||dIn(r.d.date,R.from,''))&&(!q||nk(r.code+' '+(r.d.rcv||'')).includes(q))).sort((a,b)=>String(b.code).localeCompare(String(a.code)));
  if(!rows.length)return '';const T={inv:0,col:0,cost:0,net:0,unp:0};rows.forEach(r=>{T.inv+=r.inv;T.col+=r.col;T.cost+=r.cost;T.net+=r.net;T.unp+=r.unp});Object.keys(T).forEach(k=>T[k]=r2(T[k]));
  return `<h3 class="st-h" style="margin:18px 0 8px">${_t("فواتير بدون شحنة — تكاليف مباشرة")}</h3><div class="shScroll"><table class="ccT"><thead><tr><th>${_t("الفاتورة")}</th><th>${_t("العميل")}</th><th class="num">${_t("المفوتر")}</th><th class="num">${_t("المحصَّل")}</th><th class="num">${_t("التكاليف")}</th><th class="num">${_t("صافي الربح")}</th><th class="num">${_t("غير مدفوع للموردين")}</th></tr></thead><tbody>`+rows.map(r=>`<tr><td dir="ltr"><b>${esc(r.code)}</b></td><td>${esc(r.d.rcv||'—')}</td><td class="num">${f(r.inv)}</td><td class="num">${r.col?f(r.col):'—'}</td><td class="num">${f(r.cost)}${r.miss?` <span class="neg" title="${_t("بلا سعر صرف")}">!</span>`:''}</td><td class="num ${r.net<0?'neg':r.net>0?'pos':''}"><b>${f(r.net)}</b></td><td class="num">${r.unp>.004?f(r.unp):'—'}</td></tr>`).join('')+`</tbody><tfoot><tr><td colspan="2">${_t("الإجمالي")}</td><td class="num">${f(T.inv)}</td><td class="num">${f(T.col)}</td><td class="num">${f(T.cost)}</td><td class="num ${T.net<0?'neg':''}">${f(T.net)}</td><td class="num">${f(T.unp)}</td></tr></tfoot></table></div><p class="hint" style="margin-top:8px">${cash?_t("الربح هنا = المحصَّل من الفاتورة − التكاليف المسجلة عليها"):_t("الربح هنا = قيمة الفاتورة − التكاليف المسجلة عليها")} (${esc(cu)}).</p>`}
