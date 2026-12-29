"""Check that the published verification records refer to the actual APK.

This is a consistency check. Run the instrumentation and host tests separately.
Audio deadline misses are printed independently of functional pass/fail.
"""
from pathlib import Path
import hashlib
import re
import xml.etree.ElementTree as ET
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
apk = root / 'dist/R.Hit.apk'
version = ET.parse(root/'app/src/main/AndroidManifest.xml').getroot().attrib[
    '{http://schemas.android.com/apk/res/android}versionName']
folder = root / 'docs/verification' / version
sha = hashlib.sha256(apk.read_bytes()).hexdigest()


def require(condition, msg):
    if not condition:
        raise SystemExit(msg)


def log(name):
    record = folder/(name+'.txt')
    require(record.is_file(), f'Missing verification record for {version} {name}')
    return record.read_text()


offline = 'Airplane / Wi-Fi / mobile data / default route\n1\n0\n0\nActive default network: none'


def android(name, release, marker, pages='4096', digest=sha):
    abi = 'x86' if release == 8 else 'x86_64'
    if release == 8:
        release = '8.0.0'
    text = log(name)
    require(text.startswith(f'dist/R.Hit.apk: OK\n{digest}  dist/R.Hit.apk\n{release}\n{abi}\n{pages}\n'),
            f'{name} has a different APK, Android version or page size')
    require(f'RHIT {marker}PASS' in text and 'FAIL' not in text, f'{name} did not pass')
    if marker != 'ANDROID RUNTIME ':
        require(text.count(offline) == 2 and text.rstrip().endswith(offline),
                f'{name} lacks before and after offline checks')
    print(name, 'verified')
    return text


require((root/'dist/SHA256SUMS').read_text().strip() == f'{sha}  dist/R.Hit.apk', 'Wrong package digest')
require(sha in (root/'docs/ENGINE.md').read_text(), 'Update the engineering report')
ui = log('host')
viewports = re.findall(r'^(ar|en) (\d+) (\d+) five controls verified in six display states, loop, click and reset taps passed$', ui, re.M)
widths = {lang: {(w, h) for l, w, h in viewports if l == lang} for lang in ('ar', 'en')}
require(len(viewports) == 28 and len(widths['en']) == 14 and widths['ar'] == widths['en']
        and ('852', '393') in widths['ar'] and ('400', '280') in widths['ar']
        and 'Using packaged assets' in ui and 'Using working interface' not in ui,
        'Incomplete packaged transport tests')
require(sha + '  dist/R.Hit.apk' in log('package') and 'All 55 APK entries match the rebuild' in ui
        and 'Host validation passed.' in ui, 'Missing host verification')
require('Restore integrity: 6 incomplete archives rejected before save, failed commit cleaned up, original PCM unchanged' in ui,
        'Missing archive integrity and rollback test')
print('Packaged transport checked in 168 configurations')
installs = log('installed').splitlines()
expected = [('11', 4096), ('15', 4096), ('8.0.0', 4096)]
records = []
for line in installs:
    item = re.fullmatch(r'(emulator-[0-9]+) Android ([0-9.]+) PAGE_SIZE=(\d+) bytes=(\d+) SHA256=([a-f0-9]{64})', line)
    require(item and int(item[4]) == apk.stat().st_size and item[5] == sha, 'Installed APK mismatch')
    records.append((item[1], item[2], int(item[3])))
require(len(set(serial for serial, _, _ in records)) == len(records) and
        sorted((release, pages) for _, release, pages in records) == expected,
        'Missing or duplicated emulator installation')
print(len(records), 'installed APK hashes match')
package = log('package')
require('Backup and cleartext disabled' in package and
        all(f'Verified using v{n} scheme (APK Signature Scheme v{n}): true' in package for n in (2, 3)),
        'Missing manifest and signing checks')
cert = re.search(r'^Signing certificate SHA-256 ([a-f0-9]{64})$', package, re.MULTILINE)
require(cert and cert[1] in (root/'docs/ENGINE.md').read_text(), 'Update the signing certificate')
baseline = '263c789ff71433e4959b7fe3a6eedfd13ecbffb4d69619d9fb19c800a763eb61'
previous = 'dc35336ad383dd4603174f4b24d1d07ca95b22cfbd5de39b65d8855dce3ed302'
legacy = '21ecb09b62c1a877c3bdfb4687456bafe8d6dda31cda9f6e4d0053d62a96f6d0'
require('p.rhit.preview' == ET.parse(root/'app/src/main/AndroidManifest.xml').getroot().attrib['package']
        and cert[1] != legacy and f'p.rhit {baseline}' in log('alongside')
        and f'p.rhit.preview {sha}' in log('alongside'), 'Missing separate preview installation')
