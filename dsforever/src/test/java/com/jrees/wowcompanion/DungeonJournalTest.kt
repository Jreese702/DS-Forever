package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE ONE DUNGEON JOURNAL'S JOIN (feat/dungeon-journal; the user, 2026-12-10: "we ned to find a way to ties this together better likd
 * dungeon journal"; their pick "One Dungeon Journal"): the dungeon atlas and the journal add-on's documents as one list, one page's bosses
 * (the atlas's order and pins, the journal's levels and loot) and quests (the journal's and QuestieDB's, each id once). Every dungeon,
 * boss and quest here is MADE UP: none of the third-party add-on's data, none of the shipped table's.
 */
class DungeonJournalTest {
    private fun arr(vararg v: Any?) = JSONArray(v.toList())
    private fun dg(id: String, name: String, lo: Int, hi: Int, bosses: List<String>, areas: List<Int> = listOf(9000 + id.length)) =
        DungeonAtlas.Dungeon(id, 900 + id.length, areas, name, intArrayOf(lo, hi), forever = false, seen = true,
            floors = listOf(DungeonAtlas.Floor("main", "", emptyList())), bosses = bosses.map { DungeonAtlas.Boss(it, "main") },
            orderKnown = true, ent = emptyList())

    private val halls = dg("th", "The Testing Halls", 15, 21, listOf("Gate Warden", "Clockwork Tester", "Last One"), listOf(9101))
    private val spire = dg("cs", "Clockwork Spire", 30, 40, listOf("Spire Boss"))
    private val cave = dg("ec", "Echo Cave", 10, 16, emptyList())
    private val atlas = DungeonAtlas.Atlas(listOf(halls, spire, cave))

    private fun book(): DjTab.Book = DjTab.Book().apply {
        onDoc(JSONObject().put("type", "djt").put("ok", true).put("set", 5).put("cur", 0).put("why", "").put("plv", 18)
            .put("d", arr(arr("Testing Halls", 15, 21, "Under the bench", 2, 2, 136001),
                arr("Clockwork Spire Upper", 34, 40, "Up top", 1, 0, 0),
                arr("Late Keep", 40, 50, "A keep", 1, 0, 0))))
        onDoc(JSONObject().put("type", "djtd").put("set", 5).put("k", 1)
            .put("b", arr(arr("Clockwork Tester", 16, arr(arr(4001, "Gearbox Ring", "Finger", 3, 134001)), 8001, "MadeUpJournal/Pics/7001", 0),
                arr("Journal Only", 17, arr())))
            .put("q", arr(arr(901, "Done Already", 16, "Do the thing", 2, "Both", arr(), ""),
                arr(902, "In The Log", 17, "Do it", 1, "", arr(), ""),
                arr(902, "Twice Sent", 17, "", 1, "", arr(), ""))))
    }
    private val qdb = DungeonAtlas.Quests(mapOf(9101 to listOf(DungeonAtlas.Quest(902, "In The Log", 17, 14), DungeonAtlas.Quest(903, "QuestieDB Only", 18, 15))))

    @Test fun oneListOfBothHalves() {
        val es = DungeonJournal.entries(atlas, book())
        assertEquals("by level; each dungeon once", listOf("Echo Cave", "The Testing Halls", "Clockwork Spire Upper", "Late Keep"), es.map { it.name })
        val th = es[1]
        assertEquals("joined by name (\"The\" and case aside)", "th", th.atlas?.id); assertEquals(1, th.dj?.k)
        assertEquals("the journal's icon", 136001, th.icon)
        assertEquals("a wing joins its dungeon", "cs", es[2].atlas?.id)
        assertFalse("the joined atlas dungeon is not listed alone", es.any { it.dj == null && it.atlas?.id == "cs" })
        assertNull("the journal's only", es[3].atlas); assertEquals("40-50", es[3].levels())
        assertNull("the atlas's only", es[0].dj); assertEquals(0, es[0].icon); assertEquals("10-16", es[0].levels())
        assertEquals("without the journal: the atlas alone", listOf("ec", "th", "cs"), DungeonJournal.entries(atlas, DjTab.Book()).map { it.atlas?.id })
        assertEquals(listOf("dj:testinghalls", "at:ec"), listOf(th.key, es[0].key))
    }

