# رقم الفاتورة المحفوظة ثابت: لا طريق ينشئ فاتورة ثانية (تغيير الرقم، نقرتان، انقطاع الاتصال، جهازان، التراجع، النسخ، التحويل من عرض سعر)
import json,os,sys
from playwright.sync_api import sync_playwright
BASE='http://localhost:%s'%(sys.argv[1] if len(sys.argv)>1 else '8790')
SHOTS=os.environ.get('SHOTS','')
ok=lambda n,v,x='':print(('PASS ' if v else 'FAIL ')+n+('' if v else '  '+str(x)[:500]))
SEED="""async()=>{await api('kvput',{ops:[{k:'pst_cust',id:'c1',v:{id:'c1',name:'مؤسسة الريان',code:'RY-01',aliases:[],ts:1}},{k:'pst_cust',id:'c2',v:{id:'c2',name:'شركة البيان',code:'BN-02',aliases:[],ts:1}}]});
 kvUI(await kvPull());await loadAll();await shLoad();return 1}"""
with sync_playwright() as p:
    b=p.chromium.launch();errs=[];said=[];yes=[True]
    def dlg(d):said.append(d.message);d.accept() if yes[0] else d.dismiss()
    def page(w=1360,h=950,**k):
        c=b.new_context(viewport={'width':w,'height':h},**k);c.set_default_timeout(8000);g=c.new_page();g.on('pageerror',lambda e:errs.append(str(e)));g.on('dialog',dlg);return g
    def login(g,setup=False):
        g.goto(BASE);g.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
        if setup:g.fill('#lgName','مدير');g.fill('#lgPass2','secret1');g.fill('#lgKey','k')
        g.fill('#lgUser','admin@portist.com');g.fill('#lgPass','secret1');g.click('#lgGo');g.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);g.wait_for_timeout(1000)
        g.evaluate("window.__f=fetch;window.__ts=[];{const _t0=toast;toast=function(m,k){__ts.push(m);return _t0.apply(this,arguments)}};0")
    def shot(g,n,sel=None):
        if SHOTS:g.wait_for_timeout(300);(g.locator(sel) if sel else g).screenshot(path='%s/%s.png'%(SHOTS,n))
    A=page();login(A,True);A.evaluate(SEED)
    api=lambda a,q:A.evaluate("([a,q])=>__f(CL.u(),{method:'POST',body:JSON.stringify(Object.assign({a,tok:ME.tok,pw:CL.p()},q))}).then(r=>r.json())",[a,q])   # من خارج الصفحة: لا يمر بما يعدّله الاختبار
    inv=lambda c:api('get',{'code':c}).get('d');codes=lambda:sorted(x['code'] for x in api('list',{})['items'])
    num=lambda g:g.input_value('#code');fixed=lambda g:g.evaluate("$('code').readOnly");queue=lambda g:g.evaluate("Object.keys(QS.get()).filter(k=>k.startsWith('save')).join()")
    def fresh(g,cust='مؤسسة الريان',t=100,code=None):   # فاتورة جديدة برقمها من الخادم
        g.evaluate("setMode('i');newInv()");g.wait_for_timeout(450);g.fill('#rcv',cust)
        if code:g.fill('#code',code)
        g.evaluate("t=>{S.rows=[{name:'شحن',ship:String(t)}];render();markDirty()}",t);return num(g)
    def save(g,issue=False):   # يضغط «حفظ» كالمستخدم، ويجيب عن سؤال الإصدار
        g.evaluate("__ts.length=0");g.click('#bSave');g.wait_for_timeout(60)
        if g.is_visible('#mIssue'):g.click('#isYes' if issue else '#isNo')
        g.wait_for_function("!ISV",timeout=20000);g.wait_for_timeout(120);return g.evaluate("S.opened")
    says=lambda g:' | '.join(g.evaluate('__ts'))
    def back(g):g.context.set_offline(False);g.wait_for_timeout(150);g.evaluate("qFlush(true)");g.wait_for_function("!QBUSY",timeout=15000);g.wait_for_timeout(200)
    slow=lambda g,on,ms=450:g.evaluate("([on,ms])=>{fetch=on?async(u,o)=>{await new Promise(r=>setTimeout(r,ms));return __f(u,o)}:__f}",[on,ms])

    # ---------- الرقم بعد الحفظ ----------
    n1=fresh(A);ok('a new invoice can take another number',not fixed(A) and n1=='PST-0001',n1);ok('saved',save(A)==n1 and codes()==[n1],codes());ok('its number is fixed as soon as it is saved',fixed(A))
    A.evaluate("__ts.length=0");A.click('#code');A.wait_for_timeout(100);ok('touching it says what to do instead','انسخها' in says(A),says(A));shot(A,'n1-fixed','#sheet .meta.m1')
    A.evaluate("$('code').value='PST-0900'");A.fill('#notes','تعديل');save(A);ok('a changed number is put back, with the reason, and makes no second invoice',codes()==[n1] and num(A)==n1 and 'لا يتغير' in says(A) and A.evaluate('DIRTY.i'),[codes(),num(A),says(A)])
    save(A);ok('and the edit is saved with the next press',inv(n1)['notes']=='تعديل' and inv(n1)['ver']==2 and not A.evaluate('DIRTY.i'),inv(n1))
    A.evaluate("$('code').value=''");save(A);ok('an emptied number is put back too',num(A)==n1 and codes()==[n1])
    opens={'list':"ACT='i';setMode('a');listInv().then(()=>document.querySelector('#invList [data-o=\"%s\"]').click())"%n1,'search':"gsGo('iv','%s')"%n1,'link':"routeTo('#/invoice/%s')"%n1,'to do':"openInvCode('%s')"%n1,'recent':"qOpen('i','%s')"%n1}
    r={}
    for k,js in opens.items():
        A.evaluate("newInv()");A.wait_for_timeout(150);free=not fixed(A) and num(A)!=n1;A.evaluate("()=>{%s}"%js);A.wait_for_function("c=>S.opened===c",arg=n1,timeout=8000);A.wait_for_timeout(150);r[k]=free and fixed(A) and num(A)==n1
    ok('fixed wherever it is opened from, and free again in a new one',all(r.values()),r)
    A.evaluate("fetch=async(u,o)=>{const j=await __f(u,o);if(/\"a\":\"next\"/.test(String(o&&o.body)))await new Promise(r=>setTimeout(r,900));return j};0");A.evaluate("newInv()");A.evaluate("openInvCode('%s')"%n1);A.wait_for_timeout(1300);A.evaluate("fetch=__f;0")
    ok('a late answer with the next number leaves the opened invoice alone',num(A)==n1 and A.evaluate("S.opened")==n1,num(A))

    # ---------- حفظ واحد في الوقت نفسه ----------
    n2=fresh(A,t=200);slow(A,True);A.evaluate("__ts.length=0");A.click('#bSave');A.wait_for_selector('#isYes',state='visible');A.click('#isYes');A.wait_for_timeout(50);A.click('#bSave');A.click('#bSave');A.wait_for_function("!ISV",timeout=15000);slow(A,False)
    ok('save pressed three times: one invoice, no alarm',codes()==[n1,n2] and inv(n2)['ver']==1 and not [t for t in A.evaluate('__ts') if 'مستخدم' in t] and A.evaluate("ILOCK"),[codes(),says(A)])
    n3=fresh(A,t=300);slow(A,True);A.click('#bSave');A.click('#isNo');A.wait_for_timeout(150);A.evaluate("$('bReset').click();$('bReset').click()");A.wait_for_timeout(100);A.fill('#rcv','شركة البيان');A.wait_for_function("!ISV",timeout=15000);slow(A,False);d=inv(n3)
    ok('a new invoice can start while the last one is being saved: that one is whole',d and [d['rcv'],d['t'],d['st']]==['مؤسسة الريان',300,'draft'],d);ok('and the new one is untouched',[A.input_value('#rcv'),A.evaluate("S.opened"),A.evaluate('DIRTY.i'),fixed(A)]==['شركة البيان','',True,False],[A.input_value('#rcv'),A.evaluate("S.opened")])
    A.wait_for_timeout(500);A.click('#bMore');A.click('#bUndo');A.wait_for_timeout(200);ok('undo of «new invoice» returns to the same invoice, not to a copy',A.evaluate("S.opened")==n3 and num(A)==n3 and fixed(A),[A.evaluate("S.opened"),num(A)]);A.fill('#notes','بعد التراجع');save(A);ok('so saving it makes no second one',codes()==[n1,n2,n3] and inv(n3)['notes']=='بعد التراجع',codes())
    n4=fresh(A,t=400);slow(A,True);A.click('#bSave');A.click('#isNo');A.wait_for_timeout(150);A.fill('#notes','كُتبت أثناء الحفظ');A.wait_for_function("!ISV",timeout=15000)
    ok('what is written during a save is not called saved',A.evaluate('DIRTY.i') and inv(n4)['notes']=='' and A.input_value('#notes')=='كُتبت أثناء الحفظ',inv(n4));A.click('#bSave');A.wait_for_timeout(100);A.fill('#notes','وهذه أيضاً');A.click('#bSave');A.wait_for_function("!ISV",timeout=15000);slow(A,False)
    ok('pressing save again during a save keeps the last words',inv(n4)['notes']=='وهذه أيضاً' and not A.evaluate('DIRTY.i') and codes()==[n1,n2,n3,n4],inv(n4)['notes'])

    # ---------- التراجع والنسخ ----------
    A.evaluate("S.rows=[{name:'أول',ship:'250'},{name:'ثانٍ',ship:'150'}];render();markDirty()");A.click('#rows [data-del="1"]');save(A);ok('a row deleted and saved',inv(n4)['t']==250);A.evaluate("c=>adjInvoice(c,50,'RC-0009',true)",n4);A.wait_for_timeout(200)
    A.click('#bMore');A.click('#bUndo');A.wait_for_timeout(200);save(A);d=inv(n4);ok('undo brings the row back in the same invoice, and keeps what was paid since',d['t']==400 and d['pd']==50 and codes()==[n1,n2,n3,n4] and A.input_value('#paid')=='50',[d['t'],d['pd'],codes(),A.input_value('#paid')])
    A.click('#rows [data-del="1"]');A.evaluate("c=>openInvCode(c)",n1);A.wait_for_timeout(200);A.evaluate("DIRTY.i=false;0");A.evaluate("c=>gsGo('iv',c)",n1);A.wait_for_function("c=>S.opened===c",arg=n1);A.wait_for_timeout(200);A.evaluate("__ts.length=0");A.click('#bMore');A.click('#bUndo');A.wait_for_timeout(150)
    ok('undo never brings one invoice into another','لا يوجد' in says(A) and num(A)==n1 and A.input_value('#rcv')=='مؤسسة الريان' and A.evaluate("S.rows.length")==1,[says(A),num(A)])
    A.evaluate("c=>gsGo('iv',c)",n2);A.wait_for_function("c=>S.opened===c",arg=n2);A.wait_for_timeout(150);A.evaluate("setILock(false)");A.click('#rows [data-dup="0"]');A.click('#rows [data-del="1"]');A.evaluate("setILock(true);__ts.length=0");A.click('#bMore');A.click('#bUndo');A.wait_for_timeout(100);ok('undo does not change a locked invoice','مقفلة' in says(A) and A.evaluate("S.rows.length")==1,[says(A),A.evaluate("S.rows.length")])
    api('save',{'code':'CN-0001','isNew':True,'d':{'code':'CN-0001','note':'cr','ref':n4,'rcv':'مؤسسة الريان','cur':'$','t':-30,'st':'sent','rows':[],'cols':[],'date':'2026-12-01','ts':1}});d=inv(n4);d['offno']='GIB-1';d['st']='sent';api('save',{'code':n4,'d':d,'isNew':False,'bv':d['ver']});d=inv(n4)
    A.evaluate("ACT='i';setMode('a')");A.wait_for_function("c=>(LISTD[c]||{}).st==='partial'",arg=n4);A.click('#invList [data-c="%s"]'%n4);A.wait_for_function("S.mode==='i'&&!S.opened");A.wait_for_timeout(500);n5=num(A)
    ok('a copy: a new number, still free to change, and it says it is not saved',n5=='PST-0005' and not fixed(A) and 'فاتورة جديدة' in A.inner_text('#saveState'),[n5,A.inner_text('#saveState')])
    ok('without the payments, credit notes and official number of the first',A.inner_text('#pay').strip()=='' and A.input_value('#offno')=='' and A.input_value('#paid')=='',[A.inner_text('#pay'),A.input_value('#offno')]);shot(A,'n2-copy')
    save(A);e=inv(n5);ok('saved on its own, and the first is as it was',e['t']==400 and e['rcs']==[] and e['pd']==0 and inv(n4)==d,[e['rcs'],e['pd']])
    A.evaluate("()=>{ACT='i';setMode('a')}");A.wait_for_selector('#invList [data-x="%s"]'%n5);A.click('#invList [data-x="%s"]'%n5);A.click('#invList [data-x="%s"]'%n5);A.wait_for_timeout(500);ok('a deleted draft does not stay open to come back with a save',n5 not in codes() and A.evaluate("S.opened")=='' and not fixed(A),[codes(),A.evaluate("S.opened")])

    # ---------- دون اتصال ----------
    fresh(A,'شركة البيان',50,'PST-0050');A.context.set_offline(True);save(A);ok('offline: kept to be sent, and its number can still be corrected',queue(A)=='save|PST-0050' and not fixed(A) and A.evaluate("S.opened")=='PST-0050',[queue(A),fixed(A)])
    A.fill('#code','PST-0051');save(A);ok('the corrected one replaces it',queue(A)=='save|PST-0051' and A.evaluate("!LS.get('pst_inv',{})['PST-0050']&&!!LS.get('pst_inv',{})['PST-0051']"),queue(A))
    A.evaluate("setMode('i');newInv()");A.wait_for_timeout(100);ok('the next new one does not take a number that is waiting',num(A)=='PST-0052',num(A));A.evaluate("openInvCode('PST-0051')");A.wait_for_function("S.opened==='PST-0051'");ok('opened again offline: still waiting, still free',not fixed(A));A.fill('#notes','مرة ثانية دون اتصال');save(A)
    back(A);d=inv('PST-0051');ok('back online: one invoice arrives, not two, with the last edit',d['notes']=='مرة ثانية دون اتصال' and 'PST-0050' not in codes() and queue(A)=='',[codes(),queue(A)]);ok('and now its number is fixed',fixed(A) and A.evaluate("S.bv")==1);A.fill('#notes','بعد الإرسال');k=len(said);save(A);ok('it can be saved again without a false alarm',inv('PST-0051')['notes']=='بعد الإرسال' and len(said)==k,said[k:])
    A.context.set_offline(True);A.fill('#notes','أول');save(A);A.evaluate("newInv()");A.evaluate("openInvCode('PST-0051')");A.wait_for_function("S.opened==='PST-0051'");A.fill('#notes','ثانٍ');save(A);back(A);ok('a saved invoice edited twice offline arrives whole',inv('PST-0051')['notes']=='ثانٍ' and queue(A)=='' and len(said)==k,[inv('PST-0051')['notes'],A.evaluate("JSON.stringify(QS.get())")[:300]])
    # الرقم أُخذ على جهاز آخر أثناء الانقطاع
    B=page();login(B);A.evaluate("setMode('i');newInv()");A.wait_for_timeout(450);A.context.set_offline(True);n6=fresh(A,'شركة البيان',60);save(A);m6=fresh(B,'مؤسسة الريان',999);save(B);k=len(said);ok('two devices, one number',n6==m6=='PST-0052',[n6,m6]);back(A)
    ok('a number taken meanwhile: the next one is given by itself, and the user is told',inv('PST-0053')['t']==60 and inv(n6)['t']==999 and queue(A)=='' and len(said)==k+1 and 'PST-0053' in said[-1],[codes(),said[k:]]);ok('the screen follows it',num(A)=='PST-0053' and A.evaluate("S.opened")=='PST-0053' and fixed(A) and A.evaluate("LS.get('pst_inv',{})['PST-0053'].t")==60,num(A))
    # الشيء نفسه، وضُغط «حفظ» قبل أن يرسلها الطابور
    A.context.set_offline(True);n7=fresh(A,'شركة البيان',70);save(A);fresh(B,'مؤسسة الريان',888);save(B);A.evaluate("QBUSY=true");A.context.set_offline(False);A.wait_for_timeout(150);A.evaluate("QBUSY=false");c=save(A);ok('saved by hand on a taken number: the same',n7=='PST-0054' and c=='PST-0055' and inv(c)['t']==70 and inv(n7)['t']==888 and queue(A)=='' and codes()[-2:]==[n7,c],[n7,c,codes(),queue(A)])
    # الطابور يرسلها، وضُغط «حفظ» في اللحظة نفسها: مرة ورقمها خالٍ، ومرة أخذه جهاز آخر
    r=[]
    for other in(False,True):
        A.evaluate("newInv()");A.wait_for_timeout(450);A.context.set_offline(True);n=fresh(A,'شركة البيان',71);save(A)
        if other:fresh(B,'مؤسسة الريان',777);save(B)
        A.evaluate("QBUSY=true");A.context.set_offline(False);A.wait_for_timeout(150);slow(A,True,300);q0=codes();A.evaluate("QBUSY=false;qFlush();0");A.wait_for_timeout(100);A.fill('#notes','في اللحظة نفسها');c=save(A);A.wait_for_function("!QBUSY");slow(A,False);new=[x for x in codes() if x not in q0];r.append(new==[c] and (c!=n)==other and inv(c)['notes']=='في اللحظة نفسها' and inv(c)['t']==71 and queue(A)=='' and num(A)==c or [n,c,new,inv(c),queue(A)])
    ok('sent by itself and saved by hand at the same moment: one invoice',r==[True,True],r)
    # وصلت الفاتورة إلى الخادم وضاع الرد
    n8=fresh(A,'شركة البيان',80);LOST="()=>{let k=0;fetch=async(u,o)=>{if(k)throw new TypeError('Failed to fetch');if(/\"a\":\"save\"/.test(String(o&&o.body))){k=1;await __f(u,o);throw new TypeError('Failed to fetch')}return __f(u,o)}}"
    A.evaluate(LOST);save(A);ok('answer lost: waiting to be sent',queue(A)=='save|'+n8);A.evaluate("fetch=__f;0");A.fill('#notes','مرة ثانية');save(A);ok('saved again: the same invoice, not another',codes().count(n8)==1 and codes()[-1]==n8 and inv(n8)['notes']=='مرة ثانية' and queue(A)=='' and fixed(A),[codes(),queue(A)])
    n9=fresh(A,'شركة البيان',90);A.evaluate(LOST);save(A);A.evaluate("fetch=__f;0");k=len(said);back(A);ok('and the same when it is sent by itself',codes()[-1]==n9 and queue(A)=='' and len(said)==k and fixed(A) and A.evaluate("S.bv")==1,[codes(),queue(A),said[k:]])
    # عُدّلت على جهازين
    A.context.set_offline(True);A.fill('#notes','من الجهاز الأول');save(A);B.evaluate("c=>gsGo('iv',c)",n9);B.wait_for_function("c=>S.opened===c",arg=n9);B.wait_for_timeout(150);B.fill('#notes','من الجهاز الثاني');save(B);back(A);ok('changed on two devices: nothing is overwritten in silence',inv(n9)['notes']=='من الجهاز الثاني' and A.evaluate("c=>!!(QS.get()['save|'+c]||{}).err",n9),inv(n9)['notes'])
    k=len(said);save(A);ok('saving asks, and loads the current copy; nothing is left waiting',len(said)==k+1 and A.input_value('#notes')=='من الجهاز الثاني' and queue(A)=='',[said[k:],A.input_value('#notes'),queue(A)])

    # ---------- الوصول إليها من غير زر «حفظ» ----------
    A.evaluate("()=>{const l=[{n:'شحن',q:'1',p:'75'}],M=QTS();M.q1={id:'q1',code:'QT-0001',date:'2026-12-01',valid:'',cu:'شركة البيان',cur:'$',lines:l,bk:[],st:'draft',ts:1,lang:'ar'};LS.set(QT_K,M)}")
    A.evaluate("fetch=async(u,o)=>{const r=await __f(u,o);if(/\"a\":\"next\"/.test(String(o&&o.body))&&!window.__n1){window.__n1=1;const j=await r.clone().json();await __f(u,{method:'POST',body:JSON.stringify({a:'save',tok:ME.tok,pw:CL.p(),code:j.code,isNew:true,d:{code:j.code,rcv:'مؤسسة الريان',t:5,st:'sent',rows:[],cols:[],ts:2}})})}return r};0")   # جهاز آخر يأخذ الرقم التالي في اللحظة نفسها
    q0=codes();A.evaluate("qtToInv('q1')");A.wait_for_function("(QTS().q1||{}).inv",timeout=15000);A.evaluate("fetch=__f;0");A.wait_for_timeout(200);c=A.evaluate("QTS().q1.inv");new=[x for x in codes() if x not in q0]
    ok('quotation to invoice, and its number was taken: the quotation knows the right one',len(new)==2 and c==new[1] and inv(c)['t']==75 and inv(c)['rcv']=='شركة البيان' and A.evaluate("S.opened")==c,[new,c]);k=len(codes());A.evaluate("__ts.length=0;qtToInv('q1')");A.wait_for_timeout(300);ok('so it is not converted twice',len(codes())==k,codes())
    A.evaluate("()=>{setMode('q');Q.t='i';qInit()}");A.wait_for_timeout(200);A.fill('#qi_c','شركة البيان');A.evaluate("Q.rows=[{n:'تغليف',q:'2',p:'20'}]");A.evaluate("window.__n1=0;fetch=async(u,o)=>{const r=await __f(u,o);if(/\"a\":\"next\"/.test(String(o&&o.body))&&!window.__n1){window.__n1=1;const j=await r.clone().json();await __f(u,{method:'POST',body:JSON.stringify({a:'save',tok:ME.tok,pw:CL.p(),code:j.code,isNew:true,d:{code:j.code,rcv:'مؤسسة الريان',t:6,st:'sent',rows:[],cols:[],ts:3}})})}return r};0");q0=codes();A.evaluate("__ts.length=0;qSaveInv()");A.wait_for_timeout(900);A.evaluate("fetch=__f;0");new=[x for x in codes() if x not in q0]
    ok('quick invoice, and its number was taken: it opens under the right one',len(new)==2 and A.evaluate("S.mode==='i'&&S.opened")==new[1] and new[1] in says(A) and inv(new[1])['t']==40,[new,A.evaluate("S.mode+S.opened"),says(A)])
    # وصل يسدّد الفاتورة المفتوحة، ثم تُحفظ
    A.evaluate("c=>gsGo('iv',c)",n1);A.wait_for_function("c=>S.opened===c",arg=n1);A.wait_for_timeout(150);d=inv(n1);d['notes']='من جهاز آخر';api('save',{'code':n1,'d':d,'isNew':False,'bv':d['ver']});A.evaluate("c=>adjInvoice(c,10,'RC-0020',true)",n1);A.wait_for_timeout(150);A.fill('#notes','من هنا');k=len(said);save(A)
    ok('a payment does not hide what another device changed',len(said)==k+1 and inv(n1)['notes']=='من جهاز آخر' and inv(n1)['pd']==10,[said[k:],inv(n1)['notes']]);A.evaluate("c=>adjInvoice(c,5,'RC-0021',true)",n1);A.wait_for_timeout(150);A.fill('#notes','بعد الدفعة');k=len(said);save(A);ok('and a payment alone is no conflict',len(said)==k and inv(n1)['notes']=='بعد الدفعة' and inv(n1)['pd']==15,[said[k:],inv(n1)['pd']])
    A.evaluate("fetch=async(u,o)=>/\"a\":\"save\"/.test(String(o&&o.body))?new Response(JSON.stringify({err:'الشحنة SH-1 مُرحَّلة'})):__f(u,o);0");A.fill('#notes','مرفوضة');save(A);A.evaluate("fetch=__f;0");ok('refused by the server: said so, and kept on the screen as unsaved','لم تُحفظ' in says(A) and 'مُرحَّلة' in says(A) and A.evaluate('DIRTY.i') and queue(A)=='' and A.input_value('#notes')=='مرفوضة',[says(A),queue(A)])

    # ---------- بلا خادم ----------
    L=page();L.goto(BASE);L.wait_for_function('typeof SRV!=="undefined"');L.evaluate("()=>{SRV.on=false;localStorage.setItem('pst_url','\"\"');ME={user:'x',name:'x',admin:true,perms:[]};$('login').style.display='none';$('lgPage')&&($('lgPage').style.display='none');window.__ts=[];setMode('i');newInv()}")
    r=L.evaluate("""()=>{const mk=(c,t,no)=>{newInv();$('rcv').value=c;if(no)$('code').value=no;S.rows=[{name:'شحن',ship:String(t)}];render();S.issueOk=true;saveInv();return S.opened};const a=mk('أ',10),b=mk('ب',20),c=mk('ج',30,a);load(LS.get('pst_inv',{})[a]);iOpen(a);$('code').value='PST-0077';S.issueOk=true;saveInv();return JSON.stringify([a,b,c,Object.keys(LS.get('pst_inv',{})).sort(),$('code').value,$('code').readOnly])}""")
    ok('on this device alone: the same rules',json.loads(r)==['PST-0001','PST-0002','PST-0003',['PST-0001','PST-0002','PST-0003'],'PST-0001',True],r)

    ok('no page errors',not errs,errs[:3]);b.close()
