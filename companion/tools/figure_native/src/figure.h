// libfigure: one still picture of a dressed character from the game's own files (races/CONTRACT.md has the description's lines).
// Pure functions: no files, no threads, no global state. Every call catches everything it can throw.
#pragma once
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace fig {
struct Blob {
    const uint8_t* p = nullptr;
    size_t n = 0;
};
// asked between pieces and inside long ones; true = give up
struct Stop {
    bool (*asked)(void*) = nullptr;
    void* arg = nullptr;
};
struct Picture {
    int w = 0, h = 0;
    std::vector<uint32_t> argb;  // premultiplied
    std::string notes;           // one per line: "skipped ..." or "plain ..."
};

// Blobs are only read. All of them may be freed when the call returns.
bool draw(const std::string& desc, const std::vector<Blob>& blobs, int w, int h, Stop stop, Picture& out, std::string& error) noexcept;
// files the models name themselves and the description lacks: +id = raw, -id = a texture to decode
bool needs(const std::string& desc, const std::vector<Blob>& blobs, std::vector<int32_t>& out, std::string& error) noexcept;
// the model file cut to what draw() reads (first moment of standing and of the closed hand); false = keep the whole file
bool slim(Blob m2, std::vector<uint8_t>& out, std::string& error) noexcept;
// file id of the model's first .skin, 0 = none
int32_t skinOf(Blob m2) noexcept;
}  // namespace fig
