# كاميرا داخل الصفحة (بدون مغادرة الصفحة) + استعادة الجلسة بعد عودة الكاميرا الخارجية
from playwright.sync_api import sync_playwright
BASE='http://localhost:8790'
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch(args=['--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream']);ctx=b.new_context(viewport={'width':420,'height':900},permissions=['camera']);A=ctx.new_page();errs=[];A.on('pageerror',lambda e:errs.append(str(e)))
    A.goto(BASE);A.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    A.fill('#lgName','م');A.fill('#lgUser','admin@portist.com');A.fill('#lgPass','secret1');A.fill('#lgPass2','secret1');A.fill('#lgKey','k');A.click('#lgGo')
    A.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);A.wait_for_timeout(1500);A.on('dialog',lambda d:d.accept())
    A.evaluate("(()=>{location.hash='#/warehouse';return 1})()");A.wait_for_timeout(1000)
    A.evaluate("(async()=>{await whOpen()})()");A.wait_for_timeout(500)
    A.click('[data-wf=new]');A.wait_for_timeout(300)
    A.click('[data-wf=cam]');A.wait_for_timeout(1500)
    ok('in-page camera modal opens with a live stream',A.evaluate("$('mWcam').classList.contains('on')&&!!$('wcVid').srcObject"))
    A.click('#wcSnap');A.wait_for_timeout(1200)
    ok('capturing closes the modal and keeps the photo pending',not A.evaluate("$('mWcam').classList.contains('on')") and A.locator('#whPh .ph.pd').count()==1)
    ok('camera stream is stopped',A.evaluate("WCS===null"))
    # عودة الكاميرا الخارجية: الجلسة تضيع (تبويب جديد) لكن الإشارة تستعيدها
    A.evaluate("(()=>{whCamFallback;localStorage.setItem('pst_camret',JSON.stringify({id:ME.id,t:Date.now()}));sessionStorage.removeItem('pst_sess');return 1})()")
    A.reload();A.wait_for_timeout(3000)
    ok('session restored after external camera return (no login page)',A.evaluate("!!ME")==True)
    ok('flag is single-use',A.evaluate("localStorage.getItem('pst_camret')")is None)
    ok('no page errors',not errs)
    b.close()
