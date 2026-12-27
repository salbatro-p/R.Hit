// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;

/** Portable snapshot. Only reader-generated filenames are ever used on disk. */
final class SessionFile {
    private static final int DOC_LIMIT=6*1024*1024;
    private static final String DOC="RHit/session-v1.json";
    private static final String[] FX={"gate","cut","drive","tune","comp"};
    private static void check(boolean ok) throws IOException {
        if(!ok) throw new IOException("Invalid or unsupported R.Hit project");
    }
    private static void number(Object value,double min,double max,boolean integer) throws IOException {
        check(value instanceof Number);
        double v=((Number)value).doubleValue();
        check(v>=min && v<=max && (!integer || Math.floor(v)==v));
    }
    private static void field(JSONObject o,String k,double min,double max) throws Exception {
        number(o.get(k),min,max,false);
    }
    private static void validateTrack(JSONObject t) throws Exception {
        String kind=t.getString("kind");
        check(Arrays.asList("mic","kit","keys","bass","pad","moog","sine","exp").contains(kind));
        check(t.get("name") instanceof String && t.getString("name").length()<=512);
        check(kind.equals("mic")==t.has("file"));
        number(t.get("group"),0,2,true);
        number(t.get("shape"),0,3,true);
        number(t.get("mask"),1,4095,true);
        field(t,"gain",0,1.5);field(t,"pan",-1,1);field(t,"fade",0,2);field(t,"at",0,864000);
        for(String k:new String[]{"room","send","gate","tune","comp","drive","cut"})field(t,k,0,1);
        for(String k:new String[]{"force","verb","shapeFx","human","cleanStrength"})
            if(t.has(k))field(t,k,0,1);
        for(String k:new String[]{"low","mid","high"})if(t.has(k))field(t,k,-24,24);
        if(t.has("speed"))field(t,"speed",0,250);
        if(t.has("flex"))field(t,"flex",0,50);
        JSONArray fx=t.getJSONArray("fx");
        check(fx.length()==5);
        Set<String> remaining=new HashSet<>(Arrays.asList(FX));
        for(int i=0;i<5;i++) {
            String k=fx.getString(i);
            check(remaining.remove(k));
            if(t.has("mix_"+k))field(t,"mix_"+k,0,1);
            if(t.has("input_"+k)) {
                String src=t.getString("input_"+k);
                check(src.equals("previous")||src.equals("dry")||Arrays.asList(FX).contains(src));
            }
        }
        JSONObject auto=t.getJSONObject("auto");
        for(String k:new String[]{"gain","pan","send","room"})if(auto.has(k)) {
            JSONArray curve=auto.getJSONArray(k);
            check(curve.length()==17);
            for(int i=0;i<17;i++)number(curve.get(i),k.equals("pan")?-1:0,k.equals("gain")?1.5:1,false);
        }
        JSONArray notes=t.getJSONArray("notes");
        for(int i=0;i<notes.length();i++) {
            JSONArray n=notes.getJSONArray(i);
            check(n.length()==4);
            number(n.get(0),0,1600000,false);number(n.get(1),0,127,true);
            number(n.get(2),.0001,1600000,false);number(n.get(3),0,1,false);
        }
        if(t.has("file")){
            number(t.get("frames"),1,41472000000L,true);
            if(t.has("desktopBlocks")||t.has("desktopMissing")||t.has("desktopFirstGap")){
                number(t.get("desktopBlocks"),1,81000000,true);
                long blocks=t.getLong("desktopBlocks");
                number(t.get("desktopMissing"),0,blocks,true);
                number(t.get("desktopPeak"),1,blocks,true);
                if(t.getLong("desktopMissing")>0)
                    number(t.get("desktopFirstGap"),0,(blocks-1)*512,true);
                else check(!t.has("desktopFirstGap"));
            }
            double seconds=t.getLong("frames")/48000.;
            field(t,"trim",0,seconds);field(t,"end",0,seconds+.00000001);
            check(Math.round(t.getDouble("end")*48000)>Math.round(t.getDouble("trim")*48000));
        }
    }
    private static void validate(JSONObject p) throws Exception {
        check(p.get("title") instanceof String && p.getString("title").length()<=512);
        number(p.get("bpm"),40,240,true);number(p.get("bars"),1,100000,true);
        number(p.get("from"),0,p.getInt("bars")-1,true);
        number(p.get("to"),p.getInt("from")+1,p.getInt("bars"),true);
        field(p,"master",0,2);field(p,"a",0,1.5);field(p,"b",0,1.5);
        JSONObject lyrics=p.getJSONObject("lyrics");
        Iterator<String> it=lyrics.keys();
        while(it.hasNext()){
            String k=it.next();
            check(k.matches("[0-9]{1,6}") && lyrics.get(k) instanceof String && lyrics.getString(k).length()<=1024);
        }
        JSONArray tracks=p.getJSONArray("tracks");
        for(int i=0;i<tracks.length();i++)validateTrack(tracks.getJSONObject(i));
    }

