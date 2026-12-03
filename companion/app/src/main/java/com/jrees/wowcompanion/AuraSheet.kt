package com.jrees.wowcompanion

/**
 * THE AURA SHEET (the user, 2026-12-03: "I also want to rework the buffs pop up list, its really hard to see what im doing in it and get
 * a good basis of what I am looking at"). The pure half of Home's buff / debuff sheet ([HomeView]'s AuraSheetView draws it): the user's
 * picks of 2026-12-03 -
 *  - ONE view of both: the Debuffs first (red), then the Buffs;
 *  - GROUPED BY KIND: the debuffs by the game's dispel type (Magic / Poison / Curse / Disease, each in the game's colour; anything else
 *    under "Other debuffs"), the buffs as yours / from others / weapon enchants / food & flasks;
 *  - each row a big icon, the name, the stacks and a TIME-LEFT BAR that drains, the time as text, "No limit" for a permanent aura.
 *
 * Every field comes from the Character add-on's `auras` document (Auras.lua): [HomeAura.mine] is the game's isFromPlayerOrPlayerPet and
 * [HomeAura.kind] the add-on's food / flask tag (a10). An older add-on sends neither: its buffs fall under "Other buffs" (never guessed
 * as yours or another's). Nothing here is read off the screen.
 */
object AuraSheet {
    /** a group's heading; [dispel] = the game's dispel type a debuff group stands for (its colour: UiKit.debuffColour) */
    enum class Group(val word: String, val debuff: Boolean, val dispel: String? = null) {
        MAGIC("Magic", true, "Magic"),
        POISON("Poison", true, "Poison"),
        CURSE("Curse", true, "Curse"),
        DISEASE("Disease", true, "Disease"),
        OTHER_DEBUFFS("Other debuffs", true),
        MINE("Yours", false),
        OTHERS("From others", false),
        ENCHANTS("Weapon enchants", false),
        CONSUMABLES("Food & flasks", false),
        /** the add-on did not say whose (an older add-on, or the game's aura lock hid it) */
        UNKNOWN("Other buffs", false),
    }

    /** the list's lines, top to bottom: a section's title, a group's heading, an aura's row ([h] = its height in px) */
    sealed class Line(val h: Float) {
        class Title(val debuff: Boolean, val count: Int) : Line(TITLE_H)
        class Head(val group: Group, val count: Int) : Line(HEAD_H)
        class Row(val aura: HomeAura, val group: Group) : Line(ROW_H) {
            val debuff get() = group.debuff
        }
    }

    const val TITLE_H = 58f
    const val HEAD_H = 44f
    const val ROW_H = 104f

    /** the group an aura falls in (the order of the checks is the user's: an enchant is an enchant, food and flasks before whose) */
    fun groupOf(a: HomeAura, debuff: Boolean): Group = if (debuff) when (a.dispel) {
        "Magic" -> Group.MAGIC
        "Poison" -> Group.POISON
        "Curse" -> Group.CURSE
        "Disease" -> Group.DISEASE
        else -> Group.OTHER_DEBUFFS
    } else when {
        a.enchant -> Group.ENCHANTS
        a.kind == "food" || a.kind == "flask" -> Group.CONSUMABLES
        a.mine == true -> Group.MINE
        a.mine == false -> Group.OTHERS
        else -> Group.UNKNOWN
    }

    /** the sheet's lines: the Debuffs' title and groups first, then the Buffs'; a section with no aura has no lines; within a group
     *  the game's own order */
    fun lines(buffs: List<HomeAura>, debuffs: List<HomeAura>): List<Line> {
        val out = ArrayList<Line>()
        for ((debuff, list) in listOf(true to debuffs, false to buffs)) {
            if (list.isEmpty()) continue
            out.add(Line.Title(debuff, list.size))
            val by = list.groupBy { groupOf(it, debuff) }
            for (g in Group.values()) {
                val auras = by[g] ?: continue
                out.add(Line.Head(g, auras.size))
                for (a in auras) out.add(Line.Row(a, g))
            }
        }
        return out
    }

    /** the aura rows alone, in the order the controller's cursor walks them (both sections, the debuffs first) */
    fun rows(lines: List<Line>): List<Line.Row> = lines.filterIsInstance<Line.Row>()

