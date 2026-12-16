package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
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
 * THE ROLL CURSOR on the real DialogView (the user, 2026-12-16: "I constantly accidentally click the wrong button, especially when im
 * trying to make the small loot window bigger after a fight. like maybe instead of loot buttons we minimize it with B and then tap it to
 * make it big and then we add a cursor with greed on default, and then make the player choose which one with the D-pad?"; picks: the small
 * panel "tap = bigger", "Cursor + A, taps select", B minimises, "Keep growing after fights", "Same cursor everywhere"). Before it (loot-pop,
 * 2026-11-16) the panel's rows had their own buttons acting on the first touch, and the open corner sat over the first row's Pass.
 *  - the fight's SMALL PANEL: no roll buttons; a tap anywhere on it opens the window; wants no controller; covers nothing;
 *  - the fight's end: the panel GROWS into the window, the cursor on Greed;
 *  - the window: a finger selects, a finger on the highlighted choice rolls - only where the player put the highlight (armed: never the
 *    default Greed), never inside the guard after the layout changed;
 *  - the pad (in a fight's room mode, or out of one with the add-on's rolls hold): D-pad chooses, A rolls once, B minimises (never Pass);
 *  - out of a fight the add-on holds by itself (Dialogs d40); the app's `rollpad on` / `off` say big window / pill and refresh its lease;
 *    the cursor's highlight and hints only while it holds ("Getting the controller..." before); the pill while held: A opens the window,
 *    B / X nothing; without the hold the game's own frame answers and the app never guesses a roll;
 *  - the game's bind confirm: A Okay / B Cancel (the player's own answer, never a bounced second press inside the guard), its pop-up's
 *    cell the moment it is known.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DialogViewRollsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240; private val h = 1080
    private val map = RectF(624f, 120f, 1232f, 1000f)

    private fun gameNow(v: DialogView): Long =
        DialogView::class.java.getDeclaredMethod("gameNow").apply { isAccessible = true }.invoke(v) as Long

    private fun roll(id: Int, bop: Boolean = false, ask: String? = null, need: Boolean = true) = JSONObject().put("id", id).put("name", "Item $id")
        .put("q", 2).put("need", need).put("greed", true).put("left", 55).put("dur", 60).put("icon", 135274).put("bop", bop)
        .put("cells", JSONObject().put("need", id * 10 + 1).put("greed", id * 10 + 2).put("pass", id * 10))
        .apply { if (ask != null) put("ask", ask).put("askI", 1) }

    /** a dialogs document; [hold] = the add-on's rolls hold word (Dialogs d40: null = an add-on without it), [full] its big-window word */
    private fun doc(v: DialogView, rolls: List<JSONObject>, list: JSONArray = JSONArray(), hold: Boolean? = null, full: Boolean = true,
                    stay: Boolean = false, oldMs: Long = 0L, who: String? = if (hold == true) "rolls" else null) =
        JSONObject().put("type", "dialogs").put("dv", "d42")
        .put("mode", true).put("list", list).put("touch", true)
        .put("rolls", JSONArray().also { a -> rolls.forEachIndexed { i, r -> a.put(r.put("sel", i == 0)) } })
        .put("life", JSONObject().put("col", 3).put("every", 5).apply { if (stay) put("stay", 4) }).put("pad", JSONObject().put("rows", JSONObject().put("isell", 16).put("idlg", 18).put("iact", 14)))
        .apply { if (hold != null) put("rpad", JSONObject().put("on", 5).put("off", 6).put("full", full).put("held", hold).apply { if (who != null) put("who", who) }) }
        .put("_gt", gameNow(v) - oldMs)

    /** the game's bind confirm in the dialogs list (Dialogs d34: names its roll; slot 1's cells 0 / 1) */
    private fun confirm(id: Int) = JSONArray().put(JSONObject().put("i", 1).put("which", "CONFIRM_LOOT_ROLL").put("roll", id).put("rollType", 1)
        .put("text", "Looting Item $id will bind it to you.").put("focus", true)
        .put("buttons", JSONArray().put(JSONObject().put("k", 1).put("label", "Okay").put("on", true).put("key", "PAD1"))
            .put(JSONObject().put("k", 2).put("label", "Cancel").put("on", true).put("key", "PAD2")))
        .put("cells", JSONObject().put("b1", 0).put("b2", 1)))

    private fun view(fight: Boolean): DialogView {
        Tr.init(app)
        val v = DialogView(app)
        v.dryRun = true
        v.fightNow = { fightState }
        fightState = fight
        v.mapBox = { RectF(map) }
        return v
    }
    private var fightState = false

    private fun draw(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        v.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)))
    }

    @Suppress("UNCHECKED_CAST")
    private fun hits(v: DialogView): List<Pair<RectF, String>> =
        (DialogView::class.java.getDeclaredField("hits").apply { isAccessible = true }.get(v) as ArrayList<Pair<RectF, String>>).toList()
    private fun hit(v: DialogView, name: String): RectF = hits(v).last { it.second == name }.first
    private fun has(v: DialogView, name: String) = hits(v).any { it.second == name }
    private fun cursor(v: DialogView): RollCursor = DialogView::class.java.getDeclaredField("cursor").apply { isAccessible = true }.get(v) as RollCursor

    /** a finger: DOWN and UP at [x], [y]; the DOWN's answer (false = the view took no touch: it reaches what is behind) */
    private fun tap(v: DialogView, x: Float, y: Float): Boolean {
        val t0 = SystemClock.uptimeMillis()
        val d = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, x, y, 0)
        val took = v.dispatchTouchEvent(d); d.recycle()
        if (took) { val u = MotionEvent.obtain(t0, t0 + 40, MotionEvent.ACTION_UP, x, y, 0); v.dispatchTouchEvent(u); u.recycle() }
        return took
    }
    private fun tap(v: DialogView, r: RectF) = tap(v, r.centerX(), r.centerY())

    // both clocks: the shadowed one (the view's System.currentTimeMillis) and the real one (its game clock is java.util.Calendar's)
    private fun later(ms: Long) { ShadowSystemClock.advanceBy(Duration.ofMillis(ms)); Thread.sleep(ms); ShadowLooper.idleMainLooper() }
    private fun press(v: DialogView, slot: Int) { v.onPadHeld(1 shl slot); v.onPadHeld(0) }
    /** the host's routing (CompanionHost.onPadHeldAny): the view reads the presses while it takes them, else it only SEES the mask */
    private fun held(v: DialogView, m: Int) { if (v.padTakes()) v.onPadHeld(m) else v.padSeen(m) }
    private fun bit(slot: Int) = 1 shl slot

    /** the full window, grown and past the guard */
    private fun openFull(v: DialogView) {
        draw(v)
        if (v.rollMode() == DialogView.RollMode.COMPACT) { tap(v, hit(v, "rolls:full")); draw(v) }
        later(DialogView.GROW_MS + RollCursor.GUARD_MS + 40); draw(v)
    }

    @Test fun theSmallPanelHasNoRollButtonsAndATapAnywhereOnItOpensTheWindow() {
        val v = view(fight = true)
        v.update(doc(v, listOf(roll(1), roll(2), roll(3))), true)
        draw(v); later(400); draw(v)
        assertEquals(DialogView.RollMode.COMPACT, v.rollMode())
        assertFalse("the fight keeps its controller: no ENTER", v.wantsPad())
        assertFalse("it covers nothing", v.covers())
        assertTrue("no roll button on the panel any more", hits(v).none { it.second.startsWith("roll:") || it.second.startsWith("ask:") })
        assertEquals("one tap target: the whole panel", listOf("rolls:full"), hits(v).map { it.second })
        assertTrue("it stands over the minimap", hits(v).all { map.contains(it.first.centerX(), it.first.centerY()) })
        assertFalse("a touch outside the panel reaches Home", tap(v, 200f, 600f))
        val panel = hit(v, "rolls:full")
        // where the first row's Pass used to be (its right end, under the old open corner): the window opens, nothing is rolled
        assertTrue(tap(v, panel.right - 20f, panel.top + DialogView.C_HEAD + 30f))
        draw(v)
        assertEquals(DialogView.RollMode.FULL, v.rollMode())
        assertTrue("no roll ever fires from the panel", v.rollSent.isEmpty())
        assertTrue("opened by the player: the controller now", v.wantsPad())
    }

    @Test fun theFightsEndGrowsThePanelIntoTheWindowWithTheCursorOnGreed() {
        val v = view(fight = true)
        v.update(doc(v, listOf(roll(1), roll(2))), true)
        draw(v)
        later(300); draw(v)
        fightState = false
        draw(v)
        assertEquals(DialogView.RollMode.FULL, v.rollMode())
        assertTrue("mid-grow: no touch taken", hits(v).isEmpty())
        later(DialogView.GROW_MS + 20); draw(v)
        assertTrue("grown: the window's own buttons", has(v, "roll:1:need") && has(v, "rolls:min"))
        assertEquals(1, cursor(v).rollId)
        assertEquals("the cursor starts on Greed", "greed", cursor(v).choice)
    }

    @Test fun aFingerSelectsAndAFingerOnTheHighlightedChoiceRolls() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2))), true)
        openFull(v)
        tap(v, hit(v, "roll:1:need"))
        assertTrue("the first touch only moves the highlight", v.rollSent.isEmpty())
        assertEquals("need", cursor(v).choice)
        later(150); draw(v)
        tap(v, hit(v, "roll:1:need"))
        assertEquals("the highlighted Need touched again: the roll", listOf("isell 11 roll need on 1"), v.rollSent)
        draw(v)
        assertFalse("roll 1 gone at once", has(v, "card:1"))
        assertEquals("the cursor on the roll that took its place, on Greed", 2 to "greed", cursor(v).rollId to cursor(v).choice)
        // roll 2's Greed sits where roll 1's buttons were: a finger a moment after the shift only selects
        tap(v, hit(v, "roll:2:greed"))
        assertEquals("inside the guard: no roll", 1, v.rollSent.size)
        later(RollCursor.GUARD_MS + 20); draw(v)
        tap(v, hit(v, "roll:2:greed"))
        assertEquals("past the guard a finger on the DEFAULT Greed only arms it (review of 12-16)", 1, v.rollSent.size)
        later(150); draw(v)
        tap(v, hit(v, "roll:2:greed"))
        assertEquals("the armed Greed touched again: the roll", "isell 22 roll greed on 2", v.rollSent.last())
    }

    /** review of 12-16: after a fight's end grow, a second "make it bigger" tap on the default-highlighted Greed (past the guard) rolls nothing */
    @Test fun aSecondMakeItBiggerTapOnTheDefaultGreedRollsNothing() {
        val v = view(fight = true)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)
        draw(v); later(300); draw(v)
        fightState = false
        draw(v)
        later(DialogView.GROW_MS + RollCursor.GUARD_MS + 40); draw(v)
        assertEquals("greed", cursor(v).choice)
        tap(v, hit(v, "roll:1:greed"))
        assertTrue("one tap on the default Greed: no roll", v.rollSent.isEmpty())
    }

    @Test fun theAppsControllerInAFightDpadChoosesARollsOnceAndBMinimisesNeverPasses() {
        val v = view(fight = true)
        v.appOwnsPad = { true }
        v.update(doc(v, listOf(roll(1), roll(2), roll(3))), true)
        openFull(v)
        press(v, PadInput.SLOT_FACE_RIGHT)
        assertEquals("B: back to the small panel", DialogView.RollMode.COMPACT, v.rollMode())
        assertTrue("B never passed", v.rollSent.isEmpty())
        openFull(v)
        press(v, PadInput.SLOT_DPAD_RIGHT)
        assertEquals("pass", cursor(v).choice)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals("A on the highlighted Pass", listOf("isell 10 roll pass on 1"), v.rollSent)
        later(200)
        press(v, PadInput.SLOT_DPAD_DOWN)
        assertEquals("Down: the next roll, on Greed", 3 to "greed", cursor(v).rollId to cursor(v).choice)
        press(v, PadInput.SLOT_DPAD_LEFT)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals("A: Need on 3 - one press, one roll", listOf("isell 10 roll pass on 1", "isell 31 roll need on 3"), v.rollSent)
        press(v, PadInput.SLOT_FACE_LEFT)
        assertEquals("X is no roll any more", 2, v.rollSent.size)
    }

    @Test fun outOfAFightTheCursorAnswersThePadOnlyOnceTheAddOnHolds() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = false), true)
        openFull(v)
        assertEquals("the big window's word and the lease's first sign", "on", v.rollPadSent.first())
        assertEquals("not held yet: the neutral line, no A / B / X promised", "wait", v.hintsDrawn)
        assertEquals("not held yet: no cursor highlight", null, v.litDrawn)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertTrue("not held yet: the press is the game's frame's, the app never guesses a roll", v.rollSent.isEmpty())
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)
        draw(v)
        assertEquals("held: the cursor's hints", "roll", v.hintsDrawn)
        assertEquals("held: Greed highlighted", "greed", v.litDrawn)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals("held: A rolls the highlighted Greed at once through its cell", listOf("isell 12 roll greed on 1"), v.rollSent)
        later(200)
        press(v, PadInput.SLOT_FACE_RIGHT)
        assertEquals("B: the pill (never Pass)", DialogView.RollMode.PILL, v.rollMode())
        assertEquals(1, v.rollSent.size)
        later(DialogView.ROLLPAD_RETRY_MS + 20)
        v.update(doc(v, listOf(roll(2)), hold = true), true)
        assertEquals("the pill says so (the D-pad back to the game; A / B / X still held)", "off", v.rollPadSent.last())
    }

    /** the follow-up pick "Keep A/B/X while rolls wait": the pill while the add-on holds - A opens the window, B and X do nothing */
    @Test fun thePillWhileHeldAOpensTheWindowBAndXDoNothing() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)
        openFull(v)
        press(v, PadInput.SLOT_FACE_RIGHT)
        draw(v)
        assertEquals(DialogView.RollMode.PILL, v.rollMode())
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true, full = false), true)
        assertTrue("the pill reads the pad while held", v.padTakes())
        held(v, bit(PadInput.SLOT_FACE_RIGHT)); held(v, 0)
        assertEquals("B on the pill: nothing", DialogView.RollMode.PILL, v.rollMode())
        held(v, bit(PadInput.SLOT_FACE_LEFT)); held(v, 0)
        assertEquals("X on the pill: nothing", DialogView.RollMode.PILL, v.rollMode())
        held(v, bit(PadInput.SLOT_DPAD_LEFT)); held(v, 0)
        assertTrue("nothing rolled", v.rollSent.isEmpty())
        held(v, bit(PadInput.SLOT_FACE_BOTTOM)); held(v, 0)
        assertEquals("A on the pill: the window again", DialogView.RollMode.FULL, v.rollMode())
        draw(v)
        held(v, bit(PadInput.SLOT_FACE_BOTTOM)); held(v, 0)
        assertTrue("a second A mashed onto it rolls nothing", v.rollSent.isEmpty())
        assertEquals("the cursor on Greed", "greed", cursor(v).choice)
        later(RollCursor.GUARD_MS + 20); draw(v)
        held(v, bit(PadInput.SLOT_FACE_BOTTOM)); held(v, 0)
        assertEquals("then A rolls the highlighted Greed", listOf("isell 12 roll greed on 1"), v.rollSent)
        // without the hold the pill reads nothing (the game's own frame has the keys)
        press(v, PadInput.SLOT_FACE_RIGHT); draw(v)
        v.update(doc(v, listOf(roll(2)), hold = false, full = false), true)
        assertEquals(DialogView.RollMode.PILL, v.rollMode())
        assertFalse("not held: the pill reads no press", v.padTakes())
    }

    /** the lease (Dialogs d40 lets go ~3 s after the app's last sign): the app refreshes it while rolls are open out of a fight, not in one */
    @Test fun theLeaseIsRefreshedWhileRollsAreOpenAndNotInAFight() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1)), hold = true), true)
        openFull(v)
        val n0 = v.rollPadSent.size
        assertTrue("a sign at once", n0 >= 1)
        later(DialogView.ROLLPAD_REFRESH_MS + 20)
        v.update(doc(v, listOf(roll(1)), hold = true), true)
        assertEquals("one refresh a second, the same word", listOf("on"), v.rollPadSent.drop(n0))
        assertTrue("the refresh comes sooner than the add-on's ~3 s lease", DialogView.ROLLPAD_REFRESH_MS * 2 < 3_000L)
        fightState = true
        val n1 = v.rollPadSent.size
        later(DialogView.ROLLPAD_REFRESH_MS + 20)
        v.update(doc(v, listOf(roll(1)), hold = false), true)
        assertEquals("in a fight: no taps (the add-on holds nothing for the rolls there)", n1, v.rollPadSent.size)
    }

    /** a fight starting while the rolls hold: the add-on lets go (noFight); the window answers no press of the hold's any more */
    @Test fun aFightStartingWhileHeldGivesThePadBack() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)
        openFull(v)
        assertEquals("roll", v.hintsDrawn)
        fightState = true
        v.update(doc(v, listOf(roll(1), roll(2)), hold = false), true)
        draw(v)
        assertEquals(DialogView.RollMode.COMPACT, v.rollMode())
        assertFalse("the small panel reads no press", v.padTakes())
        held(v, bit(PadInput.SLOT_FACE_BOTTOM)); held(v, 0)
        assertTrue("A is the fight's: nothing rolled", v.rollSent.isEmpty())
        // a stale document still saying held: in a fight it counts for nothing
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)
        tap(v, hit(v, "rolls:full")); draw(v); later(DialogView.GROW_MS + RollCursor.GUARD_MS + 40); draw(v)
        assertEquals("the window opened in the fight, the app not in room mode: the neutral line", "wait", v.hintsDrawn)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertTrue("no roll", v.rollSent.isEmpty())
    }

    @Test fun withoutTheRollsHoldTheGamesFrameAnswersAndNothingIsTappedLater() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2))), true)                 // an add-on before d39: no rpad
        openFull(v)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        later(600)
        v.update(doc(v, listOf(roll(1), roll(2))), true)                 // still offered: the game did not take it - nothing guessed
        assertTrue(v.rollSent.isEmpty())
        assertTrue("no hold asked of an add-on that has none", v.rollPadSent.isEmpty())
    }

    @Test fun aBindOnPickupNeedTheConfirmIsGuardedAndAnsweredWithA() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(5, bop = true), roll(6)), hold = true), true)
        openFull(v)
        press(v, PadInput.SLOT_DPAD_LEFT)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals(listOf("isell 51 roll need on 5"), v.rollSent)
        draw(v)
        assertTrue("the game's confirm on roll 5 at once, in the strip", has(v, "ask:5:ok") && has(v, "ask:5:cancel"))
        tap(v, hit(v, "ask:5:cancel"))
        draw(v)
        assertTrue("a finger the confirm just slid under: no answer (the confirm still shows)", has(v, "ask:5:ok"))
        // review of 12-16: a bounced / mashed second A (or B) inside the guard is never the confirm's Okay (Cancel)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        press(v, PadInput.SLOT_FACE_RIGHT)
        v.update(doc(v, listOf(roll(5, bop = true, ask = "need"), roll(6)), confirm(5), hold = true), true)
        assertEquals("A / B inside the guard: no confirm answered", listOf("isell 51 roll need on 5"), v.rollSent)
        draw(v)
        assertTrue("the confirm still shows", has(v, "ask:5:ok"))
        later(RollCursor.GUARD_MS + 20); draw(v)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals("past the guard A = Okay: its pop-up's cell", "idlg 0 confirm ok", v.rollSent.last())
    }

    @Test fun aButtonHeldThroughTheFightsEndIsNoPressOfTheWindow() {
        val v = view(fight = true)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)
        draw(v)
        later(300)
        held(v, bit(PadInput.SLOT_FACE_LEFT))                                   // X held for the fight (the small panel reads nothing)
        fightState = false
        draw(v)                                                                 // the panel grows into the window
        held(v, bit(PadInput.SLOT_FACE_LEFT) or bit(PadInput.SLOT_FACE_RIGHT)) // B pressed mid-grow, X still held
        later(DialogView.GROW_MS + 40); draw(v)
        assertEquals("B mid-grow minimised nothing", DialogView.RollMode.FULL, v.rollMode())
        assertTrue("grown, nothing answered: both rolls still shown", has(v, "card:1") && has(v, "card:2"))
        held(v, bit(PadInput.SLOT_FACE_LEFT) or bit(PadInput.SLOT_FACE_RIGHT) or bit(PadInput.SLOT_FACE_BOTTOM))   // A pressed
        assertEquals("only A's edge was a press: Greed (the cursor's) on roll 1", listOf("isell 12 roll greed on 1"), v.rollSent)
    }

    @Test fun theSmallPanelStaysInsideAShortMinimapModuleAboveTheCastBar() {
        val v = view(fight = true)
        val short = RectF(624f, 425f, 1232f, 785f)                              // the map cut short by the tap-to-cast bar under it
        v.mapBox = { RectF(short) }
        v.update(doc(v, listOf(roll(1), roll(2), roll(3), roll(4))), true)
        draw(v)
        later(400); draw(v)
        assertTrue("every touch of the panel inside the module", hits(v).all { it.first.bottom <= short.bottom + 0.5f })
        assertFalse("a touch just under the module (the cast bar) reaches Home", tap(v, 900f, short.bottom + 30f))
    }

    @Test fun inAFightTheGamesFocusedBindConfirmTakesAAndBOnThePanelAlone() {
        val v = view(fight = true)
        v.update(doc(v, listOf(roll(5, bop = true, ask = "need"), roll(6)), confirm(5)), true)
        draw(v); later(400); draw(v)
        assertFalse("the panel still wants no controller", v.wantsPad())
        assertTrue("but the game's pop-up has the focus: A / B are its, read here", v.padTakes())
        assertTrue("no button on the panel: a tap opens the window", hits(v).none { it.second.startsWith("ask:") })
        held(v, bit(PadInput.SLOT_FACE_BOTTOM)); held(v, 0)
        assertTrue("A = the game's own Okay (its pop-up answers it): nothing tapped", v.rollSent.isEmpty())
    }

    /** review of 12-16 (Dialogs d41): a "held" the app can no longer vouch for never rolls through the cursor's cell - the add-on, its
     *  lease run out, may have given A back to the game's own roll frame (one press, two rolls) */
    @Test fun aStaleHeldWordIsNotTheCursorsPad() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), false)          // a document replayed from the backlog
        openFull(v)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertTrue("a replayed document's held: no roll", v.rollSent.isEmpty())
        assertEquals("the neutral line", "wait", v.hintsDrawn)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true, oldMs = 5_000L), true)   // live, but 5 s old and no lease tap of ours yet
        draw(v)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertTrue("an old held word with no unbroken lease taps behind it: no roll", v.rollSent.isEmpty())
        assertEquals("wait", v.hintsDrawn)
        // a fresh word: the cursor's again; our lease taps then keep it believed past the trust window, no new document needed
        val word = doc(v, listOf(roll(1), roll(2)), hold = true)
        v.update(word, true)
        draw(v)
        assertEquals("roll", v.hintsDrawn)
        // the same document again and again (the add-on writes no new one while nothing changes): each look taps the lease
        repeat(3) { later(DialogView.ROLLPAD_REFRESH_MS + 50); v.update(word, true); draw(v) }
        assertTrue("the document is older than the trust window now", DialogView.ROLLPAD_TRUST_MS < 3 * DialogView.ROLLPAD_REFRESH_MS)
        assertEquals("unbroken lease taps: still the cursor's", "roll", v.hintsDrawn)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals(listOf("isell 12 roll greed on 1"), v.rollSent)
        // the app stalls past the trust window (no tap): the add-on may have let go - not believed until a document written after
        later(DialogView.ROLLPAD_TRUST_MS + 600); draw(v)
        assertEquals("after a gap: the neutral line", "wait", v.hintsDrawn)
        later(RollCursor.GUARD_MS + 20)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals("after a gap: A rolls nothing", 1, v.rollSent.size)
        v.update(doc(v, listOf(roll(2)), hold = true), true)
        draw(v)
        assertEquals("a fresh word after the gap: the cursor's again", "roll", v.hintsDrawn)
    }

    /** review of 12-16 (the d35 complaint): on a stream every posted click can show the PC's cursor - the rolls hold's lease rides the
     *  one `stay` per drawn set (Dialogs d41), so `rollpad` is tapped only when its word must change, never as a refresh */
    @Test fun onTheDesktopRouteTheLeaseIsTheStayAndRollpadOnlyWhenTheWordChanges() {
        val v = view(fight = false)
        v.deskRoute = { true }
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true, stay = true), true)
        openFull(v)
        assertEquals("the stream's one sign for the drawn set: stay", "stay", v.lastSent)
        assertTrue("the add-on already says big window: no rollpad tap", v.rollPadSent.isEmpty())
        repeat(3) { later(DialogView.ROLLPAD_REFRESH_MS + 50); v.update(doc(v, listOf(roll(1), roll(2)), hold = true, stay = true), true); draw(v) }
        assertTrue("no periodic rollpad tap on a stream", v.rollPadSent.isEmpty())
        assertEquals("held (a live document): the cursor's", "roll", v.hintsDrawn)
        later(DialogView.ROLLPAD_TRUST_MS + 200); draw(v)
        assertEquals("on a stream the live document is enough (the stay holds the lease)", "roll", v.hintsDrawn)
        press(v, PadInput.SLOT_FACE_RIGHT)
        assertEquals("B: the pill", DialogView.RollMode.PILL, v.rollMode())
        assertEquals("the word changed: one tap, at once", listOf("off"), v.rollPadSent)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true, full = false, stay = true), true)
        repeat(2) { later(DialogView.ROLLPAD_REFRESH_MS + 50); draw(v) }
        assertEquals("the add-on agrees: no more taps", listOf("off"), v.rollPadSent)
        held(v, bit(PadInput.SLOT_FACE_BOTTOM)); held(v, 0)
        assertEquals("A on the pill: the window", DialogView.RollMode.FULL, v.rollMode())
        assertEquals("the word changed again: one tap, at once", listOf("off", "on"), v.rollPadSent)
        assertTrue("nothing rolled", v.rollSent.isEmpty())
    }

    /** review of 12-16 (Dialogs d42): "held" alone is not enough - the document must say the rolls hold IS the capture's holder
     *  (who = "rolls"). A room that pushed it aside, a fight's start or the pause wheel over it: A never rolls through the cursor */
    @Test fun heldWithoutTheRollsHoldAsHolderIsNotTheCursorsPad() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true, who = null), true)           // an add-on's held with no word on who holds
        openFull(v)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertTrue("held but no who: no roll", v.rollSent.isEmpty())
        assertEquals("the neutral line", "wait", v.hintsDrawn)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true, who = "radial"), true)       // the pause wheel holds over the rolls hold
        draw(v)
        later(RollCursor.GUARD_MS + 20)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertTrue("the pause wheel holds: no roll", v.rollSent.isEmpty())
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)                       // the rolls hold is the holder again
        draw(v)
        assertEquals("the cursor's again", "roll", v.hintsDrawn)
        later(RollCursor.GUARD_MS + 20)
        press(v, PadInput.SLOT_FACE_BOTTOM)
        assertEquals(listOf("isell 12 roll greed on 1"), v.rollSent)
    }

    /** review of 12-16 (the D-pad gap): B's minimise and the pill's A tell the add-on at once, not up to a second later */
    @Test fun minimiseAndThePillsATapRollpadAtOnce() {
        val v = view(fight = false)
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true), true)
        openFull(v)
        val n0 = v.rollPadSent.size
        press(v, PadInput.SLOT_FACE_RIGHT)
        assertEquals(DialogView.RollMode.PILL, v.rollMode())
        assertEquals("B: `rollpad off` in the same moment", listOf("off"), v.rollPadSent.drop(n0))
        v.update(doc(v, listOf(roll(1), roll(2)), hold = true, full = false), true)
        held(v, bit(PadInput.SLOT_FACE_BOTTOM)); held(v, 0)
        assertEquals(DialogView.RollMode.FULL, v.rollMode())
        assertEquals("the pill's A: `rollpad on` in the same moment", listOf("off", "on"), v.rollPadSent.drop(n0))
    }
}
