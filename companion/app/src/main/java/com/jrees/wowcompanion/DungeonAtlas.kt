package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE DUNGEON ATLAS (feat/dungeon-atlas; the user, 2026-12-07: "build our own dungeon atlas ... and then making our own interface for
 * it"). Their picks: a Dungeons mode in the Map room that opens on its own when the player enters a dungeon; the game's own Encounter
 * Journal if it works, else our own table; floor art from our baked interiors with a simple layout where none exists; routes later.
 *
 * THE RUNTIME SPLIT (test 1613; the user's pick: "Rework the atlas so those names are read from the player's own game files at
 * runtime"; then: "Start the atlas"). Two halves joined here ([resolve]):
 * - the SHIPPED table ([parse]: assets/dungeons/dungeons.json, tools/dungeon_atlas_build.py) - ours and GPL only: the boss order, the
 *   wings, the level ranges, cMaNGOS's boss / rare names and pins, QuestieDB's entrances and each dungeon's QuestieDB zone ids ("qz",
 *   the join key); a wing of several names its subzones by the game's WMOAreaTable row ids ("w", numbers only). No dungeon name, no
 *   map id, no subzone name;
 * - the RUNTIME read ([Runtime]: [DungeonAtlasStep] reads the player's own Map / AreaTable / WMOAreaTable and writes
 *   dungeons/runtime.json in the app's storage): each dungeon's map and name, each wing's subzone names, and every other dungeon map's
 *   name (an unlisted dungeon the player enters still gets its page).
 * Until the runtime read is there ([Atlas.ready] false: a first launch, no game files yet) nothing resolves: the list says so and
 * nothing opens by itself.
 *
 * Pure (no Android): the table, where the player is ([Run], from Map.lua's "dungeon" document), the floor a subzone names
 * ([floorFor]), a boss's tick ([killed]), QuestieDB's quests per dungeon ([Quests], from Quests' "qdbdq", q77) and the keys ([Nav]).
 * Subzone names are the player's client's own (its language); boss names are cMaNGOS's English ones: another language's client ticks
 * by the encounter's name only when it matches (a boss kill's floor still moves the floor).
 */
object DungeonAtlas {
    /** a boss / rare / object's spot on the dungeon's map, world yards; null = "unplaced" (nothing is guessed) */
    data class Pin(val x: Double, val y: Double, val z: Double?)
    /** a floor (wing): [name] ours (empty: the dungeon's own name), [keys] the game's WMOAreaTable rows of its subzones (shipped),
     *  [sub] their names (read at runtime) */
    data class Floor(val id: String, val name: String, val sub: List<String>, val keys: List<Int> = emptyList())
    data class Boss(val name: String, val floor: String, val pin: Pin? = null)
    data class Thing(val name: String, val floor: String?, val pin: Pin?)
    data class Ent(val map: Int, val x: Double, val y: Double)
    /** [map] / [name]: from the runtime read (0 / "" in the shipped table); [areas]: QuestieDB's zone ids (qz) */
    data class Dungeon(
        val id: String, val map: Int, val areas: List<Int>, val name: String, val lv: IntArray?, val forever: Boolean,
        val seen: Boolean, val floors: List<Floor>, val bosses: List<Boss>, val orderKnown: Boolean, val ent: List<Ent>,
        val rares: List<Thing> = emptyList(), val objects: List<Thing> = emptyList(),
    ) {
        val allAreas: List<Int> get() = areas
        fun floor(id: String?): Floor? = floors.firstOrNull { it.id == id }
        /** a floor's shown name: ours, or the dungeon's own for its one floor */
        fun floorName(f: Floor): String = f.name.ifEmpty { name }
        fun levels(): String = lv?.let { if (it[0] == it[1]) "${it[0]}" else "${it[0]}-${it[1]}" } ?: ""
    }
    /**
     * [dungeons]: the shipped ones the runtime read resolved; [others]: every other dungeon map's name (runtime); [ready]: the runtime
     * read is there; [shipped]: how many the shipped table has
     */
    class Atlas(val dungeons: List<Dungeon>, val others: Map<Int, String> = emptyMap(), val ready: Boolean = true, val shipped: Int = dungeons.size) {
        private val byMapId = dungeons.associateBy { it.map }
        /** the dungeon on [map]: a resolved one, else an unlisted dungeon map of the game's (its own page: name only), else null */
        fun byMap(map: Int): Dungeon? = byMapId[map] ?: others[map]?.let { bare(map, it) }
        fun byId(id: String): Dungeon? = dungeons.firstOrNull { it.id == id } ?: id.removePrefix(BARE).toIntOrNull()?.takeIf { id.startsWith(BARE) }?.let { byMap(it) }
        /** the list: the dungeons of the table, by level (the unknown last), then name */
        fun listed(): List<Dungeon> = dungeons.filter { it.seen }
            .sortedWith(compareBy<Dungeon>({ it.lv?.get(0) ?: 999 }, { it.lv?.get(1) ?: 999 }, { it.name }))
    }
    const val BARE = "map"
    private fun bare(map: Int, name: String) = Dungeon("$BARE$map", map, emptyList(), name, null, forever = true, seen = false,
        floors = listOf(Floor("main", "", emptyList())), bosses = emptyList(), orderKnown = false, ent = emptyList())

    val EMPTY = Atlas(emptyList())
    /** no runtime read yet: nothing resolves */
    fun notReady(shipped: Int) = Atlas(emptyList(), emptyMap(), ready = false, shipped = shipped)

    /** the SHIPPED table (map 0, no names: [resolve] fills them) */
    fun parse(text: String): List<Dungeon> = runCatching { parse(JSONObject(text)) }.getOrDefault(emptyList())

    fun parse(o: JSONObject): List<Dungeon> {
        val a = o.optJSONArray("dungeons") ?: return emptyList()
        val out = ArrayList<Dungeon>()
        for (i in 0 until a.length()) {
            val d = a.optJSONObject(i) ?: continue
            val id = d.optString("id", "")
            val qz = ints(d.optJSONArray("qz"))
            if (id.isEmpty() || qz.isEmpty()) continue
            val floors = objs(d.optJSONArray("floors")).map { f ->
                Floor(f.optString("id"), f.optString("name", ""), emptyList(), ints(f.optJSONArray("w")))
            }.ifEmpty { listOf(Floor("main", "", emptyList())) }
            val lv = d.optJSONArray("lv")?.takeIf { it.length() == 2 }?.let { intArrayOf(it.optInt(0), it.optInt(1)) }
            out += Dungeon(
                id, 0, qz, "", lv, d.optString("kind") == "forever", true, floors,
                objs(d.optJSONArray("bosses")).map { b -> Boss(b.optString("n"), b.optString("f", floors[0].id), pin(b.opt("pin"))) },
                d.optString("bossOrder") == "ours",
                objs(d.optJSONArray("ent")).map { e -> Ent(e.optInt("m"), e.optDouble("x"), e.optDouble("y")) },
                things(d.optJSONArray("rares")), things(d.optJSONArray("objects")),
            )
        }
        return out
    }

    // ---------------------------------------------------------------- the runtime read (the player's own game files)
    /** a row of the game's Map table as [build] needs it: its id, name, InstanceType (1 = a dungeon) and AreaTableID */
    data class MapRow(val id: Int, val name: String, val type: Int, val area: Int)
    /** the runtime read: each shipped dungeon's map, name and wings' subzone names ([byId]); every dungeon map's name ([maps]) */
    class Runtime(val byId: Map<String, Resolved>, val maps: Map<Int, String>) {
        class Resolved(val map: Int, val name: String, val floors: Map<String, List<String>>)
        fun toJson(): JSONObject {
            val d = JSONObject()
            for ((id, r) in byId) d.put(id, JSONObject().put("map", r.map).put("name", r.name)
                .put("floors", JSONObject().apply { for ((f, l) in r.floors) put(f, JSONArray(l)) }))
            val m = JSONObject(); for ((k, v) in maps) m.put(k.toString(), v)
            return JSONObject().put("v", RUNTIME_V).put("dungeons", d).put("maps", m)
        }
        companion object {
            fun of(o: JSONObject): Runtime? {
                if (o.optInt("v", 0) != RUNTIME_V) return null
                val d = o.optJSONObject("dungeons") ?: return null
                val by = HashMap<String, Resolved>()
                for (id in d.keys()) {
                    val r = d.optJSONObject(id) ?: continue
                    val map = r.optInt("map", 0); val name = r.optString("name", "")
                    if (map <= 0 || name.isEmpty()) continue
                    val fo = r.optJSONObject("floors")
                    val floors = HashMap<String, List<String>>()
                    if (fo != null) for (f in fo.keys()) floors[f] = strs(fo.optJSONArray(f)).filter { it.isNotEmpty() }
                    by[id] = Resolved(map, name, floors)
                }
                val maps = HashMap<Int, String>()
                o.optJSONObject("maps")?.let { m -> for (k in m.keys()) { val id = k.toIntOrNull() ?: continue; m.optString(k, "").takeIf { it.isNotEmpty() }?.let { maps[id] = it } } }
                return Runtime(by, maps)
            }
            fun of(text: String): Runtime? = runCatching { of(JSONObject(text)) }.getOrNull()
        }
    }
    const val RUNTIME_V = 1

    /**
     * THE JOIN (the same rule tools/dungeon_atlas_build.py checks against the PC's tables): the first of [qz] that is a dungeon map's
     * own area (Map's AreaTableID) or an area on a dungeon map (AreaTable's ContinentID, [areaMap]) names the dungeon's map; null = none
     */
    fun resolveMap(qz: List<Int>, maps: List<MapRow>, areaMap: Map<Int, Int>): Int? {
        val dungeon = maps.filter { it.type == 1 }.sortedBy { it.id }
        val ids = dungeon.mapTo(HashSet()) { it.id }
        for (a in qz) {
            dungeon.firstOrNull { it.area == a }?.let { return it.id }
            areaMap[a]?.takeIf { it in ids }?.let { return it }
        }
        return null
    }

    /** the runtime read from the game's rows: [shipped] the table, [wmo] WMOAreaTable's names by row id (pure) */
    fun build(shipped: List<Dungeon>, maps: List<MapRow>, areaMap: Map<Int, Int>, wmo: Map<Int, String>): Runtime {
        val names = maps.associate { it.id to it.name.trim() }
        val by = LinkedHashMap<String, Runtime.Resolved>()
        for (d in shipped) {
            val m = resolveMap(d.areas, maps, areaMap) ?: continue
            val n = names[m]?.takeIf { it.isNotEmpty() } ?: continue
            val floors = LinkedHashMap<String, List<String>>()
            for (f in d.floors) if (f.keys.isNotEmpty()) floors[f.id] = f.keys.mapNotNull { wmo[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct()
            by[d.id] = Runtime.Resolved(m, n, floors)
        }
        val others = maps.filter { it.type == 1 && it.name.isNotBlank() }.associate { it.id to it.name.trim() }
        return Runtime(by, others)
    }

    /** the shipped table joined with the runtime read; no read = not ready (nothing resolves, nothing opens by itself) */
    fun resolve(shipped: List<Dungeon>, rt: Runtime?): Atlas {
        if (rt == null) return notReady(shipped.size)
        val out = shipped.mapNotNull { d ->
            val r = rt.byId[d.id] ?: return@mapNotNull null
            d.copy(map = r.map, name = r.name, floors = d.floors.map { f -> f.copy(sub = r.floors[f.id] ?: emptyList()) })
        }
        val taken = out.mapTo(HashSet()) { it.map }
        return Atlas(out, rt.maps.filterKeys { it !in taken }, ready = true, shipped = shipped.size)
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
     * THE DUNGEON JOURNAL'S KEYS (the Map room's Dungeons button and the Quests room's Dungeon Journal tab: the same view; B one step
     * back). LIST: Up / Down the dungeons (Up past the first: [Do.Top], the Quests room's tab row), A opens one, B leaves (the Map room's
     * map / Home). PAGE: Up / Down the boss and quest rows (the selected boss's pin lights), A picks the row ([Do.Pick]: its CARD opens -
     * a boss's portrait and loot, a quest's details with Track and Show on map), Left / Right and LB / RB the floor (wing), X the plan's
     * storey, B back to the list. A BOSS CARD: Up / Down walk its loot, B steps out of the loot, then closes the card ([Do.Close]). A
     * QUEST CARD: Left / Right its buttons, A presses one ([Do.Act]), B closes it. (feat/dungeon-journal; the user, 2026-12-10: "clicking
     * on bosses and quests dont do anything"; Y placed boss pins by hand until then: gone, the user's pick.)
     */
    enum class View { LIST, PAGE }
    enum class Card { NONE, BOSS, QUEST }
    sealed class Do {
        object None : Do()
        object Leave : Do()
        object Top : Do()
        data class Open(val index: Int) : Do()
        object Back : Do()
        data class Floor(val d: Int) : Do()
        object Storey : Do()
        data class Pick(val row: Int) : Do()
        object Close : Do()
        data class Act(val btn: Int) : Do()
    }
    class Nav {
        var view = View.LIST
        var sel = 0                 // the list's row (its dungeons only, not its headings)
        var row = 0                 // the page's row (bosses then quests)
        var card = Card.NONE        // the picked row's card
        var item = -1               // a boss card's loot under the cursor (-1: none)
        var btn = 0                 // a quest card's button under the cursor

        /** one press: [bossRows] of the [pageRows] are bosses (then quests); [items] the open boss card's loot, [btns] the open quest
         *  card's buttons */
        fun press(k: String, listSize: Int, pageRows: Int, bossRows: Int = pageRows, items: Int = 0, btns: Int = 0): Do = when (view) {
            View.LIST -> when (k) {
                "PADDUP" -> if (sel <= 0) { sel = 0; Do.Top } else { sel = (sel - 1).coerceAtMost(maxOf(0, listSize - 1)); Do.None }
                "PADDDOWN" -> { if (listSize > 0) sel = (sel + 1).coerceAtMost(listSize - 1); Do.None }
                "PAD1", "PADDRIGHT" -> if (sel in 0 until listSize) { view = View.PAGE; row = 0; closeCard(); Do.Open(sel) } else Do.None
                "PAD2" -> Do.Leave
                else -> Do.None
            }
            View.PAGE -> when (card) {
                Card.NONE -> when (k) {
                    "PADDUP" -> if (row <= 0 || pageRows == 0) { row = 0; Do.Top } else { row = (row - 1).coerceAtMost(pageRows - 1); Do.None }
                    "PADDDOWN" -> { if (pageRows > 0) row = (row + 1).coerceAtMost(pageRows - 1); Do.None }
                    "PAD1" -> if (row in 0 until pageRows) { pick(row, bossRows); Do.Pick(row) } else Do.None
                    "PADLSHOULDER", "PADDLEFT" -> Do.Floor(-1)
                    "PADRSHOULDER", "PADDRIGHT" -> Do.Floor(1)
                    "PAD3" -> Do.Storey
                    "PAD2" -> { view = View.LIST; Do.Back }
                    else -> Do.None
                }
                Card.BOSS -> when (k) {
                    "PADDUP" -> { if (item >= 0) item--; Do.None }
                    "PADDDOWN" -> { if (items > 0) item = (item + 1).coerceAtMost(items - 1); Do.None }
                    "PAD2", "PADDLEFT" -> if (item >= 0) { item = -1; Do.None } else { closeCard(); Do.Close }
                    "PADLSHOULDER" -> Do.Floor(-1)
                    "PADRSHOULDER" -> Do.Floor(1)
                    else -> Do.None
                }
                Card.QUEST -> when (k) {
                    "PADDLEFT" -> { btn = (btn - 1).coerceAtLeast(0); Do.None }
                    "PADDRIGHT" -> { if (btns > 0) btn = (btn + 1).coerceAtMost(btns - 1); Do.None }
                    "PAD1" -> if (btns > 0) Do.Act(btn.coerceIn(0, btns - 1)) else Do.None
                    "PAD2" -> { closeCard(); Do.Close }
                    else -> Do.None
                }
            }
        }
        /** the card of page row [r] open (a finger on it, or A) */
        fun pick(r: Int, bossRows: Int) { row = r; card = if (r < bossRows) Card.BOSS else Card.QUEST; item = -1; btn = 0 }
        fun closeCard() { card = Card.NONE; item = -1; btn = 0 }
        /** straight onto [index]'s page (the room opening on the dungeon the player is in) */
        fun openOn(index: Int) { sel = index.coerceAtLeast(0); view = View.PAGE; row = 0; closeCard() }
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
