// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** Native session capture and playback. Independent of the WebView renderer. */
final class QuickRecorder {
    private final Studio app;
    private final Studio.Bridge bridge;
    private final boolean arabic;
    private final LinearLayout page;
    private final TextView status,time,title;
    final Button record,listen,export,snapshot,editor,projects;
    private final ProgressBar meter;
    boolean waiting;
    volatile JSONObject project;
    private final int ink=0xff161d34,blue=0xff4157ed,white=Color.WHITE,red=0xffd52550;
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(app.quick!=QuickRecorder.this || app.isDestroyed())return;
            if(app.recording || app.playing){
                long ms=app.position/48;
                time.setText(String.format(Locale.ROOT,"%02d:%02d.%02d",ms/60000,ms/1000%60,ms/10%100));
                meter.setProgress((int)(100*app.level));
            }
            page.postDelayed(this,100);
        }
    };
    private String tr(String en,String ar){return arabic?ar:en;}
    private int dp(int n){return Math.round(app.getResources().getDisplayMetrics().density*n);}
    private LinearLayout.LayoutParams layout(int height,int margin){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,height);
        params.topMargin=dp(margin);return params;
    }
    private TextView label(String value,int size,int color,int margin){
        TextView v=new TextView(app);
        v.setText(value);v.setTextColor(color);v.setTextSize(size);v.setGravity(Gravity.CENTER);
        v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        page.addView(v,layout(-2,margin));return v;
    }
    private void fill(Button v,int color){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);bg.setCornerRadius(dp(19));v.setBackground(bg);
    }
    private Button button(String name,int bg,int fg,View.OnClickListener listener){
        Button v=new Button(app);
        v.setAllCaps(false);v.setTextSize(16);v.setTextColor(fg);v.setText(name);
        v.setOnClickListener(listener);fill(v,bg);
        page.addView(v,layout(dp(54),11));return v;
    }
    QuickRecorder(Studio context,boolean failure){
        app=context;bridge=app.new Bridge();
        arabic="ar".equals(Locale.getDefault().getLanguage());
        ScrollView root=new ScrollView(app);
        root.setFillViewport(true);root.setBackgroundColor(0xfff4f5fa);
        page=new LinearLayout(app);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24),dp(24),dp(24),dp(36));
        page.setLayoutDirection(arabic?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        root.addView(page);
        label("R.Hit",23,blue,5);
        label(tr("Quick recorder","التسجيل السريع"),28,ink,12);
        if(failure)label(tr("The editor stopped. Update Android System WebView and retry. Your saved sessions remain available.",
            "توقّف المحرر. حدّث Android System WebView وأعد المحاولة. مشاريعك المحفوظة متاحة هنا."),14,ink,12);
        status=label("",15,blue,22);
        time=label("00:00.00",48,ink,4);
        time.setTextDirection(View.TEXT_DIRECTION_LTR);
        meter=new ProgressBar(app,null,android.R.attr.progressBarStyleHorizontal);
        meter.setMax(100);page.addView(meter,layout(dp(8),10));
        record=button("",red,white,v->{
            if(app.recording)stop();
            else if(!app.playing&&!app.busy&&!waiting) {
                waiting=true;update();bridge.run("record","{}");
            }
        });
        label(tr("Each recording creates a separate session.","ينشئ كل تسجيل مشروعاً مستقلاً."),13,ink,8);
        title=label("",20,ink,20);
        listen=button("",blue,white,v->{
            if(app.playing)stop();
            else if(project!=null){bridge.run("review",project.toString());update();}
        });
        projects=button(tr("Open session","فتح مشروع"),white,blue,v->choose());
        export=button(tr("Export stereo WAV","تصدير WAV ستيريو"),white,blue,v->save("wav"));
        snapshot=button(tr("Save project ZIP","حفظ المشروع ZIP"),white,blue,v->
            new android.app.AlertDialog.Builder(app).setMessage(tr("Includes the full original recordings, even trimmed or muted parts.",
             "يتضمن التسجيلات الأصلية كاملة، حتى الأجزاء المقصوصة والمكتومة."))
             .setPositiveButton(tr("Continue","متابعة"),(dialog,which)->save("project"))
             .setNegativeButton(android.R.string.cancel,null).show());
        editor=button(tr("Open full studio","فتح الاستوديو الكامل"),0xffe4e8ff,blue,v->app.openEditor());
        try {
            JSONArray entries=new JSONArray(app.library.list());
            if(entries.length()>0)load(entries.getJSONArray(0).getString(0));
        }catch(Exception e){message(e.getMessage());}
        app.show(root);update();page.post(tick);
    }
    void stop(){waiting=true;bridge.run("stop","{}");update();}
    private void save(String format){
        try {
            JSONObject doc=new JSONObject(project.toString()).put("format",format);
            waiting=true;update();bridge.run("export",doc.toString());
        } catch(Exception e){waiting=false;message(e.getMessage());update();}
    }
    private void choose(){
        try{
            JSONArray entries=new JSONArray(app.library.list());
            String[] names=new String[entries.length()];
            for(int i=0;i<names.length;i++)names[i]=entries.getJSONArray(i).getString(1);
            new android.app.AlertDialog.Builder(app).setItems(names,(dialog,index)->{
                try{load(entries.getJSONArray(index).getString(0));update();}
                catch(Exception e){message(e.getMessage());}
            }).show();
        }catch(Exception e){message(e.getMessage());}
    }
    private void load(String id)throws Exception {
        project=new JSONObject(app.library.load(id,0)).getJSONObject("p");
    }
    private void message(String text){Toast.makeText(app,text,Toast.LENGTH_LONG).show();}
    void receive(String event,Object data){
        waiting=false;
        try {
            switch(event){
                case "take":
                    JSONObject next=session((JSONObject)data,tr("Recording","تسجيل"));
                    app.library.save(next.toString());project=next;break;
                case "restored":load((String)data);break;
                case "error":message(String.valueOf(data));break;
                case "denied":message(tr("Allow microphone access to record","اسمح باستعمال الميكروفون للتسجيل"));break;
                case "saved":message(tr("Export complete","اكتمل التصدير"));break;
            }
        }catch(Exception e){message(e.getMessage());}
        update();page.postDelayed(this::update,300);
    }
    private void update(){
        boolean active=app.playing||app.recording||app.busy||waiting;
        boolean has=project!=null && project.optJSONArray("tracks").length()>0;
        status.setText(app.recording?tr("Recording","جارٍ التسجيل"):app.playing?tr("Preview","استماع"):
            active?tr("Working…","جارٍ العمل…"):tr("Ready · 48 kHz","جاهز · 48 كيلوهرتز"));
        if(!active)meter.setProgress(0);
        record.setText(app.recording?tr("Stop and save","إيقاف وحفظ"):tr("Record","تسجيل"));
        listen.setText(app.playing?tr("Stop","إيقاف"):tr("Prepare and listen","تجهيز واستماع"));
        title.setText(project==null?tr("No sessions yet","لا توجد مشاريع بعد"):project.optString("title"));
        record.setEnabled(!active||app.recording);
        listen.setEnabled((!active&&has)||app.playing);
        projects.setEnabled(!active&&project!=null);
        editor.setEnabled(!active);snapshot.setEnabled(!active&&project!=null);export.setEnabled(!active&&has);
        for(Button b:new Button[]{record,listen,export,snapshot,editor,projects})b.setAlpha(b.isEnabled()?1f:.42f);
    }

    static JSONObject session(JSONObject audio,String label)throws JSONException {
        String title=label+" "+new SimpleDateFormat("yyyy-MM-dd HH.mm.ss",Locale.ROOT).format(new Date());
        JSONObject track=new JSONObject(audio.toString());
        track.put("name",label).put("kind","mic").put("at",0).put("gain",1).put("cut",1)
            .put("group",0).put("shape",3).put("fade",.004).put("mask",4095)
            .put("auto",new JSONObject()).put("notes",new JSONArray())
            .put("fx",new JSONArray().put("gate").put("tune").put("cut").put("drive").put("comp"));
        for(String key:new String[]{"pan","send","room","gate","tune","comp","drive"})track.put(key,0);
        int bars=Math.max(1,(int)Math.ceil(track.getDouble("end")/2.5));
        return new JSONObject().put("id",UUID.randomUUID().toString()).put("title",title)
            .put("bars",bars).put("bpm",96).put("from",0).put("to",bars).put("master",1)
            .put("a",1).put("b",1).put("limit",true).put("loop",false).put("click",false)
            .put("lyrics",new JSONObject()).put("tracks",new JSONArray().put(track));
    }
}
