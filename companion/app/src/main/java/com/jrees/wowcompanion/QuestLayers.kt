package com.jrees.wowcompanion

/**
 * THE QUEST LAYERS OF THE MAP (the user, 2026-10-17: "add the questie quest information to our map so that I can see where my
 * objectives are as well as what quests are available where on the map just like it is on normal"; their picks: Q1 - every layer,
 * each switchable in the Map Filter's Quests tab, the defaults as drawn in the mock, and Home's small map as in the mock). Pure: the
 * switches, their defaults, and the small map's rule.
 */
class QuestLayers(private val get: (String, Boolean) -> Boolean, private val put: (String, Boolean) -> Unit) {
    enum class Layer(val key: String, val label: String, val sub: String, val default: Boolean) {
        AVAILABLE("q_avail", "Available quests", "givers you can take now (QuestieDB: level, class, race, quest chains)", true),
        LOW("q_low", "Low-level quests", "the grey ones, dimmed", false),
        TRACKED("q_tracked", "Tracked quests' objectives", "the game's own areas, QuestieDB where it has none", true),
        // the user, 2026-11-17: "instead of calling it 'Other quest objectives' call it 'untracked quest objectives'"; their discs grey
        // the user, 2026-11-17: "Untracked should be toggle off by default in the filters"
        OTHER("q_other", "Untracked quest objectives", "every untracked quest in the log, in grey", false),
        TURN_INS("q_turnins", "Turn-ins", "every quest ready to hand in", true),
        DAILY("q_daily", "Daily & repeatable", "", true),
        SMALL("q_small", "Small map: quests nearby", "Home's small map: the ! within 200 yd, the focused quest's objectives", true),
        // b-danger-layer (the user's pick: the tint only with this filter, off by default)
        DANGER("q_danger", "Danger areas", "hostile mobs at or above your level, tinted red (QuestieDB)", false),
        // b-travel-layer (the user, via tracking on test53): the game's own docks, the tram, flight masters, known flights
        TRAVEL("q_travel", "Travel", "docks and crossings, the tram, flight masters, your known flights", true),
        // (test73: the "Aggro rings" layer is gone - the user: "let's remove the aggro circles from the bottom screen")
    }

    fun on(l: Layer): Boolean = get(l.key, l.default)
    fun toggle(l: Layer) = put(l.key, !on(l))

    companion object {
        /** Home's small map shows a "!" only this near (yards) */
        const val SMALL_NEAR_YD = 200.0

        /**
         * On Home's small map ([compact]): a "!" only within SMALL_NEAR_YD and only while the SMALL switch is on; another quest's
         * objective not at all (the mock: the nearby "!" and the focused quest only; the tracked quests' numbered bubbles stay, the
         * user's 2026-10-02 ruling). An untracked quest's turn-in DOES show, the game's gold "?" as on the open map (the user on test
         * 1545: "Completed quests are not showing on my minimap in the home area unless I click into it (like just the gold ? On its
         * own) if its not tracked specifically"); the game's own minimap shows every turn-in. On the open map: everything its own
         * switch allows.
         */
        fun smallMapShows(compact: Boolean, small: Boolean, kind: Kind, yards: Double): Boolean = when {
            !compact -> true
            kind == Kind.AVAIL -> small && yards <= SMALL_NEAR_YD
            kind == Kind.OTHER_OBJECTIVE -> false
            else -> true
        }
    }

    enum class Kind { AVAIL, OTHER_OBJECTIVE, OTHER_TURN_IN, TRACKED }
}
