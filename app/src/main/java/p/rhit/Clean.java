// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.Arrays;
import static p.rhit.Dsp.*;

/** Noise profile from the first quarter second. Half-overlap square-root
 * Hann synthesis with a smoothed spectral floor. */
final class Clean {
    static final int N=2048,H=N/2;
    final double[] a=new double[N],b=new double[N],win=new double[N],carry=new double[H],
        floor=new double[N],gain=new double[N],input=new double[N];
    final byte[] bytes=new byte[N];

    Clean(){
        for(int i=0;i<N;i++)win[i]=Math.sin((i+.5)*Math.PI/N);
        Arrays.fill(gain,1);
    }
    void transform(RandomAccessFile in,int n)throws IOException {
        System.arraycopy(input,H,input,0,H);
        in.readFully(bytes,0,n*2);
        for(int i=0;i<H;i++)input[i+H]=i>=n?0:((bytes[i*2]&255)|(bytes[i*2+1]<<8))/32768.0;
        for(int i=0;i<N;i++){a[i]=win[i]*input[i];b[i]=0;}
        Spectrum.fft(a,b,false);
    }
    void process(File src,File dest,long start,long length,double strength)throws IOException {
        if(length<SR/2)throw new IOException("Select at least 0.5 s");
        try(RandomAccessFile in=new RandomAccessFile(src,"r");
            OutputStream out=new BufferedOutputStream(new FileOutputStream(dest))) {
            in.seek(start*2);
            transform(in,H);
            int count=SR/4/H-1;
            for(int j=0;j<count;j++){
                transform(in,H);
                for(int k=0;k<N;k++)floor[k]+=(a[k]*a[k]+b[k]*b[k])/count;
            }
            Arrays.fill(input,0);
            in.seek(start*2);
            for(long pos=0;pos<length+H;pos+=H) {
                transform(in,(int)Math.max(0,Math.min(H,length-pos)));
                for(int k=0;k<N;k++) {
                    double power=a[k]*a[k]+b[k]*b[k];
                    double target=1-strength*Math.min(.94,2.2*floor[k]/(power+1e-15));
                    gain[k]+=(target-gain[k])*(target>gain[k]?.84:.48);
                    a[k]*=gain[k];b[k]*=gain[k];
                }
                Spectrum.fft(a,b,true);
                for(int j=0;j<H;j++){
                    if(pos>=H && pos-H+j<length)
                        FilesOut.le(out,Math.round(32767*clip(carry[j]+a[j]*win[j])),2);
                    carry[j]=a[H+j]*win[H+j];
                }
            }
        }
    }
}
