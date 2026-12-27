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
    return (folder/(name+'.txt')).read_text()


offline = 'Airplane / Wi-Fi / mobile data / default route\n1\n0\n0\nActive default network: none'


def android(name, release, marker, pages='4096'):
    text = log(name)
    require(text.startswith(f'dist/R.Hit.apk: OK\n{sha}  dist/R.Hit.apk\n{release}\nx86_64\n{pages}\n'),
            f'{name} has a different APK, Android version or page size')
    require(f'RHIT {marker}PASS' in text and 'FAIL' not in text, f'{name} did not pass')
    if marker != 'ANDROID RUNTIME ':
        require(text.count(offline) == 2 and text.rstrip().endswith(offline),
                f'{name} lacks before and after offline checks')
    print(name, 'verified')
    return text


require((root/'dist/SHA256SUMS').read_text().strip() == f'{sha}  dist/R.Hit.apk', 'Wrong package digest')
require(sha in (root/'docs/ENGINE.md').read_text(), 'Update the engineering report')
installs = log('installed').splitlines()
expected = [(11, 4096), (11, 4096), (15, 4096), (15, 4096), (15, 16384)]
records = []
for line in installs:
    item = re.fullmatch(r'(emulator-[0-9]+) Android (\d+) PAGE_SIZE=(\d+) bytes=(\d+) SHA256=([a-f0-9]{64})', line)
    require(item and int(item[4]) == apk.stat().st_size and item[5] == sha, 'Installed APK mismatch')
    records.append((item[1], int(item[2]), int(item[3])))
require(len(set(serial for serial, _, _ in records)) == len(records) and
        sorted((release, pages) for _, release, pages in records) == expected,
        'Missing or duplicated emulator installation')
print(len(records), 'installed APK hashes match')
package = log('package')
require('Backup and cleartext disabled' in package and 'Comparison APK signing certificate matches' in package,
        'Missing manifest and signing checks')
cert = re.search(r'^Signing certificate SHA-256 ([a-f0-9]{64})$', package, re.MULTILINE)
require(cert and cert[1] in (root/'docs/ENGINE.md').read_text(), 'Update the signing certificate')
host = log('host')
with ZipFile(apk) as archive:
    require(f'All {len(archive.namelist())} APK entries match the rebuild' in host,
            'Missing comparison with a rebuild')
for phrase in ['Host validation passed', 'Prepared backing matches live PCM',
               'MIDI readback', 'Input meter: 13 lengths', 'Input 446.00 Hz',
               'Delay probe: 11 known responses, 9 rejection cases passed',
               'Concurrent counter range and on-demand spectrum passed']:
    require(phrase in host, f'Host test missing: {phrase}')
comparisons = re.findall(r'live compare: (\d+) frames, differing samples=\d+, max PCM error=(\d+)', host)
require(len(comparisons) == 6 and sum(int(n) for n, _ in comparisons) == 1860521 and
        all(int(delta) <= 1 for _, delta in comparisons), 'Live mix comparison incomplete')
for marker in ['Java fallback sessions=2 frames=100834 differing samples=0 max PCM error=0',
               'Sanitized native sessions=36 frames=1771228', 'Playback budget: sustained load',
               'Demo JNI pass 3:', 'Demo Java pass 3:']:
    require(marker in host, 'Missing host result ' + marker)
require('runtime error:' not in host and 'WARNING in native method:' not in host, 'Native runtime error')
for n in [24, 64]:
    require(re.search(rf'Live {n} tracks: 480000 frames, max PCM error=[01], .*late \d+/938', log('live-load')),
            f'Incomplete {n} track comparison')
memory = log('live-memory')
require('1024 simultaneous voices, 88392 stereo frames, 64-bit seeks, zero C++ new calls' in memory
        and 'AddressSanitizer' not in memory and 'runtime error:' not in memory, 'Missing native memory check')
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
switch = android('android-11-switch', 11, 'SWITCH ')
require('session, MIDI and history preserved' in switch and 'channel edit survives reload, undo and redo' in switch,
        'Missing cross-editor revision check')
if (folder/'android-15-switch.txt').is_file():
    handoff = log('android-15-switch')
    require(sha in handoff, 'Incorrect Android 15 handoff digest')
    if 'FAIL' in handoff:
        require('Using Android editor after renderer failure' in handoff, 'Missing fallback log')
        print('Known failure on Android 15: WebView switch, native editor opened')
