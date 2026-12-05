package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/**
 * THE TAP-TO-CAST BAR ON HOME (GitHub #43; the logic is [CastStripModel]): Home's module well, in it the bar's slots, each the spell's
 * icon inside the controller buttons' ring in its square form (the kit's `ring_square`, the HUD ring edge every Home module wears,
 * [UiKit.ringBox]; the drawn ring without the picture). Under the chat (LEFT) or under the minimap (RIGHT): A SCROLL BAR (cb5, the user
 * 2026-11-13: "I dont want them shown as pages, I want it to be a literal scroll bar that can stop in any position"; the picks: 4 in
 * view, "4 with an arrow on the sides indicating if there are abilities that way"): all 8 slots (cb6) on one strip at BOTH's size, 4 in view
 * spread evenly, clipped to the well; the strip follows the finger and stops wherever it is let go (a light fling with friction, no
 * snapping); a small gold arrow at an edge (fading with the scroll) where slots are hidden that way. Under both (BOTH, cb6, the user:
 * "8 total, 4 per side"; cb8, the user: "I want it to be one full bar"): ONE well across the whole width under both columns, all 8
 * slots spread evenly across it, no scroll. RIGHT rests at the strip's END (cb8: slots 5-8 in view, the left arrow showing), LEFT at
 * its start. [side]. No page text (labels + icons only: nothing written at all). A finger on a slot is ONE tap through [onTap] (the
 * host's TapBridge on the add-on's "castbar" row; the slot index 0..7 under the finger at the scroll it is at). A finger that moves more
 * than [CastStripModel.TAP_SLOP_PX] never casts; a finger that catches a fling stops it and casts nothing. The scroll is kept for the
 * app's run ([CastStripModel.Live.pos]). A slot waiting for a fight's end is drawn dimmed and takes no tap; the cooldown is the game's
 * dark sweep from the add-on's `castcd` on every slot drawn.
 * cb9 ANY KIND (the user, 2026-11-13: "in the controller menu we need a Tab for the cast bar if its enabled, where people can assign
 * anything from the 5 tabs"): an item draws its icon and, for a consumable (or a stack), its count in the corner (none left = dimmed),
 * its cooldown from the add-on's `itemcd` ([ItemCd]: the same dark sweep; held / unknown = dimmed); a mount its icon; a command its
 * icon (Home Bar the bar's own swirl, as the Controller room draws it).
 */
class CastStripView(context: Context, private val onTap: (Int) -> Unit) : View(context) {

    private var bar: CastStripModel.Bar? = null
    private var cds: Map<Int, PadMapModel.FaceCd> = emptyMap()
    private var cdAt = 0L
    private var downAt = -1
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    /** the finger caught a running fling: its release casts nothing */
    private var caught = false
    private var dragX = 0f
    private var dragFrom = 0f
    private val sampleT = ArrayList<Long>()
    private val sampleX = ArrayList<Float>()
    private var pressedSlot = -1
    private var pressedUntil = 0L
    private var flingFrom = 0f
    private var flingV = 0f
    private var flingAt = -1L

    init {
        context.atHostEnd(ItemCd.onChange(weakly(this) { v -> v.postInvalidate() }))   // cb9: an item slot's cooldown (weakly: [weakly])
        context.atHostEnd(CastStripModel.States.onChange(weakly(this) { v -> v.postInvalidate() }))   // cb18: the slots' states
        context.atHostEnd(RadialMeta.onChange(weakly(this) { v -> v.postInvalidate() }))             // q9: a radial's pick
        context.atHostEnd(NoMana.onChange(weakly(this) { v -> v.postInvalidate() }))
        context.atHostEnd(CastSettings.onChange(weakly(this) { v -> v.postInvalidate() }))     // Cooldown numbers (12-05) on / off
    }

    /** cb18: the taps' and the game's words' clock (the press pulse, the refused flash, the casting ring) */
    private val feedback = CastStripModel.Feedback()

    /** cb18: a `castev` document (the add-on's word on a cast of a slot's thing) */
    fun onCastEv(ev: CastStripModel.CastEv) { feedback.note(ev, SystemClock.elapsedRealtime()); invalidate() }

