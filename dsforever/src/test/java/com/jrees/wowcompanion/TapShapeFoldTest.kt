package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 717 (a Galaxy Fold, unfolded: display 0 is near-square, 2160x1856 / 1856x2160): the game letterboxed on it, a 16:9 (or the
 * old 4:3) game screen is not display 0's shape, and TapShape.shapeOk refuses every tap. Inside the launcher a tap is a fraction of the
 * game's own X screen, so TapShape.sinkPoint takes it there.
 * Issues 740 and 723 (2026-12-21): not only on a near-square display 0 any more. The same holds on every screen, and the old limit refused
 * every tap on two screens of one size and on a 1200x720 one, so sinkPoint asks for the X screen's shape alone (the asserts that pinned
 * the limit are turned round here, each with its reason). TapBridge still asks it only where display 0 does not settle the tap:
 * TapSameSizeTest drives that, and the Thor's and the Duo's own route.
 */
class TapShapeFoldTest {
    @After fun clean() { InputSink.sink = null; InputSink.displayW = 0; InputSink.displayH = 0 }

    @Test fun nearSquareIsOnlyTheFoldsShape() {
        assertTrue(TapShape.nearSquare(2160, 1856))
        assertTrue(TapShape.nearSquare(1856, 2160))
        assertFalse("the Thor's top screen", TapShape.nearSquare(1920, 1080))
        assertFalse("the Thor's top screen, portrait mode", TapShape.nearSquare(1080, 1920))
        assertFalse("the Duo's 4:3 panel / the Nova", TapShape.nearSquare(1280, 960))
        assertFalse("16:10", TapShape.nearSquare(1280, 800))
        assertFalse(TapShape.nearSquare(0, 1080))
    }

    @Test fun theFoldRefusedBeforeAndIsTakenNow() {
        for ((dw, dh) in listOf(2160 to 1856, 1856 to 2160)) {
            for ((pw, ph) in listOf(1280 to 720, 1920 to 1080, 1280 to 960)) {
                // landscape read, as TapBridge.gameDisplay makes it
                val lw = maxOf(dw, dh); val lh = minOf(dw, dh)
                assertFalse("${pw}x$ph on ${dw}x$dh: shapeOk refuses (the bug)", TapShape.shapeOk(lw, lh, pw.toDouble(), ph.toDouble(), null))
                val p = TapShape.sinkPoint(pw / 2.0, ph / 4.0, pw.toDouble(), ph.toDouble(), lw, lh, pw to ph)
                assertNotNull("${pw}x$ph on ${dw}x$dh: taken", p)
                assertEquals(lw / 2f, p!!.first, 1e-3f)
                assertEquals(lh / 4f, p.second, 1e-3f)
            }
        }
    }

    @Test fun stillRefusedWhenTheMappingIsUnknown() {
        // no X screen known, a pad of another shape than the X screen, no tap space
        assertNull(TapShape.sinkPoint(10.0, 10.0, 1280.0, 720.0, 2160, 1856, null))
        assertNull(TapShape.sinkPoint(10.0, 10.0, 1542.0, 1080.0, 2160, 1856, 1280 to 720))
        assertNull(TapShape.sinkPoint(10.0, 10.0, 1280.0, 720.0, 0, 0, 1280 to 720))
        assertNull(TapShape.sinkPoint(10.0, 10.0, 1280.0, 720.0, 2160, 1856, 0 to 720))
    }

    @Test fun aFoldUnfoldingDropsTheCachedSize() {
        // issue 717 review: cached folded (the cover screen 2376x968), now unfolded - and the other way round
        assertTrue(TapShape.forgetOnChange(2376 to 968, 2160 to 1856, null))
        assertTrue(TapShape.forgetOnChange(2160 to 1856, 2376 to 968, null))
        // no change, nothing cached, unreadable, or a refused fresh read: kept
        assertFalse(TapShape.forgetOnChange(2160 to 1856, 2160 to 1856, null))
        assertFalse(TapShape.forgetOnChange(null, 2160 to 1856, null))
        assertFalse(TapShape.forgetOnChange(2376 to 968, null, null))
        assertFalse(TapShape.forgetOnChange(2376 to 968, 0 to 1856, null))
        assertFalse(TapShape.forgetOnChange(2376 to 968, 2160 to 1856, "display 0 read back the companion screen's 2160x1856"))
        // (the stale folded cache used to refuse the tap: issue 740 took display 0's size out of sinkPoint, so either cache takes it now)
        assertNotNull(TapShape.sinkPoint(10.0, 10.0, 1280.0, 720.0, 2160, 1856, 1280 to 720))
    }

    @Test fun theThorAndTheDuoNeverDropTheCachedSize() {
        // the Thor: display 0 1920x1080; a sleep / state change reads the same; a wrong read of the bottom screen (1240x1080,
        // near-square) is panelRefusal's (the companion screen known, or another screen's size) - kept either way
        assertFalse(TapShape.forgetOnChange(1920 to 1080, 1920 to 1080, null))
        val thorBottom = TapShape.panelRefusal(1240, 1080, 1240 to 1080, listOf(1240 to 1080))
        assertNotNull(thorBottom)
        assertFalse(TapShape.forgetOnChange(1920 to 1080, 1240 to 1080, thorBottom))
        assertFalse(TapShape.forgetOnChange(1920 to 1080, 1240 to 1080, TapShape.panelRefusal(1240, 1080, null, listOf(1240 to 1080))))
        // the Duo / a Nova: 16:9 and 4:3 panels, never near-square, kept even if a read differs
        assertFalse(TapShape.forgetOnChange(1920 to 1080, 1280 to 960, null))
        assertFalse(TapShape.forgetOnChange(1280 to 960, 1920 to 1080, null))
    }

