package p.rhit;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import org.json.*;

/** Block timing is diagnostic. The cloud JVM does not model Android scheduling. */
public final class LoadTest {
    private interface IO { void run() throws Exception; }
    private static void rejects(IO input) throws Exception {
        try { input.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected invalid input to be rejected");
    }

    public static void main(String[] args) throws Exception {
        File root=EngineTest.dir;
        File rejected=new File(root,"rejected.pcm");
        byte[] truncated=Arrays.copyOf(Files.readAllBytes(new File(root,"demo.wav").toPath()),70);
        try {
            rejects(()->Take.importWav(new ByteArrayInputStream(new byte[20]),rejected));
            rejects(()->Take.importWav(new ByteArrayInputStream(truncated),rejected));
            rejects(()->FilesOut.header(new ByteArrayOutputStream(),1L<<31,2));
            JSONObject invalid=new JSONObject(Files.readString(new File(root,"demo.json").toPath()));
            invalid.put("from",3).put("to",2);
            rejects(()->new Engine(invalid,root,false,false).close());
        } finally { Files.deleteIfExists(rejected.toPath()); }
        System.out.println("Invalid and truncated WAV, oversized export and reversed loop rejected");

        JSONObject p=new JSONObject(Files.readString(new File(root,"demo.json").toPath()));
        JSONArray tracks=p.getJSONArray("tracks");
        short[] mix=new short[Engine.BLOCK*2];
        for (int count:new int[]{4,16,32,64}) {
            while(tracks.length()<count) {
                int index=tracks.length();
                JSONObject take=new JSONObject().put("kind","mic").put("file","import.pcm")
                    .put("end",10).put("gain",.05).put("pan",index%2==0?-.5:.5)
                    .put("group",1+index%2).put("send",.12).put("room",.07)
                    .put("fx",tracks.getJSONObject(0).getJSONArray("fx")).put("notes",new JSONArray())
                    .put("auto",new JSONObject().put("gain",new JSONArray("[0.01,0.07,0.02]")));
                tracks.put(take);
            }
            try(Engine e=new Engine(p,root,false,false)) {
                long[] ns=new long[(int)((e.duration+Engine.BLOCK-1)/Engine.BLOCK)];
                int block=0;
                long start=System.nanoTime();
                while(e.frame<e.duration) {
                    int n=(int)Math.min(Engine.BLOCK,e.duration-e.frame);
                    long t=System.nanoTime();
                    e.render(mix,n);
                    ns[block++]=System.nanoTime()-t;
                    for(int i=0;i<n*2;i++)assert Math.abs((int)mix[i])<=30802;
                }
                double elapsed=(System.nanoTime()-start)/1e9;
                assert block==ns.length && e.frame==480000 && e.peak>0 && Double.isFinite(e.peak);
                Arrays.sort(ns);
                System.out.printf(Locale.ROOT,"%2d tracks · 10 s rendered in %.3f s · p99 %.2f ms · worst %.2f ms%n",
                    count,elapsed,ns[(int)(.99*block)]/1e6,ns[block-1]/1e6);
            }
        }
    }
}
