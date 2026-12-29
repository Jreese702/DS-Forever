package com.jrees.wowcompanion

import android.os.Handler
import android.os.SystemClock
import java.io.File

/**
 * THE GAME CLIENT'S COLD MEMORY INTO ZRAM (the user's pick, 2026-11-23, after the research showed DroidDeck pages out WoW itself:
 * "Yes, carefully (Recommended)" = "Only idle (cold) memory, only at character select before Enter World and when memory is critically
 * low in the world; capped; same setting (on for 8 GB). Loads our code into the WoW process (it only tells the kernel what's idle;
 * never reads or changes game memory)."). Our own code (DroidDeck is GPL-3.0; none of it is used).
 *
 * WHAT RUNS IN THE GAME'S PROCESS: libdsf-pageout.so (the same preload as the Wine helpers', from the same switch) with
 * [ENV_MODE] = 1 installs its SIGURG handler in the game client too (Wow-arm64.exe, WowB-ARM64.exe, ...: [client]; Battle.net, its
 * Agent, our sign-in bridge and explorer.exe starting the game stay refused). On DS Forever's GAME request it runs one step of a
 * COLD-ONLY pass (dsf_pageout.h po_g_run): the probe sends a few sample pages of each resident 1 MiB chunk of its private anonymous
 * memory out; seconds later the commit pages out only the chunks none of whose samples came back (untouched: cold). At most
 * [REQ_KIB] a request and [CHARSELECT_PASS_KIB] (character select) / [WORLD_PASS_KIB] (world) a pass, samples included; never GPU / dmabuf / kgsl, file, shared, executable or locked memory,
 * never the stack in use. The code there only reads /proc/self/maps, cmdline and comm, asks mincore(2) and calls madvise(MADV_PAGEOUT)
 * on its own memory: it never reads or writes the game's memory contents and hooks no game function (the ToS note, also in
 * SOURCE_PROVENANCE.md and the C headers).
 *
 * WHEN ([charselectWhy], [criticalWhy]; MemWatch's 1 s sample, its thread):
 *  - ONCE per game run AT CHARACTER SELECT, before Enter World: the game up and not in the world yet (GameLife: no add-on document; the
 *    add-ons do not run before the world), past its login screen (NativeLogin.pastLogin, the character list's traffic; or
 *    [CHARSELECT_FALLBACK_MS] after Play without that signal), its memory between [CHARSELECT_MIN_MB] and the world mark the
 *    add-ons' silence uses (AddonSilence.IN_WORLD_MB) and STEADY for [STEADY_MS] (a loading world climbs by gigabytes), and free memory
 *    under [charselectBelowMb]: the world entry's burst ([WORLD_BURST_MB]) plus the helpers' trigger - on the 8 GB Thors 4303 MB.
 *  - IN THE WORLD ONLY WHEN MEMORY IS CRITICALLY LOW: free memory under half the helpers' trigger (359 MB on the 8 GB Thors), or
 *    Android's running-critical / low-memory warning in the last 10 s with free memory under the trigger itself; never during a loading
 *    screen or while the world is closed (a logout); at most once per [WORLD_EVERY_MS], doubling up to [WORLD_MAX_EVERY_MS] while the
 *    paged memory comes straight back or there is nothing cold to page. fix/duo-city-memory (the Duo's Stormwind kills at ~400 MB
 *    free): on the 8 GB class also EARLIER - under 1.5 x the trigger, a fall of over 500 MB in 30 s, or psi full >= 10 ([criticalWhy]).
 *    fix/duo-kgsl-trigger (the Duo's Ironforge kill, 12-03; test builds only): EARLIER STILL from the graphics memory and the
 *    kernel's stall time, sampled every 2 s in the world ([sampleFor]) - kgsl up 150 MB within 20 s, or a 'some' stall of 100 ms a
 *    second over the last 4 s, while under 3 x the trigger ([criticalWhy], [GpuRise], [Stall]).
 *  WHY NOT (fix/duo-city-memory): a "pageout (game, charselect): waiting, ..." line each time the reason changes, a "not run in this
 *  game run; the last wait: ..." line at the world, and "pageout (game, world-critical): due (...) but not started: ..." lines.
 *  Never without room in the swap: a pass is sized to the free swap less [SWAP_HEADROOM_KB] ([passCapKib]; 1554). Each step is checked again before it is sent: a loading screen (or the world, for the
 *  character select pass) ends the pass at once, and so does the game's memory climbing during a character select pass ([climbing]:
 *  Enter World pressed, the world loading before the add-ons can say so).
 *  WHICH THREAD: every request goes to one idle (asleep, least CPU) thread of the game, never to the process: the kernel hands a
 *  process signal to the main thread first, the game's busiest. No idle thread: no pass; the thread gone: one other idle thread.
 *
 * MEASURED: each pass is one mem.log line ([passLine], a report key line: the game's memory before and after, paged, came back, the
 * swap used before and after, its phase) and [CHECK_AFTER_MS] later one more ([checkLine]): what of it came back by then.
 */
object GamePageOut {
    /**
     * TEST BUILD 1554 (the Retroid Pocket Duo's Stormwind kills, 7.2 GB; the user's pick 2026-12-02 "Game compression on"): ON AGAIN
     * for devices under [ON_BELOW_MB] of RAM (the 8 GB class: Thor Base / Lite, the Duo), and only while Settings > Performance > Memory
     * > Compress idle memory is on (on by default there). The 12 / 16 GB devices stay off, whatever the setting (1529's ruling: "stop
     * paging the game's own memory until we've measured it" holds for them). Off: the game client's mode switch ([ENV_MODE]) is "0" at
     * the launch, the preload installs nothing in the game, and [tick] is never asked.
     */
    const val ON_BELOW_MB = 9_216L
    /**
     * the game's cold-only passes on a device of [totalMb] with Compress idle memory [compressOn] (pure). Issue 56 (the user's pick
     * 2026-12-13, "Yes, test build for 12/16 GB"): every size now - the 12 / 16 GB Thors' kills came at 270 - 700 MB free with ~93 %
     * of their zram unused (the owner's lmkd records); there the passes are [big]'s (STEADY in the world, the character select one
     * always)
     */
    fun onFor(totalMb: Long, compressOn: Boolean): Boolean = compressOn && totalMb > 0
    /** issue 56: the 12 / 16 GB class (at or over [ON_BELOW_MB]): its MemAvailable counts gigabytes of file cache, so free-memory marks
     *  never fire before lmkd's bursts there; its passes are paced instead ([STEADY_EVERY_MS]) (pure) */
    fun big(totalMb: Long): Boolean = totalMb >= ON_BELOW_MB
    /** issue 56: the big class's steady world pass: at most once per this, doubling up to [STEADY_MAX_EVERY_MS] while the pages come
     *  straight back or nothing is cold (cold-only, at most [WORLD_PASS_KIB] a pass, sized to the swap as every pass) */
    const val STEADY_EVERY_MS = 60_000L
    const val STEADY_MAX_EVERY_MS = 480_000L
    /** the words a steady pass's reason starts with */
    const val STEADY = "steady"

    /** the tests' seam: null = [onFor] this device and its setting */
    @Volatile var forceOn: Boolean? = null
    /** the game's cold-only passes now ([onFor]) */
    val on: Boolean get() = forceOn ?: runCatching { onFor(DeviceTier.totalMb, Settings.pageOut) }.getOrDefault(false)
    /** a commit request's cap (the preload holds the same: PO_G_REQ_MAX) */
    const val REQ_KIB = 32 * 1024
    /** 1554: the character select pass's cap, its samples included (PO_G_PASS_MAX; DroidDeck compresses ~1.5 GB there) */
    const val CHARSELECT_PASS_KIB = 1024 * 1024
    /**
     * the world pass's cap. 1561 (the Duo's third kill, on DD-Turnip: lmkd took it at ~570 MB free, gpu 1432 -> 1759 MB, swap 5 GB
     * free, no game pass on 1560): 512 MiB, twice 1554's 256 (PO_G_PASS_WORLD stays the preload's default for a 'P' with no cap; a cap
     * above it gets the full probe table, dsf_pageout.h po_g_run), so one pass sends more of the cold memory out in time
     */
    const val WORLD_PASS_KIB = 512 * 1024
    /** the most any pass pages (PO_G_PASS_MAX) */
    const val PASS_KIB = CHARSELECT_PASS_KIB
    /**
     * 1554 (the Duo's exit records: swap 5.5 - 5.7 GB of 6 GB used the whole session): a pass is sized to the free swap less this, so
     * the zram never fills; under [MIN_PASS_KIB] after that, no pass (a "skipped, swap nearly full" line)
     */
    const val SWAP_HEADROOM_KB = 512L * 1024
    const val MIN_PASS_KIB = REQ_KIB
    const val ENV_MODE = "DSF_PAGEOUT_GAME_MODE"
    /**
     * THE WORLD ENTRY'S BURST: the 11-22 triage's reports put it at 3 - 4 GB (12 GB Thors: the game 3.8 GB + its GPU memory at world
     * entry; the 8 GB Thors were killed early, the lowest free memory 317 MB). 3.5 GB, the middle
     */
    const val WORLD_BURST_MB = 3_584L
    /** the game's memory at character select is well above this (DroidDeck's WoW measurement: 1,919 MiB resident there) */
    const val CHARSELECT_MIN_MB = 1_024L
    /** with no past-the-login signal (a browser login, a downloading read), Play this long ago counts as past the login screen */
    const val CHARSELECT_FALLBACK_MS = 120_000L
    /** the game's memory has moved by at most [STEADY_KB] over this long: no world is loading */
    const val STEADY_MS = 10_000L
    const val STEADY_KB = 64L * 1024
    /**
     * issue 56 / 769 (the user's pick 2026-12-29, "Clean up sooner": 33 of 74 closes on 12 GB Thors came in the first 2 minutes in the
     * world, and players were in it before the 10 s were over, or as the pass had only looked): the big class's character select pass
     * goes after this long. A world that loads all the same ends it at once ([climbing])
     */
    const val STEADY_BIG_MS = 3_000L
    /** how long the game's memory must stand still at character select on a device of [totalMb] (pure) */
    fun steadyMs(totalMb: Long): Long = if (big(totalMb)) STEADY_BIG_MS else STEADY_MS
    /** between the probe and the commit: what stays untouched this long is cold */
    const val CHARSELECT_WAIT_MS = 5_000L
    const val WORLD_WAIT_MS = 3_000L
    /** between two requests of a pass */
    const val STEP_GAP_MS = 150L
    /** a request not answered by then: the pass ends, and the game is not asked again in this run */
    const val ANSWER_MS = 1_500L
    const val POLL_MS = 100L
    const val CHECK_AFTER_MS = 15_000L
    const val WORLD_EVERY_MS = 10_000L
    const val WORLD_MAX_EVERY_MS = 160_000L
    /** a world pass's requests at most: the probe's (PO_G_PROBE_WORLD / PO_G_PROBE_REQ = 4, one spare) and the commits (8 of 32 MiB,
     *  two spare) */
    const val MAX_PROBES = 11
    const val MAX_COMMITS = 18
    /** 1554: a character select pass's: the probe's (PO_G_PROBE_MAX / PO_G_PROBE_REQ = 10, one spare), the commits (32 of 32 MiB, two spare) */
    const val MAX_PROBES_CHARSELECT = 11
    const val MAX_COMMITS_CHARSELECT = 34
    /** fix/duo-city-memory: the character select "waiting" lines a game run at most, and the world's "due but not started" gap */
    const val WAIT_LINES = 16
    const val WORLD_WAIT_NOTE_MS = 30_000L

