package com.jrees.wowcompanion

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** issue 715, off-device: one shader cache folder per driver build, the clears, and the end that was a crash and not a normal close */
class ShaderCacheTest {
    private val mesaLine = "12-16 21:47:40.563 28153 28317 F libc    : ../mesa-r3/src/util/disk_cache_os.c:566: " +
        "parse_and_validate_cache_item: assertion \"!\"Mesa cache keys mismatch!\"\" failed"
    private val signalLine = "12-16 21:47:40.600 28153 28317 F libc    : Fatal signal 6 (SIGABRT), code -1 (SI_QUEUE) in tid 28317 (wine)"

    private fun tmp(n: String) = Files.createTempDirectory(n).toFile()

    private fun driver(dir: File, version: String, lib: ByteArray = ByteArray(10)): File = dir.apply {
        mkdirs()
        File(this, "meta.json").writeText("{\"name\":\"Turnip-WoW-scheduler-test\",\"driverVersion\":\"$version\",\"libraryName\":\"vulkan.turnip.so\"}")
        File(this, "vulkan.turnip.so").writeBytes(lib)
    }

    @After fun restore() { GameLife.endLog = { ShaderCache.logcatNearEnd(it) } }

    @Test fun eachDriverBuildGetsItsOwnFolder() {
        val a = driver(File(tmp("drv"), "Turnip-WoW-scheduler-test"), "1")
        val idA = ShaderCache.identity(a, "fp")
        val key = ShaderCache.key("Turnip-WoW-scheduler-test", idA)
        assertTrue(key, key.matches(Regex("Turnip-WoW-scheduler-test-[0-9a-f]{12}")))
        assertEquals(key, ShaderCache.key("Turnip-WoW-scheduler-test", ShaderCache.identity(a, "fp")))       // stable for one build
        // a new version in meta.json, or a rebuilt library of another size: another folder
        val b = driver(File(tmp("drv"), "Turnip-WoW-scheduler-test"), "2")
        assertNotEquals(key, ShaderCache.key("Turnip-WoW-scheduler-test", ShaderCache.identity(b, "fp")))
        val c = driver(File(tmp("drv"), "Turnip-WoW-scheduler-test"), "1", ByteArray(11))
        assertNotEquals(key, ShaderCache.key("Turnip-WoW-scheduler-test", ShaderCache.identity(c, "fp")))
        // another driver's name: another folder; the phone's own driver (no folder) keys on the build fingerprint
        assertNotEquals(key, ShaderCache.key("Mesa-26.3.1", idA))
        assertNotEquals(ShaderCache.key("System", ShaderCache.identity(null, "fp1")), ShaderCache.key("System", ShaderCache.identity(null, "fp2")))
        assertTrue(ShaderCache.key("a b/c", "x").startsWith("a_b_c-"))
    }

    @Test fun theOldSharedFolderIsClearedOnceAndOldDriverFoldersGo() {
        val home = tmp("home")
        val old = File(home, ".cache/mesa_shader_cache/ab").apply { mkdirs() }
        File(old, "entry").writeBytes(ByteArray(2048))
        val other = File(home, ".cache/wine").apply { mkdirs() }          // not Mesa's: kept
        val p1 = ShaderCache.prepare(home, "drvA-000000000001", 1_000_000L)
        assertFalse(File(home, ".cache/mesa_shader_cache").exists())
        assertTrue(other.isDirectory)
        assertEquals(2048L, p1.oldCleared)
        assertTrue(p1.new && p1.dir.isDirectory)
        assertEquals(File(home, ".cache/${ShaderCache.ROOT}/drvA-000000000001"), p1.dir)
        assertTrue(p1.line(), p1.line().contains("the old shared cache cleared once"))
        // once: a folder Mesa makes there later (another container) is left alone
        File(home, ".cache/mesa_shader_cache").mkdirs()
        val p2 = ShaderCache.prepare(home, "drvA-000000000001", 2_000_000L)
        assertNull(p2.oldCleared); assertFalse(p2.new)
        assertTrue(File(home, ".cache/mesa_shader_cache").isDirectory)
        // three builds in turn: the one in use and the one before it are kept
        ShaderCache.prepare(home, "drvB-000000000002", 3_000_000L)
        val p4 = ShaderCache.prepare(home, "drvC-000000000003", 4_000_000L)
        val left = File(home, ".cache/${ShaderCache.ROOT}").listFiles { f -> f.isDirectory }!!.map { it.name }.sorted()
        assertEquals(listOf("drvB-000000000002", "drvC-000000000003"), left)
        assertEquals(listOf("drvA-000000000001"), p4.removed)
        assertEquals(p4.dir, ShaderCache.current)
    }

    @Test fun aMesaAbortClearsThatFolderAtTheNextPlay() {
        val home = tmp("home")
        val p = ShaderCache.prepare(home, "drvA-000000000001", 1_000L)
        val entry = File(p.dir, "mesa_shader_cache/ab/cd").apply { parentFile.mkdirs(); writeText("x") }
        assertTrue(ShaderCache.markClear(p.dir))
        assertTrue(entry.exists())                                       // nothing goes while the game is not starting
        val next = ShaderCache.prepare(home, "drvA-000000000001", 2_000L)
        assertEquals(listOf("drvA-000000000001"), next.clearedAfterAbort)
        assertFalse(entry.exists()); assertFalse(File(p.dir, ShaderCache.CLEAR_NEXT).exists())
        assertTrue(next.dir.isDirectory)
        assertTrue(next.line(), next.line().contains("cleared after the last game's shader cache abort"))
        // the Play after that: nothing to clear
        assertTrue(ShaderCache.prepare(home, "drvA-000000000001", 3_000L).clearedAfterAbort.isEmpty())
        assertFalse(ShaderCache.markClear(File(home, "no-such-folder")))
    }

