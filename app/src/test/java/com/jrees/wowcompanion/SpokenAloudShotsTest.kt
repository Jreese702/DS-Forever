package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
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
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * READ ALOUD, OFF THE DEVICE (the owner, 2026-12-23: "A speaker button on quests in the Quests room (X) and at the NPC (Y). It appears only
 * when the quest has a recording, and turns into Stop while reading."): the REAL Quests room (two screens, and its one-screen pod) and the
 * REAL NPC quest window (offer, progress, reward) in English, Spanish and French: where the button is, that it touches neither the title,
 * the quest item, Accept nor Decline, and what a finger, X and the add-on's answers do. Pictures only when ALOUD_SHOTS_DIR is set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SpokenAloudShotsTest {
    private val out: File? = System.getenv("ALOUD_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val sent = ArrayList<List<Pair<String, Int>>>()

    @Before fun up() {
        System.getenv("ALOUD_ART_ROOT")?.let { root -> ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        Tr.init(app); Settings.init(app)
        SpokenAloud::class.java.getDeclaredField("send").apply { isAccessible = true }
            .set(null, { _: android.content.Context, _: JSONObject?, c: List<Pair<String, Int>>, _: (String) -> Unit -> sent += c; true })
    }
    @After fun down() {
        SpokenAloud::class.java.getDeclaredField("send").apply { isAccessible = true }
            .set(null, SpokenAloud::class.java.getDeclaredField("REAL").apply { isAccessible = true }.get(null))
        SingleVision.on = false; SingleVision.round2 = false; SingleLayout.reset()
        Tr.setChoice(app, "auto")
    }

    private fun lang(l: String) {
        if (l != "en") Tr.load(l, listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
            .first { it.canRead() }.readText())
        Tr.setChoice(app, l)
    }
    private fun lay(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun shot(v: View, w: Int, h: Int, name: String? = null, ground: Int = Theme.ink): Bitmap {
        lay(v, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (i in 0 until 4) {
            live(); ShadowSystemClock.advanceBy(Duration.ofMillis(200)); ShadowLooper.idleMainLooper(); if (name != null) Thread.sleep(40)
            val c = Canvas(b); c.drawColor(ground); v.draw(c)
        }
        if (name != null) out?.let { d -> d.mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }
    @Suppress("UNCHECKED_CAST")
    private fun <T> field(v: Any, name: String): T = v.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(v) as T
    private fun gameNow(): Long {
        val c = java.util.Calendar.getInstance()
        val before = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val doy = before[c.get(java.util.Calendar.MONTH)] + c.get(java.util.Calendar.DAY_OF_MONTH)
        return ((doy * 24L + c.get(java.util.Calendar.HOUR_OF_DAY)) * 60L + c.get(java.util.Calendar.MINUTE)) * 60_000L +
            c.get(java.util.Calendar.SECOND) * 1000L + c.get(java.util.Calendar.MILLISECOND)
    }
    /** the game is live (InputGate): the buttons are not grey */
    private fun live() { val now = System.currentTimeMillis(); GameInput.away = false; GameInput.gate.note(now - 11_000L); GameInput.gate.note(now) }
    private fun tap(v: View, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t + 40, a, x, y, 0).let { v.dispatchTouchEvent(it); it.recycle() }
    }

    // ---------------------------------------------------------------- the Quests room

    private val pad get() = JSONObject("""{"rows":{"qpick":3,"qact":4,"pfocus":9},"sizes":{"qpick":40,"qact":40,"pfocus":36}}""")
    private fun quests(spk: Int, item: Boolean, title: String = "The Miller's Lost Ledger of Brackwell Mill", ready: Boolean = false): JSONObject {
        val q = JSONObject().put("id", 33).put("title", title).put("zone", "Elwynn Forest").put("lv", 6).put("slot", 1).put("focus", true)
            .put("obj", JSONArray().put(JSONObject().put("t", "Tough Wolf Meat: 3/8").put("have", 3).put("need", 8)))
            .put("desc", "Those wolves are a menace. Bring me eight pieces and I'll see that you're well paid.")
        if (spk > 0) q.put("spk", spk)
        if (item) q.put("si", JSONObject().put("id", 23688).put("ic", 134939))
        if (ready) q.put("ready", true)
        return JSONObject().put("type", "quests").put("list", JSONArray().put(q)
            .put(JSONObject().put("id", 46).put("title", "Trouble at the Old Weir").put("zone", "Elwynn Forest").put("lv", 8).put("slot", 2)))
            .put("plv", 7).put("maxQ", 25).put("pad", pad).put("_gt", gameNow())
    }
    private fun room(doc: JSONObject, w: Int = 1240, h: Int = 1080 - Strip.HEIGHT, held: Boolean = true, name: String? = null): QuestsView {
        val v = QuestsView(app, { pad }, { })
        v.update(doc)
        if (held) v.onGuestAck(JSONObject().put("op", "hold").put("ok", true))
        shot(v, w, h, name)
        return v
    }
    private fun read(v: QuestsView): RectF? = field<List<Pair<RectF, String>>>(v, "btnHits").firstOrNull { it.second == "read" }?.first

    @Test fun theRoomsButtonInThreeLanguages() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            for ((n, spk, item) in listOf(Triple("ready", 1, false), Triple("ready_item", 1, true), Triple("reading_item", 2, true))) {
                val v = room(quests(spk, item, if (item) "Wolves" else "The Miller's Lost Ledger of Brackwell Mill"), name = "room_${l}_$n")
                val r = read(v)!!
                assertTrue("$l $n: a finger's size $r", r.width() >= 64f && r.height() >= 60f)
                assertTrue("$l $n: in the pane", r.right <= 1240f)
                for (o in field<List<Pair<RectF, String>>>(v, "btnHits")) if (o.second != "read")
                    assertTrue("$l $n: it touches ${o.second} ${o.first} / $r", !RectF.intersects(o.first, r))
            }
        }
        lang("en")
        assertNull("no recording: nothing", read(room(quests(0, true), name = "room_en_none")))
        assertTrue("no controller here: the finger's button, no glyph", read(room(quests(1, true), held = false, name = "room_en_touch")) != null)
    }

    @Test fun xAndTheFingerReadAndTheAnswersAreSaid() {
        val v = room(quests(1, true))
        val pair = listOf("qpick" to 1, SpokenAloud.ROW to SpokenAloud.COL)
        val r = read(v)!!
        tap(v, r.centerX(), r.centerY())
        assertEquals(listOf(pair), sent)
        tap(v, r.centerX(), r.centerY())
        assertEquals("one press, one tap: the next waits for the answer", 1, sent.size)
        shot(v, 1240, 1080 - Strip.HEIGHT, "room_en_waiting")
        QuestsView::class.java.getDeclaredField("noteText").apply { isAccessible = true }.set(v, null)     // (the second tap's "one moment")
        v.ack(JSONObject().put("op", "read").put("id", 33).put("ok", true))
        assertEquals("the button says it, no note", "", field<String?>(v, "noteText") ?: "")
        v.update(quests(2, true)); shot(v, 1240, 1080 - Strip.HEIGHT)
        v.onDirect("PAD3"); ShadowLooper.idleMainLooper()
        assertEquals("X stops it", listOf(pair, pair), sent)
        v.ack(JSONObject().put("op", "read").put("id", 33).put("ok", false).put("why", "Spoken could not play it"))
        assertEquals("Spoken could not play it", field<String>(v, "noteText"))
        shot(v, 1240, 1080 - Strip.HEIGHT, "room_en_refused")
        val none = room(quests(0, true))
        none.onDirect("PAD3"); ShadowLooper.idleMainLooper()
        assertEquals("no recording: X does nothing", 2, sent.size)
    }

    @Test fun oneScreen() {
        SingleLayout.reset(); SingleVision.on = true; SingleVision.round2 = true
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            val box = SinglePod.content(Room.QUESTS)
            val v = QuestsView(app, { pad }, { })
            v.podList = SinglePod.listW(Room.QUESTS).toFloat()
            v.update(quests(1, true, "Wolves Across the Border")); v.onGuestAck(JSONObject().put("op", "hold").put("ok", true))
            shot(v, box.r - box.l, box.h, "pod_$l", Color.rgb(60, 80, 50))
            val r = read(v)!!
            assertTrue("$l: a finger's size $r", r.width() >= 64f && r.height() >= 60f)
        }
    }

    // ---------------------------------------------------------------- the NPC's page

    private fun page(stage: String, spk: Int): InteractView {
        val act = JSONObject()
        when (stage) { "detail" -> act.put("accept", 1).put("decline", 2); "progress" -> act.put("continue", 3).put("close", 4); else -> act.put("reward", 5).put("complete", 5).put("close", 4) }
        act.put(SpokenAloud.PAGE, 35)
        val q = JSONObject().put("stage", stage).put("id", 783).put("title", "A Threat Within")
            .put("text", "I hope you strapped your belt on tight, young adventurer. There is trouble afoot in Northshire.")
            .put("objectives", "Speak with Marshal McBride.").put("npc", JSONObject().put("name", "Deputy Willem").put("id", 823))
            .put("completable", true).put("canComplete", true)
            .put("rewards", JSONObject().put("xp", 40).put("money", 35L)).put("act", act)
        if (spk > 0) q.put("spk", spk)
        val v = InteractView(app); v.dryRun = true
        v.update(JSONObject().put("quest", q).put("nav", JSONObject().put("on", true).put("n", 1).put("cur", "accept 783")).put("type", "interact").put("iv", "i207")
            .put("mode", true).put("pad", pad).put("_gt", gameNow()), true)
        return v
    }

    @Test fun theNpcsButtonInThreeLanguages() {
        for (l in listOf("en", "es", "fr")) for (stage in listOf("detail", "progress", "complete")) {
            lang(l)
            for (spk in 0..2) {
                val v = page(stage, spk)
                shot(v, 1240, 1080, "npc_${l}_${stage}_$spk", Color.rgb(20, 20, 24))
                val hits = field<List<Pair<RectF, String>>>(v, "hits")
                val mine = hits.firstOrNull { it.second.startsWith("act:${SpokenAloud.PAGE}|35") }?.first
                if (spk == 0) { assertNull("$l $stage: no recording, no button", mine); continue }
                assertTrue("$l $stage: there, a finger's size $mine", mine != null && mine.width() >= 64f && mine.height() >= 64f)
                for (o in hits) if (o.first.top > 900f && !o.second.contains(SpokenAloud.PAGE))
                    assertTrue("$l $stage: it touches ${o.second} ${o.first} / $mine", !RectF.intersects(o.first, mine!!))
            }
        }
        lang("en")
        val v = page("detail", 1); shot(v, 1240, 1080)
        val r = field<List<Pair<RectF, String>>>(v, "hits").first { it.second.contains(SpokenAloud.PAGE) }.first
        tap(v, r.centerX(), r.centerY())
        assertEquals("the finger's tap", "Preview: ${SpokenAloud.PAGE}", field<String>(v, "noteText"))
        shot(v, 1240, 1080, "npc_en_result", Color.rgb(20, 20, 24))
    }
}
