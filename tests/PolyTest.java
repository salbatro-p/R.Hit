package p.rhit;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Use the actual Android resampler, polyphonic shifter and packaged model.
 * The host Python interpreter only evaluates the same .tflite signature.
 * The end-to-end Android test independently exercises Poly.process. */
public final class PolyTest {
    static final int SR=48000;
    static final double TAU=2*Math.PI;
    static final Path dir=Paths.get("build/tests");
    static double sample(byte[] b,int frame) {
        return ((b[frame*2]&255)|(b[frame*2+1]<<8))/32768.;
    }
    static void process(double... tones)throws Exception {
        Poly engine=new Poly();
        int pad=8000+Poly.N/2-Poly.H;
        byte[] pcm=new byte[200000];
        for(int j=0;j<SR;j++){
            double value=0;
            for(int i=0;i<tones.length;i++)
                value+=(12000-1000*i)*Math.sin(j*TAU*tones[i]/SR);
            int v=(int)value;
            pcm[2*(pad+j)]=(byte)v;pcm[2*(pad+j)+1]=(byte)(v>>8);
        }
        PitchInput.resample(pcm,engine.input[0]);
        try(DataOutputStream data=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(dir.resolve("input.f32"))))){
            for(float[] f:engine.input[0])data.writeFloat(f[0]);
        }
        if(new ProcessBuilder("python3","tests/inference.py").inheritIO().start().waitFor()!=0)
            throw new IOException("LiteRT failed");
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(dir.resolve("predictions.f32"))))){
            for(float[][] tensor:new float[][][]{engine.notes[0],engine.contour[0]})
                for(float[] row:tensor)for(int i=0;i<row.length;i++)row[i]=in.readFloat();
        }
        int n=Poly.N,h=Poly.H;
        double[] re=new double[65536],im=new double[re.length];
        for(int center=-n/2+h;center<SR+n/2;center+=h) {
            int row=(int)Math.round((center+pad)*22050.0/SR/256);
            for(int i=0;i<n;i++)engine.re[i]=sample(pcm,center+pad+i-n/2)*engine.win[i];
            engine.correct(engine.notes[0][row],engine.contour[0][row]);
            int start=center-n/2;
            if(start>=0)for(int i=0;i<h && start+i<SR;i++)
                re[start+i]=engine.mix[i]*(.5-.5*Math.cos((start+i)*TAU/SR));
            System.arraycopy(engine.mix,h,engine.mix,0,n-h);
            Arrays.fill(engine.mix,n-h,n,0);
        }
        Spectrum.fft(re,im,false);
        for(int i=0;i<re.length;i++)re[i]=Math.hypot(re[i],im[i]);
        for(double input:tones) {
            double target=440*Math.pow(2,Math.rint(12*Math.log(input/440)/Math.log(2))/12);
            int peak=(int)((input-20)*re.length/SR);
            for(int k=peak+1;k<(input+20)*re.length/SR;k++)if(re[k]>re[peak])peak=k;
            double a=re[peak-1],b=re[peak],c=re[peak+1];
            double output=(peak+.5*(a-c)/(a-2*b+c))*SR/re.length;
            System.out.printf(Locale.ROOT,"Input %.2f Hz -> %.2f Hz, target %.2f Hz, amplitude %.3f%n",input,output,target,b/12000.);
            assert b/12000.>.1 && Double.isFinite(output) && Math.abs(output-target)<1.0;
        }
    }
    public static void main(String[] args)throws Exception {
        process(446,659);
        process(214,337,444);
        process(259,390);
        process(220,440,660);
    }
}
