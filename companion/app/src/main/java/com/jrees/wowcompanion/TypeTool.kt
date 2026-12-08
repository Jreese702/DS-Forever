package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot

/**
 * f-trackpad-keyboard (a player: "User is trying to use edit mode and cannot name his edits"; the user: "we need to add a trackpad/
 * Keyboard mode ... one function with tabs that goes back and forth to a track pad (with mouse clicks) or a keyboard using our same art
 * style, the keyboard can be reused here"). What may reach the GAME from it, pure: the key-safety ruling (Alt+F4 once closed the game)
 * allows letters, digits and space typed, Backspace and Enter - never Alt, Ctrl, an F-key, Escape, Tab or any system key.
 */
object GameTyping {
    /** a character the tool may type into the game's focused text box */
    fun allowed(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == ' '

    /**
     * THE SIGN-IN KEYBOARD's characters on a LOCAL game (issues #160 "the @ signs still dont work when I try to login", #180 "cant
     * login manually since at symbol doesnt work", #174, #190): the waiting screen's Keyboard (SignInBoard) used [allowed], so an
     * email's '@' and '.' and a password's symbols were dropped before they reached the game - a manual login could never be typed.
     * The sign-in may type a login (the user's ruling: typing allowed for sign-in only): every printable US-ASCII character, each one
     * key with at most Shift (InputSink.charKey) - never Alt, Ctrl, an F-key, Escape, Tab, Enter or any other system key.
     */
    fun signInAllowed(c: Char): Boolean = c.code in 32..126

    /** the sign-in keyboard sends [c]: the stream's Battle.net takes any character, a local game its printable ASCII ([signInAllowed]) */
    fun signInSends(c: Char, toPc: Boolean): Boolean = toPc || signInAllowed(c)

    /** what one change of the sign-in keyboard's stand-in text ([held] -> [new]) does: one Backspace, one character sent, or nothing */
    sealed class SignInOp { object Back : SignInOp(); data class Send(val c: Char) : SignInOp(); object Drop : SignInOp() }

    /** SignInBoard.onText's whole decision (pure, so the #160 / #180 '@' path is tested end to end): shorter = Back, else its last character */
    fun signInOp(held: String, new: String, toPc: Boolean): SignInOp = when {
        new.length < held.length -> SignInOp.Back
        new.isEmpty() -> SignInOp.Drop
        signInSends(new.last(), toPc) -> SignInOp.Send(new.last())
        else -> SignInOp.Drop
    }

    /** the report's line as the sign-in keyboard closes: whether a Shift key went out, how many characters were not sent (no count of keys) */
    fun boardClosedLine(shifted: Boolean, dropped: Int): String =
        "sign-in: keyboard (bottom) closed, shifted keys ${if (shifted) "sent" else "none"}, not sent $dropped"

    /** what the keyboard's text change means for the game: [back] Backspaces, then [type] typed (only allowed characters) */
    data class Ops(val back: Int, val type: String)

    /** [old] -> [new]: the common start stays, the rest of [old] is erased, the rest of [new] typed (a dropped character is skipped) */
    fun diff(old: String, new: String): Ops {
        var i = 0
        while (i < old.length && i < new.length && old[i] == new[i]) i++
        return Ops(old.length - i, new.substring(i).filter { allowed(it) })
    }

    /** the only X keys besides typed characters: Enter, Backspace (InputSink's US-layout X keycodes) */
    const val X_ENTER = 36
    const val X_BACKSPACE = 22
}

/**
 * THE KEYBOARD & TRACKPAD TOOL (the pause wheel's D-pad Left; Home's layer while it is open). Two tabs, LB / RB or a finger:
 *   * TRACKPAD: the bottom screen moves the game's mouse (relative, like a laptop pad); a quick tap = a left click; Left click / Right
 *     click buttons. The controller: ZL left click, ZR right click (the user, 2026-10-16: "instead of A and X"), the D-pad
 *     nudges the pointer.
 *   * KEYBOARD: Chat's own keyboard (ChatKeyboard, its art and rules); every letter goes to the GAME's focused text box as a real key
 *     (InputSink, the launcher's X server), Start / the Enter key = Enter, Backspace = Backspace, Tab = Tab. Nothing else is ever sent.
 * B closes it (back to Home). Nothing is bound, saved or set. [onClose] = Home takes the layer away.
 */
class TypeToolView(context: Context, private val onClose: () -> Unit) : FrameLayout(context) {
    private var tab = 0                       // 0 TRACKPAD, 1 KEYBOARD
    private var typed = ""
    private val head = Head(context)
    private val pad = TrackpadView(context)
    private val kb = ChatKeyboard(context).apply {
        sendWord = "Enter"; swapWord = "Tab"
        onSwap = { InputSink.signInTab() }
        text = { typed }
        onText = { new -> val ops = GameTyping.diff(typed, new); InputSink.gameKeys(ops.back, ops.type); typed = new; head.invalidate() }
        onSend = { InputSink.gameEnter(); typed = ""; head.invalidate() }
        onClose = { this@TypeToolView.onClose() }
        // feat/text-input: these keys type straight into the game (it may be a password box): no suggestions, no autocorrect, nothing learned
        typing = false; learn = false
    }
    private var lastN = -1

