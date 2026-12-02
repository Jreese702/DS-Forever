package com.jrees.wowcompanion

import java.io.File

/**
 * ICONS ASKED FOR IN GAME, BUILT IN GAME ON THE 16 GB THORS (issue 654, the owner's ruling 2026-12-02, "16 GB: build in play": "on 16 GB
 * Thors only ... also build the icons that are ASKED FOR while the game runs (on demand, small batches, low priority thread, paused
 * while the game is loading/entering world or memory is low - reuse MemWatch/PlayGate signals), so a player in game stops seeing
 * question marks. Everything else keeps pausing while the game runs").
 *
 * A Thor Max report: the game ran 11 minutes with the spellbook open, and the icons it asked for were built 1 s after the game closed
 * (every art step pauses while the game runs, PlayGate.artMustPause), so the bottom screen drew WoW's question mark the whole session.
 * Now, on [DeviceTier.playIconsModel] alone, an icon in no pack ([Icons.get]) is queued here ([ask]); the art worker, parked for the
 * game, takes a batch ([BATCH], newest first: the room open now) once [GATHER_MS] passed since the first ask and [GAP_MS] since the last
 * pass, opens the game files for it alone (ArtHarvest.asksPass: its one background thread, the world-map-beside pass's stops), writes a
 * small pack in [DIR] that [Icons] reads beside the all-icons packs, and closes the files again (the pause's relief). The full icons
 * step still rebuilds icons.pak once the game has closed (every asked icon is a requirement already, IconRequirements); that stamp
 * drops these packs ([folded]).
 *
 * The gates ([reason], pure): in the world, no loading screen, [PlayGate.BESIDE_CALM_MS] after the world entry / a load / a logout's
 * return (the world map's calm), out of a fight (only to open), Android never warned running-low in this game
 * ([MemWatch.pressureSince]), MemAvailable at least IndoorIdle.Beside's 16 GB numbers ([OPEN_MIN_MB] to open, [RUN_MIN_MB] while it
 * builds), and never beside the indoor maps' own open game files. At most [MAX_PACKS] packs until the icons step folds them in.
 */
internal object IconAsks {
    /** icons per pass (a few seconds of one background thread; the open itself is CascLib's ~5 s) */
    const val BATCH = 40
    /** icons waiting at most (more asks wait for the icons step after the game) */
    const val MAX_QUEUE = 240
    /** after the first ask, the room's other icons gather this long (a bag page asks for 40 within a frame or two) */
    const val GATHER_MS = 3_000L
    /** between two passes in a game: each opens the game files (CascLib's index tables, +500-630 MB native for the pass) */
    const val GAP_MS = 60_000L
    /** asked packs kept at most until the icons step folds them in (then the asks wait for the game to close) */
    const val MAX_PACKS = 12
    /** the asked packs' folder under the art root (WCI1, as icons.pak) */
    const val DIR = "icons_asked"
    /** MemAvailable (MiB) to open the game files beside the game / to go on building (IndoorIdle.Beside's 16 GB numbers) */
    val OPEN_MIN_MB = IndoorIdle.Beside.OPEN_MIN shr 20
    val RUN_MIN_MB = IndoorIdle.Beside.RUN_MIN shr 20

    /** why a pass may not run now (terse: the log and mem.log); null = it may */
    const val NOT_MODEL = "not a 16 GB Thor"
    const val GAME_CLOSED = "the game is closed (the icons step builds them)"
    const val INDOOR_FILES = "waiting: the indoor maps hold the game files"
    const val FAILED = "the game files did not open in this game"
    const val FULL = "asked packs full until the game closes"
    const val STREAMING = "streaming (the game is on the PC)"

    /**
     * The gate, pure (the tests). [model]: [DeviceTier.playIconsModel]; [gameUp]: the game screen is up on THIS device (not a launch
     * still under way, not streaming); [inWorld] / [loading] / [calmMs]: GameLife; [fight]: the player fights (only the open waits);
     * [pressure]: Android warned running-low in this game; [memMb]: MemAvailable (null = unreadable: not opened); [filesOpen]: this pass
     * holds the game files (the lower run threshold, and a fight no longer stops it); [indoorFiles]: the indoor maps' builder holds its
     * own; [failed]: an open failed in this game; [packs]: asked packs on the device.
     */
    fun reason(model: Boolean, gameUp: Boolean, streaming: Boolean, inWorld: Boolean, loading: Boolean, calmMs: Long, fight: Boolean,
               pressure: Boolean, memMb: Long?, filesOpen: Boolean, indoorFiles: Boolean, failed: Boolean, packs: Int): String? = when {
        !model -> NOT_MODEL
        streaming -> STREAMING
        !gameUp -> GAME_CLOSED
        !inWorld || loading || calmMs < PlayGate.BESIDE_CALM_MS -> PlayGate.PAUSED_LOADING
        pressure -> PlayGate.PAUSED_MEMORY
        memMb == null || memMb < (if (filesOpen) RUN_MIN_MB else OPEN_MIN_MB) -> PlayGate.PAUSED_MEMORY
        filesOpen -> null
        fight -> PlayGate.PAUSED_FIGHT
        indoorFiles -> INDOOR_FILES
        failed -> FAILED
        packs >= MAX_PACKS -> FULL
        else -> null
    }

