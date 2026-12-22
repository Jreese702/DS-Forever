package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ISSUE 743 (2026-12-21, "cannot switch tab to enable my primary spec"): the Talents room's Primary / Secondary tabs answer a finger as they
 * answer A. The finger sends the tab's own column (TalentsModel.PAD_SPEC_1 + 0 / 1); the add-on switches or refuses, and its answer is the
 * line at the room's foot. What the add-on does with the two columns: tools/test_talent_spec.py.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TalentSpecTouchTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val taps = ArrayList<Pair<String, Int>>()
    private var doors = 0

    @Before fun words() { Tr.init(app); Settings.init(app) }

    /** the room with [specs] specs learned and [active] in force; [held] = the add-on's Talents page holds the controller */
    private fun room(specs: Int = 2, active: Int = 2, held: Boolean = true, combat: Boolean = false, open: Boolean = true): TalentsView {
        val v = TalentsView(app) { row, col -> taps += row to col }
        v.onLegacy = { doors++ }
        val groups = JSONArray()
        for ((i, s) in listOf("Arms", "Fury", "Protection").withIndex()) groups.put(JSONObject().put("id", 500 + i).put("n", s).put("i", 0).put("spent", 0))
        v.update(TalentsModel.parse(JSONObject().put("type", "talents").put("v", "t10").put("t", JSONObject().put("lvl", if (open) 60 else 6)
            .put("use", open).put("g", active).put("ng", specs).put("combat", combat).put("pool", JSONObject().put("have", 0).put("max", 51).put("spent", 51))
            .put("groups", groups).put("nodes", JSONArray())))!!)
        v.held = held
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        return v
    }

    private fun finger(v: View, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        for (a in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, a, x, y, 0).let { v.onTouchEvent(it); it.recycle() }
    }

    private fun tapped(): List<Pair<String, Int>> = taps.toList().also { taps.clear() }
    private fun cells(vararg col: Int) = col.map { TalentsModel.ROW_ACTIONS to it }

    // the middles of the two tabs as they are drawn (TalentsView.specRects)
    private val primary = 415f to 31f
    private val secondary = 637f to 31f

    @Test fun aFingerOnATabAsksForThatSpec() {
        val v = room()
        finger(v, primary.first, primary.second)
        assertEquals("Primary", cells(TalentsModel.PAD_SPEC_1), tapped())
        finger(v, secondary.first, secondary.second)
        assertEquals("Secondary, the active one: asked too, as A does (the add-on says it is active)", cells(TalentsModel.PAD_SPEC_1 + 1), tapped())
        assertEquals("the columns the add-on reads", listOf(11, 12), listOf(TalentsModel.PAD_SPEC_1, TalentsModel.PAD_SPEC_1 + 1))
    }

    @Test fun oneSpecLearnedOrAFightAreAskedTooSoTheReasonIsSaid() {
        val one = room(specs = 1, active = 1)
        finger(one, secondary.first, secondary.second)
        assertEquals(cells(TalentsModel.PAD_SPEC_1 + 1), tapped())
        val fight = room(combat = true)
        finger(fight, primary.first, primary.second)
        assertEquals(cells(TalentsModel.PAD_SPEC_1), tapped())
    }

    @Test fun theTabsReachAFingerNeedsAndNoFurther() {
        val v = room()
        for (p in listOf(415f to 1f, 415f to 60f, 326f to 31f, 505f to 31f)) {
            finger(v, p.first, p.second); assertEquals("near Primary $p", cells(TalentsModel.PAD_SPEC_1), tapped())
        }
        for (p in listOf(637f to 60f, 507f to 31f, 767f to 31f)) {
            finger(v, p.first, p.second); assertEquals("near Secondary $p", cells(TalentsModel.PAD_SPEC_1 + 1), tapped())
        }
        finger(v, 637f, 74f)
        assertEquals("the school tab under it keeps its own", cells(TalentsModel.PAD_SCHOOL_1 + 1), tapped())
        finger(v, 860f, 31f)
        assertEquals("the Legacy door too", 1, doors); assertTrue(tapped().isEmpty())
        finger(v, 200f, 31f)
        assertTrue("the header's left end is nothing", tapped().isEmpty())
    }

    @Test fun aRoomWithoutTheControllerOpensTheAddOnsPageFirst() {
        // the add-on reads the two columns as the tabs on its Talents page only (they are the Controller tab's elsewhere)
        val v = room(held = false)
        finger(v, primary.first, primary.second)
        assertEquals(cells(TalentsModel.PAD_OPEN, TalentsModel.PAD_SPEC_1), tapped())
        // never in a fight: the game keeps the controller there, and the add-on says "in combat" without the page
        val fight = room(held = false, combat = true)
        finger(fight, primary.first, primary.second)
        assertEquals(cells(TalentsModel.PAD_SPEC_1), tapped())
    }

    @Test fun aGreyedPageOrABoxOverItAnswersNothing() {
        val low = room(open = false)
        finger(low, primary.first, primary.second); finger(low, secondary.first, secondary.second)
        assertTrue("talents not open yet: as A", tapped().isEmpty())
        val v = room()
        v.onCtl(TalentsModel.parseCtl(JSONObject("""{"type":"talentsctl","c":{"focus":"foot","foot":3,"box":"apply"}}"""))!!)
        finger(v, primary.first, primary.second)
        assertTrue("under the Apply box", tapped().isEmpty())
    }

    private fun shot(v: View): Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    private fun pixels(b: Bitmap) = IntArray(W * H).also { b.getPixels(it, 0, W, 0, 0, W, H) }

    /**
     * the add-on's answer to the finger is the line at the room's foot, for every answer it has, and it can be READ there: until the review the
     * two panes were drawn over it, and all but the ten pixels between them was gone (A's answers too, since 1.0.52)
     */
    @Test fun everyAnswerIsSaidInTheRoom() {
        for ((why, line) in listOf(null to "Switching to your Secondary spec", "already" to "Your Secondary spec is already active",
            "not learned" to "Learn a second spec first", "staged" to "Apply or Undo your talent changes first",
            "combat" to "Can't switch specs in combat", "page" to "The game didn't switch specs")) {
            val v = room(active = 1)
            val before = pixels(shot(v))
            finger(v, secondary.first, secondary.second)
            assertEquals(cells(TalentsModel.PAD_SPEC_1 + 1), tapped())
            answer(v, why)
            assertEquals(line, TalentsView::class.java.getDeclaredField("specNote").apply { isAccessible = true }.get(v))
            val after = pixels(shot(v))
            val columns = (0 until W).count { x -> (0 until H).any { y -> before[y * W + x] != after[y * W + x] } }
            val words = UiKit.bodyPaint(18f).measureText(line)
            assertTrue("\"$line\": $columns columns of the picture changed, its words are $words wide", columns >= words)
        }
    }

    private fun answer(v: TalentsView, why: String?) {
        val ack = JSONObject().put("type", "talentsack").put("op", "spec").put("ok", why == null).put("id", 2)
        if (why != null) ack.put("why", why)
        v.onAck(TalentsModel.parseAck(ack)!!)
    }

    /** the room with an answer showing, in English and French (TALENT_SHOTS_DIR; TALENT_ART_ROOT = an art root laid out like the app's) */
    @Test fun shots() {
        val dir = java.io.File(System.getenv("TALENT_SHOTS_DIR") ?: return).apply { mkdirs() }
        val rootDir = ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }
        val was = rootDir.get(null)
        try {
            System.getenv("TALENT_ART_ROOT")?.let { rootDir.set(null, java.io.File(it)); UiKit.root = UiKit.root }
            for (lang in listOf("en", "fr")) {
                Tr.setChoice(app, lang)
                val v = room(active = 1)
                val nodes = JSONArray()
                for (r in 0..5) for (col in 0..3) if ((r + col) % 2 == 0) nodes.put(JSONObject().put("id", 10 + r * 4 + col).put("g", 1).put("c", col).put("r", r)
                    .put("rk", if (r < 3) 2 else 0).put("a", 2).put("max", 5).put("st", if (r < 3) "part" else "locked").put("n", "A talent"))
                val groups = JSONArray()
                for ((i, n) in listOf("Arms", "Fury", "Protection").withIndex()) groups.put(JSONObject().put("id", 500 + i).put("n", n).put("i", 0).put("spent", 0))
                v.update(TalentsModel.parse(JSONObject().put("type", "talents").put("v", "t10").put("t", JSONObject().put("lvl", 60).put("use", true).put("g", 1)
                    .put("ng", 2).put("cls", "WARRIOR").put("pool", JSONObject().put("have", 0).put("max", 51).put("spent", 51)).put("groups", groups).put("nodes", nodes)))!!)
                for (pass in 0..2) { shot(v); org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(200) }
                answer(v, "staged")
                java.io.File(dir, "talents_spec_$lang.png").outputStream().use { shot(v).compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        } finally { Tr.setChoice(app, "auto"); rootDir.set(null, was); UiKit.root = UiKit.root }
    }
}
