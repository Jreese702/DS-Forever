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
        "door":{"row":"aurapick","open":2,"close":3,"pad":{"rows":{"aurapick":42}}},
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
        assertEquals(2, s.door!!.open); assertEquals(3, s.door!!.close); assertEquals("aurapick", s.door!!.row)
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
}
