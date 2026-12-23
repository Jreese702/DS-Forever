package com.jrees.wowcompanion

/**
 * WHY THERE IS NO CHARACTER PICTURE (YET), in one short line for the room and the setting: the owner saw the emblem and nothing else, and
 * could not tell waiting from broken. The facts are [FigureStore.why]'s; the words are here. Pure but for [line].
 */
object FigureSays {
    enum class Code {
        /** nothing to explain: a picture is there, or the last run went well */
        FINE,
        /** the game has not told race and gear yet */
        GAME,
        NOTED, WIFI, SERVERS, UNHAD, CANNOT, MEMORY, LIST, PLAY, DISK, CRASHED, AGAIN
    }

    /** [n]: files that are missing; [piece]: what cannot be drawn (its name once [FigurePane] knows it) */
    data class Why(val code: Code, val n: Int = 0, val piece: String? = null)

    /** the state as last worked out while the setting is on (the setting's own line); null = not known, or off */
    @Volatile var line: String? = null

    fun words(w: Why): String? = when (w.code) {
        Code.FINE -> null
        Code.GAME -> "The game has not told race and gear yet"
        Code.NOTED -> "Comes the next time you start the game"
        Code.WIFI -> "Missing art waits for Wi-Fi"
        Code.SERVERS -> "Download failed, tries again later"
        Code.UNHAD -> "Some art is not to be had yet, tries again"
        Code.CANNOT -> if (w.piece == null) "This outfit cannot be drawn" else "Cannot be drawn: ${w.piece}"
        Code.MEMORY -> "Not enough memory last time, tries again"
        Code.LIST -> "The game's file list is missing here"
        Code.PLAY -> "Play came first: wait on the start screen"
        Code.DISK -> "No room to save the picture"
        Code.CRASHED -> "Drawing failed twice, tries again tomorrow"
        Code.AGAIN -> "Did not work, tries again later"
    }

    /** what the player is told of a picture that is to come during play ([LiveFigure]). null = nothing does: the next start is true then */
    internal fun live(s: LiveRun.State?): String? = when (s) {
        null, LiveRun.State.KIT, LiveRun.State.WARNED -> null
        LiveRun.State.SOON, LiveRun.State.LOADED -> "New picture on its way"
        LiveRun.State.FIGHT -> "New picture after the fight"
        LiveRun.State.MEMORY -> "New picture waits for free memory"
        LiveRun.State.WIFI -> words(Why(Code.WIFI))
        LiveRun.State.SERVERS -> words(Why(Code.SERVERS))
        LiveRun.State.UNHAD -> words(Why(Code.UNHAD))
        LiveRun.State.DISK -> words(Why(Code.DISK))
        LiveRun.State.FAILED -> words(Why(Code.AGAIN))
    }
    const val NEXT_START = "Updates at the next start"
    /** the line under a picture that shows the outfit before */
    @Volatile var old: String = NEXT_START

    /** the setting's own line. null = its usual words */
    @Volatile var setting: String? = null
    fun settingWords(w: Why, line: String?): String? = when (w.code) {
        Code.NOTED -> null                                                  // the usual words say when
        else -> line
    }

    /** a run's own words (the log's) -> what the player is told */
    fun codeOf(why: String): Code = when {
        "low memory" in why || "out of memory" in why || "bad_alloc" in why -> Code.MEMORY
        "a game table is not on this device" in why -> Code.LIST
        "can be saved" in why || "cannot be saved" in why -> Code.DISK
        "servers do not answer" in why -> Code.SERVERS
        "indoor maps still have" in why -> Code.NOTED                       // nothing wrong: its turn comes
        else -> Code.AGAIN
    }

    private val SLOT = Regex("\\bslot (\\d+)")
    private val ITEM = Regex("\\b(?:item|cloak|shoulder|weapon) (\\d+)")
    /** the piece a refusal names, as the worn gear calls it: [name] gets (slot, null) or (null, item). null = the refusal names none */
    fun piece(why: String, name: (Int?, Int?) -> String?): String? =
        SLOT.find(why)?.let { m -> name(m.groupValues[1].toInt(), null) } ?: ITEM.find(why)?.let { m -> name(null, m.groupValues[1].toInt()) }
}
