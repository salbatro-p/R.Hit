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
    private final AtomicBoolean connected=new AtomicBoolean();
    private final ArrayBlockingQueue<byte[]> outgoing=new ArrayBlockingQueue<>(8),freeOut=new ArrayBlockingQueue<>(8);
    private final ArrayBlockingQueue<byte[]> incoming=new ArrayBlockingQueue<>(16),freeIn=new ArrayBlockingQueue<>(18);
    private final Runnable onLoss;
    final AtomicInteger drops=new AtomicInteger();
    private final Thread tx,rx;
    private volatile boolean capture;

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
            for(int i=0;i<8;i++)freeOut.add(new byte[2048]);
            for(int i=0;i<18;i++)freeIn.add(new byte[1024]);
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
                    while(connected.get()) {
                        byte[] data=freeIn.take();
                        in.readFully(data);
                        if(!capture)freeIn.offer(data);
                        else if(!incoming.offer(data)){drops.incrementAndGet();freeIn.offer(data);}
                    }
                } catch(IOException|InterruptedException ignored) { lost(); }
            },"RHit-USB-in");
        } catch(IOException e) {socket.close();throw e;}
    }
    void start(){connected.set(true);rx.start();tx.start();}
    void output(short[] stereo,int frames) {
        if(!connected.get())return;
        byte[] data=freeOut.poll();
        if(data==null){drops.incrementAndGet();return;}
        for(int i=0;i<1024;i++) {
            int sample=i<frames*2?stereo[i]:0;
            data[i*2]=(byte)sample;data[i*2+1]=(byte)(sample>>8);
        }
        outgoing.offer(data);
    }
    void capture(boolean value) {
        capture=false;
        byte[] data;
        while((data=incoming.poll())!=null)freeIn.offer(data);
        capture=value;
    }
    int read(short[] pcm)throws InterruptedException {
        byte[] bytes=incoming.poll(500,TimeUnit.MILLISECONDS);
        if(bytes==null)return connected.get()?0:-1;
        for(int i=0;i<512;i++)pcm[i]=(short)((bytes[2*i]&255)|(bytes[2*i+1]<<8));
        freeIn.offer(bytes);
        return 512;
    }
    private void lost() {if(closeOnce())onLoss.run();}
    private boolean closeOnce() {
        if(!connected.getAndSet(false))return false;
        try{socket.shutdownInput();}catch(IOException ignored){}
        try{socket.shutdownOutput();}catch(IOException ignored){}
        try{socket.close();}catch(IOException ignored){}
        tx.interrupt();rx.interrupt();return true;
    }
    public void close(){closeOnce();}
}
