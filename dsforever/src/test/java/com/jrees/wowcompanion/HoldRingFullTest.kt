package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * fix/hold-ring-full (test 1668; the user on 1667, 2026-12-14: "the charging effect does not go 100% around the icon, it stops short",
 * "the charging hold effect is missing on the B button"; as on 1636: "the highlight doesnt go around the full circle it stops just short
 * at lik 90% visually"). The game's clock simulated frame by frame - the keep's frame up to a frame after the press, the clock's first
 * look anywhere in its 0.2 s phase, each later look on the first frame past 0.2 s, the add-on's words over the log (a frame, 150 ms,
 * 300 ms), the router counting the looks made before the frame that reads the up - for Short / Normal / Long at 60, 30, 15 and the Thor's
 * 7.5 fps (134 ms frames), and checks:
 *  - held on: the hold casts, NO LATER than before (1667's fire: the need-th look's word or F, whichever first), and the ring is full
 *    exactly then - filling every frame to it (no plateau short of full), then the complete ring stays still for HoldCast.FIRE_HOLD_MS;
 *  - let go at any moment: ring full -> the hold, always; ring not full -> the tap, but for an up let go after the need-th look and
 *    before the ring could know it - a window inside 1667's own (its ring was not full until the word or F either) and never longer;
 *  - B (bound, its hold Back): the same ring, full where letting go surely runs Back, charged until B's own fire (F, unchanged), and
 *    no ring at all when B's Back is on a double tap (the watch's generic double tap check, from the holdmap's own md);
 *  - the 1668 review: no fire before F without the need-th look's word (F keeps its slack for a long frame in the hold).
 */
class HoldRingFullTest {
    private class Run(val hold: Boolean, val gameUp: Long, val fire: Long, val ringFull: Long, val needLook: Long, val oldFull: Long,
                      val plateau: Long, val beat: Long, val fullAtRel: Boolean)

    private val press = 1_000L

    /**
     * One press at [press] (the launcher's write and the band's reading: the same moment) of A (or B: [b]) held until [rel] (Long.MAX =
     * held on). [k] the keep's frame after the press (1..f), [j1] the frame of the clock's first look after it, [lag] the words' trip
     */
    private fun run(n: Int, f: Int, k: Long, j1: Int, lag: Long, rel: Long, b: Boolean = false, hitch: Long = 0L): Run {
        val ctl = if (b) HoldRelease.B else HoldRelease.A
        val pos = if (b) 7 else 8
        val key = if (b) "PAD2" else "PAD1"
        val bit = HoldRelease.bitOf(ctl)
        val e = HoldRelease().apply { cn = n; ft = f; looksSaid = true }
        val w = HoldCast.Watch({ n }, { f }, { 0L }, { true }, { e.waitsPos(it) }, { true }, { error("the sim gives every word its time") })
            .apply { map = setOf(HoldCast.key(0, pos)) }
        val g0 = press + k
        // the game's frames: every f ms from the keep's - the 1668 review: the one in which the second look falls due [hitch] ms longer
        // (a long frame: that look, and every one after it, comes that much later)
        val hIdx = j1 + (200 + f - 1) / f - 1
        fun frame(i: Int): Long = g0 + i * f + (if (i > hIdx) hitch else 0L)
        val looks = ArrayList<Long>()
        looks += frame(j1)
        while (looks.size < n) { val prev = looks.last(); var i = 0; while (frame(i) < prev + 200) i++; looks += frame(i) }
        val tn = looks[n - 1]
        val words = sortedMapOf<Long, MutableList<(Long) -> Unit>>()
        fun at(t: Long, fn: (Long) -> Unit) { words.getOrPut(t) { ArrayList() }.add(fn) }
        at(g0 + lag) { t -> e.keep(key, pos, 0, n, t) }
        at(looks[0] + lag) { t -> e.look(key, pos, looks[0] - g0, t)?.let { w.look(pos, it, t) } }
        at(tn + lag) { t -> w.ready(pos, t); e.ready(key, pos, t) }
        e.edge(ctl, true, press); w.press(pos, 0, press)
        val fF = press + HoldRelease.fireMs(n, f)
        var gameUp = -1L; var fire = -1L; var ringFull = -1L; var released = false; var fullAtRel = false
        var lastC = -1f; var lastRise = -1L; var plateau = 0L; var beat = 0L
        var t = press
        while (t < press + 4_000L) {
            words[t]?.forEach { it(t) }
            if (t >= e.nextWorkAt()) e.due(t)
            if (fire < 0L && e.forcedMask and bit != 0) { fire = t; w.fired(pos, t) }
            val c = w.charge(pos, t)
            if (ringFull < 0L && c >= 1f) ringFull = t
            // the ring's steady fill: never back, never still for long before it is full
            if (ringFull < 0L && c >= 0f) {
                assertTrue("n=$n f=$f: the ring never goes back ($lastC -> $c at +${t - press})", c >= lastC - 1e-6f)
                if (c > lastC + 1e-6f || lastRise < 0L) lastRise = t
                plateau = maxOf(plateau, t - lastRise)
            }
            if (c >= 0f) lastC = c
            if (fire >= 0L && w.flashAlpha(pos, t) >= 1f && w.charge(pos, t) >= 1f) beat = maxOf(beat, t - fire + 1)
            if (!released && t >= rel) {
                released = true
                fullAtRel = w.charge(pos, t) >= 1f
                e.edge(ctl, false, t); w.release(pos, t)
            }
            val gameDown = (if (released) false else true) && e.forcedMask and bit == 0 || e.keptMask and bit != 0
            if (gameUp < 0L && !gameDown) gameUp = t
            if (gameUp >= 0L && t > maxOf(gameUp, ringFull) + HoldCast.FIRE_FLASH_MS + 10) break
            t++
        }
        var ri = 0; while (frame(ri) <= gameUp) ri++
        val read = frame(ri)                                             // the frame that reads the up
        val hold = looks.count { it < read } >= n
        val oldFull = minOf(tn + lag, fF)                                // 1667: full (and the fire) at the need-th look's word, or F
        return Run(hold, gameUp, fire, ringFull, tn, oldFull, plateau, beat, fullAtRel)
    }

