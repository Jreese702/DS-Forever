package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * THE ART HARVEST (the user 2026-10-09: "can we scrape the assets that we use from the game files before launching?" -> "Phase 1 now,
 * interiors next", "Mostly before Play"): the APK carries NO game-derived art; the first run builds it from the user's own game files
 * ([GameFiles]) into the app's PRIVATE storage ([root]), from OUR recipes (assets/harvest/<step>.json: fileDataIDs, rects, names - our
 * data, not the game's). Each [Step] has an id and a version; a stamp (root/stamp.json) remembers the game build each step was made from,
 * so a game update (or a new recipe version) rebuilds only the steps it touches.
 *
 * The six art steps, including minimap tiles, are required before Play. Completion is checked against the active game build. The 7th,
 * interiors ([IndoorSchedulerStep], Phase 2), is OPTIONAL and DETACHED: it runs on its own thread, never touches [state], so it never
 * blocks Play, and stamps itself per game build when every building is done.
 *
 * THE OWNERS write the steps (UI Art: kit / fonts / cast / bags / minimap kit / home pieces / icons.pak; Map: world-map set, poi icons,
 * minimap tiles) against [Job]; Home owns this file, the reader and the launcher's screen. A step registers in [STEPS] (one line).
 */
object ArtHarvest {
    private const val TAG = "WCHARVEST"

    /** one piece of the harvest */
    interface Step {
        /** the stamp key and the recipe's name (assets/harvest/<id>.json when it has one) */
        val id: String
        /** bump when the recipe or the step's code changes what it writes: the step runs again once */
        val version: Int
        /** true = before Play, behind the progress screen; false = in the background after */
        val beforePlay: Boolean
        /** a rough share of the whole run, for the progress bar (e.g. the number of files it writes) */
        val weight: Int
        /**
         * true = the harvest calls [begin] instead of [run]: it only starts the step's own thread and returns at once; the harvest
         * neither waits for it, nor stamps it, nor shows it in [state] (the step reports on its own and calls [markDetachedDone]
         * when it has finished for this build)
         */
        val detached: Boolean get() = false
        fun begin(ctx: Context) { error("$id is not a detached step") }
        /**
         * the step's own inputs beyond the game build (2026-11-23: the interiors step's builder, the wmominimap step's interiors roots):
         * a stamp whose "inputs" differ is stale, and the fingerprint shortcut never re-stamps it. null = the build and version only
         */
        fun inputs(ctx: Context, build: String): String? = null
        /** a detached step's thread asked to end at its next yield point (the game folder moved to another build: [restart]) */
        fun stopDetached() {}
        fun run(job: Job)
    }

    /** what a step works with: the game's files, the output folder, its recipe and the progress line */
    class Job internal constructor(val ctx: Context, val game: GameFiles, val out: File, private val stepId: String,
                                   private val onProgress: (Float, String) -> Unit,
                                   private val stop: () -> Unit = {}, private val asked: () -> Boolean = { false }) {
        var inputKey: String? = null
        /** #35 #36 #38 review (2026-11-11): this is the step's last try in this run (HarvestRetry): a failed download is kept degraded now */
        var lastTry: Boolean = true
        /** this step's recipe (assets/harvest/<id>.json), or an empty object */
        fun recipe(name: String = stepId): JSONObject = runCatching {
            ctx.assets.open("harvest/$name.json").use { JSONObject(it.readBytes().toString(Charsets.UTF_8)) }
        }.getOrElse { JSONObject() }

        /** [done] of [total] in this step, and what is being made (shown under the bar) */
        fun progress(done: Int, total: Int, what: String = "") = onProgress(if (total > 0) done.toFloat() / total else 0f, what)

        /**
         * Issues #207 #203 #212 #200 #208 (1.0.27, 8 GB Thors killed for memory): a background step reported only once per zone, so the
         * "never beside the game" pause ([checkStop], run from each report) trailed the game's start by up to ~35 s with the game files
         * open (native ~450 MB) while the game grew to ~1.9 GB. A step calls this before EACH heavy read (a tile, a picture): the same
         * report, at the same place of the bar ([done] of [total]), so the pause comes within one read.
         */
        fun yieldPoint(done: Int, total: Int, what: String = "") = progress(done, total, what)

        /**
         * MEMORY RELIEF 2 (the user's picks, 2026-11-14: "STOP ART WORK SOONER: when Play is pressed, a running background art step lets
         * go of the game files within one file (check per file / per download batch, not per pack; #254 kept ~470 MB for 39 s)"): #254's
         * all-icons step reported once per PACK (1000 icons, ~40 s on a Thor), so the launch waited that long with the game files open.
         * [checkpoint]: the same stop as a report (the pause for the game, the update, a required step due) without touching the bar,
         * cheap enough for every file; it acts only on the art run's own thread (elsewhere nothing: a pool thread never throws the pause,
         * #138). [letGoAsked]: the run is asked to let go now, on ANY thread (cheap): a step's pool threads stop taking files, and the
         * run's own thread then stops at its next [checkpoint].
         */
        fun checkpoint() = stop()
        fun letGoAsked(): Boolean = asked()

        /**
         * RESUME (issue #11, 1.0.9: "stuck on 68% EPL, then reopened stuck on 8% EPL"): the parts of this step finished for THIS game
         * build, kept across a restart so a reopened app goes on where it stopped; forgotten when the step is stamped done (or for
         * another build).
         */
        private val resume by lazy { ResumeList(File(out, ".resume/$stepId-${game.buildKey.ifEmpty { "nobuild" }}.txt")) }
        fun finished(part: String): Boolean = resume.finished(part)
        fun markFinished(part: String) = resume.markFinished(part)

        fun file(rel: String): File = File(out, rel).also { it.parentFile?.mkdirs() }
        fun writeBytes(rel: String, b: ByteArray) = atomic(file(rel)) { it.write(b) }
        fun writePng(rel: String, bmp: Bitmap) = atomic(file(rel)) { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        @Suppress("DEPRECATION")
        fun writeWebp(rel: String, bmp: Bitmap, quality: Int) = atomic(file(rel)) {
            val fmt = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            bmp.compress(fmt, quality, it)
        }

        private fun atomic(f: File, w: (FileOutputStream) -> Unit) {
            val tmp = File(f.path + ".part")
            FileOutputStream(tmp).use(w)
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    /** every step, in the order they run (owners add theirs here) */
    val STEPS: List<Step> by lazy {
        // AllIconsStep before Play, right after the kit's own icons (2026-11-04: every icon ready before the game starts)
        // issues #243 #262 #263 #264 (1.0.29: "the world map pictures wont load", "Maps just will not download", "i cant see my map"):
        // since 1.0.17 all-icons is background work, but it kept its old place AHEAD of the maps. With the background art paused
        // while the game runs (PlayGate, every Thor since 1.0.25), the maps waited for all ~30,000 icons (31 packs) in the few
        // game-closed minutes, and every report showed "allicons running, worldmap / minimap never stamped" hours after the install.
        // The maps go first now ([mapsFirst]); an icon not packed yet is still asked for on its own (IconRequirements)
        // 1525: the indoor maps' carry-over after a game update right after the maps ([carryAfterMaps])
        // issue 654 (the owner's ruling 2026-12-02, "16 GB: build in play"): the all-icons packs go ahead of Home's map ([iconsBeforeHomeMap])
        // fix/atlas-ready (the user's pick 2026-12-08, "Clear message + run it first"): the dungeon read first of the background art ([dungeonsFirst])
        // 1616 (the user's "Yes, build it": the game's own dungeon maps): their step right after the world map ([dungeonMapsAfterWorld])
        dungeonMapsAfterWorld(dungeonsFirst(carryAfterMaps(iconsBeforeHomeMap(mapsFirst(listOf<Step>(KitSteps.Kit, KitSteps.Cast, KitSteps.Icons, AllIconsStep) + MapHarvestSteps.STEPS + IndoorSchedulerStep) { it.id }) { it.id },
            IndoorCarryStep) { it.id }) { it.id }) { it.id }
    }

    /**
     * THE GAME'S DUNGEON MAPS AFTER THE WORLD MAP (1616; the user: "Can't we just use the in game map files???", then "Yes, build it"):
     * [DungeonMapStep] goes right after the world map and before the indoor maps (the carry-over and the bake), the brief's order; the
     * dungeon names' read stays first ([dungeonsFirst]). Pure, for the tests; nothing moves when either is missing.
     */
    internal fun <T> dungeonMapsAfterWorld(steps: List<T>, id: (T) -> String): List<T> {
        val d = steps.indexOfFirst { id(it) == DungeonMapStep.ID }
        val world = steps.indexOfFirst { id(it) == MAPS_FIRST.first() }
        if (d < 0 || world < 0) return steps
        val rest = steps.filterIndexed { i, _ -> i != d }
        val at = rest.indexOfFirst { id(it) == MAPS_FIRST.first() } + 1
        return rest.subList(0, at) + steps[d] + rest.subList(at, rest.size)
    }

    /**
     * THE DUNGEON READ FIRST (fix/atlas-ready; the user, 2026-12-08: "How does this atlas button work? Its just blank?", their pick
     * "Clear message + run it first"): the Map room's Dungeons list stays empty until [DungeonAtlasStep] has read the names from the
     * game files, a few seconds of work that waited behind every map and icon pack in the short game-closed windows. It moves to just
     * before the world map, the first step that is always background art (the ones ahead of it are the before-Play kit), so it runs
     * the first time the game closes on every device. Every other step keeps its order ([mapsFirst], [iconsBeforeHomeMap],
     * [carryAfterMaps] unchanged); the before-Play queue never holds it (a background step). Pure, for the tests; nothing moves when
     * either is missing or it is already ahead.
     */
    internal fun <T> dungeonsFirst(steps: List<T>, id: (T) -> String): List<T> {
        val d = steps.indexOfFirst { id(it) == DungeonAtlasStep.ID }
        val map = steps.indexOfFirst { id(it) == MAPS_FIRST.first() }
        if (d < 0 || map < 0 || d < map) return steps
        val rest = steps.filterIndexed { i, _ -> i != d }
        return rest.subList(0, map) + steps[d] + rest.subList(map, rest.size)
    }

    /**
     * ICONS BEFORE HOME'S MAP (issue 654, the owner's ruling 2026-12-02: "move the all-icons step ahead of the minimap step on every
     * device"): a Thor Max report showed "allicons v2 PENDING; never stamped" 41 h after the install - it waited behind the minimap step,
     * which a partly downloaded game folder (each tile a CDN fetch) stretched across many short game-closed windows, so the bottom
     * screen kept WoW's question marks. The world map keeps its place first ([MAPS_FIRST]); the all-icons step moves to just before
     * Home's map; every other step keeps its order. Pure, for the tests; nothing moves when either is missing or it is already ahead.
     */
    internal fun <T> iconsBeforeHomeMap(steps: List<T>, id: (T) -> String): List<T> {
        val icons = steps.indexOfFirst { id(it) == "allicons" }
        val home = steps.indexOfFirst { id(it) == "minimap" }
        if (icons < 0 || home < 0 || icons < home) return steps
        val rest = steps.filterIndexed { i, _ -> i != icons }
        return rest.subList(0, home) + steps[icons] + rest.subList(home, rest.size)
    }

    /**
     * 1525 (the user's pick, 2026-11-24, "Reuse what didn't change"): [carry] (the indoor maps' carry-over, IndoorCarryStep) right after
     * the maps ([MAPS_FIRST]): a game update hides every indoor map until it has run, and it only lists and publishes (no building), so
     * it goes before the icon packs and the rest. Pure, for the tests: after the last of the maps present or before the all-icons step,
     * whichever comes first (issue 654: the icon packs moved ahead of Home's map), else last.
     */
    internal fun <T> carryAfterMaps(steps: List<T>, carry: T, id: (T) -> String): List<T> {
        val rest = steps.filter { id(it) != id(carry) }
        val afterMaps = rest.indexOfLast { id(it) in MAPS_FIRST }.let { if (it >= 0) it + 1 else -1 }
        val icons = rest.indexOfFirst { s -> id(s) == "allicons" }
        // issue 654 (2026-12-02): the icon packs now sit between the world map and Home's map ([iconsBeforeHomeMap]); the carry-over
        // still goes before them (it only lists and publishes), so it never waits for ~30,000 icons
        val at = listOf(afterMaps, icons).filter { it >= 0 }.minOrNull() ?: -1
        return if (at < 0) rest + carry else rest.subList(0, at) + carry + rest.subList(at, rest.size)
    }

    /** the background steps the player SEES missing, in this order: the Map room's world map, then Home's map (nearest zone first) */
    internal val MAPS_FIRST = listOf("worldmap", "minimap")

    /**
     * [steps] with the [MAPS_FIRST] ones moved to just before the all-icons step (their own order kept, and every other step's).
     * Pure, for the tests; nothing changes when either is missing.
     */
    internal fun <T> mapsFirst(steps: List<T>, id: (T) -> String): List<T> {
        val maps = MAPS_FIRST.mapNotNull { m -> steps.firstOrNull { id(it) == m } }
        val rest = steps.filter { id(it) !in MAPS_FIRST }
        val at = rest.indexOfFirst { id(it) == "allicons" }
        if (maps.isEmpty() || at < 0) return steps
        return rest.subList(0, at) + maps + rest.subList(at, rest.size)
    }

    /**
     * A step is stamped done (built or re-stamped) in this run: [l] gets its id on the art's worker thread. The Map room reads its
     * manifest once at the host's start, so a world map built later (the player waiting on the start screen) is read again then.
     */
    private val stepDone = java.util.concurrent.CopyOnWriteArrayList<(String) -> Unit>()
    fun onStepDone(l: (String) -> Unit) { stepDone.add(l) }
    fun offStepDone(l: (String) -> Unit) { stepDone.remove(l) }
    internal fun stepFinished(id: String) {
        // issue 654: the icons step is stamped, so icons.pak holds every icon asked for in game: their small packs go (IconAsks)
        if (id == KitSteps.Icons.id) runCatching { IconAsks.folded(rootDir?.let { File(it, IconAsks.DIR) }); Icons.refresh() }
        for (l in stepDone) runCatching { l(id) }
    }

    /** the app's own art folder (replaces /sdcard/WowCompanion for everything game-derived) */
    fun root(ctx: Context): File =
        File(ctx.filesDir, if (DirectTest.ON && File(GameFiles.gameRoot(ctx), DataStaleness.STREAMED).exists()) "art-direct5" else "art").also { it.mkdirs() }
    /** the same folder for code that has no Context at hand (set at app start by [init]) */
    @Volatile var rootDir: File? = null
        private set
    /** the test build's art folder changes as the install finishes: what draws follows it */
    fun refreshRoot(ctx: Context) { rootDir = root(ctx.applicationContext) }

    fun init(ctx: Context) {
        IconRequirements.init(ctx)
        DeviceTier.init(ctx)
        runCatching { MapHarvestSteps.loadNear(ctx) }           // 1.0.17: the background maps start at the player's last zone
        if (rootDir != null) return
        val app = ctx.applicationContext
        rootDir = root(app)
        installOwnArt(app)
    }

    /**
     * OUR OWN PICTURES SHIP IN THE APK (the user on h1: "its even missing the shit that we made ourselves like the spiral?"): they were only
     * copied by the kit step, so a failed harvest lost them. Now every start copies the APK's own art into the art folder when a file is
     * missing or differs in size, harvest or no harvest: assets/own/<rel> -> <root>/<rel> (the art folder's own layout), and UI Art's
     * assets/harvest/orig/<name> -> ui/kit/<name>. tools/harvest/check_apk_art.sh fails a build that lacks any of tools/harvest/own_art.txt.
     */
    private fun installOwnArt(ctx: Context) {
        val root = rootDir ?: return
        fun copy(asset: String, to: File) = runCatching {
            val size = ctx.assets.openFd(asset).use { it.length }
            if (to.isFile && to.length() == size) return@runCatching
            to.parentFile?.mkdirs()
            val tmp = File(to.path + ".part")
            ctx.assets.open(asset).use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            if (!tmp.renameTo(to)) { to.delete(); tmp.renameTo(to) }
        }.onFailure {
            // a compressed asset has no fd length: copy it whenever the file is missing
            if (!to.isFile) runCatching { to.parentFile?.mkdirs(); ctx.assets.open(asset).use { i -> to.outputStream().use { o -> i.copyTo(o) } } }
        }
        fun walk(dir: String, rel: String) {
            val names = runCatching { ctx.assets.list(dir) }.getOrNull() ?: return
            for (n in names) {
                val a = "$dir/$n"; val r = if (rel.isEmpty()) n else "$rel/$n"
                if (runCatching { ctx.assets.list(a) }.getOrNull().isNullOrEmpty()) copy(a, File(root, r)) else walk(a, r)
            }
        }
        walk("own", "")
        runCatching { ctx.assets.list("harvest/orig") }.getOrNull()?.forEach { n -> copy("harvest/orig/$n", File(root, "ui/kit/$n")) }
        // UI Art's own redraws of the bar's Home button stone (assets/harvest/own): the SAME names as the harvested game pieces, so they
        // are copied ONLY when neither the art folder nor the old pushed folder has the file (never over a harvested stone)
        runCatching { ctx.assets.list("harvest/own") }.getOrNull()?.forEach { n ->
            val to = File(root, "ui/kit/$n")
            if (!to.isFile && !File(LEGACY, "ui/kit/$n").isFile) copy("harvest/own/$n", to)
        }
    }

    /** where the art lived before the harvest (pushed / snapshot); read until the harvest has made the same file */
    const val LEGACY = "/sdcard/WowCompanion"
    /** an art file by its path under the root: the harvested one when it exists, else the old /sdcard one */
    fun file(rel: String): File {
        rootDir?.let { val f = File(it, rel); if (f.exists()) return f }
        return File(LEGACY, rel)
    }
    /** an art folder the same way (the harvested one once it exists) */
    fun dir(rel: String): File {
        rootDir?.let { val f = File(it, rel); if (f.isDirectory) return f }
        return File(LEGACY, rel)
    }

    sealed class State {
        open val blocksPlay: Boolean = false
        object Idle : State()
        class Running(val beforePlay: Boolean, val fraction: Float, val what: String) : State() {
            override val blocksPlay: Boolean get() = beforePlay
        }
        object Ready : State()
        class Failed(val why: String, val beforePlay: Boolean = true) : State() {
            override val blocksPlay: Boolean get() = beforePlay
        }
    }
    @Volatile var state: State = State.Idle
        private set
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(State) -> Unit>()
    fun onState(l: (State) -> Unit) { listeners.add(l) }
    fun offState(l: (State) -> Unit) { listeners.remove(l) }
    private fun set(s: State) {
        state = s
        if (s is State.Failed) lastFailure = s.why to System.currentTimeMillis()
        for (l in listeners) runCatching { l(s) }
    }

    // ------------------------------------------------------------------ the stamp

    // ------------------------------------------------------------------ the report's trace (StartupDiag)

    /** what each step did in this process: id -> "running since +N s" / "done in N ms" / "retry n: why" / "failed: why" */
    val stepLog = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** the step running now, or null */
    @Volatile var currentStep: String? = null
    /** the last failure: "step: why" and when (wall clock), or null */
    @Volatile var lastFailure: Pair<String, Long>? = null
    /** the stamp as on disk: step id -> {build, v, inputs, at} (the report's per-step versions and builds) */
    fun stampOf(ctx: Context): JSONObject = stamp(ctx)

    private fun stampFile(ctx: Context) = File(root(ctx), "stamp.json")
    private fun stamp(ctx: Context): JSONObject = runCatching { JSONObject(stampFile(ctx).readText()) }.getOrElse { JSONObject() }

    /** the steps whose output is missing or older than this game build / this step version */
    fun pending(ctx: Context, beforePlay: Boolean? = null): List<Step> {
        val build = GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second ?: return emptyList()
        val st = stamp(ctx)
        val now = System.currentTimeMillis()
        return STEPS.filter { s ->
            // a background step is never in the before-Play queue, whatever its stamp ([queued]): not even its inputs are read
            if (beforePlay == true && !s.beforePlay) return@filter false
            val o = st.optJSONObject(s.id)
            val stale = o?.let { it.optString("build") != build || it.optInt("v") != s.version ||
                (s.id == "icons" && it.optString("inputs") != IconRequirements.inputKey(ctx, build)) ||
                inputsDiffer(ctx, s, build, it) } != false
            queued(s.beforePlay, beforePlay, stale, !stale && KitSteps.retryDue(o?.optString("inputs"), o?.optLong("at") ?: 0L, now))
        }
    }

    /** the step's own [Step.inputs] are not the stamp's (2026-11-23); a step without its own inputs never differs */
    private fun inputsDiffer(ctx: Context, s: Step, build: String, stamped: JSONObject): Boolean =
        inputsStale(stamped.optString("inputs").takeIf { stamped.has("inputs") && !stamped.isNull("inputs") },
            runCatching { s.inputs(ctx, build) }.getOrNull())

    /** pure (the tests): a stamp made with [stamped] inputs is stale for a step that now wants [want] (null = no inputs of its own) */
    internal fun inputsStale(stamped: String?, want: String?): Boolean = want != null && stamped != want

    /**
     * Is a step in the [query] queue (true = before Play, false = the background, null = any)? [stale]: not built for this build and
     * version. [retryDue] (review of #35 #36 #38, 2026-11-11): built, but degraded by failed downloads and due to try them again: that
     * is background work for every step, a before-Play one too, so a network hiccup never puts the wait before Play back.
     */
    internal fun queued(stepBeforePlay: Boolean, query: Boolean?, stale: Boolean, retryDue: Boolean): Boolean =
        if (stale) query == null || stepBeforePlay == query else retryDue && query != true

    /**
     * THE START SCREEN'S MAPS LINE (the user's pick, 2026-11-16, #284: "Game art: ready" was read as the maps being done): true = the
     * world map and Home's map ([MAPS_FIRST]) are stamped for this game build, false = one is still to build, null = no game build
     * found. Reads the stamp and the game folder's build: off the main thread, or where the launcher already reads them (checkFiles).
     */
    fun mapsReady(ctx: Context): Boolean? = runCatching {
        mapsReady(GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second, pending(ctx, beforePlay = false).map { it.id })
    }.getOrNull()
    /** pure (the tests): [build] null = not known; [pendingIds] = the background steps still to build */
    internal fun mapsReady(build: String?, pendingIds: Collection<String>): Boolean? =
        if (build == null) null else MAPS_FIRST.none { it in pendingIds }
    /** one of the maps' steps ([MAPS_FIRST]): the start screen's maps line reads the stamp again when it is done (onStepDone) */
    fun mapStep(id: String): Boolean = id in MAPS_FIRST

    /** true = Play has to wait for the before-Play steps (the launcher shows the progress screen) */
    fun needsBeforePlay(ctx: Context): Boolean = pending(ctx, beforePlay = true).isNotEmpty()

    fun beforePlayReady(ctx: Context): Boolean =
        !state.blocksPlay && GameFiles.activeBuild(GameFiles.gameRoot(ctx)) != null &&
            pending(ctx, beforePlay = true).isEmpty()

    // ---------------------------------------------------------------- ArtFingerprint: a step's source files, kept beside the stamp
    private fun fpFile(ctx: Context, s: Step) = File(root(ctx), ".fp/${s.id}.json")
    private fun fingerprintNow(g: GameFiles, fids: Collection<Int>, names: Collection<String>): String =
        ArtFingerprint.of(fids, names, { g.contentKey(it) }, { g.readName(it) })

    private fun saveFingerprint(ctx: Context, g: GameFiles, s: Step, reads: ArtFingerprint.Log) {
        val fids = synchronized(reads.fids) { reads.fids.toList() }; val names = synchronized(reads.names) { reads.names.toList() }
        val rec = ArtFingerprint.Record(fids, names, fingerprintNow(g, fids, names))
        val f = fpFile(ctx, s).apply { parentFile?.mkdirs() }
        val tmp = File(f.path + ".part"); tmp.writeText(ArtFingerprint.toJson(rec)); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        Log.i(TAG, "fingerprint ${s.id}: ${fids.size} files, ${names.size} paths")
    }

    /** stamped at this version for another build, and its recorded files give the same fingerprint in this build */
    private fun unchanged(ctx: Context, g: GameFiles, s: Step): Boolean = runCatching {
        val st = stamp(ctx).optJSONObject(s.id) ?: return false
        if (st.optInt("v") != s.version || st.optString("build") == g.buildKey) return false
        if (s.id == "icons" && st.optString("inputs") != IconRequirements.inputKey(ctx, g.buildKey)) return false
        // 2026-11-23 (fix 5): a step's own inputs changed (the wmominimap step's interiors roots grew): built again, never re-stamped
        if (inputsDiffer(ctx, s, g.buildKey, st)) return false
        // issues #35/#36/#38 (2026-11-11): a step stamped degraded (pictures that did not read) is built again for a new build, never re-stamped
        if (st.optString("inputs").startsWith(KitSteps.DEGRADED)) return false
        val rec = fpFile(ctx, s).takeIf { it.isFile }?.let { ArtFingerprint.fromJson(it.readText()) } ?: return false
        if (rec.fids.isEmpty() && rec.names.isEmpty()) return false
        val prev = g.log; g.log = null                                 // the check's own reads are not a step's
        try { fingerprintNow(g, rec.fids, rec.names) == rec.fp } finally { g.log = prev }
    }.getOrDefault(false)

    private fun markDone(ctx: Context, s: Step, build: String, inputs: String?) = synchronized(this) {
        // the step is whole: its resume list (any build's) goes
        File(root(ctx), ".resume").listFiles { f -> f.name.startsWith("${s.id}-") }?.forEach { it.delete() }
        val st = stamp(ctx)
        st.put(s.id, JSONObject().put("build", build).put("v", s.version).put("inputs", inputs).put("at", System.currentTimeMillis()))
        val f = stampFile(ctx); val tmp = File(f.path + ".part")
        tmp.writeText(st.toString()); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /** a [Step.detached] step has finished everything for [build] ([inputs]: its own, [Step.inputs]): stamp it like any other */
    fun markDetachedDone(ctx: Context, s: Step, build: String, inputs: String? = null) {
        require(s.detached && s in STEPS)
        markDone(ctx, s, build, inputs)
        Log.i(TAG, "harvest step ${s.id} v${s.version} done (detached)")
    }

    // ------------------------------------------------------------------ running

    @Volatile private var worker: Thread? = null
    /** this run's before-Play result (null = not known yet) and who waits for it */
    @Volatile private var firstResult: Boolean? = null
    /** [restart] while a run was alive: that run's answer goes to nobody, and it runs again (the new build) when it ends */
    @Volatile private var rerun = false
    private val waiters = ArrayList<(Boolean) -> Unit>()

    /**
     * THE GAME UPDATE GOES FIRST (the user, 2026-11-04, on "Update starts after the art step: 2%" under a ticked Game art: "turbo shit
     * and confusing if I was an end user"): the art built for the old build is built again for the new one, so Update never waits for
     * it. [stopForUpdate] ends the run at its next progress report or step (a step's own [Job.progress] throws [StoppedForUpdate]), the
     * detached steps are asked to stop, and the state goes Idle; the launcher starts the art again once the update is in.
     */
    class StoppedForUpdate : InterruptedException("stopped for the game update")
    @Volatile private var stopping = false
    /** 1.0.17: a before-Play step became due while the worker runs the background ones: they give way at their next report */
    class YieldToRequired : InterruptedException("a required step is due")
    /** 2026-11-08: the background art waits for the game to close OUTSIDE the open game files (~500 MB of index tables).
     *  [step]: the step a finished pass leaves (the world map built beside the game: [besidePass]); null = the step running now */
    class PausedForGame(val step: String? = null) : InterruptedException("the background art waits for the game to close")
    @Volatile private var yieldBg = false
    @Volatile private var bgPhase = false
    private fun checkStop() {
        if (stopping) throw StoppedForUpdate()
        // the user's pick, 2026-11-16 ([besidePass]): the world map building beside the game on the Thor Max neither pauses for the game
        // nor gives way to a required step it could not run anyway (the game is up); once the game closes both stops are back
        val active = PlayGate.gameActiveNow()
        val beside = besideNow(active) || asksBeside(active)
        // test build 1489 (#361, the user's approval 2026-11-18: "stop ALL art work hard at Play"): EVERY step, before Play too, and
        // the pause before the required step's yield, so a step stopped with the game up always gets the pause's relief
        if (PlayGate.artMustPause(active, onWorker = Thread.currentThread() === worker, beside = beside)) throw PausedForGame()
        if (yieldBg && bgPhase && !beside) throw YieldToRequired()
        // 1.0.17 (the user's pick for the 8 / 12 GB Thors: "Pause while playing, always"): the background art waits while the game runs
        // 2026-11-08 (the native heap profile: the open game files are ~500 MB, and this wait held them through the whole session on
        // exactly the Thors that run out of memory): it leaves the run (the files close) and the worker waits outside them
        // 2026-11-11 (issues #94 / #86 / #104 / #63: safepathzones and allicons ran beside the game on the 16 GB Thor Max too, java
        // 250-550 MB on top of a 3-4 GB game): EVERY tier, and the launch's own window ([PlayGate])
        // review of this fix, 2026-11-11: only on the worker thread (a step's report from GameFiles.prefetch's pool threads must not throw
        // there: #138's uncaught PausedForGame) - the worker's next report pauses it (the check itself is above)
    }

    /** memory relief 2: [checkStop] on the run's own thread only (Job.checkpoint: a step's pool threads never throw it) */
    private fun checkpoint() { if (Thread.currentThread() === worker) checkStop() }
    /** memory relief 2: the run is asked to let go of the game files now (any thread; Job.letGoAsked) */
    private fun letGoAsked(): Boolean = PlayGate.gameActiveNow().let { active -> letGo(stopping, yieldBg, bgPhase, active, besideNow(active) || asksBeside(active)) }
    /** [checkStop]'s three stops as one answer: the update, a required step due (background only), the game up, launching or held by
     *  Play (every step, test build 1489); [beside] = the world map building beside the game ([besideNow]): neither of the last two.
     *  Pure (the tests) */
    internal fun letGo(stopping: Boolean, yieldBg: Boolean, bgPhase: Boolean, gameActive: Boolean, beside: Boolean = false): Boolean =
        stopping || (!beside && (gameActive || (bgPhase && yieldBg)))

    /** the worker has the game files open, or may open them: alive and not parked for the game. Pure (the tests) */
    internal fun holdsGameFiles(alive: Boolean, parked: Boolean): Boolean = alive && !parked

    /**
     * PLAY'S HARD STOP (test build 1489, the user's approval 2026-11-18, #361 / #56): the launcher calls this right before the container
     * starts, after [LauncherHooks.holdForPlay]. Every step is already asked to stop at its next file ([PlayGate.held]); this waits up to
     * [waitMs] for the worker to have let go of the game files (parked for the game or ended) so the game never starts beside them.
     * True = let go (or nothing ran); false = still ending (it stops at its next file: logged, the launch goes on).
     */
    fun letGoForPlay(waitMs: Long = 20_000L): Boolean {
        val t0 = System.currentTimeMillis()
        fun holds() = synchronized(waiters) { worker }.let { w -> holdsGameFiles(w?.isAlive == true, parkedForGame) }
        if (!holds()) return true
        val step = currentStep ?: "-"
        Log.i(TAG, "harvest: Play - the art lets go of the game files (step $step)")
        while (holds() && System.currentTimeMillis() - t0 < waitMs) runCatching { Thread.sleep(100) }
        val ok = !holds()
        val l = "art at Play: ${if (ok) "let go" else "still ending"} after ${System.currentTimeMillis() - t0} ms (step $step)"
        if (ok) Log.i(TAG, "harvest: $l") else Log.w(TAG, "harvest: $l")
        runCatching { MemWatch.note(l) }
        return ok
    }

    // ------------------------------------------------------------------ the world map beside the game (the Thor Max only)

    /** [besidePass] is running its step now */
    @Volatile private var besideOn = false
    /** the game ([GameLife.startedAtMs]) in which a beside pass failed: not tried again until the game has closed */
    @Volatile private var besideFailedFor = -1L
    /** the beside pass may go on right now: the game up ([active]) and [PlayGate.besideNow] for its step (between two of its files
     *  [currentStep] may be unset: the pass runs that step alone) */
    private fun besideNow(active: Boolean): Boolean =
        active && besideOn && (currentStep ?: PlayGate.BESIDE_STEP) == PlayGate.BESIDE_STEP && PlayGate.besideNow(PlayGate.BESIDE_STEP)
    /** a parked worker goes back in for the world map: it is left to build ([left], read once as it parks), this game has no failed
     *  pass, and [PlayGate.besideNow] says so */
    private fun besideDue(left: Boolean): Boolean =
        left && besideFailedFor != GameLife.startedAtMs && PlayGate.besideNow(PlayGate.BESIDE_STEP)
    // review of the pick: not after a failed pass in this game (its park said "goes on beside the game" though it waited for the close)
    private fun besideLeft(ctx: Context): Boolean = DeviceTier.besideModel() && besideFailedFor != GameLife.startedAtMs &&
        runCatching { pending(ctx, beforePlay = false).any { it.id == PlayGate.BESIDE_STEP } }.getOrDefault(false)

    /**
     * THE WORLD MAP BESIDE THE GAME (the user's pick, 2026-11-16: "Let ONLY the world-map art step build beside the running game on the
     * 16 GB Thor Max ... every other background art step keeps pausing while the game runs; keep the memory relief and the pause points;
     * log it"; [PlayGate.besideNow]). With the game up, a pass opens the game files for [step] (the world map alone) and nothing else:
     * the art before Play and every other background step wait for the game to close as before. Its stops are every step's: a loading
     * screen, Android's warning or the game's end ([PlayGate.besideNow]) throw [PausedForGame] at the next file, the files close and the
     * pause's relief runs. Kept in the log and in mem.log (MemWatch.note).
     */
    private fun besidePass(ctx: Context, step: Step): Boolean {
        require(step.id == PlayGate.BESIDE_STEP) { "${step.id} never builds beside the game" }
        val t0 = System.currentTimeMillis()
        val why = "${DeviceTier.model()}, ${GameLife.minutes(GameLife.calmMs(t0))} after the world or a loading screen"
        Log.i(TAG, "harvest: the world map builds beside the game ($why); every other step waits for the game to close")
        MemWatch.note("art beside the game: ${step.id} starts ($why)")
        GameFiles.onTables = { checkStop() }
        val game = try { GameFiles.open(ctx) } finally { GameFiles.onTables = null }
        if (game == null) {
            besideFailedFor = GameLife.startedAtMs
            Log.w(TAG, "harvest: the world map beside the game: ${GameFiles.lastWhy ?: "the game files could not be read"}; it waits for the game to close")
            return false
        }
        openedFiles = true
        besideOn = true; bgPhase = true
        val ok = try { game.use { g -> runAll(ctx, g, listOf(step), beforePlay = false) } } finally { bgPhase = false; besideOn = false }
        if (!ok) {
            besideFailedFor = GameLife.startedAtMs
            Log.w(TAG, "harvest: the world map beside the game failed; it waits for the game to close")
            return false
        }
        stepLog[step.id] = "${stepLog[step.id] ?: "done"} (beside the game)"
        val l = "art beside the game: ${step.id} done in ${(System.currentTimeMillis() - t0) / 1000} s"
        Log.i(TAG, "harvest: $l; the rest waits for the game to close")
        MemWatch.note(l)
        return true
    }

    // ------------------------------------------------------------------ icons asked for in game (the 16 GB Thor Max only, issue 654)

    /** [asksPass] holds (or opens) the game files now */
    @Volatile private var asksOn = false
    private fun asksDir(ctx: Context): File = File(root(ctx), IconAsks.DIR)
    /** a pass is due ([IconAsks.dueNow]); never on another model (cheap: the model is cached) */
    private fun asksDue(ctx: Context): Boolean = IconAsks.modelNow() &&
        runCatching { IconAsks.dueNow { IconAsks.packs(asksDir(ctx)).size } }.getOrDefault(false)
    /** the pass may go on: the game up ([active]), the pass running and its gate open at the run threshold ([IconAsks.reason]) */
    private fun asksBeside(active: Boolean): Boolean =
        active && asksOn && runCatching { IconAsks.reasonNow(filesOpen = true, packs = 0) == null }.getOrDefault(false)

    /**
     * ICONS ASKED FOR IN GAME (issue 654, the owner's ruling 2026-12-02, "16 GB: build in play"; [IconAsks]): on the worker's own
     * background-priority thread, with the game up, a batch of at most [IconAsks.BATCH] icons the bottom screen drew as question marks
     * goes into one small pack (one decode thread). The world map's beside pass is the model: the game files open for it alone and
     * close with it, its stops are every step's (a loading screen, the calm, Android's warning, low MemAvailable: [asksBeside] at each
     * icon throws [PausedForGame]) and the pause's relief follows (openedFiles). Logged, and in mem.log. False = the open failed (no
     * more passes in this game) or the pack came out empty.
     */
    private fun asksPass(ctx: Context): Boolean {
        val dir = asksDir(ctx).apply { mkdirs() }
        val build = GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second ?: return false
        IconAsks.packs(dir).filter { !IconAsks.ofBuild(it.name, build) }.forEach { it.delete() }   // another build's
        val mine = IconAsks.packs(dir).map { it.name }
        val ids = IconAsks.queue.take(System.currentTimeMillis()) { id -> runCatching { Icons.has(id) }.getOrDefault(false) }
        if (ids.isEmpty()) return true
        val t0 = System.currentTimeMillis()
        val why = "${ids.size} icons, ${DeviceTier.model()}, ${GameLife.minutes(GameLife.calmMs(t0))} after the world or a loading screen"
        Log.i(TAG, "harvest: icons asked for in game build beside it ($why); every other step waits for the game to close")
        MemWatch.note("art beside the game: asked icons start ($why)")
        asksOn = true
        try {
            GameFiles.onTables = { checkStop() }
            val game = try { GameFiles.open(ctx) } finally { GameFiles.onTables = null }
            if (game == null) {
                IconAsks.failedFor = GameLife.startedAtMs
                Log.w(TAG, "harvest: asked icons beside the game: ${GameFiles.lastWhy ?: "the game files could not be read"}; they wait for the game to close")
                return false
            }
            openedFiles = true
            game.besideGame = { LauncherHooks.gameUp() && !PlayGate.streamingNow() }
            val n = game.use { g ->
                runCatching { g.loadClientKeys() }
                tolerant { g.prefetch(ids, letGo = { letGoAsked() }) }
                checkpoint()
                val kit = KitBuild(read = { fid -> synchronized(g) { g.read(fid) } }, write = { _, _ -> }, asset = { null },
                    letGo = { letGoAsked() }, checkpoint = { checkpoint() })
                val f = File(dir, IconAsks.packName(build, IconAsks.nextNumber(mine)))
                kit.icons(org.json.JSONObject().put("fids", org.json.JSONArray(ids)), f, lenient = true, threads = 1, encode = KitSteps::webp)
                    .also { if (it == 0) f.delete() }
            }
            Icons.refresh()                                        // the new pack is read at once (and the blank icons ask again)
            val l = "art beside the game: asked icons, $n of ${ids.size} in ${System.currentTimeMillis() - t0} ms"
            Log.i(TAG, "harvest: $l; the rest waits for the game to close")
            MemWatch.note(l)
            return n > 0
        } catch (e: InterruptedException) {
            IconAsks.queue.giveBack(ids)                           // stopped mid-pass (a load, low memory, Play): asked again later
            throw e
        } finally { asksOn = false }
    }

    // ------------------------------------------------------------------ Home's map around the player (the 16 GB Thor Max only, issue 778)

    private fun mapsDue(ctx: Context): Boolean = runCatching { MapAsks.dueNow(ctx, root(ctx)) }.getOrDefault(false)

    /**
     * HOME'S MAP PICTURES AROUND THE PLAYER (issue 778, the owner's pick 2026-12-29, "Build nearby while playing"; [MapAsks]): [asksPass]'s
     * twin - the same thread, gate and stops ([asksBeside] at each picture) and the same relief after it. Each picture is written as it
     * is made, in the minimap step's own files, so a stop loses nothing. False = the open failed or nothing was made.
     */
    private fun mapPass(ctx: Context): Boolean {
        val dir = root(ctx)
        val at = MapAsks.target(ctx) ?: return false
        val t0 = System.currentTimeMillis()
        MapAsks.passAt = t0
        GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second?.let { MapAsks.noteBuild(it) }
        val want = MapAsks.batch(at.x, at.y, MapAsks.known(dir, at.c))
        if (want.isEmpty()) return true
        val why = "${want.size} pictures, ${DeviceTier.model()}, ${GameLife.minutes(GameLife.calmMs(t0))} after the world or a loading screen"
        Log.i(TAG, "harvest: map pictures around the player build beside the game ($why); every other step waits for the game to close")
        MemWatch.note("art beside the game: map pictures start ($why)")
        var n = 0
        asksOn = true
        try {
            GameFiles.onTables = { checkStop() }
            val game = try { GameFiles.open(ctx) } finally { GameFiles.onTables = null }
            if (game == null) {
                IconAsks.failedFor = GameLife.startedAtMs
                Log.w(TAG, "harvest: map pictures beside the game: ${GameFiles.lastWhy ?: "the game files could not be read"}; they wait for the game to close")
                return false
            }
            openedFiles = true
            game.besideGame = { LauncherHooks.gameUp() && !PlayGate.streamingNow() }
            game.use { g ->
                val job = Job(ctx, g, dir, "minimap", { _, _ -> })
                val wdt = g.db2(MapHarvest.DB_MAP)?.rows()?.firstOrNull { it.id == at.c }?.let { g.read(it.int(MapHarvest.MAP_WDT)) }
                val maid = wdt?.let { MapHarvest.maidMinimap(it) }
                if (maid == null) {
                    IconAsks.failedFor = GameLife.startedAtMs
                    Log.w(TAG, "harvest: map pictures beside the game: continent ${at.c} did not read (${g.lastReadWhy}); they wait for the game to close")
                    return false
                }
                // the step's own list of what it made for this build: it goes on from here once the game is closed
                val made = job.file("minimap/made.txt")
                if (runCatching { made.useLines { it.firstOrNull() } }.getOrNull() != g.buildKey) made.writeText(g.buildKey + "\n")
                tolerant { g.prefetch(want.mapNotNull { maid[it] }, letGo = { letGoAsked() }) }
                for (k in want) {
                    checkpoint()
                    val b = maid[k]?.let { g.blp(it) }
                    if (b == null) { MapAsks.noteMissing(at.c, k); continue }
                    b.setHasAlpha(false)
                    val name = "${at.c}/${MapHarvest.colOf(k)}_${MapHarvest.rowOf(k)}"
                    job.writeWebp("minimap/$name.webp", b, 82); b.recycle()
                    made.appendText(name + "\n"); n++
                }
            }
            val l = "art beside the game: map pictures, $n of ${want.size} in ${System.currentTimeMillis() - t0} ms"
            Log.i(TAG, "harvest: $l; the rest waits for the game to close")
            MemWatch.note(l)
            return n > 0
        } finally {
            asksOn = false
            if (n > 0) android.os.Handler(android.os.Looper.getMainLooper()).post { MinimapTiles.refresh() }
        }
    }

    /**
     * [f]'s failure is not the step's (a prefetch only speeds the reads up: before, runCatching) - but the run's own stops (the pause
     * for the game, the update, a required step due: InterruptedException) still stop it (memory relief 2: runCatching swallowed
     * them, so a stop asked during a fetch waited for the next report)
     */
    internal inline fun <T> tolerant(f: () -> T): T? = try { f() } catch (e: Throwable) { if (e is InterruptedException) throw e; null }

    /**
     * The worker waits outside the game files for the game to close ([PausedForGame]); [state] still says Running then (the launcher's
     * progress line), so the indoor maps' "an art run first" asks [workingNow] instead (review of this fix, 2026-11-11: a parked run
     * held the indoor maps back for the whole session)
     */
    @Volatile var parkedForGame = false
        private set
    /** an art run that is really working now (not parked for the game) */
    fun workingNow(): Boolean = (state is State.Running && !parkedForGame) || asksOn || figureOn

    /** the background art not finished yet (the notice before Play on the 8 / 12 GB models) */
    fun backgroundLeft(ctx: Context): Boolean =
        runCatching { pending(ctx, beforePlay = false).any { !it.detached } }.getOrDefault(false)

    /** true = no art run is left reading the game files (it ended within [waitMs]); false = it is still ending (it stops at its next report) */
    fun stopForUpdate(waitMs: Long = 30_000L): Boolean {
        for (s in STEPS) if (s.detached) runCatching { s.stopDetached() }
        val w = synchronized(waiters) { worker }
        if (w?.isAlive != true) { set(State.Idle); return true }
        stopping = true
        Log.i(TAG, "harvest: stopping for the game update (step ${currentStep ?: "-"})")
        runCatching { w.join(waitMs) }
        return !w.isAlive
    }

    /**
     * Runs what is pending on one worker thread: the before-Play steps first ([State.Running] with beforePlay = true until they are all
     * done, then [onBeforePlayDone] on that thread), then the background steps. A call while it runs only waits for the same result.
     */
    fun start(ctx: Context, onBeforePlayDone: (Boolean) -> Unit = {}) {
        val app = ctx.applicationContext
        init(app)
        synchronized(waiters) {
            if (worker?.isAlive == true) {
                // 1.0.17 ("stuck on checking the game art"): the worker is in its background steps and a before-Play one is due now (a new
                // icon asked for, a new build): the background step gives way, the worker runs the required ones first, then goes on
                if (bgPhase && runCatching { needsBeforePlay(app) }.getOrDefault(false)) {
                    yieldBg = true; firstResult = null
                    waiters.add(onBeforePlayDone); return
                }
                // a run already Ready (only the character pictures are left) says so again, or the start screen waits for a word
                if (!rerun) firstResult?.let { r -> onBeforePlayDone(r); if (state is State.Ready) set(State.Ready); return }
                waiters.add(onBeforePlayDone); return
            }
            firstResult = null
            waiters.add(onBeforePlayDone)
            worker = Thread({
                BgThreads.lower()                                  // the screen first (BgThreads)
                while (true) {
                    try {
                        work(app) { r -> beforePlayDone(r) }
                    } catch (e: PausedForGame) {
                        // issues #207 #203 (2026-11-13): which step paused and how long after the launch (the pause's lag, in the report)
                        val at = LauncherHooks.launchAtMs
                        val lag = if (at > 0L) "${(System.currentTimeMillis() - at) / 1000} s after the launch" else "no launch time"
                        val step = currentStep ?: e.step ?: "-"
                        Log.i(TAG, "harvest: paused while the game runs (${DeviceTier.model()}), the game files let go (step $step, $lag)")
                        // memory relief 2 (the user's picks, 2026-11-14: "... lets go of the game files within one file ... and frees its
                        // buffers"): the game files closed as the run left (GameFiles.close: CascLib's ~450 MB of index tables); the step's
                        // own buffers (its pictures, the pack's pieces) are garbage now: one collection at once and the trim registrations'
                        // let-go, as at Play, kept in mem.log ("relief (art let go: allicons, 3 s after the launch)")
                        // (only a pass that had them open: one that never opened them, the game already up, has nothing to free)
                        if (openedFiles) MemWatch.relieve("art let go: $step, $lag", collectNow = true)
                        openedFiles = false
                        bgPhase = false; currentStep = null
                        parkedForGame = true
                        // the user's pick, 2026-11-16 ([besidePass]): on the Thor Max a world map still to build goes back in beside the
                        // game once it is calm in the world ([PlayGate.besideNow]); everything else waits for the game to close
                        val besideLeft = besideLeft(app)
                        if (besideLeft) Log.i(TAG, "harvest: the world map goes on beside the game once it is in the world, " +
                            "${PlayGate.BESIDE_CALM_MS / 1000} s after its last load")
                        try {
                            // test build 1489 (#361): a required step asked for in game (a new icon) waits for the close too
                            // issue 654: on the 16 GB Thor Max icons asked for in game go back in too ([asksPass]), in small batches
                            while (PlayGate.gameActiveNow() && !stopping && !besideDue(besideLeft) && !asksDue(app) && !mapsDue(app)) Thread.sleep(3_000)
                        } finally { parkedForGame = false }
                        if (!stopping && !yieldBg && PlayGate.gameActiveNow()) { Log.i(TAG, "harvest: back to the art beside the game"); continue }
                        Log.i(TAG, "harvest: the game is closed, the background art goes on")
                        if (stopping) { stopping = false; set(State.Idle); break }
                        yieldBg = false
                        continue
                    } catch (e: YieldToRequired) {
                        Log.i(TAG, "harvest: a background step gave way to a required one")
                        yieldBg = false; bgPhase = false; currentStep = null
                        continue
                    } catch (e: StoppedForUpdate) {
                        // the game update goes first: nothing failed, this run is only over (its waiters wait for the next run)
                        Log.i(TAG, "harvest: stopped for the game update")
                        synchronized(waiters) { firstResult = null; rerun = false }
                        currentStep = null; stopping = false
                        set(State.Idle)
                        break
                    } catch (e: Exception) {
                        Log.w(TAG, "harvest failed", e)
                        val requiredReady = runCatching {
                            GameFiles.activeBuild(GameFiles.gameRoot(app)) != null && !needsBeforePlay(app)
                        }.getOrDefault(false)
                        // issue #571: on a folder that has never run, never a failure that holds Play (its first run comes first)
                        val neverRan = runCatching { DataStaleness.firstRun(GameFiles.gameRoot(app)) }.getOrDefault(false)
                        set(State.Failed(e.message ?: "the game files could not be read", beforePlay = !requiredReady && !neverRan))
                        beforePlayDone(requiredReady)
                    }
                    // the folder moved to another build while this run read the old one ([restart]): once more, on the new build
                    val again = synchronized(waiters) { if (rerun) { rerun = false; firstResult = null; true } else false }
                    if (!again) break
                    Log.i(TAG, "harvest: running again for the game folder's new build")
                }
            }, "art-harvest").apply { priority = Thread.NORM_PRIORITY - 1; start() }
        }
    }

    /**
     * THE GAME FOLDER MOVED TO ANOTHER BUILD (the launch switch, test55: the art never started for the new build - the run from the
     * start, on the old build, had finished Ready and its detached interiors bake was still baking the old one): the detached steps
     * asked to stop, this run's before-Play answer and state forgotten, so the next [start] is a fresh run that finds every step
     * pending for the new build. A worker still running (it opened the old build) is left to end; [start] then waits for it.
     */
    fun restart(ctx: Context) {
        for (s in STEPS) if (s.detached) runCatching { s.stopDetached() }
        synchronized(waiters) { if (worker?.isAlive == true) rerun = true else { worker = null; firstResult = null } }
        set(State.Idle)
        Log.i(TAG, "harvest: restarted for the game folder's build (${runCatching { GameFiles.activeBuild(GameFiles.gameRoot(ctx)) }.getOrNull() ?: "none"})")
    }

    private fun beforePlayDone(r: Boolean) {
        // a run [restart] made stale answers nobody: its waiters wait for the run on the new build
        val ws = synchronized(waiters) { if (rerun) return; firstResult = r; ArrayList(waiters).also { waiters.clear() } }
        for (w in ws) runCatching { w(r) }
    }

    /** memory relief 2: this pass of the worker opened the game files (its pause then frees what the step held) */
    @Volatile private var openedFiles = false

    private fun work(ctx: Context, onBeforePlayDone: (Boolean) -> Unit) {
        openedFiles = false; figureTurn = true
        if (GameFiles.activeBuild(GameFiles.gameRoot(ctx)) == null) {
            set(State.Failed("no game files found in ${GameFiles.gameRoot(ctx).path}"))
            onBeforePlayDone(false)
            return
        }
        // issue #571: a game folder that has never run has no local indexes, so CascLib cannot open it ("loading index files 0/0",
        // error 2). Not a failure that holds Play: the launcher's first run (seedGame; Play leads to it) makes them, then the art runs
        val gr = GameFiles.gameRoot(ctx)
        if (DataStaleness.firstRun(gr)) {
            Log.i(TAG, "harvest: the game folder has not run yet (${DataStaleness.traces(gr)}); the art waits for its first run")
            set(State.Failed(DataStaleness.FIRST_RUN_WHY, beforePlay = false))
            onBeforePlayDone(false)
            return
        }
        val first = pending(ctx, beforePlay = true)
        val all = pending(ctx, beforePlay = false)
        // a before-Play step here is a degraded one trying its failed downloads again (queued): last, so it never holds the others up
        val later = all.filter { !it.detached }.sortedBy { it.beforePlay }
        val detached = all.filter { it.detached }
        if (first.isEmpty() && later.isEmpty()) {
            set(State.Ready); onBeforePlayDone(true)
            figuresAlone(ctx)                                      // a stop for the update leaves here: nothing detached starts beside it
            startDetached(ctx, detached)
            return
        }
        // 2026-11-11 (issue #108 cluster): a run that would open the game files while the game is up or launching (a required icon asked
        // for in game, the worker's next pass) waits outside them for the game to close; the art before Play never meets this (Play waits)
        // test build 1489 (#361): the launch window and Play's hold too, with before-Play steps due or not (Play ends any old window
        // before its own wait, so that wait is never held)
        if (!PlayGate.artMayOpen(gameActive = PlayGate.gameActiveNow())) {
            // the user's pick, 2026-11-16: on the Thor Max the world map alone builds beside the game ([besidePass]); the rest waits
            val beside = later.firstOrNull { it.id == PlayGate.BESIDE_STEP }
            if (beside != null && besideDue(true)) throw PausedForGame(if (besidePass(ctx, beside)) "${beside.id} (built beside the game)" else null)
            // issue 654 (the owner's ruling 2026-12-02): on the 16 GB Thor Max the icons asked for in game, a small batch ([asksPass])
            if (asksDue(ctx)) throw PausedForGame(if (asksPass(ctx)) "asked icons (built beside the game)" else null)
            // issue 778 (the owner's pick 2026-12-29): on the same Thors Home's map pictures around the player ([mapPass])
            if (mapsDue(ctx)) throw PausedForGame(if (mapPass(ctx)) "map pictures around the player (built beside the game)" else null)
            throw PausedForGame()
        }
        // a CDN hiccup while it fetches the build's tables passes: tried again (HarvestRetry) before the art says it failed
        // after a game update the open downloads the build's tables (about 180 MB): the launcher shows how far (b-art-progress)
        GameFiles.onTables = { line -> checkStop(); set(State.Running(first.isNotEmpty(), 0f, line)) }
        val game = try {
            HarvestRetry.run(onRetry = { n, d, why -> Log.w(TAG, "harvest: open failed ($why), try ${n + 1} in ${d / 1000} s") }) {
                GameFiles.open(ctx) ?: throw java.io.IOException(GameFiles.lastWhy ?: "the game files could not be read")
            }.getOrNull()
        } finally { GameFiles.onTables = null }
        if (game == null) {
            checkStop()                                            // an open the update stopped is not a failure
            val why = GameFiles.lastWhy ?: "the game files could not be read"
            Log.w(TAG, "harvest: $why")
            // issue #571: the folder lost its indexes while this ran (or a first run is under way): not a hold on Play either
            set(State.Failed(why, beforePlay = first.isNotEmpty() && !DataStaleness.firstRun(gr)))
            onBeforePlayDone(first.isEmpty())
            return
        }
        openedFiles = true
        game.use { g ->
            val okFirst = runAll(ctx, g, first, beforePlay = true)
            // Publish the nonblocking phase before waking launch waiters.
            // (a picture due is said before Ready, or the indoor maps' builder opens a second copy of the files in between)
            if (okFirst && FigureStep.due(ctx)) picturesOn()
            if (okFirst) set(if (later.isEmpty()) State.Ready else State.Running(false, 0f, later.first().id))
            onBeforePlayDone(okFirst)
            if (!okFirst) return
            startDetached(ctx, detached)
            bgPhase = true
            try {
                figures(ctx, g)
                if (later.isNotEmpty() && runAll(ctx, g, later, beforePlay = false)) set(State.Ready)
            } finally { bgPhase = false; figureOn = false }
        }
    }

    /** the character pictures are being made (or their files opened) */
    @Volatile private var figureOn = false
    /** this pass of the worker makes the pictures now or still comes to them. After that only maps and icons are built: Play waits for none of it */
    @Volatile private var figureTurn = false
    /** a character picture is being made or waits for the game files: the indoor maps' builder lets its own copy go at once */
    val pictureNow: Boolean get() = figureOn
    private fun picturesOn() { if (!figureOn) { figureOn = true; IndoorSchedulerStep.nudge() } }
    /** the character pictures wished ([FigureStep]), with the game files this run has open. Not a [Step]: it is due by what the player wears, not
     *  by the build. Its failures are its own; only the run's stops leave it */
    private fun figures(ctx: Context, g: GameFiles) {
        if (!FigureStep.due(ctx)) { figureOn = false; figureTurn = false; return }
        picturesOn(); currentStep = FigureStep.ID
        // left by a stop, the step's name stays for the pause's log line, as a step's does
        try {
            FigureStep.run(ctx, g, { checkpoint(); if (filesBusy()) throw FigureLater() }, { letGoAsked() || filesBusy() })
            checkpoint()                                           // a stop asked during the last picture is not lost
        } catch (e: PausedForGame) { FigureStep.cut(begun = true); throw e
        } catch (e: FigureLater) { Log.i(TAG, "harvest: the character picture waits: the game's files are being written")
        } catch (e: InterruptedException) { throw e } catch (e: Throwable) { Log.w(TAG, "figures", e)
        } finally { figureOn = false; figureTurn = false }
        currentStep = null
    }
    /** the pictures wait for another run; the art run itself goes on */
    private class FigureLater : InterruptedException("the character picture waits")
    /** the game's update, an install or Repair writes the game's files. The run may say Ready by now, so those do not stop it first */
    private fun filesBusy(): Boolean = runCatching { LauncherHooks.filesBusy() }.getOrDefault(false)
    /** all other art is there (the usual case): the game files open for the pictures alone, only with the game closed and memory to spare,
     *  which comes back over some seconds after the game went. No download but [openFetching]'s, never a failure of the art. With the game up the worker
     *  ends, as it does without a picture (parked with nothing pending, asked icons would wake it over and over): the start screen
     *  after the game starts the art again */
    private fun figuresAlone(ctx: Context) {
        if (!FigureStep.due(ctx)) { figureTurn = false; return }
        try { figuresOpened(ctx) } finally { figureOn = false; figureTurn = false; currentStep = null; synchronized(waiters) { bgPhase = false } }
        // asked while the last picture was drawn ([start] and [stopForUpdate] count on this run to answer)
        if (stopping) throw StoppedForUpdate()
        if (yieldBg) throw YieldToRequired()
    }
    /** the game's file list is gone from the app's cache (cleared, or trimmed by Android), and with all other art made nothing else would bring it
     *  back: fetched as after a game update, on Wi-Fi, once in a run of the app. null = not that, or it did not come ([GameFiles.lastWhy]) */
    private fun openFetching(ctx: Context): GameFiles? {
        if (listFetched || FigureSays.codeOf(GameFiles.lastWhy.orEmpty()) != FigureSays.Code.LIST || !FigureNet.wifi(ctx)) return null
        listFetched = true; FigureStep.say("the game's file list is fetched again")
        GameFiles.onTables = { checkStop() }
        val g = try { GameFiles.open(ctx) } finally { GameFiles.onTables = null }
        if (g == null) checkStop()                                 // a stop is not a failure
        return g
    }
    @Volatile private var listFetched = false
    private fun figuresOpened(ctx: Context) {
        bgPhase = true
        try {
            // the start screen can be back a moment before the game's screen is gone; a launch or Play's hold is never waited out
            for (i in 0 until 10) { if (!LauncherHooks.gameUp() || PlayGate.streamingNow()) break; Thread.sleep(1_000); if (stopping || yieldBg) break }
            checkStop()
            picturesOn()
            val why = FigureStep.waitToOpen({ IndoorSchedulerStep.holdsFiles() }, { FigureStep.enough() }, { filesBusy() }) { Thread.sleep(1_000); checkStop() }
            if (filesBusy()) return
            if (why != null) { FigureStep.openFailed(why, FigureStep.SOON_MS); return }
            val game = GameFiles.openLocal(ctx) ?: openFetching(ctx) ?: run { FigureStep.openFailed(GameFiles.lastWhy ?: "the game files could not be opened"); return }
            openedFiles = true
            // Play mostly comes during the open, its longest single step
            game.use { try { checkStop() } catch (e: PausedForGame) { FigureStep.cut(begun = true); throw e }; figures(ctx, it) }
        } catch (e: PausedForGame) {
            if (openedFiles) { openedFiles = false; MemWatch.relieve("art let go: ${FigureStep.ID}", collectNow = true) }
            else FigureStep.cut()
        } catch (e: InterruptedException) { throw e } catch (e: Throwable) { FigureStep.openFailed(e.toString().take(160)) }
    }

    /** Play was pressed with a character picture on its way: a question to ask again and again, true = wait on (never past
     *  [FigureStep.GRACE_MS]). null = nothing to wait for, as always with the setting off. Asked before Play holds the art */
    fun pictureBeforePlay(ctx: Context): (() -> Boolean)? {
        if (!Settings.characterPicture || !figureTurn || worker?.isAlive != true) return null
        val done = FigureStep.grace(ctx) ?: return null
        val end = System.nanoTime() + FigureStep.GRACE_MS * 1_000_000L
        FigureStep.say("Play waits for the picture")
        return { graceOn(System.nanoTime() < end, figureTurn && worker?.isAlive == true, FigureStep.resting, done()) }
    }
    /** pure (the tests) */
    internal fun graceOn(time: Boolean, alive: Boolean, resting: Boolean, settled: Boolean): Boolean = time && alive && !resting && !settled

    /** detached steps start only after the required ones are all done; their own failures stay theirs */
    private fun startDetached(ctx: Context, steps: List<Step>) {
        for (s in steps) runCatching {
            s.begin(ctx)
        }.onFailure { Log.w(TAG, "harvest step ${s.id} could not start", it) }
    }

    private fun runAll(ctx: Context, g: GameFiles, steps: List<Step>, beforePlay: Boolean): Boolean {
        val total = steps.sumOf { it.weight.coerceAtLeast(1) }.toFloat()
        var before = 0f
        for (s in steps) {
            checkStop()
            val w = s.weight.coerceAtLeast(1)
            val base = before
            set(State.Running(beforePlay, base / total, s.id))
            val t0 = System.currentTimeMillis()
            // 2026-11-07 (ArtFingerprint): stamped for another build at this version and made from the same files = the same output;
            // only re-stamped for this build (seconds, not a rebuild). The icons step's own inputs must still match.
            if (unchanged(ctx, g, s)) {
                markDone(ctx, s, g.buildKey, stamp(ctx).optJSONObject(s.id)?.optString("inputs")?.takeIf { it.isNotEmpty() })
                Log.i(TAG, "harvest step ${s.id}: its game files are unchanged, re-stamped for ${g.buildKey} in ${System.currentTimeMillis() - t0} ms")
                stepLog[s.id] = "unchanged (re-stamped)"; before += w
                stepFinished(s.id)
                continue
            }
            g.log = ArtFingerprint.Log()
            currentStep = s.id; stepLog[s.id] = "running (started ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(t0))})"
            var job = Job(ctx, g, root(ctx), s.id, { f, what -> checkStop(); set(State.Running(beforePlay, (base + f.coerceIn(0f, 1f) * w) / total, what)) },
                stop = { checkpoint() }, asked = { letGoAsked() })
            var tries = 0
            // a failure (often a CDN hiccup on a table) is tried again before the art says so (HarvestRetry); the last reason is shown
            val result = HarvestRetry.run(onRetry = { n, d, why ->
                Log.w(TAG, "harvest step ${s.id} failed ($why), try ${n + 1} in ${d / 1000} s")
                stepLog[s.id] = "retry ${n + 1} after: $why"
                set(State.Running(beforePlay, base / total, "${s.id}: trying again in ${d / 1000} s"))
            }) {
                job = Job(ctx, g, root(ctx), s.id, { f, what -> checkStop(); set(State.Running(beforePlay, (base + f.coerceIn(0f, 1f) * w) / total, what)) },
                    stop = { checkpoint() }, asked = { letGoAsked() })
                job.lastTry = ++tries > HarvestRetry.DELAYS_MS.size
                s.run(job)
            }.onFailure { Log.w(TAG, "harvest step ${s.id} failed", it) }
            val reads = g.log; g.log = null
            if (result.isFailure) {
                val reason = result.exceptionOrNull()?.message ?: "unknown reason"
                stepLog[s.id] = "failed after ${System.currentTimeMillis() - t0} ms: $reason"; currentStep = null
                set(State.Failed("could not build ${s.id}: $reason", beforePlay))
                return false
            }
            markDone(ctx, s, g.buildKey, job.inputKey)
            if (reads != null) runCatching { saveFingerprint(ctx, g, s, reads) }.onFailure { Log.w(TAG, "fingerprint ${s.id}: ${it.message}") }
            Log.i(TAG, "harvest step ${s.id} v${s.version} done in ${System.currentTimeMillis() - t0} ms")
            stepLog[s.id] = "done in ${System.currentTimeMillis() - t0} ms"; currentStep = null
            before += w
            stepFinished(s.id)                                     // the Map room reads a world map built while it was open
        }
        return true
    }
}
