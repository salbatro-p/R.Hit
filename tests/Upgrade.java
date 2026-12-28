// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import org.json.JSONObject;

/** Exercises both sides of an actual package replacement on a disposable emulator. */
public final class Upgrade extends Instrumentation {
    private String phase;
    @Override public void onCreate(Bundle options){
        super.onCreate(options);
        phase=options.getString("phase");
        start();
    }

    static void require(boolean ok,String message)throws IOException{
        if(!ok)throw new IOException(message);
    }

    void runCheck(Context app,Library library)throws Exception{
        SharedPreferences data=app.getSharedPreferences("rhit-test-upgrade",Context.MODE_PRIVATE);
        String version=app.getPackageManager().getPackageInfo(app.getPackageName(),0).versionName;
        byte[] samples=new byte[96000];
        new Random(11).nextBytes(samples);
        if("before".equals(phase)){
            require("0.11.1".equals(version),"Unexpected installed version");
            File file=File.createTempFile("take",".pcm",app.getFilesDir());
            Files.write(file.toPath(),samples);
            JSONObject p=Arrangement.create("مشروع الترقية");
            JSONObject t=Arrangement.track("mic","صوت",Take.describe(file))
                .put("at",1.5).put("trim",.125).put("end",.875);
            p.getJSONArray("tracks").put(t);
            p.getJSONObject("lyrics").put("1","قبل الترقية");
            require("1".equals(library.save(p.toString())),"First revision");
            t.put("gain",.375);
            require("2".equals(library.save(p.toString())),"Second revision");
            require(data.edit().putString("project",p.getString("id"))
                .putString("take",file.getName()).commit(),"Failed to save test state");
        }else{
            require("after".equals(phase)&&"0.11.2".equals(version),"Unexpected upgrade");
            String id=data.getString("project",null);
            String take=data.getString("take",null);
            require(id!=null&&take!=null&&library.head(id)==2,"Missing project after update");
            require(Arrays.equals(samples,Files.readAllBytes(Engine.audio(app.getFilesDir(),take).toPath())),
                    "Private PCM changed");
            for(int delta:new int[]{0,-1,1}){
                JSONObject snapshot=new JSONObject(library.load(id,delta));
                JSONObject p=snapshot.getJSONObject("p");
                JSONObject t=p.getJSONArray("tracks").getJSONObject(0);
                require(snapshot.getInt("rev")== (delta<0?1:2)&&snapshot.getInt("max")==2
                    &&t.getDouble("gain")== (delta<0?1:.375),"Undo or redo");
                require(id.equals(p.getString("id"))&&"مشروع الترقية".equals(p.getString("title"))
                    &&"قبل الترقية".equals(p.getJSONObject("lyrics").getString("1")),"Project text");
                require(t.getString("file").equals(take)&&t.getLong("frames")==48000
                    &&t.getDouble("at")==1.5&&t.getDouble("trim")==.125&&t.getDouble("end")==.875,
                    "Take identity or edit");
            }
        }
    }

    @Override public void onStart(){
        Bundle result=new Bundle();
        Context app=getTargetContext();
        try(SQLiteDatabase db=app.openOrCreateDatabase("studio",Context.MODE_PRIVATE,null)){
            runCheck(app,new Library(db));
            result.putString("stream","RHIT UPGRADE "+phase+" PASS\n");
        }catch(Exception e){
            result.putString("stream","RHIT UPGRADE FAIL "+e+"\n");
        }
        finish(0,result);
    }
}
