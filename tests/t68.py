# أكواد العملاء والحمولات: كود العميل إلزامي، وكود الحمولة = كود العميل-رقم تسلسلي لكل عميل
import os;APP='file://'+os.environ.get('PST_HTML',os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','portist_invoice.html'))
from playwright.sync_api import sync_playwright
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();ctx=b.new_context(viewport={'width':1100,'height':900});pg=ctx.new_page();errs=[];pg.on('pageerror',lambda e:errs.append(str(e)))
    dlg={'ans':False,'n':0}
    def hd(d):
        dlg['n']+=1;(d.accept() if dlg['ans'] else d.dismiss())
    pg.on('dialog',hd)
    pg.goto(APP);pg.wait_for_timeout(400)
    pg.fill('#lgName','م');pg.fill('#lgUser','admin');pg.fill('#lgPass','secret1');pg.fill('#lgPass2','secret1');pg.click('#lgGo');pg.wait_for_timeout(800)
    pg.evaluate("""(()=>{const D=CU.get();D.c1={id:'c1',name:'شركة النور',code:'NR-01',aliases:[]};D.c2={id:'c2',name:'مؤسسة بلا كود',aliases:[]};CU.set(D);refCust()})()""")
    # --- helper to fill and save a warehouse record
    def rec(cust,**kw):
        pg.evaluate("location.hash='#/warehouse'");pg.wait_for_timeout(250);pg.click('[data-wf=new]');pg.wait_for_timeout(200)
        pg.fill('[data-k=cu]',cust);pg.dispatch_event('[data-k=cu]','change');pg.wait_for_timeout(300)
        return pg.input_value('[data-k=code]')
    def fillsave():
        pg.fill('[data-k=rcN]','مستلم');pg.fill('[data-li="0"][data-lk="n"]','5');pg.fill('[data-li="0"][data-lk="l"]','50') if pg.locator('[data-li="0"][data-lk="l"]').count() else None
        pg.evaluate("WH.ed.lines[0].n='5';WH.ed.lines[0].l='50';WH.ed.lines[0].w='40';WH.ed.lines[0].h='30';WH.ed.lines[0].u='كرتون';")
        pg.click('[data-wf=save]');pg.wait_for_timeout(400)
    c1=rec('شركة النور')
    ok('first consignment of the customer: NR-01-001',c1=='NR-01-001')
    fillsave()
    ok('record saved',pg.evaluate("Object.keys(WHS()).length")==1 and pg.evaluate("Object.values(WHS())[0].code")=='NR-01-001')
    c2=rec('شركة النور')
    ok('second consignment of the same customer: NR-01-002 (customer code repeats, consignment code does not)',c2=='NR-01-002')
    fillsave()
    ok('two records, unique codes',pg.evaluate("new Set(Object.values(WHS()).map(r=>r.code)).size")==2)
    # manual code (matching a pre-printed label) is respected and not overwritten by the generator
    rec('شركة النور')
    pg.fill('[data-k=code]','PRINTED-77');pg.dispatch_event('[data-k=cu]','change');pg.wait_for_timeout(300)
    ok('a manually typed code is not overwritten',pg.input_value('[data-k=code]')=='PRINTED-77')
    pg.click('[data-wf=back]');pg.wait_for_timeout(200)
    # code is locked after save for non-admins, editable for admin
    pg.evaluate("location.hash='#/warehouse'");pg.wait_for_timeout(250)
    pg.click('.whC >> nth=0');pg.wait_for_timeout(300)
    ok('admin may still edit a saved code',pg.get_attribute('[data-k=code]','readonly') is None)
    pg.evaluate("ME.admin=false;ME.perms=(ME.perms||[]).concat(['wh']);whDraw()");pg.wait_for_timeout(200)
    ok('non-admin: saved code is read-only',pg.get_attribute('[data-k=code]','readonly') is not None)
    pg.evaluate("ME.admin=true;WH.ed=null;whDraw()")
    # customer without a code
    rec('مؤسسة بلا كود')
    ok('customer without a code shows "no code" and a set-code button',pg.locator('.whCk.no').count()==1 and pg.locator('[data-wf=nc]').count()==1)
    ok('no consignment code is generated for a codeless customer',pg.input_value('[data-k=code]')=='')
    pg.click('[data-wf=nc]');pg.wait_for_timeout(150)
    ok('set-code panel suggests an automatic customer code',pg.input_value('[data-nc=code]')=='NR-02')
    pg.fill('[data-nc=code]','NR-01');pg.click('[data-wf=ncs]');pg.wait_for_timeout(250)
    ok('duplicate customer code refused',pg.is_visible('#whNcE'))
    pg.fill('[data-nc=code]','BK-05');pg.click('[data-wf=ncs]');pg.wait_for_timeout(500)
    ok('code assigned to the existing customer and the consignment code follows it',pg.evaluate("findCust('مؤسسة بلا كود').code")=='BK-05' and pg.input_value('[data-k=code]')=='BK-05-001')
    # customers screen
    pg.evaluate("(()=>{const D=CU.get();D.c9={id:'c9',name:'عميل قديم',aliases:[],ts:1};D.c8={id:'c8',name:'عميل آخر قديم',aliases:[],ts:2};CU.set(D);refCust()})()")
    pg.evaluate("location.hash='#/customers'");pg.wait_for_timeout(350)
    ok('customers page warns about customers without a code',pg.locator('#cGenCodes').count()==1)
    pg.click('#cGenCodes');pg.wait_for_timeout(300)
    ok('bulk generation gives each a unique C-000N code',pg.evaluate("(()=>{const a=Object.values(CU.get()).map(c=>c.code);return a.every(Boolean)&&new Set(a).size===a.length&&CU.get().c9.code==='C-0001'&&CU.get().c8.code==='C-0002'})()"))
    ok('banner disappears afterwards',pg.locator('#cGenCodes').count()==0)
    # customer form: code required with suggestion
    pg.evaluate("cEdit('')");pg.wait_for_timeout(100)
    ok('new customer form suggests the next code',pg.input_value('#cf_code')=='NR-02')
    pg.fill('#cf_name','عميل جديد كلياً');pg.fill('#cf_code','');pg.evaluate("cSaveForm()");pg.wait_for_timeout(150)
    ok('saving a customer without a code is refused',pg.evaluate("!findCust('عميل جديد كلياً')"))
    # auto-created customers (from documents) get a code
    pg.evaluate("ensureCust('عميل من فاتورة','0999','')")
    ok('customer auto-created from a document gets an automatic code',pg.evaluate("findCust('عميل من فاتورة').code")=='NR-02')
    # code of an existing customer must not merge silently
    dlg['ans']=False;dlg['n']=0
    pg.evaluate("ensureCust('اسم مختلف','','NR-01')")
    ok('same code, different name: asks first; declined => separate customer with its own code',dlg['n']==1 and pg.evaluate("(()=>{const c=findCust('اسم مختلف');return !!c&&c.code!=='NR-01'&&(CU.get().c1.aliases||[]).length===0})()"))
    dlg['ans']=True
    pg.evaluate("ensureCust('اسم آخر','','NR-01')")
    ok('same code, different name, confirmed => added as an alias',pg.evaluate("(CU.get().c1.aliases||[]).includes('اسم آخر')"))
    # a different code typed for a customer that already has one is reported, not silently ignored
    pg.evaluate("ensureCust('شركة النور','','ZZ-9')")
    ok('conflicting code is not applied',pg.evaluate("CU.get().c1.code")=='NR-01')
    # next code continues the sequence of the most recently added customer
    r=pg.evaluate("""(()=>{const D={};const mk=(t,code)=>{const id='c'+t.toString(36)+'abc';D[id]={id,name:'x'+t,code,phone:''}};mk(1700000000000,'ZQ-0099');mk(1700000500000,'ZQ-0105');mk(1700000900000,'PT007');CU.set(D);const a=custCodeNext();mk(1700001000000,a);CU.set(D);return [a,custCodeNext()]})()""")
    ok('next code continues last added customer prefix/width',r==['PT008','PT009'])
    ok('no js errors',not errs)
    b.close()
