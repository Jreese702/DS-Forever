// The drawing as a program of its own (FigureHelper.kt): a crash or a lack of memory in here costs one picture, never the launcher that
// shows the running game. In the APK as libfiguredraw.so, because Android starts programs only from the libraries' folder.
//   libfiguredraw.so slim | needs | draw <in> <out>          the files: job.h; the exit codes: figdraw::Exit, a signal = a crash
#include "job.h"

#ifdef _WIN32
#include <windows.h>
#else
#include <dirent.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <unistd.h>
#endif
#ifdef __linux__
#include <sys/prctl.h>
#endif

namespace {
#ifdef _WIN32
void settle() { SetErrorMode(SEM_FAILCRITICALERRORS | SEM_NOGPFAULTERRORBOX); }
struct File {
    std::vector<uint8_t> all;
    const uint8_t* p = nullptr;
    size_t n = 0;
    explicit File(const char* path) {
        std::FILE* f = std::fopen(path, "rb");
        if (!f) return;
        std::fseek(f, 0, SEEK_END);
        const long size = std::ftell(f);
        std::rewind(f);
        try {
            if (size > 0) all.resize(static_cast<size_t>(size));
        } catch (...) {
            std::fclose(f);
            throw;
        }
        if (!all.empty() && std::fread(all.data(), 1, all.size(), f) == all.size()) p = all.data(), n = all.size();
        std::fclose(f);
    }
};
bool rename(const std::string& from, const char* to) { return MoveFileExA(from.c_str(), to, MOVEFILE_REPLACE_EXISTING) != 0; }
#else
// last in line for the processor; gone with the app, and gone after 20 s even when the app is frozen and cannot stop it (it does at 10)
void settle() {
#ifdef __linux__
    prctl(PR_SET_PDEATHSIG, SIGKILL);
    if (getppid() == 1) _exit(1);  // the app went before the line above
#endif
    alarm(20);
    setpriority(PRIO_PROCESS, 0, 19);
    // the app's open files came along: a socket held here would look open to its other end. close_range is not in every device's list of
    // allowed calls, and a call outside it kills the process
    if (DIR* d = opendir("/proc/self/fd")) {
        std::vector<int> open;
        while (const dirent* e = readdir(d)) {
            const int fd = atoi(e->d_name);
            if (fd > 2 && fd != dirfd(d)) open.push_back(fd);
        }
        closedir(d);
        for (int fd : open) close(fd);
    }
}
// mapped, not read: the pages stay the file's own, so they can go when memory is short
struct File {
    const uint8_t* p = nullptr;
    size_t n = 0;
    explicit File(const char* path) {
        const int fd = open(path, O_RDONLY | O_CLOEXEC);
        if (fd < 0) return;
        struct stat s;
        if (!fstat(fd, &s) && S_ISREG(s.st_mode) && s.st_size > 0) {
            void* m = mmap(nullptr, static_cast<size_t>(s.st_size), PROT_READ, MAP_PRIVATE, fd, 0);
            if (m != MAP_FAILED) p = static_cast<const uint8_t*>(m), n = static_cast<size_t>(s.st_size);
        }
        close(fd);
    }
};
bool rename(const std::string& from, const char* to) { return ::rename(from.c_str(), to) == 0; }
#endif
}  // namespace

int main(int argc, char** argv) {
    try {
        settle();
        if (argc != 4) return figdraw::kBadInput;
        const File in(argv[2]);
        figdraw::Answer a;
        const figdraw::Exit e = figdraw::answer(argv[1], in.p, in.n, a);
        if (e != figdraw::kDone) return e;
        // whole or not at all: the name asked for appears only when everything is in it
        const std::string part = std::string(argv[3]) + ".part";
        std::FILE* f = std::fopen(part.c_str(), "wb");
        if (!f) return figdraw::kNoOutput;
        bool ok = figdraw::write(f, a);
        ok = std::fclose(f) == 0 && ok;
        if (ok && rename(part, argv[3])) return figdraw::kDone;
        std::remove(part.c_str());
        return figdraw::kNoOutput;
    } catch (const std::bad_alloc&) {
        return figdraw::kNoMemory;
    }
}
