// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

public class InputMeterTest {
    static void run(File file,int total)throws Exception{
        Random rand=new Random(total);
        InputMeter meter=new InputMeter();
        int[] exact=new int[128],history=new int[128];
        short[] buffer=new short[512];
        byte[] bytes=new byte[1024];
        int offset=0,mx=0,window=0,head=0,bucket=0;
        long full=0;
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file))){
            while(offset<total){
                int n=Math.min(1+rand.nextInt(512),total-offset);
                for(int j=0;j<n;j++){
                    int k=offset+j;
                    short y=(short)(k==0?-32768:k%148731==0?32767:k%1999==0?rand.nextInt(60000)-30000:k%567);
                    int v=Math.abs((int)y);
                    if(y==Short.MIN_VALUE||y==Short.MAX_VALUE)full++;
                    mx=Math.max(v,mx);
                    while((bucket+1L)*total/128<=k)bucket++;
                    exact[bucket]=Math.max(exact[bucket],v);
                    window=Math.max(window,v);
                    if((k+1)%1024==0){history[head++%128]=window;window=0;}
                    buffer[j]=y;
                    bytes[2*j]=(byte)y;bytes[2*j+1]=(byte)(y>>8);
                }
                out.write(bytes,0,2*n);
                meter.accept(buffer,n);
                offset+=n;
            }
        }
        assert meter.frames==total && meter.rails==full && meter.peak==mx;
        int[] display=new int[128];meter.copyHistory(display);
        for(int i=0;i<128;i++)assert display[i]==history[(head+i)%128];
        JSONObject live=meter.describe(file),disk=Take.describe(file);
        assert disk.getLong("fullScale")==full&&disk.getInt("samplePeak")==mx;
        assert live.getLong("fullScale")==full&&live.getInt("samplePeak")==mx;
        for(int i=0;i<128;i++){
            int expected=(int)Math.round(exact[i]*100/32768.);
            assert disk.getJSONArray("peaks").getInt(i)==expected;
            assert live.getJSONArray("peaks").getInt(i)>=expected:"Lost a peak at "+i;
        }
        try(RandomAccessFile f=new RandomAccessFile(file,"rw")){f.setLength(2L*total-1);}
        try{meter.describe(file);throw new AssertionError("Accepted incomplete PCM");}catch(IOException ok){}
    }
    public static void main(String[] args)throws Exception{
        File f=Files.createTempFile("input-meter",".pcm").toFile();
        try{
            for(int n:new int[]{1,2,127,128,129,511,512,8191,8192,8193,48000,131072,14400000})run(f,n);
            assert InputMeter.db(0).startsWith("−∞") && InputMeter.db(16384).equals("-6.0 dBFS");
            System.out.println("Input meter: 13 lengths through 5 min, irregular blocks, rail counts, visible history, all source peaks and partial PCM rejection pass");
        }finally{Files.deleteIfExists(f.toPath());}
    }
}
