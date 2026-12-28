package com.jrees.wowcompanion.fork

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import com.jrees.wowcompanion.CompanionHost
import com.jrees.wowcompanion.HostShell
import com.jrees.wowcompanion.SingleLook
import com.jrees.wowcompanion.SingleScreen
import com.jrees.wowcompanion.SingleShell
import com.jrees.wowcompanion.SingleSub
import com.jrees.wowcompanion.SplitScreen

/**
 * SINGLE SCREEN MODE'S WINDOW ON THE TOP SCREEN (SingleScreen; the user, 2026-11-25: "We need to rebuild all of our menus and features to
 * work on the top screen when single screen mode is selected"): the very CompanionHost the bottom Presentation hosts, in a Dialog on the
 * launcher's activity - an app window on display 0 over the game's surface. NOT an activity (the #383 / #384 lesson: two activities
 * fought over display 0's keys), NOT an overlay window (that needs a system permission). Never focusable, as the Presentation (the game
 * keeps the controller), but while a text field types ([BottomTyping]). Never a display mode or a frame rate of its own (that switches
 * the game's panel: StreamRate's job only).
 *
 * Its content: the dim over the game (black, [SingleLook.Look.dim]; a touch on it the host's [CompanionHost.singleDimTap]), the host's
 * content over it - the rooms in the centred 1240 x 1080 box (the host lays them, CompanionHost.boxed). What shows is the host's
 * [SingleLook] ([look]): HIDDEN = the decor GONE (no surface, no layer, every touch the game's), FULL = shown, its dim, touchable or not.
 * THE BOTTOM SCREEN COMES STRAIGHT BACK (BottomSync, 2026-11-25): a minimize or a sleep PARKS it as the bottom Presentation ([park]: the
 * decor and its small windows GONE whatever the look says, never touchable, nothing kept awake, the host away) and the return shows it
 * again with the look it had ([unpark]); an onStop without our [close] is Android's ([DsForeverScreen.lost]).
 */