    /** the pass's cap for [phase] with [swapFreeKb] of free swap: the phase's cap, less when the swap is nearly full (it keeps
     *  [SWAP_HEADROOM_KB] free); null = no pass (under [MIN_PASS_KIB] of room, or the swap unknown) (pure) */
    fun passCapKib(phase: Phase, swapFreeKb: Long): Int? {
        if (swapFreeKb < 0) return null
        val room = swapFreeKb - SWAP_HEADROOM_KB
        if (room < MIN_PASS_KIB) return null
        return minOf(phase.passKib.toLong(), room).toInt()
    }

    /** "pageout (game, charselect): skipped, swap nearly full (430 MB free; a pass needs 544 MB)" (pure) */
    fun skipLine(phase: Phase, why: String, swapFreeKb: Long): String =
        "pageout (game, ${phase.words}): skipped, swap nearly full (${if (swapFreeKb < 0) "?" else MemWatch.mb(swapFreeKb).toString()} MB free; " +
            "a pass needs ${MemWatch.mb(SWAP_HEADROOM_KB + MIN_PASS_KIB)} MB); $why"

    // ---------------------------------------------------------------- which process (pure; the same rules as dsf_pageout.h)

    /** the game client's own exe names, with or without ".exe" (dsf_pageout.h PO_CLIENTS) */
    val CLIENTS = setOf("wow", "wow-arm64", "wowb", "wowb-arm64", "wowt", "wowt-arm64", "wowclassic", "wowclassic-arm64")
    private val LOADERS = setOf("wine", "wine64", "wine-preloader", "wine64-preloader")

    /**
     * the game client itself (po_client_check): its image (the first argument that is not Wine's loader) is a client name or one of
     * [games] (the launcher's), and its comm is still the loader's ("wine...") or the start of that image name (15 characters). Not
     * Battle.net, its Agent, our sign-in bridge, explorer.exe / start.exe starting the game, or anything unsure.
     */
    fun client(args: List<String>, comm: String?, games: Collection<String>): Boolean {
        val img = args.map { PageOut.base(it) }.firstOrNull { it.isNotEmpty() && it.lowercase() !in LOADERS } ?: return false
        val l = img.lowercase()
        val name = if (l.length > 4 && l.endsWith(".exe")) l.dropLast(4) else l
        if (name !in CLIENTS && games.none { it.isNotEmpty() && it.equals(img, ignoreCase = true) }) return false
        val c = comm?.trimEnd('\n', '\u0000').orEmpty()
        return c.isEmpty() || c.lowercase().startsWith("wine") || (c.length <= img.length && img.startsWith(c, ignoreCase = true))
    }

    // ---------------------------------------------------------------- when (pure)

    /** free memory under this at character select: the world entry would not fit ([WORLD_BURST_MB] + the helpers' trigger) */
    fun charselectBelowMb(totalMb: Long): Long = WORLD_BURST_MB + PageOut.floorMb(totalMb)

    /**
     * the character select pass is due now (its mem.log words), null = not: [done] (one per game run), [gameUp], [startedAtMs] Play
     * (epoch ms, 0 = none), [inWorld] (GameLife), [signedIn] past the login screen, [rssKb] the game client's private memory,
     * [steady] ([Trend.steady]), free memory [availKb] / swap [swapFreeKb] of a [totalMb] Thor
     */
    fun charselectWhy(availKb: Long, swapFreeKb: Long, totalMb: Long, gameUp: Boolean, startedAtMs: Long, nowMs: Long, inWorld: Boolean,
                      signedIn: Boolean, rssKb: Long, steady: Boolean, done: Boolean): String? {
        if (done || !gameUp || startedAtMs <= 0L || inWorld) return null
        if (totalMb <= 0 || availKb < 0) return null                   // the swap: [passCapKib] sizes (or skips) the pass
        if (charselectWait(availKb, totalMb, startedAtMs, nowMs, signedIn, rssKb, steady) != null) return null
        if (big(totalMb)) return "12 / 16 GB: every game run, free ${MemWatch.mb(availKb)} MB"
        return "free ${MemWatch.mb(availKb)} MB < ${charselectBelowMb(totalMb)}"
    }

    /** why a pass is not started now: [key] the kind (a mem.log line when it changes), [words] that line's words */
    data class Wait(val key: String, val words: String)

    /**
     * WHY THE CHARACTER SELECT PASS WAITS (pure; fix/duo-city-memory: test 1560's two Duo sessions had the game mode on at the launch
     * and no "pageout (game ...)" line at all, and nothing said why). Its own conditions in [charselectWhy]'s order; null = none of
     * them holds it back (the pass is due as far as the memory goes)
     */
    fun charselectWait(availKb: Long, totalMb: Long, startedAtMs: Long, nowMs: Long, signedIn: Boolean, rssKb: Long, steady: Boolean): Wait? {
        fun m(kb: Long) = MemWatch.mb(kb)
        return when {
            rssKb < 0 -> Wait("rss", "the game client's memory unreadable")
            rssKb < CHARSELECT_MIN_MB * 1024 -> Wait("small", "the game client's memory ${m(rssKb)} MB < $CHARSELECT_MIN_MB (not at character select yet)")
            rssKb >= AddonSilence.IN_WORLD_MB * 1024 ->
                Wait("big", "the game client's memory ${m(rssKb)} MB >= ${AddonSilence.IN_WORLD_MB} (the world's size)")
            !steady -> Wait("moving", "the game client's memory ${m(rssKb)} MB not steady for ${steadyMs(totalMb) / 1000} s (within ${STEADY_KB / 1024} MB)")
            !signedIn && nowMs - startedAtMs < CHARSELECT_FALLBACK_MS ->
                Wait("login", "not past the login screen yet (${(nowMs - startedAtMs).coerceAtLeast(0) / 1000} s since Play; " +
                    "the fallback at ${CHARSELECT_FALLBACK_MS / 1000} s)")
            // issue 56: the big class always (its MemAvailable is no guide: lmkd took the game with gigabytes "available")
            !big(totalMb) && availKb >= charselectBelowMb(totalMb) * 1024 ->
                Wait("roomy", "free ${m(availKb)} MB >= ${charselectBelowMb(totalMb)} (the world fits)")
            else -> null
        }
    }

    /** the game client's own word on the preload (dsf_pageout_hook.c po_gpre: "DSFPO3 mode=1 installed=0 why=sigurg-ignored") in a
     *  line's words: "the preload says installed 0 (sigurg-ignored)"; null = not that line (pure) */
    fun gpreWords(line: String?): String? {
        val t = line?.trim() ?: return null
        if (!t.startsWith("DSFPO3 ")) return null
        val kv = t.removePrefix("DSFPO3 ").split(' ').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val inst = kv["installed"] ?: return null
        return "the preload says installed $inst (${kv["why"] ?: "?"}), mode ${kv["mode"] ?: "?"}"
    }

    /** [ENV_MODE]'s value in a /proc/<pid>/environ text (NUL-separated), "unset" when absent (pure; only that one variable is read) */
    fun envModeOf(environ: String): String =
        environ.split('\u0000').firstOrNull { it.startsWith("$ENV_MODE=") }?.substringAfter('=') ?: "unset"

    /**
     * "the game client (pid 4242) has no SIGURG handler: preload mapped yes, DSF_PAGEOUT_GAME_MODE=1, the preload says installed 0
     * (sigurg-ignored), mode 1" (pure)
     */
    fun noHandlerWords(pid: Int, mapped: Boolean?, envMode: String?, gpre: String?): String =
        "the game client (pid $pid) has no SIGURG handler: preload mapped ${when (mapped) { true -> "yes"; false -> "no"; null -> "?" }}, " +
            "$ENV_MODE=${envMode ?: "?"}, " + (gpre ?: "no word from the preload")

    /**
     * fix/duo-city-memory (the owner, 2026-12-02: "on the duo I loaded in to stormwind and the same thing happened. 8 seconds then
     * crash"; their graphics "already on the lowest possible everything. we need another solution"; the pick "Build game pageout").
     * Test 1560's mem.txt on the Duo (7398 MB): free memory 957 MB at 20:54:37, 402 MB at 20:54:57 (555 MB gone in 20 s, the game at
     * 3072 MB, swap 5 GB free) and Android's killer (lmkd, under high PSI) took the game about 1 s later at ~400 MB free: the world
     * pass's old trigger (free under half the helpers' trigger, 369 MB there) never came. So on the 8 GB class (the only devices
     * GamePageOut is [on] for: under [ON_BELOW_MB]) a world pass now also starts EARLIER, well above the kill point:
     *  - [EARLY_NUM] / [EARLY_DEN] of the helpers' trigger: free memory under 1.5 x the floor (1108 MB on the Duo, 1078 on an 8 GB Thor);
     *  - a fast fall: free memory down more than [DROP_KB] within [DROP_MS] in the world (a city coming in: Stormwind) while under
     *    [DROP_BELOW_X] x the floor;
     *  - the kernel's own pressure: psi full avg10 at least [PSI_FULL] (%) with free memory under 2 x the floor.
     * Still cold-only, at most [WORLD_PASS_KIB] a pass and sized to the swap ([passCapKib]), at most once per [WORLD_EVERY_MS] and
     * backing off up to [WORLD_MAX_EVERY_MS] when the pages come straight back or nothing is cold, never on a loading screen.
     */
    const val EARLY_NUM = 3L
    const val EARLY_DEN = 2L
    const val DROP_KB = 500L * 1024
    const val DROP_MS = 30_000L
    const val DROP_BELOW_X = 3L
    const val PSI_FULL = 10.0

