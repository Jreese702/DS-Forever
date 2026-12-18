package com.jrees.wowcompanion

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE 715'S FOLLOW-UP (picked 12-18, "Leftover small fixes"): Settings > General > Graphics > Shader cache, Clear. It deletes the
 * per-driver folders 1681 made (ShaderCache.prepare) and Mesa's old shared ones, keeps the one-time mark, never runs while the game
 * does, asks first (Tap again within 3 s) and says what it did. Off-device.
 */
class ShaderCacheClearTest {
    private val root = listOf(File(".."), File(".")).first { File(it, "tools/build_release.py").isFile }
    private fun tmp(n: String) = Files.createTempDirectory(n).toFile()

    @After fun noLauncher() { LauncherHooks.pkg = null }

    @Test fun clearDeletesEveryDriverFolderAndKeepsTheMark() {
        val home = tmp("home")
        val a = ShaderCache.prepare(home, "drvA-000000000001", 1_000L)
        File(a.dir, "mesa_shader_cache/ab").apply { mkdirs(); File(this, "e").writeBytes(ByteArray(4096)) }
        val b = ShaderCache.prepare(home, "drvB-000000000002", 2_000L)
        File(b.dir, "mesa_shader_cache/cd").apply { mkdirs(); File(this, "e").writeBytes(ByteArray(1024)) }
        File(home, ".cache/mesa_shader_cache_sf").mkdirs()                 // Mesa's old shared one, made again somehow
        val other = File(home, ".cache/wine").apply { mkdirs() }           // not Mesa's: kept
        val c = ShaderCache.clearAll(home)
        assertEquals(3, c.folders)
        assertEquals(5120L, c.bytes)
        assertFalse(a.dir.exists()); assertFalse(b.dir.exists()); assertFalse(File(home, ".cache/mesa_shader_cache_sf").exists())
        assertTrue(other.isDirectory)
        assertTrue("the one-time clear of the old shared cache stays done", File(home, ".cache/${ShaderCache.ROOT}/${ShaderCache.OLD_CLEARED}").isFile)
        assertEquals("shader cache: cleared by the player (3 folders, 0 MB)", c.line())
        // again: nothing to clear; the next Play makes its folder anew
        assertEquals(0, ShaderCache.clearAll(home).folders)
        val p = ShaderCache.prepare(home, "drvA-000000000001", 3_000L)
        assertTrue(p.new); assertNull(p.oldCleared)
    }

    @Test fun aPlayUnderWayCountsAsRunning() {
        // review of the 715 follow-up: the launch's prepare runs before the game screen is up (gameUp false); a Play under way blocks
        assertFalse(ShaderCache.gameBusy(gameUp = false, restarting = false, playPressAtMs = 0L))
        assertTrue("Play pressed, the container still preparing", ShaderCache.gameBusy(false, false, 123L))
        assertTrue(ShaderCache.gameBusy(true, false, 0L)); assertTrue(ShaderCache.gameBusy(false, true, 0L))
        val k = ShaderCache.ClearButton()
        assertEquals(ShaderCache.ClearButton.Press.BLOCKED, k.press(1_000L, ShaderCache.gameBusy(false, false, 900L)))
    }

    @Test fun theClearAsksAgainAndNeverDeletesAFolderAPlayJustMade() {
        // the second tap's thread starts, but a Play was pressed meanwhile: the clear asks again and deletes nothing
        val home = tmp("home")
        val a = ShaderCache.prepare(home, "drvA-000000000001", 1_000L)
        File(a.dir, "mesa_shader_cache/ab").apply { mkdirs(); File(this, "e").writeBytes(ByteArray(64)) }
        val c = ShaderCache.clearAll(home) { true }
        assertTrue(c.refused); assertEquals(0, c.folders); assertTrue(a.dir.isDirectory)
        assertEquals("shader cache: the player's clear refused (the game is running or starting)", c.line())
        val k = ShaderCache.ClearButton()
        k.press(10_000L, false); k.press(10_100L, false); k.done(10_200L, c)
        assertEquals("Close the game first", k.note(10_300L)); assertFalse(k.busy)
    }

    @Test fun prepareWaitsForARunningClear() {
        // a Play pressed while the clear deletes: prepare waits for it, then makes its folder anew (never half-deleted under Mesa)
        val home = tmp("home")
        val a = ShaderCache.prepare(home, "drvA-000000000001", 1_000L)
        File(a.dir, "keep").writeText("x")
        val inClear = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val clear = Thread { ShaderCache.clearAll(home) { inClear.countDown(); release.await(); false } }
        clear.start()
        assertTrue(inClear.await(5, java.util.concurrent.TimeUnit.SECONDS))
        var p: ShaderCache.Prepared? = null
        val play = Thread { p = ShaderCache.prepare(home, "drvA-000000000001", 2_000L) }
        play.start()
        play.join(300L)
        assertTrue("prepare waits while the clear runs", play.isAlive)
        release.countDown(); clear.join(5_000L); play.join(5_000L)
        assertFalse(play.isAlive)
        assertTrue("made anew after the clear", p!!.new); assertTrue(p!!.dir.isDirectory); assertFalse(File(p!!.dir, "keep").exists())
    }

