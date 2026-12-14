package com.jrees.wowcompanion

/**
 * HOLD TO CAST, ROUND 1533: THE FIRE AT THE THRESHOLD (PadMap m199; the user on test 1532, 2026-11-25: "I also want this to cast right
 * when the hold bar is filled, not when its released"). Pure: the clock is the caller's (uptime ms), nothing of Android's.
 *
 * WHY THE APP: the add-on cannot cast on one of the game's 0.2 s looks - a look is the state driver's own OnUpdate, its snippet may set
 * attributes but has no clock and no cast, and a held key sends the game no new edge. The only edges that can cast are the key's own down
 * and up; the down is spent on the keep (the router's PRE snippet keeps the press), so the hold casts on the up. To cast when the ring
 * fills the game has to see the up THEN: every press the game sees is already the launcher's own write of the controller's state, so at
 * the fire point the launcher writes that button as up (the [forcedMask] over player 1's writes, WinHandler) while it is still held, and
 * the router's release path runs the hold text in the secure click exactly as in 1532. Letting go afterwards changes nothing the game
 * sees. Every key-down, every release before the fire point and every button without a kept press is written in the same call, as made.
 *
 * ONLY A PRESS THE ADD-ON SAYS IT KEPT: the router's post-click sends `facecast { hk = "keep", key, pos, lay, need }` for a kept key-down
 * ([keep]); any other word for that position closes it ([closed]). No word by [fireAt] + [KEEP_LATE_MS]: nothing is touched (the release
 * decides, as 1532). An add-on before m199 sends no keep word: nothing is ever touched.
 *
 * THE FIRE POINT [fireMs]: F(n, f) = n x (200 + f) + f + 10 ms - the n-th look comes no later than the keep + n x (200 + f) (the
 * throttle resets at each look, which runs on the first frame past it; events only bring looks earlier), and the up must not be read in
 * the frame of the n-th look (input is handled before OnUpdate: that read counts n - 1, the tap). n = the hold clock's real need (the
 * add-on's `cn`, its wc-hn, not the stored wish), f = the game's longest recent frame (the add-on's `ft`, 25 when unknown), frozen at
 * the press; [bump] (+34 ms per SHORT fire, up to +102) for the rest of the session.
 *
 * Controls (never B): A, X, Y and the D-pad's four, keyed by the keep word's game key (PAD1 / PAD3 / PAD4 / PADDUP ...; else its
 * position). The mask: bits 0 / 2 / 3 = GamepadState.buttons' A / X / Y, bits 4..7 = dpad[0..3] (up, right, down, left) of its own -
 * never bits 1 (B), 4..15 of the buttons (the shoulders, Select, Start, the sticks, L2 / R2), the axes or the sticks.
 *
 * THE RING AND THE CAST AGREE (fix/hold-tweaks, 1535; the user on test 1533, 2026-11-26: "The hold to cast is triggering when
 * releasing before the hold completes. The normal hold time to cast should be about half what it currently is"): the router decides
 * at the up by the clock's looks, and the game's state driver may look in the very frame of the keep (its 0.2 s throttle is the
 * game's own, never reset by a press), so its need-th look comes anywhere from (n - 1) x 0.2 s to F after the press - a release the
 * launcher passed at once in that window ran the hold while the ring (filling to F) was not full. The ring is now full at [ringMs]
 * R(n, f) = (n - 1) x 200 - f - 10 ms, before the earliest need-th look (a frame and 10 ms of the launcher's and the game's clocks
 * between): a release before R is ALWAYS the tap; a KEPT press let go from R on is held down for the game ([WITHHELD], [keptMask])
 * to its fire point and let go there - the hold casts, as when held on. A press let go from R before its keep word came waits for
 * it the same way ([LATE], only where the add-on keeps presses now: [mayKeep]); no word by F + [KEEP_LATE_MS]: its up as it is.
 * Normal: the ring full at 0.37 s (was 0.68), the hold cast at F as before.
 *
 * THE FIRE'S MARK (fix/hold-tweaks; the user's pick "Cast at the fill", PadMap m204): the router cannot tell the launcher's up from the
 * player's by itself (no clock in secure code), so the launcher says it in the pad state: a code on a FREE trigger's analog axis (below
 * the game's trigger button; [markCode], written by WinHandler.holdOut): 3 while an A / X / Y / D-pad press is held (armed), 6 + the
 * control in the write that lets a kept press go at its fire ([MARK_MS] long). The router runs the hold on its own control's code or
 * on its looks. A keep word with `mk` (the router saw the armed code with the key-down) fires at the ring's full point R, not F; no
 * free trigger at R (LT + RT held): no code can go, the fire waits for F (the looks decide there); [markOff] (a marked fire the router
 * answered with the tap: the code does not reach it) ends R fires for the session.
 *
 * ANDROID'S CANCELLED UP ([cancelUp]; the int/1533 review, single screen mode): a touch on the other screen moves Android's keys to the
 * window there (Android's launcher: its own window can take them), and the launcher's activity gets a FLAG_CANCELED up for every key
 * still held (a joystick ACTION_CANCEL for the hat) while the finger is still on the button. A CONFIRMED press is then KEPT: its down
 * stays the game's ([keptMask], over the controller's state) to its fire point and is let go there - the hold casts at the fill, as held;
 * its physical state is up from the cancel, so the first press after the keys come back is a clean edge. Anything else: an up as made.
 */
