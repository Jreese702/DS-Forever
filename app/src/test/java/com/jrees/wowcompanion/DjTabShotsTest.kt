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
 * feat/dj-pad part two OFF THE DEVICE (the user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"; picks:
 * Boss loot, Dungeon quests, Current dungeon first, Mirror DJ's own tabs): the Quests room fed a quests document and Quests.lua q84's
 * journal documents - MADE-UP dungeons, bosses, items and quests, none of the third-party add-on's data - driven by the controller's
 * presses ([QuestsView.onDirect]). The checks run always; the pictures only when DJTAB_SHOTS_DIR is set (DJTAB_ART_ROOT = an art root).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DjTabShotsTest {
    private val out: File? = System.getenv("DJTAB_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private fun art() {
        System.getenv("DJTAB_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }

    private fun questsDoc(): JSONObject {
        val a = JSONArray()
        a.put(JSONObject().put("id", 902).put("title", "Into the Testing Halls").put("zone", "Test Valley").put("lv", 17).put("slot", 1).put("watch", 1)
            .put("obj", JSONArray().put(JSONObject().put("t", "Gear: 1/4").put("have", 1).put("need", 4))))
        return JSONObject().put("list", a).put("plv", 18).put("maxQ", 25)
    }
    private fun arr(vararg v: Any?) = JSONArray(v.toList())
    private fun header(cur: Int = 2, why: String = "level", ok: Boolean = true) = if (!ok) JSONObject().put("type", "djt").put("ok", false) else
        JSONObject().put("type", "djt").put("ok", true).put("set", 7001).put("n", 4).put("cur", cur).put("why", why).put("plv", 18)
            .put("tabs", arr(arr("map", "Map"), arr("bosses", "Bosses"), arr("quests", "Quests")))
            .put("d", arr(arr("Early Cave", 10, 16, "A cave under the hill", 2, 1), arr("Testing Halls", 15, 21, "Under the test bench", 3, 3),
                arr("Gear Works", 17, 24, "Behind the mill", 4, 2), arr("Late Keep", 40, 50, "A keep in the north", 5, 0)))
    private fun loot(vararg v: Triple<Int, String, Int>) = JSONArray(v.map { arr(it.first, it.second, "Slot", it.third) })
    private fun detail() = JSONObject().put("type", "djtd").put("set", 7001).put("k", 2)
        .put("b", arr(arr("Clockwork Tester", 16, arr(arr(4001, "Gearbox Ring", "Finger", 3), arr(4002, "Spring Boots", "Feet, Cloth", 2),
                arr(4003, "Oily Rag", "Trade Goods", 1), arr(4004, "Cracked Cog", "Junk", 0))),
            arr("Steam Golem", 18, loot(Triple(4011, "Boiler Plate", 3), Triple(4012, "Valve Wand", 2))),
            arr("The Foreman", 20, loot(Triple(4021, "Foreman's Hammer", 4), Triple(4022, "Hard Hat", 3), Triple(4023, "Work Gloves", 2)))))
        .put("q", arr(arr(901, "Clean the Halls", 16, "Clear the halls of loose gears and bring back ten springs for the tinkerer.", 2, "Both",
                arr(arr(4101, "Made-up Cloak", 3), arr(4102, "Made-up Belt", 2)), "Choose one of these",
                JSONObject().put("m", 1429).put("x", 0.5).put("y", 0.25).put("c", 0).put("wx", 750.0).put("wy", 1000.0).put("t", "By the gate")),
            arr(902, "Into the Testing Halls", 17, "Find the lost tester.", 1, "Alliance", arr(arr(4103, "Made-up Boots", 2)), "",
                JSONObject().put("m", 1429).put("x", 0.4).put("y", 0.3).put("c", 0).put("wx", 700.0).put("wy", 1200.0)),
            arr(903, "The Last Cog", 19, "Recover the last cog.", 0, "", arr(), "", JSONObject.NULL)))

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
    private fun cur(v: QuestsView): DjTab.Cursor = field(v, "djCur")
    private fun key(v: QuestsView, k: String) { v.onDirect(k); frames(v, 2) }
    /** the tooltip's quarter-second wait and fade passed */
    private fun later(v: QuestsView) { repeat(40) { frames(v, 1) } }

    private fun room(hdr: JSONObject = header(), questie: Boolean = false): QuestsView {
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        val v = QuestsView(app, { null }, { })
        v.update(questsDoc())
        if (questie) v.onQuestieDoc(JSONObject().put("type", "qie").put("ok", true).put("set", 5).put("n", 0).put("c", 0).put("t", 0).put("hm", 1429).put("z", JSONArray()))
        v.onJournalDoc(hdr)
        v.onJournalDoc(detail())
        // a tooltip the add-on sent for the ring (the reward tooltips' qrtip)
        QuestRewardTips.onDoc(JSONObject().put("type", "qrtip").put("id", 4001).put("tip", JSONObject().put("key", "link item:4001")
            .put("lines", arr(JSONObject().put("t", "Gearbox Ring").put("c", "0070dd"), JSONObject().put("t", "Binds when picked up"),
                JSONObject().put("t", "Finger"), JSONObject().put("t", "+4 Stamina"), JSONObject().put("t", "+3 Intellect"),
                JSONObject().put("t", "Requires Level 15")))))
        lay(v)
        frames(v)
        return v
    }
    private fun toJournal(v: QuestsView, shotName: String? = null) {
        key(v, "PADDUP")
        assertTrue("Up from the first quest: the tab row", onTabs(v))
        shotName?.let { shot(v, it) }
        while (tab(v) != 3) { val t = tab(v); key(v, "PADDRIGHT"); assertTrue("Right moves along the row", tab(v) != t) }
        key(v, "PADDDOWN")
        assertFalse("Down: into the tab", onTabs(v))
    }

    @Test fun dungeonListBossLootAndQuests() {
        art()
        val v = room()
        var tips = -1
        v.onJournalTips = { k -> tips = k }
        shot(v, "01_quests_tab_row_journal")
        toJournal(v, "02_tab_row_cursor")
        assertEquals("outside a dungeon: the list", 0, cur(v).dg)
        assertEquals("on the level's dungeon", "g:2", cur(v).sel())
        shot(v, "03_dungeon_list_your_level_first")
        key(v, "PAD1")
        assertEquals(2, cur(v).dg)
        assertEquals("its own first page", "bosses", cur(v).page)
        assertEquals("its tooltips asked", 2, tips)
        shot(v, "04_bosses_page")
        key(v, "PAD1")
        assertEquals("A: its drops", 0, cur(v).item)
        later(v)
        shot(v, "05_boss_drop_tooltip")
        key(v, "PADDDOWN")
        shot(v, "06_boss_second_drop")
        key(v, "PAD2"); key(v, "PADDDOWN"); key(v, "PADDDOWN")
        assertEquals("b:2", cur(v).sel())
        shot(v, "07_last_boss")
        repeat(3) { key(v, "PADDUP") }
        assertTrue(cur(v).onSub)
        shot(v, "08_view_row_its_pages")
        key(v, "PADDRIGHT")
        assertEquals("quests", cur(v).page)
        key(v, "PADDDOWN")
        shot(v, "09_quests_page")
        var pinned: DjTab.Spot? = null
        v.onJournalMap = { pinned = it }
        key(v, "PAD1")
        assertEquals("A: its start spot to the map", 750.0, pinned?.wx ?: 0.0, 1e-9)
        key(v, "PADDRIGHT")
        assertEquals("Right: its rewards", 0, cur(v).item)
        later(v)
        shot(v, "10_quest_reward_walk")
        key(v, "PAD2"); key(v, "PADDDOWN"); key(v, "PADDDOWN")
        shot(v, "11_quest_without_spot")
        key(v, "PAD2")
        assertEquals("B: the list", 0, cur(v).dg)
        var left = false
        v.onLeave = { left = true }
        key(v, "PAD2")
        assertTrue("B on the list: the room's leave", left)
    }

    @Test fun currentDungeonFirst() {
        art()
        val v = room(hdr = header(cur = 2, why = "here"))
        toJournal(v)
        assertEquals("inside: opens in it", 2, cur(v).dg)
        shot(v, "12_opens_in_current_dungeon")
        key(v, "PAD2")
        assertEquals(0, cur(v).dg)
        shot(v, "13_list_you_are_here")
    }

    @Test fun lbRbAndNoTabWithoutIt() {
        art()
        val v = room(questie = true)
        shot(v, "14_tab_row_with_questie")
        key(v, "PADRSHOULDER"); assertEquals(2, tab(v))
        key(v, "PADRSHOULDER"); assertEquals(3, tab(v))
        key(v, "PADRSHOULDER"); assertEquals("no wrap", 3, tab(v))
        key(v, "PADLSHOULDER"); assertEquals(2, tab(v))
        val n = room(hdr = header(ok = false))
        key(n, "PADDUP")
        assertFalse("not installed: no tab row", onTabs(n))
        key(n, "PADRSHOULDER"); assertEquals(0, tab(n))
        shot(n, "15_quests_without_journal")
        val g = room()
        toJournal(g)
        g.onJournalDoc(header(ok = false))
        assertEquals("gone while open: back on Quests", 0, tab(g))
    }
}
