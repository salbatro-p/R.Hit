// SPDX-License-Identifier: GPL-3.0-or-later
'use strict';
function advanceMs(){
 const saved=clamp(Number(localStorage.compensation)||0,0,500);
 return window.Native&&Native.advance?Native.advance(saved):saved;
}
function timingButton(){
 return B('delay',T('Overdub timing','توقيت المرافقة')+' · '+advanceMs()+' ms'+I(ar()?'left':'right',16),'checkline');
}
function audioSettings(){
 const [tracks,misses,frames,ns,prepared]=window.Native&&Native.audioStats?JSON.parse(Native.audioStats()):[0,0,0,0];
 const [fast,count,late,elapsed,swaps]=window.Native&&Native.liveStats?JSON.parse(Native.liveStats()):[];
 const offset=linked?clamp(Number(localStorage.compensation)||0,0,500):advanceMs();
 const stat=(name,value)=>'<div class="row"><span>'+name+'</span><b dir="ltr">'+value+'</b></div>';
 sheet('audio',T('Audio settings','إعدادات الصوت'),
  B('forceLive',T('Always mix live','المزج الحي دائماً')+toggle(localStorage.forceLive==='1'),'checkline')+
  '<small>'+T('If mixing is slow or this project had dropouts, short passages may be prepared first. Enable live mode to edit while listening.','إذا تباطأ المزج أو انقطع الصوت في هذا المشروع فقد يُجهّز التطبيق المقطع القصير مسبقاً. فعّل المزج الحي للتعديل أثناء الاستماع.')+'</small>'+
  '<p>'+T('Recording with backing tracks','التسجيل مع المرافقة')+'</p>'+
  range('compensation',T('Advance new takes · ms','تقديم التسجيلات الجديدة · ملّي ثانية'),offset,0,500,1)+
  '<small>'+T('If a recorded beat lands late, enter the delay. This trims the start of the clip during playback. The full recording stays on disk.','إذا تأخر الإيقاع المسجّل فحدّد مقدار التأخّر. يُقصّ أول المقطع عند الاستماع ويظل التسجيل الكامل محفوظاً.')+'</small>'+
  (linked?'':timingButton())+
  label(prepared?T('Prepared playback','الاستماع المسبق'):T('Last playback','آخر تشغيل'))+
  (tracks?stat(T('Tracks','المسارات'),tracks)+stat(T('Buffer','المخزن المؤقت'),frames+' · '+(frames/48).toFixed(1)+' ms')+
    stat(T('Slowest mix block','أبطأ كتلة مزج'),(ns/1e6).toFixed(2)+' ms')+
    stat(T('Output underruns','انقطاعات الإخراج'),misses)+
    (!prepared&&count?'<section id="liveStats">'+
      stat(T('Live mixer','المزج الحي'),fast?T('Native','أصلي'):T('Standard','قياسي'))+
      stat(T('Mean per block','متوسط وقت الكتلة'),(elapsed/count/1e6).toFixed(2)+' ms')+
      stat(T('Late blocks','الكتل المتأخرة'),late+' / '+count)+
      stat(T('Live updates applied','تعديلات أثناء التشغيل'),swaps)+
      (misses?'<small>'+T('To reduce dropouts, try Prepare &amp; listen in Export.','لتقليل الانقطاع، جرّب تجهيز المزيج أو الحلقة قبل الاستماع في التصدير.')+'</small>':'')+'</section>':''):
    '<p>'+T('Play a project to measure the audio engine.','شغّل مشروعاً لقياس أداء المحرك الصوتي.')+'</p>')+
  '<small>'+T('48 kHz · 512 frames per mix block. Buffer duration excludes hardware delay.','48 كيلوهرتز · 512 عينة لكل كتلة. مدة المخزن لا تشمل تأخير العتاد.')+'</small>');
}

