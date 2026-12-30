// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;

/** Exercise a real WebView on a disposable emulator with synthetic audio. */
public final class TransportDevice extends Smoke {
    private void until(String expression) throws Exception {
        long deadline=SystemClock.elapsedRealtime()+120000;
        while(!"true".equals(execute(expression))){
            if(SystemClock.elapsedRealtime()>deadline)throw new IOException("Timed out waiting for "+expression);
            SystemClock.sleep(300);
        }
    }

    private void painted() throws Exception {
        CountDownLatch ready=new CountDownLatch(1);
        mainThread(()->studio.web.postVisualStateCallback(1,new WebView.VisualStateCallback(){
            @Override public void onComplete(long id){ready.countDown();}
        }));
        if(!ready.await(90,TimeUnit.SECONDS))throw new IOException("WebView did not paint");
        // Let WindowManager finish rotating the surface after the DOM resize.
        SystemClock.sleep(3000);
        mainThread(()->{
            if(!studio.web.hasWindowFocus()||studio.web.getWidth()<=studio.web.getHeight())
                throw new IOException("App is not in the foreground in landscape");
        });
    }

    private void capture(String lang) throws Exception {
        if(!"true".equals(execute("document.documentElement.lang==='"+lang+"'")))execute("act('lang')");
        until("document.documentElement.lang==='"+lang+"' && document.fonts.status==='loaded' && innerWidth>innerHeight");
        painted();
        check("p.tracks.length===4 && !state && !busy && !modal && scrollY===0");
        Bitmap b=getUiAutomation().takeScreenshot();
        if(b==null||b.getWidth()<=b.getHeight())throw new IOException("Missing landscape screenshot");
        progress("Captured "+lang+" "+b.getWidth()+"x"+b.getHeight()+" viewport "+execute("[innerWidth,innerHeight]"));
        save(lang,b);
    }

    private void save(String lang,Bitmap b) throws IOException {
        ByteArrayOutputStream png=new ByteArrayOutputStream();
        if(!b.compress(Bitmap.CompressFormat.PNG,100,png))throw new IOException("Cannot encode screen");
        b.recycle();
        String encoded=Base64.encodeToString(png.toByteArray(),Base64.NO_WRAP);
        for(int i=0;i<encoded.length();i+=16384)
            progress("RHIT_PNG "+lang+" "+encoded.substring(i,Math.min(i+16384,encoded.length())));
    }

