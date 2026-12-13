package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BLIZZARD'S UPDATED AGREEMENT AT SIGN-IN (issue 696 and a Reddit report, 2026-12-13: "It asks me to accept Eula on every launch and it
 * opens a page that stays blank"; the player confirmed accepting it in the Battle.net app fixed it): the sign-in answer's
 * legalRequired="true" is read as [HomeLogin.Event.Legal], held in [HomeLogin.State.legal] until the world or a new client run.
 */
class LegalAgreementTest {
    private fun line(auth: Boolean, legal: Boolean) = "12/13 01:02:03.456  [N][Connection] Battle.net logon form submission response " +
        "received result=\"ERROR_OK (0)\" authenticatorRequired=\"$auth\" legalRequired=\"$legal\""

    @Test fun theAnswerAskingForTheAgreementIsRead() {
        assertEquals(HomeLogin.Event.Legal, HomeLogin.parse(line(auth = false, legal = true)))
        assertNull("no agreement, no authenticator: nothing", HomeLogin.parse(line(auth = false, legal = false)))
        assertEquals("the authenticator first, as before", HomeLogin.Event.Authenticator, HomeLogin.parse(line(auth = true, legal = true)))
        assertEquals("Connection.log's line too", listOf(HomeLogin.Event.Legal),
            HomeLogin.connectionEvents("Battle.net logon form submission response received result=\"ERROR_OK (0)\" authenticatorRequired=\"false\" legalRequired=\"true\""))
        assertTrue(HomeLogin.trail(line(false, true))!!.contains("a legal agreement is asked"))
    }

    @Test fun theStateHoldsItUntilTheWorldOrANewRun() {
        val s = HomeLogin.State()
        assertFalse(s.legal)
        assertTrue("a change", s.note(HomeLogin.Event.Legal))
        assertTrue(s.legal)
        s.note(HomeLogin.Event.Screen(HomeLogin.LOGIN_SCREEN))
        assertTrue("back on the login screen: still asked", s.legal)
        s.note(HomeLogin.Event.World)
        assertFalse("in the world: accepted", s.legal)
        s.note(HomeLogin.Event.Legal)
        s.reset()
        assertFalse("a new client run starts without it", s.legal)
        assertTrue(HomeLogin.LEGAL_HINT.contains("Battle.net app"))
    }
}
