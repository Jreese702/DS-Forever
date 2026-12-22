package com.jrees.wowcompanion

/**
 * THE ROOM ON SCREEN TAKES THE CONTROLLER AGAIN after a loot or NPC window (the last review of test 1690, 2026-12-22).
 *
 * Such a window takes the controller from the room under it. When it closed, nobody gave it back to the Spellbook, Talents, Controller,
 * Legacy and Character rooms: the room stood there while its keys went to the game. Whether it is still wanted only the app knows - B on the
 * window goes Home, the Home disc or another room may have been touched under it: a room that took it back by itself came up again over Home.
 * So the room ON SCREEN is entered again by its own way in ([RoomHandOver.enter]) once nobody has held for [AFTER_MS]; B has shown Home by
 * then. The same for a room on screen whose game window is named as left open ([LeftWindows.ofRoom]): it lost its hold some other way.
 * Map, Quests, Group Finder, Social, Calendar, Professions, Settings and Chat ask again by themselves. In a fight nothing (PadOwnerSync has
 * the word there); its end counts as the window's. Pure: RoomBackTest.
 */
class RoomBack {
    private var over: String? = null          // the room on screen that lost the controller
    private var freeAt = 0L                   // since when nobody holds; 0 = somebody does
    private var tries = 0
    private var triedAt = 0L
    private var under: String? = null         // the room on screen when that window took the controller

    /** [due] is to be asked again in [LOOK_MS] */
    val waiting: Boolean get() = over != null && freeAt > 0L && tries < TRIES

    /** every CURRENT interact document, after the room changes it makes: [holder] "" = nobody holds; [left] = the room on screen has its game
     *  window left open. True = look again in [LOOK_MS] */
    fun note(holder: String, room: String, left: Boolean, now: Long): Boolean {
        if (holder != "npc") under = null else if (under == null) under = room
        if (room !in ROOMS || (over != null && over != room)) end()
        if (room !in ROOMS) return false
        val rooms = HomeBack.roomsOf(holder)
        when {
            // (Bags that held when the window came asks again by itself - its Disenchant grid stays on screen under its own loot)
            holder == "npc" -> { over = room.takeIf { it != "BAGS" || under != "BAGS" }; freeAt = 0L; tries = 0 }
            rooms.isNotEmpty() -> end()                                        // the room again, or the next one on its way
            holder.isNotEmpty() -> { freeAt = 0L; tries = 0 }                  // the pause wheel, a pop-up, the bar: after it
            else -> {
                if (over == null && left) over = room
                if (over != null && freeAt == 0L) { freeAt = now; tries = 0 }
            }
        }
        return waiting
    }

    /** the room on screen is entered again now ([busy] = a fight) */
    fun due(room: String, busy: Boolean, now: Long): Boolean {
        if (!waiting || over != room) return false
        if (busy) { freeAt = now; return false }
        if (now - freeAt < AFTER_MS || (tries > 0 && now - triedAt < GAP_MS)) return false
        tries++; triedAt = now
        return true
    }

    fun end() { over = null; freeAt = 0L; tries = 0 }

    companion object {
        /** the rooms with no asking of their own. BAGS: only one picked under the window (the pause wheel over a vendor) */
        val ROOMS = setOf("SPELLBOOK", "TALENTS", "CONTROLLER", "LEGACY", "CHARACTER", "BAGS")
        const val AFTER_MS = 350L
        const val LOOK_MS = 350L
        const val GAP_MS = 1400L
        const val TRIES = 3
    }
}

/**
 * TWO ROOMS TOUCHED ONE RIGHT AFTER THE OTHER, the first a room of the Spells guest (the same review): its open was on its way when the second
 * one was touched, so nothing told it to close - and its answer ("the book is open, by the game's button") brought the first room back over
 * the second: the Spellbook for Social, its window on the top screen for good. [asked] = its open went out and no answer has come: the leave
 * taps its close all the same ([RoomHandOver.Held.asked]), and an answer that comes for a room already left moves nothing. Pure: RoomBackTest.
 */
class SpellsAsk {
    private var at: Long? = null
    private var seen = false

    fun opened(now: Long) { at = now; seen = false }

    fun asked(now: Long): Boolean = at?.let { now - it <= LATE_MS } == true

    /** a `spellsctl` document: [on] = the guest holds, [inRoom] = one of its rooms is on screen. True = the answer to an open whose room was
     *  left since: no room change by it */
    fun late(on: Boolean, inRoom: Boolean, now: Long): Boolean {
        if (inRoom) { if (on) at = null; return false }                  // answered while it is on screen
        if (!on) { if (seen) at = null; return false }                   // its close landed: from now on the game's own key counts again
        seen = asked(now)
        return seen
    }

    companion object { const val LATE_MS = 4_000L }
}
