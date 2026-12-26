// SPDX-License-Identifier: GPL-3.0-or-later
package p.rhit;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import javax.sound.midi.*;
import javax.sound.sampled.*;
import org.json.*;

/** Decode files independently of the writer and compare actual content. */
public final class ExportContentTest {
    static byte[] decode(byte[] bytes,int channels)throws Exception {
        try(AudioInputStream in=AudioSystem.getAudioInputStream(new ByteArrayInputStream(bytes))){
            AudioFormat f=in.getFormat();
            assert f.getEncoding()==AudioFormat.Encoding.PCM_SIGNED && !f.isBigEndian();
            assert f.getChannels()==channels && f.getSampleRate()==48000 && f.getSampleSizeInBits()==16;
            byte[] data=in.readAllBytes();
            assert data.length==in.getFrameLength()*2*channels;
            return data;
        }
    }

    public static void main(String[] args)throws Exception {
        JSONObject doc=Arrangement.create("اختبار").put("bars",2).put("to",2).put("bpm",137);
        JSONArray lanes=doc.getJSONArray("tracks");
        for(int k=0;k<4;k++){
            JSONObject t=Arrangement.track("sine","صوت "+k,null);
            t.getJSONArray("notes").put(Arrangement.note(1.25+k,60+k,1.5,.75));
            lanes.put(t);
        }
        // Stems and multichannel exports carry ALL tracks in order, including muted tracks.
        lanes.getJSONObject(0).put("mute",true);
        lanes.getJSONObject(2).put("solo",true);
        byte[] multi=decode(EngineTest.export(doc,"multi"),4);
        int frames=multi.length/8;
        assert frames%Engine.BLOCK!=0;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(EngineTest.export(doc,"stems")))){
            for(int k=0;k<4;k++){
                ZipEntry entry=zip.getNextEntry();
                assert entry.getName().equals((k+1)+"-صوت "+k+".wav");
                byte[] mono=decode(zip.readAllBytes(),1);
                assert mono.length==2*frames;
                int first=-1;
                for(int i=0;i<frames;i++){
                    int offset=8*i+2*k;
                    assert mono[i*2]==multi[offset] && mono[i*2+1]==multi[offset+1]:k+" at "+i;
                    if(first<0 && (mono[i*2]!=0 || mono[i*2+1]!=0))first=i;
                }
                assert Math.abs(first-(1.25+k)*48000*15/137)<128:first;
            }
            assert zip.getNextEntry()==null;
        }
        System.out.println("All "+frames+" frames of every multichannel lane match the individual stems, including muted and non-solo lanes");
        String lyric="نغمة ".repeat(20);
        doc.getJSONObject("lyrics").put("1",lyric);
        Sequence midi=MidiSystem.getSequence(new ByteArrayInputStream(EngineTest.export(doc,"midi")));
        Track[] tracks=midi.getTracks();
        assert midi.getResolution()==480 && tracks.length==5;
        boolean found=false;
        for(int j=0;j<tracks[0].size();j++){
            MidiEvent e=tracks[0].get(j);
            if(e.getMessage() instanceof MetaMessage m && m.getType()==5){
                assert e.getTick()==1920 && lyric.equals(new String(m.getData(),StandardCharsets.UTF_8));
                found=true;
            }
        }
        assert found;
        for(int k=0;k<4;k++){
            Track t=tracks[k+1];
            int count=0;
            for(int j=0;j<t.size();j++){
                MidiEvent e=t.get(j);
                if(e.getMessage() instanceof ShortMessage m){
                    assert m.getChannel()==k && m.getData1()==60+k;
                    assert m.getCommand()==(count==0?ShortMessage.NOTE_ON:ShortMessage.NOTE_OFF);
                    assert e.getTick()==150+k*120+count*180;
                    assert m.getData2()==(count==0?95:0);
                    count++;
                }
            }
            assert count==2;
        }
        System.out.println("MIDI readback: Arabic lyrics, pitches, channels, timing, durations and velocities pass");
    }
}
