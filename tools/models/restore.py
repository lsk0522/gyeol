"""Builds the TensorFlow Lite files for noise, sharpness and enlarging from PyTorch weights.

python restore.py denoise|sharpen weights.pth out.tflite      FFDNet for colour photos
python restore.py enlarge weights.pth out.tflite              the compact network of Real-ESRGAN
"""
import sys, numpy as np, tensorflow as tf
from tensorflow.keras import layers as L

kind, weights, out = sys.argv[1:]
if weights.endswith('.npz'):
    w = dict(np.load(weights))
else:
    import torch
    w = torch.load(weights, map_location='cpu')
    w = {k: v.float().numpy() for k, v in w.get('params', w).items()}

def conv(x, name, kernel=None, bias=None):
    k = w[name + '.weight'] if kernel is None else kernel
    b = w[name + '.bias'] if bias is None else bias
    c = L.Conv2D(k.shape[0], 3, padding='same'); y = c(x)
    c.set_weights([k.transpose(2, 3, 1, 0), b]); return y

# PyTorch keeps the pixels of one colour together when it folds them, and TensorFlow the colours of one pixel.
def folded(colors, block): return [c * block * block + p for p in range(block * block) for c in range(colors)]

if kind == 'enlarge':
    x = L.Input((256, 256, 3), batch_size=1); y = x; last = max(int(k.split('.')[1]) for k in w)
    for i in range(0, last, 2):
        p = L.PReLU(shared_axes=[1, 2]); y = p(conv(y, f'body.{i}')); p.set_weights([w[f'body.{i+1}.weight'][None, None]])
    k, b = w[f'body.{last}.weight'], w[f'body.{last}.bias']
    order = folded(3, 4); y = conv(y, None, k[order], b[order])
    # The network only adds to the photo with its pixels repeated.
    y = L.Add()([L.Lambda(lambda t: tf.nn.depth_to_space(t, 4))(y), L.UpSampling2D(4, interpolation='nearest')(x)])
    # Halved again, which leaves twice the size.
    y = L.AveragePooling2D(2)(y)
else:
    x = L.Input((512, 512, 4), batch_size=1); y = L.Lambda(lambda t: tf.nn.space_to_depth(t, 2))(x)
    last = max(int(k.split('.')[1]) for k in w)
    for i in range(0, last + 1, 2):
        k, b = w[f'model.{i}.weight'], w[f'model.{i}.bias']
        if i == 0:
            # The strength comes as a fourth colour of every pixel, so each of the four carries a quarter.
            n = np.zeros((k.shape[0], 16, 3, 3), np.float32)
            for p in range(4):
                for c in range(3): n[:, p * 4 + c] = k[:, c * 4 + p]
                n[:, p * 4 + 3] = k[:, 12] / 4
            k = n
        if i == last: k, b = k[folded(3, 2)], b[folded(3, 2)]
        y = conv(y, None, k, b)
        if i != last: y = L.ReLU()(y)
    y = L.Lambda(lambda t: tf.nn.depth_to_space(t, 2))(y)

m = tf.keras.Model(x, y)
c = tf.lite.TFLiteConverter.from_keras_model(m)
c.optimizations = [tf.lite.Optimize.DEFAULT]; c.target_spec.supported_types = [tf.float16]
open(out, 'wb').write(c.convert())
np.savez(out + '.npz', x=(t := np.random.rand(*x.shape).astype(np.float32)), y=m(t).numpy())
