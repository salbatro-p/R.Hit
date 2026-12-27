// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.Arrays;
import java.util.zip.ZipFile;
import org.json.JSONObject;

/** Use ART and the renderer of the APK being measured. No speaker or AudioTrack. */
public final class AndroidMixBench {
    public static void main(String[] args)throws Exception{
        JSONObject project;
        try(ZipFile apk=new ZipFile(args[0]);
            BufferedReader in=new BufferedReader(new InputStreamReader(
                apk.getInputStream(apk.getEntry("assets/demo-en.json")),"UTF-8"))){
            project=new JSONObject(in.readLine());
        }
        final int blocks=192;
        short[] pcm=new short[Engine.BLOCK*2];
        short[] expected=new short[blocks*pcm.length];
        try(Engine ref=new Engine(project,null,false,false)){
            if(ref.duration!=480000)throw new AssertionError("Unexpected project");
            for(int i=0;i<blocks;i++){
                ref.render(pcm,Engine.BLOCK);
                System.arraycopy(pcm,0,expected,i*pcm.length,pcm.length);
            }
        }
        long[] elapsed=new long[3],cpu=new long[3];
        short[] actual=new short[expected.length];
        for(int pass=-1;pass<3;pass++){
            try(Engine mix=new Engine(project,null,false,false)){
                mix.enableLive();
                if(!mix.accelerated())throw new AssertionError("Live native mixer unavailable");
                long clock=android.os.Debug.threadCpuTimeNanos();
                long start=System.nanoTime();
                for(int i=0;i<blocks;i++){
                    mix.renderLive(pcm,Engine.BLOCK);
                    System.arraycopy(pcm,0,actual,i*pcm.length,pcm.length);
                }
                long nanos=System.nanoTime()-start;
                long threadTime=android.os.Debug.threadCpuTimeNanos()-clock;
                if(pass>=0){elapsed[pass]=nanos;cpu[pass]=threadTime;}
                if(mix.frame!=blocks*Engine.BLOCK || !Arrays.equals(expected,actual))
                    throw new AssertionError("PCM or cursor differed from the Java reference");
            }
        }
        System.out.println("Wall ns "+Arrays.toString(elapsed)+" thread CPU ns "+Arrays.toString(cpu));
        Arrays.sort(elapsed);Arrays.sort(cpu);
        System.out.println("98304 frames, 192 blocks, exact PCM, medianNs="+elapsed[1]+" cpuNs="+cpu[1]);
    }
}
