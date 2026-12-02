package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * Polestar's live objective, the Map list's light blue row (ps1), read from Map.lua's {"type":"pstep"}.
 * ps3 (the user, 2026-11-11: "The polestar tracked quest went missing from my quests"): a step with no fixed spot (talk / use / train
 * goals; Map.lua sends nl = true and no m / x / y) is still a step - the row stays, its A works, the step's quest is still focused;
 * only what needs a place (the goal sent to Polestar's router, the route, the distance) has none: [hasLoc] false.
 * ps4 (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): a quest STARTED BY AN ITEM
 * (Map.lua's it / ih / ic / itn: the accept goal's item, in the bags or not, its icon and name) - [useItem] while it is in the bags:
 * the row reads "Use <item>" and Y uses it (PadMap m132).
 */
class PolestarStep(val title: String?, val words: String?, val kind: String?, val quest: Int, val map: Int, val x: Double, val y: Double,
                   /** ps4 (the user, 2026-11-11: "a polestar objective that is not in my bag and not telling me where to go"): the
                    *  waypoint's world spot (yards, Map.lua's game conversion) and continent, so a map of another zone can mark it;
                    *  NaN / null from an older add-on */
                   val wx: Double = Double.NaN, val wy: Double = Double.NaN, val cont: Int? = null,
                   /** ps4 (ps-noloc-guide): an item-started quest's accept item (Map.lua it / ih / ic / itn) */
                   val itemId: Int = 0, val itemHeld: Boolean = false, val itemIcon: Int = 0, val itemName: String? = null,
                   /** pk1 (the user, 2026-11-12: "we need to make a way to skip a polestar objective"): the add-on can skip Polestar's
                    *  step (Map.lua's sk), and how many skips Previous can still undo (its u) */
                   val skip: Boolean = false, val undo: Int = 0,
                   /** ps7 (the user, 2026-12-01, test 1550: "I REALLY had when we have it like sort of minimized with no objective
                    *  during something thats like "Accept this quest""): Map.lua's a = the step's ONE terse line of what to do
                    *  ("Accept from <NPC>", "Turn in to <NPC>", "Kill Cave Yeti 3/10", Polestar's own words for the rest), qt = an
                    *  accept / turn-in's quest title; null from an older add-on */
                   val action: String? = null, val questTitle: String? = null,
                   /** ps8 (the user's pick, 2026-12-01: "Keep the row, read-only: Home keeps showing the live step with a 'looking
                    *  back' mark"): Map.lua's lb - Polestar is LOOKING at that done step (its Prev / Goto); this doc is the live step's.
                    *  0 = not looking back (or an older add-on) */
                   val lookBack: Int = 0) {
    /** ps8: Polestar looks at a done step; the row shows the live one, marked, and its A is Polestar's own Back */
    val looking: Boolean get() = lookBack > 0
    /** ps7: the card's title - an accept / turn-in's quest, else the step's title, else the goal's words */
    val cardTitle: String? get() = questTitle ?: title ?: words ?: action
    /** ps7: the card's one line - the terse action, else the goal's words (once: never the title again) */
    val cardLine: String? get() = (action ?: words)?.takeIf { it != cardTitle }
    /** the step has a spot of its own (Polestar's waypoint): map, x, y */
    val hasLoc: Boolean get() = map != 0 && !x.isNaN() && !y.isNaN()
    /** ps4: its world spot is known */
    val hasWorld: Boolean get() = hasLoc && !wx.isNaN() && !wy.isNaN() && cont != null
    /** ps4: the step is an item-started quest's accept and the item is in the bags: using it is the step */
    val useItem: Boolean get() = itemId > 0 && itemHeld
    /** what [useItem]'s line reads (terse: the user's rule) */
    fun useLine(): String = "Use " + (itemName ?: "the item")
    /** pk3: the same step with [n] skips left to undo (a pskip answer's count, before the next step doc) */
    fun withUndo(n: Int): PolestarStep = PolestarStep(title, words, kind, quest, map, x, y, wx, wy, cont, itemId, itemHeld, itemIcon,
        itemName, skip, n.coerceAtLeast(0), action, questTitle, lookBack)
    /** what the row's change check compares (words and the item's state) */
    fun sig(): String = "$title|$words|$itemId|$itemHeld|$action|$questTitle|$lookBack"

    /** ps4: where the guidance goes for a held step ([guide]) */
    sealed class Guide {
        /** Polestar's own waypoint */
        class Point(val map: Int, val x: Double, val y: Double) : Guide()
        /** no point of Polestar's, but the step's quest is in the log: that quest's objective areas, as a focused quest */
        class Quest(val q: Int) : Guide()
        object None : Guide()
    }

    companion object {
        /** ps8: the row's mark while Polestar looks back (terse), and its A's word */
        const val LOOKING_BACK = "Looking back"
        const val BACK_WORD = "Back"
        /** the doc's step, or null for {none = true}; a step with no location (nl, or no "m") keeps map 0 and NaN x / y */
        /**
         * ps9 (the user, 2026-12-01, test 1552: "take a look at my screen, my polestar still shows blank"): one log line's words for a
         * step doc - built (its kind, a point or none, looking back, a quest) or none and Map.lua's why (api, steperr, nostep, viewerr,
         * noview, gate, done, nowords, lbdone, err; "-" from an older add-on). Never a name or a title: kinds, flags and the doc tag only
         */
        fun diag(d: JSONObject): String {
            val v = d.optString("v", "?").take(8)
            if (d.optBoolean("none")) return "none (${d.optString("why", "").ifEmpty { "-" }.take(12)}) $v"
            val k = d.optString("k", "").ifEmpty { "-" }.take(12)
            val loc = !d.optBoolean("nl") && d.has("m")
            return "step $k ${if (loc) "point" else "no spot"}${if (d.optInt("lb", 0) > 0) " looking back" else ""}" +
                "${if (d.optInt("q", 0) > 0) " quest" else ""}${if (d.has("a")) " line" else ""} $v"
        }

        fun parse(d: JSONObject): PolestarStep? {
            if (d.optBoolean("none")) return null
            val title = d.optString("t", "").ifEmpty { null }
            val words = d.optString("g", "").ifEmpty { null }
            val loc = !d.optBoolean("nl") && d.has("m")
            // (nothing to show: an older add-on's doc with no step; ps9: a step with only its terse line / quest title still shows)
            if (!loc && title == null && words == null && d.optString("a", "").isEmpty() && d.optString("qt", "").isEmpty()) return null
            return PolestarStep(title, words, d.optString("k", "").ifEmpty { null }, d.optInt("q", 0),
                if (loc) d.optInt("m", 0) else 0,
                if (loc) d.optDouble("x", Double.NaN) else Double.NaN,
                if (loc) d.optDouble("y", Double.NaN) else Double.NaN,
                if (loc) d.optDouble("wx", Double.NaN) else Double.NaN,
                if (loc) d.optDouble("wy", Double.NaN) else Double.NaN,
                if (loc && d.has("c")) d.optInt("c") else null,
                itemId = d.optInt("it", 0).coerceAtLeast(0), itemHeld = d.optBoolean("ih", false),
                itemIcon = d.optInt("ic", 0).coerceAtLeast(0), itemName = d.optString("itn", "").ifEmpty { null },
                skip = d.optBoolean("sk", false), undo = d.optInt("u", 0).coerceAtLeast(0),
                action = d.optString("a", "").ifEmpty { null }, questTitle = d.optString("qt", "").ifEmpty { null },
                lookBack = d.optInt("lb", 0).coerceAtLeast(0))
        }

        /**
         * ps4 (the user's approved fallback, 2026-11-11): the held step's guidance - Polestar's point when it has one (it wins); else,
         * its quest in the log ([inLog]), that quest's objective areas exactly as a focused quest's; else nothing (Polestar guides it
         * itself: a talk / an item to use, shown on the row)
         */
        fun guide(st: PolestarStep?, inLog: (Int) -> Boolean): Guide = when {
            st == null -> Guide.None
            st.hasLoc -> Guide.Point(st.map, st.x, st.y)
            st.quest > 0 && inLog(st.quest) -> Guide.Quest(st.quest)
            else -> Guide.None
        }
    }
}
