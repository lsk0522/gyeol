#include <algorithm>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <new>
#include <vector>

#include <android/bitmap.h>
#include <jni.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include "raw_photo.h"

namespace {

/** A photo together with the file it is read from. */
struct Opened {
    RawPhoto photo;
    void *mapped = MAP_FAILED;
    size_t size = 0;
    std::vector<uint8_t> copied;

    ~Opened() { close(); }

    void close() {
        if (mapped != MAP_FAILED) munmap(mapped, size);
        mapped = MAP_FAILED;
        copied = {};
    }

    bool open(int file) {
        struct stat about{};
        if (fstat(file, &about) == 0 && about.st_size > 0) {
            size = size_t(about.st_size);
            mapped = mmap(nullptr, size, PROT_READ, MAP_PRIVATE, file, 0);
        }
        if (mapped != MAP_FAILED) return photo.open(static_cast<const uint8_t *>(mapped), size);
        // Some apps hand over a stream instead of a file.
        uint8_t part[65536];
        for (ssize_t count; (count = read(file, part, sizeof part)) > 0;) copied.insert(copied.end(), part, part + count);
        return photo.open(copied.data(), copied.size());
    }
};

Opened *opened(jlong address) { return reinterpret_cast<Opened *>(address); }

struct Listener {
    JNIEnv *env;
    jobject target;
    jmethodID method;
};

bool tell(void *context, float part) {
    auto *listener = static_cast<Listener *>(context);
    bool goesOn = listener->env->CallBooleanMethod(listener->target, listener->method, part);
    return goesOn && !listener->env->ExceptionCheck();
}

constexpr int kNoMemory = -100007;

}  // namespace

#define RAW(type, name) extern "C" JNIEXPORT type JNICALL Java_io_github_lsk0522_gyeol_raw_RawFile_##name

RAW(jlong, open)(JNIEnv *, jclass, jint file) {
    try {
        auto photo = std::make_unique<Opened>();
        return photo->open(file) ? reinterpret_cast<jlong>(photo.release()) : 0;
    } catch (const std::bad_alloc &) {
        return 0;
    }
}

RAW(void, close)(JNIEnv *, jobject, jlong address) { delete opened(address); }

RAW(jint, fullWidth)(JNIEnv *, jobject, jlong address) { return jint(opened(address)->photo.fullWidth()); }

RAW(jint, fullHeight)(JNIEnv *, jobject, jlong address) { return jint(opened(address)->photo.fullHeight()); }

RAW(jfloat, baselineExposure)(JNIEnv *, jobject, jlong address) { return opened(address)->photo.baselineExposure(); }

RAW(jstring, cameraName)(JNIEnv *env, jobject, jlong address) {
    std::string name = opened(address)->photo.cameraName();
    // Java wants valid text, and there is no telling what a file has here.
    for (char &letter : name) if (letter < 32 || letter > 126) letter = '?';
    return env->NewStringUTF(name.c_str());
}

RAW(jbyteArray, preview)(JNIEnv *env, jobject, jlong address) {
    std::vector<uint8_t> bytes = opened(address)->photo.preview();
    if (bytes.empty()) return nullptr;
    jbyteArray result = env->NewByteArray(jsize(bytes.size()));
    if (result) env->SetByteArrayRegion(result, 0, jsize(bytes.size()), reinterpret_cast<const jbyte *>(bytes.data()));
    return result;
}

RAW(jint, develop)(JNIEnv *env, jobject self, jlong address, jint maxEdge, jboolean isWide) {
    Listener listener{env, self, env->GetMethodID(env->GetObjectClass(self), "goesOn", "(F)Z")};
    try {
        int error = opened(address)->photo.develop(uint32_t(maxEdge), isWide, tell, &listener);
        opened(address)->close();
        return error;
    } catch (const std::bad_alloc &) {
        return kNoMemory;
    }
}

RAW(jint, width)(JNIEnv *, jobject, jlong address) { return jint(opened(address)->photo.width); }

RAW(jint, height)(JNIEnv *, jobject, jlong address) { return jint(opened(address)->photo.height); }

RAW(jintArray, brightness)(JNIEnv *env, jobject, jlong address) {
    auto counts = opened(address)->photo.brightness();
    jintArray result = env->NewIntArray(jsize(counts.size()));
    if (result) env->SetIntArrayRegion(result, 0, jsize(counts.size()), counts.data());
    return result;
}

/**
 * Turns linear light into the values that the rest of the app works with.
 *
 * @param fine what each of the 65536 amounts of light becomes, as a half float. Takes the place of the light itself.
 * @param plain the same for the 8 bits of [bitmap]
 * @return the fine pixels, which now belong to the caller and have to be given to [release]
 */
