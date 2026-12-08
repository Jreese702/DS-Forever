package com.jrees.wowcompanion

/**
 * THE CHAT FOLLOWS THE GROUP (the user, 2026-12-08: "When joining a party the default chat should swap to party, instead of say. I keep
 * typing not in party my accident."). The Chat room's own type (ChatView's `type`, the app's state; the add-on sends with its own
 * SendChatMessage type: the game's edit box, its sticky type and its CVars are never touched) moves only when the GROUP CHANGES:
 *  - joining a party: Party; a raid (joined, or the party made one): Raid;
 *  - leaving (or the group disbanding): Say again, if it was on Party or Raid (any other pick stays);
 *  - the first group the app learns (its start, a new login) counts as a change: already grouped starts on Party / Raid;
 *  - a pick by hand while grouped stays until the group changes again (the same group again changes nothing);
 *  - a whisper (Tell Name, Reply) is never moved by the group.
 * The group is Chat.lua's `can` (party = IsInGroup, raid = IsInRaid), sent with every chat document.
 */
object ChatGroupDefault {
    enum class Group { SOLO, PARTY, RAID }

    /** the group as Chat.lua's `can` says it */
    fun of(party: Boolean, raid: Boolean): Group = when {
        raid -> Group.RAID
        party -> Group.PARTY
        else -> Group.SOLO
    }

    /**
     * The composer's type once the group went from [before] (null = not known yet: the app's start, a new login) to [now], while the
     * type was [type]; null = it stays as it is.
     */
    fun next(before: Group?, now: Group, type: String): String? {
        if (before == now) return null
        if (type == "WHISPER" || type == "REPLY") return null
        val t = when (now) {
            Group.RAID -> "RAID"
            Group.PARTY -> "PARTY"
            Group.SOLO -> if (type == "PARTY" || type == "RAID") "SAY" else null
        }
        return t?.takeIf { it != type }
    }
}
