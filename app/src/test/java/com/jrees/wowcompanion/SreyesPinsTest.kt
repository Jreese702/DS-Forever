package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * Boss pins on Santiago Reyes's maps: their default spots, never on his watermark. feat/dungeon-journal (the user, 2026-12-10: "in the
 * maps why can we still place bosses?"; their pick: remove the placing): no edit mode any more - the spots a player placed before (kept per
 * dungeon as fractions of his picture in the app's own preferences) are still read and win over the defaults; nothing writes them now.
 * FDA_SHOTS_DIR = where the shots go (each of his four with its pins).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SreyesPinsTest {
    private class MapKv : SreyesPins.Kv {
        val m = HashMap<String, String>()
        override fun get(k: String) = m[k]
    }
    private val names = listOf("First Boss", "Second Boss", "Third Boss")

    @Test fun neverOnHisWatermarkOrFrame() {
        for (id in SreyesMaps.FILES.keys) {
            var i = 0
            while (i <= 100) {
                var j = 0
                while (j <= 100) {
                    val (x, y) = SreyesPins.clamp(id, i / 100.0, j / 100.0)
                    assertTrue("$id ($i, $j) inside the frame", x >= SreyesPins.FRAME.l + SreyesPins.PIN_R - 1e-9 && x <= SreyesPins.FRAME.r - SreyesPins.PIN_R + 1e-9 &&
                        y >= SreyesPins.FRAME.t + SreyesPins.PIN_R - 1e-9 && y <= SreyesPins.FRAME.b - SreyesPins.PIN_R + 1e-9)
                    for (m in SreyesPins.marks(id)) assertFalse("$id ($i, $j) -> ($x, $y) off the watermark", m.grow(SreyesPins.PIN_R - 1e-6).has(x, y))
                    j += 2
                }
                i += 2
            }
        }
        // a free spot is kept as it is; a spot on the watermark goes to its nearest clear edge
        assertEquals(0.4 to 0.5, SreyesPins.clamp("lordaeron", 0.4, 0.5))
        val (x, y) = SreyesPins.clamp("lordaeron", 0.8, 0.9)
        assertEquals(0.8, x, 1e-9); assertTrue(y < SreyesPins.MARK_BOTTOM_RIGHT.t)
        assertEquals(2, SreyesPins.marks("wetdig").size)
    }

    @Test fun defaultSpotsForHisFourOverriddenByTheirOwn() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "companion/app/src/main/assets").isDirectory }
        val table = org.json.JSONObject(File(root, "companion/app/src/main/assets/dungeons/dungeons.json").readText()).getJSONArray("dungeons")
        val bosses = (0 until table.length()).map { table.getJSONObject(it) }.associate { o ->
            o.getString("id") to o.getJSONArray("bosses").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("n") } } }
        val want = mapOf("lordaeron" to 7, "thanes" to 4, "dalaran" to 6, "wetdig" to 4)
        for ((id, n) in want) {
            val d = SreyesPins.defaultsOf(id)
            assertEquals(id, n, d.size)
            for (name in d.keys) assertTrue("$id: $name is in the boss list", name in bosses.getValue(id))
            for ((_, p) in d) for (m in SreyesPins.marks(id)) assertFalse("$id off the watermark", m.grow(SreyesPins.PIN_R - 1e-6).has(p.first, p.second))
        }
        assertEquals(listOf("Witherfang", "The Baron", "Viktor the Vile", "The Abandoned", "Bjork", "Rath'mael", "Lordaeron Captain"), bosses["lordaeron"])
        assertEquals(8, bosses.getValue("dalaran").size)                 // two in the Underbelly: no default spot
        assertEquals(2, SreyesPins.unplaced(bosses.getValue("dalaran"), SreyesPins.defaultsOf("dalaran")))
        assertNotNull(SreyesPins.entrance("lordaeron")); assertNotNull(SreyesPins.entrance("thanes")); assertNull(SreyesPins.entrance("dalaran"))
        // a spot the player placed before (the old edit mode) still wins for that boss
        assertEquals(7, SreyesPins.Store(MapKv()).of("lordaeron").size)
        assertTrue(SreyesPins.Store(MapKv()).own("lordaeron").isEmpty())
        val kv = MapKv().apply { m["pins.lordaeron"] = SreyesPins.Store.encode(mapOf("Bjork" to (0.5 to 0.5))) }
        val st = SreyesPins.Store(kv)
        assertEquals(0.5 to 0.5, st.of("lordaeron")["Bjork"]); assertEquals(7, st.of("lordaeron").size)
    }

    @Test fun earlierSpotsAreReadPerDungeon() {
        // what the old edit mode saved: one key per dungeon, fractions of his picture
        val kv = MapKv()
        kv.m["pins.dunA"] = SreyesPins.Store.encode(mapOf("First Boss" to (0.25 to 0.40)))
        kv.m["pins.dunB"] = SreyesPins.Store.encode(mapOf("Second Boss" to (0.5 to 0.5)))
        val st = SreyesPins.Store(kv)
        assertEquals(0.25 to 0.40, st.of("dunA")["First Boss"])
        assertNull(st.of("dunA")["Second Boss"])
        assertEquals(2, SreyesPins.unplaced(names, st.of("dunA")))
        assertEquals("the other dungeon keeps its pins", 0.5 to 0.5, st.of("dunB")["Second Boss"])
        // a spot saved on his watermark is read clamped off it
        kv.m["pins.lordaeron"] = SreyesPins.Store.encode(mapOf("Bjork" to (0.95 to 0.97)))
        val p = SreyesPins.Store(kv).of("lordaeron").getValue("Bjork")
        assertFalse(SreyesPins.MARK_BOTTOM_RIGHT.grow(SreyesPins.PIN_R - 1e-6).has(p.first, p.second))
        // a name with spaces and quotes round-trips; junk lines are dropped
        val m = mapOf("Lord \"X\", the 2nd" to (0.1 to 0.9))
        assertEquals(m, SreyesPins.Store.decode(SreyesPins.Store.encode(m)))
        assertTrue(SreyesPins.Store.decode("garbage\nx\u001F2.0\u001F0.1").isEmpty())
    }

    @Test fun placingIsGone() {
        // the user's pick: no hand placement - no editor, no writer, no Y entry or button on the page
        val src = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "companion/app/src/main/java/com/jrees/wowcompanion") }.first { it.isDirectory }
        assertTrue(runCatching { Class.forName("com.jrees.wowcompanion.SreyesPins\$Editor") }.isFailure)
        assertFalse(SreyesPins.Store::class.java.methods.any { it.name == "put" || it.name == "reset" })
        val pane = File(src, "DungeonAtlasPane.kt").readText()
        for (bad in listOf("Place bosses", "PLACE_HOW", "RESET_ASK", "stickCarries", "fun drag(", "\"PAD4\"")) assertFalse(bad, pane.contains(bad))
        assertFalse(File(src, "WorldMapRoomView.kt").readText().contains("PIN_STICK"))
    }

    // ---------------------------------------------------------------- the page, through the real room
    private val out: File? = System.getenv("FDA_SHOTS_DIR")?.let { File(it) }
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private fun save(name: String, b: Bitmap) { val d = out ?: return; d.mkdirs(); File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun frames(v: View, k: Int = 3): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until k) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper(); val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c) }
        return b
    }

    @Test fun hisMapsWithTheirPinsOnThePage() {
        val app = RuntimeEnvironment.getApplication()
        // the controller glyphs come from an art root (FDA_ART_ROOT: the player's own ui art, copied to build/tmp; none: words only)
        val root = File("build/tmp/sreyes-pins-art").absoluteFile
        System.getenv("FDA_ART_ROOT")?.let { src -> for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d)) }
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
        // the dungeon table's runtime join: the tests' fixture (as ForeverDungeonArtShotsTest)
        val fx = listOf(File("../dsforever/src/test/resources/dungeon-fixtures/runtime.json"), File("dsforever/src/test/resources/dungeon-fixtures/runtime.json")).first { it.isFile }
        File(root, DungeonAtlasStep.FILE).let { it.parentFile?.mkdirs(); fx.copyTo(it, overwrite = true) }
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        // a spot placed before the edit mode went: kept
        app.getSharedPreferences(SreyesPins.PREFS, android.content.Context.MODE_PRIVATE).edit().clear()
            .putString("pins.lordaeron", SreyesPins.Store.encode(mapOf("Bjork" to (0.30 to 0.45)))).commit()
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = WorldMapRoomView(act)
        act.setContentView(v)
        v.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while (v.dungeons.atlas.shipped == 0 && System.currentTimeMillis() < until) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        v.onShown()
        frames(v)
        val p = v.dungeons
        val d = p.atlas.byId("lordaeron")
        assertNotNull("Ruins of Lordaeron in the table", d); d!!
        for (id in listOf("thanes", "dalaran", "wetdig")) {
            val dd = p.atlas.byId(id) ?: continue
            p.openOn(dd, auto = false)
            assertEquals(id, SreyesPins.defaultsOf(id), p.placedOf(dd))
            save("dj_default_pins_$id.png", frames(v))
        }
        p.openOn(d, auto = false)
        assertEquals("the earlier spot wins", 0.30 to 0.45, p.placedOf(d)["Bjork"])
        assertEquals(SreyesPins.defaultsOf("lordaeron").size, p.placedOf(d).size)
        // Y does nothing on the page now (no edit mode)
        p.key("PAD4")
        save("dj_default_pins_lordaeron.png", frames(v))
        println("SREYES PINS: lordaeron bosses ${d.bosses.size}: ${d.bosses.map { it.name }}")
    }
}
