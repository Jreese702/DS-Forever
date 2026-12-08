package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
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
 * feat/text-input OFF-DEVICE, drawn (Robolectric's native graphics, 1240 x 1080): the auction house's Buy tab with the search bar, and its
 * search box open on the keyboard. With TEXT_SHOTS_DIR set the pages are saved as ah_<case>.png; TEXT_ART_ROOT = an art root laid out like
 * the app's. The checks run always.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TextInputShotsTest {
    private val out: File? = System.getenv("TEXT_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private fun art() {
        System.getenv("TEXT_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
            UiKit.root = UiKit.root }                // the kit's pictures read again from that root (another test may have drawn without it)
        Settings.init(app)
        VoiceUi.micForTest(true)
        Voice.inFight = { false }
        Tr.init(app)
    }

    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun settle(ms: Long = 300) { for (i in 0 until (ms / 16).toInt()) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }

    private fun shot(name: String, v: View) {
        val d = out ?: return
        d.mkdirs()
        val bm = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        val strip = Strip(app) { }.apply { this.active = Room.HOME }
        for (pass in 0..1) {
            val c = Canvas(bm); c.drawColor(Theme.ink)
            v.draw(c)
            lay(strip, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); strip.draw(c); c.restore()
            if (pass == 0) { ShadowLooper.idleMainLooper(); Thread.sleep(120); ShadowLooper.idleMainLooper() }
        }
        File(d, "$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(o: Any, name: String): T = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o) as T

    private fun gameNow(): Long = InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }.invoke(InteractView(app)) as Long

    private fun ahDoc(cur: String?, kbd: JSONObject? = null, text: String = ""): JSONObject {
        val act = JSONObject().put("browse", 3).put("owned", 4).put("back", 5).put("buy", 6).put("less", 7).put("more", 8).put("sell", 9)
            .put("list", 10).put("reset", 11).put("search", 12).put("edit_text", 13).put("filters_on", 14).put("filters_off", 15).put("favs", 16)
        val results = JSONArray()
        val names = listOf("Copper Ore", "Copper Bar", "Copper Shortsword", "Runed Copper Belt", "Copper Chain Vest", "Copper Bracers")
        for ((k, n) in names.withIndex()) results.put(JSONObject().put("i", k + 1).put("id", 2770 + k).put("name", n).put("price", 85L * (k + 1))
            .put("count", 20 - k).put("q", if (k >= 2) 2 else 1).put("slot", k))
        val cats = JSONArray()
        for ((k, n) in listOf("Weapons", "Armor", "Containers", "Consumables", "Trade Goods", "Recipes", "Gems").withIndex())
            cats.put(JSONObject().put("i", "${k + 1}").put("name", n).put("lv", 0).put("slot", 20 + k))
        val au = JSONObject().put("tab", "browse").put("money", 5_000_000L).put("act", act).put("results", results).put("cats", cats).put("qty", 1)
            .put("search", JSONObject().put("text", text).put("min", "").put("max", "").put("groups", JSONArray()))
        val nav = JSONObject().put("on", cur != null).put("n", 1).apply { if (cur != null) put("cur", cur) }
        val d = JSONObject().put("type", "interact").put("iv", "i182").put("auction", au).put("mode", true)
            .put("_gt", gameNow()).put("nav", nav).put("pad", JSONObject())
        if (kbd != null) d.put("kbd", kbd)
        return d
    }

    /** an item's listings open (Runed Copper Belt), the listings [ids] (auction IDs; row i = the game's place), the last buy's answer */
    private fun ahItemDoc(cur: String?, ids: List<Int>, buyMsg: JSONObject? = null): JSONObject {
        val d = ahDoc(cur)
        val au = d.getJSONObject("auction")
        val rows = JSONArray()
        for ((k, id) in ids.withIndex()) rows.put(JSONObject().put("i", k + 1).put("auction", id).put("price", 25_000L + 1_000L * k).put("bid", 0)
            .put("count", 1).put("left", 2).put("slot", 40 + k))
        au.put("item", JSONObject().put("id", 2773).put("name", "Runed Copper Belt").put("q", 2).put("commodity", false).put("rows", rows))
        if (buyMsg != null) au.put("buyMsg", buyMsg)
        return d
    }

    private fun rig(): Triple<FrameLayout, InteractView, ChatKeyboard> {
        art()
        val holder = FrameLayout(app)
        val v = InteractView(app).apply { dryRun = true }
        val kb = ChatKeyboard(app, swap = false, voice = true).apply { visibility = View.GONE; accents = true }
        v.keyboard = kb
        holder.addView(v, FrameLayout.LayoutParams(W, H))
        holder.addView(kb, FrameLayout.LayoutParams(W, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        return Triple(holder, v, kb)
    }

    private fun page(v: InteractView, kb: ChatKeyboard) = object : View(app) {
        override fun draw(c: Canvas) {
            v.visibility = View.VISIBLE
            v.draw(c)
            if (kb.visibility == View.VISIBLE) {
                c.save(); c.translate(0f, kb.top.toFloat()); c.clipRect(0f, 0f, kb.width.toFloat(), kb.height.toFloat()); kb.draw(c); c.restore()
            }
        }
    }

    private fun refresh(holder: FrameLayout, v: InteractView) { v.visibility = View.VISIBLE; lay(holder, W, H); settle(); lay(holder, W, H) }

    @Suppress("UNCHECKED_CAST")
    private fun hits(v: InteractView): List<Pair<android.graphics.RectF, String>> = field(v, "hits")

    /** i183 (the user: "we whould move the search bar in the AH to be above the reset"): the box stands straight over Reset */
    @Test fun ahSearchBoxIsAboveReset() {
        val (holder, v, _) = rig()
        v.update(ahDoc("ahreset"), true)
        refresh(holder, v)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        val box = hits(v).last { it.second == "act:ahedit text|13" }.first
        val reset = hits(v).last { it.second == "act:ahreset|11" }.first
        val search = hits(v).last { it.second == "act:ahsearch|12" }.first
        assertTrue("the box is over Reset: $box / $reset", box.bottom <= reset.top && box.left <= reset.centerX() && box.right > reset.right)
        assertTrue("Search on the same row as the box", search.centerY() == box.centerY() || kotlin.math.abs(search.centerY() - box.centerY()) < 4f)
        val firstRes = hits(v).first { it.second == "do:ahres 1" }.first
        assertTrue("the results start under the bar", firstRes.top > box.bottom)
    }

    /** the Buy tab: the search bar and Reset, the cursor on Reset; then the search box open again on its last words */
    @Test fun ahSearchBarShots() {
        val (holder, v, kb) = rig()
        val pg = page(v, kb)
        v.update(ahDoc("ahreset", text = "copper"), true)
        refresh(holder, v)
        shot("ah_1_search_bar", pg)
        v.update(ahDoc("ahedit text", JSONObject().put("name", "ahtext").put("text", "copper").put("max", 63).put("off", 30), text = "copper"), true)
        refresh(holder, v)
        assertEquals(View.VISIBLE, kb.visibility)
        // the user: "when reopening the search bar, it should highlight the previously searched stuff to erase it"
        assertTrue("the last words selected", kb.caret.hasSel && kb.caret.start == 0 && kb.caret.end == 6)
        shot("ah_2_search_reopened", pg)
    }

    /** the search box typing "cop": the strip offers the item names the auction house showed; a finger in the words moves the caret */
    @Test fun ahStripAndCaretShots() {
        Settings.init(app)
        Settings.typingSuggestions = true
        TypingWords.probe = { TypingWords.Verdict(false, emptyList()) }
        try {
            val (holder, v, kb) = rig()
            val pg = page(v, kb)
            v.update(ahDoc("ahedit text", JSONObject().put("name", "ahtext").put("text", "cop").put("max", 63).put("off", 30), text = "cop"), true)
            refresh(holder, v)
            kb.placeCaret(3)
            val strip = kb.strip().map { it.text }
            assertEquals(listOf("Copper Ore", "Copper Bar", "Copper Bracers"), strip)
            shot("ah_3_strip", pg)
            // a finger between "co" and "p" in the box
            v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
            val box = hits(v).last { it.second == "act:ahedit text|13" }.first
            val p = UiKit.bodyPaint(26f, android.graphics.Color.WHITE)
            var placed = -1
            for (x in (box.left + 4f).toInt() until (box.left + 140f).toInt() step 2) {
                val now = android.os.SystemClock.uptimeMillis()
                val d = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x.toFloat(), box.centerY(), 0)
                assertTrue("a finger on the box is the keyboard's", v.onTouchEvent(d))
                val u = android.view.MotionEvent.obtain(now, now + 40, android.view.MotionEvent.ACTION_UP, x.toFloat(), box.centerY(), 0)
                v.onTouchEvent(u)
                if (kb.caret.at == 2) { placed = x; break }
            }
            assertTrue("a finger placed the caret after \"co\" (${p.textSize})", placed > 0)
            assertTrue("the caret mid-word: no strip", kb.strip().isEmpty())
            shot("ah_4_caret_placed", pg)
            kb.press("PAD1")
            assertEquals("the key went in at the caret", 4, (field<String>(v, "kbText")).length)
            assertTrue(field<String>(v, "kbText").startsWith("co") && field<String>(v, "kbText").endsWith("p"))
        } finally { TypingWords.probe = null }
    }

    /**
     * i184 (the user: "when buying something on the AH sometimes I think someone else buys the same thing so it just kinda sits there"):
     * before, the listing someone else bought stayed under the cursor with no word; now the add-on drops it, says "Already sold" and the
     * cursor keeps its place (the next listing). The documents are the add-on's (t_ahbuygone.lua checks the add-on side).
     */
    @Test fun ahBuyGoneShots() {
        val (holder, v, kb) = rig()
        val pg = page(v, kb)
        val ids = (9001..9006).toList()
        v.update(ahItemDoc("ahrow 3", ids), true)
        refresh(holder, v)
        shot("ah_5_buy_gone_before", pg)
        v.update(ahItemDoc("ahrow 3", ids.filter { it != 9003 }, JSONObject().put("ok", false).put("words", "Already sold")), true)
        refresh(holder, v)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        assertTrue("the strip says Already sold", visibleWords(v).contains("Already sold"))
        shot("ah_6_buy_gone_after", pg)
    }

    /**
     * i186 (fix/ah-cursor-after-buy, the user 2026-12-08: "After buying something on the AH the cursor is defaulting to the favorites bar
     * on the left. That shits mega annoying. If it needs to refresh please just hold the cursor until an item repopulated."): the add-on
     * now holds the cursor on its row while the listings are asked again (t_ahcurhold.lua checks that side: the document's cursor stays
     * "ahrow 13" while the list is empty). Drawn here: the list scrolled to row 13, bought, empty a moment (no highlight anywhere, the
     * Favorites button NOT focused, the scroll kept), then the listings back one shorter with the cursor's row in view.
     */
    @Test fun ahCursorHeldAfterBuyShots() {
        val (holder, v, kb) = rig()
        val pg = page(v, kb)
        fun doc(cur: String, ids: List<Int>, msg: JSONObject? = null) = ahItemDoc(cur, ids, msg).apply {
            getJSONObject("auction").put("fav", true).put("hasFav", true) }       // browsing the Favorites list, as the user was
        val ids = (9001..9016).toList()
        v.update(doc("ahrow 13", ids), true)
        refresh(holder, v)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        val scroll0: Float = field(v, "scrollA")
        assertTrue("row 13 scrolled into view", scroll0 > 0f)
        shot("ah_9_hold_before_buy", pg)
        // bought: the game's list empty while it is asked again; the add-on's cursor held on row 13
        v.update(doc("ahrow 13", emptyList(), JSONObject().put("ok", true).put("words", "Bought")), true)
        refresh(holder, v)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        assertEquals("the cursor is not on Favorites", "ahrow 13", field<String?>(v, "cur"))
        assertEquals("the scroll is kept while the list is empty", scroll0, field<Float>(v, "scrollA"), 0.01f)
        shot("ah_10_hold_list_empty", pg)
        // the listings back, the bought one gone: row 13 is the next listing, in view
        v.update(doc("ahrow 13", ids.filter { it != 9013 }, JSONObject().put("ok", true).put("words", "Bought")), true)
        refresh(holder, v)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        val view: android.graphics.RectF = field(v, "viewA")
        val s1: Float = field(v, "scrollA")
        val top = view.top + 4f + 12 * 70f - s1
        assertTrue("the cursor's row is in view when the listings come back ($top in ${view.top}..${view.bottom})", top >= view.top && top + 64f <= view.bottom)
        shot("ah_11_hold_list_back", pg)
    }

    /**
     * i185 (the user: "when looking at certain gear peices you cant see the actual stats on that gear until you go in and look at the
     * prices"): the cursor on a gear result in the browse list. Before, its tooltip was the item key's (the base item: no stats); now the
     * add-on sends its first listing's own (t_ahstats.lua checks the add-on side). The documents are the add-on's.
     */
    @Test fun ahGearStatsShots() {
        val (holder, v, kb) = rig()
        val pg = page(v, kb)
        fun tip(vararg l: Pair<String, String>) = JSONObject().put("key", "ahres 4").put("lines", JSONArray().apply {
            for ((t, c) in l) put(JSONObject().put("t", t).put("c", c)) })
        val before = ahDoc("ahres 4").put("tip", tip("Runed Copper Belt" to "1eff00", "Waist" to "ffffff", "<Random enchantment>" to "1eff00"))
        v.update(before, true)
        refresh(holder, v)
        fadeIn(v)
        shot("ah_7_gear_stats_before", pg)
        val after = ahDoc("ahres 4").put("tip", tip("Runed Copper Belt of the Bear" to "1eff00", "Waist" to "ffffff", "Leather" to "ffffff",
            "62 Armor" to "ffffff", "+5 Stamina" to "ffffff", "+4 Strength" to "ffffff", "Durability 25 / 25" to "ffffff", "Requires Level 10" to "ffffff"))
        v.update(after, true)
        refresh(holder, v)
        fadeIn(v)
        assertTrue("the result's stats are drawn", visibleWords(v).contains("+5 Stamina"))
        shot("ah_8_gear_stats_after", pg)
    }

    /** the tooltip fades in on the view's clock: drawn once, then the clock moves on */
    private fun fadeIn(v: InteractView) {
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        settle(800)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
    }

    /** the words the view drew (a canvas that keeps them) */
    private fun visibleWords(v: InteractView): String {
        val sb = StringBuilder()
        val c = object : Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) { sb.append(text).append(" | "); super.drawText(text, x, y, paint) }
            override fun drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: android.graphics.Paint) {
                sb.append(String(text, index, count)).append(" | "); super.drawText(text, index, count, x, y, paint) }
            override fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: android.graphics.Paint) {
                sb.append(text.subSequence(start, end)).append(" | "); super.drawText(text, start, end, x, y, paint) }
            override fun drawTextRun(text: CharArray, index: Int, count: Int, contextIndex: Int, contextCount: Int, x: Float, y: Float,
                                     isRtl: Boolean, paint: android.graphics.Paint) {
                sb.append(String(text, index, count)).append(" | "); super.drawTextRun(text, index, count, contextIndex, contextCount, x, y, isRtl, paint) }
            override fun drawTextRun(text: CharSequence, start: Int, end: Int, contextStart: Int, contextEnd: Int, x: Float, y: Float,
                                     isRtl: Boolean, paint: android.graphics.Paint) {
                sb.append(text.subSequence(start, end)).append(" | "); super.drawTextRun(text, start, end, contextStart, contextEnd, x, y, isRtl, paint) }
        }
        v.draw(c)
        return sb.toString()
    }
}
