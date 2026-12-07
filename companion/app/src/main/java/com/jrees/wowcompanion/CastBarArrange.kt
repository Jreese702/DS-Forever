package com.jrees.wowcompanion

/**
 * cb20 THE BAR'S OWN EDITS ON HOME (the user, 2026-12-06: "The tap + add skill and hold to move a skill"; the picks: "Tap an empty
 * slot's +", "Hold, then drag to a new slot", "Out of combat only"): the tap-to-cast bar on Home ([CastStripView]) edits its own slots
 * by touch. The logic, without the look (unit-tested in dsforever: CastBarArrangeTest).
 *  - THE + : an empty slot shows a +; a tap on it opens the Controller room's chooser (its five tabs: spells, items, mounts, macros,
 *    commands - the Bind box's kinds) on WoW Defaults > Tap to cast, that slot picked ([Act.Add]); the pick goes on that slot by the
 *    room's own put (PadTabCtl p53 -> ActionBar CB.put), and Home comes back once the add-on says it is on.
 *  - HOLD TO MOVE: a finger held [HOLD_MS] on a set slot LIFTS it ([Gesture]); it follows the finger and is dropped on another slot
 *    (the two swap places: ActionBar CB.move, a move when that slot is empty) or off the bar (it comes off: CB.clear). Dropped on itself
 *    nothing happens. A LEFT / RIGHT strip scrolls under a lifted slot held at its edge ([edgeScroll]), so every slot can be reached.
 *    The app sends the edit as the fourth page's code [P4_EDIT] (Book b100): padtab 39, 38, 0, 15, then the slot (1-8), then 20 =
 *    off the bar or 20 + the slot it goes to (21-28) ([cells]); the add-on's existing edit commands do the rest. No new CVar,
 *    binding or macro: the bar's own store, as the room's edits.
 *  - THE SLOT'S OWN THING ONLY: an edit acts on the out-of-combat slot (ActionBar's `castBar`, never the In combat or Party mode
 *    layer); a slot whose shown thing is another layer's is not lifted, and a + shows only where nothing at all is shown.
 *  - NOT IN A FIGHT: in a fight ([locked]: Home shows one, or the add-on's lockdown) a tap still casts; a + tap and a hold-and-drag do
 *    nothing but a short "Not in a fight" hint ([Act.Fight], [HINT_MS]).
 */
object CastBarArrange {
    /** the hold that lifts a slot (the user's pick: "After about 0.5 s the slot lifts") */
    const val HOLD_MS = 500L
    /** Book b100: the fourth page's code for the bar's edit; the NEXT padtab column (fresh 2 s) is the slot (1-8), the one after it
     *  [TO0] (off the bar) or [TO0] + the slot it goes to (21-28) */
    const val P4_EDIT = 15
    const val TO0 = 20
    /** the hint's life on Home (short: the user's "a short 'Not in a fight' hint") */
    const val HINT_MS = 1_400L
    const val HINT_IN_MS = 120L
    const val HINT_OUT_MS = 260L
    const val FIGHT_HINT = "Not in a fight"
    /** a drop this far outside the bar's box still lands on the nearest slot (a sloppy finger at the edge is no removal) */
    const val OFF_SLACK = 14f
    /** a lifted slot held this close to a scrolling strip's window edge scrolls it that way, at most [EDGE_SPEED] px/ms */
    const val EDGE_W = 40f
    const val EDGE_SPEED = 0.55f
    /** a local edit is shown at the drop until the add-on's document has it, at most this long */
    const val ECHO_MS = 1_500L
    /** the lifted slot drawn this much bigger than at rest */
    const val LIFT_SCALE = 1.12f

    /** what a finger's gesture asks for */
    sealed class Act {
        /** a set slot's tap: its ONE cast (as before) */
        data class Cast(val i: Int) : Act()
        /** a + tap: the room's chooser for slot [i] */
        data class Add(val i: Int) : Act()
        /** a lifted slot dropped on another: the two swap ([to] empty: a move) */
        data class Move(val from: Int, val to: Int) : Act()
        /** a lifted slot dropped off the bar: it comes off */
        data class Remove(val from: Int) : Act()
        /** an edit tried in a fight: the hint only */
        object Fight : Act()
        object None : Act()
    }

    /** a fight now: Home shows one ([fighting]) or the add-on is in its lockdown ([CastStripModel.Bar.fight]) */
    fun locked(fighting: Boolean, bar: CastStripModel.Bar?): Boolean = fighting || bar?.fight == true

    /** the add-on takes these edits: a slot pick on 8 slots (cb6) of every kind (cb9: the room's Tap to cast chooser) */
    fun editable(bar: CastStripModel.Bar?): Boolean = bar?.slotPick == true && bar.anyKind

