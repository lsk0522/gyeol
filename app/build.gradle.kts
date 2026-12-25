import java.security.KeyStore
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// The signing key lives in GitHub Secrets, never in this public repository.
val signingKeystore = providers.environmentVariable("GYEOL_KEYSTORE_FILE").orNull

android {
    namespace = "io.github.lsk0522.gyeol"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "io.github.lsk0522.gyeol"
        minSdk = 24
        targetSdk = 36
        // CI passes its run number so each build installs over the one before it.
        versionCode = providers.environmentVariable("GYEOL_VERSION_CODE").orNull?.toInt() ?: 1
        versionName = "1.0.0-beta2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones with a 32 bit Intel processor are gone. The emulators have a 64 bit one.
        ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }
    }

    // Old emulators sometimes never finish taking a large APK that is installed while it is sent.
    if (providers.environmentVariable("CI").isPresent) installation { installOptions += "--no-streaming" }

    signingConfigs {
        if (signingKeystore != null) {
            create("release") {
                val password = providers.environmentVariable("GYEOL_KEYSTORE_PASSWORD").get()
                storeType = "PKCS12"
                storeFile = file(signingKeystore)
                storePassword = password
                keyPassword = password
                // Windows names the key by itself, and the file holds only one.
                keyAlias = KeyStore.getInstance("PKCS12").run {
                    file(signingKeystore).inputStream().use { load(it, password.toCharArray()) }
                    aliases().toList().single(::isKeyEntry)
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without the key, a debug signature still makes the build installable for testing.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    buildFeatures { compose = true }
    androidResources { generateLocaleConfig = true }
    // The library that runs the image models is 18 MB for all processors, and less than half of that when packed.
    packaging { jniLibs { useLegacyPackaging = true } }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Drawing the screens takes most of the time, in two classes that do not need each other.
        unitTests.all {
            it.maxParallelForks = 2
            // The log is all there is to read of a run on GitHub, so it says what was wrong.
            it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
        }
    }

    // The same smoke test runs on the JVM and on a real Android system.
    sourceSets {
        // The licence texts, which the app shows.
        named("main") { assets.directories += "../licenses" }
        named("test") { kotlin.directories += "src/sharedTest/kotlin" }
        named("androidTest") { kotlin.directories += "src/sharedTest/kotlin" }
    }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.animation)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.litert)
    implementation(libs.media3.effect)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.inspector)
    implementation(libs.media3.transformer)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
