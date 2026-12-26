// SPDX-License-Identifier: GPL-3.0-or-later
// Linux JACK client. The RT callback neither allocates nor waits on USB.
#include <jack/jack.h>
#include <jack/ringbuffer.h>
#include <arpa/inet.h>
#include <sys/socket.h>
#include <unistd.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <thread>

static jack_port_t *input,*left,*right;
static jack_ringbuffer_t *toPhone,*fromPhone;
static std::atomic<bool> active{false};
static std::atomic<unsigned> drops{0};
static int process(jack_nframes_t count,void*) {
    auto *in=static_cast<float*>(jack_port_get_buffer(input,count));
    auto *l=static_cast<float*>(jack_port_get_buffer(left,count));
    auto *r=static_cast<float*>(jack_port_get_buffer(right,count));
    bool capture=active.load(std::memory_order_relaxed);
    for(unsigned i=0;i<count;) {
        unsigned frames=std::min(512u,count-i);
        int16_t stereo[1024]{},mono[512];
        if(capture)jack_ringbuffer_read(fromPhone,reinterpret_cast<char*>(stereo),frames*4);
        for(unsigned j=0;j<frames;j++){
            l[i+j]=stereo[2*j]/32768.f;
            r[i+j]=stereo[2*j+1]/32768.f;
            mono[j]=int16_t(std::clamp(in[i+j],-1.f,1.f)*32767.f);
        }
        if(capture) {
            if(jack_ringbuffer_write_space(toPhone)>=frames*2)
                jack_ringbuffer_write(toPhone,reinterpret_cast<const char*>(mono),frames*2);
            else drops++;
        }
        i+=frames;
    }
    return 0;
}
static bool transfer(int sock,char* data,size_t count,bool write) {
    while(count){
        ssize_t n=write?send(sock,data,count,MSG_NOSIGNAL):recv(sock,data,count,0);
        if(n<=0)return false;
        data+=n;count-=n;
    }
    return true;
}
int main() {
    uint16_t endian=1;
    if(*reinterpret_cast<char*>(&endian)!=1)return 1;
    jack_status_t status{};
    auto *client=jack_client_open("RHit",JackNoStartServer,&status);
    if(!client){fprintf(stderr,"Start JACK or PipeWire JACK first.\n");return 1;}
    if(jack_get_sample_rate(client)!=48000){fprintf(stderr,"Set the graph to 48000 Hz.\n");return 1;}
    toPhone=jack_ringbuffer_create(32768);
    fromPhone=jack_ringbuffer_create(65536);
    input=jack_port_register(client,"record",JACK_DEFAULT_AUDIO_TYPE,JackPortIsInput,0);
    left=jack_port_register(client,"mix_L",JACK_DEFAULT_AUDIO_TYPE,JackPortIsOutput,0);
    right=jack_port_register(client,"mix_R",JACK_DEFAULT_AUDIO_TYPE,JackPortIsOutput,0);
    if(!toPhone||!fromPhone||!input||!left||!right||jack_set_process_callback(client,process,nullptr)
        ||jack_activate(client))return 1;
    int listener=socket(AF_INET,SOCK_STREAM,0),yes=1;
    sockaddr_in addr{};
    addr.sin_family=AF_INET;addr.sin_port=htons(39841);addr.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
    setsockopt(listener,SOL_SOCKET,SO_REUSEADDR,&yes,sizeof(yes));
    if(bind(listener,reinterpret_cast<sockaddr*>(&addr),sizeof(addr))||listen(listener,1)){
        perror("R.Hit link");return 1;
    }
    fprintf(stderr,"Ready: %s, 48000 Hz. Connect from the R.Hit menu.\n",jack_get_client_name(client));
    int sock=accept(listener,nullptr,nullptr);close(listener);
    if(sock<0)return 1;
    char greeting[]="RHIT4801",reply[8];
    timeval timeout{5,0};
    setsockopt(sock,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout));
    setsockopt(sock,SOL_SOCKET,SO_SNDTIMEO,&timeout,sizeof(timeout));
    if(!transfer(sock,reply,8,false)||memcmp(greeting,reply,8)||!transfer(sock,greeting,8,true))return 1;
    timeout.tv_sec=0;
    setsockopt(sock,SOL_SOCKET,SO_RCVTIMEO,&timeout,sizeof(timeout));
    active=true;
    std::thread sender([&](){
        char pcm[1024];
        while(active) {
            if(jack_ringbuffer_read_space(toPhone)<sizeof(pcm)) {
                std::this_thread::sleep_for(std::chrono::milliseconds(2));continue;
            }
            jack_ringbuffer_read(toPhone,pcm,sizeof(pcm));
            if(!transfer(sock,pcm,sizeof(pcm),true))break;
        }
        active=false;shutdown(sock,SHUT_RDWR);
    });
    char block[2048];
    while(active && transfer(sock,block,sizeof(block),false)){
        if(jack_ringbuffer_write_space(fromPhone)>=sizeof(block))
            jack_ringbuffer_write(fromPhone,block,sizeof(block));
        else drops++;
    }
    active=false;
    shutdown(sock,SHUT_RDWR);sender.join();close(sock);
    jack_deactivate(client);jack_client_close(client);
    jack_ringbuffer_free(toPhone);jack_ringbuffer_free(fromPhone);
    fprintf(stderr,"Disconnected. Overflow blocks: %u\n",drops.load());
}
