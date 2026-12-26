// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.app.Instrumentation;
import android.content.*;
import android.os.*;
import java.io.*;
import java.util.zip.CRC32;
import org.json.*;

/** Invoked only by the disposable-emulator force-stop test. */
public final class Interruption extends Instrumentation {
    String phase;
    Studio app;
    SharedPreferences state;

    @Override public void onCreate(Bundle options){
        super.onCreate(options);phase=options.getString("phase");start();
    }
    static void check(boolean ok,String message)throws IOException{
        if(!ok)throw new IOException(message);
    }
    void report(String line){
        Bundle info=new Bundle();info.putString("stream",line+"\n");sendStatus(0,info);
    }
    static long crc(File f,long bytes)throws Exception{
        CRC32 sum=new CRC32();byte[] block=new byte[4096];
        try(DataInputStream in=new DataInputStream(new FileInputStream(f))){
            while(bytes>0){
                int n=(int)Math.min(bytes,block.length);
                in.readFully(block,0,n);sum.update(block,0,n);bytes-=n;
            }
        }
        return sum.getValue();
    }
    void launch()throws Exception{
        app=(Studio)startActivitySync(new Intent(getTargetContext(),Studio.class)
            .setAction("p.rhit.NATIVE").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long deadline=SystemClock.elapsedRealtime()+120000;
        while(app.nativeStudio==null&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(150);
        check(app.nativeStudio!=null,"No editor");
        state=app.getSharedPreferences("interruption-test",Context.MODE_PRIVATE);
    }
    void capture()throws Exception{
        check(app.journal.pending().isEmpty(),"Unexpected pending recording");
        JSONObject p=Arrangement.create("Before interruption");
        p.getJSONArray("tracks").put(Arrangement.track("sine","Reference",null).put("solo",true));
        p.getJSONObject("lyrics").put("2","صوت");
        app.library.save(p.toString());
        int count=new JSONArray(app.library.list()).length();
        String args=p.put("sec",.75).put("captureOffset",.025).put("ar",true).toString();
        runOnMainSync(()->app.new Bridge().run("record",args));
        long deadline=SystemClock.elapsedRealtime()+90000;
        while((app.inputMeter==null||app.inputMeter.frames<48000)&&SystemClock.elapsedRealtime()<deadline)
            SystemClock.sleep(80);
        check(app.recording&&app.inputMeter.frames>=48000,"No incoming frames");
        check(app.journal.pending().isEmpty(),"Recording exposed during capture");
        String name;
        try(android.database.Cursor c=app.library.db.rawQuery("SELECT file FROM captures",null)){
            check(c.moveToFirst()&&c.getCount()==1,"Pending take count");name=c.getString(0);
        }
        File f=Engine.audio(app.getFilesDir(),name);
        long frames=app.inputMeter.frames;
        check(f.length()>=2*frames,"Position ahead of PCM");
        check(state.edit().putString("id",p.getString("id")).putString("file",name).putLong("frames",frames)
            .putInt("count",count).putLong("crc",crc(f,2*frames)).commit(),"Test metadata");
        check(app.recording,"Capture stopped");
        report("RHIT INPUT READY frames="+frames);
        // The host must forcibly stop the app here, without a shutdown callback.
        SystemClock.sleep(120000);
        throw new IOException("Missing external interruption");
    }
    void restart(boolean again)throws Exception{
        String original=state.getString("id","");
        check(app.journal.pending().isEmpty(),"Pending capture remains");
        check(app.library.head(original)==1,"Source project changed");
        JSONObject source=new JSONObject(app.library.snapshot(original,1)).getJSONObject("p");
        check(source.getJSONArray("tracks").length()==1&&source.getJSONArray("tracks").getJSONObject(0).getBoolean("solo"),
            "Original track changed");
        JSONObject p=app.nativeStudio.p;
        String id=p.getString("id");
        check(!id.equals(original)&&p.getString("title").startsWith("تسجيل مستعاد"),"Missing recovered project");
        check(new JSONArray(app.library.list()).length()==state.getInt("count",0)+1,"Duplicate recovery");
        check(p.getJSONObject("lyrics").getString("2").equals("صوت"),"Lost lyrics");
        JSONArray lanes=p.getJSONArray("tracks");
        check(lanes.length()==2&&!lanes.getJSONObject(0).optBoolean("solo"),"Recovered take is hidden");
        JSONObject t=lanes.getJSONObject(1);
        check(t.getDouble("at")==.75&&t.getDouble("trim")==.025,"Placement");
        check(t.getString("file").equals(state.getString("file","")),"Wrong file");
        File f=Engine.audio(app.getFilesDir(),t.getString("file"));
        long frames=state.getLong("frames",0);
        check(frames>=48000&&t.getLong("frames")>=frames&&f.length()==2*t.getLong("frames"),"Length mismatch");
        check(crc(f,2*frames)==state.getLong("crc",-1),"Source samples changed");
        check(t.getJSONArray("peaks").length()==128&&t.has("samplePeak")&&t.has("fullScale"),"Missing meter data");
        if(again){
            check(id.equals(state.getString("restored","")),"Changed project ID on second start");
            state.edit().clear().commit();
            report("Second start: same project, no duplicate, no pending record");
        }else{
            check(state.edit().putString("restored",id).commit(),"Recovered project ID");
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            SessionFile.write(app.getFilesDir(),p,out);
            report("Recovered "+t.getLong("frames")+" frames. Verified saved prefix, position, trim, lyrics, source revision and project ZIP ("+out.size()+" bytes)");
        }
    }
    // Fail the last step of the capture transaction in an isolated database.
    // A retry must retain the PCM and yield just one revision.
    void rollback()throws Exception{
        File root=app.getCacheDir(),f=new File(root,java.util.UUID.randomUUID()+".pcm");
        try(android.database.sqlite.SQLiteDatabase db=android.database.sqlite.SQLiteDatabase.create(null)){
            Library lib=new Library(db);
            CaptureJournal journal=new CaptureJournal(lib,root);
            journal.begin(f,new JSONObject());
            try(FileOutputStream out=new FileOutputStream(f)){out.write(new byte[]{1,2,3,4});}
            journal.release(f);
            db.execSQL("CREATE TRIGGER simulated_failure BEFORE DELETE ON captures BEGIN SELECT RAISE(ABORT,'test failure'); END");
            boolean rejected=false;
            try{journal.recover(f.getName());}
            catch(android.database.sqlite.SQLiteException expected){rejected=true;}
            check(rejected&&lib.list().equals("[]")&&f.length()==4&&journal.pending().size()==1,"Rollback");
            db.execSQL("DROP TRIGGER simulated_failure");
            String restored=journal.recover(f.getName());
            check(restored!=null&&lib.head(restored)==1&&journal.pending().isEmpty(),"Retry");
            check(new JSONArray(lib.list()).length()==1,"Duplicate project on retry");
            report("SQLite commit failure rolled back the project, retained the PCM, and a retry saved one revision");
        }finally{f.delete();}
    }
    void partial()throws Exception{
        File f=app.fresh();
        app.journal.begin(f,new JSONObject());
        try(FileOutputStream out=new FileOutputStream(f)){out.write(new byte[]{0,-128,-1,127,0,0,23});}
        app.journal.release(f);
        String id=app.journal.recover(f.getName());
        JSONObject take=new JSONObject(app.library.snapshot(id,1)).getJSONObject("p").getJSONArray("tracks").getJSONObject(0);
        check(f.length()==6&&take.getLong("frames")==3&&take.getInt("fullScale")==2&&take.getInt("samplePeak")==32768,"PCM boundary");
        check(app.journal.recover(f.getName())==null,"Second recovery");
        f=app.fresh();app.journal.begin(f,new JSONObject());app.journal.release(f);
        check(app.journal.recover(f.getName())==null&&app.journal.pending().isEmpty(),"Empty source");
        report("Incomplete sample trimmed, 3 complete frames kept, both rail samples detected, empty capture ignored");
    }
    @Override public void onStart(){
        Bundle out=new Bundle();
        try{
            launch();
            switch(phase){
                case "capture":capture();break;
                case "restart":restart(false);break;
                case "again":restart(true);partial();rollback();break;
                default:throw new IOException("Unknown test phase");
            }
            out.putString("stream","RHIT "+phase+" PASS\n");finish(-1,out);
        }catch(Throwable e){out.putString("stream","FAIL "+android.util.Log.getStackTraceString(e));finish(0,out);}
    }
}
