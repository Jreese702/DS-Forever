// Starts the helper program from the launcher (FigureHelper.kt). Not Java's ProcessBuilder: a plain fork copies the page tables of the
// whole app while its other threads wait for memory, and those show the running game. posix_spawn with vfork copies nothing and holds up
// the calling thread only. bionic takes vfork only when the flag asks for it (as soon as there are other flags or file actions).
#include <jni.h>

#include <cerrno>
#include <fcntl.h>
#include <new>
#include <signal.h>
#include <spawn.h>
#include <string>
#include <sys/wait.h>
#include <vector>

namespace {
int start(const std::vector<std::string>& words) {
    std::vector<char*> argv;
    for (const std::string& w : words) argv.push_back(const_cast<char*>(w.c_str()));
    argv.push_back(nullptr);
    // not the app's own environment: it is not ours to read while another thread may change it, and it could name a preload
    char root[] = "ANDROID_ROOT=/system", data[] = "ANDROID_DATA=/data";
    char* env[] = {root, data, nullptr};
    posix_spawnattr_t attr;
    posix_spawn_file_actions_t files;
    if (int e = posix_spawnattr_init(&attr)) return -e;
    if (int e = posix_spawn_file_actions_init(&files)) return posix_spawnattr_destroy(&attr), -e;
    sigset_t none, usual;
    sigemptyset(&none), sigemptyset(&usual);
    for (int s : {SIGPIPE, SIGCHLD, SIGALRM, SIGTERM}) sigaddset(&usual, s);  // an ignored signal stays ignored in a new program
    int e = posix_spawnattr_setsigmask(&attr, &none);
    if (!e) e = posix_spawnattr_setsigdefault(&attr, &usual);
    if (!e) e = posix_spawnattr_setflags(&attr, POSIX_SPAWN_USEVFORK | POSIX_SPAWN_SETSIGMASK | POSIX_SPAWN_SETSIGDEF);
    for (int fd = 0; !e && fd < 3; ++fd) e = posix_spawn_file_actions_addopen(&files, fd, "/dev/null", O_RDWR, 0);
    pid_t pid = 0;
    if (!e) e = posix_spawn(&pid, argv[0], &files, &attr, argv.data(), env);
    posix_spawn_file_actions_destroy(&files);
    posix_spawnattr_destroy(&attr);
    return e ? -e : pid;
}
}  // namespace

extern "C" {
JNIEXPORT jint JNICALL Java_com_jrees_wowcompanion_FigureNative_start(JNIEnv* env, jclass, jobjectArray command) {
    try {
        std::vector<std::string> words;
        const jsize n = command ? env->GetArrayLength(command) : 0;
        for (jsize i = 0; i < n; ++i) {
            const auto s = static_cast<jstring>(env->GetObjectArrayElement(command, i));
            const char* c = s ? env->GetStringUTFChars(s, nullptr) : nullptr;
            if (!c) return env->ExceptionClear(), -EINVAL;
            struct Held {
                JNIEnv* env;
                jstring s;
                const char* c;
                ~Held() { env->ReleaseStringUTFChars(s, c), env->DeleteLocalRef(s); }
            } held{env, s, c};
            words.emplace_back(c);
        }
        return words.empty() ? -EINVAL : start(words);
    } catch (const std::bad_alloc&) {
        return -ENOMEM;
    }
}

// asks before it kills: once the end was told, the number may belong to somebody else
JNIEXPORT jint JNICALL Java_com_jrees_wowcompanion_FigureNative_ended(JNIEnv*, jclass, jint pid, jboolean kill) {
    if (pid <= 1) return -2;
    int status = 0;
    const pid_t r = waitpid(pid, &status, WNOHANG);
    if (r == pid) return WIFSIGNALED(status) ? 256 + WTERMSIG(status) : WIFEXITED(status) ? WEXITSTATUS(status) : -1;
    if (r < 0 && errno != EINTR) return -2;
    if (kill) ::kill(pid, SIGKILL);
    return -1;
}
}  // extern "C"
