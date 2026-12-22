package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Safety dr1 (a player, 2026-12-15: PC controls changed until DS Forever was disabled): the fallback hello when the restore tap never lands */
class DriveHelloTest {
    private val idleDoc = JSONObject("""{"type":"drive","v":"dr1","on":false,"n":0,"pad":{"v":"pad29","rows":{"keytest":54}}}""")
    private val onDoc = JSONObject("""{"type":"drive","v":"dr1","on":true,"via":"restore","n":1}""")

    @Test fun theRestoreTapLandingSendsNothing() {
        val d = DriveHello()
        d.onDrive(idleDoc, current = true, now = 0L)
        d.onDrive(onDoc, current = true, now = 2_000L)
        assertFalse(d.due(60_000L, live = true))
        assertEquals(false, d.idle)
    }

    @Test fun stillIdleAfterTheRestoreWindowClicksKeytestAFewTimesAtMost() {
        val d = DriveHello()
        d.onDrive(idleDoc, current = true, now = 0L)
        assertFalse("the restore tap's own window first", d.due(DriveHello.WAIT_MS - 1, live = true))
        assertTrue(d.due(DriveHello.WAIT_MS, live = true))
        assertFalse("spaced", d.due(DriveHello.WAIT_MS + 1_000L, live = true))
        assertTrue(d.due(DriveHello.WAIT_MS + DriveHello.GAP_MS, live = true))
        assertTrue(d.due(DriveHello.WAIT_MS + 2 * DriveHello.GAP_MS, live = true))
        assertFalse("at most MAX_TRIES a load", d.due(DriveHello.WAIT_MS + 9 * DriveHello.GAP_MS, live = true))
        assertEquals(54, d.pad!!.optJSONObject("rows")!!.optInt("keytest"))
    }

    @Test fun aLoadingScreensRepeatKeepsTheFirstMoment() {
        val d = DriveHello()
        d.onDrive(idleDoc, current = true, now = 0L)
        d.onDrive(idleDoc, current = true, now = 10_000L)
        assertTrue(d.due(DriveHello.WAIT_MS, live = true))
    }

    @Test fun notLiveOrReplayedOrAfterAReloadSendsNothing() {
        val d = DriveHello()
        d.onDrive(idleDoc, current = false, now = 0L)
        assertNull("a replayed word proves nothing", d.idle)
        assertFalse(d.due(60_000L, live = true))
        d.onDrive(idleDoc, current = true, now = 0L)
        assertFalse("the game not live", d.due(60_000L, live = false))
        d.freshLogin()
        assertNull(d.idle)
        assertFalse("a reload: its own idle word first", d.due(120_000L, live = true))
        d.onDrive(idleDoc, current = true, now = 120_000L)
        assertTrue("a new load gets its own tries", d.due(120_000L + DriveHello.WAIT_MS, live = true))
    }

    /** Safety dr2: the add-ons were told goodbye (the handheld had gone) and the same app is back: its tries start afresh */
    @Test fun idleAgainAfterItWasDrivenGetsItsOwnTries() {
        val d = DriveHello()
        d.onDrive(idleDoc, current = true, now = 0L)
        for (i in 0 until DriveHello.MAX_TRIES) assertTrue(d.due(DriveHello.WAIT_MS + i * DriveHello.GAP_MS, live = true))
        d.onDrive(onDoc, current = true, now = 40_000L)
        assertFalse(d.due(90_000L, live = true))
        d.onDrive(JSONObject("""{"type":"drive","v":"dr2","on":false,"bye":1,"via":"desktop"}"""), current = true, now = 100_000L)
        assertFalse("the restore tap's own window first", d.due(100_000L + DriveHello.WAIT_MS - 1, live = true))
        assertTrue(d.due(100_000L + DriveHello.WAIT_MS, live = true))
        assertEquals("the pad of the first idle word stays", 54, d.pad!!.optJSONObject("rows")!!.optInt("keytest"))
    }
}
