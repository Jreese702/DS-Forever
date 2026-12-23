// Checked reads from untrusted bytes, and the few vectors the figure needs.
#pragma once
#include "figure.h"

#include <cmath>
#include <cstring>
#include <stdexcept>

namespace fig {
struct Fail : std::runtime_error {
    using std::runtime_error::runtime_error;
};
inline void require(bool ok, const char* why) {
    if (!ok) throw Fail(why);
}

struct Span {
    const uint8_t* p = nullptr;
    size_t n = 0;
    Span() = default;
    Span(const uint8_t* d, size_t len) : p(d), n(len) {}
    explicit Span(Blob b) : p(b.p), n(b.n) {}
    bool holds(uint64_t at, uint64_t len) const { return at <= n && len <= n - at; }
    template <class T>
    T get(uint64_t at) const {
        if (!holds(at, sizeof(T))) throw Fail("a model file is cut short");
        T v;
        std::memcpy(&v, p + at, sizeof(T));
        return v;
    }
    uint16_t u16(uint64_t at) const { return get<uint16_t>(at); }
    uint32_t u32(uint64_t at) const { return get<uint32_t>(at); }
    Span sub(uint64_t at, uint64_t len) const {
        if (!holds(at, len)) throw Fail("a model file is cut short");
        return Span(p + at, static_cast<size_t>(len));
    }
    bool is(const char* tag) const { return n >= 4 && std::memcmp(p, tag, 4) == 0; }
};

// count and offset of a table, already checked against the file's size
struct Table {
    uint32_t n = 0, at = 0;
};
inline Table table(const Span& s, uint64_t where, uint32_t each, uint32_t most, const char* what) {
    Table t{s.u32(where), s.u32(where + 4)};
    if (t.n > most) throw Fail(std::string("too many ") + what);
    if (t.n && !s.holds(t.at, static_cast<uint64_t>(t.n) * each)) throw Fail(std::string("cut short: ") + what);
    return t;
}

struct Vec3 {
    double x = 0, y = 0, z = 0;
};
struct Mat {  // column vectors: p' = m * p + t
    double m[3][3] = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
    double t[3] = {0, 0, 0};
    Vec3 turn(const Vec3& v) const {
        return {m[0][0] * v.x + m[0][1] * v.y + m[0][2] * v.z, m[1][0] * v.x + m[1][1] * v.y + m[1][2] * v.z,
                m[2][0] * v.x + m[2][1] * v.y + m[2][2] * v.z};
    }
    Vec3 at(const Vec3& v) const {
        Vec3 r = turn(v);
        return {r.x + t[0], r.y + t[1], r.z + t[2]};
    }
};
inline Mat operator*(const Mat& a, const Mat& b) {
    Mat r;
    for (int i = 0; i < 3; ++i) {
        for (int j = 0; j < 3; ++j) r.m[i][j] = a.m[i][0] * b.m[0][j] + a.m[i][1] * b.m[1][j] + a.m[i][2] * b.m[2][j];
        r.t[i] = a.m[i][0] * b.t[0] + a.m[i][1] * b.t[1] + a.m[i][2] * b.t[2] + a.t[i];
    }
    return r;
}
bool inverse(const Mat& a, Mat& out);
inline bool finite(const Vec3& v) { return std::isfinite(v.x) && std::isfinite(v.y) && std::isfinite(v.z); }
}  // namespace fig
