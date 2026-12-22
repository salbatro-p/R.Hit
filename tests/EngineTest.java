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
        Dsp.Tune tune=new Dsp.Tune(4095);
        assert Math.abs(tune.correction(449)*449-440)<.0001;
        for(int i=0;i<48000;i++)tune.tick(.5*Math.sin(i*446*Dsp.TAU/48000),1);
        assert Math.abs(tune.frequency-446)<1 : tune.frequency;
        Gate gate=new Gate();
        assert gate.tick(.0001,.01)==0;
        for(int i=0;i<2000;i++)gate.tick(.6,.01);
        assert gate.tick(.6,.01)==1;
        for(int i=0;i<96000;i++)gate.tick(0,.01);
        assert gate.tick(0,.01)==0;
        System.out.println("DSP pan / fades / gate / mono pitch pass");
        byte[] mix=export(p,"wav");
        wav(mix,2,480000);
        assert Arrays.equals(mix,export(p,"wav"));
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
        long start=System.nanoTime();
        for(int i=0;i<3;i++)export(p,"wav");
        System.out.printf("Automation pass. Host: 30s audio rendered in %.3fs.%n",(System.nanoTime()-start)/1e9);
    }
}
