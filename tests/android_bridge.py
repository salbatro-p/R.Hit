"""Exercise the signed APK's desktop input with an isolated 48 kHz JACK graph.

Requires a disposable emulator, the compiled helper and a running test server.
Use the JACK compatibility library for both this script and the helper on PipeWire.
"""
import os
from pathlib import Path
import subprocess as sp

os.chdir(Path(__file__).resolve().parents[1])


def adb(*args):
    return sp.check_output(['adb', *args], text=True, timeout=30).strip()


def route():
    state = adb('shell', 'settings get global airplane_mode_on; settings get global wifi_on; '
                'settings get global mobile_data; dumpsys connectivity | grep -i "Active default network"')
    if state != '1\n0\n0\nActive default network: none' or adb('reverse', '--list'):
        raise SystemExit('Expected airplane mode, Wi-Fi and mobile data off, no default network or adb reverse')
    print('Airplane / Wi-Fi / mobile data / default route', state, sep='\n', flush=True)


def capture():
    helper = sp.Popen(['build/rhit-jack'], stderr=sp.PIPE, text=True)
    try:
        for line in helper.stderr:
            print(line, end='', flush=True)
            if line.startswith('Ready: '):
                if not line.startswith('Ready: RHit, 48000 Hz.'):
                    raise SystemExit('Use a dedicated test server with no other RHit client')
                break
        else:
            raise SystemExit('Companion failed to start')
        relay = sp.Popen(['build/rhit-patch'], stdin=sp.PIPE, stdout=sp.PIPE, text=True)
        try:
            ready = relay.stdout.readline()
            if not ready:
                raise SystemExit('Could not create the two test routes')
            print(ready, end='', flush=True)
            adb('reverse', '--no-rebind', 'localabstract:rhit.audio', 'tcp:39841')
            try:
                sp.run(['tests/android.sh'], check=True, timeout=360,
                       env={**os.environ, 'RHIT_DESKTOP': 'yes', 'RHIT_OFFLINE': 'no'})
                if helper.wait(timeout=15) != 0:
                    raise SystemExit('Unexpected companion exit')
            finally:
                adb('reverse', '--remove', 'localabstract:rhit.audio')
        finally:
            print(relay.communicate('\n', timeout=10)[0], end='', flush=True)
        if relay.returncode != 0:
            raise SystemExit('Test relay failed')
    finally:
        if helper.poll() is None:
            helper.terminate()
        print(helper.communicate(timeout=10)[1], end='', flush=True)


if __name__ == '__main__':
    if not os.environ.get('ANDROID_SERIAL', '').startswith('emulator-') or adb('shell', 'getprop ro.kernel.qemu') != '1':
        raise SystemExit('Set ANDROID_SERIAL to a disposable emulator')
    sp.run(['sha256sum', '-c', 'dist/SHA256SUMS'], check=True)
    print(Path('dist/SHA256SUMS').read_text().strip())
    print(adb('shell', 'getprop ro.build.version.release; getprop ro.product.cpu.abi; getconf PAGE_SIZE'))
    route()
    capture()
    route()
