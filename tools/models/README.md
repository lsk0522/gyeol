# Where the image models come from

All of them run on the phone with LiteRT. These scripts turned the published weights into the files in
`app/src/main/assets/ai`. They need Python 3.11 with `torch`, `litert-torch`, `litert-quantizer`, `onnx`, `onnxruntime`
and `ai-edge-litert`.

| File | Made from | How |
|---|---|---|
| `fill.tflite` | [MI-GAN](https://github.com/Picsart-AI-Research/MI-GAN) 512, Places2 weights, `migan_traced.pt` from the releases of [Sanster/models](https://github.com/Sanster/models/releases) | `fill.py`, `smaller.py` with `CONV_2D` |
| `depth.tflite` | [Depth Anything V2](https://github.com/DepthAnything/Depth-Anything-V2) **Small** (the larger ones may not be used commercially), ONNX file from the releases of [fabio-sim/Depth-Anything-ONNX](https://github.com/fabio-sim/Depth-Anything-ONNX/releases) | `depth.py 392`, `smaller.py` |
| `subject.tflite` | [U²-Netp](https://github.com/xuebinqin/U-2-Net), `u2netp.onnx` from the releases of [danielgatis/rembg](https://github.com/danielgatis/rembg/releases) | `subject.py`, `smaller.py` |
| `places.tflite` | [Autoseg-EdgeTPU-S](https://github.com/tensorflow/models/tree/master/official/projects/edgetpu/vision), 32 classes of ADE20K, from the TensorFlow Model Garden | `places.py` |
| `people.tflite` | [Multi-class selfie segmentation](https://ai.google.dev/edge/mediapipe/solutions/vision/image_segmenter) from MediaPipe | `smaller.py` |
| `touched.tflite` | [Magic Touch](https://ai.google.dev/edge/mediapipe/solutions/vision/interactive_segmenter) from MediaPipe | as published |
| `noise.tflite` | FFDNet for colour, `ffdnet_color.pth` from the releases of [cszn/KAIR](https://github.com/cszn/KAIR/releases), trained further on noise that is uneven and blurred like that of phones | `restore.py` |
| `sharpen.tflite` | The same network, trained from there to undo slight blur | `restore.py` |
| `enlarge.tflite` | `realesr-general-x4v3.pth` from the releases of [Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN/releases) | `restore.py` |

The converted models gave the same answers as the originals to within 0.0001 before their weights were stored in 8 bits.
