package com.jrees.wowcompanion

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * THE CHARACTER PICTURE WHILE THE GAME RUNS (the owner, 2026-12-23: "I don't think that people will be happy with it not showing the
 * currently actually equiped"): a few seconds after new gear or a new face it is drawn again, without the game's file list ([FigureKit],
 * the game's own archives by [CascLocal.Finder], then [FigureNet]) and never in this process: [LiveFigure.native] is a program of its own.
 *
 * NOTHING MAY HITCH THE GAME ("Stutter = top priority"): one picture at a time, at the lowest priority, only out of a fight, with no loading
 * screen for a minute, with memory to spare and while nothing else reads the game's files. A fight, a loading screen or Android's
 * warning stops it at once. Waiting, stops and low memory are no failures: the older picture stays, with the reason ([state]).
 *
 * This class is the order of it, with everything it asks handed in (the tests); [LiveFigure] is the one in use.
 */
internal class LiveRun(private val store: FigureStore, private val env: Env) {
    /** why there is no new picture yet; the words are [FigureSays]' */
    enum class State { SOON, FIGHT, LOADED, WIFI, MEMORY, WARNED, KIT, SERVERS, UNHAD, DISK, FAILED }

    interface Env {
        val on: Boolean
        val able: Boolean
        /** the game runs, or is about to (its login) */
        val game: Boolean
        /** in the world, not on the way out of it */
        val world: Boolean
        val loading: Boolean
        /** since the last loading screen or the world's entry */
        val calmMs: Long
        val fight: Boolean
        /** Android warned of low memory, and that still counts ([warnedNow]) */
        val warned: Boolean
        /** something else has the game's files open, or writes them */
        val busy: Boolean
        val freeMb: Long?
        val small: Boolean
        val wifi: Boolean
        fun now(): Long
        fun build(): String?
        fun kit(build: String): FigureKit?
        fun files(): CascLocal.Finder
        fun native(stop: () -> Boolean): FigureMaker.Native?
        fun kept(k: FigureNet.Keys): ByteArray?
        fun bring(key: String, need: List<FigureNeed>, known: (Int) -> FigureNet.Keys?, stop: () -> Boolean, checkpoint: () -> Unit): FigureNet.Answer
        fun maker(table: (Int) -> ByteArray?, file: (Int) -> ByteArray?, native: FigureMaker.Native, free: () -> Long?, checkpoint: () -> Unit, goOnMb: Long) =
            FigureMaker(table, file, native, free, checkpoint, goOnMb = goOnMb)
        fun save(m: FigureMaker.Made, f: File)
        fun say(l: String)
        fun changed()
        /** nothing more is looked up for now: what was only for that goes */
        fun over() {}
    }

    /** null = nothing waits, or nothing can come during play: the usual words are true then */
    @Volatile var state: State? = null; private set
    /** the outfit or the face changed: looked at before the next step of a picture that is under way */
    @Volatile var asked = false
    @Volatile var who: String? = null
    /** not before this (the face picker's steps come one after the other) */
    @Volatile var notBefore = 0L

    private var began = Long.MIN_VALUE / 2
    private var running: String? = null
    /** per picture, for this run of the game: when it may be tried again and what the room says until then; null = not in this game */
    private class Rest(val until: Long?, val state: State)
    private val rests = HashMap<String, Rest>()
    private val faults = HashMap<String, Int>()
    private var made = 0; private var stops = 0; @Volatile private var last = "none yet"

    /** a new run of the game: what did not work in the one before may work now */
    fun newGame() { rests.clear(); faults.clear(); made = 0; stops = 0 }
    fun report(): String = "This game: $made made, $stops stopped; now: ${state?.name?.lowercase() ?: "nothing waits"}; last: $last"

    private fun say(s: State?) { if (s != state) { state = s; env.changed() } }

    /** art was looked up: the archives' indexes are open since (some MB). The next piece of gear often comes soon, and reading them again costs more */
    private var warm: Long? = null
    private fun coolIn(): Long? = warm?.let { if (env.on && env.game && !env.warned && state != State.MEMORY) (it + WARM_MS - env.now()).takeIf { ms -> ms in 1..WARM_MS } else null }
    /** after a [step] that waits for nothing: how long the worker still sits there with them. null = it may go */
    fun rest(): Long? = coolIn()
    /** one look at it, with the picture when it is time: when to look again (ms), null = not before something changes. One thread */
    fun step(): Long? = look().also { if (warm != null && coolIn() == null) { warm = null; env.over() } }

    private var playing = false
    private fun look(): Long? {
        asked = false
        // the game came or went: the room's words for the older picture ask for that too ([LiveFigure.oldState])
        env.game.let { if (it != playing) { playing = it; if (state == null) env.changed() } }
        if (!env.on) { say(null); return null }
        val w = who
        if (w == null || !env.game || !env.able) { say(null); return null }
        if (!env.world) { say(null); return POLL_MS }
        val build = env.build().orEmpty()
        val job = if (build.isEmpty()) null else store.liveJob(w, build)
        if (job == null) { say(null); return null }
        val rest = rests[job.key]
        if (rest != null && rest.until == null) { say(rest.state); return null }
        // an 8 GB device: no more in this game. Any other: once it has lapsed, by itself
        if (env.warned) { say(if (env.small) State.WARNED else State.MEMORY); return if (env.small) null else LONG_MS }
        if (env.fight) { say(State.FIGHT); return POLL_MS }                 // its end asks at once
        if (env.loading || env.calmMs < CALM_MS) { say(State.LOADED); return if (env.loading) SHORT_MS else (CALM_MS - env.calmMs).coerceIn(SHORT_MS, CALM_MS) }
        val now = env.now()
        if (rest != null && now < rest.until!! && !(rest.state == State.WIFI && env.wifi)) { say(rest.state); return (rest.until - now).coerceIn(SHORT_MS, LONG_MS) }
        if (env.busy) { say(State.SOON); return POLL_MS }
        if (short(start())) { say(State.MEMORY); return LONG_MS }
        val wait = maxOf(began + APART_MS, notBefore) - now
        if (wait > 0) { say(State.SOON); return wait.coerceAtMost(LONG_MS) }
        say(State.SOON)
        began = now; running = job.key
        val r = try { draw(job, w, build) } finally { running = null }
        if (r != null) rests[job.key] = r else rests.remove(job.key)
        // what it says until the next look, which is at once: a newer outfit has a line of its own
        return 1L
    }

    private fun start() = if (env.small) 768L else 1_024L
    private fun goOn() = if (env.small) 512L else 640L
    private fun short(mb: Long): Boolean = (env.freeMb ?: 0L) < mb

    /** it leaves with the first reason to stop: nothing is held against the outfit */
    private class Stop(val why: String) : InterruptedException(why)
    private fun stopWhy(who: String, build: String): String? = when {
        !env.on -> "switched off"
        env.fight -> "a fight"
        env.loading -> "a loading screen"
        !env.world -> "the world closed"
        env.warned -> "Android's memory warning"
        env.busy -> "the game's files are needed"
        this.who != who -> "another character"
        asked && run { asked = false; store.liveJob(who, build)?.key != running } -> "newer gear"
        else -> null
    }

    /** the library's answers, and whether one failed: that is the program's or the moment's fault, never told as the outfit's */
    private class Watched(val n: FigureMaker.Native) : FigureMaker.Native {
        var failed = false
        private fun <T> told(r: T?): T? { if (r == null) failed = true; return r }
        override fun slim(m2: ByteArray) = n.slim(m2)
        override fun needs(desc: String, blobs: Array<ByteArray>) = told(n.needs(desc, blobs))
        override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int) = told(n.draw(desc, blobs, w, h))
        override fun lastError() = n.lastError()
    }

    /** null = done, or stopped: nothing to remember */
    private fun draw(job: FigureStore.Job, who: String, build: String): Rest? {
        val t0 = env.now(); val m0 = env.freeMb; var low = m0 ?: 0L
        var fetched = 0L; var files: CascLocal.Finder? = null
        val read = HashSet<Int>()
        var stopped: String? = null
        fun stop(): Boolean { if (stopped == null) stopped = stopWhy(who, build); return stopped != null }
        fun checkpoint() { if (stop()) throw Stop(stopped!!) }
        fun told() = "${env.now() - t0} ms, free memory $m0 MB, lowest $low MB, read ${(files?.bytes ?: 0L) / 1024} KB, fetched ${fetched / 1024} KB"
        fun ends(what: String, s: State, again: Long?): Rest { last = "$what (${told()})"; env.say("no live picture, ${told()}: $what"); return Rest(again?.let { env.now() + it }, s) }
        // one that is not there today comes at the next start
        val kit = env.kit(build) ?: return Rest(null, State.KIT)
        try {
            if (!kit.has(job.outfit.race, job.outfit.sex)) return Rest(null, State.KIT)
            val native = Watched(env.native(::stop) ?: return Rest(null, State.KIT))
            val local = env.files().also { files = it }
            val unknown = HashSet<Int>()
            fun file(n: Int): ByteArray? {
                kit.body(n)?.let { return it }
                val k = kit.keys(n) ?: run { unknown += n; return null }
                return (env.kept(k) ?: local.read(k, MOST))?.also { read += n }
            }
            for (round in 0..ROUNDS) {
                checkpoint()
                val r = env.maker(kit::table, ::file, native, { env.freeMb?.also { low = minOf(low, it) } }, ::checkpoint, goOn()).make(job.outfit, job.choices)
                if (r is FigureMaker.Made) {
                    store.made(job) { env.save(r, it) }
                    made++; last = "made (${told()})"
                    env.say("live picture made, ${told()}, ${r.files} files")
                    return null
                }
                r as FigureMaker.No
                checkpoint()                                           // a stop inside the program comes back as its answer
                if (kit.broken) return ends("the kit does not read", State.KIT, null)
                if (r.later) return ends(r.why, State.MEMORY, MEMORY_MS)
                if (native.failed && r.missing.isEmpty()) return fault(job, r.why, ::ends)
                if (r.missing.isEmpty()) {
                    if (r.again) return ends(r.why, State.KIT, null)
                    // the rules' own word: it can never be drawn, here or at the start screen
                    store.failed(job, r.why, emptyList(), again = false)
                    return ends(r.why, State.UNHAD, null)
                }
                // the skin of a model that was not here when the kit was made: noted ([FigureKit.came]), looked into at the next start
                if (r.missing.any { it.file in unknown || it.kind == FigureKind.TABLE }) return ends("${r.missing.size} files the kit does not know", State.KIT, null)
                if (round == ROUNDS) return ends("${r.missing.size} files are still missing", State.UNHAD, null)
                warm = env.now()
                when (val a = env.bring(job.key, r.missing, kit::keys, ::stop, ::checkpoint)) {
                    is FigureNet.Brought -> fetched += a.bytes
                    is FigureNet.Waits -> { checkpoint(); return ends("missing art waits for Wi-Fi", State.WIFI, WIFI_MS) }
                    is FigureNet.No -> { checkpoint(); return ends("missing art not brought: ${a.why}", if (a.lost) State.SERVERS else State.UNHAD, if (a.lost) SERVERS_MS else null) }
                }
            }
            return null
        } catch (e: Stop) {
            stops++; last = "stopped: ${e.why} (${told()})"
            env.say("live picture stopped, ${told()}: ${e.why}")
            return null
        } catch (e: IOException) { return ends("it cannot be saved (${e.message})", State.DISK, SERVERS_MS)
        } catch (e: OutOfMemoryError) { return ends("out of memory", State.MEMORY, SERVERS_MS)
        } catch (e: Exception) { return fault(job, e.toString().take(160), ::ends)
        } finally { files?.close(); kit.came(read); kit.close() }
    }
    /** once more, then not in this game: the start screen's own try says what it is */
    private fun fault(job: FigureStore.Job, why: String, ends: (String, State, Long?) -> Rest): Rest {
        val n = (faults[job.key] ?: 0) + 1; faults[job.key] = n
        return ends(why, State.FAILED, if (n < FAULTS) FAULT_MS else null)
    }

    companion object {
        const val CALM_MS = 60_000L
        const val APART_MS = 5_000L
        const val WARM_MS = 5 * 60_000L
        /** a warning lapses after this where [PLENTY_MB] are free: devices with 12 / 16 GB warn after a loading screen with 4 GB and more free */
        const val WARNED_MS = 60_000L
        const val PLENTY_MB = 2_048L
        /** does Android's warning ([at]) still count? For the rest of the game on an 8 GB device ([small]); elsewhere for a while, longer with little free */
        fun warnedNow(small: Boolean, at: Long, gameStartedAt: Long, freeMb: Long?, now: Long): Boolean =
            IndoorIdle.Beside.pressure(small, at, gameStartedAt, now) && (small || (freeMb ?: 0L) < PLENTY_MB || now - at < WARNED_MS)
        private const val SHORT_MS = 1_000L
        private const val POLL_MS = 5_000L
        private const val LONG_MS = 15_000L
        private const val MEMORY_MS = 60_000L
        private const val WIFI_MS = 5 * 60_000L
        private const val SERVERS_MS = 10 * 60_000L
        private const val FAULT_MS = 30_000L
        private const val FAULTS = 2
        private const val ROUNDS = 5
        /** a file of gear is far smaller; a body, which is not, comes from the kit */
        private const val MOST = 8L shl 20
    }
}

