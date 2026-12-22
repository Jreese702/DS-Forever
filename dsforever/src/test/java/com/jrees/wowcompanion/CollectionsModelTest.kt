package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE COLLECTIONS ROOM, the app's pure half (the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; picks
 * "Own room, all tabs" and "List + details"). The add-on's half is tools/test_collections.py, whose document this is (COLL_DUMP, trimmed).
 */
class CollectionsModelTest {
    private val doc = JSONObject("""{"type":"coll","v":"co1","c":{
        "m":[{"id":77,"n":"Azure Drake","i":132270,"sp":59567,"s":"Vendor: A Vendor","d":"A fine mount."},
             {"id":6,"n":"Brown Horse","i":132226,"sp":458,"f":true},
             {"id":41,"n":"Swift Mistsaber","i":132267,"sp":24252}],
        "ms":{"a":41,"x":[[77,"You can't use that here."]]},
        "p":[{"g":"BattlePet-0-1","n":"Bolt","sn":"Mechanical Squirrel","i":7,"f":true,"lv":1,"s":"Profession: Engineering"},
             {"g":"BattlePet-0-2","n":"Cat","i":8,"lv":1,"s":"Vendor"}],
        "ps":{"a":"BattlePet-0-2","ul":true,"x":[["BattlePet-0-1","This pet is resting."]]},
        "t":{"n":3,"fl":2,"l":[{"id":54452,"n":"Ethereal Portal","i":1001,"f":true,"h":true,"tl":["Use: Summons a portal.","1 hour cooldown"]},
             {"id":44430,"n":"Titanium Seal of Dalaran","i":1002}]},
        "h":{"on":true,"l":[{"id":122349,"n":"Bloodied Arcanite Reaper","i":2001,"h":true,"s":"Vendor: Heirloom Curator"},
             {"id":122350,"n":"Tattered Dreadmist Mantle","i":2002,"s":"Vendor"}]},
        "a":[{"c":1,"n":"Head","k":3,"l":[[502,8020],[500,8000]],"w":[502]}],
        "ctl":{"held":true,"want":true,"n":2},
        "door":{"p4":true,"open":7,"close":8,"pad":{"rows":{"padtab":40,"coll":46}}},
        "keys":{"row":"coll","on":true,"cols":{"sum":0,"fav":1,"rnd":2,"use":3,"km":4,"kp":5,"kt":6,"h0":7,"t0":12,"o0":22,"rp":32}},
        "sel":{"k":"m","id":6},
        "str":{"MOUNTS":"Mounts","PETS":"Pets","TOY_BOX":"Toy Box","HEIRLOOMS":"Heirlooms","WARDROBE":"Appearances"}}}""")

    private fun st() = CollectionsModel.merge(null, doc)!!

    @Test fun theDocumentIsRead() {
        val s = st()
        assertEquals("co1", s.v)
        assertEquals(listOf(77, 6, 41), s.mounts!!.map { it.id })
        assertTrue(s.mounts!![1].fav)
        assertEquals("Vendor: A Vendor", s.mounts!![0].source)
        assertEquals(41, s.ms.active)
        assertEquals("You can't use that here.", s.ms.refused[77])
        assertEquals("Mechanical Squirrel", s.pets!![0].species)
        assertEquals("BattlePet-0-2", s.ps.summoned)
        assertTrue(s.ps.unlocked)
        assertEquals(3, s.toys!!.total); assertEquals(2, s.toys!!.shown)
        assertEquals(listOf("Use: Summons a portal.", "1 hour cooldown"), s.toys!!.list[0].tip)
        assertFalse(s.toys!!.list[1].has)
        assertTrue(s.heir!!.on)
        assertEquals(setOf(502), s.looks!![0].worn)
        assertEquals(CollectionsModel.Look(500, 8000), s.looks!![0].looks[1])
        assertTrue(s.ctl.held && s.ctl.want)
        assertEquals(7, s.door!!.open); assertEquals(8, s.door!!.close)
        assertEquals(PadMapModel.P4_COLL_OPEN, s.door!!.open); assertEquals(PadMapModel.P4_COLL_CLOSE, s.door!!.close)
        assertEquals(CollectionsModel.Sel("m", "6", null), s.sel)
        assertTrue(s.keys!!.on)
    }

