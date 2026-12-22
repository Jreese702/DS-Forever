package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 738, long messages while streaming from a PC: 1.0.62 types a message again in parts Desktop takes, but the wait for the answer stayed
 * 7 s, asked once more, while every letter costs the PC 166 ms and more. So the first Send of a long message ended in "Not sent" and its
 * letters landed a little later. The wait now starts once the taps have gone out.
 *
 * The whole way, in one thread: [ChatStream] on the test's clock; TapBridge's worker, the real [DeskClicks.sendSplit], on a clock of its own
 * that runs ahead; Desktop by PadClick's own rules (one batch after the other, what waited 2.5 s dropped, 25 presses a second); Chat.lua's
 * buffers behind TapPad's repeat guard. Every press and every answer happens at its own time.
 */
class ChatLong738Test {
    private var clock = 0L
    private var streaming = true
    private val events = ArrayList<ChatStream.Event>()

    @After fun clean() = DeskClicks.reset()

    /** [slow] = how much longer than asked the PC's own waits run, for each tap; [net] one way to Desktop; [lag] a press to the app's ear */
    private inner class Pc(private val slow: Long = 0L, private val net: Long = 20L, private val lag: Long = 350L) : DeskClicks.Link {
        lateinit var chat: ChatStream
        // TapBridge's worker: its clock, the batch it is on, Desktop's answers on their way to it
        private var w = 0L
        private var batch: List<Pair<String, Int>> = emptyList()
        private var at = 0
        private var ids = 1L
        private val results = ArrayDeque<Pair<Long, JSONObject>>()
        /** what TapBridge.goingOut knows: the worker is on it until then, the last part's own time included */
        private var outUntil = 0L
        /** every batch handed over */
        val handed = ArrayList<List<Pair<String, Int>>>()
        // Desktop
        private var free = 0L
        private val second = ArrayDeque<Long>()
        val refused = ArrayList<String>()
        private val presses = ArrayDeque<Pair<Long, Pair<String, Int>>>()
        // Chat.lua
        private val body = StringBuilder()
        private val tgt = StringBuilder()
        private var into = body
        private var type = "SAY"
        private val last = HashMap<Pair<String, Int>, Long>()
        private val answers = ArrayDeque<Pair<Long, ChatStream.Heard>>()
        /** TapBridge.dropTyping at this time: the parts that would go after it don't */
        var dropAt = Long.MAX_VALUE
        /** the messages the game sent, and where each went ("GUILD", "WHISPER:Ann") */
        val said = ArrayList<String>()
        val saidTo = ArrayList<String>()
        /** what the add-on holds now: the type, the person, the words */
        fun holds() = Triple(type, tgt.toString(), body.toString())
        /** the n-th letter from now never lands; the n-th "report now" (15) from now never lands; nothing is ever answered */
        var loseLetter = 0
        var loseAsk = 0
        var mute = false

        fun hand(cells: List<Pair<String, Int>>, gap: Long): Boolean {
            handed += cells
            if (dead) return true                                         // (no link: the worker is through with it at once)
            w = maxOf(w, clock)
            batch = cells; at = 0
            val off = TapSpacing.offsets(cells, gap)
            val waits = cells.indices.map { if (it == 0) 0L else off[it] - off[it - 1] }
            DeskClicks.link = this
            val r = DeskClicks.sendSplit(ids++, { ids++ }, cells, cells.map { 1.0 to 1.0 }, waits, 1920.0, 1080.0, false, {},
                clock = { due(); w }, sleep = { w += it }, stop = { w >= dropAt })
            outUntil = w + r.tailMs
            return true
        }

        private fun due() { while (results.isNotEmpty() && results.first().first <= w) { val (t, r) = results.removeFirst(); DeskClicks.onResult(r, now = t) } }

        /** Desktop takes a part (PadClicker.Run) */
        override fun send(text: String): Boolean {
            val m = JSONObject(text)
            if (m.getString("t") != "pad_click") return true
            val taps = m.getJSONArray("taps"); val n = taps.length()
            val cells = batch.subList(at, at + n); at += n
            val arrived = w + net
            var t = maxOf(arrived, free)
            while (second.isNotEmpty() && t - second.first() >= 1000L) second.removeFirst()
            val why = if (t - arrived > 2_500L) "stale" else if (second.size + n > 25) "rate" else null
            val r = JSONObject().put("id", m.getLong("id"))
            if (why != null) { refused += why; r.put("state", "refused").put("why", why).put("n", 0) }
            else {
                for (i in 0 until n) { t += taps.getJSONObject(i).getLong("w") + slow; presses.addLast(t to cells[i]); t += 16L; second.addLast(t) }
                t += 30L; free = t
                r.put("state", "done").put("n", n)
            }
            results.addLast(t + net to r)
            if (at < batch.size) w = t + net                              // the worker waits for this answer before the next part
            due()
            return true
        }

        fun goingOut() = clock < outUntil
        fun quiet() = !goingOut() && presses.isEmpty() && answers.isEmpty()

        /** the connection went: nothing more is pressed or heard; the worker gives up on the part it waits for (its time and 4 s) */
        fun gone() { dead = true; presses.clear(); answers.clear(); outUntil = minOf(outUntil, clock + 25 * 166L + DeskClicks.PART_ANSWER_MS) }
        private var dead = false

        /** the presses and the answers whose time has come */
        fun step() {
            while (presses.isNotEmpty() && presses.first().first <= clock) presses.removeFirst().let { (t, c) -> press(t, c) }
            while (answers.isNotEmpty() && answers.first().first <= clock) chat.heard(answers.removeFirst().second)
        }

        private fun press(t: Long, c: Pair<String, Int>) {
            if (t - (last[c] ?: -1000L) < 250L) return                    // TapPad: a cell's own second press
            last[c] = t
            val (row, col) = c
            when {
                row == "chq" && col == ChatStream.TGT -> { into = tgt; say(t, "tgt") }
                row == "chq" && col == ChatStream.BODY -> if (loseAsk == 0 || --loseAsk > 0) { into = body; say(t, "body") }
                row == "chq" && col == ChatStream.CLEAR -> { into.setLength(0); say(t, "clear") }
                row == "chq" && col == ChatStream.SEND -> {
                    said += body.toString(); saidTo += if (type == "WHISPER") "WHISPER:$tgt" else type
                    body.setLength(0); say(t, "send")
                }
                row == "chq" && col in 16..22 -> type = ChatStream.TYPES.entries.first { it.value == col }.key
                row == "chs" && (col == 36 || col == 39) -> {}            // the spacers
                else -> if (loseLetter == 0 || --loseLetter > 0) into.append(when (row) { "chq" -> col + 8; "chr" -> col + 48; else -> col + 88 }.toChar())
            }
        }

        private fun say(t: Long, op: String) {
            if (!mute) answers.addLast(t + lag to ChatStream.Heard("chatt", op, true, null, type, body.length, ChatStream.hash(body.toString()),
                tgt.length, ChatStream.hash(tgt.toString()), if (into === tgt) "tgt" else "body"))
        }

        /** the checks asked by themselves (a retype's own 15 not counted; one asked again goes with a spacer in front) */
        fun checks() = handed.count { it.size <= 2 && it.last() == "chq" to ChatStream.BODY }
        fun sends() = handed.count { it == listOf("chq" to ChatStream.SEND) }
    }

