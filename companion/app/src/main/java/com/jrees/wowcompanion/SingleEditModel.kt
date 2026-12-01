package com.jrees.wowcompanion

import com.jrees.wowcompanion.SingleLayout.Doc
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SinglePlayLayout.Box
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * SINGLE SCREEN MODE'S LAYOUT EDITOR, THE PURE PART (SingleLayout; the user, 2026-11-30: "make me edit tools so that I can size everything
 * (including fonts) ... give me a home layout and combat layout to configure by hand"). Edit Home's grammar (HomeEditModel: one gold cursor
 * on a piece, A lifts it, B steps back, L / R the tabs) for the top screen's pieces, with the controller's every part:
 *
 *  - L / R: "Home layout" / "Combat layout" (both editable any time: the combat one is shown as a preview, no fight needed);
 *  - D-pad Left / Right (Up / Down): the previous / next piece (the cursor cycles; a tap on a piece picks it too);
 *  - A: lift the piece - then the D-pad NUDGES it (one grid step, 1 px with the snap off); A or B puts it down;
 *  - the left stick: move; the right stick: width (left / right) and height (up / down) apart; LT / RT: smaller / bigger (both, centred);
 *  - L3 / R3: the piece's text smaller / bigger (1 px a press, the number on screen);
 *  - X: show / hide the piece in this layout; Y: the snap on / off (SingleType's grid: 16 px edges, 8 px steps);
 *  - Select: the buttons' row (Text - / Text + / Show / Snap / Reset / Export / Cancel / Save: Left / Right, A presses, B or Up back);
 *  - Start: Save (and close); B with nothing lifted: Cancel (every change of this session put back; Save keeps them).
 * By touch: a tap picks, a drag moves, a corner handle resizes (width and height apart), two fingers pinch the size; the row's buttons.
 * The Wings move by their SPREAD (left / right: the halves further apart / closer) and LIFT (up / down) and size by their scale.
 *
 * Reset puts the TAB's layout back to the shipped default (SingleLayout.baked), asked twice ([RESET_ASK_MS]). Export writes both layouts
 * (the host: CompanionHost.singleEditExport). Pure: SingleEditModelTest.
 */
class SingleEditModel(start: Doc, private val rule: (Tab) -> Map<Part, Box>, private val clock: () -> Long = { System.currentTimeMillis() }) {
    /** what the session started from (Cancel) */
    val orig: Doc = start
    var draft: Doc = start; private set
    var tab: Tab = Tab.HOME; private set
    var sel: Part = Part.MAP; private set
    var lifted = false; private set
    /** the buttons' row's cursor (null = on the pieces) */
    var bar: Int? = null; private set
    var snap = true; private set
    /** the last word for the info line (Tr'd by the view) */
    var note: String? = null; private set
    private var resetAt = 0L
    /** the stick's leftover fraction of a px (x, y) and the right stick's */
    private val acc = FloatArray(4)

    val changed: Boolean get() = draft != orig

    /** the editor's effects for the host */
    sealed class Fx {
        /** the draft or the tab changed: the pieces laid again */
        object Changed : Fx()
        object Save : Fx()
        object Cancel : Fx()
        object Export : Fx()
    }

    enum class Btn(val label: String) { TEXT_DOWN("Text -"), TEXT_UP("Text +"), SHOW("Hide"), SNAP("Snap"), RESET("Reset"),
        EXPORT("Export"), CANCEL("Cancel"), SAVE("Save") }

    /** every piece, in the cursor's order (the vision: no cast button, no home row - the clusters and the swirl hub stand for them) */
    val parts: List<Part> = Part.values().toList().let { all -> if (SingleVision.on) all - listOf(Part.BTN_L, Part.ROW) else all }

    /** the buttons' row (the vision: no Text - / Text +, the three text steps stand for them); [bar] is an index into it */
    val btns: List<Btn> = Btn.values().toList().let { all -> if (SingleVision.on) all - listOf(Btn.TEXT_DOWN, Btn.TEXT_UP) else all }

    // ---------------------------------------------------------------- what the view shows

    /** [p]'s box now in [t] (1920 x 1080): its own, else the rule's (null = none: the Wings) */
    fun boxOf(p: Part, t: Tab = tab): Box? = draft.of(t).item(p).box ?: rule(t)[p]
    fun pinned(p: Part, t: Tab = tab): Boolean = draft.of(t).item(p).box != null
    fun hidden(p: Part, t: Tab = tab): Boolean = draft.of(t).item(p).hidden
    /** [p]'s text px now in [t], null = no text */
    fun textPx(p: Part, t: Tab = tab): Int? = p.base?.let { Math.round(it * draft.of(t).item(p).text) }
    fun wings(t: Tab = tab): SingleLayout.Wings = draft.of(t).wings

    /** the info line's numbers for the selected piece ([tr]: the words' translation, the view's Tr.t) */
    fun info(tr: (String) -> String = { it }): String {
        val p = sel
        val head = tr(p.label) + if (hidden(p)) " (${tr("hidden")})" else ""
        if (p == Part.WINGS) {
            val w = wings()
            return "$head   ${tr("spread")} ${sign(w.spread)}  ${tr("lift")} ${sign(w.lift)}  ${tr("scale")} ${"%.2f".format(java.util.Locale.ROOT, w.scale)}"
        }
        val b = boxOf(p)
        val nums = b?.let { "x ${it.l}  y ${it.t}  w ${it.w}  h ${it.h}" } ?: "-"
        val t = textPx(p)?.let { "   ${tr("text")} $it px" } ?: ""
        return "$head   $nums$t${if (!pinned(p)) "   (${tr("auto")})" else ""}"
    }
    private fun sign(v: Int) = if (v > 0) "+$v" else "$v"

    // ---------------------------------------------------------------- the controller

    /** one press (the guest's / the app's own reader's key names: PADDLEFT .., PAD1 = A .. PAD4 = Y, the shoulders, the triggers,
     *  PADLSTICK / PADRSTICK = L3 / R3, PADBACK = Select, PADFORWARD = Start) */
    fun key(k: String): List<Fx> {
        if (k != "PAD4" && k != "PADBACK") note = null
        if (k == "PADLSHOULDER" || k == "PADRSHOULDER") return tabTo(if (tab == Tab.HOME) Tab.COMBAT else Tab.HOME)
        bar?.let { return barKey(it, k) }
        return when (k) {
            "PADDLEFT", "PADDRIGHT", "PADDUP", "PADDDOWN" -> {
                val dx = when (k) { "PADDLEFT" -> -1; "PADDRIGHT" -> 1; else -> 0 }
                val dy = when (k) { "PADDUP" -> -1; "PADDDOWN" -> 1; else -> 0 }
                if (lifted) nudge(dx, dy) else { step(if (dx + dy < 0) -1 else 1); listOf(Fx.Changed) }
            }
            "PAD1" -> { lifted = !lifted; listOf(Fx.Changed) }
            "PAD2" -> if (lifted) { lifted = false; listOf(Fx.Changed) } else listOf(Fx.Cancel)
            "PAD3" -> toggleShown()
            "PAD4" -> { snap = !snap; note = if (snap) "Snap on" else "Snap off"; emptyList() }
            "PADLSTICK" -> textStep(-1)
            "PADRSTICK" -> textStep(1)
            DirectPadKeys.LT -> sizeStep(-1)
            DirectPadKeys.RT -> sizeStep(1)
            "PADBACK" -> { bar = 0; lifted = false; emptyList() }
            "PADFORWARD" -> listOf(Fx.Save)
            else -> emptyList()
        }
    }

    private fun barKey(i: Int, k: String): List<Fx> = when (k) {
        "PADDLEFT" -> { bar = (i - 1).coerceAtLeast(0); emptyList() }
        "PADDRIGHT" -> { bar = (i + 1).coerceAtMost(btns.size - 1); emptyList() }
        "PADDUP", "PAD2", "PADBACK" -> { bar = null; emptyList() }
        "PAD1" -> press(btns[i])
        "PADFORWARD" -> listOf(Fx.Save)
        else -> emptyList()
    }

    /** a button of the row (a tap, or A on it) */
    fun press(b: Btn): List<Fx> = when (b) {
        Btn.TEXT_DOWN -> textStep(-1)
        Btn.TEXT_UP -> textStep(1)
        Btn.SHOW -> toggleShown()
        Btn.SNAP -> { snap = !snap; note = if (snap) "Snap on" else "Snap off"; emptyList() }
        Btn.RESET -> resetAsk()
        Btn.EXPORT -> listOf(Fx.Export)
        Btn.CANCEL -> listOf(Fx.Cancel)
        Btn.SAVE -> listOf(Fx.Save)
    }

    fun tabTo(t: Tab): List<Fx> {
        if (t == tab) return emptyList()
        tab = t; lifted = false; resetAt = 0L
        return listOf(Fx.Changed)
    }

    /** the cursor [d] pieces on (wrapping) */
    fun step(d: Int) {
        val i = parts.indexOf(sel)
        sel = parts[Math.floorMod(i + d, parts.size)]
        lifted = false
    }

    fun select(p: Part) { if (sel != p) { sel = p; lifted = false } }

    /** the note shown on the info line (the host's: Saved, the export's place) */
    fun say(s: String?) { note = s }

    // ---------------------------------------------------------------- the edits

    private fun edit(t: Tab = tab, f: (SingleLayout.Item) -> SingleLayout.Item): List<Fx> {
        val l = draft.of(t)
        val it = f(l.item(sel))
        if (it == l.item(sel)) return emptyList()
        draft = draft.with(t, l.with(sel, it))
        return listOf(Fx.Changed)
    }

    private fun wingsEdit(f: (SingleLayout.Wings) -> SingleLayout.Wings): List<Fx> {
        val l = draft.of(tab)
        val w = f(l.wings).clamp()
        if (w == l.wings) return emptyList()
        draft = draft.with(tab, l.copy(wings = w))
        return listOf(Fx.Changed)
    }

    /** [p]'s box to [b] (kept on the screen; [snapIt]: on the grid) */
    private fun setBox(b: Box, snapIt: Boolean, move: Boolean): List<Fx> {
        val c = SingleLayout.clamp(b)
        val s = if (snapIt) SingleLayout.clamp(if (move) SingleLayout.snapMove(c) else SingleLayout.snap(c)) else c
        return edit { it.copy(box = s) }
    }

    /** one D-pad nudge of the lifted piece */
    fun nudge(dx: Int, dy: Int): List<Fx> {
        if (sel == Part.WINGS) return wingsEdit { it.copy(spread = it.spread + dx * SingleLayout.SPREAD_STEP, lift = it.lift - dy * SingleLayout.LIFT_STEP) }
        val b = boxOf(sel) ?: return emptyList()
        val st = if (snap) SingleLayout.SNAP else 1
        return setBox(b.shift(dx * st, dy * st), snap, move = true)
    }

    /** moved by ([dx], [dy]) px (a finger's drag; the stick's step): raw while it lasts, on the grid at its end ([end]) */
    fun moveBy(dx: Int, dy: Int, end: Boolean = false): List<Fx> {
        if (sel == Part.WINGS) {
            if (dx == 0 && dy == 0 && !end) return emptyList()
            return wingsEdit { it.copy(spread = it.spread + dx, lift = it.lift - dy) }
        }
        val b = boxOf(sel) ?: return emptyList()
        return setBox(b.shift(dx, dy), end && snap, move = true)
    }

    /** a corner (0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left) dragged by ([dx], [dy]): width and height apart */
    fun corner(c: Int, dx: Int, dy: Int, end: Boolean = false): List<Fx> {
        if (sel == Part.WINGS) return scaleBy(1f + (if (c == 1 || c == 2) dx else -dx) / 400f)
        val b = boxOf(sel) ?: return emptyList()
        val n = when (c) {
            0 -> b.copy(l = minOf(b.l + dx, b.r - SingleLayout.MIN_W), t = minOf(b.t + dy, b.b - SingleLayout.MIN_H))
            1 -> b.copy(r = maxOf(b.r + dx, b.l + SingleLayout.MIN_W), t = minOf(b.t + dy, b.b - SingleLayout.MIN_H))
            2 -> b.copy(r = maxOf(b.r + dx, b.l + SingleLayout.MIN_W), b = maxOf(b.b + dy, b.t + SingleLayout.MIN_H))
            else -> b.copy(l = minOf(b.l + dx, b.r - SingleLayout.MIN_W), b = maxOf(b.b + dy, b.t + SingleLayout.MIN_H))
        }
        return setBox(n, end && snap, move = false)
    }

    /** the right stick's width / height change ([dw], [dh] px; the box's top-left stays) */
    fun resizeBy(dw: Int, dh: Int, end: Boolean = false): List<Fx> {
        if (sel == Part.WINGS) return if (dw != 0 || dh != 0) scaleBy(1f + (dw - dh) / 400f) else emptyList()
        val b = boxOf(sel) ?: return emptyList()
        return setBox(b.copy(r = b.r + dw, b = b.b + dh), end && snap, move = false)
    }

    /** the size x [k] about the centre (a pinch, the triggers) */
    fun scaleBy(k: Float, end: Boolean = false): List<Fx> {
        if (sel == Part.WINGS) return wingsEdit { it.copy(scale = it.scale * k) }
        val b = boxOf(sel) ?: return emptyList()
        val w = (b.w * k).roundToInt().coerceAtLeast(SingleLayout.MIN_W); val h = (b.h * k).roundToInt().coerceAtLeast(SingleLayout.MIN_H)
        val cx = (b.l + b.r) / 2; val cy = (b.t + b.b) / 2
        return setBox(Box(cx - w / 2, cy - h / 2, cx - w / 2 + w, cy - h / 2 + h), end && snap, move = false)
    }

    /** LT / RT: one step smaller / bigger - the width two grid steps (its height in proportion), the centre kept; the Wings one scale step */
    fun sizeStep(d: Int): List<Fx> {
        if (sel == Part.WINGS) return wingsEdit { it.copy(scale = it.scale + d * SingleLayout.SCALE_STEP) }
        val b = boxOf(sel) ?: return emptyList()
        val dw = 2 * SingleLayout.SNAP * d
        val dh = if (b.w > 0) (dw * b.h / b.w.toFloat()).roundToInt() else dw
        val n = Box(b.l - dw / 2, b.t - dh / 2, b.r + dw / 2, b.b + dh / 2)
        return setBox(n, snap, move = false)
    }

    /** the text one px smaller / bigger; THE VISION (the user's pick 2026-12-01): one of the three steps down / up (Small 22 / Medium 26 /
     *  Large 30, SingleVision.TextStep), held at the ends */
    fun textStep(d: Int): List<Fx> {
        val base = sel.base ?: run { note = "No text on this piece"; return emptyList() }
        if (SingleVision.on) return textTo(SingleVision.stepBy(SingleVision.step(Math.round(base * draft.of(tab).item(sel).text).toFloat()), d))
        return edit { it.copy(text = ((Math.round(base * it.text) + d) / base).coerceIn(SingleLayout.TEXT_MIN, SingleLayout.TEXT_MAX)) }
    }

    /** the picked piece's text to step [st] (a tap on its chip, L3 / R3 under the vision) */
    fun textTo(st: SingleVision.TextStep): List<Fx> {
        val base = sel.base ?: run { note = "No text on this piece"; return emptyList() }
        return edit { it.copy(text = (st.px / base).coerceIn(SingleLayout.TEXT_MIN, SingleLayout.TEXT_MAX)) }
    }

    fun toggleShown(): List<Fx> = edit { it.copy(hidden = !it.hidden) }

    /** Reset: the tab's layout back to the shipped default - the first press asks, a second within [RESET_ASK_MS] does it */
    fun resetAsk(): List<Fx> {
        val now = clock()
        if (resetAt == 0L || now - resetAt > RESET_ASK_MS) {
            resetAt = now
            note = "Press Reset again: ${tab.label} back to the default"
            return emptyList()
        }
        resetAt = 0L
        draft = SingleLayout.reset(draft, tab)
        lifted = false
        note = "${tab.label} back to the default"
        return listOf(Fx.Changed)
    }

    /**
     * the sticks, [ms] since the last call: the left one moves, the right one resizes (x the width, -y the height), [MOVE_PX_S] at full
     * tilt past [DEAD]; a stick let go puts the piece on the grid once (snap on)
     */
    fun sticks(lx: Float, ly: Float, rx: Float, ry: Float, ms: Long): List<Fx> {
        val k = ms / 1000f * MOVE_PX_S
        val out = ArrayList<Fx>()
        val lOn = abs(lx) > DEAD || abs(ly) > DEAD
        val rOn = abs(rx) > DEAD || abs(ry) > DEAD
        if (lOn) {
            acc[0] += curve(lx) * k; acc[1] += curve(ly) * k
            val dx = acc[0].toInt(); val dy = acc[1].toInt()
            acc[0] -= dx; acc[1] -= dy
            if (dx != 0 || dy != 0) out += moveBy(dx, dy)
            moving = true
        } else if (moving) { moving = false; acc[0] = 0f; acc[1] = 0f; if (snap) out += moveBy(0, 0, end = true) }
        if (rOn) {
            acc[2] += curve(rx) * k; acc[3] += -curve(ry) * k
            val dw = acc[2].toInt(); val dh = acc[3].toInt()
            acc[2] -= dw; acc[3] -= dh
            if (dw != 0 || dh != 0) out += resizeBy(dw, dh)
            sizing = true
        } else if (sizing) { sizing = false; acc[2] = 0f; acc[3] = 0f; if (snap) out += resizeBy(0, 0, end = true) }
        return out.distinct()
    }
    private var moving = false
    private var sizing = false
    private fun curve(v: Float): Float { val a = ((abs(v) - DEAD) / (1f - DEAD)).coerceIn(0f, 1f); return Math.signum(v) * a * a }

    companion object {
        const val RESET_ASK_MS = 3000L
        const val MOVE_PX_S = 640f
        const val DEAD = 0.18f
    }
}