class HoldRelease {
    companion object {
        const val TICK_MS = 200L
        const val JITTER_MS = 10L
        /** the game's longest frame when the add-on has not said it (40 fps) */
        const val FT_UNKNOWN = 25
        /** a keep word may come this long after the fire point and still fire (a slow log flush) */
        const val KEEP_LATE_MS = 300L
        /** fix/hold-safety (test 1640: A dead after its double tap - kept / forced for the game with nothing to let it go): no control
         *  stays down for the game, physically up, longer than this; then its up goes as it is (and the log says so) */
        const val KEPT_MAX_MS = 2500L
        private val NAMES = arrayOf("A", "X", "Y", "Up", "Right", "Down", "Left", "B")
        private val STATES = arrayOf("idle", "held", "confirmed", "forced", "gave-up", "kept", "withheld", "late", "dt-held", "dt-wait", "dp-down", "dt-second")
        fun stateName(s: Int): String = STATES.getOrElse(s) { s.toString() }
        const val BUMP_STEP_MS = 34L
        const val BUMP_MAX_MS = 102L
        const val NEVER = Long.MAX_VALUE
        /** fix/hold-tweaks: the fire's code stays in the pad state this long (the game's next read of it carries it with the up) */
        const val MARK_MS = 120L
        /** the armed code (a press held) */
        const val MARK_ARMED = 3
        /** the fire code of control [ctl]: 6 + it */
        fun markOf(ctl: Int): Int = 6 + ctl

        const val A = 0; const val X = 1; const val Y = 2; const val UP = 3; const val RIGHT = 4; const val DOWN = 5; const val LEFT = 6
        /** PadMap m232 B BOUND: B is a control too (its fire code 13) - the add-on keeps its press only while it is bound (a fight's
         *  layer, Party mode), the holdmap's bare:7; every other B press is never kept ([mayKeep]) */
        const val B = 7
        const val CTLS = 8

        const val IDLE = 0; const val HELD = 1; const val CONFIRMED = 2; const val FORCED = 3; const val GAVE_UP = 4
        /** a CONFIRMED press whose up Android cancelled ([cancelUp]): down for the game to its fire point ([keptMask]), physically up */
        const val KEPT = 5
        /** fix/hold-tweaks: a CONFIRMED press let go after its ring filled: down for the game to its fire point (the hold casts there) */
        const val WITHHELD = 6
        /** fix/hold-tweaks: a HELD press let go after its ring filled before its keep word: down for the game until the word comes
         *  ([WITHHELD] then) or its grace ends (its up as it is) */
        const val LATE = 7
        /** feat/button-modes: a double tap's press with the main on the release, held (the router keeps it; no fire at a fill) */
        const val DT_HELD = 8
        /** feat/button-modes: its release, held back for the game for the place's window (a second press: the second action) */
        const val DT_WAIT = 9
        /** feat/button-modes: a double tap's press with the main on the press (the router acts on it), held */
        const val DP_DOWN = 10
        /** feat/button-modes: the second press of a double tap with the main on the release: up for the game until its own up (the
         *  first press's up went with the code at its down) */
        const val DT_SECOND = 11
        /** feat/button-modes: the double tap's window when nothing says one */
        const val DW_DEFAULT = 300L

        /** the fire point after the press (ms): [n] the hold clock's looks, [ft] the game's longest frame (null: unknown) */
        fun fireMs(n: Int, ft: Int?): Long { val f = (ft?.takeIf { it > 0 } ?: FT_UNKNOWN).toLong(); return n * (TICK_MS + f) + f + JITTER_MS }

        /** fix/hold-tweaks: THE RING'S FULL POINT after the press (ms): before the earliest moment the router can count its [n]-th look
         *  ((n - 1) x 200: a look may come in the keep's own frame), less the game's frame [ft] (null: unknown) and 10 ms - a release
         *  before it is always the tap */
        fun ringMs(n: Int, ft: Int?): Long {
            val f = (ft?.takeIf { it > 0 } ?: FT_UNKNOWN).toLong()
            return ((n - 1) * TICK_MS - f - JITTER_MS).coerceAtLeast(0L)
        }

        /** the game's key -> the control, -1 for none (m232: PAD2 = B, kept only while bound) */
        fun ctlOfKey(key: String?): Int = when (key) {
            "PAD1" -> A; "PAD2" -> B; "PAD3" -> X; "PAD4" -> Y
            "PADDUP" -> UP; "PADDRIGHT" -> RIGHT; "PADDDOWN" -> DOWN; "PADDLEFT" -> LEFT
            else -> -1
        }
        /** the router's position (1 left, 2 up, 3 right, 4 down, 5 X, 6 Y, 8 A; 7 = B: never) -> the control, -1 for none */
        fun ctlOfPos(pos: Int): Int = when (pos) { 1 -> LEFT; 2 -> UP; 3 -> RIGHT; 4 -> DOWN; 5 -> X; 6 -> Y; 7 -> B; 8 -> A; else -> -1 }
        /** the control -> the router's position, 0 for none */
        fun posOfCtl(ctl: Int): Int = when (ctl) { LEFT -> 1; UP -> 2; RIGHT -> 3; DOWN -> 4; X -> 5; Y -> 6; B -> 7; A -> 8; else -> 0 }
        /** the control's mask bit */
        fun bitOf(ctl: Int): Int = when (ctl) {
            A -> 1; B -> 1 shl 1; X -> 1 shl 2; Y -> 1 shl 3; UP -> 1 shl 4; RIGHT -> 1 shl 5; DOWN -> 1 shl 6; LEFT -> 1 shl 7; else -> 0
        }
        /** the mask's buttons part (A / B / X / Y; m232: B's bit 1) */
        const val BUTTON_BITS = 0x0F

        /** GamepadState.buttons as the game gets it under [mask]: A / X / Y up where forced, down where [kept], every other bit as it is
         *  (WinHandler.holdOut writes the same) */
        fun outButtons(buttons: Int, mask: Int, kept: Int = 0): Int = (buttons or (kept and BUTTON_BITS)) and (mask and BUTTON_BITS).inv()
        /** dpad[i] (0 up, 1 right, 2 down, 3 left) as the game gets it under [mask] (forced up) and [kept] (kept down) */
        fun outDpad(i: Int, v: Boolean, mask: Int, kept: Int = 0): Boolean =
            (v || (kept and (1 shl (4 + i))) != 0) && (mask and (1 shl (4 + i))) == 0
        /** a control's physical state in an input: [buttons] GamepadState's, [dpad] up / right / down / left */
        fun isDown(ctl: Int, buttons: Int, dpad: BooleanArray): Boolean = when (ctl) {
            A -> buttons and 1 != 0; B -> buttons and (1 shl 1) != 0; X -> buttons and (1 shl 2) != 0; Y -> buttons and (1 shl 3) != 0
            UP -> dpad[0]; RIGHT -> dpad[1]; DOWN -> dpad[2]; LEFT -> dpad[3]; else -> false
        }
    }