upgrade = android('android-11-upgrade', 11, 'UPGRADE ')
require('Comparison APK signing certificate matches' in package
        and cert[1] == 'e3e3a11a5bb85aa8b4f135bd4f41dc1ac6a274a53a9cb913f47b300cd47fc0fa'
        and 'Previous preview SHA-256 fd883aeeb8b601b8221ef333506e015b9e0bbbc825eb61fdbf6d46afa0f61302' in upgrade
        and 'RHIT UPGRADE before PASS' in upgrade and 'RHIT UPGRADE after PASS' in upgrade
        and 'Arabic project, 48000 exact PCM frames, trim, gain, undo and redo survived the update' in upgrade,
        'Incomplete upgrade check')
benchmark = log('benchmark')
source = hashlib.sha256((root/'app/src/main/cpp/live.cpp').read_bytes()).hexdigest()
require('new source SHA-256 ' + source in benchmark and sha in benchmark and
        'old source SHA-256 d06d98444febdb671c168dad60ce852bb3a1f4b43e1d17b22483286c110b7f57' in benchmark,
        'Wrong benchmark source')
sections = benchmark.split('Renderer ')[1:]
require([section.splitlines()[0] for section in sections] == ['old','new','new','old'],
        'Incomplete host run order')
for section in sections:
    for kind in ['mix','keys','kit','bass','pad']:
        data = re.search(rf'^{kind} 480000 frames, median ([0-9.]+) ms, range ([0-9.]+) to ([0-9.]+) ms, '
                         r'differing samples=0, max PCM error=0$', section, re.MULTILINE)
        require(data and 0 < float(data[2]) <= float(data[1]) <= float(data[3]),
                'Invalid host comparison for ' + kind)
paired = android('android-11-compare', 11, 'MIX COMPARISON ')
require('old APK SHA-256 ' + previous in paired and 'new APK SHA-256 ' + sha in paired,
        'Wrong APKs in paired test')
transfer = android('android-11-transfer', 11, 'PROJECT TRANSFER ')
require('old APK SHA-256 ' + baseline in transfer and 'new APK SHA-256 ' + sha in transfer and
        'Original archive written, six tracks with two edits of a shared take' in transfer and
        'Fresh identity, Arabic lyrics, clip timing, 48000 exact take frames and 480000 exact stereo WAV frames' in transfer,
        'Incomplete project transfer between APKs')
measurements = re.findall(
    r'Renderer (old|new)\nWall ns \[(\d+, \d+, \d+)\] thread CPU ns \[(\d+, \d+, \d+)\]\n'
    r'98304 frames, 192 blocks, exact PCM, medianNs=(\d+) cpuNs=(\d+)', paired)
require([row[0] for row in measurements] == ['old','new','new','old'], 'Incomplete Android comparison')
for _, wall, cpu, median, thread in measurements:
    for values, middle in [(wall, median), (cpu, thread)]:
        numbers = sorted(map(int, values.split(', ')))
        require(numbers[0] > 0 and numbers[1] == int(middle), 'Incorrect Android median')
require('96 takes, 90974 slots, 4885 forced overflow slots, all samples verified' in log('host'),
        'Missing randomized desktop burst checks')
host = log('host')
with ZipFile(apk) as archive:
    require(f'All {len(archive.namelist())} APK entries match the rebuild' in host,
            'Missing comparison with a rebuild')
for phrase in ['Host validation passed',
               'full 256-packet drain, wrap, 7 middle gaps and 1 trailing gap preserved',
               '8388608 concurrent samples match, stop, restart and disconnect passed', 'Prepared backing matches live PCM',
               'MIDI readback', 'Input meter: 13 lengths',
               'Delay probe: 11 known responses, 9 rejection cases passed',
               'Concurrent counter range and on-demand spectrum passed']:
    require(phrase in host, f'Host test missing: {phrase}')
comparisons = re.findall(r'live compare: (\d+) frames, differing samples=\d+, max PCM error=(\d+)', host)
require(len(comparisons) == 6 and sum(int(n) for n, _ in comparisons) == 1860521 and
        all(int(delta) <= 1 for _, delta in comparisons), 'Live mix comparison incomplete')
