package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue 56, the owner's pick 2026-12-20 "Kill budget for 8/12 GB" ("Lower the video memory budget after a recent kill so the lighter
 * launch actually does something"): after a recent low-memory kill the 8 / 12 GB Thors' budget steps below their own (one kill:
 * 12 GB 2560, 8 GB 2048; two or more: 12 GB 2048, 8 GB 1792), never under the Duo's 1536; the 16 GB Thors keep 3072 after a kill;
 * the cap setting off = nothing; the kill line says the budget really used.
 */
class GameVideoMemoryKillBudgetTest {
    private val G = GameVideoMemory
    private val thor = "AYN AYN Thor"
    private val duo = "Retroid Retroid Pocket Duo"
    private val phone = "samsung SM-S921B"
    private val now = 10_000_000_000L
    private val min = 60_000L
    private val ram8 = 7_191L
    private val ram12 = 11_265L
    private val ram16 = 15_255L

    /** the launch's budget exactly as videoMemoryChoice puts it together (a release build unless [test]) */
    private fun launch(total: Long, kills: Int, on: Boolean = true, name: String = thor, lite: Boolean = false,
                       swapTight: Boolean = false, test: Boolean = false): Int? {
        val killTight = kills > 0 && G.killTight(5 * min, total, name)
        val k = if (killTight) kills else 0
        return G.budgetAfterKills(G.budgetWithSwap(G.budgetCapMb(total, lite, name, test, on), swapTight || killTight, on, total, lite, name),
            k, on, total, lite, name)
    }

    @Test fun theEightGbThorStepsDown() {
        assertEquals("no kill: as before", 2560, launch(ram8, 0))
        assertEquals("one kill", 2048, launch(ram8, 1))
        assertEquals("two kills", 1792, launch(ram8, 2))
        assertEquals("three: no further than the second step", 1792, launch(ram8, 3))
        // the Thor Lite (8 GB by its model)
        assertEquals(2048, launch(7_100L, 1, lite = true))
        assertEquals(1792, launch(7_100L, 2, lite = true))
    }

    @Test fun theTwelveGbThorStepsDown() {
        assertEquals("no kill: as before", 3072, launch(ram12, 0))
        assertEquals("one kill: the 8 GB Thors' budget", 2560, launch(ram12, 1))
        assertEquals("two kills", 2048, launch(ram12, 2))
        assertEquals(2048, launch(ram12, 5))
        // a tight swap alone: as before (the 12 GB class's own 3072)
        assertEquals(3072, launch(ram12, 0, swapTight = true))
        // a tight swap and a kill: the kill's step
        assertEquals(2560, launch(ram12, 1, swapTight = true))
    }

    @Test fun theSixteenGbThorKeepsTheTwelveEighteenRule() {
        assertNull("no kill: no budget, as before", launch(ram16, 0))
        assertEquals(3072, launch(ram16, 1))
        assertEquals(3072, launch(ram16, 2))
    }

    @Test fun theCapOffChangesNothing() {
        for (ram in listOf(ram8, ram12, ram16)) for (k in 0..2) assertNull("$ram x $k", launch(ram, k, on = false))
    }

    @Test fun otherDevicesAsBefore() {
        // the Duo: its own 1536 after a kill (release) and always (test)
        assertNull(launch(7_372L, 0, name = duo))
        assertEquals(1536, launch(7_372L, 1, name = duo))
        assertEquals(1536, launch(7_372L, 2, name = duo))
        assertEquals(1536, launch(7_372L, 2, name = duo, test = true))
        // another phone: the 12-18 rule (the class's tight budget), no steps
        assertNull(launch(ram12, 0, name = phone))
        assertEquals(3072, launch(ram12, 1, name = phone))
        assertEquals(3072, launch(ram12, 2, name = phone))
        assertEquals(2560, launch(ram8, 2, name = phone, test = true))
        // RAM unknown on a Thor: nothing (killTight's rule)
        assertNull(G.killBudgetMb(0L, false, thor, 2))
        assertNull(G.killBudgetMb(ram12, false, thor, 0))
    }

