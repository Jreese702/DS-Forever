package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.animation.AnimationUtils

/**
 * THE TOP SCREEN'S WINGS, DRAWN BY THE APP (feat/app-wings; the user, 2026-12-05: "The transition effect is still jank. Sometimes it
 * looks smoother but half the time the top slides up then the bottom ... I want the icons to literally look like they shift from the exact
 * spots and size of the bottom screen to the top. Part of this problem is the icons used for the bottom and top are still different?";
 * the pick "App draws both"). The cause was two clocks (the band's animator here, the add-on's Wings started by a message) and two arts
 * (the game's textures on top, our bitmaps below). Now ONE motion and ONE art:
 *
 * - THE ART: the band's own pieces ([CastView.drawWing]: the same drawing code, bitmaps and live state as the band) painted into a small
 *   layer over the game on display 0 ([Layer]: the fork's WingsLayer, two never-focused, never-touched windows sized to each half's
 *   way, GONE when nothing shows - no surface, no composition).
 * - THE CLOCK: one [sigma] (ms on the way up's time axis, [WingsSeam]): while the band is on its way (HomeView's slide pushes its rise
 *   every frame: [bandFrame]) sigma IS the band's ([WingsSeam.bandMs]); past it, the same clock runs on by itself ([slide]'s direction).
 *   The way down holds the band above the page until sigma comes back to the band's end ([downHoldMs]) and then brings it down on the
 *   up curve reversed (TopSlide.kAt app), so every piece crosses the seam once, at one speed.
 * - THE PLACES: the add-on's solved plan ([WingsPlan], the layout authority), the add-on's own default shape until one comes.
 * - THE HAND-OFF: [WingsHandoff] - the app draws only once the add-on said it stepped back (`aw`), and the add-on's Wings come back
 *   whenever the app's wish goes (the layer failing included).
 * - THE COST: frames drawn, draw ms and the layer's visible time for the stutter lab's 5 s line ([labTake], StutterLab "wings top").
 *
 * Main thread only (the views, HomeView's animator, the host's documents).
 */
object TopWings {
    /** the fork's layer over the game (display 0) */
    interface Layer {
        /** the top screen's size (px) */
        val topW: Int
        val topH: Int
        /** the halves' windows at these boxes (top px: l, t, r, b), null = that half GONE (no surface) */
        fun place(left: IntArray?, right: IntArray?)
        /** one redraw of both halves at the next vsync (coalesced: one pending at most) */
        fun redraw()
        /** one redraw of both halves in [ms] (coalesced with [redraw]) */
        fun redrawIn(ms: Long)
        /** the windows gone for good */
        fun close()
    }

    /** the fork: a layer over the game on display 0, or null when none can show now (single screen mode, Swap screens, no game, the
     *  launcher away) - DsForeverScreen sets it while the game screen is up */
    @JvmStatic var maker: (() -> Layer?)? = null
        set(v) { field = v; if (v == null) dropLayer("no layer maker") }
    private var layer: Layer? = null
    /** the layer could not be made (the fallback until the next maker) */
    private var layerFailed = false

    /** the band (CompanionHost's CastView): its pieces' art and state */
    var painter: CastView? = null
        set(v) { field = v; dirtyPaths = true }

    // ---------------------------------------------------------------- the hand-off (CompanionHost)

    /** Settings > Home edit's "Top bar drawn by" (HomeSettings.wingsBy) */
    var by: WingsHandoff.By = WingsHandoff.By.APP
    /** WingsHandoff.want, worked out by the host at each padmap and setting change */
    var wanted = false
        set(v) { if (field != v) { field = v; update("wanted ${if (v) "on" else "off"}") } }
    /** the add-on's word (PadMap m224 `aw`; null = an add-on without it) */
    var aw: Boolean? = null
        set(v) { if (field != v) { field = v; update("aw ${v ?: "-"}") } }
    /** the add-on's plan (null = none yet: [WingsPlan.fallback]) */
    var plan: WingsPlan.Plan? = null
        private set
    private var planFrom: WingsPlan.Plan? = null
    private var planAt = 0L

