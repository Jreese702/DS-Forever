package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EDIT HOME'S EMPTY BOX (the user, 2026-11-30: "Even when everything is moved up to the top screen in the combat tab of edit mode I still
 * want a blank box so that its clear that I can use the pencil with it to change the things in that part of the screen"): when the band
 * (the controller bar) is on the top screen, Edit Home keeps its rest room on the page empty ([HomeLayoutSolver.Result.emptyBand]) and
 * lays the rest under it; the fight pencil stands inside it ([BandEdit.inEmpty]). Never in play ([HomeLayoutSolver.State.keepBand] off).
 * Each tab as HomeView lays it in Edit Home: Out of combat no fight preview, In combat the takeover's, Party mode the Party-mode fight's.
 * Pure.
 */
class EditEmptyBandTest {
    private val S = HomeLayoutSolver

    /** the state HomeView hands the solver for [tab] in Edit Home (live: [keep]) - HomeView.solveState / places */
    private fun stateFor(tab: HomeTab, keep: Boolean = true, party: Boolean = false): HomeLayoutSolver.State = when (tab) {
        HomeTab.OUT -> HomeLayoutSolver.State(keepBand = keep)
        HomeTab.COMBAT -> HomeLayoutSolver.State(takeover = true, keepBand = keep)
        HomeTab.PARTY -> HomeLayoutSolver.State(partyOn = true, partyFight = true, keepBand = keep,
            party = if (party) HomeLayoutSolver.Party(PartyLayout.Mode.FIGHT_TOP, 4, false) else null)
    }

    private fun rec(fight: HomeLayout.FightBand, cast: HomeLayout.FightCast = HomeLayout.FightCast.TOP, rest: HomeRest = HomeRest.DIAMONDS) =
        HomeLayout(rest = rest, cast = HomeLayout.CastDock.UNDER_CHAT)
            .onTab(HomeTab.COMBAT) { it.copy(fight = fight, fightCast = cast) }
            .onTab(HomeTab.PARTY) { it.copy(fight = fight, fightCast = cast) }

    /** the box: the band's rest box, nothing of the page on it, every column under it */
    private fun assertKept(tag: String, l: HomeLayout, r: HomeLayoutSolver.Result) {
        val e = r.emptyBand
        assertNotNull("$tag: the empty box", e); e!!
        assertEquals("$tag: the band's rest top", 8f, e.t, 0.01f)
        assertEquals("$tag: the band's rest foot", S.restBottom(l), e.b, 0.01f)
        assertEquals("$tag: the frame's width", 0f, e.l, 0.01f); assertEquals(1240f, e.r, 0.01f)
        assertTrue("$tag: the band itself still away above the page", r.away && r.boxes.getValue(HomePart.BARS).b < 0f)
        for ((p, b) in r.boxes) {
            if (p == HomePart.BARS || p == HomePart.AURAS) continue
            if ((p == HomePart.STRIP || p == HomePart.CAST2) && r.castHidden) continue
            assertFalse("$tag: $p $b on the empty box $e", b.overlaps(e))
        }
        assertEquals("$tag: the page's top under the box", e.b, r.barsBottom, 0.01f)
    }

    @Test fun allMovedTheInCombatTabKeepsTheEmptyBox() {
        // ALL MOVED: Combat bars Top screen with Cast bar Top screen - nothing of the band on the bottom screen
        for (rest in HomeRest.values()) {
            val l = rec(HomeLayout.FightBand.TOP, rest = rest)
            val page = l.forTab(HomeTab.COMBAT)
            val r = S.places(page, stateFor(HomeTab.COMBAT))
            assertKept("In combat, all moved, $rest", page, r)
            assertFalse("no fight strip", r.fightStrip)
            val chat = r.boxes.getValue(HomePart.CHAT); val map = r.boxes.getValue(HomePart.MAP)
            assertEquals("$rest: the columns a gap under the box", S.restBottom(page) + 8f, minOf(chat.t, map.t), 0.01f)
            assertTrue("$rest: the page is valid", HomeLayoutRules.problems(page, stateFor(HomeTab.COMBAT), r).isEmpty())
        }
    }

    @Test fun someMovedTheBoxWithTheFightStripUnderIt() {
        // SOME MOVED: Combat bars Top screen, Cast bar Bottom screen - the band's buttons on the top screen, its cast line on the
        // fight strip: the box at the top, the strip a gap under it, the columns under the strip
        val l = rec(HomeLayout.FightBand.TOP, cast = HomeLayout.FightCast.BOTTOM)
        val page = l.forTab(HomeTab.COMBAT)
        val r = S.places(page, stateFor(HomeTab.COMBAT))
        assertKept("In combat, some moved", page, r)
        assertTrue(r.fightStrip)
        val e = r.emptyBand!!
        val strip = r.boxes.getValue(HomePart.FIGHT_CAST)
        assertEquals("the strip a gap under the box", e.b + 8f, strip.t, 0.01f)
        assertEquals(S.FIGHT_STRIP_H, strip.h, 0.01f)
        assertEquals("the chat a gap under the strip", strip.b + 8f, r.boxes.getValue(HomePart.CHAT).t, 0.01f)
        assertTrue(HomeLayoutRules.problems(page, stateFor(HomeTab.COMBAT), r).isEmpty())
    }

