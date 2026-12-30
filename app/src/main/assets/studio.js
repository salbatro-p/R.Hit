// SPDX-License-Identifier: GPL-3.0-or-later
'use strict';
const paths={
 wave:'M2 10v4m4-8v12m4-15v18m4-14v10m4-12v14m4-9v4',
 logo:'M2 11v4m5-9v13m5-16v18m5-13v7m5-4v1',
 plus:'M5 12h14M12 5v14',close:'M6 6l12 12M6 18L18 6',
 undo:'M9 5l-6 6 6 6M3 11h11q7 0 7 8',redo:'M15 5l6 6-6 6m6-6H10q-7 0-7 8',
 down:'M6 9l6 6 6-6',right:'M9 6l6 6-6 6',left:'M15 6l-6 6 6 6',
 dots:'M5 12h.1m6.9 0h.1m6.9 0h.1',more:'M12 5v.1m0 6.9v.1m0 6.9v.1',
 sliders:'M5 3v9m0 5v4m7-18v3m0 5v10m7-18v11m0 5v2M2 13h6m1-5h6m1 8h6',
 kit:'M3 7c0-5 18-5 18 0s-18 5-18 0v10c0 5 18 5 18 0V7M4 9l4 10 4-8 4 8 4-10',
 mic:'M9 6a3 3 0 016 0v6a3 3 0 01-6 0zM5 11v1a7 7 0 0014 0v-1M12 19v3M9 22h6',
 keys:'M3 5h18v14H3zM8 5v14m8-14v14M6.8 5v8h2.4V5M15 5v8h2.2V5',
 layers:'M2 7l10-5 10 5-10 5zM2 12l10 5 10-5M2 17l10 5 10-5',
 note:'M9 17V6l11-3v11M9 10l11-3M9 17a3.5 3 0 11-7 1 3.5 3 0 017-1M20 14a3.5 3 0 11-7 1 3.5 3 0 017-1',
 share:'M12 15V3m-5 5 5-5 5 5M4 13v6a2 2 0 002 2h12a2 2 0 002-2v-6',
 save:'M12 2v13m-5-5 5 5 5-5M4 14v5a2 2 0 002 2h12a2 2 0 002-2v-5',
 loop:'M4 12V9a3 3 0 013-3h13l-3-3m3 3-3 3M20 12v3a3 3 0 01-3 3H4l3 3m-3-3 3-3',
 reset:'M5 5v14m14-14L8 12l11 7z',
 play:'M6.5 4.5Q6.5 3 8 4l12 7q1.5 1 0 2L8 20q-1.5 1-1.5-.5z',pause:'M7 5v14m10-14v14',
 metro:'M3 20L9 4h5l6 16zM7 15h9M12 15l8-11',
 folder:'M3 5h7l2 3h9v12H3z',
 music:'M9 18V5l11-2v12M9 18a3 3 0 11-6 0 3 3 0 016 0M20 15a3 3 0 11-6 0 3 3 0 016 0',
 spark:'M10 5Q9 12 3 13q6 1 7 8 2-7 8-8-6-1-8-8M19 2v6m-3-3h6',
 copy:'M8 8h12v13H8zM4 16V3h12',
 trash:'M3 6h18M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7m4-7v7',
 edit:'M4 16L17 3l4 4-13 13-5 1zM14 6l4 4',
 book:'M5 3h14v18H5zM9 8h6m-6 4h6m-6 4h3',
 graph:'M3 17l6-8 6 5 6-10M3 21h18',check:'M4 12l5 5L20 6',
 chain:'M3 3h6v6H3zM15 15h6v6h-6zM9 6h9v9',
 globe:'M2 12a10 10 0 1020 0 10 10 0 10-20 0M2 12h20M12 2q-9 10 0 20 9-10 0-20',
 rec:'M12 5a7 7 0 110 14 7 7 0 010-14'
};
const I=(k,n=21)=>`<svg width="${n}" height="${n}" viewBox="0 0 24 24" fill="${['play','rec'].includes(k)?'currentColor':'none'}" stroke="currentColor" stroke-width="${['pause','dots','more'].includes(k)?3.6:k==='logo'?3:1.85}" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${paths[k]}"/></svg>`;
const B=(a,html,cls='',title='')=>`<button data-a="${a}" class="${cls}" ${title?'aria-label="'+esc(title)+'"':''}>${html}</button>`;
const ib=(a,k,cls='',n=20)=>B(a,I(k,n),'icon '+cls,k);
const label=(a,b)=>`<div class="row"><h2>${a}</h2>${b||''}</div>`;
const item=(a,k,name,sub='')=>B(a,`<i class="tile">${I(k)}</i><span>${name}<small>${sub}</small></span>${I(ar()?'left':'right',17)}`,'item');
const call=(a,obj={})=>{if(window.Native) Native.run(a,JSON.stringify(obj));else toast(T('Open the APK for audio','افتح التطبيق للصوت'))};
let inputHistory=null;
const dbfs=n=>(n?(20*Math.log10(n/32768)).toFixed(1):'−∞')+' dBFS';
let p,rev=0,max=0,tab=0,selected=0,bar=0,octave=4,mode=0,vel=.8,length=2,clipboard,modal='',autoKey='gain',unit=1,amount=1,swing=0;
let state='',sec=0,backing=false,busy=false,level=0,bins=[],timer,anim,started=0;
const track=()=>p.tracks[selected],duration=()=>p.bars*240/p.bpm;
const list=()=>window.Native?JSON.parse(Native.list()):JSON.parse(localStorage.projects||'[]');
function save(){
 if(window.Native){
    let result=Number(Native.save(JSON.stringify(p)));
    if(result)rev=max=result;
 } else {
    const old=JSON.parse(localStorage[p.id]||'[]').slice(0,rev); old.push(p);
    localStorage[p.id]=JSON.stringify(old);rev=max=old.length;
    localStorage.projects=JSON.stringify([[p.id,p.title],...list().filter(l=>l[0]!==p.id)]);
 }
 if(state==='play')call('edit',p);
}
function load(id,delta=0) {
 let data;
 if(window.Native)data=JSON.parse(Native.load(id,delta));
 else {
   let arr=JSON.parse(localStorage[id]),i=delta?rev+delta:arr.length;
   data={p:arr[i-1],rev:i,max:arr.length};
 }
 if(data&&data.p)({p,rev,max}=data);
 selected=Math.max(0,Math.min(p.tracks.length-1,selected));bar=Math.min(bar,p.bars-1);
 if(state==='play')call('edit',p);
}
function toast(text) {
 clearTimeout(timer);$('#toast').textContent=text;$('#toast').className='show';
 timer=setTimeout(()=>$('#toast').className='',3200);
}
function closeSheet() {modal='';$('#veil').hidden=true;$('#sheet').innerHTML=''}
function sheet(key,title,body) {
 modal=key;
 $('#sheet').innerHTML=`<header class="row"><h2>${title}</h2>${ib('close','close','soft')}</header>${body}`;
 $('#veil').hidden=false;$('#sheet').scrollTop=0;
}
function back(){
 if(busy)return true;
 if(modal)closeSheet();else if(state)halt();else if(tab){tab=0;draw()}else return false;
 return true;
}
function clock(){
 const [m,s,h]=time(sec);
 if($('#timer'))$('#timer').innerHTML=`${m}:${s}<span>.${h}</span>`;
 if($('#head'))$('#head').style.left=clamp(100*sec/duration(),0,100)+'%';
 if($('#seek'))$('#seek').value=sec;
 if($('#meter'))$('#meter').style.width=level+'%';
 if(state==='record'&&$('#inputPeak')&&inputHistory)$('#inputPeak').textContent=(inputHistory[1]?T('Full scale','بلغ الحد الأقصى'):T('Input peak','ذروة الإدخال'))+' · '+dbfs(inputHistory[0]);
 if($('#db'))$('#db').textContent=(level?(20*Math.log10(level*.01)).toFixed(1):'−∞')+' dB';
 all('#spectrum i').forEach((el,i)=>el.style.height=(bins[i]||0)+'%');
 all('.step.onbeat').forEach(el=>el.classList.remove('onbeat'));
 if(state)all('.s'+Math.floor(sec*p.bpm/15)).forEach(el=>el.classList.add('onbeat'));
}
// Display 128 measured input peaks during capture. The other modes use a decorative ribbon.
function ribbon(t=0){
 const canvas=$('#ribbon');if(!canvas)return;
 const w=canvas.clientWidth,h=canvas.clientHeight;
 if(!w||!h)return;
 let d=Math.min(window.devicePixelRatio,2);
 if(canvas.width!==Math.floor(w*d)||canvas.height!==Math.floor(h*d)){
   canvas.width=Math.floor(w*d); canvas.height=Math.floor(h*d);
 }
 const ctx=canvas.getContext('2d'); ctx.setTransform(d,0,0,d,0,0);ctx.clearRect(0,0,w,h);
 const grad=ctx.createLinearGradient(0,0,w,0);
 ['#91fffb','#c9ffff','#ffffff','#ffddfc','#ffc0ff'].forEach((c,i)=>grad.addColorStop(i/4,c));
 ctx.strokeStyle=grad;ctx.lineWidth=.88;
 if(state==='record'){
   const values=(inputHistory&&inputHistory[2])||[],unit=w/128;
   ctx.lineCap='round';ctx.lineWidth=unit*.65;
   for(let i=0;i<128;i++){
     const sample=values[i]||0,s=Math.max(.45,(h*.44)*sample/32768),x=(i+.5)*unit;
     ctx.strokeStyle=sample>=32767?'#ff9088':grad;
     ctx.beginPath();ctx.moveTo(x,h*.5-s);ctx.lineTo(x,h*.5+s);ctx.stroke();
   }
   return;
 }
 const f=state?t/1150:0, strength=state?.35+Math.min(1,level*.016):1;
 for(let j=0;j<46;j++){
   ctx.beginPath();let a=j/45;
   ctx.globalAlpha=.13+.53*Math.pow(a,4);
   for(let x=0;x<=w+3;x+=2){
     let u=x/w;
     let v=Math.sin(12*u-2.85*a+f+.55)*(.24+.1*Math.cos(7*u+f))+.13*Math.cos(19*u+2.6*a-f-1)+.09*Math.sin(5*u+f);
     let y=h*(.5+.46*Math.tanh(1.83*(v*strength+(a-.5)*.2)));
     ctx.lineTo(x,y);
   }
   ctx.stroke();
 }
}
function tick(t){
 if(!state)return;
 if(t-started>=64){
    started=t;
    if(window.Native)[sec,level,bins,inputHistory]=JSON.parse(Native.status(tab===3));
    sec/=48000;
    clock();ribbon(t);
 }
 anim=requestAnimationFrame(tick);
}
function play() {
 if(state)return halt();
 if(!window.Native)return call('play');
 if(!p.tracks.length)return toast(T('Add a track first','أضف مسارا أولا'));
 if(sec>=duration()||p.loop&&(sec<p.from*240/p.bpm||sec>=p.to*240/p.bpm))sec=p.loop?p.from*240/p.bpm:0;
 call('play',{...p,sec,adaptive:localStorage.forceLive!=='1'});state='play';draw();cancelAnimationFrame(anim);anim=requestAnimationFrame(tick);
}
function halt(){ if(state){call('stop'); if(state==='record')waitForJob()} }
function waitForJob(){
 busy=true;sheet('wait',T('Processing…','جارٍ العمل…'),'<div class="loader"></div>');
}
function hero(){
 const rec=state==='record';
 return `<article class="hero ${rec?'recording':''}">
 <div class="status"><i></i>${rec?T('Recording','جاري التسجيل'):state==='guide'?T('Preparing backing · cancel','تجهيز المرافقة · إلغاء'):state==='prepare'?T('Preparing audio · cancel','تجهيز الصوت · إلغاء'):state?T('Playing','تشغيل'):T('Ready to record','جاهز للتسجيل')}</div>
 <div id="timer" dir="ltr"></div><canvas id="ribbon"></canvas>
 <div class="transport" dir="ltr">
 ${ib('reset','reset','',21)}${ib('play',state?'pause':'play','glass',23)}
 ${B('record','<b></b>','rec')}
 ${ib('loop','loop',p.loop?'glass active':'glass',23)}${ib('click','metro',p.click?'active':'',21)}
 </div></article>
 <div class="readout"><span>${I('mic',16)} <span id="inputPeak">${state==='play'||state==='review'?T('Output','الإخراج'):T('Input','الإدخال')}</span></span><div class="vu"><i id="meter"></i></div><small id="db" dir="ltr"></small></div>`;
}
const tile=t=>`<i class="tile" style="--ink:${instruments[t.kind][3]}">${I(instruments[t.kind][2])}</i>`;
function preview(t){
 const color=instruments[t.kind][3];
 const svg=`<svg class="preview" viewBox="0 0 160 38" preserveAspectRatio="none" style="color:${color}">`;
 const total=p.bars*16;
 if(t.file){
    const peaks=t.peaks,first=Math.floor(128*t.trim*48000/t.frames),last=Math.ceil(128*t.end*48000/t.frames);
    const dx=160*(t.end-t.trim)/duration()/(last-first);
    return svg+peaks.slice(first,last).map((v,i)=>`<rect x="${160*t.at/duration()+i*dx}" width="${dx*.76}" y="${18-v*.17}" height="${1+v*.34}" rx=".6"/>`).join('')+'</svg>';
 }
 const pitches=[...new Set(t.notes.map(n=>n[1]))].sort((a,b)=>a-b);
 const h=Math.min(5,28/pitches.length);
 return svg+t.notes.slice(0,1600).map(([s,m,d,v])=>`<rect x="${160*s/total}" y="${17+((pitches.length-1)/2-pitches.indexOf(m))*h}" width="${Math.max(1.5,160*d/total-.9)}" height="${Math.max(1.6,h*.78)}" rx="1" opacity="${.53+v*.46}"/>`).join('')+'</svg>';
}
function studio(){
 return hero()+(linked?B('routing','USB · '+(usb?'JACK IN + OUT':'JACK OUT'),'chip full'):'')+label(`${T('Tracks','المسارات')} <em>${p.tracks.length}</em>`,B('add',I('plus',16)+T('Add track','إضافة مسار'),'chip'))+
 (p.tracks.length?`<div class="tracks">${p.tracks.map((t,i)=>`<div class="track ${t.mute?'muted':''}">
 ${B('lane:'+i,tile(t)+`<span>${esc(t.name)}<small>${t.mute?T('Muted','مكتوم'):t.solo?'Solo':t.file?'WAV · 48 kHz':kind(t.kind)}</small></span>${preview(t)}`,'lane')}
 ${ib('mute:'+i,t.mute?'close':'more','',18).replace('mute:',t.mute?'mute:':'options:')}</div>`).join('')}
 <div class="timeline"><b id="head"></b><input aria-label="Seek" type="range" id="seek" min="0" max="${duration()}" step=".01"></div></div>`:
 `<div class="empty">${I('wave',36)}<h3>${T('Your first take','تسجيلك الأول')}</h3>${T('Tap record or add an instrument.','اضغط تسجيل أو أضف آلة.')}</div>`)
 +B('backing',I('layers',18)+T('Play tracks while recording','تشغيل المسارات أثناء التسجيل')+toggle(backing),'checkline')
 +(backing&&!linked?B('prepareBacking',I('wave',18)+T('Prepare backing first','تجهيز المرافقة أولاً')+toggle(localStorage.directBacking!=='1'),'checkline'):'')
 +(backing&&!linked?timingButton():'')
 +B('monitor',I('mic',18)+T('Headphone monitor','مراقبة بالسماعات')+' · '+[T('Off','معطلة'),T('Dry','أصلي'),T('Live tune','تصحيح فوري')][monitor]+I(ar()?'left':'right',16),'checkline')
 +(backing?`<small>${!linked&&localStorage.directBacking!=='1'?T('Use headphones. Capture starts after preparation.','استعمل السماعات. يبدأ التسجيل بعد التجهيز.'):T('Use headphones to avoid feedback.','استعمل السماعات لتجنب الصدى.')}</small>`:'');
}
const toggle=v=>`<i class="switch ${v?'on':''}"></i>`;
// The same button stops a take, cancels preparation or pauses playback.
function transportLabels(){
 const recording=state==='record', preparing=state==='guide'||state==='prepare';
 const preview=state==='review'||state==='prepare';
 const stop=T('Stop recording','إيقاف التسجيل'), cancel=T('Cancel preparation','إلغاء التجهيز');
 const labels={
   reset:T('Return to start','العودة للبداية'),loop:T('Loop','تكرار'),click:T('Metronome','المترونوم'),
   tempo:T('Tempo','السرعة'),
   play:recording?stop:preparing?cancel:preview?T('Stop preview','إيقاف الاستماع'):
       state?T('Pause','إيقاف مؤقت'):T('Play','تشغيل'),
   record:recording?stop:state==='guide'?cancel:T('Record','تسجيل')
 };
 for(const button of all('.transport button,.mini button')){
   const action=button.dataset.a;
   button.setAttribute('aria-label',labels[action]);
   if(action==='loop'||action==='click')button.setAttribute('aria-pressed',String(!!p[action]));
   button.disabled=action==='record'?preview:action!=='play'&&(recording||preparing||preview);
 }
}
function draw(){
 document.documentElement.dir=ar()?'rtl':'ltr';document.documentElement.lang=ar()?'ar':'en';
 const tabs=[[T('Studio','الاستوديو'),'wave'],[T('Compose','تأليف'),'note'],[T('Mixer','المزج'),'sliders'],[T('Export','تصدير'),'share']];
 $('#main').innerHTML=`<header class="row brand"><strong dir="ltr">${I('logo',28)}R.Hit</strong>
 <div class="tools">${ib('undo','undo',rev<=1?'dim':'')}${ib('redo','redo',rev>=max?'dim':'')}${ib('menu','dots','white')}</div></header>
 <div class="row title">${B('projects','<h1>'+esc(p.title)+'</h1>'+I('down',18),'project')}
 ${B('tempo',I('metro',16)+p.bpm+' BPM','bpm')}</div>
 ${tab?`<div class="row mini">${ib('play',state?'pause':'play','primary')}<b dir="ltr" id="timer"></b>${ib('reset','reset')}${ib('loop','loop',p.loop?'soft':'')}${ib('tempo','sliders')}</div>`:''}
 ${[studio,compose,mixer,exportsView][tab]()}`;
 $('#nav').innerHTML=tabs.map(([s,k],i)=>B('tab:'+i,I(k,23)+s,i===tab?'current':'')).join('');
 if(state==='guide'||state==='record'||state==='prepare'||state==='review')all('input').forEach(el=>el.disabled=true);
 transportLabels();
 clock();ribbon();
}
window.addEventListener('resize',()=>ribbon());

