package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * feat/text-input (the user 2026-12-07: "when reopening the search bar, it should highlight the previously searched stuff to erase it",
 * "I cant touch to move/place the cursor in the text", "auto correct and suggestions as typing options"): the rules ([Typing]) and the
 * shared keyboard driven as a host drives it - the reopened box selected, the keys at the caret, a finger placing the caret, the strip,
 * autocorrect (and Back undoing it), the guarded words, a sign-in board with none of it. The spell checker is a stand-in
 * ([TypingWords.probe]); nothing here asks the device's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypingTest {
    private val app get() = RuntimeEnvironment.getApplication()
    /** Settings keeps the first app's preferences it was given: dropped, so each test (and the next class) binds its own */
    private fun unbindSettings() { Settings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(Settings, null) }
    private var text = ""
    private var sent = 0

    private fun board(signIn: Boolean = false, initial: String = "", selectAll: Boolean = false): ChatKeyboard {
        text = initial
        val kb = ChatKeyboard(app, swap = false, signIn = signIn)
        kb.text = { text }
        kb.onText = { t -> text = t }
        kb.onSend = { sent++ }
        kb.open(selectAll)
        return kb
    }

    @Before fun setUp() {
        Settings.init(app)
        Settings.autocorrect = false
        Settings.typingSuggestions = true
        TypingWords.forget(app)
        TypingWords.game = { emptyList() }
        TypingWords.names = { emptyList() }
        TypingWords.probe = { w -> if (w.lowercase() == "teh") TypingWords.Verdict(true, listOf("the", "ten")) else TypingWords.Verdict(false, emptyList()) }
        text = ""; sent = 0
    }

    @After fun tearDown() {
        TypingWords.probe = null; TypingWords.game = { emptyList() }; TypingWords.names = { emptyList() }
        unbindSettings()                       // fix/autocorrect-spaces: Autocorrect Off here never leaks into the next test class
    }

    // ---- the rules

    @Test fun guardedWords() {
        val none = emptySet<String>()
        assertTrue("a slash command", Typing.guarded("/w Bob teh", 7, "teh", none))
        assertTrue("a link", Typing.guarded("buy |Hitem:1|h[Ore]|h teh", 22, "teh", none))
        assertTrue("inside [ ]", Typing.guarded("[Copper teh", 8, "teh", none))
        assertTrue("an address", Typing.guarded("see wowhead.com", 4, "wowhead", none))
        assertTrue("digits", Typing.guarded("lf2m", 0, "lf2m", none))
        assertTrue("a known name", Typing.guarded("hi thrall", 3, "thrall", setOf("thrall")))
        assertTrue("SHOUTING", Typing.guarded("LFM deadmines", 0, "LFM", none))
        assertTrue("a capital mid-sentence", Typing.guarded("go to Stormwind", 6, "Stormwind", none))
        assertFalse("a plain word", Typing.guarded("go to teh inn", 6, "teh", none))
        assertFalse("a capital starting the line", Typing.guarded("Teh inn", 0, "Teh", none))
    }

    @Test fun distanceAndCorrection() {
        assertEquals(1, Typing.distance("teh", "the"))           // a swap is one
        assertEquals(1, Typing.distance("helo", "hello"))
        assertEquals(0, Typing.distance("Ore", "ore"))
        assertEquals("the", Typing.correction("teh", true, listOf("the"), emptyList(), emptySet()))
        assertEquals("The", Typing.correction("Teh", true, listOf("the"), emptyList(), emptySet()))
        assertNull("not a typo", Typing.correction("teh", false, listOf("the"), emptyList(), emptySet()))
        assertNull("the player's own word", Typing.correction("teh", true, listOf("the"), emptyList(), setOf("teh")))
        assertEquals("a game word first", "Thrall", Typing.correction("Thral", true, listOf("thrall"), listOf("Thrall"), emptySet()))
        assertNull("too far", Typing.correction("xyz", true, listOf("hello"), emptyList(), emptySet()))
    }

    @Test fun suggestions() {
        val items = listOf("Copper Ore", "Copper Bar", "Runed Copper Belt", "Tin Ore")
        val s = Typing.suggest("copper", 6, items, emptyList(), emptyList(), false)
        assertEquals(listOf("Copper Ore", "Copper Bar", "Runed Copper Belt"), s.map { it.text })
        assertTrue(s.all { it.phrase })
        assertEquals("every typed word (the shorter first)", listOf("Tin Ore", "Copper Ore"), Typing.suggest("ore", 3, items, emptyList(), emptyList(), false).map { it.text })
        val w = Typing.suggest("I need hea", 10, emptyList(), listOf("healing", "health", "heal", "hearthstone"), emptyList(), false)
        assertEquals(listOf("healing", "health", "heal"), w.map { it.text })
        assertTrue("the spell checker first for a typo", Typing.suggest("teh", 3, emptyList(), listOf("tehran"), listOf("the"), true).first().text == "the")
        assertTrue("nothing inside a word", Typing.suggest("hello", 2, emptyList(), listOf("help"), emptyList(), false).isEmpty())
        assertTrue("nothing on an empty box", Typing.suggest("", 0, items, listOf("a"), emptyList(), false).isEmpty())
    }

    @Test fun windowAndOffset() {
        val m: (String) -> Float = { it.length * 10f }
        val t = "abcdefghijklmnopqrstuvwxyz"
        assertEquals(0 to 26, Typing.window(t, 3, 400f, m))
        val end = Typing.window(t, 26, 100f, m)
        assertEquals("the end while the caret is there", 26, end.second)
        val mid = Typing.window(t, 5, 100f, m)
        assertTrue("the caret's part: $mid", 5 in mid.first..mid.second && mid.second < 26)
        assertEquals(0, Typing.offsetAt("abc", -4f, m))
        assertEquals(2, Typing.offsetAt("abc", 19f, m))
        assertEquals(3, Typing.offsetAt("abc", 90f, m))
    }

    @Test fun learnedWords() {
        assertEquals(listOf("going", "to", "the", "inn"), Typing.learnable("going to the inn", emptySet()))
        assertTrue("a command learns nothing", Typing.learnable("/w Bob hello there", emptySet()).isEmpty())
        assertFalse("a name is not learned", "thrall" in Typing.learnable("hello Thrall", emptySet()))
        val m = Typing.remember(Typing.remember(emptyMap(), listOf("ore", "bar")), listOf("ore"))
        assertEquals("ore", m.keys.first())
        assertEquals(m, Typing.decode(Typing.encode(m)))
    }

    // ---- the keyboard

    @Test fun reopenedBoxIsSelectedAndTheFirstKeyReplacesIt() {
        val kb = board(initial = "copper", selectAll = true)
        assertTrue(kb.caret.hasSel)
        assertEquals(0, kb.caret.start); assertEquals(6, kb.caret.end)
        kb.press("PAD1")
        assertEquals("the first letter replaced the words: '$text'", 1, text.length)
        assertFalse(kb.caret.hasSel)
        val kb2 = board(initial = "copper", selectAll = true)
        kb2.press("PADLTRIGGER")
        assertEquals("Back takes the selection", "", text)
        val kb3 = board(initial = "copper")
        assertFalse("a box opened the first time: the caret at the end", kb3.caret.hasSel)
        assertEquals(6, kb3.caret.at)
    }

    @Test fun keysGoAtTheCaret() {
        val kb = board(initial = "helo world")
        kb.placeCaret(3)
        kb.press("PAD1")
        val k = text[3]
        assertEquals("hel${k}o world", text)
        assertEquals(4, kb.caret.at)
        kb.press("PADLTRIGGER")
        assertEquals("helo world", text)
        assertEquals(3, kb.caret.at)
        kb.placeCaret(0); kb.press("PADLTRIGGER")
        assertEquals("Back at the start: nothing", "helo world", text)
    }

    @Test fun aFingerOnTheBoxPlacesTheCaret() {
        val kb = board(initial = "hello world")
        kb.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        kb.layout(0, 0, 1240, kb.measuredHeight)
        kb.visibility = View.VISIBLE
        val p = Paint().apply { textSize = 30f }
        val box = RectF(20f, 20f, 620f, 80f)
        kb.drawField(Canvas(Bitmap.createBitmap(700, 100, Bitmap.Config.ARGB_8888)), "line", text, 30f, 60f, p, 560f, box, 30f, 70f)
        val xAfterHel = 30f + p.measureText("hel") + 1f
        fun ev(a: Int, x: Float) = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), a, x, 50f, 0)
        assertTrue(kb.fieldTouch(ev(MotionEvent.ACTION_DOWN, xAfterHel)))
        assertEquals(3, kb.caret.at)
        assertTrue("a drag follows", kb.fieldTouch(ev(MotionEvent.ACTION_MOVE, 30f + p.measureText("hello w"))))
        assertEquals(7, kb.caret.at)
        assertTrue(kb.fieldTouch(ev(MotionEvent.ACTION_UP, 30f + p.measureText("hello w"))))
        assertFalse("outside the box: not the box's", kb.fieldTouch(ev(MotionEvent.ACTION_DOWN, 680f)))
    }

    @Test fun theStripOffersTheBoxPhrasesAndAPickFillsTheBox() {
        val kb = board(initial = "cop")
        kb.phrases = { listOf("Copper Ore", "Copper Bar", "Tin Ore") }
        kb.spaceAfterPick = false
        val s = kb.strip()
        assertEquals(listOf("Copper Ore", "Copper Bar"), s.map { it.text })
        kb.pickSuggestion(s[0])
        assertEquals("Copper Ore", text)
        // the controller: Up from the keys' top row, Right, A
        text = "cop"; kb.open()
        for (i in 0 until 6) { if (kb.stripAt >= 0) break; assertTrue(kb.press("PADDUP")) }
        assertEquals("Up past the keys' top row: the strip", 0, kb.stripAt)
        kb.press("PADDRIGHT"); kb.press("PAD1")
        assertEquals("Copper Bar", text)
        assertEquals(-1, kb.stripAt)
        Settings.typingSuggestions = false
        text = "cop"; kb.open()
        assertTrue("Suggestions Off: no strip", kb.strip().isEmpty())
    }

    @Test fun autocorrectOnSpaceAndBackUndoesIt() {
        Settings.autocorrect = true
        val kb = board(initial = "go to teh")
        kb.press("PAD4")
        assertEquals("go to the ", text)
        kb.press("PADLTRIGGER")
        assertEquals("Back right after: the word as typed", "go to teh ", text)
        // kept: now the player's word, never corrected again
        text = "teh"; kb.open(); kb.press("PAD4")
        assertEquals("teh ", text)
        TypingWords.forget(app)
        // guarded: a command, a name
        text = "/w Bob teh"; kb.open(); kb.press("PAD4")
        assertEquals("/w Bob teh ", text)
        TypingWords.names = { listOf("Teh") }
        text = "hi teh"; kb.open(); kb.press("PAD4")
        assertEquals("hi teh ", text)
        TypingWords.names = { emptyList() }
        // Autocorrect Off
        Settings.autocorrect = false
        text = "teh"; kb.open(); kb.press("PAD4")
        assertEquals("teh ", text)
    }

    @Test fun aSignInBoardHasNoneOfIt() {
        Settings.autocorrect = true
        val kb = board(signIn = true, initial = "teh")
        assertTrue(kb.strip().isEmpty())
        assertFalse(kb.typingOn)
        kb.press("PAD4")
        assertEquals("teh ", text)
        kb.press("PADFORWARD")
        assertTrue("nothing learned", TypingWords.learnedWords(app).isEmpty())
    }

    @Test fun sentWordsAreLearnedOnTheDevice() {
        val kb = board(initial = "meet at the bridge")
        kb.press("PADFORWARD")
        assertEquals(1, sent)
        assertTrue("bridge" in TypingWords.learnedWords(app))
        text = "bri"; kb.open()
        assertEquals("bridge", kb.strip().firstOrNull()?.text)
    }
}
