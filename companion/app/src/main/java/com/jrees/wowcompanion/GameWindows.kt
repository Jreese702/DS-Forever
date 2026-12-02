package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * THE PAUSE WHEEL'S GAME WINDOWS, ITS RULES (the owner's ruling 2026-12-02, issue 651 "no collections tab at all": "Open game windows":
 * Collections, Clock and Minimap Settings stop being greyed "Coming later" and open the GAME'S OWN windows, as the game's own radial does).
 * The add-on's half is Spells' Radial.lua r31: the "radial" secure row's cells after the 24 items are secure CLICKS on the game's own
 * buttons, and its `gwin` document says which cells, what the game has and what it shows:
 *  - Collections = a tap on the cell that clicks CollectionsMicroButton (the game's micro button; it toggles CollectionsJournal);
 *  - Clock = a tap on the cell that clicks TimeManagerClockButton (the minimap clock: it toggles the game's stopwatch / alarm window);
 *  - Minimap Settings = the game's minimap TRACKING menu: a menu button that opens on the mouse's press, which a secure click does not
 *    make, so the app presses the button's own box as a finger does (the Game Menu's gm3 route): the pause row's "wininfo" asks for a
 *    fresh `gwin`, and its `trk` box is pressed.
 * In a fight: the Clock opens (a plain window the game shows in fights); Collections and Minimap Settings say "After the fight" on the
 * wheel's line and the wheel stays (the journal loads on demand with protected toy buttons; the tracking box is read and pressed
 * through the screen). B on Home closes a window the wheel opened (a tap on the cell that clicks the window's own close button), as B
 * leaves a room. Nothing else: no CVar, no binding, no macro, no Blizzard toggle from add-on code. No Android in it.
 */
object GameWindows {
    /** the wheel's keys (the game's own slice keys, gamepadradial.lua) */
    const val COLLECTIONS = "collections"
    const val CLOCK = "time"
    const val TRACKING = "tracking"
    val KEYS = setOf(COLLECTIONS, CLOCK, TRACKING)
    /** the pause row's column that asks for a fresh `gwin` (Radial.lua pr4) */
    const val INFO_CMD = "wininfo"
    const val INFO_COL = 11
    /** the line in a fight (PolestarTab's words: the app's one "after combat" line) */
    const val FIGHT_LINE = PolestarTab.FIGHT_LINE
    const val NO_ADDON_LINE = "Comes with the next add-on update"
    const val NOT_HERE_LINE = "Not in this game now"
    /** how long a Minimap Settings pick waits for the fresh document */
    const val INFO_WAIT_MS = 2_000L

    /** Radial.lua r31's `gwin` document, read */
    data class Doc(
        val row: String?,
        val cols: Map<String, Int>,
        val close: Map<String, Int>,
        val has: Set<String>,
        val shown: Set<String>,
        val trk: GameMenuModel.Box?,
        val why: String,
    )

    fun parse(o: JSONObject?): Doc? {
        if (o == null || o.optString("type") != "gwin") return null
        fun ints(k: String): Map<String, Int> {
            val j = o.optJSONObject(k) ?: return emptyMap()
            return j.keys().asSequence().mapNotNull { key -> j.optInt(key, -1).takeIf { it >= 0 }?.let { key to it } }.toMap()
        }
        fun flags(k: String): Set<String> {
            val j = o.optJSONObject(k) ?: return emptySet()
            return j.keys().asSequence().filter { j.optBoolean(it, false) }.toSet()
        }
        return Doc(o.optString("row", "").ifEmpty { null }, ints("cols"), ints("x"), flags("has"), flags("shown"),
            GameMenuModel.box(o.optJSONObject("trk")), o.optString("why"))
    }

    /** what a pick of slice [key] does */
    sealed class Open {
        /** tap [col] on [row] (a secure click on the game's own button), the wheel closes */
        data class Cell(val row: String, val col: Int) : Open()
        /** Minimap Settings: the wheel closes, the pause row's [INFO_COL] asks for the box, then the box is pressed */
        object Info : Open()
        /** the window shows already: the wheel just closes */
        object Shown : Open()
        /** greyed: [line] on the wheel's line, the wheel stays */
        data class Refuse(val line: String) : Open()
    }

    /** where a pick of [key] goes with the add-on's last [doc], in a fight or not */
    fun open(key: String, doc: Doc?, fight: Boolean): Open {
        if (key !in KEYS) return Open.Refuse(NOT_HERE_LINE)
        if (doc == null) return Open.Refuse(NO_ADDON_LINE)
        if (fight && key != CLOCK) return Open.Refuse(FIGHT_LINE)
        if (key == TRACKING) return if (TRACKING in doc.has) Open.Info else Open.Refuse(NOT_HERE_LINE)
        if (key in doc.shown) return Open.Shown
        if (key !in doc.has) return Open.Refuse(NOT_HERE_LINE)
        val row = doc.row ?: return Open.Refuse(NO_ADDON_LINE)
        val col = doc.cols[key] ?: return Open.Refuse(NO_ADDON_LINE)
        return Open.Cell(row, col)
    }

    /** the wheel's grey for [key] now (the pick's refusal), null = it can be picked */
    fun offLine(key: String, doc: Doc?, fight: Boolean): String? = (open(key, doc, fight) as? Open.Refuse)?.line

    /** the Minimap Settings box from a fresh document (why "info"), or null */
    fun trackingBox(doc: Doc?): GameMenuModel.Box? = doc?.trk?.takeIf { TRACKING in doc.has }

    /**
     * B on Home: the close cell of a window the WHEEL opened ([opened]) that the game still shows, or null (B is Home's as always).
     * The newest first; a window shown by the player's own route is left alone.
     */
    fun closeFor(doc: Doc?, opened: List<String>): Open.Cell? {
        if (doc == null) return null
        val row = doc.row ?: return null
        for (k in opened.asReversed()) {
            if (k !in doc.shown) continue
            val col = doc.close[k] ?: continue
            return Open.Cell(row, col)
        }
        return null
    }

    /** the windows the wheel opened that are still shown ([doc] says which are gone); a mark younger than [GRACE_MS] stays (the window
     *  shows a frame after the click, and a document can come between) */
    fun stillOpen(doc: Doc?, opened: Map<String, Long>, now: Long): Map<String, Long> =
        if (doc == null) opened else opened.filter { (k, at) -> k in doc.shown || now - at < GRACE_MS }
    const val GRACE_MS = 1_500L

    /**
     * THE APP'S STATE (one per process, like [ExitNow]): the last document and the windows the wheel opened (key -> when). CompanionHost
     * feeds [onDoc]; the pause view reads [doc] and calls [markOpened]; Home's B asks [closeFor] with [opened].
     */
    @Volatile var doc: Doc? = null
        private set
    private val openedNow = LinkedHashMap<String, Long>()
    val opened: List<String> get() = synchronized(openedNow) { openedNow.keys.toList() }

    fun onDoc(o: JSONObject?, now: Long) {
        val d = parse(o) ?: return
        doc = d
        synchronized(openedNow) { val keep = stillOpen(d, openedNow, now); openedNow.clear(); openedNow.putAll(keep) }
    }
    fun markOpened(key: String, now: Long) = synchronized(openedNow) { openedNow.remove(key); openedNow[key] = now }
    fun markClosed(key: String) = synchronized(openedNow) { openedNow.remove(key) }
    /** tests only */
    fun reset() { doc = null; synchronized(openedNow) { openedNow.clear() } }
}
