// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.util.*;
import org.json.*;

/** Edits the shared session document. Time is seconds for takes and sixteenths for notes. */
final class Arrangement {
    static JSONObject create(String name)throws JSONException {
        return new JSONObject().put("id",UUID.randomUUID().toString()).put("title",name)
            .put("bars",4).put("bpm",96).put("from",0).put("to",4).put("master",.86)
            .put("a",1).put("b",1).put("limit",true).put("loop",false).put("click",false)
            .put("lyrics",new JSONObject()).put("tracks",new JSONArray());
    }
    static JSONObject track(String kind,String name,JSONObject audio)throws JSONException {
        JSONObject t=audio==null?new JSONObject():new JSONObject(audio.toString());
        t.put("name",name).put("kind",kind).put("at",0).put("gain",audio==null?.8:1)
            .put("cut",1).put("group",0).put("shape",3).put("fade",.004).put("mask",4095)
            .put("auto",new JSONObject()).put("notes",new JSONArray())
            .put("fx",new JSONArray().put("gate").put("tune").put("cut").put("drive").put("comp"));
        for(String k:new String[]{"pan","send","room","gate","tune","comp","drive"})t.put(k,0);
        return t;
    }
    static void fit(JSONObject p)throws JSONException {
        int bars=p.getInt("bars");
        int needed=bars;
        JSONArray list=p.getJSONArray("tracks");
        for(int i=0;i<list.length();i++){
            JSONObject t=list.getJSONObject(i);
            if(t.has("file")){
                double end=t.getDouble("at")+t.getDouble("end")-t.getDouble("trim");
                needed=Math.max(needed,(int)Math.ceil(end*p.getInt("bpm")/240-1e-9));
            }
        }
        if(p.getInt("to")==bars)p.put("to",needed);
        p.put("bars",needed);
    }
    static int split(JSONObject p,int index,double at)throws JSONException {
        JSONArray list=p.getJSONArray("tracks");
        JSONObject t=list.getJSONObject(index);
        double offset=t.getDouble("at"),trim=t.getDouble("trim");
        long cut=Math.round((trim+at-offset)*Dsp.SR);
        if(cut<=Math.round(trim*Dsp.SR)||cut>=Math.round(t.getDouble("end")*Dsp.SR))
            throw new IllegalArgumentException("Choose a point inside the clip");
        double seconds=cut/(double)Dsp.SR;
        JSONObject right=new JSONObject(t.toString()).put("trim",seconds)
            .put("at",offset+seconds-trim).put("name",t.getString("name")+" · 2");
        t.put("end",seconds);
        for(int i=list.length();i>index+1;i--)list.put(i,list.get(i-1));
        list.put(index+1,right);
        return index+1;
    }
    static JSONArray note(double time,int pitch,double length,double velocity)throws JSONException{
        if(!Double.isFinite(time)||time<0||pitch<0||pitch>127||!(length>0)||!(velocity>0&&velocity<=1))
            throw new IllegalArgumentException("Invalid note");
        return new JSONArray().put(time).put(pitch).put(length).put(velocity);
    }
    static void toggle(JSONObject t,int step,int pitch,double length,double velocity)throws JSONException {
        JSONArray notes=t.getJSONArray("notes");
        for(int i=0;i<notes.length();i++){
            JSONArray a=notes.getJSONArray(i);
            if((int)Math.floor(a.getDouble(0))==step&&a.getInt(1)==pitch){notes.remove(i);return;}
        }
        notes.put(note(step,pitch,length,velocity));
    }
    static JSONArray pattern(JSONObject t,int bar)throws JSONException {
        JSONArray out=new JSONArray(),notes=t.getJSONArray("notes");
        for(int i=0;i<notes.length();i++){
            JSONArray a=notes.getJSONArray(i);
            double x=a.getDouble(0)-16*bar;
            if(x>=0&&x<16)out.put(new JSONArray(a.toString()).put(0,x));
        }
        return out;
    }
    static void paste(JSONObject t,int bar,JSONArray copy)throws JSONException {
        JSONArray notes=t.getJSONArray("notes");
        for(int i=notes.length()-1;i>=0;i--)if((int)(notes.getJSONArray(i).getDouble(0)/16)==bar)notes.remove(i);
        for(int i=0;i<copy.length();i++){
            JSONArray a=new JSONArray(copy.getJSONArray(i).toString());
            notes.put(a.put(0,a.getDouble(0)+16*bar));
        }
    }
    // Same Rosegarden-derived sixteenth-note quantization as music.js.
    static void quantize(JSONObject t,int bar,double grid,double amount,double swing)throws JSONException {
        JSONArray a=pattern(t,bar);
        for(int i=0;i<a.length();i++){
            JSONArray n=a.getJSONArray(i);
            double start=n.getDouble(0),len=n.getDouble(2),delay=grid*swing/300;
            long k=Math.round(start/grid),count=Math.max(1,Math.round(len/grid));
            double target=Math.min(16-grid,k*grid)+(k%2)*delay;
            n.put(0,start+(target-start)*amount);
            n.put(2,len+(count*grid+((k+count)%2-k%2)*delay-len)*amount);
        }
        paste(t,bar,a);
    }
    // Order-one transitions learned from the selected track, preserving repeated edges.
    static JSONArray suggest(JSONObject t,Random random)throws JSONException{
        JSONArray notes=t.getJSONArray("notes");
        List<JSONArray> ordered=new ArrayList<>();
        for(int i=0;i<notes.length();i++)ordered.add(notes.getJSONArray(i));
        ordered.sort(Comparator.comparingDouble(a->a.optDouble(0)));
        List<Integer> pitches=new ArrayList<>();
        for(JSONArray a:ordered)pitches.add(a.getInt(1));
        if(pitches.size()<4)pitches=t.optString("kind").equals("kit")?
            Arrays.asList(36,42,38,42,36,42,42,38):Arrays.asList(57,60,64,67,69,67,64,60);
        Map<Integer,List<Integer>> map=new HashMap<>();
        for(int i=0;i<pitches.size();i++)map.computeIfAbsent(pitches.get(i),k->new ArrayList<>())
            .add(pitches.get((i+1)%pitches.size()));
        int pitch=pitches.get(random.nextInt(pitches.size()));
        JSONArray result=new JSONArray();
        for(int s=0;s<16;){
            int n=Math.min(16-s,1+random.nextInt(4));
            result.put(note(s,pitch,n*.92,.55+.34*random.nextDouble()));
            List<Integer> options=map.get(pitch);
            pitch=options.get(random.nextInt(options.size()));s+=n;
        }
        return result;
    }
}
