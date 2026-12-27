package p.rhit;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Twenty different PCM sources, four virtual instruments, real native processors. */
public final class MixTest {
    static void incomingTone(double hz) {
        int sr=Dsp.SR;
        Dsp.Tune tune=new Dsp.Tune(4095);
        double[] output=new double[sr/8];
        for(int i=0;i<2*sr;i++) {
            double x=tune.tick(.4*Math.sin(i*Dsp.TAU*hz/sr),1);
            if(i>=sr && i%8==0)output[(i-sr)/8]=x;
        }
        double target=440*Math.pow(2,Math.rint(12*Math.log(hz/440)/Math.log(2))/12);
        double strongest=0,frequency=0;
        for(double f=target-14;f<=target+14;f+=.1){
            double re=0,im=0;
            for(int i=0;i<output.length;i++){
                double phase=Dsp.TAU*f*i/output.length;
                re+=Math.cos(phase)*output[i];im+=Math.sin(phase)*output[i];
            }
            double amplitude=2*Math.hypot(re,im)/output.length;
            if(amplitude>strongest){strongest=amplitude;frequency=f;}
        }
        System.out.printf(Locale.ROOT,"%.1f Hz input, target %.2f Hz, strongest %.2f Hz, amplitude %.3f%n",hz,target,frequency,strongest);
        assert Math.abs(frequency-target)<.35 && Math.abs(frequency-target)<Math.abs(hz-target) && strongest>.36;
    }
    public static void main(String[] args)throws Exception {
        for(double hz:new double[]{112,216,224,266,436,446,450,655,873})incomingTone(hz);
        JSONObject p=new JSONObject(Files.readString(Paths.get("build/tests/demo.json")));
        JSONArray tracks=p.getJSONArray("tracks");
        Path root=Files.createTempDirectory("rhitmix");
        List<Path> files=new ArrayList<>();
        try {
            for(int i=0;i<20;i++) {
                Path path=root.resolve("tone"+i+".pcm");
                files.add(path);
                try(OutputStream out=new BufferedOutputStream(Files.newOutputStream(path))){
                    for(int j=0;j<480000;j++) {
                        int sample=(int)(4300*Math.sin((180.25+13.18*i)*j*Dsp.TAU/Dsp.SR));
                        out.write(sample&255);out.write((sample>>>8)&255);
                    }
                }
                JSONObject t=new JSONObject(tracks.getJSONObject(0).toString());
                t.put("file",path.getFileName().toString()).put("kind","mic").put("notes",new JSONArray());
                t.put("end",10).put("gain",.25).put("pan",i/10.-1).put("comp",.2).put("cut",.6).put("gate",.2);
                t.put("drive",.25).put("send",.12).put("room",.18).put("group",1+i%2);
                if(i<2)t.put("tune",.65);
                if(i<4)t.put("low",3).put("force",.25).put("verb",.12);
                JSONArray curve=new JSONArray();
                for(int j=0;j<17;j++)curve.put((1+Math.cos((i+j)/4.))*.24);
                t.getJSONObject("auto").put("gain",curve).put("room",curve);
                tracks.put(t);
            }
            short[] mix=new short[Engine.BLOCK*2];
            for(int run=0;run<3;run++)try(Engine e=new Engine(p,root.toFile(),false,false)){
                long[] ns=new long[(int)((e.duration+Engine.BLOCK-1)/Engine.BLOCK)];
                int i=0,late=0;double sum=0;
                long start=System.nanoTime();
                while(e.frame<e.duration){
                    int n=(int)Math.min(e.duration-e.frame,Engine.BLOCK);
                    long t=System.nanoTime();e.render(mix,n);
                    long elapsed=System.nanoTime()-t;
                    ns[i++]=elapsed;
                    if(elapsed>1e9*n/Dsp.SR)late++;
                    for(int j=0;j<n*2;j++){
                        assert Math.abs((int)mix[j])<=30802;
                        sum+=(double)mix[j]*mix[j];
                    }
                }
                double seconds=(System.nanoTime()-start)/1e9;
                Arrays.sort(ns);
                assert e.frame==480000 && sum>1e10 && Double.isFinite(e.peak) && e.peak>0;
                System.out.printf(Locale.ROOT,"24 tracks: 10 s in %.3f s, p99 %.2f ms, worst %.2f ms, %d/%d over block duration%n",
                    seconds,ns[(int)(i*.99)]/1e6,ns[i-1]/1e6,late,i);
            }
            LiveMixTest.load(p,root.toFile());
        } finally {
            for(Path file:files)Files.deleteIfExists(file);
            Files.deleteIfExists(root);
        }
    }
}
