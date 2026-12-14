package com.jrees.wowcompanion

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * HOME'S TRACK PAD WIDGET (issue 552, a player: "i want an option to swap the chat or map into a trackpad"; the user, 2026-12-13: "The
 * track pad should be a new home widget"): the Track Pad tool's pad ([TrackpadView], its compact corner layout) as a widget at the foot
 * of the chat's or the map's column, S / M / L, off Home until Edit Home's "+" adds it.
 *
 * Touch only: a drag in the well moves the game's pointer, a quick tap is a left click, the two buttons under it the left and right
 * clicks - the tool's own ways into the game ([InputSink]: the pointer and the two mouse buttons, nothing else). The controller stays
 * Home's (the full tool, the pause wheel's Track Pad, keeps ZL / ZR and the D-pad nudges). The launcher's arrow on the top screen
 * ([InputSink.gamePointer]) shows from a touch until [ARROW_MS] after the last one; while the full tool is open ([busy]) it is the
 * tool's. Edit Home open: the pad takes no touch (Edit Home's own finger lifts and drags the widget).
 */
class HomeTrackpadView(context: Context) : FrameLayout(context) {
    val pad = TrackpadView(context).apply { compact = true }
    /** Edit Home is open (HomeView: its edit model): no touch reaches the game */
    var editingNow: () -> Boolean = { false }
    val editing: Boolean get() = editingNow()
    /** the full Track Pad & Keyboard tool is open (HomeView.typeWanted): the arrow is the tool's, never turned off from here */
    var busy: () -> Boolean = { false }
    private var arrowMine = false
    private var lastTouch = 0L

    init {
        addView(pad, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setWillNotDraw(true)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = editing

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (editing) return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !busy() && !arrowMine) { InputSink.gamePointer(true); arrowMine = true }
        lastTouch = SystemClock.uptimeMillis()
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            ui.removeCallbacks(arrowOff); ui.postDelayed(arrowOff, ARROW_MS)
        }
        return super.dispatchTouchEvent(e)
    }

    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val arrowOff = Runnable { arrowDone() }
    /** the arrow the widget turned on goes (not while the full tool has it) */
    fun arrowDone() {
        ui.removeCallbacks(arrowOff)
        if (!arrowMine) return
        arrowMine = false
        if (!busy()) InputSink.gamePointer(false)
    }
    /** the tests: the widget's arrow is on */
    fun arrowOn(): Boolean = arrowMine

    override fun onDetachedFromWindow() { arrowDone(); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) arrowDone()
    }

    companion object {
        /** the arrow stays this long after the last touch (the game hides its own cursor in gamepad mode) */
        const val ARROW_MS = 4_000L
    }
}
