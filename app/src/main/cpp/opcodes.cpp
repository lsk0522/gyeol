#include "opcodes.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace {

/** Opcodes are always written with the highest byte first. */
class Reader {
public:
    Reader(const uint8_t *from, const uint8_t *end) : from(from), end(end) {}

    bool isBroken = false;

    uint64_t whole(int bytes) {
        if (end - from < bytes) {
            isBroken = true;
            return 0;
        }
        uint64_t value = 0;
        for (int i = 0; i < bytes; i++) value = value << 8 | *from++;
        return value;
    }

    uint32_t integer() { return uint32_t(whole(4)); }

    float real() {
        uint32_t bits = integer();
        float value;
        std::memcpy(&value, &bits, 4);
        return value;
    }

    double precise() {
        uint64_t bits = whole(8);
        double value;
        std::memcpy(&value, &bits, 8);
        return value;
    }

    Reader part(uint32_t size) {
        if (size_t(end - from) < size) isBroken = true;
        Reader inside(from, isBroken ? from : from + size);
        from = inside.end;
        return inside;
    }

private:
    const uint8_t *from;
    const uint8_t *end;
};

constexpr uint32_t kWarp = 1, kVignette = 3, kGainMap = 9;

}  // namespace

float GainMap::at(float y, float x, uint32_t layer) const {
    auto place = [](double at, uint32_t points) { return std::clamp(at, 0.0, points - 1.0); };
    double v = down > 1 ? place((y - startDown) / spacingDown, down) : 0;
    double h = across > 1 ? place((x - startAcross) / spacingAcross, across) : 0;
    uint32_t row = uint32_t(v), column = uint32_t(h);
    uint32_t below = std::min(row + 1, down - 1), next = std::min(column + 1, across - 1);
    float partDown = float(v - row), partAcross = float(h - column);
    auto gain = [&](uint32_t r, uint32_t c) { return gains[(size_t(r) * across + c) * layers + std::min(layer, layers - 1)]; };
    return (gain(row, column) * (1 - partAcross) + gain(row, next) * partAcross) * (1 - partDown) +
           (gain(below, column) * (1 - partAcross) + gain(below, next) * partAcross) * partDown;
}

void Opcodes::read(const void *data, size_t size) {
    if (!data || size < 4) return;
    auto *bytes = static_cast<const uint8_t *>(data);
    Reader list(bytes, bytes + size);
    uint32_t count = list.integer();
    for (uint32_t i = 0; i < count && !list.isBroken; i++) {
        uint32_t id = list.integer();
        list.integer();  // The version of DNG it needs.
        list.integer();  // Flags.
        Reader in = list.part(list.integer());
        if (id == kWarp) {
            Warp warp;
            uint32_t planes = in.integer();
            if (planes < 1 || planes > 4) continue;
            for (uint32_t p = 0; p < planes; p++) {
                Warp::Plane plane{};
                for (double &k : plane.radial) k = in.precise();
                for (double &k : plane.tangential) k = in.precise();
                warp.planes.push_back(plane);
            }
            warp.centerX = in.precise();
            warp.centerY = in.precise();
            if (!in.isBroken) warps.push_back(warp);
        } else if (id == kVignette) {
            Vignette vignette{};
            for (double &k : vignette.k) k = in.precise();
            vignette.centerX = in.precise();
            vignette.centerY = in.precise();
            if (!in.isBroken) vignettes.push_back(vignette);
        } else if (id == kGainMap) {
            GainMap map{};
            for (uint32_t *value : {&map.top, &map.left, &map.bottom, &map.right, &map.plane, &map.planes, &map.rowPitch,
                                    &map.columnPitch, &map.down, &map.across}) {
                *value = in.integer();
            }
            for (double *value : {&map.spacingDown, &map.spacingAcross, &map.startDown, &map.startAcross}) *value = in.precise();
            map.layers = in.integer();
            uint64_t numbers = uint64_t(map.down) * map.across * map.layers;
            if (in.isBroken || numbers == 0 || numbers > 1'000'000 || map.rowPitch == 0 || map.columnPitch == 0) continue;
            if ((map.down > 1 && !(map.spacingDown > 0)) || (map.across > 1 && !(map.spacingAcross > 0))) continue;
            map.gains.resize(numbers);
            bool isSensible = true;
            for (float &gain : map.gains) {
                gain = in.real();
                isSensible = isSensible && std::isfinite(gain) && gain >= 0;
            }
            if (!in.isBroken && isSensible) gains.push_back(std::move(map));
        }
    }
}
