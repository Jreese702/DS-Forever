// One job of the helper program (figuredraw.cpp), apart from files and processes so that the tests can call it.
//   in : "FGJ1", int32 w, h, int32 descLen, desc, int32 n, n x (int32 len, bytes)     little endian; slim: n = 1, no desc
//   out: "FGO1", int32 kind, int32 len, payload, int32 noteLen, notes                 len in bytes
#pragma once
#include "../src/figure.h"

#include <cstdio>

namespace figdraw {
// 0 = an answer was written, a refusal included
enum Exit { kDone = 0, kNoMemory = 3, kBadInput = 4, kNoOutput = 5 };
enum Kind : int32_t { kRefused = 0, kBytes = 1, kIds = 2, kPicture = 3 };

struct Answer {
    int32_t kind = kRefused;
    std::vector<uint8_t> bytes;
    std::vector<int32_t> ids;
    fig::Picture pic;
    std::string notes;
    const void* data() const;
    size_t size() const;
};
// the input is only read and never trusted: every length is checked against what is left of it
Exit answer(const char* mode, const uint8_t* p, size_t n, Answer& out) noexcept;
bool write(std::FILE* f, const Answer& a) noexcept;
}  // namespace figdraw
