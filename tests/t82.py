# الفاصلة العشرية: «0,025» كسر وليست 25، في القراءة وفي حقول سعر الصرف وفي جدول العملات المحفوظ
import os;APP='file://'+os.environ.get('PST_HTML',os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','portist_invoice.html'))
from playwright.sync_api import sync_playwright
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
with sync_playwright() as p:
    b=p.chromium.launch();pg=b.new_page(viewport={'width':1300,'height':900});errs=[];pg.on('pageerror',lambda e:errs.append(str(e)))
    pg.goto(APP);pg.wait_for_timeout(400)
    pg.fill('#lgName','م');pg.fill('#lgUser','admin');pg.fill('#lgPass','secret1');pg.fill('#lgPass2','secret1');pg.click('#lgGo');pg.wait_for_timeout(600)
    n=lambda *a:pg.evaluate("a=>a.map(num)",list(a))
    ok('comma after zero is a decimal',n('0,025','0,125','-0,125','0,5','٠,٠٢٥','۰٫۰۲۵','00,250')==[.025,.125,-.125,.5,.025,.025,.25])
    ok('thousands and other forms unchanged',n('1,250','1,250,000','-3,500','12,5','1,250.75','1.250,75','1.250.000','10,000','100,250','1.250','0.025','',None,'0','0,')==[1250,1250000,-3500,12.5,1250.75,1250.75,1250000,10000,100250,1.25,.025,0,0,0,0])
    # جدول العملات: ما حُفظ سابقاً بالفاصلة يُقرأ صحيحاً، والجديد يُحفظ بالنقطة
    pg.evaluate("()=>{const M=curMap();M['₺'].rate='0,025';M['$'].rate='1';LS.set('pst_curr',M)}")
    ok('stored comma rate gives the right cross rate',pg.evaluate("[curRate('₺','$'),curRate('$','₺')]")==[.025,40])
    pg.evaluate("setMode('set')") if pg.evaluate("typeof setMode==='function'") else None
    pg.evaluate("()=>{const g=$('gCur');for(let e=g;e&&e!==document.body;e=e.parentElement){e.hidden=false;if(getComputedStyle(e).display==='none')e.style.display='block'}curSet()}")
    r=pg.locator('#gCur input[data-cf=rate][data-ci="₺"]');r.fill('0,03');r.blur();pg.wait_for_timeout(200)
    r.fill('0,031');r.blur();pg.wait_for_timeout(200)
    ok('currency table saves a dot decimal',pg.evaluate("curGet('₺').rate")=='0.031' and r.input_value()=='0.031')
    # حقل سعر الصرف في نافذة التكلفة
    pg.evaluate("()=>{const e=$('cc_fx');for(let x=e;x&&x!==document.body;x=x.parentElement){x.hidden=false;if(getComputedStyle(x).display==='none')x.style.display='block'}}")
    fx=pg.locator('#cc_fx');fx.fill('0,025');ok('rate is right while typing',pg.evaluate("num($('cc_fx').value)")==.025)
    fx.blur();pg.wait_for_timeout(100);ok('cost dialog rate becomes 0.025',fx.input_value()=='0.025')
    ok('no page errors',not errs)
    if errs:print(errs[:3])
    b.close()
