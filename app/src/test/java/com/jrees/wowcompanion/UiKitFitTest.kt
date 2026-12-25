package com.jrees.wowcompanion

import android.graphics.Paint
import android.graphics.RectF
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** THE KIT'S FITTED WORDS ([UiKit.fitted], [UiKit.wordSize], [UiKit.fitTwo]; issue 752): they fit, and they are measured once, not on every draw */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiKitFitTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val long = "Two-Handed Weapon Specialization of the Old Masters"

    @Before fun english() { Tr.init(app); Tr.setChoice(app, "en") }
    @After fun auto() { Tr.setChoice(app, "auto") }

    @Test fun askedAgainItIsTheSameAnswer() {
        val a = UiKit.fitted(long, 32f, 28f, 300f, two = true)
        assertSame(a, UiKit.fitted(long, 32f, 28f, 300f, two = true))
        assertNotSame("another width is measured anew", a, UiKit.fitted(long, 32f, 28f, 400f, two = true))
    }

    @Test fun anotherLanguageIsMeasuredAnew() {
        val en = UiKit.fitted("Requirements", 24f, 22f, 300f)
        Tr.setChoice(app, "fr")
        val fr = UiKit.fitted("Requirements", 24f, 22f, 300f)
        assertNotSame(en, fr)
        assertEquals(Tr.t("Requirements"), fr.lines.single())
    }

    @Test fun smallerFirstThenTwoLinesThenCut() {
        val p = UiKit.bodyPaint(30f)
        val whole = p.measureText(long)
        val smaller = UiKit.fitted(long, 30f, 20f, whole * 0.9f, two = true)
        assertEquals(1, smaller.lines.size); assertTrue(smaller.textSize in 20f..29f); assertEquals(long, smaller.lines[0])
        val two = UiKit.fitted(long, 30f, 28f, whole * 0.6f, two = true)
        assertEquals(2, two.lines.size); assertEquals(28f, two.textSize, 0.01f); assertEquals(long, two.lines.joinToString(" "))
        val cut = UiKit.fitted(long, 30f, 28f, whole * 0.3f, two = true)
        assertEquals(2, cut.lines.size); assertTrue(cut.lines[1].endsWith("\u2026"))
        for ((f, k) in listOf(smaller to 0.9f, two to 0.6f, cut to 0.3f)) assertTrue(f.width <= whole * k + 0.5f)
    }

    @Test fun twoButtonsGetOneSizeAtWhichBothFit() {
        val r = RectF(0f, 0f, 245f, 100f)
        val s = UiKit.wordSize(r, "Undo", "Apply")
        assertEquals(s, UiKit.wordSize(r, "Undo", "Apply"), 0f)
        val narrow = RectF(0f, 0f, 200f, 100f)
        val n = UiKit.wordSize(narrow, "Add Point", "Remove everything")
        assertTrue(n in 18f..34f)
        val room = narrow.width() - 100f - 34f + 8f
        for (w in listOf("Add", "Point", "Remove", "everything")) assertTrue(Paint(UiKit.bodyPaint(n)).measureText(w) <= room || n == 18f)
    }
}
