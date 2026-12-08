package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE COLLECTIONS ROOM, its pure half (the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; their picks:
 * "Own room, all tabs" - Mounts, Pets, Toys, Heirlooms when the game shows that tab, Appearances - and "List + details" for Mounts and
 * Pets). The add-on's `coll` document (WowCompanionCharacter/Character.lua, its COLLECTIONS ROOM block; tools/test_collections.py) read
 * into [State]; the tabs, the app-side filter (never the game's own journal filters), the cursor's steps and the words the room shows.
 * Nothing here taps or draws: CollectionsView does both.
 */
object CollectionsModel {
    /** the add-on's guest name on interact's shared capture */
    const val GUEST = "collections"

    enum class Tab(val word: String, val gameWord: String) {
        MOUNTS("Mounts", "MOUNTS"), PETS("Pets", "PETS"), TOYS("Toys", "TOY_BOX"), HEIRLOOMS("Heirlooms", "HEIRLOOMS"),
        LOOKS("Appearances", "WARDROBE")
    }

    data class Mount(val id: Int, val name: String, val icon: Int, val spell: Int, val fav: Boolean, val source: String?, val desc: String?)
    data class Pet(val guid: String, val name: String, val species: String?, val icon: Int, val fav: Boolean, val level: Int,
                   val source: String?, val desc: String?)
    data class Toy(val id: Int, val name: String, val icon: Int, val fav: Boolean, val has: Boolean, val tip: List<String>)
    data class Heirloom(val id: Int, val name: String, val icon: Int, val has: Boolean, val source: String?)
    /** one look: the game's visual id and an icon of one collected source */
    data class Look(val visual: Int, val icon: Int)
    data class LookCat(val cat: Int, val name: String, val count: Int, val looks: List<Look>, val worn: Set<Int>)

    data class MountState(val active: Int = 0, val mounted: Boolean = false, val refused: Map<Int, String> = emptyMap())
    data class PetState(val summoned: String? = null, val unlocked: Boolean = false, val refused: Map<String, String> = emptyMap())
    /** [total] = GetNumToys, [shown] = what the game's own toy filter shows (the only list the game lets us read) */
    data class Toys(val total: Int?, val shown: Int, val list: List<Toy>)
    data class Heirlooms(val on: Boolean, val partial: Boolean, val list: List<Heirloom>)
    data class Ctl(val held: Boolean = false, val want: Boolean = false, val why: String? = null, val n: Int = 0)
    /** the door: the fourth-page codes (Book b104: 7 open, 8 close; no game action), the pad's grid (its padtab row) */
    data class Door(val open: Int?, val close: Int?, val pad: JSONObject)

    /** co2: the add-on's echo of the last pick (k "m" / "p" / "t", the entry's id as text; armed = the toy the use cell holds) */
    data class Sel(val k: String, val id: String, val armed: Int?)
    /** co2: the room's own row "coll" (the Calendar row's guest): on = leased to the room now; its cells by name */
    data class Keys(val on: Boolean, val cols: Map<String, Int>)
    /** co2: the add-on's answer to a tap (`collack`) */
    data class Ack(val op: String, val id: String?, val ok: Boolean, val why: String?, val did: String?)

    data class State(
        val v: String? = null,
        val sel: Sel? = null, val keys: Keys? = null,
        val mounts: List<Mount>? = null, val ms: MountState = MountState(),
        val pets: List<Pet>? = null, val ps: PetState = PetState(),
        val toys: Toys? = null, val heir: Heirlooms? = null, val looks: List<LookCat>? = null,
        val ctl: Ctl = Ctl(), val door: Door? = null, val words: Map<String, String> = emptyMap(),
        val combat: Boolean = false,
    )

    // ---------------------------------------------------------------- the document

    private fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) optString(k).takeIf { it.isNotEmpty() } else null
    private inline fun <T> JSONArray?.each(f: (Int) -> T?): List<T> {
        val a = this ?: return emptyList()
        val out = ArrayList<T>(a.length())
        for (i in 0 until a.length()) f(i)?.let { out += it }
        return out
    }

    /** a `coll` document laid over the state before it (each part replaces its own; a part left out stays) */
    fun merge(old: State?, msg: JSONObject): State? {
        if (msg.optString("type") != "coll") return old
        val c = msg.optJSONObject("c") ?: JSONObject()
        var s = old ?: State()
        s = s.copy(v = msg.str("v") ?: s.v, combat = msg.optBoolean("combat", false))
        c.optJSONArray("m")?.let { a ->
            s = s.copy(mounts = a.each { i -> a.optJSONObject(i)?.let { o ->
                val id = o.optInt("id", 0); val n = o.str("n")
                if (id == 0 || n == null) null
                else Mount(id, n, o.optInt("i", 0), o.optInt("sp", 0), o.optBoolean("f", false), o.str("s"), o.str("d"))
            } })
        }
        c.optJSONObject("ms")?.let { o ->
            val x = HashMap<Int, String>()
            o.optJSONArray("x").each { i -> o.optJSONArray("x")?.optJSONArray(i)?.let { p -> x[p.optInt(0)] = p.optString(1, "") } }
            s = s.copy(ms = MountState(o.optInt("a", 0), o.optBoolean("mtd", false), x))
        }
        c.optJSONArray("p")?.let { a ->
            s = s.copy(pets = a.each { i -> a.optJSONObject(i)?.let { o ->
                val g = o.str("g"); val n = o.str("n")
                if (g == null || n == null) null
                else Pet(g, n, o.str("sn"), o.optInt("i", 0), o.optBoolean("f", false), o.optInt("lv", 0), o.str("s"), o.str("d"))
            } })
        }
        c.optJSONObject("ps")?.let { o ->
            val x = HashMap<String, String>()
            o.optJSONArray("x").each { i -> o.optJSONArray("x")?.optJSONArray(i)?.let { p -> x[p.optString(0)] = p.optString(1, "") } }
            s = s.copy(ps = PetState(o.str("a"), o.optBoolean("ul", false), x))
        }
        c.optJSONObject("t")?.let { o ->
            val l = o.optJSONArray("l")
            s = s.copy(toys = Toys(if (o.has("n")) o.optInt("n") else null, o.optInt("fl", 0), l.each { i -> l?.optJSONObject(i)?.let { t ->
                val id = t.optInt("id", 0); val n = t.str("n")
                if (id == 0 || n == null) null
                else Toy(id, n, t.optInt("i", 0), t.optBoolean("f", false), t.optBoolean("h", false),
                    t.optJSONArray("tl").each { k -> t.optJSONArray("tl")?.optString(k)?.takeIf { it.isNotEmpty() } })
            } }))
        }
        c.optJSONObject("h")?.let { o ->
            val l = o.optJSONArray("l")
            s = s.copy(heir = Heirlooms(o.optBoolean("on", false), o.optBoolean("fl", false), l.each { i -> l?.optJSONObject(i)?.let { t ->
                val id = t.optInt("id", 0); val n = t.str("n")
                if (id == 0 || n == null) null else Heirloom(id, n, t.optInt("i", 0), t.optBoolean("h", false), t.str("s"))
            } }))
        }
        c.optJSONArray("a")?.let { a ->
            s = s.copy(looks = a.each { i -> a.optJSONObject(i)?.let { o ->
                val n = o.str("n") ?: return@let null
                val l = o.optJSONArray("l")
                val w = o.optJSONArray("w")
                LookCat(o.optInt("c", 0), n, o.optInt("k", 0),
                    l.each { k -> l?.optJSONArray(k)?.let { p -> Look(p.optInt(0), p.optInt(1)) } },
                    w.each { k -> w?.optInt(k) }.toSet())
            } })
        }
        c.optJSONObject("ctl")?.let { o -> s = s.copy(ctl = Ctl(o.optBoolean("held"), o.optBoolean("want"), o.str("why"), o.optInt("n", 0))) }
        c.optJSONObject("door")?.let { o ->
            val pad = o.optJSONObject("pad")
            if (pad != null) s = s.copy(door = Door(if (o.has("open")) o.optInt("open") else null,
                if (o.has("close")) o.optInt("close") else null, pad))
        }
        if (c.has("sel")) s = s.copy(sel = c.optJSONObject("sel")?.let { o ->
            val k = o.str("k"); val id = if (o.has("id") && !o.isNull("id")) o.get("id").toString() else null
            if (k == null || id == null) null else Sel(k, id, if (o.has("armed") && !o.isNull("armed")) o.optInt("armed") else null)
        })
        c.optJSONObject("keys")?.let { o ->
            val cols = HashMap<String, Int>()
            o.optJSONObject("cols")?.let { cs -> for (k in cs.keys()) cols[k] = cs.optInt(k, -1) }
            s = s.copy(keys = Keys(o.optBoolean("on", false), cols))
        }
        c.optJSONObject("str")?.let { o ->
            val m = HashMap<String, String>()
            for (k in o.keys()) o.str(k)?.let { m[k] = it }
            s = s.copy(words = m)
        }
        return s
    }

    // ---------------------------------------------------------------- the tabs and the lists (the app-side filter only)

    /** the tabs on show: Heirlooms only while the game shows its tab (C_HeirloomInfo.HeirloomsAvailable) */
    fun tabs(s: State?): List<Tab> = Tab.values().filter { it != Tab.HEIRLOOMS || s?.heir?.on == true }

    /** the tab's name: the game's own word when the add-on sent it, else the app's */
    fun tabWord(s: State?, t: Tab): String = s?.words?.get(t.gameWord) ?: Tr.t(t.word)

    /** the tabs a Favorites-only box filters (the journal's own favorite flag; Heirlooms and Appearances have none) */
    fun hasFavFilter(t: Tab): Boolean = t == Tab.MOUNTS || t == Tab.PETS || t == Tab.TOYS

    /**
     * THE SEARCH (the user's pick "Add search": by name, app-side only): [q] keeps the entries whose name holds it (any case; a pet's own
     * name or its species). Blank = everything. The game's own journal searches are never set
     */
    fun matches(q: String, vararg names: String?): Boolean {
        val w = q.trim()
        return w.isEmpty() || names.any { it != null && it.contains(w, ignoreCase = true) }
    }
    /** the tabs with a search box (the named lists; Appearances' slots have none) */
    fun hasSearch(t: Tab): Boolean = t != Tab.LOOKS

    fun mounts(s: State?, favOnly: Boolean, q: String = ""): List<Mount> = s?.mounts.orEmpty().filter { (!favOnly || it.fav) && matches(q, it.name) }
    fun pets(s: State?, favOnly: Boolean, q: String = ""): List<Pet> = s?.pets.orEmpty().filter { (!favOnly || it.fav) && matches(q, it.name, it.species) }
    fun toys(s: State?, favOnly: Boolean, q: String = ""): List<Toy> = s?.toys?.list.orEmpty().filter { (!favOnly || it.fav) && matches(q, it.name) }
    fun heirlooms(s: State?, q: String = ""): List<Heirloom> = s?.heir?.list.orEmpty().filter { matches(q, it.name) }

    /** how many entries the tab's list holds now (the categories for Appearances) */
    fun count(s: State?, t: Tab, favOnly: Boolean, q: String = ""): Int = when (t) {
        Tab.MOUNTS -> mounts(s, favOnly, q).size
        Tab.PETS -> pets(s, favOnly, q).size
        Tab.TOYS -> toys(s, favOnly, q).size
        Tab.HEIRLOOMS -> heirlooms(s, q).size
        Tab.LOOKS -> s?.looks.orEmpty().size
    }

    /** the part of the tab has come at all (else the room says it waits for the game) */
    fun loaded(s: State?, t: Tab): Boolean = when (t) {
        Tab.MOUNTS -> s?.mounts != null
        Tab.PETS -> s?.pets != null
        Tab.TOYS -> s?.toys != null
        Tab.HEIRLOOMS -> s?.heir != null
        Tab.LOOKS -> s?.looks != null
    }

    /** the header's note for the tab */
    fun note(s: State?, t: Tab, favOnly: Boolean, q: String = ""): String? {
        if (!loaded(s, t)) return null
        if (q.isNotBlank() && hasSearch(t)) return "${count(s, t, favOnly, q)} ${Tr.t("found")}"
        val n = count(s, t, favOnly)
        return when (t) {
            Tab.MOUNTS -> if (favOnly) "$n ${Tr.t("favorites")}" else "$n ${Tr.t("mounts")}"
            Tab.PETS -> if (favOnly) "$n ${Tr.t("favorites")}" else "$n ${Tr.t("pets")}"
            Tab.TOYS -> {
                val l = s?.toys?.list.orEmpty()
                "${l.count { it.has }} ${Tr.t("of")} ${s?.toys?.total ?: l.size} ${Tr.t("toys")}"
            }
            Tab.HEIRLOOMS -> { val l = heirlooms(s); "${l.count { it.has }} ${Tr.t("of")} ${l.size} ${Tr.t("heirlooms")}" }
            Tab.LOOKS -> "${s?.looks.orEmpty().sumOf { it.count }} ${Tr.t("looks collected")}"
        }
    }

    /**
     * THE TOY LIST'S CAVEAT (the plan: the game lets an add-on read toys only through its own filtered index): the line the room shows
     * when the game's toy filter hides some (null when it shows them all). Never changed from here: the filter is the game window's
     */
    fun toyFilterLine(s: State?): String? {
        val t = s?.toys ?: return null
        val total = t.total ?: return null
        if (t.shown >= total) return null
        return "${Tr.t("The game's own toy filter shows")} ${t.shown} ${Tr.t("of")} $total. ${Tr.t("Change it in the game's window.")}"
    }

    /** a mount's line under its name: active, mounted, the game's own refusal */
    fun mountLine(s: State?, m: Mount): String? = when {
        s?.ms?.active == m.id -> Tr.t("Summoned")
        else -> s?.ms?.refused?.get(m.id)?.takeIf { it.isNotEmpty() }
    }
    fun mountRefused(s: State?, m: Mount): Boolean = s?.ms?.refused?.containsKey(m.id) == true && s.ms.active != m.id

    fun petLine(s: State?, p: Pet): String? = when {
        s?.ps?.summoned == p.guid -> Tr.t("Summoned")
        else -> s?.ps?.refused?.get(p.guid)?.takeIf { it.isNotEmpty() }
    }
    fun petRefused(s: State?, p: Pet): Boolean = s?.ps?.refused?.containsKey(p.guid) == true && s.ps.summoned != p.guid

    /** the line under the Appearances grid when a category holds more looks than the add-on sends */
    fun lookCapLine(cat: LookCat): String? =
        if (cat.count > cat.looks.size) "${Tr.t("Showing")} ${cat.looks.size} ${Tr.t("of")} ${cat.count}" else null

    // ---------------------------------------------------------------- co2: THE ACTIONS (Summon / Favorite / Use toy; the user's picks)

    const val ROW = "coll"
    /** the most entries a pick can name (hundreds 0-4, tens, ones: Character.lua's row) */
    const val PICK_MAX = 500

    fun parseAck(msg: JSONObject): Ack? {
        if (msg.optString("type") != "collack") return null
        return Ack(msg.optString("op"), if (msg.has("id") && !msg.isNull("id")) msg.get("id").toString() else null,
            msg.optBoolean("ok", false), msg.str("why"), msg.str("did"))
    }

    /** the pick's kind for a tab (null: nothing to pick there) */
    fun kind(t: Tab): String? = when (t) { Tab.MOUNTS -> "m"; Tab.PETS -> "p"; Tab.TOYS -> "t"; else -> null }

    /** the entry at [i] of the tab's list as shown: its id (as the echo says it) and its place in the add-on's own list (unfiltered) */
    fun target(s: State?, t: Tab, favOnly: Boolean, i: Int, q: String = ""): Pair<String, Int>? = when (t) {
        Tab.MOUNTS -> mounts(s, favOnly, q).getOrNull(i)?.let { m -> m.id.toString() to s!!.mounts!!.indexOf(m) }
        Tab.PETS -> pets(s, favOnly, q).getOrNull(i)?.let { p -> p.guid to s!!.pets!!.indexOf(p) }
        Tab.TOYS -> toys(s, favOnly, q).getOrNull(i)?.let { x -> x.id.toString() to s!!.toys!!.list.indexOf(x) }
        else -> null
    }

    /** the add-on's echo names this entry: its actions may go */
    fun echoed(s: State?, kind: String?, id: String?): Boolean = kind != null && id != null && s?.sel?.k == kind && s.sel.id == id

    /** the taps that pick entry [raw] (0-based) of [kind]: the kind's cell, then one hundreds, tens and ones cell; null = cannot */
    fun pickCells(s: State?, kind: String, raw: Int): List<Pair<String, Int>>? {
        val k = s?.keys?.takeIf { it.on } ?: return null
        if (raw < 0 || raw >= PICK_MAX) return null
        val kc = k.cols["k$kind"] ?: return null
        val h0 = k.cols["h0"] ?: return null; val t0 = k.cols["t0"] ?: return null; val o0 = k.cols["o0"] ?: return null
        return listOf(ROW to kc, ROW to h0 + raw / 100, ROW to t0 + (raw / 10) % 10, ROW to o0 + raw % 10)
    }

    /** an action's cell on the row ("sum", "fav", "rnd", "rp", "use") */
    fun actCell(s: State?, key: String): Pair<String, Int>? {
        val k = s?.keys?.takeIf { it.on } ?: return null
        return k.cols[key]?.let { ROW to it }
    }

    /** one button of the details pane: [key] the cell it taps ("win" = the game's window), its glyph on the pad */
    data class Btn(val key: String, val label: String, val glyph: String?, val enabled: Boolean, val waiting: Boolean = false)
    const val WIN = "win"

    /** the details pane's buttons for the entry at [i] of the tab as shown ([fight]: summons and favorites wait for its end) */
    fun buttons(s: State?, t: Tab, favOnly: Boolean, i: Int, fight: Boolean, q: String = ""): List<Btn> {
        val win = Btn(WIN, "Game window", null, true)
        val tg = target(s, t, favOnly, i, q)
        val echo = tg != null && echoed(s, kind(t), tg.first)
        val row = s?.keys?.on == true
        val wait = tg != null && !echo && !fight && row
        return when (t) {
            Tab.MOUNTS -> {
                val m = mounts(s, favOnly, q).getOrNull(i)
                val out = m != null && s?.ms?.active == m.id
                listOfNotNull(
                    m?.let { Btn("sum", if (out) "Dismiss" else "Summon", "rev_a", echo && !fight && (out || !mountRefused(s, it)), wait) },
                    m?.let { Btn("fav", if (it.fav) "Unfavorite" else "Favorite", "rev_y", echo && !fight, wait) },
                    Btn("rnd", "Random favorite", "rev_x", row && !fight && s?.mounts.orEmpty().any { it.fav }),
                    win)
            }
            Tab.PETS -> {
                val p = pets(s, favOnly, q).getOrNull(i)
                val out = p != null && s?.ps?.summoned == p.guid
                listOfNotNull(
                    p?.let { Btn("sum", if (out) "Dismiss" else "Summon", "rev_a", echo && !fight && (out || !petRefused(s, it)), wait) },
                    p?.let { Btn("fav", if (it.fav) "Unfavorite" else "Favorite", "rev_y", echo && !fight && s?.ps?.unlocked == true, wait) },
                    // co3, the user's pick "Add random pet": the game's own random favorite pet (no pick needed, as the mount one)
                    Btn("rp", "Random favorite", "rev_x", row && !fight && s?.ps?.unlocked == true && s.pets.orEmpty().any { it.fav }),
                    win)
            }
            Tab.TOYS -> {
                val x = toys(s, favOnly, q).getOrNull(i)
                listOfNotNull(
                    x?.let { Btn("use", "Use", "rev_a", echo && it.has && !fight && s?.sel?.armed == it.id, wait && it.has) },
                    x?.let { Btn("fav", if (it.fav) "Unfavorite" else "Favorite", "rev_y", echo && !fight, wait) },
                    win)
            }
            else -> listOf(win)
        }
    }

    /** the line a refused tap says (the game's own words where it gave them) */
    fun ackLine(a: Ack): String? {
        if (a.ok) return null
        return when (a.why) {
            null -> Tr.t("The game refused it")
            "combat" -> Tr.t("After the fight")
            "filtered" -> Tr.t("Hidden by the game's own mount filter: favorite it in the game's window")
            "locked" -> Tr.t("The game's pet journal is locked")
            "cannot" -> Tr.t("The game can't favorite that one")
            "not collected" -> Tr.t("Not collected")
            "gone", "lost tap", "nothing picked", "not armed" -> Tr.t("Try again")
            else -> a.why
        }
    }

    // ---------------------------------------------------------------- the cursor's steps (the app owns the cursor)

    /** the grid's columns per tab (a list is one column) */
    fun cols(t: Tab): Int = when (t) {
        Tab.MOUNTS, Tab.PETS, Tab.LOOKS -> 1
        Tab.TOYS, Tab.HEIRLOOMS -> TOY_COLS
    }
    const val TOY_COLS = 6
    const val LOOK_COLS = 5

    /**
     * one D-pad step inside a list / grid of [n] entries and [cols] columns from [i]: the new index, or null when the step leaves it
     * (up from the first row, left from the first column, right from the last column or the last entry, down from the last row)
     */
    fun step(i: Int, n: Int, cols: Int, key: String): Int? {
        if (n <= 0) return null
        val at = i.coerceIn(0, n - 1)
        return when (key) {
            "PADDUP" -> (at - cols).takeIf { it >= 0 }
            "PADDDOWN" -> (at + cols).takeIf { it < n } ?: if (cols > 1 && at / cols < (n - 1) / cols) n - 1 else null
            "PADDLEFT" -> if (cols > 1 && at % cols > 0) at - 1 else null
            "PADDRIGHT" -> if (cols > 1 && at % cols < cols - 1 && at + 1 < n) at + 1 else null
            else -> at
        }
    }

    /** the first row on show so that row [row] is in view, [visible] rows at a time */
    fun scrollFor(row: Int, first: Int, visible: Int, rows: Int): Int {
        if (visible <= 0) return 0
        var f = first
        if (row < f) f = row
        if (row >= f + visible) f = row - visible + 1
        return f.coerceIn(0, maxOf(0, rows - visible))
    }

    /** the next tab with L / R (wraps) */
    fun nextTab(s: State?, t: Tab, right: Boolean): Tab {
        val l = tabs(s)
        val i = l.indexOf(t).let { if (it < 0) 0 else it }
        return l[(i + (if (right) 1 else -1) + l.size) % l.size]
    }
}
