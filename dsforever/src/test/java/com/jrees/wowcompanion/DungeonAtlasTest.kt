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
 */
class DungeonAtlasTest {
    private val atlas: DungeonAtlas.Atlas by lazy {
        val f = listOf(File("../companion/app/src/main/assets/dungeons/dungeons.json"), File("companion/app/src/main/assets/dungeons/dungeons.json"))
            .first { it.isFile }
        DungeonAtlas.parse(f.readText())
    }
    private fun run(inst: Int, id: Int?, sub: String?, ev: String = "zone", kills: List<Pair<Int?, String?>> = emptyList()): DungeonAtlas.Run {
        val o = JSONObject().put("type", "dungeon").put("v", "dg1").put("inst", inst).put("sub", sub ?: "").put("ev", ev).put("kn", kills.size)
        if (id != null) o.put("id", id)
        if (kills.isEmpty()) o.put("k", JSONObject())          // the add-on's encoder sends an empty list as {}
        else o.put("k", org.json.JSONArray(kills.map { (e, n) -> JSONObject().apply { if (e != null) put("e", e); if (n != null) put("n", n) } }))
        return DungeonAtlas.Run.of(o)
    }

    @Test fun theShippedTableParses() {
        assertTrue(atlas.dungeons.size >= 28)
        val classic = atlas.dungeons.filter { !it.forever }.map { it.map }.toSet()
        assertEquals(setOf(33, 34, 36, 43, 47, 48, 70, 90, 109, 129, 189, 209, 229, 230, 289, 329, 349, 389, 429), classic)
        val dm = atlas.byMap(36)!!
        assertEquals("The Deadmines", dm.name)
        assertTrue(dm.orderKnown && dm.bosses.isNotEmpty())
        assertEquals(4, atlas.byMap(189)!!.floors.size)
    }

    @Test fun theListShowsTheSeenDungeonsByLevel() {
        val l = atlas.listed()
        assertTrue(l.all { it.seen })
        assertEquals("the lowest first (Forever's Hall of Thanes, 9-16)", "The Hall of Thanes", l.first { it.lv != null }.name)
        assertEquals("then Ragefire Chasm", "Ragefire Chasm", l.filter { !it.forever }.first().name)
        val lows = l.mapNotNull { it.lv?.get(0) }
        assertEquals(lows.sorted(), lows)
        assertTrue("the unknown levels last", l.dropWhile { it.lv != null }.all { it.lv == null })
        assertFalse("an unconfirmed Forever dungeon is not listed", l.any { it.id == "naxx5" })
        assertNotNull("but it is known when the player is in it", DungeonAtlas.here(atlas, run(1, 2921, "")))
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
        assertEquals("The Deadmines", DungeonAtlas.opensOn(atlas, none, inDm)?.name)
        assertNull("a zone change inside the same one does not re-open it", DungeonAtlas.opensOn(atlas, inDm, run(1, 36, "Goblin Foundry")))
        assertEquals("another dungeon", "The Stockade", DungeonAtlas.opensOn(atlas, inDm, run(1, 34, "", "zone"))?.name)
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
        val n = DungeonAtlas.Nav()
        assertEquals(DungeonAtlas.Do.None, n.press("PADDUP", 5, 0))
        assertEquals("up wraps to the last", 4, n.sel)
        n.press("PADDDOWN", 5, 0)
        assertEquals(0, n.sel)
        assertEquals(DungeonAtlas.Do.Open(0), n.press("PAD1", 5, 0))
        assertEquals(DungeonAtlas.View.PAGE, n.view)
        n.press("PADDDOWN", 5, 3); n.press("PADDDOWN", 5, 3); n.press("PADDDOWN", 5, 3)
        assertEquals("the page's rows stop at the last", 2, n.row)
        assertEquals(DungeonAtlas.Do.Floor(1), n.press("PADRSHOULDER", 5, 3))
        assertEquals(DungeonAtlas.Do.Floor(-1), n.press("PADLSHOULDER", 5, 3))
        assertEquals(DungeonAtlas.Do.Storey, n.press("PAD3", 5, 3))
        assertEquals("B: the page back to the list", DungeonAtlas.Do.Back, n.press("PAD2", 5, 3))
        assertEquals(DungeonAtlas.View.LIST, n.view)
        assertEquals("B on the list: the map", DungeonAtlas.Do.Leave, n.press("PAD2", 5, 0))
        assertEquals(DungeonAtlas.Do.None, n.press("PAD1", 0, 0))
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