    /**
     * SINGLE SCREEN MODE (SingleNpc, spec 8.3): the tool in the strip window over the game instead of Home's whole page - the Keyboard a
     * strip along the top screen's foot (the game's text box above it), the Track Pad a pad in its bottom-right corner (the rest of the
     * screen the game's, fingers too): a short head ([SingleNpc.TOOL_HEAD], the typed line beside the tabs), the keyboard at the box's
     * scale ([stripScale]: its window is not the screen, ChatKeyboard would size itself by the strip), the pad's compact well. Off = the
     * page exactly as before
     */
    var strip = false
        set(v) { if (field == v) return; field = v; restrip() }
    var stripScale = 1f
        set(v) { if (field == v) return; field = v; if (strip) restrip() }
    /** the tab changed (0 the Track Pad, 1 the Keyboard): the strip window takes the tab's own place */
    var onTab: ((Int) -> Unit)? = null
    val tabNow: Int get() = tab

    init {
        ThemeLive.bg(this, Tok.INK)
        addView(head, LayoutParams(LayoutParams.MATCH_PARENT, HEAD_H))
        addView(pad, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { topMargin = HEAD_H })
        addView(kb, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = HEAD_H + 90 })
        showTab(0)
    }

    private fun restrip() {
        val hh = if (strip) SingleNpc.TOOL_HEAD else HEAD_H
        (head.layoutParams as LayoutParams).height = hh
        (pad.layoutParams as LayoutParams).topMargin = hh
        (kb.layoutParams as LayoutParams).topMargin = if (strip) hh else HEAD_H + 90
        kb.scaleOverride = if (strip) stripScale else null
        pad.compact = strip
        requestLayout(); head.invalidate(); pad.invalidate()
    }

    /** open on tab [startTab] (0 Track Pad, 1 Keyboard: the pause wheel's D-pad Left / Right) */
    fun open(startTab: Int = 0) { typed = ""; lastN = -1; tab = startTab; kb.open(); showTab(tab); invalidate(); if (tab == 0) InputSink.gameCentre() }

    /** the tool closed: the forced pointer goes (Home's closeTypeTool) */
    fun close() { InputSink.gamePointer(false) }

    private fun showTab(t: Int) {
        // the 1.0.8 report: the game hides its cursor in gamepad mode; the launcher draws its own arrow while the Trackpad tab shows
        InputSink.gamePointer(t == 0)
        tab = t
        pad.visibility = if (t == 0) View.VISIBLE else View.GONE
        kb.visibility = if (t == 1) View.VISIBLE else View.GONE
        head.invalidate()
        onTab?.invoke(t)                                       // single screen mode's strip: the tab's own place
    }

    /** one press from Home's guest "home" while the tool holds the controller ({"k": key, "n": count}) */
    fun onPad(msg: JSONObject) {
        if (msg.has("lost")) return
        val n = msg.optInt("n", -1)
        if (n >= 0 && n == lastN) return
        lastN = n
        val k = msg.optString("k")
        when (k) {
            "PADLSHOULDER" -> { if (tab == 1) showTab(0); return }
            "PADRSHOULDER" -> { if (tab == 0) showTab(1); return }
            "PAD2" -> { onClose(); return }
        }
        if (tab == 1) kb.press(k) else pad.press(k)
    }

    /** the tabs (the game's tab look) and, on the keyboard, what has been typed into the game since it opened */
    private inner class Head(c: Context) : View(c) {
        // single screen mode's strip: the two tabs side by side at the head's left (the Track Pad's corner is 600 wide)
        private fun tabRect(i: Int) = if (strip) RectF(12f + i * 272f, 8f, 272f + i * 272f, 64f)
            else RectF(width / 2f - 360f + i * 370f, 18f, width / 2f - 10f + i * 370f, 98f)
        override fun onDraw(c: Canvas) {
            UiKit.tab(c, tabRect(0), "Trackpad", tab == 0)
            UiKit.tab(c, tabRect(1), "Keyboard", tab == 1)
            val g = if (strip) 34f else 44f; val gi = if (strip) 30f else 40f
            UiKit.pad(c, "${TrackpadView.glyphSet()}_lshoulder", tabRect(0).left + gi, tabRect(0).centerY(), g)
            UiKit.pad(c, "${TrackpadView.glyphSet()}_rshoulder", tabRect(1).right - gi, tabRect(1).centerY(), g)
            // the user (1.0.8): "remove the text on it" - the trackpad has no words; the keyboard keeps what it typed
            if (tab != 1) return
            val words = Tr.t(if (typed.isEmpty()) "Typing into the game's text box" else "Typed: $typed")
            if (strip) {
                // the strip: the typed line beside the tabs, its newest end kept
                val p = UiKit.bodyPaint(26f, Theme.dim)
                val x = tabRect(1).right + 28f
                c.drawText(android.text.TextUtils.ellipsize(words, android.text.TextPaint(p), width - x - 16f,
                    android.text.TextUtils.TruncateAt.START).toString(), x, tabRect(1).centerY() + 9f, p)
            } else c.drawText(words, width / 2f, 140f, UiKit.bodyPaint(26f, Theme.dim).apply { textAlign = Paint.Align.CENTER })
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) for (i in 0..1) if (tabRect(i).contains(e.x, e.y)) { showTab(i); break }
            return true
        }
    }

    companion object {
        private const val HEAD_H = 160
    }
}

