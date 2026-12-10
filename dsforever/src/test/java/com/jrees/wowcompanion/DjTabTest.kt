package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * feat/dj-pad part two (the user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"), then
 * feat/dungeon-journal (2026-12-10: the one Dungeon Journal; its keys and rows: DungeonJournalTest / DungeonAtlasTest.theKeys): the
 * journal add-on's documents into the book, off the device - Quests.lua q84 / q85's header and pages, the pictures' fields, our words. Every dungeon, boss, item and quest here is MADE UP: none of the
 * third-party add-on's data.
 */
class DjTabTest {
    private fun arr(vararg v: Any?) = JSONArray(v.toList())
    private fun header(set: Int = 7001, cur: Int = 0, why: String = "", plv: Int = 18, ok: Boolean = true): JSONObject =
        if (!ok) JSONObject().put("type", "djt").put("ok", false) else
        JSONObject().put("type", "djt").put("ok", true).put("set", set).put("n", 3).put("cur", cur).put("why", why).put("plv", plv)
            .put("tabs", arr(arr("map", "Map Page"), arr("quests", "Quest Pages"), arr("bosses", "Boss Pages")))
            .put("d", arr(arr("Early Cave", 10, 16, "A cave", 0, 0), arr("Testing Halls", 15, 21, "Under the bench", 2, 2), arr("Late Keep", 40, 50, "A keep", 1, 0)))
    private fun page(set: Int = 7001, k: Int = 2): JSONObject = JSONObject().put("type", "djtd").put("set", set).put("k", k)
        .put("b", arr(arr("Clockwork Tester", 16, arr(arr(4001, "Gearbox Ring", "Finger", 3), arr(4002, "Spring Boots", "Feet", 2))),
            arr("Empty Boss", 0, arr())))
        .put("q", arr(arr(901, "Done Already", 16, "Do the thing", 2, "Both", arr(arr(4101, "Made-up Cloak", 3)), "Choose one",
                JSONObject().put("m", 1429).put("x", 0.5).put("y", 0.25).put("c", 0).put("wx", 750.0).put("wy", 1000.0).put("t", "By the gate")),
            arr(902, "No Spot", 17, "Later", 0, "", arr(), "")))

    private fun book(cur: Int = 0, why: String = ""): DjTab.Book = DjTab.Book().apply {
        onDoc(header(cur = cur, why = why)); onDoc(page()); onDoc(page(k = 1).put("b", arr()).put("q", arr()))
    }

    @Test fun noTabWithoutTheAddOn() {
        val b = DjTab.Book()
        assertFalse(b.shows())
        assertTrue(b.onDoc(header(ok = false)))
        assertFalse("not installed: no tab", b.shows())
        assertFalse("not ours", b.onDoc(JSONObject().put("type", "qie")))
        b.onDoc(header()); assertTrue(b.shows())
        b.onDoc(header(ok = false)); assertFalse("gone again: no tab", b.shows())
    }

    @Test fun readsTheHeaderAndPages() {
        val b = book(cur = 2, why = "here")
        assertEquals(listOf("Early Cave", "Testing Halls", "Late Keep"), b.dungeons.map { it.name })
        assertEquals(DjTab.Dungeon(2, "Testing Halls", 15, 21, "Under the bench", 2, 2, 0), b.dungeon(2))
        assertEquals(2, b.cur); assertEquals("here", b.why); assertEquals(18, b.plv)
        assertTrue(b.dungeon(2)!!.fits(18)); assertFalse(b.dungeon(3)!!.fits(18))
        val d = b.detail(2)!!
        assertEquals("Clockwork Tester", d.bosses[0].name); assertEquals(16, d.bosses[0].lv)
        assertEquals(DjTab.Item(4001, "Gearbox Ring", "Finger", 3), d.bosses[0].drops[0])
        val q = d.quests[0]
        assertEquals(901, q.id); assertEquals(2, q.st); assertEquals(750.0, q.spot!!.wx, 1e-9); assertEquals("By the gate", q.spot!!.words)
        assertEquals(DjTab.Item(4101, "Made-up Cloak", "", 3), q.rewards[0])
        assertNull("no spot sent: none", d.quests[1].spot)
        assertFalse(DjTab.pinnable(d.quests[1].spot)); assertTrue(DjTab.pinnable(q.spot))
    }

    @Test fun q85ThePictures() {
        // feat/dungeon-journal (the user, 2026-12-10: "it needs their pictures"): the dungeon's icon, the items' icons, the boss's npc id,
        // its portrait path (the add-on's own, under AddOns) or a game icon; older documents (q84) read as before, nothing pictured
        val b = DjTab.Book()
        b.onDoc(header().put("d", arr(arr("Testing Halls", 15, 21, "Under the bench", 2, 1, 136001))))
        b.onDoc(JSONObject().put("type", "djtd").put("set", 7001).put("k", 1)
            .put("b", arr(arr("Clockwork Tester", 16, arr(arr(4001, "Gearbox Ring", "Finger", 3, 134001)), 8001, "MadeUpJournal/Pics/7001", 0),
                arr("Chest", 0, arr(), 0, "", 135000), arr("Old Row", 0, arr()), arr("Bad Path", 0, arr(), 0, false, 0)))
            .put("q", arr(arr(901, "Done Already", 16, "Do the thing", 2, "Both", arr(arr(4101, "Made-up Cloak", 3, 134101)), "", JSONObject.NULL))))
        assertEquals(136001, b.dungeon(1)!!.icon)
        val bs = b.detail(1)!!.bosses
        assertEquals(DjTab.Boss("Clockwork Tester", 16, listOf(DjTab.Item(4001, "Gearbox Ring", "Finger", 3, 134001)), 8001, "MadeUpJournal/Pics/7001", 0), bs[0])
        assertEquals("a game icon instead", 135000, bs[1].pic); assertEquals("", bs[1].portrait)
        assertEquals("a q84 row: nothing pictured", DjTab.Boss("Old Row", 0, emptyList()), bs[2])
        assertEquals("not a path: none", "", bs[3].portrait)
        assertEquals(134101, b.detail(1)!!.quests[0].rewards[0].icon)
        assertEquals("a q84 dungeon row: no icon", 0, book().dungeon(1)!!.icon)
    }

    @Test fun aNewSetDropsOldPages() {
        val b = book()
        assertNotNull(b.detail(2))
        b.onDoc(header(set = 7002))
        assertNull("a new set: the old pages gone", b.detail(2))
        b.onDoc(page(set = 7001))
        assertNull("an old set's page: ignored", b.detail(2))
        b.onDoc(page(set = 7002)); assertNotNull(b.detail(2))
    }

    @Test fun tipColumns() {
        assertEquals(16 to 28, DjTab.tipCols(1))
        assertEquals(16 to 39, DjTab.tipCols(12))
        assertEquals(17 to 28, DjTab.tipCols(13))
        assertEquals(19 to 39, DjTab.tipCols(48))
        assertNull(DjTab.tipCols(49)); assertNull(DjTab.tipCols(0))
    }

    @Test fun ourWordsHaveEsAndFrAndAreTerse() {
        val es = JSONObject(java.io.File(i18nDir(), "es.json").readText()); val fr = JSONObject(java.io.File(i18nDir(), "fr.json").readText())
        for (w in DjTab.WORDS) {
            assertTrue("es: $w", es.getJSONObject("plain").has(w)); assertTrue("fr: $w", fr.getJSONObject("plain").has(w))
            assertTrue("terse: $w", w.split(" ").size <= 6)
        }
        for (t in DjTab.TEMPLATES) { assertTrue("es: $t", es.getJSONObject("templates").has(t)); assertTrue("fr: $t", fr.getJSONObject("templates").has(t)) }
        assertTrue("CRLF kept", java.io.File(i18nDir(), "fr.json").readText().contains("\"Journal\": "))
        assertFalse("no LF-only line", java.io.File(i18nDir(), "es.json").readText().replace("\r\n", "").contains("\n"))
    }

    @Test fun noJournalDataShipped() {
        // nothing of the third-party add-on in the APK: the model has no table of dungeons, only what the add-on sends at runtime
        for (f in listOf("DjTab.kt", "DungeonJournal.kt")) {
            val src = java.io.File(srcDir(), f).readText()
            for (bad in listOf("Deadmines", "Wailing Caverns", "Ragefire", "Shadowfang", "ForeverDungeonJournal")) assertFalse("$f: $bad", src.contains(bad))
        }
        // the pictures: read from the player's install by the add-on's own paths (q85), never a name of its folder or its art in our code
        for (f in listOf("DjPortraits.kt", "DungeonAtlasPane.kt", "TgaFile.kt")) assertFalse(f, java.io.File(srcDir(), f).readText().contains("ForeverDungeonJournal"))
        assertFalse("the old pane is gone", java.io.File(srcDir(), "DjPane.kt").exists())
    }

    private fun i18nDir(): java.io.File {
        var d: java.io.File? = java.io.File("").absoluteFile
        while (d != null) {
            val f = java.io.File(d, "companion/app/src/main/assets/companion/i18n")
            if (f.isDirectory) return f
            d = d.parentFile
        }
        error("no i18n dir")
    }
    private fun srcDir(): java.io.File = listOf(java.io.File("../companion/app/src/main/java/com/jrees/wowcompanion"),
        java.io.File("companion/app/src/main/java/com/jrees/wowcompanion")).first { it.isDirectory }
}
