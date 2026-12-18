package com.jrees.wowcompanion

import com.jrees.wowcompanion.AddonSilence.StartMode as S
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE 711 (1.0.59: "gives tip about enabling DS Forever addons that are already enables"): a slow Enter World load. Past the login
 * screen at 17:51:21, the game's memory climbing for 2 minutes, the add-ons on and loaded but their first documents still in the
 * game's 48 KiB log buffer - the start screen said "the add-ons aren't running" at 17:52:44 (83 s after the sign-in), and the player
 * restarted the game. Now the start screen's word wants the memory steady (AddonSilence.WorldByMemory, GamePageOut.Trend's rule) and
 * the silence as long as the SAY line waits (Watch.due). This replays that timeline, and a genuine add-ons-off world (its memory up
 * and down a little) to show the real word still comes. The host's own step (CompanionHost.startAddonsStep) in [mode].
 */
class AddonsSlowWorldLoadTest {
    private val host = 1_000_000L
    private val run = 1_010_000L                      // 17:50:40 the game's start
    private val past = run + 41_000L                  // 17:51:21 past the login screen
    private val line = AddonSilence.WORLD_LINE

    /** CompanionHost.startAddonsStep's call: a word already on show stays on the memory's height alone */
    private fun mode(w: AddonSilence.Watch, m: AddonSilence.WorldByMemory, now: Long, shown: Boolean): S =
        AddonSilence.startMode(line, rowUp = false, signedIn = true, downloading = false, silent = w.silent,
            inWorld = if (shown) m.high else m.inWorld, trafficQuiet = false, shown = shown, due = w.due(now))

    @Test fun theSlowWorldLoadOf711GetsNoAddonsWord() {
        val w = AddonSilence.Watch(host)
        val m = AddonSilence.WorldByMemory()
        w.tick(run + 1_000, true, run, 0L)
        w.tick(past + 1_000, true, run, past)
        assertEquals(AddonSilence.Watch.Clock.PAST_LOGIN, w.clock)
        // MemWatch's 30 s samples from the sign-in: Enter World pressed at once, 2.5 GB passed ~50 s in, still climbing at 2 minutes
        val climb = listOf(1_700L, 2_200L, 2_700L, 3_150L, 3_600L, 4_000L)
        var oldRule = false
        for ((i, mb) in climb.withIndex()) {
            val at = past + i * 30_000L + 1_000L
            m.sample(mb, at)
            w.tick(at, true, run, past)
            if (m.high && w.silent) oldRule = true                 // what 1.0.59 read as "in the world"
            assertFalse("still climbing at ${(at - past) / 1000} s: not the world", m.inWorld)
            assertEquals("${(at - past) / 1000} s past the login screen, still loading", S.KEEP, mode(w, m, at, shown = false))
        }
        assertTrue("the replay reaches the old false word (high for 30 s, silent)", oldRule)
        // 17:52:44, the old word's moment (83 s in): neither steady nor due
        val tip = past + 83_000L
        assertFalse(w.due(tip))
        assertEquals(S.KEEP, mode(w, m, tip, shown = false))
        // 17:53:30: the first documents flush with the logout's bye - a word: the start screen's word never came
        w.word(past + 129_000L)
        assertFalse(w.silent)
        assertEquals(S.KEEP, mode(w, m, past + 130_000L, shown = false))
    }

    @Test fun aLoadThatPausesBeforeTwoMinutesStillGetsNoWord() {
        // the climb stops for one sample (steady, high for 30 s) only 70 s past the login screen: the SAY line's wait still holds it
        val w = AddonSilence.Watch(host)
        val m = AddonSilence.WorldByMemory()
        w.tick(past + 1_000, true, run, past)
        m.sample(2_600, past + 40_000L); m.sample(2_620, past + 70_000L)
        w.tick(past + 70_000L, true, run, past)
        assertTrue(m.inWorld)
        assertFalse("70 s of silence is not the SAY line's 2 minutes", w.due(past + 70_000L))
        assertEquals(S.KEEP, mode(w, m, past + 70_000L, shown = false))
    }

    @Test fun addonsReallyOffInABusyWorldStillGetTheirWord() {
        // the add-ons switched off at character select: the world loads, its memory settles at ~4.6 GB and moves up and down after
        val w = AddonSilence.Watch(host)
        val m = AddonSilence.WorldByMemory()
        w.tick(past + 1_000, true, run, past)
        val samples = listOf(2_000L, 3_200L, 4_400L, 4_600L, 4_640L, 4_590L, 4_700L, 4_650L)
        var first = -1L
        var shown = false
        for ((i, mb) in samples.withIndex()) {
            val at = past + i * 30_000L + 1_000L
            m.sample(mb, at)
            w.tick(at, true, run, past)
            val s = mode(w, m, at, shown)
            if (s == S.ADDONS && first < 0L) first = at - past
            if (shown) assertEquals("a word on show stays through a busy world's rise ($mb MB)", S.ADDONS, s)
            shown = s == S.ADDONS
        }
        // the memory steady from 4.6 GB (90 s) on, the word once the silence is 2 minutes old (the SAY line's moment)
        assertTrue("the word came", first >= 0L)
        assertTrue("not before the SAY line's wait: ${first / 1000} s", first >= AddonSilence.AFTER_MS)
        assertTrue("and not much after it: ${first / 1000} s", first <= AddonSilence.AFTER_MS + 30_000L)
        // a 150 MB rise in one sample reads as climbing again: a NEW word would wait, the one on show stays
        m.sample(4_800, past + 300_000L)
        assertFalse(m.inWorld); assertTrue(m.high)
        assertEquals(S.KEEP, mode(w, m, past + 300_000L, shown = false))
        assertEquals(S.ADDONS, mode(w, m, past + 300_000L, shown = true))
        // the add-ons speak: the word goes
        w.word(past + 310_000L)
        assertEquals(S.KEEP, mode(w, m, past + 311_000L, shown = true))
    }

    @Test fun aByeWithNoHelloIsDueAtOnce() {
        // the Disable + ReloadUI case in the world: the SAY line comes at once after the bye's 30 s, so may the start screen's word
        val w = AddonSilence.Watch(host)
        w.tick(run, true, run, 0L)
        w.word(run + 200_000)
        val bye = run + 300_000
        w.word(bye); w.bye(bye)
        w.tick(bye + AddonSilence.BYE_HELLO_MS, true, run, 0L)
        assertEquals(AddonSilence.Watch.Clock.BYE, w.clock)
        assertTrue(w.due(bye + AddonSilence.BYE_HELLO_MS))
    }
}