function selectLane(midiOnly=false) {
 const t=track();
 return `<div class="row chooser">${t?B('choose',tile(t)+'<b>'+esc(t.name)+'</b>'+I('down',16),'pick'):''}${ib('add','plus','soft')}</div>`;
}
function barControls(){
 return `<div class="row bars" dir="ltr">${ib('prev','left')}<b>${T('Bar','المازورة')} ${bar+1} / ${p.bars}</b>${ib('next','right')}
 ${ib('copy','copy')}${B('paste',T('Paste','لصق'),'chip '+(clipboard?'':'dim'))}</div>`;
}
function stave(t){
 let html=`<svg viewBox="0 0 320 138" class="staff" dir="ltr">${seq(5,i=>`<path d="M9 ${48+i*10}H311" stroke="#aeb5c5"/>`)}<path d="M9 48v40M311 48v40" stroke="#788096"/>`;
 t.notes.forEach(([s,m,d],idx)=>{
    let x=20+(s-16*bar)*18;
    if(x<20||x>=308)return;
    let y=98-clamp((Math.floor(m/12)-5)*7+[0,0,1,1,2,3,3,4,4,5,5,6][m%12],-3,15)*5;
    if(t.kind==='kit')y=m===36?83:m===38?63:48;
    html+=`<g fill="#4759ee" data-a="editNote:${idx}"><ellipse cx="${x}" cy="${y}" rx="5.8" ry="4.2"/><path d="M${x+5} ${y}v-23${d<4?'l7 5':''}" stroke="#4759ee" fill="none"/><text font-size="9" x="${x-7}" y="${y+14}">${pitch(m)}</text></g>`;
 });
 return html+'</svg>';
}
function compose(){
 const t=track();
 if(!t)return label(T('Compose','تأليف'))+item('add','plus',T('Add an instrument','أضف آلة'));
 if(t.file)return selectLane()+clip(t);
 let kit=t.kind==='kit';
 const rows=kit?[46,42,38,36]:Array.from({length:13},(_,i)=>12*(octave+2)-i);
 const names=['Open','Hat','Snare','Kick'];
 const hits=new Set(),holds=new Set();
 for(const [s,m,d] of t.notes){
   if(s>=16*(bar+1)||s+d<bar*16-.5)continue;
   hits.add(m+':'+Math.round(s));
   for(let pos=Math.max(bar*16,Math.floor(s)+1);pos<Math.min(s+d,(bar+1)*16);pos++)holds.add(m+':'+pos);
 }
 return selectLane()+`<div class="segment">${B('mode:0',kit?T('Steps','الخطوات'):T('Piano roll','لوحة النوتات'),mode?'':'active')}${B('mode:1',T('Score & lyrics','المدوّنة والكلمات'),mode?'active':'')}</div>`+
 barControls()+ (mode?stave(t)+B('editNote:-1',I('plus',16)+T('Add note · tap a note to edit','أضف نوتة · اضغط نوتة لتعديلها'),'chip full')+`<input id="lyrics" maxlength="100" value="${esc(p.lyrics[bar]||'')}" placeholder="${T('Lyrics for this bar','كلمات هذه المازورة')}">`:'')+
 `<div class="roll" dir="ltr"><div class="grid"><i></i>${seq(16,i=>`<small>${i%4?'·':i/4+1}</small>`)}
 ${rows.map((m,i)=>`<b>${kit?names[i]:pitch(m)}</b>${seq(16,j=>{
   let at=bar*16+j,n=hits.has(m+':'+at),held=!kit&&holds.has(m+':'+at);
   return B('step:'+m+':'+at,'','step s'+at+(n?' hit':held?' held':'')+(j%4===0?' beat':''),pitch(m)+' '+(j+1));
 })}`).join('')}</div></div>
 <div class="row controls">${kit?'':ib('oct:-1','left')+(T('Oct','أوكتاف')+' '+octave)+ib('oct:1','right')}
 ${B('note',T('Length','الطول')+' 1/'+(16/length),'chip')}${B('clear',T('Clear','مسح'),'chip pale')}</div>
 <div class="pair">${B('quant',I('sliders',18)+T('Quantize','ضبط التوقيت'),'pill')}${B('generate',I('spark',18)+T('Variation','توليد لحن'),'pill primary')}</div>`;
}
const range=(key,name,value,min=0,max=1,step=.01)=>`<label class="range"><span>${name}</span><output dir="ltr">${+Number(value).toFixed(3)}</output><input aria-label="${name}" type="range" dir="ltr" min="${min}" max="${max}" step="${step}" value="${value}" data-key="${key}"></label>`;
function clip(t){
 return `<div class="card clip">${preview({...t,at:0,end:t.frames/48000,trim:0}).replace('0 0 160 38','0 0 '+(160*t.frames/48000/duration())+' 38')}
 ${t.desktopMissing>0?'<p class="usbGap">'+T('USB input gap at ','فجوة في إدخال USB عند ')+(Number(t.desktopFirstGap)/48000).toFixed(3)+' s · '+T('Total silence inserted ','إجمالي الصمت المُضاف ')+(Number(t.desktopMissing)*512/48).toFixed(1)+' ms</p>':''}
 ${t.checkTiming?'<p>'+(t.timingChecks<3?
 T('Too few timing readings. Check this take against the backing.','قياسات التوقيت غير كافية. راجع موضع المقطع مع المرافقة.'):
 T('Timing varied during capture. Check this take against the backing.','تغيّر التوقيت أثناء التسجيل. راجع موضع المقطع مع المرافقة.'))+'</p>':''}
 ${t.samplePeak==null?'':'<small>'+T('Source peak','ذروة المصدر')+' · '+dbfs(t.samplePeak)+(t.fullScale>0?' · '+Number(t.fullScale)+T(' full-scale samples',' عينة عند الحد الأقصى'):'')+'</small>'}
 ${range('at',T('Place at · s','البداية · ث'),t.at,0,duration(),.01)}
 ${range('trim',T('Trim start · s','قص البداية · ث'),t.trim,0,t.frames/48000,.001)}
 ${range('end',T('Trim end · s','قص النهاية · ث'),t.end,.001,t.frames/48000,.001)}
 ${range('fade',T('Edge fade · s','تدرّج · ث'),t.fade,0,2,.001)}
 <div class="segment">${['Lin','Sin','Cos','S'].map((s,i)=>B('shape:'+i,s,t.shape===i?'active':'')).join('')}</div>
 ${B('cutClip',I('layers',16)+T('Split into two tracks','فصل إلى مسارين'),'pill pale full')}
 </div>`+label(T('Pitch studio','استوديو النغمة'))+`<div class="card">${range('tune',T('Live tune · mono','تصحيح عند التشغيل · أحادي'),t.tune)}
 ${tuning(t)}${item('noise','wave',T('Spectral noise reduction','إزالة الضوضاء الطيفية'),T('Learn room tone','تحليل ضجيج الخلفية'))}
 ${item('split:4','layers',T('Slice arranger','ترتيب الشرائح'),'ARA2 · 4 / 8 / 16')}
 ${item('correct','spark',T('Polyphonic tune · Beta','تصحيح متعدد الأصوات · تجريبي'),T('AI · Render a new take','ذكاء اصطناعي · نسخة جديدة'))}
 ${item('notes','note',T('Audio to notes','تحويل إلى نوتات'),T('Basic Pitch · Offline','Basic Pitch · محلياً'))}</div>`;
}
const masks=t=>`<div class="segment">${['Chromatic','C major','D minor'].map((s,i)=>B('mask:'+i,s,t.mask===[4095,2741,1717][i]?'active':'')).join('')}</div>`;
function tuning(t) {
 return masks(t)+range('speed',T('Retune · ms','سرعة التصحيح · ملّي ثانية'),t.speed===undefined?20:t.speed,0,250,1)+
 range('flex',T('Tolerance · cents','هامش النغمة · سنت'),t.flex===undefined?6:t.flex,0,50,1)+
 range('human',T('Humanize held notes','طبيعية النغمات الممتدة'),t.human===undefined?.1:t.human);
}
const fxNames=()=>({gate:T('Noise gate','بوابة الضوضاء'),cut:T('Low-pass','مرشح منخفض'),drive:T('Drive','تشبع'),comp:T('Compressor','ضاغط'),tune:T('Pitch tune','تصحيح النغمة')});
function graph(t){
 return `<div class="graph" dir="ltr">${B('lane:'+selected,I(t.file?'mic':'wave',18),'node src')}${t.fx.map((k,i)=>B('node:'+i,fxNames()[k],'node '+(t[k]===(k==='cut'?1:0)?'off':''))).join('')}${B('bus',t.group?['','A','B'][t.group]:'Main','node src')}</div>`;
}
function mixer(){
 const t=track();
 if(!t)return item('add','plus',T('Add track','إضافة مسار'));
 return selectLane()+`<div class="card">
 <div class="row">${B('mute:'+selected,T('Mute','كتم'),t.mute?'pill hot':'pill pale')}${B('solo:'+selected,T('Solo','منفرد'),t.solo?'pill primary':'pill pale')}${B('bus',T('Bus ','مجموعة ')+['Main','A','B'][t.group]+I('down',15),'pill pale')}</div>
 ${range('gain',T('Gain','المستوى'),t.gain,0,1.5)}${range('pan',T('Pan','التوازن'),t.pan,-1)}
 ${range('send',T('Echo send','إرسال الصدى'),t.send)}${range('room',T('Room send','إرسال الغرفة'),t.room)}
 </div>`+label(T('Signal path','مسار الإشارة'),I('chain'))+graph(t)+`<small>${T('Tap a node to edit or reorder.','اضغط على عقدة للتعديل أو الترتيب.')}</small>`+
 item('rack','layers',T('Plug-ins','الإضافات'),'LV2 · CLAP · VST3')+item('automation','graph',T('Automation','الأتمتة'),T('Gain, pan, echo & room','المستوى والتوازن والصدى والغرفة'))+item('bus','sliders',T('Group buses','المجموعات'));
}
function automation(){
 const t=track(),curve=t.auto[autoKey]||new Array(17).fill(t[autoKey]);
 const low=autoKey==='pan'?-1:0,high=autoKey==='gain'?1.5:1;
 sheet('automation',T('Automation','الأتمتة'),`<div class="segment">${['gain','pan','send','room'].map((k,i)=>B('auto:'+k,ar()?['مستوى','توازن','صدى','غرفة'][i]:k,autoKey===k?'active':'')).join('')}</div>
 <p>${T('Draw across the song. The curve replaces the fader.','ارسم عبر مدة المشروع. المنحنى يحل محل شريط التحكم.')}</p>
 <svg id="curve" viewBox="0 0 320 160" preserveAspectRatio="none" dir="ltr"><polyline stroke="#4459ee" fill="none" stroke-width="3" points="${curve.map((v,i)=>i*20+','+(high-v)*160/(high-low)).join(' ')}"/></svg>
 <div class="pair">${B('flip:h',T('Reverse','عكس الزمن'),'pill soft')}${B('flip:v',T('Invert','عكس المستوى'),'pill soft')}</div>
 ${B('flat',T('Remove curve','حذف المنحنى'),'pill pale')}`);
 let prev=-1;
 const node=$('#curve');
 const move=e=>{
   const box=node.getBoundingClientRect();
   let i=clamp(Math.round((e.clientX-box.left)*16/box.width),0,16);
   const v=high-clamp((e.clientY-box.top)/box.height,0,1)*(high-low);
   if(prev!==-1&&prev!==i)for(let j=Math.min(prev,i)+1;j<Math.max(prev,i);j++)curve[j]=curve[prev]+(v-curve[prev])*(j-prev)/(i-prev);
   curve[i]=v;prev=i;t.auto[autoKey]=curve;
   node.firstChild.setAttribute('points',curve.map((v,i)=>i*20+','+(high-v)*160/(high-low)).join(' '));
 };
 node.onpointerdown=e=>{node.setPointerCapture(e.pointerId);move(e)};
 node.onpointermove=e=>{if(prev>=0)move(e)};
 node.onpointercancel=node.onpointerup=()=>{prev=-1;save()};
}
function exportsView(){
 const status=state==='prepare'?T('Preparing audio · Cancel','جارٍ تجهيز الصوت · إلغاء'):
    state==='review'?T('Stop preview','إيقاف الاستماع'):
    p.loop?T('Prepare & listen to loop','تجهيز الحلقة والاستماع'):T('Prepare & listen to mix','تجهيز المزيج والاستماع');
 return label(T('Master','الماستر'))+`<div class="card">
 <div id="spectrum" dir="ltr" role="img" aria-label="${T('Spectrum, louder channel per band','طيف الترددات، القناة الأعلى في كل نطاق')}">${seq(24,()=>'<i></i>')}</div><div class="row" dir="ltr"><small>94 Hz</small><small>−72 … 0 dBFS</small><small>24 kHz</small></div>
 ${range('master',T('Master gain','مستوى الماستر'),p.master,0,2)}
 ${B('limit',T('Peak limiter','محدّد الذروة')+toggle(p.limit),'checkline')}
 ${B('analyze',I('spark',18)+T('Assist · target −1 dBFS','ضبط تلقائي · ‎−1 dBFS'),'pill primary full')}
 ${item('loudness','graph',T('Measure loudness','قياس شدة الصوت'),'LUFS-I · 4× true peak')}
 </div>`+item('review',state==='prepare'||state==='review'?'pause':'play',status,
 T('Local playback · delays start to reduce dropouts','استماع محلي · تجهيز مسبق لتقليل الانقطاع'))+label(T('Export','تصدير'))+`<div class="card files">
 ${item('out:wav','wave',T('Stereo mix','مزيج ستيريو'),'WAV · 48 kHz / 16 bit')}
 ${item('out:loop','loop',T('Loop','حلقة')+' · '+(p.from+1)+' – '+p.to,'WAV')}
 ${item('out:stems','layers',T('Track stems','مسارات منفصلة'),'ZIP · Mono WAV')}
 ${item('out:multi','sliders',T('Multichannel','متعدد القنوات'),'WAV · '+p.tracks.length+' ch')}
 ${item('out:midi','note','MIDI','SMF 1 · 480 PPQ')}
 ${item('out:pdf','book',T('Score & lyrics','المدوّنة والكلمات'),'PDF')}</div>` + item('backup','folder',T('Save editable project','حفظ مشروع قابل للتعديل'),'R.Hit · ZIP');
}