object LiveFigure {
    /**
     * THE DRAWING PROGRAM ([FigureHelper], a process of its own; a test sets another); [stop] is asked while it works. null = this
     * build has none: no picture during play, and nothing is made for one. Never [FigureNative]: that one draws inside this process.
     */
    @Volatile var native: (ctx: Context, stop: () -> Boolean) -> FigureMaker.Native? = { ctx, stop -> FigureHelper.of(ctx, stop).takeIf { it.available } }

    @Volatile private var app: Context? = null
    @Volatile private var one: LiveRun? = null
    private val lock = Object()
    private var thread: Thread? = null
    private var again = false
    private var owner: Any? = null

    /** can a picture come during play in this build? */
    fun able(ctx: Context): Boolean { if (app == null) app = ctx.applicationContext; return able() }
    fun able(): Boolean {
        val c = app ?: return false; val n = native
        known?.let { if (it.first === n) return it.second }
        return runCatching { n(c) { false } != null }.getOrDefault(false).also { known = n to it }
    }
    @Volatile private var known: Pair<Any, Boolean>? = null

    /** a fight is on, by the bottom screen's own word. Its end asks at once */
    @Volatile var fight = false
        set(on) { val was = field; field = on; if (was && !on) ask() }
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    /** told (on its own thread) when [state] changed */
    fun onState(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }
    internal val state: LiveRun.State? get() = one?.state
    /** the same for a picture that is known to be the older one: between two looks its turn just has not come */
    internal val oldState: LiveRun.State? get() = state ?: LiveRun.State.SOON.takeIf { one?.who != null && running() && able() }
    private fun running() = GameLife.startedAtMs != 0L && GameLife.endedAt < GameLife.startedAtMs
    fun report(ctx: Context): String = if (!able(ctx)) "This build has no drawing program" else one?.report() ?: "nothing asked yet"

