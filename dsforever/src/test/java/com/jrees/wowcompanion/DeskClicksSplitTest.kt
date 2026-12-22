package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 738 (the player, 1.0.61: "Cannot send message via chat"; a long Guild message, streaming with Desktop clicks): Desktop refuses a
 * whole pad_click batch over PadClick.MaxTaps (32, "too_many") and one whose taps and the last second's clicks pass PadClick.MaxPerSecond
 * (25, "rate"). The Thor now sends a long batch as consecutive batches that fit, in order, the next only once the one before was
 * answered; the waits between taps are the batch's own; a part refused, cut short or unanswered stops the rest. And (2026-12-21) a batch
 * behind a long one is held until Desktop, which drops what waited 2.5 s in its queue, still takes it.
 */
class DeskClicksSplitTest {
    @After fun clean() = DeskClicks.reset()

    private var clock = 100_000L
    private val notes = ArrayList<String>()

    /** Desktop on the bridge: presses each batch at once (the clock moves by its waits, holds and tail), answers with [answer] */
    private inner class Desk(val answer: (Int, JSONObject) -> Pair<String, Int>? = { _, m -> "done" to m.getJSONArray("taps").length() })
        : DeskClicks.Link {
        val sent = ArrayList<JSONObject>()
        override fun send(text: String): Boolean {
            val m = JSONObject(text)
            sent += m
            if (m.getString("t") != "pad_click") return true
            val taps = m.getJSONArray("taps")
            val r = answer(sent.size, m) ?: return true                            // null: never answered
            var ms = 30L
            for (i in 0 until taps.length()) ms += taps.getJSONObject(i).getLong("w") + 16L
            clock += ms
            DeskClicks.onResult(JSONObject().put("id", m.getLong("id")).put("state", r.first).put("n", r.second)
                .apply { if (r.first != "done") put("why", if (r.first == "partial") "moved" else "rate") }, now = clock)?.let { notes += it }
            return true
        }
        fun taps(): List<JSONObject> = sent.filter { it.getString("t") == "pad_click" }
            .flatMap { m -> val a = m.getJSONArray("taps"); (0 until a.length()).map { a.getJSONObject(it) } }
    }

    private var ids = 500L
    private fun split(cells: List<Pair<String, Int>>?, n: Int, waits: List<Long>, fails: MutableList<String> = ArrayList(),
                      retry: Boolean = false, answerMs: Long = DeskClicks.PART_ANSWER_MS) =
        DeskClicks.sendSplit(ids, { ++ids }, cells, List(n) { (1000.0 + it) to 15.5 }, waits, 1920.0, 1080.0, retry, { fails += it },
            clock = { clock }, sleep = { clock += it }, answerMs = answerMs)

    /** the batch's waits as TapBridge makes them: no lead, then the in-batch spacing */
    private fun waitsOf(cells: List<Pair<String, Int>>, gap: Long): List<Long> {
        val at = TapSpacing.offsets(cells, gap)
        return cells.indices.map { i -> if (i == 0) 0L else at[i] - at[i - 1] }
    }

    @Test fun desktopsLimitsAreMirrored() {
        assertEquals(32, DeskClicks.MAX_TAPS)
        assertEquals(25, DeskClicks.MAX_PER_SECOND)
    }

    @Test fun aSixtyLetterGuildResyncGoesAsBatchesDesktopTakesInOrderWithItsOwnSpacing() {
        // the resync ChatStream hands over for a 60-letter Guild message (target, clear, body, clear, the letters, the type)
        val handed = ArrayList<Pair<List<Pair<String, Int>>, Long>>()
        val chat = ChatStream({ c, g -> handed += c to g; true }, { clock })
        chat.setType("GUILD")
        val text = (0 until 60).map { 'a' + (it % 26) }.joinToString("")
        chat.setBody(text)
        clock += 10_000L
        handed.clear()
        assertTrue(chat.resync())
        val (cells, gap) = handed.maxByOrNull { it.first.size }!!
        assertTrue("the resync is one long batch (${cells.size})", cells.size >= 60)
        val waits = waitsOf(cells, gap)

        val desk = Desk(); DeskClicks.link = desk
        val fails = ArrayList<String>()
        val r = split(cells, cells.size, waits, fails)
        assertTrue(r.ok); assertTrue(fails.isEmpty())
        val msgs = desk.sent
        assertTrue("split (${msgs.size})", msgs.size >= 3)
        for (m in msgs) {
            val k = m.getJSONArray("taps").length()
            assertTrue("$k taps", k in 1..DeskClicks.MAX_TAPS && k <= DeskClicks.MAX_PER_SECOND)
        }
        assertEquals(r.ids, msgs.map { it.getLong("id") })
        assertEquals("every id its own", r.ids.size, r.ids.toSet().size)
        // unchanged: every tap once, in order, and every wait the batch's own (a later part's first tap keeps the in-batch spacing)
        val taps = desk.taps()
        assertEquals(cells.size, taps.size)
        assertEquals(cells.indices.map { 1000.0 + it }, taps.map { it.getDouble("x") })
        assertEquals(waits, taps.map { it.getLong("w") })
    }

