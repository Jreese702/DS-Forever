package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A room's game window left open is closed by the app (Interact i203's `left`; the user, 2026-12-18: "Why is tapping on rooms also opening it
 * up top?", 2026-12-22: "did you fix the top menus opening when touching the bottom buttons bug?"). The add-on's half, with the real files:
 * tools/test_room_first_open_world.py, section 11.
 */
class LeftWindowsTest {
    private fun doc(vararg left: Pair<String, String>, w: String? = left.firstOrNull()?.first, cell: Boolean = true) = JSONObject(
        if (left.isEmpty()) "{}" else """{"left":{"l":[${left.joinToString(",") { """{"w":"${it.first}","g":"${it.second}"}""" }}]""" +
            (if (w != null && cell) ""","w":"$w","sec":"itrain","col":4""" else "") + "}}")

    @Test fun leftOpenUnderAnotherRoomItIsClosedOnceSettled() {
        val l = LeftWindows()
        assertTrue(l.note(doc("ContainerFrameCombinedBags" to "bags")))
        assertNull("the room's own close may be on its way", l.due("SPELLBOOK", 1_000L))
        assertNull(l.due("SPELLBOOK", 1_000L + LeftWindows.SETTLE_MS - 1))
        assertEquals(LeftWindows.Tap("itrain", 4, "ContainerFrameCombinedBags", 1), l.due("SPELLBOOK", 1_000L + LeftWindows.SETTLE_MS))
        // gone: nothing more
        assertFalse(l.note(doc()))
        assertFalse(l.any)
        assertNull(l.due("SPELLBOOK", 9_000L))
    }

    /** a lost tap is sent again, [LeftWindows.TRIES] times in all; the add-on shows the window itself after that */
    @Test fun aLostTapIsSentAgainAndNotForEver() {
        val l = LeftWindows()
        l.note(doc("PlayerSpellsFrame" to "spells"))
        var t = 0L; val at = ArrayList<Long>()
        while (t < 20_000L) { l.due("HOME", t)?.let { at += t; assertEquals(at.size, it.n) }; l.note(doc("PlayerSpellsFrame" to "spells")); t += 50L }
        assertEquals(LeftWindows.TRIES, at.size)
        assertTrue("$at", at.zipWithNext().all { (a, b) -> b - a >= LeftWindows.GAP_MS } && at.first() >= LeftWindows.SETTLE_MS)
        // the same window left again later is a new case
        l.note(doc()); l.note(doc("PlayerSpellsFrame" to "spells"))
        assertNull(l.due("HOME", 30_000L))
        assertEquals(1, l.due("HOME", 30_000L + LeftWindows.SETTLE_MS)!!.n)
    }

    /** a loot or NPC window came over the room: the room on screen is its own, it takes the controller again (the time starts when it is left) */
    @Test fun neverWhileItsRoomIsOnScreen() {
        val l = LeftWindows()
        for ((win, guest, room) in listOf(Triple("ContainerFrameCombinedBags", "bags", "BAGS"), Triple("PlayerSpellsFrame", "spells", "TALENTS"),
                Triple("PlayerSpellsFrame", "spells", "SPELLBOOK"), Triple("WorldMapFrame", "pad:quests", "QUESTS"), Triple("WorldMapFrame", "map", "MAP"),
                Triple("CharacterFrame", "character", "CHARACTER"), Triple("LFGParentFrame", "groupfinder", "GROUPFINDER"),
                Triple("SocialUIFrame", "social", "SOCIAL"), Triple("CalendarFrame", "calendar", "CALENDAR"), Triple("ProfessionsFrame", "professions", "PROFESSIONS"))) {
            l.note(doc()); l.note(doc(win to guest))
            for (t in 0L..10_000L step 100L) assertNull("$win in $room", l.due(room, t))
            assertNull("$win: left now", l.due("HOME", 10_100L))
            assertEquals(win, l.due("HOME", 10_100L + LeftWindows.SETTLE_MS)?.win)
        }
    }

    /** an enchant's item pick: Professions leaves its window open on purpose */
    @Test fun aWindowKeptOnPurposeStays() {
        val l = LeftWindows()
        l.note(doc("ProfessionsFrame" to "professions"))
        for (t in 0L..5_000L step 100L) assertNull(l.due("BAGS", t) { it == "ProfessionsFrame" })
        assertNull(l.due("HOME", 5_100L))
        assertEquals("ProfessionsFrame", l.due("HOME", 5_100L + LeftWindows.SETTLE_MS)?.win)
    }

    /** no cell (a fight froze it, an older add-on): nothing is tapped; several left: the one the cell is aimed at, then the next */
    @Test fun onlyWhatTheCellIsAimedAt() {
        val l = LeftWindows()
        l.note(doc("CharacterFrame" to "character", cell = false))
        for (t in 0L..5_000L step 100L) assertNull(l.due("HOME", t))
        assertTrue("still looked at", l.any)
        l.note(doc("CharacterFrame" to "character", "PlayerSpellsFrame" to "spells"))
        l.due("HOME", 6_000L)
        assertEquals("CharacterFrame", l.due("HOME", 6_000L + LeftWindows.SETTLE_MS)?.win)
        l.note(doc("PlayerSpellsFrame" to "spells"))
        l.due("HOME", 7_000L)
        assertEquals("PlayerSpellsFrame" to 1, l.due("HOME", 7_000L + LeftWindows.SETTLE_MS)?.let { it.win to it.n })
        l.note(JSONObject("""{"holder":"bags"}"""))
        assertFalse("an older add-on says nothing", l.any)
    }

    /** the host: current documents only, the cell tapped by its row's name, the look stopped with every other tick at a park and at its end */
    @Test fun theHostWiresIt() {
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        val h = File(src, "CompanionHost.kt").readText()
        assertTrue(h.contains("if (current) { ui.removeCallbacks(leftLook); if (leftWindows.note(msg)) ui.postDelayed(leftLook, LeftWindows.SETTLE_MS) }"))
        assertTrue(h.contains("leftWindows.due(room.name, SystemClock.uptimeMillis()) { it == \"ProfessionsFrame\" && professionsView.picking }"))
        assertTrue(Regex("""repeatingTicks\(\): List<Runnable> =\s+listOf\([^)]*\bleftLook\b""").containsMatchIn(h))
        assertTrue(h.contains("if (ends.ended || !leftWindows.any) return"))
    }
}
