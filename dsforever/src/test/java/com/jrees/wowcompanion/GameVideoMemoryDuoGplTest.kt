package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * fix/duo-dxvk-gpl (2026-12-03; the owner after the Retroid Pocket Duo's Ironforge kill: "we really need to build a fix for that. its
 * a critical stopper" and "in game settings are probably not going to be a long term fix. you need to get creative and pioneer this"):
 * the Duo, test builds, the Video memory cap setting on, gets DXVK's graphics pipeline library off and the state cache kept, appended
 * to its ONE DXVK_CONFIG. The Duo's release build and the 8 / 12 / 16 GB Thors: exactly as before.
 */
class GameVideoMemoryDuoGplTest {
    private val G = GameVideoMemory
    private val duo = "Retroid Retroid Pocket Duo"
    private val thor = "AYN AYN Thor"
    private val opts = ";dxvk.enableGraphicsPipelineLibrary=False;dxvk.enableStateCache=True"

    @Test fun theDuoTestBuildGetsTheOptions() {
        assertTrue(G.duoDxvk(duo, testBuild = true, on = true))
        assertEquals("DXVK 2.4.1's names, no spaces", "dxvk.enableGraphicsPipelineLibrary=False;dxvk.enableStateCache=True", G.DUO_DXVK)
        val env = G.env(G.capMb(7_372L), on = true, light8 = true, duo = true)
        assertEquals("DXVK_CONFIG=dxgi.maxDeviceMemory=2048;dxgi.maxSharedMemory=2048;" +
            "dxvk.trackPipelineLifetime=true;dxvk.numCompilerThreads=4$opts", env)
        assertEquals("exactly one DXVK_CONFIG", 1, Regex("DXVK_CONFIG=").findAll(env).count())
        assertFalse("no space inside (the container's env string splits on them)", env.contains(' '))
        assertTrue("every option is key=value joined by ';'", env.removePrefix("DXVK_CONFIG=").split(';').all { Regex("[a-zA-Z0-9.]+=[A-Za-z0-9]+").matches(it) })
        // with the budget cap's Wrapper variables after it: still one DXVK_CONFIG in the whole container string
        val all = G.joinEnv(env, G.budgetEnv(G.budgetCapMb(7_372L, false, duo, true, true)))
        assertEquals(1, Regex("DXVK_CONFIG=").findAll(all).count())
        assertEquals("$env WRAPPER_VMEM_MAX_SIZE=1536 WRAPPER_EXTENSION_BLACKLIST=VK_EXT_memory_budget", all)
        // the once-per-launch line (mem.log + mem.txt)
        assertEquals("light8 on, dxcfg dxgi.maxDeviceMemory=2048;dxgi.maxSharedMemory=2048;dxvk.trackPipelineLifetime=true;" +
            "dxvk.numCompilerThreads=4$opts", G.dxcfgLine(env))
        // Light 8 forced off on the Duo: the cap and the Duo's options, still one variable, said as "light8 off"
        val noL8 = G.env(2048, on = true, light8 = false, duo = true)
        assertEquals("DXVK_CONFIG=dxgi.maxDeviceMemory=2048;dxgi.maxSharedMemory=2048$opts", noL8)
        assertEquals("light8 off, dxcfg dxgi.maxDeviceMemory=2048;dxgi.maxSharedMemory=2048$opts", G.dxcfgLine(noL8, light8 = false))
        // RAM unread on the Duo (no DXGI cap): Light 8's and the Duo's options only
        assertEquals("DXVK_CONFIG=dxvk.trackPipelineLifetime=true;dxvk.numCompilerThreads=4$opts", G.env(null, on = true, light8 = true, duo = true))
    }

    @Test fun theDuoReleaseBuildAndTheThorsAreUnchanged() {
        assertFalse("Duo, release build", G.duoDxvk(duo, testBuild = false, on = true))
        assertFalse("Duo, the cap setting off", G.duoDxvk(duo, testBuild = true, on = false))
        assertFalse("8 GB Thor, test build", G.duoDxvk(thor, testBuild = true, on = true))
        assertFalse("unknown name", G.duoDxvk(null, testBuild = true, on = true))
        for (mb in listOf(7_100L, 7_191L, 7_372L, 11_265L, 15_255L)) {
            val cap = G.capMb(mb)
            for (on in listOf(true, false)) for (l8 in listOf(true, false)) {
                val env = G.env(cap, on, l8, duo = false)
                assertEquals("$mb $on $l8", G.env(cap, on, l8), env)
                assertFalse(env.contains("enableGraphicsPipelineLibrary")); assertFalse(env.contains("enableStateCache"))
            }
        }
        assertEquals("the 8 GB Thors' line as before", "light8 on, dxcfg dxgi.maxDeviceMemory=2048;dxgi.maxSharedMemory=2048;" +
            "dxvk.trackPipelineLifetime=true;dxvk.numCompilerThreads=4", G.dxcfgLine(G.env(2048, true, true, false)))
    }

    @Test fun theLaunchBuildsItOnceInTheSameDxvkConfig() {
        val wow = listOf("../app/src/main/java/app/gamenative/ui/screen/wow", "app/src/main/java/app/gamenative/ui/screen/wow")
            .map { File(it) }.first { it.isDirectory }
        val screen = File(wow, "WoWForeverScreen.kt").readText()
        val choice = screen.substring(screen.indexOf("private fun videoMemoryChoice("), screen.indexOf("private fun containerConfig("))
        assertTrue(choice.contains("val duoDxvk = G.duoDxvk(name, test, on)"))
        assertTrue(choice.contains("val env = G.env(cap, on, light8, duoDxvk)"))
        assertTrue("the test flag is read before the env is built", choice.indexOf("ThirdPartyAddons.testBuild()") < choice.indexOf("G.duoDxvk("))
        assertEquals("one dxcfg line per launch", 1, Regex.fromLiteral("G.dxcfgLine(").findAll(choice).count())
        assertEquals("no second DXVK_CONFIG anywhere in the screen", 0, Regex("\"DXVK_CONFIG").findAll(screen).count())
    }
}
