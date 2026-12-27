// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.zip.ZipFile;
import org.json.*;

/** Exercise the distributed APK's DEX, native plug-ins and model on Android ART.
 * No Activity, WebView, device microphone or signed-in user is involved. */
public final class AudioRuntime {
    public static void main(String[] args) throws Exception {
        NativeTest.verify();
        File dir=new File(args[0]);
        File file=new File(dir,"test.pcm"),tuned=new File(dir,"corrected.pcm");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file))){
            for(int i=0;i<48000;i++)
                FilesOut.le(out,(int)(12000*Math.sin(i*Math.PI*446/24000)+11000*Math.sin(i*Math.PI*659/24000)),2);
        }
        try(ZipFile apk=new ZipFile(new File(dir,"R.Hit.apk"));
            InputStream in=apk.getInputStream(apk.getEntry("assets/nmp.tflite"))){
            try(BufferedReader demo=new BufferedReader(new InputStreamReader(
                    apk.getInputStream(apk.getEntry("assets/demo-en.json")),"UTF-8"))){
                System.out.println(Smoke.compareLive(new JSONObject(demo.readLine()),dir));
            }
            JSONArray notes=new Poly().process(in,file,tuned,Take.describe(file),96);
            System.out.println("Android LiteRT notes "+notes);
            if(tuned.length()!=96000||notes.length()<2)throw new IOException("Inference output");
            double[] hz=Smoke.measuredTones(tuned);
            if(!Double.isFinite(hz[0]) || !Double.isFinite(hz[1]) ||
                Math.abs(hz[0]-440)>1 || Math.abs(hz[1]-659.255)>1)
                throw new IOException("Correction out of tune");
            System.out.println("Correction spectrum (Hz) "+java.util.Arrays.toString(hz));
        }
        System.out.println("RHIT ANDROID RUNTIME PASS");
    }
}
