package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HOLD TO CAST ROUND 1533, THE FIRE AT THE THRESHOLD (PadMap m199; the user on test 1532, 2026-11-25: "I also want this to cast right
 * when the hold bar is filled, not when its released"): [HoldRelease], the launcher's engine (pure). A press the add-on says it KEPT (its
 * keep word) is written as up for the game at its fire point F = n x (200 + f) + f + 10 ms while still held; letting go afterwards
 * changes nothing; a tap's release, a press with no keep word and B are never touched; the triggers, the shoulders and every other bit
 * pass as they are. And HoldCast's half: the words, the picture at the fire, the SHORT correction.
 */
class HoldReleaseTest {
    private val X = HoldRelease.X
    private val Y = HoldRelease.Y
    private val A = HoldRelease.A
    private val UP = HoldRelease.UP

    private fun engine(cn: Int? = 3, ft: Int? = 17) = HoldRelease().apply { this.cn = cn; this.ft = ft }
    private fun xDown(e: HoldRelease) = HoldRelease.isDown(X, HoldRelease.outButtons(1 shl 2, e.forcedMask), BooleanArray(4))

    private val gates0 = HoldCast.gates
    @After fun clean() {
        HoldCast.gates = gates0
        HoldCast.padReset(true); HoldCast.release.cn = null; HoldCast.release.ft = null; HoldCast.mapWhy = ""
        HoldCast.watch.reset(); HoldCast.watch.map = emptySet(); HoldCast.takeover.clear()
        HoldCast.clock = { android.os.SystemClock.uptimeMillis() }; HoldCast.bandClock = { android.os.SystemClock.elapsedRealtime() }
    }

    // 1
    /** fix/hold-safety (test 1640: the bare A dead after its double tap): a kept bit always has a moment to be let go by, its line in
     *  the log says what held it, and a physical up never leaves a forced bit */
    @Test fun nothingStaysHeldForTheGame() {
        val e = engine()
        val lines = ArrayList<String>()
        e.trace = { lines += it }
        e.edge(X, true, 1000)
        assertTrue(e.keep("PAD3", 5, 0, 3, 1150))
        e.cancelUp(X, 1100)
        assertTrue("X kept down for the game", e.keptMask != 0)
        assertTrue("a moment to let it go by (its fire point or 2.5 s at most)", e.nextAt() <= 1100 + HoldRelease.KEPT_MAX_MS)
        e.due(1100 + HoldRelease.KEPT_MAX_MS)
        assertEquals("let go", 0, e.keptMask)
        assertTrue("the log says it", lines.any { it.startsWith("hr X") })
        // forced at the fire, then the physical up: no forced bit left
        val f = engine()
        f.edge(X, true, 1000); f.keep("PAD3", 5, 0, 3, 1150); f.due(1678)
        assertTrue(f.forcedMask != 0)
        f.edge(X, false, 1900)
        assertEquals(0, f.forcedMask)
    }

    @Test fun aKeptPressIsLetGoForTheGameAtItsFirePoint() {
        val e = engine()
        val fires = ArrayList<Pair<Int, Int>>()
        e.onFire = { p, l -> fires += p to l }
        e.edge(X, true, 1000)
        assertTrue("the keep word for X (PAD3) confirms the press", e.keep("PAD3", 5, 0, 3, 1150))
        assertEquals("the fire point: 1000 + F(3, 17) = 1678", 1678L, e.nextAt())
        assertFalse(e.due(1677)); assertTrue("still down for the game at 1677", xDown(e))
        assertTrue("the fire point: the output changed", e.due(1678))
        assertFalse("X reads UP for the game at 1678 (still physically held)", xDown(e))
        assertEquals(listOf(5 to 0), fires)
        assertFalse("once", e.due(1700)); assertEquals(1, fires.size)
        assertTrue(e.forcedPos(5))
    }

    // 2
    @Test fun noKeepWordNothingIsTouched() {
        val e = engine()
        e.edge(X, true, 1000)
        for (t in listOf(1500L, 1678L, 1978L, 2100L)) { e.due(t); assertTrue("no keep word: X down at $t", xDown(e)) }
        assertEquals(HoldRelease.NEVER, e.nextAt())
        assertFalse("a keep after its grace: nothing", e.keep("PAD3", 5, 0, 3, 2100))
        e.edge(X, false, 2200)
        assertEquals("the physical up passes in the same call (nothing forced)", 0, e.forcedMask)
    }

    // 3
    @Test fun aLateKeepWordFiresOnArrivalWithinItsGrace() {
        val e = engine()
        e.edge(X, true, 1000)
        assertTrue("keep at F + 120", e.keep("PAD3", 5, 0, 3, 1678 + 120))
        assertTrue("fires at once", e.due(1678 + 120))
        assertFalse(xDown(e))
        val l = engine()
        l.edge(X, true, 1000)
        assertFalse("keep at F + 301: never", l.keep("PAD3", 5, 0, 3, 1678 + 301))
        l.due(1678 + 301); assertTrue(xDown(l))
    }

