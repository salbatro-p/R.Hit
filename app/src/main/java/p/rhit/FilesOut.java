// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import static p.rhit.Dsp.*;

final class FilesOut {
    static void le(OutputStream stream,long v,int bytes) throws IOException {
        for(int i=0;i<bytes;i++) { stream.write((int)v&255); v>>>=8; }
    }
    static void header(OutputStream out,long frames,int channels) throws IOException {
        long bytes=frames*channels*2;
        boolean multi=channels>2;
        if(bytes>0xffffffffL-60 || channels>32767) throw new IOException("WAV too large");
        out.write("RIFF".getBytes("US-ASCII"));
        le(out,bytes+(multi?60:36),4);
        out.write("WAVEfmt ".getBytes("US-ASCII"));
        le(out,multi?40:16,4); le(out,multi?65534:1,2); le(out,channels,2);
        le(out,SR,4); le(out,SR*2*channels,4); le(out,2*channels,2); le(out,16,2);
        if(multi) {
            le(out,22,2); le(out,16,2); le(out,0,4);
            out.write(new byte[]{1,0,0,0,0,0,16,0,-128,0,0,-86,0,56,-101,113});
        }
        out.write("data".getBytes("US-ASCII"));
        le(out,bytes,4);
    }
    static void wav(Engine e,OutputStream out,boolean range,boolean multi) throws IOException {
        wav(e,out,range,multi,null);
    }
    static void wav(Engine e,OutputStream out,boolean range,boolean multi,java.util.function.LongConsumer timing) throws IOException {
        renderRange(e,out,range?e.lo:0,range?e.hi:e.duration,multi,timing);
    }
    static void renderRange(Engine e,OutputStream out,long first,long end,boolean multi,java.util.function.LongConsumer timing) throws IOException {
        if(first<0 || end<=first || end>e.duration)throw new IOException("Invalid audio range");
        int channels=multi?e.lanes.length:2;
        if(channels==0) throw new IOException("No tracks");
        e.frame=first;
        header(out,end-e.frame,channels);
        short[] mix=new short[Engine.BLOCK*2];
        byte[] bytes=new byte[Engine.BLOCK*channels*2];
        while(e.frame<end) {
            int n=(int)Math.min(Engine.BLOCK,end-e.frame);
            long start=timing==null?0:System.nanoTime();
            e.render(mix,n);
            if(timing!=null)timing.accept(System.nanoTime()-start);
            int k=0;
            for(int j=0;j<n;j++) for(int lane=0;lane<channels;lane++) {
                short s=multi ? (short)(clip(e.stems[lane][j])*32767) : mix[j*2+lane];
                bytes[k++]=(byte)s; bytes[k++]=(byte)(s>>8);
            }
            out.write(bytes,0,k);
        }
    }
    static void export(JSONObject p,File root,String mode,OutputStream out) throws Exception {
        if(mode.equals("midi")) { midi(p,out); return; }
        if(mode.equals("stems")) {
            JSONArray list=p.getJSONArray("tracks");
            JSONObject one=new JSONObject(p.toString());
            try(ZipOutputStream zip=new ZipOutputStream(out)) {
                zip.setLevel(1);
                for(int i=0;i<list.length();i++) {
                    JSONObject t=list.getJSONObject(i);
                    one.put("tracks",new JSONArray().put(t));
                    String name=t.getString("name").replaceAll("[^\\p{L}0-9 _-]","_");
                    zip.putNextEntry(new ZipEntry((i+1)+"-"+name+".wav"));
                    try(Engine e=new Engine(one,root,false,true)) { wav(e,zip,false,true); }
                    zip.closeEntry();
                }
            }
        } else {
            boolean multi=mode.equals("multi");
            try(Engine e=new Engine(p,root,false,multi)) { wav(e,out,mode.equals("loop"),multi); }
        }
    }

    private static void vlq(DataOutputStream out,int value) throws IOException {
        if(value>=128) vlq(out,value>>>7,true);
        out.writeByte(value&127);
    }
    private static void vlq(DataOutputStream out,int value,boolean more) throws IOException {
        if(value>=128) vlq(out,value>>>7,true);
        out.writeByte((value&127)|(more?128:0));
    }
    private static void meta(DataOutputStream out,int tag,String s) throws IOException {
        byte[] bytes=s.getBytes("UTF-8");
        out.writeByte(255); out.writeByte(tag); vlq(out,bytes.length); out.write(bytes);
    }
    private static void midi(JSONObject p,OutputStream target) throws Exception {
        DataOutputStream out=new DataOutputStream(target);
        JSONArray tracks=p.getJSONArray("tracks");
        out.writeBytes("MThd"); out.writeInt(6); out.writeShort(1);
        out.writeShort(tracks.length()+1); out.writeShort(480);
        for(int k=-1;k<tracks.length();k++) {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            DataOutputStream buf=new DataOutputStream(bytes);
            buf.writeByte(0);
            if(k<0) {
                int us=60000000/p.getInt("bpm");
                buf.write(new byte[]{-1,81,3,(byte)(us>>16),(byte)(us>>8),(byte)us});
                JSONObject lyrics=p.optJSONObject("lyrics");
                int last=0;
                if(lyrics!=null) for(int bar=0;bar<p.getInt("bars");bar++) {
                    String word=lyrics.optString(""+bar,"");
                    if(word.length()>0) { vlq(buf,bar*1920-last); meta(buf,5,word); last=bar*1920; }
                }
            } else {
                JSONObject t=tracks.getJSONObject(k);
                meta(buf,3,t.getString("name"));
                int ch=k%15;
                if(ch>=9) ch++;
                if(t.getString("kind").equals("kit")) ch=9;
                ArrayList<int[]> events=new ArrayList<>();
                JSONArray notes=t.getJSONArray("notes");
                for(int i=0;i<notes.length();i++) {
                    JSONArray n=notes.getJSONArray(i);
                    int a=(int)Math.round(120*n.getDouble(0));
                    if(a>=p.getInt("bars")*1920) continue;
                    int end=Math.min(p.getInt("bars")*1920,a+(int)Math.round(120*n.getDouble(2)));
                    events.add(new int[]{a,144+ch,n.getInt(1),Math.max(1,(int)(n.getDouble(3)*127))});
                    events.add(new int[]{end,128+ch,n.getInt(1),0});
                }
                events.sort((a,b)->a[0]==b[0]?a[1]-b[1]:a[0]-b[0]);
                int last=0;
                for(int[] e:events) {
                    vlq(buf,e[0]-last);
                    buf.writeByte(e[1]);buf.writeByte(e[2]);buf.writeByte(e[3]);last=e[0];
                }
            }
            buf.writeInt(0x00ff2f00);
            out.writeBytes("MTrk"); out.writeInt(bytes.size()); bytes.writeTo(out);
        }
    }
}
