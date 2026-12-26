// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.function.BooleanSupplier;
import org.json.*;

/** The same WAV writer as Export, with a cancellable private scratch file.
 * On Android/Linux the anonymous file disappears on close or process death. */
final class Review implements Closeable {
    private final RandomAccessFile file;
    final long first,frames;
    long slowestBlockNs;
    Review(JSONObject project,File root,File cache,boolean loop,BooleanSupplier active)throws Exception {
        this(project,root,cache,loop,false,active);
    }
    // A backing pass starts at the recording cursor, includes the optional
    // click and ends at the session boundary, even when a loop is selected.
    Review(JSONObject project,File root,File cache,boolean loop,boolean backing,BooleanSupplier active)throws Exception {
        File tmp=File.createTempFile("mix",".tmp",cache);
        file=new RandomAccessFile(tmp,"rw");
        try {
            if(!tmp.delete())throw new IOException("Could not create private preview");
            try(Engine engine=new Engine(project,root,backing&&project.optBoolean("click"),false)) {
                first=backing?Math.round(project.optDouble("sec",0)*Dsp.SR):loop?engine.lo:0;
                frames=(loop&&!backing?engine.hi:engine.duration)-first;
                if(first<0||frames<=0)throw new IOException("Choose a position before the end");
                if(!active.getAsBoolean())throw new InterruptedIOException("Cancelled");
                if(cache.getUsableSpace()<4*frames+32L*1024*1024)
                    throw new IOException(backing?"Not enough space for backing. Turn off preparation.":"Not enough space for preview. Try a shorter loop.");
                OutputStream sink=new OutputStream(){
                    @Override public void write(int b)throws IOException {file.write(b);}
                    @Override public void write(byte[] b,int off,int len)throws IOException {
                        if(!active.getAsBoolean())throw new InterruptedIOException("Cancelled");
                        file.write(b,off,len);
                    }
                };
                BufferedOutputStream out=new BufferedOutputStream(sink,65536);
                FilesOut.renderRange(engine,out,first,first+frames,false,ns->slowestBlockNs=Math.max(ns,slowestBlockNs));
                out.flush();
                rewind();
            }
        } catch(Exception e) {
            file.close();throw e;
        }
    }
    void rewind()throws IOException {seek(0);}
    void seek(long frame)throws IOException{
        if(frame<0||frame>frames)throw new IOException("Outside prepared audio");
        file.seek(44+frame*4);
    }
    int read(byte[] pcm)throws IOException {
        int n=(int)Math.min(pcm.length,file.length()-file.getFilePointer());
        file.readFully(pcm,0,n);
        return n;
    }
    @Override public void close()throws IOException {file.close();}
}
