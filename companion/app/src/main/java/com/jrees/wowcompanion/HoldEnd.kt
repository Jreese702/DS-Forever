package com.jrees.wowcompanion

import kotlin.math.max

/**
 * THE END OF A HOLD-TO-DELETE (fix/hold-delete-anim; the user on test 1610, 2026-12-08: "our little hold to delete animations dont look
 * like they are plkaying properly at then end of holding to delete. its like freezing and then just abanaoning the quest, if I accpect
 * another quest right away it plays the burning animation of the old one at the strart of that I noticed. on the deleting Items though
 * it like charges the bar and then it looks like nothing happens and then does it deleting after like a second of nothing."):
 * the Quest log full screen's burn and Make Space's item break, as one pure timeline per thing deleted, keyed by WHAT is deleted (the
 * quest's id, the bag item's "bag <b> <s> <id>"), never by its place in a list.
 *  - [start] = the hold is complete and the abandon / delete went to the game (the app's own tap, or the add-on's word that the
 *    controller's release ran it): the end animation PLAYS from here, [playMs] long, whatever the game is doing meanwhile;
 *  - [confirm] = the game's word that it is gone: once the animation has played, the row CLOSES ([closeMs]; 0 = at once);
 *  - no word yet when it has played: it WAITS at its end (the row burnt away / the slot empty), at most [waitMs] from the start;
 *  - [refuse] (the game kept it, the add-on said no, the tap failed) or no word in [waitMs]: the row comes BACK ([backMs] fade-in).
 * A finished one (closed, or back) is no longer [state]d and is dropped at [prune]; [clear] forgets all (a new screen). The
 * delete itself is not touched: this only times the picture.
 */
class HoldEnd(val playMs: Long, val closeMs: Long, val backMs: Long, val waitMs: Long) {
    enum class Phase { PLAY, WAIT, CLOSE, BACK }

    /** where one end is at: [t] ms since its start, [f] = the phase's own progress 0..1 (PLAY: of [playMs]; WAIT: 1) */
    data class State(val phase: Phase, val t: Long, val f: Float)

    private class E(val at: Long) { var okAt = -1L; var noAt = -1L }
    private val m = LinkedHashMap<String, E>()

    /** the timeout as a refusal's moment, or -1 */
    private fun noAt(e: E): Long = when {
        e.noAt >= 0 -> e.noAt
        e.okAt < 0 -> e.at + waitMs
        else -> -1L
    }

    /**
     * The hold of [key] is complete and its abandon / delete went out at [now]. False when one for [key] is already running (the app's
     * tap and the add-on's word both arrive: the first one starts it); a [key] that came back (refused) may start again.
     */
    fun start(key: String, now: Long): Boolean {
        val e = m[key]
        if (e != null) {
            val no = noAt(e)
            if (no < 0 || now < no) return false
        }
        m[key] = E(now)
        return true
    }

    /** the game's word at [now]: [key] is gone (ignored once it was refused or timed out) */
    fun confirm(key: String, now: Long) {
        val e = m[key] ?: return
        if (e.okAt >= 0 || e.noAt >= 0 || now - e.at >= waitMs) return
        e.okAt = now
    }

    /** the game kept [key] (or the add-on refused, or the tap failed): it comes back from [now] */
    fun refuse(key: String, now: Long) {
        val e = m[key] ?: return
        if (e.okAt >= 0 || e.noAt >= 0 || now - e.at >= waitMs) return
        e.noAt = now
    }

    /** every end that started and has neither the game's word nor a refusal yet: confirmed at [now] (a screen that closed after it) */
    fun confirmAll(now: Long) { for (k in m.keys.toList()) confirm(k, now) }

    /** every one still waiting on the game: refused at [now] (the add-on's "still in your log" names no quest) */
    fun refuseAll(now: Long) { for (k in m.keys.toList()) refuse(k, now) }

    /** [key]'s end at [now], or null (none, or finished: closed away, or back in its place) */
    fun state(key: String, now: Long): State? {
        val e = m[key] ?: return null
        val t = now - e.at
        if (t < 0) return null
        val no = noAt(e)
        if (no in 0..now) {
            val x = now - no
            return if (x < backMs) State(Phase.BACK, t, x.toFloat() / backMs) else null
        }
        if (t < playMs) return State(Phase.PLAY, t, t.toFloat() / playMs)
        if (e.okAt < 0) return State(Phase.WAIT, t, 1f)
        val c0 = max(e.at + playMs, e.okAt)
        val x = now - c0
        return if (x < closeMs) State(Phase.CLOSE, t, x.toFloat() / closeMs) else null
    }

    /** started and still waiting on the game's word (no confirm, no refusal, not timed out) */
    fun pending(key: String, now: Long): Boolean {
        val e = m[key] ?: return false
        return e.okAt < 0 && noAt(e) > now
    }

    /** confirmed by the game (its row goes for good, even after its picture finished) */
    fun confirmed(key: String): Boolean = (m[key]?.okAt ?: -1L) >= 0

    /** the keys known (finished ones too, until [prune]) */
    fun keys(): List<String> = m.keys.toList()

    /** drops the finished ones (a confirmed one is kept [keepMs] more, so a late list that still names it draws nothing); true while any plays */
    fun prune(now: Long, keepMs: Long = 0L): Boolean {
        m.entries.removeAll { (k, e) -> state(k, now) == null && !(e.okAt >= 0 && now - max(e.at + playMs, e.okAt) < closeMs + keepMs) }
        return m.keys.any { state(it, now) != null }
    }

    fun clear() = m.clear()
    fun isEmpty(): Boolean = m.isEmpty()
}
