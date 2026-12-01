package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * SMART Y'S % MISSING (PadMap m212; the user: "On smart y food and water i want to be able to adjust the % missing"), off-device: the
 * Controller room's Smart Y list as a sub-page -
 * - the Food and Water rows say their value ("at 20% missing") and carry a - and a + (10 to 90, in tens); a buff row has neither;
 * - a press sends ONE batch: the row's pick, the level op (Or's cell 28), the value's select cell (sel0 + pct / 10 - 1); the row shows
 *   the new value at once (until the add-on's next list says it), and a second press steps on from it;
 * - the ends: - greyed at 10, + at 90 (no stop, nothing sent); the pad reaches both and A presses them;
 * - an add-on before m212 (no `miss`): the old "< 80%" tag and no control.
 *
 * With SMARTY_THR_SHOTS_DIR set it renders the list (SMARTY_THR_BEFORE=1: as the add-on before m212 sent it);
 * THEME_ART_ROOT = an art root laid out like the app's (ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmartYThresholdsShotsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var doc: SmartYModel.Doc? = null
    private var n = 0
    private val sent = ArrayList<List<Pair<String, Int>>>()
    private val before = System.getenv("SMARTY_THR_BEFORE") == "1"

    private fun art(root: String? = System.getenv("THEME_ART_ROOT")) {
        val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, root?.let { File(it) })
        UiKit.root = UiKit.root
        for (nm in listOf("castCache", "castMissing")) when (val o = UiKit::class.java.getDeclaredField(nm).apply { isAccessible = true }.get(UiKit)) {
            is MutableMap<*, *> -> o.clear(); is MutableSet<*> -> o.clear()
        }
    }

    private fun lay(r: View) {
        for (k in 0..2) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            r.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
            r.layout(0, 0, W, H)
            r.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        }
    }

    private val buffs = listOf(SmartYModel.Buff(1, "Arcane Intellect", 135932, false), SmartYModel.Buff(2, "Frost Armor", 135843, false),
        SmartYModel.Buff(3, "Ice Armor", 135843, false))

    private val stdRows = listOf(SmartYModel.Row("food"), SmartYModel.Row("drink"), SmartYModel.Row("buff", listOf(1)),
        SmartYModel.Row("buff", listOf(2, 3)), SmartYModel.Row("fire"))

    /** the list as the add-on sends it; [miss] null = an add-on before m212 (no values, no level op) */
    private fun mageDoc(rows: List<SmartYModel.Row> = stdRows, miss: Map<String, Int>? = mapOf("food" to 20, "drink" to 20)) =
        SmartYModel.Doc(
            rows = rows, list = buffs, at = null, row = "gamemenu", pad = true, sel0 = 8,
            ops = mapOf("remove" to 24, "up" to 25, "down" to 26, "add" to 27, "addor" to 28, "out" to 29) +
                (if (miss != null) mapOf("level" to 28) else emptyMap()),
            on = true, manners = false,
            kinds = mapOf("food" to 8, "drink" to 9, "manners" to 10, "fire" to 11),
            icons = mapOf("food" to 133964, "drink" to 132794, "fire" to 135805),
            miss = miss ?: emptyMap())

    private fun room(): SettingsRoom {
        Settings.init(app); SettingsTabs.init(app); GameUi.init(app); HomeSettings.init(app); CastSettings.init(app)
        art()
        val act = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = SettingsView(act) { }
        v.smartDoc = { doc }
        v.smartTaps = { t -> sent.add(t); true }
        v.smartSpellCells = { listOf("spells" to 30, "spells" to 31) }
        return SettingsRoom(act, v) { null }.also { act.setContentView(it); it.show(SettingsTabs.Tab.CONTROLLER); lay(it) }
    }

    private fun press(r: SettingsRoom, k: String) { r.pad.onPad(JSONObject().put("k", k).put("n", ++n)); lay(r) }

    private fun openList(r: SettingsRoom) {
        r.ctlTiles.first { "smarty" in it.tileIds() }.press("smarty", ControllerTiles.LIST, 0); lay(r)
        assertEquals(View.VISIBLE, r.smartYPage.visibility)
    }

    private fun holdAndOpen(r: SettingsRoom) {
        r.pad.enter(); r.pad.onGuestAck(JSONObject().put("op", "hold").put("ok", true)); lay(r)
        openList(r)
        press(r, "PADDDOWN")
    }

    private fun tap(v: View, x: Float, y: Float) {
        val d = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0); v.dispatchTouchEvent(d); d.recycle()
        val u = MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, x, y, 0); v.dispatchTouchEvent(u); u.recycle()
    }

    private fun rowBox(r: SettingsRoom, label: String) =
        r.smartYPage.list.focusTargets().first { r.smartYPage.list.rowAt(24f, it.centerY()) == label }

    /** the row's small buttons (pad stops), right to left */
    private fun buttons(r: SettingsRoom, label: String): List<RectF> {
        val box = rowBox(r, label)
        return r.smartYPage.list.focusTargets().filter { it.centerY() > box.top && it.centerY() < box.bottom && it.width() < 100f }
            .sortedByDescending { it.right }
    }

    private fun tag(r: SettingsRoom, label: String): String? {
        val l = r.smartYPage.list
        val box = rowBox(r, label)
        return l.smartRowTag(doc!!.rows.indices.first { SmartYModel.label(doc!!, it) == label }).also { assertTrue(!box.isEmpty) }
    }

    private fun tapBox(r: SettingsRoom, b: RectF) { tap(r.smartYPage.list, b.centerX(), b.centerY()); lay(r) }

    private fun contentTop(r: SettingsRoom, v: View): Float {
        val sc = SettingsRoom::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(r) as android.widget.ScrollView
        val content = sc.getChildAt(0)
        var y = 0f; var cur: View = v
        while (cur !== content) { y += cur.top; cur = cur.parent as View }
        return y
    }

    private fun inPage(r: SettingsRoom, b: RectF) = RectF(b).apply { offset(0f, contentTop(r, r.smartYPage.list)) }

    @After fun forget() {
        GameUi.character = null
        Tr.setChoice(app, "auto")
    }

    @Test fun foodAndWaterSayTheirValueAndCarryTheControl() {
        doc = mageDoc(miss = mapOf("food" to 30, "drink" to 20))
        val r = room(); openList(r)
        assertEquals("at 30% missing", tag(r, "Food"))
        assertEquals("at 20% missing", tag(r, "Water"))
        // Food (top: Up greyed): X, +, -, Down; Water: X, +, -, Down, Up
        assertEquals(4, buttons(r, "Food").size)
        assertEquals(5, buttons(r, "Water").size)
        // a buff row: X, Or, Down, Up as before; Sit by the fire: X, Up (the last row)
        assertEquals(4, buttons(r, "Arcane Intellect").size)
        assertEquals(2, buttons(r, "Sit by the fire").size)
    }

    @Test fun plusAndMinusSendOneBatchAndShowAtOnce() {
        doc = mageDoc()
        val r = room(); openList(r)
        val plus = buttons(r, "Food")[1]
        tapBox(r, plus)
        assertEquals(listOf("gamemenu" to 8, "gamemenu" to 28, "gamemenu" to 10), sent.last())     // Food (row 1), level, 30 %
        assertEquals("at 30% missing", tag(r, "Food"))                                            // shown at once
        tapBox(r, buttons(r, "Food")[1])
        assertEquals(listOf("gamemenu" to 8, "gamemenu" to 28, "gamemenu" to 11), sent.last())     // on from the shown value: 40 %
        // the add-on's next list says 40: still 40
        doc = mageDoc(miss = mapOf("food" to 40, "drink" to 20)); lay(r)
        assertEquals("at 40% missing", tag(r, "Food"))
        // Water's minus: the 2nd row, 10 %
        tapBox(r, buttons(r, "Water")[2])
        assertEquals(listOf("gamemenu" to 9, "gamemenu" to 28, "gamemenu" to 8), sent.last())
        assertEquals("at 10% missing", tag(r, "Water"))
        assertEquals("at 40% missing", tag(r, "Food"))                                            // the other row untouched
    }

    @Test fun theEndsStop() {
        doc = mageDoc(miss = mapOf("food" to 90, "drink" to 10))
        val r = room(); openList(r)
        // Food at 90: its + greyed (no stop): X, -, Down; Water at 10: its - greyed: X, +, Down, Up
        assertEquals(3, buttons(r, "Food").size)
        assertEquals(4, buttons(r, "Water").size)
        val n0 = sent.size
        val minus = buttons(r, "Food")[1]
        tapBox(r, minus)
        assertEquals(listOf("gamemenu" to 8, "gamemenu" to 28, "gamemenu" to 15), sent.last())     // 80 %
        assertEquals(n0 + 1, sent.size)
    }

    @Test fun aRefusalPutsBackTheListsValue() {
        doc = mageDoc()
        val r = room(); openList(r)
        tapBox(r, buttons(r, "Food")[1])
        assertEquals("at 30% missing", tag(r, "Food"))
        r.smartYPage.list.onSmartAck("level", false, "10 to 90")
        lay(r)
        assertEquals("at 20% missing", tag(r, "Food"))
    }

    @Test fun thePadPressesThem() {
        doc = mageDoc()
        val r = room(); holdAndOpen(r)
        // walk the cursor to Food's +, then A
        val plus = inPage(r, buttons(r, "Food")[1])
        var k = 0
        while (r.pad.focusBox() != plus && k++ < 20) press(r, if ((r.pad.focusBox()?.centerY() ?: 0f) < plus.top) "PADDDOWN" else "PADDRIGHT")
        assertEquals(plus, r.pad.focusBox())
        press(r, "PADDLEFT")
        assertEquals(inPage(r, buttons(r, "Food")[2]), r.pad.focusBox())                         // left of + is -
        press(r, "PAD1")
        assertEquals(listOf("gamemenu" to 8, "gamemenu" to 28, "gamemenu" to 8), sent.last())      // 10 %
    }

    @Test fun anOldAddOnKeepsTheOldTag() {
        doc = mageDoc(miss = null)
        val r = room(); openList(r)
        assertEquals("< 80%", tag(r, "Food"))
        assertEquals(3, buttons(r, "Water").size)                                                 // X, Down, Up: no control
        assertNull(SmartYModel.miss(doc!!, "food"))
    }

    // ---------------------------------------------------------------- the renders (SMARTY_THR_SHOTS_DIR)

    @Test fun shots() {
        val out = System.getenv("SMARTY_THR_SHOTS_DIR")?.let { File(it) } ?: return
        out.mkdirs()
        val t = if (before) "before" else "after"
        fun d(food: Int, drink: Int) = if (before) mageDoc(miss = null) else mageDoc(miss = mapOf("food" to food, "drink" to drink))
        fun shot(r: SettingsRoom, name: String) {
            lay(r); Thread.sleep(250); lay(r)
            val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(Theme.ink); r.draw(c)
            File(out, "${t}_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        doc = d(20, 20)
        var r = room(); holdAndOpen(r); shot(r, "1_defaults")
        doc = d(30, 50)
        r = room(); holdAndOpen(r)
        if (!before) {
            val plus = inPage(r, buttons(r, "Food")[1])
            var k = 0
            while (r.pad.focusBox() != plus && k++ < 20) press(r, if ((r.pad.focusBox()?.centerY() ?: 0f) < plus.top) "PADDDOWN" else "PADDRIGHT")
        }
        shot(r, "2_food30_water50_cursor_on_plus")
        doc = d(90, 10)
        r = room(); openList(r); shot(r, "3_ends_90_10")
        for (l in listOf("es", "fr")) {
            listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
                .firstOrNull { it.canRead() }?.let { Tr.load(l, it.readText()) }
            Tr.setChoice(app, l)
            doc = d(30, 20)
            r = room(); openList(r); shot(r, "4_$l")
        }
    }
}
