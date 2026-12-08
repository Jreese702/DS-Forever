package com.jrees.wowcompanion

/**
 * THE MAP ROOM COMES UP BY ITSELF IN A DUNGEON (feat/dungeon-atlas; the user's pick, 2026-12-07): "When the player enters a dungeon,
 * the app brings up the Map room on that dungeon's page by itself, in both dual and single screen. Leaving the dungeon puts back the
 * room the player was in before, unless they moved elsewhere themselves meanwhile. Don't switch during a fight, or while a text entry,
 * a confirm or a pop-up is open; wait until it closes."
 *
 * Pure: the host tells it the edges ([entered] / [left]), every room the PLAYER picks ([moved]), and asks [step] with the room shown
 * and whether a switch must wait now ([blocked]: a fight, a text entry, a confirm, a pop-up); [step] answers the room to show, or
 * null. A wait keeps the switch [pending] (the host asks again). Leaving before the wait ends drops the switch in.
 */
class DungeonAutoRoom<R : Any>(private val map: R) {
    private var wantIn = false
    private var wantOut = false
    /** the room the player was in when the Map room came up by itself (null: it did not, or they moved since) */
    var before: R? = null; private set
    /** the Map room is up because of a dungeon (the player has not picked a room since) */
    var auto = false; private set

    val pending: Boolean get() = wantIn || wantOut

    /** the player went into a dungeon of the atlas, [shown] the room on show */
    fun entered(shown: R) {
        wantOut = false
        if (auto) return                                  // already up for a dungeon (one dungeon to the next): keep its "before"
        wantIn = shown != map
        if (!wantIn) before = null                        // the Map room already up by the player's choice: nothing to put back
    }

    /** the player left the dungeon: the room before comes back if the Map room is still the one this put up */
    fun left() {
        wantIn = false
        wantOut = auto && before != null
    }

    /** the PLAYER showed [r] (a touch, a key, a game window's jump: anything but [step]'s own switch) */
    fun moved(r: R) {
        if (r == map && wantIn) { wantIn = false; return }    // they opened it themselves meanwhile: it is theirs, nothing to put back
        auto = false; before = null; wantOut = false
        if (r != map) wantIn = false
    }

    /** the room to show now, or null ([blocked]: wait; [shown]: the room on show) */
    fun step(shown: R, blocked: Boolean): R? {
        if (!pending || blocked) return null
        if (wantIn) {
            wantIn = false
            if (shown == map) return null
            before = shown; auto = true
            return map
        }
        wantOut = false
        val back = before
        auto = false; before = null
        return if (back != null && shown == map && back != map) back else null
    }
}
