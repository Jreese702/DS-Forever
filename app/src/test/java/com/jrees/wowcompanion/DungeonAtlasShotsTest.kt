package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * feat/dungeon-atlas THE MAP ROOM'S DUNGEONS MODE, off-device (the user, 2026-12-07: "build our own dungeon atlas ... and then making
 * our own interface for it"): the REAL WorldMapRoomView with the shipped dungeons.json joined to a FIXTURE runtime read (the 1613
 * split: the game's names are read from the player's own files at runtime; here dungeon-fixtures/runtime.json stands in for that read,
 * copied into the art root as DungeonAtlasStep would write it - no shipped game data). Map.lua's "dungeon" document puts the player
 * into the Deadmines: the room opens on its page by itself (no plan baked: the simple layout); a kill ticks its boss; QuestieDB's
 * quests list; a subzone moves Scarlet Monastery's wing; a made-up baked plan (two storeys) draws, X steps its storey; B goes page ->
 * list -> map; leaving the dungeon closes a mode that opened by itself. Before the runtime read (a first launch) the list says the
 * dungeons are not ready and entering one opens nothing. DA_SHOTS_DIR = the pictures' folder; DA_ART_ROOT = an art root (ui, fonts).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DungeonAtlasShotsTest {
    private val out: File? = System.getenv("DA_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var n = 0

    /** the runtime read's fixture (tools/dungeon_atlas_build.py --fixture), written where DungeonAtlasStep writes the device's */
    private fun runtimeFixture(root: File, on: Boolean) {
        val dst = File(root, DungeonAtlasStep.FILE)
        if (!on) { dst.delete(); return }
        val src = listOf(File("../dsforever/src/test/resources/dungeon-fixtures/runtime.json"), File("dsforever/src/test/resources/dungeon-fixtures/runtime.json"))
            .first { it.isFile }
        dst.parentFile?.mkdirs(); src.copyTo(dst, overwrite = true)
    }

    private fun art(runtime: Boolean = true, gameMaps: Map<Int, List<String>>? = null, made: Set<Int>? = null): File {
        val root = File("build/tmp/datlas-art").absoluteFile
        System.getenv("DA_ART_ROOT")?.let { src ->
            for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
        }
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
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
        runtimeFixture(root, runtime)
        gameMapsFixture(root, gameMaps, made)
        return root
    }

    /**
     * 1616: what DungeonMapStep would make, for the floors of [gameMaps] (uiMap -> its room names; null = the step has not run): each
     * floor's base.webp is a PLAIN TEST PICTURE drawn here (a parchment sheet with a grid and the floor's number: no game art in the repo)
     * unless DA_GAME_MAPS names a folder of <uiMap>.webp pictures stitched on this PC from its own game files (outside the repo), for
     * the real-art shots. [made] = the floors the index lists (default all of them).
     */
    private fun gameMapsFixture(root: File, gameMaps: Map<Int, List<String>>?, made: Set<Int>?) {
        val dir = File(root, DungeonMaps.DIR)
        dir.deleteRecursively()
        if (gameMaps == null) return
        val real = System.getenv("DA_GAME_MAPS")?.let { File(it) }?.takeIf { it.isDirectory }
        val listed = made ?: gameMaps.keys
        for (ui in listed) {
            val f = File(dir, "$ui/base.webp").apply { parentFile?.mkdirs() }
            val pic = real?.let { File(it, "$ui.webp") }?.takeIf { it.isFile }
            if (pic != null) { pic.copyTo(f, overwrite = true); continue }
            val b = Bitmap.createBitmap(1002, 668, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawColor(Color.rgb(196, 170, 120))
            val line = Paint().apply { color = Color.rgb(150, 124, 84); strokeWidth = 2f }
            for (x in 0..1002 step 100) c.drawLine(x.toFloat(), 0f, x.toFloat(), 668f, line)
            for (y in 0..668 step 100) c.drawLine(0f, y.toFloat(), 1002f, y.toFloat(), line)
            c.drawRect(8f, 8f, 994f, 660f, Paint().apply { style = Paint.Style.STROKE; strokeWidth = 10f; color = Color.rgb(96, 70, 40) })
            c.drawText("TEST PICTURE  uiMap $ui", 40f, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 46f; color = Color.rgb(70, 50, 28) })
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
        File(root, DungeonMaps.INDEX).writeText(DungeonMaps.Index(listed, gameMaps.filterKeys { it in listed }).toJson().toString())
    }

    /** a made-up bake of Scarlet Monastery (map 189): one building, two storeys, in the pre-generation layout (models.json / places.json) */
    private fun plan(root: File): DungeonPlans.Source {
        val dir = File(root, "interiors").apply { mkdirs() }
        for (s in 0..1) {
            val b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val p = Paint().apply { color = if (s == 0) Color.rgb(150, 128, 96) else Color.rgb(110, 130, 150) }
            c.drawRect(20f, 20f, 380f, 120f, p)                       // a hall
            c.drawRect(160f, 120f, 240f, 280f, p)                     // a corridor
            if (s == 1) c.drawRect(240f, 200f, 380f, 280f, p)         // the upper storey's room
            File(dir, "sm1_$s.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val levels = JSONArray()
        for (s in 0..1) levels.put(JSONObject().put("img", "sm1_$s.png").put("z0", s * 10.0).put("z1", s * 10.0 + 9).put("lxmin", -100.0)
            .put("lxmax", 100.0).put("lymin", -75.0).put("lymax", 75.0).put("w", 400).put("h", 300))
        File(dir, "models.json").writeText(JSONObject().put("sm1", JSONObject().put("levels", levels)).toString())
        File(dir, "places.json").writeText(JSONObject().put("189", JSONArray().put(JSONObject().put("m", "sm1")
            .put("l2w", JSONArray().put(1000.0).put(-200.0).put(1.0).put(0.0))
            .put("wxmin", 900.0).put("wxmax", 1100.0).put("wymin", -275.0).put("wymax", -125.0))).toString())
        return object : DungeonPlans.Source {
            override fun places(map: Int) = File(dir, "places.json")
            override fun models(map: Int) = File(dir, "models.json")
            override fun file(name: String) = File(dir, name)
        }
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

    private fun room(runtime: Boolean = true, gameMaps: Map<Int, List<String>>? = null, made: Set<Int>? = null): WorldMapRoomView {
        art(runtime, gameMaps, made)
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = WorldMapRoomView(act)
        act.setContentView(v)
        v.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while ((!field<Boolean>(v, "artReady") || v.dungeons.atlas.shipped == 0 || v.dungeons.maps.maps.isEmpty()) && System.currentTimeMillis() < until) {
            ShadowLooper.idleMainLooper(); Thread.sleep(10)
        }
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        v.onShown()
        frames(v, 10)
        return v
    }
    private fun <T> field(v: WorldMapRoomView, name: String): T {
        val f = WorldMapRoomView::class.java.getDeclaredField(name); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(v) as T
    }
    private fun press(v: WorldMapRoomView, k: String) { v.onPad(JSONObject().put("k", k).put("n", ++n)); frames(v, 2) }
    private fun dungeon(inst: Int, id: Int?, sub: String, ev: String, kills: List<Pair<Int, String>> = emptyList(), dn: String = ""): JSONObject {
        val o = JSONObject().put("type", "dungeon").put("v", "dg2").put("inst", inst).put("zone", dn).put("sub", sub).put("ev", ev)
            .put("kn", kills.size).put("dn", dn).put("it", if (inst == 1) "party" else "none")
        if (id != null) o.put("id", id)
        o.put("k", if (kills.isEmpty()) JSONObject() else JSONArray(kills.map { (e, nm) -> JSONObject().put("e", e).put("n", nm) }))
        return o
    }
    private fun save(name: String, b: Bitmap) {
        val d = out ?: return
        d.mkdirs()
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theDungeonsMode() {
        val v = room()
        assertTrue("the shipped table joined with the runtime read", v.dungeons.atlas.ready && v.dungeons.atlas.dungeons.size == 26)
        save("01_map_with_dungeons_button.png", frames(v))
        assertFalse(v.dungeons.on)
        // D-pad down on the map: the list
        press(v, "PADDDOWN")
        assertTrue(v.dungeons.on)
        assertEquals(DungeonAtlas.View.LIST, v.dungeons.nav.view)
        save("02_list.png", frames(v))
        press(v, "PAD2")
        assertFalse("B on the list: the map again", v.dungeons.on)

        // the player enters the Deadmines: the room opens on its page by itself
        v.onDungeon(dungeon(1, 36, "Mast Room", "enter", dn = "The Deadmines"))
        frames(v, 2)
        assertTrue(v.dungeons.on && v.dungeons.auto)
        assertEquals("dm", v.dungeons.shownId)
        assertEquals(DungeonAtlas.View.PAGE, v.dungeons.nav.view)
        save("03_deadmines_entered_pin_map.png", frames(v))
        val dm = v.dungeons.atlas.byMap(36)!!
        v.onDungeon(dungeon(1, 36, "Mast Room", "kill", listOf(2741 to dm.bosses[0].name, 2742 to dm.bosses[1].name), "The Deadmines"))
        v.onDungeonQuests(JSONObject("""{"type":"qdbdq","v":"q77","a":{"1581":[[2040,"Underground Assault",20,15],[166,"The Defias Brotherhood",22,14],[214,"Red Silk Bandanas",17,14]]}}"""))
        val ticks = frames(v)
        save("04_deadmines_two_kills_quests_pins.png", ticks)
        assertTrue(DungeonAtlas.killed(dm.bosses[0], v.dungeons.killsOf(dm)) && !DungeonAtlas.killed(dm.bosses[2], v.dungeons.killsOf(dm)))

        // B: the list, B again: the map; leaving the dungeon later closes nothing more
        press(v, "PAD2")
        assertEquals(DungeonAtlas.View.LIST, v.dungeons.nav.view)
        press(v, "PAD2")
        assertFalse(v.dungeons.on)

        // Scarlet Monastery with a baked plan: the Library's subzone puts the page on its wing
        v.dungeonPlans.sourceOf = { plan(art()) }
        val sm = v.dungeons.atlas.byMap(189)!!
        val lib = sm.floors.first { it.id == "lib" }
        v.onDungeon(dungeon(1, 189, lib.sub.first(), "enter", dn = "Scarlet Monastery"))
        val until = System.currentTimeMillis() + 5_000L
        while (v.dungeonPlans.sheets.isEmpty() && System.currentTimeMillis() < until) { Thread.sleep(10); frames(v, 1) }
        assertEquals("sm", v.dungeons.shownId)
        assertEquals("lib", v.dungeons.floor)
        assertEquals("two storeys baked", 2, v.dungeonPlans.sheets.size)
        save("05_scarlet_library_plan_storey1.png", frames(v))
        press(v, "PAD3")
        assertEquals(1, v.dungeons.storey)
        save("06_scarlet_plan_storey2.png", frames(v))
        press(v, "PADRSHOULDER")
        assertEquals("RB: the next wing", "arm", v.dungeons.floor)
        save("07_scarlet_armory_tab.png", frames(v))

        // out of the dungeon: the mode that opened by itself closes
        v.onDungeon(dungeon(0, null, "Tirisfal Glades", "leave"))
        frames(v, 2)
        assertFalse(v.dungeons.on)
        save("08_left_dungeon_map.png", frames(v))
    }

    /** phase 2: placed pins on the plan (made-up positions inside the made-up bake; the shipped table has none placed yet) */
    @Test fun placedPinsFrameTheFloor() {
        val v = room()
        val a = v.dungeons.atlas
        val sm = a.byMap(189)!!
        val spots = mapOf("Houndmaster Loksey" to DungeonAtlas.Pin(1060.0, -140.0, 5.0), "Arcanist Doan" to DungeonAtlas.Pin(1040.0, -160.0, 15.0),
            "Interrogator Vishas" to DungeonAtlas.Pin(920.0, -260.0, 0.0))
        val placed = sm.copy(bosses = sm.bosses.map { b -> spots[b.name]?.let { b.copy(pin = it) } ?: b })
        v.dungeons.atlas = DungeonAtlas.Atlas(a.dungeons.map { if (it.id == "sm") placed else it })
        v.dungeonPlans.sourceOf = { plan(art()) }
        val lib = sm.floors.first { it.id == "lib" }
        v.onDungeon(dungeon(1, 189, lib.sub.first(), "enter", dn = "Scarlet Monastery"))
        val until = System.currentTimeMillis() + 5_000L
        while (v.dungeonPlans.sheets.isEmpty() && System.currentTimeMillis() < until) { Thread.sleep(10); frames(v, 1) }
        assertEquals(2, v.dungeonPlans.sheets.size)
        save("11_pins_library_framed.png", frames(v))
        press(v, "PADLSHOULDER")
        assertEquals("gy", v.dungeons.floor)
        save("12_pins_graveyard_framed.png", frames(v))
    }

    /** the shipped cMaNGOS pins with no plan baked: the pin map (the true places), the floor's pins framed */
    @Test fun shippedPinsWithoutAPlan() {
        val v = room()
        v.onDungeon(dungeon(1, 230, "", "enter", dn = "Blackrock Depths"))
        frames(v, 2)
        assertEquals("brd", v.dungeons.shownId)
        assertTrue(v.dungeons.atlas.byMap(230)!!.bosses.count { it.pin != null } >= 10)
        save("13_brd_pin_map.png", frames(v))
        val strat = v.dungeons.atlas.byMap(329)!!
        v.onDungeon(dungeon(1, 329, strat.floors[1].sub.firstOrNull() ?: "", "zone", dn = "Stratholme"))
        frames(v, 2)
        assertEquals("strat", v.dungeons.shownId)
        save("14_stratholme_pin_map_floor.png", frames(v))
        val dire = v.dungeons.atlas.byMap(429)!!
        v.onDungeon(dungeon(1, 429, dire.floors.first { it.id == "west" }.sub.first(), "zone", dn = "Dire Maul"))
        frames(v, 2)
        assertEquals("west", v.dungeons.floor)
        save("15_dire_maul_west_pin_map.png", frames(v))
    }

    /** the 1613 split: no runtime read yet (a first launch, no game files): the list says so; entering a dungeon opens nothing */
    @Test fun notReadyBeforeTheRuntimeRead() {
        val v = room(runtime = false)
        assertFalse(v.dungeons.atlas.ready)
        press(v, "PADDDOWN")
        assertTrue(v.dungeons.on)
        // fix/atlas-ready (2026-12-08, "Clear message + run it first"): the list says what it waits for
        assertEquals(DungeonAtlasPane.Wait.CLOSE_GAME, DungeonAtlasPane.waitFor(gameActive = false, step = ArtHarvest.currentStep,
            artRunning = ArtHarvest.state is ArtHarvest.State.Running, failure = ArtHarvest.lastFailure?.first))
        save("16_not_ready_list.png", frames(v))
        try {
            ArtHarvest.currentStep = DungeonAtlasStep.ID                      // the game closed: the read runs now
            save("16b_not_ready_reading_now.png", frames(v))
            ArtHarvest.currentStep = null
            ArtHarvest.lastFailure = "could not build dungeons: Map unreadable" to System.currentTimeMillis()
            save("16c_not_ready_read_failed.png", frames(v))
        } finally { ArtHarvest.currentStep = null; ArtHarvest.lastFailure = null }
        press(v, "PAD2")
        assertFalse(v.dungeons.on)
        v.onDungeon(dungeon(1, 36, "Mast Room", "enter", dn = "Deadmines"))
        frames(v, 2)
        assertFalse("nothing opens by itself on missing data", v.dungeons.on)
        press(v, "PADDDOWN")
        assertTrue(v.dungeons.on && v.dungeons.nav.view == DungeonAtlas.View.LIST)
        // the runtime read arrives (the art step is stamped): the table joins, the player's dungeon is known
        runtimeFixture(File("build/tmp/datlas-art").absoluteFile, true)
        v.reloadAtlas()
        val until = System.currentTimeMillis() + 5_000L
        while (!v.dungeons.atlas.ready && System.currentTimeMillis() < until) { Thread.sleep(10); frames(v, 1) }
        assertTrue(v.dungeons.atlas.ready)
        assertEquals("dm", DungeonAtlas.here(v.dungeons.atlas, v.dungeons.run)?.id)
        save("17_ready_after_the_read.png", frames(v))
    }

    @Test fun anUnlistedForeverDungeonStillOpens() {
        val v = room()
        v.onDungeon(dungeon(1, 2921, "", "enter", dn = "Naxxramas"))
        frames(v, 2)
        assertTrue(v.dungeons.on)
        assertEquals("map2921", v.dungeons.shownId)
        save("09_forever_unlisted_naxxramas.png", frames(v))
        val lordaeron = v.dungeons.atlas.byMap(2999)!!
        v.onDungeon(dungeon(1, 2999, "", "zone", dn = lordaeron.name))
        frames(v, 2)
        assertEquals(lordaeron.id, v.dungeons.shownId)
        save("10_forever_ruins_of_lordaeron.png", frames(v))
    }
    // ------------------------------------------------------------------ 1616: the game's own dungeon maps

    /** every floor of [maps] made (no room names but [subs]) */
    private fun floorsOf(vararg maps: Int, subs: Map<Int, List<String>> = emptyMap()): Map<Int, List<String>> {
        val r = DungeonMaps.parse(listOf(File("../companion/app/src/main/assets/${DungeonMaps.ASSET}"), File("companion/app/src/main/assets/${DungeonMaps.ASSET}"))
            .first { it.isFile }.readText())
        return maps.flatMap { m -> r.floors(m).map { it.ui to (subs[it.ui] ?: emptyList()) } }.toMap()
    }
    /** the picture of the shown floor decoded (the loader's thread) */
    private fun settleArt(v: WorldMapRoomView) {
        val until = System.currentTimeMillis() + 5_000L
        do { frames(v, 1); Thread.sleep(10) } while ((v.dungeons.mapArt.loading || v.dungeons.mapArt.bmp == null && !v.dungeons.mapArt.missing) && System.currentTimeMillis() < until)
        frames(v, 2)
    }

    @Test fun theGameMapsDraw() {
        val smLib = DungeonAtlas.resolve(DungeonAtlas.parse(app.assets.open(DungeonAtlasStep.ASSET).use { it.readBytes().toString(Charsets.UTF_8) }),
            DungeonAtlasStep.read(art())).byMap(189)!!.floors.first { it.id == "lib" }.sub.first()
        val v = room(gameMaps = floorsOf(36, 43, 189, 289, 230, 429, 229, 33, subs = mapOf(303 to listOf(smLib))))
        assertEquals(26, v.dungeons.maps.maps.size)
        // the Deadmines: the game's own map, its two floors as tabs, the bosses on theirs
        v.onDungeon(dungeon(1, 36, "Mast Room", "enter", dn = "The Deadmines"))
        settleArt(v)
        val dm = v.dungeons.shown()!!
        assertEquals(DungeonMaps.Show.ART, v.dungeons.showOf(dm))
        assertEquals(0, v.dungeons.gfloor)
        save("20_deadmines_game_map_floor1.png", frames(v))
        press(v, "PADRSHOULDER"); settleArt(v)
        assertEquals("RB: the game's next floor", 1, v.dungeons.gfloor)
        // the player's place, when the game gives one (it gives none inside on this client): VanCleef's spot
        val vc = dm.bosses.first { it.name == "Edwin VanCleef" }.pin!!
        v.dungeons.onPos(36, vc.x - 25.0, vc.y + 30.0)
        save("21_deadmines_game_map_floor2_player.png", frames(v))
        v.onDungeon(dungeon(1, 36, "Mast Room", "kill", listOf(639 to "Edwin VanCleef"), "The Deadmines"))
        assertEquals("the last kill's floor", 1, v.dungeons.gfloor)
        press(v, "PADRSHOULDER")
        assertEquals("RB wraps", 0, v.dungeons.gfloor)
        press(v, "PAD2"); press(v, "PAD2")
        assertFalse(v.dungeons.on)

        // Scarlet Monastery: the Library's subzone puts the page on the Library's game floor, its wing with it
        v.onDungeon(dungeon(1, 189, smLib, "enter", dn = "Scarlet Monastery"))
        settleArt(v)
        assertEquals(1, v.dungeons.gfloor)
        assertEquals("lib", v.dungeons.floor)
        save("22_scarlet_library_game_map.png", frames(v))
        press(v, "PADRSHOULDER"); settleArt(v)
        assertEquals("arm", v.dungeons.floor)
        save("23_scarlet_armory_game_map.png", frames(v))

        // Scholomance: its stacked floors, each boss on its own (the rooms' boxes)
        v.onDungeon(dungeon(1, 289, "", "enter", dn = "Scholomance"))
        press(v, "PADRSHOULDER"); press(v, "PADRSHOULDER"); settleArt(v)
        assertEquals(2, v.dungeons.gfloor)
        save("24_scholomance_floor3_game_map.png", frames(v))
        press(v, "PADRSHOULDER"); settleArt(v)
        save("25_scholomance_floor4_game_map.png", frames(v))

        // Blackrock Depths, Dire Maul (six floors), Wailing Caverns, Shadowfang Keep, Lower Blackrock Spire
        v.onDungeon(dungeon(1, 230, "", "enter", dn = "Blackrock Depths")); settleArt(v)
        save("26_brd_floor1_game_map.png", frames(v))
        press(v, "PADRSHOULDER"); settleArt(v)
        save("27_brd_floor2_game_map.png", frames(v))
        v.onDungeon(dungeon(1, 429, "", "enter", dn = "Dire Maul")); settleArt(v)
        assertEquals(6, v.dungeons.gameFloors(v.dungeons.shown()!!).size)
        save("28_dire_maul_floor1_game_map.png", frames(v))
        press(v, "PADLSHOULDER"); settleArt(v)
        assertEquals("LB wraps to the last", 5, v.dungeons.gfloor)
        save("29_dire_maul_floor6_game_map.png", frames(v))
        v.onDungeon(dungeon(1, 43, "", "enter", dn = "Wailing Caverns")); settleArt(v)
        save("30_wailing_caverns_game_map.png", frames(v))
        v.onDungeon(dungeon(1, 33, "", "enter", dn = "Shadowfang Keep"))
        repeat(5) { press(v, "PADRSHOULDER") }; settleArt(v)
        save("31_shadowfang_floor6_game_map.png", frames(v))
        v.onDungeon(dungeon(1, 229, "", "enter", dn = "Blackrock Spire")); settleArt(v)
        save("32_lbrs_floor1_game_map.png", frames(v))
        // our hand placements (the user's pick): each Lower Spire boss on its one floor, the Upper Spire's on none
        for (n in 2..6) { press(v, "PADRSHOULDER"); settleArt(v); save("32_lbrs_floor${n}_game_map.png", frames(v)) }
        assertEquals(5, v.dungeons.gfloor)
        // a dungeon the game has no map art for: unchanged, nothing said
        v.onDungeon(dungeon(1, 2784, "", "enter", dn = "Demon Fall Canyon"))
        frames(v, 2)
        assertEquals(DungeonMaps.Show.NONE, v.dungeons.showOf(v.dungeons.shown()!!))
        save("33_forever_dungeon_no_game_art.png", frames(v))
    }

    /** before the step has made them: today's drawing, and a plain line saying the game's map comes while WoW is closed */
    @Test fun whileTheGameMapsBuild() {
        val v = room(gameMaps = null)
        v.onDungeon(dungeon(1, 36, "Mast Room", "enter", dn = "The Deadmines"))
        frames(v, 2)
        assertEquals(DungeonMaps.Show.BUILDING, v.dungeons.showOf(v.dungeons.shown()!!))
        save("34_deadmines_building_while_closed.png", frames(v))
        try {
            ArtHarvest.currentStep = DungeonMapStep.ID
            save("35_deadmines_building_now.png", frames(v))
            ArtHarvest.currentStep = null
            ArtHarvest.lastFailure = "could not build ${DungeonMapStep.ID}: no dungeon map floor could be read" to System.currentTimeMillis()
            save("36_deadmines_building_failed.png", frames(v))
        } finally { ArtHarvest.currentStep = null; ArtHarvest.lastFailure = null }
    }

    /** a floor whose picture did not read: today's drawing for it, said so; the other floor draws the game's map */
    @Test fun aFloorThatDidNotRead() {
        val v = room(gameMaps = floorsOf(36), made = setOf(291))
        v.onDungeon(dungeon(1, 36, "Mast Room", "enter", dn = "The Deadmines"))
        settleArt(v)
        assertEquals(DungeonMaps.Show.ART, v.dungeons.showOf(v.dungeons.shown()!!))
        press(v, "PADRSHOULDER"); frames(v, 2)
        assertEquals(1, v.dungeons.gfloor)
        save("37_deadmines_floor2_not_read.png", frames(v))
    }
}