    /** the place Home laid the bar in (its slots in view and spread) */
    var side: CastStripModel.Side = CastStripModel.Side.LEFT
        set(v) { if (splitHalf == 0) CastStripModel.Live.laid(v); if (field != v) { field = v; flingAt = -1L; invalidate() } }

    /**
     * MOVABLE HOME P2, SPLIT (SPEC section 8: "two 4-slot bars, one under each column, with all 8 slots in view and no scrolling"): 0 = the
     * one bar; 1 = the first half (slots 1-4, laid as LEFT at its start), 2 = the second (slots 5-8, laid as RIGHT at its end). The halves
     * never scroll, show no edge arrows and never touch the one bar's kept scroll ([CastStripModel.Live]); a tap is the slot's same cell
     */
    var splitHalf = 0
        set(v) { if (field != v) { field = v; flingAt = -1L; invalidate() } }
    /** the vision (SingleVision, proposed): lent to single screen mode's corner - the one glass ground and ROUND slots (the corner
     *  button's own ring), never the bottom screen's opaque well and square frames */
    var glass = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** the vision's corner cluster (proposed, mockups only): a split half ([splitHalf] 1 / 2) laid as a 2 x 2 grid
     *  ([CastStripModel.gridBox]) instead of a row - the same slots, cells, layers, cooldowns, shades and cast outline */
    var grid = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val gridOn: Boolean get() = grid && splitHalf != 0
    /** round 2 (proposed): the glass cluster's slots SQUARE (the bar's own square ring, bigger) instead of round */
    var roundSlots = true
        set(v) { if (field != v) { field = v; invalidate() } }
    /** ROUND 2 (the user on 1552: "make it swapable to get to the other 4"; his pick: "Touch only: tap the page tab or swipe the
     *  cluster"): the page tab's height on top of the cluster (0 = none); a tap on it or a sideways swipe on the cluster asks [onPage]
     *  for the other page (no pad button is taken) */
    var pageTab = 0f
        set(v) { if (field != v) { field = v; invalidate() } }
    var onPage: ((Int) -> Unit)? = null
    private var tabDown = false
    private val round: Boolean get() = glass && roundSlots
    private val roundClip = Path()

    /** cb5: the strip's scroll now (px, 0 = slot 1 leftmost), kept for the app's run as slots' shares in [CastStripModel.Live.pos] */
    var scroll: Float
        get() = when (splitHalf) {
            1 -> 0f
            2 -> CastStripModel.fromPos(side, width.toFloat(), CastStripModel.rest(CastStripModel.Side.RIGHT))
            else -> CastStripModel.fromPos(side, width.toFloat(), CastStripModel.Live.posFor(side))
        }
        set(v) {
            if (splitHalf != 0) return                                                  // P2: a split half never scrolls
            if (!CastStripModel.scrolls(side) || width <= 0) return                 // cb8: BOTH never scrolls (nor a bar not laid yet)
            val p = CastStripModel.toPos(side, width.toFloat(), v)
            if (CastStripModel.Live.side != side || p != CastStripModel.Live.pos) { CastStripModel.Live.keep(side, p); invalidate() }
        }

    /** THE BAR IN A FIGHT (Settings > Tap-to-cast bar > In combat): cb7, Hide SLIDES the bar down behind Home's bottom bar while Home
     *  shows a fight (Home moves its box: [CastStripModel.hiddenBox]); it takes no touch while hidden or on its way
     *  ([CastStripModel.FightGate]). Home calls [fight] on every tick, apply and settings change, and sets [sliding] for its motion. */
    private val fightGate = CastStripModel.FightGate()