    /** slot [i] shows a +: the add-on takes edits, its own slot is empty and not waiting, and no layer shows anything there */
    fun plus(bar: CastStripModel.Bar?, i: Int, fight: Boolean = false, party: Boolean = false): Boolean {
        if (!editable(bar)) return false
        val own = bar!!.slots.getOrNull(i) ?: return false
        if (own.filled || own.queued) return false
        return CastStripModel.shownSlot(bar, i, fight, party)?.filled != true
    }

    /** slot [i] can be lifted: the add-on takes edits, its own thing is set, not waiting, and it is what shows there now */
    fun liftable(bar: CastStripModel.Bar?, i: Int, fight: Boolean = false, party: Boolean = false): Boolean {
        if (!editable(bar)) return false
        val own = bar!!.slots.getOrNull(i) ?: return false
        return own.filled && !own.queued && CastStripModel.shownLayer(bar, i, fight, party) == null
    }

    /** a tap on slot [i]: its cast when it has a cell (in a fight too), else a + tap: the chooser, or the hint in a fight */
    fun tap(bar: CastStripModel.Bar?, i: Int, fight: Boolean, party: Boolean, locked: Boolean): Act = when {
        CastStripModel.tapCell(bar, i, fight, party) != null -> Act.Cast(i)
        plus(bar, i, fight, party) -> if (locked) Act.Fight else Act.Add(i)
        else -> Act.None
    }

    /** a lifted slot [from] let go over [to] (-1 = off the bar) */
    fun drop(from: Int, to: Int): Act = when {
        from !in 0 until CastStripModel.SLOTS -> Act.None
        to < 0 -> Act.Remove(from)
        to == from || to >= CastStripModel.SLOTS -> Act.None
        else -> Act.Move(from, to)
    }

    /** the taps that send [a] to the add-on (Book b100); null = nothing to send */
    fun cells(a: Act): List<Pair<String, Int>>? {
        val (from, to) = when (a) {
            is Act.Move -> a.from to TO0 + a.to + 1
            is Act.Remove -> a.from to TO0
            else -> return null
        }
        if (from !in 0 until CastStripModel.SLOTS) return null
        val p = CastStripModel.PADTAB
        return PadMapModel.page4(P4_EDIT) + listOf(p to from + 1, p to to)       // Book b86's fourth page (PadMapModel's other P4_ codes)
    }

    /** the bar as it will be once the add-on has [a] (shown at the drop, ActionBar cbApply's own rule): a swap / move of the own slots,
     *  or the slot emptied; the moved slots keep no cell until the document says (nothing is tapped meanwhile) */
    fun preview(bar: CastStripModel.Bar, a: Act): CastStripModel.Bar {
        val s = bar.slots.toMutableList()
        fun at(i: Int, from: CastStripModel.Slot?) =
            from?.copy(index = i, cell = null) ?: CastStripModel.Slot(i, null, null, null, false)
        when (a) {
            is Act.Move -> {
                val x = s.getOrNull(a.from) ?: return bar; val y = s.getOrNull(a.to) ?: return bar
                if (!x.filled) return bar
                s[a.to] = at(a.to, x); s[a.from] = at(a.from, y.takeIf { it.filled })
            }
            is Act.Remove -> { if (s.getOrNull(a.from)?.filled != true) return bar; s[a.from] = at(a.from, null) }
            else -> return bar
        }
        return bar.copy(slots = s)
    }

    /** the slot a lifted one lands on at [x], [y] in a bar [bw] x [bh] scrolled [scroll]: the nearest slot in view while the finger is
     *  on the bar (with [OFF_SLACK]), -1 = off the bar */
    fun dropAt(side: CastStripModel.Side, x: Float, y: Float, bw: Float, bh: Float, scroll: Float): Int {
        if (offBar(x, y, bw, bh)) return -1
        val (wl, wr) = CastStripModel.window(bw)
        val xi = x.coerceIn(wl, wr)
        return CastStripModel.inView(side, bw, bh, scroll).minByOrNull { i ->
            val b = CastStripModel.slotBox(side, i, bw, bh, scroll); kotlin.math.abs((b.l + b.r) / 2f - xi)
        } ?: -1
    }

    /** the same on a 2 x 2 cluster ([half]: its four slots) */
    fun gridDropAt(half: Int, x: Float, y: Float, bw: Float, bh: Float): Int {
        if (offBar(x, y, bw, bh)) return -1
        return CastStripModel.gridSlots(half).minByOrNull { i ->
            val b = CastStripModel.gridBox(half, i, bw, bh); kotlin.math.hypot((b.l + b.r) / 2f - x, (b.t + b.b) / 2f - y)
        } ?: -1
    }

