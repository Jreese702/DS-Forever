package com.jrees.wowcompanion

/**
 * ONE TIMED REDRAW PER VIEW (fix/bottom-idle). A view whose onDraw asks to be drawn again later (a countdown's next second, a sweep's
 * next step, a pulse's next frame) used postInvalidateDelayed - and every OTHER draw of that view in between (a document, a press, a
 * parent's layout) asked again, a second chain beside the first that never ended: each draw adds a chain, two chains merge only when
 * they land in the same vsync, so a view with a 1 s countdown (Home's buffs, the aura sheet, the party's buff line) gathered chains
 * until it drew at nearly every vsync. The 1585 lab on the Thor (2026-12-05): ~300 bottom frames per 5 s in the world with nothing
 * moving.
 *
 * [Slot.at] keeps ONE pending redraw per view, the EARLIEST asked: a draw asks again for what it still needs, so a later time asked
 * while an earlier one stands is covered by the earlier draw's own ask (and several asks in one draw - a flash's 16 ms beside a
 * countdown's 1 s - keep the shortest). Only for asks made FROM A DRAW: a one-off "draw again at T" from an event (a note that expires
 * with no draw asking for it) keeps postInvalidateDelayed, as a later time is not covered there.
 *
 * Each timed redraw is an animation's frame for the lab's split ([BottomFrames.ask], the view's name). Pure [Slot] (clock and posts
 * passed in): RedrawLaterTest.
 */
object RedrawLater {
    /** a pending redraw whose time passed this long ago never ran (a detached view's queue dropped it): it no longer covers a new ask */
    const val LOST_MS = 250L
    private const val NONE = Long.MIN_VALUE

    class Slot(
        private val clock: () -> Long,
        private val post: (Runnable, Long) -> Unit,
        private val remove: (Runnable) -> Unit,
        private val redraw: () -> Unit,
    ) {
        private var dueAt = NONE
        private val run = Runnable { dueAt = NONE; redraw() }

        /** draw again in [ms] (from a draw); covered by an earlier pending one */
        fun at(ms: Long) {
            val d = ms.coerceAtLeast(0L)
            val now = clock()
            val due = now + d
            if (dueAt != NONE && dueAt <= due && now - dueAt < LOST_MS) return
            remove(run)
            dueAt = due
            post(run, d)
        }

        /** nothing pending any more (the view went away) */
        fun cancel() { remove(run); dueAt = NONE }

        /** tests: a redraw is pending */
        val pending: Boolean get() = dueAt != NONE
    }

    private val slots = java.util.WeakHashMap<android.view.View, Slot>()

    /** [v]'s slot (UI thread) */
    fun of(v: android.view.View): Slot = slots.getOrPut(v) {
        val tag = v.javaClass.simpleName
        // the 1610 merge: the slot reaches its view only weakly - a WeakHashMap's value that held its key kept every view (and its host)
        // that ever asked for a redraw (HostsReleasedTest: "static RedrawLater.slots")
        val w = java.lang.ref.WeakReference(v)
        Slot({ android.os.SystemClock.uptimeMillis() }, { r, ms -> w.get()?.postDelayed(r, ms) }, { r -> w.get()?.removeCallbacks(r) },
            { BottomFrames.ask(tag); w.get()?.invalidate() })
    }
}

/** draw this view again in [ms], asked from its draw: one pending redraw per view, the earliest (RedrawLater) */
fun android.view.View.redrawIn(ms: Long) = RedrawLater.of(this).at(ms)