require('Input 446.00 Hz -> 440.02 Hz' in log('poly'), 'Missing local model comparison')
memory = log('live-memory')
for instrument in ('Keys', 'Bass'):
    peak = re.search(rf'{instrument}: 128 pitches, 6533120 samples, maximum absolute error ([0-9.e+-]+)', memory)
    require(peak and 0 <= float(peak[1]) < 1e-8, 'Missing oscillator comparison for ' + instrument)
require('Kit scheduling: 125150 exact samples, overlapping drum order and noise verified' in memory,
        'Invalid overlapping percussion schedule')
require('Live start: 8 queue decisions passed, backing and desktop unchanged' in host, 'Missing startup queue checks')
accuracy = re.search(r'Pad: 128 pitches, 5336064 samples, maximum absolute error ([0-9.e+-]+)', memory)
require(accuracy and 0 <= float(accuracy[1]) < 1e-8, 'Missing pad accuracy check')
require('Scheduling: 6 instruments, 93456 samples, note order and seeks verified' in memory
        and 'Drums: 67584 exact samples across cache boundary, noise sequence unchanged' in memory,
        'Missing note or percussion regression check')
for marker in ['Java fallback sessions=2 frames=100834 differing samples=0 max PCM error=0',
               'Sanitized native sessions=36 frames=1771228 differing samples=0 max PCM error=0']:
    require(marker in memory, 'Missing stress result ' + marker)
for marker in ['Playback budget: sustained load', 'Demo JNI pass 3:', 'Demo Java pass 3:']:
    require(marker in host, 'Missing host result ' + marker)
require('runtime error:' not in host and 'WARNING in native method:' not in host, 'Native runtime error')
for n in [24, 64]:
    require(re.search(rf'Live {n} tracks: 480000 frames, max PCM error=[01], .*late \d+/938', host),
            f'Incomplete {n} track comparison')
require('1024 simultaneous voices, 88392 stereo frames, 64-bit seeks, zero C++ new calls' in memory
        and 'AddressSanitizer' not in memory and 'runtime error:' not in memory and 'WARNING in native method:' not in memory, 'Missing native memory check')
require(host.count('offline pass') >= 5, 'Missing UI cases')
for case in ['en 393', 'ar 390', 'ar 320', 'en 852', 'ar 800']:
    require(f'{case} offline pass' in host, f'Missing timing UI check at {case}')
require('80/80 estimates' in log('probe') and 'Weak return rejected 80/80' in log('probe') and
        'reflections rejected 24/24' in log('probe'), 'Missing delay stress results')
require('identical mix, shared takes, trim and timing warnings' in host,
        'Project round-trip lost recording timing information')
require(log('bridge').count('Stereo to mono graph loopback pass') == 2, 'Missing desktop check')
print('R.Hit', version, sha)
full = android('android-11', 11, '')
touch = android('android-11-touch', 11, 'TOUCH ')
require('Installed application matches dist/R.Hit.apk' in touch
        and re.findall(r'^Captured (en|ar) 960x540 viewport \[640,336\]$', touch, re.M) == ['en', 'ar'],
        'Missing installed landscape capture')
taps = re.findall(r'^Screen tap (\w+) at (\d+),(\d+)$', touch, re.M)
require([action for action, _, _ in taps] == ['play', 'reset', 'record', 'record']
        and all(0 < int(x) < 960 and 0 < int(y) < 540 for _, x, y in taps)
        and len(set(taps)) == 3 and taps[-2] == taps[-1],
        'Incomplete Android touch sequence')
require(re.search(r'^Demo frames=480000 underruns=\d+$', touch, re.M)
        and re.search(r'^Recorded frames=[1-9]\d*$', touch, re.M),
        'Incomplete touch playback or recording')
lifecycle = android('android-11-lifecycle', 11, 'USB LIFECYCLE ')
for phrase in ['Installed application matches dist/R.Hit.apk',
               'Visible controls selected Desktop from the microphone default',
               'Home closed the idle connection. No outgoing audio observed',
               'Explicit switch to microphone after resume. No automatic reconnection']:
    require(phrase in lifecycle, 'Incomplete Android connection lifecycle test')
require('MissingWebViewPackageException' in log('android-8-renderer') and
        'SIGTRAP' in log('android-15-renderer') and 'Renderer lost' in log('android-15-renderer'),
        'Missing provider diagnostic evidence')
switch = android('android-11-switch', 11, 'SWITCH ')
require('session, MIDI and history preserved' in switch and 'channel edit survives reload, undo and redo' in switch,
        'Missing cross-editor revision check')