    private fun stream(pc: Pc, goingOut: () -> Boolean = { pc.goingOut() }): ChatStream {
        val taps: (List<Pair<String, Int>>, Long) -> Boolean = { c, g -> pc.hand(c, g) }
        val s = made(taps, { streaming }, goingOut)
        pc.chat = s
        s.onEvent = { events += it }
        return s
    }

    /** by reflection, so that this file also runs - and fails - on 1.0.62, whose ChatStream has no goingOut */
    private fun made(taps: (List<Pair<String, Int>>, Long) -> Boolean, streaming: () -> Boolean, goingOut: () -> Boolean): ChatStream {
        val now: () -> Long = { clock }
        val c = ChatStream::class.java.constructors.first { k -> k.parameterTypes.none { it.simpleName == "DefaultConstructorMarker" } }
        return c.newInstance(*listOf<Any>(taps, now, false, ChatStream.MAX, streaming, goingOut).take(c.parameterCount).toTypedArray()) as ChatStream
    }

    /** the time goes on in steps of 10 ms, the view's tick every half second; until [done] or for [ms] */
    private fun run(pc: Pc, ms: Long, done: () -> Boolean = { false }) {
        val end = clock + ms
        while (clock < end && !done()) { clock += 10L; pc.step(); if (clock % 500L == 0L) pc.chat.tick() }
    }

    private fun text(letters: Int): String =
        "All hands to the bridge: we kill off the rest, then meet at the inn. ".repeat(4).take(letters - 1) + "!"

    /** [letters] typed in Guild and all landed but the one in the middle, lost on the way */
    private fun typedWithALostLetter(pc: Pc, letters: Int, goingOut: () -> Boolean = { pc.goingOut() }): ChatStream {
        val s = stream(pc, goingOut)
        s.setType("GUILD")
        pc.loseLetter = letters / 2
        assertTrue(s.setBody(text(letters)))
        run(pc, 200_000L) { pc.quiet() }
        assertTrue(pc.quiet()); assertEquals(letters, s.body.length)
        return s
    }

