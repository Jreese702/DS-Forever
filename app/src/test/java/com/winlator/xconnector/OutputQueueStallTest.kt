package com.winlator.xconnector

import com.winlator.xserver.extensions.XInput2Extension
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * GameNative PR 2331 (ported 2026-12-05): while a client has stopped reading its X socket, the main thread's / input thread's stale
 * input (pointer motion, key and button presses) is dropped instead of queued for a game that wakes up tens of seconds later. A
 * release is NEVER dropped, so no key or button can be left down; anything that is not an input event queues as before.
 */
class OutputQueueStallTest {
    /** a socket the client is not reading: [canWrite] is the poll, writes block until [open] */
    private class Sink : OutputQueue.Sink {
        @Volatile var canWrite = false
        val open = CountDownLatch(1)
        val entered = CountDownLatch(1)
        val got = ArrayList<Int>()          // each written chunk's first byte (core code; 35 = XI generic) or XI evtype
        override fun write(data: ByteBuffer) {
            entered.countDown()
            open.await(10, TimeUnit.SECONDS)
            synchronized(this) { got += label(data) }
            data.position(data.limit())
        }
        override fun sendAncillaryMsg(data: ByteBuffer, ancillaryFd: Int) = write(data)
        override fun writable() = canWrite
        fun chunks(): List<Int> = synchronized(this) { got.toList() }
    }

    private val drains = Executors.newSingleThreadExecutor()
    @After fun stop() { drains.shutdownNow() }

    private var now = 1_000_000_000L
    private val ms = 1_000_000L
    private fun queue(sink: Sink, cap: Int = OutputQueue.MAX_QUEUED_BYTES) = OutputQueue(sink, { true }, drains, cap) { now }

