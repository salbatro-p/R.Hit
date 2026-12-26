package p.rhit;
import java.io.*;
import org.json.*;

public final class NativeTest {
    public static void verify() throws Exception {
        for(int pass=0;pass<2;pass++) {
            for(String key:new String[]{"low","force","verb","chain"}) {
                JSONObject settings=new JSONObject();
                if(key.equals("chain"))settings.put("low",6).put("force",.4).put("verb",.3);
                else settings.put(key,key.equals("low")?8:.8);
                double delta=0,energy=0;
                try(Rack rack=new Rack(settings)){
                    double[] audio=new double[512];
                    for(int b=0;b<30;b++) {
                        int n=b==29?113:512;
                        for(int i=0;i<n;i++)audio[i]=.2*Math.sin((b*512+i)*.02);
                        rack.apply(audio,n);
                        for(int i=0;i<n;i++) {
                            if(!Double.isFinite(audio[i]))throw new IOException(key+" nonfinite");
                            delta+=Math.abs(audio[i]-.2*Math.sin((b*512+i)*.02));
                            energy+=Math.abs(audio[i]);
                        }
                    }
                }
                if(delta<1 || energy<1)throw new IOException(key+" ineffective "+delta+" "+energy);
                System.out.println(key+" difference "+delta);
            }
            System.loadLibrary("rhitara");
            short[] pcm=new short[48000];
            for(int i=0;i<pcm.length;i++)pcm[i]=(short)((i/12000+1)*2000);
            int[] order={2,0,3,1};
            Slices.render(pcm,order);
            for(int j=0;j<order.length;j++) {
                if(pcm[12000*j+300]!=(order[j]+1)*2000)throw new IOException("ARA region "+j+" "+pcm[12000*j+300]);
            }
            System.out.println("ARA2 slice render pass");
        }
    }
    public static void main(String[] args)throws Exception{verify();}
}