    @Test fun aPartLeftOutStaysAndAPartSentReplaces() {
        val s = st()
        val s2 = CollectionsModel.merge(s, JSONObject("""{"type":"coll","c":{"ms":{"a":0,"mtd":true}},"combat":true}"""))!!
        assertEquals(3, s2.mounts!!.size)                       // m not sent: kept
        assertEquals(0, s2.ms.active)
        assertTrue(s2.ms.mounted)
        assertTrue(s2.ms.refused.isEmpty())
        assertTrue(s2.combat)
        assertEquals("co1", s2.v)
        // another type is not ours
        assertEquals(s, CollectionsModel.merge(s, JSONObject("""{"type":"calendar"}""")))
    }

    @Test fun heirloomsShowOnlyWhenTheGameHasTheTab() {
        assertEquals(CollectionsModel.Tab.values().toList(), CollectionsModel.tabs(st()))
        val off = CollectionsModel.merge(st(), JSONObject("""{"type":"coll","c":{"h":{"on":false}}}"""))
        assertFalse(CollectionsModel.Tab.HEIRLOOMS in CollectionsModel.tabs(off))
        assertFalse(CollectionsModel.Tab.HEIRLOOMS in CollectionsModel.tabs(null))
        // L / R wrap over the tabs on show
        assertEquals(CollectionsModel.Tab.LOOKS, CollectionsModel.nextTab(off, CollectionsModel.Tab.TOYS, right = true))
        assertEquals(CollectionsModel.Tab.LOOKS, CollectionsModel.nextTab(off, CollectionsModel.Tab.MOUNTS, right = false))
        assertEquals(CollectionsModel.Tab.MOUNTS, CollectionsModel.nextTab(off, CollectionsModel.Tab.LOOKS, right = true))
    }

    @Test fun theTabsSayTheGamesOwnWords() {
        assertEquals("Toy Box", CollectionsModel.tabWord(st(), CollectionsModel.Tab.TOYS))
        assertEquals("Toys", CollectionsModel.tabWord(null, CollectionsModel.Tab.TOYS))
    }

    @Test fun favoritesOnlyIsTheAppsFilter() {
        val s = st()
        assertEquals(listOf(6), CollectionsModel.mounts(s, favOnly = true).map { it.id })
        assertEquals(listOf("BattlePet-0-1"), CollectionsModel.pets(s, true).map { it.guid })
        assertEquals(listOf(54452), CollectionsModel.toys(s, true).map { it.id })
        assertEquals(3, CollectionsModel.count(s, CollectionsModel.Tab.MOUNTS, false))
        assertEquals("1 favorites", CollectionsModel.note(s, CollectionsModel.Tab.MOUNTS, true))
        assertTrue(CollectionsModel.hasFavFilter(CollectionsModel.Tab.TOYS))
        assertFalse(CollectionsModel.hasFavFilter(CollectionsModel.Tab.LOOKS))
    }

    @Test fun theToyCaveatSaysWhatTheGamesFilterHides() {
        val s = st()
        assertEquals("The game's own toy filter shows 2 of 3. Change it in the game's window.", CollectionsModel.toyFilterLine(s))
        assertEquals("1 of 3 toys", CollectionsModel.note(s, CollectionsModel.Tab.TOYS, false))
        val all = CollectionsModel.merge(s, JSONObject("""{"type":"coll","c":{"t":{"n":2,"fl":2,"l":[]}}}"""))
        assertNull(CollectionsModel.toyFilterLine(all))
    }

    @Test fun theStateLinesAreTheGamesOwn() {
        val s = st()
        val drake = s.mounts!![0]; val sabre = s.mounts!![2]
        assertEquals("You can't use that here.", CollectionsModel.mountLine(s, drake))
        assertTrue(CollectionsModel.mountRefused(s, drake))
        assertEquals("Summoned", CollectionsModel.mountLine(s, sabre))
        assertFalse(CollectionsModel.mountRefused(s, sabre))
        assertEquals("This pet is resting.", CollectionsModel.petLine(s, s.pets!![0]))
        assertEquals("Summoned", CollectionsModel.petLine(s, s.pets!![1]))
        assertNull(CollectionsModel.lookCapLine(s.looks!![0].copy(count = 2)))
        assertEquals("Showing 2 of 300", CollectionsModel.lookCapLine(s.looks!![0].copy(count = 300)))
    }

