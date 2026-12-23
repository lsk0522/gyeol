#include "dng_unpack.h"

#include <algorithm>
#include <cstring>

#include <jxl/decode.h>

namespace {

constexpr uint16_t kJpegXl = 52546;
constexpr uint64_t kMostPixels = 400'000'000;

enum Tag : uint16_t {
    kWidth = 256, kHeight = 257, kBits = 258, kCompression = 259, kStripOffsets = 273, kSamples = 277,
    kRowsPerStrip = 278, kStripBytes = 279, kPlanar = 284, kPredictor = 317, kTileWidth = 322, kTileHeight = 323,
    kTileOffsets = 324, kTileBytes = 325, kSubDirectories = 330, kRowInterleave = 50975, kColumnInterleave = 52547,
};

/** Reads and changes numbers in a TIFF file in its own byte order. Reading past the end gives 0. */
class File {
public:
    File(const uint8_t *data, size_t size) : isBig(size > 2 && data[0] == 'M'), data(data), length(size) {}

    const bool isBig;

    size_t size() const { return length; }
    const uint8_t *at(size_t place) const { return data + place; }

    uint32_t get(size_t place, int count) const {
        if (place + count > length) return 0;
        uint32_t value = 0;
        for (int i = 0; i < count; i++) value |= uint32_t(data[place + i]) << 8 * (isBig ? count - 1 - i : i);
        return value;
    }

    void put(size_t place, int count, uint32_t value) {
        if (place + count > length) return;
        if (own.empty()) keep(length);
        for (int i = 0; i < count; i++) own[place + i] = uint8_t(value >> 8 * (isBig ? count - 1 - i : i));
    }

    /** Makes room at the end, on an even place as TIFF wants it. */
    uint8_t *grow(size_t count, size_t &start) {
        start = (length + 1) & ~size_t(1);
        keep(start + count);
        return own.data() + start;
    }

    std::vector<uint8_t> take() { return std::move(own); }

private:
    const uint8_t *data;
    size_t length;
    std::vector<uint8_t> own;

    void keep(size_t size) {
        if (own.empty()) {
            own.reserve(size);
            own.assign(data, data + length);
        }
        own.resize(size);
        data = own.data();
        length = size;
    }
};

struct Entry {
    size_t at = 0;
    uint16_t type = 0;
    uint32_t count = 0;

