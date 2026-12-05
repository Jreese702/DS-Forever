package com.jrees.wowcompanion

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Upstream WoW Forever a2114e6 (ported 2026-12-05): past 2^32 ms of device uptime (about 49.7 days) Wine's tick count wraps and the
 * game's login screen never fades in. The start screen's line says to restart from 48 days on; a line, never a pop-up.
 */
class UptimeLineTest {
    private val day = 86_400_000L
    private val ready = SetupFlow.Inputs(path = "/g", folderFound = true, art = SetupFlow.Art.READY, loginSaved = true)

    @Test fun noWarningBeforeTheLimit() {
        assertNull(SetupFlow.longUptimeDays(0))
        assertNull(SetupFlow.longUptimeDays(48 * day - 1))
        assertTrue("ahead of the 2^32 ms wrap", SetupFlow.UPTIME_WARN_MS < (1L shl 32))
    }

    @Test fun wholeDaysFromTheLimitOn() {
        assertEquals(48L, SetupFlow.longUptimeDays(48 * day))
        assertEquals(58L, SetupFlow.longUptimeDays(58 * day + 19 * 3_600_000L))
    }

    @Test fun aLineOnTheStartScreenNotAPopUp() {
        val s = SetupFlow.screen(ready.copy(uptimeDays = 52))
        assertEquals("On for 52 days: restart the device before playing", s.line)
        assertNull("no pop-up", s.prompt)
        assertTrue("Play stays", s.play!!.enabled)
        assertFalse("one line", s.line.contains('\n'))
        assertEquals("", SetupFlow.screen(ready).line)
    }

    @Test fun itYieldsToThePopUpsAndTheStepsLinesAndBeatsThe8GbTip() {
        assertEquals("a pop-up up: its own words only", "", SetupFlow.screen(ready.copy(uptimeDays = 50, polestarAsk = true)).line)
        assertEquals("Checking the game art", SetupFlow.screen(ready.copy(uptimeDays = 50, art = SetupFlow.Art.IDLE)).line)
        assertEquals(SetupFlow.uptimeLine(50), SetupFlow.screen(ready.copy(uptimeDays = 50, light8Tip = true)).line)
        assertEquals(SetupFlow.PLAY_TIP_8GB, SetupFlow.screen(ready.copy(light8Tip = true)).line)
    }

    @Test fun translatedAndWiredToTheDevicesUptime() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { File(it) }.first { it.isDirectory }
        for (l in listOf("es", "fr")) {
            val b = File(dir, "$l.json").readBytes()
            assertEquals("$l.json stays CRLF", b.count { it == '\n'.code.toByte() }, Regex("\r\n").findAll(String(b, Charsets.UTF_8)).count())
            Tr.load(l, String(b, Charsets.UTF_8))
        }
        assertEquals("Encendido hace 52 días: reinicia el dispositivo antes de jugar", Tr.t(SetupFlow.uptimeLine(52), "es"))
        assertEquals("Allumé depuis 52 jours : redémarrez l'appareil avant de jouer", Tr.t(SetupFlow.uptimeLine(52), "fr"))
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        assertTrue(File(src, "SetupBridge.kt").readText().contains("uptimeDays = runCatching { SetupFlow.longUptimeDays(android.os.SystemClock.elapsedRealtime()) }.getOrNull()"))
    }
}
