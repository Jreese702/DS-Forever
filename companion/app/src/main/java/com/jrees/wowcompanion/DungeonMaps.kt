package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * THE GAME'S OWN DUNGEON MAPS (1616; the user, 2026-12-08: "I dont understand why we are drawing the dungeon maps at all? Can't we just
 * use the in game map files???", then, after the research, "Yes, build it"). The pure half: the recipe (assets/harvest/dungeonmap.json,
 * tools/dungeon_map_recipe.py: numbers only) says, per dungeon map, its floors in the game's order - each floor's art tiles, its world
 * box and its rooms - and [DungeonMapStep] stitches each floor from the player's own game files into dungeonmap/<uiMap>/base.webp. The
 * Map room's Dungeons page ([DungeonAtlasPane]) draws a floor's picture when it is made, the bosses' pins and the player placed with
 * the floor's box ([place]); else today's baked plan / simple layout. No Android types: the tests run it off-device.
 *
 * WHICH FLOOR A PIN IS ON ([pinFloors]): a pin has a height, so where the recipe has the floor's rooms ("g", Forever's own building)
 * the room box that holds the pin (3 yd slack) and is the smallest wins: floors stacked over each other (Scholomance, Shadowfang Keep,
 * Dire Maul) are told apart. Where it has none (Forever's building is not the one the art was drawn for) the floor's box alone: the
 * floors whose box holds the spot (of several, those whose rooms name the pin's wing, when any does), the smallest box; boxes alike
 * (Blackrock Spire's six floors) keep the pin on each of them: nothing is guessed.
 */
object DungeonMaps {
    const val RECIPE = "dungeonmap"
    const val ASSET = "harvest/$RECIPE.json"
    const val DIR = "dungeonmap"
    const val INDEX = "$DIR/index.json"
    const val INDEX_V = 1
    /** a pin within this many yards of a room's box is in it (the spawns stand on its floor, a little outside its walls) */
    const val SLACK = 3.0

    class Floor(val ui: Int, val w: Int, val h: Int, val tile: Int, val tiles: List<MapHarvest.Tile>,
                /** world [top (max X), bottom (min X), left (max Y), right (min Y)], or null (nothing is placed on it) */
                val box: DoubleArray?,
                /** the game's WMOAreaTable rows of its rooms (the wings' join key; their names read at runtime) */
                val wmo: List<Int>,
                /** its rooms' world boxes [x0, x1, y0, y1, z0, z1] (empty: Forever's building is not the art's) */
                val rooms: List<DoubleArray>) {
        fun file(): String = "$DIR/$ui/base.webp"
        fun area(): Double = box?.let { (it[0] - it[1]) * (it[2] - it[3]) } ?: Double.MAX_VALUE
    }

    /** our own placement of a boss (the user's pick, "Hand-place their pins"): on floor [ui] (0: on none of the art) at [x], [y] (0..1) */
    class Hand(val ui: Int, val x: Double, val y: Double)
    /** a dungeon's hand placements: [n] = its boss count when they were made (another count: the list changed, they are not used) */
    class Hands(val n: Int, val at: Map<Int, Hand>)

    class Recipe(val maps: Map<Int, List<Floor>>, val hands: Map<Int, Hands> = emptyMap()) {
        fun floors(map: Int): List<Floor> = maps[map].orEmpty()
        /** boss [i] (0-based, the atlas's order) of [d]: our placement, or null (the computed one stands) */
        fun hand(d: DungeonAtlas.Dungeon, i: Int): Hand? = hands[d.map]?.takeIf { it.n == d.bosses.size }?.at?.get(i)
        val all: List<Floor> get() = maps.values.flatten()
    }
    val NONE = Recipe(emptyMap())

    fun parse(text: String): Recipe = runCatching { parse(JSONObject(text)) }.getOrDefault(NONE)

    fun parse(o: JSONObject): Recipe {
        val d = o.optJSONObject("dungeons") ?: return NONE
        val out = LinkedHashMap<Int, List<Floor>>()
        val hands = HashMap<Int, Hands>()
        for (k in d.keys()) {
            val map = k.toIntOrNull() ?: continue
            val fa = d.optJSONObject(k)?.optJSONArray("floors") ?: continue
            val floors = ArrayList<Floor>()
            for (i in 0 until fa.length()) {
                val f = fa.optJSONObject(i) ?: continue
                val ui = f.optInt("ui", 0)
                val ts = f.optJSONArray("tiles") ?: continue
                val tiles = (0 until ts.length()).mapNotNull { j ->
                    val t = ts.optJSONArray(j) ?: return@mapNotNull null
                    if (t.length() < 3) null else MapHarvest.Tile(t.optInt(0), t.optInt(1), t.optInt(2))
                }
                if (ui <= 0 || tiles.isEmpty()) continue
                val box = f.optJSONArray("box")?.let { doubles(it) }?.takeIf { it.size == 4 && it[0] > it[1] && it[2] > it[3] }
                val rooms = f.optJSONArray("g")?.let { g -> (0 until g.length()).mapNotNull { j -> g.optJSONArray(j)?.let { doubles(it) }?.takeIf { it.size == 6 } } }
                    ?: emptyList()
                floors += Floor(ui, f.optInt("w", 1002), f.optInt("h", 668), f.optInt("tile", 256), tiles, box,
                    ints(f.optJSONArray("wmo")), rooms)
            }
            if (floors.isNotEmpty()) out[map] = floors
            d.optJSONObject(k)?.optJSONObject("hand")?.let { h ->
                val at = h.optJSONArray("at") ?: return@let
                val m = HashMap<Int, Hand>()
                for (j in 0 until at.length()) {
                    val a = at.optJSONArray(j)?.takeIf { it.length() >= 4 } ?: continue
                    val b = a.optInt(0); val ui = a.optInt(1); val x = a.optDouble(2); val y = a.optDouble(3)
                    if (b < 1 || ui < 0 || (ui > 0 && (x !in 0.0..1.0 || y !in 0.0..1.0))) continue
                    m[b - 1] = Hand(ui, x, y)
                }
                if (h.optInt("n", 0) > 0 && m.isNotEmpty()) hands[map] = Hands(h.optInt("n"), m)
            }
        }
        return Recipe(out, hands)
    }

    /** the recipe's fingerprint: the step's inputs (a new recipe builds again) and its stamp ([DungeonMapStep]) */
    fun fingerprint(bytes: ByteArray): String = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * the game floors (indexes into [floors]) boss [i] of [d] is drawn on: our hand placement first (its floor, or none), else its pin's
     * ([pinFloors]); null = it has no pin and no placement (unplaced)
     */
    fun bossFloors(recipe: Recipe, d: DungeonAtlas.Dungeon, i: Int, floors: List<Floor>, wing: String?,
                   wingsOf: (Floor) -> List<String>): List<Int>? {
        recipe.hand(d, i)?.let { h -> return if (h.ui == 0) emptyList() else listOfNotNull(floors.indexOfFirst { it.ui == h.ui }.takeIf { it >= 0 }) }
        val p = d.bosses.getOrNull(i)?.pin ?: return null
        return pinFloors(floors, p.x, p.y, p.z, wing, wingsOf)
    }

    // ---------------------------------------------------------------- placing
    /** a world spot (x north, y west) on [f]'s picture, as fractions 0..1 of its width / height (null: no box) */
    fun place(f: Floor, x: Double, y: Double): DoubleArray? {
        val b = f.box ?: return null
        return doubleArrayOf((b[2] - y) / (b[2] - b[3]), (b[0] - x) / (b[0] - b[1]))
    }

    fun inBox(f: Floor, x: Double, y: Double): Boolean = f.box?.let { x <= it[0] && x >= it[1] && y <= it[2] && y >= it[3] } ?: false

    /** the wings ([DungeonAtlas.Floor] ids) whose game keys [f]'s rooms share, the most shared first (empty: it names none) */
    fun wingsOf(f: Floor, d: DungeonAtlas.Dungeon): List<String> {
        if (f.wmo.isEmpty()) return emptyList()
        val mine = f.wmo.toHashSet()
        return d.floors.map { it.id to it.keys.count { k -> k in mine } }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }

    /** the indices of [floors] a pin at (x, y, z) of [wing] is drawn on (the class comment's rule); empty = none */
    fun pinFloors(floors: List<Floor>, x: Double, y: Double, z: Double?, wing: String?, wingsOf: (Floor) -> List<String>): List<Int> {
        if (z != null) {
            var best = Double.MAX_VALUE
            val score = HashMap<Int, Double>()
            for ((i, f) in floors.withIndex()) {
                val v = f.rooms.filter { r ->
                    x >= r[0] - SLACK && x <= r[1] + SLACK && y >= r[2] - SLACK && y <= r[3] + SLACK && z >= r[4] - SLACK && z <= r[5] + SLACK
                }.minOfOrNull { r -> (r[1] - r[0]) * (r[3] - r[2]) * (r[5] - r[4]) } ?: continue
                score[i] = v; if (v < best) best = v
            }
            if (score.isNotEmpty()) return score.filter { it.value <= best * 1.01 }.keys.sorted()
        }
        val inside = floors.indices.filter { inBox(floors[it], x, y) }
        // several floors hold the spot: the ones whose rooms name the pin's wing (or name none), when any does
        val cand = if (inside.size > 1 && wing != null) inside.filter { i -> wingsOf(floors[i]).let { it.isEmpty() || wing in it } }.ifEmpty { inside }
            else inside
        if (cand.isEmpty()) return emptyList()
        val a0 = cand.minOf { floors[it].area() }
        return cand.filter { floors[it].area() <= a0 * 1.01 }
    }

    /**
     * the floor the player is on, by the subzone [sub] the game names (the runtime names of each floor's rooms, [subs] by uiMap), else
     * by the atlas's wing [wing] (the first floor whose rooms name it), else [current] kept
     */
    fun floorFor(floors: List<Floor>, subs: Map<Int, List<String>>, sub: String?, wing: String?, current: Int,
                 wingsOf: (Floor) -> List<String>): Int {
        val s = sub?.let { DungeonAtlas.norm(it) }.orEmpty()
        if (s.isNotEmpty()) floors.indexOfFirst { f -> subs[f.ui].orEmpty().any { DungeonAtlas.norm(it) == s } }.takeIf { it >= 0 }?.let { return it }
        if (wing != null) {
            val own = floors.indexOfFirst { f -> wingsOf(f).firstOrNull() == wing }
            if (own >= 0 && wingsOf(floors[current.coerceIn(0, floors.size - 1)]).firstOrNull() != wing) return own
        }
        return current.coerceIn(0, maxOf(0, floors.size - 1))
    }

    // ---------------------------------------------------------------- what the step made (its index in the art folder)
    /** [made]: the floors whose picture is made (uiMap ids); [subs]: each floor's room names (the player's own game files) */
    class Index(val made: Set<Int>, val subs: Map<Int, List<String>>) {
        fun toJson(): JSONObject = JSONObject().put("v", INDEX_V).put("made", JSONArray(made.sorted()))
            .put("sub", JSONObject().apply { for ((k, v) in subs) if (v.isNotEmpty()) put(k.toString(), JSONArray(v)) })
        companion object {
            val EMPTY = Index(emptySet(), emptyMap())
            fun of(text: String): Index? = runCatching {
                val o = JSONObject(text)
                if (o.optInt("v") != INDEX_V) return null
                val made = ints(o.optJSONArray("made")).toSet()
                val subs = HashMap<Int, List<String>>()
                o.optJSONObject("sub")?.let { s -> for (k in s.keys()) k.toIntOrNull()?.let { id ->
                    s.optJSONArray(k)?.let { a -> subs[id] = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } } } }
                Index(made, subs)
            }.getOrNull()
        }
    }

    /** the room names of each floor, from the game's WMOAreaTable names by row id ([wmoNames]; pure) */
    fun subsOf(r: Recipe, wmoNames: Map<Int, String>): Map<Int, List<String>> =
        r.all.associate { f -> f.ui to f.wmo.mapNotNull { wmoNames[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct() }

    /**
     * WHAT THE PAGE SHOWS for a dungeon on [map] (pure, the tests): [Show.ART] its floors have game pictures made (tabs = the game's
     * floors); [Show.BUILDING] it has game art that is not made yet (today's drawing, and a plain line saying the map comes); [Show.NONE]
     * the game has no map art for it (today's drawing, nothing said)
     */
    enum class Show { ART, BUILDING, NONE }
    fun show(r: Recipe, idx: Index?, map: Int): Show {
        val fl = r.floors(map)
        if (fl.isEmpty()) return Show.NONE
        return if (idx != null && fl.any { it.ui in idx.made }) Show.ART else Show.BUILDING
    }

    private fun doubles(a: JSONArray): DoubleArray = DoubleArray(a.length()) { a.optDouble(it) }
    private fun ints(a: JSONArray?): List<Int> = if (a == null) emptyList() else (0 until a.length()).map { a.optInt(it) }
}
