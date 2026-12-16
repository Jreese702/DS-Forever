package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MORE BARS (issue 653; the user, 2026-12-15: "I want to entertain that user request for multiple tap to cast bars. We would need a
 * setting to turn them on and then menus support for them."; the picks: up to 2 simple bars, the switch in Edit Home + Settings, Y
 * switches bars in the Controller room, single screen mode via the page tab). The app side of the fixed contract (cb24):
 *  - the castbar document's xl = 1 and x = [{b = 2, e = [...]}, {b = 3, e = [...]}] (bar 2 on cells 25-32, bar 3 on 33-39 then 8);
 *  - castcd / castev with GLOBAL slots 1-24; castbarack's b;
 *  - page-4 code 15: the global slot, then 20 clear / 21-28 move / 30 open the room on that bar / 31 the same with the chooser;
 *  - page-4 code 15 then ONE operand 25 / 26 / 27 = how many More bars are on (0 / 1 / 2); codes 7-10 stay the Collections room's.
 * With More bars None (or an add-on without xl) nothing about bar 1 changes: no record key, no laid part, the same places.
 */
class MoreCastBarsTest {
    private val S = HomeLayoutSolver
    private val PADTAB = CastStripModel.PADTAB

    private fun e(s: Int, id: Int, c: Int) = JSONObject().put("s", s).put("id", id).put("i", 136000 + id % 1000).put("c", c)
    private fun doc(xl: Boolean = true, x: JSONArray? = null): JSONObject {
        val bar1 = JSONArray().put(e(1, 403, 0)).put(e(2, 8042, 1))
        val o = JSONObject().put("type", "castbar").put("v", "cb24").put("n", 8).put("e", bar1)
        if (xl) o.put("xl", 1)
        x?.let { o.put("x", it) }
        return o
    }
    private fun extras() = JSONArray()
        .put(JSONObject().put("b", 2).put("e", JSONArray().put(e(1, 331, 25)).put(e(8, 324, 32)).put(e(3, 999, 7))))    // 7: not bar 2's cell
        .put(JSONObject().put("b", 3).put("e", JSONArray().put(e(1, 8017, 33)).put(e(8, 2484, 8))))

    // ---------------------------------------------------------------- the document

    @Test fun theDocumentReadsBarsTwoAndThreeOnTheirOwnCells() {
        val b = CastStripModel.parse(doc(x = extras()))!!
        assertTrue(b.xl)
        assertNull("the pick cell is retired (cb24 sends no pick)", b.pick)
        val b2 = CastStripModel.xbar(b, 2)!!
        assertEquals(25, b2.slots[0].cell); assertEquals(32, b2.slots[7].cell)
        assertNull("a cell outside bar 2's 25-32 is never tapped", b2.slots[2].cell)
        val b3 = CastStripModel.xbar(b, 3)!!
        assertEquals(33, b3.slots[0].cell)
        assertEquals("bar 3's slot 8 is the old pick cell", 8, b3.slots[7].cell)
        assertEquals(CastStripModel.ROW to 25, CastStripModel.tapCell(b2, 0))
        assertEquals(CastStripModel.ROW to 8, CastStripModel.tapCell(b3, 7))
        assertNull(CastStripModel.tapCell(b2, 1))
        assertTrue("a More bar has no layers", b2.fslots.none { it.filled } && b2.pslots.none { it.filled })
        assertTrue(CastStripModel.xbar(b, 1) === b)
        // bar 1 reads exactly as before
        assertEquals(0, b.slots[0].cell); assertEquals(1, b.slots[1].cell)
    }

    @Test fun anOlderAddOnHasNoMoreBars() {
        val old = CastStripModel.parse(doc(xl = false, x = extras()))!!
        assertFalse(old.xl)
        assertTrue("x is read only with xl", old.extra.isEmpty())
        assertNull(CastStripModel.xbar(old, 2))
        assertEquals(0, CastStripModel.moreBarsNow(2, old))
        assertEquals(0, CastStripModel.moreBarsNow(2, null))
        val now = CastStripModel.parse(doc(x = extras()))!!
        assertEquals(2, CastStripModel.moreBarsNow(2, now))
        assertEquals(1, CastStripModel.moreBarsNow(1, now))
        assertEquals(2, CastStripModel.moreBarsNow(9, now))
        // xl with no x: both bars empty, still laid (an empty bar shows its + slots)
        val empty = CastStripModel.xbar(CastStripModel.parse(doc())!!, 3)!!
        assertTrue(empty.slots.none { it.filled })
        assertEquals(CastStripModel.SLOTS, empty.slots.size)
    }

