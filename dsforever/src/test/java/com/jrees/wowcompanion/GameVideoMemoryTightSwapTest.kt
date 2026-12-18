package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue 687: a 12 GB Thor Pro killed in Thunder Bluff with Android's swap already ~3.5 of 4 GB used before Play. A tight swap at Play
 * (the 8 / 12 GB classes, under 1 GB free) brings the 8 GB class's protections for that launch, in every build: the budget cap and
 * Light 8's DXVK options. A roomy swap, the 16 GB Thor, an unknown swap or the Video memory cap setting off: exactly as before.
 */
class GameVideoMemoryTightSwapTest {
    private val G = GameVideoMemory
    private val thor = "AYN AYN Thor"
    private val duo = "Retroid Retroid Pocket Duo"

    @Test fun theReportsNumbersAreTight() {
        // the report: Thor Pro 11265 MB, swap 3432 .. 3704 of 4096 used at and after Play
        assertTrue(G.tightSwap(11_265L, 4096L, 4096L - 3432L))
        assertTrue(G.tightSwap(11_265L, 4096L, 4096L - 3704L))
        assertTrue("the 8 GB class too", G.tightSwap(7_191L, 4096L, 200L))
    }

    @Test fun roomOrTheSixteenGbOrUnknownIsNotTight() {
        assertFalse("1 GB or more free", G.tightSwap(11_265L, 4096L, 1024L))
        assertFalse("a fresh device", G.tightSwap(11_265L, 4096L, 4000L))
        assertFalse("the 16 GB Thor Max (15255 MB)", G.tightSwap(15_255L, 4096L, 10L))
        assertFalse("no swap at all", G.tightSwap(11_265L, 0L, 0L))
        assertFalse("swap unreadable", G.tightSwap(11_265L, -1L, -1L))
        assertFalse("RAM unknown", G.tightSwap(0L, 4096L, 10L))
    }

    @Test fun theBudgetCapPerClass() {
        assertEquals(3072, G.tightBudgetMb(11_265L, false, thor))
        assertEquals(2560, G.tightBudgetMb(7_191L, false, thor))
        assertEquals(2560, G.tightBudgetMb(7_100L, true, thor))
        assertEquals(1536, G.tightBudgetMb(7_372L, false, duo))
    }

    @Test fun aReleaseBuildGetsTheCapOnlyWhenTight() {
        // issue 56 (12-18): a 12 GB release build has its own 3072 cap now; the 16 GB Max gets one only when tight (a recent kill)
        assertEquals(3072, G.budgetWithSwap(G.budgetCapMb(11_265L, false, thor, false, true), true, true, 11_265L, false, thor))
        val own = G.budgetCapMb(15_255L, false, thor, testBuild = false, on = true)
        assertNull(own)
        assertNull("roomy: as before", G.budgetWithSwap(own, false, true, 15_255L, false, thor))
        assertEquals("tight: the 12 GB class's cap", 3072, G.budgetWithSwap(own, true, true, 15_255L, false, thor))
        assertNull("tight but the setting off: nothing", G.budgetWithSwap(own, true, false, 15_255L, false, thor))
    }

    @Test fun theSmallerOfTwoCapsWins() {
        val own = G.budgetCapMb(7_372L, false, duo, testBuild = true, on = true)
        assertEquals(1536, G.budgetWithSwap(own, true, true, 7_372L, false, duo))
        assertEquals(2560, G.budgetWithSwap(2560, true, true, 11_265L, false, thor))
    }

    @Test fun theLaunchLineSaysWhatHappened() {
        assertEquals("swap at Play: 3432 of 4096 MB used: tight (other apps hold it), the 8 GB protections for this launch (budget cap, Light 8)",
            G.swapLine(4096L, 664L, true, true))
        assertEquals("swap at Play: 100 of 4096 MB used (room)", G.swapLine(4096L, 3996L, false, true))
        assertEquals("swap at Play: 3432 of 4096 MB used: tight, Video memory cap off (nothing changed)", G.swapLine(4096L, 664L, true, false))
        assertEquals("swap at Play: unknown", G.swapLine(-1L, -1L, false, true))
    }

    @Test fun theLaunchWiresTheSwapIntoLight8AndTheBudget() {
        val src = File(listOf("../app", "app").map { File(it) }.first { it.exists() },
            "src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText()
        assertTrue(src.contains("val swapTight = G.tightSwap(total, swapT, swapF)"))
        assertTrue(src.contains("val tight = swapTight || killTight"))
        assertTrue(src.contains("val light8 = runCatching { tier.light8() }.getOrDefault(false) || (tight && on) || G.light8Dxvk12(total, lite, name, on)"))
        assertTrue(src.contains("G.budgetWithSwap(G.budgetCapMb(total, lite, name, test, on), tight, on, total, lite, name)"))
    }
}
