// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.Arrays;

/** Shared by both editors. Playback requires a tap. A second tap applies an estimate. */
final class DelayDialog {
    static final int PERMISSION=27;
    private final Studio app;
    private final boolean arabic;
    final AlertDialog dialog;
    final SeekBar slider;
    final Button test;
    final TextView status;
    private final TextView number;
    private volatile boolean cancelled;
    boolean running;
    int measured=-1,played,captured;
    private String tr(String en,String ar){return arabic?ar:en;}
    private int dp(int n){return Math.round(n*app.getResources().getDisplayMetrics().density);}
    private TextView text(LinearLayout box,int size){
        TextView v=new TextView(app);
        v.setTextSize(size);v.setTextColor(Color.rgb(30,41,64));
        v.setPadding(0,dp(6),0,dp(6));box.addView(v);return v;
    }
    private void value(int ms){
        number.setText(ms+tr(" ms advance"," ملّي ثانية للتقديم"));
    }
    DelayDialog(Studio activity,boolean ar,int initial){
        app=activity;arabic=ar;
        ScrollView scroll=new ScrollView(app);
        LinearLayout box=new LinearLayout(app);box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(ar?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        box.setPadding(dp(22),dp(14),dp(22),dp(6));box.setBackgroundColor(Color.WHITE);scroll.addView(box);
        text(box,21).setText(tr("Overdub timing","توقيت المرافقة"));
        number=text(box,18);number.setTextColor(Color.rgb(37,77,192));
        slider=new SeekBar(app);slider.setMax(500);slider.setProgress(initial);value(initial);
        slider.setContentDescription(tr("Advance in milliseconds","التقديم بالملّي ثانية"));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){}
            public void onProgressChanged(SeekBar v,int x,boolean user){value(x);}
        });
        box.addView(slider,-1,dp(46));
        text(box,14).setText(tr("Advance new microphone takes with backing. The full source stays intact. Recheck after changing audio devices.",
            "يقدّم التسجيلات الجديدة بالميكروفون مع المرافقة ويحافظ على الملف الكامل. أعد الاختبار عند تغيير جهاز الصوت."));
        text(box,14).setText(tr("Set media volume low. Remove headphones from your ears. Place one earpiece near the active microphone in a quiet room. Four short sounds will play. No test audio is saved.",
            "اخفض صوت الوسائط وانزع السماعات من أذنيك. قرّب إحداهما من الميكروفون النشط في مكان هادئ. ستسمع أربع إشارات قصيرة دون حفظ صوت الاختبار."));
        test=new Button(app);test.setAllCaps(false);box.addView(test);
        status=text(box,14);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        dialog=new AlertDialog.Builder(app).setView(scroll)
            .setPositiveButton(tr("Apply","تطبيق"),(d,w)->{
                app.getPreferences(0).edit().putInt(Studio.ADVANCE,slider.getProgress()).apply();
                if(app.web!=null)app.web.evaluateJavascript("if(modal==='audio')audioSettings()",null);
                if(app.nativeStudio!=null)app.nativeStudio.refreshDelay();
            })
            .setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnDismissListener(d->{cancelTest();if(app.delayDialog==this)app.delayDialog=null;});
        dialog.show();
        setRunning(false);
        test.setOnClickListener(v->{
            if(running){cancelTest();return;}
            if(app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                app.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},PERMISSION);return;
            }
            start();
        });
    }
    void permission(boolean granted){
        status.setText(granted?tr("Tap Measure to start.","اضغط قياس للبدء."):
            tr("Microphone access is required to measure. Manual adjustment is available.",
                "يتطلب القياس إذن الميكروفون. يمكنك التعديل يدوياً."));
    }
    private void setRunning(boolean active){
        running=active;
        slider.setEnabled(!active);dialog.setCancelable(!active);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!active);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!active);
        test.setText(active?tr("Stop test","إيقاف الاختبار"):tr("Measure delay","قياس التأخير"));
    }
    void cancelTest(){cancelled=true;}
    void close(){cancelTest();dialog.dismiss();}
    private void start(){
        if(app.busy||app.recording||app.playing||!app.visible||app.link!=null)return;
        app.busy=true;app.awake(true);measured=-1;captured=played=0;cancelled=false;
        setRunning(true);status.setText(tr("Listening for four pulses…","جارٍ التقاط الإشارات الأربع…"));
        app.jobs.execute(()->{
            int result=-1;
            try{
                DelayProbe probe=new DelayProbe();
                short[] input=new short[DelayProbe.CAPTURE];
                try{
                    if(capture(probe.stereo(),input)&&!cancelled)result=probe.measure(input);
                }finally{Arrays.fill(input,(short)0);}
            }catch(Exception e){android.util.Log.w("RHit","Delay test unavailable",e);}
            final int frames=result;
            app.runOnUiThread(()->{
                app.busy=false;app.awake(false);
                if(app.isDestroyed()||!dialog.isShowing())return;
                setRunning(false);
                if(cancelled)status.setText(tr("Test stopped. Setting unchanged.","توقف الاختبار دون تغيير الإعداد."));
                else if(frames<0)status.setText(tr("No consistent return. Check the microphone and try again. Setting unchanged.",
                    "لم تصل الإشارات بتوقيت ثابت. افحص الميكروفون وأعد المحاولة. لم يتغير الإعداد."));
                else{
                    measured=frames;slider.setProgress((frames+24)/48);
                    status.setText(tr("Four pulses matched. Tap Apply to use this estimate.",
                        "تطابقت الإشارات الأربع. اضغط تطبيق لاستخدام التقدير."));
                }
            });
        });
    }
    private boolean capture(short[] stereo,short[] input)throws IOException{
        AudioTrack track=Backing.create(stereo.length*2,AudioTrack.MODE_STATIC);
        AudioRecord mic=null;
        try{
            if(cancelled||track.write(stereo,0,stereo.length)!=stereo.length)return false;
            mic=Studio.microphone(true);
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            if(cancelled)return false;
            mic.startRecording();
            if(cancelled||mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)return false;
            track.play();
            long until=SystemClock.elapsedRealtime()+10000;
            int count=0;
            while(count<input.length&&!cancelled&&SystemClock.elapsedRealtime()<until){
                int n=mic.read(input,count,Math.min(512,input.length-count),AudioRecord.READ_NON_BLOCKING);
                if(n<0)return false;
                if(n==0)SystemClock.sleep(3);
                count+=n;
            }
            captured=count;played=track.getPlaybackHeadPosition();
            return !cancelled&&count==input.length&&played>=DelayProbe.PLAY
                &&track.getUnderrunCount()==0;
        }finally{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
            try{track.release();}finally{if(mic!=null)mic.release();}
        }
    }
}
