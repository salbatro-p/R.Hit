package p.rhit;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

public class Smoke extends Instrumentation {
    Studio studio;
    @Override public void onCreate(Bundle params){super.onCreate(params);start();}
    String execute(String command) throws Exception {
        ArrayBlockingQueue<String> response=new ArrayBlockingQueue<>(1);
        runOnMainSync(()->studio.web.evaluateJavascript(command,response::add));
        String value=response.poll(60,TimeUnit.SECONDS);
        if(value==null) throw new IOException("Timeout: "+command);
        return value;
    }
    void check(String expression) throws Exception {
        if(!"true".equals(execute(expression)))throw new IOException(expression);
    }
    void progress(String message){
        Bundle b=new Bundle(); b.putString("stream",message+"\n"); sendStatus(0,b);
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            studio=(Studio)startActivitySync(new Intent(getTargetContext(),Studio.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            for(int i=0;i<80 && !execute("typeof act").equals("\"function\"");i++)SystemClock.sleep(1000);
            check("!!document.querySelector('.hero')");
            progress("Loaded WebView");
            check("act('demo');p.tracks.length===4");
            check("act('lane:0');act('step:62:1');rev===2");
            check("act('undo');rev===1");
            check("act('redo');rev===2");
            check("act('tab:2');act('automation');!!document.querySelector('#curve')");
            check("closeSheet();act('tab:3');!!document.querySelector('#spectrum')");
            JSONObject p=new JSONObject(execute("p"));
            ByteArrayOutputStream pdf=new ByteArrayOutputStream();
            Score.print(p,pdf);
            if(!pdf.toString("ISO-8859-1").startsWith("%PDF-"))throw new IOException("PDF");
            progress("Editing, history and PDF ok");
            check("act('tab:0');play();state==='play'");
            for(int i=0;i<100 && studio.position==0;i++)SystemClock.sleep(250);
            if(studio.position==0)throw new IOException("No playback");
            execute("halt()");
            while(studio.playing)SystemClock.sleep(250);
            progress("AudioTrack ok");
            if(studio.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED) {
                execute("act('record')");
                for(int i=0;i<140 && !"true".equals(execute("state==='record' && sec>0"));i++)SystemClock.sleep(350);
                check("state==='record'");
                execute("act('record')");
                for(int i=0;i<140 && !"true".equals(execute("!busy && !state"));i++)SystemClock.sleep(350);
                check("!!track().file && track().frames>0");
                progress("AudioRecord captured frames="+execute("track().frames"));
            } else progress("AudioRecord skipped: grant mic on test emulator");
            File file=studio.fresh();
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file))) {
                for(int i=0;i<48000;i++) FilesOut.le(out,(int)(12000*Math.sin(i*Math.PI*446/24000)+11000*Math.sin(i*Math.PI*659/24000)),2);
            }
            JSONObject clip=Take.describe(file);
            try(InputStream in=studio.getAssets().open("nmp.tflite")) {
                File tuned=studio.fresh();
                JSONArray notes=new Poly().process(in,file,tuned,clip,96);
                if(tuned.length()!=file.length() || notes.length()<2)throw new IOException("Basic Pitch: "+notes);
                progress("AI notes "+notes+" corrected bytes="+tuned.length());
                tuned.delete();
            }
            file.delete();
            result.putString("stream","RHIT PASS\n");finish(-1,result);
        } catch(Throwable e) {
            result.putString("stream","FAIL "+android.util.Log.getStackTraceString(e));finish(0,result);
        }
    }
}
