package com.jrees.wowcompanion

/**
 * THE VENDOR STRIP'S LEFT SIDE (issue 756, a player: "hitting repair all in the merchant ui hides the sell all junk button"): Repair all,
 * Sell junk and what the last action answered. The answer took the whole side for its seconds, so both buttons went after a press of
 * either. Now they are drawn whatever is said, and each has ITS OWN PLACE: with a vendor who repairs, Sell junk stands right of Repair's
 * place even with nothing to repair, so it never slides under a finger that just pressed Repair all. The words go in a place that is
 * free ([Plan.words]), or on a bar right above the strip when there is none or they are too long for it. Pure (no android.*).
 */
object VendorStrip {
    const val REPAIR_W = 280f
    const val JUNK_W = 270f
    const val GAP = 12f
    /** Sell junk's narrowest box beside a full Repair box; with less, Repair's gives up its slack (down to [REPAIR_MIN]) first */
    const val JUNK_MIN = 220f
    const val REPAIR_MIN = 240f
    /** less than Sell junk's icon is no button */
    const val JUNK_ICON = 104f
    /** the words' place: its margin each side, and the least width worth using */
    const val PAD = 16f
    const val WORDS_MIN = 160f

    data class Span(val left: Float, val right: Float) { val width get() = right - left }
    /** null = not drawn; [words] null = no free place on the strip */
    data class Plan(val repair: Span?, val junk: Span?, val words: Span?)

    /** the strip from [left] to [right]; [canRepair] = this vendor repairs, [repair] / [junk] = there is something to repair / to sell */
    fun plan(left: Float, right: Float, canRepair: Boolean, repair: Boolean, junk: Boolean): Plan {
        val due = canRepair && repair
        var jl = left
        if (canRepair) jl = minOf(left + REPAIR_W + GAP, maxOf(right - JUNK_MIN, left + REPAIR_MIN + GAP))
        // a strip too narrow for the two: Sell junk is there at least once nothing is left to repair
        if (!due && right - jl < JUNK_ICON) jl = left
        val js = Span(jl, minOf(jl + JUNK_W, right)).takeIf { junk && it.width >= JUNK_ICON }
        val rs = Span(left, if (js != null) minOf(left + REPAIR_W, jl - GAP) else left + REPAIR_W).takeIf { due }
        val free = when {
            rs != null && js != null -> null
            rs != null -> Span(rs.right + PAD, right)
            js != null -> listOf(Span(left + PAD, js.left - PAD), Span(js.right + PAD, right)).maxByOrNull { it.width }
            else -> Span(left + PAD, right)
        }
        return Plan(rs, js, free?.takeIf { it.width >= WORDS_MIN || (rs == null && js == null) })
    }

    /** the words' place [w] when a button at [left] writes past its box (French: "Vendre la camelote") to [textEnd]; null = too little left */
    fun after(w: Span, left: Float, textEnd: Float): Span? =
        if (w.left < left) w else Span(maxOf(w.left, textEnd + PAD), w.right).takeIf { it.width >= WORDS_MIN }
}
