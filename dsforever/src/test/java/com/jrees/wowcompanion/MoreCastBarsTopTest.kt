package com.jrees.wowcompanion

import com.jrees.wowcompanion.HomeLayout.XDock as X
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MORE BARS (issue 653), resumed: bars 2 and 3 can be placed at the TOP and dragged in Edit Home the same way bar 1 can - a column's
 * top or foot, across at the top or the foot - per tab, the In combat tab still following Out of combat for everything else.
 */
class MoreCastBarsTopTest {
    private val S = HomeLayoutSolver

    private fun page(dock: HomeLayout.CastDock = HomeLayout.CastDock.UNDER_CHAT, x2: HomeLayout.XDock = X.ABOVE_CHAT,
                     x3: HomeLayout.XDock = X.OFF, n: Int = 2) = HomeLayout(cast = dock).copy(moreBars = n, cast2 = x2, cast3 = x3)

    // ---------------------------------------------------------------- the places

    @Test fun theTopPlacesAreBarOnesEdges() {
        assertEquals(listOf(X.ABOVE_CHAT, X.ABOVE_MAP, X.ACROSS_TOP), X.values().filter { it.top })
        assertEquals(X.ABOVE_CHAT, X.UNDER_CHAT.withTop(true)); assertEquals(X.UNDER_MAP, X.ABOVE_MAP.withTop(false))
        assertEquals(X.ACROSS_TOP, X.ACROSS.withTop(true)); assertEquals(X.ACROSS, X.ACROSS_TOP.withTop(false))
        assertEquals("With bar 1 has no edge", X.WITH, X.WITH.withTop(true))
        assertEquals(X.ABOVE_MAP, X.ABOVE_CHAT.withColumn(HomeModule.MAP))
        assertEquals(X.ABOVE_CHAT, X.ACROSS_TOP.withColumn(HomeModule.CHAT))
        assertEquals(X.UNDER_MAP, X.WITH.withColumn(HomeModule.MAP))
        assertEquals(HomeModule.CHAT, X.ABOVE_CHAT.column); assertNull(X.ACROSS_TOP.column)
        assertTrue(X.ACROSS_TOP.hasEdge && X.UNDER_MAP.hasEdge); assertFalse(X.WITH.hasEdge || X.OFF.hasEdge)
    }

    @Test fun aTopPlaceRoundTripsAndAnOlderWordStaysOff() {
        val l = HomeLayout().withMoreBars(2).onTab(HomeTab.COMBAT) { it.withXdock(2, X.ABOVE_MAP).withXdock(3, X.ACROSS_TOP) }
            .onTab(HomeTab.OUT) { it.withXdock(2, X.ABOVE_CHAT) }
        assertNull("the In combat tab still follows", l.combat)
        assertEquals(X.ABOVE_MAP, l.own(HomeTab.COMBAT).places.cast2)
        assertEquals(X.ACROSS_TOP, l.own(HomeTab.COMBAT).places.cast3)
        assertEquals(X.ABOVE_CHAT, l.own(HomeTab.OUT).places.cast2)
        assertEquals(l, HomeLayoutJson.parse(HomeLayoutJson.json(l)))
        assertEquals(l, HomeLayoutJson.parse(HomeLayoutJson.json(l, full = true)))
        // a word this build does not know reads Off (the same rule an older build applies to these)
        val j = HomeLayoutJson.json(l).replace("\"ABOVE_CHAT\"", "\"SOMEWHERE_NEW\"")
        assertEquals(X.OFF, HomeLayoutJson.parse(j).own(HomeTab.OUT).places.cast2)
    }

    // ---------------------------------------------------------------- the solver

    @Test fun aboveTheChatTheColumnStartsUnderIt() {
        val l = page(HomeLayout.CastDock.UNDER_MAP)
        val base = S.places(l.noMoreBars(), HomeLayoutSolver.State())
        val r = S.places(l, HomeLayoutSolver.State())
        val x = r.boxes.getValue(HomePart.CASTX2)
        val chat = r.boxes.getValue(HomePart.CHAT); val chat0 = base.boxes.getValue(HomePart.CHAT)
        assertEquals("at the chat column's old top", chat0.t, x.t, 0.01f)
        assertEquals("the chat column's width", chat.l, x.l, 0.01f); assertEquals(chat.r, x.r, 0.01f)
        assertTrue("the chat starts under it", chat.t >= x.b + 7.99f)
        assertEquals("its foot stays", chat0.b, chat.b, 0.01f)
        assertEquals("the map is untouched", base.boxes.getValue(HomePart.MAP), r.boxes.getValue(HomePart.MAP))
        assertEquals("bar 1 is untouched", base.boxes.getValue(HomePart.STRIP), r.boxes.getValue(HomePart.STRIP))
        assertTrue(r.xUnlaid.isEmpty())
    }

