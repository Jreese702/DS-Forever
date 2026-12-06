package com.jrees.wowcompanion

/**
 * THE BOX OVER A PANE, WATCHED WITHOUT DRAWING (fix/bottom-idle). Home's buffs pane leaves out the open quest panel's box (it lies over
 * the map); it used to follow the box by drawing itself again every 100 ms while a panel was open - ten bottom-screen frames a second
 * with nothing changing. Now a cheap look every 100 ms ([changed]) and a draw only when the box moved, came or went. Pure:
 * BottomIdleTest.
 */
class CoverWatch {
    private var on = false
    private var l = 0f; private var t = 0f; private var r = 0f; private var b = 0f

    /** the box the pane was drawn round (null = none) */
    fun drew(box: android.graphics.RectF?) = drew(box != null, box?.left ?: 0f, box?.top ?: 0f, box?.right ?: 0f, box?.bottom ?: 0f)
    fun drew(present: Boolean, left: Float, top: Float, right: Float, bottom: Float) {
        on = present; l = left; t = top; r = right; b = bottom
    }

    /** the box now differs from the one drawn (moved, came or went) */
    fun changed(box: android.graphics.RectF?): Boolean =
        changed(box != null, box?.left ?: 0f, box?.top ?: 0f, box?.right ?: 0f, box?.bottom ?: 0f)
    fun changed(present: Boolean, left: Float, top: Float, right: Float, bottom: Float): Boolean =
        present != on || (present && (left != l || top != t || right != r || bottom != b))

    /** a box was drawn round (a look is due) */
    val watching: Boolean get() = on

    companion object { const val LOOK_MS = 100L }
}
