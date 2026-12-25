# إشعارات التسليم: إصدار إشعار لكل حمولة، وصوله لموظف التسليم وحده، الحالة المالية دائماً والمبالغ بالاختيار، المتابعة حتى التسليم، واللغات والجوال
import re,sys,json
from urllib.parse import unquote
from playwright.sync_api import sync_playwright
BASE='http://localhost:%s'%(sys.argv[1] if len(sys.argv)>1 else '8790')
ok=lambda n,v,x='':print(('PASS ' if v else 'FAIL ')+n+('' if v else '  '+str(x)[:400]))
def login(pg,user,pw,setup=False):
    pg.goto(BASE);pg.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    if setup:
        pg.fill('#lgName','نور');pg.fill('#lgPass2',pw);pg.fill('#lgKey','k')
    pg.fill('#lgUser',user);pg.fill('#lgPass',pw);pg.click('#lgGo');pg.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);pg.wait_for_timeout(1200)
WA="window.__wa=[];window.open=u=>{__wa.push(u);return null};window.__ts=[];{const _t0=toast;toast=function(m,k){__ts.push(m);return _t0.apply(this,arguments)}}"
SEED="""async()=>{
 const U=(id,name,user,perms,o)=>{const salt=newSalt();return api('usave',{user:Object.assign({id,name,user,salt,hash:pwHash(salt,'secret2'),perms,active:true,ts:Date.now()},o||{})})};
 await U('d1','خالد الأحمد','khaled',['deliver']);await U('d2','ليلى','layla',['deliver']);await U('op','سمير','samir',['ship']);await U('cu','بوابة','portal',[],{role:'cust',custIds:['c1']});
 await api('kvput',{ops:[{k:'pst_cust',id:'c1',v:{id:'c1',name:'مؤسسة الريان',code:'RY-01',aliases:['الريان'],ts:1}},{k:'pst_cust',id:'c2',v:{id:'c2',name:'شركة البيان',code:'BN-02',aliases:[],ts:1}},
  {k:'pst_wh',id:'w2',v:{id:'w2',code:'BN-02-001',cu:'شركة البيان',goods:'أدوات',lines:[],pr:'1500',pd:'500',pcu:'€',ship:'SH-0003'}},{k:'pst_wh',id:'w5',v:{id:'w5',code:'RY-01-009',cu:'مؤسسة الريان',goods:'زيت',lines:[],pr:'90,5',pd:'90,5',pcu:'$',ship:'SH-0003'}}]});
 const C=(id,cust,goods,pk,o)=>Object.assign({id,cust,goods,pk,cbm:'2.5',kg:'300',sm:'',inv:'',dl:[]},o||{});
 await api('shsave',{code:'SH-0003',isNew:true,d:{code:'SH-0003',st:'ar',stat:'ar',mode:'sea',bl:'MEDU1',cont:'MSKU1',car:'MSC',from:'مرسين',to:'اللاذقية',sd:'2026-12-02',eta:'2026-12-20',cur:'$',freight:'4000',notes:'',hist:[{st:'ar',date:'2026-12-20'}],costs:[],cons:[
  C('k1','مؤسسة الريان','أقمشة','40',{rcN:'أبو عمر',rcP:'+963 933 123 456',rcC:'دمشق',rcA:'المزة'}),C('k2','شركة البيان','أدوات','25',{wid:'w2',wcode:'BN-02-001',rcN:'رامي',rcP:'0944556677',rcC:'حمص',rcA:'الوعر'}),
  C('k3','معرض السلام','مفروشات','60'),C('k4','محل النور','قطع','12',{rcN:'سامر',rcP:'0955111222',rcC:'حلب',rcA:'العزيزية',inv:'PST-0104'}),C('k5','الريان','زيت','8',{wid:'w5',rcN:'هادي',rcP:'1',rcC:'x',rcA:'y'})]}});
 await api('shsave',{code:'SH-0009',isNew:true,d:{code:'SH-0009',st:'tr',stat:'tr',mode:'land',bl:'B9',cont:'T9',car:'Kamil',from:'Mersin',to:'Aleppo',sd:'',eta:'2026-12-30',cur:'$',freight:'',notes:'',hist:[],costs:[],cons:[C('z1','Delta Trading','Machines','10',{rcN:'Sam',rcP:'+905321112233',rcC:'Aleppo',rcA:'Main St 4',nt:'Fragile'}),C('z2','Orient','Paper','3')]}});
 const I=(code,rcv,t,o)=>api('save',{code,isNew:true,d:Object.assign({code,no:code,rcv,t,pd:0,cur:'$',st:'sent',date:'2026-12-05',rows:[{name:'شحن',ship:t}],cols:[]},o||{})});
 await I('PST-0101','مؤسسة الريان',820,{ship:'SH-0003',cons:'k1'});await I('PST-0102','شركة البيان',400,{ship:'SH-0003',cons:'k2'});await I('PST-0104','محل النور',150);await I('PST-0105','الريان',60,{ship:'SH-0003',cons:'k5'});await I('PST-0106','مؤسسة الريان',999,{ship:'SH-0003',cons:'k1',st:'draft'});await I('PST-0109','Delta Trading',300,{ship:'SH-0009',cons:'z1'});
 await api('adj',{code:'PST-0101',delta:300,no:'RC-1',keep:1});await api('adj',{code:'PST-0102',delta:400,no:'RC-2',keep:1});await api('adj',{code:'PST-0105',delta:60,no:'RC-3',keep:1});await api('adj',{code:'PST-0109',delta:100,no:'RC-4',keep:1});
 kvUI(await kvPull());await loadAll();await shLoad();return Object.keys(SHS.get()).length}"""
