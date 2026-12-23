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
    private const val ROUNDS = 4

    /** pictures are wished and may be tried now (not while the game's files are written). Cheap: asked at every start of the art */
    fun due(ctx: Context): Boolean = runCatching {
        dueNow(Settings.characterPicture, System.currentTimeMillis() < nextTry || LauncherHooks.filesBusy(), { FigureNative.available }) {
            val build = GameFiles.activeBuild(GameFiles.gameRoot(ctx))?.second
            if (build == null) 0 else dueJobs(ctx, FigureStore.of(ctx), build).size
        }
    }.getOrDefault(false)

    /** the network is looked at only while downloads are on */
    private fun dueJobs(ctx: Context, store: FigureStore, build: String) =
        if (Settings.characterArt) store.due(build, Settings.characterArtSince, FigureNet.wifi(ctx)) else store.due(build)

    /** the gates in their order: a switch that is off asks nothing further. Pure (the tests) */
    internal fun dueNow(on: Boolean, waiting: Boolean, library: () -> Boolean, wished: () -> Int): Boolean = on && !waiting && library() && wished() > 0

    /** the files could not be opened (not every return to the start screen tries again) */
    fun openFailed(why: String) { nextTry = System.currentTimeMillis() + 10 * 60_000L; say("no picture: $why") }

    /** false = not enough memory to open the game files for a picture: nothing is remembered, the next run asks again */
    fun enough(): Boolean = (GameLife.memAvailableMiB() ?: Long.MAX_VALUE) >= FigureMaker.START_MB

    /**
     * Every picture due, one after the other. Only the run's own stops leave it (InterruptedException); whatever else goes wrong is
     * remembered for that outfit and never reaches the art run.
     */
    fun run(ctx: Context, g: GameFiles, checkpoint: () -> Unit, letGoAsked: () -> Boolean) {
        val store = FigureStore.of(ctx)
        val jobs = dueJobs(ctx, store, g.buildKey)
        val log = g.log; g.log = null
        try {
            for (j in jobs) {
                checkpoint()
                if (!Settings.characterPicture) return             // switched off meanwhile
                GameLife.memAvailableMiB()?.let { if (it < FigureMaker.OPEN_MB) { say("no picture: low memory ($it MB)"); return } }
                one(ctx, store, g, j, checkpoint, letGoAsked)
            }
        } finally {
            g.log = log
            if (Settings.characterArt) CdnArchives.forget()        // the archives' indexes: some MB nobody needs beside the game
        }
    }

    /** one outfit: drawn, or what it lacks is brought (when the player allows it) and it is drawn again, in the same run */
    private fun one(ctx: Context, store: FigureStore, g: GameFiles, j: FigureStore.Job, checkpoint: () -> Unit, letGoAsked: () -> Boolean) {
        val net = FigureNet.of(ctx)
        // a model names its textures only once it is here
        for (round in 0..ROUNDS) {
            val r = attempt(store, net, g, j, checkpoint, letGoAsked) ?: return
            var wifi = false; var more = false
            if (Settings.characterArt && !r.later && r.missing.isNotEmpty() && round < ROUNDS) {
                val t0 = System.currentTimeMillis()
                val a = try { net.bring(j.key, r.missing, FigureNet.source(ctx, g), Settings.characterArtSince, letGoAsked, checkpoint)
                } catch (e: InterruptedException) { throw e } catch (e: Throwable) { FigureNet.No(e.toString().take(160)) }
                when (a) {
                    is FigureNet.Brought -> { say("brought ${a.files} files, ${a.bytes / 1024} KB in ${System.currentTimeMillis() - t0} ms"); more = true }
                    is FigureNet.Waits -> { say("missing art waits for Wi-Fi"); wifi = true }
                    is FigureNet.No -> say("missing art not brought: ${a.why}")
                }
            }
            if (more) continue
            if (!r.later) runCatching { store.failed(j, r.why, r.missing, r.again, wifi) }
            return
        }
    }

    /** null = done (or nothing can be saved), else why there is no picture */
    private fun attempt(store: FigureStore, net: FigureNet, g: GameFiles, j: FigureStore.Job, checkpoint: () -> Unit, letGoAsked: () -> Boolean): FigureMaker.No? {
        val t0 = System.currentTimeMillis(); val m0 = GameLife.memAvailableMiB()
        var low = m0 ?: 0L
        val what = "race ${j.outfit.race} sex ${j.outfit.sex}, ${j.outfit.worn.size} pieces, ${j.outfit.worn.values.count { it.second != null }} looks told"
        // a full disk: the picture could not be kept either
        runCatching { store.begin(j.key) }.onFailure { openFailed("nothing can be saved (${it.message})"); return null }
        val r = try {
            val maker = FigureMaker(g::readLocalTable, { n -> g.readLocal(n) ?: net.keptBy { g.contentKey(n) } }, Drawing(letGoAsked), { GameLife.memAvailableMiB()?.also { low = minOf(low, it) } }, checkpoint)
            maker.make(j.outfit, j.choices) { store.options(j.outfit, it) }.also { if (it is FigureMaker.Made) store.made(j) { f -> save(it, f) } }
        } catch (e: InterruptedException) { throw e
        } catch (e: OutOfMemoryError) { FigureMaker.No("out of memory", again = true)
        } catch (e: Throwable) { Log.w(TAG, "picture", e); FigureMaker.No(e.toString().take(160), again = true)
        } finally { runCatching { store.end(j.key) } }
        val t = "$what: ${System.currentTimeMillis() - t0} ms, free memory $m0 MB, lowest $low MB"
        return when (r) {
            is FigureMaker.Made -> { say("picture made, $t, ${r.files} files" + r.notes.take(4).joinToString("") { "; $it" }); null }
            is FigureMaker.No -> {
                say("no picture, $t: ${r.why}" + if (r.missing.isEmpty()) "" else "; ${r.missing.size} missing: " + r.missing.take(8).joinToString(" ") { "${it.file}" })
                r
            }
        }
    }

    private fun say(l: String) { Log.i(TAG, l); runCatching { DiagLog.event("figure", l) } }

    /** premultiplied ARGB ints -> a WebP with a clear ground */
    internal fun save(m: FigureMaker.Made, f: File) {
        val b = Bitmap.createBitmap(FigureMaker.W, FigureMaker.H, Bitmap.Config.ARGB_8888)
        // a Bitmap's memory is R, G, B, A on a device, but B, G, R, A off it (the tests): asked, not assumed
        val p = m.argb
        val red = IntArray(1); Bitmap.createBitmap(intArrayOf(0xFFFF0000.toInt()), 1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.wrap(red))
        if (red[0] and 0xFF == 0xFF) for (i in p.indices) { val c = p[i]; p[i] = (c and 0xFF00FF00.toInt()) or (c ushr 16 and 0xFF) or (c and 0xFF shl 16) }
        b.copyPixelsFromBuffer(IntBuffer.wrap(p))
        @Suppress("DEPRECATION")
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        try { FileOutputStream(f).use { check(b.compress(fmt, 90, it)) { "the picture could not be packed" } } } finally { b.recycle() }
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