    @Test fun noneMovedNoBox() {
        // NONE MOVED: Grow / Same size - the band on the bottom screen on every tab: no box, the page as before
        for (fight in listOf(HomeLayout.FightBand.GROW, HomeLayout.FightBand.SAME)) for (tab in HomeTab.values()) {
            val page = rec(fight).forTab(tab)
            val r = S.places(page, stateFor(tab))
            assertNull("$fight, $tab: no box", r.emptyBand)
            assertEquals("$fight, $tab: the page Edit Home laid before", S.places(page, stateFor(tab, keep = false)), r)
        }
    }

    @Test fun perTabOutOfCombatNeverPartyModeWithTopScreen() {
        val l = rec(HomeLayout.FightBand.TOP)
        // Out of combat: no fight preview - the band on the page, no box
        assertNull("Out of combat", S.places(l.forTab(HomeTab.OUT), stateFor(HomeTab.OUT)).emptyBand)
        // In combat: the box (above)
        assertNotNull("In combat", S.places(l.forTab(HomeTab.COMBAT), stateFor(HomeTab.COMBAT)).emptyBand)
        // Party mode with Combat bars Top screen: its fight preview lays the band away - the box too, with and without a party list
        for (party in listOf(false, true)) {
            val page = l.forTab(HomeTab.PARTY)
            val r = S.places(page, stateFor(HomeTab.PARTY, party = party))
            assertKept("Party mode (party list $party)", page, r)
            assertTrue("Party mode (party list $party): valid", HomeLayoutRules.problems(page, stateFor(HomeTab.PARTY, party = party), r).isEmpty())
        }
    }

    @Test fun neverInPlay() {
        // play (Edit Home closed or parked: keepBand off): the Top fight lays the band away and the columns grow up into its room
        val page = rec(HomeLayout.FightBand.TOP).forTab(HomeTab.COMBAT)
        val r = S.places(page, stateFor(HomeTab.COMBAT, keep = false))
        assertTrue(r.away)
        assertNull("no box in play", r.emptyBand)
        assertEquals("the columns from the top gap", 8f, r.boxes.getValue(HomePart.CHAT).t, 0.01f)
    }

    @Test fun everyPageKeepsTheBoxClear() {
        // every page the editor can make with Combat bars Top screen (both Cast bar picks), In combat's state: the box clear of the page
        var n = 0
        for (l0 in HomeLayoutRules.all()) {
            if (l0.fight != HomeLayout.FightBand.TOP) continue
            for (cast in HomeLayout.FightCast.values()) {
                val l = l0.copy(fightCast = cast)
                val r = S.places(l, stateFor(HomeTab.COMBAT))
                assertKept("$l", l, r)
                n++
            }
        }
        assertTrue("pages checked: $n", n > 1000)
    }

    @Test fun theFightPencilStandsInTheBox() {
        for (rest in HomeRest.values()) {
            val page = rec(HomeLayout.FightBand.TOP, rest = rest).forTab(HomeTab.COMBAT)
            val e = S.places(page, stateFor(HomeTab.COMBAT)).emptyBand!!
            val p = BandEdit.inEmpty(e)
            assertTrue("$rest: $p inside $e", p.l >= e.l && p.r <= e.r && p.t >= e.t && p.b <= e.b)
            assertEquals("$rest: full size", BandEdit.PEN_FIGHT, p.w, 0.01f)
            assertEquals("$rest: centred on the box's height", (e.t + e.b) / 2f, (p.t + p.b) / 2f, 0.01f)
            assertTrue("$rest: at its right end", p.r > e.r - 2f * BandEdit.EMPTY_IN)
            // BandEdit.place with the box: the fight pencil there (the band above the page, the preview on)
            val band = HomeLayoutSolver.Box(0f, 8f - (S.restBottom(page) + S.AWAY_PAST), 1240f, -S.AWAY_PAST)
            val slots = (0 until 8).map { i -> HomeLayoutSolver.Box(100f + i * 120f, band.t + 20f, 180f + i * 120f, band.t + 100f) }
            val pieces = BandEdit.place(band, slots, null, rest == HomeRest.DIAMONDS, false, preview = true, away = true, empty = e)
            assertEquals(p, pieces.fightPen)
            assertNull(pieces.look)
        }
    }
}
