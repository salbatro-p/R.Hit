// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import org.json.*;
import org.tensorflow.lite.Interpreter;
import java.nio.*;
import java.io.*;
import java.util.*;
import static p.rhit.Dsp.*;

/** Offline Basic Pitch inference. Bounded windows, centre predictions and a
 * phase-continuous harmonic shifter. Never runs on the playback thread. */
final class Poly {
    static final int N=4096, H=512;
    final double[] re=new double[N], im=new double[N], outR=new double[N], outI=new double[N],
        win=new double[N], mix=new double[N], phase=new double[88], delta=new double[88];
    final double[] score=new double[N/2], rotation=new double[N/2], shift=new double[N/2];
    final int[] starts=new int[88];
    final float[][][] input=new float[1][43844][1], notes=new float[1][172][88],
        contour=new float[1][172][264];
    final JSONArray events=new JSONArray();

    Poly() {
        for(int i=0;i<N;i++) win[i]=.5-.5*Math.cos(TAU*i/N);
        Arrays.fill(starts,-1);
    }

    static void fft(double[] a,double[] b,boolean inverse) {
        int n=a.length;
        for(int i=1,j=0;i<n;i++) {
            int k=n/2;
            while((j&k)!=0) { j^=k; k>>=1; }
            j^=k;
            if(i<j) {
                double v=a[i]; a[i]=a[j]; a[j]=v;
                v=b[i]; b[i]=b[j]; b[j]=v;
            }
        }
        for(int span=2;span<=n;span*=2) {
            double angle=(inverse?TAU:-TAU)/span, c=Math.cos(angle), s=Math.sin(angle);
            for(int i=0;i<n;i+=span) {
                double x=1,y=0;
                for(int j=i;j<i+span/2;j++) {
                    int k=j+span/2;
                    double r=a[k]*x-b[k]*y, t=a[k]*y+b[k]*x;
                    a[k]=a[j]-r; b[k]=b[j]-t; a[j]+=r; b[j]+=t;
                    double u=x*c-y*s; y=x*s+y*c; x=u;
                }
            }
        }
        if(inverse) for(int i=0;i<n;i++) { a[i]/=n; b[i]/=n; }
    }

    // Assign groups of adjacent bins to the strongest matching harmonic.
    void correct(float[] confidence,float[] salience) {
        Arrays.fill(im,0); Arrays.fill(score,0); Arrays.fill(outR,0); Arrays.fill(outI,0);
        fft(re,im,false);
        for(int m=0;m<88;m++) {
            if(confidence[m]<.28) { delta[m]=phase[m]=0; continue; }
            double weight=0,offset=0;
            for(int k=-2;k<=2;k++) {
                int b=3*m+k;
                if(b<0||b>=264) continue;
                double w=Math.pow(Math.max(0,salience[b]-.1),2);
                weight+=w; offset+=w*k/3;
            }
            double target=440*Math.pow(2,(m-48)/12.0);
            double cents=weight==0 ? 0 : Math.max(-.5,Math.min(.5,offset/weight));
            delta[m]+=.32*(target*(1-Math.pow(2,cents/12))-delta[m]);
            phase[m]=(phase[m]+TAU*H*delta[m]/SR)%TAU;
            for(int h=1;h<=20;h++) {
                double pos=h*(target-delta[m])*N/SR;
                if(pos>=N/2-4) break;
                int mid=(int)Math.round(pos);
                for(int k=Math.max(1,mid-3);k<=mid+3;k++) {
                    double strength=confidence[m]/(1+Math.abs(pos-k)+.12*h);
                    if(score[k]<strength) {
                        score[k]=strength;
                        shift[k]=Math.rint(h*delta[m]*N/SR);
                        rotation[k]=phase[m]*h-Math.PI*shift[k];
                    }
                }
            }
        }
        for(int k=0;k<N/2;k++) {
            int dest=score[k]==0?k:k+(int)shift[k];
            if(dest<0 || dest>=N/2) continue;
            double a=score[k]==0?0:rotation[k],c=Math.cos(a),s=Math.sin(a);
            outR[dest]+=re[k]*c-im[k]*s;
            outI[dest]+=im[k]*c+re[k]*s;
        }
        for(int k=1;k<N/2;k++) { outR[N-k]=outR[k]; outI[N-k]=-outI[k]; }
        fft(outR,outI,true);
        for(int k=0;k<N;k++) mix[k]+=win[k]*outR[k]/3;
    }
    private void event(int i,int end,double unit) throws JSONException {
        if(starts[i]>=0 && end-starts[i]>=SR*.065)
            events.put(new JSONArray().put(starts[i]*unit).put(i+21).put((end-starts[i])*unit).put(.75));
        starts[i]=-1;
    }
    private static double sample(byte[] data,int i) {
        return ((data[2*i]&255)|(data[2*i+1]<<8))/32768.0;
    }
    JSONArray process(InputStream model, File src, File dst, JSONObject t,int bpm) throws Exception {
        long trim=Math.round(t.getDouble("trim")*SR);
        long frames=Math.round(t.getDouble("end")*SR)-trim;
        if(frames<1 || frames>Integer.MAX_VALUE-N) throw new IOException("Trim the take");
        ByteBuffer code=ByteBuffer.allocateDirect(model.available()).order(ByteOrder.nativeOrder());
        byte[] buf=new byte[8192];
        int size;
        while((size=model.read(buf))!=-1) code.put(buf,0,size);
        code.rewind();
        try(Interpreter net=new Interpreter(code,new Interpreter.Options().setNumThreads(2));
            RandomAccessFile reader=new RandomAccessFile(src,"r");
            OutputStream out=dst==null?null:new BufferedOutputStream(new FileOutputStream(dst))) {
            Map<String,Object> results=new HashMap<>();
            results.put("note",notes); results.put("contour",contour);
            byte[] window=new byte[200000];
            double unit=bpm*4.0/(SR*60);
            int base=-100000;
            for(int center=-N/2+H;center<frames+N/2;center+=H) {
                if(center-base>=80000) {
                    base=center-8000;
                    Arrays.fill(window,(byte)0);
                    int skip=Math.max(0,-base);
                    int len=(int)Math.min(window.length/2-skip,frames-base-skip);
                    reader.seek((trim+base+skip)*2);
                    reader.readFully(window,skip*2,len*2);
                    for(int i=0;i<input[0].length;i++) {
                        double pos=i*SR/22050.0;
                        int j=(int)pos;
                        input[0][i][0]=(float)(sample(window,j)*(1-pos+j)+sample(window,j+1)*(pos-j));
                    }
                    net.runSignature(Collections.singletonMap("input_2",input),results);
                }
                int index=center-base;
                int row=(int)Math.round(index*22050.0/SR/256);
                float[] prob=notes[0][row];
                if(center>=0 && center<frames) for(int m=0;m<88;m++) {
                    if(starts[m]<0 && prob[m]>.34) starts[m]=center;
                    else if(starts[m]>=0 && prob[m]<.25) event(m,center,unit);
                }
                if(out!=null) {
                    for(int i=0;i<N;i++) re[i]=sample(window,index+i-N/2)*win[i];
                    correct(prob,contour[0][row]);
                    int start=center-N/2;
                    if(start>=0) for(int i=0;i<H && start+i<frames;i++)
                        FilesOut.le(out,(short)(clip(mix[i])*32767),2);
                    System.arraycopy(mix,H,mix,0,N-H);
                    Arrays.fill(mix,N-H,N,0);
                }
            }
            for(int i=0;i<88;i++) event(i,(int)frames,unit);
        }
        return events;
    }
}
