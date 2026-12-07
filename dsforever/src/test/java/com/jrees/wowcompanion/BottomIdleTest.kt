package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.PriorityQueue

/**
 * fix/bottom-idle (the 1585 lab on the Thor, 2026-12-05: the bottom screen drew ~300 frames per 5 s in the world with nothing moving):
 * nothing on the bottom screen asks for a frame while nothing changes, and an animation asks for every vsync until its end, then stops
 * (the user's rule: never throttled). Off-device: the pure parts (BottomFrames, RedrawLater, ArrowRest, CoverWatch, FramePace's
 * unpaced views) and the wiring in the views' sources.
 */
class BottomIdleTest {
    @After fun tearDown() { BottomFrames.reset(); FramePace.reset() }

    /** a tiny main thread: posted runnables at their times (ms) */
    private class Clock {
        var now = 0L
        private var seq = 0
        private val q = PriorityQueue<Triple<Long, Int, Runnable>>(compareBy({ it.first }, { it.second }))
        fun post(r: Runnable, ms: Long) { q.add(Triple(now + ms, seq++, r)) }
        fun remove(r: Runnable) { q.removeIf { it.third === r } }
        val pending: Int get() = q.size
        /** run everything due up to [until]; [vsync] draws a dirty view at each 16 ms tick */
        fun run(until: Long, vsync: () -> Unit = {}) {
            var nextV = (now / 16 + 1) * 16
            while (true) {
                val pt = q.peek()?.first
                if (pt != null && pt <= nextV && pt <= until) { now = pt; q.poll()!!.third.run(); continue }
                if (nextV > until) break
                now = nextV; nextV += 16; vsync()
            }
            now = until
        }
    }

    // ---------------------------------------------------------------- the lab's split

    @Test fun theLabSplitsAnimatingFromIdleFrames() {
        BottomFrames.on = true
        BottomFrames.ask("MapView"); BottomFrames.drawn()                     // the arrow glides
        BottomFrames.ask("MapView"); BottomFrames.ask("Strip"); BottomFrames.ask("Strip"); BottomFrames.drawn()
        BottomFrames.poke("HomeView"); BottomFrames.drawn()                   // a document's redraw
        BottomFrames.drawn()                                                  // a draw nobody hooked asked for
        assertEquals(2, BottomFrames.animFrames())
        assertEquals(2, BottomFrames.idleFrames())
        assertEquals("bottom split anim 2 (MapView 2, Strip 1), idle 2 (HomeView 1, other 1)", BottomFrames.part())
        assertEquals("cleared per sample", "bottom split anim 0, idle 0", BottomFrames.part())
    }

    @Test fun theLabCountsNothingInAReleaseBuild() {
        BottomFrames.on = false
        BottomFrames.ask("MapView"); BottomFrames.drawn()
        assertEquals(0, BottomFrames.animFrames() + BottomFrames.idleFrames())
    }

    // ---------------------------------------------------------------- one timed redraw per view

    /**
     * Home's buffs: the onDraw asks to be drawn again in 1 s (the times count down) and documents redraw the view 5 times a second
     * between. postInvalidateDelayed (one chain per draw, never ending) against RedrawLater (one pending redraw).
     */
    private fun countdownDraws(slot: Boolean, seconds: Int): Pair<Int, Int> {
        val clk = Clock()
        var dirty = false
        var draws = 0
        var perSecondLast = 0
        val s = RedrawLater.Slot({ clk.now }, clk::post, clk::remove) { dirty = true }
        val onDraw = { if (slot) s.at(1000L) else clk.post(Runnable { dirty = true }, 1000L) }
        // the documents: a redraw every 200 ms, 37 ms off the countdown's beat
        fun doc() { dirty = true; clk.post(Runnable { doc() }, 200L) }
        clk.post(Runnable { doc() }, 37L)
        for (sec in 0 until seconds) {
            val before = draws
            clk.run(clk.now + 1000L) { if (dirty) { dirty = false; draws++; onDraw() } }
            perSecondLast = draws - before
        }
        return draws to perSecondLast
    }

    @Test fun aCountdownBesideDocumentsNoLongerGathersChains() {
        val (oldAll, oldLast) = countdownDraws(slot = false, seconds = 30)
        val (newAll, newLast) = countdownDraws(slot = true, seconds = 30)
        println("countdown + 5 documents/s, 30 s: postInvalidateDelayed $oldAll draws (the last second $oldLast), RedrawLater $newAll (the last second $newLast)")
        assertTrue("the old way gathers chains toward every vsync ($oldLast in the last second)", oldLast > 30)
        assertTrue("one pending redraw: the documents' 5 plus the count's 1 at most ($newLast)", newLast <= 6)
    }