    explicit operator bool() const { return at != 0; }
    int width() const { return type == 3 ? 2 : (type == 1 ? 1 : 4); }
    size_t place(const File &file) const {
        return uint64_t(count) * width() <= 4 ? at + 8 : file.get(at + 8, 4);
    }
    uint32_t value(const File &file, uint32_t index = 0) const {
        return index < count ? file.get(place(file) + size_t(index) * width(), width()) : 0;
    }
};

Entry find(const File &file, size_t directory, Tag tag) {
    uint32_t entries = file.get(directory, 2);
    for (uint32_t i = 0; i < entries; i++) {
        size_t at = directory + 2 + 12 * size_t(i);
        if (file.get(at, 2) == tag) return {at, uint16_t(file.get(at + 2, 2)), file.get(at + 4, 4)};
    }
    return {};
}

uint32_t number(const File &file, size_t directory, Tag tag, uint32_t otherwise) {
    Entry entry = find(file, directory, tag);
    return entry ? entry.value(file) : otherwise;
}

/** Unpacks one tile into [out], which holds [width] x [height] places of [samples] numbers. */
bool decode(const uint8_t *data, size_t size, uint32_t width, uint32_t height, uint32_t samples, std::vector<uint16_t> &out) {
    JxlDecoder *decoder = JxlDecoderCreate(nullptr);
    if (!decoder) return false;
    bool worked = false;
    JxlBasicInfo info{};
    std::vector<uint16_t> whole;
    JxlDecoderSubscribeEvents(decoder, JXL_DEC_BASIC_INFO | JXL_DEC_FULL_IMAGE);
    JxlDecoderSetKeepOrientation(decoder, JXL_TRUE);
    JxlDecoderSetInput(decoder, data, size);
    JxlDecoderCloseInput(decoder);
    for (bool goesOn = true; goesOn;) {
        switch (JxlDecoderProcessInput(decoder)) {
            case JXL_DEC_BASIC_INFO:
                goesOn = JxlDecoderGetBasicInfo(decoder, &info) == JXL_DEC_SUCCESS && info.num_color_channels == samples &&
                    uint64_t(info.xsize) * info.ysize <= kMostPixels;
                break;
            case JXL_DEC_NEED_IMAGE_OUT_BUFFER: {
                JxlPixelFormat format{samples, JXL_TYPE_UINT16, JXL_NATIVE_ENDIAN, 0};
                whole.resize(size_t(info.xsize) * info.ysize * samples);
                goesOn = JxlDecoderSetImageOutBuffer(decoder, &format, whole.data(), whole.size() * 2) == JXL_DEC_SUCCESS;
                // The numbers as they were packed, instead of stretched to 16 bits.
                JxlBitDepth depth{JXL_BIT_DEPTH_FROM_CODESTREAM, 0, 0};
                if (info.exponent_bits_per_sample == 0) JxlDecoderSetImageOutBitDepth(decoder, &depth);
                break;
            }
            case JXL_DEC_FULL_IMAGE:
                break;
            case JXL_DEC_SUCCESS:
                worked = !whole.empty();
                goesOn = false;
                break;
            default:
                goesOn = false;
        }
    }
    JxlDecoderDestroy(decoder);
    if (!worked) return false;
    // Tiles at the edge can be packed smaller than the others.
    for (uint32_t y = 0; y < std::min(height, info.ysize); y++) {
        std::copy_n(&whole[size_t(y) * info.xsize * samples], size_t(std::min(width, info.xsize)) * samples,
                    &out[size_t(y) * width * samples]);
    }
    return true;
}

/** Where row or column [from] of a stored picture belongs, when every [fields]th of them was stored first. */
std::vector<uint32_t> spread(uint32_t size, uint32_t fields) {
    std::vector<uint32_t> to;
    to.reserve(size);
    for (uint32_t field = 0; field < fields; field++) {
        for (uint32_t i = field; i < size; i += fields) to.push_back(i);
    }
    return to;
}

bool unpack(File &file, size_t directory) {
    uint32_t width = number(file, directory, kWidth, 0);
    uint32_t height = number(file, directory, kHeight, 0);
    uint32_t samples = number(file, directory, kSamples, 1);
    bool tiled = bool(find(file, directory, kTileOffsets));
    uint32_t tileWidth = tiled ? number(file, directory, kTileWidth, 0) : width;
    uint32_t tileHeight = tiled ? number(file, directory, kTileHeight, 0)
                                : std::min(height, number(file, directory, kRowsPerStrip, height));
    Entry offsets = find(file, directory, tiled ? kTileOffsets : kStripOffsets);
    Entry sizes = find(file, directory, tiled ? kTileBytes : kStripBytes);
    if (!width || !height || !tileWidth || !tileHeight || !offsets || !sizes || (samples != 1 && samples != 3) ||
        uint64_t(width) * height > kMostPixels || uint64_t(tileWidth) * tileHeight > kMostPixels ||
        number(file, directory, kPlanar, 1) != 1) {
        return false;
    }
    uint32_t across = (width + tileWidth - 1) / tileWidth;
    uint32_t down = (height + tileHeight - 1) / tileHeight;
    if (offsets.count < uint64_t(across) * down || sizes.count < uint64_t(across) * down) return false;

    std::vector<uint16_t> picture(size_t(width) * height * samples);
    std::vector<uint32_t> columns = spread(width, std::clamp(number(file, directory, kColumnInterleave, 1), 1u, width));
    std::vector<uint32_t> rows = spread(height, std::clamp(number(file, directory, kRowInterleave, 1), 1u, height));
    bool worked = true;
#pragma omp parallel for schedule(dynamic) reduction(&& : worked)
    for (uint32_t tile = 0; tile < across * down; tile++) {
        size_t start = offsets.value(file, tile);
        size_t size = sizes.value(file, tile);
        std::vector<uint16_t> part(size_t(tileWidth) * tileHeight * samples);
        if (start + size > file.size() ||
            !decode(file.at(start), size, tileWidth, tileHeight, samples, part)) {
            worked = false;
            continue;
        }
        uint32_t left = tile % across * tileWidth;
        uint32_t top = tile / across * tileHeight;
        for (uint32_t y = top; y < std::min(height, top + tileHeight); y++) {
            for (uint32_t x = left; x < std::min(width, left + tileWidth); x++) {
                std::copy_n(&part[(size_t(y - top) * tileWidth + (x - left)) * samples], samples,
                            &picture[(size_t(rows[y]) * width + columns[x]) * samples]);
            }
        }
    }
    if (!worked) return false;

    // One plain strip takes the place of the tiles. The entries stay where they are, so their order does too.
    size_t bytes = picture.size() * 2;
    if (file.size() + bytes + 2 > UINT32_MAX) return false;
    size_t start;
    uint8_t *out = file.grow(bytes, start);
    for (uint16_t value : picture) {
        *out++ = uint8_t(file.isBig ? value >> 8 : value);
        *out++ = uint8_t(file.isBig ? value : value >> 8);
    }
    auto set = [&](Tag tag, uint32_t value) {
        if (Entry entry = find(file, directory, tag)) {
            file.put(entry.at + 2, 2, 4);
            file.put(entry.at + 4, 4, 1);
            file.put(entry.at + 8, 4, value);
        }
    };
    if (Entry bits = find(file, directory, kBits)) {
        for (uint32_t i = 0; i < bits.count; i++) file.put(bits.place(file) + size_t(i) * bits.width(), bits.width(), 16);
    }
    if (tiled) {
        set(kTileWidth, width);
        set(kTileHeight, height);
        set(kTileOffsets, uint32_t(start));
        set(kTileBytes, uint32_t(bytes));
    } else {
        set(kRowsPerStrip, height);
        set(kStripOffsets, uint32_t(start));
        set(kStripBytes, uint32_t(bytes));
    }
    set(kPredictor, 1);
    set(kRowInterleave, 1);
    set(kColumnInterleave, 1);
    if (Entry compression = find(file, directory, kCompression)) file.put(compression.place(file), compression.width(), 1);
    return true;
}

}  // namespace

std::vector<uint8_t> unpackJpegXl(const uint8_t *data, size_t size) {
    if (size < 8 || size > UINT32_MAX || !(std::memcmp(data, "II*\0", 4) == 0 || std::memcmp(data, "MM\0*", 4) == 0)) return {};
    File file(data, size);
    std::vector<size_t> directories;
    for (size_t at = file.get(4, 4); at != 0 && directories.size() < 16;) {
        if (std::find(directories.begin(), directories.end(), at) != directories.end()) break;
        directories.push_back(at);
        if (Entry children = find(file, at, kSubDirectories)) {
            for (uint32_t i = 0; i < std::min(children.count, 16u); i++) directories.push_back(children.value(file, i));
        }
        at = file.get(at + 2 + 12 * size_t(file.get(at, 2)), 4);
    }
    for (size_t directory : directories) {
        Entry compression = find(file, directory, kCompression);
        if (!compression || compression.value(file) != kJpegXl) continue;
        // Packed previews are not needed, and LibRaw leaves them alone.
        if (number(file, directory, Tag(254), 0) != 0) continue;
        if (!unpack(file, directory)) return {};
    }
    return file.take();
}
