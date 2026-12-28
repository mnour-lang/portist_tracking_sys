# مستندات الحمولات والشحنات: الإضافة من ملف أو من صور تُجمع في PDF، العرض والتنزيل، المطلوب وما ينقص، بقاؤها مع حمولة المستودع، الصلاحيات، النسخة الاحتياطية والتصفير، واللغات والجوال
import re,sys,json,base64,os,tempfile
from playwright.sync_api import sync_playwright
BASE='http://localhost:%s'%(sys.argv[1] if len(sys.argv)>1 else '8790')
SHOTS=os.environ.get('SHOTS','')
ok=lambda n,v,x='':print(('PASS ' if v else 'FAIL ')+n+('' if v else '  '+str(x)[:400]))
def login(pg,user,pw,setup=False):
    pg.goto(BASE);pg.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    if setup:
        pg.fill('#lgName','نور');pg.fill('#lgPass2',pw);pg.fill('#lgKey','k')
    pg.fill('#lgUser',user);pg.fill('#lgPass',pw);pg.click('#lgGo');pg.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);pg.wait_for_timeout(1200)
WA="window.__ts=[];{const _t0=toast;toast=function(m,k){__ts.push(m);return _t0.apply(this,arguments)}};0"
SEED="""async()=>{
 const U=(id,name,user,perms,o)=>{const salt=newSalt();return api('usave',{user:Object.assign({id,name,user,salt,hash:pwHash(salt,'secret2'),perms,active:true,ts:Date.now()},o||{})})};
 await U('op','سمير','samir',['ship']);await U('st','هدى','huda',['wh']);await U('dl','خالد','khaled',['deliver']);await U('ac','ريم','reem',['inv','cost']);await U('cu','بوابة','portal',[],{role:'cust',custIds:['c1']});
 const R=(id,code,cu,cc,ci,goods)=>({id,code,date:'2026-12-01',cu,cc,ci,snP:'',snA:'',rcN:'أبو عمر',rcP:'0933',rcC:'دمشق',rcA:'المزة',nt:'',goods,lines:[{n:'10',u:'كرتون',l:'50',w:'40',h:'40',kg:'120'}],pk:10,cbm:.8,kg:120,pr:'',pcu:'$',pd:'',ship:'',cons:'',ts:1});
 await api('kvput',{ops:[{k:'pst_cust',id:'c1',v:{id:'c1',name:'مؤسسة الريان',code:'RY-01',aliases:[],ts:1}},{k:'pst_cust',id:'c2',v:{id:'c2',name:'شركة البيان',code:'BN-02',aliases:[],ts:1}},{k:'pst_wh',id:'w1',v:R('w1','RY-01-001','مؤسسة الريان','RY-01','c1','أقمشة')},{k:'pst_wh',id:'w2',v:R('w2','BN-02-001','شركة البيان','BN-02','c2','أدوات')}]});
 const C=(id,cust,goods,pk,o)=>Object.assign({id,cust,goods,pk,cbm:'2.5',kg:'300',sm:'',inv:'',dl:[]},o||{});
 await api('shsave',{code:'SH-0001',isNew:true,d:{code:'SH-0001',st:'ld',mode:'sea',bl:'MEDU4412087',cont:'MSKU7781203',car:'MSC',from:'مرسين',to:'اللاذقية',sd:'2026-12-02',eta:'2027-01-20',cur:'$',freight:'4000',notes:'',hist:[{st:'ld',date:'2026-12-02'}],costs:[],cons:[C('k1','مؤسسة الريان','أقمشة قطنية','40'),C('k2','شركة البيان','أدوات','10',{wid:'w2',wcode:'BN-02-001'}),C('k3','معرض السلام','مفروشات','60')]}});
 kvUI(await kvPull());await loadAll();await shLoad();return Object.keys(SHS.get()).length}"""
