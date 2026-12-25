package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * NO RESET, AND THE BUTTONS ANSWER FOR WHAT IS ON SCREEN (the user, 2026-12-24: "you can only fully reset talents at a class trainer, so today
 * when you hit that button they all clear, but only the available points should clear"; issue 752): Talents and Legacy have Undo and Apply,
 * Remove is live on a point not applied yet only; a talent of the school before is never acted on; a tap on the chosen talent keeps its buttons;
 * a refused Apply says so. The add-on's half: tools/test_talent_undo.py, tools/test_legacy.py.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TalentUndoTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val taps = ArrayList<Pair<String, Int>>()

    private val ADD = 848f to 670f
    private val REMOVE = 1095f to 670f
    private val UNDO = 776f to (H - 68f)
    private val APPLY = 1090f to (H - 68f)

    @Before fun words() { Tr.init(app); Settings.init(app); Tr.setChoice(app, "en") }
    @After fun back() = Tr.setChoice(app, "auto")

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }

    /** school 1: talent 11 (3 of 5 [on] of them not applied yet) and 12 (nothing in it); school 2: talent 21 */
    private fun tree(on: Int = 0, back: Boolean = true, staged: Boolean = on > 0, edit: Boolean = true, low: Int = 0, have: Int = 5): TalentsModel.Tree {
        fun node(id: Int, g: Int, c: Int, r: Int, rk: Int, a: Int) = JSONObject().put("id", id).put("g", g).put("c", c).put("r", r).put("rk", rk).put("a", a)
            .put("p", rk).put("max", 5).put("st", if (rk > 0) "part" else "open").put("cp", true).put("cr", back && rk > 0).put("n", "Talent $id")
            .apply { if (rk > a) put("pend", "+") }
        val groups = JSONArray()
        for ((i, s) in listOf("Arms", "Fury", "Protection").withIndex()) groups.put(JSONObject().put("id", 500 + i).put("n", s).put("i", 0).put("spent", 0))
        return TalentsModel.parse(JSONObject().put("type", "talents").put("v", "t11").put("t", JSONObject().put("lvl", 60).put("use", true).put("g", 1).put("ng", 1)
            .put("staged", staged).put("edit", edit).put("pool", JSONObject().put("have", have).put("max", 51).put("spent", 30)).put("groups", groups)
            .put("nodes", JSONArray().put(node(11, 1, 0, 0, 3, 3 - on)).put(node(12, 1, 1, 0, 0, 0)).put(node(21, 2, 0, 0, 0, 0))
                .apply { if (low > 0) put(node(13, 1, 1, low, 5, 5)) })))!!
    }

    private fun room(t: TalentsModel.Tree = tree()): TalentsView {
        val v = TalentsView(app) { row, col -> taps += row to col }
        v.held = true
        lay(v)
        v.update(t); v.chosen(11, 1)
        return v
    }

    private fun TalentsView.chosen(id: Int, school: Int) =
        onDetail(TalentsModel.parseSel(JSONObject().put("type", "talentsel").put("sch", school).put("sel", JSONObject().put("id", id)))!!)
    private fun TalentsView.ctl(s: String) = onCtl(TalentsModel.parseCtl(JSONObject("""{"type":"talentsctl","c":$s}"""))!!)
    private fun ack(op: String, ok: Boolean, why: String? = null) =
        JSONObject().put("op", op).put("ok", ok).apply { if (why != null) put("why", why) }

    private fun finger(v: View, p: Pair<Float, Float>) {
        val t = SystemClock.uptimeMillis()
        for (a in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, a, p.first, p.second, 0).let { v.onTouchEvent(it); it.recycle() }
    }
    private fun tapped(): List<Int> = taps.map { it.second }.also { taps.clear() }
    private fun field(v: View, name: String): Any? = v.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(v)
    private fun pixels(v: View) = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).let { b -> v.draw(Canvas(b)); IntArray(W * H).also { b.getPixels(it, 0, W, 0, 0, W, H) } }

    @Test fun nowhereDoesAFingerSendTheOldReset() {
        val v = room(tree(on = 1))
        val l = LegacyView(app, { row, col -> taps += row to col }, {}).apply {
            held = true; lay(this)
            update(LegacyModel.parse(JSONObject(LegacyFixture.room(1, staged = true)))!!); onDetail(LegacyModel.parseSel(JSONObject(LegacyFixture.detail(101)))!!)
        }
        for (x in 712 until W step 24) for (y in 600 until H step 24) {
            finger(v, x.toFloat() to y.toFloat()); v.reset()
            l.tap(x.toFloat(), y.toFloat()); l.reset()
        }
        assertTrue("the foot and the two buttons were tried", taps.any { it.second == TalentsModel.PAD_ADD })
        assertTrue("column 9 is not in use", taps.none { it.first == TalentsModel.ROW_ACTIONS && it.second == 9 })
    }

    @Test fun removeIsLiveOnAPointNotAppliedYetOnly() {
        finger(room(tree(on = 0)), REMOVE)
        assertTrue("three applied points stay", tapped().isEmpty())
        finger(room(tree(on = 1)), REMOVE)
        assertEquals(listOf(TalentsModel.PAD_REMOVE), tapped())
        finger(room(tree(on = 1, back = false)), REMOVE)
        assertTrue("another talent leans on it: the game keeps it", tapped().isEmpty())
        val v = LegacyView(app, { row, col -> taps += row to col }, {}).apply { held = true; lay(this); onDetail(LegacyModel.parseSel(JSONObject(LegacyFixture.detail(LegacyFixture.STAGED_ID)))!!) }
        val doc = LegacyFixture.room(1, staged = true, sel = LegacyFixture.STAGED_ID)
        v.update(LegacyModel.parse(JSONObject(doc))!!); v.tap(REMOVE.first, REMOVE.second)
        assertEquals(listOf(LegacyModel.OP_REMOVE), tapped())
        v.update(LegacyModel.parse(JSONObject(doc.replace("\"cr\":true", "\"cr\":false")))!!); v.tap(REMOVE.first, REMOVE.second)
        assertTrue(tapped().isEmpty())
    }

    /** the app is new, the game still runs the old add-on: its cursor on Reset is said, not hidden */
    @Test fun theOldResetAsksForAReload() {
        val said = ArrayList<String>()
        val c = object : Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) { said += text; super.drawText(text, x, y, paint) }
        }
        val line = "Reload the game to finish the update"
        val v = room(tree(on = 1))
        val l = LegacyView(app, { _, _ -> }, {}).apply { held = true; lay(this); update(LegacyModel.parse(JSONObject(LegacyFixture.room(1, sel = null)))!!) }
        for (foot in 1..3) {
            v.ctl("""{"focus":"foot","foot":$foot}"""); said.clear(); v.draw(c)
            assertEquals("Talents, foot $foot", foot == 2, line in said)
            l.onCtl(LegacyModel.parseCtl(JSONObject(LegacyFixture.ctl("foot", foot = foot)))!!); said.clear(); l.draw(c)
            assertEquals("Legacy, foot $foot", foot == 2, line in said)
        }
    }

    @Test fun undoIsLiveOnlyWhileSomethingWaits() {
        val none = room(tree(on = 0)); finger(none, UNDO)
        assertNull(field(none, "touchBox"))
        val v = room(tree(on = 1)); finger(v, UNDO)
        assertEquals("it asks first", "undo", field(v, "touchBox")); assertTrue(tapped().isEmpty())
    }

    @Test fun theCursorStandsOnUndoOrApplyFromAnAddOnOfEitherAge() {
        val v = room(tree(on = 1))
        v.ctl("""{"focus":"grid"}"""); val rest = pixels(v)
        fun lit(foot: Int, x: IntRange): Boolean {
            v.ctl("""{"focus":"foot","foot":$foot}"""); val now = pixels(v)
            return (H - 130 until H).any { y -> x.any { now[y * W + it] != rest[y * W + it] } }
        }
        assertTrue("1 = Undo", lit(1, 712..940)); assertFalse(lit(1, 1000..1235))
        assertTrue("3 = Apply", lit(3, 1000..1235)); assertFalse(lit(3, 712..940))
        assertFalse("2 = the Reset of an add-on older than the app: nothing is lit", lit(2, 712..1235))
    }

    @Test fun afterASchoolChangeTheTalentBeforeIsNotActedOn() {
        val v = room()
        finger(v, ADD); assertEquals(listOf(TalentsModel.PAD_ADD), tapped())
        finger(v, 600f to 112f)                                               // the second school's tab
        assertEquals(listOf(TalentsModel.PAD_SCHOOL_1 + 1), tapped())
        v.chosen(11, 2)                                                       // the add-on's echo: the new school, the talent of the old one
        finger(v, ADD); finger(v, REMOVE)
        assertTrue("talent 11 is not on screen", tapped().isEmpty())
        v.chosen(21, 2); finger(v, ADD)
        assertEquals(listOf(TalentsModel.PAD_ADD), tapped())
    }

    @Test fun aTapOnTheChosenTalentKeepsItsButtons() {
        val v = room()
        val first = 112f to 215f; val second = 272f to 215f
        finger(v, first); taps.clear()                                        // no echo comes: an older add-on has nothing new to say
        finger(v, ADD)
        assertEquals(listOf(TalentsModel.PAD_ADD), tapped())
        finger(v, second); finger(v, first); taps.clear()                     // two picks on their way: wait for the last one's echo
        finger(v, ADD); assertTrue(tapped().isEmpty())
        v.chosen(12, 1); finger(v, ADD); assertTrue(tapped().isEmpty())
        v.chosen(11, 1); finger(v, ADD); assertEquals(listOf(TalentsModel.PAD_ADD), tapped())
    }

    /** issue 752's look: a tree of seven rows (every class's) stands on the ground whole, its last talent answers a finger without a scroll */
    @Test fun sevenRowsFitWithoutAScroll() {
        val v = room(tree(low = 6))
        pixels(v)                                                             // drawn once, every row
        finger(v, 272f to 850f)
        assertEquals(listOf(1 + 4 * 6), tapped())
        finger(v, 272f to 915f)
        assertTrue("under the last row", tapped().isEmpty())
        val long = room(tree(low = 8))                                        // nine rows: the last one only after a drag
        val t = SystemClock.uptimeMillis()
        for ((a, y) in listOf(MotionEvent.ACTION_DOWN to 800f, MotionEvent.ACTION_MOVE to 700f, MotionEvent.ACTION_MOVE to 200f, MotionEvent.ACTION_UP to 200f))
            MotionEvent.obtain(t, t, a, 500f, y, 0).let { long.onTouchEvent(it); it.recycle() }
        finger(long, 272f to 850f)
        assertEquals(listOf(1 + 4 * 8), tapped())
    }

    /** the line under the buttons: the trainer only where both are grey for that reason, never on a talent that still takes a point */
    @Test fun theLineUnderTheButtonsSaysWhy() {
        fun line(t: TalentsModel.Tree, id: Int): String? {
            val v = room(t); v.chosen(id, 1)
            val m = TalentsView::class.java.getDeclaredMethod("status", TalentsModel.Tree::class.java, TalentsModel.Node::class.java).apply { isAccessible = true }
            return (m.invoke(v, t, TalentsModel.find(t, id)) as Pair<*, *>?)?.first as String?
        }
        assertEquals("Applied points only come out at a class trainer", line(tree(low = 6), 13))
        assertNull("it still takes a point", line(tree(low = 6), 11))
        assertEquals("No talent points left", line(tree(have = 0), 11))
        assertEquals("1 point not applied yet", line(tree(on = 1), 11))
        assertEquals("2 points not applied yet", line(tree(on = 2, low = 6), 13))
    }

    @Test fun aRefusedApplySaysSo() {
        for ((op, why, line) in listOf(Triple("apply", "refused", "The game didn't apply your changes"), Triple("applied", "failed", "The game didn't apply your changes"),
            Triple("apply", "locked", "The game doesn't allow changes right now"), Triple("apply", "nothing", "There is nothing to apply"))) {
            val v = room(tree(on = 1))
            v.ctl("""{"focus":"grid","busy":true}""")
            finger(v, ADD); assertTrue("an Apply is under way", tapped().isEmpty())
            v.onAck(TalentsModel.parseAck(ack(op, false, why).put("type", "talentsack"))!!)
            assertEquals(line, field(v, "specNote"))
            finger(v, ADD); assertEquals("nothing is under way any more", listOf(TalentsModel.PAD_ADD), tapped())

            val l = LegacyView(app, { _, _ -> }, {})
            l.onAck(LegacyModel.parseAck(ack(op, false, why).put("type", "legacyack"))!!)
            assertEquals(line, field(l, "refused"))
        }
        val v = room(tree(on = 1))
        v.onAck(TalentsModel.parseAck(ack("applied", true).put("type", "talentsack"))!!)
        assertNull("taken: nothing to say", field(v, "specNote"))
        assertNotNull(TalentsModel.applyNote(TalentsModel.Ack("apply", false, "combat", null)))
        assertNull("other answers are not an Apply's", TalentsModel.applyNote(TalentsModel.Ack("add", false, "refused", 11)))
    }
}
