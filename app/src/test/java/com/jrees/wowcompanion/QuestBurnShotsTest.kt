package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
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
 * THE ABANDONED QUEST BURNS AWAY (the user, 2026-11-30: "When abandoning a quest do a little animation of the spot burning up and
 * disappearing"), off-device: the REAL InteractView (the Quest log full screen, i176) and the REAL Quests room, each at 0 %, 50 % and
 * 100 % of the animation ([QuestBurn.TOTAL_MS]). The Quests room: the burn starts once the list drops the quest whose abandon was under
 * way. The Quest log full screen (fix/hold-delete-anim): the burn starts as the abandon goes (the add-on's wait), the list drops it
 * meanwhile. Checks: the row is drawn burning where it stood (warm pixels at the edge mid-burn), and at 100 % it is gone and the gap
 * closed; a refused abandon (the add-on's "still") leaves the row in place, no fire; the abandon's own taps are sent at once.
 * QB_SHOTS_DIR = the pictures' folder; QB_ART_ROOT = an art root (ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class QuestBurnShotsTest {
    private val out: File? = System.getenv("QB_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080

    @Before fun up() {
        System.getenv("QB_ART_ROOT")?.let { root -> ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        Tr.init(app); Settings.init(app); SettingsTabs.init(app); GameUi.init(app); HomeSettings.init(app); CastSettings.init(app)
    }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(ms: Long = 300) { var t = 0L; while (t < ms) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper(); t += 16 } }
    private fun frame(v: View): Bitmap {
        lay(v)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        return b
    }
    private fun save(name: String, b: Bitmap) {
        val d = out ?: return
        d.mkdirs()
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** pixels in [r] with a fire's colour (red high, blue low) */
    private fun warm(b: Bitmap, r: RectF): Int {
        var n = 0
        var y = r.top.toInt().coerceAtLeast(0)
        while (y < r.bottom.toInt().coerceAtMost(b.height)) {
            var x = r.left.toInt().coerceAtLeast(0)
            while (x < r.right.toInt().coerceAtMost(b.width)) {
                val p = b.getPixel(x, y)
                if (Color.red(p) > 200 && Color.green(p) in 80..245 && Color.blue(p) < 110) n++
                x += 2
            }
            y += 2
        }
        return n
    }
    /** pixels of [r] that differ (more than a little) between two frames */
    private fun diff(a: Bitmap, b: Bitmap, r: RectF): Int {
        var n = 0
        var y = r.top.toInt().coerceAtLeast(0)
        while (y < r.bottom.toInt().coerceAtMost(a.height)) {
            var x = r.left.toInt().coerceAtLeast(0)
            while (x < r.right.toInt().coerceAtMost(a.width)) {
                val p = a.getPixel(x, y); val q = b.getPixel(x, y)
                if (Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q)) > 24) n++
                x += 2
            }
            y += 2
        }
        return n
    }
    @Suppress("UNCHECKED_CAST")
    private fun hits(v: InteractView): List<Pair<RectF, String>> =
        (InteractView::class.java.getDeclaredField("hits").apply { isAccessible = true }.get(v) as ArrayList<Pair<RectF, String>>).toList()

    // ---------------------------------------------------------------- the Quest log full screen

    private fun row(id: Int, title: String, lv: Int, zone: String, slot: Int) =
        JSONObject().put("id", id).put("title", title).put("lv", lv).put("zone", zone).put("slot", slot)
    private fun qfDoc(without: Int? = null, extra: (JSONObject) -> Unit = {}): JSONObject {
        val list = JSONArray()
        listOf(row(11, "Kobold Camp Cleanup", 7, "Elwynn Forest", 4).put("triv", true).put("step", "Kobold Vermin slain: 3/10"),
            row(12, "Wolves Across the Border", 14, "Elwynn Forest", 5).put("triv", true).put("step", "Diseased Young Wolf slain: 5/8"),
            row(18, "Gold Dust Exchange", 16, "Elwynn Forest", 6).put("step", "Gold Dust: 4/10"),
            row(16, "Murloc Menace", 18, "Westfall", 7),
            row(14, "Red Linen Goods", 18, "Westfall", 8).put("ready", true),
            row(19, "The Killing Fields", 19, "Westfall", 9))
            .filter { it.getInt("id") != without }.forEach { list.put(it) }
        val qf = JSONObject().put("quest", JSONObject().put("id", 902).put("title", "The Fargodeep Mine")).put("npc", "Marshal Dughan")
            .put("via", "ours").put("n", if (without != null) 19 else 20).put("max", 20).put("plv", 20).put("trivRange", 5).put("k", 1)
            .put("list", list).put("act", JSONObject().put("back", 32)).put("open", true)
        extra(qf)
        return JSONObject().put("qfull", qf).put("holder", "npc").put("bnext", "back")
            .put("nav", JSONObject().put("on", true).put("n", 1).put("cur", "qfdel 11"))
            .put("pad", JSONObject().put("rows", JSONObject().put("ipick", 13).put("iact", 14)))
            .put("type", "interact").put("iv", "i176").put("mode", true)
    }

    @Test fun theQuestLogFullRowBurns() {
        var clock = 5_000_000L
        val v = InteractView(app); v.dryRun = true; v.fxClock = { clock }
        v.update(qfDoc(), true); frame(v); settle()
        val before = hits(v).first { it.second == "qf:row 12|5" }.first
        val below = hits(v).first { it.second == "qf:row 18|6" }.first
        // fix/hold-delete-anim: the hold is complete and the abandon went (the add-on's wait names it): the burn starts NOW, not when the
        // game's list drops the quest (the add-on closes this screen in that very document when the offer is taken again)
        v.update(qfDoc { it.put("wait", JSONObject().put("id", 12).put("title", "Wolves Across the Border")) }, true)
        val t0 = clock
        val f0 = frame(v); save("qf_burn_000.png", f0)
        // the game drops it while it burns ("gone")
        clock = t0 + 300L
        v.update(qfDoc(without = 12) { it.put("said", JSONObject().put("k", "gone").put("title", "Wolves Across the Border")) }, true)
        frame(v)
        // the same list with no burn (a new view): what the end must look like
        val plain = InteractView(app).also { it.dryRun = true; it.fxClock = { clock } }
        plain.update(qfDoc(without = 12) { it.put("said", JSONObject().put("k", "gone").put("title", "Wolves Across the Border")) }, true)
        val pane = RectF(before.left, before.top, before.right, below.bottom + 400f)
        clock = t0 + QuestBurn.BURN_MS / 2; val fEdge = frame(v); save("qf_burn_edge.png", fEdge)
        val base = frame(plain)
        assertTrue("mid-burn the burning row still stands, the rows under it in their old places (${diff(fEdge, base, pane)} px differ)",
            diff(fEdge, base, pane) > 500)
        assertTrue("the burning row's fire edge mid-burn (${warm(fEdge, before)} warm px)", warm(fEdge, before) > 40)
        clock = t0 + QuestBurn.BURN_MS + QuestBurn.CLOSE_MS / 2; val f50 = frame(v); save("qf_burn_050.png", f50)
        clock = t0 + QuestBurn.TOTAL_MS; val f100 = frame(v); save("qf_burn_100.png", f100)
        assertTrue("at 100 % the gap is closed and no fire is left: as the list with no burn (${diff(f100, frame(plain), pane)} px differ)",
            diff(f100, frame(plain), pane) < 30)
    }

    @Test fun aRefusedQuestLogFullAbandonBurnsNothing() {
        var clock = 5_000_000L
        val v = InteractView(app); v.dryRun = true; v.fxClock = { clock }
        v.update(qfDoc(), true); frame(v); settle()
        val r12 = hits(v).first { it.second == "qf:row 12|5" }.first
        v.update(qfDoc { it.put("wait", JSONObject().put("id", 12).put("title", "Wolves Across the Border")) }, true); frame(v)
        clock += 1_000L
        v.update(qfDoc { it.put("said", JSONObject().put("k", "still").put("title", "Wolves Across the Border")) }, true); frame(v)
        clock += QuestBurn.BURN_MS / 2
        val f = frame(v)
        assertTrue("still listed, nothing burns", hits(v).any { it.second == "qf:row 12|5" })
        assertTrue("no fire", warm(f, r12) < 6)
    }

    // ---------------------------------------------------------------- the Quests room

    private fun qDoc(without: Int? = null): JSONObject {
        val list = JSONArray()
        listOf(JSONObject().put("id", 31).put("title", "Kobold Camp Cleanup").put("lv", 7).put("zone", "Elwynn Forest").put("slot", 0).put("watch", 0),
            JSONObject().put("id", 32).put("title", "Wolves Across the Border").put("lv", 14).put("zone", "Elwynn Forest").put("slot", 1).put("watch", 0),
            JSONObject().put("id", 33).put("title", "Gold Dust Exchange").put("lv", 16).put("zone", "Elwynn Forest").put("slot", 2),
            JSONObject().put("id", 34).put("title", "Murloc Menace").put("lv", 18).put("zone", "Westfall").put("slot", 3))
            .filter { it.getInt("id") != without }.forEach { list.put(it) }
        return JSONObject().put("list", list).put("plv", 20).put("n", list.length())
            .put("pad", JSONObject().put("rows", JSONObject().put("qpick", 5).put("qact", 6)))
    }
    private fun <T> field(v: Any, name: String): T = v.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(v) as T

    @Test fun theQuestsRoomRowBurns() {
        var clock = 7_000_000L
        val v = QuestsView(app, { null }, { })
        v.fxClock = { clock }
        v.update(qDoc()); frame(v); settle()
        @Suppress("UNCHECKED_CAST")
        val rows0 = (field<ArrayList<Pair<RectF, Int>>>(v, "rowHits")).toList()
        val r32 = rows0.first { it.second == 32 }.first
        // the confirm went out (what action("abandon!") tells the burn; the live gate is the device's), then the game drops it
        field<QuestBurn.Watch<JSONObject>>(v, "burn").expect(32, clock)
        clock += 1_000L
        v.update(qDoc(without = 32))
        val t0 = clock
        save("quests_burn_000.png", frame(v))
        clock = t0 + QuestBurn.BURN_MS / 2; val fEdge = frame(v); save("quests_burn_edge.png", fEdge)
        clock = t0 + QuestBurn.TOTAL_MS / 2; save("quests_burn_050.png", frame(v))
        clock = t0 + QuestBurn.TOTAL_MS; val f100 = frame(v); save("quests_burn_100.png", f100)
        assertTrue("the Quests room's burning row mid-burn (${warm(fEdge, r32)} warm px)", warm(fEdge, r32) > 40)
        val plain = QuestsView(app, { null }, { }).also { it.fxClock = { clock } }
        plain.update(qDoc()); frame(plain); plain.update(qDoc(without = 32))
        val base = frame(plain)
        val list = RectF(0f, r32.top - 200f, r32.right, r32.bottom + 400f)
        assertTrue("at 100 % the gap is closed and no fire is left (${diff(f100, base, list)} px differ)", diff(f100, base, list) < 30)
        @Suppress("UNCHECKED_CAST")
        val rows1 = (field<ArrayList<Pair<RectF, Int>>>(v, "rowHits")).toList()
        assertFalse("the burnt quest is no row", rows1.any { it.second == 32 })
    }
}
