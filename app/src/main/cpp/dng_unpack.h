#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

/**
 * LibRaw cannot read DNG files that are packed with JPEG XL, as newer phones write them. This writes such a file anew
 * with plain numbers in place of the packed ones, and everything else as it was.
 *
 * @return nothing when the file is not of this kind, or is damaged
 */
std::vector<uint8_t> unpackJpegXl(const uint8_t *file, size_t size);
