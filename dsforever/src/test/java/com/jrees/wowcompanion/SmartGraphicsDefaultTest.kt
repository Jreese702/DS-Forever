package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * SMART MODE ON BY DEFAULT IN TEST BUILDS (the user, 2026-12-02: "turn on smart mode by default in the test build"): once, in a test build
 * only, out of a fight while the game is live; the player's later Off stands; a refusal while Find my best settings runs is tried again;
 * nothing without Smart Graphics installed.
 */
class SmartGraphicsDefaultTest {
    private val mem = HashMap<String, Boolean>()
    private val logs = ArrayList<String>()
    private var sends = 0
    private var sendOk = true
    private val send: () -> Boolean = { sends++; sendOk }

    @Before fun setUp() {
        SmartGraphicsDefault.store = object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = mem[k] ?: d
            override fun put(k: String, v: Boolean) { mem[k] = v }
        }
        SmartGraphicsDefault.log = { logs += it }
        SmartGraphicsDefault.testBuild = { true }
    }
    @After fun forget() = SmartGraphicsDefault.reset()

    private fun doc(installed: Boolean = true, on: Boolean = false, cal: SmartGraphicsMenu.Cal = SmartGraphicsMenu.Cal.NONE,
                    ack: SmartGraphicsMenu.Ack? = null) = SmartGraphicsMenu.Doc(installed = installed, on = on, cal = cal, ack = ack)
    private fun go(d: SmartGraphicsMenu.Doc, now: Long, live: Boolean = true, fighting: Boolean = false) =
        SmartGraphicsDefault.onDoc(d, live, fighting, now, send)

    @Test fun aTestBuildTurnsItOnOnce() {
        assertEquals(SmartGraphicsDefault.Act.SENT, go(doc(), 1_000))
        assertEquals(1, sends)
        assertEquals("waiting for the add-on's word: no second press", SmartGraphicsDefault.Act.WAIT, go(doc(), 2_000))
        assertEquals(1, sends)
        assertEquals(SmartGraphicsDefault.Act.APPLIED, go(doc(on = true, ack = SmartGraphicsMenu.Ack("mode", true, null, 1)), 3_000))
        assertEquals(true, mem[SmartGraphicsDefault.KEY_DONE])
        assertEquals("one log line", 1, logs.size)
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(on = true), 4_000))
        assertEquals(1, sends); assertEquals(1, logs.size)
    }

    @Test fun aReleaseBuildNever() {
        SmartGraphicsDefault.testBuild = { false }
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(), 1_000))
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(), 60_000))
        assertEquals(0, sends); assertTrue(mem.isEmpty()); assertTrue(logs.isEmpty())
    }

    @Test fun thePlayersLaterOffStands() {
        go(doc(), 1_000)
        go(doc(on = true), 2_000)
        assertEquals("the player turned it off", SmartGraphicsDefault.Act.NONE, go(doc(on = false), 3_000))
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(on = false), 60_000))
        assertEquals(1, sends)
        SmartGraphicsDefault.reset(); setUp()                              // a new run of the app: the record stands
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(on = false), 1_000))
        assertEquals(1, sends)
    }

    @Test fun alreadyOnCountsAsDone() {
        assertEquals(SmartGraphicsDefault.Act.SEEN_ON, go(doc(on = true), 1_000))
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(on = false), 2_000))
        assertEquals(0, sends); assertTrue(logs.isEmpty())
    }

    @Test fun refusedWhileCalibratingIsTriedAgain() {
        assertEquals("Find my best settings runs: not sent", SmartGraphicsDefault.Act.WAIT, go(doc(cal = SmartGraphicsMenu.Cal.RUNNING), 1_000))
        assertEquals(SmartGraphicsDefault.Act.WAIT, go(doc(cal = SmartGraphicsMenu.Cal.READY), 2_000))
        assertEquals(0, sends)
        // a press that met a calibration the document had not shown yet: refused "busy"
        assertEquals(SmartGraphicsDefault.Act.SENT, go(doc(ack = SmartGraphicsMenu.Ack("target", true, null, 3)), 3_000))
        assertEquals(SmartGraphicsDefault.Act.WAIT,
            go(doc(cal = SmartGraphicsMenu.Cal.RUNNING, ack = SmartGraphicsMenu.Ack("mode", false, "busy", 4)), 3_500))
        assertEquals(1, sends)
        assertEquals("at the next report, calibration over: sent again", SmartGraphicsDefault.Act.SENT,
            go(doc(ack = SmartGraphicsMenu.Ack("mode", false, "busy", 4)), 20_000))
        assertEquals(2, sends)
        assertEquals(SmartGraphicsDefault.Act.APPLIED, go(doc(on = true, ack = SmartGraphicsMenu.Ack("mode", true, null, 5)), 21_000))
        assertFalse(mem.isEmpty())
    }

    @Test fun anUnansweredPressIsTriedAgainLater() {
        go(doc(), 1_000)
        assertEquals(SmartGraphicsDefault.Act.WAIT, go(doc(), 1_000 + SmartGraphicsDefault.WAIT_MS - 1))
        assertEquals(SmartGraphicsDefault.Act.SENT, go(doc(), 1_000 + SmartGraphicsDefault.WAIT_MS))
        assertEquals(2, sends)
    }

    @Test fun notInAFightNorWithoutTheGame() {
        assertEquals(SmartGraphicsDefault.Act.WAIT, go(doc(), 1_000, fighting = true))
        assertEquals(SmartGraphicsDefault.Act.WAIT, go(doc(), 2_000, live = false))
        sendOk = false
        assertEquals("not sent (another batch, no pad): tried again", SmartGraphicsDefault.Act.WAIT, go(doc(), 3_000))
        sendOk = true
        assertEquals(SmartGraphicsDefault.Act.SENT, go(doc(), 4_000))
        assertEquals(2, sends)
    }

    @Test fun notInstalledDoesNothing() {
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(installed = false), 1_000))
        assertEquals(SmartGraphicsDefault.Act.NONE, go(doc(installed = false, on = true), 2_000))
        assertEquals(0, sends); assertTrue(mem.isEmpty())
    }
}
