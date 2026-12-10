package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** fix/hold-delete-anim Interact i189 (the user's pick: "Test fire-at-fill on the Thor"): Make Space's fire-at-fill switch, a test build only */
class MakeSpaceFillTest {
    @After fun down() { MakeSpaceFill.testBuild = { false } }

    @Test fun aReleaseBuildNeverTapsIt() {
        assertFalse(MakeSpaceFill.due(test = false, on = false, cell = 4, now = 10_000L, lastAt = 0L))
        MakeSpaceFill.testBuild = { false }
        assertFalse(MakeSpaceFill.dueHere(on = false, cell = 4, now = 10_000L, lastAt = 0L))
        MakeSpaceFill.testBuild = { throw IllegalStateException("no flag") }
        assertFalse("a flag that cannot be read = off", MakeSpaceFill.dueHere(on = false, cell = 4, now = 10_000L, lastAt = 0L))
    }

    @Test fun aTestBuildTapsItUntilTheScreenSaysOn() {
        MakeSpaceFill.testBuild = { true }
        assertTrue(MakeSpaceFill.dueHere(on = false, cell = 4, now = 10_000L, lastAt = 0L))
        assertFalse("on already: nothing", MakeSpaceFill.dueHere(on = true, cell = 4, now = 10_000L, lastAt = 0L))
        assertFalse("no cell: nothing", MakeSpaceFill.dueHere(on = false, cell = -1, now = 10_000L, lastAt = 0L))
        assertFalse("not again within AGAIN_MS", MakeSpaceFill.dueHere(on = false, cell = 4, now = 11_000L, lastAt = 10_000L))
        assertTrue("again after it (a /reload cleared it)", MakeSpaceFill.dueHere(on = false, cell = 4, now = 13_000L, lastAt = 10_000L))
    }

    /** fix/bags-hold-delete Interact i193: the delete runs on A's key-up, so a full controller hold says to let go (a finger's fires at the fill) */
    @Test fun aFullControllerHoldSaysLetGo() {
        assertEquals("Hold to delete", MakeSpaceFill.label(ctlHeld = 0f, padHeld = 0f))
        assertEquals("Hold to delete", MakeSpaceFill.label(ctlHeld = 0.6f, padHeld = 0.99f))
        assertEquals("Let go to delete", MakeSpaceFill.label(ctlHeld = 1f, padHeld = 0f))
        assertEquals("Let go to delete", MakeSpaceFill.label(ctlHeld = 0f, padHeld = 1f))
    }

    @Test fun theNewWordsAreTranslated() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { java.io.File(it) }.first { it.isDirectory }
        Tr.load("es", java.io.File(dir, "es.json").readText())
        Tr.load("fr", java.io.File(dir, "fr.json").readText())
        for (w in listOf(MakeSpaceFill.LET_GO, "The game blocked the delete (ADDON_ACTION_BLOCKED)", "The game kept that item"))
            for (l in listOf("es", "fr")) assertTrue("$w ($l)", Tr.t(w, l) != w)
    }

    @Test fun theCellIsOnIsell() {
        assertEquals("isell", InteractRows.of(MakeSpaceFill.CMD))
    }
}
