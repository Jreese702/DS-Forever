package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject

/**
 * THE RADIAL PAUSE MENU ON SCREEN (the user 2026-10-08; the rules in [HomePauseModel], the look UI Art's UiKit.pauseRadial): Start on
 * Home (Spells' router sends barcmd "pause" while nothing holds the controller) slides Home's panels out of the way, the bar's disc
 * rises to the middle and becomes the hub, and the game's own GamepadRadial opens round it. Close = the same run backward.
 *
 * INPUT, all read here while open (its own PadInput, as the consumables wheel): a stick lights a slice, letting it go OR A picks (the
 * user 2026-10-09, "A picks too", as our other wheels); B closes (on Emotes: back to the main page); LB / RB the pages; the right
 * stick's click drops the pick; D-pad Up = Emotes, Down = Sit / Stand (both on the release; Sit closes the wheel as an emote does,
 * [HomePauseModel.SIT]); Start closes. A finger works too. THE CORNERS (the user, 2026-11-24: "the power button swapped to the left side
 * and then an edit button added on the right set to the x button that puts them into the home edit mode. Change the power button to
 * select or minus"): Select / Minus (or a tap on the top-LEFT corner's power button) asks "Close DS Forever?" ([PausePower]): A closes
 * DS Forever at once (ExitNow, in a fight too), B goes back; X (or a tap on the top-RIGHT corner's pencil) folds the wheel and opens
 * Edit Home ([HomePauseModel.EDIT]; a fight: Edit Home's own refusal, its pencils flash). SINGLE SCREEN MODE (the user, 2026-11-25: "The
 * button to shift it needs to be in the pause menu below the edit mode button"; the pick "Icon on Y"): Y (or a tap below Edit) switches One screen / Two screens
 * ([HomePauseModel.SCREENS]: the wheel folds, then the host switches; a refusal stays on the wheel's red line), only while a second
 * screen exists (SingleScreen.offered). In single screen mode the wheel spans the top screen, its hub is Home's glance (A with nothing
 * lit, a tap on it: [HomePauseModel.HOME_GLANCE]) and a tap on the dim beside the panel closes it.
 *
 * THE CONTROLLER: while open it holds the guest "radial" (the consumables wheel's; never both open: the router only sends "pause" when
 * no guest holds), so the game acts on none of it; Quests q34 adds Start to that guest's keys.
 *
 * WHAT A PICK DOES ([onPick], MainActivity): a ROOM opens as the bar opens it; View Buffs = Home's buff list; a GAME action = one tap
 * on Spells' "pause" row (answered by `pauseack`); the GAME MENU = OUR copy of the game's menu on the cleared stage ([GameMenuModel],
 * the user 2026-10-09; it replaced the one Escape press): its buttons tap Spells' secure "gamemenu" row or, with no clean route, send
 * the game's Escape; a greyed slice says "Coming later" and the wheel stays. The controller's release waits
 * [HomeRadialView.FREE_AFTER_USE_MS] behind an action's tap, as the consumables wheel's (the game takes one touch a frame: a free
 * right behind a tap was lost, b59 / b65, and the wheel's hold then stayed on).
 */
