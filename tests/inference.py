"""Feed the packaged model with big-endian Java float32 samples for PolyTest."""
from pathlib import Path
from zipfile import ZipFile
from ai_edge_litert.interpreter import Interpreter
import numpy as np
root=Path('build/tests')
with ZipFile('dist/R.Hit.apk') as apk:
    model=Interpreter(model_content=apk.read('assets/nmp.tflite'), num_threads=2)
pcm=np.fromfile(root/'input.f32',dtype='>f4').astype('float32').reshape((1,43844,1))
result=model.get_signature_runner()(input_2=pcm)
with (root/'predictions.f32').open('wb') as stream:
    for name in ['note','contour']:
        result[name].astype('>f4').tofile(stream)
