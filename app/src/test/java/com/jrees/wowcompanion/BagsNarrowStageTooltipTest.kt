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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * THE 1549 CRASH (Thor, 2026-11-30 23:32): "Layout: -159 < 0" from UiKit.tooltip under the Bags cursor in single screen mode. The
 * user's layout editor had the DS menu's box at 824 x 720 (taller than wide), so the "wide" rooms column was laid only 1075 px wide
 * (SingleMenu.place: the body's width at its scale), less than the bottom screen's 1240 page - yet Bags was still given its 16:9
 * layout (wideLeft = 1240) and its tooltip column came out -115 px wide. These draw that room and that hover and must not throw.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class BagsNarrowStageTooltipTest {
    /** the user's single_layout doc from the crash (its home DS menu box 568,40 824 x 720) */
    private val userDoc = """{"v":1,"screen":[1920,1080],"home":{"menu":{"box":[568,40,824,720],"text":1,"px":30}},
        "combat":{"menu":{"box":[464,80,952,752],"text":1,"px":30}}}"""

    @After fun reset() { SingleLayout.live = SingleLayout.Doc(); SingleLayout.now = SingleLayout.Tab.HOME }

    private fun l(t: String, c: String = "ffffff") = JSONObject().put("t", t).put("c", c)

    /** a bags document with one long-tooltip item under the controller's cursor (bag 0 slot [slot]) */
    private fun doc(slot: Int): JSONObject {
        val item = JSONObject().put("bag", 0).put("slot", slot).put("id", 2005).put("icon", 132005).put("count", 1).put("quality", 2)
            .put("name", "Stonemason Chestguard").put("equip", "INVTYPE_CHEST").put("stats", JSONArray())
        val lines = JSONArray().put(l("Stonemason Chestguard", "1eff00")).put(l("Binds when equipped")).put(l("Chest"))
            .put(l("58 Armor")).put(l("+3 Strength")).put(l("+4 Stamina")).put(l("Durability 75 / 75")).put(l("Requires Level 14"))
        val tip = JSONObject().put("key", "bag 0 $slot 2005").put("lines", lines)
        val ctl = JSONObject().put("on", true).put("mode", "grid").put("seq", 1).put("sid", 1)
            .put("cur", JSONObject().put("bag", 0).put("slot", slot)).put("tip", tip)
        return JSONObject().put("free", 12).put("total", 16).put("money", 102345)
            .put("bags", JSONArray().put(JSONObject().put("bag", 0).put("slots", 16)))
            .put("items", JSONArray().put(item)).put("ctl", ctl)
            .put("pad", JSONObject().put("rows", JSONObject().put("bmvq", 27).put("bag0", 30)))
    }

    /** the Bags room laid [w] x [h] with [wideLeft], the item at [slot] hovered, drawn past the tooltip's quarter second */
    private fun draw(w: Int, h: Int, wideLeft: Int, slot: Int = 5) {
        val app = RuntimeEnvironment.getApplication()
        Tr.init(app)
        val v = BagsView(app)
        v.wideLeft = wideLeft
        val d = doc(slot)
        v.update(JSONObject(d.toString()).put("ctl", JSONObject().put("on", false)), true)
        v.update(d, true)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (pass in 0..3) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            v.draw(Canvas(b))
            ShadowSystemClock.advanceBy(Duration.ofMillis(400))
            ShadowLooper.idleMainLooper()
        }
    }

    @Test fun theUsersTallMenuBoxLaysTheBagsColumnNarrowerThanThePage() {
        SingleLayout.live = SingleLayout.parse(userDoc)!!
        val p = SingleMenu.place(Room.BAGS)
        assertEquals("the crash's column: 800 px of body at 696 / 935", 1075, p.colW)
        // the 16:9 layout needs the bottom screen's page AND a column beside it: no room here, the bottom screen's page instead
        assertFalse("no 16:9 layout in a column narrower than the page and its tooltip column", p.wideRoom)
        // the default stage keeps it
        SingleLayout.live = SingleLayout.Doc()
        assertTrue(SingleMenu.place(Room.BAGS).wideRoom)
    }

    @Test fun anItemTooltipInTheCrashsRoomDrawsWithoutThrowing() {
        // exactly the crash: the 16:9 layout's wideLeft (1240) in a 1075 wide room
        draw(1075, 1007, SingleMenu.PANEL_W)
        // and narrower hosts still
        draw(600, 1007, SingleMenu.PANEL_W)
        draw(1075, 1007, 0)
        draw(120, 600, 0)
        draw(40, 400, 0)
    }

    @Test fun theKitsTooltipNeverBuildsALayoutNarrowerThanOne() {
        val c = Canvas(Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888))
        val lines = listOf(UiKit.TipLine("Binds when equipped"), UiKit.TipLine("Chest", r = "Mail"))
        for (w in listOf(-200f, 0f, 10f, 43f, 44f)) for (s in listOf(1f, 0.62f)) {
            val box = UiKit.tooltip(c, 0f, 0f, w, "Stonemason Chestguard", 0xff1eff00.toInt(), lines, header = "Currently Equipped", scale = s)
            assertTrue(box.height() > 0f)
        }
    }
}