    /** the layer can show (a maker, and it did not fail) */
    fun layerOk(): Boolean = maker != null && !layerFailed
    /** the app draws the Wings now (HomeView's slide follows the app's clock then) */
    fun drawing(): Boolean = WingsHandoff.draws(wanted, aw, plan) && painter != null

    /** a new plan from the add-on (the host's "wingsplan" document); a moved spot glides there ([GLIDE_MS]) */
    fun plan(p: WingsPlan.Plan) {
        if (p.sameSpots(plan)) { plan = p; return }
        val now = clock()
        planFrom = if (shown && plan != null) effectivePlan(now) else null
        planAt = now
        plan = p
        dirtyPaths = true
        update("plan ${p.v}")
        if (shown) layer?.redraw()
    }
    const val GLIDE_MS = 250L

    // ---------------------------------------------------------------- the band (HomeView)

    private var bw = 1240.0
    private var bh = 1080.0
    private var originX = 0f
    private var originY = 0f
    private var originOk = false
    private var travel = 242.0

    /** the band's view at rest: its top-left on the bottom display ([x], [y]) and that display's size - read at an up-slide's start */
    fun bandOrigin(x: Int, y: Int, displayW: Int, displayH: Int) {
        if (displayW <= 0 || displayH <= 0) return
        if (originOk && originX == x.toFloat() && originY == y.toFloat() && bw == displayW.toDouble() && bh == displayH.toDouble()) return
        val first = !originOk
        originX = x.toFloat(); originY = y.toFloat(); bw = displayW.toDouble(); bh = displayH.toDouble(); originOk = true
        dirtyPaths = true
        // the first origin while a way up already runs: show now (no paths could be built before it)
        if (first && dir > 0 && !shown) update("origin")
    }

    private var bandW = 0
    private var bandH = 0
    /** the band's size where [bandOrigin] is read: another size = the pieces' boxes on it, so their ways and sizes, are worked out again */
    fun bandSize(w: Int, h: Int) {
        if (w == bandW && h == bandH) return
        bandW = w; bandH = h; dirtyPaths = true
    }

    /** the band's whole rise (bottom px), known before its first frame: the ways are right from the start (they were built on a stock
     *  value first, then again inside the first slide) */
    fun bandTravel(px: Float) {
        if (px > 1f && kotlin.math.abs(px - travel) > 0.5) { travel = px.toDouble(); dirtyPaths = true }
    }

    /** the pieces' ways worked out NOW, afresh at every fight's start, from the band as it stands at rest (HomeView, before the fight's look touches it) */
    fun spots() {
        if (!drawing() || ensureLayer() == null) return
        dirtyPaths = !buildPaths(clock())
    }

    // ---------------------------------------------------------------- the clock

    private var sigma = 0.0
    private var dir = 0
    private var at = 0L
    private fun clock(): Long = AnimationUtils.currentAnimationTimeMillis()
    private var totalMs = WingsSeam.handMs

    /** sigma now (ms on the way up's axis, 0 .. the motion's whole length) */
    fun sigmaAt(now: Long): Double {
        if (dir == 0) return sigma
        return (sigma + dir * (now - at)).coerceIn(0.0, totalMs)
    }
    private fun settle(now: Long) { sigma = sigmaAt(now); at = now }

