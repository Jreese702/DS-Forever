package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/** Issue 781 (the bank's item descriptions) and issue 782 (one item's mail), drawn; pictures with AH_SHOTS_DIR, the kit's art with AH_ART_ROOT */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BankMail781ShotsTest {
    private val out: File? = System.getenv("AH_SHOTS_DIR")?.let { File(it) }
    private val artRoot = System.getenv("AH_ART_ROOT")?.let { File(it) }
    private val artField get() = ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }
    private var artWas: Any? = null
    @Before fun art() { if (artRoot != null) { artWas = artField.get(null); artField.set(null, artRoot); UiKit.root = UiKit.root } }
    @After fun noArt() { if (artRoot != null) { artField.set(null, artWas); UiKit.root = UiKit.root } }

    private fun draw(v: InteractView, name: String?) {
        val bm = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm); c.drawColor(Theme.ink); v.draw(c)
        if (name != null) out?.let { d -> d.mkdirs(); File(d, name).outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    private fun drawn(d: JSONObject, name: String): InteractView {
        val v = InteractView(RuntimeEnvironment.getApplication()); v.dryRun = true; v.update(d, true)
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1080)
        draw(v, null)
        repeat(4) { Thread.sleep(200); ShadowSystemClock.advanceBy(Duration.ofMillis(200)); draw(v, null) }     // the description's wait and fade
        draw(v, name)
        return v
    }
    @Suppress("UNCHECKED_CAST")
    private fun hits(v: InteractView) = InteractView::class.java.getDeclaredField("hits").apply { isAccessible = true }.get(v) as List<Pair<RectF, String>>
    private fun field(v: InteractView, f: String): Any? = InteractView::class.java.getDeclaredField(f).apply { isAccessible = true }.get(v)
    private fun tapOn(v: InteractView, hit: String) { val r = hits(v).last { it.second == hit }.first
        InteractView::class.java.getDeclaredMethod("tap", Float::class.java, Float::class.java).apply { isAccessible = true }.invoke(v, r.centerX(), r.centerY()) }
    private fun gameNow(): Long = InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }.invoke(InteractView(RuntimeEnvironment.getApplication())) as Long
    private fun base(cur: String?) = JSONObject().put("type", "interact").put("iv", "i212").put("mode", true).put("_gt", gameNow()).put("act", JSONObject().put("close", 22))
        .put("nav", JSONObject().put("on", cur != null).put("n", 1).apply { if (cur != null) put("cur", cur) }).put("pad", JSONObject())

    private fun bank(cur: String?, tip: String?, hand: Boolean = false): JSONObject {
        fun item(sl: Int, icon: Int, q: Int, n: Int) = JSONObject().put("slot", sl).put("icon", icon).put("quality", q).put("count", n)
        val bk = JSONObject().put("money", 5_000_000L).put("bag", 6).put("n", 28).put("pages", 1).put("page", 1).put("act", JSONObject().put("cancel", 3))
            .put("cells", JSONObject().put("6", JSONObject().put("go", 1).put("pick", 2).put("put", 3).put("look", 4)).put("0", JSONObject().put("go", 5).put("look", 6)))
            .put("tabs", JSONArray().put(JSONObject().put("id", 6).put("icon", 133))).put("maxTabs", 6)
            .put("slots", JSONArray().put(item(1, 132889, 1, 20)).put(item(2, 132911, 1, 14)).put(item(9, 135006, 3, 1)))
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("items", JSONArray().put(item(1, 132889, 1, 5)).put(item(3, 134414, 1, 1)))))
        if (hand) bk.put("hand", JSONObject().put("bag", 6).put("slot", 9))
        val d = base(cur).put("bank", bk)
        if (tip != null) d.put("tip", JSONObject().put("key", tip).put("lines", JSONArray()
            .put(JSONObject().put("t", "Cloak of the Shore").put("c", "0070dd")).put(JSONObject().put("t", "Binds when equipped"))
            .put(JSONObject().put("t", "Back").put("r", "Cloth")).put(JSONObject().put("t", "28 Armor")).put(JSONObject().put("t", "+7 Stamina"))
            .put(JSONObject().put("t", "Requires Level 25")).put(JSONObject().put("t", "Sell Price:").put("m", 1540))))
        return d
    }

    @Test fun theBankSaysWhatAnItemIs() {
        drawn(bank("bkslot 6 9", "bkslot 6 9"), "bank_tip_bank.png")
        drawn(bank("bkslot 0 3", "bkslot 0 3"), "bank_tip_bags.png")
        drawn(bank("bkslot 0 3", null, hand = true), "bank_hand.png")
        // a finger: the slot chosen, the same slot again puts it away
        val v = drawn(bank(null, "bkslot 6 9"), "bank_finger.png")
        tapOn(v, "bk:slot 6 9"); assertEquals("bkslot 6 9", field(v, "selected"))
        tapOn(v, "bk:slot 6 9"); assertNull(field(v, "selected"))
    }

    private fun mail(only: Boolean, cur: String): JSONObject {
        val mails = JSONArray()
        for (i in 1..12) { val linen = i % 3 == 0
            if (!only || linen) mails.put(JSONObject().put("i", i).put("icon", if (linen) 132889 else 132911).put("sender", "Stormwind Auction House").put("items", 1).put("money", 0)
                .put("subject", if (linen) "Auction won: Linen Cloth" else "Auction won: Wool Cloth").put("days", 29.9).put("cod", 0).put("qty1", 20)) }
        val ml = JSONObject().put("tab", "inbox").put("money", 5_000_000L).put("mails", mails)
            .put("act", JSONObject().put("tabInbox", 0).put("tabSend", 1).put("openall", 2).put("rowLo", 3).put("rowHi", 4).put("only", 5))
        if (only) ml.put("only", JSONObject().put("id", 2589).put("n", "Linen Cloth").put("icon", 132889))
        return base(cur).put("mail", ml)
    }

    @Test fun oneItemsMail() {
        val v = drawn(mail(false, "mail 3"), "mail_only_off.png")
        tapOn(v, "mailonly:3"); assertEquals("Preview: mailonly pick", field(v, "noteText"))
        drawn(mail(true, "mail 3"), "mail_only_on.png")
        val a = JSONObject().put("only", 5).put("onlyHi", 7)
        assertEquals(AhList.Press("mailonly pick", 5, 3), MailRow.only(a, 3, false))
        assertEquals(AhList.Press("mailonly hi", 7, 5), MailRow.only(a, 45, false))
        assertEquals("Show all works from any letter", AhList.Press("mailonly pick", 5, 1), MailRow.only(a, 45, true))
        assertNull("an older add-on", MailRow.only(JSONObject(), 3, false))
        assertEquals("isell", InteractRows.of("mailonly pick")); assertEquals("ipick", InteractRows.of("mailonly hi")); assertEquals("ipick", InteractRows.of("bklook"))
        assertTrue(hits(v).any { it.second.startsWith("act:mailopenall|") })
    }
}
