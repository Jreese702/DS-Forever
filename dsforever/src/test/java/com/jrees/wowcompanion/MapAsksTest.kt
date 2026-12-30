package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * ISSUE 778 (a 16 GB Thor whose player always presses Play at once: "map is blank unless fully zoomed out"; the owner's pick 2026-12-29,
 * "Build nearby while playing"): Home's map pictures around the player build beside the game, on the 16 GB Thors only, behind the asked
 * icons' gate. The rules are pure (MapAsks); the worker's wiring is read as source (its pass needs the real game files), as IconsInPlayTest.
 */
class MapAsksTest {
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }
    private val none: (Int) -> Boolean = { false }
    private val adt = MapHarvest.ADT_YD
    /** the world spot at [col] / [row] on the tile grid (x north, y west) */
    private fun x(row: Double) = (32.0 - row) * adt
    private fun y(col: Double) = (32.0 - col) * adt

    @Test fun thePlayersTileFirstThenItsNeighbours() {
        val near = MapAsks.around(x(48.5), y(31.5), 1)
        assertEquals(9, near.size)
        assertEquals("the player's own", MapHarvest.key(31, 48), near.first())
        assertEquals("the four sides before the corners", setOf(MapHarvest.key(30, 48), MapHarvest.key(32, 48), MapHarvest.key(31, 47), MapHarvest.key(31, 49)),
            near.subList(1, 5).toSet())
        assertEquals(49, MapAsks.batch(x(48.5), y(31.5), none).size)
        assertEquals("cut at the grid's edge", 4, MapAsks.around(x(0.5), y(0.5), 1).size)
    }

    @Test fun theSameTileAsTheStepsOrder() {
        // the step sorts by the same distance: the first tile of both is the player's
        val all = (0..63).flatMap { c -> (0..63).map { r -> MapHarvest.key(c, r) } }.toSet()
        val px = -9449.0; val py = 64.0                                        // Goldshire
        assertEquals(MapHarvest.order(mapOf(0 to all), 0, px, py).first().second, MapAsks.around(px, py, 1).first())
    }

    @Test fun aPassLastsForALongWalk() {
        val made = MapAsks.batch(x(40.5), y(40.5), none).toSet()
        assertFalse("just made", MapAsks.wants(x(40.5), y(40.5)) { it in made })
        assertFalse("two tiles on (about 1,070 yd)", MapAsks.wants(x(40.5), y(42.5)) { it in made })
        assertTrue("three tiles on: the next one is missing", MapAsks.wants(x(40.5), y(43.5)) { it in made })
        assertEquals("only what is missing", 21, MapAsks.batch(x(40.5), y(43.5)) { it in made }.size)
    }

    @Test fun madeOrLookedForInVainIsKnown() {
        val root = Files.createTempDirectory("mapasks").toFile()
        try {
            val k = MapHarvest.key(31, 48)
            assertFalse(MapAsks.known(root, 0)(k))
            MapAsks.file(root, 0, k).apply { parentFile!!.mkdirs(); writeText("x") }
            assertTrue("on the device", MapAsks.known(root, 0)(k))
            assertFalse("another continent's is not", MapAsks.known(root, 1)(k))
            assertEquals("the map reads the same file", "minimap/0/31_48.webp", MapAsks.file(root, 0, k).relativeTo(root).path.replace('\\', '/'))
            MapAsks.noteBuild("a"); MapAsks.noteMissing(1, k)
            assertTrue("the open sea is not asked again", MapAsks.known(root, 1)(k))
            MapAsks.noteBuild("a"); assertTrue(MapAsks.known(root, 1)(k))
            MapAsks.noteBuild("b"); assertFalse("a new build is looked at again", MapAsks.known(root, 1)(k))
        } finally { root.deleteRecursively(); MapAsks.noteBuild("") }
    }

    // ------------------------------------------------------------------ the wiring

    private fun fn(s: String, head: String): String { val a = s.indexOf(head); assertTrue(head, a >= 0); return s.substring(a, s.indexOf("\n    }\n", a)) }

    @Test fun theAskedIconsGateAndStops() {
        val h = File(src, "ArtHarvest.kt").readText().replace("\r\n", "\n")
        val m = File(src, "MapAsks.kt").readText().replace("\r\n", "\n")
        for (s in listOf("now - passAt >= GAP_MS", "IconAsks.modelNow(now)", "IconAsks.reasonNow(filesOpen = false, packs = 0) == null",
            "!File(root, MinimapTiles.INDEX).isFile")) assertTrue(s, m.substringAfter("fun dueNow").contains(s))
        val work = fn(h, "private fun work(ctx: Context, onBeforePlayDone: (Boolean) -> Unit) {")
        assertTrue("the icons first", work.indexOf("asksPass(ctx)") in 0 until work.indexOf("mapPass(ctx)"))
        assertTrue("and never past the gate: it waits again after a pass", work.contains("if (mapsDue(ctx)) throw PausedForGame("))
        val pass = fn(h, "private fun mapPass(ctx: Context): Boolean {")
        for (s in listOf("MapAsks.passAt = t0", "asksOn = true", "GameFiles.onTables = { checkStop() }", "openedFiles = true", "game.use { g ->",
            "IconAsks.failedFor = GameLife.startedAtMs", "game.besideGame = { LauncherHooks.gameUp() && !PlayGate.streamingNow() }"))
            assertTrue(s, pass.contains(s))
        assertTrue("a stop before each picture", pass.substringAfter("for (k in want) {").trimStart().startsWith("checkpoint()"))
        assertTrue("it always ends", pass.substringAfter("} finally {").contains("asksOn = false"))
        // the step goes on from the pass: the same list, the same names
        val step = File(src, "MapHarvestSteps.kt").readText()
        for (s in listOf("job.file(\"minimap/made.txt\")", "job.writeWebp(\"minimap/\$name.webp\", b, 82)", "made.appendText(name + \"\\n\")")) {
            assertTrue("step: $s", step.contains(s)); assertTrue("pass: $s", pass.contains(s))
        }
    }
}