function addTrack(t) {p.tracks.push(t);selected=p.tracks.length-1}
function fit(){
 let end=Math.max(...p.tracks.map(t=>t.file?t.at+t.end-t.trim:0),0);
 const bars=Math.ceil(end*p.bpm/240);
 if(bars>p.bars){ if(p.to===p.bars)p.to=bars;p.bars=bars; }
}
function receive(key,data){
 if(key==='editFailed'){toast(T('Stop playback to reload these changes','أوقف التشغيل لإعادة تحميل التعديلات'));return}
 if(key==='disconnected'){
   linked=usb=false;
   if(modal==='routing')closeSheet();
   toast(T('USB disconnected · dropped blocks ','انقطع الاتصال · كتل مفقودة ')+data);
   draw();return;
 }
 if(busy){ busy=false;closeSheet() }
 let t=track();
 switch(key){
 case 'stopped':
   state='';if(data)sec=0;
   if(recordPending){recordPending=false;if(!document.hidden){act('record');return}}
   break;
 case 'preparing':state='prepare';draw();return;
 case 'reviewing':state='review';draw();cancelAnimationFrame(anim);anim=requestAnimationFrame(tick);return;
 case 'committed':
   state='';inputHistory=null;captureOffset=0;load(data);selected=p.tracks.length-1;
   sec=track().at;tab=0;
   if(track().desktopMissing>0)toast(T('USB audio was lost. Check the gaps in this take.','فُقد جزء من صوت USB. راجع الفجوات في التسجيل.'));
   else if(track().checkTiming)toast(T('Check take timing before mixing.','راجع توقيت التسجيل قبل المزج.'));
   else if(track().fullScale>0)toast(T('Input reached full scale. Check the take.','بلغ الإدخال الحد الأقصى. راجع التسجيل.'));
   break;
 case 'preparingBacking':state='guide';draw();return;
 case 'captureCancelled':captureOffset=0;state='';break;
 case 'recording':inputHistory=null;state='record';draw();cancelAnimationFrame(anim);anim=requestAnimationFrame(tick);return;
 case 'clean':case 'slices':case 'correct':case 'take':{
   const clip=Object.assign(lane('mic',key==='clean'?t.name+' · Clean':key==='slices'?t.name+' · ARA':key==='correct'?t.name+' · AI':kind('mic')+' '+(1+p.tracks.filter(l=>l.file).length)),data);
   clip.at=key!=='take'?t.at:recordStart;
   if(key!=='take')t.mute=true;
   if(key==='take'&&captureOffset>0&&clip.end>captureOffset+.001)clip.trim=captureOffset;
   captureOffset=0;
   addTrack(clip);fit();save();sec=clip.at;state='';tab=0;break;
 }
 case 'notes': {
   if(!data.length)return toast(T('No notes detected','لم يتم اكتشاف نوتات'));
   let l=lane('keys',t.name+' · MIDI');l.notes=data.map(([s,...n])=>[s+t.at*p.bpm/15,...n]);
   addTrack(l);save();tab=1;bar=Math.floor(l.notes[0][0]/16);octave=clamp(Math.floor(l.notes[0][1]/12)-1,0,8);break;
 }
 case 'loudness':showLoudness(data);return;
 case 'peak':
   if(!data)return toast(T('No signal','لا توجد إشارة'));
   p.master=clamp(.89125*p.master/data,.01,2); p.limit=true;save();
   toast(T('Peak before adjustment','الذروة قبل الضبط')+' '+(20*Math.log10(data)).toFixed(1)+' dBFS');break;
 case 'restored':
   selected=bar=sec=tab=mode=0;load(data);toast(T('Restored as a new project','تمت الاستعادة كمشروع جديد'));break;
 case 'saved':toast(T('Export complete','اكتمل التصدير'));break;
 case 'linked':linked=true;act('routing');break;
 case 'linkFailed':toast(T('Start bridge/run.sh on the paired computer','شغّل bridge/run.sh على الحاسوب المتصل'));break;
 case 'headphones':state='';monitor=0;toast(T('Connect wired headphones','اربط سماعات سلكية'));break;
 case 'denied':toast(T('Microphone permission needed','يجب السماح بالميكروفون'));break;
 case 'error':recordPending=false;state='';toast(data);break;
 }
 level=0;bins=[];draw();
}
let captureOffset=0,recordPending=false,recordStart=0,monitor=0,linked=false,usb=false;
function job(key,data){
 if(state)return toast(T('Stop playback first','أوقف التشغيل أولا'));
 if(!window.Native)return call(key);
 waitForJob();call(key,data);
}
function act(action){
 let [a,key,z]=action.split(':'),n=Number(key),t=track();
 if(busy)return;
 if(state==='guide'){
   if(a==='play'||a==='record')halt();
   return;
 }
 if(state==='prepare'||state==='review'){
    if(a==='play'||a==='review')halt();
    else toast(T('Stop preview to edit','أوقف الاستماع للتعديل'));
    return;
 }
 if(state==='record'&&!['record','play'].includes(a))return toast(T('Finish the recording first','أوقف التسجيل أولا'));
 const redraw=()=>{save();draw()};
 const leave=()=>{closeSheet();redraw()};
 const languages=T('العربية','English');
 switch(a){
 case 'close':closeSheet();return;
 case 'tab':tab=n;draw();window.scrollTo(0,0);return;
 case 'menu':
   sheet('menu','R.Hit',item('projects','folder',T('Projects','المشاريع'))+item('rename','edit',T('Rename session','تغيير الاسم'))+
    item('native','sliders',T('Android editor','محرر أندرويد'),T('Edit without WebView','تحرير بدون WebView'))+item('quick','mic',T('Quick recorder','التسجيل السريع'),T('Native Android controls','أدوات أندرويد الأصلية'))+item('audio','sliders',T('Audio settings','إعدادات الصوت'),T('Timing and output underruns','التوقيت وانقطاعات الإخراج'))+item('import','save',T('Import WAV','استيراد WAV'),'16-bit PCM')+item('routing','chain','JACK / PipeWire',linked?'USB · 48 kHz':T('Connect over USB','الربط عبر USB'))+item('lang','globe',languages)+item('credits','book',T('Open-source notices','المصادر والتراخيص'),'R.Hit · 0.12.0'));return;
 case 'credits':sheet('credits','R.Hit · 0.12.0',`<p>GPL-3.0-or-later · github.com/salbatro-p/R.Hit</p>${['CREDITS','GPL-3','MPL-2.0','BasicPitch','TensorFlowLite','manrope','noto-kufi-arabic','Zrythm','Native','Apache-2.0','LGPL-3','AGPL-3'].map((s,i)=>B('license:'+i,s,'pill pale')).join(' ')}<pre id="license"></pre>`);act('license:0');return;
 case 'license':{
   const request=new XMLHttpRequest(); request.open('GET','licenses/'+['CREDITS','GPL-3','MPL-2.0','BasicPitch','TensorFlowLite','manrope','noto-kufi-arabic','Zrythm','Native','Apache-2.0','LGPL-3','AGPL-3'][n]+'.txt');
   request.onload=()=>{if($('#license'))$('#license').textContent=request.responseText}; request.send();return;
 }
 case 'lang':localStorage.lang=ar()?'en':'ar';closeSheet();draw();return;
 case 'routing':
   sheet('routing','JACK / PipeWire',
    '<p>'+T('Run bridge/run.sh on a trusted computer with USB debugging. The stereo mix will be sent over USB until you disconnect or leave R.Hit.','شغّل bridge/run.sh على حاسوب موثوق مع تصحيح USB. يُرسل المزيج ستيريو حتى تقطع الاتصال أو تغادر التطبيق.')+'</p>'+
    (linked?B('usb',T('Record desktop instead of mic','التسجيل من الحاسوب بدل الميكروفون')+toggle(usb),'checkline'):'')+
    B(linked?'disconnect':'connect',linked?T('Disconnect','قطع الاتصال'):T('Connect','اتصال'),'pill primary full'));
   return;
 case 'connect':closeSheet();job('connect',{});return;
 case 'disconnect':call('disconnect');return;
 case 'usb':if(!state){usb=!usb;act('routing');draw()}return;
 case 'projects':sheet('projects',T('Projects','المشاريع'),item('new','plus',T('New project','مشروع جديد'))+item('demo','wave',T('New demo session','مشروع تجريبي'))+
    item('backup','save',T('Save editable project','حفظ مشروع قابل للتعديل'),'R.Hit · ZIP')+
    item('restore','folder',T('Restore a project','استعادة مشروع'),T('Open as a new copy','فتح نسخة جديدة'))+
    list().map(([id,title])=>item('load:'+id,p.id===id?'check':'folder',esc(title))).join(''));return;
 case 'native':
   if(state)return toast(T('Stop playback first','أوقف التشغيل أولا'));
   closeSheet();call('native',{ar:ar()});return;
 case 'quick':
   if(state)return toast(T('Stop playback first','أوقف التشغيل أولا'));
   closeSheet();call('quick');return;
 case 'audio':audioSettings();return;
 case 'delay':
   if(state||linked)return toast(T('Stop playback and disconnect desktop audio first.','أوقف التشغيل وافصل صوت الحاسوب أولاً.'));
   call('delay',{ar:ar(),ms:advanceMs()});return;
 case 'forceLive':localStorage.forceLive=localStorage.forceLive==='1'?'0':'1';audioSettings();return;
 case 'editNote':editNote(n);return;
 case 'saveNote':saveNote(n);return;
 case 'removeNote':t.notes.splice(n,1);leave();return;
 case 'applyCut':splitClip(t);return;
 case 'cutClip':editClip(t);return;
 case 'backup':
   sheet('backup',T('Save editable project','حفظ مشروع قابل للتعديل'),
    '<p>'+T('Includes the current arrangement and full source recordings, including trimmed and muted audio. Undo history stays on this device. Keep this file private.','تتضمن النسخة التوزيع الحالي والتسجيلات الأصلية كاملة، بما فيها المقاطع المقصوصة والمكتومة. يبقى سجل التراجع على هذا الجهاز. احتفظ بالملف في مكان آمن.')+'</p>'+
    B('archive',T('Choose location','اختيار المكان'),'pill primary full'));return;
 case 'archive':job('export',{...p,format:'project'});return;
 case 'restore':job('restore',{});return;
 case 'new':case 'demo':case 'load':
   if(state)return toast(T('Stop playback first','أوقف التشغيل أولا'));
   sec=bar=selected=tab=0;
   if(a==='load')load(key);else {p=project(a==='demo');rev=0;save()}
   closeSheet();draw();return;
 case 'rename':case 'trackname':
    sheet(a,T('Rename','تغيير الاسم'),`<input id="name" value="${esc(a==='rename'?p.title:t.name)}" maxlength="48">`+B('applyname',T('Save','حفظ'),'pill primary full'));$('#name').focus();return;
 case 'applyname':if(!$('#name').value.trim())return;
   if(modal==='rename')p.title=$('#name').value.trim();else t.name=$('#name').value.trim();
   leave();return;
 case 'tempo':
   sheet('tempo',T('Session','الجلسة'),`<div class="form">
   ${[['bpm','BPM',p.bpm],['bars',T('Bars','الموازير'),p.bars],['from',T('Loop from','أول مازورة'),p.from+1],['to',T('Loop to','آخر مازورة'),p.to]].map(([id,k,v])=>`<label>${k}<input type="number" id="${id}" value="${v}"></label>`).join('')}</div>`+
   B('applytempo',T('Apply','تطبيق'),'pill primary full'));return;
 case 'applytempo':
   p.bpm=clamp(Math.round(+$('#bpm').value),40,240);p.bars=clamp(Math.round(+$('#bars').value),1,10000);
   p.from=clamp(Math.floor(+$('#from').value)-1,0,p.bars-1);
   p.to=clamp(Math.floor(+$('#to').value),p.from+1,p.bars);bar=Math.min(bar,p.bars-1);
   sec=Math.min(sec,duration());leave();return;
 case 'undo':case 'redo':load(p.id,a==='undo'?-1:1);draw();return;
 case 'review':
   if(state)return toast(T('Stop playback first','أوقف التشغيل أولا'));
   if(!p.tracks.length)return toast(T('Add tracks first','أضف مسارات أولا'));
   if(!window.Native)return call('review');
   state='prepare';draw();call('review',p);return;
 case 'play':play();return;
 case 'record':
   if(state==='play'){recordPending=true;waitForJob();halt();return}
   if(state)return halt();
   captureOffset=backing?(linked?clamp(Number(localStorage.compensation)||0,0,500):advanceMs())/1000:0;
   recordStart=sec>=duration()?0:sec;job('record',{...p,sec:recordStart,backing,prepareBacking:localStorage.directBacking!=='1',monitor,usb,captureOffset,ar:ar()});return;
 case 'monitor':
   sheet('monitor',T('Headphone monitor','مراقبة بالسماعات'),
    '<p>'+T('Wired or USB headphones only. Start at low volume. The recording stays dry.','سماعات سلكية أو USB فقط. ابدأ بمستوى منخفض. التسجيل يبقى أصلياً.')+'</p>'+
    [T('Off','معطلة'),T('Unprocessed','أصلي'),T('Live mono tune','تصحيح نغمة أحادي فوري')].map((s,i)=>item('mon:'+i,i===monitor?'check':'mic',s)).join(''));return;
 case 'mon':monitor=n;closeSheet();draw();return;
 case 'prepareBacking':localStorage.directBacking=localStorage.directBacking==='1'?'0':'1';draw();return;
 case 'backing':backing=!backing;draw();return;
 case 'reset':if(state)halt();sec=0;clock();return;
 case 'loop':case 'click':case 'limit':p[a]=!p[a];break;
 case 'add':
   sheet('add',T('Add track','إضافة مسار'),item('import','save',T('Import WAV','استيراد WAV'),'PCM 16-bit')+
   Object.keys(instruments).filter(k=>k!=='mic').map(k=>item('instrument:'+k,instruments[k][2],kind(k))).join(''));return;
 case 'import':captureOffset=recordStart=0;closeSheet();job('import',{});return;
 case 'instrument':addTrack(lane(key));tab=1;mode=0;leave();return;
 case 'choose':sheet('choose',T('Tracks','المسارات'),p.tracks.map((l,i)=>item('chooseTrack:'+i,instruments[l.kind][2],esc(l.name))).join(''));return;
 case 'lane':case 'chooseTrack':selected=n;if(a==='lane')tab=1;closeSheet();draw();window.scrollTo(0,0);return;
 case 'options':
   selected=n;t=track();sheet('options',esc(t.name),
   item('mix','sliders',T('Mixer','المزج'))+item('mute:'+n,'wave',t.mute?T('Unmute','إلغاء الكتم'):T('Mute','كتم'))+
   item('solo:'+n,'mic',t.solo?T('End solo','إلغاء الانفراد'):T('Solo','منفرد'))+item('trackname','edit',T('Rename','تغيير الاسم'))+
   item('duplicate','copy',T('Duplicate','تكرار'))+item('delete','trash',T('Remove track','إزالة المسار')));return;
 case 'mix':closeSheet();tab=2;draw();return;
 case 'mute':case 'solo':p.tracks[n][a]=!p.tracks[n][a];leave();return;
 case 'delete':p.tracks.splice(selected,1);selected=0;leave();return;
 case 'duplicate':addTrack(clone(t));track().name+=' 2';leave();return;
 case 'mode':mode=n;draw();return;
 case 'prev':case 'next':bar=clamp(bar+(a==='next'?1:-1),0,p.bars-1);if(!state)sec=bar*240/p.bpm;draw();return;
 case 'oct':octave=clamp(octave+n,0,8);draw();return;
 case 'step':{
   const pos=+z;
   let i=t.notes.findIndex(e=>Math.round(e[0])===pos&&e[1]===n);
   if(i>=0)t.notes.splice(i,1);else t.notes.push([pos,n,length,vel]);break;
 }
 case 'erase':t.notes.splice(n,1);break;
 case 'copy':clipboard=t.notes.filter(e=>Math.floor(e[0]/16)===bar).map(([s,...v])=>[s%16,...v]);toast(T('Pattern copied','تم نسخ النمط'));draw();return;
 case 'paste':case 'generate':case 'clear':{
   if(a==='paste'&&!clipboard)return;
   let extra=a==='generate'?variation(t,bar):a==='paste'?clipboard.map(([s,...v])=>[s+16*bar,...v]):[];
   t.notes=t.notes.filter(e=>Math.floor(e[0]/16)!==bar).concat(extra);break;
 }
 case 'note':sheet('note',T('New notes','نوتات جديدة'),[1,2,4,8,16].map(i=>B('len:'+i,'1/'+(16/i),'pill '+(length===i?'primary':'pale'))).join(' ')+range('vel',T('Velocity','الشدة'),vel,.05));return;
 case 'len':length=n;closeSheet();draw();return;
 case 'quant':sheet('quant',T('Quantize part','ضبط المقطع'),[1,2,4,8].map(i=>B('unit:'+i,'1/'+(16/i),'pill '+(unit===i?'primary':'pale'))).join(' ')+range('swing','Swing %',swing,0,100,1)+range('amount',T('Strength','القوة'),amount)+B('applyquant',T('Apply to track','تطبيق على المسار'),'pill primary full'));return;
 case 'unit':unit=n;act('quant');return;
 case 'applyquant':t.notes=quantize(t.notes,unit,swing,amount);leave();return;
 case 'shape':t.shape=n;break;
 case 'mask':t.mask=[4095,2741,1717][n];break;
 case 'bus':sheet('bus',T('Group buses','المجموعات'),`<div class="segment">${['Main','A','B'].map((s,i)=>B('group:'+i,s,t.group===i?'active':'')).join('')}</div>`+range('a','A',p.a,0,1.5)+range('b','B',p.b,0,1.5));return;
 case 'group':t.group=n;leave();return;
 case 'noise':
   sheet('noise',T('Spectral noise reduction','إزالة الضوضاء الطيفية'),
      '<p>'+T('Start the selection with 0.25 s of room noise alone. The cleaned copy keeps your original.','حدّد مقطعاً يبدأ بربع ثانية من ضجيج المكان وحده. تُحفظ النتيجة في نسخة منفصلة.')+'</p>'+
      range('cleanStrength',T('Strength','القوّة'),t.cleanStrength===undefined?.7:t.cleanStrength)+
      B('clean',T('Create clean take','إنشاء نسخة منقاة'),'pill primary full'));return;
 case 'clean':job('clean',{track:t,strength:t.cleanStrength===undefined?.7:t.cleanStrength});return;
 case 'feed':t['input_'+t.fx[n]]=z;save();draw();act('node:'+n);return;
 case 'node':{
   let k=t.fx[n];
   const source=t['input_'+k]||'previous';
   const inputs=['previous','dry',...t.fx.slice(0,n)];
   const names={previous:T('Previous','السابقة'),dry:T('Source','المصدر'),...fxNames()};
   sheet('node',fxNames()[k],range(k,fxNames()[k],t[k])+(k==='tune'?tuning(t):'')+
    '<p>'+T('Input node','عقدة الإدخال')+'</p><div class="feed">'+inputs.map(id=>B('feed:'+n+':'+id,names[id],'pill '+(id===source?'primary':'pale'))).join(' ')+'</div>'+
    range('mix_'+k,T('Blend into previous signal','نسبة المزج مع الإشارة السابقة'),t['mix_'+k]===undefined?1:t['mix_'+k])+

    `<div class="row" dir="ltr">${ib('move:'+n+':-1','left','soft')}${n+1} / 5${ib('move:'+n+':1','right','soft')}</div>`);return;
 }
 case 'move':{let idx=clamp(n+Number(z),0,4);t.fx.splice(idx,0,t.fx.splice(n,1)[0]);
   t.fx.forEach((k,i)=>{if(t.fx.indexOf(t['input_'+k])>=i)delete t['input_'+k]});leave();return}
 case 'auto':autoKey=key;automation();return;
 case 'automation':automation();return;
 case 'rack':case 'rackReset':case 'rackBypass':case 'split':case 'slot':case 'slice':
 case 'reverse':case 'shuffle':case 'renderSlices':rackAction(a,n,t);return;
 case 'flip':{
   const curve=t.auto[autoKey]||new Array(17).fill(t[autoKey]);
   t.auto[autoKey]=flipCurve(curve,autoKey==='pan'?-1:0,autoKey==='gain'?1.5:1,key==='h');
   save();automation();draw();return;
 }
 case 'flat':delete t.auto[autoKey];leave();return;
 case 'notes':case 'correct':job(a,{bpm:p.bpm,track:t});return;
 case 'target':showLoudness(lastMeasure,n);return;
 case 'gainMatch':
   p.master=clamp(p.master*Math.pow(10,n/20),.00001,2);p.limit=true;leave();return;
 case 'loudness':case 'analyze':job(a,p);return;
 case 'out':if(!p.tracks.length)return toast(T('Add tracks first','أضف مسارات أولا'));job('export',{...p,format:key});return;
 }
 redraw();
 if(modal==='node'&&a==='mask')act('node:'+t.fx.indexOf('tune'));
}
document.addEventListener('click',e=>{
 let el=e.target.closest('[data-a]');
 if(el)act(el.dataset.a);else if(e.target===$('#veil')&&!busy)closeSheet();
});
document.addEventListener('input',e=>{
 const el=e.target;if(el.dataset.key)el.previousElementSibling.textContent=el.value;
});
document.addEventListener('change',e=>{
 const el=e.target,k=el.dataset.key,v=Number(el.value);
 if(el.id==='seek'){
    if(state)halt();sec=v;clock();return;
 }
 if(el.id==='lyrics'){p.lyrics[bar]=el.value;save();return}
 if(!k)return;
 if(k==='compensation'){
    localStorage.compensation=String(v);
    if(!linked&&window.Native&&Native.setAdvance)Native.setAdvance(v);
    audioSettings();return;
 }
 if(k==='cutTime'||k==='noteVel')return;
 if(k==='vel'){vel=v;return}
 if(k==='swing'){swing=v;return}
 if(k==='amount'){amount=v;return}
 if(['a','b','master'].includes(k))p[k]=v;
 else{
    const t=track(); t[k]=v;
    if(k==='trim')t.trim=Math.max(0,Math.min(t.end-.001,v));
    if(k==='end')t.end=Math.min(t.frames/48000,Math.max(t.trim+.001,v));
    if(['trim','end','at'].includes(k))fit();
 }
 save();draw();
});
if(!CSS.supports("inset","0px"))document.body.classList.add("legacy");
const saved=list();
if(saved.length)load(saved[0][0]);else {p=project(true);save()}
draw();
