"""Confirm that the initial transport never hides behind the fixed tabs."""
import argparse
import mimetypes
from pathlib import Path
import shutil
from zipfile import ZipFile

from playwright.sync_api import sync_playwright

parser = argparse.ArgumentParser()
parser.add_argument('--source-ui', action='store_true', help='Check the working interface before packaging.')
options = parser.parse_args()
root = Path(__file__).resolve().parents[1]
home = 'https://rhit.invalid/'
sizes = [(320, 660), (390, 844), (852, 393), (640, 360), (568, 320),
         (480, 320), (915, 412), (720, 300), (430, 350), (800, 1160), (471, 300), (531, 320), (844, 280), (400, 280)]
with ZipFile(root / 'dist/R.Hit.apk') as apk, sync_playwright() as pw:
    def intercept(route):
        path = 'assets/' + route.request.url[len(home):]
        if not route.request.url.startswith(home) or path not in apk.namelist():
            raise ValueError(route.request.url)
        data = apk.read(path)
        if options.source_ui and path in ('assets/studio.css','assets/studio.js'):
            data = (root / 'app/src/main' / path).read_bytes()
        route.fulfill(body=data, content_type=mimetypes.guess_type(path)[0])

    browser = pw.chromium.launch(executable_path=shutil.which('chromium'))
    (root / 'build').mkdir(exist_ok=True)
    print('Using working interface' if options.source_ui else 'Using packaged assets')
    for locale in ['ar', 'en']:
        page = browser.new_page(locale=locale, has_touch=True, offline=True, service_workers='block')
        errors = []
        page.on('pageerror', lambda error: errors.append(str(error)))
        page.route('**/*', intercept)
        page.goto(home + 'index.html')
        assert page.evaluate('!navigator.onLine')
        assert page.locator('html').get_attribute('lang') == locale
        page.evaluate('document.fonts.ready')
        for width, height in sizes:
            page.set_viewport_size({'width': width, 'height': height})
            page.evaluate('window.scrollTo(0,0)')
            for state in ['', 'play', 'record', 'guide', 'prepare', 'review']:
                page.evaluate("""mode => {
                    state=mode;
                    // Exercise a long timer and full-scale meter alongside a 48-character title.
                    // This is a display fixture. No real-time duration is implied.
                    const title=p.title;
                    if(mode==='record'){
                        p.title=(ar()?'مشروع مسجّل ':'Session ').repeat(7).slice(0,48);
                        inputHistory=[32768,2,Array(128).fill(32768)];
                        sec=14459.875; level=100;
                    }else{
                        inputHistory=null; sec=0; level=0;
                    }
                    draw();
                    p.title=title;
                }""", state)
                problem = page.evaluate("""() => {
                    const rect=selector=>document.querySelector(selector).getBoundingClientRect();
                    const nav=rect('nav'),clock=rect('#timer'),status=rect('.status');
                    if(document.body.scrollWidth>innerWidth||scrollY)return 'page scrolled';
                    if(status.bottom>clock.top+1)return 'status covers timer';
                    if(state==='record'){
                        const timer=document.querySelector('#timer');
                        if(timer.textContent!=='240:59.87'||timer.scrollWidth>timer.clientWidth+1)
                            return 'long timer overflow';
                        const peak=document.querySelector('#inputPeak');
                        if(!peak.textContent.includes('0.0 dBFS')||peak.getBoundingClientRect().right>innerWidth)
                            return 'missing or clipped full-scale reading';
                    }
                    for(const action of ['play','record','loop','click','reset']){
                        const el=document.querySelector('.transport [data-a="'+action+'"]');
                        const b=el.getBoundingClientRect();
                        const locked=['guide','record','review','prepare'].includes(state);
                        const disabled=action==='record'?['review','prepare'].includes(state):locked&&action!=='play';
                        if(el.disabled!==disabled)return 'incorrect availability '+action;
                        const label=el.getAttribute('aria-label');
                        if(!label||label==='undefined'||ar()!==/[ا-ي]/.test(label))return 'wrong language '+action;
                        if(['loop','click'].includes(action)&&el.getAttribute('aria-pressed')!==String(!!p[action]))
                            return 'toggle state '+action;
                        if(b.top<0||b.bottom>nav.top||b.left<0||b.right>innerWidth)return 'clipped '+action;
                        const size=innerWidth>innerHeight&&innerHeight<=500?44:39;
                        if(b.width<size||b.height<size)return 'too small '+action;
                        const x=b.left+b.width/2,y=b.top+b.height/2;
                        for(const [dx,dy] of [[0,0],[0,16],[0,-16],[16,0],[-16,0]])
                            if(!el.contains(document.elementFromPoint(x+dx,y+dy)))return 'covered '+action;
                        if(clock.left<b.right&&clock.right>b.left&&clock.bottom>b.top&&clock.top<b.bottom)
                            return 'timer covers '+action;
                    }
                    return '';
                }""")
                if (not state and width in [480, 568, 852]) or problem:
                    page.screenshot(path=str(root / 'build' / f'transport-{locale}-{width}-{state or "idle"}.png'))
                assert not problem, (locale, width, height, state, problem)
            page.evaluate('() => {state=""; sec=1; draw()}')
            for key in ('loop', 'click'):
                toggle = page.locator(f'.transport [data-a="{key}"]')
                before = toggle.get_attribute('aria-pressed')
                for expected in ('false' if before == 'true' else 'true', before):
                    toggle.tap()
                    assert toggle.get_attribute('aria-pressed') == expected
            page.locator('.transport [data-a="reset"]').tap()
            assert page.evaluate('sec===0&&scrollY===0')
            assert not errors, errors
            print(locale, width, height, 'five controls verified in six display states, loop, click and reset taps passed')
        page.close()
    browser.close()
