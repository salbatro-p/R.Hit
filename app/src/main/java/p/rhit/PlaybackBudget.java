// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

/** Audio-worker state, scoped to an activity. No persistent device rating. */
final class PlaybackBudget {
    private static final long DEADLINE=1_000_000_000L*Engine.BLOCK/Dsp.SR;
    private String slowId;
    private long first;

    // Only add headroom for local playback when both probe blocks were slow.
    // Preserve the recording start and the short handoff to a desktop device.
    static int primeFrames(boolean backing,boolean desktop,long firstNs,long secondNs){
        if(backing)return Engine.BLOCK;
        if(desktop)return 2*Engine.BLOCK;
        long sustained=Math.min(firstNs,secondNs);
        int blocks=sustained>=DEADLINE*3/4?6:sustained>=DEADLINE*2/5?4:2;
        return blocks*Engine.BLOCK;
    }

    // On a constrained output path, let the worker fill more of the existing
    // AudioTrack capacity before a scheduling stall. The start threshold stays
    // small. Never change recording or companion latency for this optimization.
    static int reserve(int primed,int current,int capacity){
        if(primed<=2*Engine.BLOCK)return current;
        return Math.min(capacity,Math.max(current,2*primed));
    }

    void observe(String id,int blocks,int late,int underruns){
        // A single scheduling stall or a partial block at Stop is weak evidence.
        slowId=!id.isEmpty()&&blocks>=16&&underruns>=3&&late*20L>=blocks?id:null;
    }

    boolean prepare(String id,int block,long ns){
        // The caller only probes while output is still queued. Ignore the
        // cost of a single stall. Reserve half a block for I/O and scheduling
        // if both render calls consumed at least half the deadline.
        if(block==1){first=Math.min(ns,DEADLINE);return false;}
        if(block!=2)return false;
        boolean retry=id.equals(slowId);
        slowId=null;
        return retry || Math.min(first,ns)>=DEADLINE/2;
    }
}
