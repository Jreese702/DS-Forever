package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HOME DOCKS (the user, 2026-12-03, after finding the Buffs module under Edit Home's "+": "found it, all good, we need to adjust here, I
 * want it to be movable out of the map card, similar to the quest tracker. I also want the quest tracker to have more flexibility to be
 * able to move anywhere in the home widgets"; the picks: "Yes, one Buffs piece" - it starts ON THE MAP, "+" lists it only while it is
 * off Home, the trash leaves the map with no aura rows -, and for the card "Foot of any column", "Top of any column", "Inside the party
 * column", "Sizes S / M / L"). Pure: the record (old records, round trips per tab, Reset Home to Classic), the solver (every new dock,
 * every page valid, the no-room fallback onto the map) and Edit Home (the pad's ladders and a finger to each place, Buffs off the map
 * and back, "+" and the trash).
 */
class HomeDocksTest {
    private val S = HomeLayoutSolver
    private val CARD_H = 118.75f
    private val classic = HomeLayout()
    private val party3 = HomeLayoutSolver.Party(PartyLayout.Mode.REST, 3, false)
    private val rest = HomeLayoutSolver.State(card = true, cardH = CARD_H)
    private val LATE = HomeLayout.CardDock.values().filter { it.late }

    // ---------------------------------------------------------------- the record

    @Test fun anOldRecordHasBuffsOnTheMapAndItsCardWhereItWas() {
        // a record of before HOME DOCKS (phase 1's, and Classic's): no Buffs mod = the map's rows; its card dock as it was
        for (j in listOf("""{"v":1,"name":"Classic","chat":"LEFT","share":"HALF","card":"ABOVE_CHAT","cast":"OFF","size":"L","rest":"DIAMONDS","fight":"GROW","xp":true}""",
                         """{"v":1,"card":"ON_MAP","mods":["METER.FOOT_CHAT.M"]}""")) {
            val l = HomeLayoutJson.parse(j)
            assertEquals(HomeLayout.ModDock.ON_MAP, l.buffsDock)
            assertFalse(l.buffsOff); assertNull("never chosen: the old fold decides", l.cardSize)
            assertTrue(HomeModules.onHome(EditStop.BUFFS, l))
        }
        assertEquals(HomeLayout.CardDock.ABOVE_CHAT, HomeLayoutJson.parse("""{"v":1,"card":"ABOVE_CHAT"}""").card)
        // a phase-1 record with the module dragged out keeps it there
        val p1 = HomeLayoutJson.parse("""{"v":1,"mods":["BUFFS.IN_PARTY.S"]}""")
        assertEquals(HomeLayout.ModDock.IN_PARTY, p1.buffsDock)
    }

    @Test fun aClassicRecordsTextIsUnchanged() {
        val j = HomeLayoutJson.json(classic)
        assertFalse(j, j.contains("buffsOff") || j.contains("csize") || j.contains("mods"))
        assertEquals(setOf("v", "name", "chat", "share", "card", "cast", "size", "rest", "fight", "xp"), org.json.JSONObject(j).keys().asSequence().toSet())
    }

