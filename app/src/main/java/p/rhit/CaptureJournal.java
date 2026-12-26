// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** A take is pending until the SQLite revision that owns it commits.
 * Files in use by another activity in this process cannot be recovered. */
final class CaptureJournal {
    private static final Set<String> active=ConcurrentHashMap.newKeySet();
    static final long RESERVE=16L*1024*1024;
    private final File root;
    private final Library library;
    private final SQLiteDatabase db;

    CaptureJournal(Library library,File root){
        this.library=library;this.root=root;db=library.db;
        db.execSQL("CREATE TABLE IF NOT EXISTS captures (file TEXT PRIMARY KEY, project TEXT, rev INTEGER, "+
            "at_sec REAL, compensation REAL, ar INTEGER, started INTEGER)");
    }
    void checkSpace()throws IOException{
        if(root.getUsableSpace()<RESERVE)throw new IOException("Low storage. Free space before recording");
    }
    void begin(File file,JSONObject request)throws Exception{
        checkSpace();
        String name=file.getName(),project=request.optString("id","");
        if(!name.matches("[a-f0-9-]{36}[.]pcm")||file.exists()||!active.add(name))
            throw new IOException("Recording already exists");
        try{
            db.execSQL("INSERT INTO captures VALUES (?,?,?,?,?,?,?)",new Object[]{name,project,library.head(project),
                Math.max(0,request.optDouble("sec",0)),Math.max(0,Math.min(.5,request.optDouble("captureOffset",0))),
                request.optBoolean("ar","ar".equals(Locale.getDefault().getLanguage()))?1:0,System.currentTimeMillis()});
        }catch(RuntimeException ex){release(file);throw ex;}
    }
    void release(File file){active.remove(file.getName());}
    List<String> pending(){
        ArrayList<String> names=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT file FROM captures ORDER BY started",null)){
            while(c.moveToNext())if(!active.contains(c.getString(0)))names.add(c.getString(0));
        }
        return names;
    }
    // No edits to the original project on restart. Use its saved revision as
    // the basis for an independent recovery project, or just the isolated take.
    String recover(String name)throws Exception{
        if(!active.add(name))return null;
        try{
            File file=Engine.audio(root,name);
            if(!file.isFile()||file.length()<2){
                discardEmpty(file);return null;
            }
            if((file.length()&1)!=0)try(RandomAccessFile f=new RandomAccessFile(file,"rw")){
                f.setLength(file.length()-1); // a PCM16 sample must contain two bytes
            }
            return finish(Take.describe(file),true);
        }finally{active.remove(name);}
    }
    void discardEmpty(File file){
        if(file.length()<2 && (!file.exists()||file.delete()))
            db.delete("captures","file=?",new String[]{file.getName()});
    }
    String finish(JSONObject audio,boolean interrupted)throws Exception{
        String[] key={audio.getString("file")};
        db.beginTransaction();
        try(Cursor c=db.rawQuery("SELECT project,rev,at_sec,compensation,ar,started FROM captures WHERE file=?",key)){
            if(!c.moveToFirst())return null;
            String project=c.getString(0);
            int rev=c.getInt(1);
            boolean ar=c.getInt(4)!=0;
            String original=rev>0?library.snapshot(project,rev):"null";
            JSONObject p;
            String stamp=new SimpleDateFormat("yyyy-MM-dd HH.mm.ss",Locale.ROOT).format(new Date(c.getLong(5)));
            if("null".equals(original)){
                p=QuickRecorder.session(audio,ar?"تسجيل":"Recording");
                p.put("title",(ar?"تسجيل ":"Recording ")+stamp);
            }else{
                p=new JSONObject(original).getJSONObject("p");
                JSONArray tracks=p.getJSONArray("tracks");
                JSONObject t=Arrangement.track("mic",(ar?"تسجيل ":"Take ")+(tracks.length()+1),audio);
                double trim=c.getDouble(3);
                if(t.getDouble("end")>trim+.001)t.put("trim",trim);
                tracks.put(t.put("at",c.getDouble(2)));
                Arrangement.fit(p);
                if(library.head(project)!=rev)interrupted=true;
            }
            if(interrupted){
                String label=(ar?"تسجيل مستعاد · ":"Recovered · ")+p.getString("title");
                p.put("id",UUID.randomUUID().toString()).put("title",label.substring(0,Math.min(500,label.length())));
                // Soloed source tracks must not make the newly recovered take inaudible.
                JSONArray lanes=p.getJSONArray("tracks");
                for(int i=0;i<lanes.length();i++)lanes.getJSONObject(i).remove("solo");
            }
            library.save(p.toString());
            if(db.delete("captures","file=?",key)!=1)throw new IOException("Capture reference changed");
            db.setTransactionSuccessful();
            return p.getString("id");
        }finally{db.endTransaction();}
    }
}
