package p.rhit;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.sound.midi.MidiSystem;
import javax.sound.sampled.AudioSystem;

public class EngineTest {
    static final File dir=new File("build/tests");
    static byte[] export(JSONObject p,String mode) throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        FilesOut.export(p,dir,mode,bytes);
        return bytes.toByteArray();
    }
    static void wav(byte[] bytes,int channels,long frames) throws Exception {
        try(javax.sound.sampled.AudioInputStream wav=AudioSystem.getAudioInputStream(new ByteArrayInputStream(bytes))) {
            assert wav.getFormat().getSampleRate()==48000;
            assert wav.getFormat().getChannels()==channels;
            assert wav.getFrameLength()==frames;
        }
    }
    public static void main(String[] args) throws Exception {
        JSONObject p=new JSONObject(Files.readString(dir.toPath().resolve("demo.json")));
        assert Math.abs(Dsp.pan(.5)-.707946)<.00001;
        assert Dsp.pan(1)==1 && Dsp.pan(0)==0;
        for(int i=0;i<4;i++) {
            assert Math.abs(Dsp.fade(0,i))<1e-10 && Math.abs(Dsp.fade(1,i)-1)<1e-10;
        }
        assert Tonus.flexGain(2,10)==0 && Tonus.flexGain(10,10)==1;
        Tonus hard=new Tonus(0,0,0),smooth=new Tonus(50,0,1);
        hard.frame(9,40);smooth.frame(9,40);
        assert hard.tick()==40 && smooth.tick()<1;
        double initial=smooth.step;
        for(int i=0;i<48;i++)smooth.frame(9,40);
        assert smooth.step<initial;
        Dsp.Tune tune=new Dsp.Tune(4095);
        assert Math.abs(tune.correction(449)*449-440)<.0001;
        for(int i=0;i<48000;i++)tune.tick(.5*Math.sin(i*446*Dsp.TAU/48000),1);
        assert Math.abs(tune.frequency-446)<1 : tune.frequency;
        for(int hz:new int[]{440,16000}) {
            byte[] data=new byte[96000];
            for(int i=0;i<48000;i++) {
                int y=(int)(30000*Math.sin(i*Dsp.TAU*hz/48000));
                data[2*i]=(byte)y; data[i*2+1]=(byte)(y>>8);
            }
            float[][] converted=new float[22050][1];
            PitchInput.resample(data,converted);
            double power=0;
            for(int i=100;i<21950;i++)power+=converted[i][0]*converted[i][0]/21850;
            assert hz==440?power>.4:power<1e-7;
        }
        System.out.println("PitchNet passband and anti-alias tests pass");
        Gate gate=new Gate();
        assert gate.tick(.0001,.01)==0;
        for(int i=0;i<2000;i++)gate.tick(.6,.01);
        assert gate.tick(.6,.01)==1;
        for(int i=0;i<96000;i++)gate.tick(0,.01);
        assert gate.tick(0,.01)==0;
        System.out.println("DSP pan / fades / gate / mono pitch pass");
        Loudness meter=new Loudness();
        assert new Loudness().result().length()==0;
        short[] sine=new short[96000];
        for(int i=0;i<48000;i++)sine[i*2]=sine[i*2+1]=(short)Math.round(3276.8*Math.sin(i*Dsp.TAU/48));
        meter.accept(sine,48000);
        JSONObject tone=meter.result();
        assert Math.abs(tone.getDouble("lufs")+20)<.1 && Math.abs(tone.getDouble("peak")+20)<.01:tone;
        Loudness intersample=new Loudness();
        for(int i=0;i<48000;i++)sine[i*2]=sine[i*2+1]=(short)Math.round(29000*Math.sin(i*Math.PI/2+Math.PI/4));
        intersample.accept(sine,48000);
        assert intersample.result().getDouble("peak")>-1.2;
        System.out.println("Demo loudness and 4x peak: "+Loudness.measure(p,dir));
        byte[] mix=export(p,"wav");
        wav(mix,2,480000);
        assert Arrays.equals(mix,export(p,"wav"));
        try(Review review=new Review(p,dir,dir,false,()->true)){
            ByteArrayOutputStream rendered=new ByteArrayOutputStream();
            byte[] chunk=new byte[8192];
            int read;
            while((read=review.read(chunk))>0)rendered.write(chunk,0,read);
            assert Arrays.equals(rendered.toByteArray(),Arrays.copyOfRange(mix,44,mix.length));
            review.rewind();assert review.read(chunk)==chunk.length;
        }
        try {
            new Review(p,dir,dir,false,()->false).close();
            throw new AssertionError("Expected a cancelled render");
        } catch(InterruptedIOException expected){}
        System.out.println("Preview PCM matches export. Rewind and cancellation pass");
        int max=0;
        for(int i=44;i<mix.length;i+=2) max=Math.max(max,Math.abs((short)((mix[i]&255)|(mix[i+1]<<8))));
        assert max>5000 && max<=30802;
        Files.write(dir.toPath().resolve("demo.wav"),mix);
        p.put("from",1).put("to",3);
        wav(export(p,"loop"),2,240000);
        wav(export(p,"multi"),4,480000);
        ZipInputStream archive=new ZipInputStream(new ByteArrayInputStream(export(p,"stems")));
        int count=0;
        while(archive.getNextEntry()!=null) { wav(archive.readAllBytes(),1,480000);count++; }
        assert count==4;
        javax.sound.midi.Sequence midi=MidiSystem.getSequence(new ByteArrayInputStream(export(p,"midi")));
        assert midi.getTracks().length==5 && midi.getResolution()==480;
        assert midi.getTracks()[1].size()>55 && midi.getTickLength()>7400;
        System.out.println("Stereo / loop / 4-channel WAV / stems / MIDI pass, peak="+max);
        File take=new File(dir,"import.pcm");
        Take.importWav(new ByteArrayInputStream(mix),take);
        JSONObject clip=Take.describe(take).put("fx",new JSONArray()).put("name","Take").put("kind","mic").put("notes",new JSONArray());
        assert clip.getLong("frames")==480000;
        clip.put("trim",1).put("at",.13).put("end",2);
        JSONObject session=new JSONObject(p.toString()).put("tracks",new JSONArray().put(clip));
        byte[] result=export(session,"wav");
        assert result[44]==0;
        for(int i=44;i<result.length;i++)if(i<44+6240*4||i>=44+54240*4)assert result[i]==0;
        clip.put("mute",true);
        byte[] silence=export(session,"wav");
        assert !Arrays.equals(result,silence);
        for(int i=44;i<silence.length;i++)assert silence[i]==0;
        System.out.println("PCM import / trim / offset / mute pass");
        JSONObject t=p.getJSONArray("tracks").getJSONObject(0);
        t.put("auto",new JSONObject().put("gain",new JSONArray("[0,0.5,1]")));
        try(Engine e=new Engine(p,dir,false,false)){
            assert e.lanes[0].param(0,120000,1)==.25;
        }
        t.put("input_drive","gate").put("mix_drive",.35);
        try(Engine e=new Engine(p,dir,false,false)){
            assert e.lanes[0].inputs[3]==1 && e.lanes[0].blend[3]==.35;
        }
        File background=new File(dir,"hiss.pcm"),cleaned=new File(dir,"clean.pcm");
        Random random=new Random(2026);
        int length=48097;
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(background))) {
            for(int i=0;i<length;i++) {
                int sample=(int)(random.nextGaussian()*1100+(i<24000?0:8000*Math.sin(i*Dsp.TAU*440/48000)));
                FilesOut.le(out,sample,2);
            }
        }
        new Clean().process(background,cleaned,0,length,.9);
        assert cleaned.length()==length*2;
        double noisePower=0,signal=0;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(cleaned)))) {
            for(int i=0;i<length;i++){
                double sample=Short.reverseBytes(in.readShort());
                if(i>=14000&&i<22000)noisePower+=sample*sample/8000;
                if(i>=26000&&i<47000)signal+=sample*Math.sin(i*Dsp.TAU*440/48000)*2/21000;
            }
        }
        assert Math.sqrt(noisePower)<750 : noisePower;
        assert signal>7000 : signal;
        System.out.printf("Graph routing / denoise pass. Noise RMS %.1f, tone amplitude %.1f%n",Math.sqrt(noisePower),signal);
        long start=System.nanoTime();
        for(int i=0;i<3;i++)export(p,"wav");
        System.out.printf("Automation pass. Host: 30s audio rendered in %.3fs.%n",(System.nanoTime()-start)/1e9);
    }
}