    @Test fun theNewPlacesRoundTripPerTab() {
        for (d in HomeLayout.CardDock.values()) for (z in HomeLayout.ModSize.values().toList() + null) {
            val l = classic.copy(card = d, cardSize = z)
            assertEquals(l, HomeLayoutJson.parse(HomeLayoutJson.json(l)))
        }
        // each tab its own: Out of combat Buffs in the trash and the card at the map's foot (S); In combat the card above the list (L)
        val l = classic.copy(card = HomeLayout.CardDock.FOOT_MAP, cardSize = HomeLayout.ModSize.S).withBuffsOff(true)
            .onTab(HomeTab.COMBAT) { it.copy(card = HomeLayout.CardDock.ABOVE_PARTY, cardSize = HomeLayout.ModSize.L).withBuffsOff(false) }
            .onTab(HomeTab.PARTY) { it.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.IN_PARTY, HomeLayout.ModSize.S)) }
        val j = HomeLayoutJson.json(l)
        assertTrue(j, j.contains("\"buffsOff\":true") && j.contains("\"csize\":\"S\"") && j.contains("\"card\":\"FOOT_MAP\""))
        assertTrue(j, j.contains("\"c.buffsOff\":false") && j.contains("\"c.csize\":\"L\"") && j.contains("\"c.card\":\"ABOVE_PARTY\""))
        assertEquals(l, HomeLayoutJson.parse(j))
        assertEquals(l, HomeLayoutJson.parse(HomeLayoutJson.json(l, full = true)))
        assertNull(l.forTab(HomeTab.OUT).buffsDock)
        assertEquals(HomeLayout.ModDock.ON_MAP, l.forTab(HomeTab.COMBAT).buffsDock)
        assertEquals(HomeLayout.ModDock.IN_PARTY, l.forTab(HomeTab.PARTY).buffsDock)
        assertEquals(HomeLayout.ModSize.L, l.forTab(HomeTab.COMBAT).cardSize)
        // a fight tab still on the old fold while Out of combat chose a size keeps its own (its "" - not the base's size)
        val f = classic.onTab(HomeTab.COMBAT) { it.copy(card = HomeLayout.CardDock.FOOT_CHAT) }.copy(cardSize = HomeLayout.ModSize.L)
        assertNull(f.forTab(HomeTab.COMBAT).cardSize)
        assertEquals(f, HomeLayoutJson.parse(HomeLayoutJson.json(f)))
        assertEquals(f, HomeLayoutJson.parse(HomeLayoutJson.json(f, full = true)))
        // Reset Home to Classic: Buffs on the map, the card over the map at the old fold's size (never chosen), every tab
        val c = l.classic()
        for (t in HomeTab.values()) { val p = c.forTab(t)
            assertEquals(HomeLayout.ModDock.ON_MAP, p.buffsDock); assertEquals(HomeLayout.CardDock.ON_MAP, p.card); assertNull(p.cardSize) }
        assertEquals(HomeLayoutJson.json(classic), HomeLayoutJson.json(classic.classic()))
    }

    @Test fun aNewRecordReadsSafelyOnAnOlderBuild() {
        // an older build reads only the words it knows: a new card dock falls to its default (On map), "buffsOff" / "csize" are unknown
        // keys, a Buffs mod at a dock it knows stays (the reader's tolerant `en` and Mod.parse: an unknown word reads as nothing)
        val j = HomeLayoutJson.json(classic.copy(card = HomeLayout.CardDock.UNDER_PARTY, cardSize = HomeLayout.ModSize.L).withBuffsOff(true))
        val o = org.json.JSONObject(j)
        val old = listOf("ON_MAP", "ABOVE_CHAT", "OFF")
        assertTrue("an older reader's default", o.optString("card") !in old)
        assertFalse(j, j.contains("BUFFS.ON_MAP"))
        assertNull("ON_MAP is never a stored dock", HomeLayout.Mod.parse("BUFFS.ON_MAP.S"))
    }

    @Test fun aBuffsModAtTheMapFoldsIntoTheMapsRows() {
        val out = classic.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.FOOT_CHAT, HomeLayout.ModSize.L))
        val back = out.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.ON_MAP, HomeLayout.ModSize.S))
        assertEquals(classic, back)
        assertEquals(classic, classic.withBuffsOff(true).withBuffsOff(false))
        assertEquals(HomeLayout.ModDock.FOOT_CHAT, classic.withBuffsOff(true)
            .withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.FOOT_CHAT)).buffsDock)
    }

    // ---------------------------------------------------------------- the card's sizes

    @Test fun oneSizeSettingMigratesTheOldFold() {
        // ONE S / M / L SETTING (the user's pick 2026-12-03): a page that never chose a size reads the old fold - folded (one line or
        // the name) = S, full = M; a size once chosen stays, whatever the fold says
        val z = HomeLayout.ModSize.values()
        assertEquals(z[1], QuestCardSize.homeSize(null, QuestCardSize.FULL))
        assertEquals(z[0], QuestCardSize.homeSize(null, QuestCardSize.LINE))
        assertEquals(z[0], QuestCardSize.homeSize(null, QuestCardSize.NAME))
        for (set in z) for (fold in QuestCardSize.values()) assertEquals(set, QuestCardSize.homeSize(set, fold))
        // S = the name and its next step, M = every objective, L = every objective in a bigger type
        assertEquals(listOf(QuestCardSize.LINE, QuestCardSize.FULL, QuestCardSize.FULL), z.map { QuestCardSize.shown(it) })
        assertEquals(UiKit.CARD_HOME_SCALE, QuestCardSize.scale(z[0]), 0f)
        assertEquals(UiKit.CARD_HOME_SCALE, QuestCardSize.scale(z[1]), 0f)
        assertTrue(QuestCardSize.scale(z[2]) > UiKit.CARD_HOME_SCALE)
        // fix/card-three-looks (the user, 2026-12-06): the card's tap on Home cycles the name -> one line -> all details; a picked L stays L
        assertEquals(listOf(QuestCardSize.FULL, QuestCardSize.NAME, QuestCardSize.FULL),
            z.map { QuestCardSize.homeLook(QuestCardSize.tap(HomeLayout(cardSize = it), QuestCardSize.FULL), QuestCardSize.FULL) })
        assertEquals(HomeLayout(cardSize = z[2]), QuestCardSize.tap(HomeLayout(cardSize = z[2]), QuestCardSize.FULL))
    }

    // ---------------------------------------------------------------- the solver

    private fun ok(l: HomeLayout, s: HomeLayoutSolver.State, r: HomeLayoutSolver.Result) =
        assertTrue(HomeLayoutRules.problems(l, s, r).toString(), HomeLayoutRules.problems(l, s, r).isEmpty())

    @Test fun theCardAboveTheMapAndAtEachFoot() {
        val base = S.places(classic.copy(card = HomeLayout.CardDock.OFF), rest).boxes
        val chat0 = base.getValue(HomePart.CHAT); val map0 = base.getValue(HomePart.MAP)
        // above the map: at the map's top, the map a gap under it
        val a = S.places(classic.copy(card = HomeLayout.CardDock.ABOVE_MAP), rest)
        ok(classic.copy(card = HomeLayout.CardDock.ABOVE_MAP), rest, a)
        assertEquals(HomeLayout.CardDock.ABOVE_MAP, a.card)
        assertEquals(HomeLayoutSolver.Box(map0.l, map0.t, map0.r, map0.t + CARD_H), a.boxes[HomePart.QUESTS])
        assertEquals(map0.t + CARD_H + 8f, a.boxes.getValue(HomePart.MAP).t, 0.01f)
        assertEquals(a.boxes[HomePart.MAP], a.boxes[HomePart.AURAS])
        // the feet: the part ends a gap over it
        for ((d, part, c0) in listOf(Triple(HomeLayout.CardDock.FOOT_CHAT, HomePart.CHAT, chat0), Triple(HomeLayout.CardDock.FOOT_MAP, HomePart.MAP, map0))) {
            val l = classic.copy(card = d)
            val r = S.places(l, rest)
            ok(l, rest, r)
            val q = r.boxes.getValue(HomePart.QUESTS)
            assertEquals(HomeLayoutSolver.Box(c0.l, c0.b - CARD_H, c0.r, c0.b), q)
            assertEquals(q.t - 8f, r.boxes.getValue(part).b, 0.01f)
        }
        // the chat off: a card at the chat's foot goes to the map's
        val off = S.places(classic.copy(card = HomeLayout.CardDock.FOOT_CHAT, chatOff = true), rest)
        assertEquals(off.boxes.getValue(HomePart.MAP).b + 8f, off.boxes.getValue(HomePart.QUESTS).t, 0.01f)
    }

    @Test fun theCardInsideThePartyColumn() {
        val st = rest.copy(party = party3)
        // the list at the top of the chat's column (Classic): Under the list = between it and the chat
        val u = classic.copy(card = HomeLayout.CardDock.UNDER_PARTY)
        val ru = S.places(u, st); ok(u, st, ru)
        val p0 = S.places(classic.copy(card = HomeLayout.CardDock.OFF), st).boxes.getValue(HomePart.PARTY)
        assertEquals("the list stays first", p0, ru.boxes[HomePart.PARTY])
        assertTrue(ru.boxes.getValue(HomePart.QUESTS).t >= p0.b)
        assertEquals(ru.boxes.getValue(HomePart.QUESTS).b + 8f, ru.boxes.getValue(HomePart.CHAT).t, 0.01f)
        // Over the list at the top of the MAP's column: the card first, the list slid down under it, then the map
        val a = classic.copy(card = HomeLayout.CardDock.ABOVE_PARTY, party = HomeLayout.PartyDock.ABOVE_MAP)
        val ra = S.places(a, st); ok(a, st, ra)
        val q = ra.boxes.getValue(HomePart.QUESTS); val p = ra.boxes.getValue(HomePart.PARTY); val m = ra.boxes.getValue(HomePart.MAP)
        assertTrue("$q / $p / $m", q.b + 8f <= p.t + 0.01f && p.b <= m.t)
        // Under a list at the chat's FOOT: the list slides up, the card at the very foot
        val f = classic.copy(card = HomeLayout.CardDock.UNDER_PARTY, party = HomeLayout.PartyDock.UNDER_CHAT)
        val rf = S.places(f, st); ok(f, st, rf)
        val fq = rf.boxes.getValue(HomePart.QUESTS); val fp = rf.boxes.getValue(HomePart.PARTY)
        val foot0 = S.places(f.copy(card = HomeLayout.CardDock.OFF), st).boxes.getValue(HomePart.PARTY).b
        assertEquals(foot0, fq.b, 0.01f); assertTrue(fp.b + 8f <= fq.t + 0.01f)
        // Over a foot list = the chat's foot (the chat ends over the card, the card over the list)
        val o = S.places(f.copy(card = HomeLayout.CardDock.ABOVE_PARTY), st)
        assertTrue(o.boxes.getValue(HomePart.QUESTS).b <= o.boxes.getValue(HomePart.PARTY).t)
        // no list on the page: the list's edge of its column (here the chat's top)
        val solo = S.places(u, rest)
        assertEquals(S.places(classic.copy(card = HomeLayout.CardDock.OFF), rest).boxes.getValue(HomePart.CHAT).t, solo.boxes.getValue(HomePart.QUESTS).t, 0.01f)
    }

    @Test fun aFullWidthListKeepsTheCardOnItsColumnSide() {
        // Party mode on: the list spans both columns - the card lies under a top list / over a foot list in the list's column
        val st = rest.copy(party = party3, partyOn = true)
        for (dock in listOf(HomeLayout.PartyDock.ABOVE_CHAT, HomeLayout.PartyDock.UNDER_MAP)) for (d in listOf(HomeLayout.CardDock.ABOVE_PARTY, HomeLayout.CardDock.UNDER_PARTY)) {
            val l = classic.copy(card = d, party = dock)
            val r = S.places(l, st); ok(l, st, r)
            assertTrue(r.partyWide)
            val q = r.boxes.getValue(HomePart.QUESTS); val p = r.boxes.getValue(HomePart.PARTY)
            if (dock.top) assertTrue("$dock $d", q.t >= p.b) else assertTrue("$dock $d", q.b <= p.t)
        }
    }

    @Test fun noRoomSendsTheCardOntoTheMap() {
        // a five-row Party-mode list at the map's foot with a bar under it, a tall card above the map: the map keeps its 240 px
        val st = HomeLayoutSolver.State(card = true, cardH = 600f, party = HomeLayoutSolver.Party(PartyLayout.Mode.REST, 5, true), partyOn = true)
        val l = classic.copy(card = HomeLayout.CardDock.ABOVE_MAP, party = HomeLayout.PartyDock.UNDER_MAP, cast = HomeLayout.CastDock.UNDER_MAP)
        val r = S.places(l, st)
        ok(l, st, r)
        assertTrue("the map keeps its minimum", r.boxes.getValue(HomePart.MAP).h >= HomeLayoutRules.MAP_MIN - 0.01f)
        // shrunk to what is there (its name row at the least), or onto the map when not even that fits
        val q = r.boxes.getValue(HomePart.QUESTS)
        if (r.card == HomeLayout.CardDock.ON_MAP) assertTrue(q.t > r.boxes.getValue(HomePart.MAP).t)
        else assertTrue(q.h >= HomeModules.CARD_LEAST - 0.01f)
        // a chat with no room at all: onto the map, flagged (Home draws it as an On map card)
        val tight = HomeLayoutSolver.State(takeover = true, card = true, cardH = CARD_H, party = HomeLayoutSolver.Party(PartyLayout.Mode.FIGHT_OFF, 5, true))
        var fell = 0
        for (l0 in HomeLayoutRules.all(LATE)) {
            val rr = S.places(l0, tight)
            if (rr.card == HomeLayout.CardDock.ON_MAP) { fell++; assertNotNull(rr.boxes[HomePart.QUESTS]) }
        }
        assertTrue("some pages fall back", fell > 0)
    }

    /** every page the editor can make with each new card dock x the Buffs module's homes stays valid (rest, fight, card, Party mode) */
    @Test fun everyPageWithTheNewPlacesStaysValid() {
        val states = ArrayList<HomeLayoutSolver.State>()
        for (takeover in listOf(false, true)) for (card in listOf(0f, CARD_H, 260f)) {
            states += HomeLayoutSolver.State(takeover = takeover, card = card > 0f, cardH = card)
            states += HomeLayoutSolver.State(takeover = takeover, card = card > 0f, cardH = card,
                party = HomeLayoutSolver.Party(if (takeover) PartyLayout.Mode.FIGHT_OFF else PartyLayout.Mode.REST, 5, true), partyOn = !takeover)
        }
        val variants: List<(HomeLayout) -> HomeLayout> = listOf({ it }, { it.copy(chatOff = true) }, { it.copy(partyOff = true) }, { it.withBuffsOff(true) },
            { it.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.L)) },
            { it.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.IN_CHAT, HomeLayout.ModSize.S)) })
        val bad = ArrayList<String>()
        var n = 0
        for (l0 in HomeLayoutRules.all(LATE)) for (s in states) for (v in variants) {
            val l = v(l0)
            val r = S.places(l, s)
            n++
            val p = HomeLayoutRules.problems(l, s, r)
            if (p.isNotEmpty() && bad.size < 10) bad += "$l / $s: $p"
            // the card is on the page whenever there is one to show (its place, or the map)
            if (s.card && !s.auraOpen && HomePart.QUESTS !in r.boxes && bad.size < 10) bad += "no card: $l / $s"
        }
        assertTrue("$n pages; ${bad.joinToString("\n")}", bad.isEmpty())
        assertTrue(n > 400_000)
    }

    // ---------------------------------------------------------------- Edit Home

    private fun stops(l: HomeLayout, s: HomeLayoutSolver.State = rest.copy(party = party3)): Map<EditStop, HomeLayoutSolver.Box> {
        val b = S.places(HomeLayoutRules.shown(l), s).boxes
        val out = LinkedHashMap<EditStop, HomeLayoutSolver.Box>()
        b[HomePart.CHAT]?.let { out[EditStop.CHAT] = it }
        val map = b.getValue(HomePart.MAP)
        out[EditStop.MAP] = map
        b[HomePart.QUESTS]?.let { out[EditStop.QUEST] = it }
        b[HomePart.PARTY]?.let { out[EditStop.PARTY] = it }
        (b[HomePart.BUFFS] ?: if (l.buffsDock == HomeLayout.ModDock.ON_MAP) map.copy(t = map.t + 80f, b = map.t + 170f, r = map.l + 260f) else null)
            ?.let { out[EditStop.BUFFS] = it }
        out[EditStop.PLUS] = HomeLayoutSolver.Box(40f, 90f, 164f, 214f)
        out[EditStop.PAD_PEN] = HomeLayoutSolver.Box(270f, 90f, 310f, 130f)
        out[EditStop.TRASH] = HomeLayoutSolver.Box(1076f, 90f, 1200f, 214f)
        return out
    }
    private fun HomeEditModel.press(vararg keys: String): List<HomeEditModel.Fx> {
        val out = ArrayList<HomeEditModel.Fx>()
        for (k in keys) out += key(k, stops(draft.forTab(tab))) { s -> HomeWidgetMenus.rows(s, page, HomeWidgetMenus.Values(), tab) }
        return out
    }
    private fun geo(l: () -> HomeLayout, s: HomeLayoutSolver.State = rest.copy(party = party3)) = object : HomeEditModel.Geo {
        override fun columns(l: HomeLayout) = S.columns(l, 1240f, 8f)
        override fun valid(l: HomeLayout) = HomeLayoutRules.valid(l, s)
        override val w = 1240f
        override fun trash() = HomeLayoutSolver.Box(1076f, 90f, 1200f, 214f)
        override fun part(p: HomePart): HomeLayoutSolver.Box? = S.places(l(), s).boxes[p]
    }
    /** a finger carries [stop] from its box to ([x], [y]) (two moves past the hover) and lets go */
    private fun HomeEditModel.dragTo(stop: EditStop, x: Float, y: Float) {
        val box = stops(page).getValue(stop)
        val g = geo({ page })
        dragStart(stop, box.cx, (box.t + box.b) / 2f, box)
        dragMove(x, y, 10L, g); dragMove(x, y, 200L, g)
        dragEnd(x, y, 220L, g)
    }

    @Test fun thePadReachesEveryCardPlace() {
        val seen = HashSet<HomeLayout.CardDock>()
        for (party in HomeLayout.PartyDock.values()) {
            val m = HomeEditModel(classic.copy(party = party), EditStop.QUEST)
            m.press("PAD1")
            assertEquals(EditStop.QUEST, m.lifted)
            for (col in listOf("PADDLEFT", "PADDRIGHT")) {
                m.press(col)
                // down to the column's foot, then up rung by rung to its top
                repeat(5) { m.press("PADDDOWN") }
                seen += m.draft.card
                var guard = 0
                while (!m.overTrash && guard++ < 6) { m.press("PADDUP"); if (!m.overTrash) seen += m.draft.card }
                assertTrue("Up past the top: the trash", m.overTrash)
                m.press("PADDDOWN")                                       // off the trash again
            }
        }
        assertEquals(HomeLayout.CardDock.values().filter { it != HomeLayout.CardDock.OFF }.toSet(), seen)
    }

    @Test fun eachPadStepLaysANewPageWithAList() {
        for (party in HomeLayout.PartyDock.values()) for (col in listOf(HomeModule.CHAT, HomeModule.MAP)) {
            val l = classic.copy(party = party)
            val m = HomeEditModel(l, EditStop.QUEST)
            val pages = m.cardLadder(l, col).map { S.places(l.copy(card = it), rest.copy(party = party3)).boxes[HomePart.QUESTS] }
            assertEquals("$party $col: ${m.cardLadder(l, col)}", pages.size, pages.toSet().size)
        }
    }

    @Test fun noPartyListNoPartyPlacesOnThePadsLadder() {
        // the coordinator's Q6 ruling (2026-12-03): with no party list laid each rung still lays a new page - the party places skipped
        for (party in HomeLayout.PartyDock.values()) for (col in listOf(HomeModule.CHAT, HomeModule.MAP)) {
            val l = classic.copy(party = party)
            val m = HomeEditModel(l, EditStop.QUEST)
            val ladder = m.cardLadder(l, col, party = false)
            assertTrue("$party $col: $ladder", ladder.none { it.inParty })
            val pages = ladder.map { S.places(l.copy(card = it), rest).boxes[HomePart.QUESTS] }
            assertEquals("$party $col: $ladder", pages.size, pages.toSet().size)
        }
        // through the pad: the stops have no party list, so Up / Down never land on a party place
        val m = HomeEditModel(classic.copy(party = HomeLayout.PartyDock.ABOVE_MAP), EditStop.QUEST)
        val seen = HashSet<HomeLayout.CardDock>()
        fun go(k: String) { m.key(k, stops(m.page, rest)) { s -> HomeWidgetMenus.rows(s, m.page, HomeWidgetMenus.Values(), m.tab) }; seen += m.draft.card }
        go("PAD1"); go("PADDRIGHT")
        repeat(4) { go("PADDDOWN") }
        repeat(3) { if (!m.overTrash) go("PADDUP") }
        assertFalse(m.partyLaid)
        assertTrue("$seen", seen.none { it.inParty })
        // a card already at a party place (the list gone since) still steps off it
        val k = HomeEditModel(classic.copy(party = HomeLayout.PartyDock.ABOVE_CHAT, card = HomeLayout.CardDock.UNDER_PARTY), EditStop.QUEST)
        k.partyLaid = false
        val col = HomeLayout.CardDock.UNDER_PARTY.column(k.page)!!
        assertTrue(HomeLayout.CardDock.UNDER_PARTY in k.cardLadder(k.page, col))
    }

    @Test fun aFingerTakesTheCardToEachPlace() {
        val l0 = classic.copy(party = HomeLayout.PartyDock.ABOVE_MAP)
        val st = rest.copy(party = party3)
        val b = S.places(l0, st).boxes
        val chat = b.getValue(HomePart.CHAT); val map = b.getValue(HomePart.MAP); val p = b.getValue(HomePart.PARTY)
        val m = HomeEditModel(l0, EditStop.CHAT)
        m.dragTo(EditStop.QUEST, chat.cx, chat.t + 40f); assertEquals(HomeLayout.CardDock.ABOVE_CHAT, m.draft.card)
        m.dragTo(EditStop.QUEST, chat.cx, chat.b - 30f); assertEquals(HomeLayout.CardDock.FOOT_CHAT, m.draft.card)
        val mapNow = { S.places(m.page, st).boxes.getValue(HomePart.MAP) }
        m.dragTo(EditStop.QUEST, mapNow().cx, mapNow().b - 20f); assertEquals(HomeLayout.CardDock.FOOT_MAP, m.draft.card)
        m.dragTo(EditStop.QUEST, mapNow().cx, (mapNow().t + mapNow().b) / 2f); assertEquals(HomeLayout.CardDock.ON_MAP, m.draft.card)
        m.dragTo(EditStop.QUEST, mapNow().cx, mapNow().t + 20f); assertEquals(HomeLayout.CardDock.ABOVE_MAP, m.draft.card)
        val pNow = { S.places(m.page, st).boxes.getValue(HomePart.PARTY) }
        m.dragTo(EditStop.QUEST, pNow().cx, pNow().t + 10f); assertEquals(HomeLayout.CardDock.ABOVE_PARTY, m.draft.card)
        m.dragTo(EditStop.QUEST, pNow().cx, pNow().b - 10f); assertEquals(HomeLayout.CardDock.UNDER_PARTY, m.draft.card)
        assertTrue(map.h > 0f && p.h > 0f)
    }

    @Test fun theCardsMenuOffersEveryPlaceAndItsSizes() {
        val v = HomeWidgetMenus.Values()
        val rows = HomeWidgetMenus.rows(EditStop.QUEST, classic, v)
        // the place a stepper (eight words do not fit a third of the page), then the ONE S / M / L size (the old fold's row gone)
        assertEquals(listOf(HomeEditModel.K_CARD_STEP, HomeEditModel.K_CARD_SIZE), rows.map { it.key })
        assertEquals(MenuRow.Kind.STEP, rows[0].kind); assertEquals("On map", rows[0].value)
        assertEquals(listOf("S", "M", "L"), rows[1].words); assertEquals("full fold, never chosen: M", 1, rows[1].picked)
        assertEquals("folded, never chosen: S", 0, HomeWidgetMenus.rows(EditStop.QUEST, classic, v.copy(cardSize = QuestCardSize.LINE))[1].picked)
        // the map's menu: the same one size (its Card size row), no fold row
        val mapRows = HomeWidgetMenus.rows(EditStop.MAP, classic.copy(cardSize = HomeLayout.ModSize.L), v)
        assertEquals(2, mapRows.single { it.key == HomeEditModel.K_CARD_SIZE }.picked)
        assertTrue(mapRows.none { it.key == "fold" })
        // the map's own row keeps the three classic places
        assertEquals(listOf("On map", "Above chat", "Off"), HomeWidgetMenus.rows(EditStop.MAP, classic, v).single { it.key == HomeEditModel.K_CARD }.words)
        val m = HomeEditModel(classic, EditStop.QUEST)
        m.press("PAD3")                                                   // X: its menu
        assertEquals(EditStop.QUEST, m.menu)
        // "+" from On map: the map's foot; "-" twice: above the map, then nothing (the first place)
        m.menuTouch(0, 1, HomeWidgetMenus.rows(EditStop.QUEST, m.draft, v))
        assertEquals(HomeLayout.CardDock.FOOT_MAP, m.draft.card)
        m.menuTouch(0, 0, HomeWidgetMenus.rows(EditStop.QUEST, m.draft, v)); m.menuTouch(0, 0, HomeWidgetMenus.rows(EditStop.QUEST, m.draft, v))
        assertEquals(HomeLayout.CardDock.ABOVE_MAP, m.draft.card)
        m.menuTouch(0, 0, HomeWidgetMenus.rows(EditStop.QUEST, m.draft, v))
        assertEquals("the first place: nothing moves", HomeLayout.CardDock.ABOVE_MAP, m.draft.card)
        // every place is one step from the last, in CARD_STEPS' order (the party list on)
        val seen = ArrayList<HomeLayout.CardDock>()
        val w = HomeEditModel(classic.copy(card = HomeLayout.CardDock.ABOVE_MAP), EditStop.QUEST)
        w.press("PAD3")
        repeat(HomeWidgetMenus.CARD_STEPS.size) { seen += w.draft.card; if (w.draft.card != HomeLayout.CardDock.OFF) w.menuTouch(0, 1, HomeWidgetMenus.rows(EditStop.QUEST, w.draft, v)) }
        assertEquals(HomeWidgetMenus.CARD_STEPS, seen)
        m.menuTouch(1, 2, HomeWidgetMenus.rows(EditStop.QUEST, m.draft, v)); assertEquals(HomeLayout.ModSize.L, m.draft.cardSize)
        // the chat off: its places stepped over (Above map -> On map -> Map foot -> Over party)
        val c = HomeEditModel(classic.copy(chatOff = true, card = HomeLayout.CardDock.FOOT_MAP), EditStop.QUEST)
        c.press("PAD3")
        c.menuTouch(0, 1, HomeWidgetMenus.rows(EditStop.QUEST, c.draft, v))
        assertEquals(HomeLayout.CardDock.ABOVE_PARTY, c.draft.card)
    }

    @Test fun buffsAreGrabbedOnTheMapAndCarriedOutAndBack() {
        // the pad: A on the map's rows, Up = the map's foot, Up = the chat's top line, Up = the line under your row, Up = the trash
        val m = HomeEditModel(classic, EditStop.BUFFS)
        m.press("PAD1"); assertEquals(EditStop.BUFFS, m.lifted)
        m.press("PADDUP"); assertEquals(HomeLayout.ModDock.FOOT_MAP, m.draft.buffsDock)
        m.press("PADDUP"); assertEquals(HomeLayout.ModDock.IN_CHAT, m.draft.buffsDock)
        m.press("PADDUP"); assertEquals(HomeLayout.ModDock.IN_PARTY, m.draft.buffsDock)
        m.press("PADDDOWN"); m.press("PADDDOWN"); m.press("PADDDOWN")
        assertEquals("Down at the ladder's foot: back on the map", HomeLayout.ModDock.ON_MAP, m.draft.buffsDock)
        assertEquals("on the map = no Mod (the record as Classic's)", classic, m.draft)
        m.press("PADDLEFT"); assertEquals("Left: the chat's foot", HomeLayout.ModDock.FOOT_CHAT, m.draft.buffsDock)
        m.press("PAD1")
        // a finger: from the chat's foot back onto the map, then out into the party list
        val st = rest.copy(party = party3)
        val k = HomeEditModel(classic, EditStop.CHAT)
        val map = S.places(classic, st).boxes.getValue(HomePart.MAP)
        val chat = S.places(classic, st).boxes.getValue(HomePart.CHAT)
        k.dragTo(EditStop.BUFFS, chat.cx, chat.b - 30f); assertEquals(HomeLayout.ModDock.FOOT_CHAT, k.draft.buffsDock)
        k.dragTo(EditStop.BUFFS, map.cx, map.t + 120f); assertEquals(HomeLayout.ModDock.ON_MAP, k.draft.buffsDock)
        val p = S.places(k.page, st).boxes.getValue(HomePart.PARTY)
        k.dragTo(EditStop.BUFFS, p.cx, (p.t + p.b) / 2f); assertEquals(HomeLayout.ModDock.IN_PARTY, k.draft.buffsDock)
        // the trash: off Home, the map with no rows; "+" lists it then, and brings it back on the map
        k.remove(EditStop.BUFFS)
        assertNull(k.draft.buffsDock); assertTrue(k.picker.any { it.stop == EditStop.BUFFS })
        assertFalse(HomeModules.onHome(EditStop.BUFFS, k.page))
        k.pick(EditStop.BUFFS)
        assertEquals(HomeLayout.ModDock.ON_MAP, k.draft.buffsDock)
        assertTrue(k.picker.none { it.stop == EditStop.BUFFS })
    }

    @Test fun buffsPlacesAreEachTabsOwn() {
        val m = HomeEditModel(classic, EditStop.BUFFS)
        m.press("PAD1", "PADDLEFT", "PAD1")
        assertEquals(HomeLayout.ModDock.FOOT_CHAT, m.draft.forTab(HomeTab.OUT).buffsDock)
        m.tabTo(HomeTab.COMBAT)
        assertEquals("In combat keeps its own (the map's)", HomeLayout.ModDock.ON_MAP, m.page.buffsDock)
        m.startOn(EditStop.QUEST, lift = false); m.press("PAD4")
        assertEquals(HomeLayout.ModSize.L, m.page.cardSize)
        assertNull(m.draft.forTab(HomeTab.OUT).cardSize)
    }
}
