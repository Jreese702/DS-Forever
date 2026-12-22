package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 738: [DeskClicks.leftMs], how long Desktop still presses what it has and has not answered. The next batch is held by it (DeskClicks'
 * AHEAD_MS) and the chat's wait for the game's answer starts at its end (TapBridge.goingOut, ChatStream.tick).
 */
class DeskClicksLeftTest {
    private var clock = 1_766_000_000_000L                       // (a wall clock, as TapBridge's)
    @After fun clean() = DeskClicks.reset()

    /** [n] taps 150 ms apart to a Desktop that answers nothing by itself */
    private fun send(id: Long, n: Int) {
        DeskClicks.link = DeskClicks.Link { true }
        assertTrue(DeskClicks.send(id, List(n) { "chr" to it }, List(n) { 1.0 to 1.0 }, List(n) { if (it == 0) 0L else 150L }, 1920.0, 1080.0, false, clock) {})
    }
    private fun answer(id: Long, state: String, n: Int) { DeskClicks.onResult(JSONObject().put("id", id).put("state", state).put("n", n), now = clock) }

    @Test fun batchesArePressedOneAfterTheOther() {
        assertEquals("nothing sent", 0L, DeskClicks.leftMs(clock))
        send(1, 10)
        assertEquals("nine waits, ten holds and the rest behind them", 9 * 150L + 10 * 16L + 30L, DeskClicks.leftMs(clock))
        send(2, 1)
        assertEquals("a second one behind it", 1_540L + 46L, DeskClicks.leftMs(clock))
        clock += 1_000L
        assertEquals(586L, DeskClicks.leftMs(clock))
        // the PC was quicker: the first is answered, the second starts now
        answer(1, "done", 10)
        assertEquals(46L, DeskClicks.leftMs(clock))
        answer(2, "done", 1)
        assertEquals(0L, DeskClicks.leftMs(clock))
    }

    @Test fun aPcThatNeverAnswersIsNotWaitedFor() {
        send(1, 3)
        clock += 378L
        assertEquals("its own time is over", 0L, DeskClicks.leftMs(clock))
        // the next one counts from when it was sent, not behind the silent one
        clock += 60_000L
        send(2, 1)
        assertEquals(46L, DeskClicks.leftMs(clock))
        // refused: nothing is pressed
        answer(2, "refused", 0)
        assertEquals(0L, DeskClicks.leftMs(clock))
    }

    @Test fun aClockSetBackLeavesNothingToWaitFor() {
        send(1, 10)
        clock -= 3_600_000L
        assertEquals(0L, DeskClicks.leftMs(clock))
    }
}
