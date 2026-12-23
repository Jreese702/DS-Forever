#include "desc.h"

namespace fig {
namespace {
constexpr size_t kMaxText = 65536, kMaxModels = 24, kMaxLayers = 256, kMaxFiles = 256;
constexpr int kMaxSheet = 4096;

struct Words {
    std::vector<std::string> w;
    size_t at = 1;
    size_t blobs;
    [[noreturn]] void bad(const char* what) const {
        std::string line = w[0].substr(0, 20);
        for (char& c : line)
            if (c < 32 || c > 126) c = '?';  // half a character would stop the Java side
        throw Fail("description: " + std::string(what) + " in '" + line + "'");
    }
    bool more() const { return at < w.size(); }
    const std::string& next() {
        if (!more()) bad("something is missing");
        return w[at++];
    }
    long long whole(const std::string& s, long long lo, long long hi) const {
        size_t i = !s.empty() && s[0] == '-';
        if (i == s.size() || s.size() > 12) bad("not a number");
        long long v = 0;
        for (size_t k = i; k < s.size(); ++k) {
            if (s[k] < '0' || s[k] > '9') bad("not a number");
            v = v * 10 + (s[k] - '0');
        }
        if (i) v = -v;
        if (v < lo || v > hi) bad("a number out of range");
        return v;
    }
    int number(long long lo, long long hi) { return static_cast<int>(whole(next(), lo, hi)); }
    // own reader: the C library's follows the device's language and may want a comma
    double decimal(double lo, double hi) {
        const std::string s = next();
        const size_t dot = s.find('.');
        const bool minus = !s.empty() && s[0] == '-';
        const std::string head = s.substr(minus ? 1 : 0, dot == std::string::npos ? std::string::npos : dot - (minus ? 1 : 0));
        double v = static_cast<double>(whole(head, 0, 1000000));
        if (dot != std::string::npos) {
            const std::string tail = s.substr(dot + 1);
            if (tail.empty() || tail.size() > 9) bad("not a number");
            double unit = 1;
            for (char c : tail) {
                if (c < '0' || c > '9') bad("not a number");
                v += (c - '0') * (unit /= 10);
            }
        }
        if (minus) v = -v;
        if (v < lo || v > hi) bad("a number out of range");
        return v;
    }
    int blob() {
        const std::string& s = next();
        if (s.size() < 2 || s[0] != '#') bad("expected a blob");
        return static_cast<int>(whole(s.substr(1), 0, static_cast<long long>(blobs) - 1));
    }
    std::set<int> list() {
        const std::string s = next();
        std::set<int> out;
        for (size_t a = 0; a <= s.size();) {
            const size_t b = std::min(s.find(',', a), s.size());
            out.insert(static_cast<int>(whole(s.substr(a, b - a), 0, 65535)));
            a = b + 1;
        }
        return out;
    }
};
}  // namespace

Desc parse(const std::string& text, size_t blobs) {
    require(text.size() <= kMaxText, "description: too long");
    require(blobs <= 1024, "too many blobs");
    Desc d;
    bool first = true, geosets = false;
    std::set<std::string> once;
    for (size_t a = 0; a < text.size();) {
        const size_t e = std::min(text.find('\n', a), text.size());
        Words l;
        l.blobs = blobs;
        for (size_t i = a; i < e;) {
            const size_t j = std::min(text.find(' ', i), e);
            if (j > i) l.w.push_back(text.substr(i, j - i));
            i = j + 1;
        }
        a = e + 1;
        if (l.w.empty()) continue;
        const std::string& kind = l.w[0];
        if (first) {
            require(kind == "figure" && l.w.size() == 2 && l.w[1] == "1", "description: not 'figure 1'");
            first = false;
            continue;
        }
        if (kind == "body" || kind == "geosets" || kind == "canvas" || kind == "turn" || kind == "margin" || kind == "head")
            if (!once.insert(kind).second) l.bad("a second line");
        if (kind == "body") {
            d.body.m2 = l.blob();
            d.body.skin = l.blob();
            if (l.more()) d.bone = l.blob();
        } else if (kind == "geosets") {
            d.body.shown = l.list();
            d.body.all = false;
            geosets = true;
        } else if (kind == "second") {
            ModelLine m;
            m.m2 = l.blob();
            m.skin = l.blob();
            m.shown = l.list();
            m.all = false;
            d.seconds.push_back(m);
        } else if (kind == "canvas") {
            d.canvasW = l.number(1, kMaxSheet);
            d.canvasH = l.number(1, kMaxSheet);
        } else if (kind == "layer") {
            if (!d.canvasW) l.bad("no canvas yet");
            LayerLine y;
            y.tex = l.blob();
            y.x = l.number(0, d.canvasW - 1);
            y.y = l.number(0, d.canvasH - 1);
            y.w = l.number(1, d.canvasW - y.x);
            y.h = l.number(1, d.canvasH - y.y);
            y.blend = l.number(0, 255);
            if (y.blend != 0 && y.blend != 1 && y.blend != 4 && y.blend != 6 && y.blend != 7 && y.blend != 9 && y.blend != 15)
                l.bad("an unknown blend");
            d.layers.push_back(y);
        } else if (kind == "tex") {
            const int type = l.number(1, 1000);
            d.body.tex[type] = l.blob();
        } else if (kind == "part") {
            ModelLine m;
            m.m2 = l.blob();
            m.skin = l.blob();
            m.attach = l.number(0, 1000);
            m.scale = l.decimal(0.01, 100);
            if (l.more()) {
                if (l.next() != "mirror") l.bad("an unknown word");
                m.mirror = true;
            }
            d.parts.push_back(m);
        } else if (kind == "ptex") {
            if (d.parts.empty()) l.bad("no part yet");
            const int type = l.number(1, 1000);
            d.parts.back().tex[type] = l.blob();
        } else if (kind == "pgeo") {
            if (d.parts.empty()) l.bad("no part yet");
            d.parts.back().shown = l.list();
            d.parts.back().all = false;
        } else if (kind == "file") {
            const int32_t id = l.number(1, 2147483647);
            d.files[id] = l.blob();
        } else if (kind == "turn") {
            d.turn = l.decimal(-360, 360);
        } else if (kind == "margin") {
            d.margin = l.decimal(0, 40);
        } else if (kind == "head") {
            d.head = l.decimal(.5, 10);
        } else {
            l.bad("an unknown line");
        }
        if (l.more()) l.bad("too many words");
        require(d.parts.size() + d.seconds.size() <= kMaxModels && d.layers.size() <= kMaxLayers && d.files.size() <= kMaxFiles,
                "description: too much of one kind");
    }
    require(d.body.m2 >= 0 && geosets, "description: no body or no geosets");
    require(!(d.canvasW && d.body.tex.count(1)), "description: texture type 1 is the canvas");
    return d;
}
}  // namespace fig
