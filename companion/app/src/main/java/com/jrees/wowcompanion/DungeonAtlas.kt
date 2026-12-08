package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE DUNGEON ATLAS (feat/dungeon-atlas; the user, 2026-12-07: "build our own dungeon atlas ... and then making our own interface for
 * it"). Their picks: a Dungeons mode in the Map room that opens on its own when the player enters a dungeon; the game's own Encounter
 * Journal if it works, else our own table (this: assets/dungeons/dungeons.json, written by tools/dungeon_atlas_build.py); floor art from
 * our baked interiors with a simple layout where none exists; routes later.
 *
 * Pure (no Android): the table ([parse]), where the player is ([Run], from Map.lua's "dungeon" document, dg1), the floor a subzone
 * names ([floorFor]), a boss's tick ([killed]), QuestieDB's quests per dungeon ([Quests], from Quests' "qdbdq", q77) and the keys
 * ([Nav]). Subzone and boss names are the game's English ones: another language's client keeps the floor it has (a boss kill's floor
 * still moves it) and ticks by the encounter's name only when it matches.
 */
object DungeonAtlas {
    /** a boss / rare / object's spot on the dungeon's map, world yards; null = "unplaced" (nothing is guessed) */
    data class Pin(val x: Double, val y: Double, val z: Double?)
    data class Floor(val id: String, val name: String, val sub: List<String>)
    data class Boss(val name: String, val floor: String, val pin: Pin? = null)
    data class Thing(val name: String, val floor: String?, val pin: Pin?)
    data class Ent(val map: Int, val x: Double, val y: Double)
    data class Dungeon(
        val id: String, val map: Int, val area: Int, val areas: List<Int>, val name: String, val lv: IntArray?, val forever: Boolean,
        val seen: Boolean, val floors: List<Floor>, val bosses: List<Boss>, val orderKnown: Boolean, val ent: List<Ent>,
        val rares: List<Thing> = emptyList(), val objects: List<Thing> = emptyList(),
    ) {
        val allAreas: List<Int> get() = listOf(area) + areas
        fun floor(id: String?): Floor? = floors.firstOrNull { it.id == id }
        fun levels(): String = lv?.let { if (it[0] == it[1]) "${it[0]}" else "${it[0]}-${it[1]}" } ?: ""
    }
    class Atlas(val dungeons: List<Dungeon>) {
        private val byMapId = dungeons.associateBy { it.map }
        fun byMap(map: Int): Dungeon? = byMapId[map]
        fun byId(id: String): Dungeon? = dungeons.firstOrNull { it.id == id }
        /** the list: the dungeons seen in this game (Classic and Forever's confirmed), by level (the unknown last), then name */
        fun listed(): List<Dungeon> = dungeons.filter { it.seen }
            .sortedWith(compareBy<Dungeon>({ it.lv?.get(0) ?: 999 }, { it.lv?.get(1) ?: 999 }, { it.name }))
    }

    val EMPTY = Atlas(emptyList())

    fun parse(text: String): Atlas = runCatching { parse(JSONObject(text)) }.getOrDefault(EMPTY)

    fun parse(o: JSONObject): Atlas {
        val a = o.optJSONArray("dungeons") ?: return EMPTY
        val out = ArrayList<Dungeon>()
        for (i in 0 until a.length()) {
            val d = a.optJSONObject(i) ?: continue
            val map = d.optInt("map", 0); val id = d.optString("id", "")
            if (map <= 0 || id.isEmpty()) continue
            val floors = objs(d.optJSONArray("floors")).map { f ->
                Floor(f.optString("id"), f.optString("name"), strs(f.optJSONArray("sub")))
            }.ifEmpty { listOf(Floor("main", d.optString("name"), emptyList())) }
            val lv = d.optJSONArray("lv")?.takeIf { it.length() == 2 }?.let { intArrayOf(it.optInt(0), it.optInt(1)) }
            out += Dungeon(
                id, map, d.optInt("area", 0), ints(d.optJSONArray("areas")), d.optString("name"), lv, d.optString("kind") == "forever",
                d.optBoolean("seen", true), floors,
                objs(d.optJSONArray("bosses")).map { b -> Boss(b.optString("n"), b.optString("f", floors[0].id), pin(b.opt("pin"))) },
                d.optString("bossOrder") == "ours",
                objs(d.optJSONArray("ent")).map { e -> Ent(e.optInt("m"), e.optDouble("x"), e.optDouble("y")) },
                things(d.optJSONArray("rares")), things(d.optJSONArray("objects")),
            )
        }
        return Atlas(out)
    }

    private fun things(a: JSONArray?) = objs(a).map { t -> Thing(t.optString("n"), t.optString("f", "").ifEmpty { null }, pin(t.opt("pin"))) }
    /** a pin: {x, y[, z]} or "unplaced" (null) */
    fun pin(v: Any?): Pin? {
        val o = v as? JSONObject ?: return null
        val x = o.optDouble("x", Double.NaN); val y = o.optDouble("y", Double.NaN)
        if (x.isNaN() || y.isNaN()) return null
        return Pin(x, y, o.optDouble("z", Double.NaN).takeIf { !it.isNaN() })
    }
    private fun objs(a: JSONArray?): List<JSONObject> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    private fun strs(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }
    private fun ints(a: JSONArray?): List<Int> = if (a == null) emptyList() else (0 until a.length()).map { a.optInt(it) }

    /**
     * THE PLAN'S FRAME (phase 2): the part of the plan [all] (xmin, xmax, ymin, ymax, world yards) the page shows. A dungeon of several
     * floors (wings) frames the current floor's PLACED pins ([pins]), [pad] yards round them (at least [min] across), kept inside the
     * plan; no placed pin on it (or one floor) = the whole plan.
     */
    fun frame(all: DoubleArray, pins: List<Pin>, floors: Int, pad: Double = 60.0, min: Double = 160.0): DoubleArray {
        if (floors <= 1 || pins.isEmpty()) return all
        var x0 = pins.minOf { it.x } - pad; var x1 = pins.maxOf { it.x } + pad
        var y0 = pins.minOf { it.y } - pad; var y1 = pins.maxOf { it.y } + pad
        if (x1 - x0 < min) { val c = (x0 + x1) / 2; x0 = c - min / 2; x1 = c + min / 2 }
        if (y1 - y0 < min) { val c = (y0 + y1) / 2; y0 = c - min / 2; y1 = c + min / 2 }
        val out = doubleArrayOf(maxOf(x0, all[0]), minOf(x1, all[1]), maxOf(y0, all[2]), minOf(y1, all[3]))
        return if (out[0] >= out[1] || out[2] >= out[3]) all else out
    }

    /** the placed pins of [d]'s floor [floor] (its bosses and the objects on it) */
    fun floorPins(d: Dungeon, floor: String?): List<Pin> =
        d.bosses.filter { it.floor == floor }.mapNotNull { it.pin } + d.objects.filter { it.floor == floor }.mapNotNull { it.pin }

    /** how many of [d]'s bosses, rares and objects have no position ("unplaced": not drawn) */
    fun unplaced(d: Dungeon): Int = d.bosses.count { it.pin == null } + d.rares.count { it.pin == null } + d.objects.count { it.pin == null }

    // ---------------------------------------------------------------- where the player is
    data class Kill(val e: Int?, val n: String?)
    /** Map.lua's "dungeon" document: inst (in an instance), id (its map), dn, zone, sub, this run's kills, ev, kn */
    data class Run(val inst: Boolean, val id: Int?, val dn: String?, val zone: String?, val sub: String?, val kills: List<Kill>,
                   val kn: Int, val ev: String) {
        companion object {
            val NONE = Run(false, null, null, null, null, emptyList(), 0, "")
            fun of(m: JSONObject): Run {
                // an empty kills list is sent as {} or [] (the add-on's encoder)
                val k = m.optJSONArray("k")
                val kills = if (k == null) emptyList() else (0 until k.length()).mapNotNull { i ->
                    val o = k.optJSONObject(i) ?: return@mapNotNull null
                    val e = if (o.has("e")) o.optInt("e") else null
                    val n = o.optString("n", "").ifEmpty { null }
                    if (e == null && n == null) null else Kill(e, n)
                }
                return Run(m.optInt("inst", 0) == 1, if (m.has("id")) m.optInt("id") else null, m.optString("dn", "").ifEmpty { null },
                    m.optString("zone", "").ifEmpty { null }, m.optString("sub", "").ifEmpty { null }, kills, m.optInt("kn", 0),
                    m.optString("ev", ""))
            }
        }
    }

    /** the dungeon the player stands in (the one the room opens on), or null */
    fun here(atlas: Atlas, run: Run): Dungeon? = if (run.inst && run.id != null) atlas.byMap(run.id) else null

    /** the floor (wing) [sub] names in [d]; a subzone no floor names (the dungeon's own name, a hall between) keeps [current] */
    fun floorFor(d: Dungeon, sub: String?, current: String?): String {
        val keep = d.floor(current)?.id ?: d.floors[0].id
        val s = norm(sub ?: return keep)
        if (s.isEmpty()) return keep
        return d.floors.firstOrNull { f -> f.sub.any { norm(it) == s } }?.id ?: keep
    }

    /** [b] is among the run's kills (by name: the encounter's own name is the boss's in Classic and Forever) */
    fun killed(b: Boss, kills: List<Kill>): Boolean { val n = norm(b.name); return kills.any { it.n != null && norm(it.n) == n } }

    /** the floor of the run's last kill in [d], when it names one of its bosses (it moves the floor where subzones do not) */
    fun lastKillFloor(d: Dungeon, kills: List<Kill>): String? {
        val k = kills.lastOrNull()?.n ?: return null
        return d.bosses.firstOrNull { norm(it.name) == norm(k) }?.floor
    }

    /** a name compared without case, accents' marks, punctuation or "the " */
    fun norm(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .lowercase().replace(Regex("\\p{M}+"), "").replace(Regex("^the\\s+"), "").replace(Regex("[^a-z0-9]+"), "")

    // ---------------------------------------------------------------- QuestieDB's quests (Quests q77, "qdbdq")
    data class Quest(val id: Int, val name: String, val level: Int, val min: Int)
    class Quests(val byArea: Map<Int, List<Quest>>) {
        /** the quests of [d]'s areas, each once, by level then name */
        fun of(d: Dungeon): List<Quest> = d.allAreas.flatMap { byArea[it] ?: emptyList() }.distinctBy { it.id }
            .sortedWith(compareBy<Quest>({ it.level }, { it.name }))
        companion object {
            val NONE = Quests(emptyMap())
            fun of(m: JSONObject): Quests {
                val a = m.optJSONObject("a") ?: return NONE
                val out = HashMap<Int, List<Quest>>()
                val keys = a.keys()
                while (keys.hasNext()) {
                    val k = keys.next(); val area = k.toIntOrNull() ?: continue
                    val l = a.optJSONArray(k) ?: continue
                    out[area] = (0 until l.length()).mapNotNull { i ->
                        val q = l.optJSONArray(i) ?: return@mapNotNull null
                        val id = q.optInt(0, 0); val n = q.optString(1, "")
                        if (id <= 0 || n.isEmpty()) null else Quest(id, n, q.optInt(2, 0), q.optInt(3, 0))
                    }
                }
                return Quests(out)
            }
        }
    }

    // ---------------------------------------------------------------- the keys
    /**
     * THE DUNGEONS MODE'S KEYS (the Map room's way: B one step back, D-pad up / down the rows). LIST: up / down the dungeons, A opens
     * one, B back to the map. PAGE: up / down the boss and quest rows, LB / RB the floor (wing), X the plan's storey, B back to the
     * list. Y and the sticks: nothing here (the map's own). [Do.Leave] = B on the list: the room's map again.
     */
    enum class View { LIST, PAGE }
    sealed class Do {
        object None : Do()
        object Leave : Do()
        data class Open(val index: Int) : Do()
        object Back : Do()
        data class Floor(val d: Int) : Do()
        object Storey : Do()
    }
    class Nav {
        var view = View.LIST
        var sel = 0                 // the list's row
        var row = 0                 // the page's row (bosses then quests)
        fun press(k: String, listSize: Int, pageRows: Int): Do = when (view) {
            View.LIST -> when (k) {
                "PADDUP" -> { if (listSize > 0) sel = (sel - 1 + listSize) % listSize; Do.None }
                "PADDDOWN" -> { if (listSize > 0) sel = (sel + 1) % listSize; Do.None }
                "PAD1" -> if (sel in 0 until listSize) { view = View.PAGE; row = 0; Do.Open(sel) } else Do.None
                "PAD2" -> Do.Leave
                else -> Do.None
            }
            View.PAGE -> when (k) {
                "PADDUP" -> { if (pageRows > 0) row = (row - 1).coerceAtLeast(0); Do.None }
                "PADDDOWN" -> { if (pageRows > 0) row = (row + 1).coerceAtMost(pageRows - 1); Do.None }
                "PADLSHOULDER" -> Do.Floor(-1)
                "PADRSHOULDER" -> Do.Floor(1)
                "PAD3" -> Do.Storey
                "PAD2" -> { view = View.LIST; Do.Back }
                else -> Do.None
            }
        }
        /** straight onto [index]'s page (the room opening on the dungeon the player is in) */
        fun openOn(index: Int) { sel = index.coerceAtLeast(0); view = View.PAGE; row = 0 }
    }

    /** the floor [d] steps from [current] (LB / RB), wrapping */
    fun stepFloor(d: Dungeon, current: String?, step: Int): String {
        val i = d.floors.indexOfFirst { it.id == current }.coerceAtLeast(0)
        return d.floors[((i + step) % d.floors.size + d.floors.size) % d.floors.size].id
    }

    /**
     * THE ROOM OPENS ON ITS OWN (the user's pick): true when [run] has just put the player into a dungeon of the atlas that the mode is
     * not already showing (an "enter" / a "zone" into another dungeon); a run's zone changes inside the same one never re-open it after
     * the player has backed out to the map.
     */
    fun opensOn(atlas: Atlas, before: Run, run: Run): Dungeon? {
        val d = here(atlas, run) ?: return null
        val was = here(atlas, before)
        return if (was?.map != d.map || run.ev == "enter") d else null
    }
}
