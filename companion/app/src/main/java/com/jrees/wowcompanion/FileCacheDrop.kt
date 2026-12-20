package com.jrees.wowcompanion

import android.content.Context
import android.os.SystemClock
import java.io.File
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.EnumSet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * OUR OWN FILES' CLEAN CACHE HANDED BACK (test build 1554, the user's pick 2026-12-02 "Drop our file cache", after the Retroid Pocket
 * Duo's Stormwind kills: 7.2 GB, Android 16, LOW_MEMORY kills during world loads with MemFree ~0.3 GB while MemAvailable was high -
 * the file cache is "available" but the kernel has to reclaim it while the GPU (KGSL) allocates in bursts, and that latency is what
 * trips the killer, DroidDeck's finding). No root, no system setting, no drop_caches, no permission: DS Forever opens ITS OWN large
 * files READ-ONLY and tells the kernel it does not need their cached pages (posix_fadvise POSIX_FADV_DONTNEED; NativeHeap.dropFileCache,
 * libdsf-heap.so: android.system.Os has no public posix_fadvise; without the library nothing happens). The kernel drops only clean pages no process has mapped: a library in use stays.
 * Unlike the page-out passes this needs no room in the swap (the Duo's zram was 5.5 - 5.7 of 6 GB full the whole session).
 *
 * WHICH FILES ([eligible]): under the Wine / Proton rootfs (files/imagefs, files/imagefs_shared: Wine, Proton, the container's
 * drive_c with DXVK's DLLs), the installed drivers and DXVK packages (files/contents), and the game folder's executable and DLLs
 * ([GAME_DEPTH] deep). Only executables and libraries (.so, .dll, .exe, ...), at least [MIN_FILE_BYTES], not written in the last
 * [RECENT_WRITE_MS] (a file open for writing - a log, the registry, DXVK's state cache - is never one of these kinds anyway). NEVER the
 * game's data archives (the CASC Data folder, data.NNN / .idx): the world streams its textures and models from them, so dropping
 * their cache mid-world turns into re-reads from storage (stutter and more I/O exactly at the world load); the kernel's own reclaim
 * already takes them first when it must. Never a symbolic link (not followed).
 *
 * WHEN ([why], MemWatch's 1 s sample, gated by Settings > Performance > Memory > Compress idle memory): the game up and MemFree (not
 * MemAvailable) under [freeBelowMb] (400 MB on the 8 GB class) in the world, or under twice that BEFORE THE WORLD (past the login:
 * character select and the Enter World load, which the add-ons cannot announce) and at a loading screen, or with Android's running-
 * critical / low-memory warning in the last 10 s. At least [EVERY_MS] apart; in the world doubling to [MAX_EVERY_MS] while a pass
 * drops under 1 MB. The walk runs on its own background thread with a [WALK_BUDGET_MS] / [FILE_BUDGET] budget, the roots taken in
 * turn so a cut-off walk starts elsewhere next time. One mem.log line a pass ([line]: "pageout (files, ...").
 */
object FileCacheDrop {
    const val EVERY_MS = 30_000L
    const val MAX_EVERY_MS = 240_000L
    const val WALK_BUDGET_MS = 2_000L
    const val FILE_BUDGET = 6_000
    const val MIN_FILE_BYTES = 64L * 1024
    const val RECENT_WRITE_MS = 120_000L
    const val GAME_DEPTH = 3
    const val ROOTFS_DEPTH = 14

    /**
     * MemFree under this (MB) in the world: a 1/18 of the RAM, 400 - 900 MB (400 on the 8 GB class, 625 on 12 GB, 850 on 16 GB).
     * The 8 GB kills in the reports came at 295 - 317 MB free: 400 is just above them (the kernel's reclaim is already busy there);
     * before the world and at loading screens twice that, since the world entry's burst takes several hundred MB in seconds
     */
    fun freeBelowMb(totalMb: Long): Long = (totalMb / 18).coerceIn(400L, 900L)

    enum class Moment { NONE, BEFORE_WORLD, LOADING, WORLD }

    /** why a pass is due now (its mem.log words), null = not: [freeKb] MemFree, [warnAgoMs] since Android's warning (-1 = none) (pure) */
    fun why(freeKb: Long, totalMb: Long, moment: Moment, warnAgoMs: Long): String? {
        if (moment == Moment.NONE || totalMb <= 0 || freeKb < 0) return null
        val below = freeBelowMb(totalMb)
        val f = MemWatch.mb(freeKb)
        return when {
            moment == Moment.BEFORE_WORLD && freeKb < below * 2 * 1024 -> "before the world, MemFree $f MB < ${below * 2}"
            moment == Moment.LOADING && freeKb < below * 2 * 1024 -> "loading screen, MemFree $f MB < ${below * 2}"
            freeKb < below * 1024 -> "MemFree $f MB < $below"
            warnAgoMs in 0..PageOut.WARN_MS && freeKb < below * 2 * 1024 -> "Android's warning, MemFree $f MB"
            else -> null
        }
    }

    /** at least [EVERY_MS] between passes; in the world ([proactive] false) the wait doubles up to [MAX_EVERY_MS] while a pass drops
     *  under 1 MB, and a useful one brings it back (pure, uptime ms) */
    /** Gap's back-off after passes that drop nothing (issue 56, 12-19) */
    const val ZERO_RUN = 2
    const val ZERO_BACKOFF_MS = 10 * 60_000L

    class Gap {
        var at = 0L; private set
        var every = EVERY_MS; private set
        /** passes in a row that dropped under 1 MB. Issue 56 (12-19): reports showed a pass every minute dropping 0 MB, the
         *  proactive and before-the-world triggers skipping the doubling; after [ZERO_RUN] such passes in a row EVERY trigger
         *  waits [ZERO_BACKOFF_MS], and a pass that drops 1 MB or more starts the count again */
        var zeros = 0; private set
        @Synchronized fun due(now: Long, proactive: Boolean): Boolean {
            if (at == 0L) return true
            val wait = if (zeros >= ZERO_RUN) maxOf(ZERO_BACKOFF_MS, every) else if (proactive) EVERY_MS else every
            return now - at >= wait
        }
        @Synchronized fun done(now: Long, droppedKb: Long) {
            every = if (droppedKb < 1024) minOf(every * 2, MAX_EVERY_MS) else EVERY_MS
            zeros = if (droppedKb < 1024) zeros + 1 else 0
            at = now
        }
    }

    private val LIB_EXT = setOf("so", "dll", "exe", "drv", "sys", "ocx", "acm", "cpl", "ax", "tlb", "node")
    /** the game folder's folders never walked: the data archives (CASC) and what the game writes */
    private val GAME_SKIP = setOf("data", "cache", "logs", "wtf", "interface", "screenshots", "errors", "fonts", "utils")
    /** the rootfs' folders never walked: scratch, the prefix's drive links */
    private val ROOTFS_SKIP = setOf("tmp", "proc", "dev", "sys", "dosdevices", ".cache", "logs")

    /** a library-like name: x.so, x.so.1.2, x.dll, x.exe, ... (pure) */
    fun libName(name: String): Boolean {
        val l = name.lowercase()
        if (".so." in l) return true
        val ext = l.substringAfterLast('.', "")
        return ext in LIB_EXT
    }

    /** a CASC data archive or index (pure): data.000, x.idx, x.index, shmem */
    fun cascName(name: String): Boolean {
        val l = name.lowercase()
        return Regex("data\\.\\d{3}").matches(l) || l.endsWith(".idx") || l.endsWith(".index") || l == "shmem"
    }

    /** a folder the walk enters ([game]: under the game folder) (pure) */
    fun enters(dirName: String, game: Boolean): Boolean {
        val l = dirName.lowercase()
        return if (game) l !in GAME_SKIP else l !in ROOTFS_SKIP
    }

    /** a file this pass drops the cache of (pure) */
    fun eligible(name: String, sizeBytes: Long, mtimeMs: Long, nowMs: Long, symlink: Boolean): Boolean =
        !symlink && sizeBytes >= MIN_FILE_BYTES && !cascName(name) && libName(name) && nowMs - mtimeMs >= RECENT_WRITE_MS

    /** "pageout (files, 2, loading screen, MemFree 350 MB < 800): dropped 120 MB cached in 64 of 812 files; MemFree 350 -> 470 MB;
     *  640 ms" (+ "; budget hit") (pure); [droppedKb] -1 = not counted (no library: the files' sizes say [sizeKb]) */
    fun line(n: Int, why: String, files: Int, withCache: Int, droppedKb: Long, sizeKb: Long, freeBeforeKb: Long, freeAfterKb: Long,
             ms: Long, cut: Boolean): String = buildString {
        fun m(kb: Long) = if (kb < 0) "?" else MemWatch.mb(kb).toString()
        append("pageout (files, ").append(n).append(", ").append(why).append("): ")
        if (droppedKb >= 0) append("dropped ").append(m(droppedKb)).append(" MB cached in ").append(withCache).append(" of ").append(files).append(" files")
        else append("dropped the cache of ").append(files).append(" files (").append(m(sizeKb)).append(" MB of files, not counted)")
        append("; MemFree ").append(m(freeBeforeKb)).append(" -> ").append(m(freeAfterKb)).append(" MB")
        append("; ").append(ms).append(" ms")
        if (cut) append("; budget hit")
    }

    // ---------------------------------------------------------------- on the device

    @Volatile private var filesDir: File? = null
    @Volatile private var gameRoot: File? = null
    private val running = AtomicBoolean(false)
    private val gap = Gap()
    @Volatile var passes = 0; private set
    @Volatile var droppedKb = 0L; private set
    private var rootTurn = 0
    private var runKey = 0L
    private var loadingSeen = false
    private val exec by lazy {
        Executors.newSingleThreadExecutor { r -> Thread(r, "dsf-filecache").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    }

    /** the roots, from the launch (PageOut.launchEnv); any thread */
    @JvmStatic fun init(ctx: Context) {
        filesDir = ctx.filesDir
        gameRoot = runCatching { GameFiles.gameRoot(ctx) }.getOrNull()
    }

    /** the roots: (folder, under the game folder) */
    private fun roots(): List<Pair<File, Boolean>> {
        val f = filesDir ?: return emptyList()
        return listOfNotNull(File(f, "imagefs") to false, File(f, "imagefs_shared") to false, File(f, "contents") to false,
            gameRoot?.let { it to true }).filter { it.first.isDirectory }
    }

    private fun moment(): Moment {
        if (!runCatching { LauncherHooks.gameUp() }.getOrDefault(false)) return Moment.NONE
        if (GameLife.worldNow) return if (GameLife.loadingNow) Moment.LOADING else Moment.WORLD
        val started = GameLife.startedAtMs
        val past = NativeLogin.pastLogin || (started > 0 && System.currentTimeMillis() - started >= GamePageOut.CHARSELECT_FALLBACK_MS)
        return if (past) Moment.BEFORE_WORLD else Moment.NONE
    }

    /** MemWatch's 1 s sample (PageOut.tick, with Compress idle memory on): a pass when one is due */
    internal fun tick(s: MemWatch.Lmk, warnAgoMs: Long) {
        if (running.get() || filesDir == null || !NativeHeap.available) return
        val started = GameLife.startedAtMs
        if (started != runKey) { runKey = started; loadingSeen = false }
        val m = moment()
        if (m != Moment.LOADING) loadingSeen = false
        val why = why(s.freeKb, DeviceTier.totalMb, m, warnAgoMs) ?: return
        val now = SystemClock.uptimeMillis()
        // the proactive moments, never backed off (only [EVERY_MS] apart): before the world (character select through the Enter World
        // load, a minute or two at most) and once per loading screen
        val proactive = m == Moment.BEFORE_WORLD || (m == Moment.LOADING && !loadingSeen)
        if (!gap.due(now, proactive)) return
        if (m == Moment.LOADING) loadingSeen = true
        val rs = roots()
        if (rs.isEmpty()) return
        val turn = rootTurn++
        val ordered = rs.indices.map { rs[(it + turn) % rs.size] }
        val freeBefore = s.freeKb
        if (!running.compareAndSet(false, true)) return
        gap.done(now, 1024)                     // the real amount once the pass is over
        runCatching {
            exec.execute {
                runCatching { pass(why, ordered, freeBefore) }
                running.set(false)
            }
        }.onFailure { running.set(false) }
    }

    private class Tally { var files = 0; var withCache = 0; var droppedKb = 0L; var counted = true; var sizeKb = 0L; var cut = false }

    private fun dropOne(f: Path, size: Long, t: Tally) {
        val r = NativeHeap.dropFileCacheNow(f.toString())
        if (r != null && r.size >= 4) {
            if (r[0] != 0L) return
            t.files++; t.sizeKb += size / 1024
            if (r[2] >= 0 && r[3] >= 0) {
                val d = (r[2] - r[3]).coerceAtLeast(0L) / 1024
                if (r[2] > 0) t.withCache++
                t.droppedKb += d
            } else t.counted = false
        }
        // no library: nothing (android.system.Os.posix_fadvise is not in the public SDK; libdsf-heap.so ships in every APK)
    }

    private fun pass(why: String, roots: List<Pair<File, Boolean>>, freeBeforeKb: Long) {
        val t0 = SystemClock.uptimeMillis()
        val t = Tally()
        var seen = 0
        val nowMs = System.currentTimeMillis()
        for ((root, game) in roots) {
            if (t.cut) break
            val rootPath = root.toPath()
            runCatching {
                Files.walkFileTree(rootPath, EnumSet.noneOf(FileVisitOption::class.java), if (game) GAME_DEPTH else ROOTFS_DEPTH,
                    object : SimpleFileVisitor<Path>() {
                        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (dir == rootPath) return FileVisitResult.CONTINUE
                            if (attrs.isSymbolicLink) return FileVisitResult.SKIP_SUBTREE
                            return if (enters(dir.fileName?.toString().orEmpty(), game)) FileVisitResult.CONTINUE else FileVisitResult.SKIP_SUBTREE
                        }
                        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (++seen > FILE_BUDGET || SystemClock.uptimeMillis() - t0 > WALK_BUDGET_MS) { t.cut = true; return FileVisitResult.TERMINATE }
                            if (!attrs.isRegularFile) return FileVisitResult.CONTINUE
                            val name = file.fileName?.toString().orEmpty()
                            if (eligible(name, attrs.size(), attrs.lastModifiedTime().toMillis(), nowMs, attrs.isSymbolicLink)) dropOne(file, attrs.size(), t)
                            return FileVisitResult.CONTINUE
                        }
                        override fun visitFileFailed(file: Path, exc: java.io.IOException): FileVisitResult = FileVisitResult.CONTINUE
                    })
            }
        }
        val ms = SystemClock.uptimeMillis() - t0
        val freeAfter = runCatching { MemWatch.lmkOf(File("/proc/meminfo").readLines().asSequence(), 0)?.freeKb }.getOrNull() ?: -1L
        val dropped = if (t.counted) t.droppedKb else -1L
        passes++; if (dropped > 0) droppedKb += dropped
        gap.done(SystemClock.uptimeMillis(), if (t.counted) t.droppedKb else t.sizeKb)
        val l = line(passes, why, t.files, t.withCache, dropped, t.sizeKb, freeBeforeKb, freeAfter, ms, t.cut)
        MemWatch.note(l)
        runCatching { DiagLog.event("memory", l.take(600)) }
    }

    /** the problem report's part: "; our files' cache: 3 drops, 210 MB" (pure) */
    fun reportPart(n: Int, kb: Long): String = if (n <= 0) "" else "; our files' cache: $n drops, ${MemWatch.mb(kb)} MB"
}
