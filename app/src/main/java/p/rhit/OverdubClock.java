// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import org.json.JSONObject;

/** Coarse concurrent transport observations. Never use counter differences as latency. */
final class OverdubClock {
    // Short clips can finish before the first coarse playback-head sample.
    static final int FIRST=2048;
    static long next(long frame){return frame+(frame<Dsp.SR?FIRST:8192);}
    int count;
    long input,output,low=Long.MAX_VALUE,high=Long.MIN_VALUE;
    boolean reset;
    void observe(long frames,long head,long length){
        if(frames<FIRST||head==0||head>=length)return;
        if(count>0&&(head<output||frames<=input)){reset=true;return;}
        input=frames;output=head;count++;
        long difference=head-frames;
        low=Math.min(low,difference);high=Math.max(high,difference);
    }
    long spread(){return count<2?0:high-low;}
    boolean warning(){return reset||count<3||spread()>4800;}
    void annotate(JSONObject take,int underruns)throws Exception{
        take.put("timingChecks",count).put("timingRange",spread()).put("backingUnderruns",underruns)
            .put("checkTiming",warning()||underruns>0);
    }
}
