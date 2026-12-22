package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.util.LruCache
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
import kotlin.math.abs

/**
 * ISSUE 720, "CAN'T USE IT" AND THE COOLDOWN AS TWO LAYERS, BY PIXELS (2026-12-21; CoolingLook; the owner's pick "A: no colour, half
 * bright"): one spell in five states - usable; usable, cooling; not usable; not usable, cooling its OWN cooldown; not usable, only the
 * GLOBAL cooldown (after any cast) - on every bar the app draws, by the REAL views and their own documents:
 *   the tap-to-cast bar (Home's, and single screen mode's round cluster), the controller's buttons in a fight (the bare D-pad's own slot, a
 *   ZR slot: their times secret, the add-on's `trigcd`) and out of one (the slot's own times), the In combat spells (X: `facecd`, ZL:
 *   `trigcd`) and an In melee face (`holdcd`'s x), the top bar the app draws ([CastView.drawWing]), the hold badge, a hold's takeover, the
 *   Controller room's picture and the Bind box's.
 * The spell's picture is one flat colour, so each layer is a number: layer 1 (the condition) the part not under the pie - the colour itself,
 * or its grey at half brightness, the SAME with and without a cooldown; layer 2 (the cooldown) the pie's dark over it, and on the grey its own
 * cooldown's light line. In 1.0.60 - 1.0.62 "not usable, cooling" was drawn as "usable, cooling" everywhere, and after any cast (the
 * global one) too on the fight buttons, the ZL / ZR layers and a fired hold's face.
 * COOLDOWN_LOOK_SHOTS = a folder: n720-built.png there, the five states of every bar with the real pictures (CLOCK_ART_ROOT).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CooldownLookShotsTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private enum class Cd { NONE, OWN, GCD }
    private class S(val name: String, val u: Int, val cd: Cd, val m: Int = 0, val r: Int = -1)
    private val five = listOf(S("usable", 1, Cd.NONE), S("usable, cooling", 1, Cd.OWN), S("not usable", 0, Cd.NONE),
        S("not usable, cooling", 0, Cd.OWN), S("not usable, after any cast", 0, Cd.GCD))

    /** one bar: [draw] = its whole view with the spell's picture [icon] in state [s]; [gcd] = the global cooldown is drawn there at all */
    private class Bar(val name: String, val gcd: Boolean = true, val numbers: Boolean = true, val pie: Int = 185, val draw: (icon: Int, s: S) -> Bitmap)

    /** a bar of the controller's view: made once per picture ([make]), then only its documents change and it is drawn ([shoot]) */
    private fun bar(name: String, gcd: Boolean = true, numbers: Boolean = true, pie: Int = 185, make: (Int) -> CastView,
                    shoot: (CastView, Int, S) -> Bitmap): Bar {
        val views = HashMap<Int, CastView>()
        return Bar(name, gcd, numbers, pie) { icon, s -> shoot(views.getOrPut(icon) { make(icon) }, icon, s) }
    }

    private val ID = 6572                     // Revenge
    private val FLAT = 990_720                // our flat picture
    private val F = intArrayOf(210, 70, 160)  // ... its colour (nothing else on the bars has it)
    /** what is left of each cooldown when it is drawn (the pie starts at 0.38 / 0.4 of the way round: down to the right) */
    private val ownLeft = 3.1 / 5.0
    private var gcdLeft = 0.9 / 1.5
    /** the In combat buttons know their spell, as Home tells them (it brings the rank badge too, so only where the spell matters) */
    private var named = false

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app); CastSettings.cdNumbers = false
        SkillAlert.reset(); HoldCast.takeover.clear(); HoldCast.watch.reset()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        // the flat picture, in the loader's own cache (no pack asked)
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); b.eraseColor(Color.rgb(F[0], F[1], F[2]))
        @Suppress("UNCHECKED_CAST")
        (Icons::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(null) as LruCache<Int, Bitmap>).put(FLAT, b)
    }

    @After fun down() {
        CastStripModel.States.put(emptyMap()); CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        CastSettings.cdNumbers = false; HoldCast.takeover.clear(); HoldCast.watch.reset(); SkillAlert.reset()
    }

    private fun exactly(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
    private fun lay(v: View, w: Int, h: Int) { v.measure(exactly(w), exactly(h)); v.layout(0, 0, w, h) }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)

    /** the cooldown of [s] as a document says it, [left] of it to run */
    private fun cdOf(s: S): PadMapModel.FaceCd? = when (s.cd) {
        Cd.NONE -> null
        Cd.OWN -> PadMapModel.FaceCd(5.0, 5.0 * ownLeft, false, true)
        Cd.GCD -> PadMapModel.FaceCd(1.5, 1.5 * gcdLeft, true, true)
    }

    // ------------------------------------------------------------------------------------------------ the tap-to-cast bar
    private fun strip(round: Boolean) = Bar(if (round) "Tap to cast, round (one screen)" else "Tap-to-cast bar") { icon, s ->
        val v = CastStripView(app) { }
        v.side = if (round) CastStripModel.Side.LEFT else CastStripModel.Side.BOTH
        v.update(CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb18","n":8,"any":1,"mac":1,"pick":8,"pp":[39,19],
            "e":[{"s":1,"id":$ID,"i":$icon,"c":0}]}"""))!!)
        if (round) { v.glass = true; v.grid = true; v.splitHalf = 1; lay(v, 260, 260) }
        else CastStripModel.place(CastStripModel.Side.BOTH, 1240f, 1080f - Strip.HEIGHT, UiKit.MODULE_GAP)!!.let { lay(v, it.w.toInt(), it.h.toInt()) }
        CastStripModel.States.put(mapOf(ID to CastStripModel.State(s.u, s.m, s.r)))
        v.onCd(cdOf(s)?.let { mapOf(0 to it) } ?: emptyMap())
        paint(v.width, v.height) { v.draw(it) }
    }

    private fun paint(w: Int, h: Int, draw: (Canvas) -> Unit): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.drawColor(Theme.ink); draw(c) }

    // ------------------------------------------------------------------------------------------------ the controller's buttons
    /** a view of the bar with the spell on [layer]'s place [pos] ("" = on no slot of the game's) and nothing else */
    private fun cast(layer: String, pos: Int, icon: Int, layout: CastView.Layout = CastView.Layout.DIAMONDS, w: Int = 1240, h: Int = 354): CastView {
        val v = CastView(app) { }
        v.layout = layout
        lay(v, w, h)
        fun l(key: String) = JSONArray().apply {
            for (p in 1..8) put(JSONObject().put("p", p).apply { if (key == layer && p == pos) put("k", "spell").put("id", ID).put("i", icon) else put("k", "") })
        }
        v.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", l("n")).put("lt", l("lt")).put("rt", l("rt")).put("lr", l("lr")))))
        settle(v, icon.takeIf { layer.isNotEmpty() })
        return v
    }

    /** the ring art and the picture [icon] (null: not asked for yet) decode off the UI thread and come back through the main looper */
    private fun settle(v: CastView, icon: Int?) {
        for (i in 0 until 300) {
            ShadowLooper.idleMainLooper()
            if ((field(v, "artLoading") as Set<*>).isEmpty() && (icon == null || (field(v, "iconReady") as Map<*, *>).containsKey(icon))) break
            Thread.sleep(10)
        }
        ShadowLooper.idleMainLooper()
    }

    /** the add-on's state document for [s]: the slot's own state (its times only out of a fight: [times]) and the spell's by id (fs) */
    private fun state(v: CastView, layer: String, pos: Int, s: S, times: Boolean = false, gcdFrom: Double? = null) {
        val g = SystemClock.elapsedRealtime() / 1000.0                    // (the game's clock = ours here)
        val slot = JSONObject().put("p", pos).put("u", s.u).put("m", s.m).put("cd", if (s.cd == Cd.OWN) 1 else 0)
        if (s.r >= 0) slot.put("r", s.r)
        if (s.cd == Cd.GCD) slot.put("g", 1)
        if (times && s.cd == Cd.OWN) slot.put("st", g - 5.0 * (1 - ownLeft)).put("du", 5.0)
        val doc = JSONObject().put("g", g).put("c", !times).put("fs", JSONArray().put(JSONObject().put("i", ID).put("u", s.u).put("m", s.m).put("r", s.r)))
            .put("L", JSONObject().put(layer, JSONArray().apply { for (p in 1..8) put(if (p == pos) slot else JSONObject().put("p", p)) }))
        if (s.cd == Cd.GCD) doc.put("gd", JSONObject().put("s", gcdFrom ?: (g - 1.5 * (1 - gcdLeft))).put("d", 1.5))
        v.update(JSONObject().put("hudS", doc))
    }

    private fun hold(v: CastView, lt: Boolean = false, rt: Boolean = false) {
        CastView::class.java.getDeclaredMethod("onPad", Boolean::class.java, Boolean::class.java, Boolean::class.java, Boolean::class.java)
            .apply { isAccessible = true }.invoke(v, lt, rt, false, false)
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))                  // past the layer switch's glow
    }

    /** draws once for the pictures it asks for, then for real */
    private fun shot(v: CastView, icon: Int, w: Int = v.width, h: Int = v.height, draw: (Canvas) -> Unit = { v.draw(it) }): Bitmap {
        paint(w, h, draw).recycle(); settle(v, icon)
        return paint(w, h, draw)
    }

    /** a slot of the game's own on [layer], in a fight (its times secret: `trigcd` has them) or out of one ([times]: the state has them) */
    private fun slot(name: String, layer: String, pos: Int, times: Boolean = false, layout: CastView.Layout = CastView.Layout.DIAMONDS,
                     h: Int = 354, draw: ((CastView, Canvas) -> Unit)? = null): Bar {
        val li = listOf("n", "lt", "rt", "lr").indexOf(layer)
        return bar(name, make = { icon -> cast(layer, pos, icon, layout, h = h).also { hold(it, lt = li == 1 || li == 3, rt = li == 2 || li == 3) } }) { v, icon, s ->
            state(v, layer, pos, s, times)
            if (!times) v.trigCooldowns(cds(li * 8 + pos - 1, s), SystemClock.elapsedRealtime())
            shot(v, icon) { c -> if (draw != null) draw(v, c) else v.draw(c) }
        }
    }
    private fun cds(key: Int, s: S, gcd: Boolean = true): Map<Int, PadMapModel.FaceCd> =
        cdOf(s)?.takeIf { gcd || s.cd == Cd.OWN }?.let { mapOf(key to it) } ?: emptyMap()
    private fun ref(icon: Int) = PadMapModel.Ref(ID, "Revenge", icon)

    private fun bars(): List<Bar> = listOf(
        strip(round = false), strip(round = true),
        slot("Bare D-pad, its own slot, in a fight", "n", 1),
        slot("A ZR button's own slot, in a fight", "rt", 5),
        slot("A button out of a fight", "n", 2, times = true),
        fightX("In combat spell on X"),
        bar("In combat spell on ZL", make = { icon -> cast("", 0, icon).also {
            it.trigFights = mapOf(HomeFightFace.cmdKey(2, 8) to (icon to ID)); if (named) it.trigRanks = mapOf(HomeFightFace.cmdKey(2, 8) to ID)
            hold(it, lt = true) } }) { v, icon, s ->
            state(v, "lt", 8, s)
            v.trigCooldowns(cds(HomeFightFace.cmdKey(2, 8), s), SystemClock.elapsedRealtime())
            shot(v, icon)
        },
        bar("In melee spell on A", gcd = false, make = { icon -> cast("", 0, icon).also { it.swapRefs = mapOf(7 to ref(icon)); it.swapLive = true } }) { v, icon, s ->
            state(v, "n", 8, s)
            v.swapCooldowns(cds(7, s, gcd = false), SystemClock.elapsedRealtime())
            shot(v, icon)
        },
        bar("Top bar drawn by the app", make = { icon -> cast("rt", 5, icon).also { hold(it, rt = true) } }) { v, icon, s ->
            state(v, "rt", 5, s)
            v.trigCooldowns(cds(20, s), SystemClock.elapsedRealtime())
            val src = RectF(); v.wingSrc(WingsPlan.Piece.FACE, src)
            val w = 400; val h = (w * src.height() / src.width()).toInt()
            shot(v, icon, w, h) { c -> v.drawWing(c, WingsPlan.Piece.FACE, RectF(0f, 0f, w.toFloat(), h.toFloat())) }
        },
        bar("Hold badge", gcd = false, numbers = false, pie = 200, make = { icon -> cast("", 0, icon).also { it.holdRefs = mapOf(7 to ref(icon)) } }) { v, icon, s ->
            state(v, "n", 8, s)
            v.holdCooldowns(cds(7, s, gcd = false), SystemClock.elapsedRealtime())
            shot(v, icon)
        },
        bar("A fired hold's big face", make = { icon -> cast("", 0, icon).also { it.holdRefs = mapOf(7 to ref(icon)) } }) { v, icon, s ->
            // the hold fires (its cast keeps the face for 3 s), its GCD with it: drawn when the badge has grown into the face
            HoldCast.takeover.clear()
            val t0 = SystemClock.elapsedRealtime()
            HoldCast.takeover.start(8, 0, t0); HoldCast.takeover.cast(3_000L, t0)
            ShadowSystemClock.advanceBy(Duration.ofMillis(600))
            state(v, "n", 8, s, gcdFrom = (t0 + 600L - 1500.0 * (1 - gcdLeft)) / 1000.0)
            v.holdCooldowns(cds(7, s, gcd = false), SystemClock.elapsedRealtime())
            shot(v, icon).also { HoldCast.takeover.clear(); ShadowSystemClock.advanceBy(Duration.ofSeconds(2)) }
        },
        slot("Controller room's picture", "rt", 5, layout = CastView.Layout.FULL, h = 720),
        fightX("... an In combat spell on X", CastView.Layout.FULL, h = 720),
        slot("The Bind box's picture", "lt", 5, times = true) { v, c -> v.drawSet(c, 2, RectF(20f, 20f, 600f, 334f), RectF(640f, 20f, 1220f, 334f)) },
    )
    /** X's In combat spell: the add-on's facecd by Home's own road (HomeView.onFaceCd) */
    private fun fightX(name: String, layout: CastView.Layout = CastView.Layout.DIAMONDS, h: Int = 354): Bar {
        val homes = HashMap<CastView, HomeView>()
        return bar(name, make = { icon -> cast("", 0, icon, layout, h = h).also { v ->
            v.fightFace = mapOf(5 to icon); v.fightIds = mapOf(5 to ID); v.fightFaceOn = true; if (named) v.fightRanks = mapOf(5 to ID)
            homes[v] = HomeView(app, MapView(app), v, ChatView(app) { }) { }
        } }) { v, icon, s ->
            state(v, "n", 5, s)
            homes.getValue(v).onFaceCd(cds(5, s))
            shot(v, icon)
        }
    }

    // ------------------------------------------------------------------------------------------------ the measures
    /** the icon's box in a view: where [F]'s colour stands in the usable state (a stray pixel of the art is none) */
    private fun boxOf(b: Bitmap): Rect {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var bt = -1
        for (y in 0 until b.height - 1) for (x in 0 until b.width - 1) if (near(b.getPixel(x, y), F, 3) && near(b.getPixel(x + 1, y + 1), F, 3)) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y
        }
        return Rect(l, t, r + 2, bt + 2)
    }
    private fun near(c: Int, e: IntArray, tol: Int) = abs(Color.red(c) - e[0]) <= tol && abs(Color.green(c) - e[1]) <= tol && abs(Color.blue(c) - e[2]) <= tol
    /** the mean colour of a few pixels at ([dx], [dy]) of the icon's half side from its middle */
    private fun at(b: Bitmap, box: Rect, dx: Float, dy: Float): IntArray {
        val h = box.width() / 2f
        val x0 = (box.exactCenterX() + dx * h).toInt(); val y0 = (box.exactCenterY() + dy * h).toInt()
        var r = 0; var g = 0; var bl = 0; var n = 0
        for (x in x0 - 1..x0 + 1) for (y in y0 - 1..y0 + 1) { val c = b.getPixel(x, y); r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++ }
        return intArrayOf(r / n, g / n, bl / n)
    }
    /** right of the middle: past the pie's moving edge (neither cooldown covers it); left of it: under the pie */
    private fun open(b: Bitmap, box: Rect) = at(b, box, 0.55f, 0.12f)
    private fun covered(b: Bitmap, box: Rect) = at(b, box, -0.55f, 0.12f)
    /** the light line's pixels in the icon's lower half (the button's glyph is in the upper one) */
    private fun light(b: Bitmap, box: Rect): Int {
        val h = box.width() / 2f; var n = 0
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            val dx = x + 0.5f - box.exactCenterX(); val dy = y + 0.5f - box.exactCenterY()
            if (dy < 0.06f * h || dx * dx + dy * dy > 0.64f * h * h) continue
            val c = b.getPixel(x, y)
            if (Color.red(c) in 200..235 && Color.green(c) in 190..225 && Color.blue(c) in 150..200) n++
        }
        return n
    }
    /** the white pixels in the icon's middle that [without] (the same button, Cooldown numbers off) has not: the seconds' figures */
    private fun white(b: Bitmap, without: Bitmap, box: Rect): Int {
        fun w(c: Int) = Color.red(c) > 240 && Color.green(c) > 240 && Color.blue(c) > 240
        val h = (box.width() * 0.3f).toInt(); var n = 0
        for (y in box.centerY() - h..box.centerY() + h) for (x in box.centerX() - h..box.centerX() + h) if (w(b.getPixel(x, y)) && !w(without.getPixel(x, y))) n++
        return n
    }
    private fun say(p: IntArray) = p.joinToString(",", "(", ")")
    private fun close(a: IntArray, e: IntArray, tol: Int = 5) = a.indices.all { abs(a[it] - e[it]) <= tol }

    /** look A's grey for the flat colour: its luminance (the game's and the app's weights) at half brightness */
    private val grey = (0.5 * (0.213 * F[0] + 0.715 * F[1] + 0.072 * F[2])).toInt().let { intArrayOf(it, it, it) }
    private fun dark(c: IntArray, pie: Int) = IntArray(3) { c[it] * (255 - pie) / 255 }

    @Test fun theFiveStatesOnEveryBar() {
        val bad = ArrayList<String>()
        for (bar in bars()) {
            val pics = five.map { bar.draw(FLAT, it) }
            val box = boxOf(pics[0])
            if (box.width() < 16) { bad += "${bar.name}: its icon is not on the picture ($box)"; continue }
            fun chk(i: Int, what: String, got: IntArray, want: IntArray) { if (!close(got, want)) bad += "${bar.name}, ${five[i].name}: $what ${say(got)}, wanted ${say(want)}" }
            fun line(i: Int, want: Boolean) {
                val n = light(pics[i], box); val ok = if (want) n >= box.width() / 3 else n == 0
                if (!ok) bad += "${bar.name}, ${five[i].name}: the light line's pixels: $n (${if (want) "wanted on" else "wanted none"}, the icon ${box.width()} px)"
            }
            // layer 1: the condition alone, the same with and without a cooldown; layer 2: the pie over it
            for ((i, s) in five.withIndex()) {
                val top = if (s.u == 1) F else grey
                chk(i, "the part not under the pie", open(pics[i], box), top)
                val pie = s.cd == Cd.OWN || (s.cd == Cd.GCD && bar.gcd)
                chk(i, if (pie) "under the pie" else "the rest", covered(pics[i], box), if (pie) dark(top, bar.pie) else top)
                line(i, want = s.u == 0 && s.cd == Cd.OWN)
            }
        }
        assertTrue("${bad.size} wrong:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /** with Cooldown numbers on, its own cooldown's seconds stand on the icon, usable or not; never the global one's */
    @Test fun theSecondsOnAGreyCoolingButton() {
        val bad = ArrayList<String>()
        for (bar in bars()) {
            CastSettings.cdNumbers = false
            val off = five.map { bar.draw(FLAT, it) }
            val box = boxOf(off[0])
            CastSettings.cdNumbers = true
            for ((i, s) in five.withIndex()) {
                val n = white(bar.draw(FLAT, s), off[i], box)
                val want = s.cd == Cd.OWN && bar.numbers
                if (if (want) n < 12 else n != 0) bad += "${bar.name}, ${s.name}: $n white px (${if (want) "the seconds" else "no seconds"} wanted)"
            }
        }
        assertTrue("${bad.size} wrong:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /** not enough power (blue) and out of range (red) are as before, whatever cools; not usable for another reason too: the grey wins the red */
    @Test fun powerAndRangeStayAsTheyWere() {
        val all = bars().associateBy { it.name }
        fun pic(name: String, s: S): Pair<Bitmap, Rect> { val b = all.getValue(name); return b.draw(FLAT, s) to boxOf(b.draw(FLAT, five[0])) }
        for (cd in listOf(Cd.NONE, Cd.OWN)) {
            val blue = intArrayOf(F[0] / 2, F[1] / 2, F[2]); val red = intArrayOf(F[0], F[1] * 0x52 / 255, F[2] * 0x4C / 255)
            for (name in listOf("Tap-to-cast bar", "A ZR button's own slot, in a fight", "In combat spell on X", "Hold badge")) {
                // the game says "not usable" for missing power too: blue, not grey
                val (b, box) = pic(name, S("no power", 0, cd, m = 1))
                assertTrue("$name, no power, $cd: blue ${say(open(b, box))}", close(open(b, box), blue))
                assertEquals("$name, no power, $cd: no light line", 0, light(b, box))
            }
            for (name in listOf("Tap-to-cast bar", "Hold badge")) {
                val (b, box) = pic(name, S("out of range", 1, cd, r = 0))
                assertTrue("$name, out of range, $cd: red ${say(open(b, box))}", close(open(b, box), red))
                assertEquals("$name, out of range, $cd: no light line", 0, light(b, box))
                val (b2, box2) = pic(name, S("not usable and out of range", 0, cd, r = 0))
                assertTrue("$name, not usable and out of range, $cd: grey ${say(open(b2, box2))}", close(open(b2, box2), grey))
            }
            // the big buttons say the range on their glyph alone
            val (b, box) = pic("A ZR button's own slot, in a fight", S("out of range", 1, cd, r = 0))
            assertTrue("a big button out of range, $cd: its icon as it is ${say(open(b, box))}", close(open(b, box), F))
        }
    }

    /** a cooldown whose time nobody knows (no `trigcd` entry: no length learned yet) has no pie: the dim alone, over the condition */
    @Test fun aCooldownWithNoTimeKnownDimsTheCondition() {
        fun pic(u: Int): Pair<Bitmap, Rect> {
            val v = cast("n", 1, FLAT)
            hold(v)
            state(v, "n", 1, S("", 1, Cd.NONE)); val box = boxOf(shot(v, FLAT))
            state(v, "n", 1, S("", u, Cd.OWN)); return shot(v, FLAT) to box
        }
        val (on, b1) = pic(1); val (off, b2) = pic(0)
        assertTrue("usable: half bright, its colour ${say(open(on, b1))}", close(open(on, b1), IntArray(3) { F[it] / 2 }) && close(covered(on, b1), open(on, b1)))
        val g = grey[0] * 2 * 3 / 10
        assertTrue("not usable: no colour, darker ${say(open(off, b2))}", close(open(off, b2), intArrayOf(g, g, g)) && close(covered(off, b2), open(off, b2)))
        assertEquals("no pie, no light line", 0, light(off, b2))
    }

    /** the bare D-pad's own slot is on show all through a fight: a long cooldown there (a trinket, a potion) must not keep the bar redrawing 30
     *  times a second - a degree a redraw, as a slot's own times */
    @Test fun aLongCooldownTurnsSlowly() {
        val v = cast("n", 1, FLAT)
        hold(v)
        fun wait(cd: PadMapModel.FaceCd?): Long {
            state(v, "n", 1, S("", 1, if (cd == null) Cd.NONE else Cd.OWN))
            v.trigCooldowns(cd?.let { mapOf(0 to it) } ?: emptyMap(), SystemClock.elapsedRealtime())
            shot(v, FLAT)
            var next = 0L
            paint(600, 400) { c -> next = v.drawWing(c, WingsPlan.Piece.DPAD, RectF(0f, 0f, 600f, 400f)) }
            return next
        }
        assertEquals("nothing cooling: no redraw asked for", Long.MAX_VALUE, wait(null))
        assertEquals("Revenge's 5 s: smooth", 33L, wait(PadMapModel.FaceCd(5.0, 4.0, false, true)))
        assertEquals("a trinket's three minutes: twice a second", 500L, wait(PadMapModel.FaceCd(180.0, 150.0, false, true)))
        assertEquals("... and its last redraw at its very end, not up to half a second after it", 120L, wait(PadMapModel.FaceCd(180.0, 0.12, false, true)))
    }

    /** a fight: the state document is paced, up to half a second behind, so when a hidden cooldown's pie is done it still says "cooling" with
     *  no time. That old word draws no dim (the icon went half dark just as the spell was ready); a newer one does - the length was too
     *  short - and so does a cooldown whose time was never known */
    @Test fun theEndOfAHiddenCooldownDoesNotBlink() {
        val v = cast("n", 1, FLAT)
        hold(v)
        state(v, "n", 1, S("", 1, Cd.NONE))
        val box = boxOf(shot(v, FLAT))
        fun later(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        fun doc(cd: PadMapModel.FaceCd?) = v.trigCooldowns(cd?.let { mapOf(0 to it) } ?: emptyMap(), SystemClock.elapsedRealtime())
        fun cooling(u: Int = 1) = state(v, "n", 1, S("", u, Cd.OWN))
        fun chk(what: String, want: IntArray) {
            val b = shot(v, FLAT)
            assertTrue("$what: ${say(open(b, box))} / ${say(covered(b, box))}, wanted ${say(want)}", close(open(b, box), want) && close(covered(b, box), want))
        }
        val half = IntArray(3) { F[it] / 2 }
        cooling(); doc(PadMapModel.FaceCd(5.0, 0.6, false, true)); later(650)
        chk("its pie ran out, the state's word is from before that: as a ready one", F)
        later(300); cooling()
        chk("a state read after it says it still cools (the length was too short): half bright", half)
        doc(PadMapModel.FaceCd(5.0, 3.0, false, true)); later(400); cooling(); later(300); doc(null)
        chk("the document says it is over before its time (a reset): as a ready one", F)
        later(300); cooling(u = 0); doc(PadMapModel.FaceCd(5.0, 0.6, false, true)); later(650)
        chk("not usable: its grey, not a darker one", grey)
        // a cooldown with no length known: the document has the GCD's entry, then none
        later(1_000); state(v, "n", 1, S("", 1, Cd.GCD)); doc(PadMapModel.FaceCd(1.5, 1.5, true, true)); later(200); doc(null); cooling()
        chk("its time was never known: half bright, as before", half)
    }

    /** a fired hold's face in its first frames: its masked picture is not built yet and the plain icon stands in - with its layers all the same */
    @Test fun aFiredHoldsFirstFrameHasBothLayers() {
        val v = cast("", 0, FLAT).also { it.holdRefs = mapOf(7 to ref(FLAT)) }
        fun fired(s: S) {
            HoldCast.takeover.clear()
            val t0 = SystemClock.elapsedRealtime()
            HoldCast.takeover.start(8, 0, t0); HoldCast.takeover.cast(3_000L, t0)
            ShadowSystemClock.advanceBy(Duration.ofMillis(600))
            state(v, "n", 8, s)
            v.holdCooldowns(cds(7, s, gcd = false), SystemClock.elapsedRealtime())
        }
        fired(five[3])
        val first = paint(v.width, v.height) { v.draw(it) }                    // the very first draw: the picture is only asked for
        fired(five[0])
        val box = boxOf(shot(v, FLAT))
        assertTrue("no colour, half bright ${say(open(first, box))}", close(open(first, box), grey))
        assertTrue("the light line on its pie: ${light(first, box)} px", light(first, box) >= box.width() / 3)
        assertTrue("the pie ${say(covered(first, box))}", close(covered(first, box), dark(grey, 200)))
    }

    /** THE SKILL ALERT (the owner's words, 2026-12-09: "visually alerts the player when the skill is ready, and usable"): a big button's look is
     *  out while its spell cools its OWN cooldown, also where only a document says so - an In combat spell's state has no "cooling", and it
     *  stayed lit (found by issue 720's review). After any cast (the global cooldown) it stays, as on the add-on's own top bar */
    @Test fun theSkillAlertIsOutWhileItsSpellCools() {
        val look = JSONObject().put("st", 1).put("c", 3).put("i", 3).put("sp", 2)
        fun alert(set: Int, pos: Int, melee: Boolean) = JSONObject().put("type", "salert").put("f", true).put("pl", JSONArray().put(
            JSONObject().put("s", set).put("p", pos).apply { if (melee) put("idx", ID).put("xm", look) else put("id", ID).put("m", look) }))
            .put("a", JSONArray().put(JSONObject(look.toString()).put("id", ID)))                       // (tap to cast goes by the spell)
        fun px(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        val places = mapOf("Bare D-pad, its own slot, in a fight" to (1 to 1), "A ZR button's own slot, in a fight" to (3 to 5),
            "In combat spell on X" to (1 to 5), "In combat spell on ZL" to (2 to 8), "In melee spell on A" to (1 to 8), "Tap-to-cast bar" to (4 to 1))
        val states = listOf(five[0] to true, five[1] to false, five[2] to false, five[3] to false, S("usable, after any cast", 1, Cd.GCD) to true,
            S("not the power for it", 0, Cd.NONE, m = 1) to false)
        named = true
        val all = bars().associateBy { it.name }
        val bad = ArrayList<String>()
        for ((name, at) in places) for ((s, lit) in states) {
            SkillAlert.reset(); val plain = px(all.getValue(name).draw(FLAT, s))
            assertTrue(SkillAlert.onDoc(alert(at.first, at.second, melee = name.startsWith("In melee"))))
            val worn = px(all.getValue(name).draw(FLAT, s))
            val n = plain.indices.count { plain[it] != worn[it] }
            if (if (lit) n < 500 else n != 0) bad += "$name, ${s.name}: $n px of the alert (${if (lit) "wanted on" else "wanted none"})"
        }
        assertTrue("${bad.size} wrong:\n" + bad.joinToString("\n"), bad.isEmpty())
        // a cooldown over before its time (a reset, a charge left): on a slot of the game's own the state's word counts, not our countdown
        SkillAlert.reset()
        val v = cast("rt", 5, FLAT).also { hold(it, rt = true) }
        fun early(): IntArray {
            state(v, "rt", 5, S("", 1, Cd.NONE))
            v.trigCooldowns(mapOf(20 to PadMapModel.FaceCd(20.0, 12.0, false, true)), SystemClock.elapsedRealtime())
            return px(shot(v, FLAT))
        }
        val plain = early(); assertTrue(SkillAlert.onDoc(alert(3, 5, melee = false))); val worn = early()
        assertTrue("ready again before the learned time: the alert is on", plain.indices.count { plain[it] != worn[it] } > 500)
    }

    /** the document is only for the time a fight hides: out of one the bare slot's own exact times are the picture as before, and a place the
     *  state does not call cooling (another character's, a moment late) draws nothing */
    @Test fun theBareSlotsOwnTimesStayThePicture() {
        val v = cast("n", 1, FLAT)
        hold(v)
        fun px(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        fun same(a: Bitmap, b: Bitmap): Boolean = px(a).contentEquals(px(b))
        val late = mapOf(0 to PadMapModel.FaceCd(5.0, 4.6, false, false))
        state(v, "n", 1, S("", 1, Cd.OWN), times = true)
        v.trigCooldowns(emptyMap(), SystemClock.elapsedRealtime()); val exact = shot(v, FLAT)
        v.trigCooldowns(late, SystemClock.elapsedRealtime())
        assertTrue("its own times known: the document changes nothing", same(exact, shot(v, FLAT)))
        state(v, "n", 1, S("", 1, Cd.NONE))
        v.trigCooldowns(emptyMap(), SystemClock.elapsedRealtime()); val ready = shot(v, FLAT)
        v.trigCooldowns(late, SystemClock.elapsedRealtime())
        assertTrue("the state says ready: nothing drawn", same(ready, shot(v, FLAT)))
        state(v, "n", 1, S("", 1, Cd.OWN))
        assertTrue("cooling with no time (a fight): the document's", !same(ready, shot(v, FLAT)) && light(shot(v, FLAT), boxOf(ready)) == 0)
    }

    // ------------------------------------------------------------------------------------------------ the picture
    @Test fun thePictureOfEveryBar() {
        val out = System.getenv("COOLDOWN_LOOK_SHOTS")?.let { File(it).also { d -> d.mkdirs() } } ?: return
        gcdLeft = 0.71                                                   // (as the looks' own picture)
        // Revenge, Victory Rush (the first of each that the art root has)
        val icons = listOf(listOf(132353, 132341), listOf(132342, 135291)).mapNotNull { l -> l.firstOrNull { Icons.get(it) != null } }.ifEmpty { listOf(FLAT) }
        val side = 112; val gap = 14; val left = 330; val top = 74
        val all = bars()
        val colW = (side + gap) * 5 + 40
        val b = Bitmap.createBitmap(left + colW * icons.size, top + (side + gap) * all.size + 20, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.rgb(22, 18, 14))
        val p = Paint(Paint.ANTI_ALIAS_FLAG); val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
        for ((k, icon) in icons.withIndex()) for ((i, s) in five.withIndex()) {
            p.color = Color.rgb(235, 225, 205); p.textSize = 15f
            for ((j, w) in s.name.split(", ").withIndex()) c.drawText(w + if (j == 0 && s.name.contains(", ")) "," else "", (left + k * colW + i * (side + gap)).toFloat(), 40f + 18f * j, p)
        }
        for ((row, bar) in all.withIndex()) {
            val y = top + row * (side + gap)
            p.color = Color.rgb(255, 209, 90); p.textSize = 19f
            c.drawText(bar.name, 12f, y + side / 2f + 6f, p)
            val box = boxOf(bar.draw(FLAT, five[0]))
            val m = (box.width() * 0.22f).toInt()                          // the ring and the glyph with it
            val cut = Rect(box.left - m, box.top - m, box.right + m, box.bottom + m)
            for ((k, icon) in icons.withIndex()) for ((i, s) in five.withIndex()) {
                val pic = bar.draw(icon, s)
                val x = left + k * colW + i * (side + gap)
                c.save(); c.clipRect(x, y, x + side, y + side)
                c.translate(x.toFloat(), y.toFloat()); c.scale(side / cut.width().toFloat(), side / cut.height().toFloat())
                c.drawBitmap(pic, -cut.left.toFloat(), -cut.top.toFloat(), bmp)
                c.restore(); pic.recycle()
            }
        }
        File(out, "n720-built.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
