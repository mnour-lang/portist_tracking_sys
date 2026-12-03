# تقرير تسليم الشحنة: المالية (المتبقي بالمبلغ فقط، وإلا «مدفوعة») وتنسيق الطباعة/PDF
import os,subprocess;APP='file://'+os.environ.get('PST_HTML',os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','portist_invoice.html'))
from playwright.sync_api import sync_playwright
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();pg=b.new_context(viewport={'width':1200,'height':900}).new_page();errs=[];pg.on('pageerror',lambda e:errs.append(str(e)))
    pg.goto(APP);pg.wait_for_timeout(400)
    pg.fill('#lgName','م');pg.fill('#lgUser','admin');pg.fill('#lgPass','secret1');pg.fill('#lgPass2','secret1');pg.click('#lgGo');pg.wait_for_timeout(800)
    pg.evaluate("""(()=>{
      const W=WHS();W.w1={id:'w1',code:'WH-1',cu:'أ',pr:'1000',pcu:'$',pd:'400',lines:[]};W.w2={id:'w2',code:'WH-2',cu:'ب',pr:'500',pcu:'$',pd:'500',lines:[]};LS.set(WH_K,W);
      const C=(id,cu,city,x)=>Object.assign({id:id,cust:cu,goods:'بضاعة',pk:'5',cbm:'1',kg:'20',rcN:'مستلم '+cu,rcP:'555',rcC:city,rcA:'عنوان',dl:[]},x||{});
      const D=SHS.get();D['SH-F']={code:'SH-F',st:'ar',cons:[C('a','عميل1','دمشق',{wid:'w1'}),C('b','عميل2','دمشق',{wid:'w2'}),C('c','عميل3','حلب'),C('d','عميل4','حلب')],hist:[],costs:[],cur:'$',ts:Date.now(),ver:1};SHS.set(D);
      window.consBal=function(h,c){return c.id==='a'?{n:1,dr:0,M:{'$':100}}:c.id==='c'?{n:1,dr:0,M:{'$':250}}:c.id==='d'?{n:1,dr:0,M:{'$':0}}:{n:0,dr:0,M:{}}};
      window.shBalDue=function(h){return [['$',250]]};
      setMode('h');shEdit('SH-F');return 1})()""");pg.wait_for_timeout(300)
    pg.click('#sh_rep');pg.wait_for_timeout(500)
    t=pg.inner_text('#spaper')
    ok('warehouse sale remainder shown as amount (1000-400=600)','600' in t)
    ok('fully paid goods shown as paid','مدفوعة' in t or 'Paid' in t)
    ok('invoice remainder shown as amount (250)','250' in t)
    ok('paid amounts are not printed (no 1000 / 500 / 400)',not any(w in t for w in ['1000','1,000','400']))
    ok('two-source consignments are labelled',pg.locator('.fin small').count()>=2)
    ok('shipment strip shows total due',pg.locator('.fin-strip.due').count()==1 and '850' in pg.inner_text('.fin-strip'))
    ok('footer no longer claims "no financial data"','بيانات مالية' not in t and 'financial data' not in t)
    # بلا صلاحية bal: الحالة فقط دون أرقام
    pg.evaluate("(()=>{window.__me={a:ME.admin,p:ME.perms};ME.admin=false;ME.perms=['ship','deliver'];sDraw();return 1})()");pg.wait_for_timeout(300)
    t2=pg.inner_text('#spaper')
    ok('without the balance permission: status only, no figures',('غير مسدّد' in t2 or 'Unsettled' in t2 or 'Outstanding' in t2) and '600' not in t2 and '250' not in t2 and '850' not in t2)
    pg.evaluate("(()=>{ME.admin=window.__me.a;ME.perms=window.__me.p;sDraw();return 1})()");pg.wait_for_timeout(300)
    # كل شيء مدفوع -> «مدفوعة» فقط
    pg.evaluate("(()=>{window.consBal=function(h,c){return {n:1,dr:0,M:{}}};window.shBalDue=function(h){return []};const W=WHS();W.w1.pd='1000';LS.set(WH_K,W);sDraw();return 1})()");pg.wait_for_timeout(300)
    ok('all settled -> strip says paid only',pg.locator('.fin-strip.ok').count()==1 and '$' not in pg.inner_text('.fin-strip'))
    # PDF: لا فيض أفقي ولا أعمدة مقصوصة
    pg.emulate_media(media='print');pg.wait_for_timeout(200)
    ok('print: tables fit the page width',pg.evaluate("[...document.querySelectorAll('#spaper .ops-tb')].every(t=>t.getBoundingClientRect().right<=document.querySelector('#spaper').getBoundingClientRect().right+1)"))
    ok('no page errors',not errs)
    b.close()