    /** Home's fight now ([fighting] = HomeView.fightShown()) with the choice [mode]; true = hidden changed (Home lays the page again) */
    fun fight(mode: CastStripModel.Combat, fighting: Boolean, partyKeep: Boolean = false, hidden: Boolean? = null): Boolean {
        val fn = fighting && CastStripModel.showOf(mode)                  // cb14: Show in combat on and Home shows a fight
        if (fn != fightNow) { fightNow = fn; invalidate() }
        if (partyKeep != partyNow) { partyNow = partyKeep; invalidate() }
        // cb15: Party mode on with Bar in Party mode on: the bar stays in fights (party heals reachable) whatever Show in combat says.
        // EDIT TABS (2026-11-24): Home says whether the bar lies slid away ([hidden]: the tab it lays has its bar Off) - the gate follows it
        val changed = if (hidden != null) fightGate.noteHidden(hidden)
            else fightGate.note(if (partyKeep) CastStripModel.Combat.STAY else mode, fighting)
        if (!changed) return false
        if (fightGate.hidden) dropTouch()
        invalidate()
        return true
    }

    /** the bar's box is on its way (Home's motion): no touch */
    var sliding: Boolean
        get() = fightGate.sliding
        set(v) { if (fightGate.sliding != v) { fightGate.sliding = v; if (v) dropTouch(); invalidate() } }

    /** feat/radial-castbar: dropped out of a radial's way (HomeView.barAwaySync): no touch reaches the slots, the cooldowns run on */
    var away = false
        set(v) { if (field != v) { field = v; if (v) dropTouch() } }

    private fun dropTouch() {
        if (downAt >= 0 || moved) parent?.requestDisallowInterceptTouchEvent(false)
        downAt = -1; moved = false; caught = false; pressedUntil = 0L; flingAt = -1L
    }

    /** cb14: Home shows a fight with Show in combat on: a set fight slot shows and casts in its slot's place
     *  ([CastStripModel.shownSlot] / [CastStripModel.tapCell] with fight = true) */
    var fightNow = false
        private set
    /** cb15: Party mode is on with Bar in Party mode on: a set party slot shows and casts in its slot's place (on Party mode's pick) */
    var partyNow = false
        private set

    /** hidden by the fight (Hide in combat): no touch reaches the slots */
    val fightHidden: Boolean get() = fightGate.hidden

    /** a touch reaches the slots now (not hidden, not sliding; feat/radial-castbar: not dropped for a radial, not on its way back up) */
    val takesTouch: Boolean get() = fightGate.takesTouch() && !away && translationY <= 0.5f

    /** a fling is running */
    val flinging: Boolean get() = flingAt >= 0L

    fun update(b: CastStripModel.Bar) { bar = b; invalidate() }

    /** a `castcd` document: the whole state (a slot not in it has none) */
    fun onCd(m: Map<Int, PadMapModel.FaceCd>) { cds = m; cdAt = SystemClock.elapsedRealtime(); invalidate() }

    /** slot [i]'s box (0..7) in this view's px at the scroll now */
    fun slotRect(i: Int): RectF {
        val b = if (gridOn) CastStripModel.gridBox(splitHalf, i, width.toFloat(), height.toFloat() - pageTab).let { g ->
                CastStripModel.Box(g.l, g.t + pageTab, g.r, g.b + pageTab) }
            else CastStripModel.slotBox(side, i, width.toFloat(), height.toFloat(), scroll)
        return RectF(b.l, b.t, b.r, b.b)
    }

