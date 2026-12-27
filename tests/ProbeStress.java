package p.rhit;

import java.util.Random;

/** Controlled channel simulation. These examples do not replace a phone measurement. */
public final class ProbeStress {
    final Random rng=new Random(12122026);
    final DelayProbe detector=new DelayProbe();
    final short[] probe=detector.stereo();

    short[] simulate(int delay,double gain,double noise,double echo,int extra,double rate){
        short[] in=new short[DelayProbe.CAPTURE];
        double last=0;
        for(int i=0;i<in.length;i++){
            double pos=(i-delay)*rate;
            double signal=sample(pos)+echo*sample(pos-extra);
            last=.48*last+.52*gain*signal; // first-order low pass
            double response=last+noise*rng.nextGaussian();
            in[i]=(short)Math.round(Math.max(-32768,Math.min(32767,response)));
        }
        return in;
    }
    double sample(double frame){
        if(frame<0||frame>=DelayProbe.PLAY-1)return 0;
        int index=(int)frame;
        return probe[2*index]*(1-(frame-index))+probe[2*index+2]*(frame-index);
    }
    void verify(){
        int ok=0,weak=0,maxError=0;
        for(int n=0;n<80;n++){
            int expected=100+rng.nextInt(23500);
            double gain=(n%2==0?1:-1)*(.22+.76*rng.nextDouble());
            double speed=1+(rng.nextDouble()-.5)*.00024;
            int echo=110+rng.nextInt(1450);
            int answer=detector.measure(simulate(expected,gain,27,.3,echo,speed));
            if(answer>=0){
                maxError=Math.max(maxError,Math.abs(expected-answer));
                ok++;
            }
            int uncertain=detector.measure(simulate(expected,gain*.01,320,.4,echo,speed));
            if(uncertain<0)weak++;
        }
        int rejected=0;
        for(int n=0;n<24;n++){
            int estimate=detector.measure(simulate(2200+rng.nextInt(11000),.7,18,.95,500+rng.nextInt(900),1));
            if(estimate<0)rejected++;
        }
        System.out.printf("Filtered polarity, noise, echo and clock variation: %d/80 estimates, largest absolute error %d frames%n",ok,maxError);
        System.out.printf("Weak return rejected %d/80, near-equal reflections rejected %d/24%n",weak,rejected);
        if(ok!=80||maxError>12||weak!=80||rejected!=24)throw new AssertionError("Inspect delay detector");
    }
    public static void main(String[] args){new ProbeStress().verify();}
}
