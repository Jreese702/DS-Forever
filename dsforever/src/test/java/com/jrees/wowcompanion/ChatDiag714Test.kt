package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Issue 714 (every Party send while streaming: "no_answer step=check checks=4 retypes=2", and the report could not say why):
 * DIAGNOSTICS FIRST. The next problem report says the click route (Desktop clicks / touch on the stream / local) with the link's
 * history and Desktop's version and caps; the recent press results (Desktop's refusals and cut batches, posted presses unseen, re-sends,
 * landings), text-free; the last chatt answer heard before each give-up; and ChatView's refusal line under the one chat tag the
 * report keeps. Never the typed text.
 */
class ChatDiag714Test {
    private var clock = 0L
    @After fun clean() { ChatRefusals.reset(); DeskClicks.reset() }

    private fun hhmmss(ms: Long) = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))

    // ---- (c) the last answer heard, in the refusal's line

    /** the 714 shape: two checks answered with a buffer that does not match, then silence until the give-up */
    @Test fun theLastAnswerBeforeTheGiveUpIsInTheLine() {
        val cells = ArrayList<Pair<String, Int>>()
        val s = ChatStream({ c, _ -> cells.addAll(c); true }, { clock }, streaming = { true })
        s.setType("PARTY")
        s.setBody("give me five")
        assertTrue(s.send())
        fun answer(len: Int, n: Int) = s.heard(ChatStream.Heard("chatt", "body", true, null, "PARTY", len, 1, 0, ChatStream.hash(""), "body", false, n = n))
        clock += 500; answer(3, 101)                    // check 1: answered, wrong buffer -> re-type (its resync taps a 15 of its own)
        clock += 300; answer(4, 102)                    // the resync's own 15 answered
        clock += 200; answer(5, 103)                    // check 2: answered, wrong buffer -> re-type
        val lastAt = clock
        clock += ChatStream.STREAM_ANSWER_MS + 1; s.tick()    // check 3: no answer -> asked once more
        clock += ChatStream.STREAM_ANSWER_MS + 1; s.tick()    // check 4: no answer -> given up
        val r = s.lastRefusal!!
        assertEquals("no_answer", r.reason); assertEquals(2, r.retypes); assertEquals(4, r.asked)
        val h = r.heard!!
        assertEquals("body", h.op); assertEquals(103, h.n); assertFalse(h.lenOk); assertEquals(clock - lastAt, h.msBefore)
        assertEquals(3, h.answers)
        val line = ChatRefusals.line(r, "PARTY", 0L, "desktop")
        assertTrue(line, line.endsWith(" stream desktop heard body n=103 len=no ${clock - lastAt}ms before, 3 this send"))
        assertFalse("never the text", line.contains("give") || line.contains("five"))
        assertTrue(line, ProblemReport.chatDiagOk("not sent: $line"))
    }

    @Test fun nothingHeardSaysNone() {
        val s = ChatStream({ _, _ -> true }, { clock }, streaming = { false })
        s.setBody("hello there")
        s.send()
        clock += ChatStream.ANSWER_MS + 1; s.tick()
        val line = ChatRefusals.line(s.lastRefusal!!, "SAY", 0L)
        assertTrue(line, line.endsWith(" local heard none, 0 this send"))
        assertTrue(ProblemReport.chatDiagOk("not sent: $line"))
    }

    @Test fun aMatchingLengthSaysYesAndAnOddOpIsNeverKeptAsWords() {
        val r = ChatStream.Refusal("no_answer", "check", 0, 7000, true, 2, ChatStream.LastHeard("key", 7, true, 300, 1))
        assertTrue(ChatRefusals.line(r, "GUILD", 0L, "touch").endsWith(" stream touch heard key n=7 len=yes 300ms before, 1 this send"))
        val odd = r.copy(heard = ChatStream.LastHeard("Hello there", 7, true, 300, 1))
        val line = ChatRefusals.line(odd, "GUILD", 0L)
        assertTrue(line, line.contains("heard other n=7")); assertFalse(line.contains("Hello"))
        assertEquals("a refusal without the facts keeps 708's line", "${hhmmss(0L)} SAY no_answer step=check checks=1 retypes=0 ms=5 local",
            ChatRefusals.line(ChatStream.Refusal("no_answer", "check", 0, 5, false, 1), "SAY", 0L))
        assertEquals("desktop", ChatRefusals.routeWord(DeskClicks.Route.DESKTOP))
        assertEquals("touch", ChatRefusals.routeWord(DeskClicks.Route.STREAM_TOUCH))
        assertEquals("", ChatRefusals.routeWord(DeskClicks.Route.LOCAL))
    }

    // ---- (d) the one chat tag the report keeps, and only its own line shape

    @Test fun theDiagTagGoesThroughAndNoOtherChatTag() {
        assertTrue(ProblemReport.ourTag(ProblemReport.CHAT_DIAG_TAG))
        assertFalse(ProblemReport.ourTag("WCCHAT")); assertFalse(ProblemReport.ourTag("WCWHISPER")); assertFalse(ProblemReport.ourTag("WCCHATX"))
        val ok = "not sent: 00:33:40 PARTY no_answer step=check checks=4 retypes=2 ms=14669 stream desktop heard body n=102 len=no 7012ms before, 2 this send"
        assertTrue(ProblemReport.chatDiagOk(ok))
        assertTrue(ProblemReport.chatDiagOk("not sent: 00:33:40 PARTY no_answer step=check checks=4 retypes=2 ms=14669 stream"))
        // anything else under the tag never reaches a report: words, a name, a whisper's text
        assertFalse(ProblemReport.chatDiagOk("not sent: hello everyone"))
        assertFalse(ProblemReport.chatDiagOk("$ok Jaina"))
        assertFalse(ProblemReport.chatDiagOk("Jaina: lol"))
    }

    @Test fun logsKeepTheRefusalLineAndDropAnyOtherChatLine() {
        fun l(tag: String, msg: String) = "12-17 00:33:40.000  2000  2000 W $tag: $msg"
        val good = "not sent: 00:33:40 PARTY no_answer step=check checks=4 retypes=2 ms=14669 stream desktop heard none, 0 this send"
        val raw = listOf(l(ProblemReport.CHAT_DIAG_TAG, good), l(ProblemReport.CHAT_DIAG_TAG, "not sent: give me five"),
            l("WCCHAT", "Jaina: hi"), l("WCLOG", "B look ON (room CHAT)"))
        val r = ProblemReport.build(0L, "chat", ProblemReport.Facts("1.0.60 (1681)", "543", "?", "Thor", emptyList()), emptyList(), raw,
            emptyList(), false, emptyList())
        val logs = r.files.first { it.first == "logs.txt" }.second
        assertTrue(logs, logs.contains(good))
        assertFalse(logs.contains("give me five")); assertFalse(logs.contains("Jaina: hi")); assertFalse(logs.contains("Jaina"))
        assertTrue(logs.contains("B look ON"))
    }

    // ---- (b) the recent press results, text-free

    @Test fun pressNotesKeepOnlyPressResultsAndNeverTheLetters() {
        // the add-on's ring of presses IS the typed text in cells: never kept
        assertNull(ProblemReport.pressNote("landed n=40: chs:15 chs:17 chs:30 chs:13 chq:24 chs:13"))
        assertNull(ProblemReport.pressNote("drive: keytest hello sent"))
        // a re-sent batch: the controls stay, a run of letters is only its count, a lone letter only its row
        assertEquals("sent again (nudged): chq:14 chq:13 <4 letters> chq:15 chq:13 chs:# chq:17",
            ProblemReport.pressNote("sent again (nudged): chq:14 chq:13 chs:15 chs:17 chs:30 chs:13 chq:15 chq:13 chs:20 chq:17"))
        assertEquals("sent again (partial of batch 12): <3 letters>", ProblemReport.pressNote("sent again (partial of batch 12): chr:17 chs:17 chq:32"))
        // one press: a letter cell hides every chat column in the line (TapCal names the same column twice)
        val off = ProblemReport.pressNote("tap landed off: chs:13 (rows y 20.0-22.0, aimed 21.5) pressed chq:13 seen at y 17.0 (desktop click)")!!
        assertEquals("tap landed off: chs:# (rows y 20.0-22.0, aimed 21.5) pressed chq:# seen at y 17.0 (desktop click)", off)
        assertEquals("tap landed off: pnav:3 (rows y 14.0-16.0, aimed 15.5) pressed chq:3 seen at y 16.0",
            ProblemReport.pressNote("tap landed off: pnav:3 (rows y 14.0-16.0, aimed 15.5) pressed chq:3 seen at y 16.0"))
        assertEquals("desktop clicks: posted presses landing again (chr:#)",
            ProblemReport.pressNote("desktop clicks: posted presses landing again (chr:33)"))
        assertEquals("desktop click: batch 41 refused (busy), 0 pressed", ProblemReport.pressNote("desktop click: batch 41 refused (busy), 0 pressed"))
        assertEquals("desktop click: batch 42 partial, 3 pressed, the rest sent again",
            ProblemReport.pressNote("desktop click: batch 42 partial, 3 pressed, the rest sent again"))
        assertEquals("desktop clicks: posted presses not landing (2 batches unseen); no fallback",
            ProblemReport.pressNote("desktop clicks: posted presses not landing (2 batches unseen); no fallback"))
        assertTrue(ProblemReport.pressNote("tap calibration (stream): seen = y x0.9800 +1.50 (aimed 16.5/119.5, seen 16.0/118.0)")!!.startsWith("tap calibration"))
        // the control cells (check, send, the types, show / hide on the top screen) are not text
        assertFalse(ProblemReport.letterCell("chq", 15)); assertFalse(ProblemReport.letterCell("chq", 23)); assertFalse(ProblemReport.letterCell("chs", 39))
        assertFalse(ProblemReport.letterCell("chs", 36)); assertFalse(ProblemReport.letterCell("chcmd", 0)); assertFalse(ProblemReport.letterCell("pnav", 5))
        assertTrue(ProblemReport.letterCell("chq", 24)); assertTrue(ProblemReport.letterCell("chr", 0)); assertTrue(ProblemReport.letterCell("chs", 38))
        assertTrue(ProblemReport.letterCell("chcmd", 2)); assertTrue(ProblemReport.letterCell("chcmd", 3))
    }

    /** every letter the chat can type, sent as a whole message, never comes back out of a note */
    @Test fun noMessageCanBeReadBackFromANote() {
        val msg = "Hi! Meet at 7, ok? ~fine~"
        val cells = msg.flatMap { ChatStream.cellsOf(it)!! }
        val note = "sent again (nudged): chq:13 " + cells.joinToString(" ") { "${it.first}:${it.second}" } + " chq:15"
        val kept = ProblemReport.pressNote(note)!!
        for ((op, col) in cells) if (ProblemReport.letterCell(op, col)) assertFalse(kept, kept.contains("$op:$col "))
        assertEquals("sent again (nudged): chq:13 <${cells.size} letters> chq:15", kept)
        // a single-letter note of each cell
        for (c in 32..126) {
            val cell = ChatStream.cellOf(c.toChar()) ?: continue
            val k = ProblemReport.pressNote("tap landed off: ${cell.first}:${cell.second} (rows y 1.0-3.0, aimed 2.5) pressed chq:${cell.second}")!!
            assertFalse(k, Regex("""ch[a-z]+:\d""").containsMatchIn(k))
        }
    }

    /** the review: the row the game saw a letter's press on can be a NON-chat row, with the same column - hidden all the same */
    @Test fun aLetterPressedOnAnotherRowNeverSaysItsColumn() {
        for (c in 32..126) {
            val cell = ChatStream.cellOf(c.toChar()) ?: continue
            if (!ProblemReport.letterCell(cell.first, cell.second)) continue
            val k = ProblemReport.pressNote("tap landed off: ${cell.first}:${cell.second} (rows y 1.0-3.0, aimed 2.5) pressed pnav:${cell.second}" +
                " seen at y 4.0; ${cell.first} aim nudged +1.00, sent again")!!
            assertFalse(k, Regex(""":\d""").containsMatchIn(k))
            val e = ProblemReport.pressNote("tap on a row edge: ${cell.first}:${cell.second} (rows y 1.0-3.0, aimed 2.5) seen at y 2.9; x")!!
            assertFalse(e, Regex(""":\d""").containsMatchIn(e))
        }
        // a column past an Int is hidden, never a throw
        assertEquals("sent again (nudged): chq:#", ProblemReport.pressNote("sent again (nudged): chq:99999999999"))
    }

    /** a quick phrase's refusal counts only its own answers, not the last send's */
    @Test fun aQuickRefusalCountsItsOwnAnswers() {
        val s = ChatStream({ _, _ -> true }, { clock }, streaming = { true })
        s.setType("PARTY"); s.setBody("abc"); s.send()
        s.heard(ChatStream.Heard("chatt", "body", true, null, "PARTY", 3, 1, 0, ChatStream.hash(""), "body", false, n = 5))
        for (i in 0 until 20) { if (s.lastRefusal != null) break; clock += ChatStream.STREAM_ANSWER_MS + 1; s.tick() }
        assertTrue(s.lastRefusal!!.heard!!.answers >= 1)
        s.setType("GUILD")
        s.quick(0)
        s.heard(ChatStream.Heard("chatq", "send", false, "no", "GUILD", n = 6))
        assertEquals(0, s.lastRefusal!!.heard!!.answers)
    }

    @Test fun pressLinesHeadingAndTheReCheck() {
        assertEquals(listOf("Recent press results: none this run"), ProblemReport.pressLines(emptyList()))
        val lines = ProblemReport.pressLines(listOf("00:34:01 desktop click: batch 9 refused (rate), 0 pressed",
            "00:34:02 landed n=3: chs:1 chs:2 chs:3", "00:34:03 sent again (nudged): chs:1 chs:2"))
        assertEquals(listOf("Recent press results (the last 2, oldest first; no text):", "  00:34:01 desktop click: batch 9 refused (rate), 0 pressed",
            "  00:34:03 sent again (nudged): <2 letters>"), lines)
    }

    // ---- (a) the click route

    @Test fun theRouteLineSaysTheRouteTheLinkAndDesktop() {
        DeskClicks.reset()
        assertEquals(0, DeskClicks.linkSets)
        DeskClicks.link = DeskClicks.Link { true }
        DeskClicks.link = null
        DeskClicks.link = DeskClicks.Link { true }
        assertEquals(2, DeskClicks.linkSets); assertEquals(1, DeskClicks.linkDrops); assertTrue(DeskClicks.linkChangedAt > 0)
        DeskClicks.welcomed("0.2.59", listOf("pad_click", "polestar_sync", "bad cap!"))
        assertEquals("0.2.59", DeskClicks.desktopVersion); assertEquals(listOf("pad_click", "polestar_sync", "badcap"), DeskClicks.desktopCaps)
        val line = ProblemReport.clickRouteLine(DeskClicks.Route.DESKTOP, true, 2, 1, 0L, "0.2.59", listOf("pad_click", "polestar_sync"),
            postSeen = true, unseenSaid = 1, missesNow = 0)
        assertEquals("Click route: Desktop clicks on the PC; Desktop click link set (set 2x, dropped 1x this run); Desktop 0.2.59, caps " +
            "pad_click polestar_sync; posted presses seen: yes, not landing said 1x, unseen in a row now 0", line)
        val touch = ProblemReport.clickRouteLine(DeskClicks.Route.STREAM_TOUCH, false, 0, 0, 0L, "", emptyList(), false, 0, 0)
        assertTrue(touch, touch.startsWith("Click route: touch on the stream (no Desktop clicks); Desktop click link not set (set 0x, dropped 0x this run); Desktop's version and caps not said"))
        assertTrue(ProblemReport.clickRouteLine(DeskClicks.Route.LOCAL, false, 0, 0, 0L, "", emptyList(), false, 0, 0).startsWith("Click route: local (the launcher)"))
        DeskClicks.reset()
        assertEquals(0, DeskClicks.linkSets); assertEquals("", DeskClicks.desktopVersion)
    }
}