    /** the early mark (MB) for a device of [totalMb]: 1.5 x the helpers' trigger (pure) */
    fun earlyBelowMb(totalMb: Long): Long = PageOut.floorMb(totalMb) * EARLY_NUM / EARLY_DEN

    /**
     * the world's critical pass is due now (its words), null = not: in the world ([inWorld], not [away] after a logout, no loading
     * screen [loading]), and free memory under half the helpers' trigger, or Android's warning [warnAgoMs] ago (-1 = none) with free
     * memory under the trigger itself. fix/duo-city-memory, the 8 GB class only (under [ON_BELOW_MB]): also under [earlyBelowMb], a
     * fall of free memory of more than [DROP_KB] over the last [DROP_MS] ([dropKb], -1 = unknown) while under [DROP_BELOW_X] x the
     * floor, or psi full avg10 [psiFull] (-1 = unknown) at least [PSI_FULL] under 2 x the floor. fix/duo-kgsl-trigger (the samples
     * of a test build, else -1): the kgsl total up [gpuRiseKb] over [gpuRiseMs] ([GpuRise]) at least [GPU_RISE_KB] within
     * [GPU_RISE_MS], or a 'some' stall [psiSomeMsPerS] ([Stall]) at least [PSI_SOME_MS_PER_S], either under [RISE_BELOW_X] x the floor
     */
    fun criticalWhy(availKb: Long, swapFreeKb: Long, totalMb: Long, warnAgoMs: Long, gameUp: Boolean, inWorld: Boolean, loading: Boolean,
                    away: Boolean, dropKb: Long = -1L, psiFull: Double = -1.0, gpuRiseKb: Long = -1L, gpuRiseMs: Long = -1L,
                    psiSomeMsPerS: Double = -1.0): String? {
        if (!gameUp || !inWorld || loading || away) return null
        if (totalMb <= 0 || availKb < 0) return null                   // the swap: [passCapKib]
        val floor = PageOut.floorMb(totalMb)
        val early = totalMb < ON_BELOW_MB
        return when {
            availKb < floor * 1024 / 2 -> "free ${MemWatch.mb(availKb)} MB < ${floor / 2}"
            warnAgoMs in 0..PageOut.WARN_MS && availKb < floor * 1024 -> "Android's warning, free ${MemWatch.mb(availKb)} MB"
            early && availKb < earlyBelowMb(totalMb) * 1024 -> "early: free ${MemWatch.mb(availKb)} MB < ${earlyBelowMb(totalMb)}"
            early && dropKb > DROP_KB && availKb < floor * DROP_BELOW_X * 1024 ->
                "drop: free fell ${MemWatch.mb(dropKb)} MB in ${DROP_MS / 1000} s to ${MemWatch.mb(availKb)} MB"
            early && psiFull >= PSI_FULL && availKb < floor * 2 * 1024 ->
                "psi full ${"%.2f".format(java.util.Locale.US, psiFull)}, free ${MemWatch.mb(availKb)} MB"
            early && gpuRiseKb >= GPU_RISE_KB && gpuRiseMs in 0..GPU_RISE_MS && availKb < floor * RISE_BELOW_X * 1024 ->
                "gpu rise +${MemWatch.mb(gpuRiseKb)} MB in ${(gpuRiseMs + 500) / 1000} s, free ${MemWatch.mb(availKb)} MB"
            early && psiSomeMsPerS >= PSI_SOME_MS_PER_S && availKb < floor * RISE_BELOW_X * 1024 ->
                "psi some ${Math.round(psiSomeMsPerS)} ms/s, free ${MemWatch.mb(availKb)} MB"
            // issue 56: the big class pages its cold memory out steadily while in the world (paced by the steady limiter, see tick)
            big(totalMb) -> "$STEADY (12 / 16 GB), free ${MemWatch.mb(availKb)} MB"
            else -> null
        }
    }

    /**
     * fix/duo-kgsl-trigger. THE OWNER, 2026-12-03, after the Retroid Pocket Duo's Ironforge low-memory kill: "we really need to build a
     * fix for that. its a critical stopper" and "in game settings are probably not going to be a long term fix. you need to get
     * creative and pioneer this". Test build 1562 fixed the game pass itself (it never ran: Android's linker64 in front of Wine); on
     * 1562 / 1563 the Duo holds ~1.1 - 1.3 GB free in Ironforge, but its graphics memory (kgsl) climbs 1.37 -> ~2.0 GB and the game
     * runs ~20 fps with many 50 ms+ hitches. In its logs kgsl jumps (1366 -> 2007 MB within 5 s) SHORTLY BEFORE free memory collapses,
     * and [criticalWhy] only looked at free memory, the warning, a 30 s fall and psi full avg10 (a 10 s average, read only under 2 x
     * the floor): the kill came faster than any of them. So in a TEST BUILD on the 8 GB class ([sampleFor]), in the world with no
     * loading screen, MemWatch's own kgsl reader (MemWatch.gpuBytesNow, one file) and /proc/pressure/memory's stall counters
     * (MemWatch.psiTextNow, the "total=" microseconds) are sampled every [SAMPLE_MS] into two small rings, and a world pass also starts:
     *  - GPU RISE: the kgsl total up at least [GPU_RISE_KB] within [GPU_RISE_MS] ([GpuRise]) with free memory under [RISE_BELOW_X] x
     *    the helpers' trigger (2217 MB on the Duo) - "gpu rise +641 MB in 5 s, free 1900 MB";
     *  - STALL: the kernel's 'some' memory stall at least [PSI_SOME_MS_PER_S] ms a second over the last [PSI_WINDOW_MS] ([Stall]: the
     *    counters' delta, not a 10 s average) under the same mark - "psi some 140 ms/s, free 1500 MB".
     * Nothing else changes: still cold-only, the world pass's cap sized to the swap ([passCapKib]), the same limiter ([worldGo]: at
     * most once per [WORLD_EVERY_MS], backing off to [WORLD_MAX_EVERY_MS]), never a second pass while one runs, never on a loading
     * screen; a rise answered by a pass starts its window again ([GpuRise.restart]). Release builds and the 12 / 16 GB devices: no
     * sample, so both inputs stay -1 and neither branch can fire.
     */
    const val SAMPLE_MS = 2_000L
    /** MemWatch's 1 s tick jitters: a sample is due this much early, so it is every second tick, never every third */
    const val SAMPLE_SLACK_MS = 250L
    const val GPU_RISE_KB = 150L * 1024
    const val GPU_RISE_MS = 20_000L
    const val RISE_BELOW_X = 3L
    const val PSI_SOME_MS_PER_S = 100.0
    const val PSI_WINDOW_MS = 4_000L
    /** the stall window's give: samples up to [PSI_WINDOW_MS] + this old are kept, and a rate needs at least [PSI_WINDOW_MS] - this */
    const val PSI_SLACK_MS = 1_000L
    /** the 5 s line's "stall ..." part only while the samples are this fresh */
    const val STALL_FRESH_MS = 6_000L

    /** the 2 s world sample runs on a device of [totalMb] in a [testBuild] (pure): the Retroid Pocket Duo ([duo]) of the 8 GB class
     *  only (the int/1564 review: the 8 GB Thors logged an SELinux denial at each kgsl read - MemWatch's 60 s gap - and the pressure
     *  file is read there only at a trim or a relief; every 2 s would bring both back) */
    fun sampleFor(totalMb: Long, testBuild: Boolean, duo: Boolean): Boolean = testBuild && duo && totalMb in 1 until ON_BELOW_MB

    /** a sample is due at [nowMs], the last at [lastMs] (0 = none) (pure) */
    fun sampleDue(nowMs: Long, lastMs: Long): Boolean = lastMs <= 0L || nowMs < lastMs || nowMs - lastMs >= SAMPLE_MS - SAMPLE_SLACK_MS

    /**
     * THE GRAPHICS MEMORY'S RISE over the last [GPU_RISE_MS] (pure): the newest kgsl total less the lowest earlier one in the window,
     * and the time between them; null = fewer than two samples or no rise
     */
    class GpuRise {
        data class Rise(val kb: Long, val ms: Long)
        private val at = ArrayDeque<Pair<Long, Long>>()
        fun add(nowMs: Long, kb: Long) {
            if (kb < 0) return
            at.addLast(nowMs to kb)
            while (at.size > 1 && nowMs - at.first().first > GPU_RISE_MS) at.removeFirst()
        }
        fun rise(): Rise? {
            if (at.size < 2) return null
            val last = at.last()
            val low = at.take(at.size - 1).minByOrNull { it.second } ?: return null
            val kb = last.second - low.second
            return if (kb <= 0) null else Rise(kb, last.first - low.first)
        }
        /** a pass answered the rise: the newest sample is the window's new start */
        fun restart() { val l = at.lastOrNull() ?: return; at.clear(); at.addLast(l) }
        fun reset() = at.clear()
    }

    /**
     * THE KERNEL'S MEMORY STALL TIME (pure): /proc/pressure/memory's 'some' and 'full' totals (microseconds since boot) a sample, and
     * their rise over the last [PSI_WINDOW_MS] as ms of stall per second (us per ms = ms per s); -1 = less than a window's view yet,
     * the counter unknown, or gone backwards (the window starts again)
     */
    class Stall {
        private data class S(val t: Long, val some: Long, val full: Long)
        private val at = ArrayDeque<S>()
        fun add(nowMs: Long, someUs: Long, fullUs: Long) {
            if (someUs < 0) return
            val l = at.lastOrNull()
            if (l != null && (someUs < l.some || (fullUs >= 0 && l.full >= 0 && fullUs < l.full))) at.clear()
            at.addLast(S(nowMs, someUs, fullUs))
            while (at.size > 1 && nowMs - at.first().t > PSI_WINDOW_MS + PSI_SLACK_MS) at.removeFirst()
        }
        private fun rate(v: (S) -> Long): Double {
            if (at.size < 2) return -1.0
            val a = at.first(); val b = at.last()
            val dt = b.t - a.t
            if (dt < PSI_WINDOW_MS - PSI_SLACK_MS) return -1.0
            if (v(a) < 0 || v(b) < 0) return -1.0
            return (v(b) - v(a)).toDouble() / dt
        }
        fun someMsPerS(): Double = rate { it.some }
        fun fullMsPerS(): Double = rate { it.full }
        fun reset() = at.clear()
    }

