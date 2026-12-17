# التعليقات والمهام: صفحة المهام، التعليقات على السجلات، الإشارات، ولا شيء منها لحساب العميل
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
    A=b.new_context(viewport={'width':1300,'height':1000}).new_page();A.on('pageerror',lambda e:errs.append(str(e)));A.on('dialog',lambda d:d.accept())
    login(A,'admin@portist.com','secret1',True)
    A.evaluate("""(async()=>{const D=CU.get();D.c1={id:'c1',name:'شركة الأمل',code:'AM-01',aliases:[]};CU.set(D);refCust();
      await api('usave',{user:(()=>{const salt=newSalt();return {id:'e2',name:'زميل',user:'emp2',salt:salt,hash:pwHash(salt,'secret2'),perms:['cm','tk'],active:true,ts:Date.now()}})()})})()""");A.wait_for_timeout(1200)
    ok('sidebar tasks entry visible for staff',A.is_visible('#sd_k'))
    A.click('#sd_k');A.wait_for_timeout(700)
    ok('tasks page opens',A.is_visible('#tkPage') and A.evaluate("S.mode")=='k')
    A.click('#tkNew');A.wait_for_timeout(500)
    A.fill('#tk_t','متابعة تخليص الشحنة');A.fill('#tk_d','2020-01-01');A.click('#tkSave');A.wait_for_timeout(1000)
    ok('task created and listed as overdue',A.locator('.tkC').count()==1 and A.locator('.tkC.d-over').count()==1)
    A.click('[data-tkdone]');A.wait_for_timeout(900)
    ok('task completed from the checkbox',A.locator('.tkC.dn').count()==1)
    ok('team and rules tabs for managers',A.locator('[data-cot=team]').count()==1 and A.locator('[data-cot=rules]').count()==1)
    A.click('[data-cot=rules]');A.wait_for_timeout(700)
    ok('rules page shows four rules, all off',A.locator('[data-ron]').count()==4 and A.locator('[data-ron]:checked').count()==0)
    # تعليقات على عميل
    A.evaluate("location.hash='#/customers'");A.wait_for_timeout(300);A.evaluate("cEdit('c1')");A.wait_for_timeout(300)
    A.click('#cf_co');A.wait_for_timeout(600)
    ok('comment panel opens for a customer',A.is_visible('#mCo'))
    A.fill('#coTxt','ملاحظة أولى للفريق');A.click('#coSend');A.wait_for_timeout(700)
    ok('comment posted and shown',A.locator('.coM').count()==1 and 'ملاحظة أولى' in A.inner_text('#coMsgs'))
    A.select_option('#coMen',label='زميل');A.fill('#coTxt',A.input_value('#coTxt')+' انتبه');A.click('#coSend');A.wait_for_timeout(700)
    ok('mention inserted and comment saved',A.locator('.coM').count()==2 and '@زميل' in A.inner_text('#coMsgs'))
    A.click('[data-coe]>>nth=0');A.fill('#coTxt','ملاحظة معدلة');A.click('#coSend');A.wait_for_timeout(700)
    ok('comment edited within the window',('ملاحظة معدلة' in A.inner_text('#coMsgs')) and 'معدّل' in A.inner_text('#coMsgs'))
    A.click('#coNewTask');A.wait_for_timeout(400);ok('new task from the panel is linked to the record',A.evaluate("CO.ed.rt==='customer'&&CO.ed.rid==='c1'"))
    A.fill('#tk_t','اتصال بالعميل');A.click('#tkSave');A.wait_for_timeout(800)
    ok('record shows its tasks',A.locator('#coTasksL .coT').count()==1)
    # الزميل المُشار إليه
    E=b.new_context(viewport={'width':1300,'height':1000}).new_page();E.on('pageerror',lambda e:errs.append(str(e)));E.on('dialog',lambda d:d.accept())
    login(E,'emp2','secret2')
    E.evaluate("coPoll()");E.wait_for_timeout(800)
    ok('colleague sees a badge for the mention',E.evaluate("CO.box.men>=1")and E.is_visible('#kBadge'))
    ok('colleague without tkm has no team/rules tab',(E.click('#sd_k') or True) and E.wait_for_timeout(600) is None and E.locator('[data-cot=team]').count()==0)
    # حساب العميل لا يرى شيئاً
    A.evaluate("""(async()=>{await api('usave',{user:(()=>{const salt=newSalt();return {id:'cu1',name:'عميل',user:'cust1',salt:salt,hash:pwHash(salt,'secret3'),role:'cust',custIds:['c1'],fin:true,active:true,perms:[],ts:Date.now()}})()})})()""");A.wait_for_timeout(1000)
    A.evaluate("syncUsers()");A.wait_for_timeout(1000);A.evaluate("$('bUsers').click()");A.wait_for_timeout(500)
    ok('users page: staff tab lists staff only',A.locator('#uList [data-ue]').count()>=2 and 'عميل' not in A.inner_text('#uList').replace('حسابات العملاء',''))
    A.click('[data-ut=c]');A.wait_for_timeout(300)
    ok('customer accounts tab lists only the customer account',A.locator('#uList [data-ue]').count()==1 and 'cust1' in A.inner_text('#uList'))
    C=b.new_context(viewport={'width':900,'height':900}).new_page();C.on('pageerror',lambda e:errs.append(str(e)));C.on('dialog',lambda d:d.accept())
    login(C,'cust1','secret3')
    ok('customer account: no tasks entry, no comment buttons',not C.is_visible('#sd_k') and not C.is_visible('#sh_co') and not C.is_visible('#cf_co'))
    ok('customer account: server refuses comments and tasks',C.evaluate("(async()=>{let n=0;for(const a of ['cmlist','tklist','inbox']){try{await api(a,{rt:'customer',rid:'c1',scope:'mine'})}catch(e){n++}}return n})()")==3)
    ok('no js errors',not errs)
    b.close()
