package com.jrees.wowcompanion

/**
 * Who is asking, and the filter for the quest givers the game itself listed (the map's "!").
 *
 * THE BUNDLED GIVERS ARE GONE (the art harvest, the user 2026-10-09: no game data in the APK; "DROP the AzerothCore NPC pins"):
 * assets/quests_<continent>.json, baked from a 3.3.5a world database, and the filter that guessed from it. The "!" comes from
 * QuestieDB's available quests (Quests' qdbavail, MapView.deriveDbQuests) when Questie is installed, and from the givers the
 * game itself listed in a dialog (the harvester's map.qg) - both through [Me].
 */
object QuestStore {

    /** who is asking; [done] and [on] are quest ids */
    class Me(val level: Int, val race: Int, val cls: Int, val on: Set<Int>, val done: Set<Int>)

    /**
     * A RECORDED giver's offer list (harvester, map.qg): the game itself listed these quests in
     * its dialog, so level, race and prerequisites are already satisfied -- only "done since" and
     * "taken since" can have changed.
     */
    fun offersRecorded(ids: IntArray, me: Me): Boolean {
        for (id in ids) if (id !in me.done && id !in me.on) return true
        return false
    }

    /**
     * WHO IS ASKING, NOW (the user on test 1545: "the quests on the minimap take forever to update if it gets accepted it still shows on
     * the minimap for like 30 seconds"): [me] rides the map's full snapshot (map.me: Map.lua sends one on the 15 s heartbeat, later in a
     * fight), but the Quests add-on's log document comes 0.25 s after QUEST_ACCEPTED / QUEST_TURNED_IN / QUEST_REMOVED. So the log
     * document's quests ([log], null before one came) are the quests the player is on; a quest of map.me.on that no log document ever
     * listed ([seen]: the hidden ones) still counts; and a quest that left the log while ready to hand in ([turnedIn]) counts as done
     * until map.me.done says so, or its giver's "!" would flash back for that second.
     */
    fun live(me: Me, log: Set<Int>?, seen: Set<Int>, turnedIn: Set<Int>): Me {
        if (log == null) return me
        val on = HashSet<Int>(log)
        for (id in me.on) if (id !in seen) on.add(id)
        val done = if (turnedIn.isEmpty()) me.done else me.done + turnedIn
        return Me(me.level, me.race, me.cls, on, done)
    }
}
