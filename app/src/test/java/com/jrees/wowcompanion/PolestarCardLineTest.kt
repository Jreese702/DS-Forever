package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
 * ps7 (the user, 2026-12-01, test 1550: "I REALLY had when we have it like sort of minimized with no objective during something thats
 * like "Accept this quest""), off the device:
 *  - Map.lua's pstep a / qt: an accept step's card reads its QUEST as the title and "Accept from <NPC>" as its one line (an older
 *    add-on's doc reads as before);
 *  - the real MapView's focused card (Home's quest module) for a held Polestar accept step;
 *  - Home's MINIMIZED card keeps ONE line (UiKit.keptLine): the Polestar step's action, a quest's first open objective, "Ready for
 *    turn-in" - drawn, in the card's height (pixels), where the title-only form had nothing.
 * The checks run always; the pictures only when PSCARD_SHOTS_DIR is set. Every name is made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PolestarCardLineTest {
    private val out: File? = System.getenv("PSCARD_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()

    private fun acceptDoc() = JSONObject().put("type", "pstep").put("v", "ps7").put("t", "Fennick Ashgrove")
        .put("g", "Accept \"A Cloak of Wolf Fur\"").put("k", "accept").put("q", 9901).put("m", 1429).put("x", 0.47).put("y", 0.55)
        .put("a", "Accept from Fennick Ashgrove").put("qt", "A Cloak of Wolf Fur").put("b", 1L)

    @Test fun anAcceptStepReadsItsQuestAndWhoToTakeItFrom() {
        val st = PolestarStep.parse(acceptDoc())!!
        assertEquals("A Cloak of Wolf Fur", st.cardTitle)
        assertEquals("Accept from Fennick Ashgrove", st.cardLine)
        val ct = PolestarMerge.content(0, st.cardTitle, st.cardLine, null, emptyList())!!
        assertEquals("A Cloak of Wolf Fur", ct.title)
        assertEquals(listOf("Accept from Fennick Ashgrove" to false), ct.lines)
        // the action is part of the change check (a new line redraws the card)
        val st2 = PolestarStep.parse(acceptDoc().put("a", "Turn in to Fennick Ashgrove"))!!
        assertTrue(st.sig() != st2.sig())
        // pk3's undo count keeps the new fields
        assertEquals("Accept from Fennick Ashgrove", st.withUndo(2).cardLine)
    }

    @Test fun lookingBackIsParsedKeptAndHinted() {
        val st = PolestarStep.parse(acceptDoc().put("v", "ps8").put("lb", 12))!!
        assertTrue(st.looking)
        assertEquals(12, st.withUndo(1).lookBack)
        assertTrue("lb is part of the change check", st.sig() != PolestarStep.parse(acceptDoc())!!.sig())
        assertTrue(!PolestarStep.parse(acceptDoc())!!.looking)
        assertEquals("a" to PolestarStep.BACK_WORD, PolestarSkip.rowHints(holds = true, choose = false, menu = true, steps = true, back = true)[0])
        assertEquals("a" to "Unfocus", PolestarSkip.rowHints(holds = true, choose = false, menu = true, steps = true)[0])
        // the mark draws at the title row's end (dim), the line kept
        val q = UiKit.QuestCard("A Cloak of Wolf Fur", 0, Color.rgb(120, 200, 255), listOf("Accept from Fennick Ashgrove" to false),
            tag = PolestarStep.LOOKING_BACK)
        val plain = UiKit.QuestCard("A Cloak of Wolf Fur", 0, Color.rgb(120, 200, 255), listOf("Accept from Fennick Ashgrove" to false))
        val a = draw(q, true, "ps8_min_looking_back"); val b = draw(plain, true, "ps8_min_not_looking")
        val s = UiKit.CARD_HOME_SCALE
        val top = (UiKit.CARD_PAD * s).toInt(); val bot = ((UiKit.CARD_PAD + UiKit.CARD_TITLE) * s).toInt()
        var diff = 0
        for (y in top until bot) for (x in 400 until 550) if (a.getPixel(x, y) != b.getPixel(x, y)) diff++
        assertTrue("the mark drew at the title row's end ($diff pixels)", diff > 40)
    }

    /** ps9 (the user, 2026-12-01, test 1552: "take a look at my screen, my polestar still shows blank"): the log line, no names */
    @Test fun theStepDocsLogLineSaysWhyAndNoNames() {
        assertEquals("none (done) ps9", PolestarStep.diag(JSONObject().put("type", "pstep").put("v", "ps9").put("none", true).put("why", "done")))
        assertEquals("none (-) ps6", PolestarStep.diag(JSONObject().put("type", "pstep").put("v", "ps6").put("none", true)))
        val built = PolestarStep.diag(acceptDoc().put("v", "ps9"))
        assertEquals("step accept point quest line ps9", built)
        assertTrue("no names in the line", !built.contains("Fennick") && !built.contains("Cloak"))
        assertEquals("step turnin no spot looking back quest ps9", PolestarStep.diag(JSONObject().put("v", "ps9").put("k", "turnin")
            .put("nl", true).put("lb", 4).put("q", 7).put("t", "Some Title")))
        // a step with only its terse line still shows (never dropped as "nothing to show")
        val only = PolestarStep.parse(JSONObject().put("type", "pstep").put("v", "ps9").put("nl", true).put("a", "Turn in to Brannoc Hillgrave"))
        assertEquals("Turn in to Brannoc Hillgrave", only?.cardTitle)
    }

    @Test fun anOlderAddonsDocReadsAsBefore() {
        val st = PolestarStep.parse(JSONObject().put("type", "pstep").put("t", "Wolves").put("g", "Kill wolves").put("q", 33)
            .put("m", 1429).put("x", 0.4).put("y", 0.6))!!
        assertEquals("Wolves", st.cardTitle)
        assertEquals("Kill wolves", st.cardLine)
        val same = PolestarStep.parse(JSONObject().put("type", "pstep").put("g", "Talk to Ilsa").put("nl", true))!!
        assertEquals("Talk to Ilsa", same.cardTitle)
        assertNull("the words once, never under themselves", same.cardLine)
    }

    @Test fun theKeptLineIsTheFirstOpenObjectiveOrTheTurnIn() {
        val q = UiKit.QuestCard("Wolves", 8, Color.WHITE, listOf("Pelts: 3/3" to true, "Fangs: 1/5" to false, "Claws: 0/2" to false))
        assertEquals(1, UiKit.keptLine(q))
        assertEquals(0, UiKit.keptLine(UiKit.QuestCard("All", 8, Color.WHITE, listOf("A" to true, "B" to true))))
        assertEquals(-1, UiKit.keptLine(UiKit.QuestCard("Ready", 8, Color.WHITE, listOf("A" to true), turnIn = true)))
        assertEquals(-2, UiKit.keptLine(UiKit.QuestCard("Bare", 8, Color.WHITE, emptyList())))
        assertEquals(-2, UiKit.keptLine(null))
        val s = UiKit.CARD_HOME_SCALE
        assertEquals((UiKit.CARD_PAD * 2 + UiKit.CARD_TITLE + UiKit.CARD_LINE) * s, UiKit.questCardHeight(q, s, collapsed = true, keepLine = true), 0.01f)
        assertEquals((UiKit.CARD_PAD * 2 + UiKit.CARD_TITLE) * s, UiKit.questCardHeight(q, s, collapsed = true), 0.01f)
        assertEquals("a card with no line stays the title row", (UiKit.CARD_PAD * 2 + UiKit.CARD_TITLE) * s,
            UiKit.questCardHeight(UiKit.QuestCard("Bare", 8, Color.WHITE, emptyList()), s, collapsed = true, keepLine = true), 0.01f)
    }

    /** light pixels (the line's words) in [top, bottom) of [b], past the disc */
    private fun inked(b: Bitmap, top: Int, bottom: Int): Int {
        var n = 0
        for (y in top until bottom.coerceAtMost(b.height)) for (x in 80 until b.width - 20) {
            val p = b.getPixel(x, y)
            if (Color.red(p) > 150 && Color.green(p) > 150 && Color.blue(p) > 150) n++
        }
        return n
    }
    private fun draw(q: UiKit.QuestCard, keep: Boolean, name: String): Bitmap {
        val s = UiKit.CARD_HOME_SCALE
        val w = 560
        val h = UiKit.questCardHeight(q, s, collapsed = true, keepLine = keep)
        val b = Bitmap.createBitmap(w, (UiKit.questCardHeight(q, s) + 4).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        UiKit.questCard(c, RectF(0f, 0f, w.toFloat(), h), q, scale = s, collapsed = true, keepLine = keep)
        out?.let { d -> d.mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    @Test fun homesMinimizedCardDrawsTheAcceptLine() {
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.ON
        val v = MapView(app)
        v.compact = false; v.showHeader = false
        v.update(JSONObject().put("ok", true).put("mapID", 1429).put("zone", "Elwynn Forest").put("x", 0.42).put("y", 0.65).put("facing", 0.0), 0L)
        v.onQuests(JSONObject().put("type", "quests").put("plv", 30).put("maxQ", 25).put("list", JSONArray().put(JSONObject().put("id", 33)
            .put("title", "Wolves Across the Border").put("zone", "Elwynn Forest").put("lv", 8).put("slot", 1).put("watch", 1)
            .put("obj", JSONArray().put(JSONObject().put("t", "Wolf slain: 4/10").put("have", 4).put("need", 10))))))
        v.onPolestarStep(acceptDoc())
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 900)
        for (i in 0 until 10) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() }
        val q = v.focusedCard()!!
        assertEquals("the held accept step's card: its quest", "A Cloak of Wolf Fur", q.title)
        assertEquals(listOf("Accept from Fennick Ashgrove" to false), q.objectives)
        assertEquals(0, UiKit.keptLine(q))

        val s = UiKit.CARD_HOME_SCALE
        val titleBottom = ((UiKit.CARD_PAD + UiKit.CARD_TITLE) * s).toInt()
        val lineBottom = ((UiKit.CARD_PAD + UiKit.CARD_TITLE + UiKit.CARD_LINE) * s).toInt()
        val kept = draw(q, true, "ps7_min_accept_kept")
        val bare = draw(q, false, "ps7_min_accept_title_only")
        val ink = inked(kept, titleBottom, lineBottom)
        assertTrue("the minimized card draws its accept line ($ink light pixels)", ink > 40)
        assertEquals("the title-only form drew nothing there (the old card)", 0, inked(bare, titleBottom, lineBottom))
        // a quest card minimized: its first open objective, the done one not
        val quest = UiKit.QuestCard("Wolves Across the Border", 8, Theme.gold, listOf("Pelts: 3/3" to true, "Wolf slain: 4/10" to false), number = 1)
        assertTrue("a quest's minimized card keeps its open objective", inked(draw(quest, true, "ps7_min_quest_kept"), titleBottom, lineBottom) > 40)
        // the full (unminimized) card as before, for the pictures
        out?.let { d ->
            val b = Bitmap.createBitmap(560, UiKit.questCardHeight(q, s).toInt() + 4, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(Theme.ink)
            UiKit.questCard(c, RectF(0f, 0f, 560f, UiKit.questCardHeight(q, s)), q, scale = s)
            d.mkdirs(); File(d, "ps7_full_accept.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
