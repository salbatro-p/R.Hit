// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Opt-in 48 kHz duplex routing over a user-authorized adb reverse socket.
 * The mobile playback thread only enqueues pooled buffers. No mic is sent. */
final class AudioLink implements Closeable {
    private final LocalSocket socket=new LocalSocket();
    private final AtomicBoolean connected=new AtomicBoolean(),closed=new AtomicBoolean();
    private static final int OUTPUT_PACKETS=32;
    private final ArrayBlockingQueue<byte[]> outgoing=new ArrayBlockingQueue<>(OUTPUT_PACKETS);
    private final ArrayBlockingQueue<byte[]> freeOut=new ArrayBlockingQueue<>(OUTPUT_PACKETS);
    final DesktopCapture input=new DesktopCapture();
    final AtomicInteger outputDrops=new AtomicInteger();
    private final Runnable onLoss;
    final AtomicInteger drops=new AtomicInteger();
    private final Thread tx,rx;

    AudioLink(Runnable loss) throws IOException {
        onLoss=loss;
        try {
            socket.connect(new LocalSocketAddress("rhit.audio",LocalSocketAddress.Namespace.ABSTRACT));
            int uid=socket.getPeerCredentials().getUid();
            if(uid!=2000 && uid!=0)throw new IOException("Expected adb transport");
            socket.setSoTimeout(5000);
            DataInputStream in=new DataInputStream(socket.getInputStream());
            OutputStream out=socket.getOutputStream();
            byte[] hello={'R','H','I','T','4','8','0','1'};
            out.write(hello);
            for(byte expected:hello)if(in.readByte()!=expected)throw new IOException("Wrong link protocol");
            for(int i=0;i<OUTPUT_PACKETS;i++)freeOut.add(new byte[2048]);

            tx=new Thread(()->{
                try {
                    while(connected.get()) {
                        byte[] data=outgoing.take();
                        out.write(data);freeOut.offer(data);
                    }
                } catch(IOException|InterruptedException ignored) { lost(); }
            },"RHit-USB-out");
            rx=new Thread(()->{
                try {
                    byte[] packet=new byte[2*DesktopCapture.FRAMES];
                    while(connected.get()) {
                        in.readFully(packet);
                        if(!input.offer(packet))drops.incrementAndGet();
                    }
                } catch(IOException ignored) { lost(); }
            },"RHit-USB-in");
        } catch(IOException e) {socket.close();throw e;}
    }
    void start(){connected.set(true);rx.start();tx.start();}
    void output(short[] stereo,int frames) {
        if(!connected.get())return;
        byte[] data=freeOut.poll();
        if(data==null){outputDrops.incrementAndGet();drops.incrementAndGet();return;}
        for(int i=0;i<1024;i++) {
            int sample=i<frames*2?stereo[i]:0;
            data[i*2]=(byte)sample;data[i*2+1]=(byte)(sample>>8);
        }
        outgoing.offer(data);
    }
    private void lost() {if(closeOnce())onLoss.run();}
    private boolean closeOnce() {
        if(closed.getAndSet(true))return false;
        connected.set(false);input.disconnect();
        try{socket.shutdownInput();}catch(IOException ignored){}
        try{socket.shutdownOutput();}catch(IOException ignored){}
        try{socket.close();}catch(IOException ignored){}
        tx.interrupt();rx.interrupt();return true;
    }
    public void close(){closeOnce();}
}
