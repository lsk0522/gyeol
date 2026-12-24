#include "raw_photo.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>

#include <libraw/libraw.h>

#include "dng_unpack.h"

namespace {

struct Listener {
    bool (*tell)(void *, float);
    void *context;
};

/** How far along each step of LibRaw is, judged by the time they take. */
int onProgress(void *data, LibRaw_progress stage, int, int) {
    auto *listener = static_cast<Listener *>(data);
    float part = stage < LIBRAW_PROGRESS_RAW2_IMAGE ? 0.1f : (stage < LIBRAW_PROGRESS_INTERPOLATE ? 0.3f
        : (stage < LIBRAW_PROGRESS_CONVERT_RGB ? 0.6f : 0.8f));
    return listener->tell(listener->context, part) ? 0 : 1;
}

uint16_t toWhole(float value) { return uint16_t(std::clamp(value, 0.f, 65535.f) + 0.5f); }

/** Between the four pixels in each direction around a place, which keeps more detail than the nearest two. */
float cubic(const uint16_t *pixels, uint32_t width, uint32_t height, float x, float y, int channel) {
    int left = int(std::floor(x)), top = int(std::floor(y));
    float u = x - left, v = y - top;
    auto weights = [](float t, float *w) {
        w[0] = t * (-0.5f + t * (1 - 0.5f * t));
        w[1] = 1 + t * t * (-2.5f + 1.5f * t);
        w[2] = t * (0.5f + t * (2 - 1.5f * t));
        w[3] = t * t * (-0.5f + 0.5f * t);
    };
    float across[4], down[4];
    weights(u, across);
    weights(v, down);
    float sum = 0;
    for (int j = 0; j < 4; j++) {
        const uint16_t *row = pixels + size_t(std::clamp(top - 1 + j, 0, int(height) - 1)) * width * 3 + channel;
        float line = 0;
        for (int i = 0; i < 4; i++) line += across[i] * row[size_t(std::clamp(left - 1 + i, 0, int(width) - 1)) * 3];
        sum += down[j] * line;
    }
    return sum;
}

}  // namespace

/** LibRaw with a way in, right after the black of the sensor has been taken off. */
class RawPhoto::Developer : public LibRaw {
public:
    RawPhoto *photo = nullptr;

    void brightenFirst() {
        callbacks.pre_scalecolors_cb = [](void *self) { static_cast<Developer *>(static_cast<LibRaw *>(self))->photo->brighten(); };
    }
};

RawPhoto::RawPhoto() : raw(new Developer()) { raw->photo = this; }

RawPhoto::~RawPhoto() { std::free(pixels); }

bool RawPhoto::open(const uint8_t *file, size_t size) {
    unpacked = unpackJpegXl(file, size);
    if (!unpacked.empty()) {
        file = unpacked.data();
        size = unpacked.size();
    }
    if (raw->open_buffer(file, size) != LIBRAW_SUCCESS) return false;
    if (raw->imgdata.idata.raw_count < 1 || raw->imgdata.sizes.width == 0) return false;
    const auto &lists = raw->imgdata.color.dng_levels.rawopcodes;
    onSensor.read(lists[1].data, lists[1].len);
    onColors.read(lists[2].data, lists[2].len);
    return true;
}

uint32_t RawPhoto::fullWidth() const {
    const auto &sizes = raw->imgdata.sizes;
    return sizes.flip & 4 ? sizes.iheight : sizes.iwidth;
}

uint32_t RawPhoto::fullHeight() const {
    const auto &sizes = raw->imgdata.sizes;
    return sizes.flip & 4 ? sizes.iwidth : sizes.iheight;
}

float RawPhoto::baselineExposure() const {
    float stops = raw->imgdata.color.dng_levels.baseline_exposure;
    return std::isfinite(stops) && std::fabs(stops) < 10 ? stops : 0;
}

std::string RawPhoto::cameraName() const { return raw->imgdata.color.UniqueCameraModel; }

std::vector<uint8_t> RawPhoto::preview() {
    if (raw->unpack_thumb() != LIBRAW_SUCCESS) return {};
    const auto &thumb = raw->imgdata.thumbnail;
    if (thumb.tformat != LIBRAW_THUMBNAIL_JPEG || !thumb.thumb) return {};
    auto *bytes = reinterpret_cast<const uint8_t *>(thumb.thumb);
    return {bytes, bytes + thumb.tlength};
}

