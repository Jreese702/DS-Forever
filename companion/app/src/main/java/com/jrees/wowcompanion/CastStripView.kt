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
import android.view.HapticFeedbackConstants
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
 * cb20 THE BAR'S OWN EDITS (the user, 2026-12-06: "The tap + add skill and hold to move a skill"; the logic is [CastBarArrange]): an
 * empty slot shows a gold + (a tap asks [onEdit] for the room's chooser on that slot); a finger held [CastBarArrange.HOLD_MS] on a set
 * slot lifts it (a buzz): it follows the finger, the slot it would land on is outlined, off the bar it turns red; let go it swaps with
 * that slot or comes off the bar ([onEdit]), shown at once ([CastBarArrange.preview]) until the add-on's document has it. A split
 * half's drop on the other half lands there ([sibling]). In a fight a tap still casts; a + tap or a held drag asks only for the hint.
 * cb21 (the user, 2026-12-07: "the whole bar slide to full screen mode ... on the touch to add, I want the buttons to be blank and the +
 * to appear after the first press and then the second press add the skill"): an empty slot is BLANK; its first tap shows the + ([armed]),
 * the second opens the chooser; a tap elsewhere (Home calls [disarm] for a touch off the bar) takes it away. The hold no longer drags
 * inside the bar when Home lends an [editHand]: cb22, the bar slides out to its full size in place ([CastBarEditView] draws it wide;
 * this view draws nothing meanwhile: [underEdit]) with the finger handed over (its moves and its release go there). With no hand (the
 * bar lent to single screen mode's corner) the old lift stays.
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

    /** cb20: the bar's own edits by touch (a + tap, a lifted slot's drop, the fight's hint); Home sends them ([CastBarArrange.cells]) */
    var onEdit: ((CastBarArrange.Act) -> Unit)? = null
    /** cb23: a blank slot's first tap showed its + (Home's one-time "Hold a skill to edit" note) */
    var onArm: ((Int) -> Unit)? = null
    /** cb22: the wide edit Home begins at the hold ([EditHand.start] false = not now: the old lift in the bar) */
    interface EditHand {
        /** slot [slot] held on [from] with the finger at [rawX], [rawY] (screen px): true = the edit took it (and the finger with it) */
        fun start(from: CastStripView, slot: Int, rawX: Float, rawY: Float): Boolean
        fun move(rawX: Float, rawY: Float)
        fun up(rawX: Float, rawY: Float)
        fun cancel()
    }
    var editHand: EditHand? = null
    /** the finger belongs to the wide edit now (handed over at the hold) */
    private var handed = false
    private var lastRawX = 0f
    private var lastRawY = 0f
    /** cb21: the blank slot whose + shows (its first tap; -1 none) */
    var armed = -1
        private set
    /** cb22: Home's edit draws this bar at its full size in place: this view draws nothing meanwhile */
    var underEdit = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** cb21: a touch on Home off the bar: the + goes away */
    fun disarm() { if (armed >= 0) { armed = -1; invalidate() } }

    /** cb20: a split half's other half (a lifted slot dropped on it lands there, not off the bar) */
    var sibling: (() -> CastStripView?)? = null
    private val gesture = CastBarArrange.Gesture()
    /** cb20: the lifted slot's finger (this view's px) and the edge scroll's last frame (uptimeMillis) */
    private var liftX = 0f
    private var liftY = 0f
    private var edgeT = 0L
    private var downLX = 0f
    private var downLY = 0f
    /** cb20: Home's fight now whatever Show in combat says (an edit is refused in it) */
    private var fightRaw = false
    /** cb20: an edit shown at its drop until the add-on's document has it ([CastBarArrange.ECHO_MS]) */
    private var pendingAct: CastBarArrange.Act? = null
    private var pendingBar: CastStripModel.Bar? = null
    private var pendingUntil = 0L
    private val holdRun = Runnable { holdNow() }
    /** the hold's clock on the main looper (a view's own post waits for its window: the hold must fire wherever the bar is lent) */
    private val holdAt = android.os.Handler(android.os.Looper.getMainLooper())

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

    /** MORE BARS (issue 653): the bar this strip shows - 1 (bar 1, the add-on's layers and Home's kept scroll) or a More bar 2 / 3 (one
     *  set, its own scroll for the run: [xPos]) */
    var barNo = 1
    /** a More bar's scroll in slots' shares (null = its side's rest) */
    private var xPos: Float? = null

    /** the place Home laid the bar in (its slots in view and spread) */
    var side: CastStripModel.Side = CastStripModel.Side.LEFT
        set(v) {
            if (splitHalf == 0 && barNo == 1) CastStripModel.Live.laid(v)
            if (field != v) { field = v; flingAt = -1L; xPos = null; invalidate() }
        }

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
    /** MORE BARS (issue 653): the page tab names the bar shown ([pageBar] of [pageBars]) while More bars are on; 1 of 1 = the old tab */
    var pageBar = 1
        set(v) { if (field != v) { field = v; invalidate() } }
    var pageBars = 1
        set(v) { if (field != v) { field = v; invalidate() } }
    private var tabDown = false
    private val round: Boolean get() = glass && roundSlots
    private val roundClip = Path()

    /** cb5: the strip's scroll now (px, 0 = slot 1 leftmost), kept for the app's run as slots' shares in [CastStripModel.Live.pos] */
    var scroll: Float
        get() = when (splitHalf) {
            1 -> 0f
            2 -> CastStripModel.fromPos(side, width.toFloat(), CastStripModel.rest(CastStripModel.Side.RIGHT))
            else -> CastStripModel.fromPos(side, width.toFloat(), if (barNo > 1) xPos ?: CastStripModel.rest(side) else CastStripModel.Live.posFor(side))
        }
        set(v) {
            if (splitHalf != 0) return                                                  // P2: a split half never scrolls
            if (!CastStripModel.scrolls(side) || width <= 0) return                 // cb8: BOTH never scrolls (nor a bar not laid yet)
            val p = CastStripModel.toPos(side, width.toFloat(), v)
            if (barNo > 1) { if (xPos != p) { xPos = p; invalidate() }; return }
            if (CastStripModel.Live.side != side || p != CastStripModel.Live.pos) { CastStripModel.Live.keep(side, p); invalidate() }
        }

    /** THE BAR IN A FIGHT (Settings > Tap-to-cast bar > In combat): cb7, Hide SLIDES the bar down behind Home's bottom bar while Home
     *  shows a fight (Home moves its box: [CastStripModel.hiddenBox]); it takes no touch while hidden or on its way
     *  ([CastStripModel.FightGate]). Home calls [fight] on every tick, apply and settings change, and sets [sliding] for its motion. */
    private val fightGate = CastStripModel.FightGate()

    /** Home's fight now ([fighting] = HomeView.fightShown()) with the choice [mode]; true = hidden changed (Home lays the page again) */
    fun fight(mode: CastStripModel.Combat, fighting: Boolean, partyKeep: Boolean = false, hidden: Boolean? = null): Boolean {
        val fn = fighting && CastStripModel.showOf(mode)                  // cb14: Show in combat on and Home shows a fight
        fightRaw = fighting                                               // cb20: no edit in a fight
        if (fighting && (gesture.lifted || handed)) dropTouch()                 // cb21: the wide edit's held skill too
        if (fn != fightNow) { fightNow = fn; invalidate(); if (barNo == 1) android.util.Log.i("WCHOME", CastStripModel.swapLine(fn, fightWhy)) }   // cb23: the WC log line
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
        if (handed) { handed = false; editHand?.cancel() }                       // cb21: the wide edit's lifted skill goes back
        if (downAt >= 0 || moved || gesture.lifted) parent?.requestDisallowInterceptTouchEvent(false)
        downAt = -1; moved = false; caught = false; pressedUntil = 0L; flingAt = -1L
        holdAt.removeCallbacks(holdRun); gesture.cancel()                       // cb20: a lifted slot goes back (nothing sent)
    }

    /** cb14: Home shows a fight with Show in combat on: a set fight slot shows and casts in its slot's place
     *  ([CastStripModel.shownSlot] / [CastStripModel.tapCell] with fight = true) */
    var fightNow = false
        private set
    /** cb23: Home's reason for its fight, set just before [fight] (the WC log line's) */
    var fightWhy: String? = null
    /** cb15: Party mode is on with Bar in Party mode on: a set party slot shows and casts in its slot's place (on Party mode's pick) */
    var partyNow = false
        private set

    /** hidden by the fight (Hide in combat): no touch reaches the slots */
    val fightHidden: Boolean get() = fightGate.hidden

    /** a touch reaches the slots now (not hidden, not sliding; feat/radial-castbar: not dropped for a radial, not on its way back up) */
    val takesTouch: Boolean get() = fightGate.takesTouch() && !away && translationY <= 0.5f

    /** a fling is running */
    val flinging: Boolean get() = flingAt >= 0L

    fun update(b: CastStripModel.Bar) {
        if (pendingAct != null && b != pendingBar) pendingAct = null          // cb20: the add-on's word on the edit (or a newer bar)
        bar = b; invalidate()
    }

    /** cb20: a fight now (Home's, or the add-on's lockdown): no edit */
    private fun locked(): Boolean = CastBarArrange.locked(fightRaw, bar)
    /** cb20: an edit is shown ahead of the add-on's document */
    private fun pendingOn(): Boolean = pendingAct != null && SystemClock.uptimeMillis() < pendingUntil
    /** cb20: the bar as drawn: the document's, or with the edit sent at the drop */
    private fun shownBar(): CastStripModel.Bar? {
        val b = bar ?: return null
        val a = pendingAct ?: return b
        if (!pendingOn()) { pendingAct = null; return b }
        return CastBarArrange.preview(b, a)
    }
    /** cb20: the lifted slot now (-1 none) */
    val liftedSlot: Int get() = if (gesture.lifted) gesture.slot else -1

    /** cb20: the hold's moment: the slot under a still finger lifts (out of a fight; [CastBarArrange.Gesture.hold]) */
    private fun holdNow() {
        if (moved || caught || downAt < 0) return
        val i = gesture.slot
        val can = CastBarArrange.liftable(bar, i, fightNow, partyNow) && !pendingOn()
        if (!gesture.hold(SystemClock.uptimeMillis(), can, locked())) return
        // cb22: Home's wide edit takes the held skill and the finger (the bar draws no lift of its own then)
        if (editHand?.start(this, i, lastRawX, lastRawY) == true) {
            gesture.cancel(); handed = true; pressedUntil = 0L; armed = -1
            parent?.requestDisallowInterceptTouchEvent(true)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
            return
        }
        liftX = downLX; liftY = downLY; edgeT = SystemClock.uptimeMillis(); pressedUntil = 0L
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    /** cb20: the slot a lifted one would land on now (-1 = off the bar) */
    private fun dropTarget(): Int {
        val w = width.toFloat(); val h = height.toFloat()
        return if (gridOn) CastBarArrange.gridDropAt(splitHalf, liftX, liftY - pageTab, w, h - pageTab)
            else CastBarArrange.dropAt(side, liftX, liftY, w, h, scroll)
    }

    /** cb20: a split half's slot under a finger at [rx], [ry] on the screen (a lifted slot from the other half); -1 = none */
    fun slotAtScreen(rx: Float, ry: Float): Int {
        if (!isShown || !takesTouch || width <= 0) return -1
        val o = IntArray(2); getLocationOnScreen(o)
        val x = rx - o[0]; val y = ry - o[1]; val w = width.toFloat(); val h = height.toFloat()
        if (CastBarArrange.offBar(x, y, w, h)) return -1
        return if (gridOn) CastBarArrange.gridDropAt(splitHalf, x, y - pageTab, w, h - pageTab) else CastBarArrange.dropAt(side, x, y, w, h, scroll)
    }

    /** cb20: the edit sent at the drop, shown at once */
    private fun sendEdit(a: CastBarArrange.Act) {
        val b = bar
        if (b != null && (a is CastBarArrange.Act.Move || a is CastBarArrange.Act.Remove)) {
            pendingAct = a; pendingBar = b; pendingUntil = SystemClock.uptimeMillis() + CastBarArrange.ECHO_MS
            postDelayed({ invalidate() }, CastBarArrange.ECHO_MS + 20L)
        }
        onEdit?.invoke(a)
        invalidate()
    }

    /** a `castcd` document: the whole state (a slot not in it has none) */
    fun onCd(m: Map<Int, PadMapModel.FaceCd>) { cds = m; cdAt = SystemClock.elapsedRealtime(); invalidate() }

    /** cb21: the slots in view now (the wide edit slides these out from where they lie) */
    fun slotsInView(): List<Int> = if (gridOn) CastStripModel.gridSlots(splitHalf) else CastStripModel.inView(side, width.toFloat(), height.toFloat(), scroll)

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
        if (underEdit) return                                     // cb22: the wide bar in edit draws it (Home's CastBarEditView)
        drawBar(c, w, h)
    }

    private fun drawBar(c: Canvas, w: Float, h: Float) {
        val now = SystemClock.elapsedRealtime()
        stepFling(SystemClock.uptimeMillis())
        if (gesture.lifted && splitHalf == 0) {                                          // cb20: a lifted slot at the edge scrolls the strip
            val t = SystemClock.uptimeMillis()
            val d = CastBarArrange.edgeScroll(side, w, liftX, (t - edgeT).toFloat(), !CastBarArrange.offBar(liftX, liftY, w, h))
            edgeT = t
            if (d != 0f) scroll = CastStripModel.clampScroll(side, w, scroll + d)
        }
        val o = scroll
        var sweeping = false
        // cb8: ONE well, every side (LEFT / RIGHT the strip scrolling inside it; BOTH all 8 across the whole width, no split)
        val top = if (gridOn) pageTab else 0f
        if (top > 0f) SingleRound2.pageTab(c, RectF(0f, 0f, w, top - 8f), splitHalf, pageBar, pageBars)
        if (glass) UiKit.glass(c, RectF(0f, top, w, h)) else UiKit.module(c, RectF(0f, 0f, w, h))
        val (wl, wr) = CastStripModel.window(w)
        c.save()
        if (!gridOn) c.clipRect(wl, 0f, wr, h)                                          // the strip scrolls inside the well (a cluster: no strip)
        if (drawSlots(c, o, now)) sweeping = true
        c.restore()
        val (al, ar) = if (splitHalf != 0) 0f to 0f else CastStripModel.arrows(side, w, o)
        if (al > 0f) edge(c, true, al, w, h)
        if (ar > 0f) edge(c, false, ar, w, h)
        if (gesture.lifted) drawLift(c, w, h)                                           // cb20: over everything, the finger's slot
        if (sweeping || now < pressedUntil || flinging || gesture.lifted) redrawIn(FRAME_MS)
    }

    /** the slots in view at scroll [o]; true = a cooldown sweep runs on one of them */
    private fun drawSlots(c: Canvas, o: Float, now: Long): Boolean {
        val b = shownBar()                                                               // cb20: an edit sent shows at once
        val lifted = liftedSlot
        var sweeping = false
        for (i in if (gridOn) CastStripModel.gridSlots(splitHalf) else CastStripModel.inView(side, width.toFloat(), height.toFloat(), o)) {
            val r = slotRect(i)
            // cb14: a fight's override in its place; cb15: Party mode's first; q9: a spell radial's command wears its picked spell
            val s = if (i == lifted) null else CastStripModel.radialFaced(CastStripModel.shownSlot(b, i, fightNow, partyNow))   // cb20: lifted: its place empty
            val live = CastStripModel.tapCell(b, i, fightNow, partyNow) != null || (b !== bar && s?.filled == true)   // cb20: a sent edit shows lit
            val itemId = s?.takeIf { it.kind == CastStripModel.Kind.ITEM }?.id
            val spent = itemId != null && (s?.count == 0 || ItemCd.dim(itemId))       // cb9: none left, or held till the fight ends
            val alpha = when { s?.filled != true -> 110; live && !spent -> 255; else -> DIM }
            val down = i == pressedSlot && now < pressedUntil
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
                // the slot's own cooldown (castcd, never the GCD) running now (the skill alert's "cooling", below)
                val ownCooling = s?.filled == true && s.kind != CastStripModel.Kind.ITEM &&
                    cds[i]?.let { cd -> !cd.gcd && CastStripModel.sweepLeft(cd, cdAt, now) > 0f } == true
                // cb18 THE STATES (the 1545 hunter: "there's no like low mana indicator"): the Home hold badge's one shade by the
                // add-on's hudS.fs (the bar's spells ride it): grey not usable, red out of range, the game's blue not enough power -
                // issue 720 (2026-12-21): that word alone, whatever cools (CoolingLook)
                val stateShade = CastStripModel.shadeOf(s, NoMana.has(s?.stateId))
                if (icon != null) {
                    pIcon.alpha = alpha
                    pIcon.colorFilter = when (stateShade) {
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
                        sweep(c, iconBox, (l / len).toFloat().coerceIn(0f, 1f), cdWords(l, len), alpha)
                        sweeping = true
                    }
                }
                // cb17 (issues 602 / 630): castcd for every kind that casts a spell - a spell (a pet's too), a macro, a mount
                cds[i]?.takeIf { s?.filled == true && s.kind != CastStripModel.Kind.ITEM }?.let { cd ->
                    val left = CastStripModel.sweepLeft(cd, cdAt, now)
                    if (left > 0f) {
                        // cb18 (the 1545 hunter: Rapid Fire "did not show the cooldown"; the old one was a faint pie inside the square):
                        // the main bar's sweep (its darkness, the whole square) and, for a cooldown of its own, its seconds - since
                        // 12-05 only with Cooldown numbers on (the user: "My preference is that it hides but others may want it");
                        // issue 720: its own cooldown over the not-usable grey: the pie's light edge too
                        sweep(c, iconBox, left, if (cd.gcd) null else cdWords(left * cd.dur, cd.dur), alpha,
                            CoolingLook.edge(stateShade == HoldCast.Shade.UNUSABLE, !cd.gcd))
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
                // m230 THE SKILL ALERT (feat/ctl-skill-gear): in a fight, the slot's spell with an In-combat alert wears its look while
                // usable and off its own cooldown (not the GCD), or a buff's check while missing (SkillAlert)
                if (s?.filled == true && s.kind != CastStripModel.Kind.ITEM) {
                    // (the 1690 review: the game's usable word itself, as on every other bar - without the power for it the look stayed on)
                    SkillAlert.now(s.stateId ?: 0, (CastStripModel.States.of(s.stateId)?.u ?: 1) == 1, ownCooling)?.let { lk ->
                        SkillAlert.draw(c, r.centerX(), r.centerY(), minOf(r.width(), r.height()) / 2f, round, lk, now)
                        sweeping = true
                    }
                }
                // cb18 THE CAST FEEDBACK: fix/cast-glow's gold outline (being cast; an instant's moment), the red "refused" flash
                val look = feedback.look(i, now)
                if (!look.idle && s?.filled == true) { castLook(c, r, iconBox, look, now); sweeping = true }
                s?.countShown?.let { n -> UiKit.stackCount(c, r, n) }
                if (i != lifted && i == armed && CastBarArrange.plus(b, i, fightNow, partyNow)) plus(c, r, if (locked()) PLUS_DIM else 235)   // cb21: the + after the first tap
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
     *  [totalS] - none for the GCD (its callers pass none) or with the setting off. Issue 720: a not-usable slot cooling its own
     *  cooldown shows them too (as [CoolingLook.numbers]: the callers draw only own cooldowns - castcd's non-GCD, an item's) */
    private fun cdWords(leftS: Double, totalS: Double): String? =
        if (!CastSettings.cdNumbers) null else CdNumbers.words(leftS, totalS)

    private val pNum = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }

    /** cb18: a cooldown over the icon [box]: the main bar's dark sweep ([SWEEP], what is left clockwise from 12 o'clock, the whole square),
     *  issue 720: on a not-usable icon the light line on its moving [edge] (HoldArt.cdEdge, as every bar's), and, [words] given (Cooldown
     *  numbers on), the seconds left in the middle ("Nm" past a minute), black-edged white as the game's */
    private fun sweep(c: Canvas, box: RectF, left: Float, words: String?, alpha: Int, edge: Boolean = false) {
        val s = c.save()
        if (round) { roundClip.reset(); roundClip.addCircle(box.centerX(), box.centerY(), minOf(box.width(), box.height()) * ICON_INNER, Path.Direction.CW); c.clipPath(roundClip) }
        else c.clipRect(box)                                                            // the vision: the round slot's whole disc
        val big = Math.hypot(box.width().toDouble(), box.height().toDouble()).toFloat() / 2f + 1f
        sweepBox.set(box.centerX() - big, box.centerY() - big, box.centerX() + big, box.centerY() + big)
        pSweep.color = SWEEP; pSweep.alpha = Color.alpha(SWEEP) * alpha / 255
        c.drawArc(sweepBox, -90f + 360f * (1f - left), 360f * left, true, pSweep)
        val th = if (round) minOf(box.width(), box.height()) * ICON_INNER * 2f else box.height()      // the vision: the circle's size
        if (edge) HoldArt.cdEdge(c, box.centerX(), box.centerY(), big, left, th, alpha)
        c.restoreToCount(s)
        val t = words ?: return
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

    private val pPlus = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pLift = Paint(Paint.ANTI_ALIAS_FLAG)
    private val liftBox = RectF()
    private val liftIcon = RectF()

    /** cb20: an empty slot's + (the gold of the kit, a dark edge under it), [a] its alpha */
    private fun plus(c: Canvas, r: RectF, a: Int) {
        val arm = minOf(r.width(), r.height()) * 0.2f
        val cx = r.centerX(); val cy = r.centerY()
        pPlus.strokeWidth = arm * 0.5f; pPlus.color = Color.BLACK; pPlus.alpha = a * 3 / 5
        c.drawLine(cx - arm, cy, cx + arm, cy, pPlus); c.drawLine(cx, cy - arm, cx, cy + arm, pPlus)
        pPlus.strokeWidth = arm * 0.3f; pPlus.color = Theme.gold; pPlus.alpha = a
        c.drawLine(cx - arm, cy, cx + arm, cy, pPlus); c.drawLine(cx, cy - arm, cx, cy + arm, pPlus)
    }

    /** cb20: the lifted slot: the slot it would land on outlined in gold, the slot itself at the finger a little bigger with a shadow
     *  (kept inside the bar: the view draws in its own box), red-edged and faded while the finger is off the bar (let go = off it) */
    private fun drawLift(c: Canvas, w: Float, h: Float) {
        val from = gesture.slot
        val s = CastStripModel.radialFaced(bar?.slots?.getOrNull(from)) ?: return
        val to = dropTarget()
        val off = to < 0
        if (!off && to != from) {
            val t = slotRect(to); val sw = t.width() * OUTLINE_W
            fxPath.reset(); fxPath.addRoundRect(t, 4f + sw / 2f, 4f + sw / 2f, Path.Direction.CW)
            pGlowFx.maskFilter = null; pGlowFx.strokeWidth = sw; pGlowFx.color = CAST_GOLD; pGlowFx.alpha = 255
            c.drawPath(fxPath, pGlowFx)
        }
        val r0 = slotRect(from)
        val side = r0.width() * CastBarArrange.LIFT_SCALE
        val cx = liftX.coerceIn(side / 2f, maxOf(side / 2f, w - side / 2f))
        val cy = liftY.coerceIn(side / 2f, maxOf(side / 2f, h - side / 2f))
        liftBox.set(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f)
        val alpha = if (off) 150 else 255
        pLift.color = Color.BLACK; pLift.alpha = alpha / 2
        c.drawRoundRect(liftBox.left + 4f, liftBox.top + 6f, liftBox.right + 4f, liftBox.bottom + 6f, 6f, 6f, pLift)
        pWell.color = Theme.ink; pWell.alpha = 240
        c.drawRoundRect(liftBox, 4f, 4f, pWell)
        val icon = if (s.kind == CastStripModel.Kind.COMMAND && PadMapModel.kitArt(s.key) != null) UiKit.tex(PadMapModel.kitArt(s.key)!!)
            else (s.icon ?: MACRO_QMARK.takeIf { s.kind == CastStripModel.Kind.MACRO })?.let { Icons.get(it) ?: UiKit.icon(it) }
        val inset = liftBox.width() * 0.07f
        liftIcon.set(liftBox.left + inset, liftBox.top + inset, liftBox.right - inset, liftBox.bottom - inset)
        if (icon != null) { pIcon.alpha = alpha; c.drawBitmap(icon, null, liftIcon, pIcon); pIcon.alpha = 255 }
        if (!UiKit.ringBox(c, liftBox, RING_SCALE, lit = true, alpha = alpha)) {
            ringPath.reset(); ringPath.addRoundRect(liftBox, 4f, 4f, Path.Direction.CW)
            UiKit.ringEdge(c, ringPath, UiKit.RING_W, lit = true, alpha = alpha)
        }
        if (off) {
            val sw = liftBox.width() * OUTLINE_W * 1.2f
            pGlowFx.maskFilter = null; pGlowFx.strokeWidth = sw; pGlowFx.color = FAIL_RED; pGlowFx.alpha = 255
            c.drawRoundRect(liftBox, sw, sw, pGlowFx)
        }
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

    /**
     * HOLD TO EDIT HOME (the user, 2026-12-06: "What about the long hold for moving any widget?"): a finger held at ([x], [y]) in this
     * view's px is the BAR's own - a slot that shows something set (its hold to move when it can be lifted, else its cast at the release;
     * the user's pick: hold to move a skill stays the bar's). False = Home's hold (Edit Home with the bar lifted): an empty slot's +, the
     * frame, a gap, the page tab - and nothing at all while the strip takes no finger (the touch is what lies under it then)
     */
    fun holdIsOwn(x: Float, y: Float): Boolean {
        if (gridOn && pageTab > 0f && y < pageTab) return false
        val w = width.toFloat(); val h = height.toFloat()
        val i = if (gridOn) CastStripModel.gridAt(splitHalf, x, y - pageTab, w, h - pageTab) else CastStripModel.slotAt(side, x, y, w, h, scroll)
        if (i < 0) return false
        if (CastBarArrange.liftable(bar, i, fightNow, partyNow)) return true
        val s = CastStripModel.shownSlot(bar, i, fightNow, partyNow) ?: return false
        return s.filled || s.queued
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // hidden in a fight or sliding (cb7): no touch at all (the finger goes to what is under the bar)
        if (!fightGate.takesTouch()) return false
        // feat/radial-castbar: dropped for a radial, or still on its way back up from under the page after one ([takesTouch])
        if (!takesTouch) return false
        val w = width.toFloat()
        lastRawX = ev.rawX; lastRawY = ev.rawY
        if (handed) {                                                           // cb21: the wide edit has this finger now
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> editHand?.move(ev.rawX, ev.rawY)
                MotionEvent.ACTION_UP -> { handed = false; parent?.requestDisallowInterceptTouchEvent(false); editHand?.up(ev.rawX, ev.rawY) }
                MotionEvent.ACTION_CANCEL -> { handed = false; parent?.requestDisallowInterceptTouchEvent(false); editHand?.cancel() }
            }
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) { downAt = -1; moved = false; caught = false }
            return true
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                caught = flinging
                if (caught) { stepFling(ev.eventTime); flingAt = -1L }                 // a finger on a fling: it stops there, no cast
                tabDown = gridOn && pageTab > 0f && ev.y < pageTab
                downAt = if (tabDown) -1 else if (gridOn) CastStripModel.gridAt(splitHalf, ev.x, ev.y - pageTab, w, height.toFloat() - pageTab) else CastStripModel.slotAt(side, ev.x, ev.y, w, height.toFloat(), scroll)
                downX = ev.rawX; downY = ev.rawY; moved = false
                downLX = ev.x; downLY = ev.y
                if (downAt != armed) disarm()                                       // cb21: a touch off the + 's slot takes it away
                sampleT.clear(); sampleX.clear(); sample(ev.eventTime, ev.rawX)
                holdAt.removeCallbacks(holdRun); gesture.cancel()
                if (!caught && downAt >= 0) {
                    gesture.down(downAt, ev.eventTime)                                  // cb20: a tap, a scroll, or a hold that lifts it
                    if (CastBarArrange.liftable(bar, downAt, fightNow, partyNow)) holdAt.postDelayed(holdRun, CastBarArrange.HOLD_MS)
                }
                if (!caught && downAt >= 0 && CastStripModel.tapCell(bar, downAt, fightNow, partyNow) != null) {
                    pressedSlot = downAt; pressedUntil = SystemClock.elapsedRealtime() + PRESS_MS; invalidate()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                sample(ev.eventTime, ev.rawX)
                val dx = ev.rawX - downX; val dy = ev.rawY - downY
                if (gesture.lifted) {                                                   // cb20: the lifted slot follows the finger
                    liftX = ev.x; liftY = ev.y; invalidate()
                    return true
                }
                if (!moved && CastStripModel.leftTap(dx, dy)) {
                    holdAt.removeCallbacks(holdRun)
                    if (gesture.move(dx, dy) == CastBarArrange.Gesture.Move.HINT) onEdit?.invoke(CastBarArrange.Act.Fight)   // cb20: a held drag in a fight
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
                holdAt.removeCallbacks(holdRun)
                if (gesture.lifted) {                                                   // cb20: the lifted slot let go
                    liftX = ev.x; liftY = ev.y
                    val from = gesture.slot
                    var to = dropTarget()
                    if (to < 0 && splitHalf != 0) to = sibling?.invoke()?.slotAtScreen(ev.rawX, ev.rawY) ?: -1   // the other half
                    gesture.up()
                    parent?.requestDisallowInterceptTouchEvent(false)
                    downAt = -1; moved = false; caught = false
                    val a = CastBarArrange.drop(from, to)
                    if (a != CastBarArrange.Act.None) sendEdit(a)
                    invalidate()
                    return true
                }
                val pressed = gesture.slot
                gesture.up()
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
                    // cb20: a set slot casts (in a fight too); an empty one's + opens the chooser (the hint in a fight); nothing while an
                    // edit sent at a drop waits for the add-on's document (the slots' cells are the old ones)
                    val act = if (i >= 0 && i == downAt && i == pressed && !pendingOn()) CastBarArrange.tap(bar, i, fightNow, partyNow, locked(), armed)
                        else CastBarArrange.Act.None
                    armed = CastBarArrange.armedAfter(act)                              // cb21: the first tap shows the +, the second adds
                    invalidate()
                    if (act is CastBarArrange.Act.Cast) {
                        feedback.tapped(i, SystemClock.elapsedRealtime())                // cb18: the game's word on it flashes the slot
                        onTap(i)
                    } else if (act is CastBarArrange.Act.Add || act == CastBarArrange.Act.Fight) onEdit?.invoke(act)
                    else if (act is CastBarArrange.Act.Arm) onArm?.invoke(act.i)
                }
                downAt = -1; moved = false; caught = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (gesture.lifted) parent?.requestDisallowInterceptTouchEvent(false)
                holdAt.removeCallbacks(holdRun); gesture.cancel(); invalidate()                 // cb20: a lifted slot goes back (nothing sent)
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
        /** cb20: the + in a fight (an edit waits for its end) */
        const val PLUS_DIM = 90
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

/**
 * ISSUE 720, "CAN'T USE IT" AND THE COOLDOWN ARE TWO LAYERS (2026-12-21; a warrior on 1.0.60: "Whenever Revenge/Overpower/Victory rush is on
 * cooldown, it is highlighted (as "conditions met"), with the cooldown running down - even if the conditions aren't actually met"; the
 * owner's pick: "A: no colour, half bright"). The two are separate facts and the add-on sends them apart: a reactive spell's usable word
 * follows its dodge / block / parry window whatever its cooldown does (the logs: not usable, then usable again inside Revenge's own 5 s).
 * 1.0.60 took the not-usable grey off while a cooldown ran, on the wrong belief that such a spell can never be used while it cools.
 *   LAYER 1, THE CONDITION: the game's usable answer ALONE - not usable = no colour, half bright (HoldArt.cfUnusable), never changed by a
 *     cooldown or the global one; not enough power (blue) and out of range (red) as ever (HoldCast.badgeShade's order).
 *   LAYER 2, THE COOLDOWN: the same dark pie as ever, over whatever layer 1 is. So that it reads on the grey too (the first report:
 *     "in most cases vengeance's cooldown doesnt show"), a not-usable icon whose OWN cooldown runs also has a thin light line on the pie's
 *     moving edge ([edge], HoldArt.cdEdge) and its seconds with Cooldown numbers on ([numbers]). The global cooldown is the pie alone: the
 *     documents say which one it is (`g`, PadMapModel.FaceCd.gcd).
 * The tap-to-cast bar ([CastStripView]), the controller's buttons on both screens (CastView) and the hold badge (HoldArt.badge) share it;
 * the add-on's own top bar has the same (ActionBar nbar58). Pure: the tests read it.
 */
object CoolingLook {
    /** the light line on the pie's moving edge: a not-usable icon ([grey]) whose [own] cooldown runs (never the global one) */
    fun edge(grey: Boolean, own: Boolean): Boolean = grey && own
    /** Cooldown numbers for an own cooldown ([ownCooling]: the GCD never has any), with the setting [on] - usable or not */
    fun numbers(ownCooling: Boolean, on: Boolean): Boolean = ownCooling && on
}
