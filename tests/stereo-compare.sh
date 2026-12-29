#!/usr/bin/env bash
# Reproduce the missed right-channel signal with the previous source on the same JVM.
set -euo pipefail
cd "$(dirname "$0")/.."
base=51824d76f586d17623d9e5e98c0f23bed9497545
src=app/src/main/java/p/rhit
test -d build/tests/p/rhit || { echo 'Run tests/engine.sh first' >&2;exit 1; }
scratch=$(mktemp -d "$PWD/build/stereo.XXXXXXXX")
trap 'rm -rf "$scratch"' EXIT
cat > "$scratch/Bands.java" <<'JAVA'
package p.rhit;
import org.json.JSONArray;

public class Bands {
    static int maximum(boolean left,boolean invert){
        short[] pcm=new short[1024];
        for(int i=0;i<512;i++){
            short tone=(short)Math.round(16384*Math.cos(i*Math.PI/8));
            if(left)pcm[2*i]=tone;
            if(!left||invert)pcm[2*i+1]=invert?(short)-tone:tone;
        }
        DisplaySpectrum analyzer=new DisplaySpectrum();
        analyzer.offer(pcm,2);
        JSONArray bars=new JSONArray(analyzer.read());
        int max=0;
        for(int i=0;i<bars.length();i++)max=Math.max(max,bars.getInt(i));
        return max;
    }
    public static void main(String[] args){
        int l=maximum(true,false),r=maximum(false,false),anti=maximum(true,true);
        System.out.println("Peak bar (%), left only="+l+", right only="+r+", opposite polarity="+anti);
        if(args[0].equals("before"))assert l>0&&r==0;
        else assert l==92&&r==l&&anti==l;
    }
}
JAVA
for step in before after;do
    mkdir "$scratch/$step"
    for name in DisplaySpectrum Spectrum;do
        if [[ $step == before ]];then
            git show "$base:$src/$name.java" >"$scratch/$step/$name.java"
        else
            cp "$src/$name.java" "$scratch/$step/"
        fi
    done
    echo "$step DisplaySpectrum.java SHA-256 $(sha256sum "$scratch/$step/DisplaySpectrum.java"|cut -d ' ' -f1)"
    javac -cp build/tests:.cache/json.jar -d "$scratch/$step" "$scratch/$step/"*.java "$scratch/Bands.java"
    java -ea -cp "$scratch/$step:build/tests:.cache/json.jar" p.rhit.Bands "$step"
done