function editNote(index) {
 const t=track();
 const [start,note,dur,volume]=index<0?[bar*16,clamp((octave+1)*12,0,127),length,vel]:t.notes[index];
 const field=(id,title,value,min,max)=>'<label>'+title+'<input type="number" dir="ltr" id="'+id+'" min="'+min+'" max="'+max+'" value="'+value+'"></label>';
 sheet('event',index<0?T('Add note','إضافة نوتة'):T('Edit note','تعديل النوتة'),
   '<div class="form">'+field('notePitch',T('Pitch · MIDI','النغمة · MIDI')+' <b id="noteLabel">'+pitch(note)+'</b>',note,0,127)+
   field('noteBar',T('Bar','المازورة'),Math.floor(start/16)+1,1,p.bars)+
   field('noteStart',T('Start · ticks','البداية · نبضات'),Math.min(1919,Math.round(start%16*120)),0,1919)+
   field('noteLength',T('Length · ticks','المدة · نبضات'),Math.max(1,Math.round(dur*120)),1,p.bars*1920)+'</div>'+
   '<small>'+T('480 ticks per beat · 120 per step','480 نبضة في كل ربع · 120 في كل خطوة')+'</small>'+
   range('noteVel',T('Velocity','الشدة'),Math.max(1,Math.round(127*volume)),1,127,1)+
   B('saveNote:'+index,T('Save note','حفظ النوتة'),'pill primary full')+
   (index<0?'':B('removeNote:'+index,T('Remove note','حذف النوتة'),'pill pale full')));
 $('#notePitch').oninput=e=>$('#noteLabel').textContent=pitch(clamp(Math.round(+e.target.value),0,127));
}
function saveNote(index) {
 const num=id=>Math.round(+$('#'+id).value);
 const m=num('notePitch'),measure=num('noteBar')-1,start=num('noteStart'),dur=num('noteLength');
 if(m<0||m>127||measure<0||measure>=p.bars||start<0||start>1919||dur<1||dur>p.bars*1920||
    [...document.querySelectorAll('#sheet input[type=number]')].some(e=>!e.value||!e.checkValidity()))
   return toast(T('Check pitch, bar and timing','راجع النغمة والمازورة والتوقيت'));
 const point=[measure*16+start/120,m,dur/120,+$('[data-key=noteVel]').value/127];
 const notes=track().notes;
 if(index<0)notes.push(point);else notes[index]=point;
 bar=measure;octave=clamp(Math.floor(m/12)-1,0,8);
 save();closeSheet();draw();
}
function editClip(t){
 const span=t.end-t.trim;
 if(span<.002)return toast(T('Clip too short','المقطع قصير جداً'));
 const cursor=sec-t.at;
 const split=cursor>.001&&cursor<span-.001?cursor:span/2;
 sheet('cutClip',T('Split into two tracks','فصل إلى مسارين'),
   '<p>'+T('Each half can be moved or processed independently. Both use the same original recording.','يمكن نقل كل جزء ومعالجته بشكل مستقل. يستعمل الجزآن نفس التسجيل الأصلي.')+'</p>'+
   range('cutTime',T('Split after · s','الفصل بعد · ث'),split,.001,span-.001,.001)+
   B('applyCut',T('Split','فصل'),'pill primary full'));
}
function splitClip(t) {
 const seconds=+$('[data-key=cutTime]').value;
 const split=Math.round((t.trim+seconds)*48000)/48000;
 if(split<=t.trim||split>=t.end)return;
 const right=clone(t);
 right.trim=split; right.at=t.at+split-t.trim;
 right.name=t.name+' · 2';t.end=split;
 p.tracks.splice(++selected,0,right);sec=right.at;
 save();closeSheet();draw();
}

let lastMeasure=null;
function showLoudness(data,target=-14) {
 if(typeof data.lufs!=='number')return toast(T('No audio above the loudness gate','لا توجد إشارة فوق عتبة القياس'));
 lastMeasure=data;
 const need=target-data.lufs;
 const gain=Math.min(need,-1-data.peak,20*Math.log10(2/p.master));
 const signed=(gain>0?'+':'')+gain.toFixed(2);
 sheet('loudness',T('Mastering analysis','تحليل الماستر'),
   '<div class="meterValues" dir="ltr"><b>'+data.lufs.toFixed(1)+' <small>LUFS-I</small></b><b>'+data.peak.toFixed(1)+' <small>≈ dBTP</small></b></div>'+
   '<p>'+T('Target loudness · LUFS','شدة الصوت المستهدفة · LUFS')+'</p>'+
   '<div class="segment" dir="ltr">'+[-23,-16,-14].map(v=>B('target:'+v,v,v===target?'active':'')).join('')+'</div>'+
   '<p>'+T('Gain is constrained by estimated −1 dBTP headroom and the master range. Measure again after applying.','يراعي الضبط هامش الذروة التقديرية ‎−1 dBTP وحدود الماستر. أعد القياس بعد التطبيق.')+'</p>'+
   B('gainMatch:'+gain,T('Apply gain','تطبيق الكسب')+' <span dir="ltr">'+signed+' dB</span>','pill primary full'));
}