internal class TopWindow(private val activity: Activity, private val screen: DsForeverScreen) :
    android.app.Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen), HostShell, BottomWindow, SingleShell {
    private var host: CompanionHost? = null
    /** between onCreate and onStop (Dialog.isShowing is false while the decor is GONE: the host must not think it is gone then) */
    private var up = false
    private var board: com.jrees.wowcompanion.stream.SignInBoard? = null
    private val main = Handler(Looper.getMainLooper())
    private lateinit var frame: FrameLayout
    private lateinit var dim: View
    private lateinit var hostSlot: FrameLayout
    private val subs = LinkedHashMap<String, SubWindow>()
    private var lookNow: SingleLook.Look? = null
    private var touchNow = true
    /** our own close ([close]); kept while away ([park]) */
    private var closing = false
    private var parkedNow = false
    /** the 1535 polish (SingleFade): the last picture of what the window showed, fading out over the game; the fades running */
    private lateinit var ghostView: com.jrees.wowcompanion.SingleFade.Ghost
    private var ghostNext: android.graphics.Picture? = null
    private var fade: android.animation.ValueAnimator? = null
    private var dimFade: android.animation.ValueAnimator? = null
    /** fading out: the decor still shows (the ghost), never a touch's */
    private var fadingOut = false
    /** the 1535 merge: the return from a park ([unpark]) shows the window whole at once (int/1534's straight back), no fade */
    private var snapIn = false
    /** the tidy pass (SingleShell.zoom): the dock box the next show grows from / the next hide shrinks into, and the zoom running */
    private var zoomBox: IntArray? = null
    private var zoomAnim: android.animation.ValueAnimator? = null
    private var zoomOpening = false
    private val zoomCut = RectF()
    private val zoomOutline = object : android.view.ViewOutlineProvider() {
        override fun getOutline(v: View, o: android.graphics.Outline) {
            val c = zoomCut
            if (c.isEmpty) o.setRect(0, 0, v.width, v.height)
            else o.setRoundRect(c.left.toInt(), c.top.toInt(), c.right.toInt(), c.bottom.toInt(),
                com.jrees.wowcompanion.SingleType.R * (screenH / 1080f) / v.scaleX.coerceAtLeast(0.05f))
        }
    }

    /** the activity's window size now (the host lays its views by the size made with: [stale] when it is no more this) */
    private fun liveSize(): IntArray =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.windowManager.currentWindowMetrics.bounds.let { intArrayOf(it.width(), it.height()) }
        else { val p = android.graphics.Point(); @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.getRealSize(p); intArrayOf(p.x, p.y) }
    /** the activity's window size this window was made at ([stale]) */
    private val made: IntArray = liveSize()
    /**
     * SPLIT SCREEN (issue 717, SplitScreen): with the split in use at the making, this window is the BOTTOM HALF of display 0 only (the
     * game's view is the top half: XServerScreen), its rooms in the centred panel of that half; null = the whole screen over the game,
     * as always (every Thor, the Duo, a phone, a near-square screen with the setting Off)
     */
    private val split: SplitScreen.Plan? = if (splitWanted()) SplitScreen.plan(made[0], made[1]) else null
    /** the host's size: the bottom half while split, else the activity's window */
    private val size: IntArray = split?.let { intArrayOf(it.w, it.bottomH) } ?: made
    /** the display this window was made on */
    private val madeOn: Int = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
    override val screenW: Int get() = size[0]
    override val screenH: Int get() = size[1]
    override val box: IntArray = split?.box ?: SingleScreen.panelBox(size[0], size[1])
    override val otherDisplay: Int? get() = screen.otherScreen()
    /** the split's bottom half: PLAY is Home's page here, not an empty half (SingleLook.forSplit) */
    override val bottomHalf: Boolean get() = split != null

    /** the review (2026-11-25): the real display (a window made while the activity was on the bottom screen said 0) */
    override val displayId: Int get() = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
    /** the activity moved to another display or another size since this window was made: DsForeverScreen makes it again (its host's
     *  box, docks and strips are laid for the size it was made at) */
    /** issue 717: the split's change (it starts with a game, ends with it or by a fall-back) makes the window again too; while split
     *  a portrait read of the landscape-locked activity is a moment of the rotation, never a rebuild ([SplitScreen.sizeStale]) */
    fun stale(): Boolean = displayId != madeOn || (split != null) != splitWanted() || SplitScreen.sizeStale(made, liveSize(), split != null)
    override fun close() { closing = true; runCatching { dismiss() } }
    override val alive: Boolean get() = up && !closing
    override val parked: Boolean get() = parkedNow
    /** up and attached (its decor may be GONE by the look: PLAY shows nothing of this window) */
    override val drawn: Boolean get() = up && window?.decorView?.isAttachedToWindow == true
    override fun snapshot(why: String) = host?.snapshot(why)

    override fun park(why: String): Boolean {
        if (!up || closing) return false
        if (parkedNow) return true
        if (typing) typer.focusable(false)
        parkedNow = true
        window?.setFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        touchSet = false                                              // the 1535 merge: the polish's cached flag says it too
        touchNow = false
        window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // round 2 (the review: "Parking toggles the decor's View visibility, so rooms reset as if left"): the host away FIRST, then the
        // decor and its small windows GONE inside BottomSync.flip (a room's visibility handler keeps its state: a park is no room exit)
        host?.park(why)
        com.jrees.wowcompanion.BottomSync.flip { showDecor(false); for (s in subs.values) s.park(true) }
        return true
    }

    override fun unpark(why: String) {
        if (!parkedNow || !up) return
        // round 2: the host back FIRST (a look it asks for meanwhile waits: still parked), then the decor inside the flip
        host?.unpark(why)
        parkedNow = false
        com.jrees.wowcompanion.BottomSync.flip {
            for (s in subs.values) s.park(false)
            // the look it had (or the plain window, before any look): its decor, its dim, its touch
            // (the 1535 merge: whole at once, no fade in - the return is no opening)
            snapIn = true
            try {
                val l = lookNow
                if (l != null) { lookNow = null; look(l) }
                else { showDecor(true); window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE); touchSet = true; touchNow = true }
            } finally { snapIn = false }
        }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // the review: the browser sign-in page open at the park takes the keys again (the park made the window not focusable, and a touch
        // on the page never gives it back: BottomPageSlot), as the bottom Presentation's return does
        if (pageSlot.up) typer.focusable(true)
    }

    /** Streaming's Battle.net keyboard over the whole screen (as the Presentation's) */
    override fun board(on: Boolean) {
        if (on && board == null) board = com.jrees.wowcompanion.stream.SignInBoard(context) { DsForeverScreen.current?.signInClose?.invoke() }.also {
            addContentView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else if (!on) { board?.let { (it.parent as? ViewGroup)?.removeView(it) }; board = null }
    }
    override fun boardPress(button: String) { board?.press(button) }

    /** browser login's page ([DsForeverScreen.browserPage]): over everything, and this window holds the focus while it shows */
    private val pageSlot = BottomPageSlot({ v -> addContentView(v, BottomPageSlot.FILL) }, { typer.typing }, { on -> typer.focusable(on) })
    override fun page(make: ((Context) -> View)?) {
        pageSlot.show(context, make)
        if (pageSlot.up) showDecor(true)                            // the page is over everything: the window shows while it is up
        else lookNow?.let { l -> lookNow = null; look(l) }
        if (parkedNow && typing) typer.focusable(false)          // parked: never focusable (the page takes the keys at the return)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val w = window
        w?.setFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        )
        // a Dialog dims what is behind it by default: the game shows through, our own dim decides
        w?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w?.setDimAmount(0f)
        w?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setCancelable(false)
        com.jrees.wowcompanion.WinTitle.apply(w, com.jrees.wowcompanion.WinTitle.SINGLE)
        frame = FrameLayout(context)
        dim = View(context).apply {
            setBackgroundColor(Color.BLACK); alpha = 0f
            setOnClickListener { host?.singleDimTap() }
        }
        hostSlot = FrameLayout(context)
        ghostView = com.jrees.wowcompanion.SingleFade.Ghost(context)
        frame.addView(dim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(hostSlot, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(ghostView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(frame)
        w?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w?.attributes = w?.attributes?.also { a ->
            a.windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            // issue 717 split screen: the bottom half only, at the activity window's px (the top half's touches stay the game's)
            split?.let { p ->
                a.gravity = android.view.Gravity.TOP or android.view.Gravity.START
                a.x = 0; a.y = p.splitY; a.width = p.w; a.height = p.bottomH
            }
        }
        if (split != null) w?.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        // display 0 has system bars: hidden, a swipe shows them for a moment (Swap screens' activity does the same)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w?.setDecorFitsSystemWindows(false)
            w?.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        up = true
        com.jrees.wowcompanion.SingleLayout.watch(layoutWatch)
        host = CompanionHost.made(context, this, savedInstanceState)
        densityLine()                                            // after the host: its onCreate starts DiagLog on a first start
    }

    /** P0's density check: both screens' dpi, once per window (DiagLog) */
    private fun densityLine() = runCatching {
        val top = context.resources.displayMetrics.densityDpi
        val other = otherDisplay?.let { id ->
            context.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(id)
                ?.let { d -> activity.createDisplayContext(d).resources.displayMetrics.densityDpi }
        }
        com.jrees.wowcompanion.DiagLog.event("app", "screens: one screen window up (${screenW} x ${screenH}, $top dpi" +
            (split?.let { "; split screen: $it" } ?: "") + "; the other screen " +
            (other?.let { "$it dpi" } ?: "none") + ")")
    }

    /** the text fields' focus rules ([BottomTyping]): while one types, this window holds display 0's focus (the IME comes there) */
    private val typer = BottomTyping(context, { window }) { on -> if (on) showDecor(true) else lookNow?.let { l -> lookNow = null; look(l) } }
    override val typing: Boolean get() = typer.typing

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // #230: timed as the bottom window's touches (MemWatch's line format: this window is ours)
        val start = android.os.SystemClock.uptimeMillis()
        try {
            // the review (2026-11-25): a touch on our never-focused window never moves Android's keys back to display 0 - while the other
            // screen has them, a touch here is the player's wish to play on this screen (DsForeverScreen.ourTouch: the game's task forward)
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) screen.ourTouch()
            if (!pageSlot.up) typer.touch(ev)
            return super.dispatchTouchEvent(ev)
        } finally {
            runCatching { com.jrees.wowcompanion.TouchLag.note(com.jrees.wowcompanion.TouchLag.BOTTOM, ev.actionMasked, ev.eventTime, start, android.os.SystemClock.uptimeMillis()) }
        }
    }

    /** a pad key that reaches THIS window (it holds the focus while a text field types) goes to the start-up pages first, as there */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        com.jrees.wowcompanion.PadDiag.bottomKey(event, typing)
        if (com.jrees.wowcompanion.StartKeys.route(event)) return true
        if (com.jrees.wowcompanion.SetupBridge.roomKey(event)) return true          // issue 766: a connected keyboard, the Chat room
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean =
        com.jrees.wowcompanion.StartKeys.motion(ev) || super.dispatchGenericMotionEvent(ev)

    override fun onStop() {
        // Android closed it by itself (never our close): a snapshot for the window made again, and the way back
        if (!closing) {
            if (com.jrees.wowcompanion.LauncherHooks.gameUp() || com.jrees.wowcompanion.BottomSync.relaunchPending(android.os.SystemClock.elapsedRealtime()))
                host?.let { com.jrees.wowcompanion.BottomSync.keep(it.snapshot("closed by Android")) }
            com.jrees.wowcompanion.DiagLog.event("app", "one screen window closed by Android")
            screen.lost(this, "closed by Android")
        }
        if (typing) typer.focusable(false)
        pageSlot.drop()
        com.jrees.wowcompanion.SingleLayout.unwatch(layoutWatch)
        host?.let { it.onStop(); it.onDestroy() }
        host = null
        up = false
        fade?.cancel(); fade = null; dimFade?.cancel(); dimFade = null
        zoomStop()
        if (::ghostView.isInitialized) ghostView.pic = null
        ghostNext = null
        main.removeCallbacksAndMessages(null)
        for (s in subs.values) s.close()
        subs.clear()
        super.onStop()
    }

    /** a [show] that failed after onCreate: its host goes with it (never a second one beside the next), its snapshot given back first
     *  (CompanionHost.abandon: the review) */
    fun abandon() {
        closing = true; up = false
        com.jrees.wowcompanion.SingleLayout.unwatch(layoutWatch)
        pageSlot.drop()
        runCatching { host?.abandon() }.onFailure { android.util.Log.w(DsForeverScreen.TAG, "the abandoned top window's host: ${it.message}", it) }
        host = null
        main.removeCallbacksAndMessages(null)
        for (s in subs.values) s.close()
        subs.clear()
    }

    // ---- HostShell
    override fun setHostContent(v: View) { hostSlot.removeAllViews(); hostSlot.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
    override fun hostGone(): Boolean = !up
    override fun recreateHost() = screen.rebuild()
    override fun hostWindow() = window
    override fun hostIntent(): Intent? = null
    override fun startHostActivity(i: Intent) = context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    override fun hostSingle(): SingleShell = this
    override fun hostRestore() = com.jrees.wowcompanion.BottomSync.take(android.os.SystemClock.elapsedRealtime(), com.jrees.wowcompanion.LauncherHooks.gameStartSec,
        android.os.SystemClock.uptimeMillis())

    // ---- SingleShell

    /** the decor's visibility IS the frame (HIDDEN = GONE: no surface); set before the window is added too (the first look comes from
     *  the host's onCreate, inside Dialog.show). THE 1535 POLISH (the user: "Right now everything kind of pops open, we need to have
     *  smooth transitions for everything"): shown = the window fades in with the panel rising (SingleFade.IN_MS, RISE), from wherever a
     *  fade-out had got to; gone = the window's last picture (the host's [ghost]) fades out with the dim over SingleFade.OUT_MS, no
     *  touch taken meanwhile, then the decor is GONE (no surface) as before.
     *  int/1534: parked, GONE whatever asks (the look, the page, a field), at once - a park is no fade (the bottom screen comes
     *  STRAIGHT back, BottomSync), a fade running dropped */
    private fun showDecor(want: Boolean) {
        val d = window?.decorView ?: return
        val zb = zoomBox
        zoomBox = null
        // a zoom on its way to what is asked goes on (a look's dim or touch changing meanwhile); the other way, or a park: cut short
        if (zoomAnim != null && want == zoomOpening && !parkedNow) return
        zoomStop()
        if (parkedNow) {
            fade?.cancel(); fade = null; dimFade?.cancel(); dimFade = null
            fadingOut = false; ghostNext = null; ghostView.pic = null
            frame.alpha = 1f; hostSlot.translationY = 0f
            lookNow?.let { dim.alpha = it.dim }
            if (d.visibility != View.GONE) d.visibility = View.GONE
            return
        }
        val on = want
        if (on && snapIn) {                                           // the return from a park: whole at once
            fade?.cancel(); fade = null; fadingOut = false; ghostView.pic = null
            frame.alpha = 1f; hostSlot.translationY = 0f
            if (d.visibility != View.VISIBLE) d.visibility = View.VISIBLE
            return
        }
        val fx = com.jrees.wowcompanion.SingleFade
        // not on screen yet (the first look comes inside Dialog.show): as it is, no fade
        if (!d.isAttachedToWindow) { d.visibility = if (on) View.VISIBLE else View.GONE; return }
        if (on && zb != null && d.visibility != View.VISIBLE) { zoomIn(d, zb); return }
        if (!on && zb != null && d.visibility == View.VISIBLE && !fadingOut) { zoomOut(d, zb); return }
        if (on) {
            ghostNext = null
            val wasOut = fadingOut
            if (fadingOut) { fade?.cancel(); fade = null; fadingOut = false; ghostView.pic = null; touchFlag(touchNow) }
            if (d.visibility != View.VISIBLE || wasOut) {
                val from = if (d.visibility != View.VISIBLE) 0f else frame.alpha
                d.visibility = View.VISIBLE
                fade?.cancel()
                frame.alpha = from
                fade = fx.run(from, 1f, (fx.IN_MS * (1f - from)).toLong().coerceAtLeast(1L), { k ->
                    frame.alpha = k; hostSlot.translationY = fx.RISE * (screenH / 1080f) * (1f - k)
                }) { fade = null; hostSlot.translationY = 0f }
            }
            return
        }
        if (d.visibility != View.VISIBLE || fadingOut) return
        fade?.cancel(); dimFade?.cancel(); dimFade = null
        ghostView.pic = ghostNext
        ghostNext = null
        fadingOut = true
        touchFlag(false)
        hostSlot.translationY = 0f
        fade = fx.run(frame.alpha, 0f, (fx.OUT_MS * frame.alpha).toLong().coerceAtLeast(1L), { k -> frame.alpha = k }) {
            fade = null; fadingOut = false
            d.visibility = View.GONE
            frame.alpha = 1f
            ghostView.pic = null
            lookNow?.let { dim.alpha = it.dim }
            touchFlag(touchNow)
        }
    }

    override fun zoom(box: IntArray?) { zoomBox = box?.takeIf { it.size == 4 && it[2] > it[0] && it[3] > it[1] } }

    private fun panelF() = floatArrayOf(box[0].toFloat(), box[1].toFloat(), box[2].toFloat(), box[3].toFloat())

    /** [v] drawn at the zoom's [g] between [dock] and the panel (SingleFade.zoomFit), cut to the gliding box */
    private fun zoomAt(v: View, dock: FloatArray, g: Float) {
        val z = com.jrees.wowcompanion.SingleFade.zoomFit(dock, panelF(), g)
        v.pivotX = 0f; v.pivotY = 0f
        v.scaleX = z[0]; v.scaleY = z[0]
        v.translationX = z[1]; v.translationY = z[2]
        zoomCut.set(z[3], z[4], z[5], z[6])
        v.invalidateOutline()
    }

    private fun zoomClear(v: View) {
        v.scaleX = 1f; v.scaleY = 1f; v.translationX = 0f; v.translationY = 0f
        v.clipToOutline = false; v.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        v.alpha = 1f
    }

    /** a zoom cut short (another look, a park, the end): every view it moved whole again */
    private fun zoomStop() {
        val a = zoomAnim ?: return
        zoomAnim = null
        a.cancel()
        zoomCut.setEmpty()
        if (::hostSlot.isInitialized) zoomClear(hostSlot)
        if (::ghostView.isInitialized) zoomClear(ghostView)
    }

    /** THE OPEN: the panel grows out of the dock (its content in from the first frames: the bottom screen's FADE), the dim easing in */
    private fun zoomIn(d: View, zb: IntArray) {
        val fx = com.jrees.wowcompanion.SingleFade
        fade?.cancel(); fade = null; fadingOut = false; ghostView.pic = null; ghostNext = null
        d.visibility = View.VISIBLE
        frame.alpha = 1f
        val dock = floatArrayOf(zb[0].toFloat(), zb[1].toFloat(), zb[2].toFloat(), zb[3].toFloat())
        hostSlot.outlineProvider = zoomOutline; hostSlot.clipToOutline = true
        hostSlot.alpha = 0f
        zoomOpening = true
        zoomAt(hostSlot, dock, 0f)
        val ms = fx.ZOOM_IN_MS
        zoomAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = com.jrees.wowcompanion.Motion.curve()
            addUpdateListener { a ->
                zoomAt(hostSlot, dock, a.animatedValue as Float)
                hostSlot.alpha = (a.animatedFraction * ms / fx.ZOOM_FADE_MS).coerceIn(0f, 1f)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (zoomAnim !== a) return
                    zoomAnim = null; zoomCut.setEmpty(); zoomClear(hostSlot)
                }
            })
            start()
        }
    }

    /** THE CLOSE: the window's last picture shrinks back onto the dock (which stands again under it), leaving over the last FADE ms */
    private fun zoomOut(d: View, zb: IntArray) {
        val fx = com.jrees.wowcompanion.SingleFade
        fade?.cancel(); fade = null; dimFade?.cancel(); dimFade = null
        ghostView.pic = ghostNext
        ghostNext = null
        fadingOut = true
        touchFlag(false)
        hostSlot.translationY = 0f
        hostSlot.alpha = 0f                                           // (the host shows the next state: the ghost is what closes)
        val dock = floatArrayOf(zb[0].toFloat(), zb[1].toFloat(), zb[2].toFloat(), zb[3].toFloat())
        ghostView.outlineProvider = zoomOutline; ghostView.clipToOutline = true
        zoomOpening = false
        zoomAt(ghostView, dock, 1f)
        val dim0 = dim.alpha
        val ms = fx.ZOOM_OUT_MS
        zoomAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = com.jrees.wowcompanion.Motion.curve()
            addUpdateListener { a ->
                val k = a.animatedValue as Float
                zoomAt(ghostView, dock, 1f - k)
                val t = a.animatedFraction * ms
                ghostView.alpha = 1f - ((t - (ms - fx.ZOOM_FADE_MS)) / fx.ZOOM_FADE_MS).coerceIn(0f, 1f)
                dim.alpha = dim0 * (1f - k)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (zoomAnim !== a) return
                    zoomAnim = null; zoomCut.setEmpty()
                    zoomClear(ghostView); zoomClear(hostSlot)
                    fadingOut = false
                    d.visibility = View.GONE
                    frame.alpha = 1f
                    ghostView.pic = null
                    lookNow?.let { dim.alpha = it.dim }
                    touchFlag(touchNow)
                }
            })
            start()
        }
    }

    /** the window's touch flag as asked ([on]), set only on a change */
    private var touchSet = true
    private fun touchFlag(on: Boolean) {
        if (on == touchSet) return
        touchSet = on
        window?.setFlags(if (on) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
    }

    /** the 1535 polish: the picture the next fade-out shows (the host records what the window showed as it closes) */
    override fun ghost(p: android.graphics.Picture?) { ghostNext = p }

    override fun look(l: SingleLook.Look) {
        if (lookNow == l) return
        lookNow = l
        // the int/1533 review: a field typing when the look turns HIDDEN (a pull let go of the room: PLAY) is not drawn any more - kept,
        // the invisible window held display 0's keys (every pad press of the fight, B too) and its touches. The keys go back to the game
        // first; the typer's hook lays this look again with nothing typing (SingleLook.canType). The browser page keeps its own focus.
        // (int/1534: before the park's early return - giving the keys back is never wrong; the park already made the window not
        // focusable, so parked this finds nothing typing, and the hook's own look() below stops at the park and keeps the look)
        if (typer.typing && !pageSlot.up && !SingleLook.canType(l)) { typer.focusable(false); return }
        if (parkedNow) return                                     // kept while away: the look is applied at the return ([unpark])
        val full = l.frame == SingleLook.Frame.FULL
        // the browser page and a typing field keep the window up whatever the look says
        showDecor(full || pageSlot.up || typer.typing)
        zoomBox = null                                            // (used by this show / hide, or by none: never a later one)
        // the dim eases to the look's (a fade-out keeps it: the window's own alpha takes it away)
        if (::dim.isInitialized && !fadingOut && dim.alpha != l.dim) {
            dimFade?.cancel()
            val from = dim.alpha
            dimFade = com.jrees.wowcompanion.SingleFade.run(from, l.dim, com.jrees.wowcompanion.SingleFade.DIM_MS, { k -> dim.alpha = k }) { dimFade = null }
        }
        val touch = l.touchable || pageSlot.up || !full
        touchNow = touch
        if (!fadingOut) touchFlag(touch)
    }

    /** int/1534: a top window that went (or whose show failed) never makes a window again - a late call of its dead host (a post that ran
     *  after the end) gets one that does nothing, else a window over the game nobody closes would hold this window and its host; and one
     *  made while parked starts parked (GONE until the return, as the others) */
    override fun sub(id: String): SingleSub {
        if (!up) return NoSub
        return subs.getOrPut(id) { SubWindow(activity, id, split?.splitY ?: 0) { screen.ourTouch() }.also { if (parkedNow) it.park(true) } }
    }
    private object NoSub : SingleSub {
        override fun put(v: View?) {}
        override fun place(l: Int, t: Int, r: Int, b: Int) {}
        override fun shown(on: Boolean) {}
        override fun touchable(on: Boolean) {}
    }

    private val hintView by lazy { HintPlate(context) }
    /** the review (2026-11-25): one plate, two kinds of words - pinned (ms 0, "Tap the game for the controller") and timed notes over it;
     *  a timed note's end shows the pinned words again (SingleScreen.Plate) */
    private val plate = SingleScreen.Plate()
    private val hintOff = Runnable { showPlate(plate.timedEnd()) }
    override fun hint(text: String?, ms: Long) {
        if (!up) return
        val now = plate.set(text, ms)
        if (ms > 0L) { main.removeCallbacks(hintOff); if (text != null) main.postDelayed(hintOff, ms) }
        showPlate(now)
    }

    private fun showPlate(text: String?) {
        if (!up) return
        val s = sub("hint")
        if (text == null) { s.shown(false); return }
        val k = screenH / 1080f
        // the single layout editor (SingleLayout's hint plate): its box and its text size in the layout the docks stand in now; hidden
        // there = no plate. The int/1533 review: a note too long for one line (Home's pad-layer notes, es / fr) takes two - the plate
        // grows down for them
        val L = com.jrees.wowcompanion.SingleLayout
        val tk = L.text(com.jrees.wowcompanion.SingleLayout.Part.HINT)
        val own = L.item(com.jrees.wowcompanion.SingleLayout.Part.HINT).box?.let { L.toScreen(it, screenW, screenH) }
        val w = own?.w ?: (HINT_W * k).toInt()
        val h = com.jrees.wowcompanion.UiKit.singleHintH(text, k, tk, w - 40f * k).toInt()
        val b = L.hintBox(screenW, screenH, h)
        if (b == null) { s.shown(false); return }
        hintView.text = text
        hintView.k = k; hintView.textK = tk
        hintView.invalidate()
        s.put(hintView)
        s.place(b.l, b.t, b.r, b.b)
        s.touchable(false)
        s.shown(true)
    }

    /** the layout editor changed the hint's place or size: the plate shown now laid again */
    private val layoutWatch: () -> Unit = { main.post { if (up) plate.now()?.let { showPlate(it) } } }

    /** the hint's plate: the kit's own (UiKit.singleHint), the words Tr'd there */
    private class HintPlate(ctx: Context) : View(ctx) {
        var text: String = ""
        var k = 1f
        var textK = 1f
        override fun onDraw(c: Canvas) { com.jrees.wowcompanion.UiKit.singleHint(c, RectF(0f, 0f, width.toFloat(), height.toFloat()), text, k, textK) }
    }

    companion object {
        /** issue 717: a window made now is the split's bottom half (the split in use, single screen mode on for a one-screen device) */
        fun splitWanted(): Boolean = SplitScreen.halves()   // the same rule the game's view narrows by (XServerScreen)

        /** the hint plate: 640 x 72 at y 216 on a 1080-line screen (below Trail's compass, y 4..80, and Hub's target bar under it); 640
         *  x 104 for a note on two lines (UiKit.singleHintH) */
        const val HINT_W = com.jrees.wowcompanion.UiKit.SINGLE_HINT_W
        const val HINT_H = com.jrees.wowcompanion.UiKit.SINGLE_HINT_H
        const val HINT_Y = 216f
    }
}
