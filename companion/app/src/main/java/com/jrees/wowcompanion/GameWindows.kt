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
 * - Shop (feat/shop-slice; the user, 2026-12-08: "make the shop button link to the shop menu on the top screen") = a tap on the cell that
 *   clicks StoreMicroButton, the game's own Shop button (the game's radial: StoreMicroButton:Click()); the Shop is the game's protected
 *   store, so this click is its only route (never ToggleStoreUI from add-on code); its close cell clicks the same button again (the game's
 *   toggle). Radial.lua r33 / gwin w2; greyed with why when the game says no ([Doc.off]: kiosk, unavailable, hidden; [Doc.offText] the
 *   game's own words); an older add-on (w1) has no Shop: [NO_ADDON_LINE].
 * - Dungeon Journal (feat/dj-pad; the user, 2026-12-08: "What about dungeon journal?", their pick "Make its own window pad-friendly") = the
 *   third-party add-on DungeonJournal's own window on the top screen, opened and closed by the pause row's insecure cells 12 / 13 (Radial
 *   r34's djPad: one call of that add-on's own toggle); the doc's `dj` part exists only while that add-on is loaded, and the slice is
 *   HIDDEN without it ([djHidden]). While its window shows the add-on's capture holds for guest [DJ_HOLDER] and its controller drives the
 *   window there; the app only sends LB / LT ([DJ_LB_COL] / [DJ_LT_COL]: the game's emulated Ctrl / Shift, never heard by a frame). B is the
 *   window's own (its back, then its close), never Home's close cell. Greyed in a fight.
 * In a fight: the Clock opens (a plain window the game shows in fights); Collections, the Shop and Minimap Settings say "After the fight" on the
 * wheel's line and the wheel stays (the journal loads on demand with protected toy buttons; the tracking box is read and pressed
 * through the screen). B on Home closes a window the wheel opened (a tap on the cell that clicks the window's own close button), as B
 * leaves a room. Nothing else: no CVar, no binding, no macro, no Blizzard toggle from add-on code. No Android in it.
 */
object GameWindows {
    /** the wheel's keys (the game's own slice keys, gamepadradial.lua) */
    const val COLLECTIONS = "collections"
    const val CLOCK = "time"
    const val TRACKING = "tracking"
    /** feat/shop-slice: the game's Shop (the pause wheel's "store" slice) */
    const val STORE = "store"
    /** feat/dj-pad: the DungeonJournal add-on's window */
    const val DJ = "dj"
    val KEYS = setOf(COLLECTIONS, CLOCK, TRACKING, STORE, DJ)
    /** feat/dj-pad: the capture's guest id while the journal's window holds the controller, and the pause row's LB / LT cells */
    const val DJ_HOLDER = "dj"
    const val DJ_LB_COL = 14
    const val DJ_LT_COL = 15
    /** the `gwin` version that brings the Shop (Radial.lua r33: "w2") */
    const val SHOP_SINCE = 2
    /** the Shop greyed: the game's kiosk mode, the game's shop off (its button disabled) */
    const val SHOP_KIOSK_LINE = "No Shop in kiosk mode"
    const val SHOP_OFF_LINE = "The Shop is unavailable"
    /** the game's own words are used up to this length (the wheel's one line) */
    const val OFF_TEXT_MAX = 48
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
        /** the document's version (w1 = 1, w2 = 2: the Shop) */
        val ver: Int = 1,
        /** feat/shop-slice: why a window cannot open (key -> "kiosk" | "unavailable" | "hidden") and the game's own words for it */
        val off: Map<String, String> = emptyMap(),
        val offText: Map<String, String> = emptyMap(),
        /** feat/dj-pad: the DungeonJournal add-on's window, null = that add-on is not loaded (the slice hidden) */
        val dj: Dj? = null,
    )

    /** feat/dj-pad: the doc's `dj` part: its open / close cells on the pause row, shown, our capture holding it, its own controller entry */
    data class Dj(val open: Int, val close: Int, val shown: Boolean, val held: Boolean, val pad: Boolean)

    fun parseDj(o: JSONObject?): Dj? {
        if (o == null) return null
        val open = o.optInt("open", -1); val close = o.optInt("close", -1)
        if (open < 0 || close < 0) return null
        return Dj(open, close, o.optBoolean("shown", false), o.optBoolean("held", false), o.optBoolean("pad", false))
    }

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
        fun words(k: String): Map<String, String> {
            val j = o.optJSONObject(k) ?: return emptyMap()
            return j.keys().asSequence().mapNotNull { key -> j.optString(key, "").takeIf { it.isNotBlank() }?.let { key to it } }.toMap()
        }
        val ver = Regex("""^w(\d+)$""").find(o.optString("v"))?.groupValues?.get(1)?.toIntOrNull() ?: 1
        return Doc(o.optString("row", "").ifEmpty { null }, ints("cols"), ints("x"), flags("has"), flags("shown"),
            GameMenuModel.box(o.optJSONObject("trk")), o.optString("why"), ver, words("off"), words("offt"), parseDj(o.optJSONObject("dj")))
    }

    /** feat/shop-slice: the Shop's grey line: the game's own words when short, else ours by the add-on's reason */
    fun shopOffLine(doc: Doc): String {
        doc.offText[STORE]?.trim()?.takeIf { it.length <= OFF_TEXT_MAX }?.let { return it }
        return when (doc.off[STORE]) {
            "kiosk" -> SHOP_KIOSK_LINE
            "unavailable" -> SHOP_OFF_LINE
            else -> NOT_HERE_LINE
        }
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
        if (key == DJ) {
            val dj = doc.dj ?: return Open.Refuse(NOT_HERE_LINE)
            if (fight) return Open.Refuse(FIGHT_LINE)
            return if (dj.shown) Open.Shown else Open.Cell(HomePauseModel.ROW, dj.open)
        }
        if (key == STORE && doc.ver < SHOP_SINCE) return Open.Refuse(NO_ADDON_LINE)
        if (fight && key != CLOCK) return Open.Refuse(FIGHT_LINE)
        if (key == TRACKING) return if (TRACKING in doc.has) Open.Info else Open.Refuse(NOT_HERE_LINE)
        if (key in doc.shown) return Open.Shown
        if (key !in doc.has) return Open.Refuse(if (key == STORE) shopOffLine(doc) else NOT_HERE_LINE)
        val row = doc.row ?: return Open.Refuse(NO_ADDON_LINE)
        val col = doc.cols[key] ?: return Open.Refuse(NO_ADDON_LINE)
        return Open.Cell(row, col)
    }

    /** the wheel's grey for [key] now (the pick's refusal), null = it can be picked */
    fun offLine(key: String, doc: Doc?, fight: Boolean): String? = (open(key, doc, fight) as? Open.Refuse)?.line

    /** feat/dj-pad: the journal's slice is hidden (not greyed): the DungeonJournal add-on is not loaded, or no document yet */
    fun djHidden(doc: Doc?): Boolean = doc?.dj == null

    /** feat/dj-pad: the pause row's cell the app's own LB / LT go to while the journal's window holds the controller ([holder] = the
     *  capture's), or -1 (not the journal's: the key is left to whoever has it) */
    fun djShoulderCol(holder: String, key: String): Int = when {
        holder != DJ_HOLDER -> -1
        key == DirectPadKeys.LB -> DJ_LB_COL
        key == DirectPadKeys.LT -> DJ_LT_COL
        else -> -1
    }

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
