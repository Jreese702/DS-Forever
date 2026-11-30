package com.jrees.wowcompanion

/**
 * SETTINGS > ADD-ONS: AN ADD-ON'S OWN TAB, ONE PRESS AWAY (the user, 2026-11-30: "In the addons screen any time that we make a custom
 * tab for it we need to add a button there to open it. So for polestar we need an open button that takes it to the polestar tab in
 * quests").
 *
 * [TABLE] is the ONE place that says which add-on has a tab or room of ours and where it is: an add-on id -> its room and tab. Its card's
 * band shows an Open line ([AddonCards.lines], key "open") while the add-on is installed and staying AND the host says the tab can show
 * now ([canShow]); Open closes Settings and opens that room on that tab the way its other routes do ([go]: the room's own tab opener,
 * then CompanionHost.show, so the hand-overs are every route's). A new custom tab = one entry here and its case in [canShow] / [go]
 * (AddonOpenTest fails on an add-on with a known tab and no entry, and on an entry neither can handle).
 *
 * The tabs found (2026-11-30): Polestar = the Quests room's Polestar tab (PolestarTab / PolestarPane). Not tabs of their own: Spoken (its
 * band's lines only), Manners (one row of Smart Y's list), QuestTrail (its settings window, the band's own "settings" line while the game
 * is up), Loot Sparkles (none), QuestieDB (a dependency, no card).
 */
object AddonOpen {
    /** where an add-on's Open goes: [room] on its [tab] (the room's own tab id); the band line's [label] (the room) and [value] (the tab) */
    data class Dest(val room: Room, val tab: String, val label: String, val value: String)

    /** the Quests room's Polestar tab (QuestsView.openPolestar) */
    const val QUESTS_POLESTAR = "polestar"

    /** add-on id -> its tab of ours */
    val TABLE: Map<String, Dest> = mapOf(
        "polestar" to Dest(Room.QUESTS, QUESTS_POLESTAR, "Quests", PolestarTab.TAB),
    )

    fun of(id: String): Dest? = TABLE[id]

    /** the tab can show now (Polestar's: Quest tracking is Polestar, Polestar loaded and answering - the tab row's own gate) */
    fun canShow(d: Dest, quests: QuestsView?): Boolean = when {
        d.room == Room.QUESTS && d.tab == QUESTS_POLESTAR -> quests?.psShows() == true
        else -> false
    }

    /**
     * Open: the room's own opener for the tab (the Quests room's Polestar tab with the cursor in it, as Home's / the Map's X opens it),
     * then [show] the room (CompanionHost.show: Settings left as any room change leaves it). false = no opener for [d] (nothing shown)
     */
    fun go(d: Dest, quests: QuestsView?, show: (Room) -> Unit): Boolean {
        when {
            d.room == Room.QUESTS && d.tab == QUESTS_POLESTAR -> (quests ?: return false).openPolestar(path = false)
            else -> return false
        }
        show(d.room)
        return true
    }
}
