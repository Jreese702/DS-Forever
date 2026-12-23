// What libfigure promises, checked on hand-made models.
#include "tiny.h"

#include <cstdio>
#include <cstdlib>

using namespace tiny;

static int failed = 0;
#define CHECK(x) \
    do { \
        if (!(x)) std::printf("FAILED line %d: %s\n", __LINE__, #x), ++failed; \
    } while (0)

struct Shot {
    bool ok = false;
    fig::Picture pic;
    std::string error;
    uint32_t at(int x, int y) const { return pic.argb[static_cast<size_t>(y) * static_cast<size_t>(pic.w) + static_cast<size_t>(x)]; }
    int r(int x, int y) const { return at(x, y) >> 16 & 255; }
    int g(int x, int y) const { return at(x, y) >> 8 & 255; }
    int b(int x, int y) const { return at(x, y) & 255; }
    int a(int x, int y) const { return static_cast<int>(at(x, y) >> 24); }
    int bottom() const {  // lowest row with a solid pixel
        for (int y = pic.h - 1; y >= 0; --y)
            for (int x = 0; x < pic.w; ++x)
                if (a(x, y) == 255) return y;
        return -1;
    }
    int rowOf(int channel) const {  // first row where the channel leads clearly
        for (int y = 0; y < pic.h; ++y)
            for (int x = 0; x < pic.w; ++x) {
                const int c[3] = {r(x, y), g(x, y), b(x, y)};
                if (a(x, y) == 255 && c[channel] > 60 && c[channel] > 3 * c[(channel + 1) % 3] && c[channel] > 3 * c[(channel + 2) % 3]) return y;
            }
        return -1;
    }
};
static Shot shoot(const std::string& desc, const std::vector<Bytes>& blobs, fig::Stop stop = {}) {
    Shot s;
    s.ok = fig::draw(desc, view(blobs), 80, 120, stop, s.pic, s.error);
    return s;
}

int main() {
    const Files f = body();
    const Bytes red = texture(4, 4, rgba(200, 0, 0)), green = texture(2, 2, rgba(0, 200, 0)), blue = texture(1, 1, rgba(0, 0, 200));
    const std::string head = "figure 1\nbody #0 #1\n", sheet = "canvas 16 16\nlayer #2 0 0 16 16 0\n";
    const std::vector<Bytes> blobs{f.m2, f.skin, red, green, blue};

    {  // framed with the margin, painted from the sheet, clear around, a soft shadow at the feet
        const Shot s = shoot(head + "geosets 0\n" + sheet, blobs);
        CHECK(s.ok && s.error.empty() && s.pic.notes.empty());
        if (!s.ok) return std::printf("%s\n", s.error.c_str()), 1;
        CHECK(s.r(40, 60) > 100 && s.g(40, 60) == 0 && s.a(40, 60) == 255);
        CHECK(s.at(1, 1) == 0 && s.at(78, 1) == 0);
        CHECK(s.bottom() == 113 && s.a(40, 5) < 255 && s.a(40, 6) == 255);  // 5 percent of 120 on both sides
        int soft = 0;
        for (int x = 0; x < 80; ++x)
            for (int y = 114; y < 120; ++y) soft += s.a(x, y) > 5 && s.a(x, y) < 200;
        CHECK(soft > 10);
        for (uint32_t v : s.pic.argb) CHECK((v >> 24) >= (v >> 16 & 255) && (v >> 24) >= (v >> 8 & 255) && (v >> 24) >= (v & 255));
        CHECK(shoot(head + "geosets 0\n" + sheet + "margin 20\n", blobs).bottom() == 95);
    }
    {  // layer blends by the data's numbers
        const auto mid = [&](const char* blend, uint32_t over) {
            std::vector<Bytes> b = blobs;
            b[2] = texture(4, 4, rgba(200, 100, 100));
            b.push_back(texture(3, 5, over));
            return shoot(head + "geosets 0\n" + sheet + "layer #5 0 0 16 16 " + blend + "\n", b);
        };
        const Shot plain = mid("1", rgba(0, 0, 0, 0)), half = mid("1", rgba(0, 0, 0, 128)), times = mid("4", rgba(255, 0, 255));
        const Shot soft = mid("6", rgba(0, 0, 0)), screen = mid("7", rgba(255, 255, 255));
        CHECK(plain.ok && half.ok && times.ok && soft.ok && screen.ok);
        CHECK(std::abs(half.r(40, 60) * 2 - plain.r(40, 60)) < 4);
        CHECK(times.r(40, 60) == plain.r(40, 60) && times.g(40, 60) == 0);
        CHECK(soft.g(40, 60) == 0 && soft.r(40, 60) > 50);
        CHECK(screen.g(40, 60) > plain.g(40, 60) * 2);
        CHECK(!mid("2", 0).ok);
    }
    {  // the nearer slab covers, a see-through one lets the body show
        const Shot s = shoot(head + "geosets 0,5\n" + sheet + "file 902 #4\n", blobs);
        CHECK(s.ok && s.b(40, 20) > 100 && s.r(40, 20) == 0 && s.r(40, 90) > 100);
        std::vector<Bytes> b = blobs;
        b[4] = texture(1, 1, rgba(0, 0, 200, 128));
        const Shot h = shoot(head + "geosets 0,5\n" + sheet + "file 902 #4\n", b);
        CHECK(h.ok && h.b(40, 20) > 40 && h.r(40, 20) > 40 && h.a(40, 20) == 255);
    }
    {  // the pose, the closed hand (only when something is held), the face shape
        const std::string d = head + "geosets 0,401\n" + sheet + "tex 2 #3\n";
        const int flat = shoot(d, blobs).rowOf(1), up = shoot(d, {body(kInside, .4f).m2, f.skin, red, green, blue}).rowOf(1);
        CHECK(flat > 0 && up > 0 && flat - up > 15);
        std::vector<Bytes> b = blobs;
        const int held = shoot(d + "part #0 #1 1 0.1\npgeo 0\nptex 1 #4\n", b).rowOf(1);
        CHECK(held > 0 && flat - held > 15);
        b.push_back(face(0, 0, -.5f));
        const Shot s = shoot("figure 1\nbody #0 #1 #5\ngeosets 0,401\n" + sheet + "tex 2 #3\n", b);
        CHECK(s.ok && s.rowOf(1) == flat);  // all bones move alike: the frame follows
    }
    {  // gear at its point, mirrored gear still faces the viewer, second models by bone name
        const std::string d = head + "geosets 0\n" + sheet;
        const Shot s = shoot(d + "part #0 #1 11 0.25\npgeo 0\nptex 1 #3\n", blobs), m = shoot(d + "part #0 #1 11 0.25 mirror\npgeo 0\nptex 1 #3\n", blobs);
        CHECK(s.ok && s.rowOf(1) >= 5 && s.rowOf(1) < 15 && s.rowOf(0) > s.rowOf(1) + 10);
        CHECK(m.ok && m.rowOf(1) == s.rowOf(1));
        CHECK(shoot(d + "part #0 #1 77 1\nptex 1 #3\n", blobs).pic.notes.find("skipped part at 77") == 0);
        const Shot t = shoot(d + "second #0 #1 401\ntex 2 #4\n", blobs);
        CHECK(t.ok && t.pic.notes.empty() && t.rowOf(2) > 40);
    }
    {  // a texture that is not there is named
        const Shot s = shoot(head + "geosets 0,401,5\n" + sheet, blobs);
        CHECK(s.ok && s.pic.notes.find("skipped geoset 401 of the body: no texture type 2\n") != std::string::npos);
        CHECK(s.pic.notes.find("no texture file 902\n") != std::string::npos);
    }
    {  // files beside the model: asked for by number, drawn like the ones that carry everything; the short form too
        const std::string d = "geosets 0,401\n" + sheet + "tex 2 #3\n";
        const Shot whole = shoot(head + d, {body(kInside, .3f).m2, f.skin, red, green, blue});
        std::vector<int32_t> ids;
        std::string e;
        const Files k = body(kSkel, .3f), a = body(kAnimFile, .3f);
        CHECK(fig::needs(head + d, view({k.m2, k.skin, red, green}), ids, e) && ids == std::vector<int32_t>{900});
        CHECK(fig::needs(head + "geosets 5\n", view({a.m2, a.skin}), ids, e) && (ids == std::vector<int32_t>{-902, 901}));
        CHECK(!shoot(head + d, {k.m2, k.skin, red, green}).ok && !shoot(head + d, {a.m2, a.skin, red, green}).ok);
        CHECK(shoot(head + d + "file 900 #4\n", {k.m2, k.skin, red, green, k.skel}).pic.argb == whole.pic.argb);
        CHECK(shoot(head + d + "file 901 #4\n", {a.m2, a.skin, red, green, a.anim}).pic.argb == whole.pic.argb);
        std::vector<uint8_t> cut;
        const Bytes m = body(kInside, .3f).m2;
        CHECK(fig::slim({m.data(), m.size()}, cut, e) && shoot(head + d, {cut, f.skin, red, green}).pic.argb == whole.pic.argb);
        CHECK(shoot(head + d + "part #0 #1 1 0.5\nptex 1 #3\n", {cut, f.skin, red, green}).pic.argb ==
              shoot(head + d + "part #0 #1 1 0.5\nptex 1 #3\n", {m, f.skin, red, green}).pic.argb);
        CHECK(fig::skinOf({cut.data(), cut.size()}) == 777 && fig::skinOf({red.data(), red.size()}) == 0);
        CHECK(!fig::slim({k.m2.data(), k.m2.size()}, cut, e) && cut.empty() && !fig::slim({a.m2.data(), a.m2.size()}, cut, e));
    }
    {  // the versions this game has, and none that was never seen
        CHECK(shoot(head + "geosets 0\n" + sheet, {body(kInside, 0, 274).m2, f.skin, red}).ok);
        CHECK(!shoot(head + "geosets 0\n" + sheet, {body(kInside, 0, 256).m2, f.skin, red}).ok);
        CHECK(!shoot(head + "geosets 0\n" + sheet, {Bytes(5000, 0), f.skin, red}).ok);  // an encrypted file reads as zeros
    }
    // a description that is not understood is refused, never half obeyed
    for (const char* bad : {"", "figure 2\nbody #0 #1\ngeosets 0\n", "figure 1\nbody #0 #1\n", "figure 1\nbody #0 #9\ngeosets 0\n",
                            "figure 1\nbody #0 #1\ngeosets 0\nhat 5\n", "figure 1\nbody #0 #1\ngeosets 0,\n", "figure 1\nbody #0 #1\ngeosets 0\nturn 1e9\n",
                            "figure 1\nbody #0 #1\ngeosets 0\ncanvas 16 16\nlayer #2 8 0 16 16 0\n", "figure 1\nbody #0 #1\ngeosets 0\nptex 2 #2\n",
                            "figure 1\nbody #0 #1\ngeosets 0\ncanvas 99999 16\n", "figure 1\nbody #0 #1\ngeosets 0\npart #0 #1 1 nan\n",
                            "figure 1\nbody #0 #1\ngeosets 0 5\n", "figure 1\nbody #0 #1\ngeosets 77\n", "figure 1\nbody #0 #1\ngeosets 0\nturn 1,5\n"}) {
        const Shot s = shoot(bad, blobs);
        CHECK(!s.ok && !s.error.empty() && s.pic.argb.empty());
    }
    for (char c : shoot("figure 1\nh\xc3\xa4t 1\n", blobs).error) CHECK(c >= 32 && c < 127);  // goes to Java as it is
    {  // giving up
        int calls = 0;
        const fig::Stop stop{[](void* p) { return ++*static_cast<int*>(p) > 2; }, &calls};
        const Shot s = shoot(head + "geosets 0\n" + sheet, blobs, stop);
        CHECK(!s.ok && s.error == "stopped" && s.pic.argb.empty());
    }
    std::printf(failed ? "%d failed\n" : "all good\n", failed);
    return failed != 0;
}
