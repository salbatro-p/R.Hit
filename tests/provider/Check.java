// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit.viewcheck;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.webkit.WebView;
import java.util.concurrent.TimeUnit;

public final class Check extends Instrumentation {
    @Override public void onCreate(Bundle params){super.onCreate(params);start();}
    @Override public void onStart(){
        Bundle output=new Bundle();
        try{
            long start=android.os.SystemClock.elapsedRealtime();
            Intent intent=new Intent(getTargetContext(),Page.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Page page=(Page)startActivitySync(intent);
            PackageInfo info=WebView.getCurrentWebViewPackage();
            // In software emulation a renderer can take over two minutes to exit.
            // Record the OS callback independently of this test's timeout.
            String result=page.result.poll(300,TimeUnit.SECONDS);
            long elapsed=android.os.SystemClock.elapsedRealtime()-start;
            output.putString("stream","WebView provider "+info.packageName+" "+info.versionName+
                "\nActivity launch to result (ms) "+elapsed+", callback wait limit 300 s"+
                "\nStatic data URL, JavaScript off, no bridge or app assets\n"+(result==null?"TIMEOUT":result)+"\n");
            finish("PAGE VISIBLE".equals(result)?-1:0,output);
        }catch(Exception ex){
            output.putString("stream","Provider check could not run "+ex+"\n");
            finish(0,output);
        }
    }
}
