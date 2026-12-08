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
 * feat/questie-tab (the user, 2026-12-08: "I want to add a tab to the quests room for questie where I can veiw the quest chains and my
 * complete quests and stuff"; picks: Quest chains, Completed quests, Available here, Zone progress): the Questie tab's model and
 * controller, off the device - Quests.lua q83's documents into the book, the four views' rows, the cursor's presses.
 */
class QuestieTabTest {
    private fun arr(vararg v: Any?) = JSONArray(v.toList())
    private fun header(set: Int = 1001, n: Int = 1, c: Int = 1) = JSONObject().put("type", "qie").put("ok", true).put("set", set).put("n", n).put("c", c)
        .put("t", 4).put("hm", 1429).put("hn", "Elwynn Forest")
        .put("z", arr(arr(12, 3, 5, 6, 1429), arr(40, 0, 2, 11, 1436)))
        .put("zn", JSONObject().put("12", "Elwynn Forest").put("40", "Westfall"))
    private fun done(set: Int = 1001, p: Int = 1) = JSONObject().put("type", "qiedone").put("set", set).put("p", p)
        .put("q", arr(arr(7, "Kobold Camp Cleanup", 12, 3, 1), arr(15, "Investigate Echo Ridge", 12, 5, 1), arr(33, "Wolves Across the Border", 12, 6, 0),
            arr(500, "A Mage's Lesson", 0, 10, 0)))
    private fun chains(set: Int = 1001, p: Int = 1) = JSONObject().put("type", "qiechain").put("set", set).put("p", p)
        .put("c", arr(arr(arr(7, "Kobold Camp Cleanup", 3, 2), arr(15, "Investigate Echo Ridge", 5, 2), arr(46, "Bounty on Murlocs", 8, 1), arr(47, "Gold Dust Exchange", 9, 0)),
            arr(arr(109, "Report to Gryan Stoutmantle", 10, 0), arr(110, "The People's Militia", 12, 0)),
            arr(arr(1, "Done One", 2, 2), arr(2, "Done Two", 3, 2))))
    private fun avail() = JSONObject().put("type", "qdbavail").put("m", 1429).put("set", 5)
        .put("q", arr(JSONObject().put("i", 109).put("n", "Report to Gryan Stoutmantle").put("lv", 10).put("x", 0.4).put("y", 0.6).put("f", 0).put("g", 234).put("gn", "Gryan Stoutmantle"),
            JSONObject().put("i", 88).put("n", "Princess Must Die!").put("lv", 7).put("x", 0.1).put("y", 0.2).put("f", 1),
            JSONObject().put("i", 7001).put("n", "Lunar Festival").put("lv", 10).put("x", 0.1).put("y", 0.2).put("f", 8)))

    private fun book(): QuestieTab.Book = QuestieTab.Book().also { it.onDoc(header()); it.onDoc(done()); it.onDoc(chains()); it.onDoc(avail()) }

    @Test fun shownOnlyWithQuestieDb() {
        val b = QuestieTab.Book()
        assertFalse("never heard: no tab", b.shows())
        b.onDoc(JSONObject().put("type", "qie").put("ok", true).put("set", 0).put("st", "indexing"))
        assertTrue(b.shows()); assertTrue("reading QuestieDB", b.reading)
        b.onDoc(header())
        assertFalse(b.reading)
        b.onDoc(JSONObject().put("type", "qie").put("ok", false))
        assertFalse("QuestieDB gone (a reload without it): no tab", b.shows())
        assertTrue(b.completed().isEmpty())
        assertFalse(b.onDoc(JSONObject().put("type", "quests")))
    }

    @Test fun pagesOfOneSet() {
        val b = QuestieTab.Book()
        b.onDoc(header(n = 2))
        b.onDoc(done(p = 2))
        assertFalse("a page short", b.complete())
        b.onDoc(done(p = 1)); b.onDoc(chains())
        assertTrue(b.complete())
        assertEquals(8, b.completed().size)
        // a page of an older set is left out; a newer set's page starts it (its header lost)
        b.onDoc(done(set = 900, p = 1))
        assertEquals(8, b.completed().size)
        b.onDoc(done(set = 1002, p = 1))
        assertEquals(1002, b.set); assertEquals(4, b.completed().size)
        // an older header replayed late never takes the book back
        b.onDoc(header(set = 1001))
        assertEquals(1002, b.set)
    }

    @Test fun theFourViews() {
        val b = book()
        val ch = b.rows(QuestieTab.View.CHAINS)
        assertEquals(listOf("ch:0", "c:1", "ch:1", "c:2", "ch:3", "c:3"), ch.map { it.key })
        val log = ch[1] as QuestieTab.Row.ChainRow
        assertEquals("the current step lit: the log's", 3, log.at); assertEquals("Bounty on Murlocs", log.title)
        assertEquals("can start here", 1, (ch[3] as QuestieTab.Row.ChainRow).at)
        assertEquals("finished: on its last step", 2, (ch[5] as QuestieTab.Row.ChainRow).at)
        val dn = b.rows(QuestieTab.View.DONE)
        assertEquals(listOf("dz:12", "d:7", "d:15", "d:33", "dz:0", "d:500"), dn.map { it.key })
        assertEquals("Elwynn Forest", (dn[0] as QuestieTab.Row.Head).words); assertEquals(3, (dn[0] as QuestieTab.Row.Head).count)
        assertEquals(QuestieTab.OTHER, (dn[4] as QuestieTab.Row.Head).words)
        val here = b.rows(QuestieTab.View.HERE)
        assertEquals("a holiday's quest left out; by level", listOf("h:88", "h:109"), here.map { it.key })
        assertEquals(2, (here[1] as QuestieTab.Row.HereRow).chain); assertEquals("Gryan Stoutmantle", (here[1] as QuestieTab.Row.HereRow).q.giver)
        val zs = b.rows(QuestieTab.View.ZONES)
        assertEquals(listOf("z:12", "z:40"), zs.map { it.key })
        assertTrue("the player's zone", (zs[0] as QuestieTab.Row.ZoneRow).here); assertEquals(3, (zs[0] as QuestieTab.Row.ZoneRow).z.done)
        assertEquals(4, QuestieTab.count(b, QuestieTab.View.DONE)); assertEquals(2, QuestieTab.count(b, QuestieTab.View.HERE))
        assertNull(QuestieTab.count(b, QuestieTab.View.CHAINS))
    }

    @Test fun theController() {
        val b = book()
        val c = QuestieTab.Cursor()
        c.enter(b)
        assertEquals(QuestieTab.View.CHAINS, c.view); assertEquals("c:1", c.sel(QuestieTab.View.CHAINS)); assertFalse(c.onSub)
        assertEquals(QuestieTab.LOOK_STEPS to true, QuestieTab.aWord(b, c))
        // A looks at the steps, on the current one; Down walks them; B back
        assertEquals(QuestieTab.Out.NONE, c.press("PAD1", b)); assertTrue(c.inSteps); assertEquals(2, c.step)
        assertEquals("back", c.bLeads())
        c.press("PADDDOWN", b); c.press("PADDDOWN", b); assertEquals("held at the end", 3, c.step)
        c.press("PAD2", b); assertFalse(c.inSteps); assertEquals("home", c.bLeads())
        // Down along the list, Up past its top onto the view row, Up again onto the room's row
        c.press("PADDDOWN", b); assertEquals("c:2", c.sel(QuestieTab.View.CHAINS))
        c.press("PADDUP", b); c.press("PADDUP", b); assertTrue(c.onSub)
        assertEquals(QuestieTab.Out.UP_TOP, c.press("PADDUP", b))
        assertNull("no A on the view row", QuestieTab.aWord(b, c))
        // Left at the first view: nothing; Right opens the next ones, no wrap
        c.press("PADDLEFT", b); assertEquals(QuestieTab.View.CHAINS, c.view)
        c.press("PADDRIGHT", b); assertEquals(QuestieTab.View.DONE, c.view)
        c.press("PADDRIGHT", b); c.press("PADDRIGHT", b); c.press("PADDRIGHT", b); assertEquals(QuestieTab.View.ZONES, c.view)
        // a zone: A shows its completed quests
        c.press("PADDDOWN", b); assertFalse(c.onSub); assertEquals("z:12", c.sel(QuestieTab.View.ZONES))
        assertEquals(QuestieTab.SHOW_QUESTS to true, QuestieTab.aWord(b, c))
        c.press("PAD1", b); assertEquals(QuestieTab.View.DONE, c.view); assertEquals("d:7", c.sel(QuestieTab.View.DONE))
        // a completed quest: A shows its chain, on its own step
        c.press("PADDDOWN", b); assertEquals("d:15", c.sel(QuestieTab.View.DONE))
        c.press("PAD1", b); assertEquals(QuestieTab.View.CHAINS, c.view); assertTrue(c.inSteps); assertEquals(1, c.step)
        // a completed quest without a chain: A is grey and does nothing
        c.press("PAD2", b); c.toView(QuestieTab.View.DONE, b); c.touchRow("d:33", b)
        assertEquals(QuestieTab.SHOW_CHAIN to false, QuestieTab.aWord(b, c))
        c.press("PAD1", b); assertEquals(QuestieTab.View.DONE, c.view)
        // an available quest with a chain
        c.toView(QuestieTab.View.HERE, b); c.touchRow("h:109", b); c.press("PAD1", b)
        assertEquals(QuestieTab.View.CHAINS, c.view); assertEquals("c:2", c.sel(QuestieTab.View.CHAINS)); assertEquals(0, c.step)
        // B on the list leaves the room
        c.press("PAD2", b); assertEquals(QuestieTab.Out.LEAVE, c.press("PAD2", b))
    }

    @Test fun anEmptyViewKeepsTheCursorOnTheViewRow() {
        val b = QuestieTab.Book().also { it.onDoc(header(c = 0)); it.onDoc(done()) }
        val c = QuestieTab.Cursor()
        c.enter(b)
        assertNull(c.sel(QuestieTab.View.CHAINS))
        c.press("PADDUP", b); assertTrue(c.onSub)
        c.press("PADDDOWN", b); assertTrue("no rows to stand on", c.onSub)
        c.press("PADDRIGHT", b); c.press("PADDDOWN", b); assertFalse(c.onSub); assertEquals("d:7", c.sel(QuestieTab.View.DONE))
    }

    @Test fun ourWordsHaveEsAndFrAndAreTerse() {
        val es = JSONObject(java.io.File(i18nDir(), "es.json").readText()); val fr = JSONObject(java.io.File(i18nDir(), "fr.json").readText())
        for (w in QuestieTab.WORDS) {
            assertTrue("es: $w", es.getJSONObject("plain").has(w)); assertTrue("fr: $w", fr.getJSONObject("plain").has(w))
            assertTrue("terse: $w", w.split(" ").size <= 6)
        }
        for (t in QuestieTab.TEMPLATES) { assertTrue("es: $t", es.getJSONObject("templates").has(t)); assertTrue("fr: $t", fr.getJSONObject("templates").has(t)) }
        assertTrue(java.io.File(i18nDir(), "fr.json").readText().contains("\"Quest chains\": "))
        assertTrue("CRLF kept", java.io.File(i18nDir(), "es.json").readText().contains("\"Zone progress\": \"Progreso por zona\",\r\n"))
    }

    @Test fun noQuestDataShipped() {
        // the APK carries no quest database: the model has no table of quests, only what the add-on sends
        val src = java.io.File(srcDir(), "QuestieTab.kt").readText()
        assertNotNull(src)
        assertFalse(src.contains("assets/quest"))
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
