# المستودع: إضافة العميل غير المسجّل إلى قائمة العملاء من نفس صفحة استلام الحمولة
import os;APP='file://'+os.environ.get('PST_HTML',os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','portist_invoice.html'))
from playwright.sync_api import sync_playwright
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();ctx=b.new_context(viewport={'width':390,'height':844},is_mobile=True,has_touch=True);pg=ctx.new_page();errs=[];pg.on('pageerror',lambda e:errs.append(str(e)));pg.on('dialog',lambda d:d.accept())
    pg.goto(APP);pg.wait_for_timeout(400)
    pg.fill('#lgName','م');pg.fill('#lgUser','admin');pg.fill('#lgPass','secret1');pg.fill('#lgPass2','secret1');pg.click('#lgGo');pg.wait_for_timeout(800)
    pg.evaluate("""(()=>{const D=CU.get();D.c1={id:'c1',name:'شركة النور',code:'NR-01',phone:'0111',addr:'دمشق',aliases:[]};CU.set(D);refCust()})()""")
    pg.evaluate("location.hash='#/warehouse'");pg.wait_for_timeout(400)
    pg.click('[data-wf=new]');pg.wait_for_timeout(300)
    ok('no add button while the field is empty',pg.locator('[data-wf=nc]').count()==0)
    pg.fill('#wh [data-k=cu]','شركة الأمل الجديدة');pg.wait_for_timeout(200)
    ok('unregistered name shows the add-to-customers button',pg.locator('[data-wf=nc]').count()==1)
    pg.fill('#wh [data-k=snP]','0933 123');pg.fill('#wh [data-k=snA]','حلب')
    pg.click('[data-wf=nc]');pg.wait_for_timeout(200)
    ok('panel opens prefilled with name, phone, address',pg.input_value('[data-nc=n]')=='شركة الأمل الجديدة' and pg.input_value('[data-nc=ph]')=='0933 123' and pg.input_value('[data-nc=ad]')=='حلب')
    pg.fill('[data-nc=code]','NR-01');pg.click('[data-wf=ncs]');pg.wait_for_timeout(200)
    ok('duplicate customer code is refused with a message',pg.is_visible('#whNcE') and len(pg.evaluate("Object.keys(CU.get())"))==1)
    pg.fill('[data-nc=code]','AM-02');pg.click('[data-wf=ncs]');pg.wait_for_timeout(400)
    ok('customer is created with the entered details',pg.evaluate("(()=>{const c=findCust('شركة الأمل الجديدة');return !!c&&c.code==='AM-02'&&c.phone==='0933 123'&&c.addr==='حلب'})()"))
    ok('new customer is selected on the record and the chip turns registered',pg.evaluate("WH.ed.cu")=='شركة الأمل الجديدة' and pg.evaluate("WH.ed.cc")=='AM-02' and pg.locator('.whCk.ok').count()==1 and pg.locator('[data-wf=nc]').count()==0)
    ok('panel closed',pg.locator('.whNc').count()==0)
    # existing name typed in the panel -> reuse, no duplicate
    pg.fill('#wh [data-k=cu]','عميل ثالث');pg.wait_for_timeout(1500);pg.click('[data-wf=nc]');pg.fill('[data-nc=n]','شركة النور');pg.click('[data-wf=ncs]');pg.wait_for_timeout(300)
    ok('an existing name is reused, not duplicated',len(pg.evaluate("Object.keys(CU.get())"))==2 and pg.evaluate("WH.ed.ci")=='c1')
    # saving with an unregistered name opens the panel instead of a dead-end error
    pg.fill('#wh [data-k=cu]','عميل رابع');pg.wait_for_timeout(150)
    pg.fill('#wh [data-k=code]','W-1') if pg.locator('#wh [data-k=code]').count() else None
    pg.click('[data-wf=save]');pg.wait_for_timeout(400)
    ok('saving with an unregistered customer opens the add panel',pg.locator('.whNc').count()==1)
    ok('no js errors',not errs)
    b.close()
