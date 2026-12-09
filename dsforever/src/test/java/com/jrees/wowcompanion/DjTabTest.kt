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
 * feat/dj-pad part two (the user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"; picks: Boss loot,
 * Dungeon quests, Current dungeon first, Mirror DJ's own tabs): the Journal tab's model and controller, off the device - Quests.lua q84's
 * documents into the book, the list and page rows, the cursor's presses. Every dungeon, boss, item and quest here is MADE UP: none of the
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

    @Test fun mirrorsItsPagesInItsOrderAndWords() {
        val b = book()
        assertEquals("its order, the map page left out", listOf("quests", "bosses"), b.pages.map { it.key })
        assertEquals("Quest Pages", b.pages[0].words)
        val none = DjTab.Book().apply { onDoc(header().put("tabs", JSONArray())) }
        assertEquals("none said: ours", listOf("bosses", "quests"), none.pages.map { it.key })
    }

    @Test fun listPutsYourLevelFirst() {
        val b = book()
        val keys = b.listRows().map { it.key }
        assertEquals(listOf("h:fit", "g:2", "h:all", "g:1", "g:3"), keys)
        val here = book(cur = 3, why = "here")
        assertEquals(listOf("h:here", "g:3", "h:fit", "g:2", "h:all", "g:1"), here.listRows().map { it.key })
    }

    @Test fun opensInTheCurrentDungeon() {
        val b = book(cur = 2, why = "here")
        val c = DjTab.Cursor()
        c.enter(b)
        assertEquals("inside: the tab opens in it", 2, c.dg)
        assertEquals("on its first page with rows (its own order: quests)", "quests", c.page)
        assertEquals("q:0", c.sel())
        assertTrue("its tooltips asked", c.asks.any { it is DjTab.Ask.Tips && it.k == 2 })
        c.press("PAD2", b)
        assertEquals("B: the list", 0, c.dg)
        c.enter(b)
        assertEquals("the same set: not again", 0, c.dg)
        val out = book(cur = 2, why = "level")
        val d = DjTab.Cursor(); d.enter(out)
        assertEquals("outside: the list, on the level's dungeon", 0, d.dg)
        assertEquals("g:2", d.sel())
    }

    @Test fun bossLootWalk() {
        val b = book()
        val c = DjTab.Cursor(); c.enter(b)
        c.press("PAD1", b)
        assertEquals(2, c.dg)
        c.press("PADDUP", b); assertTrue("Up from the top: the view row", c.onSub)
        c.press("PADDRIGHT", b); assertEquals("bosses", c.page)
        c.press("PADDDOWN", b); assertFalse(c.onSub)
        assertEquals("b:0", c.sel())
        assertEquals(DjTab.SEE_DROPS to true, DjTab.aWord(b, c))
        c.press("PAD1", b); assertEquals("A: its drops", 0, c.item)
        assertEquals(4001, c.itemNow(b)?.id)
        c.press("PADDDOWN", b); c.press("PADDDOWN", b); assertEquals("held at the last", 1, c.item)
        assertEquals("back", c.bLeads())
        c.press("PAD2", b); assertEquals(-1, c.item)
        c.press("PADDDOWN", b); assertEquals("b:1", c.sel())
        assertEquals("no drops: A greyed", DjTab.SEE_DROPS to false, DjTab.aWord(b, c))
        c.press("PAD1", b); assertEquals(-1, c.item)
        c.press("PADDUP", b); c.press("PADDUP", b); assertTrue(c.onSub)
        assertEquals("Up from the view row: the room's tabs", DjTab.Out.UP_TOP, c.press("PADDUP", b))
    }

    @Test fun questShowsOnMap() {
        val b = book()
        val c = DjTab.Cursor(); c.enter(b)
        c.press("PAD1", b)
        c.toPage("quests", b)
        assertEquals("q:0", c.sel())
        assertEquals(DjTab.SHOW_ON_MAP to true, DjTab.aWord(b, c))
        c.asks.clear()
        c.press("PAD1", b)
        val m = c.asks.filterIsInstance<DjTab.Ask.Map>().single()
        assertEquals(901, m.q.id)
        assertEquals(750.0, m.q.spot!!.wx, 1e-9)
        c.press("PADDRIGHT", b); assertEquals("Right: its rewards", 0, c.item); assertEquals(4101, c.itemNow(b)?.id)
        c.press("PADDLEFT", b); c.press("PADDDOWN", b)
        assertEquals(DjTab.NO_SPOT to false, DjTab.aWord(b, c))
        c.asks.clear(); c.press("PAD1", b); assertTrue("no spot: nothing asked", c.asks.isEmpty())
        val st = b.pageRows(2, "quests").map { (it as DjTab.Row.QuestRow).q.st }
        assertEquals(listOf(2, 0), st)
    }

    @Test fun listAndLeave() {
        val b = book()
        val c = DjTab.Cursor(); c.enter(b)
        assertEquals("first stop is the level's dungeon", "g:2", c.sel())
        assertEquals(DjTab.Out.UP_TOP, c.press("PADDUP", b))
        c.press("PADDDOWN", b); assertEquals("g:1", c.sel())
        assertEquals("home", c.bLeads())
        assertEquals(DjTab.Out.LEAVE, c.press("PAD2", b))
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
        for (f in listOf("DjTab.kt", "DjPane.kt")) {
            val src = java.io.File(srcDir(), f).readText()
            for (bad in listOf("Deadmines", "Wailing Caverns", "Ragefire", "Shadowfang", "ForeverDungeonJournal")) assertFalse("$f: $bad", src.contains(bad))
        }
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
