// Develops a photo on a computer: try_raw photo.dng picture.ppm [longest side]
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iterator>

#include "raw_photo.h"

int main(int count, char **words) {
    if (count < 3) return 2;
    std::ifstream in(words[1], std::ios::binary);
    std::vector<char> bytes((std::istreambuf_iterator<char>(in)), {});
    auto start = std::chrono::steady_clock::now();
    RawPhoto photo;
    if (!photo.open(reinterpret_cast<uint8_t *>(bytes.data()), bytes.size())) return std::puts("not a raw photo"), 1;
    std::printf("full %u x %u, baseline %.2f, preview %zu bytes\n", photo.fullWidth(), photo.fullHeight(),
                photo.baselineExposure(), photo.preview().size());
    int error = photo.develop(count > 3 ? std::atoi(words[3]) : 100000, false, [](void *, float) { return true; }, nullptr);
    if (error) return std::printf("error %d\n", error), 1;
    std::printf("made %u x %u in %.2f s\n", photo.width, photo.height,
                std::chrono::duration<double>(std::chrono::steady_clock::now() - start).count());
    std::ofstream out(words[2], std::ios::binary);
    out << "P6\n" << photo.width << ' ' << photo.height << "\n65535\n";
    for (size_t i = 0; i < size_t(photo.width) * photo.height * 3; i++) {
        out.put(char(photo.pixels[i] >> 8)).put(char(photo.pixels[i]));
    }
}
