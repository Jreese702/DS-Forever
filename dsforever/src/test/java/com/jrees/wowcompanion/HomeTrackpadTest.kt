package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * HOME'S TRACK PAD WIDGET (issue 552, a player: "i want an option to swap the chat or map into a trackpad"; the user 2026-12-13: "The
 * track pad should be a new home widget"): a module like the Bags widget - the foot of the chat's or the map's column - with S / M / L,
 * off Home until "+" adds it; the Track Pad tool's pad (InputSink's pointer and two buttons only).
 */
class HomeTrackpadTest {
    private val id = HomeLayout.ModId.TRACKPAD

    @Test fun offHomeUntilPlusAddsItAtTheChatsFootSizeM() {
        val l = HomeLayout()
        assertNull("never on Home by default", l.mod(id))
        assertFalse(HomeModules.onHome(EditStop.TRACKPAD, l))
        assertTrue("offered by +", HomeModules.picker(true, l).any { it.stop == EditStop.TRACKPAD })
        assertEquals("Track Pad", HomeModules.of(EditStop.TRACKPAD)!!.name)
        assertTrue(EditStop.TRACKPAD.movable && EditStop.TRACKPAD.removable && EditStop.TRACKPAD.hasMenu)
    }

    @Test fun itsPlacesAndSizesAndTheRecordKeepsThem() {
        assertEquals(listOf(HomeLayout.ModDock.FOOT_CHAT, HomeLayout.ModDock.FOOT_MAP), id.docks)
        assertEquals(HomeLayout.ModSize.values().toList(), id.sizes(HomeLayout.ModDock.FOOT_MAP))
        val m = HomeLayout.Mod(id, HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.L)
        assertEquals(m, HomeLayout.Mod.parse(m.key))
        assertNull("not a line in the chat", HomeLayout.Mod.parse("TRACKPAD.IN_CHAT.S"))
        assertTrue(HomeModules.trackpadH(HomeLayout.ModSize.S) < HomeModules.trackpadH(HomeLayout.ModSize.M))
        assertTrue(HomeModules.trackpadH(HomeLayout.ModSize.M) < HomeModules.trackpadH(HomeLayout.ModSize.L))
    }

    @Test fun theSolverLaysItAtItsColumnsFootAndTheColumnEndsOverIt() {
        val src = File(listOf("../companion/app/src/main/java/com/jrees/wowcompanion/HomeLayoutSolver.kt",
            "companion/app/src/main/java/com/jrees/wowcompanion/HomeLayoutSolver.kt").first { File(it).isFile }).readText()
        assertTrue("foot(r, s, m.dock.column, HomePart.TRACKPAD, HomeModules.trackpadH(m.size)" in src)
    }

    @Test fun onlyThePointerAndTheTwoButtonsReachTheGame() {
        val v = File(listOf("../companion/app/src/main/java/com/jrees/wowcompanion/HomeTrackpadView.kt",
            "companion/app/src/main/java/com/jrees/wowcompanion/HomeTrackpadView.kt").first { File(it).isFile }).readText()
        val calls = Regex("InputSink\\.(\\w+)").findAll(v).map { it.groupValues[1] }.toSet()
        assertEquals("the widget itself only turns the arrow on / off (TrackpadView moves and clicks)", setOf("gamePointer"), calls)
        for (bad in listOf("gameKeys", "charKey", "gameEnter", "SetCVar", "SetBinding")) assertFalse(bad, bad in v)
    }
}
