package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * fix/duo-game-owners (diagnostics only; the owner, 2026-12-03, after the Retroid Pocket Duo's Ironforge low-memory kill: "we really
 * need to build a fix for that. its a critical stopper"): the game client's memory by owner from a canned /proc/<pid>/smaps (Rss +
 * Swap per mapping, by kind), the bounds of that read, the world pass line's "net free ... paged ... %; adj ..." tail, and that all of
 * it is a test build on the 8 GB class only.
 */
class GameOwnersTest {
    private val G = GamePageOut

    private fun src(vararg paths: String): String = paths.map { File(it) }.first { it.isFile }.readText()
    private val gpo by lazy {
        src("../companion/app/src/main/java/com/jrees/wowcompanion/GamePageOut.kt", "companion/app/src/main/java/com/jrees/wowcompanion/GamePageOut.kt")
    }

    private val smaps = """
        7000000000-7040000000 rw-p 00000000 00:00 0                              [anon:scudo:primary]
        Size:            1048576 kB
        Rss:              204800 kB
        Pss:              204800 kB
        Swap:             102400 kB
        SwapPss:          102400 kB
        7040000000-7080000000 rw-p 00000000 00:00 0
        Rss:              819200 kB
        Swap:             409600 kB
        7080000000-70c0000000 rw-p 00000000 00:00 0                              [anon:wine heap]
        Rss:              102400 kB
        Swap:              10240 kB
        70c0000000-70c4000000 r-xp 00000000 00:00 0
        Rss:               81920 kB
        Swap:              20480 kB
        70c4000000-70c8000000 r--p 00000000 00:00 0                              [anon:.rodata]
        Rss:               40960 kB
        Swap:                  0 kB
        70c8000000-70cc000000 r-xp 00000000 fd:05 1234                           /data/data/x/files/imagefs/usr/lib/wine/aarch64-windows/ntdll.dll
        Rss:              204800 kB
        Swap:                  0 kB
        70cc000000-70d0000000 r--p 00000000 fd:05 99                             /storage/emulated/0/Games/World of Warcraft/Data/data/data.042
        Rss:              102400 kB
        Swap:                  0 kB
        70d0000000-70d8000000 rw-s 00000000 00:0e 7                              /dev/kgsl-3d0
        Rss:              215040 kB
        Swap:                  0 kB
        70d8000000-70d9000000 rw-p 00000000 00:00 0                              [heap]
        Rss:               20480 kB
        Swap:              10240 kB
        70d9000000-70da000000 ---p 00000000 00:00 0
        Rss:                   0 kB
        Swap:                  0 kB
        70da000000-70db000000 rw-s 00000000 00:01 5                              /memfd:wine-mapping (deleted)
        Rss:                1024 kB
        Swap:                  0 kB
        VmFlags: rd wr sh mr mw me ms
    """.trimIndent()

    @Test fun eachMappingByItsKind() {
        assertEquals("scudo", G.gameKind("rw-p", "[anon:scudo:primary]"))
        assertEquals("scudo", G.gameKind("rw-p", "[anon:scudo:secondary]"))
        assertEquals("anon", G.gameKind("rw-p", ""))
        assertEquals("anon", G.gameKind("rw-p", "[anon:wine heap]"))
        assertEquals("anon r-x", G.gameKind("r-xp", ""))
        assertEquals("anon r-x", G.gameKind("r-xp", "[anon:jit]"))
        assertEquals("anon r--", G.gameKind("r--p", ""))
        assertEquals("file", G.gameKind("r-xp", "/system/lib64/libc.so"))
        assertEquals("file", G.gameKind("r--p", "/storage/emulated/0/x (deleted)"))
        assertEquals("kgsl-mapped", G.gameKind("rw-s", "/dev/kgsl-3d0"))
        assertEquals("other", G.gameKind("rw-p", "[heap]"))
        assertEquals("other", G.gameKind("rw-p", "[stack]"))
        assertEquals("other", G.gameKind("---p", ""))
        assertEquals("other", G.gameKind("r-xs", ""))
        assertEquals("other", G.gameKind("rw-s", "/dev/ashmem/x (deleted)"))
        assertEquals("other", G.gameKind("rw-s", "/memfd:wine (deleted)"))
        assertEquals("other", G.gameKind("rw-s", "/dmabuf:"))
    }

