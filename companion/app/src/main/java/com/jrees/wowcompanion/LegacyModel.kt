package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE LEGACY ROOM's data (feat/legacy-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; the picks:
 * Legacy = "Own room" (Trees / Challenges / Rewards), opened from the pause wheel's Legacy slice, greyed with the game's line until Legacy
 * is unlocked, and a door in the Talents room; "All 3 pages, in steps").
 *
 * From the add-on's Legacy block (WowCompanionSpells/Talents.lua l2, TalentsCtl.lua's Legacy controller half c6, Book.lua b104's page):
 * `legacy` (the room: the lock, the three trees and every visible talent placed on its 4 x 4 grid, the pool, the section's challenges or
 * rewards), `legacysel` (the chosen talent's own words), `legacyctl` (where the controller is), `legacyack` (each action's answer, then
 * "applied"). Nothing is drawn from memory: every name, icon, rank and text is the game's.
 *
 * TOUCH: the Spells room's guest holds the controller on its "legacy" page, and while it does the `talents` / `talentn` pad rows are the
 * Legacy room's (the pad is full: COLLECTIONS_LEGACY_PLAN.md section 6). Opening it from elsewhere = Book's page-4 code 6, then op 0.
 */
object LegacyModel {
    // the `talents` row's columns on the Legacy page (Talents.lua's Legacy OPS)
    const val OP_ADD = 2
    const val OP_REMOVE = 3
    const val OP_UNDO = 4
    const val OP_APPLY = 5           // only after the room's own box, which names the changes
    const val OP_TREE_1 = 6          // 6, 7, 8 = tree 1, 2, 3
    // 9 was Reset (gone, the user 2026-12-24: applied Legacy points come out "only at a trainer"); not to be used again
    const val OP_CLOSE_BOX = 10      // a touch on Cancel in a box the CONTROLLER opened (no game action)
    const val OP_SECTION_1 = 11      // 11, 12, 13 = Trees, Challenges, Rewards
    /** page-4 only: open (take by touch) / close / the test build's first-run probe */
    const val OP_OPEN = 0
    const val OP_CLOSE = 1
    const val OP_PROBE = 14
    // the `talentn` row's columns on the Legacy page
    const val CELL_COLS = 4
    const val CELLS = 16
    const val CAT_ROW_0 = 16
    const val CAT_ROWS = 20
    /** Book b104: the Legacy room's page-4 code, its only one (7-10 given back for the Collections room; PadMapModel.PAGE4_CODES) */
    const val P4_LEGACY = PadMapModel.P4_LEGACY

    val SECTIONS = listOf("Trees", "Challenges", "Rewards")

    /** the taps of one Legacy op through Book's fourth page (39, 38, 0, 6, then the op): the way in from any room */
    fun opCells(op: Int): List<Pair<String, Int>> = PadMapModel.page4(P4_LEGACY) + (PadMapModel.ROW_PADTAB to op)

    enum class State { FULL, PART, OPEN, LOCKED, GREY }

    data class TreeTab(val id: Int, val name: String, val icon: Int, val spent: Int)
    data class Pool(val have: Int, val max: Int, val spent: Int)

    data class Node(
        val tree: Int,              // 1-based, the game's order (Professions, Adventure, Progression)
        val id: Int,
        val col: Int?, val row: Int?,
        val rank: Int, val active: Int?, val bought: Int?, val max: Int,
        val state: State, val canAdd: Boolean, val canRemove: Boolean,
        val name: String?, val icon: Int,
        val to: List<Int>, val lit: List<Boolean>,
        val pending: Char?,
        val choice: Boolean,        // a choice node (the game's Selection): Add takes the one entry the game offers
    )

    data class Cat(val id: Int, val name: String, val depth: Int, val count: Int, val done: Int, val kids: Int?, val open: Boolean)
    data class Challenge(val id: Int, val name: String, val text: String?, val icon: Int, val done: Boolean, val have: Int?, val need: Int?)
    data class Reward(val level: Int, val name: String?, val icon: Int, val text: String?, val toast: String?)

    data class Room(
        val version: String,
        val unlocked: Boolean,
        val lockText: String?,      // the game's own line while it is locked
        val combat: Boolean,
        val section: Int,           // 1 Trees, 2 Challenges, 3 Rewards (the add-on's)
        val tree: Int,              // the tree on show (1-based)
        val config: Int?,
        val editable: Boolean?, val whyNot: String?,
        val staged: Boolean,
        val pool: Pool?,
        val renown: Int,            // the Legacy Points earned (the reward track's renown)
        val cap: Int?,              // every Legacy Point there is to earn now (GetMaxAvailableTraitCurrency)
        val trees: List<TreeTab>,
        val nodes: List<Node>,
        val cats: List<Cat>,
        val cat: Int?,
        val challenges: List<Challenge>,
        val rewards: List<Reward>,
        val selected: Int?,
    )

    data class Need(val text: String, val met: Boolean)
    data class Detail(val id: Int?, val tree: Int?, val name: String?, val icon: Int, val rank: Int, val max: Int,
                      val text: String?, val next: String?, val needs: List<Need>)

