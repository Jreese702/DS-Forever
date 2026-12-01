package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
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
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * ISSUE 606'S FEATURE, OFF-DEVICE (the owner's picks 2026-12-01: "Accented letters: hold a letter for é, ñ, ü" and "To suggestions:
 * friends, guild and recent mail names as tappable chips"). The real InteractView + the real ChatKeyboard on Send Mail's To box:
 *  - A held on "e" (the controller's release handed over) opens the accent picker after ChatKeyboard.ACCENT_HOLD_MS; a short A types
 *    "e" as before; Right + A types "é"; a finger held on "n" opens its picker and a lift on "ñ" types it;
 *  - the To box's chips: the stored recent name first, then the add-on's names, filtered by what is typed; RB moves the choice, X
 *    spells the chosen name into the box; a finger on a chip does the same.
 * With MAIL_EXTRAS_SHOTS_DIR set the page is drawn as mail_extras_<case>.png (1240 x 1080, the bar under it); MAIL_EXTRAS_ART_ROOT = an
 * art root laid out like the app's. The checks run always. All names are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MailExtrasShotsTest {
    private val out: File? = System.getenv("MAIL_EXTRAS_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private fun art() {
        System.getenv("MAIL_EXTRAS_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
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
        File(d, "mail_extras_$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(o: Any, name: String): T = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o) as T

    private val NAMES = listOf("Thadrin" to "r", "Grukk" to "f", "Brakka" to "f", "Gruntak" to "g", "Lunessa" to "g", "Ysolde" to "g")

    private fun mailDoc(kbd: JSONObject?, ck: String? = "Mirelle-Testrealm"): JSONObject {
        val act = JSONObject().put("edit_to", 1).put("edit_subject", 2).put("edit_body", 3).put("send", 4).put("clear", 5).put("pick", 6)
            .put("tab_inbox", 7).put("tab_send", 8).put("close", 9)
        val send = JSONObject().put("to", "").put("subject", "").put("body", "Here are the bars you asked for.").put("price", 30)
            .put("max", 12).put("items", JSONArray())
        if (kbd?.optString("name") == "mailto") send.put("names", JSONArray().apply { for ((n, s) in NAMES) put(JSONObject().put("n", n).put("s", s)) })
        if (ck != null) send.put("ck", ck)
        val gn = InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }
        val d = JSONObject().put("type", "interact").put("iv", "i178").put("mode", true).put("_gt", gn.invoke(InteractView(app)) as Long)
            .put("mail", JSONObject().put("tab", "send").put("money", 102345).put("send", send).put("act", act))
            .put("nav", JSONObject().put("on", true).put("cur", "mailedit to"))
        if (kbd != null) d.put("kbd", kbd)
        return d
    }

    private val toKbd get() = JSONObject().put("name", "mailto").put("text", "").put("max", 48).put("off", 10)

    private fun rig(): Triple<FrameLayout, InteractView, ChatKeyboard> {
        art()
        // a recent name kept for this character (a letter that went before): first among the chips
        app.getSharedPreferences("interact", android.content.Context.MODE_PRIVATE).edit()
            .putString("mailRecent.Mirelle-Testrealm", "Zoë").commit()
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

    /** the keyboard's key [ch]: its row and column (the board's own layout) */
    private fun keyOf(kb: ChatKeyboard, ch: Char): Pair<Int, Int> {
        for ((r, row) in kb.keys.layoutRows().withIndex()) for ((c, cell) in row.cells.withIndex()) if (cell.key == ChatKeys.Key.Ch(ch)) return r to c
        error("no $ch")
    }

    /** the controller's cursor onto [ch] (D-pad steps, as the player would) */
    private fun cursorTo(v: InteractView, kb: ChatKeyboard, ch: Char) {
        val (r, c) = keyOf(kb, ch)
        while (kb.keys.row > r) v.onPadKey("PADDUP", true).also { v.onPadKey("PADDUP", false) }
        while (kb.keys.row < r) v.onPadKey("PADDDOWN", true).also { v.onPadKey("PADDDOWN", false) }
        while (kb.keys.col > c) v.onPadKey("PADDLEFT", true).also { v.onPadKey("PADDLEFT", false) }
        while (kb.keys.col < c) v.onPadKey("PADDRIGHT", true).also { v.onPadKey("PADDRIGHT", false) }
    }

    private fun typed(v: InteractView): String = field(v, "kbText")

    @Test fun accentPickerShots() {
        val (holder, v, kb) = rig()
        val pg = page(v, kb)
        v.update(mailDoc(toKbd), true)
        refresh(holder, v)
        assertEquals(View.VISIBLE, kb.visibility)
        // a short A on "e": "e", as before
        cursorTo(v, kb, 'e')
        v.onPadKey("PAD1", true); settle(100); v.onPadKey("PAD1", false)
        assertEquals("e", typed(v))
        assertNull(kb.accentPick)
        // A HELD on "e": the picker, nothing typed
        v.onPadKey("PAD1", true)
        settle(ChatKeyboard.ACCENT_HOLD_MS + 100)
        v.onPadKey("PAD1", false)
        assertEquals("èéêë".toList(), kb.accentPick)
        assertEquals("the hold typed nothing", "e", typed(v))
        v.onPadKey("PADDRIGHT", true); v.onPadKey("PADDRIGHT", false)
        refresh(holder, v)
        shot("1_pad_picker_e", pg)
        v.onPadKey("PAD1", true); v.onPadKey("PAD1", false)
        assertEquals("eé", typed(v))
        assertNull(kb.accentPick)
        // a finger held on "n": its picker; lifted on "ñ"
        v.onPadKey("PADLTRIGGER", true); v.onPadKey("PADLTRIGGER", false)
        v.onPadKey("PADLTRIGGER", true); v.onPadKey("PADLTRIGGER", false)
        assertEquals("", typed(v))
        refresh(holder, v)
        kb.draw(Canvas(Bitmap.createBitmap(W, kb.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)))
        val places: ArrayList<Triple<Int, Int, android.graphics.RectF>> = field(kb, "places")
        val (nr, nc) = keyOf(kb, 'n')
        val nKey = places.first { it.first == nr && it.second == nc }.third
        val t = SystemClock.uptimeMillis()
        kb.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, nKey.centerX(), nKey.centerY(), 0))
        settle(ChatKeyboard.ACCENT_HOLD_MS + 100)
        assertEquals("ñ".toList(), kb.accentPick)
        refresh(holder, v)
        shot("2_touch_picker_n", pg)
        kb.draw(Canvas(Bitmap.createBitmap(W, kb.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)))
        val pick: ArrayList<android.graphics.RectF> = field(kb, "pickPlaces")
        assertEquals(1, pick.size)
        kb.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_MOVE, pick[0].centerX(), pick[0].centerY(), 0))
        kb.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, pick[0].centerX(), pick[0].centerY(), 0))
        assertEquals("ñ", typed(v))
        assertNull(kb.accentPick)
        // the field carries it: the typed text is what the game's field will hold (UTF-8 through Chat's byte cells)
        assertNotNull(ChatStream.cellsOf('ñ'))
    }

    @Test fun nameChipsShots() {
        val (holder, v, kb) = rig()
        val pg = page(v, kb)
        v.update(mailDoc(toKbd), true)
        refresh(holder, v)
        shot("3_chips_empty", pg)
        @Suppress("UNCHECKED_CAST")
        fun chips(): List<String> { v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888))); return field<List<MailNames.Name>>(v, "nameChips").map { it.n } }
        assertEquals("the kept recent name first, then the add-on's", listOf("Zoë", "Thadrin", "Grukk", "Brakka", "Gruntak", "Lunessa"), chips().take(6))
        // "gr" typed: the chips follow it
        cursorTo(v, kb, 'g'); v.onPadKey("PAD1", true); v.onPadKey("PAD1", false)
        cursorTo(v, kb, 'r'); v.onPadKey("PAD1", true); v.onPadKey("PAD1", false)
        assertEquals("gr", typed(v))
        refresh(holder, v)
        assertEquals(listOf("Grukk", "Gruntak"), chips())
        // RB: the second chip chosen
        v.onPadKey("PADRSHOULDER", true); v.onPadKey("PADRSHOULDER", false)
        refresh(holder, v)
        shot("4_chips_gr_rb", pg)
        // X: Gruntak spelled into the box (and handed over: the keyboard's Done)
        v.onPadKey("PAD3", true); v.onPadKey("PAD3", false)
        assertEquals("Gruntak", typed(v))
        // the voice page never takes X on To (no microphone there): the keyboard is still its keys
        assertTrue(!kb.voiceShown)
    }

    @Test fun aFingerOnAChipPutsItsNameIn() {
        val (holder, v, kb) = rig()
        v.update(mailDoc(toKbd), true)
        refresh(holder, v)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        val hits: ArrayList<Pair<android.graphics.RectF, String>> = field(v, "hits")
        val chip = hits.last { it.second == "mname:0" }.first
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, chip.centerX(), chip.centerY(), 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, chip.centerX(), chip.centerY(), 0))
        ShadowLooper.idleMainLooper()
        assertEquals("Zoë", typed(v))
    }

    @Test fun aSentLetterIsKeptFirstForItsCharacter() {
        val (_, v, _) = rig()
        val d = mailDoc(null)
        d.getJSONObject("mail").getJSONObject("send").put("status", "sent").put("sentTo", "Brakka").put("sentN", 1)
        v.update(d, true)
        val p = app.getSharedPreferences("interact", android.content.Context.MODE_PRIVATE)
        assertEquals(listOf("Brakka", "Zoë"), MailNames.decode(p.getString("mailRecent.Mirelle-Testrealm", null)))
        // the same document again (a refresh) does not count it twice; another character's list is its own
        v.update(d, true)
        assertEquals(listOf("Brakka", "Zoë"), MailNames.decode(p.getString("mailRecent.Mirelle-Testrealm", null)))
        assertNull(p.getString("mailRecent.Othera-Testrealm", null))
    }
}
