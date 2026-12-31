package com.jrees.wowcompanion

/** A COMMODITY'S PRICE TIERS AT THE AUCTION HOUSE (issue 772): what a quantity takes of each, and the scroll that shows it. Pure. */
object AhTiers {
    /** how many of each tier [q] takes, the first (cheapest) first; your own are never bought: 0 */
    fun take(counts: List<Int>, mine: List<Boolean>, q: Int): List<Int> {
        var left = q
        return counts.mapIndexed { k, n -> if (mine[k] || left <= 0) 0 else minOf(left, n).also { left -= it } }
    }

    /** the scroll that shows the row at [top] ([rowH] high) in a view [viewH] high, moved as little as possible */
    fun show(scroll: Float, top: Float, rowH: Float, viewH: Float): Float = when {
        top < scroll -> maxOf(0f, top)
        top + rowH > scroll + viewH -> top + rowH - viewH
        else -> scroll
    }
}
