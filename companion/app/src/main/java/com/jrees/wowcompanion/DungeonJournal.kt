package com.jrees.wowcompanion

/**
 * THE DUNGEON JOURNAL'S ONE LIST (feat/dungeon-journal; pure: no Android types, dsforever/src/test DungeonJournalTest). The user,
 * 2026-12-10 (testing 1644): "in the maps why can we still place bosses? also it needs their pictures- same thing in the journal tab-
 * which should be named dungeon journal ... we ned to find a way to ties this together better likd dungeon journal because right now it
 * feels like a shit deadend, especially the quests". Their pick: ONE Dungeon Journal - the Quests room's tab and the Map room's Dungeons
 * button open the same view ([DungeonAtlasPane]); this joins its two sources:
 *  - the ATLAS ([DungeonAtlas]: our shipped table + the player's own game files): the dungeon's map, its boss pins, its floors, this
 *    run's kills, QuestieDB's quests of its areas;
 *  - the JOURNAL ([DjTab.Book]: the third-party journal add-on, read live in the game by Quests.lua): bosses' portraits, levels and loot,
 *    its quests with objective, rewards and start spot, the dungeon's icon.
 * There is no shared key: they join by the dungeon's name ([DungeonAtlas.norm]); a journal dungeon named as a part of an atlas dungeon
 * ("<atlas name> <wing>") joins to it too. Each source alone still lists its dungeons. Bosses join by name, quests by quest id.
 */
object DungeonJournal {
    /** one dungeon of the list: the atlas's half and / or the journal's ([key] stays the same while both halves come and go) */
    class Entry(val atlas: DungeonAtlas.Dungeon?, val dj: DjTab.Dungeon?) {
        val key: String = if (dj != null) "dj:" + DungeonAtlas.norm(dj.name) else "at:" + (atlas?.id ?: "")
        /** the player's client's own name when both say the same (the atlas reads it from their game files), else the journal's
         *  (a wing it lists apart: "Scarlet Monastery Library") */
        val name: String get() = when {
            dj == null -> atlas?.name ?: ""
            atlas != null && atlas.name.isNotEmpty() && DungeonAtlas.norm(atlas.name) == DungeonAtlas.norm(dj.name) -> atlas.name
            else -> dj.name
        }
        val lo: Int get() = dj?.lo?.takeIf { it > 0 } ?: atlas?.lv?.get(0) ?: 0
        val hi: Int get() = dj?.hi?.takeIf { it > 0 } ?: atlas?.lv?.get(1) ?: 0
        /** the journal's icon for it (a game icon's file id), 0 = none: our own mark */
        val icon: Int get() = dj?.icon ?: 0
        val forever: Boolean get() = atlas?.forever ?: false
        fun levels(): String = if (lo <= 0) "" else if (lo == hi || hi <= 0) "$lo" else "$lo-$hi"
        fun fits(lv: Int): Boolean = lv > 0 && lo > 0 && lv in lo..maxOf(lo, hi)
    }

    /**
     * the list's dungeons: every atlas dungeon ([DungeonAtlas.Atlas.listed]) and every journal dungeon, each once - joined by name (a
     * journal dungeon named as a part of an atlas one, "Scarlet Monastery Library", joins to it; the atlas one is then not listed alone) -
     * by level, then name
     */
    fun entries(atlas: DungeonAtlas.Atlas, book: DjTab.Book): List<Entry> {
        val listed = atlas.listed()
        val byNorm = listed.associateBy { DungeonAtlas.norm(it.name) }
        val claimed = HashSet<String>()
        val out = ArrayList<Entry>()
        for (d in book.dungeons) {
            val a = join(d.name, listed, byNorm)
            if (a != null) claimed += a.id
            out += Entry(a, d)
        }
        for (a in listed) if (a.id !in claimed) out += Entry(a, null)
        return out.sortedWith(compareBy<Entry>({ if (it.lo > 0) it.lo else 999 }, { if (it.hi > 0) it.hi else 999 }, { it.name }))
    }

    /** the atlas dungeon [name] (the journal's) is: the same name, else the one it is a part of ("<its name> <wing>") */
    fun join(name: String, listed: List<DungeonAtlas.Dungeon>, byNorm: Map<String, DungeonAtlas.Dungeon> = listed.associateBy { DungeonAtlas.norm(it.name) }): DungeonAtlas.Dungeon? {
        val n = DungeonAtlas.norm(name)
        if (n.isEmpty()) return null
        byNorm[n]?.let { return it }
        return listed.filter { val a = DungeonAtlas.norm(it.name); a.length >= 6 && n.startsWith(a) }.maxByOrNull { it.name.length }
    }

