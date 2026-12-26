// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

public final class BackingTest {
    // Independent direct block rendering, without the scratch file or WAV writer.
    private static byte[] live(JSONObject project,long start,boolean click)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(Engine e=new Engine(project,EngineTest.dir,click,false)){
            e.frame=start;
            short[] buffer=new short[1024];
            while(e.frame<e.duration){
                int n=(int)Math.min(512,e.duration-e.frame);
                e.render(buffer,n);
                for(int i=0;i<2*n;i++){
                    bytes.write(buffer[i]&255);bytes.write(buffer[i]>>8);
                }
            }
        }
        return bytes.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        Path cache=Files.createTempDirectory("rhit-guide-test");
        try{
            JSONObject project=new JSONObject(Files.readString(EngineTest.dir.toPath().resolve("demo.json")));
            project.put("from",1).put("to",2).put("loop",true).put("bpm",119);
            long first=18377;
            project.put("sec",first/48000.);
            byte[] dry=live(project,first,false);
            for(boolean click:new boolean[]{false,true}){
                project.put("click",click);
                byte[] expected=live(project,first,click);
                assert click!=Arrays.equals(expected,dry);
                try(Review guide=new Review(project,EngineTest.dir,cache.toFile(),false,true,()->true)){
                    assert guide.first==first && guide.frames*4==expected.length;
                    assert cache.toFile().list().length==0:"Scratch file was visible";
                    byte[] pcm=new byte[expected.length];
                    assert guide.read(pcm)==pcm.length && guide.read(pcm)==0;
                    assert Arrays.equals(expected,pcm);
                    // Simulate a partial device queue write followed by streaming.
                    guide.seek(4929);
                    byte[] next=new byte[16384];
                    assert guide.read(next)==next.length;
                    assert Arrays.equals(next,Arrays.copyOfRange(pcm,4929*4,4929*4+next.length));
                    guide.seek(guide.frames);assert guide.read(next)==0;
                    for(long i:new long[]{-1,guide.frames+1})try{
                        guide.seek(i);throw new AssertionError("Seek outside mix");
                    }catch(IOException ok){}
                }
            }
            try(Review loop=new Review(project,EngineTest.dir,cache.toFile(),true,()->true)){
                byte[] expected=EngineTest.export(project,"loop");
                byte[] pcm=new byte[(int)loop.frames*4];loop.read(pcm);
                assert Arrays.equals(Arrays.copyOfRange(expected,44,expected.length),pcm):"Click leaked into loop preview";
            }
            int[] checks={0};
            try{
                new Review(project,EngineTest.dir,cache.toFile(),false,true,()->++checks[0]<3).close();
                throw new AssertionError("Cancellation ignored");
            }catch(InterruptedIOException ok){}
            assert checks[0]==3;
            project.put("sec",20000);
            try{
                new Review(project,EngineTest.dir,cache.toFile(),false,true,()->true).close();
                throw new AssertionError("Cursor after session");
            }catch(IOException ok){}
            assert cache.toFile().list().length==0:"Temporary mix was not removed";
            System.out.println("Prepared backing matches live PCM at frame 18377 with and without click. Loop isolation, partial queue, seek, cancellation and scratch cleanup pass.");
        }finally{Files.deleteIfExists(cache);}
    }
}
