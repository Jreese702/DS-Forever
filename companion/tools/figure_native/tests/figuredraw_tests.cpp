// The helper program: the same answers as the drawing itself, byte for byte, and no trust in its input.
//   figuredraw_tests <the program>        runs it too (Windows: also short of memory and killed)
//   figuredraw_tests write <file>         a hand-made drawing job, for the Kotlin side's test (FigureHelperTest)
#include "../draw/job.h"
#include "tiny.h"

#include <cstdio>
#include <cstdlib>
#include <random>
#ifdef _WIN32
#include <windows.h>
#endif

using namespace tiny;
using namespace figdraw;

static int failed = 0;
#define CHECK(x) \
    do { \
        if (!(x)) std::printf("FAILED line %d: %s\n", __LINE__, #x), ++failed; \
    } while (0)

static void number(Bytes& b, int32_t v) {
    const auto* p = reinterpret_cast<const uint8_t*>(&v);
    b.insert(b.end(), p, p + 4);
}
static Bytes packed(int w, int h, const std::string& desc, const std::vector<Bytes>& blobs) {
    Bytes b{'F', 'G', 'J', '1'};
    number(b, w), number(b, h), number(b, static_cast<int32_t>(desc.size()));
    b.insert(b.end(), desc.begin(), desc.end());
    number(b, static_cast<int32_t>(blobs.size()));
    for (const Bytes& x : blobs) number(b, static_cast<int32_t>(x.size())), b.insert(b.end(), x.begin(), x.end());
    return b;
}
static Bytes expected(Kind kind, const void* data, size_t n, const std::string& notes) {
    Bytes b{'F', 'G', 'O', '1'};
    number(b, kind), number(b, static_cast<int32_t>(n));
    const auto* p = static_cast<const uint8_t*>(data);
    if (n) b.insert(b.end(), p, p + n);
    number(b, static_cast<int32_t>(notes.size()));
    b.insert(b.end(), notes.begin(), notes.end());
    return b;
}
static bool load(const std::string& path, Bytes& b) {
    std::FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    uint8_t block[4096];
    b.clear();
    for (size_t n; (n = std::fread(block, 1, sizeof(block), f)) > 0;) b.insert(b.end(), block, block + n);
    std::fclose(f);
    return true;
}
static void save(const std::string& path, const Bytes& b) {
    std::FILE* f = std::fopen(path.c_str(), "wb");
    if (!f || std::fwrite(b.data(), 1, b.size(), f) != b.size()) std::printf("cannot write %s\n", path.c_str()), ++failed;
    if (f) std::fclose(f);
}
static Exit ask(const char* mode, const Bytes& b, Answer& a) {
    a = Answer();
    // a copy of exactly this size, so that the address sanitizer sees one byte too many
    const std::unique_ptr<uint8_t[]> own(new uint8_t[b.size() + !b.size()]);
    if (!b.empty()) std::memcpy(own.get(), b.data(), b.size());
    return answer(mode, own.get(), b.size(), a);
}

struct Drawing {
    std::string desc;
    std::vector<Bytes> blobs;
};
static Drawing dressed() {
    const Files f = body(kInside, .3f), g = body();
    return {"figure 1\nbody #0 #1 #2\ngeosets 0,401,5\ncanvas 32 16\nlayer #3 0 0 32 16 0\nlayer #4 4 4 9 7 1\ntex 2 #4\nsecond #5 #6 401\n"
            "part #5 #6 1 0.5\nptex 1 #4\npart #5 #6 11 0.3 mirror\npgeo 0,5\nptex 1 #3\nturn 20\n",
            {f.m2, f.skin, face(0, .1f, 0), texture(8, 8, rgba(200, 90, 60)), texture(3, 5, rgba(20, 200, 60, 130)), g.m2, g.skin}};
}

#ifdef _WIN32
// the exit code; -1 = it did not start, -2 = killed after killMs. limit: bytes of memory it may ask for, 0 = as many as it likes
static int run(const std::string& program, const std::string& words, size_t limit = 0, DWORD killMs = INFINITE) {
    const HANDLE job = CreateJobObjectA(nullptr, nullptr);
    JOBOBJECT_EXTENDED_LIMIT_INFORMATION l{};
    l.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE | (limit ? JOB_OBJECT_LIMIT_PROCESS_MEMORY : 0);
    l.ProcessMemoryLimit = limit;
    SetInformationJobObject(job, JobObjectExtendedLimitInformation, &l, sizeof(l));
    std::string line = "\"" + program + "\" " + words;
    STARTUPINFOA s{};
    s.cb = sizeof(s);
    PROCESS_INFORMATION p;
    if (!CreateProcessA(nullptr, &line[0], nullptr, nullptr, FALSE, CREATE_SUSPENDED, nullptr, nullptr, &s, &p)) return -1;
    AssignProcessToJobObject(job, p.hProcess);
    ResumeThread(p.hThread);
    int code = -2;
    DWORD end = 0;
    if (WaitForSingleObject(p.hProcess, killMs) == WAIT_OBJECT_0 && GetExitCodeProcess(p.hProcess, &end)) {
        code = static_cast<int>(end);
    } else {
        TerminateProcess(p.hProcess, 9);
        WaitForSingleObject(p.hProcess, INFINITE);
    }
    CloseHandle(p.hThread), CloseHandle(p.hProcess), CloseHandle(job);
    return code;
}

static void program(const std::string& exe) {
    const std::string in = "figuredraw_test.in", out = "figuredraw_test.out", files = in + " " + out;
    const Drawing d = dressed();
    const auto gone = [&] {
        Bytes b;
        return !load(out, b) && !load(out + ".part", b);
    };
    fig::Picture pic;
    std::string e;
    Bytes got;
    std::remove(out.c_str());
    CHECK(fig::draw(d.desc, view(d.blobs), 84, 120, {}, pic, e));
    save(in, packed(84, 120, d.desc, d.blobs));
    CHECK(run(exe, "draw " + files) == kDone && load(out, got) && got == expected(kPicture, pic.argb.data(), pic.argb.size() * 4, pic.notes));
    CHECK(run(exe, "draw " + files) == kDone && load(out, got) && !load(out + ".part", got));  // over an older answer
    std::vector<int32_t> ids;
    CHECK(fig::needs(d.desc, view(d.blobs), ids, e) && !ids.empty());
    CHECK(run(exe, "needs " + files) == kDone && load(out, got) && got == expected(kIds, ids.data(), ids.size() * 4, ""));
    std::vector<uint8_t> lean;
    CHECK(fig::slim({d.blobs[0].data(), d.blobs[0].size()}, lean, e));
    save(in, packed(0, 0, "", {d.blobs[0]}));
    CHECK(run(exe, "slim " + files) == kDone && load(out, got) && got == expected(kBytes, lean.data(), lean.size(), ""));
    std::remove(out.c_str());

    Bytes cut = packed(84, 120, d.desc, d.blobs);
    cut.resize(cut.size() / 2);
    save(in, cut);
    CHECK(run(exe, "draw " + files) == kBadInput && gone());
    save(in, {});
    CHECK(run(exe, "draw " + files) == kBadInput && gone());
    CHECK(run(exe, "draw no_such_file " + out) == kBadInput && run(exe, "draw " + in) == kBadInput && run(exe, "") == kBadInput && gone());
    save(in, packed(84, 120, d.desc, d.blobs));
    CHECK(run(exe, "paint " + files) == kBadInput && gone());
    CHECK(run(exe, "draw " + in + " no_such_folder/x") == kNoOutput);

#ifndef __SANITIZE_ADDRESS__  // the sanitizer needs more than this for itself
    // short of memory while it draws, then while it reads; then the same job with enough
    save(in, packed(2048, 2048, d.desc, d.blobs));
    CHECK(run(exe, "draw " + files, 40u << 20) == kNoMemory && gone());
    std::vector<Bytes> big = d.blobs;
    big.emplace_back(60u << 20);
    save(in, packed(84, 120, d.desc, big));
    CHECK(run(exe, "draw " + files, 40u << 20) == kNoMemory && gone());
    CHECK(run(exe, "draw " + files, 400u << 20) == kDone);
#endif
    std::remove(out.c_str());

    // killed at work: nothing under the name that was asked for
    save(in, packed(2048, 2048, d.desc, d.blobs));
    CHECK(run(exe, "draw " + files, 0, 60) == -2 && gone());
    std::remove(in.c_str()), std::remove((out + ".part").c_str());
}
#endif

int main(int argc, char** argv) {
    const Drawing d = dressed();
    if (argc == 3 && !std::strcmp(argv[1], "write")) return save(argv[2], packed(84, 120, d.desc, d.blobs)), failed;

    const Bytes good = packed(84, 120, d.desc, d.blobs);
    Answer a;
    {
        fig::Picture pic;
        std::string e;
        CHECK(fig::draw(d.desc, view(d.blobs), 84, 120, {}, pic, e) && ask("draw", good, a) == kDone && a.kind == kPicture);
        CHECK(a.pic.argb == pic.argb && a.notes == pic.notes && !a.notes.empty() && a.size() == 84 * 120 * 4);
        CHECK(ask("needs", good, a) == kDone && a.kind == kIds && a.ids == std::vector<int32_t>{-static_cast<int32_t>(kOwnTexture)});
    }
    {  // a refusal is an answer, with the drawing's own words
        fig::Picture pic;
        std::string e;
        CHECK(!fig::draw("figure 2\n", view(d.blobs), 84, 120, {}, pic, e) && !e.empty());
        CHECK(ask("draw", packed(84, 120, "figure 2\n", d.blobs), a) == kDone && a.kind == kRefused && a.size() == 0 && a.notes == e);
        CHECK(ask("draw", packed(-5, 1 << 30, d.desc, d.blobs), a) == kDone && a.kind == kRefused);
        CHECK(ask("draw", packed(84, 120, "", {}), a) == kDone && a.kind == kRefused);
        CHECK(ask("slim", packed(0, 0, "", {{1, 2, 3}}), a) == kDone && a.kind == kRefused && !a.notes.empty());
    }
    // cut anywhere, or longer than it says
    for (size_t n = 0; n < good.size(); n += n < 600 ? 1 : 97) CHECK(ask("draw", Bytes(good.begin(), good.begin() + static_cast<std::ptrdiff_t>(n)), a) == kBadInput);
    {
        Bytes b = good;
        b.push_back(0);
        CHECK(ask("draw", b, a) == kBadInput && ask("print", good, a) == kBadInput && ask("slim", good, a) == kBadInput);
        CHECK(ask("slim", packed(0, 0, "", {}), a) == kBadInput && ask("slim", packed(0, 0, "x", {{1}}), a) == kBadInput);
        CHECK(answer("draw", nullptr, 0, a) == kBadInput);
    }
    // silly lengths and counts, at each of the three kinds of place
    for (size_t at : {size_t(12), 16 + d.desc.size(), 20 + d.desc.size()})
        for (uint32_t v : {0x7fffffffu, 0x80000000u, 0xffffffffu, 0x40000000u, 1025u, 1000000u}) {
            Bytes b = good;
            std::memcpy(&b[at], &v, 4);
            CHECK(ask("draw", b, a) == kBadInput);
        }
    std::mt19937 rng(7);
    int drawn = 0;
    for (int i = 0; i < 1500; ++i) {
        Bytes b = good;
        for (uint32_t k = rng() % 6 + 1; k; --k) b[rng() % (i % 2 ? 24 + d.desc.size() : b.size())] = static_cast<uint8_t>(rng());
        const int32_t size[2] = {84, 120};
        std::memcpy(&b[4], size, 8);
        const Exit e = ask(i % 3 ? "draw" : "needs", b, a);
        CHECK(e == kDone || e == kBadInput || e == kNoMemory);
        drawn += e == kDone && a.kind != kRefused;
    }
    CHECK(drawn > 20 && drawn < 1500);
#ifdef _WIN32
    if (argc > 1) program(argv[1]);
#endif
    std::printf(failed ? "%d failed\n" : "all fine\n", failed);
    return failed != 0;
}
