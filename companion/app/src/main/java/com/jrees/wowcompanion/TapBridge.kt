package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Point
import android.graphics.PointF
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import org.json.JSONObject
import java.io.DataOutputStream
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The INPUT half of the bridge: the app talks to the addon with ONE TAP on the top screen.
 *
 * An addon cannot receive anything from outside the game (no sockets, no file reads, no clipboard
 * read), and typed chat is broken on this device: Android's keyboard system swallows the characters
 * once the game's edit box has focus. So the addon (TapPad.lua) owns a grid of invisible buttons and
 * publishes where it is; a tap there arrives in the game as a mouse click (GameNative touchscreen
 * mode), and the button's OnClick runs. PROVEN on the Thor: 69 ms, exact to the pixel, no chat box,
 * the controller stays in play mode.
 *
 * THE GRID IS PUBLISHED IN THE GAME'S OWN PIXELS, NOT THE DISPLAY'S. The game renders at 960x540
 * here and GameNative scales it 2x onto the 1920x1080 panel, so every coordinate is converted with
 * the pixel size the addon reports alongside it -- never a constant, because a resolution or UI
 * scale change moves the whole grid and the addon re-publishes it.
 *
 * One serial worker, so two rooms' taps can never interleave into a sequence. A call is one tap, or
 * ([taps]) the few taps that make up ONE game action: a no-action pick and then the action, as the
 * Thor lock allows ("one touch = one game action; a no-action pick tap may come first").
 */
object TapBridge {
    // ---------------------------------------------------------------- the tap history (2026-11-04: "my mouse cursor is still on screen
    // visibly flashing around"; every batch is a mouse click on the top screen, and logcat rotates within a minute here): one line per
    // batch, its rows and cells, in /sdcard/WowCompanion/logs/taps.log, capped like login.log (past 1500 lines the last 800 stay)
    // 1.0.29 key-lag review: the append ran on the tap worker BEFORE every batch's taps (a FUSE write in front of each tap); now the
    // line is queued and the background log writer appends it (BgAppend), the cap kept there
    private var tapWrites = 0
    private val tapLog = BgAppend({ java.io.File("/sdcard/WowCompanion/logs/taps.log") }, write = { f, lines, _ ->
        f.parentFile?.let { if (!it.isDirectory) it.mkdirs() }
        f.appendText(lines.joinToString("\n", postfix = "\n"))
        tapWrites += lines.size
        if (tapWrites >= 50) {
            tapWrites = 0
            val all = f.readLines()
            if (all.size > 1500) {
                val tmp = java.io.File(f.path + ".part")
                tmp.writeText(all.takeLast(800).joinToString("\n", postfix = "\n"))
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            }
        }
    })
    private fun tapHistory(what: String) {
        runCatching { tapLog.add("${java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())} $what") }
    }

    /** fix/1492-feedback: a note in the tap log beside the taps (where they landed, a restore that got no answer): the file survives a
     *  rolled logcat (test 1492's WC lines were gone by the time the log was read) */
    fun note(line: String) {
        tapHistory("# $line")
        // issue 714: the press results among the notes (Desktop's refusals and cut batches, posted presses unseen, re-sends, landings
        // and the stream's fit), kept in memory for the problem report - made text-free first (ProblemReport.pressNote: letter cells
        // hidden, the add-on's ring of presses never kept)
        runCatching {
            val kept = ProblemReport.pressNote(line) ?: return
            val clock = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            synchronized(pressNotes) { pressNotes.addLast("$clock $kept"); while (pressNotes.size > PRESS_NOTES) pressNotes.removeFirst() }
        }
    }

    /** issue 714: the newest [PRESS_NOTES] press results (text-free, oldest first), for the problem report; read-only */
    fun recentNotes(): List<String> = synchronized(pressNotes) { pressNotes.toList() }
    const val PRESS_NOTES = 20
    private val pressNotes = ArrayDeque<String>()

    /** the L1 key channel: OFF since the Alt+F4 closes (2026-10-09), see the batch send below */
    private const val KEYS_ON = false

    // ---------------------------------------------------------------- L1's handshake + sweep (TapPad pad10c)
    /** this game session's key token, from a CURRENT "padkeytest" answer to our click on keytest's cell 0; null = no keys */
    @Volatile private var keySession: String? = null
    @Volatile private var askedAt = 0L

    /** CompanionHost routes every "padkeytest" document here. Only a CURRENT handshake answer counts (a replayed one proves nothing) */
    fun onKeyTest(msg: JSONObject, current: Boolean) {
        if (!current || !msg.optBoolean("on", false)) return
        val s = msg.optString("s", "")
        keySession = if (msg.optBoolean("bound", false) && msg.optString("mods") == TapKeys.MODS && s.isNotEmpty()) s else null
        Log.i(TAG, "keys: handshake ${keySession ?: "refused"} (rows ${msg.optInt("rows")}, cols ${msg.optInt("cols")})")
    }

    private fun askHandshake(ctx: Context, pad: JSONObject?) {
        val now = SystemClock.uptimeMillis()
        if (now - askedAt < 10_000L) return
        askedAt = now
        taps(ctx, pad, listOf("keytest" to 0))       // a CLICK: keytest's cell 0 does nothing in the game but answer
    }

