package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.atomic.AtomicInteger

/**
 * Issue 738: a long message on a stream takes most of a minute to go out, and "Sending…" went away after 4 s. On the real [ChatView]: the line
 * stays for as long as the send is on its way, whatever its own time says; it goes with the message, and "Not sent" still fades by itself.
 * And the room's own send waits for the bridge's word (TapBridge.goingOut) on a stream.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ChatSendingLineTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private val sinkWas = InputSink.sink
    private val taps = ArrayList<Pair<String, Int>>()
    private fun asked() = taps.count { it == "chq" to ChatStream.BODY }

    @After fun down() { InputSink.sink = sinkWas; going(false) }

    /** the bridge's count of batches not done yet (TapBridge.goingOut; 1.0.62 has none) */
    private fun going(on: Boolean) {
        val f = TapBridge::class.java.declaredFields.firstOrNull { it.name == "undone" } ?: return
        (f.apply { isAccessible = true }.get(null) as AtomicInteger).set(if (on) 1 else 0)
    }

    private class Rec : Canvas(Bitmap.createBitmap(1240, 1000, Bitmap.Config.ARGB_8888)) {
        val texts = ArrayList<String>()
        override fun drawText(text: String, x: Float, y: Float, paint: Paint) { texts += text; super.drawText(text, x, y, paint) }
    }

    private fun chat(): ChatView {
        val now = System.currentTimeMillis()
        GameInput.gate.note(now - 11_000L); GameInput.gate.note(now)                   // the game is live
        val v = ChatView(app) { }
        v.tapper = { cells, _ -> taps += cells; true }
        v.update(JSONObject().put("v", "chat37").put("s", 77L).put("n", 1).put("lines", JSONArray()
            .put(JSONObject().put("i", 1).put("ch", "guild").put("who", "Sennah").put("text", "hi").put("cls", "MAGE").put("chan", "").put("idx", 0).put("style", "")))
            .put("can", JSONObject().put("party", false).put("guild", true).put("raid", false).put("chans", JSONArray())))
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1000)
        ShadowLooper.idleMainLooper()
        call(v, "setTyped", "omw"); call(v, "doSend")
        return v
    }

    private fun call(v: ChatView, name: String, vararg args: Any) {
        ChatView::class.java.declaredMethods.first { it.name == name && it.parameterCount == args.size }.apply { isAccessible = true }.invoke(v, *args)
    }
    private fun field(name: String) = ChatView::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** the stream's own time [name] is [ago] ms before now (1.0.62 has no goingAt, no goingUntil) */
    private fun time(v: ChatView, name: String, ago: Long) {
        val f = ChatStream::class.java.declaredFields.firstOrNull { it.name == name } ?: return
        f.apply { isAccessible = true }.setLong(field("stream").get(v), System.currentTimeMillis() - ago)
    }

    /** [since] ms after the send's last step (set, never the real time this PC took to draw) the line's own time is over: the view's beat */
    private fun later(v: ChatView, since: Long = 0L) {
        time(v, "stepAt", since)
        field("noticeUntil").let { if (it.getLong(v) != 0L) it.setLong(v, System.currentTimeMillis() - 1) }
        (field("watch").get(v) as Runnable).run()
    }
    private fun said(v: ChatView): List<String> = Rec().also { v.draw(it) }.texts

    /** the add-on's answer to a check or a send ("omw" in its buffer) */
    private fun answer(v: ChatView, op: String, ok: Boolean = true) {
        val m = JSONObject().put("type", "chatt").put("op", op).put("ok", ok).put("len", 3).put("h", ChatStream.hash("omw")).put("tlen", 0).put("th", 0)
            .put("ty", field("type").get(v))
        if (!ok) m.put("why", "you are not in a guild")
        v.onDoc(m); ShadowLooper.idleMainLooper()
    }

    @Test fun sendingStaysWhileItIsSending() {
        val v = chat()
        assertTrue("${said(v)}", "Sending…" in said(v))
        repeat(3) { later(v); assertTrue("still on its way: ${said(v)}", "Sending…" in said(v)) }
        answer(v, "body")                                                               // the check is answered: the one Send goes
        later(v); assertTrue("the Send is not answered yet", "Sending…" in said(v))
        answer(v, "send")
        assertFalse("sent: the line goes with it", "Sending…" in said(v))
        later(v)
        assertFalse(said(v).any { it.startsWith("Sending") || it.startsWith("Not sent") })
    }

    /** on a stream: 8 s after the check, its taps still going out, the wait has not begun; 8 s after they have gone the check is asked again */
    @Test fun theRoomsWaitStartsWhenTheTapsHaveGoneOut() {
        InputSink.sink = object : TapSink {
            override val route = "stream"
            override fun key(xKeycode: Int, down: Boolean) {}
            override fun tap(fx: Float, fy: Float) {}
        }
        going(true)
        val v = chat()
        time(v, "goingUntil", -60_000L)                                                 // (a long message's: a minute from now)
        assertEquals(1, asked())
        later(v, since = 8_000L)
        assertEquals("the letters are still on their way: no second check, no refusal", 1, asked())
        assertTrue("${said(v)}", "Sending…" in said(v))
        going(false)
        time(v, "goingAt", 8_000L); later(v, since = 8_000L)
        assertEquals("nobody answered: asked once more", 2, asked())
        later(v, since = 8_000L); ShadowLooper.idleMainLooper()
        assertTrue("${said(v)}", "Not sent: No answer from the game. Try Send again." in said(v))
        assertEquals(2, asked())
    }

    @Test fun aRefusalReplacesItAndFades() {
        val v = chat()
        answer(v, "body", ok = false)
        assertTrue("${said(v)}", "Not sent: You are not in a guild" in said(v))
        assertFalse("Sending…" in said(v))
        later(v)
        assertFalse("its own time is over", said(v).any { it.startsWith("Not sent") })
    }
}
