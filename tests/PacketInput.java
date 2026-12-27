// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.*;
import org.json.*;

/** A USB source disconnects in the middle of its last packet. No microphone is used. */
public final class PacketInput extends Smoke {
    @Override public void onStart(){
        Bundle output=new Bundle();
        try{
            Intent intent=new Intent(getTargetContext(),Studio.class).setAction("p.rhit.NATIVE")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            studio=(Studio)startActivitySync(intent);
            if(studio.checkSelfPermission(android.Manifest.permission.INTERNET)==0)
                throw new IOException("Unexpected INTERNET permission");
            disconnectedTake();
            output.putString("stream","RHIT PACKET INPUT PASS\n");
            finish(-1,output);
        }catch(Throwable ex){
            output.putString("stream","FAIL "+android.util.Log.getStackTraceString(ex));
            finish(0,output);
        }
    }

    private void disconnectedTake()throws Exception{
        JSONObject p=Arrangement.create("USB interruption");
        String id=p.getString("id");
        studio.library.save(p.toString());
        Studio.Bridge bridge=studio.new Bridge();
        mainThread(()->bridge.run("connect","{}"));
        try{
            long deadline=SystemClock.elapsedRealtime()+45000;
            while(studio.link==null && SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(30);
            AudioLink link=studio.link;
            if(link==null)throw new IOException("Missing USB link");
            String request=p.put("usb",true).put("sec",1.25).put("ar",true).toString();
            mainThread(()->bridge.run("record",request));
            while(studio.recording && studio.inputMeter.frames<512 && SystemClock.elapsedRealtime()<deadline)
                SystemClock.sleep(20);
            if(!studio.recording || studio.inputMeter.frames<512)throw new IOException("No initial silent packet");
            // A single outgoing block tells the fixture that capture is active.
            short[] trigger=new short[1024];
            trigger[0]=1937;
            link.output(trigger,512);
            awaitJob();
            if(studio.recording||studio.library.head(id)!=1||!studio.journal.pending().isEmpty())
                throw new IOException("Original project changed or recovery incomplete");
            String recovered=new JSONArray(studio.library.list()).getJSONArray(0).getString(0);
            JSONObject copy=new JSONObject(studio.library.load(recovered,0)).getJSONObject("p");
            if(id.equals(recovered)||!copy.getString("title").startsWith("تسجيل مستعاد"))
                throw new IOException("Missing Arabic recovery project");
            JSONObject clip=copy.getJSONArray("tracks").getJSONObject(0);
            File file=Engine.audio(studio.getFilesDir(),clip.getString("file"));
            int payload=160*512;
            long size=clip.getLong("frames"), prefix=size-payload;
            if(prefix<512 || prefix%512!=0 || file.length()!=2*size || clip.getDouble("at")!=1.25 ||
               clip.getLong("desktopBlocks")*512!=size || clip.getLong("desktopMissing")!=0 ||
               link.drops.get()!=0 || size!=studio.inputMeter.frames)
                throw new IOException("Packet count, drop or timing mismatch, frames="+size);
            byte[] bytes=java.nio.file.Files.readAllBytes(file.toPath());
            for(int i=0;i<size;i++){
                short expected=i<prefix?0:(short)((i-prefix)*953+((i-prefix)>>9)*87+615);
                short sample=(short)((bytes[i*2]&255)|(bytes[2*i+1]<<8));
                if(expected!=sample)throw new IOException("Wrong PCM sample at "+i);
            }
            progress("Received "+prefix+" silent frames then "+payload+" exact samples. Partial packet excluded");
            progress("Separate Arabic recovery project at 1.25 s. Original revision 1, no pending capture, zero drops");
        }finally{
            bridge.run("stop","{}");
            mainThread(studio::unlink);
        }
    }
}