    static void write(File root,JSONObject source,OutputStream target) throws Exception {
        JSONObject p=new JSONObject(source.toString());
        validate(p);
        p.remove("id");p.remove("format");
        JSONArray tracks=p.getJSONArray("tracks");
        Map<String,String> names=new LinkedHashMap<>();
        for(int i=0;i<tracks.length();i++) {
            JSONObject t=tracks.getJSONObject(i);
            if(!t.has("file"))continue;
            String name=t.getString("file");
            check(Engine.audio(root,name).length()==2*t.getLong("frames"));
            if(!names.containsKey(name))names.put(name,"RHit/"+names.size()+".pcm");
            t.put("file",names.get(name));t.remove("peaks");
        }
        byte[] json=p.toString().getBytes(StandardCharsets.UTF_8);
        if(json.length>DOC_LIMIT)throw new IOException("Project metadata exceeds 6 MiB");
        try(ZipOutputStream output=new ZipOutputStream(target)) {
            output.setLevel(1);
            output.putNextEntry(new ZipEntry(DOC));
            output.write(json);output.closeEntry();
            byte[] buffer=new byte[65536];
            for(Map.Entry<String,String> entry:names.entrySet()){
                output.putNextEntry(new ZipEntry(entry.getValue()));
                try(FileInputStream in=new FileInputStream(Engine.audio(root,entry.getKey()))){
                    int count;
                    while((count=in.read(buffer))!=-1)output.write(buffer,0,count);
                }
                output.closeEntry();
            }
            output.putNextEntry(new ZipEntry("RHit/complete"));output.closeEntry();
        }
    }

    interface Save { void save(JSONObject p) throws Exception; }
    static JSONObject read(File root,InputStream source,Save save) throws Exception {
        ArrayList<File> allocated=new ArrayList<>();
        boolean committed=false;
        try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(source,65536))) {
            byte[] buffer=new byte[65536];
            ZipEntry entry=in.getNextEntry();
            check(entry!=null && DOC.equals(entry.getName()));
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            int n;
            while((n=in.read(buffer))!=-1) {
                check(data.size()+n<=DOC_LIMIT);
                data.write(buffer,0,n);
            }
            String document=data.toString("UTF-8");
            int depth=0; boolean quoted=false;
            for(int i=0;i<document.length();i++) {
                char c=document.charAt(i);
                if(quoted && c=='\\')i++;
                else if(c=='"')quoted=!quoted;
                else if(!quoted && (c=='{'||c=='['))check(++depth<=12);
                else if(!quoted && (c=='}'||c==']'))check(--depth>=0);
            }
            check(!quoted && depth==0);
            JSONObject p=new JSONObject(document);
            validate(p);
            p.put("id",UUID.randomUUID().toString());
            JSONArray tracks=p.getJSONArray("tracks");
            Map<String,JSONObject> files=new HashMap<>();
            long budget=Math.max(0,root.getUsableSpace()-32L*1024*1024);
            for(int i=0;i<tracks.length();i++) {
                JSONObject track=tracks.getJSONObject(i);
                if(!track.has("file"))continue;
                String name=track.getString("file");
                if(!files.containsKey(name)) {
                    check(name.equals("RHit/"+files.size()+".pcm"));
                    entry=in.getNextEntry();
                    check(entry!=null && name.equals(entry.getName()));
                    long bytes=2*track.getLong("frames");
                    if(bytes>budget)throw new IOException("Insufficient storage to restore project");
                    budget-=bytes;
                    File file=File.createTempFile("take",".pcm",root);
                    allocated.add(file);
                    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file),65536)) {
                        while((n=in.read(buffer))!=-1) {
                            check(n<=bytes);
                            bytes-=n;
                            out.write(buffer,0,n);
                        }
                        check(bytes==0);
                    }
                    files.put(name,Take.describe(file));
                }
                JSONObject audio=files.get(name);
                check(audio.getLong("frames")==track.getLong("frames"));
                track.put("file",audio.getString("file")).put("peaks",audio.getJSONArray("peaks"))
                    .put("samplePeak",audio.getInt("samplePeak")).put("fullScale",audio.getLong("fullScale"));
            }
            entry=in.getNextEntry();
            check(entry!=null && "RHit/complete".equals(entry.getName()) && in.read()==-1 && in.getNextEntry()==null);
            save.save(p);
            committed=true;
            return p;
        } finally {
            if(!committed)for(File file:allocated)file.delete();
        }
    }
}
