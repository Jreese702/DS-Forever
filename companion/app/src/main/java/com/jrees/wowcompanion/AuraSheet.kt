package com.jrees.wowcompanion

/**
 * THE AURA SHEET (the user, 2026-12-03: "I also want to rework the buffs pop up list, its really hard to see what im doing in it and get
 * a good basis of what I am looking at"). The pure half of Home's buff / debuff sheet ([HomeView]'s AuraSheetView draws it): the user's
 * picks of 2026-12-03 -
 *  - ONE view of both: the Debuffs first (red), then the Buffs;
 *  - GROUPED BY KIND: the debuffs by the game's dispel type (Magic / Poison / Curse / Disease, each in the game's colour; anything else
 *    under "Other debuffs"), the buffs as yours / from others / weapon enchants / food & flasks;
 *  - each aura a big icon, the name, the stacks and a TIME-LEFT BAR that drains, the time as text, "No limit" for a permanent aura;
 *  - since the user's follow-up the same day ("I do want to be able to see them all at once"; the pick "the icon grid on top with
 *    details below"): every aura an icon in a grid across the sheet's top ([grid]), the chosen one's details under it.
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

    /** one aura on the sheet and the group it falls in */
    class Entry(val aura: HomeAura, val group: Group) {
        val debuff get() = group.debuff
    }

    /** every aura in the sheet's order: the Debuffs' groups first, then the Buffs'; within a group the game's own order */
    fun entries(buffs: List<HomeAura>, debuffs: List<HomeAura>): List<Entry> {
        val out = ArrayList<Entry>()
        for ((debuff, list) in listOf(true to debuffs, false to buffs)) {
            val by = list.groupBy { groupOf(it, debuff) }
            for (g in Group.values()) by[g]?.forEach { out.add(Entry(it, g)) }
        }
        return out
    }

    /**
     * THE ICON GRID (the user, 2026-12-03: "when opening it I do want to be able to see them all at once. maybe a list at the top that I
     * can cursor through and then the name just shows with the description"; the pick "go with A, the icon grid on top with details
     * below"): every aura an icon [size] px square at ([x], [y]) (the grid's px, 0 = its top left), its time under it in a band [TIME_H]
     * tall; [row] = its line of icons
     */
    class Cell(val entry: Entry, val x: Float, val y: Float, val size: Float, val row: Int) {
        val id get() = entry.aura.id
        val cx get() = x + size / 2f
    }
    /** a group's small coloured label, its left at [x] over the group's first icon, in the label band of [row] (its top [y]) */
    class Label(val group: Group, val x: Float, val y: Float, val row: Int)
    /** the laid grid: its icons in the cursor's order, the groups' labels, the icon size used, its whole height and its rows' tops */
    class Grid(val cells: List<Cell>, val labels: List<Label>, val size: Float, val height: Float, val rowTops: List<Float>) {
        fun cell(id: Int?): Cell? = cells.firstOrNull { it.id == id }
        /** a row's height: its label band, its icons and their time band */
        val rowH get() = LABEL_H + size + TIME_H
    }

    /** the icon sizes the grid tries, largest first: a sheet with more auras than fit steps down before the grid scrolls */
    val SIZES = listOf(64f, 52f, 44f)
    const val LABEL_H = 26f
    const val TIME_H = 24f
    const val ROW_GAP = 6f
    /** the space between two icons of a group (at least [MIN_PITCH] from one icon's left to the next: room for its time) */
    const val CELL_GAP = 12f
    const val MIN_PITCH = 58f
    /** the space between two groups on one row */
    const val GROUP_GAP = 30f

    /** one icon's left to the next one's */
    fun pitch(size: Float): Float = maxOf(size + CELL_GAP, MIN_PITCH)

    /**
     * the grid [width] px wide at icon [size]: the groups flow inline, a gap between them, each one's label over its first icon (a group
     * whose label or first icon does not fit the rest of a row starts the next row; a long group wraps). [labelW] = a label's width in px
     */
    fun layout(entries: List<Entry>, width: Float, size: Float, labelW: (Group) -> Float): Grid {
        val cells = ArrayList<Cell>(); val labels = ArrayList<Label>(); val tops = ArrayList<Float>()
        if (entries.isEmpty()) return Grid(cells, labels, size, 0f, tops)
        val rowH = LABEL_H + size + TIME_H
        val pitch = pitch(size)
        var row = 0; var x = 0f
        fun top(r: Int) = r * (rowH + ROW_GAP)
        tops.add(0f)
        fun newRow() { row++; x = 0f; tops.add(top(row)) }
        var i = 0
        while (i < entries.size) {
            val g = entries[i].group
            val lw = labelW(g)
            if (x > 0f && x + maxOf(lw, size) > width) newRow()
            val labelEnd = x + lw
            val labelRow = row
            labels.add(Label(g, x, top(row), row))
            while (i < entries.size && entries[i].group == g) {
                if (x > 0f && x + size > width) newRow()
                cells.add(Cell(entries[i], x, top(row) + LABEL_H, size, row))
                x += pitch
                i++
            }
            // the next group after a gap (never under this one's label)
            val end = x - pitch + maxOf(size, MIN_PITCH - CELL_GAP)
            x = (if (row == labelRow) maxOf(end, labelEnd) else end) + GROUP_GAP
        }
        return Grid(cells, labels, size, top(row) + rowH, tops)
    }

    /** the grid at the largest icon size whose height fits [maxH] (the smallest when none does: then it scrolls) */
    fun grid(entries: List<Entry>, width: Float, maxH: Float, labelW: (Group) -> Float): Grid {
        for (s in SIZES) { val g = layout(entries, width, s, labelW); if (g.height <= maxH) return g }
        return layout(entries, width, SIZES.last(), labelW)
    }

    /**
     * THE PAD IN THE GRID: [dx] -1 / +1 = the icon before / after the cursor's in the grid's order (along its row, on across a row's end
     * and the groups); [dy] -1 / +1 = the icon in the row above / below nearest the cursor's centre. Null = there is none that way (Down
     * from the last row: the details pane takes the cursor). A cursor on a gone aura (or none) = the first icon
     */
    fun move(g: Grid, cur: Int?, dx: Int, dy: Int): Int? {
        if (g.cells.isEmpty()) return null
        val i = g.cells.indexOfFirst { it.id == cur }
        if (i < 0) return g.cells.first().id
        val c = g.cells[i]
        if (dx != 0) return g.cells.getOrNull(i + dx.coerceIn(-1, 1))?.id
        if (dy == 0) return c.id
        val to = c.row + dy.coerceIn(-1, 1)
        return g.cells.filter { it.row == to }.minByOrNull { kotlin.math.abs(it.cx - c.cx) }?.id
    }

    /** the scroll that keeps [id]'s row whole (its label band too) in a grid box [visible] px tall, from [scroll] (the rare scroll) */
    fun keepInView(g: Grid, id: Int?, scroll: Float, visible: Float): Float {
        val c = g.cell(id) ?: return scroll
        val top = g.rowTops[c.row]
        val bottom = top + g.rowH
        val max = maxOf(0f, g.height - visible)
        val s = when {
            top < scroll -> top
            bottom > scroll + visible -> bottom - visible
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

    /** the details' line under the name: what kind of aura it is */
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

    /** the details' text: the game's whole tooltip, never cut (the details scroll); a word in its place when there is none */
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
