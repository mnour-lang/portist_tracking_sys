# الفاتورة: «المتبقي» يطرح الإشعارات الدائنة أينما ظهر، والختم والطباعة وملف المشاركة سليمة، ورقم الفاتورة المحفوظة ثابت
import json,os,sys
from playwright.sync_api import sync_playwright
BASE='http://localhost:%s'%(sys.argv[1] if len(sys.argv)>1 else '8790')
SHOTS=os.environ.get('SHOTS','')
ok=lambda n,v,x='':print(('PASS ' if v else 'FAIL ')+n+('' if v else '  '+str(x)[:500]))
SEED="""async()=>{const day=n=>new Date(Date.now()+n*864e5).toISOString().slice(0,10);
 await api('kvput',{ops:[{k:'pst_cust',id:'c1',v:{id:'c1',name:'مؤسسة الريان',code:'RY-01',phone:'0933 111 222',aliases:[],ts:1}},{k:'pst_cust',id:'c2',v:{id:'c2',name:'شركة البيان',code:'BN-02',aliases:[],ts:1}}]});
 const I=(code,rcv,t,o)=>api('save',{code,isNew:true,d:Object.assign({code,date:day(-20),rcv,cur:'$',t,pd:0,st:'sent',rows:[{name:'شحن بحري',ship:String(t)}],cols:DEF(),rcs:[],ts:Date.now()},o||{})}),
  CN=async(code,ref,a,rcv,o)=>{await I(code,rcv,-a,Object.assign({note:'cr',ref,rows:[],cols:[],ship:'SH-8601',cons:'',reason:'تعويض'},o||{}));await api('adj',{code:ref,delta:0,no:'',keep:false})};
 await api('shsave',{code:'SH-8601',isNew:true,d:{code:'SH-8601',st:'ar',mode:'sea',from:'مرسين',to:'اللاذقية',cur:'$',hist:[{st:'ar',date:day(-3)}],costs:[],cons:[{id:'k1',cust:'مؤسسة الريان',goods:'قماش',pk:'10',cbm:'2',inv:'PST-0042',dl:[]},{id:'k2',cust:'مؤسسة الريان',goods:'خيوط',pk:'5',cbm:'2',dl:[]},{id:'k3',cust:'شركة البيان',goods:'أدوات',pk:'4',cbm:'1',dl:[]}]}});
 await I('PST-0042','مؤسسة الريان',592);await api('adj',{code:'PST-0042',delta:500,no:'RC-0001',keep:true});await CN('CN-0001','PST-0042',50,'مؤسسة الريان');
 await I('PST-0043','شركة البيان',300,{due:day(-10),ship:'SH-8601',cons:'k3'});await CN('CN-0002','PST-0043',300,'شركة البيان',{cons:'k3'});
 await I('PST-0044','شركة البيان',200,{due:day(-9)});await CN('CN-0003','PST-0044',80,'شركة البيان',{ship:''});await I('DN-0001','شركة البيان',30,{note:'db',ref:'PST-0044',rows:[],cols:[]});
 kvUI(await kvPull());await loadAll();await shLoad();return 1}"""
