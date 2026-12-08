package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE QUESTIE TAB OF THE QUESTS ROOM (feat/questie-tab; pure: no Android types; dsforever/src/test QuestieTabTest). The user, 2026-12-08:
 * "I want to add a tab to the quests room for questie where I can veiw the quest chains and my complete quests and stuff." Their picks,
 * all four, as the tab's four views (sub-tabs on a row of their own under the room's tab row):
 *  - QUEST CHAINS: pick a chain and see its whole run - the done steps ticked, the current one lit, the next ones after it;
 *  - COMPLETED: every quest this character has turned in, grouped by zone, with a count;
 *  - AVAILABLE HERE: the quests of the player's map they can pick up and have not done (Quests' qdbavail, the Map's "!" source);
 *  - ZONE PROGRESS: per zone, the quests done out of the quests this character can take there.
 * Shown only while QuestieDB (a SOFT dependency: the player's own install, read at runtime) is loaded: Quests.lua q83's {"type":"qie"}
 * says ok. Its documents come while the room shows: the header "qie" (zone progress, page counts), "qiedone" pages, "qiechain" pages
 * ([Book]). Nothing is ever sent from here: the tab only reads.
 * The controller ([Cursor]): Up / Down along the list (Up from its top onto the view row, Up again onto the room's tab row); on the view
 * row Left / Right open the view before / after (no wrap, the house rule); A on a chain looks at its steps (Right too, Left / B back), on
 * a completed or available quest shows its chain, on a zone shows its completed quests; B leaves the room. LB / RB stay the room's.
 * Quest and zone names are drawn as the game (or QuestieDB) gives them, never through Tr.t; our words are the constants below.
 */
object QuestieTab {
    const val TAB = "Questie"

    enum class View(val word: String) { CHAINS("Quest chains"), DONE("Completed"), HERE("Available here"), ZONES("Zone progress") }

    const val WAITING = "Waiting for QuestieDB"
    const val READING = "Reading QuestieDB"
    const val NO_CHAINS = "No quest chains yet"
    const val NONE_DONE = "No completed quests yet"
    const val NONE_HERE = "Nothing new to pick up here"
    const val NO_ZONES = "No zones yet"
    const val OTHER = "Other"
    const val IN_LOG = "In your log"
    const val CAN_START = "Available here"
    const val STARTED = "Started"
    const val FINISHED = "Finished"
    const val LOOK_STEPS = "Look at steps"
    const val SHOW_CHAIN = "Show chain"
    const val SHOW_QUESTS = "Show quests"
    const val NO_CHAIN = "Not part of a chain"
    const val CURRENT = "Current"
    const val NEXT = "Next"
    const val SOON = "Soon"
    const val LOW = "Low level"
    const val REPEATABLE = "Repeatable"
    const val YOU_ARE_HERE = "You are here"
    const val BACK = "Back"
    const val STEP_OF = "Step %s / %s"
    const val LEVEL_N = "Level %s"
    const val DONE_OF = "%s / %s done"
    const val FROM = "From %s"
    const val QUESTS_N = "%s quests"

    /** every label the tab draws (QuestieTabTest reads them against es / fr) */
    val WORDS = View.values().map { it.word } + listOf(WAITING, READING, NO_CHAINS, NONE_DONE, NONE_HERE, NO_ZONES, OTHER, IN_LOG, STARTED,
        FINISHED, LOOK_STEPS, SHOW_CHAIN, SHOW_QUESTS, NO_CHAIN, CURRENT, NEXT, SOON, LOW, REPEATABLE, YOU_ARE_HERE, BACK)
    val TEMPLATES = listOf(STEP_OF, LEVEL_N, DONE_OF, FROM, QUESTS_N)

    fun fill(t: String, vararg v: Any): String = PolestarTab.fill(t, *v)

    // ---------------------------------------------------------------- the documents
    /** one chain step: [st] 2 done, 1 in the log (the current one), 0 not yet */
    data class Step(val id: Int, val name: String, val lv: Int, val st: Int)
    /** one completed quest: its zone (QuestieDB's area id, 0 = other) and its chain's place (1-based, 0 = none) */
    data class Done(val id: Int, val name: String, val zone: Int, val lv: Int, val chain: Int)
    data class Zone(val key: Int, val done: Int, val total: Int, val lv: Int, val map: Int)
    /** one quest of the map the player can pick up (qdbavail): [flags] 1 low level, 2 repeatable, 4 soon, 8 a holiday's */
    data class Here(val id: Int, val name: String, val lv: Int, val flags: Int, val map: Int, val x: Double, val y: Double, val giver: String?)

    class Book {
        /** null: never heard (no tab); false: QuestieDB is not there (no tab); true: the tab shows */
        var ok: Boolean? = null; private set
        /** QuestieDB's index is still being built in the game */
        var reading = false; private set
        var set = -1; private set
        var pages = 0; private set
        var chainPages = 0; private set
        /** the completed quests' count (the header's) */
        var total = 0; private set
        var zones: List<Zone> = emptyList(); private set
        private val names = HashMap<Int, String>()
        /** the player's map when the add-on built the documents, and its name */
        var hereMap = 0; private set
        var hereName: String? = null; private set
        private val donePages = HashMap<Int, List<Done>>()
        private val chainPageMap = HashMap<Int, List<List<Step>>>()
        /** the latest qdbavail (the player's map's available quests) */
        var hereList: List<Here> = emptyList(); private set
        /** every change bumps it (the rows are kept per [rev]) */
        var rev = 0; private set

        fun shows(): Boolean = ok == true
        fun zoneName(z: Int): String? = names[z]
        /** every page of the set is in */
        fun complete(): Boolean = (1..pages).all { donePages.containsKey(it) } && (1..chainPages).all { chainPageMap.containsKey(it) }

        /** one document; true = it was the tab's (the room redraws) */
        fun onDoc(d: JSONObject): Boolean {
            when (d.optString("type")) {
                "qie" -> header(d)
                "qiedone" -> { if (!samePage(d)) return true; donePages[d.optInt("p")] = doneRows(d.optJSONArray("q")) }
                "qiechain" -> { if (!samePage(d)) return true; chainPageMap[d.optInt("p")] = chainRows(d.optJSONArray("c")) }
                "qdbavail" -> { if (d.has("err") || !d.has("q")) return false; hereList = hereRows(d) }
                else -> return false
            }
            rev++; cache.clear()
            return true
        }

        private fun header(d: JSONObject) {
            if (!d.optBoolean("ok")) { ok = false; reading = false; clear(); return }
            ok = true
            if (d.optString("st") == "indexing") { reading = true; return }
            if (d.has("err")) { reading = false; return }
            reading = false
            val s = d.optInt("set", -1)
            if (s < set) return                                  // an older set's header (a replay out of order): never back to it
            if (s != set) { set = s; donePages.clear(); chainPageMap.clear() }
            pages = d.optInt("n"); chainPages = d.optInt("c"); total = d.optInt("t")
            hereMap = d.optInt("hm"); hereName = d.optString("hn").takeIf { it.isNotEmpty() }
            names.clear()
            d.optJSONObject("zn")?.let { zn -> for (k in zn.keys()) k.toIntOrNull()?.let { names[it] = zn.optString(k) } }
            val z = ArrayList<Zone>()
            d.optJSONArray("z")?.let { a ->
                for (i in 0 until a.length()) {
                    val r = a.optJSONArray(i) ?: continue
                    z += Zone(r.optInt(0), r.optInt(1), r.optInt(2), r.optInt(3), r.optInt(4))
                }
            }
            zones = z
        }

        /** a page of this set; a page of a newer set (its header lost) starts that set */
        private fun samePage(d: JSONObject): Boolean {
            val s = d.optInt("set", -1)
            if (s == set) return true
            if (s > set) { set = s; donePages.clear(); chainPageMap.clear(); return true }
            return false
        }

        private fun clear() {
            set = -1; pages = 0; chainPages = 0; total = 0; zones = emptyList(); names.clear(); donePages.clear(); chainPageMap.clear()
            hereMap = 0; hereName = null
        }

        // ---- derived, kept per revision
        private val cache = HashMap<String, Any>()
        @Suppress("UNCHECKED_CAST")
        private fun <T : Any> kept(key: String, make: () -> T): T = cache.getOrPut(key, make) as T

        fun completed(): List<Done> = kept("done") { donePages.keys.sorted().flatMap { donePages[it]!! } }
        fun chains(): List<List<Step>> = kept("chains") { chainPageMap.keys.sorted().flatMap { chainPageMap[it]!! } }
        fun chain(k: Int): List<Step>? = if (k >= 1) chains().getOrNull(k - 1) else null
        /** the chain quest [id] is on (1-based), 0 = none known */
        fun chainOf(id: Int): Int = kept("chainOf") {
            val m = HashMap<Int, Int>()
            for ((i, c) in chains().withIndex()) for (s in c) m.putIfAbsent(s.id, i + 1)
            m
        }[id] ?: 0
        /** the map's quests to pick up: a holiday's left out (Map's default), by level then name */
        fun avail(): List<Here> = kept("avail") { hereList.filter { it.flags and 8 == 0 }.sortedWith(compareBy({ it.lv }, { it.name })) }
        fun rows(view: View): List<Row> = kept("rows:" + view.name) { build(this, view) }
    }

    private fun doneRows(a: JSONArray?): List<Done> {
        val out = ArrayList<Done>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val r = a.optJSONArray(i) ?: continue
            val id = r.optInt(0); if (id <= 0) continue
            out += Done(id, r.optString(1), r.optInt(2), r.optInt(3), r.optInt(4))
        }
        return out
    }
    private fun chainRows(a: JSONArray?): List<List<Step>> {
        val out = ArrayList<List<Step>>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val c = a.optJSONArray(i) ?: continue
            val s = ArrayList<Step>()
            for (j in 0 until c.length()) {
                val r = c.optJSONArray(j) ?: continue
                s += Step(r.optInt(0), r.optString(1), r.optInt(2), r.optInt(3))
            }
            out += s
        }
        return out
    }
    private fun hereRows(d: JSONObject): List<Here> {
        val out = ArrayList<Here>()
        val m = d.optInt("m")
        val a = d.optJSONArray("q") ?: return out
        for (i in 0 until a.length()) {
            val q = a.optJSONObject(i) ?: continue
            val id = q.optInt("i"); if (id <= 0) continue
            out += Here(id, q.optString("n").ifEmpty { "Quest $id" }, q.optInt("lv"), q.optInt("f"), m, q.optDouble("x", Double.NaN),
                q.optDouble("y", Double.NaN), q.optString("gn").takeIf { it.isNotEmpty() })
        }
        return out
    }

    // ---------------------------------------------------------------- the rows
    sealed class Row(val key: String, val stop: Boolean) {
        /** a group's heading: our words ([ours]) or a zone's name, with its count */
        class Head(key: String, val words: String, val ours: Boolean, val count: Int) : Row(key, false)
        /** a chain: [at] its step to show (1-based: the current one, the next one, or the last), [group] 1 log, 2 here, 3 started, 4 finished */
        class ChainRow(key: String, val k: Int, val steps: List<Step>, val at: Int, val group: Int) : Row(key, true) {
            val title: String get() = steps[at - 1].name
        }
        class DoneRow(key: String, val q: Done) : Row(key, true)
        class HereRow(key: String, val q: Here, val chain: Int) : Row(key, true)
        class ZoneRow(key: String, val z: Zone, val name: String, val here: Boolean) : Row(key, true)
    }

    private val GROUPS = listOf(IN_LOG, CAN_START, STARTED, FINISHED)

    private fun build(b: Book, view: View): List<Row> = when (view) {
        View.CHAINS -> {
            val here = b.avail().map { it.id }.toHashSet()
            val by = Array(4) { ArrayList<Row.ChainRow>() }
            for ((i, s) in b.chains().withIndex()) {
                if (s.isEmpty()) continue
                val log = s.indexOfFirst { it.st == 1 }
                val av = s.indexOfFirst { it.id in here && it.st != 2 }
                val next = s.indexOfFirst { it.st != 2 }
                val (g, at) = when {
                    log >= 0 -> 1 to log
                    av >= 0 -> 2 to av
                    next >= 0 -> 3 to next
                    else -> 4 to s.size - 1
                }
                by[g - 1] += Row.ChainRow("c:${i + 1}", i + 1, s, at + 1, g)
            }
            val out = ArrayList<Row>()
            for (g in 0 until 4) {
                if (by[g].isEmpty()) continue
                out += Row.Head("ch:$g", GROUPS[g], true, by[g].size)
                out += by[g].sortedBy { it.title.lowercase() }
            }
            out
        }
        View.DONE -> {
            val byZone = b.completed().groupBy { if (it.zone > 0 && b.zoneName(it.zone) != null) it.zone else 0 }
            val order = b.zones.map { it.key }.filter { it in byZone } +
                byZone.keys.filter { it != 0 && b.zones.none { z -> z.key == it } }.sortedBy { b.zoneName(it) } +
                (if (0 in byZone) listOf(0) else emptyList())
            val out = ArrayList<Row>()
            for (z in order) {
                val qs = byZone[z] ?: continue
                out += Row.Head("dz:$z", if (z == 0) OTHER else b.zoneName(z) ?: OTHER, z == 0, qs.size)
                for (q in qs.sortedWith(compareBy({ it.lv }, { it.name }))) out += Row.DoneRow("d:${q.id}", q)
            }
            out
        }
        View.HERE -> b.avail().map { Row.HereRow("h:${it.id}", it, b.chainOf(it.id)) }
        View.ZONES -> b.zones.map { Row.ZoneRow("z:${it.key}", it, b.zoneName(it.key) ?: "", it.map != 0 && it.map == b.hereMap) }
    }

    /** a view's count for its chip (null: none) */
    fun count(b: Book, v: View): Int? = when (v) {
        View.DONE -> if (b.total > 0) b.total else null
        View.HERE -> b.avail().size.takeIf { it > 0 }
        else -> null
    }

    /** the A button's words for the selected row (null: no A), and whether it acts */
    fun aWord(b: Book, cur: Cursor): Pair<String, Boolean>? {
        if (cur.onSub) return null
        val r = b.rows(cur.view).firstOrNull { it.key == cur.sel(cur.view) } ?: return null
        return when (r) {
            is Row.ChainRow -> if (cur.inSteps) null else LOOK_STEPS to true
            is Row.DoneRow -> SHOW_CHAIN to (r.q.chain > 0 && b.chain(r.q.chain) != null)
            is Row.HereRow -> SHOW_CHAIN to (r.chain > 0)
            is Row.ZoneRow -> SHOW_QUESTS to (r.z.done > 0 && b.rows(View.DONE).any { it.key == "dz:${r.z.key}" })
            is Row.Head -> null
        }
    }

    // ---------------------------------------------------------------- the controller
    enum class Out { NONE, UP_TOP, LEAVE }

    class Cursor {
        var view = View.CHAINS; private set
        /** the cursor stands on the view row */
        var onSub = false; private set
        /** Quest chains: the cursor walks the selected chain's steps */
        var inSteps = false; private set
        /** the step the cursor is on (0-based) while [inSteps] */
        var step = 0; private set
        private val sels = HashMap<View, String>()
        fun sel(v: View): String? = sels[v]

        /** the tab was entered: on its view's selection (the first row of the list), never on the view row with rows to stand on */
        fun enter(b: Book) { inSteps = false; settle(b); onSub = b.rows(view).none { it.stop } }
        /** the documents changed: the same keys where they still are, else the first row */
        fun settle(b: Book) {
            for (v in View.values()) {
                val rows = b.rows(v)
                val k = sels[v]
                if (k == null || rows.none { it.key == k && it.stop }) {
                    val f = rows.firstOrNull { it.stop }?.key
                    if (f != null) sels[v] = f else sels.remove(v)
                }
            }
            if (inSteps) {
                val c = (b.rows(View.CHAINS).firstOrNull { it.key == sels[View.CHAINS] } as? Row.ChainRow)
                if (view != View.CHAINS || c == null) inSteps = false else step = step.coerceIn(0, c.steps.size - 1)
            }
        }
        /** a finger on view [v]'s chip */
        fun toView(v: View, b: Book) { view = v; inSteps = false; settle(b) }
        /** a finger on row [key] */
        fun touchRow(key: String, b: Book) {
            onSub = false
            if (key.startsWith("s:")) { key.removePrefix("s:").toIntOrNull()?.let { inSteps = true; step = it }; return }
            if (b.rows(view).any { it.key == key && it.stop }) { sels[view] = key; inSteps = false }
        }
        /** where B leads now (the Home button's glyph) */
        fun bLeads(): String = if (inSteps) "back" else "home"

        /** one press: PADDUP / DOWN / LEFT / RIGHT, PAD1 A, PAD2 B (X / Y do nothing here) */
        fun press(k: String, b: Book): Out {
            if (onSub) {
                when (k) {
                    "PADDLEFT", "PADDRIGHT" -> {
                        val i = view.ordinal + if (k == "PADDRIGHT") 1 else -1
                        if (i in View.values().indices) { view = View.values()[i]; inSteps = false; settle(b) }
                    }
                    "PADDDOWN", "PAD1" -> if (b.rows(view).any { it.stop }) onSub = false
                    "PADDUP" -> return Out.UP_TOP
                    "PAD2" -> return Out.LEAVE
                }
                return Out.NONE
            }
            val rows = b.rows(view)
            val stops = rows.filter { it.stop }
            val at = stops.indexOfFirst { it.key == sels[view] }
            if (inSteps) {
                val c = stops.getOrNull(at) as? Row.ChainRow
                if (c == null) { inSteps = false; return Out.NONE }
                when (k) {
                    "PADDUP" -> step = (step - 1).coerceAtLeast(0)
                    "PADDDOWN" -> step = (step + 1).coerceAtMost(c.steps.size - 1)
                    "PADDLEFT", "PAD2" -> inSteps = false
                }
                return Out.NONE
            }
            when (k) {
                "PADDUP" -> if (at <= 0) onSub = true else sels[view] = stops[at - 1].key
                "PADDDOWN" -> if (at >= 0 && at < stops.size - 1) sels[view] = stops[at + 1].key else if (at < 0 && stops.isNotEmpty()) sels[view] = stops[0].key
                "PADDRIGHT" -> (stops.getOrNull(at) as? Row.ChainRow)?.let { lookAt(it) }
                "PAD1" -> act(stops.getOrNull(at), b)
                "PAD2" -> return Out.LEAVE
            }
            return Out.NONE
        }

        private fun lookAt(c: Row.ChainRow) { inSteps = true; step = c.at - 1 }

        /** A on a row: a chain's steps; a quest's chain; a zone's completed quests */
        private fun act(r: Row?, b: Book) {
            when (r) {
                is Row.ChainRow -> lookAt(r)
                is Row.DoneRow -> showChain(r.q.chain, r.q.id, b)
                is Row.HereRow -> showChain(r.chain, r.q.id, b)
                is Row.ZoneRow -> {
                    val rows = b.rows(View.DONE)
                    val h = rows.indexOfFirst { it.key == "dz:${r.z.key}" }
                    val first = if (h >= 0) rows.drop(h + 1).firstOrNull { it.stop } else null
                    if (first != null) { view = View.DONE; sels[View.DONE] = first.key; inSteps = false }
                }
                else -> {}
            }
        }
        private fun showChain(k: Int, id: Int, b: Book) {
            val c = b.rows(View.CHAINS).firstOrNull { it.key == "c:$k" } as? Row.ChainRow ?: return
            view = View.CHAINS; sels[View.CHAINS] = c.key
            inSteps = true; step = c.steps.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: (c.at - 1)
        }
    }
}
