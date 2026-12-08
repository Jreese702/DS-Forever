package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * fix/hold-delete-anim, OFF-DEVICE FRAME SEQUENCES (the user on test 1610: "our little hold to delete animations dont look like they are
 * plkaying properly at then end of holding to delete. its like freezing and then just abanaoning the quest, if I accpect another quest
 * right away it plays the burning animation of the old one at the strart of that I noticed. on the deleting Items though it like charges
 * the bar and then it looks like nothing happens and then does it deleting after like a second of nothing."): the REAL InteractView on the
 * 1240 x 1080 bottom screen, frame by frame from the moment the hold completes -
 *  QUEST LOG FULL: the hold's end (our tap) -> the burn plays at once -> burnt away while the game answers -> the add-on closes the screen
 *  (the game took the quest, the offer is taken again) -> the gap closes on the frozen screen -> gone; then the next Quest log full screen
 *  right away carries NO burn; a refusal ("still") brings the row back.
 *  MAKE SPACE: the hold's end (our tap) -> the item breaks at once -> the empty slot with the spinner while the game answers -> the
 *  landing flies the loot in WITHOUT puffing the deleted item a second time; the controller's release (its hold gone at full) starts the
 *  break the same way; a refusal brings the item back.
 * HD_SHOTS_DIR = the frames' folder (each sequence also as one sheet); HD_ART_ROOT = an art root (ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HoldDeleteShotsTest {
    private val out: File? = System.getenv("HD_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080

    @Before fun up() {
        System.getenv("HD_ART_ROOT")?.let { root -> ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        Tr.init(app); Settings.init(app); SettingsTabs.init(app); GameUi.init(app); HomeSettings.init(app); CastSettings.init(app)
    }

    // ---------------------------------------------------------------- helpers

    /** the views' animation clock ([InteractView.fxClock]): [advance] moves it, nothing posted runs */
    private var clock = 9_000_000L
    private fun advance(ms: Long) { clock += ms }
    private fun now() = clock
    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun frame(v: View): Bitmap {
        lay(v)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        return b
    }
    private val seq = LinkedHashMap<String, ArrayList<Pair<String, Bitmap>>>()
    private fun save(sheet: String, name: String, b: Bitmap) {
        seq.getOrPut(sheet) { ArrayList() }.add(name to b)
        val d = out ?: return
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** one picture of a sequence's frames, side by side at a third of their size, each with its label */
    private fun sheet(sheet: String) {
        val d = out ?: return
        val fr = seq[sheet] ?: return
        val sw = W / 3; val sh = H / 3; val cols = 4
        val rows = (fr.size + cols - 1) / cols
        val b = Bitmap.createBitmap(sw * cols, (sh + 30) * rows, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.BLACK)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 20f }
        val f = Paint(Paint.FILTER_BITMAP_FLAG)
        for ((i, x) in fr.withIndex()) {
            val l = (i % cols) * sw; val t = (i / cols) * (sh + 30)
            c.drawBitmap(x.second, null, Rect(l, t + 30, l + sw, t + 30 + sh), f)
            c.drawText(x.first, l + 6f, t + 22f, p)
        }
        File(d, "$sheet.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
    private fun call(v: InteractView, name: String, vararg args: Any) {
        val m = InteractView::class.java.declaredMethods.first { it.name == name && it.parameterCount == args.size }
        m.isAccessible = true
        m.invoke(v, *args)
    }
    private fun gameNow(v: InteractView): Long =
        InteractView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }.invoke(v) as Long
    private fun view(): InteractView = InteractView(app).also { it.dryRun = true; it.fxClock = { clock } }

    // ---------------------------------------------------------------- the Quest log full screen

    private fun row(id: Int, title: String, lv: Int, zone: String, slot: Int) =
        JSONObject().put("id", id).put("title", title).put("lv", lv).put("zone", zone).put("slot", slot)
    private fun qfDoc(v: InteractView, k: Int = 1, without: Int? = null, add: JSONObject? = null, extra: (JSONObject) -> Unit = {}): JSONObject {
        val rows = arrayListOf(row(11, "Kobold Camp Cleanup", 7, "Elwynn Forest", 4).put("triv", true).put("step", "Kobold Vermin slain: 3/10"),
            row(12, "Wolves Across the Border", 14, "Elwynn Forest", 5).put("triv", true).put("step", "Diseased Young Wolf slain: 5/8"),
            row(18, "Gold Dust Exchange", 16, "Elwynn Forest", 6).put("step", "Gold Dust: 4/10"),
            row(16, "Murloc Menace", 18, "Westfall", 7),
            row(14, "Red Linen Goods", 18, "Westfall", 8).put("ready", true),
            row(19, "The Killing Fields", 19, "Westfall", 9))
        rows.removeAll { it.getInt("id") == without }
        if (add != null) rows.add(1, add)
        val list = JSONArray(); rows.forEach { list.put(it) }
        val qf = JSONObject().put("quest", JSONObject().put("id", 902 + k).put("title", if (k == 1) "The Fargodeep Mine" else "Princess Must Die!"))
            .put("npc", "Marshal Dughan").put("via", "ours").put("n", 20).put("max", 20).put("plv", 20).put("trivRange", 5).put("k", k)
            .put("list", list).put("act", JSONObject().put("back", 32)).put("open", true)
        extra(qf)
        return JSONObject().put("qfull", qf).put("holder", "npc").put("bnext", "back")
            .put("nav", JSONObject().put("on", true).put("n", 1).put("cur", "qfdel 12"))
            .put("pad", JSONObject().put("rows", JSONObject().put("ipick", 13).put("iact", 14)))
            .put("type", "interact").put("iv", "i188").put("mode", true).put("_gt", gameNow(v))
    }
    /** the document once the add-on closed the screen (the game took the quest; the offer accepted again: nothing open) */
    private fun noneDoc(v: InteractView) = JSONObject().put("type", "interact").put("iv", "i188").put("mode", true).put("_gt", gameNow(v))

    @Test fun theQuestBurnsFromTheHoldsEndAndTheNextScreenCarriesNone() {
        val v = view()
        v.update(qfDoc(v), true); frame(v)
        val r12 = hits(v).first { it.second == "qf:row 12|5" }.first
        val r18 = hits(v).first { it.second == "qf:row 18|6" }.first
        val pane = RectF(r12.left, r12.top, r12.right, r18.bottom + 300f)
        val still = frame(v)
        // THE HOLD IS COMPLETE (a finger's full second: qfFire, the abandon's one tap, a dry run here): the burn starts at once
        call(v, "qfFire", 12)
        val t0 = now()
        save("hd_quest_sheet", "hd_quest_00_hold_end", frame(v))
        advance(QuestBurn.BURN_MS / 4); val f25 = frame(v); save("hd_quest_sheet", "hd_quest_01_burn_25", f25)
        advance(QuestBurn.BURN_MS / 4); val f50 = frame(v); save("hd_quest_sheet", "hd_quest_02_burn_50", f50)
        assertTrue("the burn plays before the game said anything (${warm(f50, r12)} warm px)", warm(f50, r12) > 40)
        assertTrue("no row is touchable while it burns", hits(v).none { it.second == "qf:row 12|5" })
        // the add-on's wait arrives (the round trip): the burn goes on, never restarted
        v.update(qfDoc(v) { it.put("wait", JSONObject().put("id", 12).put("title", "Wolves Across the Border")) }, true)
        advance(QuestBurn.BURN_MS / 4); val f75 = frame(v); save("hd_quest_sheet", "hd_quest_03_burn_75_waiting", f75)
        assertTrue("still burning on the wait (${warm(f75, r12)} warm px)", warm(f75, r12) > 20)
        advance(QuestBurn.BURN_MS / 4 + 80L); val fw = frame(v); save("hd_quest_sheet", "hd_quest_04_burnt_waiting", fw)
        val r18in = RectF(r18).apply { inset(12f, 12f) }
        assertTrue("burnt away while the game answers: the gap kept, the rows under it where they were (${diff(fw, f25, r18in)} px), " +
            "the row gone (${diff(fw, still, r12)} px)", diff(fw, f25, r18in) < 30 && diff(fw, still, r12) > 200)
        // the game took it: the add-on closes the screen in that very document (the offer is taken again)
        advance(120L)
        v.update(noneDoc(v), true)
        assertEquals("the screen stays up for the burn's end", View.VISIBLE, v.visibility)
        val c0 = frame(v); save("hd_quest_sheet", "hd_quest_05_closed_gap_closing", c0)
        advance(QuestBurn.CLOSE_MS / 2); val c50 = frame(v); save("hd_quest_sheet", "hd_quest_06_gap_closing_50", c50)
        assertTrue("nothing is touchable on the frozen screen", hits(v).isEmpty())
        advance(QuestBurn.CLOSE_MS / 2 + 20L); frame(v)
        assertEquals("then it goes (nothing else is open)", View.GONE, v.visibility)
        assertTrue("all within the burn and its close", now() - t0 < QuestBurn.FX_MS)
        // ACCEPT ANOTHER QUEST RIGHT AWAY with the log full again: a NEW screen (k 2), a new quest in the old one's place
        advance(200L)
        v.update(qfDoc(v, k = 2, without = 12, add = row(44, "Report to Goldshire", 10, "Elwynn Forest", 5).put("step", "Speak to Marshal")), true)
        val n0 = frame(v); save("hd_quest_sheet", "hd_quest_07_next_screen_000", n0)
        advance(QuestBurn.BURN_MS / 2); val n1 = frame(v); save("hd_quest_sheet", "hd_quest_08_next_screen_310", n1)
        val r44 = hits(v).first { it.second == "qf:row 44|5" }.first
        // (the pane's yellow quest names count as warm: the old quest's place is checked, and the pane against the same screen fresh)
        val fresh = view().also { it.update(qfDoc(it, k = 2, without = 12, add = row(44, "Report to Goldshire", 10, "Elwynn Forest", 5)
            .put("step", "Speak to Marshal")), true) }.let { frame(it) }
        assertTrue("no burn of the old quest on the next screen (${warm(n0, r12)} / ${warm(n1, r12)} warm px in its old place; " +
            "${diff(n0, fresh, pane)} / ${diff(n1, fresh, pane)} px against the same screen fresh)",
            warm(n0, r12) < 6 && warm(n1, r12) < 6 && diff(n0, fresh, pane) < 30 && diff(n1, fresh, pane) < 30)
        assertTrue("the new quest stands in the place", r44.top == r12.top)
        sheet("hd_quest_sheet")
    }

    @Test fun theControllersAbandonBurnsFromTheAddOnsWordAndARefusalBringsItBack() {
        val v = view()
        v.update(qfDoc(v), true); frame(v)
        val r12 = hits(v).first { it.second == "qf:row 12|5" }.first
        // A held on the row (the add-on's hold): the row fills
        v.update(qfDoc(v) { it.put("hold", JSONObject().put("id", "qfdel 12")) }, true)
        advance(1_050L); save("hd_quest_refused_sheet", "hd_quest_refused_00_held_full", frame(v))
        // the hold filled, A still held: the add-on ran the abandon at the fill (i188, the user's "Fire when full"; its answer, then its
        // wait, the hold gone): the burn starts from there
        v.ack(JSONObject().put("type", "interactack").put("cmd", "qfdel 12").put("ok", true))
        v.update(qfDoc(v) { it.put("wait", JSONObject().put("id", 12).put("title", "Wolves Across the Border")) }, true)
        advance(QuestBurn.BURN_MS / 2); val f50 = frame(v); save("hd_quest_refused_sheet", "hd_quest_refused_01_burn_50", f50)
        assertTrue("the controller's abandon burns too (${warm(f50, r12)} warm px)", warm(f50, r12) > 40)
        advance(QuestBurn.BURN_MS); val burnt = frame(v); save("hd_quest_refused_sheet", "hd_quest_refused_02_burnt_waiting", burnt)
        // the game kept it (a fight, ...): the add-on's "still" - the row comes back
        v.update(qfDoc(v) { it.put("said", JSONObject().put("k", "still").put("title", "Wolves Across the Border")) }, true)
        advance(120L); save("hd_quest_refused_sheet", "hd_quest_refused_03_coming_back", frame(v))
        advance(200L); val back = frame(v); save("hd_quest_refused_sheet", "hd_quest_refused_04_back", back)
        assertTrue("back in its place, no fire (${warm(back, r12)} warm px)", warm(back, r12) < 6)
        assertTrue("touchable again", hits(v).any { it.second == "qf:row 12|5" })
        assertTrue("drawn again where it stood (${diff(back, burnt, r12)} px against the burnt-away gap)", diff(back, burnt, r12) > 500)
        sheet("hd_quest_refused_sheet")
    }

    // ---------------------------------------------------------------- Make Space (the loot's bags full)

    private fun bi(slot: Int, id: Int, icon: Int, q: Int, n: Int, name: String) =
        JSONObject().put("bag", 0).put("slot", slot).put("id", id).put("icon", icon).put("quality", q).put("count", n).put("name", name)
    private fun spaceDoc(v: InteractView, without: Int? = null, hold: String? = null, cur: String = "bag 0 3 4865"): JSONObject {
        val items = listOf(bi(1, 2589, 132889, 1, 12, "Linen Cloth"), bi(2, 2318, 134256, 1, 9, "Light Leather"),
            bi(3, 4865, 133718, 0, 3, "Ruined Pelt"), bi(4, 5191, 135274, 3, 1, "Cruel Barb"), bi(5, 2934, 134355, 0, 5, "Ruined Leather Scraps"),
            bi(6, 4306, 132903, 1, 4, "Silk Cloth"), bi(7, 2672, 133974, 1, 2, "Stringy Wolf Meat"), bi(8, 858, 134831, 1, 3, "Lesser Healing Potion"))
        val bp = JSONArray()
        for (it in items) if (it.getInt("slot") != without) bp.put(it)
        for (s in 9..16) bp.put(bi(s, 7000 + s, 133784 + s, 1, 1, "Junk $s"))
        val sp = JSONObject().put("bags", JSONArray().put(JSONObject().put("bag", 0).put("name", "Backpack").put("slots", 16).put("items", bp)))
            .put("cells", JSONObject().put("0", JSONObject().put("look", 30).put("del", 31).put("rare", 32)))
            .put("delete", true)
        if (hold != null) sp.put("hold", JSONObject().put("id", hold))
        val lt = JSONObject().put("items", JSONArray().put(JSONObject().put("i", 1).put("icon", 134939).put("name", "Coarse Gorilla Hair").put("count", 1).put("q", 1)))
            .put("space", sp).put("act", JSONObject().put("back", 20).put("no", 21))
        return JSONObject().put("type", "interact").put("iv", "i188").put("mode", true).put("holder", "npc").put("loot", lt)
            .put("nav", JSONObject().put("on", true).put("cur", cur).put("n", 1)).put("_gt", gameNow(v))
            .put("pad", JSONObject().put("rows", JSONObject().put("isell", 16).put("iqty", 17).put("ipick", 13).put("iact", 14)))
    }
    @Suppress("UNCHECKED_CAST")
    private fun tile(v: InteractView, key: String): RectF =
        RectF((InteractView::class.java.getDeclaredField("msTiles").apply { isAccessible = true }.get(v) as HashMap<String, RectF>)[key]!!)

    @Test fun theItemBreaksAsTheDeleteGoesThenTheLootLandsWithoutASecondDelete() {
        val v = view()
        v.update(spaceDoc(v), true); frame(v)
        val t3 = tile(v, "0 3")
        val wide = RectF(t3).apply { inset(-30f, -30f) }
        // the same screen with slot 3 empty and the cursor on it (the focus where it is in the frames)
        val emptyRef = run { val e = view(); e.update(spaceDoc(e, without = 3, cur = "bag 0 3 0"), true); frame(e) }
        val full = frame(v)
        // THE HOLD IS COMPLETE (a finger's full second: lootHoldFire, the delete's one tap, a dry run here): the break starts at once
        call(v, "lootHoldFire")
        save("hd_item_sheet", "hd_item_00_hold_end", frame(v))
        advance(UiKit.ITEM_BREAK_MS / 3); val b1 = frame(v); save("hd_item_sheet", "hd_item_01_break_33", b1)
        assertTrue("the item is breaking at once, before any answer (${diff(b1, full, wide)} px differ)", diff(b1, full, wide) > 30)
        advance(UiKit.ITEM_BREAK_MS / 3); save("hd_item_sheet", "hd_item_02_break_66", frame(v))
        advance(UiKit.ITEM_BREAK_MS / 3 + 120L); val w = frame(v); save("hd_item_sheet", "hd_item_03_empty_waiting", w)
        assertTrue("broken: the slot empty, the kit's spinner on it while the game answers (${diff(w, emptyRef, t3)} px vs an empty slot)",
            diff(w, emptyRef, t3) > 10)
        // the game's answer: the delete went, the loot is taken into the freed slot (the landing)
        advance(150L)
        v.update(spaceDoc(v, without = 3).also { d ->
            d.getJSONObject("loot").remove("space")
            d.put("landing", JSONObject().put("n", 1).put("from", 1).put("bag", 0).put("slot", 3).put("icon", 134939)
                .put("name", "Coarse Gorilla Hair").put("count", 1).put("q", 1).put("last", true))
        }, true)
        val l0 = frame(v); save("hd_item_sheet", "hd_item_04_landing_000", l0)
        advance(100L); val l1 = frame(v); save("hd_item_sheet", "hd_item_05_landing_100", l1)
        // no second delete: the tile stays the empty slot (no greyed copy swelling, no ring) until the loot flies in
        assertTrue("no puff of the deleted item at the landing (${diff(l1, emptyRef, wide)} px vs the empty slot)", diff(l1, emptyRef, wide) < 40)
        advance(300L); save("hd_item_sheet", "hd_item_06_landing_400_flying", frame(v))
        advance(500L); save("hd_item_sheet", "hd_item_07_landing_900_landed", frame(v))
        sheet("hd_item_sheet")
    }

    @Test fun theControllersReleaseBreaksTheItemAndARefusalBringsItBack() {
        val v = view()
        v.update(spaceDoc(v), true); frame(v)
        val t3 = tile(v, "0 3")
        val wide = RectF(t3).apply { inset(-30f, -30f) }
        val full = frame(v)
        // A held on the item (the add-on's hold) for the full second
        v.update(spaceDoc(v, hold = "bag 0 3 4865"), true); frame(v)
        advance(1_020L); save("hd_item_pad_sheet", "hd_item_pad_00_held_full", frame(v))
        // A let go: the hold is gone from the add-on's document - the add-on ran the delete on that release: the break starts now
        v.update(spaceDoc(v), true)
        val r0 = frame(v); save("hd_item_pad_sheet", "hd_item_pad_01_release", r0)
        advance(UiKit.ITEM_BREAK_MS / 2); val r1 = frame(v); save("hd_item_pad_sheet", "hd_item_pad_02_break_50", r1)
        assertTrue("the release breaks the item (${diff(r1, full, wide)} px differ)", diff(r1, full, wide) > 30)
        // the add-on's answer: refused (say a fight began) - the item comes back
        v.ack(JSONObject().put("type", "interactack").put("cmd", "lootdel 0 3 4865").put("ok", false).put("why", "combat"))
        advance(120L); save("hd_item_pad_sheet", "hd_item_pad_03_coming_back", frame(v))
        advance(200L); val back = frame(v); save("hd_item_pad_sheet", "hd_item_pad_04_back", back)
        assertTrue("back in its slot as it was (${diff(back, full, t3)} px differ)", diff(back, full, t3) < 30)
        // no word at all after another try: back at DZ_WAIT_MS (a real half second first: one touch = one action's lockout)
        Thread.sleep(600L)
        call(v, "lootHoldFire")
        advance(UiKit.ITEM_BREAK_MS + 100L); save("hd_item_pad_sheet", "hd_item_pad_05_retry_waiting", frame(v))
        advance(3_000L); val late = frame(v); save("hd_item_pad_sheet", "hd_item_pad_06_no_word_back", late)
        assertTrue("no word: back after the wait (${diff(late, full, t3)} px differ)", diff(late, full, t3) < 30)
        sheet("hd_item_pad_sheet")
    }
}
