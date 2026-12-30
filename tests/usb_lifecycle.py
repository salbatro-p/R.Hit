# SPDX-License-Identifier: GPL-3.0-or-later
"""Connect via the visible Android controls, then check the wire after Home.

Use an unlocked disposable emulator with the signed APK already installed.
The source provides silence. The app stays idle. No transport button is pressed.
"""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import hashlib
import os
import re
import select
import socket
import subprocess as sp
import tempfile
import time
import xml.etree.ElementTree as ET

from android_bridge import adb, route


def find(*labels):
    packages = set()
    for _ in range(4):
        time.sleep(.6)
        # /dev/tty can drop the XML when adb runs without a terminal.
        xml = adb('shell', 'f=$(mktemp /data/local/tmp/rhit-ui-XXXXXX) || exit 1; '
                  'trap \'rm -f "$f"\' EXIT; uiautomator dump "$f" >/dev/null && cat "$f"')
        if '<hierarchy' not in xml or '</hierarchy>' not in xml:
            continue
        tree = ET.fromstring(xml[xml.index('<hierarchy'):xml.index('</hierarchy>') + 12])
        packages = {node.get('package') for node in tree.iter('node') if node.get('package')}
        for node in tree.iter('node'):
            label = node.get('text', '').lstrip('✓ ').strip()
            if (node.get('package') == 'p.rhit.preview' and label in labels and
                    node.get('enabled') == 'true' and (node.get('clickable') == 'true' or label == 'USB · JACK / PipeWire')):
                return node
    visible = ', '.join(sorted(packages)) or 'no readable hierarchy'
    # A system dialog and an app layout failure both hide the expected control.
    focus = adb('shell', 'dumpsys window | grep mCurrentFocus')
    print(f'Window at failure: {focus}', flush=True)
    raise RuntimeError(f'Could not find enabled Android button {labels[0]} (visible packages: {visible})')


def tap(*labels):
    node = find(*labels)
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.get('bounds')))
    adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))


def watch_idle(peer):
    # A silent incoming block every 100 ms keeps the connection open without
    # simulating a real-time audio device. No audio may go in the other direction.
    while True:
        if select.select([peer], [], [], .1)[0]:
            if peer.recv(2048):
                raise RuntimeError('Unexpected mix data during idle session')
            return
        try:
            peer.sendall(bytes(1024))
        except (BrokenPipeError, ConnectionResetError):
            return


def exercise(server):
    adb('shell', 'am start -W -S -a p.rhit.NATIVE -n p.rhit.preview/p.rhit.Studio')
    tap('More', 'المزيد')
    tap('USB · JACK / PipeWire')
    tap('Connect', 'اتصال')
    peer, _ = server.accept()
    with peer:
        peer.settimeout(10)
        if peer.recv(8, socket.MSG_WAITALL) != b'RHIT4801':
            raise RuntimeError('Bad protocol')
        peer.sendall(b'RHIT4801')
        with ThreadPoolExecutor(max_workers=1) as pool:
            closed = pool.submit(watch_idle, peer)
            try:
                if find('Microphone', 'الميكروفون').get('selected') != 'true':
                    raise RuntimeError('Wrong default source')
                tap('Desktop', 'الحاسوب')
                if find('Desktop', 'الحاسوب').get('selected') != 'true' or closed.done():
                    raise RuntimeError('Desktop did not stay selected')
                print('Visible controls selected Desktop from the microphone default', flush=True)
                adb('shell', 'input keyevent KEYCODE_HOME')
                closed.result(timeout=15)
                print('Home closed the idle connection. No outgoing audio observed', flush=True)
            finally:
                try:
                    peer.shutdown(socket.SHUT_RDWR)
                except OSError:
                    pass
    adb('shell', 'am start -W --activity-reorder-to-front -a p.rhit.NATIVE -n p.rhit.preview/p.rhit.Studio')
    tap('Use microphone', 'استعمل الميكروفون')
    find('Record', 'تسجيل')
    if select.select([server], [], [], 2)[0]:
        raise RuntimeError('Unexpected reconnect')
    print('Explicit switch to microphone after resume. No automatic reconnection', flush=True)


def main():
    if not os.environ.get('ANDROID_SERIAL', '').startswith('emulator-') or adb('shell', 'getprop ro.kernel.qemu') != '1':
        raise SystemExit('Expected disposable emulator')
    sp.run(['sha256sum', '-c', 'dist/SHA256SUMS'], check=True)
    data = Path('dist/R.Hit.apk').read_bytes()
    print(hashlib.sha256(data).hexdigest(), ' dist/R.Hit.apk', flush=True)
    sp.run(['tests/device.sh'], check=True)
    route()
    with tempfile.TemporaryDirectory() as folder:
        path = adb('shell', 'pm path p.rhit.preview').removeprefix('package:')
        target = Path(folder) / 'base.apk'
        adb('pull', '-q', path, str(target))
        if target.read_bytes() != data:
            raise SystemExit('Installed APK mismatch')
        print('Installed application matches dist/R.Hit.apk', flush=True)
    with socket.socket() as server:
        server.bind(('127.0.0.1', 0))
        server.listen(1)
        server.settimeout(30)
        name = 'localabstract:rhit.audio'
        adb('reverse', '--no-rebind', name, 'tcp:' + str(server.getsockname()[1]))
        try:
            exercise(server)
        finally:
            adb('reverse', '--remove', name)
    print('RHIT USB LIFECYCLE PASS', flush=True)
    route()


if __name__ == '__main__':
    main()