class HomePauseView(
    context: Context,
    private val strip: Strip,
    private val questsPad: () -> JSONObject?,
    private val guestTap: (List<Pair<String, Int>>?) -> Boolean,
) : View(context) {
    /** the Home panels' slide for this point of the motion (ms along the open; 0 = at rest) */
    var onSlide: (Float) -> Unit = {}
    /**
     * the wheel is gone (in the B frame itself); [from] = how far the panels / room had slid out: the host plays them back IN, the
     * open's reverse (the user 2026-10-09: "it needs to have a reverse animation for when the B button gets pressed"), input already
     * the room's / Home's
     */
    var onClose: (Float) -> Unit = { onSlide(0f) }
    /** how far the open had gone at the last frame (the reverse starts there) */
    private var slidT = 0f
    /** a ROOM or HOME pick, run once the wheel has folded away */
    var onPick: (HomePauseModel.Slice) -> Unit = {}
    /** pk1: Polestar's Skip / Previous can be pressed now (the Map's state, read at each open and each frame) */
    var polestar: () -> Pair<Boolean, Boolean> = { false to false }
    /** feat/pause-power: a stream runs (the prompt's line says the PC closes and is put back) */
    var streaming: () -> Boolean = { false }
    /** feat/pause-power: why the power button can't be used now (a fight), null = it can */
    var powerRefusal: () -> String? = { null }
    /** feat/pause-power: Close confirmed: the host runs [PausePower.Sequence] (the prompt stays, saying the close runs) */
    var onPower: () -> Unit = {}
    private val power = PausePower.Flow()
    /** a finger held on the power button; on the prompt's Cancel or Close (UiKit.POWER_*), -1 none */
    private var powerDown = false
    /** a finger held on the Edit button */
    private var editDown = false
    /** single screen mode: a finger held on the One screen / Two screens button */
    private var screensDown = false
    /** single screen mode is on (the host's: its top window): the hub is Home's glance, the corners at the top screen's corners */
    var single = false
    /** the host's: why the One screen / Two screens switch can't go now (SingleScreen.refusal), null = it can */
    var screensRefusal: () -> String? = { null }
    /** the host's, single screen mode only (the review 2026-11-25): why Edit can't open now (a fight: Home's pencils would flash on a page
     *  that is not drawn), said on the red line with the wheel kept; null = Edit folds the wheel as always (two screens: never set) */
    var editRefusal: () -> String? = { null }
    private var powerPressed = -1
    /** the prompt's line, fixed when it opened (a stream ending meanwhile doesn't change the question asked) */
    private var powerStream = false
    /** issue 644: ExitNow.cancels when Close was confirmed - a change = the player cancelled the game's countdown: the exit called off */
    private var powerCancels = 0

    private val flow = HomePauseModel.Flow()
    private var openedAt = 0L
    private var closingFrom = -1f
    private var closingAt = 0L
    private var hubPressAt = 0L
    private val pressCurve = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private var reader: PadInput? = null
    private var held = 0
    private var seeded = false
    /** HOLD: Start is still down from the press that opened the wheel (its release closes it) */
    private var startHeld = false
    /** opened by Start (HOLD's button); the bar's swirl opens it like a TAP (its A is let go at once) */
    private var openByStart = true
    private var lb = false
    private var rb = false
    private var aimStick = -1
    /** the red line under the wheel (a greyed slice, a refusal) and since when */
    private var line: String? = null
    private var lineAt = 0L
    /** the pick to run when the fold ends */
    private var after: HomePauseModel.Slice? = null
    /** PvP asks first: its first pick arms it (the line says so), a second within [CONFIRM_MS] changes the flag */
    private var pvpArmedAt = 0L
    private var holdTry = 0
    private var freeTry = 0
    @Volatile private var heldOk = false
    @Volatile private var freed = false
    /** the Game Menu on the cleared stage (null = the wheel): it keeps the wheel's hold on the controller */
    private var gm: GameMenuModel.Flow? = null
    /** Spells' last "gamemenu" document (the list the game would show; a running countdown) */
    private var gmDoc: JSONObject? = null
    private var gmPressed = -1
    /** the last game action's tap (uptime ms): the controller's release keeps [HomeRadialView.FREE_AFTER_USE_MS] behind it */
    private var lastActAt = 0L
    /** the Game Menu was picked: its Escape goes once the controller is let go (the free's answer, or [MENU_ESC_MS] at the latest) */
    private var menuPending = false

    val isOpen get() = openedAt != 0L

    /**
     * GitHub #306 (1.0.32: "after opening the pets wheels and closing them, the joystick dont respond for a few secs or require bashing
     * B"; its log: "pause: free again (1) .. (4) sent", each answered "radial: guest free ok", and "menu Escape sent (no answer to the free
     * in 600 ms)"): the free goes out AFTER the wheel has gone, so its answer was handed to the item wheel (the host routes the shared
     * guest "radial" to the pause only while it is open). The pause never heard it: four spare frees, each a tap into the game, and the
     * Game Menu's Escape only at its 600 ms fallback. Now the pause's own outstanding free (for [FREE_ANSWER_MS]) takes its answer.
     */
    private var freeOutAt = 0L
    fun awaitsFree(now: Long = SystemClock.uptimeMillis()): Boolean = !isOpen && freeOutAt != 0L && !freed && now - freeOutAt < FREE_ANSWER_MS
    /** single screen mode's switch waits for the wheel's controller free: its stick wait, or its free not yet answered */
    fun freePending(now: Long = SystemClock.uptimeMillis()): Boolean = stickWait || awaitsFree(now)

    init { visibility = GONE; isClickable = true }

    /** barcmd "pause" (Spells' router: Start with nothing holding): open; a second one while open closes */
    fun toggle() { if (isOpen && closingFrom < 0f) close("Start (router)") else if (!isOpen) open() }

    /** [fromT]: a reverse still running when Start came again: the open goes on from where the panels are, no jump */
    fun open(fromT: Float = 0f, byStart: Boolean = true) {
        if (isOpen) return
        Log.i("WCLOG", "pause: OPEN (${if (byStart) "Start" else "the bar's swirl"})")
        UiKit.pauseBarsBottom = barsBottom?.invoke() ?: 0f                  // f-pause-bars: over Home, its controller stays
        // the rooms' bar's top here (at rest: the bar no longer drops), for the D-pad bar that covers it whole
        UiKit.pauseStripTop = run {
            val a = IntArray(2); val b = IntArray(2)
            strip.getLocationOnScreen(a); getLocationOnScreen(b)
            // P4: the XP track hidden on Home is Home's place, not the bar's: the bar starts under it
            // (single screen mode with no room under the wheel: the bar is not shown, the D-pad bar its own height)
            if (strip.height > 0 && (!single || strip.isShown)) (a[1] - b[1]).toFloat() - strip.translationY + strip.trackGone else 0f
        }
        openByStart = byStart
        UiKit.pauseRoomy = true                                             // feat/pause-power: Home's controller goes up, the wheel grows
        power.reset(); powerDown = false; powerPressed = -1; editDown = false; screensDown = false
        LatLog.mark("wheel", "pause open")
        flow.reset(); flow.holdOpen = !HomeSettings.pauseTap; flow.pickA = HomeSettings.pausePickA      // its own pair (the user, 2026-10-09)
        flow.single = single
        psState()
        flow.armMs = RadialModel.ARM_MS; flow.openAt = SystemClock.uptimeMillis(); stickWait = false; removeCallbacks(stickBack)
        afterStick = null
        line = null; after = null; pvpArmedAt = 0L; aimStick = -1; startHeld = false
        openedAt = SystemClock.uptimeMillis() - (fromT / SPEED).toLong(); closingFrom = -1f; hubPressAt = 0L
        hubHeldAt = 0L; pressedAt = 0L; glideAt = 0L
        held = 0; seeded = false; lb = false; rb = false
        strip.homeLifted = true
        visibility = VISIBLE
        hold(0)
        reader?.stop()
        reader = PadInput(
            onPad = { _, _, l, r -> pads(l, r) },
            // a reader that stops cannot see the stick come back: the wait ends at once (RC4: the wait is long now)
            onStatus = { ok, m -> if (!ok) { Log.i(TAG, "pause: controller reader: $m"); post { if (stickWait) stickBack.run() } } },
            onButtons = { h -> post { buttons(h) } },
            onStickVector = { st, x, y -> post {
                mag[st.coerceIn(0, 1)] = kotlin.math.hypot(x.toDouble(), y.toDouble())
                if (live()) vector(st, x.toDouble(), -y.toDouble()) else stickCheck()
            } },
        ).also { it.start() }
        Log.i(TAG, "pause: open")
        invalidate()
    }

    /**
     * GONE AT ONCE and the controller let go behind it (the user 2026-10-09: "when I press b this radial needs to INSTANTly be going
     * away- not taking seconds to think about it"): no fold, no hub press; Home's panels / the room snap back in the same frame; the
     * free (and its retries) follow invisibly. Every close: B, Start, the hub, a pick.
     */
    fun close(why: String = "?") {
        if (!isOpen || closingFrom >= 0f) return
        if (power.state == PausePower.State.CLOSING) { Log.i(TAG, "pause: not closed ($why): DS Forever is closing"); return }
        power.reset(); powerDown = false; powerPressed = -1
        // test26 (tracking: "add a WCLOG line for every pause-look state change"): CLOSING, and what closed it
        Log.i("WCLOG", "pause: CLOSING ($why)")
        // f-one-disc: the wheel's hub glides back down onto the bar (none from the Game Menu: its stage has no hub)
        if (gm == null && isShown) glideAt = SystemClock.uptimeMillis()
        gm = null; gmPressed = -1
        LatLog.mark("wheel", "pause gone")
        stickLater()
        done()
    }

    /** B / the hub: the hub plays the Home press while the wheel folds (the consumables wheel's b70 timing) */
    private fun pressHub() {
        if (!live()) return
        // test20 (the user: "When I press b from pause its still going yellow back down to red with the b button before going back to
        // blue"): the close plays NO press on the hub - no sink, no gold flash - the hub glides home turning straight from red to the bar's
        // blue ([pressedAt] stays 0). A finger held on the hub still shows its press while it is held (hubHeldAt), and lets go at once
        hubPressAt = 0L; pressedAt = 0L; hubHeldAt = 0L
        close("B / the hub")
    }

    /** the app leaves the screen: gone at once, the hold freed */
    fun shut() {
        if (!isOpen) return
        if (power.state == PausePower.State.CLOSING) return            // DS Forever is closing: the prompt stays until it has gone
        power.reset(); powerDown = false; powerPressed = -1
        guestTap(GuestPad.cells(questsPad(), GUEST, hold = false))
        after = null
        pressedAt = 0L; glideAt = 0L
        Log.i("WCLOG", "pause: CLOSED (shut: the app left the screen)")
        done()
    }

    private fun done() {
        if (!stickWait) { reader?.stop(); reader = null }
        openedAt = 0L; closingFrom = -1f; hubPressAt = 0L
        val from = slidT; slidT = 0f
        onClose(from)
        hubHeldAt = 0L
        // the hub glides back down onto the bar, a press playing on it (the wheel already gone, input already the room's / Home's);
        // the bar's own disc stays hidden until it lands (one disc on screen)
        if (glideAt != 0L && isShown) { visibility = VISIBLE; invalidate() }
        else {
            pressedAt = 0L; glideAt = 0L
            strip.homeLifted = false
            // the Game Menu's "Press Start" stays on its own (touches pass through) until it runs out
            visibility = if (menuHint()) VISIBLE else GONE
        }
        // a ROOM picked with the stick still pushed waits for it too (RC3): the room's own hold would end the wheel's stick catch at once
        after?.let { s -> after = null; if (stickWait && s.kind == HomePauseModel.Kind.ROOM) afterStick = s else onPick(s) }
    }

    private fun live() = isOpen && closingFrom < 0f

    /**
     * THE STICK GOES BACK ONLY FROM NEUTRAL (the user 2026-10-09): after a pick / close the wheel keeps the controller (its hold) until the
     * stick is back inside [RadialModel.NEUTRAL], or [RadialModel.STICK_BACK_MS] pass, so the leftover aim never walks the character or
     * moves the room's cursor. The wheel itself is already gone.
     */
    private val mag = DoubleArray(2)
    private var stickWait = false
    private val stickBack = Runnable { if (stickWait) { stickWait = false; Log.i(TAG, "pause: stick back (time)"); LatLog.mark("wheel", "pause stick back (time)"); free(0); reader?.stop(); reader = null; pickAfterStick() } }
    /** a room pick waiting for the stick ([done]) */
    private var afterStick: HomePauseModel.Slice? = null
    private fun pickAfterStick() { afterStick?.let { s -> afterStick = null; LatLog.mark("wheel", "room pick after the stick"); onPick(s) } }
    private fun stickNeutral() = mag[0] < RadialModel.NEUTRAL && mag[1] < RadialModel.NEUTRAL
    private fun stickLater() {
        if (stickNeutral()) { free(0); return }
        stickWait = true
        postDelayed(stickBack, RadialModel.STICK_BACK_MS)
    }
    private fun stickCheck() {
        if (!stickWait || !stickNeutral()) return
        stickWait = false; removeCallbacks(stickBack)
        Log.i(TAG, "pause: stick back (neutral)")
        LatLog.mark("wheel", "pause stick back (neutral)")
        free(0); reader?.stop(); reader = null
        pickAfterStick()
    }

    private fun hold(attempt: Int) {
        heldOk = false
        freeOutAt = 0L                                               // a new hold: no free of ours is out any more
        val mine = ++holdTry
        val sent = guestTap(GuestPad.cells(questsPad(), GUEST, hold = true))
        Log.i(TAG, "pause: hold${if (attempt > 0) " again ($attempt)" else ""} ${if (sent) "sent" else "NOT sent"}")
        postDelayed({ if (mine == holdTry && !heldOk && live() && attempt < 2) hold(attempt + 1) }, HomeRadialView.HOLD_CHECK_MS)
    }

    private fun free(attempt: Int) {
        // right after a game action's tap the release waits (the game takes one touch a frame; see the class note)
        val rest = HomeRadialView.FREE_AFTER_USE_MS - (SystemClock.uptimeMillis() - lastActAt)
        if (rest > 0) { val token = ++freeTry; postDelayed({ if (token == freeTry && !live()) free(attempt) }, rest); return }
        freed = false
        val mine = ++freeTry
        val sent = guestTap(GuestPad.cells(questsPad(), GUEST, hold = false))
        if (sent) freeOutAt = SystemClock.uptimeMillis()            // #306: its answer is ours (awaitsFree)
        Log.i(TAG, "pause: free${if (attempt > 0) " again ($attempt)" else ""} ${if (sent) "sent" else "NOT sent"}")
        postDelayed({ if (mine == freeTry && !freed && attempt < 4 && !live()) free(attempt + 1) }, HomeRadialView.FREE_CHECK_MS)
    }

    /** the Game Menu's line after the wheel has gone (since when, its words), 0 = none */
    private var hintAt = 0L
    private var hintText = ""
    private fun menuHint() = hintAt != 0L && SystemClock.uptimeMillis() - hintAt < HomePauseModel.MENU_ARM_MS
    /** a room change or the app leaving ends the line */
    fun clearHint() { if (hintAt != 0L) { hintAt = 0L; if (!isOpen) visibility = GONE } }

    /** the game's answers for the guest "radial" while this wheel is the one open (MainActivity's guestack route) */
    fun onGuestAck(msg: JSONObject) {
        if (msg.optString("op") == "hold" && msg.optBoolean("ok")) heldOk = true
        if (msg.optString("op") == "free" && msg.optBoolean("ok")) { freed = true; freeOutAt = 0L; menuEscape("the controller let go") }
        Log.i(TAG, "pause: guest ${msg.optString("op")} ${if (msg.optBoolean("ok")) "ok" else "refused (${msg.optString("why")})"}")
    }

    /** Spells' "gamemenu" document (r12): the menu's list and the game's countdown; the countdown's end by a log out closes it */
    fun onGameMenuDoc(msg: JSONObject) {
        gmDoc = msg
        // gm3: the game's own menu is up: tap its button for what was asked
        if (msg.optString("why") == "shown") gameShown(msg)
        val m = gm ?: return
        m.update(msg)
        Log.i(TAG, "pause: game menu doc ${msg.optString("why")}" + (m.count?.let { " ${it.kind} ${it.left}" } ?: "") +
            (msg.optString("ended").takeIf { it.isNotEmpty() }?.let { " ended $it" } ?: ""))
        if (msg.optString("ended") == "gone") close("the game logged out")            // the log out / exit went through: the world is closing
        invalidate()
    }

    /** Spells' answer to a "gamemenu" cell */
    fun onGameMenuAck(msg: JSONObject) {
        Log.i(TAG, "pause: game menu ${msg.optString("cmd")} ${if (msg.optBoolean("ok", true)) "ok" else "refused (${msg.optString("why")})"}")
        if (!msg.optBoolean("ok", true) && gm != null) say("The game refused it")
    }

    /** Spells' answer to a game action: a refusal shows on the line ("not here" for an emote the game restricts); the wheel has
     *  gone by then (every game action closes it, Sit too), so the line stands where the game's red line does ([note]) */
    fun onAck(msg: JSONObject) {
        val ok = msg.optBoolean("ok", true) && !msg.optBoolean("restricted")
        Log.i(TAG, "pause: ${msg.optString("cmd")} ${if (ok) "done" else "refused (${msg.optString("why")})"}")
        if (!ok) note(if (msg.optBoolean("restricted")) "Not here" else "The game refused it")
    }

    /** the preview only (tools/homepreview): drive the wheel's state by hand (a page, an aim, an option held, a line) */
    fun preview(block: HomePauseModel.Flow.() -> Unit, say: String? = null) {
        flow.block()
        if (say != null) say(say)
        invalidate()
    }

    private fun say(s: String) { line = s; lineAt = SystemClock.uptimeMillis(); invalidate() }

    private fun pads(l: Boolean, r: Boolean) {
        post {
            if (live() && gm == null && !power.busy) {
                if (l && !lb && flow.turn(-1)) invalidate()
                if (r && !rb && flow.turn(+1)) invalidate()
            }
            lb = l; rb = r
        }
    }

    private fun buttons(h: Int) {
        if (!live()) { held = h; return }
        // the reader's first report is the state it found: Start still down from the press that opened the wheel is no press.
        // HOLD: Start must still be held (a quick press closes it again, as the consumables wheel with Up)
        if (!seeded) {
            seeded = true; held = h
            startHeld = PadInput.isHeld(h, PadInput.SLOT_START)
            if (!startHeld && flow.holdOpen && openByStart && gm == null) close("Start let go (Hold)")
            return
        }
        if (startHeld && !PadInput.isHeld(h, PadInput.SLOT_START)) {
            startHeld = false; held = h
            if (gm == null) act(flow.startReleased())
            invalidate(); return
        }
        val down = h and held.inv()
        val up = held and h.inv()
        held = h
        fun pressed(slot: Int) = PadInput.isHeld(down, slot)
        fun released(slot: Int) = PadInput.isHeld(up, slot)
        // feat/pause-power: THE PROMPT holds the pad while it shows: A = Close, B = back to the wheel (one step), Start = the wheel's
        // close; while the close runs nothing answers
        if (power.busy) {
            when {
                // issue 644: while the game saves first, A = Close now (the wait skipped, the exit at once)
                power.state == PausePower.State.CLOSING -> if (pressed(PadInput.SLOT_FACE_BOTTOM)) closeNow("A")
                pressed(PadInput.SLOT_FACE_BOTTOM) -> powerAct(power.confirm(), "A")
                pressed(PadInput.SLOT_FACE_RIGHT) -> powerAct(power.cancel(), "B")
                pressed(PadInput.SLOT_START) -> { power.reset(); close("Start (the power prompt)") }
            }
            invalidate(); return
        }
        gm?.let { m ->
            // THE GAME MENU: D-pad up / down move (wrapping), A presses, B returns to the game (on the countdown: B = Cancel, the game's)
            when {
                pressed(PadInput.SLOT_START) -> close("Start")
                pressed(PadInput.SLOT_FACE_RIGHT) -> gmAct(if (m.count != null) GameMenuModel.Act.Cancel else m.b())
                pressed(PadInput.SLOT_FACE_BOTTOM) -> gmAct(m.a(SystemClock.uptimeMillis()))
                pressed(PadInput.SLOT_DPAD_UP) -> m.move(-1)
                pressed(PadInput.SLOT_DPAD_DOWN) -> m.move(+1)
            }
            invalidate(); return
        }
        when {
            pressed(PadInput.SLOT_START) -> { close("Start"); return }
            // the corners (the user, 2026-11-24): Select / Minus = the power button (left), X = Edit (right); their glyphs on the buttons
            pressed(PadInput.SLOT_SELECT) -> { powerAct(power.press(powerRefusal()), "Select"); return }
            pressed(PadInput.SLOT_FACE_LEFT) -> { editPress("X"); return }
            // single screen mode (the user's pick "Icon on Y"): Y = the One screen / Two screens button below Edit
            pressed(PadInput.SLOT_FACE_TOP) -> { screensPress("Y"); return }
            pressed(PadInput.SLOT_FACE_RIGHT) -> { if (flow.b() == HomePauseModel.Act.Close) pressHub() else invalidate(); return }
            pressed(PadInput.SLOT_RSTICK) -> { flow.cancel(); invalidate() }
            pressed(PadInput.SLOT_FACE_BOTTOM) -> act(flow.a())
        }
        // 1.0.8-test7 (the user: "the Keyboard/ Trackpad button doesnt do anything"): D-pad LEFT reaches the model too (it was never
        // passed on: only Up and Down were)
        for ((slot, dir) in HomePauseModel.DPAD_OPTIONS) {
            if (pressed(slot)) act(flow.dpad(dir, true))
            if (released(slot)) act(flow.dpad(dir, false))
        }
        invalidate()
    }

    private fun vector(st: Int, x: Double, y: Double) {
        if (gm != null) return                     // the Game Menu: the D-pad moves, the sticks do nothing (the game's)
        if (power.busy) return                     // feat/pause-power: the prompt: the sticks aim nothing
        // either stick aims (the consumables wheel's rule, the user: "they can both aim"); only the stick that aims can let go
        val m = kotlin.math.hypot(x, y)
        if (aimStick != st) {
            if (m < RadialModel.DEAD_IN) return
            aimStick = st
        }
        val before = flow.pointed
        val a = flow.vector(x, y, SystemClock.uptimeMillis())
        if (m < RadialModel.DEAD_OUT) aimStick = -1
        if (flow.pointed != before) { line = null; invalidate() }
        act(a)
    }

    private fun act(a: HomePauseModel.Act) {
        when (a) {
            HomePauseModel.Act.None -> {}
            HomePauseModel.Act.Close -> pressHub()
            is HomePauseModel.Act.Refuse -> say(a.slice.offLine ?: HomePauseModel.LATER_LINE)
            is HomePauseModel.Act.Pick -> pick(a.slice)
        }
        invalidate()
    }

    /** issue 644: the exit was called off (the game's countdown cancelled): the prompt gone, the wheel closed, back in the game */
    private fun exitCalledOff() {
        if (power.state != PausePower.State.CLOSING || ExitNow.cancels == powerCancels) return
        powerCancels = ExitNow.cancels
        power.reset(); powerPressed = -1
        Log.i("WCLOG", "pause: power prompt CALLED OFF (the game's countdown cancelled): staying in the game")
        close("the exit called off")
    }

    /** issue 644: the close under way is waiting for the game's own save (the prompt's Close now shows) */
    private fun savingNow() = power.state == PausePower.State.CLOSING && ExitNow.saving

    /** issue 644: Close now - the game's save no longer waited for, DS Forever closes at once */
    private fun closeNow(how: String) {
        if (ExitNow.closeNow()) Log.i("WCLOG", "pause: power prompt CLOSE NOW ($how): the game's save not waited for")
        invalidate()
    }

    /** feat/pause-power: what the power button / its prompt did */
    private fun powerAct(a: PausePower.Act, how: String) {
        when (a) {
            PausePower.Act.None -> {}
            PausePower.Act.Asked -> {
                powerStream = runCatching { streaming() }.getOrDefault(false)
                line = null
                Log.i("WCLOG", "pause: power prompt OPEN ($how; ${if (powerStream) "streaming" else "local"})")
            }
            PausePower.Act.Cancelled -> Log.i("WCLOG", "pause: power prompt CANCELLED ($how)")
            PausePower.Act.Confirmed -> { Log.i("WCLOG", "pause: power prompt CLOSE ($how): DS Forever closes"); powerCancels = ExitNow.cancels; onPower() }
            is PausePower.Act.Refused -> { Log.i("WCLOG", "pause: power refused (${a.line})"); say(a.line) }
        }
        invalidate()
    }

    /** the corner's Edit (X or a touch): the wheel folds, then Edit Home's own entry (the host's [onPick] of [HomePauseModel.EDIT]) */
    private fun editPress(how: String) {
        editDown = false
        editRefusal()?.let { no -> Log.i("WCLOG", "pause: Edit ($how) refused ($no)"); say(no); invalidate(); return }
        Log.i("WCLOG", "pause: Edit ($how): the wheel folds, Edit Home opens")
        after = HomePauseModel.EDIT
        close("Edit ($how)")
    }

    /** the button below Edit (Y or a touch): nothing without a second screen, a refusal on the red line (the wheel stays), else the
     *  wheel folds and the host switches ([HomePauseModel.SCREENS]) */
    private fun screensPress(how: String) {
        screensDown = false
        when (val a = HomePauseModel.screensAct(SingleScreen.offered, screensRefusal())) {
            HomePauseModel.Act.None -> { Log.i("WCLOG", "pause: Screens ($how): no second screen, nothing"); invalidate() }
            is HomePauseModel.Act.Refuse -> say(a.slice.offLine ?: "").also { Log.i("WCLOG", "pause: Screens ($how) refused (${a.slice.offLine})") }
            else -> {
                Log.i("WCLOG", "pause: Screens ($how): the wheel folds, ${if (single) "two screens" else "one screen"} next")
                after = HomePauseModel.SCREENS
                close("Screens ($how)")
            }
        }
    }

    /** the preview / tests only: the prompt up ([closing] = the close under way), as Select would open it */
    fun previewPower(streamingNow: Boolean, closing: Boolean = false) {
        power.reset(); power.press(null); powerStream = streamingNow
        if (closing) power.confirm()
        invalidate()
    }
    val powerState get() = power.state

    private fun pick(s: HomePauseModel.Slice) {
        Log.i(TAG, "pause: pick ${s.key}${s.cmd?.let { " ($it)" } ?: ""}")
        when (s.kind) {
            HomePauseModel.Kind.GAME -> {
                val cmd = s.cmd ?: return
                if (s.confirm) {
                    val now = SystemClock.uptimeMillis()
                    if (now - pvpArmedAt > CONFIRM_MS) { pvpArmedAt = now; say("Pick ${s.label} again to change your PvP flag"); return }
                    pvpArmedAt = 0L
                }
                game(cmd)
            }
            HomePauseModel.Kind.ROOM, HomePauseModel.Kind.HOME -> { after = s; close("a room picked") }
            HomePauseModel.Kind.WINDOW -> window(s.key)
            HomePauseModel.Kind.LATER -> say(s.offLine ?: HomePauseModel.LATER_LINE)
        }
    }

    /**
     * feat/wheel-game-windows (the owner's ruling 2026-12-02, issue 651: "Open game windows"): Collections / Clock = one tap on the cell
     * that clicks the game's own button (Spells' "radial" row, Radial.lua r31), then the wheel closes and Home is where B closes it again
     * ([GameWindows.closeFor]); Minimap Settings = the pause row's "wininfo", the wheel closes, and the game's tracking button is pressed
     * as a finger would once its fresh box comes ([onGameWinDoc]); a grey (a fight, an older add-on, nothing in the game) says why and
     * the wheel stays
     */
    private fun window(key: String) {
        val now = SystemClock.uptimeMillis()
        when (val o = GameWindows.open(key, GameWindows.doc, inFight())) {
            is GameWindows.Open.Refuse -> { Log.i(TAG, "pause: window $key refused (${o.line})"); say(o.line) }
            GameWindows.Open.Shown -> { Log.i(TAG, "pause: window $key shows already"); after = HomePauseModel.WINDOW_HOME; close("the game's window shows already") }
            is GameWindows.Open.Cell -> {
                val sent = TapBridge.tap(context, questsPad(), o.row, o.col) { why -> Log.i(TAG, "pause: window $key tap refused ($why)") }
                Log.i(TAG, "pause: window $key ${if (sent) "sent" else "NOT sent"} (${o.row} ${o.col})")
                if (!sent) { say(GameWindows.NO_ADDON_LINE); return }
                GameWindows.markOpened(key, now)
                lastActAt = now
                after = HomePauseModel.WINDOW_HOME
                close("a game window")
            }
            GameWindows.Open.Info -> {
                val sent = TapBridge.tap(context, questsPad(), HomePauseModel.ROW, GameWindows.INFO_COL) { why -> Log.i(TAG, "pause: wininfo refused ($why)") }
                Log.i(TAG, "pause: window $key: wininfo ${if (sent) "asked" else "NOT asked"}")
                if (!sent) { say(GameWindows.NO_ADDON_LINE); return }
                trkWantAt = now
                lastActAt = now
                after = HomePauseModel.WINDOW_HOME
                close("Minimap Settings: the game's own menu")
                postDelayed({ if (trkWantAt == now) { trkWantAt = 0L; showHint("The game's minimap button didn't answer") } }, GameWindows.INFO_WAIT_MS)
            }
        }
    }
    /** feat/wheel-game-windows: when Minimap Settings asked for the tracking button's box (0 = not waiting) */
    private var trkWantAt = 0L

    /** Spells' `gwin` document (Radial.lua r31): kept for the picks and B; a fresh one ("info") answers Minimap Settings' ask */
    fun onGameWinDoc(msg: JSONObject) {
        val now = SystemClock.uptimeMillis()
        GameWindows.onDoc(msg, now)
        if (trkWantAt != 0L && msg.optString("why") == "info") {
            val fresh = now - trkWantAt <= GameWindows.INFO_WAIT_MS
            trkWantAt = 0L
            if (!fresh) return
            val b = GameWindows.trackingBox(GameWindows.doc) ?: run { showHint(GameWindows.NOT_HERE_LINE); return }
            val sent = TapBridge.tapGame(context, questsPad(), b.cx, b.cy, "the game's minimap tracking button") { w -> Log.i(TAG, "pause: tracking press refused ($w)") }
            Log.i(TAG, "pause: the game's minimap tracking button ${if (sent) "pressed" else "NOT pressed"}")
            if (!sent) showHint("Couldn't reach the game")
        }
        if (isOpen) invalidate()
    }

    /**
     * one tap on Spells' "pause" row, then the wheel closes: every one-shot game action, Sit / Stand too (the user, 2026-11-16:
     * "pressing the sit button from the pause menu should close the pause menu"; it stayed open up to 1.0.32, as the game's radial
     * does after its D-pad Sit). The Game Menu: the game's own menu
     */
    private fun game(cmd: String) {
        if (cmd == "menu") {
            // 1.0.21 (the user: "showing the escape menu on the bottom screen was a mistake since we have to reopen it on the top screen for
            // most things anyways"; the pick "Open game's menu on top"): no copy below - the wheel goes and the game's own Game Menu opens
            // on the top screen (its Escape, as the copy's other entries already did)
            Log.i(TAG, "pause: Game Menu -> the game's own menu (Escape)")
            menuPending = true
            close("Game Menu: the game's own menu")
            postDelayed({ menuEscape("no answer to the free in $MENU_ESC_MS ms") }, MENU_ESC_MS)
            return
        }
        val col = HomePauseModel.col(cmd)
        val sent = col >= 0 && TapBridge.tap(context, questsPad(), HomePauseModel.ROW, col) { why -> Log.i(TAG, "pause: tap refused ($why)") }
        Log.i(TAG, "pause: $cmd ${if (sent) "sent" else "NOT sent (no pause row yet?)"}")
        if (!sent) { say("Comes with the next add-on update"); return }
        lastActAt = SystemClock.uptimeMillis()
        close("a pick")
    }

    /** the Game Menu on the cleared stage: the last known list at once, Spells' fresh one follows the info tap */
    private fun openMenu() {
        // a countdown is only shown from a FRESH document (the kept one may carry an old count)
        gm = GameMenuModel.Flow(GameMenuModel.items(gmDoc), GameMenuModel.micro(gmDoc))
        gmPressed = -1; line = null
        val sent = TapBridge.tap(context, questsPad(), GameMenuModel.ROW, GameMenuModel.COL_INFO) { why -> Log.i(TAG, "pause: game menu info refused ($why)") }
        Log.i(TAG, "pause: game menu open (info ${if (sent) "asked" else "NOT asked: no gamemenu row yet"})")
        invalidate()
    }

    /** a Game Menu input's route ([GameMenuModel.Act]) */
    private fun gmAct(a: GameMenuModel.Act) {
        when (a) {
            GameMenuModel.Act.None -> {}
            GameMenuModel.Act.Close -> close("Game Menu: B")
            is GameMenuModel.Act.Ask -> {}           // the question shows under the menu (gm.askLine)
            is GameMenuModel.Act.Cell -> {
                // the Macros room (the user, 2026-11-13: "start building a macro room"): the menu's Macros opens OUR room, as the bar does
                // (every route the same); the game's own macro window is never opened from here
                if (a.item.key == "macros") { Log.i(TAG, "pause: game menu macros -> the Macros room"); after = HomePauseModel.MACROS; close("Game Menu: Macros"); return }
                val sent = TapBridge.tap(context, questsPad(), GameMenuModel.ROW, a.item.col) { why -> Log.i(TAG, "pause: game menu tap refused ($why)") }
                Log.i(TAG, "pause: game menu ${a.item.key} ${if (sent) "sent" else "NOT sent"}")
                if (!sent) { say("Comes with the next add-on update"); return }
                lastActAt = SystemClock.uptimeMillis()
                // Log Out / Exit stay for the game's countdown (Spells' document); Macros / Edit Mode open the game's own window: go
                if (a.item.key != "logout" && a.item.key != "quit") close("Game Menu entry")
            }
            is GameMenuModel.Act.Game -> {
                // gm3 (the user's pick A): the wheel goes; once the controller is let go, the game's Menu button, then its own button
                Log.i(TAG, "pause: game menu ${a.item.key} -> the game's own menu (its Menu button)")
                gameWant = a.item.key; gameMicro = a.micro; gameWantAt = SystemClock.uptimeMillis()
                menuPending = true
                close("Game Menu: the game's own menu")
                postDelayed({ menuEscape("no answer to the free in $MENU_ESC_MS ms") }, MENU_ESC_MS)
            }
            is GameMenuModel.Act.Escape -> {
                // no clean route (the user's "Escape fallback"): the menu folds, the controller goes, the game's own menu opens on top
                Log.i(TAG, "pause: game menu ${a.item.key} -> the game's own menu (Escape)")
                menuPending = true
                close("Game Menu: the game's own menu")
                postDelayed({ menuEscape("no answer to the free in $MENU_ESC_MS ms") }, MENU_ESC_MS)
            }
            GameMenuModel.Act.Cancel -> {
                val sent = TapBridge.tap(context, questsPad(), GameMenuModel.ROW, GameMenuModel.COL_CANCEL) { why -> Log.i(TAG, "pause: game menu cancel refused ($why)") }
                Log.i(TAG, "pause: game menu cancel ${if (sent) "sent" else "NOT sent"}")
                if (sent) lastActAt = SystemClock.uptimeMillis()
            }
        }
        invalidate()
    }

    /** the Game Menu's ONE Escape press (GameInput: closes a chat box first if one is open), once */
    private fun menuEscape(why: String) {
        if (!menuPending) return
        menuPending = false
        if (gameWant != null) { gameMenuTap(why); return }
        val sent = GameInput.escape()
        Log.i(TAG, "pause: menu Escape ${if (sent) "sent" else "NOT sent"} ($why)")
        if (!sent) { hintText = "Couldn't reach the game"; hintAt = SystemClock.uptimeMillis(); if (!isOpen) visibility = VISIBLE; invalidate() }
    }

    /** gm3: the entry asked for through the game's own menu, its Menu button's box, and when (0 = none) */
    private var gameWant: String? = null
    private var gameMicro: GameMenuModel.Box? = null
    private var gameWantAt = 0L
    /** gm3: a fight (the host's): said when the game's menu does not come */
    var inFight: () -> Boolean = { false }
    /** feat/legacy-room: the Legacy slice's grey line (LegacyModel.wheelOff of the add-on's last `legacy` document); null = live */
    var legacyOff: () -> String? = { null }

    /** gm3 step 1: the game's Menu micro button, as a finger would press it (the game opens its own menu) */
    private fun gameMenuTap(why: String) {
        val m = gameMicro ?: return gameFailed("no Menu button")
        val sent = TapBridge.tapGame(context, questsPad(), m.cx, m.cy, "the game's Menu button") { w -> Log.i(TAG, "pause: Menu button tap refused ($w)") }
        Log.i(TAG, "pause: the game's Menu button ${if (sent) "tapped" else "NOT tapped"} for $gameWant ($why)")
        if (!sent) { gameFailed("not tapped"); return }
        postDelayed({ if (gameWant != null) gameFailed("the game's menu did not open") }, GAME_MENU_WAIT_MS)
    }
    /** gm3 step 2: the game's menu is up: its own Options / AddOns / Support button */
    private fun gameShown(msg: JSONObject) {
        val key = gameWant ?: return
        if (SystemClock.uptimeMillis() - gameWantAt > GAME_WANT_MS) { gameWant = null; return }
        gameWant = null
        val b = GameMenuModel.target(msg, key) ?: run { showHint("The game's menu has no ${key.replaceFirstChar { it.uppercase() }} now"); return }
        val sent = TapBridge.tapGame(context, questsPad(), b.cx, b.cy, "the game's $key button") { w -> Log.i(TAG, "pause: $key tap refused ($w)") }
        Log.i(TAG, "pause: the game's $key button ${if (sent) "tapped" else "NOT tapped"}")
        if (!sent) showHint("Couldn't reach the game")
    }
    private fun gameFailed(why: String) {
        if (gameWant == null) return
        gameWant = null
        Log.i(TAG, "pause: game menu route failed ($why)")
        // the user (via tracking): "In combat, say why nothing happens instead of failing silently"
        showHint(if (inFight()) "Not during a fight: the game keeps its menu closed" else "The game's menu didn't open")
    }
    /** pk3: a line from elsewhere about a pick made on the wheel (a refused Polestar Skip / Previous): on the wheel's line while it is
     *  open, else where the game's red line stands once it has gone, in any room (Tr.t: ES / FR) */
    fun note(text: String) { if (live()) say(text) else showHint(text) }
    private fun showHint(text: String) {
        hintText = text; hintAt = SystemClock.uptimeMillis(); if (!isOpen) visibility = VISIBLE; invalidate()
    }

    /** the preview only: draw the motion frozen at this t (ms along the open), -1 = live */
    var previewT = -1f

    private fun tNow(): Float {
        if (previewT >= 0f) return previewT
        val now = SystemClock.uptimeMillis()
        // smoothness D (the user 2026-10-08): the kit's 600 / 380 ms motion plays in 420 / 266 ms (SPEED), its choreography unchanged
        if (closingFrom >= 0f) return closingFrom - (now - closingAt) * (UiKit.PAUSE_OPEN_MS / UiKit.PAUSE_CLOSE_MS) * SPEED
        return (now - openedAt) * SPEED
    }

    /** f-pause-bars: the bottom of Home's controller in this view's px when the menu opens over Home, else 0 (the host's) */
    var barsBottom: (() -> Float)? = null

    /** a finger held on the hub (uptime ms), 0 = none: it sinks and stays sunk, its gold comes, until it lifts */
    private var hubHeldAt = 0L
    /** B / the hub's press (uptime ms): the hub plays it out as it glides home after the wheel has gone, 0 = none */
    private var pressedAt = 0L
    /** the close's glide of the hub back onto the bar's disc (uptime ms), 0 = none ([GLIDE_MS]) */
    private var glideAt = 0L

    /** the press's depth [dt] ms after it (Strip.pushNow: in 70 ms, out 160 ms on the bar's curve) */
    private fun pushAt(dt: Float): Float = when {
        dt < 0f -> 0f
        dt < UiKit.CR_PRESS_IN_MS -> dt / UiKit.CR_PRESS_IN_MS
        else -> 1f - pressCurve.getInterpolation(((dt - UiKit.CR_PRESS_IN_MS) / UiKit.CR_PRESS_OUT_MS).coerceIn(0f, 1f))
    }
    /** the press's gold flash [dt] ms after it (Strip.goldNow's, quicker: held to [PRESS_GOLD_HOLD_MS], gone by [PRESS_SHOW_MS]) */
    private fun goldAt(dt: Float): Float =
        if (dt < PRESS_GOLD_HOLD_MS) 1f else 1f - pressCurve.getInterpolation(((dt - PRESS_GOLD_HOLD_MS) / (PRESS_SHOW_MS - PRESS_GOLD_HOLD_MS)).coerceIn(0f, 1f))
    /** the hub's gold now: a held finger's (in over 120 ms, Strip's GOLD_IN), else none */
    private fun hubGold(): Float = if (hubHeldAt == 0L) 0f else ((SystemClock.uptimeMillis() - hubHeldAt) / 120f).coerceIn(0f, 1f)

    private fun hubDown(): Float {
        if (hubHeldAt != 0L) return ((SystemClock.uptimeMillis() - hubHeldAt) / UiKit.CR_PRESS_IN_MS).coerceIn(0f, 1f)
        if (hubPressAt == 0L) return 0f
        val dt = (SystemClock.uptimeMillis() - hubPressAt).toFloat()
        if (dt < UiKit.CR_PRESS_IN_MS) return dt / UiKit.CR_PRESS_IN_MS
        return 1f - pressCurve.getInterpolation(((dt - UiKit.CR_PRESS_IN_MS) / UiKit.CR_PRESS_OUT_MS).coerceIn(0f, 1f))
    }

    private val pHint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 34f; color = Theme.gold; textAlign = android.graphics.Paint.Align.CENTER }

    private fun slices(): List<UiKit.PauseSlice?> { psState(); return flow.slices().map { it?.let { s -> UiKit.PauseSlice(s.key, s.label, s.enabled) } } }
    /** pk1: the Polestar slices follow the Map's state (a skip made from the wheel: Previous lights at the next frame) */
    private fun psState() {
        val (sk, pv) = runCatching { polestar() }.getOrDefault(false to false); flow.psSkip = sk; flow.psPrev = pv
        // feat/wheel-game-windows: the game windows' greys follow the add-on's last `gwin` and the fight, at every frame
        val fight = runCatching { inFight() }.getOrDefault(false)
        flow.winOff = GameWindows.KEYS.mapNotNull { k -> GameWindows.offLine(k, GameWindows.doc, fight)?.let { k to it } }.toMap()
        flow.djHidden = GameWindows.djHidden(GameWindows.doc)                 // feat/dj-pad: no DungeonJournal, no slice
        flow.legacyOff = runCatching { legacyOff() }.getOrNull()       // feat/legacy-room: greyed with the game's line until unlocked
    }

    override fun onDraw(c: Canvas) {
        if (!isOpen && glideAt != 0L) {
            val now = SystemClock.uptimeMillis()
            val p = (now - glideAt) / GLIDE_MS
            if (p < 1f) {
                // the arrival run backward from the hub's red (GLIDE_FROM), on the bar's curve: it ends exactly on the bar's Home disc
                val (disc, size) = discHere()
                val dt = if (pressedAt != 0L) (now - pressedAt).toFloat() else -1f
                UiKit.pauseHubGlide(c, RectF(0f, 0f, width.toFloat(), height.toFloat()), disc, size,
                    GLIDE_FROM * (1f - pressCurve.getInterpolation(p)), if (dt >= 0f) pushAt(dt) else 0f, if (dt >= 0f) goldAt(dt) else 0f,
                    left = HomePauseModel.TRACKPAD_WORD, right = HomePauseModel.KEYBOARD_WORD)
                postInvalidateOnAnimation()
                return
            }
            pressedAt = 0L; glideAt = 0L
            Log.i("WCLOG", "pause: CLOSED (the hub landed on the bar)")
            strip.homeLifted = false
            if (!menuHint()) { visibility = GONE; return }
        }
        if (!isOpen) {
            // the Game Menu's line alone, where the game's red line stands (UiKit.pauseRadial's y), then gone
            if (!menuHint()) { if (hintAt != 0L) { hintAt = 0L; visibility = GONE }; return }
            UiKit.asBody(pHint)
            c.drawText(Tr.t(hintText), width / 2f, HINT_Y, pHint)
            redrawIn(250L)
            return
        }
        val t = tNow()
        if (closingFrom >= 0f && t <= 0f) { done(); return }
        gm?.let { m ->
            // THE GAME MENU on the cleared stage (Home's panels stay out, the wheel is gone)
            onSlide(UiKit.PAUSE_OPEN_MS)
            val screen = RectF(0f, 0f, width.toFloat(), height.toFloat())
            val cnt = m.count
            if (cnt != null) UiKit.gameCountdown(c, screen, cnt.kind == "quit", cnt.left, 0, gmPressed)   // one Cancel: never the game's "Exit now" (ForceQuit)
            else {
                UiKit.gameMenu(c, screen, m.rows.map { it?.let { r -> UiKit.GameMenuItem(r.label, r.on) } }, m.cursor, gmPressed)
                val asking = m.asking
                if (asking != null && m.askLine(SystemClock.uptimeMillis()) != null) {
                    // f-pause-art: the question as the game asks it - its own StaticPopup, the A / B glyph hints under the words
                    val bw = 640f; val bh = 210f
                    val box = RectF(width / 2f - bw / 2f, height - 24f - bh, width / 2f + bw / 2f, height - 24f)
                    UiKit.dialog(c, box)
                    val tp = UiKit.bodyPaint(34f, android.graphics.Color.WHITE).apply { textAlign = android.graphics.Paint.Align.CENTER }
                    c.drawText(Tr.t(if (asking == "quit") "Exit the game?" else "Log out now?"), box.centerX(), box.top + 78f, tp)
                    UiKit.hints(c, box.centerX() + 150f, box.bottom - 56f, UiKit.okGlyph() to "Yes", UiKit.backGlyph() to "No")
                    redrawIn(250L)
                } else {
                    val ask = m.askLine(SystemClock.uptimeMillis()) ?: line
                    if (ask != null) { UiKit.asBody(pHint); c.drawText(Tr.t(ask), width / 2f, height - ASK_Y_UP, pHint); redrawIn(250L) }
                }
            }
            return
        }
        val tt = t.coerceIn(0f, UiKit.PAUSE_OPEN_MS)
        onSlide(tt); slidT = tt
        // the game's red error line: held ~2 s, then 0.5 s out (UIErrorsFrame)
        val lineFor = SystemClock.uptimeMillis() - lineAt
        if (line != null && lineFor > LINE_MS + LINE_FADE_MS) line = null
        val lineAlpha = if (lineFor <= LINE_MS) 1f else (1f - (lineFor - LINE_MS).toFloat() / LINE_FADE_MS).coerceIn(0f, 1f)
        val screen = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val (disc, size) = discHere()
        val moving = UiKit.pauseRadial(c, screen, disc, size, slices(), flow.page, flow.pointed, flow.heldOption, tt, hubDown(), line,
            lineAlpha = lineAlpha, pickGlyph = flow.pickA, left = HomePauseModel.TRACKPAD_WORD, right = HomePauseModel.KEYBOARD_WORD,
            hubGold = hubGold(), hubGlyph = if (single) UiKit.okGlyph() else null)
        // feat/pause-power: the power button in the top-right corner, in with the top row (440 .. 600 of the open); its prompt over all
        // (the prompt dims the stage; the button stays bright over it, in its gold box, while its prompt is up)
        val saveWait = savingNow()                                      // issue 644: the game's own save first
        if (power.busy) UiKit.pausePowerPrompt(c, screen, PausePower.context(powerStream),
            closing = if (power.state == PausePower.State.CLOSING) (if (saveWait) ExitNow.SAVING_LINE else PausePower.closing(powerStream)) else null,
            pressed = powerPressed, closeNow = saveWait)
        val cornersIn = ((tt - 440f) / 160f).coerceIn(0f, 1f)
        UiKit.pausePower(c, screen, cornersIn, down = powerDown, lit = power.busy)
        // the corners (the user, 2026-11-24): Edit in the top-right corner, under the prompt's dim while it asks
        if (!power.busy) UiKit.pauseEdit(c, screen, cornersIn, down = editDown)
        // single screen mode's button below Edit (the user, 2026-11-25), only while a second screen exists; its picture = where it goes
        if (!power.busy && SingleScreen.offered) UiKit.pauseScreens(c, screen, cornersIn, down = screensDown, single = single)
        if (power.state == PausePower.State.CLOSING) redrawIn(50L)       // the spinner turns
        // issue 644 (the owner's pick 2026-12-01, "Cancel the exit"): the player cancelled the game's countdown - the prompt and the
        // wheel go, the player stays in the game
        if (power.state == PausePower.State.CLOSING && ExitNow.cancels != powerCancels) post { exitCalledOff() }
        // the open runs to its end whatever the kit says (its "moving" covers the wheel only, the panels slide too)
        if (moving || tt < UiKit.PAUSE_OPEN_MS || closingFrom >= 0f || hubPressAt != 0L || hubHeldAt != 0L || line != null) postInvalidateOnAnimation()
    }

    /** the bar's Home disc, in this view's coordinates: its middle and its width (the hub rises from it) */
    private fun discHere(): Pair<PointF, Float> {
        // single screen mode with no room under the wheel (the bar is not shown): the hub rises from the screen's bottom middle
        if (single && !strip.isShown) return PointF(width / 2f, height - Strip.HEIGHT / 2f) to 140f
        val r = strip.place(Room.HOME) ?: return PointF(width / 2f, height - 80f) to 140f
        val a = IntArray(2); val b = IntArray(2)
        strip.getLocationOnScreen(a); getLocationOnScreen(b)
        // the bar slides down meanwhile; the disc rises from where it stood at rest
        return PointF(r.centerX() + a[0] - b[0], r.centerY() + a[1] - b[1] - strip.translationY) to r.width()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isOpen) return false           // the Game Menu's line takes no touch
        if (!live()) return true
        gm?.let { m ->
            val screen = RectF(0f, 0f, width.toFloat(), height.toFloat())
            val cnt = m.count
            val hit = if (cnt != null) UiKit.gameCountdownHit(screen, cnt.kind == "quit", e.x, e.y)
                      else UiKit.gameMenuHit(screen, m.rows.map { it?.let { r -> UiKit.GameMenuItem(r.label, r.on) } }, e.x, e.y)
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { gmPressed = if (cnt == null && hit >= 0) hit else -1; invalidate() }
                MotionEvent.ACTION_UP -> {
                    gmPressed = -1
                    when {
                        // the countdown: its one Cancel (the exit's "Exit now" is never drawn: no ForceQuit from our side)
                        cnt != null -> if (hit == 0) gmAct(GameMenuModel.Act.Cancel)
                        hit == UiKit.GAME_MENU_BACK -> close("Game Menu: Back")
                        hit >= 0 -> gmAct(m.a(SystemClock.uptimeMillis(), hit))
                    }
                    invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { gmPressed = -1; invalidate() }
            }
            return true
        }
        // feat/pause-power: THE PROMPT takes every touch while it shows (Cancel / Close / outside = Cancel); the button opens it
        val scr = RectF(0f, 0f, width.toFloat(), height.toFloat())
        if (power.busy) {
            val hit = UiKit.pausePowerPromptHit(scr, e.x, e.y)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { powerPressed = if (hit >= 0 && (power.asking || (hit == UiKit.POWER_CLOSE && savingNow()))) hit else -1; invalidate() }
                MotionEvent.ACTION_MOVE -> if (powerPressed >= 0 && hit != powerPressed) { powerPressed = -1; invalidate() }
                MotionEvent.ACTION_UP -> {
                    powerPressed = -1
                    if (hit == UiKit.POWER_CLOSE && savingNow()) closeNow("touch") else powerAct(power.touch(hit), "touch")
                }
                MotionEvent.ACTION_CANCEL -> { powerPressed = -1; invalidate() }
            }
            return true
        }
        // the corner's Edit: a finger lifted on it = X
        val onEdit = UiKit.pauseEditHit(scr, e.x, e.y)
        if (editDown || (onEdit && e.actionMasked == MotionEvent.ACTION_DOWN)) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { editDown = true; invalidate() }
                MotionEvent.ACTION_MOVE -> if (!onEdit) { editDown = false; invalidate() }
                MotionEvent.ACTION_UP -> { editDown = false; if (onEdit) editPress("touch") else invalidate() }
                MotionEvent.ACTION_CANCEL -> { editDown = false; invalidate() }
            }
            return true
        }
        // single screen mode's button below Edit: a finger lifted on it = Y (only while it is drawn: a second screen exists)
        val onScreens = SingleScreen.offered && UiKit.pauseScreensHit(scr, e.x, e.y)
        if (screensDown || (onScreens && e.actionMasked == MotionEvent.ACTION_DOWN)) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { screensDown = true; invalidate() }
                MotionEvent.ACTION_MOVE -> if (!onScreens) { screensDown = false; invalidate() }
                MotionEvent.ACTION_UP -> { screensDown = false; if (onScreens) screensPress("touch") else invalidate() }
                MotionEvent.ACTION_CANCEL -> { screensDown = false; invalidate() }
            }
            return true
        }
        val onPower = UiKit.pausePowerHit(scr, e.x, e.y)
        if (powerDown || (onPower && e.actionMasked == MotionEvent.ACTION_DOWN)) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { powerDown = true; invalidate() }
                MotionEvent.ACTION_MOVE -> if (!onPower) { powerDown = false; invalidate() }
                MotionEvent.ACTION_UP -> { powerDown = false; if (onPower) powerAct(power.press(powerRefusal()), "touch") else invalidate() }
                MotionEvent.ACTION_CANCEL -> { powerDown = false; invalidate() }
            }
            return true
        }
        // a finger on the hub holds it down (the bar's press, held) until it lifts there (B's close) or slides off
        val onHub = UiKit.pauseRadialHit(RectF(0f, 0f, width.toFloat(), height.toFloat()), e.x, e.y) == UiKit.PAUSE_HUB
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (onHub) { hubHeldAt = SystemClock.uptimeMillis(); invalidate() }
            MotionEvent.ACTION_MOVE -> if (hubHeldAt != 0L && !onHub) { hubHeldAt = 0L; invalidate() }
            MotionEvent.ACTION_CANCEL -> { hubHeldAt = 0L; invalidate() }
        }
        if (e.action == MotionEvent.ACTION_UP) {
            val screen = RectF(0f, 0f, width.toFloat(), height.toFloat())
            val opt = UiKit.pauseOptionHit(screen, e.x, e.y)
            val turn = UiKit.pausePageHit(screen, e.x, e.y)
            when {
                // a tap on "Emotes" / "Sit / Stand" = that D-pad option pressed and let go; on LB / RB = the page
                opt >= 0 -> { act(flow.dpad(opt, true)); act(flow.dpad(opt, false)) }
                turn != 0 -> flow.turn(turn)
                else -> {
                    val s = UiKit.pauseRadialHit(screen, e.x, e.y)
                    // single screen mode: a tap on the dim beside the centred panel (the game's side strips) closes the wheel
                    if (single && s == -1 && dimAt(e.x)) close("the dim")
                    else act(flow.touch(if (s == UiKit.PAUSE_HUB) HomePauseModel.HUB else s))
                }
            }
            hubHeldAt = 0L
            invalidate()
        }
        return true        // the wheel takes every touch while it shows
    }

    /** single screen mode: [x] lies on the dim beside the centred 1240-wide panel (SingleScreen.panelBox's sides) */
    private fun dimAt(x: Float): Boolean {
        val b = SingleScreen.panelBox(width, height)
        return x < b[0] || x >= b[2]
    }

    companion object {
        const val TAG = "WCHOME"
        const val GUEST = "radial"
        const val CONFIRM_MS = 4_000L
        /** the Game Menu's Escape goes this long after the pick at the latest (the free's answer took 90-370 ms on b65) */
        const val MENU_ESC_MS = 600L
        /** #306: a free of the pause's own takes the shared guest's free answer for this long after it went (its tries, 4 x 350 ms, fit) */
        const val FREE_ANSWER_MS = 2_000L
        /** gm3: the game's menu should show this soon after the Menu button's tap; a "shown" later than [GAME_WANT_MS] is not ours */
        const val GAME_MENU_WAIT_MS = 1_500L
        const val GAME_WANT_MS = 3_000L
        /** the user 2026-10-09: "the animation for it needs to be WAAAAAAY faster": the kit's 600 ms open plays in 120 ms */
        const val SPEED = 600f / 120f
        const val HINT_Y = 64f
        /** the Game Menu's question ("Log Out? Press A again") above the bottom edge */
        const val ASK_Y_UP = 60f
        const val LINE_MS = 2_000L
        const val LINE_FADE_MS = 500L
        /** the hub's press after the wheel has gone: its gold held this long, the press over by [PRESS_SHOW_MS] (Strip's 0.8 s, quicker) */
        const val PRESS_GOLD_HOLD_MS = 90f
        const val PRESS_SHOW_MS = 210f        // f-one-disc: the gold gone as the hub lands on the bar (GLIDE_MS)
        /** f-one-disc: the hub's glide home after a close, and where along its arrival it starts (the red landed, UiKit.pauseDisc) */
        const val GLIDE_MS = 220f
        const val GLIDE_FROM = 460f
    }
}
