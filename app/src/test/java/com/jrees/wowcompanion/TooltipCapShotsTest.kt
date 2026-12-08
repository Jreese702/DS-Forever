package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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
 * feat/tooltip-scroll OFF-DEVICE (the user, 2026-12-08: "I think that there should be a limit on Item tooltip size, where the right stick
 * needs to take over to scroll the whole thing"): a long set piece's tooltip (its stats, three Equip lines, the nine set pieces and four
 * set bonuses) in the Bags room (1240 x 1007) and at a vendor (Interact's merchant window, 1240 x 1080): cut at the cap (TipCap.MAX_H)
 * with the faded edge, the right stick's glyph and the thumb; then the right stick held down (the launcher's feed, PadHub.feedVector:
 * no root here) until it reaches the end. Saves PNGs only when TIPCAP_SHOTS_DIR is set; TIPCAP_ART_ROOT = an art root laid out like
 * the app's (ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TooltipCapShotsTest {
    private val out: File? = System.getenv("TIPCAP_SHOTS_DIR")?.let { File(it) }
    private var rootWas = true

    @Before fun setUp() {
        System.getenv("TIPCAP_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir")
            f.isAccessible = true
            f.set(null, File(root))
        }
        Tr.init(RuntimeEnvironment.getApplication())
        clearHold()                                    // TipHold is the process's: no earlier test's reader counts here
        rootWas = RootPolicy.allowed
        RootPolicy.allowed = false                     // no su here: the stick comes through PadHub's feed, as inside the launcher
    }

    @After fun tearDown() {
        feed(1, 0f, 0f)
        RootPolicy.allowed = rootWas
    }

    private fun clearHold() {
        val f = TipHold::class.java.getDeclaredField("owners")
        f.isAccessible = true
        (f.get(TipHold) as MutableSet<*>).clear()
    }

    /** the launcher's stick feed (PadHub.feedVector; internal to the app's sources, so by reflection here) */
    private fun feed(stick: Int, x: Float, y: Float) {
        val c = Class.forName("com.jrees.wowcompanion.PadHub")
        val o = c.getField("INSTANCE").get(null)
        c.getMethod("feedVector", Int::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType).invoke(o, stick, x, y)
    }

    private fun l(t: String, c: String = "ffffff", r: String? = null) = JSONObject().put("t", t).put("c", c).also { o -> if (r != null) o.put("r", r) }

    /** a long set piece's tooltip lines, the game's (name first) */
    private fun setLines(): JSONArray {
        val a = JSONArray()
        listOf(l("Dreadnaught Breastplate", "a335ee"), l("Binds when picked up"), l("Chest", r = "Plate"), l("1027 Armor"),
            l("+23 Strength"), l("+45 Stamina"), l("Durability 165 / 165"), l("Classes: Warrior"), l("Requires Level 60"),
            l("Equip: Increases your chance to parry an attack by 1%.", "00ff00"),
            l("Equip: Increases the block value of your shield by 39.", "00ff00"),
            l("Equip: Improves your chance to hit by 1%.", "00ff00"), l(" "),
            l("Dreadnaught's Battlegear (1/9)", "ffd100"),
            l("  Dreadnaught Breastplate", "ffffa0"), l("  Dreadnaught Legplates", "808080"), l("  Dreadnaught Helmet", "808080"),
            l("  Dreadnaught Pauldrons", "808080"), l("  Dreadnaught Sabatons", "808080"), l("  Dreadnaught Gauntlets", "808080"),
            l("  Dreadnaught Waistguard", "808080"), l("  Dreadnaught Bracers", "808080"), l("  Ring of the Dreadnaught", "808080"),
            l(" "),
            l("(2) Set: Increases the damage done by your Revenge ability by 15%.", "808080"),
            l("(4) Set: When your health drops below 20%, for the next 5 seconds healing effects on you are increased by 50%.", "808080"),
            l("(6) Set: Your Shield Block ability grants you an additional 10 block value.", "808080"),
            l("(8) Set: Your normal attacks have a chance to block an additional 20% of incoming damage.", "808080"),
            l("Sell Price:", "ffffff").put("m", 52345L)).forEach { a.put(it) }
        return a
    }

    // ---- passes: draw, then let the quarter second, the fade and the icons' decode pass

    private fun passes(v: View, w: Int, h: Int, n: Int, b: Bitmap) {
        for (pass in 0 until n) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            val c = Canvas(b)
            c.drawColor(Theme.ink)
            v.draw(c)
            ShadowSystemClock.advanceBy(Duration.ofMillis(400))
            ShadowLooper.idleMainLooper()
            if (pass < 3) Thread.sleep(120)                // icons decode off the UI thread
            ShadowLooper.idleMainLooper()
        }
    }

    private fun save(name: String, b: Bitmap) {
        val dir = out ?: return
        dir.mkdirs()
        File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- the Bags room

    private fun bagsDoc(): JSONObject {
        val item = JSONObject().put("bag", 0).put("slot", 5).put("id", 16963).put("icon", 132738).put("count", 1).put("quality", 4)
            .put("name", "Dreadnaught Breastplate").put("equip", "INVTYPE_CHEST").put("stats", JSONArray())
        val items = JSONArray().put(JSONObject().put("bag", 0).put("slot", 1).put("id", 6948).put("icon", 134414).put("count", 1)
            .put("quality", 1).put("name", "Hearthstone").put("equip", "").put("stats", JSONArray())).put(item)
        for (s in 6..14) items.put(JSONObject().put("bag", 0).put("slot", s).put("id", 2589).put("icon", 132889).put("count", s)
            .put("quality", 1).put("name", "Linen Cloth").put("equip", "").put("stats", JSONArray()))
        val tip = JSONObject().put("key", "bag 0 5 16963").put("lines", setLines())
        val ctl = JSONObject().put("on", true).put("mode", "grid").put("seq", 1).put("sid", 1)
            .put("cur", JSONObject().put("bag", 0).put("slot", 5)).put("tip", tip)
        return JSONObject().put("free", 4).put("total", 16).put("money", 102345)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16)))
            .put("items", items).put("ctl", ctl)
            .put("pad", JSONObject().put("rows", JSONObject().put("bmvq", 27).put("bag0", 30)))
    }

    @Test fun bags() {
        val v = BagsView(RuntimeEnvironment.getApplication())
        val d = bagsDoc()
        v.update(JSONObject(d.toString()).put("ctl", JSONObject().put("on", false)), true)
        v.update(d, true)
        val b = Bitmap.createBitmap(1240, 1007, Bitmap.Config.ARGB_8888)
        passes(v, 1240, 1007, 4, b)
        save("bags_1_long_tooltip_capped.png", b)
        assertTrue("a cut tooltip in a room: the camera held (TipHold -> Book b107's code 39)", TipHold.wanted)
        assertEquals(listOf(PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 38, PadMapModel.ROW_PADTAB to 0,
            PadMapModel.ROW_PADTAB to 39, PadMapModel.ROW_PADTAB to 1), PadMapModel.tipHoldCells(true))
        feed(1, 0f, 1f)                       // the right stick held down, all the way
        passes(v, 1240, 1007, 30, b)
        feed(1, 0f, 0f)
        passes(v, 1240, 1007, 1, b)
        save("bags_2_long_tooltip_scrolled_to_end.png", b)
        // the cursor on the Hearthstone (a short tooltip, whole): the camera is the game's again
        val d2 = bagsDoc()
        d2.getJSONObject("ctl").put("seq", 2).put("cur", JSONObject().put("bag", 0).put("slot", 1))
            .put("tip", JSONObject().put("key", "bag 0 1 6948").put("lines", JSONArray().put(l("Hearthstone")).put(l("Soulbound"))
                .put(l("Use: Returns you to your home.", "00ff00"))))
        v.update(d2, true)
        passes(v, 1240, 1007, 3, b)
        save("bags_3_short_tooltip_camera_free.png", b)
        assertFalse("a tooltip that fits: the camera is not held", TipHold.wanted)
    }

    // ---- a vendor (Interact's merchant window, the shared TipStack)

    private fun gameNow(): Long {
        val c = java.util.Calendar.getInstance()
        val before = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val doy = before[c.get(java.util.Calendar.MONTH)] + c.get(java.util.Calendar.DAY_OF_MONTH)
        return ((doy * 24L + c.get(java.util.Calendar.HOUR_OF_DAY)) * 60L + c.get(java.util.Calendar.MINUTE)) * 60_000L +
            c.get(java.util.Calendar.SECOND) * 1000L + c.get(java.util.Calendar.MILLISECOND)
    }

    private fun vendorDoc(cur: String, lines: JSONArray): JSONObject {
        val items = JSONArray()
        val goods = listOf("Dreadnaught Breastplate" to 132738, "Refreshing Spring Water" to 132794, "Ice Cold Milk" to 132815,
            "Rough Arrow" to 132382, "Light Shot" to 132384, "Small Quiver" to 134407, "Tough Jerky" to 133972,
            "Freshly Baked Bread" to 133964, "Coarse Thread" to 132891, "Heavy Shot" to 132384)
        for ((k, g) in goods.withIndex()) items.put(JSONObject().put("i", k + 1).put("id", 159 + k).put("name", g.first).put("icon", g.second)
            .put("price", 25L + k * 10).put("stack", 5).put("avail", -1).put("buyable", true).put("usable", true).put("max", 20)
            .put("q", if (k == 0) 4 else 1).put("slot", k))
        val m = JSONObject().put("npc", JSONObject().put("name", "Quartermaster")).put("items", items).put("sell", JSONArray())
            .put("buyback", JSONArray()).put("money", 123456L).put("qtyMax", 20).put("act", JSONObject().put("back", 3))
        val tip = JSONObject().put("key", cur).put("lines", lines)
        return JSONObject().put("type", "interact").put("iv", "i160").put("merchant", m).put("mode", true).put("_gt", gameNow())
            .put("nav", JSONObject().put("on", true).put("n", 1).put("tab", "buy").put("cur", cur)).put("tip", tip)
    }

    @Test fun vendor() {
        val v = InteractView(RuntimeEnvironment.getApplication())
        v.dryRun = true
        v.update(vendorDoc("buy 1 159", setLines()), true)
        val b = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        passes(v, 1240, 1080, 4, b)
        save("vendor_1_long_tooltip_capped.png", b)
        val ts = tipStackOf(v)
        assertTrue("the set piece is taller than the cap: it scrolls", ts.scroll.max > 0f)
        assertEquals(0f, ts.scroll.px, 0f)
        feed(1, 0f, 1f)
        passes(v, 1240, 1080, 20, b)
        feed(1, 0f, 0f)
        v.update(vendorDoc("buy 1 159", setLines()), true)      // the add-on's next document (the same item: the scroll stays)
        passes(v, 1240, 1080, 1, b)
        assertEquals("the stick reached the end", ts.scroll.max, ts.scroll.px, 0.5f)
        assertFalse("an NPC window: its add-on keeps the stick itself, the app asks nothing", TipHold.wanted)
        save("vendor_2_long_tooltip_scrolled_to_end.png", b)
        // the next item: back at the top; a short tooltip fits whole (no cut, nothing to scroll)
        v.update(vendorDoc("buy 2 160", JSONArray().put(l("Refreshing Spring Water")).put(l("Use: Restores 151 mana over 18 sec.", "00ff00"))
            .put(l("Requires Level 5"))), true)
        passes(v, 1240, 1080, 3, b)
        assertEquals(0f, ts.scroll.max, 0f)
        assertEquals(0f, ts.scroll.px, 0f)
        save("vendor_3_short_tooltip_whole.png", b)
    }

    // ---- Trade (the user's pick: "Stick scrolls tooltip when long")

    private fun tradeDoc(cur: String, lines: JSONArray, bs: Int): JSONObject {
        fun slot(i: Int) = JSONObject().put("i", i).put("slot", 10 + i)
        val mine = JSONArray(); val theirs = JSONArray()
        for (i in 1..7) { mine.put(slot(i)); theirs.put(JSONObject().put("i", i).put("slot", -1)) }
        val bags = JSONArray()
        val names = listOf("Dreadnaught Breastplate" to 132738, "Light Leather" to 134252, "Minor Healing Potion" to 134830,
            "Hearthstone" to 134414, "Rough Stone" to 135232, "Copper Ore" to 134566, "Silver Ore" to 134579, "Tigerseye" to 134120)
        for (k in 0 until 60) bags.put(JSONObject().put("bag", k / 16).put("s", k % 16 + 1).put("id", 1000 + k)
            .put("icon", names[k % names.size].second).put("n", 1).put("q", if (k == 0) 4 else 1).put("name", names[k % names.size].first)
            .put("slot", 60 + k))
        val act = JSONObject().put("edit", 1).put("set", 2).put("off", 3)
        val td = JSONObject().put("who", "Trader").put("lvl", 60).put("cls", "WARRIOR").put("slots", 7).put("cols", 5)
            .put("mine", mine).put("theirs", theirs).put("money", 0).put("tmoney", 0).put("purse", 102345).put("bags", bags)
            .put("act", act).put("cells", JSONObject().put("accept", 31).put("cancel", 32))
        return JSONObject().put("type", "interact").put("iv", "i190").put("trade", td).put("mode", true).put("_gt", gameNow())
            .put("nav", JSONObject().put("on", true).put("n", bs + 1).put("cur", cur).put("bs", bs))
            .put("tip", JSONObject().put("key", cur).put("lines", lines))
    }

    private fun scrollB(v: InteractView): Float {
        val f = InteractView::class.java.getDeclaredField("scrollB")
        f.isAccessible = true
        return f.getFloat(v)
    }

    @Test fun trade() {
        val v = InteractView(RuntimeEnvironment.getApplication())
        v.dryRun = true
        val long = "tradein 0 1 1000"
        v.update(tradeDoc(long, setLines(), 0), true)
        val b = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        passes(v, 1240, 1080, 4, b)
        save("trade_1_long_tooltip_capped.png", b)
        val ts = tipStackOf(v)
        assertTrue("the set piece is cut at the cap in Trade too", ts.scroll.max > 0f)
        val grid0 = scrollB(v)
        // the right stick pushed down: the add-on counts its bag steps (nav.bs) as before, but while the tooltip is cut the bags stay
        v.update(tradeDoc(long, setLines(), 2), true)
        feed(1, 0f, 1f)
        passes(v, 1240, 1080, 20, b)
        feed(1, 0f, 0f)
        v.update(tradeDoc(long, setLines(), 2), true)
        passes(v, 1240, 1080, 1, b)
        assertEquals("a cut tooltip: the stick's bag steps are dropped, the grid stays", grid0, scrollB(v), 0f)
        assertEquals("... and the stick scrolled the tooltip to its end", ts.scroll.max, ts.scroll.px, 0.5f)
        assertFalse("Trade's own add-on holds the stick: the app asks nothing", TipHold.wanted)
        save("trade_2_long_tooltip_scrolled_to_end.png", b)
        // a short tooltip (it fits): the stick's steps scroll the bags again, as before
        val short = "tradein 0 2 1001"
        val few = JSONArray().put(l("Light Leather")).put(l("Max Stack: 20"))
        v.update(tradeDoc(short, few, 2), true)
        passes(v, 1240, 1080, 2, b)
        v.update(tradeDoc(short, few, 4), true)
        passes(v, 1240, 1080, 2, b)
        assertEquals(0f, ts.scroll.max, 0f)
        assertTrue("a tooltip that fits: the stick's steps scroll the bag grid (${scrollB(v)})", scrollB(v) > grid0)
        save("trade_3_short_tooltip_stick_scrolls_bags.png", b)
    }

    private fun tipStackOf(v: InteractView): TipStack {
        val f = InteractView::class.java.getDeclaredField("tipStack\$delegate")
        f.isAccessible = true
        return (f.get(v) as Lazy<*>).value as TipStack
    }
}
