package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * Sample `legacy` / `legacysel` / `legacyctl` documents as the add-on's Legacy block sends them (Talents.lua l2, TalentsCtl.lua c6). The
 * names are placeholders written for the tests (the room itself draws only the game's words on a device).
 */
object LegacyFixture {
    const val STAGED_ID = 102
    const val LOCK_LINE = "Sample lock line from the game."
    private val ICONS = listOf(136048, 134400, 132090, 136243, 135932, 133784)

    private fun node(t: Int, id: Int, c: Int, r: Int, rk: Int, a: Int, max: Int, st: String, cp: Boolean, cr: Boolean, n: String,
                     to: List<Int> = emptyList(), lit: List<Boolean> = emptyList(), pend: String? = null, sl: Boolean = false) =
        JSONObject().put("t", t).put("id", id).put("c", c).put("r", r).put("rk", rk).put("a", a).put("p", rk).put("max", max)
            .put("st", st).put("cp", cp).put("cr", cr).put("n", n).put("i", ICONS[id % ICONS.size])
            .put("to", JSONArray(to)).put("lit", JSONArray(lit.map { it.toString() })).apply { pend?.let { put("pend", it) }; if (sl) put("sl", true) }

    private fun nodes(staged: Boolean): JSONArray {
        val a = JSONArray()
        // tree 1: a 4 x 4 grid's worth of talents, the top one bought, one staged (+) when [staged]
        a.put(node(1, 101, 1, 0, 1, 1, 1, "full", false, true, "Sample Gatherer", to = listOf(102, 103), lit = listOf(true, true)))
        a.put(node(1, STAGED_ID, 0, 1, if (staged) 1 else 0, 0, 2, if (staged) "part" else "open", true, staged, "Sample Crafter",
            to = listOf(104), lit = listOf(false), pend = if (staged) "+" else null))
        a.put(node(1, 103, 2, 1, 0, 0, 1, "open", true, false, "Sample Seeker", to = listOf(105), lit = listOf(false), sl = true))
        a.put(node(1, 104, 0, 2, 0, 0, 3, "locked", false, false, "Sample Mender"))
        a.put(node(1, 105, 2, 2, 0, 0, 1, "locked", false, false, "Sample Finder", to = listOf(106), lit = listOf(false)))
        a.put(node(1, 106, 1, 3, 0, 0, 1, "grey", false, false, "Sample Master"))
        // trees 2 and 3: two talents each
        a.put(node(2, 201, 1, 0, 0, 0, 1, "open", true, false, "Sample Explorer"))
        a.put(node(2, 202, 1, 1, 0, 0, 1, "locked", false, false, "Sample Wanderer"))
        a.put(node(3, 301, 2, 0, 0, 0, 1, "open", true, false, "Sample Climber"))
        return a
    }

    private fun trees() = JSONArray()
        .put(JSONObject().put("id", 1187).put("n", "Professions").put("i", 136243).put("spent", 1))
        .put(JSONObject().put("id", 1188).put("n", "Adventure").put("i", 132090).put("spent", 0))
        .put(JSONObject().put("id", 1189).put("n", "Progression").put("i", 135932).put("spent", 0).put("nr", true))

    private fun cats() = JSONArray()
        .put(JSONObject().put("id", 1).put("n", "Sample General").put("d", 0).put("na", 4).put("nc", 2).put("kids", 2).put("open", true))
        .put(JSONObject().put("id", 11).put("n", "Sample Leveling").put("d", 1).put("na", 3).put("nc", 2))
        .put(JSONObject().put("id", 12).put("n", "Sample Travel").put("d", 1).put("na", 1).put("nc", 0))
        .put(JSONObject().put("id", 2).put("n", "Sample Quests").put("d", 0).put("na", 6).put("nc", 1).put("kids", 3))

    private fun ach() = JSONArray()
        .put(JSONObject().put("id", 9001).put("n", "Sample First Steps").put("d", "Reach a sample level.").put("i", 136048).put("done", true))
        .put(JSONObject().put("id", 9002).put("n", "Sample Collector").put("d", "Gather sample items.").put("i", 134400)
            .put("pr", JSONObject().put("q", 7).put("r", 20)))
        .put(JSONObject().put("id", 9003).put("n", "Sample Long Road").put("d", "Travel a sample distance.").put("i", 132090))

    private fun rewards() = JSONArray()
        .put(JSONObject().put("lv", 5).put("n", "Sample Title").put("i", 136048).put("d", "A sample title."))
        .put(JSONObject().put("lv", 10).put("n", "Sample Mount").put("i", 132090).put("d", "A sample mount."))
        .put(JSONObject().put("lv", 20).put("n", "Sample Toy").put("i", 134400).put("d", "A sample toy."))
        .put(JSONObject().put("lv", 30).put("n", "Sample Banner").put("i", 135932).put("d", "A sample banner."))

    fun room(section: Int = 1, staged: Boolean = false, tree: Int = 1, combat: Boolean = false, sel: Int? = STAGED_ID): String {
        val l = JSONObject().put("u", true).put("combat", combat).put("sec", section).put("tree", tree).put("renown", 12).put("cap", 40)
            .put("cfg", 77).put("edit", true).put("staged", staged)
            .put("pool", JSONObject().put("have", if (staged) 2 else 3).put("max", 12).put("spent", if (staged) 2 else 1))
            .put("trees", trees()).put("nodes", nodes(staged))
            .put("cats", cats()).put("cat", 11).put("ach", ach()).put("rw", rewards())
        sel?.let { l.put("sel", it) }
        return JSONObject().put("type", "legacy").put("v", "l2").put("l", l).toString()
    }

    fun locked(): String = JSONObject().put("type", "legacy").put("v", "l2")
        .put("l", JSONObject().put("u", false).put("lockw", LOCK_LINE).put("sec", 1).put("tree", 1).put("renown", 0)
            .put("trees", trees()).put("nodes", nodes(false))).toString()

    fun detail(id: Int): String = JSONObject().put("type", "legacysel").put("sel", JSONObject()
        .put("id", id).put("t", 1).put("n", "Sample Crafter").put("i", 134400).put("rk", 1).put("max", 2)
        .put("d", "A sample talent: crafting takes a little less time.").put("dn", "Next rank: a little less again.")
        .put("req", JSONArray()
            .put(JSONObject().put("t", "Sample Gatherer").put("met", true))
            .put(JSONObject().put("t", "Spend 1 Legacy Point").put("met", true)))).toString()

    fun ctl(focus: String, sec: Int = 1, box: String? = null, foot: Int = 1, row: Int = 2, item: Int = 1, card: Int = 1): String =
        JSONObject().put("type", "legacyctl").put("v", "c6").put("c", JSONObject().put("focus", focus).put("sec", sec).put("tree", 1)
            .put("foot", foot).put("row", row).put("item", item).put("card", card).apply { box?.let { put("box", it) } }).toString()
}
