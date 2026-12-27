// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.*;
import org.json.*;

/** Drive the production desktop-input path in the signed APK, then inspect the stored PCM. */
public final class DesktopInput extends Smoke {
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            Intent intent=new Intent(getTargetContext(),Studio.class).setAction("p.rhit.NATIVE")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            studio=(Studio)startActivitySync(intent);
            if(studio.checkSelfPermission(android.Manifest.permission.INTERNET)==0)
                throw new IOException("Unexpected INTERNET permission");
            loopback();
            result.putString("stream","RHIT DESKTOP INPUT PASS\n");finish(-1,result);
        }catch(Throwable failure){
            result.putString("stream","FAIL "+android.util.Log.getStackTraceString(failure));finish(0,result);
        }
    }

    // A 64-sample marker is repeated across packet boundaries. Only mix_L is patched
    // to the record port. The right channel carries its inverse to catch a wrong route.
    static int marker(int i){return ((i*37+19)&63)*103-3229;}

    void loopback()throws Exception {
        JSONObject p=Arrangement.create("Desktop input test");
        String id=p.getString("id");
        studio.library.save(p.toString());
        Studio.Bridge bridge=studio.new Bridge();
        mainThread(()->bridge.run("connect","{}"));
        long deadline=SystemClock.elapsedRealtime()+30000;
        while(studio.link==null&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(50);
        AudioLink link=studio.link;
        if(link==null)throw new IOException("AudioLink unavailable");
        try {
            String request=p.put("usb",true).put("sec",.25).put("backing",false).toString();
            mainThread(()->bridge.run("record",request));
            short[] stereo=new short[1024];
            for(int i=0;i<512;i++){
                stereo[2*i]=(short)marker(i);
                stereo[2*i+1]=(short)-marker(i);
            }
            deadline=SystemClock.elapsedRealtime()+30000;
            int offered=0;
            while(studio.recording&&studio.inputMeter.frames<96000&&SystemClock.elapsedRealtime()<deadline){
                link.output(stereo,512);offered++;
                SystemClock.sleep(16);
            }
            if(!studio.recording||studio.inputMeter.frames<96000)throw new IOException("Desktop capture stalled");
            bridge.run("stop","{}");
            awaitJob();
            if(studio.library.head(id)!=2||!studio.journal.pending().isEmpty())
                throw new IOException("Failed to commit desktop audio");
            JSONObject stored=new JSONObject(studio.library.load(id,0)).getJSONObject("p");
            JSONObject take=stored.getJSONArray("tracks").getJSONObject(0);
            File pcm=Engine.audio(studio.getFilesDir(),take.getString("file"));
            if(take.getDouble("at")!=.25||pcm.length()!=studio.inputMeter.frames*2||
               take.getLong("frames")!=studio.inputMeter.frames)throw new IOException("Take metadata");
            int matches=0,run=0,invalid=0;
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(pcm)))){
                for(long n=pcm.length()/2;n>0;n--){
                    int x=(short)(in.readUnsignedByte()|(in.readUnsignedByte()<<8));
                    if(Math.abs(x-marker(run))<=1){
                        if(++run==64){matches++;run=0;}
                    }else{
                        if(x!=0)invalid++;
                        run=0;
                    }
                }
            }
            progress("Desktop input frames="+studio.inputMeter.frames+" probe blocks offered="+offered+
                " complete markers="+matches+" unexpected samples="+invalid+" Android drops="+link.drops.get());
            long blocks=take.getLong("desktopBlocks"), gaps=take.getLong("desktopMissing");
            progress("USB blocks="+blocks+" peak="+take.getInt("desktopPeak")+" missing="+gaps+
                " output drops="+link.outputDrops.get());
            if(blocks*512!=studio.inputMeter.frames||gaps!=0||link.outputDrops.get()!=0||link.drops.get()!=0)
                throw new IOException("Desktop packet loss");
            // JACK periods may split packets. Check sustained signal, not just one matching sample.
            if(matches<64||invalid!=0)throw new IOException("Incorrect desktop signal");
            if(studio.library.load(id,-1)==null||studio.library.head(id)!=1||
               studio.library.load(id,1)==null||studio.library.head(id)!=2)throw new IOException("Desktop history");
            progress("Stored left-channel probe, frame count, 250 ms position, undo and redo verified");
        }finally{
            bridge.run("stop","{}");
            mainThread(studio::unlink);
        }
        if(studio.link!=null)throw new IOException("Link still open");
    }
}
