package com.jrees.wowcompanion

import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * SINGLE SCREEN MODE'S VISION, BUILT (docs/SINGLE_SCREEN_VISION.md; the user's picks 2026-12-01), the pure halves: the arrangement
 * (SinglePlayLayout.plan with the vision: the clusters, the swirl hub, no row, no cast button; In combat: Hide followed), the shift (the
 * clusters fade, nothing slides), the dims (SingleLook), the Wings' fade code (PadMapModel), the editor's three text steps
 * (SingleEditModel), the saved layout's one migration (SingleLayout.migrate) and two screens untouched (the flag off: exactly as before).
 */
class SingleVisionBuildTest {
    @Before fun up() { SingleLayout.reset(); SingleVision.on = false }
    @After fun down() { SingleLayout.reset(); SingleVision.on = false }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)
    /** round 1's approved layout (the baked default up to round 2: SingleRound2ShotsTest checks the asset now) */
    private fun baked(): SingleLayout.Doc = SingleLayout.parse(docFile("docs/single_vision_layout.json").readText())!!

    @Test fun theVisionsArrangementHasTheClustersAndTheSwirlHub() {
        for (arr in Arr.values()) {
            val p = SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true)
            assertEquals("$arr left cluster", SingleVision.CLUSTER_L, p.cast)
            assertEquals("$arr right cluster", SingleVision.CLUSTER_R, p.castR)
            assertEquals("$arr swirl hub", SingleVision.SWIRL_BOX, p.btnR)
            assertNull("$arr no home row", p.row)
            assertNull("$arr no cast button", p.btnL)
            // no bar set up: no clusters; In combat: Hide in a fight: no clusters, the swirl stays
            val none = SinglePlayLayout.plan(arr, partyMode = true, castBtn = false, vision = true)
            assertNull(none.cast); assertNull(none.castR); assertEquals(SingleVision.SWIRL_BOX, none.btnR)
            val hid = SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true, castHidden = true)
            assertNull(hid.cast); assertNull(hid.castR)
        }
        // a wider screen: the clusters keep their corners, the swirl the middle
        val wide = SinglePlayLayout.plan(Arr.OUT, partyMode = false, w = 2400, h = 1080, vision = true)
        assertEquals(2400 - 16, wide.castR!!.r)
        assertEquals(1200, (wide.btnR!!.l + wide.btnR!!.r) / 2)
    }

    @Test fun twoScreensAndTheShippedRuleAreUntouched() {
        for (arr in Arr.values()) {
            val off = SinglePlayLayout.plan(arr, partyMode = false, castH = 120, castBtn = true)
            assertNull("no right cluster without the vision", off.castR)
            assertEquals("the shipped corner button", Box(16, 1080 - SinglePlayLayout.BTN_FOOT - 72, 88, 1080 - SinglePlayLayout.BTN_FOOT), off.btnL)
        }
        assertEquals(SinglePlayLayout.SLIDES, SinglePlayLayout.slides(vision = false))
        assertTrue("the vision: nothing slides", SinglePlayLayout.slides(vision = true).isEmpty())
        for (i in listOf(SingleLook.In(room = "BAGS"), SingleLook.In(menuRow = true), SingleLook.In(glanceHub = true)))
            assertEquals("$i: the shipped dim without the vision", SingleLook.of(i), SingleLook.of(i, vision = false))
        assertEquals(SingleMenu.stageBase(), SingleMenu.stage(r = Room.BAGS))
    }

    @Test fun theClustersFadeWhereTheyStandNothingSlides() {
        SingleVision.on = true
        val from = mapOf<Piece, Box?>(Piece.CAST to SingleVision.CLUSTER_L, Piece.CAST_R to SingleVision.CLUSTER_R)
        val to = mapOf<Piece, Box?>(Piece.CAST to null, Piece.CAST_R to null)
        val glides = SinglePlayLayout.steps(from, to, Arr.IN).filterIsInstance<SinglePlayLayout.Step.Glide>()
        assertEquals(2, glides.size)
        for (g in glides) { assertEquals("fades out where it stands", null, g.to); assertTrue(g.from == SingleVision.CLUSTER_L || g.from == SingleVision.CLUSTER_R) }
    }

    @Test fun theDimsAreTheUsersAndThereIsNoBlur() {
        assertEquals(0.30f, SingleLook.of(SingleLook.In(menuRow = true), vision = true).dim, 0f)
        assertEquals(0.40f, SingleLook.of(SingleLook.In(room = "SPELLBOOK"), vision = true).dim, 0f)     // (Bags is a pod since step 3: 0.12)
        assertEquals(0.40f, SingleLook.of(SingleLook.In(glanceHub = true, menuHome = true), vision = true).dim, 0f)
        // what is not the DS menu keeps its own (an NPC window, the pause wheel over nothing, a quick wheel)
        assertEquals(SingleLook.DIM_PANEL, SingleLook.of(SingleLook.In(npc = true), vision = true).dim, 0f)
        assertEquals(SingleLook.DIM_QUICK, SingleLook.of(SingleLook.In(quick = true), vision = true).dim, 0f)
        assertEquals(0.30f, SingleVision.controllerAlpha(SingleVision.State.HOME_MENU), 0f)
        assertEquals(0.18f, SingleVision.controllerAlpha(SingleVision.State.ROOM), 0f)
        assertEquals(180L, SingleVision.DIM_MS)
        assertEquals(1f, SingleVision.backScale(1f), 0f)
        assertEquals(SingleVision.BACK_SCALE, SingleVision.backScale(0.30f), 1e-6f)
        assertEquals(SingleVision.BACK_SCALE, SingleVision.backScale(0.18f), 1e-6f)
    }

    @Test fun theWingsFadeOnPage4Code28() {
        assertEquals(28, PadMapModel.P4_WINGS_FADE)
        assertTrue(PadMapModel.P4_WINGS_FADE in SingleVision.WINGS_FADE_FREE)
        assertEquals(PadMapModel.page4(28) + (PadMapModel.ROW_PADTAB to 1), PadMapModel.wingsFadeCells(true))
        assertEquals(PadMapModel.page4(28) + (PadMapModel.ROW_PADTAB to 0), PadMapModel.wingsFadeCells(false))
        // apart from every other page-4 code
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals("no page-4 code used twice", all.size, all.toSet().size)
        val d = PadMapModel.parse(org.json.JSONObject("""{"type":"padmap","v":"m215","m":{"page":1,"sets":[],"dpad":{"on":true,"ss":1,"mu":1}}}"""))!!
        assertEquals(true, d.dpad?.mu)
        val old = PadMapModel.parse(org.json.JSONObject("""{"type":"padmap","v":"m214","m":{"page":1,"sets":[],"dpad":{"on":true,"ss":1}}}"""))!!
        assertNull("an older add-on: no word", old.dpad?.mu)
    }

    @Test fun theEditorsTextIsThreeStepsAndItsRowHasNoTextButtons() {
        SingleVision.on = true
        val d = baked()
        val m = SingleEditModel(d, { emptyMap() })
        assertFalse(Part.BTN_L in m.parts); assertFalse(Part.ROW in m.parts); assertTrue(Part.CAST_R in m.parts)
        assertEquals(listOf(SingleEditModel.Btn.SHOW, SingleEditModel.Btn.SNAP, SingleEditModel.Btn.RESET, SingleEditModel.Btn.EXPORT,
            SingleEditModel.Btn.CANCEL, SingleEditModel.Btn.SAVE), m.btns)
        m.select(Part.QUEST)
        assertEquals(26, m.textPx(Part.QUEST))
        m.textStep(1); assertEquals(30, m.textPx(Part.QUEST))
        m.textStep(1); assertEquals("held at Large", 30, m.textPx(Part.QUEST))
        m.textTo(SingleVision.TextStep.SMALL); assertEquals(22, m.textPx(Part.QUEST))
        m.select(Part.MAP)
        assertTrue("no text on the map", m.textStep(1).isEmpty())
        // two screens' editor (no vision): every piece, every button, one px a press
        SingleVision.on = false
        val m2 = SingleEditModel(d, { emptyMap() })
        assertEquals(SingleEditModel.Btn.values().toList(), m2.btns)
        m2.select(Part.CHAT); m2.textStep(1); assertEquals(27, m2.textPx(Part.CHAT))
    }

    /** the user's 1549 layout's numbers (its boxes and text sizes only) moved onto the vision once */
    @Test fun aSavedLayoutMovesOntoTheVisionOnce() {
        val saved = SingleLayout.parse("""{"v":1,"home":{"map":{"box":[1536,16,368,320]},"quest":{"box":[1536,328,368,200],"text":0.885},
            "chat":{"box":[16,696,376,264],"text":0.923},"party":{"box":[16,16,440,140],"text":1},"row":{"box":[408,1016,1096,48]},
            "cast":{"box":[16,784,320,280]},"btn_l":{"box":[16,992,72,72]},"btn_r":{"box":[904,952,112,112]},
            "wings":{"spread":-128,"lift":-88,"scale":1}},
            "combat":{"map":{"box":[1576,16,328,272]},"quest":{"box":[1568,288,336,88],"text":0.808},"chat":{"box":[16,600,328,168],"text":0.846},
            "cast":{"box":[16,832,264,232]},"btn_r":{"box":[920,992,72,72]},"wings":{"spread":0,"lift":0,"scale":1}}}""")!!
        val b = baked()
        val m = SingleLayout.migrate(saved, b)
        for (t in Tab.values()) {
            val l = m.of(t)
            assertEquals("$t the left cluster", SingleVision.CLUSTER_L, l.item(Part.CAST).box)
            assertEquals("$t the right cluster", SingleVision.CLUSTER_R, l.item(Part.CAST_R).box)
            assertEquals("$t the swirl hub", SingleVision.SWIRL_BOX, l.item(Part.BTN_R).box)
            assertTrue("$t no cast button", l.item(Part.BTN_L).hidden)
            assertTrue("$t no home row", l.item(Part.ROW).hidden)
            SingleLayout.live = m
            for (p in listOf(Part.CHAT, Part.QUEST, Part.PARTY))
                assertTrue("$t $p on a step: ${SingleLayout.textPx(p, t)}", SingleVision.SIZES.any { kotlin.math.abs(it - SingleLayout.textPx(p, t)) < 0.01f })
            SingleLayout.live = SingleLayout.Doc()
        }
        // the player's own pieces kept: his map, his Wings; his chat (its foot at 960, into the left cluster) takes the default's place,
        // its 24 px text Medium 26 (halfway goes up); his combat chat (its foot at 768) stays his
        assertEquals(Box(1536, 16, 1904, 336), m.home.item(Part.MAP).box)
        assertEquals(b.home.item(Part.CHAT).box, m.home.item(Part.CHAT).box)
        assertEquals(Box(16, 600, 344, 768), m.combat.item(Part.CHAT).box)
        assertEquals(26f, m.home.item(Part.CHAT).text * SingleType.BODY, 0.01f)
        assertEquals(22f, m.combat.item(Part.QUEST).text * SingleType.BODY, 0.01f)
        assertEquals(-88, m.home.wings.lift)
        // once: the same again changes nothing
        assertEquals(SingleLayout.toJson(m).toString(), SingleLayout.toJson(SingleLayout.migrate(m, b)).toString())
    }
}
