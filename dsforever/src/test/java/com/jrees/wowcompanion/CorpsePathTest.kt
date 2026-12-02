package com.jrees.wowcompanion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r1557 THE WAY BACK TO THE BODY (CorpsePath; the user, 2026-12-02: "I want the path back to my body to show with the polestar pathing
 * except with red arrows instead of blue"): the route's source (Polestar's walk to the corpse first, the SafePath leg in its own mode,
 * else straight), the corpse as Polestar's goal, the row's word held back, a stale quest route never taken for the corpse's, the red.
 */
class CorpsePathTest {
    private val blue = (0xFF shl 24) or (120 shl 16) or (200 shl 8) or 255
    /** a 1000 x 1000 yd map: world (x, y) -> 0..1 as PoiStore.Rect (nx from world y, ny from world x), top 1000, left 1000 */
    private val toMap: (Double, Double) -> DoubleArray = { wx, wy -> doubleArrayOf((1000.0 - wy) / 1000.0, (1000.0 - wx) / 1000.0) }
    /** the world point of a 0..1 place on that map */
    private fun w(nx: Double, ny: Double) = doubleArrayOf(1000.0 - ny * 1000.0, 1000.0 - nx * 1000.0)
    private fun walk(vararg pts: DoubleArray, kind: String = "walk", cont: Int? = 0) =
        PolestarNav.Leg(kind, cont, pts.flatMap { listOf(it[0], it[1]) }.toDoubleArray())

    @Test fun theSourcePolestarFirstThenSafePathThenStraight() {
        assertEquals(CorpsePath.Src.POLESTAR, CorpsePath.source("polestar", onMap = true, polestarReady = true, safeLeg = false))
        assertEquals("Polestar not routing yet (or refused): straight meanwhile",
            CorpsePath.Src.STRAIGHT, CorpsePath.source("polestar", onMap = true, polestarReady = false, safeLeg = false))
        assertEquals("Polestar's mode never takes SafePath's leg", CorpsePath.Src.STRAIGHT,
            CorpsePath.source("polestar", onMap = true, polestarReady = false, safeLeg = true))
        assertEquals(CorpsePath.Src.SAFEPATH, CorpsePath.source("safepath", onMap = true, polestarReady = false, safeLeg = true))
        assertEquals(CorpsePath.Src.STRAIGHT, CorpsePath.source("safepath", onMap = true, polestarReady = false, safeLeg = false))
        assertEquals("Vanilla: straight", CorpsePath.Src.STRAIGHT, CorpsePath.source("vanilla", onMap = true, polestarReady = true, safeLeg = true))
        assertNull("alive, or the corpse off this map: none", CorpsePath.source("polestar", onMap = false, polestarReady = true, safeLeg = true))
    }

    @Test fun safePathsLegOnlyInItsOwnMode() {
        assertTrue(CorpsePath.safeWanted("safepath", true))
        assertFalse(CorpsePath.safeWanted("safepath", false))
        assertFalse(CorpsePath.safeWanted("polestar", true))
        assertFalse(CorpsePath.safeWanted("vanilla", true))
    }

    @Test fun theCorpseIsPolestarsGoalWhileAGhost() {
        assertArrayEquals(doubleArrayOf(1429.0, 0.3, 0.7), CorpsePath.goal("polestar", true, 1429, 0.3, 0.7), 1e-9)
        assertNull("alive: the quest's goal", CorpsePath.goal("polestar", false, 1429, 0.3, 0.7))
        assertNull("Vanilla: no GO", CorpsePath.goal("vanilla", true, 1429, 0.3, 0.7))
        assertNull("no map yet", CorpsePath.goal("polestar", true, 0, 0.3, 0.7))
        assertNull("off the map", CorpsePath.goal("polestar", true, 1429, 1.3, 0.7))
    }

    @Test fun theRowsWordIsHeldBackWhileTheBodyComesFirst() {
        assertTrue(CorpsePath.holds(rowHolds = true, corpseOnMap = false))
        assertFalse(CorpsePath.holds(rowHolds = true, corpseOnMap = true))
        assertFalse(CorpsePath.holds(rowHolds = false, corpseOnMap = false))
    }

    @Test fun onlyAWalkEndingAtTheCorpseIsTheCorpsesRoute() {
        val cx = 0.3; val cy = 0.7
        val me = w(0.6, 0.4)
        val toCorpse = listOf(walk(me, w(0.5, 0.5), w(0.31, 0.69)))             // ends ~14 yd from the corpse
        assertTrue(CorpsePath.endsAtCorpse(toCorpse, 0, toMap, cx, cy, 1000.0, 1000.0))
        val quest = listOf(walk(me, w(0.8, 0.1)))                                 // the quest's route still on hand
        assertFalse("the quest's route (another end) is never drawn red", CorpsePath.endsAtCorpse(quest, 0, toMap, cx, cy, 1000.0, 1000.0))
        assertFalse("ends 50 yd off: not the corpse's", CorpsePath.endsAtCorpse(listOf(walk(me, w(0.35, 0.7))), 0, toMap, cx, cy, 1000.0, 1000.0))
        assertFalse("a flight in it: no ghost route", CorpsePath.endsAtCorpse(listOf(walk(me, w(0.5, 0.5)), walk(w(0.5, 0.5), w(0.3, 0.7), kind = "flight")),
            0, toMap, cx, cy, 1000.0, 1000.0))
        assertFalse("another continent", CorpsePath.endsAtCorpse(listOf(walk(me, w(0.3, 0.7), cont = 1)), 0, toMap, cx, cy, 1000.0, 1000.0))
        assertTrue("a leg's continent unknown: taken", CorpsePath.endsAtCorpse(listOf(walk(me, w(0.3, 0.7), cont = null)), 0, toMap, cx, cy, 1000.0, 1000.0))
        assertFalse("no route", CorpsePath.endsAtCorpse(emptyList(), 0, toMap, cx, cy, 1000.0, 1000.0))
        assertFalse("no route", CorpsePath.endsAtCorpse(null, 0, toMap, cx, cy, 1000.0, 1000.0))
    }

    @Test fun theArrowsAreRedOnTheCorpsePathBlueElsewhere() {
        assertEquals(CorpsePath.ARROW_RED, CorpsePath.arrowColor(true, blue))
        assertEquals(blue, CorpsePath.arrowColor(false, blue))
        val r = CorpsePath.ARROW_RED
        assertEquals(255, (r ushr 24) and 0xFF)
        assertEquals(255, (r shr 16) and 0xFF); assertEquals(60, (r shr 8) and 0xFF); assertEquals(45, r and 0xFF)
        assertArrayEquals("the compass's red is the same (Trail.lua C.PA.RED)", intArrayOf(255, 60, 45), CorpsePath.ARROW_RED_RGB)
        assertTrue("red: far more red than green or blue", (r shr 16 and 0xFF) > 3 * (r shr 8 and 0xFF))
    }
}
