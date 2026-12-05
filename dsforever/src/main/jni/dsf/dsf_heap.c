/*
 * DS FOREVER'S NATIVE HEAP HANDED BACK (test build 1489, the user's pick 2026-11-18, #56): at each memory relief (the game's start, its
 * world entry, every loading screen, the art's let-go: MemWatch.relieve) the allocator returns the pages it holds free to Android.
 * The 1.0.33 / 1.0.34 reports: native 147 MB resident with 83 MB in use (the heap grown to 263 MB, p90 368). Bionic's mallopt:
 * M_PURGE_ALL (Android 14+: also the secondary cache), else M_PURGE (Android 9+); 1 = done, 0 = not supported here.
 */
#include <jni.h>
#include <errno.h>
#include <malloc.h>

#ifndef M_PURGE
#define M_PURGE (-101)
#endif
#ifndef M_PURGE_ALL
#define M_PURGE_ALL (-104)
#endif

/* 2 = M_PURGE_ALL done, 1 = M_PURGE done, 0 = neither is supported */
JNIEXPORT jint JNICALL Java_com_jrees_wowcompanion_NativeHeap_purge(JNIEnv *env, jclass cls) {
    (void) env; (void) cls;
    if (mallopt(M_PURGE_ALL, 0) == 1) return 2;
    if (mallopt(M_PURGE, 0) == 1) return 1;
    return 0;
}

/*
 * DS FOREVER'S OWN IDLE MEMORY INTO ZRAM (the user's pick, 2026-11-23: "DS Forever's own idle memory when memory runs low";
 * PageOut.kt, on MemWatch's thread, never the UI thread): at most [capKib] KiB of the resident pages of this process's native
 * allocator regions (dsf_pageout.h PO_SELF: [anon:scudo:...] / [anon:libc_malloc] only - never the Java heap, the JIT, stacks or a
 * driver's memory) paged out with MADV_PAGEOUT. Answer: {rc, regions, eligible KB, resident KB, paged KB, came-back KB, chunks
 * skipped as in use, ms}; null = no memory for the answer.
 */
#include <pthread.h>
#include <signal.h>
#include <string.h>
#include <sys/syscall.h>
#include <unistd.h>
#include "dsf_pageout.h"

static po_state g_self;
static int g_self_init;
static pthread_mutex_t g_self_lock = PTHREAD_MUTEX_INITIALIZER;

JNIEXPORT jlongArray JNICALL Java_com_jrees_wowcompanion_NativeHeap_pageOutSelf(JNIEnv *env, jclass cls, jint capKib) {
    (void) cls;
    po_result r;
    pthread_mutex_lock(&g_self_lock);
    if (!g_self_init) { po_state_init(&g_self, (size_t) sysconf(_SC_PAGESIZE)); g_self_init = 1; }
    po_run(&g_self, PO_SELF, capKib > 0 ? (uint64_t) capKib * 1024u : 0, &r);
    pthread_mutex_unlock(&g_self_lock);
    jlong v[8] = { r.rc, r.regions, (jlong) r.eligible_kb, (jlong) r.resident_kb, (jlong) r.paged_kb, (jlong) r.back_kb,
                   r.hot_skipped, (jlong) r.ms };
    jlongArray out = (*env)->NewLongArray(env, 8);
    if (out) (*env)->SetLongArrayRegion(env, out, 0, 8, v);
    return out;
}

/*
 * THE WINE HELPERS' REQUEST (PageOut.kt): SIGURG with DS Forever's value to [pid] (a helper of our own uid that PageOut checked:
 * never the game). libdsf-pageout.so's handler serves only this value. 0 = sent, else -errno.
 */
JNIEXPORT jint JNICALL Java_com_jrees_wowcompanion_NativeHeap_pageOutSignal(JNIEnv *env, jclass cls, jint pid) {
    (void) env; (void) cls;
    if (pid <= 1 || pid == getpid()) return -22;
    union sigval v;
    v.sival_int = 0x44534650;      /* PO_MAGIC */
    return sigqueue((pid_t) pid, SIGURG, v) == 0 ? 0 : -errno;
}

