package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.IntBuffer

/**
 * THE CHARACTER PICTURES' TURN IN THE ART RUN ([ArtHarvest]: its worker, its open game files, its stops). Off, without the library or
 * with nothing wished it reads nothing at all. One line in the log per picture: made or why not, the time, the memory; never a name.
 */
object FigureStep {
    const val ID = "figure"
    private const val TAG = "WCFIGURE"
    @Volatile private var nextTry = 0L
    /** how often one outfit may bring files and be tried again in a run */
    private const val ROUNDS = 5

    /** pictures are wished and may be tried now (not while the game's files are written). Cheap: asked at every start of the art */
    fun due(ctx: Context): Boolean = runCatching {
        dueNow(Settings.characterPicture, resting || LauncherHooks.filesBusy(), { FigureNative.available }) {
            val build = GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second
            if (build == null) 0 else FigureStore.of(ctx).let { dueJobs(ctx, it, build).size + it.headsDue(build).size + if (kitDue(ctx, it, build)) 1 else 0 }
        }
    }.getOrDefault(false)

    private fun dueJobs(ctx: Context, store: FigureStore, build: String) = store.due(build, Settings.characterArtSince, FigureNet.wifi(ctx))

    /** what a picture during play is made from ([FigureKit]) is missing, and this build can draw one then */
    private fun kitDue(ctx: Context, store: FigureStore, build: String): Boolean =
        build.isNotEmpty() && LiveFigure.able(ctx) && !store.gaveUp(FigureKit.stamp(build)) && FigureKit.due(kitRoot(ctx), build, store.bodies())
    fun kitRoot(ctx: Context) = File(ctx.applicationContext.noBackupFilesDir, "figure-kit")

    /** the gates in their order: a switch that is off asks nothing further. Pure (the tests) */
    internal fun dueNow(on: Boolean, waiting: Boolean, library: () -> Boolean, wished: () -> Int): Boolean = on && !waiting && library() && wished() > 0

    /** nothing can be done now (not every return to the start screen tries again) */
    fun openFailed(why: String, restMs: Long = REST_MS) { nextTry = System.currentTimeMillis() + restMs; say("no picture: $why"); ran(FigureSays.codeOf(why), why) }
    private fun ran(code: FigureSays.Code, why: String) { runCatching { FigureStore.known()?.ran(code, why) } }
    /** Play took the turn away. Never said of a run that only met a game already up; one that had [begun] met none */
    fun cut(begun: Boolean = false) { if (begun || !LauncherHooks.gameUp()) { say("no picture: Play came first"); ran(FigureSays.Code.PLAY, "Play came first") } }
    private const val REST_MS = 10 * 60_000L
    /** nothing was opened for it, so it may be asked again soon */
    const val SOON_MS = 2 * 60_000L
    /** no picture is tried until then */
    val resting: Boolean get() = System.currentTimeMillis() < nextTry

    /**
     * Before the game files open for a picture alone: until the indoor maps' builder has let its own copy go ([held]; it stops at its next
     * step, some of them long), then until the memory is back. null = open them, else why not. [nap] a second; it throws the run's stops
     */
    fun waitToOpen(held: () -> Boolean, enough: () -> Boolean, busy: () -> Boolean, nap: () -> Unit): String? {
        for (i in 0 until 75) { if (!held() || busy()) break; nap() }
        if (held()) return "the indoor maps still have the game files"
        // a closed game's memory comes back slowly; nothing asks again while the start screen just stands there
        for (i in 0 until 90) { if (enough() || busy()) break; nap() }
        return if (enough()) null else "low memory"
    }

    /** true = with the game files open too little is left to draw: the open is not repeated at every return to the start screen */
    fun tooLittle(freeMb: Long?): Boolean {
        if (freeMb == null || freeMb >= FigureMaker.OPEN_MB) return false
        openFailed("low memory ($freeMb MB)")
        return true
    }

