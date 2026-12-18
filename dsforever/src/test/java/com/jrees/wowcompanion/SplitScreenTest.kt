package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ISSUE 717 SPLIT SCREEN (the user's picks 12-18: "50/50 at the hinge", "Setting, offered on Folds"), the pure parts: the split's
 * boxes on an unfolded Galaxy Fold (2160 x 1856) and rotated, the rounding, the Look row's rule, the touch's half, the start's
 * decision and its fall-back - and that every other device (the Thor, the Duo, a wide phone) and a Fold with the setting Off get
 * exactly today's answers.
 */
class SplitScreenTest {
    @Before fun clean() { SplitScreen.reset(); SingleScreen.reset() }
    @After fun after() { SplitScreen.reset(); SingleScreen.reset() }

    // ---------------------------------------------------------------- the boxes

    @Test fun theFoldUnfoldedLandscape() {
        val p = SplitScreen.plan(2160, 1856)!!
        assertEquals(928, p.splitY)
        assertEquals(928, p.bottomH)
        // the game: 16:9 in the 2160 x 928 top half, small side bars (the user's "about 1650x928")
        assertArrayEquals(intArrayOf(255, 0, 1905, 928), p.game)
        // the rooms: SingleScreen's 1240:1080 panel, as large as fits the bottom half, centred (the user's "about 86% of Thor size")
        assertArrayEquals(intArrayOf(547, 0, 1612, 928), p.box)
        assertArrayEquals(SingleScreen.panelBox(2160, 928), p.box)
        assertEquals(0.86, (p.box[3] - p.box[1]) / 1080.0, 0.005)
    }

    @Test fun theFoldRotatedIsLaidAsItIs() {
        // a portrait read (the lock not applied yet): the window's own halves, never a landscape box on a portrait window
        val p = SplitScreen.plan(1856, 2160)!!
        assertEquals(1080, p.splitY)
        assertEquals(1080, p.bottomH)
        assertArrayEquals(intArrayOf(0, 18, 1856, 1062), p.game)
        assertArrayEquals(intArrayOf(308, 0, 1548, 1080), p.box)
    }

    @Test fun roundingOnAnOddHeight() {
        val p = SplitScreen.plan(2161, 1857)!!
        assertEquals("the split rounds down", 928, p.splitY)
        assertEquals("the bottom takes the extra line", 929, p.bottomH)
        assertEquals(p.h, p.splitY + p.bottomH)
        // the renderer's rule: the size rounded UP (1649.78 -> 1650), the offset truncated (255.6 -> 255)
        assertArrayEquals(intArrayOf(255, 0, 1905, 928), p.game)
        assertArrayEquals(SingleScreen.panelBox(2161, 929), p.box)
        for (b in listOf(p.game, p.box)) assertTrue("inside its half", b[0] >= 0 && b[1] >= 0 && b[2] <= p.w && b[3] <= p.bottomH.coerceAtLeast(p.splitY))
    }

    @Test fun noPlanForNoSize() {
        assertNull(SplitScreen.plan(0, 1856))
        assertNull(SplitScreen.plan(2160, 0))
        assertNull(SplitScreen.plan(2160, 1))
    }

    @Test fun theGameBoxIsTheXScreensShapeWhateverItsSize() {
        for ((xw, xh) in listOf(1280 to 720, 1600 to 900, 1920 to 1080)) {
            val g = SplitScreen.gameBox(2160, 928, xw, xh)
            assertEquals("$xw x $xh", 1650, g[2] - g[0])
            assertEquals(928, g[3] - g[1])
        }
    }

    // ---------------------------------------------------------------- the touch's half

    @Test fun aTouchInTheBottomHalfIsNeverTheGames() {
        val p = SplitScreen.plan(2160, 1856)!!
        assertTrue(SplitScreen.gameHalf(0f, p))
        assertTrue(SplitScreen.gameHalf(927.9f, p))
        assertFalse("the line itself is the bottom's", SplitScreen.gameHalf(928f, p))
        assertFalse(SplitScreen.gameHalf(1855f, p))
        assertNull(SplitScreen.gameFraction(1080f, 928f, p))
        assertNull(SplitScreen.gameFraction(1080f, 1500f, p))
    }

    @Test fun aTouchInTheTopHalfIsAFractionOfThePicture() {
        val p = SplitScreen.plan(2160, 1856)!!
        assertEquals(0f to 0f, SplitScreen.gameFraction(255f, 0f, p))
        val mid = SplitScreen.gameFraction(1080f, 464f, p)!!
        assertEquals(0.5f, mid.first, 0.001f)
        assertEquals(0.5f, mid.second, 0.001f)
        assertNull("the left side bar", SplitScreen.gameFraction(254f, 464f, p))
        assertNull("the right side bar", SplitScreen.gameFraction(1905f, 464f, p))
    }

    // ---------------------------------------------------------------- the row's rule

    @Test fun theRowShowsOnANearSquareScreenAlone() {
        assertTrue("a Fold, unfolded", SplitScreen.offeredFor(2160, 1856, otherScreen = false))
        assertTrue("rotated", SplitScreen.offeredFor(1856, 2160, otherScreen = false))
        assertFalse("with another screen", SplitScreen.offeredFor(2160, 1856, otherScreen = true))
        assertFalse("the Thor's top screen", SplitScreen.offeredFor(1920, 1080, otherScreen = true))
        assertFalse("the Thor's top screen, its bottom gone a moment", SplitScreen.offeredFor(1920, 1080, otherScreen = false))
        assertFalse("the Duo", SplitScreen.offeredFor(1920, 1080, otherScreen = true))
        assertFalse("a wide phone", SplitScreen.offeredFor(2400, 1080, otherScreen = false))
        assertFalse("the Fold folded (its cover screen)", SplitScreen.offeredFor(2520, 1080, otherScreen = false))
        assertFalse("a 4:3 panel (the Nova)", SplitScreen.offeredFor(1280, 960, otherScreen = false))
        assertFalse("the 1.25 line itself", SplitScreen.offeredFor(1250, 1000, otherScreen = false))
        assertTrue("just under it", SplitScreen.offeredFor(1249, 1000, otherScreen = false))
        assertFalse("no size", SplitScreen.offeredFor(0, 0, otherScreen = false))
    }

    // ---------------------------------------------------------------- the start, the fall-back, the end

    @Test fun offIsTodayEverywhere() {
        for ((w, h, other) in listOf(Triple(2160, 1856, false), Triple(1920, 1080, true), Triple(2400, 1080, false), Triple(1856, 2160, false))) {
            assertNull("$w x $h: nothing to say", SplitScreen.begin(saved = false, fresh = true, d0w = w, d0h = h, otherScreen = other, swap = false, portrait = false))
            assertFalse(SplitScreen.inUse)
            assertNull(SplitScreen.notUsed)
        }
    }

    @Test fun onStartsOnTheFold() {
        var heard = 0
        SplitScreen.onChange { heard++ }
        assertNull(SplitScreen.begin(saved = true, fresh = true, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false))
        assertTrue(SplitScreen.inUse)
        assertEquals(1, heard)
        assertNull(SplitScreen.begin(saved = true, fresh = false, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false))
        assertEquals("no change, no word", 1, heard)
    }

    @Test fun onFallsBackWithOneLineWhereItCanNot() {
        fun why(w: Int, h: Int, other: Boolean = false, swap: Boolean = false, portrait: Boolean = false): String? {
            SplitScreen.reset()
            val line = SplitScreen.begin(true, true, w, h, other, swap, portrait)
            assertFalse(SplitScreen.inUse)
            return line
        }
        assertEquals("Split screen not used: display 0 is not near-square (1920x1080)", why(1920, 1080))
        assertEquals("Split screen not used: ${SplitScreen.OTHER_SCREEN}", why(2160, 1856, other = true))
        assertEquals("Split screen not used: ${SplitScreen.SWAP_ON}", why(2160, 1856, other = true, swap = true))
        assertEquals("Split screen not used: ${SplitScreen.PORTRAIT_GAME}", why(2160, 1856, portrait = true))
        assertEquals("Split screen not used: ${SplitScreen.NO_DISPLAY}", why(0, 0))
        assertEquals("Split screen not used: display 0 is not near-square (2520x1080)", why(2520, 1080))
    }

    @Test fun aSecondScreenOrAFoldEndsIt() {
        SplitScreen.begin(true, true, 2160, 1856, false, false, false)
        var heard = 0
        SplitScreen.onChange { heard++ }
        assertTrue("once", SplitScreen.fallBack(SplitScreen.OTHER_SCREEN))
        assertFalse("not again", SplitScreen.fallBack(SplitScreen.OTHER_SCREEN))
        assertFalse(SplitScreen.inUse)
        assertEquals(1, heard)
        assertEquals(SplitScreen.OTHER_SCREEN, SplitScreen.notUsed)
        // a configuration relaunch of the same game asks again with the choice it started with: the screen decides
        SplitScreen.begin(false, fresh = false, d0w = 2160, d0h = 1856, otherScreen = true, swap = false, portrait = false)
        assertFalse(SplitScreen.inUse)
    }

    /** the owner's decision (12-18 review): a fall-back is not for the rest of the run - the next relaunch that qualifies resumes it */
    @Test fun foldFallBackThenUnfoldRelaunchResumes() {
        var heard = 0
        SplitScreen.onChange { heard++ }
        assertNull(SplitScreen.begin(saved = true, fresh = true, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false))
        assertTrue(SplitScreen.inUse)
        // folded: DsForeverScreen.splitLook sees the cover screen
        val folded = "${SplitScreen.NOT_NEAR_SQUARE} (2520x1080)"
        assertTrue(SplitScreen.fallBack(folded))
        assertFalse(SplitScreen.inUse)
        assertEquals(1, SplitScreen.fallBacks)
        // the activity is made again while folded: refused, the start's choice kept
        assertEquals("Split screen not used: $folded",
            SplitScreen.begin(saved = true, fresh = false, d0w = 2520, d0h = 1080, otherScreen = false, swap = false, portrait = false))
        assertFalse(SplitScreen.inUse)
        assertEquals(true, SplitScreen.latched)
        SplitScreen.offered = false
        assertEquals("Split screen: saved on, in use no, row hidden; not used: $folded; fell back 1 x this game, the last: $folded",
            SplitScreen.line(true))
        // unfolded again: the next relaunch resumes the split
        assertNull(SplitScreen.begin(saved = true, fresh = false, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false))
        assertTrue("in use again", SplitScreen.inUse)
        assertNull(SplitScreen.notUsed)
        SplitScreen.offered = true
        assertEquals("Split screen: saved on, in use yes, row offered; fell back 1 x this game, the last: $folded (resumed)", SplitScreen.line(true))
        assertEquals("start, fall-back, resume", 3, heard)
        // a second fall-back counts on; a fresh start (the next game) clears the count
        assertTrue(SplitScreen.fallBack(SplitScreen.OTHER_SCREEN))
        assertEquals(2, SplitScreen.fallBacks)
        assertEquals(SplitScreen.OTHER_SCREEN, SplitScreen.lastFallBack)
        SplitScreen.end()
        SplitScreen.begin(saved = true, fresh = true, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false)
        assertEquals(0, SplitScreen.fallBacks)
        assertEquals("Split screen: saved on, in use yes, row offered", SplitScreen.line(true))
    }

    @Test fun aSettingOffRelaunchNeverResumes() {
        SplitScreen.begin(saved = false, fresh = true, d0w = 2520, d0h = 1080, otherScreen = false, swap = false, portrait = false)
        SplitScreen.begin(saved = true, fresh = false, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false)
        assertFalse("started Off: an unfold relaunch keeps it Off", SplitScreen.inUse)
    }

    /** the halves are laid only with single screen mode on by the device (the bottom half's window): never the game over an empty half */
    @Test fun theHalvesNeedTheBottomWindow() {
        SplitScreen.begin(true, true, 2160, 1856, false, false, false)
        assertTrue(SplitScreen.inUse)
        assertFalse("single screen mode not on yet (its start's grace): the game whole", SplitScreen.halves())
        SingleScreen.set(true, SingleScreen.Why.USER, 1L)
        assertFalse("the button's mode is never the split's", SplitScreen.halves())
        SingleScreen.set(true, SingleScreen.Why.DEVICE, 2L)
        assertTrue(SplitScreen.halves())
        SplitScreen.fallBack(SplitScreen.SINGLE_OFF)
        assertFalse(SplitScreen.halves())
        // every other device / the setting Off: never
        SplitScreen.reset()
        SplitScreen.begin(false, true, 2160, 1856, false, false, false)
        assertFalse(SplitScreen.halves())
        SplitScreen.begin(true, true, 1920, 1080, false, false, false)
        assertFalse(SplitScreen.halves())
    }

    @Test fun theGameScreenGoneEndsItUnlessARelaunch() {
        SplitScreen.begin(true, true, 2160, 1856, false, false, false)
        SplitScreen.gameScreenGone(relaunch = true)
        assertTrue("a configuration relaunch: the same game goes on", SplitScreen.inUse)
        SplitScreen.gameScreenGone(relaunch = false)
        assertFalse(SplitScreen.inUse)
        assertNull(SplitScreen.latched)
        SplitScreen.gameScreenGone(relaunch = false)
        assertFalse("a second call is nothing", SplitScreen.inUse)
    }

    @Test fun aRelaunchKeepsTheChoiceTheGameStartedWith() {
        SplitScreen.begin(saved = false, fresh = true, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false)
        assertFalse(SplitScreen.inUse)
        // the player turned it On mid-game; the activity is made again (a fold / unfold): still Off until the next start
        SplitScreen.begin(saved = true, fresh = false, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false)
        assertFalse(SplitScreen.inUse)
        assertTrue("the row says so", SplitScreen.pending(saved = true, gameRunning = true))
        SplitScreen.end()
        assertFalse("no game: nothing pending", SplitScreen.pending(saved = true, gameRunning = false))
        assertFalse(SplitScreen.pending(saved = true, gameRunning = true))
        SplitScreen.begin(saved = true, fresh = true, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false)
        assertTrue("the next start", SplitScreen.inUse)
        assertFalse(SplitScreen.pending(saved = true, gameRunning = true))
        SplitScreen.end()
        assertFalse(SplitScreen.inUse)
        assertNull(SplitScreen.latched)
    }

    // ---------------------------------------------------------------- the window held steady

    @Test fun notSplitEverySizeChangeIsARebuildAsBefore() {
        val made = intArrayOf(2160, 1856)
        assertTrue(SplitScreen.sizeStale(made, intArrayOf(1856, 2160), split = false))
        assertTrue(SplitScreen.sizeStale(intArrayOf(1920, 1080), intArrayOf(1240, 1080), split = false))
        assertFalse(SplitScreen.sizeStale(made, intArrayOf(2160, 1856), split = false))
        assertFalse(SplitScreen.sizeStale(intArrayOf(1920, 1080), intArrayOf(1920, 1080), split = false))
    }

    @Test fun splitAPortraitFlipIsNoRebuild() {
        val made = intArrayOf(2160, 1856)
        // issue 682's Z Fold 6: 2160x1856 <-> 1856x2160 every 1-3 s
        repeat(10) {
            assertFalse(SplitScreen.sizeStale(made, intArrayOf(1856, 2160), split = true))
            assertFalse(SplitScreen.sizeStale(made, intArrayOf(2160, 1856), split = true))
        }
        assertTrue("a real landscape change (folded: the cover screen)", SplitScreen.sizeStale(made, intArrayOf(2520, 1080), split = true))
        assertTrue("made portrait, now landscape (the lock came)", SplitScreen.sizeStale(intArrayOf(1856, 2160), made, split = true))
    }

    @Test fun theReportLine() {
        assertEquals("Split screen: saved off, in use no, row hidden", SplitScreen.line(false))
        SplitScreen.offered = true
        SplitScreen.begin(true, true, 1920, 1080, false, false, false)
        assertEquals("Split screen: saved on, in use no, row offered; not used: display 0 is not near-square (1920x1080)", SplitScreen.line(true))
    }

    @Test fun theCopyIsInTheLanguages() {
        for (lang in listOf("es", "fr")) {
            val f = listOf("companion/app/src/main/assets/companion/i18n/$lang.json", "../companion/app/src/main/assets/companion/i18n/$lang.json")
                .map { java.io.File(it) }.firstOrNull { it.isFile }
            assertNotNull(f)
            val text = f!!.readText()
            for (s in listOf(SplitScreen.ROW_ID, SplitScreen.NEXT_START, "Off", "On")) assertTrue("$lang: $s", text.contains("\n\"$s\": \""))
        }
    }
}
