"""Load signed APK resources with Chromium offline, without a local server."""
from pathlib import Path
from zipfile import ZipFile
import json
import mimetypes
import shutil
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
home = 'https://rhit.invalid/'
with ZipFile(root / 'dist/R.Hit.apk') as apk:
    def intercept(route):
        url=route.request.url
        key='assets/'+url[len(home):]
        if not url.startswith(home) or key not in apk.namelist():
            errors.append('Request outside APK: '+url)
            route.abort()
            return
        mime=mimetypes.guess_type(key)[0] or 'application/octet-stream'
        route.fulfill(body=apk.read(key), content_type=mime)
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=shutil.which('chromium'))
        for locale, width, height in [('en', 393, 852), ('ar', 390, 844), ('ar', 320, 660), ('en', 852, 393), ('ar', 800, 1160)]:
            page = browser.new_page(viewport={'width': width,'height': height},locale=locale, device_scale_factor=2, offline=True, service_workers='block')
            errors = []
            page.on("pageerror", lambda e: errors.append(str(e)))
            page.route('**/*',intercept)
            page.goto(home+'index.html')
            assert page.evaluate('!navigator.onLine')
            page.evaluate('document.fonts.ready')
            page.set_default_timeout(3500)
            def click(action):
                page.locator('[data-a="'+action+'"]').first.click()
                assert page.evaluate('document.body.scrollWidth <= innerWidth'),action
            assert page.locator('.lane').count() == 4
            assert page.locator('html').get_attribute('dir') == ('rtl' if locale=='ar' else 'ltr')
            for i in range(4):
                click('tab:'+str(i))
                (root / 'build').mkdir(exist_ok=True)
                page.screenshot(path=str(root / f'build/{locale}{width}-{i}.png'))
            # Deterministic display input. DSP and device tests sample PCM independently.
            assert page.evaluate("""()=>{
                const bars=all('#spectrum i'), h=el=>el.getBoundingClientRect().height;
                if(bars.length!==24 || !bars.every(el=>h(el)===0))return false;
                const title=$('#spectrum').getAttribute('aria-label');
                if (!title || ar()!==/[ا-ي]/.test(title) ||
                    bars[0].getBoundingClientRect().left>=bars[23].getBoundingClientRect().left)return false;
                bins=Array(24).fill(0); bins[13]=92; bins[23]=46; clock();
                if(h(bars[13])<42 || Math.abs(h(bars[13])-2*h(bars[23]))>1 ||
                   bars.some((bar,i)=>i!==13&&i!==23&&h(bar)>0))return false;
                bins=[];clock();
                return bars.every(el=>h(el)===0);
            }""")
            print(locale, width, '24 spectrum bars, zero baseline, frequency order and scaling passed')
            click('tab:1')
            click('step:62:1')
            assert page.evaluate("rev===2")
            click('undo')
            assert page.evaluate("rev===1")
            click('redo')
            click('copy')
            click('next')
            click('paste')
            click('quant')
            click('applyquant')
            click('mode:1')
            click('editNote:-1')
            page.fill('#notePitch','73')
            page.fill('#noteStart','199')
            page.fill('#noteLength','354')
            click('saveNote:-1')
            assert page.evaluate("track().notes.some(([s,m,d])=>m===73 && Math.abs(s-16-199/120)<1e-6 && d===354/120)")
            page.fill('#lyrics','<beat> نغمة')
            page.locator('#lyrics').blur()
            click('tab:2')
            click('rack')
            page.locator('[data-key="low"]').focus()
            page.keyboard.press('ArrowRight')
            assert page.evaluate("track().low===0.5")
            click('rackBypass')
            assert page.evaluate("track().rackBypass")
            click('close')
            click('node:3')
            click('feed:3:gate')
            assert page.evaluate("track().input_drive==='gate'")
            click('close')
            click('node:0')
            click('move:0:1')
            click('automation')
            page.locator('#curve').click(position={'x':25,'y':24})
            click('flip:h')
            click('flip:v')
            click('auto:room')
            page.locator('#curve').click(position={'x':20,'y':80})
            assert page.evaluate('track().auto.room.length===17')
            click('close')
            assert page.evaluate('track().auto.gain.length===17')
            click('tab:3')
            page.evaluate("receive('loudness',{peak:-3.2,lufs:-17.4})")
            click('target:-16')
            page.locator('[data-a^=gainMatch]').click()
            assert page.evaluate("p.limit && Math.abs(p.master-.86*Math.pow(10,1.4/20))<1e-8")
            click('backup')
            assert page.locator('[data-a=archive]').is_visible()
            click('close')
            click('menu')
            click('audio')
            click('forceLive')
            assert page.evaluate("localStorage.forceLive==='1'")
            click('forceLive')
            assert page.evaluate("localStorage.forceLive==='0'")
            page.locator('[data-key="compensation"]').focus()
            page.keyboard.press('ArrowRight')
            assert page.evaluate("localStorage.compensation==='1'")
            click('close')
            click('menu')
            click('credits')
            page.wait_for_function("document.querySelector('#license').textContent.includes('GPL')")
            click('close')
            click('projects')
            click('new')
            click('add')
            click('instrument:kit')
            click('generate')
            page.reload()
            assert page.evaluate("p.tracks.length===1 && track().notes.length>0")
            page.evaluate("recordStart=0;receive('take',{file:'sample.pcm',frames:48000,trim:0,end:1,peaks:Array(128).fill(12)})")
            click('lane:1')
            click('cutClip')
            click('applyCut')
            assert page.evaluate("p.tracks.length===3 && track().trim===.5 && p.tracks[1].end===.5 && track().file===p.tracks[1].file")
            click('undo')
            assert page.evaluate("p.tracks.length===2 && track().end===1")
            click('split:4')
            click('reverse')
            assert page.evaluate("order.join() === '3,2,1,0'")
            click('close')
            click('noise')
            click('close')
            click('menu')
            click('routing')
            click('close')
            # The optional native round trip must not be responsible for returning
            # to the studio before the recording controls are exercised.
            click('tab:0')
            fixture=root / 'build/tests/android-editor.json'
            if fixture.exists():
                page.evaluate("""nativeDoc=>{
                    const old=p; p=nativeDoc;selected=0;bar=0;
                    for(tab=0;tab<4;tab++)draw();
                    if(p.tracks[1].file!==p.tracks[2].file || p.lyrics[0]!=='كلمات')throw Error('Native data lost');
                    p=old;tab=0;draw()
                }""",json.loads(fixture.read_text()))
            # Check rapid transport changes at the JS bridge, without opening a real microphone.
            page.evaluate("""window.calls=[];
                window.Native={run: name=>calls.push(name),status:()=>'[24000,5,[]]'};
                act('play'); act('record'); act('record');""")
            assert page.evaluate("calls.join() === 'play,stop' && busy && recordPending")
            page.evaluate("receive('stopped',false)")
            assert page.evaluate("calls.join() === 'play,stop,record' && busy && !recordPending")
            page.evaluate("receive('denied')")
            assert page.evaluate("!state && !busy && p.tracks.length===2")
            page.evaluate("act('record');receive('recording');act('record');receive('error','test')")
            assert page.evaluate("!state && !busy && !recordPending && p.tracks.length===2")
            page.evaluate("""Native.audioStats=()=>'[4,7,2048,10100000,false]';
                Native.liveStats=()=>'[true,112,7,280000000,3]';audioSettings()""")
            stats=page.locator('#liveStats').inner_text()
            assert '2.50 ms' in stats and '7 / 112' in stats
            assert ('Native' if locale=='en' else 'أصلي') in stats
            assert page.evaluate("document.body.scrollWidth<=innerWidth && document.querySelector('#liveStats').scrollWidth<=innerWidth")
            page.evaluate("""closeSheet(); Native.audioStats=()=>'[4,0,480000,11111111,true]';audioSettings()""")
            assert page.locator('#liveStats').count()==0
            click('close')
            page.evaluate("window.Native.advance=fallback=>17; act('backing')")
            click('delay')
            assert page.evaluate("calls.at(-1)==='delay' && advanceMs()===17")
            page.evaluate("act('backing')")
            # Cancel prepared backing before the microphone opens.
            page.evaluate("""act('backing');act('prepareBacking');act('prepareBacking');
                window.Native.run=(name,args)=>{calls.push(name); if(name==='record')window.params=JSON.parse(args)};
                act('record');receive('preparingBacking')""")
            assert page.evaluate("params.backing && params.prepareBacking && params.captureOffset===.017 && state==='guide' && !busy")
            page.evaluate("act('undo');act('record')")
            assert page.evaluate("calls.at(-1)==='stop' && state==='guide'")
            page.evaluate("receive('captureCancelled');act('backing')")
            assert page.evaluate("!busy && !state && !backing && p.tracks.length===2")
            # A measured input history must replace the decorative ribbon during capture.
            page.evaluate("""act('record');receive('recording');
                inputHistory=[32768,2,Array(128).fill(16000)]; clock();ribbon();""")
            assert page.evaluate('params.captureOffset===0')
            assert page.evaluate("""document.querySelector('#inputPeak').innerText.includes('0.0 dBFS')
                && document.documentElement.scrollWidth<=innerWidth""")
            page.evaluate("""Native.load=id=>JSON.stringify({p,rev:4,max:4});act('record');
                receive('committed',p.id);""")
            assert page.evaluate("!busy && !state && rev===4 && selected===1 && p.tracks.length===2")
            # Persisted timing flags must be visible in both locales, with the
            # clip editor keeping its ordinary trim and split tools available.
            page.evaluate("track().checkTiming=true; receive('committed',p.id)")
            warning = 'راجع توقيت التسجيل' if locale=='ar' else 'Check take timing'
            assert warning in page.locator('#toast').inner_text()
            click('lane:1')
            message = 'تغيّر التوقيت' if locale=='ar' else 'Timing varied'
            assert message in page.locator('.clip').inner_text()
            page.evaluate('track().timingChecks=0; draw()')
            sparse = 'قياسات التوقيت غير كافية' if locale=='ar' else 'Too few timing readings'
            assert sparse in page.locator('.clip').inner_text() and message not in page.locator('.clip').inner_text()
            print(locale, width, 'sparse timing warning passed')
            assert page.locator('[data-key=trim]').is_visible()
            assert page.locator('[data-a=cutClip]').is_visible()
            click('tab:0')
            page.evaluate("track().desktopMissing=3; track().desktopFirstGap=48000; receive('committed',p.id)")
            assert ('فُقد جزء' if locale=='ar' else 'USB audio was lost') in page.locator('#toast').inner_text()
            click('lane:1')
            assert '1.000 s' in page.locator('.usbGap').inner_text()
            assert '32.0 ms' in page.locator('.usbGap').inner_text()
            assert page.evaluate('document.documentElement.scrollWidth<=innerWidth')
            click('tab:0')
            page.evaluate("linked=usb=true; act('backing')")
            assert page.locator('[data-a=delay]').count()==0
            page.evaluate("act('record')")
            assert page.evaluate("params.usb && params.captureOffset===.001")
            page.evaluate("receive('captureCancelled');act('backing');receive('disconnected',2)")
            assert page.evaluate("!linked && !usb && !busy")
            page.evaluate("act('play');receive('preparing');")
            assert page.evaluate("state==='prepare'")
            page.evaluate("receive('reviewing');act('play');receive('stopped',true)")
            assert page.evaluate("!state && !busy && sec===0")
            assert not errors, errors
            page.close()
            print(locale,width,'offline pass')
        browser.close()