    /** the finger is off the bar's box (more than [OFF_SLACK] outside it) */
    fun offBar(x: Float, y: Float, bw: Float, bh: Float): Boolean =
        x < -OFF_SLACK || x > bw + OFF_SLACK || y < -OFF_SLACK || y > bh + OFF_SLACK

    /** a scrolling strip under a lifted slot at [x] for [dtMs]: the scroll's change (px; - = toward slot 1), faster nearer the edge;
     *  0 off the edges, on a bar that does not scroll, or off the bar's height ([onBar]) */
    fun edgeScroll(side: CastStripModel.Side, bw: Float, x: Float, dtMs: Float, onBar: Boolean = true): Float {
        if (!onBar || !CastStripModel.scrolls(side) || dtMs <= 0f) return 0f
        val (wl, wr) = CastStripModel.window(bw)
        val k = when {
            x < wl + EDGE_W -> -((wl + EDGE_W - x) / EDGE_W).coerceIn(0f, 1f)
            x > wr - EDGE_W -> ((x - (wr - EDGE_W)) / EDGE_W).coerceIn(0f, 1f)
            else -> 0f
        }
        return k * EDGE_SPEED * dtMs.coerceAtMost(64f)
    }

    /** the add-on's `castbarack` ends Home's + : a put ([op]) taken ([ok]) on the very slot ([s], 1-8) the + opened the chooser for
     *  ([want]; 0 = none), on the out-of-combat bar (not a layer's: [layer]) - Home comes back */
    fun addDone(want: Int, op: String?, ok: Boolean, s: Int, layer: Boolean): Boolean =
        want in 1..CastStripModel.SLOTS && op == "put" && ok && s == want && !layer

    /** the hint's alpha [ms] after it was asked (0 once gone) */
    fun hintAlpha(ms: Long): Float = when {
        ms < 0 || ms >= HINT_MS -> 0f
        ms < HINT_IN_MS -> ms / HINT_IN_MS.toFloat()
        ms < HINT_MS - HINT_OUT_MS -> 1f
        else -> (HINT_MS - ms) / HINT_OUT_MS.toFloat()
    }

    /**
     * ONE FINGER ON THE BAR: a press on a slot ([down]) becomes a TAP (let go where it was), a SCROLL (moved past the tap slop before
     * the hold: the strip's own drag, as before), or - held [HOLD_MS] without moving on a slot that can be lifted ([hold]) - a LIFT that
     * follows the finger to its drop ([up]). In a fight ([hold] with locked) the slot is not lifted; a drag after that hold is the hint
     * (once) and the tap is still the tap.
     */
    class Gesture {
        enum class Phase { IDLE, PRESS, SCROLL, LIFT }
        enum class Move { NONE, SCROLL, HINT, DRAG }
        enum class Up { NONE, TAP, DROP }

        var phase = Phase.IDLE
            private set
        /** the slot pressed / lifted (-1 none) */
        var slot = -1
            private set
        private var at = 0L
        /** held long enough on a liftable slot in a fight: a drag now asks for the hint */
        private var heldLocked = false

        fun down(slot: Int, t: Long) { phase = Phase.PRESS; this.slot = slot; at = t; heldLocked = false }

        /** the hold's moment at [t]: true = the slot lifts now ([liftable] it, not [locked]) */
        fun hold(t: Long, liftable: Boolean, locked: Boolean): Boolean {
            if (phase != Phase.PRESS || slot < 0 || t - at < HOLD_MS || !liftable) return false
            if (locked) { heldLocked = true; return false }
            phase = Phase.LIFT
            return true
        }

        /** the finger moved [dx], [dy] since the press */
        fun move(dx: Float, dy: Float): Move = when (phase) {
            Phase.LIFT -> Move.DRAG
            Phase.PRESS -> if (CastStripModel.leftTap(dx, dy)) {
                phase = Phase.SCROLL
                if (heldLocked) { heldLocked = false; Move.HINT } else Move.SCROLL
            } else Move.NONE
            Phase.SCROLL -> Move.SCROLL
            Phase.IDLE -> Move.NONE
        }

        /** the finger let go: TAP (pressed, never moved off), DROP (a lifted slot), NONE; the gesture ends */
        fun up(): Up {
            val r = when (phase) { Phase.PRESS -> Up.TAP; Phase.LIFT -> Up.DROP; else -> Up.NONE }
            cancel()
            return r
        }

        fun cancel() { phase = Phase.IDLE; heldLocked = false }

        val lifted: Boolean get() = phase == Phase.LIFT
    }
}