    /** co4 (2026-12-21): the pets' state as it comes with no pet out: nobody is Summoned any more, and what waited for the part is live */
    @Test fun noPetOutIsAStateToo() {
        fun of(s: CollectionsModel.State?) = CollectionsModel.buttons(s, CollectionsModel.Tab.PETS, false, 1, fight = false).associate { it.label to it.enabled }
        val picked = """"sel":{"k":"p","id":"BattlePet-0-2"}"""
        val out = CollectionsModel.merge(st(), JSONObject("""{"type":"coll","c":{$picked}}"""))
        assertEquals(mapOf("Dismiss" to true, "Favorite" to true, "Random favorite" to true, "Game window" to true), of(out))
        val away = CollectionsModel.merge(out, JSONObject("""{"type":"coll","v":"co4","c":{"ps":{"ul":true,"x":[]}}}"""))!!
        assertNull(away.ps.summoned)
        assertNull(CollectionsModel.petLine(away, away.pets!![1]))
        assertEquals(mapOf("Summon" to true, "Favorite" to true, "Random favorite" to true, "Game window" to true), of(away))
    }

    @Test fun theCursorStepsInListsAndGrids() {
        // a list (one column)
        assertEquals(1, CollectionsModel.step(0, 3, 1, "PADDDOWN"))
        assertNull(CollectionsModel.step(2, 3, 1, "PADDDOWN"))
        assertNull(CollectionsModel.step(0, 3, 1, "PADDUP"))
        assertNull(CollectionsModel.step(1, 3, 1, "PADDRIGHT"))
        // a grid of 6 columns, 8 entries (rows 0-5, 6-7)
        assertEquals(6, CollectionsModel.step(0, 8, 6, "PADDDOWN"))
        assertEquals("down onto a short last row: its last entry", 7, CollectionsModel.step(4, 8, 6, "PADDDOWN"))
        assertNull(CollectionsModel.step(6, 8, 6, "PADDDOWN"))
        assertEquals(5, CollectionsModel.step(4, 8, 6, "PADDRIGHT"))
        assertNull("right from the last column leaves the grid", CollectionsModel.step(5, 8, 6, "PADDRIGHT"))
        assertNull("right from the last entry leaves the grid", CollectionsModel.step(7, 8, 6, "PADDRIGHT"))
        assertNull(CollectionsModel.step(6, 8, 6, "PADDLEFT"))
        assertNull(CollectionsModel.step(0, 0, 6, "PADDDOWN"))
    }

    @Test fun theListScrollsToKeepTheCursorInView() {
        assertEquals(0, CollectionsModel.scrollFor(3, 0, 8, 20))
        assertEquals(3, CollectionsModel.scrollFor(10, 0, 8, 20))
        assertEquals(2, CollectionsModel.scrollFor(2, 5, 8, 20))
        assertEquals(0, CollectionsModel.scrollFor(0, 9, 8, 5))
    }

    @Test fun aBrokenEntryIsDropped() {
        val s = CollectionsModel.merge(null, JSONObject("""{"type":"coll","c":{"m":[{"id":0,"n":"x"},{"id":5},{"id":6,"n":"ok"}]}}"""))
        assertNotNull(s)
        assertEquals(listOf(6), s!!.mounts!!.map { it.id })
    }

    // ---------------------------------------------------------------- co2: the actions

    @Test fun theDoorIsPageFourCodesSevenAndEight() {
        // the user, on the codes: "Legacy gives back 4" - codes 7-10 are this room's (Legacy keeps 6)
        assertEquals(7..10, PadMapModel.PAGE4_CODES["collections"])
        assertEquals(listOf("padtab" to 39, "padtab" to 38, "padtab" to 0, "padtab" to 7), PadMapModel.page4(PadMapModel.P4_COLL_OPEN))
    }

