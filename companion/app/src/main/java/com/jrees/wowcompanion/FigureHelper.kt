package com.jrees.wowcompanion

import android.content.Context
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The drawing in a process of its own, for pictures made WHILE THE GAME RUNS: libfiguredraw.so, a program built beside libfigure.so
 * (tools/figure_native/build_android.sh; its files are explained in draw/job.h there). It answers what [FigureNative] answers, but a
 * crash or a lack of memory in it costs one picture, never this process, which shows the game. One job is one start of it, 10 s at most.
 * Not in git: without it there is no picture during play ([available]).
 *
 * The caller's thread waits for the program and has to: Android ends the program with the THREAD that started it.
 */
internal class FigureHelper(private val program: File, private val dir: File, private val stopAsked: () -> Boolean = { false },
                            private val start: (List<String>) -> Child = ::Spawned, private val limitMs: Long = LIMIT_MS) : FigureMaker.Native {
    /** a started program */
    interface Child {
        /** null = still at work; its exit code; [SIGNAL] + n = ended by signal n; [GONE] = ended, and nobody can say how */
        fun end(): Int?
        fun kill()
    }

    val available: Boolean get() = program.isFile && program.canExecute()
    private var said = ""
    /** as [FigureNative.lastError]; "out of memory", "stopped"; [fault] = the program itself failed, which says nothing about the outfit */
    override fun lastError() = said

    override fun slim(m2: ByteArray): ByteArray? = run("slim", BYTES, "", arrayOf(m2)) { d, n -> ByteArray(n).also(d::readFully) }

    /** it looks at the models only: of the unpacked textures, the big part, the program gets the first line */
    override fun needs(desc: String, blobs: Array<ByteArray>): IntArray? = run("needs", IDS, desc, blobs, sizeOf = { if (texture(it)) minOf(it.size, 12) else it.size }, read = ::ints)

    override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray? =
        run("draw", PICTURE, desc, blobs, w, h) { d, n -> if (n.toLong() == 4L * w * h) ints(d, n) else throw IOException("$n bytes for $w x $h") }

    private fun texture(b: ByteArray) = b.size > 12 && b[0] == 'R'.code.toByte() && b[1] == 'G'.code.toByte() && b[2] == 'B'.code.toByte() && b[3] == 'A'.code.toByte()
    private fun ints(d: DataInputStream, n: Int): IntArray {
        if (n % 4 != 0) throw IOException("$n bytes of numbers")
        val b = ByteArray(n).also(d::readFully)
        return IntArray(n / 4).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it) }
    }

    private class Stopped : Exception()

    private fun <T> run(mode: String, kind: Int, desc: String, blobs: Array<ByteArray>, w: Int = 0, h: Int = 0, sizeOf: (ByteArray) -> Int = { it.size },
                        read: (DataInputStream, Int) -> T): T? {
        said = ""
        var input: File? = null; var output: File? = null
        try {
            pause()
            sweep()
            input = File.createTempFile(PREFIX, ".in", dir.also { it.mkdirs() }); output = File(dir, input.name.removeSuffix(".in") + ".out")
            write(input, desc, blobs, w, h, sizeOf)
            val code = try { wait(start(listOf(program.path, mode, input.path, output.path))) } catch (e: IOException) { return no("$FAULT did not start: ${e.message}") } catch (e: LinkageError) { return no("$FAULT did not start: ${e.message}") }
            return when {
                code == null -> no("$FAULT took more than ${limitMs / 1000} s")
                code == 0 || code == GONE && output.isFile -> try { DataInputStream(FileInputStream(output).buffered()).use { answer(it, output.length(), kind, read) } } catch (e: IOException) { no("$FAULT gave no readable answer: ${e.message}") }
                code == NO_MEMORY -> no("out of memory")
                code == BAD_INPUT -> no("$FAULT did not accept its input")
                code == NO_OUTPUT -> no("$FAULT could not write its answer")
                code == NO_PROGRAM -> no("$FAULT did not start")
                code == GONE -> no("$FAULT is gone without an answer")
                code > SIGNAL -> no("$FAULT crashed (signal ${code - SIGNAL})")
                else -> no("$FAULT ended with $code")
            }
        } catch (e: Stopped) { return no("stopped")
        } catch (e: InterruptedException) { Thread.currentThread().interrupt(); return no("stopped")
        } catch (e: OutOfMemoryError) { return no("out of memory")
        } catch (e: IOException) { return no("$FAULT could not be given its files: ${e.message}")
        } finally { input?.delete(); output?.let { it.delete(); File(it.path + ".part").delete() } }
    }
    private fun no(why: String): Nothing? { said = why; return null }
    private fun pause() { if (stopAsked()) throw Stopped() }

    /** straight from the arrays to the file, one after the other: no second copy of them in memory */
    private fun write(f: File, desc: String, blobs: Array<ByteArray>, w: Int, h: Int, sizeOf: (ByteArray) -> Int) = FileOutputStream(f).use { o ->
        fun numbers(vararg n: Int) = ByteBuffer.allocate(4 * n.size).order(ByteOrder.LITTLE_ENDIAN).also { b -> n.forEach(b::putInt) }.array()
        val text = desc.toByteArray()
        o.write("FGJ1".toByteArray()); o.write(numbers(w, h, text.size)); o.write(text); o.write(numbers(blobs.size))
        for (b in blobs) { pause(); val n = sizeOf(b); o.write(numbers(n)); o.write(b, 0, n) }
    }

    /** its exit code, null = killed at the limit. It never outlives this call, whatever happens in here */
    private fun wait(c: Child): Int? {
        val until = System.nanoTime() + limitMs * 1_000_000
        var ended = false
        try {
            while (true) {
                c.end()?.let { ended = true; return it }
                pause()
                if (System.nanoTime() >= until) return null
                Thread.sleep(STEP_MS)
            }
        } finally { if (!ended) end(c) }
    }
    private fun end(c: Child) {
        val interrupted = Thread.interrupted()
        try {
            c.kill()
            // killed is not ended: its end has to be asked for once more, or its number stays taken
            for (i in 0 until 200) { if (c.end() != null) break; Thread.sleep(STEP_MS) }
        } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        if (interrupted) Thread.currentThread().interrupt()
    }

    private fun <T> answer(d: DataInputStream, size: Long, kind: Int, read: (DataInputStream, Int) -> T): T? {
        fun number() = Integer.reverseBytes(d.readInt())
        if (d.readInt() != 0x46474F31) throw IOException("not an answer")               // "FGO1"
        val got = number(); val n = number()
        if (n < 0 || n > size - 16) throw IOException("$n bytes in a file of $size")
        if (got != kind && (got != REFUSED || n != 0)) throw IOException("kind $got")
        val r = if (got == REFUSED) null else read(d, n)
        val notes = number()
        if (notes.toLong() != size - 16 - n) throw IOException("$notes bytes of notes")
        said = String(ByteArray(notes).also(d::readFully))
        return r
    }

    /** what a run left that was ended with the app (each is up to 40 MB) */
    private fun sweep() = dir.listFiles()?.forEach { if (it.name.startsWith(PREFIX) && System.currentTimeMillis() - it.lastModified() > OLD_MS) it.delete() }

    /** Started by libfigure (jni/spawn_jni.cpp), not by ProcessBuilder: that one may copy this big process's page tables first, and for
     *  that time its other threads, the ones that show the game, wait for memory. */
    private class Spawned(command: List<String>) : Child {
        private val pid = if (FigureNative.available) FigureNative.start(command.toTypedArray()) else throw IOException("no libfigure.so")
        private var code: Int? = null
        init { if (pid <= 0) throw IOException("error ${-pid}") }
        private fun ask(kill: Boolean): Int? = code ?: FigureNative.ended(pid, kill).takeIf { it != -1 }.also { code = it }
        override fun end() = ask(false)
        override fun kill() { ask(true) }
    }

    companion object {
        const val LIMIT_MS = 10_000L
        const val SIGNAL = 256
        const val GONE = -2
        private const val FAULT = "the drawing helper"
        private const val REFUSED = 0; private const val BYTES = 1; private const val IDS = 2; private const val PICTURE = 3
        private const val NO_MEMORY = 3; private const val BAD_INPUT = 4; private const val NO_OUTPUT = 5
        /** what a started process answers when the program could not be put in its place */
        private const val NO_PROGRAM = 127
        private const val STEP_MS = 10L
        private const val OLD_MS = 60_000L
        private const val PREFIX = "figuredraw-"

        /** the program failed, not the outfit: never a reason to give an outfit up for good */
        fun fault(said: String) = said.startsWith(FAULT)

        fun of(ctx: Context, stopAsked: () -> Boolean): FigureHelper =
            FigureHelper(File(ctx.applicationInfo.nativeLibraryDir.orEmpty(), "libfiguredraw.so"), ctx.cacheDir, stopAsked)
    }
}
