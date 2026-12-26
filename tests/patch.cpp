// SPDX-License-Identifier: GPL-3.0-or-later
// Test only. Use independent JACK clients so the graph has no feedback cycle.
// The production RHit output feeds one client. The other returns its PCM to RHit.
#include <jack/jack.h>
#include <jack/ringbuffer.h>
#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <thread>

static jack_port_t *sink, *source;
static jack_ringbuffer_t *queue;
static unsigned long long discarded;

static int receive(jack_nframes_t frames,void*) {
    auto *pcm=static_cast<const char*>(jack_port_get_buffer(sink,frames));
    size_t bytes=frames*sizeof(float);
    if(jack_ringbuffer_write_space(queue)>=bytes)jack_ringbuffer_write(queue,pcm,bytes);
    else discarded++;
    return 0;
}

static int sendBack(jack_nframes_t frames,void*) {
    auto *pcm=static_cast<char*>(jack_port_get_buffer(source,frames));
    size_t bytes=frames*sizeof(float);
    size_t used=jack_ringbuffer_read(queue,pcm,std::min(bytes,jack_ringbuffer_read_space(queue)));
    std::memset(pcm+used,0,bytes-used);
    return 0;
}

int main(){
    auto *reader=jack_client_open("RHitTestReceive",JackNoStartServer,nullptr);
    auto *writer=jack_client_open("RHitTestReturn",JackNoStartServer,nullptr);
    if(!reader||!writer||jack_get_sample_rate(reader)!=48000||jack_get_sample_rate(writer)!=48000)return 1;
    queue=jack_ringbuffer_create(65536);
    sink=jack_port_register(reader,"in",JACK_DEFAULT_AUDIO_TYPE,JackPortIsInput,0);
    source=jack_port_register(writer,"out",JACK_DEFAULT_AUDIO_TYPE,JackPortIsOutput,0);
    if(!queue||!sink||!source||jack_set_process_callback(reader,receive,nullptr)||
       jack_set_process_callback(writer,sendBack,nullptr)||jack_activate(reader)||jack_activate(writer))return 1;
    // PipeWire publishes ports to other graph clients asynchronously.
    for(int i=0;i<100;i++){
        if(jack_port_by_name(reader,"RHit:mix_L")&&jack_port_by_name(writer,"RHit:record"))break;
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
    }
    if(jack_connect(reader,"RHit:mix_L",jack_port_name(sink))||
       jack_connect(writer,jack_port_name(source),"RHit:record"))return 1;
    puts("Separate receive and return clients connected");
    fflush(stdout);
    std::getchar();
    jack_deactivate(reader);
    jack_deactivate(writer);
    jack_client_close(reader);
    jack_client_close(writer);
    jack_ringbuffer_free(queue);
    printf("Test relay discarded blocks: %llu\n",discarded);
    return discarded!=0;
}
