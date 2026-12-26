// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.*;
import org.json.*;

/** Count full-scale PCM samples and retain bounded peak envelopes during capture.
 * One writer, UI readers only. All file writes precede the corresponding accept. */
final class InputMeter {
    // Up to 8192 buckets, folded in half when full. No per-block allocations.
    private final int[] peaks=new int[8192],history=new int[128];
    private int used,partial,current,window,windowCount;
    private long width=1,filled;
    private volatile int cursor;
    volatile int peak;
    volatile long rails,frames;

    void accept(short[] samples,int count){
        int mx=peak;
        long clipped=rails;
        for(int i=0;i<count;i++){
            int x=samples[i],a=Math.abs(x);
            if(x==Short.MIN_VALUE||x==Short.MAX_VALUE)clipped++;
            mx=Math.max(mx,a);
            current=Math.max(current,a);
            if(++windowCount==1024){
                int at=cursor;
                history[at&127]=current;
                cursor=at+1;
                current=windowCount=0;
            }
            partial=Math.max(partial,a);
            if(++filled==width){
                peaks[used++]=partial;
                partial=0;filled=0;
                if(used==peaks.length){
                    used/=2;
                    for(int k=0;k<used;k++)peaks[k]=Math.max(peaks[2*k],peaks[2*k+1]);
                    width*=2;
                }
            }
        }
        peak=mx;rails=clipped;frames+=count;
    }
    // One 21.33 ms peak per column. Ignore a partial column until complete.
    void copyHistory(int[] out){
        int end=cursor;
        for(int i=0;i<out.length;i++)out[i]=history[(end-out.length+i)&127];
    }
    String status(){
        int[] data=new int[128];copyHistory(data);
        return "["+peak+","+rails+","+Arrays.toString(data)+"]";
    }
    JSONObject describe(File f)throws Exception{
        if(frames==0||f.length()!=2*frames)throw new IOException("Incomplete recording");
        JSONArray a=new JSONArray();
        for(int i=0;i<128;i++){
            long start=frames*i/128,stop=frames*(i+1)/128;
            int high=0;
            for(int j=(int)(start/width);start<stop && j*width<stop;j++)
                high=Math.max(high,j<used?peaks[j]:partial);
            a.put(Math.round(high*100/32768.0));
        }
        return new JSONObject().put("file",f.getName()).put("frames",frames).put("trim",0)
            .put("end",frames/(double)Dsp.SR).put("peaks",a).put("samplePeak",peak).put("fullScale",rails);
    }
    static String db(int value){
        return value==0?"−∞ dBFS":String.format(Locale.ROOT,"%.1f dBFS",20*Math.log10(value/32768.));
    }
}
