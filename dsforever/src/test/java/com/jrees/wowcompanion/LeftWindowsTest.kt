package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A room's game window left open is closed by the app (Interact i203's `left`; the user, 2026-12-18: "Why is tapping on rooms also opening it
 * up top?", 2026-12-22: "did you fix the top menus opening when touching the bottom buttons bug?"). The add-on's half, with the real files:
 * tools/test_room_first_open_world.py, section 11.
 */
class LeftWindowsTest {
    private data class W(val win: String, val guest: String, val col: Int = 4)
    private fun doc(vararg left: W, holder: String = "") = JSONObject("{\"holder\":\"$holder\"" + (if (left.isEmpty()) "" else
        ""","left":{"l":[${left.joinToString(",") { """{"w":"${it.win}","g":"${it.guest}"""" + (if (it.col >= 0) ""","c":${it.col}""" else "") + "}" }}],"sec":"itrain"}""") + "}")
    private val bags = W("ContainerFrameCombinedBags", "bags")
    private val book = W("PlayerSpellsFrame", "spells")
    private val s = LeftWindows.SETTLE_MS

    @Test fun leftOpenUnderAnotherRoomItIsClosedOnceSettled() {
        val l = LeftWindows()
        l.due("SPELLBOOK", 0L)
        assertTrue(l.note(doc(bags), 1_000L))
        assertTrue("the room's own close may be on its way", l.due("SPELLBOOK", 1_000L).isEmpty())
        assertTrue(l.due("SPELLBOOK", 1_000L + s - 1).isEmpty())
        assertEquals(listOf(LeftWindows.Tap("itrain", 4, "ContainerFrameCombinedBags", 1)), l.due("SPELLBOOK", 1_000L + s))
        // gone: nothing more
        assertFalse(l.note(doc(), 1_400L))
        assertFalse(l.any)
        assertTrue(l.due("SPELLBOOK", 9_000L).isEmpty())
    }

    /** a lost tap is sent again, [LeftWindows.TRIES] times in all; the add-on shows the window itself after that. One that never went is no try */
    @Test fun aLostTapIsSentAgainAndNotForEver() {
        val l = LeftWindows()
        l.note(doc(book), 0L)
        var t = 0L; val at = ArrayList<Long>()
        while (t < 20_000L) { l.due("HOME", t).forEach { at += t; assertEquals(at.size, it.n) }; l.note(doc(book), t); t += 50L }
        assertEquals(LeftWindows.TRIES, at.size)
        assertTrue("$at", at.zipWithNext().all { (a, b) -> b - a >= LeftWindows.GAP_MS } && at.first() >= s)
        // the same window left again later is a new case
        l.note(doc(), 29_000L); l.note(doc(book), 30_000L)
        assertTrue(l.due("HOME", 30_000L).isEmpty())
        val first = l.due("HOME", 30_000L + s).single()
        assertEquals(1, first.n)
        l.notSent(first)
        assertEquals("not sent: the first try is still owed", 1, l.due("HOME", 30_000L + s + LeftWindows.GAP_MS).single().n)
    }

    /** a loot or NPC window came over the room: the room on screen is its own, it takes the controller again (the time starts when it is left) */
    @Test fun neverWhileItsRoomIsOnScreen() {
        val l = LeftWindows()
        for ((win, guest, room) in listOf(Triple("ContainerFrameCombinedBags", "bags", "BAGS"), Triple("PlayerSpellsFrame", "spells", "TALENTS"),
                Triple("PlayerSpellsFrame", "spells", "SPELLBOOK"), Triple("PlayerSpellsFrame", "spells", "CONTROLLER"),
                Triple("WorldMapFrame", "pad:quests", "QUESTS"), Triple("WorldMapFrame", "map", "MAP"), Triple("CharacterFrame", "character", "CHARACTER"),
                Triple("LFGParentFrame", "groupfinder", "GROUPFINDER"), Triple("SocialUIFrame", "social", "SOCIAL"),
                Triple("CalendarFrame", "calendar", "CALENDAR"), Triple("ProfessionsFrame", "professions", "PROFESSIONS"))) {
            l.note(doc(), 0L); l.note(doc(W(win, guest)), 0L)
            for (t in 0L..10_000L step 100L) assertTrue("$win in $room", l.due(room, t).isEmpty())
            assertTrue(l.ofRoom(room)); assertFalse(l.ofRoom("HOME"))
            assertTrue("$win: left now", l.due("HOME", 10_100L).isEmpty())
            assertEquals(win, l.due("HOME", 10_100L + s).single().win)
        }
    }

    /**
     * Bags goes Home under a loot or NPC window and comes back by its own take when that closes: its bags were closed meanwhile, and the player
     * stood on Home after every corpse that took longer than half a second (the review of 1690). Nothing while it holds, and [LeftWindows.NPC_MS]
     * after; what nobody took back then is closed
     */
    @Test fun nothingUnderALootWindowAndAMomentAfterIt() {
        val l = LeftWindows()
        // (one document as it opens, none while it just stands there: a corpse read for half a minute)
        l.note(doc(bags, holder = "npc"), 0L)
        for (t in 0L..30_000L step 100L) assertTrue(l.due("HOME", t).isEmpty())
        l.note(doc(bags), 30_100L)
        assertTrue(l.due("HOME", 30_100L + LeftWindows.NPC_MS - 1).isEmpty())
        assertEquals("ContainerFrameCombinedBags", l.due("HOME", 30_100L + LeftWindows.NPC_MS).single().win)
        // it came back meanwhile: the document names it no longer
        val m = LeftWindows()
        m.note(doc(bags, holder = "npc"), 0L); m.note(doc(holder = "bags"), 400L)
        for (x in 400L..9_000L step 100L) assertTrue(m.due("BAGS", x).isEmpty())
    }

    /** an enchant's item pick: Professions leaves its window open on purpose */
    @Test fun aWindowKeptOnPurposeStays() {
        val l = LeftWindows()
        l.note(doc(W("ProfessionsFrame", "professions")), 0L)
        for (t in 0L..5_000L step 100L) assertTrue(l.due("BAGS", t) { it == "ProfessionsFrame" }.isEmpty())
        assertTrue(l.due("HOME", 5_100L).isEmpty())
        assertEquals("ProfessionsFrame", l.due("HOME", 5_100L + s).single().win)
    }

    /** no cell yet (a fight froze them, all of them rest): looked at, nothing tapped. Five separate bags: each its own cell, all in one look */
    @Test fun eachWindowHasItsOwnCell() {
        val l = LeftWindows()
        l.note(doc(W("CharacterFrame", "character", col = -1)), 0L)
        for (t in 0L..5_000L step 100L) assertTrue(l.due("HOME", t).isEmpty())
        assertTrue("still looked at", l.any)
        val five = (1..5).map { W("ContainerFrame$it", "bags", col = 3 + it) }.toTypedArray()
        l.note(doc(), 5_500L); l.note(doc(*five), 6_000L)
        assertEquals((1..5).map { "ContainerFrame$it" to 3 + it }, l.due("HOME", 6_000L + s).map { it.win to it.col })
        // one of two is closed: the other's tries go on, nothing of the first is sent again
        l.note(doc(), 7_000L); l.note(doc(W("CharacterFrame", "character", 4), W("PlayerSpellsFrame", "spells", 5)), 7_000L)
        assertEquals(listOf(4, 5), l.due("HOME", 7_000L + s).map { it.col })
        l.note(doc(W("PlayerSpellsFrame", "spells", 5)), 7_600L)
        assertEquals(listOf(5 to 2), l.due("HOME", 7_000L + s + LeftWindows.GAP_MS).map { it.col to it.n })
        l.note(JSONObject("""{"holder":"bags"}"""), 9_000L)
        assertFalse("an older add-on says nothing", l.any)
        l.note(doc(book), 9_100L); l.clear(); assertFalse(l.any)
    }

    /** the host: current documents only, the cell tapped by its row's name, the look stopped with every other tick at a park and at its end */
    @Test fun theHostWiresIt() {
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        val h = File(src, "CompanionHost.kt").readText()
        assertTrue(h.contains("if (leftWindows.note(msg, SystemClock.uptimeMillis()) && !parked) ui.postDelayed(leftLook, LeftWindows.SETTLE_MS)"))
        assertTrue(h.contains("leftWindows.due(room.name, SystemClock.uptimeMillis()) { it == \"ProfessionsFrame\" && professionsView.picking }"))
        assertTrue(h.contains("if (!sent) leftWindows.notSent(t)"))
        assertTrue(Regex("""repeatingTicks\(\): List<Runnable> =\s+listOf\([^)]*\bleftLook, backLook\b""").containsMatchIn(h))
        assertTrue(h.contains("if (ends.ended || parked || !leftWindows.any) return"))
        assertTrue(h.contains("if (ends.ended || parked || !roomBack.waiting) return"))
        assertTrue("a logout", h.contains("leftWindows.clear(); roomBack.end()"))
    }
}