    @Test fun globalSlots() {
        assertEquals(0, CastStripModel.slotGlobal(1, 0)); assertEquals(8, CastStripModel.slotGlobal(2, 0)); assertEquals(23, CastStripModel.slotGlobal(3, 7))
        assertEquals(listOf(1, 1, 2, 2, 3, 3), listOf(0, 7, 8, 15, 16, 23).map { CastStripModel.barOfGlobal(it) })
        assertEquals((25..32).toList(), CastStripModel.xCells(2))
        assertEquals((33..39).toList() + 8, CastStripModel.xCells(3))
    }

    @Test fun cooldownsAndCastWordsUseGlobalSlots() {
        val k = JSONObject()
        for (s in listOf(1, 9, 16, 24)) k.put(s.toString(), JSONObject().put("d", 10.0).put("l", 4.0))
        val msg = JSONObject().put("type", "castcd").put("k", k)
        assertEquals("bar 1 reads 1-8 only, as before", setOf(0), CastStripModel.parseCd(msg)!!.keys)
        val all = CastStripModel.parseCdAll(msg)!!
        assertEquals(setOf(0, 8, 15, 23), all.keys)
        assertEquals(setOf(0, 7), CastStripModel.cdOfBar(all, 2).keys)
        assertEquals(setOf(7), CastStripModel.cdOfBar(all, 3).keys)
        assertEquals(setOf(0), CastStripModel.cdOfBar(all, 1).keys)
        val ev = CastStripModel.parseCastEvAll(JSONObject().put("type", "castev").put("e", "start").put("s", JSONArray().put(2).put(10).put(17))
            .put("c", JSONArray().put(10)))!!
        assertEquals(listOf(1), CastStripModel.evOfBar(ev, 1).slots)
        assertEquals(listOf(1), CastStripModel.evOfBar(ev, 2).slots); assertEquals(listOf(1), CastStripModel.evOfBar(ev, 2).casting)
        assertEquals(listOf(0), CastStripModel.evOfBar(ev, 3).slots)
    }

    // ---------------------------------------------------------------- the codes

    @Test fun pageFourCodes() {
        val p4 = PadMapModel.page4(15)
        assertEquals("bar 2's slot 3, open with the chooser: 15, global 11, 31", p4 + listOf(PADTAB to 11, PADTAB to 31), CastStripModel.xOpenCells(2, 3, true))
        assertEquals(p4 + listOf(PADTAB to 17, PADTAB to 30), CastStripModel.xOpenCells(3, 1, false))
        // the More bars count: code 15 again, ONE operand 25-27 (past the slots 1-24); page-4 codes 7-10 stay the Collections room's
        assertEquals(p4 + (PADTAB to 27), CastStripModel.moreBarsCells(2))
        assertEquals(p4 + (PADTAB to 25), CastStripModel.moreBarsCells(-1))
        assertEquals(p4 + (PADTAB to 27), CastStripModel.moreBarsCells(9))
        assertTrue("past every global slot", CastStripModel.MORE_OP0 > CastStripModel.slotGlobal(CastStripModel.BARS, CastStripModel.SLOTS - 1) + 1)
        // the edits: bar 1 unchanged, a More bar's first operand its global slot, the second within the bar
        assertEquals(p4 + listOf(PADTAB to 1, PADTAB to 23), CastBarArrange.cells(CastBarArrange.Act.Move(0, 2)))
        assertEquals(p4 + listOf(PADTAB to 9, PADTAB to 23), CastBarArrange.cells(CastBarArrange.Act.Move(0, 2), 2))
        assertEquals(p4 + listOf(PADTAB to 24, PADTAB to 20), CastBarArrange.cells(CastBarArrange.Act.Remove(7), 3))
        assertNull(CastBarArrange.cells(CastBarArrange.Act.Remove(0), 4))
        // the codes are apart from every other; the Collections room keeps 7-10 (the user: "Legacy gives back 4")
        val codes = PadMapModel.PAGE4_CODES
        assertEquals(15..15, codes["cast bar edit"]); assertNull(codes["more bars"]); assertEquals(7..10, codes["collections"])
        val seen = HashMap<Int, String>()
        for ((name, r) in codes) for (c in r) { assertNull("code $c: $name and ${seen[c]}", seen[c]); seen[c] = name }
    }

