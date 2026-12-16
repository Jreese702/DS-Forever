package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Issue 708 (chat "Not sent" while streaming from a PC, read as "the add-on is not working"): the refusals' wording no longer blames
 * the add-on; while streaming a lost check is asked again once and the wait is longer (local play keeps 4 s); each refusal is one
 * WCCHAT line (ChatRefusals) without the text; and BlockTally says when, where and which functions.
 */
class ChatNotSent708Test {
    private var clock = 0L
    private var streaming = false

    @After fun clean() { ChatRefusals.reset(); BlockTally.reset() }

    /** Chat.lua that never answers (a lost answer on the stream) unless [answer] is set; its buffer follows the letters */
    private inner class Quiet {
        val cells = ArrayList<Pair<String, Int>>()
        var buf = ""
        var answers = false
        var answersSend = true
        var loseLetters = false
        var s: ChatStream? = null
        private val queued = ArrayList<ChatStream.Heard>()
        fun deliver() { while (queued.isNotEmpty()) s?.heard(queued.removeAt(0)) }
        private fun heard(op: String) = ChatStream.Heard("chatt", op, true, null, s?.type ?: "SAY", ChatStream.bytes(buf), ChatStream.hash(buf),
            0, ChatStream.hash(""), "body", false)
        fun tap(c: Pair<String, Int>) {
            cells.add(c)
            val (row, col) = c
            when {
                row == "chq" && col == ChatStream.CLEAR -> buf = ""
                row == "chq" && col == ChatStream.BACK -> buf = buf.dropLast(1)
                row == "chq" && col == ChatStream.BODY -> if (answers) queued.add(heard("body"))
                row == "chq" && col == ChatStream.SEND -> if (answers && answersSend) queued.add(heard("send"))
                row == "chq" && col in 0..23 -> {}                                 // types, target: nothing typed
                row == "chs" && (col == 36 || col == 39) -> {}
                else -> if (!loseLetters) buf += when (row) { "chq" -> (col + 8).toChar(); "chr" -> (col + 48).toChar(); else -> (col + 88).toChar() }
            }
        }
    }

    private fun stream(f: Quiet): ChatStream {
        val s = ChatStream({ cells, _ -> cells.forEach { f.tap(it) }; true }, { clock }, streaming = { streaming })
        f.s = s
        return s
    }

    private fun checks(f: Quiet) = f.cells.count { it == "chq" to ChatStream.BODY }

