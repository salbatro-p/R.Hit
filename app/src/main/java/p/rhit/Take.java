// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;
import java.io.*;
import org.json.*;
import static p.rhit.Dsp.*;

final class Take {
    static JSONObject describe(File file) throws Exception {
        long size=file.length()/2;
        if(size==0) throw new IOException("Empty recording");
        JSONArray bars=new JSONArray();
        long rails=0;int high=0;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            byte[] block=new byte[32768];
            for(int k=0;k<128;k++) {
                int peak=0;
                long left=size*(k+1)/128-size*k/128;
                while(left>0) {
                    int n=(int)Math.min(left,block.length/2);
                    in.readFully(block,0,n*2);
                    for(int j=0;j<n*2;j+=2){
                        int x=(block[j]&255)|(block[j+1]<<8);
                        if(x==Short.MIN_VALUE||x==Short.MAX_VALUE)rails++;
                        peak=Math.max(peak,Math.abs(x));
                    }
                    left-=n;
                }
                high=Math.max(high,peak);
                bars.put(Math.round(peak*100/32768.0));
            }
        }
        return new JSONObject().put("file",file.getName()).put("frames",size)
            .put("trim",0).put("end",size/(double)SR).put("peaks",bars)
            .put("samplePeak",high).put("fullScale",rails);
    }

    static long read(DataInputStream in,int n) throws IOException {
        long v=0;
        for(int j=0;j<n;j++) v|=(long)in.readUnsignedByte()<<(8*j);
        return v;
    }
    static void skip(DataInputStream in,long n) throws IOException {
        while(n>0) {
            long count=in.skip(n);
            if(count==0) { in.readByte(); count++; }
            n-=count;
        }
    }
    static void importWav(InputStream stream,File file) throws IOException {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(stream));
            OutputStream out=new BufferedOutputStream(new FileOutputStream(file))) {
            String err="Use a 16-bit PCM WAV (mono or stereo)";
            if(in.readInt()!=0x52494646) throw new IOException(err);
            skip(in,4);
            if(in.readInt()!=0x57415645) throw new IOException(err);
            int rate=0,channels=0;
            while(true) {
                int tag=in.readInt(); long size=read(in,4);
                if(tag==0x666d7420) {
                    if(size<16 || read(in,2)!=1) throw new IOException(err);
                    channels=(int)read(in,2); rate=(int)read(in,4); skip(in,6);
                    if(read(in,2)!=16 || channels<1 || channels>2 || rate<8000 || rate>192000) throw new IOException(err);
                    skip(in,size-16+size%2);
                } else if(tag==0x64617461 && rate!=0) {
                    long count=size/(channels*2), target=0;
                    int last=0;
                    for(long i=0;i<count;i++) {
                        int sample=Short.reverseBytes(in.readShort());
                        if(channels==2) sample=(sample+Short.reverseBytes(in.readShort()))/2;
                        while(target<=i*SR) {
                            double weight=(i*SR-target)/(double)SR;
                            FilesOut.le(out,(int)(last*weight+sample*(1-weight)),2);
                            target+=rate;
                        }
                        last=sample;
                    }
                    return;
                } else skip(in,size+size%2);
            }
        }
    }
}
