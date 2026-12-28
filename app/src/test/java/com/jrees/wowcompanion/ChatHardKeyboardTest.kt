package com.jrees.wowcompanion

import android.view.KeyEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

/** Issue 766 on the real [ChatView]: a connected keyboard writes, edits and sends in the Chat room, and leaves the game its keys */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class ChatHardKeyboardTest {
    private val taps = ArrayList<Pair<String, Int>>()

    private fun chat(live: Boolean = true): ChatView {
        val now = System.currentTimeMillis()
        GameInput.gate.note(now - 11_000L); GameInput.gate.note(now)
        val v = ChatView(RuntimeEnvironment.getApplication()) { }
        v.tapper = { cells, _ -> taps += cells; true }
        v.update(JSONObject().put("v", "chat37").put("s", 77L).put("n", 1).put("lines", JSONArray()
            .put(JSONObject().put("i", 1).put("ch", "guild").put("who", "Sennah").put("text", "hi").put("cls", "MAGE").put("chan", "").put("idx", 0).put("style", "")))
            .put("can", JSONObject().put("party", false).put("guild", true).put("raid", false).put("chans", JSONArray())))
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1000)
        ShadowLooper.idleMainLooper()
        field("sendEnabled").setBoolean(v, live)
        return v
    }
    private fun field(name: String) = ChatView::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun typed(v: ChatView) = field("typed").get(v) as String
    private fun board(v: ChatView) = field("board").get(v).toString()

    /** a key pressed and let go; true = the room took its press */
    private fun key(v: ChatView, code: Int, open: Boolean = true, meta: Int = 0): Boolean {
        val took = v.hardKey(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, code, 0, meta), open)
        assertEquals("the release goes where the press went", took, v.hardKey(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, code, 0, meta), open))
        return took
    }

    @After fun down() { taps.clear() }

    @Test fun enterWritesEditsAndSends() {
        val v = chat()
        assertFalse("W walks", key(v, KeyEvent.KEYCODE_W))
        assertTrue(key(v, KeyEvent.KEYCODE_ENTER)); assertEquals("KEYS", board(v))
        for (c in listOf(KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_M, KeyEvent.KEYCODE_X)) assertTrue(key(v, c))
        assertEquals("omx", typed(v))
        key(v, KeyEvent.KEYCODE_DEL); key(v, KeyEvent.KEYCODE_W); assertEquals("omw", typed(v))
        key(v, KeyEvent.KEYCODE_MOVE_HOME); key(v, KeyEvent.KEYCODE_Y, meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
        assertEquals("Yomw", typed(v))
        key(v, KeyEvent.KEYCODE_FORWARD_DEL); assertEquals("Ymw", typed(v))
        assertTrue("nothing went yet", field("sentText").get(v) == null)
        key(v, KeyEvent.KEYCODE_ENTER)
        assertEquals("Ymw", field("sentText").get(v))
    }

    @Test fun escKeepsTheWordsAndGivesTheKeysBack() {
        val v = chat()
        key(v, KeyEvent.KEYCODE_ENTER); key(v, KeyEvent.KEYCODE_H); key(v, KeyEvent.KEYCODE_I)
        assertTrue(key(v, KeyEvent.KEYCODE_ESCAPE)); assertEquals("NONE", board(v)); assertEquals("hi", typed(v))
        assertFalse(key(v, KeyEvent.KEYCODE_H)); assertEquals("hi", typed(v))
    }

    @Test fun anEmptyEnterClosesAsInTheGame() {
        val v = chat()
        key(v, KeyEvent.KEYCODE_ENTER); key(v, KeyEvent.KEYCODE_ENTER)
        assertEquals("NONE", board(v)); assertEquals(null, field("sentText").get(v))
    }

    @Test fun closedOrAtTheLoginScreenNoKeyIsOurs() {
        val v = chat()
        assertFalse(key(v, KeyEvent.KEYCODE_ENTER, open = false))
        val login = chat(live = false)
        assertFalse("a password is never typed into Chat", key(login, KeyEvent.KEYCODE_ENTER)); assertFalse(key(login, KeyEvent.KEYCODE_P))
        assertEquals("", typed(login))
    }
}
