"""Converts U2-Netp. Run in a folder with u2netp.onnx and a clone of U-2-Net."""
import torch, numpy as np, litert_torch, sys, onnx, onnxruntime as ort, importlib.util
from onnx import numpy_helper
s=importlib.util.spec_from_file_location('u2','U-2-Net/model/u2net.py'); u2=importlib.util.module_from_spec(s); s.loader.exec_module(u2)
import torch.nn.functional as F
g=u2.U2NETP(3,1).eval(); m=onnx.load('u2netp.onnx')
ini={i.name:torch.from_numpy(numpy_helper.to_array(i).copy()) for i in m.graph.initializer}
convs=[n for n in m.graph.node if n.op_type=='Conv']
order=[]
hooks=[l.register_forward_hook(lambda l,i,o:order.append(l)) for l in g.modules() if isinstance(l,torch.nn.Conv2d)]
with torch.no_grad(): g(torch.randn(1,3,320,320))
for h in hooks: h.remove()
print(len(order),len(convs), any(n.op_type=='BatchNormalization' for n in m.graph.node))
for l,n in zip(order,convs):
    w=ini[n.input[1]]; b=ini[n.input[2]]; assert l.weight.shape==w.shape,(l.weight.shape,w.shape); l.weight.data=w; l.bias.data=b
if not any(n.op_type=='BatchNormalization' for n in m.graph.node):
    for k in list(g.modules()):
        for name,c in list(k.named_children()):
            if isinstance(c,torch.nn.BatchNorm2d): setattr(k,name,torch.nn.Identity())
class W(torch.nn.Module):
    def __init__(s): super().__init__(); s.g=g; s.register_buffer('m',torch.tensor([.485,.456,.406]).view(1,3,1,1)); s.register_buffer('d',torch.tensor([.229,.224,.225]).view(1,3,1,1))
    def forward(s,x): return s.g((x.permute(0,3,1,2)-s.m)/s.d)[0].permute(0,2,3,1)
w=W().eval(); x=torch.rand(1,320,320,3)
with torch.no_grad(): r=w(x).numpy()
o=ort.InferenceSession('u2netp.onnx').run(None,{'input.1':((x.permute(0,3,1,2)-w.m)/w.d).numpy()})[0]; print('vs onnx',np.abs(r[0,...,0]-o[0,0]).max())
e=litert_torch.convert(w,(x,)); e.export('subject_f32.tflite'); print(np.abs(e(x)-r).max())
