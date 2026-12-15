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

    // ---- issue 704: the ask is kept between client runs (the log says it late; a restart used to drop it)

    private class Memo(var at: Long = 0L) : HomeLogin.LegalMemo {
        override fun savedAt() = at
        override fun save(at: Long) { this.at = at }
        override fun clear() { at = 0L }
    }
    private val day = 24L * 60 * 60 * 1000

    @Test fun theAskSurvivesAClientRestart() {
        val memo = Memo()
        var now = 1_000_000L
        val run1 = HomeLogin.State(memo) { now }
        run1.client(up = true, preWorldRow = true, logSize = 0L)
        run1.note(HomeLogin.Event.Legal)
        assertEquals("saved with the time it was seen", 1_000_000L, memo.at)
        assertTrue(run1.legalAsked)
        // the client restarts: a new run, nothing in its (buffered) log yet - the line shows from its start
        now += 60_000L
        run1.reset()
        assertFalse("no client yet", run1.legalAsked)
        run1.client(up = true, preWorldRow = true, logSize = 0L)
        assertFalse("this run's own sign-in has not said it", run1.legal)
        assertTrue("the earlier run's ask shows at once", run1.legalAsked)
        // the companion itself restarted too: a new State reads the saved ask
        val app2 = HomeLogin.State(memo) { now }
        assertFalse(app2.legalAsked)
        app2.client(up = true, preWorldRow = true, logSize = 0L)
        assertTrue("read back from the memo", app2.legalAsked)
        app2.note(HomeLogin.Event.Screen(HomeLogin.LOGIN_SCREEN))
        assertTrue("on the login screen", app2.legalAsked)
    }

    @Test fun aRealmConnectionOrTheWorldClearsIt() {
        val memo = Memo(5_000L)
        val s = HomeLogin.State(memo) { 6_000L }
        s.client(up = true, preWorldRow = true, logSize = 0L)
        assertTrue(s.legalAsked)
        s.client(up = true, preWorldRow = true, logSize = 0L, realmUp = true)
        assertFalse("signed in: accepted", s.legalAsked)
        assertEquals("the saved ask is gone", 0L, memo.at)
        s.reset(); s.client(up = true, preWorldRow = true, logSize = 0L)
        assertFalse("the next run starts without it", s.legalAsked)

        // without root: the log's realm line (the watcher calls legalDone), and the world
        memo.at = 5_000L
        val t = HomeLogin.State(memo) { 6_000L }
        t.client(up = true, preWorldRow = true, logSize = 0L)
        assertTrue("a change for the viewer", t.legalDone())
        assertFalse(t.legalAsked); assertEquals(0L, memo.at)
        memo.at = 5_000L
        val w = HomeLogin.State(memo) { 6_000L }
        w.client(up = true, preWorldRow = true, logSize = 0L)
        w.note(HomeLogin.Event.World)
        assertFalse(w.legalAsked); assertEquals(0L, memo.at)
    }

    // ---- the review of 1670: the earlier run's ask never stands over THIS run's own answer

    private fun completed(result: String) = "12/14 01:02:03.456  [N][Connection] Battle.net logon completed result=\"$result\" numGameAccounts=\"1\""

    @Test fun thisRunsRefusalIsNotHiddenByTheSavedAsk() {
        val memo = Memo(5_000L)
        val s = HomeLogin.State(memo) { 6_000L }
        s.client(up = true, preWorldRow = true, logSize = 0L)
        assertTrue("from the run's start", s.legalAsked)
        s.note(HomeLogin.Event.Started)
        assertTrue("signing in: still shown", s.legalAsked)
        assertTrue("a change for the viewer", s.note(HomeLogin.Event.Failed("(309)")))
        assertFalse("the server's 309 shows instead", s.legalAsked)
        assertEquals("the failure is the row's", HomeLogin.Phase.FAILED, s.phase)
        s.note(HomeLogin.Event.Started)
        assertFalse("the game's next try this run: still not the agreement", s.legalAsked)
        assertEquals("only hidden: a refusal says nothing of the agreement", 5_000L, memo.at)
        s.reset(); s.client(up = true, preWorldRow = true, logSize = 0L)
        assertTrue("the next run shows it from its start again", s.legalAsked)
        // our own run's failure or no answer (State.fail) hides it too
        s.fail("no answer")
        assertFalse(s.legalAsked)
        // this run's OWN ask stays, refusal or not
        val t = HomeLogin.State(Memo()) { 6_000L }
        t.client(up = true, preWorldRow = true, logSize = 0L)
        t.note(HomeLogin.Event.Legal)
        t.note(HomeLogin.Event.Failed("Status has no name (14400)"))
        assertTrue("asked in this run", t.legalAsked)
    }

    @Test fun aSignInThatWentThroughClearsItBeforeTheRealmLine() {
        assertEquals(HomeLogin.Event.SignedIn, HomeLogin.parse(completed("ERROR_OK (0)")))
        assertNull("a failed logon is not through", HomeLogin.parse(completed("ERROR_DENIED (3)")))
        assertEquals("Connection.log's line too", listOf(HomeLogin.Event.SignedIn),
            HomeLogin.connectionEvents("Battle.net logon completed result=\"ERROR_OK (0)\" numGameAccounts=\"2\""))
        val memo = Memo(5_000L)
        val s = HomeLogin.State(memo) { 6_000L }
        s.client(up = true, preWorldRow = true, logSize = 0L)
        s.note(HomeLogin.Event.Started)
        assertTrue(s.legalAsked)
        assertTrue("a change for the viewer", s.note(HomeLogin.Event.SignedIn))
        assertFalse("through without asking: accepted, no realm line needed", s.legalAsked)
        assertEquals("the saved ask is gone", 0L, memo.at)
        s.reset(); s.client(up = true, preWorldRow = true, logSize = 0L)
        assertFalse("the next run starts without it", s.legalAsked)
        // this run asked: its sign-in line does not clear it (only the realm or the world)
        val m2 = Memo()
        val t = HomeLogin.State(m2) { 6_000L }
        t.client(up = true, preWorldRow = true, logSize = 0L)
        t.note(HomeLogin.Event.Legal)
        t.note(HomeLogin.Event.SignedIn)
        assertTrue(t.legalAsked); assertEquals(6_000L, m2.at)
    }

    @Test fun theSavedAskExpiresAfterAboutAWeek() {
        val memo = Memo(10 * day)
        var now = 10 * day + 6 * day
        val s = HomeLogin.State(memo) { now }
        s.client(up = true, preWorldRow = true, logSize = 0L)
        assertTrue("6 days on: still shown", s.legalAsked)
        now = 10 * day + HomeLogin.LEGAL_KEEP_MS
        assertFalse("7 days on: dropped", s.legalAsked)
        assertFalse("a clock that went back", HomeLogin.legalKept(10 * day, 9 * day))
        assertFalse("none saved", HomeLogin.legalKept(0L, 10 * day))
    }

    @Test fun theHintPutsTheBattleNetAppFirst() {
        assertEquals("Open the Battle.net app on a phone or PC, accept the agreement there, then restart the game", HomeLogin.LEGAL_HINT)
        val src = java.io.File(listOf("../companion/app/src/main/java/com/jrees/wowcompanion/CompanionHost.kt",
            "companion/app/src/main/java/com/jrees/wowcompanion/CompanionHost.kt").first { java.io.File(it).isFile }).readText()
        assertTrue("the line from the kept ask", "s.legalAsked -> StartView.Login.NONE to HomeLogin.LEGAL_LINE" in src)
        assertTrue("the hint from the kept ask", "s.legalAsked) { startView.hint = HomeLogin.LEGAL_HINT" in src)
        assertTrue("prefs keep it", "memo = HomeLoginStore.legalMemo(this)" in src)
        val watch = java.io.File(listOf("../companion/app/src/main/java/com/jrees/wowcompanion/HomeLoginWatch.kt",
            "companion/app/src/main/java/com/jrees/wowcompanion/HomeLoginWatch.kt").first { java.io.File(it).isFile }).readText()
        assertTrue("the log's realm line clears it (no root: no network count)", "if (HomeLogin.realmUp(line) && state.legalDone()) publish()" in watch)
        assertTrue("the watcher's State keeps it", "val state = HomeLogin.State(memo)" in watch)
        for (l in listOf("es", "fr")) {
            val json = java.io.File(listOf("../companion/app/src/main/assets/companion/i18n/$l.json",
                "companion/app/src/main/assets/companion/i18n/$l.json").first { java.io.File(it).isFile }).readText()
            assertTrue(l, "\"${HomeLogin.LEGAL_HINT}\":" in json)
        }
    }
}
