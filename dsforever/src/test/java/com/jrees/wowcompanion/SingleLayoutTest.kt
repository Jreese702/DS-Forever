package com.jrees.wowcompanion

import com.jrees.wowcompanion.SingleLayout.Doc
import com.jrees.wowcompanion.SingleLayout.Item
import com.jrees.wowcompanion.SingleLayout.Layout
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SingleLayout.Wings
import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * SINGLE SCREEN MODE'S LAYOUT (SingleLayout; the user, 2026-11-30: "give me a home layout and combat layout to configure by hand"): the
 * file (save / load / the export / the baked default read back), Reset per layout, the snap grid, the docks' arrangement with the layout
 * laid over it (every dock piece honours its box and its hide), the hint plate's / the breath bar's / the DS menu's places, the text
 * sizes, and the Wings' wire (Book b91's codes, PadMap m210's `wp`). Pure.
 */
class SingleLayoutTest {
    @Before fun up() = SingleLayout.reset()
    @After fun down() = SingleLayout.reset()

    private val chatBox = Box(40, 300, 520, 700)
    private val doc = Doc(
        home = Layout(mapOf(Part.CHAT to Item(chatBox, 1.25f), Part.MAP to Item(hidden = true), Part.HINT to Item(Box(600, 120, 1320, 192), 1.5f)),
            Wings(spread = 32, lift = 16, scale = 0.9f)),
        combat = Layout(mapOf(Part.PARTY to Item(Box(16, 80, 456, 400), 0.8f), Part.MENU to Item(Box(100, 40, 1820, 780), 1.2f)), Wings(scale = 1.1f)))

    // ---------------------------------------------------------------- the file

    @Test fun theFileRoundTrips() {
        val back = SingleLayout.parse(SingleLayout.toJson(doc).toString())
        assertEquals(doc.home.items, back!!.home.items)
        assertEquals(doc.combat.items, back.combat.items)
        assertEquals(doc.home.wings.wire().toList(), back.home.wings.wire().toList())
        assertEquals(doc.combat.wings.wire().toList(), back.combat.wings.wire().toList())
    }

    @Test fun theFileSaysBoxesAsXYWHInScreenPxAndTheTextAsPx() {
        val j = SingleLayout.toJson(doc)
        assertEquals(1, j.getInt("v"))
        val chat = j.getJSONObject("home").getJSONObject("chat")
        assertEquals("[40,300,480,400]", chat.getJSONArray("box").toString())
        assertEquals(Math.round(SingleType.BODY * 1.25f), chat.getInt("px"))
        assertTrue(j.getJSONObject("home").getJSONObject("map").getBoolean("hidden"))
        assertEquals(32, j.getJSONObject("home").getJSONObject("wings").getInt("spread"))
    }

    @Test fun theExportCarriesTheRulesBoxesAsRuleOnlyAndReadsThemBackAsTheRule() {
        val full = mapOf(Tab.HOME to mapOf(Part.QUEST to Box(1584, 344, 1904, 664), Part.CHAT to Box(1, 1, 99, 99)))
        val j = SingleLayout.toJson(doc, full)
        val q = j.getJSONObject("home").getJSONObject("quest")
        assertTrue("a rule-placed piece is marked", q.getBoolean("rule"))
        // the pinned chat keeps ITS box, never the rule's
        assertEquals("[40,300,480,400]", j.getJSONObject("home").getJSONObject("chat").getJSONArray("box").toString())
        val back = SingleLayout.parse(j.toString())!!
        assertNull("the rule's box is not pinned on import", back.home.item(Part.QUEST).box)
        assertEquals(chatBox, back.home.item(Part.CHAT).box)
    }

    @Test fun aBrokenOrForeignFileIsNotALayout() {
        assertNull(SingleLayout.parse(null))
        assertNull(SingleLayout.parse(""))
        assertNull(SingleLayout.parse("{not json"))
        assertNull(SingleLayout.parse("""{"v":1}"""))
        // out-of-range values are kept on the screen and in range
        val d = SingleLayout.parse("""{"home":{"chat":{"box":[1800,1000,400,300],"text":9}},"combat":{}}""")!!
        val b = d.home.item(Part.CHAT).box!!
        assertTrue(b.r <= 1920 && b.b <= 1080)
        assertEquals(SingleLayout.TEXT_MAX, d.home.item(Part.CHAT).text, 0f)
    }

