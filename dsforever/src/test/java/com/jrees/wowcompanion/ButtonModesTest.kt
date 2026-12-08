package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUTTON MODES (PadMap m226, Book b101; the user, 2026-12-06: "I want to set eat main button to trigger on tap or release like with the
 * jump, I want an option to change hold to cast to be double tap to cast and then a option to set the hold or double tap gap time"):
 * the launcher's half - [HoldRelease]'s double tap (pure, the clock the caller's) and its per-place hold time, HoldCast's map of the
 * places' own settings (the holdmap's `md`) and the layer at the press, and [ButtonModes]' values for the Controller room.
 *
 * The rules: ONE action per double tap (the first release held back for the game, or the second press's down carrying the router's
 * code, never both), nothing repeated or queued, nothing fired without a fresh press; a press of a place with no setting of its own
 * passes exactly as before (no added latency).
 */
class ButtonModesTest {
    private val X = HoldRelease.X
    private val A = HoldRelease.A

    private fun engine(cn: Int? = 3, ft: Int? = 17) = HoldRelease().apply { this.cn = cn; this.ft = ft }
    /** release-main double tap (the router keeps the press; its release decides by our code) */
    private fun dr(w: Long = 300L) = HoldRelease.PlaceMode(press = false, dbl = true, windowMs = w, need = null)
    /** press-main double tap (the router acts on the press; a coded key-down runs the second action) */
    private fun dp(w: Long = 300L) = HoldRelease.PlaceMode(press = true, dbl = true, windowMs = w, need = null)
    private fun bit(c: Int) = HoldRelease.bitOf(c)

    private val gates0 = HoldCast.gates
    @After fun clean() {
        HoldCast.gates = gates0
        HoldCast.padReset(true); HoldCast.release.cn = null; HoldCast.release.ft = null; HoldCast.mapWhy = ""
        HoldCast.watch.reset(); HoldCast.watch.map = emptySet(); HoldCast.watch.modes = emptyMap(); HoldCast.takeover.clear()
        HoldCast.clock = { android.os.SystemClock.uptimeMillis() }; HoldCast.bandClock = { android.os.SystemClock.elapsedRealtime() }
    }

    // ------------------------------------------------------------------------------------------------ double tap, main on the release

    @Test fun releaseMainTheFirstReleaseWaitsTheWindowThenTheMain() {
        val e = engine(); e.modeOf = { if (it == X) dr() else null }
        val doubles = ArrayList<Pair<Int, Int>>(); e.onDouble = { p, l -> doubles += p to l }
        e.edge(X, true, 1000)
        assertEquals("the press passes at once (the router keeps it)", 0, e.forcedMask or e.keptMask)
        assertEquals("no armed code for a double tap's press", 0, e.markCode(1000))
        assertFalse("its keep word (dt) starts no fire", e.keep("PAD3", 5, 0, 3, 1040, dt = true, dw = 300))
        assertEquals("no fire at a fill: a double tap has no hold", HoldRelease.NEVER, e.nextAt())
        e.edge(X, false, 1080)
        assertEquals("let go: still DOWN for the game while the window runs", bit(X), e.keptMask)
        assertEquals("the window: 300 ms after the release", 1380L, e.nextAt())
        assertFalse(e.due(1379)); assertEquals(bit(X), e.keptMask)
        assertTrue("the window passed: the up goes now (the main, at the router)", e.due(1380))
        assertEquals(0, e.keptMask or e.forcedMask)
        assertEquals("no code with it (the router runs the main)", 0, e.markCode(1380))
        assertTrue("no double", doubles.isEmpty())
    }

    @Test fun releaseMainASecondPressInsideTheWindowFiresTheSecondActionOnce() {
        val e = engine(); e.modeOf = { if (it == X) dr() else null }
        val doubles = ArrayList<Pair<Int, Int>>(); e.onDouble = { p, l -> doubles += p to l }
        e.edge(X, true, 1000); e.keep("PAD3", 5, 1, 3, 1040, dt = true, dw = 300)
        e.edge(X, false, 1080)
        e.edge(X, true, 1200)
        assertEquals("the second press: the kept press goes UP for the game now, the second press never reaches it", bit(X), e.forcedMask)
        assertEquals(0, e.keptMask)
        assertEquals("X's own code with that up (6 + X)", HoldRelease.markOf(X), e.markCode(1200))
        assertEquals("one double, at LT's X", listOf(5 to 1), doubles)
        assertFalse("nothing more due", e.due(2000)); assertEquals(1, doubles.size)
        e.edge(X, false, 1260)
        assertEquals("its release: nothing for the game (it never saw that press)", 0, e.forcedMask or e.keptMask)
        assertEquals("the code ends with the second press's release (never on a later press)", 0, e.markCode(1261))
        e.edge(X, true, 1300)
        assertEquals("the next press is a first press again (no code, kept by the router)", 0, e.markCode(1300))
        assertEquals(0, e.forcedMask or e.keptMask)
        e.edge(X, false, 1350); e.due(1650)
        assertEquals(1, doubles.size)
    }

    @Test fun releaseMainNoFreeTriggerTheTwoPressesAreOneMain() {
        val e = engine(); e.modeOf = { if (it == X) dr() else null }; e.trigFree = { false }
        val doubles = ArrayList<Pair<Int, Int>>(); e.onDouble = { p, l -> doubles += p to l }
        e.edge(X, true, 1000); e.edge(X, false, 1080); e.edge(X, true, 1200)
        assertEquals("no code can go (LT + RT held): nothing forced, nothing held back - one long press for the game", 0, e.forcedMask or e.keptMask)
        assertTrue(doubles.isEmpty())
        e.edge(X, false, 1300)
        assertEquals("its release passes (the router: the main, once)", 0, e.forcedMask or e.keptMask)
        assertEquals(HoldRelease.NEVER, e.nextAt())
    }

    @Test fun releaseMainAHeldPressNeverFiresTheSecondAction() {
        val e = engine(); e.modeOf = { if (it == X) dr() else null }
        e.edge(X, true, 1000); e.keep("PAD3", 5, 0, 3, 1040, dt = true, dw = 300)
        for (t in listOf(1500L, 2000L, 2999L)) assertFalse(e.due(t))
        assertEquals(0, e.forcedMask)
        e.edge(X, false, 3000)
        assertEquals("the window runs from the release", 3300L, e.nextAt())
        assertTrue(e.due(3300)); assertEquals(0, e.keptMask)
    }

    @Test fun releaseMainTheWindowIsThePlacesOwn() {
        val e = engine(); e.modeOf = { if (it == X) dr(800L) else null }
        e.edge(X, true, 1000); e.edge(X, false, 1050)
        assertEquals(1850L, e.nextAt())
    }

    @Test fun releaseMainTheRouterKeptItAsAHoldLetsItGo() {
        // our map said double tap, the router's word says a plain hold (its settings changed since): the release as made
        val e = engine(); e.modeOf = { if (it == X) dr() else null }
        e.edge(X, true, 1000); e.edge(X, false, 1060)
        assertEquals(bit(X), e.keptMask)
        assertTrue("a keep word without dt: due now", e.keep("PAD3", 5, 0, 3, 1070))
        assertTrue(e.due(1070)); assertEquals(0, e.keptMask)
    }

    @Test fun releaseMainTheRouterSaysDoubleTapOurMapDidNot() {
        val e = engine(); e.modeOf = { null }
        e.edge(X, true, 1000)
        assertFalse(e.keep("PAD3", 5, 0, 3, 1040, dt = true, dw = 250))
        assertEquals("no fire at a fill", HoldRelease.NEVER, e.nextAt())
        e.edge(X, false, 1100)
        assertEquals("its release held back for the word's window", bit(X), e.keptMask)
        assertEquals(1350L, e.nextAt())
    }

    // ------------------------------------------------------------------------------------------------ double tap, main on the press

    @Test fun pressMainTheSecondPressInsideTheWindowCarriesTheCode() {
        val e = engine(); e.modeOf = { if (it == A) dp() else null }
        val doubles = ArrayList<Pair<Int, Int>>(); e.onDouble = { p, l -> doubles += p to l }
        e.edge(A, true, 1000)
        assertEquals("the first press: as made (the main at the router, at once)", 0, e.forcedMask or e.keptMask)
        assertEquals(0, e.markCode(1000))
        e.edge(A, false, 1080)
        assertEquals("its release: as made", 0, e.forcedMask or e.keptMask)
        e.edge(A, true, 1300)
        assertEquals("220 ms after the release: the second press's down carries A's code", HoldRelease.markOf(A), e.markCode(1300))
        assertEquals("and passes (the router runs the second action on it)", 0, e.forcedMask or e.keptMask)
        assertEquals(listOf(8 to 0), doubles)
        e.edge(A, false, 1350)
        assertEquals("the code ends with its release", 0, e.markCode(1350))
        e.edge(A, true, 1500)
        assertEquals("a third press 150 ms later: a first press again (no code)", 0, e.markCode(1500))
        e.edge(A, false, 1550)
        e.edge(A, true, 1700)
        assertEquals("its own second press: a double again", HoldRelease.markOf(A), e.markCode(1700))
        assertEquals(2, doubles.size)
    }

    @Test fun pressMainTooLateIsAFirstPress() {
        val e = engine(); e.modeOf = { if (it == A) dp() else null }
        e.edge(A, true, 1000); e.edge(A, false, 1080); e.edge(A, true, 1381)
        assertEquals("301 ms after the release: no code", 0, e.markCode(1381))
        e.edge(A, false, 1400); e.edge(A, true, 1600)
        assertEquals("...it was a first press: this one is its second", HoldRelease.markOf(A), e.markCode(1600))
    }

    @Test fun pressMainNoFreeTriggerNoCode() {
        val e = engine(); e.modeOf = { if (it == A) dp() else null }; e.trigFree = { false }
        val doubles = ArrayList<Pair<Int, Int>>(); e.onDouble = { p, l -> doubles += p to l }
        e.edge(A, true, 1000); e.edge(A, false, 1080); e.edge(A, true, 1200)
        assertEquals(0, e.markCode(1200)); assertTrue(doubles.isEmpty())
    }

    @Test fun anotherControlsDoubleTapNeverMarksThisOne() {
        val e = engine(); e.modeOf = { if (it == A) dp() else null }
        e.edge(A, true, 1000); e.edge(A, false, 1080); e.edge(X, true, 1100); e.edge(X, false, 1150)
        e.edge(A, true, 1200)
        assertEquals(HoldRelease.markOf(A), e.markCode(1200))
    }

    @Test fun closedGatesAndPauseTurnDoubleTapOff() {
        val e = engine(); e.modeOf = { if (it == X) dr() else null }; e.gatesOpen = { false }
        e.edge(X, true, 1000); e.edge(X, false, 1080)
        assertEquals("gates closed: the release as made", 0, e.keptMask)
        e.gatesOpen = { true }
        e.edge(X, true, 2000); e.edge(X, false, 2080)
        assertEquals(bit(X), e.keptMask)
        assertTrue("the app lost the screen: the held-back release goes now", e.pause())
        assertEquals(0, e.keptMask)
    }

    @Test fun aPlaceWithoutSettingsIsUntouched() {
        val e = engine(); e.modeOf = { null }
        e.edge(X, true, 1000); e.edge(X, false, 1080); e.edge(X, true, 1150); e.edge(X, false, 1200)
        assertEquals(0, e.forcedMask or e.keptMask)
        assertEquals(0, e.markCode(1150))
    }

    // ------------------------------------------------------------------------------------------------ the place's own hold time

    @Test fun aPlacesOwnHoldTimeSetsItsFirePoint() {
        val e = engine(); e.modeOf = { if (it == X) HoldRelease.PlaceMode(press = false, dbl = false, windowMs = 300L, need = 5) else null }
        e.edge(X, true, 1000)
        assertTrue("its keep word (need 5) confirms it", e.keep("PAD3", 5, 0, 5, 1040))
        assertEquals("F(5, 17) after the press", 1000 + HoldRelease.fireMs(5, 17), e.nextAt())
        e.cn = 4
        assertTrue("Settings' hold time changing leaves a place's own alone", e.state(X) == HoldRelease.CONFIRMED)
        assertTrue(e.due(1000 + HoldRelease.fireMs(5, 17)))
        assertEquals(bit(X), e.forcedMask)
    }

    @Test fun theKeepWordsNeedWins() {
        val e = engine(); e.modeOf = { null }
        e.edge(X, true, 1000)
        assertTrue("the place's own need (6, own) for this press: taken, not given up", e.keep("PAD3", 5, 0, 6, 1040, own = true))
        assertEquals(1000 + HoldRelease.fireMs(6, 17), e.nextAt())
        val s = engine(); s.modeOf = { null }
        s.edge(X, true, 1000)
        assertFalse("Settings' need that differs (not own): stale, the release decides (as before)", s.keep("PAD3", 5, 0, 4, 1040))
    }

    // ------------------------------------------------------------------------------------------------ HoldCast: the map and the layer

    @Test fun theHoldmapsMdIsParsed() {
        val msg = JSONObject("""{"type":"holdmap","v":"m226","on":true,"b":"bare:8,lt:5,rt:6","why":"on","cn":3,"ft":17,
            "md":{"bare:8":{"p":1,"d":1,"w":250},"lt:5":{"p":0,"d":1,"w":300,"n":5},"rt:6":{"p":0,"n":4}}}""")
        val m = HoldCast.parseModes(msg)
        assertEquals(HoldRelease.PlaceMode(true, true, 250L, null), m[HoldCast.key(0, 8)])
        assertEquals(HoldRelease.PlaceMode(false, true, 300L, 5), m[HoldCast.key(1, 5)])
        assertEquals(HoldRelease.PlaceMode(false, false, 300L, 4), m[HoldCast.key(2, 6)])
        assertNull("B never", HoldCast.parseModes(JSONObject("""{"type":"holdmap","on":true,"md":{"bare:7":{"d":1}}}"""))[HoldCast.key(0, 7)])
        assertTrue("an old add-on (no md): none", HoldCast.parseModes(JSONObject("""{"type":"holdmap","on":true,"b":"bare:8"}""")).isEmpty())
        assertTrue("a bad window falls back to 300", HoldCast.parseModes(JSONObject("""{"type":"holdmap","on":true,"md":{"bare:8":{"p":1,"d":1,"w":5}}}"""))[HoldCast.key(0, 8)]!!.windowMs == 300L)
    }

    @Test fun thePressTakesTheModeOfItsLayer() {
        HoldCast.gates = { true }
        HoldCast.onMap(JSONObject("""{"type":"holdmap","v":"m226","on":true,"b":"lt:5,bare:5","why":"on","cn":3,"ft":17,
            "md":{"lt:5":{"p":0,"d":1,"w":300}}}"""))
        val l2 = 1 shl 10
        HoldCast.padIn(1 shl 2, false, false, false, false, 1000)        // the bare X: no setting of its own
        assertTrue(HoldCast.release.state(X) != HoldRelease.DT_HELD)
        HoldCast.padIn(0, false, false, false, false, 1050)
        HoldCast.padIn(l2, false, false, false, false, 1100)              // LT down, then X
        HoldCast.padIn(l2 or (1 shl 2), false, false, false, false, 1120)
        assertEquals("LT + X: its double tap", HoldRelease.DT_HELD, HoldCast.release.state(X))
        HoldCast.padIn(l2, false, false, false, false, 1200)
        assertEquals(HoldRelease.bitOf(X), HoldCast.keptMask())
    }

    @Test fun theWatchDrawsNoRingForADoubleTapAndPacesItsOwnTime() {
        val w = HoldCast.Watch(ticksOf = { 3 }, ftOf = { 17 }, bumpOf = { 0L }, earlyOf = { false }, waitsOf = { false }, gameOf = { false })
        w.map = setOf(HoldCast.key(1, 5), HoldCast.key(0, 6))
        w.modes = mapOf(HoldCast.key(1, 5) to HoldRelease.PlaceMode(false, true, 300L, null), HoldCast.key(0, 6) to HoldRelease.PlaceMode(false, false, 300L, 5))
        w.press(5, 1, 1000)
        assertEquals("a double tap's press: no charge ring", -1f, w.progress(5, 1100), 0f)
        w.press(6, 0, 1000)
        assertEquals("the place's own 5 looks", HoldRelease.fireMs(5, 17), w.fullMs(6))
    }

    // ------------------------------------------------------------------------------------------------ the room's values

    @Test fun theCellsAreTheFourthPagesCode37AndTheValue() {
        assertEquals(PadMapModel.page4(37) + (PadMapModel.ROW_PADTAB to 4), PadMapModel.holdModeCells(ButtonModes.V_DOUBLE))
        assertEquals(37..37, PadMapModel.PAGE4_CODES["hold modes"])
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals("every fourth-page code its own", all.size, all.toSet().size)
    }

    @Test fun theChipsStepTheirValues() {
        val none: ButtonModes.Mode? = null
        assertEquals("main: as before is the release (a plain button)", ButtonModes.V_PRESS, ButtonModes.mainNext(none, jump = false))
        assertEquals("the Jump's as before is the press", ButtonModes.V_RELEASE, ButtonModes.mainNext(none, jump = true))
        assertEquals(ButtonModes.V_RELEASE, ButtonModes.mainNext(ButtonModes.Mode(fm = "p"), jump = false))
        assertEquals(ButtonModes.V_DOUBLE, ButtonModes.secondNext(none))
        assertEquals(ButtonModes.V_HOLD, ButtonModes.secondNext(ButtonModes.Mode(dt = true)))
        // the hold's time: Settings' (3 looks, 0.4 s) then 4, 5, 6, round to 2
        assertEquals(ButtonModes.V_LOOKS_0 + 2, ButtonModes.timeNext(none, settingsLooks = 3))
        assertEquals(ButtonModes.V_LOOKS_0 + 0, ButtonModes.timeNext(ButtonModes.Mode(hn = 6), settingsLooks = 3))
        // the double tap's window: 300 then 350 ... 1000, round to 150
        assertEquals(ButtonModes.V_WINDOW_0 + 4, ButtonModes.timeNext(ButtonModes.Mode(dt = true), settingsLooks = 3))
        assertEquals(ButtonModes.V_WINDOW_0, ButtonModes.timeNext(ButtonModes.Mode(dt = true, dw = 1000), settingsLooks = 3))
        assertEquals("0.4 s", ButtonModes.timeWord(none, settingsLooks = 3))
        assertEquals("1.0 s", ButtonModes.timeWord(ButtonModes.Mode(hn = 6), settingsLooks = 3))
        assertEquals("0.3 s", ButtonModes.timeWord(ButtonModes.Mode(dt = true), settingsLooks = 3))
        assertEquals("0.25 s", ButtonModes.timeWord(ButtonModes.Mode(dt = true, dw = 250), settingsLooks = 3))
        // the local echo of a value
        assertEquals(ButtonModes.Mode(fm = "p", dt = true, hn = 4, dw = 800),
            ButtonModes.apply(ButtonModes.apply(ButtonModes.apply(ButtonModes.apply(none, 2), 4), 7), 18))
    }

    @Test fun theChipsWordsAreTranslated() {
        val src = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { java.io.File(it) }.first { it.isDirectory }
        for ((l, want) in listOf("es" to listOf("Al pulsar", "Al soltar", "Doble toque", "Mantener"), "fr" to listOf("À l'appui", "Au relâchement", "2 appuis", "Maintenir"))) {
            val t = java.io.File(src, "$l.json").readText(Charsets.UTF_8)
            val o = JSONObject(t).getJSONObject("plain")
            assertEquals(l, want, listOf("On press", "On release", "Double tap", "Hold").map { o.optString(it) })
            assertTrue("$l keeps CRLF", t.contains("\r\n") && !t.replace("\r\n", "").contains("\n"))
        }
    }

    @Test fun theControllersChipComesInTheDoc() {
        fun c(extra: String) = PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","v":"p68","c":{"on":true,"view":"normal","focus":"modes","pos":8,"set":2,"shown":2$extra}}"""))!!
        assertEquals("the chip under the cursor (PadTabCtl p68)", 2, c(",\"mrow\":2").mrow)
        assertEquals("none said: none", 0, c("").mrow)
        assertEquals("out of range: clamped", 3, c(",\"mrow\":9").mrow)
        assertEquals("modes", c("").focus)
    }

    @Test fun ltRtsNoteIsTranslated() {
        val src = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { java.io.File(it) }.first { it.isDirectory }
        for ((l, want) in listOf("es" to "Sin doble toque en ZL + ZR", "fr" to "Pas de 2 appuis sur ZL + ZR")) {
            val o = JSONObject(java.io.File(src, "$l.json").readText(Charsets.UTF_8)).getJSONObject("plain")
            assertEquals(l, want, o.optString(PadTabPage.MODE_LTRT))
        }
    }

    /** the user, 2026-12-07: "If it set to tap then the button saying "bind hold" don't make sense. Make it consistent" */
    @Test fun doubleTapWordsAreTranslated() {
        val src = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { java.io.File(it) }.first { it.isDirectory }
        val want = mapOf("es" to listOf("Asignar doble toque", "Quitar hechizo de doble toque"), "fr" to listOf("Assigner 2 appuis", "Retirer le sort 2 appuis"))
        for ((l, ws) in want) {
            val o = JSONObject(java.io.File(src, "$l.json").readText(Charsets.UTF_8)).getJSONObject("plain")
            assertEquals(l, ws, listOf(o.optString(PadTabPage.HOLD_BIND_DT), o.optString(PadTabPage.UNHOLD_DT)))
        }
    }

    @Test fun thePadmapsHoldCarriesTheSettings() {
        val m = PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m226","m":{"page":1,"pages":3,"hold":{"on":true},"sets":[{"set":2,"slots":[
            {"pos":8,"s":20,"kind":"spell","n":"Lightning Bolt","id":403,"i":1,"h":{"n":"Chain Lightning","id":421,"i":2,"fm":"p","dt":1,"hn":5,"dw":250}},
            {"pos":6,"s":18,"kind":"spell","n":"Healing Wave","id":331,"i":3,"h":{"n":"Chain Heal","id":1064,"i":4}}]}]}}"""))!!
        val st = m.sets.first { it.set == 2 }
        assertEquals(ButtonModes.Mode(fm = "p", dt = true, hn = 5, dw = 250), st.slots.first { it.pos == 8 }.hold!!.mode)
        assertNull("no settings of its own: none", st.slots.first { it.pos == 6 }.hold!!.mode)
    }
}
