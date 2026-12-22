package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Safety dr2 (the PC after a stream): DS Forever Desktop is told where the add-ons take "the handheld is here / has gone" */
class DeskSpotTest {
    private fun pad(row: Int = 21) = JSONObject("""{"pw":1920,"ph":1080,"x":840,"y":12,"cw":6,"ch":2,"cols":40,"rows":{"pnav":$row}}""")
    private val got = LinkedBlockingQueue<String>()
    private fun link() = DeskClicks.Link { got.add(it); true }
    private fun next(): JSONObject? = got.poll(2, TimeUnit.SECONDS)?.let { JSONObject(it) }
    private fun none() = assertNull(got.poll(200, TimeUnit.MILLISECONDS))

    @Before fun clean() { DeskClicks.reset(); DeskSpot.reset() }
    @After fun gone() { DeskClicks.link = null; DeskClicks.welcomed("", emptyList()); DeskClicks.reset(); DeskSpot.reset() }

    @Test fun theFourCellsAreTheOnesAPressWouldAimAt() {
        val m = DeskSpot.message(pad(), 5L, true)!!
        assertEquals("pad_spot", m.getString("t"))
        assertEquals(5L, m.getLong("boot")); assertTrue(m.getBoolean("up"))
        for ((k, col) in listOf("mark" to 38, "mark2" to 37, "here" to 16, "gone" to 17)) {
            val c = DeskClicks.cellPoint(pad(), "pnav", col)!!
            assertEquals(k, c.gx, m.getDouble(k), 0.001)
            assertEquals(c.gy, m.getDouble("y"), 0.001)
        }
        assertEquals(1920.0, m.getDouble("pw"), 0.0); assertEquals(1080.0, m.getDouble("ph"), 0.0)
    }

    @Test fun aPadWithoutTheRowSaysNothing() {
        assertNull(DeskSpot.message(null, 1L, true))
        assertNull(DeskSpot.message(JSONObject("""{"pw":1920,"ph":1080,"x":840,"y":12,"cw":6,"ch":2,"cols":40,"rows":{}}"""), 1L, true))
    }

    @Test fun saidOnAChangeAndOnANewConnectionOnly() {
        DeskClicks.welcomed("0.2.63", listOf("pad_click", "polestar_sync", "pad_spot"))
        DeskClicks.link = link()
        DeskSpot.linked()
        none()                                                      // no pad heard yet
        DeskSpot.pad(pad(), 5L)
        assertEquals(false, next()!!.getBoolean("up"))
        DeskSpot.stream(true)
        assertEquals(true, next()!!.getBoolean("up"))
        DeskSpot.pad(pad(), 5L)                                     // every heartbeat brings it
        DeskSpot.stream(true)
        none()
        DeskSpot.pad(pad(), 6L)                                     // a /reload on the PC
        assertEquals(6L, next()!!.getLong("boot"))
        DeskSpot.pad(pad(22), 6L)
        assertEquals(DeskClicks.cellPoint(pad(22), "pnav", 38)!!.gy, next()!!.getDouble("y"), 0.001)
        DeskClicks.link = link()                                    // the connection came back
        DeskSpot.linked()
        assertEquals(true, next()!!.getBoolean("up"))
        DeskSpot.stream(false)                                      // Home pressed: the picture went, the connection stays
        assertEquals(false, next()!!.getBoolean("up"))
    }

    @Test fun anOlderDesktopAndLocalHearNothing() {
        DeskClicks.welcomed("0.2.62", listOf("pad_click", "polestar_sync"))
        DeskClicks.link = link()
        DeskSpot.linked(); DeskSpot.pad(pad(), 5L); DeskSpot.stream(true)
        none()
        DeskClicks.link = null
        DeskClicks.welcomed("0.2.63", listOf("pad_spot"))
        DeskSpot.pad(pad(), 6L)
        none()
    }
}
