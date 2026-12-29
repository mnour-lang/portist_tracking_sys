# وصل الاستلام: الهاتف أسفل الأوراق العربية يُقرأ من اليسار، و«المتبقي» يطرح الإشعارات الدائنة، ورقم الوصل المحفوظ لا ينشئ وصلاً ثانياً (والنسخ لا ينسخ التوزيع)
import json,os,sys
from playwright.sync_api import sync_playwright
BASE='http://localhost:%s'%(sys.argv[1] if len(sys.argv)>1 else '8790')
SHOTS=os.environ.get('SHOTS','')
ok=lambda n,v,x='':print(('PASS ' if v else 'FAIL ')+n+('' if v else '  '+str(x)[:400]))
FOOT='مرسين، تركيا · +90 555 123 45 67 · info@example.com · wa.me/905551234567'
# مجموعات رقم الهاتف كما تظهر على الشاشة من اليسار إلى اليمين
ORDER="""([sel,phone])=>{const el=document.querySelector(sel);if(!el)return 'missing '+sel;const w=document.createTreeWalker(el,4),L=[];while(w.nextNode()){const n=w.currentNode;[...n.data].forEach((c,i)=>L.push([n,i,c]))}
 const all=L.map(x=>x[2]).join(''),at=all.indexOf(phone);if(at<0)return 'no phone in '+all;let p=at;
 return phone.split(' ').map(g=>{const a=L[p],b=L[p+g.length-1],r=document.createRange();r.setStart(a[0],a[1]);r.setEnd(b[0],b[1]+1);p+=g.length+1;return [r.getBoundingClientRect().left,g]}).sort((x,y)=>x[0]-y[0]).map(x=>x[1]).join(' ')}"""
SEED="""async()=>{
 await api('kvput',{ops:[{k:'pst_cust',id:'c1',v:{id:'c1',name:'مؤسسة الريان',code:'RY-01',phone:'0933 111 222',aliases:[],ts:1}},{k:'pst_cust',id:'c2',v:{id:'c2',name:'شركة البيان',code:'BN-02',aliases:[],ts:1}}]});
 const I=(code,rcv,t,o)=>api('save',{code,isNew:true,d:Object.assign({code,date:'2026-12-01',rcv,cur:'$',t,pd:0,st:'sent',rows:[{name:'شحن',qty:'1',unit:String(t)}],cols:[],rcs:[],ts:Date.now()},o||{})});
 await I('PST-0001','مؤسسة الريان',1000);await I('CN-0001','مؤسسة الريان',-300,{note:'cr',ref:'PST-0001'});await I('PST-0002','شركة البيان',500);await I('PST-0003','شركة البيان',400,{date:'2026-12-05'});
 kvUI(await kvPull());return 1}"""