    /**
     * THE SWEEP (the probe, on the user's word; works with KEYS_ON off): inside the launcher only. A click on keytest's cell 0 (the
     * handshake, which also starts the add-on's 30 s trace), then -- once THIS session's answer is in (up to 3 s) -- every row key
     * alone and keytest's row key with each column key, [gapMs] apart. Nothing in the game reacts; the add-on reports each key it
     * heard ("padkeytest"), so a lost key, or one with a side effect, shows on its own. [onDone] gets a one-line outcome.
     */
    fun keySweep(ctx: Context, pad: JSONObject?, gapMs: Long = 300L, onDone: (String) -> Unit = {}) {
        if (InputSink.sink == null) { onDone("not inside the launcher: no sweep"); return }
        if (TapKeys.session(pad) == null) { onDone("the add-on publishes no keys (pad10c not loaded or nothing bound)"); return }
        keySession = null
        askedAt = SystemClock.uptimeMillis()
        if (!taps(ctx, pad, listOf("keytest" to 0))) { onDone("the handshake click was refused"); return }
        worker.execute {
            val until = SystemClock.uptimeMillis() + 3_000L
            while (keySession == null && SystemClock.uptimeMillis() < until) Thread.sleep(50)
            val script = TapKeys.sweep(pad, gapMs, keySession)
            if (script == null) { onDone("no handshake from this session (or the document's token is stale): no keys sent"); return@execute }
            Log.i(TAG, "keys: sweep of ${script.lines().count { it.startsWith("wckeys") }} keys, ${gapMs} ms apart")
            RootShell.run(script) { r -> onDone(if (r.exit == 0) "sweep sent" else "sweep refused (exit ${r.exit})") }
        }
    }
    private const val TAG = "TapBridge"
    private val worker = Executors.newSingleThreadExecutor()
    private var display0: Point? = null      // only ever holds a VALIDATED size
    /** issue 740: display 0's last read (landscape) when TapShape.panelRefusal refused it, and why; null = the last one was trusted */
    private class Untrusted(val w: Int, val h: Int, val why: String)
    @Volatile private var untrusted: Untrusted? = null

    /**
     * The display DS Forever's own window is on, written by DsForeverScreen when its Presentation
     * opens or closes. [gameDisplay] uses it to recognise a wrong read for what it is.
     * PR #256 review: a change of display also drops the cached size (the Presentation moved without a
     * display being added or removed), so the next read is checked against the screen it is on now.
     */
    @Volatile var companionDisplayId: Int = Display.INVALID_DISPLAY
        set(v) { if (v != field) display0 = null; field = v }

    /** display 0's validated panel size, landscape, for callers outside this object (HomeLoginWatch) */
    fun gamePanel(ctx: Context): Point? = gameDisplay(ctx)

    /** drop the cached size: a display was added or removed, so it is worth reading again */
    fun forgetPanel() { display0 = null }

    /**
     * Issue 717 review: display [displayId] changed (DsForeverScreen's listener). A Fold folding or unfolding keeps display 0 and only
     * changes its mode, so no display is added or removed: the cached size is dropped here when display 0 now reads another shape and
     * one of the two is near-square (TapShape.forgetOnChange). The Thor and the Duo never drop it (never near-square; a wrong read is
     * panelRefusal's), so their taps are exactly as before.
     */
    fun displayChanged(ctx: Context, displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        val cached = display0 ?: return
        runCatching {
            val dm = ctx.getSystemService(DisplayManager::class.java) ?: return
            val mode = dm.getDisplay(Display.DEFAULT_DISPLAY)?.mode ?: return
            val w = maxOf(mode.physicalWidth, mode.physicalHeight); val h = minOf(mode.physicalWidth, mode.physicalHeight)
            if (TapShape.forgetOnChange(cached.x to cached.y, w to h, TapShape.panelRefusal(w, h, companionPanel(dm), otherPanels(dm)))) {
                display0 = null
                Log.i(TAG, "display 0 changed shape (${cached.x}x${cached.y} -> ${w}x$h): its size is read again")
            }
        }.onFailure { Log.w(TAG, "display 0 change unreadable: ${it.message}") }
    }

    /** the companion screen's own panel, landscape, or null while it is not up or cannot be read */
    private fun companionPanel(dm: DisplayManager): Pair<Int, Int>? {
        val id = companionDisplayId
        if (id == Display.INVALID_DISPLAY || id == Display.DEFAULT_DISPLAY) return null
        val m = dm.getDisplay(id)?.mode ?: return null
        return maxOf(m.physicalWidth, m.physicalHeight) to minOf(m.physicalWidth, m.physicalHeight)
    }

    /** every screen but display 0, landscape (PR #256 review: the guard while the companion screen is not known) */
    private fun otherPanels(dm: DisplayManager): List<Pair<Int, Int>> = dm.displays.filter { it.displayId != Display.DEFAULT_DISPLAY }
        .mapNotNull { d -> d.mode?.let { m -> maxOf(m.physicalWidth, m.physicalHeight) to minOf(m.physicalWidth, m.physicalHeight) } }