    @Test fun theBakedDefaultIsWhatResetGoesBackTo() {
        SingleLayout.baked = SingleLayout.parse(SingleLayout.toJson(doc).toString())!!
        val mine = Doc(home = Layout(mapOf(Part.CHAT to Item(Box(0, 0, 100, 100)))), combat = Layout(mapOf(Part.ROW to Item(hidden = true))))
        val r = SingleLayout.reset(mine, Tab.HOME)
        assertEquals("Home layout back to the baked one", doc.home.items, r.home.items)
        assertEquals("Combat layout untouched", mine.combat, r.combat)
        // no baked file: the rule alone
        SingleLayout.baked = Doc()
        assertTrue(SingleLayout.reset(mine, Tab.COMBAT).combat.items.isEmpty())
    }

    @Test fun theAssetPathAndTheExportNameAreTheOnesTheBakeUses() {
        assertEquals("companion/single_layout_default.json", SingleLayout.ASSET)
        assertEquals("ds_forever_single_layout.json", SingleLayout.EXPORT_NAME)
    }

    // ---------------------------------------------------------------- the snap

    @Test fun theSnapPutsEdgesOnTheGridAndSixteenFromTheScreensEdges() {
        assertEquals(16, SingleLayout.snapEdge(3, 0, 1920))
        assertEquals(16, SingleLayout.snapEdge(19, 0, 1920))
        assertEquals(24, SingleLayout.snapEdge(21, 0, 1920))
        assertEquals(1904, SingleLayout.snapEdge(1915, 0, 1920))
        assertEquals(304, SingleLayout.snapEdge(301, 0, 1920))
        assertEquals(312, SingleLayout.snapEdge(309, 0, 1920))
        val s = SingleLayout.snap(Box(5, 203, 461, 547))
        assertEquals(Box(16, 200, 464, 544), s)
        for (v in listOf(s.l, s.t, s.r, s.b)) assertEquals(0, v % SingleLayout.SNAP)
        // a move keeps the size
        val m = SingleLayout.snapMove(Box(101, 97, 421, 417))
        assertEquals(320, m.w); assertEquals(320, m.h)
        assertEquals(0, m.l % 8); assertEquals(0, m.t % 8)
        // near the right edge: the right edge goes onto 16 from it
        assertEquals(1904, SingleLayout.snapMove(Box(1580, 20, 1900, 340)).r)
    }

    @Test fun clampKeepsAPieceOnTheScreenAndAtLeastTheLeast() {
        val c = SingleLayout.clamp(Box(-50, 1060, 10, 1100))
        assertTrue(c.l >= 0 && c.t >= 0 && c.r <= 1920 && c.b <= 1080)
        assertTrue(c.w >= SingleLayout.MIN_W && c.h >= SingleLayout.MIN_H)
    }

    // ---------------------------------------------------------------- every piece honours the layout

