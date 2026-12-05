package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.jrees.wowcompanion.LidSleep.Level as Lv
import com.jrees.wowcompanion.PerformanceTileModel as PT

/**
 * SLEEP (the user's ruling 2026-12-05, [LidSleep]): the level table, the timers / state machine (lid close -> rested -> 1 min -> logout;
 * a fight delays; a lid open cancels; the heat guard), the note on wake, the Performance tile's band and the start page's prompt.
 */
class LidSleepTest {
    private val M = LidSleep.MIN

    private fun look(inWorld: Boolean = true, resting: Boolean = false, fight: Boolean = false, live: Boolean = true,
                     temp: Double? = 70.0, up: Boolean = true) = LidSleep.Look(up, inWorld, resting, fight, live, temp)

    /** a machine whose lid closed at t=0 with [level]'s timers; its log kept */
    private fun closed(level: LidSleep.Level = Lv.STANDARD, log: MutableList<String> = ArrayList()): LidSleep.Machine {
        val m = LidSleep.Machine { log += it }
        assertEquals(LidSleep.Act.Cool, m.lidClosed(0L, LidSleep.timers(level), gameUp = true))
        return m
    }

    @Test fun theLevelTable() {
        assertNull(LidSleep.timers(Lv.OFF))
        assertEquals(LidSleep.Timers(5 * M, 30 * M), LidSleep.timers(Lv.GENTLE))
        assertEquals(LidSleep.Timers(1 * M, 10 * M), LidSleep.timers(Lv.STANDARD))
        assertEquals(LidSleep.Timers(0L, 2 * M), LidSleep.timers(Lv.STRICT))
        assertEquals(LidSleep.Timers(15 * M, 45 * M), LidSleep.timers(Lv.CUSTOM, 15, 45))
        // Custom's minutes snap to their steps
        assertEquals(LidSleep.Timers(0L, 2 * M), LidSleep.timers(Lv.CUSTOM, -3, 1))
        assertEquals(Lv.STANDARD, LidSleep.DEFAULT)
        assertEquals(Lv.STANDARD, LidSleep.fromSaved(null))
        assertEquals(Lv.STANDARD, LidSleep.fromSaved("nonsense"))
        assertEquals(Lv.STRICT, LidSleep.fromSaved("STRICT"))
        assertEquals(listOf("Off", "Gentle", "Standard", "Strict", "Custom"), Lv.values().map { it.label })
        assertEquals(2, LidSleep.step(1, LidSleep.REST_STEPS, 1))
        assertEquals(0, LidSleep.step(0, LidSleep.REST_STEPS, -1))
        assertEquals(60, LidSleep.step(60, LidSleep.ELSE_STEPS, 1))
    }

    @Test fun offAndNoGameDoNothing() {
        val m = LidSleep.Machine()
        assertEquals(LidSleep.Act.None, m.lidClosed(0L, null, gameUp = true))
        assertEquals(LidSleep.Phase.OPEN, m.phase)
        assertEquals(LidSleep.Act.None, m.lidClosed(0L, LidSleep.timers(Lv.STANDARD), gameUp = false))
        assertEquals(LidSleep.Phase.OPEN, m.phase)
        assertEquals(LidSleep.Act.None, m.tick(60 * M, look()))
    }

    /** the user's example: lid closed in an inn on Standard -> 1 min -> the reader woken -> the clean logout */
    @Test fun restedAreaLogsOutAfterOneMinute() {
        val m = closed()
        assertEquals(LidSleep.Act.None, m.tick(59_000L, look(resting = true)))
        assertEquals(LidSleep.Act.Wake, m.tick(60_000L, look(resting = true)))
        assertEquals(LidSleep.Act.Logout(LidSleep.Why.REST), m.tick(61_000L, look(resting = true)))
        assertEquals(LidSleep.Phase.ACTING, m.phase)
        assertEquals(LidSleep.Act.None, m.acted(true, "bye"))
        assertEquals(LidSleep.Phase.LOGGED_OUT, m.phase)
        // logged out: nothing more but the heat guard
        assertEquals(LidSleep.Act.None, m.tick(30 * M, look(inWorld = false)))
    }

    @Test fun strictLogsOutAtOnce() {
        val m = closed(Lv.STRICT)
        assertEquals(LidSleep.Act.Wake, m.tick(5_000L, look(resting = true)))
        assertEquals(LidSleep.Act.Logout(LidSleep.Why.REST), m.tick(6_000L, look(resting = true)))
    }

