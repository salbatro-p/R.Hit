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
    boolean testLoss,testReopen,testLive,testOverdub,testLink,testRecovery,offline,testNative,testSwitch;
    @Override public void onCreate(Bundle params){super.onCreate(params);
        testLoss="yes".equals(params.getString("loss"));
        testReopen="yes".equals(params.getString("reopen"));
        testLive="yes".equals(params.getString("live"));
        testRecovery="yes".equals(params.getString("recovery"));
        testOverdub="yes".equals(params.getString("overdub"));
        testSwitch="yes".equals(params.getString("switch"));
        testNative="yes".equals(params.getString("native"));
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
            if(percentage[0]<0)throw new IOException(studio.nativeStudio==null?"WebView unavailable, quick recorder active":"WebView unavailable, Android editor active");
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
            execute("Native.audioStats()")+" frames="+studio.position+" static="+studio.lastStatic);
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

    // Rotate the installed app without replacing its WebView or reloading a project.
    void checkRotation() throws Exception {
        int[] initial={0};
        mainThread(()->initial[0]=studio.getRequestedOrientation());
        String project=execute("JSON.stringify([p.id,rev,ar()])");
        try {
            for(boolean wide:new boolean[]{true,false}){
                mainThread(()->studio.setRequestedOrientation(wide?
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE:
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
                String orientation=wide?"innerWidth>innerHeight":"innerHeight>innerWidth";
                long deadline=SystemClock.elapsedRealtime()+60000;
                while(!"true".equals(execute(orientation))&&SystemClock.elapsedRealtime()<deadline)
                    SystemClock.sleep(250);
                check(orientation);
                for(int i=0;i<2;i++){
                    check("(()=>{const controls=all('.transport button'),top=$('nav').getBoundingClientRect().top;"
                        +"return scrollY===0&&controls.length===5&&controls.every(el=>{"
                        +"const b=el.getBoundingClientRect(),label=el.getAttribute('aria-label');"
                        +"return label&&ar()===/[ا-ي]/.test(label)&&b.bottom<=top&&b.top>=0&&"
                        +"el.contains(document.elementFromPoint(b.left+b.width/2,b.top+b.height/2))})})()");
                    progress("Installed WebView transport "+execute("[innerWidth,innerHeight,document.documentElement.lang]"));
                    execute("act('lang')");
                }
                if(!project.equals(execute("JSON.stringify([p.id,rev,ar()])")))
                    throw new IOException("Project, revision or locale changed after rotation");
            }
        }finally{
            mainThread(()->studio.setRequestedOrientation(initial[0]));
        }
        progress("Android rotation, five transport buttons and both languages pass");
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
    interface Work {void run() throws Exception;}
    void mainThread(Work job)throws Exception{
        Exception[] failed={null};
        runOnMainSync(()->{try{job.run();}catch(Exception ex){failed[0]=ex;}});
        if(failed[0]!=null)throw failed[0];
    }
    void press(String key)throws Exception{
        mainThread(()->{
            android.view.View button=studio.nativeStudio.root.findViewWithTag(key);
            if(button==null||!button.performClick())throw new IOException("Missing action "+key);
        });
    }
    void settled()throws Exception{
        long end=SystemClock.elapsedRealtime()+240000;
        boolean[] done={false};
        do{
            mainThread(()->done[0]=!studio.nativeStudio.locked());
            if(done[0])return;
            SystemClock.sleep(180);
        }while(SystemClock.elapsedRealtime()<end);
        throw new IOException("Native editor did not return to idle");
    }
    void measureDelay()throws Exception{
        DelayProbe probe=new DelayProbe();
        short[] stereo=probe.stereo(),input=new short[DelayProbe.CAPTURE];
        for(int i=0;i<DelayProbe.PLAY;i++)input[i+3722]=(short)(stereo[2*i]/3);
        if(probe.measure(input)!=3722)throw new IOException("Device delay estimator");
        progress("Packaged detector recovered 3722 frames from a synthetic delayed signal");
        // Force a real preference change even if a previous test was interrupted.
        studio.new Bridge().setAdvance(41);
        int original=studio.new Bridge().advance(0);
        if(original!=41)throw new IOException("Delay control setup");
        String projects=studio.library.list();
        press("delay");
        DelayDialog d=studio.delayDialog;
        if(d==null||!d.dialog.isShowing())throw new IOException("Missing timing dialog");
        mainThread(()->{
            studio.onRequestPermissionsResult(DelayDialog.PERMISSION,new String[]{android.Manifest.permission.RECORD_AUDIO},
                new int[]{android.content.pm.PackageManager.PERMISSION_DENIED});
            if(studio.recording||d.running||d.status.length()==0)throw new IOException("Permission handling");
            d.test.performClick();
            if(!d.running)throw new IOException("Measurement did not start");
            d.test.performClick();
        });
        awaitJob();
        if(d.measured!=-1||studio.recording||studio.new Bridge().advance(0)!=original)
            throw new IOException("Cancellation changed the session");
        progress("Denied permission and cancellation preserved the delay setting");
        mainThread(()->d.test.performClick());
        awaitJob();
        progress("Virtual delay test input="+d.captured+" playhead="+d.played+" result="+d.measured);
        if(d.measured!=-1||d.captured<24000||d.played<24000||studio.new Bridge().advance(0)!=original||
           !projects.equals(studio.library.list())||!studio.journal.pending().isEmpty())
            throw new IOException("Unreliable calibration changed audio or setting");
        mainThread(()->{
            d.slider.setProgress(17);
            d.dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        });
        waitForIdleSync();
        if(studio.new Bridge().advance(0)!=17)throw new IOException("Delay not shared across editors");
        progress("Rejected inconsistent return. Manual 17 ms advance shared across editors");
    }
    void overdub()throws Exception{
        int before=studio.getPreferences(0).getInt(Studio.ADVANCE,-1);
        try{overdubCases();}finally{
            android.content.SharedPreferences.Editor prefs=studio.getPreferences(0).edit();
            if(before<0)prefs.remove(Studio.ADVANCE);else prefs.putInt(Studio.ADVANCE,before);
            // Instrumentation can exit before SharedPreferences.apply reaches disk.
            if(!prefs.commit()||studio.getPreferences(0).getInt(Studio.ADVANCE,-1)!=before)
                throw new IOException("Failed to restore original advance");
            progress("Original delay preference restored synchronously");
        }
    }
    void overdubCases()throws Exception{
        for(int bars:new int[]{1,13}){
            JSONObject p=Arrangement.create("Backing test "+bars).put("bars",bars).put("to",1)
                .put("loop",true).put("bpm",240).put("click",true);
            JSONObject keys=Arrangement.track("keys","Local instrument",null);
            keys.getJSONArray("notes").put(Arrangement.note(5,62,4,.7));
            p.getJSONArray("tracks").put(keys);
            String id=p.getString("id");
            studio.library.save(p.toString());
            mainThread(()->studio.openNative(false));
            if(!studio.nativeStudio.p.getString("id").equals(id))throw new IOException("Fixture load");
            press("backing");
            if(bars==1){
                measureDelay();
                mainThread(()->{
                    android.view.View record=studio.nativeStudio.root.findViewWithTag("record");
                    record.performClick();
                    if(!studio.preparingBacking)throw new IOException("No preparation");
                    record.performClick();
                });
                settled();
                if(studio.library.head(id)!=1||!studio.journal.pending().isEmpty()||studio.inputMeter.frames!=0)
                    throw new IOException("Cancelled preparation started a take");
                progress("Pre-roll cancellation left no audio, journal row or edit");
                press("record");
            }else{
                // Also cover a nonzero cursor independent of Android screen density.
                String request=new JSONObject(p.toString()).put("backing",true).put("prepareBacking",true)
                    .put("sec",.25).put("captureOffset",.03).toString();
                mainThread(()->studio.new Bridge().run("record",request));
            }
            long deadline=SystemClock.elapsedRealtime()+220000;
            long target=bars==1?72000:144000;
            while(studio.recording&&studio.inputMeter.frames<target&&SystemClock.elapsedRealtime()<deadline)
                SystemClock.sleep(100);
            if(!studio.recording||studio.inputMeter.frames<target)throw new IOException("No input during backing playback");
            press("record");settled();
            long expected=bars==1?48000:612000;
            progress("Backing frames="+studio.backingLength+" playhead="+studio.backingHead+
                " input="+studio.inputMeter.frames+" static="+studio.lastStatic+" underruns="+studio.underruns);
            if(!studio.lastPrepared||studio.backingLength!=expected||studio.backingHead<24000||
                (bars==13&&studio.lastStatic))throw new IOException("Backing head or length");
            if(studio.library.head(id)!=2||!studio.journal.pending().isEmpty())throw new IOException("Overdub commit");
            JSONObject doc=new JSONObject(studio.library.load(id,0)).getJSONObject("p");
            if(doc.getJSONArray("tracks").length()!=2)throw new IOException("Missing dry track");
            JSONObject take=doc.getJSONArray("tracks").getJSONObject(1);
            OverdubClock clock=studio.backingClock;
            if(clock==null||clock.count<3||take.getInt("timingChecks")!=clock.count||
                take.getLong("timingRange")!=clock.spread()||take.getBoolean("checkTiming")!=(clock.warning()||studio.underruns>0))
                throw new IOException("Active timing observations for "+bars+" bars, observed="
                    +(clock==null?"none":clock.count+"/"+clock.spread()+"/"+(clock.warning()||studio.underruns>0))
                    +", saved="+take.opt("timingChecks")+"/"+take.opt("timingRange")+"/"+take.opt("checkTiming"));
            progress("Active pairs="+clock.count+" lastOutput="+clock.output+" lastInput="+clock.input+
                " rangeFrames="+clock.spread()+" warning="+take.getBoolean("checkTiming"));
            if(take.getDouble("at")!=(bars==1?0:.25)||take.getDouble("trim")!=(bars==1?.017:.03))
                throw new IOException("Capture compensation");
            File f=Engine.audio(studio.getFilesDir(),take.getString("file"));
            JSONObject disk=Take.describe(f);
            if(disk.getLong("frames")!=studio.inputMeter.frames || disk.getInt("samplePeak")!=studio.inputMeter.peak ||
                disk.getLong("fullScale")!=studio.inputMeter.rails)throw new IOException("Saved input differs from capture");
            if(!(new JSONObject(studio.library.load(id,-1)).getJSONObject("p").getJSONArray("tracks").length()==1
                 &&new JSONObject(studio.library.load(id,1)).getJSONObject("p").getJSONArray("tracks").length()==2))
                throw new IOException("Undo or redo");
            progress("Separate microphone track, cursor placement, trim, measured peaks, undo and redo pass");
        }
    }
    void reportLive(String title)throws Exception{
        progress(title+" native="+studio.liveNative+" blocks="+studio.liveBlocks+" late="+studio.lateBlocks+
            " totalRenderNs="+studio.liveMixNs+" worstNs="+studio.slowestBlockNs+" queue="+studio.bufferFrames+
            " underruns="+studio.underruns+" swaps="+studio.liveSwaps+" position="+studio.position);
        progress("Live queue at play="+studio.livePrimedFrames+" frames");
        if(studio.livePrimedFrames<2*Engine.BLOCK||studio.livePrimedFrames>6*Engine.BLOCK||
                studio.livePrimedFrames%Engine.BLOCK!=0)throw new IOException("Unexpected startup queue");
        if(!studio.liveNative||studio.lastPrepared||studio.liveMixNs<=0||studio.liveBlocks==0)
            throw new IOException("Live path unavailable");
    }
    static String compareLive(JSONObject demo,File root)throws Exception{
        // Check PCM in the installed APK before testing its AudioTrack.
        short[] a=new short[1024],b=new short[1024];
        int delta=0;long level=0,javaNs=0,nativeNs=0;
        try(Engine ref=new Engine(demo,root,true,false);
            Engine live=new Engine(demo,root,true,false)){
            live.enableLive();
            if(!live.accelerated())throw new IOException("Missing native mixer");
            for(int k=0;k<96;k++){
                if(k==48)ref.frame=live.frame=170111;
                int count=k%10==0?83:512;
                long before=System.nanoTime();
                ref.render(a,count);
                long after=System.nanoTime();
                live.renderLive(b,count);
                nativeNs+=System.nanoTime()-after;javaNs+=after-before;
                for(int i=0;i<2*count;i++){delta=Math.max(delta,Math.abs(a[i]-b[i]));level+=Math.abs(b[i]);}
            }
            if(delta>1||level==0)throw new IOException("Live/reference mismatch");
        }
        return "96 Android blocks with click and seek, max PCM error="+delta+" referenceNs="+javaNs+" nativeNs="+nativeNs;
    }
    void livePlay()throws Exception{
        JSONObject demo;
        try(BufferedReader in=new BufferedReader(new InputStreamReader(studio.getAssets().open("demo-en.json"),"UTF-8"))){
            demo=new JSONObject(in.readLine());
        }
        demo.put("id","live-mix-test");
        progress(compareLive(demo,studio.getFilesDir()));
        Studio.Bridge bridge=studio.new Bridge();
        for(int pass=0;pass<2;pass++){
            boolean edit=pass==1;
            JSONObject doc=new JSONObject(demo.toString()).put("sec",edit?.5:0).put("adaptive",false);
            mainThread(()->bridge.run("play",doc.toString()));
            long end=SystemClock.elapsedRealtime()+180000;
            if(edit){
                while(studio.playing&&studio.position<60000&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(50);
                if(!studio.playing)throw new IOException("No live edit window");
                doc.getJSONArray("tracks").getJSONObject(0).put("mute",true);
                doc.put("master",.56);
                mainThread(()->bridge.run("edit",doc.toString()));
            }
            while(studio.playing&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(100);
            waitForIdleSync();
            reportLive(edit?"Playback with live edit":"Unedited demo");
            int blocks=edit?891:938;
            if(studio.playing||studio.position!=480000||studio.liveBlocks!=blocks||studio.liveSwaps!=pass)
                throw new IOException("Incomplete live rendering or edit");
        }
        boolean overloaded=studio.underruns>=3&&studio.lateBlocks*20L>=studio.liveBlocks;
        JSONObject cursor=new JSONObject(demo.toString()).put("sec",7.5).put("click",true).put("adaptive",true);
        mainThread(()->bridge.run("play",cursor.toString()));
        long until=SystemClock.elapsedRealtime()+120000;
        while(studio.playing&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(100);
        waitForIdleSync();
        progress("Adaptive cursor with click frames="+studio.position+" prepared="+studio.lastPrepared+
            " static="+studio.lastStatic+" queue="+studio.bufferFrames+" underruns="+studio.underruns);
        if(studio.playing||studio.position!=480000||(overloaded&&!studio.lastPrepared)||
                (studio.lastStatic&&studio.bufferFrames!=120000)||
                (!studio.lastPrepared&&studio.liveBlocks!=235))throw new IOException("Adaptive cursor range");
    }
    // Inject a known right-only signal through Studio's real meter path while idle.
    // Measure the native view pixels independently of the bridge's JSON.
    void stereoMeter()throws Exception{
        NativeStudio ui=studio.nativeStudio;
        long deadline=SystemClock.elapsedRealtime()+90000;
        boolean[] ready={false};
        do{
            mainThread(()->{
                SpectrumView v=ui.analyzer;
                if(v==null||v.getWidth()<100||v.getHeight()<32)return;
                v.requestRectangleOnScreen(new android.graphics.Rect(0,0,v.getWidth(),v.getHeight()),true);
                ready[0]=v.getLocalVisibleRect(new android.graphics.Rect());
            });
            if(!ready[0])SystemClock.sleep(200);
        }while(!ready[0]&&SystemClock.elapsedRealtime()<deadline);
        if(!ready[0])throw new IOException("Native spectrum is not visible");
        short[] pcm=new short[1024];
        for(int i=0;i<512;i++)pcm[i*2+1]=(short)Math.round(16384*Math.cos(i*Math.PI/8));
        mainThread(()->{
            if(ui.locked())throw new IOException("Busy meter test");
            studio.level=0;
            for(int k=0;k<8;k++)studio.meter(pcm,512,2);
            if(studio.level!=.5)throw new IOException("Right channel peak");
            ui.analyzer.refresh(studio.spectrum);
        });
        if(new JSONArray(ui.bridge.status(false)).getJSONArray(2).length()!=0)
            throw new IOException("Hidden spectrum was sent to WebView");
        JSONArray shown=new JSONArray(ui.bridge.status(true));
        if(shown.getDouble(1)!=50||shown.getJSONArray(2).getInt(13)!=92)
            throw new IOException("Bridge level or spectrum");
        boolean[] drawn={false};
        do{
            mainThread(()->{
                SpectrumView v=ui.analyzer;
                int w=v.getWidth(),h=v.getHeight();
                float margin=9*v.getResources().getDisplayMetrics().density;
                android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888);
                try{
                    android.graphics.Canvas c=new android.graphics.Canvas(bitmap);
                    v.draw(c);
                    int x=(int)(margin+(w-2*margin)*13.5/24),y=(int)(h*.43);
                    int quiet=(int)(margin+(w-2*margin)*1.5/24);
                    if(android.graphics.Color.green(bitmap.getPixel(quiet,y))>100)
                        throw new IOException("False low band");
                    if(android.graphics.Color.green(bitmap.getPixel(x,y))>100){
                        ui.analyzer.refresh(null);
                        v.draw(c);
                        if(android.graphics.Color.green(bitmap.getPixel(x,y))>100)
                            throw new IOException("Stale band after stop");
                        drawn[0]=true;
                    }
                }finally{bitmap.recycle();}
            });
            if(!drawn[0])SystemClock.sleep(150);
        }while(!drawn[0]&&SystemClock.elapsedRealtime()<deadline);
        if(!drawn[0])throw new IOException("Missing native right channel band");
        progress("Right-only 3 kHz fixture: 50% peak, 92% band, bridge visibility, native pixels and reset passed");
    }
    void androidEditor()throws Exception {
        long until=SystemClock.elapsedRealtime()+180000;
        while(studio.nativeStudio==null&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(200);
        NativeStudio edit=studio.nativeStudio;
        if(edit==null)throw new IOException("No Android editor");
        if(testRecovery&&!studio.getPreferences(0).getBoolean("rendererFailed",false))
            throw new IOException("No renderer failure recorded");
        StringBuilder text=new StringBuilder();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(studio.getAssets().open("demo-ar.json"),"UTF-8"))){
            text.append(in.readLine());
        }
        JSONObject doc=new JSONObject(text.toString());
        doc.put("id",java.util.UUID.randomUUID().toString()).put("bars",1).put("to",1).put("bpm",240);
        String id=doc.getString("id");
        studio.library.save(doc.toString());
        mainThread(()->{studio.openNative(testRecovery);});
        NativeStudio ui=studio.nativeStudio;
        if(!ui.p.getString("id").equals(id))throw new IOException("Lost project");
        progress("Android editor loaded Arabic project from SQLite");
        press("lane0");press("step-1-62");
        if(studio.library.head(id)!=2)throw new IOException("Step edit");
        press("undo");if(studio.library.head(id)!=1)throw new IOException("Undo");
        press("redo");if(studio.library.head(id)!=2)throw new IOException("Redo");
        press("tab2");press("mute");
        if(!ui.p.getJSONArray("tracks").getJSONObject(0).getBoolean("mute"))throw new IOException("Mixer mute");
        press("undo");
        press("tab0");
        progress("Native piano roll, persistent undo, redo, channel mute and navigation pass");
        NativeTest.verify();
        progress("Android LV2, CLAP, VST3 and ARA2 pass");
        press("play");settled();
        progress("Adaptive playback frames="+studio.position+" prepared="+studio.lastPrepared+" static="+studio.lastStatic+" underruns="+studio.underruns);
        if(studio.position<48000)throw new IOException("Short adaptive listen");
        press("record");
        until=SystemClock.elapsedRealtime()+50000;
        while((!studio.recording||studio.position<38400)&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(120);
        if(!studio.recording||studio.position<38400)throw new IOException("No input frames");
        press("record");settled();
        JSONObject take=ui.p.getJSONArray("tracks").getJSONObject(4);
        if(take.getLong("frames")<38400)throw new IOException("Short input");
        progress("Native take saved, frames="+take.getLong("frames"));
        press("lane4");press("clean");settled();
        if(ui.p.getJSONArray("tracks").length()!=6)throw new IOException("Cleanup");
        if(!ui.p.getJSONArray("tracks").getJSONObject(4).getBoolean("mute"))throw new IOException("Source lost");
        press("tab3");
        progress("Native denoise and original take retention pass");
        stereoMeter();
        doc=ui.p;
        for(String type:new String[]{"wav","loop","multi","stems","midi","pdf","project"}){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(type.equals("project"))SessionFile.write(studio.getFilesDir(),doc,out);
            else if(type.equals("pdf"))Score.print(doc,out);
            else FilesOut.export(doc,studio.getFilesDir(),type,out);
            if(out.size()<40)throw new IOException(type+" export missing");
            progress("Native project "+type+" bytes="+out.size());
            if(type.equals("project")){
                JSONObject restored=SessionFile.read(studio.getFilesDir(),new ByteArrayInputStream(out.toByteArray()),
                    value->studio.library.save(value.toString()));
                if(restored.getString("id").equals(id)||restored.getJSONArray("tracks").length()!=6)
                    throw new IOException("Round trip");
            }
        }
        press("review");settled();
        if(studio.position<48000||!studio.lastPrepared)throw new IOException("Short native preview");
        if(!studio.spectrum.copyTo(new int[DisplaySpectrum.BANDS]))
            throw new IOException("Prepared playback bypassed native spectrum");
        progress("Native prepared PCM reached the analyzer");
        progress("Native preview frames="+studio.position+" static="+studio.lastStatic+" underruns="+studio.underruns);
    }
    // Compare real input and the revision chain before and after the editor handoff.
    void reopenTake()throws Exception{
        JSONObject project=Arrangement.create("Saved take verification");
        String id=project.getString("id");
        project.getJSONObject("lyrics").put("0","تسجيل");
        studio.library.save(project.toString());
        mainThread(()->studio.openNative(false));
        if(!id.equals(studio.nativeStudio.p.getString("id")))throw new IOException("Wrong initial project");
        press("record");
        long end=SystemClock.elapsedRealtime()+90000;
        while((!studio.recording||studio.position<38400)&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(150);
        if(!studio.recording||studio.position<38400)throw new IOException("Missing audio input");
        press("record");settled();
        JSONObject clip=studio.nativeStudio.p.getJSONArray("tracks").getJSONObject(0);
        File take=Engine.audio(studio.getFilesDir(),clip.getString("file"));
        byte[] original=java.nio.file.Files.readAllBytes(take.toPath());
        if(original.length<76800||original.length!=clip.getLong("frames")*2||studio.library.head(id)!=2)
            throw new IOException("Invalid initial take");
        progress("Before opening WebView, saved "+original.length/2+" frames in revision 2");
        NativeStudio before=studio.nativeStudio;
        int starts=studio.webStarts;
        mainThread(studio::openEditor);
        if(studio.editorBlock!=EditorPolicy.Reason.NONE){
            if(studio.nativeStudio!=before||studio.web!=null||studio.webStarts!=starts)
                throw new IOException("Blocked handoff changed the active editor");
            mainThread(studio::openEditor);
            if(studio.nativeStudio!=before||studio.web!=null||studio.webStarts!=starts)
                throw new IOException("Repeated handoff started the incompatible renderer");
            progress("Blocked two handoffs before WebView construction: "+studio.editorBlock+", same editor and take");
        }
        JSONObject reopened;
        boolean ready=false;
        try{awaitStudio();ready=true;}
        catch(IOException ex){
            if(studio.nativeStudio==null||!studio.getPreferences(0).getBoolean("rendererFailed",false))throw ex;
        }
        if(ready){
            reopened=new JSONObject(execute("p"));
            check("rev===2 && p.tracks.length===1");
            check("act('undo');rev===1 && p.tracks.length===0");
            check("act('redo');rev===2 && p.tracks.length===1");
            progress("Recording reopened in WebView");
        }else{
            if(testLoss)throw new IOException("A working WebView is needed before the loss test");
            reopened=studio.nativeStudio.p;
            if(studio.web!=null)throw new IOException("Failed WebView still attached");
            press("undo");
            if(studio.library.head(id)!=1||studio.nativeStudio.p.getJSONArray("tracks").length()!=0)
                throw new IOException("Undo lost");
            press("redo");
            progress(studio.editorBlock==EditorPolicy.Reason.NONE?"Recording reopened in native editor after WebView failure":
                    "Recording stayed open in the native editor without launching WebView");
        }
        if(testLoss){
            if(android.os.Build.VERSION.SDK_INT<29)throw new IOException("Requires Android 10");
            check("act('tab:2');act('mute:0');rev===3 && p.tracks[0].mute");
            mainThread(()->{
                android.webkit.WebViewRenderProcess renderer=studio.web.getWebViewRenderProcess();
                if(renderer==null||!renderer.terminate())throw new IOException("Cannot stop test renderer");
            });
            long timeout=SystemClock.elapsedRealtime()+90000;
            while(studio.nativeStudio==null&&SystemClock.elapsedRealtime()<timeout)SystemClock.sleep(150);
            waitForIdleSync();
            if(studio.web!=null||studio.nativeStudio==null||
                !studio.getPreferences(0).getBoolean("rendererFailed",false))
                throw new IOException("Native editor did not take over");
            reopened=studio.nativeStudio.p;
            if(studio.library.head(id)!=3||!reopened.getJSONArray("tracks").getJSONObject(0).getBoolean("mute"))
                throw new IOException("Last WebView edit was lost");
            press("undo");
            if(studio.nativeStudio.p.getJSONArray("tracks").getJSONObject(0).optBoolean("mute"))
                throw new IOException("Edit was not reversed");
            press("redo");
            if(!studio.nativeStudio.p.getJSONArray("tracks").getJSONObject(0).getBoolean("mute"))
                throw new IOException("Edit was not reapplied");
            press("undo");
            progress("Renderer terminated after saved mute. Native editor opened revision 3 and verified undo and redo");
        }
        JSONObject restored=reopened.getJSONArray("tracks").getJSONObject(0);
        if(!id.equals(reopened.getString("id"))||!reopened.getJSONObject("lyrics").getString("0").equals("تسجيل")
           ||!restored.getString("file").equals(take.getName())||studio.library.head(id)!=2
           ||!studio.journal.pending().isEmpty())throw new IOException("Lost saved state");
        JSONObject current=new JSONObject(studio.library.load(id,0)).getJSONObject("p");
        String saved=current.getJSONArray("tracks").getJSONObject(0).getString("file");
        if(!saved.equals(take.getName())||!java.util.Arrays.equals(original,java.nio.file.Files.readAllBytes(take.toPath())))
            throw new IOException("Take changed after round trip");
        progress("Project identity, Arabic lyrics, byte-identical PCM, undo and redo verified");
    }
    void switchEditors()throws Exception {
        if(studio.nativeStudio!=null)mainThread(studio::openEditor);
        awaitStudio();offlineEditor();
        check("act('demo');act('lane:0');act('step:62:1');rev===2");
        JSONObject project=new JSONObject(execute("p"));
        String id=project.getString("id");
        int count=project.getJSONArray("tracks").getJSONObject(0).getJSONArray("notes").length();
        mainThread(()->studio.web.evaluateJavascript("act('native')",null));
        long until=SystemClock.elapsedRealtime()+90000;
        while(studio.nativeStudio==null&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(150);
        NativeStudio editor=studio.nativeStudio;
        if(editor==null||!id.equals(editor.p.getString("id"))||editor.p.getJSONArray("tracks")
             .getJSONObject(0).getJSONArray("notes").length()!=count)
            throw new IOException("WebView to Android transfer failed");
        press("tab2");press("mute");
        if(studio.library.head(id)!=3)throw new IOException("Android channel edit missing");
        progress("WebView to Android: session, MIDI and history preserved");
        mainThread(studio::openEditor);
        awaitStudio();
        check("p.id==="+JSONObject.quote(id)+" && rev===3 && p.tracks[0].mute");
        check("act('undo');rev===2&&!p.tracks[0].mute");
        check("act('redo');rev===3&&p.tracks[0].mute");
        progress("Android to WebView: channel edit survives reload, undo and redo");
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            Intent intent=new Intent(getTargetContext(),Studio.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(testNative||testOverdub||testLive||testReopen||testLoss)intent.setAction("p.rhit.NATIVE");
            studio=(Studio)startActivitySync(intent);
            if(studio.checkSelfPermission(android.Manifest.permission.INTERNET)==0)
                throw new IOException("Unexpected INTERNET permission");
            if(testReopen||testLoss){
                reopenTake();
                result.putString("stream",testLoss?"RHIT LOSS PASS\n":"RHIT REOPEN PASS\n");finish(-1,result);return;
            }
            if(testLive){
                livePlay();
                result.putString("stream","RHIT LIVE PASS\n");finish(-1,result);return;
            }
            if(testOverdub){
                overdub();
                result.putString("stream","RHIT OVERDUB PASS\n");finish(-1,result);return;
            }
            if(testSwitch){
                switchEditors();
                result.putString("stream","RHIT SWITCH PASS\n");finish(-1,result);return;
            }
            if(testRecovery||testNative){
                androidEditor();
                runOnMainSync(()->studio.openRecorder(false));
                nativeRecorder();
                result.putString("stream",testRecovery?"RHIT RECOVERY PASS\n":"RHIT NATIVE PASS\n");
                finish(-1,result);return;
            }
            awaitStudio();
            offlineEditor();
            checkRotation();
            check("typeof act==='function' && !!document.querySelector('.hero')");
            if(testLink){
                try(AudioLink link=new AudioLink(()->{})){
                    link.start();link.input.begin();
                    short[] pcm=new short[1024];
                    for(int i=0;i<1024;i+=2)pcm[i]=9235;
                    boolean looped=false;
                    short[] input=new short[512];
                    for(int i=0;i<550 && !looped;i++) {
                        link.output(pcm,512);
                        int samples=link.input.read(input);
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
            check("act('tab:0');localStorage.forceLive='1';play();state==='play'");
            awaitPlayback(false);
            reportLive("WebView demo");
            check("audioSettings();document.querySelector('#liveStats').textContent.includes(' / 938')");
            execute("closeSheet()");
            execute("delete localStorage.forceLive");
            check("act('tab:3');act('review');state==='prepare'");
            awaitPlayback(true);
            check("audioSettings();!document.querySelector('#liveStats')");
            execute("closeSheet()");
            progress("Live diagnostics and prepared display pass");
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
