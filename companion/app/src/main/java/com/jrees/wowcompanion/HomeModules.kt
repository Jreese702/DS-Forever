package com.jrees.wowcompanion

/**
 * HOME MODULES, THE CATALOGUE (phase 1; docs/HOME_MODULES_DESIGN.md; the owner on test build 1550, 2026-12-01: "maybe to the right and
 * left of the combat bar we add a + button and a garbage can to drage modules up into if I dont want to use them, then we can add more
 * custom modules for things like DPS meters"; the picks: "+ / trash" in the top band's empty corners, "All except the map" can go to
 * the trash, new modules "Off Home, added from +"). Pure (no Android types): Edit Home's picker ("+"), the trash and the solver read it.
 *
 * One entry per module Home can hold: its Edit Home stop, its name, whether the trash takes it (the map never), its sizes. The six
 * modules Home always had keep their own record fields (HomeLayout.chatSide / card / cast / party ...: a Classic record's text is
 * unchanged); the new ones live in HomeLayout.mods ([HomeLayout.Mod]).
 */
object HomeModules {
    data class Entry(val stop: EditStop, val name: String, val trashable: Boolean, val sizes: List<HomeLayout.ModSize>, val id: HomeLayout.ModId? = null)

    /** the picker's order: the page's own modules first, then the new ones */
    val ALL: List<Entry> = listOf(
        Entry(EditStop.PARTY, "Party list", true, emptyList()),
        Entry(EditStop.CHAT, "Chat", true, emptyList()),
        Entry(EditStop.MAP, "Map", false, emptyList()),
        Entry(EditStop.QUEST, "Quest card", true, emptyList()),
        Entry(EditStop.CAST, "Tap-to-cast bar", true, emptyList()),
        Entry(EditStop.BUFFS, "Buffs", true, HomeLayout.ModSize.values().toList(), HomeLayout.ModId.BUFFS),
        Entry(EditStop.METER, "Damage meter", true, HomeLayout.ModSize.values().toList(), HomeLayout.ModId.METER),
        // HOME'S BAGS WIDGET (2026-12-08): off Home until "+" adds it; one size (its one row)
        Entry(EditStop.BAGS, "Bags", true, emptyList(), HomeLayout.ModId.BAGS),
        // HOME'S TRACK PAD WIDGET (issue 552; the user 2026-12-13): off Home until "+" adds it; S / M / L
        Entry(EditStop.TRACKPAD, "Track Pad", true, HomeLayout.ModSize.values().toList(), HomeLayout.ModId.TRACKPAD),
    )
    /** MORE BARS (issue 653): tap-to-cast bars 2 and 3 - in the picker only while More bars covers them (HomeLayout.moreBars) */
    val XBARS: List<Entry> = listOf(Entry(EditStop.CAST_X2, "Tap-to-cast bar 2", true, emptyList()),
        Entry(EditStop.CAST_X3, "Tap-to-cast bar 3", true, emptyList()))
    fun of(s: EditStop): Entry? = ALL.firstOrNull { it.stop == s } ?: XBARS.firstOrNull { it.stop == s }
    /** the picker's list: every module but the map (it never leaves Home); [party] = the party list is offered (QOL > Party mode).
     *  HOME DOCKS (the user's pick 2026-12-03: "'+' is no longer needed to get Buffs; '+' lists it only while it's off Home"): with page
     *  [l] given, the Buffs card only while the module is in the trash ([HomeLayout.buffsOff]) - on Home it is grabbed on the map card */
    fun picker(party: Boolean, l: HomeLayout? = null): List<Entry> = ALL.filter { it.trashable && (party || it.stop != EditStop.PARTY) &&
        (it.stop != EditStop.BUFFS || l == null || !onHome(EditStop.BUFFS, l)) } +
        XBARS.filter { l != null && l.moreBars >= it.stop.xbar - 1 }

    /** module [s] is on page [l] now */
    fun onHome(s: EditStop, l: HomeLayout): Boolean = when (s) {
        EditStop.CHAT -> !l.chatOff
        EditStop.MAP -> true
        EditStop.PARTY -> !l.partyOff
        EditStop.QUEST -> l.card != HomeLayout.CardDock.OFF
        EditStop.CAST -> l.cast != HomeLayout.CastDock.OFF
        EditStop.BUFFS -> l.buffsDock != null            // (HOME DOCKS: on the map counts - it is Home's from the start)
        EditStop.METER -> l.mod(HomeLayout.ModId.METER) != null
        EditStop.BAGS -> l.mod(HomeLayout.ModId.BAGS) != null
        EditStop.TRACKPAD -> l.mod(HomeLayout.ModId.TRACKPAD) != null
        EditStop.CAST_X2, EditStop.CAST_X3 -> l.xOn(s.xbar)
        else -> false
    }

    // ------------------------------------------------------------------------------------------------ the Buffs module's heights

    /** the Buffs module of its own: S one line, M two, L three (icons with their times under them, the kit's module edge round) */
    fun buffsH(size: HomeLayout.ModSize): Float = when (size) {
        HomeLayout.ModSize.S -> 84f
        HomeLayout.ModSize.M -> 150f
        HomeLayout.ModSize.L -> 214f
    }
    /** the lines of icons each size holds */
    fun buffsLines(size: HomeLayout.ModSize): Int = when (size) {
        HomeLayout.ModSize.S -> 1
        HomeLayout.ModSize.M -> 2
        HomeLayout.ModSize.L -> 3
    }
    /** docked in the chat: one line across the chat's top (its height, the chat's lines start under it) */
    const val CHAT_LINE = 76f
    /** HOME DOCKS: the quest card's least height at a late dock - its name row at Home's scale (UiKit's (CARD_PAD * 2 + CARD_TITLE) *
     *  CARD_HOME_SCALE): a place with less room sends the card onto the map (HomeLayoutSolver.withCard) */
    const val CARD_LEAST = 80f
    /** the Buffs module's inner margin (the icons inside the module's edge) */
    const val BUFFS_IN = 10f

    /** the Track Pad widget's height by size ([TrackpadView]'s compact layout: the well over its 88 px of click buttons) */
    fun trackpadH(size: HomeLayout.ModSize): Float = when (size) {
        HomeLayout.ModSize.S -> 220f
        HomeLayout.ModSize.M -> 300f
        HomeLayout.ModSize.L -> 400f
    }

    /** the damage meter's rows by size (PR 627's list cut to them; S = its one line) */
    fun meterRows(size: HomeLayout.ModSize): Int = when (size) {
        HomeLayout.ModSize.S -> 0
        HomeLayout.ModSize.M -> 5
        HomeLayout.ModSize.L -> 10
    }
}