PDF=b'%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]>>endobj\nxref\n0 4\n0000000000 65535 f \n0000000009 00000 n \n0000000052 00000 n \n0000000101 00000 n \ntrailer<</Size 4/Root 1 0 R>>\nstartxref\n164\n%%EOF\n'
IMG="""([w,h,t])=>{const c=document.createElement('canvas');c.width=w;c.height=h;const x=c.getContext('2d');x.fillStyle='#fff';x.fillRect(0,0,w,h);x.fillStyle='#223';x.font='64px sans-serif';x.fillText(t,60,140);for(let i=0;i<20;i++)x.fillRect(60,220+i*50,w-120-(i%4)*90,6);return c.toDataURL('image/png').split(',')[1]}"""
SAVE="""async()=>{const r=[];for(let i=0;i<DC.v.x.parts;i++)r.push((await api('dcget',{id:DC.v.x.id,n:i})).d);return r}"""
def pdfcheck(b):   # بنية الملف الذي يكتبه الموقع: كل عنوان في جدول xref يشير إلى عنصره
    n=int(re.search(rb'startxref\n(\d+)',b).group(1));L=b[n:].split(b'\n');N=int(L[1].split()[1])
    return b[n:n+4]==b'xref' and all(b[int(L[2+i][:10]):].startswith(b'%d 0 obj'%i) for i in range(1,N)) and all(len(L[2+i])==19 for i in range(N))
