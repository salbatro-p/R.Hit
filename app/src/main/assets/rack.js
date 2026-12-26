// SPDX-License-Identifier: GPL-3.0-or-later
'use strict';
function pluginRack(t) {
 const section=(api,name,body)=>'<div class="nativeFx"><header><b>'+name+'</b><small>'+api+'</small></header>'+body+'</div>';
 sheet('rack',T('Plug-ins','الإضافات'),
  B('rackBypass',T('Bypass rack','تجاوز الإضافات')+toggle(t.rackBypass),'checkline')+
  section('LV2','3BandEQ',
    range('low',T('Low · dB','منخفض · dB'),t.low||0,-24,24,.5)+
    range('mid',T('Mid · dB','متوسط · dB'),t.mid||0,-24,24,.5)+
    range('high',T('High · dB','مرتفع · dB'),t.high||0,-24,24,.5))+
  section('CLAP','SoulForce',
    range('force',T('Mix','المزج'),t.force||0)+
    range('shapeFx',T('Shape','الشكل'),t.shapeFx===undefined?.5:t.shapeFx))+
  section('VST3','MVerb',range('verb',T('Mix','المزج'),t.verb||0))+
  B('rackReset',T('Reset effects','إعادة الضبط'),'pill pale full'));
}
let order=[],sliceSlot=0;
function slices(t) {
 const n=order.length;
 if(t.end-t.trim>30||t.end-t.trim<.1)
    return toast(T('Trim to 0.1–30 seconds first','قص التسجيل إلى مدة بين 0.1 و30 ثانية'));
 sheet('slices',T('Slice arranger','ترتيب الشرائح'),
    '<p>'+T('Pick a slot, then select its source. Repeat or reorder slices.','اختر موضعاً ثم حدّد شريحة من المصدر. يمكنك تكرار الشرائح وتغيير ترتيبها.')+'</p>'+
    '<div class="segment">'+[4,8,16].map(i=>B('split:'+i,i,i===n?'active':'')).join('')+'</div>'+
    label(T('Sequence','الترتيب'))+'<div class="sliceGrid" dir="ltr">'+order.map((v,i)=>B('slot:'+i,pad(v+1),'pill '+(sliceSlot===i?'primary':'pale'))).join('')+'</div>'+
    label(T('Source','المصدر'))+'<div class="sliceGrid" dir="ltr">'+order.map((_,i)=>B('slice:'+i,pad(i+1),'pill soft')).join('')+'</div>'+
    '<div class="pair">'+B('reverse',T('Reverse order','عكس الترتيب'),'pill pale')+B('shuffle',T('Shuffle','خلط'),'pill pale')+'</div>'+
    B('renderSlices',T('New take · ARA2','تسجيل جديد · ARA2'),'pill primary full'));
}
function rackAction(a,n,t) {
 switch(a){
   case 'rack':pluginRack(t);return;
   case 'rackBypass':t.rackBypass=!t.rackBypass;save();pluginRack(t);return;
   case 'rackReset':
     for(let key of ['low','mid','high','force','shapeFx','verb','rackBypass']) delete t[key];
     save();pluginRack(t);return;
   case 'split':order=Array.from({length:n},(_,i)=>i);sliceSlot=0;break;
   case 'slot':sliceSlot=n;break;
   case 'slice':order[sliceSlot]=n;sliceSlot=(sliceSlot+1)%order.length;break;
   case 'reverse':order.reverse();break;
   case 'shuffle':
     for(let i=order.length-1;i>0;i--){
       const j=Math.floor(Math.random()*(i+1));
       [order[i],order[j]]=[order[j],order[i]];
     }
     break;
   case 'renderSlices':job('slices',{track:t,order});return;
 }
 slices(t);
}