    @Test fun neverUnderTheFloor() {
        for (ram in listOf(ram8, ram12, ram16)) for (k in 1..4) for (lite in listOf(false, true))
            assertTrue("$ram x $k", G.killBudgetMb(ram, lite, thor, k)!! >= G.KILL_BUDGET_FLOOR_MB)
        assertEquals(1536, G.KILL_BUDGET_FLOOR_MB)
    }

    @Test fun killsAreCountedByTheSameRule() {
        val front = GameVideoMemory.Exit(G.REASON_LOW_MEMORY, now - 12 * min, 100, 900_000L)
        assertEquals(0, G.recentLowMemKills(emptyList(), now))
        assertEquals(1, G.recentLowMemKills(listOf(front), now))
        assertEquals(2, G.recentLowMemKills(listOf(front, front.copy(timestamp = now - 2 * min)), now))
        // cached, another reason, out of the window, in the future: not counted
        assertEquals(1, G.recentLowMemKills(listOf(front, front.copy(importance = 400), front.copy(reason = 4),
            front.copy(timestamp = now - G.RECENT_KILL_MS - 1), front.copy(timestamp = now + min)), now))
        assertEquals(2, G.recentLowMemKills(listOf(front, front.copy(timestamp = now - G.RECENT_KILL_MS)), now))
    }

    @Test fun theKillLineSaysTheRealBudget() {
        assertEquals("low-memory kill 4 min ago: tight, for this launch only: video memory budget 2560 MB (3072 MB without the kill), Light 8's DXVK options",
            G.killLine(4 * min, 1, true, true, launch(ram12, 1), launch(ram12, 0)))
        assertEquals("2 low-memory kills in 30 min, the latest 1 min ago: tight, for this launch only: video memory budget 2048 MB (3072 MB without the kills), Light 8's DXVK options",
            G.killLine(min, 2, true, true, launch(ram12, 2), launch(ram12, 0)))
        assertEquals("low-memory kill 4 min ago: tight, for this launch only: video memory budget 2048 MB (2560 MB without the kill), Light 8's DXVK options",
            G.killLine(4 * min, 1, true, true, launch(ram8, 1), launch(ram8, 0)))
        assertEquals("3 low-memory kills in 30 min, the latest 4 min ago: tight, for this launch only: video memory budget 1792 MB (2560 MB without the kills), Light 8's DXVK options",
            G.killLine(4 * min, 3, true, true, launch(ram8, 3), launch(ram8, 0)))
        assertEquals("low-memory kill 4 min ago: tight, for this launch only: video memory budget 3072 MB (none without the kill), Light 8's DXVK options",
            G.killLine(4 * min, 1, true, true, launch(ram16, 1), launch(ram16, 0)))
        assertEquals("2 low-memory kills in 30 min, the latest 4 min ago: Video memory cap off (nothing changed)",
            G.killLine(4 * min, 2, true, false, launch(ram12, 2, on = false), null))
        assertNull(G.killLine(null, 0, false, true, 3072, 3072))
    }

    @Test fun theLaunchWiresTheKillBudget() {
        val src = File(listOf("../app", "app").map { File(it) }.first { it.exists() },
            "src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText()
        val choice = src.substring(src.indexOf("private fun videoMemoryChoice("), src.indexOf("private fun containerConfig("))
        assertTrue(choice.contains("val kills = if (killTight) G.recentLowMemKills(exits, killNow) else 0"))
        assertTrue(choice.contains("val budget = G.budgetAfterKills(G.budgetWithSwap(G.budgetCapMb(total, lite, name, test, on), tight, on, total, lite, name),"))
        // the kill line comes after the budget, so it can say the budget really used
        assertTrue(choice.indexOf("G.killLine(killAge, kills, killTight, on, budget,") > choice.indexOf("val budget = G.budgetAfterKills("))
        assertTrue(choice.contains("val budgetLine = G.budgetLine(budget,"))
    }
}