    /**
     * The top screen's size in the pixels `input -d 0 tap` uses, or null when it cannot be trusted.
     *
     * NEVER `getRealSize` / `getRealMetrics` on DEFAULT_DISPLAY. On the Thor that answer is
     * NON-DETERMINISTIC: the app lives on display 4, and the call intermittently returns the BOTTOM
     * screen's 1240x1080. It used to be asked once and cached, so one unlucky app start aimed EVERY tap of
     * EVERY room at x * 1240/1920, about 130 game px left of the grid. That is what happened all morning
     * on 2026-09-28; the mouse diagnostic proved it to the half-pixel (taps at game x 234 / 238.5 for cells
     * at 363 / 369, heights exact). The dual-screen crop project hit the same quirk and fixed it this way:
     * read the display's stable PHYSICAL MODE (the panel itself, not a per-app adjusted metric) and turn
     * it landscape. On the Thor display 0's mode is 1080x1920, used as 1920x1080.
     */
    private fun gameDisplay(ctx: Context): Point? {
        display0?.let { return it }
        val p = try {
            val dm = ctx.getSystemService(DisplayManager::class.java) ?: return null
            val mode = dm.getDisplay(Display.DEFAULT_DISPLAY)?.mode ?: return null
            val w = maxOf(mode.physicalWidth, mode.physicalHeight)
            val h = minOf(mode.physicalWidth, mode.physicalHeight)
            // What the 2026-09-28 bug was: display 0's size came back as the COMPANION screen's. So the
            // COMPANION SCREEN'S SIZE is what gets excluded here -- not "any panel bigger than display 0",
            // which was the old rule and is simply false on a handheld whose second screen is a LARGER
            // external panel. On a Retroid Pocket Nova with the Dual Screen Add-on display 0 is 1280x960
            // and the add-on is 1920x1080, so the old rule refused every tap the app ever made.
            // PR #256 review: while the companion screen is not known (before its Presentation opens, after hide(), Swap screens'
            // activity on display 0) a read that equals ANY other screen's panel is refused instead - the Thor's old protection
            // during startup, and still a pass on the Nova (1280x960 against 1920x1080). The rule itself: TapShape.panelRefusal
            val why = TapShape.panelRefusal(w, h, companionPanel(dm), otherPanels(dm))
            // issue 740: on two screens of one size (a Retroid Pocket 6 + the add-on) EVERY read is refused here and the tap still goes
            // ([gamePoint] aims without it), so it is said once per reason, not per tap
            if (why != null && why != untrusted?.why) Log.w(TAG, "display 0 not trusted: $why")
            untrusted = if (why != null && w > 0 && h > 0) Untrusted(w, h, why) else null
            if (why == null) Point(w, h) else null
        } catch (t: Throwable) {
            Log.w(TAG, "display 0 size unreadable: ${t.message}")
            null
        }
        if (p != null) {
            display0 = p
            Log.i(TAG, "display 0 = ${p.x}x${p.y} (physical mode, landscape)")
        }
        return p
    }

    /** issue 740: the problem report's line, every screen's size as it is now (landscape) and the taps refused for them, by reason */
    fun sizesLine(ctx: Context): String {
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val m = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.mode
        return TapShape.sizesLine(m?.let { maxOf(it.physicalWidth, it.physicalHeight) to minOf(it.physicalWidth, it.physicalHeight) },
            dm?.let { otherPanels(it) }.orEmpty())
    }

    /** issue 595: the landscape shape of the display Swap screens moved the game to, null when the game is on display 0 (or unreadable) */
    private fun swappedShape(ctx: Context): Double? {
        val id = ScreenSwap.gameDisplay
        if (id == Display.DEFAULT_DISPLAY) return null
        return runCatching {
            ctx.getSystemService(DisplayManager::class.java)?.getDisplay(id)?.mode
                ?.let { m -> maxOf(m.physicalWidth, m.physicalHeight).toDouble() / minOf(m.physicalWidth, m.physicalHeight) }
        }.getOrNull()
    }

    /** display-pixel centre of cell [op, col], or null when the pad does not describe it */
    fun cellCentre(ctx: Context, pad: JSONObject?, op: String, col: Int): PointF? = cellAim(ctx, pad, op, col)?.first

    /**
     * Cell [op, col]'s tap: its display point and what was meant (the row's top and height, the game y aimed at), or null.
     * fix/stream-row-offset: the row's top is the add-on's own word - pad23's `off` (where its cells really stand) when it names the
     * row, else the grid (y + row x ch); on the stream the aim goes through [TapCal]'s measured fit (none in Local: as before).
     */
    private fun cellAim(ctx: Context, pad: JSONObject?, op: String, col: Int, batch: Long = 0L, retry: Boolean = false): Pair<PointF, TapCal.Aim>? {
        if (pad == null) return null
        val rows = pad.optJSONObject("rows") ?: return null
        if (!rows.has(op)) return null
        val row = rows.optInt(op, -1)
        val cw = pad.optDouble("cw", 0.0); val ch = pad.optDouble("ch", 0.0)
        if (row < 0 || cw <= 0 || ch <= 0) return null
        if (col < 0 || col >= pad.optInt("cols", 0)) return null
        val real = pad.optJSONObject("off")?.let { o -> if (o.has(op)) o.optDouble(op, Double.NaN).takeIf { !it.isNaN() } else null }
        val top = real ?: (pad.optDouble("y", 0.0) + row * ch)
        // 1.0.21 (streaming, measured on the PC: a row's centre is a PIXEL BOUNDARY - 2-game-px rows - and Windows' absolute mouse maps
        // over 0..height-1, so the click fell on the row above): half a game pixel past the centre, inside the cell's lower pixel
        // (TapCal.cellY without a fit); with the stream's fit, the pixel the game sees nearest the row's centre
        // fix/stream-row-center: on the stream, plus the row's learned nudge (TapCal.landed: half a row toward its centre pixel)
        val stream = PlayGate.streamingNow()
        val nudge = if (stream) TapCal.nudge(op, top) else 0.0
        val gy = TapCal.cellY(top, ch, if (stream) TapCal.current(pad) else null) + nudge
        val p = gamePoint(ctx, pad, pad.optDouble("x", 0.0) + (col + 0.5) * cw + 0.5, gy) ?: return null
        return p to TapCal.Aim(op, col, top, ch, gy, System.currentTimeMillis(), batch, stream, retry, nudge)
    }

    /** fix/stream-row-offset: the measured fit while the taps go to the PC (TapCal), else null */
    private fun streamFit(pad: JSONObject?): TapCal.Fit? = if (PlayGate.streamingNow()) TapCal.current(pad) else null