    /** how long Play may wait for a picture that is on its way: most players press it seconds after the app opens and leave through the
     *  menu's Exit game, which closes the app, so the start screen never had the time */
    const val GRACE_MS = 20_000L
    /** what Play may wait for, as a question: is it done? null = nothing (off, nothing due, resting, or waited for before). The picture and
     *  what a picture during play is made from, each counted for itself, both within the one [GRACE_MS] */
    fun grace(ctx: Context): (() -> Boolean)? = runCatching {
        if (!dueNow(Settings.characterPicture, resting || LauncherHooks.filesBusy(), { FigureNative.available }) { 1 }) return null
        val store = FigureStore.of(ctx); val from = store.now()
        val build = GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second ?: return null
        val picture = dueJobs(ctx, store, build).firstOrNull()?.key?.takeIf { store.grace(it) }
        val kit = kitDue(ctx, store, build) && FigureKit.work(kitRoot(ctx), build, store.bodies())?.let(store::grace) == true
        if (picture == null && !kit) null else ({ (picture == null || store.settled(picture, from)) && (!kit || !kitDue(ctx, store, build)) })
    }.getOrNull()

    // ---- the mark of a crash ([FigureStore.begin]) and the app's own close, which is none

    private var marked: Pair<FigureStore, String>? = null
    private var leaving = false
    /** false = the app is closing: nothing is begun any more. Throws when nothing can be saved */
    fun begin(store: FigureStore, key: String): Boolean = synchronized(this) {
        if (leaving) return false
        store.begin(key); marked = store to key
        true
    }
    private fun end(store: FigureStore, key: String) { synchronized(this) { marked = null }; runCatching { store.end(key) } }
    /** DS Forever closes for good, also in the middle of a drawing: no failure of that picture (the process ends a moment later) */
    fun appExit() = synchronized(this) { leaving = true; marked?.let { (s, k) -> runCatching { s.end(k) } }; marked = null }
    fun resetForTest() { synchronized(this) { leaving = false; marked = null }; nextTry = 0L }

    /** false = not enough memory to open the game files for a picture */
    fun enough(): Boolean = (GameLife.memAvailableMiB() ?: Long.MAX_VALUE) >= FigureMaker.START_MB

    /**
     * Every picture due, one after the other. Only the run's own stops leave it (InterruptedException); whatever else goes wrong is
     * remembered for that outfit and never reaches the art run.
     */
    fun run(ctx: Context, g: GameFiles, checkpoint: () -> Unit, letGoAsked: () -> Boolean) {
        val store = FigureStore.of(ctx)
        val jobs = dueJobs(ctx, store, g.buildKey)
        val log = g.log; g.log = null
        val read = HashSet<Int>()
        try {
            for (j in jobs) {
                checkpoint()
                if (!Settings.characterPicture) return             // switched off meanwhile
                if (tooLittle(GameLife.memAvailableMiB())) return
                one(ctx, store, g, j, read, checkpoint, letGoAsked)?.let { openFailed(it); return }
            }
            if (LiveFigure.able(ctx)) FigureKit.came(kitRoot(ctx), g.buildKey, read)      // a model the kit had to do without
            // before the heads: Play often comes within seconds
            if (kitDue(ctx, store, g.buildKey)) {
                checkpoint()
                if (!Settings.characterPicture) return
                if (tooLittle(GameLife.memAvailableMiB())) return
                kit(ctx, store, g, checkpoint)
            }
            for (j in store.headsDue(g.buildKey)) {
                checkpoint()
                if (!Settings.characterPicture) return
                if (tooLittle(GameLife.memAvailableMiB())) return
                heads(ctx, store, g, j, checkpoint, letGoAsked)
            }
        } finally {
            g.log = log
            CdnArchives.forget()        // the archives' indexes: some MB nobody needs beside the game
        }
    }

