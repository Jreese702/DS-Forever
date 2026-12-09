package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE DUNGEON JOURNAL TAB OF THE QUESTS ROOM (feat/dj-pad, its second part; pure: no Android types; dsforever/src/test DjTabTest). The
 * user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room". Their picks, all four:
 *  - BOSS LOOT: pick a dungeon, then a boss, see its drops (each drop's game tooltip under the cursor, the 1611 cap and right-stick
 *    scroll: the room's TipStack);
 *  - DUNGEON QUESTS: each dungeon's quests and their rewards; A shows the quest on the map as the journal does (our custom pin on its start
 *    spot, then the Map room);
 *  - CURRENT DUNGEON FIRST: the tab opens on the dungeon the player is in; outside one, the dungeon list with their level's dungeons first;
 *  - MIRROR DJ'S OWN TABS: inside a dungeon the view row is the journal's own page buttons, in its order, in its own words (the pages we can
 *    fill: its Bosses and Quests; its Map page is its own drawing and is not mirrored).
 * Shown only while the third-party add-on DungeonJournal is loaded (a SOFT dependency): Quests.lua q84's {"type":"djt"} says ok. Its
 * documents come while the room shows: the header "djt" (the dungeons, the current one, the page buttons) and one "djtd" per dungeon
 * ([Book]). NOTHING of the journal is in the APK: every name, word and number comes from the player's own install at runtime, drawn as
 * given (never through Tr.t); our words are the constants below.
 * The controller ([Cursor]): the dungeon list - Up / Down, A / Right opens a dungeon, Up from its top onto the room's tab row, B leaves the
 * room. Inside a dungeon - the view row (Left / Right its pages, Down / A into the list, Up onto the room's tab row, B back to the list);
 * the list (Up from its top onto the view row; A / Right on a boss walks its drops, A on a quest shows it on the map, Right on a quest
 * walks its rewards; B back to the dungeon list); walking drops / rewards: Up / Down, Left / B out. LB / RB stay the room's.
 */
object DjTab {
    const val TAB = "Journal"

    const val DUNGEONS = "Dungeons"
    const val HERE = "You are here"
    const val FOR_LEVEL = "For your level"
    const val ALL = "All dungeons"
    const val BOSSES = "Bosses"
    const val QUESTS = "Quests"
    const val OPEN = "Open"
    const val SEE_DROPS = "See drops"
    const val SHOW_ON_MAP = "Show on map"
    const val NO_SPOT = "No map spot"
    const val BACK = "Back"
    const val WAITING = "Waiting for DungeonJournal"
    const val NO_DROPS = "No drops listed"
    const val NO_QUESTS = "No quests listed"
    const val DROPS = "Drops"
    const val REWARDS = "Rewards"
    const val DONE = "Done"
    const val IN_LOG = "In your log"
    const val NOT_YET = "Not yet"
    const val LEVELS = "Levels %s-%s"
    const val LEVEL_N = "Level %s"
    const val BOSSES_N = "%s bosses"
    const val QUESTS_N = "%s quests"
    const val DROPS_N = "%s drops"

    /** every label the tab draws (DjTabTest reads them against es / fr) */
    val WORDS = listOf(TAB, DUNGEONS, HERE, FOR_LEVEL, ALL, BOSSES, QUESTS, OPEN, SEE_DROPS, SHOW_ON_MAP, NO_SPOT, BACK, WAITING, NO_DROPS,
        NO_QUESTS, DROPS, REWARDS, DONE, IN_LOG, NOT_YET)
    val TEMPLATES = listOf(LEVELS, LEVEL_N, BOSSES_N, QUESTS_N, DROPS_N)

    fun fill(t: String, vararg v: Any): String = PolestarTab.fill(t, *v)

    /** the pages we mirror, by the journal's own keys */
    val PAGES = setOf("bosses", "quests")

    // ---------------------------------------------------------------- the documents
    data class Dungeon(val k: Int, val name: String, val lo: Int, val hi: Int, val place: String, val bosses: Int, val quests: Int) {
        fun fits(lv: Int): Boolean = lv > 0 && lo > 0 && lv in lo..hi
    }
    data class Item(val id: Int, val name: String, val slot: String, val quality: Int)
    data class Boss(val name: String, val lv: Int, val drops: List<Item>)
    /** a quest's start spot: [map] uiMap, [x] / [y] its 0..1; [cont] / [wx] / [wy] world yards (null: the map could not say), [words] its own */
    data class Spot(val map: Int, val x: Double, val y: Double, val cont: Int?, val wx: Double, val wy: Double, val words: String?)
    /** [st] 2 done, 1 in the log, 0 not yet */
    data class Quest(val id: Int, val name: String, val lv: Int, val objective: String, val st: Int, val faction: String,
                     val rewards: List<Item>, val rewardWords: String, val spot: Spot?)
    data class Detail(val bosses: List<Boss>, val quests: List<Quest>)
    /** one of the journal's page buttons: its key and its own words (empty: ours) */
    data class Page(val key: String, val words: String)

    class Book {
        /** null: never heard (no tab); false: DungeonJournal is not there (no tab); true: the tab shows */
        var ok: Boolean? = null; private set
        var set = -1; private set
        var dungeons: List<Dungeon> = emptyList(); private set
        /** the dungeon the tab opens on (its k), 0 = none; [why] "here" (the player is in it) / "level" / "" */
        var cur = 0; private set
        var why = ""; private set
        var plv = 0; private set
        /** the journal's pages we mirror, in its order */
        var pages: List<Page> = listOf(Page("bosses", ""), Page("quests", "")); private set
        private val details = HashMap<Int, Detail>()
        var rev = 0; private set

        fun shows(): Boolean = ok == true
        fun detail(k: Int): Detail? = details[k]
        fun dungeon(k: Int): Dungeon? = dungeons.firstOrNull { it.k == k }

        /** one document; true = it was the tab's */
        fun onDoc(d: JSONObject): Boolean {
            when (d.optString("type")) {
                "djt" -> header(d)
                "djtd" -> {
                    val s = d.optInt("set", -1)
                    if (s < set) return true
                    if (s > set) { set = s; details.clear() }
                    details[d.optInt("k")] = Detail(bosses(d.optJSONArray("b")), quests(d.optJSONArray("q")))
                }
                else -> return false
            }
            rev++; cache.clear()
            return true
        }

        private fun header(d: JSONObject) {
            if (!d.optBoolean("ok")) { ok = false; set = -1; dungeons = emptyList(); details.clear(); cur = 0; why = ""; return }
            ok = true
            val s = d.optInt("set", -1)
            if (s < set) return
            if (s != set) { set = s; details.clear() }
            cur = d.optInt("cur"); why = d.optString("why"); plv = d.optInt("plv")
            val out = ArrayList<Dungeon>()
            d.optJSONArray("d")?.let { a ->
                for (i in 0 until a.length()) {
                    val r = a.optJSONArray(i) ?: continue
                    out += Dungeon(i + 1, r.optString(0), r.optInt(1), r.optInt(2), r.optString(3), r.optInt(4), r.optInt(5))
                }
            }
            dungeons = out
            val p = ArrayList<Page>()
            d.optJSONArray("tabs")?.let { a ->
                for (i in 0 until a.length()) {
                    val r = a.optJSONArray(i) ?: continue
                    val k = r.optString(0)
                    if (k in PAGES && p.none { it.key == k }) p += Page(k, r.optString(1))
                }
            }
            pages = if (p.isEmpty()) listOf(Page("bosses", ""), Page("quests", "")) else p
        }

        private val cache = HashMap<String, Any>()
        @Suppress("UNCHECKED_CAST")
        private fun <T : Any> kept(key: String, make: () -> T): T = cache.getOrPut(key, make) as T

        /** the dungeon list: the one the player is in, then their level's, then the rest (each once, in the add-on's level order) */
        fun listRows(): List<Row> = kept("list") {
            val out = ArrayList<Row>()
            val here = if (why == "here") dungeon(cur) else null
            val fit = dungeons.filter { it.fits(plv) && it.k != here?.k }
            val rest = dungeons.filter { it.k != here?.k && it !in fit }
            if (here != null) { out += Row.Head("h:here", HERE, 1); out += Row.DgRow("g:${here.k}", here) }
            if (fit.isNotEmpty()) { out += Row.Head("h:fit", FOR_LEVEL, fit.size); fit.forEach { out += Row.DgRow("g:${it.k}", it) } }
            if (rest.isNotEmpty()) {
                if (out.isNotEmpty()) out += Row.Head("h:all", ALL, rest.size)
                rest.forEach { out += Row.DgRow("g:${it.k}", it) }
            }
            out
        }
        /** dungeon [k]'s rows on page [page] */
        fun pageRows(k: Int, page: String): List<Row> = kept("p:$k:$page") {
            val d = details[k] ?: return@kept emptyList<Row>()
            when (page) {
                "bosses" -> d.bosses.mapIndexed { i, b -> Row.BossRow("b:$i", i, b) }
                else -> d.quests.mapIndexed { i, q -> Row.QuestRow("q:$i", i, q) }
            }
        }
    }

    private fun items(a: JSONArray?, slot: Boolean): List<Item> {
        val out = ArrayList<Item>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val r = a.optJSONArray(i) ?: continue
            val id = r.optInt(0); if (id <= 0) continue
            out += if (slot) Item(id, r.optString(1), r.optString(2), r.optInt(3, 1)) else Item(id, r.optString(1), "", r.optInt(2, 1))
        }
        return out
    }
    private fun bosses(a: JSONArray?): List<Boss> {
        val out = ArrayList<Boss>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val r = a.optJSONArray(i) ?: continue
            out += Boss(r.optString(0), r.optInt(1), items(r.optJSONArray(2), true))
        }
        return out
    }
    private fun quests(a: JSONArray?): List<Quest> {
        val out = ArrayList<Quest>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val r = a.optJSONArray(i) ?: continue
            val sp = r.optJSONObject(8)?.let { s ->
                val m = s.optInt("m", 0)
                if (m <= 0 || !s.has("x") || !s.has("y")) null
                else Spot(m, s.optDouble("x"), s.optDouble("y"), if (s.has("c")) s.optInt("c") else null, s.optDouble("wx", Double.NaN),
                    s.optDouble("wy", Double.NaN), s.optString("t").takeIf { it.isNotEmpty() })
            }
            out += Quest(r.optInt(0), r.optString(1), r.optInt(2), r.optString(3), r.optInt(4), r.optString(5), items(r.optJSONArray(6), false),
                r.optString(7), sp)
        }
        return out
    }

    /** a spot our map can pin: world yards known */
    fun pinnable(s: Spot?): Boolean = s != null && s.cont != null && !s.wx.isNaN() && !s.wy.isNaN()

    // ---------------------------------------------------------------- the rows
    sealed class Row(val key: String, val stop: Boolean) {
        class Head(key: String, val words: String, val count: Int) : Row(key, false)
        class DgRow(key: String, val d: Dungeon) : Row(key, true)
        class BossRow(key: String, val i: Int, val b: Boss) : Row(key, true)
        class QuestRow(key: String, val i: Int, val q: Quest) : Row(key, true)
    }

    // ---------------------------------------------------------------- the controller
    enum class Out { NONE, UP_TOP, LEAVE }

    /** what a press asks of the room: open the map on a spot, ask for a dungeon's tooltips */
    sealed class Ask { data class Map(val q: Quest) : Ask(); data class Tips(val k: Int) : Ask() }

    class Cursor {
        /** the dungeon open (its k), 0 = the dungeon list */
        var dg = 0; private set
        /** the journal's page open inside the dungeon (its key) */
        var page = "bosses"; private set
        /** the cursor stands on the view row (inside a dungeon) */
        var onSub = false; private set
        /** walking the selected boss's drops / quest's rewards: the item's place, -1 = not */
        var item = -1; private set
        private var listSel: String? = null
        private val sels = HashMap<String, String>()
        /** the set the tab was last entered on (the current dungeon opens by itself once per set) */
        private var enteredSet = -2
        /** the room's asks (the map, the tooltips), taken by the room after each press */
        val asks = ArrayList<Ask>()

        fun sel(): String? = if (dg == 0) listSel else sels["$dg:$page"]

        /** the tab entered: in the current dungeon (once per set, while the player is in it), else on the list's selection */
        fun enter(b: Book) {
            item = -1
            if (b.set != enteredSet && b.why == "here" && b.cur > 0 && b.dungeon(b.cur) != null) {
                enteredSet = b.set
                open(b.cur, b)
                return
            }
            if (b.set != enteredSet) {
                enteredSet = b.set
                if (dg == 0) listSel = (b.listRows().firstOrNull { it is Row.DgRow && it.d.k == b.cur } ?: b.listRows().firstOrNull { it.stop })?.key
            }
            settle(b)
        }

        fun settle(b: Book) {
            if (dg != 0 && b.dungeon(dg) == null) { dg = 0; onSub = false; item = -1 }
            if (dg != 0 && b.pages.none { it.key == page }) page = b.pages.first().key
            val rows = if (dg == 0) b.listRows() else b.pageRows(dg, page)
            val k = sel()
            if (k == null || rows.none { it.key == k && it.stop }) {
                val f = rows.firstOrNull { it.stop }?.key
                if (dg == 0) listSel = f else if (f != null) sels["$dg:$page"] = f else sels.remove("$dg:$page")
            }
            val n = itemCount(b)
            if (item >= n) item = if (n > 0) n - 1 else -1
        }

        private fun open(k: Int, b: Book) {
            dg = k; onSub = false; item = -1
            // the journal's first page (its order) that has rows, else its first
            page = (b.pages.firstOrNull { p -> b.pageRows(k, p.key).any { it.stop } } ?: b.pages.first()).key
            settle(b)
            asks += Ask.Tips(k)
        }

        /** the selected row of the open page (inside a dungeon) */
        fun row(b: Book): Row? = (if (dg == 0) b.listRows() else b.pageRows(dg, page)).firstOrNull { it.key == sel() }
        /** the items the cursor can walk on the selected row */
        fun itemCount(b: Book): Int = when (val r = if (dg == 0) null else row(b)) {
            is Row.BossRow -> r.b.drops.size
            is Row.QuestRow -> r.q.rewards.size
            else -> 0
        }
        /** the item under the cursor (its tooltip shows) */
        fun itemNow(b: Book): Item? = when (val r = if (item < 0) null else row(b)) {
            is Row.BossRow -> r.b.drops.getOrNull(item)
            is Row.QuestRow -> r.q.rewards.getOrNull(item)
            else -> null
        }

        fun toPage(key: String, b: Book) { if (dg != 0 && b.pages.any { it.key == key }) { page = key; item = -1; settle(b) } }
        fun touchRow(key: String, b: Book) {
            onSub = false
            if (key.startsWith("i:")) { key.removePrefix("i:").toIntOrNull()?.let { if (it < itemCount(b)) item = it }; return }
            val rows = if (dg == 0) b.listRows() else b.pageRows(dg, page)
            if (rows.none { it.key == key && it.stop }) return
            item = -1
            if (dg == 0) listSel = key else sels["$dg:$page"] = key
        }
        /** a finger on the "Dungeons" crumb: back to the list */
        fun toList(b: Book) { if (dg != 0) { listSel = "g:$dg"; dg = 0; onSub = false; item = -1; settle(b) } }

        /** where B leads now (the Home button's glyph) */
        fun bLeads(): String = if (dg != 0 || item >= 0) "back" else "home"

        /** one press: PADDUP / DOWN / LEFT / RIGHT, PAD1 A, PAD2 B (X / Y nothing) */
        fun press(k: String, b: Book): Out {
            if (dg == 0) {
                val stops = b.listRows().filter { it.stop }
                val at = stops.indexOfFirst { it.key == listSel }
                when (k) {
                    "PADDUP" -> if (at <= 0) return Out.UP_TOP else listSel = stops[at - 1].key
                    "PADDDOWN" -> if (at in 0 until stops.size - 1) listSel = stops[at + 1].key else if (at < 0 && stops.isNotEmpty()) listSel = stops[0].key
                    "PAD1", "PADDRIGHT" -> (stops.getOrNull(at) as? Row.DgRow)?.let { open(it.d.k, b) }
                    "PAD2" -> return Out.LEAVE
                }
                return Out.NONE
            }
            if (onSub) {
                val i = b.pages.indexOfFirst { it.key == page }
                when (k) {
                    "PADDLEFT", "PADDRIGHT" -> {
                        val j = i + if (k == "PADDRIGHT") 1 else -1
                        if (j in b.pages.indices) { page = b.pages[j].key; item = -1; settle(b) }
                    }
                    "PADDDOWN", "PAD1" -> if (b.pageRows(dg, page).any { it.stop }) onSub = false
                    "PADDUP" -> return Out.UP_TOP
                    "PAD2" -> toList(b)
                }
                return Out.NONE
            }
            val n = itemCount(b)
            if (item >= 0) {
                when (k) {
                    "PADDUP" -> item = (item - 1).coerceAtLeast(0)
                    "PADDDOWN" -> item = (item + 1).coerceAtMost(n - 1)
                    "PADDLEFT", "PAD2" -> item = -1
                }
                return Out.NONE
            }
            val stops = b.pageRows(dg, page).filter { it.stop }
            val at = stops.indexOfFirst { it.key == sel() }
            when (k) {
                "PADDUP" -> if (at <= 0) onSub = true else sels["$dg:$page"] = stops[at - 1].key
                "PADDDOWN" -> if (at in 0 until stops.size - 1) sels["$dg:$page"] = stops[at + 1].key
                "PADDRIGHT" -> if (n > 0) item = 0
                "PAD1" -> when (val r = stops.getOrNull(at)) {
                    is Row.BossRow -> if (n > 0) item = 0
                    is Row.QuestRow -> if (pinnable(r.q.spot)) asks += Ask.Map(r.q)
                    else -> {}
                }
                "PAD2" -> toList(b)
            }
            return Out.NONE
        }
    }

    /** the A button's words now (null: no A) and whether it acts */
    fun aWord(b: Book, cur: Cursor): Pair<String, Boolean>? {
        if (cur.onSub || cur.item >= 0) return null
        return when (val r = cur.row(b)) {
            is Row.DgRow -> OPEN to true
            is Row.BossRow -> SEE_DROPS to r.b.drops.isNotEmpty()
            is Row.QuestRow -> (if (pinnable(r.q.spot)) SHOW_ON_MAP else NO_SPOT) to pinnable(r.q.spot)
            else -> null
        }
    }

    /** the pause row's two taps asking for dungeon [k]'s item tooltips (Radial pr6: the bank 16 + (k-1) / 12, then 28 + (k-1) % 12), or
     *  null past the 48 the row can name */
    fun tipCols(k: Int): Pair<Int, Int>? = if (k in 1..48) (16 + (k - 1) / 12) to (28 + (k - 1) % 12) else null
}