    @Test fun theAckNamesItsBar() {
        assertTrue(CastBarArrange.addDone(3, "put", true, 3, false))
        assertFalse("bar 2's put never ends bar 1's +", CastBarArrange.addDone(3, "put", true, 3, false, bar = 1, ackBar = 2))
        assertTrue(CastBarArrange.addDone(3, "put", true, 3, false, bar = 2, ackBar = 2))
        assertTrue("or its global slot", CastBarArrange.addDone(3, "put", true, 11, false, bar = 2, ackBar = 2))
        assertFalse(CastBarArrange.addDone(3, "put", true, 11, false, bar = 3, ackBar = 3))
    }

    @Test fun theControllerViews() {
        for (v in listOf("castbar2", "castbar3")) {
            assertTrue(PadMapModel.isBar(v)); assertEquals("normal", PadMapModel.topOf(v))
            assertTrue(v in PadMapModel.TABS)
            assertEquals(PadMapModel.TABS.indexOf(v) + 1, PadMapModel.tabOf(v))
        }
        assertEquals(listOf(9, 10), listOf(PadMapModel.tabOf("castbar2"), PadMapModel.tabOf("castbar3")))
        assertEquals("the old eight keep their numbers", listOf(1, 2, 3, 4, 5, 6, 7, 8),
            listOf("normal", "ds", "combat", "radial", "party", "castbar", "cbfight", "pbar").map { PadMapModel.tabOf(it) })
        assertEquals(listOf("castbar", "castbar2", "castbar3"), (1..3).map { CastStripModel.xView(it) })
        assertEquals(listOf(1, 2, 3, 1), listOf("castbar", "castbar2", "castbar3", "cbfight").map { CastStripModel.barOfView(it) })
    }

    // ---------------------------------------------------------------- the record

    @Test fun noneWritesNothingNew() {
        val l = HomeLayout()
        val j = HomeLayoutJson.json(l)
        assertFalse(j.contains("xbars")); assertFalse(j.contains("cast2")); assertFalse(j.contains("cast3"))
        assertEquals(l, HomeLayoutJson.parse(j))
    }

    @Test fun turningMoreBarsOnPlacesTheBarOnTheInCombatTabOnly() {
        val l = HomeLayout().withMoreBars(1)
        assertEquals(1, l.moreBars)
        assertEquals(HomeLayout.XDock.WITH, l.own(HomeTab.COMBAT).places.cast2)
        assertEquals(HomeLayout.XDock.OFF, l.own(HomeTab.OUT).places.cast2)
        assertEquals(HomeLayout.XDock.OFF, l.own(HomeTab.PARTY).places.cast2)
        assertEquals(HomeLayout.XDock.OFF, l.own(HomeTab.COMBAT).places.cast3)
        assertTrue(l.forTab(HomeTab.COMBAT).xOn(2)); assertFalse(l.forTab(HomeTab.OUT).xOn(2)); assertFalse(l.forTab(HomeTab.COMBAT).xOn(3))
        val two = l.withMoreBars(2)
        assertEquals(HomeLayout.XDock.WITH, two.own(HomeTab.COMBAT).places.cast3)
        // lowered: the places are kept for next time, nothing laid
        val none = two.withMoreBars(0)
        assertEquals(0, none.moreBars)
        assertEquals(HomeLayout.XDock.WITH, none.own(HomeTab.COMBAT).places.cast2)
        assertFalse(none.forTab(HomeTab.COMBAT).xOn(2))
        // a bar placed anywhere already is not placed again
        val moved = HomeLayout().copy(cast2 = HomeLayout.XDock.ACROSS).withMoreBars(1)
        assertEquals(HomeLayout.XDock.ACROSS, moved.own(HomeTab.OUT).places.cast2)
        // the record round trip (a tab's own place written where it differs)
        val back = HomeLayoutJson.parse(HomeLayoutJson.json(two))
        assertEquals(two, back)
        assertTrue(HomeLayoutJson.json(two).contains("\"xbars\":2"))
    }

