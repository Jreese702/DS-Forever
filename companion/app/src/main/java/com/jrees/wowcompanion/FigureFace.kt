package com.jrees.wowcompanion

/**
 * WHAT THE FACE PICKER SHOWS OF A CHOICE, made while the game is closed and kept (nothing is read or drawn beside the game): the game's
 * own names in its own language, its colours, and where neither tells the choices apart (faces have no names at all) a small picture of
 * the head. Pure.
 */
object FigureFace {
    /** a head's side in pixels, and how many stand beside each other on the sheet */
    const val PX = 128
    const val ACROSS = 8

    /** [options] with the names of the game's tables; without the tables they stay numbers */
    fun named(options: List<FigureRules.Option>, readTable: (Int) -> ByteArray?): List<FigureRules.Option> {
        fun names(t: FigureTable, ids: Set<Int>): Map<Int, String> = runCatching {
            val db = Db2(readTable(t.file)!!, t.name)
            check(db.layoutHash == t.layout)
            db.rows(strings = setOf(0)).filter { it.id in ids }.associate { it.id to it.str(0) }
        }.getOrDefault(emptyMap())
        val o = names(FigureTable.OPTION, options.map { it.id }.toSet())
        val c = names(FigureTable.CHOICE, options.flatMap { it.choices }.toSet())
        return options.map { FigureRules.Option(it.id, it.choices, it.default, it.colours, o[it.id].orEmpty(), it.choices.map { i -> c[i].orEmpty() }) }
    }

    /** does an option need pictures: a choice without a colour, or two of one colour (the taurens' patterns) */
    fun pictured(o: FigureRules.Option): Boolean {
        if (o.choices.size < 2) return false
        val c = List(o.choices.size) { colour(o, it) }
        return c.any { it == null } || c.toSet().size < c.size
    }

    /** the swatch of choice [i]: one or two opaque colours, null = none */
    fun colour(o: FigureRules.Option, i: Int): Pair<Int, Int>? {
        val a = o.colours.getOrElse(2 * i) { 0 }; val b = o.colours.getOrElse(2 * i + 1) { 0 }
        if (a == 0 && b == 0) return null
        return (a or OPAQUE) to ((if (b == 0) a else b) or OPAQUE)
    }

    /** the full list of [choices] for [options]: what is not allowed (any more) becomes the default */
    fun full(options: List<FigureRules.Option>, choices: Collection<Int>): List<Int> = options.map { o -> o.choices.firstOrNull { it in choices } ?: o.default }

    /** two heads look different: more than a few pixels (the body's tattoos are not seen on a head) */
    fun differ(a: IntArray, b: IntArray): Boolean {
        var n = 0
        for (i in a.indices) {
            val p = a[i]; val q = b[i]
            if (p != q && (0..24 step 8).any { Math.abs((p ushr it and 0xFF) - (q ushr it and 0xFF)) > 20 }) n++
        }
        return n > a.size / 1000
    }
    private const val OPAQUE = 0xFF000000.toInt()

    /** the heads of one look: [choices] in the sheet's order, [PX] px each, [ACROSS] a row */
    class Sheet(val choices: List<Int>, val argb: IntArray) {
        val w get() = ACROSS * PX
        val h get() = argb.size / w
    }
    fun sheet(heads: Map<Int, IntArray>): Sheet {
        val rows = (heads.size + ACROSS - 1) / ACROSS
        val out = IntArray(rows * PX * ACROSS * PX)
        heads.values.forEachIndexed { i, p -> for (y in 0 until PX) p.copyInto(out, ((i / ACROSS) * PX + y) * ACROSS * PX + (i % ACROSS) * PX, y * PX, (y + 1) * PX) }
        return Sheet(heads.keys.toList(), out)
    }
}
