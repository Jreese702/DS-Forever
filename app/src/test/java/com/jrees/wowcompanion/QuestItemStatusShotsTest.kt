package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * bags-qitem1 (feat/quest-item-status; the user, 2026-12-08, on test 1609: "I have a bunch of quest Items that don't have a quest name
 * listed. Does that mean there's no quest active for it? Can we make that more clear somehow?"): every quest item's tooltip says where it
 * stands (BagsTrash.questLines on Quests q79's `qs` / Bags' `qst`):
 *  1. a quest of the log: "Quest" and its title in its difficulty colour (as before);
 *  2. it begins a quest: "Starts a quest: <title>" - not taken yet (level colour), " (in your log)", " (already done)" (grey);
 *  3. QuestieDB's quests out of the log: "For <title> — not in your log" / "For <title> — quest done" (grey);
 *  4. nothing known: "No quest in your log uses this" (grey); an add-on without `qst` draws nothing, as before.
 * The line checks always run; the shots only when QITEM_SHOTS_DIR is set (BAGS_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class QuestItemStatusShotsTest {
    private val out: File? = System.getenv("QITEM_SHOTS_DIR")?.let { File(it) }
    private val w = 1240
    private val h = 1007

    private fun artRoot() {
        val root = System.getenv("BAGS_ART_ROOT") ?: return
        val f = ArtHarvest::class.java.getDeclaredField("rootDir")
        f.isAccessible = true
        f.set(null, File(root))
    }

    private fun q(id: Int, t: String?, lv: Int? = null) =
        JSONObject().put("id", id).also { o -> t?.let { o.put("t", it) }; lv?.let { o.put("lv", it) } }

    private fun qitem(slot: Int, id: Int, name: String, icon: Int, qst: String?, vararg qs: JSONObject) =
        JSONObject().put("bag", 0).put("slot", slot).put("id", id).put("icon", icon).put("count", 1).put("quality", 1).put("name", name)
            .put("itype", "Quest").put("isub", "Quest").put("cls", 12).put("sub", 0).put("quest", true)
            .also { o -> qst?.let { o.put("qst", it) }; if (qs.isNotEmpty()) o.put("qs", JSONArray().also { a -> qs.forEach { a.put(it) } }) }

    private val LOG = 1; private val START = 2; private val START_LOG = 3; private val START_DONE = 4
    private val NOTLOG = 5; private val DONE = 6; private val NONE = 7; private val OLD = 8

    private fun items(): JSONArray = JSONArray()
        .put(qitem(LOG, 752, "Red Burlap Bandana", 133693, "log", q(153, "Red Leather Bandanas", 15)))
        .put(qitem(START, 1307, "Gold Pickup Schedule", 134327, "start", q(123, "The Collector", 10).put("st", true)))
        .put(qitem(START_LOG, 1972, "Westfall Deed", 134942, "start", q(184, "Furlbrow's Deed", 9).put("st", true).put("ws", "log")))
        .put(qitem(START_DONE, 2794, "An Old History Book", 133741, "start", q(337, "An Old History Book").put("st", true).put("ws", "done")))
        .put(qitem(NOTLOG, 3317, "A Talking Head", 134155, "notlog",
            q(460, "Resting in Pieces").put("nl", true), q(461, "The Hidden Niche").put("nl", true).put("dn", true)))
        .put(qitem(DONE, 2713, "Ol' Sooty's Head", 134155, "done", q(386, "What Comes Around...").put("nl", true).put("dn", true)))
        .put(qitem(NONE, 4472, "Scroll of Myzrael", 134939, "none").put("count", 5))     // bags-qitem2: the dot clear of the count
        .put(qitem(OLD, 4473, "Eldritch Shackles", 133632, null))

    private fun doc(slot: Int): JSONObject {
        val ctl = JSONObject().put("on", true).put("mode", "grid").put("seq", 5).put("sid", 1).put("open", true)
            .put("cur", JSONObject().put("bag", 0).put("slot", slot)).put("trash", false)
        val name = (0 until items().length()).map { items().getJSONObject(it) }.first { it.optInt("slot") == slot }
        ctl.put("tip", JSONObject().put("key", "bag 0 $slot ${name.optInt("id")}").put("lines", JSONArray()
            .put(JSONObject().put("t", name.optString("name")).put("c", "ffffff"))
            .put(JSONObject().put("t", "Quest Item").put("c", "ffffff"))))
        return JSONObject().put("free", 8).put("total", 16).put("money", 10234).put("plv", 12).put("qtr", 5)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("free", 8).put("fam", 0)))
            .put("items", items()).put("ctl", ctl)
            .put("pad", JSONObject().put("rows", JSONObject().put("bmvq", 27).put("bag0", 30).put("bmv", 29).put("bagsort", 28)))
    }

    private fun lines(slot: Int): List<UiKit.TipLine> {
        val it = (0 until items().length()).map { items().getJSONObject(it) }.first { it.optInt("slot") == slot }
        return BagsTrash.questLines(it, 12, 5)
    }

    private fun texts(slot: Int) = lines(slot).map { it.t }

    @Test fun lines() {
        Tr.init(RuntimeEnvironment.getApplication())
        assertEquals(listOf("Quest", "Red Leather Bandanas"), texts(LOG))
        assertEquals(Theme.questOrange, lines(LOG)[1].c)                       // 15 against 12: orange, as the game
        assertEquals(listOf("Starts a quest: The Collector"), texts(START))
        assertEquals(listOf("Starts a quest: Furlbrow's Deed (in your log)"), texts(START_LOG))
        assertEquals(listOf("Starts a quest: An Old History Book (already done)"), texts(START_DONE))
        assertEquals(Theme.questGrey, lines(START_DONE)[0].c)
        assertEquals(listOf("For Resting in Pieces — not in your log", "For The Hidden Niche — quest done"), texts(NOTLOG))
        assertEquals(listOf(Theme.questGrey, Theme.questGrey), lines(NOTLOG).map { it.c })
        assertEquals(listOf("For What Comes Around... — quest done"), texts(DONE))
        assertEquals(listOf("No quest in your log uses this"), texts(NONE))
        assertEquals(Theme.questGrey, lines(NONE)[0].c)
        assertEquals(emptyList<String>(), texts(OLD))                          // an add-on without qst: as before
        // no title known: the line still says where it stands
        val bare = JSONObject().put("qst", "notlog").put("qs", JSONArray().put(JSONObject().put("id", 9).put("nl", true)))
        assertEquals(listOf("For a quest — not in your log"), BagsTrash.questLines(bare, 12, 5).map { it.t })
        val bareStart = JSONObject().put("qst", "start").put("qs", JSONArray().put(JSONObject().put("id", 9).put("st", true)))
        assertEquals(listOf("Starts a quest"), BagsTrash.questLines(bareStart, 12, 5).map { it.t })
        // a log quest and a begun one: the header counts the log's only
        val both = JSONObject().put("qst", "log").put("qs", JSONArray().put(q(1, "A", 12)).put(q(2, "B", 12).put("st", true)))
        assertEquals(listOf("Quest", "A", "Starts a quest: B"), BagsTrash.questLines(both, 12, 5).map { it.t })
        // bags-qitem2 (the user's pick: "Yes, small marker"): the tile's dot - done / notlog / none, and a starter whose quest is done
        val marked = (1..8).filter { slot -> BagsTrash.questMarked((0 until items().length()).map { items().getJSONObject(it) }.first { it.optInt("slot") == slot }) }
        assertEquals(listOf(START_DONE, NOTLOG, DONE, NONE), marked)
        assertEquals(false, BagsTrash.questMarked(JSONObject().put("qst", "start")
            .put("qs", JSONArray().put(q(1, "A").put("st", true).put("ws", "done")).put(q(2, "B").put("st", true)))))   // one still to begin
        assertEquals(false, BagsTrash.questMarked(null))
        // the words translated (the i18n files' templates)
        assertEquals("Pour Resting in Pieces — pas dans votre journal", Tr.t("For Resting in Pieces — not in your log", "fr"))
        assertEquals("Inicia una misión: The Collector (ya completada)", Tr.t("Starts a quest: The Collector (already done)", "es"))
        assertEquals("Aucune quête de votre journal n'utilise ceci", Tr.t("No quest in your log uses this", "fr"))
    }

    private fun shot(name: String, d: JSONObject) {
        val dir = out ?: return
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = BagsView(act)
        act.setContentView(v, ViewGroup.LayoutParams(w, h))
        v.update(JSONObject(d.toString()).put("ctl", JSONObject().put("on", false)), true)
        v.update(d, true)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (pass in 0 until 4) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            val c = Canvas(b)
            c.drawColor(Theme.ink)
            v.draw(c)
            ShadowSystemClock.advanceBy(Duration.ofMillis(400))
            ShadowLooper.idleMainLooper()
            Thread.sleep(150)
            ShadowLooper.idleMainLooper()
        }
        dir.mkdirs()
        File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun shots() {
        if (out == null) return
        artRoot()
        Tr.init(RuntimeEnvironment.getApplication())
        shot("1_in_your_log.png", doc(LOG))
        shot("2a_starts_a_quest.png", doc(START))
        shot("2b_starts_a_quest_in_log.png", doc(START_LOG))
        shot("2c_starts_a_quest_done.png", doc(START_DONE))
        shot("3a_not_in_your_log.png", doc(NOTLOG))
        shot("3b_quest_done.png", doc(DONE))
        shot("4_no_quest_uses_this.png", doc(NONE))
        shot("5_old_addon_no_status.png", doc(OLD))
        // bags-qitem2: the grid with the cursor off a quest item: dots on the done / not-in-log / no-quest items (incl. a stack of 5),
        // none on the log quest, the starters to begin or in the log, the old add-on's item
        shot("6_grid_quest_dots.png", doc(LOG).also { d ->
            d.getJSONObject("ctl").put("cur", JSONObject().put("bag", 0).put("slot", 12)).remove("tip")
        })
    }
}
