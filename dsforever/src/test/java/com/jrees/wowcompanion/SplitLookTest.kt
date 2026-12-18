package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE 717 SPLIT SCREEN, the review: the bottom half is DS Forever's while the player plays - PLAY there is Home's page (as the
 * Thor's bottom screen), not an empty black half under the docks. Not split (every Thor, the Duo, a wide phone, a near-square screen
 * with the setting Off) = every look exactly as SingleLook.of says.
 */
class SplitLookTest {
    private val inputs = listOf(
        SingleLook.In(),
        SingleLook.In(launchCover = true),
        SingleLook.In(room = "CHAT"),
        SingleLook.In(room = "SETTINGS", layoutEdit = true),
        SingleLook.In(pause = true),
        SingleLook.In(npc = true, loot = true),
        SingleLook.In(dialog = true),
        SingleLook.In(waiting = true),
        SingleLook.In(glanceHub = true),
        SingleLook.In(menuRow = true),
        SingleLook.In(menuDrop = true),
        SingleLook.In(quick = true),
        SingleLook.In(classWheel = true),
        SingleLook.In(tool = 0),
        SingleLook.In(lb = true),
        SingleLook.In(fightRolls = true),
        SingleLook.In(sheet = "chat"),
        SingleLook.In(sheet = "map"),
    )

    @Test fun notSplitChangesNothing() {
        for (vision in listOf(false, true)) for (i in inputs) {
            val l = SingleLook.of(i, vision)
            assertSame("$i vision $vision", l, SingleLook.forSplit(l, false))
        }
    }

    @Test fun playInTheBottomHalfIsHomesPage() {
        for (vision in listOf(false, true)) {
            val l = SingleLook.forSplit(SingleLook.of(SingleLook.In(), vision), true)
            assertEquals(SingleLook.Frame.FULL, l.frame)
            assertEquals(SingleLook.Root.HOME, l.root)
            assertEquals(0f, l.dim, 0f)
            assertTrue(l.touchable)
            assertFalse(l.docks)
            assertFalse(l.play)
            assertTrue(SingleLook.canType(l))
        }
    }

    @Test fun everythingElseAsTheFloatingMode() {
        for (vision in listOf(false, true)) for (i in inputs.drop(1)) {
            if (i.sheet != null && !vision) continue                     // a sheet is the vision's only (without it: PLAY)
            val l = SingleLook.of(i, vision)
            assertSame("$i vision $vision", l, SingleLook.forSplit(l, true))
        }
    }

    @Test fun theStripsAndTheCoverStayTheirOwn() {
        for (i in listOf(SingleLook.In(launchCover = true), SingleLook.In(waiting = true), SingleLook.In(tool = 0), SingleLook.In(lb = true),
                SingleLook.In(fightRolls = true))) {
            val l = SingleLook.forSplit(SingleLook.of(i), true)
            assertEquals("$i", SingleLook.Frame.HIDDEN, l.frame)
        }
    }

    @Test fun homesGlanceInTheSplitIsTheSamePageUndimmedOnlyAtPlay() {
        // B on Home's glance ends it (glanceHub false): the split shows Home's page again, the game keeps the keys (no pad asked)
        val glance = SingleLook.of(SingleLook.In(glanceHub = true))
        val after = SingleLook.forSplit(SingleLook.of(SingleLook.In()), true)
        assertEquals(glance.root, after.root)
        assertEquals(glance.frame, after.frame)
    }
}
