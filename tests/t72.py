# المدير الأعلى: وحده يضيف مديراً أو يلغيه؛ لا أحد يعدّل حسابه أو يحذفه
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
    S=b.new_context(viewport={'width':1300,'height':1000}).new_page();S.on('pageerror',lambda e:errs.append(str(e)));S.on('dialog',lambda d:d.accept())
    login(S,'noursrouji.m@gmail.com','secret1',True)
    ok('first account (super email) is flagged super',S.evaluate("ME.super===true&&ME.admin===true"))
    S.evaluate("$('bUsers').click()");S.wait_for_timeout(300)
    ok('list marks the super admin',S.evaluate("$('uList').textContent.includes('المدير الأعلى')"))
    # السوبر ينشئ مديراً ثانياً من الواجهة
    S.click('#uNew');S.fill('#u_name','مدير ثانٍ');S.fill('#u_user','adm2@x.com');S.fill('#u_pass','secret2');ok('super can tick the admin box',not S.is_disabled('#u_admin'));S.check('#u_admin');S.click('#uSave');S.wait_for_timeout(1200)
    ok('second admin created on the server',S.evaluate("(async()=>(await api('ulist')).items.some(x=>x.user==='adm2@x.com'&&x.admin===true))()"))
    S.evaluate("uEdit(Object.values(US.get()).find(x=>x.super).id)");S.wait_for_timeout(200)
    ok('super own form: admin/active/username locked, no delete button',S.is_disabled('#u_admin') and S.is_disabled('#u_active') and S.evaluate("$('u_user').readOnly") and not S.is_visible('#uDel'))
    # المدير العادي
    A=b.new_context(viewport={'width':1300,'height':1000}).new_page();A.on('pageerror',lambda e:errs.append(str(e)));A.on('dialog',lambda d:d.accept())
    login(A,'adm2@x.com','secret2')
    A.evaluate("$('bUsers').click()");A.wait_for_timeout(500)
    A.evaluate("uEdit(Object.values(US.get()).find(x=>x.super).id)");A.wait_for_timeout(200)
    ok('admin cannot open the super account',not A.is_visible('#uForm') or A.evaluate("UE")!=A.evaluate("Object.values(US.get()).find(x=>x.super).id"))
    A.evaluate("uEdit('')");A.wait_for_timeout(200)
    ok('admin sees the admin checkbox disabled for new users',A.is_disabled('#u_admin'))
    A.fill('#u_name','موظف');A.fill('#u_user','emp@x.com');A.fill('#u_pass','secret3');A.click('#uSave');A.wait_for_timeout(1200)
    ok('admin can still create a normal user',A.evaluate("(async()=>(await api('ulist')).items.some(x=>x.user==='emp@x.com'&&!x.admin))()"))
    r=A.evaluate("(async()=>{const j=await api('ulist'),s=j.items.find(x=>x.super);const o={};for(const [k,a,d] of [['del','udel',{id:s.id}],['mk','usave',{user:{id:'zz',user:'bad@x.com',name:'b',salt:'s',hash:'h',admin:true,perms:[],active:true}}]]){try{await api(a,d);o[k]=0}catch(e){o[k]=1}}return o})()")
    ok('server refuses admin deleting super or creating an admin',r['del']==1 and r['mk']==1)
    ok('no js errors',not errs)
    b.close()
