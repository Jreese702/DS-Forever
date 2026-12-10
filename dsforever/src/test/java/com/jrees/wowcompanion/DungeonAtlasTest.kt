package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * feat/dungeon-atlas THE DUNGEON ATLAS'S MODEL (the user, 2026-12-07: "build our own dungeon atlas ... and then making our own
 * interface for it"): the shipped table parses; the floor follows the subzone; kills tick bosses by name; QuestieDB's quests group by
 * dungeon; the keys step list / page / floors; the room opens on a dungeon the player enters.
 * THE 1613 RUNTIME SPLIT (the user's pick: "Rework the atlas so those names are read from the player's own game files at runtime"):
 * the shipped half has no game name, map or subzone; the names come from the runtime read - here a FIXTURE of it
 * (dungeon-fixtures/runtime.json, written by tools/dungeon_atlas_build.py --fixture from the PC's tables); with no runtime read the
 * atlas is not ready and nothing opens.
 */
class DungeonAtlasTest {
    private fun file(rel: String) = listOf(File("../$rel"), File(rel)).first { it.isFile }
    private val shipped: List<DungeonAtlas.Dungeon> by lazy { DungeonAtlas.parse(file("companion/app/src/main/assets/dungeons/dungeons.json").readText()) }
    private val runtime: DungeonAtlas.Runtime by lazy { DungeonAtlas.Runtime.of(file("dsforever/src/test/resources/dungeon-fixtures/runtime.json").readText())!! }
    private val atlas: DungeonAtlas.Atlas by lazy { DungeonAtlas.resolve(shipped, runtime) }
    private fun run(inst: Int, id: Int?, sub: String?, ev: String = "zone", kills: List<Pair<Int?, String?>> = emptyList()): DungeonAtlas.Run {
        val o = JSONObject().put("type", "dungeon").put("v", "dg2").put("inst", inst).put("sub", sub ?: "").put("ev", ev).put("kn", kills.size)
        if (id != null) o.put("id", id)
        if (kills.isEmpty()) o.put("k", JSONObject())          // the add-on's encoder sends an empty list as {}
        else o.put("k", org.json.JSONArray(kills.map { (e, n) -> JSONObject().apply { if (e != null) put("e", e); if (n != null) put("n", n) } }))
        return DungeonAtlas.Run.of(o)
    }

    @Test fun theShippedTableParses() {
        assertEquals(26, shipped.size)
        assertTrue("the shipped half: no map, no name, no subzone", shipped.all { d -> d.map == 0 && d.name.isEmpty() && d.floors.all { it.sub.isEmpty() } })
        assertTrue("each joins by QuestieDB's zone ids", shipped.all { it.areas.isNotEmpty() })
        assertEquals(26, atlas.dungeons.size)
        val classic = atlas.dungeons.filter { !it.forever }.map { it.map }.toSet()
        assertEquals(setOf(33, 34, 36, 43, 47, 48, 70, 90, 109, 129, 189, 209, 229, 230, 289, 329, 349, 389, 429), classic)
        val dm = atlas.byMap(36)!!
        assertEquals("the name from the runtime read", "Deadmines", dm.name)
        assertTrue(dm.orderKnown && dm.bosses.isNotEmpty())
        val sm = atlas.byMap(189)!!
        assertEquals(4, sm.floors.size)
        assertEquals("a wing's subzones from the runtime read", listOf("Gallery of Treasures", "Athenaeum", "Huntsman's Cloister"), sm.floor("lib")!!.sub)
        assertEquals("one floor shows the dungeon's own name", "Deadmines", dm.floorName(dm.floors[0]))
    }

    /** the shipped file carries none of the runtime-only fields (the zero-art check's ruling: no game-derived data in the APK) */
    @Test fun theShippedFileHasNoRuntimeOnlyField() {
        val o = JSONObject(file("companion/app/src/main/assets/dungeons/dungeons.json").readText())
        assertEquals(2, o.getInt("version"))
        val a = o.getJSONArray("dungeons")
        for (i in 0 until a.length()) {
            val d = a.getJSONObject(i)
            for (k in listOf("map", "area", "areas", "name", "seen")) assertFalse("${d.optString("id")}: $k", d.has(k))
            assertEquals(setOf("id", "qz", "lv", "kind", "floors", "bosses", "bossOrder", "ent", "rares", "objects"), d.keys().asSequence().toSet())
            val f = d.getJSONArray("floors")
            for (j in 0 until f.length()) {
                val fl = f.getJSONObject(j)
                assertFalse("${d.optString("id")}: a floor's subzone names", fl.has("sub"))
                assertTrue(fl.keys().asSequence().all { it in setOf("id", "name", "w") })
            }
        }
        // and no name the runtime read gives (the game's dungeon and subzone names) is in it
        val text = file("companion/app/src/main/assets/dungeons/dungeons.json").readText().substringAfter("\"dungeons\"")
        val names = runtime.byId.values.flatMap { listOf(it.name) + it.floors.values.flatten() }.toSet()
        for (n in names) assertFalse("the game's \"$n\" is not shipped", text.contains("\"$n\""))
    }

    @Test fun noRuntimeReadMeansNotReadyAndNothingOpens() {
        val a = DungeonAtlas.resolve(shipped, null)
        assertFalse(a.ready)
        assertEquals(26, a.shipped)
        assertTrue(a.listed().isEmpty())
        assertNull("the player in the Deadmines: nothing to open", DungeonAtlas.opensOn(a, DungeonAtlas.Run.NONE, run(1, 36, "Mast Room", "enter")))
        assertNull(DungeonAtlas.here(a, run(1, 36, "")))
        // a runtime read from another version is no read
        assertNull(DungeonAtlas.Runtime.of(JSONObject().put("v", 99).put("dungeons", JSONObject())))
        assertNull(DungeonAtlas.Runtime.of("not json"))
    }

    @Test fun theJoinRule() {
        val maps = listOf(DungeonAtlas.MapRow(36, "Deadmines", 1, 0), DungeonAtlas.MapRow(230, "Blackrock Depths", 1, 1584),
            DungeonAtlas.MapRow(0, "Eastern Kingdoms", 0, 0), DungeonAtlas.MapRow(1, "Kalimdor", 0, 0))
        val areaMap = mapOf(1581 to 36, 1477 to 0, 1717 to 1, 10029 to 0)
        assertEquals("an area on a dungeon map", 36, DungeonAtlas.resolveMap(listOf(1581, 10029), maps, areaMap))
        assertEquals("a dungeon map's own area", 230, DungeonAtlas.resolveMap(listOf(1584, 1585), maps, areaMap))
        assertNull("areas on the continents only", DungeonAtlas.resolveMap(listOf(1477, 1717), maps, areaMap))
        val rt = DungeonAtlas.build(shipped.filter { it.id in setOf("dm", "brd", "sm") }, maps, areaMap, emptyMap())
        assertEquals(setOf("dm", "brd"), rt.byId.keys)
        assertEquals(mapOf(36 to "Deadmines", 230 to "Blackrock Depths"), rt.maps)
        val back = DungeonAtlas.Runtime.of(rt.toJson())!!
        assertEquals(230, back.byId["brd"]!!.map)
    }

    /**
     * the device's reader on the PC's own copy of the game's tables (E:/safepath-work/db2, when this PC has it): the Kotlin read
     * (Db2.kt, DungeonAtlasStep's fields) makes the same runtime read as the fixture (the Python build tool's)
     */
    @Test fun theDeviceReaderMakesTheFixture() {
        val dir = File(System.getenv("DA_DB2_DIR") ?: "E:/safepath-work/db2")
        org.junit.Assume.assumeTrue(File(dir, "Map.db2").isFile && File(dir, "AreaTable.db2").isFile && File(dir, "WMOAreaTable.db2").isFile)
        val maps = Db2(File(dir, "Map.db2").readBytes(), "Map").rows(strings = setOf(DungeonAtlasStep.MAP_NAME))
            .map { DungeonAtlas.MapRow(it.id, it.str(DungeonAtlasStep.MAP_NAME), it.int(DungeonAtlasStep.MAP_TYPE), it.int(DungeonAtlasStep.MAP_AREA)) }
        val areaMap = Db2(File(dir, "AreaTable.db2").readBytes(), "AreaTable").rows().associate { it.id to it.int(DungeonAtlasStep.AREA_MAP) }
        val want = shipped.flatMap { d -> d.floors.flatMap { it.keys } }.toSet()
        val wmo = Db2(File(dir, "WMOAreaTable.db2").readBytes(), "WMOAreaTable").rows(strings = setOf(DungeonAtlasStep.WMO_NAME))
            .filter { it.id in want }.associate { it.id to it.str(DungeonAtlasStep.WMO_NAME) }
        val rt = DungeonAtlas.build(shipped, maps, areaMap, wmo)
        assertEquals(runtime.byId.keys, rt.byId.keys)
        for ((id, r) in runtime.byId) {
            assertEquals(id, r.map, rt.byId[id]!!.map)
            assertEquals(id, r.name, rt.byId[id]!!.name)
            assertEquals(id, r.floors, rt.byId[id]!!.floors)
        }
        assertEquals(runtime.maps, rt.maps)
    }

    @Test fun theListShowsTheSeenDungeonsByLevel() {
        val l = atlas.listed()
        assertTrue(l.all { it.seen })
        assertEquals("the lowest first (Forever's Hall of Thanes, 9-16)", "thanes", l.first { it.lv != null }.id)
        assertEquals("then Ragefire Chasm", "rfc", l.filter { !it.forever }.first().id)
        val lows = l.mapNotNull { it.lv?.get(0) }
        assertEquals(lows.sorted(), lows)
        assertTrue("the unknown levels last", l.dropWhile { it.lv != null }.all { it.lv == null })
        assertFalse("a dungeon map not in the table is not listed", l.any { it.map == 2921 })
        val naxx = DungeonAtlas.here(atlas, run(1, 2921, ""))
        assertNotNull("but it is known when the player is in it (its name from the runtime read)", naxx)
        assertEquals("Naxxramas", naxx!!.name)
        assertEquals(naxx, atlas.byId(naxx.id))
    }

    @Test fun theFloorFollowsTheSubzone() {
        val sm = atlas.byMap(189)!!
        val lib = sm.floors.first { it.id == "lib" }
        assertEquals("lib", DungeonAtlas.floorFor(sm, lib.sub.first(), "gy"))
        assertEquals("a subzone no floor names keeps the floor", "arm", DungeonAtlas.floorFor(sm, "Somewhere Else", "arm"))
        assertEquals("no subzone keeps it", "arm", DungeonAtlas.floorFor(sm, "", "arm"))
        assertEquals("no floor yet: the first", "gy", DungeonAtlas.floorFor(sm, null, null))
        assertEquals("case and punctuation do not matter", "lib", DungeonAtlas.floorFor(sm, lib.sub.first().uppercase(), "gy"))
    }

    @Test fun killsTickBossesByName() {
        val dm = atlas.byMap(36)!!
        val r = run(1, 36, "", "kill", listOf(2741 to dm.bosses[0].name, null to dm.bosses[1].name.lowercase()))
        assertTrue(DungeonAtlas.killed(dm.bosses[0], r.kills))
        assertTrue(DungeonAtlas.killed(dm.bosses[1], r.kills))
        assertFalse(DungeonAtlas.killed(dm.bosses[2], r.kills))
        assertEquals(dm.bosses[1].floor, DungeonAtlas.lastKillFloor(dm, r.kills))
    }

    @Test fun theRunReadsBothEmptyShapes() {
        assertTrue(run(1, 36, "Mast Room").kills.isEmpty())
        val r = DungeonAtlas.Run.of(JSONObject("""{"type":"dungeon","inst":1,"id":36,"k":[],"kn":0,"ev":"enter"}"""))
        assertTrue(r.inst && r.kills.isEmpty() && r.id == 36)
        assertFalse(DungeonAtlas.Run.of(JSONObject("""{"type":"dungeon","inst":0}""")).inst)
    }

    @Test fun theRoomOpensOnADungeonThePlayerEnters() {
        val none = DungeonAtlas.Run.NONE
        val inDm = run(1, 36, "Mast Room", "enter")
        assertEquals("dm", DungeonAtlas.opensOn(atlas, none, inDm)?.id)
        assertNull("a zone change inside the same one does not re-open it", DungeonAtlas.opensOn(atlas, inDm, run(1, 36, "Goblin Foundry")))
        assertEquals("another dungeon", "stocks", DungeonAtlas.opensOn(atlas, inDm, run(1, 34, "", "zone"))?.id)
        assertNull("an instance not in the atlas (a battleground)", DungeonAtlas.opensOn(atlas, none, run(1, 489, "", "enter")))
        assertNull("outside", DungeonAtlas.opensOn(atlas, inDm, run(0, null, "Moonbrook", "leave")))
    }

    @Test fun questieQuestsGroupByDungeon() {
        val q = DungeonAtlas.Quests.of(JSONObject("""{"type":"qdbdq","v":"q77","a":{"1581":[[2040,"Underground Assault",20,15],[166,"The Defias Brotherhood",22,14]],"10029":[[166,"The Defias Brotherhood",22,14]],"717":[[386,"What Comes Around...",25,22]],"x":[]}}"""))
        val dm = atlas.byMap(36)!!
        assertEquals(listOf(2040, 166), q.of(dm).map { it.id })
        assertEquals(listOf(386), q.of(atlas.byMap(34)!!).map { it.id })
        assertTrue(DungeonAtlas.Quests.of(JSONObject("""{"type":"qdbdq","a":[]}""")).of(dm).isEmpty())
    }

    @Test fun theKeys() {
        // feat/dungeon-journal: the one Dungeon Journal's keys - Up at the top hands the cursor up (the Quests room's tab row), never wraps
        val n = DungeonAtlas.Nav()
        assertEquals("Up at the top: the room's", DungeonAtlas.Do.Top, n.press("PADDUP", 5, 0))
        assertEquals(0, n.sel)
        n.press("PADDDOWN", 5, 0); n.press("PADDDOWN", 5, 0)
        assertEquals(2, n.sel)
        repeat(5) { n.press("PADDDOWN", 5, 0) }
        assertEquals("the list stops at the last", 4, n.sel)
        n.sel = 0
        assertEquals(DungeonAtlas.Do.Open(0), n.press("PAD1", 5, 0))
        assertEquals(DungeonAtlas.View.PAGE, n.view)
        // the page: 2 bosses then 1 quest
        n.press("PADDDOWN", 5, 3, 2); n.press("PADDDOWN", 5, 3, 2); n.press("PADDDOWN", 5, 3, 2)
        assertEquals("the page's rows stop at the last", 2, n.row)
        assertEquals(DungeonAtlas.Do.Floor(1), n.press("PADRSHOULDER", 5, 3, 2))
        assertEquals(DungeonAtlas.Do.Floor(-1), n.press("PADDLEFT", 5, 3, 2))
        assertEquals(DungeonAtlas.Do.Storey, n.press("PAD3", 5, 3, 2))
        // A on the quest: its card, its buttons walked with Left / Right, A acts
        assertEquals(DungeonAtlas.Do.Pick(2), n.press("PAD1", 5, 3, 2))
        assertEquals(DungeonAtlas.Card.QUEST, n.card)
        n.press("PADDRIGHT", 5, 3, 2, btns = 2); assertEquals(1, n.btn)
        n.press("PADDRIGHT", 5, 3, 2, btns = 2); assertEquals("held at the last button", 1, n.btn)
        assertEquals(DungeonAtlas.Do.Act(1), n.press("PAD1", 5, 3, 2, btns = 2))
        assertEquals("B: the card closes (one level)", DungeonAtlas.Do.Close, n.press("PAD2", 5, 3, 2, btns = 2))
        assertEquals(DungeonAtlas.Card.NONE, n.card)
        // A on a boss: its card, Up / Down walk the loot; B first leaves the loot, then the card
        n.press("PADDUP", 5, 3, 2); n.press("PADDUP", 5, 3, 2)
        assertEquals(0, n.row)
        assertEquals(DungeonAtlas.Do.Pick(0), n.press("PAD1", 5, 3, 2))
        assertEquals(DungeonAtlas.Card.BOSS, n.card)
        n.press("PADDDOWN", 5, 3, 2, items = 2); n.press("PADDDOWN", 5, 3, 2, items = 2); n.press("PADDDOWN", 5, 3, 2, items = 2)
        assertEquals("the loot stops at the last", 1, n.item)
        assertEquals(DungeonAtlas.Do.None, n.press("PAD2", 5, 3, 2, items = 2)); assertEquals(-1, n.item)
        assertEquals(DungeonAtlas.Do.Close, n.press("PAD2", 5, 3, 2, items = 2))
        assertEquals("Up at the page's top: the room's", DungeonAtlas.Do.Top, n.press("PADDUP", 5, 3, 2))
        assertEquals("B: the page back to the list", DungeonAtlas.Do.Back, n.press("PAD2", 5, 3, 2))
        assertEquals(DungeonAtlas.View.LIST, n.view)
        assertEquals("B on the list: the room's (the map / Home)", DungeonAtlas.Do.Leave, n.press("PAD2", 5, 0))
        assertEquals(DungeonAtlas.Do.None, n.press("PAD1", 0, 0))
        // a finger on a row: its card straight away
        n.openOn(1); n.pick(2, 2)
        assertEquals(DungeonAtlas.Card.QUEST, n.card)
    }

    @Test fun floorsStepAndWrap() {
        val sm = atlas.byMap(189)!!
        assertEquals("lib", DungeonAtlas.stepFloor(sm, "gy", 1))
        assertEquals("cath", DungeonAtlas.stepFloor(sm, "gy", -1))
        assertEquals("gy", DungeonAtlas.stepFloor(sm, "cath", 1))
    }

    @Test fun pinsArePlacedOrUnplaced() {
        assertNull(DungeonAtlas.pin("unplaced"))
        assertNull(DungeonAtlas.pin(JSONObject().put("x", 1.0)))
        assertEquals(DungeonAtlas.Pin(1.0, 2.0, null), DungeonAtlas.pin(JSONObject().put("x", 1.0).put("y", 2.0)))
    }

    @Test fun theShippedPinsAreReadAndUnplacedIsNull() {
        val wc = atlas.byMap(43)!!
        assertTrue("the rares come with the table", wc.rares.any { it.name == "Deviate Faerie Dragon" })
        // no position is null (drawn nowhere): placed + unplaced add up
        assertEquals(wc.bosses.size + wc.rares.size + wc.objects.size,
            DungeonAtlas.unplaced(wc) + wc.bosses.count { it.pin != null } + wc.rares.count { it.pin != null } + wc.objects.count { it.pin != null })
    }

    @Test fun theFrameFollowsTheFloorsPlacedPins() {
        val all = doubleArrayOf(900.0, 1100.0, -275.0, -125.0)
        assertTrue("one floor: the whole plan", all.contentEquals(DungeonAtlas.frame(all, listOf(DungeonAtlas.Pin(1000.0, -200.0, null)), 1)))
        assertTrue("no placed pin: the whole plan", all.contentEquals(DungeonAtlas.frame(all, emptyList(), 4)))
        val f = DungeonAtlas.frame(all, listOf(DungeonAtlas.Pin(1060.0, -140.0, null), DungeonAtlas.Pin(1040.0, -160.0, null)), 4)
        assertEquals("at least 160 yards, kept inside the plan", 970.0, f[0], 1e-9)
        assertEquals(1100.0, f[1], 1e-9)
        assertEquals(-275.0 + 45.0, f[2], 1e-9)          // y: -150 +- 80 = [-230, -70] -> [-230, -125]
        assertEquals(-125.0, f[3], 1e-9)
        // the shipped table places SM's bosses (cMaNGOS): start from none placed
        val sm0 = atlas.byMap(189)!!
        val sm = sm0.copy(bosses = sm0.bosses.map { it.copy(pin = null) }, objects = sm0.objects.map { it.copy(pin = null) })
        val placed = sm.copy(bosses = sm.bosses.mapIndexed { i, b -> if (i == 2) b.copy(pin = DungeonAtlas.Pin(1.0, 2.0, 3.0)) else b })
        assertEquals(listOf(DungeonAtlas.Pin(1.0, 2.0, 3.0)), DungeonAtlas.floorPins(placed, placed.bosses[2].floor))
        assertEquals(DungeonAtlas.unplaced(sm) - 1, DungeonAtlas.unplaced(placed))
    }

    @Test fun everyWordIsTranslated() {
        for (l in listOf("es", "fr")) {
            val f = listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
                .first { it.isFile }
            val plain = JSONObject(f.readText()).getJSONObject("plain")
            for (w in DungeonAtlasPane.WORDS) assertTrue("$l: $w", plain.has(w))
        }
    }

    @Test fun dMapRoomDownOpensTheDungeons() {
        val c = MapRoomKeys.Ctx(MapRoomKeys.Region.MAP, zoneView = true, hoverZone = null, hoverQuest = null, listQuest = null,
            hasParent = true, listHasQuests = true)
        assertEquals(MapRoomKeys.Do.Dungeons, MapRoomKeys.press("PADDDOWN", c))
        assertEquals(MapRoomKeys.Do.None, MapRoomKeys.press("PADDUP", c))
    }
}
