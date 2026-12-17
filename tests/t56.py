# تنقل الموبايل: شريط سفلي بأيقونات + ورقة المزيد + ترويسة مدمجة
import os;APP='file://'+os.environ.get('PST_HTML',os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','portist_invoice.html'))
from playwright.sync_api import sync_playwright
ok=lambda n,v:print(('PASS ' if v else 'FAIL ')+n)
def login(pg):
    pg.goto(APP);pg.wait_for_timeout(400)
    ok('login screen has no bottom nav',not pg.is_visible('#mnav'))
    pg.fill('#lgName','م');pg.fill('#lgUser','admin');pg.fill('#lgPass','secret1');pg.fill('#lgPass2','secret1');pg.click('#lgGo');pg.wait_for_timeout(800)
with sync_playwright() as p:
    b=p.chromium.launch()
    for W in (360,390):
        ctx=b.new_context(viewport={'width':W,'height':800},is_mobile=True,has_touch=True);pg=ctx.new_page();errs=[];pg.on('pageerror',lambda e:errs.append(str(e)))
        login(pg);t=f'[{W}px] '
        ok(t+'bottom nav is visible and fixed at the bottom',pg.is_visible('#mnav') and pg.evaluate("(()=>{const r=$('mnav').getBoundingClientRect();return Math.abs(r.bottom-innerHeight)<2})()"))
        ok(t+'6 icon buttons, each an SVG icon with an accessible name and NO text',pg.evaluate("[...document.querySelectorAll('#mnav button')].filter(b=>b.offsetParent).length")==6 and pg.evaluate("[...document.querySelectorAll('#mnav button')].filter(b=>b.offsetParent).every(b=>b.querySelector('svg')&&b.textContent.trim()===''&&b.getAttribute('aria-label')&&b.title)"))
        ok(t+'tap targets are at least 44px tall',pg.evaluate("[...document.querySelectorAll('#mnav button')].filter(b=>b.offsetParent).every(b=>b.getBoundingClientRect().height>=44&&b.getBoundingClientRect().width>=44)"))
        ok(t+'the old top tab bar is gone (no unreachable tabs)',not pg.is_visible('.bar .tabs'))
        ok(t+'compact header (<= 80px) on the home page',pg.evaluate("$('mnav')&&document.querySelector('.bar').getBoundingClientRect().height")<=80)
        ok(t+'content is not hidden under the nav (bottom padding)',pg.evaluate("parseFloat(getComputedStyle(document.body).paddingBottom)>=$('mnav').getBoundingClientRect().height"))
        for bid,mode in (('mn_h','h'),('mn_a','a'),('mn_p','p'),('mn_d','d')):
            pg.click('#'+bid);pg.wait_for_timeout(350)
            ok(t+f'{bid} opens mode {mode} and is marked current',pg.evaluate("S.mode")==mode and pg.evaluate(f"$('{bid}').classList.contains('on')&&$('{bid}').getAttribute('aria-current')==='page'") and pg.evaluate(f"document.querySelectorAll('#mnav .on').length")==1)
        pg.click('#mn_m');pg.wait_for_timeout(300)
        ok(t+'More sheet opens with chat, tasks, customers, export stock, quick invoices, settings, password, logout',pg.is_visible('#mnSheet') and pg.evaluate("[...document.querySelectorAll('#mnList .mnI')].length")==8)
        pg.keyboard.press('Escape');pg.wait_for_timeout(200)
        ok(t+'Escape closes the sheet',not pg.is_visible('#mnSheet'))
        pg.click('#mn_m');pg.wait_for_timeout(250);pg.click('#mnBk',position={'x':20,'y':20});pg.wait_for_timeout(200)
        ok(t+'tapping the backdrop closes the sheet',not pg.is_visible('#mnSheet'))
        for sd,mode in (('sd_c','c'),('sd_g','g')):
            pg.click('#mn_m');pg.wait_for_timeout(250);pg.click(f'#mnList [data-go={sd}]');pg.wait_for_timeout(350)
            ok(t+f'More -> {sd} opens mode {mode}, closes the sheet and highlights More',pg.evaluate("S.mode")==mode and not pg.is_visible('#mnSheet') and pg.evaluate("$('mn_m').classList.contains('on')"))
        pg.click('#mn_m');pg.wait_for_timeout(250);pg.click('#mnList [data-go=sd_q]');pg.wait_for_timeout(500)
        ok(t+'quick invoices mode hides the bottom nav (it has its own action bar)',not pg.is_visible('#mnav'))
        pg.evaluate("document.body.classList.remove('quick');setMode('h')");pg.wait_for_timeout(300)
        ok(t+'search is an icon; tapping it reveals the field',not pg.is_visible('#gs') and pg.is_visible('#gsBtn'))
        pg.click('#gsBtn');pg.wait_for_timeout(300)
        ok(t+'search field is shown and focused',pg.is_visible('#gs') and pg.evaluate("document.activeElement.id")=='gs')
        ok(t+'no horizontal overflow',pg.evaluate("document.documentElement.scrollWidth<=innerWidth"))
        ok(t+'no page errors',not errs)
        if errs:print(errs)
        ctx.close()
    ctx=b.new_context(viewport={'width':1300,'height':800});pg=ctx.new_page();login(pg)
    ok('[desktop] bottom nav and search icon are hidden, sidebar is shown',not pg.is_visible('#mnav') and not pg.is_visible('#gsBtn') and pg.is_visible('#side') and pg.is_visible('#gs'))
