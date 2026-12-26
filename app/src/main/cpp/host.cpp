// SPDX-License-Identifier: GPL-3.0-or-later
// Only the three paired, signed Android binaries are eligible for loading.
#include <jni.h>
#include <dlfcn.h>
#include <algorithm>
#include <cmath>
#include <cstring>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
#include "lv2/lv2.h"
#include "lv2/urid.h"
#include "lv2/atom.h"
#include "lv2/options.h"
#include "lv2/buf-size.h"
#include "clap/entry.h"
#include "clap/plugin-factory.h"
#include "clap/ext/params.h"
#include "travesty/audio_processor.h"
#include "travesty/component.h"
#include "travesty/factory.h"

namespace {
constexpr unsigned block=512;
void require(bool ok,const char* reason) {
    if(!ok) throw std::runtime_error(reason);
}
void* library(const char* file) {
    void* ret=dlopen(file,RTLD_LOCAL|RTLD_NOW);
    if(!ret) throw std::runtime_error(dlerror());
    return ret;
}
template<class T>T symbol(void* module,const char* name) {
    auto ptr=reinterpret_cast<T>(dlsym(module,name));
    require(ptr!=nullptr,name);
    return ptr;
}
struct Audio {
    float samples[2][block]{};
    float* channels[2]{samples[0],samples[1]};
};
struct Effect {
    Audio in,out;
    float wet=1;
    virtual ~Effect()=default;
    virtual void run(int frames)=0;
};

struct Eq final:Effect {
    const LV2_Descriptor* descriptor=nullptr;
    LV2_Handle instance=nullptr;
    std::vector<std::string> uris;
    static LV2_URID map(void* ctx,const char* uri) {
        auto& list=static_cast<Eq*>(ctx)->uris;
        auto it=std::find(list.begin(),list.end(),uri);
        if(it!=list.end()) return 1+(it-list.begin());
        list.emplace_back(uri);
        return list.size();
    }
    LV2_URID_Map mapper{this,map};
    float controls[6]={0,0,0,0,440,1000};
    void init(const double* p) {
        static void* module=library("librhiteq.so");
        descriptor=symbol<const LV2_Descriptor*(*)(uint32_t)>(module,"lv2_descriptor")(0);
        require(descriptor && !std::strcmp(descriptor->URI,"http://distrho.sf.net/plugins/3BandEQ"),"LV2 descriptor");
        for(int i=0;i<3;i++)controls[i]=float(p[i]);
        int maxFrames=block;
        LV2_Options_Option options[]={{LV2_OPTIONS_INSTANCE,0,map(this,LV2_BUF_SIZE__maxBlockLength),
            sizeof(maxFrames),map(this,LV2_ATOM__Int),&maxFrames},{}};
        LV2_Feature opts{LV2_OPTIONS__options,options},feature{LV2_URID__map,&mapper};
        const LV2_Feature* features[]={&opts,&feature,nullptr};
        instance=descriptor->instantiate(descriptor,48000,"./",features);
        require(instance,"LV2 instantiate");
        for(int i=0;i<2;i++) {
            descriptor->connect_port(instance,i,in.channels[i]);
            descriptor->connect_port(instance,i+2,out.channels[i]);
        }
        for(int i=0;i<6;i++) descriptor->connect_port(instance,4+i,&controls[i]);
        if(descriptor->activate) descriptor->activate(instance);
    }
    void run(int frames) override {descriptor->run(instance,frames);}
    ~Eq() override {
        if(!instance)return;
        if(descriptor->deactivate)descriptor->deactivate(instance);
        descriptor->cleanup(instance);
    }
};

struct Force final:Effect {
    const clap_plugin_t* plugin=nullptr;
    bool active=false,processing=false;
    static void noop(const clap_host_t*) {}
    clap_host_t host{CLAP_VERSION,nullptr,"R.Hit","R.Hit","https://github.com/salbatro-p/R.Hit","0.2",
        [](const clap_host_t*,const char*)->const void*{return nullptr;},noop,noop,noop};
    clap_input_events_t inputEvents{nullptr,[](const clap_input_events_t*)->uint32_t{return 0;},
        [](const clap_input_events_t*,uint32_t)->const clap_event_header_t*{return nullptr;}};
    clap_output_events_t outputEvents{nullptr,[](const clap_output_events_t*,const clap_event_header_t*){return false;}};
    void init(const double* p) {
        static auto factory=[](){
            auto entry=symbol<const clap_plugin_entry_t*>(library("librhitforce.so"),"clap_entry");
            require(entry->init("librhitforce.so"),"CLAP entry");
            return static_cast<const clap_plugin_factory_t*>(entry->get_factory(CLAP_PLUGIN_FACTORY_ID));
        }();
        require(factory && factory->get_plugin_count(factory),"CLAP factory");
        auto info=factory->get_plugin_descriptor(factory,0);
        plugin=factory->create_plugin(factory,&host,info->id);
        require(plugin && plugin->init(plugin),"CLAP init");
        wet=float(p[3]);
        auto params=static_cast<const clap_plugin_params_t*>(plugin->get_extension(plugin,CLAP_EXT_PARAMS));
        clap_param_info_t shape{};
        require(params && params->get_info(plugin,0,&shape),"CLAP shape");
        clap_event_param_value_t event{};
        event.header={sizeof(event),0,CLAP_CORE_EVENT_SPACE_ID,CLAP_EVENT_PARAM_VALUE,0};
        event.param_id=shape.id; event.cookie=shape.cookie; event.value=p[4];
        event.note_id=event.port_index=event.channel=event.key=-1;
        clap_input_events_t list{&event,[](const clap_input_events_t*)->uint32_t{return 1;},
            [](const clap_input_events_t* q,uint32_t)->const clap_event_header_t*{
                return &static_cast<const clap_event_param_value_t*>(q->ctx)->header;
            }};
        params->flush(plugin,&list,&outputEvents);
        active=plugin->activate(plugin,48000,1,block);
        require(active,"CLAP activate");
        processing=plugin->start_processing(plugin);
        require(processing,"CLAP start");
    }
    void run(int frames) override {
        clap_audio_buffer_t a{in.channels,nullptr,2,0,0},b{out.channels,nullptr,2,0,0};
        clap_process_t data{};
        data.steady_time=-1; data.frames_count=frames;
        data.audio_inputs=&a; data.audio_outputs=&b;
        data.audio_inputs_count=data.audio_outputs_count=1;
        data.in_events=&inputEvents; data.out_events=&outputEvents;
        require(plugin->process(plugin,&data)!=CLAP_PROCESS_ERROR,"CLAP process");
    }
    ~Force() override {
        if(processing)plugin->stop_processing(plugin);
        if(active)plugin->deactivate(plugin);
        if(plugin)plugin->destroy(plugin);
    }
};

struct Verb final:Effect {
    v3_plugin_factory** factory=nullptr;
    v3_component** component=nullptr;
    v3_audio_processor** processor=nullptr;
    bool initialized=false,active=false,processing=false;
    void init(const double* p) {
        wet=float(p[5]);
        static auto getFactory=[](){
            auto module=library("librhitverb.so");
            require(symbol<bool(*)(void*)>(module,"ModuleEntry")(module),"VST3 entry");
            return symbol<v3_plugin_factory**(*)()>(module,"GetPluginFactory");
        }();
        factory=getFactory();
        require(factory,"VST3 factory");
        v3_class_info info{};
        require(v3_cpp_obj(factory)->get_class_info(factory,0,&info)==V3_OK,"VST3 class");
        require(v3_cpp_obj(factory)->create_instance(factory,info.class_id,v3_component_iid,
            reinterpret_cast<void**>(&component))==V3_OK,"VST3 instance");
        initialized=v3_cpp_obj_initialize(component,nullptr)==V3_OK;
        require(initialized,"VST3 initialize");
        require(v3_cpp_obj_query_interface(component,v3_audio_processor_iid,&processor)==V3_OK,"VST3 processor");
        v3_process_setup setup{V3_REALTIME,V3_SAMPLE_32,block,48000};
        require(v3_cpp_obj(processor)->setup_processing(processor,&setup)==V3_OK,"VST3 setup");
        for(int bus:{V3_INPUT,V3_OUTPUT})
            require(v3_cpp_obj(component)->activate_bus(component,V3_AUDIO,bus,0,1)==V3_OK,"VST3 bus");
        active=v3_cpp_obj(component)->set_active(component,1)==V3_OK;
        require(active,"VST3 activate");
        processing=v3_cpp_obj(processor)->set_processing(processor,1)==V3_OK;
        require(processing,"VST3 start");
    }
    void run(int frames) override {
        v3_audio_bus_buffers a{2,0,{in.channels}},b{2,0,{out.channels}};
        // MVerb exposes no outgoing automation. Supply an empty parameter
        // list for hosts that don't route processor feedback.
        struct Empty {v3_funknown base;v3_param_changes changes;};
        Empty empty{{}, {
            [](void*)->int32_t{return 0;},
            [](void*,int32_t)->v3_param_value_queue**{return nullptr;},
            [](void*,const v3_param_id*,int32_t*)->v3_param_value_queue**{return nullptr;}
        }};
        auto params=reinterpret_cast<v3_param_changes*>(&empty);
        v3_process_data data{V3_REALTIME,V3_SAMPLE_32,frames,1,1,&a,&b,nullptr,&params};
        require(v3_cpp_obj(processor)->process(processor,&data)==V3_OK,"VST3 process");
    }
    ~Verb() override {
        if(processing)v3_cpp_obj(processor)->set_processing(processor,0);
        if(active)v3_cpp_obj(component)->set_active(component,0);
        if(processor)v3_cpp_obj_unref(processor);
        if(initialized)v3_cpp_obj_terminate(component);
        if(component)v3_cpp_obj_unref(component);
        if(factory)v3_cpp_obj_unref(factory);
    }
};

struct Rack {
    std::vector<std::unique_ptr<Effect>> chain;
    template<class T> void add(const double* p) {
        auto effect=std::make_unique<T>();
        effect->init(p);
        chain.push_back(std::move(effect));
    }
    explicit Rack(const double* p) {
        if(p[0] || p[1] || p[2])add<Eq>(p);
        if(p[3]>0)add<Force>(p);
        if(p[5]>0)add<Verb>(p);
    }
    void process(double* data,int n) {
        for(auto& e:chain) {
            for(int i=0;i<n;i++)e->in.samples[0][i]=e->in.samples[1][i]=float(data[i]);
            e->run(n);
            for(int i=0;i<n;i++) {
                double sample=.5*(e->out.samples[0][i]+e->out.samples[1][i]);
                if(std::isfinite(sample))data[i]+=e->wet*(sample-data[i]);
            }
        }
    }
};
}
extern "C" JNIEXPORT jlong JNICALL Java_p_rhit_Rack_open(JNIEnv* env,jclass,jdoubleArray options) {
    try {
        double p[6];
        require(env->GetArrayLength(options)==6,"Rack settings");
        env->GetDoubleArrayRegion(options,0,6,p);
        return reinterpret_cast<jlong>(new Rack(p));
    } catch(const std::exception& e) {
        env->ThrowNew(env->FindClass("java/io/IOException"),e.what());return 0;
    }
}
extern "C" JNIEXPORT void JNICALL Java_p_rhit_Rack_process(JNIEnv* env,jclass,jlong handle,jdoubleArray data,jint n) {
    try {
        require(handle && n>0 && n<=block && n<=env->GetArrayLength(data),"Invalid block");
        double samples[block];
        env->GetDoubleArrayRegion(data,0,n,samples);
        reinterpret_cast<Rack*>(handle)->process(samples,n);
        env->SetDoubleArrayRegion(data,0,n,samples);
    } catch(const std::exception& e) {
        env->ThrowNew(env->FindClass("java/io/IOException"),e.what());
    }
}
extern "C" JNIEXPORT void JNICALL Java_p_rhit_Rack_destroy(JNIEnv*,jclass,jlong handle) {
    delete reinterpret_cast<Rack*>(handle);
}