/** Evens out the light, before the colours of neighbouring pixels are mixed. */
void RawPhoto::brighten() {
    auto &data = raw->imgdata;
    uint32_t height = data.sizes.iheight, width = data.sizes.iwidth;
    bool isMosaic = data.idata.filters > 1000;
    for (const GainMap &map : onSensor.gains) {
        for (int color = 0; color < 4; color++) {
            uint32_t layer = 0;
            if (isMosaic) {
                // Each map belongs to one of the four pixels that make up a colour.
                uint32_t row = 0, column = 0;
                bool isHere = false;
                for (uint32_t place = 0; place < 4 && !isHere; place++) {
                    row = place / 2;
                    column = place % 2;
                    int here = raw->FC(int(row), int(column));
                    // LibRaw counts the second green as the fourth colour in half-size pictures only.
                    bool isSecondGreen = here == 1 && data.params.half_size && raw->FC(0, 0) != 1 && row == 1;
                    isHere = (isSecondGreen ? 3 : here) == color &&
                        (row + map.rowPitch - map.top % map.rowPitch) % map.rowPitch == 0 &&
                        (column + map.columnPitch - map.left % map.columnPitch) % map.columnPitch == 0;
                }
                if (!isHere) continue;
            } else {
                if (color < int(map.plane) || color >= int(map.plane + map.planes)) continue;
                layer = color - map.plane;
            }
            bool isSpread = isMosaic && !data.params.half_size;
#pragma omp parallel for
            for (int y = 0; y < int(height); y++) {
                for (uint32_t x = 0; x < width; x++) {
                    if (isSpread && ((y + map.rowPitch - map.top % map.rowPitch) % map.rowPitch ||
                                     (x + map.columnPitch - map.left % map.columnPitch) % map.columnPitch)) continue;
                    uint16_t &value = data.image[size_t(y) * width + x][color];
                    if (value) value = toWhole(value * map.at((y + 0.5f) / height, (x + 0.5f) / width, layer));
                }
            }
        }
    }
}

int RawPhoto::develop(uint32_t maxEdge, bool isWide, bool (*progress)(void *, float), void *context) {
    Listener listener{progress, context};
    raw->set_progress_handler(onProgress, &listener);
    auto &params = raw->imgdata.params;
    params.use_camera_wb = 1;
    params.output_color = isWide ? 7 : 1;
    params.output_bps = 16;
    params.no_auto_bright = 1;
    params.gamm[0] = params.gamm[1] = 1;
    // Where one colour is burnt out, the others still tell how bright it was.
    params.highlight = 2;
    params.user_qual = 3;
    // Two by two pixels make one, which needs no guessing between them and is many times faster.
    params.half_size = std::max(fullWidth(), fullHeight()) / 2 >= maxEdge;
    int error = raw->unpack();
    if (error != LIBRAW_SUCCESS) return error;
    if (!onSensor.gains.empty()) raw->brightenFirst();
    error = raw->dcraw_process();
    if (error != LIBRAW_SUCCESS) return error;
    if (!finish(maxEdge)) return LIBRAW_UNSUFFICIENT_MEMORY;
    raw->recycle();
    unpacked = {};
    return progress(context, 0.95f) ? LIBRAW_SUCCESS : LIBRAW_CANCELLED_BY_CALLBACK;
}

/** Corrects what the lens did, turns the picture upright and makes it as small as it should be. */
bool RawPhoto::finish(uint32_t maxEdge) {
    auto &data = raw->imgdata;
    uint32_t across = data.sizes.width, down = data.sizes.height;
    int flip = data.sizes.flip;
    bool isGrey = data.idata.colors == 1;
    std::unique_ptr<uint16_t[], void (*)(void *)> plain(
        static_cast<uint16_t *>(std::malloc(size_t(across) * down * 6)), [](void *memory) { std::free(memory); });
    if (!plain) return false;
#pragma omp parallel for
    for (int64_t i = 0; i < int64_t(across) * down; i++) {
        for (int c = 0; c < 3; c++) plain[i * 3 + c] = data.image[i][isGrey ? 0 : c];
    }
    raw->free_image();
    unbend(plain, across, down);

    bool isSideways = flip & 4;
    uint32_t uprightWidth = isSideways ? down : across, uprightHeight = isSideways ? across : down;
    double shrink = std::min(1.0, double(maxEdge) / std::max(uprightWidth, uprightHeight));
    width = std::max(1u, uint32_t(uprightWidth * shrink + 0.5));
    height = std::max(1u, uint32_t(uprightHeight * shrink + 0.5));
    std::free(pixels);
    pixels = static_cast<uint16_t *>(std::malloc(size_t(width) * height * 6));
    if (!pixels) return false;
    // From an upright place to where it is in the picture as it was taken, as LibRaw does it.
    auto source = [&](uint32_t x, uint32_t y) {
        uint32_t row = isSideways ? x : y, column = isSideways ? y : x;
        if (flip & 2) row = down - 1 - row;
        if (flip & 1) column = across - 1 - column;
        return &plain[(size_t(row) * across + column) * 3];
    };
    double stepX = double(uprightWidth) / width, stepY = double(uprightHeight) / height;
#pragma omp parallel for schedule(static, 16)
    for (int y = 0; y < int(height); y++) {
        uint16_t *out = pixels + size_t(y) * width * 3;
        if (shrink == 1) {
            for (uint32_t x = 0; x < width; x++) std::copy_n(source(x, y), 3, out + x * 3);
            continue;
        }
        // The average of what lies under each new pixel, parts of pixels included.
        double top = y * stepY, bottom = std::min(top + stepY, double(uprightHeight));
        for (uint32_t x = 0; x < width; x++) {
            double left = x * stepX, right = std::min(left + stepX, double(uprightWidth));
            double sum[3] = {}, total = 0;
            for (uint32_t v = uint32_t(top); v < bottom; v++) {
                double high = std::min(bottom, v + 1.0) - std::max(top, double(v));
                for (uint32_t u = uint32_t(left); u < right; u++) {
                    double share = high * (std::min(right, u + 1.0) - std::max(left, double(u)));
                    const uint16_t *pixel = source(u, v);
                    for (int c = 0; c < 3; c++) sum[c] += share * pixel[c];
                    total += share;
                }
            }
            for (int c = 0; c < 3; c++) out[x * 3 + c] = toWhole(float(sum[c] / total));
        }
    }
    return true;
}

