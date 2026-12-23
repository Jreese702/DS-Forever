// Broken files: cut short, bytes changed at random, silly counts, spoiled descriptions. Every call has to come back, drawn or refused.
// Best built with FIGURE_ASAN=ON.   figure_fuzz [rounds] [seed] [a pack of figure_host]
#include "tiny.h"

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <random>

using namespace tiny;

static bool load(const char* path, std::string& desc, std::vector<Bytes>& blobs) {
    FILE* f = std::fopen(path, "rb");
    if (!f) return false;
    uint32_t n = 0, count = 0;
    bool ok = std::fread(&n, 4, 1, f) == 1 && n < 65536;
    if (ok) desc.resize(n), ok = std::fread(&desc[0], 1, n, f) == n && std::fread(&count, 4, 1, f) == 1 && count < 1024;
    for (uint32_t i = 0; ok && i < count; ++i) {
        ok = std::fread(&n, 4, 1, f) == 1;
        if (ok) blobs.emplace_back(n), ok = !n || std::fread(blobs.back().data(), 1, n, f) == n;
    }
    std::fclose(f);
    return ok;
}

int main(int argc, char** argv) {
    const int rounds = argc > 1 ? std::atoi(argv[1]) : 4000;
    std::mt19937 rng(argc > 2 ? static_cast<unsigned>(std::atoi(argv[2])) : 1u);
    const auto pick = [&](size_t n) { return n ? static_cast<size_t>(rng()) % n : 0; };
    struct Case {
        std::string desc;
        std::vector<Bytes> blobs;
    };
    std::vector<Case> cases;
    if (argc > 3) {
        cases.emplace_back();
        if (!load(argv[3], cases[0].desc, cases[0].blobs)) return 3;
        std::vector<uint8_t> cut;  // the whole body would be copied every round
        std::string e;
        if (!fig::slim({cases[0].blobs[0].data(), cases[0].blobs[0].size()}, cut, e)) return 4;
        cases[0].blobs[0].swap(cut);
    } else {
        for (Place p : {kInside, kSkel, kAnimFile}) {
            const Files f = body(p, .3f), g = body();
            std::string d = "figure 1\nbody #0 #1 #2\ngeosets 0,401,5\ncanvas 32 16\nlayer #3 0 0 32 16 0\nlayer #4 4 4 9 7 1\nlayer #4 0 0 8 8 6\n"
                            "tex 2 #4\nsecond #5 #6 401\npart #5 #6 1 0.5\nptex 1 #4\npart #5 #6 11 0.3 mirror\npgeo 0,5\nptex 1 #3\nfile 902 #4\nturn 20\n";
            std::vector<Bytes> b{f.m2, f.skin, face(0, .1f, 0), texture(8, 8, rgba(200, 90, 60)), texture(3, 5, rgba(20, 200, 60, 130)), g.m2, g.skin};
            if (p != kInside) d += "file " + std::to_string(p == kSkel ? kSkelId : kAnimId) + " #7\n", b.push_back(p == kSkel ? f.skel : f.anim);
            cases.push_back({d, b});
        }
    }
    static const uint32_t silly[] = {0, 1, 0x7f, 0xff, 0x7fff, 0xffff, 0x10000, 0x7fffffff, 0x80000000, 0xffffffff, 0x7f800000, 0x7fc00000, 0x55555556, 0x4b000000};
    int drawn = 0, refused = 0, cuts = 0;
    double slowest = 0;
    const auto began = std::chrono::steady_clock::now();
    for (int i = 0; i < rounds; ++i) {
        const Case& c = cases[static_cast<size_t>(i) % cases.size()];
        std::string desc = c.desc, error;
        std::vector<Bytes> b = c.blobs;
        const int kind = i / static_cast<int>(cases.size()) % 5;
        Bytes& hit = b[pick(b.size())];
        if (kind == 0) {
            hit.resize(pick(hit.size() + 1));
            hit.shrink_to_fit();  // so that the sanitizer sees the very end
        } else if (kind == 1) {
            for (size_t k = 1 + pick(8); k && !hit.empty(); --k) hit[pick(hit.size())] = static_cast<uint8_t>(rng());
        } else if (kind == 2 || kind == 3) {  // a count, an offset or a number of the head, or anywhere
            for (size_t k = 1 + pick(3); k && hit.size() > 8; --k) {
                const size_t at = pick((kind == 2 ? std::min<size_t>(hit.size(), 0x150) : hit.size()) - 4) & ~static_cast<size_t>(3);
                const uint32_t v = pick(3) ? silly[pick(sizeof(silly) / sizeof(*silly))] : static_cast<uint32_t>(pick(hit.size() * 2));
                std::memcpy(&hit[at], &v, 4);
            }
        } else {
            static const char chars[] = "0123456789 #,-.\nbodypartlayer";
            for (size_t k = 1 + pick(3); k; --k) desc[pick(desc.size())] = chars[pick(sizeof(chars) - 1)];
        }
        const std::vector<fig::Blob> v = view(b);
        fig::Picture pic;
        std::vector<int32_t> ids;
        std::vector<uint8_t> cut;
        const auto t = std::chrono::steady_clock::now();
        const bool ok = fig::draw(desc, v, 48, 64, {}, pic, error);
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t).count();
        slowest = ms > slowest ? ms : slowest;
        ok ? ++drawn : ++refused;
        if (ok != error.empty() || pic.argb.size() != (ok ? 48u * 64u : 0u)) return std::printf("round %d: a bad answer\n", i), 1;
        fig::needs(desc, v, ids, error);
        fig::skinOf(v[0]);
        if (fig::slim(v[0], cut, error)) {  // what was cut must be readable again
            ++cuts;
            std::vector<fig::Blob> again = v;
            again[0] = {cut.data(), cut.size()};
            fig::Picture p2;
            const bool ok2 = fig::draw(desc, again, 48, 64, {}, p2, error);
            if (ok && (!ok2 || p2.argb != pic.argb)) return std::printf("round %d: the short form draws something else\n", i), 1;
        }
    }
    std::printf("%d rounds: %d drawn, %d refused, %d cut short and drawn again, slowest %.0f ms, %.1f s\n", rounds, drawn, refused, cuts, slowest,
                std::chrono::duration<double>(std::chrono::steady_clock::now() - began).count());
    return 0;
}
