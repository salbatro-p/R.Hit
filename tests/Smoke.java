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
    boolean testLink,testRecovery,offline;
    @Override public void onCreate(Bundle params){super.onCreate(params);
        testRecovery="yes".equals(params.getString("recovery"));
        offline="yes".equals(params.getString("offline"));
        testLink="yes".equals(params.getString("link"));start();}
    // A renderer can discard a callback sent while the initial blank page
    // navigates. Probe readiness again without ever replaying an edit.
    void awaitStudio() throws Exception {
        long started=SystemClock.elapsedRealtime();
        long deadline=started+240000;
        int[] percentage={0};
        String last="No callback";
        while(SystemClock.elapsedRealtime()<deadline) {
            ArrayBlockingQueue<String> response=new ArrayBlockingQueue<>(1);
            runOnMainSync(()->{
                if(studio.web==null){percentage[0]=-1;return;}
                percentage[0]=studio.web.getProgress();
                if(percentage[0]>=100)
                    studio.web.evaluateJavascript("typeof act==='function' && !!document.querySelector('.hero')",response::offer);
            });
            if(percentage[0]<0)throw new IOException("Editor unavailable, native recorder active");
            if(percentage[0]<100){SystemClock.sleep(500);continue;}
            String answer=response.poll(5,TimeUnit.SECONDS);
            if("true".equals(answer)){
                progress("Loaded WebView after "+(SystemClock.elapsedRealtime()-started)+" ms from Activity start");
                return;
            }
            if(answer!=null)last=answer;
            SystemClock.sleep(500);
        }
        throw new IOException("Studio not ready, page progress "+percentage[0]+"%, last result "+last);
    }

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

    // Measure the strongest frequency in each test band on actual corrected PCM.
    // Three-bin interpolation on a zero-padded Hann-windowed spectrum.
    static double[] measuredTones(File pcm)throws IOException {
        double[] real=new double[65536],imag=new double[65536];
        byte[] buffer=new byte[96000];
        try(DataInputStream in=new DataInputStream(new FileInputStream(pcm))){in.readFully(buffer);}
        for(int i=0;i<48000;i++) {
            int sample=(buffer[2*i]&255)|(buffer[2*i+1]<<8);
            real[i]=sample*(.5-.5*Math.cos(i*2*Math.PI/48000));
        }
        Spectrum.fft(real,imag,false);
        double[] hz=new double[2];
        for(int i=0;i<2;i++) {
            int best=0;
            int center=i==0?440:659;
            for(int k=(center-20)*65536/48000;k<(center+20)*65536/48000;k++){
                real[k]=Math.hypot(real[k],imag[k]);
                if(best==0||real[k]>real[best])best=k;
            }
            if(real[best]<12000*1000)throw new IOException("Missing corrected tone in band "+center);
            double x=real[best-1],y=real[best],z=real[best+1];
            hz[i]=(best+.5*(x-z)/(x-2*y+z))*48000/65536.;
        }
        return hz;
    }

    void awaitPlayback(boolean prepared)throws Exception {
        long end=SystemClock.elapsedRealtime()+300000;
        while(studio.playing && SystemClock.elapsedRealtime()<end)SystemClock.sleep(200);
        if(studio.playing)throw new IOException("Playback timed out");
        for(int i=0;i<40 && !"true".equals(execute("!state"));i++)SystemClock.sleep(250);
        check("!state && !busy");
        progress((prepared?"Prepared":"Live")+" (tracks, underruns, buffer, slowest ns, prepared) "+
            execute("Native.audioStats()")+" frames="+studio.position);
        if(studio.lastPrepared!=prepared || studio.position<480000 || studio.slowestBlockNs<=0)
            throw new IOException("Incomplete playback");
    }

    // Supply a real scoped-storage URI at the standard picker callback.
    // Never touch external user documents. Remove only our own pending records.
    void documents(JSONObject p)throws Exception {
        if(android.os.Build.VERSION.SDK_INT<29) {progress("MediaStore test requires API 29+");return;}
        android.content.ContentResolver resolver=studio.getContentResolver();
        p.put("bpm",240).put("bars",1).put("to",1);
        p.getJSONArray("tracks").getJSONObject(0).put("low",4).put("force",.25).put("verb",.2);
        String[] types={"wav","loop","multi","stems","midi","pdf","project"};
        String[] codes={"RIFF","RIFF","RIFF","PK","MThd","%PDF","PK"};
        for(int k=0;k<types.length;k++){
            android.content.ContentValues fields=new android.content.ContentValues();
            fields.put("_display_name","RHitSmoke-"+System.nanoTime()+".bin");
            fields.put("mime_type","application/octet-stream");
            fields.put("is_pending",1);
            android.net.Uri uri=resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,fields);
            if(uri==null)throw new IOException("Cannot create pending file");
            try {
                if(types[k].equals("project")) {
                    JSONObject mic=new JSONObject(execute("track()"));
                    mic.put("at",0).put("trim",.02).put("end",.97);
                    p.getJSONArray("tracks").put(mic).put(new JSONObject(mic.toString()).put("at",.03));
                    p.getJSONObject("lyrics").put("0","كلمات");
                }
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
                if(types[k].equals("project")) {
                    execute("window.beforeRestore=p.id;waitForJob()");
                    runOnMainSync(()->studio.onActivityResult(4,-1,new Intent().setData(uri)));
                    awaitJob();
                    for(int i=0;i<80 && !"true".equals(execute("p.id!==beforeRestore"));i++)SystemClock.sleep(200);
                    check("p.id!==beforeRestore && rev===1 && p.tracks.length===6 && p.lyrics[0]==='كلمات'");
                    check("p.tracks[4].file===p.tracks[5].file && p.tracks[4].trim===.02 && p.tracks[4].frames===48000");
                    check("p.tracks[0].force===.25 && p.tracks[0].low===4");
                    progress("Project archive, reused takes and fresh SQLite identity pass");
                    execute("act('tab:3');act('loudness')");
                    awaitJob();
                    for(int i=0;i<60 && !"true".equals(execute("modal==='loudness'"));i++)SystemClock.sleep(200);
                    check("modal==='loudness' && Number.isFinite(lastMeasure.peak) && lastMeasure.lufs>-70");
                    progress("Android mastering "+execute("lastMeasure"));
                    check("act('target:-16');document.querySelector('[data-a^=gainMatch]').click();rev===2 && !modal");
                    check("act('undo');rev===1 && p.tracks.length===6");
                }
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
                    check("act('cutClip');act('applyCut');track().trim>0 && track().at>0");
                    check("act('undo');track().trim===0 && track().frames===48000");
                    progress("Import, spectral cleaning, ARA2 UI, clip split and saved project reload pass");
                }
            } finally {resolver.delete(uri,null,null);}
        }
    }
    void nativeRecorder()throws Exception {
        long deadline=SystemClock.elapsedRealtime()+240000;
        while(studio.quick==null && SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(200);
        QuickRecorder ui=studio.quick;
        if(ui==null)throw new IOException("Native recorder not reached");
        if(testRecovery&&!studio.getPreferences(0).getBoolean("rendererFailed",false))
            throw new IOException("No renderer failure recorded");
        if(studio.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
            if(testRecovery||offline)throw new IOException("Grant test microphone access");
            progress("Quick recording skipped, permission missing");return;
        }
        JSONObject previous=ui.project;
        runOnMainSync(()->ui.record.performClick());
        deadline=SystemClock.elapsedRealtime()+60000;
        while((!studio.recording||studio.position<9600)&&SystemClock.elapsedRealtime()<deadline)
            SystemClock.sleep(100);
        if(!studio.recording||studio.position<9600)throw new IOException("No samples captured");
        runOnMainSync(()->ui.record.performClick());
        deadline=SystemClock.elapsedRealtime()+90000;
        while(ui.project==previous && SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(150);
        if(ui.project==previous)throw new IOException("Native take not saved");
        String id=ui.project.getString("id");
        JSONObject doc=new JSONObject(studio.library.load(id,0)).getJSONObject("p");
        JSONObject take=doc.getJSONArray("tracks").getJSONObject(0);
        long frames=take.getLong("frames");
        if(frames<9600||Engine.audio(studio.getFilesDir(),take.getString("file")).length()!=2*frames)
            throw new IOException("Native microphone file");
        progress("Quick recorder AudioRecord + SQLite pass, frames="+frames);
        runOnMainSync(()->ui.listen.performClick());
        deadline=SystemClock.elapsedRealtime()+180000;
        while(studio.playing&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(250);
        if(studio.playing||!studio.lastPrepared||studio.position<frames)
            throw new IOException("Native preview completed "+studio.position+" of "+frames+" frames");
        progress("Quick recorder playback pass, frames="+studio.position);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        FilesOut.export(doc,studio.getFilesDir(),"wav",out);
        if(out.size()<frames*4+44)throw new IOException("Short WAV");
        int bytes=out.size();out.reset();
        SessionFile.write(studio.getFilesDir(),doc,out);
        if(out.size()<256)throw new IOException("Short archive");
        progress("Quick recorder session WAV bytes="+bytes+" and ZIP bytes="+out.size());
    }

    void offlineEditor()throws Exception {
        boolean[] blocked={false};
        runOnMainSync(()->blocked[0]=studio.web.getSettings().getBlockNetworkLoads());
        if(!blocked[0])throw new IOException("WebView network loads enabled");
        execute("act('credits')");
        for(int i=0;i<100&&!"true".equals(execute("document.getElementById('license').textContent.includes('R.Hit')"));i++)
            SystemClock.sleep(200);
        check("document.getElementById('license').textContent.includes('R.Hit')");
        execute("closeSheet();act('lang');act('lang')");
        check("Array.from(document.querySelectorAll('script[src],link[href]')).every(e=>new URL(e.src||e.href).origin===location.origin)");
        progress("Network loads blocked, packaged editor, language switch and licenses pass");
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            studio=(Studio)startActivitySync(new Intent(getTargetContext(),Studio.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if(studio.checkSelfPermission(android.Manifest.permission.INTERNET)==0)
                throw new IOException("Unexpected INTERNET permission");
            if(testRecovery){
                nativeRecorder();
                result.putString("stream","RHIT RECOVERY PASS\n");finish(-1,result);return;
            }
            awaitStudio();
            offlineEditor();
            check("typeof act==='function' && !!document.querySelector('.hero')");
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
            for(int request:new int[]{2,3,4}) {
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
            awaitPlayback(false);
            check("act('tab:3');act('review');state==='prepare'");
            awaitPlayback(true);
            check("act('tab:0');!state");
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
                double[] hz=measuredTones(tuned);
                progress("Correction spectrum (446, 659 Hz input) "+java.util.Arrays.toString(hz));
                boolean a4=false,e5=false;
                for(int i=0;i<notes.length();i++) {
                    int midi=notes.getJSONArray(i).getInt(1);
                    a4 |= midi==69;e5 |= midi==76;
                }
                if(!a4||!e5||!Double.isFinite(hz[0])||!Double.isFinite(hz[1])
                    || Math.abs(hz[0]-440)>1 || Math.abs(hz[1]-659.255)>1)
                    throw new IOException("Check pitch correction quality");
                tuned.delete();
            }
            file.delete();
            documents(p);
            runOnMainSync(()->studio.openRecorder(false));
            nativeRecorder();
            result.putString("stream","RHIT PASS\n");finish(-1,result);
        } catch(Throwable e) {
            result.putString("stream","FAIL "+android.util.Log.getStackTraceString(e));finish(0,result);
        }
    }
}