    private val cases = listOf(2 to 17, 3 to 17, 4 to 17, 2 to 33, 3 to 33, 3 to 67, 2 to 134, 3 to 134, 4 to 134)
    private fun lags(f: Int) = listOf(f + 5L, 150L, 300L)
    private fun keeps(f: Int) = listOf(1L, (f / 2).toLong().coerceAtLeast(1L), f.toLong())
    private fun firsts(f: Int) = 0..((200 + f - 1) / f)

    @Test fun heldOnTheRingIsFullAtTheCastNoLaterThanBeforeAndThenStaysStill() {
        val rows = ArrayList<String>()
        for ((n, f) in cases) {
            var worstPlateau = 0L; var gain = 0L; var gainN = 0; var lateN = 0; var minBeat = Long.MAX_VALUE
            for (lag in lags(f)) for (k in keeps(f)) for (j1 in firsts(f)) {
                val r = run(n, f, k, j1, lag, Long.MAX_VALUE)
                val tag = "n=$n f=$f lag=$lag k=$k j1=$j1"
                assertTrue("$tag: held on, the hold", r.hold)
                assertTrue("$tag: the fire no later than 1667's (${r.fire - press} vs ${r.oldFull - press})", r.fire in 0L..r.oldFull)
                assertEquals("$tag: the ring full exactly at the fire", r.fire, r.ringFull)
                assertTrue("$tag: no plateau short of full (${r.plateau} ms still)", r.plateau <= 2)
                assertTrue("$tag: the complete ring held still for FIRE_HOLD_MS (${r.beat})", r.beat >= HoldCast.FIRE_HOLD_MS)
                worstPlateau = maxOf(worstPlateau, r.plateau); gain += r.oldFull - r.fire; gainN++
                if (r.fire < r.oldFull) lateN++
                minBeat = minOf(minBeat, r.beat)
            }
            rows += "n=$n ft=$f: full = the fire, ${gain / gainN} ms sooner than 1667 on average ($lateN of $gainN sooner, none later); still at most $worstPlateau ms before full; the complete ring still for $minBeat ms"
        }
        println(rows.joinToString("\n"))
    }

