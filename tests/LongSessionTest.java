package p.rhit;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import org.json.*;

/** A stereo render exceeds the configured JVM heap. All paths must stream. */
public final class LongSessionTest {
    static final int SECONDS=300, SR=48000;
    static long compareRender(File root,JSONObject p)throws Exception {
        CRC32 digest=new CRC32();
        try(CheckedOutputStream out=new CheckedOutputStream(OutputStream.nullOutputStream(),digest)) {
            FilesOut.export(p,root,"wav",out);
        }
        return digest.getValue();
    }
    public static void main(String[] args)throws Exception {
        Path root=Files.createTempDirectory("rhit-long");
        try {
            File wave=root.resolve("reference.wav").toFile();
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(wave),65536)){
                FilesOut.header(out,SR*SECONDS,1);
                byte[] second=new byte[2*SR];
                for(int i=0;i<SR;i++) {
                    int sample=(int)(12500*Math.sin(2*Math.PI*446*i/SR));
                    second[i*2]=(byte)sample;second[i*2+1]=(byte)(sample>>8);
                }
                for(int i=0;i<SECONDS;i++){
                    second[0]=(byte)i;second[1]=(byte)(i/2);
                    out.write(second);
                }
            }
            File source=root.resolve("take.pcm").toFile();
            Take.importWav(new FileInputStream(wave),source);
            JSONObject info=Take.describe(source);
            assert info.getLong("frames")==SR*SECONDS && info.getJSONArray("peaks").length()==128;
            JSONObject p=new JSONObject(Files.readString(Paths.get("build/tests/demo.json")));
            JSONObject t=p.getJSONArray("tracks").getJSONObject(0);
            for(String k:info.keySet())t.put(k,info.get(k));
            t.put("kind","mic").put("name","صوت طويل").put("notes",new JSONArray());
            t.put("send",.23).put("room",.14).put("comp",.4);
            p.put("tracks",new JSONArray().put(t)).put("bars",120).put("from",1).put("to",119);
            long expected=compareRender(root.toFile(),p);
            try(Review preview=new Review(p,root.toFile(),root.toFile(),true,()->true)){
                assert preview.first==120000 && preview.frames==118L*120000;
                byte[] buffer=new byte[32768];long bytes=0;int n;
                while((n=preview.read(buffer))>0)bytes+=n;
                assert bytes==preview.frames*4;
            }
            File zip=root.resolve("project.zip").toFile();
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(zip))){
                SessionFile.write(root.toFile(),p,out);
            }
            assert source.delete();
            JSONObject restored=SessionFile.read(root.toFile(),new FileInputStream(zip),copy->{});
            assert compareRender(root.toFile(),restored)==expected;
            File mix=root.resolve("output.wav").toFile();
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(mix))){
                FilesOut.export(restored,root.toFile(),"wav",out);
            }
            assert mix.length()==4L*SECONDS*SR+44;
            try(RandomAccessFile samples=new RandomAccessFile(mix,"r")){
                byte[] block=new byte[4096];
                for(int i=0;i<SECONDS;i++){
                    samples.seek(44+4L*i*SR+4096);
                    samples.readFully(block);
                    boolean active=false;
                    for(byte b:block)active|=b!=0;
                    assert active:i;
                }
            }
            System.out.printf("5 min, %,d input frames, %,d stereo WAV bytes. Loop, archive restore and 300 signal checks passed.%n",
                info.getLong("frames"),mix.length());
        } finally {
            File[] files=root.toFile().listFiles();
            if(files!=null)for(File f:files)Files.deleteIfExists(f.toPath());
            Files.deleteIfExists(root);
        }
    }
}