void RawPhoto::unbend(std::unique_ptr<uint16_t[], void (*)(void *)> &from, uint32_t across, uint32_t down) {
    auto reach = [&](double centerX, double centerY) {
        return std::hypot(std::max(centerX, 1 - centerX) * across, std::max(centerY, 1 - centerY) * down);
    };
    for (const Vignette &v : onColors.vignettes) {
        double cx = v.centerX * across, cy = v.centerY * down, m = reach(v.centerX, v.centerY);
#pragma omp parallel for
        for (int y = 0; y < int(down); y++) {
            for (uint32_t x = 0; x < across; x++) {
                double dx = (x + 0.5 - cx) / m, dy = (y + 0.5 - cy) / m, r = dx * dx + dy * dy;
                float gain = float(1 + r * (v.k[0] + r * (v.k[1] + r * (v.k[2] + r * (v.k[3] + r * v.k[4])))));
                uint16_t *pixel = &from[(size_t(y) * across + x) * 3];
                for (int c = 0; c < 3; c++) pixel[c] = toWhole(pixel[c] * gain);
            }
        }
    }
    for (const Warp &warp : onColors.warps) {
        std::unique_ptr<uint16_t[], void (*)(void *)> to(
            static_cast<uint16_t *>(std::malloc(size_t(across) * down * 6)), [](void *memory) { std::free(memory); });
        if (!to) return;  // Bent lines are better than no picture.
        double cx = warp.centerX * across, cy = warp.centerY * down, m = reach(warp.centerX, warp.centerY);
#pragma omp parallel for
        for (int y = 0; y < int(down); y++) {
            for (uint32_t x = 0; x < across; x++) {
                double dx = (x + 0.5 - cx) / m, dy = (y + 0.5 - cy) / m, r = dx * dx + dy * dy;
                for (int c = 0; c < 3; c++) {
                    const Warp::Plane &p = warp.planes[std::min<size_t>(c, warp.planes.size() - 1)];
                    double f = p.radial[0] + r * (p.radial[1] + r * (p.radial[2] + r * p.radial[3]));
                    double sideX = p.tangential[0] * 2 * dx * dy + p.tangential[1] * (r + 2 * dx * dx);
                    double sideY = p.tangential[1] * 2 * dx * dy + p.tangential[0] * (r + 2 * dy * dy);
                    float sx = float(cx + m * (f * dx + sideX) - 0.5), sy = float(cy + m * (f * dy + sideY) - 0.5);
                    to[(size_t(y) * across + x) * 3 + c] = toWhole(cubic(from.get(), across, down, sx, sy, c));
                }
            }
        }
        from = std::move(to);
    }
}

std::array<int32_t, 16 * RawPhoto::kSteps> RawPhoto::brightness() const {
    std::array<int32_t, 16 * kSteps> counts{};
    for (size_t i = 0; i < size_t(width) * height; i++) {
        const uint16_t *pixel = pixels + i * 3;
        float light = 0.2126f * pixel[0] + 0.7152f * pixel[1] + 0.0722f * pixel[2];
        counts[std::clamp(int(std::log2(std::max(light, 1.f)) * kSteps), 0, 16 * kSteps - 1)]++;
    }
    return counts;
}
