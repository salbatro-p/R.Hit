"""Validate dynamic linking prerequisites against NDK stubs for minSdk 26."""
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile
from functools import lru_cache
import os, re, subprocess

android=Path(os.environ["ANDROID_HOME"])
ndk=Path(os.getenv("ANDROID_NDK_HOME",android/"ndk/28.2.13676358"))
toolchain=ndk/"toolchains/llvm/prebuilt/linux-x86_64"
abis={"arm64-v8a":"aarch64-linux-android", "armeabi-v7a":"arm-linux-androideabi",
      "x86_64":"x86_64-linux-android", "x86":"i686-linux-android"}
entry_points={
    "rhithost":{"Java_p_rhit_Rack_"+op for op in ("open","process","destroy")} |
               {"Java_p_rhit_LiveMix_"+op for op in ("create","lane","supply","render","destroy")},
    "rhiteq":{"lv2_descriptor"}, "rhitforce":{"clap_entry"},
    "rhitverb":{"GetPluginFactory"}, "rhitara":{"Java_p_rhit_Slices_render","clap_entry"},
    "tensorflowlite_jni":{"Java_org_tensorflow_lite_NativeInterpreterWrapper_allocateTensors"}
}
def elf(path,option):
    return subprocess.check_output([toolchain/"bin/llvm-readelf",option,"--wide",path],text=True)

@lru_cache(None)
def symbols(path):
    exported=set()
    required=set()
    for line in elf(path,"--dyn-syms").splitlines():
        cols=line.split()
        if len(cols)<8 or cols[4] not in ("GLOBAL","WEAK"):
            continue
        name=cols[7].partition("@")[0]
        if cols[6]!="UND":
            exported.add(name)
        elif cols[4]=="GLOBAL":
            required.add(name)
    return exported, required

with TemporaryDirectory() as tmp, ZipFile("dist/R.Hit.apk") as apk:
    for abi,arch in abis.items():
        base=toolchain/"sysroot/usr/lib"/arch/"26"
        checks=0
        for lib,needed in entry_points.items():
            path=Path(apk.extract("lib/"+abi+"/lib"+lib+".so",tmp))
            exports,imports=symbols(path)
            assert exports >= needed,(abi,lib,needed-exports)
            deps=re.findall(r"\(NEEDED\).*?\[([\w.]+)\]",elf(path,"--dynamic"))
            assert deps and imports
            provided=set.union(*(symbols(base/name)[0] for name in deps))
            assert imports<=provided, (abi,lib,"Unavailable at API 26",sorted(imports-provided))
            checks+=len(imports)
        print(abi,"all JNI and plug-in entry points found,",checks,"strong imports resolved by symbol name at API 26")
