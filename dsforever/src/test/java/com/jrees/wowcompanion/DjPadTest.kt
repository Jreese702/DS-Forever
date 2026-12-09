package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE DUNGEON JOURNAL'S WINDOW BY THE PAD, THE APP'S HALF (feat/dj-pad; the user, 2026-12-08: "What about dungeon journal?", their pick
 * "Make its own window pad-friendly"): the pause wheel's slice (hidden without the add-on, greyed in a fight, the pause row's open cell),
 * the gwin doc's `dj` part read, the app's LB / LT to cells 14 / 15 only while the capture's guest "dj" holds, and the add-on's numbers
 * read from Radial.lua. tools/test_dj_pad.py proves the add-on's half under the stubbed game. The fixtures are made up (no DungeonJournal).
 */
class DjPadTest {
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }
    private val radial get() = File(src, "../../../../assets/companion/addons/WowCompanionSpells/Radial.lua").readText()

    @After fun down() = GameWindows.reset()

    private fun doc(dj: String? = """{"open":12,"close":13,"pad":true}""", fight: Boolean = false) = JSONObject(
        """{"type":"gwin","v":"w2","why":"dj","row":"radial","cols":{"collections":24,"time":25},"x":{},"has":{"time":true},
        "shown":{},"fight":$fight${if (dj != null) ""","dj":$dj""" else ""}}""")

    private fun slice() = HomePauseModel.PAGES.flatten().filterNotNull().first { it.key == GameWindows.DJ }

    @Test fun theSliceIsAGameWindowOnPageThree() {
        val s = slice()
        assertEquals(HomePauseModel.Kind.WINDOW, s.kind)
        assertEquals("Dungeon Journal", s.label)
        assertTrue("on the right page", HomePauseModel.PAGES[2].contains(s))
    }

    @Test fun hiddenWithoutTheAddOnShownWithIt() {
        val f = HomePauseModel.Flow()
        f.turn(1)                                                       // page 3
        assertTrue(GameWindows.djHidden(null))
        GameWindows.onDoc(doc(dj = null), 0L)
        assertTrue("no dj part: hidden", GameWindows.djHidden(GameWindows.doc))
        f.djHidden = GameWindows.djHidden(GameWindows.doc)
        assertNull(f.slices().filterNotNull().firstOrNull { it.key == GameWindows.DJ })
        GameWindows.onDoc(doc(), 0L)
        f.djHidden = GameWindows.djHidden(GameWindows.doc)
        val s = f.slices().filterNotNull().first { it.key == GameWindows.DJ }
        assertTrue(s.enabled)
    }

    @Test fun theDocsPartIsRead() {
        val d = GameWindows.parse(doc(dj = """{"open":12,"close":13,"shown":true,"held":true,"pad":true}"""))
        assertEquals(GameWindows.Dj(12, 13, shown = true, held = true, pad = true), d?.dj)
        assertNull(GameWindows.parse(doc(dj = """{"open":12}"""))?.dj)
        assertNull(GameWindows.parse(doc(dj = null))?.dj)
    }

    @Test fun openIsThePauseRowsCellGreyedInAFightShownJustCloses() {
        assertEquals(GameWindows.Open.Cell(HomePauseModel.ROW, 12), GameWindows.open(GameWindows.DJ, GameWindows.parse(doc()), fight = false))
        assertEquals(GameWindows.Open.Refuse(GameWindows.FIGHT_LINE), GameWindows.open(GameWindows.DJ, GameWindows.parse(doc()), fight = true))
        assertEquals(GameWindows.Open.Shown,
            GameWindows.open(GameWindows.DJ, GameWindows.parse(doc(dj = """{"open":12,"close":13,"shown":true}""")), fight = false))
        assertTrue(GameWindows.open(GameWindows.DJ, GameWindows.parse(doc(dj = null)), fight = false) is GameWindows.Open.Refuse)
        // greyed in a fight on the wheel
        val f = HomePauseModel.Flow(); f.turn(1); f.djHidden = false
        f.winOff = GameWindows.KEYS.mapNotNull { k -> GameWindows.offLine(k, GameWindows.parse(doc()), true)?.let { k to it } }.toMap()
        val s = f.slices().filterNotNull().first { it.key == GameWindows.DJ }
        assertEquals(GameWindows.FIGHT_LINE, s.offLine)
    }

    @Test fun bOnHomeNeverClosesItTheWindowsOwnBDoes() {
        GameWindows.onDoc(doc(dj = """{"open":12,"close":13,"shown":true}"""), 0L)
        GameWindows.markOpened(GameWindows.DJ, 0L)
        assertNull(GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
    }

    @Test fun lbAndLtGoToTheJournalOnlyWhileItHolds() {
        assertEquals(14, GameWindows.djShoulderCol("dj", DirectPadKeys.LB))
        assertEquals(15, GameWindows.djShoulderCol("dj", DirectPadKeys.LT))
        assertEquals(-1, GameWindows.djShoulderCol("dj", DirectPadKeys.RB))
        assertEquals(-1, GameWindows.djShoulderCol("pad:quests", DirectPadKeys.LB))
        assertEquals(-1, GameWindows.djShoulderCol("", DirectPadKeys.LT))
    }

    @Test fun theAddOnsNumbersAreTheApps() {
        val r = radial
        assertTrue(r.contains("""[12] = "djopen", [13] = "djclose", [14] = "djlb", [15] = "djlt""""))
        assertTrue(r.contains("OPEN = 12, CLOSE = 13, LB = 14, LT = 15"))
        assertTrue(r.contains("""ID = "dj""""))
        assertEquals("dj", GameWindows.DJ_HOLDER)
        assertNotNull(Regex("""local PRV = "pr(\d+)"""").find(r))
    }
}
