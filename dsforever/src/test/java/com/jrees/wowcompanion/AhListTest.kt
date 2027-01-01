package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Interact i174: an AH listing is pressed on the one listing cell ("ahlist", iact) with its row number first; an older add-on's own cell wins */
class AhListTest {
    @Test fun theListingCell() {
        assertEquals(10, AhList.cell(-1, 10, 7))
        assertEquals(22, AhList.cell(22, 10, 7))
        assertEquals(-1, AhList.cell(-1, -1, 7))
        assertEquals("past the count row's 40: none", -1, AhList.cell(-1, 10, 41))
    }

    @Test fun aPress() {
        assertEquals(AhList.Press("ahlist", 10, 7), AhList.press("ahrow 7", -1, 10))
        assertEquals(AhList.Press("ahrow 7", 22, 0), AhList.press("ahrow 7", 22, 10))
        assertNull(AhList.press("ahrow 7", -1, -1))
        assertNull(AhList.press("ahbuy", -1, 10))
        assertNull(AhList.press("ahrow x", -1, 10))
        assertEquals("iact", InteractRows.of(AhList.CMD))
    }

    @Test fun waitingOnAPress() {
        assertTrue(AhList.waiting("ahlist", "ahrow 3"))
        assertTrue(AhList.waiting("ahrow 3", "ahrow 3"))
        assertFalse(AhList.waiting("ahlist", "ahbuy"))
        assertFalse(AhList.waiting(null, "ahrow 3"))
    }

    /** Interact i211 (issue 772): right after the mailbox nothing has a cell of its own; the two shared ones answer, the number first */
    @Test fun theSharedCells() {
        assertEquals(9, AhList.number(109))
        assertEquals("a real column", 0, AhList.number(39))
        assertEquals("none", 0, AhList.number(-1))
        assertEquals("past the count row", 0, AhList.number(141))
        assertEquals(AhList.Press("ahpick", 22, 3), AhList.result("ahres 3", -1, 22))
        assertNull("its own cell wins", AhList.result("ahres 3", 5, 22))
        assertNull("an add-on without them", AhList.result("ahres 3", -1, -1))
        assertNull(AhList.result("ahres 41", -1, 22))
        assertNull(AhList.result("ahrow 3", -1, 22))
        assertEquals("isell", InteractRows.of(AhList.DO)); assertEquals("isell", InteractRows.of(AhList.PICK))
    }

    @Test fun whatAQuantityTakes() {
        val n = listOf(5, 192, 33, 1910); val mine = listOf(true, false, false, false)
        assertEquals(listOf(0, 1, 0, 0), AhTiers.take(n, mine, 1))
        assertEquals(listOf(0, 192, 33, 0), AhTiers.take(n, mine, 225))
        assertEquals(listOf(0, 192, 33, 75), AhTiers.take(n, mine, 300))
        assertEquals("more than there is", listOf(0, 192, 33, 1910), AhTiers.take(n, mine, 9999))
        assertEquals(emptyList<Int>(), AhTiers.take(emptyList(), emptyList(), 1))
    }

    @Test fun theTiersScrollToIt() {
        assertEquals("in view: still", 100f, AhTiers.show(100f, 200f, 72f, 500f), 0f)
        assertEquals("below", 172f, AhTiers.show(0f, 600f, 72f, 500f), 0f)
        assertEquals("above", 64f, AhTiers.show(300f, 64f, 72f, 500f), 0f)
        assertEquals("nothing taken", 0f, AhTiers.show(300f, -64f, 72f, 500f), 0f)
    }
}