    @Test fun localPlayKeepsTodaysTimingAndTheNewWording() {
        val f = Quiet()
        val s = stream(f)
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        s.setType("PARTY")
        s.setBody("hello")
        f.cells.clear()
        assertEquals(ChatStream.ANSWER_MS, s.answerMs())
        assertTrue(s.send())
        clock += ChatStream.ANSWER_MS + 1
        s.tick()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused("No answer from the game. Try Send again.")), events)
        assertEquals("no second check on the device", 1, checks(f))
        assertEquals("the text is kept in the box", "hello", s.body)
        val r = s.lastRefusal!!
        assertEquals("no_answer", r.reason); assertEquals("check", r.step); assertFalse(r.streaming)
        assertEquals(ChatStream.ANSWER_MS + 1, r.sinceTapMs)
        assertFalse("never blames the add-on", (events[0] as ChatStream.Event.Refused).why.contains("add-on"))
    }

    @Test fun streamingWaitsLongerAndAsksTheCheckOnceMore() {
        streaming = true
        val f = Quiet()
        val s = stream(f)
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        s.setBody("hi there")
        f.cells.clear()
        assertEquals(ChatStream.STREAM_ANSWER_MS, s.answerMs())
        assertTrue(s.send())
        clock += ChatStream.ANSWER_MS + 1
        s.tick()
        assertTrue("4 s is not enough to give up while streaming", events.isEmpty())
        clock += ChatStream.STREAM_ANSWER_MS - ChatStream.ANSWER_MS
        s.tick()
        assertTrue("the check is asked again, not given up", events.isEmpty())
        assertEquals(2, checks(f))
        assertTrue(s.sending)
        clock += ChatStream.STREAM_ANSWER_MS + 1
        s.tick()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
        assertEquals("only once more", 2, checks(f))
        val r = s.lastRefusal!!
        assertTrue(r.streaming); assertEquals(2, r.asked); assertEquals("check", r.step)
        assertEquals("hi there", s.body)
    }

    @Test fun streamingReAskThatIsAnsweredSends() {
        streaming = true
        val f = Quiet()
        val s = stream(f)
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        s.setBody("ok")
        assertTrue(s.send())
        clock += ChatStream.STREAM_ANSWER_MS + 1
        f.answers = true
        s.tick()                                   // the second check; this time the answer comes
        f.deliver()
        f.deliver()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Sent), events)
        assertEquals("one Send only", 1, f.cells.count { it == "chq" to ChatStream.SEND })
    }

    @Test fun aSendNobodyAnsweredIsNeverPressedAgain() {
        streaming = true
        val f = Quiet()
        val s = stream(f)
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        s.setBody("ok")
        f.answers = true
        f.answersSend = false                      // the Send's answer is lost on the way
        assertTrue(s.send())
        f.deliver()                                // the check matches: Send is pressed
        clock += ChatStream.STREAM_ANSWER_MS + 1
        s.tick()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
        assertEquals("send", s.lastRefusal!!.step)
        assertEquals("one hardware press, one Send", 1, f.cells.count { it == "chq" to ChatStream.SEND })
    }

    @Test fun lostLettersHaveFriendlyWording() {
        val f = Quiet()
        val s = stream(f)
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        f.loseLetters = true
        f.answers = true
        s.setBody("abc")
        assertTrue(s.send())
        repeat(5) { f.deliver() }
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused("Some letters were lost on the way. Try Send again.")), events)
        val r = s.lastRefusal!!
        assertEquals("letters_lost", r.reason); assertEquals(2, r.retypes)
        assertEquals("abc", s.body)
    }

    @Test fun aQuickPresetWaitsFourSecondsLocallyAndSevenWhileStreaming() {
        for (stream in listOf(false, true)) {
            streaming = stream
            clock = 0L
            val f = Quiet()
            val s = stream(f)
            val events = ArrayList<ChatStream.Event>()
            s.onEvent = { events.add(it) }
            s.setType("PARTY")
            assertTrue(s.quick(0))                 // the type is not confirmed yet: the preset waits for the add-on's answer
            val wait = if (stream) ChatStream.STREAM_ANSWER_MS else ChatStream.ANSWER_MS
            assertEquals(wait, if (stream) 7000L else 4000L)
            clock += wait
            s.tick()
            assertTrue("stream=$stream: not given up at the wait itself", events.isEmpty())
            clock += 1
            s.tick()
            assertEquals("stream=$stream", listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
            val r = s.lastRefusal!!
            assertEquals("quick", r.step); assertEquals(stream, r.streaming); assertEquals(wait + 1, r.sinceTapMs)
        }
    }

    @Test fun aQuickRefusalDoesNotCarryTheLastSendsCounts() {
        val f = Quiet()
        val s = stream(f)
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        f.loseLetters = true
        f.answers = true
        s.setBody("abc")
        assertTrue(s.send())
        repeat(5) { f.deliver() }
        assertEquals(2, s.lastRefusal!!.retypes)
        f.answers = false
        s.setType("GUILD")
        assertTrue(s.quick(1))
        clock += ChatStream.ANSWER_MS + 1
        s.tick()
        val r = s.lastRefusal!!
        assertEquals("quick", r.step); assertEquals(0, r.retypes); assertEquals(0, r.asked)
    }

    @Test fun fieldStreamsHaveNoSendToTryAgain() {
        val f = Quiet()
        val s = ChatStream({ cells, _ -> cells.forEach { f.tap(it) }; true }, { clock }, field = true)
        f.s = s
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        s.setBody("Bob")
        assertTrue(s.send())
        clock += ChatStream.ANSWER_MS + 1
        s.tick()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused("No answer from the game")), events)
        val g = Quiet()
        val t = ChatStream({ cells, _ -> cells.forEach { g.tap(it) }; true }, { clock }, field = true)
        g.s = t
        val lost = ArrayList<ChatStream.Event>()
        t.onEvent = { lost.add(it) }
        g.loseLetters = true
        g.answers = true
        t.setBody("Bob")
        assertTrue(t.send())
        repeat(5) { g.deliver() }
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused("Some letters were lost on the way")), lost)
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { java.io.File(it) }.first { it.isDirectory }
        for (l in listOf("es", "fr")) {
            val plain = JSONObject(java.io.File(dir, "$l.json").readText()).getJSONObject("plain")
            for (w in listOf(ChatStream.NO_ANSWER, ChatStream.LETTERS_LOST, ChatStream.NO_ANSWER_FIELD, ChatStream.LETTERS_LOST_FIELD))
                assertTrue("$l: $w", plain.has(w) && plain.getString(w) != w)
        }
    }

    @Test fun theLogLineNeverHoldsTheTextAndTheReportKeepsFive() {
        val r = ChatStream.Refusal("no_answer", "check", 1, 7012, true, 2)
        val at = 1_700_000_000_000L
        val clockText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(at))
        assertEquals("$clockText PARTY no_answer step=check checks=2 retypes=1 ms=7012 stream", ChatRefusals.line(r, "PARTY", at))
        assertEquals("a channel's number is not kept", "CHANNEL", ChatRefusals.kind("CHANNEL:2"))
        assertEquals("OTHER", ChatRefusals.kind("Thrall"))
        assertEquals(listOf("Chat sends refused: none this run"), ChatRefusals.reportLines())
        repeat(7) { ChatRefusals.note(r.copy(sinceTapMs = it.toLong()), "GUILD", at) }
        val lines = ChatRefusals.reportLines()
        assertEquals("Chat sends refused: 7 this run (the last 5):", lines[0])
        assertEquals(6, lines.size)
        assertTrue(lines[1], lines[1].contains("GUILD no_answer") && lines[1].contains("ms=2 "))
        assertTrue(lines[5], lines[5].endsWith("ms=6 stream"))
    }

    @Test fun blockTallySaysWhenWhereAndTheTopThree() {
        val t0 = 1_700_000_000_000L
        val c = SimpleDateFormat("HH:mm:ss", Locale.US)
        fun o(fn: String) = JSONObject("""{"ev":"blocked","who":"WowCompanionChat","fn":"$fn","n":1}""")
        BlockTally.note(o("A()"), "CHAT", t0)
        BlockTally.note(o("B()"), "HOME", t0 + 1000)
        BlockTally.note(o("B()"), "HOME", t0 + 2000)
        BlockTally.note(o("C()"), "BAGS", t0 + 3000)
        BlockTally.note(o("D()"), "BAGS", t0 + 4000)
        BlockTally.note(o("C()"), "MAP", t0 + 5000)
        BlockTally.note(o("C()"), "MAP", t0 + 6000)
        assertEquals("Blocked actions this run: forbidden 0, blocked 7 (last: WowCompanionChat blocked C())" +
            "; first ${c.format(Date(t0))} in CHAT, last ${c.format(Date(t0 + 6000))} in MAP; most: C() 3, B() 2, A() 1", BlockTally.line())
    }
}
