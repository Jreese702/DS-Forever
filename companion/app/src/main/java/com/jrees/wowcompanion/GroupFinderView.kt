package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.jrees.wowcompanion.GroupFinderModel.Action
import com.jrees.wowcompanion.GroupFinderModel.Activity
import com.jrees.wowcompanion.GroupFinderModel.ActivityText
import com.jrees.wowcompanion.GroupFinderModel.Display
import com.jrees.wowcompanion.GroupFinderModel.FilterRow
import com.jrees.wowcompanion.GroupFinderModel.ListingRow
import com.jrees.wowcompanion.GroupFinderModel.ListingView
import com.jrees.wowcompanion.GroupFinderModel.PostGate
import com.jrees.wowcompanion.GroupFinderModel.Result
import com.jrees.wowcompanion.GroupFinderModel.Row
import com.jrees.wowcompanion.GroupFinderModel.SearchGate
import com.jrees.wowcompanion.GroupFinderModel.SearchStatus
import com.jrees.wowcompanion.GroupFinderModel.Slot
import com.jrees.wowcompanion.GroupFinderModel.Tone
import com.jrees.wowcompanion.GroupFinderModel.WhoGate
import com.jrees.wowcompanion.GroupFinderModel.WhoOption
import com.jrees.wowcompanion.GroupFinderModel.WhoPlayer
import org.json.JSONObject

/**
 * THE GROUP FINDER ROOM (groupfinder session): the game's "Looking For Group" window (LFGParentFrame) with its three tabs, drawn
 * with kit calls only to UI Art's specs in `wow-companion-design/groupfinder/`:
 * - tab 1, CREATE LISTING (`LISTING_SPEC.md`, after `tools/kitpreview/ListingSample.kt`; user 2026-09-30: "B, the game's own
 *   window", Quests & Zones / Custom greyed with the reason, Back reads the game's Delist while listed);
 * - tab 2, the GROUP BROWSER (`SPEC.md`, after `FinderSample.kt`; the user's picks 2026-09-28: the list and the chosen entry side
 *   by side, the game's two drop-downs, only the actions that can be done);
 * - tab 3, the WHO LIST (`WHO_SPEC.md`, after `WhoSample.kt`; user 2026-09-30: "Only in Group Finder, like the game", no jumping
 *   between rooms).
 * B that leaves the room goes HOME (user, 2026-09-28 23:12). While the game's own window is open (every Who answer opens it),
 * B is the game's own close, pressed by the capture (the addon's spec.back); the next B is the room's (UI Art, told to the user).
 * THE TABS STAND ON TOP (the user, 2026-11-25: "On all of the rooms that have the tabs on the right side we need to move the test to the
 * top and make them so that L and R shift the tabs left and right"): one row under the header ([RoomTabRow]), the page the whole width
 * under it; L / R ([shoulder], the app's own reader) step them, no wrap; a cursor landing on a tab opens it.
 *
 * The data is [GroupFinderModel] (the addon's `gfcat` / `gf` documents). Every game action is ONE tap on a pad row: `gf`
 * (search, invite, delist), `gfl` (the listing's roles and Post), `gfw` (the Who search and its invite), `gfclose` (the SECURE
 * cell that presses the game's own close button when the room is left by touch). Choosing a line, folding, ticking a draft or a
 * filter and scrolling are no game action. Send Message shows the Chat room with the name ready (the chat session's
 * `whisperTo`); nothing is sent to the game for it.
 */
class GroupFinderView(context: Context) : View(context), BLeadsHome, RoomKeep {

    /** BottomSync round 2 (RoomKeep): the tab, the browser's category and the list's scroll, for a host made again */
    override fun keepUi(): Map<String, String> = buildMap {
        put("tab", tab.toString()); put("scroll", listScroll.toString())
        category?.let { put("category", it.toString()) }
    }
    /** the tab the game's window is still on (no tap: [showTab] is the room's own), the browser's category and the scroll */
    override fun restoreUi(k: Map<String, String>) {
        val t = k["tab"]?.toIntOrNull()?.takeIf { it in LISTING..WHO } ?: return
        showTab(t)
        k["category"]?.toIntOrNull()?.let { category = it }
        k["scroll"]?.toFloatOrNull()?.let { listScroll = it }
        invalidate()
    }

    /** B that leaves the room: the activity shows Home */
    var onLeave: () -> Unit = {}
    /** Send Message: the Chat room with the name ready (the chat session's `whisperTo`) */
    var onWhisper: (String) -> Unit = {}
    /** the chat session's `ChatNames.canWhisper`: a name typed chat cannot spell leaves Send Message grey */
    var canWhisper: (String) -> Boolean = { true }

    var catalogue: GroupFinderModel.Catalogue? = null
        private set
    var state: GroupFinderModel.State? = null
        private set

    private companion object {
        /** a leave this soon after the visit's own open tap closes the game's window even before the addon reports it open */
        const val OPEN_CLOSE_MS = 3_000L      // (b85's limit; b89 closes on any leave of a visit that opened the window)
        /** the hold unconfirmed this long (the addon's ctl.held) = asked again */
        const val HOLD_CHECK_MS = 700L
        const val LISTING = 0
        const val BROWSE = 1
        const val WHO = 2
        val TAB_ICONS = listOf("tab_listing", "tab_browse", "tab_wholist")
        const val WHO_WAIT_MS = 6000L
        /** the game window's first tab report after the room comes on is its opening, not a switch (it never moves the room off tab 1) */
        const val LANDING_MS = 3000L
        const val PRESS_MIN_MS = 160L         // a press stays visibly DOWN at least this long (Interact's PressLook rule)
        // the lists' heights (issue 752)
        const val HEAD_H = 64f                // a folding heading of the browser: it has air of its own instead of a plate
        const val LINE_H = 100f
        const val ACT_H = 64f                 // Create Listing: a line of activities
        const val ROLES_END = 184f            // Create Listing: the roles band's foot
    }

    // ---------------------------------------------------------------- the app's own choices
    private var tab = LISTING                   // the shown tab; follows the game's window when it switches tab (not on its opening)
    private var lastWinTab: String? = null
    /** the room just came on: the game window's first tab report (our own open behind the room) does not move the room off tab 1 */
    private var landing = false
    // the Group Browser
    private var category: Int? = null           // the Category drop-down's value
    private var mineChosen = false              // "Your Listing" was the last choice
    private var ticked: Set<Int> = emptySet()   // Filter by activity (greys, never searches)
    private var chosen: String? = null          // the chosen line, by its leader's name (lines re-order; names do not)
    private val folded = HashSet<Boolean>()     // folded headings: true = Players, false = Groups
    private var open: String? = null            // "category", "activity", "group:<id>"; on Who "wfilter", "wclass", "wrace"
    private var listScroll = 0f
    private var listContent = 0f
    private var menuScroll = 0f
    private var menuContent = 0f
    private var menuView = 0f
    /** the controller was used in a menu: its row is brought into view once, on the next draw (a finger's scroll stays where it was left) */
    private var menuFollow = false
    private var listBox = RectF()
    private val HOME_CLEAR = 40f
    // Create Listing
    private var backToCats = false              // the game's Back: the category buttons again (a category then starts a fresh draft)
    private var foldedGroups: Set<Int> = emptySet()
    private var foldedFor: Int? = null          // the category the folds were set for (the game folds on opening a category)
    private var actScroll = 0f
    private var actContent = 0f
    private var actBox = RectF()
    // the Who List
    private var whoChosen: String? = null
    private var whoScroll = 0f
    private var whoContent = 0f
    private var whoBox = RectF()
    private var whoSearching = false            // our search is on its way: the search square grey, "Searching..."
    private var whoAtAsked: Double? = null      // the answer's stamp when we searched: a new stamp ends the wait
    private val whoGiveUp = Runnable { whoSearching = false; invalidate() }

    // ---------------------------------------------------------------- the controller's glow
    private sealed class Fk {
        object Category : Fk()
        object Activity : Fk()
        object Search : Fk()
        object No : Fk()
        object WhoFilter : Fk()
        object Mine : Fk()                          // Group Browser before a search: "Your Listing" over the categories
        object Start : Fk()                         // Group Browser, nothing found: Create Listing
        data class Heading(val solo: Boolean) : Fk()
        data class Line(val name: String) : Fk()
        data class Button(val i: Int) : Fk()        // 0 = the X button (the foot, or Post), 1 = the Y button (over it, or Back)
        data class Tab(val i: Int) : Fk()
        data class MenuRow(val i: Int) : Fk()
        data class Role(val i: Int) : Fk()          // Create Listing: Tank, Healer, Damage, New Players Welcome
        data class Cat(val id: Int) : Fk()          // a category button (Create Listing; Group Browser before a search)
        data class Act(val key: String) : Fk()      // Create Listing: "a<activityID>" or "g<groupID>"
        data class WhoLine(val name: String) : Fk()
    }

    /** [mark] = where the cursor is drawn: the control itself, not its larger touch box */
    private class Nav(val key: Fk, val r: RectF, val mark: RectF = r, val act: () -> Unit)

    private val nav = ArrayList<Nav>()          // every target, in full (the D-pad reaches lines out of view)
    private val hits = ArrayList<Nav>()         // what a finger can touch now (clipped to what shows)
    private val groupArrows = HashMap<Int, RectF>()

    // ---- PRESS FEEDBACK (the user, 2026-10-07: "Popups working, all other context buttons should have similar feedback"): Interact's
    // PressLook on the room's buttons. A finger shows its button DOWN while on it and PRESS_MIN_MS after it lifts; the controller's
    // A / X / Y shows the button it performs DOWN at once, never waiting for the game's document. Only the drawing changes.
    private val pressable = HashSet<Fk>()       // the buttons drawn usable this frame: only these are drawn pressed
    private var fingerKey: Fk? = null           // the button a finger is on
    private var pressKey: Fk? = null            // the last press keeps its DOWN look until pressUntil (uptime)
    private var pressUntil = 0L

    private fun isDown(k: Fk) = fingerKey == k || (pressKey == k && SystemClock.uptimeMillis() < pressUntil) || padNow.isDown(k)

    /** b117 (the user on b116: "the button push is delayed a moment after I push it"): [onPad] runs on the game's document, a
     *  round trip after the press. The app's own controller reader (PadHub, via Spells' PressFeedback) shows A / X / Y's button
     *  DOWN in the press's own frame; the drawing only, what the press does still comes from the document */
    private val padNow = PressFeedback(this).apply {
        padTarget = { k ->
            if (!shown || state?.controllerHeld != true) null
            else when (k) {
                "PAD1" -> focus?.takeIf { f -> nav.any { it.key == f && it.act != null } }
                "PAD3" -> if (open == null) Fk.Button(0) else null
                "PAD4" -> if (open == null) Fk.Button(1) else null
                else -> null
            }
        }
    }

    private fun flash(k: Fk?) {
        if (k == null || k !in pressable) return
        pressKey = k; pressUntil = SystemClock.uptimeMillis() + PRESS_MIN_MS
        invalidate()
        postInvalidateDelayed(PRESS_MIN_MS + 10L)
    }

    /** one of the game's red buttons with its glyph, pushed in while [key] is pressed (the kit's press: UiKit.button DOWN, art-kit) */
    private fun kitButton(c: Canvas, r: RectF, label: String, glyph: String?, enabled: Boolean, key: Fk) {
        if (enabled) pressable += key
        val down = isDown(key)
        val st = if (down) UiKit.Button.DOWN else if (enabled) UiKit.Button.UP else UiKit.Button.DISABLED
        if (glyph == null) UiKit.button(c, r, label, st) else UiKit.button(c, r, label, glyph, st)
    }

    /** a kit piece with no pressed state of its own (search square, role, category): pushed in over [r] while [key] is pressed */
    private fun pushed(c: Canvas, r: RectF, enabled: Boolean, key: Fk, draw: () -> Unit) {
        if (enabled) pressable += key
        UiKit.pressed(c, r, isDown(key), draw)
    }
    private var focus: Fk? = null
    /**
     * where the cursor goes as soon as that target is drawn (the room just opened; a category opened its activities; Back showed the
     * categories): the user's ruling (LATER 19, 2026-09-30) "it should already be there", no press to make it appear
     */
    private var pendingFocus: (() -> Fk?)? = null
    private var lastPadN = -1

    // ---------------------------------------------------------------- the addon's documents; showing and leaving

    private var shown = false
    private var holdSent = false
    /** the room is being left with B: the release tells the capture "B" (interact's contract) */
    private var leftByB = false
    /** what the next B does, as last told to the capture (v3's bnext): "home" or "back"; null = not told yet */
    private var bTold: String? = null