    @Test fun aClearedOlderFolderDoesNotOutrankTheOneUsedBefore() {
        val home = tmp("home")
        val a = ShaderCache.prepare(home, "drvA-000000000001", 1_000_000L)
        File(a.dir, "mesa_shader_cache/ab").mkdirs()
        ShaderCache.prepare(home, "drvB-000000000002", 2_000_000L)
        assertTrue(ShaderCache.markClear(a.dir))
        a.dir.setLastModified(1_000_000L)                                // A's last Play, as before the mark
        // a third driver: A is cleared (its mark), and B (used before this Play) is the one kept, not A (emptied "now")
        val p = ShaderCache.prepare(home, "drvC-000000000003", 3_000_000L)
        assertEquals(listOf("drvA-000000000001"), p.clearedAfterAbort)
        assertEquals(listOf("drvA-000000000001"), p.removed)
        val left = File(home, ".cache/${ShaderCache.ROOT}").listFiles { f -> f.isDirectory }!!.map { it.name }.sorted()
        assertEquals(listOf("drvB-000000000002", "drvC-000000000003"), left)
    }

    @Test fun theEndsCause() {
        assertTrue(ShaderCache.mesaCacheAbort(mesaLine))
        assertTrue(ShaderCache.mesaCacheAbort("wine: ../src/util/disk_cache.c:120: disk_cache_put: Assertion `x' failed."))
        assertFalse(ShaderCache.mesaCacheAbort("disk_cache: created"))
        val c = ShaderCache.endCrash(listOf(mesaLine, signalLine), myPid = 1234)
        assertNotNull(c); assertTrue(c!!.shaderCache); assertEquals(6, c.signal); assertEquals(mesaLine, c.line)
        // a plain fatal signal: a crash, not the shader cache
        val s = ShaderCache.endCrash(listOf(signalLine))!!
        assertFalse(s.shaderCache); assertEquals(6, s.signal)
        // DS Forever's own process, or a line that is not fatal: no crash
        assertNull(ShaderCache.endCrash(listOf(mesaLine, signalLine), myPid = 28153))
        assertNull(ShaderCache.endCrash(listOf("12-16 21:47:40.563 28153 28317 W libc    : Mesa cache keys mismatch!")))
        assertNull(ShaderCache.endCrash(listOf("12-16 21:47:40.563 28153 28317 F WCRUNTIME: something")))
        // the game's own output (plain lines): only Mesa's abort counts
        assertTrue(ShaderCache.endCrash(listOf("wine: disk_cache_os.c:566: assertion \"!\"Mesa cache keys mismatch!\"\" failed"))!!.shaderCache)
        assertNull(ShaderCache.endCrash(listOf("Fatal signal 6 somewhere in plain output")))
        assertNull(ShaderCache.endCrash(emptyList()))
    }

    @Test fun theEndInWordsIsACrash() {
        val mesa = ShaderCache.Crash(true, 6, mesaLine)
        assertEquals("crashed: the graphics driver stopped the game (shader cache)", GameLife.describe(0, crash = mesa))
        assertEquals("crashed (signal 11 in a game process)", GameLife.describe(0, crash = ShaderCache.Crash(false, 11, "x")))
        assertEquals("crashed (a fatal error in a game process)", GameLife.describe(0, crash = ShaderCache.Crash(false, 0, "x")))
        assertTrue(GameLife.abnormal(0, crash = mesa)); assertFalse(GameLife.abnormal(0))
        // DS Forever closed it: still ours, whatever was seen
        assertFalse(GameLife.abnormal(0, "Restart the game", mesa))
        assertTrue(GameLife.describe(137, "Restart the game", mesa).startsWith("was closed by DS Forever"))
        assertEquals("closed normally", GameLife.describe(0))
    }

    @Test fun aStatusZeroEndWithTheMesaAbortIsLoggedAsACrashAndMarksTheFolder() {
        DiagLog.useDir(tmp("diag"))
        val home = tmp("home")
        val t0 = 1_000_000_000_000L
        GameLife.started(t0)
        GuestOutput.started()
        val p = ShaderCache.prepare(home, "drvA-000000000001", t0)
        GameLife.inWorld(t0 + 47_000)
        GameLife.endLog = { listOf(mesaLine, signalLine) }
        GameLife.ended(0, t0 + 56_000)
        val lines = DiagLog.lines(60 * 60_000L, t0 + 60_000)
        val end = lines.single { it.contains("game: ended:") }
        assertTrue(end, end.contains("crashed: the graphics driver stopped the game (shader cache) (status 0) after 56 s"))
        assertTrue(lines.any { it.contains("its fatal line:") && it.contains("Mesa cache keys mismatch") })
        assertTrue(lines.any { it.contains("this driver's cache is cleared at the next Play") })
        assertEquals("The game crashed: the graphics driver stopped the game (shader cache) after 56 s. If that wasn't you, a problem " +
            "report helps us find out why.", GameLife.note)
        assertTrue(File(p.dir, ShaderCache.CLEAR_NEXT).exists())
        assertTrue(GameLife.lastCrash!!.shaderCache)
        // the next game: a normal close with nothing fatal near its end stays a normal close
        GameLife.started(t0 + 120_000)
        assertNull(GameLife.lastCrash)
        GameLife.endLog = { emptyList() }
        GameLife.ended(0, t0 + 180_000)
        assertNull(GameLife.note)
        assertTrue(DiagLog.lines(60 * 60_000L, t0 + 190_000).last { it.contains("game: ended:") }.contains("closed normally (status 0)"))
    }
}
