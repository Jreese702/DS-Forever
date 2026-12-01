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
 */
class HomeMeterTest {
    private val S = HomeLayoutSolver
    private val CARD_H = 118.75f
    private val classic = HomeLayout()
    private val inMap = HomeLayout(meter = HomeLayout.MeterDock.UNDER_MAP)
    /** a whole list after a fight: its head line and five rows */
    private val TALL = DamageMeter.ONE + DamageMeter.MAX_SHOWN * DamageMeter.ROW

    // ---------------------------------------------------------------- the solver

    @Test fun noMeterAskedLaysThePageAsBefore() {
        for (l in listOf(classic, inMap)) {
            val r = S.places(l, HomeLayoutSolver.State(card = true, cardH = CARD_H))
            assertNull(r.boxes[HomePart.METER])
            assertEquals(S.places(HomeLayout(), HomeLayoutSolver.State(card = true, cardH = CARD_H)).boxes, r.boxes)
        }
    }

    @Test fun underTheChatItTakesTheChatsFoot() {
        val st = HomeLayoutSolver.State(card = true, cardH = CARD_H)
        val before = S.places(classic, st).boxes
        val after = S.places(classic, st.copy(meter = DamageMeter.ONE)).boxes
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
            val l = l0.copy(meter = dock)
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
        // a Classic record's text is unchanged; Under map is written and read back
        assertFalse(HomeLayoutJson.json(classic).contains("meter"))
        val j = HomeLayoutJson.json(inMap)
        assertTrue(j.contains("\"meter\":\"UNDER_MAP\""))
        assertEquals(inMap, HomeLayoutJson.parse(j))
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, HomeLayoutJson.parse("""{"v":1,"meter":"ON_TOP"}""").meter)   // unknown: Under chat
        // it names a module: a swap carries it with the chat / the map
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, inMap.swapped().meter)
        assertEquals(HomeModule.MAP, inMap.meter.column)
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, HomeLayout.MeterDock.of(HomeModule.MAP))
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, HomeLayout.MeterDock.of(HomeModule.BARS))
        // Reset Home to Classic puts it back under the chat (every tab)
        val tabs = inMap.onTab(HomeTab.COMBAT) { it.copy(meter = HomeLayout.MeterDock.UNDER_MAP) }
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, tabs.classic().meter)
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, tabs.classic().forTab(HomeTab.COMBAT).meter)
    }

    /** EDIT TABS ("Fully separate"): each tab its own dock - a change on one never moves another; the flat keys only where they differ */
    @Test fun eachTabHasItsOwnDock() {
        val l = classic.onTab(HomeTab.COMBAT) { it.copy(meter = HomeLayout.MeterDock.UNDER_MAP) }
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, l.forTab(HomeTab.OUT).meter)
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, l.forTab(HomeTab.COMBAT).meter)
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, l.forTab(HomeTab.PARTY).meter)
        val j = HomeLayoutJson.json(l)
        assertTrue(j.contains("\"c.meter\":\"UNDER_MAP\"") && !j.contains("\"p.meter\"") && !j.contains("\"meter\""))
        assertEquals(l, HomeLayoutJson.parse(j))
        // the Out of combat tab moved: the In combat tab keeps its own
        val m = l.onTab(HomeTab.OUT) { it.copy(meter = HomeLayout.MeterDock.UNDER_MAP) }
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.forTab(HomeTab.COMBAT).meter)
        val back = m.onTab(HomeTab.OUT) { it.copy(meter = HomeLayout.MeterDock.UNDER_CHAT) }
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
        assertFalse("its presence is Settings' switch", EditStop.METER.removable)
        assertFalse(EditStop.METER.band || EditStop.METER.pencil)
        assertTrue(EditStop.METER in HomeEditModel.GONE_CHECKED)
        assertEquals(HomeEditMotion.METER, EditStop.METER.key)
        assertEquals("Meter", EditStop.METER.tag)
        assertEquals("Damage meter", HomeWidgetMenus.title(EditStop.METER))
    }

    @Test fun downFromTheChatReachesItAndLeftRightCarryIt() {
        val m = HomeEditModel(classic, EditStop.CHAT)
        m.press("PADDDOWN")
        assertEquals(EditStop.METER, m.cursor)
        m.press("PAD1")
        assertEquals(EditStop.METER, m.lifted)
        m.press("PADDUP"); m.press("PADDDOWN")
        assertEquals("the foot only: Up / Down move nothing", HomeLayout.MeterDock.UNDER_CHAT, m.draft.meter)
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
        val r = HomeEditModel(classic.swapped(), EditStop.METER)
        r.press("PAD1", "PADDLEFT")
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, r.draft.meter)
    }

    @Test fun itsMenu() {
        val v = HomeWidgetMenus.Values(meter = true, meterFolded = true)
        val rows = HomeWidgetMenus.rows(EditStop.METER, inMap, v)
        assertEquals(listOf(HomeEditModel.K_METER_PLACE, HomeEditModel.K_METER_FOLD, BottomTiles.METER), rows.map { it.key })
        assertEquals(listOf("Place", "Folded", "Damage meter"), rows.map { it.label })
        assertEquals(listOf(1, 0, 0), rows.map { it.picked })
        val m = HomeEditModel(classic, EditStop.METER)
        m.press("PAD3")
        assertEquals(EditStop.METER, m.menu)
        m.press("PADDRIGHT")                                              // Place: Map
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.draft.meter)
        m.press("PADDDOWN", "PAD1")                                       // Folded: a behaviour row (the view's own setter)
        val fx = m.press("PADDDOWN", "PADDRIGHT")                         // Damage meter: Off
        assertEquals(listOf<HomeEditModel.Fx>(HomeEditModel.Fx.Press(BottomTiles.METER, 1)), fx)
        assertNull("its menu closes with it", m.menu)
        assertEquals("the cursor never stays on a widget the next lay takes away", EditStop.CHAT, m.cursor)
    }

    @Test fun aFingerCarriesItToTheColumnUnderIt() {
        val geo = object : HomeEditModel.Geo {
            override fun columns(l: HomeLayout) = S.columns(l, 1240f, 8f)
            override fun valid(l: HomeLayout) = HomeLayoutRules.valid(HomeLayoutRules.shown(l), HomeLayoutSolver.State(meter = DamageMeter.ONE))
            override val w = 1240f
        }
        val m = HomeEditModel(classic, EditStop.CHAT)
        val box = stops(classic).getValue(EditStop.METER)
        m.dragStart(EditStop.METER, 300f, box.t + 20f, box)
        assertEquals(EditStop.METER, m.lifted)
        m.dragMove(500f, box.t + 20f, 0L, geo)                            // short of the divider's hysteresis: no change
        assertEquals(HomeLayout.MeterDock.UNDER_CHAT, m.draft.meter)
        m.dragEnd(900f, box.t + 20f, 200L, geo)
        assertEquals(HomeLayout.MeterDock.UNDER_MAP, m.draft.meter)
        assertNull(m.lifted)
    }

    @Test fun theCursorLeavesItWhenItGoes() {
        val m = HomeEditModel(classic, EditStop.METER)
        val gone = stops(classic) - EditStop.METER
        assertTrue(m.cursorCheck(gone))
        assertEquals(EditStop.CHAT, m.cursor)
    }

    /** Settings > Bottom screen > Home's tile: On / Off (off by default), the eye badge */
    @Test fun itsSettingsTile() {
        assertEquals("Damage meter", BottomTiles.NAMES[BottomTiles.METER])
        assertTrue(BottomTiles.METER in BottomTiles.HOME_TILES)
        assertEquals(BottomTiles.PETBUFFS, BottomTiles.HOME_TILES[BottomTiles.HOME_TILES.indexOf(BottomTiles.METER) - 1])
        assertFalse("off by default", HomeSettings.damageMeter)
        assertFalse(HomeSettings.meterMin)
    }
}
