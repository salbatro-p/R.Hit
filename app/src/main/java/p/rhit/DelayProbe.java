// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.util.Arrays;
import java.util.Random;

/** Four non-musical noise bursts. The signal and captured response stay in memory. */
final class DelayProbe {
    static final int COUNT=4, FIRST=19200, GAP=33600, LENGTH=2048, MAX=24000;
    private static final int GUARD=2048, FFT=32768;
    static final int PLAY=FIRST+(COUNT-1)*GAP+LENGTH+4800, CAPTURE=PLAY+MAX;
    private final short[][] probes=new short[COUNT][LENGTH];

    DelayProbe(){
        // Limit peaks to -20 dBFS and taper the edges. Distinct codes prevent
        // an echo of one burst from passing as the next.
        Random random=new Random(91367);
        for(short[] probe:probes){
            double[] history=new double[8];
            for(int i=0;i<LENGTH;i++){
                history[i%8]=2*random.nextDouble()-1;
                double x=0;
                for(int k=0;k<8;k++)x+=history[(i+8-k)%8]*(k<4?1:-1);
                double w=Math.min(1.,Math.min(i,LENGTH-1-i)/180.);
                probe[i]=(short)Math.round(400*x*w);
            }
        }
    }
    short[] stereo(){
        short[] out=new short[2*PLAY];
        for(int p=0;p<COUNT;p++)for(int i=0;i<LENGTH;i++){
            int n=2*(FIRST+p*GAP+i);
            out[n]=out[n+1]=probes[p][i];
        }
        return out;
    }

    /** Return a positive trim in frames or -1 when the evidence is inconclusive. */
    int measure(short[] input){
        if(input.length<CAPTURE)return -1;
        for(short s:input)if(s==Short.MIN_VALUE||s==Short.MAX_VALUE)return -1;
        int[] lag=new int[COUNT];
        double[] x=new double[FFT],y=new double[FFT],a=new double[FFT],b=new double[FFT];
        int span=MAX+2*GUARD;
        double[] score=new double[span+1];
        for(int p=0;p<COUNT;p++){
            Arrays.fill(x,0);Arrays.fill(y,0);Arrays.fill(a,0);Arrays.fill(b,0);
            int start=FIRST+p*GAP-GUARD;
            double refEnergy=0,energy=0;
            for(int i=0;i<span+LENGTH;i++)x[i]=input[start+i];
            for(int i=0;i<LENGTH;i++){
                a[i]=probes[p][i];
                refEnergy+=a[i]*a[i];
                energy+=x[i]*x[i];
            }
            Spectrum.fft(a,b,false);Spectrum.fft(x,y,false);
            for(int i=0;i<FFT;i++){
                double r=x[i]*a[i]+y[i]*b[i];
                y[i]=y[i]*a[i]-x[i]*b[i];x[i]=r;
            }
            Spectrum.fft(x,y,true);
            // Normalize each possible placement separately. A louder unrelated
            // event elsewhere must not win against a quiet, coherent response.
            int best=0;
            for(int i=0;i<=span;i++){
                score[i]=energy<64.*LENGTH?0:Math.abs(x[i])/Math.sqrt(energy*refEnergy);
                if(score[i]>score[best])best=i;
                if(i<span){
                    double old=input[start+i],next=input[start+i+LENGTH];
                    energy+=next*next-old*old;
                }
            }
            if(score[best]<.32||best<GUARD||best>MAX+GUARD)return -1;
            for(int i=0;i<=span;i++)
                if(Math.abs(i-best)>48&&score[i]>.72*score[best])return -1;
            lag[p]=best-GUARD;
        }
        Arrays.sort(lag);
        // A single offset cannot repair drift or intermittent missing samples.
        if(lag[COUNT-1]-lag[0]>144)return -1;
        return (lag[1]+lag[2]+1)/2;
    }
}
