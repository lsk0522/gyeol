package io.github.lsk0522.gyeol.ui

/** @property file its text, from the licenses folder of the repository */
enum class License(val title: String, val file: String) {
    APACHE("Apache License 2.0", "apache-2.0.txt"),
    MIT("MIT License", "phosphor-icons-MIT.txt"),
    MIT_FILL("MIT License (MI-GAN)", "mi-gan-MIT.txt"),
    OFL("SIL Open Font License 1.1", "pretendard-OFL.txt"),
    CC_BY("Creative Commons BY 4.0", "cc-by-4.0.txt"),
}

/** Something in the app that others made. Names stay as their makers write them, in every language. */
class Credit(val name: String, val by: String, val license: License)

/** Everything that is inside the APK. Keep in step with licenses/README.md. */
val Credits = listOf(
    Credit("AndroidX, Jetpack Compose", "The Android Open Source Project", License.APACHE),
    Credit("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", License.APACHE),
    Credit("LiteRT", "Google", License.APACHE),
    Credit("MobileNetV3, BlazeFace (MediaPipe)", "Google", License.APACHE),
    Credit("Selfie segmentation, Magic Touch (MediaPipe)", "Google", License.APACHE),
    Credit("Autoseg-EdgeTPU for ADE20K (TensorFlow Model Garden)", "Google", License.APACHE),
    Credit("Depth Anything V2 Small", "Lihe Yang and others", License.APACHE),
    Credit("U²-Netp", "Xuebin Qin and others", License.APACHE),
    Credit("Okio", "Square", License.APACHE),
    Credit("Guava, Error Prone, J2ObjC", "Google", License.APACHE),
    Credit("JSpecify", "The JSpecify Authors", License.APACHE),
    Credit("Phosphor Icons 2.1.1", "Phosphor Icons", License.MIT),
    Credit("MI-GAN", "Picsart AI Research (PAIR)", License.MIT_FILL),
    Credit("Pretendard 1.3.9", "Kil Hyung-jin", License.OFL),
    Credit("Open Images V7 (labels)", "Google", License.CC_BY),
)