    @Test fun rssPlusSwapByKindFromACannedMap() {
        val o = G.gameOwners(smaps.lineSequence())!!
        assertEquals(11, o.maps)
        assertNull(o.stopped)
        assertEquals(204800L + 102400, o.kb["scudo"])
        assertEquals(819200L + 409600 + 102400 + 10240, o.kb["anon"])
        assertEquals(81920L + 20480, o.kb["anon r-x"])
        assertEquals(40960L, o.kb["anon r--"])
        assertEquals(204800L + 102400, o.kb["file"])
        assertEquals(215040L, o.kb["kgsl-mapped"])
        assertEquals(20480L + 10240 + 1024, o.kb["other"])
        assertEquals("game owners (rss+swap MB): anon 1310, scudo 300, anon r-x 100, anon r-- 40, file 300, kgsl-mapped 210, other 31; " +
            "11 maps in 42 ms (world entry)", G.gameOwnersLine(o, 42, "world entry"))
    }

    @Test fun theReadIsBounded() {
        val byMaps = G.gameOwners(smaps.lineSequence(), maxMaps = 3)!!
        assertEquals(3, byMaps.maps)
        assertEquals("the 3 maps limit", byMaps.stopped)
        assertEquals(819200L + 409600 + 102400 + 10240, byMaps.kb["anon"])   // only the first three mappings' pages
        assertEquals(0L, byMaps.kb["file"])
        assertTrue(G.gameOwnersLine(byMaps, 600, "after world pass 2").endsWith("; 3 maps in 600 ms; stopped at the 3 maps limit (after world pass 2)"))
        // the clock: asked every 64 mappings
        val many = (0 until 200).joinToString("\n") { i -> "%010x-%010x rw-p 00000000 00:00 0\nRss: 1024 kB\nSwap: 0 kB".format(i * 4096L, i * 4096L + 4096) }
        var asks = 0
        val byTime = G.gameOwners(many.lineSequence()) { asks++; asks >= 2 }!!
        assertEquals(128, byTime.maps)
        assertEquals("the time limit", byTime.stopped)
        assertEquals(128L * 1024, byTime.kb["anon"])
        assertNull(G.gameOwners(emptySequence()))
        assertNull(G.gameOwners("not a map".lineSequence()))
    }

    @Test fun theWorldPassTail() {
        assertEquals("; net free +240 MB (MemFree 610 -> 850), paged 47 %; adj 0", G.worldDiagTail(610L * 1024, 850L * 1024, 512L * 1024, 0))
        assertEquals("; net free -40 MB (MemFree 900 -> 860), paged -16 %; adj 200", G.worldDiagTail(900L * 1024, 860L * 1024, 256L * 1024, 200))
        assertEquals("; net free +5 MB (MemFree 600 -> 605), paged - %; adj ?", G.worldDiagTail(600L * 1024, 605L * 1024, 0L, null))
        assertEquals("; net free ? MB (MemFree ? -> 605), paged - %; adj -800", G.worldDiagTail(-1L, 605L * 1024, 100L * 1024, -800))
        assertEquals(612_345L, G.memFreeKb(listOf("MemTotal:  7576000 kB", "MemFree:     612345 kB", "MemAvailable: 1300000 kB")))
        assertEquals(-1L, G.memFreeKb(listOf("MemTotal: 1 kB")))
        assertEquals(0, G.adjOf("0\n"))
        assertEquals(-800, G.adjOf("-800"))
        assertNull(G.adjOf("x"))
        assertNull(G.adjOf(null))
    }

    @Test fun testBuildsOnThe8GbClassOnly() {
        assertTrue(G.diagOn(true, 7398))                                  // the Duo
        assertTrue(G.diagOn(true, 7576))                                  // an 8 GB Thor
        assertFalse("release builds", G.diagOn(false, 7398))
        assertFalse("12 GB", G.diagOn(true, 11_500))
        assertFalse("16 GB", G.diagOn(true, 15_400))
        assertFalse("unknown", G.diagOn(true, 0))
        // wired: the world entry, the world pass's delayed line, the gate on every read
        assertTrue("noteGameOwners(p, \"world entry\")" in gpo)
        assertTrue("noteGameOwners(run.pid, \"after world pass \$n\")" in gpo)
        assertTrue("worldDiagTail(run.freeBefore, memFreeNow(), ps.totalKb, adj)" in gpo)
        // issue 56 (12-16): the tail on the 12 / 16 GB class too; the owners read stays the 8 GB class's test builds'
        assertTrue("if (phase == Phase.WORLD && (runCatching { diagNow() }.getOrDefault(false) || big(DeviceTier.totalMb))) run.freeBefore = memFreeNow()" in gpo)
        assertTrue("if (runCatching { diagNow() }.getOrDefault(false) && File(\"/proc/\${run.pid}/status\").isFile) noteGameOwners(" in gpo)
        assertTrue("diagOn(runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false), DeviceTier.totalMb)" in gpo)
    }
}
