"""Reads the weights of MI-GAN out of the published TorchScript file, then converts the model. Run in a folder with migan_traced.pt and a clone of MI-GAN."""
import zipfile,pickle,io,numpy as np,torch
z=zipfile.ZipFile('migan_traced.pt'); root=z.namelist()[0].split('/')[0]
class Obj:
    def __setstate__(s,d): s.d=d
def rebuild(st,off,size,stride,*a):
    arr=torch.from_numpy(st.copy()); return torch.as_strided(arr,size,stride,off).clone()
DT={'FloatStorage':np.float32,'LongStorage':np.int64,'BoolStorage':np.bool_,'IntStorage':np.int32,'DoubleStorage':np.float64}
class U(pickle.Unpickler):
    def find_class(s,m,n):
        if n=='_rebuild_tensor_v2': return rebuild
        if n in DT: return n
        if m.startswith('__torch__'): return type(n,(Obj,),{})
        if m=='collections': return dict
        return lambda *a: a
    def persistent_load(s,p):
        return np.frombuffer(z.read(f'{root}/data/{p[2]}'),DT[p[1]])
o=U(io.BytesIO(z.read(root+'/data.pkl'))).load()
sd={}
def walk(o,p):
    for k,v in o.d.items():
        if isinstance(v,torch.Tensor): sd[p+k]=v
        elif isinstance(v,Obj): walk(v,p+k+'.')
walk(o,'')

import litert_torch, sys
sys.path.insert(0,'MI-GAN')
import importlib.util
s=importlib.util.spec_from_file_location('mi','MI-GAN/lib/model_zoo/migan_inference.py'); mi=importlib.util.module_from_spec(s); s.loader.exec_module(mi)
g=mi.Generator(512); 
r=g.load_state_dict(sd,strict=False); print('missing',[k for k in r.missing_keys if 'filter' not in k],'unexpected',[k for k in r.unexpected_keys if 'insert_zeros' not in k][:5])
class W(torch.nn.Module):
    def __init__(s): super().__init__(); s.g=g
    def forward(s,x): return s.g(x.permute(0,3,1,2)).permute(0,2,3,1)
w=W().eval()
x=torch.randn(1,512,512,4)
with torch.no_grad(): ref=w(x).numpy()

# The published way of making a picture twice as large needs an operation that the fast part of LiteRT does not have. The
# model then runs in 40 pieces, which takes four times as long and twice the memory. This gives the same numbers in one.
import torch.nn.functional as F
class Up(torch.nn.Module):
    def __init__(s,size):
        super().__init__()
        rim=torch.ones(size); rim[0]=rim[-1]=0.75
        s.register_buffer('down',rim.reshape(1,1,-1,1)); s.register_buffer('across',rim.reshape(1,1,1,-1))
    def forward(s,x): return F.interpolate(x,scale_factor=2,mode='bilinear',align_corners=False)*s.down*s.across
sizes={}
ups=[(n,m) for n,m in g.named_modules() if isinstance(m,mi.Upsample2d)]
hooks=[m.register_forward_hook(lambda _,i,o,n=n: sizes.__setitem__(n,o.shape[-1])) for n,m in ups]
with torch.no_grad(): w(x)
for h in hooks: h.remove()
for n,m in ups:
    parent,name=n.rsplit('.',1); setattr(g.get_submodule(parent),name,Up(sizes[n]))
e=litert_torch.convert(w,(x,)); e.export('migan_f32.tflite'); print(np.abs(e(x)-ref).max())
