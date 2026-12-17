# دليل العملاء يتزامن بين الأجهزة (وإصلاح العالق محلياً) + قسم «يحتاج إجراء» مغلق افتراضياً
from playwright.sync_api import sync_playwright
BASE='http://localhost:8790'
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
def login(pg,user,pw,setup=False):
    pg.goto(BASE);pg.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    if setup:
        pg.fill('#lgName','نور');pg.fill('#lgPass2',pw);pg.fill('#lgKey','k')
    pg.fill('#lgUser',user);pg.fill('#lgPass',pw);pg.click('#lgGo');pg.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);pg.wait_for_timeout(1500)
with sync_playwright() as p:
    b=p.chromium.launch();errs=[]
    mk=lambda:b.new_context(viewport={'width':1300,'height':950}).new_page()
    A=mk();A.on('pageerror',lambda e:errs.append(str(e)));A.on('dialog',lambda d:d.accept())
    login(A,'admin@portist.com','secret1',True)
    A.evaluate("""(async()=>{const salt=newSalt();await api('usave',{user:{id:'e2',name:'موظف',user:'emp2',salt,hash:pwHash(salt,'secret2'),perms:['cust','inv'],active:true,ts:Date.now()}})})()""");A.wait_for_timeout(1200)
    B=mk();B.on('pageerror',lambda e:errs.append(str(e)));B.on('dialog',lambda d:d.accept())
    login(B,'emp2','secret2')
    B.evaluate("cOpen()");B.wait_for_timeout(500);B.click('#cNew') if B.locator('#cNew').count() else B.evaluate("cEdit('')")
    B.wait_for_timeout(300);B.fill('#cf_name','عميل من الموظف');B.fill('#cf_code','EM-01');B.click('#cf_save');B.wait_for_timeout(1500)
    A.wait_for_function("Object.values(CU.get()).some(c=>c.name==='عميل من الموظف')",timeout=15000)
    ok('customer added on one device appears on the other',True)
    # عميل عالق محلياً (لم يدخل الطابور) يُرفع بالمطابقة، والقديم لا يُرفع
    B.evaluate("""(()=>{const D=CU.get();D.zz={id:'zz',name:'عميل عالق',code:'ZZ-1',aliases:[],ts:Date.now()};D.old={id:'old',name:'عميل قديم جداً',code:'OL-1',aliases:[],ts:Date.parse('2020-01-01')};localStorage.setItem('pst_cust',JSON.stringify(D))})()""")
    B.evaluate("kvReconcile()");B.wait_for_timeout(2500)
    srv=B.evaluate("(async()=>(await api('kvget',{since:0,keys:['pst_cust']})).items.map(x=>x.id+(x.del?'-del':'')))()")
    ok('stranded recent customer is uploaded; very old local-only one is not',('zz' in srv) and ('old' not in srv))
    A.wait_for_function("!!CU.get().zz",timeout=15000);ok('uploaded customer reaches the other device',True)
    ok('kvget can filter by key',B.evaluate("(async()=>(await api('kvget',{since:0,keys:['pst_cust']})).items.every(x=>x.k==='pst_cust'))()"))
    # قسم يحتاج إجراء
    A.evaluate("api('shsave',{code:'SH-T1',isNew:true,d:{code:'SH-T1',st:'ar',cons:[{id:'a',cust:'عميل',goods:'g',pk:'1'}],hist:[],costs:[],ver:0,cur:'$'}})");A.wait_for_timeout(1200);A.evaluate("setMode('d')");A.wait_for_timeout(600);A.evaluate("dashLoad()");A.wait_for_timeout(1500)
    ok('dashboard: action section exists and is closed by default',A.locator('details[data-todo=d]').count()==1 and not A.evaluate("document.querySelector('details[data-todo=d]').open"))
    A.evaluate("document.querySelector('details[data-todo=d]').open=true");A.wait_for_timeout(300)
    A.evaluate("liveView()");A.wait_for_timeout(1200)
    ok('dashboard: stays open across refresh once the user opens it',A.evaluate("document.querySelector('details[data-todo=d]').open"))
    ok('dashboard: receive-cargo quick button exists',A.locator('[data-qa="#/wh-new"]').count()==1)
    A.click('[data-qa="#/wh-new"]');A.wait_for_timeout(1500)
    ok('quick button opens a new warehouse receipt form',A.locator('#wh [data-k=code]').count()==1 and 'استلام' in A.locator('#wh h2').first.inner_text())
    A.evaluate("location.hash='#/dashboard'");A.wait_for_timeout(600)
    A.evaluate("shOpen()");A.wait_for_timeout(1000)
    ok('shipments page: action section closed again after changing page',A.locator('details[data-todo=sh]').count()==1 and not A.evaluate("document.querySelector('details[data-todo=sh]').open"))
    ok('no js errors',not errs)
    b.close()
