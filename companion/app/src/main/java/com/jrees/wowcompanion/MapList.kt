package com.jrees.wowcompanion

import kotlin.math.abs

/**
 * THE MAP MODULE'S LIST, top to bottom (pure: no Android types). The user, 2026-10-16: "I want an untracked quest section under my
 * tracked quests, with tabs dividing them similar to in the quests book. all of them should be collapsed by default. They should be
 * sorted by Current zone->Class/Profession quests->closest to current level. above the quests should be my own Character Portrait".
 *
 *   [Item.Me]         the player's portrait (highlighted: the map centres on the player; A: the game's own player menu)
 *   [Item.Member]     the party's members (2026-12-12), each a row: A puts the custom pin on them, and it follows them
 *   [Item.PsHead]     pg1 / D6: "Polestar · No guide" (or the guide's zone) while Polestar has no row - a header, not a cursor stop
 *   [Item.Polestar]   Polestar's objective, the light blue row (its own ribbon heads it: "Polestar · <zone>")
 *   [Item.Pin]        the custom pin ([CustomPin]): "Custom pin", its zone and distance; A focus / unfocus, X clear
 *   [Item.Tracked]    the tracked quests, as before (their order is the view's: the focused one on top)
 *   [Item.Recipe]     the tracked recipes ([TrackedRecipes]; the user, 2026-12-08: "The track recipe button should track it in our quests
 *                     tracker"): under the tracked quests; A opens it in the Professions room, X untracks it
 *   [Item.Guide]      the tracked LevelSmith guide ([TrackedTasks]; the user, 2026-12-10: "it makes sense for us to be able to track
 *                     things like the guied in professions"): beside the tracked recipes; A opens its Guide tab, X untracks it
 *                     THE FOCUSED TASK (the same request: "that tracking should become the active focused ttask/quest on the home"): the
 *                     recipe or guide tracked last ([TrackedTasks.focus]) stands above the tracked quests, in the focused quest's spot
 *   [Item.Section]    the "Untracked" line (not a cursor stop)
 *   [Item.Group]      one tab per quest-log header (the game's own headers, as the quest book groups them), closed until opened
 *   [Item.Untracked]  the quests of an open tab
 *
 * Tab order: the zone the player is in (the headers of the quests whose marker is on the player's map, then the zone's and subzone's
 * own names), then the class and profession headers (the add-on names them: the player's class and skill lines), then the rest by
 * the level of their quest nearest the player's (the log's order on a tie). Inside a tab: nearest the player's level first.
 * Every item has a [Item.key]: a quest its id, the portrait [ME], a tab [groupKey] (negative, so never a quest's).
 */
object MapList {
    const val ME = -1
    private const val SECTION = -2
    /** Polestar's own objective (ps1; the user, 2026-11-11: "a light blue objective to select from the tracker list"): below every tab's key */
    const val POLESTAR = -2_000_000_000
    /** pg1 (the user, 2026-11-16: "I need some kind of header in the quests menu of the homeroom map indicating that it is the polestar
     *  objective"; D6): the header alone, while Polestar is the tracker and has no row (no guide, or nothing to do now): never a stop */
    const val PS_HEAD = -2_000_000_001
    /** the custom pin's row ([CustomPin]; the user, 2026-11-30: "add it to my tracker list kind of like the polestar objective") */
    const val PIN = -2_000_000_002
    /** the tracked LevelSmith guide's row ([TrackedTasks]) */
    const val GUIDE = -2_000_000_003
    /** a tracked recipe's key: [RECIPE_BASE] - its id (below every tab's key, above Polestar's) */
    const val RECIPE_BASE = -1_200_000_000
    fun recipeKey(id: Int): Int = RECIPE_BASE - id
    fun isRecipe(key: Int): Boolean = key <= RECIPE_BASE && key > RECIPE_BASE - 100_000_000
    /** a party member's row ([Item.Member]; the user, 2026-12-12: "can we add party members to my list of things below myself in my
     *  map module. I want to be able to select them as a custom pin"): [MEMBER_BASE] - its name's hash, so the cursor stays on that
     *  member when others join or leave (below every tab's key, between the recipes' and Polestar's) */
    const val MEMBER_BASE = -1_500_000_000
    fun memberKey(name: String): Int = MEMBER_BASE - (name.hashCode() and 0xFFFFFF)
    fun isMember(key: Int): Boolean = key <= MEMBER_BASE && key > MEMBER_BASE - 0x1000000
    fun recipeId(key: Int): Int = if (isRecipe(key)) RECIPE_BASE - key else 0

    sealed class Item {
        abstract val key: Int
        object Me : Item() { override val key = ME }
        /** a party member, by name: right under the portrait */
        data class Member(val name: String) : Item() { override val key get() = memberKey(name) }
        object Polestar : Item() { override val key = POLESTAR }
        object PsHead : Item() { override val key = PS_HEAD }
        /** the custom pin ([CustomPin]): under Polestar's row, above the tracked quests */
        object Pin : Item() { override val key = PIN }
        data class Tracked(val id: Int) : Item() { override val key get() = id }
        /** a tracked recipe ([TrackedRecipes]), by its recipe id */
        data class Recipe(val id: Int) : Item() { override val key get() = recipeKey(id) }
        /** the tracked LevelSmith guide ([TrackedTasks]) */
        object Guide : Item() { override val key = GUIDE }
        data class Section(val count: Int) : Item() { override val key get() = SECTION }
        data class Group(val zone: String, val count: Int, val open: Boolean) : Item() { override val key get() = groupKey(zone) }
        data class Untracked(val id: Int, val zone: String) : Item() { override val key get() = id }
    }