    @Test fun aPickIsTheKindThenThreeDigitsOfTheAddOnsOwnIndex() {
        val s = st()
        // the third mount of the add-on's list (index 2): km, h0+0, t0+0, o0+2
        assertEquals(listOf("coll" to 4, "coll" to 7, "coll" to 12, "coll" to 24), CollectionsModel.pickCells(s, "m", 2))
        assertEquals(listOf("coll" to 6, "coll" to 7 + 2, "coll" to 12 + 4, "coll" to 22 + 9), CollectionsModel.pickCells(s, "t", 249))
        assertNull("past what three digits name", CollectionsModel.pickCells(s, "m", 500))
        val off = s.copy(keys = s.keys!!.copy(on = false))
        assertNull("the row not on: no pick", CollectionsModel.pickCells(off, "m", 0))
        // Favorites only: the shown entry keeps its place in the add-on's list
        assertEquals("6" to 1, CollectionsModel.target(s, CollectionsModel.Tab.MOUNTS, true, 0))
        assertEquals("BattlePet-0-2" to 1, CollectionsModel.target(s, CollectionsModel.Tab.PETS, false, 1))
        assertNull(CollectionsModel.target(s, CollectionsModel.Tab.LOOKS, false, 0))
    }

    @Test fun actionsGoOnlyOnTheEchoedPickAndNeverInAFight() {
        val s = st()                                                       // sel = mount 6 (Brown Horse, index 1)
        val b = CollectionsModel.buttons(s, CollectionsModel.Tab.MOUNTS, false, 1, fight = false)
        assertEquals(listOf("sum", "fav", "rnd", "win"), b.map { it.key })
        assertTrue(b[0].enabled); assertEquals("Summon", b[0].label)
        assertEquals("Unfavorite", b[1].label); assertTrue(b[1].enabled)
        // another mount under the cursor: not echoed yet, its actions wait
        val other = CollectionsModel.buttons(s, CollectionsModel.Tab.MOUNTS, false, 2, fight = false)
        assertFalse(other[0].enabled); assertTrue(other[0].waiting)
        // the mount that is out: Dismiss
        val out = CollectionsModel.merge(s, JSONObject("""{"type":"coll","c":{"sel":{"k":"m","id":41}}}"""))
        assertEquals("Dismiss", CollectionsModel.buttons(out, CollectionsModel.Tab.MOUNTS, false, 2, false)[0].label)
        // the game refuses the drake here: Summon off, even echoed
        val drake = CollectionsModel.merge(s, JSONObject("""{"type":"coll","c":{"sel":{"k":"m","id":77}}}"""))
        assertFalse(CollectionsModel.buttons(drake, CollectionsModel.Tab.MOUNTS, false, 0, false)[0].enabled)
        // a fight: everything but the game's window waits
        val f = CollectionsModel.buttons(s, CollectionsModel.Tab.MOUNTS, false, 1, fight = true)
        assertEquals(listOf(false, false, false, true), f.map { it.enabled })
        assertEquals("coll" to 0, CollectionsModel.actCell(s, "sum"))
    }

    @Test fun useGoesOnlyWhenTheCellHoldsThatToy() {
        val armed = CollectionsModel.merge(st(), JSONObject("""{"type":"coll","c":{"sel":{"k":"t","id":54452,"armed":54452}}}"""))
        val b = CollectionsModel.buttons(armed, CollectionsModel.Tab.TOYS, false, 0, false)
        assertEquals(listOf("use", "fav", "win"), b.map { it.key })
        assertTrue(b[0].enabled)
        val notArmed = CollectionsModel.merge(st(), JSONObject("""{"type":"coll","c":{"sel":{"k":"t","id":54452}}}"""))
        assertFalse(CollectionsModel.buttons(notArmed, CollectionsModel.Tab.TOYS, false, 0, false)[0].enabled)
        // a toy not collected: no Use
        val seal = CollectionsModel.merge(st(), JSONObject("""{"type":"coll","c":{"sel":{"k":"t","id":44430}}}"""))
        assertFalse(CollectionsModel.buttons(seal, CollectionsModel.Tab.TOYS, false, 1, false)[0].enabled)
        // heirlooms and appearances: the game's window only
        assertEquals(listOf("win"), CollectionsModel.buttons(armed, CollectionsModel.Tab.LOOKS, false, 0, false).map { it.key })
    }

