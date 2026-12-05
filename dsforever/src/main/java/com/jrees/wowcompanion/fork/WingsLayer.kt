package com.jrees.wowcompanion.fork

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.jrees.wowcompanion.TopWings

/**
 * THE TOP SCREEN'S WINGS DRAWN BY THE APP (feat/app-wings; the user's pick 2026-12-05 "App draws both"): [TopWings]' layer over the game
 * on display 0 - TWO small never-focused, never-touched Dialogs on the launcher's activity (as [TopWindow] / [SubWindow]: app windows
 * over the game's surface, NOT an overlay window, no permission), one per half (the D-pad's and the faces'), each only as big as its
 * half's path on the top screen, so the compositor blends two small boxes over the game, not a full-screen layer.
 *
 *  - FLAG_NOT_FOCUSABLE: never the keys (the game keeps the controller); FLAG_NOT_TOUCHABLE: every touch goes through to what is under
 *    it; FLAG_NOT_TOUCH_MODAL + LAYOUT_NO_LIMITS: placed in top px wherever the half needs; no dim, transparent, no window animation.
 *  - Never a display mode, a refresh rate or a frame-rate hint of its own (the game's panel mode is StreamRate's alone).
 *  - Hardware accelerated (the activity's, asked again here): the pieces draw through the band's own Canvas code on the RenderThread.
 *  - GONE when not needed ([place] null): the decor's visibility GONE = no surface, nothing to compose, the game alone on the panel.
 *  - A redraw only when asked ([redraw] = the next vsync, coalesced by the view; [redrawIn] = one delayed one): the slide asks every
 *    frame while it moves, the band's state changes ask once (TopWings.poke).
 * A window the system refuses (a bad token, the display gone) = [TopWings.layerBroke]: the add-on's Wings show again.
 */
internal class WingsLayer(private val activity: Activity) : TopWings.Layer {
    private val size: IntArray = run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.windowManager.currentWindowMetrics.bounds.let { intArrayOf(it.width(), it.height()) }
        else { val p = android.graphics.Point(); @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.getRealSize(p); intArrayOf(p.x, p.y) }
    }
    override val topW: Int get() = size[0]
    override val topH: Int get() = size[1]
    /** the display this layer was made on (DsForeverScreen drops it when the activity is no more on display 0) */
    val displayId: Int = activity.display?.displayId ?: android.view.Display.DEFAULT_DISPLAY

    private val main = Handler(Looper.getMainLooper())
    private val left = Half(activity, true)
    private val right = Half(activity, false)
    private var closed = false

    override fun place(left: IntArray?, right: IntArray?) {
        if (closed) return
        this.left.place(left)
        this.right.place(right)
    }

    override fun redraw() {
        if (closed) return
        main.removeCallbacks(later)
        left.view.postInvalidateOnAnimation()
        right.view.postInvalidateOnAnimation()
    }

    private val later = Runnable { redraw() }
    override fun redrawIn(ms: Long) {
        if (closed) return
        main.removeCallbacks(later)
        main.postDelayed(later, ms.coerceAtLeast(1L))
    }

    override fun close() {
        if (closed) return
        closed = true
        main.removeCallbacks(later)
        left.end(); right.end()
    }

    /** one half's window: a plain view that hands its canvas to [TopWings.draw] with its window's top-left in top px */
    private class Half(activity: Activity, private val isLeft: Boolean) :
        android.app.Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
        private var bounds: IntArray? = null
        private var added = false
        val view: View = object : View(activity) {
            override fun onDraw(c: Canvas) {
                val b = bounds ?: return
                TopWings.draw(c, isLeft, b[0], b[1])
            }
        }

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val w = window ?: return
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            w.setFlags(flags, flags)
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0f)
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setCancelable(false)
            setContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            w.attributes = w.attributes.also { a ->
                a.gravity = Gravity.TOP or Gravity.START
                a.windowAnimations = 0
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                fit(a, bounds)
                a.title = "DSF top wings ${if (isLeft) "left" else "right"}"
            }
            w.decorView.visibility = if (bounds != null) View.VISIBLE else View.GONE
        }

        private fun fit(a: WindowManager.LayoutParams, b: IntArray?) {
            if (b == null) return
            a.x = b[0]; a.y = b[1]; a.width = (b[2] - b[0]).coerceAtLeast(1); a.height = (b[3] - b[1]).coerceAtLeast(1)
        }

        /** shown at [b] (top px l, t, r, b: ONE window update when it moved), or GONE (null: no surface) */
        fun place(b: IntArray?) {
            val was = bounds
            bounds = b
            if (b == null) {
                if (added) window?.decorView?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
                return
            }
            if (!added) {
                added = true
                // the window manager refusing it (a bad token: the activity going, the display gone) = the layer broke
                try { show() } catch (e: RuntimeException) { added = false; bounds = null; TopWings.layerBroke("show: ${e.javaClass.simpleName}"); return }
                return
            }
            val w = window ?: return
            if (was == null || !was.contentEquals(b)) w.attributes = w.attributes.also { a -> fit(a, b) }
            val d = w.decorView
            if (d.visibility != View.VISIBLE) d.visibility = View.VISIBLE
            view.invalidate()
        }

        fun end() { bounds = null; if (added) runCatching { dismiss() }; added = false }
    }

    companion object {
        /** the layer for the launcher's activity, or null when the activity is not on the game's screen (display 0) */
        fun on(activity: Activity?): WingsLayer? {
            val a = activity ?: return null
            if (a.isFinishing || a.isDestroyed) return null
            val d = a.display?.displayId ?: return null
            if (d != android.view.Display.DEFAULT_DISPLAY) return null
            return WingsLayer(a)
        }
    }
}