    /** a `gf`, `gfcat` or `gfack` document (MainActivity routes them here) */
    fun onDoc(msg: JSONObject) {
        when (msg.optString("type")) {
            "gfcat" -> GroupFinderModel.parseCatalogue(msg)?.let { catalogue = it }
            "gf" -> GroupFinderModel.parseState(msg)?.let { s ->
                // a search the game's own window made shows its category in the drop-down, as the game's does
                val sc = s.search.category
                if (!s.search.mine && sc != null && s.search.status != SearchStatus.IDLE && sc != category) {
                    category = sc; mineChosen = false; ticked = emptySet()
                }
                // the game's window opened, or switched its tab: the room shows that tab (a Who answer opens its Who tab)
                val wt = s.windowTab
                if (landing && wt != null) landing = false          // the window our open showed: the room stays on its first tab
                else if (wt != null && wt != lastWinTab) when (wt) { "listing" -> showTab(LISTING); "browse" -> showTab(BROWSE); "who" -> showTab(WHO) }
                lastWinTab = wt
                // a new Who answer ends our wait
                if (whoSearching && s.who?.at != null && s.who.at != whoAtAsked) { whoSearching = false; removeCallbacks(whoGiveUp) }
                // listed: the game's Back is Delist now, never a step back to the categories
                if (s.listing.on) backToCats = false
                state = s
                if (shown && !holdSent) { holdSent = tap(s.keys.hold); if (holdSent) openWanted = true }
                openWhenHeld(s)
            }
            "gfack" -> if (msg.optString("op") == "who" && !msg.optBoolean("ok")) { whoSearching = false; removeCallbacks(whoGiveUp) }
        }
        invalidate()
    }

    /**
     * the room came on the screen: it takes the controller (the addon's `h`, no game action) and, every room alike (the user,
     * 2026-10-01: "Every room opens the game's own window behind it, as Professions does"), opens the game's own window behind it with
     * ONE tap on the secure open cell (a click on the game's own Group Finder button, in the game's code). Only while the window is
     * shut (the addon makes the cell inert while it is open, so it is never toggled shut), and only once the hold is REAL: capture v11
     * may queue the take behind another holder or a fight's enter (Home: "Never open the game window before a plain true or
     * state().holder == id"), so the open waits for a document that counts a new real hold
     */
    fun onShown() {
        shown = true; bTold = null
        padNow.setActive(true)
        // OPENS ON TAB 1 EVERY TIME, whatever the route (the user 2026-10-09: "it opens the second tab, but the game normally opens the
        // first tab by default"; LFGParentFrame's default), the cursor on that top tab (the tabs-open-on-landing rule)
        tab = LISTING; open = null; landing = true
        focus = Fk.Tab(LISTING)
        postDelayed({ landing = false }, LANDING_MS)             // no window report by then: later tab changes follow the game again
        openAfterTakes = state?.controllerTakes ?: 0
        holdSent = tap(state?.keys?.hold)
        openWanted = holdSent
        if (holdSent) holdCheck(0)
        invalidate()
    }

    /**
     * The hold, CONFIRMED (b88 22:40:50: the hold tap landed on the freelook park point - padstray n 5 - and the room showed without
     * the controller; Social's b83 race). Not held [HOLD_CHECK_MS] later while the room still shows = asked again, twice at most (the
     * addon's hold is idempotent).
     */
    private fun holdCheck(attempt: Int) {
        postDelayed({
            if (!shown || state?.controllerHeld == true || attempt >= 2) return@postDelayed
            val again = tap(state?.keys?.hold)
            Log.i("GroupFinder", "hold again (${attempt + 1}) ${if (again) "sent" else "not sent"}")
            holdCheck(attempt + 1)
        }, HOLD_CHECK_MS)
    }

    /** the window opens behind the room once the hold this show asked for is real (a new real hold, not queued or pending) */
    private var openWanted = false
    private var openAfterTakes = 0
    private fun openWhenHeld(s: GroupFinderModel.State) {
        if (!shown || !openWanted) return
        if (s.windowOpen == true) { openWanted = false; return }   // already open (the game's own key opened it): nothing to do
        if (!s.controllerHeld || s.controllerWait != null || s.controllerTakes <= openAfterTakes) return
        openWanted = false
        GroupFinderModel.openTap(s)?.let { if (TapBridge.tap(context, s.pad, GroupFinderModel.CLOSE_ROW, it)) openSentAt = System.currentTimeMillis() }
    }

    /** when this visit's open tap went out (0 = not this visit): a leave soon after closes the window even before the addon reports it */
    private var openSentAt = 0L

    /**
     * the room was left: the controller goes back (the addon's `f`); left while the game's own window is open (a Who answer opened
     * it), the SECURE cell presses the game's close button, once (never repeated on a missing answer)
     */
    fun onHidden() {
        padNow.setActive(false)
        // IN A FIGHT the room's own leave (the secure close, then `f`) is replaced by Interact's leave (capture i81, Home 2026-10-01):
        // nothing of ours is tapped there, and nothing is retried
        val fight = state?.combat == true
        if (fight) Log.i("GroupFinder", "left in a fight: Interact's leave lets go (no close / free tap of ours)")
        // b84 (21:52:39, Home as integrator - the user's go): B came 0.1 s before the window this visit OPENED; the addon's report
        // still said "shut", so no close went, the window stayed open behind Home and the room took the controller back (a second
        // B was needed). A leave within OPEN_CLOSE_MS of our own open tap closes too: the secure close is a no-op on a shut window,
        // and the one tap queue keeps it behind the open
        // b88 22:40:22: B 3.07 s after this visit's open, the addon's report still said "shut" and the window stayed open: any leave of a
        // visit that opened the window closes it (no time limit; the secure close is a no-op on a shut window)
        val openJust = openSentAt != 0L
        if (!fight && shown && (state?.windowOpen == true || openJust)) GroupFinderModel.closeTap(state)?.let { TapBridge.tap(context, state?.pad, GroupFinderModel.CLOSE_ROW, it) }
        val freeSent = !fight && shown && holdSent && tap(if (leftByB) state?.keys?.freeB ?: state?.keys?.free else state?.keys?.free)
        Log.i("GroupFinder", "left: shown $shown, hold sent $holdSent, by B $leftByB, window ${state?.windowOpen}, open just $openJust, free sent $freeSent")
        shown = false; holdSent = false; leftByB = false; bTold = null; open = null; focus = null; pendingFocus = null; openWanted = false
        openSentAt = 0L
    }

    /**
     * HOME'S SELF-HEAL (one rule for every room, 2026-09-30): the addon's NO-GAME-ACTION release of the shared capture (key `f`: the
     * room no longer wants the controller; the capture is released when it names "groupfinder"), sent WHATEVER this view's held / shown
     * flags say. Home calls it, at most once per 2 s, when a current interact doc names holder "groupfinder" while the room is not on
     * screen. It never opens or closes a game window and never presses anything in the game. True when the tap went out.
     */
    fun freeAgain(): Boolean {
        // in a fight a release is Interact's leave (capture i81 answers "tap leave"): ours is not sent there
        if (state?.combat == true) { Log.i("GroupFinder", "freeAgain: in a fight, Interact's leave does it; nothing sent"); return false }
        val col = state?.keys?.free
        val ok = tap(col)
        if (ok && !shown) holdSent = false
        Log.i("GroupFinder", "freeAgain: no-action free " + (if (ok) "sent (gf col $col)" else "NOT sent (col $col, state ${state != null})"))
        return ok
    }

    /**
     * where the next B leads: "back" while one of the room's menus is open (B closes it), else "home" (B is the game's close, then Home:
     * ONE B on every route, the user 2026-10-01). The addon takes the controller again with or without the game's close behind B.
     * Told on change only (no game action)
     */
    /** RC3: the app's own B read goes Home on the press when no menu is open (the same word [tellB] gives the addon) */
    override fun bLeadsHome(): Boolean = open == null

    private fun tellB() {
        if (!shown || !holdSent) return
        val now = if (open != null) "back" else "home"
        if (now == bTold) return
        val k = state?.keys ?: return
        if (tap(if (now == "home") k.bHome else k.bBack)) bTold = now
    }

    private fun tapOn(row: String, col: Int?): Boolean {
        val s = state ?: return false
        if (col == null) return false
        return TapBridge.tap(context, s.pad, row, col)
    }

    private fun tap(col: Int?): Boolean = tapOn(GroupFinderModel.PAD_ROW, col)
    private fun ltap(col: Int?): Boolean = tapOn(GroupFinderModel.LIST_ROW, col)
    /** a tick's taps in order (issue 672: the PICK's page, then its place); nothing when it has none */
    private fun ltaps(cols: List<Int>?): Boolean = !cols.isNullOrEmpty() && cols.all { ltap(it) }
    private fun wtap(col: Int?): Boolean = tapOn(GroupFinderModel.WHO_ROW, col)

    /** a tab: by A on it, a touch, LB / RB, or the game's own window. Menus close; the glow goes to the tab when it was on */
    private fun showTab(i: Int) {
        if (i == tab) return
        tab = i
        open = null; menuScroll = 0f
        focus = Fk.Tab(i)
        invalidate()
    }

    private fun currentCategory(): GroupFinderModel.Category? = GroupFinderModel.category(catalogue, category)

    private fun searchGate(): SearchGate = GroupFinderModel.searchGate(state, currentCategory())

    /** Search Again: ONE game action, the search tap for the chosen category */
    private fun searchAgain() {
        if (searchGate() == SearchGate.OK) tap(currentCategory()?.searchSlot)
    }

    /** a Category row: the list closes AND the category is searched (ONE game action), as in the game */
    private fun chooseCategory(row: GroupFinderModel.CategoryRow) {
        // from the menu, or from the page's own button: that is gone after the press, so the cursor goes to the drop-down which now names it
        if (open != null) closeMenu() else focus = Fk.Category
        chosen = null; listScroll = 0f
        val s = state
        if (row.mine) {
            // the game's SearchActiveEntry: my first activity's category, my activities in it ticked
            mineChosen = true
            category = s?.let { GroupFinderModel.categoryOfMine(catalogue, it) }
            val inCat = currentCategory()?.activities?.map { it.id }?.toSet() ?: emptySet()
            ticked = (s?.listing?.activities ?: emptyList()).filter { it in inCat }.toSet()
            if (s != null && s.enabled != false) tap(row.slot)
        } else {
            mineChosen = false
            if (category != row.category?.id) ticked = emptySet()
            category = row.category?.id
            if (searchGate() == SearchGate.OK) tap(row.slot)
        }
        invalidate()
    }

    private fun choose(name: String) {
        chosen = name
        invalidate()
    }

    private fun chosenResult(): Result? {
        val n = chosen ?: return null
        return state?.search?.results?.firstOrNull { it.leader == n }
    }

    private fun toggleMenu(which: String) {
        open = if (open == which) null else which
        menuScroll = 0f
        focus = if (open != null) Fk.MenuRow(menuStartRow()) else focusFor(which)
        invalidate()
    }

    /** where the cursor starts in an open menu: on the row already chosen (the Category list's current category), else the first */
    private fun menuStartRow(): Int {
        if (open != "category") return 0
        val i = GroupFinderModel.categoryRows(catalogue, state).indexOfFirst { if (it.mine) mineChosen else (!mineChosen && category == it.category?.id) }
        return if (i < 0) 0 else i
    }

    private fun closeMenu() {
        val was = open
        open = null; menuScroll = 0f
        focus = focusFor(was)
    }

    private fun focusFor(menu: String?): Fk = when {
        menu == "category" -> Fk.Category
        menu?.startsWith("w") == true -> Fk.WhoFilter
        else -> Fk.Activity
    }

    /** one step back out of a menu: a sub-menu to its parent, else the menu closes */
    private fun menuBack() {
        when {
            open?.startsWith("group:") == true -> { open = "activity"; menuScroll = 0f; focus = Fk.MenuRow(0) }
            open == "wclass" || open == "wrace" -> {
                val i = if (open == "wclass") 2 else 3
                open = "wfilter"; menuScroll = 0f; focus = Fk.MenuRow(i)
            }
            else -> closeMenu()
        }
    }

    // ---------------------------------------------------------------- drawing

    private val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ground = Paint().apply { color = Color.rgb(18, 14, 9) }
    private val rule = Paint().apply { color = Color.rgb(74, 58, 28) }

    private fun text(c: Canvas, s: String, x: Float, cy: Float, p: Paint) {
        c.drawText(Tr.t(s), x, cy - (p.ascent() + p.descent()) / 2f, p)
    }

    private fun add(key: Fk, r: RectF, mark: RectF = r, act: () -> Unit) {
        val n = Nav(key, r, mark, act)
        nav += n; hits += n
    }

    /** a target in a scrolled area: the D-pad knows its whole place, a finger only the part that shows */
    private fun addClipped(key: Fk, r: RectF, area: RectF, mark: RectF = r, act: () -> Unit) {
        nav += Nav(key, r, mark, act)
        val vis = RectF(r.left, maxOf(r.top, area.top), r.right, minOf(r.bottom, area.bottom))
        if (vis.bottom > vis.top) hits += Nav(key, vis, mark, act)
    }

