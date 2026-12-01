package com.jrees.wowcompanion

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SinglePlayLayout.Box

/**
 * SINGLE SCREEN MODE'S LAYOUT EDITOR, RUNNING (SingleEditModel + SingleEditView in the top window "sedit"): opened from the pause wheel's
 * Edit (and Settings' Edit Home tile) while single screen mode is on. It holds the controller as Edit Home does (the guest "home": the
 * game keeps its hands off the buttons) and reads the app's own reader directly - every button through DirectPad (CompanionHost's
 * "sedit" registration: [key]), both sticks as vectors (its own PadInput while open: [stickTick]). While it is open the layout's draft
 * IS what every piece shows (SingleLayout.draft) and the docks stand in the tab's arrangement (SingleLayout.preview: Combat layout
 * without a fight). Save writes the device's layout; Cancel puts the session's start back; Export writes the file.
 */
class SingleEdit(private val ctx: Context, private val shell: SingleShell, private val env: Env) {
    interface Env {
        /** the rule's places for [t]'s pieces now (1920 x 1080 px), every piece shown (the editor's stand-ins) */
        fun rule(t: Tab): Map<Part, Box>
        /** the real piece is on the screen now */
        fun live(p: Part): Boolean
        /** the docks laid again (the draft or the tab changed) */
        fun relay()
        /** the guest "home" held (true) / freed */
        fun hold(on: Boolean): Boolean
        /** the session ended (saved or not): the host's own follow-ups (the Wings' send) */
        fun ended(saved: Boolean) {}
    }

    var model: SingleEditModel? = null; private set
    val open: Boolean get() = model != null
    private var view: SingleEditView? = null
    private val ui = Handler(Looper.getMainLooper())
    private var pad: PadInput? = null
    private val stick = FloatArray(4)
    private var stickAt = 0L

    /** open over the game ([why] for the log); false = already open */
    fun open(why: String): Boolean {
        if (open) return false
        val m = SingleEditModel(SingleLayout.live, { t -> env.rule(t) })
        model = m
        SingleLayout.draft = m.draft
        SingleLayout.preview = m.tab
        val v = view ?: SingleEditView(ctx).also { view = it }
        v.model = m
        v.live = { p -> env.live(p) }
        v.onFx = { fx -> run(fx) }
        val s = shell.sub(SUB)
        s.put(v)
        s.place(0, 0, shell.screenW, shell.screenH)
        s.touchable(true)
        s.shown(true)
        val held = env.hold(true)
        pad = PadInput(onPad = { _, _, _, _ -> }, onStatus = { _, _ -> },
            onStickVector = { which, x, y -> stickMoved(which, x, y) }).also { it.start() }
        Log.i(TAG, "opened ($why; the controller ${if (held) "held" else "not held: touch only"})")
        SingleLayout.changed()
        env.relay()
        return true
    }

    /** one press from the app's own reader (DirectPad) or the relayed guest: [down] only (repeats too) */
    fun key(k: String) {
        val m = model ?: return
        run(m.key(k))
    }

    private fun run(fx: List<SingleEditModel.Fx>) {
        val m = model ?: return
        var relay = false
        for (f in fx) when (f) {
            SingleEditModel.Fx.Changed -> relay = true
            SingleEditModel.Fx.Save -> { close(save = true); return }
            SingleEditModel.Fx.Cancel -> { close(save = false); return }
            SingleEditModel.Fx.Export -> export(m)
        }
        if (relay) {
            SingleLayout.draft = m.draft
            SingleLayout.preview = m.tab
            SingleLayout.changed()
            env.relay()
        }
        view?.invalidate()
    }

    /** the file "Export as default" writes: both layouts of the draft, the rule-placed pieces' boxes as they stand now */
    private fun export(m: SingleEditModel) {
        val full = Tab.values().associateWith { t -> Part.values().filter { it.boxed }.mapNotNull { p -> m.boxOf(p, t)?.let { p to it } }.toMap() }
        val text = SingleLayoutStore.exportText(m.draft, full)
        val at = SingleLayoutStore.export(ctx, text)
        val dl = at.firstOrNull { it.contains("/Download/") }
        m.say(when {
            dl != null -> "Exported: Download/${SingleLayout.EXPORT_NAME}"
            at.isNotEmpty() -> "Exported: ${at.last()}"
            else -> "Export failed"
        })
        view?.invalidate()
    }

    /** the session's end: [save] = the draft becomes the device's layout, else the start put back; the top window's sub gone */
    fun close(save: Boolean) {
        val m = model ?: return
        model = null
        if (save) SingleLayoutStore.save(ctx, m.draft)
        SingleLayout.draft = null
        SingleLayout.preview = null
        pad?.stop(); pad = null
        ui.removeCallbacks(stickTick)
        stick.fill(0f)
        shell.sub(SUB).shown(false)
        view?.model = null
        env.hold(false)
        Log.i(TAG, if (save) "saved (${if (m.changed) "changed" else "no change"})" else "cancelled")
        SingleLayout.changed()
        env.relay()
        env.ended(save)
    }

    // ---------------------------------------------------------------- the sticks

    private fun stickMoved(which: Int, x: Float, y: Float) {
        if (!open) return
        val i = if (which == 0) 0 else 2
        stick[i] = x; stick[i + 1] = y
        if (stickAt == 0L) { stickAt = SystemClock.uptimeMillis(); ui.removeCallbacks(stickTick); ui.post(stickTick) }
    }

    private val stickTick = object : Runnable {
        override fun run() {
            val m = model ?: run { stickAt = 0L; return }
            val now = SystemClock.uptimeMillis()
            val ms = (now - stickAt).coerceIn(1L, 50L)
            stickAt = now
            this@SingleEdit.run(m.sticks(stick[0], stick[1], stick[2], stick[3], ms))
            val held = stick.any { kotlin.math.abs(it) > SingleEditModel.DEAD }
            if (held) ui.postDelayed(this, STICK_MS)
            else { this@SingleEdit.run(m.sticks(0f, 0f, 0f, 0f, ms)); stickAt = 0L }
        }
    }

    companion object {
        const val TAG = "SingleEdit"
        /** the top window's sub for the editor (over every dock: made last) */
        const val SUB = "sedit"
        const val STICK_MS = 16L
        /** DirectPad's keys for the editor: every button of the controller */
        val KEYS = DirectPadKeys.EIGHT + setOf(DirectPadKeys.LB, DirectPadKeys.RB, DirectPadKeys.LT, DirectPadKeys.RT, "PADLSTICK", "PADRSTICK",
            "PADBACK", "PADFORWARD")
        /** held = repeated: the nudges and the size steps */
        val REPEAT = setOf("PADDUP", "PADDDOWN", "PADDLEFT", "PADDRIGHT", DirectPadKeys.LT, DirectPadKeys.RT)
    }
}
