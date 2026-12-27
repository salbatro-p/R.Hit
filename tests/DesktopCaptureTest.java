// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.IOException;
import java.util.Random;
import java.util.concurrent.*;
import org.json.JSONObject;

public final class DesktopCaptureTest {
    static final int N=DesktopCapture.FRAMES,C=DesktopCapture.CAPACITY;
    static short value(int block,int i){return (short)(block*113+i*241+9);}
    static byte[] block(int k){
        byte[] pcm=new byte[N*2];
        for(int i=0;i<N;i++){
            short x=value(k,i);
            pcm[i*2]=(byte)x;pcm[i*2+1]=(byte)(x>>8);
        }
        return pcm;
    }
    static void verify(DesktopCapture q,int k,boolean gap)throws Exception{
        short[] out=new short[N];
        assert q.read(out)==N;
        for(int i=0;i<N;i++)assert out[i]==(gap?0:value(k,i)):"Wrong frame "+k+" / "+i;
    }
    static JSONObject stats(DesktopCapture q,long blocks)throws Exception{
        JSONObject t=new JSONObject().put("frames",blocks*N);
        q.annotate(t);
        assert t.getLong("desktopBlocks")==blocks;
        return t;
    }
    // Randomized bursts let the producer outrun the file writer, then recover.
    // An independent array models the expected time slots, including the last gap.
    static void bursts()throws Exception{
        DesktopCapture q=new DesktopCapture();
        Random rnd=new Random(4326);
        int total=0,lost=0;
        for(int pass=0;pass<96;pass++){
            q.begin();
            int blocks=1+rnd.nextInt(2048),next=0,held=0,first=-1,gaps=0;
            boolean[] gap=new boolean[blocks];
            for(int i=0;i<blocks;i++){
                if(rnd.nextInt(64)==0){
                    int end=next+rnd.nextInt(i-next+1);
                    for(;next<end;next++){
                        verify(q,next,gap[next]);
                        if(!gap[next])held--;
                    }
                }
                boolean accepted=q.offer(block(i));
                assert accepted==(held<C);
                if(accepted)held++;
                else{
                    gap[i]=true;
                    if(first==-1)first=i;
                    gaps++;
                }
            }
            q.stop();
            while(next<blocks){verify(q,next,gap[next]);next++;}
            assert q.read(new short[N])==0;
            JSONObject summary=stats(q,blocks);
            assert summary.getLong("desktopMissing")==gaps;
            assert summary.optLong("desktopFirstGap",-N)==(long)first*N;
            total+=blocks;lost+=gaps;
        }
        assert lost>0 && lost<total;
        System.out.println("Desktop jitter: 96 takes, "+total+" slots, "+lost+" forced overflow slots, all samples verified");
    }

    public static void main(String[] args)throws Exception{
        bursts();
        DesktopCapture q=new DesktopCapture();
        q.offer(block(-1));
        q.begin();
        for(int i=0;i<C;i++)assert q.offer(block(i));
        for(int i=C;i<C+7;i++)assert !q.offer(block(i));
        for(int i=0;i<77;i++)verify(q,i,false);
        for(int i=C+7;i<C+84;i++)assert q.offer(block(i));
        assert !q.offer(block(C+84));
        q.stop();
        q.offer(block(0));
        try{stats(q,77);throw new AssertionError("Premature finalization");}catch(IOException expected){}
        for(int i=77;i<C+85;i++)verify(q,i,i>=C&&i<C+7||i==C+84);
        assert q.read(new short[N])==0;
        JSONObject t=stats(q,C+85);
        assert t.getLong("desktopMissing")==8&&t.getLong("desktopPeak")==C;
        assert t.getLong("desktopFirstGap")==C*N;
        System.out.println("Desktop capture: full "+C+"-packet drain, wrap, 7 middle gaps and 1 trailing gap preserved");
        q.begin();
        q.offer(block(0));
        q.stop();
        verify(q,0,false);
        assert q.read(new short[N])==0;
        assert stats(q,1).getLong("desktopMissing")==0&&!stats(q,1).has("desktopFirstGap");
        ExecutorService jobs=Executors.newSingleThreadExecutor();
        try{
            q.begin();
            CountDownLatch ready=new CountDownLatch(1);
            Future<Integer> stopped=jobs.submit(()->{
                synchronized(q){
                    ready.countDown();
                    return q.read(new short[N]);
                }
            });
            assert ready.await(3,TimeUnit.SECONDS);
            q.stop();
            assert stopped.get(3,TimeUnit.SECONDS)==0;
            q.begin();
            int blocks=16384;
            // Bound the in-flight count so this case must retain all samples, regardless of scheduling.
            Semaphore permits=new Semaphore(C);
            Future<?> reader=jobs.submit(()->{
                for(int i=0;i<blocks;i++){verify(q,i,false);permits.release();}
                assert q.read(new short[N])==-1;
                return null;
            });
            for(int i=0;i<blocks;i++){
                assert permits.tryAcquire(3,TimeUnit.SECONDS);
                assert q.offer(block(i));
            }
            q.disconnect();
            reader.get(5,TimeUnit.SECONDS);
            assert stats(q,blocks).getLong("desktopMissing")==0;
            try{q.begin();throw new AssertionError("Reopened a disconnected stream");}catch(IOException expected){}
            System.out.println("Desktop capture: "+(N*blocks)+" concurrent samples match, stop, restart and disconnect passed");
        }finally{jobs.shutdownNow();}
    }
}
