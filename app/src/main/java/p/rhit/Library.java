// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;

/** Project snapshots point to immutable private PCM files. */
final class Library {
    final SQLiteDatabase db;
    Library(SQLiteDatabase db) {
        this.db=db;
        db.execSQL("CREATE TABLE IF NOT EXISTS versions (id TEXT, rev INTEGER, title TEXT, doc TEXT, PRIMARY KEY(id,rev))");
        db.execSQL("CREATE TABLE IF NOT EXISTS heads (id TEXT PRIMARY KEY, rev INTEGER, touched INTEGER)");
    }
    int head(String id) {
        try(Cursor c=db.rawQuery("SELECT rev FROM heads WHERE id=?",new String[]{id})) {
            return c.moveToFirst()?c.getInt(0):0;
        }
    }
    void move(String id,int rev) {
        db.execSQL("INSERT OR REPLACE INTO heads VALUES (?,?,?)",new Object[]{id,rev,System.currentTimeMillis()});
    }
    String save(String json) throws JSONException {
        JSONObject p=new JSONObject(json);
        String id=p.getString("id");
        db.beginTransaction();
        try {
            int rev=head(id)+1;
            db.execSQL("DELETE FROM versions WHERE id=? AND rev>=?",new Object[]{id,rev});
            db.execSQL("INSERT INTO versions VALUES (?,?,?,?)",new Object[]{id,rev,p.getString("title"),json});
            move(id,rev);
            db.setTransactionSuccessful();
            return ""+rev;
        } finally { db.endTransaction(); }
    }
    String load(String id,int delta) throws JSONException {
        int rev=head(id)+delta;
        String result=snapshot(id,rev);
        if(!"null".equals(result))move(id,rev);
        return result;
    }
    String snapshot(String id,int rev) throws JSONException {
        // A long arrangement can exceed Android's CursorWindow. Fetch bounded
        // SQLite character ranges and preserve the original JSON without reparsing.
        int total=0,max=0,start=1;
        StringBuilder doc=new StringBuilder();
        do {
            try(Cursor c=db.rawQuery("SELECT substr(doc,?,65536),length(doc),"+
                "(SELECT max(rev) FROM versions WHERE id=?) FROM versions WHERE id=? AND rev=?",
                new String[]{""+start,id,id,""+rev})) {
                if(!c.moveToFirst())return "null";
                doc.append(c.getString(0));
                total=c.getInt(1);max=c.getInt(2);start+=65536;
            }
        } while(start<=total);
        return "{\"p\":"+doc+",\"rev\":"+rev+",\"max\":"+max+"}";
    }
    String list() throws JSONException {
        JSONArray arr=new JSONArray();
        try(Cursor c=db.rawQuery("SELECT id,title FROM heads JOIN versions USING(id,rev) ORDER BY touched DESC",null)) {
            while(c.moveToNext()) arr.put(new JSONArray().put(c.getString(0)).put(c.getString(1)));
        }
        return arr.toString();
    }
}
