package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * feat/dungeon-atlas THE MAP ROOM BY ITSELF (the user's pick, 2026-12-07): "When the player enters a dungeon, the app brings up the Map
 * room on that dungeon's page by itself ... Leaving the dungeon puts back the room the player was in before, unless they moved
 * elsewhere themselves meanwhile. Don't switch during a fight, or while a text entry, a confirm or a pop-up is open; wait until it
 * closes."
 */
class DungeonAutoRoomTest {
    private enum class R { HOME, MAP, BAGS, CHAT }

    @Test fun inThenOutPutsTheRoomBack() {
        val a = DungeonAutoRoom(R.MAP)
        a.entered(R.BAGS)
        assertEquals(R.MAP, a.step(R.BAGS, blocked = false))
        assertTrue(a.auto); assertEquals(R.BAGS, a.before)
        a.left()
        assertEquals(R.BAGS, a.step(R.MAP, blocked = false))
        assertFalse(a.pending || a.auto)
    }

    @Test fun aFightOrAPopUpMakesItWait() {
        val a = DungeonAutoRoom(R.MAP)
        a.entered(R.HOME)
        assertNull(a.step(R.HOME, blocked = true))
        assertTrue("still waiting", a.pending)
        assertNull(a.step(R.HOME, blocked = true))
        assertEquals("once it closes", R.MAP, a.step(R.HOME, blocked = false))
        a.left()
        assertNull(a.step(R.MAP, blocked = true))
        assertEquals(R.HOME, a.step(R.MAP, blocked = false))
    }

    @Test fun movingElsewhereMeanwhileKeepsTheirRoom() {
        val a = DungeonAutoRoom(R.MAP)
        a.entered(R.HOME); a.step(R.HOME, false)
        a.moved(R.CHAT)
        a.left()
        assertFalse(a.pending)
        assertNull(a.step(R.CHAT, false))
        // back on the map by their own hand: theirs too, nothing put back
        val b = DungeonAutoRoom(R.MAP)
        b.entered(R.HOME); b.step(R.HOME, false)
        b.moved(R.BAGS); b.moved(R.MAP)
        b.left()
        assertNull(b.step(R.MAP, false))
    }

    @Test fun leavingBeforeTheWaitEndsDropsTheSwitch() {
        val a = DungeonAutoRoom(R.MAP)
        a.entered(R.HOME)
        assertNull(a.step(R.HOME, blocked = true))
        a.left()
        assertNull(a.step(R.HOME, false))
        assertFalse(a.pending)
    }

    @Test fun alreadyOnTheMapNothingToPutBack() {
        val a = DungeonAutoRoom(R.MAP)
        a.entered(R.MAP)
        assertNull(a.step(R.MAP, false))
        a.left()
        assertNull(a.step(R.MAP, false))
    }

    @Test fun oneDungeonToTheNextKeepsTheFirstRoom() {
        val a = DungeonAutoRoom(R.MAP)
        a.entered(R.BAGS); a.step(R.BAGS, false)
        a.entered(R.MAP)                      // straight into another dungeon (the room it put up still on show)
        assertNull(a.step(R.MAP, false))
        a.left()
        assertEquals(R.BAGS, a.step(R.MAP, false))
    }

    @Test fun theyOpenedTheMapThemselvesWhileItWaited() {
        val a = DungeonAutoRoom(R.MAP)
        a.entered(R.HOME)
        a.step(R.HOME, blocked = true)
        a.moved(R.MAP)
        assertFalse(a.pending)
        a.left()
        assertNull(a.step(R.MAP, false))
    }
}
