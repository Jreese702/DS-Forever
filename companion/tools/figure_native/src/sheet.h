// The body's texture sheet: skin, face and gear painted over each other.
#pragma once
#include "desc.h"

namespace fig {
struct Texture {  // RGBA, somebody else's bytes
    const uint8_t* px = nullptr;
    int w = 0, h = 0;
};
Texture texture(Blob b);
std::vector<uint8_t> sheet(const Desc& d, const std::vector<Blob>& blobs, Stop stop);
}  // namespace fig
