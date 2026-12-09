package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1616 THE GAME'S OWN DUNGEON MAPS (the user, 2026-12-08: "I dont understand why we are drawing the dungeon maps at all? Can't we just
 * use the in game map files???", then "Yes, build it"): the shipped recipe is numbers only and whole (tools/dungeon_map_recipe.py);
 * pins land on the right floor (the PC check's cases: the stacked floors told apart by the rooms' boxes, the wings by the rooms' keys,
 * ties kept, nothing guessed); the floor follows the subzone / the wing; the page's choice (game art, still building, none); the step
 * stamps its inputs (the 1615 lesson) and runs right after the world map, as background art (paused while the game runs).
 */
class DungeonMapsTest {
    private fun file(rel: String) = listOf(File("../$rel"), File(rel)).first { it.isFile }
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }
    private val recipeText by lazy { file("companion/app/src/main/assets/${DungeonMaps.ASSET}").readText() }
    private val recipe by lazy { DungeonMaps.parse(recipeText) }
    private val atlas: DungeonAtlas.Atlas by lazy {
        DungeonAtlas.resolve(DungeonAtlas.parse(file("companion/app/src/main/assets/dungeons/dungeons.json").readText()),
            DungeonAtlas.Runtime.of(file("dsforever/src/test/resources/dungeon-fixtures/runtime.json").readText())!!)
    }

    // ------------------------------------------------------------------ the recipe

    @Test fun theShippedRecipeIsWhole() {
        assertEquals("26 Classic dungeons / raids have the game's art", 26, recipe.maps.size)
        assertEquals(68, recipe.all.size)
        assertFalse("Caverns of Time is left out (the join's art is a later dungeon's)", 269 in recipe.maps)
        for ((m, fl) in recipe.maps) for (f in fl) {
            assertEquals("$m ${f.ui}", 1002 to 668, f.w to f.h)
            assertEquals(256, f.tile)
            assertEquals("$m ${f.ui}: a 4 x 3 grid", (0..2).flatMap { r -> (0..3).map { c -> r to c } }.toSet(), f.tiles.map { it.row to it.col }.toSet())
            assertEquals(12, f.tiles.map { it.fid }.toSet().size)
            f.box?.let { b -> assertEquals("$m ${f.ui}: the box is the picture's 3:2", 1.5, (b[2] - b[3]) / (b[0] - b[1]), 0.01) }
            for (r in f.rooms) assertTrue(r[0] <= r[1] && r[2] <= r[3] && r[4] <= r[5])
        }
        assertEquals("every floor kept has its world box (Dire Maul's boxless overview is left out)", 68, recipe.all.count { it.box != null })
        assertEquals("Dire Maul: the game's six grouped floors", listOf(235, 236, 237, 238, 239, 240), recipe.floors(429).map { it.ui })
        assertEquals("Scarlet Monastery: its four wings", listOf(302, 303, 304, 305), recipe.floors(189).map { it.ui })
    }

    /** numbers only (the zero-art check's ruling): no string but our own "about" */
    @Test fun theRecipeCarriesNoGameString() {
        val o = JSONObject(recipeText)
        val strings = ArrayList<String>()
        fun walk(v: Any?, path: String) {
            when (v) {
                is JSONObject -> for (k in v.keys()) { if (k.toIntOrNull() == null && k !in setOf("about", "v", "dungeons", "floors", "ui", "w", "h", "tile", "tiles", "box", "wmo", "g", "hand", "n", "at")) strings += "$path.$k (key)"; walk(v.get(k), "$path.$k") }
                is org.json.JSONArray -> for (i in 0 until v.length()) walk(v.get(i), "$path[$i]")
                is String -> if (path != ".about") strings += path
            }
        }
        walk(o, "")
        assertEquals(emptyList<String>(), strings)
        assertFalse("no texture path either", recipeText.contains(".blp", ignoreCase = true) || recipeText.contains("interface", ignoreCase = true))
    }

    @Test fun aBadRecipeReadsAsNone() {
        assertTrue(DungeonMaps.parse("not json").maps.isEmpty())
        assertTrue(DungeonMaps.parse("""{"dungeons":{"x":{"floors":[]},"5":{"floors":[{"ui":0,"tiles":[[0,0,1]]},{"ui":7,"tiles":[]}]}}}""").maps.isEmpty())
        val one = DungeonMaps.parse("""{"dungeons":{"5":{"floors":[{"ui":7,"tiles":[[0,0,1]],"box":[1,2,3,4]}]}}}""")
        assertNull("an inside-out box is no box", one.floors(5).single().box)
    }

    // ------------------------------------------------------------------ placing

    @Test fun placeMapsTheBoxOntoThePicture() {
        val f = DungeonMaps.Floor(1, 1002, 668, 256, emptyList(), doubleArrayOf(100.0, -50.0, 300.0, 75.0), emptyList(), emptyList())
        assertEquals(listOf(0.0, 0.0), DungeonMaps.place(f, 100.0, 300.0)!!.toList())       // top left: north-most, west-most
        assertEquals(listOf(1.0, 1.0), DungeonMaps.place(f, -50.0, 75.0)!!.toList())
        assertEquals(listOf(0.5, 0.5), DungeonMaps.place(f, 25.0, 187.5)!!.toList())
        assertTrue(DungeonMaps.inBox(f, 0.0, 200.0)); assertFalse(DungeonMaps.inBox(f, 101.0, 200.0))
        assertNull(DungeonMaps.place(DungeonMaps.Floor(2, 1002, 668, 256, emptyList(), null, emptyList(), emptyList()), 0.0, 0.0))
    }

    private fun floorsOf(id: String, boss: String): List<Int> {
        val d = atlas.byId(id)!!
        val b = d.bosses.first { it.name == boss }
        val fl = recipe.floors(d.map)
        return DungeonMaps.pinFloors(fl, b.pin!!.x, b.pin!!.y, b.pin!!.z, b.floor.takeIf { d.floors.size > 1 }) { DungeonMaps.wingsOf(it, d) }
            .map { fl[it].ui }
    }

    /** the PC check (C:/dsf-work/r1645-dmaps-shots/pc): where each boss's pin is drawn */
    @Test fun pinsLandOnTheirFloors() {
        // the Deadmines: the mine, then the cove
        assertEquals(listOf(291), floorsOf("dm", "Rhahk'Zor"))
        assertEquals(listOf(292), floorsOf("dm", "Edwin VanCleef"))
        // Scholomance's stacked floors told apart by the rooms' boxes (the pins' heights)
        assertEquals(listOf(308), floorsOf("scholo", "Jandice Barov"))
        assertEquals(listOf(309), floorsOf("scholo", "Ras Frostwhisper"))
        assertEquals(listOf(307), floorsOf("scholo", "Vectus"))
        // Dire Maul: east, west, north on their own floors
        assertEquals(listOf(240), floorsOf("dire", "Alzzin the Wildshaper"))
        assertEquals(listOf(238), floorsOf("dire", "Immol'thar"))
        assertEquals(listOf(235), floorsOf("dire", "King Gordok"))
        // Scarlet Monastery (Forever's own building: no rooms' boxes): each wing on its floor by the box
        assertEquals(listOf(303), floorsOf("sm", "Arcanist Doan"))
        assertEquals(listOf(305), floorsOf("sm", "High Inquisitor Whitemane"))
        // Blackrock Depths: the box alone
        assertEquals(listOf(243), floorsOf("brd", "Emperor Dagran Thaurissan"))
        // Shadowfang Keep: Arugal at the top
        assertEquals(listOf(315), floorsOf("sfk", "Archmage Arugal"))
        // Lower Blackrock Spire: six floors with one box and no rooms of Forever's: kept on each the wing allows, not guessed
        assertEquals(6, floorsOf("brs", "Highlord Omokk").size)
        assertEquals("an Upper Spire boss: the floors whose rooms name that wing", 2, floorsOf("brs", "General Drakkisath").size)
    }

    /**
     * HAND PLACEMENTS (the user's pick, "Hand-place their pins", for Wailing Caverns and Blackrock Spire): ours beat the computed
     * floors; each Lower Spire boss on ONE floor, the Upper Spire's on none (the art has no floor of it), Wailing Caverns' two that fell
     * off the art on its floor; a boss not listed keeps the computed placement; a changed boss list ignores the table
     */
    @Test fun handPlacementsBeatTheComputedOnes() {
        val brs = atlas.byId("brs")!!
        val fl = recipe.floors(brs.map)
        fun on(d: DungeonAtlas.Dungeon, name: String): List<Int>? {
            val i = d.bosses.indexOfFirst { it.name == name }
            return DungeonMaps.bossFloors(recipe, d, i, recipe.floors(d.map), d.bosses[i].floor.takeIf { d.floors.size > 1 }) { DungeonMaps.wingsOf(it, d) }
                ?.map { recipe.floors(d.map)[it].ui }
        }
        assertEquals(6, fl.size)
        for (b in brs.bosses) {
            val got = on(brs, b.name)!!
            if (b.floor == "lower") assertEquals("${b.name}: one floor", 1, got.size) else assertEquals("${b.name}: Upper Spire, no art", emptyList<Int>(), got)
        }
        assertEquals(listOf(252), on(brs, "Highlord Omokk"))
        assertEquals(listOf(250), on(brs, "War Master Voone"))
        assertEquals(listOf(251), on(brs, "Mother Smolderweb"))
        assertEquals(listOf(254), on(brs, "Halycon"))
        assertEquals(listOf(255), on(brs, "Overlord Wyrmthalak"))
        assertEquals("unplaced in the atlas, placed by hand", listOf(253), on(brs, "Urok Doomhowl"))
        assertEquals("the computed rule alone kept Omokk on all six", 6, floorsOf("brs", "Highlord Omokk").size)
        for (b in brs.bosses) recipe.hand(brs, brs.bosses.indexOf(b))?.takeIf { it.ui > 0 }?.let { h ->
            assertTrue(b.name, h.x in 0.05..0.95 && h.y in 0.05..0.95)
        }
        val wc = atlas.byId("wc")!!
        assertEquals(listOf(279), on(wc, "Lord Pythas"))
        assertEquals(listOf(279), on(wc, "Skum"))
        assertNull("not listed: the computed placement stands", recipe.hand(wc, wc.bosses.indexOfFirst { it.name == "Lord Cobrahn" }))
        assertEquals(listOf(279), on(wc, "Lord Cobrahn"))
        assertNull("no spot and not placed by hand: unplaced", on(wc, "Lady Anacondra"))
        val wcHand = recipe.hand(wc, wc.bosses.indexOfFirst { it.name == "Skum" })!!
        assertEquals(0.619, wcHand.x, 1e-9); assertEquals(0.737, wcHand.y, 1e-9)
        // the computed rule put Skum off the drawn caves (outside the picture's art); ours is on it
        val p = wc.bosses.first { it.name == "Skum" }.pin!!
        assertTrue(DungeonMaps.place(recipe.floors(43)[0], p.x, p.y)!![0] > 0.9)
        // a boss list of another length: the table is not used
        val fewer = brs.copy(bosses = brs.bosses.dropLast(1))
        assertNull(recipe.hand(fewer, 0))
        assertEquals("no other dungeon has hand placements", setOf(43, 229), recipe.hands.keys)
    }

    /** many floors: the tabs shortened, not squeezed (the shared words once above the row) */
    @Test fun longTabsAreShortenedNotSqueezed() {
        assertEquals((1..6).map { "$it" } to "Lower Spire", DungeonAtlasPane.shortTabs((1..6).map { "Lower Spire $it" }).first())
        assertEquals("the shared last word dropped", listOf("Graveyard", "Library", "Armory", "Cathedral") to "",
            DungeonAtlasPane.shortTabs(listOf("Graveyard wing", "Library wing", "Armory wing", "Cathedral wing")).first())
        assertEquals(listOf("1", "2", "3") to null, DungeonAtlasPane.shortTabs(listOf("East wing", "West wing 1", "West wing 2")).single())
        assertEquals(listOf(listOf("1", "2") to "Floor", listOf("1", "2") to null), DungeonAtlasPane.shortTabs(listOf("Floor 1", "Floor 2")))
        assertTrue("numbers are always the last resort", DungeonAtlasPane.shortTabs(listOf("a b", "c b")).last().second == null)
        assertTrue(DungeonAtlasPane.TAB_MIN_TEXT >= 17f)
    }

    @Test fun aBadHandTableIsIgnored() {
        val r = DungeonMaps.parse("""{"dungeons":{"5":{"floors":[{"ui":7,"tiles":[[0,0,1]]}],"hand":{"n":2,"at":[[0,7,0.5,0.5],[1,7,1.5,0.5],[2,-1,0,0],"x"]}}}}""")
        assertTrue(r.hands.isEmpty())
        val ok = DungeonMaps.parse("""{"dungeons":{"5":{"floors":[{"ui":7,"tiles":[[0,0,1]]}],"hand":{"n":2,"at":[[2,0,0,0],[1,7,0.25,0.75]]}}}}""")
        assertEquals(0, ok.hands[5]!!.at[1]!!.ui)
        assertEquals(0.75, ok.hands[5]!!.at[0]!!.y, 1e-9)
    }

    @Test fun aSpotOutsideEveryFloorIsOnNone() {
        val fl = recipe.floors(36)
        assertEquals(emptyList<Int>(), DungeonMaps.pinFloors(fl, 5000.0, 5000.0, 0.0, null) { emptyList() })
        assertEquals(emptyList<Int>(), DungeonMaps.pinFloors(fl, 5000.0, 5000.0, null, null) { emptyList() })
    }

    @Test fun theWingsJoinTheGameFloors() {
        val sm = atlas.byMap(189)!!
        assertEquals(listOf(listOf("gy"), listOf("lib"), listOf("arm"), listOf("cath")), recipe.floors(189).map { DungeonMaps.wingsOf(it, sm) })
        val dm = atlas.byMap(36)!!
        assertTrue("a dungeon of one wing: none named", recipe.floors(36).all { DungeonMaps.wingsOf(it, dm).isEmpty() })
    }

    @Test fun theFloorFollowsTheSubzoneThenTheWing() {
        val sm = atlas.byMap(189)!!
        val fl = recipe.floors(189)
        val w: (DungeonMaps.Floor) -> List<String> = { DungeonMaps.wingsOf(it, sm) }
        val subs = mapOf(303 to listOf("Gallery of Treasures", "Huntsman's Cloister"))
        assertEquals("the subzone a floor's rooms name", 1, DungeonMaps.floorFor(fl, subs, "huntsman's cloister", null, 0, w))
        assertEquals("no subzone known: the wing's floor", 3, DungeonMaps.floorFor(fl, emptyMap(), "somewhere", "cath", 0, w))
        assertEquals("already on the wing's floor: kept", 2, DungeonMaps.floorFor(fl, emptyMap(), null, "arm", 2, w))
        assertEquals("nothing known: kept", 2, DungeonMaps.floorFor(fl, emptyMap(), null, null, 2, w))
    }

    // ------------------------------------------------------------------ what the page shows

    @Test fun thePageDrawsTheGameMapOnlyWhenMade() {
        assertEquals(DungeonMaps.Show.NONE, DungeonMaps.show(recipe, null, 2784))           // a Forever-only dungeon: no game art
        assertEquals(DungeonMaps.Show.BUILDING, DungeonMaps.show(recipe, null, 36))
        assertEquals(DungeonMaps.Show.BUILDING, DungeonMaps.show(recipe, DungeonMaps.Index(setOf(310), emptyMap()), 36))
        assertEquals(DungeonMaps.Show.ART, DungeonMaps.show(recipe, DungeonMaps.Index(setOf(291), emptyMap()), 36))
    }

    @Test fun theIndexRoundTrips() {
        val i = DungeonMaps.Index(setOf(291, 292), mapOf(291 to listOf("Mast Room"), 292 to emptyList()))
        val back = DungeonMaps.Index.of(i.toJson().toString())!!
        assertEquals(setOf(291, 292), back.made)
        assertEquals(listOf("Mast Room"), back.subs[291])
        assertNull(DungeonMaps.Index.of("""{"v":99,"made":[1]}"""))
        assertNull(DungeonMaps.Index.of("nope"))
        val subs = DungeonMaps.subsOf(recipe, mapOf(recipe.floors(189)[1].wmo.first() to " Library ", -1 to "x"))
        assertEquals(listOf("Library"), subs[303])
        assertEquals(emptyList<String>(), subs[302])
    }

    @Test fun theBuildingLineSaysWhatItWaitsFor() {
        val id = DungeonMapStep.ID
        assertEquals(DungeonAtlasPane.ArtWait.WHILE_CLOSED, DungeonAtlasPane.artWait(true, null, null))
        assertEquals(DungeonAtlasPane.ArtWait.WHILE_CLOSED, DungeonAtlasPane.artWait(true, id, null))
        assertEquals(DungeonAtlasPane.ArtWait.MAKING, DungeonAtlasPane.artWait(false, id, null))
        assertEquals(DungeonAtlasPane.ArtWait.WHILE_CLOSED, DungeonAtlasPane.artWait(false, "worldmap", null))
        assertEquals(DungeonAtlasPane.ArtWait.FAILED, DungeonAtlasPane.artWait(false, null, "could not build $id: no dungeon map floor could be read"))
        assertEquals("another step's failure is not ours", DungeonAtlasPane.ArtWait.WHILE_CLOSED, DungeonAtlasPane.artWait(false, null, "could not build worldmap: x"))
        for (w in DungeonAtlasPane.ArtWait.values()) assertTrue(DungeonAtlasPane.artWords(w) in DungeonAtlasPane.WORDS)
    }

    // ------------------------------------------------------------------ the step

    @Test fun theStepStampsTheRecipesFingerprint() {
        val fp = DungeonMaps.fingerprint(recipeText.toByteArray())
        assertTrue("without its inputs the step is stale forever", ArtHarvest.inputsStale(null, fp))
        assertFalse(ArtHarvest.inputsStale(fp, fp))
        assertTrue("a new recipe builds again", ArtHarvest.inputsStale(fp, DungeonMaps.fingerprint((recipeText + " ").toByteArray())))
        val s = File(src, "DungeonMapStep.kt").readText()
        assertTrue("inputs() is the recipe's fingerprint", s.substringAfter("override fun inputs(").substringBefore("override fun run(")
            .contains("DungeonMaps.fingerprint(ctx.assets.open(DungeonMaps.ASSET)"))
        assertTrue("run() stamps the same", s.substringAfter("override fun run(").contains("job.inputKey = DungeonMaps.fingerprint(bytes)"))
        assertFalse("background art", DungeonMapStep.beforePlay)
        assertTrue("never beside the game: only the world map may (PlayGate)", DungeonMapStep.ID != PlayGate.BESIDE_STEP)
        assertEquals("the recipe is the step's own (Job.recipe's name)", DungeonMapStep.ID, DungeonMaps.RECIPE)
    }

    /** ArtHarvest.STEPS' ids as listed before any ordering (MapHarvestSteps puts it after the world map) */
    private val base = listOf("kit", "cast", "icons", "allicons", "worldmap", "dungeonmap", "poiicons", "npcicons", "minimap", "transports",
        "travelicons", "wmominimap", "areas", "dungeons", "terrain", "groundtex", "seamless", "safepathzones", "climb", "interiors")

    @Test fun itRunsAfterTheWorldMapBeforeTheIndoorMaps() {
        val got = ArtHarvest.dungeonMapsAfterWorld(ArtHarvest.dungeonsFirst(ArtHarvest.carryAfterMaps(
            ArtHarvest.iconsBeforeHomeMap(ArtHarvest.mapsFirst(base) { it }) { it }, "interiorscarry") { it }) { it }) { it }
        assertEquals(listOf("kit", "cast", "icons", "dungeons", "worldmap", "dungeonmap", "interiorscarry", "allicons", "minimap", "poiicons",
            "npcicons", "transports", "travelicons", "wmominimap", "areas", "terrain", "groundtex", "seamless", "safepathzones", "climb",
            "interiors"), got)
        assertTrue(got.indexOf("dungeonmap") < got.indexOf("interiorscarry") && got.indexOf("dungeonmap") < got.indexOf("interiors"))
        assertEquals("the dungeon names' read stays first", "dungeons", got[3])
        assertEquals(listOf("a", "worldmap", "dungeonmap", "b"), ArtHarvest.dungeonMapsAfterWorld(listOf("a", "dungeonmap", "worldmap", "b")) { it })
        assertEquals(listOf("kit", "dungeonmap"), ArtHarvest.dungeonMapsAfterWorld(listOf("kit", "dungeonmap")) { it })
        assertEquals(listOf("kit", "worldmap"), ArtHarvest.dungeonMapsAfterWorld(listOf("kit", "worldmap")) { it })
        val a = File(src, "ArtHarvest.kt").readText()
        assertTrue("the real list goes through it", a.contains("dungeonMapsAfterWorld(dungeonsFirst(carryAfterMaps("))
        assertTrue(File(src, "MapHarvestSteps.kt").readText().contains("listOf(WORLD_MAP, DungeonMapStep,"))
    }

    @Test fun theMapRoomReadsTheMapsWhenTheStepIsDone() {
        val h = File(src, "CompanionHost.kt").readText()
        assertTrue(h.contains("if (id == DungeonMapStep.ID) ui.post { if (::worldMapRoom.isInitialized) worldMapRoom.reloadAtlas() }"))
        val v = File(src, "WorldMapRoomView.kt").readText()
        assertTrue(v.contains("dungeons.maps = recipe; dungeons.mapIndex = made"))
    }
}
