package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The abandoned quest's burn ([QuestBurn]; the user, 2026-11-30: "When abandoning a quest do a little animation of the spot burning up
 * and disappearing"): which row burns and when, the timings, the particles.
 */
class QuestBurnTest {
    private fun watch() = QuestBurn.Watch<Int> { it }

    @Test fun theAbandonedQuestBurnsFromItsOldPlaceOnceTheListDropsIt() {
        val w = watch()
        w.onList(listOf(11, 12, 13), 0L)
        w.expect(12, 100L)
        w.onList(listOf(11, 12, 13), 400L)                      // the abandon under way: still listed, nothing yet
        assertTrue(w.live(400L).isEmpty())
        w.onList(listOf(11, 13), 1_300L)                         // the game dropped it
        val g = w.live(1_300L).single()
        assertEquals(12, g.id); assertEquals(1, g.index); assertEquals(12, g.row)
        assertTrue("still closing at the end of the burn", w.live(1_300L + QuestBurn.BURN_MS).isNotEmpty())
        assertTrue("gone after the close", w.live(1_300L + QuestBurn.TOTAL_MS).isEmpty())
    }

    @Test fun aRefusedAbandonBurnsNothing() {
        val w = watch()
        w.onList(listOf(11, 12), 0L)
        w.expect(12, 100L)
        w.refused()                                              // in a fight / the wrong slot: the game kept it
        w.onList(listOf(11), 5_000L)                             // (later turned in: not an abandon)
        assertTrue(w.live(5_000L).isEmpty())
    }

    @Test fun aQuestThatLeavesWithNoAbandonUnderWayNeverBurns() {
        val w = watch()
        w.onList(listOf(11, 12), 0L)
        w.onList(listOf(11), 100L)                               // turned in
        assertTrue(w.live(100L).isEmpty())
    }

    @Test fun anAbandonThatNeverLandsIsForgotten() {
        val w = watch()
        w.onList(listOf(11, 12), 0L)
        w.expect(12, 0L)
        w.onList(listOf(11, 12), QuestBurn.EXPECT_MS + 1)
        w.onList(listOf(11), QuestBurn.EXPECT_MS + 500)
        assertTrue(w.live(QuestBurn.EXPECT_MS + 500).isEmpty())
    }

    @Test fun theTimings() {
        assertTrue("about 500-700 ms of burn", QuestBurn.BURN_MS in 500L..700L)
        assertEquals(1f, QuestBurn.heightFactor(0L), 0f)
        assertEquals(1f, QuestBurn.heightFactor(QuestBurn.BURN_MS - 1), 0f)
        assertEquals(0f, QuestBurn.heightFactor(QuestBurn.TOTAL_MS), 0.001f)
        // the edge starts off the row's left and ends past its right with the char behind it
        assertTrue(QuestBurn.frontAt(0f, 400f, 0f) < 0f)
        assertTrue(QuestBurn.frontAt(0f, 400f, 1f) > 400f + QuestBurn.CHAR_W)
        var last = Float.NEGATIVE_INFINITY
        for (i in 0..20) { val f = QuestBurn.frontAt(0f, 400f, i / 20f); assertTrue(f > last); last = f }
    }

    @Test fun theParticlesAreStableAndRiseAndFade() {
        val a = QuestBurn.particle(3, 12, 600f, 88f, 200L)
        assertEquals(a, QuestBurn.particle(3, 12, 600f, 88f, 200L))
        assertNull("nothing before the first ember's turn", QuestBurn.particle(QuestBurn.EMBERS - 1, 12, 600f, 88f, 0L))
        // ember 0: born early; later it is higher
        var first: QuestBurn.Particle? = null
        var t = 0L
        while (first == null && t < QuestBurn.BURN_MS) { first = QuestBurn.particle(0, 12, 600f, 88f, t); t += 10L }
        assertNotNull(first)
        val later = QuestBurn.particle(0, 12, 600f, 88f, t + 200L)
        assertNotNull(later)
        assertTrue(later!!.y < first!!.y)
        assertTrue("everything is gone after the whole animation",
            (0 until QuestBurn.EMBERS + QuestBurn.ASH).all { QuestBurn.particle(it, 12, 600f, 88f, QuestBurn.TOTAL_MS + 800L) == null })
    }
}