    @Test fun theShapeThatCountsIsTheGamesOwnScreen() {
        // a matching game screen is shapeOk's, as before: the Thor / the Duo (1920x1080), a Nova (4:3)
        assertTrue(TapShape.shapeOk(1920, 1080, 1280.0, 720.0, null))
        assertTrue(TapShape.shapeOk(1280, 960, 1280.0, 960.0, null))
        // issue 305's 1542x1080 game window in the Thor's own 16:9 X screen: still refused
        assertNull(TapShape.sinkPoint(10.0, 10.0, 1542.0, 1080.0, 1920, 1080, 1920 to 1080))
        assertNull(TapShape.sinkPoint(10.0, 10.0, 1542.0, 1080.0, 1920, 1080, 1280 to 720))
        // refused until issue 740, because display 0 is not near-square: an X screen of the pad's own shape, letterboxed on the panel.
        // The fraction is the pad's own there as well, so the tap is exact (10 of 1542 is 10 / 1542 of the width, whatever the panel)
        for ((p, d) in listOf((1542 to 1080) to (1920 to 1080), (1280 to 960) to (1920 to 1080), (1280 to 720) to (1280 to 960))) {
            val (x, y) = TapShape.sinkPoint(10.0, 10.0, p.first.toDouble(), p.second.toDouble(), d.first, d.second, p)!!
            assertEquals(10.0 / p.first, x.toDouble() / d.first, 1e-6)
            assertEquals(10.0 / p.second, y.toDouble() / d.second, 1e-6)
        }
        // and the same shape as display 0 (it was shapeOk's to take; on two screens of one size panelRefusal stands in the way): the very
        // point shapeOk's route gives
        assertEquals(TapShape.displayOf(10.0, 10.0, 1920.0, 1080.0, 1920, 1080),
            TapShape.sinkPoint(10.0, 10.0, 1920.0, 1080.0, 1920, 1080, 1920 to 1080))
    }

    /** issue 740, streaming by touch: a refused read of display 0 counts only when it is the size InputSink divides a tap by */
    @Test fun aRefusedReadCountsOnlyAsInputSinksOwnSize() {
        // a Retroid Pocket 6 + the add-on: whichever 1920x1080 answered
        assertEquals(1920 to 1080, TapShape.sameSizeScreen(1920 to 1080, 1920, 1080))
        // a Thor's display 0 read as its bottom screen; nothing refused; no size at all
        assertNull(TapShape.sameSizeScreen(1240 to 1080, 1920, 1080))
        assertNull(TapShape.sameSizeScreen(null, 1920, 1080))
        assertNull(TapShape.sameSizeScreen(1920 to 1080, 0, 0))
        // InputSink read it wrong too: the shape stops it (a 16:9 PC)
        assertNull(TapShape.sinkPoint(10.0, 10.0, 1920.0, 1080.0, 1240, 1080, TapShape.sameSizeScreen(1240 to 1080, 1240, 1080)))
    }

    /** the whole path on a Fold: every pad cell's tap line, through InputSink.play, lands on its own X pixel of a 16:9 game */
    @Test fun aFoldsTapsLandOnTheirCells() {
        for ((dw, dh) in listOf(2160 to 1856, 1856 to 2160)) {
            val lw = maxOf(dw, dh); val lh = minOf(dw, dh)
            val pw = 1280; val ph = 720
            val got = ArrayList<Pair<Int, Int>>()
            InputSink.sink = object : InputSink.Sink {
                override fun key(xKeycode: Int, down: Boolean) {}
                override fun tap(fx: Float, fy: Float) { got += (fx * pw).toInt() to (fy * ph).toInt() }
                override fun screen() = pw to ph
            }
            InputSink.displayW = lw; InputSink.displayH = lh
            val cw = 6.0; val ch = 2.0; val x0 = 520.0; val y0 = 12.0
            for (row in 0 until 56 step 5) for (col in listOf(0, 1, 20, 39)) {
                val gx = x0 + (col + 0.5) * cw + 0.5
                val top = y0 + row * ch
                val gy = TapCal.cellY(top, ch, null)
                val (x, y) = TapShape.sinkPoint(gx, gy, pw.toDouble(), ph.toDouble(), InputSink.displayW, InputSink.displayH,
                    InputSink.sink!!.screen())!!
                got.clear()
                InputSink.play(TapShape.tapLine(x, y))
                assertEquals(1, got.size)
                assertTrue("${dw}x$dh row $row col $col x ${got[0].first}",
                    got[0].first in (x0 + col * cw).toInt() until (x0 + (col + 1) * cw).toInt())
                assertEquals("${dw}x$dh row $row: the row's own pixel", top.toInt() + 1, got[0].second)
            }
        }
    }
}
