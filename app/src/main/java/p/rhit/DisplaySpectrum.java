// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/** A latest-block mailbox. Neither meter waits for FFT work on the audio thread. */
final class DisplaySpectrum {
    static final int SIZE=512, BANDS=24;
    // Contiguous ranges of DFT bins, in ascending frequency. Omit DC, include Nyquist.
    private static final int[] EDGE={1,2,3,4,5,6,7,8,10,12,15,18,22,27,33,41,50,61,75,92,113,139,170,209,257};
    private static final double[] WINDOW=new double[SIZE];
    static {
        for(int i=0;i<SIZE;i++)WINDOW[i]=(.5-.5*Math.cos(Dsp.TAU*i/SIZE))/32768.;
    }
    private final AtomicBoolean held=new AtomicBoolean();
    private final short[] offered=new short[SIZE*2], snapshot=new short[SIZE*2];
    private final double[] real=new double[SIZE],imag=new double[SIZE];
    private final int[] levels=new int[BANDS];
    private int pending;
    private boolean valid;
    private String json="[]";

    static double peak(short[] pcm,int frames,int channels){
        int peak=0;
        for(int i=0,n=frames*channels;i<n;i++)peak=Math.max(peak,Math.abs((int)pcm[i]));
        return peak/32768.;
    }

    void offer(short[] pcm,int channels){
        if(!held.compareAndSet(false,true))return;
        try{
            System.arraycopy(pcm,0,offered,0,SIZE*channels);
            pending=channels;
        }finally{held.set(false);}
    }

    private void refresh(){
        if(!held.compareAndSet(false,true))return;
        int channels;
        try{
            channels=pending;
            if(channels==0)return;
            System.arraycopy(offered,0,snapshot,0,SIZE*channels);
            pending=0;
        }finally{held.set(false);}
        // Pack left and right into a single complex transform. Combining PCM first
        // would erase equal, opposite-polarity signals.
        for(int i=0;i<SIZE;i++){
            real[i]=snapshot[i*channels]*WINDOW[i];
            imag[i]=channels==2?snapshot[i*2+1]*WINDOW[i]:0;
        }
        Spectrum.fft(real,imag,false);
        for(int j=0;j<BANDS;j++){
            double power=0;
            for(int k=EDGE[j];k<EDGE[j+1];k++){
                int mirror=SIZE-k;
                double lr=real[k]+real[mirror], li=imag[k]-imag[mirror];
                double rr=imag[k]+imag[mirror], ri=real[k]-real[mirror];
                // Undo the real/imaginary separation and Hann coherent gain.
                // The Nyquist coefficient has no distinct negative frequency.
                double scale=(k==SIZE/2?1.:2.)/SIZE;
                power=Math.max(power,Math.max(lr*lr+li*li,rr*rr+ri*ri)*scale*scale);
            }
            double db=10*Math.log10(Math.max(1e-12,power));
            levels[j]=(int)Math.round(Math.max(0,Math.min(100,(db+72)*100/72)));
        }
        valid=true;
        json=null;
    }

    synchronized String read(){
        refresh();
        if(json==null)json=Arrays.toString(levels);
        return json;
    }

    synchronized boolean copyTo(int[] destination){
        refresh();
        if(!valid)return false;
        System.arraycopy(levels,0,destination,0,BANDS);
        return true;
    }
}