    /** [by]'s character is the one to keep up; null = none (its room went). Nothing runs while the setting is off */
    fun show(ctx: Context, by: Any, store: FigureStore, who: String?) {
        synchronized(lock) {
            if (who == null && owner !== by) return
            owner = if (who == null) null else by
            if (app == null) app = ctx.applicationContext
            if (one == null) { if (who == null) return; one = LiveRun(store, Here(ctx.applicationContext)); life }
            if (one!!.who == who) return
            one!!.who = who
        }
        ask()
    }
    /** steps of the face picker follow each other: the picture waits for the last one */
    fun settle() { one?.notBefore = System.currentTimeMillis() + FigureWish.SETTLE_MS }

    private val life by lazy { GameLife.onLife {
        val e = GameLife.lastEvent
        synchronized(lock) { if (e == "started") fresh = true }
        ask()
    } }
    private var fresh = false

    /** the outfit, the face or the game changed. Its thread is there only while something waits */
    fun ask() {
        val r = one ?: return
        if (thread == null && (!Settings.characterPicture || r.who == null || !able())) return
        r.asked = true
        synchronized(lock) {
            again = true
            if (thread == null) thread = Thread({ work(r) }, "figure-live").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() } else lock.notifyAll()
        }
    }
    private fun work(r: LiveRun) {
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_LOWEST) }
        while (true) {
            synchronized(lock) { again = false; if (fresh) { fresh = false; r.newGame() } }
            val ms = try { r.step() ?: r.rest() } catch (e: Throwable) { FigureStep.say("live picture: ${e.toString().take(160)}"); null }
            synchronized(lock) {
                if (!again) { if (ms == null) { thread = null; return }; lock.wait(ms.coerceAtLeast(1L)) }
            }
        }
    }

    private class Here(private val ctx: Context) : LiveRun.Env {
        override val on get() = Settings.characterPicture
        override val able get() = LiveFigure.able()
        override val game get() = running()
        override val world get() = GameLife.worldNow && !GameLife.awayNow
        override val loading get() = GameLife.loadingNow
        override val calmMs get() = GameLife.calmMs()
        override val fight get() = LiveFigure.fight
        override val warned get() = LiveRun.warnedNow(small, MemWatch.pressureAt, GameLife.startedAtMs, freeMb, now())
        override val busy get() = LauncherHooks.filesBusy() || IndoorSchedulerStep.holdsFiles() || ArtHarvest.workingNow()
        override val freeMb get() = GameLife.memAvailableMiB()
        override val small get() = DeviceTier.eightGb()
        override val wifi get() = FigureNet.wifi(ctx)
        override fun now() = System.currentTimeMillis()
        /** read once in each run of the game: its folder is not touched again for it */
        private var read = "" to 0L
        override fun build(): String? {
            if (read.first.isEmpty() || read.second != GameLife.startedAtMs) read = GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second.orEmpty() to GameLife.startedAtMs
            return read.first
        }
        override fun kit(build: String) = FigureKit.of(FigureStep.kitRoot(ctx), build)
        override fun files() = CascLocal.Finder(File(GameFiles.gameRoot(ctx), "Data/data"))
        override fun native(stop: () -> Boolean) = LiveFigure.native(ctx, stop)
        /** brought for a picture before, or by the art as it came (packed) */
        override fun kept(k: FigureNet.Keys): ByteArray? = FigureNet.of(ctx).kept(k.content)
            ?: File(ctx.cacheDir, "casc/data/${k.encoded.take(2)}/${k.encoded.substring(2, 4)}/${k.encoded}").takeIf { it.isFile && it.length() < 8L shl 20 }
                ?.let { runCatching { FigureNet.unpack(it.readBytes(), k) }.getOrNull() }
        override fun bring(key: String, need: List<FigureNeed>, known: (Int) -> FigureNet.Keys?, stop: () -> Boolean, checkpoint: () -> Unit): FigureNet.Answer =
            FigureNet.of(ctx).bring(key, need, FigureNet.source(ctx, GameFiles.gameRoot(ctx), stop, known), Settings.characterArtSince, stop, checkpoint)
        override fun save(m: FigureMaker.Made, f: File) = FigureStep.save(m, f)
        override fun say(l: String) = FigureStep.say(l)
        override fun over() = CdnArchives.forget()                     // some MB nobody needs beside the game
        override fun changed() = listeners.forEach { runCatching { it() } }
    }
}
