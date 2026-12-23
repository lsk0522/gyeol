#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "opcodes.h"

/** One photo as the sensor saw it, from its file to a picture in linear light. */
class RawPhoto {
public:
    RawPhoto();
    ~RawPhoto();

    /** The file has to stay in memory until the photo is developed. False when it is no raw photo that can be read. */
    bool open(const uint8_t *file, size_t size);

    /** Size of the full photo once upright. */
    uint32_t fullWidth() const;
    uint32_t fullHeight() const;

    /** Stops of light the maker of the camera wants to have added. */
    float baselineExposure() const;

    /** What the maker of a DNG file calls the camera. */
    std::string cameraName() const;

    /** The finished picture that cameras put next to the raw one: a JPEG file. Empty when there is none. */
    std::vector<uint8_t> preview();

    /**
     * Makes the picture, with its longer side at most [maxEdge] pixels.
     *
     * @param isWide Display P3 instead of sRGB
     * @param progress is told what part is done, and stops the work by returning false
     * @return 0, or an error number of LibRaw
     */
    int develop(uint32_t maxEdge, bool isWide, bool (*progress)(void *, float), void *context);

    /** Of the developed picture. Three numbers for each pixel, red, green and blue, in linear light. */
    uint32_t width = 0;
    uint32_t height = 0;
    uint16_t *pixels = nullptr;

    /** How often each brightness occurs, in [kSteps] steps for each doubling of the light, from 1 to 65535. */
    static constexpr int kSteps = 32;
    std::array<int32_t, 16 * kSteps> brightness() const;

private:
    class Developer;
    std::unique_ptr<Developer> raw;
    std::vector<uint8_t> unpacked;
    Opcodes onSensor, onColors;

    void brighten();
    bool finish(uint32_t maxEdge);
    void unbend(std::unique_ptr<uint16_t[], void (*)(void *)> &from, uint32_t across, uint32_t down);
};
