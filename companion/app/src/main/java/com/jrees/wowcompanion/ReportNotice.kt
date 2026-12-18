package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * THE REPORT'S NOTICE ON HOME (board f-problem-report; the user after batch16: Send "should close this menu and take the player back
 * home with a notice that says something like 'report compiling' and an okay or dismiss button"). A card over Home: "Compiling your
 * report…" while it is built off the main thread, then "Report ready" with Open issue / OK, or "Couldn't save the report: <why>" with
 * OK. Touch, or the controller (Home's pad copy: A presses, left / right switch, B is OK); the game's A is held back while it asks.
 */
class ReportNotice(c: Context) : View(c) {

    sealed class State {
        object Compiling : State()
        object Sending : State()
        data class Sent(val number: Int, val url: String) : State()
        data class SendFailed(val why: String, val path: String, val url: String) : State()
        data class Ready(val path: String, val url: String) : State()
        data class Failed(val why: String) : State()
        /** the user relaying a player (2026-11-13: "the pause radial is appearing on the top and bottom ..."): the add-ons are silent
         *  (StartRoute NOTICE, or the add-on install failed); [cause] AddonSilence.cause's words (null = the default); [how] the steps shown */
        data class AddonsOff(val cause: String?, val how: Boolean = false) : State()
        /** #576: a restart pressed while the game downloads (NativeLogin.downloadingNow): Restart anyway / Wait */
        object RestartDownloading : State()
    }

    /** the words and buttons for a state (pure: the tests read it) */
    data class Card(val title: String, val text: String, val buttons: List<String>)

    companion object {
        const val OPEN = "Open issue"
        const val OK = "OK"
        const val HOW = "How"
        const val ADDONS_TITLE = "DS Forever add-ons aren't running"
        /**
         * ISSUE 711 (a slow world load: "gives tip about enabling DS Forever addons that are already enables"): with no cause known
         * the silence may still be the world loading (the add-ons' first documents sit in the game's log buffer until it flushes), so
         * the card no longer says flatly that they are off - it says no word came yet, and where to look if the world is up. A known
         * cause (AddonSilence.cause / offCause: a failed install, an add-on the game did not load) keeps the plain title and its words
         */
        const val ADDONS_UNSURE_TITLE = "No word from DS Forever's add-ons yet"
        const val ADDONS_UNSURE = "If you're already in the world, check AddOns at character select."
        const val ADDONS_HOW = "Character select: AddOns, tick every DS Forever add-on and Load out of date AddOns, then Okay."
        const val RESTART_ANYWAY = "Restart anyway"
        const val WAIT = "Wait"
        const val RESTART_TITLE = "The game is still downloading"
        const val RESTART_TEXT = "A restart stops the download. Leave it running until it's done."

        /** #576: a restart asks first while the game is up and downloading (before or past its login screen) */
        fun restartAsks(downloading: Boolean, gameUp: Boolean): Boolean = downloading && gameUp
        fun card(s: State): Card = when (s) {
            State.Compiling -> Card("Compiling your report…", "You can keep playing.", emptyList())
            State.Sending -> Card("Sending your report…", "You can keep playing.", emptyList())
            is State.Sent -> Card("Report sent: issue #${s.number}", "Thank you. The DS Forever team can see it now.", listOf(OK))
            is State.SendFailed -> Card("Couldn't send the report", "${s.why}. Saved to Documents/DS Forever/reports.", listOf(OPEN, OK))
            is State.Ready -> Card("Report ready", "Saved in Documents/DS Forever/reports. Open the GitHub issue to post it.", listOf(OPEN, OK))
            is State.Failed -> Card("Couldn't save the report", s.why, listOf(OK))
            is State.AddonsOff -> {
                val title = if (s.cause == null) ADDONS_UNSURE_TITLE else ADDONS_TITLE
                if (s.how) Card(title, ADDONS_HOW, listOf(OK)) else Card(title, s.cause ?: ADDONS_UNSURE, listOf(HOW, OK))
            }
            State.RestartDownloading -> Card(RESTART_TITLE, RESTART_TEXT, listOf(WAIT, RESTART_ANYWAY))
        }
    }

    var state: State? = null
        private set
    /** the host: Open issue (the URL on the top screen); OK / dismiss */
    var onOpen: (State.Ready) -> Unit = {}
    var onDismiss: () -> Unit = {}
    /** Couldn't send > Open issue: the pre-filled issue in the browser */
    var onOpenUrl: (String) -> Unit = {}
    /** #576: the downloading card's Restart anyway */
    var onRestartAnyway: () -> Unit = {}

    private var focus = 0
    private val boxes = ArrayList<Pair<RectF, String>>()

    init { visibility = GONE }

    fun show(s: State) { state = s; focus = 0; visibility = VISIBLE; invalidate() }
    fun hide() { state = null; visibility = GONE }
    /** it asks for a press (Ready / Failed): the game's A is held back meanwhile */
    val asking: Boolean get() = state != null && state !is State.Compiling && state !is State.Sending

    private fun pressed(label: String) {
        val s = state ?: return
        if (label == HOW && s is State.AddonsOff) { show(s.copy(how = true)); return }      // the steps, on the same card
        if (label == OPEN && s is State.Ready) onOpen(s)
        if (label == OPEN && s is State.SendFailed) onOpenUrl(s.url)
        if (label == RESTART_ANYWAY && s is State.RestartDownloading) { hide(); onDismiss(); onRestartAnyway(); return }
        // the user before 1.0.7: dismissing here clears the note in Settings and on the setup screen too (ReportFlow is the one state)
        if (s is State.Ready || s is State.Sent || s is State.SendFailed) { ReportFlow.init(context); ReportFlow.clearPending() }
        hide(); onDismiss()
    }

    /** one press by the guest pad's name; true = the notice's */
    fun padKey(k: String): Boolean {
        val s = state ?: return false
        val buttons = card(s).buttons
        if (buttons.isEmpty()) return false
        when (k) {
            "PADDLEFT" -> focus = (focus - 1 + buttons.size) % buttons.size
            "PADDRIGHT" -> focus = (focus + 1) % buttons.size
            "PAD1" -> pressed(buttons[focus.coerceIn(0, buttons.size - 1)])
            "PAD2" -> pressed(OK)
            else -> return false
        }
        invalidate()
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (state == null) return false
        val hit = boxes.firstOrNull { it.first.contains(e.x, e.y) }
        if (e.actionMasked == MotionEvent.ACTION_UP) hit?.let { pressed(it.second) }
        // the card takes every touch on it (never through to Home's pad cells, which act in the game); Home stays usable above it
        return hit != null || cardRect.contains(e.x, e.y) || e.y >= cardTop
    }

    private var cardTop = Float.MAX_VALUE
    private val cardRect = RectF()

    override fun onDraw(c: Canvas) {
        val s = state ?: return
        val card = card(s)
        val w = width.toFloat()
        val cw = minOf(w - 80f, 920f)
        val left = (w - cw) / 2f
        val h = 150f + (if (card.buttons.isEmpty()) 0f else 100f)
        val bottom = height - Strip.HEIGHT - 24f
        val r = RectF(left, bottom - h, left + cw, bottom)
        cardTop = r.top
        cardRect.set(r)
        UiKit.cover(c, r, 0.92f)
        UiKit.border(c, r)
        val title = UiKit.titlePaint(36f).apply { textAlign = android.graphics.Paint.Align.CENTER }
        c.drawText(Tr.t(card.title), r.centerX(), r.top + 56f, title)
        val body = UiKit.bodyPaint(24f, Theme.textDim).apply { textAlign = android.graphics.Paint.Align.CENTER }
        var y = r.top + 96f
        // the whole text translated first, then wrapped (a wrapped half is no key of the word lists)
        for (line in SetupPanel.wrap(Tr.t(card.text), body, cw - 60f).take(2)) { c.drawText(line, r.centerX(), y, body); y += 32f }
        boxes.clear()
        if (card.buttons.isNotEmpty()) {
            val bw = 260f; val gap = 24f
            var x = r.centerX() - (card.buttons.size * bw + (card.buttons.size - 1) * gap) / 2f
            for ((i, label) in card.buttons.withIndex()) {
                val b = RectF(x, r.bottom - 96f, x + bw, r.bottom - 24f)
                boxes += b to label
                if (i == focus) UiKit.button(c, b, label, StartView.GLYPH_A, UiKit.Button.UP) else UiKit.button(c, b, label, UiKit.Button.UP)
                if (i == focus) UiKit.focus(c, RectF(b.left - 6f, b.top - 6f, b.right + 6f, b.bottom + 6f))
                x += bw + gap
            }
        }
    }
}
