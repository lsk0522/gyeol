#include <algorithm>
#include <cmath>
#include <new>
#include <vector>

#include <android/bitmap.h>
#include <jni.h>

#include "merge.h"

namespace {

struct Merging {
    merge::Work work;
    std::vector<merge::Photo> photos;
    merge::Result result;
};

Merging *at(jlong address) { return reinterpret_cast<Merging *>(address); }

float toLight(float v) { return v <= 0.04045f ? v / 12.92f : std::pow((v + 0.055f) / 1.055f, 2.4f); }
float toValue(float l) { return l <= 0.0031308f ? std::max(l, 0.f) * 12.92f : 1.055f * std::pow(l, 1 / 2.4f) - 0.055f; }

}  // namespace

#define MERGE(type, name) extern "C" JNIEXPORT type JNICALL Java_io_github_lsk0522_gyeol_raw_PhotoMerge_##name

MERGE(jlong, create)(JNIEnv *, jclass) { return reinterpret_cast<jlong>(new (std::nothrow) Merging); }

MERGE(void, destroy)(JNIEnv *, jclass, jlong address) { delete at(address); }

/** [fine] holds half floats as in FinePixels. [widens] turns the colours of sRGB into those of Display P3. */
MERGE(jboolean, add)(JNIEnv *env, jclass, jlong address, jobject bitmap, jobject fine, jfloat headroom, jfloat focal, jboolean widens) {
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return false;
    void *pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return false;
    bool done = true;
    try {
        merge::Photo photo;
        photo.width = int(info.width);
        photo.height = int(info.height);
        photo.focal = focal;
        photo.white = fine ? headroom : 1;
        photo.light.resize(size_t(photo.width) * photo.height * 3);
        auto *values = fine ? static_cast<const __fp16 *>(env->GetDirectBufferAddress(fine)) : nullptr;
        std::vector<float> table(fine ? 65536 : 256);
        for (size_t i = 0; i < table.size(); i++) {
            if (!fine) { table[i] = toLight(float(i) / 255); continue; }
            uint16_t bits = uint16_t(i);
            __fp16 value;
            static_assert(sizeof value == sizeof bits);
            __builtin_memcpy(&value, &bits, sizeof bits);
            float v = float(value);
            table[i] = v > 0 && v < 100 ? toLight(v) : 0;
        }
#pragma omp parallel for
        for (int y = 0; y < photo.height; y++) {
            const uint8_t *row = static_cast<const uint8_t *>(pixels) + size_t(y) * info.stride;
            auto *exact = values ? reinterpret_cast<const uint16_t *>(values + size_t(y) * photo.width * 3) : nullptr;
            __fp16 *to = photo.light.data() + size_t(y) * photo.width * 3;
            for (int x = 0; x < photo.width; x++, to += 3) {
                float p[3];
                for (int c = 0; c < 3; c++) p[c] = exact ? table[exact[x * 3 + c]] : table[row[x * 4 + c]];
                if (widens) {
                    float r = p[0], g = p[1], b = p[2];
                    p[0] = 0.8225f * r + 0.1774f * g;
                    p[1] = 0.0332f * r + 0.9669f * g;
                    p[2] = 0.0171f * r + 0.0724f * g + 0.9108f * b;
                }
                for (int c = 0; c < 3; c++) to[c] = __fp16(p[c]);
            }
        }
        at(address)->photos.push_back(std::move(photo));
    } catch (const std::bad_alloc &) {
        done = false;
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return done;
}

/**
 * Gives back the place of a Problem.
 *
 * @param shape a Shape, or below 0 for one photo with the light of all
 * @param together how many photos in a row show the same with different light
 */
MERGE(jint, run)(JNIEnv *, jclass, jlong address, jint shape, jint together, jboolean aligns, jint cleans, jboolean crops, jlong mostPixels) {
    Merging &all = *at(address);
    all.work.problem = merge::Problem::NONE;
    try {
        if (shape < 0) {
            all.work.hdr(all.photos, aligns, cleans, all.result);
        } else {
            if (together > 1) {
                std::vector<merge::Photo> merged;
                for (size_t i = 0; i + together <= all.photos.size(); i += together) {
                    std::vector<merge::Photo> some(std::make_move_iterator(all.photos.begin() + i), std::make_move_iterator(all.photos.begin() + i + together));
                    float focal = some[0].focal;
                    merge::Result one;
                    if (!all.work.hdr(some, true, cleans, one)) return int(all.work.problem);
                    one.photo.focal = focal;
                    one.photo.white = one.headroom;
                    merged.push_back(std::move(one.photo));
                }
                all.photos = std::move(merged);
            }
            all.work.panorama(all.photos, merge::Shape(shape), crops, mostPixels, all.result);
        }
    } catch (const std::bad_alloc &) {
        return int(merge::Problem::NO_MEMORY);
    }
    // Only the result is needed from here on.
    all.photos = {};
    return int(all.work.problem);
}

MERGE(jfloat, progress)(JNIEnv *, jclass, jlong address) { return at(address)->work.progress; }
MERGE(void, stop)(JNIEnv *, jclass, jlong address) { at(address)->work.stopped = true; }
MERGE(jint, width)(JNIEnv *, jclass, jlong address) { return at(address)->result.photo.width; }
MERGE(jint, height)(JNIEnv *, jclass, jlong address) { return at(address)->result.photo.height; }
MERGE(jint, used)(JNIEnv *, jclass, jlong address) { return at(address)->result.used; }
MERGE(jfloat, headroom)(JNIEnv *, jclass, jlong address) { return at(address)->result.headroom; }

/** Light from 0 to 65535 with the lowest byte first, where the largest number stands for the headroom. */
MERGE(void, rows)(JNIEnv *env, jclass, jlong address, jint top, jbyteArray into) {
    const merge::Result &result = at(address)->result;
    jsize size = env->GetArrayLength(into);
    auto *bytes = static_cast<uint8_t *>(env->GetPrimitiveArrayCritical(into, nullptr));
    if (!bytes) return;
    const __fp16 *from = result.photo.at(0, top);
    float scale = 65535 / result.headroom;
    for (jsize i = 0; i < size / 2; i++) {
        int value = std::clamp(int(float(from[i]) * scale + 0.5f), 0, 65535);
        bytes[2 * i] = uint8_t(value);
        bytes[2 * i + 1] = uint8_t(value >> 8);
    }
    env->ReleasePrimitiveArrayCritical(into, bytes, 0);
}

/** Fills [bitmap] with a smaller copy, with the brightest light held back until it fits onto a screen. */
MERGE(jboolean, shrink)(JNIEnv *env, jclass, jlong address, jobject bitmap) {
    const merge::Result &result = at(address)->result;
    AndroidBitmapInfo info;
    void *pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return false;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return false;
    int width = int(info.width), height = int(info.height);
    float held = std::max(0.f, 1 - 1 / (result.headroom * result.headroom * result.headroom));
#pragma omp parallel for
    for (int y = 0; y < height; y++) {
        uint8_t *to = static_cast<uint8_t *>(pixels) + size_t(y) * info.stride;
        int top = int(int64_t(y) * result.photo.height / height), bottom = std::max(top + 1, int(int64_t(y + 1) * result.photo.height / height));
        for (int x = 0; x < width; x++, to += 4) {
            int left = int(int64_t(x) * result.photo.width / width), right = std::max(left + 1, int(int64_t(x + 1) * result.photo.width / width));
            float sum[3] = {0, 0, 0};
            int step = std::max(1, (right - left) / 4), count = 0;
            for (int v = top; v < bottom; v += step) for (int u = left; u < right; u += step) {
                const __fp16 *p = result.photo.at(u, v);
                for (int c = 0; c < 3; c++) sum[c] += float(p[c]);
                count++;
            }
            for (int c = 0; c < 3; c++) {
                float light = sum[c] / count;
                to[c] = uint8_t(std::clamp(toValue(light / std::cbrt(1 + held * light * light * light)) * 255 + 0.5f, 0.f, 255.f));
            }
            to[3] = 255;
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return true;
}
