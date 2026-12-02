package com.jrees.wowcompanion.fork

import com.jrees.wowcompanion.PadAtGame
import com.jrees.wowcompanion.SingleScreen
import com.jrees.wowcompanion.fork.KeysPlate.Verdict
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE STUCK KEYS' PLATE ONLY WHEN THE GAME REALLY IS NOT GETTING THE PAD (the owner, 2026-12-01, test build 1552: "Tap the game for the
 * controller" "isnt even correct half the time"). Up to 1552 it came on a timer after Android's top-resumed answer (or a replay of the
 * last one) whatever happened meanwhile; [KeysPlate.decide] now looks again at the plate's time, and a controller press at the game's
 * handler ([PadAtGame]) is the proof that the game has the pad. One test per false positive that is fixed.
 */
class KeysPlateTest {
    @After fun down() = PadAtGame.reset()

    private val t0 = 100_000L
    private val due = SingleScreen.KEYS_BACK_MS + SingleScreen.KEYS_STUCK_MS
    /** the true stuck case at its time: single screen mode, the game up and showing, away by Android's answer, no press since */
    private val stuck = KeysPlate.Look(single = true, gameOn = true, running = true, hidden = false, finishing = false, topUp = true,
        typing = false, keysPaused = false, away = true, top = false, awayAt = t0, padAt = PadAtGame.NEVER, lagMs = 3L, now = t0 + due)

    private fun no(l: KeysPlate.Look): String = (KeysPlate.decide(l) as? Verdict.No)?.why ?: error("not a No: ${KeysPlate.decide(l)}")

    @Test fun theRealStuckCaseShowsAtItsTime() {
        val v = KeysPlate.decide(stuck)
        assertTrue(v.toString(), v is Verdict.Show)
        assertTrue(v.why.contains("no controller press reached the game in 1900 ms"))
        assertEquals("the timings kept", 1_900L, KeysPlate.DUE_MS)
    }

    @Test fun beforeItsTimeItWaits() {
        val v = KeysPlate.decide(stuck.copy(now = t0 + 1_000))
        assertEquals(Verdict.Wait(900L, "not yet (key lag 3 ms)"), v)
    }

    /** the false positive the owner saw: Android's answer said away, the presses still reached the game (or the answer was out of date) */
    @Test fun aPressAtTheGameAfterTheAwayMeansNoPlate() {
        assertEquals("a controller press reached the game 400 ms ago", no(stuck.copy(padAt = t0 + 1_500)))
        // a press already on its way when the answer came is no proof either way (different paths): the plate by the normal rules
        assertTrue(KeysPlate.decide(stuck.copy(padAt = t0 + 100)) is Verdict.Show)
        assertTrue("a press before the away: no proof", KeysPlate.decide(stuck.copy(padAt = t0 - 5_000)) is Verdict.Show)
        assertTrue(KeysPlate.proof(t0, t0 + KeysPlate.PROOF_AFTER_MS)); assertFalse(KeysPlate.proof(t0, t0 + KeysPlate.PROOF_AFTER_MS - 1))
    }

    /** WCKEY keylag 505 ms (a stuck accessibility key filter): a press pressed before the plate's time arrives after it */
    @Test fun aSlowKeyPathPushesThePlateBack() {
        val slow = stuck.copy(lagMs = 505L)
        assertEquals(Verdict.Wait(505L, "not yet (key lag 505 ms)"), KeysPlate.decide(slow))
        assertTrue(KeysPlate.decide(slow.copy(now = t0 + due + 505)) is Verdict.Show)
        assertEquals("a fast path adds nothing", 0L, KeysPlate.lagSlack(40L))
        assertEquals("capped", KeysPlate.LAG_MAX_MS, KeysPlate.lagSlack(9_000L))
    }

