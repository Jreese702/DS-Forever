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
 * 2.5 GB. The 12 / 16 GB Thors and release builds: unchanged.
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

    @Test fun releaseBuildsAndBiggerDevicesAreUnchanged() {
        assertNull("release build", G.budgetCapMb(7_372L, false, duo, testBuild = false, on = true))
        assertNull("release build, 8 GB Thor", G.budgetCapMb(7_191L, false, thor, testBuild = false, on = true))
        assertNull("12 GB Pro", G.budgetCapMb(11_265L, false, thor, testBuild = true, on = true))
        assertNull("16 GB Max", G.budgetCapMb(15_255L, false, thor, testBuild = true, on = true))
        assertNull("unknown RAM, not a Duo", G.budgetCapMb(0L, false, thor, testBuild = true, on = true))
        assertNull("the player's Video memory cap off", G.budgetCapMb(7_191L, false, thor, testBuild = true, on = false))
        assertEquals("no cap: no variables", "", G.budgetEnv(null))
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
