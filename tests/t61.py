# مشاركة الحمولة عبر واتساب من داخل الشحنة + سطر الحالة
from playwright.sync_api import sync_playwright
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
import os
H=os.environ.get('PST_HTML') or '/home/claude/portist-project/portist_invoice.html'
with sync_playwright() as p:
    b=p.chromium.launch();A=b.new_context(viewport={'width':1300,'height':900}).new_page();errs=[];A.on('pageerror',lambda e:errs.append(str(e)))
    A.goto('file://'+H);A.wait_for_timeout(1500)
    A.evaluate("(()=>{const f=document.getElementById('lgName');return 1})()")
    A.evaluate("""(()=>{window.ME={id:'u',name:'t',admin:true,perms:{}};return 1})()""")
    r=A.evaluate("""(()=>{
      const h={code:'SH-9',st:'tr',cons:[
        {id:'c1',cust:'شركة النور',goods:'قطع غيار',pk:'10',cbm:'2.5',kg:'300',rcN:'مؤسسة الأمل',rcC:'بغداد',dl:[]},
        {id:'c2',cust:'شركة النور',goods:'x',pk:'10',cbm:'1',kg:'10',dl:[{pk:'4',no:'1',date:'2026-12-01'}]}],hist:[],costs:[]};
      return [whMsgCons(h,h.cons[0]),whMsgCons(h,h.cons[1])]})()""")
    ok('status shows shipment status and code',('في الطريق' in r[0] or 'In transit' in r[0]) and 'SH-9' in r[0])
    ok('receiver and weight included','مؤسسة الأمل' in r[0] and '300' in r[0] and '2.5' in r[0])
    ok('partial delivery shown','4 / 10' in r[1])
    ok('warehouse record status says in warehouse',A.evaluate("whStLine({id:'zz',code:'W1',cu:'a',lines:[]})")in('في المستودع','In warehouse'))
    A.evaluate("(()=>{window.__o=[];window.open=u=>{window.__o.push(u)};return 1})()")
    A.evaluate("(async()=>{await whShareCons({code:'SH-9',st:'tr',cons:[{id:'c1',cust:'شركة النور',pk:'1',dl:[]}],hist:[]},0)})()");A.wait_for_timeout(800)
    ok('share opens wa.me with the text',A.evaluate("window.__o.length")==1 and 'SH-9' in A.evaluate("decodeURIComponent(window.__o[0])"))
    ok('no page errors',not errs)
    b.close()
