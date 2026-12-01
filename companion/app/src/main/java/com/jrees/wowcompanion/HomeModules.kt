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
    )
    fun of(s: EditStop): Entry? = ALL.firstOrNull { it.stop == s }
    /** the picker's list: every module but the map (it never leaves Home); [party] = the party list is offered (QOL > Party mode) */
    fun picker(party: Boolean): List<Entry> = ALL.filter { it.trashable && (party || it.stop != EditStop.PARTY) }

    /** module [s] is on page [l] now */
    fun onHome(s: EditStop, l: HomeLayout): Boolean = when (s) {
        EditStop.CHAT -> !l.chatOff
        EditStop.MAP -> true
        EditStop.PARTY -> !l.partyOff
        EditStop.QUEST -> l.card != HomeLayout.CardDock.OFF
        EditStop.CAST -> l.cast != HomeLayout.CastDock.OFF
        EditStop.BUFFS -> l.mod(HomeLayout.ModId.BUFFS) != null
        EditStop.METER -> l.mod(HomeLayout.ModId.METER) != null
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
    /** the Buffs module's inner margin (the icons inside the module's edge) */
    const val BUFFS_IN = 10f

    /** the damage meter's rows by size (PR 627's list cut to them; S = its one line) */
    fun meterRows(size: HomeLayout.ModSize): Int = when (size) {
        HomeLayout.ModSize.S -> 0
        HomeLayout.ModSize.M -> 5
        HomeLayout.ModSize.L -> 10
    }
}
