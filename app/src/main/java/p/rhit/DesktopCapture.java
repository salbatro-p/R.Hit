// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.IOException;
import java.util.Arrays;
import org.json.*;

/** Completed 48 kHz USB packets. One socket reader and one file writer.
 * A stop freezes the final sequence number. The writer still drains to it.
 * No monitor is held during socket, file, playback or UI operations. */
final class DesktopCapture {
    static final int FRAMES=512, CAPACITY=256;
    private final byte[][] packets=new byte[CAPACITY][2*FRAMES];
    private final long[] sequence=new long[CAPACITY];
    private int head,queued,peak;
    private long arrived,consumed,missing,firstGap;
    private boolean active,closed,interrupted;

    synchronized void begin()throws IOException {
        if(closed)throw new IOException("USB disconnected");
        if(active)throw new IOException("Already recording desktop audio");
        head=queued=peak=0;
        arrived=consumed=missing=0;
        firstGap=-1;
        interrupted=false;
        active=true;
    }
    synchronized void stop(){
        active=false;
        notifyAll();
    }
    synchronized void disconnect(){
        closed=true;
        if(active)interrupted=true;
        stop();
    }
    // Return false only on overflow. Packets outside a take are ignored.
    synchronized boolean offer(byte[] pcm){
        if(!active)return true;
        long index=arrived++;
        if(queued==CAPACITY){
            if(missing++==0)firstGap=index;
            return false;
        }
        int tail=(head+queued)%CAPACITY;
        System.arraycopy(pcm,0,packets[tail],0,2*FRAMES);
        sequence[tail]=index;
        peak=Math.max(peak,++queued);
        notifyAll();
        return true;
    }
    // Gaps retain their exact time slots, including a missing final packet.
    // Return 0 only after an orderly drain, -1 after a lost connection.
    synchronized int read(short[] pcm)throws InterruptedException {
        while(consumed==arrived && active)wait();
        if(consumed==arrived)return interrupted?-1:0;
        if(queued==0 || sequence[head]!=consumed){
            Arrays.fill(pcm,0,FRAMES,(short)0);
        }else{
            byte[] bytes=packets[head];
            for(int i=0;i<FRAMES;i++)pcm[i]=(short)((bytes[2*i]&255)|(bytes[2*i+1]<<8));
            head=(head+1)%CAPACITY;
            queued--;
        }
        consumed++;
        return FRAMES;
    }
    synchronized void annotate(JSONObject take)throws JSONException,IOException {
        if(active || consumed!=arrived || take.getLong("frames")!=arrived*FRAMES)
            throw new IOException("Incomplete desktop capture");
        take.put("desktopBlocks",arrived).put("desktopPeak",peak).put("desktopMissing",missing);
        if(firstGap>=0)take.put("desktopFirstGap",firstGap*FRAMES);
    }
}
