package com.jrees.wowcompanion

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * WHERE DS FOREVER'S MEMORY GOES (the user 2026-11-08, after the 1.0.17 crash reports: every one an Android LOW_MEMORY kill of
 * DS Forever's own process at 1.0 - 1.3 GB while the game ran; the Thor's own snapshot in the world: 974 MB native, 146 MB graphics).
 * Every [EVERY_MS] one WCMEM line: the process's PSS by Android's own split (Java, native, graphics, code), the native heap the
 * allocator holds, each registered picture cache's bytes, and what is running (the art step, the game). Crash reports carry the
 * killed run's last lines (LogSieve keeps WCMEM), so a kill says what was big. Reads only; ~a few ms per line on its own thread.
 */
object MemWatch {
    private const val TAG = "WCMEM"
    // 2026-11-08 (the 8 GB test on test16: +550 MB native in under 30 s, then the kill): every 5 s, so a burst is seen while it happens
    private const val EVERY_MS = 5_000L
    private val sources = LinkedHashMap<String, () -> Long>()
    @Volatile private var thread: HandlerThread? = null

    /** a picture cache (or anything holding memory) reports its bytes under [name]; the last registration of a name wins */
    /** returns its removal (HostEnds: a host's view takes its own off at the host's end, only while it is still the one named) */
    @Synchronized fun source(name: String, bytes: () -> Long): () -> Unit { sources[name] = bytes; return { synchronized(this) { if (sources[name] === bytes) sources.remove(name) } } }

    /**
     * LIGHT 8'S COUNTING (LIGHT8_PLAN.md change 1; the 8 GB Thors only, DeviceTier.light8 read at every line): the caches no line
     * counted before (the climb maps, the per-zone terrain, roads and SafePath zone files, the loot pop's icons, the UI picture caches)
     * are on the line after the others, only while Light 8 is on; every other Thor's line is test build 1516's, byte for byte
     */
    private val sources8 = LinkedHashMap<String, () -> Long>()
    @Synchronized fun source8(name: String, bytes: () -> Long): () -> Unit { sources8[name] = bytes; return { synchronized(this) { if (sources8[name] === bytes) sources8.remove(name) } } }
    /** Light 8 only: [f] gives memory back for a trim level (and every relief), as [onTrim]; never called on another Thor */
    private val trimmers8 = LinkedHashMap<String, (Int) -> Long>()
    @Synchronized fun onTrim8(name: String, f: (Int) -> Long): () -> Unit { trimmers8[name] = f; return { synchronized(this) { if (trimmers8[name] === f) trimmers8.remove(name) } } }
    /** Light 8 now (the tests' seam) */
    @Volatile internal var light8Now: () -> Boolean = { DeviceTier.light8() }
    private fun light8(): Boolean = runCatching { light8Now() }.getOrDefault(false)
    /** the registered names (the tests): the plain ones, then Light 8's */
    @Synchronized internal fun names(): Pair<List<String>, List<String>> = sources.keys.toList() to sources8.keys.toList()
    @Synchronized internal fun trimNames(): Pair<List<String>, List<String>> = trimmers.keys.toList() to trimmers8.keys.toList()

    /**
     * The rest of the PSS split, then DS Forever's swap: ", stk 1, oth 40, sys 12; swp 128" (MB). Light 8's since 1517, on every Thor
     * since #56 (11-22: counting only, nothing else changes). java + native + gfx + code +
     * stk (stack) + oth (private-other) + sys (system) add up to the line's PSS - Android's PSS already holds the swapped-out pages'
     * share, inside sys. swp (summary.total-swap) is NOT one of the parts: the swapped-out size uncompressed (not a PSS share, not
     * zram's compressed size), partly inside sys already - after the ";" so it is never added in. Pure
     */
    fun light8Parts(stkMb: Long, othMb: Long, sysMb: Long, swpMb: Long): String = ", stk $stkMb, oth $othMb, sys $sysMb; swp $swpMb"
    /** Light 8: how old the game's memory sample is: ", game age 12 s" ("" = no sample yet). Pure */
    fun gameAge(sampleAtMs: Long?, nowMs: Long): String = if (sampleAtMs == null) "" else ", game age ${((nowMs - sampleAtMs).coerceAtLeast(0L)) / 1000} s"
    /** "light8 on" on the first line of the process (the report says it is on), null afterwards and off Light 8 */
    @Volatile private var light8Said = false
    @Synchronized internal fun light8Mark(on: Boolean): String? { if (!on || light8Said) return null; light8Said = true; return "light8 on" }
    @Synchronized internal fun light8MarkReset() { light8Said = false }

    /** what DS Forever shows now (the host's room), for the line */
    @Volatile var room: String = "-"

    /** #56 G1: the last launch's video memory cap ("vcap 3072", GameVideoMemory.short), on every line while the game is up */
    @Volatile var launchGfx: String = ""

