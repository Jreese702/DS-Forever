package com.jrees.wowcompanion

import android.graphics.RectF

/**
 * THE TOOLTIP'S PLACE BY THE CURSOR (feat/disenchant-rework; the user, 2026-12-06: "when hovering an item to dienchant the tooltip offset
 * needs to move down a bit and to the right, its covering the other items too much (in general the tooltips should be offset like this so
 * they aren't covering the super nearby stuff)"). The bottom screen's one rule for a tooltip that stands BESIDE the thing under the cursor
 * (a bag tile, the Disenchant grid's tile, a spell's cell): past the anchor's right edge by [GAP] plus [DX] of the anchor's width, its top
 * [DY] of the anchor's height under the anchor's top. The neighbour on the right keeps its near half and the row under the anchor its whole
 * width; the anchor itself is never covered. No room on the right: the mirror on the left (the same offsets); room on neither side:
 * clamped inside. The top is clamped inside the room (a tall tooltip is lifted, never off the screen). Pure: no Canvas, no View.
 */
object TipPlace {
    /** past the anchor's edge: this share of its width (plus [GAP]) */
    const val DX = 0.5f
    /** under the anchor's top: this share of its height */
    const val DY = 0.5f
    /** the gap between the anchor's edge and the offset (the Bags tooltip's old gap) */
    const val GAP = 18f

    /** the tooltip's left edge, [tw] wide, beside [anchor] inside [left, right]; second = it stands on the anchor's right */
    fun x(anchor: RectF, tw: Float, left: Float, right: Float, gap: Float = GAP): Pair<Float, Boolean> {
        val off = gap + anchor.width() * DX
        val onR = anchor.right + off
        val onL = anchor.left - off - tw
        val onRight = onR + tw <= right || onL < left
        val x = (if (onRight) onR else onL).coerceIn(left, maxOf(left, right - tw))
        return x to onRight
    }

    /** where the tooltip's top wants to be: [DY] of the anchor's height under its top */
    fun y(anchor: RectF): Float = anchor.top + anchor.height() * DY

    /** the top of one [th] tall: [y], clamped inside [top, bottom] (lifted when it would run off the room's foot) */
    fun y(anchor: RectF, th: Float, top: Float, bottom: Float): Float = y(anchor).coerceAtMost(bottom - th).coerceAtLeast(top)

    /** the whole box: [tw] x [th] beside [anchor] inside [room] */
    fun box(anchor: RectF, tw: Float, th: Float, room: RectF, gap: Float = GAP): RectF {
        val x = x(anchor, tw, room.left, room.right, gap).first
        val y = y(anchor, th, room.top, room.bottom)
        return RectF(x, y, x + tw, y + th)
    }
}
