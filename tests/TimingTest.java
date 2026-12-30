package p.rhit;

import java.util.Arrays;
import java.util.Random;
import org.json.*;

public final class TimingTest {
    static final DelayProbe probe=new DelayProbe();
    static final short[] output=probe.stereo();
    static short[] returned(int delay,int drift,double gain,int noise){
        short[] input=new short[DelayProbe.CAPTURE];
        Random r=new Random(339);
        for(int i=0;i<input.length;i++)input[i]=(short)(noise*(r.nextDouble()*2-1));
        for(int p=0;p<DelayProbe.COUNT;p++)for(int i=0;i<DelayProbe.LENGTH;i++){
            int pos=DelayProbe.FIRST+p*DelayProbe.GAP+i;
            input[pos+delay+p*drift]+=Math.round(gain*output[2*pos]);
        }
        return input;
    }
    static void require(int frames,short[] x){
        int result=probe.measure(x);
        if(result!=frames)throw new AssertionError("Expected "+frames+", measured "+result);
    }
    public static void main(String[] args)throws Exception{
        int block=Engine.BLOCK;
        long slow=15_000_000L,medium=6_000_000L,fast=600_000L;
        assert PlaybackBudget.primeFrames(true,false,slow,slow)==block;
        assert PlaybackBudget.primeFrames(false,true,slow,slow)==2*block;
        assert PlaybackBudget.primeFrames(false,false,fast,slow)==2*block;
        assert PlaybackBudget.primeFrames(false,false,slow,fast)==2*block;
        assert PlaybackBudget.primeFrames(false,false,fast,fast)==2*block;
        assert PlaybackBudget.primeFrames(false,false,medium,slow)==4*block;
        assert PlaybackBudget.primeFrames(false,false,slow,medium)==4*block;
        assert PlaybackBudget.primeFrames(false,false,slow,slow)==6*block;
        System.out.println("Live start: 8 queue decisions passed, backing and desktop unchanged");
        assert PlaybackBudget.reserve(2*block,2*block,24*block)==2*block;
        assert PlaybackBudget.reserve(4*block,2*block,24*block)==8*block;
        assert PlaybackBudget.reserve(6*block,2*block,8*block)==8*block;
        assert PlaybackBudget.reserve(6*block,18*block,24*block)==18*block;
        PlaybackBudget budget=new PlaybackBudget();
        assert !budget.prepare("a",1,medium)&&budget.prepare("a",2,medium);
        assert !budget.prepare("a",1,medium)&&!budget.prepare("a",2,fast);
        assert !budget.prepare("a",1,130_000_000)&&!budget.prepare("a",2,700_000);
        assert !budget.prepare("a",1,9_000_000)&&budget.prepare("a",2,9_000_000);
        assert !budget.prepare("a",1,1_000_000)&&!budget.prepare("a",2,1_000_000);
        for(int[] counts:new int[][]{{15,15,4},{100,4,10},{100,10,2}}){
            budget.observe("a",counts[0],counts[1],counts[2]);
            assert !budget.prepare("a",1,1)&&!budget.prepare("a",2,1);
        }
        budget.observe("a",100,10,9);
        assert !budget.prepare("b",1,1)&&!budget.prepare("b",2,1);
        budget.observe("a",100,5,3);
        assert !budget.prepare("a",1,1)&&budget.prepare("a",2,1);
        assert !budget.prepare("a",1,1)&&!budget.prepare("a",2,1);
        System.out.println("Playback budget: sustained load, isolated stall and project history passed");
        for(int i=0;i<output.length;i+=2){
            assert output[i]==output[i+1]&&Math.abs(output[i])<=3200;
        }
        for(int n:new int[]{0,1,24,1440,4267,18911,23999,24000})require(n,returned(n,0,.5,60));
        require(4312,returned(4312,0,-.4,100));
        require(1030,returned(1000,20,1,0));
        short[] echo=returned(8900,0,.55,15),tail=returned(9711,0,.17,0);
        for(int i=0;i<echo.length;i++)echo[i]+=tail[i];
        require(8900,echo);
        require(-1,new short[0]);require(-1,new short[DelayProbe.CAPTURE]);
        require(-1,returned(900,0,0,3000));require(-1,returned(24001,0,1,0));
        require(-1,returned(-500,0,1,0));require(-1,returned(400,49,1,0));
        short[] bad=returned(5000,0,1,0);
        bad[51]=Short.MAX_VALUE;require(-1,bad);
        bad[51]=0;Arrays.fill(bad,DelayProbe.FIRST,DelayProbe.FIRST+DelayProbe.GAP,(short)0);require(-1,bad);
        short[] twin=returned(6750,0,.52,0);
        for(int i=0;i<echo.length;i++)echo[i]+=twin[i];
        require(-1,echo);
        System.out.println("Delay probe: 11 known responses, 9 rejection cases passed");
        OverdubClock shortTake=new OverdubClock();
        for(int pairs=0;pairs<3;pairs++){
            JSONObject sparse=new JSONObject();
            shortTake.annotate(sparse,0);
            assert sparse.getInt("timingChecks")==pairs && sparse.getBoolean("checkTiming");
            shortTake.observe(2048*(pairs+1),2048*(pairs+1)-1024,48000);
        }
        assert !shortTake.warning()&&shortTake.count==3;
        assert OverdubClock.FIRST==2048 && OverdubClock.next(2048)==4096 && OverdubClock.next(49152)==57344;
        // A late first callback can leave no active playhead sample at all.
        OverdubClock lateStart=new OverdubClock();
        lateStart.observe(8192,48000,48000);
        assert lateStart.count==0 && lateStart.warning();
        System.out.println("Overdub checks: early sampling, missing playhead and fewer than three pairs warn before mixing");
        OverdubClock clock=new OverdubClock();
        clock.observe(8192,0,96000);
        for(int i=1;i<=3;i++)clock.observe(8192*i,8192*i-2310,96000);
        clock.observe(70000,96000,96000);
        assert clock.count==3&&clock.spread()==0&&!clock.warning();
        clock.observe(32768,36000,96000);
        assert clock.warning()&&clock.spread()==5542;
        JSONObject info=new JSONObject();clock.annotate(info,1);
        assert info.getBoolean("checkTiming")&&info.getLong("timingRange")==5542;
        DisplaySpectrum spectrum=new DisplaySpectrum();
        assert spectrum.read().equals("[]");
        short[] pcm=new short[1024];
        for(int i=0;i<512;i++)pcm[i*2]=(short)(30000*Math.sin(i*Math.PI/8));
        spectrum.offer(pcm,2);
        JSONArray bins=new JSONArray(spectrum.read());
        int max=0;
        for(int i=0;i<bins.length();i++)max=Math.max(max,bins.getInt(i));
        assert bins.length()==24&&max==99;
        spectrum.offer(new short[512],1);
        bins=new JSONArray(spectrum.read());
        for(int i=0;i<24;i++)assert bins.getInt(i)==0;
        System.out.println("Concurrent counter range and on-demand spectrum passed");
    }
}
