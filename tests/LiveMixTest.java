// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.nio.file.*;
import org.json.*;

public final class LiveMixTest {
    static final File root=new File("build/tests");
    static final int[] chunks={1,511,79,256,512,512,128,409,512};
    static void compare(JSONObject p,String name,boolean click,int frames,boolean jumps)throws Exception{
        try(Engine ref=new Engine(p,root,click,false);Engine live=new Engine(p,root,click,false)){
            live.enableLive();
            if(!live.accelerated())throw new AssertionError("Unavailable live renderer");
            short[] a=new short[1024],b=new short[1024];
            int largest=0,changed=0,iter=0;long signal=0;
            for(int total=0;total<frames;){
                if(jumps&&iter%180==2)live.frame=ref.frame=(iter*17653L)%140000;
                int n=Math.min(chunks[iter++%chunks.length],frames-total);
                if(live.loop){
                    if(live.frame==live.hi)live.frame=ref.frame=live.lo;
                    n=(int)Math.min(n,live.hi-live.frame);
                }
                ref.render(a,n);live.renderLive(b,n);
                for(int j=0;j<2*n;j++){
                    if(a[j]!=b[j])changed++;
                    int err=Math.abs(a[j]-b[j]);
                    if(err>1)throw new AssertionError(name+" at "+total+"+"+j+" expected "+a[j]+" got "+b[j]);
                    largest=Math.max(largest,err);signal+=Math.abs(b[j]);
                }
                if(live.frame!=ref.frame)throw new AssertionError("Transport");
                total+=n;
            }
            if(signal==0)throw new AssertionError("Silent test mix");
            System.out.println(name+" live compare: "+frames+" frames, differing samples="+changed+", max PCM error="+largest);
        }
    }
    // Compare identical block boundaries so effects, noise generators and
    // file readers see exactly the same transport in each renderer.
    static void load(JSONObject p,File sources)throws Exception{
        try(Engine ref=new Engine(p,sources,false,false);Engine live=new Engine(p,sources,false,false)){
            live.enableLive();
            if(!live.accelerated())throw new AssertionError("Native mixer missing under load");
            short[] a=new short[1024],b=new short[1024];
            long[] cost=new long[(int)((ref.duration+Engine.BLOCK-1)/Engine.BLOCK)];
            int delta=0,k=0,late=0;
            long total=0,signal=0;
            while(ref.frame<ref.duration){
                int n=(int)Math.min(Engine.BLOCK,ref.duration-ref.frame);
                ref.render(a,n);
                long start=System.nanoTime();
                live.renderLive(b,n);
                long ns=System.nanoTime()-start;
                cost[k++]=ns;total+=ns;
                if(ns>1_000_000_000L*n/Dsp.SR)late++;
                if(live.frame!=ref.frame)throw new AssertionError("Mix clocks diverged");
                for(int j=0;j<2*n;j++){
                    delta=Math.max(delta,Math.abs(a[j]-b[j]));
                    signal+=Math.abs(b[j]);
                }
            }
            if(delta>1||signal==0||live.frame!=480000||k!=938)throw new AssertionError("Load comparison "+delta);
            java.util.Arrays.sort(cost);
            System.out.printf(java.util.Locale.ROOT,
                "Live %d tracks: %d frames, max PCM error=%d, total %.3f s, p99 %.2f ms, worst %.2f ms, late %d/%d%n",
                live.lanes.length,live.frame,delta,total/1e9,cost[(int)(k*.99)]/1e6,cost[k-1]/1e6,late,k);
        }
    }
    public static void main(String[] args)throws Exception{
        JSONObject p=new JSONObject(Files.readString(root.toPath().resolve("demo.json")));
        compare(p,"Demo",false,480000,false);
        for(int pass=0;pass<3;pass++)for(boolean fast:new boolean[]{false,true}){
            try(Engine e=new Engine(p,root,false,false)){
                if(fast)e.enableLive();
                if(fast&&!e.accelerated())throw new AssertionError("Missing native mixer");
                short[] block=new short[1024];
                long start=System.nanoTime(),check=0;
                while(e.frame<e.duration){
                    int n=(int)Math.min(512,e.duration-e.frame);
                    e.renderLive(block,n);
                    check+=Math.abs(block[0]);
                }
                long elapsed=System.nanoTime()-start;
                if(check==0)throw new AssertionError("Silent benchmark");
                System.out.printf(java.util.Locale.ROOT,"Demo %s pass %d: %.2f ms for 10 s%n",
                    fast?"JNI":"Java",pass+1,elapsed/1e6);
            }
        }
        compare(p,"Click and seeks",true,400000,true);
        JSONObject session=new JSONObject(p.toString());
        JSONArray lanes=session.getJSONArray("tracks");
        while(lanes.length()<64){
            int i=lanes.length();
            lanes.put(new JSONObject(lanes.getJSONObject(0).toString()).put("kind","mic")
                .put("file","import.pcm").put("end",10).put("notes",new JSONArray())
                .put("group",1+i%2).put("pan",i%2==0?-.5:.5)
                .put("auto",new JSONObject("{gain:[0.01,0.07,0.02]}")));
        }
        load(session,root);
        JSONObject loop=new JSONObject(p.toString()).put("loop",true).put("from",1).put("to",2);
        compare(loop,"Loop boundaries",true,520000,false);
        JSONArray tracks=p.getJSONArray("tracks");
        for(String kind:new String[]{"sine","moog","exp"}){
            JSONObject t=new JSONObject(tracks.getJSONObject(0).toString()).put("kind",kind);
            t.put("notes",new JSONArray("[[0,48,16,0.8],[0,65,12,0.6],[3,77,5,0.77],[8,50,4,0.6]]"));
            t.put("auto",new JSONObject("{gain:[0.7,0.23,1],pan:[-0.8,0.9,0],send:[0,0.6,0.2],room:[0.3,0.4,0.5]}"));
            tracks.put(t);
        }
        p.put("master",1.9).put("bpm",137);tracks.getJSONObject(2).put("mute",true);
        compare(p,"Oscillators, automation and limiter",true,320000,false);
        JSONObject mic=new JSONObject(tracks.getJSONObject(0).toString()).put("kind","mic").put("file","import.pcm")
            .put("at",.041).put("trim",.03).put("end",.9).put("notes",new JSONArray())
            .put("gate",.2).put("drive",.2).put("tune",.2).put("comp",.6).put("pan",.17);
        tracks.put(mic);tracks.getJSONObject(2).put("mute",false).put("input_cut","dry");
        tracks.getJSONObject(0).put("verb",.3).put("force",.25).put("low",2);
        compare(p,"PCM, pitch, gate and plug-ins",false,93000,false);
        mic.put("solo",true);
        compare(p,"Solo and fades",false,47521,false);
    }
}
