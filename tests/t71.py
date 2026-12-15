# بوابة العميل: المدير ينشئ حساباً مربوطاً بكودين، والعميل يرى بياناته فقط (مع/بدون المالية)
from playwright.sync_api import sync_playwright
BASE='http://localhost:8790'
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();ctx=b.new_context(viewport={'width':1300,'height':1000});A=ctx.new_page();errs=[];A.on('pageerror',lambda e:errs.append(str(e)));A.on('dialog',lambda d:d.accept())
    A.goto(BASE);A.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    A.fill('#lgName','م');A.fill('#lgUser','admin@portist.com');A.fill('#lgPass','secret1');A.fill('#lgPass2','secret1');A.fill('#lgKey','k');A.click('#lgGo')
    A.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=20000);A.wait_for_timeout(1500)
    A.evaluate("""(async()=>{const D=CU.get();
      D.c1={id:'c1',name:'شركة الأمل',code:'AM-01',aliases:[]};D.c2={id:'c2',name:'زبون الأمل الخاص',code:'AM-02',aliases:[]};D.c3={id:'c3',name:'شركة غريبة',code:'XX-01',aliases:[]};CU.set(D);refCust();
      const S=SHS.get();S['SH-T1']={code:'SH-T1',st:'tr',cons:[{id:'k1',cust:'شركة الأمل',goods:'قماش أبيض',pk:'10',cbm:'3',kg:'100',sm:'',inv:'',dl:[]},{id:'k2',cust:'زبون الأمل الخاص',goods:'ألعاب ملونة',pk:'4',cbm:'1',kg:'20',sm:'',inv:'',dl:[]},{id:'k3',cust:'شركة غريبة',goods:'سر الغريب',pk:'7',cbm:'2',kg:'50',sm:'',inv:'',dl:[]}],hist:[{st:'ld',date:'2026-01-01'}],costs:[],cur:'$',freight:'600',from:'مرسين',to:'بغداد',ts:Date.now()};SHS.set(S);await shCloud('SH-T1',S['SH-T1'],true);
      await api('save',{code:'PST-T1',isNew:true,d:{rcv:'شركة الأمل',t:500,pd:100,st:'sent',date:'2026-01-05',cur:'$',cols:DEF(),rows:[{name:'أجور شحن',ship:'500'}]}});
      await api('kvput',{ops:[{k:'pst_wh',id:'w1',isNew:true,v:{id:'w1',code:'AM-01-001',date:'2026-02-01',cu:'زبون الأمل الخاص',ci:'c2',goods:'بضاعة المستودع',lines:[{n:'2',l:'100',w:'50',h:'40',kg:'30'}],pr:200,pd:0,pcu:'$'}},{k:'pst_wh',id:'w2',isNew:true,v:{id:'w2',code:'XX-01-001',date:'2026-02-01',cu:'شركة غريبة',goods:'سر المستودع',lines:[{n:'1'}]}}]});
      await api('save',{code:'PST-T2',isNew:true,d:{rcv:'شركة غريبة',t:900,st:'sent',date:'2026-01-05',cur:'$'}})})()""");A.wait_for_timeout(1500)
    # إنشاء الحساب من نموذج المستخدمين
    A.evaluate("$('bUsers').click()");A.wait_for_timeout(300);A.click('#uNewC');A.wait_for_timeout(300)
    ok('customer account form hides admin/permissions and shows the customer link box',not A.is_visible('#u_permBox') and not A.is_visible('#u_adminL') and A.is_visible('#u_custBox'))
    A.fill('#u_name','مسؤول الأمل');A.fill('#u_user','amal');A.click('#uGen')
    pw=A.inner_text('#uGenV');ok('password generator',len(pw)==9)
    A.click('#uSave');A.wait_for_timeout(300)
    ok('saving without a linked customer is refused',A.locator('#uForm').is_visible())
    A.fill('#u_cq','الأمل');A.wait_for_timeout(200);ok('customer search filters the list',A.locator('#u_cl label').count()==2)
    A.check('#u_cl input[value=c1]');A.check('#u_cl input[value=c2]');A.click('#uSave');A.wait_for_timeout(1200)
    ok('account saved on the server with role/links',A.evaluate("(async()=>{const j=await api('ulist');const u=j.items.find(x=>x.user==='amal');return !!u&&u.role==='cust'&&u.custIds.slice().sort().join()==='c1,c2'&&u.fin===true&&u.admin===false})()"))
    ok('list shows the customer-account badge',A.evaluate("$('uList').textContent.includes('حساب عميل')"))
    # دخول العميل في سياق جديد
    C=b.new_context(viewport={'width':390,'height':844},is_mobile=True,has_touch=True);P=C.new_page();pe=[];P.on('pageerror',lambda e:pe.append(str(e)));P.on('dialog',lambda d:d.accept())
    P.goto(BASE);P.wait_for_function('typeof SRV!=="undefined"&&SRV.on');P.fill('#lgUser','amal');P.fill('#lgPass',pw);P.click('#lgGo');P.wait_for_selector('#ptl:not([hidden]) .ptC',timeout=20000)
    t=P.inner_text('#ptl')
    ok('portal opens (no admin app visible)',P.is_visible('#ptl') and not P.is_visible('.bar'))
    ok('shows own shipment with both linked customers goods',P.locator('.ptC').count()==2 and 'قماش أبيض' in t and 'ألعاب ملونة' in t and 'SH-T1' in t)
    ok('warehouse item (not yet in a shipment) is shown with its section, the others hidden',('بضاعة المستودع' in t) and ('AM-01-001' in t) and ('سر المستودع' not in t) and ('في المستودع' in t))
    ok('never shows the other customer, other invoices or costs',('سر الغريب' not in t) and ('شركة غريبة' not in t) and 'PST-T2' not in t)
    ok('no horizontal overflow on mobile',P.evaluate("document.getElementById('ptl').scrollWidth<=innerWidth+1"))
    P.click('[data-pt=f]');P.wait_for_timeout(300);t=P.inner_text('#ptl')
    ok('accounts tab: own invoice + balance, not the foreign invoice',('PST-T1' in t) and ('PST-T2' not in t) and ('400' in t))
    P.click('[data-ptinv=PST-T1]');P.wait_for_timeout(600)
    ok('invoice detail opens with lines',P.is_visible('#ptM2') and 'أجور شحن' in P.inner_text('#ptM2'))
    P.click('#ptM2 [data-ptx]')
    ok('portal user cannot reach admin APIs from the page',P.evaluate("(async()=>{const r=[];for(const a of ['list','shlist','kvget','ulist']){try{await api(a);r.push(0)}catch(e){r.push(1)}}return r.join('')})()")=='1111')
    # إلغاء المالية من المدير
    A.evaluate("(async()=>{const j=await api('ulist');const u=j.items.find(x=>x.user==='amal');const U=US.get();const l=U[u.id]||Object.assign({},u);l.fin=false;l.ts=Date.now();U[u.id]=l;US.set(U);await api('usave',{user:l})})()");A.wait_for_timeout(800)
    P.click('#ptRef');P.wait_for_timeout(1200)
    ok('finance switched off: no accounts tab and no balance',P.locator('[data-pt]').count()==0 and 'PST-T1' not in P.inner_text('#ptl'))
    ok('no js errors',not errs and not pe)
    P.click('#ptOut');P.wait_for_timeout(1500)
    ok('logout returns to the login screen',P.is_visible('#login'))
    b.close()
