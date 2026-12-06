package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * RESAMPLE QUALITY FIDELITYFX FROM USE RECOMMENDED SETTINGS (feat/recommended-settings; the user 2026-12-06: "fidelity fx seems good",
 * then the pick "Add the write path"): Config.wtf gets ResampleQuality 3 at the next start (GameConfigWtf.ensure, the game closed) as the
 * player's own pick (the record says ours, so a later change in the game stays the player's), and the Undo's restore gives back exactly
 * what the file held: the value, or no line with the record as it was. A value the player picked in the game since stays theirs.
 */
class ConfigResampleTest {
    private val row = mapOf("Branch" to "us")
    private fun wtfDir(root: File) = File(root, "${WowProduct.LAUNCH.flavorDir}/WTF")
    private fun lines(root: File) = File(wtfDir(root), "Config.wtf").readLines()
    private fun value(root: File): String? = lines(root).filter { it.startsWith("SET ResampleQuality ", ignoreCase = true) }
        .also { assertTrue("one line at most: $it", it.size <= 1) }.firstOrNull()?.substringAfter(" ")?.substringAfter(" ")
    private fun rec(root: File): Map<String, String?> = GameConfigWtf.savedOf(File(wtfDir(root), GameConfigWtf.CONFIG_OURS).readText())
    private fun saved(root: File) = File(wtfDir(root), GameConfigWtf.RESAMPLE_SAVED)
    private fun fresh(): File = Files.createTempDirectory("cfgfsr").toFile()
    private fun start(root: File, ask: GameConfigWtf.Resample? = null) { GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, resample = ask) }
    /** the game's own save at its exit: the line set to [v], or dropped (null) */
    private fun game(root: File, v: String?) {
        val f = File(wtfDir(root), "Config.wtf")
        val out = f.readLines().filterNot { it.startsWith("SET ResampleQuality ", ignoreCase = true) } + listOfNotNull(v?.let { "SET ResampleQuality \"$it\"" })
        f.writeText(out.joinToString("\n") + "\n")
    }

    @Test fun fidelityFxWrittenThenUndoneExactly() {
        val root = fresh()
        start(root)                                                       // DS Forever's default: Point
        assertEquals("\"0\"", value(root))
        val before = lines(root); val recBefore = rec(root)
        start(root, GameConfigWtf.Resample.FSR)
        assertEquals("\"3\"", value(root))
        assertEquals("ours: a later change in the game is the player's", "\"3\"", rec(root)["ResampleQuality"])
        assertTrue(saved(root).exists())
        start(root); start(root)
        assertEquals("never put back to Point by the starts after", "\"3\"", value(root))
        start(root, GameConfigWtf.Resample.RESTORE)
        assertEquals("exactly as before", before, lines(root))
        assertEquals(recBefore, rec(root))
        assertFalse(saved(root).exists())
        start(root)
        assertEquals(before, lines(root))
    }

    @Test fun theGameDroppingTheLineAtItsDefaultIsStillFidelityFx() {
        val root = fresh()
        start(root)
        start(root, GameConfigWtf.Resample.FSR)
        game(root, null)                                                  // FidelityFX is the game's default: it saves no line
        start(root)
        assertNull("no Point added back", value(root))
        start(root, GameConfigWtf.Resample.RESTORE)
        assertEquals("the Undo still gives Point back", "\"0\"", value(root))
        assertEquals("\"0\"", rec(root)["ResampleQuality"])
        start(root); assertEquals("\"0\"", value(root))
    }

    @Test fun aValueThePlayerPickedInTheGameSinceStays() {
        val root = fresh()
        start(root)
        start(root, GameConfigWtf.Resample.FSR)
        game(root, "1")
        start(root, GameConfigWtf.Resample.RESTORE)
        assertEquals("theirs: it stays", "\"1\"", value(root))
        assertFalse(saved(root).exists())
    }

    @Test fun noLineBeforeComesBackAsNoLine() {
        val root = fresh()
        start(root)
        game(root, null)                                                  // the player picked the game's default: no line, theirs
        start(root)
        assertNull(value(root)); assertEquals(GameConfigWtf.PLAYERS, rec(root)["ResampleQuality"])
        start(root, GameConfigWtf.Resample.FSR)
        assertEquals("\"3\"", value(root))
        start(root, GameConfigWtf.Resample.RESTORE)
        assertNull("no line again", value(root)); assertEquals(GameConfigWtf.PLAYERS, rec(root)["ResampleQuality"])
        start(root); assertNull("never a default added", value(root))
    }

    @Test fun aSecondAskKeepsTheFirstSavedValue() {
        val root = fresh()
        start(root)
        start(root, GameConfigWtf.Resample.FSR); start(root, GameConfigWtf.Resample.FSR)
        start(root, GameConfigWtf.Resample.RESTORE)
        assertEquals("\"0\"", value(root))
    }

    @Test fun aNewFileWithFidelityFx() {
        val root = fresh()
        start(root, GameConfigWtf.Resample.FSR)
        assertEquals("\"3\"", value(root)); assertEquals("\"3\"", rec(root)["ResampleQuality"])
        start(root, GameConfigWtf.Resample.RESTORE)
        assertEquals("the new file's own default back", "\"0\"", value(root))
    }

    @Test fun aRestoreWithNothingSavedChangesNothing() {
        val root = fresh()
        start(root)
        val before = lines(root)
        start(root, GameConfigWtf.Resample.RESTORE)
        assertEquals(before, lines(root))
    }

    @Test fun oneLineInAnySpelling() {
        assertEquals("the first line set in place, the other spelling dropped", listOf("SET ResampleQuality \"3\"", "SET gxApi \"D3D11\""),
            GameConfigWtf.withResample(listOf("SET resampleQuality \"0\"", "SET gxApi \"D3D11\"", "SET ResampleQuality \"1\""), "\"3\""))
        assertEquals(listOf("SET gxApi \"D3D11\""), GameConfigWtf.withResample(listOf("SET resampleQuality \"0\"", "SET gxApi \"D3D11\""), null))
        assertEquals(listOf("SET gxApi \"D3D11\"", "SET ResampleQuality \"3\""), GameConfigWtf.withResample(listOf("SET gxApi \"D3D11\""), "\"3\""))
        assertEquals("FidelityFX is the game's ResampleQuality 3", "\"3\"", GameConfigWtf.RESAMPLE_FSR)
    }

    /** the launcher passes the ask and takes it after the write; no add-on writes it */
    @Test fun theLauncherWritesItAndNoAddOnDoes() {
        val screen = listOf("../app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt", "app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt")
            .map { File(it) }.first { it.isFile }.readText()
        assertTrue("resample = resampleAsk)" in screen)
        assertTrue("com.jrees.wowcompanion.Settings.resampleTaken(resampleAsk)" in screen)
        val addons = listOf("../companion/app/src/main/assets", "companion/app/src/main/assets").map { File(it) }.first { it.isDirectory }
        val lua = addons.walkTopDown().filter { it.isFile && it.name.endsWith(".lua") }.filter { "ResampleQuality" in it.readText() }.map { it.name }.toList()
        assertEquals("no add-on names the CVar", emptyList<String>(), lua)
    }
}