    override fun onDraw(c: Canvas) {
        nav.clear(); hits.clear(); groupArrows.clear(); pressable.clear()
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Theme.ink)
        // the game's title, and which of its pages this is
        UiKit.header(c, w, "Looking For Group", when (tab) { LISTING -> "Create Listing"; WHO -> "Who List"; else -> "Group Browser" })
        // the tabs on top (RoomTabRow), before the page: its top edge covers their feet; the page below is drawn RoomTabRow.DY lower
        tabRow.draw(c, w, TAB_ICONS.map { UiKit.tex(it) }, tab, (focus as? Fk.Tab)?.i)
        c.save(); c.translate(0f, RoomTabRow.DY)
        val ph = h - RoomTabRow.DY
        val tabsX = w
        val right = w
        when (tab) {
            LISTING -> drawListing(c, w, ph, tabsX, right)
            WHO -> drawWho(c, w, ph, tabsX, right)
            else -> drawBrowse(c, w, ph, tabsX, right)
        }
        pendingFocus?.let { want -> want()?.let { f -> focus = f; pendingFocus = null } }
        drawFocus(c)
        c.restore()
        // the row was drawn before the cursor came to rest: a cursor that moved onto / off a tab is lit on the next frame
        if ((focus as? Fk.Tab)?.i != tabRow.cursorDrawn) postInvalidateOnAnimation()
        tellB()
    }

    private val tabRow = RoomTabRow(this)
    /** Create Listing: the foot's buttons' top in the page's coordinates (drawListing sets it each frame) */
    private var listFoot = 817f
    /**
     * the game's three tabs: Create Listing, Group Browser, Who List, in the row on top (drawn by [tabRow] before the page). The cursor
     * reaches them (Up from the page) and landing opens one; L / R step through them. Their boxes in the page's coordinates
     */
    @Suppress("UNUSED_PARAMETER")
    private fun tabs(c: Canvas, w: Float, tabsX: Float) {
        for (i in TAB_ICONS.indices) {
            val r = tabRow.pageBox(i) ?: continue
            // LATER 19 (the user's pick): the tab cursor is the tab's own lit frame, never the gold box (drawFocus skips tabs)
            nav += Nav(Fk.Tab(i), RectF(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - RoomTabRow.FEET)) { showTab(i) }
            hits += Nav(Fk.Tab(i), RectF(r.left - 4f, r.top, r.right + 4f, r.bottom)) { showTab(i) }
        }
    }

    /**
     * L / R from the app's own reader (the host's direct route; a relayed LB / RB the same): the tab before / after, no wrap, never while
     * a menu is open (the Professions room's rule). From the row the cursor moves with the tab; from the page it goes to the new page's
     * own start ([firstTarget]: the chosen line, else the tab)
     */
    fun shoulder(right: Boolean) {
        if (open != null) return
        val to = RoomTabRow.step(tab, TAB_ICONS.size, if (right) 1 else -1) ?: return
        val onRow = focus is Fk.Tab
        showTab(to)
        if (RoomTabRow.lands(onRow, to) == null) { focus = null; pendingFocus = { firstTarget() } }
        invalidate()
    }

    // ================================================================ tab 2: the Group Browser (SPEC 2 .. 5)

    private fun drawBrowse(c: Canvas, w: Float, h: Float, tabsX: Float, right: Float) {
        val split = right * 0.62f
        UiKit.pane(c, RectF(0f, 62f, split, h))
        UiKit.pane(c, RectF(split, 62f, right, h), right = true)
        UiKit.paneDivider(c, split, 62f, h)
        tabs(c, w, tabsX)
        val list = RectF(0f, 68f, split - 8f, h - 6f)
        val detail = RectF(split + 26f, 72f, right - 22f, h - 16f)
        head(c, list)
        body(c, list)
        detail(c, detail)
        when {
            open == "category" -> categoryMenu(c, split, right, h)
            open != null -> activityMenu(c, split, right, h)
        }
    }

    /** the head row: Category, Filter by activity, Search Again (the game's order, left to right) */
    private fun head(c: Canvas, list: RectF) {
        val x0 = 14f; val x1 = list.right - 14f
        val cw = (x1 - x0 - 92f - 20f) * 0.43f
        // switched off by the server, or the game says this character cannot use it (MEASURED on the Thor 2026-09-29 at level 5:
        // can = false, "LEVEL_TOO_LOW"; the game then refuses to open its own window at all)
        val off = state?.enabled == false || state?.canUse == false
        val cat = currentCategory()
        val catR = RectF(x0, list.top + 2f, x0 + cw, list.top + 94f)
        UiKit.dropDown(c, catR, cat?.name ?: "Category", open = open == "category", enabled = !off)
        val actR = RectF(x0 + cw + 10f, list.top + 2f, x1 - 102f, list.top + 94f)
        val label = when (val l = GroupFinderModel.filterLabel(catalogue, ticked)) {
            GroupFinderModel.FilterLabel.None -> "Filter by activity"
            is GroupFinderModel.FilterLabel.One -> l.name
            is GroupFinderModel.FilterLabel.Count -> if (l.n == 1) "1 activity selected" else "${l.n} activities selected"
        }
        UiKit.dropDown(c, actR, label, open = open != null && open != "category", enabled = cat != null && !off)
        val canSearch = searchGate() == SearchGate.OK
        pushed(c, RectF(x1 - 92f, list.top + 2f, x1, list.top + 94f), canSearch, Fk.Search) {
            UiKit.searchAgain(c, x1 - 46f, list.top + 48f, 92f, canSearch)
        }
        // touch boxes made 111 high (the floor for a finger)
        add(Fk.Category, RectF(catR.left, list.top - 8f, catR.right, list.top + 103f), dropMark(catR)) { if (!off) toggleMenu("category") }
        add(Fk.Activity, RectF(actR.left, list.top - 8f, actR.right, list.top + 103f), dropMark(actR)) {
            if (cat != null && !off) toggleMenu("activity")
        }
        val sx = x1 - 46f; val sy = list.top + 48f
        add(Fk.Search, RectF(sx - 55.5f, sy - 55.5f, sx + 55.5f, sy + 55.5f), RectF(sx - 31f, sy - 31f, sx + 31f, sy + 31f)) { searchAgain() }
    }

    /** a drop-down's plate inside its picture (the picture carries its shadow): the cursor stands on it */
    private fun dropMark(r: RectF): RectF = RectF(r.left + 18f, r.top + 20f, r.right - 18f, r.bottom - 20f)

    /** an empty page's words, centred in [r], with the game's eye (or [picture]); returns where a button under them may start */
    private fun empty(c: Canvas, r: RectF, first: String, second: String? = null, picture: String = "finder_eye"): Float =
        UiKit.emptyState(c, r, UiKit.tex(picture), first, second) + 28f

    /**
     * the game refuses the group finder to this character, or the realm has it off: UI Art's SPEC 4 (10:12), the game's own
     * FEATURE_NOT_YET_AVAILABLE and under it UI Art's line for LEVEL_TOO_LOW (the client does not say which level), or the
     * reason's code for any other reason. True when it drew the words
     */
    private fun refused(c: Canvas, r: RectF, s: GroupFinderModel.State): Boolean {
        if (s.enabled == false) { empty(c, r, "The group finder is switched off on this realm."); return true }
        if (s.canUse != false) return false
        empty(c, r, "This feature is not yet available.",
            if (s.cannotReason == "LEVEL_TOO_LOW") "The game opens the group finder to higher levels." else s.cannotReason)
        return true
    }

    /** the list pane: the lines, the categories before a search, or the words that stand in their place (SPEC 4) */
    private fun body(c: Canvas, list: RectF) {
        listBox = RectF(list.left, list.top + 104f, list.right, list.bottom)
        val s = state
        when {
            s == null -> empty(c, listBox, "Choose a category to see who is looking.")
            s.lockdown -> empty(c, listBox, "The game hides the list during a fight in an instance.", "It comes back after it.")
            refused(c, listBox, s) -> {}
            s.search.status == SearchStatus.SEARCHING -> UiKit.searching(c, list.centerX(), list.top + 312f, "Searching...")
            s.search.status == SearchStatus.FAILED || s.search.status == SearchStatus.TIMEOUT || s.search.status == SearchStatus.ERROR ->
                empty(c, listBox, "Search Failed. Please wait a moment and try again.", s.search.why)
            s.search.status == SearchStatus.IDLE -> browseCategories(c, list, s)
            lineItems(s).none { it is Item.Line } -> {
                val y = empty(c, listBox, "No groups found.", "If you can't find what you're looking for, consider starting a group.")
                val r = RectF(listBox.centerX() - 170f, y, listBox.centerX() + 170f, y + 100f)
                kitButton(c, r, "Create Listing", null, true, Fk.Start)
                add(Fk.Start, r) { showTab(LISTING) }                       // the room's own tab, no game action
            }
            else -> lines(c, list, s)
        }
    }

    /** before a search: the Category menu's rows as the game's category buttons; a press is that menu's ONE search */
    private fun browseCategories(c: Canvas, list: RectF, s: GroupFinderModel.State) {
        val rows = GroupFinderModel.categoryRows(catalogue, s)
        if (rows.isEmpty()) { empty(c, listBox, "Choose a category to see who is looking."); return }
        UiKit.fitted("Choose a category to see who is looking.", 26f, 22f, list.width() - 48f)
            .draw(c, list.centerX(), list.top + 128f, Theme.text, Paint.Align.CENTER)
        val top = list.top + 156f
        val pitch = minOf(120f, (list.bottom - 27f - top) / rows.size)
        val can = GroupFinderModel.padRowPublished(s)
        for ((i, row) in rows.withIndex()) {
            val r = RectF(24f, top + i * pitch, list.right - 24f, top + i * pitch + pitch - 8f)
            val key = row.category?.let { Fk.Cat(it.id) } ?: Fk.Mine
            pushed(c, r, can && row.slot != null, key) {
                FinderKit.categoryButton(c, r, categoryPicture(row.category?.id ?: 0), if (row.mine) "Your Listing" else row.category?.name ?: "")
            }
            add(key, RectF(r.left, r.top - 4f, r.right, r.bottom + 4f), buttonMark(r)) { chooseCategory(row) }
        }
    }

    /** a category button's cursor: on its picture, inside the cover's border */
    private fun buttonMark(r: RectF): RectF = RectF(r.left + 6f, r.top + 6f, r.right - 6f, r.bottom - 6f)

    /** a line of the browser's list, ready to draw: its words are put together once per answer of the game ([lineItems]), not on a draw */
    private sealed class Item {
        class Head(val solo: Boolean, val count: Int) : Item()
        class Line(val key: Fk, val name: String, val res: Result, val tone: Tone, val card: FinderKit.Card) : Item()
    }

    private var items: List<Item> = emptyList()
    private var itemsState: GroupFinderModel.State? = null
    private var itemsCat: GroupFinderModel.Catalogue? = null
    private var itemsTicked: Set<Int>? = null

    /** the model's rows (the game's order and headings), without the lines whose leader the game hides */
    private fun lineItems(s: GroupFinderModel.State): List<Item> {
        if (itemsState === s && itemsCat === catalogue && itemsTicked == ticked) return items
        val rows = GroupFinderModel.rows(s, ticked).filter { it !is Row.Entry || it.result.leader != null }
        items = rows.mapIndexed { at, row ->
            when (row) {
                is Row.Divider -> {
                    var n = 0
                    for (i in at + 1 until rows.size) { val e = rows[i] as? Row.Entry ?: break; if (!e.result.self) n++ }
                    Item.Head(row.solo, n)
                }
                is Row.Entry -> row.result.leader!!.let { Item.Line(Fk.Line(it), it, row.result, row.tone, cardOf(row.result, s)) }
            }
        }
        itemsState = s; itemsCat = catalogue; itemsTicked = ticked
        return items
    }

    private fun lines(c: Canvas, list: RectF, s: GroupFinderModel.State) {
        val area = listBox
        // how long the list is now: folded, or a shorter answer of the game, it is never left scrolled past its end
        var total = 0f
        var under: Boolean? = null
        for (item in lineItems(s)) when (item) {
            is Item.Head -> { under = item.solo; total += HEAD_H }
            is Item.Line -> if (!hidden(under, item)) total += LINE_H
        }
        // Home rises 34 px over the room's foot (x 550 .. 690, KIT.md 3): the list may scroll that much further, so
        // no line has to stay under it (seen on the emulator: the last line's roles sat under Home)
        listContent = total + HOME_CLEAR
        listScroll = listScroll.coerceIn(0f, maxOf(0f, listContent - area.height()))
        var y = area.top - listScroll
        under = null
        c.save(); c.clipRect(area)
        for (item in lineItems(s)) {
            when (item) {
                is Item.Head -> {
                    under = item.solo
                    val r = RectF(12f, y, list.right - 12f, y + HEAD_H)
                    val solo = item.solo
                    UiKit.listHeading(c, r, if (solo) "Players" else "Groups", open = solo !in folded, count = item.count)
                    // the cursor stands where the cards stand, clear of them and of the scroll bar
                    addClipped(Fk.Heading(solo), r, area, RectF(r.left + 16f, r.top + 7f, r.right - 17f, r.bottom - 7f)) {
                        if (!folded.remove(solo)) folded.add(solo); invalidate()
                    }
                    y += HEAD_H
                }
                is Item.Line -> {
                    if (hidden(under, item)) continue
                    val r = RectF(12f, y, list.right - 12f, y + LINE_H)
                    if (r.bottom >= area.top && r.top <= area.bottom)
                        FinderKit.card(c, r, item.card, Theme.classColourOf(item.res.leaderClass), toneColour(item.tone), chosen == item.name, item.tone == Tone.DIM)
                    addClipped(item.key, r, area) { choose(item.name) }
                    y += LINE_H
                }
            }
        }
        c.restore()
        sideBar(c, list, area, listScroll, total, listContent)
    }

    /** a line under a folded heading ([solo] = which one; my own listing always shows) */
    private fun hidden(solo: Boolean?, line: Item.Line): Boolean = solo != null && solo in folded && !line.res.self

    /** the scroll bar at a list's right edge, only when its lines ([shown] px) are longer than the box; the last ones fade while more follows */
    private fun sideBar(c: Canvas, list: RectF, area: RectF, scroll: Float, shown: Float, content: Float) {
        if (shown <= area.height()) return
        UiKit.scrollBar(c, RectF(list.right - 17f, area.top + 4f, list.right - 5f, area.bottom - 6f), scroll / content, (scroll + area.height()) / content, bright = true)
        if (scroll + area.height() < shown - 4f) UiKit.moreBelow(c, 0f, list.right - 20f, area.bottom + 6f, LIST_GROUND)
    }

    /** the list pane's own dark, which its last lines fade into */
    private val LIST_GROUND = Color.rgb(6, 4, 3)

    private fun roleWord(r: String?): String? = when (r) {
        "TANK" -> "tank"; "HEALER" -> "heal"; "DAMAGER" -> "dps"; else -> null
    }

    private fun toneColour(t: Tone): Int = when (t) {
        Tone.MATCH -> Theme.finderMatch; Tone.SELF -> Theme.finderMine; else -> Theme.finderPlain
    }

    private fun activityWords(s: GroupFinderModel.State, res: Result): String =
        when (val t = GroupFinderModel.activityText(catalogue, s, res)) {
            ActivityText.Self -> "Your Listing"
            is ActivityText.One -> t.name
            is ActivityText.Many -> if (t.matching) "${t.count} matching activities" else "${t.count} activities"
        }

    private fun slotName(x: Slot): String = when (x) { Slot.TANK -> "tank"; Slot.HEALER -> "heal"; Slot.DPS -> "dps"; Slot.EMPTY -> "empty" }
    private fun slotWord(what: String): String = when (what) { "tank" -> "Tank"; "heal" -> "Healer"; else -> "Damage" }
    private fun roleNames(r: GroupFinderModel.Roles?): List<String> =
        if (r == null) emptyList() else listOfNotNull(if (r.tank) "tank" else null, if (r.healer) "heal" else null, if (r.dps) "dps" else null)

    /** one listing's card: a player looking alone, or a group (SPEC 4's table); a free place shows the role it wants when the game's counts add up */
    private fun cardOf(res: Result, s: GroupFinderModel.State): FinderKit.Card {
        val display = GroupFinderModel.display(catalogue, res)
        var places: List<String> = emptyList()
        var counts: IntArray? = null
        var word: String? = null
        if (res.solo) { if (display == Display.SOLO_ROLES) places = roleNames(res.soloRoles) }
        else when (display) {
            Display.ROLE_ENUMERATE -> {
                val need = GroupFinderModel.neededPlaces(catalogue, res)
                places = GroupFinderModel.roleIcons(catalogue, res).mapIndexed { i, x ->
                    if (x == Slot.EMPTY && i < need.size) "need_" + slotName(need[i]) else slotName(x)
                }
            }
            Display.CLASS_ENUMERATE -> {
                val (_, maxPlayers) = GroupFinderModel.bestDisplay(catalogue, res)
                val classes = res.memberList.mapNotNull { m -> m.classFile?.let { "class_" + it.lowercase() } }.take(maxPlayers)
                places = List(maxOf(0, maxPlayers - classes.size)) { "empty" } + classes
            }
            Display.ROLE_COUNT -> res.have?.let { counts = intArrayOf(it.tank, it.healer, it.dps) }
            Display.PLAYER_COUNT -> word = GroupFinderModel.playerCount(res)?.toString()
            Display.DESCRIPTION -> word = "Has a description"
            else -> {}
        }
        // what it looks for: its first activity (mine first, as the game's), and how many more
        val acts = GroupFinderModel.matchingMine(s, res).ifEmpty { res.activities }
        val first = if (res.self) "Your Listing" else acts.firstOrNull()?.let { GroupFinderModel.activity(catalogue, it)?.name } ?: ""
        return FinderKit.Card(res.leader ?: "", res.leaderClass ?: "", res.leaderLevel ?: 0, first,
            if (!res.self && acts.size > 1) "+${acts.size - 1}" else "", places, counts, word, crown = !res.solo, friendly = res.newPlayerFriendly)
    }

    private fun nothing(c: Canvas, d: RectF) {
        empty(c, d, "Nothing chosen", if (tab == WHO) "Choose a player from the list." else "Choose a group or a player to see the roles and the members.")
    }

    // ---------------------------------------------------------------- the chosen entry (SPEC 5)

    private fun detail(c: Canvas, d: RectF) {
        val s = state
        val res = chosenResult()
        if (s == null || res == null || s.lockdown) { nothing(c, d); return }
        val hasTwo = !res.self && GroupFinderModel.actions(s, res).any { it is Action.Invite }
        val b = RectF(d.left, d.top, d.right, d.bottom - (if (hasTwo) 248f else 125f))
        val e = entryOf(res, s, b.width())
        c.save(); c.clipRect(b.left - 20f, b.top - 4f, b.right + 20f, b.bottom)
        if (res.solo) soloDetail(c, b, res, e) else groupDetail(c, b, res, e)
        c.restore()
        buttons(c, d, res, s)
    }

    /** one activity in words: its name, and the levels it is for */
    private class Act(val name: String, val levels: String?)

    /** the chosen entry's words, put together once per answer of the game */
    private class Entry(
        val res: Result, val state: GroupFinderModel.State, val catalogue: GroupFinderModel.Catalogue?, val width: Float, val lang: String, val face: Typeface,
        val title: String, val under: String, val picture: String, val members: String, val seats: List<Seat>, val roles: List<String>,
        val acts: List<Act>, val packed: Array<List<String>>,       // the names on at most 1, 2, 3 or 4 lines
    )
    /** a member, or a free place ([classFile] null) with the role it [wants] */
    private class Seat(val classFile: String?, val name: String, val second: String, val role: String?, val leader: Boolean, val wants: Boolean)

    private var entry: Entry? = null

    private fun entryOf(res: Result, s: GroupFinderModel.State, width: Float): Entry {
        val lang = Tr.lang(); val face = UiKit.body
        entry?.let { if (it.res === res && it.state === s && it.catalogue === catalogue && it.width == width && it.lang == lang && it.face === face) return it }
        val acts = res.activities.mapNotNull { GroupFinderModel.activity(catalogue, it) }
        val one = acts.singleOrNull()
        val cat = acts.firstOrNull()?.let { GroupFinderModel.categoryOf(catalogue, it.id) }
        val under = if (res.solo) listOfNotNull(res.leaderLevel?.let { "Level $it" }, res.leaderClassName).joinToString(" ")
            else if (res.delisted) "This group has been delisted."
            else listOfNotNull(cat?.name?.let { Tr.t(it) }, one?.let { levels(it) }?.let { Tr.t("Level $it") }).joinToString("  \u00B7  ")
        val (_, maxPlayers) = GroupFinderModel.bestDisplay(catalogue, res)
        val words = acts.map { Act(it.name, levels(it)) }
        val p = UiKit.bodyPaint(24f)
        return Entry(res, s, catalogue, width, lang, face,
            title = one?.let { it.fullName ?: it.name } ?: activityWords(s, res), under = under, picture = categoryPicture(cat?.id ?: 0),
            members = (res.members ?: 0).let { if (maxPlayers > 0) "$it / $maxPlayers" else "$it" },
            seats = if (res.solo) emptyList() else seatsOf(res, maxPlayers), roles = roleNames(res.soloRoles), acts = words,
            packed = if (res.solo || acts.size < 2) emptyArray() else Array(4) { packed(acts.map { a -> Tr.t(a.name) }, p, width - 16f, it + 1) }
        ).also { entry = it }
    }

    /** the group's places: its members, the leader first, then a party's free places, tank, healer, damage, when the game's counts say which */
    private fun seatsOf(res: Result, maxPlayers: Int): List<Seat> {
        val members = res.memberList.sortedByDescending { it.leader }
        if (members.isEmpty()) return emptyList()
        val lvl = if (members.size <= 5) "Level" else "Lvl"
        val out = ArrayList<Seat>()
        for (m in members) out += Seat(m.classFile ?: "", m.name ?: "", listOfNotNull(m.level?.let { "$lvl $it" }, m.className).joinToString(" "),
            roleWord(m.role), m.leader, false)
        if (maxPlayers !in 1..5) return out
        val need = GroupFinderModel.neededPlaces(catalogue, res)
        for (i in 0 until maxPlayers - maxOf(members.size, res.members ?: 0)) {
            val want = need.getOrNull(need.size - 1 - i)?.let { slotName(it) }
            out += if (want != null) Seat(null, slotWord(want), "Still needed", want, false, true) else Seat(null, "Free place", "", null, false, false)
        }
        return out
    }

    /** a group: its category's banner with what it runs, its members and free places, then what else it says */
    private fun groupDetail(c: Canvas, b: RectF, res: Result, e: Entry) {
        FinderKit.banner(c, RectF(b.left, b.top, b.right, b.top + 86f), e.picture, e.title, e.under,
            if (res.delisted) Theme.unusable else Theme.text, off = res.delisted)
        UiKit.sectionTitle(c, RectF(b.left + 8f, b.top + 94f, b.right - 8f, b.top + 136f), "Members", e.members)
        var y = b.top + 146f
        if (e.seats.isNotEmpty()) {
            val pitch = if (e.seats.size <= 5) 62f else if (e.seats.size <= 8) 40f else if (e.seats.size == 9) 35f else 32f
            for ((i, m) in e.seats.withIndex()) {
                FinderKit.seat(c, RectF(b.left, y, b.right, y + pitch), m.classFile, m.name,
                    if (m.classFile == null) Theme.textDim else Theme.classColourOf(m.classFile), m.second, if (m.wants) Theme.ok else Theme.textDim,
                    m.role, m.leader, band = i % 2 == 1)
                y += pitch
            }
        } else res.have?.let { have ->
            // a larger group: the game sends no names, only how many of each role
            for (i in 0..2) {
                val x = b.left + 14f + i * b.width() / 3f
                UiKit.role(FinderKit.ROLES[i])?.let { c.drawBitmap(it, null, RectF(x, y + 12f, x + 64f, y + 76f), bmp) }
                val n = when (i) { 0 -> have.tank; 1 -> have.healer; else -> have.dps }
                FinderKit.number(c, n, x + 74f, y + 44f, 34f, Theme.text)
            }
            y += 88f
        }
        UiKit.paneRule(c, b.left, y + 2f, b.right)
        y += 36f
        // the last two keep their room before the names take theirs
        val room = b.bottom - y - (if (res.newPlayerFriendly) 42f else 0f) - (if (res.hasDescription) 58f else 0f)
        val fit = (room / 32f).toInt().coerceAtMost(4)
        if (e.packed.isNotEmpty() && fit > 0) {                     // no line free: the banner says how many they are
            for (l in e.packed[fit - 1]) { UiKit.fitted(l, 24f, 24f, b.width()).draw(c, b.left + 8f, y, Theme.text); y += 32f }
            y += 6f
        }
        if (res.newPlayerFriendly) { FinderKit.welcome(c, b.left, b.right, y); y += 42f }
        if (res.hasDescription) {
            UiKit.fitted("Has a description", 24f, 20f, b.width() - 16f).draw(c, b.left + 8f, y, Theme.text)
            UiKit.fitted("The game shows it on the top screen", 22f, 18f, b.width() - 16f).draw(c, b.left + 8f, y + 29f, Theme.textDim)
        }
    }

    /** [names] one after another on at most [maxLines] lines of [w] px; the last line says how many did not fit */
    private fun packed(names: List<String>, p: Paint, w: Float, maxLines: Int): List<String> {
        val out = ArrayList<String>()
        var cur = ""
        for ((i, n) in names.withIndex()) {
            val next = if (cur.isEmpty()) n else "$cur, $n"
            val left = names.size - 1 - i
            val last = out.size == maxLines - 1
            val tail = if (last && left > 0) p.measureText("  +$left") else 0f
            if (p.measureText(next) + tail <= w) { cur = next; continue }
            if (last) {
                out += if (cur.isEmpty()) UiKit.fitEnd(n, p, w - tail) + (if (left > 0) "  +$left" else "") else "$cur  +${left + 1}"
                return out
            }
            if (cur.isNotEmpty()) out += "$cur,"
            cur = UiKit.fitEnd(n, p, w - 40f)
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /** a player looking alone: who, the roles in words, what for with its levels, newcomers welcome */
    private fun soloDetail(c: Canvas, b: RectF, res: Result, e: Entry) {
        UiKit.detailHead(c, b.left, b.top + 4f, b.right, UiKit.classIcon(res.leaderClass ?: ""), res.leader ?: "", Theme.classColourOf(res.leaderClass), second = e.under)
        var y = b.top + 4f + UiKit.DETAIL_HEAD
        if (e.roles.isNotEmpty()) {
            // icon and word side by side; all three share the pane's width
            val room = (b.width() - 6f - 20f * (e.roles.size - 1)) / e.roles.size - 54f
            var x = b.left + 6f
            for (r in e.roles) {
                UiKit.role(r)?.let { c.drawBitmap(it, null, RectF(x, y - 1f, x + 46f, y + 45f), bmp) }
                val t = UiKit.fitted(slotWord(r), 25f, 19f, room)
                t.draw(c, x + 54f, y + 22f, Theme.text)
                x += 74f + t.width
            }
            y += 64f
        }
        UiKit.sectionTitle(c, RectF(b.left + 8f, y, b.right - 8f, y + 42f), "Looking for"); y += 48f
        val fit = ((b.bottom - y - (if (res.newPlayerFriendly) 62f else 0f)) / 36f).toInt().coerceAtLeast(1)
        y = actLines(c, b.left, b.right, y, e.acts, fit)
        if (res.newPlayerFriendly) { UiKit.paneRule(c, b.left, y + 6f, b.right); FinderKit.welcome(c, b.left, b.right, y + 42f) }
    }

    /** activities one under another, 36 px each, with their levels; at most [fit] lines, the last one then says how many more. Returns the y under them */
    private fun actLines(c: Canvas, left: Float, right: Float, top: Float, acts: List<Act>, fit: Int): Float {
        var y = top
        val shown = if (acts.size > fit) fit - 1 else acts.size
        for (i in 0 until shown) {
            val r = RectF(left, y, right, y + 36f)
            if (i % 2 == 1) UiKit.tex("section_band")?.let { c.drawBitmap(it, null, r, bmp) }
            var end = r.right - 8f
            acts[i].levels?.let { val l = UiKit.fitted(it, 22f, 22f, 200f); l.draw(c, end, r.centerY(), Theme.textDim, Paint.Align.RIGHT); end -= l.width + 12f }
            UiKit.fitted(acts[i].name, 24f, 20f, end - r.left - 8f).draw(c, r.left + 8f, r.centerY(), Theme.text)
            y += 36f
        }
        if (shown < acts.size) { UiKit.fitted("+${acts.size - shown} more", 22f, 22f, 300f).draw(c, left + 8f, y + 18f, Theme.textDim); y += 36f }
        return y
    }

    /** the levels an activity is for, "22 - 30" (the game's own brackets left out) */
    private fun levels(a: Activity): String? = GroupFinderModel.levelText(a)?.trim('(', ')')

    /** the levels of a whole group of activities, "28 - 44" */
    private fun levelsOf(all: List<Activity>): String? {
        val lo = all.mapNotNull { it.suggestedMin?.takeIf { n -> n > 0 } }.minOrNull() ?: return null
        val hi = all.mapNotNull { it.suggestedMax?.takeIf { n -> n > 0 } }.maxOrNull() ?: return "$lo"
        return if (hi == lo) "$lo" else "$lo - $hi"
    }

    /** "Only what can be done": a group, Send Message; a player alone I may invite, Group Invite with Send Message over it */
    private fun buttons(c: Canvas, d: RectF, res: Result, s: GroupFinderModel.State) {
        if (res.self) return                                        // my own listing: nothing to do from here
        val name = res.leader ?: return
        val acts = GroupFinderModel.actions(s, res)                 // the layout, before the chat rule
        val invite = acts.firstOrNull { it is Action.Invite } as Action.Invite?
        val whisper = acts.any { it is Action.Whisper }
        val spellable = canWhisper(name)
        val foot = RectF(d.left, d.bottom - 111f, d.right, d.bottom)
        val over = RectF(d.left, d.bottom - 236f, d.right, d.bottom - 125f)
        if (invite != null) {
            kitButton(c, foot, "Group Invite", "rev_x", true, Fk.Button(0))
            add(Fk.Button(0), foot) { tap(invite.slot) }
            kitButton(c, over, "Send Message", "rev_y", spellable, Fk.Button(1))
            add(Fk.Button(1), over) { if (spellable) onWhisper(name) }
        } else if (whisper) {
            kitButton(c, foot, "Send Message", "rev_x", spellable, Fk.Button(0))
            add(Fk.Button(0), foot) { if (spellable) onWhisper(name) }
        }
    }

    // ---------------------------------------------------------------- menus over the right-hand pane (SPEC 3, WHO_SPEC 4)

    private fun menuBox(c: Canvas, split: Float, right: Float, h: Float, title: String, height: Float): RectF {
        c.drawRect(split + 2f, 62f, right, h, ground)                  // the pane covered with its own dark ground
        val box = RectF(split + 8f, 70f, right - 6f, minOf(70f + height, h - 8f))
        UiKit.menu(c, box, solid = true)
        text(c, title, box.left + 36f, box.top + 52f, UiKit.bodyPaint(30f, Theme.gold))
        UiKit.divider(c, box.left + 20f, box.top + 91f, box.right - 20f, box.top + 91f)
        return box
    }

    /** an open menu: a touch outside it, or B, goes one step back (a sub-menu to its parent, else closed, without a search) */
    private fun menuCatcher() {
        nav.clear(); hits.clear()
        // the whole view, the tab row above the page too (the page is drawn RoomTabRow.DY lower)
        hits.add(Nav(Fk.No, RectF(0f, -RoomTabRow.DY, width.toFloat(), height.toFloat())) { menuBack(); invalidate() })
    }

    private fun categoryMenu(c: Canvas, split: Float, right: Float, h: Float) {
        menuCatcher()
        val rows = GroupFinderModel.categoryRows(catalogue, state)
        // six rows with "Your Listing" on top: a little closer, so the last one stands clear of the hints
        val rowH = minOf(106f, (h - 78f - 180f) / maxOf(rows.size, 1))
        val box = menuBox(c, split, right, h, "Category", 100f + maxOf(rows.size, 1) * rowH + 80f)
        var y = box.top + 100f
        for ((i, row) in rows.withIndex()) {
            val r = RectF(box.left + 10f, y, box.right - 10f, y + rowH)
            val label = if (row.mine) "Your Listing" else row.category?.name ?: ""
            val on = if (row.mine) mineChosen else (!mineChosen && category == row.category?.id)
            UiKit.menuChoice(c, r, label, selected = focus == Fk.MenuRow(i), on = on, radio = true)
            add(Fk.MenuRow(i), r) { chooseCategory(row) }
            y += rowH
        }
        UiKit.hints(c, box.right - 28f, box.bottom - 56f, "rev_a" to "Search", "rev_b" to "Back")
    }

    /** a scrolled menu's area: the controller's row brought into view after its press, else left where the finger scrolled it */
    private fun menuArea(box: RectF, n: Int, rowH: Float): RectF {
        val area = RectF(box.left, box.top + 100f, box.right, box.bottom - 80f)
        menuContent = n * rowH
        menuView = area.height()
        if (menuFollow) (focus as? Fk.MenuRow)?.let { f ->
            val y0 = f.i * rowH - menuScroll
            if (y0 < 0f) menuScroll = f.i * rowH
            else if (y0 + rowH > menuView) menuScroll = (f.i + 1) * rowH - menuView
        }
        menuFollow = false
        menuScroll = menuScroll.coerceIn(0f, maxOf(0f, menuContent - menuView))
        return area
    }

    /** Filter by activity: ticking greys the lines that do not match, it searches nothing; a group's arrow opens its own list */
    private fun activityMenu(c: Canvas, split: Float, right: Float, h: Float) {
        menuCatcher()
        val all = GroupFinderModel.filterRows(currentCategory())
        val gid = open?.removePrefix("group:")?.toIntOrNull()
        val sub = if (gid != null) all.filterIsInstance<FilterRow.Group>().firstOrNull { it.group.id == gid } else null
        val shown: List<FilterRow> = sub?.activities?.map { FilterRow.One(it) } ?: all
        val box = menuBox(c, split, right, h, sub?.group?.name ?: "Filter by activity", h - 70f - 8f)
        val area = menuArea(box, shown.size, 96f)
        c.save(); c.clipRect(area)
        for ((i, row) in shown.withIndex()) {
            val r = RectF(box.left + 10f, area.top + i * 96f - menuScroll, box.right - 10f, area.top + (i + 1) * 96f - menuScroll)
            val sel = focus == Fk.MenuRow(i)
            when (row) {
                is FilterRow.One -> {
                    UiKit.menuChoice(c, r, row.activity.name, selected = sel, on = row.activity.id in ticked)
                    addClipped(Fk.MenuRow(i), r, area) { toggleActivity(row.activity.id) }
                }
                is FilterRow.Group -> {
                    UiKit.menuChoice(c, r, row.group.name, selected = sel, on = GroupFinderModel.groupTicked(row, ticked), more = true)
                    addClipped(Fk.MenuRow(i), r, area) { ticked = GroupFinderModel.toggleGroup(row, ticked); invalidate() }
                    val arrow = RectF(r.right - 111f, r.top, r.right, r.bottom)
                    groupArrows[i] = arrow
                    val vis = RectF(arrow.left, maxOf(arrow.top, area.top), arrow.right, minOf(arrow.bottom, area.bottom))
                    if (vis.bottom > vis.top) hits += Nav(Fk.MenuRow(i), vis) { openGroup(row) }
                }
            }
        }
        c.restore()
        UiKit.hints(c, box.right - 28f, box.bottom - 56f, "rev_a" to "Tick", "rev_b" to "Back")
    }

    private fun toggleActivity(id: Int) {
        ticked = if (id in ticked) ticked - id else ticked + id
        invalidate()
    }

    private fun openGroup(g: FilterRow.Group) {
        open = "group:${g.group.id}"; menuScroll = 0f
        focus = Fk.MenuRow(0)
        invalidate()
    }

    // ================================================================ tab 1: Create Listing (LISTING_SPEC)

    private fun listingView(s: GroupFinderModel.State): ListingView {
        val v = GroupFinderModel.listingView(s)
        return if (v == ListingView.ACTIVITIES && backToCats && !s.listing.on) ListingView.CATEGORIES else v
    }

    private fun drawListing(c: Canvas, w: Float, h: Float, tabsX: Float, right: Float) {
        UiKit.pane(c, RectF(0f, 62f, right, h))                          // ONE pane, no split: the game's column
        tabs(c, w, tabsX)
        val s = state
        val pane = RectF(0f, 68f, right, h)
        if (s == null) { empty(c, pane, "Waiting for the game"); return }   // no full stop: every room's waiting line reads the same
        if (refused(c, pane, s)) return
        val v = listingView(s)
        if (v == ListingView.LOCKED) { locked(c, pane, s); return }
        roles(c, right, s)
        // the tabs on top took RoomTabRow.DY of the page: the column fits above the foot's buttons ([listFoot]: Back / Post's top)
        listFoot = h - 118f
        if (v == ListingView.CATEGORIES) listingCategories(c, right, s) else activities(c, right, s)
        foot(c, right, h, s, v)
    }

    /**
     * the roles band (the game's RolesSection), 62 .. 184: a chip for Tank / Healer / Damage, New Players Welcome at the right. Solo, the
     * roles are the player's own (`rt` / `rh` / `rd`, the game's SetRoles: one tap each); in a group the game swaps them for a drop-down
     * the addon does not drive, so they show greyed. New Players Welcome is the draft's (`ln`), sent with Post
     */
    private fun roles(c: Canvas, right: Float, s: GroupFinderModel.State) {
        c.drawRect(0f, 62f, right, ROLES_END, ground)
        c.drawRect(0f, ROLES_END - 2f, right, ROLES_END, rule)
        val published = GroupFinderModel.listRowPublished(s)
        for (i in 0..2) {
            val what = FinderKit.ROLES[i]
            val col = s.draft?.keys?.get(when (i) { 0 -> "rt"; 1 -> "rh"; else -> "rd" })
            val on = when (i) { 0 -> s.roles?.tank; 1 -> s.roles?.healer; else -> s.roles?.dps } == true
            val enabled = !s.inGroup && col != null && published
            val r = RectF(20f + i * 260f, 70f, 270f + i * 260f, 175f)
            pushed(c, r, enabled, Fk.Role(i)) { FinderKit.chip(c, r, UiKit.role(what), slotWord(what), on, enabled) }
            add(Fk.Role(i), RectF(r.left - 4f, 66f, r.right + 4f, 179f), r) { if (enabled) ltap(col) }
        }
        val r = RectF(right - 440f, 70f, right - 20f, 175f)
        pushed(c, r, published, Fk.Role(3)) {
            FinderKit.chip(c, r, UiKit.tex("finder_newcomer"), "New Players Welcome", s.draft?.newPlayers == true, boxed = true)
        }
        add(Fk.Role(3), RectF(r.left - 4f, 66f, r.right + 4f, 179f), r) { if (published) ltap(s.draft?.keys?.get("ln")) }
    }

    private fun categoryPicture(id: Int): String = when (id) {
        2 -> "finder_cat_dungeons"; 114 -> "finder_cat_raids"; 116 -> "finder_cat_questing"; 118 -> "finder_cat_pvp"
        else -> "finder_cat_custom"
    }

    /** the category view: the game's buttons in one column; the two that need a typed description greyed, with the reason */
    private fun listingCategories(c: Canvas, right: Float, s: GroupFinderModel.State) {
        val bw = 620f
        val x = (right - bw) / 2f
        val cats = GroupFinderModel.listingCategories(catalogue, s)
        // 104 apart, closer when they would reach the foot (the page is RoomTabRow.DY shorter with the tabs on top)
        val top = ROLES_END + 14f
        val pitch = if (cats.isEmpty()) 104f else minOf(104f, (listFoot - 12f - top) / cats.size)
        for ((i, lc) in cats.withIndex()) {
            val r = RectF(x, top + i * pitch, x + bw, top + i * pitch + pitch - 8f)
            val id = lc.category.id
            val off = lc.needsDescription
            pushed(c, r, !off && lc.slot != null, Fk.Cat(id)) {
                FinderKit.categoryButton(c, r, categoryPicture(id), lc.category.name, off = off,
                    reason = if (off) "Needs a description: list it in the game" else null)
            }
            add(Fk.Cat(id), RectF(r.left, r.top - 4f, r.right, r.bottom + 4f), buttonMark(r)) {
                if (!off && lc.slot != null && ltap(lc.slot)) {
                    // the game's category button: a fresh draft in that category (the addon's `c<cat>`); the list opens folded as the game's
                    backToCats = false; actScroll = 0f
                    foldedGroups = GroupFinderModel.foldedAtStart(lc.category, catalogue?.level); foldedFor = id
                    // on the first activity once the game's answer draws them; no answer in 2 s: the usual start, so it never stays hidden
                    val t0 = System.currentTimeMillis()
                    focus = null; pendingFocus = { nav.firstOrNull { it.key is Fk.Act }?.key ?: if (System.currentTimeMillis() - t0 > 2000) firstTarget() else null }
                    postDelayed({ invalidate() }, 2100)
                }
            }
        }
    }

    /** a line of the listing's activity list where it stands ([x], [y] in the list, before its scroll); made once per category and fold ([place]) */
    private class Placed(val key: Fk, val x: Float, val y: Float, val w: Float, val group: ListingRow.Group?, val act: Activity?, val levels: String?, val suit: Boolean)

    private var placed: List<Placed> = emptyList()
    private var placedCatalogue: GroupFinderModel.Catalogue? = null
    private var placedCat: Int? = null
    private var placedFolds: Set<Int>? = null
    private var placedWidth = 0f

    /** the category's activities in two columns [width] px wide, each heading on a line of its own, a group's activities a little further in */
    private fun place(cat: GroupFinderModel.Category?, width: Float): List<Placed> {
        if (placedCatalogue === catalogue && placedCat == cat?.id && placedFolds == foldedGroups && placedWidth == width) return placed
        val level = catalogue?.level
        val half = (width - 16f) / 2f
        val out = ArrayList<Placed>()
        var y = 0f
        var second = false                                       // the next activity stands in the right column
        for (row in GroupFinderModel.listingRows(cat, foldedGroups)) when (row) {
            is ListingRow.Group -> {
                if (second) { second = false; y += ACT_H }
                out += Placed(Fk.Act("g${row.group.id}"), 0f, y, width, row, null, levelsOf(row.activities), true)
                y += ACT_H
            }
            is ListingRow.One -> {
                val a = row.activity
                val into = if (row.inGroup) 24f else 0f
                val w = half - into / 2f
                val suit = level == null || (level >= (a.suggestedMin ?: 0) && level <= (a.suggestedMax?.takeIf { it > 0 } ?: Int.MAX_VALUE))
                out += Placed(Fk.Act("a${a.id}"), if (second) width - w else into, y, w, null, a, levels(a), suit)
                if (second) y += ACT_H
                second = !second
            }
        }
        actContent = if (second) y + ACT_H else y
        placedCatalogue = catalogue; placedCat = cat?.id; placedFolds = foldedGroups; placedWidth = width
        placed = out
        return out
    }

    // issue 672: a tick with no column of its own is the PICK's two taps (GroupFinderModel.tickTaps)
    private fun tickActivity(id: Int) { state?.draft?.let { d -> d.ticks.lastOrNull { it.id == id }?.let { ltaps(GroupFinderModel.tickTaps(it.slot, it.ix, d.keys)) } } }
    private fun tickGroup(id: Int) { state?.draft?.let { d -> d.groupTicks.lastOrNull { it.group == id }?.let { ltaps(GroupFinderModel.tickTaps(it.slot, it.ix, d.keys)) } } }

    /** folds or opens a group of the listing's activities: the app's alone, as the game's own minus / plus */
    private fun foldGroup(id: Int) {
        foldedGroups = if (id in foldedGroups) foldedGroups - id else foldedGroups + id
        invalidate()
    }

    /** the category's name over its activities, in the title type, set smaller to its [room]; measured once */
    private class Title(val raw: String, val said: String, val room: Float, val face: Typeface, val colour: Int, val p: Paint) { val width = p.measureText(said) }
    private var title: Title? = null
    private fun titleOf(raw: String, room: Float): Title {
        val said = Tr.t(raw); val face = UiKit.title; val colour = Theme.gold
        title?.let { if (it.raw == raw && it.said == said && it.room == room && it.face === face && it.colour == colour) return it }
        val p = UiKit.titlePaint(36f)
        while (p.textSize > 26f && p.measureText(said) > room) p.textSize -= 1f
        return Title(raw, said, room, face, colour, p).also { title = it }
    }

    /** the activity view: the category's name (and that I am listed), how many are ticked, the list in two columns, a word on the description */
    private fun activities(c: Canvas, right: Float, s: GroupFinderModel.State) {
        val d = s.draft ?: return
        val cat = GroupFinderModel.category(catalogue, d.category)
        val n = d.activities.size
        val picked = if (n == 0) null else UiKit.fitted(if (n == 1) "1 activity selected" else "$n activities selected", 23f, 20f, 400f)
        var end = right - 34f
        picked?.let { it.draw(c, end, 218f, Theme.textDim, Paint.Align.RIGHT); end -= it.width + 26f }
        // read, never written: the game's own switch
        if (catalogue?.noLevelFilter == true) UiKit.fitted("Show All Level Ranges", 23f, 20f, 400f).let { it.draw(c, end, 218f, Theme.textDim, Paint.Align.RIGHT); end -= it.width + 26f }
        val title = titleOf(cat?.name ?: "", end - 28f - (if (s.listing.on) 260f else 0f))
        c.drawText(title.said, 28f, 217f - (title.p.ascent() + title.p.descent()) / 2f, title.p)
        if (s.listing.on) {
            val x = 28f + title.width + 26f
            UiKit.tex("finder_eye")?.let { c.drawBitmap(it, null, RectF(x, 194f, x + 46f, 240f), bmp) }
            UiKit.fitted("Your Listing", 27f, 20f, maxOf(80f, end - x - 58f)).draw(c, x + 58f, 218f, Theme.finderMine)
        }
        c.drawRect(20f, 246f, right - 20f, 248f, rule)
        // whole lines only (LISTING_SPEC 4b): the rest drags into view
        val stripTop = listFoot - 66f
        val area = RectF(20f, 254f, right - 32f, 254f + ((stripTop - 4f - 254f) / ACT_H).toInt().coerceAtLeast(1) * ACT_H)
        actBox = area
        if (cat != null && foldedFor != cat.id) { foldedGroups = GroupFinderModel.foldedAtStart(cat, catalogue?.level); foldedFor = cat.id }
        val rows = place(cat, area.width())
        actScroll = actScroll.coerceIn(0f, maxOf(0f, actContent - area.height()))
        c.save(); c.clipRect(0f, area.top - 2f, right, area.bottom + 2f)
        for (p in rows) {
            val x = area.left + p.x; val y = area.top + p.y - actScroll
            val r = RectF(x, y, x + p.w, y + ACT_H)
            val visible = r.bottom >= area.top && r.top <= area.bottom
            val g = p.group; val a = p.act
            if (g != null) {
                val gid = g.group.id
                if (visible) UiKit.finderActivityGroup(c, r, g.group.name, g.activities.size, g.activities.any { it.id in d.activities }, g.open, g.foldable, p.levels)
                addClipped(p.key, r, area, RectF(r.left + (if (g.foldable) 8f else 16f), r.top + 8f, r.right - 15f, r.bottom - 8f)) { tickGroup(gid) }
                if (g.foldable) {
                    // the fold arrow (the game's minus / plus); the finger's box over it wins over the tick
                    val vis = RectF(r.left, maxOf(r.top, area.top), r.left + 56f, minOf(r.bottom, area.bottom))
                    if (vis.bottom > vis.top) hits += Nav(p.key, vis) { foldGroup(gid) }
                }
            } else if (a != null) {
                if (visible) FinderKit.activity(c, r, a.name, p.levels, p.suit, a.id in d.activities, a.saved)
                addClipped(p.key, r, area, RectF(r.left + 16f, r.top + 8f, r.right - 15f, r.bottom - 8f)) { tickActivity(a.id) }
            }
        }
        c.restore()
        if (actContent > area.height() + 1f)
            UiKit.scrollBar(c, RectF(right - 22f, area.top, right - 10f, area.bottom), actScroll / actContent, (actScroll + area.height()) / actContent, bright = true)
        // the game protects the description: the room never shows or writes the text, it only says whether the game's window holds some
        val typed = d.descriptionTyped == true
        UiKit.fitted(if (typed) "The description is written in the game" else "You can add a description in the game's own window", 24f, 20f, right - 60f)
            .draw(c, right / 2f, stripTop + 27f, if (typed) Theme.gold else Theme.textDim, Paint.Align.CENTER)
    }

    /** the game's words for a grey Post (LISTING_SPEC 6); null when Post works */
    private fun postWhy(gate: PostGate, s: GroupFinderModel.State): String? = when (gate) {
        PostGate.OK -> null
        PostGate.NO_CATEGORY -> "Make a selection."
        PostGate.NEEDS_DESCRIPTION -> "Needs a description: list it in the game"
        PostGate.TOO_MANY -> "You've selected too many activities."
        PostGate.GROUP_TOO_BIG -> "Your group already has the maximum number of members (${GroupFinderModel.groupTooBig(catalogue, s) ?: 0}) for this activity."
        PostGate.NO_ACTIVITY -> "Tick an activity"
        PostGate.NOTHING_CHANGED -> "Nothing changed"
        PostGate.WAITING -> "Waiting for the game"
        PostGate.COMBAT -> "Not in combat"
        PostGate.NO_COLUMN -> "Not ready yet"
        PostGate.LOCKED -> null
    }

    /**
     * Back (the game's Delist while listed) bottom left, Post bottom right in the game's word. Back steps back to the categories only
     * in the activity view (the game's UpdateBackButtonEnableState); listed, it ends the listing: ONE game action (the `gf` row's
     * delist), the game's own button (user: "Yes, as the game")
     */
    private fun foot(c: Canvas, right: Float, h: Float, s: GroupFinderModel.State, v: ListingView) {
        val fy = h - 118f
        val listed = GroupFinderModel.backUnlists(s)
        val backOk = if (listed) s.listing.leader && s.delistSlot != null && GroupFinderModel.padRowPublished(s) && !s.combat
                     else v == ListingView.ACTIVITIES
        val backR = RectF(18f, fy, 268f, fy + 100f)
        kitButton(c, backR, if (listed) "Delist" else "Back", "rev_y", backOk, Fk.Button(1))
        add(Fk.Button(1), backR) {
            if (!backOk) return@add
            if (listed) tap(s.delistSlot)
            else { backToCats = true; focus = null; pendingFocus = { nav.firstOrNull { it.key is Fk.Cat }?.key }; invalidate() }
        }
        val raw = GroupFinderModel.postGate(catalogue, s)
        val gate = if (v == ListingView.CATEGORIES && raw !in setOf(PostGate.NO_COLUMN, PostGate.WAITING, PostGate.COMBAT)) PostGate.NO_CATEGORY else raw
        val word = when (GroupFinderModel.postWord(s)) {
            GroupFinderModel.PostWord.UPDATE -> "Update"            // LFG_POST_GROUP_UPDATE
            GroupFinderModel.PostWord.PARTY -> "List Group"         // LFG_POST_GROUP_PARTY
            GroupFinderModel.PostWord.SOLO -> "List Self"           // LFG_POST_GROUP_SOLO
        }
        val post = RectF(right - 308f, fy, right - 18f, fy + 100f)
        kitButton(c, post, word, "rev_x", gate == PostGate.OK, Fk.Button(0))
        add(Fk.Button(0), post) { if (gate == PostGate.OK) ltap(s.draft?.keys?.get("lp")) }
        // why Post is grey (or the game's last refusal, when it works again), at most two lines 500 px wide, beside it
        val why = postWhy(gate, s) ?: s.draft?.why
        if (why != null) UiKit.reason(c, why, post.left - 20f, post.centerY(), 500f, align = Paint.Align.RIGHT)
    }

    /** not the leader (the game's LockedView): its sentence and, while the group is listed, what it is listed for (at most 13) */
    private fun locked(c: Canvas, pane: RectF, s: GroupFinderModel.State) {
        if (!s.listing.on) { empty(c, pane, "Only the group leader can create a listing for your group."); return }
        val right = pane.right
        UiKit.tex("finder_eye")?.let { c.drawBitmap(it, null, RectF(60f, 104f, 130f, 174f), bmp) }
        UiKit.fitted("Only the group leader can modify your group's listing.", 27f, 22f, right - 212f, two = true).draw(c, 152f, 139f, Theme.gold)
        UiKit.sectionTitle(c, RectF(68f, 190f, right - 68f, 240f), "Your group is currently listed for:")
        actLines(c, 60f, right - 60f, 250f, s.listing.activities.mapNotNull { id -> GroupFinderModel.activity(catalogue, id)?.let { Act(it.name, levels(it)) } }, 13)
    }

    // ================================================================ tab 3: the Who List (WHO_SPEC)

    private fun drawWho(c: Canvas, w: Float, h: Float, tabsX: Float, right: Float) {
        val split = right * 0.62f
        UiKit.pane(c, RectF(0f, 62f, split, h))
        UiKit.pane(c, RectF(split, 62f, right, h), right = true)
        UiKit.paneDivider(c, split, 62f, h)
        tabs(c, w, tabsX)
        val list = RectF(0f, 68f, split - 8f, h - 6f)
        val detail = RectF(split + 26f, 72f, right - 22f, h - 16f)
        val s = state
        val who = s?.who
        whoHead(c, list, s)
        whoBody(c, list, who)
        whoDetail(c, detail, s, who)
        when (open) {
            "wfilter" -> whoFilterMenu(c, split, right, h, who)
            "wclass" -> whoOptionMenu(c, split, right, h, "Class", who?.filter?.classes ?: emptyList(),
                who?.filter?.classesAllSlot, who?.filter?.classesNoneSlot)
            "wrace" -> whoOptionMenu(c, split, right, h, "Race", who?.filter?.races ?: emptyList(),
                who?.filter?.racesAllSlot, who?.filter?.racesNoneSlot)
        }
    }

    /** the head row: the game's filter drop-down reading what it is set to, and its search square (the magnifier) */
    private fun whoHead(c: Canvas, list: RectF, s: GroupFinderModel.State?) {
        val f = s?.who?.filter
        val r = RectF(14f, list.top + 2f, list.right - 116f, list.top + 94f)
        UiKit.dropDown(c, r, f?.let { GroupFinderModel.whoFilterWords(it) } ?: "All players",
            open = open?.startsWith("w") == true, enabled = f != null)
        val canSearch = GroupFinderModel.whoSearchGate(s) == WhoGate.OK && !whoSearching
        val cx = list.right - 60f; val cy = list.top + 48f
        pushed(c, RectF(cx - 46f, cy - 46f, cx + 46f, cy + 46f), canSearch, Fk.Search) {
            UiKit.searchAgain(c, cx, cy, 92f, canSearch, icon = "search_glass")
        }
        add(Fk.WhoFilter, RectF(r.left, list.top - 8f, r.right, list.top + 103f), dropMark(r)) { if (f != null) toggleMenu("wfilter") }
        add(Fk.Search, RectF(cx - 55.5f, cy - 55.5f, cx + 55.5f, cy + 55.5f), RectF(cx - 31f, cy - 31f, cx + 31f, cy + 31f)) { whoSearch() }
    }

    /** the Who search: ONE game action with the filter as it stands (the menu only sets it, as the game's does) */
    private fun whoSearch() {
        val s = state ?: return
        if (whoSearching || GroupFinderModel.whoSearchGate(s) != WhoGate.OK) return
        if (!wtap(s.who?.filter?.searchSlot)) return
        whoSearching = true
        whoAtAsked = s.who?.at
        whoChosen = null; whoScroll = 0f
        removeCallbacks(whoGiveUp); postDelayed(whoGiveUp, WHO_WAIT_MS)
        invalidate()
    }

    private fun whoLine2(p: WhoPlayer): String =
        listOfNotNull(p.level?.let { "Level $it" }, p.race, p.className).joinToString(" ")

    /** the list pane: the players (the whole line is the touch target), clipped above the game's totals line */
    private fun whoBody(c: Canvas, list: RectF, who: GroupFinderModel.Who?) {
        whoBox = RectF(list.left, list.top + 104f, list.right, list.bottom - 60f)
        when {
            whoSearching -> { UiKit.searching(c, list.centerX(), list.top + 312f, "Searching..."); return }
            who == null || who.none -> { empty(c, whoBox, "Choose who to look for, then search.", picture = "tab_wholist"); return }
        }
        UiKit.fitted(GroupFinderModel.whoTotals(who!!), 23f, 20f, list.width() - 40f).draw(c, list.centerX(), list.bottom - 30f, Theme.dim, Paint.Align.CENTER)
        if (who.players.isEmpty()) { empty(c, whoBox, "Nobody found.", "Change the filter and search again.", "tab_wholist"); return }
        val area = whoBox
        whoContent = who.players.size * LINE_H
        whoScroll = whoScroll.coerceIn(0f, maxOf(0f, whoContent - area.height()))
        var y = area.top - whoScroll
        c.save(); c.clipRect(area)
        for (p in who.players) {
            val r = RectF(12f, y, list.right - 12f, y + LINE_H)
            if (r.bottom >= area.top && r.top <= area.bottom)
                UiKit.playerLine(c, r, "", p.name, if (whoChosen == p.name) Color.WHITE else Theme.classColourOf(p.classFile), whoLine2(p), whoChosen == p.name,
                    word = p.guild?.let { "<$it>" }, picture = UiKit.classIcon(p.classFile ?: ""),
                    line2Colour = if (whoChosen == p.name) Theme.text else Theme.textDim)
            addClipped(Fk.WhoLine(p.name), r, area) { whoChosen = p.name; invalidate() }
            y += LINE_H
        }
        c.restore()
        sideBar(c, list, area, whoScroll, whoContent, whoContent)
    }

    /** the chosen player: the Browse tab's player detail with the Who's rows; Group Invite (X) the ONE game action, Send Message (Y) */
    private fun whoDetail(c: Canvas, d: RectF, s: GroupFinderModel.State?, who: GroupFinderModel.Who?) {
        val p = who?.players?.firstOrNull { it.name == whoChosen }
        if (s == null || p == null || whoSearching) { nothing(c, d); return }
        UiKit.detailHead(c, d.left, d.top + 4f, d.right, UiKit.classIcon(p.classFile ?: ""), p.name, Theme.classColourOf(p.classFile),
            second = listOfNotNull(p.level?.let { "Level $it" }, p.className).joinToString(" "))
        var y = d.top + 4f + UiKit.DETAIL_HEAD + 26f
        p.race?.let { y = whoRow(c, d, y, "Race", it) }
        p.zone?.let { y = whoRow(c, d, y, "Zone", it) }
        p.guild?.let { whoRow(c, d, y, "Guild", "<$it>") }
        val invite = GroupFinderModel.whoActions(s, p).firstOrNull { it is Action.Invite } as Action.Invite?
        val spellable = canWhisper(p.name)
        val foot = RectF(d.left, d.bottom - 111f, d.right, d.bottom)
        val over = RectF(d.left, d.bottom - 236f, d.right, d.bottom - 125f)
        kitButton(c, foot, "Group Invite", "rev_x", invite != null, Fk.Button(0))
        add(Fk.Button(0), foot) { if (invite != null) wtap(invite.slot) }
        kitButton(c, over, "Send Message", "rev_y", spellable, Fk.Button(1))
        add(Fk.Button(1), over) { if (spellable) onWhisper(p.name) }
    }

    /** one fact of the chosen player, centred on [y]; returns the next one's */
    private fun whoRow(c: Canvas, d: RectF, y: Float, label: String, value: String): Float {
        UiKit.fitted(label, 25f, 20f, 126f).draw(c, d.left + 8f, y, Theme.gold)
        val v = UiKit.fitted(value, 25f, 23f, d.width() - 140f, two = true)
        val more = (v.lines.size - 1) * 29f
        v.draw(c, d.left + 140f, y + more / 2f, Theme.text, pitch = 29f)
        return y + 50f + more
    }

    /** the game's filter: My level, My zone (ticks), then Class and Race, each a menu of its own. A tick is no game action */
    private fun whoFilterMenu(c: Canvas, split: Float, right: Float, h: Float, who: GroupFinderModel.Who?) {
        menuCatcher()
        val f = who?.filter ?: return
        val box = menuBox(c, split, right, h, "Filter", 100f + 4 * 106f + 80f)
        var y = box.top + 100f
        val rows = listOf(
            Triple("My level", f.level, { wtap(f.levelSlot); Unit }),
            Triple("My zone", f.zone, { wtap(f.zoneSlot); Unit }),
            Triple("Class", false, { open = "wclass"; menuScroll = 0f; focus = Fk.MenuRow(0) }),
            Triple("Race", false, { open = "wrace"; menuScroll = 0f; focus = Fk.MenuRow(0) }))
        for ((i, row) in rows.withIndex()) {
            val r = RectF(box.left + 10f, y, box.right - 10f, y + 106f)
            val menu = i >= 2
            UiKit.menuChoice(c, r, row.first, selected = focus == Fk.MenuRow(i), on = row.second, more = menu, mark = !menu)
            add(Fk.MenuRow(i), r) { row.third(); invalidate() }
            y += 106f
        }
        UiKit.hints(c, box.right - 28f, box.bottom - 56f, "rev_a" to "Tick", "rev_b" to "Back")
    }

    /** Class / Race: the game's Check All / Uncheck All (one tap each), then a tick for each; the list drags */
    private fun whoOptionMenu(c: Canvas, split: Float, right: Float, h: Float, title: String, opts: List<WhoOption>,
                              allSlot: Int?, noneSlot: Int?) {
        menuCatcher()
        val box = menuBox(c, split, right, h, title, h - 70f - 8f)
        val area = menuArea(box, opts.size + 2, 96f)
        c.save(); c.clipRect(area)
        for (i in 0 until opts.size + 2) {
            val r = RectF(box.left + 10f, area.top + i * 96f - menuScroll, box.right - 10f, area.top + (i + 1) * 96f - menuScroll)
            val sel = focus == Fk.MenuRow(i)
            when (i) {
                0 -> { UiKit.menuChoice(c, r, "Check All", selected = sel, on = false, mark = false); addClipped(Fk.MenuRow(0), r, area) { wtap(allSlot) } }
                1 -> { UiKit.menuChoice(c, r, "Uncheck All", selected = sel, on = false, mark = false); addClipped(Fk.MenuRow(1), r, area) { wtap(noneSlot) } }
                else -> {
                    val o = opts[i - 2]
                    UiKit.menuChoice(c, r, o.name, selected = sel, on = o.on, enabled = o.slot != null)
                    addClipped(Fk.MenuRow(i), r, area) { wtap(o.slot) }
                }
            }
        }
        c.restore()
        UiKit.hints(c, box.right - 28f, box.bottom - 56f, "rev_a" to "Tick", "rev_b" to "Back")
    }

    // ---------------------------------------------------------------- the glow

    /** the scrolled area a target lives in, if any */
    private fun areaOf(f: Fk): RectF? = when (f) {
        is Fk.Line, is Fk.Heading -> listBox
        is Fk.Act -> actBox
        is Fk.WhoLine -> whoBox
        else -> null
    }

    private fun drawFocus(c: Canvas) {
        val f = focus ?: return
        if (f is Fk.MenuRow) return                                  // a menu row glows by its own call
        if (f is Fk.Line && f.name == chosen) return                 // the chosen line's own gold ground
        if (f is Fk.WhoLine && f.name == whoChosen) return
        if (f is Fk.Tab) return                                      // LATER 19: the tab draws its own cursor (sideTab cursor)
        val n = nav.firstOrNull { it.key == f } ?: return
        val a = areaOf(f)
        if (a == null) { UiKit.focus(c, n.mark); return }
        if (n.r.bottom < a.top || n.r.top > a.bottom) return
        // a target half out of view (a finger scrolled the list): its cursor is cut where the list is
        c.save(); c.clipRect(0f, a.top - 4f, width.toFloat(), a.bottom + 4f)
        UiKit.focus(c, n.mark)
        c.restore()
    }

    // ---------------------------------------------------------------- touch

    private var downY = 0f
    private var lastY = 0f
    private var downX = 0f
    private var moved = false
    private var scrollKey: String? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private fun scrolledMenu(): Boolean = open != null && open != "category" && open != "wfilter"

    /** a finger, in the page's coordinates (the page is drawn [RoomTabRow.DY] lower; the tab row's boxes are kept in the same ones) */
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val e = MotionEvent.obtain(ev).apply { offsetLocation(0f, -RoomTabRow.DY) }
        try { return touch(e) } finally { e.recycle() }
    }

    private fun touch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastY = e.y; moved = false
                fingerKey = hits.lastOrNull { it.r.contains(e.x, e.y) }?.key?.takeIf { it in pressable }
                if (fingerKey != null) invalidate()
                scrollKey = when {
                    scrolledMenu() -> "menu"
                    open != null -> null
                    tab == BROWSE && listBox.contains(e.x, e.y) -> "list"
                    tab == LISTING && actBox.contains(e.x, e.y) -> "acts"
                    tab == WHO && whoBox.contains(e.x, e.y) -> "who"
                    else -> null
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (Math.abs(e.y - downY) > slop || Math.abs(e.x - downX) > slop)) { moved = true; fingerKey = null; invalidate() }
                if (moved) {
                    val dy = lastY - e.y
                    when (scrollKey) {
                        "list" -> listScroll = (listScroll + dy).coerceIn(0f, maxOf(0f, listContent - listBox.height()))
                        "menu" -> menuScroll = (menuScroll + dy).coerceIn(0f, maxOf(0f, menuContent - menuView))
                        "acts" -> actScroll = (actScroll + dy).coerceIn(0f, maxOf(0f, actContent - actBox.height()))
                        "who" -> whoScroll = (whoScroll + dy).coerceIn(0f, maxOf(0f, whoContent - whoBox.height()))
                    }
                    invalidate()
                }
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                // the cursor stays on screen and follows the finger: it goes to what was touched (the action may move it on)
                fingerKey = null
                if (!moved) hits.lastOrNull { it.r.contains(e.x, e.y) }?.let { h ->
                    if (h.key != Fk.No) { focus = h.key; pendingFocus = null }
                    flash(h.key)                                    // DOWN a moment after the lift (PRESS_MIN_MS)
                    h.act()
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { fingerKey = null; invalidate() }
        }
        return true
    }

    // ---------------------------------------------------------------- the controller (SPEC 6, LISTING_SPEC 6, WHO_SPEC 5)

    /** a press the addon relayed ({"type":"gfpad"}); only while this room shows (MainActivity checks) */
    fun onPad(msg: JSONObject) {
        val n = msg.optInt("n", -1)
        if (n == lastPadN) return                                   // the same press seen twice
        lastPadN = n
        if (msg.has("lost")) { invalidate(); return }
        val k = msg.optString("k")
        // LB / RB: the previous / next tab, from anywhere but an open menu (the Professions room's rule; no wrap); the host drops this
        // relayed copy while the app's own reader delivers them ([shoulder])
        if (k == "PADLSHOULDER" || k == "PADRSHOULDER") { shoulder(k == "PADRSHOULDER"); return }
        if (focus == null || nav.none { it.key == focus }) {
            focus = firstTarget()
            if (k.startsWith("PADD")) { invalidate(); return }      // the first press only shows where the glow is
        }
        when (k) {
            "PADDUP" -> move(0, -1)
            "PADDDOWN" -> move(0, 1)
            "PADDLEFT" -> move(-1, 0)
            "PADDRIGHT" -> move(1, 0)
            // A / X / Y show the button they perform DOWN at once (flash: the drawing only, the user 2026-10-07)
            "PAD1" -> { flash(focus); nav.firstOrNull { it.key == focus }?.act?.invoke() }       // A
            "PAD2" -> back()                                                                     // B
            "PAD3" -> if (open == null) { flash(Fk.Button(0)); nav.firstOrNull { it.key == Fk.Button(0) }?.act?.invoke() }   // X: the foot button / Post
            "PAD4" -> if (open == null) { flash(Fk.Button(1)); nav.firstOrNull { it.key == Fk.Button(1) }?.act?.invoke() }   // Y: the one over it / Back
        }
        menuFollow = open != null
        invalidate()
    }

    /**
     * Where the cursor starts (LATER 19, the user: "when opening to a page that has tabs and something already highlighted because its
     * selected, that feels like a really great natural starting point for the cursor"): on the chosen line when there is one, else on
     * the tab that is open; in a menu, on the row already chosen
     */
    private fun firstTarget(): Fk = when {
        open != null -> Fk.MenuRow(menuStartRow())
        tab == BROWSE && chosen != null && nav.any { it.key == Fk.Line(chosen!!) } -> Fk.Line(chosen!!)
        tab == WHO && whoChosen != null && nav.any { it.key == Fk.WhoLine(whoChosen!!) } -> Fk.WhoLine(whoChosen!!)
        else -> Fk.Tab(tab)
    }

    /**
     * B that reaches the room: an open menu goes one step back; otherwise B leaves for HOME. ONE B on every route (the user, 2026-10-01:
     * rooms act the exact same): with the capture's binding B is the game's own close and the addon lets go with "B", so it only reaches
     * the room while a menu is open, or with an older capture. On Create Listing B never delists and never steps back a view.
     */
    private fun back() {
        // b87 22:33 (the user: "had to press b twice"): 14 relayed Bs and the room never let go; these lines say which way B went
        Log.i("GroupFinder", "B: ${if (open != null) "menu back ($open)" else "leave (shown $shown, hold sent $holdSent)"}")
        when {
            open != null -> menuBack()
            else -> { leftByB = true; onLeave() }
        }
    }

    /**
     * Create Listing goes LINE BY LINE (its activities stand in two columns, so the nearest target would jump over whole lines): Up / Down
     * to the next line, on it to the nearest target; Left / Right along the line (the list's lines out of view
     * have places too: beside a button they do not count). The activity list is entered at the line that shows and
     * left only at its end. Null = nothing that way
     */
    private fun listingStep(cur: Nav, dx: Int, dy: Int): Nav? {
        val inList = cur.key is Fk.Act
        val cx = cur.r.centerX(); val cy = cur.r.centerY()
        fun nearest(ok: (Nav) -> Boolean): Nav? {
            var line = Float.MAX_VALUE                      // how far the next line is
            for (n in nav) if (ok(n)) { val d = (n.r.centerY() - cy) * dy; if (d > 4f && d < line) line = d }
            var best: Nav? = null; var bestD = Float.MAX_VALUE
            for (n in nav) if (ok(n) && Math.abs((n.r.centerY() - cy) * dy - line) < 20f) {
                val d = Math.abs(n.r.centerX() - cx)
                if (d < bestD - 0.5f) { bestD = d; best = n }
            }
            return best
        }
        if (dx != 0) {
            var best: Nav? = null; var bestD = Float.MAX_VALUE
            for (n in nav) if (n.key !is Fk.Tab && (n.key is Fk.Act) == inList && Math.abs(n.r.centerY() - cy) < 20f) {
                val d = (n.r.centerX() - cx) * dx
                if (d > 4f && d < bestD) { bestD = d; best = n }
            }
            return best
        }
        if (inList) nearest { it.key is Fk.Act }?.let { return it }
        return nearest { it.key !is Fk.Tab && (if (it.key is Fk.Act) !inList && it.r.top >= actBox.top - 1f && it.r.bottom <= actBox.bottom + 1f else true) }
    }

    /**
     * Left / Right on a heading that folds: Left shuts it, Right [opens] it (the app's alone, no tap). True = the press was the heading's; Right
     * on an open heading of the browser goes on to the chosen entry's buttons, as from a line
     */
    private fun foldStep(f: Fk, opens: Boolean): Boolean {
        if (f is Fk.Heading) {
            if (opens) return folded.remove(f.solo)
            folded.add(f.solo)
            return true
        }
        val g = if (f is Fk.Act) placed.firstOrNull { it.key == f }?.group else null
        if (g == null || !g.foldable) return false
        // as it is now, not as last drawn: two presses may come between two draws
        if ((g.group.id in foldedGroups) == opens) foldGroup(g.group.id)
        return true
    }

    /** the glow moves to the nearest target that way; on a heading Left / Right fold it; in the activity list, right on a group opens its own list */
    private fun move(dx: Int, dy: Int) {
        val f = focus ?: return
        val cur = nav.firstOrNull { it.key == f } ?: return
        if (tab == BROWSE && f is Fk.MenuRow && dx > 0 && open == "activity" && groupArrows.containsKey(f.i)) {
            val g = GroupFinderModel.filterRows(currentCategory()).getOrNull(f.i) as? FilterRow.Group
            if (g != null) { openGroup(g); return }
        }
        if (dx != 0 && open == null && foldStep(f, dx > 0)) return
        val cx = cur.r.centerX(); val cy = cur.r.centerY()
        var best: Nav? = null; var bestD = Float.MAX_VALUE
        if (tab == LISTING && open == null && f !is Fk.Tab) {
            best = listingStep(cur, dx, dy)
            if (best == null && (dx != 0 || f !is Fk.Role)) return
        }
        if (best == null) for (n in nav) {
            if (n.key == f || n.key == Fk.No) continue
            // the tab row on top: along it Left / Right only, Down leaves it, Up from the page reaches it (RoomTabRow.mayLand)
            if (!RoomTabRow.mayLand(f is Fk.Tab, n.key is Fk.Tab, dx, dy, toOpen = n.key == Fk.Tab(tab))) continue
            // from the browser's list Right goes to the chosen entry's buttons, never up to the filter over the list
            if (tab == BROWSE && dx > 0 && (f is Fk.Heading || f is Fk.Line) && n.r.left < cur.r.right) continue
            val ex = n.r.centerX() - cx; val ey = n.r.centerY() - cy
            val along = if (dx != 0) ex * dx else ey * dy
            if (along <= 4f) continue
            val across = if (dx != 0) Math.abs(ey) else Math.abs(ex)
            val d = along + across * 2.5f
            if (d < bestD) { bestD = d; best = n }
        }
        val b = best ?: return
        focus = b.key
        // b117 (the user 2026-10-07 on Character: "the character tabs auto open to the tab that the cursor is on- I REALLY like this and want to make the other tabs consistent"): the cursor on a tab opens it
        (b.key as? Fk.Tab)?.let { showTab(it.i); return }
        // a line out of view scrolls into it
        val a = areaOf(b.key) ?: return
        val content = when (b.key) { is Fk.Act -> actContent; is Fk.WhoLine -> whoContent; else -> listContent }
        val by = if (b.r.top < a.top) -(a.top - b.r.top) else if (b.r.bottom > a.bottom) b.r.bottom - a.bottom else 0f
        if (by == 0f) return
        val max = maxOf(0f, content - a.height())
        when (b.key) {
            is Fk.Act -> actScroll = (actScroll + by).coerceIn(0f, max)
            is Fk.WhoLine -> whoScroll = (whoScroll + by).coerceIn(0f, max)
            else -> listScroll = (listScroll + by).coerceIn(0f, max)
        }
    }
}
