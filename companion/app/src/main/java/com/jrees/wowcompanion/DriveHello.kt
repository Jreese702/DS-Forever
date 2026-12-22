package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * Safety dr1 IDLE UNTIL HELLO (a player, 2026-12-15: "When I switch to my pc I notice my controls are messed up until I disable wow ds
 * forever"; the user's pick "Idle until DS Forever"). The add-ons keep the player's controls and settings alone until DS Forever says
 * hello in that session: the hello is the app's ONE restore tap on Hub's "ui" row at every load ([RestorePolicy]), sent on the Thor and
 * on the Desktop stream alike. TapPad says {"type":"drive","on":false,"pad":{...}} at each world entry while idle and
 * {"on":true,"via":...} at the hello. THE FALLBACK: when a live session stays idle [WAIT_MS] after the add-ons said so (Hub not loaded,
 * the restore taps lost, an add-on loaded late), [due] says to click TapPad's keytest cell 0 - also a hello - at most [MAX_TRIES] times,
 * [GAP_MS] apart, per load. A plain PC session has no app, so nothing is ever sent there. Safety dr2: idle again after it was driven (the
 * add-ons were told goodbye and this app is there all the same) = the tries start afresh.
 */
class DriveHello {
    /** null = not said this load; true = idle; false = driven */
    var idle: Boolean? = null
        private set
    /** the grid the idle word carried (the keytest cell's place), for a session whose hub document is missing */
    var pad: JSONObject? = null
        private set
    private var idleAt = 0L
    private var tries = 0
    private var triedAt = 0L

    /** a current hello document (a login / reload): a new load */
    fun freshLogin() { idle = null; pad = null; tries = 0; triedAt = 0L }

    /** a "drive" document; only a [current] one counts (a replayed word proves nothing about now) */
    fun onDrive(msg: JSONObject, current: Boolean, now: Long) {
        if (!current || !msg.has("on")) return
        if (msg.optBoolean("on", false)) { idle = false; return }
        msg.optJSONObject("pad")?.let { pad = it }
        if (idle == false) { tries = 0; triedAt = 0L }
        if (idle != true) { idle = true; idleAt = now }       // a loading screen's repeat keeps the first moment
    }

    /** true = click keytest cell 0 now (recorded as a try) */
    fun due(now: Long, live: Boolean): Boolean {
        if (idle != true || !live) return false
        if (now - idleAt < WAIT_MS || tries >= MAX_TRIES || (tries > 0 && now - triedAt < GAP_MS)) return false
        tries += 1
        triedAt = now
        return true
    }

    companion object {
        /** the restore tap's own window first: the settle, its two tries 3 s apart ([RestorePolicy.HOLD_MS]) */
        const val WAIT_MS = 12_000L
        const val GAP_MS = 6_000L
        const val MAX_TRIES = 3
    }
}
