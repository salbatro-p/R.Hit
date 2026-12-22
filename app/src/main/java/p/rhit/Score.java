// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import java.io.*;
import org.json.*;

final class Score {
    static void print(JSONObject p,OutputStream out) throws Exception {
        PdfDocument pdf=new PdfDocument(); try {
            Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
            JSONArray tracks=p.getJSONArray("tracks");
            int page=0;
            for(int k=0;k<tracks.length();k++) {
                JSONObject t=tracks.getJSONObject(k);
                if(t.has("file")) continue;
                JSONArray notes=t.getJSONArray("notes");
                for(int start=0;start<p.getInt("bars");start+=12) {
                    PdfDocument.Page sheet=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,++page).create());
                    Canvas c=sheet.getCanvas();
                    ink.setColor(0xff344dee); ink.setTextSize(20);
                    c.drawText("R.Hit   /   "+p.getString("title"),36,46,ink);
                    ink.setColor(0xff172139); ink.setTextSize(13);
                    c.drawText(t.getString("name")+"   ·   "+p.getInt("bpm")+" BPM    4/4",36,72,ink);
                    for(int bar=start;bar<Math.min(start+12,p.getInt("bars"));bar++) {
                        int x=36+(bar%2)*262,y=122+(bar-start)/2*120;
                        ink.setTextSize(10);
                        c.drawText(""+(bar+1),x,y-17,ink);
                        ink.setStrokeWidth(.6f);
                        for(int line=0;line<5;line++) c.drawLine(x,y+line*8,x+262,y+line*8,ink);
                        for(int xx=x;xx<=x+262;xx+=262) c.drawLine(xx,y,xx,y+32,ink);
                        JSONObject words=p.optJSONObject("lyrics");
                        if(words!=null) {
                            ink.setTextSize(12);
                            String word=words.optString(""+bar,"");
                            c.drawText(word.substring(0,ink.breakText(word,true,251,null)),x+4,y+72,ink);
                        }
                        ink.setTextSize(9);
                        for(int i=0;i<notes.length();i++) {
                            JSONArray n=notes.getJSONArray(i);
                            double step=n.getDouble(0)-bar*16;
                            if(step<0 || step>=16) continue;
                            int m=n.getInt(1);
                            int degree=new int[]{0,0,1,1,2,3,3,4,4,5,5,6}[m%12];
                            int pos=(m/12-5)*7+degree;
                            float a=x+12+(float)step*15, b=y+40-4*Math.max(-2,Math.min(17,pos));
                            if(t.getString("kind").equals("kit")) b=y+(m==36?28:m==38?12:0);
                            for(int yy=y+40;yy<=b;yy+=8)c.drawLine(a-7,yy,a+7,yy,ink);
                            for(int yy=y-8;yy>=b;yy-=8)c.drawLine(a-7,yy,a+7,yy,ink);
                            if("010100101010".charAt(m%12)=='1') c.drawText("#",a-10,b+3,ink);
                            ink.setStyle(n.getDouble(2)>=8?Paint.Style.STROKE:Paint.Style.FILL);
                            c.drawOval(a-4,b-3,a+4,b+3,ink); ink.setStyle(Paint.Style.FILL);
                            if(n.getDouble(2)<16) {
                                c.drawLine(a+4,b,a+4,b-20,ink);
                                if(n.getDouble(2)<4)c.drawLine(a+4,b-20,a+10,b-14,ink);
                                if(n.getDouble(2)<2)c.drawLine(a+4,b-15,a+10,b-9,ink);
                            }
                        }
                    }
                    c.drawText("R.Hit    /    "+page,36,815,ink);
                    pdf.finishPage(sheet);
                }
            }
            if(page==0) throw new IOException("Add an instrument first");
            pdf.writeTo(out);
        } finally { pdf.close(); }
    }
}
