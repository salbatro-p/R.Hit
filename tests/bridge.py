"""Run with a 48 kHz JACK server or PipeWire JACK shim on Linux."""
import ctypes as c
import socket
import struct
import subprocess
import time

lib = c.CDLL('libjack.so.0')
lib.jack_client_open.restype = c.c_void_p
lib.jack_connect.argtypes = [c.c_void_p,c.c_char_p,c.c_char_p]
lib.jack_client_close.argtypes = [c.c_void_p]
client = lib.jack_client_open(b'RHitProbe',1,None)
assert client
process = subprocess.Popen(['build/rhit-jack'])
try:
    for i in range(60):
        try:
            sock=socket.create_connection(('127.0.0.1',39841),timeout=2)
            break
        except ConnectionRefusedError:
            time.sleep(.05)
    with sock, sock.makefile('rb') as data:
        sock.sendall(b'RHIT4801')
        assert data.read(8)==b'RHIT4801'
        assert lib.jack_connect(client,b'RHit:mix_L',b'RHit:record')==0
        for i in range(120):
            sock.sendall(struct.pack('<hh',7450,-6000)*512)
            block=data.read(1024)
            assert len(block)==1024
            if abs(struct.unpack_from('<h',block,256)[0]-7450)<3:
                print('Stereo to mono graph loopback pass')
                break
        else:
            raise AssertionError('No returned signal')
    assert process.wait(timeout=5)==0
finally:
    if process.poll() is None:
        process.terminate()
    lib.jack_client_close(client)
