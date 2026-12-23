#include "raster.h"

#include <algorithm>
#include <numeric>

namespace fig {
namespace {
struct Unit {
    double v[3];
    Unit(double x, double y, double z) {
        const double l = std::sqrt(x * x + y * y + z * z);
        v[0] = x / l, v[1] = y / l, v[2] = z / l;
    }
};
const Unit kKeyUnit(.72, -.42, .60), kFill(.6, .75, .1);

struct Edges {
    int x0, x1, y0, y1;
    double area;
};
// false = nothing to draw. Pixels count from their middle.
bool edges(const Vec3& a, const Vec3& b, const Vec3& c, int w, int h, bool both, Edges& e) {
    if (!finite(a) || !finite(b) || !finite(c) || a.z <= 1e-3 || b.z <= 1e-3 || c.z <= 1e-3) return false;
    e.area = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
    if (!(std::fabs(e.area) > 1e-9) || !std::isfinite(e.area) || (!both && e.area >= 0)) return false;
    // limited while still a double: a huge number does not fit an int
    const auto lo = [](double p, double q, double r, int most) { return static_cast<int>(std::min<double>(std::max(std::ceil(std::min({p, q, r}) - .5), 0.0), most)); };
    const auto hi = [](double p, double q, double r, int most) { return static_cast<int>(std::max(std::min<double>(std::floor(std::max({p, q, r}) - .5), most - 1), -1.0)); };
    e.x0 = lo(a.x, b.x, c.x, w), e.x1 = hi(a.x, b.x, c.x, w);
    e.y0 = lo(a.y, b.y, c.y, h), e.y1 = hi(a.y, b.y, c.y, h);
    return e.x1 >= e.x0 && e.y1 >= e.y0;
}

template <class F>
void fill(const Vec3& a, const Vec3& b, const Vec3& c, const Edges& e, F&& emit) {
    const double ia = 1 / e.area, d0 = -(c.y - b.y) * ia, d1 = -(a.y - c.y) * ia;
    for (int y = e.y0; y <= e.y1; ++y) {
        const double Y = y + .5;
        const double s0 = (b.x * (c.y - Y) - (b.y - Y) * c.x) * ia, s1 = (c.x * (a.y - Y) - (c.y - Y) * a.x) * ia;
        for (int x = e.x0; x <= e.x1; ++x) {
            const double X = x + .5, w0 = s0 + d0 * X, w1 = s1 + d1 * X, w2 = 1 - w0 - w1;
            if (w0 >= -1e-9 && w1 >= -1e-9 && w2 >= -1e-9) emit(x, y, w0, w1, w2);
        }
    }
}

struct Rgba {
    float r[3], a;
};
Rgba sample(const Texture& t, float u, float v) {
    if (!(std::fabs(u) < 1e6f) || !(std::fabs(v) < 1e6f)) u = v = 0;
    const float x = (u - std::floor(u)) * static_cast<float>(t.w) - .5f, y = (v - std::floor(v)) * static_cast<float>(t.h) - .5f;
    const float fx0 = std::floor(x), fy0 = std::floor(y), fx = x - fx0, fy = y - fy0;
    int x0 = static_cast<int>(fx0), y0 = static_cast<int>(fy0), x1 = x0 + 1, y1 = y0 + 1;
    if (x0 < 0) x0 += t.w;
    if (y0 < 0) y0 += t.h;
    if (x1 >= t.w) x1 -= t.w;
    if (y1 >= t.h) y1 -= t.h;
    const auto at = [&](int i, int j) { return t.px + (static_cast<size_t>(j) * static_cast<size_t>(t.w) + static_cast<size_t>(i)) * 4; };
    const uint8_t *p = at(x0, y0), *q = at(x1, y0), *r = at(x0, y1), *s = at(x1, y1);
    float c[4];
    for (int k = 0; k < 4; ++k)
        c[k] = ((p[k] * (1 - fx) + q[k] * fx) * (1 - fy) + (r[k] * (1 - fx) + s[k] * fx) * fy) / 255.f;
    return {{c[0], c[1], c[2]}, c[3]};
}

float clip(float v) { return std::min(std::max(v, 0.f), 1.f); }

void light(const float n[3], float out[3]) {
    const auto dot = [&](const Unit& u) { return static_cast<float>(n[0] * u.v[0] + n[1] * u.v[1] + n[2] * u.v[2]); };
    const float k = clip(dot(kKeyUnit) * .78f + .22f), f = clip(dot(kFill)), up = n[2] * .5f + .5f, rim = clip(.12f - n[0]) * .5f;
    static const float base[3] = {.40f, .41f, .45f}, key[3] = {.74f, .71f, .64f}, fil[3] = {.12f, .13f, .16f}, rm[3] = {.2f, .22f, .26f};
    for (int c = 0; c < 3; ++c) out[c] = base[c] * (.75f + .4f * up) + k * key[c] + f * fil[c] + rim * rm[c];
}

// the game's two- and three-texture mixes that gear uses: colour under light, extra shine, alpha
void shade(uint32_t sh, const Rgba& t1, const Rgba* t2, const Rgba* t3, float rgb[3], float shine[3], float& alpha) {
    const float a = t1.a;
    alpha = a;
    for (int c = 0; c < 3; ++c) rgb[c] = t1.r[c], shine[c] = 0;
    if (!t2) return;
    const auto each = [&](auto f) {
        for (int c = 0; c < 3; ++c) f(rgb[c], shine[c], t1.r[c], t2->r[c], c);
    };
    if (sh & 0x8000) {
        switch (sh & 0x7fff) {
        case 0: case 15: each([&](float& o, float&, float x, float y, int) { o = x * y * 2 * (1 - a) + x * a; }); break;
        case 1: case 4: case 5: case 6: case 10: case 13: each([&](float&, float& s, float, float y, int) { s = y * t2->a; }); break;
        case 2: case 7: case 11: each([&](float&, float& s, float, float y, int) { s = y * t2->a * (1 - a); }); break;
        case 3: case 9:
            each([&](float& o, float& s, float x, float y, int c) { o = x * y * 2 * (1 - a) + x * a; if (t3) s = t3->r[c] * t3->a; });
            break;
        case 8: each([&](float& o, float&, float x, float y, int) { o = (x * (1 - t2->a) + y * t2->a) * (1 - a) + x * a; }); break;
        case 12: each([&](float& o, float&, float x, float y, int) { o = x * y * (1 - a) + x * a; }); break;
        default: break;
        }
        return;
    }
    switch (sh & 7) {
    case 0: each([&](float& o, float&, float x, float y, int) { o = x * y; }); break;
    case 3: case 7: each([&](float&, float& s, float, float y, int) { s = y; }); break;
    case 4: case 6: each([&](float& o, float&, float x, float y, int) { o = x * y * 2; }); break;
    default:
        each([&](float& o, float&, float x, float y, int) { o = x * y; });
        if (sh & 0x70) alpha = a * t2->a;
    }
}
}  // namespace

const double kKey[3] = {kKeyUnit.v[0], kKeyUnit.v[1], kKeyUnit.v[2]};

Canvas::Canvas(int pw, int ph) : w(pw * kFine), h(ph * kFine) {
    const size_t n = static_cast<size_t>(w) * static_cast<size_t>(h);
    rgb.assign(n * 3, 0);
    a.assign(n, 0);
    z.assign(n, 1e9f);
}

bool visible(const Batch& b, float& opacity) {
    opacity = b.opacity * (b.blend > 1 ? b.weight[0] : 1.f);
    return opacity > .004f && b.blend <= 7;
}

void drawBatch(Canvas& cv, const Shape& s, const Batch& b, const Paint& paint, Work& work) {
    const Model& m = *s.model;
    const SubMesh& sub = m.subs[b.sub];
    const uint32_t blend = b.blend;
    float op;
    if (!visible(b, op)) return;
    const bool two = b.flags & 4, unlit = b.flags & 1;
    const uint32_t* tri = m.tris.data() + sub.start;
    const size_t count = sub.count / 3;
    work.spend(4.0 * static_cast<double>(count));  // triangles outside or turned away cost time too

    // see-through layers: the far triangles first
    std::vector<uint32_t> order;
    if (blend > 1) {
        order.resize(count);
        std::iota(order.begin(), order.end(), 0u);
        std::vector<double> far(count);
        for (size_t t = 0; t < count; ++t) {
            const double d = s.screen[tri[3 * t]].z + s.screen[tri[3 * t + 1]].z + s.screen[tri[3 * t + 2]].z;
            far[t] = std::isfinite(d) ? d : 0;
        }
        std::stable_sort(order.begin(), order.end(), [&](uint32_t x, uint32_t y) { return far[x] > far[y]; });
    }

    for (size_t i = 0; i < count; ++i) {
        const size_t t = order.empty() ? i : order[i];
        uint32_t v[3] = {tri[3 * t], tri[3 * t + 1], tri[3 * t + 2]};
        if (s.flipped) std::swap(v[1], v[2]);
        const Vec3 &A = s.screen[v[0]], &B = s.screen[v[1]], &C = s.screen[v[2]];
        Edges e;
        if (!edges(A, B, C, cv.w, cv.h, two, e)) continue;
        work.spend((e.x1 - e.x0 + 1.0) * (e.y1 - e.y0 + 1.0));
        const float *n0 = &s.n[3 * v[0]], *n1 = &s.n[3 * v[1]], *n2 = &s.n[3 * v[2]];
        const float *u0 = m.verts[v[0]].uv, *u1 = m.verts[v[1]].uv, *u2 = m.verts[v[2]].uv;
        const double ra = 1 / A.z, rb = 1 / B.z, rc = 1 / C.z;
        fill(A, B, C, e, [&](int x, int y, double w0, double w1, double w2) {
            const double i0 = w0 * ra, i1 = w1 * rb, i2 = w2 * rc, z = 1 / (i0 + i1 + i2);
            const size_t id = static_cast<size_t>(y) * static_cast<size_t>(cv.w) + static_cast<size_t>(x);
            if (!(z < cv.z[id] + (blend > 1 ? 1e-4 : 0))) return;
            const float f0 = static_cast<float>(i0 * z), f1 = static_cast<float>(i1 * z), f2 = static_cast<float>(i2 * z);
            float n[3];
            for (int c = 0; c < 3; ++c) n[c] = f0 * n0[c] + f1 * n1[c] + f2 * n2[c];
            const float len = std::max(std::sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]), 1e-6f), turn = two && n[0] < -.15f * len ? -1.f : 1.f;
            for (float& c : n) c *= turn / len;
            Rgba tx[3] = {};
            for (int k = 0; k < paint.count; ++k) {
                if (!paint.tex[k].px) continue;
                const int set = b.uv[k];
                float u, w;
                if (set < 0 || set > 5) {  // the shine: looked up by where the surface points
                    u = n[1] * .5f + .5f, w = .5f - n[2] * .5f;
                } else {
                    const int o = set == 1 ? 2 : 0;
                    u = f0 * u0[o] + f1 * u1[o] + f2 * u2[o], w = f0 * u0[o + 1] + f1 * u1[o + 1] + f2 * u2[o + 1];
                }
                tx[k] = sample(paint.tex[k], u, w);
            }
            if (b.shader & 0x8000 && paint.count > 1) tx[1].a *= b.weight[1];
            float rgb[3], shine[3], al, lit[3] = {1, 1, 1};
            shade(b.shader, tx[0], paint.count > 1 && paint.tex[1].px ? &tx[1] : nullptr, paint.count > 2 && paint.tex[2].px ? &tx[2] : nullptr,
                  rgb, shine, al);
            if (blend == 1 && al < .5f) return;
            if (!unlit) light(n, lit);
            for (int c = 0; c < 3; ++c) rgb[c] = rgb[c] * b.tint[c] * lit[c] + shine[c] * (unlit ? 1.f : .8f);
            al *= op;
            float* o = &cv.rgb[3 * id];
            switch (blend) {
            case 0: case 1:
                for (int c = 0; c < 3; ++c) o[c] = rgb[c];
                cv.z[id] = static_cast<float>(z), cv.a[id] = 1;
                break;
            case 2: case 7:
                for (int c = 0; c < 3; ++c) o[c] = o[c] * (1 - al) + rgb[c] * (blend == 2 ? al : 1.f);
                cv.a[id] = cv.a[id] * (1 - al) + al;
                if (al > .5f) cv.z[id] = std::min(cv.z[id], static_cast<float>(z));
                break;
            case 3: for (int c = 0; c < 3; ++c) o[c] += rgb[c] * op; break;
            case 4: for (int c = 0; c < 3; ++c) o[c] += rgb[c] * al; break;
            case 5: for (int c = 0; c < 3; ++c) o[c] *= rgb[c]; break;
            default: for (int c = 0; c < 3; ++c) o[c] *= 2 * rgb[c];
            }
        });
    }
}

void cover(std::vector<uint8_t>& mask, int w, int h, const std::vector<Vec3>& screen, const uint32_t* tri, size_t corners, Work& work) {
    work.spend(static_cast<double>(corners));
    for (size_t i = 0; i + 2 < corners; i += 3) {
        const Vec3 &a = screen[tri[i]], &b = screen[tri[i + 1]], &c = screen[tri[i + 2]];
        Edges e;
        if (!edges(a, b, c, w, h, true, e)) continue;
        work.spend((e.x1 - e.x0 + 1.0) * (e.y1 - e.y0 + 1.0) / 4);
        fill(a, b, c, e, [&](int x, int y, double, double, double) { mask[static_cast<size_t>(y) * static_cast<size_t>(w) + static_cast<size_t>(x)] = 1; });
    }
}
}  // namespace fig