/*
 * THE GAME CLIENT'S REQUEST (PageOut.kt GamePageOut, the user's pick 2026-11-23 "Yes, carefully"): SIGURG with DS Forever's GAME value
 * to the game client [pid] (our own uid, checked by name and by its handler), sent ONLY to its thread [tid] (one asleep and nearly
 * idle, so no busy game thread runs the request) with rt_tgsigqueueinfo, the call bionic's own pthread_sigqueue makes (in every app's
 * seccomp list since Android 10). Never to the process as a whole: the kernel would hand that one to the first thread not blocking
 * it, the game's main (render) thread first, which would then run the page-out between two frames. A thread that is gone answers
 * -ESRCH (GamePageOut picks another). libdsf-pageout.so's handler serves this value only in the game client, cold-only.
 * 0 = sent, else -errno (-EINVAL for no thread).
 */
JNIEXPORT jint JNICALL Java_com_jrees_wowcompanion_NativeHeap_pageOutSignalGame(JNIEnv *env, jclass cls, jint pid, jint tid) {
    (void) env; (void) cls;
    if (pid <= 1 || pid == getpid() || tid <= 0) return -22;
    siginfo_t si;
    memset(&si, 0, sizeof si);
    si.si_signo = SIGURG;
    si.si_code = SI_QUEUE;
    si.si_pid = getpid();
    si.si_uid = getuid();
    si.si_value.sival_int = 0x44534647;   /* PO_MAGIC_GAME */
    return syscall(__NR_rt_tgsigqueueinfo, (pid_t) pid, (pid_t) tid, SIGURG, &si) == 0 ? 0 : -errno;
}

/*
 * THE GAME'S LOG TRIMMED WITHOUT ROOT (fix/log-trim A, the user's yes 2026-12-05; LogTrim.kt / LogTail.kt, the log reader's own
 * background thread): General.log grew ~4 MiB a minute and only the root reader ever freed it. punchLog frees the part the reader has
 * already read - fallocate(FALLOC_FL_PUNCH_HOLE | FALLOC_FL_KEEP_SIZE): its disk blocks and its page cache go, the apparent size, every
 * offset and the game's own write position stay, and no byte past [from + len] is touched. Answer: {rc (0 = done, else -errno; the
 * reader falls back on -EOPNOTSUPP / -ENOSYS / -EINVAL), size, allocated bytes before, after}. truncateLog is that fallback: the file
 * emptied ONLY if it is exactly [size] bytes long (what the reader has read), the check and the ftruncate in one call right after a
 * read. Answer: {rc (0 = done, -EAGAIN = another size now, else -errno), size seen}. Both open the log write-only (never created:
 * a link to it is followed, as the reader's own read follows it); no root.
 */
#include <fcntl.h>
#include <linux/falloc.h>
#include <sys/stat.h>
#include <unistd.h>

static jlongArray dsf_longs(JNIEnv *env, const jlong *v, jsize n) {
    jlongArray out = (*env)->NewLongArray(env, n);
    if (out) (*env)->SetLongArrayRegion(env, out, 0, n, v);
    return out;
}

static int dsf_open_log(JNIEnv *env, jstring jpath) {
    const char *path = jpath ? (*env)->GetStringUTFChars(env, jpath, 0) : 0;
    if (!path) return -EINVAL;
    int fd = open(path, O_WRONLY | O_CLOEXEC);          /* the file the reader reads: a link to it is followed as its read is */
    int err = errno;
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return fd < 0 ? -err : fd;
}

JNIEXPORT jlongArray JNICALL Java_com_jrees_wowcompanion_NativeHeap_punchLog(JNIEnv *env, jclass cls, jstring jpath, jlong from, jlong len) {
    (void) cls;
    jlong v[4] = { -EINVAL, -1, -1, -1 };
    if (from < 0 || len <= 0) return dsf_longs(env, v, 4);
    int fd = dsf_open_log(env, jpath);
    if (fd < 0) { v[0] = fd; return dsf_longs(env, v, 4); }
    struct stat sb;
    if (fstat(fd, &sb) != 0 || !S_ISREG(sb.st_mode)) v[0] = -EINVAL;
    else {
        v[1] = (jlong) sb.st_size;
        v[2] = (jlong) sb.st_blocks * 512;
        if (fallocate(fd, FALLOC_FL_PUNCH_HOLE | FALLOC_FL_KEEP_SIZE, (off_t) from, (off_t) len) != 0) v[0] = -errno;
        else {
            v[0] = 0;
            if (fstat(fd, &sb) == 0) v[3] = (jlong) sb.st_blocks * 512;
        }
    }
    close(fd);
    return dsf_longs(env, v, 4);
}