    /**
     * BUTTON MODES (feat/button-modes, PadMap m226; the user, 2026-12-06: "I want to set eat main button to trigger on tap or release
     * like with the jump, I want an option to change hold to cast to be double tap to cast and then a option to set the hold or double
     * tap gap time"): a place's own settings as the holdmap's `md` says them - [press] its main on the press, [dbl] its second action on
     * a double tap (else the hold), [windowMs] the double tap's window, [need] its own hold looks (null = the clock's).
     *
     * DOUBLE TAP, MAIN ON THE RELEASE: the router keeps the press (no clock); its release is held back for the game ([DT_WAIT],
     * [keptMask]) for the window - no second press by then: the up goes as it is (the main at the router); a second press inside it: the
     * up goes AT ONCE with this control's code (6 + it, [markCode]: the router runs the second action) and that second press is up for
     * the game until its own up ([DT_SECOND]) - one action, never both. No free trigger for the code (LT + RT held): the two presses are
     * one long press for the game (the main, once).
     * DOUBLE TAP, MAIN ON THE PRESS: nothing held back (the router acts on each press); a press inside the window after a first press's
     * up carries the code with its down (the router runs the second action instead of the main); the press after a double is a first
     * press again. The code ends with that press's up: it never reaches a later press.
     */
    data class PlaceMode(val press: Boolean, val dbl: Boolean, val windowMs: Long = DW_DEFAULT, val need: Int? = null)

    private val st = IntArray(CTLS)
    private val t0 = LongArray(CTLS)
    private val fireAt = LongArray(CTLS) { NEVER }
    /** fix/hold-tweaks: each press's ring full point (frozen at its down) */
    private val ringAt = LongArray(CTLS) { NEVER }
    /** fix/hold-tweaks: each press's F (+ the bump), and whether its fire goes at R with the code (the keep word's mk) */
    private val fullAt = LongArray(CTLS) { NEVER }
    private val markOk = BooleanArray(CTLS)
    /** m206: the ring's fill told for this press ([onFill]: the casting look at once) */
    private val fillSaid = BooleanArray(CTLS)
    private var markCtl = -1
    private var markUntil = Long.MIN_VALUE
    /** the last fire carried the code (HoldCast: a tap answering it ends R fires, [markOff]) */
    var lastMarked = false
        private set
    private val cnAt = IntArray(CTLS)
    /** feat/button-modes: the press's need is the place's own (Settings' changing leaves it) */
    private val ownNeed = BooleanArray(CTLS)
    /** feat/button-modes: each double tap press's window, its release's end of it, a press-main first press's up, a coded press */
    private val dtW = LongArray(CTLS) { DW_DEFAULT }
    private val dtUntil = LongArray(CTLS) { NEVER }
    private val dpUp = LongArray(CTLS) { Long.MIN_VALUE }
    private val dpSec = BooleanArray(CTLS)
    /** feat/button-modes: the control whose double tap code is in the writes now (until its press's up), -1 none */
    private var dblCtl = -1
    /** feat/button-modes: a held-back release started a window (HoldCast schedules [nextAt] after the write) */
    private var timerWish = false
    /** the keep word's position and layer (0 none, 1 LT, 2 RT, 3 LT + RT) of the press on each control */
    private val kpos = IntArray(CTLS)
    private val klay = IntArray(CTLS)

