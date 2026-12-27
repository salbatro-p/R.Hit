// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit.viewcheck;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;
import java.util.concurrent.*;

public final class Page extends Activity {
    final BlockingQueue<String> result=new LinkedBlockingQueue<>();
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        WebView page=new WebView(this);
        page.getSettings().setBlockNetworkLoads(true);
        setContentView(page);
        page.setWebViewClient(new WebViewClient(){
            @Override public void onPageFinished(WebView view,String url){
                if(!url.startsWith("data:"))return;
                view.postVisualStateCallback(1,new WebView.VisualStateCallback(){
                    @Override public void onComplete(long id){
                        result.offer("Offline provider check".equals(page.getTitle())?
                            "PAGE VISIBLE":"UNEXPECTED TITLE");
                    }
                });
            }
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
                setContentView(new android.view.View(Page.this));
                view.destroy();
                result.offer("RENDERER LOST, didCrash="+detail.didCrash());
                return true;
            }
        });
        page.loadData("<title>Offline provider check</title><p>Local text</p>","text/html","utf-8");
    }
}
