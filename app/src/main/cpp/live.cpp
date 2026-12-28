// SPDX-License-Identifier: GPL-3.0-or-later
// Streaming counterpart of Engine.java and Dsp.java. See the source credits
// for Ardour panning, LMMS oscillators and the Bespoke Synth softened saw.
#include <jni.h>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <memory>
#include <stdexcept>
#include <vector>

namespace {
constexpr int block=512;
constexpr double tau=6.283185307179586476925286766559;
using Buffer=std::array<double,block>;
using Frame=int64_t;
void require(bool valid){if(!valid)throw std::runtime_error("Invalid live mix data");}
void fail(JNIEnv* env,const char* why){
    if(!env->ExceptionCheck())env->ThrowNew(env->FindClass("java/io/IOException"),why);
}
double pan(double x){return x*(-.831783138*x+1.831783138);}
// Fourth order Taylor polynomials about each cell centre. The largest
// trigonometric argument offset is 3*pi/2048. Tables are read-only after
// library load, shared across voices, with no libm calls in the voice loop.
struct Polynomial {
    double a,b,c,d,e;
    double value(double t) const {return a+t*(b+t*(c+t*(d+t*e)));}
};
struct Tables {
    static constexpr int bins=2048;
    Polynomial sine[bins],keys[bins],expNeg[40*64];
    const double keyDecay=std::exp(-2.3/48000.);
    Tables(){
        for(int i=0;i<bins;i++){
            double x=tau*(i+.5)/bins;
            double a=std::sin(x),b=std::cos(x);
            sine[i]={a,b,-a*.5,-b/6,a/24};
            double c=std::sin(2*x),d=std::cos(2*x),e=std::sin(3*x),f=std::cos(3*x);
            keys[i]={.76*a+.18*c+.06*e,.76*b+.36*d+.18*f,
                     -(.76*a+.72*c+.54*e)/2,-(.76*b+1.44*d+1.62*f)/6,
                     (.76*a+2.88*c+4.86*e)/24};
        }
        for(int i=0;i<40*64;i++){
            double x=std::exp(-(i+.5)/64);
            expNeg[i]={x,-x,x/2,-x/6,x/24};
        }
    }
    double oscillator(double p,bool key=false) const {
        double pos=p*bins;
        int i=int(pos);
        return (key?keys:sine)[i].value((pos-(i+.5))*(tau/bins));
    }
    double decay(double x) const {
        if(x>=40)return 0;
        int i=int(x*64);
        return expNeg[i].value(x-(i+.5)/64);
    }
};
const Tables tables;
double cycle(double x){return x-double(Frame(x));}
double wave(int type,double phase){
    double p=cycle(phase);
    switch(type){
        case 1:return p<=.25?4*p:p<=.75?2-4*p:4*p-4;
        case 2:return p<.5?4*p-1:1-2*p;
        case 3:if(p>.5)p=1-p;return -1+8*p*p;
        case 4:return p<.88?2*p/.88-1:1-2*(p-.88)/.12;
        default:return tables.oscillator(p,type==5);
    }
}
// Reuse deterministic percussion transients. Noise still advances once per
// voice in the same order, including kicks. Build once at kit setup, never
// allocate or initialize a table from the sample loop.
struct Drums {
    static constexpr int frames=16384;
    double kick[frames],snare[frames],snareDecay[frames],openHat[frames],hat[frames];
    Drums(){
        for(int age=0;age<frames;age++){
            double t=age/48000.;
            kick[age]=.87*tables.oscillator(cycle(52*t+1.45*(1-tables.decay(36*t))))*tables.decay(13*t);
            snare[age]=.28*tables.oscillator(cycle(184*t));
            snareDecay[age]=tables.decay(19*t);
            openHat[age]=tables.decay(14*t);
            hat[age]=tables.decay(70*t);
        }
    }
    static const Drums& shared(){
        static const Drums drums;
        return drums;
    }
};
struct Note { Frame start,length;int pitch;double freq,level; };
struct Lane {
    bool enabled,external,kit;
    int type;
    double gain,bus,balance,send,space,cut,low=0;
    std::array<std::vector<double>,4> curves;
    std::vector<Note> notes;
    std::vector<size_t> active;
    size_t cursor=0;
    uint32_t seed=17835;
    const Drums* drums;
    Buffer input{};
    int received=0;
    explicit Lane(const double* s):enabled(s[0]!=0),external(s[1]!=0),kit(s[2]!=0),type(int(s[3])),
        gain(s[4]),bus(s[5]),balance(s[6]),send(s[7]),space(s[8]),cut(s[9]),
        drums(enabled&&kit&&!external?&Drums::shared():nullptr){}
    double param(int key,double def,Frame frame,Frame duration) const {
        const auto& pts=curves[key];
        if(pts.size()<2)return def;
        double pos=frame*(pts.size()-1.)/duration;
        auto i=std::min(size_t(pos),pts.size()-2);
        return pts[i]+(pts[i+1]-pts[i])*(pos-i);
    }
    double tone(const Note& note,Frame age){
        double t=age/48000.;
        if(kit){
            seed=seed*1664525u+1013904223u;
            double noise=static_cast<int32_t>(seed)/2147483648.;
            if(age<Drums::frames){
                if(note.pitch==36)return drums->kick[age];
                if(note.pitch==38)return (.54*noise+drums->snare[age])*drums->snareDecay[age];
                if(note.pitch==46)return noise*.25*drums->openHat[age];
                return noise*.33*drums->hat[age];
            }
            if(note.pitch==36)return .87*tables.oscillator(cycle(52*t+1.45*(1-tables.decay(36*t))))*tables.decay(13*t);
            if(note.pitch==38)return (.54*noise+.28*tables.oscillator(cycle(184*t)))*tables.decay(19*t);
            if(note.pitch==46)return noise*.25*tables.decay(14*t);
            return noise*.33*tables.decay(70*t);
        }
        double phase=t*note.freq;
        int attack=type==4?2600:240;
        double env=age<attack?double(age)/attack:1.;
        if(note.length-age<900)env*=(note.length-age)/900.;
        double x=wave(type,phase);
        if(type==4)x=.55*x+.45*wave(type,phase*1.006);
        if(type==5)x*=tables.decay(2.3*t);
        return .36*x*env;
    }
    double voices(Frame frame){
        while(cursor<notes.size()&&notes[cursor].start<=frame)active.push_back(cursor++);
        double x=0;
        for(size_t n=active.size();n>0;){
            size_t k=--n;
            const auto& note=notes[active[k]];
            Frame age=frame-note.start;
            if(age>=note.length){active[k]=active.back();active.pop_back();}
            else x+=tone(note,age)*note.level;
        }
        return x;
    }
    // A sustained pad is the weighted sum of two piecewise linear ramps.
    // Advance the sum only to the first corner of either oscillator, then
    // anchor both phases to the absolute sample again. No accumulated phase
    // state survives a corner, block boundary, note change or seek.
    static void pad(const Note& note,Frame age,double* dst,int count){
        const double period=48000./note.freq;
        while(count>0){
            double phase=(age/48000.)*note.freq;
            double a=cycle(phase),b=cycle(phase*1.006);
            double first=(a<.88?.88:1.)-a,second=(b<.88?.88:1.)-b;
            double steps=period*std::min(first,second/1.006);
            // Landing exactly on a corner is safe because both ramps are continuous.
            int n=steps>=count?count:1+int(steps);
            double x=.36*(.55*wave(4,phase)+.45*wave(4,phase*1.006))*note.level;
            double slope=.55*(a<.88?2/.88:-2/.12)+.45*1.006*(b<.88?2/.88:-2/.12);
            double delta=(.36*note.level/period)*slope;
            for(int i=0;i<n;i++){dst[i]+=x;x+=delta;}
            dst+=n;age+=n;count-=n;
        }
    }
    // A span never crosses a block boundary. Reconstruct phase and amplitude
    // from absolute time at every span, including after edits and seeks.
    static void keys(const Note& note,Frame age,double* dst,int count){
        double p=cycle((age/48000.)*note.freq),step=note.freq/48000.;
        double s=tables.oscillator(p),c=tables.oscillator(cycle(p+.25));
        const double ds=tables.oscillator(step),dc=tables.oscillator(step+.25);
        double strength=.36*note.level*tables.decay(2.3*(age/48000.));
        for(int i=0;i<count;i++){
            // .76 sin(x) + .18 sin(2x) + .06 sin(3x)
            dst[i]+=strength*s*(.70+c*(.36+.24*c));
            double next=s*dc+c*ds;
            c=c*dc-s*ds;
            s=next;
            strength*=tables.keyDecay;
        }
    }
    static void bass(const Note& note,Frame age,double* dst,int count){
        const double period=48000./note.freq;
        const double scale=.36*note.level;
        while(count>0){
            double p=cycle((age/48000.)*note.freq);
            double corner=p<.25?.25:p<.75?.75:1.25;
            double steps=(corner-p)*period;
            int n=steps>=count?count:1+int(steps);
            double x=scale*wave(1,p);
            double delta=scale*(corner==.75?-4.:4.)/period;
            for(int i=0;i<n;i++){dst[i]+=x;x+=delta;}
            dst+=n;age+=n;count-=n;
        }
    }
    void accumulate(const Note& note,Frame age,double* dst,int count) {
        // Use direct evaluation for envelopes, short spans, high pitches and
        // unusually long sustained notes where phase rounding grows larger.
        if(!kit && count>=32 && age>=(type==4?2600:240) && age+count<=(Frame(1)<<24) &&
                note.length-age>=count+899 && note.freq>=8 && note.freq<=1200){
            if(type==1)return bass(note,age,dst,count);
            if(type==4)return pad(note,age,dst,count);
            if(type==5)return keys(note,age,dst,count);
        }
        for(int i=0;i<count;i++)dst[i]+=tone(note,age+i)*note.level;
    }
    void melody(Frame frame,int n){
        // Between note boundaries the active order is fixed. At a boundary
        // use the reference swap-and-pop order for the entire first sample.
        // This also handles a seek past any number of expired notes.
        std::fill_n(input.begin(),n,0);
        int offset=0;
        while(offset<n){
            input[offset]=voices(frame+offset);
            if(++offset==n)break;
            Frame end=frame+n;
            if(cursor<notes.size())end=std::min(end,notes[cursor].start);
            for(auto index:active){
                const auto& note=notes[index];
                end=std::min(end,note.start+note.length);
            }
            int count=int(end-(frame+offset));
            if(count<=0)continue;
            if(kit && active.size()>1){
                // Overlapping hits share one noise generator. Preserve the
                // original sample-major order even inside a fixed span.
                for(int j=offset;j<offset+count;j++){
                    double x=0;
                    for(size_t i=active.size();i>0;){
                        const auto& note=notes[active[--i]];
                        x+=tone(note,frame+j-note.start)*note.level;
                    }
                    input[j]=x;
                }
            }else{
                for(size_t i=active.size();i>0;){
                    const auto& note=notes[active[--i]];
                    accumulate(note,frame+offset-note.start,input.data()+offset,count);
                }
            }
            offset+=count;
        }
    }
    double sample(int j,Frame frame,Frame duration){
        if(external)return input[j];
        double x=input[j];
        if(cut<1){low+=cut*(x-low);x+=low-x;}
        return x*(param(0,gain,frame,duration)*bus);
    }
};
struct Mix {
    double beat,master;
    Frame duration,next=-1;
    bool click,limit;
    double reduction=1;
    int d=0,r=0,f=0;
    std::vector<double> echo;
    double room[2269]{},diffuse[1607]{};
    std::vector<std::unique_ptr<Lane>> lanes;
    Buffer left,right,delayIn,roomIn;
    Mix(double b,Frame length,double volume,bool tick,bool limiter):beat(b),master(volume),
        duration(length),click(tick),limit(limiter),echo(size_t(b*.75)){}
    // For constant levels keep channel routing outside the sample loop.
    // Only unfiltered synths and already processed external buffers qualify.
    template<bool delay,bool reverb>
    void route(const Lane& lane,int n,double l,double r){
        const double scale=lane.external?1.:lane.gain*lane.bus;
        for(int j=0;j<n;j++){
            const double x=lane.input[j]*scale;
            left[j]+=x*l;
            right[j]+=x*r;
            if(delay)delayIn[j]+=x*lane.send;
            if(reverb)roomIn[j]+=x*lane.space;
        }
    }
    void run(Frame frame,jshort* out,int n){
        std::fill_n(left.begin(),n,0);std::fill_n(right.begin(),n,0);
        std::fill_n(delayIn.begin(),n,0);std::fill_n(roomIn.begin(),n,0);
        for(auto& ptr:lanes){
            auto& lane=*ptr;
            if(!lane.enabled)continue;
            if(lane.external){require(lane.received==n);lane.received=0;}
            else if(frame!=next){lane.cursor=0;lane.active.clear();lane.seed=17835;}
            if(!lane.external)lane.melody(frame,n);
            if(lane.curves[1].empty()&&lane.curves[2].empty()&&lane.curves[3].empty()){
                double p=.5+.5*lane.balance,l=pan(1-p),r=pan(p);
                if(lane.external||(lane.curves[0].empty()&&lane.cut==1)){
                    if(lane.send!=0){
                        if(lane.space!=0)route<true,true>(lane,n,l,r);
                        else route<true,false>(lane,n,l,r);
                    }else if(lane.space!=0)route<false,true>(lane,n,l,r);
                    else route<false,false>(lane,n,l,r);
                    continue;
                }
                for(int j=0;j<n;j++){
                    double x=lane.sample(j,frame+j,duration);
                    left[j]+=x*l;right[j]+=x*r;
                    if(lane.send!=0)delayIn[j]+=x*lane.send;
                    if(lane.space!=0)roomIn[j]+=x*lane.space;
                }
                continue;
            }
            for(int j=0;j<n;j++){
                Frame stamp=frame+j;
                double x=lane.sample(j,stamp,duration);
                double p=.5+.5*lane.param(1,lane.balance,stamp,duration);
                left[j]+=x*pan(1-p);right[j]+=x*pan(p);
                delayIn[j]+=x*lane.param(2,lane.send,stamp,duration);
                roomIn[j]+=x*lane.param(3,lane.space,stamp,duration);
            }
        }
        for(int j=0;j<n;j++){
            double wet=echo[d],a=room[r],b=diffuse[f];
            echo[d]=delayIn[j]+.39*wet;room[r]=roomIn[j]+.43*a-.44*b;
            diffuse[f]=roomIn[j]+.44*a+.43*b;
            if(++r==2269)r=0;
            if(++d==int(echo.size()))d=0;
            if(++f==1607)f=0;
            double l=(left[j]+.55*wet+.31*a)*master,rr=(right[j]+.44*wet+.31*b)*master;
            if(click){
                auto k=Frame(std::floor((frame+j)/beat+.5));
                double dt=frame+j-k*beat;
                if(dt>=0&&dt<1200){
                    double v=.25*std::sin(dt*(k%4==0?.24:.16))*std::exp(-dt/260);
                    l+=v;rr+=v;
                }
            }
            double level=std::max(std::abs(l),std::abs(rr));
            if(limit&&(level>.94||reduction<1))reduction=std::min(reduction+(1-reduction)*.0003,.94/std::max(.94,level));
            out[2*j]=jshort(std::clamp(l*reduction,-1.,1.)*32767);
            out[2*j+1]=jshort(std::clamp(rr*reduction,-1.,1.)*32767);
        }
        next=frame+n;
    }
};
}
extern "C" JNIEXPORT jlong JNICALL Java_p_rhit_LiveMix_create(JNIEnv* env,jclass,jdouble beat,jlong duration,
        jdouble master,jboolean click,jboolean limit){
    try{
        require(beat>=10000&&beat<=96000&&duration>0&&std::isfinite(master));
        return reinterpret_cast<jlong>(new Mix(beat,duration,master,click,limit));
    }catch(const std::exception& e){fail(env,e.what());return 0;}
}
extern "C" JNIEXPORT void JNICALL Java_p_rhit_LiveMix_lane(JNIEnv* env,jclass,jlong handle,jdoubleArray settings,
        jdoubleArray events,jobjectArray curves){
    try{
        require(handle&&settings&&events&&curves&&env->GetArrayLength(settings)==10&&env->GetArrayLength(curves)==4);
        double p[10];
        env->GetDoubleArrayRegion(settings,0,10,p);
        auto lane=std::make_unique<Lane>(p);
        auto count=env->GetArrayLength(events);
        require(count%5==0);
        if(count){
            std::vector<double> data(count);
            env->GetDoubleArrayRegion(events,0,count,data.data());
            if(env->ExceptionCheck())return;
            lane->notes.reserve(count/5);lane->active.reserve(count/5);
            for(int i=0;i<count;i+=5){
                require(data[i]>=0&&data[i]<1e15&&data[i+1]>0&&data[i+1]<1e15&&
                    data[i+2]>=0&&data[i+2]<=127&&data[i+3]>0&&data[i+3]<13000&&std::isfinite(data[i+4]));
                lane->notes.push_back({Frame(data[i]),Frame(data[i+1]),int(data[i+2]),data[i+3],data[i+4]});
            }
        }
        for(int k=0;k<4;k++){
            auto values=static_cast<jdoubleArray>(env->GetObjectArrayElement(curves,k));
            if(env->ExceptionCheck())return;
            if(values){
                auto& curve=lane->curves[k];
                curve.resize(env->GetArrayLength(values));
                if(!curve.empty())env->GetDoubleArrayRegion(values,0,curve.size(),curve.data());
                env->DeleteLocalRef(values);
                if(env->ExceptionCheck())return;
            }
        }
        reinterpret_cast<Mix*>(handle)->lanes.push_back(std::move(lane));
    }catch(const std::exception& e){fail(env,e.what());}
}
extern "C" JNIEXPORT void JNICALL Java_p_rhit_LiveMix_supply(JNIEnv* env,jclass,jlong handle,jint i,jdoubleArray data,jint n){
    try{
        require(handle&&data&&n>0&&n<=block&&n<=env->GetArrayLength(data));
        auto& lane=*reinterpret_cast<Mix*>(handle)->lanes.at(i);
        require(lane.external);
        env->GetDoubleArrayRegion(data,0,n,lane.input.data());
        lane.received=n;
    }catch(const std::exception& e){fail(env,e.what());}
}
extern "C" JNIEXPORT void JNICALL Java_p_rhit_LiveMix_render(JNIEnv* env,jclass,jlong handle,jlong frame,jshortArray dst,jint n){
    try{
        require(handle&&dst&&frame>=0&&frame<1000000000000000LL&&n>0&&n<=block&&2*n<=env->GetArrayLength(dst));
        jshort out[block*2];
        reinterpret_cast<Mix*>(handle)->run(frame,out,n);
        env->SetShortArrayRegion(dst,0,2*n,out);
    }catch(const std::exception& e){fail(env,e.what());}
}
extern "C" JNIEXPORT void JNICALL Java_p_rhit_LiveMix_destroy(JNIEnv*,jclass,jlong handle){
    delete reinterpret_cast<Mix*>(handle);
}
