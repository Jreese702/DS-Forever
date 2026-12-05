package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE PLACEMENT TAP (the user, 2026-12-05, build 1585: "On my tap to cast bar I'm trying to use my sleeping bag and the second click is
 * what places it and it's not working 90% of the time"; the add-on half is TapPad pad28, tools/test_tap_place.py): while the add-on's
 * `padaim` says the game aims, the tap of the slot that STARTED the aim goes to the park point (a world click), every other tap to its cell.
 */
class TapAimTest {
    private val slot1 = "castbar" to 0
    private val slot2 = "castbar" to 1
    private fun aim(on: Boolean, n: Int, x: Double = 480.0, y: Double = 214.5) =
        JSONObject().put("type", "padaim").put("v", "pad28").put("n", n).put("x", x).put("y", y).also { if (on) it.put("on", 1) }

    @After fun clean() = TapAim.reset()

    @Test fun theSameSlotPlacesTheAimItStarted() {
        TapAim.tapped(slot1, 1_000)                                   // the sleeping bag's first tap: to its cell
        assertNull("no aim yet: the cell", TapAim.placeAt(slot1, 1_100))
        assertNotNull(TapAim.onDoc(aim(true, 1), 1_300))              // the aim's word, ~0.3 s later
        assertEquals(480.0 to 214.5, TapAim.placeAt(slot1, 2_500))   // the second tap: the park point
        assertNull("another slot goes to its own cell", TapAim.placeAt(slot2, 2_500))
        assertEquals("still aiming (the place tap missed): the slot places again", 480.0 to 214.5, TapAim.placeAt(slot1, 3_000))
        assertNotNull(TapAim.onDoc(aim(false, 1), 3_200))             // placed: the aim ended
        assertNull("no aim: the cell again", TapAim.placeAt(slot1, 4_000))
    }

    @Test fun anAimTheSlotDidNotStartIsNeverPlaced() {
        TapAim.tapped(slot1, 1_000)
        TapAim.onDoc(aim(true, 1), 10_000)                             // aimed from the controller long after the slot's tap
        assertNull("too long after the slot's tap", TapAim.placeAt(slot1, 10_500))
        TapAim.reset()
        TapAim.onDoc(aim(true, 2), 1_000)                              // already aiming when the slot is tapped
        TapAim.tapped(slot1, 1_500)
        assertNull("the tap came after the aim began: the cell", TapAim.placeAt(slot1, 2_000))
        TapAim.reset()
        TapAim.tapped(slot2, 1_000)
        TapAim.onDoc(aim(true, 3), 1_200)
        assertNull("slot 2 started it: slot 1 goes to its cell", TapAim.placeAt(slot1, 2_000))
        assertNotNull(TapAim.placeAt(slot2, 2_000))
        assertNull("the fight layer's cell is another cell", TapAim.placeAt("castbar" to 10, 2_000))
    }

    @Test fun theDocumentIsReadSafely() {
        TapAim.tapped(slot1, 1_000)
        assertNull("no park point: no aim", TapAim.onDoc(JSONObject().put("type", "padaim").put("on", 1).put("n", 1), 1_100))
        assertNull(TapAim.placeAt(slot1, 1_500))
        assertNotNull(TapAim.onDoc(aim(true, 1), 1_200))
        assertNull("a resend of the same aim says nothing and keeps its start", TapAim.onDoc(aim(true, 1), 4_500))
        assertNotNull(TapAim.placeAt(slot1, 5_000))
        assertNotNull("the aim ends", TapAim.onDoc(aim(false, 1), 5_100))
        TapAim.onDoc(aim(true, 2), 9_000)
        assertNull("n 2 began 8 s after the slot's tap", TapAim.placeAt(slot1, 9_100))
        assertTrue(TapAim.onDoc(aim(false, 2), 9_200)!!.startsWith("aim off"))
    }

    /** the wiring: the host hands a current `padaim` to TapAim, it is never kept for a replay, Home's bar asks TapAim before its cell */
    @Test fun theWiring() {
        val dir = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion"), File("companion/app/src/main/java/com/jrees/wowcompanion"))
            .first { it.isDirectory }
        val host = File(dir, "CompanionHost.kt").readText()
        assertTrue(host.contains("\"padaim\" -> if (current) TapAim.onDoc(msg, System.currentTimeMillis())"))
        assertFalse(DocMemory.keeps("padaim"))
        val home = File(dir, "HomeView.kt").readText()
        val tap = home.substringAfter("private fun castStripTap(i: Int) {").substringBefore("\n    }\n")
        assertTrue(tap.indexOf("TapAim.placeAt(cell, now)") in 0 until tap.indexOf("TapBridge.tap(context, pad, cell.first, cell.second)"))
        assertTrue(tap.contains("TapBridge.tapGame(context, pad, gx, gy"))
        assertTrue(tap.contains("TapAim.tapped(cell, now)"))
    }
}