# الحالة كما يحسبها محرك الموقع نفسه (فواتير الحمولة + ثمن البضاعة في المستودع)
SITE="""code=>{const h=SHS.get()[code];return h.cons.map(c=>{const it=[],b=consBal(h,c),M={};consInvs(h,c).forEach(d=>{const st=d.st||'draft';if(st==='draft'||st==='void')return;const m=M[d.cur||'$']=M[d.cur||'$']||[0,0];m[0]+=num(d.t);m[1]+=num(d.pd)});
 Object.entries(M).forEach(([cu,[t,p]])=>{const r=r2(t-p);it.push(['ship',cu,r2(t),r2(p),r>0?r:0])});const w=c.wid&&WHS()[c.wid];if(w){const y=whPay(w);if(y.k!=='none')it.push(['goods',w.pcu||'$',r2(num(w.pr)),r2(num(w.pd)),y.k==='paid'?0:r2(y.rem)])}
 const due=balDue(b).length>0||it.some(x=>x[4]>0),paid=it.some(x=>x[3]>0);return JSON.stringify([!it.length?'none':!due?'paid':paid?'part':'unpaid',it])})}"""
SRVS="async code=>(await api('dlvprep',{ship:code})).cons.map(c=>JSON.stringify([c.due.k,c.due.it.map(x=>[x.k,x.cur,x.t,x.pd,x.rem])]))"
with sync_playwright() as p:
    b=p.chromium.launch();errs=[]
    def page(w=1360,h=900,**k):
        g=b.new_context(viewport={'width':w,'height':h},**k).new_page();g.on('pageerror',lambda e:errs.append(str(e)));g.on('dialog',lambda d:d.accept());return g
    A=page();login(A,'admin@portist.com','secret1',True);A.evaluate(WA);ok('seed',A.evaluate(SEED)==2)
    a,s=A.evaluate(SITE,'SH-0003'),A.evaluate(SRVS,'SH-0003')
    ok('the server money state equals the site engine for every consignment',a==s,[a,s])
    ok('states: part, part (goods price), none, unpaid, paid',[json.loads(x)[0] for x in s]==['part','part','none','unpaid','paid'],s)
    # الإصدار من صف الحمولة
    A.evaluate("shOpen().then(()=>shEdit('SH-0003'))");A.wait_for_selector('[data-dna=k1]');A.wait_for_timeout(500)
    ok('menu entry, shipment button and row buttons are there',A.is_visible('#sd_n') and A.is_visible('#sh_dn') and A.locator('#shCons [data-dna]').count()==5)
    A.click('[data-dna=k1]');A.wait_for_selector('#dn_go')
    ok('from a row: only that consignment is ticked',A.evaluate("[...document.querySelectorAll('[data-dns]')].filter(x=>x.checked).map(x=>x.dataset.dns).join()")=='k1')
    ok('agents = staff with the delivery permission, plus someone without an account',A.evaluate("[...$('dn_to').options].map(o=>o.value).filter(Boolean).sort().join()")==A.evaluate("['d1','d2','x',ME.id].sort().join()"))
    A.click('#dn_go');ok('an agent must be chosen',A.locator('#dn_to >> xpath=.. >> .fe').count()==1 and A.locator('.dnRow.ok').count()==0)
    A.select_option('#dn_to','d1');A.fill('#dn_p','+963 955 700 800');A.fill('#dn_note','اتصل قبل الوصول');ok('amounts are off by default',not A.is_checked('#dn_fin'))
    A.click('#dn_go');A.wait_for_selector('.dnRow.ok')
    ok('issued as DA-0001 with the money state',A.inner_text('.dnRow.ok').count('DA-0001')==1 and 'باقي جزء لم يُدفع' in A.inner_text('.dnRow.ok') and '520' not in A.inner_text('.dnRow.ok'),A.inner_text('.dnRow.ok'))
    A.click('.dnRow.ok [data-dnw]');u=A.evaluate('__wa.pop()');t=unquote(u)
    ok('WhatsApp opens the agent number with the notice text',u.startswith('https://wa.me/963955700800?text=') and all(x in t for x in ['إشعار تسليم DA-0001','المستلم: أبو عمر','+963 933 123 456','دمشق — المزة','الطرود للتسليم: 40','SH-0003 (وصلت)','الحالة المالية النهائية: باقي جزء لم يُدفع','اتصل قبل الوصول']),t)
    ok('no amounts in the text unless chosen','520' not in t and '820' not in t and 'المتبقي للتحصيل' not in t,t)
    A.click('#mDn [data-close] >> nth=-1');A.wait_for_selector('#shCons .dnC')
    ok('the row shows the notice, the agent and where it stands',A.inner_text('#shCons .dnC').replace('\n',' ')=='DA-0001 · خالد الأحمد لم يُفتح بعد',A.inner_text('#shCons .dnC'))
    # بقية الحمولات دفعة واحدة: لكل واحدة إشعارها
    A.click('#sh_dn');A.wait_for_selector('#dn_go')
    ok('from the shipment: every open consignment without a notice is ticked',A.evaluate("[...document.querySelectorAll('[data-dns]')].filter(x=>x.checked).map(x=>x.dataset.dns).join()")=='k2,k3,k4,k5')
    ok('missing consignee details are named',all(x in A.inner_text('#mDn') for x in ['ينقص: اسم المستلم، هاتف المستلم، مدينة التسليم، العنوان التفصيلي']))
    A.click('[data-dnp]');A.wait_for_selector('#mPty.on');A.fill('#mPty [data-p=rcN]','منى');A.fill('#mPty [data-p=rcP]','0933');A.fill('#mPty [data-p=rcC]','طرطوس');A.fill('#mPty [data-p=rcA]','الكورنيش');A.click('#mPty [data-close]');A.wait_for_function("$('mDn').innerText.includes('منى')")
    ok('completed there and saved in the shipment',A.locator('#mDn .dnMs').count()==0 and A.evaluate("api('shlist').then(j=>j.items.find(x=>x.code==='SH-0003').d.cons[2].rcC)")=='طرطوس')
    A.check('#dn_fin');ok('the chosen agent and number are remembered',A.evaluate("$('dn_to').value+$('dn_p').value")=='d1+963 955 700 800')
    A.click('#dn_go');A.wait_for_function("document.querySelectorAll('.dnRow.ok').length===4")
    ok('four notices, one number each',[x in A.inner_text('#mDn') for x in ['DA-0002','DA-0003','DA-0004','DA-0005']]==[True]*4 and '1,000.00 €' in A.inner_text('#mDn'))
    A.click('.dnRow.ok >> nth=2 >> [data-dnv]');A.wait_for_selector('.dn-to');x=A.inner_text('#spaper')
    ok('paper: consignee, goods, shipment, state and the amounts',all(k in x for k in ['DELIVERY NOTICE','DA-0004','خالد الأحمد','سامر','0955111222','حلب — العزيزية','قطع','MSKU1','غير مدفوعة','المتبقي للتحصيل','150.00 $']),x)
    ok('its address is a link of its own',A.evaluate("new Promise(r=>setTimeout(()=>r(location.hash),400))")=='#/notice/DA-0004');A.click('#bSBack');A.wait_for_timeout(500)
    ok('back returns to the shipment',A.evaluate("S.mode==='h'&&SH.code==='SH-0003'&&$('shEd').style.display!=='none'"))
    # موظف التسليم: يرى إشعاراته فقط، بلا صلاحية فواتير
    K=page(390,844,is_mobile=True,has_touch=True);K.add_init_script("window.addEventListener('load',()=>{%s})"%WA);login(K,'khaled','secret2');K.wait_for_timeout(900)
    ok('agent: no server error on opening',not [m for m in K.evaluate('__ts') if 'تعذر' in m],K.evaluate('__ts'))
    ok('agent: a button in the bottom bar with a mark, and the count in the menu',K.is_visible('#mn_n') and K.evaluate("$('mn_n').classList.contains('dot')&&$('nBadge').textContent")=='5')
    ok('agent: listed under «needs action» on the home page',K.evaluate("SHTODO_G[0][0]+SHTODO_G[0][1].length")=='إشعارات تسليم بانتظارك5')
    K.click('#mn_n');K.wait_for_selector('.dnX');K.wait_for_timeout(500);x=K.inner_text('#dnPage')
    ok('agent: five cards with call buttons',K.locator('.dnX').count()==5 and K.locator('.dnA a[href^="tel:"]').count()==5 and K.locator('a[href="tel:+963933123456"]').count()==1,x)
    ok('agent: sees the state always and the amounts only where allowed','520' not in x and '150.00 $' in x and '1,000.00 €' in x and x.count('الحالة المالية النهائية')==5,x)
    ok('agent: no issue or cancel buttons',K.locator('#dn_new,[data-dnx],[data-dnr]').count()==0)
    ok('phone width: nothing runs off the screen',K.evaluate('document.documentElement.scrollWidth<=innerWidth'))
    ok('opening the page counts as seen',K.evaluate("$('mn_n').classList.contains('dot')")==False and A.evaluate("api('dlvlist',{ship:'SH-0003'}).then(j=>j.items.every(n=>n.seen>0&&n.k==='seen'))"))
    K.evaluate("dnWa(dnFind('DA-0001').c.rcP,dnHello(dnFind('DA-0001')))");u=unquote(K.evaluate('__wa.pop()'));ok('first message to the consignee, to the full number',u.startswith('https://wa.me/963933123456?text=السلام عليكم أبو عمر') and 'خالد الأحمد' in u and '40 طرد' in u and 'مدفوع' not in u,u)
    K.click('[data-dnh=DA-0002]');ok('a number without a country code lets the user pick the chat',K.evaluate('__wa.pop()').startswith('https://wa.me/?text='))
    K.click('[data-dnc=DA-0001]');K.fill('#dna_v','غداً 11');K.click('#dna_go');K.wait_for_function("!$('mDna').classList.contains('on')")
    ok('agreed time recorded',K.evaluate("dnFind('DA-0001').k+dnFind('DA-0001').call.note")=='callغداً 11')
    # الدفع يغيّر الحالة عند الموظف وحده دون إعادة إصدار
    A.evaluate("api('adj',{code:'PST-0104',delta:150,no:'RC-9',keep:1})");K.evaluate('dnLoad(true)');K.wait_for_function("dnFind('DA-0004').due.k==='paid'");ok('a payment updates the state on its own',True)
    # التسليم من الإشعار
    K.click('[data-dnd=DA-0001]');K.wait_for_selector('#dl_pk');K.wait_for_timeout(500)
    ok('deliver opens the form of that consignment, consignee filled, with the state',K.evaluate("SH.cons[SH.dlOpen].id+$('dl_by').value")=='k1أبو عمر' and 'باقي جزء لم يُدفع' in K.inner_text('#shDl .dnDue'),K.inner_text('#shDl'))
    K.click('#dl_note');K.keyboard.type('الطابق الثاني');K.click('#dl_pk');K.fill('#dl_pk','15');ok('agent without the shipments permission can fill the delivery form',K.evaluate("$('dl_pk').value+$('dl_note').value")=='15الطابق الثاني');K.click('#dl_save');K.wait_for_function("SH.cons[0].dl.length===1");K.wait_for_timeout(600)
    ok('part delivered: 25 of 40 left',K.evaluate("api('dlvlist',{no:'DA-0001'}).then(j=>j.items[0].k+j.items[0].c.left)")=='part25')
    K.fill('#dl_pk','25');K.click('#dl_save');K.wait_for_function("SH.cons[0].dl.length===2");K.wait_for_timeout(700)
    ok('fully delivered closes the notice',K.evaluate("api('dlvlist',{no:'DA-0001'}).then(j=>j.items[0].k+j.items[0].dl.no)")=='doneDL-0002' and K.locator('#shCons .dnC').count()==4)
    K.click('#mn_n');K.click('[data-dnt=done]');ok('it moves to the delivered tab',K.locator('.dnX.end').count()==1 and 'DA-0001' in K.inner_text('#dnList'))
    # موظف آخر لا يراه
    L=page();L.add_init_script("window.addEventListener('load',()=>{%s})"%WA);login(L,'layla','secret2');L.evaluate("routeTo('#/notice/DA-0004')");L.wait_for_timeout(800)
    ok('another agent sees none of it',L.evaluate("S.mode")=='n' and L.locator('.dnX').count()==0 and any('الإشعار غير موجود' in m for m in L.evaluate('__ts')),L.evaluate('__ts'))
    # تغيير الموظف: إشعار جديد ويُلغى السابق، والصفحة تتحدث وحدها
    A.click('#sd_n');A.wait_for_selector('.dnX');A.click('[data-dnr=DA-0004]');A.wait_for_selector('#dn_go');ok('changing the agent starts from the open notice',A.evaluate("$('dn_to').value+$('dn_p').value+$('dn_fin').checked")=='d1+963 955 700 800true')
    A.select_option('#dn_to','d2');ok('the replaced notice is named before issuing','سيُلغى الإشعار السابق ويحل محله إشعار جديد: DA-0004 (خالد الأحمد)' in A.inner_text('#mDn'))
    A.click('#dn_go');A.wait_for_selector('.dnRow.ok');A.click('#mDn [data-close] >> nth=-1');L.wait_for_selector('.dnX',timeout=12000);ok('the new agent gets it without refreshing','DA-0006' in L.inner_text('#dnPage'))
    K.evaluate('dnLoad(true)');K.click('[data-dnt=void]');ok('the first agent sees it cancelled and what replaced it','حلّ محله الإشعار DA-0006' in K.inner_text('#dnList') and '150' not in K.inner_text('#dnList'),K.inner_text('#dnList'))
    # شخص بلا حساب، ثم إلغاء بسبب
    A.click('[data-dnr=DA-0005]');A.wait_for_selector('#dn_go');A.select_option('#dn_to','x');A.wait_for_timeout(200);A.fill('#dn_n','أبو جميل');A.fill('#dn_p','0999');A.click('#dn_go');A.wait_for_selector('.dnRow.ok')
    ok('someone without an account can receive one',A.evaluate("DNP.done[0].no+DNP.done[0].to.n+DNP.done[0].k")=='DA-0007أبو جميلnew');A.click('#mDn [data-close] >> nth=-1');A.wait_for_selector('[data-dnx=DA-0007]')
    A.fill('#dn_q','ابو جميل');A.wait_for_timeout(200);ok('search finds the person, with or without hamza',A.locator('.dnX').count()==1 and A.evaluate("document.activeElement.id")=='dn_q');A.fill('#dn_q','')
    A.click('[data-dnx=DA-0007]');A.fill('#dna_v','تأجل');A.click('#dna_go');A.wait_for_function("!$('mDna').classList.contains('on')");A.click('[data-dnt=void]');ok('cancelled with its reason','تأجل' in A.inner_text('#dnList'))
    # من صفحة الإشعارات مباشرة، لشحنة لم تصل
    A.click('[data-dnt=open]');A.click('#dn_new');A.wait_for_selector('#dn_sh');ok('new from the page: only shipments with something to deliver',A.evaluate("[...$('dn_sh').options].map(o=>o.value).join()")==',SH-0003,SH-0009',A.evaluate("[...$('dn_sh').options].map(o=>o.value).join()"))
    A.select_option('#dn_sh','SH-0009');A.wait_for_selector('#dn_go');ok('a shipment that has not arrived is pointed out','الشحنة لم تصل بعد (حالتها «في الطريق»)' in A.inner_text('#mDn'))
    A.click('[data-dnp]');A.wait_for_selector('#mPty.on');A.fill('#mPty [data-p=rcN]','Lina');A.fill('#mPty [data-p=rcP]','+90555');A.fill('#mPty [data-p=rcC]','Idlib');A.fill('#mPty [data-p=rcA]','Square 2');A.click('#mPty [data-close]');A.wait_for_function("$('mDn').innerText.includes('Lina')")
    ok('consignee details completed from the page are saved, and nothing else changes',A.evaluate("api('shlist').then(j=>{const d=j.items.find(x=>x.code==='SH-0009').d;return [d.cons[1].rcN,d.bl,d.car,d.cons.length,d.cons[0].nt].join()})")=='Lina,B9,Kamil,2,Fragile')
    A.select_option('#dn_to',A.evaluate('ME.id'));A.check('#dn_fin');A.click('#dn_go');A.wait_for_selector('.dnRow.ok');ok('issued to oneself: no WhatsApp button',A.locator('.dnRow.ok').count()==2 and A.locator('.dnRow.ok [data-dnw]').count()==0);A.click('#mDn [data-close] >> nth=-1')
    # مشغّل بلا صلاحية الأرصدة: يصدر الإشعار دون خيار المبالغ
    O=page();login(O,'samir','secret2');O.evaluate("dnOpen('SH-0003','k2')");O.wait_for_selector('#dn_go');ok('without the balances permission: state yes, amounts no',O.locator('#dn_fin').count()==0 and 'باقي جزء لم يُدفع' in O.inner_text('#mDn') and '1,000' not in O.inner_text('#mDn'))
    # حساب العميل
    C=page();login(C,'portal','secret2');ok('customer account: nothing of this',not C.is_visible('#sd_n') and C.evaluate("api('dlvlist').then(()=>'open').catch(e=>'refused')")=='refused')
    # الإنجليزية والتركية: لا نص عربياً في الصفحة والنافذة والورقة ورسالة واتساب (بيانات SH-0009 لاتينية)
    AR=re.compile('[\u0600-\u06ff]')
    for lang,word in (('en','Delivery notices'),('tr','Teslimat bildirimleri')):
        A.evaluate("l=>{localStorage.setItem('pst_ui',JSON.stringify(l));localStorage.setItem('pst_lang',JSON.stringify(l));localStorage.setItem('pst_foot','\"\"')}",lang);A.reload();A.wait_for_function('typeof ME!=="undefined"&&!!ME');A.wait_for_timeout(900)
        A.evaluate("ME.name='Nour';routeTo('#/notices')");A.wait_for_selector('.dnX');A.fill('#dn_q','SH-0009');A.wait_for_timeout(200);t=re.sub('نور|ليلى|خالد الأحمد|أبو جميل','',A.inner_text('#dnPage'));ok(lang+': page',word in t and not AR.search(t),t)
        A.evaluate("dnOpen('SH-0009')");A.wait_for_selector('#dn_go');t=A.inner_text('#dnBody h3 >> nth=0')+''.join(A.locator('#dnBody > *:not(.rg)').all_inner_texts())+A.inner_text('#mDn .mh')+''.join(A.locator('#dnBody .rg label').evaluate_all('L=>L.map(x=>x.firstChild.nodeValue)'));ok(lang+': issue window',not AR.search(re.sub('نور|خالد الأحمد|ليلى','',t)),t);A.keyboard.press('Escape')
        no=A.evaluate("DN.items.find(n=>n.ship==='SH-0009'&&n.cid==='z1').no");m=A.evaluate("no=>dnMsg(dnFind(no))+dnHello(dnFind(no))",no);ok(lang+': WhatsApp texts',not AR.search(re.sub('نور','',m)),m)
        A.evaluate("no=>dnView(no)",no);A.wait_for_selector('.dn-to');t=re.sub('نور','',A.inner_text('#spaper'));ok(lang+': paper',not AR.search(t) and '200.00' in t and 'Fragile' in t,t)
    ok('activity log records issuing',A.evaluate("LS.get('pst_log',[]).filter(x=>x.a==='إصدار إشعار تسليم').length")>=3)
    ok('no page errors',not errs,errs);b.close()
