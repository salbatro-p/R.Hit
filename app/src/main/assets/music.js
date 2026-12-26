// SPDX-License-Identifier: GPL-3.0-or-later
'use strict';
const $=s=>document.querySelector(s), all=s=>[...document.querySelectorAll(s)];
const ar=()=>localStorage.lang==='ar'||(!localStorage.lang&&/^ar/.test(navigator.language));
const T=(en,arabic)=>ar()?arabic:en;
const esc=s=>String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
const clamp=(x,a,b)=>Math.min(b,Math.max(a,x)), uid=()=>Date.now().toString(36)+Math.random().toString(36).slice(2,8);
const seq=(n,fn)=>Array.from({length:n},(_,i)=>fn(i)).join('');
const clone=x=>JSON.parse(JSON.stringify(x));
const instruments={
 mic:['Vocal','صوت','mic','#4364f5'], kit:['Drums','طبول','kit','#fb704b'],
 keys:['Keys','بيانو','keys','#8456eb'], bass:['Bass','بيس','wave','#09ae95'],
 pad:['Soft saw','سن ناعم','layers','#ee5496'], moog:['Moog saw','سن مركّب','wave','#dc8a0b'],
 sine:['Sine','موجة جيبية','wave','#177ddc'], exp:['Exponential','موجة أسية','wave','#0b9fc4']
};
const kind=k=>T(...instruments[k]);
function lane(k,name) {
 return {kind:k,name:name||kind(k),notes:[],gain:.8,pan:0,send:0,room:0,drive:0,cut:1,gate:0,tune:0,comp:0,
   fx:['gate','tune','cut','drive','comp'],auto:{},group:0,shape:3,fade:.004,mask:4095,at:0};
}
function project(demo) {
 const tracks=[];
 if(demo) {
   const piano=lane('keys',T('Velvet keys','مفاتيح مخملية')), drums=lane('kit',T('Drum groove','إيقاع الطبول')), bass=lane('bass',T('Sub bass','بيس عميق')), pad=lane('pad',T('Air pad','خلفية هوائية'));
   piano.room=.18; piano.send=.15; piano.pan=-.15; piano.group=1;
   bass.gain=.65; bass.group=2; drums.group=2; drums.gain=.78;
   pad.cut=.51; pad.gain=.36; pad.room=.3; pad.pan=.33; pad.group=1;
   [[57,60,64,71],[53,57,60,64],[55,59,62,69],[52,55,59,62]].forEach((chord,b)=>{
     let s=b*16;
     [0,2,1,3,2,1,3].forEach((degree,j)=>piano.notes.push([s+[0,2,4,7,10,12,14][j],chord[degree]+12,2.8,j%2?.58:.85]));
     chord.forEach(n=>pad.notes.push([s,n,15.8,.54]));
     [0,6,10].forEach((i,j)=>bass.notes.push([s+i,chord[0]-12+(j===1?12:0),[5,3,5][j],.93]));
     [0,6,10,14].forEach(i=>drums.notes.push([s+i,36,1.9,i===14?.37:.92]));
     [4,12].forEach(i=>drums.notes.push([s+i,38,1.8,.73]));
     for(let i=0;i<16;i+=2) drums.notes.push([s+i,i===14?46:42,1.6,i%4?.71:.39]);
   });
   tracks.push(piano,drums,bass,pad);
 }
 return {id:uid(),title:demo?T('Midnight Bloom','زهر الليل'):T('New session','جلسة جديدة'),bars:4,bpm:96,from:0,to:4,master:.86,a:1,b:1,limit:true,loop:false,click:false,lyrics:{},tracks};
}
// Rosegarden BasicQuantizer, time in sixteenths instead of ticks.
// Copyright 2000-2021 the Rosegarden development team, GPL v2 or later.
function quantize(notes,unit,swing,amount) {
 return notes.map(([t,m,d,v])=>{
   let n=Math.round(t/unit), length=Math.max(1,Math.round(d/unit)), off=unit*swing/300;
   let start=n*unit+(n%2)*off;
   let dur=length*unit+((n+length)%2-n%2)*off;
   return [t+(start-t)*amount,m,d+(dur-d)*amount,v];
 });
}
// First-order transition model learned from the selected part. Back off to
// a small A-minor motif if there are too few events.
function variation(track,bar) {
 const kit=track.kind==='kit';
 const prior=kit?[36,42,42,38,42,36,42,38,42]:[57,60,64,67,64,60,62,64,69,67,64,62,60,57];
 const learned=track.notes.slice().sort((a,b)=>a[0]-b[0]).map(n=>n[1]);
 const source=learned.length>=4?learned:prior;
 const next={};
 source.forEach((v,i)=>(next[v]||(next[v]=[])).push(source[(i+1)%source.length]));
 const pick=a=>a[Math.floor(Math.random()*a.length)];
 let v=pick(source), notes=[];
 for(let s=0;s<16;) {
   let d=pick([1,2,2,2,3,4]);
   notes.push([bar*16+s,v,Math.min(16-s,d*.92),.55+Math.random()*.34]);
   v=pick(next[v]); s+=d;
 }
 return notes;
}
const pitch=m=>['C','C♯','D','D♯','E','F','F♯','G','G♯','A','A♯','B'][m%12]+(Math.floor(m/12)-1);
const time=x=>[Math.floor(x/60),Math.floor(x%60),Math.floor(x*100)%100].map(n=>String(n).padStart(2,'0'));
const pad=n=>('0'+n).slice(-2);
