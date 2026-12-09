package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import com.jrees.wowcompanion.DungeonAtlasPane.Wait as W

/**
 * FIX/ATLAS-READY (the user, 2026-12-08: "How does this atlas button work? Its just blank?"; their pick "Clear message + run it
 * first"): the dungeon read ([DungeonAtlasStep], background art, paused while the game runs) goes first of the background art, ahead
 * of the world map, on every device; the Dungeons list says plainly what it waits for: close the game once, being read now, or the
 * read failed and runs again.
 */
class DungeonAtlasReadyTest {
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }

    /** ArtHarvest.STEPS' ids as MapHarvestSteps and the kit list them (before any ordering) */
    private val base = listOf("kit", "cast", "icons", "allicons", "worldmap", "poiicons", "npcicons", "minimap", "transports",
        "travelicons", "wmominimap", "areas", "dungeons", "terrain", "groundtex", "seamless", "safepathzones", "climb", "interiors")
    /** the before-Play steps (KitSteps.Kit / Cast / Icons on a first install, MapHarvestSteps' POI and NPC icons) */
    private val beforePlay = setOf("kit", "cast", "icons", "poiicons", "npcicons")

    private fun order(steps: List<String>) = ArtHarvest.dungeonsFirst(
        ArtHarvest.carryAfterMaps(ArtHarvest.iconsBeforeHomeMap(ArtHarvest.mapsFirst(steps) { it }) { it }, "interiorscarry") { it }) { it }

    @Test fun theDungeonReadIsTheFirstBackgroundStep() {
        val got = order(base)
        assertEquals(listOf("kit", "cast", "icons", "dungeons", "worldmap", "interiorscarry", "allicons", "minimap", "poiicons", "npcicons",
            "transports", "travelicons", "wmominimap", "areas", "terrain", "groundtex", "seamless", "safepathzones", "climb", "interiors"), got)
        assertEquals("first of the background art", "dungeons", got.first { it !in beforePlay })
        assertTrue("ahead of the world map", got.indexOf("dungeons") < got.indexOf("worldmap"))
        assertEquals("nothing lost or doubled", (base + "interiorscarry").sorted(), got.sorted())
        val before = order(base - "dungeons")
        assertEquals("every other step keeps its place", before, got - "dungeons")
        assertEquals("the before-Play queue is the same", before.filter { it in beforePlay }, got.filter { it in beforePlay })
    }

    @Test fun theMoveIsPure() {
        assertEquals(listOf("a", "dungeons", "worldmap", "b"), ArtHarvest.dungeonsFirst(listOf("a", "worldmap", "b", "dungeons")) { it })
        assertEquals("already ahead", listOf("dungeons", "worldmap"), ArtHarvest.dungeonsFirst(listOf("dungeons", "worldmap")) { it })
        assertEquals("no world map", listOf("kit", "dungeons"), ArtHarvest.dungeonsFirst(listOf("kit", "dungeons")) { it })
        assertEquals("no dungeon step", listOf("kit", "worldmap"), ArtHarvest.dungeonsFirst(listOf("kit", "worldmap")) { it })
        assertEquals(DungeonAtlasStep.ID, "dungeons")
        assertEquals("worldmap", ArtHarvest.MAPS_FIRST.first())
    }

    @Test fun theRealStepListGoesThroughIt() {
        val a = File(src, "ArtHarvest.kt").readText()
        assertTrue(a.contains("dungeonsFirst(carryAfterMaps(iconsBeforeHomeMap(mapsFirst("))
        assertTrue(a.contains("IndoorCarryStep) { it.id }) { it.id }"))
        assertTrue("the step stays background art", !DungeonAtlasStep.beforePlay)
        assertTrue(File(src, "MapHarvestSteps.kt").readText().contains("DangerStore.AREAS_STEP, DungeonAtlasStep,"))
    }

    // ------------------------------------------------------------------ the list's words before the read

    @Test fun theListSaysWhatItWaitsFor() {
        val fail = "could not build dungeons: Map unreadable"
        // the game is up: the read waits for it to close (any art paused, a step name left over or not)
        assertEquals(W.CLOSE_GAME, DungeonAtlasPane.waitFor(gameActive = true, step = null, artRunning = false, failure = null))
        assertEquals(W.CLOSE_GAME, DungeonAtlasPane.waitFor(true, "dungeons", true, null))
        assertEquals(W.CLOSE_GAME, DungeonAtlasPane.waitFor(true, "worldmap", true, "could not build worldmap: x"))
        // the game is closed and the art runs: it is read now
        assertEquals(W.READING, DungeonAtlasPane.waitFor(false, "dungeons", true, null))
        assertEquals(W.READING, DungeonAtlasPane.waitFor(false, "kit", true, null))
        assertEquals(W.READING, DungeonAtlasPane.waitFor(false, null, true, null))
        assertEquals("running again after a failure", W.READING, DungeonAtlasPane.waitFor(false, "dungeons", true, fail))
        // closed, nothing running: still waits for a game close (the first launch before the game ran)
        assertEquals(W.CLOSE_GAME, DungeonAtlasPane.waitFor(false, null, false, null))
        // its own failure: says so (game up or not); another step's failure does not
        assertEquals(W.FAILED, DungeonAtlasPane.waitFor(true, null, false, fail))
        assertEquals(W.FAILED, DungeonAtlasPane.waitFor(false, null, false, fail))
        assertEquals(W.CLOSE_GAME, DungeonAtlasPane.waitFor(false, null, false, "could not build dungeonsx: y"))
        assertEquals(W.CLOSE_GAME, DungeonAtlasPane.waitFor(false, null, false, "no game files found in /x"))
    }

    @Test fun theWordsArePlainAndTranslated() {
        assertEquals("Dungeons will be ready after the game closes" to "Close WoW once and their names are read from your game files (a few seconds)",
            DungeonAtlasPane.words(DungeonAtlasPane.Wait.CLOSE_GAME))
        assertEquals("Reading the dungeons now" to "Their names come from your game files (a few seconds)",
            DungeonAtlasPane.words(DungeonAtlasPane.Wait.READING))
        assertEquals("The dungeons could not be read" to "They are read again the next time WoW closes",
            DungeonAtlasPane.words(DungeonAtlasPane.Wait.FAILED))
        val p = File(src, "DungeonAtlasPane.kt").readText()
        assertTrue("drawn through Tr", p.contains("c.drawText(fit(tp, Tr.t(title), w - 64f)") && p.contains("c.drawText(fit(dp, Tr.t(why), w - 64f)"))
        assertTrue("from what the app knows", p.contains("waitFor(PlayGate.gameActiveNow(), ArtHarvest.currentStep,"))
        for (l in listOf("es", "fr")) {
            val f = File(src, "../../../../assets/companion/i18n/$l.json")
            val text = f.readText()
            val plain = org.json.JSONObject(text).getJSONObject("plain")
            for (w in DungeonAtlasPane.Wait.values().flatMap { DungeonAtlasPane.words(it).toList() }) {
                assertTrue("$l: $w", plain.optString(w).isNotBlank())
                assertTrue("$l has the line: $w", text.contains("\"$w\": "))
            }
            assertTrue("$l: CRLF only", !text.replace("\r\n", "").contains("\n"))
            assertTrue("$l: the old lines are gone", !text.contains("Dungeons are not ready yet"))
        }
    }

    /** the 1614 Thor read: the "dungeons" stamp had no inputs, so [ArtHarvest.inputsStale] kept it pending and it ran at every close */
    @Test fun theStampCarriesItsInputs() {
        val fp = DungeonAtlasStep.inputsOf("table".toByteArray())
        assertTrue("without inputs the step is stale forever", ArtHarvest.inputsStale(null, fp))
        assertEquals("stamped with them it is not", false, ArtHarvest.inputsStale(fp, fp))
        assertEquals("a new table reads again", true, ArtHarvest.inputsStale(fp, DungeonAtlasStep.inputsOf("table2".toByteArray())))
        val run = File(src, "DungeonAtlasStep.kt").readText().substringAfter("override fun run(")
        assertTrue("run() stamps the same fingerprint", run.contains("job.inputKey = inputsOf(bytes)"))
    }
}
