#include "job.h"

#include <climits>
#include <cstring>
#include <new>

namespace figdraw {
namespace {
constexpr size_t kMaxBlobs = 1024;  // the drawing's own limit

struct Input {
    const uint8_t* p;
    size_t left;
    bool number(int32_t& v) {
        if (left < 4) return false;
        std::memcpy(&v, p, 4);
        p += 4, left -= 4;
        return true;
    }
    bool block(fig::Blob& b) {
        int32_t len = 0;
        if (!number(len) || len < 0 || static_cast<size_t>(len) > left) return false;
        b = {p, static_cast<size_t>(len)};
        p += len, left -= static_cast<size_t>(len);
        return true;
    }
};

struct Job {
    int32_t w = 0, h = 0;
    std::string desc;
    std::vector<fig::Blob> blobs;
};
bool read(Input in, Job& j) {
    if (in.left < 4 || std::memcmp(in.p, "FGJ1", 4)) return false;
    in.p += 4, in.left -= 4;
    fig::Blob text;
    int32_t n = 0;
    if (!in.number(j.w) || !in.number(j.h) || !in.block(text) || !in.number(n)) return false;
    // a count is believed only as far as the file could hold that many lengths
    if (n < 0 || static_cast<size_t>(n) > kMaxBlobs || static_cast<size_t>(n) > in.left / 4) return false;
    j.desc.assign(reinterpret_cast<const char*>(text.p), text.n);
    j.blobs.resize(static_cast<size_t>(n));
    for (fig::Blob& b : j.blobs)
        if (!in.block(b)) return false;
    return in.left == 0;
}
}  // namespace

const void* Answer::data() const {
    return kind == kBytes ? static_cast<const void*>(bytes.data()) : kind == kIds ? static_cast<const void*>(ids.data()) : static_cast<const void*>(pic.argb.data());
}
size_t Answer::size() const {
    return kind == kBytes ? bytes.size() : kind == kIds ? ids.size() * 4 : kind == kPicture ? pic.argb.size() * 4 : 0;
}

Exit answer(const char* mode, const uint8_t* p, size_t n, Answer& out) noexcept {
    try {
        const bool slim = !std::strcmp(mode, "slim"), needs = !std::strcmp(mode, "needs");
        if (!slim && !needs && std::strcmp(mode, "draw")) return kBadInput;
        Job j;
        if (!p || !read({p, n}, j) || (slim && (j.blobs.size() != 1 || !j.desc.empty()))) return kBadInput;
        std::string error;
        bool ok;
        if (slim) {
            ok = fig::slim(j.blobs[0], out.bytes, error);
        } else if (needs) {
            ok = fig::needs(j.desc, j.blobs, out.ids, error);
        } else {
            ok = fig::draw(j.desc, j.blobs, j.w, j.h, {}, out.pic, error);
        }
        if (!ok && error == "out of memory") return kNoMemory;
        out.kind = !ok ? kRefused : slim ? kBytes : needs ? kIds : kPicture;
        out.notes = ok ? out.pic.notes : error;
        return kDone;
    } catch (const std::bad_alloc&) {
        return kNoMemory;
    } catch (...) {
        return kBadInput;
    }
}

bool write(std::FILE* f, const Answer& a) noexcept {
    const size_t size = a.size();
    if (size > INT_MAX || a.notes.size() > INT_MAX) return false;
    const int32_t head[2] = {a.kind, static_cast<int32_t>(size)}, notes = static_cast<int32_t>(a.notes.size());
    return std::fwrite("FGO1", 1, 4, f) == 4 && std::fwrite(head, 4, 2, f) == 2 && (!size || std::fwrite(a.data(), 1, size, f) == size) &&
           std::fwrite(&notes, 4, 1, f) == 1 && (a.notes.empty() || std::fwrite(a.notes.data(), 1, a.notes.size(), f) == a.notes.size());
}
}  // namespace figdraw
