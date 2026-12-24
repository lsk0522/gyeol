#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <vector>

/**
 * Makes one photo out of several: one that is neither too dark nor too bright anywhere, or a wide one.
 *
 * Everything is counted in light, where 1 is the white of a screen. Nothing in here knows about Android.
 */
namespace merge {

/** Red, green and blue as light, row by row. */
struct Photo {
    int width = 0, height = 0;
    std::vector<__fp16> light;
    /** How far away the picture seems, in its own pixels, or 0 when nobody knows. */
    float focal = 0;
    /** Where the numbers stop telling how bright it was. */
    float white = 1;

    const __fp16 *at(int x, int y) const { return light.data() + (size_t(y) * width + x) * 3; }
};

enum class Problem { NONE, NO_MATCH, NO_MEMORY, STOPPED };

/** How the round world is laid onto flat paper. */
enum class Shape { ROUND, CYLINDER, FLAT };

struct Result {
    Photo photo;
    /** The brightest light in it. */
    float headroom = 1;
    /** 1 where a photo was, for each pixel. Empty when that is everywhere. */
    std::vector<uint8_t> covered;
    /** How many of the photos are in it. */
    int used = 0;
};

class Work {
public:
    std::atomic<float> progress{0};
    std::atomic<bool> stopped{false};
    Problem problem = Problem::NONE;

    /**
     * One photo with the light of all, as large as the middle one.
     *
     * @param aligns whether they were held by hand
     * @param cleans how eagerly things that moved are taken from only one photo, 0 to 3
     */
    bool hdr(std::vector<Photo> &photos, bool aligns, int cleans, Result &result);

    /**
     * One wide photo.
     *
     * @param mostPixels how large it may get
     * @param crops whether to leave out the uneven rim
     */
    bool panorama(std::vector<Photo> &photos, Shape shape, bool crops, int64_t mostPixels, Result &result);

private:
    bool stop() {
        if (stopped) problem = Problem::STOPPED;
        return stopped;
    }
};

}  // namespace merge