    /** one outfit: drawn, or what it lacks is brought (Wi-Fi only) and it is drawn again, in the same run. Not null = why the
     *  others wait too: low memory, or files that were asked for and did not come */
    private fun one(ctx: Context, store: FigureStore, g: GameFiles, j: FigureStore.Job, read: MutableSet<Int>, checkpoint: () -> Unit, letGoAsked: () -> Boolean): String? {
        val net = FigureNet.of(ctx)
        var lost = false; var brought = ""
        // a model names its textures only once it is here
        for (round in 0..ROUNDS) {
            val r = attempt(store, net, g, j, read, checkpoint, letGoAsked) ?: return null
            if (r.later) return r.why
            var wifi = false; var more = false
            if (r.missing.isNotEmpty() && round < ROUNDS) {
                val t0 = System.currentTimeMillis()
                // the tables first, alone: they are the game build's, not this outfit's, with a limit of their own
                val tables = r.missing.filter { it.kind == FigureKind.TABLE }
                val whose = if (tables.isNotEmpty()) "tables ${g.buildKey}" else j.key
                val a = try { net.bring(whose, tables.ifEmpty { r.missing }, FigureNet.source(ctx, g, letGoAsked), Settings.characterArtSince, letGoAsked, checkpoint)
                } catch (e: InterruptedException) { throw e } catch (e: Throwable) { FigureNet.No(e.toString().take(160)) }
                when (a) {
                    is FigureNet.Brought -> { say("brought ${a.files} files, ${a.bytes / 1024} KB in ${System.currentTimeMillis() - t0} ms"); more = true }
                    is FigureNet.Waits -> { say("missing art waits for Wi-Fi"); wifi = true }
                    is FigureNet.No -> { say("missing art not brought: ${a.why}"); lost = a.lost; brought = "; not brought: ${a.why}" }
                }
            }
            if (more) continue
            runCatching { store.failed(j, r.why + brought, r.missing, r.again, wifi, lost) }
            // servers that do not answer cost up to two minutes per outfit with the game's files open
            return if (lost) "the servers do not answer, the rest waits" else null
        }
        return null
    }

    /** null = done (or nothing can be saved), else why there is no picture */
    private fun attempt(store: FigureStore, net: FigureNet, g: GameFiles, j: FigureStore.Job, read: MutableSet<Int>, checkpoint: () -> Unit, letGoAsked: () -> Boolean): FigureMaker.No? {
        val t0 = System.currentTimeMillis(); val m0 = GameLife.memAvailableMiB()
        var low = m0 ?: 0L
        val what = "race ${j.outfit.race} sex ${j.outfit.sex}, ${j.outfit.worn.size} pieces, ${j.outfit.worn.values.count { it.second != null }} looks told"
        // a full disk: the picture could not be kept either
        if (!runCatching { begin(store, j.key) }.getOrElse { openFailed("nothing can be saved (${it.message})"); return null }) return null
        val r = try {
            val maker = FigureMaker(g::readLocalTable, { n -> (g.readLocal(n) ?: net.keptBy { g.contentKey(n) })?.also { read += n } }, Drawing(letGoAsked), { GameLife.memAvailableMiB()?.also { low = minOf(low, it) } }, checkpoint)
            maker.make(j.outfit, j.choices) { store.options(j.outfit, it) }.also { if (it is FigureMaker.Made) store.made(j) { f -> save(it, f) } }
        } catch (e: InterruptedException) { throw e
        } catch (e: OutOfMemoryError) { FigureMaker.No("out of memory", again = true)
        } catch (e: Throwable) { Log.w(TAG, "picture", e); FigureMaker.No(e.toString().take(160), again = true)
        } finally { end(store, j.key) }
        val t = "$what: ${System.currentTimeMillis() - t0} ms, free memory $m0 MB, lowest $low MB"
        return when (r) {
            is FigureMaker.Made -> { say("picture made, $t, ${r.files} files" + r.notes.take(4).joinToString("") { "; $it" }); ran(FigureSays.Code.FINE, "picture made, $t"); null }
            is FigureMaker.No -> {
                say("no picture, $t: ${r.why}" + if (r.missing.isEmpty()) "" else "; ${r.missing.size} missing: " + r.missing.take(8).joinToString(" ") { "${it.file}" })
                ran(FigureSays.codeOf(r.why), "no picture, $t: ${r.why}")
                r
            }
        }
    }

    /** what a picture during play is made from. A stop keeps the pieces that are done; a fault is tried once more, then tomorrow */
    private fun kit(ctx: Context, store: FigureStore, g: GameFiles, checkpoint: () -> Unit) {
        val t0 = System.currentTimeMillis(); val key = FigureKit.stamp(g.buildKey); val root = kitRoot(ctx); val net = FigureNet.of(ctx)
        if (!runCatching { begin(store, key) }.getOrElse { openFailed("nothing can be saved (${it.message})"); return }) return
        tried(store, key, "kit for pictures during play") {
            FigureKit.make(root, g.buildKey, store.bodies(), FigureKit.From(g::readLocalTable, { n -> g.readLocal(n) ?: net.keptBy { g.contentKey(n) } }, g::keys, FigureNative::slim)) {
                checkpoint()
                GameLife.memAvailableMiB()?.let { if (it < FigureMaker.GO_ON_MB) throw FigureMaker.Low("low memory ($it MB)") }
            }
            say("kit for pictures during play: ${FigureKit.say(root, g.buildKey)}, ${System.currentTimeMillis() - t0} ms")
        }
    }