    /** each length on a PC that keeps its time and on one whose own waits run in 15.6 ms steps (21 ms more a tap); [check] gets the first
     *  Send's outcome: the PC, what it was, and how long it took */
    private fun eachLength(check: (pc: Pc, letters: Int, slow: Long, what: String, tookMs: Long) -> Unit) {
        for (slow in listOf(0L, 21L)) for (letters in listOf(10, 30, 35, 80, 150, 250)) {
            DeskClicks.reset(); events.clear()
            val pc = Pc(slow)
            val s = typedWithALostLetter(pc, letters)
            pc.handed.clear()
            val from = clock
            assertTrue(s.send())
            run(pc, 300_000L) { events.isNotEmpty() }
            check(pc, letters, slow, "$letters letters, slow $slow", clock - from)
        }
    }

    @Test fun anyLengthWithALostLetterGoesOutOnTheFirstSend() {
        val came = LinkedHashMap<String, String>()
        eachLength { pc, letters, _, what, took ->
            came[what] = if (events == listOf<ChatStream.Event>(ChatStream.Event.Sent)) "sent" else "$events after $took ms"
            if (came[what] == "sent") assertEquals("$what: said once, every letter", listOf(text(letters)), pc.said)
            assertTrue("$what: never two Sends", pc.sends() <= 1)
        }
        assertEquals(came.keys.associateWith { "sent" }, came)
    }

    /** the check right behind a retype reaches the game: Desktop takes every part, nothing is asked twice, no wait but the letters' own */
    @Test fun theCheckBehindARetypeIsNotLost() {
        eachLength { pc, letters, slow, what, took ->
            assertEquals("$what: refused by Desktop", emptyList<String>(), pc.refused)
            assertEquals("$what: typed again once; asked, and asked behind it", 1 to 2, pc.chat.lastRetypes to pc.checks())
            assertTrue("$what: $took ms", took <= (letters + 25) * (170L + slow) + 4_000L)
        }
    }

