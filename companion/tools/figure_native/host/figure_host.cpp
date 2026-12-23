// PC runner: draws a pack (description + blobs in one file) and writes the raw picture; prints time and memory. Packs hold game
// art and never go into git.
//   figure_host <pack> <w> <h> <out.argb | -> [runs] [slim]
//   figure_host needs <pack>
#include "../src/figure.h"

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#ifdef _WIN32
#include <windows.h>
// after windows.h
#include <psapi.h>
#endif

static double peakMb() {
#ifdef _WIN32
    PROCESS_MEMORY_COUNTERS c;
    GetProcessMemoryInfo(GetCurrentProcess(), &c, sizeof(c));
    return c.PeakPagefileUsage / 1048576.0;
#else
    return 0;
#endif
}

static bool load(const char* path, std::string& desc, std::vector<std::vector<uint8_t>>& blobs) {
    FILE* f = std::fopen(path, "rb");
    if (!f) return false;
    uint32_t n = 0, count = 0;
    bool ok = std::fread(&n, 4, 1, f) == 1 && n < 65536;
    if (ok) desc.resize(n), ok = std::fread(&desc[0], 1, n, f) == n && std::fread(&count, 4, 1, f) == 1 && count < 1024;
    for (uint32_t i = 0; ok && i < count; ++i) {
        ok = std::fread(&n, 4, 1, f) == 1 && n < 200000000;
        if (ok) blobs.emplace_back(n), ok = !n || std::fread(blobs.back().data(), 1, n, f) == n;
    }
    std::fclose(f);
    return ok;
}

int main(int argc, char** argv) {
    const bool ask = argc == 3 && !std::strcmp(argv[1], "needs");
    if (!ask && argc < 5) return 2;
    std::string desc, error;
    std::vector<std::vector<uint8_t>> data;
    if (!load(argv[ask ? 2 : 1], desc, data)) return 3;
    size_t cut = 0;
    if (argc > 6 && !data.empty()) {
        std::vector<uint8_t> lean;
        if (!fig::slim({data[0].data(), data[0].size()}, lean, error)) return std::printf("slim: %s\n", error.c_str()), 5;
        cut = lean.size();
        data[0].swap(lean);
        std::vector<uint8_t>().swap(lean);
    }
    std::vector<fig::Blob> blobs;
    size_t total = 0;
    for (const auto& d : data) blobs.push_back({d.data(), d.size()}), total += d.size();
    if (ask) {
        std::vector<int32_t> ids;
        if (!fig::needs(desc, blobs, ids, error)) return std::printf("%s\n", error.c_str()), 4;
        std::printf("needs");
        for (int32_t i : ids) std::printf(" %d", i);
        std::printf(" skin %d\n", fig::skinOf(blobs[0]));
        return 0;
    }
    const double before = peakMb();
    double best = 1e9;
    fig::Picture pic;
    for (int i = 0, runs = argc > 5 ? std::atoi(argv[5]) : 1; i < runs; ++i) {
        const auto t = std::chrono::steady_clock::now();
        if (!fig::draw(desc, blobs, std::atoi(argv[2]), std::atoi(argv[3]), {}, pic, error)) return std::printf("%s\n", error.c_str()), 4;
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t).count();
        if (ms < best) best = ms;
    }
    std::printf("ms %.1f blobs_mb %.1f own_mb %.1f slim_mb %.1f\n%s", best, total / 1048576.0, peakMb() - before, cut / 1048576.0, pic.notes.c_str());
    if (std::strcmp(argv[4], "-")) {
        FILE* f = std::fopen(argv[4], "wb");
        if (!f) return 6;
        std::fwrite(pic.argb.data(), 4, pic.argb.size(), f);
        std::fclose(f);
    }
    return 0;
}
