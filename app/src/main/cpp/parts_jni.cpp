#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <memory>

#include <android/bitmap.h>
#include <jni.h>

// Hands parts of a photo to image models and takes them back, with and without finer steps than 8 bits.

namespace {

class Locked {
public:
    Locked(JNIEnv *env, jobject bitmap) : env(env), bitmap(bitmap) {
        if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
            info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return;
        void *place;
        if (AndroidBitmap_lockPixels(env, bitmap, &place) == ANDROID_BITMAP_RESULT_SUCCESS) pixels = static_cast<uint8_t *>(place);
    }
    ~Locked() {
        if (pixels) AndroidBitmap_unlockPixels(env, bitmap);
    }
    Locked(const Locked &) = delete;

    uint8_t *at(int x, int y) const { return pixels + size_t(y) * info.stride + size_t(x) * 4; }
    int width() const { return int(info.width); }
    int height() const { return int(info.height); }

    uint8_t *pixels = nullptr;

private:
    JNIEnv *env;
    jobject bitmap;
    AndroidBitmapInfo info{};
};

float toLight(float v) { return v <= 0.04045f ? v / 12.92f : std::pow((v + 0.055f) / 1.055f, 2.4f); }
float toValue(float l) { return l <= 0.0031308f ? l * 12.92f : 1.055f * std::pow(l, 1 / 2.4f) - 0.055f; }

/** How a photo that is brighter than white in places looks on a screen, as in Exposure. */
struct HeldBack {
    explicit HeldBack(float headroom) : amount(1 - 1 / (headroom * headroom * headroom)), top(toValue(headroom)) {}
    float amount;
    float top;

    float plain(float value) const {
        if (amount <= 0) return value;
        float light = toLight(value);
        return toValue(light / std::cbrt(1 + amount * light * light * light));
    }

    /** [value] with its plain look changed from [before] to [after]. */
    float moved(float value, float before, float after) const {
        if (amount <= 0) return std::clamp(after, 0.f, 1.f);
        // Near white, a small step on the screen is a large one in the photo. That must not make noise of its own.
        float slope = std::clamp((plain(value + 0.004f) - before) / 0.004f, 0.125f, 1.f);
        return std::clamp(value + (after - before) / slope, 0.f, top);
    }
};

/** Between -0.5 and 0.5, for steps that nobody sees. */
float dither(int x, int y) {
    float a = 0.06711056f * float(x) + 0.00583715f * float(y);
    float b = 52.9829189f * (a - std::floor(a));
    return b - std::floor(b) - 0.5f;
}

int mirrored(int at, int size) {
    if (size == 1) return 0;
    int round = 2 * (size - 1);
    at = std::abs(at) % round;
    return at < size ? at : round - at;
}

}  // namespace

#define PARTS(type, name) extern "C" JNIEXPORT type JNICALL Java_io_github_lsk0522_gyeol_raw_PhotoParts_##name

/** Red, green and blue from 0 to 1, and [extra] behind them unless it is below 0. Reaches past the edges like a mirror. */
PARTS(jboolean, read)(JNIEnv *env, jclass, jobject bitmap, jobject fine, jfloat headroom, jint left, jint top, jint width,
                      jint height, jfloat extra, jobject into) {
    Locked photo(env, bitmap);
    if (!photo.pixels) return false;
    auto *values = fine ? static_cast<const __fp16 *>(env->GetDirectBufferAddress(fine)) : nullptr;
    auto *out = static_cast<float *>(env->GetDirectBufferAddress(into));
    HeldBack look(headroom);
    int step = extra < 0 ? 3 : 4;
#pragma omp parallel for
    for (int y = 0; y < height; y++) {
        int row = mirrored(top + y, photo.height());
        float *to = out + size_t(y) * width * step;
        for (int x = 0; x < width; x++, to += step) {
            int column = mirrored(left + x, photo.width());
            for (int c = 0; c < 3; c++) {
                to[c] = values ? look.plain(values[(size_t(row) * photo.width() + column) * 3 + c])
                               : float(photo.at(column, row)[c]) / 255;
            }
            if (step == 4) to[3] = extra;
        }
    }
    return true;
}

/**
 * Puts [width] x [height] pixels of what a model made of [bitmap] into [result], which is [scale] times as large.
 *
 * @param made three numbers for each pixel, in rows of [madeWidth], from which [skip] are left out on each side
 */
