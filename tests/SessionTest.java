package p.rhit;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

public final class SessionTest {
    public static void main(String[] args) throws Exception {
        File root=EngineTest.dir;
        JSONObject p=new JSONObject(Files.readString(new File(root,"demo.json").toPath()));
        JSONArray tracks=p.getJSONArray("tracks");
        JSONObject mic=new JSONObject(tracks.getJSONObject(0).toString());
        JSONObject info=Take.describe(new File(root,"import.pcm"));
        mic.put("kind","mic").put("name","صوت").put("notes",new JSONArray());
        for(String key:info.keySet())mic.put(key,info.get(key));
        mic.put("trim",.2).put("end",.9).put("at",1.25);
        OverdubClock clock=new OverdubClock();
        clock.observe(8192,8000,48000);
        clock.observe(16384,16000,48000);
        clock.observe(24576,30000,48000);
        clock.annotate(mic,0);
        assert clock.warning();
        mic.put("desktopBlocks",800).put("desktopMissing",3).put("desktopPeak",256).put("desktopFirstGap",131072);
        JSONArray points=new JSONArray();
        for(int i=0;i<17;i++)points.put(i/16.);
        mic.getJSONObject("auto").put("room",points);
        tracks.put(mic).put(new JSONObject(mic.toString()).put("at",2.25));
        p.getJSONObject("lyrics").put("0","صوت تجريبي");
        byte[] expected=EngineTest.export(p,"wav");
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        SessionFile.write(root,p,data);
        byte[] archive=data.toByteArray();
        int count=root.list().length;
        for(int i=0;i<2;i++) {
            byte[] broken=i==0?Arrays.copyOf(archive,archive.length/2):archive;
            try {
                SessionFile.read(root,new ByteArrayInputStream(broken),session->{throw new IOException("disk full");});
                throw new AssertionError("Expected restore failure");
            }catch(IOException e){ if(i==1)assert e.getMessage().equals("disk full"); }
            assert count==root.list().length;
        }
        JSONObject source=SessionFile.read(root,new ByteArrayInputStream(archive),copy->{
            assert !copy.getString("id").equals(p.getString("id"));
            assert copy.getJSONObject("lyrics").getString("0").equals("صوت تجريبي");
        });
        JSONArray restored=source.getJSONArray("tracks");
        String name=restored.getJSONObject(4).getString("file");
        assert name.equals(restored.getJSONObject(5).getString("file"));
        assert !name.equals(mic.getString("file"));
        for(int i:new int[]{4,5}){
            JSONObject clip=restored.getJSONObject(i);
            assert clip.getLong("desktopMissing")==3&&clip.getLong("desktopFirstGap")==131072;
            assert clip.getBoolean("checkTiming")&&clip.getInt("timingChecks")==3;
            assert clip.getLong("timingRange")==clock.spread()&&clip.getInt("backingUnderruns")==0;
            assert clip.getDouble("trim")==.2&&clip.getDouble("at")==1.25+i-4;
        }
        assert root.list().length==count+1;
        assert Arrays.equals(expected,EngineTest.export(source,"wav"));
        assert Engine.audio(root,name).delete();
        System.out.println("Project ZIP round-trip: identical mix, shared takes, trim and timing warnings, Arabic lyrics and failure cleanup pass");
    }
}