    @Test fun elsewhereClosesAfterItsTimer() {
        val m = closed()
        // the rested area's minute means nothing elsewhere
        assertEquals(LidSleep.Act.None, m.tick(2 * M, look()))
        assertEquals(LidSleep.Act.None, m.tick(10 * M - 1, look()))
        assertEquals(LidSleep.Act.Wake, m.tick(10 * M, look()))
        assertEquals(LidSleep.Act.Close(LidSleep.Why.TIME), m.tick(10 * M + 1_000L, look()))
        assertTrue(m.closing)
        assertEquals(LidSleep.Act.None, m.acted(true, "exited"))
        assertEquals(LidSleep.Phase.DONE, m.phase)
    }

    /** the woken reader says the character is NOT resting after all: elsewhere's timer applies, not the rested one's */
    @Test fun aFreshLookDecidesTheTimer() {
        val m = closed()
        assertEquals(LidSleep.Act.Wake, m.tick(M, look(resting = true)))
        assertEquals(LidSleep.Act.None, m.tick(M + 1_000L, look(resting = false)))
        assertEquals(LidSleep.Act.Close(LidSleep.Why.TIME), m.tick(10 * M, look(resting = false)))
    }

    @Test fun aFightDelaysTheAct() {
        val log = ArrayList<String>()
        val m = closed(log = log)
        assertEquals(LidSleep.Act.Wake, m.tick(10 * M, look(fight = true)))
        assertEquals(LidSleep.Act.None, m.tick(10 * M + 5_000L, look(fight = true)))
        assertEquals(LidSleep.Act.None, m.tick(20 * M, look(fight = true)))
        assertEquals(1, log.count { it.contains("in a fight") })            // said once
        assertEquals(LidSleep.Phase.CLOSED, m.phase)
        assertEquals(LidSleep.Act.Close(LidSleep.Why.TIME), m.tick(20 * M + 5_000L, look(fight = false)))
    }

    /** the reader never proves the game live: Sleep waits WAKE_WAIT_MS, then acts on what it knows */
    @Test fun aSilentGameIsActedOnAfterTheWakeWait() {
        val m = closed()
        assertEquals(LidSleep.Act.Wake, m.tick(10 * M, look(live = false)))
        assertEquals(LidSleep.Act.None, m.tick(10 * M + 5_000L, look(live = false)))
        assertEquals(LidSleep.Act.Close(LidSleep.Why.TIME), m.tick(10 * M + LidSleep.WAKE_WAIT_MS, look(live = false)))
    }

    @Test fun lidOpenCancelsEverything() {
        val m = closed()
        assertEquals(LidSleep.Act.Restore(false), m.lidOpened(30_000L))
        assertEquals(LidSleep.Phase.OPEN, m.phase)
        assertEquals(LidSleep.Act.None, m.tick(20 * M, look()))
        // a second open changes nothing
        assertEquals(LidSleep.Act.None, m.lidOpened(31_000L))
    }

    /** the lid opens during the safe close: its countdown is called off; the close's late answer changes nothing */
    @Test fun lidOpenDuringTheSafeCloseCallsItOff() {
        val m = closed()
        m.tick(10 * M, look()); assertEquals(LidSleep.Act.Close(LidSleep.Why.TIME), m.tick(10 * M + 1_000L, look()))
        assertEquals(LidSleep.Act.Restore(true), m.lidOpened(10 * M + 3_000L))
        assertEquals(LidSleep.Act.None, m.acted(false, "cancelled"))
        assertEquals(LidSleep.Phase.OPEN, m.phase)
    }

    @Test fun aFailedLogoutFallsBackToTheSafeClose() {
        val m = closed(Lv.STRICT)
        m.tick(0L, look(resting = true)); m.tick(1_000L, look(resting = true))
        assertEquals(LidSleep.Act.Close(LidSleep.Why.REST), m.acted(false, "no Log Out cell"))
        assertTrue(m.closing)
        assertEquals(LidSleep.Act.None, m.acted(true, "exited"))
        assertEquals(LidSleep.Phase.DONE, m.phase)
    }