RAW(jobject, finish)(JNIEnv *env, jobject, jlong address, jshortArray fine, jbyteArray plain, jobject bitmap) {
    RawPhoto &photo = opened(address)->photo;
    std::vector<uint16_t> toFine(65536);
    std::vector<uint8_t> toPlain(65536);
    env->GetShortArrayRegion(fine, 0, 65536, reinterpret_cast<jshort *>(toFine.data()));
    env->GetByteArrayRegion(plain, 0, 65536, reinterpret_cast<jbyte *>(toPlain.data()));
    AndroidBitmapInfo info{};
    void *target;
    if (env->ExceptionCheck() || AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.width != photo.width || info.height != photo.height || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &target) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return nullptr;
    }
#pragma omp parallel for
    for (int y = 0; y < int(photo.height); y++) {
        uint16_t *pixel = photo.pixels + size_t(y) * photo.width * 3;
        uint8_t *out = static_cast<uint8_t *>(target) + size_t(y) * info.stride;
        for (uint32_t x = 0; x < photo.width; x++, pixel += 3, out += 4) {
            for (int c = 0; c < 3; c++) {
                out[c] = toPlain[pixel[c]];
                pixel[c] = toFine[pixel[c]];
            }
            out[3] = 255;
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    jobject buffer = env->NewDirectByteBuffer(photo.pixels, jlong(photo.width) * photo.height * 6);
    if (buffer) photo.pixels = nullptr;
    return buffer;
}

/** A smaller copy of what [finish] made, in which every pixel is the average of what it covers. */
RAW(jobject, shrink)(JNIEnv *env, jclass, jobject buffer, jint width, jint height, jint newWidth, jint newHeight) {
    auto *from = static_cast<const __fp16 *>(env->GetDirectBufferAddress(buffer));
    auto *to = static_cast<__fp16 *>(std::malloc(size_t(newWidth) * newHeight * 6));
    if (!from || !to) {
        std::free(to);
        return nullptr;
    }
#pragma omp parallel for
    for (int y = 0; y < newHeight; y++) {
        int top = int(int64_t(y) * height / newHeight);
        int bottom = std::max(top + 1, int(int64_t(y + 1) * height / newHeight));
        for (int x = 0; x < newWidth; x++) {
            int left = int(int64_t(x) * width / newWidth);
            int right = std::max(left + 1, int(int64_t(x + 1) * width / newWidth));
            float sum[3] = {};
            for (int v = top; v < bottom; v++) {
                for (int u = left; u < right; u++) {
                    for (int c = 0; c < 3; c++) sum[c] += from[(size_t(v) * width + u) * 3 + c];
                }
            }
            for (int c = 0; c < 3; c++) to[(size_t(y) * newWidth + x) * 3 + c] = __fp16(sum[c] / ((bottom - top) * (right - left)));
        }
    }
    jobject result = env->NewDirectByteBuffer(to, jlong(newWidth) * newHeight * 6);
    if (!result) std::free(to);
    return result;
}

RAW(void, release)(JNIEnv *env, jclass, jobject buffer) { std::free(env->GetDirectBufferAddress(buffer)); }

/**
 * Takes over what was painted into the bitmap, wherever that differs from what [finish] put there.
 *
 * Returns the same buffer if it is changed in place, and a changed copy otherwise.
 */
RAW(jobject, adopt)(JNIEnv *env, jclass, jobject buffer, jint width, jint height, jobject bitmap, jbyteArray plain,
                    jshortArray fine, jboolean inPlace) {
    auto *from = static_cast<const uint16_t *>(env->GetDirectBufferAddress(buffer));
    auto *to = inPlace ? const_cast<uint16_t *>(from) : static_cast<uint16_t *>(std::malloc(size_t(width) * height * 6));
    std::vector<uint8_t> toPlain(65536);
    uint16_t toFine[256];
    env->GetByteArrayRegion(plain, 0, 65536, reinterpret_cast<jbyte *>(toPlain.data()));
    env->GetShortArrayRegion(fine, 0, 256, reinterpret_cast<jshort *>(toFine));
    AndroidBitmapInfo info{};
    void *source;
    if (!from || !to || AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.width != uint32_t(width) || info.height != uint32_t(height) || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &source) != ANDROID_BITMAP_RESULT_SUCCESS) {
        if (!inPlace) std::free(to);
        return nullptr;
    }
#pragma omp parallel for
    for (int y = 0; y < height; y++) {
        const uint16_t *old = from + size_t(y) * width * 3;
        uint16_t *pixel = to + size_t(y) * width * 3;
        const uint8_t *painted = static_cast<const uint8_t *>(source) + size_t(y) * info.stride;
        for (int x = 0; x < width; x++, old += 3, pixel += 3, painted += 4) {
            // Reading and writing a wide bitmap rounds a little by itself.
            bool isNew = false;
            for (int c = 0; c < 3; c++) isNew |= std::abs(int(toPlain[old[c]]) - painted[c]) > 2;
            for (int c = 0; c < 3; c++) pixel[c] = isNew ? toFine[painted[c]] : old[c];
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    if (inPlace) return buffer;
    jobject result = env->NewDirectByteBuffer(to, jlong(width) * height * 6);
    if (!result) std::free(to);
    return result;
}