PARTS(jboolean, write)(JNIEnv *env, jclass, jobject bitmap, jobject fine, jfloat headroom, jint scale, jobject made,
                       jint madeWidth, jint skip, jint left, jint top, jint width, jint height, jobject result,
                       jobject fineResult) {
    Locked photo(env, bitmap);
    Locked target(env, result);
    if (!photo.pixels || !target.pixels) return false;
    auto *values = fine ? static_cast<const __fp16 *>(env->GetDirectBufferAddress(fine)) : nullptr;
    auto *fineOut = fineResult ? static_cast<__fp16 *>(env->GetDirectBufferAddress(fineResult)) : nullptr;
    auto *from = static_cast<const float *>(env->GetDirectBufferAddress(made));
    HeldBack look(headroom);
#pragma omp parallel for
    for (int y = 0; y < height; y++) {
        const float *in = from + (size_t(y + skip) * madeWidth + skip) * 3;
        uint8_t *out = target.at(left, top + y);
        for (int x = 0; x < width; x++, in += 3, out += 4) {
            float shift = dither(left + x, top + y);
            for (int c = 0; c < 3; c++) out[c] = uint8_t(std::clamp(in[c] * 255 + 0.5f + shift, 0.f, 255.f));
            out[3] = 255;
            if (!values || !fineOut) continue;
            // Between the pixels of the smaller photo.
            float u = std::clamp((float(left + x) + 0.5f) / float(scale) - 0.5f, 0.f, float(photo.width() - 1));
            float v = std::clamp((float(top + y) + 0.5f) / float(scale) - 0.5f, 0.f, float(photo.height() - 1));
            int x0 = int(u), y0 = int(v), x1 = std::min(x0 + 1, photo.width() - 1), y1 = std::min(y0 + 1, photo.height() - 1);
            float a = u - float(x0), b = v - float(y0);
            for (int c = 0; c < 3; c++) {
                auto at = [&](int px, int py) { return float(values[(size_t(py) * photo.width() + px) * 3 + c]); };
                float old = (at(x0, y0) * (1 - a) + at(x1, y0) * a) * (1 - b) + (at(x0, y1) * (1 - a) + at(x1, y1) * a) * b;
                fineOut[(size_t(top + y) * target.width() + left + x) * 3 + c] = __fp16(look.moved(old, look.plain(old), in[c]));
            }
        }
    }
    return true;
}

/** [amount] of [other] and the rest of [bitmap], into [result]. All of them have the same size, and [result] can be [other]. */
PARTS(jboolean, mix)(JNIEnv *env, jclass, jobject bitmap, jobject fine, jobject other, jobject fineOther, jfloat amount,
                     jobject result, jobject fineResult) {
    bool same = env->IsSameObject(other, result);
    Locked one(env, bitmap);
    Locked two(env, other);
    std::unique_ptr<Locked> own = same ? nullptr : std::make_unique<Locked>(env, result);
    const Locked &out = same ? two : *own;
    if (!one.pixels || !two.pixels || !out.pixels) return false;
    auto *fineOne = fine ? static_cast<const __fp16 *>(env->GetDirectBufferAddress(fine)) : nullptr;
    auto *fineTwo = fineOther ? static_cast<const __fp16 *>(env->GetDirectBufferAddress(fineOther)) : nullptr;
    auto *fineOut = fineResult ? static_cast<__fp16 *>(env->GetDirectBufferAddress(fineResult)) : nullptr;
    int part = int(amount * 256 + 0.5f);
#pragma omp parallel for
    for (int y = 0; y < one.height(); y++) {
        const uint8_t *a = one.at(0, y), *b = two.at(0, y);
        uint8_t *to = out.at(0, y);
        for (int i = 0; i < one.width() * 4; i++) to[i] = uint8_t((a[i] * (256 - part) + b[i] * part + 128) >> 8);
        if (!fineOne || !fineTwo || !fineOut) continue;
        size_t row = size_t(y) * one.width() * 3;
        for (int i = 0; i < one.width() * 3; i++) {
            fineOut[row + i] = __fp16(float(fineOne[row + i]) * (1 - amount) + float(fineTwo[row + i]) * amount);
        }
    }
    return true;
}

/** Room for fine pixels that [RawFile.release] gives back. */
PARTS(jobject, allocate)(JNIEnv *env, jclass, jlong bytes) {
    void *room = std::malloc(size_t(bytes));
    if (!room) return nullptr;
    jobject buffer = env->NewDirectByteBuffer(room, bytes);
    if (!buffer) std::free(room);
    return buffer;
}
