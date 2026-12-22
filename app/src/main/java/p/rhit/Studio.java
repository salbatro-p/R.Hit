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
    WebView web;
    Library library;
    JSONObject pending;
    String format;
    volatile boolean playing, recording, busy;
    volatile long position;
    volatile JSONObject edits;
    volatile double level;
    volatile String bins="[]";
    private int meterFrame;
    private final double[] real=new double[512],imag=new double[512];

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        library=new Library(openOrCreateDatabase("studio",MODE_PRIVATE,null));
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
            (Build.VERSION.SDK_INT>=27 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        web=new WebView(this);
        web.setBackgroundColor(Color.rgb(244,245,250));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        if(Build.VERSION.SDK_INT>=35) web.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets edges=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(edges.left,edges.top,edges.right,edges.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(web);
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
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
        runOnUiThread(()->{ if(!isDestroyed()) web.evaluateJavascript(script,null); });
    }
    void fail(Throwable e) {
        android.util.Log.e("RHit","Studio operation failed",e);
        send("error",e.getMessage()==null?"Operation failed":e.getMessage());
    }
    @Override protected void onPause() {
        playing=recording=false;
        super.onPause();
    }
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.back && back()",v->{ if(!"true".equals(v)) finish(); });
    }
    @Override protected void onDestroy() {
        playing=recording=false;
        audio.shutdown(); jobs.shutdown(); web.destroy(); library.db.close();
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
        @JavascriptInterface public String status() {
            return "["+position+","+(int)(level*100)+","+bins+"]";
        }
        @JavascriptInterface public void run(String what,String params) {
            try {
                if(what.equals("stop")) { playing=recording=false; return; }
                JSONObject p=new JSONObject(params);
                if(what.equals("edit")) { if(playing && !recording) edits=p; return; }
                if(busy || recording || playing) return;
                pending=p;
                position=Math.round(p.optDouble("sec",0)*SR);
                edits=null; level=0; bins="[]";
                switch(what) {
                    case "record":
                        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                            runOnUiThread(()->requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1));
                        else startRecord(p);
                        break;
                    case "play":
                        playing=true; audio.execute(()->play(p,false)); break;
                    case "export":
                        format=p.getString("format");
                        String ext=format.equals("pdf")?"pdf":format.equals("stems")?"zip":format.equals("midi")?"mid":"wav";
                        Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(ext.equals("wav")?"audio/wav":ext.equals("mid")?"audio/midi":"application/"+ext)
                            .putExtra(Intent.EXTRA_TITLE,p.getString("title")+"-"+format+"."+ext);
                        runOnUiThread(()->startActivityForResult(create,3)); break;
                    case "import":
                        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");
                        runOnUiThread(()->startActivityForResult(open,2)); break;
                    case "analyze": case "notes": case "correct":
                        job(what,p,null); break;
                }
            } catch(Exception e) {fail(e);}
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] result) {
        if(result.length>0 && result[0]==PackageManager.PERMISSION_GRANTED) startRecord(pending);
        else send("denied",null);
    }
    @Override protected void onActivityResult(int code,int result,Intent intent) {
        if(result!=RESULT_OK || intent==null || intent.getData()==null) { send("cancel",null); return; }
        job(code==2?"import":"export",pending,intent.getData());
    }

    void job(String mode,JSONObject p,Uri uri) {
        busy=true;
        awake(true);
        jobs.execute(()->{
            try {
                if(mode.equals("export")) {
                    try(OutputStream out=new BufferedOutputStream(getContentResolver().openOutputStream(uri,"wt"))) {
                        if(format.equals("pdf")) Score.print(p,out);
                        else FilesOut.export(p,getFilesDir(),format,out);
                    }
                    send("saved",null);
                } else if(mode.equals("import")) {
                    File f=fresh();
                    try(InputStream in=getContentResolver().openInputStream(uri)) { Take.importWav(in,f); }
                    send("take",Take.describe(f));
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

    void startRecord(JSONObject p) {
        recording=true;
        jobs.execute(()->{
            AudioRecord mic=null;
            Monitor monitor=null;
            File file=fresh();
            awake(true);
            try {
                int mode=p.optInt("monitor");
                if(mode!=0) {
                    AudioManager manager=getSystemService(AudioManager.class);
                    AudioDeviceInfo device=Monitor.wired(manager);
                    if(device==null) { send("headphones",null); return; }
                    monitor=new Monitor(manager,device,mode);
                }
                int min=AudioRecord.getMinBufferSize(SR,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,SR,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,8192));
                if(mic.getState()!=AudioRecord.STATE_INITIALIZED) throw new IOException("Microphone unavailable");
                short[] samples=new short[Engine.BLOCK]; byte[] bytes=new byte[Engine.BLOCK*2];
                try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file),65536)) {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
                    mic.startRecording();
                    if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) throw new IOException("Microphone busy");
                    if(recording && p.optBoolean("backing")) { playing=true; audio.execute(()->play(p,true)); }
                    send("recording",null);
                    while(recording) {
                        int n=mic.read(samples,0,samples.length);
                        if(n<=0) throw new IOException("Microphone disconnected");
                        for(int i=0;i<n;i++) {bytes[2*i]=(byte)samples[i]; bytes[2*i+1]=(byte)(samples[i]>>8);}
                        out.write(bytes,0,n*2);
                        position+=n;
                        if(monitor!=null)monitor.write(samples,n);
                        meter(samples,n,1);
                    }
                    mic.stop();
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
                }
                playing=false;
                send("take",Take.describe(file));
            } catch(Exception e) {fail(e);}
            finally {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
                playing=recording=false;
                if(mic!=null) mic.release();
                if(monitor!=null) monitor.close();
                awake(false);
            }
        });
    }

    void meter(short[] samples,int n,int stride) {
        double max=0;
        for(int i=0;i<n;i++) max=Math.max(max,Math.abs((int)samples[i*stride])/32768.0);
        level=Math.max(max,level*.92);
        if(++meterFrame%8!=0 || n<512) return;
        for(int i=0;i<512;i++) {
            real[i]=samples[i*stride]/32768.0*(.5-.5*Math.cos(TAU*i/512)); imag[i]=0;
        }
        Poly.fft(real,imag,false);
        StringBuilder b=new StringBuilder("[");
        for(int j=0;j<24;j++) {
            int i=1+(int)(Math.pow(255,j/24.0)-1);
            double power=0;
            for(;i<=Math.pow(255,(j+1)/24.0);i++) power=Math.max(power,Math.hypot(real[i],imag[i]));
            if(j>0)b.append(',');
            b.append((int)Math.max(0,Math.min(100,70+23*Math.log10(1e-6+power))));
        }
        bins=b.append(']').toString();
    }

    void play(JSONObject project,boolean backing) {
        AudioTrack output=null;
        Engine engine=null;
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            JSONObject p=project;
            engine=new Engine(p,getFilesDir(),p.optBoolean("click"),false);
            engine.frame=Math.round(p.optDouble("sec",0)*SR);
            int fmt=AudioFormat.ENCODING_PCM_16BIT, stereo=AudioFormat.CHANNEL_OUT_STEREO;
            output=new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(SR).setChannelMask(stereo).setEncoding(fmt).build())
                .setBufferSizeInBytes(2*Math.max(4096,AudioTrack.getMinBufferSize(SR,stereo,fmt)))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
            output.setBufferSizeInFrames(Math.max(1024,output.getBufferCapacityInFrames()/2));
            short[] data=new short[Engine.BLOCK*2];
            boolean primed=false;
            int priorUnderruns=0;
            while(playing) {
                JSONObject next=edits;
                if(next!=null && next!=p && !backing) {
                    Engine swap=new Engine(next,getFilesDir(),next.optBoolean("click"),false);
                    swap.frame=engine.frame;
                    engine.close(); engine=swap; p=next;
                }
                boolean loop=p.optBoolean("loop") && !backing;
                long end=loop?engine.hi:engine.duration;
                if(engine.frame>=end) {
                    if(!loop) break;
                    engine.frame=engine.lo;
                }
                int n=(int)Math.min(Engine.BLOCK,end-engine.frame);
                engine.render(data,n);
                int written=0;
                while(written<2*n && playing) {
                    int count=output.write(data,written,2*n-written);
                    if(count<=0) throw new IOException("Audio output interrupted");
                    written+=count;
                }
                if(!primed) {output.play(); primed=true;}
                int underruns=output.getUnderrunCount();
                if(underruns>priorUnderruns) {
                    priorUnderruns=underruns;
                    output.setBufferSizeInFrames(Math.min(output.getBufferCapacityInFrames(),output.getBufferSizeInFrames()+256));
                }
                if(!backing) { position=engine.frame; meter(data,n,2); }
            }
            output.stop();
        } catch(Exception e) {if(!backing)fail(e); else android.util.Log.w("RHit","Backing unavailable",e);}
        finally {
            if(output!=null) output.release();
            if(engine!=null) engine.close();
            boolean ended=playing;
            playing=false;
            if(!backing) send("stopped",ended);
        }
    }
}
