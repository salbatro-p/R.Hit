// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import org.json.*;

public class ArrangementTest {
    public static void main(String[] args)throws Exception{
        File root=EngineTest.dir;
        JSONObject web=new JSONObject(Files.readString(new File(root,"demo.json").toPath()));
        try(ZipFile apk=new ZipFile("dist/R.Hit.apk")){
            for(String name:new String[]{"en","ar"}){
                try(InputStream in=apk.getInputStream(apk.getEntry("assets/demo-"+name+".json"))){
                    JSONObject p=new JSONObject(new String(in.readAllBytes(),"UTF-8"));
                    assert !p.has("id") && p.getJSONArray("tracks").length()==4;
                    assert Arrays.equals(EngineTest.export(p,"wav"),EngineTest.export(web,"wav"));
                }
            }
        }
        JSONObject p=Arrangement.create("استوديو");
        JSONObject t=Arrangement.track("keys","Keys",null);
        JSONArray list=p.getJSONArray("tracks").put(t);
        Arrangement.toggle(t,0,63,1,.76);
        Arrangement.toggle(t,1,55,2,.50);
        Arrangement.toggle(t,1,55,2,.50);
        JSONArray notes=t.getJSONArray("notes");
        assert notes.length()==1;
        notes.put(Arrangement.note(1.25,58,1.6,.65));
        JSONArray pattern=Arrangement.pattern(t,0);
        Arrangement.paste(t,2,pattern);
        assert notes.getJSONArray(3).getDouble(0)==33.25;
        Arrangement.quantize(t,2,1,1,0);
        assert notes.getJSONArray(3).getDouble(0)==33 && notes.getJSONArray(3).getDouble(2)==2;
        assert notes.getJSONArray(1).getDouble(0)==1.25;
        for(int i=0;i<150;i++){
            JSONArray proposed=Arrangement.suggest(t,new Random(i));
            for(int j=0;j<proposed.length();j++){
                JSONArray n=proposed.getJSONArray(j);int pitch=n.getInt(1);
                assert n.getDouble(0)+n.getDouble(2)<=16;
                assert pitch==63||pitch==58;
            }
        }
        JSONObject mic=Arrangement.track("mic","تسجيل",Take.describe(new File(root,"import.pcm")));
        mic.put("at",10).put("trim",.25).put("end",.95);
        list.put(mic).put(Arrangement.track("sine","Tone",null));
        Arrangement.fit(p);
        assert p.getInt("bars")==5 && p.getInt("to")==5;
        int idx=Arrangement.split(p,1,10.4);
        assert idx==2 && list.length()==4;
        assert list.getJSONObject(1).getDouble("end")==.65;
        JSONObject right=list.getJSONObject(2);
        assert right.getDouble("trim")==.65 && right.getDouble("at")==10.4;
        assert right.getString("file").equals(mic.getString("file"));
        assert list.getJSONObject(3).getString("kind").equals("sine");
        try {Arrangement.split(p,1,10);throw new AssertionError();}catch(IllegalArgumentException ok){}
        p.getJSONObject("lyrics").put("0","كلمات");
        ByteArrayOutputStream archive=new ByteArrayOutputStream();
        SessionFile.write(root,p,archive);
        JSONObject restored=SessionFile.read(root,new ByteArrayInputStream(archive.toByteArray()),value->{});
        assert Arrays.equals(EngineTest.export(p,"wav"),EngineTest.export(restored,"wav"));
        Engine.audio(root,restored.getJSONArray("tracks").getJSONObject(1).getString("file")).delete();
        Files.writeString(new File(root,"android-editor.json").toPath(),p.toString());
        System.out.println("Both localized demos match WebView PCM. Native patterns, quantize, split, fit, lyrics and ZIP audio round trip pass.");
    }
}
