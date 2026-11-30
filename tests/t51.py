# الرموز الجمركية داخل نظام ستوك التصديرات: إضافة/تعديل/بحث/حذف + استيراد وتصدير CSV + النسخة الاحتياطية
import csv,io
from playwright.sync_api import sync_playwright
BASE='http://localhost:8790'
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
f1='/tmp/hs_imp.csv'
open(f1,'w',encoding='utf-8-sig').write('الرمز الجمركي;الوصف;Name EN;الوحدة;ملاحظات\r\n"6109.10.00";"قمصان ""قطنية""";Cotton T-shirts;pcs;"سطر 1\nسطر 2"\r\n٥٢٠٨١١٠٠;نسيج قطني;;kg;\r\n12;رمز قصير;;;\r\n7208.10;;;;\r\n')
f2='/tmp/hs_imp2.csv'
open(f2,'w',encoding='utf-8').write('8501.10,محرك صغير\n8501.20,محرك كبير,Large motor,pcs\n')
with sync_playwright() as p:
    b=p.chromium.launch();ctx=b.new_context(viewport={'width':1300,'height':900},accept_downloads=True);A=ctx.new_page();errs=[];A.on('pageerror',lambda e:errs.append(str(e)))
    A.goto(BASE);A.wait_for_function('typeof SRV!=="undefined"&&SRV.on')
    A.fill('#lgName','م');A.fill('#lgUser','admin@portist.com');A.fill('#lgPass','secret1');A.fill('#lgPass2','secret1');A.fill('#lgKey','k');A.click('#lgGo')
    A.wait_for_function('typeof ME!=="undefined"&&!!ME',timeout=15000);A.wait_for_timeout(1200)
    dl=[];A.on('dialog',lambda d:(dl.append(d.message[:60]),d.accept()))
    A.click('#sd_x');A.wait_for_timeout(800)
    ok('tab exists',A.evaluate("!!document.querySelector('[data-xt=hs]')"))
    A.click('[data-xt=hs]');A.wait_for_function('XH.loaded',timeout=8000)
    ok('empty state',A.is_visible('.xsEmpty'))
    A.click('[data-xa=nh]');A.fill('#xhCode','12');A.fill('#xhName','x');A.click('#xhSave')
    ok('short code refused in the form',A.evaluate("$('xhErr').textContent.length>0")and A.evaluate("XH.items.length")==0)
    A.fill('#xhCode','6109.10.00');A.fill('#xhName','قمصان قطنية');A.fill('#xhEn','Cotton T-shirts');A.fill('#xhUnit','pcs');A.click('#xhSave');A.wait_for_timeout(800)
    ok('code added and listed',A.evaluate("XH.items.length")==1 and 'قمصان قطنية' in A.inner_text('#xs'))
    A.click('[data-xa=nh]');A.fill('#xhCode','6109-10-00');A.fill('#xhName','قمصان قطنية');A.click('#xhSave');A.wait_for_timeout(600)
    ok('duplicate refused with message',A.evaluate("XH.items.length")==1 and len(A.inner_text('#xhErr'))>3)
    A.click('#mXh [data-close]');A.wait_for_timeout(300)
    A.click('[data-xa=eh]');A.fill('#xhName','قمصان قطنية (معدّل)');A.click('#xhSave');A.wait_for_timeout(800)
    ok('edit saved',A.evaluate("XH.items[0].name")=='قمصان قطنية (معدّل)')
    # استيراد: ملف مختلط (فاصلة منقوطة، اقتباس، أرقام عربية، صفوف سيئة) — تحديث الموجود
    A.evaluate("XH.rep=null")
    with A.expect_file_chooser() as fc:A.click('[data-xa=hi]')
    fc.value.set_files(f1);A.wait_for_function('XH.rep',timeout=8000);A.wait_for_timeout(500)
    r=A.evaluate("XH.rep")
    ok('import report: same code with another description is ADDED (not merged); 2 rejected',r['added']==2 and r['updated']==0 and r['badN']==2 and r.get('dup',0)==0)
    ok('Arabic digits normalised + multiline note kept',A.evaluate("XH.items.some(x=>x.id.startsWith('52081100|'))&&XH.items.filter(x=>x.id.startsWith('61091000|')).length===2&&XH.items.find(x=>x.name.includes('\"قطنية\"')).notes.includes('سطر 2')"))
    ok('one confirm asked (nothing existed to update)',len(dl)==1)
    # ملف بلا ترويسة (ترتيب الأعمدة الافتراضي) بفاصلة
    with A.expect_file_chooser() as fc:A.click('[data-xa=hi]')
    fc.value.set_files(f2);A.wait_for_function("XH.items.length===5",timeout=8000)
    ok('headerless file imported by column order',A.evaluate("XH.items.find(x=>x.id.startsWith('850120|')).unit")=='pcs' and A.evaluate("XH.items.find(x=>x.id.startsWith('850110|')).name")=='محرك صغير')
    # بحث
    A.fill('[data-xf=hq]','8501');A.wait_for_timeout(300)
    ok('search by code prefix',A.locator('.ccT tbody tr').count()==2)
    A.fill('[data-xf=hq]','٦١٠٩');A.wait_for_timeout(300)
    ok('search accepts Arabic digits',A.locator('.ccT tbody tr').count()==2)
    A.fill('[data-xf=hq]','')
    # تصدير + نموذج
    with A.expect_download() as d:A.click('[data-xa=hc]')
    rows=list(csv.reader(io.StringIO(open(d.value.path(),encoding='utf-8-sig').read())))
    ok('CSV export: header + 5 rows, round-trips quotes',rows[0][0]=='Code' and len(rows)==6 and any('"قطنية"' in r[1] for r in rows))
    with A.expect_download() as d:A.click('[data-xa=ht]')
    ok('template downloads',len(open(d.value.path(),encoding='utf-8-sig').read())>40)
    # حذف
    n=len(dl);A.click('[data-xa=dh] >> nth=0');A.wait_for_timeout(800)
    ok('delete asked for confirmation and removed',len(dl)==n+1 and A.evaluate("XH.items.length")==4)
    # حذف الكل: يلزم كتابة كلمة التأكيد
    A.evaluate("window.__pv='خطأ';window.prompt=()=>window.__pv")
    A.click('[data-xa=da]');A.wait_for_timeout(600)
    ok('delete-all with a wrong confirmation word does nothing',A.evaluate("XH.items.length")==4)
    A.evaluate("window.__pv='حذف'");A.click('[data-xa=da]');A.wait_for_function("XH.items.length===0",timeout=8000)
    ok('delete-all with the right word empties the table and hides the button',A.is_visible('.xsEmpty') and A.locator('[data-xa=da]').count()==0)
    A.evaluate("api('xshsimport',{rows:[{code:'1111',name:'a'},{code:'2222',name:'b'},{code:'3333',name:'c'}]})");A.wait_for_timeout(600);A.evaluate("xhLoad(true)");A.wait_for_function("XH.items.length===3")
    # ضمن النسخة الاحتياطية
    X=A.evaluate("bkXsDump()")
    ok('backup contains the codes',len(X['hs'])==3)
    ok('no page errors',not errs)
    b.close()