    /** one untracked quest of the log: its id, its log header, its level, whether its marker is on the player's map */
    class Entry(val id: Int, val zone: String, val level: Int?, val here: Boolean)

    /** a tab's cursor key: negative and below the portrait's and the section's */
    fun groupKey(zone: String): Int = -(3 + (zone.hashCode() and 0x3fffffff))

    /** a key that is a tab's */
    fun isGroup(key: Int): Boolean = key <= -3 && key != POLESTAR && key != PS_HEAD && key != PIN && key != GUIDE && !isRecipe(key) &&
        !isMember(key)

    private fun gap(e: Entry, plv: Int?): Int = if (e.level == null || plv == null) Int.MAX_VALUE else abs(e.level - plv)

    /**
     * The tabs in their order, each with its quests in theirs. [current] = the names of the player's zone and subzone; [special] =
     * the headers that are the player's class or professions.
     */
    fun groups(log: List<Entry>, plv: Int?, current: Collection<String>, special: Collection<String>): List<Pair<String, List<Int>>> {
        val byZone = LinkedHashMap<String, MutableList<Entry>>()
        for (e in log) if (e.id > 0) byZone.getOrPut(e.zone.ifEmpty { MapQuestBook.OTHER }) { ArrayList() }.add(e)
        val here = LinkedHashSet<String>()
        for ((z, es) in byZone) if (es.any { it.here }) here.add(z)
        for (z in current) if (z.isNotEmpty() && byZone.containsKey(z)) here.add(z)
        val order = byZone.keys.toList()
        fun nearest(z: String): Int = byZone[z]!!.minOf { gap(it, plv) }
        fun rank(z: String): Int = when { z in here -> 0; z in special -> 1; else -> 2 }
        val sorted = order.sortedWith(compareBy<String>({ rank(it) }, { if (rank(it) == 0) here.indexOf(it) else nearest(it) },
            { order.indexOf(it) }))
        return sorted.map { z ->
            val es = byZone[z]!!
            z to es.sortedWith(compareBy<Entry>({ gap(it, plv) }, { es.indexOf(it) })).map { it.id }
        }
    }

    /**
     * the whole list; [isOpen] says which tabs the player opened (none is, until then). [merged] (a quest id, 0 none): the light blue
     * row stands for that quest ([PolestarMerge]; the user, 2026-11-11: "consolidate that into one"), so its own row - tracked or in
     * a tab - is left out (a tab it empties goes too): every key stays once. [guide] = the tracked LevelSmith guide's row; [task] = the
     * focused task's key (a recipe's [recipeKey] or [GUIDE], 0 none): its row stands above the tracked quests, the focused quest's spot.
     */
    fun items(me: Boolean, tracked: List<Int>, groups: List<Pair<String, List<Int>>>, polestar: Boolean = false,
              merged: Int = 0, psHead: Boolean = false, pin: Boolean = false, recipes: List<Int> = emptyList(),
              guide: Boolean = false, task: Int = 0, members: List<String> = emptyList(), isOpen: (String) -> Boolean): List<Item> {
        val out = ArrayList<Item>()
        val m = if (polestar) merged else 0
        val tabs = if (m > 0) groups.map { (z, ids) -> z to ids.filter { it != m } }.filter { it.second.isNotEmpty() } else groups
        if (me) out.add(Item.Me)
        for (n in members.distinct()) if (n.isNotEmpty()) out.add(Item.Member(n))   // the party, under the portrait
        if (polestar) out.add(Item.Polestar)            // above the tracked quests: Polestar's objective, the light blue row
        else if (psHead) out.add(Item.PsHead)           // pg1: no row, the header alone (never a stop)
        if (pin) out.add(Item.Pin)                      // the custom pin (CustomPin): like Polestar's objective, above the quests
        val tasks = ArrayList<Item>()
        if (guide) tasks.add(Item.Guide)
        for (id in recipes) if (id > 0) tasks.add(Item.Recipe(id))
        val top = if (task != 0) tasks.firstOrNull { it.key == task } else null
        if (top != null) out.add(top)                   // the focused task: the focused quest's spot, above the quests
        for (id in tracked) if (m == 0 || id != m) out.add(Item.Tracked(id))
        for (t in tasks) if (t !== top) out.add(t)      // the tracked guide and recipes, under the quests
        if (tabs.isNotEmpty()) {
            out.add(Item.Section(tabs.sumOf { it.second.size }))
            for ((z, ids) in tabs) {
                val open = isOpen(z)
                out.add(Item.Group(z, ids.size, open))
                if (open) for (id in ids) out.add(Item.Untracked(id, z))
            }
        }
        return out
    }

    /** the cursor's stops, in order (the section line is none, nor Polestar's lone header) */
    fun stops(items: List<Item>): List<Int> = items.filter { it !is Item.Section && it !is Item.PsHead }.map { it.key }

    /** the untracked quests the list shows */
    fun untracked(items: List<Item>): Set<Int> = items.filterIsInstance<Item.Untracked>().map { it.id }.toSet()
}
