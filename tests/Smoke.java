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
    boolean testLink;
    @Override public void onCreate(Bundle params){super.onCreate(params);testLink="yes".equals(params.getString("link"));start();}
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
    void awaitJob() throws Exception {
        long end=SystemClock.elapsedRealtime()+120000;
        while(studio.busy && SystemClock.elapsedRealtime()<end)SystemClock.sleep(100);
        if(studio.busy)throw new IOException("Document job timed out");
    }

    // Supply a real scoped-storage URI at the standard picker callback.
    // Never touch external user documents. Remove only our own pending records.
    void documents(JSONObject p)throws Exception {
        if(android.os.Build.VERSION.SDK_INT<29) {progress("MediaStore test requires API 29+");return;}
        android.content.ContentResolver resolver=studio.getContentResolver();
        p.put("bpm",240).put("bars",1).put("to",1);
        p.getJSONArray("tracks").getJSONObject(0).put("low",4).put("force",.25).put("verb",.2);
        String[] types={"wav","loop","multi","stems","midi","pdf"};
        String[] codes={"RIFF","RIFF","RIFF","PK","MThd","%PDF"};
        for(int k=0;k<types.length;k++){
            android.content.ContentValues fields=new android.content.ContentValues();
            fields.put("_display_name","RHitSmoke-"+System.nanoTime()+".bin");
            fields.put("mime_type","application/octet-stream");
            fields.put("is_pending",1);
            android.net.Uri uri=resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,fields);
            if(uri==null)throw new IOException("Cannot create pending file");
            try {
                studio.pending=p;
                studio.format=types[k];
                runOnMainSync(()->studio.onActivityResult(3,-1,new Intent().setData(uri)));
                awaitJob();
                long bytes=0;
                try(DataInputStream in=new DataInputStream(resolver.openInputStream(uri))) {
                    byte[] magic=new byte[codes[k].length()];
                    in.readFully(magic);
                    if(!codes[k].equals(new String(magic,"US-ASCII")))throw new IOException(types[k]+" header");
                    bytes=magic.length;
                    byte[] buf=new byte[32768];int n;
                    while((n=in.read(buf))!=-1)bytes+=n;
                }
                if(bytes<40 || (k<2 && bytes!=192044) || (k==2 && bytes!=384068))
                    throw new IOException(types[k]+" size "+bytes);
                progress("Android "+types[k]+" export "+bytes);
                if(k==0) {
                    runOnMainSync(()->studio.onActivityResult(2,-1,new Intent().setData(uri)));
                    awaitJob();
                    for(int i=0;i<40 && !"true".equals(execute("track().frames===48000"));i++)SystemClock.sleep(100);
                    check("track().frames===48000");
                    check("act('lane:'+selected);!!document.querySelector('.clip')");
                    execute("act('clean')");
                    for(int i=0;i<100 && !"true".equals(execute("!busy"));i++)SystemClock.sleep(150);
                    check("track().name.includes('Clean') && track().frames===48000");
                    execute("act('lane:'+selected);act('split:4');act('reverse');act('renderSlices')");
                    for(int i=0;i<100 && !"true".equals(execute("!busy"));i++)SystemClock.sleep(150);
                    check("track().name.includes('ARA') && track().frames===48000");
                    check("load(p.id);track().name.includes('ARA')");
                    progress("Import, spectral cleaning, ARA2 UI and saved project reload pass");
                }
            } finally {resolver.delete(uri,null,null);}
        }
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            studio=(Studio)startActivitySync(new Intent(getTargetContext(),Studio.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            for(int i=0;i<80 && !execute("typeof act").equals("\"function\"");i++)SystemClock.sleep(1000);
            check("!!document.querySelector('.hero')");
            progress("Loaded WebView");
            if(testLink){
                try(AudioLink link=new AudioLink(()->{})){
                    link.start();link.capture(true);
                    short[] pcm=new short[1024];
                    for(int i=0;i<1024;i+=2)pcm[i]=9235;
                    boolean looped=false;
                    short[] input=new short[512];
                    for(int i=0;i<550 && !looped;i++) {
                        link.output(pcm,512);
                        int samples=link.read(input);
                        if(samples<0)break;
                        for(int k=0;k<samples;k++)if(Math.abs(input[k]-9235)<4)looped=true;
                    }
                    if(!looped)throw new IOException("USB loopback");
                    progress("USB JACK/Android loopback pass");
                }
            }
            NativeTest.verify();
            progress("Native plugin rack and ARA2 pass");
            check("act('demo');p.tracks.length===4");
            check("waitForJob(); busy");
            runOnMainSync(()->studio.onRequestPermissionsResult(1,new String[]{android.Manifest.permission.RECORD_AUDIO},
                new int[]{android.content.pm.PackageManager.PERMISSION_DENIED}));
            check("!busy && !state && p.tracks.length===4");
            for(int request:new int[]{2,3}) {
                check("waitForJob(); busy");
                runOnMainSync(()->studio.onActivityResult(request,0,null));
                check("!busy && !state && p.tracks.length===4");
            }
            progress("Permission denial and picker cancellation callbacks pass");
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
            documents(p);
            result.putString("stream","RHIT PASS\n");finish(-1,result);
        } catch(Throwable e) {
            result.putString("stream","FAIL "+android.util.Log.getStackTraceString(e));finish(0,result);
        }
    }
}
