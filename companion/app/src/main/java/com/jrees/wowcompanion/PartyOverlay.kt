package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.jrees.wowcompanion.SinglePlayLayout.Box
import org.json.JSONObject

/**
 * THE APP'S PARTY OVERLAY IN SINGLE SCREEN MODE (the user's picks, 2026-12-07: "The overlay draws them" and "Show where uncovered").
 * With Party mode on, the add-on's own party rows stand under the HUD, split round the swirl (Hub hub85), and the game draws their
 * names, levels and HP / mana bars. Over each row the app lays one small see-through window (SingleShell.sub "pf1".."pf4") that adds
 * only the selection and controller layer: the gold ring round the pick, the LB button's glyph in the row's glyph slot, the white
 * chevron by your target, and the touch (a tap = the row's pick cell, a hold = its menu: Home's own party handlers). Nothing is ever
 * drawn over the two bars (clipped out), so the game's own bars show through. Home's party dock (the left list) gives way meanwhile.
 *
 * WHERE: the Hub's "pfgeo" document (hub96) - LAYOUT ONLY: each shown row's unit, its frame's and its two bars' rects in 1080-line px
 * from the top-left, the screen's size, and which row's unit is your target. No health or power value ever comes this way, and nothing
 * is read off the screen. The Hub stops drawing its own ring, glyph and chevron while this overlay is on.
 *
 * A POD (Quests, the Map, Bags): Party mode only pauses under it (PadMap m225; the app taps no `off`), and the rows the pod covers - its
 * frame and card, and the DS menu's ring of rooms in the band under it (the swirl hub alone under Bags, whose pod reaches the band) -
 * fade out with the pod's own timing; the rest stay drawn and take touch.
 */
object PartyOverlay {
    /** one row on the screen: its unit (party1..4), the add-on frame's rect, its HP bar's and its power bar's */
    data class Row(val unit: String, val f: Box, val hp: Box, val mp: Box) {
        /** party1..4 -> 1..4 (the pick cell's index, PartyTaps.choose) */
        val index: Int? get() = unit.removePrefix("party").toIntOrNull()?.takeIf { unit.startsWith("party") && it in 1..4 }
        /** the two bars together */
        val bars: Box get() = hp.union(mp)
    }

    /** the add-on's word: [on] = the overlay is wanted (single screen mode, Party mode on, the rows under the HUD) */
    data class Geo(val on: Boolean, val w: Int, val h: Int, val rows: List<Row>, val tg: String?)

    /** the pod holders that only pause Party mode in single screen mode (PadMap m225's PM.POD_HOLDERS) */
    val POD_HOLDERS = setOf("pad:quests", "pad:map", "map", "bags")

    /** the ring round the bars (the Hub's: 3 px outside the rim), its stroke; the window's margin round what it draws */
    const val RING_OUT = 5f
    const val RING_W = 2.5f
    const val MARGIN = 6
    /** the chevron right of the HP bar (the Hub's: 12 x 14, 7 texels + 5 px from the bar's end), and its room */
    const val CHEV_DX = 10f
    const val CHEV_W = 12f
    const val CHEV_H = 14f
    const val CHEV_ROOM = 30
    /** the glyph slot (the Hub's PF.SLOT, 36 px at the row's left) and the glyph's size in it */
    const val SLOT = 36f
    const val GLYPH = 32f
    /** the gold (the Hub's PF.GOLD), a paused Party mode's alpha */
    const val GOLD = 0xFFFFD100.toInt()
    const val PAUSED_A = 0.5f

    private fun JSONObject.box(k: String): Box? {
        val o = optJSONObject(k) ?: return null
        if (!o.has("x") || !o.has("y") || !o.has("w") || !o.has("h")) return null
        val x = o.optInt("x"); val y = o.optInt("y"); val w = o.optInt("w"); val h = o.optInt("h")
        if (w <= 0 || h <= 0) return null
        return Box(x, y, x + w, y + h)
    }

    /** the "pfgeo" document -> its word; null = not one */
    fun parse(msg: JSONObject): Geo? = runCatching {
        if (msg.optString("type") != "pfgeo") return null
        val on = msg.optInt("on", 0) == 1
        val rows = ArrayList<Row>()
        val a = msg.optJSONArray("r")
        if (on && a != null) for (i in 0 until minOf(a.length(), 4)) {
            val o = a.optJSONObject(i) ?: continue
            val u = o.optString("u", "")
            if (!u.matches(Regex("party[1-4]"))) continue
            val f = o.box("f") ?: continue
            val hp = o.box("hp") ?: continue
            val mp = o.box("mp") ?: continue
            rows.add(Row(u, f, hp, mp))
        }
        Geo(on && rows.isNotEmpty(), msg.optInt("W", 1920).coerceAtLeast(1), msg.optInt("H", 1080).coerceAtLeast(1), rows,
            msg.optString("tg", "").ifEmpty { null })
    }.getOrNull()

    /** the overlay stands: the add-on wants it, and Party mode is on (paused under a pod or not) */
    fun active(g: Geo?, party: PartyModel.Party?): Boolean = g != null && g.on && g.rows.isNotEmpty() && party?.on == true

