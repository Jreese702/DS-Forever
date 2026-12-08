package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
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
 * cb23 HOME'S + -> THE SLOT'S CHOOSER, PICTURED (the user, 2026-12-08: "when adding a skill to it it opens the controller menu but not the
 * bind menu for that button?"): the real Home bar ([CastStripView], a LEFT half) - slot 3 blank, its + after the first tap, the second
 * tap asking for the chooser - then the real Controller room ([ControllerView]) opened the way the host opens it for the + (on Tap to
 * cast, slot 3), the add-on's echo on that slot, the chooser (the app's at once, then the add-on's, which the D-pad walks), and the bar
 * with the pick on slot 3. PLUS_SHOTS_DIR: the pictures (plus_0 .. plus_6); CLOCK_ART_ROOT: the art root.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlusChooserShotsTest {
    private val out: File? = System.getenv("PLUS_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 960

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        CastStripModel.States.put(emptyMap())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        sideWas = HomeSettings.castBarSide
        HomeSettings.castBarSide = CastStripModel.Side.BOTH                 // the bar on (Settings), as on the user's Home
    }
    private var sideWas: CastStripModel.Side? = null
    @After fun down() { CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null; sideWas?.let { HomeSettings.castBarSide = it } }

    // 1 Lightning Bolt, 2 Healing Wave, 3 - (the + 's slot), 4 a potion stack
    private fun doc(withPick: Boolean) = JSONObject("""{"type":"castbar","v":"cb19","n":8,"any":1,"mac":1,"pick":8,"pp":[39,19],"fl":1,"e":[
        {"s":1,"id":403,"i":136048,"c":0},{"s":2,"id":331,"i":136052,"c":1},""" +
        (if (withPick) """{"s":3,"id":324,"i":136051,"c":2},""" else "") +
        """{"s":4,"k":"item","id":118,"n":"Minor Healing Potion","i":134829,"ct":7,"cons":1,"c":3}]}""")

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    private fun pause(ms: Long) { ShadowSystemClock.advanceBy(Duration.ofMillis(ms)); ShadowLooper.idleMainLooper() }

    /** Home's foot: the bar (a LEFT half) on the page's ground */
    private fun homeShot(strip: CastStripView, sx: Float, sy: Float): Bitmap {
        repeat(2) { ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        val g = UiKit.MODULE_GAP
        UiKit.module(c, android.graphics.RectF(g, g, w / 2f - 4f, sy - g))
        UiKit.module(c, android.graphics.RectF(w / 2f + 4f, g, w - g, h - g))
        c.save(); c.translate(sx, sy); strip.draw(c); c.restore()
        return b
    }
    private fun roomShot(v: ControllerView): Bitmap {
        repeat(2) { ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    private fun ctl(pos: Int, note: String, chooserRow: Int? = null): PadMapModel.Ctl {
        val c = JSONObject("""{"on":true,"focus":"buttons","set":1,"shown":1,"pos":$pos,"page":1,"view":"castbar","top":"normal",
            "lay":"swap","tcur":1,"note":"$note"}""")
        chooserRow?.let { c.put("chooser", JSONObject().put("list", "spells").put("row", it).put("id", if (it == 1) "403" else "331")) }
        return PadMapModel.parseCtl(JSONObject().put("type", "padtabctl").put("v", "p70").put("c", c))!!
    }

    @Test fun thePlusLandsInTheSlotsChooser() {
        val bar = CastStripModel.parse(doc(false))!!
        CastStripModel.Live.set(bar)
        // ---- Home: the bar, slot 3 blank; the first tap shows its +; the second asks for the chooser
        val edits = ArrayList<CastBarArrange.Act>()
        val strip = CastStripView(app) { }
        strip.side = CastStripModel.Side.LEFT
        strip.update(bar)
        strip.onEdit = { a -> edits += a }
        val pl = CastStripModel.place(CastStripModel.Side.LEFT, w.toFloat(), h.toFloat(), UiKit.MODULE_GAP)!!
        strip.measure(View.MeasureSpec.makeMeasureSpec(pl.w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pl.h.toInt(), View.MeasureSpec.EXACTLY))
        strip.layout(pl.l.toInt(), pl.t.toInt(), (pl.l + pl.w).toInt(), (pl.t + pl.h).toInt())
        save(homeShot(strip, pl.l, pl.t), "plus_0_home_slot3_blank")
        val s3 = strip.slotRect(2)
        fun tap() {
            val t = SystemClock.uptimeMillis()
            strip.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, s3.centerX(), s3.centerY(), 0)); pause(40)
            strip.onTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, s3.centerX(), s3.centerY(), 0)); pause(400)
        }
        tap()
        assertEquals(2, strip.armed)
        save(homeShot(strip, pl.l, pl.t), "plus_1_first_tap_shows_plus")
        tap()
        assertEquals("the second tap asks for slot 3's chooser", listOf<CastBarArrange.Act>(CastBarArrange.Act.Add(2)), edits)

        // ---- the host's onCastAdd: the Controller room opened on Tap to cast, slot 3, the chooser owed
        val cells = ArrayList<List<Pair<String, Int>>>()
        val v = ControllerView(app, { c -> cells += c; true })
        v.update(SpellsModel.parse(JSONObject(ChooserGridShotsTest.BOOK))!!)
        v.onPadMap(PadMapModel.parse(JSONObject(ChooserGridShotsTest.MAP))!!)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        v.openOnCastBar("castbar", 3, chooser = true)
        assertTrue(v.enterOwed())
        save(roomShot(v), "plus_2_room_on_tap_to_cast_slot3")
        // the add-on's echo: the room on the bar's slot 3 -> the chooser at once, and the add-on's own asked for
        cells.clear()
        v.onPadTabCtl(ctl(3, "touch-pos"))
        assertTrue(v.page().chooserOpen())
        assertEquals(listOf(PadMapModel.chooseCells()), cells)
        save(roomShot(v), "plus_3_chooser_at_the_echo")
        v.onPadTabCtl(ctl(3, "chooser", chooserRow = 1))
        assertTrue(v.page().chooserOpen())
        save(roomShot(v), "plus_4_addons_chooser_on_slot3")
        v.onPadTabCtl(ctl(3, "row", chooserRow = 2))
        assertTrue("the D-pad walks the chooser", v.page().chooserOpen())
        save(roomShot(v), "plus_5_dpad_walked_the_chooser")

        // ---- A put it on slot 3 (castbarack put s 3 = Home back): the bar shows it
        assertTrue(CastBarArrange.addDone(3, "put", true, 3, false))
        strip.update(CastStripModel.parse(doc(true))!!)
        save(homeShot(strip, pl.l, pl.t), "plus_6_home_slot3_set")
    }
}
