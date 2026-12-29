// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.graphics.*;
import android.view.View;
import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;

/** Native master display. A slow display can skip updates, never queue audio work. */
final class SpectrumView extends View {
    private final int[] visible=new int[DisplaySpectrum.BANDS], next=new int[DisplaySpectrum.BANDS];
    private final Rect clipped=new Rect();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float inset;
    private Shader fill;
    private DisplaySpectrum active;
    private boolean pending;

    SpectrumView(Studio owner){
        super(owner);
        inset=owner.getResources().getDisplayMetrics().density*9;
    }
    void refresh(DisplaySpectrum frame){
        if(active!=frame){
            active=frame;
            Arrays.fill(visible,0);
            invalidate();
        }
        if(pending||frame==null||!getLocalVisibleRect(clipped))return;
        pending=true;
        ForkJoinPool.commonPool().execute(()->{
            boolean valid=frame.copyTo(next);
            post(()->{
                pending=false;
                if(valid&&frame==active&&isAttachedToWindow()){
                    System.arraycopy(next,0,visible,0,visible.length);
                    invalidate();
                }
            });
        });
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        fill=new LinearGradient(0,inset,0,h-inset,0xff8cf3ee,0xff7786ff,Shader.TileMode.CLAMP);
    }
    @Override protected void onDraw(Canvas c){
        float height=getHeight()-2*inset, bottom=getHeight()-inset;
        float width=(getWidth()-2*inset)/visible.length;
        if(width<=0||height<=0)return;
        paint.setShader(null);paint.setColor(0xff354069);
        for(int i=0;i<4;i++){
            float y=bottom-height*i/4;
            c.drawLine(inset,y,getWidth()-inset,y,paint);
        }
        paint.setShader(fill);
        for(int i=0;i<visible.length;i++){
            if(visible[i]==0)continue;
            float left=inset+(i+.15f)*width;
            c.drawRoundRect(left,bottom-height*visible[i]/100,left+.7f*width,bottom,
                .23f*width,.23f*width,paint);
        }
    }
}