    /** the hold clock's looks as the add-on says them (`cn`); null = unknown (never an early fire) */
    var cn: Int? = null
        @Synchronized set(v) {
            field = v?.takeIf { it in 2..4 }
            // a need that changed while a press is held: that press's early release is off (the release decides; a KEPT press's up
            // is still let go at its fire point: it came already)
            for (c in 0 until CTLS) if ((st[c] == HELD || st[c] == CONFIRMED) && !ownNeed[c] && cnAt[c] != (field ?: -1)) giveUp(c)
        }
    /** m206: the add-on says its clock's looks ([look] / [ready]): the ring and the fire are the game's - no early full point R, no
     *  marked fire; a press fires at its need-th look's word (F the backstop) */
    @Volatile var looksSaid = false
    /** the game's longest recent frame (ms) as the add-on says it (`ft`); null = unknown */
    @Volatile var ft: Int? = null
    /** the session's correction after a SHORT fire (ms) */
    var bump = 0L
        private set
    /** [bump] in [BUMP_STEP_MS] steps (0-3): what the add-on's fire point is told (PadMapModel.bumpCells) */
    val bumpSteps: Int get() = (bump / BUMP_STEP_MS).toInt().coerceIn(0, (BUMP_MAX_MS / BUMP_STEP_MS).toInt())
    /** the gates (true = open): read at the fire moment; closed = no early release, the release decides */
    var gatesOpen: () -> Boolean = { true }
    /** fix/hold-tweaks: the add-on keeps a press of this control now on some layer (HoldCast: the holdmap) - a press let go after its
     *  ring filled before its keep word waits for the word only then */
    var mayKeep: (Int) -> Boolean = { true }
    /** fix/hold-tweaks: a trigger is free for the code now (its analog value under the game's button: HoldCast, the launcher's last write) */
    var trigFree: () -> Boolean = { true }
    /** fix/hold-tweaks: the code does not reach the router this session (a marked fire answered with the tap): fires at F only */
    @Volatile var markOff = false
    /** a hold fired at (game position, its layer): the picture's takeover */
    var onFire: ((Int, Int) -> Unit)? = null
    /** m206: a kept press's ring filled while held (game position, its layer): the casting look at once, before the fire */
    var onFill: ((Int, Int) -> Unit)? = null
    /** feat/button-modes: the place's own settings for a press of a control now (HoldCast: the holdmap's md on the layer held), null =
     *  none (the press as before: nothing new is looked at) */
    var modeOf: (Int) -> PlaceMode? = { null }
    /** feat/button-modes: the layer held now (0..3), for a double tap's picture when no keep word said it */
    var layNow: () -> Int = { 0 }
    /** feat/button-modes: a double tap's second action went (game position, its layer): the picture's takeover */
    var onDouble: ((Int, Int) -> Unit)? = null
    private var paused = false

    /** the controls forced up now (read on every write: volatile, read once per write) */
    @Volatile var forcedMask = 0
        private set
    /** the controls whose down the game keeps although their up came, cancelled ([KEPT]; the same bits as [forcedMask]) */
    @Volatile var keptMask = 0
        private set

    @Synchronized fun state(ctl: Int): Int = st.getOrElse(ctl) { IDLE }
    @Synchronized fun fireAtOf(ctl: Int): Long = fireAt.getOrElse(ctl) { NEVER }

    /** the control [ctl] went down / up at [now] (the write that carries it follows at once) */
    @Synchronized fun edge(ctl: Int, down: Boolean, now: Long) {
        if (ctl !in 0 until CTLS) return
        phys[ctl] = down
        val s0 = st[ctl]; val k0 = keptMask; val f0 = forcedMask
        edgeBody(ctl, down, now)
        // fix/hold-safety: a control physically up is never forced up for the game any more (nothing left to hide)
        if (!down && (forcedMask and bitOf(ctl)) != 0) { unforce(ctl); say("$ctl up: its forced bit dropped (${stateName(st[ctl])})", ctl) }
        if (k0 != 0 || f0 != 0 || keptMask != 0 || forcedMask != 0 || s0 >= GAVE_UP || st[ctl] >= GAVE_UP || modeOf(ctl) != null)
            say("${NAMES[ctl]} ${if (down) "down" else "up"} ${stateName(s0)}->${stateName(st[ctl])} kept=$keptMask forced=$forcedMask", ctl)
    }
    /** fix/hold-safety: the log's line for a control (the 1640 dead A: what held it) */
    var trace: ((String) -> Unit)? = null
    private fun say(l: String, ctl: Int) { trace?.invoke("hr " + l.replaceFirst(Regex("^$ctl "), NAMES[ctl] + " ")) }
    /** fix/hold-safety: each control's physical state, and when its kept bit went on */
    private val phys = BooleanArray(CTLS)
    private val keptSince = LongArray(CTLS) { NEVER }
    private fun holdBit(c: Int, now: Long) { keptMask = keptMask or bitOf(c); keptSince[c] = now; timerWish = true }

    private fun edgeBody(ctl: Int, down: Boolean, now: Long) {
        if (dblEdge(ctl, down, now)) return
        if (st[ctl] == KEPT || st[ctl] == WITHHELD || st[ctl] == LATE) {
            // the keys back and pressed again before the fire point: the same press for the game (it never saw an up), fired at its
            // point as a held one; an up here is nothing new (the physical up was the cancel / the release after the ring filled)
            if (down) { unkeep(ctl); st[ctl] = if (st[ctl] == LATE) HELD else CONFIRMED }
            return
        }
        if (down) {
            if (st[ctl] == FORCED) unforce(ctl)                          // an up we never saw: this is a new press, it passes at once
            st[ctl] = HELD; t0[ctl] = now; kpos[ctl] = 0; klay[ctl] = 0; markOk[ctl] = false; fillSaid[ctl] = false
            // feat/button-modes: a place's own hold time (else the clock's, as before)
            val own = placeNow?.need?.takeIf { it in 2..6 }
            placeNow = null
            ownNeed[ctl] = own != null
            val n = own ?: cn
            cnAt[ctl] = n ?: -1
            fireAt[ctl] = if (n == null || paused) NEVER else now + fireMs(n, ft) + bump
            ringAt[ctl] = if (n == null || paused) NEVER else if (looksSaid) fireAt[ctl] else now + ringMs(n, ft)
            fullAt[ctl] = fireAt[ctl]
        } else {
            if (st[ctl] == FORCED) unforce(ctl)                          // the physical up after the fire: nothing new for the game
            // fix/hold-tweaks: let go after the ring filled - down for the game to its fire point (the hold casts there, as held on)
            if (fireAt[ctl] != NEVER && now >= ringAt[ctl] && !paused && (st[ctl] == CONFIRMED || (st[ctl] == HELD && mayKeep(ctl))) &&
                gatesOpen()) {
                st[ctl] = if (st[ctl] == CONFIRMED) WITHHELD else LATE
                holdBit(ctl, now)
                return
            }
            st[ctl] = IDLE; fireAt[ctl] = NEVER
        }
    }