    @Test fun heatGuardClosesBeforeTheTimerButNotInAFight() {
        val m = closed(Lv.GENTLE)
        assertEquals(LidSleep.Act.None, m.tick(M, look(temp = 90.0)))           // AT 90: not past it
        assertEquals(LidSleep.Act.Wake, m.tick(2 * M, look(temp = 91.5)))
        assertEquals(LidSleep.Act.None, m.tick(2 * M + 5_000L, look(temp = 92.0, fight = true)))
        assertEquals(LidSleep.Act.Close(LidSleep.Why.HEAT), m.tick(2 * M + 10_000L, look(temp = 92.0, resting = true)))
        assertEquals(92.0, m.heatC!!, 0.001)
    }

    @Test fun heatGuardAfterARestedLogout() {
        val m = closed(Lv.STRICT)
        m.tick(0L, look(resting = true)); m.tick(1_000L, look(resting = true)); m.acted(true, "bye")
        assertEquals(LidSleep.Act.Close(LidSleep.Why.HEAT), m.tick(5 * M, look(inWorld = false, temp = 95.0)))
    }

    @Test fun theGameClosingByItselfEndsSleep() {
        val m = closed()
        assertEquals(LidSleep.Act.None, m.tick(M, look(up = false)))
        assertEquals(LidSleep.Phase.DONE, m.phase)
        assertEquals(LidSleep.Act.None, m.lidOpened(2 * M))
    }

    @Test fun notesOnWake() {
        assertEquals("Closed to cool down after 10 min", LidSleep.note(LidSleep.Why.TIME, false, 10 * M + 7_000L, null))
        assertEquals("Logged out in a rested area", LidSleep.note(LidSleep.Why.REST, true, M, null))
        assertEquals("Closed in a rested area", LidSleep.note(LidSleep.Why.REST, false, M, null))
        assertEquals("Closed: the Thor reached 92 C", LidSleep.note(LidSleep.Why.HEAT, false, M, 91.6))
    }

    @Test fun theSleepTile() {
        val std = PT.State()
        assertTrue(PT.Slot(PT.SLEEP) in PT.slots(std))
        assertEquals("Sleep", PT.NAMES[PT.SLEEP])
        assertEquals("Standard", PT.value(PT.SLEEP, std))
        val lines = PT.lines(PT.SLEEP, std)
        assertEquals(listOf(PT.L_SLEEP), lines.map { it.key })
        assertEquals(2, lines[0].chosen)
        assertEquals(listOf("Rested area: log out after 1 min", "Elsewhere: close after 10 min", PT.SLEEP_HEAT), PT.statusParts(PT.SLEEP, std))
        val off = PT.State(sleep = Lv.OFF)
        assertTrue(PT.dimmed(PT.SLEEP, off))
        assertEquals(listOf(PT.SLEEP_OFF), PT.statusParts(PT.SLEEP, off))
        val custom = PT.State(sleep = Lv.CUSTOM, sleepRestMin = 0, sleepElseMin = 60)
        val cl = PT.lines(PT.SLEEP, custom)
        assertEquals(listOf(PT.L_SLEEP, PT.L_SLEEP_REST, PT.L_SLEEP_ELSE), cl.map { it.key })
        assertEquals("At once", cl[1].value); assertEquals(setOf(0), cl[1].off)
        assertEquals("60 min", cl[2].value); assertEquals(setOf(1), cl[2].off)
        assertEquals("Rested area: log out at once", PT.statusParts(PT.SLEEP, custom)[0])
    }

    @Test fun theStartPagesNote() {
        val base = SetupFlow.Inputs(path = "/g", folderFound = true, sleepNote = "Closed to cool down after 10 min")
        val p = SetupFlow.screen(base).prompt
        assertEquals("sleep", p?.id)
        assertEquals("Closed to cool down after 10 min", p?.title)
        assertEquals(listOf(SetupFlow.Action.PLAY, SetupFlow.Action.SLEEP_OK), p?.buttons?.map { it.action })
        // the game still running (the rested logout): the note with OK only
        val run = SetupFlow.screen(base.copy(gameRunning = true, sleepNote = "Logged out in a rested area")).prompt
        assertEquals(listOf(SetupFlow.Action.SLEEP_OK), run?.buttons?.map { it.action })
        assertNull(SetupFlow.screen(SetupFlow.Inputs(path = "/g", folderFound = true, gameRunning = true)).prompt)
    }

    @Test fun theCountdownCancelEndsSleepsClose() {
        assertTrue(CleanExit.cancelEndsExit(LidSleepRun.WHY))
        assertTrue(!CleanExit.cancelEndsExit("safe close"))
    }
}
