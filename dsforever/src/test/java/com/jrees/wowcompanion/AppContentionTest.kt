package com.jrees.wowcompanion

import com.jrees.wowcompanion.fork.NetLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Stutter batch A on rel/1575-plus (the user, 2026-12-06: "do we think that we can reimpliment our stutter improvements safely?" -
 * "Do it"): the non-visual parts of fix/app-contention only - the game's page walk never in the world, the lowered background threads
 * (not the log reader: it feeds the HUD), the traffic line's minute in the world and the assembler's padding check. The map's pacing,
 * the route dots' pacing and the rooms' pacing are NOT in this build (the "full speed always" ruling).
 */
class AppContentionTest {
    @Test fun neverTheGamesPageWalkInTheWorld() {
        assertTrue(MemWatch.walkAllowed(wanted = true, gameInWorld = false))
        assertFalse(MemWatch.walkAllowed(wanted = true, gameInWorld = true))
        assertFalse(MemWatch.walkAllowed(wanted = false, gameInWorld = false))
        val t = File(src, "MemWatch.kt").readText()
        assertTrue("the reliefs too", t.contains("val walk = walkAllowed(true, gameInWorldNow())"))
    }

    @Test fun theAssemblerDropsPaddingAndReadsADocument() {
        val pad = "12/3 10:00:00.000  WCB1|pad|xxxxxxxxxxxxxxxxxxxx\r\n"
        val doc = "12/3 10:00:00.001  WCB1|7|1/1|{\"type\":\"pos\"}\r\n"
        val got = ArrayList<String>()
        val a = Wcb1Assembler({ got.add(it.optString("type")) }, {})
        a.line(pad.trimEnd()); a.line(doc)
        assertEquals(listOf("pos"), got)
        assertEquals(2L, a.linesSeen); assertEquals(2L, a.magicLines)
    }

    @Test fun theBackgroundThreadsAreLowered() {
        fun has(f: String, s: String) = assertTrue("$f: $s", File(src, f).readText().contains(s))
        has("MemWatch.kt", "HandlerThread(\"WCMEM\", android.os.Process.THREAD_PRIORITY_BACKGROUND)")
        has("MemWatch.kt", "HandlerThread(\"WCBEAT\", android.os.Process.THREAD_PRIORITY_BACKGROUND)")
        has("NetStall.kt", "HandlerThread(\"WCNET\", android.os.Process.THREAD_PRIORITY_BACKGROUND)")
        has("CastView.kt", "Thread({ BgThreads.lower(); r.run() }, \"cast-art\")")
        has("MinimapTiles.kt", "newSingleThreadExecutor(BgThreads.factory(\"MinimapTiles\"))")
        has("TerrainOverview.kt", "newSingleThreadExecutor(BgThreads.factory(\"TerrainOverview\"))")
    }

    @Test fun theTrafficLineInTheWorldIsAMinutesSum() {
        assertTrue("before the world: each second with traffic", NetLine.due(false, traffic = true, quietTicks = 1, sinceLineMs = 1_000L))
        assertFalse(NetLine.due(false, traffic = false, quietTicks = 3, sinceLineMs = 3_000L))
        assertTrue(NetLine.due(false, traffic = false, quietTicks = NetLine.QUIET_TICKS, sinceLineMs = 10_000L))
        assertFalse("in the world: not each second", NetLine.due(true, traffic = true, quietTicks = 1, sinceLineMs = 1_000L))
        assertTrue(NetLine.due(true, traffic = true, quietTicks = 60, sinceLineMs = NetLine.WORLD_EVERY_MS))
        assertEquals("rx +120 tx +40 in 60 s", NetLine.words(true, 120L, 40L, 60_400L))
        assertEquals("rx +12 tx +4", NetLine.words(false, 12L, 4L, 1_000L))
    }

    private val src = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion"), File("companion/app/src/main/java/com/jrees/wowcompanion"))
        .first { it.isDirectory }
}
