package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE ROLL WINDOW'S CURSOR (the user, 2026-12-16: "maybe instead of loot buttons we minimize it with B and then tap it to make it big and
 * then we add a cursor with greed on default, and then make the player choose which one with the D-pad?"; picks "Cursor + A, taps
 * select", B minimises, "Keep growing after fights", "Same cursor everywhere").
 */
class RollCursorTest {
    private fun item(id: Int, need: Boolean = true, greed: Boolean = true, transmog: Boolean = false, de: Boolean = false) =
        RollCursor.Item(id, need, greed, transmog, de)

    private val three = listOf(item(1), item(2, de = true), item(3))

    @Test fun startsOnGreed() {
        val c = RollCursor()
        c.reset(three, 0L)
        assertEquals(1, c.rollId)
        assertEquals("greed", c.choice)
    }

    @Test fun greedsSlotIsTransmogWhereTheGameOffersThat() {
        assertEquals("transmog", RollCursor.defaultOf(item(1, greed = false, transmog = true)))
    }

    @Test fun noGreedOfferedTheNearestOffered() {
        assertEquals("de", RollCursor.defaultOf(item(1, greed = false, de = true)))
        assertEquals("need", RollCursor.defaultOf(item(1, greed = false)))
        assertEquals("pass", RollCursor.defaultOf(item(1, need = false, greed = false)))
    }

    @Test fun leftAndRightSkipWhatTheGameDoesNotOffer() {
        val c = RollCursor()
        val items = listOf(item(1, need = false))                  // Need not offered, no Disenchant: Greed, Pass
        c.reset(items, 0L)
        assertEquals(RollCursor.Act.Select, c.key("PADDLEFT", items))
        assertEquals("not past the first offered choice (Need is not offered)", "greed", c.choice)
        c.key("PADDRIGHT", items)
        assertEquals("Disenchant is not offered: straight to Pass", "pass", c.choice)
        c.key("PADDRIGHT", items)
        assertEquals("no wrap", "pass", c.choice)
        val de = listOf(item(2, de = true))
        c.reset(de, 0L)
        c.key("PADDLEFT", de); assertEquals("need", c.choice)
        c.key("PADDRIGHT", de); c.key("PADDRIGHT", de); assertEquals("de", c.choice)
    }

    @Test fun upAndDownChangeTheRollAndTheChoiceGoesBackToGreed() {
        val c = RollCursor()
        c.reset(three, 0L)
        c.key("PADDRIGHT", three)
        assertEquals("pass", c.choice)
        c.key("PADDDOWN", three)
        assertEquals(2, c.rollId); assertEquals("greed", c.choice)
        c.key("PADDUP", three); c.key("PADDUP", three)
        assertEquals("no wrap", 1, c.rollId)
    }

    @Test fun aRollsTheHighlightedChoiceOnce() {
        val c = RollCursor()
        c.reset(three, 0L)
        assertEquals(RollCursor.Act.Roll(1, "greed"), c.key("PAD1", three))
        c.key("PADDLEFT", three)
        assertEquals(RollCursor.Act.Roll(1, "need"), c.key("PAD1", three))
        assertNull("X / Y are not the window's", c.key("PAD3", three))
    }

    @Test fun bMinimisesAndNeverPasses() {
        val c = RollCursor()
        c.reset(three, 0L)
        c.key("PADDRIGHT", three); c.key("PADDRIGHT", three); c.key("PADDRIGHT", three)
        assertEquals("pass", c.choice)
        assertEquals("B on a highlighted Pass is still no Pass", RollCursor.Act.Minimise, c.key("PAD2", three))
        assertEquals(RollCursor.Act.Minimise, c.key("PAD2", emptyList()))
    }

    @Test fun aTapSelectsThenATapOnTheHighlightedOneRolls() {
        val c = RollCursor()
        c.reset(three, 0L)
        val t = RollCursor.GUARD_MS + 10
        assertEquals("a finger on Need: only the highlight moves", RollCursor.Act.Select, c.tap(1, "need", three, t))
        assertEquals("need", c.choice)
        assertEquals("the finger again on the highlighted Need: the roll", RollCursor.Act.Roll(1, "need"), c.tap(1, "need", three, t + 200))
        assertEquals("a finger on another roll's choice: selects that roll", RollCursor.Act.Select, c.tap(2, "pass", three, t + 400))
        assertEquals(2, c.rollId); assertEquals("pass", c.choice)
        assertEquals("a choice the game does not offer never rolls", RollCursor.Act.Select, c.tap(3, "de", three, t + 600))
        assertEquals(2, c.rollId)
    }

