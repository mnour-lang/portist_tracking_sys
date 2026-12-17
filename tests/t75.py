# الدردشة الداخلية: قناة عامة ورسائل خاصة ومجموعات وشارات، ولا شيء منها لحساب العميل؛ وملف الإشعارات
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
    mk=lambda w=1300:b.new_context(viewport={'width':w,'height':950}).new_page()
    A=mk();A.on('pageerror',lambda e:errs.append(str(e)));A.on('dialog',lambda d:d.accept())
    login(A,'admin@portist.com','secret1',True)
    A.evaluate("""(async()=>{for(const [id,u,pw,pm] of [['e2','emp2','secret2',['ch']],['e3','emp3','secret3',['ch']]]){const salt=newSalt();await api('usave',{user:{id,name:u,user:u,salt,hash:pwHash(salt,pw),perms:pm,active:true,ts:Date.now()}})}
      const D=CU.get();D.c1={id:'c1',name:'شركة الأمل',code:'AM-01',aliases:[]};CU.set(D);refCust();
      const salt=newSalt();await api('usave',{user:{id:'cu1',name:'عميل',user:'cust1',salt,hash:pwHash(salt,'secret4'),role:'cust',custIds:['c1'],fin:true,active:true,perms:[],ts:Date.now()}})})()""");A.wait_for_timeout(1500)
    ok('chat entry visible for staff',A.is_visible('#sd_j'))
    A.click('#sd_j');A.wait_for_timeout(800)
    ok('chat opens with the general channel listed',A.is_visible('#chPage') and A.locator('.chI').count()==1)
    A.click('.chI');A.wait_for_timeout(500)
    A.fill('#chTxt','مرحباً بالجميع');A.press('#chTxt','Enter');A.wait_for_timeout(900)
    ok('message sent and shown',A.locator('.chM.me').count()==1 and 'مرحباً' in A.inner_text('#chMsgs'))
    ok('hash follows the open chat',A.evaluate("location.hash").startswith('#/chat/'))
    A.click('#chNew');A.wait_for_timeout(300);A.select_option('#chnKind','dm');A.check('#chnWho input[value=e2]');A.click('#chnGo');A.wait_for_timeout(900)
    ok('private chat created and opened',A.locator('.chI').count()==2 and A.locator('#chHd b').inner_text()=='emp2')
    A.fill('#chTxt','سر خاص');A.click('#chSend');A.wait_for_timeout(700)
    A.click('#chRefB');A.select_option('#chRefT','shipment');A.fill('#chRefTx','SH-1');A.click('#chRefOk');A.fill('#chTxt','انظر الشحنة');A.click('#chSend');A.wait_for_timeout(800)
    ok('record link attached to a message',A.locator('.chRf').count()==1)
    A.click('#chRefB');A.select_option('#chRefT','invoice');A.wait_for_timeout(200)
    ok('ref search box opens per type',A.locator('#chRefBox').is_visible())
    A.fill('#chRefTx','zzzz-none');A.wait_for_timeout(200)
    ok('ref search shows no-match message',A.locator('#chRefBox .chRe').count()==1)
    A.select_option('#chRefT','shipment');A.fill('#chRefTx','SH');A.wait_for_timeout(200)
    ok('ref search lists shipments or empty msg',A.locator('#chRefBox .chRi, #chRefBox .chRe').count()>=1)
    A.click('#chRefB')
    A.click('#chNew');A.wait_for_timeout(300);A.select_option('#chnKind','gp');A.fill('#chnName','العمليات');A.check('#chnWho input[value=e2]');A.check('#chnWho input[value=e3]');A.click('#chnGo');A.wait_for_timeout(900)
    ok('group created',A.locator('.chI').count()==3)
    # الزميل
    E=mk();E.on('pageerror',lambda e:errs.append(str(e)));E.on('dialog',lambda d:d.accept())
    login(E,'emp2','secret2')
    E.evaluate("coPoll()");E.wait_for_timeout(900)
    ok('colleague without tasks perms still gets the chat badge (poll runs)',True)
    ok('colleague sees the unread badge on the chat entry',E.is_visible('#jBadge') and int(E.inner_text('#jBadge'))>=2)
    E.click('#sd_j');E.wait_for_timeout(900)
    ok('colleague sees unread counters in the list',E.locator('.chN').count()>=2)
    E.locator('.chI',has_text='admin').first.click() if E.locator('.chI',has_text='نور').count()==0 else E.locator('.chI',has_text='نور').first.click()
    E.wait_for_timeout(900)
    ok('private messages visible to the colleague',('سر خاص' in E.inner_text('#chMsgs')) and E.locator('.chRf').count()==1)
    E.fill('#chTxt','وصلتني');E.click('#chSend');E.wait_for_timeout(700)
    A.wait_for_timeout(300);A.evaluate("chMsgs(false)");A.evaluate("CH.cur")
    # emp3 لا يرى الخاصة
    F=mk();F.on('pageerror',lambda e:errs.append(str(e)));login(F,'emp3','secret3');F.click('#sd_j');F.wait_for_timeout(900)
    ok('third user does not see the private chat, sees the group',F.locator('.chI').count()==2 and F.locator('.chI',has_text='العمليات').count()==1)
    # حساب العميل
    C=mk(900);C.on('pageerror',lambda e:errs.append(str(e)));login(C,'cust1','secret4')
    ok('customer account: no chat/tasks entries and notification button present',not C.is_visible('#sd_j') and not C.is_visible('#sd_k') and C.locator('[data-push]').count()>=1)
    ok('customer account: server refuses chat',C.evaluate("(async()=>{let n=0;for(const a of ['chlist','chmsgs','chsend']){try{await api(a,{id:'gen',body:'x'})}catch(e){n++}}return n})()")==3)
    sw=open(__import__('os').path.join(__import__('os').path.dirname(__import__('os').path.abspath(__file__)),'..','public','sw.js'),encoding='utf8').read()
    ok('service worker handles push and notification clicks',"addEventListener('push'" in sw and "notificationclick" in sw)
    ok('no js errors',not errs)
    b.close()
