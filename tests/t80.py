# طلب القراءة يُعاد تلقائياً، ورسالة الفشل تذكر السبب
from playwright.sync_api import sync_playwright
BASE='http://localhost:8790'
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();errs=[]
    pg=b.new_context(viewport={'width':1400,'height':900},service_workers='block').new_page();pg.on('pageerror',lambda e:errs.append(str(e)));pg.on('dialog',lambda d:d.accept())
    pg.goto(BASE);pg.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    pg.fill('#lgName','نور');pg.fill('#lgPass2','secret1');pg.fill('#lgKey','k');pg.fill('#lgUser','admin@portist.com');pg.fill('#lgPass','secret1');pg.click('#lgGo')
    pg.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);pg.wait_for_timeout(2000)
    n={'c':0,'fail':1}
    def h(route):
        if '"a":"list"' in (route.request.post_data or ''):
            n['c']+=1
            if n['c']<=n['fail']:return route.fulfill(status=504,body='<html>timeout</html>')
        route.continue_()
    pg.route('**/api',h)
    r=pg.evaluate("async()=>(await api('list')).items.length")
    ok('one failure is retried silently',r==0 and n['c']==2)
    n.update(c=0,fail=99)
    e=pg.evaluate("async()=>{try{await api('list');return ''}catch(e){return e.message+'|'+e.net}}")
    ok('gives up after 3 tries with status',e=='HTTP 504|true' and n['c']==3)
    pg.evaluate("loadAll()");pg.wait_for_timeout(6500)
    ok('toast shows the reason','HTTP 504' in pg.locator('body').inner_text())
    ok('no page errors',not errs)
    if errs:print(errs[:3])
    b.close()