    /** a voice line sent straight away: its letters are still going out when Send is pressed, and none is lost */
    @Test fun aTextStillGoingOutIsWaitedFor() {
        val pc = Pc()
        val s = stream(pc)
        s.setType("GUILD"); s.setBody(text(250))
        assertTrue(s.send())
        run(pc, 300_000L) { events.isNotEmpty() }
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Sent), events)
        assertEquals(listOf(text(250)), pc.said)
        assertEquals("asked once, never typed again", 1 to 0, pc.checks() to s.lastRetypes)
    }

    /** as before: a check that never arrived is asked once more, now counted from when the letters had gone out */
    @Test fun aLostCheckIsStillAskedOnceMore() {
        val pc = Pc()
        val s = typedWithALostLetter(pc, 150)
        val before = pc.checks()
        pc.loseAsk = 3                                                    // the first check, the retype's own 15, then the check behind it
        assertTrue(s.send())
        run(pc, 300_000L) { events.isNotEmpty() }
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Sent), events)
        assertEquals(listOf(text(150)), pc.said)
        assertEquals("asked, asked behind the retype, asked once more", 3, pc.checks() - before)
        assertEquals(1, pc.sends())
    }

    @Test fun aPcThatNeverAnswersStillEndsInNotSent() {
        // the letters are pressed, but no answer ever comes: as before, 7 s and once more, whatever the length
        for (letters in listOf(30, 250)) {
            DeskClicks.reset(); events.clear()
            val pc = Pc()
            val s = typedWithALostLetter(pc, letters)
            pc.mute = true
            val from = clock
            assertTrue(s.send())
            run(pc, 300_000L) { events.isNotEmpty() }
            assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
            assertTrue("$letters letters: ${clock - from} ms", clock - from in 14_000L..16_000L)
            assertEquals("the text is kept", text(letters), s.body)
            assertEquals("never sent", 0, pc.sends())
        }
        // it goes away in the middle of a retype: not the minute the letters would have taken
        DeskClicks.reset(); events.clear()
        val pc = Pc()
        val s = typedWithALostLetter(pc, 250)
        assertTrue(s.send())
        run(pc, 10_000L)
        assertTrue(events.isEmpty() && s.sending)
        pc.gone()
        val from = clock
        run(pc, 300_000L) { events.isNotEmpty() }
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
        assertTrue("${clock - from} ms", clock - from <= 25_000L)
        assertEquals(0, pc.sends())
    }

    /** the taps' own word never ends (it hangs): the wait still does */
    @Test fun aWordThatNeverEndsHoldsNothingForGood() {
        for ((letters, atMost) in listOf(30 to 30_000L, 250 to 60_000L)) {
            DeskClicks.reset(); events.clear()
            val pc = Pc()
            var hangs = false
            val s = typedWithALostLetter(pc, letters) { hangs || pc.goingOut() }
            hangs = true; pc.mute = true
            val from = clock
            assertTrue(s.send())
            run(pc, 300_000L) { events.isNotEmpty() }
            assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
            assertTrue("$letters letters: ${clock - from} ms", clock - from <= atMost)
        }
    }

    /** the 1690 review (2026-12-22): on the device a spoken line sent straight away is typed at 0.17 s a letter, and from about 30 letters on the
     *  4 s were over before its check was tapped: "Not sent". The wait counts from when the letters have gone out there too; asked once, as ever */
    @Test fun onTheDeviceTheWaitStartsWhenTheLettersHaveGoneOut() {
        streaming = false
        for (letters in listOf(35, 60, 120)) {
            events.clear(); clock = 1_000L
            var out = true
            val s = made({ _, _ -> true }, { streaming }, { out })
            s.onEvent = { events += it }
            s.setType("PARTY"); s.setBody(text(letters))
            assertTrue(s.send())
            val typing = letters * 170L
            while (clock < 1_000L + typing) { clock += 500L; s.tick() }
            assertTrue("$letters letters, still being typed: ${events}", events.isEmpty() && s.sending)
            out = false
            clock += ChatStream.ANSWER_MS; s.tick()
            assertTrue(events.isEmpty())
            clock += 501L; s.tick()
            assertEquals("then 4 s", listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
            // a word of the taps that never ends holds nothing for good
            events.clear(); out = true
            assertTrue(s.send())
            repeat(200) { clock += 500L; s.tick() }
            assertEquals(1, events.size)
        }
    }

    @Test fun withoutAStreamNothingChanges() {
        streaming = false
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { streaming }, { false })
        s.onEvent = { events += it }
        s.setType("GUILD"); s.setBody(text(250))
        cells.clear()
        assertTrue(s.send())
        clock += ChatStream.ANSWER_MS
        s.tick()
        assertTrue("4 s", events.isEmpty())
        clock += 1
        s.tick()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
        assertEquals("asked once", listOf("chq" to ChatStream.BODY), cells)
        assertFalse(s.lastRefusal!!.streaming)
        // a preset too
        events.clear()
        s.setType("PARTY")
        assertTrue(s.quick(0))
        clock += ChatStream.ANSWER_MS + 1
        s.tick()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
    }

    /** review: the wall clock set back an hour after some letters went out: the next Send nobody answers still ends after its own two waits */
    @Test fun aClockSetBackDoesNotHoldTheNextSend() {
        var out = true
        clock = 7_200_000L
        val s = made({ _, _ -> true }, { true }, { out })
        s.onEvent = { events += it }
        s.setType("GUILD"); s.setBody(text(30)); s.tick()                 // going out
        out = false
        clock -= 3_600_000L
        assertTrue(s.send())
        repeat(2) { clock += ChatStream.STREAM_ANSWER_MS + 1; s.tick() }
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
        assertFalse(s.sending)
    }

    // ------------------------------------------------------------------------ from Send on the message is locked (the 1690 review, 2026-12-22)

    /** another tab opened under "Sending…" (All, to see whether it went; a whisper): the message goes where it was sent to, and only then the
     *  add-on learns the open tab's chat. Before, it was typed again with the new type: a Guild message in Say, or to the tab's person */
    @Test fun aTabOpenedWhileItIsSendingDoesNotMoveIt() {
        for (letters in listOf(30, 80, 200)) for (afterMs in listOf(500L, 5_000L)) for (whisper in listOf(false, true)) {
            DeskClicks.reset(); events.clear()
            val pc = Pc()
            val s = typedWithALostLetter(pc, letters)
            val what = "$letters letters, ${if (whisper) "a whisper's tab" else "All"} opened after $afterMs ms"
            assertTrue(s.send())
            run(pc, afterMs)
            if (whisper) s.setTarget("Ann")
            s.setType(if (whisper) "WHISPER" else "SAY")
            assertEquals("$what: the send's own chat", "GUILD", s.type)
            run(pc, 300_000L) { events.isNotEmpty() }
            assertEquals(what, listOf<ChatStream.Event>(ChatStream.Event.Sent), events)
            assertEquals(what, listOf(text(letters)) to listOf("GUILD"), pc.said to pc.saidTo)
            run(pc, 60_000L) { pc.quiet() }
            assertEquals("$what: after it, the open tab's", if (whisper) Triple("WHISPER", "Ann", "") else Triple("SAY", "", ""), pc.holds())
            assertEquals(if (whisper) "WHISPER" else "SAY", s.type)
            assertEquals("$what: one Send", 1, pc.sends())
        }
    }

    /** a whisper keeps its person, whoever's tab is opened meanwhile */
    @Test fun aWhisperGoesToItsOwnPerson() {
        val pc = Pc()
        val s = stream(pc)
        s.setTarget("Bob"); s.setType("WHISPER")
        pc.loseLetter = 50
        s.setBody(text(80)); run(pc, 60_000L) { pc.quiet() }
        assertTrue(s.send())
        run(pc, 3_000L)
        s.setTarget("Ann"); s.setType("WHISPER")
        run(pc, 300_000L) { events.isNotEmpty() }
        assertEquals(listOf(text(80)) to listOf("WHISPER:Bob"), pc.said to pc.saidTo)
        run(pc, 60_000L) { pc.quiet() }
        assertEquals(Triple("WHISPER", "Ann", ""), pc.holds())
    }

    /** the bar edited meanwhile, no Send pressed: the first message goes as it was, the new words wait in the add-on, never sent */
    @Test fun whatIsTypedWhileItIsSendingIsTheNextMessage() {
        val pc = Pc()
        val s = typedWithALostLetter(pc, 80)
        assertTrue(s.send())
        run(pc, 3_000L)
        s.setBody(""); s.setBody("b"); s.setBody("brb")
        run(pc, 300_000L) { events.isNotEmpty() }
        assertEquals(listOf(text(80)) to listOf("GUILD"), pc.said to pc.saidTo)
        run(pc, 60_000L) { pc.quiet() }
        assertEquals(Triple("GUILD", "", "brb"), pc.holds())
        assertEquals("brb", s.body)
        assertEquals("not sent by itself", 1, pc.sends())
    }

    /** words written BEHIND the message while it goes: those alone are typed after it, never the message a second time (37 s for 200 letters) */
    @Test fun wordsAddedBehindItAreTypedAlone() {
        for (letters in listOf(30, 200)) {
            DeskClicks.reset(); events.clear()
            val pc = Pc()
            val s = typedWithALostLetter(pc, letters)
            assertTrue(s.send())
            run(pc, 1_000L)
            s.setBody(text(letters) + " brb")
            run(pc, 300_000L) { events.isNotEmpty() }
            val before = pc.handed.sumOf { it.size }; val from = clock
            run(pc, 60_000L) { pc.quiet() }
            assertEquals(listOf(text(letters)) to listOf("GUILD"), pc.said to pc.saidTo)
            assertEquals(Triple("GUILD", "", "brb"), pc.holds())
            assertTrue("$letters letters: ${pc.handed.sumOf { it.size } - before} taps, ${clock - from} ms", pc.handed.sumOf { it.size } - before <= 6 && clock - from <= 3_000L)
        }
    }

    /** dropped while the person's name was being spelt: the name is spelt again before the next whisper - a quick phrase goes to whatever name is there */
    @Test fun aDroppedNameIsSpeltAgain() {
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { true }, { true })
        s.setTarget("Bob"); s.setType("WHISPER"); s.setBody("on my way"); assertTrue(s.send())
        s.drop(); cells.clear()
        s.setTarget("Bob")
        assertEquals("the name again", listOf("chq" to ChatStream.TGT, "chq" to ChatStream.CLEAR), cells.take(2))
        assertTrue(cells.size >= 6)
        cells.clear(); s.setTarget("Bob")
        assertEquals("once", emptyList<Pair<String, Int>>(), cells)
    }

    // ---- the 1690 review's last round (2026-12-22): the quick phrase and the spoken line's rest

    /** the add-on's answer to a 15: what it holds */
    private fun holds(ty: String, to: String, ok: Boolean = true) = ChatStream.Heard("chatt", "body", ok, if (ok) null else "the chat is not open", ty,
        0, ChatStream.hash(""), ChatStream.bytes(to), ChatStream.hash(to), "body")

    private fun quick(ok: Boolean, op: String, ty: String) = ChatStream.Heard("chatq", op, ok, if (ok) null else "the chat is not open", ty, -1, -1, -1, -1, "")

    /**
     * A quick phrase right behind a person's name that is still being typed: at once it went to whoever was spelt there before (Bobby for Ann) when
     * the letters were then stopped (the bar emptied: they are dropped, the phrase is not). It waits for the type's answer, which comes behind them
     */
    @Test fun aQuickPhraseWaitsForTheNameInFrontOfIt() {
        for (streaming in listOf(true, false)) {
            events.clear(); clock = 1_000L
            val cells = ArrayList<Pair<String, Int>>(); var out = false
            val s = made({ c, _ -> cells += c; true }, { streaming }, { out })
            s.onEvent = { events += it }
            s.setType("WHISPER"); s.setTarget("Bobby"); s.heard(quick(true, "type", "WHISPER")); s.heard(holds("WHISPER", "Bobby"))
            clock += 60_000L; cells.clear()
            assertTrue(s.quick(3))
            assertEquals("nothing on its way: at once, one tap", listOf("chq" to 3), cells)
            assertEquals(listOf<ChatStream.Event>(ChatStream.Event.QuickSent(3)), events)
            assertTrue("its letters are not to be stopped", s.phraseGoing)
            s.heard(quick(true, "send", "WHISPER")); assertFalse(s.phraseGoing); events.clear(); clock += 60_000L
            // Ann's tab, then Annabelle's: Ann's own answers, and a name half typed, let nothing go
            out = true; s.setTarget("Ann"); s.setTarget("Annabelle"); cells.clear()
            assertTrue(s.quick(3))
            assertFalse("not yet", "chq" to 3 in cells); assertTrue(events.isEmpty() && s.sending && s.canCallBack)
            cells.clear()
            for (h in listOf(quick(true, "type", "WHISPER"), holds("WHISPER", "Ann"), holds("WHISPER", "Anna"), holds("SAY", "Annabelle"))) s.heard(h)
            assertTrue("$cells", cells.isEmpty() && events.isEmpty())
            s.heard(holds("WHISPER", "Annabelle"))
            assertEquals("she stands there whole: now", listOf("chq" to 3), cells)
            assertEquals(listOf<ChatStream.Event>(ChatStream.Event.QuickSent(3)), events)
            // the bar emptied in between takes it back
            s.heard(quick(true, "send", "WHISPER")); events.clear(); s.setTarget("Bobby"); s.quick(4); cells.clear()
            s.drop(); s.heard(holds("WHISPER", "Bobby"))
            assertFalse("${cells}", "chq" to 4 in cells); assertTrue(events.isEmpty())
        }
    }

    /** a letter of the person's name was lost: spelt again by itself, and the phrase goes to the right one (it never went, whatever was pressed) */
    @Test fun aNameWithALostLetterIsSpeltAgainForAPhrase() {
        events.clear(); clock = 1_000L
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { true }, { false })
        s.onEvent = { events += it }
        s.setType("WHISPER"); s.setTarget("Annabelle"); clock += 60_000L
        assertTrue(s.quick(3)); clock += 5_000L; cells.clear()
        s.heard(holds("WHISPER", "Annbelle")); s.heard(holds("WHISPER", "Annbelle"))
        assertTrue("spelt again: $cells", "chq" to ChatStream.TGT in cells && "chq" to 3 !in cells)
        clock += 5_000L; s.heard(holds("WHISPER", "Annabelle"))
        assertTrue("$cells", cells.last() == "chq" to 3)
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.QuickSent(3)), events)
    }

    /** the check of a message called back was stopped with its letters: the next message's own answer is not thrown away for it */
    @Test fun aStoppedCheckOwesNothing() {
        events.clear(); clock = 1_000L
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { true }, { false })
        s.onEvent = { events += it }
        s.setBody("a long message that is called back"); assertTrue(s.send()); s.drop()
        s.setBody("omw"); clock += 1_500L
        assertTrue(s.send()); clock += 3_000L; s.tick()
        val whole = ChatStream.Heard("chatt", "body", true, null, "SAY", 3, ChatStream.hash("omw"), 0, ChatStream.hash(""), "body")
        clock += 1_000L; s.heard(whole)
        assertEquals("$cells", "chq" to ChatStream.SEND, cells.last())
        // ... and a phrase the same way
        s.drop(); events.clear(); s.setBody("x"); s.send(); s.drop(); clock += 1_500L
        assertTrue(s.quick(4)); clock += 2_000L; s.heard(holds("SAY", ""))
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.QuickSent(4)), events)
    }

    /** a 15 of a line given up is answered after it: no check is judged on that answer (a text with a letter lost was sent as whole) */
    @Test fun aGivenUpLinesAnswerIsNoChecks() {
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { true }, { false })
        s.setTarget("Bobby"); s.setBody("wait for me")                     // (two 15s or one: whatever was handed over)
        val fifteens = cells.count { it == "chq" to ChatStream.BODY }
        assertTrue(fifteens > 0)
        s.forget(); cells.clear(); s.setBody("we need one more healer")
        clock += 30_000L; s.forget(); s.setBody("we need one more healer")
        // straight after: its own check waits for the old answers, or their time
        val t = made({ c, _ -> cells += c; true }, { true }, { false })
        t.setTarget("Bobby"); t.forget(); t.setBody("one more healer"); cells.clear()
        assertTrue(t.send()); assertTrue("held back: $cells", cells.none { it == "chq" to ChatStream.BODY })
        clock += 3_000L; t.tick()
        assertTrue("asked in the end: $cells", cells.any { it == "chq" to ChatStream.BODY })
    }

    /** a TYPE cell pressed while nobody holds the chat is answered as a refused chatq "send": only a phrase's own refusal is one */
    @Test fun aRefusedTypeTapIsNoRefusedMessage() {
        val s = made({ _, _ -> true }, { false }, { false })
        s.onEvent = { events += it }
        s.setType("GUILD"); s.heard(quick(false, "send", "SAY"))
        assertTrue("$events", events.isEmpty())
        // a phrase out: refused once; its type refused: the phrase is over, once
        s.setType("GUILD"); s.heard(quick(true, "type", "GUILD")); clock += 60_000L
        assertTrue(s.quick(1)); events.clear()
        s.heard(quick(false, "send", "GUILD")); s.heard(quick(false, "send", "GUILD"))
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused("the chat is not open")), events)
        events.clear(); s.setType("PARTY"); assertTrue(s.quick(1))
        s.heard(quick(false, "send", "GUILD"))
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused("the chat is not open")), events)
        assertFalse(s.sending)
        clock += 60_000L; s.tick()
        assertEquals("never a second time", 1, events.size)
    }

    /** a line dropped, the next one said differently: one clear and its letters, never the old one's letters deleted singly (18.7 s for 6.7 s) */
    @Test fun aNewLineClearsTheOldOne() {
        val cells = ArrayList<Pair<String, Int>>()
        for (forgot in listOf(true, false)) {
            val s = made({ c, _ -> cells += c; true }, { true }, { false })
            s.setBody("need help with the quest at the mill")
            if (forgot) s.forget()
            cells.clear(); clock += 60_000L
            val line = "I need help with the quest on the hill please"
            s.setBody(line)
            assertEquals("one clear", 1, cells.count { it == "chq" to ChatStream.CLEAR })
            assertTrue("no single deletes: ${cells.size} cells for ${line.length} letters", cells.size <= line.length * 3 / 2)
            assertEquals(line, s.body)
        }
        // a few letters changed at the end: still those alone
        val s = made({ c, _ -> cells += c; true }, { true }, { false })
        s.setBody("see you at the inn"); cells.clear(); clock += 60_000L; s.setBody("see you at the bank")
        assertEquals(0, cells.count { it == "chq" to ChatStream.CLEAR }); assertTrue("$cells", cells.size <= 12)
    }

    /** a person's name refused by the add-on (a fight's room before its ENTER) is spelt again before the next whisper */
    @Test fun aRefusedNameIsSpeltAgain() {
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { false }, { false })
        s.setType("WHISPER"); s.setTarget("Bob")
        cells.clear(); s.setTarget("Bob"); assertTrue(cells.isEmpty())
        s.heard(ChatStream.Heard("chatt", "body", false, "the chat is not open", "WHISPER", -1, -1, -1, -1, ""))
        s.setTarget("Bob")
        assertEquals("chq" to ChatStream.TGT, cells.first())
    }

    /** a tab opened and left again changes nothing: not one tap more; a refused send lets the lock go too */
    @Test fun theLockEndsWithTheSend() {
        val pc = Pc()
        val s = typedWithALostLetter(pc, 30)
        assertTrue(s.send())
        run(pc, 500L)
        s.setType("SAY"); s.setTarget("Ann"); s.setTarget(""); s.setBody("x"); s.setBody(text(30)); s.setType("GUILD")
        run(pc, 300_000L) { events.isNotEmpty() }
        assertEquals(listOf("GUILD"), pc.saidTo)
        run(pc, 10_000L)
        assertEquals("nothing after the Send", listOf("chq" to ChatStream.SEND), pc.handed.last())
        // nobody answers: refused, the text kept - and the tab opened meanwhile is the add-on's now
        events.clear()
        s.setBody(text(30)); run(pc, 60_000L) { pc.quiet() }
        pc.mute = true
        assertTrue(s.send())
        s.setType("SAY")
        run(pc, 60_000L) { events.isNotEmpty() }
        assertTrue("$events", events.single() is ChatStream.Event.Refused)
        assertEquals("the line about it names the message's own chat", "GUILD", s.lastRefusal!!.type)
        run(pc, 10_000L)
        assertEquals(Triple("SAY", "", text(30)), pc.holds())
        assertFalse(s.sending)
    }

    /** a quick chat phrase waits for its type's answer: a tab opened in that moment does not take it along */
    @Test fun aPresetWaitingForItsTypeIsLockedToo() {
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { true }, { false })
        s.onEvent = { events += it }
        s.setType("PARTY")
        assertTrue(s.quick(3))
        s.setType("SAY")
        assertTrue("on its way", s.sending)
        cells.clear()
        s.heard(ChatStream.Heard("chatq", "type", true, null, "PARTY"))
        assertTrue("its type alone is no word on the person", cells.isEmpty())
        s.heard(holds("PARTY", ""))
        assertEquals("the phrase, then the open tab's type", listOf("chq" to 3, "chq" to ChatStream.TYPES.getValue("SAY")), cells)
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.QuickSent(3)), events)
        assertFalse(s.sending)
    }

    /** the add-on came back empty in the middle of a send: the message itself is typed again, never an empty one sent */
    @Test fun aReloadInTheMiddleTypesTheSameMessageAgain() {
        val cells = ArrayList<Pair<String, Int>>()
        val s = made({ c, _ -> cells += c; true }, { true }, { false })
        s.setTarget("Bob"); s.setType("WHISPER"); s.setBody("on my way")
        assertTrue(s.send())
        s.setBody("something else"); s.setTarget("Ann")
        cells.clear()
        s.addonRestarted()
        assertEquals("on my way" to "Bob", s.body to s.target)
        assertTrue("$cells", cells.size >= "on my way".length + 3)
    }

    /** hold to talk's B while a long line goes out: the letters stop at the part on its way, nothing is asked or sent for it any more, and the
     *  next message is said whole - what had landed of the dropped one is cleared first */
    @Test fun aLineGivenUpIsNotSentAndLeavesNoLetters() {
        for (letters in listOf(100, 250)) {
            DeskClicks.reset(); events.clear()
            val pc = Pc()
            val s = stream(pc)
            s.setType("PARTY")
            val from = clock
            pc.dropAt = from + 6_000L                                     // (the model's worker runs ahead of the clock: said to it first)
            s.setBody(text(letters)); assertTrue(s.send())
            run(pc, 6_000L)
            s.drop()
            assertFalse(s.sending); assertEquals("", s.body)
            s.tick(); run(pc, 20_000L) { pc.quiet() }
            assertTrue("$letters letters: quiet ${clock - from - 6_000L} ms after B", clock - from <= 6_000L + 6_000L)
            assertEquals("nothing said, no word of it", listOf<Any>(emptyList<String>(), emptyList<ChatStream.Event>()), listOf(pc.said.toList(), events.toList()))
            assertTrue("some of it had landed", pc.holds().third.isNotEmpty())
            // the composer's next message
            pc.dropAt = Long.MAX_VALUE
            s.setType("GUILD"); s.setBody("hello again")
            assertTrue(s.send())
            run(pc, 60_000L) { events.isNotEmpty() }
            assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Sent), events)
            assertEquals(listOf("hello again") to listOf("GUILD"), pc.said to pc.saidTo)
            assertEquals("cleared first, so not typed twice", 0, s.lastRetypes)
        }
    }

    /** a field (a mail, a search) goes to one place: its text follows the player during a send, as before */
    @Test fun aFieldIsNotLocked() {
        val s = ChatStream({ _, _ -> true }, { clock }, field = true, maxLen = 48)
        s.startField("copper"); s.setBody("copper ore")
        assertTrue(s.send())
        s.setBody("copper bar")
        assertEquals("copper bar", s.body)
    }

    /** a preset on a stream waits for its type's answer from when the type has gone out, too */
    @Test fun aPresetBehindALongLineWaitsForItsTurn() {
        var out = true
        val s = made({ _, _ -> true }, { true }, { out })
        s.onEvent = { events += it }
        s.setBody(text(150))                                              // on its way when the preset is picked
        s.setType("PARTY")
        assertTrue(s.quick(0))
        repeat(30) { clock += 500; s.tick() }
        assertTrue("15 s, the letters still going out", events.isEmpty())
        out = false
        clock += ChatStream.STREAM_ANSWER_MS; s.tick()
        assertTrue(events.isEmpty())
        clock += 1; s.tick()
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Refused(ChatStream.NO_ANSWER)), events)
    }
}
