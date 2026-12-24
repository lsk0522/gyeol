package io.github.lsk0522.gyeol.ui

/** @property file its text, from the licenses folder of the repository */
enum class License(val title: String, val file: String) {
    APACHE("Apache License 2.0", "apache-2.0.txt"),
    MIT("MIT License", "phosphor-icons-MIT.txt"),
    MIT_FILL("MIT License (MI-GAN)", "mi-gan-MIT.txt"),
    OFL("SIL Open Font License 1.1", "pretendard-OFL.txt"),
    CC_BY("Creative Commons BY 4.0", "cc-by-4.0.txt"),
    CDDL("CDDL 1.0", "libraw-CDDL.txt"),
    BSD_JXL("BSD 3-Clause (libjxl)", "libjxl-BSD-3.txt"),
    BSD_HIGHWAY("BSD 3-Clause (Highway)", "highway-BSD-3.txt"),
    MIT_BROTLI("MIT License (Brotli)", "brotli-MIT.txt"),
    MIT_KAIR("MIT License (KAIR)", "kair-MIT.txt"),
    BSD_ENLARGE("BSD 3-Clause (Real-ESRGAN)", "real-esrgan-BSD-3.txt"),
    CC_BY_SA("Creative Commons BY-SA 3.0", "cc-by-sa-3.0.txt"),
}

/** Something in the app that others made. Names stay as their makers write them, in every language. */
class Credit(val name: String, val by: String, val license: License)

/** Everything that is inside the APK. Keep in step with licenses/README.md. */
val Credits = listOf(
    Credit("AndroidX, Jetpack Compose", "The Android Open Source Project", License.APACHE),
    Credit("Media3 1.11.2", "The Android Open Source Project", License.APACHE),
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
    Credit("LibRaw 0.22.1 (github.com/LibRaw/LibRaw)", "LibRaw LLC", License.CDDL),
    Credit("libjxl 0.11.2", "The JPEG XL Project Authors", License.BSD_JXL),
    Credit("Highway", "Google", License.BSD_HIGHWAY),
    Credit("Brotli", "The Brotli Authors", License.MIT_BROTLI),
    Credit("LLVM OpenMP", "The LLVM Project", License.APACHE),
    Credit("FFDNet (KAIR)", "Kai Zhang", License.MIT_KAIR),
    Credit("Real-ESRGAN", "Xintao Wang", License.BSD_ENLARGE),
    Credit("Lensfun database (lenses.txt, changed)", "Lensfun contributors", License.CC_BY_SA),
    Credit("Pretendard 1.3.9", "Kil Hyung-jin", License.OFL),
    Credit("Open Images V7 (labels)", "Google", License.CC_BY),
)