JNIEXPORT jlongArray JNICALL Java_com_jrees_wowcompanion_NativeHeap_truncateLog(JNIEnv *env, jclass cls, jstring jpath, jlong size) {
    (void) cls;
    jlong v[2] = { -EINVAL, -1 };
    if (size <= 0) return dsf_longs(env, v, 2);
    int fd = dsf_open_log(env, jpath);
    if (fd < 0) { v[0] = fd; return dsf_longs(env, v, 2); }
    struct stat sb;
    if (fstat(fd, &sb) != 0 || !S_ISREG(sb.st_mode)) v[0] = -EINVAL;
    else {
        v[1] = (jlong) sb.st_size;
        if ((jlong) sb.st_size != size) v[0] = -EAGAIN;
        else v[0] = ftruncate(fd, 0) == 0 ? 0 : -errno;
    }
    close(fd);
    return dsf_longs(env, v, 2);
}

/*
 * DS FOREVER'S OWN FILES' CLEAN CACHE DROPPED (test build 1554, the user's pick 2026-12-02 "Drop our file cache"; FileCacheDrop.kt,
 * its own background thread): one file of DS Forever's own (the Wine / Proton rootfs, the drivers and DXVK, the game's executable and
 * DLLs - never the game's data archives) opened READ-ONLY, its clean page cache handed back with posix_fadvise(POSIX_FADV_DONTNEED).
 * The kernel drops only clean, unmapped, unlocked pages: whatever a process has mapped or is writing stays. No root, no system
 * setting. The cache before and after is counted with mincore(2) on a read-only mapping that is never touched (it faults nothing in).
 * Answer: {rc (0 = done, else -errno), size bytes, cached bytes before, cached bytes after (-1 = not counted)}; null = no memory.
 */
#include <fcntl.h>
#include <stdlib.h>
#include <sys/mman.h>
#include <sys/stat.h>

#define DSF_FC_COUNT_MAX ((off_t) 1 << 30)      /* files over 1 GiB are not counted (still dropped) */

static long dsf_fc_cached(void *map, size_t len, size_t page, unsigned char *vec) {
    if (mincore(map, len, vec) != 0) return -1;
    size_t n = (len + page - 1) / page; long c = 0;
    for (size_t i = 0; i < n; i++) c += vec[i] & 1;
    return c;
}

JNIEXPORT jlongArray JNICALL Java_com_jrees_wowcompanion_NativeHeap_dropFileCache(JNIEnv *env, jclass cls, jstring jpath) {
    (void) cls;
    jlong v[4] = { -EINVAL, -1, -1, -1 };
    const char *path = jpath ? (*env)->GetStringUTFChars(env, jpath, 0) : 0;
    if (path) {
        int fd = open(path, O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        if (fd < 0) v[0] = -errno;
        else {
            struct stat sb;
            if (fstat(fd, &sb) != 0 || !S_ISREG(sb.st_mode)) v[0] = -EINVAL;
            else {
                size_t page = (size_t) sysconf(_SC_PAGESIZE);
                v[1] = (jlong) sb.st_size;
                void *map = MAP_FAILED; unsigned char *vec = 0; size_t len = 0;
                if (sb.st_size > 0 && sb.st_size <= DSF_FC_COUNT_MAX) {
                    len = (size_t) sb.st_size;
                    vec = malloc((len + page - 1) / page);
                    if (vec) map = mmap(0, len, PROT_READ, MAP_SHARED, fd, 0);
                }
                long before = map != MAP_FAILED ? dsf_fc_cached(map, len, page, vec) : -1;
                int rc = posix_fadvise(fd, 0, 0, POSIX_FADV_DONTNEED);
                long after = map != MAP_FAILED ? dsf_fc_cached(map, len, page, vec) : -1;
                if (map != MAP_FAILED) munmap(map, len);
                free(vec);
                v[0] = -rc;
                v[2] = before < 0 ? -1 : (jlong) before * (jlong) page;
                v[3] = after < 0 ? -1 : (jlong) after * (jlong) page;
            }
            close(fd);
        }
    }
    jlongArray out = (*env)->NewLongArray(env, 4);
    if (out) (*env)->SetLongArrayRegion(env, out, 0, 4, v);
    return out;
}
