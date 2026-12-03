package com.jrees.wowcompanion

import com.jrees.wowcompanion.SmartPresets.Device
import com.jrees.wowcompanion.SmartPresets.Place
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * fix/fsg-press-log (1562; the user, 2026-12-03, test build 1561 on the Retroid Pocket Duo: "pressing any of the buttons doesnt do
 * anything"; the pick: "1562 also logs every Smart Graphics press and the add-on's answer to mem.txt"):
 * - the host's send outcomes (CompanionHost.fsgSend) as ONE line each ([SmartGraphicsMenu.sendLine]);
 * - a press that never reaches the host's send: no host, no fresh document, the Hub too old / no leftover profile, the add-on holding
 *   the same pair already;
 * - the add-on's answers (one line per new n) and its state (one line per change, never more than one per 2 s);
 * - a document's own sync stays quiet (the heartbeat would fill mem.txt).
 * fix/fsg-six-steps: Measure this spot gone; "no fresh document" says why (none yet / how old); the switch's press -> sent line
 * (FsgSwitchTest has the rest).
 */
class FsgPressLogTest {
    private val notes = ArrayList<String>()
    private val sent = ArrayList<String>()

    @Before fun wire() {
        SmartGraphicsMenu.device = { Device.DUO }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 0) }
        SmartGraphicsMenu.memNote = { notes += it }
    }

    @After fun forget() { SmartGraphicsMenu.reset(); SmartPresets.reset() }

    private fun j(s: String) = JSONObject(s)

    @Test fun theSendLines() {
        val M = SmartGraphicsMenu
        assertEquals("smart graphics: smart mode off sent", M.sendLine("smart mode off", SmartGraphicsMenu.Sent.SENT))
        assertEquals("smart graphics: smart mode off not sent (the game is not live)", M.sendLine("smart mode off", SmartGraphicsMenu.Sent.NOT_LIVE))
        assertEquals("smart graphics: smart mode on queued (another batch)", M.sendLine("smart mode on", SmartGraphicsMenu.Sent.BUSY_QUEUED))
        assertEquals("smart graphics: smart mode on not sent (another batch)", M.sendLine("smart mode on", SmartGraphicsMenu.Sent.BUSY))
        assertEquals("smart graphics: smart mode on not sent (the screen is gone)", M.sendLine("smart mode on", SmartGraphicsMenu.Sent.GONE))
        assertEquals("smart graphics: smart mode on not sent (no trusted geometry)", M.sendLine("smart mode on", SmartGraphicsMenu.Sent.FAILED, "no trusted geometry"))
        assertEquals("smart graphics: smart mode off not sent (the taps were not sent)", M.sendLine("smart mode off", SmartGraphicsMenu.Sent.FAILED))
        M.note("x"); assertEquals(listOf("x"), notes)
        M.memNote = { error("no writer") }
        M.note("y")                                                       // never throws
    }

    @Test fun pressesThatNeverReachTheHost() {
        val M = SmartGraphicsMenu
        assertFalse(M.setMode(false))
        assertEquals("smart graphics: smart mode off not sent (no host)", notes.last())
        M.send = { _, w -> sent += w; true }
        // a pick without a fresh document
        assertFalse(M.pick(Place.CITY, 2, 1000L))
        assertEquals("smart graphics: presets (city Balanced) not sent (no fresh document: none from the add-on yet, sent when it comes)", notes.last())
        assertFalse(M.useDefaultHere(1000L))
        assertEquals("smart graphics: use the default profile here not sent (no fresh document)", notes.last())
        // not installed
        M.onDoc(j("""{"type":"fsg","v":"hub94","i":0}"""), 2000L)
        notes.clear()
        assertFalse(M.pick(Place.CITY, 2, 2100L))
        assertEquals(listOf("smart graphics: presets (city Balanced) not sent (Smart Graphics is not installed)"), notes)
        // the Hub too old, no leftover profile
        M.onDoc(j("""{"type":"fsg","v":"hub93","i":1,"ps":"type","pn":"City","pd":0,"ot":30,"of":60,"ct":30,"cf":50}"""), 3000L)
        notes.clear()
        assertFalse(M.useDefaultHere(3100L))
        assertEquals(listOf("smart graphics: use the default profile here not sent (the Hub is older than hub94: 'hub93')"), notes)
        M.onDoc(j("""{"type":"fsg","v":"hub94","i":1,"ps":"default","pd":1,"ot":30,"of":60,"ct":30,"cf":50}"""), 4000L)
        notes.clear()
        assertFalse(M.useDefaultHere(4100L))
        assertEquals(listOf("smart graphics: use the default profile here not sent (no leftover profile here)"), notes)
        // the add-on holds the pair already (the Duo, generation off, Balanced both: 30 / 60, 30 / 50)
        notes.clear()
        assertFalse(M.pick(Place.CITY, 2, 4200L))
        assertEquals(listOf("smart graphics: presets (city Balanced) not sent (the add-on holds these already: open world 30 fps / 60 %, " +
            "city 30 fps / 50 %)"), notes)
        assertTrue(sent.isEmpty())
        // the add-on's last document 50 s old: how old it is
        notes.clear()
        assertFalse(M.pick(Place.CITY, 0, 4000L + 50_000L))
        assertEquals(listOf("smart graphics: presets (city Performance) not sent (no fresh document: the add-on's last is 50 s old)"), notes)
    }

    @Test fun aDocumentsOwnSyncStaysQuiet() {
        val M = SmartGraphicsMenu
        M.send = { _, w -> sent += w; true }
        M.onDoc(j("""{"type":"fsg","i":1,"on":0,"ot":30,"of":60,"ct":30,"cf":50}"""), 1000L)
        notes.clear()
        // the same document again: the pair is held, nothing sent, nothing logged (no state change, no answer)
        M.onDoc(j("""{"type":"fsg","i":1,"on":0,"ot":30,"of":60,"ct":30,"cf":50}"""), 20_000L)
        assertTrue(notes.isEmpty())
        assertFalse(M.sync("frame limit", now = 20_100L))
        assertTrue(notes.isEmpty())
    }

    @Test fun theAnswersOncePerNewN() {
        val M = SmartGraphicsMenu
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"a":{"op":"mode","ok":true,"n":4}}"""), 1000L)
        assertTrue(notes.contains("smart graphics answer: mode ok"))
        notes.clear()
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"a":{"op":"mode","ok":true,"n":4}}"""), 20_000L)
        assertTrue("the same n: nothing", notes.none { it.startsWith("smart graphics answer") })
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"a":{"op":"ow","ok":false,"why":"combat","n":5}}"""), 21_000L)
        assertEquals(listOf("smart graphics answer: ow refused (combat)"), notes)
        notes.clear()
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"a":{"op":"city","ok":false,"n":6}}"""), 22_000L)
        assertEquals(listOf("smart graphics answer: city refused (?)"), notes)
    }

    @Test fun theStateOncePerChangeAtMostEvery2s() {
        val M = SmartGraphicsMenu
        val d = M.parse(j("""{"type":"fsg","i":1,"on":0,"rs":50,"pk":"city","ps":"type","pn":"City","pd":0}"""), 0L)!!
        assertEquals("smart graphics state: installed 1, on 0, rs 50 %, place city, profile type 'City'", M.stateLine(d))
        assertEquals("smart graphics state: installed 0, on 0, rs ?, place ?, profile ?", M.stateLine(M.parse(j("""{"type":"fsg","i":0}"""), 0L)!!))
        // hub95: the place's own render scale beside the live one
        assertEquals("smart graphics state: installed 1, on 0, rs 50 % (the place's own 100 %), place city, profile default",
            M.stateLine(M.parse(j("""{"type":"fsg","i":1,"on":0,"rs":50,"prs":100,"pk":"city","ps":"default","pd":1}"""), 0L)!!))
        // the add-on holds the presets, so no sync line gets in the way
        val held = """"ot":30,"of":60,"ct":30,"cf":50"""
        M.onDoc(j("""{"type":"fsg","i":1,"on":0,"rs":50,"pk":"city","ps":"type","pn":"City","pd":0,$held}"""), 10_000L)
        assertEquals(listOf("smart graphics state: installed 1, on 0, rs 50 %, place city, profile type 'City'"), notes)
        M.onDoc(j("""{"type":"fsg","i":1,"on":0,"rs":50,"pk":"city","ps":"type","pn":"City","pd":0,"fps":41,$held}"""), 25_000L)
        assertEquals("unchanged (the fps does not count): nothing", 1, notes.size)
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"rs":50,"pk":"city","ps":"type","pn":"City","pd":0,$held}"""), 26_000L)
        assertEquals("smart graphics state: installed 1, on 1, rs 50 %, place city, profile type 'City'", notes.last())
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"rs":70,"pk":"city","ps":"type","pn":"City","pd":0,$held}"""), 27_000L)
        assertEquals("within 2 s of the last: held back", 2, notes.size)
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"rs":72,"pk":"outdoor","ps":"default","pd":1,$held}"""), 28_000L)
        assertEquals("2 s on: the newest state", "smart graphics state: installed 1, on 1, rs 72 %, place outdoor, profile default", notes.last())
        assertEquals(3, notes.size)
    }

    @Test fun aSentPressIsTheHostsLineOnly() {
        val M = SmartGraphicsMenu
        // the host's send writes its own line (CompanionHost.fsgSend); the switch adds its press -> sent time (fix/fsg-six-steps)
        M.send = { _, w -> sent += w; M.note(M.sendLine(w, SmartGraphicsMenu.Sent.SENT)); true }
        M.clock = { 1050L }
        M.onDoc(j("""{"type":"fsg","i":1,"on":1,"ot":30,"of":60,"ct":30,"cf":50}"""), 1000L)
        notes.clear()
        assertTrue(M.setMode(false, 1000L))
        assertEquals(listOf("smart graphics: smart mode off sent", "smart graphics: smart mode off press -> sent 50 ms (taps ~1000 ms)"), notes)
        notes.clear()
        assertTrue(M.pick(Place.CITY, 0, 1100L))
        // the switch just pressed Off: the step is held for when smart mode is on (one line says so)
        assertEquals(listOf("smart graphics: presets (city Performance): open world 30 fps / 60 %, city 30 fps / 33 % sent",
            "smart graphics: smart mode is off: the step is held for when it is on"), notes)
    }
}
