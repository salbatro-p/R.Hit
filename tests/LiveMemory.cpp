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

int main(){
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
