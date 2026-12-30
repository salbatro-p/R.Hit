// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;
import org.json.*;
import static p.rhit.Dsp.*;

public final class Studio extends Activity {
    static final String HOME="https://rhit.invalid/";
    final ExecutorService audio=Executors.newSingleThreadExecutor(), jobs=Executors.newSingleThreadExecutor();
    volatile WebView web;
    volatile QuickRecorder quick;
    volatile NativeStudio nativeStudio;
    volatile AudioLink link;
    volatile boolean visible;
    @Override protected void onResume(){super.onResume();visible=true;}
    // The UI thread owns link transitions. A late handshake or loss notification
    // must never affect a newer session or enable routing after leaving the app.
    private int linkGeneration;
    private boolean linking;
    void unlink() {
        linkGeneration++;
        AudioLink current=link;
        boolean pendingConnect=linking;
        linking=false;link=null;
        if(current!=null)current.close();
        if(current!=null||pendingConnect)send("disconnected",current==null?0:current.drops.get());
    }
    void connect() {
        if(!visible||link!=null||linking){send("linkFailed",null);return;}
        int generation=++linkGeneration;
        linking=true;
        jobs.execute(()->{
            try {
                AudioLink current=new AudioLink(()->runOnUiThread(()->{
                    if(generation==linkGeneration)unlink();
                }));
                runOnUiThread(()->{
                    if(generation!=linkGeneration){current.close();return;}
                    linking=false;
                    if(!visible||busy||playing||recording){current.close();send("linkFailed",null);return;}
                    current.start();link=current;send("linked",null);
                });
            } catch(IOException e) {
                runOnUiThread(()->{
                    if(generation==linkGeneration){linking=false;send("linkFailed",null);}
                });
            }
        });
    }

    Library library;
    CaptureJournal journal;
    volatile InputMeter inputMeter;
    JSONObject pending;
    String format;
    volatile boolean playing, recording, busy;
    volatile long position;
    volatile int underruns,bufferFrames,lastMixTracks,livePrimedFrames;
    volatile long slowestBlockNs;
    volatile boolean liveNative;
    volatile int liveBlocks,lateBlocks,liveSwaps;
    volatile long liveMixNs;
    private final PlaybackBudget budget=new PlaybackBudget();
    volatile boolean lastPrepared,lastStatic,preparingBacking;
    volatile long backingHead,backingLength;
    volatile OverdubClock backingClock;
    DelayDialog delayDialog;
    static final String ADVANCE="overdubAdvanceMs";
    private final java.util.concurrent.atomic.AtomicReference<Engine> replacement=
        new java.util.concurrent.atomic.AtomicReference<>();
    private volatile JSONObject edits;

    // Coalesce obsolete fader moves and open readers/plug-ins off the playback thread.
    void prepare(JSONObject request) {
        edits=request;
        jobs.execute(()->{
            if(!playing || request!=edits)return;
            try {
                Engine next=new Engine(request,getFilesDir(),request.optBoolean("click"),false);
                next.enableLive();
                if(!playing || request!=edits) {next.close();return;}
                Engine old=replacement.getAndSet(next);
                if(old!=null)old.close();
                if((!playing || request!=edits) && replacement.compareAndSet(next,null))next.close();
            } catch(Exception e) {
                android.util.Log.e("RHit","Live update failed",e);
                if(playing && request==edits)send("editFailed",null);
            }
        });
    }
    void discardEdit(){
        edits=null;
        Engine pendingEngine=replacement.getAndSet(null);
        if(pendingEngine!=null)pendingEngine.close();
    }
    volatile double level;
    volatile DisplaySpectrum spectrum=new DisplaySpectrum();
    private int meterFrame;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        library=new Library(openOrCreateDatabase("studio",MODE_PRIVATE,null));
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
            (Build.VERSION.SDK_INT>=27 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        journal=new CaptureJournal(library,getFilesDir());
        java.util.List<String> pendingFiles=journal.pending();
        if(pendingFiles.isEmpty())openPreferred();
        else{
            android.widget.TextView v=new android.widget.TextView(this);
            v.setGravity(Gravity.CENTER);v.setTextSize(19);
            v.setText(arabic()?"استعادة التسجيل…":"Recovering recording…");
            show(v);
            jobs.execute(()->{
                for(String file:pendingFiles)try{
                    if(journal.recover(file)!=null)notice("Recovered take saved in a separate project.","تم حفظ التسجيل المستعاد في مشروع مستقل.");
                }catch(Exception e){
                    android.util.Log.e("RHit","Capture recovery pending",e);
                    notice("Recovery pending. Check storage and reopen R.Hit.","الاستعادة معلقة. تحقّق من المساحة وأعد فتح التطبيق.");
                }
                runOnUiThread(()->{if(!isDestroyed()&&!isFinishing())openPreferred();});
            });
        }
    }
    boolean arabic(){
        return getPreferences(0).getBoolean("nativeArabic","ar".equals(java.util.Locale.getDefault().getLanguage()));
    }
    void notice(String en,String ar){
        runOnUiThread(()->{if(!isDestroyed())android.widget.Toast.makeText(this,arabic()?ar:en,android.widget.Toast.LENGTH_LONG).show();});
    }
    void openPreferred(){
        boolean failed=getPreferences(MODE_PRIVATE).getBoolean("rendererFailed",false);
        String action=getIntent().getAction();
        if("p.rhit.QUICK".equals(action))openRecorder(false);
        else if("p.rhit.NATIVE".equals(action)||failed||getPreferences(0).getBoolean("useNative",false))openNative(failed);
        else openEditor();
    }

