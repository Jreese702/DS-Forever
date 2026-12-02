package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * THE AUCTION HOUSE'S Y (the user 2026-12-02: "on the AH I want the Y glyph to be tied to the search bar instead of the reset button").
 * Interact i179: on the Buy tab with no item open and the Filter list shut, Y (PAD4) opens the search box, the same press as a finger
 * on it (the keyboard on the word); Reset keeps its button over the categories (a touch, or A on it) with no glyph. The glyph name is
 * an ACTION ("rev_y" = the action Y), so [Glyphs.translate] draws it in the player's chosen button set. Pure.
 */
object AhSearchY {
    const val GLYPH = "rev_y"
    const val CMD = "ahedit text"

    /** the auction document [au] is where the add-on's Y opens the search box (its own condition: Buy tab, no item, Filter shut) */
    fun applies(au: JSONObject): Boolean {
        val tab = au.optString("tab", "browse")
        return tab == "browse" && au.optJSONObject("item") == null && au.optJSONObject("search")?.optBoolean("open") != true
    }
}
