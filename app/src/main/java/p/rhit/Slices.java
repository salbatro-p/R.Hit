// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;
import java.io.*;
import org.json.*;

final class Slices {
    static native void render(short[] samples,int[] pattern) throws IOException;
    static void apply(File src,File dst,JSONObject track,JSONArray order) throws Exception {
        try {System.loadLibrary("rhitara");}
        catch(LinkageError e) {throw new IOException("ARA2 unavailable",e);}
        int count=order.length();
        long start=Math.round(track.getDouble("trim")*Dsp.SR);
        long frames=Math.round(track.getDouble("end")*Dsp.SR)-start;
        if(count<2||count>16||frames<count*192||frames>Dsp.SR*30)
            throw new IOException("Select a clip of 0.1 to 30 seconds");
        int n=(int)(frames-frames%count);
        int[] pattern=new int[count];
        for(int i=0;i<count;i++)pattern[i]=order.getInt(i);
        short[] samples=new short[n];
        byte[] buf=new byte[8192];
        try(RandomAccessFile in=new RandomAccessFile(src,"r")){
            in.seek(2*start);
            for(int i=0;i<n;i+=buf.length/2) {
                int length=Math.min(n-i,buf.length/2);
                in.readFully(buf,0,length*2);
                for(int j=0;j<length;j++)samples[i+j]=(short)((buf[j*2]&255)|(buf[j*2+1]<<8));
            }
        }
        render(samples,pattern);
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(dst))){
            for(short value:samples)FilesOut.le(out,value,2);
        }
    }
}