    /** feat/button-modes: the place's settings read at this down edge (for the plain path's own need) */
    private var placeNow: PlaceMode? = null
    /** feat/button-modes: the place's settings for a press now - the gates read only for a place that has some (no cost for the rest) */
    private fun placeFor(c: Int): PlaceMode? {
        val m = modeOf(c) ?: return null
        return if (paused || !gatesOpen()) null else m
    }

    /** feat/button-modes: the double tap's edges; true = handled (else the edge goes on as before) */
    private fun dblEdge(c: Int, down: Boolean, now: Long): Boolean {
        when (st[c]) {
            DT_WAIT -> {
                if (!down) return true                                   // (physically up already)
                unkeep(c)
                if (trigFree()) {
                    // the second press inside the window: the first press's up goes now with this control's code - the second action
                    st[c] = DT_SECOND; forcedMask = forcedMask or bitOf(c); dblCtl = c; dtUntil[c] = NEVER
                    onDouble?.invoke(kpos[c].takeIf { it > 0 } ?: posOfCtl(c), klay[c])
                } else { st[c] = GAVE_UP; fireAt[c] = NEVER; dtUntil[c] = NEVER }   // no code can go: one long press (the main, once)
                return true
            }
            DT_SECOND -> {
                unforce(c); if (dblCtl == c) dblCtl = -1
                st[c] = IDLE
                if (!down) return true                                   // its own up: nothing for the game (it never saw that press)
            }
            DP_DOWN -> if (!down) {
                st[c] = IDLE
                if (dpSec[c]) { dpSec[c] = false; if (dblCtl == c) dblCtl = -1 } else dpUp[c] = now
                return true
            } else { dpSec[c] = false; if (dblCtl == c) dblCtl = -1 }
            DT_HELD -> if (!down) {
                // the release: held back for the game for the window (gates closed / away: as it is - the main)
                if (paused || !gatesOpen()) { st[c] = IDLE; return true }
                st[c] = DT_WAIT; dtUntil[c] = now + dtW[c]; holdBit(c, now)
                return true
            }
        }
        placeNow = null
        if (!down || st[c] == KEPT || st[c] == WITHHELD || st[c] == LATE) return false   // (a kept press pressed again: the same press)
        val m = placeFor(c)
        placeNow = m
        if (m == null || !m.dbl) { dpUp[c] = Long.MIN_VALUE; return false }
        placeNow = null
        if (st[c] == FORCED) unforce(c)
        t0[c] = now; kpos[c] = 0; klay[c] = 0; markOk[c] = false; fillSaid[c] = false; ownNeed[c] = false
        fireAt[c] = NEVER; ringAt[c] = NEVER; fullAt[c] = NEVER
        dtW[c] = m.windowMs
        // fix/dt-addon-clock (PadMap m234; 1637 "Double tap still isnt working": the code on a trigger's axis never reached the game,
        // every read "L9:0/R10:0/c-"): the router times the double tap itself in its hold clock's looks, so BOTH mains (On press and
        // On release) are passed as they are - nothing held back, nothing forced up, no code. This only draws the double's picture
        // (the user's pick 2026-12-10 "Both actions": the first press's main, then the second action)
        st[c] = DP_DOWN
        val up = dpUp[c]
        dpUp[c] = Long.MIN_VALUE
        if (up != Long.MIN_VALUE && now - up in 0..m.windowMs) {
            dpSec[c] = true
            onDouble?.invoke(posOfCtl(c), layNow().coerceIn(0, 3))
        }
        return true
    }
    /** feat/button-modes: a held-back release started its window since the last ask (HoldCast schedules then) */
    @Synchronized fun takeTimerWish(): Boolean { val w = timerWish; timerWish = false; return w }

    /** the add-on kept a press (its keep word: [key] the game's key, else [pos]; [lay] 0..3; [need] its clock's looks): true when
     *  that press is now CONFIRMED (the caller schedules [nextAt]) */
    @Synchronized fun keep(key: String?, pos: Int, lay: Int, need: Int?, now: Long, mk: Boolean = false,
                           dt: Boolean = false, dw: Int? = null, own: Boolean = false): Boolean {
        // m232 B BOUND: B is kept only bare (its binding's tap, its hold Back), never a double tap; any other B: never
        if ((key == "PAD2" || pos == 7) && (lay != 0 || dt)) return false
        val ctl = ctlOfKey(key).takeIf { it >= 0 } ?: (if (key.isNullOrEmpty()) ctlOfPos(pos) else -1)
        if (ctl < 0) return false
        say("${NAMES[ctl]} keep word pos=$pos lay=$lay need=$need dt=$dt in ${stateName(st[ctl])}", ctl)
        // feat/button-modes: the router's word decides what the press is (its settings may be newer than our map)
        val w = dw?.takeIf { it in 100..2000 }?.toLong()
        when (st[ctl]) {
            DT_HELD -> {
                if (!dt) { giveUp(ctl); return false }                   // kept as a hold now: the release decides (no early fire)
                kpos[ctl] = pos; klay[ctl] = lay.coerceIn(0, 3); if (w != null) dtW[ctl] = w
                return false
            }
            DT_WAIT -> {
                if (!dt) { dtUntil[ctl] = now; return true }             // not a double tap: its release now (the router decides)
                kpos[ctl] = pos; klay[ctl] = lay.coerceIn(0, 3)
                return false
            }
            HELD, LATE -> if (dt) {
                // a double tap's keep for a press our map did not know: fix/dt-addon-clock - the router times it, so the press goes as
                // it is (no fire at a fill, nothing held back)
                ringAt[ctl] = NEVER; fullAt[ctl] = NEVER; markOk[ctl] = false
                if (st[ctl] == LATE) { letGo(ctl); return true }
                giveUp(ctl)
                return false
            }
        }
        if (st[ctl] != HELD && st[ctl] != LATE) return false
        val late = st[ctl] == LATE
        // feat/button-modes: the place's own hold time for this press (the router's word): its fire point from it
        if (own && need != null && need in 2..6 && need != cnAt[ctl] && fireAt[ctl] != NEVER) {
            cnAt[ctl] = need; ownNeed[ctl] = true
            fireAt[ctl] = t0[ctl] + fireMs(need, ft) + bump
            ringAt[ctl] = if (looksSaid) fireAt[ctl] else t0[ctl] + ringMs(need, ft)
            fullAt[ctl] = fireAt[ctl]
        }
        // (a LATE press that is not this word's: its up for the game now - true, the caller sends the state again)
        if (need != null && need != cnAt[ctl]) { if (late) letGo(ctl) else giveUp(ctl); return late }
        if (fireAt[ctl] == NEVER || now > fireAt[ctl] + KEEP_LATE_MS) { if (late) letGo(ctl) else giveUp(ctl); return late }
        st[ctl] = if (late) WITHHELD else CONFIRMED; kpos[ctl] = pos; klay[ctl] = lay.coerceIn(0, 3)
        // fix/hold-tweaks: the router saw the armed code - this press fires at its ring's full point, with its own code
        if (mk && !markOff && !looksSaid && ringAt[ctl] != NEVER) { markOk[ctl] = true; fireAt[ctl] = ringAt[ctl] }
        return true
    }

