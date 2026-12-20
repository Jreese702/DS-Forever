package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.jrees.wowcompanion.FileCacheDrop.Moment as M

/**
 * Our own files' clean cache dropped (FileCacheDrop, test build 1554, the user's pick 2026-12-02 "Drop our file cache"), off-device:
 * the MemFree trigger (before the world and at loading screens early, in the world at the edge, Android's warning), the rate limit,
 * which files (libraries and executables, never the game's CASC data, never fresh writes or links), the mem.log line, and that the
 * native half opens read-only and only advises.
 */
class FileCacheDropTest {
    private val F = FileCacheDrop

    private fun src(vararg paths: String): String = paths.map { File(it) }.first { it.isFile }.readText()

    @Test fun theThresholdScalesWithTheRam() {
        assertEquals(400L, F.freeBelowMb(7191))        // the 8 GB Thors, the Retroid Duo
        assertEquals(625L, F.freeBelowMb(11265))       // 12 GB
        assertEquals(847L, F.freeBelowMb(15255))       // 16 GB
        assertEquals(400L, F.freeBelowMb(3000))
        assertEquals(900L, F.freeBelowMb(24000))
    }

    @Test fun theTrigger() {
        val gb8 = 7191L
        fun why(freeMb: Long, m: M, warn: Long = -1) = F.why(freeMb * 1024, gb8, m, warn)
        // before the world (character select, the Enter World load) and at loading screens: twice the edge
        assertEquals("before the world, MemFree 700 MB < 800", why(700, M.BEFORE_WORLD))
        assertEquals("loading screen, MemFree 295 MB < 800", why(295, M.LOADING))
        assertNull("plenty free before the world", why(900, M.BEFORE_WORLD))
        // in the world only at the edge
        assertEquals("MemFree 350 MB < 400", why(350, M.WORLD))
        assertNull("in the world above the edge", why(700, M.WORLD))
        assertEquals("Android's warning, MemFree 700 MB", why(700, M.WORLD, warn = 2_000))
        assertNull("an old warning", why(700, M.WORLD, warn = 30_000))
        // never without the game, never with MemFree unknown
        assertNull(why(100, M.NONE))
        assertNull(F.why(-1, gb8, M.WORLD, -1))
        assertNull(F.why(100 * 1024, 0, M.WORLD, -1))
    }

    @Test fun atLeast30SecondsApart() {
        val g = FileCacheDrop.Gap()
        assertTrue(g.due(1_000, false)); g.done(1_000, 50_000)
        assertFalse("10 s later", g.due(11_000, false))
        assertFalse("a loading screen too waits 30 s", g.due(11_000, true))
        assertTrue(g.due(31_000, false))
        // nothing dropped: the world's wait doubles, up to 4 min; a loading screen / character select still only waits 30 s
        g.done(31_000, 0); assertEquals(60_000L, g.every)
        assertFalse(g.due(61_000, false)); assertTrue(g.due(61_000, true))
        repeat(6) { g.done(100_000L + it, 0) }; assertEquals(F.MAX_EVERY_MS, g.every)
        g.done(500_000, 20_000); assertEquals(F.EVERY_MS, g.every)
    }

    /** issue 56 (12-19): two passes in a row that drop nothing make EVERY trigger (a loading screen's too) wait 10 min;
     *  one useful pass starts the count again */
    @Test fun zeroDropBackOff() {
        val g = FileCacheDrop.Gap()
        g.done(1_000, 0); assertEquals(1, g.zeros)
        assertTrue("one empty pass: a loading screen still only waits 30 s", g.due(31_000, true))
        g.done(31_000, 0); assertEquals(2, g.zeros)
        assertFalse("two empty passes: a loading screen waits too", g.due(61_000, true))
        assertFalse(g.due(31_000 + F.MAX_EVERY_MS, false))
        assertTrue(g.due(31_000 + F.ZERO_BACKOFF_MS, true))
        g.done(700_000, 5_000); assertEquals(0, g.zeros)
        assertTrue("a useful pass: back to 30 s", g.due(730_000, true))
    }