    /**
     * fix/stream-row-offset: THE STRIP TAPS ([TapCal.wanted]'s game points, aimed as they are: no fit). The same live gate, quiet pad
     * and worker as every tap; never keys. Each press only tells the add-on where the game saw it.
     */
    fun calibrate(ctx: Context, pad: JSONObject?, pts: List<Pair<Double, Double>>, onFail: (String) -> Unit = {}): Boolean {
        val now = System.currentTimeMillis()
        if (pts.isEmpty() || !GameInput.live(now)) { onFail("not live"); return false }
        val ds = pts.map { (gx, gy) -> gamePoint(ctx, pad, gx, gy) ?: run { onFail("no trusted geometry for the strip"); return false } }
        return clicks(ds, null, CAL_GAP_MS, "calib", null, onFail)
    }
    /** between the two strip taps */
    private const val CAL_GAP_MS = 150L

    /** display pixel of game px ([gx], [gy]) (the pad's px: its pw x ph, top-left), or null (no trusted geometry) */
    private fun gamePoint(ctx: Context, pad: JSONObject?, gx: Double, gy: Double): PointF? {
        if (pad == null) return null
        val pw = pad.optDouble("pw", 0.0); val ph = pad.optDouble("ph", 0.0)
        if (pw <= 0 || ph <= 0 || gx < 0 || gy < 0 || gx > pw || gy > ph) return null
        val d = gameDisplay(ctx)
        val tw = InputSink.displayW; val th = InputSink.displayH        // the size InputSink divides a tap line by again
        // The game fills the top screen (960x540 scaled 2x), so both must have the SAME SHAPE. A mismatch
        // means the size is wrong -- the old bug gave 1240x1080 (1.15) against the game's 1.78 -- and a tap
        // would land on the game world instead of the grid. Refuse rather than misfire.
        // issue 595: with Swap screens the game's own display's shape counts too (TapShape.shapeOk)
        if (d == null || !TapShape.shapeOk(d.x, d.y, pw, ph, swappedShape(ctx))) {
            // DISPLAY 0 DOES NOT SETTLE IT: its size is another screen's as well (issue 740: a Retroid Pocket 6 + the Dual Screen Add-on,
            // both 1920x1080: from 1.0.35 on no tap went there), or the game is not its shape (issue 723: 1200x720 against the game's
            // 1280x800; issue 717: a Fold, unfolded; a wide phone in single screen mode). Inside the launcher that size is not needed:
            // a tap is a fraction of the game's own X screen, exact when the pad is that screen's shape (TapShape.sinkPoint). Streaming
            // by touch has no X screen to ask: display 0's own read, only when InputSink divides by the very same size
            // (TapShape.sameSizeScreen). The Thor's and the Duo's working taps never get here: by display 0, as before
            val screen = if (PlayGate.streamingNow()) TapShape.sameSizeScreen(untrusted?.let { it.w to it.h }, tw, th)
                else runCatching { InputSink.sink?.screen() }.getOrNull()
            val why = d?.let { "display 0 is ${it.x}x${it.y}" } ?: untrusted?.why ?: "display 0's size could not be read"
            TapShape.sinkPoint(gx, gy, pw, ph, tw, th, screen)?.let { (x, y) ->
                if (TapShape.aimedByGame()) Log.i("WCLOG", "taps: aimed by the game's own screen, ${pw.toInt()}x${ph.toInt()} ($why)")
                return PointF(x, y)
            }
            val read = d?.let { it.x to it.y } ?: untrusted?.takeIf { screen != null }?.let { it.w to it.h }
            if (read == null) {
                // nothing to check the pad against
                Log.w(TAG, "refused: no trusted display size")
                if (TapShape.refuseSize(untrusted != null, why)) Log.i("WCLOG", "taps: refused: $why")
                return null
            }
            Log.w(TAG, "refused: display ${read.first}x${read.second} does not match the game's ${pw.toInt()}x${ph.toInt()}")
            // #305 (1.0.32: "controls not working on bottom screen"; its pad said pw=1542 ph=1080 on a 1920x1080 top screen): every tap
            // refused here, so no room could take the controller - and the report never said why (TapBridge's tag is not in it)
            if (TapShape.refuse(pw.toInt(), ph.toInt(), read.first, read.second))
                Log.i("WCLOG", "taps: refused: the game's screen ${pw.toInt()}x${ph.toInt()} is not the top screen's shape (${read.first}x${read.second})")
            return null
        }
        // 1.0.21: not rounded to a whole display pixel (a 1080p Thor pixel is 1.33 game px on a 1440p PC: rows were lost); the tap line
        // carries 2 decimals and InputSink makes a fraction of it
        // review of issue 740 (2026-12-21): made in InputSink's own size, so no read of display 0 can move a tap. On a Thor and a Duo that
        // is [d]'s size, the same pixels as ever. A wide Fold opened or shut since the launcher's start has two (neither is near-square, so
        // [displayChanged] keeps the old one), and every tap landed beside its cell. No launcher (a root shell): display 0's own pixels
        val own = InputSink.sink != null && tw > 0 && th > 0
        return TapShape.displayOf(gx, gy, pw, ph, if (own) tw else d.x, if (own) th else d.y).let { (x, y) -> PointF(x, y) }
    }

    /**
     * One tap on cell [op, col]. Returns false (and taps nothing) when the cell is unknown or the game is
     * not provably live (see [taps]).
     */
    fun tap(ctx: Context, pad: JSONObject?, op: String, col: Int, onFail: (String) -> Unit = {}): Boolean {
        return taps(ctx, pad, listOf(op to col), onFail)
    }