with sync_playwright() as p:
    b=p.chromium.launch();errs=[]
    def page(w=1360,h=950,**k):
        c=b.new_context(viewport={'width':w,'height':h},**k);g=c.new_page();g.on('pageerror',lambda e:errs.append(str(e)));g.on('dialog',lambda d:d.accept());return g
    def login(g,setup=False,user='admin@portist.com',pw='secret1'):
        g.goto(BASE);g.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
        if setup:g.fill('#lgName','مدير');g.fill('#lgPass2','secret1');g.fill('#lgKey','k')
        g.fill('#lgUser',user);g.fill('#lgPass',pw);g.click('#lgGo');g.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);g.wait_for_timeout(1200)
        g.evaluate("window.__ts=[];{const _t0=toast;toast=function(m,k){__ts.push(m);return _t0.apply(this,arguments)}};0")
    def shot(g,n,sel=None):
        if SHOTS:g.wait_for_timeout(300);(g.locator(sel) if sel else g).screenshot(path='%s/%s.png'%(SHOTS,n))
    T=lambda g,s:g.inner_text(s).replace('\u2066','').replace('\u2069','').replace('\n',' ')
    A=page();login(A,True);A.evaluate(SEED)
    api=lambda a,q:A.evaluate("([a,q])=>api(a,q)",[a,q])
    inv=lambda c:api('get',{'code':c})['d'];codes=lambda:sorted(x['code'] for x in api('list',{})['items'])
    def reopen(g,c):
        g.evaluate("ACT='i';setMode('a')");g.wait_for_selector('#invList [data-o="%s"]'%c);g.locator('#invList [data-o="%s"]'%c).first.click();g.wait_for_function("c=>S.mode==='i'&&S.opened===c",arg=c);g.wait_for_timeout(300)

    # ---------- «المتبقي» بعد الإشعارات الدائنة ----------
    reopen(A,'PST-0042');t=T(A,'#pay');ok('invoice: paid 500, credit notes 50, 42 left','500.00' in t and 'إشعارات دائنة' in t and '50.00 $' in t and 'المتبقي: 42.00' in t,t);shot(A,'a1-pay','#pay')
    reopen(A,'PST-0043');t=T(A,'#pay');ok('invoice cleared by a credit note alone: nothing left','إشعارات دائنة: 300.00' in t and 'المتبقي: 0.00' in t and 'المدفوع' not in t,t)
    B=page();login(B);reopen(B,'PST-0042');A.evaluate("async()=>{await loadAll();await noteOpen('PST-0042');$('nt_amt').value='12';$('nt_why').value='تلف';await noteSave()}");A.wait_for_timeout(500)
    reopen(A,'PST-0042');ok('a new credit note counts at once',('المتبقي: 30.00' in T(A,'#pay')),T(A,'#pay'))
    B.evaluate("gsGo('iv','PST-0042')");B.wait_for_timeout(900);ok('and on another device when the invoice is opened there, before its lists are refreshed','المتبقي: 30.00' in T(B,'#pay'),T(B,'#pay'))
    A.evaluate("newInv()");A.wait_for_timeout(300);ok('a new invoice carries nothing of it',T(A,'#pay').strip()=='',T(A,'#pay'))
    A.evaluate("ACT='i';setMode('a')");A.wait_for_function("LISTD['PST-0044']");A.wait_for_timeout(700);k=T(A,'#aKpi');u=T(A,'#unpaid')
    ok('accounting: the figure at the top is the one in the list (30 + 120 + 30)','180.00 $' in k and '180.00 $' in u and '3' in k,[k,u]);shot(A,'a2-kpi','#aKpi')
    A.evaluate("shOpen()");A.wait_for_timeout(1200);h="SHS.get()['SH-8601']"
    ok('shipment: 30 left on it',A.evaluate("JSON.stringify(shBalDue(%s))"%h)=='[["$",30]]',A.evaluate("JSON.stringify(shBalDue(%s))"%h))
    ok('its consignments: 30 left on the first, no invoice for the second, the third is settled',A.evaluate("%s.cons.map(c=>{const b=consBal(%s,c);return b.n+':'+(b.M['$']||0)}).join()"%(h,h))=='1:30,0:0,1:0',A.evaluate("%s.cons.map(c=>{const b=consBal(%s,c);return b.n+':'+(b.M['$']||0)}).join()"%(h,h)))
    t=T(A,'#shKpi')+T(A,'#shList');ok('and so in the list','30.00 $' in t and '92.00' not in t and '80.00 $' not in t,t);shot(A,'a3-ships','#shLst')
    P=api('dlvprep',{'ship':'SH-8601'})['cons'];ok('delivery notices agree',[(x['id'],x['due']['k'],[(i['t'],i['rem']) for i in x['due']['it']]) for x in P]==[('k1','part',[(530,30)]),('k2','none',[]),('k3','paid',[(0,0)])],P)
    api('tkcfg',{'set':{'ov':{'on':1,'who':''}},'run':1});L=[x for x in api('tklist',{'all':1})['items'] if x['auto']]
    ok('overdue: one task, for the invoice that is still owed, with what is left',[(x['rid'],'المتبقي 120 $' in x['body']) for x in L]==[('PST-0044',True)],[(x['rid'],x['body']) for x in L])

    # ---------- صفحة العميل ----------
    A.evaluate("""async()=>{const s=newSalt();await api('usave',{user:{id:'CU1',user:'rayan',name:'الريان',salt:s,hash:pwHash(s,'secret2'),admin:false,perms:[],role:'cust',custIds:['c1','c2'],fin:true,active:true,ts:Date.now()}})}""")
    C=page(390,844);C.goto(BASE);C.wait_for_function('typeof SRV!=="undefined"&&SRV.on');C.fill('#lgUser','rayan');C.fill('#lgPass','secret2');C.click('#lgGo');C.wait_for_selector('#ptl:not([hidden]) .ptC',timeout=20000);C.click('[data-pt=f]');C.wait_for_timeout(300)
    row=lambda c:T(C,'[data-ptinv="%s"]'%c)
    ok('customer page: 30 left on the invoice',row('PST-0042').endswith('المتبقي 30.00 $'),row('PST-0042'));ok('the settled one is settled',row('PST-0043').endswith('مدفوعة'),row('PST-0043'))
    ok('a credit note is named, not called paid','إشعار دائن' in row('CN-0001') and 'مدفوعة' not in row('CN-0001'),row('CN-0001'));ok('a debit note is named and owed','إشعار مدين' in row('DN-0001') and '30.00' in row('DN-0001'),row('DN-0001'));shot(C,'a4-portal','#ptl')
    C.click('[data-ptinv="PST-0042"]');C.wait_for_selector('#ptM2:not([hidden])');t=T(C,'#ptM2');ok('its details say why','إشعارات دائنة 62.00 $' in t and 'المتبقي 30.00 $' in t,t);shot(C,'a5-portal-inv','#ptM2');C.click('[data-ptx]')
    C.click('[data-ptinv="CN-0001"]');C.wait_for_selector('#ptM2:not([hidden])');t=T(C,'#ptM2');ok('details of a credit note: its invoice, and nothing to pay','PST-0042' in t and 'المتبقي' not in t and 'المدفوع' not in t,t);C.click('[data-ptx]')

    ok('no page errors',not errs,errs[:3]);b.close()