    /** the rows on a [sw] x [sh] screen (the add-on's 1080-line px scaled by height) */
    fun onScreen(g: Geo, sw: Int, sh: Int): List<Row> {
        val k = sh.toFloat() / g.h
        val dx = (sw - g.w * k) / 2f
        fun s(b: Box) = Box(Math.round(b.l * k + dx), Math.round(b.t * k), Math.round(b.r * k + dx), Math.round(b.b * k))
        return g.rows.map { Row(it.unit, s(it.f), s(it.hp), s(it.mp)) }
    }

    /** a row's window on the screen: the frame, the ring outside the bars, the chevron right of the HP bar, a margin */
    fun window(r: Row): Box {
        val ring = r.bars
        val right = maxOf(r.f.r, r.hp.r + CHEV_ROOM)
        return Box(minOf(r.f.l, ring.l - RING_OUT.toInt()) - MARGIN, minOf(r.f.t, ring.t - RING_OUT.toInt()) - MARGIN,
            right + MARGIN, maxOf(r.f.b, ring.b + RING_OUT.toInt()) + MARGIN)
    }

    /** what a row shows: the glyph slot to the ring's right edge, the name over the bars to the ring's foot */
    fun body(r: Row): Box = Box(r.f.l, r.f.t, r.bars.r + RING_OUT.toInt(), maxOf(r.f.b, r.bars.b + RING_OUT.toInt()))

    /** the swirl hub's box under a pod that reaches the band (the DS menu's hub, SingleMenu.HUB_*), on the 1920 x 1080 base */
    val HUB = Box((SingleMenu.HUB_X - SingleMenu.HUB_D / 2f).toInt(), (SingleMenu.HUB_Y - SingleMenu.HUB_D / 2f).toInt(),
        (SingleMenu.HUB_X + SingleMenu.HUB_D / 2f).toInt(), (SingleMenu.HUB_Y + SingleMenu.HUB_D / 2f).toInt())

    /** what pod [pod] puts over the game on a [w] x [h] screen: its frame and card, and the band's ring of rooms (only the hub under a
     *  pod that reaches the band: SinglePod.overBand) */
    fun podCover(pod: Room, w: Int, h: Int): List<Box> =
        SinglePod.surface(pod, w, h) + SinglePod.px(if (SinglePod.overBand(pod)) HUB else SinglePod.BAND, w, h)

    /** row [r] is under pod [pod] (null = no pod: never) */
    fun covered(r: Row, pod: Room?, w: Int, h: Int): Boolean = pod != null && podCover(pod, w, h).any { it.hits(body(r)) }

    /** the picked row's unit (the party document's box, while Party mode is on) */
    fun pickUnit(p: PartyModel.Party?): String? {
        if (p == null || !p.on) return null
        val b = p.box ?: return null
        return p.m.getOrNull(b - 1)?.u
    }

    /** THE app's last word from the add-on (main thread) */
    object Live {
        @Volatile var geo: Geo? = null; private set
        fun onDoc(msg: JSONObject) { parse(msg)?.let { geo = it } }
        fun clear() { geo = null }
    }
}

/** one row's see-through window content: the ring, the LB glyph, the chevron, the touch; the bars clipped out (never drawn over) */
class PartyOverlayRow(context: Context) : View(context) {
    /** the row in this view's coordinates (its window's left / top taken off) */
    var row: PartyOverlay.Row? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    var pick = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var target = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Party mode routes the pad now (not paused under a pod): the ring at full strength */
    var live = true
        set(v) { if (field != v) { field = v; invalidate() } }
    /** the LB glyph's name (LbPartyView.glyphOf), null = none */
    var glyph: String? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    var onTap: (() -> Unit)? = null
    var onLong: (() -> Unit)? = null

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = PartyOverlay.RING_W; color = PartyOverlay.GOLD }
    private val chev = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFFFFFFFF.toInt() }
    private val chevEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = 0xCC000000.toInt() }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val r = row ?: return
        val k = 1f
        c.save()
        // the game's own bars show through: nothing of ours is ever drawn over them
        c.clipOutRect(r.hp.l.toFloat(), r.hp.t.toFloat(), r.hp.r.toFloat(), r.hp.b.toFloat())
        c.clipOutRect(r.mp.l.toFloat(), r.mp.t.toFloat(), r.mp.r.toFloat(), r.mp.b.toFloat())
        val bars = r.bars
        if (pick) {
            val o = PartyOverlay.RING_OUT * k
            ring.alpha = (255 * 0.95f * (if (live) 1f else PartyOverlay.PAUSED_A)).toInt()
            c.drawRoundRect(RectF(bars.l - o, bars.t - o, bars.r + o, bars.b + o), 3f, 3f, ring)
        }
        glyph?.let { g ->
            val cx = r.f.l + PartyOverlay.SLOT / 2f
            val cy = (bars.t + bars.b) / 2f
            UiKit.pad(c, g, cx, cy, PartyOverlay.GLYPH * k, if (live) 255 else (255 * PartyOverlay.PAUSED_A).toInt())
        }
        if (target) {
            val x0 = r.hp.r + PartyOverlay.CHEV_DX
            val cy = (r.hp.t + r.hp.b) / 2f
            path.reset()
            path.moveTo(x0, cy); path.lineTo(x0 + PartyOverlay.CHEV_W, cy - PartyOverlay.CHEV_H / 2f)
            path.lineTo(x0 + PartyOverlay.CHEV_W, cy + PartyOverlay.CHEV_H / 2f); path.close()
            c.drawPath(path, chev); c.drawPath(path, chevEdge)
        }
        c.restore()
    }

    private var downAt = 0L
    private var longDone = false
    private val longRun = Runnable { longDone = true; onLong?.invoke() }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downAt = e.eventTime; longDone = false
                postDelayed(longRun, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longRun)
                if (!longDone) onTap?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> removeCallbacks(longRun)
        }
        return true
    }
}

