package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Interact i179 OFF-DEVICE, drawn (Robolectric's native graphics, 1240 x 1080) from the documents the add-on sends:
 *  - THE MAILBOX RIGHT AFTER THE AH (the user 12-02: "The mailbox open all button stays gray" ... "I think it happens when I buy a ton off
 *    of the AH"): "before" = what an i178 add-on sent there (no tab cells, no Open All cell: every iact column taken or resting, see
 *    tools/interact_tests/t_mailopenall.lua), Open All grey; "after" = the i179 document (the reserved isell cells), Open All coloured
 *    and tapped on isell;
 *  - THE AH'S Y (the user: "on the AH I want the Y glyph to be tied to the search bar instead of the reset button"): Y's glyph on the
 *    search box (its press = a finger on the box), Reset with no glyph and still tappable; no Y on the box with an item open or the
 *    Filter list up.
 * Saves PNGs only when AH_SHOTS_DIR is set (mail_openall_before/after.png, ah_y_search.png); AH_ART_ROOT = an art root laid out like the
 * app's (the glyphs and the kit's art; without it the kit's own fallbacks, no glyphs). The checks run always.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MailAhI179ShotsTest {
    private val out: File? = System.getenv("AH_SHOTS_DIR")?.let { File(it) }

    private fun gameNow(): Long {
        val gn = InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }
        return gn.invoke(InteractView(RuntimeEnvironment.getApplication())) as Long
    }

    private val artRoot = System.getenv("AH_ART_ROOT")?.let { File(it) }
    private val artField get() = ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }
    private var artWas: Any? = null

    @Before fun art() { if (artRoot != null) { artWas = artField.get(null); artField.set(null, artRoot); UiKit.root = UiKit.root } }
    @After fun noArt() { if (artRoot != null) { artField.set(null, artWas); UiKit.root = UiKit.root } }

    private fun drawn(d: JSONObject, name: String?, v: InteractView = InteractView(RuntimeEnvironment.getApplication())): InteractView {
        v.dryRun = true
        v.update(d, true)
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1080)
        val bm = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        c.drawColor(Theme.ink)
        v.draw(c)
        if (name != null) out?.let { dir -> dir.mkdirs(); File(dir, name).outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return v
    }

    @Suppress("UNCHECKED_CAST")
    private fun hits(v: InteractView): List<Pair<RectF, String>> =
        InteractView::class.java.getDeclaredField("hits").apply { isAccessible = true }.get(v) as List<Pair<RectF, String>>
    @Suppress("UNCHECKED_CAST")
    private fun glyphHits(v: InteractView): Map<String, String> =
        InteractView::class.java.getDeclaredField("glyphHits").apply { isAccessible = true }.get(v) as Map<String, String>
    private fun field(v: InteractView, f: String): Any? = InteractView::class.java.getDeclaredField(f).apply { isAccessible = true }.get(v)
    private fun tapOn(v: InteractView, hit: String) {
        val r = hits(v).last { it.second == hit }.first
        InteractView::class.java.getDeclaredMethod("tap", Float::class.java, Float::class.java).apply { isAccessible = true }.invoke(v, r.centerX(), r.centerY())
    }

    // ---- the mailbox: 50 letters from the auction house (won: an item; sold: money). [cells] = i179's reserved tab / Open All cells,
    // [rows] = i180's two letter cells (rowLo / rowHi)
    private fun mailDoc(cells: Boolean, rows: Boolean = cells, cur: String = "mail 1"): JSONObject {
        val mails = JSONArray()
        for (i in 1..50) {
            val won = i % 3 != 0
            mails.put(JSONObject().put("i", i).put("icon", 133).put("sender", "Stormwind Auction House")
                .put("subject", if (won) "Auction won: Copper Ore" else "Auction successful: Linen Cloth").put("days", 29.9).put("cod", 0)
                .apply { if (won) put("items", 1).put("money", 0) else put("money", 2500) })
            // (no letter has its own ibuy cell: before i180 the AH's 40 results rested there for 30 s; from i180 none is asked)
        }
        val act = JSONObject()
        if (cells) act.put("tabInbox", 0).put("tabSend", 1).put("openall", 2)
        if (rows) act.put("rowLo", 3).put("rowHi", 4)
        val ml = JSONObject().put("tab", "inbox").put("money", 5_000_000L).put("mails", mails).put("act", act)
        return JSONObject().put("type", "interact").put("iv", if (rows) "i180" else if (cells) "i179" else "i178").put("mode", true).put("_gt", gameNow())
            .put("mail", ml).put("act", JSONObject().put("close", 22)).put("nav", JSONObject().put("on", true).put("n", 1).put("cur", cur))
            .put("pad", JSONObject())
    }

    @Test fun openAllIsColouredRightAfterTheAh() {
        val before = drawn(mailDoc(cells = false), "mail_openall_before.png")
        assertTrue("i178 after the AH: Open All has no cell (grey, says why)",
            hits(before).any { it.second == "why:The game gave this no tap cell" })
        assertFalse(hits(before).any { it.second.startsWith("act:mailopenall|") })
        val v = drawn(mailDoc(cells = true), "mail_openall_after.png")
        assertTrue("i179: Open All presses its reserved cell", hits(v).any { it.second == "act:mailopenall|2" })
        assertEquals("X's glyph is Open All", "act:mailopenall|2", glyphHits(v)["rev_x"])
        assertTrue("the tabs have their cells", hits(v).any { it.second == "act:mailtab inbox|0" } && hits(v).any { it.second == "act:mailtab send|1" })
        tapOn(v, "act:mailopenall|2")
        assertEquals("Preview: mailopenall", field(v, "noteText"))
        // the row it goes on (the add-on asks these three on isell)
        assertEquals("isell", InteractRows.of("mailopenall"))
    }

    private fun goSlot(v: InteractView): Int = field(v, "goCmd")?.let { e -> e.javaClass.getDeclaredField("slot").apply { isAccessible = true }.get(e) as Int } ?: -1

    @Test fun aLettersOpenIsLitRightAfterTheAhAndEveryLetterOpens() {
        // i179 (no letter cells, the AH's results resting on ibuy): the letter's Open grey for a finger
        val before = drawn(mailDoc(cells = true, rows = false), "mail_letters_before.png")
        assertTrue("i179 after the AH: the letter's Open has no cell", goSlot(before) < 0)
        // i180: lit, pressed on the low letter cell with the letter's number first
        val v = drawn(mailDoc(cells = true), "mail_letters_after.png")
        assertEquals("letter 1's Open is on the shared low cell", 3, goSlot(v))
        tapOn(v, "go")
        assertEquals("Preview: mailrow lo", field(v, "noteText"))
        // letter 45 (past the row's 40 columns): the high cell
        val v45 = drawn(mailDoc(cells = true, cur = "mail 45"), "mail_letters_45.png")
        assertEquals("letter 45's Open is on the shared high cell", 4, goSlot(v45))
        tapOn(v45, "go")
        assertEquals("Preview: mailrow hi", field(v45, "noteText"))
        assertEquals(AhList.Press("mailrow hi", 4, 5), MailRow.press("mail 45", -1, 3, 4))
        assertEquals("isell", InteractRows.of("mailrow lo"))
    }

    // ---- the auction house's Buy tab
    private fun ahDoc(cur: String?, item: Boolean = false, filters: Boolean = false): JSONObject {
        val act = JSONObject().put("browse", 3).put("owned", 4).put("back", 5).put("buy", 6).put("less", 7).put("more", 8).put("sell", 9)
            .put("list", 10).put("reset", 11).put("search", 12).put("edit_text", 13).put("filters_on", 14).put("filters_off", 15)
        val results = JSONArray()
        for (i in 1..12) results.put(JSONObject().put("i", i).put("id", 500 + i).put("name", "Sword ${500 + i}").put("price", 100L * i)
            .put("count", 1).put("slot", i - 1))
        val cats = JSONArray()
        for ((k, n) in listOf("Weapons", "Armor", "Containers", "Consumables", "Trade Goods").withIndex())
            cats.put(JSONObject().put("i", "${k + 1}").put("name", n).put("lv", 0).put("slot", k))
        val au = JSONObject().put("tab", "browse").put("money", 5_000_000L).put("act", act).put("results", results).put("cats", cats).put("qty", 1)
            .put("search", JSONObject().put("text", "").put("min", "").put("max", "").put("open", filters).put("groups", JSONArray()))
        if (item) au.put("item", JSONObject().put("id", 505).put("name", "Sword 505").put("icon", 1).put("q", 2).put("rows", JSONArray()))
        val nav = JSONObject().put("on", cur != null).put("n", 1).apply { if (cur != null) put("cur", cur) }
        return JSONObject().put("type", "interact").put("iv", "i179").put("auction", au).put("mode", true)
            .put("_gt", gameNow()).put("nav", nav).put("pad", JSONObject())
    }

    @Test fun yIsTheSearchBarNotReset() {
        val v = drawn(ahDoc(cur = "ahres 1"), "ah_y_search.png")
        assertEquals("Y's press is the search box (a finger on it)", "act:ahedit text|13", glyphHits(v)["rev_y"])
        assertTrue("Reset is still there, tappable", hits(v).any { it.second == "act:ahreset|11" })
        tapOn(v, "act:ahreset|11")
        assertEquals("Preview: ahreset", field(v, "noteText"))
        val v2 = drawn(ahDoc(cur = "ahres 1"), null)          // (a fresh view: a second tap at once is held back, "One moment")
        tapOn(v2, "act:ahedit text|13")
        assertEquals("Preview: ahedit text", field(v2, "noteText"))
        // no Y on the box where the add-on's Y does something else
        assertNull("an item open (Y = its quantity)", glyphHits(drawn(ahDoc(cur = "ahrow 1", item = true), null))["rev_y"])
        assertNull("the Filter list up", glyphHits(drawn(ahDoc(cur = "ahres 1", filters = true), null))["rev_y"])
        // a finger only (no controller cursor): nothing drawn, the press still the box's
        assertEquals("act:ahedit text|13", glyphHits(drawn(ahDoc(cur = null), "ah_y_search_finger.png"))["rev_y"])
    }
}