    /** HomeView: a slide starts ([up] = the fight's takeover; else the way back down) at [now] (the animation clock) */
    fun slide(up: Boolean, now: Long = clock()) {
        settle(now)
        dir = if (up) 1 else -1
        update(if (up) "slide up" else "slide down")
        if (shown) layer?.redraw()
    }
    /** HomeView: the page laid at once (no motion): the Wings at their spots ([away]) or gone */
    fun snap(away: Boolean) {
        sigma = if (away) totalMs else 0.0; dir = if (away) 1 else 0; at = clock()
        update(if (away) "laid away" else "laid home")
        if (shown) layer?.redraw()
    }
    /** HomeView's slide frame: the band has risen [dy] of its [travelPx] (bottom px) at [now]; while it is under its away box the
     *  clock IS the band's */
    fun bandFrame(dy: Float, travelPx: Float, now: Long = clock()) {
        if (travelPx > 1f && kotlin.math.abs(travelPx - travel) > 0.5) { travel = travelPx.toDouble(); dirtyPaths = true }
        if (dy < travel - 0.5) { sigma = WingsSeam.bandMs(dy.coerceAtLeast(0f).toDouble(), travel); at = now }
        if (shown) layer?.redraw()
    }
    /** the way down's hold (HomeView): the band waits above the page until sigma reaches the band's end of its up-slide */
    fun downHoldMs(now: Long = clock()): Long = WingsSeam.downHoldMs(sigmaAt(now))

    // ---------------------------------------------------------------- the paths

    private val paths = HashMap<WingsPlan.Piece, WingsSeam.Path>()
    private var dirtyPaths = true
    private val srcBox = RectF()
    private val startBuf = FloatArray(4)

    private fun effectivePlan(now: Long): WingsPlan.Plan {
        val l = layer
        val p = plan ?: WingsPlan.fallback((l?.topW ?: 1920).toDouble(), (l?.topH ?: 1080).toDouble())
        val f = planFrom ?: return p
        val u = ((now - planAt).toDouble() / GLIDE_MS).coerceIn(0.0, 1.0)
        if (u >= 1.0) { planFrom = null; return p }
        val e = TopSlide.cubicD(u, TopSlide.DOWN)                          // Motion.curve (0.4, 0, 0.2, 1)
        val pieces = p.pieces.mapValues { (k, b) ->
            val a = f.pieces[k] ?: return@mapValues b
            val ax = a.cx * p.w / f.w; val ay = a.cy * p.h / f.h                  // (the old plan's px in the new one's)
            WingsPlan.Box(ax + (b.cx - ax) * e, ay + (b.cy - ay) * e, b.w, b.h)
        }
        return p.copy(pieces = pieces)
    }
    private fun gliding(now: Long): Boolean = planFrom != null && now - planAt < GLIDE_MS

    private fun buildPaths(now: Long): Boolean {
        val l = layer ?: return false
        val cv = painter ?: return false
        if (!originOk) return false
        val p = effectivePlan(now)
        val scr = WingsSeam.Screens(bw, bh, l.topW.toDouble(), l.topH.toDouble())
        paths.clear()
        val diamondK = diamondScale(p, scr, cv)
        for (pc in WingsPlan.Piece.values()) {
            if (!cv.wingSrc(pc, srcBox)) continue
            val c = p.centreOn(pc, scr.tw, scr.th) ?: continue
            startBuf[0] = originX + srcBox.left; startBuf[1] = originY + srcBox.top
            startBuf[2] = originX + srcBox.right; startBuf[3] = originY + srcBox.bottom
            val k = if (pc.trig) p.k * WingsSeam.TRIG_K else diamondK
            val w = srcBox.width() * WingsSeam.PB * k; val h = srcBox.height() * WingsSeam.PB * k
            paths[pc] = WingsSeam.Path(scr, startBuf, c[0], c[1], w, h, travel)
        }
        totalMs = WingsSeam.totalMs(paths.values)
        return paths.isNotEmpty()
    }

    /**
     * the D-pad's and the face buttons' size on the top screen (the user 2026-12-05: "The wings need the buttons and dpad to grow a tad
     * bit to match the old size after going up"): a band slot's side made the add-on's own Wings' slot side (WingsPlan.SLOT units at the
     * plan's s, its solve k), as a factor on the band's mm; the band's mm x k when the band's slot is not known or the factor is wild
     */
    private var sizeSaid = ""
    private fun diamondScale(p: WingsPlan.Plan, scr: WingsSeam.Screens, cv: CastView): Double {
        val side = cv.wingSlotSide()
        if (side <= 0f) return p.k
        val oldMm = WingsPlan.SLOT * p.s * (scr.th / p.h) * p.k * WingsSeam.PT
        val f = oldMm / (side * WingsSeam.PB)
        val k = if (f.isNaN() || f < 0.5 || f > 2.0) p.k else f
        val said = "top Wings: diamond size x%.3f (band slot %.1f px, the old slot %.2f mm, k %.2f)".format(k, side, oldMm, p.k)
        if (said != sizeSaid) { sizeSaid = said; Log.i(TAG, said) }
        return k
    }