    @Test fun noContainerHomeYetMakesNothing() {
        val home = File(tmp("files"), "imagefs/home/xuser")
        assertEquals(ShaderCache.Cleared(0, 0L), ShaderCache.clearAll(home))
        assertFalse("never makes the container's home (the launcher's link)", home.exists())
        assertEquals(File(File("f"), "imagefs/home/xuser"), ShaderCache.containerHome(File("f")))
    }

    @Test fun theButtonAsksFirstAndNeverWhileTheGameRuns() {
        val k = ShaderCache.ClearButton()
        assertEquals("Clear", k.word(0L)); assertNull(k.note(0L))
        // the game running: refused, said beside the button
        assertEquals(ShaderCache.ClearButton.Press.BLOCKED, k.press(1_000L, gameRunning = true))
        assertEquals("Close the game first", k.note(1_500L))
        assertNull(k.note(1_000L + ShaderCache.NOTE_MS))
        // first press arms it, the second within 3 s clears
        assertEquals(ShaderCache.ClearButton.Press.ARMED, k.press(10_000L, false))
        assertEquals("Tap again", k.word(10_500L)); assertTrue(k.armed(10_500L))
        assertEquals("Clear", k.word(10_000L + ShaderCache.ARM_MS))
        assertEquals("too late: armed again", ShaderCache.ClearButton.Press.ARMED, k.press(20_000L, false))
        // the game started meanwhile: the armed press is refused, not a clear
        assertEquals(ShaderCache.ClearButton.Press.BLOCKED, k.press(21_000L, true))
        assertEquals(ShaderCache.ClearButton.Press.ARMED, k.press(30_000L, false))
        assertEquals(ShaderCache.ClearButton.Press.CLEAR, k.press(31_000L, false))
        assertTrue(k.busy); assertEquals("Clearing", k.word(31_100L))
        assertEquals("one clear at a time", ShaderCache.ClearButton.Press.BUSY, k.press(31_200L, false))
        k.done(32_000L, ShaderCache.Cleared(2, 10L))
        assertEquals("Cleared", k.note(32_100L)); assertEquals("Clear", k.word(32_100L))
        // nothing there / a failure
        k.press(40_000L, false); k.press(40_100L, false); k.done(40_200L, ShaderCache.Cleared(0, 0L))
        assertEquals("Nothing to clear", k.note(40_300L))
        k.press(50_000L, false); k.press(50_100L, false); k.done(50_200L, null)
        assertEquals("Couldn't clear", k.note(50_300L))
    }

    @Test fun theRowIsInTheGraphicsGroupInsideTheLauncherOnly() {
        val g = SettingsTabs.Group.GRAPHICS
        assertEquals(g, SettingsTabs.Block.SHADER_CACHE.group)
        assertEquals(listOf(GeneralTiles.Row.SHADER_CACHE), GeneralTiles.rows(g, true, false, driverRow = false, shaderRow = true))
        assertEquals(listOf(GeneralTiles.Row.GRAPHICS_DRIVER, GeneralTiles.Row.WINDOWS_RESTART, GeneralTiles.Row.SHADER_CACHE),
            GeneralTiles.rows(g, true, false, driverRestart = true, driverRow = true, shaderRow = true))
        assertTrue(GeneralTiles.rows(g, true, false, driverRow = false, shaderRow = false).isEmpty())
        LauncherHooks.pkg = null
        assertFalse("the standalone app: no container, no row", ShaderCache.rowShown())
        assertFalse(SettingsTabs.shown(SettingsTabs.Block.SHADER_CACHE))
        LauncherHooks.pkg = "app.dsforever.launcher"
        assertTrue(ShaderCache.rowShown()); assertTrue(SettingsTabs.shown(SettingsTabs.Block.SHADER_CACHE))
    }

    @Test fun theWordsTranslate() {
        val dir = File(root, "companion/app/src/main/assets/companion/i18n")
        for (l in listOf("es", "fr")) Tr.load(l, File(dir, "$l.json").readText(Charsets.UTF_8))
        val words = listOf(ShaderCache.ROW_ID, ShaderCache.CLEAR, ShaderCache.TAP_AGAIN, ShaderCache.CLEARING, ShaderCache.CLEARED,
            ShaderCache.NOTHING, ShaderCache.BLOCKED, ShaderCache.FAILED)
        for (l in listOf("es", "fr")) for (w in words) assertTrue("$l: $w", Tr.t(w, l) != w)
    }
}
