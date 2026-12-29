package p.rhit;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;

public final class SessionTest {
    // Repack a complete ZIP with one missing or shortened project entry. This
    // tests the project's own completeness checks separately from ZIP decoding.
    static byte[] partial(byte[] source,String name,int missing) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        boolean changed=false;
        try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(source));
            ZipOutputStream out=new ZipOutputStream(bytes)){
            for(ZipEntry entry;(entry=in.getNextEntry())!=null;){
                byte[] data=in.readAllBytes();
                if(entry.getName().equals(name)){
                    changed=true;
                    if(missing==0)continue;
                    data=Arrays.copyOf(data,data.length-missing);
                }
                out.putNextEntry(new ZipEntry(entry.getName()));
                out.write(data);
                out.closeEntry();
            }
        }
        if(!changed)throw new AssertionError("Missing test fixture "+name);
        return bytes.toByteArray();
    }

    static void failedImports(File root,byte[] archive,Path original) throws Exception {
        Set<String> files=new HashSet<>(Arrays.asList(root.list()));
        byte[] pcm=Files.readAllBytes(original);
        List<byte[]> broken=Arrays.asList(
            Arrays.copyOf(archive,16), Arrays.copyOf(archive,archive.length/2),
            partial(archive,"RHit/0.pcm",0),partial(archive,"RHit/0.pcm",1),
            partial(archive,"RHit/0.pcm",2),partial(archive,"RHit/complete",0));
        for(byte[] data:broken){
            try {
                SessionFile.read(root,new ByteArrayInputStream(data),session->{
                    throw new AssertionError("Incomplete project reached the save callback");
                });
                throw new AssertionError("Incomplete project accepted");
            } catch(IOException expected) {
                assert files.equals(new HashSet<>(Arrays.asList(root.list())));
                assert Arrays.equals(pcm,Files.readAllBytes(original));
            }
        }
        IOException full=new IOException("disk full");
        try {
            SessionFile.read(root,new ByteArrayInputStream(archive),session->{throw full;});
            throw new AssertionError("Save failure ignored");
        } catch(IOException failure) {
            assert failure==full : "Expected a failure at the save callback";
            assert files.equals(new HashSet<>(Arrays.asList(root.list())));
            assert Arrays.equals(pcm,Files.readAllBytes(original));
        }
        System.out.println("Restore integrity: "+broken.size()+" incomplete archives rejected before save, failed commit cleaned up, original PCM unchanged");
    }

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
        failedImports(root,archive,Engine.audio(root,mic.getString("file")).toPath());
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
