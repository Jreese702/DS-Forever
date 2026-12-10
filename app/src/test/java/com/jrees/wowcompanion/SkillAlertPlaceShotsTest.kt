package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
 * EACH BUTTON ITS OWN, BY SIDE (the user on test 1636, 2026-12-09: "I set one up on my alternate for my y button but I also happen to have
 * that skill on my dpad down. The dpad down lit up but the small circle for my Y button did not. This is not what I expected at all").
 * Home's band in a fight: Y casts Healing Wave and HOLDS Lightning Bolt with an alert on that hold; the D-pad's down casts Lightning Bolt
 * with no alert of its own. The alert is keyed by (button, main | alternate): Y's small hold circle lights, Y's big face does not, the
 * D-pad's down does not. SKILL_GEAR_SHOTS: the renders in its alerts2/ folder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkillAlertPlaceShotsTest {
    private val out: File? = System.getenv("SKILL_GEAR_SHOTS")?.let { File(it, "alerts2").also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        SkillAlert.reset()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() { SkillAlert.reset() }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    /** set 1: the D-pad's down (4) Lightning Bolt, Y (6) Healing Wave holding Lightning Bolt (both tabs) */
    private fun padmap(): JSONObject {
        fun h(n: String, id: Int, i: Int) = JSONObject().put("n", n).put("id", id).put("i", i)
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            if (set == 1) {
                a.put(3, JSONObject().put("pos", 4).put("s", 4).put("kind", "spell").put("n", "Lightning Bolt").put("id", 403).put("i", 136048))
                a.put(5, JSONObject().put("pos", 6).put("kind", "fixed").put("n", "Inspect").put("cf", h("Healing Wave", 331, 136052))
                    .put("h", h("Lightning Bolt", 403, 136048)).put("hc", h("Lightning Bolt", 403, 136048)))
            }
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", true).put("fight", true)
        return JSONObject().put("type", "padmap").put("v", "m232").put("m", m)
    }

    /** the add-on's salert in a fight: by spell (Lightning Bolt: the hold's look is in the list) and Y's place with its hold's alert */
    private fun salert(): JSONObject {
        val look = JSONObject().put("st", 1).put("c", 2).put("i", 3).put("sp", 2)
        return JSONObject().put("type", "salert").put("v", "m232").put("f", true)
            .put("a", JSONArray().put(JSONObject(look.toString()).put("id", 403)))
            .put("ms", JSONArray())
            .put("pl", JSONArray().put(JSONObject().put("s", 1).put("p", 6).put("id", 331).put("ida", 403).put("a", look)))
    }

    private val ww = 1240
    private val hh = 354
    private fun bandView(): CastView {
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        val icons = mapOf(4 to 136048, 6 to 136052)
        val ids = mapOf(4 to 403, 6 to 331)
        fun layer(live: Boolean) = JSONArray().apply {
            for (p in 1..8) put(if (live && p in ids) JSONObject().put("p", p).put("k", "spell").put("id", ids[p]).put("i", icons[p]) else JSONObject().put("p", p).put("k", ""))
        }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", layer(true)).put("lt", layer(false)).put("rt", layer(false)).put("lr", layer(false))))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        val map = PadMapModel.parse(padmap())!!
        cast.holdRefs = PadMapModel.holdRefs(map, combat = true)
        cast.update(JSONObject().put("hudS", JSONObject().put("g", 500.0).put("c", true)
            .put("fs", JSONArray().put(JSONObject().put("i", 403).put("u", 1).put("m", 0).put("r", 1)))))
        return cast
    }
    private fun draw(cast: CastView, name: String?): Bitmap {
        ShadowSystemClock.advanceBy(Duration.ofMillis(10))
        cast.draw(Canvas(Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)))
        for (i in 0 until 10) { Thread.sleep(20); ShadowLooper.idleMainLooper() }
        val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        cast.draw(c)
        name?.let { save(b, it) }
        return b
    }
    private fun differ(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var n = 0
        for (y in maxOf(0, y0) until minOf(a.height, y1)) for (x in maxOf(0, x0) until minOf(a.width, x1)) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }
    /** the band's slot drawn for game position [p] (1-8): (cx, cy, size) */
    private fun slotOf(cast: CastView, p: Int): FloatArray {
        val srcOf = CastView::class.java.getDeclaredField("srcOf").apply { isAccessible = true }.get(cast) as IntArray
        val drawn = srcOf.indexOf(p - 1)
        val box = FloatArray(3)
        CastView::class.java.getDeclaredMethod("bandSlot", Int::class.java, FloatArray::class.java).apply { isAccessible = true }.invoke(cast, drawn, box)
        return floatArrayOf(box[0], box[1], box[2], drawn.toFloat())
    }

    /** the model: a place's alert by (button, side) - the hold's look never on the big face, the press's never on the small circle,
     *  never by spell on another button */
    @Test fun keyedByButtonAndSide() {
        assertTrue(SkillAlert.onDoc(salert()))
        assertEquals("Y's small circle: the hold's look", 2, SkillAlert.forPlace(1, 6, alt = true, id = 403, usable = true, cooling = false)?.c)
        assertNull("Y's big face: none (no press alert)", SkillAlert.forPlace(1, 6, alt = false, id = 331, usable = true, cooling = false))
        assertNull("Y's big face showing the hold's spell: still none", SkillAlert.forPlace(1, 6, alt = false, id = 403, usable = true, cooling = false))
        assertNull("the D-pad's down (Lightning Bolt): none", SkillAlert.forPlace(1, 4, alt = false, id = 403, usable = true, cooling = false))
        assertNull("the hold cooling: none", SkillAlert.forPlace(1, 6, alt = true, id = 403, usable = true, cooling = true))
        assertNull("out of a fight: none", SkillAlert.onDoc(JSONObject(salert().toString()).put("f", false)).let {
            SkillAlert.forPlace(1, 6, alt = true, id = 403, usable = true, cooling = false) })
    }

    @Test fun theAlternatesAlertLightsItsSmallCircleOnly() {
        val cast = bandView()
        val plain = draw(cast, "al1_home_band_no_alert")
        assertTrue(SkillAlert.onDoc(salert()))
        val lit = draw(cast, "al2_home_band_y_alternate_alert_small_circle_lit")
        val dd = slotOf(cast, 4); val y = slotOf(cast, 6)
        fun box(s: FloatArray, r: Float) = intArrayOf((s[0] - r).toInt(), (s[1] - r).toInt(), (s[0] + r).toInt(), (s[1] + r).toInt())
        val d = box(dd, dd[2] * 0.62f)
        assertEquals("the D-pad's down (the same spell, no alert of its own) is NOT lit", 0, differ(plain, lit, d[0], d[1], d[2], d[3]))
        // Y's small hold circle: on its cluster's outer side (HoldArt.outer); the band's slot box is [2] wide for a 38-unit button
        val (ox, oy) = HoldArt.outer(y[3].toInt())
        val half = y[2] / 2f
        val bx = y[0] + ox * 0.703f * half * 0.84f; val by = y[1] + oy * 0.581f * half * 0.84f
        val b = box(floatArrayOf(bx, by), half * 0.75f)
        assertTrue("Y's small hold circle IS lit", differ(plain, lit, b[0], b[1], b[2], b[3]) > 60)
        // the big face's far side (away from the small circle): no glow round Y's main
        val fx = y[0] - ox * half * 1.05f; val fy = y[1] - oy * half * 1.05f
        val f = box(floatArrayOf(fx, fy), half * 0.3f)
        assertEquals("Y's big face is NOT lit (the alert is the alternate's)", 0, differ(plain, lit, f[0], f[1], f[2], f[3]))
    }
}
