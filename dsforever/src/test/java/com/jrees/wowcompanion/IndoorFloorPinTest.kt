package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Issue 741 (the map crashed with "Index: 1, Size: 1"): a floor picked by hand on the open map counts only in the room it was picked in, and
 * only while that room has it. The map itself: HomeIndoorMapsTest.
 */
class IndoorFloorPinTest {
    private fun pinned(level: Int, pinnedIn: String, here: String, count: Int) = IndoorFloorBlend.pinned(level, pinnedIn, here, count)

    @Test fun aPickedFloorCountsInItsOwnRoom() {
        assertEquals(1, pinned(1, "inn", "inn", 2))
        assertEquals("the ground floor is a pick too", 0, pinned(0, "inn", "inn", 2))
        assertEquals("the top one of twelve", 11, pinned(11, "inn", "inn", 12))
    }

    @Test fun inAnotherRoomItIsNone() {
        assertEquals("fewer floors there (the crash)", -1, pinned(1, "inn", "shop", 1))
        assertEquals("as many floors there: still nobody's pick", -1, pinned(1, "inn", "house", 2))
        assertEquals(-1, pinned(0, "inn", "shop", 1))
    }

    @Test fun aFloorTheRoomNoLongerHasIsNoneNeverTheNearest() {
        // the maps were built again and the room has fewer floors now
        assertEquals(-1, pinned(1, "inn", "inn", 1))
        assertEquals(-1, pinned(2, "inn", "inn", 2))
        assertEquals(-1, pinned(0, "inn", "inn", 0))
    }

    @Test fun noPickIsNone() {
        assertEquals(-1, pinned(-1, "", "inn", 2))
        assertEquals(-1, pinned(-1, "inn", "inn", 2))
    }
}
