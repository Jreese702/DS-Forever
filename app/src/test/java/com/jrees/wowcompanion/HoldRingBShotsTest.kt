package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import org.json.JSONArray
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
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * fix/hold-ring-full (test 1668; the user on 1667, 2026-12-14: "the charging hold effect is missing on the B button"): B bound in a fight
 * (PadMap m232: its In combat binding; its hold is Back, the red Home swirl badge, test 1634) - while B's press is kept for its hold the
 * charge ring fills round the swirl, full where letting go surely runs Back (B's own fire F, unchanged, or the need-th look's word),
 * "charged" from there while held - its Back run at F, still held: still charged - and gone AT the release (the 1668 review: no beat
 * after it). B's big face never changes for it (Back is no spell: no takeover drawn). B's Back on a double tap (the holdmap's md for
 * bare:7, through HoldCast.parseModes): no ring at all. HOLD_RING_SHOTS_DIR: the renders (home_b_ring_*).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HoldRingBShotsTest {
    private val out: File? = System.getenv("HOLD_RING_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        SkillAlert.reset()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }
    @After fun down() {
        Tr.setChoice(app, "auto"); SkillAlert.reset()
        HoldCast.watch.reset(); HoldCast.watch.map = emptySet(); HoldCast.watch.modes = emptyMap(); HoldCast.takeover.clear()
        HoldCast.padReset(true); HoldCast.release.cn = null; HoldCast.release.ft = null; HoldCast.release.looksSaid = false
    }

    /** the base set's B with Earth Shock as its In combat binding, its hold Back; X / Y / A the game's; a fight */
    private fun padmap(): JSONObject {
        val sets = JSONArray()
        for (set in 1..4) {
            val a = JSONArray()
            for (p in 1..8) a.put(JSONObject().put("pos", p).put("kind", if (set == 1 && p >= 5) "fixed" else "none").put("s", (set - 1) * 12 + p))
            if (set == 1) a.put(6, JSONObject().put("pos", 7).put("kind", "fixed").put("n", "Back")
                .put("cf", JSONObject().put("n", "Earth Shock").put("id", 8042).put("i", 136026)))
            sets.put(JSONObject().put("set", set).put("slots", a))
        }
        val m = JSONObject().put("page", 1).put("pages", 3).put("sets", sets).put("face", JSONObject().put("cc", true))
            .put("hold", JSONObject().put("on", true)).put("combat", true).put("fight", true)
        return JSONObject().put("type", "padmap").put("v", "m232").put("m", m)
    }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    /** the charge ring's own gold (HoldArt's CHARGE / CHARGED and its glow), not the face art under it */
    private fun isGold(c: Int) = Color.red(c) > 215 && Color.green(c) > 180 && Color.blue(c) < 175 && Color.red(c) > Color.blue(c) + 80
    private fun diffBox(a: Bitmap, b: Bitmap, x0: Int = 0, y0: Int = 0, x1: Int = a.width, y1: Int = a.height): android.graphics.Rect? {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var bt = -1
        for (y in y0 until y1) for (x in x0 until x1) if (a.getPixel(x, y) != b.getPixel(x, y)) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y }
        return if (r < 0) null else android.graphics.Rect(l, t, r + 1, bt + 1)
    }
    private fun crop(b: Bitmap, r: android.graphics.Rect): Bitmap = Bitmap.createBitmap(b, r.left.coerceAtLeast(0), r.top.coerceAtLeast(0),
        r.width().coerceAtMost(b.width - r.left.coerceAtLeast(0)), r.height().coerceAtMost(b.height - r.top.coerceAtLeast(0)))
    private fun sectors(base: Bitmap, b: Bitmap, cx: Double, cy: Double, r0: Double, r1: Double): Int {
        val hit = BooleanArray(24)
        for (y in (cy - r1).toInt().coerceAtLeast(0)..(cy + r1).toInt().coerceAtMost(b.height - 1))
            for (x in (cx - r1).toInt().coerceAtLeast(0)..(cx + r1).toInt().coerceAtMost(b.width - 1)) {
                val d = hypot(x - cx, y - cy)
                if (d < r0 || d > r1) continue
                val q = b.getPixel(x, y)
                if (q == base.getPixel(x, y) || !isGold(q)) continue
                hit[(((Math.toDegrees(atan2(x - cx, -(y - cy))) + 360.0) % 360.0) / 15.0).toInt().coerceIn(0, 23)] = true
            }
        return hit.count { it }
    }

    private class Band(val cast: CastView, val ww: Int, val hh: Int)
    private fun band(): Band {
        val ww = 620; val hh = 320
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        fun empty() = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "")) }
        val bare = JSONArray().apply {
            for (p in 1..4) put(JSONObject().put("p", p).put("k", ""))
            put(JSONObject().put("p", 5).put("k", "fixed").put("fx", "interact"))
            put(JSONObject().put("p", 6).put("k", "fixed").put("fx", "inspect"))
            put(JSONObject().put("p", 7).put("k", "fixed").put("fx", "back"))
            put(JSONObject().put("p", 8).put("k", "fixed").put("fx", "jump"))
        }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", bare).put("lt", empty()).put("rt", empty()).put("lr", empty())))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        cast.update(JSONObject().put("hudS", JSONObject().put("g", 500.0).put("c", true)))
        val map = PadMapModel.parse(padmap())!!
        cast.fightFace = HomeFightFace.icons(map)
        cast.fightFaceOn = HomeFightFace.on(map)
        cast.fightIds = HomeFightFace.ids(map, map.fight)
        CastView::class.java.getDeclaredMethod("onPad", Boolean::class.java, Boolean::class.java, Boolean::class.java, Boolean::class.java)
            .apply { isAccessible = true }.invoke(cast, false, false, false, false)
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))
        cast.draw(Canvas(Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)))
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        return Band(cast, ww, hh)
    }

    @Test fun bsRingRoundItsSwirl() {
        val bd = band(); val cast = bd.cast
        HoldCast.watch.reset(); HoldCast.watch.map = setOf(HoldCast.key(0, 7)); HoldCast.watch.modes = emptyMap()
        HoldCast.takeover.clear()
        HoldCast.release.cn = 3; HoldCast.release.ft = 17; HoldCast.release.looksSaid = true
        HoldCast.schedule = { }; HoldCast.later = { _, _ -> }; HoldCast.gates = { true }
        val buttons = CastView::class.java.getDeclaredMethod("onButtons", Int::class.java).apply { isAccessible = true }
        fun draw(): Bitmap { val b = Bitmap.createBitmap(bd.ww, bd.hh, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Theme.ink); cast.draw(c); return b }
        val ready = draw()
        save(ready, "home_b_ring_ready_full_band")
        // B held while the add-on does not keep it (no ring): the pressed look alone, past the press flash - the fill frames' base
        HoldCast.watch.map = emptySet()
        buttons.invoke(cast, 1 shl PadInput.SLOT_FACE_RIGHT)
        ShadowSystemClock.advanceBy(Duration.ofMillis(300))
        val pressed = draw()
        buttons.invoke(cast, 0)
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))
        HoldCast.watch.map = setOf(HoldCast.key(0, 7))
        val t0 = SystemClock.uptimeMillis()
        fun to(ms: Long) { val d = t0 + ms - SystemClock.uptimeMillis(); if (d > 0) ShadowSystemClock.advanceBy(Duration.ofMillis(d)) }
        // B down (bit 6 = game position 7; the launcher's B bit 1), its keep word, the first look's word (dt 60 ms)
        buttons.invoke(cast, 1 shl PadInput.SLOT_FACE_RIGHT)
        HoldCast.padIn(2, false, false, false, false, t0)
        to(25)
        val held0 = draw()
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 7).put("hk", "keep").put("kind", "holdkeep")
            .put("lay", "bare").put("key", "PAD2").put("need", 3))
        to(102)
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 7).put("hk", "look").put("key", "PAD2").put("dt", 0.06))
        val f = HoldRelease.fireMs(3, 17)
        assertEquals("B's own fire stays at F", t0 + f, HoldCast.release.fireAtOf(HoldRelease.B))
        val d0 = HoldCast.RING_DELAY_MS
        val fills = listOf(25, 50, 75).map { pc -> to(maxOf(103L, d0 + (f - d0) * pc / 100)); pc to (HoldCast.watch.charge(7, SystemClock.uptimeMillis()) to draw()) }
        to(f - 2)
        assertTrue("short of full just before F", HoldCast.watch.charge(7, SystemClock.uptimeMillis()) < 1f)
        to(f)
        assertEquals("full at F: letting go now surely runs Back", 1f, HoldCast.watch.charge(7, SystemClock.uptimeMillis()), 0f)
        assertTrue("charged", HoldCast.watch.charged(7, SystemClock.uptimeMillis()))
        val full = draw()                                               // held, full, before B's own fire
        // B's own fire at F (the launcher's timer): Back - still held, still charged (no beat, no fade); nothing on B's big face
        HoldCast.fireNow(SystemClock.uptimeMillis())
        assertTrue("B forced up for the game at F", HoldCast.forcedMask() and 2 != 0)
        val held = listOf(0L, 100L, HoldCast.FIRE_FLASH_MS + 30, 900L).map { d -> to(f + d); d to draw() }
        buttons.invoke(cast, 0); HoldCast.padIn(0, false, false, false, false, SystemClock.uptimeMillis())
        val gone = draw()                                               // the very moment B is let go
        to(f + 1_800)
        val home = draw()

        // where B's ring is: the full frame against B held with no ring (only the ring and the badge's lit stroke differ)
        val rb = diffBox(pressed, full)!!
        val cx = rb.exactCenterX().toDouble(); val cy = rb.exactCenterY().toDouble()
        val kk = CastView::class.java.getDeclaredField("k").apply { isAccessible = true }.getFloat(cast).toDouble()
        val cr = 0.486 * 16.0 * kk
        val pad = android.graphics.Rect((cx - 6 * cr).toInt(), (cy - 6 * cr).toInt(), (cx + 6 * cr).toInt(), (cy + 6 * cr).toInt())
        save(crop(held0, pad), "home_b_ring_held_000")
        for ((pc, v) in fills) save(crop(v.second, pad), "home_b_ring_fill_%03d".format(pc))
        for ((d, b) in held) save(crop(b, pad), "home_b_ring_fire_plus_%03dms_held".format(d))
        save(crop(gone, pad), "home_b_ring_let_go"); save(crop(home, pad), "home_b_ring_home")
        fun sec(base: Bitmap, b: Bitmap) = sectors(base, b, cx, cy, cr * 1.03, cr * (1.0 + HoldArt.RING_W))
        val fs = fills.map { (pc, v) -> Triple(pc, v.first, sec(pressed, v.second)) }
        println("B: centre $cx, $cy r $cr; fill $fs; full ${sec(pressed, full)}; held after its Back ${held.map { it.first to sec(ready, it.second) }}; let go ${sec(ready, gone)}")
        assertTrue("B's ring fills round its swirl (${fs.map { it.third }})", fs[0].third in 1..fs[1].third - 1 && fs[1].third < fs[2].third)
        assertEquals("full at F: the complete ring round the swirl", 24, sec(pressed, full))
        // (B up for the game from its fire: its face as before the press - the base is the ready picture)
        for ((d, b) in held) assertEquals("charged while held, its Back run at F: the complete ring (+$d ms)", 24, sec(ready, b))
        assertEquals("let go: gone AT the release (no beat after it)", 0, sec(ready, gone))
        // B's big face: never changed by its Back (no takeover - Back is no spell); the ring stays round the swirl's corner
        val face = android.graphics.Rect((rb.left - 4 * cr).toInt(), (rb.top - 4 * cr).toInt(), (rb.right + 4 * cr).toInt(), (rb.bottom + 4 * cr).toInt())
        for ((d, b) in held) {
            val dd = diffBox(ready, b, face.left.coerceAtLeast(0), face.top.coerceAtLeast(0), face.right.coerceAtMost(bd.ww), face.bottom.coerceAtMost(bd.hh))
            assertTrue("+$d ms: only round the swirl changed ($dd vs the ring's $rb)", dd != null && dd.width() <= rb.width() + 6 && dd.height() <= rb.height() + 6)
        }
        assertEquals("let go, home: the very picture before the press", null, diffBox(ready, home))
    }

    @Test fun bsRingGoesAtTheReleaseEvenWhenTheReleaseIsTheFire() {
        // the 1668 review: no early fire (an add-on without the clock's looks): B let go past F is its Back's own moment (a "sure"
        // release) - the ring goes AT it all the same (no beat drawn round the swirl after B is up)
        val bd = band(); val cast = bd.cast
        HoldCast.watch.reset(); HoldCast.watch.map = setOf(HoldCast.key(0, 7)); HoldCast.watch.modes = emptyMap()
        HoldCast.takeover.clear()
        HoldCast.release.cn = null; HoldCast.release.ft = 17; HoldCast.release.looksSaid = false
        HoldCast.schedule = { }; HoldCast.later = { _, _ -> }; HoldCast.gates = { true }
        val buttons = CastView::class.java.getDeclaredMethod("onButtons", Int::class.java).apply { isAccessible = true }
        fun draw(): Bitmap { val b = Bitmap.createBitmap(bd.ww, bd.hh, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Theme.ink); cast.draw(c); return b }
        val ready = draw()
        HoldCast.watch.map = emptySet()
        buttons.invoke(cast, 1 shl PadInput.SLOT_FACE_RIGHT)
        ShadowSystemClock.advanceBy(Duration.ofMillis(300))
        val pressed = draw()
        buttons.invoke(cast, 0)
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))
        HoldCast.watch.map = setOf(HoldCast.key(0, 7))
        buttons.invoke(cast, 1 shl PadInput.SLOT_FACE_RIGHT)
        val full = HoldCast.watch.fullMs(7)
        ShadowSystemClock.advanceBy(Duration.ofMillis(full + 50))
        assertTrue("held past F: charged", HoldCast.watch.charged(7, SystemClock.uptimeMillis()))
        val charged = draw()
        buttons.invoke(cast, 0)
        assertEquals("let go past F: the release is B's Back (sure)", 7, HoldCast.watch.lastFire?.first)
        ShadowSystemClock.advanceBy(Duration.ofMillis(16))
        val gone = draw()
        val rb = diffBox(pressed, charged)!!
        val cx = rb.exactCenterX().toDouble(); val cy = rb.exactCenterY().toDouble()
        val kk = CastView::class.java.getDeclaredField("k").apply { isAccessible = true }.getFloat(cast).toDouble()
        val cr = 0.486 * 16.0 * kk
        fun sec(base: Bitmap, b: Bitmap) = sectors(base, b, cx, cy, cr * 1.03, cr * (1.0 + HoldArt.RING_W))
        assertEquals("charged while held: the complete ring", 24, sec(pressed, charged))
        assertEquals("let go: gone at once (no beat round the swirl)", 0, sec(ready, gone))
    }

    @Test fun bsBackOnADoubleTapShowsNoRing() {
        val bd = band(); val cast = bd.cast
        HoldCast.watch.reset(); HoldCast.watch.map = setOf(HoldCast.key(0, 7))
        // the 1668 review: the holdmap's own md for B (PadMap m242's "bare:7" d 1), through the real parse
        HoldCast.watch.modes = HoldCast.parseModes(JSONObject("""{"type":"holdmap","on":true,"b":"bare:7","md":{"bare:7":{"p":1,"d":1,"w":300}}}"""))
        HoldCast.release.cn = 3; HoldCast.release.ft = 17; HoldCast.release.looksSaid = true
        HoldCast.schedule = { }; HoldCast.later = { _, _ -> }; HoldCast.gates = { true }
        val buttons = CastView::class.java.getDeclaredMethod("onButtons", Int::class.java).apply { isAccessible = true }
        fun draw(): Bitmap { val b = Bitmap.createBitmap(bd.ww, bd.hh, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Theme.ink); cast.draw(c); return b }
        buttons.invoke(cast, 1 shl PadInput.SLOT_FACE_RIGHT)
        ShadowSystemClock.advanceBy(Duration.ofMillis(60))
        val held0 = draw()
        for (ms in listOf(200L, 400L, 600L)) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(ms - 60L))
            assertEquals("B's Back on a double tap: no ring (+$ms)", -1f, HoldCast.watch.charge(7, SystemClock.uptimeMillis()), 0f)
        }
        ShadowSystemClock.advanceBy(Duration.ofMillis(400))
        val later = draw()
        save(later, "home_b_ring_double_tap_held_1s")
        val bb = diffBox(held0, later)
        var gold = 0
        if (bb != null) for (y in bb.top until bb.bottom) for (x in bb.left until bb.right) if (isGold(later.getPixel(x, y)) && !isGold(held0.getPixel(x, y))) gold++
        assertEquals("... no ring's gold appears while it is held ($bb)", 0, gold)
        buttons.invoke(cast, 0)
    }
}