    /**
     * The asks (pure: the clock is the caller's). [ask] keeps each id once ([MAX_QUEUE] at most; one already tried in this build is not
     * asked again: an icon the game's files lack would ask on every frame); [due] = something waits, gathered, and the gap since the
     * last pass is over; [take] = up to [BATCH], the newest first, marked tried.
     */
    class Queue(private val cap: Int = MAX_QUEUE, private val batch: Int = BATCH, private val gatherMs: Long = GATHER_MS,
                private val gapMs: Long = GAP_MS) {
        private val waiting = LinkedHashSet<Int>()
        private val tried = HashSet<Int>()
        private var firstAt = 0L
        private var passAt = Long.MIN_VALUE / 2

        /** true = newly queued (the caller nudges the worker on the first one) */
        @Synchronized fun ask(id: Int, now: Long): Boolean {
            if (id <= 0 || id in tried || id in waiting || waiting.size >= cap) return false
            if (waiting.isEmpty()) firstAt = now
            waiting.add(id)
            return true
        }

        @Synchronized fun due(now: Long): Boolean = waiting.isNotEmpty() && now - firstAt >= gatherMs && now - passAt >= gapMs

        /** the batch for a pass at [now]; [has]: already in a pack (dropped, not built) */
        @Synchronized fun take(now: Long, has: (Int) -> Boolean = { false }): List<Int> {
            passAt = now
            val out = ArrayList<Int>(batch)
            for (id in waiting.toList().asReversed()) {          // (never JDK 21's SequencedCollection.reversed: API 35 only)
                if (out.size >= batch) break
                if (!has(id)) out.add(id)
            }
            val gone = waiting.filter { it in out || has(it) }
            waiting.removeAll(gone.toSet()); tried.addAll(gone)
            firstAt = now
            return out
        }

        /** a pass stopped before its pack was written (a loading screen, low memory): its batch waits again, untried */
        @Synchronized fun giveBack(ids: Collection<Int>) {
            tried.removeAll(ids.toSet())
            for (id in ids) if (id > 0 && id !in waiting && waiting.size < cap) { if (waiting.isEmpty()) firstAt = passAt; waiting.add(id) }
        }

        @Synchronized fun size(): Int = waiting.size
        @Synchronized fun tried(id: Int): Boolean = id in tried
        /** the icons step folded every asked icon into icons.pak (or a new build): start again */
        @Synchronized fun clear() { waiting.clear(); tried.clear(); firstAt = 0L; passAt = Long.MIN_VALUE / 2 }
    }

    /** a pack's name: the game build's hash (another build's packs go at the next pass) and its number */
    fun packName(build: String, n: Int): String = "%08x-%03d.pak".format(build.hashCode(), n)
    fun ofBuild(name: String, build: String): Boolean = name.startsWith("%08x-".format(build.hashCode())) && name.endsWith(".pak")
    /** the next free number among [names] (this build's) */
    fun nextNumber(names: Collection<String>): Int = (names.mapNotNull { it.substringAfter('-').removeSuffix(".pak").toIntOrNull() }.maxOrNull() ?: -1) + 1

    // ------------------------------------------------------------------ the live side

    val queue = Queue()
    /** the game ([GameLife.startedAtMs]) whose open failed: no more passes in it */
    @Volatile var failedFor = -1L
    /** the model, read again every [MODEL_EVERY_MS] (Icons.get asks it on every missing icon it draws) */
    private const val MODEL_EVERY_MS = 10_000L
    @Volatile private var modelAt = Long.MIN_VALUE / 2
    @Volatile private var modelOk = false
    fun modelNow(now: Long = System.currentTimeMillis()): Boolean {
        if (now - modelAt >= MODEL_EVERY_MS) { modelOk = runCatching { DeviceTier.playIconsModel() }.getOrDefault(false); modelAt = now }
        return modelOk
    }

    /** an icon in no pack was drawn ([Icons.get]): queued on the 16 GB Thor Max only; the first one nudges the art worker */
    fun ask(id: Int) {
        val now = System.currentTimeMillis()
        if (!modelNow(now)) return
        if (queue.ask(id, now) && queue.size() == 1) runCatching { IconRequirements.nudge() }
    }

    /** MemAvailable, read at most every second (a pass asks at each icon) */
    @Volatile private var memAt = Long.MIN_VALUE / 2
    @Volatile private var memMb: Long? = null
    private fun memNow(now: Long): Long? {
        if (now - memAt >= 1_000L) { memMb = GameLife.memAvailableMiB(); memAt = now }
        return memMb
    }

    /** [reason] from the live state ([filesOpen]: a pass holds the game files now) */
    fun reasonNow(filesOpen: Boolean, packs: Int): String? {
        val now = System.currentTimeMillis()
        return reason(model = modelNow(now), gameUp = runCatching { LauncherHooks.gameUp() }.getOrDefault(false),
            streaming = PlayGate.streamingNow(), inWorld = GameLife.worldNow, loading = GameLife.loadingNow, calmMs = GameLife.calmMs(now),
            fight = runCatching { AllIcons.busy() }.getOrDefault(false), pressure = MemWatch.pressureSince(GameLife.startedAtMs),
            memMb = memNow(now), filesOpen = filesOpen, indoorFiles = IndoorSchedulerStep.holdsFiles(),
            failed = failedFor == GameLife.startedAtMs, packs = packs)
    }

    /** a pass is due now: asks gathered and the gate open (the parked worker asks it every few seconds) */
    fun dueNow(packs: () -> Int): Boolean = queue.due(System.currentTimeMillis()) && reasonNow(filesOpen = false, packs = packs()) == null

    /** the asked packs in [dir] */
    fun packs(dir: File): List<File> = dir.listFiles { f -> f.name.endsWith(".pak") }?.sortedBy { it.name }.orEmpty()

    /** the icons step is stamped: icons.pak holds every asked icon now; the asked packs and the tried list go */
    fun folded(dir: File?) {
        queue.clear()
        dir?.let { d -> packs(d).forEach { it.delete() } }
    }
}
