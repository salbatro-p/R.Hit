// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.util.concurrent.atomic.AtomicBoolean;

/** The audio callback only offers PCM. The WebView bridge computes the most recent spectrum on demand. */
final class DisplaySpectrum {
    private final AtomicBoolean held=new AtomicBoolean();
    private final short[] samples=new short[512];
    private final double[] real=new double[512],imag=new double[512];
    private boolean pending;
    private String bins="[]";
    void offer(short[] pcm,int stride){
        if(!held.compareAndSet(false,true))return;
        try{
            if(stride==1)System.arraycopy(pcm,0,samples,0,512);
            else for(int i=0;i<512;i++)samples[i]=pcm[i*stride];
            pending=true;
        }finally{held.set(false);}
    }
    synchronized String read(){
        if(!held.compareAndSet(false,true))return bins;
        try{
            if(!pending)return bins;
            for(int i=0;i<512;i++)real[i]=samples[i]/32768.;
            pending=false;
        }finally{held.set(false);}
        for(int i=0;i<512;i++){
            real[i]*=.5-.5*Math.cos(Dsp.TAU*i/512);
            imag[i]=0;
        }
        Spectrum.fft(real,imag,false);
        StringBuilder b=new StringBuilder("[");
        for(int j=0;j<24;j++){
            int i=1+(int)(Math.pow(255,j/24.)-1);
            double power=0;
            for(;i<=Math.pow(255,(j+1)/24.);i++)power=Math.max(power,Math.hypot(real[i],imag[i]));
            if(j>0)b.append(',');
            b.append((int)Math.max(0,Math.min(100,70+23*Math.log10(1e-6+power))));
        }
        return bins=b.append(']').toString();
    }
}