    /** the 5 s line's part: "stall some 120 full 40 ms/s" ("full ?" without a full counter); "" = no rate (pure) */
    fun stallWords(someMsPerS: Double, fullMsPerS: Double): String {
        if (someMsPerS < 0) return ""
        val full = if (fullMsPerS < 0) "?" else Math.round(fullMsPerS).toString()
        return "stall some ${Math.round(someMsPerS)} full $full ms/s"
    }

    /** a world pass starts now (pure): a reason [why] and the world limiter [limit] due at [nowMs] - every reason, the new ones too,
     *  waits for the same minimum gap and back-off */
    fun worldGo(why: String?, limit: PageOut.Limiter, nowMs: Long): Boolean = why != null && limit.due(nowMs)

    /** the "full avg10" of a "psi some 2.10 full 0.40" note (MemWatch.psiNote), -1 = none (pure) */
    fun psiFullOf(note: String): Double = note.substringAfter(" full ", "").trim().substringBefore(' ').toDoubleOrNull() ?: -1.0

    /**
     * FREE MEMORY'S FALL over the last [DROP_MS] (pure): the highest free memory in the window less the newest sample; -1 = less than
     * the window's worth of samples yet (a fall is only said over a whole window's view, from its start)
     */
    class Drop {
        private val at = ArrayDeque<Pair<Long, Long>>()
        fun add(nowMs: Long, availKb: Long) {
            if (availKb < 0) return
            at.addLast(nowMs to availKb)
            while (at.size > 1 && nowMs - at.first().first > DROP_MS) at.removeFirst()
        }
        fun fallKb(): Long {
            if (at.size < 2) return -1L
            return (at.maxOf { it.second } - at.last().second).coerceAtLeast(0L)
        }
        fun reset() = at.clear()
    }

    /**
     * THE WORLD ENTRY HAS BEGUN DURING A CHARACTER SELECT PASS (pure): the game's private memory [nowKb] has climbed more than
     * [STEADY_KB] above what the pass left it at (its start [beforeKb] less the [sentKb] it sent out). GameLife only knows the world
     * once the add-ons run, after the world entry's loading screen; Enter World pressed during the pass shows here first, as the climb
     * of the world loading, and the pass stops before its next step (never paging during the world entry's burst)
     */
    fun climbing(beforeKb: Long, nowKb: Long, sentKb: Long): Boolean =
        beforeKb >= 0 && nowKb >= 0 && nowKb - (beforeKb - sentKb.coerceAtLeast(0)) > STEADY_KB

    /** the game client's private memory over the last seconds: [steady] when it moved by at most [kb] (default [STEADY_KB]) over
     *  [windowMs] (default [STEADY_MS]) (pure) */
    class Trend(val windowMs: Long = STEADY_MS, val kb: Long = STEADY_KB) {
        private val at = ArrayDeque<Pair<Long, Long>>()
        fun add(nowMs: Long, kb: Long) {
            at.addLast(nowMs to kb)
            while (at.size > 1 && nowMs - at[1].first >= windowMs) at.removeFirst()
        }
        fun steady(nowMs: Long): Boolean {
            if (at.isEmpty() || nowMs - at.first().first < windowMs) return false
            return at.maxOf { it.second } - at.minOf { it.second } <= kb
        }
        /** issue 56 (the world-load hold): the newest sample less the lowest in the window (kB; a fall counts as 0), -1 = less than
         *  [windowMs] watched yet */
        fun riseKb(nowMs: Long): Long {
            if (at.isEmpty() || nowMs - at.first().first < windowMs) return -1L
            return (at.last().second - at.minOf { it.second }).coerceAtLeast(0L)
        }
        fun reset() = at.clear()
    }

    /**
     * THE WORLD-LOAD HOLD (issue 56, the user's pick 2026-12-16 "Wait out the world load (Recommended)": "Hold the in-world memory move
     * until 60-90 s after entering the world and the game's memory is steady (low risk)"). The 12 GB Thors' records: the steady world
     * pass fired on the first world tick, into the world entry's own burst - "07:20:23 pass rss anon 2337 -> 2879 MB; paged 511 MB ...
     * 429 in use", psi full 1.90 at 07:20:26, killed at 07:20:30. Now a STEADY pass (the big class's paced one; never a critical reason:
     * free memory under the marks, Android's warning, the 8 GB class's early triggers) waits after each world entry or return from a
     * loading screen (or a logout) until at least [HOLD_MIN_MS] have passed AND the game client's private memory rose by at most
     * [HOLD_STEADY_KB] over the last [HOLD_STEADY_MS] ([Trend.riseKb]); at [HOLD_MAX_MS] it waits no longer (the old behaviour from
     * there). The character select pass is unchanged.
     */
    const val HOLD_MIN_MS = 60_000L
    const val HOLD_MAX_MS = 180_000L
    const val HOLD_STEADY_MS = 20_000L
    const val HOLD_STEADY_KB = 64L * 1024

    /** why a steady pass waits for the world load now (pure): [sinceMs] since the world (re-)entry, [riseKb] [Trend.riseKb] of the
     *  game client's memory (-1 = not watched for [HOLD_STEADY_MS] yet); null = it may go (steady, or the [HOLD_MAX_MS] ceiling) */
    fun worldHold(sinceMs: Long, riseKb: Long): Wait? = if (!holding(sinceMs, riseKb)) null else when {
        sinceMs < HOLD_MIN_MS -> Wait("early", "${sinceMs.coerceAtLeast(0) / 1000} s since the world < ${HOLD_MIN_MS / 1000}")
        riseKb < 0 -> Wait("unwatched", "the game's memory not watched for ${HOLD_STEADY_MS / 1000} s yet")
        else -> Wait("moving", "the game's memory +${MemWatch.mb(riseKb)} MB in ${HOLD_STEADY_MS / 1000} s")
    }

    /** the hold still on (pure): [worldHold] without building its words (MemWatch's 1 s tick asks this) */
    fun holding(sinceMs: Long, riseKb: Long): Boolean =
        sinceMs < HOLD_MAX_MS && (sinceMs < HOLD_MIN_MS || riseKb < 0 || riseKb > HOLD_STEADY_KB)

    /** what a due world pass does about the world-load hold ([holdStep]) */
    enum class HoldStep { GO, WAIT, END }

    /**
     * a due world pass's [why] against the world-load hold (pure): a critical reason, or the hold over for this world entry
     * ([holdOver]), GOes; a steady one WAITs while [holding] - and while [worldSinceMs] is 0 (not settled in the world by this tick's
     * GameLife flags: the 12-16 review's race, a world entry seen by the reason but not by the settle check, must never fire straight
     * into the world entry's burst); END = the hold ends now (its one line, then the pass). [riseKb] [Trend.riseKb]
     */
    fun holdStep(why: String, holdOver: Boolean, worldSinceMs: Long, nowMs: Long, riseKb: Long): HoldStep = when {
        !why.startsWith(STEADY) || holdOver -> HoldStep.GO
        worldSinceMs == 0L -> HoldStep.WAIT
        holding(nowMs - worldSinceMs, riseKb) -> HoldStep.WAIT
        else -> HoldStep.END
    }

    /** settled in the world (pure): a game run [started], in the world, no loading screen, not logged out - the world-load hold's
     *  clock runs only while this holds; [criticalWhy] with the same flags is never due outside it */
    fun settledIn(started: Long, world: Boolean, loading: Boolean, away: Boolean): Boolean = started != 0L && world && !loading && !away

    /** the hold's one line when it ends (pure): "pageout (game, world hold): the steady pass held for the world load until 74 s since
     *  the world; game +12 MB in 20 s (steady)" - or "(the 180 s ceiling)"; "?" = the game's memory not watched */
    fun holdLine(sinceMs: Long, riseKb: Long): String {
        val rise = if (riseKb < 0) "?" else "+${MemWatch.mb(riseKb)}"
        val end = if (sinceMs >= HOLD_MAX_MS) "the ${HOLD_MAX_MS / 1000} s ceiling" else "steady"
        return "pageout (game, world hold): the steady pass held for the world load until ${sinceMs.coerceAtLeast(0) / 1000} s since the " +
            "world; game $rise MB in ${HOLD_STEADY_MS / 1000} s ($end)"
    }

    /** one thread of the game ([state] from its stat, [cpuTicks] utime + stime, [blocksUrg] SIGURG in its SigBlk) */
    data class Th(val tid: Int, val state: Char, val cpuTicks: Long, val blocksUrg: Boolean)

    /** the thread a request goes to: asleep, not blocking SIGURG, not the main thread, the least CPU; 0 = none: no request at all (a
     *  request is never sent to the process, whose signal the kernel hands to the main thread first) (pure) */
    fun pickThread(pid: Int, ts: List<Th>): Int =
        ts.filter { it.tid != pid && it.state == 'S' && !it.blocksUrg }.minWithOrNull(compareBy<Th>({ it.cpuTicks }, { -it.tid }))?.tid ?: 0

    /** a /proc/<pid>/task/<tid>/stat line: (state, utime + stime) (pure) */
    fun parseStat(line: String): Pair<Char, Long>? {
        val f = line.substringAfterLast(')', "").trim().split(' ')
        if (f.size < 13) return null
        val st = f[0].singleOrNull() ?: return null
        val u = f[11].toLongOrNull() ?: return null; val s = f[12].toLongOrNull() ?: return null
        return st to (u + s)
    }

    /** the status file blocks [sig] (SigBlk) */
    fun blocks(status: List<String>, sig: Int = PageOut.SIGURG): Boolean {
        val hex = status.firstOrNull { it.startsWith("SigBlk:") }?.substringAfter(':')?.trim() ?: return false
        val v = hex.toULongOrNull(16) ?: return false
        return (v shr (sig - 1)) and 1uL == 1uL
    }

    // ---------------------------------------------------------------- the answers and the pass (pure)

    /** a game request's answer (dsf_pageout.h po_gresult) */
    data class GRes(val rc: Int, val op: Char, val probed: Long, val sampledKb: Long, val cold: Long, val inuse: Long, val residentKb: Long,
                    val pagedKb: Long, val backKb: Long, val passKb: Long, val more: Boolean, val ms: Long) {
        companion object { const val OK = 0; const val UNSUPPORTED = 3; const val NOT_CLIENT = 6; const val NO_PASS = 7 }
    }