for name, release, label in [('android-8-reopen', 8, 'REOPEN '),
                             ('android-11-reopen', 11, 'REOPEN '),
                             ('android-11-loss', 11, 'LOSS '),
                             ('android-15-reopen', 15, 'REOPEN ')]:
    recording = android(name, release, label)
    capture = re.search(r'Before opening WebView, saved (\d+) frames in revision 2', recording)
    require(capture and int(capture[1]) >= 38400, f'Incomplete recording in {name}')
    if release in (8, 15):
        print('Checking the saved recording after WebView loss on Android', release)
        require('Recording reopened in native editor after WebView failure' in recording,
                'Missing recording after system renderer failure')
    require('Project identity, Arabic lyrics, byte-identical PCM, undo and redo verified' in recording,
            'Recording handoff verification missing')
    if label=='LOSS ':
        require('Renderer terminated after saved mute. Native editor opened revision 3' in recording,
                'Missing saved WebView edit after renderer loss')
native_reports = []
for release in (8, 15):
    for suffix in ('native', 'recovery'):
        native = android(f'android-{release}-{suffix}', release, suffix.upper()+' ')
        require('Native denoise and original take retention pass' in native and
                'Quick recorder AudioRecord + SQLite pass' in native and
                'Android LV2, CLAP, VST3 and ARA2 pass' in native, 'Missing native editor checks')
        native_reports.append(native)
runtime = android('android-15-runtime16', 15, 'ANDROID RUNTIME ', '16384')
require('Android rotation, five transport buttons and both languages pass' in full
        and full.count('Installed WebView transport') == 4, 'Missing Android rotation test')
require('Live diagnostics and prepared display pass' in full, 'Missing diagnostics check')
require('96 Android blocks with click and seek, max PCM error=0' in runtime, 'Missing 16 KiB comparison')


def playback_check(name, release, digest=sha):
    stream = android(name, release, 'LIVE ', digest=digest)
    if digest == sha:
        queued = re.findall(r'Live queue at play=(\d+) frames', stream)
        require(len(queued) == 2 and all(1024 <= int(n) <= 3072 and int(n) % 512 == 0 for n in queued),
                'Invalid live startup queue')
    comparison = re.search(r'96 Android blocks with click and seek, max PCM error=(\d+) referenceNs=(\d+) nativeNs=(\d+)', stream)
    require(comparison and int(comparison[1]) <= 1 and min(map(int, comparison.group(2, 3))) > 0,
            'Missing Android sample comparison')
    for label, count, changes in [('Unedited demo', 938, 0), ('Playback with live edit', 891, 1)]:
        playback = re.search(rf'{label} native=true blocks={count} late=(\d+) totalRenderNs=(\d+) '
                             rf'worstNs=(\d+) queue=(\d+) underruns=(\d+) swaps={changes} position=480000', stream)
        require(playback and int(playback[1]) <= count and 0 < int(playback[3]) <= int(playback[2]),
                'Invalid live playback result')
        print(playback[0])
    cursor = re.search(r'Adaptive cursor with click frames=480000 prepared=(\w+) static=(\w+) queue=(\d+) underruns=(\d+)', stream)
    require(cursor and (cursor[2]=='false' or int(cursor[3])==120000), 'Invalid adaptive range')
    if int(playback[5]) >= 3 and 20*int(playback[1]) >= 891:
        require(cursor[1]=='true', 'Did not adapt after repeated starvation')
    print(cursor[0])

for release in (8, 11, 15):
    playback_check(f'android-{release}-live', release)
for source, digest in [('previous', previous), ('current', sha)]:
    for run in ['first', 'repeat']:
        playback_check(f'android-8-alone-{source}-{run}', 8, digest)

for fmt in ['wav', 'loop', 'multi', 'stems', 'midi', 'pdf', 'project']:
    require(f'Android {fmt} export ' in full and all(f'Native project {fmt} bytes=' in report for report in native_reports),
            f'Missing {fmt} output')
for name in ['Live', 'Prepared']:
    result = re.search(rf'^{name} .*?"\[\d+,(\d+),.*?frames=480000', full, re.MULTILINE)
    require(result, f'Incomplete {name} playback trace')
    print(f'{name} demo, 480000 frames, {result[1]} reported underruns')