    /** the face picker's small pictures. Without them it has names, colours and numbers, so a failure is only said */
    private fun heads(ctx: Context, store: FigureStore, g: GameFiles, j: FigureStore.Job, checkpoint: () -> Unit, letGoAsked: () -> Boolean) {
        val t0 = System.currentTimeMillis()
        if (!runCatching { begin(store, j.key) }.getOrElse { openFailed("nothing can be saved (${it.message})"); return }) return
        tried(store, j.key) {
            val options = store.options(j.outfit.race, j.outfit.sex, j.outfit.cls)
            val net = FigureNet.of(ctx)
            val s = FigureMaker(g::readLocalTable, { n -> g.readLocal(n) ?: net.keptBy { g.contentKey(n) } }, Drawing(letGoAsked), { GameLife.memAvailableMiB() }, checkpoint).heads(j.outfit, j.choices, options)
            store.headsMade(j, s?.choices.orEmpty()) { f -> save(s!!.argb, s.w, s.h, f) }
            say("race ${j.outfit.race} sex ${j.outfit.sex}: ${s?.choices?.size ?: 0} heads, ${System.currentTimeMillis() - t0} ms")
        }
    }

    /** the heads' failures. No memory or a full disk is not their fault; any other leaves the mark of a crash behind ([FigureStore.begin]):
     *  one more try, not again at every close, and the heads of the face before stay. A table that is not here is such a fault too: it may
     *  never come */
    fun tried(store: FigureStore, key: String, what: String = "heads", work: () -> Unit) {
        var fault = false
        try { work() } catch (e: InterruptedException) { throw e
        } catch (e: FigureMaker.NoTable) { fault = true; say("no $what: ${e.message}")
        } catch (e: FigureMaker.Low) { openFailed("$what: ${e.message}")
        } catch (e: java.io.IOException) { openFailed("the $what cannot be saved (${e.message})")
        } catch (e: Throwable) {
            fault = true; Log.w(TAG, what, e); say("no $what: ${e.toString().take(160)}")
        } finally { if (!fault) end(store, key) else synchronized(this) { marked = null } }     // that mark stays, whatever comes
    }

    /** the log and the kept report log */
    fun say(l: String) { Log.i(TAG, l); runCatching { DiagLog.event("figure", l) } }

    /** premultiplied ARGB ints -> a WebP with a clear ground */
    fun save(m: FigureMaker.Made, f: File) = save(m.argb, FigureMaker.W, FigureMaker.H, f)
    fun save(p: IntArray, w: Int, h: Int, f: File) {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // a Bitmap's memory is R, G, B, A on a device, but B, G, R, A off it (the tests): asked, not assumed
        val red = IntArray(1); Bitmap.createBitmap(intArrayOf(0xFFFF0000.toInt()), 1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.wrap(red))
        if (red[0] and 0xFF == 0xFF) for (i in p.indices) { val c = p[i]; p[i] = (c and 0xFF00FF00.toInt()) or (c ushr 16 and 0xFF) or (c and 0xFF shl 16) }
        b.copyPixelsFromBuffer(IntBuffer.wrap(p))
        @Suppress("DEPRECATION")
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        try { FileOutputStream(f).use { if (!b.compress(fmt, 90, it)) throw java.io.IOException("the picture could not be written") } } finally { b.recycle() }
    }

    /** the library, given up as soon as the run is asked to let go */
    private class Drawing(val letGoAsked: () -> Boolean) : FigureMaker.Native {
        private var said = ""
        private fun <T> told(r: T): T { said = FigureNative.lastError(); return r }
        override fun slim(m2: ByteArray) = told(FigureNative.slim(m2))
        override fun needs(desc: String, blobs: Array<ByteArray>) = told(FigureNative.needs(desc, blobs))
        override fun lastError() = said
        override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray? {
            val stop = BooleanArray(1)
            val watch = Thread({ try { while (!letGoAsked()) Thread.sleep(50); stop[0] = true } catch (_: InterruptedException) { } }, "figure-stop")
            watch.isDaemon = true; watch.start()
            return try { told(FigureNative.drawUntil(desc, blobs, w, h, stop)) } finally { watch.interrupt() }
        }
    }
}