    /**
     * ONE HEAP DUMP per app run, test builds only (the user's yes 2026-11-08): the first time the PSS passes [DUMP_AT_MB], DS Forever's
     * own Java heap (every Bitmap object with its size and who holds it; no game data) goes to /sdcard/WowCompanion/logs/heap-<time>.hprof
     * for the PC to read. It pauses the app a few seconds once.
     */
    private const val DUMP_AT_MB = 650L                              // test18: the 8 GB test killed it at ~750 MB: catch the ~560 MB baseline
    @Volatile private var dumped = false
    @Volatile var testBuild = false
    private fun maybeDump(pssMb: Long) {
        if (!testBuild || dumped || pssMb < DUMP_AT_MB) return
        dumped = true
        val stamp = java.text.SimpleDateFormat("MMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        val f = java.io.File("/sdcard/WowCompanion/logs/heap-$stamp.hprof")
        runCatching {
            f.parentFile?.mkdirs()
            Log.i(TAG, "heap dump at pss $pssMb MB -> ${f.path}")
            Debug.dumpHprofData(f.path)
            Log.i(TAG, "heap dump written (${f.length() / (1024 * 1024)} MB)")
        }.onFailure { Log.i(TAG, "heap dump failed: ${it.javaClass.simpleName}: ${it.message}") }
    }

    fun start(ctx: Context? = null) {
        if (thread != null) return
        val t = HandlerThread("WCMEM", android.os.Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }      // fix/app-contention: background priority (BgThreads), the game and our UI first
        thread = t
        val h = Handler(t.looper)
        handler = h
        am = runCatching { ctx?.applicationContext?.getSystemService(android.app.ActivityManager::class.java) }.getOrNull()
        val tick = object : Runnable {
            override fun run() {
                val pss0 = lastPssMb; val native0 = lastNativeMb
                runCatching { val l = line(); Log.i(TAG, l); keep(l) }
                // issue 56 (12-19): a jump of our own memory between two lines walks the owners at once (593: native 907 MB, nobody named)
                runCatching {
                    val now = SystemClock.uptimeMillis()
                    spikeWhy(pss0, lastPssMb, native0, lastNativeMb, spikeAt, now)?.let { spikeAt = now; ownersLine("$it, room $room") }
                }
                runCatching { gameMemSample() }                           // fix/duo-vmem-budget: mem.txt in the game folder (test builds)
                runCatching { stampExit() }
                runCatching { maybeDump(lastPssMb) }
                runCatching { timedTick(h) }                              // #56: the long session's own relief
                // #56 (11-23): DS Forever's memory by owner, every 5 minutes (the first at the watch's first line)
                runCatching { if (ownersAt == 0L || SystemClock.uptimeMillis() - ownersAt >= OWNERS_EVERY_MS) ownersLine("") }
                h.postDelayed(this, EVERY_MS)
            }
        }
        h.postDelayed(tick, 5_000L)
        // 1.0.28 (the 1.0.25 / 1.0.26 low-memory reports #159 - #193): every second the device's free memory (the low between two lines:
        // #193's last line, 5 s before the kill, said 4.8 GB free) and the main thread's beat (the ANRs #177 #191: what blocked it)
        val main = Handler(Looper.getMainLooper())
        val fast = object : Runnable {
            override fun run() {
                runCatching { sampleFree() }
                h.postDelayed(this, FAST_MS)
            }
        }
        h.postDelayed(fast, FAST_MS)
        // issue #230 (1.0.28): the beat shared this thread with the line's own work (Debug.getMemoryInfo, the game's /proc walk, the
        // FUSE write), so a slow line could hide a stall. Now its own thread, every [BEAT_MS]; the stall line is written by this one
        val b = Handler(HandlerThread("WCBEAT", android.os.Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }.looper)
        val beatTick = object : Runnable {
            override fun run() {
                runCatching { checkStall(main, h) }
                b.postDelayed(this, BEAT_MS)
            }
        }
        b.postDelayed(beatTick, BEAT_MS)
        TouchLag.beatAge = { if (beat == 0L) -1L else SystemClock.uptimeMillis() - beat }
        ctx?.applicationContext?.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) { trimmed(level) }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() { trimmed(LOW_MEMORY) }
        })
    }
    @Volatile private var handler: Handler? = null

    // ---------------------------------------------------------------- 1.0.28: the kills' missing facts (issues #159 - #193, #125, #177 #191)
    private const val FAST_MS = 1_000L

    /** the lowest MemAvailable (KB) since the last line, -1 = none read yet */
    @Volatile private var lowKb = -1L
    private val SPACES = Regex("\\s+")
    private fun sampleFree() {
        val s = java.io.File("/proc/meminfo").useLines { lmkOf(it, SystemClock.uptimeMillis() / 1000) } ?: return
        // issue 56 (the user's pick 2026-12-16, "More kill logging"): who we are to the killer this second, and the GPU's last total
        val w = runCatching { whoNow() }.getOrNull()
        s.who = w; s.gpuMb = gpuLast?.let { mbB(it) } ?: -1L
        if (w != null) whoLast = w
        stNowKb = s.swapTotalKb
        lowKb = lowest(lowKb, s.availKb)
        handler?.let { h -> runCatching { PageOut.tick(s, h) } }      // 2026-11-23: idle memory into zram when short (PageOut)
        // #56 (11-23): the killer's own numbers, the last [RING] seconds, and their lows since the last line
        val ringNow = synchronized(ring) { ring.addLast(s); while (ring.size > RING) ring.removeFirst(); ring.toList() }
        frLowKb = lowest(frLowKb, s.freeKb); fcLowKb = lowest(fcLowKb, s.fileKb); sfLowKb = lowest(sfLowKb, s.swapFreeKb); shNowKb = s.shmemKb
        // ... and the exit record's stamp from here, every second (a kill came 1 - 2 s after the last 5 s line; a trim never stamped)
        val head = summaryHead
        if (head.isNotEmpty()) { summaryNow = ringStamp(head, summaryHeadUpS, ringNow); runCatching { stampExit() } }
    }
    /** the low-water mark: [kb] when none yet ([was] < 0) or lower */
    fun lowest(was: Long, kb: Long): Long = if (was < 0 || kb < was) kb else was

    // ---------------------------------------------------------------- #56 (11-23): the numbers Android's low-memory killer reads
    /**
     * ONE SECOND OF THE DEVICE'S MEMORY AS THE KILLER SEES IT (#56, 11-23: the first 1.0.38 kill came with 2615 MB available a second
     * before it, so the kill acted on something no line recorded). Android's killer (lmkd) weighs free pages, the file cache, free
     * swap and the kernel's pressure; [lmkOf] reads the first three (and shared memory) from the /proc/meminfo the 1 s sampler already
     * read - no new file, no new read. The kernel's pressure stays at the trims and reliefs only ([psiNow]: a denial is logged even
     * when its read works). kB. [upS] = uptime seconds.
     */
    class Lmk(val upS: Long, val availKb: Long, val freeKb: Long, val fileKb: Long, val shmemKb: Long, val swapFreeKb: Long,
              val swapTotalKb: Long = -1L) {
        /** issue 56: who DS Forever is to the killer this second ([Who]), null = not read */
        @Volatile var who: Who? = null
        /** issue 56: the GPU driver's total (MB) as last read ([gpuBytes]), -1 = none */
        @Volatile var gpuMb: Long = -1L
    }
    /** the last [RING] seconds of [Lmk] samples, oldest first */
    const val RING = 10
    private val ring = ArrayDeque<Lmk>()
    @Volatile private var frLowKb = -1L
    @Volatile private var fcLowKb = -1L
    @Volatile private var sfLowKb = -1L
    @Volatile private var shNowKb = -1L
    @Volatile private var stNowKb = -1L

    /** /proc/meminfo's lines -> one [Lmk] (the file cache = Active(file) + Inactive(file)); null = no MemAvailable. Pure (the tests) */
    fun lmkOf(lines: Sequence<String>, upS: Long): Lmk? {
        val want = LMK_KEYS
        val v = HashMap<String, Long>()
        for (l in lines) {
            val k = l.substringBefore(':', "")
            if (k !in want) continue
            l.substringAfter(':').trim().split(SPACES).firstOrNull()?.toLongOrNull()?.let { v[k] = it }
            if (v.size == want.size) break
        }
        val avail = v["MemAvailable"] ?: return null
        val file = if (v["Active(file)"] == null && v["Inactive(file)"] == null) -1L else (v["Active(file)"] ?: 0L) + (v["Inactive(file)"] ?: 0L)
        return Lmk(upS, avail, v["MemFree"] ?: -1L, file, v["Shmem"] ?: -1L, v["SwapFree"] ?: -1L, v["SwapTotal"] ?: -1L)
    }
    private val LMK_KEYS = setOf("MemAvailable", "MemFree", "Active(file)", "Inactive(file)", "Shmem", "SwapTotal", "SwapFree")

    /** the 5 s line's part: the lows since the last line (free, file cache, free swap) and shared memory now, MB:
     *  "lmk fr 310 fc 1800 sh 120 sf 3100"; issue 56 (12-16): the swap's size after the free swap when known ([stKb]):
     *  "... sf 3100/8192"; "" = no sample yet. Pure */
    fun lmkPart(frLowKb: Long, fcLowKb: Long, shKb: Long, sfLowKb: Long, stKb: Long = -1L): String {
        if (frLowKb < 0) return ""
        fun m(kb: Long) = if (kb < 0) "?" else mb(kb).toString()
        return "lmk fr ${m(frLowKb)} fc ${m(fcLowKb)} sh ${m(shKb)} sf ${m(sfLowKb)}" + (if (stKb >= 0) "/${m(stKb)}" else "")
    }

    // ---------------------------------------------------------------- issue 56 (12-16): why Android picks us
    /**
     * WHO DS FOREVER IS TO THE KILLER, EVERY SECOND (issue 56, the user's pick 2026-12-16 "More kill logging (Recommended)": "Log our
     * process's kill priority, focus, swap size, GPU memory every second and the kernel's stall counters, so the next reports settle
     * why Android picks us"). The 12 GB Thors' lmkd records killed DS Forever at adj 50 while only adj 0 survived the vendor ratchet.
     * Each 1 s sample: our own /proc/self/oom_score_adj ([adj]), Android's view of us (ActivityManager.getMyMemoryState: [importance],
     * [reason] = importanceReasonCode, [trim] = lastTrimLevel; not its lru: AOSP never fills it in) and which of our windows has Android's focus ([focus]:
     * WinFocus.letters). Into the exit stamp every second ([whoStamp]) and the 5 s line ([whoPart]). Reads only; one failed read of
     * either source and it is not read again this process (one logcat line says so). 12-21: and since when the top is lost ([lost]:
     * [lostWord], "" = it is not), so the next start can say how long before the close ([topBefore]).
     */
    class Who(val adj: Int, val importance: Int, val reason: Int, val trim: Int, val focus: String, val lost: String = "")
    const val ADJ_UNKNOWN = Int.MIN_VALUE
    @Volatile private var whoLast: Who? = null
    @Volatile private var adjMax = ADJ_UNKNOWN
    @Volatile internal var adjDead = false
    @Volatile internal var impDead = false
    private val procInfo by lazy { android.app.ActivityManager.RunningAppProcessInfo() }
    /** the tests' seam: our oom_score_adj file's text. 12-21: one small read ([java.io.File.readText] makes ~25 KB of buffers each time) -
     *  the keep-top watch (DsForeverScreen) asks four times a second, on every Thor now */
    internal var adjRead: () -> String? = {
        java.io.FileInputStream("/proc/self/oom_score_adj").use { f -> val b = ByteArray(16); val n = f.read(b); if (n > 0) String(b, 0, n) else null }
    }
    /** since when the rank reads above Android's front one (elapsed ms), 0 = it does not */
    @Volatile private var rankUpAt = 0L
    /** a rank just read, by the 1 s sample or the keep-top watch: the highest since the last line, and since when it is up */
    private fun rankSeen(adj: Int) {
        if (adj == ADJ_UNKNOWN) return
        if (adjMax == ADJ_UNKNOWN || adj > adjMax) adjMax = adj
        if (adj <= 0) rankUpAt = 0L else if (rankUpAt == 0L) rankUpAt = SystemClock.elapsedRealtime()
    }
    /** the wall clock's second of the minute, to the tenth: "28.4" (pure) */
    fun secondOf(epochMs: Long): String { val t = (epochMs / 100L) % 600L; return "${t / 10}.${t % 10}" }
    /** [secondOf] now: the keep-top lines' own time (mem.log stamps a line when it is written, to the second) */
    fun clock(): String = secondOf(System.currentTimeMillis())
    /** a top (or rank) lost [agoMs] before [nowMs] (epoch): the second it went, "28.4"; from a minute on its age, "12m" (pure) */
    fun lostWord(nowMs: Long, agoMs: Long): String = if (agoMs >= 60_000L) "${agoMs / 60_000L}m" else secondOf(nowMs - agoMs)
    /** [lostWord] now: the game's activity is not Android's top one ([WinFocus.topLostAt]), or the rank is up without a word of it */
    private fun lostNow(): String {
        val at = WinFocus.topLostAt.let { if (it > 0L) it else rankUpAt }
        return if (at <= 0L) "" else lostWord(System.currentTimeMillis(), (SystemClock.elapsedRealtime() - at).coerceAtLeast(0L))
    }
    /**
     * THE EXIT STAMP AT THE LOSS ITSELF (issue 56, 12-21): the keep-top watch heard the top go or read another rank ([adj]). On the Duo
     * the close came 0.3 s after a loss, and the 1 s stamp then still said "in front". The newest second's memory numbers with the rank
     * and the lost top of now; a call into Android, once per change (the watch's thread)
     */
    fun stampRank(adj: Int?) {
        val head = summaryHead
        val a = adj ?: ADJ_UNKNOWN
        rankSeen(a)
        if (head.isEmpty()) return
        val now = synchronized(ring) {
            val s = ring.lastOrNull() ?: return
            s.who = Who(a, s.who?.importance ?: -1, s.who?.reason ?: -1, s.who?.trim ?: -1, WinFocus.letters(), lostNow())
            ring.toList()
        }
        summaryNow = ringStamp(head, summaryHeadUpS, now)
        runCatching { stampExit() }
    }

    /** this second's [Who] (this watch's thread), null = neither source readable */
    private fun whoNow(): Who? {
        var adj = ADJ_UNKNOWN
        if (!adjDead) {
            val t = runCatching { adjRead() }
            adj = t.getOrNull()?.trim()?.toIntOrNull() ?: ADJ_UNKNOWN
            if (adj == ADJ_UNKNOWN) { adjDead = true; Log.i(TAG, "kill logging: /proc/self/oom_score_adj unreadable (${t.exceptionOrNull()?.javaClass?.simpleName ?: "no number"}); not read again") }
        }
        var imp = -1; var rc = -1; var trim = -1
        if (!impDead) runCatching {
            val i = procInfo
            android.app.ActivityManager.getMyMemoryState(i)
            imp = i.importance; rc = i.importanceReasonCode; trim = i.lastTrimLevel
        }.onFailure { impDead = true; Log.i(TAG, "kill logging: getMyMemoryState failed (${it.javaClass.simpleName}); not asked again") }
        if (adj == ADJ_UNKNOWN && imp < 0) return null
        rankSeen(adj)                                             // before [lostNow], which reads it
        return Who(adj, imp, rc, trim, runCatching { WinFocus.letters() }.getOrDefault("?"), runCatching { lostNow() }.getOrDefault(""))
    }

    /** the exit stamp's per-second part (pure): " a50 i125 fwr g880" - adj, importance, the focus letters, the GPU total (MB); each
     *  left out when unknown; "" = nothing known. 12-21: while the top is lost " a50 l28.4 i100 fw g880" ([Who.lost]). The importance's
     *  reason code only in the 5 s line ([whoPart]): the stamp's 128 bytes */
    fun whoStamp(w: Who?, gpuMb: Long): String = whoWords(w, gpuMb).joinToString("")
    /** [whoStamp]'s parts, each with its leading space, in the order the stamp drops them from the end (pure) */
    private fun whoWords(w: Who?, gpuMb: Long): List<String> = buildList {
        if (w != null) {
            if (w.adj != ADJ_UNKNOWN) add(" a${w.adj}")
            if (w.lost.isNotEmpty()) add(" l${w.lost}")
            if (w.importance >= 0) add(" i${w.importance}")
            add(" f${w.focus}")
        }
        if (gpuMb >= 0) add(" g$gpuMb")
    }

    /** the 5 s line's part (pure): "who adj 50 max 200 imp 125 rc 0 trim 0 fo wr" - the newest second, [adjMax] the highest
     *  adj since the last line (left out when it is the newest's); 12-21: "... fo w lost 28.4" while the top is lost; "" = none read */
    fun whoPart(w: Who?, adjMax: Int): String {
        if (w == null) return ""
        val sb = StringBuilder("who adj ")
        sb.append(if (w.adj == ADJ_UNKNOWN) "?" else w.adj.toString())
        if (adjMax != ADJ_UNKNOWN && adjMax != w.adj) sb.append(" max ").append(adjMax)
        if (w.importance >= 0) sb.append(" imp ").append(w.importance).append(" rc ").append(w.reason).append(" trim ").append(w.trim)
        sb.append(" fo ").append(w.focus)
        if (w.lost.isNotEmpty()) sb.append(" lost ").append(w.lost)
        return sb.toString()
    }

    /**
     * THE KERNEL'S RECLAIM COUNTERS (issue 56, 12-16): /proc/vmstat's direct reclaim stalls (allocstall*, summed), direct scans
     * (pgscan_direct*, not the throttle count), anonymous refaults (workingset_refault_anon; the older kernels' workingset_refault
     * when there is none: "rf"), swap-ins and -outs (pswpin / pswpout, pages) and compaction stalls (compact_stall), read at each 5 s
     * line: their rise ([vmPart]): "vm as 0 pd 3400 rfa 120 pi 30 po 400 cs 2". One failed read and never again
     * this process (one logcat line). [vmOf] -> [VM_N] values, -1 = not in this kernel's file.
     * Issue 56 (12-18, the owner's "Better kill logging"): and the reads a world load stalls on - file refaults
     * (workingset_refault_file, "rff", only beside the anon split), major faults (pgmajfault, "mj") - and kswapd's own scans and
     * steals (pgscan_kswapd* / pgsteal_kswapd*, summed: "ks" / "kt"): "vm as 0 pd 3400 rfa 120 rff 900 mj 40 pi 30 po 400 cs 2 ks 9000
     * kt 8000". 1.0.60's kill line showed no direct reclaim and almost no swap in the last 5 s; these say whether file reads did it.
     * Issue 56 (12-21): the rise over about [VM_WINDOW_MS], not since the last line, and the line says how long that was: "vm 10 s as 0
     * pd ...". Every warning of Android's writes a line, so right before a close the rise covered a second or less: ten kills read as "no
     * reclaim at all", and the six with 2 s or more held 10,000-279,000 scanned pages. One read a line, as before.
     */
    const val VM_AS = 0; const val VM_PD = 1; const val VM_RFA = 2; const val VM_PI = 3; const val VM_PO = 4; const val VM_CS = 5; const val VM_RF = 6
    const val VM_RFF = 7; const val VM_MJ = 8; const val VM_KS = 9; const val VM_KT = 10
    const val VM_N = 11
    /** /proc/vmstat's lines -> the counters ([VM_AS] ...), null = none of them there (pure) */
    fun vmOf(lines: Sequence<String>): LongArray? {
        val v = LongArray(VM_N) { -1L }
        var any = false
        for (l in lines) {
            val sp = l.indexOf(' ')
            if (sp <= 0) continue
            val k = l.substring(0, sp)
            val i = when {
                k.startsWith("allocstall") -> VM_AS
                k.startsWith("pgscan_direct") && k != "pgscan_direct_throttle" -> VM_PD
                k == "workingset_refault_anon" -> VM_RFA
                k == "workingset_refault" -> VM_RF
                k == "pswpin" -> VM_PI
                k == "pswpout" -> VM_PO
                k == "compact_stall" -> VM_CS
                k == "workingset_refault_file" -> VM_RFF
                k == "pgmajfault" -> VM_MJ
                k.startsWith("pgscan_kswapd") -> VM_KS
                k.startsWith("pgsteal_kswapd") -> VM_KT
                else -> continue
            }
            val n = l.substring(sp + 1).trim().toLongOrNull() ?: continue
            v[i] = (if (v[i] < 0) 0L else v[i]) + n
            any = true
        }
        return if (any) v else null
    }
    /** the counters' rise from [prev] to [now], [overMs] apart (pure): "vm 10 s as 0 pd 3400 rfa 120 rff 900 mj 40 pi 30 po 400 cs 2 ks 9000
     *  kt 8000" ("?" = not in the file or gone backwards; "rff" only beside "rfa": the older kernels' "rf" counts both); "" = no earlier read */
    fun vmPart(prev: LongArray?, now: LongArray?, overMs: Long): String {
        if (prev == null || now == null) return ""
        fun d(i: Int) = if (prev[i] < 0 || now[i] < 0 || now[i] < prev[i]) "?" else (now[i] - prev[i]).toString()
        val rf = if (now[VM_RFA] >= 0) "rfa ${d(VM_RFA)} rff ${d(VM_RFF)}" else "rf ${d(VM_RF)}"
        return "vm ${((overMs + 500L) / 1000L).coerceAtLeast(1L)} s as ${d(VM_AS)} pd ${d(VM_PD)} $rf mj ${d(VM_MJ)} pi ${d(VM_PI)} po ${d(VM_PO)} cs ${d(VM_CS)} ks ${d(VM_KS)} kt ${d(VM_KT)}"
    }
    @Volatile internal var vmDead = false
    /** the window the counters' rise covers, about */
    const val VM_WINDOW_MS = 10_000L
    /** the counters as earlier lines read them, each with its uptime (ms), oldest first ([vmKeep]) */
    private val vmReads = ArrayDeque<Pair<Long, LongArray>>()
    /** the read to count from at [now]: the one whose age is nearest [VM_WINDOW_MS]; null = no earlier read (pure) */
    fun vmFrom(reads: List<Pair<Long, LongArray>>, now: Long): Pair<Long, LongArray>? = reads.minByOrNull { kotlin.math.abs(now - it.first - VM_WINDOW_MS) }
    /** [read] added: at most one a second (a burst of warnings), and nothing older than one read past the window (pure on [reads]) */
    fun vmKeep(reads: ArrayDeque<Pair<Long, LongArray>>, read: Pair<Long, LongArray>) {
        if (reads.isNotEmpty() && read.first - reads.last().first < 1_000L) return
        reads.addLast(read)
        while (reads.size > 2 && read.first - reads[1].first >= VM_WINDOW_MS) reads.removeFirst()
    }
    /** the 5 s line's [vmPart] (this watch's thread): the counters now against those of about [VM_WINDOW_MS] ago */
    private fun vmNow(): String {
        if (vmDead) return ""
        val r = runCatching { java.io.File("/proc/vmstat").useLines { vmOf(it) } }
        val now = r.getOrNull()
        if (now == null) {
            vmDead = true
            Log.i(TAG, "kill logging: /proc/vmstat unreadable (${r.exceptionOrNull()?.javaClass?.simpleName ?: "no counters"}); not read again")
            return ""
        }
        val at = SystemClock.uptimeMillis()
        val from = vmFrom(vmReads, at)
        val part = vmPart(from?.second, now, if (from == null) 0L else at - from.first)
        vmKeep(vmReads, at to now)
        return part
    }

    /**
     * THE EXIT STAMP WITH THE LAST SECONDS (#56, 11-23), at most [SUMMARY_MAX] bytes: [head] (the 5 s line's [stateSummary], no free /
     * low / caches: the mem.log lines carry those), then the newest second's killer numbers "| +3 fr 310 fc 1800 sh 120 sf 3100" (+3 =
     * seconds after the head's line) and who we are to the killer then ([whoStamp]), then MemAvailable newest first, one a second, as
     * many as fit: "| av 2615 2610 2577 ...". The 12-16 review: the newest MemAvailable is kept ahead of the who part - its parts are
     * dropped from the end (the GPU first) until one av value fits. [ring] oldest first; empty = the head alone. Pure (the tests).
     */
    fun ringStamp(head: String, headUpS: Long, ring: List<Lmk>): String {
        val last = ring.lastOrNull() ?: return head.take(SUMMARY_MAX)
        fun m(kb: Long) = if (kb < 0) "?" else mb(kb).toString()
        val base = "$head | +${(last.upS - headUpS).coerceAtLeast(0L)} fr ${m(last.freeKb)} fc ${m(last.fileKb)} sh ${m(last.shmemKb)} sf ${m(last.swapFreeKb)}"
        val firstAv = " | av " + m(last.availKb)
        if (base.length + firstAv.length > SUMMARY_MAX) return base.take(SUMMARY_MAX).substringBeforeLast(' ')
        // issue 56 (12-16): who we are to the killer this second, as much of it as leaves room for the newest av
        val who = whoWords(last.who, last.gpuMb).toMutableList()
        while (who.isNotEmpty() && base.length + who.sumOf { it.length } + firstAv.length > SUMMARY_MAX) who.removeAt(who.size - 1)
        val out = StringBuilder(base)
        who.forEach { out.append(it) }
        out.append(firstAv)
        for (s in ring.asReversed().drop(1)) {
            val add = " " + m(s.availKb)
            if (out.length + add.length > SUMMARY_MAX) break
            out.append(add)
        }
        return out.toString()
    }

    // ---------------------------------------------------------------- #56 (11-23): DS Forever's memory by owner
    /**
     * WHO HOLDS DS FOREVER'S MEMORY (#56, 11-23: the only split was Android's java / native / graphics, and a 16 GB Thor's PSS grows
     * ~1.5 MB a minute in native and graphics memory nothing counts): every [OWNERS_EVERY_MS] and at each relief, DS Forever's OWN
     * memory map (/proc/self/smaps, never the game's) summed by owner - the allocator (scudo), the GPU driver (kgsl), dmabuf, the Java
     * heap's spaces, each library and file by name - the top [OWNERS_TOP] in mem.log:
     * "owners (pss+swap MB): scudo 180, kgsl 140, anon 60, dalvik-main 50, dmabuf 20, libfoo.so 12; rest 40; 3456 maps in 38 ms".
     */
    const val OWNERS_EVERY_MS = 5 * 60_000L
    const val OWNERS_TOP = 6
    @Volatile private var ownersAt = 0L

    /** a mapping's name -> its owner (pure): anonymous names by their kind, devices by driver, files by their own name only */
    fun ownerName(raw: String): String {
        val n = raw.trim()
        return when {
            n.isEmpty() -> "anon"
            n.startsWith("[anon:") -> {
                val inner = n.removePrefix("[anon:").removeSuffix("]").trim()
                if (inner.startsWith("dalvik-")) {
                    val rest = inner.removePrefix("dalvik-")
                    if (rest.startsWith("/")) "dalvik-art" else "dalvik-" + rest.split(' ', ':', '(').first()
                } else inner.split(':', ' ', '(').first().ifEmpty { "anon" }
            }
            n.startsWith("[") -> n.removePrefix("[").substringBefore(']').substringBefore(':').ifEmpty { "anon" }
            n.startsWith("/dev/kgsl") -> "kgsl"
            n.startsWith("/dmabuf") || n.startsWith("dmabuf") -> "dmabuf"
            n.startsWith("/dev/ashmem") -> "ashmem"
            n.startsWith("/memfd:") -> "memfd:" + n.removePrefix("/memfd:").substringBefore(' ').substringBefore('/').take(24)
            else -> {
                // review 11-23: a file keeps its own name only when it is code or a font (libraries, the APK, the runtime's images);
                // any other file is its kind alone ("*.dat"), so no data file's name (a character's store, say) can reach a line
                val f = n.substringBefore(" (deleted)").substringAfterLast('/')
                val ext = f.substringAfterLast('.', "").lowercase()
                when {
                    f.isEmpty() -> "file"
                    ext in CODE_EXTS && f.length <= 40 && f.all { it.isLetterOrDigit() || it in "._+-" } -> f
                    ext.length in 1..5 && ext.all { it.isLetterOrDigit() } -> "*.$ext"
                    else -> "file"
                }
            }
        }
    }
    /** the file kinds whose own name an owners line keeps ([ownerName]) */
    private val CODE_EXTS = setOf("so", "apk", "jar", "dex", "odex", "vdex", "oat", "art", "ttf", "otf", "ttc")

    /** /proc/self/smaps' lines -> "owners (pss+swap MB): a 180, b 140, ...; rest 40; 3456 maps" (the top [top] of at least 1 MB);
     *  "" = no mapping read. Pure (the tests) */
    fun owners(lines: Sequence<String>, top: Int = OWNERS_TOP): String {
        val head = Regex("^[0-9a-f]+-[0-9a-f]+ ")
        val kb = HashMap<String, Long>()
        var cur: String? = null
        var maps = 0
        for (l in lines) {
            if (head.containsMatchIn(l)) {
                // "start-end perms offset dev inode   name": the name is everything after the 5th field (may hold spaces)
                val f = l.split(SPACES, limit = 6)
                cur = ownerName(f.getOrNull(5).orEmpty()); maps++
                continue
            }
            val c = cur ?: continue
            if (l.startsWith("Pss:") || l.startsWith("SwapPss:")) {
                val v = l.substringAfter(':').trim().split(SPACES).firstOrNull()?.toLongOrNull() ?: continue
                kb[c] = (kb[c] ?: 0L) + v
            }
        }
        if (maps == 0) return ""
        val sorted = kb.entries.sortedByDescending { it.value }
        val shown = sorted.take(top).filter { it.value >= 1024 }
        val rest = sorted.drop(shown.size).sumOf { it.value }
        return "owners (pss+swap MB): " + shown.joinToString(", ") { "${it.key} ${mb(it.value)}" } + "; rest ${mb(rest)}; $maps maps"
    }

    /** this process's owners now (this watch's thread), the read timed: "" = unreadable */
    private fun ownersNow(): String {
        val t0 = SystemClock.uptimeMillis()
        val o = runCatching { java.io.File("/proc/self/smaps").useLines { owners(it) } }.getOrDefault("")
        return if (o.isEmpty()) "" else "$o in ${SystemClock.uptimeMillis() - t0} ms"
    }
    private fun ownersLine(why: String) {
        ownersAt = SystemClock.uptimeMillis()
        val o = ownersNow()
        if (o.isEmpty()) return
        val l = if (why.isEmpty()) o else "$o ($why)"
        Log.i(TAG, l); keep(l)
    }
    /** an owners line ([owners]) */
    fun isOwners(l: String): Boolean = l.startsWith("owners (")

    /**
     * A JUMP OF OUR OWN MEMORY WALKS THE OWNERS AT ONCE (issue 56, the owner's pick 12-19 "Logging: 56 + 722"; 593, a 16 GB Thor 13
     * minutes into the world: DS Forever's pss 1085 MB with native 907 MB at the kill, the owners walk 106 s before it had the allocator
     * at 188 MB - about 700 MB in under 2 minutes, and no line named who). When the pss or the native heap grew by [SPIKE_MB] or more
     * since the last 5 s line, the owners line ([ownersLine]) runs right after this line, "(spike: native 210 -> 907 MB, room map)", at
     * most once per [SPIKE_EVERY_MS] (the walk reads our own memory map). In the world the split is read every 30 s (memInfoDue), so
     * there the jump shows at the next fresh split. [prevPss] / [prevNative] <= 0 = no earlier line (the first line never says one).
     * Pure (the tests): the words, null = no spike or too soon.
     */
    const val SPIKE_MB = 250L
    const val SPIKE_EVERY_MS = 60_000L
    @Volatile private var spikeAt = 0L
    @Volatile private var lastNativeMb = -1L
    fun spikeWhy(prevPss: Long, pss: Long, prevNative: Long, native: Long, lastAt: Long, now: Long): String? {
        if (lastAt > 0L && now - lastAt < SPIKE_EVERY_MS) return null
        val parts = buildList {
            if (prevPss > 0 && pss - prevPss >= SPIKE_MB) add("pss $prevPss -> $pss MB")
            if (prevNative > 0 && native - prevNative >= SPIKE_MB) add("native $prevNative -> $native MB")
        }
        return if (parts.isEmpty()) null else "spike: " + parts.joinToString(", ")
    }

    /**
     * THE SYSTEM'S OWN WARNINGS (onTrimMemory): logged at once with the level, and handed to what registered a trim ([onTrim]: the Map
     * room's pictures while it is not on screen). Whether Android warns DS Forever before its low-memory kills at all is what the next
     * reports say ("trim ... ago" on every line after one).
     */
    const val LOW_MEMORY = 1000
    private val trimmers = LinkedHashMap<String, (Int) -> Long>()
    /** [f] gives memory back for a trim level and says how many bytes it let go; the last registration of a name wins */
    @Synchronized fun onTrim(name: String, f: (Int) -> Long): () -> Unit { trimmers[name] = f; return { synchronized(this) { if (trimmers[name] === f) trimmers.remove(name) } } }
    /** a cache of something not on screen lets go at Android's running-low or worse (and at every background level) */
    fun hiddenLetsGo(level: Int, shown: Boolean): Boolean = !shown && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
    @Volatile private var trimLevel = -1
    @Volatile private var trimAt = 0L
    /** a trim from Android (the main thread): handed on, then (this watch's thread) logged with the pressure, kept, a collection at
     *  running-low or worse ([collects]) and a line at once */
    fun trimmed(level: Int) {
        trimLevel = level; trimAt = SystemClock.uptimeMillis()
        warned(level)
        runCatching { PageOut.warned(level) }
        val freed = letGo(level)
        val h = handler
        if (h == null) { Log.i(TAG, trimLine("trim from Android: ${trimName(level)}", freed, "", "")); return }
        h.post {
            runCatching {
                val psi = psiNow()
                val gc = if (collects(level)) collect() else ""
                val t = trimLine("trim from Android: ${trimName(level)}", freed, gc, psi)
                Log.i(TAG, t); keep(t)
            }
            runCatching { val l = line(); Log.i(TAG, l); keep(l) }
        }
    }

    /**
     * ANDROID'S MEMORY WARNINGS WHILE DS FOREVER RUNS (the user's pick, 2026-11-16: the world map beside the game on the Thor Max, "keep
     * the memory relief"; PlayGate.besideNow): running-low, running-critical or onLowMemory - not the hidden / background levels, which
     * say where DS Forever's screen is, not how short the device is. [pressureAt] = the last one (epoch ms), 0 = none.
     */
    fun pressure(level: Int): Boolean = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level == LOW_MEMORY
    @Volatile var pressureAt = 0L
        private set
    /** [level] kept as [pressureAt] when it is a warning ([pressure]); any thread */
    internal fun warned(level: Int, now: Long = System.currentTimeMillis()) { if (pressure(level)) pressureAt = now }
    /** a warning ([pressure]) came at or after [since] (epoch ms; 0 = no game started: false) */
    fun pressureSince(since: Long): Boolean = since > 0L && pressureAt >= since

    /** every trim registration at [level] (the main thread): what each let go, -1 = it failed */
    private fun letGo(level: Int): List<Pair<String, Long>> {
        val l8 = light8()                                          // Light 8: its own trims too (the per-zone data, the climb maps)
        return synchronized(this) { trimmers.toList() + if (l8) trimmers8.toList() else emptyList() }
            .map { (n, f) -> n to runCatching { f(level) }.getOrDefault(-1L) }
    }

    // ---------------------------------------------------------------- issue triage 2026-11-14: relief before the game's own big allocation
    /**
     * RELIEF BEFORE THE GAME'S OWN BIG ALLOCATION (issue triage 2026-11-14, the 1.0.29 - 1.0.31 low-memory cluster #236 - #276; the
     * user, 2026-11-13: "yes on the triage things"). 24 reports from 18 Thors (8, 12 and 16 GB): Android's low-memory killer closed
     * DS Forever - and the game with it, the game runs as our child, so the killer can only name us - while the GAME loaded: its own
     * memory jumped 1 - 2 GB within seconds of Play, the world or a zone, while DS Forever held 230 - 620 MB and flat in its last minute.
     * What DS Forever can do is hold less at exactly those moments. [relieve]: when the game's screen comes up (Play) and when it reaches
     * the world (GameLife), every trim registration lets go at [RELIEF_LEVEL] (what is not on show: the World map room's pictures, the
     * Settings miniatures, the loading pictures once no loading page draws them), then ONE Java collection on this watch's thread (the
     * reports' Java heap swung 20 -> 150 MB of garbage between the runtime's own collections). Android's own running-low / critical
     * trims get the same collection ([collects]). At most one collection per [GC_EVERY_MS]. Each relief and trim is kept in mem.log
     * with the kernel's memory pressure ([psiNow]: what the killer acts on), so the next report says what the moment was.
     */
    const val RELIEF_LEVEL = ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
    const val GC_EVERY_MS = 10_000L
    @Volatile private var gcAt = Long.MIN_VALUE / 2

    /** a collection may run now: none in the last [GC_EVERY_MS] (pure: the tests) */
    fun gcDue(now: Long, last: Long): Boolean = now - last >= GC_EVERY_MS
    /** a trim worth a collection: running-low or worse while shown, any background level, Android's onLowMemory */
    fun collects(level: Int): Boolean = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW

    /** [why] the game is about to take memory: let go and collect (any thread), after [delayMs] (GameLife's world relief waits for the
     *  start screen to stop drawing the loading pictures); nothing before [start] (the tests, no watch).
     *  Memory relief 2 (the user's picks, 2026-11-14: "STOP ART WORK SOONER ... and frees its buffers"): [collectNow] = the collection
     *  runs whatever the last one was and does not count against [GC_EVERY_MS] (the art run that let go of the game files at the launch:
     *  its buffers are garbage now, and the game start's own relief seconds later still gets its collection, as before) */
    fun relieve(why: String, delayMs: Long = 0L, collectNow: Boolean = false) {
        val h = handler ?: return
        reliefAt = SystemClock.uptimeMillis() + delayMs.coerceAtLeast(0L)   // #56: the timed relief counts from the last relief
        runCatching {
            Handler(Looper.getMainLooper()).postDelayed({
                val freed = letGo(RELIEF_LEVEL)
                // test build 1489 (#56): after the let-go and the collection the allocator hands its free pages back (NativeHeap)
                h.post { runCatching {
                    val gc = collect(collectNow)
                    val purge = NativeHeap.purgeLine()
                    val game = gameWalkNote()                                 // #24 (11-23): the game's exact memory at a relief only
                    val l = trimLine("relief ($why)", freed, listOf(gc, purge, game).filter { it.isNotEmpty() }.joinToString("; "), psiNow())
                    Log.i(TAG, l); keep(l)
                    ownersLine("relief")                                      // #56 (11-23): and who holds ours
                } }
            }, delayMs.coerceAtLeast(0L))
        }
    }

    // ---------------------------------------------------------------- #56 (11-22): a timed relief in long sessions
    /**
     * THE LONG SESSION'S OWN RELIEF (#56, 11-22: on 16 GB Thors the kills come 100 - 441 min into a session and DS Forever's own size at
     * the kill grows with the session, r = 0.87, 400 -> 880-1058 MB; between reliefs our native memory only climbs, 3 - 5 MB a minute
     * in the world, and the reliefs come only at Play, the world's entry and loading screens - a long session in one zone gets none).
     * Every [TIMED_EVERY_MS] since the last relief of any kind, while the game is in the world on this device (not streaming), no
     * loading screen is up, the world has been calm (no load) for [TIMED_CALM_MS] and the player is not fighting ([fightNow], read on
     * the UI thread): the same relief as a loading screen's - DS Forever's own rebuildable caches let go (the trims at running-low:
     * pictures, map and minimap tiles, decoded art, kit caches; each one keeps what is on show), one Java collection, the allocator's free
     * pages handed back - never anything of the game's. Measured: DS Forever's PSS before and after, in the relief's mem.log line
     * ("relief (timed, 24 min since the last): ...; pss 612 -> 540 MB").
     */
    const val TIMED_EVERY_MS = 20 * 60_000L
    const val TIMED_CALM_MS = 60_000L
    /** the last relief of any kind (uptime ms; the watch's start counts as one) */
    @Volatile private var reliefAt = 0L
    /** the player is fighting now (the host sets it; read on the UI thread only) */
    @Volatile var fightNow: () -> Boolean = { false }
    /** the timed relief's facts now (the tests' seam): (in the world on this device, a loading screen up, the calm in ms) */
    @Volatile internal var worldNow: () -> Triple<Boolean, Boolean, Long> = {
        Triple(GameLife.worldNow && !GameLife.awayNow && LauncherHooks.gameUp() && !PlayGate.streamingNow(), GameLife.loadingNow, GameLife.calmMs())
    }
    @Volatile private var timedAsked = false

    /** a timed relief is due (pure: the tests): [sinceMs] since the last relief, in the world, no load up, calm long enough */
    fun timedDue(sinceMs: Long, inWorld: Boolean, loading: Boolean, calmMs: Long): Boolean =
        inWorld && !loading && calmMs >= TIMED_CALM_MS && sinceMs >= TIMED_EVERY_MS

    /** "relief (timed, 24 min since the last)" (pure) */
    fun timedWhy(sinceMs: Long): String = "timed, ${sinceMs / 60_000L} min since the last"

    /** "pss 612 -> 540 MB" (pure) */
    fun pssNote(beforeMb: Long, afterMb: Long): String = "pss $beforeMb -> $afterMb MB"

    /** the watch's 5 s tick (its thread): the relief when due, the fight check on the UI thread, the work back here */
    private fun timedTick(h: Handler) {
        val now = SystemClock.uptimeMillis()
        if (reliefAt == 0L) { reliefAt = now; return }
        if (timedAsked) return
        val (inWorld, loading, calm) = worldNow()
        val since = now - reliefAt
        if (!timedDue(since, inWorld, loading, calm)) return
        timedAsked = true
        Handler(Looper.getMainLooper()).post {
            val fighting = runCatching { fightNow() }.getOrDefault(false)
            if (fighting) { timedAsked = false; return@post }             // the next tick asks again
            h.post { runCatching { timedRelief(timedWhy(since)) }; timedAsked = false }
        }
    }

    /** the timed relief itself (this watch's thread): PSS, the let-go on the UI thread, the collection and the purge here, PSS again */
    private fun timedRelief(why: String) {
        val h = handler ?: return
        val before = pssMbNow()
        reliefAt = SystemClock.uptimeMillis()
        Handler(Looper.getMainLooper()).post {
            val freed = letGo(RELIEF_LEVEL)
            h.post { runCatching {
                val gc = collect(true)
                val purge = NativeHeap.purgeLine()
                val after = pssMbNow()
                val game = gameWalkNote()                                     // #24 (11-23): the game's exact memory at a relief only
                val l = trimLine("relief ($why)", freed, listOf(gc, purge, pssNote(before, after), game).filter { it.isNotEmpty() }.joinToString("; "), psiNow())
                Log.i(TAG, l); keep(l)
                runCatching { DiagLog.event("memory", l.take(600)) }
                ownersLine("relief")                                          // #56 (11-23): and who holds ours
            } }
        }
    }

    private fun pssMbNow(): Long = runCatching { val mi = Debug.MemoryInfo(); Debug.getMemoryInfo(mi); mb(mi.totalPss.toLong()) }.getOrDefault(-1L)

    /**
     * ONE LINE INTO mem.log (memory relief 2, the user's picks 2026-11-14: "logged to mem.log"): the end of a loading screen, the Map
     * room's pictures let go a minute after it was left. Written on this watch's thread (mem.log is WCMEM's to write); logcat only
     * before [start] (the tests, no watch). Any thread.
     */
    fun note(l: String) {
        runCatching { Log.i(TAG, l) }                               // (the off-device tests have no logcat)
        val h = handler ?: return
        runCatching { h.post { keep(l) } }
    }

    /** one Java collection when due, or at once when [force] (this watch's thread): "java 140 -> 31 MB", "" = not due */
    private fun collect(force: Boolean = false): String {
        val now = SystemClock.uptimeMillis()
        if (!force && !gcDue(now, gcAt)) return ""
        if (!force) gcAt = now
        val rt = Runtime.getRuntime()
        val before = rt.totalMemory() - rt.freeMemory()
        rt.gc()
        val after = rt.totalMemory() - rt.freeMemory()
        return "java ${mbB(before)} -> ${mbB(after)} MB"
    }

    /** "relief (world): let go worldroom 43 MB, scenes 0 MB; java 140 -> 31 MB; psi some 2.10 full 0.40" (pure: the tests) */
    fun trimLine(head: String, freed: List<Pair<String, Long>>, gc: String, psi: String): String = buildString {
        append(head)
        val kept = freed.filter { it.second != 0L }
        if (kept.isNotEmpty()) append(": let go ").append(kept.joinToString { (n, b) -> "$n ${if (b < 0) "failed" else "${mbB(b)} MB"}" })
        if (gc.isNotEmpty()) append("; ").append(gc)
        if (psi.isNotEmpty()) append("; ").append(psi)
    }

    /**
     * THE KERNEL'S MEMORY PRESSURE (/proc/pressure/memory, what Android's low-memory killer acts on), read only at a trim or a relief:
     * "psi some 2.10 full 0.40" (the last 10 s averages, %). ONE failed read and it is never read again this process, as [gpuBytes]
     * (an enforcing device refuses it; the Thor logs a denial even when a read works, so never on every line).
     */
    internal var psiRead: () -> String? = { runCatching { java.io.File("/proc/pressure/memory").readText() }.getOrNull() }
    @Volatile internal var psiDead = false
    internal fun psiNow(): String {
        if (psiDead) return ""
        val t = runCatching { psiRead() }.getOrNull()
        val n = t?.let { psiNote(it) }.orEmpty()
        if (n.isEmpty()) psiDead = true
        return n
    }
    /** "some avg10=2.10 ...\nfull avg10=0.40 ..." -> "psi some 2.10 full 0.40", "" = not that file (pure: the tests) */
    /**
     * fix/duo-kgsl-trigger (the owner, 2026-12-03, after the Retroid Pocket Duo's Ironforge low-memory kill: "we really need to build
     * a fix for that. its a critical stopper"): the same file's raw text for GamePageOut's 2 s world sample (test builds, the 8 GB
     * class), with [psiNow]'s rule - ONE failed read (or a text with no "total=" stall counter) and it is never read again this process.
     * null = not readable
     */
    internal fun psiTextNow(): String? {
        if (psiDead) return null
        val t = runCatching { psiRead() }.getOrNull()
        if (t == null || psiTotals(t) == null) { psiDead = true; return null }
        return t
    }
    /**
     * the kernel's stall counters: "some ... total=9123
full ... total=3456" -> (some, full) in MICROSECONDS since boot (full -1 when
     * the kernel has no full line); null = no some total (pure: the tests)
     */
    fun psiTotals(text: String): Pair<Long, Long>? {
        fun total(kind: String) = text.lineSequence().firstOrNull { it.startsWith("$kind ") }
            ?.split(' ')?.firstOrNull { it.startsWith("total=") }?.removePrefix("total=")?.trim()?.toLongOrNull()
        val some = total("some") ?: return null
        return some to (total("full") ?: -1L)
    }
    fun psiNote(text: String): String {
        fun avg10(kind: String) = text.lineSequence().firstOrNull { it.startsWith("$kind ") }
            ?.split(' ')?.firstOrNull { it.startsWith("avg10=") }?.removePrefix("avg10=")?.toDoubleOrNull()
        val some = avg10("some") ?: return ""
        val full = avg10("full")
        return "psi some ${"%.2f".format(java.util.Locale.US, some)}" + (full?.let { " full ${"%.2f".format(java.util.Locale.US, it)}" } ?: "")
    }
    fun trimName(level: Int): String = when (level) {
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "running-moderate"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "running-low"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "running-critical"
        ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "ui-hidden"
        ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "background"
        ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "moderate"
        ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "complete"
        LOW_MEMORY -> "low-memory"
        else -> "level $level"
    }

    /**
     * THE MAIN THREAD'S BEAT: a stamp posted to it every second; when the stamp is older than [STALL_MS] the main thread's own stack is
     * logged once for that stall (before Android's 5 s ANR; the ANR traces in the reports were cut before the main thread).
     */
    const val STALL_MS = 2_500L
    @Volatile private var beat = 0L
    @Volatile private var stallOf = -1L
    @Volatile private var beatPosted = false
    /** issue #230: the beat's checks run every [BEAT_MS] on their own thread (WCBEAT) */
    const val BEAT_MS = 250L
    /** issue #230: a second stack of the same stall at this age, just before Android's 5 s (what it was doing when the ANR fired) */
    const val STALL2_MS = 4_250L
    @Volatile private var stall2Of = -1L
    /** the longest beat gap since the last line (issue #230: a stall under [STALL_MS] said nothing at all) */
    @Volatile private var beatMax = 0L
    private fun checkStall(main: Handler, writer: Handler) {
        val now = SystemClock.uptimeMillis()
        if (beat == 0L) beat = now
        if (!beatPosted) { beatPosted = true; main.post { beat = SystemClock.uptimeMillis(); beatPosted = false } }
        val blocked = now - beat
        if (blocked > beatMax) beatMax = blocked
        val first = stalled(blocked, beat, stallOf)
        val second = !first && blocked >= STALL2_MS && stall2Of != beat
        if (first || second) {
            if (first) stallOf = beat else stall2Of = beat
            val l = stallLine(blocked, Looper.getMainLooper().thread.stackTrace.map { it.toString() })
            Log.w(TAG, l)
            runCatching { DiagLog.event("stall", l.take(1500)) }          // queued (the report's log), never waits here
            writer.post { keep(l) }                                       // mem.log is WCMEM's to write
        }
    }
    /** "main beat max 1.4 s" when the main thread was [BEAT_NOTE_MS] or more late to its beat since the last line, else "" (pure) */
    fun beatNote(maxMs: Long): String = if (maxMs >= BEAT_NOTE_MS) "main beat max ${maxMs / 100 / 10.0} s" else ""
    const val BEAT_NOTE_MS = 1_000L
    /** a stall worth its one line: blocked [STALL_MS] or more, and not this beat's stall again */
    fun stalled(blockedMs: Long, beat: Long, reportedBeat: Long): Boolean = blockedMs >= STALL_MS && reportedBeat != beat
    /** "stall: the main thread blocked 3.0 s: at a.b(F.kt:1) <- at c.d(...)": [frames] innermost first, at most [max] */
    fun stallLine(blockedMs: Long, frames: List<String>, max: Int = 24): String =
        "stall: the main thread blocked ${blockedMs / 100 / 10.0} s: " +
            frames.take(max).joinToString(" <- ") { "at $it" } + if (frames.size > max) " <- ..." else ""

    /**
     * the GPU driver's own total (Adreno's kgsl), bytes; null when this device does not let us read it. 1.0.29 key-lag review: the
     * Thor logged an SELinux denial for this file every 5 s. ONE failed read and it is never read again this process ([gpuDead]); a
     * read that works is taken at most every [GPU_EVERY_MS] (a permissive device logs its denial even when the read works).
     */
    internal var gpuRead: () -> Long? = { runCatching { java.io.File("/sys/class/kgsl/kgsl/page_alloc").readText().trim().toLong() }.getOrNull() }
    @Volatile internal var gpuDead = false
    @Volatile private var gpuAt = Long.MIN_VALUE / 2
    @Volatile private var gpuLast: Long? = null
    const val GPU_EVERY_MS = 60_000L
    /**
     * issue 56 (12-16, "GPU memory every second"): while the game is in the world on this device ([gameInWorldNow]) the total is read
     * at each 5 s line instead (the 1 s sample carries the last read into the exit stamp). Not every second: a device that refuses the
     * file logs its SELinux denial at each read (the 1.0.29 key-lag review), so 5 s is the cheapest that still sees a world's burst
     */
    const val GPU_WORLD_MS = 4_500L
    /** the gap between two reads now (pure) */
    fun gpuEveryMs(inWorld: Boolean): Long = if (inWorld) GPU_WORLD_MS else GPU_EVERY_MS
    internal fun gpuBytes(now: Long = SystemClock.uptimeMillis()): Long? {
        if (gpuDead) return null
        if (now - gpuAt < gpuEveryMs(runCatching { gameInWorldNow() }.getOrDefault(false))) return gpuLast
        return gpuBytesNow(now)
    }
    /**
     * fix/duo-kgsl-trigger: the kgsl total read NOW, whatever [GPU_EVERY_MS] says - GamePageOut's 2 s world sample (test builds, the
     * 8 GB class only: the Duo's logs show kgsl 1366 -> 2007 MB within 5 s shortly before free memory collapsed, and a 60 s read
     * never sees that). The same reader and the same one-failure rule ([gpuDead]); the value is kept as the last read, so the 5 s
     * line's "gpu" is the fresh one and [gpuBytes] adds no read of its own while the sample runs. null = not readable
     */
    internal fun gpuBytesNow(now: Long = SystemClock.uptimeMillis()): Long? {
        if (gpuDead) return null
        gpuAt = now
        val v = runCatching { gpuRead() }.getOrNull()
        if (v == null) gpuDead = true
        gpuLast = v
        return v
    }
    /** tests: the GPU read as at the process's start */
    internal fun gpuReset() { gpuDead = false; gpuAt = Long.MIN_VALUE / 2; gpuLast = null }

    /** the line's last part: "low 317 MB, jheap 133/512 MB, gpu 880 MB, trim running-low 12 s ago" (pure: the tests); [stall]:
     *  fix/duo-kgsl-trigger's "stall some 120 full 40 ms/s" (GamePageOut.stallPart: in the world on the 8 GB class in a test build,
     *  else "") after the killer's numbers */
    fun extras(lowKb: Long, jUsed: Long, jMax: Long, gpu: Long?, trimLevel: Int, trimAgoMs: Long, lmk: String = "", stall: String = "",
               who: String = "", vm: String = ""): String = buildList {
        if (lowKb >= 0) add("low ${mb(lowKb)} MB")
        add("jheap ${mbB(jUsed)}/${mbB(jMax)} MB")
        gpu?.let { add("gpu ${mbB(it)} MB") }
        if (trimLevel >= 0) add("trim ${trimName(trimLevel)} ${trimAgoMs / 1000} s ago")
        if (lmk.isNotEmpty()) add(lmk)                                // #56 (11-23): [lmkPart]
        if (who.isNotEmpty()) add(who)                                // issue 56 (12-16): [whoPart]
        if (vm.isNotEmpty()) add(vm)                                  // issue 56 (12-16): [vmPart]
        if (stall.isNotEmpty()) add(stall)                            // fix/duo-kgsl-trigger: [GamePageOut.stallPart]
    }.joinToString(", ")

    /** the history in its own file (the 8 GB test, 2026-11-08: the low-memory killer's thousands of log lines pushed WCMEM out of the
     *  log), newest last, at most [KEEP] lines; crash reports attach it (ProblemReport's memory.txt) */
    private const val KEEP = 720                                    // an hour at 5 s
    val file = java.io.File("/sdcard/WowCompanion/logs/mem.log")
    // 1.0.29 key-lag review: the whole 720-line file was read and rewritten every 5 s through FUSE (/sdcard). Now one appended line per
    // sample, cut back to KEEP lines only every 10 minutes or past twice KEEP (CappedLog); on this watch's own thread
    private val memLog by lazy { CappedLog(file, KEEP) }
    private fun keep(l: String) = runCatching {
        val stamp = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        memLog.append("$stamp $l", SystemClock.uptimeMillis())
        // fix/duo-vmem-budget: every kept line but the long 5 s sample (mem.txt has its own short one) into the game folder's mem.txt
        if (!l.startsWith("pss ")) runCatching { GameMemLog.line(l) }
    }
    /** the 5 s short sample into the game folder's mem.txt ([GameMemLog]; nothing outside a test build's game session) */
    private fun gameMemSample() {
        if (GameMemLog.current() == null) return
        val game = if (gameMb >= 0) "game $gameMb MB ($gameN$gameHow)" else "game ?"
        GameMemLog.line(GameMemLog.sampleLine(lastFreeMb, swapFreeMb, swapTotalMb, game, lastPssMb, gpuLast?.let { mbB(it) } ?: -1L))
    }
    /** the newest [KEEP] lines (the file may hold up to twice that between its trims) */
    fun history(): String = runCatching { CappedLog.lastLines(file, KEEP) }.getOrDefault("")

    /**
     * THE KILLED RUN'S OWN LINES (review of the 1.0.28 crash cluster: #164 #167 #171 #182 were reported 8 min - 4 h after the restart,
     * so mem.log's newest lines were the NEW run's, and #182's killed run had left the 1 h file altogether): the last [max] lines of
     * [history] stamped at or before [whenMs] (an exit record's time; the stamp is to the second, so that second counts). The stamps carry
     * no year: one more than a day after [whenMs] is last year's (a kill just after New Year). Pure (the tests).
     */
    const val BEFORE_LINES = 72
    /** memory work #56 (D5): the trims and reliefs before the last [BEFORE_LINES] lines, at most this many, go first ([withEvents]) */
    const val EARLIER_EVENTS = 12
    /** the last [max] lines up to [whenMs] AND, before them, the earlier trims and reliefs of that window ([EARLIER_EVENTS]): a relief
     *  at the world's entry 10 minutes before a kill stays in the record (memory work #56, D5). Pure */
    fun withEvents(history: String, whenMs: Long, max: Int = BEFORE_LINES): List<String> {
        // issue 56 (12-21): the keep-top lines on their own count, out of the last [max]: a storm of lost tops writes dozens within seconds
        val (tops, all) = linesUpTo(history, whenMs, Int.MAX_VALUE).withIndex().partition { (_, l) -> l.length > 15 && isKeepTop(l.substring(15)) }
        val tail = all.takeLast(max)
        val before = all.dropLast(max).filter { it.value.length > 15 }
        val events = before.filter { isEvent(it.value.substring(15)) && !isLaunch(it.value.substring(15)) }.takeLast(EARLIER_EVENTS)
        // issue 56 (12-19): and the launch's memory choices ([isLaunch]) on their own count
        val launches = before.filter { isLaunch(it.value.substring(15)) }.takeLast(LAUNCH_LINES)
        // #56 (11-23): and the earlier owners lines ([EARLIER_OWNERS]), so the record shows what grew since
        val owners = before.filter { isOwners(it.value.substring(15)) }.takeLast(EARLIER_OWNERS)
        return (events + owners + launches + tail + tops.takeLast(RECORD_TOPS)).sortedBy { it.index }.map { it.value }
    }
    /** issue 56 (12-21): the keep-top lines a killed run's record keeps, at most ([withEvents]) */
    const val RECORD_TOPS = 12
    /** #56 (11-23): the owners lines before the last [BEFORE_LINES] lines a record keeps, at most this many ([withEvents]) */
    const val EARLIER_OWNERS = 3
    fun linesUpTo(history: String, whenMs: Long, max: Int = BEFORE_LINES): List<String> {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = whenMs }
        val year = cal.get(java.util.Calendar.YEAR)
        val fmt = java.text.SimpleDateFormat("yyyy MM-dd HH:mm:ss", java.util.Locale.US).apply { isLenient = false }
        val limit = whenMs - whenMs % 1000 + 999
        return history.lineSequence().filter { it.length > 14 }.filter { l ->
            val t = runCatching { fmt.parse("$year " + l.substring(0, 14))!!.time }.getOrNull() ?: return@filter false
            val at = if (t > whenMs + 86_400_000L) runCatching { fmt.parse("${year - 1} " + l.substring(0, 14))!!.time }.getOrDefault(t) else t
            at <= limit
        }.toList().takeLast(max)
    }

    @Volatile private var lastPssMb = 0L

    /**
     * A MEM.LOG LINE IN SHORT for the report's key lines (memory work #56, D5; the #56 comments cut each key line at 240 characters and
     * a full line is ~400): a sample "MM-dd HH:mm:ss pss 1187 MB (java 29, native 974, gfx 146, code 19) ... | game 2850 MB (13), free
     * 6480 MB, ... | minimap 22, kit 6, ... | room ..., game up | low 317 MB, jheap ..., gpu 880 MB, ..." -> "HH:mm:ss pss 1187 (j 29 n 974
     * gx 146) game 2850 free 6480 low 317 gpu 880 | kit 6 minimap 22 ..." (the five biggest caches); a trim or relief line as it is (its
     * stamp to the second); null = neither. Pure (the tests).
     */
    fun shortLine(stamped: String): String? {
        if (stamped.length < 16) return null
        val time = stamped.substring(6, 14)
        val l = stamped.substring(15)
        if (isEvent(l) || isOwners(l)) return "$time $l"
        if (!l.startsWith("pss ")) return null
        fun num(re: String) = Regex(re).find(l)?.groupValues?.get(1)
        val parts = l.split(" | ")
        val caches = parts.getOrNull(2).orEmpty().split(", ").mapNotNull { c ->
            val i = c.lastIndexOf(' '); if (i <= 0) null else c.substring(0, i) to (c.substring(i + 1).toLongOrNull() ?: return@mapNotNull null)
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(5)
        return buildString {
            append(time).append(" pss ").append(num("^pss (\\d+)") ?: "?")
            append(" (j ").append(num("java (\\d+)") ?: "?").append(" n ").append(num("native (\\d+)") ?: "?").append(" gx ").append(num("gfx (\\d+)") ?: "?")
            num("swp (\\d+)")?.let { append(" sw ").append(it) }       // DS Forever's own swap (every Thor's line since #56 11-22)
            append(")")
            num("game (\\d+) MB")?.let { append(" game ").append(it) }
            num("free (\\d+) MB")?.let { append(" free ").append(it) }
            num("low (\\d+) MB")?.let { append(" low ").append(it) }
            num("gpu (\\d+) MB")?.let { append(" gpu ").append(it) }
            num("psi some ([\\d.]+)")?.let { append(" psi ").append(it) }
            num("game swap (\\d+) MB")?.let { append(" gsw ").append(it) }    // issue 56 (12-19): the game's own swap ([gameSwapPart])
            // #56 (11-23): the launch's video memory cap; issue 56 (12-19): with every choice the launch made (GameVideoMemory.short:
            // "vcap 3072, vbud 3072, dx8, swap, kill", or "vcap off"), so a report proves what engaged
            VCAP_RE.find(l)?.let { append(" ").append(it.value.replace(",", "")) }
            num("(lmk fr \\S+ fc \\S+ sh \\S+ sf \\S+)")?.let { append(" ").append(it.removeSuffix(",")) }   // ... and the killer's numbers
            if (caches.isNotEmpty()) append(" | ").append(caches.joinToString(" ") { "${it.first} ${it.second}" })
        }
    }
    /**
     * issue 56 (12-16): a sample's "who ..." and "vm ..." parts in short for the report's key lines (pure): "HH:mm:ss who adj 50 max
     * 200 imp 125 rc 0 trim 0 fo wr; vm 10 s as 0 pd 3400 rfa 120 pi 30 po 400 cs 2"; null = not a sample, or neither part there
     */
    fun killLine(stamped: String): String? {
        if (stamped.length < 16) return null
        val l = stamped.substring(15)
        if (!l.startsWith("pss ")) return null
        val who = WHO_RE.find(l)?.value?.trim()
        val vm = VM_RE.find(l)?.value?.trim()
        if (who == null && vm == null) return null
        return stamped.substring(6, 14) + " " + listOfNotNull(who, vm).joinToString("; ")
    }
    private val WHO_RE = Regex("who adj [^,|]+")
    private val VCAP_RE = Regex("vcap (?:off|\\d+)(?:, vbud \\d+)?(?:, dx8)?(?:, swap)?(?:, kill)?")
    private val VM_RE = Regex("vm (?:\\d+ s )?as [^,|]+")

    /** a trim from Android or a relief (the lines the low-memory reports need beside the samples); issue 56 (12-19): and the
     *  launch's memory choices ([isLaunch]); 12-21: and the keep-top lines ([isKeepTop]) */
    fun isEvent(l: String): Boolean = l.startsWith("trim from Android") || l.startsWith("relief (") || l.startsWith("pageout (") || isLaunch(l) || isKeepTop(l)

    /** issue 56 (12-21): DsForeverScreen's lines about Android's top place: lost, the rank, the moves to win it back, the watch on / off */
    fun isKeepTop(l: String): Boolean = l.startsWith("keep top: ")

    /**
     * THE LAUNCH'S MEMORY CHOICES (issue 56, the owner's pick 12-19 "Logging: 56 + 722": eight 1.0.61 kill reports and none could show
     * whether the budget cap engaged - the launch wrote its lines to mem.log, the key lines never kept them): the video memory cap,
     * the budget cap, the swap at Play and the recent-kill line (WoWForeverScreen's videoMemoryChoice). Pure
     */
    fun isLaunch(l: String): Boolean = LAUNCH_HEADS.any { l.startsWith(it) }
    private val LAUNCH_HEADS = listOf("launch: video memory", "launch: swap at Play", "launch: low-memory kill")
    /** the first of them a start writes (GameVideoMemory.line) */
    private const val LAUNCH_FIRST = "launch: video memory cap"

    /**
     * THE KEY LINES OF A KILLED RUN'S MEMORY (memory work #56, D5): of [lines] (mem.log's, oldest first, stamped) the last [samples]
     * samples and the last [events] trims and reliefs, each [shortLine], in time order. Issue 56 (12-21): at most [KEY_TOTAL] in all, so
     * the report server keeps every one: the last START's launch lines only (the last four spanned two starts), its last [tops] keep-top
     * lines, and the older trims and reliefs give way for them. Pure (the tests).
     */
    fun keyLines(lines: List<String>, samples: Int = 3, events: Int = 6, owners: Int = 2, launches: Int = LAUNCH_LINES, tops: Int = TOP_LINES): List<String> {
        val idx = lines.indices.filter { shortLine(lines[it]) != null }
        fun of(what: (String) -> Boolean) = idx.filter { what(lines[it].substring(15)) }
        val sampleIdx = of { it.startsWith("pss ") }.takeLast(samples)
        // #56 (11-23): the last [owners] owners lines (an earlier one and the newest: what grew)
        val ownerIdx = of(::isOwners).takeLast(owners)
        // issue 56 (12-19): the last launch's memory choices on their own count, so a long session's trims never push them out
        val launchAll = of(::isLaunch)
        val start = launchAll.lastOrNull { lines[it].startsWith(LAUNCH_FIRST, 15) } ?: 0
        val launchIdx = launchAll.filter { it >= start }.takeLast(launches)
        val topIdx = of(::isKeepTop).filter { it >= start }.takeLast(tops)
        val room = KEY_TOTAL - sampleIdx.size - ownerIdx.size - launchIdx.size - topIdx.size
        val eventIdx = of { isEvent(it) && !isLaunch(it) && !isKeepTop(it) }.takeLast(minOf(events, room.coerceAtLeast(0)))
        return (sampleIdx + eventIdx + ownerIdx + launchIdx + topIdx).sorted().mapNotNull { shortLine(lines[it]) }
    }
    /** a launch writes at most these four ([isLaunch]): the cap, the swap at Play, a recent kill, the budget cap */
    const val LAUNCH_LINES = 4
    /** issue 56 (12-21): the keep-top lines a kill report shows */
    const val TOP_LINES = 4
    /** the report server quotes 18 memory lines, the kill's own three ("Mem stamp", "Mem exit", "Mem kill") among them
     *  (tools/report-worker trackers.js, MEM_KEY_LINES) */
    const val KEY_TOTAL = 15

    /**
     * HOW LONG THE TOP WAS LOST BEFORE THE CLOSE (issue 56, 12-21), in words for the report's "Mem exit" line, from the exit record alone:
     * its [stamp] ([ringStamp]: " a50 l28.4 ..." while the top is lost; made at the loss itself too, [stampRank]) and its time [exitMs]:
     * "; the top lost 1.4 s before the close", "; the top lost 12 min before the close", "; the top held at the last look, 1 s before the
     * close"; "" = an older version's stamp. Pure (the tests).
     */
    fun topBefore(stamp: String?, exitMs: Long): String {
        val w = TOP_RE.find(stamp ?: return "") ?: return ""
        val lost = w.groupValues[3]
        if (lost.endsWith("m")) return "; the top lost ${lost.dropLast(1)} min before the close"
        if (lost.isNotEmpty()) {
            val at = lost.split('.').let { it[0].toLong() * 10 + it[1].toLong() }
            val d = ((exitMs / 100L) % 600L - at + 600L) % 600L
            return "; the top lost ${d / 10}.${d % 10} s before the close"
        }
        if (w.groupValues[2] != "0" || !w.groupValues[4].contains('r')) return ""
        val epoch = stamp.removePrefix("dsf ").substringBefore(' ').toLongOrNull() ?: return ""
        return "; the top held at the last look, ${(exitMs / 1000L - epoch - w.groupValues[1].toLong()).coerceAtLeast(0L)} s before the close"
    }
    /** the stamp's look: +its seconds after the head's time, adj, the lost top's word, the focus letters */
    private val TOP_RE = Regex("\\| \\+(\\d+) .* a(\\d+)(?: l(\\d+(?:\\.\\d|m)))?(?: i\\d+)?(?: f([-wrb]+))?")

    // ---------------------------------------------------------------- memory work #56 (D5): the exit record carries the memory
    /**
     * THE EXIT RECORD'S OWN MEMORY (memory work #56, D5, the user's yes 2026-11-19): every line also stamps Android's exit record for
     * this process (ActivityManager.setProcessStateSummary, Android 11+, at most [SUMMARY_MAX] bytes), so a low-memory kill's
     * ApplicationExitInfo says what DS Forever and the game held at the last line before it, even when mem.log is gone or the report is
     * made hours later. CrashLogs reads it back into the next report ("State at the end").
     */
    const val SUMMARY_MAX = 128
    @Volatile private var am: android.app.ActivityManager? = null
    @Volatile private var summaryNow: String = ""
    /** #56 (11-23): the last 5 s line's stamp head ([stateSummary] without free / low / caches) and its uptime second */
    @Volatile private var summaryHead: String = ""
    @Volatile private var summaryHeadUpS: Long = 0L
    @Volatile private var lastFreeMb = -1L
    @Volatile private var swapFreeMb = -1L
    @Volatile private var swapTotalMb = -1L
    @Volatile private var summaryDead = false
    private fun stampExit() {
        if (summaryDead || android.os.Build.VERSION.SDK_INT < 30) return
        val a = am ?: return
        val t = summaryNow
        if (t.isEmpty()) return
        runCatching { a.setProcessStateSummary(t.toByteArray(Charsets.UTF_8)) }.onFailure { summaryDead = true; Log.i(TAG, "exit stamp off: ${it.javaClass.simpleName}") }
    }

    /**
     * "dsf <s> pss 390 j 31 n 210 gx 40 game 4120 free 216 low 180 gpu 880 | scenes 41 kit 6 safepath 24" - the line's numbers in MB
     * ([epochS] its time), the biggest caches last, cut to [SUMMARY_MAX] bytes (ASCII); -1 = not read. Pure (the tests).
     */
    fun stateSummary(epochS: Long, pss: Long, java: Long, native: Long, gfx: Long, game: Long, free: Long, low: Long, gpu: Long,
                     caches: List<Pair<String, Long>>, swp: Long = -1L): String {
        val head = buildString {
            append("dsf ").append(epochS).append(" pss ").append(pss).append(" j ").append(java).append(" n ").append(native).append(" gx ").append(gfx)
            if (swp >= 0) append(" sw ").append(swp)                  // every Thor since #56 11-22 (-1 = not read)
            if (game >= 0) append(" game ").append(game)
            if (free >= 0) append(" free ").append(free)
            if (low >= 0) append(" low ").append(low)
            if (gpu >= 0) append(" gpu ").append(gpu)
        }
        val top = caches.filter { it.second > 0 }.sortedByDescending { it.second }.joinToString(" ") { "${it.first.filter { c -> c.code in 33..126 }} ${it.second}" }
        val all = if (top.isEmpty()) head else "$head | $top"
        return if (all.length <= SUMMARY_MAX) all else all.take(SUMMARY_MAX).substringBeforeLast(' ')
    }
    internal fun mb(kb: Long) = (kb + 512) / 1024
    internal fun mbB(b: Long) = (b + 512 * 1024) / (1024 * 1024)

    /**
     * TEST BUILD 1529 (the user's pick 2026-11-24, "8 GB memory fixes" = "... read our own memory less often"): Debug.getMemoryInfo walks
     * DS Forever's own memory map (its smaps: ~500 MB of mappings, holding our process's map lock while it walks - every allocation of the
     * bottom screen waits on it). While the game is in the world it is read every [MEMINFO_WORLD_MS]; in between, the 5 s line keeps the
     * last split and says how old it is, with our resident size from the status file (no walk): ", split 15 s old, own rss 612 MB".
     * Out of the world (the menus, character select, the launch, a load) every line, as before. The native heap, free memory, swap and
     * the killer's numbers stay every line (no walk).
     */
    const val MEMINFO_WORLD_MS = 30_000L
    /** a fresh Debug.getMemoryInfo is due (pure: the tests): none yet, out of the world, or [MEMINFO_WORLD_MS] since the last */
    fun memInfoDue(nowMs: Long, lastAtMs: Long, inWorld: Boolean): Boolean =
        lastAtMs <= 0L || !inWorld || nowMs - lastAtMs >= MEMINFO_WORLD_MS || nowMs < lastAtMs
    /** the line's note for a kept split (pure): ", split 15 s old, own rss 612 MB"; "" for a fresh one */
    fun splitNote(fresh: Boolean, ageMs: Long, rssKb: Long?): String =
        if (fresh) "" else ", split ${ageMs.coerceAtLeast(0L) / 1000} s old" + (rssKb?.let { ", own rss ${mb(it)} MB" } ?: "")
    @Volatile private var lastMi: Debug.MemoryInfo? = null
    @Volatile private var miAt = 0L
    /** our own resident size (kB) from /proc/self/status: VmRSS, no page walk; null = unreadable */
    private fun ownRssKb(): Long? = runCatching {
        java.io.File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmRSS:") }
            ?.substringAfter(':')?.trim()?.split(SPACES)?.firstOrNull()?.toLongOrNull()
    }.getOrNull()

    /** one line: "pss 1187 MB (java 29, native 974, gfx 146, code 19) heap 1061/1179 MB | minimap 22, icons 9, ... | art kit, game up" */
    fun line(): String {
        val nowUp = SystemClock.uptimeMillis()
        val inWorld = runCatching { worldNow().let { it.first && !it.second } }.getOrDefault(false)     // in the world, no load up
        val kept = lastMi
        val fresh = kept == null || memInfoDue(nowUp, miAt, inWorld)
        val mi = if (fresh) Debug.MemoryInfo().also { Debug.getMemoryInfo(it); lastMi = it; miAt = nowUp } else kept!!
        val split = splitNote(fresh, nowUp - miAt, if (fresh) null else ownRssKb())
        fun stat(k: String) = mi.getMemoryStat(k)?.toLongOrNull() ?: 0L
        val pss = mi.totalPss.toLong()
        lastPssMb = mb(pss)
        lastNativeMb = mb(stat("summary.native-heap"))                // issue 56 (12-19): the jump's other half ([spikeWhy])
        val l8 = light8()
        // #56 (11-22): the rest of the PSS split and DS Forever's own swap on EVERY Thor (counting only; Light 8's since 1517): the
        // 16 GB long-session kills grow with the session and the 12 GB ones come with swap nearly full, and neither line said where
        val swp = mb(stat("summary.total-swap"))
        val parts = "java ${mb(stat("summary.java-heap"))}, native ${mb(stat("summary.native-heap"))}, gfx ${mb(stat("summary.graphics"))}, " +
            "code ${mb(stat("summary.code"))}" + light8Parts(mb(stat("summary.stack")), mb(stat("summary.private-other")),
                mb(stat("summary.system")), swp)
        val heap = "heap ${mbB(Debug.getNativeHeapAllocatedSize())}/${mbB(Debug.getNativeHeapSize())} MB"
        val sized = synchronized(this) { sources.toList() + if (l8) sources8.toList() else emptyList() }
            .map { (n, f) -> n to runCatching { mbB(f()) }.getOrDefault(-1L) }
        val caches = sized.joinToString(", ") { (n, b) -> "$n $b" }
        val doing = buildList {
            add("room $room")
            ArtHarvest.currentStep?.let { add("art $it") }
            runCatching { IndoorSchedulerStep.status?.let { s -> add("indoor ${s.phase.name.lowercase()}${if (s.now.isNotEmpty()) " " + s.now.take(24) else ""}") } }
            val up = LauncherHooks.gameUp()
            add(if (up) "game up" else "game down")
            if (up && launchGfx.isNotEmpty()) add(launchGfx)
            light8Mark(l8)?.let { add(it) }
        }.joinToString(", ")
        val rt = Runtime.getRuntime()
        val low = lowKb; lowKb = -1L                                  // the low since the last line, then the next window
        // 1529: Light 8's game age counts from the game's last read of any kind (the status file's counters every 30 s, a walk at a relief)
        val dev = device() + if (l8) gameAge(gameReadAt, SystemClock.uptimeMillis()) else ""
        runCatching {
            val epoch = System.currentTimeMillis() / 1000
            val gpuMb = gpuBytes()?.let { mbB(it) } ?: -1L
            // #56 (11-23): the stamp's head (no free / low / caches: the 1 s sampler puts the last seconds' numbers after it, [ringStamp])
            // issue 56 (12-16): the GPU total moved to the per-second part ([whoStamp]), leaving room for who we are to the killer
            summaryHead = stateSummary(epoch, mb(pss), mb(stat("summary.java-heap")), mb(stat("summary.native-heap")), mb(stat("summary.graphics")),
                gameMb, -1L, -1L, -1L, emptyList(), swp)
            summaryHeadUpS = SystemClock.uptimeMillis() / 1000
            val ringNow = synchronized(ring) { ring.toList() }
            summaryNow = if (ringNow.isEmpty()) stateSummary(epoch, mb(pss), mb(stat("summary.java-heap")), mb(stat("summary.native-heap")),
                mb(stat("summary.graphics")), gameMb, lastFreeMb, if (low >= 0) mb(low) else -1L, gpuMb, sized, swp)
            else ringStamp(summaryHead, summaryHeadUpS, ringNow)
        }
        // #56 (11-23): the killer's numbers since the last line, then the next window
        val lmk = lmkPart(frLowKb, fcLowKb, shNowKb, sfLowKb, stNowKb); frLowKb = -1L; fcLowKb = -1L; sfLowKb = -1L
        // issue 56 (12-16): who we are to the killer (the newest second, the highest adj since the last line) and the reclaim counters
        val who = whoPart(whoLast, adjMax); adjMax = ADJ_UNKNOWN
        val vm = runCatching { vmNow() }.getOrDefault("")
        val more = extras(low, rt.totalMemory() - rt.freeMemory(), rt.maxMemory(), gpuBytes(), trimLevel,
            if (trimAt > 0L) SystemClock.uptimeMillis() - trimAt else 0L, lmk,
            runCatching { GamePageOut.stallPart(SystemClock.uptimeMillis()) }.getOrDefault(""), who, vm)
        val bm = beatMax; beatMax = 0L                                // issue #230: the main thread's worst beat and touch since the last line
        val lag = listOf(beatNote(bm), runCatching { TouchLag.take() }.getOrDefault("")).filter { it.isNotEmpty() }.joinToString(", ")
        if (lag.isNotEmpty()) return "pss ${mb(pss)} MB ($parts) $heap | $dev | $caches | $doing | $more$split, $lag"
        return "pss ${mb(pss)} MB ($parts) $heap | $dev | $caches | $doing | $more$split"
    }

    /**
     * 1.0.19 (the 1.0.18 reports: 12 GB Thors still closed for memory with DS Forever itself at ~600 MB; on the Thor the game's own process
     * is ~4.6 GB): THE GAME'S MEMORY AND THE DEVICE'S. The game's Wine processes run under OUR uid (children of this app), so their
     * /proc/<pid>/smaps_rollup is ours to read: their PSS summed (every [GAME_EVERY_MS]: the read walks a 4 GB process's pages). The
     * device's MemAvailable and free swap every line (/proc/meminfo). The GPU part of the game's memory is not in smaps (memtrack): the
     * device's free RAM covers it. "game 2850 MB (13), free 6480 MB, swap 3204/4096 MB"
     */
    @Volatile private var gameAt = 0L
    @Volatile private var gameMb = -1L
    @Volatile private var gameN = 0
    /**
     * THE GAME'S LAST MEMORY SAMPLE (the add-ons-silent triage, 2026-11-14): (MB, the uptime ms its read began), null = none yet. The
     * add-ons' silence reads "the game looks to be in the world" from it (AddonSilence.WorldByMemory: >= ~2.5 GB for 30 s); one value
     * object, so the MB and its time always belong together
     */
    @Volatile var gameSample: Pair<Long, Long>? = null; private set
    private const val GAME_EVERY_MS = 30_000L
    /**
     * #24 (11-23, "something is eating up performance"): the 30 s read of the game's memory walked every page table of a 4 GB process
     * (smaps_rollup holds that process's memory-map lock while it walks, and Wine / box64 map and unmap all the time). Now the 30 s
     * trend is the kernel's own counters from the status file the walk already read (RssAnon + RssShmem: no walk) - "game 3900 MB
     * (13, rss)" - and the exact walk ("game 2850 MB (13, pss 42 ms)", timed) runs only while this says so (the host: the add-ons are
     * silent, so the add-ons' silence check reads the same PSS as before, AddonSilence.WorldByMemory) and at each relief ([gameWalkNote]);
     * Light 8 forced it every 30 s until 1529 (below). Only a walk's number is a [gameSample]. Default (no host): walk.
     */
    @Volatile var gameWalkWanted: () -> Boolean = { true }
    @Volatile private var gameHow = ""
    /**
     * TEST BUILD 1529 (the user's pick 2026-11-24, "8 GB memory fixes" = "Drop the 30 s game memory walk"): Light 8 no longer forces the
     * walk every 30 s - the 8 GB Thors read the status file's counters like every other Thor (the walk holds the game's memory-map lock
     * while it runs: a possible hitch every 30 s, on the Thors with the least room). The walk runs when the host asks (the add-ons are
     * silent) and at each relief, as on the others. Light 8's game age is now the age of the last read of either kind ([gameReadAt])
     */
    @Volatile private var gameReadAt: Long? = null
    private fun device(): String {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - gameAt >= GAME_EVERY_MS || gameAt == 0L) {
            gameAt = now
            val walk = walkAllowed(runCatching { gameWalkWanted() }.getOrDefault(true), gameInWorldNow())
            runCatching { gameNow(walk); gameReadAt = now; if (walk) gameSample = gameMb to now }
        }
        val mem = runCatching { java.io.File("/proc/meminfo").readLines() }.getOrDefault(emptyList())
        fun kb(k: String) = mem.firstOrNull { it.startsWith("$k:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull()
        val avail = kb("MemAvailable"); val swapT = kb("SwapTotal"); val swapF = kb("SwapFree")
        swapFreeMb = swapF?.let { mb(it) } ?: -1L; swapTotalMb = swapT?.let { mb(it) } ?: -1L
        val game = if (gameMb >= 0) "game $gameMb MB ($gameN$gameHow)" else "game ?"
        lastFreeMb = avail?.let { mb(it) } ?: -1L
        val free = avail?.let { "free ${mb(it)} MB" } ?: "free ?"
        val swap = if (swapT != null && swapF != null) "swap ${mb(swapF)}/${mb(swapT)} MB" else "swap ?"
        return "$game, $free, $swap" + gameSwapPart(runCatching { gameSwapKb() }.getOrNull())
    }

    /**
     * THE GAME'S OWN SWAP (issue 56, the owner's pick 12-19 "Logging: 56 + 722"; the long-session kills 589 / 597 / 582 / 588 came with
     * the device's 4 GB of swap all but full, and DS Forever's own swap was only 45-168 MB of it: nobody said whose the rest was). Every
     * 5 s line: the VmSwap of the game's processes (the pids the 30 s read found, [gameNow]), summed - one small status file each, no
     * page walk. ", game swap 1830 MB"; "" = no game process (pure)
     */
    fun gameSwapPart(kb: Long?): String = if (kb == null) "" else ", game swap ${mb(kb)} MB"
    /** a status file's VmSwap (kB), null = none (pure) */
    fun vmSwapKb(status: List<String>): Long? = status.firstOrNull { it.startsWith("VmSwap:") }
        ?.substringAfter(':')?.trim()?.split(SPACES)?.firstOrNull()?.toLongOrNull()
    @Volatile private var gamePids: IntArray = IntArray(0)
    /** the game's processes' VmSwap summed (kB); null = none known or none readable (a process gone since, or its pid now another
     *  uid's: skipped) */
    private fun gameSwapKb(): Long? {
        if (gamePids.isEmpty()) return null
        val uid = android.os.Process.myUid()
        var kb = 0L; var n = 0
        for (pid in gamePids) {
            val st = runCatching { java.io.File("/proc/$pid/status").readLines() }.getOrNull() ?: continue
            if (st.firstOrNull { it.startsWith("Uid:") }?.split(SPACES)?.getOrNull(1)?.toIntOrNull() != uid) continue
            kb += vmSwapKb(st) ?: continue; n++
        }
        return if (n == 0) null else kb
    }
    /** the game's memory now ([walk] = each process's smaps_rollup PSS, else the status file's counters, [statusKb]) */
    private fun gameNow(walk: Boolean) {
        val me = android.os.Process.myPid(); val uid = android.os.Process.myUid()
        var kb = 0L; var n = 0
        val pids = ArrayList<Int>()
        val t0 = SystemClock.uptimeMillis()
        for (d in java.io.File("/proc").listFiles() ?: emptyArray()) {
            val pid = d.name.toIntOrNull() ?: continue
            if (pid == me) continue
            val st = runCatching { java.io.File(d, "status").readLines() }.getOrNull() ?: continue
            val u = st.firstOrNull { it.startsWith("Uid:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toIntOrNull()
            if (u != uid) continue
            val v = if (walk) runCatching { java.io.File(d, "smaps_rollup").readLines() }.getOrNull()
                ?.firstOrNull { it.startsWith("Pss:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull()
            else statusKb(st)
            pids += pid                                               // issue 56 (12-19): the 5 s line's game swap ([gameSwapKb])
            kb += v ?: continue; n++
        }
        gamePids = pids.toIntArray()
        gameMb = mb(kb); gameN = n
        gameHow = if (walk) ", pss ${SystemClock.uptimeMillis() - t0} ms" else ", rss"
    }

    /** a process's resident memory from its status file's counters, no page walk: RssAnon + RssShmem (kB); null = neither. Pure */
    fun statusKb(status: List<String>): Long? {
        fun kb(k: String) = status.firstOrNull { it.startsWith("$k:") }?.substringAfter(':')?.trim()?.split(SPACES)?.firstOrNull()?.toLongOrNull()
        val anon = kb("RssAnon"); val shm = kb("RssShmem")
        if (anon == null && shm == null) return null
        return (anon ?: 0L) + (shm ?: 0L)
    }

    /**
     * NEVER THE GAME'S PAGE WALK WHILE IT IS IN THE WORLD (fix/app-contention; the user, 2026-12-03: "I want a REALLY hard look at
     * stutters in general"). The walk (each process's smaps_rollup) holds the game's memory-map lock for 42 - 161 ms on the Thor, and it
     * ran at every relief - each loading screen, the 20-minute timed relief - and, with the bottom screen closed, every 30 s (the host's
     * "no host: the walk as before"). Now with the game in the world on this device ([gameInWorldNow]) the reliefs and the 30 s trend
     * read the status files' counters ([statusKb], no walk; the add-ons' silence check still gets its walk before the world). Pure
     */
    fun walkAllowed(wanted: Boolean, gameInWorld: Boolean): Boolean = wanted && !gameInWorld

    /** the game in the world on this device now (not streaming: then the game is on the PC); the tests' seam */
    @Volatile internal var gameInWorldNow: () -> Boolean = {
        runCatching { GameLife.worldNow && LauncherHooks.gameUp() && !PlayGate.streamingNow() }.getOrDefault(false)
    }

    /** a relief's note: the game's exact memory (the walk, timed; a [gameSample]): "game pss 3964 MB (13, walk 52 ms)"; in the world
     *  the counters instead ([walkAllowed]): "game rss 3900 MB (13, counters)"; "" = no game */
    private fun gameWalkNote(): String = runCatching {
        val now = SystemClock.uptimeMillis()
        val t0 = now
        val walk = walkAllowed(true, gameInWorldNow())
        gameNow(walk)
        if (gameN == 0) return@runCatching ""
        gameAt = now; gameReadAt = now
        if (!walk) return@runCatching "game rss $gameMb MB ($gameN, counters)"
        gameSample = gameMb to now
        "game pss $gameMb MB ($gameN, walk ${SystemClock.uptimeMillis() - t0} ms)"
    }.getOrDefault("")
}

/**
 * A LOG FILE OF AT MOST ABOUT [keep] LINES THAT IS ONLY APPENDED TO (MemWatch's mem.log, 1.0.29): one line per [append]; the file is cut
 * back to its newest [keep] lines (temp + rename: a crash never leaves it half written) only when it passes twice [keep] or every
 * [trimEveryMs] while it is over [keep]. Pure java.io (the tests).
 */
class CappedLog(private val file: java.io.File, private val keep: Int, private val trimEveryMs: Long = 10 * 60_000L) {
    private var lines = -1
    private var trimmedAt = 0L
    /** the trims done (tests) */
    var trims = 0; private set

    @Synchronized fun append(line: String, now: Long) {
        file.parentFile?.let { if (!it.isDirectory) it.mkdirs() }
        if (lines < 0) { lines = if (file.isFile) file.useLines { it.count() } else 0; trimmedAt = now }
        java.io.FileOutputStream(file, true).use { it.write((line.replace('\n', ' ') + "\n").toByteArray()) }
        lines++
        if (lines > 2 * keep || (lines > keep && now - trimmedAt >= trimEveryMs)) trim(now)
    }

    private fun trim(now: Long) {
        val kept = file.readLines().takeLast(keep)
        val tmp = java.io.File(file.path + ".part")
        tmp.writeText(kept.joinToString("\n", postfix = "\n"))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        lines = kept.size; trimmedAt = now; trims++
    }

    companion object {
        /** the newest [max] lines of [f], newline-ended; "" = none */
        fun lastLines(f: java.io.File, max: Int): String {
            if (!f.isFile) return ""
            val ls = f.readLines().filter { it.isNotEmpty() }.takeLast(max)
            return if (ls.isEmpty()) "" else ls.joinToString("\n", postfix = "\n")
        }
    }
}
