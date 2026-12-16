package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 710: the player signed in through Blizzard's page and the game still refused with BLZ51914400; the start screen stayed on
 * "Waiting for the game" (nativeRow's browser-mode row was null, the offer and the advice are only for the saved login). Now the start
 * screen says Battle.net turned the sign-in away and to try again later; never the Windows ID switch. The report notes a buffered log.
 */
class PageRefusal710Test {

    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }
    private fun read(name: String) = File(src, name).readText().replace("\r\n", "\n")

    @After fun forget() = BrowserLogin.forgetLaunchForTest()

    @Test fun a14400UnderBlizzardsPageSaysTryAgainLater() {
        for (raw in listOf("Status has no name. (14400)", "BLZ51914400")) {
            val r = HomeLogin.reason(raw)
            assertTrue(raw, BrowserLogin.pageRefusal(failed = true, reason = r, browserOn = true, restarting = false))
            assertEquals(raw, BrowserLogin.SERVER_HINT, BrowserLogin.startHint(true, r, false, browserOn = true, restarting = false,
                saved = true, gameUp = true, launched = true, chosen = true))
            // the saved login keeps its offer (the button), not this line
            assertFalse(raw, BrowserLogin.pageRefusal(true, r, browserOn = false, restarting = false))
            assertTrue(raw, BrowserLogin.offer(true, r, browserOn = false, restarting = false))
        }
        assertFalse(BrowserLogin.pageRefusal(false, "(14400)", browserOn = true, restarting = false))
        assertFalse(BrowserLogin.pageRefusal(true, "(14400)", browserOn = true, restarting = true))
        assertFalse(BrowserLogin.pageRefusal(true, "(309)", browserOn = true, restarting = false))
        assertEquals("Battle.net turned the sign-in away (BLZ51914400)", BrowserLogin.PAGE_14400_LINE)
        // no Windows ID advice anywhere in the words (the user: not recommended for 14400)
        assertFalse("windows" in (BrowserLogin.PAGE_14400_LINE + BrowserLogin.SERVER_HINT).lowercase())
    }

    @Test fun otherRefusalsUnderBlizzardsPageShowTheReason() {
        assertEquals("Sign-in failed: (14500)", BrowserLogin.pageFailedLine(true, "(14500)", restarting = false))
        assertNull(BrowserLogin.pageFailedLine(false, "(14500)", restarting = false))
        assertNull(BrowserLogin.pageFailedLine(true, "(14500)", restarting = true))
        assertNull(BrowserLogin.pageFailedLine(true, " ", restarting = false))
        assertNull(BrowserLogin.pageFailedLine(true, null, restarting = false))
    }

    @Test fun theRowIsWiredBeforeThePastLoginRow() {
        val row = read("CompanionHost.kt").substringAfter("private fun nativeRow(").substringBefore("private var loginRevealed")
        val page = row.indexOf("BrowserLogin.pageRefusal(s.phase == HomeLogin.Phase.FAILED, s.reason, Settings.browserLogin || NativeLogin.browserMode,")
        assertTrue(row, page > row.indexOf("BrowserLogin.serverRefusal(") && page < row.indexOf("NativeLogin.pastLogin -> null"))
        assertTrue("StartView.Login.NONE to BrowserLogin.PAGE_14400_LINE" in row)
        // review: the other refusals' row is asked before NativeLogin.pastLogin too (like the BLZ51914400 row)
        val failedRow = row.indexOf("NativeLogin.browserMode && pageFailedRow(s) != null -> StartView.Login.NONE to pageFailedRow(s)!!")
        assertTrue(row, failedRow > page && failedRow < row.indexOf("NativeLogin.pastLogin -> null"))
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { File(it) }.first { it.isDirectory }
        for (l in listOf("es", "fr")) {
            val plain = org.json.JSONObject(File(dir, "$l.json").readText()).getJSONObject("plain")
            assertTrue(l, plain.has(BrowserLogin.PAGE_14400_LINE) && plain.getString(BrowserLogin.PAGE_14400_LINE) != BrowserLogin.PAGE_14400_LINE)
        }
    }

    @Test fun theReportNotesABufferedLog() {
        val note = StartupDiag.BUFFERED_LOG_NOTE
        assertTrue("the log is buffered" in note)
        assertEquals(note, StartupDiag.bufferedLogNote(60_000L, SetupFlow.SignIn.NONE, 0L))
        assertEquals(note, StartupDiag.bufferedLogNote(300_000L, SetupFlow.SignIn.NONE, 0L))
        assertNull("under a minute", StartupDiag.bufferedLogNote(59_999L, SetupFlow.SignIn.NONE, 0L))
        assertNull("game not up", StartupDiag.bufferedLogNote(0L, SetupFlow.SignIn.NONE, 0L))
        assertNull("a result came", StartupDiag.bufferedLogNote(120_000L, SetupFlow.SignIn.FAILED, 0L))
        assertNull("the log was read", StartupDiag.bufferedLogNote(120_000L, SetupFlow.SignIn.NONE, 4096L))
        // review: never once the game is past its login (in the world, or NativeLogin.pastLogin): the sign-in plainly went through
        assertNull("past login", StartupDiag.bufferedLogNote(300_000L, SetupFlow.SignIn.NONE, 0L, pastLogin = true))
        assertEquals(note, StartupDiag.bufferedLogNote(300_000L, SetupFlow.SignIn.NONE, 0L, pastLogin = false))
        val diag = read("StartupDiag.kt")
        assertTrue("HomeLoginWatch.readThisRun" in diag && "GameLife.startedAtMs" in diag)
        assertTrue("GameLife.worldNow || NativeLogin.pastLogin" in diag)
        val watch = read("HomeLoginWatch.kt")
        assertTrue("readThisRun += bytes.size" in watch && "readThisRun = 0L" in watch)
    }
}