/**
 * The overlay's windows (one per row, "pf1".."pf4"): placed only when a row moves, shown while the play docks are up and the overlay
 * stands, each faded out (and then gone, no touch) while a pod covers it, with the pod's own timing (SinglePod.fadeMs).
 */
class SinglePartyFrames(context: Context, private val shell: SingleShell) {
    val views = Array(4) { PartyOverlayRow(context) }
    private val placed = arrayOfNulls<Box>(4)
    private val on = BooleanArray(4)
    /** each row's covered state as laid (null = not shown) */
    private val coveredNow = arrayOfNulls<Boolean>(4)
    /** the rows on the screen as laid now (the tests) */
    var rows: List<PartyOverlay.Row> = emptyList(); private set
    /** the overlay stands now (Home's party dock gives way) */
    var up = false; private set
    var onTap: (Int) -> Unit = {}
    var onLong: (Int) -> Unit = {}

    private fun sub(i: Int): SingleSub = shell.sub("pf${i + 1}").also { it.put(views[i]) }

    /**
     * lay the overlay: [docksUp] = the play docks stand (PLAY, or a pod room over them); [pod] = the pod room up (null = none);
     * [fadeMs] = the pod's open / close timing for a row it covers or uncovers
     */
    fun sync(docksUp: Boolean, geo: PartyOverlay.Geo?, party: PartyModel.Party?, pod: Room?, fadeMs: Long) {
        val want = docksUp && PartyOverlay.active(geo, party)
        up = want
        if (!want || geo == null) { hideAll(); return }
        rows = PartyOverlay.onScreen(geo, shell.screenW, shell.screenH)
        val pick = PartyOverlay.pickUnit(party)
        for (i in 0 until 4) {
            val r = rows.getOrNull(i)
            if (r == null) { gone(i); continue }
            val w = PartyOverlay.window(r)
            val v = views[i]
            val s = sub(i)
            if (placed[i] != w) { placed[i] = w; s.place(w.l, w.t, w.r, w.b) }
            v.row = PartyOverlay.Row(r.unit, shift(r.f, w), shift(r.hp, w), shift(r.mp, w))
            v.pick = pick == r.unit
            v.target = geo.tg == r.unit
            v.live = party?.onLive == true
            v.glyph = LbMap.keyOf(r.unit)?.takeIf { LbMap.slot(it).glyph }?.let { LbPartyView.glyphOf(it) }
            val idx = r.index
            v.onTap = { idx?.let { onTap(it) } }
            v.onLong = { idx?.let { onLong(it) } }
            val cov = PartyOverlay.covered(r, pod, shell.screenW, shell.screenH)
            val was = coveredNow[i]
            coveredNow[i] = cov
            if (!on[i]) {
                if (cov) continue                                         // (covered from the start: never shown)
                on[i] = true; s.shown(true); s.touchable(true)
                v.animate().cancel(); v.alpha = if (was == null) 1f else 0f
                if (v.alpha < 1f) v.animate().alpha(1f).setDuration(fadeMs).start()
                continue
            }
            if (was == cov) continue
            v.animate().cancel()
            if (cov) {
                s.touchable(false)
                v.animate().alpha(0f).setDuration(fadeMs).withEndAction { if (coveredNow[i] == true && on[i]) { on[i] = false; s.shown(false) } }.start()
            } else {
                s.touchable(true)
                v.animate().alpha(1f).setDuration(fadeMs).start()
            }
        }
    }

    private fun shift(b: Box, w: Box) = Box(b.l - w.l, b.t - w.t, b.r - w.l, b.b - w.t)

    private fun gone(i: Int) {
        views[i].animate().cancel()
        if (on[i]) { on[i] = false; shell.sub("pf${i + 1}").shown(false) }
        coveredNow[i] = null
    }

    fun hideAll() {
        up = false
        for (i in 0 until 4) gone(i)
    }

    /** the party / LB words changed: the rows drawn again (their state is re-read at the next sync) */
    fun redraw() { for (v in views) v.invalidate() }

    /** row [i] (0-based) shows and takes touch now (the tests) */
    fun shown(i: Int): Boolean = on[i] && coveredNow[i] == false
}
