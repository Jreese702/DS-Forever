package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * fix/trade-currency (the player: "Unable to spend undermine reals in booty bay"), off-device: the merchant window draws an extended-cost
 * item's costs (Interact i194 `costs`: icon + amount, beside any money part, red when short), its Buy button is armed when every cost is
 * covered and says which one is short otherwise (no more "This costs more than money: buy it on the top screen"). Saves PNGs only when
 * VENDOR_SHOTS_DIR is set; VENDOR_ART_ROOT = an art root laid out like the app's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VendorCostsShotsTest {
    private val out: File? = System.getenv("VENDOR_SHOTS_DIR")?.let { File(it) }

    private fun artRoot() {
        val root = System.getenv("VENDOR_ART_ROOT") ?: return
        val f = ArtHarvest::class.java.getDeclaredField("rootDir")
        f.isAccessible = true
        f.set(null, File(root))
    }

    private fun gameNow(): Long {
        val c = java.util.Calendar.getInstance()
        val before = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val doy = before[c.get(java.util.Calendar.MONTH)] + c.get(java.util.Calendar.DAY_OF_MONTH)
        return ((doy * 24L + c.get(java.util.Calendar.HOUR_OF_DAY)) * 60L + c.get(java.util.Calendar.MINUTE)) * 60_000L +
            c.get(java.util.Calendar.SECOND) * 1000L + c.get(java.util.Calendar.MILLISECOND)
    }

    private fun cost(n: Long, name: String, have: Long, icon: Int = 4_696_064) =
        JSONObject().put("n", n).put("name", name).put("icon", icon).put("cur", 3149).put("have", have)

    private fun merchant(sel: String, reals: Long): JSONObject {
        val items = JSONArray()
        items.put(JSONObject().put("i", 1).put("id", 7001).put("name", "Ice Cold Milk").put("icon", 132815).put("price", 62L).put("stack", 5)
            .put("avail", -1).put("buyable", true).put("usable", true).put("max", 20).put("q", 1).put("slot", 0))
        items.put(JSONObject().put("i", 2).put("id", 7002).put("name", "Gallywix's Goblin Glider").put("icon", 133000).put("price", 0L)
            .put("stack", 1).put("avail", -1).put("buyable", true).put("usable", true).put("max", 1).put("q", 3).put("slot", 1).put("ext", true)
            .put("costs", JSONArray().put(cost(250, "Undermine Real", reals))))
        items.put(JSONObject().put("i", 3).put("id", 7003).put("name", "Bilgewater Bauble").put("icon", 133001).put("price", 25_000L)
            .put("stack", 1).put("avail", -1).put("buyable", true).put("usable", true).put("max", 1).put("q", 2).put("slot", 2).put("ext", true)
            .put("costs", JSONArray().put(cost(10, "Undermine Real", reals)).put(JSONObject().put("n", 2).put("name", "Gold Token")
                .put("icon", 133784).put("id", 8888).put("have", 5))))
        val m = JSONObject().put("npc", JSONObject().put("name", "Smaks Topskimmer")).put("items", items).put("sell", JSONArray())
            .put("buyback", JSONArray()).put("money", 1_234_567L).put("qtyMax", 20)
        val d = JSONObject().put("type", "interact").put("iv", "i194").put("merchant", m).put("mode", true).put("_gt", gameNow())
        d.put("nav", JSONObject().put("on", true).put("n", 1).put("tab", "buy").put("cur", sel).put("sel", sel))
        return d
    }

    private fun view(d: JSONObject): InteractView {
        val v = InteractView(RuntimeEnvironment.getApplication())
        v.dryRun = true
        v.update(d, true)
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1080)
        return v
    }

    private fun draw(name: String, v: InteractView) {
        val bm = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        c.drawColor(Theme.ink)
        v.draw(c)
        val dir = out ?: return
        dir.mkdirs()
        File(dir, name).outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun field(v: InteractView, name: String): Any? {
        val f = InteractView::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(v)
    }

    @Test fun enoughRealsArmsBuy() {
        artRoot()
        val v = view(merchant("buy 2 7002", reals = 400))
        draw("vendor_costs_1_enough.png", v)
        assertNull(field(v, "goWhy"))
        val e = field(v, "goCmd")!!
        assertEquals("buy 2 7002", e.javaClass.getDeclaredField("cmd").apply { isAccessible = true }.get(e))
    }

    @Test fun shortSaysWhich() {
        artRoot()
        val v = view(merchant("buy 2 7002", reals = 100))
        draw("vendor_costs_2_short.png", v)
        assertEquals("You need more Undermine Real", field(v, "goWhy"))
        assertNull(field(v, "goCmd"))
    }

    @Test fun moneyAndTwoCosts() {
        artRoot()
        val v = view(merchant("buy 3 7003", reals = 400))
        draw("vendor_costs_3_money_and_two_costs.png", v)
        assertNull(field(v, "goWhy"))
    }
}
