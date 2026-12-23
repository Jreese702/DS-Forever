package com.jrees.wowcompanion

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * The drawing in a process of its own: what is written for it, how each of its ends is told, and that nothing of a run stays.
 * With FIGURE_DRAW_DIR = the PC build of tools/figure_native (build_host.cmd) the real program runs too, against figure.dll.
 */
class FigureHelperTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = File.createTempFile("figure-helper", "").also { it.delete(); it.mkdirs() } }
    @After fun tearDown() { dir.deleteRecursively() }
    private fun left() = dir.list()!!.toList()

    private class Fake(val code: Int?) : FigureHelper.Child {
        var kills = 0; var reaped = false
        override fun end(): Int? = if (kills > 0) (FigureHelper.SIGNAL + 9).also { reaped = true } else code
        override fun kill() { kills++ }
    }
    private fun bytes(vararg part: Any): ByteArray = ByteBuffer.allocate(1000).order(ByteOrder.LITTLE_ENDIAN).apply {
        for (p in part) when (p) { is Int -> putInt(p); is String -> put(p.toByteArray()); is ByteArray -> put(p) }
    }.let { it.array().copyOf(it.position()) }
    private var seen = ByteArray(0); private var words = emptyList<String>()
    private fun helper(answer: ByteArray?, code: Int? = 0, stop: () -> Boolean = { false }, limit: Long = 5000, child: Fake = Fake(code)) =
        FigureHelper(File("x.so"), dir, stop, { c -> words = c; seen = File(c[2]).readBytes(); answer?.let { File(c[3]).writeBytes(it) }; child }, limit)

    @Test fun theFilesAreAsAgreed() {
        val h = helper(bytes("FGO1", 3, 16, 1, -2, 3, 4, 7, "plain x"))
        assertArrayEquals(intArrayOf(1, -2, 3, 4), h.draw("figure 1\n", arrayOf(byteArrayOf(9, 8), ByteArray(0)), 2, 2))
        assertEquals("plain x", h.lastError())
        assertArrayEquals(bytes("FGJ1", 2, 2, 9, "figure 1\n", 2, 2, byteArrayOf(9, 8), 0), seen)
        assertEquals(listOf(File("x.so").path, "draw"), words.take(2))
        assertEquals(emptyList<String>(), left())

        val s = helper(bytes("FGO1", 1, 3, byteArrayOf(1, 2, 3), 0))
        assertArrayEquals(byteArrayOf(1, 2, 3), s.slim(byteArrayOf(5)))
        assertEquals("slim", words[1]); assertArrayEquals(bytes("FGJ1", 0, 0, 0, 1, 1, byteArrayOf(5)), seen)

        val n = helper(bytes("FGO1", 2, 8, -902, 901, 0))
        assertArrayEquals(intArrayOf(-902, 901), n.needs("d", arrayOf(bytes("RGBA", 2, 1, 5, 6), bytes("MD21", 1, 2, 3, 4))))
        assertArrayEquals("a texture's first line is enough to ask", bytes("FGJ1", 0, 0, 1, "d", 2, 12, "RGBA", 2, 1, 20, "MD21", 1, 2, 3, 4), seen)
        assertEquals("", n.lastError())
        assertNotNull("none is an answer", helper(bytes("FGO1", 2, 0, 0)).needs("d", emptyArray()))
    }

    @Test fun aRefusalIsNotAFault() {
        val h = helper(bytes("FGO1", 0, 0, 8, "too much"))
        assertNull(h.draw("d", emptyArray(), 2, 2)); assertEquals("too much", h.lastError()); assertFalse(FigureHelper.fault(h.lastError()))
    }

    @Test fun everyEndIsTold() {
        fun said(code: Int?, answer: ByteArray? = null) = helper(answer, code).let { assertNull(it.draw("d", arrayOf(ByteArray(3)), 2, 2)); assertEquals(emptyList<String>(), left()); it.lastError() }
        assertEquals("out of memory", said(3)); assertFalse(FigureHelper.fault("out of memory"))
        assertEquals("the drawing helper crashed (signal 11)", said(FigureHelper.SIGNAL + 11))
        for (code in listOf(4, 5, 127, 1, FigureHelper.GONE, FigureHelper.SIGNAL + 9)) assertTrue("$code: ${said(code)}", FigureHelper.fault(said(code)))
        assertArrayEquals("nobody saw it end, but the answer is there", intArrayOf(5), helper(bytes("FGO1", 3, 4, 5, 0), FigureHelper.GONE).draw("d", emptyArray(), 1, 1))
        val none = FigureHelper(File("x.so"), dir, start = { throw IOException("error 13") })
        assertNull(none.slim(ByteArray(1))); assertEquals("the drawing helper did not start: error 13", none.lastError()); assertEquals(emptyList<String>(), left())
    }

    @Test fun anAnswerIsNotTrusted() {
        val good = bytes("FGO1", 3, 16, 1, 2, 3, 4, 1, "n")
        for (n in 0 until good.size) helper(good.copyOf(n)).let { assertNull("$n", it.draw("d", emptyArray(), 2, 2)); assertTrue(it.lastError(), FigureHelper.fault(it.lastError())) }
        for (bad in listOf(bytes("FGO1", 3, Int.MAX_VALUE, 1, 0), bytes("FGO1", 3, -1, 1, 0), bytes("FGO1", 1, 16, 1, 2, 3, 4, 0), bytes("FGO1", 0, 4, 1, 0),
            bytes("FGO1", 3, 8, 1, 2, 0), bytes("FGO1", 3, 16, 1, 2, 3, 4, Int.MAX_VALUE), bytes("FGO1", 3, 16, 1, 2, 3, 4, -1), good + 0))
            helper(bad).let { assertNull(it.draw("d", emptyArray(), 2, 2)); assertTrue(it.lastError(), FigureHelper.fault(it.lastError())) }
        helper(null).let { assertNull(it.draw("d", emptyArray(), 2, 2)); assertTrue(FigureHelper.fault(it.lastError())) }
        helper(bytes("FGO1", 2, 6, 1, byteArrayOf(1, 1), 0)).let { assertNull(it.needs("d", emptyArray())); assertTrue(FigureHelper.fault(it.lastError())) }
    }

    @Test fun aHangAStopAndAnInterruptEndIt() {
        val slow = Fake(null)
        helper(null, limit = 60, child = slow).let { assertNull(it.draw("d", emptyArray(), 2, 2)); assertTrue(it.lastError(), FigureHelper.fault(it.lastError()) && "took more than" in it.lastError()) }
        assertTrue("killed, and its end asked for", slow.kills == 1 && slow.reaped)

        val asked = Fake(null); val from = System.nanoTime()
        helper(null, stop = { System.nanoTime() - from > 50_000_000 }, child = asked).let { assertNull(it.draw("d", emptyArray(), 2, 2)); assertEquals("stopped", it.lastError()) }
        assertTrue(asked.kills == 1 && asked.reaped)

        words = emptyList()
        helper(null, stop = { true }).let { assertNull(it.slim(ByteArray(1))); assertEquals("stopped", it.lastError()) }
        assertEquals("not even started", emptyList<String>(), words)

        val cut = Fake(null)
        Thread.currentThread().interrupt()
        helper(null, child = cut).let { assertNull(it.draw("d", emptyArray(), 2, 2)); assertEquals("stopped", it.lastError()) }
        assertTrue("the interrupt is passed on", Thread.interrupted())
        assertTrue(cut.kills == 1 && cut.reaped); assertEquals(emptyList<String>(), left())
    }

    @Test fun whatAnEndedAppLeftIsSwept() {
        File(dir, "figuredraw-1.in").also { it.writeText("x"); it.setLastModified(System.currentTimeMillis() - 120_000) }
        File(dir, "figuredraw-2.in").writeText("another run, at work now"); File(dir, "other").also { it.writeText("x"); it.setLastModified(1000) }
        helper(bytes("FGO1", 1, 0, 0)).slim(ByteArray(1))
        assertEquals(listOf("figuredraw-2.in", "other"), left().sorted())
    }

    @Test fun availableIsTheFile() {
        assertFalse(FigureHelper(File(dir, "none.so"), dir).available)
        assertFalse(FigureHelper(dir, dir).available)
        val f = File(dir, "p.so").also { it.writeText("x"); it.setExecutable(true) }
        assertTrue(FigureHelper(f, dir).available)
    }

    private class Real(command: List<String>) : FigureHelper.Child {
        val p: Process = ProcessBuilder(command).start()
        override fun end(): Int? = if (p.isAlive) null else p.exitValue()
        override fun kill() { p.destroyForcibly() }
    }

    @Test fun theProgramAnswersWhatTheLibraryAnswers() {
        val build = System.getenv("FIGURE_DRAW_DIR")?.let(::File)
        assumeTrue("no PC build of the drawing named", build != null)
        System.load(File(build, "figure.dll").absolutePath)
        val exe = File(build, "figuredraw.exe")
        val job = File(dir, "job")
        assertEquals(0, ProcessBuilder(File(build, "figuredraw_tests.exe").path, "write", job.path).start().also { assertTrue(it.waitFor(20, TimeUnit.SECONDS)) }.exitValue())
        val b = ByteBuffer.wrap(job.readBytes()).order(ByteOrder.LITTLE_ENDIAN).position(4) as ByteBuffer
        job.delete()
        val w = b.int; val h = b.int
        val desc = String(ByteArray(b.int).also { b.get(it) })
        val blobs = Array(b.int) { ByteArray(b.int).also { x -> b.get(x) } }
        val it = FigureHelper(exe, dir, start = ::Real)
        assertTrue(it.available)

        val drawn = FigureNative.draw(desc, blobs, w, h); val notes = FigureNative.lastError()
        assertNotNull(drawn)
        assertArrayEquals(drawn, it.draw(desc, blobs, w, h)); assertEquals(notes, it.lastError()); assertTrue(notes.isNotEmpty())
        assertArrayEquals(FigureNative.needs(desc, blobs)!!.also { n -> assertTrue(n.isNotEmpty()) }, it.needs(desc, blobs))
        assertArrayEquals(FigureNative.slim(blobs[0])!!, it.slim(blobs[0]))
        for ((d, x) in listOf("figure 9\n" to blobs, desc to blobs.copyOf(3).requireNoNulls(), desc to Array(blobs.size) { ByteArray(0) })) {
            assertNull(FigureNative.draw(d, x, w, h)); assertNull(it.draw(d, x, w, h)); assertEquals(FigureNative.lastError(), it.lastError())
            assertNull(FigureNative.needs(d, x)); assertNull(it.needs(d, x)); assertEquals(FigureNative.lastError(), it.lastError())
        }
        assertNull(FigureNative.slim(ByteArray(9))); assertNull(it.slim(ByteArray(9))); assertEquals(FigureNative.lastError(), it.lastError())

        val hurried = FigureHelper(exe, dir, start = ::Real, limitMs = 40)
        assertNull(hurried.draw(desc, blobs, 2048, 2048)); assertTrue(hurried.lastError(), "took more than" in hurried.lastError())
        val from = System.nanoTime()
        val stopped = FigureHelper(exe, dir, { System.nanoTime() - from > 60_000_000 }, ::Real)
        assertNull(stopped.draw(desc, blobs, 2048, 2048)); assertEquals("stopped", stopped.lastError())
        assertEquals("nothing of any run stays", emptyList<String>(), left())
    }
}
