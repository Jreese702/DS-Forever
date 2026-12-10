package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * THE TRACKED GUIDE AND THE FOCUSED TASK (feat/levelsmith-hide; the user, 2026-12-10, on the Guide tab: "I think that it makes sense for us
 * to be able to track things like the guied in professions and that tracking should become the active focused ttask/quest on the home").
 *
 * THE TRACKED GUIDE: the Guide tab's "Track guide" box keeps LevelSmith's guide for one profession in the tracker. It follows LevelSmith's
 * CURRENT step by itself: every `lsguide` for that profession (the add-on LevelSmith_DSForever sends the step it is on; a reached skill
 * target is the next step as soon as it sends it) is kept here as last seen, so the card stays after a restart or while LevelSmith talks
 * about another profession. Its card ([card]): the step's recipe, "Craft N more (to skill Y)", every material "have/need name", the step
 * n/of as its tag. X / a long press on its row, or the box again, untracks it.
 *
 * THE FOCUSED TASK (latest wins): what the player tracked LAST - a recipe (the recipe page's Track recipe) or the guide - is the focused
 * task: Home's card and the tracker's top spot show it in the focused quest's place ([MapView.focusedCard]). A quest focused afterwards in
 * any of the app's ways (Home's list, the map module, the Map room, the Quests room, Track & focus), the custom pin focused, or Polestar's
 * row picked lets it go ([release]): the quest (pin, Polestar) is the focus again. Untracking the focused recipe / guide lets it go too,
 * and the card is the game's focused quest again (if any). A on its row opens it in the Professions room (the guide: its Guide tab).
 *
 * WHERE IT LIVES: in the app only, per character (the add-on's name-realm, [ProfessionsStore.who]) in [FILE], as [TrackedRecipes] keeps
 * its recipes. Nothing goes to the game: no tap, no CVar, binding or macro.
 */
object TrackedTasks {
    const val FILE = "tracked_tasks.json"
    /** the Guide tab's check box words (Tr: es / fr) */
    const val TRACK_WORD = "Track guide"
    const val UNTRACK_WORD = "Untrack guide"

    /** the focused task: a tracked recipe (its id) or the tracked guide */
    sealed class Focus {
        data class Recipe(val id: Int) : Focus()
        object Guide : Focus() { override fun toString() = "Guide" }
    }

    /** the tracked guide: its profession (skill line id and name), its icon as last seen, and its last `lsguide` document for it */
    class GuideEntry(val prof: Int, val name: String, val icon: Int, val doc: String?) {
        fun json(): JSONObject = JSONObject().put("p", prof).put("n", name).put("i", icon).apply { if (doc != null) put("d", doc) }
        /** the step as last seen, or null (none kept yet) */
        fun guide(): ProfessionsModel.Guide? = doc?.let { runCatching { ProfessionsModel.parseGuide(JSONObject(it)) }.getOrNull() }
        companion object {
            fun parse(o: JSONObject?): GuideEntry? {
                o ?: return null
                val n = o.optString("n", "")
                if (n.isEmpty()) return null
                return GuideEntry(o.optInt("p"), n, o.optInt("i"), o.optString("d", "").ifEmpty { null })
            }
        }
    }

    private class Char(var guide: GuideEntry? = null, var focus: Focus? = null)

    private var store: TrackedRecipes.Store = Mem()
    private class Mem : TrackedRecipes.Store {
        var text: String? = null
        override fun read(): String? = text
        override fun write(text: String) { this.text = text }
    }
    private val byWho = LinkedHashMap<String, Char>()
    /** bumped on every change: the views re-read when it moved */
    @Volatile var version = 0
        private set

    @Synchronized fun init(s: TrackedRecipes.Store) {
        store = s
        byWho.clear()
        try {
            val o = s.read()?.let { JSONObject(it) } ?: JSONObject()
            for (who in o.keys()) {
                val c = o.optJSONObject(who) ?: continue
                val f = when (val k = c.optString("f", "")) {
                    "g" -> Focus.Guide
                    "" -> null
                    else -> k.removePrefix("r:").toIntOrNull()?.takeIf { k.startsWith("r:") && it > 0 }?.let { Focus.Recipe(it) }
                }
                val ch = Char(GuideEntry.parse(c.optJSONObject("g")), f)
                if (who.isNotEmpty() && (ch.guide != null || ch.focus != null)) byWho[who] = ch
            }
        } catch (_: Throwable) { }
        version++
    }

    /** the tests: an empty store in memory */
    @Synchronized fun reset() { init(Mem()) }

    private fun save() {
        val o = JSONObject()
        for ((who, c) in byWho) {
            if (c.guide == null && c.focus == null) continue
            val j = JSONObject()
            c.guide?.let { j.put("g", it.json()) }
            when (val f = c.focus) { is Focus.Recipe -> j.put("f", "r:${f.id}"); Focus.Guide -> j.put("f", "g"); null -> {} }
            o.put(who, j)
        }
        try { store.write(o.toString()) } catch (_: Throwable) { }
    }
    private fun changed() { save(); version++ }

    // ---------------------------------------------------------------- the tracked guide

    @Synchronized fun guide(who: String): GuideEntry? = byWho[who]?.guide

    /** the guide of profession [name] is tracked for [who] */
    @Synchronized fun isGuideTracked(who: String, name: String): Boolean = byWho[who]?.guide?.name?.equals(name, ignoreCase = true) == true

    /**
     * track ([on]) LevelSmith's guide for profession [prof] / [name] (one at a time: another profession's replaces it) with its current
     * `lsguide` [doc], and make it the focused task (latest wins); or untrack it (its focus goes with it). False = nothing changed
     */
    fun setGuide(who: String, prof: Int, name: String, icon: Int, doc: String?, on: Boolean): Boolean {
        val did = synchronized(this) {
            if (who.isEmpty() || name.isEmpty()) return false
            val c = byWho.getOrPut(who) { Char() }
            if (on) {
                c.guide = GuideEntry(prof, name, icon, doc ?: c.guide?.takeIf { it.name.equals(name, ignoreCase = true) }?.doc)
                c.focus = Focus.Guide
            } else {
                if (c.guide?.name?.equals(name, ignoreCase = true) != true) return false
                c.guide = null
                if (c.focus == Focus.Guide) c.focus = null
            }
            if (c.guide == null && c.focus == null) byWho.remove(who)
            changed()
            true
        }
        if (did && on) CustomPin.focus(false)          // latest wins: the custom pin lets the focus go (outside our lock)
        return did
    }

    /**
     * a new `lsguide` [g] (its document [doc]) for character [who]: the tracked guide of the same profession takes it, so its card
     * follows LevelSmith's current step. True = the tracked guide changed
     */
    @Synchronized fun onGuide(who: String, g: ProfessionsModel.Guide, doc: String): Boolean {
        val c = byWho[who] ?: return false
        val e = c.guide ?: return false
        if (!e.name.equals(g.prof, ignoreCase = true) || e.doc == doc) return false
        c.guide = GuideEntry(e.prof, e.name, e.icon, doc)
        changed()
        return true
    }

    // ---------------------------------------------------------------- the focused task

    /** recipe [id] was just tracked (the recipe page's box): it is the focused task (latest wins) */
    fun focusRecipe(who: String, id: Int): Boolean {
        val did = synchronized(this) {
            if (who.isEmpty() || id <= 0) return false
            val c = byWho.getOrPut(who) { Char() }
            if (c.focus == Focus.Recipe(id)) return false
            c.focus = Focus.Recipe(id)
            changed()
            true
        }
        if (did) CustomPin.focus(false)
        return did
    }

    /** recipe [id] was untracked: when it was the focused task, the focus goes back to the game's quest */
    @Synchronized fun recipeGone(who: String, id: Int): Boolean {
        val c = byWho[who] ?: return false
        if (c.focus != Focus.Recipe(id)) return false
        c.focus = null
        if (c.guide == null) byWho.remove(who)
        changed()
        return true
    }

    /** another focus was picked (a quest, the custom pin, Polestar's row): the focused task lets go. True = it held */
    @Synchronized fun release(who: String): Boolean {
        val c = byWho[who] ?: return false
        if (c.focus == null) return false
        c.focus = null
        if (c.guide == null) byWho.remove(who)
        changed()
        return true
    }

    /** [release] for the character in the game now */
    fun releaseNow(): Boolean = release(ProfessionsStore.who)

    /**
     * the focused task of [who], only while it is still tracked (a recipe untracked elsewhere, a guide gone: none). [recipeTracked] =
     * whether a recipe id is tracked ([TrackedRecipes.isTracked] in the app)
     */
    fun focus(who: String, recipeTracked: (Int) -> Boolean = { TrackedRecipes.isTracked(who, it) }): Focus? {
        val (f, hasGuide) = synchronized(this) { byWho[who].let { it?.focus to (it?.guide != null) } }
        return when (f) {                                 // (TrackedRecipes asked outside our lock: it calls recipeGone under its own)
            is Focus.Recipe -> f.takeIf { recipeTracked(f.id) }
            Focus.Guide -> f.takeIf { hasGuide }
            null -> null
        }
    }

    fun focusNow(): Focus? = focus(ProfessionsStore.who)

    // ---------------------------------------------------------------- the guide's card

    /** the card's words: [title] the step's recipe (or the route's state), [lines] (text, done), [tag] "Step n/of" */
    class Card(val title: String, val lines: List<Pair<String, Boolean>>, val tag: String?)

    /**
     * the tracked guide's card from its step [g] (null: none seen yet - the profession's name and "Open the Guide tab"). Lines in the
     * player's language ([Tr]): "Craft N more (to skill Y)", each material "have/need name" (done when the bags and bank hold enough,
     * as LevelSmith counts them), the grey note, the next training when one is ready
     */
    fun card(e: GuideEntry, g: ProfessionsModel.Guide?): Card {
        if (g == null) return Card("LevelSmith: ${e.name}", listOf(Tr.t("Open the Guide tab") to false), null)
        val p = ProfessionsModel.guidePage(g)
        val title = when {
            g.done -> Tr.t("Route complete")
            g.recipe == null -> Tr.t("Next step not matched yet")
            else -> g.recipe
        }
        val lines = ArrayList<Pair<String, Boolean>>()
        if (!g.done && g.recipe != null) {
            val craft = when {
                g.crafts > 0 && g.to > 0 -> Tr.t("Craft ${g.crafts} more (to skill ${g.to})")
                g.crafts > 0 -> Tr.t("Craft ${g.crafts} more")
                g.to > 0 -> p.range
                else -> null
            }
            craft?.let { lines.add(it to false) }
            p.learn?.let { lines.add(it to false) }
            p.grey?.let { lines.add(it to false) }
            for (m in g.mats) lines.add("${m.have}/${m.need} ${m.name ?: Tr.t("item ${m.item}")}" to (m.have >= m.need))
        }
        if (p.trainNow) p.train?.let { lines.add(it to false) }
        return Card(title, lines, p.step)
    }
}