    /** each half's window box: the union of its pieces' boxes along their whole way on the top screen (sampled), a few px more */
    private fun windowBox(left: Boolean): IntArray? {
        val l = layer ?: return null
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        val b = FloatArray(4)
        for ((pc, path) in paths) {
            if (pc.left != left) continue
            for (i in 0..WINDOW_SAMPLES) {
                if (!path.topBox(path.totalMs * i / WINDOW_SAMPLES, b)) continue
                x0 = minOf(x0, b[0]); y0 = minOf(y0, b[1]); x1 = maxOf(x1, b[2]); y1 = maxOf(y1, b[3])
            }
        }
        if (x0 > x1) return null
        val m = WINDOW_MARGIN
        return intArrayOf((x0 - m).toInt().coerceIn(0, l.topW - 1), (y0 - m).toInt().coerceIn(0, l.topH - 1),
            (x1 + m).toInt().coerceIn(1, l.topW), l.topH)
    }
    private const val WINDOW_SAMPLES = 32
    private const val WINDOW_MARGIN = 6f

    // ---------------------------------------------------------------- show / hide

    private var shown = false
    private var placedL: IntArray? = null
    private var placedR: IntArray? = null

    private fun ensureLayer(): Layer? {
        layer?.let { return it }
        if (layerFailed) return null
        val m = maker ?: return null
        val made = runCatching { m() }.getOrNull()
        if (made == null) {
            layerFailed = true
            DiagLog.event("app", "top Wings: the layer over the game could not be made (the add-on's Wings stay)")
            onLayerLost?.invoke()
            return null
        }
        layer = made; dirtyPaths = true
        return made
    }
    /** the host: the layer went or failed (its wish is worked out again: the add-on's Wings come back) */
    var onLayerLost: (() -> Unit)? = null

    /** the layer went (the launcher away, the game gone, the maker changed): a new one is made when wanted again */
    fun dropLayer(why: String) {
        val l = layer ?: return
        if (shown) labHide(clock())
        shown = false; placedL = null; placedR = null
        layer = null
        runCatching { l.close() }
        layerFailed = false
        Log.i(TAG, "top Wings: layer closed ($why)")
    }
    /** the fork: the layer's window failed (attach refused, the display gone) */
    fun layerBroke(why: String) {
        dropLayer(why)
        layerFailed = true
        DiagLog.event("app", "top Wings: the layer failed ($why): the add-on's Wings take over")
        onLayerLost?.invoke()
    }

    /** the host asks for the layer early (a wish on: made out of the fight, GONE until a slide) - false = none can be made */
    fun prepare(): Boolean = ensureLayer() != null

    private fun update(why: String) {
        val now = clock()
        val s = sigmaAt(now)
        val active = drawing() && (s > 0.0 || dir > 0)
        if (!active) {
            if (shown) {
                shown = false; placedL = null; placedR = null
                runCatching { layer?.place(null, null) }
                labHide(now)
                Log.i(TAG, "top Wings: hidden ($why)")
            }
            if (dir < 0 && s <= 0.0) dir = 0
            return
        }
        val l = ensureLayer() ?: return
        if (dirtyPaths || gliding(now)) { dirtyPaths = !buildPaths(now) }
        if (paths.isEmpty()) return
        val wl = windowBox(true); val wr = windowBox(false)
        if (!shown || !wl.contentEqualsOrNull(placedL) || !wr.contentEqualsOrNull(placedR)) {
            runCatching { l.place(wl, wr) }.onFailure { layerBroke("place: ${it.javaClass.simpleName}"); return }
            placedL = wl; placedR = wr
        }
        if (!shown) { shown = true; labShow(now); Log.i(TAG, "top Wings: shown ($why)") }
        l.redraw()
    }
    private fun IntArray?.contentEqualsOrNull(o: IntArray?): Boolean = if (this == null) o == null else (o != null && contentEquals(o))

