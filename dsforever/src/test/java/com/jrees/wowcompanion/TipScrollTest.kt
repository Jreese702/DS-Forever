package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * feat/tooltip-scroll (the user, 2026-12-08: "I think that there should be a limit on Item tooltip size, where the right stick needs to
 * take over to scroll the whole thing"): the cap's math (TipCap) and one view's scroll (TipScroll): the right stick by its deflection,
 * a finger drag on the window, a new item back at its top. Also issue 233's rules, kept from TipStack.Touch: a finger on a shown
 * tooltip is the tooltip's, a frame that drew none lets every touch through.
 */
class TipScrollTest {

    // ---- the cap

    @Test fun aTooltipUnderTheCapShowsWhole() {
        assertEquals(420f, TipCap.window(420f, 900f), 0f)
        assertEquals(0f, TipCap.over(420f, 900f), 0f)
        assertEquals(TipCap.MAX_H, TipCap.window(TipCap.MAX_H, 900f), 0f)     // exactly the cap: whole, nothing to scroll
        assertEquals(0f, TipCap.over(TipCap.MAX_H, 900f), 0f)
    }

    @Test fun aTallerOneIsCutAtTheCapAndScrollsTheRest() {
        assertEquals(TipCap.MAX_H, TipCap.window(1000f, 900f), 0f)
        assertEquals(1000f - TipCap.MAX_H, TipCap.over(1000f, 900f), 0f)
    }

    @Test fun aRoomSmallerThanTheCapCutsAtTheRoom() {
        assertEquals(450f, TipCap.window(1000f, 450f), 0f)
        assertEquals(550f, TipCap.over(1000f, 450f), 0f)
        assertEquals(0f, TipCap.window(300f, -20f), 0f)                        // no room at all: nothing, never negative
    }

    @Test fun theCapIsTheSameEverywhereAndLeavesTheListRoom() {
        // the bottom screen's rooms are 1007 px tall: the cap leaves at least a third of a room's height for its list
        assertTrue(TipCap.MAX_H <= 1007f * 2f / 3f)
        assertTrue("about 16 of the game's 32 px tooltip lines", TipCap.MAX_H >= 16 * 32f)
    }

    @Test fun theWindowStandsByItsRowInsideTheRoom() {
        assertEquals(300f, TipCap.top(300f, 600f, 100f, 1000f), 0f)           // room under the row: level with it
        assertEquals(400f, TipCap.top(700f, 600f, 100f, 1000f), 0f)           // lifted only as far as it must
        assertEquals(100f, TipCap.top(50f, 600f, 100f, 1000f), 0f)            // never above the room
    }

    // ---- the right stick

    @Test fun theStickScrollsByItsDeflection() {
        val dz = TipCap.DEADZONE
        assertEquals(100f, TipCap.stick(100f, 500f, dz, 16), 0f)              // inside the dead-zone: still
        assertEquals(100f, TipCap.stick(100f, 500f, -dz * 0.9f, 16), 0f)
        val slow = TipCap.stick(100f, 500f, 0.5f, 100) - 100f
        val fast = TipCap.stick(100f, 500f, 1f, 100) - 100f
        assertTrue("further pushed, faster", fast > slow && slow > 0f)
        assertEquals(TipCap.SPEED * 0.1f, fast, 0.01f)                         // full deflection: SPEED px a second
        assertEquals("past full counts as full", fast, TipCap.stick(100f, 500f, 1.3f, 100) - 100f, 0.01f)
        assertTrue(TipCap.stick(100f, 500f, -1f, 50) < 100f)                   // up scrolls back up
        assertEquals(500f, TipCap.stick(490f, 500f, 1f, 1000), 0f)            // clamped to the end
        assertEquals(0f, TipCap.stick(10f, 500f, -1f, 1000), 0f)              // ... and the top
        assertEquals(0f, TipCap.stick(10f, 0f, 1f, 1000), 0f)                 // a tooltip that fits never scrolls
    }

    @Test fun bagsUsesTheSameStick() {
        assertEquals(TipCap.stick(100f, 500f, 0.7f, 40), BagsCursor.stickScroll(100f, 500f, 0.7f, 40), 0f)
    }

    @Test fun theStickMovesTheScrollEachFrame() {
        var now = 1000L
        val s = TipScroll(null) { now }
        s.frame("buy 1 2", 400f, 0f, 100f, 500f, 700f)
        s.stickInput(1f)
        now += 40
        val a = s.frame("buy 1 2", 400f, 0f, 100f, 500f, 700f)
        assertEquals(TipCap.SPEED * 0.04f, a, 0.01f)
        now += 500                                                             // a long gap counts as one 50 ms frame, never a jump
        val b = s.frame("buy 1 2", 400f, 0f, 100f, 500f, 700f)
        assertEquals(a + TipCap.SPEED * 0.05f, b, 0.01f)
        s.stickInput(0f)
        now += 40
        assertEquals(b, s.frame("buy 1 2", 400f, 0f, 100f, 500f, 700f), 0f)
    }

    @Test fun theScrollResetsWhenTheItemChanges() {
        var now = 0L
        val s = TipScroll(null) { now }
        s.frame("a", 400f, 0f, 100f, 500f, 700f)
        s.down(200f, 600f); s.move(400f); s.up()
        assertEquals(200f, s.px, 0f)
        assertEquals(0f, s.frame("b", 400f, 0f, 100f, 500f, 700f), 0f)
        assertEquals(0f, s.frame("a", 400f, 0f, 100f, 500f, 700f), 0f)       // back to a: from its top again
    }

    @Test fun aTooltipThatNowFitsIsAtItsTop() {
        val s = TipScroll(null) { 0L }
        s.frame("a", 400f, 0f, 100f, 500f, 700f)
        s.down(200f, 600f); s.move(300f); s.up()
        assertEquals(300f, s.px, 0f)
        assertEquals(120f, s.frame("a", 120f, 0f, 100f, 500f, 700f), 0f)     // less to scroll (X let go): clamped
        assertEquals(0f, s.frame("a", 0f, 0f, 100f, 500f, 700f), 0f)
    }

    // ---- issue 759: "comparing multiple items, like rings, should require the left joystick to scroll ... scrolling should not move quest
    // item out of view of comparison"

    @Test fun theItemStaysWhileTheWornPiecesScroll() {
        assertEquals("it fits: it stands still", 0f, TipCap.lift(300f, -120f), 0f)
        assertEquals("the taller column follows the scroll", 300f, TipCap.lift(300f, 420f), 0f)
        assertEquals("a column stops at its own end", 80f, TipCap.lift(300f, 80f), 0f)
    }

    @Test fun theLeftStickScrollsOnlyWhileXIsHeld() {
        var now = 0L
        val s = TipScroll(null) { now }
        fun step(): Float { now += 40; return s.frame("a", 400f, 0f, 100f, 500f, 700f) }
        step()
        s.leftInput(1f)
        assertEquals("not held: the left stick is the game's", 0f, step(), 0f)
        s.leftToo = true
        s.leftInput(1f)
        assertEquals(TipCap.SPEED * 0.04f, step(), 0.01f)
        val at = s.px
        s.leftToo = false                                                      // X let go with the stick still pushed
        assertEquals("nothing left over", at, step(), 0f)
        s.leftToo = true
        assertEquals("... nor when X goes down again", at, step(), 0f)
        s.stickInput(-1f)
        assertTrue("the right stick as before", step() < at)
    }

    @Test fun theDpadStepsStayInside() {
        val s = TipScroll(null) { 0L }
        s.nudge(60f)
        assertEquals("nothing to scroll", 0f, s.px, 0f)
        s.frame("a", 100f, 0f, 100f, 500f, 700f)
        s.nudge(60f); assertEquals(60f, s.px, 0f)
        s.nudge(60f); assertEquals(100f, s.px, 0f)
        s.nudge(-500f); assertEquals(0f, s.px, 0f)
    }

    // ---- a finger

    @Test fun aDragScrollsTheWindowNeverPastItsEnds() {
        val s = TipScroll(null) { 0L }
        s.frame("a", 300f, 100f, 200f, 500f, 800f)
        assertTrue(s.down(300f, 700f))
        assertTrue(s.move(600f))
        assertEquals(100f, s.px, 0f)                                           // dragging up reads further down
        s.move(0f)
        assertEquals("never past the end", 300f, s.px, 0f)
        assertTrue(s.up())
        s.down(300f, 300f); s.move(300f + 1000f)
        assertEquals("never above the top", 0f, s.px, 0f)
        s.up()
    }

    @Test fun aFingerBesideItGoesToTheWindowUnder() {
        val s = TipScroll(null) { 0L }
        s.frame("a", 300f, 100f, 200f, 500f, 800f)
        assertFalse(s.down(50f, 500f))
        assertFalse(s.move(300f))
        assertFalse(s.up())
    }

    @Test fun aTooltipThatFitsTakesNoFingerUnlessAsked() {
        val s = TipScroll(null) { 0L }
        s.frame("a", 0f, 100f, 200f, 500f, 800f)
        assertFalse("it fits: the tile under it keeps its touch", s.down(300f, 500f))
        s.frame("a", 0f, 100f, 200f, 500f, 800f, touch = true)               // the vendor's list (issue 233): always the tooltip's
        assertTrue(s.down(300f, 500f))
        assertTrue(s.up())
        assertFalse("a second up is no longer the tooltip's", s.up())
    }

    @Test fun noTooltipThisFrameNoTouch() {
        val s = TipScroll(null) { 0L }
        s.frame("a", 300f, 100f, 200f, 500f, 800f)
        s.clear()
        assertFalse(s.down(300f, 500f))
        s.frame("a", 300f, 100f, 200f, 500f, 800f, shown = false)            // measured, still fading in: not yet
        assertFalse(s.down(300f, 500f))
        s.frame("a", 300f, 100f, 200f, 500f, 800f)
        s.none()
        assertFalse(s.down(300f, 500f))
    }

    // ---- the camera hold (the user's pick: "contextual, hold the camera if the tooltip calls for it")

    @Test fun theCameraIsHeldWhileAnyCutTooltipReadsTheStick() {
        val calls = ArrayList<Boolean>()
        val off = TipHold.onChange { calls.add(TipHold.wanted) }
        try {
            val a = Any(); val b = Any()
            assertFalse(TipHold.wanted)
            TipHold.want(a, true)
            TipHold.want(b, true)                                              // a second reader: no second send
            TipHold.want(a, true)
            assertEquals(listOf(true), calls)
            TipHold.want(a, false)
            assertTrue("one still reads: still held", TipHold.wanted)
            TipHold.want(b, false)
            assertFalse(TipHold.wanted)
            assertEquals("held once, let go once", listOf(true, false), calls)
            TipHold.want(b, false)                                             // a let-go twice: nothing more
            assertEquals(2, calls.size)
        } finally { off() }
    }

    @Test fun theHoldsCodeIsItsOwn() {
        assertEquals(listOf(PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 38, PadMapModel.ROW_PADTAB to 0,
            PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 0), PadMapModel.tipHoldCells(false))
        val mine = PadMapModel.P4_TIP_HOLD..PadMapModel.P4_TIP_HOLD
        for ((name, r) in PadMapModel.PAGE4_CODES) if (name != "tooltip stick hold")
            assertTrue("page-4 code 39 is not $name's", r.intersect(mine).isEmpty())
        assertTrue("the renewal well inside the add-on's 10 s lease", TipHold.RENEW_MS * 2 < 10_000L)
    }

    // ---- the thumb

    @Test fun theThumbShowsWhereTheWindowIs() {
        val (t0, t1) = TipCap.thumb(0f, 300f, 600f, 600f, 0f)
        assertEquals(0f, t0, 0f); assertEquals(150f, t1, 0.01f)                // half of it shown: half the track, at the top
        val (e0, e1) = TipCap.thumb(0f, 300f, 600f, 600f, 600f)
        assertEquals(150f, e0, 0.01f); assertEquals(300f, e1, 0.01f)           // at the end: at the track's foot
        val (s0, s1) = TipCap.thumb(0f, 300f, 600f, 100000f, 0f)
        assertEquals("never thinner than 28 px", 28f, s1 - s0, 0.01f)
    }
}
