package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * THE PLACEMENT TAP (the user, 2026-12-05, build 1585: "On my tap to cast bar I'm trying to use my sleeping bag and the second click is
 * what places it and it's not working 90% of the time"; the add-on half is TapPad pad28, proven by tools/test_tap_place.py).
 *
 * A thing that is put down on the ground (the sleeping bag, a campfire, a ground-target spell) leaves the game AIMING: its ghost follows
 * the cursor and a left click on the 3D WORLD puts it there. The bar's second tap went to the slot's pad cell again, a frame of ours near
 * the top of the screen, so the game never saw a world click (and the ghost was dragged up there). Now the add-on says when the game aims
 * (`padaim`: on = 1 while its park point is the world's - it lets the stray-press sink there go click-through in that same frame -, n =
 * the aims counted, x / y = the park point in game px), and the SAME slot's next tap goes to that point, as a plain click in front of the
 * character, instead of the slot's cell ([placeAt]; HomeView.castStripTap sends it with TapBridge.tapGame).
 *
 * Only the slot whose tap STARTED the aim: its last tap came before the aim's `on` and at most [WINDOW_MS] before it. Another slot's tap is
 * the player asking for something else and goes to its cell (the game handles that as it always did), and an aim started from the
 * controller is never placed by a bar tap. A tap made from a stale `on` (the aim ended meanwhile) lands on the sink again: nothing happens
 * in the game. Pure apart from its own memory (unit-tested: TapAimTest); any thread (synchronized).
 */
object TapAim {
    /** the aim must start within this of the slot's tap (the document's throttle and slicing: well under a second) */
    const val WINDOW_MS = 3_000L

    /** the add-on's aim now: [n] its count, ([gx], [gy]) the park point in game px, [atMs] when its `on` came (app clock) */
    data class Aim(val n: Int, val gx: Double, val gy: Double, val atMs: Long)

    private var aim: Aim? = null
    private var lastCell: Pair<String, Int>? = null
    private var lastTapAt = 0L

    /** a CURRENT `padaim` document; returns the log line for a change (null = nothing to say) */
    @Synchronized fun onDoc(msg: JSONObject, nowMs: Long): String? {
        val on = msg.optInt("on", 0) == 1
        val gx = msg.optDouble("x", Double.NaN)
        val gy = msg.optDouble("y", Double.NaN)
        val n = msg.optInt("n", 0)
        val was = aim
        aim = if (on && gx.isFinite() && gy.isFinite() && gx >= 0.0 && gy >= 0.0) (if (was?.n == n) was else Aim(n, gx, gy, nowMs)) else null
        return when {
            aim != null && was == null -> "aim on (n $n, park ${"%.1f".format(java.util.Locale.ROOT, gx)},${"%.1f".format(java.util.Locale.ROOT, gy)})"
            aim == null && was != null -> "aim off (n $n)"
            else -> null
        }
    }

    /** a tap on [cell] that went to the cell itself (the bar's ordinary tap) */
    @Synchronized fun tapped(cell: Pair<String, Int>, nowMs: Long) { lastCell = cell; lastTapAt = nowMs }

    /** the game point (game px) a tap on [cell] goes to instead of the cell: the aim this cell's last tap started, else null */
    @Synchronized fun placeAt(cell: Pair<String, Int>, nowMs: Long): Pair<Double, Double>? {
        val a = aim ?: return null
        if (lastCell != cell || lastTapAt > a.atMs || a.atMs - lastTapAt > WINDOW_MS || nowMs < a.atMs) return null
        return a.gx to a.gy
    }

    /** tests and a new game session */
    @Synchronized fun reset() { aim = null; lastCell = null; lastTapAt = 0L }
}