    @Test fun aTapInsideTheGuardAfterTheLayoutChangedOnlySelects() {
        val c = RollCursor()
        c.reset(three, 0L)
        val t = 1_000L
        c.tap(1, "need", three, t)                                         // highlight Need on roll 1
        // roll 1 is answered by another route (its document) and leaves: roll 2 takes its place, the cursor on it, on Greed
        val two = three.drop(1)
        c.sync(two, t + 50)
        assertEquals(2, c.rollId); assertEquals("greed", c.choice)
        assertEquals("a finger aimed at roll 2's Greed a moment after the shift: selects, never rolls", RollCursor.Act.Select,
            c.tap(2, "greed", two, t + 50 + RollCursor.GUARD_MS - 1))
        assertEquals("past the guard a finger on the (default) highlighted Greed only arms it", RollCursor.Act.Select,
            c.tap(2, "greed", two, t + 50 + RollCursor.GUARD_MS))
        assertTrue(c.armed)
        assertEquals("... and the next one rolls it", RollCursor.Act.Roll(2, "greed"), c.tap(2, "greed", two, t + 50 + RollCursor.GUARD_MS + 100))
        c.changed(5_000L)
        assertTrue(c.guarded(5_000L + RollCursor.GUARD_MS - 1))
    }

    @Test fun theAnsweredRollGivesTheCursorToTheOneThatTookItsPlaceOnGreed() {
        val c = RollCursor()
        c.reset(three, 0L)
        c.key("PADDDOWN", three); c.key("PADDLEFT", three)
        assertEquals(2, c.rollId); assertEquals("need", c.choice)
        c.sync(listOf(item(1), item(3)), 10L)                            // 2 answered
        assertEquals("the one after it, now in its place", 3, c.rollId)
        assertEquals("greed", c.choice)
        c.sync(listOf(item(1)), 20L)                                      // the last one answered: the one before
        assertEquals(1, c.rollId); assertEquals("greed", c.choice)
        c.sync(emptyList(), 30L)
        assertEquals(-1, c.rollId); assertNull(c.choice)
    }

    @Test fun aChoiceTheGameNoLongerOffersGoesBackToGreed() {
        val c = RollCursor()
        val a = listOf(item(1, de = true))
        c.reset(a, 0L)
        c.key("PADDRIGHT", a)
        assertEquals("de", c.choice)
        c.sync(listOf(item(1, de = false)), 10L)
        assertEquals("greed", c.choice)
    }

    /** review of 12-16: one tap on the DEFAULT highlight (Greed at the open, after a fight's grow - "a second make-it-bigger tap") never
     *  rolls; only a highlight the player put there (a finger past the guard, the D-pad's Left / Right) is armed. A rolls the default */
    @Test fun theDefaultHighlightIsNeverArmed() {
        val c = RollCursor()
        c.reset(three, 0L)
        val t = RollCursor.GUARD_MS + 10
        assertFalse("the default placement is not armed", c.armed)
        assertEquals("one tap on the default Greed past the guard: only arms it", RollCursor.Act.Select, c.tap(1, "greed", three, t))
        assertTrue(c.armed)
        c.reset(three, t + 100)                                           // the window grows again (a fight's end): the default again
        assertFalse("a reset disarms", c.armed)
        assertEquals(RollCursor.Act.Select, c.tap(1, "greed", three, t + 100 + RollCursor.GUARD_MS + 10))
        // inside the guard a tap moves the highlight but never arms it
        c.changed(5_000L)
        assertEquals(RollCursor.Act.Select, c.tap(1, "need", three, 5_000L + 10))
        assertEquals("need", c.choice); assertFalse("inside the guard: not armed", c.armed)
        assertEquals("so the next tap past the guard only arms", RollCursor.Act.Select, c.tap(1, "need", three, 5_000L + RollCursor.GUARD_MS + 1))
        assertEquals(RollCursor.Act.Roll(1, "need"), c.tap(1, "need", three, 5_000L + RollCursor.GUARD_MS + 50))
        // the D-pad: Left / Right arm (the player chose it), Up / Down land on the next roll's default (not armed)
        c.reset(three, 10_000L)
        c.key("PADDDOWN", three)
        assertEquals(2, c.rollId); assertFalse("Down: the next roll's default, not armed", c.armed)
        c.key("PADDLEFT", three)
        assertTrue("Left: armed", c.armed)
        assertEquals("a finger on the D-pad's choice rolls it", RollCursor.Act.Roll(2, "need"), c.tap(2, "need", three, 10_000L + RollCursor.GUARD_MS + 5))
        // a card tap on another roll: its default, not armed; A still rolls the default
        c.reset(three, 20_000L)
        c.pick(3, three)
        assertEquals(3, c.rollId); assertFalse(c.armed)
        assertEquals("A rolls the default (armed or not)", RollCursor.Act.Roll(3, "greed"), c.key("PAD1", three))
        // a roll leaving gives the next one its default, disarmed
        c.key("PADDRIGHT", three); assertTrue(c.armed)
        c.sync(listOf(item(1), item(2)), 30_000L)
        assertFalse("the roll that took its place: the default, not armed", c.armed)
    }

    @Test fun theGamesConfirmShowsItsRoll() {
        val c = RollCursor()
        c.reset(three, 0L)
        c.force(3, three, 500L)
        assertEquals(3, c.rollId); assertEquals("greed", c.choice)
        assertTrue("a forced move is a layout change", c.guarded(500L + 1))
    }
}
