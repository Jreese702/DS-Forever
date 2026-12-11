package com.jrees.wowcompanion

/**
 * HOLD TO TALK'S CHAT TABS (the user, 2026-11-17: "on the push to talk, I want to add some pop up tabs to press L or R to change what chat
 * that its for. lets give it its own pop up UI around it."): the chats the player can talk in NOW, in the Chat room's own order, names
 * and colours (ChatView.talkTabs: Say, Party / Raid / Guild when there, Yell, Reply, the joined channels, the whisper's person); the
 * hold starts on the last used one (TalkKeep), LB / RB (and D-pad Up / Down) move one tab and WRAP AROUND at the ends (the user's pick,
 * 2026-11-17: "Wrap around"; the Chat room's own "no cycling" ruling, b119, stays the room's), a finger picks one. The send goes to the
 * chosen tab and keeps it as the last used chat.
 *
 * Pure: the host seeds it when the hold starts and refreshes it when the chats change (a group left: back to Say).
 */
class TalkTabs {
    /** one tab: [key] the composer's type (SAY .. WHISPER, "CHANNEL:<n>"), [label] the Chat room's tab name, [whisper] its person */
    data class Tab(val key: String, val label: String, val colour: Int, val whisper: String = "") {
        /** one tab of the panel: a whisper by its person (issue 693: a tab per recent whisper partner), the rest by their key */
        val id: String get() = if (key == "WHISPER" && whisper.isNotEmpty()) "WHISPER:$whisper" else key
    }

    var tabs: List<Tab> = emptyList(); private set
    var sel = 0; private set

    /** wrap around: with two tabs or more both ways always move (the arrows show on both sides) */
    val canL: Boolean get() = tabs.size > 1
    val canR: Boolean get() = tabs.size > 1

    /** the hold starts: [ts] the chats now, on [startKey] (TalkKeep's, resolved); not there = the first (Say) */
    fun seed(ts: List<Tab>, startKey: String) {
        tabs = ts
        sel = index(startKey) ?: 0
    }

    /** LB / D-pad Up (-1), RB / D-pad Down (+1): one tab that way, past an end round to the other (the user, 2026-11-17: "Wrap
     *  around"); one tab or none: nothing moves (false) */
    fun step(dir: Int): Boolean {
        if (dir == 0 || tabs.size < 2) return false
        sel = Math.floorMod(sel + dir, tabs.size)
        return true
    }

    /** a finger on a tab */
    fun pick(key: String): Boolean {
        val i = index(key) ?: return false
        if (i == sel) return false
        sel = i
        return true
    }

    /** the chats changed while the panel is up: the chosen one stays if it is still there, else Say */
    fun refresh(ts: List<Tab>) {
        val k = now()?.id
        tabs = ts
        sel = k?.let { index(it) } ?: index(TalkKeep.SAY) ?: 0
    }

    /** the chosen chat (null = none seeded) */
    fun now(): Tab? = tabs.getOrNull(sel)

    fun clear() { tabs = emptyList(); sel = 0 }

    /** a tab by its [Tab.id], else by its key (a bare "WHISPER": the first whisper's tab) */
    private fun index(key: String): Int? = (tabs.indexOfFirst { it.id == key }.takeIf { it >= 0 }
        ?: tabs.indexOfFirst { it.key == key }.takeIf { it >= 0 })
}
