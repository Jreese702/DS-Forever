package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 748 (a player on 1.0.62: "when you switch the merchants tab with tactile controls and then use the arrow to navigate, it switches
 * back to the previous tab"): the vendor's tab is one, the add-on's; a finger's goes there and is never undone by a document from before it.
 */
class VendorTabTouchTest {
    private fun open(): VendorTabTouch = VendorTabTouch().also { assertEquals("the first document", "buy", it.take("buy", 0, true, 0L)) }

    @Test fun aFingersTabStaysUntilTheAddOnHasIt() {
        val v = open()
        v.sent(1_000L)
        assertNull("a document from before the touch", v.take("buy", 0, false, 1_100L))
        assertNull("an arrow pressed before the add-on had it: still not back", v.take("buy", 0, true, 1_200L))
        assertEquals("counted", "sell", v.take("sell", 1, false, 1_300L))
        assertNull("nothing new", v.take("sell", 1, false, 1_400L))
        assertEquals("the next arrow: on Sell", "sell", v.take("sell", 1, true, 1_500L))
    }

    @Test fun theControllersTabAfterIt() {
        val v = open()
        v.sent(1_000L)
        assertEquals("the touch and an arrow Right in one document", "back", v.take("back", 1, true, 1_300L))
        assertEquals("the arrow Left", "sell", v.take("sell", 1, true, 2_000L))
    }

    @Test fun twoQuickTouches() {
        val v = open()
        v.sent(1_000L); v.sent(1_200L)
        assertNull("the first alone: no flash of its tab", v.take("sell", 1, false, 1_300L))
        assertEquals("back", v.take("back", 2, false, 1_400L))
    }

    @Test fun aTouchThatNeverArrived() {
        val v = open()
        v.sent(1_000L)
        assertNull(v.take("buy", 0, false, 1_500L))
        assertEquals("after the wait the add-on's tab counts", "buy", v.take("buy", 0, false, 1_000L + VendorTabTouch.WAIT_MS))
        assertTrue("a finger on the open Sell tells it again", v.differs("sell"))
        assertFalse(v.differs("buy"))
        v.sent(5_000L)
        assertFalse("not while one is on its way", v.differs("sell"))
    }

    @Test fun noCellForTheTabs() {
        // an older add-on: the app's own tab stays until the controller moves, as before
        val v = open()
        assertNull(v.take("buy", 0, false, 9_000L))
        assertEquals("buy", v.take("buy", 0, true, 9_500L))
    }

    @Test fun anotherVendorAndAReload() {
        val v = open()
        v.sent(1_000L)
        v.reset()
        assertEquals("the next vendor's first document", "buy", v.take("buy", 7, false, 1_100L))
        assertNull("the count starts again after a reload: nothing owed, nothing new", v.take("buy", 0, false, 1_200L))
        v.sent(2_000L)
        assertEquals("sell", v.take("sell", 1, false, 2_200L))
    }

    @Test fun theCellsRow() {
        for (t in listOf("buy", "sell", "back")) assertEquals("ipick", InteractRows.of("mertab $t"))
    }
}
