package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * fix/duo-vmem-budget (the user's pick 2026-12-02 "Cap the driver's report"): the 8 GB class (the Retroid Pocket Duo, the 8 GB Thors),
 * test builds only, gets the Wrapper's 2560 MB heap report with VK_EXT_memory_budget hidden, so DXVK's QueryVideoMemoryInfo budget is
 * 2.5 GB. Issue 56 (the owner's pick 2026-12-18 "GPU budget cap in releases"): every build now, 2560 MB on the 8 GB Thors and
 * 3072 MB on the 12 GB class; the Duo's 1536 stays test-only, the 16 GB Thors and an unknown RAM: none.
 */
class GameVideoMemoryBudgetTest {
    private val G = GameVideoMemory
    private val duo = "Retroid Retroid Pocket Duo"
    private val thor = "AYN AYN Thor"

    @Test fun theEightGbClassInATestBuildGetsTheCap() {
        assertEquals("the Duo, 7.2 GB: its own smaller budget (2026-12-03)", 1536, G.budgetCapMb(7_372L, false, duo, testBuild = true, on = true))
        assertEquals("the 8 GB Thor Base", 2560, G.budgetCapMb(7_191L, false, thor, testBuild = true, on = true))
        assertEquals("the Thor Lite", 2560, G.budgetCapMb(7_100L, true, thor, testBuild = true, on = true))
        assertEquals("the Duo by name even with its RAM unread", 1536, G.budgetCapMb(0L, false, duo, testBuild = true, on = true))
        assertEquals(2560, G.BUDGET_CAP_MB)
        assertEquals(1536, G.BUDGET_CAP_DUO_MB)
    }

    @Test fun releaseBuildsCapTheEightAndTwelveGbThors() {
        // issue 56, the owner's pick 2026-12-18: 3072 on 12 GB units, 2560 on 8 GB Thors, in release builds too
        assertEquals("release build, 8 GB Thor", 2560, G.budgetCapMb(7_191L, false, thor, testBuild = false, on = true))
        assertEquals("release build, the Thor Lite", 2560, G.budgetCapMb(7_100L, true, thor, testBuild = false, on = true))
        assertEquals("release build, 12 GB Pro", 3072, G.budgetCapMb(11_265L, false, thor, testBuild = false, on = true))
        assertEquals("test build, 12 GB Pro (at least as the release)", 3072, G.budgetCapMb(11_265L, false, thor, testBuild = true, on = true))
        assertNull("release build, 12 GB Pro, the setting off", G.budgetCapMb(11_265L, false, thor, testBuild = false, on = false))
        assertEquals("12 GB class", G.budgetClass(11_265L, false, thor, false, true))
        assertEquals("8 GB class", G.budgetClass(7_191L, false, thor, false, true))
        assertEquals("the Duo, test build", G.budgetClass(7_372L, false, duo, true, true))
        assertNull(G.budgetClass(15_255L, false, thor, false, true))
        assertTrue(G.twelveGbClass(11_265L, false, thor)); assertFalse(G.twelveGbClass(7_191L, false, thor))
        assertFalse("the Lite is never 12 GB", G.twelveGbClass(11_265L, true, thor)); assertFalse(G.twelveGbClass(15_255L, false, thor))
        assertFalse(G.twelveGbClass(0L, false, thor))
    }

    @Test fun theDuoReleaseAndTheSixteenGbAreUnchanged() {
        assertNull("release build, the Duo", G.budgetCapMb(7_372L, false, duo, testBuild = false, on = true))
        assertNull("16 GB Max", G.budgetCapMb(15_255L, false, thor, testBuild = true, on = true))
        assertNull("16 GB Max, release", G.budgetCapMb(15_255L, false, thor, testBuild = false, on = true))
        assertNull("unknown RAM, not a Duo", G.budgetCapMb(0L, false, thor, testBuild = true, on = true))
        assertNull("the player's Video memory cap off", G.budgetCapMb(7_191L, false, thor, testBuild = true, on = false))
        assertEquals("no cap: no variables", "", G.budgetEnv(null))
    }

    @Test fun releaseBuildsCapOnlyTheThors() {
        // review 12-18: the pick was "2560 MB on 8 GB Thors" / 3072 on the 12 GB units (Thor Pros); another 8 / 12 GB phone's
        // release build gets no budget cap, as before; its test build keeps the 8 GB class rule of 12-02
        val phone = "samsung SM-A546B"
        assertNull("8 GB phone, release", G.budgetCapMb(7_191L, false, phone, testBuild = false, on = true))
        assertEquals("8 GB phone, test build (as before)", 2560, G.budgetCapMb(7_191L, false, phone, testBuild = true, on = true))
        assertNull("12 GB phone, release", G.budgetCapMb(11_265L, false, phone, testBuild = false, on = true))
        assertNull("12 GB phone, test build (none before either)", G.budgetCapMb(11_265L, false, phone, testBuild = true, on = true))
        assertNull(G.budgetClass(7_191L, false, phone, false, true))
        assertEquals("8 GB class", G.budgetClass(7_191L, false, phone, true, true))
        assertNull("no device name", G.budgetCapMb(7_191L, false, null, testBuild = false, on = true))
        assertTrue(G.isThor("AYN AYN Thor")); assertTrue(G.isThor("ayn Odin2")); assertTrue(G.isThor(" AYN Thor Lite"))
        assertFalse(G.isThor("AYNX Thor")); assertFalse(G.isThor("samsung AYN")); assertFalse(G.isThor(null)); assertFalse(G.isThor(""))
    }

    @Test fun theDuoByName() {
        assertTrue(G.isDuo("Retroid Retroid Pocket Duo")); assertTrue(G.isDuo("RETROID POCKET DUO"))
        assertFalse(G.isDuo("Retroid Retroid Pocket 5")); assertFalse(G.isDuo(null)); assertFalse(G.isDuo("AYN AYN Thor"))
    }

    @Test fun theEnvStringIsTwoWrapperVariables() {
        val env = G.budgetEnv(2560)
        assertEquals("WRAPPER_VMEM_MAX_SIZE=2560 WRAPPER_EXTENSION_BLACKLIST=VK_EXT_memory_budget", env)
        // the container's env string splits on spaces: two KEY=VALUE parts, no space inside a value
        val parts = env.split(' ').associate { it.substringBefore('=') to it.substringAfter('=') }
        assertEquals(mapOf("WRAPPER_VMEM_MAX_SIZE" to "2560", "WRAPPER_EXTENSION_BLACKLIST" to "VK_EXT_memory_budget"), parts)
        // the Wrapper's blacklist matches with strstr(token, extensionName): only VK_EXT_memory_budget itself is inside the token
        assertFalse("VK_EXT_memory_budget".contains("VK_EXT_memory_priority"))
        // joined after the DXVK_CONFIG part (the DXGI cap kept)
        val dx = G.env(2048, on = true, light8 = true)
        assertEquals("$dx $env", G.joinEnv(dx, env))
        assertEquals(env, G.joinEnv("", env)); assertEquals(dx, G.joinEnv(dx, "")); assertEquals("", G.joinEnv("", ""))
    }

    @Test fun theLaunchLinesSayWhatWasSet() {
        assertEquals("video memory budget cap 2560 MB (WRAPPER_VMEM_MAX_SIZE=2560, VK_EXT_memory_budget hidden; 7372 MB RAM, $duo)",
            G.budgetLine(2560, 7_372L, duo, true))
        assertEquals("video memory budget cap none (release build)", G.budgetLine(null, 7_372L, duo, false))
        assertEquals("video memory budget cap none (15255 MB RAM, $thor)", G.budgetLine(null, 15_255L, thor, false))
        assertEquals("video memory budget cap 3072 MB (WRAPPER_VMEM_MAX_SIZE=3072, VK_EXT_memory_budget hidden; 11265 MB RAM, $thor; " +
            "12 GB class, recent low-memory kill)", G.budgetLine(3072, 11_265L, thor, false, G.budgetWhy("12 GB class", false, true)))
        assertEquals("tight swap", G.budgetWhy(null, true, false)); assertEquals("", G.budgetWhy(null, false, false))
        assertEquals("video memory budget cap none (15255 MB RAM, $thor)", G.budgetLine(null, 15_255L, thor, true))
        assertEquals("vcap 2048, vbud 2560", G.short(2048, true, 2560))
        assertEquals("vcap 3072", G.short(3072, true, null))
    }

    @Test fun theLaunchSetsItOncePerLaunchBesideTheDxgiCap() {
        val wow = listOf("../app/src/main/java/app/gamenative/ui/screen/wow", "app/src/main/java/app/gamenative/ui/screen/wow")
            .map { File(it) }.first { it.isDirectory }
        val screen = File(wow, "WoWForeverScreen.kt").readText()
        val choice = screen.substring(screen.indexOf("private fun videoMemoryChoice("), screen.indexOf("private fun containerConfig("))
        assertTrue(choice.contains("ThirdPartyAddons.testBuild()"))
        assertTrue(choice.contains("MemWatch.note(\"launch: \$budgetLine\")"))
        assertTrue(choice.contains("Timber.i(\"Container graphics: %s\", budgetLine)"))
        assertTrue(choice.contains("G.joinEnv(env, G.budgetEnv(budget))"))
        // the container's own env (applied after XServerScreen's driver env, so it wins over the empty blacklist written there)
        val cfg = screen.substring(screen.indexOf("private fun containerConfig("), screen.indexOf("private fun installBundledComponents("))
        assertTrue(cfg.contains("(if (gfx.env.isNotEmpty()) \" \" + gfx.env else \"\")"))
        assertFalse("never the graphicsDriverConfig route", cfg.contains("maxDeviceMemory"))
    }
}
