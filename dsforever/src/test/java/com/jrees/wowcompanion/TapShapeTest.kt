package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GitHub #305 (1.0.32: "controls not working on bottom screen"; its pad: pw=1542 ph=1080 on a 1920x1080 top screen, every hold "NOT
 * sent"): the taps refused for the game's screen shape are counted for the report, and the log names each new pair once.
 */
class TapShapeTest {
    @Test fun refusalsAreCountedAndNamedOnce() {
        TapShape.reset()
        assertNull("nothing refused: no report line", TapShape.line())
        assertTrue("the first refusal is logged", TapShape.refuse(1542, 1080, 1920, 1080))
        assertFalse("the same pair again: not logged again", TapShape.refuse(1542, 1080, 1920, 1080))
        assertEquals("Taps into the game refused for the screen's shape: 2 (the game's screen 1542x1080, the top screen 1920x1080)", TapShape.line())
        assertTrue("another size: logged", TapShape.refuse(1280, 1024, 1920, 1080))
        TapShape.reset()
    }

    /** issue 740: a report said neither the screens' sizes nor that every tap was refused for them */
    @Test fun theReportsLineHasTheSizesAndEveryReason() {
        TapShape.reset()
        val rp6 = 1920 to 1080
        assertEquals("Screen sizes: 1920x1080 (display 0), 1920x1080; taps refused: same size 0, shape 0, no size 0; " +
            "aimed by the game's own screen: 0", TapShape.sizesLine(rp6, listOf(rp6)))
        assertNull("nothing refused: nothing to tell the player", TapShape.note)
        val back = "display 0 read back the companion screen's 1240x1080"
        assertTrue("the first is logged", TapShape.refuseSize(true, back))
        assertFalse("the same reason again: not logged again", TapShape.refuseSize(true, back))
        assertEquals(TapShape.NOTE_SIZE, TapShape.note)
        assertTrue("another reason: logged", TapShape.refuseSize(false, "display 0's size could not be read"))
        TapShape.refuse(1542, 1080, 1920, 1080)
        assertEquals(TapShape.NOTE_SHAPE, TapShape.note)
        assertTrue("the first of the run is logged", TapShape.aimedByGame())
        assertFalse(TapShape.aimedByGame())
        val line = TapShape.sizesLine(rp6, listOf(1240 to 1080, rp6))
        assertEquals("Screen sizes: 1920x1080 (display 0), 1240x1080, 1920x1080; taps refused: same size 2, shape 1, no size 1; " +
            "aimed by the game's own screen: 2", line)
        assertEquals("the report's privacy pass has nothing to take out", line, Redact.text(line, emptyList()))
        assertTrue(TapShape.sizesLine(null, emptyList()).startsWith("Screen sizes: ? (display 0); taps refused:"))
        TapShape.reset()
        assertNull(TapShape.note)
    }

    /** PR #256 (KillgoreAlpha): display 0's size is refused only when it is the companion screen's (or, before that is known, any
     *  other screen's) - never for being smaller than another panel */
    @Test fun displayZeroGuard() {
        val thorBottom = 1240 to 1080
        // a Thor: the top screen passes with the companion known or not; a read of the bottom screen's size is refused either way
        assertNull(TapShape.panelRefusal(1920, 1080, thorBottom, listOf(thorBottom)))
        assertNull(TapShape.panelRefusal(1920, 1080, null, listOf(thorBottom)))
        assertEquals("display 0 read back the companion screen's 1240x1080", TapShape.panelRefusal(1240, 1080, thorBottom, listOf(thorBottom)))
        assertEquals("display 0 read 1240x1080, another screen's size, while the companion screen is not known",
            TapShape.panelRefusal(1240, 1080, null, listOf(thorBottom)))
        // the Nova with the Dual Screen Add-on: display 0 (1280x960) is the SMALLER panel and still passes (the old rule refused it)
        val addOn = 1920 to 1080
        assertNull(TapShape.panelRefusal(1280, 960, addOn, listOf(addOn)))
        assertNull(TapShape.panelRefusal(1280, 960, null, listOf(addOn)))
        // two panels of one size are refused as well: nothing in the read says which one answered (issue 740: a Retroid Pocket 5 or 6
        // with the add-on). TapBridge aims without it then (TapSameSizeTest)
        assertEquals("display 0 read back the companion screen's 1920x1080", TapShape.panelRefusal(1920, 1080, addOn, listOf(addOn)))
        assertEquals("display 0 read 1920x1080, another screen's size, while the companion screen is not known",
            TapShape.panelRefusal(1920, 1080, null, listOf(addOn)))
        // no mode
        assertEquals("display 0's mode is 0x1080", TapShape.panelRefusal(0, 1080, null, emptyList()))
    }

    // issue 595: a Retroid Pocket Nova swapped (display 0 1280x960, the game on the 1920x1080 add-on): the taps' shape guard takes the
    // game's own display; the old guard still holds when not swapped, and a mismatch on both still refuses
    @Test fun swappedNovaTakesTaps() {
        assertTrue(TapShape.shapeOk(1280, 960, 1280.0, 720.0, 1920.0 / 1080.0))
        assertFalse(TapShape.shapeOk(1280, 960, 1280.0, 720.0, null))
        assertTrue(TapShape.shapeOk(1920, 1080, 1280.0, 720.0, null))
        assertFalse("the #305 case still refused", TapShape.shapeOk(1920, 1080, 1542.0, 1080.0, null))
        assertFalse(TapShape.shapeOk(1280, 960, 1542.0, 1080.0, 1920.0 / 1080.0))
        assertFalse(TapShape.shapeOk(0, 960, 1280.0, 720.0, 1.78))
        // the tap stays exact: display 0 pixels are a fraction of the game's screen (InputSink divides by display 0 again)
        val (x, y) = TapShape.displayOf(640.0, 360.0, 1280.0, 720.0, 1280, 960)
        assertTrue(x / 1280f == 0.5f && y / 960f == 0.5f)
    }
}
