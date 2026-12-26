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


def android(name, release, marker, pages='4096'):
    text = log(name)
    require(text.startswith(f'dist/R.Hit.apk: OK\n{sha}  dist/R.Hit.apk\n{release}\nx86_64\n{pages}\n'),
            f'{name} has a different APK, Android version or page size')
    require(f'RHIT {marker}PASS' in text and 'FAIL' not in text, f'{name} did not pass')
    if pages == '4096':
        offline = 'Airplane / Wi-Fi / mobile data / default route\n1\n0\n0\nActive default network: none'
        require(text.count(offline) == 2 and text.rstrip().endswith(offline),
                f'{name} lacks before and after offline checks')
    print(name, 'verified')
    return text


require((root/'dist/SHA256SUMS').read_text().strip() == f'{sha}  dist/R.Hit.apk', 'Wrong package digest')
require(sha in (root/'docs/ENGINE.md').read_text(), 'Update the engineering report')
host = log('host')
with ZipFile(apk) as archive:
    require(f'All {len(archive.namelist())} APK entries match the rebuild' in host,
            'Missing comparison with a rebuild')
for phrase in ['Host validation passed', 'Prepared backing matches live PCM',
               'MIDI readback', 'Input meter: 13 lengths', 'Input 446.00 Hz']:
    require(phrase in host, f'Host test missing: {phrase}')
require(host.count('offline pass') >= 5, 'Missing UI cases')
require(log('bridge').count('Stereo to mono graph loopback pass') == 2, 'Missing desktop check')
print('R.Hit', version, sha)
full = android('android-11', 11, '')
native = android('android-15-native', 15, 'NATIVE ')
android('android-15-runtime16', 15, 'ANDROID RUNTIME ', '16384')
for fmt in ['wav', 'loop', 'multi', 'stems', 'midi', 'pdf', 'project']:
    require(f'Android {fmt} export ' in full and f'Native project {fmt} bytes=' in native,
            f'Missing {fmt} output')
for name in ['Live', 'Prepared']:
    result = re.search(rf'^{name} .*?"\[\d+,(\d+),.*?frames=480000', full, re.MULTILINE)
    require(result, f'Incomplete {name} playback trace')
    print(f'{name} demo, 480000 frames, {result[1]} reported underruns')
recovery = android('android-11-interruption', 11, 'INTERRUPTION ')
for phrase in ['force-stop confirmed', 'Verified saved prefix', 'no duplicate', 'a retry saved one revision']:
    require(phrase in recovery, f'Missing interruption check: {phrase}')
for release, suffix in [(11, 'overdub'), (15, 'overdub'), (11, 'isolated')]:
    text = android(f'android-{release}-{suffix}', release, 'OVERDUB ')
    require('cancellation left no audio' in text and text.count('undo and redo pass') == 2,
            'Incomplete cancellation or revision coverage')
    for length in [48000, 612000]:
        result = re.search(rf'Backing frames={length} playhead=(\d+) input=(\d+) static=(\w+) underruns=(\d+)', text)
        require(result and 24000 <= int(result[1]) <= length and int(result[2]) >= 72000,
                f'Missing backing output or input for {length} frames')
        require(length == 48000 or result[3]=='false', 'Streaming path was not reached')
        print(result[0])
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
