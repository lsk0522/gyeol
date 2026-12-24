# Third-party files in this repository

| What | Where | License |
|---|---|---|
| [Pretendard](https://github.com/orioncactus/pretendard) 1.3.9 (Regular, SemiBold, Bold) | `app/src/main/res/font` | [SIL Open Font License 1.1](pretendard-OFL.txt) |
| [Phosphor Icons](https://github.com/phosphor-icons/core) 2.1.1, converted to Android drawables | `app/src/main/res/drawable/ic_*` | [MIT](phosphor-icons-MIT.txt) |
| [MobileNetV3 small image embedder](https://ai.google.dev/edge/mediapipe/solutions/vision/image_embedder) and [BlazeFace short range](https://ai.google.dev/edge/mediapipe/solutions/vision/face_detector) from MediaPipe by Google | `app/src/main/assets/scene/*.tflite` | [Apache License 2.0](apache-2.0.txt) |
| Subject head (`subjects.bin`), trained for this app by [`tools/scene-head`](../tools/scene-head) on image labels from [Open Images V7](https://storage.googleapis.com/openimages/web/index.html) by Google | `app/src/main/assets/scene` | Labels: [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The photos themselves are not part of this repository or the app |
| [MI-GAN](https://github.com/Picsart-AI-Research/MI-GAN) by Picsart AI Research, code and weights, converted by [`tools/models`](../tools/models) | `app/src/main/assets/ai/fill.tflite` | [MIT](mi-gan-MIT.txt) |
| [Depth Anything V2 Small](https://github.com/DepthAnything/Depth-Anything-V2), converted by [`tools/models`](../tools/models) | `app/src/main/assets/ai/depth.tflite` | [Apache License 2.0](apache-2.0.txt) |
| [U²-Netp](https://github.com/xuebinqin/U-2-Net) by Xuebin Qin and others, converted by [`tools/models`](../tools/models) | `app/src/main/assets/ai/subject.tflite` | [Apache License 2.0](apache-2.0.txt) |
| [Autoseg-EdgeTPU-S for ADE20K](https://github.com/tensorflow/models/tree/master/official/projects/edgetpu/vision) from the TensorFlow Model Garden by Google, cut by [`tools/models`](../tools/models) | `app/src/main/assets/ai/places.tflite` | [Apache License 2.0](apache-2.0.txt) |
| [Multi-class selfie segmentation](https://ai.google.dev/edge/mediapipe/solutions/vision/image_segmenter) and [Magic Touch](https://ai.google.dev/edge/mediapipe/solutions/vision/interactive_segmenter) from MediaPipe by Google | `app/src/main/assets/ai/people.tflite`, `touched.tflite` | [Apache License 2.0](apache-2.0.txt) |
| [FFDNet](https://github.com/cszn/KAIR) from KAIR by Kai Zhang, trained further by [`tools/models`](../tools/models) | `app/src/main/assets/ai/noise.tflite`, `sharpen.tflite` | [MIT](kair-MIT.txt). Trained on photos from Open Images V7 (CC BY 2.0), which are not part of this repository or the app |
| [Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN) general x4 v3 by Xintao Wang, converted by [`tools/models`](../tools/models) | `app/src/main/assets/ai/enlarge.tflite` | [BSD 3-Clause](real-esrgan-BSD-3.txt) |
| Lens measurements of [Lensfun](https://github.com/lensfun/lensfun), made into a shorter list by [`tools/lenses`](../tools/lenses) | `app/src/main/assets/lenses.txt` | [CC BY-SA 3.0](cc-by-sa-3.0.txt), and so is the list |

The build also downloads the sources of these, checks them and builds them into the app ([`CMakeLists.txt`](../app/src/main/cpp/CMakeLists.txt)). None of them is changed.

| What | License |
|---|---|
| [LibRaw](https://github.com/LibRaw/LibRaw) 0.22.1 | [CDDL 1.0](libraw-CDDL.txt) (chosen over LGPL 2.1) |
| [libjxl](https://github.com/libjxl/libjxl) 0.11.2, the decoder | [BSD 3-Clause](libjxl-BSD-3.txt) |
| [Highway](https://github.com/google/highway) | [BSD 3-Clause](highway-BSD-3.txt) (chosen over Apache 2.0) |
| [Brotli](https://github.com/google/brotli), the decoder | [MIT](brotli-MIT.txt) |
| LLVM OpenMP, from the Android NDK | [Apache License 2.0](apache-2.0.txt) with LLVM exceptions |

Libraries downloaded by the build are listed in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml). AndroidX, Jetpack Compose, Media3 (with Guava, Error Prone, J2ObjC and JSpecify), Kotlin, LiteRT and Roborazzi use the Apache License 2.0. Robolectric (MIT) and JUnit 4 (EPL 1.0) are used only for tests.

The app shows the same list under Settings > About, from [`Credits.kt`](../app/src/main/kotlin/io/github/lsk0522/gyeol/ui/Credits.kt). Add new files to both.