    /**
     * The taps of ONE game action, in order, in one shell session: nothing else this worker sends can
     * land between them. ALL OR NOTHING: if any cell is unknown, nothing is tapped and this returns false.
     *
     * NOTHING IS TAPPED UNLESS THE GAME IS PROVABLY LIVE: the same gate as GameInput ([InputGate]). On an
     * app start LogTail replays up to 8 MB of old documents, and a room that acts on one would tap the game
     * with no touch at all. Home's audit proved it for Professions (2026-09-30 14:55:53, AGENT_LOG 9596d1a).
     * The refusal is logged and given to [onFail] at once, on the caller's thread.
     *
     * AND NOTHING IS TAPPED WHILE THE CONTROLLER IS BUSY ([TapQuiet], step 0 of DirectPad): the batch waits on this object's one
     * worker until no non-D-pad button is held and none has changed for 30 ms (capped), then goes to the root
     * shell. One worker, so batches keep the order they were asked in.
     */
    fun taps(ctx: Context, pad: JSONObject?, cells: List<Pair<String, Int>>, onFail: (String) -> Unit = {}): Boolean =
        send(ctx, pad, cells, 0L, onFail)

    /**
     * [taps] with [gapMs] between the batch's taps (Map's pin digits, 2026-10-07): a pad cell swallows a second press within its
     * 0.25 s repeat guard (TapPad REPEAT, the tap's own second press), so a sequence that may tap the SAME cell two taps apart
     * needs the taps spaced: with 120 ms, two taps apart is >= 0.3 s. Still one batch: nothing else lands between them.
     */
    fun tapsSpaced(ctx: Context, pad: JSONObject?, cells: List<Pair<String, Int>>, gapMs: Long, onFail: (String) -> Unit = {}): Boolean =
        send(ctx, pad, cells, gapMs.coerceIn(0L, 1000L), onFail)

    /**
     * gm3 (the game menu's Options / AddOns / Support, the user's pick A): one tap at game px ([gx], [gy]) - a GAME control's own box the
     * add-on published (the Menu micro button, a button of the game's own menu), so the game takes it as the finger click it is. The same
     * live gate, quiet pad and single worker as the cells; never keys.
     */
    fun tapGame(ctx: Context, pad: JSONObject?, gx: Double, gy: Double, what: String, onFail: (String) -> Unit = {}): Boolean {
        val now = System.currentTimeMillis()
        if (!GameInput.live(now)) { onFail("${GameInput.gate.why(now) ?: "The game is not live"}: nothing was sent"); return false }
        // feat/desktop-clicks: streaming with Desktop clicking, the game point goes to Desktop as it is (no fit, no video touch)
        if (DeskClicks.route() == DeskClicks.Route.DESKTOP) {
            val p = DeskClicks.gamePoint(pad, gx, gy) ?: run { onFail("no trusted geometry for $what"); return false }
            val id = synchronized(sent) { ++batchSeq }
            return deskClicks(id, pad, listOf(p), null, 0L, what, false, onFail)
        }
        // fix/stream-row-offset: on the stream the point goes through the measured fit (TapCal) too
        val c = gamePoint(ctx, pad, gx, TapCal.pointY(gy, streamFit(pad)).coerceIn(0.0, pad?.optDouble("ph", gy) ?: gy))
            ?: run { onFail("no trusted geometry for $what"); return false }
        return clicks(listOf(c), null, 0L, what, null, onFail)
    }