    /** "DSFPO2 seq=5 rc=0 op=c probed=412 sampled_kb=.. cold=.. inuse=.. resident_kb=.. paged_kb=.. back_kb=.. pass_kb=.. more=1 ms=12" */
    fun parseGRes(line: String, seq: Long): GRes? {
        val t = line.trim()
        if (!t.startsWith("DSFPO2 ")) return null
        val kv = t.removePrefix("DSFPO2 ").split(' ').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        if (kv["seq"]?.toLongOrNull() != seq) return null
        val rc = kv["rc"]?.toIntOrNull() ?: return null
        val op = kv["op"]?.singleOrNull() ?: return null
        fun v(k: String) = kv[k]?.toLongOrNull() ?: -1L
        return GRes(rc, op, v("probed"), v("sampled_kb"), v("cold"), v("inuse"), v("resident_kb"), v("paged_kb"), v("back_kb"),
            v("pass_kb"), kv["more"] == "1", v("ms"))
    }

    enum class Phase(val words: String, val passKib: Int, val maxProbes: Int, val maxCommits: Int) {
        CHARSELECT("charselect", CHARSELECT_PASS_KIB, MAX_PROBES_CHARSELECT, MAX_COMMITS_CHARSELECT),
        WORLD("world-critical", WORLD_PASS_KIB, MAX_PROBES, MAX_COMMITS)
    }

    /** what a pass does next: send [op] with [capKib] after [delayMs], or it is over ([why]) */
    sealed class Step {
        data class Send(val op: Char, val capKib: Int, val delayMs: Long) : Step()
        data class Done(val why: String) : Step()
    }

    /**
     * ONE PASS (pure): 'P' starts it with its cap [capKib] (the preload holds the pass to it), 'p' while the probe says more (at most
     * the phase's maxProbes requests), then after [waitMs] the commits of [REQ_KIB] while the answer says more (at most its
     * maxCommits); the first missing or refused answer ends it. Its sums feed the mem.log line
     */
    class Pass(val phase: Phase, val capKib: Int = phase.passKib,
               val waitMs: Long = if (phase == Phase.CHARSELECT) CHARSELECT_WAIT_MS else WORLD_WAIT_MS) {
        var requests = 0; private set
        var probes = 0; private set
        var commits = 0; private set
        var probed = 0L; private set
        var sampledKb = 0L; private set
        var cold = 0L; private set
        var inuse = 0L; private set
        var pagedKb = 0L; private set
        var backKb = 0L; private set
        var passKb = 0L; private set
        var maxMs = 0L; private set
        var rc = GRes.OK; private set

        fun first(): Step = Step.Send('P', capKib, 0)

        /** the answer [r] to the last [Step.Send] (null = none in time) -> the next step */
        fun next(r: GRes?): Step {
            if (r == null) return Step.Done("no answer")
            requests++
            maxMs = maxOf(maxMs, r.ms)
            if (r.rc != GRes.OK) { rc = r.rc; return Step.Done("rc ${r.rc}") }
            probed = r.probed; passKb = maxOf(passKb, r.passKb)
            sampledKb += r.sampledKb.coerceAtLeast(0); inuse += r.inuse.coerceAtLeast(0)
            if (r.op == 'P') backKb += r.backKb.coerceAtLeast(0)
            return when (r.op) {
                'P', 'p' -> {
                    probes++
                    when {
                        r.more && probes < phase.maxProbes -> Step.Send('p', 0, STEP_GAP_MS)
                        probed <= 0L -> Step.Done("nothing cold to probe")
                        else -> Step.Send('c', REQ_KIB, waitMs)
                    }
                }
                'c' -> {
                    commits++
                    cold += r.cold.coerceAtLeast(0); pagedKb += r.pagedKb.coerceAtLeast(0)
                    if (r.more && commits < phase.maxCommits) Step.Send('c', REQ_KIB, STEP_GAP_MS) else Step.Done("done")
                }
                else -> Step.Done("done")
            }
        }

        /** the memory the pass sent out: the commits' paged pages and the probe's samples */
        val totalKb: Long get() = pagedKb + sampledKb
    }

    /**
     * "pageout (game, charselect, 1, free 3900 MB < 4303): rss anon 1890 -> 1650 MB; paged 240 MB cold-only (probed 512 chunks: 230 cold,
     * 140 in use; samples 16 MB); came back 0 MB; swap used 2100 -> 2340 MB; 11 requests, longest 41 ms" (pure); [threadChanged]: the
     * first idle thread ended during the pass and another one took the rest
     */
    fun passLine(n: Int, why: String, p: Pass, rssBeforeKb: Long, rssAfterKb: Long, swapBeforeKb: Long, swapAfterKb: Long, end: String,
                 threadChanged: Boolean = false, worldS: Long = -1L, passMs: Long = -1L): String {
        fun m(kb: Long) = if (kb < 0) "?" else MemWatch.mb(kb).toString()
        return buildString {
            append("pageout (game, ").append(p.phase.words).append(", ").append(n).append(", ").append(why).append("): ")
            append("rss anon ").append(m(rssBeforeKb)).append(" -> ").append(m(rssAfterKb)).append(" MB")
            append("; paged ").append(m(p.totalKb)).append(" MB cold-only (probed ").append(p.probed).append(" chunks: ")
            append(p.cold).append(" cold, ").append(p.inuse).append(" in use; samples ").append(m(p.sampledKb)).append(" MB)")
            append("; came back ").append(m(p.backKb)).append(" MB")
            append("; swap used ").append(m(swapBeforeKb)).append(" -> ").append(m(swapAfterKb)).append(" MB")
            append("; ").append(p.requests).append(" requests, longest ").append(p.maxMs).append(" ms")
            append("; cap ").append(p.capKib / 1024).append(" MB")
            if (threadChanged) append("; thread re-picked")
            if (end != "done") append("; ").append(end)
            append(timesPart(worldS, passMs, rssBeforeKb, rssAfterKb, p.totalKb))
        }
    }

    /**
     * issue 56 (the kill logging): a pass line's times and the game's own change ([passLine]'s tail, pure): "; 45 s in the world, the
     * pass 8 s: game +542 MB (+1053 with the paged)" - [worldS] since the world's (re-)entry (-1 = not in the world: left out),
     * [passMs] the pass's length (-1 = the whole part left out), the game client's private memory before / after and what the pass sent
     * out (the paged memory added back: how much the game itself took meanwhile)
     */
    fun timesPart(worldS: Long, passMs: Long, rssBeforeKb: Long, rssAfterKb: Long, totalKb: Long): String {
        if (passMs < 0) return ""
        val sb = StringBuilder("; ")
        if (worldS >= 0) sb.append(worldS).append(" s in the world, ")
        sb.append("the pass ").append((passMs + 500) / 1000).append(" s")
        if (rssBeforeKb >= 0 && rssAfterKb >= 0) {
            fun signed(mb: Long) = if (mb >= 0) "+$mb" else "$mb"
            val d = MemWatch.mb(rssAfterKb) - MemWatch.mb(rssBeforeKb)
            sb.append(": game ").append(signed(d)).append(" MB (").append(signed(d + MemWatch.mb(totalKb.coerceAtLeast(0)))).append(" with the paged)")
        }
        return sb.toString()
    }

    /** a pass line's length part (pure): a world pass's [nowMs] less its [startAtMs] (0 = unknown: -1); a character select pass -1,
     *  its line as before ([timesPart] then adds nothing) */
    fun passMsFor(phase: Phase, startAtMs: Long, nowMs: Long): Long = if (phase == Phase.WORLD && startAtMs > 0L) nowMs - startAtMs else -1L

    /** a world pass's net line, [NET_AFTER_MS] after its pass line (pure): "pageout (game, world-critical 3, net after 3 s): net free +240 MB
     *  (MemFree 610 -> 850), paged 47 %; adj 0" - [tail] [worldDiagTail] */
    fun netLine(n: Int, tail: String): String = "pageout (game, ${Phase.WORLD.words} $n, net after ${NET_AFTER_MS / 1000} s): " + tail.removePrefix("; ")

    /** "pageout (game, check after charselect 1): came back 12 MB of 240 MB in 15 s" (pure) */
    fun checkLine(phase: Phase, n: Int, backKb: Long, totalKb: Long, afterMs: Long): String =
        "pageout (game, check after ${phase.words} $n): came back ${MemWatch.mb(backKb.coerceAtLeast(0))} MB of " +
            "${MemWatch.mb(totalKb.coerceAtLeast(0))} MB in ${afterMs / 1000} s"

    // ---------------------------------------------------------------- on the device (MemWatch's thread)

