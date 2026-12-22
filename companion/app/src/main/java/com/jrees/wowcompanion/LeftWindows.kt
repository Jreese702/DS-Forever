package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * A ROOM'S GAME WINDOW LEFT OPEN (Interact i203; the user, 2026-12-18: "Why is tapping on rooms also opening it up top?", 2026-12-22: "did you
 * fix the top menus opening when touching the bottom buttons bug?").
 *
 * Every room opens the game's own window behind it (the user's pick, 2026-10-01), unseen, and closes it on leaving. When that close is lost -
 * a tap beside its cell, two rooms touched one right after the other, a room taken over in a fight - the game's window stayed open without
 * its room and stood on the top screen. The add-on keeps such a window dark now and names it: the interact document's
 * `left` = { l: [ { w: the game's frame, g: the guest that had it } ], w: the one its cell closes now, sec / col: that cell }.
 * The app taps the cell once the window has been left for [SETTLE_MS] (the room's own close may still be on its way), at most [TRIES] times
 * for one window. Never while the room it belongs to is on screen: a loot or NPC window came over it, and it takes the controller again.
 * The cell is a click on that window's own close button, never a toggle, and carries nothing once the window is gone.
 * Pure: LeftWindowsTest.
 */
class LeftWindows {
    data class Left(val win: String, val guest: String)
    data class Tap(val row: String, val col: Int, val win: String, val n: Int)

    private var left: List<Left> = emptyList()
    private var aimed: String? = null
    private var cell: Pair<String, Int>? = null
    /** since when [aimed] is there to close (its room not on screen), and the taps it got */
    private var forWin: String? = null
    private var since = 0L
    private var tries = 0
    private var tappedAt = 0L

    /** a window is left: [due] is asked again every [GAP_MS] */
    val any: Boolean get() = left.isNotEmpty()

    /** every CURRENT interact document; true = a window is left open (look again in [SETTLE_MS]) */
    fun note(msg: JSONObject): Boolean {
        val o = msg.optJSONObject("left")
        val l = o?.optJSONArray("l")
        left = if (l == null) emptyList() else (0 until l.length()).mapNotNull { i ->
            l.optJSONObject(i)?.let { e -> Left(e.optString("w"), e.optString("g")).takeIf { it.win.isNotEmpty() } }
        }
        aimed = o?.optString("w", "")?.ifEmpty { null }
        val row = o?.optString("sec", "").orEmpty(); val col = o?.optInt("col", -1) ?: -1
        cell = if (row.isNotEmpty() && col >= 0) row to col else null
        if (left.isEmpty()) forWin = null
        return any
    }

    /** the tap to send at [now], or null. [room] = the Room on screen, by name; [keep] = a window left open on purpose */
    fun due(room: String, now: Long, keep: (String) -> Boolean = { false }): Tap? {
        val w = aimed; val c = cell
        val its = left.firstOrNull { it.win == w }
        if (w == null || c == null || its == null || room in HomeBack.roomsOf(its.guest) || keep(w)) { forWin = null; return null }
        if (forWin != w) { forWin = w; since = now; tries = 0; tappedAt = 0L }
        if (tries >= TRIES || now - since < SETTLE_MS || (tries > 0 && now - tappedAt < GAP_MS)) return null
        tries++; tappedAt = now
        return Tap(c.first, c.second, w, tries)
    }

    companion object {
        const val SETTLE_MS = 250L
        const val GAP_MS = 700L
        const val TRIES = 4
    }
}
