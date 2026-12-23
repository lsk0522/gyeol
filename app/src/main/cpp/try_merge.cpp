#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>

#include "merge.h"

// For trying it on a computer: try_merge hdr|round|cylinder|flat out.ppm focal one.ppm two.ppm ...
// The result is as bright as the photos, and out.ppm.half is the same with half of the light.

static float toLight(float v) { return v <= 0.04045f ? v / 12.92f : std::pow((v + 0.055f) / 1.055f, 2.4f); }
static float toValue(float l) { return l <= 0.0031308f ? l * 12.92f : 1.055f * std::pow(l, 1 / 2.4f) - 0.055f; }

static void write(const std::string &name, const merge::Photo &photo, float gain) {
    FILE *file = std::fopen(name.c_str(), "wb");
    std::fprintf(file, "P6 %d %d 255\n", photo.width, photo.height);
    std::vector<uint8_t> bytes(photo.light.size());
    for (size_t i = 0; i < bytes.size(); i++) bytes[i] = uint8_t(std::lround(255 * toValue(std::min(1.f, std::max(0.f, float(photo.light[i]) * gain)))));
    std::fwrite(bytes.data(), 1, bytes.size(), file);
    std::fclose(file);
}

int main(int count, char **words) {
    std::vector<merge::Photo> photos;
    for (int i = 4; i < count; i++) {
        merge::Photo photo;
        FILE *file = std::fopen(words[i], "rb");
        if (!file || std::fscanf(file, "P6 %d %d 255", &photo.width, &photo.height) != 2) return 1;
        std::fgetc(file);
        std::vector<uint8_t> bytes(size_t(photo.width) * photo.height * 3);
        if (std::fread(bytes.data(), 1, bytes.size(), file) != bytes.size()) return 1;
        std::fclose(file);
        photo.light.resize(bytes.size());
        for (size_t k = 0; k < bytes.size(); k++) photo.light[k] = __fp16(toLight(bytes[k] / 255.f));
        photo.focal = float(std::atof(words[3]));
        photos.push_back(std::move(photo));
    }
    merge::Work work;
    merge::Result result;
    std::string what = words[1];
    const char *cleans = std::getenv("CLEANS");
    bool ok = what == "hdr" ? work.hdr(photos, true, cleans ? std::atoi(cleans) : 2, result)
                            : work.panorama(photos, what == "round" ? merge::Shape::ROUND : what == "flat" ? merge::Shape::FLAT : merge::Shape::CYLINDER,
                                            std::getenv("WHOLE") == nullptr, 60'000'000, result);
    std::printf("%s %d x %d headroom %.2f used %d problem %d\n", ok ? "ok" : "failed", result.photo.width, result.photo.height, result.headroom,
                result.used, int(work.problem));
    if (!ok) return 2;
    write(words[2], result.photo, 1);
    write(std::string(words[2]) + ".half", result.photo, 1 / result.headroom);
}