    /** the band's state changed (CastView.invalidate): the top screen's pieces redraw at the next vsync while they show */
    fun poke() { if (shown) layer?.redraw() }

    // ---------------------------------------------------------------- the draw (the fork's two half views)

    private val box = FloatArray(4)
    private val dst = RectF()

    /** one half's frame: [left] = the D-pad's half; its window's top-left at ([wx], [wy]) top px. Schedules the next one itself */
    fun draw(c: Canvas, left: Boolean, wx: Int, wy: Int) {
        if (!shown) return
        val t0 = SystemClock.elapsedRealtimeNanos()
        val now = clock()
        if (gliding(now) || dirtyPaths) { dirtyPaths = !buildPaths(now); if (dirtyPaths) return }
        val s = sigmaAt(now)
        val cv = painter ?: return
        var next = Long.MAX_VALUE
        val wall = SystemClock.elapsedRealtime()
        for ((pc, path) in paths) {
            if (pc.left != left) continue
            if (!path.topBox(minOf(s, path.totalMs), box)) continue
            dst.set(box[0] - wx, box[1] - wy, box[2] - wx, box[3] - wy)
            next = minOf(next, runCatching { cv.drawWing(c, pc, dst, wall) }.getOrDefault(Long.MAX_VALUE))
        }
        // the slide: every frame from its first (the user's rule: nothing that moves is throttled); a glide of the plan too
        val moving = (dir > 0 && s < totalMs) || (dir < 0 && s > 0.0) || gliding(now)
        if (moving) next = 0L
        labFrame(SystemClock.elapsedRealtimeNanos() - t0)
        // the half drawn last schedules both (one pending redraw at most: Layer.redraw coalesces); the left alone with no right half
        if (!left || placedR == null) {
            if (next <= 16L) layer?.redraw() else if (next != Long.MAX_VALUE) layer?.redrawIn(next)
            if (dir < 0 && s <= 0.0) update("landed down")
        }
    }

    // ---------------------------------------------------------------- the stutter lab (StutterLab "wings top ...")

    private val lab = Any()
    private var labFrames = 0
    private var labNs = 0L
    private var labMaxNs = 0L
    private var labUpMs = 0L
    private var labShows = 0
    private var labUpSince = -1L
    private fun labFrame(ns: Long) = synchronized(lab) { labFrames++; labNs += ns; if (ns > labMaxNs) labMaxNs = ns }
    private fun labShow(now: Long) {
        synchronized(lab) { labShows++; labUpSince = now }
    }
    private fun labHide(now: Long) {
        synchronized(lab) { if (labUpSince >= 0L) labUpMs += now - labUpSince; labUpSince = -1L }
    }
    /** the lab's 5 s sample (its own thread): the counters since the last one, then zeroed; null = the layer never showed meanwhile.
     *  The clock is the animation clock's (uptime) */
    fun labTake(now: Long = SystemClock.uptimeMillis()): WingsLab.Lab? = synchronized(lab) {
        val up = labUpMs + if (labUpSince >= 0L) now - labUpSince else 0L
        if (labFrames == 0 && up <= 0L && labShows == 0) return null
        val r = WingsLab.Lab(labFrames, labNs, labMaxNs, up, labShows)
        labFrames = 0; labNs = 0L; labMaxNs = 0L; labUpMs = 0L; labShows = 0
        if (labUpSince >= 0L) labUpSince = now
        r
    }

    private const val TAG = "WCLOG"
    private object Log { fun i(t: String, m: String) { runCatching { android.util.Log.i(t, m) } } }
}
