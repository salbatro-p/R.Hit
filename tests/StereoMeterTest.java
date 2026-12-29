// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;

/** Compare the single packed transform to independent direct DFTs per channel. */
public final class StereoMeterTest {
    static final int N=512;
    static final int[] END={1,2,3,4,5,6,7,9,11,14,17,21,26,32,40,49,60,74,91,112,138,169,208,256};

    static short[] signal(int left,int right,double a,double b){
        short[] s=new short[2*N];
        for(int i=0;i<N;i++){
            s[i*2]=(short)Math.round(a*Math.cos(2*Math.PI*i*left/N));
            s[i*2+1]=(short)Math.round(b*Math.cos(2*Math.PI*i*right/N));
        }
        return s;
    }
    static int[] analyze(short[] s,int channels){
        DisplaySpectrum display=new DisplaySpectrum();
        int[] bins=new int[24];
        assert !display.copyTo(bins);
        display.offer(s,channels);
        assert display.copyTo(bins);
        JSONArray values=new JSONArray(display.read());
        assert values.length()==24;
        for(int i=0;i<24;i++)assert values.getInt(i)==bins[i];
        return bins;
    }
    static void compare(short[] s,int channels){
        int[] actual=analyze(s,channels);
        for(int j=0,k=1;j<24;j++){
            double max=0;
            for(;k<=END[j];k++)for(int c=0;c<channels;c++){
                double x=0,y=0;
                for(int i=0;i<N;i++){
                    double hann=Math.pow(Math.sin(Math.PI*i/N),2);
                    double amp=s[i*channels+c]*hann;
                    x+=amp*Math.cos(2*Math.PI*k*i/N);
                    y-=amp*Math.sin(2*Math.PI*k*i/N);
                }
                double gain=(k==256?2.:4.)/(32768.*N);
                max=Math.max(max,Math.hypot(x,y)*gain);
            }
            long expected=Math.round(Math.max(0,Math.min(1,1+20*Math.log10(max)/72))*100);
            assert actual[j]==expected:"band "+j+" expected "+expected+" actual "+actual[j];
        }
    }
    public static void main(String[] args)throws Exception{
        short[] peak={0,0,0,Short.MIN_VALUE,32767,0};
        assert DisplaySpectrum.peak(peak,1,2)==0;
        assert DisplaySpectrum.peak(peak,2,2)==1;
        assert DisplaySpectrum.peak(peak,3,1)==0;
        assert DisplaySpectrum.peak(peak,4,1)==1;
        assert DisplaySpectrum.peak(new short[]{32767,0},1,2)==32767./32768;
        short[] right=signal(0,32,0,16384), left=signal(32,0,16384,0);
        int[] expected=analyze(right,2);
        assert expected[13]==92; // 3 kHz, -6.02 dBFS
        assert Arrays.equals(expected,analyze(left,2));
        assert Arrays.equals(expected,analyze(signal(32,32,-16384,16384),2));
        assert Arrays.equals(expected,analyze(signal(32,32,16384,16384),2));
        assert Arrays.equals(new int[24],analyze(new short[1024],2));
        assert analyze(signal(0,256,0,32767),2)[23]==100;
        assert analyze(signal(1,0,32767,0),2)[0]==100;
        assert analyze(signal(0,32,0,4),2)[13]==0;
        compare(signal(0,256,0,16384),2);
        compare(signal(5,211,4096,23000),2);
        Random rng=new Random(74731);
        for(int channels=1;channels<=2;channels++)for(int trial=0;trial<8;trial++){
            short[] s=new short[channels*N];
            for(int i=0;i<s.length;i++)s[i]=(short)(rng.nextInt()>>trial);
            compare(s,channels);
        }
        System.out.println("Stereo peak, silence, right-only, opposite polarity, Nyquist and 432 direct DFT band comparisons passed");

        DisplaySpectrum meter=new DisplaySpectrum();
        short[] mono=new short[512];
        int[] zero=new int[24],seen=new int[24];
        AtomicBoolean done=new AtomicBoolean();
        Thread producer=new Thread(()->{
            for(int i=0;i<100000;i++){
                if((i&1)==0)meter.offer(mono,1);else meter.offer(right,2);
                if(i%512==0)Thread.yield();
            }
            done.set(true);
        });
        producer.start();
        do{
            if(meter.copyTo(seen))assert Arrays.equals(expected,seen)||Arrays.equals(zero,seen);
        }while(!done.get());
        producer.join();
        meter.offer(right,2);
        Arrays.fill(right,(short)0);
        assert meter.copyTo(seen)&&Arrays.equals(expected,seen);
        meter.offer(mono,1);
        assert meter.copyTo(seen)&&Arrays.equals(zero,seen);
        System.out.println("100000 alternating mono/stereo offers, coherent snapshots and source-buffer reuse passed");
    }
}
