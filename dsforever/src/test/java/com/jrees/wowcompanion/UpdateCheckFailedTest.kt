package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A FAILED GAME-UPDATE CHECK IS NEVER "UP TO DATE" (Tarnn's fork d1bbfb04, 2026-12-01): a game a build behind finds "No realms
 * available", so the start screen says Update check failed, with Try again and Play anyway, and the checks show the row red.
 */
class UpdateCheckFailedTest {
    private val ready = SetupFlow.Inputs(path = "/storage/emulated/0/Wow", folderFound = true, art = SetupFlow.Art.READY, loginSaved = true)

    @Test fun theCheckFailedIsSaidWithTryAgainAndPlayAnyway() {
        val s = SetupFlow.screen(ready.copy(updateCheckFailed = true))
        assertEquals("checkfail", s.prompt?.id)
        assertEquals(SetupFlow.UPDATE_CHECK_FAILED, s.prompt?.title)
        assertEquals(listOf("Try again" to SetupFlow.Action.CHECK_UPDATE_AGAIN, "Play anyway" to SetupFlow.Action.PLAY),
            s.prompt!!.buttons.map { it.label to it.action })
        assertTrue("Play anyway plays", s.prompt!!.buttons.all { it.enabled })
        assertTrue("Play itself stays", s.play!!.enabled)
    }

    @Test fun theStatesOfTheCheck() {
        // checked and up to date: no prompt, a green row
        val ok = ready.copy(client = "1.60.1.70700 (up to date)")
        assertNull(SetupFlow.screen(ok).prompt)
        assertEquals(SetupFlow.Mark.OK, SetupFlow.checks(ok).first { it.label.startsWith("Client build") }.mark)
        // out of date: the update's own prompt wins
        val old = ok.copy(gameOutdated = "1.60.1.70800", updateCheckFailed = false)
        assertEquals("client", SetupFlow.screen(old).prompt?.id)
        // still checking (nothing known): no prompt, no row
        assertNull(SetupFlow.screen(ready).prompt)
        assertTrue(SetupFlow.checks(ready).none { it.label.startsWith("Client build") })
        // the check failed: its prompt and a red row
        val failed = ready.copy(updateCheckFailed = true)
        assertEquals(SetupFlow.Mark.BAD, SetupFlow.checks(failed).first { it.label == "Client build: update check failed" }.mark)
    }

    @Test fun aRunningStepHoldsTryAgain() {
        val s = SetupFlow.screen(ready.copy(updateCheckFailed = true, busy = "Launching"))
        assertEquals(false, s.prompt!!.buttons.first { it.action == SetupFlow.Action.CHECK_UPDATE_AGAIN }.enabled)
    }
}