    private void tap(String action)throws Exception {
        JSONArray point=new JSONArray(execute("(()=>{const el=document.querySelector('.transport [data-a="+action+"]');"
            +"const b=el.getBoundingClientRect(),x=b.left+b.width/2,y=b.top+b.height/2;"
            +"if(el.disabled||b.bottom>document.querySelector('nav').getBoundingClientRect().top"
            +"||!el.contains(document.elementFromPoint(x,y)))return [];"
            +"return [x/innerWidth,y/innerHeight]})()"));
        if(point.length()!=2)throw new IOException("Control is not available: "+action);
        int[] xy=new int[2];
        mainThread(()->{
            WebView web=studio.web;
            if(!web.hasWindowFocus())throw new IOException("Obscured WebView");
            web.getLocationOnScreen(xy);
            xy[0]+=Math.round((float)(point.getDouble(0)*web.getWidth()));
            xy[1]+=Math.round((float)(point.getDouble(1)*web.getHeight()));
        });
        long start=SystemClock.uptimeMillis();
        for(int type:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            if(type==MotionEvent.ACTION_UP)SystemClock.sleep(50);
            MotionEvent e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),type,xy[0],xy[1],0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{sendPointerSync(e);}finally{e.recycle();}
        }
        progress("Screen tap "+action+" at "+xy[0]+","+xy[1]);
    }

    // Keep this deterministic signal check separate from the real transport taps.
    private void meterFixture() throws Exception {
        short[] data=new short[1024];
        for(int i=0;i<512;i++)data[2*i+1]=(short)Math.round(16384*Math.cos(i*Math.PI/8));
        for(int k=0;k<8;k++)studio.meter(data,512,2);
        check("JSON.parse(Native.status(false))[2].length===0");
        execute("act('tab:3')");
        check("(()=>{const s=JSON.parse(Native.status(tab===3));"
            +"if(s[1]!==50||s[2][13]!==92||s[2].length!==24)return false;"
            +"bins=s[2];clock();const b=all('#spectrum i');"
            +"return b[13].getBoundingClientRect().height>42&&b[1].getBoundingClientRect().height===0})()");
        execute("bins=[];clock();act('tab:0')");
        progress("WebView right-only fixture: hidden chart skipped, 50% peak, 92% band and correct bar heights");
    }

    private boolean nativeMeter;

    @Override public void onCreate(Bundle params){
        nativeMeter="yes".equals(params.getString("nativeMeter"));
        super.onCreate(params);
    }

    /** Capture the Android compositor while AudioTrack is advancing through the bundled demo. */
    private void nativePlayback() throws Exception {
        org.json.JSONObject song;
        try(java.io.BufferedReader input=new java.io.BufferedReader(new java.io.InputStreamReader(
                studio.getAssets().open("demo-ar.json"),"UTF-8"))){
            song=new org.json.JSONObject(input.readLine());
        }
        String id=java.util.UUID.randomUUID().toString();
        studio.library.save(song.put("id",id).toString());
        mainThread(()->{
            studio.openNative(false);
            if(!studio.nativeStudio.p.getString("id").equals(id))throw new IOException("Demo load failed");
            studio.nativeStudio.ar=true;
        });
        press("tab3");
        android.app.UiAutomation screen=getUiAutomation();
        int[] rect=new int[4];
        long end=SystemClock.elapsedRealtime()+180000;
        do{
            SystemClock.sleep(200);
            mainThread(()->{
                SpectrumView chart=studio.nativeStudio.analyzer;
                if(chart==null||!chart.hasWindowFocus()||chart.getWidth()==0)return;
                android.graphics.Rect region=new android.graphics.Rect(0,0,chart.getWidth(),chart.getHeight());
                chart.requestRectangleOnScreen(region,true);
                if(!chart.getGlobalVisibleRect(region)||region.height()!=chart.getHeight())return;
                chart.getLocationOnScreen(rect);
                rect[2]=chart.getWidth();
                rect[3]=chart.getHeight();
            });
        }while(rect[2]==0&&SystemClock.elapsedRealtime()<end);
        if(rect[2]==0)throw new IOException("Native chart obscured");
        press("review");
        boolean captured=false;
        while(SystemClock.elapsedRealtime()<end){
            SystemClock.sleep(300);
            long before=studio.position;
            if(!studio.playing)break;
            if(before<12000||!studio.lastPrepared)continue;
            Bitmap shot=screen.takeScreenshot();
            if(shot==null)continue;
            if(studio.position==before)SystemClock.sleep(90);
            if(!studio.playing||studio.position<=before){shot.recycle();continue;}
            float margin=9*studio.getResources().getDisplayMetrics().density;
            int count=0;
            for(int i=0;i<24;i++){
                int x=(int)(rect[0]+margin+(rect[2]-2*margin)*(i+.5)/24);
                int y=(int)(rect[1]+rect[3]*.7);
                int pixel=shot.getPixel(x,y);
                if(android.graphics.Color.green(pixel)>110&&android.graphics.Color.blue(pixel)>185
                        &&android.graphics.Color.red(pixel)<180)count++;
            }
            if(count>=3){
                progress("Android master screenshot during prepared playback, frames="+before+".."+studio.position
                    +", bars above threshold="+count+", size="+shot.getWidth()+"x"+shot.getHeight());
                save("spectrum",shot);captured=true;break;
            }
            shot.recycle();
        }
        settled();
        if(!captured||studio.position!=480000)throw new IOException("Incomplete prepared spectrum check");
        progress("Native demo frames="+studio.position+" underruns="+studio.underruns);
    }

    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            studio=(Studio)startActivitySync(new Intent(getTargetContext(),Studio.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).setAction("p.rhit.NATIVE"));
            if(nativeMeter){
                nativePlayback();
                result.putString("stream","RHIT SPECTRUM PASS\n");finish(-1,result);return;
            }
            mainThread(studio::openEditor);
            awaitStudio();
            String original=execute("document.documentElement.lang");
            execute("act('demo')");
            meterFixture();
            mainThread(()->studio.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            until("innerWidth>innerHeight");
            capture("en");capture("ar");
            tap("play");
            until("state==='play' || state==='prepare' || state==='review' || sec>0");
            until("!busy&&!state");
            if(studio.position<480000)throw new IOException("Incomplete playback");
            progress("Demo frames="+studio.position+" underruns="+studio.underruns);
            tap("reset");until("sec===0");
            tap("record");until("state==='record' && sec>0");
            tap("record");until("!state&&!busy");
            check("p.tracks.length===5 && !!track().file && track().frames>0 && scrollY===0");
            progress("Recorded frames="+execute("track().frames"));
            if(!original.equals(execute("document.documentElement.lang")))execute("act('lang')");
            result.putString("stream","RHIT TOUCH PASS\n");finish(-1,result);
        }catch(Throwable error){
            result.putString("stream",(nativeMeter?"RHIT SPECTRUM FAIL ":"RHIT TOUCH FAIL ")+android.util.Log.getStackTraceString(error)+"\n");
            finish(0,result);
        }
    }
}