    @Test fun hereThenYourLevelThenAll() {
        val es = DungeonJournal.entries(atlas, book())
        val rows = DungeonJournal.rows(es, es[3].key, 18)
        assertEquals(listOf("h:here", "dj:latekeep", "h:fit", "dj:testinghalls", "h:all", "at:ec", "dj:clockworkspireupper"), rows.map { it.key })
        assertTrue((rows[1] as DungeonJournal.Row.Dg).here)
        assertEquals(1, (rows[2] as DungeonJournal.Row.Head).count)
        assertEquals("no section fits: no heading at all", listOf("at:ec", "dj:testinghalls", "dj:clockworkspireupper", "dj:latekeep"),
            DungeonJournal.rows(es, null, 70).map { it.key })
    }

    @Test fun bossesInTheAtlasOrderWithTheJournalsLoot() {
        val b = book()
        val e = DungeonJournal.entries(atlas, b).first { it.atlas?.id == "th" }
        val bs = DungeonJournal.bosses(e, b)
        assertEquals(listOf("Gate Warden", "Clockwork Tester", "Last One", "Journal Only"), bs.map { it.name })
        assertEquals("each with its pin's place", listOf(0, 1, 2, -1), bs.map { it.at })
        assertEquals(16, bs[1].level); assertEquals(134001, bs[1].drops[0].icon); assertEquals("MadeUpJournal/Pics/7001", bs[1].dj?.portrait)
        assertNull("no journal boss of its name", bs[0].dj); assertTrue(bs[0].drops.isEmpty())
        // a journal-only dungeon: its bosses in its order, no pins
        val keep = DungeonJournal.entries(atlas, b).first { it.atlas == null }
        assertTrue(DungeonJournal.bosses(keep, b).all { it.at == -1 })
    }

    @Test fun questsOfBothEachIdOnce() {
        val b = book()
        val e = DungeonJournal.entries(atlas, b).first { it.atlas?.id == "th" }
        val qs = DungeonJournal.quests(e, b, qdb)
        assertEquals("the journal's, then QuestieDB's it lacks; 902 once", listOf(901, 902, 903), qs.map { it.id })
        assertEquals("QuestieDB's minimum level on the journal's quest", 14, qs[1].min)
        assertEquals("Do it", qs[1].dj?.objective)
        assertNull("QuestieDB's only: no journal half", qs[2].dj); assertEquals(15, qs[2].min)
        // without the journal: QuestieDB's alone
        assertEquals(listOf(902, 903), DungeonJournal.quests(DungeonJournal.Entry(halls, null), DjTab.Book(), qdb).map { it.id })
    }

    @Test fun theAtlasDungeonFindsItsJournalDungeon() {
        val b = book()
        assertEquals(1, DungeonJournal.djOf(halls, b)?.k)
        assertEquals("its wing", 2, DungeonJournal.djOf(spire, b)?.k)
        assertNull(DungeonJournal.djOf(cave, b))
    }

    @Test fun theWordsHaveEsAndFr() {
        val dir = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "companion/app/src/main/assets/companion/i18n") }.first { it.isDirectory }
        val es = JSONObject(java.io.File(dir, "es.json").readText()).getJSONObject("plain")
        val fr = JSONObject(java.io.File(dir, "fr.json").readText()).getJSONObject("plain")
        for (w in listOf(DungeonJournal.HERE, DungeonJournal.FOR_LEVEL, DungeonJournal.ALL)) { assertTrue("es: $w", es.has(w)); assertTrue("fr: $w", fr.has(w)) }
    }
}
