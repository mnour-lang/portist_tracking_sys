# ربط الفاتورة بالحمولة بمعرّف ثابت (لا بالاسم التجاري) + لوحة مراجعة الفواتير القديمة
import os;APP='file://'+os.environ.get('PST_HTML',os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','portist_invoice.html'))
from playwright.sync_api import sync_playwright
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();pg=b.new_page(viewport={'width':1300,'height':900});errs=[];pg.on('pageerror',lambda e:errs.append(str(e)))
    pg.goto(APP);pg.wait_for_timeout(400)
    pg.fill('#lgName','م');pg.fill('#lgUser','admin');pg.fill('#lgPass','secret1');pg.fill('#lgPass2','secret1');pg.click('#lgGo');pg.wait_for_timeout(600)
    pg.evaluate("""()=>{LS.set('pst_revpol','inv');ensureCust('أحمد','');ensureCust('بسام','');
      const mk=(c,o)=>Object.assign({code:c,st:'sent',t:100,pd:0,cur:'$',date:'2026-01-02',rows:[],cols:[]},o);
      const inv={'I1':mk('I1',{rcv:'شركة الأفق',ship:'SH-1',cons:'c2',t:100}),
        'I2':mk('I2',{rcv:'أحمد',ship:'SH-1',t:50}),
        'I3':mk('I3',{rcv:'بسام',ship:'SH-1',cons:'c1',t:70}),
        'I4':mk('I4',{rcv:'غريب',ship:'SH-1',t:10}),
        'I5':mk('I5',{rcv:'x',ship:'SH-1',cons:'zz',t:5})};
      LS.set('pst_inv',inv);ALL={I:inv,Rc:{}};
      SHS.set({'SH-1':{code:'SH-1',cur:'$',date:'2026-01-01',st:'ld',hist:[],costs:[],cons:[{id:'c1',cust:'أحمد',cbm:1,pk:1},{id:'c2',cust:'بسام',cbm:3,pk:1}]}});IXV++}""")
    L=lambda:pg.evaluate("(()=>{const h=SHS.get()['SH-1'],o={};h.cons.forEach(c=>o[c.id]=consInvs(h,c).map(d=>d.code).sort());return o})()")
    r=L()
    ok('trade name differs from consignment customer: id link wins (I1 -> c2)','I1' in r['c2'] and 'I1' not in r['c1'])
    ok('id link overrides a matching name (I3 named بسام but cons=c1)','I3' in r['c1'] and 'I3' not in r['c2'])
    ok('legacy invoice without cons still links by name (I2 -> c1)','I2' in r['c1'])
    ok('unmatched legacy invoice links nowhere (I4), dangling id links nowhere (I5)',all('I4' not in v and 'I5' not in v for v in r.values()))
    fin=pg.evaluate("(()=>{const h=SHS.get()['SH-1'],F=shFin(Object.assign({},h,{cons:h.cons}));return F.per.map(p=>p.inv)})()")
    ok('profit per consignment follows the id links (c1=50+70, c2=100)',fin==[120,100])
    pg.evaluate("()=>{const D=SHS.get();D['SH-1'].cons[1].cust='اسم جديد كلياً';SHS.set(D);IXV++}")
    ok('renaming the consignment customer keeps the id link',('I1' in L()['c2']))
    pg.evaluate("()=>{const I=LS.get('pst_inv',{});I.I1.rcv='اسم تجاري آخر';LS.set('pst_inv',I);ALL.I=I;IXV++}")
    ok('changing the invoice trade name keeps the id link',('I1' in L()['c2']))
    # لوحة المراجعة
    R=pg.evaluate("(()=>{const r=lkReview();return{a:r.A.map(x=>x.code),b:r.B.map(x=>x.code+':'+x.why).sort()}})()")
    ok('review: I2 is auto-lockable (unique name match)',R['a']==['I2'])
    ok('review: I4 (none) and I5 (dangling) need manual choice',R['b']==['I4:none','I5:dangling'])
    pg.evaluate("setMode('p');ccDraw()");pg.wait_for_timeout(400)
    ok('review panel is shown in costs',pg.locator('.lkRv').count()==1 and pg.locator('[data-lk=fix]').count()==1)
    pg.click('[data-lk=fix]');pg.wait_for_timeout(600)
    ok('lock-all writes cons on I2 and clears it from the auto list',pg.evaluate("LS.get('pst_inv',{}).I2.cons")=='c1' and pg.evaluate("lkReview().A.length")==0)
    pg.select_option('tr[data-lkc=I4] [data-lksel]','c1');pg.click('tr[data-lkc=I4] [data-lk=one]');pg.wait_for_timeout(600)
    ok('manual link works (I4 -> c1)',pg.evaluate("LS.get('pst_inv',{}).I4.cons")=='c1' and 'I4' in L()['c1'])
    # صفحة الفاتورة
    pg.evaluate("setMode('i');load(JSON.parse(JSON.stringify(LS.get('pst_inv',{}).I1)))");pg.wait_for_timeout(300)
    ok('invoice page shows the link (shipment + consignment)',pg.input_value('#lkShip')=='SH-1' and pg.input_value('#lkCons')=='c2')
    pg.select_option('#lkCons','c1')
    ok('changing the consignment updates the document (snap)',pg.evaluate("snap().cons")=='c1' and pg.evaluate("snap().ship")=='SH-1')
    pg.select_option('#lkShip','')
    ok('clearing the shipment clears the consignment',pg.evaluate("snap().cons")=='' and pg.evaluate("snap().ship")=='')
    pg.evaluate("newInv()");ok('new invoice starts unlinked',pg.input_value('#lkShip')=='' and pg.evaluate("snap().cons")=='')
    ok('no page errors',not errs)
    if errs:print(errs)
