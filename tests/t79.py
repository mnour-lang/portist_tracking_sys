# تثبيت ربط الفواتير بالحمولات يبقى بعد المزامنة
from playwright.sync_api import sync_playwright
BASE='http://localhost:8790'
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();errs=[]
    pg=b.new_context(viewport={'width':1400,'height':900}).new_page();pg.on('pageerror',lambda e:errs.append(str(e)));pg.on('dialog',lambda d:d.accept())
    pg.goto(BASE);pg.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    pg.fill('#lgName','نور');pg.fill('#lgPass2','secret1');pg.fill('#lgKey','k');pg.fill('#lgUser','admin@portist.com');pg.fill('#lgPass','secret1');pg.click('#lgGo')
    pg.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);pg.wait_for_timeout(1500)
    pg.evaluate("api('shsave',{code:'SH-7901',isNew:true,d:{code:'SH-7901',st:'ar',mode:'land',from:'A',to:'B',cons:[{id:'k1',cust:'زبون الربط',goods:'g',pk:'10',dl:[{no:'DL-1',pk:10,date:'2026-12-01'}]}],hist:[],costs:[],ver:0,cur:'$',freight:'100'}})")
    pg.evaluate("api('save',{code:'INV-7901',isNew:true,d:{code:'INV-7901',no:'INV-7901',rcv:'زبون الربط',t:100,pd:0,cur:'$',st:'sent',date:'2026-12-01',ship:'SH-7901',rows:[],cols:[]}})")
    pg.reload();pg.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);pg.wait_for_timeout(2000)
    pg.evaluate("location.hash='#/costs'");pg.wait_for_timeout(2500)
    ok('name-only link is offered',pg.locator('#cc [data-lk=fix]').count()==1)
    pg.click('#cc [data-lk=fix]');pg.wait_for_timeout(3000)
    ok('button gone after fixing',pg.locator('#cc [data-lk=fix]').count()==0)
    ok('server list returns consignment id',pg.evaluate("async()=>(await api('list')).items.find(x=>x.code==='INV-7901').cons")=='k1')
    pg.reload();pg.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);pg.wait_for_timeout(2500)
    pg.evaluate("loadAll()");pg.evaluate("location.hash='#/costs'");pg.wait_for_timeout(2500)
    ok('stays fixed after reload',pg.locator('#cc [data-lk=fix]').count()==0 and pg.evaluate("lkReview().A.length")==0)
    pg.evaluate("location.hash='#/shipments'");pg.wait_for_timeout(1200)
    pg.evaluate("shEdit('SH-7901')");pg.wait_for_timeout(1000)
    ok('no page errors',not errs)
    if errs:print(errs[:3])
    b.close()