    @Test fun aFollowingInCombatTabKeepsFollowing() {
        // the review: More bars turned on put bar 2 on the In combat tab by making that tab a copy of its own - from then on a Settings
        // change of the Out of combat places (bar 1's place, the chat, the card) no longer reached the fights
        val l = HomeLayout(cast = HomeLayout.CastDock.UNDER_CHAT).withMoreBars(1)
        assertNull("still follows Out of combat", l.combat)
        assertEquals(HomeLayout.XDock.WITH, l.own(HomeTab.COMBAT).places.cast2)
        val moved = l.copy(cast = HomeLayout.CastDock.ACROSS, chatSide = HomeLayout.Side.RIGHT)
        assertEquals("bar 1 follows into fights", HomeLayout.CastDock.ACROSS, moved.own(HomeTab.COMBAT).places.cast)
        assertEquals(HomeLayout.Side.RIGHT, moved.forTab(HomeTab.COMBAT).chatSide)
        assertEquals(HomeLayout.XDock.WITH, moved.forTab(HomeTab.COMBAT).cast2)
        val j = HomeLayoutJson.json(moved)
        assertTrue(j.contains("\"c.cast2\":\"WITH\"")); assertFalse(j.contains("\"c.cast\"")); assertFalse(j.contains("\"c.chat\""))
        assertEquals(moved, HomeLayoutJson.parse(j))
        assertEquals(moved, HomeLayoutJson.parse(HomeLayoutJson.json(moved, full = true)))
        // an Edit Home change of bar 2 on the Out of combat tab neither moves nor pins the fight tab
        val out = moved.onTab(HomeTab.OUT) { it.withXdock(2, HomeLayout.XDock.ACROSS) }
        assertNull(out.combat); assertNull(out.partyTab)
        assertEquals(HomeLayout.XDock.WITH, out.own(HomeTab.COMBAT).places.cast2)
        assertEquals(HomeLayout.XDock.ACROSS, out.own(HomeTab.OUT).places.cast2)
        // placing bar 2 on the Party mode tab is no Party mode pick of the other places
        val party = moved.onTab(HomeTab.PARTY) { it.withXdock(2, HomeLayout.XDock.UNDER_MAP) }
        assertNull(party.partyTab); assertFalse(party.partyPicked)
        assertEquals(HomeLayout.XDock.UNDER_MAP, party.own(HomeTab.PARTY).places.cast2)
        // a tab with places of its own keeps them, and its More bars too
        val own = moved.onTab(HomeTab.COMBAT) { it.copy(card = HomeLayout.CardDock.OFF) }
        assertNotNull(own.combat)
        assertEquals(HomeLayout.XDock.WITH, own.own(HomeTab.COMBAT).places.cast2)
        assertEquals(own, HomeLayoutJson.parse(HomeLayoutJson.json(own)))
    }

