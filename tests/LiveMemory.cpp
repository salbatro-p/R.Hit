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
