package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SINGLE SCREEN MODE's vision (docs/SINGLE_SCREEN_VISION.md, approved 2026-12-01: "SHEET 200 - short-lived plates (the hint plate, hold
 * to talk's pop-up)"; "No auto-fit, shrink-to-fit or height scaling on the top screen"): hold to talk's panel and its one-line form over
 * the game (SingleDocks.TalkDock, CastView's own painters) are the SHEET glass with the ink edge, the panel's tab labels one size (SMALL)
 * cut with an ellipsis. Two screens (SingleVision.on false) keep the bottom screen's well, tooltip plate and shrinking labels.
 */
class SingleTalkGlassTest {
    private fun src(name: String): String {
        val rel = "companion/app/src/main/java/com/jrees/wowcompanion/$name"
        return listOf(File(rel), File("../$rel"), File("../../$rel")).first { it.isFile }.readText()
    }

    private fun body(s: String, head: String): String {
        val i = s.indexOf(head)
        assertTrue("found $head", i >= 0)
        val j = s.indexOf("\n    fun ", i + head.length).let { if (it < 0) s.length else it }
        val k = s.indexOf("\n    private fun ", i + head.length).let { if (it < 0) s.length else it }
        return s.substring(i, minOf(j, k))
    }

    @Test fun thePanelIsTheSheetGlassInSingleMode() {
        val p = body(src("CastView.kt"), "fun drawTalkPanel(")
        assertTrue(p.contains("if (SingleVision.on) UiKit.glass(c, box, SingleVision.Surface.SHEET) else UiKit.module(c, box)"))
        // one label size on top, the bottom screen's shrink loop only with two screens
        assertTrue(p.contains("UiKit.bodyPaint(if (SingleVision.on) SingleType.SMALL else 28f, Color.WHITE)"))
        assertTrue(p.contains("if (!SingleVision.on) while (labels.any { probe.measureText(it) > fitW } && probe.textSize > 18f) probe.textSize -= 1f"))
        // the labels are still cut to the tab (an ellipsis), so a long one never overflows at the fixed size
        assertTrue(p.contains("TextUtils.TruncateAt.END"))
    }

    @Test fun theLineIsTheSheetGlassInSingleMode() {
        val l = body(src("CastView.kt"), "fun drawTalkLine(")
        assertTrue(l.contains("if (SingleVision.on) UiKit.glass(c, box, SingleVision.Surface.SHEET)"))
        // two screens: the opaque plate and the tooltip border, as before
        val two = l.substringAfter("if (SingleVision.on) UiKit.glass(c, box, SingleVision.Surface.SHEET)").substringBefore("VoiceUi.mic")
        assertTrue(two.contains("Color.argb(245, 6, 6, 10)") && two.contains("\"border_tooltip\""))
    }

    @Test fun theSizesAreOnTheScale() {
        assertEquals(22f, SingleType.SMALL, 0f)
        assertEquals(200, SingleVision.Surface.SHEET.alpha)
    }
}
