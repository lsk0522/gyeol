"""Takes the last enlarging step off Autoseg-EdgeTPU-S, which the app does itself with finer edges."""
import sys, flatbuffers
from ai_edge_litert import schema_py_generated as S
b=bytearray(open('autoseg_edgetpu_s.tflite','rb').read())
m=S.ModelT.InitFromObj(S.Model.GetRootAsModel(b,0)); g=m.subgraphs[0]
codes=[max(c.builtinCode,c.deprecatedBuiltinCode) for c in m.operatorCodes]
RB=S.BuiltinOperator.RESIZE_BILINEAR
k=max(i for i,o in enumerate(g.operators) if codes[o.opcodeIndex]==RB)
t=g.operators[k].inputs[0]; print(g.tensors[t].shape,g.tensors[t].quantization.scale,g.tensors[t].quantization.zeroPoint, len(g.operators)-k)
g.operators=g.operators[:k]; g.outputs=[t]; m.signatureDefs=None
f=flatbuffers.Builder(1024); f.Finish(m.Pack(f),b'TFL3'); open('places.tflite','wb').write(f.Output())