/** the pad itself: a well, Left click / Right click under it; the controller: ZL left click, ZR right click, the D-pad nudges */
class TrackpadView(c: Context) : View(c) {
    private var lastX = 0f; private var lastY = 0f; private var downX = 0f; private var downY = 0f
    private var downAt = 0L; private var onButton = -1; private var accX = 0f; private var accY = 0f
    private var moves = 0; private var sumX = 0; private var sumY = 0
    /** single screen mode's corner pad (TypeToolView.strip): the well and the two click buttons in its 600 x 288 place */
    var compact = false
    private fun well() = if (compact) RectF(16f, 8f, width - 16f, height - 88f) else RectF(40f, 70f, width - 40f, height - 170f)
    private fun button(i: Int): RectF {
        if (compact) { val w = (width - 52f) / 2f; val l = 16f + i * (w + 20f); return RectF(l, height - 76f, l + w, height - 12f) }
        val w = (width - 100f) / 2f; val l = 40f + i * (w + 20f); return RectF(l, height - 150f, l + w, height - 40f)
    }

    /** one controller press (the button's name) */
    fun press(k: String) {
        when (k) {
            "PADLTRIGGER" -> InputSink.gameClick(right = false)
            "PADRTRIGGER" -> InputSink.gameClick(right = true)
            "PADDUP" -> InputSink.gameMove(0, -NUDGE); "PADDDOWN" -> InputSink.gameMove(0, NUDGE)
            "PADDLEFT" -> InputSink.gameMove(-NUDGE, 0); "PADDRIGHT" -> InputSink.gameMove(NUDGE, 0)
        }
    }

    override fun onDraw(c: Canvas) {
        UiKit.module(c, well())
        val g = glyphSet()
        // no words (the user): each click button is its plate and its glyph, centred
        for (i in 0..1) {
            val r = button(i)
            UiKit.button(c, r, "", if (onButton == i) UiKit.Button.DOWN else UiKit.Button.UP)
            UiKit.pad(c, "${g}_" + if (i == 0) "ltrigger" else "rtrigger", r.centerX(), r.centerY(), r.height() * 0.62f)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onButton = (0..1).firstOrNull { button(it).contains(e.x, e.y) } ?: -1
                lastX = e.x; lastY = e.y; downX = e.x; downY = e.y; downAt = SystemClock.uptimeMillis(); accX = 0f; accY = 0f
                moves = 0; sumX = 0; sumY = 0
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (onButton < 0) {
                accX += (e.x - lastX) * SPEED; accY += (e.y - lastY) * SPEED
                lastX = e.x; lastY = e.y
                val dx = accX.toInt(); val dy = accY.toInt()
                if (dx != 0 || dy != 0) { InputSink.gameMove(dx, dy); accX -= dx; accY -= dy; moves++; sumX += dx; sumY += dy }
            }
            MotionEvent.ACTION_UP -> {
                if (moves > 0) InputSink.dragNote(moves, sumX, sumY)
                val b = onButton; onButton = -1
                if (b >= 0 && button(b).contains(e.x, e.y)) InputSink.gameClick(right = b == 1)
                else if (b < 0 && SystemClock.uptimeMillis() - downAt < TAP_MS && hypot(e.x - downX, e.y - downY) < TAP_SLOP) InputSink.gameClick(right = false)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { onButton = -1; invalidate() }
        }
        return true
    }

    companion object {
        /** pad px -> game pointer px (the top screen is larger than the pad) */
        private const val SPEED = 1.6f
        private const val NUDGE = 24
        private const val TAP_MS = 220L
        private const val TAP_SLOP = 14f

        fun glyphSet() = when (CastSettings.buttonLayout) {
            CastSettings.ButtonLayout.XBOX -> "ltr"; CastSettings.ButtonLayout.PLAYSTATION -> "shp"; else -> "rev"
        }
    }
}