with sync_playwright() as p:
    b=p.chromium.launch();errs=[]
    def page(w=1360,h=950,**k):
        c=b.new_context(viewport={'width':w,'height':h},**k);g=c.new_page();g.on('pageerror',lambda e:errs.append(str(e)));g.on('dialog',lambda d:d.accept());return g
    def login(g,setup=False):
        g.goto(BASE);g.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
        if setup:g.fill('#lgName','مدير');g.fill('#lgPass2','secret1');g.fill('#lgKey','k')
        g.fill('#lgUser','admin@portist.com');g.fill('#lgPass','secret1');g.click('#lgGo');g.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);g.wait_for_timeout(1200)
        g.evaluate("window.__ts=[];{const _t0=toast;toast=function(m,k){__ts.push(m);return _t0.apply(this,arguments)}};0")
    def shot(g,n,sel=None):
        if SHOTS:g.wait_for_timeout(300);(g.locator(sel) if sel else g).screenshot(path='%s/%s.png'%(SHOTS,n))
    A=page();login(A,True);A.evaluate(SEED)
    api=lambda a,q:A.evaluate("([a,q])=>api(a,q)",[a,q])
    inv=lambda c:api('get',{'code':c})['d'];rcs=lambda:sorted(x['code'] for x in api('rlist',{})['items']);rc=lambda c:api('rget',{'code':c})['d']
    def fresh(g):   # وصل جديد برقمه من الخادم
        g.evaluate("setMode('r');rnew();loadAll()");g.wait_for_function("/^RC-\\d+$/.test(rv('no'))");g.wait_for_timeout(700);return g.input_value('#r_no')
    def save(g):
        g.evaluate("$('msg')&&($('msg').textContent='')");n=g.evaluate("(async()=>{await rsave();return R.opened})()");g.wait_for_timeout(300);return n
    def reopen(g,c):
        g.evaluate("ACT='r';setMode('a')");g.wait_for_selector('#rList [data-o="%s"]'%c);g.locator('#rList [data-o="%s"]'%c).first.click();g.wait_for_function("c=>S.mode==='r'&&R.opened===c",arg=c);g.wait_for_timeout(700)

    # ---------- الإشعار الدائن على الخادم وحده ----------
    n1=fresh(A);A.fill('#r_from','مؤسسة الريان');A.fill('#r_inv','PST-0001');A.wait_for_timeout(500);t=A.inner_text('#r_invinfo')
    ok('linked invoice: what is left takes the credit note off','700.00' in t and 'المتبقي 1,000' not in t,t);shot(A,'site-1-linked')
    ok('the same as in the table under it',A.inner_text('#r_alloc tbody tr td:nth-child(4)')=='700.00',A.inner_text('#r_alloc'))
    A.click('#r_fill');A.wait_for_timeout(300);ok('fill with what is left: 700, not 1000',A.input_value('#r_amt')=='700' and A.input_value('#r_alloc [data-ai="PST-0001"]')=='700',A.input_value('#r_amt'))
    ok('the paper names the invoice at once','PST-0001' in A.inner_text('#rpaper .rc-g'),A.inner_text('#rpaper .rc-g'))
    ok('a new receipt can take another number',A.evaluate("!$('r_no').readOnly"))
    ok('saved',save(A)==n1);d=inv('PST-0001');ok('the invoice is fully paid by it',d['pd']==700 and d['st']=='paid',d)

    # ---------- رقم الوصل المحفوظ ----------
    ok('its number is fixed as soon as it is saved',A.evaluate("$('r_no').readOnly"))
    A.evaluate("$('r_no').value='RC-0900'");save(A);ok('a changed number does not make a second receipt',rcs()==[n1] and A.input_value('#r_no')==n1,rcs())
    reopen(A,n1);ok('fixed when opened again too',A.evaluate("$('r_no').readOnly") and A.input_value('#r_no')==n1);shot(A,'site-2-fixed')
    A.evaluate("__ts.length=0");A.click('#r_no');A.wait_for_timeout(200);ok('touching it says what to do instead','انسخه' in ' '.join(A.evaluate('__ts')),A.evaluate('__ts'))
    t=A.inner_text('#r_invinfo');ok('opened again: what is left counts its own share back, as the table does','700.00' in t and A.inner_text('#r_alloc tbody tr td:nth-child(4)')=='700.00',t)
    A.fill('#r_notes','ملاحظة جديدة');save(A);ok('editing it still works',rc(n1)['notes']=='ملاحظة جديدة' and rcs()==[n1] and inv('PST-0001')['pd']==700)
    # من البحث الشامل ومن الرابط
    A.evaluate("rnew()");A.wait_for_timeout(500);A.evaluate("c=>gsGo('rc',c)",n1);A.wait_for_function("c=>R.opened===c",arg=n1);A.wait_for_timeout(500);ok('fixed when opened from the search, and the paper has its number',A.evaluate("$('r_no').readOnly") and n1 in A.inner_text('#rpaper .rc-badge'))
    A.evaluate("rnew()");A.wait_for_timeout(500);ok('free again in a new one',A.evaluate("!$('r_no').readOnly") and A.input_value('#r_no')!=n1)
    # الرقم التالي يصل من الخادم متأخراً، بعد أن فُتح وصل محفوظ
    A.evaluate("window.__api=api;api=async(a,d)=>{const j=await __api(a,d);if(a==='rnext')await new Promise(r=>setTimeout(r,1500));return j};0")
    A.evaluate("rnew()");reopen(A,n1);A.wait_for_timeout(1500);ok('a late answer with the next number leaves the opened receipt alone',A.input_value('#r_no')==n1 and n1 in A.inner_text('#rpaper .rc-badge'),A.input_value('#r_no'));A.evaluate("api=__api;0")

    # ---------- النسخ: وصل جديد فعلاً، لا يدّعي ما وزّعه الأصل ----------
    n2=fresh(A);A.fill('#r_from','شركة البيان');A.fill('#r_amt','500');A.wait_for_timeout(300);save(A);ok('a receipt of 500 pays the oldest invoice',inv('PST-0002')['pd']==500 and rc(n2)['inv']=='PST-0002',rc(n2))
    A.evaluate("ACT='r';setMode('a')");A.wait_for_selector('#rList [data-c="%s"]'%n2);A.click('#rList [data-c="%s"]'%n2);A.wait_for_function("S.mode==='r'&&!R.opened");A.wait_for_timeout(1200);n3=A.input_value('#r_no')
    ok('a copy has its own number, still free to change',n3 not in('',n2) and A.evaluate("!$('r_no').readOnly"),n3)
    ok('the copy pays what is unpaid now, not what the first one paid',A.evaluate("JSON.stringify(R.al)")=='{"PST-0003":400}' and A.input_value('#r_inv')=='PST-0003',A.evaluate("JSON.stringify([R.al,R.alApplied,rv('inv')])"))
    save(A);d=rc(n3);ok('saved: the invoices really received it',inv('PST-0003')['pd']==400 and inv('PST-0002')['pd']==500 and [(x['inv'],x['amt']) for x in d['alApplied']]==[('PST-0003',400)] and rcs()==[n1,n2,n3],[d['alApplied'],inv('PST-0003')['pd'],rcs()])

    # ---------- أثناء الحفظ (نصف ثانية لكل طلب) ----------
    slow=lambda g,on:g.evaluate("window.__api=window.__api||api;api=async(a,d)=>{await new Promise(r=>setTimeout(r,500));return __api(a,d)};0" if on else "api=__api;0")
    api('save',{'code':'PST-0004','isNew':True,'d':{'code':'PST-0004','date':'2026-12-06','rcv':'شركة البيان','cur':'$','t':1000,'pd':0,'st':'sent','rows':[],'cols':[],'rcs':[],'ts':1}})
    n4=fresh(A);A.fill('#r_from','شركة البيان');A.fill('#r_amt','300');A.wait_for_timeout(300);A.evaluate("__ts.length=0");slow(A,True);A.dblclick('#bRSave');A.wait_for_function("!RSV",timeout=15000);slow(A,False)
    ok('save pressed twice: one receipt, no alarm',rcs()==[n1,n2,n3,n4] and inv('PST-0004')['pd']==300 and rc(n4)['ver']==2 and not [t for t in A.evaluate('__ts') if 'مستخدم' in t],[rcs(),A.evaluate('__ts'),rc(n4)['ver']])
    n5=fresh(A);A.fill('#r_from','شركة البيان');A.fill('#r_amt','200');A.wait_for_timeout(300);slow(A,True);A.click('#bRSave');A.wait_for_timeout(700);A.evaluate("$('bRNew').click();$('bRNew').click()");A.wait_for_timeout(300)
    ok('a new receipt can start while the last one is being saved',A.evaluate("!!RSV&&!R.opened&&!rv('from')"));A.fill('#r_from','مؤسسة الريان');A.fill('#r_amt','90');A.wait_for_function("!RSV",timeout=15000);slow(A,False);d=rc(n5)
    ok('the one being saved is whole',[d['from'],d['amt'],[(x['inv'],x['amt']) for x in d['alApplied']]]==['شركة البيان','200',[('PST-0004',200)]] and inv('PST-0004')['pd']==500,d)
    ok('and the new one is untouched',[A.input_value('#r_from'),A.input_value('#r_amt'),A.evaluate("R.opened+JSON.stringify(R.alApplied)+DIRTY.r+$('r_no').readOnly")]==['مؤسسة الريان','90','{}truefalse'],A.evaluate("R.opened+JSON.stringify(R.alApplied)+DIRTY.r+$('r_no').readOnly"))
    A.wait_for_timeout(300);n6=A.input_value('#r_no');save(A);ok('saving it pays nothing back',rc(n6)['alApplied']==[] and inv('PST-0004')['pd']==500 and n6 not in(n5,''),[n6,inv('PST-0004')['pd']])
    n7=fresh(A);A.fill('#r_from','شركة البيان');A.fill('#r_amt','100');A.wait_for_timeout(300);slow(A,True);A.click('#bRSave');A.wait_for_timeout(700);A.fill('#r_notes','كُتبت أثناء الحفظ');A.wait_for_timeout(100)
    A.wait_for_function("!RSV",timeout=15000);ok('what is written during a save is not called saved',A.evaluate('DIRTY.r') and rc(n7)['notes']=='');A.click('#bRSave');A.wait_for_timeout(600);A.fill('#r_notes','وهذه أيضاً');A.click('#bRSave');A.wait_for_function("!RSV",timeout=20000);slow(A,False)
    ok('pressing save again during a save keeps the last words',rc(n7)['notes']=='وهذه أيضاً' and not A.evaluate('DIRTY.r') and inv('PST-0004')['pd']==600 and rcs()==[n1,n2,n3,n4,n5,n6,n7],[rc(n7)['notes'],inv('PST-0004')['pd'],rcs()])

    # ---------- دون اتصال ----------
    A.evaluate("rnew()");A.wait_for_timeout(600);A.context.set_offline(True)
    A.fill('#r_from','شركة البيان');A.fill('#r_amt','50');A.fill('#r_no','RC-0050');save(A);ok('offline: kept to be sent',A.evaluate("Object.keys(QS.get()).filter(k=>k.startsWith('rsave')).join()")=='rsave|RC-0050',A.evaluate("Object.keys(QS.get()).join()"))
    ok('its number can still be corrected',A.evaluate("!$('r_no').readOnly"));A.fill('#r_no','RC-0051');save(A)
    ok('the corrected one replaces it',A.evaluate("Object.keys(QS.get()).filter(k=>k.startsWith('rsave')).join()")=='rsave|RC-0051' and A.evaluate("!RCL()['RC-0050']&&!!RCL()['RC-0051']"),A.evaluate("Object.keys(QS.get()).join()"))
    A.context.set_offline(False);A.evaluate("qFlush(true)");A.wait_for_function("!Object.keys(QS.get()).length",timeout=15000);ok('back online: one receipt arrives, not two','RC-0051' in rcs() and 'RC-0050' not in rcs(),rcs())
    A.evaluate("$('r_no').value='RC-0052'");save(A);ok('and once the server has it the number is fixed',A.input_value('#r_no')=='RC-0051' and 'RC-0052' not in rcs(),rcs())
    # الرقم أُخذ على جهاز آخر أثناء الانقطاع
    B=page();login(B);A.evaluate("rnew()");A.wait_for_timeout(600);A.context.set_offline(True);A.fill('#r_from','شركة البيان');A.fill('#r_amt','60');A.fill('#r_no','RC-0060');save(A)
    fresh(B);B.fill('#r_no','RC-0060');B.fill('#r_from','مؤسسة الريان');B.fill('#r_amt','999');save(B);A.context.set_offline(False);A.evaluate("qFlush(true)");A.wait_for_function("(QS.get()['rsave|RC-0060']||{}).err",timeout=15000)
    A.fill('#r_no','RC-0061');save(A);ok('a number taken meanwhile: another one is given, the other receipt stays',float(rc('RC-0061')['t'])==60 and float(rc('RC-0060')['t'])==999 and A.evaluate("!Object.keys(QS.get()).length"),[rcs(),A.evaluate("JSON.stringify(QS.get())")[:200]])

    # الرقم مأخوذ، وضُغط «حفظ» ثانية كما هو: لا يُكتب فوق وصل غيره
    A.evaluate("rnew()");A.wait_for_timeout(600);A.context.set_offline(True);A.fill('#r_from','شركة البيان');A.fill('#r_amt','70');A.fill('#r_no','RC-0070');save(A)
    fresh(B);B.fill('#r_no','RC-0070');B.fill('#r_from','مؤسسة الريان');B.fill('#r_amt','777');save(B);A.context.set_offline(False);n8=save(A)
    ok('saving again on a taken number: the next one is given by itself',n8=='RC-0071' and float(rc(n8)['t'])==70 and rc('RC-0070')['from']=='مؤسسة الريان' and A.evaluate("!Object.keys(QS.get()).length&&!RCL()['RC-0070']"),[n8,rc('RC-0070')['from'],A.evaluate("JSON.stringify(QS.get())")[:200]])
    # الوصل وصل إلى الخادم وضاع الرد، ثم انقطع الاتصال
    n9=fresh(A);A.fill('#r_from','شركة البيان');A.fill('#r_amt','80');A.wait_for_timeout(300);p0=inv('PST-0004')['pd']
    A.evaluate("window.__f=fetch;window.__k=0;fetch=async(u,o)=>{if(__k)throw new TypeError('Failed to fetch');if(/\"a\":\"rsave\"/.test(String(o&&o.body))){__k=1;await __f(u,o);throw new TypeError('Failed to fetch')}return __f(u,o)};0");save(A)
    ok('answer lost: waiting to be sent',A.evaluate("n=>rPend(n)",n9));A.evaluate("fetch=__f;0");save(A)
    ok('saved again: the same receipt, not another, and its payment arrives once',rcs().count(n9)==1 and max(rcs())==n9 and inv('PST-0004')['pd']==p0+80 and A.evaluate("!Object.keys(QS.get()).length&&$('r_no').readOnly"),[n9,rcs()[-3:],inv('PST-0004')['pd'],p0])

    # الاتصال عاد بين خطوتي الحفظ، والرقم أُخذ على جهاز آخر: لا يُكتب فوق وصل غيره، ثم يُعطى رقماً وتُنسب إليه دفعته
    fresh(B);B.fill('#r_no','RC-0090');B.fill('#r_from','مؤسسة الريان');B.fill('#r_amt','888');save(B)
    A.evaluate("rnew()");A.wait_for_timeout(600);A.fill('#r_from','شركة البيان');A.fill('#r_amt','60');A.fill('#r_no','RC-0090');A.wait_for_timeout(300)
    A.evaluate("window.__k=0;fetch=async(u,o)=>{if(!__k&&/\"a\":\"rsave\"/.test(String(o&&o.body))){__k=1;throw new TypeError('Failed to fetch')}return __f(u,o)};0");A.click('#bRSave');A.wait_for_function("!RSV&&!QBUSY",timeout=15000);A.wait_for_timeout(300)
    ok('back online half way: the receipt of the other device is not overwritten',rc('RC-0090')['from']=='مؤسسة الريان' and A.evaluate("!!(QS.get()['rsave|RC-0090']||{}).err&&!$('r_no').readOnly"),[rc('RC-0090')['from'],A.evaluate("JSON.stringify(QS.get())")[:200]])
    A.evaluate("fetch=__f;0");x=save(A);i=inv('PST-0004');ok('and the next save gives it a number of its own, and its payment goes with it',x=='RC-0091' and rc(x)['alApplied'][0]['amt']==60 and i['pd']==p0+140 and x in i['rcs'] and 'RC-0090' not in i['rcs'] and A.evaluate("!Object.keys(QS.get()).length"),[x,i['pd'],p0,i['rcs']])
    # الطابور يرسل الوصل، وضُغط «حفظ» في اللحظة نفسها
    n=len(rcs());A.evaluate("rnew()");A.wait_for_timeout(600);A.context.set_offline(True);A.fill('#r_from','شركة البيان');A.fill('#r_amt','40');y=save(A);A.evaluate("QBUSY=true");A.context.set_offline(False);A.wait_for_timeout(200)
    A.evaluate("fetch=async(u,o)=>{const r=await __f(u,o);if(/\"a\":\"rsave\"/.test(String(o&&o.body)))await new Promise(k=>setTimeout(k,300));return r};QBUSY=false;qFlush();0");A.wait_for_timeout(100);A.click('#bRSave');A.wait_for_function("!RSV&&!QBUSY",timeout=15000);A.evaluate("fetch=__f;0")
    ok('sent by itself and saved by hand at the same moment: one receipt',len(rcs())==n+1 and rc(y)['alApplied'][0]['amt']==40 and A.evaluate("R.opened")==y,[rcs()[-3:],y,A.evaluate("R.opened")])
    # وصل محفوظ عُدّل دون اتصال، وعُدّل على جهاز آخر أيضاً
    A.context.set_offline(True);A.fill('#r_notes','من الجهاز الأول');save(A);B.evaluate("k=>gsGo('rc',k)",y);B.wait_for_function("k=>R.opened===k",arg=y);B.fill('#r_notes','من الجهاز الثاني');save(B)
    A.context.set_offline(False);A.wait_for_timeout(300);A.evaluate("qFlush()");A.wait_for_function("!QBUSY");A.wait_for_timeout(200)
    ok('changed on two devices: nothing is overwritten in silence',rc(y)['notes']=='من الجهاز الثاني' and A.evaluate("k=>!!(QS.get()['rsave|'+k]||{}).err",y),[rc(y)['notes'],A.evaluate("JSON.stringify(QS.get())")[:300]])
    A.click('#bRSave');A.wait_for_function("!RSV");A.wait_for_timeout(300);ok('the current copy is loaded, and nothing is left waiting',A.input_value('#r_notes')=='من الجهاز الثاني' and A.evaluate("!Object.keys(QS.get()).length"),[A.input_value('#r_notes'),A.evaluate("JSON.stringify(QS.get())")[:200]])

    # أُغلق ثم فُتح دون اتصال من نسخة هذا الجهاز، وعُدّل مرتين: يصل بلا تعارض كاذب
    A.evaluate("rnew()");A.wait_for_timeout(500);A.context.set_offline(True)
    for t in('الأولى','الثانية'):reopen(A,x);A.fill('#r_notes',t);save(A);A.evaluate("rnew()")
    A.context.set_offline(False);A.wait_for_timeout(200);A.evaluate("qFlush(true)");A.wait_for_function("!QBUSY");A.wait_for_timeout(200);ok('closed, opened again offline and edited twice: it arrives',rc(x)['notes']=='الثانية' and A.evaluate("!Object.keys(QS.get()).length"),[rc(x)['notes'],A.evaluate("JSON.stringify(QS.get())")[:300]])

    # ---------- ملف المشاركة: وصل بلا بضاعة أعرض من ارتفاعه، وكان يُقصّ نصفه ----------
    size=A.evaluate('''async()=>{let o;const cdn=[...document.querySelectorAll('script[src*="cdnjs"]')];for(const u of['https://cdnjs.cloudflare.com/ajax/libs/html2canvas/1.4.1/html2canvas.min.js','https://cdnjs.cloudflare.com/ajax/libs/jspdf/2.5.1/jspdf.umd.min.js'])if(!cdn.some(s=>s.src===u)){const s=document.createElement('script');s.type='text/plain';s.src=u;document.head.append(s)}
      window.html2canvas=async e=>{const r=e.getBoundingClientRect(),c=document.createElement('canvas');c.width=r.width*2;c.height=r.height*2;return c};window.jspdf={jsPDF:function(x){o=x;['addImage','link','setFontSize','text','addPage'].forEach(k=>this[k]=()=>{})}};
      const T=async()=>{await makePdf();return[o.format[0]>o.format[1],o.orientation]};const a=await T();R.items=Array.from({length:14},(_,i)=>({d:'صنف '+i,q:1,w:2}));rid('type').value='both';rdraw();const b=await T();rid('page').value='a4';rid('page').dispatchEvent(new Event('change',{bubbles:true}));await makePdf();return JSON.stringify([a,b,o.format,o.orientation])}''')
    ok('shared file: the page is as wide as the receipt',size=='[[true,"l"],[false,"p"],"a4","p"]',size)

    # ---------- سطر أسفل الأوراق ----------
    P='+90 555 123 45 67';A.evaluate("setMode('i');newInv()");A.wait_for_timeout(400);h0=A.evaluate("document.querySelector('#sheet footer').offsetHeight")
    A.fill('#foot',FOOT);order=lambda g,s:g.evaluate(ORDER,[s,P])
    for lang in('ar','ae','at','en','tr'):
        A.evaluate("l=>{setMode('r');setLang(l)}",lang);A.wait_for_timeout(200);ok('receipt '+lang+': the phone reads from the left',order(A,'#rpaper .rc-ft')==P,order(A,'#rpaper .rc-ft'))
        if lang=='ar':shot(A,'site-3-foot','#rpaper .rc');t=A.inner_text('#rpaper .rc-ft');ok('the rest of the line is as it was written',FOOT in t.replace('\u2066','').replace('\u2069',''),t);ok('a number inside a link is left alone',A.evaluate("!/wa\\.me\\/<bdi/.test($('rpaper').innerHTML)"))
        A.evaluate("sOpen('c1')");A.wait_for_function("S.mode==='s'&&!!document.querySelector('#spaper .st-ft')");A.wait_for_timeout(300);ok('statement '+lang,order(A,'#spaper .st-ft')==P,order(A,'#spaper .st-ft'))
        A.evaluate("loadAll().then(()=>noteView('CN-0001',Object.assign({code:'CN-0001'},ALL.I['CN-0001'])))");A.wait_for_timeout(500);ok('other papers '+lang,order(A,'#spaper .st-ft')==P,order(A,'#spaper .st-ft'))
    A.evaluate("setLang('ar')")
    # الفاتورة: الحقل للكتابة، وما يُعرض ويُطبع فوقه نص منسَّق
    A.evaluate("setMode('i');newInv()");A.wait_for_timeout(400);see="[getComputedStyle($('footV')).display,getComputedStyle($('foot')).color].join()"
    ok('invoice: the phone reads from the left',order(A,'#sheet footer')==P and A.evaluate(see)=='block,rgba(0, 0, 0, 0)',A.evaluate(see));shot(A,'site-4-invoice','#sheet footer')
    A.click('#foot');ok('while writing, the field itself is seen',A.evaluate(see).startswith('none,rgb(') and A.input_value('#foot')==FOOT,A.evaluate(see))
    A.emulate_media(media='print');ok('printed: the formatted line, even while writing',A.evaluate(see)=='block,rgba(0, 0, 0, 0)',A.evaluate(see));A.emulate_media(media='screen');A.evaluate("document.activeElement.blur()")
    A.fill('#foot','');A.evaluate("document.activeElement.blur()");ok('empty: the hint is back, and the height never changed',A.evaluate("$('footV').innerHTML")=='' and A.evaluate("document.querySelector('#sheet footer').offsetHeight")==h0)
    ok('no page errors',not errs,errs);b.close()