    /** fix/stream-row-center: the cell batches sent lately (id -> cells, gap), for [retryMissed]; the newest 16 */
    private class Sent(val cells: List<Pair<String, Int>>, val gapMs: Long)
    private val sent = object : LinkedHashMap<Long, Sent>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Sent>?) = size > 16
    }
    private var batchSeq = 0L

    /** issue 738 (2026-12-21): the click batches handed over and not done yet: on the worker, in the shell, being sent to Desktop in parts */
    private val undone = java.util.concurrent.atomic.AtomicInteger()

    /**
     * Taps handed over so far are still going out: a batch is not done ([undone]), or Desktop still has taps of one to press
     * (DeskClicks.leftMs). The chat waits for the game's answer only from then on (ChatStream.tick).
     */
    fun goingOut(): Boolean = undone.get() > 0 || DeskClicks.leftMs(System.currentTimeMillis()) > 0L

    /**
     * the 1690 review (2026-12-22): THE CHAT'S LETTERS GIVEN UP (hold to talk's B while a long line goes out: [ChatView.talkGiveUp]). Every
     * chat batch handed over before this - letters, a check, its Send - that has not gone yet never goes; of the one going out to Desktop the
     * part Desktop has is still pressed, the parts behind it are not; on the device the line stops at the next letter. So the free behind them
     * gives the controller back within seconds
     */
    fun dropTyping() { typingDropped.incrementAndGet() }
    private val typingDropped = java.util.concurrent.atomic.AtomicInteger()
    private val TYPING_ROWS = setOf("chq", "chr", "chs", "chcmd")
    /** a message's own cell: not a quick phrase (chq 0-10: told as sent at its tap) and not the world refresh's "!" (chcmd 1) or a link's tooltip asked for (chcmd 4), which share the rows */
    private fun ofAMessage(c: Pair<String, Int>): Boolean =
        c.first in TYPING_ROWS && !(c.first == "chcmd" && (c.second == 1 || c.second == 4)) && !(c.first == "chq" && c.second <= 10)
    /** asked for a batch of [cells] later: was it a chat message's and given up since now? */
    private fun droppedSince(cells: List<Pair<String, Int>>?): () -> Boolean {
        if (cells == null || !cells.all(::ofAMessage)) return { false }
        val at = typingDropped.get()
        return { typingDropped.get() != at }
    }

    /** [run] on the worker, counted in [undone] until it ends */
    private fun counted(run: () -> Unit) {
        undone.incrementAndGet()
        worker.execute { try { run() } finally { undone.decrementAndGet() } }
    }

    /**
     * fix/stream-row-center: the stream batches whose taps pressed ANOTHER row ([TapCal.takeRetries], their row's nudge now learned)
     * go once more, whole and in order, through the same gate as any batch (a retry is never retried). GameUi calls it after each hub
     * document's landings. Nothing on Local (TapCal never queues a Local tap).
     */
    fun retryMissed(ctx: Context, pad: JSONObject?) {
        // Desktop's posted clicks the game never saw (DeskClicks.check): one terse line, never a fallback or a resend (the user's
        // ruling 2026-11-19, "Off once quiet clicks work")
        for (line in DeskClicks.check(System.currentTimeMillis(), pad?.optJSONObject("calib") != null)) note(line)
        // fix/desk-click-switch: a batch Desktop cut short (it lost WoW's window mid-batch): its unpressed cells once more, never again
        for ((id, cells) in DeskClicks.takePartials()) {
            note("sent again (partial of batch $id): ${cells.joinToString(" ") { "${it.first}:${it.second}" }}")   // issue 714: logged
            send(ctx, pad, cells, synchronized(sent) { sent[id]?.gapMs } ?: 120L, {}, retry = true)
        }
        for (id in TapCal.takeRetries()) {
            val b = synchronized(sent) { sent[id] } ?: continue
            val what = b.cells.joinToString(" ") { "${it.first}:${it.second}" }
            note("sent again (nudged): $what")
            send(ctx, pad, b.cells, b.gapMs, {}, retry = true)
        }
    }

    private fun send(ctx: Context, pad: JSONObject?, cells: List<Pair<String, Int>>, gapMs: Long, onFail: (String) -> Unit,
                     retry: Boolean = false): Boolean {
        TapShape.note = null                    // issue 740: what THIS batch is refused for, if the screens refuse it ([gamePoint])
        if (cells.isEmpty()) return false
        val now = System.currentTimeMillis()
        if (!GameInput.live(now)) {
            val why = "${GameInput.gate.why(now) ?: "The game is not live"}: nothing was sent"
            Log.w(TAG, "refused ${cells.joinToString { "${it.first}:${it.second}" }}: $why")
            onFail(why)
            return false
        }
        // L1, THE KEY CHANNEL (the user's pick 2026-10-09; TapPad pad10 + [TapKeys]): inside the DS Forever launcher (InputSink's X
        // server carries Ctrl / Alt / Shift; adb's keys lost them), a batch whose cells ALL have keys goes as keys AT ONCE: a key binding
        // never meets the cursor the game parks while a face button is held, so there is no quiet-pad wait. Not while a text box has
        // the keyboard (bindings do not fire there: GameInput.typing). Anything else stays clicks. The same worker keeps the order.
        // OFF (2026-10-09): the first keyed action, Ctrl+Alt+Shift+F4, was ALT+F4 and closed the game at every world entry. Keys stay
        // off until Quests' new alphabet (no Alt with an F-key, no system chords) passes a probe; a replayed pad with keys can't send them
        // pad10c: CTRL-SHIFT only (no system chord, ever) and only after THIS session's handshake (TapKeys: a key sent unbound would
        // fall back to the player's plain binding). Still behind KEYS_ON: the sweep (keySweep) goes first, on the user's word.
        val inLauncher = InputSink.sink != null
        val keyScript = if (KEYS_ON && inLauncher && !GameInput.typing) TapKeys.script(pad, cells, gapMs, keySession) else null
        if (keyScript != null) {
            val what = cells.joinToString(" ") { "${it.first}:${it.second}" }
            worker.execute {
                Log.i(TAG, "quiet pad: $what keys (no wait)")
                RootShell.run(keyScript) { r ->
                    if (r.exit != 0) {
                        keySession = null                   // a new handshake before keys again
                        Log.w(TAG, "keys refused (exit ${r.exit}): $what")
                        // ONE line refused = nothing was pressed (InputSink checks the whole line first): the same action as clicks
                        if (!keyScript.contains('\n')) send(ctx, pad, cells, gapMs, onFail) else onFail("keys were refused (exit ${r.exit})")
                    }
                }
            }
            return true
        }
        // keys published for this batch but no handshake in this session yet: ask for one (a CLICK, no game action), at most every 10 s
        if (KEYS_ON && inLauncher && !GameInput.typing && TapKeys.session(pad) != null && TapKeys.session(pad) != keySession) askHandshake(ctx, pad)
        // why a batch whose rows publish keys still went as clicks (only said when keys exist), so one log read shows a stuck reason
        val keysOff = if (pad?.optJSONObject("keys") != null) when {
            !KEYS_ON -> "off"; !inLauncher -> "no launcher"; GameInput.typing -> "typing"
            TapKeys.session(pad) != keySession -> "no handshake"; else -> "a cell without keys" } else null
        val id = synchronized(sent) { ++batchSeq }
        // feat/desktop-clicks (the user's pick 2026-11-18, "Desktop clicks on the PC"): streaming with a Desktop that clicks, the batch
        // goes to Desktop in the pad's own game px (DeskClicks), never as a touch over the video; Local and an older Desktop as before
        if (DeskClicks.route() == DeskClicks.Route.DESKTOP) {
            val cs = cells.map { (op, col) -> DeskClicks.cellPoint(pad, op, col) ?: run {
                Log.w(TAG, "refused $op:$col: the pad does not describe it"); onFail("no trusted geometry for $op:$col"); return false } }
            synchronized(sent) { sent[id] = Sent(cells, gapMs) }
            val at = System.currentTimeMillis()
            TapCal.aimed(cells.mapIndexed { i, (op, col) -> TapCal.Aim(op, col, cs[i].top, cs[i].ch, cs[i].gy, at, id, false, retry, 0.0, desk = true) })
            return deskClicks(id, pad, cs.map { it.gx to it.gy }, cells, gapMs, cells.joinToString(" ") { "${it.first}:${it.second}" }, retry, onFail)
        }
        // review of issue 740 (2026-12-21): refused by the screens ([TapShape.note]) = the room is told why, as for every other refusal: they
        // said "The game has not published its tap pad" to any false, and it had. A row the pad lacks: their own words, as before
        val aimsOf = cells.map { (op, col) -> cellAim(ctx, pad, op, col, id, retry) ?: run { TapShape.note?.let(onFail); return false } }
        synchronized(sent) { sent[id] = Sent(cells, gapMs) }
        TapCal.aimed(aimsOf.map { it.second })              // fix/stream-row-offset: what each tap meant, for where it lands
        val pts = aimsOf.map { it.first }
        return clicks(pts, cells, gapMs, cells.joinToString(" ") { "${it.first}:${it.second}" }, keysOff, onFail)
    }

    /**
     * feat/desktop-clicks: batch [id] ([pts] in the pad's game px; [cells] = its pad cells, null = game points) to Desktop, in one
     * message (issue 738: in consecutive ones when it is longer than Desktop takes at once, DeskClicks.sendSplit), after the same
     * quiet pad and on the same worker as the shell's batches (so the order holds), with TapSpacing's lead and in-batch spacing as each
     * tap's wait. Desktop answers on the bridge (DeskClicks.onResult: a refusal reaches [onFail]).
     */
    private fun deskClicks(id: Long, pad: JSONObject?, pts: List<Pair<Double, Double>>, cells: List<Pair<String, Int>>?, gapMs: Long,
                           what: String, retry: Boolean, onFail: (String) -> Unit): Boolean {
        val pw = pad?.optDouble("pw", 0.0) ?: 0.0; val ph = pad?.optDouble("ph", 0.0) ?: 0.0
        val at = TapSpacing.offsets(cells, gapMs, pts.size)
        val queuedAt = SystemClock.uptimeMillis()
        watchPad()
        if (Looper.myLooper() == Looper.getMainLooper()) syncPad(queuedAt)
        val heldAtQueue = heldNow
        val dropped = droppedSince(cells)
        counted {
            if (dropped()) { Log.i(TAG, "given up: ${pts.size} chat taps not sent"); return@counted }
            val waited = settle(queuedAt)
            Log.i(TAG, "quiet pad: $what waited $waited ms (held at queue $heldAtQueue) desktop ${DeskClicks.mode}")
            val start = SystemClock.uptimeMillis()
            val lead = TapSpacing.lead(spacing, start, cells, gapMs)
            val waits = pts.indices.map { i -> if (i == 0) lead else at[i] - at[i - 1] }
            tapHistory("$what (desktop ${DeskClicks.mode}${if (retry) ", again" else ""})")
            // issue 738: a batch longer than Desktop takes at once (a chat resync of a long message) goes as consecutive batches, each
            // its own id, the next only once the one before was answered (DeskClicks.sendSplit); a short batch is one, as before. A
            // part refused, cut short or unanswered stops the rest (said through onFail, once)
            val split = DeskClicks.sendSplit(id, { synchronized(sent) { ++batchSeq } }, cells, pts, waits, pw, ph, retry, onFail,
                onPart = { pid, part -> if (pid != id && part != null) synchronized(sent) { sent[pid] = Sent(part, gapMs) } }, stop = dropped)
            // the spaced cells' last taps for TapSpacing: the plan's end, or later: when the parts waited for their answers, or (2026-12-22, review
            // of issue 738) when Desktop still had clicks to press before this batch. Held behind them (DeskClicks' AHEAD_MS) it goes up to 3 s
            // after its start, and counted from there the same cell's next tap came right behind it, inside the pad's repeat guard, and was lost
            val planned = start + lead + (at.lastOrNull() ?: 0L) + 80L
            val pressed = SystemClock.uptimeMillis() +
                if (split.parts > 1) split.tailMs + 80L else DeskClicks.leftMs(System.currentTimeMillis()) + 50L
            TapSpacing.ran(spacing, maxOf(planned, pressed), cells, gapMs)
            if (split.parts > 1)
                note("desktop click: batch $id (${pts.size} taps) went as ${split.parts} batches ${split.ids.joinToString(",")}" +
                    " (Desktop takes at most ${DeskClicks.MAX_TAPS} at once, ${DeskClicks.MAX_PER_SECOND} a second)" + if (split.ok) "" else ", stopped")
        }
        return true
    }

    /** pk3: when the spaced cells were last tapped, for [TapSpacing] (the shell's thread only) */
    private val spacing = TapSpacing.Clock()

    /** the taps at display points [pts] ([cells]: the pad cells they are, null for game points), in one batch on the worker, after
     *  the quiet pad */
    private fun clicks(pts: List<PointF>, cells: List<Pair<String, Int>>?, gapMs: Long, what: String, keysOff: String?,
                       onFail: (String) -> Unit): Boolean {
        // -d 0: the top screen. The companion holds focus on display 4, and a bare input command would deliver to itself.
        // ONE root shell for every tap (RootShell, 2026-10-06: a new su per tap was a Magisk toast per tap); the taps of one action
        // are one batch, so nothing else lands between them
        // and a short rest after the action: the game takes one touch per frame, and two actions' taps close together lost one
        // (b61: a wheel's hold right behind another tap never reached the game)
        // pg1 (TapSpacing.offsets): a spaced row's cell repeated inside the batch waits for its own MIN_MS; every other gap is gapMs
        val at = TapSpacing.offsets(cells, gapMs, pts.size)
        val taps = pts.mapIndexed { i, c ->
            val wait = if (i == 0) 0L else at[i] - at[i - 1]
            (if (wait > 0L) "sleep ${"%.3f".format(java.util.Locale.ROOT, wait / 1000.0)}\n" else "") +
                TapShape.tapLine(c.x, c.y)
        }.joinToString("\n") + "\nsleep 0.08"
        val queuedAt = SystemClock.uptimeMillis()
        watchPad()
        // b90 (23:00:18 padstray, Home's focus): a press handled INSIDE the controller reader's own dispatch (DirectPad: Home's map
        // focus, a room's A) queues its tap before this object's own subscriber has heard that press; the worker then read a stale
        // "nothing held" and tapped with A down. The reader's state is current here (PadHub sets it before calling anyone)
        if (Looper.myLooper() == Looper.getMainLooper()) syncPad(queuedAt)
        val heldAtQueue = heldNow
        val dropped = droppedSince(cells)
        undone.incrementAndGet()                                             // until the shell has played it (below)
        worker.execute {
            if (dropped()) { Log.i(TAG, "given up: ${pts.size} chat taps not sent"); undone.decrementAndGet(); return@execute }
            val waited = settle(queuedAt)
            // one line per batch (Quests, after the 23:00 focus padstray): which cells, how long the quiet pad held them, and whether
            // a button was down when they were asked for, so a stray or a missing answer can be traced from ONE log read
            Log.i(TAG, "quiet pad: $what waited $waited ms (held at queue $heldAtQueue)" + (keysOff?.let { " keys off: $it" } ?: ""))
            tapHistory(what)
            CursorPolicy.tapping(SystemClock.uptimeMillis(), pts.size)       // these touches are ours: the cursor stays hidden
            // pk3 (TapSpacing): a cell of a spaced row ("pnav") tapped again within TapSpacing.MIN_MS (400 ms: the 0.25 s guard and a slow frame) of its last tap, counted across batches,
            // waits first (TapPad's 0.25 s repeat guard would drop it): two quick Skips both land. Measured on the shell's own thread
            RootShell.runBuilt({
                val lead = TapSpacing.lead(spacing, SystemClock.uptimeMillis(), cells, gapMs)
                if (lead > 0L) Log.i(TAG, "spaced: $what waits $lead ms")
                if (lead > 0L) "sleep ${"%.3f".format(java.util.Locale.ROOT, lead / 1000.0)}\n$taps" else taps
            }, stop = dropped) { r ->
                undone.decrementAndGet()
                TapSpacing.ran(spacing, SystemClock.uptimeMillis(), cells, gapMs)
                if (r.exit != 0) onFail(if (r.exit == -1) "no root shell (refused, or it died)" else "tap was refused (exit ${r.exit})")
            }
        }
        return true
    }

    // ---------------------------------------------------------------- the quiet pad ([TapQuiet])
    // Its clock comes from the app's ONE controller reader (PadInput -> PadHub, read-only getevent; Cast's file), through a
    // subscriber of our own that stays on for the app's life (PadHub runs one reader for every subscriber, so this adds no second
    // getevent). Without a reader (no root, no controller) nothing is ever seen changing and taps go at once, as before.
    @Volatile private var lastChangeAt = 0L      // SystemClock.uptimeMillis() of the last button change (any button)
    @Volatile private var heldNow = false        // a non-D-pad button is held (face, Start / Select, ...)
    @Volatile private var watcher: PadInput? = null
    private var lastMask = 0
    private var lastSide = 0
    private val main = Handler(Looper.getMainLooper())
    private val DPAD_MASK = (1 shl PadInput.SLOT_DPAD_LEFT) or (1 shl PadInput.SLOT_DPAD_UP) or
        (1 shl PadInput.SLOT_DPAD_RIGHT) or (1 shl PadInput.SLOT_DPAD_DOWN)

    /** start the quiet pad's reader (PadHub is main-thread only); any thread, idempotent. MainActivity may call it at start. */
    fun watchPad() {
        if (watcher != null) return
        main.post {
            if (watcher != null) return@post
            watcher = PadInput(
                // the shoulders and triggers: a change counts (conservative); held ones do not hold taps back (not measured to park)
                onPad = { lt, rt, lb, rb ->
                    val m = (if (lt) 1 else 0) or (if (rt) 2 else 0) or (if (lb) 4 else 0) or (if (rb) 8 else 0)
                    if (m != lastSide) { lastSide = m; lastChangeAt = SystemClock.uptimeMillis() }
                },
                onStatus = { ok, m -> if (!ok) Log.i(TAG, "quiet pad: controller reader: $m") },
                onButtons = { h ->
                    if (h != lastMask) { lastMask = h; lastChangeAt = SystemClock.uptimeMillis() }
                    heldNow = h and DPAD_MASK.inv() != 0
                },
            ).also { it.start() }
        }
    }

    /**
     * main thread: take PadHub's state now (the press being handled may not have reached our own subscriber yet). The shoulders and
     * triggers too, as the watcher counts them: a change of theirs is a change (a room's LB / RB tap waits [TapQuiet.SETTLE_MS]).
     */
    private fun syncPad(now: Long) {
        val h = PadHub.buttons
        if (h != lastMask) { lastMask = h; lastChangeAt = now }
        heldNow = h and DPAD_MASK.inv() != 0
        val m = (if (PadHub.lt) 1 else 0) or (if (PadHub.rt) 2 else 0) or (if (PadHub.lb) 4 else 0) or (if (PadHub.rb) 8 else 0)
        if (m != lastSide) { lastSide = m; lastChangeAt = now }
    }

    /** on the worker: wait until [TapQuiet] says the pad is quiet (it caps every wait); returns the ms waited */
    private fun settle(queuedAt: Long): Long {
        var freeSince = queuedAt
        while (true) {
            val now = SystemClock.uptimeMillis()
            val held = heldNow
            if (held) freeSince = now
            val w = TapQuiet.wait(now, queuedAt, lastChangeAt, held, freeSince)
            if (w <= 0L) break
            try { Thread.sleep(w) } catch (_: InterruptedException) { break }
        }
        return SystemClock.uptimeMillis() - queuedAt
    }
}
