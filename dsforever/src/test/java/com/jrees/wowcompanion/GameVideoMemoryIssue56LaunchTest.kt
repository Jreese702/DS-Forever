package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue 56, the owner's picks 2026-12-18: "12 GB: Light 8 DXVK options" (the 12 GB class gets the two DXVK options, every build, the
 * cap setting on) and "After a memory kill: lighter next launch" (a low-memory exit in the last 30 min makes the launch tight: budget
 * cap + Light 8's options on every RAM class, the 16 GB too, that launch only, one mem.log line). Every choice shows in WCMEM.
 */
class GameVideoMemoryIssue56LaunchTest {
    private val G = GameVideoMemory
    private val thor = "AYN AYN Thor"
    private val duo = "Retroid Retroid Pocket Duo"
    private val now = 10_000_000_000L
    private val min = 60_000L

    @Test fun theTwelveGbClassGetsLight8sDxvkOptions() {
        assertTrue(G.light8Dxvk12(11_265L, false, thor, on = true))
        assertFalse("the setting off", G.light8Dxvk12(11_265L, false, thor, on = false))
        assertFalse("16 GB: as before", G.light8Dxvk12(15_255L, false, thor, on = true))
        assertFalse("8 GB: already Light 8 by DeviceTier", G.light8Dxvk12(7_191L, false, thor, on = true))
        assertFalse("RAM unknown", G.light8Dxvk12(0L, false, thor, on = true))
        // review 12-18: the 12 GB Thors only; another 12 GB phone as before
        assertFalse("a 12 GB phone, not a Thor", G.light8Dxvk12(11_265L, false, "samsung SM-S921B", on = true))
        assertEquals("DXVK_CONFIG=dxgi.maxDeviceMemory=3072;dxgi.maxSharedMemory=3072;dxvk.trackPipelineLifetime=true;dxvk.numCompilerThreads=4",
            G.env(G.capMb(11_265L), on = true, light8 = G.light8Dxvk12(11_265L, false, thor, true), duo = false))
    }

    @Test fun aRecentLowMemoryKillIsFound() {
        val front = GameVideoMemory.Exit(G.REASON_LOW_MEMORY, now - 12 * min, 100, 900_000L)
        assertEquals(12 * min, G.recentLowMemKill(listOf(front), now))
        // the latest of two
        assertEquals(3 * min, G.recentLowMemKill(listOf(front, front.copy(timestamp = now - 3 * min)), now))
        // exactly at the window's edge counts, past it does not
        assertEquals(G.RECENT_KILL_MS, G.recentLowMemKill(listOf(front.copy(timestamp = now - G.RECENT_KILL_MS)), now))
        assertNull(G.recentLowMemKill(listOf(front.copy(timestamp = now - G.RECENT_KILL_MS - 1)), now))
        // a cached, tiny background clean-up is no game kill (LastRun.offer's rule)
        assertNull(G.recentLowMemKill(listOf(front.copy(importance = 400, pssKb = 10_000L)), now))
        // big but cached (review 12-18): no game kill either - a normal session ended, then Android tidied the background
        assertNull(G.recentLowMemKill(listOf(front.copy(importance = 400, pssKb = 400_000L)), now))
        assertNull(G.recentLowMemKill(listOf(front.copy(importance = 1000)), now))
        // in a service (the game running behind DS Forever's own service): counted, whatever its size
        assertEquals(12 * min, G.recentLowMemKill(listOf(front.copy(importance = 125)), now))
        assertEquals(12 * min, G.recentLowMemKill(listOf(front.copy(importance = 300, pssKb = 10_000L)), now))
        // the latest COUNTED one: a newer cached exit does not hide an older game kill
        assertEquals(12 * min, G.recentLowMemKill(listOf(front, front.copy(timestamp = now - min, importance = 400)), now))
        // other reasons (a crash 4, a signal 2, user request 10) never
        for (r in listOf(2, 4, 5, 10)) assertNull("$r", G.recentLowMemKill(listOf(front.copy(reason = r)), now))
        // a timestamp in the future (clock change) is ignored
        assertNull(G.recentLowMemKill(listOf(front.copy(timestamp = now + min)), now))
        assertNull(G.recentLowMemKill(emptyList(), now))
    }

    @Test fun aKillMakesTheLaunchTightOnEveryClass() {
        assertTrue(G.killTight(5 * min, 15_255L, thor))
        assertTrue(G.killTight(5 * min, 11_265L, thor))
        assertTrue(G.killTight(0L, 7_191L, thor))
        assertTrue("the Duo by name", G.killTight(5 * min, 0L, duo))
        assertFalse("RAM unknown", G.killTight(5 * min, 0L, thor))
        assertFalse("no kill", G.killTight(null, 15_255L, thor))
        // the 16 GB Max after a kill: the 12 GB class's budget (no cap of its own)
        assertEquals(3072, G.budgetWithSwap(G.budgetCapMb(15_255L, false, thor, false, true), true, true, 15_255L, false, thor))
        // the Duo's release build after a kill: its own budget
        assertEquals(1536, G.budgetWithSwap(G.budgetCapMb(7_372L, false, duo, false, true), true, true, 7_372L, false, duo))
    }

    @Test fun theKillLineSaysWhatHappened() {
        // 12-20 ("Kill budget for 8/12 GB"): the line says the budget really used (GameVideoMemoryKillBudgetTest has the rest)
        assertEquals("low-memory kill 12 min ago: tight, for this launch only: video memory budget 2560 MB (3072 MB without the kill), Light 8's DXVK options",
            G.killLine(12 * min + 59_000L, 1, true, true, 2560, 3072))
        assertEquals("low-memory kill 3 min ago: Video memory cap off (nothing changed)", G.killLine(3 * min, 1, true, false, null, null))
        assertEquals("low-memory kill 3 min ago: RAM unknown (nothing changed)", G.killLine(3 * min, 1, false, true, 3072, 3072))
        assertNull(G.killLine(null, 0, false, true, 3072, 3072))
    }

    @Test fun theWcmemPartCarriesEveryChoice() {
        assertEquals("vcap 3072, vbud 3072, dx8", G.short(3072, true, 3072, light8 = true, tightSwap = false, recentKill = false))
        assertEquals("vcap 4096, vbud 3072, dx8, kill", G.short(4096, true, 3072, light8 = true, tightSwap = false, recentKill = true))
        assertEquals("vcap 3072, vbud 3072, dx8, swap, kill", G.short(3072, true, 3072, light8 = true, tightSwap = true, recentKill = true))
        assertEquals("vcap 4096", G.short(4096, true, null, light8 = false, tightSwap = false, recentKill = false))
        assertEquals("the setting off: nothing changed, none said", "vcap off",
            G.short(4096, false, null, light8 = false, tightSwap = true, recentKill = true))
        // as before for an 8 GB Thor, plus its Light 8 mark
        assertEquals("vcap 2048, vbud 2560, dx8", G.short(2048, true, 2560, light8 = true, tightSwap = false, recentKill = false))
    }

    @Test fun theLaunchWiresItAll() {
        val src = File(listOf("../app", "app").map { File(it) }.first { it.exists() },
            "src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText()
        val choice = src.substring(src.indexOf("private fun videoMemoryChoice("), src.indexOf("private fun containerConfig("))
        assertTrue(choice.contains("am.getHistoricalProcessExitReasons(context.packageName, 0, 10)"))
        assertTrue(choice.contains("val killTight = G.killTight(killAge, total, name)"))
        assertTrue(choice.contains("com.jrees.wowcompanion.MemWatch.note(\"launch: \$k\")"))
        assertTrue(choice.contains("com.jrees.wowcompanion.MemWatch.launchGfx = G.short(cap, on, budget, light8, swapTight, killTight)"))
        assertTrue(choice.contains("G.budgetWhy(G.budgetClass(total, lite, name, test, on), swapTight && on, killTight && on)"))
        // the companion's own Light 8 (caches, holds, trims) is untouched: only the launch's DXVK options
        assertFalse(choice.contains("light8Override"))
    }
}