    /**
     * Android cancelled the up of [ctl] at [now] (the keys moved to another screen's window while it was held): a CONFIRMED press is
     * [KEPT] - down for the game to its fire point, let go there ([due]); any other state is an up as [edge] (a press that was not kept
     * passes at once, as 1532; a FORCED one was up for the game already). The caller writes the state at once, as for every edge
     */
    @Synchronized fun cancelUp(ctl: Int, now: Long) {
        if (ctl !in 0 until CTLS) return
        if (st[ctl] != CONFIRMED) { edge(ctl, false, now); return }
        phys[ctl] = false
        st[ctl] = KEPT
        holdBit(ctl, now)
        say("${NAMES[ctl]} up cancelled: kept for the game", ctl)
    }

    /**
     * The int/1533 review, round 2: the player's REAL release of [ctl] (not Android's cancel) reached the launcher while the controller
     * already read it up - its up came cancelled, the keys came back, and the player let go before the fill. Android hands that up to
     * the game's window although its down was cancelled (InputDispatcher lets an inconsistent key up through), but it changes no state,
     * so no edge says it. A [KEPT] press is let go now: a release before the fill, the router runs the tap, as in normal play. Anything
     * else: nothing (a held press's own up is its edge; a fired one is up for the game already). True = the output changed (send again)
     */
    @Synchronized fun realUp(ctl: Int): Boolean {
        if (ctl !in 0 until CTLS || st[ctl] != KEPT) return false
        letGo(ctl)
        return true
    }

    /** another word for position [pos] (a press that was not kept, an up, a kept press's release): a confirmed press there waits for
     *  its own keep word again (a stale keep of a quick tap before it is closed by that tap's own words); a KEPT one there is let go
     *  at once (its up came already). True = the output changed (send the state again) */
    @Synchronized fun closed(pos: Int, now: Long): Boolean {
        var changed = false
        for (c in 0 until CTLS) {
            if (st[c] == CONFIRMED && kpos[c] == pos) { st[c] = HELD; kpos[c] = 0 }
            else if (st[c] == WITHHELD && kpos[c] == pos) { st[c] = LATE; kpos[c] = 0 }
            else if (st[c] == KEPT && kpos[c] == pos) { letGo(c); changed = true }
        }
        return changed
    }

    /** the fires due at [now]; true = the output changed (send the state again) */
    @Synchronized fun due(now: Long): Boolean {
        var changed = false
        // fix/hold-safety: a control down for the game, physically up, past KEPT_MAX_MS: let go whatever its state says
        for (c in 0 until CTLS) if ((keptMask and bitOf(c)) != 0 && !phys[c] && keptSince[c] != NEVER && now - keptSince[c] >= KEPT_MAX_MS) {
            say("${NAMES[c]} safety: let go after ${now - keptSince[c]} ms kept (${stateName(st[c])})", c)
            letGo(c); keptSince[c] = NEVER; changed = true
        }
        for (c in 0 until CTLS) {
            when (st[c]) {
                CONFIRMED -> if (now < fireAt[c]) {
                    // m206: the ring full while held - the casting look now (the fire follows at the need-th look's word, or F)
                    if (!fillSaid[c] && now >= ringAt[c] && !paused && gatesOpen()) { fillSaid[c] = true; onFill?.invoke(kpos[c], klay[c]) }
                } else {
                    if (paused || !gatesOpen()) { giveUp(c); continue }
                    if (markOk[c] && !markReady(c)) continue                    // no free trigger: F, the looks decide there
                    st[c] = FORCED
                    forcedMask = forcedMask or bitOf(c)
                    changed = true
                    mark(c, now)
                    onFire?.invoke(kpos[c], klay[c])
                }
                HELD -> if (fireAt[c] != NEVER && now > fireAt[c] + KEEP_LATE_MS) giveUp(c)
                // its up came (cancelled): let go for the game at the fill - the fire (its picture) while the gates are open, else
                // just the up (never a down left behind)
                // fix/hold-tweaks: no keep word by its grace - its up as it is (the router's own decision)
                LATE -> if (fireAt[c] == NEVER || now > fireAt[c] + KEEP_LATE_MS) { letGo(c); changed = true }
                // feat/button-modes: the window passed with no second press: the held-back release goes as it is (the main)
                DT_WAIT -> if (now >= dtUntil[c]) { letGo(c); dtUntil[c] = NEVER; changed = true }
                KEPT, WITHHELD -> if (now >= fireAt[c]) {
                    val open = !paused && gatesOpen()
                    if (open && markOk[c] && !markReady(c)) continue
                    val p = kpos[c]; val l = klay[c]
                    if (open) mark(c, now) else markOk[c] = false
                    letGo(c)
                    changed = true
                    if (open) onFire?.invoke(p, l)
                }
            }
        }
        return changed
    }

