// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.ZipFile;
import org.json.*;

/** Run write and read in different ART processes, each with just one app APK. */
public final class AndroidTransfer {
    static final String LINE="تجربة نقل التسجيل";
    static void check(boolean condition,String detail){
        if(!condition)throw new AssertionError(detail);
    }

    static void write(File work,File root,File archive)throws Exception{
        JSONObject project;
        try(ZipFile apk=new ZipFile(new File(root,"base.apk"));
            BufferedReader in=new BufferedReader(new InputStreamReader(
                apk.getInputStream(apk.getEntry("assets/demo-en.json")),"UTF-8"))){
            project=new JSONObject(in.readLine());
        }
        project.put("id","original");
        project.getJSONObject("lyrics").put("1",LINE);
        JSONArray tracks=project.getJSONArray("tracks");
        File take=Engine.audio(root,"original.pcm");
        byte[] samples=new byte[96000];
        new Random(431).nextBytes(samples);
        Files.write(take.toPath(),samples);
        JSONObject info=Take.describe(take);
        JSONObject clip=new JSONObject(tracks.getJSONObject(0).toString());
        for(Iterator<String> it=info.keys();it.hasNext();){
            String key=it.next();
            clip.put(key,info.get(key));
        }
        clip.put("kind","mic").put("name","صوت").put("notes",new JSONArray())
            .put("trim",.25).put("end",.75).put("at",1.5);
        tracks.put(clip).put(new JSONObject(clip.toString()).put("at",3.5));
        try(OutputStream out=new FileOutputStream(archive)){
            SessionFile.write(root,project,out);
        }
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(new File(work,"reference.wav")))){
            FilesOut.export(project,root,"wav",out);
        }
        System.out.println("Original archive written, six tracks with two edits of a shared take");
    }

    static void read(File work,File root,File archive)throws Exception{
        final ArrayList<String> saved=new ArrayList<>();
        JSONObject project;
        try(InputStream in=new FileInputStream(archive)){
            project=SessionFile.read(root,in,p->saved.add(p.getString("id")));
        }
        String id=project.getString("id");
        check(saved.equals(Collections.singletonList(id)) && !id.equals("original") && !id.isEmpty(),"Project identity");
        check(LINE.equals(project.getJSONObject("lyrics").getString("1")),"Lyrics");
        JSONArray tracks=project.getJSONArray("tracks");
        check(tracks.length()==6,"Track count");
        String file=tracks.getJSONObject(4).getString("file");
        check(!"original.pcm".equals(file),"Original filename reused");
        for(int i=4;i<6;i++){
            JSONObject clip=tracks.getJSONObject(i);
            check(file.equals(clip.getString("file")) && clip.getDouble("at")==1.5+2*(i-4)
                && clip.getDouble("trim")==.25 && clip.getDouble("end")==.75,"Clip timing or shared file");
        }
        byte[] pcm=Files.readAllBytes(Engine.audio(root,file).toPath());
        check(pcm.length==96000 && Arrays.equals(pcm,Files.readAllBytes(
            new File(work,"old/original.pcm").toPath())),"Take samples");
        ByteArrayOutputStream mix=new ByteArrayOutputStream();
        FilesOut.export(project,root,"wav",mix);
        check(mix.size()>=1920044 && Arrays.equals(mix.toByteArray(),Files.readAllBytes(
            new File(work,"reference.wav").toPath())),"Export differed");
        System.out.println("Fresh identity, Arabic lyrics, clip timing, 48000 exact take frames and 480000 exact stereo WAV frames");
    }

    public static void main(String[] args)throws Exception{
        File work=new File(args[0]),root=new File(work,args[1]),archive=new File(work,"transfer.zip");
        if(args[1].equals("old"))write(work,root,archive);
        else if(args[1].equals("new"))read(work,root,archive);
        else throw new IllegalArgumentException();
    }
}