    @Test fun everyDockPieceTakesItsBoxFromTheLayoutAndTheRuleStillSaysWhetherItShows() {
        // (the vision's right cluster given a rule box too: every dock piece has one here)
        val rule = SinglePlayLayout.plan(Arr.OUT, true, questH = 200, castH = 120, rowAsk = true).copy(castR = SingleVision.CLUSTER_R)
        var i = 0
        for (part in Part.values()) {
            val piece = part.dock ?: continue
            val b = Box(100 + i * 10, 100 + i * 10, 400 + i * 10, 300 + i * 10); i++
            SingleLayout.live = Doc(home = Layout(mapOf(part to Item(b))))
            val p = SingleLayout.apply(rule, 1920, 1080)
            assertEquals("$part honours its box", b, p.box(piece))
            // every other piece stays the rule's
            for (o in Piece.values()) if (o != piece && o != Piece.TALK) assertEquals("$o untouched by $part", rule.box(o), p.box(o))
        }
        // a piece the rule leaves out now (no Party mode) stays out even with a box
        val solo = SinglePlayLayout.plan(Arr.OUT, false)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.PARTY to Item(Box(0, 0, 300, 300)))))
        assertNull(SingleLayout.apply(solo, 1920, 1080).party)
    }

    @Test fun aHiddenPieceGoesInItsLayoutOnly() {
        val rule = SinglePlayLayout.plan(Arr.OUT, true, questH = 200)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.QUEST to Item(hidden = true), Part.MAP to Item(hidden = true))))
        assertNull(SingleLayout.apply(rule, 1920, 1080).quest)
        assertEquals(setOf(Piece.QUEST, Piece.MAP), SingleLayout.hiddenDocks(Tab.HOME))
        assertTrue(SingleLayout.hiddenDocks(Tab.COMBAT).isEmpty())
        val fight = SinglePlayLayout.plan(Arr.IN, true, questH = 60)
        assertNotNull("the Combat layout keeps it", SingleLayout.apply(fight, 1920, 1080).quest)
    }

    @Test fun theDocksTakeTheLayoutOfTheirOwnArrangementOrTheEditorsTab() {
        val hb = Box(16, 16, 336, 336); val cb = Box(1500, 600, 1900, 900)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.MAP to Item(hb))), combat = Layout(mapOf(Part.MAP to Item(cb))))
        assertEquals(hb, SingleLayout.apply(SinglePlayLayout.plan(Arr.OUT, false), 1920, 1080).map)
        assertEquals(cb, SingleLayout.apply(SinglePlayLayout.plan(Arr.IN, false), 1920, 1080).map)
        // the editor's Combat tab out of a fight: the out-of-combat arrangement shows the Combat layout's boxes
        SingleLayout.preview = Tab.COMBAT
        assertEquals(cb, SingleLayout.apply(SinglePlayLayout.plan(Arr.OUT, false), 1920, 1080).map)
        // the editor's draft over the saved layout
        SingleLayout.draft = Doc(combat = Layout(mapOf(Part.MAP to Item(Box(0, 0, 200, 200)))))
        assertEquals(Box(0, 0, 200, 200), SingleLayout.apply(SinglePlayLayout.plan(Arr.IN, false), 1920, 1080).map)
    }

    @Test fun aSmallerScreenScalesTheLayoutsBoxes() {
        SingleLayout.live = Doc(home = Layout(mapOf(Part.CHAT to Item(Box(0, 540, 960, 1080)))))
        val p = SingleLayout.apply(SinglePlayLayout.plan(Arr.OUT, false, w = 1280, h = 720), 1280, 720)
        assertEquals(Box(0, 360, 640, 720), p.chat)
    }

    @Test fun theRowsDrawnScaleIsItsBoxsHeight() {
        val rule = SinglePlayLayout.plan(Arr.OUT, false)
        assertEquals(SinglePlayLayout.ROW_K, SingleLayout.rowScale(rule.row!!), 0f)
        assertEquals(1f, SingleLayout.rowScale(Box(0, 0, 1240, SinglePlayLayout.ROW_SRC_H)), 0.001f)
    }

    @Test fun theHintPlateHonoursItsBoxItsHideAndItsWordsHeight() {
        assertEquals(Box(640, 216, 1280, 288), SingleLayout.hintBox(1920, 1080, 72))
        SingleLayout.live = doc
        val b = SingleLayout.hintBox(1920, 1080, 72)!!
        assertEquals(Box(600, 120, 1320, 192), b)
        assertEquals("two lines grow it", 120 + 104, SingleLayout.hintBox(1920, 1080, 104)!!.b)
        assertEquals(1.5f, SingleLayout.text(Part.HINT, Tab.HOME), 0f)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.HINT to Item(hidden = true))))
        assertNull(SingleLayout.hintBox(1920, 1080, 72))
    }

    @Test fun theBreathBarHonoursItsBoxItsBarHeightAndItsHide() {
        val rule = Box(810, 760, 1110, 786)
        val (r0, u0) = SingleLayout.breathBox(rule, 1, 1920, 1080)!!
        assertEquals(rule, r0); assertEquals(1f, u0, 0f)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.BREATH to Item(Box(100, 200, 500, 252), 1.4f))))
        val (r, u) = SingleLayout.breathBox(rule, 2, 1920, 1080)!!
        assertEquals(2f, u, 0.001f)
        assertEquals(Box(100, 200, 500, 200 + Math.round((2 * 26f + 4f) * 2f)), r)
        assertEquals(1.4f, SingleLayout.text(Part.BREATH), 0f)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.BREATH to Item(hidden = true))))
        assertNull(SingleLayout.breathBox(rule, 1, 1920, 1080))
    }

    @Test fun theDsMenusStageAndItsLabelsHonourTheLayout() {
        assertEquals(SingleMenu.STAGE, SingleMenu.stageBase())
        SingleLayout.live = doc
        SingleLayout.now = Tab.COMBAT
        assertEquals(SingleMenu.Box(100f, 40f, 1820f, 780f), SingleMenu.stageBase())
        assertEquals(SingleMenu.Box(100f, 40f, 1820f, 780f), SingleMenu.stage())
        assertEquals(SingleType.TITLE * 1.2f, SingleMenu.label(SingleType.TITLE), 0.001f)
        SingleLayout.now = Tab.HOME
        assertEquals(SingleMenu.STAGE, SingleMenu.stageBase())
    }

    @Test fun everyTextPieceReadsItsSizeFromTheLayoutInTheLayoutShownNow() {
        SingleLayout.live = Doc(home = Layout(Part.values().filter { it.hasText }.associateWith { Item(text = 1.5f) }),
            combat = Layout(Part.values().filter { it.hasText }.associateWith { Item(text = 0.75f) }))
        for (p in Part.values().filter { it.hasText }) {
            SingleLayout.now = Tab.HOME
            assertEquals("$p home", p.base!! * 1.5f, SingleLayout.textPx(p), 0.001f)
            SingleLayout.now = Tab.COMBAT
            assertEquals("$p combat", p.base!! * 0.75f, SingleLayout.textPx(p), 0.001f)
        }
        // the pieces with text: the chat, the party list, the quest card, the hint plate, the breath bar's label, the DS menu's labels
        assertEquals(setOf(Part.CHAT, Part.PARTY, Part.QUEST, Part.HINT, Part.BREATH, Part.MENU), Part.values().filter { it.hasText }.toSet())
    }

    // ---------------------------------------------------------------- the Wings

    @Test fun theWingsWireIsSixValuesTwentyAtTheAddonsOwnPlace() {
        assertEquals(List(6) { 20 }, SingleLayout.wingsWire(Doc()).toList())
        val w = SingleLayout.wingsWire(doc).toList()
        assertEquals(listOf(22, 22, 16, 20, 20, 24), w)
        assertEquals(Wings(32, 16, 0.9f).wire().toList(), Wings.fromWire(w.take(3).toIntArray()).wire().toList())
        // out of range: clamped to the wire's 0..39
        assertEquals(39, Wings(spread = 10_000).wire()[0])
        assertEquals(0, Wings(scale = 0f).wire()[2])
    }

    @Test fun theWingsSendOneValueAtATimeUntilTheAddonSaysThemAll() {
        val want = SingleLayout.wingsWire(doc)
        assertNull("an older add-on: nothing", SingleLayout.wingsNext(want, null))
        assertEquals(0, SingleLayout.wingsNext(want, List(6) { 20 }))
        assertEquals(2, SingleLayout.wingsNext(want, listOf(22, 22, 20, 20, 20, 20)))
        assertEquals(5, SingleLayout.wingsNext(want, listOf(22, 22, 16, 20, 20, 20)))
        assertNull(SingleLayout.wingsNext(want, want.toList()))
    }

    @Test fun theWingsCellsAreTheFourthPagesPickThenTheValue() {
        val c = SingleLayout.wingsCells(2, 16)
        assertEquals(PadMapModel.page4(PadMapModel.P4_WINGS_0 + 2) + (PadMapModel.ROW_PADTAB to 16), c)
        assertEquals(listOf(39, 38, 0, 24, 16), c.map { it.second })
        assertEquals(22..27, PadMapModel.PAGE4_CODES["single wings"])   // int/1549: were 20-25 (the radial icons took 16-21)
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals("page-4 codes apart", all.size, all.toSet().size)
    }

    @Test fun thePadmapsWpIsReadOrNull() {
        assertEquals(listOf(20, 21, 22, 23, 24, 25), PadMapModel.wingsPlace("20,21,22,23,24,25"))
        assertNull(PadMapModel.wingsPlace(""))
        assertNull(PadMapModel.wingsPlace("20,20,20"))
        assertNull(PadMapModel.wingsPlace("20,20,20,20,20,40"))
        val d = PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m214","m":{"page":1,"sets":[],"dpad":{"on":true,"ss":1,"wp":"20,20,24,20,20,20"}}}"""))!!
        assertEquals(listOf(20, 20, 24, 20, 20, 20), d.dpad!!.wp)
        val old = PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m209","m":{"page":1,"sets":[],"dpad":{"on":true,"ss":1}}}"""))!!
        assertNull(old.dpad!!.wp)
        // equal documents stay equal (the host compares them)
        val again = PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m214","m":{"page":1,"sets":[],"dpad":{"on":true,"ss":1,"wp":"20,20,24,20,20,20"}}}"""))!!
        assertEquals(d.dpad, again.dpad)
    }

    @Test fun theWingsStandInsMoveWithTheirValues() {
        val (l0, r0) = SingleLayout.wingsPreview(Tab.HOME, Wings())
        val (l1, r1) = SingleLayout.wingsPreview(Tab.HOME, Wings(spread = 32, lift = 16, scale = 1.2f))
        assertEquals((l0.l + l0.r) / 2 - 32, (l1.l + l1.r) / 2)
        assertEquals((r0.l + r0.r) / 2 + 32, (r1.l + r1.r) / 2)
        assertEquals((l0.t + l0.b) / 2 - 16, (l1.t + l1.b) / 2)
        assertTrue(l1.w > l0.w)
        assertFalse(SingleLayout.wingsPreview(Tab.COMBAT, Wings()).first == l0)
    }
}
