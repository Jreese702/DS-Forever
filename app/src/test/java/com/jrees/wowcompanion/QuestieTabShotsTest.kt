package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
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
 * feat/questie-tab OFF THE DEVICE (the user, 2026-12-08: "I want to add a tab to the quests room for questie where I can veiw the quest
 * chains and my complete quests and stuff"; picks: Quest chains, Completed quests, Available here, Zone progress): the Quests room fed a
 * quests document and Quests.lua q83's Questie documents, driven by the controller's presses ([QuestsView.onDirect]). The checks run
 * always; the pictures only when QSTAB_SHOTS_DIR is set (QSTAB_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class QuestieTabShotsTest {
    private val out: File? = System.getenv("QSTAB_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private fun art() {
        System.getenv("QSTAB_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }

    private fun questsDoc(): JSONObject {
        val a = JSONArray()
        val log = listOf(Triple(46, "Bounty on Murlocs", "Elwynn Forest"), Triple(60, "Kobold Candles", "Elwynn Forest"))
        for ((slot, q) in log.withIndex()) a.put(JSONObject().put("id", q.first).put("title", q.second).put("zone", q.third).put("lv", 8)
            .put("slot", slot + 1).put("watch", 1).put("obj", JSONArray().put(JSONObject().put("t", "Murloc Fin: 3/8").put("have", 3).put("need", 8))))
        return JSONObject().put("list", a).put("plv", 9).put("maxQ", 25)
    }
    private fun arr(vararg v: Any?) = JSONArray(v.toList())
    private fun header(ok: Boolean = true) = if (!ok) JSONObject().put("type", "qie").put("ok", false) else
        JSONObject().put("type", "qie").put("ok", true).put("set", 1001).put("n", 1).put("c", 1).put("t", 9).put("hm", 1429).put("hn", "Elwynn Forest")
            .put("z", arr(arr(12, 7, 21, 6, 1429), arr(1, 2, 19, 6, 1426), arr(40, 0, 28, 14, 1436), arr(44, 0, 24, 19, 1433)))
            .put("zn", JSONObject().put("12", "Elwynn Forest").put("1", "Dun Morogh").put("40", "Westfall").put("44", "Redridge Mountains"))
    private fun done() = JSONObject().put("type", "qiedone").put("set", 1001).put("p", 1)
        .put("q", arr(arr(783, "A Threat Within", 12, 1, 1), arr(7, "Kobold Camp Cleanup", 12, 2, 1), arr(15, "Investigate Echo Ridge", 12, 4, 1),
            arr(21, "Skirmish at Echo Ridge", 12, 5, 1), arr(33, "Wolves Across the Border", 12, 4, 0), arr(5261, "Eagan Peltskinner", 12, 2, 0),
            arr(18, "Brotherhood of Thieves", 12, 4, 3), arr(179, "Dwarven Outfitters", 1, 1, 0), arr(3361, "A Refugee's Quandary", 1, 3, 0)))
    private fun chains() = JSONObject().put("type", "qiechain").put("set", 1001).put("p", 1)
        .put("c", arr(arr(arr(783, "A Threat Within", 1, 2), arr(7, "Kobold Camp Cleanup", 2, 2), arr(15, "Investigate Echo Ridge", 4, 2),
            arr(21, "Skirmish at Echo Ridge", 5, 2), arr(54, "Report to Goldshire", 5, 0), arr(62, "The Fargodeep Mine", 7, 0), arr(76, "The Jasperlode Mine", 10, 0)),
            arr(arr(46, "Bounty on Murlocs", 8, 1), arr(47, "Gold Dust Exchange", 9, 0)),
            arr(arr(18, "Brotherhood of Thieves", 4, 2), arr(6, "Bounty on Garrick Padfoot", 5, 0)),
            arr(arr(109, "Report to Gryan Stoutmantle", 10, 0), arr(12, "The People's Militia", 12, 0), arr(13, "The People's Militia", 14, 0))))
    private fun avail() = JSONObject().put("type", "qdbavail").put("m", 1429).put("set", 5)
        .put("q", arr(JSONObject().put("i", 6).put("n", "Bounty on Garrick Padfoot").put("lv", 5).put("x", 0.48).put("y", 0.42).put("f", 0).put("gn", "Deputy Willem"),
            JSONObject().put("i", 88).put("n", "Princess Must Die!").put("lv", 7).put("x", 0.43).put("y", 0.65).put("f", 1).put("gn", "Ma Stonefield"),
            JSONObject().put("i", 109).put("n", "Report to Gryan Stoutmantle").put("lv", 10).put("x", 0.42).put("y", 0.66).put("f", 0).put("gn", "Gryan Stoutmantle"),
            JSONObject().put("i", 7101).put("n", "Lunar Festival").put("lv", 10).put("x", 0.1).put("y", 0.2).put("f", 8)))

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun frames(v: View, n: Int = 4): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until n) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            ShadowLooper.idleMainLooper()
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        }
        return b
    }
    private fun shot(v: View, name: String) {
        val d = out ?: return
        val b = frames(v)
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun <T> field(v: QuestsView, name: String): T {
        val f = QuestsView::class.java.getDeclaredField(name); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(v) as T
    }
    private fun tab(v: QuestsView): Int = field(v, "tab")
    private fun onTabs(v: QuestsView): Boolean = field(v, "onTabs")
    private fun cur(v: QuestsView): QuestieTab.Cursor = field(v, "qieCur")
    private fun key(v: QuestsView, k: String) { v.onDirect(k); frames(v, 2) }

    /** the Quests room, Polestar off, the Questie documents in ([docs] false: only the header) */
    private fun room(docs: Boolean = true, polestar: Boolean = false, hdr: JSONObject = header()): QuestsView {
        Settings.init(app)
        Settings.polestarGuide = if (polestar) PolestarGuide.ON else PolestarGuide.OFF
        val v = QuestsView(app, { null }, { })
        v.update(questsDoc())
        v.onQuestieDoc(hdr)
        if (docs) { v.onQuestieDoc(done()); v.onQuestieDoc(chains()); v.onQuestieDoc(avail()) }
        if (polestar) v.onPolestarDoc(JSONObject().put("type", "pguide").put("v", "pg1").put("have", true).put("none", true).put("tb", true))
        lay(v)
        frames(v)
        return v
    }
    /** onto the Questie tab from the first quest: Up (the tab row), Right until it, Down (its list) */
    private fun toQuestie(v: QuestsView, shotName: String? = null) {
        key(v, "PADDUP")
        assertTrue("Up from the first quest: the tab row", onTabs(v))
        shotName?.let { shot(v, it) }
        while (tab(v) != 2) { val t = tab(v); key(v, "PADDRIGHT"); assertTrue("Right moves along the row", tab(v) != t) }
        assertTrue(onTabs(v))
        key(v, "PADDDOWN")
        assertFalse("Down: its list", onTabs(v))
    }

    @Test fun theFourViews() {
        art()
        val v = room()
        shot(v, "01_quests_tab_row_questie")
        toQuestie(v, "01b_tab_row_cursor")
        assertEquals(QuestieTab.View.CHAINS, cur(v).view)
        assertEquals("on the chain in the log", "c:2", cur(v).sel(QuestieTab.View.CHAINS))
        shot(v, "02_chains_in_log")
        key(v, "PADDDOWN")
        shot(v, "03_chains_available_here")
        key(v, "PADDDOWN")
        assertEquals("c:4", cur(v).sel(QuestieTab.View.CHAINS))
        key(v, "PADDDOWN")
        shot(v, "04_chains_started")
        key(v, "PAD1")
        assertTrue(cur(v).inSteps)
        assertEquals("on the next step", 4, cur(v).step)
        shot(v, "05_chain_steps")
        key(v, "PADDUP"); key(v, "PADDUP")
        shot(v, "06_chain_steps_done_one")
        key(v, "PAD2")
        assertFalse(cur(v).inSteps)
        // up onto the view row, Right: Completed
        repeat(4) { key(v, "PADDUP") }
        assertTrue(cur(v).onSub)
        shot(v, "07_view_row_cursor")
        key(v, "PADDRIGHT")
        assertEquals(QuestieTab.View.DONE, cur(v).view)
        key(v, "PADDDOWN")
        shot(v, "08_completed")
        repeat(4) { key(v, "PADDDOWN") }
        assertEquals("d:15", cur(v).sel(QuestieTab.View.DONE))
        key(v, "PAD1")
        assertEquals("A: its chain, on its step", QuestieTab.View.CHAINS, cur(v).view)
        assertEquals(2, cur(v).step)
        key(v, "PAD2")
        repeat(4) { key(v, "PADDUP") }
        assertTrue(cur(v).onSub)
        assertFalse("still in the tab, not the room's row", onTabs(v))
        key(v, "PADDRIGHT"); key(v, "PADDRIGHT")
        assertEquals(QuestieTab.View.HERE, cur(v).view)
        key(v, "PADDDOWN")
        shot(v, "09_available_here")
        key(v, "PADDDOWN"); key(v, "PADDDOWN")
        assertEquals("h:109", cur(v).sel(QuestieTab.View.HERE))
        shot(v, "10_available_here_chain")
        repeat(3) { key(v, "PADDUP") }
        assertTrue(cur(v).onSub)
        key(v, "PADDRIGHT")
        assertEquals(QuestieTab.View.ZONES, cur(v).view)
        key(v, "PADDDOWN")
        shot(v, "11_zone_progress")
        key(v, "PADDDOWN")
        shot(v, "12_zone_progress_second")
        key(v, "PAD1")
        assertEquals("A on a zone: its completed quests", QuestieTab.View.DONE, cur(v).view)
        assertEquals("d:179", cur(v).sel(QuestieTab.View.DONE))
        shot(v, "13_zone_to_completed")
        // B on the list: the room's leave asked
        var left = false
        v.onLeave = { left = true }
        key(v, "PAD2")
        assertTrue(left)
    }

    @Test fun bothTabsAndLbRb() {
        art()
        val v = room(polestar = true)
        shot(v, "14_tab_row_with_polestar")
        key(v, "PADRSHOULDER"); assertEquals(1, tab(v))
        key(v, "PADRSHOULDER"); assertEquals(2, tab(v))
        key(v, "PADRSHOULDER"); assertEquals("no wrap", 2, tab(v))
        shot(v, "15_questie_after_polestar")
        key(v, "PADLSHOULDER"); assertEquals(1, tab(v))
        key(v, "PADLSHOULDER"); assertEquals(0, tab(v))
    }

    @Test fun readingAndEmpty() {
        art()
        val r = room(docs = false, hdr = JSONObject().put("type", "qie").put("ok", true).put("set", 0).put("st", "indexing"))
        toQuestie(r)
        shot(r, "16_reading_questiedb")
        val e = room(docs = false, hdr = JSONObject().put("type", "qie").put("ok", true).put("set", 7).put("n", 0).put("c", 0).put("t", 0)
            .put("hm", 1429).put("z", JSONArray()))
        toQuestie(e)
        assertTrue("nothing to stand on: the view row", cur(e).onSub)
        shot(e, "17_no_chains_yet")
    }

    @Test fun noTabWithoutQuestieDb() {
        art()
        val v = room(docs = false, hdr = header(ok = false))
        key(v, "PADDUP")
        assertFalse("QuestieDB not loaded: no tab row", onTabs(v))
        key(v, "PADRSHOULDER")
        assertEquals(0, tab(v))
        shot(v, "18_quests_without_questiedb")
        // QuestieDB goes away while the tab is open: back on the Quests tab
        val w = room()
        toQuestie(w)
        w.onQuestieDoc(header(ok = false))
        assertEquals(0, tab(w))
    }
}
