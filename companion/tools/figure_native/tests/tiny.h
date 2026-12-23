// Hand-made models of a few triangles for the tests: a standing slab with a hand, a gear plate, a second model. No game data.
#pragma once
#include "../src/figure.h"

#include <cstring>
#include <utility>

namespace tiny {
using Bytes = std::vector<uint8_t>;

struct Buf {
    Bytes d;
    template <class T>
    void put(size_t at, T v) {
        if (d.size() < at + sizeof(T)) d.resize(at + sizeof(T));
        std::memcpy(&d[at], &v, sizeof(T));
    }
    size_t end(size_t n) {
        const size_t at = (d.size() + 15) / 16 * 16;
        d.resize(at + n);
        return at;
    }
    size_t table(size_t head, uint32_t n, size_t each) {
        const size_t at = end(n * each);
        put<uint32_t>(head, n);
        put<uint32_t>(head + 4, static_cast<uint32_t>(at));
        return at;
    }
    void vec(size_t at, float x, float y, float z) { put(at, x), put(at + 4, y), put(at + 8, z); }
};
inline void chunk(Bytes& out, const char* tag, const Bytes& d) {
    const uint32_t n = static_cast<uint32_t>(d.size());
    out.insert(out.end(), tag, tag + 4);
    out.insert(out.end(), reinterpret_cast<const uint8_t*>(&n), reinterpret_cast<const uint8_t*>(&n) + 4);
    out.insert(out.end(), d.begin(), d.end());
}
inline Bytes words(std::initializer_list<uint32_t> v) {
    Bytes b(v.size() * 4);
    std::memcpy(b.data(), v.begin(), b.size());
    return b;
}

enum Place { kInside, kSkel, kAnimFile };  // where the bones and the stand's keys are
constexpr uint32_t kSkelId = 900, kAnimId = 901, kOwnTexture = 902;

struct Files {
    Bytes m2, skin, skel, anim;
};

// one keyed move per sequence: 'move' for the stand, 'fist' for the closed hand
inline void track(Buf& b, Buf* keys, size_t at, int count, const float* a, const float* c) {
    b.put<int16_t>(at + 2, -1);
    const size_t list = b.end(static_cast<size_t>(count) * 8);
    b.put<uint32_t>(at + 12, static_cast<uint32_t>(count));
    b.put<uint32_t>(at + 16, static_cast<uint32_t>(list));
    for (int i = 0; i < count; ++i) {
        Buf& k = keys && i == 0 ? *keys : b;
        const size_t p = k.end(12);
        const float* v = i ? c : a;
        k.vec(p, v[0], v[1], v[2]);
        b.put<uint32_t>(list + 8 * static_cast<size_t>(i), 1);
        b.put<uint32_t>(list + 8 * static_cast<size_t>(i) + 4, static_cast<uint32_t>(p));
    }
}

// a slab 1 wide and 2 tall that faces +X (geoset 0), a hand beside it (geoset 401, on the finger bone), a second slab in front (geoset 5)
inline Files body(Place place = kInside, float move = 0, uint32_t version = 272) {
    Files f;
    Buf b, sk, an;
    b.d.resize(0x138);
    std::memcpy(b.d.data(), "MD20", 4);
    b.put<uint32_t>(4, version);
    const float quads[3][5] = {{0, -.5f, .5f, 0, 2}, {0, .6f, .8f, .8f, 1}, {.2f, -.2f, .2f, 1.5f, 1.9f}};  // x, y0, y1, z0, z1
    const size_t v = b.table(0x3c, 12, 48);
    for (int i = 0; i < 12; ++i) {
        const float* q = quads[i / 4];
        const int c = i % 4;
        const size_t o = v + 48 * static_cast<size_t>(i);
        b.vec(o, q[0], c & 1 ? q[2] : q[1], c & 2 ? q[4] : q[3]);
        b.put<uint8_t>(o + 12, 255);
        b.put<uint8_t>(o + 16, i / 4 == 1 ? 1 : 0);
        b.vec(o + 20, 1, 0, 0);
        b.put<float>(o + 32, c & 1 ? 1.f : 0.f), b.put<float>(o + 36, c & 2 ? 0.f : 1.f);
    }
    const size_t t = b.table(0x50, 3, 16);
    b.put<uint32_t>(t, 1), b.put<uint32_t>(t + 16, 2), b.put<uint32_t>(t + 32, 0);
    const size_t m = b.table(0x70, 2, 4);
    b.put<uint16_t>(m + 4, 4), b.put<uint16_t>(m + 6, 2);
    const size_t l = b.table(0x80, 3, 2);
    b.put<uint16_t>(l + 2, 1), b.put<uint16_t>(l + 4, 2);
    b.table(0x88, 1, 2);
    const size_t col = b.table(0x48, 1, 40);
    b.put<int16_t>(col + 2, -1), b.put<int16_t>(col + 22, -1);
    const size_t wt = b.table(0x58, 1, 20);
    b.put<int16_t>(wt + 2, -1);
    b.table(0x90, 1, 2);

    Buf& bone = place == kSkel ? sk : b;
    size_t bones, atts, seqs;
    Buf ss, sa;
    if (place == kSkel) {
        sk.d.resize(16), ss.d.resize(24), sa.d.resize(16);
        bones = sk.table(0, 2, 88), seqs = ss.table(8, 2, 64), atts = sa.table(0, 2, 40);
    } else {
        bones = b.table(0x2c, 2, 88), seqs = b.table(0x1c, 2, 64), atts = b.table(0xf0, 2, 40);
    }
    Buf &sq = place == kSkel ? ss : b, &at = place == kSkel ? sa : b;
    sq.put<uint32_t>(seqs + 12, place == kAnimFile ? 0u : 0x20u);
    sq.put<uint16_t>(seqs + 64, 15), sq.put<uint32_t>(seqs + 64 + 12, 0x20);
    for (size_t i = 0; i < 2; ++i) {
        const size_t o = bones + 88 * i;
        bone.put<int32_t>(o, i ? 8 : -1), bone.put<int16_t>(o + 8, i ? 0 : -1), bone.put<uint32_t>(o + 12, i ? 222 : 111);
        for (size_t k : {16, 36, 56}) bone.put<int16_t>(o + k + 2, -1);
        bone.vec(o + 76, 0, i ? .7f : 0, i ? .9f : 0);
        const float a[3] = {0, 0, i ? move : 0}, c[3] = {0, 0, i ? .5f : 0};
        track(bone, place == kAnimFile ? &an : nullptr, o + 16, 2, a, c);
    }
    at.put<uint32_t>(atts, 1), at.put<uint16_t>(atts + 4, 1), at.vec(atts + 8, .1f, .7f, .9f);
    at.put<uint32_t>(atts + 40, 11), at.put<uint16_t>(atts + 44, 0), at.vec(atts + 48, 0, 0, 2);

    chunk(f.m2, "MD21", b.d);
    chunk(f.m2, "SFID", words({777, 778}));
    chunk(f.m2, "TXID", words({0, 0, kOwnTexture}));
    if (place == kSkel) {
        chunk(f.m2, "SKID", words({kSkelId}));
        chunk(f.skel, "SKS1", ss.d), chunk(f.skel, "SKB1", sk.d), chunk(f.skel, "SKA1", sa.d);
    }
    if (place == kAnimFile) {
        chunk(f.m2, "AFID", words({0, kAnimId}));
        chunk(f.anim, "AFM2", words({0})), chunk(f.anim, "AFSB", an.d);
    }

    Buf s;
    s.d.resize(48);
    std::memcpy(s.d.data(), "SKIN", 4);
    const size_t look = s.table(4, 12, 2), tri = s.table(12, 18, 2), sub = s.table(28, 3, 48), bat = s.table(36, 3, 24);
    static const uint16_t q[6] = {0, 1, 2, 2, 1, 3};
    static const uint16_t ids[3] = {0, 401, 5};
    for (uint16_t i = 0; i < 12; ++i) s.put<uint16_t>(look + 2 * i, i);
    for (uint16_t i = 0; i < 18; ++i) s.put<uint16_t>(tri + 2 * i, static_cast<uint16_t>(i / 6 * 4 + q[i % 6]));
    for (uint16_t i = 0; i < 3; ++i) {
        const size_t o = sub + 48 * i, k = bat + 24 * i;
        s.put<uint16_t>(o, ids[i]), s.put<uint16_t>(o + 8, static_cast<uint16_t>(6 * i)), s.put<uint16_t>(o + 10, 6);
        s.put<uint16_t>(k + 4, i), s.put<int16_t>(k + 8, 0), s.put<uint16_t>(k + 10, i == 2 ? 1 : 0), s.put<uint16_t>(k + 14, 1);
        s.put<uint16_t>(k + 16, i);
    }
    s.d.resize(s.d.size() + 8);
    f.skin = s.d;
    return f;
}

inline Bytes texture(uint32_t w, uint32_t h, uint32_t rgba) {
    Bytes t(12 + static_cast<size_t>(w) * h * 4);
    std::memcpy(&t[0], "RGBA", 4);
    std::memcpy(&t[4], &w, 4), std::memcpy(&t[8], &h, 4);
    for (size_t i = 12; i < t.size(); i += 4) std::memcpy(&t[i], &rgba, 4);
    return t;
}
constexpr uint32_t rgba(uint32_t r, uint32_t g, uint32_t b, uint32_t a = 255) { return r | g << 8 | b << 16 | a << 24; }

// moves bone 0 by x, y, z
inline Bytes face(float x, float y, float z) {
    Bytes f = words({1});
    chunk(f, "BIDA", {0, 0});
    Buf m;
    for (size_t i = 0; i < 4; ++i) m.put<float>(20 * i, 1);
    m.vec(48, x, y, z);
    m.d.resize(64);
    chunk(f, "BOMT", m.d);
    return f;
}

inline std::vector<fig::Blob> view(const std::vector<Bytes>& v) {
    std::vector<fig::Blob> r;
    for (const Bytes& b : v) r.push_back({b.data(), b.size()});
    return r;
}
}  // namespace tiny
