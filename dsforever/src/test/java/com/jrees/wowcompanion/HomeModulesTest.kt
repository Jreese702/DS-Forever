package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HOME MODULES, PHASE 1 (docs/HOME_MODULES_DESIGN.md; the owner on test build 1550, 2026-12-01: "maybe we should change the buffs to be
 * movable ... embedded in the party bar, or the chat bar, or even have it as its own standalone module ... to the right and left of the
 * combat bar we add a + button and a garbage can to drage modules up into if I dont want to use them"; the picks: "+ / trash" in the
 * top band's empty corners, "All except the map", Buffs in Party = "Full line under my row", Buffs in a fight = "Hidden, keep the
 * space", new modules "Off Home, added from +"). Pure: the record (mods, chatOff, partyOff - a Classic record's text unchanged), the
 * solver (the chat off, the party list off, the Buffs module's three homes, every page still valid) and Edit Home (the trash by the
 * pad and a finger, "+"'s picker, the Buffs module's ladder and sizes, the band row's walk to "+" and the trash).
 */
class HomeModulesTest {
    private val S = HomeLayoutSolver
    private val CARD_H = 118.75f
    private val classic = HomeLayout()
    private fun buffs(d: HomeLayout.ModDock, z: HomeLayout.ModSize = if (d.own) HomeLayout.ModSize.M else HomeLayout.ModSize.S) =
        classic.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, d, z))
    private val party3 = HomeLayoutSolver.Party(PartyLayout.Mode.REST, 3, false)

    // ---------------------------------------------------------------- the record

    @Test fun aClassicRecordsTextIsUnchanged() {
        val j = HomeLayoutJson.json(classic)
        assertFalse(j, j.contains("mods") || j.contains("chatOff") || j.contains("partyOff"))
        assertEquals(classic, HomeLayoutJson.parse(j))
    }

    @Test fun modsAndTheOffModulesRoundTripPerTab() {
        val l = buffs(HomeLayout.ModDock.IN_PARTY).copy(chatOff = true)
            .onTab(HomeTab.COMBAT) { it.copy(partyOff = true).withMod(HomeLayout.ModId.METER, HomeLayout.Mod(HomeLayout.ModId.METER, HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.L)) }
        val j = HomeLayoutJson.json(l)
        assertTrue(j, j.contains("\"mods\":[\"BUFFS.IN_PARTY.S\"]") && j.contains("\"chatOff\":true"))
        assertTrue(j, j.contains("\"c.partyOff\":true") && j.contains("\"c.mods\":[\"BUFFS.IN_PARTY.S\",\"METER.FOOT_MAP.L\"]"))
        assertEquals(l, HomeLayoutJson.parse(j))
        assertEquals(l, HomeLayoutJson.parse(HomeLayoutJson.json(l, full = true)))
        // each tab its own ("Fully separate"): the Out of combat tab has no meter and keeps its party list
        assertNull(l.forTab(HomeTab.OUT).mod(HomeLayout.ModId.METER)); assertFalse(l.forTab(HomeTab.OUT).partyOff)
        assertTrue(l.forTab(HomeTab.COMBAT).partyOff)
        // Reset Home to Classic: the new modules Off Home, the chat and the list back, every tab
        val c = l.classic()
        for (t in HomeTab.values()) { val p = c.forTab(t); assertTrue(p.mods.isEmpty()); assertFalse(p.chatOff || p.partyOff) }
    }

    @Test fun unknownWordsReadAsNothing() {
        val l = HomeLayoutJson.parse("""{"v":1,"mods":["BUFFS.IN_PARTY.L","NOPE.FOOT_MAP.M","BUFFS.FOOT_MAP.M","METER.IN_CHAT.S","x"]}""")
        // a line is one size (L refused), an unknown module or a dock the module may not take: dropped; one place per module
        assertTrue(l.mods.isEmpty() || l.mods.all { it.id == HomeLayout.ModId.BUFFS })
        assertEquals(listOf(HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.M)), l.mods)
        assertNull(HomeLayout.Mod.parse("METER.IN_PARTY.S"))
        assertNotNull(HomeLayout.Mod.parse("METER.FOOT_CHAT.S"))
    }

    // ---------------------------------------------------------------- the solver

    @Test fun theChatOffGivesTheMapTheWholeWidth() {
        for (s in listOf(HomeLayoutSolver.State(card = true, cardH = CARD_H), HomeLayoutSolver.State(party = party3, card = true, cardH = CARD_H))) {
            val l = classic.copy(chatOff = true, card = HomeLayout.CardDock.ABOVE_CHAT, cast = HomeLayout.CastDock.UNDER_CHAT)
            val r = S.places(l, s)
            assertNull(r.boxes[HomePart.CHAT])
            val map = r.boxes.getValue(HomePart.MAP)
            assertEquals(8f, map.l, 0.01f); assertEquals(1232f, map.r, 0.01f)
            assertEquals(HomeLayout.CardDock.ON_MAP, r.card)                         // a card above the chat goes onto the map
            assertTrue(HomeLayoutRules.problems(l, s, r).toString(), HomeLayoutRules.problems(l, s, r).isEmpty())
            s.party?.let { assertNotNull(r.boxes[HomePart.PARTY]) }
        }
    }

    @Test fun thePartyListOffLaysNoList() {
        val s = HomeLayoutSolver.State(party = party3)
        val r = S.places(classic.copy(partyOff = true), s)
        assertNull(r.boxes[HomePart.PARTY])
        assertEquals("the chat takes the list's room", S.places(classic, HomeLayoutSolver.State()).boxes[HomePart.CHAT], r.boxes[HomePart.CHAT])
    }

    @Test fun buffsAtTheChatsFootBySize() {
        val st = HomeLayoutSolver.State(card = true, cardH = CARD_H)
        val chat0 = S.places(classic, st).boxes.getValue(HomePart.CHAT)
        for (z in HomeLayout.ModSize.values()) {
            val r = S.places(buffs(HomeLayout.ModDock.FOOT_CHAT, z), st).boxes
            val b = r.getValue(HomePart.BUFFS)
            assertEquals(HomeModules.buffsH(z), b.h, 0.01f)
            assertEquals(chat0.b, b.b, 0.01f); assertEquals(chat0.l, b.l, 0.01f); assertEquals(chat0.r, b.r, 0.01f)
            assertEquals(b.t - 8f, r.getValue(HomePart.CHAT).b, 0.01f)
        }
    }

    @Test fun buffsInTheChatTakeItsTopLine() {
        val st = HomeLayoutSolver.State(card = true, cardH = CARD_H, party = party3)
        val chat0 = S.places(classic, st).boxes.getValue(HomePart.CHAT)
        val r = S.places(buffs(HomeLayout.ModDock.IN_CHAT), st).boxes
        val b = r.getValue(HomePart.BUFFS)
        assertEquals(HomeLayoutSolver.Box(chat0.l, chat0.t, chat0.r, chat0.t + HomeModules.CHAT_LINE), b)
        assertEquals(chat0.copy(t = b.b + 8f), r.getValue(HomePart.CHAT))
    }

    @Test fun buffsInThePartyListAreALineUnderYourRow() {
        val st = HomeLayoutSolver.State(party = party3)
        val p0 = S.places(classic, st).boxes.getValue(HomePart.PARTY)
        val r = S.places(buffs(HomeLayout.ModDock.IN_PARTY), st)
        val p = r.boxes.getValue(HomePart.PARTY)
        assertNull("no box of its own", r.boxes[HomePart.BUFFS])
        assertEquals("the list one line and a gap taller", p0.h + PartyLayout.LINE + PartyLayout.GAP, p.h, 0.01f)
        val m = PartyLayout.module(PartyLayout.Mode.REST, 3, top = 0f, line = PartyLayout.LINE)
        val line = m.buffs!!
        assertTrue("under your row", line.t >= m.cells[0].b && line.b <= m.cells[1].t)
        assertEquals("the well's full inner width", m.cells[1].l, line.l, 0.01f); assertEquals(m.cells[1].r, line.r, 0.01f)
        // solo: your row and the line (no other row)
        val solo = PartyLayout.module(PartyLayout.Mode.REST, 1, top = 0f, line = PartyLayout.LINE)
        assertTrue(solo.well.b >= solo.buffs!!.b + PartyLayout.IN - 0.01f)
        // the party list off: the line goes to the chat's foot (one line)
        val off = S.places(buffs(HomeLayout.ModDock.IN_PARTY).copy(partyOff = true), st).boxes
        assertEquals(HomeModules.buffsH(HomeLayout.ModSize.S), off.getValue(HomePart.BUFFS).h, 0.01f)
    }

    @Test fun buffsAndTheMeterStackAtOneFoot() {
        val l = buffs(HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.S).withMeterDock(HomeLayout.MeterDock.UNDER_MAP)
        val r = S.places(l, HomeLayoutSolver.State(meter = DamageMeter.ONE)).boxes
        val m = r.getValue(HomePart.METER); val b = r.getValue(HomePart.BUFFS); val map = r.getValue(HomePart.MAP)
        assertEquals(b.b + 8f, m.t, 0.01f); assertEquals(map.b + 8f, b.t, 0.01f)
        assertTrue(map.h >= HomeLayoutRules.MAP_MIN - 0.01f)
    }

    /** every page the editor can make with the chat off, the list off, or the Buffs module in each home stays valid (rest, fight,
     *  card and Party mode states) */
    @Test fun everyPageStaysValid() {
        val states = ArrayList<HomeLayoutSolver.State>()
        for (takeover in listOf(false, true)) for (card in listOf(0f, CARD_H)) {
            states += HomeLayoutSolver.State(takeover = takeover, card = card > 0f, cardH = card)
            states += HomeLayoutSolver.State(takeover = takeover, card = card > 0f, cardH = card,
                party = HomeLayoutSolver.Party(if (takeover) PartyLayout.Mode.FIGHT_OFF else PartyLayout.Mode.REST, 5, true), partyOn = !takeover)
        }
        val variants: List<(HomeLayout) -> HomeLayout> = listOf(
            { it.copy(chatOff = true) }, { it.copy(partyOff = true) }, { it.copy(chatOff = true, partyOff = true) },
            { it.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.IN_PARTY, HomeLayout.ModSize.S)) },
            { it.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.IN_CHAT, HomeLayout.ModSize.S)) },
            { it.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.FOOT_CHAT, HomeLayout.ModSize.L)) },
            { it.withMod(HomeLayout.ModId.BUFFS, HomeLayout.Mod(HomeLayout.ModId.BUFFS, HomeLayout.ModDock.FOOT_MAP, HomeLayout.ModSize.M)) },
        )
        val bad = ArrayList<String>()
        var n = 0
        for (l0 in HomeLayoutRules.all()) for (s in states) {
            if (HomeLayoutRules.problems(l0, s, S.places(l0, s)).isNotEmpty()) continue
            for (v in variants) {
                val l = v(l0)
                val r = S.places(l, s)
                n++
                val p = HomeLayoutRules.problems(l, s, r)
                if (p.isNotEmpty() && bad.size < 10) bad += "$l / $s: $p"
            }
        }
        assertTrue("$n pages; ${bad.joinToString("\n")}", bad.isEmpty())
        assertTrue(n > 100_000)
    }

    // ---------------------------------------------------------------- Edit Home

    private fun stops(l: HomeLayout, s: HomeLayoutSolver.State = HomeLayoutSolver.State(card = true, cardH = CARD_H, party = party3, meter = DamageMeter.ONE)):
        Map<EditStop, HomeLayoutSolver.Box> {
        val b = S.places(HomeLayoutRules.shown(l), s).boxes
        val out = LinkedHashMap<EditStop, HomeLayoutSolver.Box>()
        b[HomePart.CHAT]?.let { out[EditStop.CHAT] = it }
        out[EditStop.MAP] = b.getValue(HomePart.MAP)
        b[HomePart.QUESTS]?.let { out[EditStop.QUEST] = it }
        b[HomePart.PARTY]?.let { out[EditStop.PARTY] = it }
        b[HomePart.METER]?.let { out[EditStop.METER] = it }
        b[HomePart.BUFFS]?.let { out[EditStop.BUFFS] = it }
        b[HomePart.BAGS]?.let { out[EditStop.BAGS] = it }
        b[HomePart.STRIP]?.let { out[EditStop.CAST] = it }
        // the band's row: "+" left, the pencils, the trash right (as the view lays them)
        out[EditStop.PLUS] = HomeLayoutSolver.Box(40f, 90f, 164f, 214f)
        out[EditStop.PAD_PEN] = HomeLayoutSolver.Box(270f, 90f, 310f, 130f)
        out[EditStop.FACE_PEN] = HomeLayoutSolver.Box(920f, 90f, 960f, 130f)
        out[EditStop.TRASH] = HomeLayoutSolver.Box(1076f, 90f, 1200f, 214f)
        return out
    }
    private fun HomeEditModel.press(vararg keys: String): List<HomeEditModel.Fx> {
        val out = ArrayList<HomeEditModel.Fx>()
        for (k in keys) out += key(k, stops(draft.forTab(tab))) { s -> HomeWidgetMenus.rows(s, page, HomeWidgetMenus.Values(), tab) }
        return out
    }
    /** A lifts [s], Up until it hovers over the trash (at most 6), A drops it there */
    private fun HomeEditModel.trash(s: EditStop) {
        cursorTo(s); press("PAD1")
        assertEquals(s, lifted)
        var n = 0
        while (!overTrash && n++ < 6) press("PADDUP")
        assertTrue("$s over the trash", overTrash)
        press("PAD1")
    }
    private fun HomeEditModel.cursorTo(s: EditStop) { startOn(s, lift = false) }

    /** HOME'S BAGS WIDGET (2026-12-08): off Home by default, "+" adds it lifted at the chat's foot, Left / Right carry it, one size,
     *  laid whole at its column's foot (none under a module full screen), the trash takes it */
    @Test fun theBagsWidgetIsOffByDefaultAddedFromPlusAndLaidAtAColumnsFoot() {
        assertFalse("off Home by default", HomeModules.onHome(EditStop.BAGS, classic))
        val m = HomeEditModel(classic, EditStop.CHAT)
        assertTrue(EditStop.BAGS in m.removed)
        m.openPicker(); m.trayPick(m.picker.indexOfFirst { it.stop == EditStop.BAGS }); m.press("PAD1")
        assertEquals(EditStop.BAGS, m.lifted)
        assertEquals(HomeLayout.Mod(HomeLayout.ModId.BAGS, HomeLayout.ModDock.FOOT_CHAT), m.page.mod(HomeLayout.ModId.BAGS))
        // Left / Right: the foot of the column on that side (the map is right of the chat on Classic)
        m.press("PADDRIGHT")
        assertEquals(HomeLayout.ModDock.FOOT_MAP, m.page.mod(HomeLayout.ModId.BAGS)?.dock)
        m.press("PAD1")                                                    // drop
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Refuse(EditStop.BAGS)), m.press("PAD4"))   // Y: one size
        // the solver: its two rows whole at the map's foot, the map ending a gap over it
        val r = HomeLayoutSolver.places(m.page, HomeLayoutSolver.State())
        val b = r.boxes[HomePart.BAGS]; val map = r.boxes.getValue(HomePart.MAP)
        assertNotNull(b)
        assertEquals(HomeBags.H, b!!.h, 0.5f)
        assertTrue(map.b <= b.t)
        assertNull("none under a module full screen", HomeLayoutSolver.places(m.page, HomeLayoutSolver.State(full = HomeModule.MAP)).boxes[HomePart.BAGS])
        // the trash takes it
        m.trash(EditStop.BAGS)
        assertNull(m.draft.mod(HomeLayout.ModId.BAGS))
    }

    @Test fun thePadCarriesEveryModuleButTheMapOntoTheTrash() {
        val all = buffs(HomeLayout.ModDock.FOOT_MAP).withMeterDock(HomeLayout.MeterDock.UNDER_CHAT).copy(cast = HomeLayout.CastDock.UNDER_CHAT)
        val m = HomeEditModel(all, EditStop.CHAT)
        m.trash(EditStop.BUFFS); assertNull(m.draft.mod(HomeLayout.ModId.BUFFS))
        m.trash(EditStop.METER); assertNull(m.draft.mod(HomeLayout.ModId.METER))
        m.trash(EditStop.QUEST); assertEquals(HomeLayout.CardDock.OFF, m.draft.card)
        m.trash(EditStop.CAST); assertEquals(HomeLayout.CastDock.OFF, m.draft.cast)
        m.trash(EditStop.PARTY); assertTrue(m.draft.partyOff)
        m.trash(EditStop.CHAT); assertTrue(m.draft.chatOff)
        assertEquals(EditStop.PLUS, m.cursor)
        assertNull(m.lifted)
        // the map: Up at the top is refused (it never leaves Home)
        m.cursorTo(EditStop.MAP); m.press("PAD1")
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Refuse(EditStop.MAP)), m.press("PADDUP"))
        assertFalse(m.overTrash)
        assertFalse(EditStop.MAP.removable)
        // and everything comes back from "+": the picker lists them all as Off Home
        assertEquals(listOf(EditStop.PARTY, EditStop.CHAT, EditStop.QUEST, EditStop.CAST, EditStop.BUFFS, EditStop.METER, EditStop.BAGS, EditStop.TRACKPAD), m.removed)
        m.press("PAD2")                                                   // drop the map where it is
        for (s in m.removed.toList()) {
            m.openPicker()
            m.trayPick(m.picker.indexOfFirst { it.stop == s })
            m.press("PAD1")
            assertTrue("$s back", HomeModules.onHome(s, m.page))
            assertEquals("$s comes back lifted", s, m.lifted)
            m.press("PAD1")                                               // drop it
        }
        assertTrue(m.removed.isEmpty())
        assertFalse(m.draft.chatOff || m.draft.partyOff)
    }

    @Test fun bOrDownTakesItBackOffTheTrash() {
        val m = HomeEditModel(classic, EditStop.CHAT)
        m.press("PAD1")
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Trash(true)), m.press("PADDUP"))
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Trash(false)), m.press("PAD2"))
        assertFalse(m.overTrash)
        assertEquals("still lifted", EditStop.CHAT, m.lifted)
        assertFalse(m.draft.chatOff)
    }

    @Test fun aFingerDropsAWidgetOnTheTrash() {
        val trash = HomeLayoutSolver.Box(1076f, 90f, 1200f, 214f)
        val geo = object : HomeEditModel.Geo {
            override fun columns(l: HomeLayout) = S.columns(l, 1240f, 8f)
            override fun valid(l: HomeLayout) = true
            override val w = 1240f
            override fun trash() = trash
        }
        val l = buffs(HomeLayout.ModDock.FOOT_CHAT)
        val m = HomeEditModel(l, EditStop.CHAT)
        val box = stops(l).getValue(EditStop.BUFFS)
        m.dragStart(EditStop.BUFFS, box.cx, box.t + 10f, box)
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Trash(true)), m.dragMove(trash.cx, trash.cx.let { (trash.t + trash.b) / 2f }, 10L, geo))
        assertTrue(m.overTrash)
        m.dragEnd(trash.cx, (trash.t + trash.b) / 2f, 20L, geo)
        assertNull(m.draft.mod(HomeLayout.ModId.BUFFS))
        assertNull(m.lifted)
        // the map over the trash: nothing (it never leaves Home)
        val k = HomeEditModel(classic, EditStop.MAP)
        val mb = stops(classic).getValue(EditStop.MAP)
        k.dragStart(EditStop.MAP, mb.cx, mb.t + 10f, mb)
        k.dragMove(trash.cx, (trash.t + trash.b) / 2f, 10L, geo)
        assertFalse(k.overTrash)
        k.dragEnd(trash.cx, (trash.t + trash.b) / 2f, 20L, geo)
        assertFalse(k.draft.chatOff)
    }

    @Test fun theBuffsLadderAndItsSizes() {
        val m = HomeEditModel(buffs(HomeLayout.ModDock.FOOT_CHAT), EditStop.BUFFS)
        m.press("PAD1")
        m.press("PADDUP"); assertEquals(HomeLayout.ModDock.IN_CHAT, m.draft.mod(HomeLayout.ModId.BUFFS)?.dock)
        m.press("PADDUP"); assertEquals(HomeLayout.ModDock.IN_PARTY, m.draft.mod(HomeLayout.ModId.BUFFS)?.dock)
        assertEquals("a line is one size", HomeLayout.ModSize.S, m.draft.mod(HomeLayout.ModId.BUFFS)?.size)
        m.press("PADDUP"); assertTrue("past the top: the trash", m.overTrash)
        m.press("PADDDOWN"); m.press("PADDDOWN"); m.press("PADDDOWN")
        assertEquals(HomeLayout.ModDock.FOOT_CHAT, m.draft.mod(HomeLayout.ModId.BUFFS)?.dock)
        m.press("PADDRIGHT"); assertEquals(HomeLayout.ModDock.FOOT_MAP, m.draft.mod(HomeLayout.ModId.BUFFS)?.dock)
        m.press("PAD1")
        // Y: S -> M -> L of its own module; a line refuses
        val z0 = m.draft.mod(HomeLayout.ModId.BUFFS)!!.size
        m.press("PAD4")
        assertEquals(HomeLayout.ModSize.values()[(z0.ordinal + 1) % 3], m.draft.mod(HomeLayout.ModId.BUFFS)?.size)
        val line = HomeEditModel(buffs(HomeLayout.ModDock.IN_PARTY), EditStop.BUFFS)
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Refuse(EditStop.BUFFS)), line.press("PAD4"))
        // its menu: Place (Party / Chat top / Chat foot / Map foot) and Size
        val rows = HomeWidgetMenus.rows(EditStop.BUFFS, buffs(HomeLayout.ModDock.FOOT_MAP), HomeWidgetMenus.Values())
        assertEquals(listOf(HomeEditModel.K_BUFFS_PLACE, HomeEditModel.K_BUFFS_SIZE), rows.map { it.key })
        assertEquals(3, rows[0].picked)
    }

    @Test fun addedFromPlusBuffsComeBackOnTheMap() {
        // HOME DOCKS (the user's pick 2026-12-03: "'+' lists it only while it's off Home"): on the map from the start - not in "+"
        val m = HomeEditModel(classic, EditStop.CHAT)
        assertTrue(m.picker.none { it.stop == EditStop.BUFFS })
        m.remove(EditStop.BUFFS)
        assertTrue(m.draft.buffsOff)
        m.openPicker()
        m.trayPick(m.picker.indexOfFirst { it.stop == EditStop.BUFFS })
        m.press("PAD1")
        assertEquals("back as the map's rows", HomeLayout.ModDock.ON_MAP, m.draft.buffsDock)
        assertNull(m.draft.mod(HomeLayout.ModId.BUFFS)); assertFalse(m.draft.buffsOff)
        assertEquals(EditStop.BUFFS, m.lifted)
        // with no Party mode offered: no party list card in "+"
        val n = HomeEditModel(classic, EditStop.CHAT, partyTabShown = false)
        n.openPicker()
        assertTrue(n.picker.none { it.stop == EditStop.PARTY })
        // a module already on Home: the cursor goes to it, nothing added
        val k = HomeEditModel(classic, EditStop.MAP)
        k.openPicker(); k.trayPick(k.picker.indexOfFirst { it.stop == EditStop.CHAT }); k.press("PAD1")
        assertEquals(EditStop.CHAT, k.cursor); assertNull(k.lifted); assertNull(k.sheet)
    }

    @Test fun theBandRowWalksToPlusAndTheTrash() {
        val m = HomeEditModel(classic, EditStop.PAD_PEN)
        m.press("PADDLEFT"); assertEquals(EditStop.PLUS, m.cursor)
        m.press("PADDRIGHT"); assertEquals(EditStop.PAD_PEN, m.cursor)
        m.startOn(EditStop.FACE_PEN, false)
        m.press("PADDRIGHT"); assertEquals(EditStop.TRASH, m.cursor)
        assertTrue("A on the trash does nothing", m.press("PAD1").isEmpty())
        m.press("PADDLEFT"); assertEquals(EditStop.FACE_PEN, m.cursor)
        m.startOn(EditStop.PLUS, false)
        m.press("PAD1")
        assertEquals(HomeEditModel.Sheet.ADD, m.sheet)
        m.press("PAD2"); assertNull(m.sheet)
        assertTrue(m.plusShown)
    }
}
