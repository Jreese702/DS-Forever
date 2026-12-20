package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
 * ISSUE 733 (the owner's pick 12-19 "Quick bugs"; the player: "mail ui to send objects is fully bugged, cropped on the right and doesnt
 * show components bag"): Send Mail's attachment chooser (InteractView.bagPicker). The box was sized for a 40 px margin a side while
 * UiKit.dialog pads 50.4 px and the grid starts 30 px further in, so the 8th column ran ~51 px past the clip. Now:
 *  - on the Thor's 1240 all eight columns stand whole inside the chooser's clip (every tile's touch rect too), the 8th included;
 *  - an item from the reagent bag (bag 5, Interact i201) is a tile like any other, its touch hands the add-on `mailattach 5 ...`;
 *  - a narrower window drops a column rather than cropping one (pickerCols).
 * With MAIL_PICKER_SHOTS_DIR set the page is drawn as mail_picker_<case>.png; MAIL_PICKER_ART_ROOT = an art root laid out like the app's.
 * All names are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MailPickerShotsTest {
    private val out: File? = System.getenv("MAIL_PICKER_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val H = 1080 - Strip.HEIGHT

    private fun art() {
        System.getenv("MAIL_PICKER_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        Settings.init(app)
        Tr.init(app)
    }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun settle() { for (i in 0 until 20) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(o: Any, name: String): T = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o) as T

    /** ten items: eight in the backpack and bag 4 (a soulbound one among them), two in the reagent bag (5) */
    private fun bags(): JSONArray {
        val a = JSONArray()
        for (k in 0 until 10) {
            val bag = when { k < 6 -> 0; k < 8 -> 4; else -> 5 }
            val o = JSONObject().put("bag", bag).put("s", k + 1).put("id", 2000 + k).put("icon", 134000 + k).put("n", 1 + k % 3)
                .put("q", 1).put("name", "Thing $k").put("slot", 20 + k)
            if (k == 2) o.put("bound", true)
            a.put(o)
        }
        return a
    }

    private fun doc(v: InteractView): JSONObject {
        val act = JSONObject().put("edit_to", 1).put("edit_subject", 2).put("edit_body", 3).put("send", 4).put("clear", 5).put("pick", 6)
            .put("tab_inbox", 7).put("tab_send", 8).put("close", 9).put("unpick", 10)
        val send = JSONObject().put("to", "").put("subject", "").put("body", "").put("price", 30).put("max", 12).put("items", JSONArray())
            .put("bags", bags())
        val gn = InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }
        return JSONObject().put("type", "interact").put("iv", "i201").put("mode", true).put("_gt", gn.invoke(v) as Long)
            .put("mail", JSONObject().put("tab", "send").put("money", 102345).put("send", send).put("act", act))
            .put("nav", JSONObject().put("on", true).put("cur", "mailattach 5 9 2008"))
    }

    private fun draw(v: InteractView, w: Int, name: String): Bitmap {
        val bm = Bitmap.createBitmap(w, H, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) { val c = Canvas(bm); c.drawColor(Theme.ink); v.draw(c); ShadowLooper.idleMainLooper() }
        out?.let { d -> d.mkdirs(); File(d, "mail_picker_$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return bm
    }

    private fun tiles(v: InteractView): List<Pair<RectF, String>> =
        field<ArrayList<Pair<RectF, String>>>(v, "hits").filter { it.second.contains("mailattach") || it.second.startsWith("why:Soulbound") }

    private fun rig(w: Int): InteractView {
        art()
        val v = InteractView(app).apply { dryRun = true }
        lay(v, w, H)
        v.update(doc(v), true)
        settle(); lay(v, w, H)
        return v
    }

    @Test fun eightWholeColumnsOnTheThorAndTheReagentBagListed() {
        val v = rig(1240)
        draw(v, 1240, "thor")
        val t = tiles(v)
        assertEquals("every item has its tile", 10, t.size)
        val clip: RectF = field(v, "viewB")
        val lefts = t.map { it.first.left }.distinct().sorted()
        assertEquals("eight columns on the Thor", InteractView.PICK_COLS, lefts.size)
        for ((r, what) in t) {
            assertTrue("tile $what whole inside the chooser's clip $clip: $r", r.left >= clip.left && r.right <= clip.right)
            assertEquals("tile $what is a whole tile wide", InteractView.PICK_SZ, r.width(), 0.01f)
        }
        // the 8th column: whole, and short of the dialog's edge art (the content pad, 70 * DIALOG, inside the box)
        val col8 = t.maxOf { it.first.right }
        assertTrue("column 8 ends inside the clip ($col8 <= ${clip.right})", col8 <= clip.right)
        assertTrue("the box keeps the grid's own margin to the right", clip.right - col8 >= InteractView.PICK_IN - 0.5f)
        // the reagent bag's items: tiles whose touch hands the add-on its own bag number
        val reagent = t.filter { it.second.contains("mailattach 5 ") }
        assertEquals("both reagent-bag items listed", 2, reagent.size)
        assertTrue(reagent.all { it.second.startsWith("act:mailattach 5 ") })
    }

    @Test fun aNarrowWindowDropsAColumnNotCropsOne() {
        // pickerCols: eight on the Thor's 1240, fewer (never under four) where the width is not there
        val (per1240, w1240) = InteractView.pickerCols(1240f)
        assertEquals(8, per1240)
        assertTrue("the Thor's box fits its window", w1240 <= 1240f - 40f)
        val (per960, w960) = InteractView.pickerCols(960f)
        assertTrue("960: fewer than eight ($per960)", per960 in 4 until 8)
        assertTrue("960: the box fits", w960 <= 960f - 40f)
        assertEquals(4, InteractView.pickerCols(300f).first)
        // drawn at 960: every tile whole inside the clip
        val v = rig(960)
        draw(v, 960, "960")
        val clip: RectF = field(v, "viewB")
        val t = tiles(v)
        assertEquals(10, t.size)
        assertEquals(per960, t.map { it.first.left }.distinct().size)
        for ((r, what) in t) assertTrue("960: tile $what whole inside $clip: $r", r.left >= clip.left && r.right <= clip.right)
    }
}
