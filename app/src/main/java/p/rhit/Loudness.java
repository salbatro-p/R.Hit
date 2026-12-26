// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.File;
import org.json.*;

/** Stereo, 48 kHz. 400 ms K-weighted blocks with 75% overlap and two gates.
 * An independent 4x windowed-sinc interpolator estimates intersample peaks.
 * Offline only: measure the rendered PCM, including the master and limiter. */
final class Loudness {
    static final int HOP=4800, TAPS=24;
    private static final double[][] FILTERS=new double[3][TAPS];
    static {
        for(int phase=0;phase<3;phase++){
            double total=0;
            for(int i=0;i<TAPS;i++){
                double x=i-(TAPS/2-1)-(phase+1)*.25;
                double w=.42+.5*Math.cos(Math.PI*x/12)+.08*Math.cos(Math.PI*x/6);
                double v=w*Math.sin(Math.PI*x)/(Math.PI*x);
                FILTERS[phase][i]=v;
                total+=v;
            }
            for(int i=0;i<TAPS;i++)FILTERS[phase][i]/=total;
        }
    }
    private static final class Channel {
        double a,b,c,d,peak;
        final double[] past=new double[2*TAPS];
        int first;
        void observe(double x) {
            peak=Math.max(peak,Math.abs(x));
            past[first]=past[first+TAPS]=x;
            if(++first==TAPS)first=0;
            for(double[] h:FILTERS) {
                double v=0;
                for(int k=0;k<TAPS;k++)v+=past[first+k]*h[k];
                peak=Math.max(peak,Math.abs(v));
            }
        }
        double weighted(double x) {
            double y=1.53512485958697*x+a;
            a=-2.69169618940638*x+1.69065929318241*y+b;
            b=1.19839281085285*x-.73248077421585*y;
            double z=y+c;
            c=-2*y+1.99004745483398*z+d;
            d=y-.99007225036621*z;
            return z*z;
        }
    }
    private final Channel left=new Channel(),right=new Channel();
    private final double[] window=new double[4];
    // Sum actual block powers per 0.01 LU bucket. Bounded memory for long sessions.
    private final double[] powers=new double[10001];
    private final int[] counts=new int[powers.length];
    int hops,samples;
    double energy;
    private static double lufs(double power){return -.691+10*Math.log10(power);}
    private void endHop(){
        window[hops++%4]=energy;
        energy=0;samples=0;
        if(hops<4)return;
        double power=(window[0]+window[1]+window[2]+window[3])/(4*HOP);
        double lu=lufs(power);
        if(lu<=-70)return;
        int index=Math.min(powers.length-1,(int)((lu+70)*100));
        powers[index]+=power;
        counts[index]++;
    }
    void accept(short[] pcm,int frames){
        for(int i=0;i<frames;i++){
            double x=pcm[i*2]/32768.,y=pcm[i*2+1]/32768.;
            left.observe(x);right.observe(y);
            energy+=left.weighted(x)+right.weighted(y);
            if(++samples==HOP)endHop();
        }
    }
    private double average(int start){
        long n=0;double sum=0;
        for(int i=start;i<powers.length;i++){n+=counts[i];sum+=powers[i];}
        return n>0?sum/n:0;
    }
    JSONObject result() throws JSONException {
        for(int i=0;i<TAPS;i++){left.observe(0);right.observe(0);}
        while(hops<4)endHop();
        double absolute=average(0);
        double peak=Math.max(left.peak,right.peak);
        JSONObject out=new JSONObject();
        if(peak>0)out.put("peak",20*Math.log10(peak));
        if(absolute>0) {
            int gate=(int)Math.max(0,Math.ceil((lufs(absolute)-10+70)*100));
            out.put("lufs",lufs(average(gate)));
        }
        return out;
    }
    static JSONObject measure(JSONObject project,File root)throws Exception {
        Loudness meter=new Loudness();
        try(Engine engine=new Engine(project,root,false,false)){
            short[] data=new short[Engine.BLOCK*2];
            while(engine.frame<engine.duration){
                int n=(int)Math.min(Engine.BLOCK,engine.duration-engine.frame);
                engine.render(data,n);meter.accept(data,n);
            }
        }
        return meter.result();
    }
}
