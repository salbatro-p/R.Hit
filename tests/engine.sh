#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p .cache build/tests
if [ ! -f .cache/json.jar ]; then curl -fsSL https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar -o .cache/json.jar; fi
echo '3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed  .cache/json.jar' | sha256sum -c -
(
  echo 'const localStorage={lang:"en"};'
  cat app/src/main/assets/music.js
  cat <<'JS'
const assert=require('node:assert').strict;
const demo=project(true);
assert.equal(demo.tracks.length,4);
assert.deepEqual(quantize([[1.1,60,1,.7]],1,75,1),[[1.25,60,.75,.7]]);
assert.deepEqual(quantize([[.9,60,.7,.7]],1,75,0),[[.9,60,.7,.7]]);
for(let i=0;i<100;i++){
 let notes=variation(demo.tracks[i%4],1);
 assert(notes.length>0 && notes.every(([s,m,d,v])=>s>=16 && s+d<=32 && m<=127 && v<=1));
}
console.log(JSON.stringify(demo));
JS
) | node >build/tests/demo.json
javac -cp .cache/json.jar -d build/tests app/src/main/java/p/rhit/{EditorPolicy,DesktopCapture,PlaybackBudget,DelayProbe,OverdubClock,DisplaySpectrum,Arrangement,InputMeter,Dsp,Tonus,Engine,LiveMix,Gate,FilesOut,Take,Rack,Spectrum,Clean,PitchInput,SessionFile,Loudness,Review}.java tests/EditorPolicyTest.java tests/DesktopCaptureTest.java tests/TimingTest.java tests/StereoMeterTest.java tests/EngineTest.java tests/BackingTest.java tests/InputMeterTest.java tests/ExportContentTest.java tests/ArrangementTest.java tests/SessionTest.java tests/LongSessionTest.java
java -ea -cp .cache/json.jar:build/tests p.rhit.EditorPolicyTest
java -ea -Xmx16m -cp .cache/json.jar:build/tests p.rhit.DesktopCaptureTest
java -ea -cp .cache/json.jar:build/tests p.rhit.EngineTest
java -ea -cp .cache/json.jar:build/tests p.rhit.BackingTest
java -ea -Xmx24m -cp .cache/json.jar:build/tests p.rhit.TimingTest
java -ea -Xmx16m -cp .cache/json.jar:build/tests p.rhit.StereoMeterTest
java -ea -Xmx24m -cp .cache/json.jar:build/tests p.rhit.InputMeterTest
java -ea -cp .cache/json.jar:build/tests p.rhit.ExportContentTest
java -ea -cp .cache/json.jar:build/tests p.rhit.SessionTest
java -ea -cp .cache/json.jar:build/tests p.rhit.ArrangementTest
java -ea -Xmx32m -cp .cache/json.jar:build/tests p.rhit.LongSessionTest