    /** what the start looked at, looked at again at the plate's time (each began after the away in 1552 and still got the plate) */
    @Test fun thePlateTimeLooksAgain() {
        assertEquals("a field of ours types (it holds the keys on purpose)", no(stuck.copy(typing = true)))
        assertEquals("our activity on the other screen holds the keys", no(stuck.copy(keysPaused = true)))
        assertEquals("the game is not up", no(stuck.copy(gameOn = false)))
        assertEquals("the launcher is away", no(stuck.copy(hidden = true)))
        assertEquals("the launcher is away", no(stuck.copy(finishing = true)))
        assertEquals("the top window is not up", no(stuck.copy(topUp = false)))
        assertEquals("two screens", no(stuck.copy(single = false)))
        assertEquals("Android's answer: the game's activity is the top one", no(stuck.copy(top = true)))
        assertEquals("the keys are not away", no(stuck.copy(away = false)))
    }

    @Test fun pressesNotReleasesAreTheProof() {
        assertTrue(PadAtGame.proof(android.view.KeyEvent.ACTION_DOWN, canceled = false))
        assertFalse("a cancelled down is the keys moving away", PadAtGame.proof(android.view.KeyEvent.ACTION_DOWN, canceled = true))
        assertFalse("a real up comes to the old window even after the keys moved", PadAtGame.proof(android.view.KeyEvent.ACTION_UP, canceled = false))
    }

    @Test fun theListenerIsToldByAPostAtMostEvery200Ms() {
        val posted = ArrayList<Runnable>()
        PadAtGame.post = { r -> posted += r }
        var told = 0
        PadAtGame.note(1_000L, 7L)
        assertEquals("no listener: nothing posted", 0, posted.size)
        assertEquals(1_000L, PadAtGame.lastAt); assertEquals(7L, PadAtGame.lastLagMs)
        PadAtGame.listener = { told++ }
        PadAtGame.note(2_000L, 505L); PadAtGame.note(2_100L, -1L); PadAtGame.note(2_250L, 9L)
        assertEquals(2, posted.size)
        assertEquals("never inside the key path", 0, told)
        posted.forEach { it.run() }
        assertEquals(2, told)
        assertEquals(2_250L, PadAtGame.lastAt); assertEquals(9L, PadAtGame.lastLagMs)
        PadAtGame.note(2_400L, -1L)
        assertEquals("a stick move keeps the last press's lag", 9L, PadAtGame.lastLagMs)
    }

    /** the routes: the launcher's game handlers feed the proof; DsForeverScreen asks KeysPlate and logs every show and clear */
    @Test fun theRoutesInTheSources() {
        val x = listOf("../app/src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt", "app/src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt")
            .map { java.io.File(it) }.first { it.canRead() }.readText()
        assertTrue(x.contains("if (isGamepad) com.jrees.wowcompanion.PadAtGame.key(it.event)"))
        assertTrue(x.contains("if (isGamepad) it.event?.let { e -> com.jrees.wowcompanion.PadAtGame.motion(e) }"))
        // before any hold of ours (the pop-ups', the rooms' bumpers): a held press still reached the launcher, the window with the keys
        assertTrue(x.indexOf("PadAtGame.key(it.event)") < x.indexOf("PopupHold.holdsKey("))
        val src = listOf("src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt", "dsforever/src/main/java/com/jrees/wowcompanion/fork/DsForeverScreen.kt")
            .map { java.io.File(it) }.first { it.canRead() }.readText()
        assertTrue(src.contains("val v = KeysPlate.decide(KeysPlate.Look("))
        assertTrue(src.contains("Log.i(TAG, \"keys: stuck plate shown (\${v.why})\")"))
        assertTrue(src.contains("Log.i(TAG, \"keys: stuck plate cleared (\${why ?: \"the away ended\"})\")"))
        assertTrue(src.contains("Log.i(TAG, \"keys: stuck plate cleared (\$why)\")"))
        assertTrue(src.contains("Log.i(TAG, \"keys: no stuck plate (\${v.why})\")"))
    }
}
