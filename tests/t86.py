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

    # ---------- الختم والطباعة وملف المشاركة ----------
    LONG='أجور شحن بحري لحاوية أربعين قدماً من ميناء مرسين إلى ميناء جدة الإسلامي مع التخليص والمناولة'
    A.evaluate("""async L=>{const cols=DEF();cols.splice(2,0,{id:'dp',l:'نسبة الخدمة',e:'Service',tr:'Hizmet',t:'pct',s:1,v:1,a:'ship',custom:1});
      const base={date:'2025-06-01',due:'2025-06-15',rcv:'مؤسسة الريان',cur:'$',st:'partial',pd:0,cols,rcs:[],notes:'الأسعار لا تشمل التأمين.\\nالدفع خلال 14 يوماً.',sb:true,bk:[true,false,false,true],lang:'ar',ts:Date.now()};
      const R=n=>[...Array(n)].map((_,i)=>i?{name:'بند '+(i+1),ship:'120'}:{name:L,ship:'500',dp:'10',disc:'-5'}),t=async(code,n,o)=>{const r=R(n);await api('save',{code,isNew:true,d:Object.assign({},base,{code,rows:r,t:545+120*(n-1)},o||{})})};
      await t('PST-0060',3);await t('PST-0061',60);await t('PST-0062',2,{lang:'en',st:'paid',rphone:'+90 555 000 00 01'})}""",LONG)
    # بديلان عن مكتبتي الصور وPDF (لا إنترنت في الاختبار): يسجّلان ما يُرسم وعلى أي صفحة
    LIB="""()=>{for(const u of['https://cdnjs.cloudflare.com/ajax/libs/html2canvas/1.4.1/html2canvas.min.js','https://cdnjs.cloudflare.com/ajax/libs/jspdf/2.5.1/jspdf.umd.min.js'])if(!document.querySelector('script[src="'+u+'"]')){const s=document.createElement('script');s.type='text/plain';s.src=u;document.head.append(s)}
      window.html2canvas=async(e,o)=>{if(o.onclone)o.onclone(document,e);const W=window.__pdf=o.y?__pdf:{calls:[],text:e.innerText,pages:1,links:[],ctl:[...e.querySelectorAll('input,select,textarea')].filter(x=>x.offsetWidth&&x.id!=='foot').length};const r=e.getBoundingClientRect(),c=document.createElement('canvas'),h=o.height||r.height;W.calls.push([o.y||0,h]);c.width=Math.ceil(r.width*2);c.height=Math.ceil(h*2);return c};
      window.jspdf={jsPDF:function(){const p=n=>this[n]=()=>{};['addImage','setFontSize','text'].forEach(p);this.addPage=()=>{__pdf.pages++};this.link=(x,y,w,h)=>{__pdf.links.push([__pdf.pages,y+h])};this.output=()=>new Blob(['x'])}}}"""
    HINT=('اختياري','اكتب ملاحظاتك','PST-0001','0.00\n0.00\n0.00','Aa','#','ƒ')
    BOX="(q=>{const r=document.querySelector(q).getBoundingClientRect();return [r.left,r.top,r.right,r.bottom]})"
    apart=lambda g,a,b:g.evaluate("([a,b])=>{const f=%s,x=f(a),y=f(b);return x[2]<=y[0]+1||y[2]<=x[0]+1||x[3]<=y[1]+1||y[3]<=x[1]+1}"%BOX,[a,b])
    clear=lambda g:g.is_visible('#paidStamp') and all(apart(g,'#paidStamp',x) for x in('#billTo','#sheet header img','#sheet .title'))
    def paper(g,t):return [x for x in HINT if x in t]+[x for x in(LONG,'2025-06-01','2025-06-15','الأسعار لا تشمل التأمين.\nالدفع خلال 14 يوماً.','10\n%') if x not in t]
    PRINT="()=>window.dispatchEvent(new Event('beforeprint'))";AFTER="()=>window.dispatchEvent(new Event('afterprint'))"
    pages=lambda g:g.pdf(prefer_css_page_size=True,print_background=True).count(b'/Type /Page\n')   # يطلق المتصفح beforeprint وafterprint بنفسه
    A.evaluate(LIB);reopen(A,'PST-0060');v0=A.evaluate("JSON.stringify(Object.assign(snap(),{ts:0}))")
    ok('stamp: between the logo and the title, over nothing',clear(A));shot(A,'b1-stamp','#sheet header')
    A.evaluate(PRINT);A.emulate_media(media='print');t=A.inner_text('#sheet');ok('print: the values alone, whole, with plain dates',paper(A,t)==[],[paper(A,t),t[:600]])
    ok('print: no boxes to type in',A.evaluate("[...document.querySelectorAll('#sheet input,#sheet select,#sheet textarea')].filter(x=>x.offsetWidth&&x.id!=='foot').length")==0)
    ok('print: nothing is cut off',A.evaluate("[...document.querySelectorAll('#sheet .pv')].filter(x=>x.scrollWidth>x.clientWidth+1).length")==0 and clear(A));shot(A,'b2-print','#sheet')
    ok('print: a minus stays in front of its number',A.evaluate("getComputedStyle(document.querySelector('#rows .t')).direction")=='ltr' and '-5' in t,t[:300])
    A.emulate_media(media='screen');A.evaluate(AFTER);ok('after printing the form is as it was',A.evaluate("!document.querySelector('.pv')&&!document.body.classList.contains('paper')&&$('rcv').offsetWidth>0&&document.querySelector('#sheet .title h1').innerHTML==='INVOICE'") and A.evaluate("JSON.stringify(Object.assign(snap(),{ts:0}))")==v0)
    A.evaluate("()=>makePdf().then(()=>1)");t=A.evaluate("__pdf.text");ok('shared file: the same, without the hints of empty fields',paper(A,t)==[] and A.evaluate("__pdf.ctl")==0,[paper(A,t),t[:600]])
    ok('and the form is as it was',A.evaluate("!document.querySelector('.pv')&&document.body.className.indexOf('cap')<0&&$('rcv').offsetWidth>0"))
    # فاتورة طويلة: حدود الصفحات لا تقطع سطراً ولا صفّاً ولا بيانات البنك
    reopen(A,'PST-0061');A.evaluate("()=>makePdf().then(()=>1)");n=A.evaluate("__pdf.pages");L=A.evaluate("__pdf.links")
    G=A.evaluate("""()=>{document.body.classList.add('cap');paper(1);document.documentElement.style.setProperty('--z',1);const sh=$('sheet'),T=sh.getBoundingClientRect().top,g=pdfGeo(sh,false),cut=g.pg.slice(0,-1).map(p=>p.b),bad=[],w=document.createTreeWalker(sh,4),rg=document.createRange();
      while(w.nextNode()){if(!w.currentNode.data.trim())continue;rg.selectNodeContents(w.currentNode);for(const r of rg.getClientRects())cut.forEach(c=>{if(r.top-T<c-1&&r.bottom-T>c+1)bad.push(w.currentNode.data)})}
      ['#rows tr','#bank','.grand','.sig','.field'].forEach(q=>sh.querySelectorAll(q).forEach(e=>{const r=e.getBoundingClientRect();cut.forEach(c=>{if(r.top-T<c-1&&r.bottom-T>c+1)bad.push(q)})}));
      const end=Math.max(...[...sh.querySelectorAll('footer *')].map(e=>e.getBoundingClientRect().bottom-T)),r={bad,h:end,n:g.pg.length,hd:g.pg.map(p=>p.hd.length),join:g.pg.every((p,i)=>!i||p.a===g.pg[i-1].b),all:g.pg[g.pg.length-1].b>=end-1,cap:g.pg.every(p=>p.b-p.a+p.hd.reduce((s,h)=>s+h.h,0)<=297*96/25.4)};
      document.body.classList.remove('cap');paper(0);fitZoom();return r}""")
    ok('long invoice: pages end between lines, rows and boxes, and nothing is lost',not G['bad'] and G['join'] and G['all'] and G['cap'] and n==G['n']>2,[G,n])
    ok('the heads of the columns are repeated while the table goes on',G['hd'][:3]==[0,1,1],G['hd']);ok('links are on the page they are drawn on',bool(L) and all(1<=p<=n and y<=297 for p,y in L),L)
    # ورقة أطول مما يرسمه الجهاز دفعة واحدة (كشف طويل على آيفون): كانت تُرسل صفحات بيضاء
    n1=len(A.evaluate("__pdf.calls"));A.evaluate("()=>{const f=canvasMax;canvasMax=()=>4600;return makePdf().finally(()=>{canvasMax=f}).then(()=>1)}");C=A.evaluate("__pdf.calls")
    ok('a paper the device cannot draw at once is drawn in parts, and none is missing',n1==1 and len(C)>1 and C[0][0]==0 and all(h*2<=4600 for _,h in C) and all(a[0]+a[1]>=b[0]-.5 for a,b in zip(C,C[1:])) and C[-1][0]+C[-1][1]>=G['h']-1 and A.evaluate("__pdf.pages")==n,[n1,C,G['h'],A.evaluate("__pdf.pages"),n])
    ok('the size it can draw is measured on the device itself',A.evaluate("()=>{const a=canvasMax(1588,90000),b=canvasMax(1588,3000),P=CanvasRenderingContext2D.prototype,g=P.getImageData;P.getImageData=()=>({data:[0,0,0,0]});const c=canvasMax(1588,90000);P.getImageData=()=>{throw 1};const d=canvasMax(1588,90000);P.getImageData=g;return [a,b,c,d]}")==[32000,10516,10516,10516])
    ok('print: no more pages than the small print needed',pages(A)<=4,pages(A));reopen(A,'PST-0060');ok('print: two pages at most for a short one with bank details',pages(A)<=2)
    ok('print: totals are not repeated on every page',(A.emulate_media(media='print'),A.evaluate("getComputedStyle(document.querySelector('#tbl tfoot')).display"),A.emulate_media(media='screen'))[1]=='table-row-group')
    reopen(A,'PST-0062');A.evaluate(PRINT);A.emulate_media(media='print');t=A.inner_text('#sheet');ok('English: stamp in place, codes next to their labels',clear(A) and A.evaluate("Math.abs($('rphone').closest('.field').querySelector('.pv bdi').getBoundingClientRect().left-$('rphone').closest('.field').querySelector('label').getBoundingClientRect().left)<2") and 'Receipts' not in t and 'الوصولات' not in t,t[:300]);A.emulate_media(media='screen');A.evaluate(AFTER)
    # على الجوال
    M=page(390,844,is_mobile=True,has_touch=True);login(M);M.evaluate(LIB);reopen(M,'PST-0060');ok('phone: the stamp covers nothing either',clear(M) and M.evaluate("document.documentElement.scrollWidth<=innerWidth"));shot(M,'b3-phone')
    B=M.evaluate("[...document.querySelectorAll('.pb')].filter(e=>e.offsetWidth&&!e.innerText.trim()&&![...e.querySelectorAll('svg')].some(i=>i.getBoundingClientRect().width)).map(e=>e.id)");ok('phone: every button in the bar shows what it is',B==[] and M.is_visible('#bCo svg'),B)
    M.click('#rows .mhb >> nth=0',timeout=5000);M.wait_for_timeout(200);ok('phone: an issued invoice opens its items too, without the keyboard',M.evaluate("document.querySelector('#rows tr.mc').dataset.o==='1'&&document.activeElement.tagName!=='INPUT'"));M.click('#mfPv',timeout=5000);M.wait_for_timeout(300);t=M.inner_text('#sheet');ok('phone: the preview is the paper that will be printed',paper(M,t)==[],[paper(M,t),t[:400]]);shot(M,'b4-preview');M.click('#mfBack');M.wait_for_timeout(200);ok('phone: back to the form',M.evaluate("!document.querySelector('.pv')&&$('rcv').offsetWidth>0"))
    # ملف جهز ولم يُشارك لا يُرسل باسم فاتورة أخرى
    M.evaluate("()=>{window.__sh=[];let k=0;navigator.canShare=()=>true;navigator.share=async o=>{if(!k++)throw new DOMException('x','NotAllowedError');__sh.push(o.files[0].name)}}")
    M.evaluate("sharePdf()");M.wait_for_function("pendingPdf");reopen(M,'PST-0062');M.evaluate("sharePdf()");M.wait_for_function("__sh.length");ok('a file waiting for a second tap is not sent for another invoice',M.evaluate("__sh")[0].startswith('PST-0062') and M.evaluate("!pendingPdf"),M.evaluate("__sh"))

    ok('no page errors',not errs,errs[:3]);b.close()
