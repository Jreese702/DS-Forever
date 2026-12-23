#include "sheet.h"

#include <algorithm>

namespace fig {
namespace {
constexpr uint32_t kMaxSide = 8192;

int mul(int a, int b) { return (a * b + 127) / 255; }

struct Taps {
    int from = 0;
    std::vector<float> w;
};
// a triangle filter that widens when the picture shrinks (what the trial's resize did)
std::vector<Taps> taps(int in, int out) {
    std::vector<Taps> r(static_cast<size_t>(out));
    const double scale = static_cast<double>(in) / out, wide = std::max(scale, 1.0);
    for (int i = 0; i < out; ++i) {
        const double mid = (i + 0.5) * scale;
        const int lo = std::max(static_cast<int>(mid - wide + 0.5), 0), hi = std::min(static_cast<int>(mid + wide + 0.5), in);
        Taps& t = r[static_cast<size_t>(i)];
        t.from = lo;
        double sum = 0;
        for (int k = lo; k < hi; ++k) {
            const double v = std::max(0.0, 1 - std::fabs((k - mid + 0.5) / wide));
            t.w.push_back(static_cast<float>(v));
            sum += v;
        }
        if (sum > 0)
            for (float& v : t.w) v = static_cast<float>(v / sum);
    }
    return r;
}

// in colour-times-alpha, so clear pixels do not bleed their colour
std::vector<uint8_t> resized(const Texture& t, int w, int h) {
    const std::vector<Taps> ax = taps(t.w, w), ay = taps(t.h, h);
    const size_t rowIn = static_cast<size_t>(t.w) * 4, rowOut = static_cast<size_t>(w) * 4;
    std::vector<uint8_t> mid(rowOut * static_cast<size_t>(t.h)), line(rowIn), out(rowOut * static_cast<size_t>(h));
    for (int y = 0; y < t.h; ++y) {
        const uint8_t* s = t.px + rowIn * static_cast<size_t>(y);
        for (size_t i = 0; i < rowIn; i += 4) {
            for (size_t c = 0; c < 3; ++c) line[i + c] = static_cast<uint8_t>(mul(s[i + c], s[i + 3]));
            line[i + 3] = s[i + 3];
        }
        uint8_t* o = &mid[rowOut * static_cast<size_t>(y)];
        for (const Taps& x : ax) {
            float v[4] = {0.5f, 0.5f, 0.5f, 0.5f};
            const uint8_t* p = &line[static_cast<size_t>(x.from) * 4];
            for (float k : x.w)
                for (int c = 0; c < 4; ++c) v[c] += k * *p++;
            for (int c = 0; c < 4; ++c) *o++ = static_cast<uint8_t>(std::min(v[c], 255.f));
        }
    }
    std::vector<float> sum(rowOut);
    for (int y = 0; y < h; ++y) {
        std::fill(sum.begin(), sum.end(), 0.5f);
        const Taps& t2 = ay[static_cast<size_t>(y)];
        for (size_t k = 0; k < t2.w.size(); ++k) {
            const uint8_t* p = &mid[rowOut * (static_cast<size_t>(t2.from) + k)];
            for (size_t i = 0; i < rowOut; ++i) sum[i] += t2.w[k] * p[i];
        }
        uint8_t* o = &out[rowOut * static_cast<size_t>(y)];
        for (size_t i = 0; i < rowOut; i += 4) {
            const int a = std::min(static_cast<int>(sum[i + 3]), 255);
            for (size_t c = 0; c < 3; ++c) {
                const int v = std::min(static_cast<int>(sum[i + c]), 255);
                o[i + c] = static_cast<uint8_t>(a == 0 || a == 255 ? v : std::min(255 * v / a, 255));
            }
            o[i + 3] = static_cast<uint8_t>(a);
        }
    }
    return out;
}
}  // namespace

Texture texture(Blob b) {
    const Span s(b);
    require(s.is("RGBA"), "a texture that is not RGBA");
    const uint32_t w = s.u32(4), h = s.u32(8);
    require(w && h && w <= kMaxSide && h <= kMaxSide, "a texture of a silly size");
    require(s.n == 12 + static_cast<uint64_t>(w) * h * 4, "a texture's length does not fit its size");
    return {s.p + 12, static_cast<int>(w), static_cast<int>(h)};
}

std::vector<uint8_t> sheet(const Desc& d, const std::vector<Blob>& blobs, Stop stop) {
    std::vector<uint8_t> out(static_cast<size_t>(d.canvasW) * static_cast<size_t>(d.canvasH) * 4, 255);
    for (const LayerLine& l : d.layers) {
        if (stop.asked && stop.asked(stop.arg)) throw Fail("stopped");
        Texture t = texture(blobs[static_cast<size_t>(l.tex)]);
        std::vector<uint8_t> fitted;
        if (t.w != l.w || t.h != l.h) {
            fitted = resized(t, l.w, l.h);
            t = {fitted.data(), l.w, l.h};
        }
        for (int y = 0; y < l.h; ++y) {
            const uint8_t* s = t.px + static_cast<size_t>(y) * static_cast<size_t>(l.w) * 4;
            uint8_t* o = &out[(static_cast<size_t>(l.y + y) * static_cast<size_t>(d.canvasW) + static_cast<size_t>(l.x)) * 4];
            if (l.blend == 0) {
                std::memcpy(o, s, static_cast<size_t>(l.w) * 4);
                continue;
            }
            for (int x = 0; x < l.w; ++x, s += 4, o += 4) {
                const int a = s[3];
                if (!a) continue;
                for (int c = 0; c < 3; ++c) {
                    int v = s[c];
                    if (l.blend == 4) v = mul(o[c], v);
                    else if (l.blend == 6) v = o[c] < 128 ? mul(2 * o[c], v) : 255 - mul(2 * (255 - o[c]), 255 - v);
                    else if (l.blend == 7) v = 255 - mul(255 - o[c], 255 - v);
                    o[c] = static_cast<uint8_t>((o[c] * (255 - a) + v * a + 127) / 255);
                }
            }
        }
    }
    return out;
}
}  // namespace fig