    /** the journal dungeon of atlas dungeon [a] (the room opening on the dungeon the player is in), or null */
    fun djOf(a: DungeonAtlas.Dungeon, book: DjTab.Book): DjTab.Dungeon? {
        val n = DungeonAtlas.norm(a.name)
        return book.dungeons.firstOrNull { DungeonAtlas.norm(it.name) == n }
            ?: book.dungeons.firstOrNull { val j = DungeonAtlas.norm(it.name); n.length >= 6 && j.startsWith(n) }
    }

    // ---------------------------------------------------------------- the list's rows
    sealed class Row(val key: String) {
        class Head(key: String, val words: String, val count: Int) : Row(key)
        class Dg(val e: Entry, val here: Boolean) : Row(e.key)
    }
    const val HERE = "You are here"
    const val FOR_LEVEL = "For your level"
    const val ALL = "All dungeons"

    /** the list: the dungeon the player is in, then their level's, then the rest (each once); one section without a heading */
    fun rows(entries: List<Entry>, hereKey: String?, plv: Int): List<Row> {
        val out = ArrayList<Row>()
        val here = entries.firstOrNull { it.key == hereKey }
        val fit = entries.filter { it !== here && it.fits(plv) }
        val rest = entries.filter { it !== here && it !in fit }
        if (here != null) { out += Row.Head("h:here", HERE, 1); out += Row.Dg(here, true) }
        if (fit.isNotEmpty()) { out += Row.Head("h:fit", FOR_LEVEL, fit.size); fit.forEach { out += Row.Dg(it, false) } }
        if (rest.isNotEmpty()) {
            if (out.isNotEmpty()) out += Row.Head("h:all", ALL, rest.size)
            rest.forEach { out += Row.Dg(it, false) }
        }
        return out
    }

    // ---------------------------------------------------------------- a dungeon's bosses and quests
    /** a boss of the page: [at] its place in the atlas dungeon's bosses (its pin), -1 = the journal's only; [dj] the journal's half */
    class Boss(val name: String, val at: Int, val dj: DjTab.Boss?) {
        val level: Int get() = dj?.lv ?: 0
        val drops: List<DjTab.Item> get() = dj?.drops ?: emptyList()
    }

    /** [e]'s bosses: the atlas's in its order (each with the journal's boss of its name), then the journal's the atlas lacks */
    fun bosses(e: Entry, book: DjTab.Book): List<Boss> {
        val jb = e.dj?.let { book.detail(it.k)?.bosses }.orEmpty()
        val out = ArrayList<Boss>()
        val used = HashSet<Int>()
        val a = e.atlas
        if (a != null) for ((i, b) in a.bosses.withIndex()) {
            val n = DungeonAtlas.norm(b.name)
            val j = jb.indices.firstOrNull { it !in used && DungeonAtlas.norm(jb[it].name) == n }
            if (j != null) used += j
            out += Boss(b.name, i, j?.let { jb[it] })
        }
        // the journal's own order for its bosses the atlas has not (all of them without an atlas half)
        for ((j, b) in jb.withIndex()) if (j !in used) out += Boss(b.name, -1, b)
        return out
    }

    /** a quest of the page: the journal's ([dj], with its objective, rewards and spot) and / or QuestieDB's ([min] level) */
    class Quest(val id: Int, val name: String, val level: Int, val min: Int, val dj: DjTab.Quest?)

    /** [e]'s quests: the journal's in its order, then QuestieDB's of the dungeon's areas it lacks (by level), each quest id once */
    fun quests(e: Entry, book: DjTab.Book, qdb: DungeonAtlas.Quests): List<Quest> {
        val out = ArrayList<Quest>()
        val ids = HashSet<Int>()
        val q = e.atlas?.let { qdb.of(it) }.orEmpty()
        val mins = q.associate { it.id to it.min }
        for (j in e.dj?.let { book.detail(it.k)?.quests }.orEmpty()) {
            if (j.id > 0 && !ids.add(j.id)) continue
            out += Quest(j.id, j.name, j.lv, mins[j.id] ?: 0, j)
        }
        for (x in q) if (ids.add(x.id)) out += Quest(x.id, x.name, x.level, x.min, null)
        return out
    }
}
