// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;
import static android.view.ViewGroup.LayoutParams.*;

/** Local Android editor, sharing the same SQLite revisions and audio bridge as the WebView. */
final class NativeStudio {
    interface Action {void run()throws Exception;}
    interface Pick {void run(int i)throws Exception;}
    interface Apply {void run(String[] text)throws Exception;}
    static final int INK=0xff151d34,GRAY=0xff5c6981,BLUE=0xff384edc,PALE=0xffe5ebff,
        WHITE=Color.WHITE,RED=0xffcd254b,PAPER=0xfff4f6fc;
    static final String[] kinds={"keys","kit","bass","pad","moog","sine","exp"};
    static final int[] accents={0xff644cd4,0xffd75225,0xff008674,0xffce3572,0xffae6020,0xff2077c4,0xff048297};
    final Studio app;
    final Studio.Bridge bridge;
    final LinearLayout root,nav;
    final ScrollView scroll;
    final ArrayList<TrackView> strips=new ArrayList<>();
    private TextView timer,status,transport,record;
    private ProgressBar level;
    private View peaks;
    volatile SpectrumView analyzer;
    boolean ar,backing,waiting,preview,starting,stopping,prepareBacking=true;
    private int rev,max,tab,index,bar,octave=4,monitor;
    private JSONArray clipboard;
    private double position,length=1.8,velocity=.8;
    private String pending="";
    private boolean usbPanel,desktopInput;
    private long last;
    volatile JSONObject p;
    private int dp(int n){return Math.round(n*app.getResources().getDisplayMetrics().density);}
    private String tr(String en,String arabic){return ar?arabic:en;}
    private String fmt(String format,Object... x){return String.format(Locale.US,format,x);}
    private static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
    private JSONArray tracks(){return p.optJSONArray("tracks");}
    private JSONObject track(){return tracks().optJSONObject(index);}
    private double duration(){return p.optInt("bars")*240./p.optInt("bpm");}
    private boolean running(){return app.recording||app.playing;}
    boolean locked(){return waiting||stopping||starting||running()||app.busy;}
    private void message(String s){Toast.makeText(app,s,Toast.LENGTH_LONG).show();}
    private void attempt(Action action){
        if(app.nativeStudio!=this)return;
        try{action.run();}catch(Exception ex){
            android.util.Log.w("RHit","Native action",ex);
            message(ex.getMessage()==null?tr("Invalid value","قيمة غير صالحة"):ex.getMessage());
            if(p!=null)try{load(p.getString("id"),0);draw(false);}catch(Exception ignored){}
        }
    }
    private void idle(Action action)throws Exception{
        if(locked()){message(tr("Stop audio first","أوقف الصوت أولاً"));return;}
        action.run();
    }
    private LinearLayout column(){LinearLayout v=new LinearLayout(app);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private <T extends View> T add(LinearLayout parent,T v,int height,int top){
        boolean row=parent.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?0:MATCH_PARENT,height,row?1:0);
        lp.topMargin=dp(top);if(row&&parent.getChildCount()>0)lp.setMarginStart(dp(5));
        parent.addView(v,lp);return v;
    }
    private LinearLayout row(LinearLayout box,int top){
        LinearLayout line=new LinearLayout(app);
        line.setGravity(Gravity.CENTER_VERTICAL);
        return add(box,line,WRAP_CONTENT,top);
    }
    private GradientDrawable bg(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setCornerRadius(dp(radius));d.setColor(color);return d;
    }
    private LinearLayout card(LinearLayout box){
        LinearLayout panel=add(box,column(),WRAP_CONTENT,12);
        panel.setPadding(dp(14),dp(13),dp(14),dp(14));
        panel.setBackground(bg(WHITE,20));return panel;
    }
    private TextView label(LinearLayout box,String name,int size,int color,int top){
        TextView v=add(box,new TextView(app),WRAP_CONTENT,top);
        v.setText(name);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        v.setTypeface(Typeface.create("sans-serif-medium",0));return v;
    }
    private TextView button(LinearLayout box,String tag,String text,int color,int ink,Action action){
        TextView v=label(box,text,14,ink,0);
        v.setTag(tag);v.setBackground(bg(color,15));v.setMinHeight(dp(46));v.setPadding(dp(5),dp(7),dp(5),dp(7));
        v.setGravity(Gravity.CENTER);v.setFocusable(true);
        v.setOnClickListener(b->attempt(action));return v;
    }
    private TextView btn(LinearLayout b,String tag,String name,Action f){
        return button(b,tag,name,PALE,BLUE,()->idle(f));
    }
    private void menu(String name,String[] entries,Pick callback){
        new AlertDialog.Builder(app).setTitle(name).setItems(entries,(dlg,i)->attempt(()->idle(()->callback.run(i))))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void form(String name,String[] fields,String[] values,boolean numeric,Apply apply){
        LinearLayout page=column();page.setPadding(dp(20),0,dp(20),dp(12));
        EditText[] inputs=new EditText[fields.length];
        for(int i=0;i<inputs.length;i++){
            label(page,fields[i],14,GRAY,12);
            EditText v=inputs[i]=add(page,new EditText(app),WRAP_CONTENT,0);
            v.setInputType(numeric?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL:
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            if(numeric)v.setTextDirection(View.TEXT_DIRECTION_LTR);
            v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(numeric?12:240)});
            v.setText(values[i]);v.setSelectAllOnFocus(true);v.setTag("field"+i);
        }
        ScrollView body=new ScrollView(app);body.addView(page);
        AlertDialog d=new AlertDialog.Builder(app).setTitle(name).setView(body)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Apply","تطبيق"),null).show();
        d.getButton(-1).setOnClickListener(v->{
            String[] out=new String[inputs.length];
            for(int i=0;i<inputs.length;i++)out[i]=inputs[i].getText().toString().trim();
            try{apply.run(out);d.dismiss();}
            catch(Exception e){message(tr("Check these values","تحقّق من القيم"));}
        });
    }
    private int integer(String s,int low,int high){
        int n=Integer.parseInt(s);if(n<low||n>high)throw new IllegalArgumentException();return n;
    }
    private void rename(JSONObject doc,String key,String desc){
        form(desc,new String[]{desc},new String[]{doc.optString(key)},false,v->{
            if(v[0].isEmpty())throw new IllegalArgumentException();
            doc.put(key,v[0]);commit();
        });
    }
    NativeStudio(Studio owner)throws Exception{
        app=owner;bridge=app.new Bridge();
        ar=app.getPreferences(0).getBoolean("nativeArabic",Locale.getDefault().getLanguage().equals("ar"));
        root=column();root.setBackgroundColor(PAPER);
        scroll=add(root,new ScrollView(app),0,0);
        ((LinearLayout.LayoutParams)scroll.getLayoutParams()).weight=1;
        nav=row(root,0);nav.setPadding(dp(8),dp(8),dp(8),dp(9));nav.setBackgroundColor(WHITE);
        JSONArray entries=new JSONArray(app.library.list());
        if(entries.length()>0)load(entries.getJSONArray(0).getString(0),0);else create(true);
        draw(true);app.show(root);root.post(this::tick);
    }
    private void create(boolean demo)throws Exception{
        JSONObject next=Arrangement.create(tr("New session","جلسة جديدة"));
        if(demo)try(BufferedReader in=new BufferedReader(new InputStreamReader(
            app.getAssets().open(ar?"demo-ar.json":"demo-en.json"),"UTF-8"))){
            next=new JSONObject(in.readLine()).put("id",next.getString("id"));
        }
        p=next;reset();save();
    }
    private void reset(){tab=index=bar=0;position=0;last=0;}
    private void load(String id,int delta)throws Exception{
        JSONObject state=new JSONObject(app.library.load(id,delta));
        p=state.getJSONObject("p");rev=state.getInt("rev");max=state.getInt("max");
        index=clamp(index,0,Math.max(0,tracks().length()-1));
        bar=clamp(bar,0,p.getInt("bars")-1);position=Math.min(position,duration());
    }
    private void save()throws Exception{
        rev=max=Integer.parseInt(app.library.save(p.toString()));
    }
    private void commit()throws Exception{
        try{save();}catch(Exception e){load(p.getString("id"),0);draw(false);throw e;}
        draw(false);
    }
    private void history(int delta)throws Exception{
        if(rev+delta<1||rev+delta>max)return;
        load(p.getString("id"),delta);draw(false);
    }
    void draw(boolean resetScroll)throws Exception{
        int y=resetScroll?0:scroll.getScrollY();
        scroll.removeAllViews();nav.removeAllViews();strips.clear();analyzer=null;
        root.setLayoutDirection(ar?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        LinearLayout body=column();body.setPadding(dp(16),dp(10),dp(16),dp(23));scroll.addView(body);
        LinearLayout top=row(body,0);
        label(top,"R.Hit",23,BLUE,0);
        TextView undo=btn(top,"undo",tr("Undo","تراجع"),()->history(-1));
        TextView redo=btn(top,"redo",tr("Redo","إعادة"),()->history(1));
        undo.setAlpha(rev>1?1:.4f);redo.setAlpha(rev<max?1:.4f);
        btn(top,"menu",tr("More","المزيد"),this::options);
        TextView title=button(body,"projects",p.optString("title")+"  ⌄",PAPER,INK,()->idle(this::projects));
        title.setTextSize(21);title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout panel=card(body);
        GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff233cc1,0xff5d4cd7,0xff785cdd});
        gradient.setCornerRadius(dp(22));panel.setBackground(gradient);
        status=label(panel,"",13,WHITE,0);status.setGravity(Gravity.CENTER);
        timer=label(panel,"",tab==0?44:30,WHITE,0);timer.setGravity(Gravity.CENTER);
        timer.setTextDirection(View.TEXT_DIRECTION_LTR);
        peaks=add(panel,new View(app){
            final int[] columns=new int[128];
            final Paint pencil=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                InputMeter meter=app.inputMeter;
                if(meter==null)return;
                meter.copyHistory(columns);
                float unit=getWidth()/128f,mid=getHeight()*.5f;
                pencil.setStrokeCap(Paint.Cap.ROUND);pencil.setStrokeWidth(unit*.62f);
                for(int i=0;i<128;i++){
                    int x=columns[i];
                    float h=Math.max(.5f,(mid-2)*x/32768),at=(i+.5f)*unit;
                    pencil.setColor(x>=32767?0xffff9386:0xffa7fff1);
                    c.drawLine(at,mid-h,at,mid+h,pencil);
                }
            }
        },dp(60),4);
        level=add(panel,new ProgressBar(app,null,android.R.attr.progressBarStyleHorizontal),dp(6),5);
        level.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff76f4db));
        LinearLayout buttons=row(panel,11);
        transport=button(buttons,"play","",WHITE,BLUE,this::play);
        record=button(buttons,"record","",RED,WHITE,this::record);
        button(buttons,"tempo",p.optInt("bpm")+" BPM",0x33ffffff,WHITE,()->idle(this::tempo));
        if(usbPanel||app.link!=null)usbControls(body);
        String[] tabs={tr("Tracks","المسارات"),tr("Edit","تحرير"),tr("Mix","مزج"),tr("Export","تصدير")};
        for(int i=0;i<tabs.length;i++){
            final int page=i;
            button(nav,"tab"+i,tabs[i],tab==i?BLUE:WHITE,tab==i?WHITE:GRAY,()->{
                if(locked()&&!app.playing)return;
                tab=page;draw(true);
            });
        }
        switch(tab){
            case 0:timeline(body);break;
            case 1:edit(body);break;
            case 2:mix(body);break;
            case 3:master(body);break;
        }
        update();scroll.post(()->scroll.scrollTo(0,y));
    }
    private void usbControls(LinearLayout body){
        LinearLayout box=card(body);
        label(box,"USB  ·  JACK / PipeWire",16,INK,0);
        if(app.link==null){
            if(desktopInput)label(box,tr("USB disconnected. Choose an input before recording again.",
                "انقطع USB. اختر مصدر الصوت قبل بدء تسجيل جديد."),14,RED,5);
            label(box,tr("Start bridge/run.sh on a trusted Linux computer with USB debugging. Playback sends the stereo mix until you disconnect or leave R.Hit. The microphone stays on this device.",
                "شغّل bridge/run.sh على حاسوب لينكس موثوق مع تصحيح USB. ينتقل المزيج الستيريو عند التشغيل حتى تفصل الاتصال أو تغادر التطبيق. يبقى صوت الميكروفون على الهاتف."),14,GRAY,6);
            LinearLayout actions=row(box,10);
            btn(actions,"usbCancel",desktopInput?tr("Use microphone","استعمل الميكروفون"):tr("Cancel","إلغاء"),()->{
                usbPanel=false;desktopInput=false;draw(false);
            });
            button(actions,"usbConnect",tr("Connect","اتصال"),BLUE,WHITE,()->idle(()->run("connect",new JSONObject())));
            return;
        }
        label(box,tr("Recording source","مصدر التسجيل"),14,GRAY,5);
        LinearLayout sources=row(box,8);
        for(int i=0;i<2;i++){
            boolean desktop=i==1,selected=desktopInput==desktop;
            String text=desktop?tr("Desktop","الحاسوب"):tr("Microphone","الميكروفون");
            button(sources,desktop?"usbDesktop":"usbMic",(selected?"✓  ":"")+text,
                selected?BLUE:PALE,selected?WHITE:BLUE,()->idle(()->{
                    if(app.link==null)return;
                    desktopInput=desktop;draw(false);
                })).setSelected(selected);
        }
        label(box,desktopInput?tr("Record the mono RHit:record port. Mix output stays live.",
            "التسجيل من منفذ RHit:record الأحادي. يستمر إرسال المزيج مباشرة."):
            tr("Mix output connected. Recording uses the device microphone.",
            "إرسال المزيج متصل. التسجيل من ميكروفون الهاتف."),13,GRAY,7);
        btn(row(box,7),"usbDisconnect",tr("Disconnect USB","فصل USB"),()->{desktopInput=false;app.unlink();});
    }
    private void tick(){
        if(app.nativeStudio!=this||app.isDestroyed())return;
        if(running()){last=app.position;update();}
        root.postDelayed(this::tick,95);
    }
    private void update(){
        String state=stopping||waiting?tr("Working…","جارٍ العمل…"):
            app.preparingBacking?tr("Preparing backing…","تجهيز المرافقة…"):
            app.recording?tr("Recording","تسجيل"):starting?tr("Preparing audio…","تجهيز الصوت…"):
            app.playing?tr("Playing","تشغيل"):tr("Ready","جاهز");
        peaks.setVisibility(app.recording&&!app.preparingBacking?View.VISIBLE:View.GONE);
        InputMeter meter=app.inputMeter;
        if(app.recording&&!app.preparingBacking&&meter!=null){
            peaks.invalidate();
            status.setText((meter.rails>0?tr("Full scale","بلغ الحد الأقصى"):tr("Input peak","ذروة الإدخال"))
                +"  ·  "+InputMeter.db(meter.peak));
        }else status.setText(state+"  ·  48 kHz"+(p.optBoolean("loop")?"  ↻":""));
        long cs=running()?last/480:(long)(position*100);
        timer.setText(fmt("%02d:%02d.%02d",cs/6000,cs/100%60,cs%100));
        transport.setText(running()?tr("Stop","إيقاف"):tr("Play","تشغيل"));
        record.setText(app.preparingBacking?tr("Cancel","إلغاء"):app.recording?tr("Save","حفظ"):desktopInput?tr("Record USB","تسجيل USB"):tr("Record","تسجيل"));
        level.setProgress(running()?(int)Math.round(100*app.level):0);
        if(analyzer!=null)analyzer.refresh(running()?app.spectrum:null);
        for(TrackView s:strips){s.cursor=running()?last/48000.:position;s.invalidate();}
    }
    void stop(){if(running()){stopping=true;bridge.run("stop","{}");update();}}
    private void play()throws Exception{
        if(running()){stop();return;}
        if(locked()||tracks().length()==0)return;
        if(position>=duration())position=0;
        if(p.optBoolean("loop")&&(position<p.optInt("from")*240./p.optInt("bpm")||
            position>=p.optInt("to")*240./p.optInt("bpm")))position=p.optInt("from")*240./p.optInt("bpm");
        last=(long)(position*48000);
        JSONObject request=new JSONObject(p.toString()).put("sec",position).put("adaptive",true);
        bridge.run("play",request.toString());update();
    }
    void refreshDelay(){attempt(()->draw(false));}
    private void record()throws Exception{
        if(app.recording){stop();return;}
        if(locked())return;
        if(position>=duration())position=0;
        JSONObject request=new JSONObject(p.toString()).put("sec",position).put("backing",backing).put("prepareBacking",prepareBacking).put("monitor",monitor).put("ar",ar);
        if(desktopInput&&app.link==null){
            message(tr("Reconnect USB before recording","أعد توصيل USB قبل التسجيل"));return;
        }
        request.put("usb",desktopInput);
        request.put("captureOffset",backing&&!desktopInput?bridge.advance(0)/1000.:0);
        last=(long)(position*48000);run("record",request);
    }
    private void run(String what,JSONObject data){
        pending=what;waiting=true;update();bridge.run(what,data.toString());
    }
    private void add(JSONObject t)throws Exception{
        index=tracks().length();tracks().put(t);Arrangement.fit(p);
    }
    void receive(String event,Object data){
        attempt(()->{
            if(event.equals("linked")||event.equals("disconnected")||event.equals("linkFailed")){
                // Losing the link during a take must not clear its pending save.
                if(pending.equals("connect")){waiting=false;pending="";}
                // Keep an interrupted desktop input armed until the user reconnects
                // or explicitly switches back. Record must not open the microphone.
                usbPanel=app.link==null&&(desktopInput||event.equals("linkFailed"));
                if(event.equals("linkFailed"))message(tr("USB unavailable. Check the desktop bridge.","USB غير متاح. تحقق من اتصال الحاسوب."));
                if(event.equals("disconnected"))message(tr("USB disconnected · dropped blocks ","فُصل USB · الكتل المفقودة ")+data);
                draw(false);return;
            }
            String kind=pending;
            waiting=starting=stopping=false;pending="";
            switch(event){
                case "preparing":preview=starting=true;update();return;
                case "reviewing":preview=true;update();return;
                case "preparingBacking":case "recording":update();return;
                case "captureCancelled":break;
                case "committed":
                    load((String)data,0);index=tracks().length()-1;
                    position=track().optDouble("at");tab=0;
                    if(track().optLong("desktopMissing")>0)message(tr("USB audio was lost. Check the gaps in this take.","فُقد جزء من صوت USB. راجع الفجوات في التسجيل."));
                    else if(track().optBoolean("checkTiming"))message(tr("Check take timing before mixing.","راجع توقيت التسجيل قبل المزج."));
                    else if(track().optLong("fullScale")>0)message(tr("Input reached full scale. Check the take.","بلغ الإدخال الحد الأقصى. راجع التسجيل."));
                    break;
                case "stopped":
                    position=Boolean.TRUE.equals(data)?0:app.position/48000.;preview=false;break;
                case "clean":case "slices":case "correct":case "take":{
                    boolean processed=!event.equals("take")&&track()!=null;
                    String name=processed?track().optString("name")+" · "+
                        (event.equals("slices")?"ARA":event.equals("correct")?"AI":"Clean"):tr("Take ","تسجيل ")+(tracks().length()+1);
                    JSONObject t=Arrangement.track("mic",name,(JSONObject)data);
                    double at=processed?track().optDouble("at"):kind.equals("import")?0:position;
                    if(processed){track().put("mute",true);if(track().optBoolean("solo"))t.put("solo",true);}
                    t.put("at",at);add(t);position=at;tab=0;save();break;
                }
                case "notes":{
                    JSONArray notes=(JSONArray)data;
                    if(notes.length()==0){message(tr("No notes detected","لم يتم اكتشاف نوتات"));break;}
                    JSONObject t=Arrangement.track("keys",track().optString("name")+" · MIDI",null);
                    double offset=track().optDouble("at")*p.getInt("bpm")/15;
                    for(int i=0;i<notes.length();i++){
                        JSONArray n=notes.getJSONArray(i);n.put(0,n.getDouble(0)+offset);
                    }
                    add(t.put("notes",notes));
                    bar=clamp((int)(notes.getJSONArray(0).getDouble(0)/16),0,p.getInt("bars")-1);
                    octave=clamp(notes.getJSONArray(0).getInt(1)/12-1,0,8);tab=1;save();break;
                }
                case "loudness":loudness((JSONObject)data);break;
                case "restored":reset();load((String)data,0);break;
                case "denied":message(tr("Allow microphone access to record","اسمح بالميكروفون للتسجيل"));break;
                case "headphones":monitor=0;message(tr("Connect wired headphones","اربط سماعات سلكية"));break;
                case "saved":message(tr("Export complete","اكتمل التصدير"));break;
                case "error":preview=false;message(String.valueOf(data));break;
                case "editFailed":message(tr("Restart playback to hear this edit","أعد التشغيل لسماع التعديل"));break;
            }
            draw(false);
        });
    }
    private void projects()throws Exception{
        JSONArray all=new JSONArray(app.library.list());
        String[] titles=new String[all.length()+4];
        titles[0]=tr("New session","جلسة جديدة");titles[1]=tr("New demo","مشروع تجريبي");
        titles[2]=tr("Restore project ZIP","استعادة مشروع ZIP");titles[3]=tr("Rename session","تغيير اسم المشروع");
        for(int i=0;i<all.length();i++){
            JSONArray item=all.getJSONArray(i);
            titles[i+4]=(item.getString(0).equals(p.getString("id"))?"✓  ":"")+item.getString(1);
        }
        menu(tr("Projects","المشاريع"),titles,i->{
            switch(i){
                case 0:case 1:create(i==1);break;
                case 2:run("restore",new JSONObject());return;
                case 3:rename(p,"title",titles[i]);return;
                default:reset();load(all.getJSONArray(i-4).getString(0),0);
            }
            draw(true);
        });
    }
    private void options(){
        menu("R.Hit",new String[]{tr("Audio settings","إعدادات الصوت"),tr("Quick recorder","التسجيل السريع"),
            tr("WebView editor","محرر WebView"),tr("العربية","English"),tr("Open-source notices","المصادر والتراخيص"),"USB · JACK / PipeWire"},i->{
            switch(i){
                case 0:
                    String stats=app.lastMixTracks==0?"":fmt("%d  ·  %s  %d",app.lastMixTracks,
                        tr("Output underruns","انقطاعات الصوت"),app.underruns);
                    menu(tr("Headphone monitor","مراقبة بالسماعات")+"\n"+stats,new String[]{
                        tr("Off","إيقاف"),tr("Dry · wired only","أصلي · سماعات سلكية"),tr("Live mono tune · wired only","ضبط نغمة مباشر · سماعات سلكية")},m->monitor=m);
                    break;
                case 1:app.openRecorder(false);break;
                case 2:app.openEditor();break;
                case 3:ar=!ar;app.getPreferences(0).edit().putBoolean("nativeArabic",ar).apply();draw(true);break;
                case 5:usbPanel=true;draw(true);break;
                case 4:
                    String[] files=app.getAssets().list("licenses");
                    menu(tr("Licenses","التراخيص"),files,j->{
                        StringBuilder s=new StringBuilder();
                        try(BufferedReader in=new BufferedReader(new InputStreamReader(app.getAssets().open("licenses/"+files[j]),"UTF-8"))){
                            String line;while((line=in.readLine())!=null)s.append(line).append('\n');
                        }
                        new AlertDialog.Builder(app).setTitle(files[j]).setMessage(s.toString()).setPositiveButton(android.R.string.ok,null).show();
                    });
            }
        });
    }
    private void tempo(){
        form(tr("Session","الجلسة"),new String[]{"BPM · 40–240",tr("Bars","الموازير"),tr("Loop start","بداية الحلقة"),tr("Loop end","نهاية الحلقة")},
            new String[]{""+p.optInt("bpm"),""+p.optInt("bars"),""+(p.optInt("from")+1),""+p.optInt("to")},true,v->{
                int bpm=integer(v[0],40,240),bars=integer(v[1],1,100000);
                int from=integer(v[2],1,bars),to=integer(v[3],from,bars);
                p.put("bpm",bpm).put("bars",bars).put("from",from-1).put("to",to);
                bar=Math.min(bar,bars-1);position=Math.min(position,duration());commit();
            });
    }
    private void chooseTrack(){
        if(tracks().length()==0){instruments();return;}
        String[] names=new String[tracks().length()];
        for(int i=0;i<names.length;i++)names[i]=(i==index?"✓  ":"")+tracks().optJSONObject(i).optString("name");
        menu(tr("Tracks","المسارات"),names,i->{index=i;draw(true);});
    }
    private void instruments(){
        String[] list=ar?new String[]{"بيانو","طبول","بيس","سن ناعم","سن مركّب","موجة جيبية","موجة أسية","استيراد WAV"}:
            new String[]{"Keys","Drums","Bass","Soft saw","Moog saw","Sine","Exponential","Import WAV"};
        menu(tr("Add a track","إضافة مسار"),list,i->{
            if(i==kinds.length){run("import",new JSONObject());return;}
            add(Arrangement.track(kinds[i],list[i],null));bar=0;tab=1;save();draw(true);
        });
    }
    private void toggle(LinearLayout line,JSONObject t,String key,String text){
        boolean on=t.optBoolean(key);
        button(line,key,(on?"✓ ":"")+text,on?BLUE:PALE,on?WHITE:BLUE,()->idle(()->{t.put(key,!on);commit();}));
    }
    private void timeline(LinearLayout body)throws Exception{
        LinearLayout modes=row(body,10);
        btn(modes,"home","|◀  0:00",()->{position=0;update();});
        toggle(modes,p,"loop",tr("Loop","حلقة"));toggle(modes,p,"click",tr("Click","إيقاع"));
        LinearLayout head=row(body,15);label(head,tr("Tracks  ","المسارات  ")+tracks().length(),20,INK,0);
        button(head,"add",tr("+  Add track","+  مسار"),BLUE,WHITE,()->idle(this::instruments));
        for(int i=0;i<tracks().length();i++){
            final int k=i;JSONObject t=tracks().getJSONObject(i);
            LinearLayout box=card(body);
            int color=t.optBoolean("mute")?GRAY:accents[i%accents.length];
            TextView name=button(box,"lane"+i,fmt("%02d    ",i+1)+t.optString("name")+"   ›",WHITE,INK,
                ()->idle(()->{index=k;tab=1;draw(true);}));
            name.setTextSize(17);name.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);
            TrackView strip=add(box,new TrackView(app,p,t,color,x->{if(!locked()){position=x;update();}}),dp(52),0);
            strips.add(strip);
            LinearLayout actions=row(box,7);
            toggle(actions,t,"mute",tr("Mute","كتم"));toggle(actions,t,"solo",tr("Solo","منفرد"));
            btn(actions,"mix"+i,tr("Mix","مزج"),()->{index=k;tab=2;draw(true);});
        }
        LinearLayout config=row(body,11);
        button(config,"backing",(backing?"✓  ":"")+tr("Play backing while recording","تشغيل المرافقة عند التسجيل"),WHITE,BLUE,()->idle(()->{
            backing=!backing;draw(false);
        }));
        if(app.link==null&&!usbPanel)
            btn(row(body,8),"usbOpen","USB · JACK / PipeWire",()->{usbPanel=true;draw(true);});
        if(backing&&app.link!=null){
            label(body,tr("USB uses live backing. Disconnect to prepare a backing track.",
                "المرافقة مباشرة مع USB. افصل الاتصال لتجهيزها مسبقاً."),13,GRAY,6);
        }else if(backing){
            button(row(body,8),"prepareBacking",(prepareBacking?"✓  ":"")+tr("Prepare backing first","تجهيز المرافقة أولاً"),
                WHITE,BLUE,()->idle(()->{prepareBacking=!prepareBacking;draw(false);}));
            btn(row(body,8),"delay",tr("Overdub timing","توقيت المرافقة")+"  ·  "+bridge.advance(0)+" ms",
                ()->bridge.run("delay",new JSONObject().put("ar",ar).toString()));
            label(body,prepareBacking?tr("Use headphones. Capture starts after preparation.","استعمل السماعات. يبدأ التسجيل بعد التجهيز."):
                tr("Use headphones. Tracks will mix live.","استعمل السماعات. سيتم المزج مباشرة."),13,GRAY,6);
        }
    }
    private void slider(LinearLayout parent,JSONObject target,String key,String name,double lo,double hi,double def){
        double initial=target.optDouble(key,def);
        TextView caption=label(parent,fmt("%s    %.2f",name,initial),14,INK,10);
        SeekBar v=add(parent,new SeekBar(app),dp(40),0);v.setTag("slider-"+key);v.setMax(1000);
        v.setContentDescription(name);v.setProgress((int)Math.round(1000*(initial-lo)/(hi-lo)));
        v.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            double value=initial;
            public void onStartTrackingTouch(SeekBar bar){}
            public void onProgressChanged(SeekBar bar,int x,boolean user){
                if(user){value=lo+x*(hi-lo)/1000;caption.setText(fmt("%s    %.2f",name,value));}
            }
            public void onStopTrackingTouch(SeekBar bar){
                attempt(()->{
                    if(locked()&&(!app.playing||app.recording||starting||preview||stopping)){
                        message(tr("Stop audio first","أوقف الصوت أولاً"));draw(false);return;
                    }
                    target.put(key,value);save();
                    if(app.playing)bridge.run("edit",p.toString());
                    draw(false);
                });
            }
        });
    }
    private boolean selected(LinearLayout box){
        if(track()==null){btn(row(box,12),"add",tr("+  Add track","+  مسار"),this::instruments);return false;}
        btn(row(box,12),"select",track().optString("name")+"  ⌄",this::chooseTrack);
        return true;
    }
    private void edit(LinearLayout box)throws Exception{
        if(!selected(box))return;
        JSONObject t=track();
        if(t.has("file"))audioTools(box,t);else piano(box,t);
        LinearLayout end=row(box,14);
        btn(end,"rename",tr("Rename","تسمية"),()->rename(t,"name",tr("Track name","اسم المسار")));
        btn(end,"duplicate",tr("Duplicate","تكرار"),()->{add(new JSONObject(t.toString()));commit();});
        button(end,"remove",tr("Remove","حذف"),WHITE,RED,()->idle(()->{
            new AlertDialog.Builder(app).setTitle(tr("Remove track?","حذف المسار؟")).setMessage(t.optString("name"))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,i)->attempt(()->{
                    tracks().remove(index);index=Math.max(0,index-1);tab=0;commit();
                })).show();
        }));
    }
    private void audioTools(LinearLayout box,JSONObject t)throws Exception{
        LinearLayout clip=card(box);
        label(clip,tr("Clip position","موضع المقطع"),18,INK,0);
        strips.add(add(clip,new TrackView(app,p,t,BLUE,x->{if(!locked()){position=x;update();}}),dp(92),8));
        label(clip,fmt("%.3f – %.3f s     ·     +%.3f s",t.getDouble("trim"),t.getDouble("end"),t.getDouble("at")),14,GRAY,8);
        if(t.optBoolean("checkTiming"))label(clip,t.optInt("timingChecks",3)<3?
            tr("Too few timing readings. Check this take against the backing.",
               "قياسات التوقيت غير كافية. راجع موضع المقطع مع المرافقة."):
            tr("Timing varied during capture. Check this take against the backing.",
            "تغيّر التوقيت أثناء التسجيل. راجع موضع المقطع مع المرافقة."),14,RED,8);
        if(t.optLong("desktopMissing")>0){
            double gap=t.optLong("desktopFirstGap")/48000.;
            double ms=t.optLong("desktopMissing")*512/48.;
            label(clip,tr("USB input gap at ","فجوة في إدخال USB عند ")+fmt("%.3f s",gap)+
                tr(" · total silence inserted "," · إجمالي الصمت المُضاف ")+fmt("%.1f ms",ms),14,RED,8);
        }
        if(t.has("samplePeak")){
            long rails=t.optLong("fullScale");
            label(clip,tr("Source peak","ذروة المصدر")+"  ·  "+InputMeter.db(t.optInt("samplePeak"))+
                (rails==0?"":"  ·  "+rails+tr(" full-scale samples"," عينة عند الحد الأقصى")),14,rails==0?GRAY:RED,6);
        }
        LinearLayout tools=row(clip,8);
        btn(tools,"trim",tr("Trim & move","قص ونقل"),()->{
            form(tr("Time in seconds","الوقت بالثواني"),new String[]{tr("In","بداية"),tr("Out","نهاية"),tr("Position","موضع")},
                new String[]{t.optString("trim"),t.optString("end"),t.optString("at")},true,v->{
                    double start=Double.parseDouble(v[0]),end=Double.parseDouble(v[1]),at=Double.parseDouble(v[2]);
                    if(!(start>=0&&end<=t.getLong("frames")/48000.&&Math.round(end*48000)>Math.round(start*48000)&&at>=0&&at<86400))
                        throw new IllegalArgumentException();
                    t.put("trim",start).put("end",end).put("at",at);position=at;Arrangement.fit(p);commit();
                });
        });
        btn(tools,"split",tr("Split here","فصل هنا"),()->{index=Arrangement.split(p,index,position);commit();});
        slider(clip,t,"fade",tr("Edge fade · s","تدرّج الحواف · ث"),0,2,.004);
        LinearLayout ai=card(box);
        label(ai,tr("Process a copy","معالجة نسخة"),18,INK,0);
        label(ai,tr("The original take stays on this device.","يبقى التسجيل الأصلي على الجهاز."),13,GRAY,4);
        LinearLayout pitch=row(ai,12),other=row(ai,8);
        btn(pitch,"notes",tr("To MIDI","تحويل إلى نوتات"),()->run("notes",new JSONObject().put("track",t).put("bpm",p.getInt("bpm"))));
        btn(pitch,"correct",tr("Correct pitch","تصحيح النغمة"),()->run("correct",new JSONObject().put("track",t).put("bpm",p.getInt("bpm"))));
        btn(other,"clean",tr("Denoise","إزالة الضجيج"),()->run("clean",new JSONObject().put("track",t).put("strength",.65)));
        btn(other,"ara","ARA2",()->menu(tr("Arrange four slices","ترتيب أربع شرائح"),new String[]{"4  3  2  1","3  1  4  2","1  1  3  4"},
            i->run("slices",new JSONObject().put("track",t).put("order",new JSONArray(new String[]{"[3,2,1,0]","[2,0,3,1]","[0,0,2,3]"}[i])))));
    }
    private String pitch(int midi){
        return new String[]{"C","C♯","D","D♯","E","F","F♯","G","G♯","A","A♯","B"}[midi%12]+(midi/12-1);
    }
    private void piano(LinearLayout box,JSONObject t)throws Exception{
        boolean drums=t.optString("kind").equals("kit");
        LinearLayout notes=card(box);
        LinearLayout bars=row(notes,0);bars.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        btn(bars,"prev","‹",()->{if(bar>0)bar--;draw(false);});
        btn(bars,"bar",(bar+1)+" / "+p.optInt("bars"),()->form(tr("Bar","مازورة"),new String[]{tr("Bar","مازورة")},new String[]{""+(bar+1)},true,
            v->{bar=integer(v[0],1,p.optInt("bars"))-1;draw(false);}));
        btn(bars,"next","›",()->{if(bar+1<p.getInt("bars"))bar++;draw(false);});
        if(!drums)btn(bars,"octave","C"+octave,()->menu(tr("Octave","أوكتاف"),new String[]{"C0","C1","C2","C3","C4","C5","C6","C7","C8"},i->{octave=i;draw(false);}));
        label(notes,tr("Tap to toggle · hold to edit","انقر للتبديل · اضغط مطولاً للتحرير"),12,GRAY,10);
        HorizontalScrollView scroller=add(notes,new HorizontalScrollView(app),WRAP_CONTENT,8);
        scroller.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout rows=column();scroller.addView(rows);
        JSONArray all=t.getJSONArray("notes");
        int[][] cells=new int[128][16];
        for(int i=0;i<all.length();i++){
            JSONArray n=all.getJSONArray(i);
            int s=(int)n.getDouble(0)-16*bar;
            if(s>=0&&s<16)cells[n.getInt(1)][s]=i+1;
        }
        for(int r=0;r<(drums?4:12);r++){
            int midi=drums?new int[]{46,42,38,36}[r]:(octave+1)*12+11-r;
            LinearLayout line=row(rows,3);
            TextView key=new TextView(app);key.setTextColor(INK);key.setTextSize(12);
            key.setText(drums?new String[]{"OH","HH","SN","KD"}[r]:pitch(midi));line.addView(key,dp(35),WRAP_CONTENT);
            for(int c=0;c<16;c++){
                int step=c+bar*16,idx=cells[midi][c]-1;
                View node=new View(app);
                node.setTag("step-"+step+"-"+midi);
                node.setBackground(bg(idx>=0?BLUE:c%4==0?0xffd9dffc:PAPER,6));
                node.setContentDescription(pitch(midi)+" · "+(c+1)+(idx>=0?" ✓":""));
                node.setOnClickListener(v->attempt(()->idle(()->{
                    int x=scroller.getScrollX();Arrangement.toggle(t,step,midi,drums?1:length,velocity);commit();
                    HorizontalScrollView next=root.findViewWithTag("keys");if(next!=null)next.post(()->next.scrollTo(x,0));
                })));
                node.setOnLongClickListener(v->{attempt(()->idle(()->editEvent(t,idx,step,midi)));return true;});
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(32),dp(32));lp.rightMargin=dp(3);line.addView(node,lp);
            }
        }
        scroller.setTag("keys");
        LinearLayout ops=row(notes,9);
        btn(ops,"copy",tr("Copy","نسخ"),()->{clipboard=Arrangement.pattern(t,bar);message(tr("Bar copied","تم نسخ المازورة"));});
        btn(ops,"paste",tr("Paste","لصق"),()->{if(clipboard!=null){Arrangement.paste(t,bar,clipboard);commit();}});
        btn(ops,"quantize",tr("Quantize","تكميم"),()->form(tr("Quantize","تكميم"),
            new String[]{tr("Steps · 1, 2, 4","الخطوات · 1، 2، 4"),tr("Amount %","القوة %"),tr("Swing %","التأرجح %")},new String[]{"1","100","0"},true,v->{
                int grid=integer(v[0],1,4);if(grid==3)throw new IllegalArgumentException();
                Arrangement.quantize(t,bar,grid,integer(v[1],0,100)/100.,integer(v[2],0,100));commit();
            }));
        LinearLayout more=row(notes,8);
        btn(more,"event",tr("Note details","تفاصيل النوتة"),()->{
            List<String> names=new ArrayList<>();List<Integer> ids=new ArrayList<>();
            names.add(tr("+  Add note","+  نوتة"));
            for(int i=0;i<all.length();i++){
                JSONArray n=all.optJSONArray(i);
                if((int)(n.optDouble(0)/16)==bar){
                    ids.add(i);names.add(pitch(n.optInt(1))+"  ·  "+Math.round(n.optDouble(0)%16*120)+" ticks");
                }
            }
            menu(tr("Notes","النوتات"),names.toArray(new String[0]),i->editEvent(t,i==0?-1:ids.get(i-1),bar*16,drums?36:(octave+1)*12));
        });
        btn(more,"generate",tr("Suggest bar","اقتراح لحن"),()->{
            Arrangement.paste(t,bar,Arrangement.suggest(t,new Random()));commit();
        });
        JSONObject lyrics=p.getJSONObject("lyrics");
        btn(row(box,10),"lyrics",tr("Lyrics","الكلمات")+"  ·  "+lyrics.optString(""+bar,"…"),
            ()->form(tr("Lyrics","الكلمات"),new String[]{tr("Bar ","المازورة ")+(bar+1)},new String[]{lyrics.optString(""+bar)},false,
                v->{lyrics.put(""+bar,v[0]);commit();}));
    }
    private void editEvent(JSONObject t,int idx,int step,int midi)throws Exception{
        JSONArray notes=t.getJSONArray("notes");
        JSONArray n=idx<0?Arrangement.note(step,midi,length,velocity):notes.getJSONArray(idx);
        form(tr("Note · 480 ticks per beat","نوتة · 480 نبضة لكل ربع"),
            new String[]{"MIDI · 0–127",tr("Start · ticks","البداية · نبضات"),tr("Length · ticks","المدة · نبضات"),tr("Velocity · 1–127","الشدة · 1–127")},
            new String[]{""+n.getInt(1),""+Math.min(1919,Math.round(n.getDouble(0)%16*120)),""+Math.max(1,Math.round(n.getDouble(2)*120)),
                ""+Math.max(1,Math.round(127*n.getDouble(3)))},true,v->{
                int key=integer(v[0],0,127),start=integer(v[1],0,1919),len=integer(v[2],1,p.getInt("bars")*1920),vel=integer(v[3],1,127);
                length=len/120.;velocity=vel/127.;
                notes.put(idx<0?notes.length():idx,Arrangement.note(bar*16+start/120.,key,length,velocity));commit();
            });
    }
    private void mix(LinearLayout box)throws Exception{
        if(!selected(box))return;
        JSONObject t=track();LinearLayout faders=card(box);LinearLayout top=row(faders,0);
        toggle(top,t,"mute",tr("Mute","كتم"));toggle(top,t,"solo",tr("Solo","منفرد"));
        String[] groups={tr("Master","الماستر"),"Bus A","Bus B"};
        btn(top,"group",groups[t.optInt("group")],()->menu(tr("Output","الإخراج"),groups,i->{t.put("group",i);commit();}));
        String[] params={"gain","pan","send","room"};
        String[] names=ar?new String[]{"المستوى","التوازن","الصدى","الغرفة"}:new String[]{"Gain","Pan","Echo","Room"};
        for(int i=0;i<params.length;i++){
            String k=params[i];boolean automated=t.optJSONObject("auto").has(k);
            slider(faders,t,k,names[i]+(automated?"  • Auto":""),i==1?-1:0,i==0?1.5:1,0);
        }
        btn(row(faders,7),"automation",tr("Automation · 17 points","الأتمتة · 17 نقطة"),
            ()->menu(tr("Envelope","المنحنى"),names,i->curve(t,params[i],names[i])));
        LinearLayout rack=card(box);
        label(rack,tr("Signal path","مسار الصوت"),19,INK,0);
        JSONArray chain=t.getJSONArray("fx");
        for(int j=0;j<chain.length();j++){
            String key=chain.getString(j);int slot=j;
            String desc=key.equals("gate")?tr("Gate","البوابة"):key.equals("comp")?tr("Compression","ضغط"):
                key.equals("cut")?tr("Low-pass","المرشح"):key.equals("tune")?tr("Pitch correction","تصحيح النغمة"):tr("Drive","تشبّع");
            btn(row(rack,10),"node-"+key,(slot+1)+"   "+desc+"   ›",()->node(t,chain,slot,key));
            slider(rack,t,key,desc,0,1,key.equals("cut")?1:0);
        }
        LinearLayout effects=card(box);
        label(effects,tr("Plug-ins","الإضافات"),18,INK,0);
        slider(effects,t,"low","LV2 · Low", -24,24,0);slider(effects,t,"mid","LV2 · Mid",-24,24,0);
        slider(effects,t,"high","LV2 · High",-24,24,0);slider(effects,t,"force","CLAP · SoulForce",0,1,0);
        slider(effects,t,"shapeFx","CLAP · Shape",0,1,.5);
        slider(effects,t,"verb","VST3 · MVerb",0,1,0);
        slider(effects,t,"speed","Tonus · ms",0,250,20);slider(effects,t,"flex","Tonus · cents",0,50,6);
        slider(effects,t,"human",tr("Humanize","طبيعية النغمة"),0,1,.1);
    }
    private void node(JSONObject t,JSONArray chain,int slot,String k)throws Exception{
        String[] choices=new String[slot+4];
        choices[0]=tr("Move earlier","تقديم");choices[1]=tr("Move later","تأخير");
        choices[2]=tr("Input · previous","مدخل · السابق");choices[3]=tr("Input · dry","مدخل · أصلي");
        for(int j=0;j<slot;j++)choices[4+j]="←  "+chain.getString(j);
        menu(k+"   ←  "+t.optString("input_"+k,"previous"),choices,i->{
            if(i<2){
                int dest=clamp(slot+(i==0?-1:1),0,chain.length()-1);
                chain.put(slot,chain.getString(dest));chain.put(dest,k);
                Set<String> valid=new HashSet<>(Arrays.asList("previous","dry"));
                for(int j=0;j<chain.length();j++){
                    String node=chain.getString(j);
                    if(!valid.contains(t.optString("input_"+node,"previous")))t.remove("input_"+node);
                    valid.add(node);
                }
            }else t.put("input_"+k,i==2?"previous":i==3?"dry":chain.getString(i-4));
            commit();
        });
    }
    private void curve(JSONObject t,String key,String title)throws Exception{
        JSONObject auto=t.getJSONObject("auto");JSONArray saved=auto.optJSONArray(key);
        double lo=key.equals("pan")?-1:0,hi=key.equals("gain")?1.5:1;
        double[] values=new double[17];
        for(int i=0;i<17;i++)values[i]=saved==null?t.getDouble(key):saved.getDouble(i);
        View graph=new View(app){
            int previous=-1;
            Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                brush.setColor(BLUE);brush.setStrokeWidth(dp(2));
                float x=0,y=0;
                for(int j=0;j<17;j++){
                    float a=getWidth()*j/16f,b=(float)(getHeight()*(hi-values[j])/(hi-lo));
                    if(j>0)c.drawLine(x,y,a,b,brush);c.drawCircle(a,b,dp(4),brush);x=a;y=b;
                }
            }
            @Override public boolean onTouchEvent(MotionEvent e){
                int j=clamp(Math.round(16*e.getX()/getWidth()),0,16);
                double v=Math.max(lo,Math.min(hi,hi-(hi-lo)*e.getY()/getHeight()));
                if(previous>=0&&j!=previous)for(int i=previous;i!=j;i+=Integer.signum(j-previous))
                    values[i]=values[previous]+(v-values[previous])*(i-previous)/(j-previous);
                values[j]=v;previous=j;invalidate();
                if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)previous=-1;
                return true;
            }
        };
        LinearLayout panel=column();panel.setPadding(dp(18),dp(15),dp(18),dp(16));
        graph.setBackgroundColor(PAPER);graph.setTag("curve");add(panel,graph,dp(200),0);
        new AlertDialog.Builder(app).setTitle(title).setView(panel).setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(tr("Clear","مسح"),(d,i)->attempt(()->{auto.remove(key);commit();}))
            .setPositiveButton(tr("Apply","تطبيق"),(d,i)->attempt(()->{
                JSONArray points=new JSONArray();for(double v:values)points.put(v);auto.put(key,points);commit();
            })).show();
    }
    private void master(LinearLayout body){
        LinearLayout box=card(body);
        label(box,tr("Master","الماستر"),19,INK,0);
        analyzer=add(box,new SpectrumView(app),dp(80),8);
        analyzer.setBackground(bg(0xff151a3b,15));
        analyzer.setTag("spectrum");
        analyzer.setContentDescription(tr("Spectrum, louder channel per band, 94 Hz to 24 kHz",
            "طيف الترددات، القناة الأعلى في كل نطاق، من 94 هرتز إلى 24 كيلوهرتز"));
        TextView axis=label(box,"94 Hz     ·     −72 … 0 dBFS     ·     24 kHz",12,GRAY,5);
        axis.setGravity(Gravity.CENTER);axis.setTextDirection(View.TEXT_DIRECTION_LTR);
        slider(box,p,"master",tr("Master gain","المستوى"),0,2,1);
        slider(box,p,"a","Bus A",0,1.5,1);slider(box,p,"b","Bus B",0,1.5,1);
        toggle(row(box,8),p,"limit",tr("Peak limiter","محدّد الذروة"));
        btn(row(box,8),"loudness",tr("Measure loudness · LUFS","قياس الشدة · LUFS"),()->run("loudness",p));
        btn(row(box,8),"review",tr("Prepare & listen","تجهيز واستماع"),()->{
            if(tracks().length()==0)return;
            preview=starting=true;bridge.run("review",p.toString());last=0;update();
        });
        label(body,tr("Export","تصدير"),20,INK,14);
        String[] names=ar?new String[]{"مزيج ستيريو · WAV","الحلقة · WAV","المسارات · ZIP","متعدد القنوات · WAV","MIDI","المدوّنة والكلمات · PDF","المشروع · ZIP"}:
            new String[]{"Stereo mix · WAV","Loop · WAV","Track stems · ZIP","Multichannel · WAV","MIDI","Score & lyrics · PDF","Editable project · ZIP"};
        String[] formats={"wav","loop","stems","multi","midi","pdf","project"};
        for(int i=0;i<formats.length;i++){
            String format=formats[i];
            button(row(body,8),"out-"+format,names[i],WHITE,BLUE,()->idle(()->{
                JSONObject doc=new JSONObject(p.toString()).put("format",format);
                if(format.equals("project"))new AlertDialog.Builder(app).setMessage(tr(
                    "The archive includes full recordings, even muted and trimmed parts.",
                    "يحتوي الأرشيف على التسجيلات كاملة بما فيها الأجزاء المكتومة والمقصوصة."))
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(android.R.string.ok,(d,n)->run("export",doc)).show();
                else if(tracks().length()>0)run("export",doc);
                else message(tr("Add a track first","أضف مساراً أولاً"));
            }));
        }
    }
    private void loudness(JSONObject data){
        if(!Double.isFinite(data.optDouble("lufs"))||!Double.isFinite(data.optDouble("peak"))){
            message(tr("No signal","لا توجد إشارة"));return;
        }
        double lufs=data.optDouble("lufs"),peak=data.optDouble("peak");
        menu(fmt("%.1f LUFS-I    %.1f dBTP\n",lufs,peak)+tr("Match level · −1 dBTP ceiling","تسوية الشدة · سقف ‎−1 dBTP"),
            new String[]{"−14 LUFS","−16 LUFS","−23 LUFS"},i->{
                double gain=Math.min(new int[]{-14,-16,-23}[i]-lufs,-1-peak);
                p.put("master",Math.min(2,p.getDouble("master")*Math.pow(10,gain/20)));commit();
            });
    }
}
