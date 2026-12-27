// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.media.*;
import android.os.SystemClock;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;
import static p.rhit.Dsp.SR;

/** Queue the mix before opening the input. The capture loop never renders backing audio. */
final class Backing implements AutoCloseable {
    private final Studio app;
    private final Review mix;
    private AudioTrack output;
    private Future<?> feeder;
    private volatile boolean active;
    private final byte[] chunk=new byte[16384];
    private boolean preloaded;
    private long queued;

    Backing(Studio studio,JSONObject project)throws Exception{
        app=studio;
        mix=new Review(project,app.getFilesDir(),app.getCacheDir(),false,true,()->app.recording);
        boolean ready=false;
        try{
            if(!app.recording)throw new InterruptedIOException();
            if(mix.frames>=Engine.BLOCK&&mix.frames<=12L*SR){
                int bytes=(int)mix.frames*4;
                byte[] all=new byte[bytes];
                if(mix.read(all)!=bytes)throw new EOFException();
                try{
                    output=create(bytes,AudioTrack.MODE_STATIC);
                    preloaded=output.write(all,0,bytes)==bytes;
                }catch(IllegalArgumentException|IllegalStateException|UnsupportedOperationException unavailable){
                    preloaded=false;
                }
                if(preloaded)queued=mix.frames;
                else if(output!=null){output.release();output=null;}
            }
            if(!preloaded){
                mix.rewind();
                output=create(SR*2,AudioTrack.MODE_STREAM);
                // Nonblocking writes can be short. Resume at the first unqueued frame.
                for(int n;(n=mix.read(chunk))!=0;){
                    int wrote=output.write(chunk,0,n,AudioTrack.WRITE_NON_BLOCKING);
                    if(wrote<0||wrote%4!=0)throw new IOException("Backing queue refused audio");
                    queued+=wrote/4;
                    if(wrote<n)break;
                }
                mix.seek(queued);
                if(queued==0)throw new IOException("Backing buffer unavailable");
            }
            app.bufferFrames=output.getBufferSizeInFrames();
            app.lastMixTracks=project.getJSONArray("tracks").length();
            app.lastPrepared=true;app.lastStatic=preloaded;
            app.slowestBlockNs=mix.slowestBlockNs;app.underruns=0;
            app.backingLength=mix.frames;app.backingHead=0;
            ready=true;
        }finally{if(!ready)close();}
    }
    static AudioTrack create(int bytes,int mode){
        return new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setTransferMode(mode).setBufferSizeInBytes(bytes).build();
    }
    void start(){
        output.play();
        active=true;
        if(queued<mix.frames)feeder=app.audio.submit(this::feed);
    }
    private void feed(){
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        try{
            while(active&&app.recording){
                int n=mix.read(chunk);
                if(n==0)break;
                for(int off=0;off<n&&active&&app.recording;){
                    int written=output.write(chunk,off,n-off,AudioTrack.WRITE_NON_BLOCKING);
                    if(written<0)throw new IOException("Backing output stopped");
                    if(written==0)SystemClock.sleep(6);
                    else off+=written;
                }
            }
        }catch(Exception ex){
            android.util.Log.w("RHit","Backing interrupted",ex);
            if(active&&app.recording)app.notice("Backing interrupted. Recording continues.","توقفت المرافقة. يستمر التسجيل.");
        }finally{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);}
    }
    void observe(OverdubClock clock,long input){
        try{
            clock.observe(input,Integer.toUnsignedLong(output.getPlaybackHeadPosition()),mix.frames);
        }catch(IllegalStateException lost){clock.reset=true;}
    }
    void pause(){
        if(!active)return;
        active=false;
        try{
            app.backingHead=Integer.toUnsignedLong(output.getPlaybackHeadPosition());
            app.underruns=output.getUnderrunCount();
            output.pause();
        }catch(IllegalStateException lost){android.util.Log.w("RHit","Backing unavailable",lost);}
    }
    @Override public void close(){
        pause();
        try{
            if(feeder!=null)feeder.get();
        }catch(Exception ex){android.util.Log.w("RHit","Closing backing output",ex);}
        finally{
            if(output!=null)output.release();
            try{mix.close();}catch(IOException ignored){}
        }
    }
}
