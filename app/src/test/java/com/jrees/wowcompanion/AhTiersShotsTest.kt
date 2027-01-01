package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 * Interact i211 OFF-DEVICE (issue 772): a commodity's price tiers at the auction house, scrolled by a finger, what the quantity takes in one
 * gold box; and a page whose commands have no cell of their own (right after the mailbox). PNGs only when AH_SHOTS_DIR is set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AhTiersShotsTest {
    private val out: File? = System.getenv("AH_SHOTS_DIR")?.let { File(it) }

    private fun gameNow(): Long {
        val c = java.util.Calendar.getInstance()
        val before = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val doy = before[c.get(java.util.Calendar.MONTH)] + c.get(java.util.Calendar.DAY_OF_MONTH)
        return ((doy * 24L + c.get(java.util.Calendar.HOUR_OF_DAY)) * 60L + c.get(java.util.Calendar.MINUTE)) * 60_000L +
            c.get(java.util.Calendar.SECOND) * 1000L + c.get(java.util.Calendar.MILLISECOND)
    }

    private fun act(numbers: Boolean) = JSONObject().put("doCell", 7).put("rowCell", 8).put("list", 10)
        .put("browse", 3).put("owned", 4).put("sell", 9).put("fav", 12).put("favs", if (numbers) 125 else 1)
        .put("back", if (numbers) 104 else 5).put("buy", if (numbers) 105 else 6).put("less", if (numbers) 106 else 11)
        .put("more", if (numbers) 107 else 13).put("search", if (numbers) 109 else 14).put("reset", 108).put("edit_text", 110)
        .put("filters_on", 111).put("filters_off", 112)

    private fun page(au: JSONObject, cur: String?): JSONObject {
        au.put("tab", "browse").put("money", 6_167_086L).put("cats", JSONArray()).put("search", JSONObject().put("text", "meat"))
        val nav = JSONObject().put("on", cur != null).put("n", 1).apply { if (cur != null) put("cur", cur) }
        return JSONObject().put("type", "interact").put("iv", "i212").put("auction", au).put("mode", true)
            .put("_gt", gameNow()).put("nav", nav).put("pad", JSONObject())
    }

    private fun tiers(qty: Int, numbers: Boolean = false): JSONObject {
        val rows = JSONArray()
        val counts = listOf(22, 15, 4, 59, 192, 33, 54, 82, 12, 7, 90, 1910)
        for ((k, n) in counts.withIndex()) rows.put(JSONObject().put("i", k + 1).put("price", 314L + k * 3).put("count", n).apply { if (k == 2) put("mine", true) })
        val item = JSONObject().put("id", 12037).put("name", "Mystery Meat").put("icon", 1).put("q", 1).put("commodity", true).put("tier", 1).put("rows", rows)
        return page(JSONObject().put("act", act(numbers)).put("item", item).put("qty", qty), "ahbuy")
    }

    private fun drawn(d: JSONObject, name: String, v: InteractView = InteractView(RuntimeEnvironment.getApplication())): InteractView {
        v.dryRun = true
        v.update(d, true)
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1080)
        val bm = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        c.drawColor(Theme.ink)
        v.draw(c)
        out?.let { dir -> dir.mkdirs(); File(dir, name).outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return v
    }

    @Suppress("UNCHECKED_CAST")
    private fun hits(v: InteractView): List<Pair<RectF, String>> =
        InteractView::class.java.getDeclaredField("hits").apply { isAccessible = true }.get(v) as List<Pair<RectF, String>>
    private fun field(v: InteractView, f: String): Any? = InteractView::class.java.getDeclaredField(f).apply { isAccessible = true }.get(v)
    private fun goCmd(v: InteractView): String? = field(v, "goCmd")?.let { e -> e.javaClass.getDeclaredField("cmd").apply { isAccessible = true }.get(e) as String }
    private fun tapOn(v: InteractView, hit: String) {
        val r = hits(v).last { it.second == hit }.first
        InteractView::class.java.getDeclaredMethod("tap", Float::class.java, Float::class.java).apply { isAccessible = true }.invoke(v, r.centerX(), r.centerY())
    }

    private fun scroll(v: InteractView) = field(v, "scrollA") as Float

    @Test fun theTiersScrollAndShowWhatIsTaken() {
        val v = drawn(tiers(1), "ah_tiers_one.png")
        assertEquals(0f, scroll(v), 0f)
        assertTrue("the list is longer than its page", (field(v, "contentA") as Float) > (field(v, "viewA") as RectF).height())
        assertNull("the last tier is out of sight", hits(v).firstOrNull { it.second.startsWith("tier:12|") })
        drawn(tiers(120), "ah_tiers_some.png", v)
        drawn(tiers(1000), "ah_tiers_many.png", v)
        assertTrue("a big quantity brings its last tier into view", scroll(v) > 0f)
        assertNotNull(hits(v).firstOrNull { it.second.startsWith("tier:12|") })
        val view = field(v, "viewA") as RectF
        assertTrue("no row can be pressed outside the list", hits(v).filter { it.second.startsWith("tier:") }.all { it.first.top >= view.top && it.first.bottom <= view.bottom })
    }

    @Test fun everyButtonAnswersWithoutACellOfItsOwn() {
        val v = drawn(tiers(5, numbers = true), "ah_tiers_numbers.png")
        assertEquals("ahbuy", goCmd(v))
        assertTrue(hits(v).none { it.second.startsWith("why:The game gave this") })
        assertNotNull(hits(v).firstOrNull { it.second == "act:ahsearch|109" })
        val results = JSONArray()
        for (i in 1..3) results.put(JSONObject().put("i", i).put("id", 500 + i).put("name", "Meat $i").put("price", 100L * i).put("count", 9))
        val r = drawn(page(JSONObject().put("act", act(true)).put("results", results).put("qty", 1), "ahres 1"), "ah_results_numbers.png")
        tapOn(r, "do:ahres 2")
        assertEquals("a result goes out on the shared row cell", "Preview: ahpick", field(r, "noteText"))
    }
}
