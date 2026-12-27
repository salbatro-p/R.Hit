// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.util.Arrays;
import org.json.*;
import static p.rhit.Dsp.*;

/** Each renderer owns its readers, delay lines and transport. No project-sized PCM buffers. */
final class Engine implements Closeable {
    static final int BLOCK = 512;
    final double beat;
    final long duration, lo, hi;
    final Lane[] lanes;
    final double[] buses = new double[3];
    final double[] echo, room = new double[2269], diffuse = new double[1607];
    final double[][] stems;
    // Reuse one stereo mix and two send accumulators per block.
    private final double[] leftBus=new double[BLOCK], rightBus=new double[BLOCK],
        echoBus=new double[BLOCK], roomBus=new double[BLOCK];
    final double master;
    final boolean click, limit, loop;
    long frame;
    double peak, reduction=1;
    private int d, r, f;

    static File audio(File root, String name) throws IOException {
        if (!name.matches("[a-z0-9-]+[.]pcm")) throw new IOException("Invalid take");
        return new File(root,name);
    }

    Engine(JSONObject project, File root, boolean metronome, boolean soloStemMode) throws Exception {
        beat = SR*60.0/project.getInt("bpm");
        duration = Math.round(beat*4*project.getInt("bars"));
        lo = Math.round(beat*4*project.optInt("from"));
        hi = Math.round(beat*4*project.getInt("to"));
        if (lo<0 || hi<=lo || duration<hi || beat<10000 || beat>SR*2) throw new IOException("Invalid range");
        master=project.optDouble("master",1);
        limit=project.optBoolean("limit",true);
        click=metronome;
        loop=project.optBoolean("loop");
        echo=new double[(int)(beat*.75)];
        buses[0]=1;
        buses[1]=project.optDouble("a",1);
        buses[2]=project.optDouble("b",1);
        JSONArray list=project.getJSONArray("tracks");
        lanes=new Lane[list.length()];
        stems=new double[lanes.length][BLOCK];
        boolean solo=false;
        for (int i=0;i<lanes.length;i++) solo |= list.getJSONObject(i).optBoolean("solo");
        try {
            for(int i=0;i<lanes.length;i++) {
                JSONObject t=list.getJSONObject(i);
                boolean enabled=soloStemMode || (!t.optBoolean("mute") && (!solo || t.optBoolean("solo")));
                lanes[i]=new Lane(t, root, enabled);
            }
        } catch(Exception e) { close(); throw e; }
    }
    private LiveMix live;
    boolean accelerated(){return live!=null;}
    void enableLive(){
        if(live!=null)return;
        try{live=new LiveMix(this);}
        catch(IOException|LinkageError unavailable){
            // Older or unsupported runtimes retain the reference path.
            live=null;
        }
    }
    void renderLive(short[] output,int n)throws IOException{
        if(live==null)render(output,n);else live.block(output,n);
    }
    @Override public void close() {
        if(live!=null){live.close();live=null;}
        for(Lane l:lanes) if(l!=null) {
            if(l.rack!=null)l.rack.close();
            if(l.reader==null)continue;
            try { l.reader.close(); } catch(IOException ignored) {}
        }
    }

    final class Note {
        final long start, length;
        final int pitch;
        final double freq, level;
        Note(JSONArray n) throws JSONException {
            start=Math.round(n.getDouble(0)*beat/4);
            pitch=n.getInt(1);
            length=Math.max(1,Math.round(n.getDouble(2)*beat/4));
            level=n.getDouble(3);
            freq=440*Math.pow(2,(pitch-69)/12.0);
        }
    }

    final class Lane {
        final boolean enabled, kit, dry;
        final int type, group, shape;
        final double gain, pan, send, space, drive, cut, gate, tune, compression, fade;
        final double[][] automation = new double[4][];
        final int[] order,inputs;
        final double[] taps,blend;
        final Gate noise = new Gate();
        final Tune pitch;
        final Note[] notes, active;
        final byte[] block = new byte[BLOCK*2];
        RandomAccessFile reader;
        Rack rack;
        long offset, trim, size, next = -1;
        int cursor, count, seed=17835;
        double low, detector;