    @Test fun theShortestAskOfADrawStandsAndALaterOneIsCovered() {
        val clk = Clock()
        var drawn = 0
        val s = RedrawLater.Slot({ clk.now }, clk::post, clk::remove) { drawn++ }
        s.at(1000L); s.at(16L); s.at(250L)                                    // one draw: a countdown, a flash, a cooldown
        assertEquals("one pending", 1, clk.pending)
        clk.run(20L)
        assertEquals("the flash's frame", 1, drawn)
        assertFalse(s.pending)
        s.at(500L); s.at(900L)
        assertEquals(1, clk.pending)
        clk.run(clk.now + 600L)
        assertEquals(2, drawn)
    }

    @Test fun aLostRedrawNeverBlocksTheView() {
        var t = 0L
        var posted = 0
        val s = RedrawLater.Slot({ t }, { _, _ -> posted++ }, { }, { })       // the queue drops every post (a detached view)
        s.at(100L); assertEquals(1, posted)
        t = 150L; s.at(100L); assertEquals("the first still stands", 1, posted)
        t = 100L + RedrawLater.LOST_MS; s.at(100L); assertEquals("lost: asked again", 2, posted)
    }

    @Test fun nothingAskedNothingDrawn() {
        val clk = Clock()
        var drawn = 0
        RedrawLater.Slot({ clk.now }, clk::post, clk::remove) { drawn++ }
        clk.run(10_000L)
        assertEquals(0, drawn)
    }

    // ---------------------------------------------------------------- the buffs pane's cover

    @Test fun theCoverIsWatchedWithoutDrawing() {
        val w = CoverWatch()
        w.drew(true, 10f, 20f, 300f, 400f)
        assertFalse("unchanged: no draw", w.changed(true, 10f, 20f, 300f, 400f))
        assertTrue("moved", w.changed(true, 10f, 40f, 300f, 420f))
        assertTrue("gone", w.changed(false, 0f, 0f, 0f, 0f))
        w.drew(false, 0f, 0f, 0f, 0f)
        assertFalse("gone and drawn so: nothing more", w.changed(false, 0f, 0f, 0f, 0f))
        assertFalse(w.watching)
        assertTrue("came", w.changed(true, 1f, 1f, 2f, 2f))
    }

    // ---------------------------------------------------------------- never throttled

    @Test fun theViewsAnimationsAreNeverPaced() {
        assertFalse(FramePace.PACED)
        FramePace.probe = { true }                                             // moving / fighting in the world
        assertFalse("a view's gate is never paced", FramePace.viewBusy(10_000L))
        // a view animating for 1 s through its gate: a frame at every vsync
        var t = 0L; var dirty = true; var draws = 0
        val g = FramePace.Gate({ t }, FramePace::viewBusy, { dirty = true }, { _, _ -> error("never paced") }, { dirty = true })
        while (t < 1000L) { t += 16L; if (dirty) { dirty = false; draws++; g.frame() } }
        assertTrue("every vsync ($draws)", draws >= 60)
    }

    // ---------------------------------------------------------------- the wiring

    private val src = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion"), File("companion/app/src/main/java/com/jrees/wowcompanion"))
        .first { it.isDirectory }
    private fun read(f: String) = File(src, f).readText()

    @Test fun theCountdownsAndTimedFramesUseOneRedrawPerView() {
        for ((f, line) in listOf(
            "BuffsModuleView.kt" to "if (BuffDraw.lastCounting) redrawIn(1000L)",
            "PartyModuleView.kt" to "if (BuffDraw.lastCounting) redrawIn(1000L)",
            "HomeView.kt" to "if (shown.any { it.left != null }) redrawIn(1000L)",
            "HomeView.kt" to "if (all.any { it.aura.left != null }) auraSheet.redrawIn(1000L)",
            "HomeView.kt" to "if (items.any { it is UiKit.BandItem.Icon && it.value.contains(':') }) redrawIn(1000L)",
            "CastStripView.kt" to "if (sweeping || now < pressedUntil || flinging || gesture.lifted) redrawIn(FRAME_MS)",   // + a held slot's drag (cb20)
            "FightCastStripView.kt" to "else if (next != Long.MAX_VALUE) redrawIn(next)",
            "BreathBarView.kt" to "else -> v.redrawIn(ms)",
        )) assertTrue("$f: $line", read(f).contains(line))
        for (f in listOf("BuffsModuleView.kt", "PartyModuleView.kt", "CastStripView.kt", "FightCastStripView.kt", "BreathBarView.kt"))
            assertFalse("$f: no draw-made chains", read(f).contains("postInvalidateDelayed("))
    }

    @Test fun theLivingHomeDiscRunsOneTickAtATime() {
        val s = read("Strip.kt")
        assertTrue(s.contains("removeCallbacks(liveTick)\n        if (animating && shownNow) postDelayed(liveTick, liveDelay)"))
        assertFalse("no chain per draw", s.contains("postInvalidateDelayed(liveDelay)"))
    }

    @Test fun theBuffsPaneLooksAtTheCoverWithoutDrawing() {
        val h = read("HomeView.kt")
        assertFalse(h.contains("postInvalidateDelayed(100) }   // follows the panel's box"))
        assertTrue(h.contains("if (coverWatch.changed(now)) invalidate() else if (now != null) postDelayed(this, CoverWatch.LOOK_MS)"))
    }
}
