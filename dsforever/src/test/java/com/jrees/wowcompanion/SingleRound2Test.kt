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
 * SINGLE SCREEN MODE, ROUND 2 (the user on test 1552, every recommended option; docs/SINGLE_SCREEN_ROUND2.md), the pure halves: the
 * arrangement (one cluster bottom right), the sheets (their boxes, what they leave out, the look and what it gives way to), the chat
 * chips' filter, the bigger row, and the saved layout's one round-2 migration.
 */
class SingleRound2Test {
    @Before fun up() { SingleLayout.reset(); SingleVision.on = false; SingleVision.round2 = false }
    @After fun down() { SingleLayout.reset(); SingleVision.on = false; SingleVision.round2 = false }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)
    private fun baked(): SingleLayout.Doc = SingleLayout.parse(docFile("companion/app/src/main/assets/companion/single_layout_default.json").readText())!!

    @Test fun oneClusterBottomRight() {
        SingleVision.round2 = true
        for (arr in Arr.values()) {
            val p = SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true)
            assertEquals(SingleVision.R2_CLUSTER_BOX, p.cast)
            assertNull("no second cluster", p.castR)
            assertEquals(SingleVision.SWIRL_BOX, p.btnR)
            assertNull(SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true, castHidden = true).cast)
        }
        // its slots: 4 squares of 96 px under the 40 px tab (one page of the bar's 8)
        val b = SingleVision.R2_CLUSTER_BOX
        assertEquals(SingleVision.R2_SLOT.toFloat(), CastStripModel.gridBox(1, 0, b.w.toFloat(), (b.h - SingleVision.R2_TAB).toFloat()).w, 0.01f)
        assertEquals(1064, b.b); assertEquals(1904, b.r)
    }

    @Test fun theSheets() {
        SingleVision.round2 = true
        val p = SinglePlayLayout.plan(Arr.OUT, partyMode = true, castBtn = true, vision = true)
        val chat = SinglePlayLayout.sheet(p, "chat")
        assertEquals(SingleVision.R2_CHAT_SHEET, chat.chat); assertEquals(SingleVision.R2_CHAT_HEAD, chat.sheet)
        val map = SinglePlayLayout.sheet(p, "map")
        assertEquals(SingleVision.R2_MAP_SHEET, map.map); assertEquals(SingleVision.R2_MAP_SIDE, map.sheet)
        assertEquals("the map sheet 16:9", 16f / 9f, SingleVision.R2_MAP_SHEET.w / SingleVision.R2_MAP_SHEET.h.toFloat(), 0.02f)
        assertFalse(SingleVision.R2_MAP_SHEET.hits(SingleVision.R2_MAP_SIDE, SingleType.GAP - 1))
        assertFalse(SingleVision.R2_CHAT_HEAD.hits(SingleVision.R2_CHAT_SHEET, SingleType.GAP - 1))
        assertEquals(Piece.values().toSet() - setOf(Piece.CHAT, Piece.SHEET, Piece.TALK), SinglePlayLayout.sheetHides("chat"))
        assertEquals(Piece.values().toSet() - setOf(Piece.MAP, Piece.SHEET, Piece.TALK), SinglePlayLayout.sheetHides("map"))
        // the look: dimmed 0.30, the docks lay it, no touch on our window; never over another window of ours, never on two screens
        val l = SingleLook.of(SingleLook.In(sheet = "map", homeSub = true), vision = true)
        assertEquals("map", l.sheet); assertEquals(SingleLook.Frame.FULL, l.frame); assertEquals("the map sheet goes with the Map pod: 0.12", SinglePod.DIM, l.dim, 0f)
        assertTrue(l.docks); assertFalse(l.touchable); assertEquals(SingleLook.Root.GONE, l.root)
        for (i in listOf(SingleLook.In(sheet = "map", npc = true), SingleLook.In(sheet = "map", menuRow = true), SingleLook.In(sheet = "map", room = "BAGS"),
            SingleLook.In(sheet = "map", pause = true), SingleLook.In(sheet = "map", quick = true)))
            assertNull("$i: not the sheet", SingleLook.of(i, vision = true).sheet)
        assertNull("two screens: no sheet", SingleLook.of(SingleLook.In(sheet = "map"), vision = false).sheet)
    }

    @Test fun theChatChips() {
        assertEquals(listOf("All", "Guild", "Party", "Whisper", "Say", "Trade"), SingleRound2.CHIPS.map { it.first })
        assertTrue(SingleRound2.chipShows(0, "loot", ""))
        assertTrue(SingleRound2.chipShows(1, "guild", "")); assertFalse(SingleRound2.chipShows(1, "say", ""))
        assertTrue(SingleRound2.chipShows(3, "whisper", "")); assertTrue(SingleRound2.chipShows(2, "raid", ""))
        assertTrue(SingleRound2.chipShows(5, "channel", "2. Trade - City")); assertFalse(SingleRound2.chipShows(5, "channel", "1. General - Elwynn"))
    }

    @Test fun theRowsButtonsAreBigger() {
        SingleVision.round2 = true
        assertEquals(SingleMenu.R2_DISC_D, SingleMenu.discD(false), 0f); assertEquals(SingleMenu.R2_DISC_ON, SingleMenu.discD(true), 0f)
        assertTrue(SingleMenu.discD(false) > SingleMenu.DISC_D && SingleMenu.iconD(false) > SingleMenu.ICON)
        val rooms = Room.values().filter { it != Room.HOME }.take(12)
        val ds = SingleMenu.discs(SingleMenu.order(rooms), rooms[2])
        for (x in ds) assertTrue("${x.room} inside the screen", x.box.l >= 0f && x.box.r <= 1920f)
        SingleVision.round2 = false
        assertEquals("round 1 as it was", SingleMenu.DISC_D, SingleMenu.discD(false), 0f)
    }

    /** a saved layout (round 1's, the vision's migration done) moves the cluster and the chat once */
    @Test fun aSavedLayoutMovesOntoRound2Once() {
        val v1 = SingleLayout.parse(docFile("docs/single_vision_layout.json").readText())!!
        val b = baked()
        val m = SingleLayout.migrateRound2(v1, b)
        for (t in Tab.values()) {
            val l = m.of(t)
            assertEquals("$t the cluster", SingleVision.R2_CLUSTER_BOX, l.item(Part.CAST).box)
            assertTrue("$t one cluster", l.item(Part.CAST_R).hidden)
            assertEquals("$t the chat", b.of(t).item(Part.CHAT), l.item(Part.CHAT))
            // the rest stays the player's
            assertEquals("$t the map", v1.of(t).item(Part.MAP), l.item(Part.MAP))
            assertEquals("$t the party list", v1.of(t).item(Part.PARTY), l.item(Part.PARTY))
        }
        assertEquals("the fight's Wings pulled in to the default's", -48, m.combat.wings.spread)
        assertEquals("Home's Wings as they were", -128, m.home.wings.spread)
        // a dock in the cluster's way takes the default's place
        val crowd = v1.with(Tab.HOME, v1.home.with(Part.QUEST, v1.home.item(Part.QUEST).copy(box = Box(1700, 700, 1900, 900))))
        assertEquals(b.home.item(Part.QUEST).box, SingleLayout.migrateRound2(crowd, b).home.item(Part.QUEST).box)
        // once: again changes nothing
        assertEquals(SingleLayout.toJson(m).toString(), SingleLayout.toJson(SingleLayout.migrateRound2(m, b)).toString())
        assertEquals(3, SingleLayout.ROUND2_V)
    }
}