        Lane(JSONObject t,File root,boolean enabled) throws Exception {
            this.enabled=enabled;
            String kind=t.getString("kind");
            kit=kind.equals("kit");
            type=Arrays.asList("sine","bass","moog","exp","pad","keys").indexOf(kind);
            group=t.optInt("group");
            gain=t.optDouble("gain",1);
            pan=t.optDouble("pan",0);
            send=t.optDouble("send",0);
            space=t.optDouble("room",0);
            double threshold=t.optDouble("gate",0);
            gate=threshold==0 ? 0 : Math.pow(10,(-72+52*threshold)/20);
            drive=t.optDouble("drive",0);
            double tone=t.optDouble("cut",1);
            cut=tone>=1 ? 1 : 1-Math.exp(-TAU*200*Math.pow(100,tone)/SR);
            tune=t.optDouble("tune",0);
            pitch=tune>0 ? new Tune(t.optInt("mask",4095),t.optDouble("speed",20),t.optDouble("flex",6),t.optDouble("human",.1)) : null;
            compression=t.optDouble("comp",0);
            fade=t.optDouble("fade",.004)*SR;
            shape=t.optInt("shape",3);
            dry=gate==0 && cut==1 && drive==0 && pitch==null && compression==0;
            JSONArray fx=t.getJSONArray("fx");
            order=new int[fx.length()];
            inputs=new int[order.length];
            taps=new double[order.length+1];
            blend=new double[order.length];
            for(int i=0;i<order.length;i++) {
                String key=fx.getString(i);
                order[i]=Arrays.asList("gate","cut","drive","tune","comp").indexOf(key);
                // Only earlier nodes can feed a node. Never create a feedback path.
                String src=t.optString("input_"+key,"previous");
                inputs[i]=src.equals("dry")?0:i;
                for(int j=0;j<i;j++)if(fx.getString(j).equals(src))inputs[i]=j+1;
                blend[i]=t.optDouble("mix_"+key,1);
            }
            JSONObject curves=t.optJSONObject("auto");
            if(curves!=null) {
                String[] keys={"gain","pan","send","room"};
                for(int j=0;j<keys.length;j++) {
                    JSONArray points=curves.optJSONArray(keys[j]);
                    if(points==null || points.length()<2) continue;
                    automation[j]=new double[points.length()];
                    for(int k=0;k<points.length();k++) automation[j][k]=points.getDouble(k);
                }
            }
            JSONArray events=t.getJSONArray("notes");
            notes=new Note[events.length()];
            for(int i=0;i<notes.length;i++) notes[i]=new Note(events.getJSONArray(i));
            Arrays.sort(notes,(a,b)->Long.compare(a.start,b.start));
            active=new Note[notes.length];
            if(enabled && t.has("file")) {
                offset=Math.round(SR*t.optDouble("at",0));
                trim=Math.round(SR*t.optDouble("trim",0));
                size=Math.round(SR*t.getDouble("end"))-trim;
                reader=new RandomAccessFile(audio(root,t.getString("file")),"r");
            }
            if(enabled)try {rack=new Rack(t);}
            catch(IOException e){if(reader!=null)reader.close();throw e;}
        }

        double param(int index,long frame,double fallback) {
            double[] curve=automation[index];
            if(curve==null) return fallback;
            double p=frame*(curve.length-1.0)/duration;
            int i=Math.min((int)p,curve.length-2);
            return curve[i]+(curve[i+1]-curve[i])*(p-i);
        }

        double sound(Note n,long age) {
            double t=age/(double)SR;
            if(kit) {
                seed=seed*1664525+1013904223;
                double noise=seed/2147483648.0;
                if(n.pitch==36) return .87*Math.sin(TAU*(52*t+1.45*(1-Math.exp(-36*t))))*Math.exp(-13*t);
                if(n.pitch==38) return (.54*noise+.28*Math.sin(TAU*184*t))*Math.exp(-19*t);
                if(n.pitch==46) return noise*.25*Math.exp(-14*t);
                return noise*.33*Math.exp(-70*t);
            }
            double phase=t*n.freq;
            double env=Math.min(1, age/(type==4 ? 2600.0 : 240.0))*Math.min(1,(n.length-age)/900.0);
            double x=wave(type,phase);
            if(type==4) x=.55*x+.45*wave(type,phase*1.006);
            if(type==5) x*=Math.exp(-2.3*t);
            return .36*x*env;
        }

