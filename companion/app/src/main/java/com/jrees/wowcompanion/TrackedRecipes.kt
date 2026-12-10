package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * RECIPES IN DS FOREVER'S OWN QUEST TRACKER (fix/professions-1610; the user on test 1609, 2026-12-08: "The track recipe button should track
 * it in our quests tracker"). The Professions room's Track recipe check box puts the recipe here (and takes it out again); the tracker list
 * (Home's map module, [MapList.Item.Recipe]) shows each one as a card: the recipe's name, its profession's icon in the disc's place, every
 * reagent as "have/need name" (done once the bags hold enough) and "Can make N" while the bags allow some. Its X (or a long press) untracks it,
 * A opens it in the Professions room.
 *
 * WHERE IT LIVES: in the app, kept per character (the add-on's name-realm, [ProfessionsStore.who]) in [FILE]. The game hands a profession's
 * recipes to add-ons only while its window is open, and the add-on's SavedVariables do not read back on this client (ProfessionsStore's
 * note), so the app keeps the recipe (its profession and id, and the name and icon as last seen) and reads the reagents from the book it
 * already keeps as last seen ([ProfessionsStore.book]); the counts are the bags' ([ProfessionsStore.counts], the Bags room's section, by item
 * id). Nothing goes to the game: no tap, no CVar, binding or macro. Several recipes may be tracked (at most [MAX]).
 */
object TrackedRecipes {
    const val FILE = "tracked_recipes.json"
    /** recipes tracked per character at most (the oldest goes first) */
    const val MAX = 10
    /** the room's check box words (Tr: es / fr) */
    const val TRACK_WORD = "Track recipe"
    const val UNTRACK_WORD = "Untrack recipe"

    /** one tracked recipe: its profession, its id, and its name / icon as last seen (the card's fallback when no book is kept) */
    class Entry(val prof: Int, val id: Int, val name: String, val icon: Int) {
        fun json(): JSONObject = JSONObject().put("p", prof).put("r", id).put("n", name).put("i", icon)
        companion object {
            fun parse(o: JSONObject?): Entry? {
                o ?: return null
                val p = o.optInt("p"); val r = o.optInt("r")
                if (p <= 0 || r <= 0) return null
                return Entry(p, r, o.optString("n", ""), o.optInt("i"))
            }
        }
    }

    /** one reagent line of a card: [have] in the bags of [need] for one craft */
    class Line(val name: String, val have: Int, val need: Int) {
        val done: Boolean get() = have >= need
        val text: String get() = "$have/$need $name"
    }

    /** what the tracker draws for one recipe: [profIcon] the profession's icon (0 none), [canMake] from the bags */
    class Row(val entry: Entry, val name: String, val profIcon: Int, val icon: Int, val lines: List<Line>, val canMake: Int)

    interface Store { fun read(): String?; fun write(text: String) }

    /** the app's store: [f] in the app's files, written through a .tmp beside it. It holds only the file (never the host: this object
     *  is a static, and a store that held the host kept a host that went: HostsReleasedTest) */
    class FileStore(private val f: java.io.File) : Store {
        override fun read(): String? = try { if (f.exists()) f.readText() else null } catch (_: Throwable) { null }
        override fun write(text: String) {
            try { val t = java.io.File(f.parentFile, f.name + ".tmp"); t.writeText(text); if (!t.renameTo(f)) { f.delete(); t.renameTo(f) } }
            catch (t: Throwable) { android.util.Log.w(HomeView.TAG, "tracked recipes not saved: ${t.message}") }
        }
    }

    private class Mem : Store {
        var text: String? = null
        override fun read(): String? = text
        override fun write(text: String) { this.text = text }
    }

    private var store: Store = Mem()
    /** name-realm -> its tracked recipes, oldest first */
    private val byWho = LinkedHashMap<String, MutableList<Entry>>()
    /** bumped on every change: the views re-read when it moved */
    @Volatile var version = 0
        private set

    @Synchronized fun init(s: Store) {
        store = s
        byWho.clear()
        try {
            val o = s.read()?.let { JSONObject(it) } ?: JSONObject()
            for (who in o.keys()) {
                val a = o.optJSONArray(who) ?: continue
                val l = ArrayList<Entry>()
                for (i in 0 until a.length()) Entry.parse(a.optJSONObject(i))?.let { e -> if (l.none { it.id == e.id }) l.add(e) }
                if (who.isNotEmpty() && l.isNotEmpty()) byWho[who] = l
            }
        } catch (_: Throwable) { }
        version++
    }

    /** the tests: an empty store in memory */
    @Synchronized fun reset() { init(Mem()) }

    @Synchronized fun list(who: String): List<Entry> = byWho[who]?.toList() ?: emptyList()

    @Synchronized fun isTracked(who: String, id: Int): Boolean = byWho[who]?.any { it.id == id } == true

    /** track ([on]) or untrack recipe [id] of profession [prof] for character [who]; false = nothing changed (no character yet: refused) */
    @Synchronized fun set(who: String, prof: Int, id: Int, name: String, icon: Int, on: Boolean): Boolean {
        if (who.isEmpty() || id <= 0) return false
        val l = byWho.getOrPut(who) { ArrayList() }
        val at = l.indexOfFirst { it.id == id }
        if (on) {
            if (at >= 0) return false
            l.add(Entry(prof, id, name, icon))
            while (l.size > MAX) l.removeAt(0)
        } else {
            if (at < 0) return false
            l.removeAt(at)
            if (l.isEmpty()) byWho.remove(who)
            TrackedTasks.recipeGone(who, id)                   // feat/levelsmith-hide: the focused task untracked: the quest's focus again
        }
        save()
        version++
        return true
    }

    @Synchronized fun untrack(who: String, id: Int): Boolean = set(who, 0, id, "", 0, on = false)

    private fun save() {
        val o = JSONObject()
        for ((who, l) in byWho) o.put(who, JSONArray().apply { l.forEach { put(it.json()) } })
        try { store.write(o.toString()) } catch (_: Throwable) { }
    }

    /**
     * the tracker's rows for [who], newest first: each recipe's reagents from [book] (its profession's book as last seen) and the counts
     * from [counts] (item id -> in the bags); a recipe whose book is not kept shows its name alone. [profIcon] = a profession's icon
     */
    fun rows(who: String, book: (Int) -> ProfessionsModel.Book?, profIcon: (Int) -> Int, counts: Map<Int, Int>): List<Row> =
        list(who).asReversed().map { e ->
            val r = book(e.prof)?.recipe(e.id)
            val lines = r?.reag?.map { g -> Line(g.name ?: "…", ProfessionsModel.have(g, counts), g.need.coerceAtLeast(1)) } ?: emptyList()
            val n = if (r != null) ProfessionsModel.fromBags(r, counts) else 0
            Row(e, r?.name ?: e.name, profIcon(e.prof), r?.icon ?: e.icon, lines, n)
        }

    /** the same for the character in the game now, from the Professions room's store */
    fun rowsNow(): List<Row> = rows(ProfessionsStore.who, { ProfessionsStore.book(it) },
        { p -> ProfessionsStore.overview?.list?.firstOrNull { it.id == p }?.icon ?: 0 }, ProfessionsStore.counts)

    /** the card's words: "Can make N" while the bags allow some, else nothing */
    fun canMakeWord(n: Int): String? = if (n > 0) "Can make $n" else null
}
