package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE DUNGEON JOURNAL'S DOCUMENTS (feat/dj-pad part two, then feat/dungeon-journal; pure: no Android types; dsforever/src/test DjTabTest).
 * The user, 2026-12-08: "I want to add the dungeon journal page as a tab to the quest room"; then, 2026-12-10: the tab "should be named
 * dungeon journal, everything in there needs a facelift its missing boss pictures and icons" and their pick "One Dungeon Journal": the
 * Quests room's tab and the Map room's Dungeons button open the same view ([DungeonAtlasPane], joined with the atlas by [DungeonJournal]).
 * This is the third-party journal add-on's half, a SOFT dependency: shown while it is loaded (Quests.lua's {"type":"djt"} says ok). Its
 * documents come while the Quests or the Map room shows: the header "djt" (the dungeons, the current one) and one "djtd" per dungeon
 * ([Book]). NOTHING of the journal is in the APK: every name, word and number comes from the player's own install at runtime, drawn as
 * given (never through Tr.t); q85 adds what the pictures need - each dungeon's icon and each drop's / reward's icon (game icon file ids,
 * drawn from the icon pack: [Icons]), each boss's npc id and its portrait as the add-on's OWN file path under AddOns (read from the
 * player's install on the device: [DjPortraits]) or a game icon's file id.
 */
object DjTab {
    const val TAB = "Dungeon Journal"

    const val DROPS = "Drops"
    const val REWARDS = "Rewards"
    const val NO_DROPS = "No drops listed"
    const val DONE = "Done"
    const val IN_LOG = "In your log"
    const val NOT_YET = "Not yet"
    const val SHOW_ON_MAP = "Show on map"
    const val TRACK = "Track"
    const val UNTRACK = "Untrack"
    const val DETAILS = "Details"
    const val KILLED = "Killed"
    const val LEVEL_N = "Level %s"
    const val DROPS_N = "%s drops"
    const val MIN_LEVEL_N = "Needs level %s"
    const val BOSSES_N = "%s bosses"
    const val QUESTS_N = "%s quests"

    /** our words of the journal's cards (DjTabTest reads them against es / fr) */
    val WORDS = listOf(TAB, DROPS, REWARDS, NO_DROPS, DONE, IN_LOG, NOT_YET, SHOW_ON_MAP, TRACK, UNTRACK, DETAILS, KILLED)
    val TEMPLATES = listOf(LEVEL_N, DROPS_N, MIN_LEVEL_N, BOSSES_N, QUESTS_N)

    fun fill(t: String, vararg v: Any): String = PolestarTab.fill(t, *v)

    // ---------------------------------------------------------------- the documents
    /** [icon]: the journal's icon of the dungeon (a game icon's file id; 0 none) */
    data class Dungeon(val k: Int, val name: String, val lo: Int, val hi: Int, val place: String, val bosses: Int, val quests: Int,
                       val icon: Int = 0) {
        fun fits(lv: Int): Boolean = lv > 0 && lo > 0 && lv in lo..hi
    }
    /** [icon]: the item's icon (a game icon's file id; 0 none) */
    data class Item(val id: Int, val name: String, val slot: String, val quality: Int, val icon: Int = 0)
    /** [npc] the creature's id (0 unknown); [portrait] the add-on's own picture of it, a path under AddOns ("" none); [pic] a game
     *  icon's file id the add-on shows for it instead (a chest, a scroll; 0 none) */
    data class Boss(val name: String, val lv: Int, val drops: List<Item>, val npc: Int = 0, val portrait: String = "", val pic: Int = 0)
    /** a quest's start spot: [map] uiMap, [x] / [y] its 0..1; [cont] / [wx] / [wy] world yards (null: the map could not say), [words] its own */
    data class Spot(val map: Int, val x: Double, val y: Double, val cont: Int?, val wx: Double, val wy: Double, val words: String?)
    /** [st] 2 done, 1 in the log, 0 not yet */
    data class Quest(val id: Int, val name: String, val lv: Int, val objective: String, val st: Int, val faction: String,
                     val rewards: List<Item>, val rewardWords: String, val spot: Spot?)
    data class Detail(val bosses: List<Boss>, val quests: List<Quest>)

    class Book {
        /** null: never heard; false: the journal add-on is not there; true: it is */
        var ok: Boolean? = null; private set
        var set = -1; private set
        var dungeons: List<Dungeon> = emptyList(); private set
        /** the dungeon the journal names as the player's (its k), 0 = none; [why] "here" (the player is in it) / "level" / "" */
        var cur = 0; private set
        var why = ""; private set
        var plv = 0; private set
        private val details = HashMap<Int, Detail>()
        var rev = 0; private set

        fun shows(): Boolean = ok == true
        fun detail(k: Int): Detail? = details[k]
        fun dungeon(k: Int): Dungeon? = dungeons.firstOrNull { it.k == k }

        /** one document; true = it was the journal's */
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
            rev++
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
                    out += Dungeon(i + 1, r.optString(0), r.optInt(1), r.optInt(2), r.optString(3), r.optInt(4), r.optInt(5), r.optInt(6, 0))
                }
            }
            dungeons = out
        }
    }

    private fun items(a: JSONArray?, slot: Boolean): List<Item> {
        val out = ArrayList<Item>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val r = a.optJSONArray(i) ?: continue
            val id = r.optInt(0); if (id <= 0) continue
            out += if (slot) Item(id, r.optString(1), r.optString(2), r.optInt(3, 1), r.optInt(4, 0))
                else Item(id, r.optString(1), "", r.optInt(2, 1), r.optInt(3, 0))
        }
        return out
    }
    private fun bosses(a: JSONArray?): List<Boss> {
        val out = ArrayList<Boss>()
        if (a == null) return out
        for (i in 0 until a.length()) {
            val r = a.optJSONArray(i) ?: continue
            val p = (r.opt(4) as? String).orEmpty()
            out += Boss(r.optString(0), r.optInt(1), items(r.optJSONArray(2), true), r.optInt(3, 0), p, r.optInt(5, 0))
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

    /** the pause row's two taps asking for dungeon [k]'s item tooltips (Radial pr6: the bank 16 + (k-1) / 12, then 28 + (k-1) % 12), or
     *  null past the 48 the row can name */
    fun tipCols(k: Int): Pair<Int, Int>? = if (k in 1..48) (16 + (k - 1) / 12) to (28 + (k - 1) % 12) else null
}