        void fill(double[] dest, int n) throws IOException {
            Arrays.fill(dest,0,n,0);
            if (!enabled) return;
            if (next!=frame) { cursor=count=0; seed=17835; }
            if (reader!=null) {
                long pos=Math.max(0,frame-offset);
                int first=(int)Math.min(n,Math.max(0,offset-frame));
                int len=(int)Math.max(0,Math.min(n-first,size-pos));
                if(len>0) {
                    if(next!=frame || pos==0) reader.seek((trim+pos)*2);
                    reader.readFully(block,0,len*2);
                    for(int j=0;j<len;j++) {
                        double a=((block[j*2]&255)|(block[j*2+1]<<8))/32768.0;
                        long edge=Math.min(pos+j,size-pos-j-1);
                        if(edge<fade) a*=Dsp.fade(edge/fade,shape);
                        dest[first+j]=a;
                    }
                }
            }
            if(!dry || notes.length!=0)for(int j=0;j<n;j++) {
                long stamp=frame+j;
                while(cursor<notes.length && notes[cursor].start<=stamp) active[count++]=notes[cursor++];
                double x=dest[j];
                for(int k=count-1;k>=0;k--) {
                    Note note=active[k];
                    long age=stamp-note.start;
                    if(age>=note.length) active[k]=active[--count];
                    else x+=sound(note,age)*note.level;
                }
                if(dry) { dest[j]=x; continue; }
                taps[0]=x;
                for(int slot=0;slot<order.length;slot++){
                    x=taps[inputs[slot]];
                    switch(order[slot]) {
                    case 0: if(gate>0) x*=noise.tick(Math.abs(x),gate); break;
                    case 1: low+=cut*(x-low); x=low; break;
                    case 2:
                        if(drive>0) {
                            double v=clip(x*(1+drive*5));
                            x+=drive*(v-v*v*v/3-x);
                        }
                        break;
                    case 3: if(pitch!=null) x=pitch.tick(x,tune); break;
                    case 4:
                        if(compression>0) {
                            detector=Math.max(Math.abs(x),detector*.9996);
                            x/=1+compression*Math.max(0,detector-.18)*3;
                        }
                        break;
                    }
                    double previous=taps[slot];
                    x=previous+blend[slot]*(x-previous);
                    taps[slot+1]=x;
                }
                dest[j]=x;
            }
            rack.apply(dest,n);
            if(automation[0]==null) {
                double volume=gain*buses[group];
                for(int j=0;j<n;j++)dest[j]*=volume;
            } else {
                for(int j=0;j<n;j++)dest[j]*=param(0,frame+j,gain)*buses[group];
            }
            next=frame+n;
        }
    }

    void render(short[] out, int n) throws IOException {
        Arrays.fill(leftBus,0,n,0);
        Arrays.fill(rightBus,0,n,0);
        Arrays.fill(echoBus,0,n,0);
        Arrays.fill(roomBus,0,n,0);
        for(int i=0;i<lanes.length;i++) {
            Lane lane=lanes[i];
            double[] samples=stems[i];
            lane.fill(samples,n);
            if(!lane.enabled)continue;
            double p=.5+.5*lane.pan;
            double l=pan(1-p), r=pan(p);
            if(lane.automation[1]==null && lane.automation[2]==null && lane.automation[3]==null) {
                for(int j=0;j<n;j++) {
                    double x=samples[j];
                    leftBus[j]+=x*l; rightBus[j]+=x*r;
                    echoBus[j]+=x*lane.send; roomBus[j]+=x*lane.space;
                }
            } else for(int j=0;j<n;j++) {
                long stamp=frame+j;
                double x=samples[j];
                p=.5+.5*lane.param(1,stamp,lane.pan);
                leftBus[j]+=x*pan(1-p); rightBus[j]+=x*pan(p);
                echoBus[j]+=x*lane.param(2,stamp,lane.send);
                roomBus[j]+=x*lane.param(3,stamp,lane.space);
            }
        }
        for(int j=0;j<n;j++) {
            long stamp=frame+j;
            double left=leftBus[j], right=rightBus[j], delayIn=echoBus[j], roomIn=roomBus[j];
            double wet=echo[d], a=room[r], b=diffuse[f];
            echo[d]=delayIn+.39*wet;
            room[r]=roomIn+.43*a-.44*b;
            diffuse[f]=roomIn+.44*a+.43*b;
            if(++r==room.length) r=0;
            if(++d==echo.length) d=0;
            if(++f==diffuse.length) f=0;
            left=(left+.55*wet+.31*a)*master;
            right=(right+.44*wet+.31*b)*master;
            if(click) {
                long k=Math.round(stamp/beat);
                double dt=stamp-k*beat;
                if(dt>=0 && dt<1200) {
                    double v=.25*Math.sin(dt*(k%4==0?.24:.16))*Math.exp(-dt/260);
                    left+=v; right+=v;
                }
            }
            double level=Math.max(Math.abs(left),Math.abs(right));
            peak=Math.max(peak,level);
            if(limit) reduction=Math.min(reduction+(1-reduction)*.0003,.94/Math.max(.94,level));
            out[2*j]=(short)(clip(left*reduction)*32767);
            out[2*j+1]=(short)(clip(right*reduction)*32767);
        }
        frame+=n;
    }
}
