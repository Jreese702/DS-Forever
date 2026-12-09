package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
 * fix/room-glyphs (the user: "The back glyph in the map room is redundant. Also the left and right button glyphs are missing for map
 * and quests"). Off-device, the REAL rooms:
 *  - the Map room's legend: no "B Back" where B goes Home (the map, its quest list): the room bar's swirl already carries that B;
 *  - the Map room's D-pad prompts ("D-pad right Quests" on the map, "D-pad left World Map" in the list) and the Dungeons button's D-pad
 *    down: their glyphs have art in every BUTTON GLYPHS set (Nintendo named rev_left / rev_right / rev_down, which the kit has not: the
 *    words stood there with no button; the D-pad is the generic gen_ set, as Home's map draws it);
 *  - the Dungeons mode (a sub-view: its B steps back, list -> map, page -> list): its B Back in the header's right end, as the same
 *    room's Polestar menu shows its own, not in the bubble over the room bar;
 *  - the Quests room's tabs (Quests / Polestar / Questie) for the before / after pictures (unchanged: L / R at the row's ends already).
 * RG_SHOTS_DIR = the pictures' folder; RG_ART_ROOT = an art root (ui, fonts; default E:/wow-build/runtime-art/r1/files).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class RoomGlyphsShotsTest {
    private val out: File? = System.getenv("RG_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val artSrc = File(System.getenv("RG_ART_ROOT") ?: "E:/wow-build/runtime-art/r1/files")
    private var n = 0

    @After fun forget() {
        CastSettings.buttonLayout = CastSettings.ButtonLayout.NINTENDO
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, null)
    }

    private fun kit() = assumeTrue("the kit's glyphs ($artSrc)", File(artSrc, "ui/kit/pad_gen_right.png").canRead())

    private fun art(): File {
        val root = File("build/tmp/rglyph-art").absoluteFile
        for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(artSrc, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
        val wm = File(root, "worldmap/1429").apply { mkdirs() }
        File(root, "worldmap/manifest.json").writeText(JSONObject().put("1429", JSONObject()).toString())
        File(wm, "index.json").writeText(JSONObject().put("uiMapID", 1429).put("name", "Elwynn Forest").put("mapType", 3).put("parent", 0)
            .put("w", 1002).put("h", 668).toString())
        val pic = File(wm, "base.webp")
        if (!pic.isFile) {
            val b = Bitmap.createBitmap(1002, 668, Bitmap.Config.ARGB_8888)
            Canvas(b).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 1002f, 668f, Color.rgb(74, 96, 52), Color.rgb(40, 58, 34), Shader.TileMode.CLAMP) })
            pic.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val rt = File(root, DungeonAtlasStep.FILE)
        val src = listOf(File("../dsforever/src/test/resources/dungeon-fixtures/runtime.json"), File("dsforever/src/test/resources/dungeon-fixtures/runtime.json"))
            .first { it.isFile }
        rt.parentFile?.mkdirs(); src.copyTo(rt, overwrite = true)
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
        return root
    }

    private fun frames(v: View, k: Int = 4): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until k) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            ShadowLooper.idleMainLooper()
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        }
        return b
    }
    private fun save(name: String, b: Bitmap) {
        val d = out ?: return
        d.mkdirs()
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun <T> field(o: Any, name: String): T {
        val f = o.javaClass.getDeclaredField(name); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(o) as T
    }

    // ------------------------------------------------------------------------------------------------ the Map room

    private fun questsDoc(): JSONObject {
        val a = JSONArray()
        for ((slot, q) in listOf(7 to "Kobold Camp Cleanup", 33 to "Wolves Across the Border", 46 to "Bounty on Murlocs").withIndex())
            a.put(JSONObject().put("id", q.first).put("title", q.second).put("zone", "Elwynn Forest").put("lv", 8).put("slot", slot + 1).put("watch", 1)
                .put("obj", JSONArray().put(JSONObject().put("t", "Kobold Vermin slain: 4/10").put("have", 4).put("need", 10))))
        return JSONObject().put("list", a).put("plv", 9).put("maxQ", 25)
    }

    private fun mapRoom(): WorldMapRoomView {
        art()
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = WorldMapRoomView(act)
        act.setContentView(v)
        v.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while ((!field<Boolean>(v, "artReady") || v.dungeons.atlas.shipped == 0) && System.currentTimeMillis() < until) {
            ShadowLooper.idleMainLooper(); Thread.sleep(10)
        }
        v.onQuests(questsDoc())
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        v.onShown()
        frames(v, 10)
        return v
    }
    private fun press(v: WorldMapRoomView, k: String) { v.onPad(JSONObject().put("k", k).put("n", ++n)); frames(v, 2) }

    /** the legend's prompts now: (glyph names, words) */
    private fun prompts(v: WorldMapRoomView): List<Pair<List<String>, String>> {
        val m = WorldMapRoomView::class.java.getDeclaredMethod("legendPrompts").apply { isAccessible = true }
        return (m.invoke(v) as List<*>).map { p -> field<List<String>>(p!!, "glyphs") to field<String>(p, "text") }
    }
    private fun glyph(v: WorldMapRoomView, k: String): String =
        WorldMapRoomView::class.java.getDeclaredMethod("glyph", String::class.java).apply { isAccessible = true }.invoke(v, k) as String
    /** the picture UiKit.pad would draw for [g], null = none (the words with no button) */
    private fun picture(g: String): Bitmap? = UiKit.tex("pad_" + Glyphs.translate(g, CastSettings.buttonLayout)) ?: UiKit.tex("pad_$g")

    @Test fun mapLegendHasNoHomeBackAndItsDpadGlyphsDraw() {
        kit()
        val v = mapRoom()
        save("map_01_map.png", frames(v))
        val map = prompts(v)
        assertTrue("D-pad right Quests on the map ($map)", map.any { it.second == "Quests" })
        press(v, "PADDRIGHT")
        save("map_02_quest_list.png", frames(v))
        val list = prompts(v)
        assertTrue("D-pad left World Map in the list ($list)", list.any { it.second == "World Map" })
        for ((where, ps) in listOf("map" to map, "list" to list)) {
            assertFalse("no B Back on the $where: B is Home there, the bar's swirl says it ($ps)", ps.any { it.second == "Back" })
        }
        for (layout in CastSettings.ButtonLayout.values()) {
            CastSettings.buttonLayout = layout
            for (k in listOf("left", "right", "up", "down", "a", "b", "x", "y", "lb", "rb"))
                assertNotNull("$layout: the Map room's \"$k\" (${glyph(v, k)}) has a picture", picture(glyph(v, k)))
        }
    }

    @Test fun dungeonsBackInTheHeader() {
        kit()
        val v = mapRoom()
        press(v, "PADDDOWN")
        assertTrue(v.dungeons.on)
        assertEquals(DungeonAtlas.View.LIST, v.dungeons.nav.view)
        val list = frames(v)
        save("map_03_dungeons_list.png", list)
        val box = RectF(field<RectF>(v, "legendBox"))
        val top = field<Float>(v, "TOP")
        // a dungeon's page (the player in the Deadmines): its B Back in the header too
        v.onDungeon(JSONObject().put("type", "dungeon").put("v", "dg2").put("inst", 1).put("id", 36).put("zone", "The Deadmines")
            .put("sub", "Mast Room").put("ev", "enter").put("kn", 0).put("dn", "The Deadmines").put("it", "party").put("k", JSONObject()))
        frames(v, 2)
        assertEquals(DungeonAtlas.View.PAGE, v.dungeons.nav.view)
        save("map_04_dungeon_page.png", frames(v))
        val pageBox = RectF(field<RectF>(v, "legendBox"))
        assertTrue("the list's B Back in the header's right end ($box, header $top)", box.centerY() < top && box.right > W - 40f)
        assertTrue("the page's B Back in the header's right end ($pageBox)", pageBox.centerY() < top && pageBox.right > W - 40f)
        // B still steps back: the page to the list, the list to the map
        press(v, "PAD2")
        assertEquals(DungeonAtlas.View.LIST, v.dungeons.nav.view)
        press(v, "PAD2")
        assertFalse(v.dungeons.on)
    }

    // ------------------------------------------------------------------------------------------------ the Quests room

    private fun arr(vararg x: Any?) = JSONArray(x.toList())

    @Test fun questsRoomTabs() {
        kit()
        art()
        Settings.init(app); HomeSettings.init(app)
        Settings.polestarGuide = PolestarGuide.ON
        val q = QuestsView(app, { null }, { })
        q.update(questsDoc())
        q.onPolestarDoc(JSONObject().put("type", "pguide").put("v", "pg1").put("have", true).put("none", true).put("tb", true))
        q.onQuestieDoc(JSONObject().put("type", "qie").put("ok", true).put("set", 1001).put("n", 1).put("c", 1).put("t", 9).put("hm", 1429)
            .put("hn", "Elwynn Forest").put("z", arr(arr(12, 7, 21, 6, 1429))).put("zn", JSONObject().put("12", "Elwynn Forest")))
        q.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        q.layout(0, 0, W, H)
        q.onShown()
        assertTrue(q.psShows() && q.qieShows())
        save("quests_01_quests_tab.png", frames(q))
        for ((i, name) in listOf("quests_02_polestar_tab.png", "quests_03_questie_tab.png").withIndex()) {
            q.onDirect(DirectPadKeys.RB); frames(q, 2)
            assertEquals(i + 1, field<Int>(q, "tab"))
            save(name, frames(q))
        }
    }
}