with sync_playwright() as p:
    b=p.chromium.launch();errs=[];T=tempfile.mkdtemp()
    def page(w=1360,h=900,**k):
        g=b.new_context(viewport={'width':w,'height':h},accept_downloads=True,**k).new_page();g.on('pageerror',lambda e:errs.append(str(e)));g.on('dialog',lambda d:d.accept());return g
    def f(name,data):
        q=os.path.join(T,name);open(q,'wb').write(data);return q
    def shot(g,n):
        if SHOTS:g.wait_for_timeout(350);g.screenshot(path='%s/%s.png'%(SHOTS,n))
    A=page();login(A,'admin@portist.com','secret1',True);A.evaluate(WA);ok('seed',A.evaluate(SEED)==1)
    im=lambda w,h,t:base64.b64decode(A.evaluate(IMG,[w,h,t]))
    inv=f('invoice.pdf',PDF);p1=f('p1.png',im(1600,2200,'PAGE 1'));p2=f('p2.png',im(2400,1500,'PAGE 2'))
    big=f('big.pdf',b'%PDF-1.7\n'+bytes(range(256))*27000);bad=f('list.xlsx',b'PK\x03\x04');huge=f('huge.pdf',b'%PDF-1.7\n'+b'\0'*15000000)
    row=lambda i:A.locator('#shCons tbody tr').nth(i).locator('[data-dco=open]')
    ts=lambda g=A:g.evaluate('__ts.splice(0)')
    A.evaluate("shEdit('SH-0001')");A.wait_for_selector('#shCons [data-dco=open]')
    ok('a documents button for every consignment and one for the shipment',A.locator('#shCons [data-dco=open]').count()==3 and A.inner_text('#sh_dc').strip()=='مستندات')
    # ملف PDF لحمولة، مع رقمه وتاريخه
    row(0).click();A.wait_for_selector('#mDc.on .dcE');ok('empty to begin with','مستندات الحمولة — SH-0001' in A.inner_text('#dcT') and 'مؤسسة الريان' in A.inner_text('#dcBody') and A.locator('.dcG').count()==1);shot(A,'site-1-empty')
    A.click('.dcG [data-dco=add]');A.click('#dc_go');ok('the type comes first',ts()[-1]=='اختر نوع المستند')
    A.click('[data-dco=kind][data-k=inv]');A.click('#dc_go');ok('then the file',ts()[-1]=='أضف ملف المستند أو صوره أولاً')
    A.set_input_files('#dcFile',bad);A.wait_for_function('__ts.length>0');ok('only PDF and images','PDF' in ts()[-1])
    A.set_input_files('#dcFile',[inv,p1]);A.wait_for_function('__ts.length>0');ok('a PDF and images together are not one document','ملف PDF واحداً' in ts()[-1])
    A.set_input_files('#dcFile',huge);A.wait_for_function('__ts.length>0');ok('over 15 MB is refused before sending','15' in ts()[-1] and A.locator('.dcPf').count()==0)
    A.fill('#dc_no','INV-7781');A.fill('#dc_date','2026-12-02');A.set_input_files('#dcFile',inv);A.wait_for_selector('.dcPf');ok('what was typed stays after choosing the file',A.input_value('#dc_no')=='INV-7781' and A.input_value('#dc_date')=='2026-12-02' and 'invoice.pdf' in A.inner_text('.dcPf'));shot(A,'site-2-form-pdf')
    A.click('#mDc .mh [data-close]');row(0).click();A.wait_for_selector('.dcPf');ok('closing by mistake loses nothing',A.input_value('#dc_no')=='INV-7781')
    A.click('#dc_go');A.wait_for_selector('.dcR[data-id]');t=A.inner_text('.dcR[data-id]');ok('added: type, number, date, by whom',all(x in t for x in['فاتورة البضاعة','INV-7781','2026-12-02','نور']) and 'تمت إضافة المستند' in ts())
    ok('its count is on the buttons at once',row(0).inner_text().strip()=='مستندات (1)' and A.inner_text('#sh_dc').strip()=='مستندات (1)' and row(1).inner_text().strip()=='مستندات')
    # صور صفحات تُجمع في PDF واحد
    A.click('.dcG [data-dco=add]');A.click('[data-dco=kind][data-k=dec]');A.set_input_files('#dcFile',[p1,p2]);A.wait_for_function("document.querySelectorAll('.dcFz .ph').length===2")
    A.set_input_files('#dcFile',p1);A.wait_for_function("document.querySelectorAll('.dcFz .ph').length===3");A.click('.dcX[data-i="0"]');ok('pages: more can be added, any can be removed',A.locator('.dcFz .ph').count()==2);shot(A,'site-3-form-pages')
    A.fill('#dc_no','34120100IM00771');A.click('#dc_go');A.wait_for_function("document.querySelectorAll('.dcR[data-id]').length===2")
    A.locator('.dcR[data-id]').nth(1).click();A.wait_for_selector('#mDcV.on [data-dco=dl]:not([disabled])')
    with A.expect_download() as d:A.click('[data-dco=dl]')
    x=open(d.value.path(),'rb').read();ok('two pictures = a sound PDF of two pages, each in its own direction',pdfcheck(x) and b'/Count 2' in x and b'/MediaBox[0 0 842 595]' in x and b'/MediaBox[0 0 595 842]' in x and x.count(b'/DCTDecode')==2,x[:300]);open(os.path.join(T,'pages.pdf'),'wb').write(x)
    if SHOTS:open(SHOTS+'/pages.pdf','wb').write(x)
    ok('the downloaded file is named after the customer, the type and the number',d.value.suggested_filename=='مؤسسة الريان - البيان الجمركي - 34120100IM00771.pdf',d.value.suggested_filename)
    ok('opened inside the site or by a button, whichever the browser can',A.evaluate("!!document.querySelector(navigator.pdfViewerEnabled?'#dcVB iframe':'#dcVB a[target=_blank]')"));shot(A,'site-4-view');A.click('#mDcV .mh [data-close]')
    # صورة واحدة تبقى صورة
    A.click('.dcG [data-dco=add]');A.click('[data-dco=kind][data-k=oth]');A.fill('#dc_t','شهادة صحية');A.set_input_files('#dcFile',p1);A.wait_for_selector('.dcFz .ph');A.click('#dc_go');A.wait_for_function("document.querySelectorAll('.dcR[data-id]').length===3")
    A.locator('.dcR[data-id]').nth(2).click();A.wait_for_selector('#dcVB img');A.wait_for_function("document.querySelector('#dcVB img').naturalWidth>0");ok('a single picture stays a picture, with the name written for it',A.evaluate("document.querySelector('#dcVB img').naturalHeight")==2200 and A.inner_text('#dcVT')=='شهادة صحية');shot(A,'site-5-view-image')
    # تعديل البيانات والحذف
    A.click('[data-dco=edit]');A.wait_for_selector('#dc_t');ok('details are edited without the file',A.input_value('#dc_t')=='شهادة صحية' and A.locator('.dcFz').count()==0);A.click('[data-dco=kind][data-k=coo]');A.fill('#dc_no','C-9');A.click('#dc_go');A.wait_for_function("/شهادة المنشأ/.test((document.querySelectorAll('.dcR[data-id]')[2]||{}).innerText)")
    A.locator('.dcR[data-id]').nth(2).click();A.wait_for_selector('#dcVB img');A.click('[data-dco=del]');ok('delete asks first',A.locator('[data-dco=del]').inner_text()=='تأكيد الحذف؟' and A.locator('.dcR[data-id]').count()==3);A.click('[data-dco=del]');A.wait_for_function("document.querySelectorAll('.dcR[data-id]').length===2");ok('deleted everywhere',A.locator('#mDcV.on').count()==0 and row(0).inner_text().strip()=='مستندات (2)' and A.evaluate("api('dclist',{ship:'SH-0001'}).then(j=>j.items.length)")==2)
    # ملف كبير على أجزاء، وانقطاع في وسطه
    A.click('.dcG [data-dco=add]');A.click('[data-dco=kind][data-k=pl]');A.set_input_files('#dcFile',big);A.wait_for_selector('.dcPf');n=[0]
    def cut(r):
        if '"a":"dcadd"' in (r.request.post_data or ''):
            n[0]+=1
            if 2<=n[0]<=4:r.abort();return
        r.continue_()
    A.route('**/api',cut);ts();A.click('#dc_go');A.wait_for_function("__ts.some(x=>/لم يُحفظ المستند/.test(x))",timeout=20000);ok('connection lost in the middle: said plainly, the form stays, nothing half-added is shown',A.locator('.dcPf').count()==1 and A.evaluate("api('dclist',{ship:'SH-0001'}).then(j=>j.items.length)")==2)
    A.click('#dc_go');A.wait_for_function("document.querySelectorAll('.dcR[data-id]').length===3",timeout=20000);A.unroute('**/api');ok('saving again goes on from the part that failed',n[0]==6,n)
    A.locator('.dcR[data-id]').nth(2).click();A.wait_for_selector('#mDcV.on [data-dco=dl]:not([disabled])',timeout=20000);r=A.evaluate(SAVE);ok('a 7 MB file comes back identical, in 3 parts',len(r)==3 and b''.join(base64.b64decode(z) for z in r)==open(big,'rb').read());A.click('#mDcV .mh [data-close]')
    # المطلوب وما ينقص
    A.click('#mDc .mh [data-close]');row(2).click();A.wait_for_selector('.dcE');A.click('[data-dco=need]');A.click('[data-dco=tog][data-k=inv]');A.wait_for_function("DC.miss.length===1");A.click('[data-dco=tog][data-k=dec]');A.wait_for_function("DC.miss.length===1&&DC.miss[0].k.length===2")
    ok('required and missing: in the window and on the buttons',A.locator('.dcR.lack').count()==2 and 'ينقص 2' in row(2).inner_text() and 'ينقص 2' in A.inner_text('#sh_dc'));shot(A,'site-6-required')
    A.click('#mDc .mh [data-close]');ok('and in the shipment page','معرض السلام' in A.inner_text('#shDcW') and 'البيان الجمركي' in A.inner_text('#shDcW'));A.evaluate("scrollTo(0,0)");shot(A,'site-7-shipment');ts()
    A.click('#sh_next');ok('leaving without them warns and does not stop',A.evaluate("SH.st")=='tr' and any('مستندات مطلوبة لم تُضف بعد' in x and 'معرض السلام' in x for x in ts()));A.click('#sh_save');A.wait_for_function("SHS.get()['SH-0001'].st==='tr'");A.wait_for_timeout(500)
    A.evaluate("SHV='b';shOpen()");A.wait_for_selector('#shBoard .dcM');ok('the board card says that documents are missing','ينقصها مستندات' in A.inner_text('#shBoard .kbK'));A.evaluate("TODO.sh=true;shDraw()");ok('and the to-do list opens the place',A.locator('#shTodo [data-tq^="dc:"]').count()==1);shot(A,'site-8-todo')
    A.evaluate("document.querySelectorAll('#shTodo details').forEach(d=>d.open=true)");A.click('#shTodo [data-tq^="dc:"]');A.wait_for_selector('.dcR.lack');A.locator('.dcR.lack [data-dco=add]').nth(1).click();ok('adding from the missing line starts with its type',A.locator('[data-dco=kind].on').inner_text()=='البيان الجمركي')
    A.set_input_files('#dcFile',inv);A.wait_for_selector('.dcPf');A.click('#dc_go');A.wait_for_function("DC.miss.length===1&&DC.miss[0].k.join()==='inv'");A.wait_for_function("document.querySelectorAll('.dcR.lack').length===1");A.click('[data-dco=need]');A.click('[data-dco=tog][data-k=inv]');A.wait_for_function("DC.miss.length===0");ok('no longer required = nothing missing',A.locator('.dcR.lack').count()==0);A.click('#mDc .mh [data-close]')
    # مستندات الشحنة كلها: نظرة واحدة على كل الحمولات
    A.evaluate("shEdit('SH-0001')");A.wait_for_function("/\\(4\\)/.test(document.getElementById('sh_dc').innerText)");A.click('#sh_dc');A.wait_for_selector('.dcG');ok('the shipment window: the shipment itself, then every consignment',A.locator('.dcG').count()==4 and 'الشحنة كاملة' in A.locator('.dcG').nth(0).inner_text() and 'MEDU4412087' in A.locator('.dcG').nth(0).inner_text())
    A.locator('.dcG').nth(0).locator('[data-dco=add]').click();A.click('[data-dco=kind][data-k=bl]');A.set_input_files('#dcFile',inv);A.wait_for_selector('.dcPf');A.click('#dc_go');A.wait_for_function("document.querySelectorAll('.dcG').length===4&&document.querySelectorAll('.dcG')[0].querySelectorAll('.dcR').length===1");ok('a document of the whole shipment','بوليصة الشحن' in A.locator('.dcG').nth(0).inner_text() and row(0).inner_text().strip()=='مستندات (3)' and A.inner_text('#sh_dc').strip()=='مستندات (5)');shot(A,'site-9-all');fn=A.evaluate("dcFn({cid:'',k:'bl',t:'',no:'MEDU/44',mime:'image/jpeg'})");ok('its file is named after the shipment',fn=='SH-0001 - بوليصة الشحن - MEDU-44.jpg',fn)
    # إفلات ملف فوق مجموعة
    A.evaluate("""()=>{const d=new DataTransfer();d.items.add(new File([new Uint8Array([37,80,68,70,45,49,46,52,10,10])],'drop.pdf',{type:'application/pdf'}));document.querySelectorAll('.dcG')[3].dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer:d}))}""");A.wait_for_selector('.dcPf');ok('a file dropped on a consignment opens its form','معرض السلام' in A.inner_text('.dcFm .hint') and 'drop.pdf' in A.inner_text('.dcPf'));A.click('[data-dco=back]');A.click('#mDc .mh [data-close]')
    # المستودع
    H=page();login(H,'huda','secret2');H.evaluate(WA);H.evaluate("whOpen()");H.wait_for_selector('.whC');H.evaluate("whEdit('w1')");H.wait_for_selector('#whDc .dcE');H.click('#whDc [data-dco=need]');H.click('#whDc [data-dco=tog][data-k=inv]');H.wait_for_selector('#whDc .dcR.lack')
    H.click('#whDc .dcR.lack [data-dco=add]');H.wait_for_selector('.dcFm');H.set_input_files('#dcFile',inv);H.wait_for_selector('.dcPf');H.click('#dc_go');H.wait_for_selector('#whDc .dcR[data-id]');ok('warehouse: documents inside the load itself',H.locator('#whDc .dcR.lack').count()==0 and 'فاتورة البضاعة' in H.inner_text('#whDc'));H.click('#mDc .mh [data-close]');shot(H,'site-10-warehouse')
    H.evaluate("WH.ed=null;whDraw()");ok('and on its card','مستند واحد' in H.locator('.whC[data-id=w1]').inner_text())
    H.click('[data-wf=new]');H.wait_for_selector('#whDc');ts(H);H.click('#whDc [data-dco=add]');H.wait_for_function('__ts.length>0');ok('a new load is saved first, and what it lacks is said',H.locator('#mDc.on').count()==0 and 'كود' in ts(H)[-1])
    H.evaluate("Object.assign(WH.ed,{code:'RY-01-002',cu:'مؤسسة الريان',rcN:'سامر',lines:[{n:'3',u:'',l:'10',w:'10',h:'10',kg:'9'}]});whDraw()");H.click('#whDc [data-dco=add]');H.wait_for_selector('.dcFm');H.click('[data-dco=kind][data-k=pl]');H.set_input_files('#dcFile',inv);H.wait_for_selector('.dcPf');H.click('#dc_go');H.wait_for_selector('#whDc .dcR[data-id]');ok('saved with its first document in one go',H.evaluate("api('dclist',{ship:'WH'}).then(j=>j.items.filter(x=>x.cid===WH.ed.id).length)")==1);H.click('#mDc .mh [data-close]')
    ok('the warehouse employee: only warehouse goods inside a shipment',H.evaluate("shOpen().then(()=>{shEdit('SH-0001');return[...document.querySelectorAll('#shCons [data-dco=open]')].map(b=>b.dataset.dcc).join()+'|'+document.getElementById('sh_dc').style.display})")=='k2|none')
    # الحمولة تدخل الشحنة وتعود ومعها مستنداتها
    A.evaluate("shOpen()");A.wait_for_timeout(300);A.evaluate("kvPull().then(kvUI)");A.evaluate("whLoadInto('SH-0001',['w1'])");A.wait_for_function("(SHS.get()['SH-0001'].cons||[]).some(c=>c.wid==='w1')");A.evaluate("document.getElementById('mCons').classList.remove('on')");A.wait_for_function("[...document.querySelectorAll('#shCons [data-dco=open]')].pop().innerText.includes('(1)')");ok('loaded into the shipment: its documents are there',row(3).inner_text().strip()=='مستندات (1)')
    ts();A.evaluate("cmOpen()");A.locator('#cmBody tbody tr').nth(0).locator('[data-a=rm]').click();ok('removing a consignment typed in the shipment says that its documents go too',any('تُحذف مع الحمولة مستنداتها (3)' in x for x in ts()))
    A.locator('#cmBody tbody tr').nth(3).locator('[data-a=rm]').click();A.locator('#cmBody tbody tr').nth(3).locator('[data-a=rm]').click();A.click('#cm_save');A.wait_for_function("(SHS.get()['SH-0001'].cons||[]).length===3");ok('taken out again: back in the warehouse with them, and no word of deletion',not any('مستنداتها' in x for x in ts()) and A.evaluate("api('dclist',{ship:'WH'}).then(j=>j.items.filter(x=>x.cid==='w1').length)")==1)
    # من يرى ومن لا يرى
    D=page();login(D,'khaled','secret2');D.evaluate("shOpen()");D.wait_for_function("Object.keys(SHS.get()).length>0");D.evaluate("shEdit('SH-0001')");D.wait_for_timeout(400);no="a=>api(a,{ship:'SH-0001'}).then(()=>'read',e=>e.message)"
    ok('who only records deliveries sees none, on the page or from the server',D.locator('#shCons [data-dco]').count()==0 and not D.is_visible('#sh_dc') and D.evaluate(no,'dclist')=='لا تملك صلاحية هذه العملية' and D.evaluate(no,'dcmiss')=='لا تملك صلاحية هذه العملية')
    R=page();login(R,'reem','secret2');R.evaluate("shOpen()");R.wait_for_function("Object.keys(SHS.get()).length>0");R.evaluate("shEdit('SH-0001')");R.wait_for_function("/\\(3\\)/.test(document.querySelector('#shCons [data-dco=open]').innerText)");R.click('#sh_dc');R.wait_for_selector('.dcR[data-id]');R.locator('.dcR[data-id]').nth(1).click();R.wait_for_selector('#mDcV.on [data-dco=dl]:not([disabled])')
    ok('accounting reads and downloads, and has nothing to change',R.locator('[data-dco=add],[data-dco=need],[data-dco=edit],[data-dco=del]').count()==0)
    C=page(390,844);login(C,'portal','secret2');C.wait_for_timeout(600);ok('the customer portal has no trace of them','مستند' not in C.inner_text('body') and 'فاتورة البضاعة' not in C.inner_text('body') and C.evaluate(no,'dclist')=='لا تملك صلاحية هذه العملية')
    # جهاز آخر مفتوح يرى التغيير وحده
    ok('another open device follows by itself',R.evaluate("DC.l['SH-0001'].items.length")==5);A.evaluate("shEdit('SH-0001')");A.wait_for_selector('#shCons');row(1).click();A.wait_for_selector('.dcE');A.click('.dcG [data-dco=add]');A.click('[data-dco=kind][data-k=coo]');A.set_input_files('#dcFile',inv);A.wait_for_selector('.dcPf');A.click('#dc_go');A.wait_for_selector('.dcR[data-id]');A.click('#mDc .mh [data-close]')
    R.wait_for_function("DC.l['SH-0001'].items.length===6",timeout=15000);H.wait_for_function("DC.l['SH-0001']&&DC.l['SH-0001'].items.length===1",timeout=15000);ok('the count reached the accountant, and the warehouse for its own load',True)
    # اللغات والجوال
    AR=re.compile(r'[ء-ي]')
    for lg in ['en','tr']:
        g=page(390,844,has_touch=True,is_mobile=True);g.add_init_script("localStorage.setItem('pst_ui','\"%s\"')"%lg);login(g,'samir','secret2');g.evaluate(WA);g.evaluate("shOpen()");g.wait_for_function("Object.keys(SHS.get()).length>0");g.evaluate("shEdit('SH-0001')");g.wait_for_selector('#shCons [data-dco=open]');g.evaluate("dcFromShip('',true)");g.wait_for_selector('.dcR[data-id]');g.locator('.dcG').nth(1).locator('[data-dco=need]').click()
        strip=lambda s:re.sub(r'مؤسسة الريان|شركة البيان|معرض السلام|أقمشة قطنية|أدوات|مفروشات|نور|هدى|سمير|34120100IM00771','',s)
        t1=strip(g.inner_text('#mDc'));w1=g.evaluate("document.querySelector('#mDc .mp').scrollWidth<=document.querySelector('#mDc .mp').clientWidth+1");shot(g,'site-m-list-'+lg);g.locator('.dcG').nth(1).locator('[data-dco=add]').click();g.click('[data-dco=kind][data-k=oth]');t2=strip(g.inner_text('#mDc'));w2=g.evaluate("document.querySelector('#mDc .mp').scrollWidth<=document.querySelector('#mDc .mp').clientWidth+1");shot(g,'site-m-form-'+lg)
        ok(lg+': nothing left in Arabic, nothing wider than the phone, and a camera button',not AR.search(t1+t2) and w1 and w2 and g.locator('[data-dco=cam]').count()==1,AR.findall(t1+t2)[:20] or [w1,w2])
        ok(lg+': buttons are big enough for a finger',g.evaluate("[...document.querySelectorAll('#mDc .dcFm button:not(.dcX)')].every(b=>b.getBoundingClientRect().height>=36)"))
    M=page(390,844,has_touch=True,is_mobile=True);login(M,'samir','secret2');M.evaluate("shOpen()");M.wait_for_function("Object.keys(SHS.get()).length>0");M.evaluate("shEdit('SH-0001')");M.wait_for_selector('#shCons [data-dco=open]');M.evaluate("dcFromShip('k1')");M.wait_for_selector('.dcR[data-id]');shot(M,'site-m-list-ar');M.locator('.dcR[data-id]').nth(0).click();M.wait_for_selector('#dcVB a[target=_blank]');ok('on a phone the PDF opens with the phone’s own viewer',M.evaluate("document.querySelector('#dcVB a').href.startsWith('blob:')"));shot(M,'site-m-view-ar')
    # النسخة الاحتياطية، ثم التصفير، ثم الاستعادة
    A.evaluate("document.getElementById('bBackup').click()");A.wait_for_function("!document.getElementById('bkDcL').hidden");lab=A.inner_text('#bkDcL');ok('the backup window counts the documents',re.search(r'\(8 .*6\.8 MB',lab) and A.is_checked('#bkDc') and 'مستندات الحمولات والشحنات: 8' in A.inner_text('#rzDc'),lab);A.locator('#bkDcL').scroll_into_view_if_needed();shot(A,'site-11-backup')
    A.uncheck('#bkDc')
    with A.expect_download() as d:A.click('#bkExport')
    j=json.load(open(d.value.path(),encoding='utf-8'));ok('without them when not wanted','docs' not in j and len(j['data']['pst_ship'])==1);A.wait_for_function("!document.getElementById('bkExport').disabled")
    before=A.evaluate("api('dcall').then(j=>JSON.stringify(j))")
    A.fill('#rzWord','تصفير');A.click('#rzGo')
    with A.expect_download(timeout=30000) as d:A.click('#rzGo')
    q=os.path.join(T,'backup.json');d.value.save_as(q);j=json.load(open(q,encoding='utf-8'));ok('a reset first downloads everything, documents too, whatever was ticked',len(j['docs']['items'])==8 and all(len(x['d'])==x['parts'] for x in j['docs']['items']) and b''.join(base64.b64decode(z) for z in next(x for x in j['docs']['items'] if x['parts']==3)['d'])==open(big,'rb').read())
    A.wait_for_timeout(3500);A.wait_for_function('typeof ME!=="undefined"&&typeof SRV!=="undefined"&&SRV.on',timeout=20000)
    if not A.evaluate('!!ME'):login(A,'admin@portist.com','secret1')
    ok('and leaves no document on the server',A.evaluate("api('dcall').then(j=>j.items.length+j.need.length)")==0)
    A.evaluate(WA);A.evaluate("bkInfo();document.getElementById('mBackup').classList.add('on')");A.set_input_files('#bkFile',q);A.wait_for_selector('#bkPreview',state='visible');ok('the file says what it holds','مستندات الحمولات والشحنات: 8' in A.inner_text('#bkStats'));A.click('#bkMerge');A.wait_for_function("__ts.some(x=>/مستندات الحمولات والشحنات: أُضيف 8/.test(x))",timeout=30000)
    ok('restored exactly as they were',A.evaluate("api('dcall').then(j=>JSON.stringify(j))")==before);A.wait_for_function("Object.keys(SHS.get()).length===1&&Object.keys(WHS()).length===3&&Object.keys(CU.get()).length>=2");ok('with their shipment, warehouse goods and customers, on the server too',A.evaluate("api('kvget',{keys:['pst_wh','pst_cust']}).then(j=>j.items.filter(x=>!x.del&&x.k==='pst_wh').length)")==3);A.wait_for_timeout(1500)
    # حذف الشحنة
    A.evaluate("document.getElementById('mBackup').classList.remove('on');shOpen()");A.wait_for_function("SHS.get()['SH-0001']");A.evaluate("shEdit('SH-0001')");A.wait_for_function("DC.l['SH-0001']&&DC.l['SH-0001'].items.length===6");ts();A.click('#sh_del');ok('deleting the shipment says how many documents go with it',any('تُحذف مع الشحنة مستنداتها (5)' in x for x in ts()));A.click('#sh_del');A.wait_for_function("!SHS.get()['SH-0001']");z=A.evaluate("api('dcall').then(j=>j.items.map(x=>x.ship+':'+x.cid+':'+x.k).sort())");ok('they are gone; those of the warehouse goods are back with them',len(z)==3 and all(x.startswith('WH:') for x in z) and 'WH:w1:inv' in z and 'WH:w2:coo' in z,z)
    ok('no page errors',not errs,errs);b.close()