    private fun waitFor(what: String, cond: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!cond()) { assertTrue(what, System.nanoTime() < until); Thread.sleep(5) }
    }

    companion object {
        const val KEY_PRESS = 2; const val KEY_RELEASE = 3; const val BUTTON_PRESS = 4; const val BUTTON_RELEASE = 5
        const val MOTION = 6; const val EXPOSE = 12
        const val XI_RAW_KEY_RELEASE = 14; const val XI_RAW_BUTTON_PRESS = 15; const val XI_RAW_BUTTON_RELEASE = 16; const val XI_RAW_MOTION = 17

        fun core(code: Int): ByteBuffer = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply { put(0, code.toByte()) }
        fun xi(evtype: Int, extraUnits: Int = 0, opcode: Byte = XInput2Extension.MAJOR_OPCODE): ByteBuffer =
            ByteBuffer.allocate(32 + 4 * extraUnits).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(0, 35); put(1, opcode); putInt(4, extraUnits); putShort(8, evtype.toShort())
            }
        fun label(b: ByteBuffer): Int = if (b.get(b.position()).toInt() == 35) 100 + b.getShort(b.position() + 8) else b.get(b.position()).toInt()
    }

    @Test fun kindsOfChunks() {
        for (c in listOf(KEY_PRESS, BUTTON_PRESS, MOTION)) assertEquals("core $c", OutputQueue.STALE_INPUT, OutputQueue.kindOf(core(c)))
        for (c in listOf(KEY_RELEASE, BUTTON_RELEASE)) assertEquals("core $c", OutputQueue.RELEASE, OutputQueue.kindOf(core(c)))
        assertEquals("a SendEvent press", OutputQueue.STALE_INPUT, OutputQueue.kindOf(core(0x80 or KEY_PRESS)))
        assertEquals(OutputQueue.OTHER, OutputQueue.kindOf(core(EXPOSE)))
        assertEquals("two events in one chunk", OutputQueue.OTHER, OutputQueue.kindOf(ByteBuffer.allocate(64).apply { put(0, 2) }))
        assertEquals(OutputQueue.STALE_INPUT, OutputQueue.kindOf(xi(XI_RAW_BUTTON_PRESS)))
        assertEquals("raw motion with its valuators", OutputQueue.STALE_INPUT, OutputQueue.kindOf(xi(XI_RAW_MOTION, extraUnits = 9)))
        assertEquals(OutputQueue.OTHER, OutputQueue.kindOf(xi(XI_RAW_MOTION, extraUnits = 9).apply { putInt(4, 3) }))
        for (e in listOf(XI_RAW_BUTTON_RELEASE, XI_RAW_KEY_RELEASE, 3, 5)) assertEquals("XI $e", OutputQueue.RELEASE, OutputQueue.kindOf(xi(e)))
        assertEquals("another extension's generic event (Present's idle = evtype 2)", OutputQueue.OTHER,
            OutputQueue.kindOf(xi(2, opcode = (-103).toByte())))
    }

    @Test fun whileStalledPressesAndMotionAreDroppedReleasesAndOtherEventsKept() {
        val sink = Sink()
        val q = queue(sink)
        q.send(core(KEY_PRESS), -1)                  // the first poll finds the socket full: queued, the drain blocks
        assertTrue(sink.entered.await(5, TimeUnit.SECONDS))
        now += 600 * ms                              // nothing taken for 600 ms: stalled
        q.send(core(MOTION), -1)
        q.send(core(BUTTON_PRESS), -1)
        q.send(xi(XI_RAW_MOTION, 9), -1)
        q.send(core(KEY_RELEASE), -1)                // the press's release: kept
        q.send(xi(XI_RAW_BUTTON_RELEASE), -1)
        q.send(core(EXPOSE), -1)                     // not input: queued as before
        assertEquals(3L, q.droppedStale())
        sink.canWrite = true; sink.open.countDown()
        waitFor("the kept chunks") { sink.chunks().size == 4 }
        Thread.sleep(30)
        assertEquals(listOf(KEY_PRESS, KEY_RELEASE, 100 + XI_RAW_BUTTON_RELEASE, EXPOSE), sink.chunks())
    }

    @Test fun withinTheGraceNothingIsDropped() {
        val sink = Sink()
        val q = queue(sink)
        q.send(core(KEY_PRESS), -1)
        assertTrue(sink.entered.await(5, TimeUnit.SECONDS))
        now += 400 * ms
        q.send(core(BUTTON_PRESS), -1)
        q.send(core(MOTION), -1)
        assertEquals(0L, q.droppedStale())
        sink.open.countDown()
        waitFor("all three") { sink.chunks().size == 3 }
    }

    @Test fun aFinishedWriteMeansTheClientIsReading() {
        val sink = Sink()
        val q = queue(sink)
        q.send(core(KEY_PRESS), -1)                  // full: the clock starts
        sink.open.countDown()                        // ...but the client reads it
        waitFor("written") { sink.chunks().size == 1 }
        Thread.sleep(20)
        now += 10_000 * ms                           // long after, the poll says full again: a new grace, not a stall
        q.send(core(KEY_PRESS), -1)
        assertEquals(0L, q.droppedStale())
        waitFor("written too") { sink.chunks().size == 2 }
    }

    @Test fun aWritableSocketNeverDrops() {
        val sink = Sink().apply { canWrite = true }
        val q = queue(sink)
        q.send(core(KEY_PRESS), -1)
        assertTrue(sink.entered.await(5, TimeUnit.SECONDS))
        now += 60_000 * ms
        q.send(core(MOTION), -1)
        assertEquals(0L, q.droppedStale())
        sink.open.countDown()
        waitFor("both") { sink.chunks().size == 2 }
    }

    @Test fun pastTheCapAReleaseIsStillKept() {
        val sink = Sink().apply { canWrite = true }
        val q = queue(sink, cap = 40)
        q.send(core(KEY_PRESS), -1)                  // taken by the drain (blocks)
        assertTrue(sink.entered.await(5, TimeUnit.SECONDS))
        q.send(core(BUTTON_PRESS), -1)               // queued: 32 of 40
        q.send(core(EXPOSE), -1)                     // over the cap: dropped whole, as before
        q.send(core(BUTTON_RELEASE), -1)             // over the cap but a release: kept
        q.send(core(KEY_RELEASE), -1)
        assertEquals(1L, q.dropped())
        sink.open.countDown()
        waitFor("the kept chunks") { sink.chunks().size == 4 }
        Thread.sleep(30)
        assertEquals(listOf(KEY_PRESS, BUTTON_PRESS, BUTTON_RELEASE, KEY_RELEASE), sink.chunks())
    }
}