    @Test fun underBarOneAtTheTopOfTheSameColumn() {
        val l = page(HomeLayout.CastDock.ABOVE_CHAT)
        val r = S.places(l, HomeLayoutSolver.State())
        val bar = r.boxes.getValue(HomePart.STRIP); val x = r.boxes.getValue(HomePart.CASTX2)
        assertTrue("bar 1 first, bar 2 under it", x.t >= bar.b + 7.99f)
        assertTrue(r.boxes.getValue(HomePart.CHAT).t >= x.b + 7.99f)
        // across at the top: both columns start under it, bar 1 at the top stays first
        val a = S.places(page(HomeLayout.CastDock.ACROSS_TOP, X.ACROSS_TOP), HomeLayoutSolver.State())
        val ab = a.boxes.getValue(HomePart.STRIP); val ax = a.boxes.getValue(HomePart.CASTX2)
        assertTrue(ax.w > 1000f && ax.t >= ab.b + 7.99f)
        assertTrue(a.boxes.getValue(HomePart.CHAT).t >= ax.b + 7.99f && a.boxes.getValue(HomePart.MAP).t >= ax.b + 7.99f)
        // bars 2 and 3 both at the top of the map: 2 then 3
        val two = S.places(page(HomeLayout.CastDock.UNDER_CHAT, X.ABOVE_MAP, X.ABOVE_MAP), HomeLayoutSolver.State())
        val b2 = two.boxes[HomePart.CASTX2]; val b3 = two.boxes[HomePart.CASTX3]
        assertNotNull(b2)
        if (b3 != null) assertTrue(b3.t >= b2!!.b + 7.99f && two.boxes.getValue(HomePart.MAP).t >= b3.b + 7.99f)
        else assertTrue(3 in two.xUnlaid)
    }

    @Test fun theCardOnTheMapMovesDownWithIt() {
        val st = HomeLayoutSolver.State(card = true, cardH = 118.75f)
        val r = S.places(page(x2 = X.ABOVE_MAP), st)
        val x = r.boxes.getValue(HomePart.CASTX2); val q = r.boxes.getValue(HomePart.QUESTS); val m = r.boxes.getValue(HomePart.MAP)
        assertTrue("the map under the bar", m.t >= x.b + 7.99f)
        assertTrue("the card on the map, under its zone band", q.t > m.t && q.b <= m.b + 0.01f)
    }

    @Test fun theTopPlacesStayInAFightAndNeverBreakThePage() {
        // In fights = Top screen: the strip across the top, a top More bar under it with the columns
        val l = page(x2 = X.ACROSS_TOP, x3 = X.ABOVE_MAP).copy(fight = HomeLayout.FightBand.TOP)
        val s = HomeLayoutSolver.State(takeover = true)
        val r = S.places(l, s)
        r.boxes[HomePart.FIGHT_CAST]?.let { fs -> assertTrue(r.boxes.getValue(HomePart.CASTX2).t >= fs.b) }
        // bar 1 slid away (Hide in combat): the top More bars stay
        val hs = HomeLayoutSolver.State(takeover = true, castHidden = true)
        val hid = S.places(page(HomeLayout.CastDock.ABOVE_CHAT), hs)
        assertNotNull(hid.boxes[HomePart.CASTX2])
        val hid0 = S.places(page(HomeLayout.CastDock.ABOVE_CHAT).noMoreBars(), hs)
        assertEquals("the slid-away bar 1 leaves no room taken: bar 2 at the column's top", hid0.boxes.getValue(HomePart.CHAT).t,
            hid.boxes.getValue(HomePart.CASTX2).t, 0.01f)
    }

    // ---------------------------------------------------------------- Edit Home

    @Test fun thePadLadderAndSides() {
        val m = HomeEditModel(page(x2 = X.UNDER_CHAT), EditStop.CAST_X2)
        assertTrue(EditStop.CAST_X2.movable && EditStop.CAST_X3.movable)
        fun up(c: HomeLayout.XDock) = m.xLadder(c, true, HomeModule.CHAT)
        fun down(c: HomeLayout.XDock) = m.xLadder(c, false, HomeModule.CHAT)
        assertEquals(X.ABOVE_CHAT, up(X.UNDER_CHAT)); assertEquals(X.ACROSS_TOP, up(X.ABOVE_CHAT)); assertNull(up(X.ACROSS_TOP))
        assertEquals(X.ABOVE_CHAT, down(X.ACROSS_TOP)); assertEquals(X.UNDER_CHAT, down(X.ABOVE_CHAT)); assertEquals(X.ACROSS, down(X.UNDER_CHAT))
        assertEquals(X.WITH, down(X.ACROSS)); assertNull(down(X.WITH)); assertEquals(X.ACROSS, up(X.WITH))
        assertEquals(X.ABOVE_MAP, m.xLadder(X.ACROSS_TOP, false, HomeModule.MAP))
        // the page: Up from the chat's foot, then Right to the map's column at the same edge
        val upped = m.nextDock(EditStop.CAST_X2, m.page, -1, horizontal = false)!!
        assertEquals(X.ABOVE_CHAT, upped.cast2)
        val right = m.nextDock(EditStop.CAST_X2, upped, 1, horizontal = true)!!
        assertEquals(X.ABOVE_MAP, right.cast2)
        assertNull("bar 3 Off on this page: nothing to move", m.nextDock(EditStop.CAST_X3, m.page, -1, horizontal = false))
    }