    @Test fun letGoFullIsTheHoldNotFullIsTheTapBut1667sOwnWindow() {
        val bad = ArrayList<String>(); val rows = ArrayList<String>()
        for ((n, f) in cases) {
            var win = 0L; var oldWin = 0L
            for (lag in lags(f)) for (k in listOf(1L, f.toLong())) for (j1 in firsts(f)) {
                val held = run(n, f, k, j1, lag, Long.MAX_VALUE)
                win = maxOf(win, held.ringFull - held.needLook); oldWin = maxOf(oldWin, held.oldFull - held.needLook)
                for (rel in (press + HoldCast.RING_DELAY_MS)..(held.ringFull + 60L) step 5L) {
                    val r = run(n, f, k, j1, lag, rel)
                    val tag = "n=$n f=$f lag=$lag k=$k j1=$j1 rel=+${rel - press}"
                    if (r.fullAtRel && !r.hold) bad += "$tag: ring FULL -> tap"
                    // not full and the hold: only after the need-th look, where 1667's ring was not full either
                    if (!r.fullAtRel && r.hold && !(rel >= held.needLook - f && rel < held.oldFull)) bad += "$tag: ring not full -> HOLD outside 1667's window"
                }
            }
            rows += "n=$n ft=$f: ring full at most $win ms after the need-th look (1667: $oldWin ms)"
        }
        println(rows.joinToString("\n"))
        assertTrue("${bad.size} disagreements, e.g.\n" + bad.take(8).joinToString("\n"), bad.isEmpty())
    }

    @Test fun bsRingFillsToTheSurePointStaysChargedAndBsOwnFireIsUntouched() {
        for ((n, f) in listOf(3 to 17, 2 to 134, 3 to 134)) for (lag in lags(f)) for (j1 in firsts(f)) {
            val tag = "B n=$n f=$f lag=$lag j1=$j1"
            val held = run(n, f, f.toLong(), j1, lag, Long.MAX_VALUE, b = true)
            assertTrue("$tag: held on, Back", held.hold)
            assertEquals("$tag: B's own fire stays at F", press + HoldRelease.fireMs(n, f), held.fire)
            assertTrue("$tag: its ring full no later than the fire (${held.ringFull - press})", held.ringFull in 0L..held.fire)
            assertTrue("$tag: filling steadily (${held.plateau} ms still)", held.plateau <= 2)
            for (rel in (press + HoldCast.RING_DELAY_MS)..(held.fire + 30L) step 7L) {
                val r = run(n, f, f.toLong(), j1, lag, rel, b = true)
                assertTrue("$tag rel=+${rel - press}: ring full -> Back", !r.fullAtRel || r.hold)
                assertTrue("$tag rel=+${rel - press}: not full -> the tap (but after the need-th look)", r.fullAtRel || !r.hold || rel >= held.needLook - f)
            }
        }
    }

    @Test fun theLookWordNeverMovesAFireBeforeF() {
        // the 1668 review: the first look's word paces the ring to F and leaves every fire where it was (F; the need-th look's own
        // word, [HoldRelease.ready], is the only earlier one) - an earlier fire at the need-th look's computed latest time dropped F's
        // slack for a long frame (a full ring and the casting look over a TAP)
        val e = HoldRelease().apply { cn = 3; ft = 17; looksSaid = true }
        e.edge(HoldRelease.B, true, 1_000)
        assertTrue(e.keep("PAD2", 7, 0, 3, 1_030))
        val f0 = e.fireAtOf(HoldRelease.B)
        val fB = e.look("PAD2", 7, 60, 1_090)
        assertEquals("B: the ring's pace is F", HoldRelease.fireMs(3, 17), fB)
        assertEquals("... and its fire where it was (F)", f0, e.fireAtOf(HoldRelease.B))
        for (dt in listOf(0L, 60L, 150L, 216L)) {
            val a = HoldRelease().apply { cn = 3; ft = 17; looksSaid = true }
            a.edge(HoldRelease.A, true, 1_000); a.keep("PAD1", 8, 0, 3, 1_030)
            assertEquals("A (dt $dt): the ring's pace is F", HoldRelease.fireMs(3, 17), a.look("PAD1", 8, dt, 1_090))
            assertEquals("... and A fires at F, never sooner without the need-th look's word", 1_000L + HoldRelease.fireMs(3, 17), a.fireAtOf(HoldRelease.A))
        }
    }