    @Test fun aBatchDesktopTakesWholeIsNotSplitAndALongerOneIs() {
        val desk = Desk(); DeskClicks.link = desk
        val cells = List(25) { "chr" to it }
        val r = split(cells, 25, waitsOf(cells, 150L))
        assertEquals(1, r.parts); assertEquals(1, desk.sent.size); assertEquals(25, desk.sent[0].getJSONArray("taps").length())
        assertEquals(listOf(ids), r.ids)
        // 32 taps (PadClick.MaxTaps): Desktop's per-second limit (25) refuses it whole ("rate"), so it goes in two
        clock += 10_000L; ids = 600L
        val long = List(32) { "chr" to (it % 30) }
        val r2 = split(long, 32, waitsOf(long, 150L))
        assertEquals(2, r2.parts)
        assertEquals(25, desk.sent[1].getJSONArray("taps").length())
        assertEquals(32, desk.taps().size - 25)
        // a single tap and a short batch: one message, as before
        clock += 10_000L; ids = 700L
        assertEquals(1, split(null, 1, listOf(0L)).parts)
    }

    @Test fun theNextPartFitsTheSecondBeforeIt() {
        val desk = Desk(); DeskClicks.link = desk
        val cells = List(40) { "chr" to (it % 30) }
        split(cells, 40, waitsOf(cells, 150L))
        // part 1: 25; Desktop's last second then holds ~6 of them (150 ms apart, a press held 16 ms), so part 2 is at most 19
        assertEquals(25, desk.sent[0].getJSONArray("taps").length())
        val second = desk.sent[1].getJSONArray("taps").length()
        assertTrue("$second", second <= 19)
        assertEquals(40, desk.taps().size)
    }

    /** Desktop's own per-second check (PadClick.Run): a press is noted after its hold; a batch is refused whole ("rate") when the presses
     *  of the second before its start and its taps pass MaxPerSecond. Answers at once (no network time: the tightest case) */
    private inner class RateDesk : DeskClicks.Link {
        val recent = ArrayDeque<Long>()
        var refused = 0; var pressed = 0
        override fun send(text: String): Boolean {
            val m = JSONObject(text)
            if (m.getString("t") != "pad_click") return true
            val taps = m.getJSONArray("taps")
            while (recent.isNotEmpty() && clock - recent.first() >= 1000L) recent.removeFirst()
            val r = JSONObject().put("id", m.getLong("id"))
            if (recent.size + taps.length() > DeskClicks.MAX_PER_SECOND) {
                refused++
                DeskClicks.onResult(r.put("state", "refused").put("why", "rate").put("n", 0), now = clock)
                return true
            }
            for (i in 0 until taps.length()) { clock += taps.getJSONObject(i).getLong("w") + 16L; recent.addLast(clock); pressed++ }
            clock += 30L
            DeskClicks.onResult(r.put("state", "done").put("n", taps.length()), now = clock)
            return true
        }
    }

    @Test fun noPartIsRefusedByDesktopsPerSecondCheckWhateverTheSpacing() {
        // review (issue 738): the estimate of Desktop's last second must never miss a press Desktop still counts
        for (gap in 0L..400L) {
            DeskClicks.reset(); clock += 10_000L
            val desk = RateDesk(); DeskClicks.link = desk
            val cells = List(70) { "chr" to (it % 30) }
            val fails = ArrayList<String>()
            val r = split(cells, 70, waitsOf(cells, gap), fails)
            assertTrue("gap $gap: ${desk.refused} refused, $fails", r.ok && desk.refused == 0 && fails.isEmpty())
            assertEquals("gap $gap", 70, desk.pressed)
        }
    }

    @Test fun anUnansweredBatchCountsAndAFullSecondIsWaitedOut() {
        // a batch of 10 sent and not answered yet: it runs first on the PC, so the next takes at most 15
        val quiet = Desk { _, _ -> null }; DeskClicks.link = quiet
        assertTrue(DeskClicks.send(1, List(10) { "chr" to it }, List(10) { 1.0 to 1.0 }, List(10) { 0L }, 1920.0, 1080.0, false, clock) {})
        assertEquals(10, DeskClicks.rateUsed(clock))
        val desk = Desk(); DeskClicks.link = desk
        val cells = List(15) { "chr" to it }
        assertEquals(1, split(cells, 15, waitsOf(cells, 150L)).parts)
        DeskClicks.reset(); desk.sent.clear(); DeskClicks.link = desk
        // 25 taps pressed just now with no spacing: nothing fits until they age out; held (not refused), then sent
        val busy = List(25) { "chr" to it }
        split(busy, 25, List(25) { 0L })
        val before = clock
        split(listOf("chr" to 1), 1, listOf(0L))
        assertTrue("held ${clock - before} ms", clock - before in 1..DeskClicks.RATE_HOLD_MS)
        assertEquals(2, desk.sent.size)
    }

