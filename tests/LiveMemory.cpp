// SPDX-License-Identifier: GPL-3.0-or-later
// Standalone test of the shipping mix loop without the JVM or AudioTrack.
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <new>
#include "../app/src/main/cpp/live.cpp"

static size_t allocations=0;
void* operator new(size_t n){
    ++allocations;
    if(void* p=std::malloc(n?n:1))return p;
    throw std::bad_alloc();
}
void* operator new[](size_t n){return ::operator new(n);}
void operator delete(void* p) noexcept {std::free(p);}
void operator delete[](void* p) noexcept {std::free(p);}
void operator delete(void* p,size_t) noexcept {std::free(p);}
void operator delete[](void* p,size_t) noexcept {std::free(p);}

static void checkSpans(){
    double settings[]={1,0,0,1,.8,1,0,.1,.2,1};
    for(int type:{1,5}){
        settings[3]=type;
        Lane lane(settings);
        double largest=0;
        size_t checked=0;
        const Frame bound=Frame(1)<<24;
        for(int pitch=0;pitch<128;pitch++){
            double freq=440*std::exp2((pitch-69)/12.);
            for(Frame age:{Frame(0),Frame(239),Frame(240),Frame(241),Frame(3000),Frame(57301),
                            Frame(970003),bound-512,bound-511,Frame(1)<<34}){
                for(int n:{1,31,32,189,511,512}){
                    for(int release:{0,898,899,4000}){
                        Note note{0,age+n+release,pitch,freq,.87};
                        Buffer b;
                        b.fill(-.25);
                        const auto before=allocations;
                        lane.accumulate(note,age,b.data(),n);
                        assert(allocations==before);
                        for(int j=0;j<n;j++){
                            const double direct=-.25+note.level*lane.tone(note,age+j);
                            assert(std::isfinite(b[j]));
                            largest=std::max(largest,std::abs(b[j]-direct));
                            checked++;
                        }
                        for(int j=n;j<block;j++)assert(b[j]==-.25);
                    }
                }
            }
        }
        std::printf("%s: 128 pitches, %zu samples, maximum absolute error %.12g\n",
                    type==1?"Bass":"Keys",checked,largest);
        assert(largest<1e-8);
    }
    // The kit must advance its shared noise in the same order when a hit
    // starts, when a voice is removed, and when the transient cache runs out.
    settings[2]=1;
    settings[3]=-1;
    Lane kit(settings),scalar(settings);
    for(int j=0;j<48;j++){
        int pitches[]={36,38,42,46};
        kit.notes.push_back({j*147L,j%5==0?1:j%7==0?16388:750,pitches[j%4],440.,.8});
    }
    scalar.notes=kit.notes;
    for(auto* lane:{&kit,&scalar})lane->active.reserve(lane->notes.size());
    size_t checked=0;
    for(Frame start:{Frame(0),Frame(1),Frame(3900),Frame(17011),Frame(1)<<34}){
        kit.cursor=scalar.cursor=0;
        kit.seed=scalar.seed=17835;
        kit.active.clear();scalar.active.clear();
        for(int i=0;i<65;i++){
            int n=i%3==0?137:512;
            kit.melody(start,n);
            for(int j=0;j<n;j++){
                assert(kit.input[j]==scalar.voices(start+j));
                checked++;
            }
            assert(kit.seed==scalar.seed&&kit.active==scalar.active&&kit.cursor==scalar.cursor);
            start+=n;
        }
    }
    std::printf("Kit scheduling: %zu exact samples, overlapping drum order and noise verified\n",checked);
}

