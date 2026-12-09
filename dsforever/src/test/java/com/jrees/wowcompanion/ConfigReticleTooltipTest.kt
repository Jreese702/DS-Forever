package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * TOOLTIP AT THE RETICLE (issue 566; the user's pick 2026-12-09, "Option, default ON"): GameConfigWtf.ensure writes the game's own
 * GamePadCursorCentering 1 at every start while the setting is on (one line, any spelling replaced), takes it out when off, and never
 * writes GamePadCursorCenteredEmulation (mouse clicks at the centre). Everything else in the file stays as it was.
 */
class ConfigReticleTooltipTest {
    private val row = mapOf("Branch" to "us")
    private fun wtf(root: File) = File(root, "${WowProduct.LAUNCH.flavorDir}/WTF/Config.wtf")
    private fun centering(root: File) = wtf(root).readLines().filter { it.trim().startsWith("SET GamePadCursorCentering ", ignoreCase = true) }
    private fun fresh(): File = Files.createTempDirectory("cfgret").toFile()
    private fun start(root: File, on: Boolean? = null) {
        if (on == null) GameConfigWtf.ensure(root, WowProduct.LAUNCH, row) else GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, reticleTooltip = on)
    }

    @Test fun onByDefaultInANewFile() {
        val root = fresh()
        start(root)
        assertEquals(listOf("SET GamePadCursorCentering \"1\""), centering(root))
        assertFalse(wtf(root).readText().contains("CenteredEmulation", ignoreCase = true))
    }

    @Test fun anExistingFileGetsItOnceAndOffTakesItOut() {
        val root = fresh()
        start(root, false)
        assertTrue("off: no line", centering(root).isEmpty())
        val f = wtf(root)
        f.writeText(f.readText() + "SET someGameKey \"7\"\n")
        start(root, true)
        assertEquals(listOf("SET GamePadCursorCentering \"1\""), centering(root))
        assertTrue("the game's own lines stay", f.readText().contains("SET someGameKey \"7\""))
        val once = f.readText()
        start(root, true)
        assertEquals("a second start changes nothing", once, f.readText())
        start(root, false)
        assertTrue(centering(root).isEmpty())
        assertTrue(f.readText().contains("SET someGameKey \"7\""))
    }

    @Test fun anotherSpellingOrValueIsReplacedNeverDoubled() {
        val root = fresh()
        start(root, false)
        val f = wtf(root)
        f.writeText(f.readText() + "SET gamepadcursorcentering \"0\"\nSET GamePadCursorCentering \"0\"\n")
        start(root, true)
        assertEquals(listOf("SET GamePadCursorCentering \"1\""), centering(root))
    }

    @Test fun thePureStep() {
        val l = listOf("SET a \"1\"", "# note", "SET GAMEPADCURSORCENTERING \"0\"", "SET b \"2\"")
        assertEquals(listOf("SET a \"1\"", "# note", "SET GamePadCursorCentering \"1\"", "SET b \"2\""), GameConfigWtf.withCentering(l, true))
        assertEquals(listOf("SET a \"1\"", "# note", "SET b \"2\""), GameConfigWtf.withCentering(l, false))
        assertEquals(listOf("SET a \"1\"", "SET GamePadCursorCentering \"1\""), GameConfigWtf.withCentering(listOf("SET a \"1\""), true))
        assertEquals(listOf("SET a \"1\""), GameConfigWtf.withCentering(listOf("SET a \"1\""), false))
    }

    @Test fun theLauncherPassesTheSettingAndNoAddOnWritesIt() {
        val screen = listOf("../app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt", "app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt")
            .map { File(it) }.first { it.isFile }.readText()
        assertTrue("reticleTooltip = com.jrees.wowcompanion.Settings.reticleTooltip" in screen)
        val addons = listOf("../companion/app/src/main/assets", "companion/app/src/main/assets").map { File(it) }.first { it.isDirectory }
        val lua = addons.walkTopDown().filter { it.isFile && it.name.endsWith(".lua") }.filter { "GamePadCursorCentering" in it.readText() }.map { it.name }.toList()
        assertEquals("no add-on names the CVar", emptyList<String>(), lua)
    }
}
