// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.Arrays;

/** One native renderer per live Engine. All buffers and schedules are built before rendering. */
final class LiveMix implements Closeable {
    private static native long create(double beat,long duration,double master,boolean click,boolean limit)throws IOException;
    private static native void lane(long mix,double[] settings,double[] events,double[][] curves)throws IOException;
    private static native void supply(long mix,int index,double[] samples,int count)throws IOException;
    private static native void render(long mix,long frame,short[] output,int count)throws IOException;
    private static native void destroy(long mix);

    private final Engine engine;
    private final int[] external;
    private long handle;

    LiveMix(Engine e)throws IOException{
        System.loadLibrary("rhithost");
        engine=e;
        int supplied=0;
        int[] sources=new int[e.lanes.length];
        handle=create(e.beat,e.duration,e.master,e.click,e.limit);
        boolean ok=false;
        try{
            for(int i=0;i<e.lanes.length;i++){
                Engine.Lane l=e.lanes[i];
                // The regular DSP graph still owns PCM readers, plug-ins and
                // nontrivial effect chains. Never omit a processor to save time.
                boolean java=l.enabled&&(l.reader!=null||l.rack.enabled()||!simple(l));
                if(java)sources[supplied++]=i;
                double[] options={l.enabled?1:0,java?1:0,l.kit?1:0,l.type,
                    l.gain,e.buses[l.group],l.pan,l.send,l.space,l.cut};
                double[] notes=new double[java||!l.enabled?0:Math.multiplyExact(l.notes.length,5)];
                for(int k=0;k<notes.length;k+=5){
                    Engine.Note n=l.notes[k/5];
                    notes[k]=n.start;notes[k+1]=n.length;notes[k+2]=n.pitch;
                    notes[k+3]=n.freq;notes[k+4]=n.level;
                }
                lane(handle,options,notes,l.automation);
            }
            external=Arrays.copyOf(sources,supplied);
            ok=true;
        }finally{if(!ok)close();}
    }
    private static boolean simple(Engine.Lane l){
        if(l.dry)return true;
        if(l.gate!=0||l.drive!=0||l.pitch!=null||l.compression!=0)return false;
        int filters=0;
        for(int j=0;j<l.order.length;j++){
            if(l.inputs[j]!=j||l.blend[j]!=1)return false;
            if(l.order[j]==1)filters++;
        }
        return filters==1;
    }
    void block(short[] out,int n)throws IOException{
        if(handle==0||n<1||n>Engine.BLOCK||out.length<n*2)throw new IOException("Invalid live block");
        for(int i:external){
            engine.lanes[i].fill(engine.stems[i],n);
            supply(handle,i,engine.stems[i],n);
        }
        render(handle,engine.frame,out,n);
        engine.frame+=n;
    }
    @Override public void close(){if(handle!=0){destroy(handle);handle=0;}}
}
