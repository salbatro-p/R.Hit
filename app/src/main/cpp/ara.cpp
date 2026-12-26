// SPDX-License-Identifier: GPL-3.0-or-later
// ARA2 document lifecycle adapted from Celemony MiniHost.c (Apache-2.0,
// copyright 2012-2025 Celemony Software GmbH). R.Hit supplies PCM, region
// ordering, sample-accurate transport, offline rendering and seam fades.
#include <jni.h>
#include <array>
#include <algorithm>
#include <cmath>
#include <mutex>
#include <vector>
#include <thread>
#include <stdexcept>
#include "ARA_API/ARACLAP.h"
using namespace ARA;

namespace {
std::mutex araMutex;
constexpr int rate=48000;
struct Clip {
    std::vector<short> data;
    static ARAAudioReaderHostRef reader(ARAAudioAccessControllerHostRef,ARAAudioSourceHostRef source,ARABool dbl) {
        return dbl ? nullptr : reinterpret_cast<ARAAudioReaderHostRef>(source);
    }
    static ARABool read(ARAAudioAccessControllerHostRef,ARAAudioReaderHostRef ref,
                        ARASamplePosition pos,ARASampleCount count,void* const buffers[]) {
        auto& pcm=reinterpret_cast<Clip*>(ref)->data;
        auto* out=static_cast<float*>(buffers[0]);
        for(ARASampleCount i=0;i<count;i++,pos++)
            out[i]=(pos>=0 && size_t(pos)<pcm.size())?pcm[pos]/32768.f:0.f;
        return kARATrue;
    }
};
const ARAAudioAccessControllerInterface accessAPI {
    ARA_IMPLEMENTED_STRUCT_SIZE(ARAAudioAccessControllerInterface,destroyAudioReader),
    Clip::reader,Clip::read,[](ARAAudioAccessControllerHostRef,ARAAudioReaderHostRef){}
};
// Single-use edit documents never request persistence.
const ARAArchivingControllerInterface archiveAPI {
    ARA_IMPLEMENTED_STRUCT_SIZE(ARAArchivingControllerInterface,getDocumentArchiveID),
    [](ARAArchivingControllerHostRef,ARAArchiveReaderHostRef)->ARASize{return 0;},
    [](ARAArchivingControllerHostRef,ARAArchiveReaderHostRef,ARASize,ARASize,ARAByte*)->ARABool{return kARAFalse;},
    [](ARAArchivingControllerHostRef,ARAArchiveWriterHostRef,ARASize,ARASize,const ARAByte*)->ARABool{return kARAFalse;},
    [](ARAArchivingControllerHostRef,float){},[](ARAArchivingControllerHostRef,float){},
    [](ARAArchivingControllerHostRef,ARAArchiveReaderHostRef)->ARAPersistentID{return nullptr;}
};
void noop(const clap_host_t*) {}
const clap_host_t host{CLAP_VERSION,nullptr,"R.Hit","R.Hit","https://github.com/salbatro-p/R.Hit","0.2",
    [](const clap_host_t*,const char*)->const void*{return nullptr;},noop,noop,noop};

bool process(const clap_plugin_t* plugin,std::vector<short>& output,const int sliceSize) {
    float buf[512]{},*ptr=buf;
    clap_audio_buffer_t bus{&ptr,nullptr,1,0,0};
    clap_event_transport_t transport{};
    transport.header.size=sizeof(transport);
    transport.header.type=CLAP_EVENT_TRANSPORT;
    transport.flags=CLAP_TRANSPORT_IS_PLAYING|CLAP_TRANSPORT_HAS_SECONDS_TIMELINE;
    clap_process_t data{};
    data.transport=&transport;
    data.audio_outputs=&bus;
    data.audio_outputs_count=1;
    if(!plugin->start_processing(plugin))return false;
    bool ok=true;
    for(int i=0;i<int(output.size());i+=512) {
        transport.song_pos_seconds=std::llround(double(i)*CLAP_SECTIME_FACTOR/rate);
        data.steady_time=i;
        data.frames_count=std::min(512,int(output.size())-i);
        if(plugin->process(plugin,&data)==CLAP_PROCESS_ERROR) {ok=false;break;}
        for(unsigned k=0;k<data.frames_count;k++){
            int at=(i+k)%sliceSize;
            float fade=std::min(1.f,std::min(at,sliceSize-at-1)/96.f);
            output[i+k]=short(std::clamp(std::round(buf[k]*32768*fade),-32768.f,32767.f));
        }
    }
    plugin->stop_processing(plugin);
    return ok;
}

bool reorder(Clip& clip,const std::vector<int>& order) {
    std::lock_guard<std::mutex> lock(araMutex);
    if(!clap_entry.init("librhitara.so"))return false;
    auto ara=static_cast<const clap_ara_factory_t*>(clap_entry.get_factory(CLAP_EXT_ARA_FACTORY));
    auto plugins=static_cast<const clap_plugin_factory_t*>(clap_entry.get_factory(CLAP_PLUGIN_FACTORY_ID));
    if(!ara || !plugins || !ara->get_factory_count(ara)) {clap_entry.deinit();return false;}
    auto factory=ara->get_ara_factory(ara,0);
    ARAInterfaceConfiguration cfg{ARA_IMPLEMENTED_STRUCT_SIZE(ARAInterfaceConfiguration,assertFunctionAddress),
        kARAAPIGeneration_2_0_Final,nullptr};
    factory->initializeARAWithConfiguration(&cfg);
    ARADocumentControllerHostInstance services{
        ARA_IMPLEMENTED_STRUCT_SIZE(ARADocumentControllerHostInstance,playbackControllerInterface),
        reinterpret_cast<ARAAudioAccessControllerHostRef>(&clip),&accessAPI,
        reinterpret_cast<ARAArchivingControllerHostRef>(&clip),&archiveAPI};
    ARADocumentProperties doc{kARADocumentPropertiesMinSize,"R.Hit slices"};
    auto controller=factory->createDocumentControllerWithDocument(&services,&doc);
    auto ref=controller->documentControllerRef;
    auto api=controller->documentControllerInterface;
    api->beginEditing(ref);
    ARAMusicalContextProperties music{ARA_IMPLEMENTED_STRUCT_SIZE(ARAMusicalContextProperties,color),"Session",0,nullptr};
    auto context=api->createMusicalContext(ref,reinterpret_cast<ARAMusicalContextHostRef>(&music),&music);
    ARARegionSequenceProperties track{ARA_IMPLEMENTED_STRUCT_SIZE(ARARegionSequenceProperties,color),"Take",0,context,nullptr};
    auto sequence=api->createRegionSequence(ref,reinterpret_cast<ARARegionSequenceHostRef>(&track),&track);
    ARAAudioSourceProperties src{kARAAudioSourcePropertiesMinSize,"Take","source",ARASampleCount(clip.data.size()),rate,1,kARAFalse};
    auto source=api->createAudioSource(ref,reinterpret_cast<ARAAudioSourceHostRef>(&clip),&src);
    ARAAudioModificationProperties change{kARAAudioModificationPropertiesMinSize,"Chop","chop"};
    auto mod=api->createAudioModification(ref,source,reinterpret_cast<ARAAudioModificationHostRef>(&change),&change);
    const int slice=int(clip.data.size()/order.size());
    const double seconds=double(slice)/rate;
    std::vector<ARAPlaybackRegionRef> regions(order.size());
    for(size_t i=0;i<order.size();i++) {
        ARAPlaybackRegionProperties region{ARA_IMPLEMENTED_STRUCT_SIZE(ARAPlaybackRegionProperties,color),
            kARAPlaybackTransformationNoChanges,order[i]*seconds,seconds,i*seconds,seconds,nullptr,sequence,"Slice",nullptr};
        regions[i]=api->createPlaybackRegion(ref,mod,reinterpret_cast<ARAPlaybackRegionHostRef>(&regions[i]),&region);
    }
    api->endEditing(ref);
    api->enableAudioSourceSamplesAccess(ref,source,kARATrue);
    auto plug=plugins->create_plugin(plugins,&host,ara->get_plugin_id(ara,0));
    bool ok=false;
    if(plug && plug->init(plug)) {
        auto extension=static_cast<const clap_ara_plugin_extension_t*>(plug->get_extension(plug,CLAP_EXT_ARA_PLUGINEXTENSION));
        auto bound=extension->bind_to_document_controller(plug,ref,kARAPlaybackRendererRole,kARAPlaybackRendererRole);
        auto render=bound->playbackRendererInterface;
        for(auto r:regions)render->addPlaybackRegion(bound->playbackRendererRef,r);
        if(plug->activate(plug,rate,1,512)){
            std::thread worker([&](){ok=process(plug,clip.data,slice);});
            worker.join();
            plug->deactivate(plug);
        }
        for(auto r:regions)render->removePlaybackRegion(bound->playbackRendererRef,r);
    }
    if(plug)plug->destroy(plug);
    api->enableAudioSourceSamplesAccess(ref,source,kARAFalse);
    api->beginEditing(ref);
    for(auto r:regions)api->destroyPlaybackRegion(ref,r);
    api->destroyAudioModification(ref,mod);
    api->destroyAudioSource(ref,source);
    api->destroyRegionSequence(ref,sequence);
    api->destroyMusicalContext(ref,context);
    api->endEditing(ref);
    api->destroyDocumentController(ref);
    factory->uninitializeARA();
    clap_entry.deinit();
    return ok;
}
}
extern "C" JNIEXPORT void JNICALL Java_p_rhit_Slices_render(JNIEnv* env,jclass,jshortArray samples,jintArray pattern) {
    try {
        int n=env->GetArrayLength(samples),k=env->GetArrayLength(pattern);
        if(k<2||k>16||n<k*192||n>rate*30||n%k) throw std::runtime_error("Invalid slice length");
        Clip clip;
        clip.data.resize(n);
        std::vector<int> order(k);
        env->GetShortArrayRegion(samples,0,n,clip.data.data());
        env->GetIntArrayRegion(pattern,0,k,order.data());
        for(int value:order) if(value<0||value>=k)throw std::runtime_error("Invalid region");
        if(!reorder(clip,order))throw std::runtime_error("ARA2 render failed");
        env->SetShortArrayRegion(samples,0,n,clip.data.data());
    } catch(const std::exception& e) {
        env->ThrowNew(env->FindClass("java/io/IOException"),e.what());
    }
}