    // 4
    @Test fun aTapPassesInTheSameCall() {
        val e = engine()
        e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1150)
        e.edge(X, false, 1300)
        assertEquals("released at 1300: no mask, no timer", 0, e.forcedMask)
        assertEquals(HoldRelease.NEVER, e.nextAt())
        assertFalse(e.due(1678))
    }

    // 5
    @Test fun theReleaseAfterTheFireIsSwallowed() {
        val e = engine()
        e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1100); e.due(1678)
        assertFalse(xDown(e))
        e.edge(X, false, 2000)
        assertEquals("the physical up after the fire: nothing new for the game (it read up already)", 0, e.forcedMask)
        assertEquals(HoldRelease.IDLE, e.state(X))
        e.edge(X, true, 2500)
        assertTrue("the next down passes at once", xDown(e))
    }

    // 6
    @Test fun bOnlyWhileBound() {
        // PadMap m232 (the user, 2026-12-09: "when something gets bound to it, back becomes the hold button"): B is control 7, its
        // fire code 13, its mask bit 1 (B); kept only bare (PadMap m242: its double tap's keep word taken as any double tap's - below)
        assertEquals(HoldRelease.B, HoldRelease.ctlOfKey("PAD2")); assertEquals(HoldRelease.B, HoldRelease.ctlOfPos(7))
        assertEquals(7, HoldRelease.posOfCtl(HoldRelease.B)); assertEquals(13, HoldRelease.markOf(HoldRelease.B))
        assertEquals("B's bit in the mask", 2, HoldRelease.BUTTON_BITS and 2)
        assertTrue(HoldRelease.isDown(HoldRelease.B, 2, BooleanArray(4)))
        val e = engine()
        e.edge(HoldRelease.B, true, 1000)
        assertFalse("LT + B: never kept", e.keep("PAD2", 7, 1, 3, 1100))
        assertTrue("the bare B, bound: kept (its hold is Back)", e.keep("PAD2", 7, 0, 3, 1100))
        // PadMap m242 B'S BACK ON A DOUBLE TAP (the user, 2026-12-14: "I want to be able to change the B buttons back from hold to double
        // tap as an option"): a double tap's keep word on the bare B is a double tap's (the router times it, the press goes as it is) -
        // never held for a fire at a fill; LT + B's: still never
        val d = engine()
        d.edge(HoldRelease.B, true, 1000)
        assertFalse("LT + B's double tap: never", d.keep("PAD2", 7, 1, 3, 1100, dt = true))
        assertEquals("... refused before anything (B as it was)", HoldRelease.HELD, d.state(HoldRelease.B))
        assertFalse("the bare B's double tap: taken (nothing confirmed)", d.keep("PAD2", 7, 0, 3, 1100, dt = true))
        assertEquals("... its press given up: never fired at a fill", HoldRelease.GAVE_UP, d.state(HoldRelease.B))
        d.edge(HoldRelease.B, false, 2000)
        assertEquals("its up as made (nothing held for the game)", 0, d.forcedMask or d.keptMask)
    }

    // 7
    @Test fun aStaleKeepIsNotThisPress() {
        val e = engine()
        // tap 1 (down 1000, up 1100); press 2 down at 1200; tap 1's keep and rel come after it
        e.edge(X, true, 1000); e.edge(X, false, 1100); e.edge(X, true, 1200)
        assertTrue(e.keep("PAD3", 5, 0, 3, 1250))                     // tap 1's keep, late
        e.closed(5, 1260)                                               // tap 1's rel word
        assertEquals("not confirmed until its own keep", HoldRelease.HELD, e.state(X))
        assertEquals(HoldRelease.NEVER, e.nextAt())
        assertTrue("press 2's own keep", e.keep("PAD3", 5, 0, 3, 1400))
        assertEquals(1200 + 678L, e.nextAt())
        // a non-kept down word for that position closes the press
        e.closed(5, 1450)
        assertEquals(HoldRelease.HELD, e.state(X))
        assertFalse(e.due(1878)); assertTrue(xDown(e))
    }

    // 8
    @Test fun theGatesStopIt() {
        for (why in listOf("party", "box", "loading")) {
            HoldCast.release.reset(); HoldCast.release.cn = 3; HoldCast.release.ft = 17
            HoldCast.mapWhy = why
            val e = HoldCast.release
            e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1100)
            // the real gates (PlayModes LOCAL, no pop-up): the holdmap's why
            HoldCast.gates = { HoldCast.mapWhy != "party" && HoldCast.mapWhy != "box" && HoldCast.mapWhy != "loading" }
            assertFalse("why $why: the release decides", e.due(1678)); assertTrue(xDown(e))
        }
        HoldCast.mapWhy = "on"
        for (closed in listOf("stream", "popup", "wheel")) {
            val e = engine()
            e.gatesOpen = { false }
            e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1100)
            assertFalse("$closed: the release decides", e.due(1678)); assertTrue(xDown(e))
        }
        val p = engine()
        p.edge(X, true, 1000); p.keep("PAD3", 5, 0, 3, 1100); p.pause()
        assertFalse("paused: no fire", p.due(1678)); assertTrue(xDown(p))
        val src = java.io.File(listOf(java.io.File("../companion"), java.io.File("companion")).first { it.isDirectory },
            "app/src/main/java/com/jrees/wowcompanion/HoldCast.kt").readText()
        val g = src.substringAfter("var gates: () -> Boolean = {").substringBefore("\n    }")
        assertTrue("the real gates: STREAM, party / box / loading, our pop-ups and wheels",
            g.contains("PlayModes.current != PlayMode.STREAM") && g.contains("mapWhy != \"party\"") && g.contains("mapWhy != \"box\"")
                && g.contains("mapWhy != \"loading\"") && g.contains("SetupBridge.holdsGamePad()"))
        assertFalse("no room's answer among them (8b)", g.contains("room", ignoreCase = true))
    }

    // 8b int/1533 fix pass (the rooms' tabs on top x the fire): NO ROOM CLOSES THE REAL GATES. A press the add-on keeps is the game's (it
    // never keeps in room mode or under a capture), and its release casts the hold wherever a room is (the router's release path asks no
    // mode), so a room's gate could only move the cast from the ring's fill to the physical release (the user: "cast right when the hold
    // bar is filled, not when its released") - in Character / Group Finder / Professions / Social even while the game holds the pad, and
    // with a capture landing before the release the hold would be lost. Every room hook SetupBridge has answers "the room's": X still
    // fires at F
    @Test fun noRoomClosesTheRealGates() {
        val hooks = SetupBridge::class.java.methods.filter { m ->
            m.name.startsWith("setRoom") && m.parameterTypes.size == 1 && m.parameterTypes[0] == Function0::class.java
        }
        assertTrue("the rooms' L / R hook at least (SetupBridge.roomShoulders)", hooks.any { it.name == "setRoomShoulders" })
        val was = hooks.associateWith { h -> SetupBridge::class.java.getMethod("g" + h.name.substring(1)).invoke(SetupBridge) }
        val log0 = HoldCast.log
        try {
            HoldCast.gates = gates0
            HoldCast.mapWhy = "on"
            assertTrue("the test's own state: nothing of ours holds the pad", HoldCast.gates())
            val always: () -> Boolean = { true }
            for (h in hooks) h.invoke(SetupBridge, always)
            assertTrue("a tabbed room owning the pad or its bumpers: the gates stay open", HoldCast.gates())
            HoldCast.clock = { 1678L }; HoldCast.bandClock = { 1678L }
            val lines = ArrayList<String>()
            HoldCast.log = { lines += it }
            val e = HoldCast.release
            e.reset(); e.cn = 3; e.ft = 17
            e.edge(X, true, 1000); assertTrue(e.keep("PAD3", 5, 0, 3, 1100))
            assertTrue("the ring's fill: X let go for the game at F", e.due(1678)); assertFalse(xDown(e))
            assertEquals(HoldRelease.FORCED, e.state(X))
            // the add-on's answer: its release path cast the hold (and the fire's wait for it ends here, nothing left for the next test)
            HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "rel").put("kind", "slothold").put("down", true)
                .put("hn", 3).put("need", 3).put("sl", 0.04))
            assertTrue(lines.toString(), lines.any { it == "fire ok n=3 ft=17 mk=0 slack=40ms" })
        } finally {
            for ((h, v) in was) h.invoke(SetupBridge, v)
            HoldCast.log = log0
        }
    }

    // 9
    @Test fun twoKeptButtonsEachAtItsOwnPoint() {
        val e = engine()
        e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1100)
        e.edge(Y, true, 1300); e.keep("PAD4", 6, 1, 3, 1400)
        assertEquals(1678L, e.nextAt())
        assertTrue(e.due(1678))
        val m1 = e.forcedMask
        assertEquals("X forced, Y still down", HoldRelease.bitOf(X), m1)
        assertEquals(1978L, e.nextAt())
        assertTrue(e.due(1978))
        assertEquals(HoldRelease.bitOf(X) or HoldRelease.bitOf(Y), e.forcedMask)
    }

    // 10
    @Test fun triggersAndOtherBitsAreNeverTouched() {
        val e = engine()
        e.edge(X, true, 1000); e.keep("PAD3", 5, 1, 3, 1100)               // LT + X
        e.due(1678)
        val all = 0xFFFF
        val out = HoldRelease.outButtons(all, e.forcedMask)
        assertEquals("only X's bit (2) goes up: L2 / R2 (bits 10 / 11), LB / RB, Select, Start, the sticks, B, A, Y stay", all and (1 shl 2).inv(), out)
        assertTrue("bit 10 (L2)", out and (1 shl 10) != 0); assertTrue("bit 11 (R2)", out and (1 shl 11) != 0)
        for (i in 0..3) assertTrue("the D-pad untouched", HoldRelease.outDpad(i, true, e.forcedMask))
        // the D-pad's own mask bits never land on the buttons' 4..7 (LB / RB / Select / Start)
        val d = engine()
        d.edge(UP, true, 1000); d.keep("PADDUP", 2, 1, 3, 1100); d.due(1678)
        assertEquals("the buttons untouched by a forced D-pad up", all, HoldRelease.outButtons(all, d.forcedMask))
        assertFalse(HoldRelease.outDpad(0, true, d.forcedMask)); assertTrue(HoldRelease.outDpad(1, true, d.forcedMask))
        // LT let go before F (only LT's edge, nothing of X's): X still fires on its keep word's layer
        val f = engine()
        val fired = ArrayList<Pair<Int, Int>>()
        f.onFire = { p, l -> fired += p to l }
        f.edge(X, true, 1000); f.keep("PAD3", 5, 1, 3, 1100)
        assertTrue(f.due(1678)); assertEquals(listOf(5 to 1), fired)
        // the launcher's own copy (WinHandler.holdOut): no 0x3FF truncation, only A / X / Y of the buttons
        val w = java.io.File(listOf(java.io.File("../app"), java.io.File("app")).first { it.isDirectory },
            "src/main/java/com/winlator/winhandler/PadOut.java").readText()     // int/1536: WinHandler.holdOut's body
        assertTrue(w.contains("o.buttons = (short) ((s.buttons | (k & 0x0F)) & ~(m & 0x0F));") && !w.contains("& 0x3FF"))
    }

    // 11
    @Test fun theFirePointFollowsTheGamesFramesAndTheClocksNeed() {
        assertEquals(461L, HoldRelease.fireMs(2, 17)); assertEquals(678L, HoldRelease.fireMs(3, 17)); assertEquals(895L, HoldRelease.fireMs(4, 17))
        assertEquals(710L, HoldRelease.fireMs(3, 25)); assertEquals(980L, HoldRelease.fireMs(4, 34))
        assertEquals("unknown: 25", HoldRelease.fireMs(3, 25), HoldRelease.fireMs(3, null))
        // the clock's need (cn 4), whatever the app's setting says
        val e = engine(cn = 4, ft = 17)
        e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 4, 1100)
        assertEquals(1000 + 895L, e.nextAt())
        // a cn that changes while the press is held: no fire (the release decides)
        val c = engine()
        c.edge(X, true, 1000); c.keep("PAD3", 5, 0, 3, 1100)
        c.cn = 2
        assertEquals(HoldRelease.NEVER, c.nextAt()); assertFalse(c.due(1678)); assertTrue(xDown(c))
        // a keep word whose need differs from the press's: no fire
        val k = engine()
        k.edge(X, true, 1000)
        assertFalse(k.keep("PAD3", 5, 0, 4, 1100))
        // no cn (an add-on before m199): never early
        val o = engine(cn = null)
        o.edge(X, true, 1000)
        assertFalse(o.keep("PAD3", 5, 0, null, 1100)); assertFalse(o.due(5000)); assertTrue(xDown(o))
        // the ft frozen at the press
        val f = engine(ft = 17)
        f.edge(X, true, 1000); f.ft = 50; f.keep("PAD3", 5, 0, 3, 1100)
        assertEquals(1678L, f.nextAt())
    }

    // 12
    @Test fun pauseResumeAndDisconnect() {
        val e = engine()
        e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1100)
        e.pause()
        assertEquals("pause cancels a pending fire", HoldRelease.NEVER, e.nextAt())
        e.resume { false }
        val f = engine()
        f.edge(X, true, 1000); f.keep("PAD3", 5, 0, 3, 1100); f.due(1678)
        f.pause(); f.resume { false }
        assertEquals("resume: a forced control that reads up is let go", 0, f.forcedMask)
        val g = engine()
        g.edge(X, true, 1000); g.keep("PAD3", 5, 0, 3, 1100); g.due(1678)
        g.pause(); g.resume { true }
        assertEquals("still held: stays up for the game", HoldRelease.bitOf(X), g.forcedMask)
        g.edge(X, true, 3000)                                           // a down on a FORCED control: an up we never saw
        assertEquals("passes as a new press", 0, g.forcedMask); assertEquals(HoldRelease.HELD, g.state(X))
        g.due(3000); g.reset()
        assertEquals(0, g.forcedMask); assertEquals(HoldRelease.IDLE, g.state(X)); assertEquals(HoldRelease.NEVER, g.nextAt())
        val h = engine()
        h.edge(X, true, 1000); h.keep("PAD3", 5, 0, 3, 1100); h.cancelPending()
        assertEquals("a controller change: pending fires off", HoldRelease.NEVER, h.nextAt())
    }

    // 13 (HoldCast's half: the words, the fire's picture, the SHORT correction)
    @Test fun aShortFireRaisesTheWait() {
        var now = 10_000L
        HoldCast.clock = { now }; HoldCast.bandClock = { now }
        HoldCast.gates = { true }
        val lines = ArrayList<String>()
        HoldCast.log = { lines += it }
        HoldCast.later = { _, _ -> }
        var scheduled = HoldRelease.NEVER
        HoldCast.schedule = { scheduled = it }
        var resent = 0
        HoldCast.setResend { resent++ }
        HoldCast.padReset(true)
        HoldCast.onMap(JSONObject().put("type", "holdmap").put("on", true).put("b", "bare:5").put("why", "on").put("cn", 3).put("ft", 17))
        HoldCast.watch.press(5, 0, now)
        HoldCast.padIn(1 shl 2, false, false, false, false, now)                       // X down, as the launcher writes it
        now += 150
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "keep").put("kind", "holdkeep").put("lay", "bare")
            .put("key", "PAD3").put("need", 3))
        assertEquals("the keep word schedules the ring's fill first (m206: the casting look), then the fire", 10_373L, scheduled)
        now = 10_678L; HoldCast.fireNow(now)
        assertEquals("fired: the state sent again", 1, resent)
        assertEquals("the takeover starts at the fire", 5, HoldCast.takeover.pos)
        // fix/ring-full-at-fire: full round at the fire, then it hands over
        assertEquals("the ring full at the fire", 1f, HoldCast.watch.charge(5, now + 10), 0f)
        assertEquals("the ring hands over", -1f, HoldCast.watch.charge(5, now + HoldCast.FIRE_FLASH_MS), 0f)
        // the add-on answered with the TAP (the up beat the 3rd look): back at once, later fires wait 34 ms more
        now += 120
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "rel").put("kind", "native").put("down", true)
            .put("hn", 2).put("need", 3))
        assertEquals(0f, HoldCast.takeover.alpha(now + HoldCast.EASE_MS), 0f)
        assertEquals(34L, HoldCast.release.bump)
        assertTrue(lines.any { it.startsWith("fire SHORT hn=2 need=3 ft=17") })
        repeat(5) { HoldCast.release.short() }
        assertEquals("capped at +102", 102L, HoldCast.release.bump)
        // a fire the add-on answered with its hold: one "fire ok" line, the takeover kept
        HoldCast.release.reset()
        HoldCast.padIn(0, false, false, false, false, now); now += 500
        HoldCast.padIn(1 shl 2, false, false, false, false, now)
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "keep").put("key", "PAD3").put("need", 3))
        now += 678; HoldCast.fireNow(now)
        now += 100
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "rel").put("kind", "slothold").put("down", true)
            .put("hn", 3).put("need", 3).put("sl", 0.04))
        assertTrue(lines.any { it == "fire ok n=3 ft=17 mk=0 slack=40ms" })
        assertEquals(5, HoldCast.takeover.pos)
        // the physical release afterwards: no second takeover, nothing new for the game
        val start = HoldCast.takeover.startedAt
        HoldCast.padIn(0, false, false, false, false, now + 200)
        assertFalse(HoldCast.watch.release(5, now + 200))
        assertEquals(start, HoldCast.takeover.startedAt)
        assertEquals(0, HoldCast.forcedMask())
        // a fire with no answer: "fire unanswered" once
        HoldCast.padIn(1 shl 2, false, false, false, false, now + 400)
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "keep").put("key", "PAD3").put("need", 3))
        now += 400 + 678; HoldCast.fireNow(now)
        now += HoldCast.CONFIRM_MS + 10
        HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 6).put("kind", "native").put("down", true))
        assertEquals(1, lines.count { it.startsWith("fire unanswered pos=5") })
        HoldCast.padIn(0, false, false, false, false, now)
        HoldCast.setResend(null); HoldCast.log = { }
    }

    // 14 the int/1533 review (input focus, single screen mode): ANDROID'S CANCELLED UP. With Android's launcher on the bottom screen a
    // palm's touch there moves the keys to it, and the launcher's activity gets a FLAG_CANCELED up for every key still held (a joystick
    // ACTION_CANCEL for the hat). Written as an up at once, a kept X cast its TAP at 0.4 s while the player still held it for the hold.
    // Now a CONFIRMED press keeps its down for the game to its fire point and is let go there (the hold casts at the fill); its physical
    // state is up from the cancel, so the first press after the keys come back is a clean edge (never swallowed by a FORCED mask)
    private fun gameX(e: HoldRelease, physical: Boolean) =
        HoldRelease.isDown(X, HoldRelease.outButtons(if (physical) 1 shl 2 else 0, e.forcedMask, e.keptMask), BooleanArray(4))

    @Test fun aCancelledUpKeepsTheKeptPressToItsFill() {
        val e = engine()
        val fires = ArrayList<Pair<Int, Int>>()
        e.onFire = { p, l -> fires += p to l }
        e.edge(X, true, 1000); assertTrue(e.keep("PAD3", 5, 0, 3, 1100))
        e.cancelUp(X, 1400)
        assertEquals(HoldRelease.KEPT, e.state(X))
        assertTrue("the cancel at 1400: the game still has X down (the controller's state reads up)", gameX(e, physical = false))
        assertEquals("its fire point stands", 1678L, e.nextAt())
        assertFalse(e.due(1677)); assertTrue(gameX(e, false))
        assertTrue("F: the output changed", e.due(1678))
        assertFalse("X up for the game at the fill: the router's release path casts the hold", gameX(e, false))
        assertEquals("the fire's picture", listOf(5 to 0), fires)
        assertEquals(HoldRelease.IDLE, e.state(X)); assertEquals(0, e.keptMask); assertEquals(0, e.forcedMask)
        e.edge(X, true, 2000)
        assertTrue("the next press after the hand-back passes at once (no FORCED mask to swallow it)", gameX(e, true))
        assertEquals(HoldRelease.HELD, e.state(X))
    }

    @Test fun aCancelledUpOfAnythingElseIsAnUp() {
        val t = engine()
        t.edge(X, true, 1000)                                            // no keep word (not a hold press)
        t.cancelUp(X, 1200)
        assertEquals("not kept: the up passes at once, as 1532", HoldRelease.IDLE, t.state(X)); assertEquals(0, t.keptMask)
        assertFalse(gameX(t, false))
        val f = engine()
        f.edge(X, true, 1000); f.keep("PAD3", 5, 0, 3, 1100); f.due(1678)
        f.cancelUp(X, 1900)
        assertEquals("already let go for the game (FORCED): the cancel is its physical up", HoldRelease.IDLE, f.state(X))
        assertEquals(0, f.forcedMask); assertEquals(0, f.keptMask)
        f.edge(X, true, 2500); assertTrue("the next press passes", gameX(f, true))
    }

    @Test fun aKeptCancelledPressIsNeverLeftDown() {
        // the keys back and the button pressed again before F: the same press for the game (it never saw an up) - fired at its point
        val r = engine()
        r.edge(X, true, 1000); r.keep("PAD3", 5, 0, 3, 1100); r.cancelUp(X, 1300)
        r.edge(X, true, 1500)
        assertEquals(HoldRelease.CONFIRMED, r.state(X)); assertEquals(0, r.keptMask); assertTrue(gameX(r, true))
        assertTrue(r.due(1678)); assertFalse("fired as a held press: up for the game, still held", gameX(r, true))
        assertEquals(HoldRelease.FORCED, r.state(X))
        // gates closed at F: let go all the same (no picture), never a stuck down
        val g = engine()
        val fires = ArrayList<Int>()
        g.onFire = { p, _ -> fires += p }
        g.edge(X, true, 1000); g.keep("PAD3", 5, 0, 3, 1100); g.cancelUp(X, 1300)
        g.gatesOpen = { false }
        assertTrue(g.due(1678)); assertFalse(gameX(g, false)); assertEquals(emptyList<Int>(), fires)
        // the screen lost, a controller change, another word for its position: let go at once (true = send the state again)
        val p = engine()
        p.edge(X, true, 1000); p.keep("PAD3", 5, 0, 3, 1100); p.cancelUp(X, 1300)
        assertTrue("pause", p.pause()); assertFalse(gameX(p, false)); assertEquals(HoldRelease.NEVER, p.nextAt())
        val c = engine()
        c.edge(X, true, 1000); c.keep("PAD3", 5, 0, 3, 1100); c.cancelUp(X, 1300)
        assertTrue("a controller change", c.cancelPending()); assertFalse(gameX(c, false))
        val w = engine()
        w.edge(X, true, 1000); w.keep("PAD3", 5, 0, 3, 1100); w.cancelUp(X, 1300)
        assertTrue("its position closed", w.closed(5, 1350)); assertFalse(gameX(w, false)); assertEquals(HoldRelease.IDLE, w.state(X))
        val n = engine()
        n.edge(X, true, 1000); n.keep("PAD3", 5, 0, 3, 1100); n.cancelUp(X, 1300)
        n.reset(); assertEquals(0, n.keptMask)
        // nothing kept: pause / cancelPending say nothing changed (no resend)
        val q = engine()
        q.edge(X, true, 1000); q.keep("PAD3", 5, 0, 3, 1100)
        assertFalse(q.pause())
    }

    @Test fun theHatsCancelThroughHoldCast() {
        HoldCast.gates = { true }
        HoldCast.later = { _, _ -> }
        var scheduled = HoldRelease.NEVER
        HoldCast.schedule = { scheduled = it }
        var resent = 0
        HoldCast.setResend { resent++ }
        var now = 20_000L
        HoldCast.clock = { now }; HoldCast.bandClock = { now }
        try {
            HoldCast.padReset(true)
            HoldCast.onMap(JSONObject().put("type", "holdmap").put("on", true).put("b", "bare:2").put("why", "on").put("cn", 3).put("ft", 17))
            HoldCast.padIn(0, true, false, false, false, now)                           // D-pad Up down (the hat)
            now += 100
            HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 2).put("hk", "keep").put("key", "PADDUP").put("need", 3))
            assertEquals("the fill first (m206)", 20_373L, scheduled)
            // the palm at +400: the hat's ACTION_CANCEL, centred (ExternalController), handed over as a cancel (XServerScreen)
            now = 20_400L
            HoldCast.canceling(true)
            try { HoldCast.padIn(0, false, false, false, false, now) } finally { HoldCast.canceling(false) }
            assertEquals("Up kept down for the game", HoldRelease.bitOf(UP), HoldCast.keptMask())
            assertTrue("the game's Up", HoldRelease.outDpad(0, false, HoldCast.forcedMask(), HoldCast.keptMask()))
            now = 20_678L; HoldCast.fireNow(now)
            assertEquals("the fill: the state sent again with Up let go", 1, resent)
            assertEquals(0, HoldCast.keptMask()); assertEquals(0, HoldCast.forcedMask())
            assertFalse(HoldRelease.outDpad(0, false, HoldCast.forcedMask(), HoldCast.keptMask()))
            // keys back, Up pressed again: a clean edge, the game gets it at once
            now = 21_500L
            HoldCast.padIn(0, true, false, false, false, now)
            assertTrue(HoldRelease.outDpad(0, true, HoldCast.forcedMask(), HoldCast.keptMask()))
            assertEquals(HoldRelease.HELD, HoldCast.release.state(UP))
            HoldCast.padIn(0, false, false, false, false, now + 100)
            // without the cancel flag an up is an up (the tap's road, as before)
            HoldCast.padIn(1 shl 2, false, false, false, false, now + 200)
            HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "keep").put("key", "PAD3").put("need", 3))
            HoldCast.padIn(0, false, false, false, false, now + 400)
            assertEquals(HoldRelease.IDLE, HoldCast.release.state(X)); assertEquals(0, HoldCast.keptMask())
            // the screen lost with a kept press: let go and sent at once
            HoldCast.padIn(1 shl 2, false, false, false, false, now + 1000)
            HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", 5).put("hk", "keep").put("key", "PAD3").put("need", 3))
            HoldCast.canceling(true)
            try { HoldCast.padIn(0, false, false, false, false, now + 1300) } finally { HoldCast.canceling(false) }
            val r0 = resent
            HoldCast.focusLost()
            assertEquals(r0 + 1, resent); assertEquals(0, HoldCast.keptMask())
            HoldCast.focusBack()
        } finally {
            HoldCast.setResend(null)
        }
    }

    @Test fun theCancelsRoadsInTheSources() {
        fun src(mod: String, path: String) = java.io.File(listOf(java.io.File("../$mod"), java.io.File(mod)).first { it.isDirectory }, path).readText()
        val x = src("app", "src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt")
        val keys = x.substringAfter("val onKeyEvent: (AndroidEvent.KeyEvent) -> Boolean = {").substringBefore("val onMotionEvent:")
        assertTrue("a cancelled key up is handed over as one", keys.contains("it.event.action == KeyEvent.ACTION_UP && it.event.isCanceled"))
        assertTrue(keys.contains("com.jrees.wowcompanion.HoldCast.canceling(true)") && keys.contains("com.jrees.wowcompanion.HoldCast.canceling(false)"))
        val motion = x.substringAfter("val onMotionEvent: (AndroidEvent.MotionEvent) -> Boolean = {").substringBefore("val onGuestProgramTerminated:")
        assertTrue("a joystick ACTION_CANCEL too", motion.contains("MotionEvent.ACTION_CANCEL") && motion.contains("com.jrees.wowcompanion.HoldCast.canceling(true)"))
        // round 2: the press's source around the handlers (a key's device + keycode, a motion's hat), a REAL up handed over before them
        assertTrue("a key's source", keys.contains("com.jrees.wowcompanion.HoldCast.inputFrom(it.event.deviceId, it.event.keyCode)") &&
            keys.contains("com.jrees.wowcompanion.HoldCast.inputFrom(0, 0)"))
        assertTrue("a real (not cancelled) up first", keys.contains("val realUp = it.event.action == KeyEvent.ACTION_UP && !it.event.isCanceled") &&
            keys.indexOf("com.jrees.wowcompanion.HoldCast.realUp(it.event.deviceId, it.event.keyCode)") in 0 until keys.indexOf("handled = winHandler.onKeyEvent(it.event)"))
        assertTrue("a motion's source: its hat", motion.contains("com.jrees.wowcompanion.HoldCast.inputFrom(it.event.deviceId, com.jrees.wowcompanion.HoldCast.SRC_MOTION)") &&
            motion.contains("com.jrees.wowcompanion.HoldCast.inputFrom(0, 0)"))
        val ec = src("app", "src/main/java/com/winlator/inputcontrols/ExternalController.java")
        assertTrue("the hat's cancel is taken and centred (its axes are the last ones)", ec.contains("isJoystickCancel(event)") &&
            ec.contains("java.util.Arrays.fill(this.state.dpad, false);"))
        assertTrue("round 2: the hat's directions down at the cancel are held off until it reads them released (no second press)",
            ec.contains("hatCut[i] = true") && ec.contains("if (hatCut[i])"))
        assertTrue("round 2: that released reading is the hat's real up for hold to cast", ec.contains("com.jrees.wowcompanion.HoldCast.hatUp(event.getDeviceId(), i)"))
        assertTrue("round 2: the sticks and the analog triggers let go at the cancel", ec.contains("axisL2 = 0f; axisR2 = 0f; applyTriggers();") &&
            ec.contains("state.thumbLX = 0f; state.thumbLY = 0f; state.thumbRX = 0f; state.thumbRY = 0f;"))
        val w = src("app", "src/main/java/com/winlator/winhandler/PadOut.java")      // int/1536: WinHandler.holdOut's body
        assertTrue("the kept downs on, the forced ups off", w.contains("o.buttons = (short) ((s.buttons | (k & 0x0F)) & ~(m & 0x0F));"))
    }

    // 15 the int/1533 review, round 2: A REAL RELEASE AFTER THE KEYS COME BACK. A palm cancelled X's up (KEPT: down for the game to its
    // fill), the keys came back and the player let X go BEFORE the fill: Android hands that up to the game's window although its down was
    // cancelled (InputDispatcher lets an inconsistent key up through), but the controller already read X up, so no edge reached hold to
    // cast and the kept X cast the HOLD at the fill. Now that real up lets a KEPT press go at once - a release before the fill, the tap
    @Test fun aRealUpLetsAKeptPressGoBeforeItsFill() {
        val e = engine()
        val fires = ArrayList<Int>()
        e.onFire = { p, _ -> fires += p }
        e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1100); e.cancelUp(X, 1300)
        assertTrue("KEPT, the real up at 1500 (before F 1678): let go, the state sent again", e.realUp(X))
        assertEquals(HoldRelease.IDLE, e.state(X)); assertEquals(0, e.keptMask); assertFalse(gameX(e, false))
        assertEquals(HoldRelease.NEVER, e.nextAt())
        assertFalse("nothing at F: the release decided (the tap)", e.due(1678)); assertEquals(emptyList<Int>(), fires)
        // anything not KEPT: nothing (a held press's own up is its edge; a fired one is up for the game already)
        val c = engine()
        c.edge(X, true, 1000); c.keep("PAD3", 5, 0, 3, 1100)
        assertFalse(c.realUp(X)); assertEquals(HoldRelease.CONFIRMED, c.state(X))
        val f = engine()
        f.edge(X, true, 1000); f.keep("PAD3", 5, 0, 3, 1100); f.cancelUp(X, 1300); f.due(1678)
        assertFalse("its fill came first: the real up afterwards is nothing", f.realUp(X)); assertEquals(HoldRelease.IDLE, f.state(X))
        assertFalse(engine().realUp(-1)); assertFalse(engine().realUp(HoldRelease.CTLS))
    }

    @Test fun theRealUpThroughHoldCastByItsSource() {
        HoldCast.gates = { true }
        val later0 = HoldCast.later; val sched0 = HoldCast.schedule
        val posted = ArrayList<() -> Unit>()
        HoldCast.later = { _, f -> posted += f }
        var scheduled = HoldRelease.NEVER
        HoldCast.schedule = { scheduled = it }
        var resent = 0
        HoldCast.setResend { resent++ }
        var now = 30_000L
        HoldCast.clock = { now }; HoldCast.bandClock = { now }
        val pad = 7; val other = 8; val keyX = 99; val keyY = 100
        fun keep(pos: Int, key: String) =
            HoldCast.onFacecast(JSONObject().put("type", "facecast").put("pos", pos).put("hk", "keep").put("key", key).put("need", 3))
        try {
            HoldCast.padReset(true)
            HoldCast.onMap(JSONObject().put("type", "holdmap").put("on", true).put("b", "bare:5").put("why", "on").put("cn", 3).put("ft", 17))
            // X pressed by device 7's KEYCODE_BUTTON_X (99): its source taken at the down edge
            HoldCast.inputFrom(pad, keyX)
            try { HoldCast.padIn(1 shl 2, false, false, false, false, now) } finally { HoldCast.inputFrom(0, 0) }
            now += 100; keep(5, "PAD3")
            now = 30_300L
            HoldCast.canceling(true)
            try { HoldCast.padIn(0, false, false, false, false, now) } finally { HoldCast.canceling(false) }
            assertEquals(HoldRelease.KEPT, HoldCast.release.state(X))
            // another device's X, this device's Y: not this press
            HoldCast.realUp(other, keyX); HoldCast.realUp(pad, keyY)
            assertEquals(HoldRelease.KEPT, HoldCast.release.state(X)); assertEquals(0, posted.size)
            // its own real up (before the handlers): let go, the timer off, the state sent again after the event in hand
            now = 30_500L
            HoldCast.realUp(pad, keyX)
            assertEquals(HoldRelease.IDLE, HoldCast.release.state(X)); assertEquals(0, HoldCast.keptMask())
            assertEquals(HoldRelease.NEVER, scheduled)
            assertEquals(1, posted.size); posted.removeAt(0)(); assertEquals(1, resent)
            // THE HAT: D-pad Up pressed by a motion of device 7 (its source: the hat's up); the cut's released reading lets it go
            HoldCast.inputFrom(pad, HoldCast.SRC_MOTION)
            try { HoldCast.padIn(0, true, false, false, false, now) } finally { HoldCast.inputFrom(0, 0) }
            now += 100; keep(2, "PADDUP")
            now += 200
            HoldCast.canceling(true)
            try { HoldCast.padIn(0, false, false, false, false, now) } finally { HoldCast.canceling(false) }
            assertEquals(HoldRelease.KEPT, HoldCast.release.state(UP))
            HoldCast.hatUp(pad, 1); HoldCast.hatUp(other, 0)
            assertEquals("the hat's right, another device's up: not this press", HoldRelease.KEPT, HoldCast.release.state(UP))
            HoldCast.hatUp(pad, 0)
            assertEquals(HoldRelease.IDLE, HoldCast.release.state(UP)); assertEquals(0, HoldCast.keptMask())
            posted.removeAt(0)(); assertEquals(2, resent)
            // a press with no known source (the on-screen pad, a resend): KEPT to its fill as before (no real up can name it)
            now += 1000
            HoldCast.padIn(1 shl 2, false, false, false, false, now)
            now += 100; keep(5, "PAD3")
            now += 100
            HoldCast.canceling(true)
            try { HoldCast.padIn(0, false, false, false, false, now) } finally { HoldCast.canceling(false) }
            HoldCast.realUp(0, 0); HoldCast.realUp(pad, keyX)
            assertEquals(HoldRelease.KEPT, HoldCast.release.state(X))
        } finally {
            HoldCast.setResend(null); HoldCast.later = later0; HoldCast.schedule = sched0; HoldCast.inputFrom(0, 0)
        }
    }
}
