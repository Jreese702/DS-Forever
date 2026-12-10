package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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
 * THE ONE DUNGEON JOURNAL OFF THE DEVICE (feat/dungeon-journal; the user, 2026-12-10: "in the maps why can we still place bosses? also it
 * needs their pictures- same thing in the journal tab- which should be named dungeon journal ... clicking on bosses and quests dont do
 * anything and the map is smaller... we ned to find a way to ties this together better likd dungeon journal"; their picks: One Dungeon
 * Journal, portraits read from the add-on on the device, no hand placement). The Map room and the Quests room built for real, the Quests
 * room given the Map room's view (as the host does); the dungeon atlas from the tests' runtime fixture; the journal's documents MADE UP
 * in the shape Quests.lua q85 sends (the bosses' names are the atlas table's own; loot, quests and levels invented); the one portrait a
 * tiny SYNTHETIC TGA written here into a made-up add-on folder - never the add-on's art. The checks run always; the pictures go to
 * DJ_SHOTS_DIR when it is set (DJ_ART_ROOT = an art root for the glyphs).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DjTabShotsTest {
    private val out: File? = System.getenv("DJ_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    @After fun done() { DjPortraits.sync = false; DjPortraits.clear(); DjPortraits.root = { null } }

    private fun arr(vararg v: Any?) = JSONArray(v.toList())

    /** an art root with the atlas's runtime fixture (as SreyesPinsTest), the glyphs' art when DJ_ART_ROOT says where */
    private fun art(): File {
        val root = File("build/tmp/dj-shots-art").absoluteFile
        System.getenv("DJ_ART_ROOT")?.let { src -> for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d)) }
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
        val fx = listOf(File("../dsforever/src/test/resources/dungeon-fixtures/runtime.json"), File("dsforever/src/test/resources/dungeon-fixtures/runtime.json")).first { it.isFile }
        File(root, DungeonAtlasStep.FILE).let { it.parentFile?.mkdirs(); fx.copyTo(it, overwrite = true) }
        return root
    }

    /** a made-up add-on folder with one synthetic 32 x 32 portrait (a gold disc on dark red: nothing of anyone's art) */
    private fun portraits(): File {
        val addons = File("build/tmp/dj-shots-addons").absoluteFile
        val f = File(addons, "MadeUpJournal/Pics/7001.tga")
        f.parentFile.mkdirs()
        val n = 32
        val px = IntArray(n * n) { i ->
            val x = i % n - 15.5; val y = i / n - 15.5
            if (x * x + y * y < 120) 0xFFE0B040.toInt() else if (y > 9) 0xFF301010.toInt() else 0xFF702020.toInt()
        }
        f.writeBytes(TgaFile.encode(TgaFile.Image(n, n, px), rle = true))
        DjPortraits.clear(); DjPortraits.sync = true; DjPortraits.root = { addons }
        return addons
    }

    private fun header() = JSONObject().put("type", "djt").put("v", "q85").put("ok", true).put("set", 9001).put("n", 3).put("cur", 2).put("why", "level").put("plv", 18)
        .put("d", arr(arr("Early Cave", 10, 16, "A cave under the hill", 1, 0, 0), arr("Ruins of Lordaeron", 15, 22, "Made-up place words", 3, 2, 0),
            arr("Late Keep", 40, 50, "A keep in the north", 1, 0, 0)))
    private fun detail() = JSONObject().put("type", "djtd").put("v", "q85").put("set", 9001).put("k", 2)
        .put("b", arr(arr("Witherfang", 17, arr(arr(4001, "Made-up Fang Ring", "Finger", 3, 0), arr(4002, "Made-up Boots", "Feet, Cloth", 2, 0),
                arr(4003, "Made-up Rag", "Trade Goods", 1, 0), arr(4004, "Made-up Epic", "Two-Hand", 4, 0)), 0, "MadeUpJournal/Pics/7001", 0),
            arr("The Baron", 18, arr(arr(4011, "Made-up Plate", "Chest, Plate", 3, 0)), 0, "", 0),
            arr("Journal Only Boss", 20, arr(), 0, "", 0)))
        .put("q", arr(arr(9901, "Made-up: Into the Ruins", 17, "Clear the made-up ruins of loose bones and bring back ten made-up relics.", 1, "Both",
                arr(arr(4101, "Made-up Cloak", 3, 0), arr(4102, "Made-up Belt", 2, 0)), "Choose one",
                JSONObject().put("m", 1458).put("x", 0.5).put("y", 0.25).put("c", 0).put("wx", 750.0).put("wy", 1000.0).put("t", "By the made-up gate")),
            arr(9902, "Made-up: Not Yet", 19, "Later.", 0, "", arr(), "", JSONObject.NULL)))
    private fun questsDoc(): JSONObject = JSONObject().put("plv", 18).put("maxQ", 25).put("list", JSONArray()
        .put(JSONObject().put("id", 9901).put("title", "Made-up: Into the Ruins").put("zone", "Made-up Zone").put("lv", 17).put("slot", 1)
            .put("obj", JSONArray().put(JSONObject().put("t", "Made-up relics: 3/10").put("have", 3).put("need", 10)))))

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun frames(v: View, n: Int = 3): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper(); val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c) }
        return b
    }
    private fun shot(v: View, name: String): Bitmap {
        val b = frames(v)
        out?.let { d -> d.mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }
    private fun <T> field(o: Any, name: String): T {
        val f = o.javaClass.getDeclaredField(name); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(o) as T
    }

    private class Rooms(val map: WorldMapRoomView, val quests: QuestsView)
    private fun rooms(): Rooms {
        art(); portraits()
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val m = WorldMapRoomView(act)
        act.setContentView(m)
        m.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while (m.dungeons.atlas.shipped == 0 && System.currentTimeMillis() < until) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        lay(m)
        val q = QuestsView(app, { null }, { })
        q.update(questsDoc())
        q.useJournal(m.dungeons)                               // the host's one view for both rooms
        q.onJournalDoc(header()); q.onJournalDoc(detail())
        lay(q)
        return Rooms(m, q)
    }

    @Test fun oneJournalBigMapPortraitsAndCards() {
        val r = rooms()
        val p = r.map.dungeons
        assertSame("one view for both rooms", p, field<DungeonAtlasPane>(r.quests, "djPane"))
        assertTrue("the journal's book is the view's", p.journal.shows())
        // THE LIST (the Map room's Dungeons button)
        r.map.onShown(); frames(r.map)
        val open = WorldMapRoomView::class.java.getDeclaredMethod("openDungeons").apply { isAccessible = true }
        open.invoke(r.map)
        assertTrue(p.on); assertEquals(DungeonAtlas.View.LIST, p.nav.view)
        val es = p.listed()
        val lor = es.first { it.atlas?.id == "lordaeron" }
        assertEquals("the atlas's dungeon joined with the journal's", 2, lor.dj?.k)
        assertTrue("the journal's own dungeon listed too", es.any { it.atlas == null && it.name == "Late Keep" })
        assertEquals("each dungeon once", es.size, es.map { it.key }.distinct().size)
        assertEquals("your level's first: the cursor's first stop", DungeonJournal.FOR_LEVEL, (p.listRows().first() as DungeonJournal.Row.Head).words)
        shot(r.map, "01_dungeon_list")
        // A DUNGEON: the map takes most of the page, the slim column beside it
        p.nav.sel = es.indexOf(lor)
        p.key("PAD1")
        assertEquals(DungeonAtlas.View.PAGE, p.nav.view)
        assertEquals("lordaeron", p.shownId)
        frames(r.map)
        val map = field<RectF>(p, "mapHit")
        assertTrue("the map clearly wider than half the room (${map.width()})", map.width() > W * 0.62f)
        assertTrue("and most of its height (${map.height()})", map.height() > (H - 70 - 62) * 0.6f)
        val bosses = p.bossesOf(lor)
        assertEquals("the atlas's bosses, then the journal's own", listOf("Witherfang", "The Baron"), bosses.take(2).map { it.name })
        assertEquals("Journal Only Boss", bosses.last().name); assertEquals(-1, bosses.last().at)
        assertEquals(listOf(9901, 9902), p.questsOf(lor).map { it.id })
        assertNotNull("the portrait read from the (made-up) add-on folder", DjPortraits.get(bosses[0].dj?.portrait))
        assertNull("no portrait sent: our own skull", DjPortraits.get(bosses[1].dj?.portrait))
        val shown = shot(r.map, "02_dungeon_big_map_and_list")
        // his watermark's credit stays under the map
        assertTrue("the credit line is drawn", field<RectF>(p, "sreyesRect").bottom < H - 62)
        assertTrue("something drawn on the map", shown.getPixel(map.centerX().toInt(), map.centerY().toInt()) != Theme.ink)
        // A BOSS: its pin lit, A opens its card with its loot (Up / Down walk it)
        assertEquals(0, p.nav.row)
        p.key("PAD1")
        assertEquals(DungeonAtlas.Card.BOSS, p.nav.card)
        p.key("PADDDOWN"); p.key("PADDDOWN")
        assertEquals(1, p.nav.item)
        frames(r.map)
        assertEquals("the loot's rows", 4, field<ArrayList<*>>(p, "itemHits").size)
        assertTrue("the lit pin is drawn", field<ArrayList<Triple<Float, Float, Int>>>(p, "pinHits").any { it.third == 0 })
        shot(r.map, "03_boss_card_with_loot")
        p.key("PAD2"); assertEquals(-1, p.nav.item)
        p.key("PAD2"); assertEquals(DungeonAtlas.Card.NONE, p.nav.card)
        // a finger on a pin picks its boss (its card)
        frames(r.map)
        val pin = field<ArrayList<Triple<Float, Float, Int>>>(p, "pinHits").first { it.third == 1 }
        p.touch(pin.first, pin.second)
        assertEquals(1, p.nav.row); assertEquals(DungeonAtlas.Card.BOSS, p.nav.card)
        p.key("PAD2")
        // the Map room's quest card, by a finger on its row
        frames(r.map)
        val rows = field<ArrayList<Pair<RectF, Int>>>(p, "rowHits")
        val qRow = rows.first { it.second == bosses.size }.first
        p.touch(qRow.centerX(), qRow.centerY())
        assertEquals("a finger on a quest row: its card", DungeonAtlas.Card.QUEST, p.nav.card)
        p.key("PAD2")
        // THE QUESTS ROOM'S TAB: the same view, the same page (the one Dungeon Journal)
        p.key("PAD2"); assertEquals(DungeonAtlas.View.LIST, p.nav.view)
        p.nav.sel = es.indexOf(lor); p.key("PAD1")
        p.key("PAD2")        // (the list again: B on the list closes the Map room's mode, the view keeps its place)
        p.key("PAD2"); assertFalse(p.on)
        r.quests.onShown(); frames(r.quests)
        val sw = QuestsView::class.java.getDeclaredMethod("switchTab", Int::class.javaPrimitiveType).apply { isAccessible = true }
        sw.invoke(r.quests, 3)
        assertEquals(3, field<Int>(r.quests, "tab"))
        assertEquals("the tab opens on the list the Map room left", DungeonAtlas.View.LIST, p.nav.view)
        r.quests.onDirect("PAD1")
        assertEquals(DungeonAtlas.View.PAGE, p.nav.view); assertEquals("lordaeron", p.shownId)
        repeat(bosses.size) { r.quests.onDirect("PADDDOWN") }
        assertEquals(bosses.size, p.nav.row)
        r.quests.onDirect("PAD1")
        assertEquals("A on a quest: its card", DungeonAtlas.Card.QUEST, p.nav.card)
        assertEquals("in the log: Track, then Show on map", listOf(DungeonAtlasPane.BTN_TRACK, DungeonAtlasPane.BTN_MAP),
            p.questButtons(p.questsOf(lor)[0]))
        shot(r.quests, "04_quest_opened")
        var pinned: DjTab.Spot? = null
        r.quests.onJournalMap = { pinned = it }
        r.quests.onDirect("PADDRIGHT"); r.quests.onDirect("PAD1")
        assertEquals("Show on map: its start spot to the Map room", 750.0, pinned?.wx ?: 0.0, 1e-9)
        r.quests.onDirect("PAD2"); assertEquals(DungeonAtlas.Card.NONE, p.nav.card)
        r.quests.onDirect("PAD2"); assertEquals("B: the page to the list", DungeonAtlas.View.LIST, p.nav.view)
        var left = false
        r.quests.onLeave = { left = true }
        r.quests.onDirect("PAD2")
        assertTrue("B on the list: Home", left)
        // the boss card from the Quests room (its loot), for the record
        sw.invoke(r.quests, 3); r.quests.onDirect("PAD1"); r.quests.onDirect("PAD1")
        assertEquals(DungeonAtlas.Card.BOSS, p.nav.card)
        shot(r.quests, "05_quests_tab_boss_card")
    }

    @Test fun theJournalTabWithoutTheAtlas() {
        // the journal alone (no runtime read yet): its dungeons listed, a page without a map says so, its bosses and quests still work
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        portraits()
        val q = QuestsView(app, { null }, { })
        q.update(questsDoc())
        q.onJournalDoc(header()); q.onJournalDoc(detail())
        lay(q)
        q.onShown(); frames(q)
        val sw = QuestsView::class.java.getDeclaredMethod("switchTab", Int::class.javaPrimitiveType).apply { isAccessible = true }
        sw.invoke(q, 3)
        val p = field<DungeonAtlasPane>(q, "djPane")
        assertEquals("your level's first", listOf("Ruins of Lordaeron", "Early Cave", "Late Keep"), p.listed().map { it.name })
        shot(q, "06_journal_only_list")
        p.nav.sel = 0; q.onDirect("PAD1")
        assertEquals(DungeonAtlas.View.PAGE, p.nav.view)
        q.onDirect("PAD1")
        assertEquals(DungeonAtlas.Card.BOSS, p.nav.card)
        shot(q, "07_journal_only_boss_card")
        q.onJournalDoc(JSONObject().put("type", "djt").put("ok", false))
        assertEquals("the journal gone, no atlas: the tab goes", 0, field<Int>(q, "tab"))
    }

    @Test fun portraitPathsAreOnlyPlainFilesUnderAddOns() {
        assertEquals("MadeUpJournal/Pics/7001.tga", DjPortraits.safe("MadeUpJournal\\Pics\\7001"))
        assertEquals("MadeUpJournal/Pics/128/7001.tga", DjPortraits.safe("MadeUpJournal/Pics/128/7001"))
        assertEquals("MadeUpJournal/Pics/Own.TGA", DjPortraits.safe("MadeUpJournal/Pics/Own.TGA"))
        for (bad in listOf(null, "", "7001", "../x/7001", "MadeUpJournal/../../x", "C:/x/y", "MadeUpJournal/Pics/a.blp", "MadeUpJournal//7001",
            "MadeUpJournal/Pi?cs/7001")) assertNull("$bad", DjPortraits.safe(bad))
        // a file that is not there, or not a picture: none (our skull)
        val addons = portraits()
        File(addons, "MadeUpJournal/Pics/bad.tga").writeBytes(ByteArray(40))
        assertNull(DjPortraits.get("MadeUpJournal/Pics/bad"))
        assertNull(DjPortraits.get("MadeUpJournal/Pics/none"))
        assertNotNull(DjPortraits.get("MadeUpJournal/Pics/7001"))
        DjPortraits.root = { null }; DjPortraits.clear()
        assertNull("no game folder: none", DjPortraits.get("MadeUpJournal/Pics/7001"))
    }
}