    /** fix/hold-tweaks: a marked fire can go now (a trigger free for its code); else the press falls back to F without the code */
    private fun markReady(c: Int): Boolean {
        if (trigFree()) return true
        markOk[c] = false; fireAt[c] = fullAt[c]
        return false
    }
    /** the fire of [c] at [now]: its code in the writes for [MARK_MS] when it fires at R */
    private fun mark(c: Int, now: Long) {
        lastMarked = markOk[c]
        if (markOk[c]) { markCtl = c; markUntil = now + MARK_MS }
        markOk[c] = false
    }
    /** fix/hold-tweaks: THE CODE for the pad state at [now] (WinHandler.holdOut writes it on the free triggers): a fire's (6 + its
     *  control) for [MARK_MS], else 3 while an A / X / Y / D-pad press is held (armed), else 0 */
    @Synchronized fun markCode(now: Long): Int {
        if (dblCtl >= 0) return markOf(dblCtl)                           // feat/button-modes: a double tap's, until its press's up
        if (markCtl >= 0 && now < markUntil) return markOf(markCtl)
        for (c in 0 until CTLS) if (st[c] == HELD || st[c] == CONFIRMED) return MARK_ARMED
        return 0
    }

    /** the next moment [due] has work: a confirmed press's fire point */
    @Synchronized fun nextAt(): Long {
        var n = NEVER
        for (c in 0 until CTLS) {
            if ((st[c] == CONFIRMED || st[c] == KEPT || st[c] == WITHHELD) && fireAt[c] < n) n = fireAt[c]
            if (st[c] == DT_WAIT && dtUntil[c] < n) n = dtUntil[c]
            if (st[c] == LATE && fireAt[c] != NEVER && fireAt[c] + KEEP_LATE_MS + 1 < n) n = fireAt[c] + KEEP_LATE_MS + 1
            // fix/hold-safety: a kept bit's last moment
            if ((keptMask and bitOf(c)) != 0 && keptSince[c] != NEVER && keptSince[c] + KEPT_MAX_MS < n) n = keptSince[c] + KEPT_MAX_MS
        }
        return n
    }

    /**
     * THE FIRE AT THE LOOK (PadMap m206; the user on test 1536: "The immediate cast after the hold is delayed and feels like shit. It should
     * just happen"). Before it, a fire without the mark waited for F = n x (200 + f) + f + 10 ms - the need-th look's LATEST time - while
     * the ring was full at R = (n - 1) x 200 - f - 10, its earliest: F - R = 220 + (n + 2) x f, 756 ms (5.6 frames) at the Thor's 134 ms
     * frames - the ring ran 0.4 - 0.75 s ahead of the cast. The add-on now says its hold clock's looks as they happen: [look] at the
     * first one ([dtMs] after the keep: an add-on that says its looks) hands the ring to the game - no early full point any more (a
     * release before the need-th look is let go at once: the router's looks say tap), the ring's pace the need-th look's expected time
     * (the return, ms after the press); [ready] at the need-th look fills the ring and fires at once - the up goes in the next write,
     * the game reads it in its next frame and its looks already count the hold. The fill, the casting look and the cast: one moment.
     * fix/hold-ring-full (test 1668): the need-th look's word comes over the log (its flush, 0.15 s and more) - mostly after F, so the
     * fire waited for F and the ring (held at 94 % until then) never looked full. [look] now returns THE SURE POINT S ([sureMs]) and the
     * fire goes there (S <= F; S is at most n frames and 10 ms past the need-th look, so before its word whenever the log lags more): the ring fills to it.
     */
    @Synchronized fun look(key: String?, pos: Int, dtMs: Long, now: Long): Long? {
        // fix/hold-ring-full: B's press too (its ring only: B's own fire and release stay as they are)
        val b = key == "PAD2" || pos == 7
        val c = if (b) B else ctlFor(key, pos)
        if (c < 0 || st[c] !in setOf(HELD, CONFIRMED, WITHHELD, LATE) || ringAt[c] == NEVER) return null
        val n = cnAt[c].takeIf { it > 0 } ?: return null
        val s = sureMs(n, dtMs, fullAt[c] - t0[c])
        if (b) return s
        ringAt[c] = fullAt[c]
        // fix/hold-ring-full: the fire at S - the need-th look has surely come (S <= F: the cast never later than before)
        if (st[c] == CONFIRMED) markOk[c] = false
        fireAt[c] = minOf(fireAt[c], t0[c] + s)
        return s
    }
    /**
     * fix/hold-ring-full: THE SURE POINT S (ms after the press) from the first look's word - [dtMs] the game's own time from the keep (the
     * frame that read the down, no later than a frame f after the press) to the clock's first look; each later look comes on the first
     * frame past 0.2 s, so the need-th is no later than f + dt + (n - 1) x (200 + f) after the press, and an up the launcher writes 10 ms
     * past it is read after it (the frame of the look reads its input first): S = f + dt + (n - 1) x (200 + f) + 10 + the session's bump,
     * never past [cap] (F + the bump: dt is under 200 + f). F's own assumption (no frame longer than f), one look's phase less of slack.
     * Normal at 60 fps: 444 + dt (444 - 661 ms; F 678); at the Thor's 134 ms frames: 812 + dt (812 - 1146 ms; F 1146)
     */
    fun sureMs(n: Int, dtMs: Long, cap: Long): Long {
        val f = (ft?.takeIf { it > 0 } ?: FT_UNKNOWN).toLong()
        return (f + dtMs.coerceAtLeast(0L) + (n - 1) * (TICK_MS + f) + JITTER_MS + bump).coerceAtMost(cap)
    }
    /** the add-on's need-th look came for the press on [key] / [pos]: its fire now. True = a fire is due now */
    @Synchronized fun ready(key: String?, pos: Int, now: Long): Boolean {
        val c = ctlFor(key, pos)
        if (c < 0) return false
        if (st[c] != CONFIRMED && st[c] != WITHHELD && st[c] != KEPT) return false
        ringAt[c] = minOf(ringAt[c], now); fillSaid[c] = true
        if (fireAt[c] > now) fireAt[c] = now
        return true
    }
    private fun ctlFor(key: String?, pos: Int): Int {
        if (key == "PAD2" || pos == 7) return -1
        return ctlOfKey(key).takeIf { it >= 0 } ?: (if (key.isNullOrEmpty()) ctlOfPos(pos) else -1)
    }