    /** Desktop with its queue (PadClicker): one batch after the other, each in its own time; one that waited more than 2.5 s there is dropped
     *  ("stale"). Its answers come once the clock has reached them ([due]) */
    private inner class QueueDesk : DeskClicks.Link {
        private var free = 0L
        private val answers = ArrayDeque<Pair<Long, JSONObject>>()
        val pressed = ArrayList<Long>()
        var stale = 0
        override fun send(text: String): Boolean {
            val m = JSONObject(text)
            if (m.getString("t") != "pad_click") return true
            val taps = m.getJSONArray("taps")
            var t = maxOf(clock, free)
            val r = JSONObject().put("id", m.getLong("id"))
            if (t - clock > 2_500L) { stale++; r.put("state", "refused").put("why", "stale").put("n", 0) }
            else {
                for (i in 0 until taps.length()) { t += taps.getJSONObject(i).getLong("w"); pressed += t; t += 16L }
                t += 30L; free = t
                r.put("state", "done").put("n", taps.length())
            }
            answers.addLast(t to r)
            return true
        }
        fun due() { while (answers.isNotEmpty() && answers.first().first <= clock) { val (t, r) = answers.removeFirst(); DeskClicks.onResult(r, now = t) } }
    }

    @Test fun aBatchBehindALongOneIsNeverDroppedAsTooOld() {
        // issue 738: the chat's check (one tap) goes right behind the last part of a retype. Behind 16 taps and more it waited over 2.5 s in
        // Desktop's queue and was dropped, so the game was never asked
        for (n in 1..25) {
            DeskClicks.reset(); clock += 10_000L
            val desk = QueueDesk(); DeskClicks.link = desk
            fun go(cells: List<Pair<String, Int>>) = DeskClicks.sendSplit(++ids, { ++ids }, cells, List(cells.size) { 1.0 to 1.0 }, waitsOf(cells, 150L),
                1920.0, 1080.0, false, {}, clock = { desk.due(); clock }, sleep = { clock += it })
            assertTrue(go(List(n) { "chr" to it }).ok)
            val from = clock
            assertTrue(go(listOf("chq" to 15)).ok)
            val held = clock - from
            clock += 10_000L; desk.due()
            assertEquals("$n taps before it", 0, desk.stale)
            assertEquals(n + 1, desk.pressed.size)
            // held here instead of in Desktop's queue: it is still pressed straight after the long batch, and behind a short one it goes at once
            assertEquals("$n taps before it: the last one's hold and the batch's rest", 46L, desk.pressed.last() - desk.pressed[n - 1])
            if (n <= 9) assertEquals("$n taps before it", 0L, held)
        }
    }

    @Test fun aRefusedPartStopsTheRest() {
        val desk = Desk { k, m -> if (k == 2) "refused" to 0 else "done" to m.getJSONArray("taps").length() }; DeskClicks.link = desk
        val cells = List(65) { "chr" to (it % 30) }
        val fails = ArrayList<String>()
        val r = split(cells, 65, waitsOf(cells, 150L), fails)
        assertFalse(r.ok)
        assertEquals("nothing after the refused part", 2, desk.sent.size)
        assertEquals(listOf("Too many presses at once: nothing was pressed"), fails)
        assertTrue(notes.toString(), notes.single().contains("refused (rate), 0 pressed, ") && notes.single().endsWith("later taps not sent"))
        assertTrue("nothing sent again", DeskClicks.takePartials().isEmpty())
    }

    @Test fun aPartCutShortSendsItsUnpressedCellsAndTheRestOnceMoreInOrder() {
        val desk = Desk { k, m -> if (k == 1) "partial" to 3 else "done" to m.getJSONArray("taps").length() }; DeskClicks.link = desk
        val cells = List(40) { "chr" to it }
        val r = split(cells, 40, waitsOf(cells, 150L))
        assertFalse(r.ok)
        assertEquals(1, desk.sent.size)
        assertEquals(listOf(r.ids[0] to cells.drop(3)), DeskClicks.takePartials())
        // a retry's part cut short: never again, and nothing after it
        desk.sent.clear(); clock += 10_000L
        val r2 = split(cells, 40, waitsOf(cells, 150L), retry = true)
        assertEquals(1, r2.parts); assertTrue(DeskClicks.takePartials().isEmpty())
    }

    @Test fun aPartNeverAnsweredStopsTheRest() {
        val desk = Desk { _, _ -> null }; DeskClicks.link = desk
        val cells = List(30) { "chr" to it }
        val fails = ArrayList<String>()
        val r = split(cells, 30, List(30) { 0L }, fails, answerMs = 0L)
        assertFalse(r.ok)
        assertEquals(1, desk.sent.size)
        assertEquals(listOf("The PC didn't answer: the rest was not sent"), fails)
        // its late "partial" does not send the rest either
        DeskClicks.onResult(JSONObject().put("id", r.ids[0]).put("state", "partial").put("why", "moved").put("n", 2), now = clock)
        assertEquals(listOf(r.ids[0] to cells.subList(2, 25)), DeskClicks.takePartials())
    }

    @Test fun noLinkSendsNothing() {
        val fails = ArrayList<String>()
        val r = split(List(3) { "chr" to it }, 3, List(3) { 0L }, fails)
        assertFalse(r.ok); assertEquals(0, r.parts)
        assertEquals(listOf("The PC's connection dropped: nothing was sent"), fails)
    }
}
