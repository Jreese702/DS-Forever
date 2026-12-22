package com.jrees.wowcompanion

import android.graphics.Point
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Issue 738: [TapBridge.goingOut], the word the chat's wait starts on (ChatStream.tick). The real bridge while streaming: taps are going out
 * from the moment they are handed over until Desktop has pressed them - by its answer, or by their own time when it never answers - and,
 * with an older Desktop, until the touches on the stream are played.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class TapsGoingOutTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val pad = JSONObject("""{"x":0,"y":100,"cw":10,"ch":2,"cols":40,"pw":1920,"ph":1080,"rows":{"chq":0,"chr":1}}""")
    private val sinkWas = InputSink.sink
    private val sizeWas = InputSink.displayW to InputSink.displayH
    private val stream = object : TapSink {
        override val route = "stream"
        val taps = CopyOnWriteArrayList<Pair<Float, Float>>()
        override fun key(xKeycode: Int, down: Boolean) {}
        override fun tap(fx: Float, fy: Float) { taps += fx to fy }
    }

    private fun bridge(name: String) = TapBridge::class.java.getDeclaredField(name).apply { isAccessible = true }
    /** the tap log's lines are never written here (it lies on /sdcard) */
    private fun logOff(off: Boolean) {
        val log = bridge("tapLog").get(null)
        (BgAppend::class.java.getDeclaredField("queue").apply { isAccessible = true }.get(log) as MutableCollection<*>).clear()
        (BgAppend::class.java.getDeclaredField("scheduled").apply { isAccessible = true }.get(log) as AtomicBoolean).set(off)
    }

    @Before fun up() {
        RootPolicy.allowed = false
        val now = System.currentTimeMillis()
        GameInput.gate.note(now - 11_000L); GameInput.gate.note(now)
        InputSink.sink = stream
        bridge("lastChangeAt").set(null, 0L); bridge("heldNow").set(null, false)       // no button pressed by a test before
        logOff(true)
    }
    @After fun down() {
        DeskClicks.reset(); InputSink.sink = sinkWas; InputSink.displayW = sizeWas.first; InputSink.displayH = sizeWas.second
        bridge("display0").set(null, null); logOff(false); RootPolicy.allowed = true
    }

    private fun wait(what: String, ok: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000L
        // (the bridge's quiet pad reads Android's clock, which stands still here unless it is moved)
        while (!ok()) { assertTrue(what, System.currentTimeMillis() < until); Thread.sleep(5); ShadowSystemClock.advanceBy(Duration.ofMillis(5)) }
    }
    private fun hand(n: Int) = assertTrue(TapBridge.tapsSpaced(app, pad, List(n) { "chr" to it }, 150L))

    @Test fun desktopsClicksAreGoingOutUntilTheyArePressed() {
        val got = CopyOnWriteArrayList<JSONObject>()
        DeskClicks.link = DeskClicks.Link { got += JSONObject(it); true }
        assertFalse("nothing handed over", TapBridge.goingOut())
        hand(25)                                                                        // 4 s of clicks (plenty for a slow PC to look twice)
        assertTrue("handed over", TapBridge.goingOut())
        wait("Desktop has them") { got.isNotEmpty() }
        assertEquals(25, got[0].getJSONArray("taps").length())
        assertTrue("Desktop is pressing them", TapBridge.goingOut())
        DeskClicks.onResult(JSONObject().put("id", got[0].getLong("id")).put("state", "done").put("n", 25))
        wait("pressed") { !TapBridge.goingOut() }
        // one that Desktop never answers: over with its own time
        hand(8)                                                                         // 1.2 s
        assertTrue(TapBridge.goingOut())
        val from = System.currentTimeMillis()
        wait("its own time is over") { !TapBridge.goingOut() }
        assertEquals(2, got.size)
        assertTrue(System.currentTimeMillis() - from < 6_000L)
    }

    @Test fun touchesOnTheStreamAreGoingOutUntilTheyArePlayed() {
        val shell = RootShell::class.java.getDeclaredField("thread").apply { isAccessible = true }.get(null) as Thread
        assumeTrue("(another test's looper reset ended the shell's thread)", shell.isAlive)
        bridge("display0").set(null, Point(1920, 1080)); InputSink.displayW = 1920; InputSink.displayH = 1080
        hand(6)
        assertTrue("handed over", TapBridge.goingOut())
        wait("played") { !TapBridge.goingOut() }
        assertEquals("only once all of them were", 6, stream.taps.size)
    }
}