    void show(View content){
        if(Build.VERSION.SDK_INT>=35) content.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets edges=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(edges.left,edges.top,edges.right,edges.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(content);
    }

    void releaseEditor(){
        WebView old=web;
        web=null;
        if(old==null)return;
        if(old.getParent() instanceof ViewGroup)((ViewGroup)old.getParent()).removeView(old);
        old.destroy();
    }

    void openNative(boolean failed){
        playing=recording=false;quick=null;
        unlink();releaseEditor();
        if(failed)getPreferences(MODE_PRIVATE).edit().putBoolean("rendererFailed",true).apply();
        try{
            nativeStudio=new NativeStudio(this);
            if(failed)android.util.Log.w("RHit","Using Android editor after renderer failure");
        }catch(Exception | LinkageError e){
            android.util.Log.e("RHit","Cannot create native studio",e);
            openRecorder(true);
        }
    }
    void openRecorder(boolean failure){
        nativeStudio=null;
        playing=recording=false;
        unlink();
        releaseEditor();
        if(failure)getPreferences(MODE_PRIVATE).edit().putBoolean("rendererFailed",true).apply();
        quick=new QuickRecorder(this,failure);
    }

    private String currentProvider="";
    EditorPolicy.Reason editorBlock=EditorPolicy.Reason.NONE;
    int webStarts;

    void openEditor(){
        // Query the installed package without constructing a WebView or dropping
        // the current editor, cursor or USB connection on a rejected handoff.
        android.content.pm.PackageInfo provider=null;
        try{provider=WebView.getCurrentWebViewPackage();}
        catch(RuntimeException | LinkageError failure){
            android.util.Log.w("RHit","Provider lookup failed",failure);
        }
        String name=provider==null?null:provider.packageName;
        String version=provider==null?null:provider.versionName;
        long installed=provider==null?0:provider.lastUpdateTime;
        SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        editorBlock=EditorPolicy.check(Build.VERSION.SDK_INT,Build.SUPPORTED_ABIS[0],
                name,version,installed,prefs.getString("failedProvider",""));
        if(editorBlock!=EditorPolicy.Reason.NONE){
            android.util.Log.w("RHit","Keeping Android editor before WebView startup: "+editorBlock);
            if(nativeStudio==null)openNative(true);
            else {
                prefs.edit().putBoolean("rendererFailed",true).apply();
                String msg=nativeStudio.ar?"تعذّر تشغيل WebView. حدّثه ثم أعد المحاولة. مشروعك مفتوح هنا.":
                        "WebView is unavailable. Update it to retry. Your project is still open here.";
                android.widget.Toast.makeText(this,msg,android.widget.Toast.LENGTH_LONG).show();
            }
            return;
        }
        currentProvider=EditorPolicy.key(name,version,installed);
        unlink();
        nativeStudio=null;quick=null;
        try{
            webStarts++;
            web=new WebView(this);
            web.setBackgroundColor(Color.rgb(244,245,250));
            web.setOverScrollMode(View.OVER_SCROLL_NEVER);
            show(web);
            configureEditor();
        }catch(RuntimeException | LinkageError ex){
            android.util.Log.e("RHit","WebView unavailable",ex);
            openNative(true);
        }
    }

    void configureEditor(){
        WebSettings s=web.getSettings();
        // The synthetic HTTPS origin isolates localStorage. All resources
        // come from shouldInterceptRequest, including fonts and notices.
        s.setBlockNetworkLoads(true);
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
                if(view==web && !isDestroyed()){
                    if(detail.didCrash())getPreferences(MODE_PRIVATE).edit().putString("failedProvider",currentProvider).apply();
                    android.util.Log.w("RHit","Renderer lost. Opening Android editor");
                    openNative(true);
                }
                return true;
            }
            @Override public void onPageFinished(WebView view,String url) {
                if(view==web && url.equals(HOME+"index.html")) {
                    view.evaluateJavascript("!!document.querySelector('.hero')",ready->{
                        if(view==web && "true".equals(ready))
                            getPreferences(MODE_PRIVATE).edit().remove("rendererFailed").remove("failedProvider").remove("useNative").apply();
                    });
                }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest req) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest req) {
                String url=req.getUrl().toString();
                if(url.startsWith(HOME)) {
                    String path=url.substring(HOME.length());
                    if(path.matches("[a-zA-Z0-9_./-]+") && !path.contains("..")) try {
                        String mime=path.endsWith(".html")?"text/html":path.endsWith(".js")?"application/javascript":
                            path.endsWith(".css")?"text/css":path.endsWith(".woff2")?"font/woff2":"text/plain";
                        return new WebResourceResponse(mime,"UTF-8",getAssets().open(path));
                    } catch(IOException ignored) {}
                }
                return new WebResourceResponse("text/plain","UTF-8",null);
            }
        });
        web.addJavascriptInterface(new Bridge(),"Native");
        web.loadUrl(HOME+"index.html");
    }

    void send(String kind,Object data) {
        String script="receive("+JSONObject.quote(kind)+","+(data instanceof String?JSONObject.quote((String)data):String.valueOf(data))+");";
        runOnUiThread(()->{
            if(isDestroyed())return;
            if(nativeStudio!=null)nativeStudio.receive(kind,data);
            else if(quick!=null)quick.receive(kind,data);
            else if(web!=null)web.evaluateJavascript(script,null);
        });
    }
    void fail(Throwable e) {
        android.util.Log.e("RHit","Studio operation failed",e);
        send("error",e.getMessage()==null?"Operation failed":e.getMessage());
    }
    @Override protected void onPause() {
        playing=recording=false;
        if(delayDialog!=null)delayDialog.cancelTest();
        AudioLink source=link;
        if(source!=null)source.input.stop();
        visible=false;unlink();
        super.onPause();
    }
    @Override public void onBackPressed() {
        if(nativeStudio!=null){
            if(playing||recording)nativeStudio.stop();
            else if(!nativeStudio.locked())finish();
            return;
        }
        if(quick!=null) {
            if(recording||playing)quick.stop();
            else if(!busy&&!quick.waiting)finish();
            return;
        }
        if(web==null){finish();return;}
        web.evaluateJavascript("window.back && back()",v->{ if(!"true".equals(v)) finish(); });
    }
    @Override protected void onDestroy() {
        playing=recording=false;
        if(delayDialog!=null)delayDialog.close();
        audio.shutdown();quick=null;nativeStudio=null;releaseEditor();
        jobs.execute(library.db::close);jobs.shutdown();
        super.onDestroy();
    }
    File fresh() { return new File(getFilesDir(),UUID.randomUUID()+".pcm"); }
    void awake(boolean active) {
        runOnUiThread(()->{
            if(active) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }

    public final class Bridge {
        @JavascriptInterface public String save(String json) {
            try {return library.save(json);} catch(Exception e){fail(e);return "0";}
        }
        @JavascriptInterface public String load(String id,int step) {
            try {return library.load(id,step);} catch(Exception e){fail(e);return "null";}
        }
        @JavascriptInterface public String list() {
            try {return library.list();} catch(Exception e){fail(e);return "[]";}
        }
        @JavascriptInterface public String liveStats(){
            return "["+liveNative+","+liveBlocks+","+lateBlocks+","+liveMixNs+","+liveSwaps+"]";
        }
        @JavascriptInterface public String audioStats(){
            return "["+lastMixTracks+","+underruns+","+bufferFrames+","+slowestBlockNs+","+lastPrepared+"]";
        }
        @JavascriptInterface public int advance(int fallback) {
            return Math.max(0,Math.min(500,getPreferences(0).getInt(ADVANCE,fallback)));
        }
        @JavascriptInterface public void setAdvance(int ms){
            if(ms>=0&&ms<=500)getPreferences(0).edit().putInt(ADVANCE,ms).apply();
        }
        @JavascriptInterface public String status(boolean showSpectrum) {
            InputMeter meter=inputMeter;
            return "["+position+","+(level*100)+","+(showSpectrum?spectrum.read():"[]")+","+(recording&&meter!=null?meter.status():"null")+"]";
        }
        @JavascriptInterface public void run(String what,String params) {
            try {
                if(what.equals("stop")) {
                    playing=recording=false;
                    AudioLink source=link;
                    if(source!=null)source.input.stop();
                    return;
                }
                JSONObject p=new JSONObject(params);
                if(what.equals("edit")) { if(playing && !recording) prepare(p); return; }
                if(busy || recording || playing) return;
                pending=p;
                position=Math.round(p.optDouble("sec",0)*SR);
                edits=null; level=0; meterFrame=7; spectrum=new DisplaySpectrum();
                switch(what) {
                    case "delay":
                        runOnUiThread(()->{
                            if(visible&&!busy&&!playing&&!recording&&delayDialog==null&&link==null)
                                delayDialog=new DelayDialog(Studio.this,p.optBoolean("ar"),advance(p.optInt("ms")));
                        });break;
                    case "native":runOnUiThread(()->{
                        getPreferences(0).edit().putBoolean("useNative",true).putBoolean("nativeArabic",p.optBoolean("ar")).apply();
                        openNative(false);
                    });break;
                    case "quick":runOnUiThread(()->openRecorder(false));break;
                    case "connect":runOnUiThread(Studio.this::connect);break;
                    case "disconnect":runOnUiThread(Studio.this::unlink);break;
                    case "record":
                        if(p.optBoolean("usb")) {
                            if(link==null)throw new IOException("USB link disconnected");
                            startRecord(p);
                            break;
                        }
                        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                            runOnUiThread(()->requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1));
                        else startRecord(p);
                        break;
                    case "review":
                        playing=true; audio.execute(()->review(p,false)); break;
                    case "play":
                        playing=true; audio.execute(()->play(p,false)); break;
                    case "export":
                        format=p.getString("format");
                        String ext=format.equals("pdf")?"pdf":(format.equals("stems")||format.equals("project"))?"zip":format.equals("midi")?"mid":"wav";
                        Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                            .setType(ext.equals("wav")?"audio/wav":ext.equals("mid")?"audio/midi":"application/"+ext)
                            .putExtra(Intent.EXTRA_TITLE,p.getString("title")+"-"+format+"."+ext);
                        runOnUiThread(()->startActivityForResult(create,3)); break;
                    case "restore": case "import":
                        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .putExtra(Intent.EXTRA_LOCAL_ONLY,true).setType(what.equals("restore")?"*/*":"audio/*");
                        runOnUiThread(()->startActivityForResult(open,what.equals("restore")?4:2)); break;
                    case "clean": case "slices": case "analyze": case "loudness": case "notes": case "correct":
                        job(what,p,null); break;
                }
            } catch(Exception e) {fail(e);}
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] result) {
        if(request==DelayDialog.PERMISSION){
            if(delayDialog!=null)delayDialog.permission(result.length>0&&result[0]==PackageManager.PERMISSION_GRANTED);
            return;
        }
        if(request!=1)return;
        if(result.length>0 && result[0]==PackageManager.PERMISSION_GRANTED) startRecord(pending);
        else send("denied",null);
    }
    @Override protected void onActivityResult(int code,int result,Intent intent) {
        if(result!=RESULT_OK || intent==null || intent.getData()==null) { send("cancel",null); return; }
        if(code==3 && (pending==null || format==null)) {send("error","Please start export again");return;}
        job(code==2?"import":code==4?"restore":"export",pending,intent.getData());
    }

    void job(String mode,JSONObject p,Uri uri) {
        busy=true;
        awake(true);
        jobs.execute(()->{
            try {
                if(mode.equals("export")) {
                    try(OutputStream out=new BufferedOutputStream(getContentResolver().openOutputStream(uri,"wt"))) {
                        if(format.equals("project"))SessionFile.write(getFilesDir(),p,out);
                        else if(format.equals("pdf")) Score.print(p,out);
                        else FilesOut.export(p,getFilesDir(),format,out);
                    }
                    send("saved",null);
                } else if(mode.equals("restore")) {
                    try(InputStream in=getContentResolver().openInputStream(uri)) {
                        if(in==null)throw new IOException("Cannot open project");
                        JSONObject restored=SessionFile.read(getFilesDir(),in,session->library.save(session.toString()));
                        send("restored",restored.getString("id"));
                    }
                } else if(mode.equals("import")) {
                    File f=fresh();
                    try {
                        try(InputStream in=getContentResolver().openInputStream(uri)) { Take.importWav(in,f); }
                        send("take",Take.describe(f));
                    } catch(Exception ex) {f.delete();throw ex;}
                } else if(mode.equals("clean")) {
                    File f=fresh();
                    JSONObject track=p.getJSONObject("track");
                    long start=Math.round(track.getDouble("trim")*SR);
                    long length=Math.round(track.getDouble("end")*SR)-start;
                    new Clean().process(Engine.audio(getFilesDir(),track.getString("file")),f,start,length,p.getDouble("strength"));
                    send("clean",Take.describe(f));
                } else if(mode.equals("slices")) {
                    File f=fresh();
                    JSONObject track=p.getJSONObject("track");
                    Slices.apply(Engine.audio(getFilesDir(),track.getString("file")),f,track,p.getJSONArray("order"));
                    send("slices",Take.describe(f));
                } else if(mode.equals("loudness")) {
                    send("loudness",Loudness.measure(p,getFilesDir()));
                } else if(mode.equals("analyze")) {
                    try(Engine e=new Engine(p,getFilesDir(),false,false)) {
                        short[] buf=new short[Engine.BLOCK*2];
                        while(e.frame<e.duration) e.render(buf,(int)Math.min(Engine.BLOCK,e.duration-e.frame));
                        send("peak",e.peak);
                    }
                } else {
                    JSONObject t=p.getJSONObject("track");
                    File src=Engine.audio(getFilesDir(),t.getString("file"));
                    File output=mode.equals("correct")?fresh():null;
                    try(InputStream in=getAssets().open("nmp.tflite")) {
                        JSONArray notes=new Poly().process(in,src,output,t,p.getInt("bpm"));
                        if(output==null) send("notes",notes);
                        else send("correct",Take.describe(output));
                    }
                }
            } catch(Exception | LinkageError e) {fail(e);}
            finally {busy=false; awake(false);}
        });
    }

    static AudioRecord microphone(boolean buffered)throws IOException {
        int min=AudioRecord.getMinBufferSize(SR,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IOException("No 48 kHz microphone");
        // Leave room for scheduler stalls. Reads stay at one 512-frame block.
        AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,SR,AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,buffered?SR:8192));
        if(mic.getState()==AudioRecord.STATE_INITIALIZED)return mic;
        mic.release();throw new IOException("Microphone unavailable");
    }

    void startRecord(JSONObject p) {
        boolean prepare=p.optBoolean("backing") && p.optBoolean("prepareBacking",true)
            && !p.optBoolean("usb") && link==null &&
            (p.optBoolean("click") || (p.optJSONArray("tracks")!=null&&p.optJSONArray("tracks").length()>0));
        preparingBacking=prepare;
        backingHead=backingLength=0;
        OverdubClock clock=backingClock=prepare?new OverdubClock():null;
        recording=true;
        busy=true;
        InputMeter capture=inputMeter=new InputMeter();
        jobs.execute(()->{
            AudioLink source=p.optBoolean("usb")?link:null;
            AudioRecord mic=null;
            Monitor monitor=null;
            File file=fresh();
            String result=null;
            Exception failure=null;
            boolean started=false,noHeadphones=false,cancelled=false;
            Backing guide=null;
            awake(true);
            try {
                if(prepare){
                    send("preparingBacking",null);
                    guide=new Backing(this,p);
                }
                if(!recording)throw new InterruptedIOException();
                if(p.optBoolean("usb") && source==null)throw new IOException("USB link disconnected");
                int mode=p.optInt("monitor");
                if(mode!=0) {
                    AudioManager manager=getSystemService(AudioManager.class);
                    AudioDeviceInfo device=Monitor.wired(manager);
                    if(device==null){noHeadphones=true;throw new IOException("Headphones required");}
                    monitor=new Monitor(manager,device,mode);
                }
                if(source==null)mic=microphone(mode==0);
                short[] samples=new short[Engine.BLOCK]; byte[] bytes=new byte[Engine.BLOCK*2];
                if(!recording)throw new InterruptedIOException();
                journal.begin(file,p);started=true;
                try(FileOutputStream out=new FileOutputStream(file)) {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
                    if(!recording)throw new InterruptedIOException();
                    if(source!=null)source.input.begin();
                    else {
                        mic.startRecording();
                        if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Microphone busy");
                    }
                    if(!recording)throw new InterruptedIOException();
                    if(guide!=null)guide.start();
                    else if(p.optBoolean("backing")){playing=true;audio.execute(()->play(p,true));}
                    preparingBacking=false;
                    send("recording",null);
                    int untilCheck=SR;
                    long nextSample=OverdubClock.FIRST;
                    while(recording || source!=null) {
                        if(source!=null&&!recording)source.input.stop();
                        int n=source!=null?source.input.read(samples):mic.read(samples,0,samples.length);
                        if(source!=null && n<=0){
                            if(n<0)failure=new IOException("USB disconnected");
                            break;
                        }
                        if(n<=0)throw new IOException("Microphone disconnected");
                        for(int i=0;i<n;i++){bytes[2*i]=(byte)samples[i];bytes[2*i+1]=(byte)(samples[i]>>8);}
                        // Write each block to the OS before advertising its position.
                        out.write(bytes,0,n*2);
                        capture.accept(samples,n);
                        position+=n;
                        if(guide!=null&&capture.frames>=nextSample){
                            guide.observe(clock,capture.frames);
                            nextSample=OverdubClock.next(nextSample);
                        }
                        if(monitor!=null&&recording)monitor.write(samples,n);
                        meter(samples,n,1);
                        untilCheck-=n;
                        if(untilCheck<=0){journal.checkSpace();untilCheck=SR;}
                    }
                    // Freeze the playhead before waiting for microphone shutdown or feeder cleanup.
                    if(guide!=null)guide.pause();
                    if(mic!=null)mic.stop();
                    if(guide!=null){guide.close();guide=null;}
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
                    out.getFD().sync();
                }
                JSONObject take=capture.describe(file);
                if(clock!=null)clock.annotate(take,underruns);
                if(source!=null)source.input.annotate(take);
                result=journal.finish(take,failure!=null);
            } catch(Exception e) {
                failure=e;
                cancelled=!recording&&capture.frames==0;
            } finally {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
                playing=recording=preparingBacking=false;
                if(guide!=null)guide.close();
                if(source!=null)source.input.stop();
                if(mic!=null)mic.release();
                if(monitor!=null)monitor.close();
                if(started){
                    journal.release(file);
                    if(result==null)try{
                        // Device disconnect or low space. Save any complete samples now.
                        result=journal.recover(file.getName());
                    }catch(Exception ex){android.util.Log.w("RHit","Will retry recording recovery on launch",ex);}
                }
                busy=false;awake(false);
            }
            if(result!=null){
                if(failure!=null){
                    android.util.Log.w("RHit","Saved partial take",failure);
                    notice("Input interrupted. Saved a recovery project.","توقف الإدخال. تم حفظ التسجيل في مشروع مستعاد.");
                }
                send("committed",result);
            }else if(cancelled)send("captureCancelled",null);
            else if(noHeadphones)send("headphones",null);
            else fail(failure!=null?failure:new IOException("Recording unavailable"));
        });
    }
    void meter(short[] samples,int n,int channels) {
        level=Math.max(DisplaySpectrum.peak(samples,n,channels),level*.92);
        if(++meterFrame%8!=0||n<DisplaySpectrum.SIZE)return;
        NativeStudio editor=nativeStudio;
        if(web!=null||(editor!=null&&editor.analyzer!=null))spectrum.offer(samples,channels);
    }

    // Store a short non-looping mix in one AudioTrack buffer. Once it starts
    // no app-side writes or disk reads are needed to keep the speaker fed.
    boolean preload(Review mix)throws Exception{
        if(mix.frames>12L*SR||mix.frames<Engine.BLOCK)return false;
        int count=(int)(4*mix.frames);
        byte[] pcm=new byte[count];
        if(mix.read(pcm)!=count)throw new EOFException("Short preview");
        AudioTrack player=null;
        boolean ready=false;
        try{
            player=new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(count).build();
            if(player.write(pcm,0,count)!=count)return false;
            if(!playing)return true;
            player.play();
            ready=true;lastStatic=true;bufferFrames=player.getBufferSizeInFrames();
            send("reviewing",null);
            long last=-1,since=SystemClock.elapsedRealtime();
            short[] signal=new short[1024];
            while(playing){
                long frames=Integer.toUnsignedLong(player.getPlaybackHeadPosition());
                position=mix.first+Math.min(frames,mix.frames);
                underruns=player.getUnderrunCount();
                if(frames>=mix.frames)break;
                if(frames!=last){last=frames;since=SystemClock.elapsedRealtime();}
                if(SystemClock.elapsedRealtime()-since>3500)throw new IOException("Preview stalled");
                int k=Math.min((int)frames*4,count-2048);
                for(int i=0;i<signal.length;i++)signal[i]=(short)((pcm[k+2*i]&255)|(pcm[k+2*i+1]<<8));
                meterFrame=7;meter(signal,512,2);
                SystemClock.sleep(40);
            }
            return true;
        }catch(IllegalArgumentException|IllegalStateException|UnsupportedOperationException ex){
            if(ready)throw ex;
            return false;
        }finally{
            if(player!=null)player.release();
            if(!ready)mix.rewind();
        }
    }

    // Prepared listening trades startup time for a deep, sequential output queue.
    // Live editing and USB streaming continue to use play().
    void review(JSONObject project,boolean resume) {
        boolean loop=project.optBoolean("loop");
        AudioTrack output=null;
        boolean finished=false;
        awake(true);
        try(Review mix=new Review(project,getFilesDir(),getCacheDir(),loop,resume,()->playing)) {
            if(!playing)return;
            lastPrepared=true;lastStatic=false;underruns=0;position=mix.first;
            lastMixTracks=project.getJSONArray("tracks").length();
            slowestBlockNs=mix.slowestBlockNs;
            if(!loop&&preload(mix)){finished=playing;return;}
            output=new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(SR*2).build();
            bufferFrames=output.getBufferSizeInFrames();
            underruns=0;position=mix.first;
            byte[] bytes=new byte[4*Math.min(8192,bufferFrames/2)];
            short[] signal=new short[1024];
            long written=0;
            boolean started=false;
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            while(playing) {
                int n=mix.read(bytes);
                if(n==0) {
                    if(loop){mix.rewind();continue;}
                    break;
                }
                for(int off=0;off<n && playing;) {
                    int count=output.write(bytes,off,n-off);
                    if(count<=0)throw new IOException("Output interrupted");
                    off+=count;written+=count/4;
                }
                if(!started && playing && (written>=mix.frames || written+bytes.length/4>bufferFrames)) {
                    output.play();started=true;send("reviewing",null);
                }
                long read=Integer.toUnsignedLong(output.getPlaybackHeadPosition());
                position=mix.first+read%mix.frames;
                underruns=output.getUnderrunCount();
                if(n>=2048) {
                    for(int i=0;i<signal.length;i++)signal[i]=(short)((bytes[i*2]&255)|(bytes[i*2+1]<<8));
                    meterFrame=7;meter(signal,512,2);
                }
            }
            long last=-1,since=SystemClock.elapsedRealtime();
            while(playing && !loop) {
                long read=Integer.toUnsignedLong(output.getPlaybackHeadPosition());
                position=mix.first+read;
                if(read>=written)break;
                if(read!=last){last=read;since=SystemClock.elapsedRealtime();}
                if(SystemClock.elapsedRealtime()-since>3000)throw new IOException("Output stalled");
                SystemClock.sleep(16);
            }
            finished=playing;
            underruns=output.getUnderrunCount();
        } catch(Exception ex) {
            if(playing)fail(ex);
        } finally {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
            if(output!=null){output.pause();output.flush();output.release();}
            playing=false;awake(false);send("stopped",finished);
        }
    }

    void play(JSONObject project,boolean backing) {
        AudioTrack output=null;
        Engine engine=null;
        boolean switched=false;
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            JSONObject p=project;
            engine=new Engine(p,getFilesDir(),p.optBoolean("click"),false);
            engine.enableLive();
            liveNative=engine.accelerated();
            liveBlocks=lateBlocks=liveSwaps=0;liveMixNs=0;
            engine.frame=Math.round(p.optDouble("sec",0)*SR);
            int fmt=AudioFormat.ENCODING_PCM_16BIT, stereo=AudioFormat.CHANNEL_OUT_STEREO;
            int minimum=Math.max(1024,AudioTrack.getMinBufferSize(SR,stereo,fmt)/4);
            output=new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(SR).setChannelMask(stereo).setEncoding(fmt).build())
                .setBufferSizeInBytes(4*Math.max(12288,2*minimum))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
            output.setBufferSizeInFrames(minimum);
            if(Build.VERSION.SDK_INT>=31)output.setStartThresholdInFrames(Math.min(1024,output.getBufferSizeInFrames()));
            short[] data=new short[Engine.BLOCK*2];
            boolean primed=false;
            lastPrepared=lastStatic=false;underruns=0;slowestBlockNs=0;lastMixTracks=engine.lanes.length;
            bufferFrames=output.getBufferSizeInFrames();
            int queued=0,primeTarget=2*Engine.BLOCK;
            livePrimedFrames=0;
            String projectId=p.optString("id","");
            long sent=0,startFrame=engine.frame;
            // Measure actual block cost before starting playback. Only a
            // short local, non-looping passage can be transparently prepared.
            long remaining=engine.duration-startFrame;
            boolean canPrepare=!backing&&p.optBoolean("adaptive")&&link==null
                    && !engine.loop&&startFrame>=0&&remaining>0&&remaining<=30L*SR
                    &&getCacheDir().getUsableSpace()>4*remaining+40L*1024*1024;
            boolean blend=false;
            int lastLeft=0,lastRight=0;
            while(playing) {
                Engine swap=backing?null:replacement.getAndSet(null);
                if(swap!=null) {
                    swap.frame=engine.frame;
                    Engine previous=engine;
                    engine=swap;
                    liveNative=engine.accelerated();liveSwaps++;
                    lastMixTracks=engine.lanes.length;
                    if(!jobs.isShutdown())jobs.execute(previous::close);
                    else previous.close();
                    blend=true;
                }
                boolean loop=engine.loop && !backing;
                long end=loop?engine.hi:engine.duration;
                if(engine.frame>=end) {
                    if(!loop) break;
                    engine.frame=engine.lo;
                }
                int n=(int)Math.min(Engine.BLOCK,end-engine.frame);
                long before=System.nanoTime();
                engine.renderLive(data,n);
                long elapsed=System.nanoTime()-before;
                slowestBlockNs=Math.max(slowestBlockNs,elapsed);
                liveBlocks++;liveMixNs+=elapsed;
                if(elapsed>1000000000L*n/SR)lateBlocks++;
                if(canPrepare&&!primed&&playing&&edits==null&&n==Engine.BLOCK
                        &&budget.prepare(projectId,liveBlocks,elapsed)) {
                    // The queued samples haven't reached the speaker yet.
                    output.release();output=null;engine.close();engine=null;
                    switched=true;send("preparing",null);
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
                    review(project,true);return;
                }
                if(!primed&&!backing&&liveBlocks==2&&n==Engine.BLOCK&&queued==Engine.BLOCK){
                    // This is still live playback. Only queue extra frames when
                    // sustained rendering cost leaves little time for Android.
                    primeTarget=PlaybackBudget.primeFrames(backing,link!=null,liveMixNs-elapsed,elapsed);
                    int reserve=PlaybackBudget.reserve(primeTarget,bufferFrames,output.getBufferCapacityInFrames());
                    if(reserve>bufferFrames){
                        output.setBufferSizeInFrames(reserve);
                        bufferFrames=output.getBufferSizeInFrames();
                    }
                }
                if(blend) {
                    int ramp=Math.min(n,96);
                    for(int i=0;i<ramp;i++) {
                        data[2*i]=(short)((lastLeft*(ramp-i)+data[2*i]*i)/ramp);
                        data[2*i+1]=(short)((lastRight*(ramp-i)+data[2*i+1]*i)/ramp);
                    }
                    blend=false;
                }
                lastLeft=data[2*n-2];lastRight=data[2*n-1];
                AudioLink target=link;
                if(target!=null)target.output(data,n);
                int written=0;
                while(written<2*n && playing) {
                    int count=output.write(data,written,2*n-written);
                    if(count<=0) throw new IOException("Audio output interrupted");
                    written+=count;
                }
                sent+=written/2;
                if(!primed && playing) {
                    queued+=n;
                    // Leave enough room to write an entire next block before play().
                    if(backing || engine.frame>=end || queued>=primeTarget || queued+Engine.BLOCK>bufferFrames) {
                        livePrimedFrames=queued;
                        output.play();primed=true;
                    }
                }
                // Avoid a binder/JNI query for every 10.67 ms block. Final
                // diagnostics always sample the counter again after draining.
                int missed=(liveBlocks&3)==0?output.getUnderrunCount():underruns;
                if(missed>underruns) {
                    underruns=missed;
                    int capacity=output.getBufferCapacityInFrames();
                    if(bufferFrames<capacity){
                        output.setBufferSizeInFrames(Math.min(capacity,bufferFrames+Math.max(512,bufferFrames/2)));
                        bufferFrames=output.getBufferSizeInFrames();
                    }
                }
                if(!backing) {
                    position=loop?engine.frame:startFrame+Integer.toUnsignedLong(output.getPlaybackHeadPosition());
                    meter(data,n,2);
                }
            }
            // Keep the tail until it has passed the device playhead. Abort
            // immediately on Stop instead of playing unwanted queued audio.
            long last=-1,since=SystemClock.elapsedRealtime();
            while(playing&&!backing&&sent>0&&sent<=0xffffffffL&&!engine.loop){
                long head=Integer.toUnsignedLong(output.getPlaybackHeadPosition());
                position=startFrame+Math.min(head,sent);
                if(head>=sent)break;
                if(head!=last){last=head;since=SystemClock.elapsedRealtime();}
                if(SystemClock.elapsedRealtime()-since>3500)throw new IOException("Output stalled");
                SystemClock.sleep(12);
            }
            underruns=output.getUnderrunCount();
            if(!backing&&link==null)budget.observe(projectId,liveBlocks,lateBlocks,underruns);
            if(!playing&&primed){output.pause();output.flush();}
            else output.stop();
        } catch(Exception e) {if(!backing)fail(e); else android.util.Log.w("RHit","Backing unavailable",e);}
        finally {
            if(output!=null) output.release();
            if(engine!=null) engine.close();
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
            if(!switched){
                boolean ended=playing;
                playing=false;
                discardEdit();
                if(!backing)send("stopped",ended);
            }
        }
    }
}
