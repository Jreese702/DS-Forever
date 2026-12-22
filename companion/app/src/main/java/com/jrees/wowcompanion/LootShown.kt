package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * fix/de-loot-once (the user, 2026-12-08, on test 1610: "the loot window still flashes twice when disenchanting, once to show the loot and
 * another blank window after including the loot all button on it."): A LOOT WINDOW WITH NOTHING IN IT IS NEVER DRAWN.
 *
 * The interact document may carry a loot window whose every slot is gone: the game clears the last slot (LOOT_SLOT_CLEARED) a round trip
 * before it closes the window (LOOT_CLOSED), and the add-on keeps the window (and its hold on the pad) until then. The compact window drew
 * that as an empty frame with its Loot All - over the Disenchant grid, a second, blank window. Now such a window is no window: the view
 * plays its close from the last window that had items (InteractView.update) and draws nothing more. Make Space is always drawn (it only
 * opens when items stay).
 */
object LootShown {
    /** the document's loot window [loot] is drawn: Make Space always, the compact window only with at least one item in it */
    fun drawn(loot: JSONObject?): Boolean =
        loot != null && (loot.has("space") || (loot.optJSONArray("items")?.length() ?: 0) > 0)

    /** what the view shows is the loot window or its ending alone (InteractView.looting): the window is [open], or [none] is open and the
     *  [last] one was a loot window, with no quest log's end still playing ([questEnd]). Any other window open = no */
    fun alone(open: Boolean, none: Boolean, last: Boolean, questEnd: Boolean): Boolean = open || (none && last && !questEnd)
}
