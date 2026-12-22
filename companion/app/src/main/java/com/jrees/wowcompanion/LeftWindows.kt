package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * A ROOM'S GAME WINDOW LEFT OPEN (Interact i203; the user, 2026-12-18: "Why is tapping on rooms also opening it up top?", 2026-12-22: "did you
 * fix the top menus opening when touching the bottom buttons bug?").
 *
 * Every room opens the game's own window behind it (the user's pick, 2026-10-01), unseen, and closes it on leaving. When that close is lost -
 * a tap beside its cell, two rooms touched one right after the other, a room taken over in a fight - the game's window stayed open without
 * its room and stood on the top screen. The add-on keeps such a window dark now and names it: the interact document's
 * `left` = { l: [ { w: the game's frame, g: the guest that had it, c: the cell that closes it, if it has one now } ], sec: that cell's row }.
 * The app taps the cell once the window has been left for [SETTLE_MS] (the room's own close may still be on its way), at most [TRIES] times
 * for one window. Never while the room it belongs to is on screen ([RoomBack] enters it again), and never while a loot or NPC window has the
 * controller or let it go less than [NPC_MS] ago: Bags goes Home under such a window and takes the controller again when it closes - its bags
 * were closed meanwhile, and the player stood on Home after every corpse.
 * The cell is a click on that window's own close button, never a toggle; each window has its own cell, so a try that comes late (a stream)
 * closes nothing else. Pure: LeftWindowsTest.
 */
class LeftWindows {
    data class Left(val win: String, val guest: String, val col: Int)
    data class Tap(val row: String, val col: Int, val win: String, val n: Int)
    private class Tries(var since: Long, var n: Int = 0, var at: Long = 0L)

    private var left: List<Left> = emptyList()
    private var row = ""
    private val tries = HashMap<String, Tries>()
    /** a loot or NPC window has the controller (no document comes while it just stands there), and when it let go */
    private var npc = false
    private var npcGoneAt: Long? = null
    private var roomNow = ""
    private var roomAt = 0L

    /** a window is left: [due] is asked again every [GAP_MS] */
    val any: Boolean get() = left.isNotEmpty()

    /** the window of a guest that shows [room] is left open: that room is on screen without the controller ([RoomBack]) */
    fun ofRoom(room: String): Boolean = left.any { room in HomeBack.roomsOf(it.guest) }

    /** every CURRENT interact document, read at [now]; true = a window is left open (look again in [SETTLE_MS]) */
    fun note(msg: JSONObject, now: Long): Boolean {
        val was = npc
        npc = msg.optString("holder") == "npc"
        if (was && !npc) npcGoneAt = now
        val o = msg.optJSONObject("left")
        val l = o?.optJSONArray("l")
        left = if (l == null) emptyList() else (0 until l.length()).mapNotNull { i ->
            l.optJSONObject(i)?.let { e -> Left(e.optString("w"), e.optString("g"), e.optInt("c", -1)).takeIf { it.win.isNotEmpty() } }
        }
        row = o?.optString("sec", "").orEmpty()
        tries.keys.retainAll(left.map { it.win }.toSet())
        for (w in left) tries.getOrPut(w.win) { Tries(now) }
        return any
    }

    /** the world is gone (a logout, a reload): nothing of it is left */
    fun clear() { left = emptyList(); tries.clear(); npc = false; npcGoneAt = null }

    /** the taps to send at [now]. [room] = the Room on screen, by name; [keep] = a window left open on purpose */
    fun due(room: String, now: Long, keep: (String) -> Boolean = { false }): List<Tap> {
        if (room != roomNow) { roomNow = room; roomAt = now }
        if (row.isEmpty() || npc || npcGoneAt?.let { now - it < NPC_MS } == true) return emptyList()
        return left.mapNotNull { w ->
            val t = tries.getOrPut(w.win) { Tries(now) }
            if (room in HomeBack.roomsOf(w.guest) || keep(w.win)) { t.since = now; t.n = 0; return@mapNotNull null }
            if (w.col < 0 || t.n >= TRIES || now - maxOf(t.since, roomAt) < SETTLE_MS || (t.n > 0 && now - t.at < GAP_MS)) return@mapNotNull null
            t.n++; t.at = now
            Tap(row, w.col, w.win, t.n)
        }
    }

    /** the tap did not go out: it was no try */
    fun notSent(t: Tap) { tries[t.win]?.let { if (it.n > 0) it.n-- } }

    companion object {
        const val SETTLE_MS = 250L
        const val GAP_MS = 700L
        const val TRIES = 4
        const val NPC_MS = 1500L
    }
}
