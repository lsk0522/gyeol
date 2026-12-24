# Third-party files in this repository

| What | Where | License |
|---|---|---|
| [Pretendard](https://github.com/orioncactus/pretendard) 1.3.9 (Regular, SemiBold, Bold) | `app/src/main/res/font` | [SIL Open Font License 1.1](pretendard-OFL.txt) |
| [Phosphor Icons](https://github.com/phosphor-icons/core) 2.1.1, converted to Android drawables | `app/src/main/res/drawable/ic_*` | [MIT](phosphor-icons-MIT.txt) |
| [MobileNetV3 small image embedder](https://ai.google.dev/edge/mediapipe/solutions/vision/image_embedder) and [BlazeFace short range](https://ai.google.dev/edge/mediapipe/solutions/vision/face_detector) from MediaPipe by Google | `app/src/main/assets/scene/*.tflite` | [Apache License 2.0](apache-2.0.txt) |
| Subject head (`subjects.bin`), trained for this app by [`tools/scene-head`](../tools/scene-head) on image labels from [Open Images V7](https://storage.googleapis.com/openimages/web/index.html) by Google | `app/src/main/assets/scene` | Labels: [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The photos themselves are not part of this repository or the app |

Libraries downloaded by the build are listed in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml). AndroidX, Jetpack Compose, Media3 (with Guava, Error Prone, J2ObjC and JSpecify), Kotlin, LiteRT and Roborazzi use the Apache License 2.0. Robolectric (MIT) and JUnit 4 (EPL 1.0) are used only for tests.

The app shows the same list under Settings > About, from [`Credits.kt`](../app/src/main/kotlin/io/github/lsk0522/gyeol/ui/Credits.kt). Add new files to both.