for name, release, pages, package_id, provider_version in [
        ('provider-11', 11, 4096, 'com.android.webview', '83.0.4103.120'),
        ('provider-15', 15, 4096, 'com.android.webview', '124.0.6367.219'),
        ('provider-15-16k', 15, 16384, 'com.google.android.webview', '124.0.6367.219')]:
    provider = log(name)
    require(provider.startswith(f'{release}\nx86_64\n{pages}\n{offline}\n') and
            f'WebView provider {package_id} {provider_version}' in provider and
            'Static data URL, JavaScript off, no bridge or app assets' in provider and
            provider.count(offline) == 2 and provider.rstrip().endswith(offline+'\nSuccess'),
            f'Incomplete control record in {name}')
    observed = 'PAGE VISIBLE' if release == 11 else 'RENDERER LOST, didCrash=true'
    require(observed in provider, f'Update the {name} report')
    print(name, 'control page', observed)
for name, library in [('provider-15-events', 'libwebviewchromium.so'),
                      ('provider-15-16k-events', 'libmonochrome_64.so')]:
    events = log(name)
    locations = re.findall(r'#00 pc (\w+) .*?' + re.escape(library), events)
    require(len(locations) == 2 and locations[0] == locations[1] and
            events.count('signal 5 (SIGTRAP)') == 2 and
            events.rfind('Using Android editor after renderer failure') >
            events.rfind('Renderer lost. Opening Android editor') > events.rfind('signal 5 (SIGTRAP)'),
            f'{name} renderer exits or recovery differ from the report')
require(sha in log('android-15-switch-repeat'), 'Repeat editor switch digest does not match')
for name, release, label, pages, frames in [
        ('android-11-reopen', 11, 'REOPEN ', '4096', 42496),
        ('android-11-loss', 11, 'LOSS ', '4096', 39936),
        ('android-15-reopen', 15, 'REOPEN ', '4096', 48640),
        ('android-15-reopen16', 15, 'REOPEN ', '16384', 47104)]:
    recording = android(name, release, label, pages)
    require(f'Before opening WebView, saved {frames} frames in revision 2' in recording,
            f'Unexpected recording length in {name}')
    if release == 15:
        require('Recording reopened in native editor after WebView failure' in recording,
                'Missing recording after system renderer failure')
    require('Project identity, Arabic lyrics, byte-identical PCM, undo and redo verified' in recording,
            'Recording handoff verification missing')
    if label=='LOSS ':
        require('Renderer terminated after saved mute. Native editor opened revision 3' in recording,
                'Missing saved WebView edit after renderer loss')
fallback = android('android-15-recovery', 15, 'RECOVERY ')
require('Native denoise and original take retention pass' in fallback and
        'Quick recorder AudioRecord + SQLite pass' in fallback, 'Missing recovery recording')
native = android('android-15-native', 15, 'NATIVE ')
runtime = android('android-15-runtime16', 15, 'ANDROID RUNTIME ', '16384')
require('Live diagnostics and prepared display pass' in full, 'Missing diagnostics check')
require('96 Android blocks with click and seek, max PCM error=0' in runtime, 'Missing 16 KiB comparison')
for release in [11, 15]:
    stream = android(f'android-{release}-live', release, 'LIVE ')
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
for fmt in ['wav', 'loop', 'multi', 'stems', 'midi', 'pdf', 'project']:
    require(f'Android {fmt} export ' in full and all(f'Native project {fmt} bytes=' in report for report in (native, fallback)),
            f'Missing {fmt} output')
for name in ['Live', 'Prepared']:
    result = re.search(rf'^{name} .*?"\[\d+,(\d+),.*?frames=480000', full, re.MULTILINE)
    require(result, f'Incomplete {name} playback trace')
    print(f'{name} demo, 480000 frames, {result[1]} reported underruns')
recovery = android('android-11-interruption', 11, 'INTERRUPTION ')
for phrase in ['force-stop confirmed', 'Verified saved prefix', 'no duplicate', 'a retry saved one revision']:
    require(phrase in recovery, f'Missing interruption check: {phrase}')
if (folder/'android-11-overdub-first.txt').is_file():
    require(sha in log('android-11-overdub-first'), 'Incorrect initial overdub digest')
    if 'FAIL' in log('android-11-overdub-first'):
        print('Initial Android 11 timing observation failed. Checking the repeats below.')
for release, suffix in [(11, ''), (11, '-warm'), (15, '')]:
    text = android(f'android-{release}-overdub{suffix}', release, 'OVERDUB ')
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
    require(overflows, f'Missing {server} overflow count')
    print(probe[0], 'companion overflow blocks='+overflows[1])
