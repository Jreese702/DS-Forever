package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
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
 * Interact i175, QUEST LOG FULL, OFF-DEVICE (the user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new
 * screen that pops up similar to our delete Item screen that basically let's me choose a quest to abandon to make space, sorted by the
 * quests that are low level"): the REAL InteractView on the 1240 x 1080 bottom screen -
 *  1. the list over the offer, lowest first, the cursor on the first;   2. i176 (the user's pick: "Confirm like delete-item"): A HELD on a
 *     quest, half way: its row and Make Space's cast-bar button fill;     3. a short A: the hint "Hold A to abandon";
 *  4. abandoning (the server's answer awaited);                         5. the giver's window closed meanwhile: the words, Okay;
 *  6. single screen mode: the same window in the centred panel over the dimmed game on the 1920 x 1080 top screen.
 * Checks: the window shows, every row is a touch, no close X (B is Back); a finger's SHORT tap on a row abandons nothing (it selects and
 * hints); a finger HELD 1 s on a row, or on Hold to abandon, sends that row's abandon cell (dry run), Make Space's own timing.
 * QF_SHOTS_DIR = the pictures' folder (and sheet.png), QF_ART_ROOT = an art root (ui/kit, fonts, icons.pak), QF_TOP_BG = the game frame
 * behind the single screen picture.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class QuestFullShotsTest {
    private val out: File? = System.getenv("QF_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080
    private val shots = ArrayList<Pair<String, Bitmap>>()

    @Before fun up() {
        System.getenv("QF_ART_ROOT")?.let { root -> ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        Tr.init(app); Settings.init(app); SettingsTabs.init(app); GameUi.init(app); HomeSettings.init(app); CastSettings.init(app)
    }
    @After fun down() { single(false) }

    private fun single(on: Boolean) {
        SingleScreen::class.java.getDeclaredField("inUse").apply { isAccessible = true }.setBoolean(null, on)
    }
    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(ms: Long = 600) { var t = 0L; while (t < ms) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper(); t += 16 } }
    private fun picture(v: View, w: Int = W, h: Int = H): Bitmap {
        lay(v, w, h)
        val warm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(Canvas(warm)); settle(300); Thread.sleep(150); ShadowLooper.idleMainLooper()
        lay(v, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }
    private fun save(name: String, b: Bitmap) {
        shots.add(name to b)
        val d = out ?: return
        d.mkdirs()
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Suppress("UNCHECKED_CAST")
    private fun hits(v: InteractView): List<Pair<RectF, String>> =
        (InteractView::class.java.getDeclaredField("hits").apply { isAccessible = true }.get(v) as ArrayList<Pair<RectF, String>>).toList()

    private fun gameNow(): Long {
        val c = java.util.Calendar.getInstance()
        val before = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val doy = before[c.get(java.util.Calendar.MONTH)] + c.get(java.util.Calendar.DAY_OF_MONTH)
        return ((doy * 24L + c.get(java.util.Calendar.HOUR_OF_DAY)) * 60L + c.get(java.util.Calendar.MINUTE)) * 60_000L +
            c.get(java.util.Calendar.SECOND) * 1000L + c.get(java.util.Calendar.MILLISECOND)
    }

    private fun row(id: Int, title: String, lv: Int, zone: String, slot: Int) =
        JSONObject().put("id", id).put("title", title).put("lv", lv).put("zone", zone).put("slot", slot)

    /** the add-on's i175 document: the offer under it (open) or none, the log's 20 quests (a few drawn), [extra] = hold / hint / wait / said */
    private fun qfDoc(cur: String, open: Boolean = true, extra: (JSONObject) -> Unit = {}): JSONObject {
        val list = JSONArray()
            .put(row(11, "Kobold Camp Cleanup", 7, "Elwynn Forest", 4).put("triv", true).put("step", "Kobold Vermin slain: 3/10").put("ob", JSONArray().put(0).put(1)))
            .put(row(12, "Wolves Across the Border", 14, "Elwynn Forest", 5).put("triv", true).put("step", "Diseased Young Wolf slain: 5/8").put("ob", JSONArray().put(0).put(1)))
            .put(row(18, "Gold Dust Exchange", 16, "Elwynn Forest", 6).put("step", "Gold Dust: 4/10").put("ob", JSONArray().put(0).put(1)))
            .put(row(16, "Murloc Menace", 18, "Westfall", 7))
            .put(row(14, "Red Linen Goods", 18, "Westfall", 8).put("ready", true))
            .put(row(19, "The Killing Fields", 19, "Westfall", 9).put("step", "Harvest Golem slain: 1/20").put("ob", JSONArray().put(0).put(1)))
            .put(row(13, "The Defias Brotherhood", 22, "Westfall", 10).put("step", "Defias Messenger slain: 0/1").put("ob", JSONArray().put(1).put(2)))
            .put(row(20, "Jasperlode Mine", 21, "Elwynn Forest", 11))
            .put(row(21, "The Collector", 24, "Redridge Mountains", 12).put("step", "Bridge Worker Trent: 0/1").put("ob", JSONArray().put(0).put(1)))
            .put(row(22, "Blackrock Menace", 26, "Redridge Mountains", 13))
        val qf = JSONObject().put("quest", JSONObject().put("id", 902).put("title", "The Fargodeep Mine")).put("npc", "Marshal Dughan")
            .put("via", "ours").put("n", 20).put("max", 20).put("plv", 20).put("trivRange", 5).put("k", 1).put("kept", 1)
            .put("list", list).put("act", JSONObject().put("back", 32))
        if (open) qf.put("open", true)
        extra(qf)
        val d = JSONObject().put("qfull", qf).put("holder", "npc").put("bnext", "back")
            .put("nav", JSONObject().put("on", true).put("n", 1).put("cur", cur))
            .put("pad", JSONObject().put("rows", JSONObject().put("ipick", 13).put("iact", 14)))
        if (open) d.put("quest", JSONObject().put("stage", "detail").put("id", 902).put("title", "The Fargodeep Mine")
            .put("text", "Words.").put("npc", JSONObject().put("name", "Marshal Dughan").put("id", 240))
            .put("act", JSONObject().put("accept", 1).put("decline", 2)))
        return d.put("type", "interact").put("iv", "i175").put("mode", true).put("_gt", gameNow())
    }
    private fun view(d: JSONObject): InteractView {
        val v = InteractView(app); v.dryRun = true
        v.update(d, true)
        return v
    }

    private fun note(v: InteractView) = InteractView::class.java.getDeclaredField("noteText").apply { isAccessible = true }.get(v) as String?
    private fun down(v: InteractView, r: RectF) = v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY(), 0))
    private fun up(v: InteractView, r: RectF) = v.onTouchEvent(MotionEvent.obtain(0, 30, MotionEvent.ACTION_UP, r.centerX(), r.centerY(), 0))

    @Test fun theQuestLogFullScreen() {
        // 1. the list, the cursor on the lowest
        val v1 = view(qfDoc("qfdel 11"))
        val p1 = picture(v1)
        assertEquals("the screen is up", View.VISIBLE, v1.visibility)
        val h1 = hits(v1)
        assertTrue("every row drawn is a touch: ${h1.map { it.second }}", h1.any { it.second == "qf:row 11|4" } && h1.any { it.second == "qf:row 12|5" })
        assertTrue("Hold to abandon is a touch", h1.any { it.second == "qf:hold" })
        assertTrue("Back is a touch on its cell", h1.any { it.second == "act:qfback|32" })
        assertFalse("no close X: B is Back", h1.any { it.second == "x" })
        save("qf_01_list.png", p1)
        // a finger's SHORT tap on a row: nothing abandoned, the row chosen, the hint
        val r12 = h1.first { it.second == "qf:row 12|5" }.first
        down(v1, r12); settle(200); up(v1, r12)
        assertFalse("a short tap sends nothing: ${note(v1)}", note(v1)?.startsWith("Preview") == true)
        // a finger held 0.7 s and let go: nothing; HELD 1 s: its abandon cell (Make Space's timing; on the device the cell goes at the
        // full second from the view's own timer, here - a view in no window runs no timer - at the release, Make Space's late path)
        down(v1, r12); settle(700); up(v1, r12)
        assertFalse("0.7 s abandons nothing: ${note(v1)}", note(v1)?.startsWith("Preview") == true)
        down(v1, r12); settle(1100); up(v1, r12)
        assertEquals("held 1 s: the row's abandon", "Preview: qfdel 12", note(v1))
        // ... or on Hold to abandon, for the row the finger chose
        val v1b = view(qfDoc("qfdel 11"))
        picture(v1b)
        val hb = hits(v1b)
        val r16 = hb.first { it.second == "qf:row 16|7" }.first
        down(v1b, r16); up(v1b, r16)
        picture(v1b)
        val hold = hits(v1b).first { it.second == "qf:hold" }.first
        down(v1b, hold); settle(1100); up(v1b, hold)
        assertEquals("Hold to abandon held 1 s: the chosen row's abandon", "Preview: qfdel 16", note(v1b))

        // 2. the controller's A held half way on Wolves Across the Border (the add-on's hold, the fill from when the app saw it)
        val v2 = view(qfDoc("qfdel 12") { it.put("hold", JSONObject().put("id", "qfdel 12")) })
        var clock = 1_000_000L
        v2.fxClock = { clock }                              // the fill's clock: half way, exactly
        lay(v2, W, H); v2.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        settle(300); Thread.sleep(150); ShadowLooper.idleMainLooper()
        clock += 500L
        lay(v2, W, H)
        val p2 = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); v2.draw(Canvas(p2))
        save("qf_02_holding.png", p2)

        // 3. a short A: the hint
        val v3 = view(qfDoc("qfdel 12") { it.put("hint", 1) })
        picture(v3)
        v3.update(qfDoc("qfdel 12") { it.put("hint", 2) }, true)
        val p3 = picture(v3)
        save("qf_03_short_press_hint.png", p3)

        // 4. abandoning
        val v4 = view(qfDoc("qfdel 12") { it.put("wait", JSONObject().put("id", 12).put("title", "Wolves Across the Border")) })
        save("qf_04_abandoning.png", picture(v4))
        assertFalse("no row while one waits", hits(v4).any { it.second.startsWith("qf:row ") })

        // 5. the window closed meanwhile: the words and Okay
        val v5 = view(qfDoc("qfdel 11", open = false) {
            it.put("via", "game").put("said", JSONObject().put("k", "gone").put("title", "Wolves Across the Border")).put("n", 19)
            it.put("list", JSONArray(it.getJSONArray("list").toString()).also { a -> a.remove(1) })
        })
        val p5 = picture(v5)
        assertEquals("the screen shows with no NPC window under it", View.VISIBLE, v5.visibility)
        assertTrue("Okay closes", hits(v5).any { it.second == "act:qfback|32" })
        save("qf_05_window_closed.png", p5)

        // 6. single screen mode: the panel over the dimmed game
        single(true)
        val v6 = view(qfDoc("qfdel 16"))
        val page = picture(v6)
        val box = SingleScreen.panelBox(1920, 1080)
        val top = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(top)
        c.drawColor(Color.rgb(46, 52, 58))
        System.getenv("QF_TOP_BG")?.let { p -> BitmapFactory.decodeFile(p) }?.let { g -> c.drawBitmap(g, null, RectF(0f, 0f, 1920f, 1080f), Paint(Paint.FILTER_BITMAP_FLAG)) }
        c.drawColor(Color.argb((255 * SingleLook.DIM_PANEL).toInt(), 0, 0, 0))
        c.drawBitmap(page, null, Rect(box[0], box[1], box[2], box[3]), null)
        assertEquals("single screen mode shows it too", View.VISIBLE, v6.visibility)
        assertTrue("its rows are touches there too", hits(v6).any { it.second == "qf:row 16|7" })
        save("qf_06_single_screen.png", top)

        // the sheet: the six, two to a row
        val d = out ?: return
        val tw = 620; val th = 540
        val sheet = Bitmap.createBitmap(tw * 2 + 30, (th + 40) * 3 + 10, Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet); sc.drawColor(Color.rgb(24, 24, 28))
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 22f }
        for ((k, s) in shots.withIndex()) {
            val x = 10 + (k % 2) * (tw + 10); val y = 10 + (k / 2) * (th + 40)
            val bw = s.second.width; val bh = s.second.height
            val f = minOf(tw.toFloat() / bw, th.toFloat() / bh)
            val dw = bw * f; val dh = bh * f
            sc.drawBitmap(s.second, null, RectF(x.toFloat(), (y + 30).toFloat(), x + dw, y + 30 + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            sc.drawText(s.first, x.toFloat(), (y + 22).toFloat(), lp)
        }
        File(d, "sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