    @Volatile var passes = 0; private set
    @Volatile var pagedKb = 0L; private set
    @Volatile var unsupported = false; private set
    /** passes not run for a nearly full swap ([passCapKib]) */
    @Volatile var skipped = 0; private set
    private var charselectSkipNoted = false
    private var worldSkipNotedAt = 0L
    private var runKey = 0L
    private var charselectDone = false
    /** the game did not answer (or refused) in this run: never asked again in it */
    private var silent = false
    private var pid = 0
    private var pidScanAt = 0L
    private var trend = Trend()
    // issue 56: the world-load hold ([worldHold]): the world's (re-)entry (uptime ms, 0 = not settled in the world), the game's memory
    // since then, the hold over for this entry
    private val worldTrend = Trend(HOLD_STEADY_MS, HOLD_STEADY_KB)
    @Volatile private var worldSince = 0L
    private var holdOver = false
    private val worldLimit = PageOut.Limiter(WORLD_EVERY_MS, WORLD_MAX_EVERY_MS)
    /** issue 56: the big class's steady passes' own pace (a critical reason still uses [worldLimit]) */
    private val steadyLimit = PageOut.Limiter(STEADY_EVERY_MS, STEADY_MAX_EVERY_MS)
    /** the limiter the running world pass answers to */
    private var passLimit: PageOut.Limiter = worldLimit
    private var pass: Pass? = null
    private var passSeq = 0L
    private var checkBackKb = 0L
    // fix/duo-city-memory: why no pass started (mem.log lines; at most [WAIT_LINES] character select ones a game run)
    private val drop = Drop()
    private var waitKey = ""
    private var waitWords = ""
    private var waitSince = 0L
    private var waitLines = 0
    private var charselectSummaryNoted = false
    private var worldWaitNotedAt = 0L
    /** why [clientPid] found none (its last scan), and the no-handler diagnosis made once per pid */
    private var pidWhy = "no game client process of ours yet"
    private var diagPid = 0
    private var diagWords = ""
    /** why [thread] found none */
    private var threadWhy = ""
    // fix/duo-kgsl-trigger: the 2 s world sample (test builds, the 8 GB class; [sampleFor])
    private val gpuRise = GpuRise()
    private val stall = Stall()
    private var sampleAt = 0L
    @Volatile private var stallAt = 0L
    @Volatile private var someNow = -1.0
    @Volatile private var fullNow = -1.0
    /** a test build (the tests' seam) */
    @Volatile internal var testBuild: () -> Boolean = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }
    /** past the login screen (the one app's NativeLogin; the tests' seam) */
    @Volatile internal var signedIn: () -> Boolean = { NativeLogin.pastLogin }

    private fun readLines(f: File): List<String>? = runCatching { f.readLines() }.getOrNull()

    /** the game client of our uid with the preload's handler: its pid, 0 = none (a /proc scan at most every 5 s; [pidWhy] says why) */
    private fun clientPid(now: Long, dir: File): Int {
        if (pid > 0 && File("/proc/$pid/status").isFile) return pid
        pid = 0
        if (now - pidScanAt < 5_000L && pidScanAt != 0L) return 0
        pidScanAt = now
        val me = android.os.Process.myPid(); val uid = android.os.Process.myUid()
        val games = PageOut.gameNames()
        var noHandler = 0
        for (d in File("/proc").listFiles() ?: emptyArray()) {
            val p = d.name.toIntOrNull() ?: continue
            if (p == me) continue
            val st = readLines(File(d, "status")) ?: continue
            if (PageOut.uidOf(st) != uid) continue
            val a = PageOut.args(runCatching { File(d, "cmdline").readText() }.getOrDefault(""))
            val comm = runCatching { File(d, "comm").readText() }.getOrNull()
            if (!client(a, comm, games)) continue
            if (!PageOut.catches(st)) { noHandler = p; continue }
            pid = p; return p
        }
        // fix/duo-city-memory: the game client there without the preload's handler - say why, once per pid (its maps, the one
        // environment variable, the preload's own gpre line)
        pidWhy = if (noHandler <= 0) "no game client process of ours found" else {
            if (diagPid != noHandler) {
                diagPid = noHandler
                val mapped = runCatching { File("/proc/$noHandler/maps").useLines { ls -> ls.any { PageOut.LIB in it } } }.getOrNull()
                val env = runCatching { envModeOf(File("/proc/$noHandler/environ").readText()) }.getOrNull()
                val gpre = gpreWords(runCatching { File(dir, "gpre-$noHandler").readText() }.getOrNull())
                diagWords = noHandlerWords(noHandler, mapped, env, gpre)
            }
            diagWords
        }
        return 0
    }

    private fun rssKb(p: Int): Long = readLines(File("/proc/$p/status"))?.let { PageOut.anonKb(it) } ?: -1L

    private fun thread(p: Int): Int {
        val ts = (File("/proc/$p/task").listFiles() ?: emptyArray()).mapNotNull { d ->
            val tid = d.name.toIntOrNull() ?: return@mapNotNull null
            val s = runCatching { parseStat(File(d, "stat").readText()) }.getOrNull() ?: return@mapNotNull null
            Th(tid, s.first, s.second, blocks(readLines(File(d, "status")) ?: emptyList()))
        }
        val t = pickThread(p, ts)
        if (t <= 0) threadWhy = "no idle thread of the game client (${ts.size} threads, ${ts.count { it.state == 'S' }} asleep, " +
            "${ts.count { it.blocksUrg }} blocking SIGURG)"
        return t
    }

    /** a character select wait: one mem.log line when its kind changes (at most [WAIT_LINES] a game run) */
    private fun noteWait(w: Wait, now: Long) {
        if (w.key != waitKey) {
            waitKey = w.key; waitSince = now
            if (waitLines < WAIT_LINES) { waitLines++; MemWatch.note("pageout (game, charselect): waiting, ${w.words}") }
        }
        waitWords = w.words
    }

    /** a world pass due but not started: one line at most every [WORLD_WAIT_NOTE_MS] */
    private fun noteWorldWait(why: String, block: String, now: Long) {
        if (worldWaitNotedAt != 0L && now - worldWaitNotedAt < WORLD_WAIT_NOTE_MS) return
        worldWaitNotedAt = now
        val l = "pageout (game, world-critical): due ($why) but not started: $block"
        MemWatch.note(l)
        runCatching { DiagLog.event("memory", l.take(600)) }
    }

    /** one 2 s world sample when due: the kgsl total and the stall counters into their rings; the pressure file's text read now
     *  (null = none read this tick), so the tick's psi full needs no second read */
    private fun sampleWorld(now: Long): String? {
        if (!sampleDue(now, sampleAt)) return null
        sampleAt = now
        // the int/1564 review: a reader that fails (MemWatch stops it for good) leaves no stale ring behind - its last rate would
        // otherwise start a pass at every gap
        val g = MemWatch.gpuBytesNow(now)
        if (g != null) gpuRise.add(now, g / 1024) else gpuRise.reset()
        val t = MemWatch.psiTextNow()
        val st = t?.let { MemWatch.psiTotals(it) }
        if (st != null) stall.add(now, st.first, st.second) else stall.reset()
        someNow = stall.someMsPerS(); fullNow = stall.fullMsPerS(); stallAt = if (st != null) now else 0L
        return t
    }

    /** the Retroid Pocket Duo by name ([GameVideoMemory.isDuo]) */
    private val duoDevice: Boolean by lazy {
        runCatching { GameVideoMemory.isDuo("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}") }.getOrDefault(false)
    }

    private fun sampleReset() {
        gpuRise.reset(); stall.reset(); sampleAt = 0L; stallAt = 0L; someNow = -1.0; fullNow = -1.0
    }

    /** MemWatch's 5 s line's part ([stallWords]) while the world sample runs ([STALL_FRESH_MS]), else "" */
    fun stallPart(nowMs: Long): String {
        val at = stallAt
        if (at == 0L || nowMs - at > STALL_FRESH_MS) return ""
        return stallWords(someNow, fullNow)
    }

    private fun swapUsed(): Long = PageOut.swapUsedKb(readLines(File("/proc/meminfo")) ?: emptyList())

    /** MemWatch's 1 s sample with Compress idle memory on and the preload armed ([dir]): a pass when one is due */
    internal fun tick(s: MemWatch.Lmk, h: Handler, dir: File, warnAgoMs: Long) {
        if (unsupported) return
        val started = GameLife.startedAtMs
        if (started != runKey) {                                       // a new game run
            runKey = started; charselectDone = false; silent = false; pid = 0; pidScanAt = 0L; trend = Trend(steadyMs(DeviceTier.totalMb)); checkBackKb = 0L
            charselectSkipNoted = false; worldSkipNotedAt = 0L
            drop.reset(); waitKey = ""; waitWords = ""; waitSince = 0L; waitLines = 0; charselectSummaryNoted = false; worldWaitNotedAt = 0L
            pidWhy = "no game client process of ours yet"; diagPid = 0; diagWords = ""; threadWhy = ""
            sampleReset()
            worldOwnersNoted = false
            worldSince = 0L; holdOver = false; worldTrend.reset()
        }
        // the 12-16 review: GameLife's flags read ONCE a tick - the settle check, the sample, the trigger and its reason all see the
        // same world (a world entry between two reads left the hold's clock unset while the reason was already due)
        val world = GameLife.worldNow; val loading = GameLife.loadingNow; val away = GameLife.awayNow
        // issue 56: the world's (re-)entry - settled in the world, no loading screen, not logged out - starts the world-load hold again
        val settled = settledIn(started, world, loading, away)
        if (!settled) worldSince = 0L
        else if (worldSince == 0L) { worldSince = SystemClock.uptimeMillis(); holdOver = false; worldTrend.reset() }
        // fix/duo-kgsl-trigger: the 2 s world sample, before the pass / silence checks (the line's stall numbers keep coming during a
        // pass); only in the world with no loading screen, in a test build on the 8 GB class - anywhere else the rings start again
        val sampling = settled &&
            sampleFor(DeviceTier.totalMb, runCatching { testBuild() }.getOrDefault(false), duoDevice)
        val psiText = if (sampling) runCatching { sampleWorld(SystemClock.uptimeMillis()) }.getOrNull()
            else { if (sampleAt != 0L) sampleReset(); null }
        if (silent || pass != null || started == 0L) return
        val gameUp = runCatching { LauncherHooks.gameUp() }.getOrDefault(false)
        if (!gameUp) return
        val now = SystemClock.uptimeMillis()
        val inWorld = world
        if (!inWorld) drop.reset()
        if (!inWorld && !charselectDone) {
            val p = clientPid(now, dir)
            if (p <= 0) { noteWait(Wait("pid", pidWhy), now); return }
            val rss = rssKb(p)
            if (rss >= 0) trend.add(now, rss)
            val wall = System.currentTimeMillis()
            val signed = runCatching { signedIn() }.getOrDefault(false)
            val steady = trend.steady(now)
            val why = charselectWhy(s.availKb, s.swapFreeKb, DeviceTier.totalMb, gameUp, started, wall, inWorld, signed, rss, steady, charselectDone)
            if (why == null) {                                          // fix/duo-city-memory: say why (once per kind of wait)
                charselectWait(s.availKb, DeviceTier.totalMb, started, wall, signed, rss, steady)?.let { noteWait(it, now) }
                return
            }
            val cap = passCapKib(Phase.CHARSELECT, s.swapFreeKb)
            if (cap == null) {                                          // the zram nearly full: said once a game run
                if (!charselectSkipNoted) { charselectSkipNoted = true; skipped++; noteSkip(Phase.CHARSELECT, why, s.swapFreeKb) }
                return
            }
            val tid = thread(p)
            if (tid <= 0) { noteWait(Wait("thread", threadWhy), now); return }   // no idle thread now: the next sample tries again
            charselectDone = true
            start(Phase.CHARSELECT, why, cap, p, tid, h, dir)
            return
        }
        if (!inWorld) return
        // fix/duo-city-memory: the world came without a character select pass - the run's one line on why (the last wait)
        if (!charselectDone && !charselectSummaryNoted) {
            charselectSummaryNoted = true
            val l = "pageout (game, charselect): not run in this game run; the last wait: ${waitWords.ifEmpty { "none seen" }}" +
                (if (waitSince > 0L) " (for ${(now - waitSince) / 1000} s)" else "")
            MemWatch.note(l)
            runCatching { DiagLog.event("memory", l.take(600)) }
        }
        // fix/duo-game-owners (test builds, the 8 GB class): the game's owners once at world entry, its loading screen down
        if (!worldOwnersNoted && !loading && runCatching { diagNow() }.getOrDefault(false)) {
            val p = clientPid(now, dir)
            if (p > 0) { worldOwnersNoted = true; noteGameOwners(p, "world entry") }
        }
        drop.add(now, s.availKb)
        val floor = PageOut.floorMb(DeviceTier.totalMb)
        // the kernel's pressure only near the edge (one small read; MemWatch's own, which stops after one failure)
        val psiFull = if (s.availKb !in 0 until floor * 2 * 1024) -1.0
            else if (psiText != null) psiFullOf(MemWatch.psiNote(psiText))          // fix/duo-kgsl-trigger: this tick's sample read it
            else runCatching { psiFullOf(MemWatch.psiNow()) }.getOrDefault(-1.0)
        // fix/duo-kgsl-trigger: the graphics memory's rise and the stall time (both -1 without the test build's sample)
        val rise = if (sampling) gpuRise.rise() else null
        val why = criticalWhy(s.availKb, s.swapFreeKb, DeviceTier.totalMb, warnAgoMs, gameUp, inWorld, loading, away,
            drop.fallKb(), psiFull, rise?.kb ?: -1L, rise?.ms ?: -1L, if (sampling) stall.someMsPerS() else -1.0) ?: return
        // issue 56: a steady pass waits out the world load ([worldHold]); the game's memory watched only while the hold lasts
        if (why.startsWith(STEADY) && !holdOver) {
            val ws = worldSince
            if (ws != 0L) { val hp = clientPid(now, dir); if (hp > 0) { val r = rssKb(hp); if (r >= 0) worldTrend.add(now, r) } }
            val rise = worldTrend.riseKb(now)
            when (holdStep(why, holdOver, ws, now, rise)) {
                HoldStep.WAIT -> return
                HoldStep.END -> {
                    holdOver = true
                    val l = holdLine(now - ws, rise)
                    MemWatch.note(l)
                    runCatching { DiagLog.event("memory", l.take(600)) }
                }
                HoldStep.GO -> Unit
            }
        }
        val limit = if (why.startsWith(STEADY)) steadyLimit else worldLimit   // issue 56: a steady pass keeps its own slower pace
        if (!worldGo(why, limit, now)) return                          // every reason waits for the same gap and back-off
        passLimit = limit
        val cap = passCapKib(Phase.WORLD, s.swapFreeKb)
        if (cap == null) {                                              // the zram nearly full: said at most once a minute
            if (worldSkipNotedAt == 0L || now - worldSkipNotedAt >= 60_000L) { worldSkipNotedAt = now; skipped++; noteSkip(Phase.WORLD, why, s.swapFreeKb) }
            return
        }
        val p = clientPid(now, dir)
        if (p <= 0) { noteWorldWait(why, pidWhy, now); return }
        val tid = thread(p)
        if (tid <= 0) { noteWorldWait(why, threadWhy, now); return }
        gpuRise.restart(); stall.reset()                                // fix/duo-kgsl-trigger: this rise and this stall are answered
        start(Phase.WORLD, why, cap, p, tid, h, dir)
    }

    private fun noteSkip(phase: Phase, why: String, swapFreeKb: Long) {
        val l = skipLine(phase, why, swapFreeKb)
        MemWatch.note(l)
        runCatching { DiagLog.event("memory", l.take(600)) }
    }

    /** the pass may go on: the character select one only before the world and while the game's memory is not climbing (the world
     *  entry under way: [climbing]), the world's only in it with no loading screen up */
    private fun gate(ps: Pass, run: Run): String? {
        if (!runCatching { LauncherHooks.gameUp() }.getOrDefault(false)) return "stopped: the game closed"
        return when (run.phase) {
            Phase.CHARSELECT -> when {
                GameLife.worldNow -> "stopped: in the world"
                climbing(run.rssBefore, rssKb(run.pid), ps.totalKb) -> "stopped: the game's memory is climbing (the world loading)"
                else -> null
            }
            Phase.WORLD -> when {
                GameLife.loadingNow -> "stopped: loading screen"
                !GameLife.worldNow || GameLife.awayNow -> "stopped: out of the world"
                else -> null
            }
        }
    }

    private class Run(val phase: Phase, val why: String, val pid: Int, var tid: Int, val dir: File, val rssBefore: Long, val swapBefore: Long) {
        var threadChanged = false
        /** issue 56: the pass's start (uptime ms) and the seconds since the world's (re-)entry then (-1 = not in the world) */
        var startAt = 0L
        var worldS = -1L
        /** fix/duo-game-owners: MemFree at the start ([diagNow] world passes only; -1 = not read) */
        var freeBefore = -1L
    }

    private fun start(phase: Phase, why: String, capKib: Int, p: Int, tid: Int, h: Handler, dir: File) {
        val ps = Pass(phase, capKib)
        pass = ps
        val run = Run(phase, why, p, tid, dir, rssKb(p), swapUsed())
        run.startAt = SystemClock.uptimeMillis()
        val ws = worldSince
        if (phase == Phase.WORLD && ws != 0L) run.worldS = (run.startAt - ws) / 1000
        // issue 56: the net-free tail on the 12 / 16 GB class too (every build), as on the 8 GB class's test builds ([worldDiagTail])
        if (phase == Phase.WORLD && (runCatching { diagNow() }.getOrDefault(false) || big(DeviceTier.totalMb))) run.freeBefore = memFreeNow()
        send(ps.first(), ps, run, h)
    }

    /** the request's signal to the pass's idle thread; that thread gone (-3, ESRCH): once more to another idle one. 0 = sent */
    private fun signal(run: Run): Int {
        val sent = NativeHeap.pageOutSignalGameNow(run.pid, run.tid)
        if (sent != -3) return sent
        val t = thread(run.pid)
        if (t <= 0 || t == run.tid) return sent
        run.tid = t; run.threadChanged = true
        return NativeHeap.pageOutSignalGameNow(run.pid, t)
    }

    private fun send(step: Step, ps: Pass, run: Run, h: Handler) {
        when (step) {
            is Step.Done -> finish(ps, run, step.why, h)
            is Step.Send -> h.postDelayed({
                runCatching {
                    // a commit or a further probe only while the pass's moment lasts (the start was checked by the trigger itself)
                    val stop = if (step.op == 'P') null else gate(ps, run)
                    if (stop != null) { finish(ps, run, stop, h); return@runCatching }
                    val n = ++passSeq
                    File(run.dir, "gres-${run.pid}").delete()
                    val tmp = File(run.dir, "greq.tmp")
                    tmp.writeText("DSFPO2 $n ${step.op} ${step.capKib}\n")
                    if (!tmp.renameTo(File(run.dir, "greq"))) { finish(ps, run, "stopped: request not written", h); return@runCatching }
                    val sent = signal(run)
                    if (sent != 0) { finish(ps, run, "stopped: signal $sent", h); return@runCatching }
                    await(n, SystemClock.uptimeMillis(), ps, run, h)
                }.onFailure { finish(ps, run, "stopped: ${it.javaClass.simpleName}", h) }
            }, step.delayMs)
        }
    }

    private fun await(n: Long, since: Long, ps: Pass, run: Run, h: Handler) {
        h.postDelayed({
            runCatching {
                val r = runCatching { File(run.dir, "gres-${run.pid}").readText() }.getOrNull()?.let { parseGRes(it, n) }
                if (r == null && SystemClock.uptimeMillis() - since < ANSWER_MS) { await(n, since, ps, run, h); return@runCatching }
                if (r == null) silent = true
                if (r?.rc == GRes.UNSUPPORTED) unsupported = true
                if (r != null && r.rc != GRes.OK) silent = true
                send(ps.next(r), ps, run, h)
            }.onFailure { finish(ps, run, "stopped: ${it.javaClass.simpleName}", h) }
        }, POLL_MS)
    }

    private fun finish(ps: Pass, run: Run, end: String, h: Handler) {
        if (pass !== ps) return
        pass = null
        val now = SystemClock.uptimeMillis()
        passes++; pagedKb += ps.totalKb
        val n = passes
        // the commits' pages only: a pass that sent out its probe's samples and found nothing cold backs off like one that paged nothing
        if (run.phase == Phase.WORLD) passLimit.done(now, ps.pagedKb, ps.backKb + checkBackKb)
        checkBackKb = 0L
        // issue 56: a world pass's times and the game's change ([timesPart]); the character select line as before (no times)
        val l = passLine(n, run.why, ps, run.rssBefore, rssKb(run.pid), run.swapBefore, swapUsed(), end, run.threadChanged,
            run.worldS, passMsFor(run.phase, run.startAt, now))
        // the 12-16 review: the pass line at once, always (a kill within [NET_AFTER_MS] must not lose it)
        MemWatch.note(l)
        runCatching { DiagLog.event("memory", l.take(600)) }
        if (run.phase == Phase.WORLD && run.freeBefore >= 0) {
            // fix/duo-game-owners: [NET_AFTER_MS] later its own short line with the net free memory and the game's oom_score_adj
            // ([netLine]), then (the 8 GB class's test builds) the game's owners after this pass
            h.postDelayed({
                runCatching {
                    val adj = adjOf(runCatching { File("/proc/${run.pid}/oom_score_adj").readText() }.getOrNull())
                    val w = netLine(n, worldDiagTail(run.freeBefore, memFreeNow(), ps.totalKb, adj))
                    MemWatch.note(w)
                    runCatching { DiagLog.event("memory", w.take(600)) }
                    // the owners read stays the 8 GB class's test builds' ([diagOn]): the net line alone on the 12 / 16 GB class
                    if (runCatching { diagNow() }.getOrDefault(false) && File("/proc/${run.pid}/status").isFile) noteGameOwners(run.pid, "after world pass $n")
                }
            }, NET_AFTER_MS)
        }
        if (unsupported) MemWatch.note("pageout: this kernel has no MADV_PAGEOUT; off for this run")
        if (ps.pagedKb <= 0L || silent) return
        // what of it came back: a check that pages nothing, unless a new pass (which measures it itself) began by then
        val total = ps.pagedKb
        h.postDelayed({
            runCatching {
                if (pass != null || passes != n || silent || runKey != GameLife.startedAtMs) return@runCatching
                val m = ++passSeq
                File(run.dir, "gres-${run.pid}").delete()
                val tmp = File(run.dir, "greq.tmp")
                tmp.writeText("DSFPO2 $m k 0\n")
                if (!tmp.renameTo(File(run.dir, "greq")) || signal(run) != 0) return@runCatching
                h.postDelayed({
                    runCatching {
                        val r = File(run.dir, "gres-${run.pid}").readText().let { parseGRes(it, m) } ?: return@runCatching
                        if (r.rc != GRes.OK) return@runCatching
                        checkBackKb += r.backKb.coerceAtLeast(0)
                        val c = checkLine(run.phase, n, r.backKb, total, CHECK_AFTER_MS)
                        MemWatch.note(c)
                        runCatching { DiagLog.event("memory", c.take(600)) }
                    }
                }, ANSWER_MS)
            }
        }, CHECK_AFTER_MS)
    }

    // ---------------------------------------------------------------- fix/duo-game-owners (test builds, the 8 GB class): diagnostics only

    /**
     * WHO HOLDS THE GAME CLIENT'S MEMORY, AND WHAT A WORLD PASS REALLY RETURNS (fix/duo-game-owners, diagnostics only; nothing here
     * changes what a pass does). The owner, 2026-12-03, after the Retroid Pocket Duo's Ironforge low-memory kill: "we really need to
     * build a fix for that. its a critical stopper" and "in game settings are probably not going to be a long term fix. you need to get
     * creative and pioneer this". Test build 1562 fixed the game pageout (it had never run: Android's linker64 in front of Wine); on
     * 1562 / 1563 the Duo now holds ~1.1 - 1.3 GB free in Ironforge, but graphics (kgsl) memory still climbs 1.37 -> ~2.0 GB and the game
     * runs ~20 fps with many 50 ms+ hitches. The next levers have to be sized first, so in a TEST BUILD (ThirdPartyAddons.testBuild())
     * on the 8 GB CLASS only (under [ON_BELOW_MB]; release builds and the 12 / 16 GB devices exactly as before):
     *  - at world entry and after each completed world pass, the game client's own memory map (/proc/<pid>/smaps: the same uid, the app
     *    already reads its maps and status) summed by kind of owner, Rss + Swap per mapping ([gameOwners], [gameOwnersLine]):
     *    "game owners (rss+swap MB): anon 1400, scudo 300, anon r-x 120, anon r-- 40, file 380, kgsl-mapped 210, other 30; 9120 maps in
     *    180 ms (world entry)"; bounded ([GAME_OWNERS_MAX_MAPS] maps, [GAME_OWNERS_MAX_MS] ms; "stopped at ..." says so);
     *  - on each world pass's line ([worldDiagTail]): "; net free +240 MB (MemFree 610 -> 850), paged 47 %; adj 0": MemFree before the
     *    pass vs [NET_AFTER_MS] after it, as a share of the MB paged (how much real RAM the zram gives back), and the game client's
     *    oom_score_adj - since the 12-16 review its own line ([netLine]) [NET_AFTER_MS] after the pass line, which is written at once.
     * The smaps read walks the game's mappings (the kernel takes its mmap lock for reading per few mappings): a handful of reads a
     * session, test builds only.
     */
    const val GAME_OWNERS_MAX_MAPS = 40_000
    const val GAME_OWNERS_MAX_MS = 600L
    const val NET_AFTER_MS = 3_000L

    /** the diagnostics above run: a test build on the 8 GB class (pure) */
    fun diagOn(testBuild: Boolean, totalMb: Long): Boolean = testBuild && totalMb in 1 until ON_BELOW_MB

    /** the kinds of a "game owners" line, in its order */
    val GAME_KINDS = listOf("anon", "scudo", "anon r-x", "anon r--", "file", "kgsl-mapped", "other")

    /**
     * one mapping of the game -> its kind (pure): [perms] "rw-p", [rawName] the smaps header's name (empty = unnamed).
     * "/dev/kgsl-3d0" kgsl-mapped; "[anon:scudo:...]" scudo; unnamed or any other "[anon:...]": rw -> anon, private r-x -> anon r-x,
     * private r-- -> anon r--; a file (a path, not a device, memfd or dmabuf) file; the rest ([heap], [stack], guard pages, ashmem,
     * memfd, dmabuf, other devices) other
     */
    fun gameKind(perms: String, rawName: String): String {
        val n = rawName.trim()
        val anonymous = n.isEmpty() || n.startsWith("[anon:")
        val priv = perms.getOrNull(3) == 'p'
        return when {
            n.startsWith("/dev/kgsl") -> "kgsl-mapped"
            n.startsWith("[anon:scudo:") || n == "[anon:scudo]" -> "scudo"
            anonymous && perms.startsWith("rw") -> "anon"
            anonymous && priv && perms.startsWith("r-x") -> "anon r-x"
            anonymous && priv && perms.startsWith("r--") -> "anon r--"
            anonymous -> "other"
            n.startsWith("/dev/") || n.startsWith("/memfd:") || n.startsWith("/dmabuf") || n.startsWith("dmabuf") -> "other"
            n.startsWith("/") -> "file"
            else -> "other"
        }
    }

    /** the game's owners: kB per [GAME_KINDS] kind, the maps read, and why the read stopped early (null = the whole map) */
    data class GameOwners(val kb: Map<String, Long>, val maps: Int, val stopped: String?)

    private val SMAPS_HEAD = Regex("^[0-9a-f]+-[0-9a-f]+ ")
    private val WS = Regex("\\s+")

    /**
     * /proc/<pid>/smaps' lines -> Rss + Swap per kind ([gameKind]) (pure; the header the same as MemWatch.owners reads for DS Forever's
     * own map, Pss there, Rss + Swap here: what the game holds, shared or not). Bounded: at most [maxMaps] mappings, and [timeUp] asked
     * every 64 mappings (true = stop). null = no mapping read
     */
    fun gameOwners(lines: Sequence<String>, maxMaps: Int = GAME_OWNERS_MAX_MAPS, timeUp: () -> Boolean = { false }): GameOwners? {
        val kb = LinkedHashMap<String, Long>().apply { GAME_KINDS.forEach { put(it, 0L) } }
        var cur: String? = null
        var maps = 0
        var stopped: String? = null
        for (l in lines) {
            if (SMAPS_HEAD.containsMatchIn(l)) {
                if (maps >= maxMaps) { stopped = "the $maxMaps maps limit"; break }
                if (maps > 0 && maps % 64 == 0 && timeUp()) { stopped = "the time limit"; break }
                // "start-end perms offset dev inode   name": the name is everything after the 5th field (may hold spaces)
                val f = l.split(WS, limit = 6)
                cur = gameKind(f.getOrNull(1).orEmpty(), f.getOrNull(5).orEmpty()); maps++
                continue
            }
            val c = cur ?: continue
            if (l.startsWith("Rss:") || l.startsWith("Swap:")) {
                val v = l.substringAfter(':').trim().split(WS).firstOrNull()?.toLongOrNull() ?: continue
                kb[c] = (kb[c] ?: 0L) + v
            }
        }
        if (maps == 0) return null
        return GameOwners(kb, maps, stopped)
    }

    /**
     * "game owners (rss+swap MB): anon 1400, scudo 300, anon r-x 120, anon r-- 40, file 380, kgsl-mapped 210, other 30; 9120 maps in
     * 180 ms (after world pass 3)" (+ "; stopped at the time limit" before the reason when the read ended early) (pure)
     */
    fun gameOwnersLine(o: GameOwners, ms: Long, why: String): String = buildString {
        append("game owners (rss+swap MB): ")
        append(GAME_KINDS.joinToString(", ") { "$it ${MemWatch.mb(o.kb[it] ?: 0L)}" })
        append("; ").append(o.maps).append(" maps in ").append(ms).append(" ms")
        if (o.stopped != null) append("; stopped at ").append(o.stopped)
        if (why.isNotEmpty()) append(" (").append(why).append(')')
    }

    /** /proc/meminfo's MemFree (kB), -1 = unreadable (pure) */
    fun memFreeKb(meminfo: List<String>): Long =
        meminfo.firstOrNull { it.startsWith("MemFree:") }?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull() ?: -1L

    /** an oom_score_adj file's text -> its value, null = unreadable (pure) */
    fun adjOf(text: String?): Int? = text?.trim()?.toIntOrNull()

    /**
     * the world pass line's tail (pure): "; net free +240 MB (MemFree 610 -> 850), paged 47 %; adj 0" - MemFree [freeBeforeKb] before
     * the pass and [freeAfterKb] [NET_AFTER_MS] after it, the gain as a share of [pagedKb] (what the pass sent out); "?" for what was
     * unreadable, "-" for the share when nothing was paged
     */
    fun worldDiagTail(freeBeforeKb: Long, freeAfterKb: Long, pagedKb: Long, adj: Int?): String {
        fun m(kb: Long) = if (kb < 0) "?" else MemWatch.mb(kb).toString()
        val known = freeBeforeKb >= 0 && freeAfterKb >= 0
        val netMb = if (known) MemWatch.mb(freeAfterKb) - MemWatch.mb(freeBeforeKb) else 0L
        val net = if (!known) "?" else if (netMb >= 0) "+$netMb" else "$netMb"
        val share = if (!known || pagedKb <= 0L) "-" else Math.round(netMb * 100.0 / (pagedKb / 1024.0)).toString()
        return "; net free $net MB (MemFree ${m(freeBeforeKb)} -> ${m(freeAfterKb)}), paged $share %; adj ${adj ?: "?"}"
    }

    /** the diagnostics now ([diagOn]: this build, this device; the tests' seam) */
    @Volatile internal var diagNow: () -> Boolean = { diagOn(runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false), DeviceTier.totalMb) }
    private var worldOwnersNoted = false

    private fun memFreeNow(): Long = memFreeKb(readLines(File("/proc/meminfo")) ?: emptyList())

    /** the game client's owners line into mem.log (this watch's thread), bounded ([GAME_OWNERS_MAX_MAPS], [GAME_OWNERS_MAX_MS]) */
    private fun noteGameOwners(p: Int, why: String): Boolean {
        val t0 = SystemClock.uptimeMillis()
        val o = runCatching {
            File("/proc/$p/smaps").useLines { gameOwners(it) { SystemClock.uptimeMillis() - t0 > GAME_OWNERS_MAX_MS } }
        }.getOrNull() ?: return false
        val l = gameOwnersLine(o, SystemClock.uptimeMillis() - t0, why)
        MemWatch.note(l)
        runCatching { DiagLog.event("memory", l.take(600)) }
        return true
    }

    /** the problem report's part: "; WoW (cold only): 2 passes, 400 MB paged" (+ ", 1 skipped (swap nearly full)") (pure) */
    fun reportPart(armed: Boolean, n: Int, kb: Long, gameOn: Boolean = on, skips: Int = skipped): String =
        if (!armed) "" else if (!gameOn) "; WoW: not paged (12 / 16 GB device or off)"
        else "; WoW (cold only): $n passes, ${MemWatch.mb(kb)} MB paged" + (if (skips > 0) ", $skips skipped (swap nearly full)" else "")
}