    /** m206: the next ring fill of a confirmed press not yet told ([onFill], run by [due]) */
    @Synchronized fun nextFillAt(): Long {
        var n = NEVER
        for (c in 0 until CTLS) if (st[c] == CONFIRMED && !fillSaid[c] && ringAt[c] < fireAt[c] && ringAt[c] < n) n = ringAt[c]
        return n
    }
    /** the next moment [due] has work, the fills too */
    @Synchronized fun nextWorkAt(): Long = minOf(nextAt(), nextFillAt())

    /** the button at game position [pos] is forced up now (Home draws it as the game has it) */
    @Synchronized fun forcedPos(pos: Int): Boolean { for (c in 0 until CTLS) if (st[c] == FORCED && kpos[c] == pos) return true; return false }
    /** fix/hold-tweaks: the press at game position [pos] was let go after its ring filled and waits for its fire point (the ring
     *  stays full on the bottom screen until the fire) */
    @Synchronized fun waitsPos(pos: Int): Boolean {
        for (c in 0 until CTLS) if ((st[c] == WITHHELD && kpos[c] == pos) || (st[c] == LATE && posOfCtl(c) == pos)) return true
        return false
    }

    /** a fire the add-on answered with the TAP (the up beat the n-th look): later fires wait [BUMP_STEP_MS] longer */
    @Synchronized fun short() { bump = (bump + BUMP_STEP_MS).coerceAtMost(BUMP_MAX_MS) }

    /** the app lost the game screen: nothing fires while away (a forced button stays up for the game until its physical up; a KEPT
     *  one is let go now). True = the output changed (send the state again) */
    @Synchronized fun pause(): Boolean { paused = true; return cancelPending() }
    /** back: a forced control that reads up now ([isDown]: the physical state) is let go */
    @Synchronized fun resume(isDown: (Int) -> Boolean) {
        paused = false
        for (c in 0 until CTLS) if ((st[c] == FORCED || st[c] == DT_SECOND) && !isDown(c)) {
            unforce(c); if (dblCtl == c) dblCtl = -1; st[c] = IDLE
        }
    }
    /** every pending fire off (the release decides); forced controls stay up for the game until their physical up; a KEPT one (its
     *  up came, cancelled) is let go now. True = the output changed (send the state again) */
    @Synchronized fun cancelPending(): Boolean {
        var changed = false
        for (c in 0 until CTLS) when (st[c]) {
            HELD, CONFIRMED, DT_HELD -> giveUp(c)
            KEPT, WITHHELD, LATE, DT_WAIT -> { letGo(c); dtUntil[c] = NEVER; changed = true }
        }
        return changed
    }
    /** everything clean (a new session, the tests) */
    @Synchronized fun reset() {
        st.fill(IDLE); fireAt.fill(NEVER); ringAt.fill(NEVER); fullAt.fill(NEVER); markOk.fill(false); fillSaid.fill(false); markCtl = -1; markUntil = Long.MIN_VALUE
        lastMarked = false; markOff = false
        kpos.fill(0); klay.fill(0); forcedMask = 0; keptMask = 0; paused = false; bump = 0L
        ownNeed.fill(false); dtW.fill(DW_DEFAULT); dtUntil.fill(NEVER); dpUp.fill(Long.MIN_VALUE); dpSec.fill(false); dblCtl = -1
        timerWish = false; placeNow = null
    }

    private fun giveUp(c: Int) { st[c] = GAVE_UP; fireAt[c] = NEVER }
    private fun unforce(c: Int) { forcedMask = forcedMask and bitOf(c).inv() }
    private fun unkeep(c: Int) { keptMask = keptMask and bitOf(c).inv() }
    /** a KEPT press's up for the game (it is physically up already): nothing left of it */
    private fun letGo(c: Int) { unkeep(c); st[c] = IDLE; fireAt[c] = NEVER }
    /** the ring's full point of the press on [ctl] (tests) */
    @Synchronized fun ringAtOf(ctl: Int): Long = ringAt.getOrElse(ctl) { NEVER }
}
