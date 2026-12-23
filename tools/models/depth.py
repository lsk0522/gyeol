"""Converts Depth Anything V2 Small for one picture size. Run with 392 in a folder with depth_anything_v2_vits.onnx and a clone of Depth-Anything-V2."""
import torch, numpy as np, litert_torch, sys, onnx
from onnx import numpy_helper
sys.path.insert(0,'Depth-Anything-V2')
import types
cv=types.ModuleType('cv2'); cv.INTER_AREA=cv.INTER_CUBIC=cv.INTER_NEAREST=0; sys.modules['cv2']=cv
tv=types.ModuleType('torchvision'); tt=types.ModuleType('torchvision.transforms'); tt.Compose=object; tv.transforms=tt; sys.modules['torchvision']=tv; sys.modules['torchvision.transforms']=tt
try:
    from depth_anything_v2.dpt import DepthAnythingV2
except Exception as e: print(e); raise
E_=int(sys.argv[1])
g=DepthAnythingV2(encoder='vits',features=64,out_channels=[48,96,192,384])
sd={i.name:torch.from_numpy(numpy_helper.to_array(i).copy()) for i in onnx.load('depth_anything_v2_vits.onnx').graph.initializer}
r=g.load_state_dict(sd,strict=False); print('missing',r.missing_keys[:8],'unexp',r.unexpected_keys[:8])
g.eval()
p=E_//14
# bake the position table for this size
with torch.no_grad():
    v=g.pretrained; dummy=torch.zeros(1,p*p+1,384)
    pe=v.interpolate_pos_encoding(dummy,E_,E_).clone()
v.interpolate_pos_encoding=lambda x,w,h: pe
class W(torch.nn.Module):
    def __init__(s): super().__init__(); s.g=g; s.register_buffer('m',torch.tensor([.485,.456,.406]).view(1,3,1,1)); s.register_buffer('d',torch.tensor([.229,.224,.225]).view(1,3,1,1)); s.register_buffer('pe',pe)
    def forward(s,x): return s.g((x.permute(0,3,1,2)-s.m)/s.d).unsqueeze(-1)
w=W().eval(); x=torch.rand(1,E_,E_,3)
with torch.no_grad(): ref=w(x).numpy(); print(ref.shape)
e=litert_torch.convert(w,(x,)); e.export(f'depth_{E_}_f32.tflite'); print(np.abs(e(x)-ref).max(), ref.max())
