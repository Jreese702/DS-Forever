package com.jrees.wowcompanion

import com.jrees.wowcompanion.SingleRound2.Stop
import com.jrees.wowcompanion.SingleRound2.Stop.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SINGLE SCREEN MODE, ROUND 2's MAP SHEET (D-pad Right): the D-pad walks the side column as the sheet draws it (the int/1602 audit: the
 * walk was the bottom screen's - 8 a line, the first aura on the right, Left = the next aura - while the sheet draws [SingleRound2.sideCols]
 * a line with the first aura on the left, so Left moved the cursor right and Up / Down jumped by 8).
 */
class SingleMapSheetWalkTest {
    private val cols = SingleRound2.sideCols(SingleVision.R2_MAP_SIDE.w.toFloat())
    private fun b(i: Int) = Stop(Kind.BUFF, i)
    private fun d(i: Int) = Stop(Kind.DEBUFF, i)
    private val mail = Stop(Kind.MAIL)
    private val cal = Stop(Kind.CAL)

    @Test fun theColumnsAreTheDrawnGrids() {
        // the 1080-line column (472 px): 5 icons of 64 a line with 10 between, 20 in from each side
        assertEquals(5, cols)
        val w = SingleVision.R2_MAP_SIDE.w.toFloat()
        assertTrue(2 * SingleRound2.SIDE_PAD + cols * SingleRound2.SIDE_ICON + (cols - 1) * SingleRound2.SIDE_GAP <= w)
        assertTrue(2 * SingleRound2.SIDE_PAD + (cols + 1) * SingleRound2.SIDE_ICON + cols * SingleRound2.SIDE_GAP > w)
        assertEquals(1, SingleRound2.sideCols(10f))
    }

    @Test fun leftAndRightFollowThePicture() {
        // 7 buffs: line 0 = 0..4 left to right, line 1 = 5, 6
        assertEquals(b(1), SingleRound2.sideStep(b(0), "PADDRIGHT", 7, 0, cols, true, true))
        assertEquals(b(0), SingleRound2.sideStep(b(1), "PADDLEFT", 7, 0, cols, true, true))
        // off a line's first icon to the left: back on the map (it lies left of the column)
        assertEquals(Stop.MAP, SingleRound2.sideStep(b(0), "PADDLEFT", 7, 0, cols, true, true))
        assertEquals(Stop.MAP, SingleRound2.sideStep(b(5), "PADDLEFT", 7, 0, cols, true, true))
        // a line's last icon: Right stays (never wraps onto the next line)
        assertEquals(b(4), SingleRound2.sideStep(b(4), "PADDRIGHT", 7, 0, cols, true, true))
        assertEquals(b(6), SingleRound2.sideStep(b(6), "PADDRIGHT", 7, 0, cols, true, true))
    }

    @Test fun upAndDownStepALineOfTheSheet() {
        assertEquals(b(6), SingleRound2.sideStep(b(1), "PADDDOWN", 7, 3, cols, true, true))
        // a short last line: Down from over its end lands on its last icon
        assertEquals(b(6), SingleRound2.sideStep(b(3), "PADDDOWN", 7, 3, cols, true, true))
        // the buffs' last line: Down onto the debuffs' first line, the same column (or its last icon)
        assertEquals(d(1), SingleRound2.sideStep(b(6), "PADDDOWN", 7, 3, cols, true, true))
        assertEquals(d(2), SingleRound2.sideStep(b(4), "PADDDOWN", 5, 3, cols, true, true))
        // the debuffs' first line: Up onto the buffs' last line, the same column
        assertEquals(b(6), SingleRound2.sideStep(d(1), "PADDUP", 7, 3, cols, true, true))
        assertEquals(b(1), SingleRound2.sideStep(b(6), "PADDUP", 7, 3, cols, true, true))
        assertEquals(b(0), SingleRound2.sideStep(b(0), "PADDUP", 7, 3, cols, true, true))
        // the last line of auras: Down onto Mail (the Calendar with no mail; stays with neither)
        assertEquals(mail, SingleRound2.sideStep(d(2), "PADDDOWN", 7, 3, cols, true, true))
        assertEquals(cal, SingleRound2.sideStep(d(2), "PADDDOWN", 7, 3, cols, false, true))
        assertEquals(d(2), SingleRound2.sideStep(d(2), "PADDDOWN", 7, 3, cols, false, false))
        assertEquals(mail, SingleRound2.sideStep(b(6), "PADDDOWN", 7, 0, cols, true, true))
    }