    private val pIcon = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pWell = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pSweep = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pArrow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pFade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrowPath = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (fightGate.gone) return                                // cb7: slid away below the page in a fight: nothing drawn (no fade)
        drawBar(c, w, h)
    }

    private fun drawBar(c: Canvas, w: Float, h: Float) {
        val now = SystemClock.elapsedRealtime()
        stepFling(SystemClock.uptimeMillis())
        val o = scroll
        var sweeping = false
        // cb8: ONE well, every side (LEFT / RIGHT the strip scrolling inside it; BOTH all 8 across the whole width, no split)
        val top = if (gridOn) pageTab else 0f
        if (top > 0f) SingleRound2.pageTab(c, RectF(0f, 0f, w, top - 8f), splitHalf)
        if (glass) UiKit.glass(c, RectF(0f, top, w, h)) else UiKit.module(c, RectF(0f, 0f, w, h))
        val (wl, wr) = CastStripModel.window(w)
        c.save()
        if (!gridOn) c.clipRect(wl, 0f, wr, h)                                          // the strip scrolls inside the well (a cluster: no strip)
        if (drawSlots(c, o, now)) sweeping = true
        c.restore()
        val (al, ar) = if (splitHalf != 0) 0f to 0f else CastStripModel.arrows(side, w, o)
        if (al > 0f) edge(c, true, al, w, h)
        if (ar > 0f) edge(c, false, ar, w, h)
        if (sweeping || now < pressedUntil || flinging) postInvalidateDelayed(FRAME_MS)
    }

    /** the slots in view at scroll [o]; true = a cooldown sweep runs on one of them */
    private fun drawSlots(c: Canvas, o: Float, now: Long): Boolean {
        val b = bar
        var sweeping = false
        for (i in if (gridOn) CastStripModel.gridSlots(splitHalf) else CastStripModel.inView(side, width.toFloat(), height.toFloat(), o)) {
            val r = slotRect(i)
            // cb14: a fight's override in its place; cb15: Party mode's first; q9: a spell radial's command wears its picked spell
            val s = CastStripModel.radialFaced(CastStripModel.shownSlot(b, i, fightNow, partyNow))
            val live = CastStripModel.tapCell(b, i, fightNow, partyNow) != null
            val itemId = s?.takeIf { it.kind == CastStripModel.Kind.ITEM }?.id
            val spent = itemId != null && (s?.count == 0 || ItemCd.dim(itemId))       // cb9: none left, or held till the fight ends
            val alpha = when { s?.filled != true -> 110; live && !spent -> 255; else -> DIM }
            val down = i == pressedSlot && now < pressedUntil
            slotShade = null
            UiKit.pressed(c, r, down) {
                pWell.color = Theme.ink; pWell.alpha = 230
                val clipAt = if (round) c.save() else -1
                if (round) {
                    roundClip.reset(); roundClip.addCircle(r.centerX(), r.centerY(), roundR(r), Path.Direction.CW)
                    c.clipPath(roundClip)
                    round(c, r.centerX(), r.centerY(), minOf(r.width(), r.height()) / 2f, pWell)
                } else c.drawRoundRect(r, 4f, 4f, pWell)
                // the spell's icon from icons.pak ([Icons], as the Spellbook draws it); the kit's fid_ art only for what the pack lacks
                val icon = if (s?.kind == CastStripModel.Kind.COMMAND && PadMapModel.kitArt(s.key) != null) UiKit.tex(PadMapModel.kitArt(s.key)!!)
                    else (s?.icon ?: MACRO_QMARK.takeIf { s?.kind == CastStripModel.Kind.MACRO })?.let { Icons.get(it) ?: UiKit.icon(it) }   // cb13: a macro without a picture: the game's question mark
                val inset = r.width() * 0.07f
                iconBox.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
                // the vision's round slot: the icon MASKED to the circle - drawn large enough that its own square border (the game icon's
                // ~8 % dark frame) lies wholly outside the circle, so no straight edge shows inside the ring
                if (round) { val h = roundR(r) / (2f * ICON_INNER); iconBox.set(r.centerX() - h, r.centerY() - h, r.centerX() + h, r.centerY() + h) }
                if (icon != null) {
                    pIcon.alpha = alpha
                    // cb18 THE STATES (the 1545 hunter: "there's no like low mana indicator"): the Home hold badge's one shade by the
                    // add-on's hudS.fs (the bar's spells ride it): grey not usable, red out of range, the game's blue not enough power
                    val shade = CastStripModel.shadeOf(s, NoMana.has(s?.stateId))
                    slotShade = shade
                    pIcon.colorFilter = when (shade) {
                        HoldCast.Shade.UNUSABLE -> HoldArt.cfUnusable
                        HoldCast.Shade.RANGE -> HoldArt.cfRange
                        HoldCast.Shade.MANA -> HoldArt.cfMana
                        HoldCast.Shade.NONE -> null
                    }
                    c.drawBitmap(icon, null, iconBox, pIcon)
                    pIcon.colorFilter = null
                    pIcon.alpha = 255
                }
                if (itemId != null) {                                   // cb9: an item's cooldown is the itemcd document's
                    val len = ItemCd.len(itemId); val l = ItemCd.left(itemId)
                    if (len > 0.0 && l > 0.0) {
                        sweep(c, iconBox, (l / len).toFloat().coerceIn(0f, 1f), cdWords(l, len, slotShade), alpha)
                        sweeping = true
                    }
                }
                // cb17 (issues 602 / 630): castcd for every kind that casts a spell - a spell (a pet's too), a macro, a mount
                cds[i]?.takeIf { s?.filled == true && s.kind != CastStripModel.Kind.ITEM }?.let { cd ->
                    val left = CastStripModel.sweepLeft(cd, cdAt, now)
                    if (left > 0f) {
                        // cb18 (the 1545 hunter: Rapid Fire "did not show the cooldown"; the old one was a faint pie inside the square):
                        // the main bar's sweep (its darkness, the whole square) and, for a cooldown of its own, its seconds - since
                        // 12-05 only with Cooldown numbers on (the user: "My preference is that it hides but others may want it")
                        sweep(c, iconBox, left, if (cd.gcd) null else cdWords(left * cd.dur, cd.dur, slotShade), alpha)
                        sweeping = true
                    }
                }
                if (clipAt >= 0) {
                    c.restoreToCount(clipAt)
                    val ring = Icons.ui(if (down) "cast/frame_circle_pressed" else "cast/frame_circle_normal")
                    if (ring != null) c.drawBitmap(ring, null, r, pIcon)
                    else { pWell.style = Paint.Style.STROKE; pWell.strokeWidth = 3f; pWell.color = Theme.bronze
                        round(c, r.centerX(), r.centerY(), minOf(r.width(), r.height()) / 2f - 1.5f, pWell); pWell.style = Paint.Style.FILL }
                } else if (!UiKit.ringBox(c, r, RING_SCALE, lit = down, alpha = alpha)) {
                    ringPath.reset(); ringPath.addRoundRect(r, 4f, 4f, Path.Direction.CW)
                    UiKit.ringEdge(c, ringPath, UiKit.RING_W, lit = down, alpha = alpha)
                }
                // cb18 THE CAST FEEDBACK: fix/cast-glow's gold outline (being cast; an instant's moment), the red "refused" flash
                val look = feedback.look(i, now)
                if (!look.idle && s?.filled == true) { castLook(c, r, iconBox, look, now); sweeping = true }
                s?.countShown?.let { n -> UiKit.stackCount(c, r, n) }
                // #471: a ranked spell's badge, top left (a count is bottom right)
                SpellRanks.of(s?.rankId)?.let { rb ->
                    val inset = r.width() * 0.07f
                    UiKit.spellRank(c, RectF(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset), rb, alpha = alpha)
                }
            }
        }
        return sweeping
    }

    private val ringPath = Path()
    private val ovalBox = RectF()
    /** the vision's round slot: a disc of radius [rad] at [cx], [cy] (an oval in its square: the bar keeps no page dots) */
    private fun round(c: Canvas, cx: Float, cy: Float, rad: Float, p: Paint) { ovalBox.set(cx - rad, cy - rad, cx + rad, cy + rad); c.drawOval(ovalBox, p) }
    private val iconBox = RectF()
    private val sweepBox = RectF()
    private val pFx = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pGlowFx = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val fxPath = Path()
    private val fxSeg = Path()
    private val fxMeasure = android.graphics.PathMeasure()
    private val fxBox = RectF()
    private var blur: android.graphics.MaskFilter? = null
    private var blurW = -1f

    /** COOLDOWN NUMBERS (CastSettings.cdNumbers, off by default; [CdNumbers]' words, made once each): the seconds for [leftS] of
     *  [totalS] - none for the GCD, an unusable slot ([shade]) or with the setting off */
    private fun cdWords(leftS: Double, totalS: Double, shade: HoldCast.Shade?): String? =
        if (shade == HoldCast.Shade.UNUSABLE || !CastSettings.cdNumbers) null else CdNumbers.words(leftS, totalS)

    /** the slot being drawn: its icon's shade (a field, not a captured local: nothing made per slot) */
    private var slotShade: HoldCast.Shade? = null
    private val pNum = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }

    /** cb18: a cooldown over the icon [box]: the main bar's dark sweep ([SWEEP], what is left clockwise from 12 o'clock, the whole square)
     *  and, [words] given (Cooldown numbers on), the seconds left in the middle ("Nm" past a minute), black-edged white as the game's */
    private fun sweep(c: Canvas, box: RectF, left: Float, words: String?, alpha: Int) {
        val s = c.save()
        if (round) { roundClip.reset(); roundClip.addCircle(box.centerX(), box.centerY(), minOf(box.width(), box.height()) * ICON_INNER, Path.Direction.CW); c.clipPath(roundClip) }
        else c.clipRect(box)                                                            // the vision: the round slot's whole disc
        val big = Math.hypot(box.width().toDouble(), box.height().toDouble()).toFloat() / 2f + 1f
        sweepBox.set(box.centerX() - big, box.centerY() - big, box.centerX() + big, box.centerY() + big)
        pSweep.color = SWEEP; pSweep.alpha = Color.alpha(SWEEP) * alpha / 255
        c.drawArc(sweepBox, -90f + 360f * (1f - left), 360f * left, true, pSweep)
        c.restoreToCount(s)
        val t = words ?: return
        val th = if (round) minOf(box.width(), box.height()) * ICON_INNER * 2f else box.height()      // the vision: the circle's size
        val p = pNum                                                    // kept: no paint made per frame (the stutter rule)
        p.typeface = UiKit.number; p.textSize = th * 0.46f; p.clearShadowLayer()
        val y = box.centerY() - (p.ascent() + p.descent()) / 2f
        p.style = Paint.Style.STROKE; p.strokeWidth = th * 0.07f; p.strokeJoin = Paint.Join.ROUND; p.color = Color.BLACK; p.alpha = alpha
        c.drawText(t, box.centerX(), y, p)
        p.style = Paint.Style.FILL; p.color = Color.WHITE; p.alpha = alpha
        c.drawText(t, box.centerX(), y, p)
    }

    /** cb18: one slot's cast feedback over its ring. fix/cast-glow (the user: "I didn't expect it to do a burst of gold when it casts i
     *  was more of expecting the golden outline until it was cast"): being cast (and an instant's moment) = a steady gold OUTLINE on the
     *  cell's edge in the hold-to-cast casting gold, a soft glow hugging it - no flash over the icon, no ring growing, no breathing;
     *  refused = a red flash over the icon and a red edge */
    private fun castLook(c: Canvas, r: RectF, icon: RectF, look: CastStripModel.Look, now: Long) {
        val w = r.width() * OUTLINE_W
        if (look.outlined) {
            // the stroke centred on the cell's edge (half in, half out), its corners the ring's
            fxPath.reset()
            if (round) fxPath.addCircle(r.centerX(), r.centerY(), minOf(r.width(), r.height()) / 2f, Path.Direction.CW)   // the vision: round
            else fxPath.addRoundRect(r, 4f + w / 2f, 4f + w / 2f, Path.Direction.CW)
            if (blurW != w) { blurW = w; blur = android.graphics.BlurMaskFilter(w * 0.9f, android.graphics.BlurMaskFilter.Blur.NORMAL) }
            pGlowFx.maskFilter = blur
            pGlowFx.strokeWidth = w * 1.8f; pGlowFx.color = CAST_GOLD; pGlowFx.alpha = 150
            c.drawPath(fxPath, pGlowFx)
            pGlowFx.maskFilter = null
            pGlowFx.strokeWidth = w; pGlowFx.color = CAST_GOLD; pGlowFx.alpha = 255
            c.drawPath(fxPath, pGlowFx)
        }
        if (look.fail > 0f) {
            val k = look.fail
            pFx.style = Paint.Style.FILL; pFx.color = FAIL_RED; pFx.alpha = (175 * k).toInt()
            if (round) round(c, r.centerX(), r.centerY(), roundR(r), pFx) else c.drawRoundRect(icon, 4f, 4f, pFx)
            pGlowFx.strokeWidth = w * 1.2f; pGlowFx.color = FAIL_RED; pGlowFx.alpha = (255 * k).toInt()
            if (round) round(c, r.centerX(), r.centerY(), minOf(r.width(), r.height()) / 2f, pGlowFx) else c.drawRoundRect(r, w, w, pGlowFx)
        }
    }

    /** cb5: the edge where slots are hidden: the well darkens toward it and a small gold arrow points that way, at [k] (0..1) strength */
    private fun edge(c: Canvas, left: Boolean, k: Float, w: Float, h: Float) {
        val (wl, wr) = CastStripModel.window(w)
        val a = CastStripModel.arrowBox(side, left, w, h)
        val fadeW = (a.r - a.l) + 2f * (if (left) a.l - wl else wr - a.r) + 10f
        val x0 = if (left) wl else wr; val x1 = if (left) wl + fadeW else wr - fadeW
        pFade.shader = LinearGradient(x0, 0f, x1, 0f, Color.argb((210 * k).toInt(), Color.red(Theme.ink), Color.green(Theme.ink),
            Color.blue(Theme.ink)), Color.argb(0, Color.red(Theme.ink), Color.green(Theme.ink), Color.blue(Theme.ink)), Shader.TileMode.CLAMP)
        c.drawRect(minOf(x0, x1), CastStripModel.PAD / 2f, maxOf(x0, x1), h - CastStripModel.PAD / 2f, pFade)
        pFade.shader = null
        arrowPath.reset()
        val cy = (a.t + a.b) / 2f
        if (left) { arrowPath.moveTo(a.r, a.t); arrowPath.lineTo(a.l, cy); arrowPath.lineTo(a.r, a.b) }
        else { arrowPath.moveTo(a.l, a.t); arrowPath.lineTo(a.r, cy); arrowPath.lineTo(a.l, a.b) }
        arrowPath.close()
        val al = (255 * k).toInt()
        pArrow.style = Paint.Style.FILL; pArrow.color = Theme.gold; pArrow.alpha = al
        c.drawPath(arrowPath, pArrow)
        pArrow.style = Paint.Style.STROKE; pArrow.strokeJoin = Paint.Join.ROUND; pArrow.strokeWidth = 2.5f
        pArrow.color = Color.argb((200 * k).toInt(), 120, 72, 0)
        c.drawPath(arrowPath, pArrow)
    }

    /** the fling at [nowMs] (uptimeMillis): the strip goes on, slowing, and stops on its own or at an end */
    private fun stepFling(nowMs: Long) {
        if (flingAt < 0L) return
        val t = (nowMs - flingAt).toFloat()
        val w = width.toFloat()
        scroll = CastStripModel.flingAt(side, w, flingFrom, flingV, t)
        if (CastStripModel.flingDone(side, w, flingFrom, flingV, t)) flingAt = -1L
    }

    private fun sample(t: Long, x: Float) {
        sampleT.add(t); sampleX.add(x)
        while (sampleT.size > 2 && t - sampleT[0] > 2 * CastStripModel.VELOCITY_MS) { sampleT.removeAt(0); sampleX.removeAt(0) }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // hidden in a fight or sliding (cb7): no touch at all (the finger goes to what is under the bar)
        if (!fightGate.takesTouch()) return false
        // feat/radial-castbar: dropped for a radial, or still on its way back up from under the page after one ([takesTouch])
        if (!takesTouch) return false
        val w = width.toFloat()
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                caught = flinging
                if (caught) { stepFling(ev.eventTime); flingAt = -1L }                 // a finger on a fling: it stops there, no cast
                tabDown = gridOn && pageTab > 0f && ev.y < pageTab
                downAt = if (tabDown) -1 else if (gridOn) CastStripModel.gridAt(splitHalf, ev.x, ev.y - pageTab, w, height.toFloat() - pageTab) else CastStripModel.slotAt(side, ev.x, ev.y, w, height.toFloat(), scroll)
                downX = ev.rawX; downY = ev.rawY; moved = false
                sampleT.clear(); sampleX.clear(); sample(ev.eventTime, ev.rawX)
                if (!caught && downAt >= 0 && CastStripModel.tapCell(bar, downAt, fightNow, partyNow) != null) {
                    pressedSlot = downAt; pressedUntil = SystemClock.elapsedRealtime() + PRESS_MS; invalidate()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                sample(ev.eventTime, ev.rawX)
                val dx = ev.rawX - downX; val dy = ev.rawY - downY
                if (!moved && CastStripModel.leftTap(dx, dy)) {
                    moved = true; pressedUntil = 0L
                    dragX = ev.rawX; dragFrom = scroll                                  // the strip follows from here (no jump)
                    if (CastStripModel.scrolls(side) && splitHalf == 0) parent?.requestDisallowInterceptTouchEvent(true)
                    invalidate()
                }
                if (moved && CastStripModel.scrolls(side) && splitHalf == 0) scroll = CastStripModel.dragScroll(side, w, dragFrom, ev.rawX - dragX)
                return true
            }
            MotionEvent.ACTION_UP -> {
                sample(ev.eventTime, ev.rawX)
                // round 2: a tap on the page tab, or a sideways swipe on the cluster: the other page
                if (gridOn && pageTab > 0f && ((tabDown && !moved) ||
                        (moved && kotlin.math.abs(ev.rawX - downX) >= SingleVision.R2_SWIPE && kotlin.math.abs(ev.rawX - downX) > kotlin.math.abs(ev.rawY - downY)))) {
                    onPage?.invoke(if (splitHalf == 2) 1 else 2)
                    downAt = -1; moved = false; caught = false; tabDown = false
                    return true
                }
                tabDown = false
                if (moved) {
                    val v = CastStripModel.velocity(sampleT, sampleX)
                    if (CastStripModel.scrolls(side) && splitHalf == 0 && CastStripModel.flings(v)) {
                        flingFrom = scroll; flingV = v; flingAt = ev.eventTime; invalidate()
                    }
                } else if (!caught) {
                    val i = if (gridOn) CastStripModel.gridAt(splitHalf, ev.x, ev.y - pageTab, w, height.toFloat() - pageTab) else CastStripModel.slotAt(side, ev.x, ev.y, w, height.toFloat(), scroll)
                    if (i >= 0 && i == downAt && CastStripModel.tapCell(bar, i, fightNow, partyNow) != null) {
                        feedback.tapped(i, SystemClock.elapsedRealtime())                // cb18: the game's word on it flashes the slot
                        onTap(i)
                    }
                }
                downAt = -1; moved = false; caught = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                downAt = -1; moved = false; caught = false; pressedUntil = 0L
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    /** off-device renders and tests: run the fling to [nowMs] (uptimeMillis) */
    fun stepFlingForTest(nowMs: Long) { stepFling(nowMs); invalidate() }

    /** the vision's round slot: the circle the icon shows in (inside the ring art's rim) */
    private fun roundR(r: RectF): Float = minOf(r.width(), r.height()) / 2f * ROUND_IN

    companion object {
        const val DIM = 90
        /** the vision's round slot: the circle inside the ring art (a share of the slot's radius), and the icon's inner share (its
         *  square drawn so its middle 2 x 0.42 = 84 % spans the circle: the game icon's dark frame falls outside it) */
        const val ROUND_IN = 0.92f
        const val ICON_INNER = 0.42f
        /** cb13 (#553): the game's question-mark icon (fileID 134400), drawn for a macro slot the add-on sent no picture for */
        const val MACRO_QMARK = 134400
        const val RING_SCALE = 0.75f
        const val PRESS_MS = 160L
        /** cb18: the main bar's sweep (CastView's SWEEP: the game's own darkness), the hold-to-cast casting gold (HoldArt's CHARGE, the
         *  game's checked glow) and its bright head, the refused red */
        val SWEEP = Color.argb(185, 0, 0, 0)
        val CAST_GOLD = Color.rgb(246, 214, 56)
        val CAST_GOLD_HI = Color.rgb(255, 237, 128)
        val FAIL_RED = Color.rgb(230, 40, 30)
        /** fix/cast-glow: the casting outline's stroke, a share of the cell's side */
        const val OUTLINE_W = 0.05f
        const val FRAME_MS = 16L
    }
}
