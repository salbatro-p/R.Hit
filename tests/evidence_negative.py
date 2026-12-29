"""Exercise evidence.py on damaged copies of the current release measurements."""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
version = ET.parse(root / 'app/src/main/AndroidManifest.xml').getroot().attrib[
    '{http://schemas.android.com/apk/res/android}versionName']

# Each alteration must be rejected for its specific reason. An unrelated failure
# (e.g. an inaccessible APK) or a missing test fixture should also fail the test.
cases = [
    ('host', '6 incomplete archives rejected before save', '0 incomplete archives rejected before save',
     'Missing archive integrity and rollback test'),
    ('host', 'ar 852 393 five controls', 'ar 852 393 missing controls', 'Incomplete packaged transport tests'),
    ('android-11-touch', 'Captured ar', 'Captured en', 'Missing installed landscape capture'),
    ('android-11-touch', 'tap record', 'tap reset', 'Incomplete Android touch sequence'),
    ('android-11-touch', 'Recorded frames=690176', 'Recorded frames=0', 'Incomplete touch playback or recording'),
    ('android-11', 'Android rotation, five transport buttons', 'Skipped Android rotation', 'Missing Android rotation test'),
    ('android-8-alone-previous-first', 'dc35336a', 'bc35336a', 'has a different APK'),
    ('android-8-alone-current-repeat', 'swaps=1', 'swaps=0', 'Invalid live playback result'),
    ('android-11-upgrade', 'RHIT UPGRADE before PASS', 'RHIT UPGRADE before missing', 'Incomplete upgrade check'),
    ('android-11-upgrade', '48000 exact PCM frames', '47999 exact PCM frames', 'Incomplete upgrade check'),
    ('android-11-live', 'Live queue at play=', 'Live queue at play=7', 'Invalid live startup queue'),
    ('live-memory', '125150 exact samples', '125149 exact samples', 'Invalid overlapping percussion schedule'),
    ('live-memory', 'Keys: 128 pitches', 'Keys: 1 pitch', 'Missing oscillator comparison for Keys'),
    ('live-memory', 'Bass: 128 pitches', 'Bass: 1 pitch', 'Missing oscillator comparison for Bass'),
    ('benchmark', 'new source SHA-256 ', 'new source SHA-256 9', 'Wrong benchmark source'),
    ('benchmark', 'differing samples=0', 'differing samples=50', 'Invalid host comparison for mix'),
    ('alongside', 'p.rhit.preview ', 'p.rhit ', 'Missing separate preview installation'),
    ('android-11-compare', 'Renderer new', 'Renderer old', 'Incomplete Android comparison'),
    ('android-11-compare', 'medianNs=', 'medianNs=88', 'Incorrect Android median'),
    ('android-11-transfer', '48000 exact take frames', '47999 exact take frames', 'Incomplete project transfer'),
    ('android-11-transfer', 'old APK SHA-256 ', 'old APK SHA-256 9', 'Incomplete project transfer'),
    ('android-15-native', 'route\n1\n0\n0', 'route\n1\n2\n0', 'lacks before and after offline checks'),
    ('live-memory', '67584 exact samples', '67583 exact samples', 'Missing note or percussion regression check'),
    ('installed', 'SHA256=', 'SHA256=aaa', 'Installed APK mismatch'),
    ('android-8-reopen', 'Active default network: none', 'Active default network: 42',
     'lacks before and after offline checks'),
    ('android-11-jack', 'output drops=0', 'output drops=24', 'Packet loss on jack'),
    ('android-11-pipewire', 'missing=0', 'missing=5', 'Packet loss on pipewire'),
    ('android-11-pipewire-repeat', 'Overflow blocks: 0', 'Overflow blocks: 1', 'Companion overflow'),
    ('android-15-packets', '81920 exact samples', '81919 exact samples', 'Missing desktop interruption check'),
    ('android-11-packets', 'Original revision 1', 'Original revision 2', 'Missing desktop interruption check'),
    ('android-8-packets', 'microphone default', 'desktop default', 'Missing desktop interruption check'),
    ('android-15-packets', 'USB loss blocked recording', 'USB loss allowed recording',
     'Missing desktop interruption check'),
    ('android-8-live', 'max PCM error=0', 'max PCM error=9', 'Missing Android sample comparison'),
    ('android-15-reopen', 'byte-identical PCM', 'changed PCM', 'Recording handoff verification missing'),
]


def check(base):
    return subprocess.run([sys.executable, 'tests/evidence.py'], cwd=base, capture_output=True, text=True)


with tempfile.TemporaryDirectory(prefix='rhit-evidence-') as scratch:
    base = Path(scratch)
    for name in ('app', 'dist'):
        (base / name).symlink_to(root / name, target_is_directory=True)
    (base / 'tests').mkdir()
    (base / 'docs').mkdir()
    shutil.copy(root / 'docs/ENGINE.md', base / 'docs')
    shutil.copy(root / 'tests/evidence.py', base / 'tests')
    folder = Path('docs/verification') / version
    shutil.copytree(root / folder, base / folder)
    original = check(base)
    if original.returncode:
        raise SystemExit('Baseline failed\n' + original.stderr)
    for name, before, after, reason in cases:
        report = base / folder / (name + '.txt')
        data = report.read_text()
        if before not in data:
            raise SystemExit(f'{name} lacks {before!r}')
        report.write_text(data.replace(before, after, 1))
        result = check(base)
        if result.returncode == 0 or reason not in result.stderr:
            raise SystemExit(f'{name} should fail with {reason!r}\n{result.stderr}')
        report.write_text(data)
        print(f'{name} rejected {after!r}')
print(f'Accepted baseline and rejected {len(cases)} damaged records')