    @Test fun theChips() {
        assertEquals(cal, SingleRound2.sideStep(mail, "PADDRIGHT", 7, 3, cols, true, true))
        assertEquals(mail, SingleRound2.sideStep(cal, "PADDLEFT", 7, 3, cols, true, true))
        assertEquals(Stop.MAP, SingleRound2.sideStep(mail, "PADDLEFT", 7, 3, cols, true, true))
        assertEquals(Stop.MAP, SingleRound2.sideStep(cal, "PADDLEFT", 7, 3, cols, false, true))
        assertEquals(mail, SingleRound2.sideStep(mail, "PADDDOWN", 7, 3, cols, true, true))
        // Up: Mail onto the last line's first icon, the Calendar onto the last aura
        assertEquals(d(0), SingleRound2.sideStep(mail, "PADDUP", 7, 3, cols, true, true))
        assertEquals(d(2), SingleRound2.sideStep(cal, "PADDUP", 7, 3, cols, true, true))
        assertEquals(b(5), SingleRound2.sideStep(mail, "PADDUP", 7, 0, cols, true, true))
        assertEquals(mail, SingleRound2.sideStep(mail, "PADDUP", 0, 0, cols, true, true))
    }

    @Test fun enteringFromTheMap() {
        assertEquals(b(0), SingleRound2.sideEnter(3, 2, true, true))
        assertEquals(d(0), SingleRound2.sideEnter(0, 2, true, true))
        assertEquals(mail, SingleRound2.sideEnter(0, 0, true, true))
        assertEquals(cal, SingleRound2.sideEnter(0, 0, false, true))
        assertEquals(Stop.MAP, SingleRound2.sideEnter(0, 0, false, false))
        // other keys never move it
        assertEquals(b(2), SingleRound2.sideStep(b(2), "PAD1", 7, 3, cols, true, true))
        assertEquals(Stop.MAP, SingleRound2.sideStep(Stop.MAP, "PADDRIGHT", 7, 3, cols, true, true))
    }

    private fun src(name: String): String {
        val rel = "companion/app/src/main/java/com/jrees/wowcompanion/$name"
        return listOf(File(rel), File("../$rel"), File("../../$rel")).first { it.isFile }.readText()
    }

    /** the wiring: Home's open map walks the sheet only while the host says the map sheet is up; the column redraws with its cursor;
     *  two screens (mapSheetCols 0) keep the bottom screen's walk untouched */
    @Test fun theWiring() {
        val home = src("HomeView.kt")
        val key = home.substringAfter("fun fullKey(k: String) {").substringBefore("if (mailCur) {")
        assertTrue(key.contains("if (mapSheetCols > 0) {") && key.contains("val at = sheetStop()"))
        assertTrue(key.contains("if (k in SHEET_DPAD) {") && key.contains("val to = SingleRound2.sideStep(at, k,"))
        assertTrue(home.contains("if (mapSheetCols > 0) { sheetDetail = false; sheetAt(SingleRound2.sideEnter("))
        assertTrue(home.contains("if (mapSheetCols > 0) onAuraCursor?.invoke()"))
        assertTrue(home.contains("var mapSheetCols = 0\n"))
        val host = src("CompanionHost.kt")
        assertTrue(host.contains("homeView.mapSheetCols = if (l.sheet == \"map\")"))
        assertTrue(host.contains("homeView.onAuraCursor = if (l.sheet == \"map\") { { d.sheetView.invalidate() } } else null"))
        assertTrue("cleared when single screen mode ends", host.contains("homeView.mapSheetCols = 0; homeView.onAuraCursor = null"))
        // the column draws the walk's own count
        assertTrue(src("SingleRound2.kt").contains("val per = sideCols(r.width())"))
    }
}
