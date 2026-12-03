package com.jrees.wowcompanion.fork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE DUO'S SINGLE SCREEN WARNING (the user's ruling, 2026-12-03: "Keep the launcher, warn"): the Retroid Pocket Duo only, into single
 * screen mode only, once per game run; the toggle shows it on the top window's hint plate and notes it in mem.txt.
 */
class DuoSingleWarnTest {
    private val GAME = 1_765_000_000L

    private fun show(duo: Boolean = true, offered: Boolean = true, on: Boolean = true, gameOn: Boolean = true, game: Long = GAME, warnedFor: Long = 0L) =
        DuoSingleWarn.show(duo, offered, on, gameOn, game, warnedFor)

    @Test fun theDuoIntoSingleScreenModeIsWarned() = assertTrue(show())

    @Test fun notOnTheThorNorAOneScreenDevice() {
        assertFalse("the Thor (not the Duo by name)", show(duo = false))
        assertFalse("a one-screen device: the mode is automatic, the button hidden", show(offered = false))
    }

    @Test fun intoSingleOnlyAndOnlyInAGame() {
        assertFalse("back to two screens: nothing", show(on = false))
        assertFalse("no game up", show(gameOn = false))
        assertFalse("no game run stamp", show(game = 0L))
    }

    @Test fun oncePerGameRun() {
        assertFalse("shown in this run already", show(warnedFor = GAME))
        assertTrue("a new game run warns again", show(game = GAME + 600, warnedFor = GAME))
    }

    @Test fun theWordsAreTerseAndPlain() {
        assertEquals("Bottom screen is Android's now. Apps opened there can get the game closed in cities.", DuoSingleWarn.TEXT)
        assertTrue(DuoSingleWarn.TEXT.length <= 90)
        assertTrue("longer than a one-word hint", DuoSingleWarn.MS >= 4_000L)
    }

    @Test fun theDuoIsKnownByName() {
        assertTrue(com.jrees.wowcompanion.GameVideoMemory.isDuo("Retroid Retroid Pocket Duo"))
        assertFalse(com.jrees.wowcompanion.GameVideoMemory.isDuo("AYN AYN Thor"))
    }

    /** the wiring: the switch asks after the mode is set (into single, the game's run), the plate shows it, mem.txt notes it */
    @Test fun theSwitchShowsItOnTheTopWindow() {
        val f = source("DsForeverScreen.kt")
        val sw = f.substringAfter("internal fun toggleSingle(").substringBefore("/** one of our activities is up")
        val post = sw.substringAfter("main.post {")
        assertTrue("asked after the switch is done", post.indexOf("duoWarn(on)") > post.indexOf("update()"))
        assertTrue("after the fight refusal", post.indexOf("duoWarn(on)") > post.indexOf("if (SingleScreen.fightNow()) {"))
        val warn = f.substringAfter("private fun duoWarn(on: Boolean) {").substringBefore("\n    }\n")
        assertTrue(warn.contains("DuoSingleWarn.show(duoDevice, SingleScreen.offered, on, gameOn, game, duoWarnedFor)"))
        assertTrue(warn.contains("LauncherHooks.gameStartSec"))
        assertTrue("on the top window's hint plate", warn.contains("w.hint(DuoSingleWarn.TEXT, DuoSingleWarn.MS)"))
        assertTrue("a mem.txt line", warn.contains("com.jrees.wowcompanion.MemWatch.note("))
        assertTrue("counted once only when shown", warn.indexOf("duoWarnedFor = game") > warn.indexOf("w.alive"))
        assertTrue("the Duo by name", f.contains("GameVideoMemory.isDuo(\"\${android.os.Build.MANUFACTURER} \${android.os.Build.MODEL}\")"))
        assertFalse("no overlay of its own (the top window's plate)", warn.contains("TYPE_APPLICATION_OVERLAY"))
    }

    /** DSF translates menus: the hint plate is Tr'd, so the words have es / fr entries as the Swap screens refusal does */
    @Test fun translatedAsTheSwapRefusalIs() {
        for (lang in listOf("es", "fr")) {
            val t = companion("assets/companion/i18n/$lang.json")
            assertTrue(lang, t.contains("\"${DuoSingleWarn.TEXT}\": \""))
            assertTrue(lang, t.contains("\"Turn Swap screens Off first\": \""))
        }
    }

    private fun source(name: String): String =
        listOf("src/main/java/com/jrees/wowcompanion/fork/$name", "dsforever/src/main/java/com/jrees/wowcompanion/fork/$name")
            .map { java.io.File(it) }.first { it.canRead() }.readText()

    private fun companion(rel: String): String =
        listOf("../companion/app/src/main/$rel", "companion/app/src/main/$rel")
            .map { java.io.File(it) }.first { it.canRead() }.readText(Charsets.UTF_8)
}
