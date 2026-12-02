package com.jrees.wowcompanion

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * THE PROOF THAT THE GAME HAS THE PAD (the owner, 2026-12-01, test build 1552: the "Tap the game for the controller" plate "isnt even
 * correct half the time"). The plate stood on Android's top-resumed answer and a timer alone. But every controller press the game gets
 * arrives first at the launcher's game screen (XServerScreen's key / motion handlers, before any hold of ours - the pop-ups', the rooms'
 * bumpers and triggers, the launch screen's), and Android delivers a press only to the window that has the keys: a press there IS the
 * game having the pad, whatever the last answer said. This is the same proof the add-on's own echo would give, without the add-on's
 * round trip (the document's delay, a /reload, a loading screen): the launcher is the only way a pad press reaches the game.
 *
 * Kept: the uptime of the last proof and its lag (the event's own time -> here; the a11y key filter's flat ~500 ms shows here too, the
 * WCKEY keylag lines). NOT proof: a release (Android hands a real up to the window that had its down even after the keys moved away -
 * HoldCast's realUp) and a cancelled event (that IS the keys moving away). A stick or trigger move is (it only goes to the window with
 * the keys). [listener] (DsForeverScreen, only while it thinks the keys are away) is told by a POST, never inside the key path (the
 * 1.0.29 key-lag rule), at most once per [TELL_EVERY_MS]. Main thread (the launcher's input callbacks); [note] is pure for the tests.
 */
object PadAtGame {
    /** uptime of the last proof; far in the past = none this run */
    @Volatile var lastAt: Long = NEVER; private set
    /** that press's lag (its event time -> the game's handler), ms; 0 for a stick move (no fixed event time to trust) */
    @Volatile var lastLagMs: Long = 0L; private set
    /** told (posted) at a proof while set */
    @Volatile var listener: (() -> Unit)? = null
    @Volatile internal var post: (Runnable) -> Unit = { r -> main.post(r) }
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private var toldAt = NEVER

    /** a key event from a game controller at the game's handler */
    fun key(e: KeyEvent, now: Long = android.os.SystemClock.uptimeMillis()) {
        if (!proof(e.action, e.isCanceled)) return
        note(now, if (e.repeatCount == 0) now - e.eventTime else -1L)
    }

    /** a motion event from a game controller at the game's handler (sticks, hat, analog triggers) */
    fun motion(e: MotionEvent, now: Long = android.os.SystemClock.uptimeMillis()) {
        if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK || e.action != MotionEvent.ACTION_MOVE) return
        if (e.flags and MotionEvent.FLAG_CANCELED != 0) return
        note(now, -1L)
    }

    /** a press (a down, not cancelled) is proof; a release or a cancel is not */
    fun proof(action: Int, canceled: Boolean): Boolean = action == KeyEvent.ACTION_DOWN && !canceled

    /** one proof at [now]; [lagMs] < 0 = keep the last press's lag */
    fun note(now: Long, lagMs: Long) {
        lastAt = now
        if (lagMs >= 0L) lastLagMs = lagMs.coerceAtMost(MAX_LAG_MS)
        val l = listener ?: return
        if (now - toldAt < TELL_EVERY_MS) return
        toldAt = now
        post(Runnable { l() })
    }

    /** tests: a fresh run */
    fun reset() { lastAt = NEVER; lastLagMs = 0L; listener = null; toldAt = NEVER; post = { r -> main.post(r) } }

    const val NEVER = Long.MIN_VALUE / 4
    const val TELL_EVERY_MS = 200L
    const val MAX_LAG_MS = 10_000L
}
