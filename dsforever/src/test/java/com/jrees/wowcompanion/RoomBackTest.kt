package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The room on screen takes the controller again after a loot or NPC window, by the app's word (RoomBack), and the answer to a room already left
 * moves nothing (SpellsAsk): the last review of test 1690. The add-on's half: tools/test_room_first_open_world.py, sections 10 and 11.
 */
class RoomBackTest {
    /** from [from] to [to], a look every 100 ms with the same document's word: when the room was entered again */
    private fun RoomBack.run(holder: String, room: String, from: Long, to: Long, busy: Boolean = false, left: Boolean = false): List<Long> {
        val out = ArrayList<Long>()
        for (t in from..to step 100L) { note(holder, room, left, t); if (due(room, busy, t)) out += t }
        return out
    }

    @Test fun theRoomOnScreenIsEnteredAgain() {
        for (room in listOf("SPELLBOOK", "TALENTS", "CONTROLLER", "LEGACY", "CHARACTER")) {
            val b = RoomBack()
            assertTrue(b.run("spells", room, 0L, 1_000L).isEmpty())
            assertTrue("$room: while the window holds", b.run("npc", room, 1_100L, 4_000L).isEmpty())
            val at = b.run("", room, 4_100L, 20_000L)
            assertEquals("$room: soon, again if nobody holds, not for ever", RoomBack.TRIES, at.size)
            assertTrue("$at", at.first() - 4_100L in RoomBack.AFTER_MS..RoomBack.AFTER_MS + 100L && at.zipWithNext().all { (x, y) -> y - x >= RoomBack.GAP_MS })
            assertFalse(b.waiting)
            // it holds again: nothing more, at the next loot it starts anew
            val c = RoomBack()
            c.run("npc", room, 0L, 500L); assertEquals(1, c.run("", room, 600L, 1_200L).size)
            assertTrue(c.run(if (room == "CHARACTER") "character" else "spells", room, 1_300L, 9_000L).isEmpty())
            c.run("npc", room, 9_100L, 9_500L); assertEquals(1, c.run("", room, 9_600L, 10_200L).size)
        }
    }

    /** B on the loot window, the Home disc, another room touched under it: whatever is on screen then has the word */
    @Test fun neverARoomThatWasLeft() {
        val b = RoomBack()
        b.run("npc", "SPELLBOOK", 0L, 1_000L)
        assertTrue(b.run("", "HOME", 1_100L, 9_000L).isEmpty())
        val c = RoomBack()
        c.run("npc", "CONTROLLER", 0L, 500L); c.run("npc", "HOME", 600L, 1_000L)
        assertTrue(c.run("", "HOME", 1_100L, 5_000L).isEmpty())
        // another room of the list, picked under the window: that one
        val d = RoomBack()
        d.run("npc", "SPELLBOOK", 0L, 500L); d.run("npc", "CHARACTER", 600L, 1_000L)
        assertEquals(1, d.run("", "CHARACTER", 1_100L, 1_700L).size)
        // the next room's guest holds already
        val e = RoomBack()
        e.run("npc", "TALENTS", 0L, 500L)
        assertTrue(e.run("social", "TALENTS", 600L, 2_000L).isEmpty())
        assertTrue(e.run("", "TALENTS", 2_100L, 5_000L).isEmpty())
    }

    /** the rooms that ask by themselves; Bags that held when the window came (its Disenchant grid under its own loot); Bags picked under one */
    @Test fun theRoomsThatAskThemselvesAreLeftAlone() {
        for (room in listOf("HOME", "MAP", "QUESTS", "GROUPFINDER", "SOCIAL", "CALENDAR", "PROFESSIONS", "SETTINGS", "CHAT", "MACROS", "COLLECTIONS")) {
            val b = RoomBack(); b.run("npc", room, 0L, 500L)
            assertTrue(room, b.run("", room, 600L, 9_000L).isEmpty())
        }
        val b = RoomBack()
        b.run("bags", "BAGS", 0L, 400L); b.run("npc", "BAGS", 500L, 3_000L)
        assertTrue(b.run("", "BAGS", 3_100L, 9_000L).isEmpty())
        val c = RoomBack()
        c.run("npc", "HOME", 0L, 1_000L); c.run("npc", "BAGS", 1_100L, 3_000L)
        assertEquals(1, c.run("", "BAGS", 3_100L, 3_700L).size)
    }

