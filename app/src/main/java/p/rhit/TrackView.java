// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import org.json.*;
import java.util.function.DoubleConsumer;

/** Real take peaks or MIDI event locations, projected onto the project timeline. */
final class TrackView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final int color;
    private final double seconds;
    private final JSONObject track;
    private final double bars;
    private final DoubleConsumer seek;
    double cursor;
    TrackView(Context context,JSONObject p,JSONObject t,int tint,DoubleConsumer onSeek) {
        super(context);color=tint;track=t;seek=onSeek;
        dp=getResources().getDisplayMetrics().density;
        bars=p.optInt("bars");seconds=bars*240/p.optInt("bpm");
        setContentDescription(t.optString("name"));
        setClickable(true);
    }
    @Override protected void onDraw(Canvas canvas) {
        float w=getWidth(),h=getHeight();
        paint.setColor(0xffe6eaf5);paint.setStrokeWidth(dp);
        for(int bar=1;bar<bars;bar+=Math.max(1,(int)Math.ceil(bars/24))){
            float x=(float)(w*bar/bars);
            canvas.drawLine(x,0,x,h,paint);
        }
        paint.setColor(color);
        JSONArray peaks=track.optJSONArray("peaks");
        if(peaks!=null&&peaks.length()>0){
            double trim=track.optDouble("trim"),at=track.optDouble("at");
            double end=track.optDouble("end"),length=track.optDouble("frames")/Dsp.SR;
            float left=(float)(w*at/seconds),right=(float)(left+w*(end-trim)/seconds);
            paint.setAlpha(31);canvas.drawRoundRect(left,0,right,h,5*dp,5*dp,paint);
            paint.setAlpha(255);paint.setStrokeWidth(1.7f*dp);
            for(float x=left;x<Math.min(w,right);x+=3*dp) {
                int k=(int)((trim+(x-left)/w*seconds)/length*peaks.length());
                float extent=Math.max(dp,h*.46f*peaks.optInt(k)/100);
                canvas.drawLine(x,h/2-extent,x,h/2+extent,paint);
            }
        }
        JSONArray notes=track.optJSONArray("notes");
        if(notes!=null)for(int i=0;i<notes.length();i++){
            JSONArray n=notes.optJSONArray(i);
            float x=(float)(w*n.optDouble(0)/(bars*16));
            float y=(float)(h*(1- Math.max(.1,Math.min(.9,(n.optInt(1)-27)/64.))));
            float end=(float)(x+w*n.optDouble(2)/(bars*16));
            paint.setAlpha((int)(100+155*n.optDouble(3)));
            canvas.drawRoundRect(x,y-1.6f*dp,Math.max(end,x+2*dp),y+1.6f*dp,dp,dp,paint);
        }
        paint.setColor(0xff192343);paint.setStrokeWidth(1.4f*dp);
        float pos=(float)(w*cursor/seconds);
        canvas.drawLine(pos,0,pos,h,paint);
        canvas.drawCircle(pos,3*dp,3*dp,paint);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(e.getAction()==MotionEvent.ACTION_UP) {
            seek.accept(seconds*Math.min(1,Math.max(0,e.getX()/getWidth())));
            performClick();
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
