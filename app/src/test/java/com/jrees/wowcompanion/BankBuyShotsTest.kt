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
import java.io.File

/**
 * Issue 667 (the player on 1.0.46: "Cannot Purchase Bank Slot"; their log: "WowCompanionInteract forbidden: PurchaseBankTab()"). The
 * bank's Purchase used to open the room's own box whose Yes called the game's C_Bank.PurchaseBankTab from the add-on - forbidden to every
 * add-on, so nothing was ever bought. Now (Interact i192) Purchase is the add-on's secure itrain cell 2, one click of the GAME'S OWN
 * Purchase button: the game asks its own "purchase a Bank tab" (mirrored by Dialogs) and the player's Yes there buys. Drawn at 1240 x 1080
 * from the add-on's document; PNGs only when BANK_SHOTS_DIR is set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BankBuyShotsTest {
    private val out: File? = System.getenv("BANK_SHOTS_DIR")?.let { File(it) }

    private fun doc(buy: Boolean, money: Long = 1_000_000L): JSONObject {
        val tabs = JSONArray().put(JSONObject().put("id", 6).put("icon", 1).put("name", "Tab 1"))
        val bags = JSONArray().put(JSONObject().put("bag", 0).put("slots", 16).put("items", JSONArray()))
        val act = JSONObject().put("buy", 1).put("box", 2).put("cancel", 3).put("char", 4)
        val bk = JSONObject().put("money", money).put("npc", JSONObject().put("name", "Banker")).put("tabs", tabs).put("maxTabs", 6)
            .put("cost", 50_000L).put("pages", 1).put("page", 1).put("bag", 6).put("n", 28).put("slots", JSONArray()).put("bags", bags)
            .put("act", act).put("cells", JSONObject()).put("pageCells", JSONArray().put(5))
        if (buy) bk.put("buy", true)
        val nav = JSONObject().put("on", false).put("n", 1)
        return JSONObject().put("type", "interact").put("iv", if (buy) "i192" else "i191").put("bank", bk).put("mode", true)
            .put("nav", nav).put("pad", JSONObject())
    }

    private fun drawn(d: JSONObject, name: String): InteractView {
        val v = InteractView(RuntimeEnvironment.getApplication())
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

    @Test fun purchaseIsTheGamesOwnButton() {
        val v = drawn(doc(buy = true), "after_purchase.png")
        val h = hits(v).map { it.second }
        assertTrue("Purchase taps the secure cell (the game's own button): $h", "sec:itrain|${InteractView.BANK_BUY_COL}" in h)
        assertTrue("our own box (whose Yes was the forbidden call) is never opened: $h", h.none { it.startsWith("act:bkbox") })
        assertTrue(h.none { it.startsWith("act:bkbuy") })
    }

    @Test fun notArmedIsGrey() {
        // the add-on did not aim the cell (the game's panel on another tab, a fight, an older add-on): Purchase does nothing
        val v = drawn(doc(buy = false), "after_not_armed.png")
        val h = hits(v).map { it.second }
        assertTrue(h.none { it.startsWith("sec:itrain") || it.startsWith("act:bkbox") })
    }

    @Test fun notEnoughMoneyIsGrey() {
        val v = drawn(doc(buy = true, money = 100L), "after_no_money.png")
        assertEquals(0, hits(v).count { it.second.startsWith("sec:itrain") })
    }
}