    @Test fun editHomeMenusPickerAndTrash() {
        val rec = HomeLayout().withMoreBars(2)
        val m = HomeEditModel(rec, EditStop.CHAT, HomeTab.COMBAT)
        val v = HomeWidgetMenus.Values(xl = true)
        // bar 1's menu: the More bars row (dimmed with its note for an older add-on)
        val row = HomeWidgetMenus.rows(EditStop.CAST, m.page, v, HomeTab.COMBAT).last()
        assertEquals(HomeEditModel.K_MORE_BARS, row.key); assertEquals(2, row.picked); assertTrue(row.enabled)
        val old = HomeWidgetMenus.rows(EditStop.CAST, m.page, HomeWidgetMenus.Values(), HomeTab.COMBAT).last()
        assertFalse(old.enabled); assertEquals(HomeWidgetMenus.MORE_BARS_NOTE, old.note)
        // a More bar's menu: Place and Edit slots; the not-laid note
        val x2 = HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v, HomeTab.COMBAT)
        assertEquals(listOf(HomeEditModel.K_XPLACE, HomeEditModel.K_SLOTS), x2.map { it.key })
        assertEquals(HomeWidgetMenus.X_DOCKS.indexOf(HomeLayout.XDock.WITH), x2[0].picked)
        assertNull(x2[0].note)
        assertEquals(HomeWidgetMenus.X_UNLAID_NOTE, HomeWidgetMenus.rows(EditStop.CAST_X2, m.page, v.copy(xUnlaid = setOf(2)), HomeTab.COMBAT)[0].note)
        assertTrue(m.menuTouch(0, 0, x2).isEmpty())          // no menu open: nothing
        m.openMenu(EditStop.CAST_X2)
        assertEquals(listOf(HomeEditModel.Fx.EditSlotsBar(2)), m.menuTouch(1, 0, x2))
        m.openMenu(EditStop.CAST_X2)
        m.menuTouch(0, HomeWidgetMenus.X_DOCKS.indexOf(HomeLayout.XDock.UNDER_MAP), x2)
        assertEquals(HomeLayout.XDock.UNDER_MAP, m.draft.own(HomeTab.COMBAT).places.cast2)
        assertEquals("another tab never moves", HomeLayout.XDock.OFF, m.draft.own(HomeTab.OUT).places.cast2)
        // the trash: Off on this tab; "+" offers it back while More bars covers it
        m.remove(EditStop.CAST_X2)
        assertEquals(HomeLayout.XDock.OFF, m.draft.own(HomeTab.COMBAT).places.cast2)
        assertEquals("the count is its own value", 2, m.draft.moreBars)
        assertTrue(m.picker.any { it.stop == EditStop.CAST_X2 })
        assertFalse(HomeModules.onHome(EditStop.CAST_X2, m.page))
        m.pick(EditStop.CAST_X2)
        assertEquals(HomeLayout.XDock.WITH, m.draft.own(HomeTab.COMBAT).places.cast2)
        // (resume of 653: a More bar is dragged as bar 1 is - "+" brings it back lifted, as every movable widget)
        assertEquals(EditStop.CAST_X2, m.lifted)
        m.drop()
        // an older add-on (no xl): "+" offers neither
        m.moreBarsOffered = false
        assertTrue(m.picker.none { it.stop.xbar > 1 })
        m.moreBarsOffered = true
        // with More bars None the picker has neither
        assertTrue(HomeEditModel(HomeLayout()).picker.none { it.stop.xbar > 1 })
        assertTrue(HomeEditModel(HomeLayout().withMoreBars(1)).picker.let { p -> p.any { it.stop == EditStop.CAST_X2 } && p.none { it.stop == EditStop.CAST_X3 } })
        // the More bars row of bar 1's menu sets the whole record
        val m2 = HomeEditModel(HomeLayout(), EditStop.CAST)
        m2.openMenu(EditStop.CAST)
        val rows = HomeWidgetMenus.rows(EditStop.CAST, m2.page, v, HomeTab.OUT)
        val fx = m2.menuTouch(rows.indexOfFirst { it.key == HomeEditModel.K_MORE_BARS }, 1, rows)
        assertTrue(fx.contains(HomeEditModel.Fx.Press(HomeEditModel.K_MORE_BARS, 1)))
        assertEquals(1, m2.draft.moreBars)
        assertEquals(HomeLayout.XDock.WITH, m2.draft.own(HomeTab.COMBAT).places.cast2)
        assertTrue("refused while dimmed", m2.menuTouch(rows.indexOfFirst { it.key == HomeEditModel.K_MORE_BARS }, 2,
            HomeWidgetMenus.rows(EditStop.CAST, m2.page, HomeWidgetMenus.Values(), HomeTab.OUT)).all { it is HomeEditModel.Fx.Refuse })
    }

    // ---------------------------------------------------------------- the solver

    private fun page(dock: HomeLayout.CastDock = HomeLayout.CastDock.UNDER_CHAT, x2: HomeLayout.XDock = HomeLayout.XDock.WITH,
                     x3: HomeLayout.XDock = HomeLayout.XDock.OFF, n: Int = 2) =
        HomeLayout(cast = dock).copy(moreBars = n, cast2 = x2, cast3 = x3)

    @Test fun noneLaysExactlyAsBefore() {
        val st = HomeLayoutSolver.State(takeover = true, party = HomeLayoutSolver.Party(PartyLayout.Mode.FIGHT_OFF, 3, false))
        for (l in HomeLayoutRules.all().take(400)) for (s in listOf(HomeLayoutSolver.State(), st)) {
            val withPlaces = l.copy(cast2 = HomeLayout.XDock.WITH, cast3 = HomeLayout.XDock.ACROSS)   // placed, but More bars None
            assertEquals(S.places(l, s), S.places(withPlaces, s))
            assertEquals(S.places(l, s), S.places(withPlaces.copy(moreBars = 2).noMoreBars(), s))
        }
    }

    @Test fun withBarOneOverItAtTheFoot() {
        val r = S.places(page(), HomeLayoutSolver.State())
        val bar = r.boxes.getValue(HomePart.STRIP)
        val x = r.boxes.getValue(HomePart.CASTX2)
        assertEquals("over bar 1, its width", bar.l, x.l, 0.01f); assertEquals(bar.r, x.r, 0.01f)
        assertTrue("right above it", x.b <= bar.t + 0.01f && x.b > bar.t - 20f)
        val chat = r.boxes.getValue(HomePart.CHAT)
        assertTrue("the chat ends above it", chat.b <= x.t)
        assertTrue(HomeLayoutRules.problems(page(), HomeLayoutSolver.State(), r).isEmpty())
        assertTrue(r.xUnlaid.isEmpty())
        assertNull(r.boxes[HomePart.CASTX3])
    }

    @Test fun everyPlaceOfBothBarsKeepsThePageValid() {
        val docks = HomeLayout.XDock.values().toList()
        val states = listOf(HomeLayoutSolver.State(), HomeLayoutSolver.State(card = true, cardH = 118.75f),
            HomeLayoutSolver.State(takeover = true, party = HomeLayoutSolver.Party(PartyLayout.Mode.FIGHT_OFF, 5, true)),
            HomeLayoutSolver.State(party = HomeLayoutSolver.Party(PartyLayout.Mode.REST, 3, false), partyOn = true),
            HomeLayoutSolver.State(h = 700f))
        for (bar1 in HomeLayout.CastDock.values()) for (a in docks) for (b in docks) for (s in states) {
            val l = page(bar1, a, b)
            val base = S.places(l.noMoreBars(), s)
            val r = S.places(l, s)
            val before = HomeLayoutRules.problems(l.noMoreBars(), s, base).toSet()
            assertTrue("$bar1 $a $b $s: ${HomeLayoutRules.problems(l, s, r)}", HomeLayoutRules.problems(l, s, r).all { it in before })
            for (k in 2..3) {
                val placed = l.xOn(k)
                val laid = r.boxes[S.xPart(k)] != null
                assertEquals("$bar1 $a $b bar $k", placed, laid || k in r.xUnlaid)
                r.boxes[S.xPart(k)]?.let { x -> assertTrue("inside the page", x.l >= 0f && x.r <= s.w && x.t >= 0f && x.b <= s.h) }
            }
            // never squashes a column under its minimum it had
            r.boxes[HomePart.CHAT]?.let { c -> base.boxes[HomePart.CHAT]?.let { c0 -> assertTrue(c.h >= minOf(HomeLayoutRules.CHAT_MIN, c0.h) - 0.01f) } }
            r.boxes[HomePart.MAP]?.let { m -> base.boxes[HomePart.MAP]?.let { m0 -> assertTrue(m.h >= minOf(HomeLayoutRules.MAP_MIN, m0.h) - 0.01f) } }
            assertEquals("the fallbacks bar 1 has", listOf(base.f1, base.f2, base.f3, base.castHidden), listOf(r.f1, r.f2, r.f3, r.castHidden))
        }
    }

    @Test fun withBarOneOffLiesAcross() {
        val r = S.places(page(HomeLayout.CastDock.OFF), HomeLayoutSolver.State())
        val x = r.boxes.getValue(HomePart.CASTX2)
        assertTrue("across the width", x.w > 1000f)
        val top = S.places(page(HomeLayout.CastDock.ACROSS_TOP), HomeLayoutSolver.State())
        assertTrue("bar 1 at the top: across at the foot", top.boxes.getValue(HomePart.CASTX2).let { it.w > 1000f && it.b > 800f })
    }

    @Test fun aFightWithTheCombatBarsOnTheTopScreenStillShowsTheMoreBars() {
        // In fights = Top screen: the page is away (the fight strip across the top); the More bars lie with the columns under it
        val l = page().copy(fight = HomeLayout.FightBand.TOP, cast3 = HomeLayout.XDock.UNDER_MAP)
        val s = HomeLayoutSolver.State(takeover = true)
        val r = S.places(l, s)
        val x2 = r.boxes[HomePart.CASTX2]; val x3 = r.boxes[HomePart.CASTX3]
        assertNotNull("bar 2 in the fight", x2); assertNotNull("bar 3 in the fight", x3)
        r.boxes[HomePart.FIGHT_CAST]?.let { fs -> assertTrue(x2!!.t >= fs.b && x3!!.t >= fs.b) }
        assertTrue(HomeLayoutRules.problems(l, s, r).all { it in HomeLayoutRules.problems(l.noMoreBars(), s, S.places(l.noMoreBars(), s)) })
        // and they are never slid away with bar 1 (Party mode's Hide / the hidden bar): a placed bar is the tab's to show
        val hid = S.places(page(), HomeLayoutSolver.State(takeover = true, castHidden = true))
        assertNotNull(hid.boxes[HomePart.CASTX2])
    }
}