static void checkVoices(){
    double settings[]={1,0,0,4,.8,1,0,.1,.2,1};
    Lane pad(settings);
    double error=0;
    size_t samples=0;
    constexpr Frame bound=Frame(1)<<24;
    for(int pitch=0;pitch<128;pitch++){
        const double freq=440*std::exp2((pitch-69)/12.);
        for(Frame age:{Frame(0),Frame(2599),Frame(2600),Frame(3333),Frame(48000),
                       Frame(400001),bound-512,bound-511,Frame(1)<<34}){
            for(int n:{1,31,32,71,511,512}){
                for(int release:{0,898,899,3000}){
                    Note note{0,age+n+release,pitch,freq,.81};
                    Buffer sum{};
                    const size_t before=allocations;
                    pad.accumulate(note,age,sum.data(),n);
                    assert(allocations==before);
                    for(int i=0;i<n;i++){
                        double direct=pad.tone(note,age+i)*note.level;
                        assert(std::isfinite(sum[i]));
                        error=std::max(error,std::abs(sum[i]-direct));
                        samples++;
                    }
                    for(int i=n;i<block;i++)assert(sum[i]==0);
                }
            }
        }
    }
    std::printf("Pad: 128 pitches, %zu samples, maximum absolute error %.12g\n",samples,error);
    assert(error<1e-8);
    // Compare the block path with the scalar scheduler. Include simultaneous
    // starts and releases, seeks and single-sample notes.
    size_t scheduled=0;
    for(int type=0;type<6;type++){
        settings[3]=type;
        Lane scalar(settings),grouped(settings);
        for(int j=0;j<70;j++){
            Frame start=(j/3)*31;
            scalar.notes.push_back({start,j%4==0?1:j%4==1?31:j%4==2?66:4500,60,261.6255653,.4});
        }
        grouped.notes=scalar.notes;
        for(auto* lane:{&scalar,&grouped})lane->active.reserve(lane->notes.size());
        for(Frame start:{Frame(0),Frame(3000),Frame(31),Frame(5100)}){
            scalar.cursor=grouped.cursor=0;
            scalar.active.clear();grouped.active.clear();
            Frame frame=start;
            for(int n:{1,31,32,512,511,122,125,512,512,512,512,512}){
                grouped.melody(frame,n);
                for(int j=0;j<n;j++){
                    assert(std::abs(scalar.voices(frame+j)-grouped.input[j])<1e-8);
                    scheduled++;
                }
                assert(grouped.cursor==scalar.cursor&&grouped.active==scalar.active);
                frame+=n;
            }
        }
    }
    std::printf("Scheduling: 6 instruments, %zu samples, note order and seeks verified\n",scheduled);
    settings[2]=1;
    Lane kit(settings);
    uint32_t seed=17835;
    for(int age=0;age<Drums::frames+512;age++){
        double t=age/48000.;
        for(int pitch:{36,38,42,46}){
            seed=seed*1664525u+1013904223u;
            double noise=static_cast<int32_t>(seed)/2147483648.;
            double direct=pitch==36?.87*tables.oscillator(cycle(52*t+1.45*(1-tables.decay(36*t))))*tables.decay(13*t):
                    pitch==38?(.54*noise+.28*tables.oscillator(cycle(184*t)))*tables.decay(19*t):
                    pitch==46?noise*.25*tables.decay(14*t):noise*.33*tables.decay(70*t);
            double actual=kit.tone({0,100000,pitch,440,1},age);
            assert(actual==direct&&kit.seed==seed);
        }
    }
    std::printf("Drums: %d exact samples across cache boundary, noise sequence unchanged\n",
        (Drums::frames+512)*4);
}

int main(){
    checkSpans();
    checkVoices();
    constexpr Frame far=Frame(1)<<33;
    size_t rendered=0;
    uint64_t energy=0;
    for(int iteration=0;iteration<8;iteration++){
        Mix mixer(48000.*60/137,far+32768,.9,true,true);
        for(int i=0;i<64;i++){
            double settings[]={1,0,double(i%7==0),double(i%6),.06,.85,i/32.-1,.21,.11,.92};
            auto lane=std::make_unique<Lane>(settings);
            for(auto& curve:lane->curves)curve={.1,.75,.25};
            for(Frame start:{Frame(0),far}){
                for(int j=0;j<16;j++){
                    int pitch=36+j;
                    lane->notes.push_back({start,2800+31*j,pitch,440*std::exp2((pitch-69)/12.),.35});
                }
            }
            lane->active.reserve(lane->notes.size());
            mixer.lanes.push_back(std::move(lane));
        }
        const size_t initial=allocations;
        for(Frame start:{Frame(0),far,Frame(0)}){
            Frame frame=start;
            for(int n:{512,1,2,511,97,512,512,512,512,512}){
                jshort data[block*2+2]{};
                data[0]=42;data[2*n+1]=77;
                mixer.run(frame,data+1,n);
                assert(mixer.next==frame+n&&data[0]==42&&data[2*n+1]==77);
                for(int i=1;i<=2*n;i++){
                    assert(std::abs(int(data[i]))<=30802);
                    energy+=std::abs(int(data[i]));
                }
                frame+=n;rendered+=n;
            }
        }
        assert(initial==allocations);
    }
    assert(energy>0);
    std::printf("64 lanes, 1024 simultaneous voices, %zu stereo frames, 64-bit seeks, zero C++ new calls during rendering\n",rendered);
}
