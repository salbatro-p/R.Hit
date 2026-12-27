// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import org.json.JSONObject;

/** Per-renderer state. No arbitrary paths or user-supplied binaries. */
final class Rack implements Closeable {
    private static native long open(double[] config) throws IOException;
    private static native void process(long handle,double[] samples,int frames) throws IOException;
    private static native void destroy(long handle);
    private long handle;
    Rack(JSONObject track) throws IOException {
        if(track.optBoolean("rackBypass")) return;
        double[] settings={track.optDouble("low",0),track.optDouble("mid",0),
            track.optDouble("high",0),track.optDouble("force",0),track.optDouble("shapeFx",.5),
            track.optDouble("verb",0)};
        if(settings[0]!=0||settings[1]!=0||settings[2]!=0||settings[3]!=0||settings[5]!=0) {
            try {
                System.loadLibrary("rhithost");
                handle=open(settings);
            } catch(LinkageError e) { throw new IOException("Native rack unavailable",e); }
        }
    }
    boolean enabled(){return handle!=0;}
    void apply(double[] block,int count) throws IOException {
        if(handle!=0)process(handle,block,count);
    }
    public void close() {
        if(handle!=0) {destroy(handle);handle=0;}
    }
}