    @Test fun aRefusalSaysWhy() {
        fun ack(why: String?) = CollectionsModel.parseAck(JSONObject().put("type", "collack").put("op", "sum").put("ok", false).apply { why?.let { put("why", it) } })!!
        assertEquals("You can't use that here.", CollectionsModel.ackLine(ack("You can't use that here.")))
        assertEquals("After the fight", CollectionsModel.ackLine(ack("combat")))
        assertEquals("Hidden by the game's own mount filter: favorite it in the game's window", CollectionsModel.ackLine(ack("filtered")))
        assertNull(CollectionsModel.ackLine(CollectionsModel.parseAck(JSONObject("""{"type":"collack","op":"sum","ok":true,"id":6}"""))!!))
        assertEquals("6", CollectionsModel.parseAck(JSONObject("""{"type":"collack","op":"sum","ok":true,"id":6}"""))!!.id)
    }

    // ---------------------------------------------------------------- the user's picks: "Add random pet", "Add search"

    @Test fun xOnPetsIsTheGamesRandomFavoritePet() {
        val s = st()
        val b = CollectionsModel.buttons(s, CollectionsModel.Tab.PETS, false, 0, fight = false)
        assertEquals(listOf("sum", "fav", "rp", "win"), b.map { it.key })
        assertEquals("rev_x", b[2].glyph)
        assertTrue("no pick needed (the game picks): on with the row and a favorite pet", b[2].enabled)
        assertEquals("coll" to 32, CollectionsModel.actCell(s, "rp"))
        assertFalse("refused in a fight, as Summon", CollectionsModel.buttons(s, CollectionsModel.Tab.PETS, false, 0, fight = true)[2].enabled)
        val noFav = CollectionsModel.merge(s, JSONObject("""{"type":"coll","c":{"p":[{"g":"BattlePet-0-2","n":"Cat","i":8,"lv":1}]}}"""))
        assertFalse("no favorite pet: nothing to pick from", CollectionsModel.buttons(noFav, CollectionsModel.Tab.PETS, false, 0, false)[2].enabled)
        val locked = CollectionsModel.merge(s, JSONObject("""{"type":"coll","c":{"ps":{"ul":false}}}"""))
        assertFalse("the journal locked", CollectionsModel.buttons(locked, CollectionsModel.Tab.PETS, false, 0, false)[2].enabled)
        assertEquals("The game's pet journal is locked", CollectionsModel.ackLine(CollectionsModel.parseAck(
            JSONObject("""{"type":"collack","op":"rp","ok":false,"id":0,"why":"locked"}"""))!!))
    }

    @Test fun theSearchFiltersByNameAppSideOnly() {
        val s = st()
        assertEquals(listOf(6), CollectionsModel.mounts(s, false, "horse").map { it.id })
        assertEquals(listOf(77, 6, 41), CollectionsModel.mounts(s, false, "  ").map { it.id })
        assertEquals("a pet's species finds it too", listOf("BattlePet-0-1"), CollectionsModel.pets(s, false, "squirrel").map { it.guid })
        assertEquals(listOf(44430), CollectionsModel.toys(s, false, "SEAL").map { it.id })
        assertEquals(listOf(122350), CollectionsModel.heirlooms(s, "mantle").map { it.id })
        assertEquals("with Favorites only too", 0, CollectionsModel.count(s, CollectionsModel.Tab.MOUNTS, true, "mist"))
        assertEquals("1 found", CollectionsModel.note(s, CollectionsModel.Tab.MOUNTS, false, "horse"))
        assertFalse("Appearances has no search box", CollectionsModel.hasSearch(CollectionsModel.Tab.LOOKS))
        // the searched entry keeps its place in the add-on's own list (the pick names it there)
        assertEquals("41" to 2, CollectionsModel.target(s, CollectionsModel.Tab.MOUNTS, false, 0, "mist"))
        val b = CollectionsModel.buttons(s, CollectionsModel.Tab.MOUNTS, false, 0, false, "horse")
        assertTrue("the echoed Brown Horse, found by the search: its actions go", b[0].enabled)
    }
}
