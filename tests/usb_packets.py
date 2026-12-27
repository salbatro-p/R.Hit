"""Send deterministic desktop input and disconnect between two PCM packets.

Only for an isolated disposable emulator. The fixture listens on loopback
and removes its own adb reverse mapping on exit.
"""
import os
from pathlib import Path
import select
import socket
import struct
import subprocess as sp
from concurrent.futures import ThreadPoolExecutor
from android_bridge import adb, route


def read(peer, size):
    packet = peer.recv(size, socket.MSG_WAITALL)
    if len(packet) != size:
        raise RuntimeError('Unexpected end of USB stream')
    return packet


def source(server):
    peer, _ = server.accept()
    with peer:
        peer.settimeout(20)
        if read(peer, 8) != b'RHIT4801':
            raise RuntimeError('Incorrect protocol')
        peer.sendall(b'RHIT4801')
        # Silence until the installed app confirms the first file write.
        for _ in range(300):
            peer.sendall(bytes(1024))
            if select.select([peer], [], [], .05)[0]:
                break
        if read(peer, 2048) != struct.pack('<h', 1937) + bytes(2046):
            raise RuntimeError('Bad capture start marker')
        data = b''.join(struct.pack('<H', (n*953+(n >> 9)*87+615) & 65535) for n in range(160*512))
        peer.sendall(data + bytes([73])*512)
        peer.shutdown(socket.SHUT_WR)
        print('Sent 160 complete packets and 512 bytes of an unfinished packet', flush=True)


def main():
    if not os.environ.get('ANDROID_SERIAL', '').startswith('emulator-') or adb('shell', 'getprop ro.kernel.qemu') != '1':
        raise SystemExit('Expected disposable emulator')
    sp.run(['sha256sum', '-c', 'dist/SHA256SUMS'], check=True)
    print(Path('dist/SHA256SUMS').read_text().strip(), flush=True)
    sp.run(['tests/device.sh'], check=True)
    route()
    with socket.socket() as server, ThreadPoolExecutor(max_workers=1) as pool:
        server.bind(('127.0.0.1', 0))
        server.listen(1)
        server.settimeout(180)
        adb('reverse', '--no-rebind', 'localabstract:rhit.audio', 'tcp:'+str(server.getsockname()[1]))
        try:
            task = pool.submit(source, server)
            sp.run(['tests/android.sh'], check=True, timeout=360,
                   env={**os.environ, 'RHIT_PACKETS': 'yes', 'RHIT_OFFLINE': 'no'})
            task.result(timeout=10)
        finally:
            adb('reverse', '--remove', 'localabstract:rhit.audio')
    route()


if __name__ == '__main__':
    main()
