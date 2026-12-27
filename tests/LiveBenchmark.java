// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Time only the block renderer and copying its output. */
public final class LiveBenchmark {
    public static void main(String[] args)throws Exception{
        JSONObject demo=new JSONObject(Files.readString(Path.of(args[0])));
        JSONArray lanes=demo.getJSONArray("tracks");
        for(int solo=-1;solo<lanes.length();solo++){
            for(int i=0;i<lanes.length();i++)lanes.getJSONObject(i).put("solo",solo==i);
            String name=solo<0?"mix":lanes.getJSONObject(solo).getString("kind");
            measure(demo,name);
        }
    }

    static void measure(JSONObject project,String name)throws Exception{
        final int samples=2*480000;
        short[] expected=new short[samples],actual=new short[samples],block=new short[2*Engine.BLOCK];
        try(Engine ref=new Engine(project,null,false,false)){
            if(ref.duration!=samples/2)throw new AssertionError("Expected the ten-second demo");
            for(int pos=0;pos<samples;){
                int n=Math.min(Engine.BLOCK,(samples-pos)/2);
                ref.render(block,n);
                System.arraycopy(block,0,expected,pos,2*n);
                pos+=2*n;
            }
        }
        long[] timings=new long[15];
        int maxError=0,different=0;
        for(int trial=-3;trial<timings.length;trial++){
            try(Engine mix=new Engine(project,null,false,false)){
                mix.enableLive();
                if(!mix.accelerated())throw new AssertionError("Native renderer required");
                long start=System.nanoTime();
                for(int pos=0;pos<samples;){
                    int n=Math.min(Engine.BLOCK,(samples-pos)/2);
                    mix.renderLive(block,n);
                    System.arraycopy(block,0,actual,pos,2*n);
                    pos+=2*n;
                }
                long elapsed=System.nanoTime()-start;
                if(trial>=0)timings[trial]=elapsed;
                if(mix.frame!=samples/2)throw new AssertionError("Short render");
            }
            int changed=0;
            for(int i=0;i<samples;i++){
                int error=Math.abs(actual[i]-expected[i]);
                if(error>0)changed++;
                maxError=Math.max(error,maxError);
            }
            different=Math.max(different,changed);
        }
        if(maxError>1)throw new AssertionError("Unexpected PCM change");
        Arrays.sort(timings);
        System.out.printf(Locale.ROOT,"%s 480000 frames, median %.3f ms, range %.3f to %.3f ms, differing samples=%d, max PCM error=%d%n",
            name,timings[7]/1e6,timings[0]/1e6,timings[14]/1e6,different,maxError);
    }
}