    /** Where the controller is (TalentsCtl.lua's Legacy half). focus: sections, trees, grid, foot, cats, list, cards. */
    data class Ctl(val focus: String, val section: Int, val tree: Int, val foot: Int, val box: String?, val row: Int, val item: Int,
                   val card: Int, val busy: Boolean, val locked: Boolean, val note: String?)   // foot: 1 Undo, 3 Apply (2 was Reset, before c7)

    data class Ack(val op: String, val ok: Boolean, val why: String?, val id: Int?) {
        /** the game's verdict on an Apply, or its refusal: nothing is under way any more */
        val endsApply: Boolean get() = op == "applied" || (op == "apply" && !ok)
    }
    data class Change(val id: Int, val name: String, val from: Int, val to: Int)

    // ------------------------------------------------------------------------------------------ parsing

    private fun objects(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    private fun ints(a: JSONArray?): List<Int> = if (a == null) emptyList() else (0 until a.length()).map { a.optInt(it) }
    private fun bools(a: JSONArray?): List<Boolean> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) == "true" }
    private fun intOrNull(o: JSONObject, k: String): Int? = if (o.has(k)) o.optInt(k, 0) else null
    private fun textOrNull(o: JSONObject, k: String): String? = o.optString(k, "").takeIf { it.isNotEmpty() }
    private fun state(s: String): State = when (s) { "full" -> State.FULL; "part" -> State.PART; "open" -> State.OPEN; "grey" -> State.GREY; else -> State.LOCKED }
    private fun pend(s: String): Char? = when (s) { "+" -> '+'; "-" -> '-'; else -> null }

    fun parse(msg: JSONObject): Room? {
        if (msg.optString("type") != "legacy") return null
        val l = msg.optJSONObject("l") ?: return null
        val pool = l.optJSONObject("pool")
        return Room(
            version = msg.optString("v", "?"),
            unlocked = l.optBoolean("u", false),
            lockText = textOrNull(l, "lockw"),
            combat = l.optBoolean("combat", false),
            section = l.optInt("sec", 1).coerceIn(1, 3),
            tree = l.optInt("tree", 1).coerceIn(1, 3),
            config = intOrNull(l, "cfg"),
            editable = if (l.has("edit")) l.optBoolean("edit", true) else null,
            whyNot = textOrNull(l, "why"),
            staged = l.optBoolean("staged", false),
            pool = pool?.let { Pool(it.optInt("have", 0), it.optInt("max", 0), it.optInt("spent", 0)) },
            renown = l.optInt("renown", 0),
            cap = intOrNull(l, "cap"),
            trees = objects(l.optJSONArray("trees")).map {
                TreeTab(it.optInt("id", 0), it.optString("n", ""), it.optInt("i", 0), it.optInt("spent", 0))
            },
            nodes = objects(l.optJSONArray("nodes")).mapNotNull { o ->
                val id = o.optInt("id", 0)
                if (id <= 0) null else Node(
                    tree = o.optInt("t", 0), id = id, col = intOrNull(o, "c"), row = intOrNull(o, "r"),
                    rank = o.optInt("rk", 0), active = intOrNull(o, "a"), bought = intOrNull(o, "p"),
                    max = o.optInt("max", 1).coerceAtLeast(1), state = state(o.optString("st", "")),
                    canAdd = o.optBoolean("cp", false), canRemove = o.optBoolean("cr", false),
                    name = textOrNull(o, "n"), icon = o.optInt("i", 0),
                    to = ints(o.optJSONArray("to")), lit = bools(o.optJSONArray("lit")),
                    pending = pend(o.optString("pend", "")), choice = o.optBoolean("sl", false),
                )
            },
            cats = objects(l.optJSONArray("cats")).mapNotNull { o ->
                val id = o.optInt("id", 0)
                if (id == 0) null else Cat(id, o.optString("n", ""), o.optInt("d", 0), o.optInt("na", 0), o.optInt("nc", 0),
                    intOrNull(o, "kids"), o.optBoolean("open", false))
            },
            cat = intOrNull(l, "cat"),
            challenges = objects(l.optJSONArray("ach")).mapNotNull { o ->
                val id = o.optInt("id", 0)
                val pr = o.optJSONObject("pr")
                if (id <= 0) null else Challenge(id, o.optString("n", ""), textOrNull(o, "d"), o.optInt("i", 0), o.optBoolean("done", false),
                    pr?.let { intOrNull(it, "q") }, pr?.let { intOrNull(it, "r") })
            },
            rewards = objects(l.optJSONArray("rw")).map { o ->
                Reward(o.optInt("lv", 0), textOrNull(o, "n"), o.optInt("i", 0), textOrNull(o, "d"), textOrNull(o, "td"))
            },
            selected = intOrNull(l, "sel"),
        )
    }

    fun parseSel(msg: JSONObject): Detail? {
        if (msg.optString("type") != "legacysel") return null
        val s = msg.optJSONObject("sel") ?: return null
        return Detail(
            id = intOrNull(s, "id")?.takeIf { it > 0 }, tree = intOrNull(s, "t"), name = textOrNull(s, "n"), icon = s.optInt("i", 0),
            rank = s.optInt("rk", 0), max = s.optInt("max", 1).coerceAtLeast(1), text = textOrNull(s, "d"), next = textOrNull(s, "dn"),
            needs = objects(s.optJSONArray("req")).mapNotNull { o -> textOrNull(o, "t")?.let { Need(it, o.optBoolean("met", false)) } },
        )
    }

    fun parseCtl(msg: JSONObject): Ctl? {
        if (msg.optString("type") != "legacyctl") return null
        val c = msg.optJSONObject("c") ?: return null
        return Ctl(
            focus = c.optString("focus", "sections").ifEmpty { "sections" },
            section = c.optInt("sec", 1).coerceIn(1, 3), tree = c.optInt("tree", 1).coerceIn(1, 3), foot = c.optInt("foot", 1).coerceIn(1, 3),
            box = c.optString("box", "").takeIf { it == "apply" || it == "undo" },
            row = c.optInt("row", 1).coerceAtLeast(1), item = c.optInt("item", 1).coerceAtLeast(1), card = c.optInt("card", 1).coerceAtLeast(1),
            busy = c.optBoolean("busy", false), locked = c.optBoolean("lock", false), note = textOrNull(c, "note"),
        )
    }

    fun parseAck(msg: JSONObject): Ack? {
        if (msg.optString("type") != "legacyack") return null
        val op = msg.optString("op", "")
        if (op.isEmpty()) return null
        return Ack(op, msg.optBoolean("ok", false), textOrNull(msg, "why"), intOrNull(msg, "id"))
    }

    // ------------------------------------------------------------------------------------------ the room's questions

    /** one tree's placed talents, top row first */
    fun tree(r: Room, index: Int): List<Node> =
        r.nodes.filter { it.tree == index && it.col != null && it.row != null }.sortedWith(compareBy({ it.row }, { it.col }))

    fun find(r: Room, id: Int): Node? = r.nodes.firstOrNull { it.id == id }

    fun arrows(r: Room, index: Int): List<Triple<Node, Node, Boolean>> {
        val placed = tree(r, index)
        return placed.flatMap { from ->
            from.to.mapIndexedNotNull { k, toId ->
                val to = placed.firstOrNull { it.id == toId } ?: return@mapIndexedNotNull null
                Triple(from, to, from.lit.getOrElse(k) { false })
            }
        }
    }

    /** what Apply would make the character's: every talent whose shown rank is not the one in force */
    fun changes(r: Room): List<Change> = r.nodes.mapNotNull { n ->
        val from = n.active ?: return@mapNotNull null
        if (n.pending == null && from == n.rank) null else Change(n.id, n.name ?: "?", from, n.rank)
    }

    /** the `talentn` column of a grid place on the tree on show; null off the 4 x 4 grid */
    fun cell(col: Int, row: Int): Int? = if (col in 0 until CELL_COLS && row in 0 until CELLS / CELL_COLS) col + CELL_COLS * row else null

    /** the `talentn` column of a category row (0-based); null past the last the row can carry */
    fun catCell(index: Int): Int? = if (index in 0 until CAT_ROWS) CAT_ROW_0 + index else null

    /** "23 / 60": the Legacy Points earned of all there are now (the game's LEGACY_POINTS_CURR_MAX) */
    fun pointsLine(r: Room): String = "Legacy Points ${r.renown} / ${r.cap ?: r.renown}"

    /** the reward track's fill 0..1 as the game lays it (LegacyRewardTrackPageMixin's static track, four cards or fewer): the cards
     *  at 12 / 38 / 63 / 88 %, the fill piecewise between them, before the first from the left edge */
    val CARD_AT = listOf(0.12f, 0.38f, 0.63f, 0.88f)
    fun trackFill(levels: List<Int>, renown: Int): Float {
        if (levels.isEmpty()) return 0f
        val pos = CARD_AT.take(levels.size)
        var reached = -1
        for ((i, lv) in levels.withIndex()) if (renown >= lv) reached = i
        if (reached < 0) return pos[0] * renown.toFloat() / levels[0].coerceAtLeast(1)
        if (reached >= levels.size - 1) return pos[reached]
        val from = pos[reached]; val to = pos[reached + 1]
        val span = (levels[reached + 1] - levels[reached]).coerceAtLeast(1)
        return from + (to - from) * (renown - levels[reached]).toFloat() / span
    }

    /**
     * THE WHEEL'S LEGACY SLICE (the user's pick: "greyed with the game's line until unlocked"): null = it can be picked (unlocked, or the
     * add-on has not said yet: an older add-on set opens the room, which then waits for the game), else the game's own line
     */
    fun wheelOff(r: Room?): String? = if (r == null || r.unlocked) null else (r.lockText ?: LOCKED_FALLBACK)
    const val LOCKED_FALLBACK = "This feature becomes available when your first character reaches level 25."

    /** the first-run probe is asked once per app run, in a TEST build only, the first time the room opens (never in a release) */
    fun probeDue(testBuild: Boolean, askedThisRun: Boolean): Boolean = testBuild && !askedThisRun
}