    /** the cursor one row up ([dir] < 0) or down: it never wraps, and crosses from the debuffs into the buffs; [cur] gone = the first */
    fun step(lines: List<Line>, cur: Int?, dir: Int): Int? {
        val r = rows(lines)
        if (r.isEmpty()) return null
        val i = r.indexOfFirst { it.aura.id == cur }
        if (i < 0) return r.first().aura.id
        return r[(i + dir.coerceIn(-1, 1)).coerceIn(0, r.size - 1)].aura.id
    }

    /** the row's top in the list (0 = the list's top, before any scroll); -1 = not in it */
    fun topOf(lines: List<Line>, id: Int?): Float {
        var y = 0f
        for (l in lines) {
            if (l is Line.Row && l.aura.id == id) return y
            y += l.h
        }
        return -1f
    }

    /** the whole list's height */
    fun height(lines: List<Line>): Float = lines.sumOf { it.h.toDouble() }.toFloat()

    /** the scroll that keeps row [id] whole in a list [visible] px high, from [scroll]; the row's group heading comes into view with
     *  the group's first row (so the kind always shows above the cursor) */
    fun keepInView(lines: List<Line>, id: Int?, scroll: Float, visible: Float): Float {
        val top = topOf(lines, id)
        if (top < 0f) return scroll
        val i = lines.indexOfFirst { it is Line.Row && it.aura.id == id }
        var lead = 0f
        var k = i - 1
        while (k >= 0 && lines[k] !is Line.Row) { lead += lines[k].h; k-- }
        val max = maxOf(0f, height(lines) - visible)
        val s = when {
            top - lead < scroll -> top - lead
            top + ROW_H > scroll + visible -> top + ROW_H - visible
            else -> scroll
        }
        return s.coerceIn(0f, max)
    }

    /** the time left as the sheet writes it: "1 h 5 m", "12 m", "4:05", "45 s"; "No limit" for a permanent aura; "" = not known (the
     *  game hid it) */
    fun timeText(a: HomeAura, left: Double?): String {
        if (left == null) return if (permanent(a)) "No limit" else ""
        val s = left.toInt().coerceAtLeast(0)
        return when {
            s >= 3600 -> if ((s % 3600) / 60 == 0) "${s / 3600} h" else "${s / 3600} h ${(s % 3600) / 60} m"
            s >= 600 -> "${(s + 30) / 60} m"
            s >= 60 -> "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
            else -> "$s s"
        }
    }

    /** a permanent aura: the game says it has no end (duration 0) and its name is known (a hidden one is not "no limit", it is unknown) */
    fun permanent(a: HomeAura): Boolean = a.duration <= 0.0 && !a.hidden

    /** the bar's fill, 1 = full, draining to 0 at the end; null = no bar (a permanent or an unknown aura) */
    fun fraction(a: HomeAura, left: Double?): Float? {
        if (left == null || a.duration <= 0.0) return null
        return (left / a.duration).toFloat().coerceIn(0f, 1f)
    }

    /** the side pane's line under the name: what kind of aura it is */
    fun kindWord(a: HomeAura, debuff: Boolean): String = when (groupOf(a, debuff)) {
        Group.MAGIC -> "Magic debuff"
        Group.POISON -> "Poison debuff"
        Group.CURSE -> "Curse debuff"
        Group.DISEASE -> "Disease debuff"
        Group.OTHER_DEBUFFS -> "Debuff"
        Group.MINE -> "Your buff"
        Group.OTHERS -> "A buff from someone else"
        Group.ENCHANTS -> "Weapon enchant"
        Group.CONSUMABLES -> if (a.kind == "flask") "Flask" else "Food"
        Group.UNKNOWN -> "Buff"
    }

    /** the side pane's text: the game's whole tooltip, never cut (the pane scrolls); a word in its place when there is none */
    fun tipText(a: HomeAura, debuff: Boolean, greyed: Boolean): String = when {
        a.tip.isNotEmpty() -> a.tip.joinToString("\n")
        greyed -> "Hidden by the game in combat"
        debuff -> "Debuffs cannot be removed"
        else -> ""
    }

    /** every word the sheet may show (es / fr carry them all: AuraSheetTest) */
    val WORDS: List<String> = Group.values().map { it.word } + listOf(
        "Buffs", "Debuffs", "Buffs and debuffs", "No limit", "Before the fight", "Remove", "Removing", "Close",
        "Magic debuff", "Poison debuff", "Curse debuff", "Disease debuff", "Debuff", "Your buff", "A buff from someone else",
        "Weapon enchant", "Flask", "Food", "Buff", "Hidden by the game in combat", "Debuffs cannot be removed",
        "A weapon enchant cannot be removed here", "Choose an aura",
    )
}
