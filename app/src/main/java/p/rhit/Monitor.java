// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import android.media.*;
import android.os.*;
import java.io.Closeable;
import static p.rhit.Dsp.*;

/** Optional dry or chromatic foldback. A slow output must never block capture. */
final class Monitor extends AudioDeviceCallback implements Closeable {
    private final AudioManager manager;
    private final AudioDeviceInfo device;
    private final AudioTrack output;
    private final short[] block=new short[Engine.BLOCK];
    private final Tune tune;
    private volatile boolean disconnected;

    static AudioDeviceInfo wired(AudioManager manager) {
        for(AudioDeviceInfo d:manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int type=d.getType();
            if(type==AudioDeviceInfo.TYPE_WIRED_HEADSET || type==AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                || type==AudioDeviceInfo.TYPE_USB_HEADSET) return d;
        }
        return null;
    }
    Monitor(AudioManager manager,AudioDeviceInfo device,int mode) {
        this.manager=manager;
        this.device=device;
        tune=mode==2?new Tune(4095):null;
        int mono=AudioFormat.CHANNEL_OUT_MONO,format=AudioFormat.ENCODING_PCM_16BIT;
        output=new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(new AudioFormat.Builder().setChannelMask(mono).setSampleRate(SR).setEncoding(format).build())
            .setBufferSizeInBytes(Math.max(2048,AudioTrack.getMinBufferSize(SR,mono,format)))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
        manager.registerAudioDeviceCallback(this,new Handler(Looper.getMainLooper()));
        if(!output.setPreferredDevice(device)) disconnected=true;
        output.setVolume(.45f);
        output.play();
    }
    @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) {
        for(AudioDeviceInfo d:devices) if(d.getId()==device.getId()) disconnected=true;
    }
    void write(short[] samples,int length) {
        if(disconnected)return;
        AudioDeviceInfo actual=output.getRoutedDevice();
        if(actual!=null && actual.getId()!=device.getId()) { disconnected=true; return; }
        if(tune!=null) for(int i=0;i<length;i++)block[i]=(short)(32767*tune.tick(samples[i]/32768.0,1));
        if(output.write(tune==null?samples:block,0,length,AudioTrack.WRITE_NON_BLOCKING)<0)disconnected=true;
    }
    @Override public void close() {
        manager.unregisterAudioDeviceCallback(this);
        output.release();
    }
}