    /** a fight: its end counts as the window's; the pause wheel over the room: after it; a window named as left open: the room lost its hold */
    @Test fun fightsWheelsAndLeftWindows() {
        val b = RoomBack()
        b.run("npc", "CHARACTER", 0L, 500L)
        assertTrue(b.run("", "CHARACTER", 600L, 20_000L, busy = true).isEmpty())
        assertEquals(1, b.run("", "CHARACTER", 20_100L, 20_600L).size)
        val c = RoomBack()
        c.run("npc", "SPELLBOOK", 0L, 500L)
        assertTrue(c.run("pad:radial", "SPELLBOOK", 600L, 3_000L).isEmpty())
        assertEquals(1, c.run("", "SPELLBOOK", 3_100L, 3_700L).size)
        val d = RoomBack()
        assertTrue("just touched: its hold is on its way", d.run("", "SPELLBOOK", 0L, 5_000L).isEmpty())
        assertEquals(1, d.run("", "SPELLBOOK", 5_100L, 5_600L, left = true).size)
    }

    /** the Spellbook touched, Social 0.2 s later: the Spellbook is told to close although it has not answered, and its answer moves nothing */
    @Test fun twoRoomsTouchedQuickly() {
        val a = SpellsAsk(); val K = RoomHandOver.Kind.SPELLBOOK; val O = RoomHandOver.Kind.OTHER
        fun held(spells: Boolean, now: Long) = RoomHandOver.Held(spells, false, asked = a.asked(now))
        assertTrue("nothing asked, nothing held: no tap", RoomHandOver.leave(K, O, false, held(false, 0L)).isEmpty())
        a.opened(1_000L)
        assertEquals(listOf(RoomHandOver.Tap.SPELLS_CLOSE), RoomHandOver.leave(K, O, false, held(false, 1_200L)))
        assertEquals(listOf(RoomHandOver.Tap.CONTROLLER_CLOSE), RoomHandOver.leave(RoomHandOver.Kind.CONTROLLER, O, false, held(false, 1_200L)))
        assertTrue("between its own rooms as ever", RoomHandOver.leave(K, RoomHandOver.Kind.TALENTS, false, held(false, 1_200L)).isEmpty())
        // the answers of the room left: "taken", then the page (Talents), then "closed"; after that the game's own button counts again
        assertTrue(a.late(true, inRoom = false, now = 1_300L)); assertTrue(a.late(true, false, 1_310L))
        assertFalse(a.late(false, false, 1_500L))
        assertFalse("the game's own Spellbook key", a.late(true, false, 1_900L))
        // answered while on screen: a page the game opens later moves the app as ever; an old "off" before the answer does not lose it
        a.opened(5_000L); assertFalse(a.late(false, true, 5_050L)); assertTrue(a.asked(5_060L))
        assertFalse(a.late(true, true, 5_100L)); assertFalse(a.asked(5_200L)); assertFalse(a.late(true, false, 5_300L))
        // never answered at all: not for ever
        a.opened(9_000L); assertFalse(a.late(true, false, 9_000L + SpellsAsk.LATE_MS + 1))
    }

    /** the word that the room keeps its place: only for this re-entry, only with an add-on that knows it, right before the room's way in */
    @Test fun itsPlaceIsKept() {
        val win = mapOf("open" to 0, "croom" to 9, "cast" to 6, "back" to 6)
        assertEquals(listOf("spells" to 6), SpellsModel.backCells(win, back = true))
        assertTrue(SpellsModel.backCells(win, back = false).isEmpty())
        assertTrue(SpellsModel.backCells(win - "back", back = true).isEmpty())
        assertTrue(SpellsModel.backCells(null, back = true).isEmpty())
        val b = SpellsModel.parse(org.json.JSONObject("""{"type":"spells","v":"s22","s":{"lines":[],"win":{"open":0,"croom":9,"back":6}}}"""))
        assertEquals(6, b?.win?.get("back"))
    }

    @Test fun theHostWiresIt() {
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        val h = File(src, "CompanionHost.kt").readText()
        assertTrue(h.contains("asked = spellsAsk.asked(SystemClock.uptimeMillis())"))
        assertTrue(h.contains("spellsAsk.opened(SystemClock.uptimeMillis())"))
        assertTrue(h.contains("if (c.on && !late) {"))
        // after every room change the same document makes (B on the window shows Home first)
        assertTrue(h.indexOf("if (homeView.backToHome(msg, current)) {") in 0 until h.indexOf("roomBack.note(holderNow, room.name, leftWindows.ofRoom(room.name)"))
        assertTrue(h.contains("roomBack.due(room.name, busy = padOwner.mode != null, now = SystemClock.uptimeMillis())"))
        assertTrue(h.contains("handOver(RoomHandOver.enter(RoomHandOver.Kind.OTHER, handKind(room), same = false, h = handHeld()), again = true)"))
    }
}
