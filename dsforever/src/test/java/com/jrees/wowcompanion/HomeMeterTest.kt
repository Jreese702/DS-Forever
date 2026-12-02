package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HOME'S DAMAGE METER AS A HOME WIDGET (a player, 2026-11-08; DamageMeterTest has its data): the solver lays it at the foot of the
 * chat's or the map's column (HomeLayout.meter) only when Home asks for it (HomeLayoutSolver.State.meter), cutting nothing but that
 * column's own part - never another part, never a fallback, never under the column's minimum, over every page the editor can make; the
 * record carries its dock per tab (JSON written only off Under chat: a Classic record's text unchanged; Reset Home puts it back); Edit
 * Home lifts it, carries it with Left / Right and a finger, opens its menu (Place, Folded, Settings' own On / Off) and never strands the
 * cursor when it goes. Pure.
 * HOME MODULES (the owner's picks 2026-12-01): its presence is the page's ("+" adds it, the trash takes it - HomeLayout.mods), its
 * Settings tile went; a page without it lays no meter whatever Home asks.
 */
class HomeMeterTest {
    private val S = HomeLayoutSolver
    private val CARD_H = 118.75f
    private val classic = HomeLayout()
    /** the meter on the page (added from "+"), under the chat / under the map */
    private val inChat = HomeLayout().withMeterDock(HomeLayout.MeterDock.UNDER_CHAT)
    private val inMap = HomeLayout().withMeterDock(HomeLayout.MeterDock.UNDER_MAP)
    /** a whole list after a fight: its head line and five rows */
    private val TALL = DamageMeter.ONE + DamageMeter.MAX_SHOWN * DamageMeter.ROW

    // ---------------------------------------------------------------- the solver

    @Test fun noMeterAskedLaysThePageAsBefore() {
        for (l in listOf(classic, inChat, inMap)) {
            val r = S.places(l, HomeLayoutSolver.State(card = true, cardH = CARD_H))
            assertNull(r.boxes[HomePart.METER])
            assertEquals(S.places(HomeLayout(), HomeLayoutSolver.State(card = true, cardH = CARD_H)).boxes, r.boxes)
        }
        // HOME MODULES: off Home (no Mod), Home's height asks for nothing
        assertNull(S.places(classic, HomeLayoutSolver.State(card = true, cardH = CARD_H, meter = TALL)).boxes[HomePart.METER])
    }

    @Test fun underTheChatItTakesTheChatsFoot() {
        val st = HomeLayoutSolver.State(card = true, cardH = CARD_H)
        val before = S.places(inChat, st).boxes
        val after = S.places(inChat, st.copy(meter = DamageMeter.ONE)).boxes
        val chat0 = before.getValue(HomePart.CHAT)
        val m = after.getValue(HomePart.METER)
        assertEquals(HomeLayoutSolver.Box(chat0.l, chat0.b - DamageMeter.ONE, chat0.r, chat0.b), m)
        assertEquals(chat0.copy(b = m.t - 8f), after.getValue(HomePart.CHAT))
        // nothing else moved
        for ((p, b) in before) if (p != HomePart.CHAT) assertEquals(p.name, b, after[p])
    }

    @Test fun underTheMapItTakesTheMapsFootAndTheCardEndsOverIt() {
        // a card on the map as tall as the map: it ends a gap over the meter, as over a foot party list
        val st = HomeLayoutSolver.State(card = true, cardH = 900f, meter = TALL)
        val before = S.places(inMap, st.copy(meter = 0f)).boxes
        val after = S.places(inMap, st).boxes
        val map0 = before.getValue(HomePart.MAP)
        val m = after.getValue(HomePart.METER)
        assertEquals(map0.b, m.b)
        assertEquals(map0.l, m.l); assertEquals(map0.r, m.r)
        assertEquals(TALL, m.h, 0.01f)
        val map = after.getValue(HomePart.MAP)
        assertEquals(m.t - 8f, map.b, 0.01f)
        assertEquals(map, after.getValue(HomePart.AURAS))
        assertTrue(after.getValue(HomePart.QUESTS).b <= map.b)
        assertEquals(before.getValue(HomePart.CHAT), after.getValue(HomePart.CHAT))
    }

    @Test fun itTakesOnlyWhatTheColumnCanSpare() {
        assertEquals(0f, S.meterH(0f, 700f, 8f, 180f))
        assertEquals(TALL, S.meterH(TALL, 700f, 8f, 180f))
        assertEquals(400f - 8f - 180f - 1f, S.meterH(TALL, 400f, 8f, 180f))       // its rows cut to the room (whole px, a hair under)
        assertEquals(DamageMeter.ONE, S.meterH(TALL, 180f + 8f + DamageMeter.ONE + 0.5f, 8f, 180f))
        assertEquals(0f, S.meterH(TALL, 180f + 8f + DamageMeter.ONE - 1f, 8f, 180f)) // not even one line: none
        // a fight's page with the grown band and Party mode's rows: whatever is laid keeps the chat at its minimum
        val st = HomeLayoutSolver.State(takeover = true, party = HomeLayoutSolver.Party(PartyLayout.Mode.FIGHT_OFF, 5, true), meter = TALL)
        val r = S.places(classic, st).boxes
        r[HomePart.METER]?.let { assertTrue(r.getValue(HomePart.CHAT).h >= HomeLayoutRules.CHAT_MIN - 0.01f) }
    }

    @Test fun aModuleFullScreenHasNoMeter() {
        for (m in HomeModule.values()) assertNull(S.places(classic, HomeLayoutSolver.State(full = m, meter = TALL)).boxes[HomePart.METER])
    }

    /** every page the editor can make, in rest, fight, card and Party mode states, both docks, one line and a whole list: a page valid
     *  without the meter is valid with it (no overlap, inside the frame, the minimums kept), and only the meter's own column part (with
     *  the map's riders) changed */
    @Test fun everyPageStaysValidWithTheMeter() {
        val states = ArrayList<HomeLayoutSolver.State>()
        for (takeover in listOf(false, true)) for (card in listOf(0f, CARD_H)) {
            states += HomeLayoutSolver.State(takeover = takeover, card = card > 0f, cardH = card)
            states += HomeLayoutSolver.State(takeover = takeover, card = card > 0f, cardH = card,
                party = HomeLayoutSolver.Party(if (takeover) PartyLayout.Mode.FIGHT_OFF else PartyLayout.Mode.REST, 5, true), partyOn = !takeover)
        }
        val bad = ArrayList<String>()
        var laid = 0; var n = 0
        for (l0 in HomeLayoutRules.all()) for (dock in HomeLayout.MeterDock.values()) for (s0 in states) for (want in listOf(DamageMeter.ONE, TALL)) {
            val l = l0.withMeterDock(dock)
            val base = S.places(l, s0)
            if (HomeLayoutRules.problems(l, s0, base).isNotEmpty()) continue
            val s = s0.copy(meter = want)
            val r = S.places(l, s)
            n++
            val p = HomeLayoutRules.problems(l, s, r)
            if (p.isNotEmpty() && bad.size < 10) bad += "$l / $s: $p"
            val m = r.boxes[HomePart.METER] ?: continue
            laid++
            val col = if (dock == HomeLayout.MeterDock.UNDER_CHAT) HomePart.CHAT else HomePart.MAP
            val c = r.boxes.getValue(col)
            if (c.h < (if (col == HomePart.CHAT) HomeLayoutRules.CHAT_MIN else HomeLayoutRules.MAP_MIN) - 0.01f && bad.size < 10) bad += "$col under its minimum: $l / $s"
            if (m.h > want + 0.01f && bad.size < 10) bad += "taller than asked: $l / $s"
            for ((part, b) in base.boxes) {
                val mine = part == col || (col == HomePart.MAP && (part == HomePart.AURAS || part == HomePart.QUESTS))
                if (!mine && r.boxes[part] != b && bad.size < 10) bad += "$part moved: $l / $s"
            }
            if (r.f1 != base.f1 || r.f2 != base.f2 || r.f3 != base.f3 || r.castHidden != base.castHidden) bad += "a fallback moved: $l / $s"
        }
        assertTrue("checked $n, laid $laid: ${bad.joinToString("\n")}", bad.isEmpty())
        assertTrue("the meter is laid on most pages ($laid of $n)", laid > n / 2)
    }

    // ---------------------------------------------------------------- the record

    @Test fun theRecordCarriesItsDock() {
        // a Classic record's text is unchanged; the meter on the page is its module's word ("ID.DOCK.SIZE"), written and read back
        assertFalse(HomeLayoutJson.json(classic).contains("mods"))
        val j = HomeLayoutJson.json(inMap)
        assertTrue(j, j.contains("\"mods\":[\"METER.FOOT_MAP.M\"]"))
        assertEquals(inMap, HomeLayoutJson.parse(j))
        // an unknown dock: no meter (Under chat while off)
        assertNull(HomeLayoutJson.parse("""{"v":1,"mods":["METER.ON_TOP.M"]}""").mod(HomeLayout.ModId.METER))
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, HomeLayoutJson.parse("""{"v":1,"mods":["METER.ON_TOP.M"]}""").meter)
        // it names a module: a swap carries it with the chat / the map
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, inMap.swapped().meter)
        assertEquals(HomeModule.MAP, inMap.meter.column)
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, HomeLayout.MeterDock.of(HomeModule.MAP))
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, HomeLayout.MeterDock.of(HomeModule.BARS))
        // Reset Home to Classic puts it back under the chat (every tab)
        val tabs = inMap.onTab(HomeTab.COMBAT) { it.withMeterDock(HomeLayout.MeterDock.UNDER_MAP) }
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, tabs.classic().meter)
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, tabs.classic().forTab(HomeTab.COMBAT).meter)
        // (HOME MODULES: and off Home - new modules start Off Home)
        assertNull(tabs.classic().mod(HomeLayout.ModId.METER))
        assertNull(tabs.classic().forTab(HomeTab.COMBAT).mod(HomeLayout.ModId.METER))
    }

    /** EDIT TABS ("Fully separate"): each tab its own dock - a change on one never moves another; the flat keys only where they differ */
    @Test fun eachTabHasItsOwnDock() {
        val l = classic.onTab(HomeTab.COMBAT) { it.withMeterDock(HomeLayout.MeterDock.UNDER_MAP) }
        assertNull(l.forTab(HomeTab.OUT).mod(HomeLayout.ModId.METER))
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, l.forTab(HomeTab.COMBAT).meter)
        assertNull(l.forTab(HomeTab.PARTY).mod(HomeLayout.ModId.METER))
        val j = HomeLayoutJson.json(l)
        assertTrue(j, j.contains("\"c.mods\":[\"METER.FOOT_MAP.M\"]") && !j.contains("\"p.mods\"") && !j.contains("\"mods\""))
        assertEquals(l, HomeLayoutJson.parse(j))
        // the Out of combat tab moved: the In combat tab keeps its own
        val m = l.onTab(HomeTab.OUT) { it.withMeterDock(HomeLayout.MeterDock.UNDER_MAP) }
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.forTab(HomeTab.COMBAT).meter)
        val back = m.onTab(HomeTab.OUT) { it.withMeterDock(HomeLayout.MeterDock.UNDER_CHAT) }
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, back.forTab(HomeTab.COMBAT).meter)
        // the store's full form carries it (its lay-on of one session's changes)
        assertEquals(l, HomeLayoutJson.parse(HomeLayoutJson.json(l, full = true)))
    }

    // ---------------------------------------------------------------- Edit Home

    /** Home's boxes for [l] with the meter laid, as the edit view gives the cursor */
    private fun stops(l: HomeLayout): Map<EditStop, HomeLayoutSolver.Box> {
        val b = S.places(HomeLayoutRules.shown(l), HomeLayoutSolver.State(card = true, cardH = CARD_H, meter = DamageMeter.ONE)).boxes
        val out = LinkedHashMap<EditStop, HomeLayoutSolver.Box>()
        out[EditStop.CHAT] = b.getValue(HomePart.CHAT)
        out[EditStop.MAP] = b.getValue(HomePart.MAP)
        b[HomePart.QUESTS]?.let { out[EditStop.QUEST] = it }
        b[HomePart.METER]?.let { out[EditStop.METER] = it }
        return out
    }
    private fun HomeEditModel.press(vararg keys: String, v: HomeWidgetMenus.Values = HomeWidgetMenus.Values(meter = true)): List<HomeEditModel.Fx> {
        val out = ArrayList<HomeEditModel.Fx>()
        for (k in keys) out += key(k, stops(draft.forTab(tab))) { s -> HomeWidgetMenus.rows(s, page, v, tab) }
        return out
    }

    @Test fun theMeterIsAWidget() {
        assertTrue(EditStop.METER.movable && EditStop.METER.hasMenu)
        assertTrue("HOME MODULES: the trash takes it, \"+\" brings it back", EditStop.METER.removable)
        assertFalse(EditStop.METER.band || EditStop.METER.pencil)
        assertTrue(EditStop.METER in HomeEditModel.GONE_CHECKED)
        assertEquals(HomeEditMotion.METER, EditStop.METER.key)
        assertEquals("Meter", EditStop.METER.tag)
        assertEquals("Damage meter", HomeWidgetMenus.title(EditStop.METER))
    }

    @Test fun downFromTheChatReachesItAndLeftRightCarryIt() {
        val m = HomeEditModel(inChat, EditStop.CHAT)
        m.press("PADDDOWN")
        assertEquals(EditStop.METER, m.cursor)
        m.press("PAD1")
        assertEquals(EditStop.METER, m.lifted)
        // HOME MODULES: Up at its only dock - onto the trash; Down takes it back off (nothing moved)
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Trash(true)), m.press("PADDUP"))
        assertTrue(m.overTrash)
        m.press("PADDDOWN")
        assertFalse(m.overTrash)
        assertEquals("the foot only", HomeLayout.MeterDock.UNDER_CHAT, m.draft.meter)
        m.press("PADDRIGHT")
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.draft.meter)
        m.press("PADDRIGHT")
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.draft.meter)
        m.press("PAD2")                                                   // B: put back
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, m.draft.meter)
        m.press("PAD1", "PADDRIGHT", "PAD1")                              // lift, carry, drop
        assertNull(m.lifted)
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.draft.meter)
        assertTrue(m.changed)
        // with the chat on the right, Left goes to the map's column
        val r = HomeEditModel(inChat.swapped(), EditStop.METER)
        r.press("PAD1", "PADDLEFT")
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, r.draft.meter)
    }

    @Test fun itsMenu() {
        val v = HomeWidgetMenus.Values(meter = true, meterFolded = true)
        val rows = HomeWidgetMenus.rows(EditStop.METER, inMap, v)
        assertEquals(listOf(HomeEditModel.K_METER_PLACE, HomeEditModel.K_METER_FOLD, HomeEditModel.K_METER_SIZE), rows.map { it.key })
        assertEquals(listOf("Place", "Folded", "Size"), rows.map { it.label })
        assertEquals(listOf(1, 0, 1), rows.map { it.picked })
        val m = HomeEditModel(inChat, EditStop.METER)
        m.press("PAD3")
        assertEquals(EditStop.METER, m.menu)
        m.press("PADDRIGHT")                                              // Place: Map
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.draft.meter)
        m.press("PADDDOWN", "PAD1")                                       // Folded: a behaviour row (the view's own setter)
        m.press("PADDDOWN", "PADDRIGHT")                                  // HOME MODULES: Size M -> L
        assertEquals(HomeLayout.ModSize.L, m.draft.mod(HomeLayout.ModId.METER)?.size)
    }

    @Test fun aFingerCarriesItToTheColumnUnderIt() {
        val geo = object : HomeEditModel.Geo {
            override fun columns(l: HomeLayout) = S.columns(l, 1240f, 8f)
            override fun valid(l: HomeLayout) = HomeLayoutRules.valid(HomeLayoutRules.shown(l), HomeLayoutSolver.State(meter = DamageMeter.ONE))
            override val w = 1240f
        }
        val m = HomeEditModel(inChat, EditStop.CHAT)
        val box = stops(inChat).getValue(EditStop.METER)
        m.dragStart(EditStop.METER, 300f, box.t + 20f, box)
        assertEquals(EditStop.METER, m.lifted)
        m.dragMove(500f, box.t + 20f, 0L, geo)                            // short of the divider's hysteresis: no change
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, m.draft.meter)
        m.dragEnd(900f, box.t + 20f, 200L, geo)
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.draft.meter)
        assertNull(m.lifted)
    }

    @Test fun theCursorLeavesItWhenItGoes() {
        val m = HomeEditModel(inChat, EditStop.METER)
        val gone = stops(inChat) - EditStop.METER
        assertTrue(m.cursorCheck(gone))
        assertEquals(EditStop.CHAT, m.cursor)
    }

    /** HOME MODULES: no Settings tile any more - Off Home by default, "+" adds it (the owner's pick "Off Home, added from +") */
    @Test fun offHomeUntilAddedFromPlus() {
        assertTrue(BottomTiles.HOME_TILES.none { BottomTiles.NAMES[it] == "Damage meter" })
        assertFalse(HomeSettings.meterMin)
        val m = HomeEditModel(classic, EditStop.CHAT)
        assertTrue(EditStop.METER in m.removed)
        m.openPicker()
        val i = m.picker.indexOfFirst { it.stop == EditStop.METER }
        repeat(i) { m.press("PADDDOWN") }
        m.press("PAD1")
        assertEquals(HomeLayout.Mod(HomeLayout.ModId.METER, HomeLayout.ModDock.FOOT_CHAT, HomeLayout.ModSize.M), m.draft.mod(HomeLayout.ModId.METER))
        assertEquals("added lifted: the D-pad places it", EditStop.METER, m.lifted)
    }
}