for release in (8, 11, 15):
    recovery = android(f'android-{release}-interruption', release, 'INTERRUPTION ')
    for phrase in ['force-stop confirmed', 'Verified saved prefix', 'no duplicate', 'a retry saved one revision']:
        require(phrase in recovery, f'Missing interruption check: {phrase}')
    packets = android(f'android-{release}-packets', release, 'PACKET INPUT ')
    for phrase in ['Installed application matches dist/R.Hit.apk',
                   'Sent 160 complete packets and 512 bytes of an unfinished packet',
                   '81920 exact samples. Partial packet excluded',
                   'Native USB buttons: cancel, connect, microphone default and source selection passed',
                   'USB loss blocked recording until explicit microphone selection',
                   'Separate Arabic recovery project at 0 s. Original revision 1, no pending capture, zero drops']:
        require(phrase in packets, f'Missing desktop interruption check: {phrase}')
if (folder/'android-11-overdub-first.txt').is_file():
    require(sha in log('android-11-overdub-first'), 'Incorrect initial overdub digest')
    if 'FAIL' in log('android-11-overdub-first'):
        print('Initial Android 11 timing observation failed. Checking the repeats below.')
for release in (8, 11, 15):
    text = android(f'android-{release}-overdub', release, 'OVERDUB ')
    require('Original delay preference restored synchronously' in text, 'Delay cleanup missing')
    require('cancellation left no audio' in text and text.count('undo and redo pass') == 2,
            'Incomplete cancellation or revision coverage')
    for phrase in ['Packaged detector recovered 3722 frames', 'Denied permission and cancellation preserved',
                   'Manual 17 ms advance shared across editors']:
        require(phrase in text, 'Missing delay control check')
    probe = re.search(r'Virtual delay test input=(\d+) playhead=(\d+) result=-1', text)
    require(probe and min(int(probe[1]), int(probe[2])) >= 24000, 'Missing unreliable input rejection')
    observed = re.findall(r'Active pairs=(\d+) lastOutput=(\d+) lastInput=(\d+) rangeFrames=(\d+) warning=(true|false)', text)
    require(len(observed) == 2, 'Missing active timing observations')
    for i, length in enumerate([48000, 612000]):
        result = re.search(rf'Backing frames={length} playhead=(\d+) input=(\d+) static=(\w+) underruns=(\d+)', text)
        require(result and 24000 <= int(result[1]) <= length and int(result[2]) >= 72000,
                f'Missing backing output or input for {length} frames')
        require(length == 48000 or result[3]=='false', 'Streaming path was not reached')
        count, head, captured, spread, warning = observed[i]
        require(int(count) >= (1 if i == 0 else 3) and 0 < int(head) <= int(result[1])
                and 0 < int(captured) <= int(result[2]), 'Invalid playhead observations')
        if (int(count) >= 3 and int(spread) > 4800) or int(result[4]) > 0:
            require(warning == 'true', 'Missing warning for unstable timing')
        print(result[0], f'active range {int(spread)/48:.1f} ms, warning={warning}')
        if length == 612000:
            skew = (int(result[1]) - int(result[2]))/48
            print(f'  Final output and input counts differ by {skew:+.1f} ms. These are separate counters, not hardware latency.')

for server in ['jack', 'pipewire', 'pipewire-repeat']:
    text = android(f'android-11-{server}', 11, 'DESKTOP INPUT ')
    require('Installed application matches dist/R.Hit.apk' in text and
            '250 ms position, undo and redo verified' in text, 'Missing desktop recording checks')
    require('Separate receive and return clients connected' in text and
            'Test relay discarded blocks: 0' in text, 'Incomplete test relay')
    probe = re.search(r'Desktop input frames=(\d+) probe blocks offered=(\d+) complete markers=(\d+) '
                      r'unexpected samples=(\d+) Android drops=(\d+)', text)
    require(probe and int(probe[1]) >= 96000 and 64 <= int(probe[3]) <= 8*int(probe[2])
            and int(probe[4]) == 0, f'Incorrect {server} return signal')
    overflows = re.search(r'Disconnected. Overflow blocks: (\d+)', text)
    require(overflows and int(overflows[1]) == 0, f'Companion overflow on {server}')
    queue = re.search(r'USB blocks=(\d+) peak=(\d+) missing=(\d+) output drops=(\d+)', text)
    require(queue and int(queue[1])*512 == int(probe[1]) and 1 <= int(queue[2]) <= 256
            and int(queue[3]) == int(queue[4]) == int(probe[5]) == 0, f'Packet loss on {server}')
    print(probe[0], 'companion overflow blocks='+overflows[1])