    @Test fun aLongFrameInTheHoldStillGivesTheHoldWhereTheRingIsFull() {
        // the 1668 review's case: Normal at the Thor's 134 ms frames, the first look 60 ms from the keep would put the need-th look's
        // latest time at 872 ms; one long frame after the first look puts the third look past it. F (1146 ms) still waits for it: the
        // ring full (and the casting look) only where the hold is sure, held on or let go
        var past = 0
        for ((n, f, h) in listOf(Triple(3, 134, 200L), Triple(3, 134, 150L), Triple(2, 134, 150L), Triple(3, 17, 60L), Triple(3, 17, 120L), Triple(4, 33, 80L)))
            for (lag in lags(f)) for (j1 in firsts(f)) {
                val k = f.toLong()
                val fF = press + HoldRelease.fireMs(n, f)
                val held = run(n, f, k, j1, lag, Long.MAX_VALUE, hitch = h)
                if (held.needLook + f > fF) continue                     // past F's own slack too (no fire point can know it)
                val dt = j1 * f.toLong()                                 // the first look's time from the keep
                if (held.needLook > press + f + dt + (n - 1) * (200 + f)) past++
                val tag = "n=$n f=$f hitch=$h lag=$lag j1=$j1"
                assertTrue("$tag: held on, the hold (need-th look +${held.needLook - press}, fire +${held.fire - press})", held.hold)
                for (rel in (press + HoldCast.RING_DELAY_MS)..(held.ringFull + 40L) step 9L) {
                    val r = run(n, f, k, j1, lag, rel, hitch = h)
                    assertTrue("$tag rel=+${rel - press}: ring full -> the hold", !r.fullAtRel || r.hold)
                }
            }
        assertTrue("the long frames put the need-th look past its computed latest time ($past cases)", past > 0)
    }

    @Test fun bsBackOnADoubleTapDrawsNoRing() {
        // the 1668 review: through the holdmap's own md (PadMap m242: "bare:7" d 1) - parseModes used to drop every B entry
        val md = HoldCast.parseModes(org.json.JSONObject("""{"type":"holdmap","on":true,"b":"bare:7","md":{"bare:7":{"p":1,"d":1,"w":300}}}"""))
        val w = HoldCast.Watch({ 3 }, { 17 }, { 0L }, { true }, { false }, { true }, { 0L }).apply {
            map = setOf(HoldCast.key(0, 7))
            modes = md
        }
        w.press(7, 0, 1_000)
        for (t in 1_000L..2_000L step 25L) assertEquals("B's Back on a double tap: no ring at +${t - 1_000}", -1f, w.charge(7, t), 0f)
        w.release(7, 2_000)
        w.modes = emptyMap()
        w.press(7, 0, 3_000)
        assertTrue("on hold again: its ring", w.charge(7, 3_300) in 0f..1f)
    }

    @Test fun aReleaseBeforeFIsNeverSureByItself() {
        // the 1668 review: a word that paces the ring short of F (none now does) never makes an earlier release "sure" (its takeover - and
        // B's ghosting of another button's - starts only from F or the add-on's own word)
        val w = HoldCast.Watch({ 3 }, { 17 }, { 0L }, { true }, { false }, { true }, { 0L }).apply { map = setOf(HoldCast.key(0, 7), HoldCast.key(0, 8)) }
        var fired = 0
        w.onFire = { _, _ -> fired++ }
        val f = HoldRelease.fireMs(3, 17)
        for (pos in listOf(7, 8)) {
            w.press(pos, 0, 1_000)
            w.look(pos, 500L, 1_100)
            assertTrue("pos $pos: let go at +600 (short of F $f) is no sure release", !w.release(pos, 1_600))
            w.press(pos, 0, 3_000)
            assertTrue("pos $pos: let go at F, sure", w.release(pos, 3_000 + f))
        }
        assertEquals(2, fired)
    }
}
