package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * ISSUE 649 (a 1.0.44 report: the game closed while the character loaded; the bottom screen stayed on "Loading your character" and the
 * first-time D-pad prompt asked the closed game for its controller every 2 s for ~90 min, "hold NOT sent (try 2715)"), off-device: the
 * asks stop when the game is gone or a new game starts, and after SetupHold.MAX_TRIES; GameLife tells its start, end and screen going;
 * the host clears the wait and its loading screen on each (its wiring, read from the source as the other host tests do).
 */
class SetupHoldTest {
    private val src = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion"), File("companion/app/src/main/java/com/jrees/wowcompanion"))
        .first { it.isDirectory }
    private val fork = listOf(File("src/main/java/com/jrees/wowcompanion/fork"), File("dsforever/src/main/java/com/jrees/wowcompanion/fork"))
        .first { it.isDirectory }
    private val off = ArrayList<() -> Unit>()
    @After fun down() { off.forEach { it() } }

    private val t0 = 1_000_000_000_000L

    @Test fun theAsksGoOnWhileTheGameRuns() {
        assertEquals(SetupHold.Next.ASK, SetupHold.next(true, true, endedAt = 0L, startedAt = t0 - 60_000, askedSince = t0, tries = 0))
        assertEquals(SetupHold.Next.ASK, SetupHold.next(true, true, endedAt = t0 - 120_000, startedAt = t0 - 60_000, askedSince = t0, tries = 40))
        // the companion app alone (no launcher): it cannot see the game's life; only the cap ends the asks
        assertEquals(SetupHold.Next.ASK, SetupHold.next(false, false, 0L, 0L, t0, SetupHold.MAX_TRIES - 1))
    }

    @Test fun theGameGoneEndsTheWait() {
        // the report: the game's screen gone (the launcher's game screen down)
        assertEquals(SetupHold.Next.GAME_GONE, SetupHold.next(true, false, 0L, t0 - 60_000, t0, 5))
        // the game ended after the asks began (its screen not gone yet: issue #139's window)
        assertEquals(SetupHold.Next.GAME_GONE, SetupHold.next(true, true, endedAt = t0 + 90_000, startedAt = t0 - 60_000, askedSince = t0, tries = 50))
        // a fresh launch since the asks began
        assertEquals(SetupHold.Next.GAME_GONE, SetupHold.next(true, true, endedAt = t0 + 90_000, startedAt = t0 + 95_000, askedSince = t0, tries = 50))
        assertEquals(SetupHold.Next.GAME_GONE, SetupHold.next(false, false, 0L, t0 + 5_000, t0, 3))
    }

    @Test fun theAsksAreCapped() {
        assertEquals(SetupHold.Next.TRIES_SPENT, SetupHold.next(true, true, 0L, t0 - 60_000, t0, SetupHold.MAX_TRIES))
        assertEquals("the report's 2715 tries are long past the cap", SetupHold.Next.TRIES_SPENT, SetupHold.next(false, false, 0L, 0L, t0, 2715))
        // ~10 min at most: 15 asks a second apart, then every 2 s
        val secs = 15 + (SetupHold.MAX_TRIES - 15) * 2
        assertTrue("$secs s", secs in 9 * 60..10 * 60)
    }

    @Test fun gameLifeTellsItsStartEndAndScreenGone() {
        DiagLog.useDir(Files.createTempDirectory("diag").toFile())
        val heard = ArrayList<String>()
        off += GameLife.onLife { heard += GameLife.lastEvent }
        GameLife.started(t0)
        GameLife.ended(137, t0 + 90_000)
        GameLife.ended(137, t0 + 91_000)                               // once
        GameLife.screenGone()
        assertEquals(listOf("started", "ended", "screen gone"), heard)
        off.removeAt(0)()
        GameLife.started(t0 + 200_000)
        assertEquals("its removal ends it", 3, heard.size)
    }

    @Test fun theHostClearsTheWaitWhenTheGameGoes() {
        val host = File(src, "CompanionHost.kt").readText()
        assertTrue("the host hears the game's life, and lets go at its end",
            host.contains("ends.add(GameLife.onLife(weakly(this) { h -> h.ui.post { if (!h.ends.ended) h.setupGameGone("))
        val ask = host.substringAfter("private fun setupAskHold() {").substringBefore("\n    }\n")
        assertTrue("each ask checks the game first", ask.contains("SetupHold.next(") && ask.indexOf("SetupHold.next(") < ask.indexOf("guestTap("))
        assertTrue(ask.contains("SetupHold.Next.GAME_GONE -> { setupGameGone("))
        val gone = host.substringAfter("private fun setupGameGone(why: String) {").substringBefore("\n    }\n")
        for (w in listOf("setupWaitId++", "setupWaiting = null", "setupPad = false", "setupView.padOn = false", "setupLoadingDone()"))
            assertTrue("setupGameGone: $w", gone.contains(w))
        assertTrue("no release tap to a closed game", !gone.contains("guestTap("))
        assertTrue("the asks begin with their time", host.contains("setupAskSince = System.currentTimeMillis()"))
        val screen = File(fork, "DsForeverScreen.kt").readText().substringAfter("fun detachGame() {").substringBefore("\n    }\n")
        assertTrue("the game screen's end tells it (never a configuration relaunch)", screen.contains("if (!relaunching) runCatching { com.jrees.wowcompanion.GameLife.screenGone() }"))
    }

    @Test fun theIndoorMapsRowSaysItPlaysFineWithoutThem() {
        val base = SetupFlow.Inputs(path = "/x", folderFound = true, loginSaved = true, art = SetupFlow.Art.READY, addonsInstalled = true)
        val row = SetupFlow.checks(base.copy(indoor = "Building 1155/1401")).first { it.label.startsWith("Indoor") }
        assertEquals("Indoor maps (optional, plays fine without it): Building 1155/1401", row.label)
        assertEquals("still grey (optional): it never holds Play", SetupFlow.Mark.OPTIONAL, row.mark)
        assertEquals("Indoor maps (optional, plays fine without it)", SetupFlow.terse(listOf(row)).single().label)
        val i18n = listOf(File("../companion/app/src/main/assets/companion/i18n"), File("companion/app/src/main/assets/companion/i18n")).first { it.isDirectory }
        try {
            for (l in listOf("es", "fr")) {
                Tr.load(l, File(i18n, "$l.json").readText())
                for (w in listOf(SetupFlow.INDOOR_ROW, row.label, SetupFlow.INDOOR_ROW + ": Updated for the new game build: 1,600 kept, 253 to rebuild"))
                    assertTrue("$l: $w", Tr.t(w, l) != w)
            }
            assertEquals("Mapas interiores (opcional, juegas sin ellos)", Tr.t(SetupFlow.INDOOR_ROW, "es"))
            assertEquals("Cartes d'intérieur (facultatif, on joue sans)", Tr.t(SetupFlow.INDOOR_ROW, "fr"))
        } finally { Tr.load("es", "{}"); Tr.load("fr", "{}") }
    }
}
