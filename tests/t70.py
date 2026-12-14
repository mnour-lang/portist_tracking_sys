# تصفير البيانات: يمسح الخادم والجهاز، فلا تعود الأرقام بعد إعادة التحميل
from playwright.sync_api import sync_playwright
BASE='http://localhost:8790'
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();ctx=b.new_context(viewport={'width':1300,'height':1000});A=ctx.new_page();errs=[];A.on('pageerror',lambda e:errs.append(str(e)))
    A.goto(BASE);A.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    A.fill('#lgName','م');A.fill('#lgUser','admin@portist.com');A.fill('#lgPass','secret1');A.fill('#lgPass2','secret1');A.fill('#lgKey','k');A.click('#lgGo')
    A.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);A.wait_for_timeout(1500);A.on('dialog',lambda d:d.accept())
    A.evaluate("(async()=>{const D=CU.get();D.c1={id:'c1',name:'شركة النور',code:'NR-01',aliases:[]};CU.set(D);refCust();const S=SHS.get();S['SH-R1']={code:'SH-R1',st:'ld',cons:[],hist:[],costs:[],cur:'$',ts:Date.now()};SHS.set(S);await shCloud('SH-R1',S['SH-R1'],true)})()");A.wait_for_timeout(1500)
    n=lambda:A.evaluate("(async()=>{const j=await api('shlist',{});return (j.items||j.ships||[]).length})()")
    ok('server has a shipment before reset',n()>=1)
    A.evaluate("rzInfo();$('rzWord').value='تصفير';$('rzWord').dispatchEvent(new Event('input'))")
    A.evaluate("$('rzGo').click()");A.wait_for_timeout(200);A.evaluate("$('rzGo').click()")
    A.wait_for_timeout(2800);A.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);A.wait_for_timeout(2000)
    ok('after reload no local customers or shipments',A.evaluate("Object.keys(CU.get()).length+Object.keys(SHS.get()).length")==0)
    ok('server shipments are gone too (numbers do not come back)',n()==0)
    ok('no js errors',not errs)
    b.close()