    private val geo = object : HomeEditModel.Geo {
        override fun columns(l: HomeLayout) = HomeLayoutSolver.columns(l, 1240f, 8f)
        override fun valid(l: HomeLayout) = true
        override val w: Float get() = 1240f
    }

    @Test fun aFingerDragsItToTheTop() {
        val m = HomeEditModel(page(x2 = X.UNDER_CHAT), EditStop.CAST_X2)
        val box = HomeLayoutSolver.Box(8f, 800f, 612f, 880f)
        fun at(cx: Float, cy: Float, l: HomeLayout = m.page): HomeLayout.XDock? {
            val d = HomeEditModel.Drag(EditStop.CAST_X2, box.cx, (box.t + box.b) / 2f, box, HomeLayout.CastDock.ACROSS)
            d.x = cx; d.y = cy
            return m.dockUnder(d, l, geo)?.cast2
        }
        assertEquals("the chat's column, upper half: its top", X.ABOVE_CHAT, at(200f, 300f))
        assertEquals("the map's column, upper half", X.ABOVE_MAP, at(1100f, 300f))
        assertEquals("the middle, upper half: across at the top", X.ACROSS_TOP, at(620f, 300f))
        assertEquals("the middle, lower half: across", X.ACROSS, at(620f, 850f))
        assertEquals("the map's column, lower half", X.UNDER_MAP, at(1100f, 850f))
        // With bar 1 stays With bar 1 in the lower middle
        assertEquals(X.WITH, at(620f, 850f, m.page.withXdock(2, X.WITH)))
        // the drag lays it: start, move past the slop, let go
        m.dragStart(EditStop.CAST_X2, box.cx, 840f, box)
        assertEquals(EditStop.CAST_X2, m.lifted)
        m.dragMove(box.cx, 300f, 0L, geo)
        m.dragEnd(box.cx, 300f, 1L, geo)
        assertEquals(X.ABOVE_CHAT, m.draft.own(HomeTab.OUT).places.cast2)
        assertNull(m.lifted)
    }

    @Test fun theMenuHasTheEdgeRowAndKeepsIt() {
        val rec = HomeLayout().withMoreBars(1)
        val m = HomeEditModel(rec, EditStop.CAST_X2, HomeTab.COMBAT)
        val v = HomeWidgetMenus.Values(xl = true)
        // With bar 1: no edge to pick
        assertEquals(listOf(HomeEditModel.K_XPLACE, HomeEditModel.K_SLOTS), HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v, HomeTab.COMBAT).map { it.key })
        m.openMenu(EditStop.CAST_X2)
        var rows = HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v, HomeTab.COMBAT)
        m.menuTouch(0, HomeWidgetMenus.X_DOCKS.indexOf(X.UNDER_CHAT), rows)
        rows = HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v, HomeTab.COMBAT)
        assertEquals(listOf(HomeEditModel.K_XPLACE, HomeEditModel.K_XEDGE, HomeEditModel.K_SLOTS), rows.map { it.key })
        assertEquals("Chat", rows[1].label); assertEquals(1, rows[1].picked)
        // Above
        m.openMenu(EditStop.CAST_X2)
        m.menuTouch(1, 0, rows)
        assertEquals(X.ABOVE_CHAT, m.draft.own(HomeTab.COMBAT).places.cast2)
        rows = HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v, HomeTab.COMBAT)
        assertEquals("Place shows the column", HomeWidgetMenus.X_DOCKS.indexOf(X.UNDER_CHAT), rows[0].picked)
        assertEquals(0, rows[1].picked)
        // Map keeps the top; Across keeps it too
        m.openMenu(EditStop.CAST_X2)
        m.menuTouch(0, HomeWidgetMenus.X_DOCKS.indexOf(X.UNDER_MAP), rows)
        assertEquals(X.ABOVE_MAP, m.draft.own(HomeTab.COMBAT).places.cast2)
        m.openMenu(EditStop.CAST_X2)
        m.menuTouch(0, HomeWidgetMenus.X_DOCKS.indexOf(X.ACROSS), HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v, HomeTab.COMBAT))
        assertEquals(X.ACROSS_TOP, m.draft.own(HomeTab.COMBAT).places.cast2)
        // With bar 1 drops the edge (it lies with bar 1)
        m.openMenu(EditStop.CAST_X2)
        m.menuTouch(0, HomeWidgetMenus.X_DOCKS.indexOf(X.WITH), HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v, HomeTab.COMBAT))
        assertEquals(X.WITH, m.draft.own(HomeTab.COMBAT).places.cast2)
        // all on the In combat tab alone: it still follows Out of combat for the rest, Out of combat never moved
        assertNull(m.draft.combat)
        assertEquals(X.OFF, m.draft.own(HomeTab.OUT).places.cast2)
    }
}