    @Test fun whichFiles() {
        val now = 10_000_000L; val old = now - 600_000; val big = 2L * 1024 * 1024
        fun ok(name: String, size: Long = big, mtime: Long = old, link: Boolean = false) = F.eligible(name, size, mtime, now, link)
        // the rootfs, the drivers, DXVK, the game's executable
        assertTrue(ok("libwine.so")); assertTrue(ok("libvulkan_freedreno.so")); assertTrue(ok("libc.so.6")); assertTrue(ok("libstdc++.so.6.0.30"))
        assertTrue(ok("d3d11.dll")); assertTrue(ok("dxgi.dll")); assertTrue(ok("ntdll.dll")); assertTrue(ok("Wow-arm64.exe")); assertTrue(ok("wineserver.exe"))
        // never the game's CASC data archives and indexes
        assertFalse(ok("data.000")); assertFalse(ok("data.123")); assertFalse(ok("0000000001.idx")); assertFalse(ok("abc.index")); assertFalse(ok("shmem"))
        assertFalse("not a library", ok("system.reg")); assertFalse(ok("dxvk.cache")); assertFalse(ok("Wow.log")); assertFalse(ok("config.wtf"))
        assertFalse("small", ok("tiny.dll", size = 4096))
        assertFalse("written in the last 2 min", ok("d3d11.dll", mtime = now - 30_000))
        assertFalse("a link", ok("libwine.so", link = true))
        // the game folder: never its Data folder (CASC) nor what the game writes
        assertFalse(F.enters("Data", game = true)); assertFalse(F.enters("data", game = true)); assertFalse(F.enters("Cache", game = true))
        assertFalse(F.enters("WTF", game = true)); assertFalse(F.enters("Interface", game = true)); assertFalse(F.enters("Logs", game = true))
        assertTrue(F.enters("_forever_", game = true)); assertTrue(F.enters("_classic_era_", game = true))
        // the rootfs: not its scratch or the prefix's drive links
        assertFalse(F.enters("tmp", game = false)); assertFalse(F.enters("dosdevices", game = false))
        assertTrue(F.enters("usr", game = false)); assertTrue(F.enters("system32", game = false))
    }

    @Test fun theLine() {
        val l = F.line(2, "loading screen, MemFree 350 MB < 800", 812, 64, 120L * 1024, 900L * 1024, 350L * 1024, 470L * 1024, 640, false)
        assertEquals("pageout (files, 2, loading screen, MemFree 350 MB < 800): dropped 120 MB cached in 64 of 812 files; MemFree 350 -> 470 MB; 640 ms", l)
        assertTrue("a key line of the report", MemWatch.isEvent(l))
        assertEquals("pageout (files, 1, x): dropped the cache of 10 files (50 MB of files, not counted); MemFree ? -> ? MB; 2000 ms; budget hit",
            F.line(1, "x", 10, 0, -1, 50L * 1024, -1, -1, 2000, true))
        assertEquals("", F.reportPart(0, 0)); assertEquals("; our files' cache: 3 drops, 210 MB", F.reportPart(3, 210L * 1024))
    }

    /** the native half: read-only, no link followed, only the advice (no write, no drop_caches, no root) */
    @Test fun theNativeHalfOnlyAdvises() {
        val heap = src("../dsforever/src/main/jni/dsf/dsf_heap.c", "dsforever/src/main/jni/dsf/dsf_heap.c")
        val fn = heap.substringAfter("NativeHeap_dropFileCache(")
        assertTrue("O_RDONLY | O_CLOEXEC | O_NOFOLLOW" in fn)
        assertTrue("posix_fadvise(fd, 0, 0, POSIX_FADV_DONTNEED)" in fn)
        assertTrue("PROT_READ, MAP_SHARED" in fn)
        assertFalse("drop_caches" in heap); assertFalse("O_RDWR" in fn); assertFalse("O_WRONLY" in fn)
        val po = src("../companion/app/src/main/java/com/jrees/wowcompanion/PageOut.kt", "companion/app/src/main/java/com/jrees/wowcompanion/PageOut.kt")
        // the same setting gates it, before the MADV_PAGEOUT checks (it needs neither swap nor MADV_PAGEOUT)
        val tick = po.substringAfter("internal fun tick(s: MemWatch.Lmk, h: Handler) {")
        assertTrue(tick.indexOf("Settings.pageOut") in 0 until tick.indexOf("FileCacheDrop.tick(s, warnAgo)"))
        assertTrue(tick.indexOf("FileCacheDrop.tick(s, warnAgo)") < tick.indexOf("if (unsupported || !NativeHeap.available) return"))
    }
}
