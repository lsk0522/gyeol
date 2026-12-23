#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

/**
 * How much brighter a place has to get because the lens let less light through there.
 * The numbers lie over the picture like a coarse grid.
 */
struct GainMap {
    uint32_t top, left, bottom, right, plane, planes, rowPitch, columnPitch, down, across, layers;
    double spacingDown, spacingAcross, startDown, startAcross;
    std::vector<float> gains;

    /** @param y and [x] from 0 to 1 over the whole picture */
    float at(float y, float x, uint32_t layer) const;
};

/** Where each colour really is when a lens bends straight lines. The first plane counts for all when there is only one. */
struct Warp {
    struct Plane { double radial[4], tangential[2]; };
    std::vector<Plane> planes;
    double centerX, centerY;
};

/** Lenses let less light through towards the corners. */
struct Vignette {
    double k[5];
    double centerX, centerY;
};

/** What the maker of a camera wrote into a DNG file about its lens. Anything unknown is left out. */
struct Opcodes {
    std::vector<GainMap> gains;
    std::vector<Warp> warps;
    std::vector<Vignette> vignettes;

    void read(const void *data, size_t size);
};
