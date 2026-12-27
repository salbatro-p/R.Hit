// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.nio.file.Files;
import java.util.Random;
import org.json.*;

/** Reproducible live mix variations. No outside plug-in or device required. */
public final class LiveStress {
    static final String[] kinds={"kit","sine","bass","moog","exp","pad","keys"};
    public static void main(String[] args)throws Exception{
        boolean fallback=args[0].equals("fallback");
        String source=Files.readString(LiveMixTest.root.toPath().resolve("demo.json"));
        Random random=new Random(48000512);
        int[] tempi={30,288,93,137,249,55};
        int sessions=fallback?2:36;
        long frames=0,changed=0,peak=0;
        for(int i=0;i<sessions;i++){
            JSONObject p=new JSONObject(source).put("bpm",tempi[i%tempi.length])
                .put("limit",i%2==0).put("master",i%2==0?1.88:.55);
            JSONArray tracks=p.getJSONArray("tracks");
            for(int j=0;j<tracks.length();j++){
                JSONObject t=tracks.getJSONObject(j);
                String kind=kinds[(i+j)%kinds.length];
                JSONArray notes=new JSONArray();
                for(int k=0;k<24;k++){
                    int pitch=kind.equals("kit")?new int[]{36,38,42,46}[k%4]
                        :k==0?0:k==1?127:random.nextInt(128);
                    notes.put(new JSONArray().put(k<2?0:random.nextDouble()*24).put(pitch)
                        .put(k==0?1.0/120:1+random.nextDouble()*16).put(.12+.88*random.nextDouble()));
                }
                t.put("notes",notes).put("kind",kind).put("cut",j%2==0?1:.02+.97*random.nextDouble())
                    .put("room",random.nextDouble()).put("send",random.nextDouble()).put("pan",random.nextDouble()*2-1);
                if(j==1)t.put("auto",new JSONObject("{pan:[1,-1,0],room:[0,1],gain:[1,0.4,0.2],send:[0,1]}"));
                if(j==2&&i%3==0)t.put("mix_cut",.61).put("drive",.2);
            }
            try(Engine ref=new Engine(p,LiveMixTest.root,true,false);
                Engine live=new Engine(p,LiveMixTest.root,true,false)){
                live.enableLive();
                if(live.accelerated()==fallback)throw new AssertionError("Unexpected mixer");
                short[] a=new short[1024],b=new short[1024];
                for(int k=0;k<192;k++){
                    if(k==67||k==130)ref.frame=live.frame=random.nextInt((int)ref.duration/2);
                    int n=k==0?1:k==1?512:1+random.nextInt(512);
                    ref.render(a,n);live.renderLive(b,n);
                    if(ref.frame!=live.frame)throw new AssertionError("Transport");
                    for(int c=0;c<2*n;c++){
                        int delta=Math.abs(a[c]-b[c]);
                        if(delta>1||fallback&&delta!=0)
                            throw new AssertionError("Mix mismatch "+i+" block "+k+" sample "+c+" delta "+delta);
                        if(delta!=0)changed++;
                        peak=Math.max(peak,delta);
                    }
                    frames+=n;
                }
            }
        }
        System.out.println((fallback?"Java fallback":"Sanitized native")+" sessions="+sessions+
            " frames="+frames+" differing samples="+changed+" max PCM error="+peak);
    }
}
