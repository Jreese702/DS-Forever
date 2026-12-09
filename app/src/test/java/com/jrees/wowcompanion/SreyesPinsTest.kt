package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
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
 * Boss pins on Santiago Reyes's maps, placed by hand (the user's pick, 2026-12-09: "I place them by hand"): kept per dungeon as
 * fractions of his picture in the app's own preferences, never on his watermark, placed by controller (A picks, D-pad / stick moves,
 * A drops, B cancels, X + A resets) and by a finger's drag; the page shows them small and counts the rest "Not placed yet (n)".
 * FDA_SHOTS_DIR = where the shots go (the edit mode, a carried pin, the placed pins); the spots in the shots are made up for the look.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SreyesPinsTest {
    private class MapKv : SreyesPins.Kv {
        val m = HashMap<String, String>()
        override fun get(k: String) = m[k]
        override fun put(k: String, v: String) { m[k] = v }
        override fun remove(k: String) { m.remove(k) }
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

    @Test fun keptPerDungeonAsFractionsAndReset() {
        val kv = MapKv()
        val st = SreyesPins.Store(kv)
        st.put("lordaeron", "First Boss", 0.25, 0.40)
        st.put("dalaran", "Second Boss", 0.5, 0.5)
        // a fresh store over the same preferences reads them back (the app restarted)
        val again = SreyesPins.Store(kv)
        assertEquals(0.25 to 0.40, again.of("lordaeron")["First Boss"])
        assertNull(again.of("lordaeron")["Second Boss"])
        assertEquals(2, SreyesPins.unplaced(names, again.of("lordaeron")))
        again.reset("lordaeron")
        assertTrue(SreyesPins.Store(kv).of("lordaeron").isEmpty())
        assertEquals("the other dungeon keeps its pins", 0.5 to 0.5, SreyesPins.Store(kv).of("dalaran")["Second Boss"])
        // only the app's own key per dungeon
        assertEquals(setOf("pins.dalaran"), kv.m.keys)
        // a name with spaces and quotes round-trips; junk lines are dropped
        val m = mapOf("Lord \"X\", the 2nd" to (0.1 to 0.9))
        assertEquals(m, SreyesPins.Store.decode(SreyesPins.Store.encode(m)))
        assertTrue(SreyesPins.Store.decode("garbage\nx\u001F2.0\u001F0.1").isEmpty())
    }

    @Test fun controllerPicksMovesDropsCancelsResets() {
        val st = SreyesPins.Store(MapKv())
        val e = SreyesPins.Editor()
        e.open("lordaeron", names, st)
        assertEquals(0, e.sel)
        e.key("PAD1", names, st)                              // A picks the first: it starts in the middle
        assertTrue(e.carrying); assertEquals(0.5, e.x, 1e-9)
        repeat(10) { e.key("PADDRIGHT", names, st) }          // D-pad: 1 % a press across, 1.5 % down (3 : 2)
        repeat(4) { e.key("PADDUP", names, st) }
        assertEquals(0.6, e.x, 1e-9); assertEquals(0.44, e.y, 1e-9)
        e.key("PAD1", names, st)                              // A drops: saved, the next boss selected
        assertFalse(e.carrying)
        assertEquals(0.6, st.of("lordaeron")["First Boss"]!!.first, 1e-9)
        assertEquals(1, e.sel)
        e.key("PAD1", names, st); e.key("PADDLEFT", names, st); e.key("PAD2", names, st)   // B cancels: nothing saved
        assertFalse(e.carrying); assertNull(st.of("lordaeron")["Second Boss"])
        e.key("PAD1", names, st); e.nudge(0.9, 0.9); e.key("PAD1", names, st)               // the stick into the watermark: clamped
        val p = st.of("lordaeron")["Second Boss"]!!
        assertFalse(SreyesPins.MARK_BOTTOM_RIGHT.grow(SreyesPins.PIN_R - 1e-6).has(p.first, p.second))
        // A on a placed boss picks it up where it is
        e.sel = 0; e.key("PAD1", names, st); assertEquals(0.6, e.x, 1e-9); e.key("PAD2", names, st)
        e.key("PAD3", names, st); assertTrue(e.confirmReset)  // X asks; B says no
        e.key("PAD2", names, st); assertFalse(e.confirmReset); assertEquals(2, st.of("lordaeron").size)
        e.key("PAD3", names, st); e.key("PAD1", names, st)    // X, then A: this dungeon's pins gone
        assertTrue(st.of("lordaeron").isEmpty())
        e.key("PAD2", names, st); assertFalse(e.on)           // B leaves the edit mode
    }

    @Test fun fingerDragsFromTheListOntoTheMap() {
        val st = SreyesPins.Store(MapKv())
        val e = SreyesPins.Editor()
        e.open("thanes", names, st)
        e.touchPick(2, names, st)
        assertTrue(e.carrying && e.finger && !e.fingerOnMap)
        e.touchMove(0.3, 0.3); e.touchUp(names, st)
        assertEquals(0.3 to 0.3, st.of("thanes")["Third Boss"])
        e.touchPick(0, names, st); e.touchMove(0.3, 0.3); e.touchMove(null, null); e.touchUp(names, st)  // lifted off the map
        assertFalse(e.carrying); assertNull(st.of("thanes")["First Boss"])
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

    @Test fun editModeAndPlacedPinsOnThePage() {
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
        app.getSharedPreferences(SreyesPins.PREFS, android.content.Context.MODE_PRIVATE).edit().clear().commit()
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
        assertTrue("it has bosses to place", d.bosses.isNotEmpty())
        p.openOn(d, auto = false)
        save("pins_0_his_map_nothing_placed.png", frames(v))
        assertTrue(p.canPlace(d))
        // Y: the edit mode
        p.key("PAD4"); assertTrue(p.edit.on)
        save("pins_1_edit_mode.png", frames(v))
        // A picks the first boss, the D-pad carries it (made-up spot, for the look)
        p.key("PAD1"); repeat(14) { p.key("PADDLEFT") }; repeat(6) { p.key("PADDUP") }
        save("pins_2_carrying_first_boss.png", frames(v))
        p.key("PAD1")
        // the rest by a finger's drag from its row (made-up spots)
        val spots = listOf(0.62 to 0.30, 0.48 to 0.66, 0.74 to 0.58, 0.30 to 0.70, 0.55 to 0.45)
        val r = android.graphics.RectF()
        val art = p.javaClass.getDeclaredField("sreyesRect").apply { isAccessible = true }.get(p) as android.graphics.RectF
        @Suppress("UNCHECKED_CAST")
        val rows = p.javaClass.getDeclaredField("bossHits").apply { isAccessible = true }.get(p) as ArrayList<Pair<android.graphics.RectF, Int>>
        for ((k, s) in spots.withIndex()) {
            val i = k + 1
            if (i >= d.bosses.size) break
            frames(v, 1)
            val row = rows.firstOrNull { it.second == i }?.first ?: break
            r.set(row)
            assertTrue(p.drag(MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()))
            val x = art.left + (s.first * art.width()).toFloat(); val y = art.top + (s.second * art.height()).toFloat()
            p.drag(MotionEvent.ACTION_MOVE, x, y)
            if (k == 0) save("pins_3_finger_drag.png", frames(v))
            assertTrue(p.drag(MotionEvent.ACTION_UP, x, y))
        }
        val placed = p.placedOf(d)
        assertEquals(minOf(d.bosses.size, 1 + spots.size), placed.size)
        for ((_, at) in placed) for (m in SreyesPins.marks("lordaeron")) assertFalse(m.grow(SreyesPins.PIN_R - 1e-6).has(at.first, at.second))
        // B: out of the edit mode, the pins stay (and in the app's own preferences)
        p.key("PAD2"); assertFalse(p.edit.on)
        save("pins_4_placed.png", frames(v))
        val again = SreyesPins.Store(SreyesPins.PrefsKv(app.getSharedPreferences(SreyesPins.PREFS, android.content.Context.MODE_PRIVATE)))
        assertEquals(placed, again.of("lordaeron"))
        // the reset question, then the reset
        p.key("PAD4"); p.key("PAD3")
        save("pins_5_reset_question.png", frames(v))
        p.key("PAD1"); assertTrue(p.placedOf(d).isEmpty()); p.key("PAD2")
        println("SREYES PINS: lordaeron bosses ${d.bosses.size}: ${d.bosses.map { it.name }}")
    }
}
