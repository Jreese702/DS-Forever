package com.jrees.wowcompanion

import java.io.File

/**
 * DS FOREVER'S NATIVE HEAP HANDED BACK TO ANDROID (test build 1489, the user's pick 2026-11-18, #56): the allocator keeps pages that
 * were freed (CascLib's ~450 MB of index tables after an art run, a decoded picture's buffers) and Android counts them as ours. At each
 * memory relief (MemWatch.relieve: the game's start, its world entry, each loading screen, the art's let-go) [purgeLine] asks bionic to
 * return them (libdsf-heap.so, dsforever's ndkBuild: mallopt M_PURGE_ALL / M_PURGE) and says what the process's resident size did.
 * The 1.0.33 / 1.0.34 reports, game up: native 147 MB resident with 83 MB in use (median), the heap grown to 263 MB (p90 368).
 * Without the library (a build with no ndkBuild, the off-device tests) nothing happens and the line is empty.
 */
object NativeHeap {
    private val loaded: Boolean by lazy { runCatching { System.loadLibrary("dsf-heap"); true }.getOrDefault(false) }

    @JvmStatic private external fun purge(): Int
    /** 2026-11-23 (PageOut): DS Forever's own allocator regions into zram, at most [capKib]: the answer's 8 numbers (dsf_heap.c) */
    @JvmStatic private external fun pageOutSelf(capKib: Int): LongArray?
    /** PageOut: the Wine helper [pid]'s request (SIGURG with DS Forever's value); 0 = sent */
    @JvmStatic private external fun pageOutSignal(pid: Int): Int
    /** GamePageOut: the game client [pid]'s request (SIGURG with DS Forever's GAME value) to its thread [tid] only, never to the
     *  process (its main thread); 0 = sent, -3 = that thread is gone (ESRCH), else -errno */
    @JvmStatic private external fun pageOutSignalGame(pid: Int, tid: Int): Int
    /** 1554 FileCacheDrop: one of our own files' clean page cache dropped (read-only open, POSIX_FADV_DONTNEED): {rc (0 = done, else
     *  -errno), size, cached bytes before, after (-1 = not counted)} (dsf_heap.c) */
    @JvmStatic private external fun dropFileCache(path: String): LongArray?
    /** fix/log-trim A (LogTrim): the game's log's already-read part freed (fallocate PUNCH_HOLE | KEEP_SIZE on [from, from + len), the
     *  size kept): {rc (0 = done, else -errno), size, allocated bytes before, after} (dsf_heap.c) */
    @JvmStatic private external fun punchLog(path: String, from: Long, len: Long): LongArray?
    /** fix/log-trim A (LogTrim's fallback): the log emptied only if it is exactly [size] bytes now: {rc (0 = done, -EAGAIN = another
     *  size, else -errno), the size seen} (dsf_heap.c) */
    @JvmStatic private external fun truncateLog(path: String, size: Long): LongArray?

    /** the library is in the APK */
    val available: Boolean get() = loaded

    /** this process's resident size (/proc/self/statm, pages), bytes; -1 = not readable */
    internal fun rssBytes(statm: String?): Long =
        statm?.trim()?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull()?.let { it * 4096L } ?: -1L

    private fun rssNow(): Long = rssBytes(runCatching { File("/proc/self/statm").readText() }.getOrNull())

    /** "native purge: rss 812 -> 761 MB" (pure: the tests); [how] = the purge's answer (0 = not supported) */
    internal fun line(how: Int, before: Long, after: Long): String = when {
        how <= 0 -> "native purge: not supported"
        before < 0 || after < 0 -> "native purge: done"
        else -> "native purge: rss ${MemWatch.mbB(before)} -> ${MemWatch.mbB(after)} MB"
    }

    /** PageOut: our own idle native memory paged out (its thread), null = no library */
    fun pageOutSelfNow(capKib: Int): LongArray? = if (!loaded) null else runCatching { pageOutSelf(capKib) }.getOrNull()
    /** PageOut: the request to one helper, 0 = sent; without the library -1 */
    fun pageOutSignalNow(pid: Int): Int = if (!loaded) -1 else runCatching { pageOutSignal(pid) }.getOrDefault(-1)
    /** GamePageOut: the request to the game client's thread [tid], 0 = sent, -3 = the thread is gone; without the library -1 */
    fun pageOutSignalGameNow(pid: Int, tid: Int): Int = if (!loaded) -1 else runCatching { pageOutSignalGame(pid, tid) }.getOrDefault(-1)

    /** FileCacheDrop: [dropFileCache] for [path]; null without the library (the caller falls back to Os.posix_fadvise) */
    fun dropFileCacheNow(path: String): LongArray? = if (!loaded) null else runCatching { dropFileCache(path) }.getOrNull()

    /** LogTrim: [punchLog]; null without the library */
    fun punchLogNow(path: String, from: Long, len: Long): LongArray? = if (!loaded) null else runCatching { punchLog(path, from, len) }.getOrNull()
    /** LogTrim: [truncateLog]; null without the library */
    fun truncateLogNow(path: String, size: Long): LongArray? = if (!loaded) null else runCatching { truncateLog(path, size) }.getOrNull()

    /** the purge with its line for the relief's mem.log line, "" without the library; any thread (MemWatch's own) */
    fun purgeLine(): String {
        if (!loaded) return ""
        val before = rssNow()
        val how = runCatching { purge() }.getOrDefault(0)
        return line(how, before, rssNow())
    }
}
