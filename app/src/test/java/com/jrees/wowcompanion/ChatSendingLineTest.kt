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
import org.robolectric.Robolectric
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

    private fun chat(onScreen: Boolean = false): ChatView {
        val now = System.currentTimeMillis()
        GameInput.gate.note(now - 11_000L); GameInput.gate.note(now)                   // the game is live
        val v = ChatView(app) { }
        v.tapper = { cells, _ -> taps += cells; true }
        v.update(JSONObject().put("v", "chat37").put("s", 77L).put("n", 1).put("lines", JSONArray()
            .put(JSONObject().put("i", 1).put("ch", "guild").put("who", "Sennah").put("text", "hi").put("cls", "MAGE").put("chan", "").put("idx", 0).put("style", "")))
            .put("can", JSONObject().put("party", false).put("guild", true).put("raid", false).put("chans", JSONArray())))
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1000)
        if (onScreen) Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(v, android.view.ViewGroup.LayoutParams(1240, 1000))
        ShadowLooper.idleMainLooper()
        if (onScreen) { assertTrue(v.isShown); taps.clear() }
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

    /** the add-on's answer to a check or a send ("omw" in its buffer; [ty] the type it holds) */
    private fun answer(v: ChatView, op: String, ok: Boolean = true, ty: Any? = field("type").get(v), why: String = "you are not in a guild", words: String = "omw") {
        val m = JSONObject().put("type", "chatt").put("op", op).put("ok", ok).put("len", words.length).put("h", ChatStream.hash(words)).put("tlen", 0).put("th", 0)
            .put("ty", ty)
        if (!ok) m.put("why", why)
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

    private val say = "chq" to ChatStream.TYPES.getValue("SAY"); private val guild = "chq" to ChatStream.TYPES.getValue("GUILD")
    private val send = "chq" to ChatStream.SEND

    /** the 1690 review (2026-12-22): "omw" is on its way in Say and the Guild tab is opened: it still goes in Say, and what is written meanwhile
     *  stays in the bar as the next message */
    @Test fun aTabOpenedAndWordsTypedWhileItIsSending() {
        val v = chat(onScreen = true)
        call(v, "openTab", "GUILD", false)
        assertEquals("GUILD", field("type").get(v))
        call(v, "setTyped", "on the way, two minutes")
        assertFalse("nothing of the new tab goes out under the send: $taps", guild in taps)
        answer(v, "body", ty = "SAY")
        assertEquals("the one Send, its check matched at once", listOf(send), taps.takeLast(1))
        assertEquals("never typed again", 1, asked())
        answer(v, "send", ty = "SAY")
        assertTrue("then the open tab's chat: $taps", taps.indexOf(guild) > taps.indexOf(send))
        assertEquals("on the way, two minutes", field("typed").get(v))
        assertEquals("one Send", 1, taps.count { it == send })
        assertEquals("kept as the last used chat: where it went", "SAY", TalkKeep.used.type)
    }

    /** nothing written since: the bar empties, as before */
    @Test fun theBarEmptiesOfTheMessageThatWent() {
        val v = chat(onScreen = true)
        answer(v, "body", ty = "SAY"); answer(v, "send", ty = "SAY")
        assertEquals("", field("typed").get(v))
    }

    /** words added behind it while it went: those alone are the next message */
    @Test fun wordsAddedBehindItStayAlone() {
        val v = chat(onScreen = true)
        call(v, "setTyped", "omw, two minutes")
        answer(v, "body", ty = "SAY"); answer(v, "send", ty = "SAY")
        assertEquals(", two minutes", field("typed").get(v))
        assertEquals(1, taps.count { it == send })
        assertTrue("the message is not typed a second time: ${taps.size - taps.indexOf(send)} taps after its Send", taps.size - taps.indexOf(send) <= ", two minutes".length + 4)
    }

    /** the bar emptied under "Sending…" calls it back, and says so; not once its Send is on the way */
    @Test fun theBarEmptiedCallsItBack() {
        val v = chat(onScreen = true)
        call(v, "setTyped", "")
        assertTrue("${said(v)}", "Not sent: the text was deleted" in said(v))
        answer(v, "body", ty = "SAY")
        assertEquals("a late answer sends nothing", 0, taps.count { it == send })
        call(v, "setTyped", "brb"); call(v, "doSend")
        assertTrue("what had landed of it is cleared first: $taps", ("chq" to ChatStream.CLEAR) in taps)
        // (the add-on answers the clear's own "report now" too)
        repeat(2) { answer(v, "body", ty = "SAY", words = "brb") }; answer(v, "send", ty = "SAY", words = "brb")
        assertEquals("the next one goes", 1, taps.count { it == send })
        // too late to call back: the Send went
        call(v, "setTyped", "omw"); call(v, "doSend"); answer(v, "body", ty = "SAY"); taps.clear()
        call(v, "setTyped", "")
        assertFalse("${said(v)}", "Not sent: the text was deleted" in said(v))
        answer(v, "send", ty = "SAY")
        assertEquals("", field("typed").get(v))
    }

    /** the room left while it was on its way: the add-on refuses the Send behind the leave, and Home says it, not the hidden room */
    @Test fun aSendCutOffByLeavingIsSaidOnHome() {
        val v = chat(onScreen = true)
        val home = ArrayList<String>(); v.onUnsent = { home += it }
        v.visibility = View.GONE
        answer(v, "body", ok = false, ty = "SAY", why = "the chat is not open")
        later(v)
        assertEquals(listOf("Not sent: open Chat to send it"), home)
        assertFalse("hidden: not said to nobody", (field("notice").get(v) as String).startsWith("Not sent"))
        assertEquals("the text is kept", "omw", field("typed").get(v))
        // any other reason in its own words; on screen the room says it itself
        call(v, "doSend"); answer(v, "body", ok = false, ty = "SAY", why = "you are not in a guild")
        v.visibility = View.VISIBLE
        call(v, "doSend"); answer(v, "body", ok = false, ty = "SAY", why = "you are not in a guild")
        assertEquals(listOf("Not sent: open Chat to send it", "Not sent: You are not in a guild"), home)
        assertTrue("${said(v)}", "Not sent: You are not in a guild" in said(v))
        // a quick phrase's bar is empty by then: no word about opening Chat
        call(v, "setTyped", ""); v.visibility = View.GONE
        call(v, "setTyped", "x"); call(v, "doSend"); call(v, "setTyped", "xy")
        field("typed").set(v, "")
        answer(v, "body", ok = false, ty = "SAY", why = "the chat is not open")
        assertEquals("Not sent: The chat is not open", home.last())
        v.visibility = View.VISIBLE
        assertFalse("Chat opened on that word: nothing is on its way any more: ${said(v)}", "Sending…" in said(v))
    }

    /** a spoken line (hold to talk) on its way to Guild and a tab opened: the line keeps its chat, the composer has the open tab's after it */
    @Test fun aTabOpenedUnderASpokenLine() {
        val v = chat(onScreen = true)
        answer(v, "body", ty = "SAY"); answer(v, "send", ty = "SAY")
        call(v, "openTab", "SAY", false); taps.clear()
        var done: Pair<Boolean, String>? = null
        assertTrue(v.talkSend("hello there", "GUILD" to "") { ok, why -> done = ok to why })
        call(v, "openTab", "ALL", false); call(v, "openTab", "SAY", false); call(v, "openTab", "ALL", false)
        assertFalse("the line's chat is not moved: $taps", say in taps)
        answer(v, "body", ty = "GUILD", words = "hello there"); answer(v, "send", ty = "GUILD", words = "hello there")
        assertEquals(true to "", done)
        assertEquals("the composer: the open tab's own target (All's is Say)", "SAY", field("type").get(v))
        assertTrue("and the add-on knows: $taps", taps.lastIndexOf(say) > taps.indexOf(send))
    }

    /** a line spoken while the room is not on screen: its end leaves the composer's old draft alone until the room is opened - typed at once it stood in
     *  front of the hold's free, seconds with every button still the hold's */
    @Test fun aSpokenLinesEndTypesNoOldDraftInAHiddenRoom() {
        val v = chat(onScreen = true)
        answer(v, "body", ty = "SAY"); answer(v, "send", ty = "SAY")
        call(v, "setTyped", "a draft of thirty letters here"); v.visibility = View.GONE; taps.clear()
        assertTrue(v.talkSend("hello", "GUILD" to "") { _, _ -> })
        repeat(2) { answer(v, "body", ty = "GUILD", words = "hello") }; answer(v, "send", ty = "GUILD", words = "hello")
        assertTrue("behind the Send the composer's own type at most, never its draft: $taps", taps.size - 1 - taps.lastIndexOf(send) <= 1)
        assertEquals("a draft of thirty letters here", field("typed").get(v))
        assertEquals("the composer is its own again", "SAY", field("type").get(v))
        // opened: nothing before the room has the controller; then the draft is typed whole, in its own chat - Send has only to check it
        taps.clear(); v.visibility = View.VISIBLE; ShadowLooper.idleMainLooper()
        assertTrue("${taps.size} taps before the hold", taps.size <= 2)
        v.held()
        assertTrue("${taps.size} taps at the landing", taps.size >= 25)
        taps.clear(); call(v, "doSend")
        assertTrue("$taps", taps.size <= 3)
        assertEquals("SAY", field("type").get(v))
    }

    /** Home's chat pane touched to see whether the spoken line went: the room says it is going, Send says why it waits, a refusal is said there */
    @Test fun theRoomTellsOfASpokenLineOnItsWay() {
        val v = chat(onScreen = true)
        answer(v, "body", ty = "SAY"); answer(v, "send", ty = "SAY")
        v.visibility = View.GONE
        assertTrue(v.talkSend("hello", "PARTY" to "") { _, _ -> })
        v.visibility = View.VISIBLE; ShadowLooper.idleMainLooper()
        assertTrue("${said(v)}", "Sending…" in said(v))
        call(v, "setTyped", "next one"); taps.clear()
        field("noticeUntil").setLong(v, 0L); call(v, "doSend")
        assertTrue("the first line has to go first: $taps, ${said(v)}", send !in taps && "Sending…" in said(v))
        answer(v, "body", ok = false, ty = "PARTY", why = "you are not in a group", words = "hello")
        assertTrue("${said(v)}", "Not sent: You are not in a group" in said(v))
        assertEquals("what was written meanwhile stays", "next one", field("typed").get(v))
    }

    /** the room left while something is still being typed: its letters do not stand in front of the controller's release, and Home says so */
    @Test fun leavingTheRoomLetsGoOfWhatIsStillTyped() {
        for (spoken in listOf(true, false)) {
            val v = chat(onScreen = true)
            answer(v, "body", ty = "SAY"); answer(v, "send", ty = "SAY")
            val home = ArrayList<String>(); v.onUnsent = { home += it }
            v.leaveSending(); assertEquals("nothing on its way: nothing said", emptyList<String>(), home)
            val stream = field("stream").get(v) as ChatStream
            if (spoken) { assertTrue(v.talkSend("a long line of a hundred letters", "GUILD" to "") { _, _ -> }) }
            else { call(v, "setTyped", "a long message of a hundred letters"); call(v, "doSend") }
            assertTrue(stream.sending)
            v.leaveSending()
            assertFalse("its Send never goes", stream.sending)
            assertEquals(listOf(if (spoken) "Not sent: Chat was left too soon" else "Not sent: open Chat to send it"), home)
            assertEquals(if (spoken) "" else "a long message of a hundred letters", field("typed").get(v))
            assertEquals("SAY", field("type").get(v))
            // the Send handed over already: it goes, nothing is stopped
            home.clear(); call(v, "setTyped", "omw"); call(v, "doSend")
            for (n in 1..4) if (stream.canCallBack) answer(v, "body", ty = "SAY")       // (the text typed anew asks once more before the check)
            assertTrue("its Send is out: $taps", stream.sending && !stream.canCallBack && taps.last() == send)
            v.leaveSending(); assertTrue("$home", stream.sending && home.isEmpty())
        }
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
