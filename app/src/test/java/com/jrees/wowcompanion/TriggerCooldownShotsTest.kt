package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * COOLDOWNS ON THE TRIGGER LAYERS AND THE TAP-TO-CAST BAR (GitHub issues 602 "Please make the ZL/ZR actions show cooldowns" and 630
 * "Please add the cooldown timers on L2/R2 bars and tactile bar!"; ActionBar tcd1 / cb17): the real [CastView] band held on ZL in a
 * fight - its bar slot cooling (the state says cd = 1, the times secret), its In-combat spell (HomeFightFace.trigFights) cooling and a
 * place on the GCD - draws the dark sweep from the add-on's `trigcd` (before: the dim alone, or nothing on the In-combat spell); a trigger
 * layer's places never show on the bare layer, whose own slots have places of their own (issue 720, tcd2: the bare D-pad with the toolbar
 * off); the Controller room's picture of the layer too. The real [CastStripView] draws `castcd` on a macro, a mount and
 * a pet's spell (before: spells only). The new calls are made by reflection so this test compiles against an app without them (and
 * fails there). TRIGCD_SHOTS_DIR: the renders (CLOCK_ART_ROOT: the art root, laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TriggerCooldownShotsTest {
    private val out: File? = System.getenv("TRIGCD_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val ww = 1240
    private val hh = 354

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    // ---------------------------------------------------------------- the new calls, by reflection (absent = the red run)
    @Suppress("UNCHECKED_CAST")
    private fun parse(msg: JSONObject): Map<Int, PadMapModel.FaceCd>? {
        val m = PadMapModel::class.java.methods.firstOrNull { it.name == "parseTrigCd" } ?: error("no PadMapModel.parseTrigCd (tcd1)")
        return m.invoke(PadMapModel, msg) as Map<Int, PadMapModel.FaceCd>?
    }
    private fun trigCd(cast: CastView, cds: Map<Int, PadMapModel.FaceCd>) {
        val m = CastView::class.java.methods.firstOrNull { it.name == "trigCooldowns" } ?: error("no CastView.trigCooldowns (tcd1)")
        m.invoke(cast, cds, SystemClock.elapsedRealtime())
    }

    @Test fun theDocumentMapsToTheBandsKeys() {
        val m = parse(JSONObject("""{"type":"trigcd","v":"tcd2","k":{"lt3":{"d":10,"l":4,"e":true},"rt1":{"d":1.5,"l":1.2,"g":true},
            "lr8":{"d":30,"l":30},"n2":{"d":5,"l":2},"lt9":{"d":5,"l":2},"lt4":{"d":5,"l":0},"xx1":{"d":5,"l":2}}}"""))!!
        assertEquals("lt3 -> ZL (1) x 8 + 2; rt1 -> ZR (2) x 8 + 0; lr8 -> ZL+ZR (3) x 8 + 7; n2 -> the bare layer (0) x 8 + 1; a bad place " +
            "or none left: out", setOf(1, 10, 16, 31), m.keys)
        assertEquals(PadMapModel.FaceCd(10.0, 4.0, false, true), m[10])
        assertTrue("the GCD word", m[16]!!.gcd)
        assertEquals("no k: nothing runs", emptyMap<Int, PadMapModel.FaceCd>(), parse(JSONObject("""{"type":"trigcd","v":"tcd1"}""")))
        assertEquals("another document: not one", null, parse(JSONObject("""{"type":"facecd"}""")))
    }

    private val icons = listOf(136048, 136026, 135990, 136052, 135813, 136015, 135824, 136075)

    /** the band (Diamonds, 1:1 with the Thor's bottom screen) on [layer] ("lt" held or the bare one) in a fight; ZL's slot 1 cooling
     *  with secret times (cd = 1; [ready]: not cooling), ZL's 3 an In-combat spell (Flame Shock); [cds] the add-on's trigcd, null = none
     *  sent; [off]: slots 1 and 5 of every layer can't be used now (u = 0) */
    private fun band(lt: Boolean, cds: Map<Int, PadMapModel.FaceCd>?, room: Boolean = false, off: Boolean = false, ready: Boolean = false): Bitmap {
        val cast = CastView(app) { }
        cast.layout = if (room) CastView.Layout.FULL else CastView.Layout.DIAMONDS     // FULL = the Controller room's picture
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        fun layer(base: Int) = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "spell").put("id", base + p).put("i", icons[p - 1])) }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", layer(400)).put("lt", layer(500)).put("rt", layer(600)).put("lr", layer(700))))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        // the state in a fight: ZL's slot 1 and the bare slot 1 cooling, their times secret (no st / du: the dim alone before tcd1)
        fun st(cd: Int) = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("cd", if (p == 1 && !ready) cd else 0)
            .put("u", if (off && (p == 1 || p == 5)) 0 else 1)) }
        cast.update(JSONObject().put("hudS", JSONObject().put("g", 500.0).put("c", true)
            .put("L", JSONObject().put("n", st(1)).put("lt", st(1)).put("rt", st(0)).put("lr", st(0)))))
        cast.trigFights = mapOf(HomeFightFace.cmdKey(2, 3) to (135813 to 8050))      // ZL's 3: Flame Shock, In combat
        if (cds != null) trigCd(cast, cds)
        CastView::class.java.getDeclaredMethod("onPad", Boolean::class.java, Boolean::class.java, Boolean::class.java, Boolean::class.java)
            .apply { isAccessible = true }.invoke(cast, lt, false, false, false)
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))                          // past the layer switch's focus flash
        val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        cast.draw(c)
        return b
    }

    private fun diff(a: Bitmap, b: Bitmap): Int {
        var n = 0
        for (x in 0 until a.width step 2) for (y in 0 until a.height step 2) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }
    private fun darker(a: Bitmap, b: Bitmap): Int {
        fun lum(c: Int) = Color.red(c) + Color.green(c) + Color.blue(c)
        var n = 0
        for (x in 0 until a.width step 2) for (y in 0 until a.height step 2) if (lum(b.getPixel(x, y)) + 30 < lum(a.getPixel(x, y))) n++
        return n
    }

    // ZL's place 1 (key 8): its own cooldown, 60 % left; ZL's 3 (key 10): the In-combat spell's, 50 % left; ZL's 5 (key 12): the GCD
    private val cds get() = mapOf(8 to PadMapModel.FaceCd(20.0, 12.0, false, true), 10 to PadMapModel.FaceCd(12.0, 6.0, false, true),
        12 to PadMapModel.FaceCd(1.5, 1.2, true, true))

    @Test fun zlInAFightDrawsTheSweeps() {
        val none = band(lt = true, cds = null)
        val with = band(lt = true, cds = cds)
        save(none, "zl_fight_before_no_trigcd")
        save(with, "zl_fight_trigcd_sweeps")
        assertTrue("ZL in a fight: trigcd draws the dark sweeps (the bar slot, the In-combat spell, the GCD) - before only the dim",
            darker(none, with) > 1500)
        // each place on its own
        for ((key, what) in listOf(8 to "the bar slot", 10 to "the In-combat spell", 12 to "the GCD")) {
            val one = band(lt = true, cds = mapOf(key to cds[key]!!))
            assertTrue("ZL: $what's own sweep", darker(none, one) > 300)
        }
        // (issue 720: the state came before that end, so its "cooling" is the old word: no 50 % dim either)
        assertEquals("an entry that ran out (1 ms left, 600 ms ago) draws nothing: the icon as a ready one", 0,
            diff(band(lt = true, cds = null, ready = true), band(lt = true, cds = mapOf(8 to PadMapModel.FaceCd(20.0, 0.001, false, true)))))
    }

    /** issue 720: a slot that can't be used now stays grey under its cooldown's sweep - its own (ZL's 1) and the global one (ZL's 5) alike.
     *  1.0.60 took the grey off both, so a spell lit up as "ready" through its cooldown and after every cast */
    @Test fun notUsableStaysGreyUnderEitherCooldown() {
        val usable = band(lt = true, cds = cds)
        val off = band(lt = true, cds = cds, off = true)
        val offNone = band(lt = true, cds = emptyMap(), off = true)
        save(off, "zl_fight_not_usable")
        val cast = CastView(app) { }; cast.layout = CastView.Layout.DIAMONDS
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        fun colour(b: Bitmap, r: android.graphics.RectF): Int {          // the strongest colour right of the slot's middle (not under either pie)
            var m = 0
            for (x in (r.centerX() + r.width() * 0.12f).toInt()..(r.centerX() + r.width() * 0.3f).toInt()) for (y in (r.centerY() - 2f).toInt()..(r.centerY() + 6f).toInt()) {
                val c = b.getPixel(x, y); m = maxOf(m, maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c)))
            }
            return m
        }
        // ZL's 1 = the D-pad's left (drawn 0); ZL's 5 = X, on top of the faces (drawn 5)
        for ((drawn, what) in listOf(0 to "its own cooldown (ZL's 1)", 5 to "the global cooldown (ZL's 5)")) {
            val r = android.graphics.RectF(); cast.slotRect(drawn, r)
            assertTrue("$what, usable: its colour (${colour(usable, r)})", colour(usable, r) > 40)
            assertTrue("$what, not usable: no colour (${colour(off, r)})", colour(off, r) <= 8)
            assertTrue("... as with no cooldown at all (${colour(offNone, r)})", colour(offNone, r) <= 8)
        }
    }

    @Test fun theBareLayerHasItsOwnPlaces() {
        val none = band(lt = false, cds = null)
        val with = band(lt = false, cds = cds)
        assertEquals("the bare layer: a trigger layer's places never show on it", 0, diff(none, with))
        // issue 720 (tcd2): its own slot cooling in a fight (its times secret: the dim alone before) - place n1, key 0
        val own = band(lt = false, cds = mapOf(0 to PadMapModel.FaceCd(20.0, 12.0, false, true)))
        save(none, "bare_fight_before_no_place"); save(own, "bare_fight_its_own_sweep")
        assertTrue("the bare D-pad's own slot: the sweep's dark", darker(none, own) > 300)
        assertTrue("... and what it has not covered in full light again (no dim)", darker(own, none) > 300)
        assertEquals("a trigger layer held: the bare layer's places are not shown on it", 0,
            diff(band(lt = true, cds = null), band(lt = true, cds = mapOf(0 to PadMapModel.FaceCd(20.0, 12.0, false, true)))))
    }

    @Test fun theRoomsPictureOfZl() {
        val none = band(lt = true, cds = null, room = true)
        val with = band(lt = true, cds = cds, room = true)
        save(with, "room_zl_trigcd_sweeps")
        assertTrue("the Controller room's picture of ZL: the sweeps too", darker(none, with) > 300)
    }

    // ---------------------------------------------------------------- the tap-to-cast bar (cb17)
    private val castDoc = JSONObject("""{"type":"castbar","v":"cb17","n":8,"any":1,"mac":1,"pick":8,"pp":[39,19],"e":[
        {"s":1,"k":"macro","n":"Boom","i":136026,"c":0},{"s":2,"k":"mount","id":7,"n":"Brown Horse","i":132261,"c":1},
        {"s":3,"id":17253,"i":132278,"c":2},{"s":4,"id":403,"i":136048,"c":3}]}""")

    private fun strip(cd: Boolean): Bitmap {
        HomeSettings.castBarSide = CastStripModel.Side.BOTH
        val v = CastStripView(app) { }
        v.side = CastStripModel.Side.BOTH
        v.update(CastStripModel.parse(castDoc)!!)
        val pl = CastStripModel.place(CastStripModel.Side.BOTH, 1240f, 1080f - Strip.HEIGHT, UiKit.MODULE_GAP)!!
        v.measure(View.MeasureSpec.makeMeasureSpec(pl.w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pl.h.toInt(), View.MeasureSpec.EXACTLY))
        v.layout(0, 0, pl.w.toInt(), pl.h.toInt())
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        if (cd) v.onCd(CastStripModel.parseCd(JSONObject("""{"type":"castcd","v":"cb17","k":{"1":{"d":6,"l":4},"2":{"d":1.5,"l":1,"g":true},
            "3":{"d":10,"l":6,"e":true}}}"""))!!)
        val b = Bitmap.createBitmap(pl.w.toInt(), pl.h.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        return b
    }

    @Test fun theTapToCastBarSweepsEveryKind() {
        val none = strip(false)
        val with = strip(true)
        save(with, "tap_to_cast_macro_mount_pet")
        val v = CastStripView(app) { }
        v.side = CastStripModel.Side.BOTH
        val pl = CastStripModel.place(CastStripModel.Side.BOTH, 1240f, 1080f - Strip.HEIGHT, UiKit.MODULE_GAP)!!
        v.measure(View.MeasureSpec.makeMeasureSpec(pl.w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(pl.h.toInt(), View.MeasureSpec.EXACTLY))
        v.layout(0, 0, pl.w.toInt(), pl.h.toInt())
        fun darkIn(i: Int): Int {
            val r = v.slotRect(i)
            fun lum(c: Int) = Color.red(c) + Color.green(c) + Color.blue(c)
            var n = 0
            for (x in r.left.toInt() until r.right.toInt()) for (y in r.top.toInt() until r.bottom.toInt())
                if (x in 0 until none.width && y in 0 until none.height && lum(with.getPixel(x, y)) + 30 < lum(none.getPixel(x, y))) n++
            return n
        }
        assertTrue("the macro's slot: its spell's sweep", darkIn(0) > 200)
        assertTrue("the mount's slot: its GCD", darkIn(1) > 200)
        assertTrue("the pet's spell's slot: its sweep", darkIn(2) > 200)
        assertEquals("the spell with nothing running: nothing", 0, darkIn(3))
        assertNotNull(with)
    }
}
