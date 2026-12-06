package com.jrees.wowcompanion

import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import com.jrees.wowcompanion.SinglePod.Side
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SINGLE SCREEN MODE, THE POD FRAME (rollout step 1; the user's answers on the rooms study, 2026-12-06):
 *  - G1: the game behind a pod dimmed 0.12 (the chat sheet; the map sheet keeps its 0.30 until its own pass)
 *  - G2: per room, by content: lists and pages left, action rooms right
 *  - G3: in a fight only Bags, the Spellbook and Character open (a pick refused with a hint; ZL / ZR skip the rest)
 *  - G4: only the docks a pod covers step back (18 %, no touch); the rest stay live
 *  - Chat is the first pod: the Chat room routes to the chat sheet (a whisper and Edit filters keep the room)
 * Two screens: nothing changes (every hook is gated on single screen mode).
 */
class SinglePodTest {
    private fun src(name: String): String {
        val rel = "companion/app/src/main/java/com/jrees/wowcompanion/$name"
        return listOf(File(rel), File("../$rel"), File("../../$rel")).first { it.isFile }.readText()
    }

    @After fun reset() { SingleVision.round2 = false }

    @Test fun g1TheLightDim() {
        assertEquals(0.12f, SinglePod.DIM, 0f)
        SingleVision.round2 = true
        val chat = SingleLook.of(SingleLook.In(sheet = "chat"), vision = true)
        assertEquals("chat", chat.sheet); assertEquals(SingleLook.Frame.FULL, chat.frame); assertEquals(0.12f, chat.dim, 0f)
        assertTrue(chat.docks); assertFalse("the game keeps its touches round the pod", chat.touchable)
        // the map sheet is not a pod yet (step 2): its 0.30 as built
        assertEquals(0.30f, SingleLook.of(SingleLook.In(sheet = "map"), vision = true).dim, 0f)
        assertNull("two screens: no sheet", SingleLook.of(SingleLook.In(sheet = "chat"), vision = false).sheet)
    }

    @Test fun g2EveryRoomHasItsSide() {
        for (r in Room.values()) if (r != Room.HOME) {
            val s = SinglePod.SPECS[r]
            assertTrue("$r has a pod", s != null && s.boxes.isNotEmpty())
            for (b in s!!.boxes) assertTrue("$r: $b on the screen", b.inside(SinglePlayLayout.BASE_W, SinglePlayLayout.BASE_H))
            // never the full screen (the user's Q1): every box under half the screen
            assertTrue("$r: no full-screen stage", s.boxes.sumOf { it.area } < SinglePlayLayout.BASE_W.toLong() * SinglePlayLayout.BASE_H / 2)
        }
        val left = setOf(Room.QUESTS, Room.CONTROLLER, Room.MACROS, Room.CHAT)
        val right = setOf(Room.TALENTS, Room.PROFESSIONS, Room.GROUPFINDER, Room.SOCIAL, Room.SETTINGS, Room.CALENDAR, Room.SPELLBOOK)
        for (r in left) {
            assertEquals(r.name, Side.LEFT, SinglePod.SPECS.getValue(r).side)
            assertTrue("$r stands left", SinglePod.SPECS.getValue(r).boxes[0].l < SinglePlayLayout.BASE_W / 2 - SinglePod.SPECS.getValue(r).boxes[0].w / 2)
        }
        for (r in right) {
            assertEquals(r.name, Side.RIGHT, SinglePod.SPECS.getValue(r).side)
            assertTrue("$r stands right", SinglePod.SPECS.getValue(r).boxes[0].l > SinglePlayLayout.BASE_W / 2)
        }
        assertEquals(Side.CORNER, SinglePod.SPECS.getValue(Room.MAP).side)
        assertEquals(Side.BOTTOM_RIGHT, SinglePod.SPECS.getValue(Room.BAGS).side)
        assertEquals(Side.EDGES, SinglePod.SPECS.getValue(Room.CHARACTER).side)
        // Chat's pod is the chat sheet itself
        assertEquals(SingleVision.R2_CHAT_HEAD.union(SingleVision.R2_CHAT_SHEET), SinglePod.SPECS.getValue(Room.CHAT).boxes.single())
        assertEquals(setOf(Room.CHAT), SinglePod.LIVE)
    }

    @Test fun g3OnlyTheFightRoomsInAFight() {
        for (r in Room.values()) assertTrue("$r out of a fight", SinglePod.opensInFight(r, fight = false))
        val open = Room.values().filter { SinglePod.opensInFight(it, fight = true) }.toSet()
        assertEquals(setOf(Room.HOME, Room.BAGS, Room.SPELLBOOK, Room.CHARACTER), open)
        // ZL / ZR in a fight skip the refused rooms; out of a fight the row's own step
        val order = listOf(Room.HOME, Room.BAGS, Room.QUESTS, Room.MAP, Room.SPELLBOOK, Room.TALENTS, Room.CHARACTER, Room.SETTINGS)
        assertEquals(Room.SPELLBOOK, SinglePod.step(order, Room.BAGS, 1, fight = true))
        assertEquals(Room.CHARACTER, SinglePod.step(order, Room.SPELLBOOK, 1, fight = true))
        assertNull("nothing past Character in a fight", SinglePod.step(order, Room.CHARACTER, 1, fight = true))
        assertEquals(Room.BAGS, SinglePod.step(order, Room.SPELLBOOK, -1, fight = true))
        assertEquals(Room.QUESTS, SinglePod.step(order, Room.BAGS, 1, fight = false))
        assertEquals(SingleMenu.step(order, Room.TALENTS, -1), SinglePod.step(order, Room.TALENTS, -1, fight = false))
    }

    @Test fun g4OnlyTheCoveredDocksStepBack() {
        assertEquals(SingleVision.controllerAlpha(SingleVision.State.ROOM), SinglePod.STEP_A, 0f)
        // the rule itself: a box the pod meets steps back, one it misses stays, the pod's own pieces never
        val pod = listOf(Box(0, 0, 100, 100))
        val docks = mapOf(Piece.MAP to Box(500, 0, 600, 100), Piece.PARTY to Box(50, 50, 150, 150), Piece.CHAT to Box(0, 0, 100, 100),
            Piece.QUEST to null)
        assertEquals(setOf(Piece.PARTY), SinglePod.covered(pod, docks, SinglePod.own("chat")))
        // the chat pod on the real plans: the minimap and the right-hand cluster stay live, out of a fight and in one
        SingleVision.round2 = true
        for (arr in Arr.values()) {
            val p = SinglePlayLayout.sheet(SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true), "chat")
            val step = SinglePod.coveredBy("chat", p)
            assertFalse("$arr: the map stays live", Piece.MAP in step)
            assertFalse("$arr: the swirl stays live", Piece.BTN_R in step)
            assertFalse("$arr: the pod's own pieces", Piece.CHAT in step || Piece.SHEET in step || Piece.TALK in step)
            for (k in step) assertTrue("$arr: $k is under the pod", p.box(k)!!.hits(p.chat) || p.box(k)!!.hits(p.sheet!!))
            for ((k, b) in p.boxes()) if (b != null && k !in SinglePod.own("chat") && (b.hits(p.chat) || b.hits(p.sheet!!)))
                assertTrue("$arr: $k is covered, so it steps back", k in step)
        }
        // the map sheet is not a pod yet: no step-back set (it leaves every other dock out, as built)
        assertTrue(SinglePod.coveredBy("map", SinglePlayLayout.sheet(SinglePlayLayout.plan(Arr.OUT, partyMode = true, vision = true), "map")).isEmpty())
        assertFalse(SinglePod.sheetIsPod("map")); assertTrue(SinglePod.sheetIsPod("chat")); assertFalse(SinglePod.sheetIsPod(null))
    }

    @Test fun chatRoutesToItsPod() {
        assertTrue(SinglePod.chatToSheet(single = true, round2 = true, keepRoom = false))
        assertFalse("a whisper / Edit filters keep the room", SinglePod.chatToSheet(single = true, round2 = true, keepRoom = true))
        assertFalse("two screens: the Chat room as ever", SinglePod.chatToSheet(single = false, round2 = false, keepRoom = false))
        assertFalse(SinglePod.chatToSheet(single = false, round2 = true, keepRoom = false))
    }

    @Test fun wiredInTheHostAndTheDocks() {
        val host = src("CompanionHost.kt")
        // the Chat room -> the chat sheet, gated on single screen mode; the whispers and Edit filters keep the room
        assertTrue(host.contains("SinglePod.chatToSheet(single != null, SingleVision.round2, chatKeepRoom)"))
        assertTrue("show keeps its signature (the lifecycle tests reach it)", host.contains("private fun show(r: Room, byB: Boolean = false, motion0: Boolean = true, adopt: Boolean = false) {"))
        assertEquals("every whisper route and Edit filters keep the room", 6, Regex("showChatRoom\\(\\); chatView").findAll(host).count())
        // G3 at the pick (single screen mode's vision only) and at ZL / ZR
        assertTrue(host.contains("if (podFightNo(r)) { single?.hint(SinglePod.FIGHT_NO, 2500L)"))
        assertTrue(host.contains("single != null && SingleVision.on && !SinglePod.opensInFight(r,"))
        assertTrue(host.contains("SinglePod.step(SingleMenu.order(strip.order), room, if (right) 1 else -1, fight)"))
        // the pod's FULL frame does not take the docks away
        assertTrue(host.contains("l?.frame == SingleLook.Frame.FULL && !SinglePod.sheetIsPod(l?.sheet)"))
        val docks = src("SingleDocks.kt")
        assertTrue(docks.contains("SinglePod.coveredBy(it, p)"))
        assertTrue(docks.contains("if (SinglePod.sheetIsPod(it)) emptySet() else SinglePlayLayout.sheetHides(it)"))
        assertTrue(docks.contains("s.touchable(k !in podStep)"))
        assertTrue(docks.contains("if (k in podStep) SinglePod.STEP_A else 1f"))
        assertTrue("the step is part of the arrangement's sameness", docks.contains("hide == off && step == podStep"))
    }
}
