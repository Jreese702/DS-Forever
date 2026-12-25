package com.jrees.wowcompanion

import android.content.Context
import android.util.Log
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import com.jrees.wowcompanion.ProfessionsModel as M

/**
 * THE PROFESSIONS ROOM, built to UI Art's SPEC (`wow-companion-design/professions/SPEC.md`, the user's picks of
 * 2026-09-28: "Yes, build them as drawn", recipes in "One column, detail beside it"). The book of cards, and a crafting
 * page per profession with its recipes on the left, the chosen recipe on the right and the game's foot at the bottom.
 *
 * WHAT REACHES THE GAME, and nothing else: a tap on Open, Create, Create All, Track, a card's tracking button (p28: Find Herbs /
 * Find Minerals on or off; one game action each), and the
 * no-action "select" tap that tells the addon which recipe Create means (SPEC 5; the addon names what it selected, and
 * Create stays disabled until that is the recipe on screen). Tabs, cards, headings, recipes, the count, search and the
 * filter are the room's own.
 *
 * The data is [ProfessionsStore]'s (the addon's documents + the Bags room's counts), the rules [ProfessionsModel]'s.
 * THE CONTROLLER (SPEC 5): while the room shows, the addon holds the controller as a guest of the shared capture (the app taps
 * `book` or `page` on entering and when it changes, `free` on leaving) and relays every press ([onPad]). On the book, with a
 * profession open, B is the GAME'S own close button (capture version 2), and the addon reports "BACK" when the game closed it. The glow is the room's: every touch target is also a
 * glow target with the same action, so A does exactly what a tap does. X = Create, Y = Track, B = back (a page to the book; the
 * book out of the room, to HOME: user ruling 2026-09-28 23:12). The glow is drawn only while the addon says it holds the controller.
 */
class ProfessionsView(c: Context) : FrameLayout(c), BLeadsHome, RoomKeep {

    /**
     * BottomSync round 3 (RoomKeep; the review, 2026-11-26: "Professions' search ... comes back without its state" on the bottom-grid
     * return, a rebuild): the search's words, the two filters and whether its keyboard was up, for a host made again. Laid back after
     * the room's own landing; a keyboard that was up opens again by its own route (openKb: the add-on told "kbd" again - B stays the
     * room's, as it was), so what the add-on keeps and what shows agree
     */
    override fun keepUi(): Map<String, String> = buildMap {
        (search.text?.toString() ?: "").takeIf { it.isNotEmpty() }?.let { put("search", it) }
        if (onlyMakeable) put("makeable", "1")
        if (onlySkillUp) put("skillup", "1")
        if (kbOpen) put("kb", "1")
        // the open level (issue 752): laid back on the same recipe; "bkept" = the add-on keeps B the room's for it
        if (viewed != 0 && level > 1) {
            put("lvl", "$level"); put("prof", "$viewed")
            railAt[viewed]?.let { put("entry", "$it") }
            chosen[viewed]?.let { put("recipe", "$it") }
        }
        if (bOurs) put("bkept", "1")
    }
    override fun restoreUi(k: Map<String, String>) {
        post {
            onlyMakeable = k["makeable"] == "1"; onlySkillUp = k["skillup"] == "1"
            k["search"]?.let { t -> search.setText(t); search.setSelection(t.length) }
            val lv = k["lvl"]?.toIntOrNull(); val book = ProfessionsStore.book(viewed)
            if (k["bkept"] == "1") bOurs = true
            if (lv != null && book != null && k["prof"] == "$viewed") {
                k["entry"]?.toIntOrNull()?.let { railAt[viewed] = it }
                val id = k["recipe"]?.toIntOrNull()?.takeIf { book.recipe(it) != null }
                if (id != null) chosen[viewed] = id
                toLevel(if (id == null && lv > 2) 2 else lv.coerceIn(minLevel(), 3), if (railOf(book) == M.GUIDE && lv == 2) Fk.Guide else id?.let { Fk.Rec(it) })
            }
            if (k["kb"] == "1") openKb(voice = false)
            board.invalidate(); invalidate()
        }
    }

    // ------------------------------------------------------------ the room's own state (nothing of it reaches the game)
    /** 0 = the book; otherwise the profession (skill line) whose page is shown */
    private var viewed = 0
    private var heldSeen = false                              // issue 694: the first held is logged once
    private val chosen = HashMap<Int, Int>()                  // profession -> chosen recipe
    private val count = HashMap<Int, Int>()                   // recipe -> the count box
    // THE CATEGORY RAIL (the user, 2026-12-07: "I HATE the collapsible tabs", then option A: "a but also let me mark favorites"):
    // the rail entry each profession shows (a category id, M.FAVORITES or M.OTHER); nothing folds any more
    private val railAt = HashMap<Int, Int>()
    private var railScroll = 0f
    private var onlyMakeable = false
    private var onlySkillUp = false
    private var filterOpen = false
    private var listScroll = 0f
    private var detailScroll = 0f

    // ------------------------------------------------------------ THE PAGE IN THREE LEVELS (issue 752, "Work on the nicer rooms")
    // The owner: "in fact we might make the crafting pages less ovwerwhelming if we segment it a bit more ... with the Item on the left and
    // reagents on the right and then B to go back"; "a menu that like, starts larger and shifts smaller to the left as each level is
    // open? I think I like that idea". 1 = the entries (categories, or the groups by skill), 2 = the open entry's recipes, 3 = one recipe.
    // A or a tap opens the next one, B or a tap on the column that shrank goes back one, to the same place.
    private var level = 1
    /** the first page by skill ("the first page of categories might need to also be able to sort by crafting level or something?"): kept */
    private val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var bySkill = prefs.getBoolean(BY_SKILL, false)
    /** (profession, entry) -> the recipe last chosen in it: an entry opens again on it */
    private val lastIn = HashMap<Pair<Int, Int>, Int>()
    /** the open recipe's place in its list: one that leaves the list (its last materials used up, its colour changed, its star taken) stays
     *  there while it is the chosen one, so nothing else comes under the cursor by itself */
    private var holdId = 0
    private var holdAt = 0
    /** the recipe the cursor rests on, not chosen yet ([PICK_MS]): until then Create does nothing */
    private var pendingPick = 0
    /** the select tap on its way (its recipe; what the add-on had before): until its answer Create does nothing */
    private var selWait = 0
    private var selWaitAt = 0L
    private var selBefore: Int? = null
    /** the level a search began on (0 = nothing is searched) */
    private var searchFrom = 0
    /** the search's words are being set by the room itself, not typed */
    private var quietText = false
    /** the room is not on screen (or was left): B is not kept for it */
    private var hidden = false
    /** presses that came before the new level was drawn: done right after it ([Board.stale]) */
    private val early = ArrayList<String>()

    /** the lists of a book, worked out once per change of what they are made of, never per redraw (a craft redraws 20 times a second) */
    private inner class Lists(val book: M.Book, val counts: Map<Int, Int>, val live: Boolean, val query: String, val makeable: Boolean,
                              val skillUp: Boolean, val guide: M.Guide?, val skill: Boolean, val open: Int?) {
        private val f = M.Filter(query, makeable, skillUp)
        /** too few recipes for a first page: one list */
        val short = M.shortBook(book, guide)
        private val of = HashMap<Int, List<M.Row.Item>>()
        fun items(entry: Int): List<M.Row.Item> = of.getOrPut(entry) { M.railItems(book, entry, counts, live, f) }
        val rail: List<M.RailEntry> = if (short) listOf(M.RailEntry(M.ALL, "Recipes", items(M.ALL).size))
            else if (skill) M.skillRail(book, counts, live, f, guide, open) else M.rail(book, counts, live, f, guide, open)
    }
    private var kept: Lists? = null
    private fun lists(book: M.Book): Lists {
        val q = search.text?.toString() ?: ""; val lv = live(book.id); val g = guideOf(book); val n = ProfessionsStore.counts
        // the open entry stays although the filter, or the last materials used, leave nothing in it: no other page comes under the cursor
        val open = if (level >= 2) railAt[book.id] else null
        kept?.let {
            if (it.book === book && it.counts === n && it.live == lv && it.query == q && it.makeable == onlyMakeable && it.skillUp == onlySkillUp &&
                it.guide === g && it.skill == bySkill && it.open == open) return it
        }
        return Lists(book, n, lv, q, onlyMakeable, onlySkillUp, g, bySkill, open).also { kept = it }
    }
    private fun searching() = search.text?.isNotBlank() == true
    /** the first level of the page shown: 2 in a book too short for a first page */
    private fun minLevel(): Int = ProfessionsStore.book(viewed)?.let { if (lists(it).short) 2 else 1 } ?: 1
    private fun quietly(words: String) { quietText = true; search.setText(words); quietText = false }

    /** the entry of the first page recipe [r] is in */
    private fun entryOf(book: M.Book, r: M.Recipe): Int =
        if (bySkill) M.skillGroup(r.diff) else if (book.cats.any { it.id == r.cat }) r.cat else M.OTHER

    /** another level: the cursor on [at]; the picture taken before ([Board.snap]) slides into the new one */
    private fun toLevel(n: Int, at: Fk?) {
        if (n == 1) cancelPick()
        if (n == 3) detailScroll = 0f
        level = n; focus = at; tipShut = null; filterOpen = false
        lastRow = at?.takeIf { isRow(it) }
        board.fresh()
        layoutSearch()
        syncTipB()                                               // first of the taps: until it lands B still closes the game's window
        syncSelection()
        shopSync()
        board.invalidate(); invalidate()
    }

    /** an entry of the first page opened: its recipes, the cursor on the one last chosen there */
    private fun openEntry(book: M.Book, id: Int) {
        board.snap(2)
        railAt[book.id] = id; holdId = 0
        if (id == M.GUIDE) {                                     // the step's recipe is what Create makes there, not the last one chosen
            chosen.remove(book.id); cancelPick(); listScroll = 0f
            chosenRecipe(book)
            toLevel(2, Fk.Guide)
        } else {
            val items = lists(book).items(id)
            val want = lastIn[book.id to id] ?: chosen[book.id]
            val i = items.indexOfFirst { it.recipe.id == want }.coerceAtLeast(0)
            listScroll = 0f
            toLevel(2, items.getOrNull(i)?.let { Fk.Rec(it.recipe.id) })
        }
        rest()
    }

    /** a recipe opened from the list (or the Guide's step): it is chosen at once */
    private fun openRecipe(book: M.Book, id: Int) {
        board.snap(3)
        focus = Fk.Rec(id)
        choose(book, id)
        toLevel(3, Fk.Rec(id))
    }

    /** B, or a tap on the column that shrank: one level back, to the same place */
    private fun goBack() {
        val book = ProfessionsStore.book(viewed) ?: return
        if (level <= minLevel()) return
        pickNow()
        board.snap(level - 1)
        if (level >= 3) {
            val at = if (railOf(book) == M.GUIDE) Fk.Guide else chosen[book.id]?.let { Fk.Rec(it) }
            toLevel(2, at)
            rest()                                               // (the Guide's step may be another recipe than the one that was open)
        } else {
            if (searching()) { quietly(""); searchFrom = 0; holdId = 0 }
            toLevel(1, Fk.Cat(railOf(book)))
        }
    }

    /** the page's own first level, nothing open (the room entered, another profession) */
    private fun toTop() {
        cancelPick(); holdId = 0; searchFrom = 0; early.clear()
        if (searching()) quietly("")
        level = minLevel(); focus = null; lastRow = null; tipShut = null; filterOpen = false
        listScroll = 0f; railScroll = 0f; detailScroll = 0f
        board.fresh()
        layoutSearch()
    }

    /** By type / By skill (Y, or a tap on the word): the app remembers it */
    private fun turnSort() {
        val book = ProfessionsStore.book(viewed) ?: return
        bySkill = !bySkill
        prefs.edit().putBoolean(BY_SKILL, bySkill).apply()
        if (railAt[book.id] != M.GUIDE) railAt.remove(book.id)
        railScroll = 0f; holdId = 0
        board.fresh()
        focus = Fk.Cat(railOf(book))
        board.invalidate()
    }

    private fun turnFilter(book: M.Book, i: Int) {
        if (i == 0) onlySkillUp = !onlySkillUp else onlyMakeable = !onlyMakeable
        if (level < 3) { holdId = 0; listScroll = 0f }           // an open recipe stays open
        board.invalidate()
    }

    /** the search's words changed: the hits of every category (level 2); no words any more: back to where it began */
    private fun searched() {
        listScroll = 0f; holdId = 0
        if (quietText || viewed == 0) return
        val book = ProfessionsStore.book(viewed) ?: return
        if (lists(book).short) return
        if (searching()) {
            if (searchFrom == 0) searchFrom = level
            if (level != 2) toLevel(2, Fk.Search)
        } else {
            val from = searchFrom; searchFrom = 0
            if (from == 1 && level == 2) toLevel(1, Fk.Search)
        }
    }

    // ---- which recipe Create makes: X never makes another than the one under the cursor
    private val pickRun = Runnable { pickNow() }
    private fun cancelPick() { pendingPick = 0; tipSync.removeCallbacks(pickRun) }
    private fun pickNow() {
        val id = pendingPick; if (id == 0) return
        cancelPick()
        val book = ProfessionsStore.book(viewed) ?: return
        if (level < 2 || book.recipe(id) == null) return
        if (focus == Fk.Guide) guideOf(book)?.let { g -> if (!g.grey && g.crafts > 0) count[id] = minOf(g.crafts, M.MAKE_MAX) }
        choose(book, id)
    }
    /** the cursor came to a stop: a recipe under it is chosen once it has rested there a moment */
    private fun rest() {
        val book = ProfessionsStore.book(viewed) ?: return
        val id = cursorRecipe(book)
        if (level < 2 || id == null) { pickNow(); return }
        if (id == chosen[book.id]) { if (pendingPick != 0) { cancelPick(); syncSelection() }; return }
        if (id == pendingPick) return
        cancelPick(); pendingPick = id
        tipSync.postDelayed(pickRun, PICK_MS)
    }
    /** the recipe under the cursor: its row, or the Guide's step */
    private fun cursorRecipe(book: M.Book): Int? = when (val f = focus) {
        is Fk.Rec -> f.id.takeIf { book.recipe(it) != null }
        Fk.Guide -> M.guideRecipe(guideOf(book), book)?.id
        else -> null
    }
    /** Create may go out for recipe [id]: it is the one under the cursor, chosen, and no other choice is still on its way to the game */
    private fun mayMake(id: Int): Boolean {
        val book = ProfessionsStore.book(viewed) ?: return false
        if (level < 2 || filterOpen || pendingPick != 0 || chosen[book.id] != id) return false
        if ((focus is Fk.Rec || focus == Fk.Guide) && cursorRecipe(book) != id) return false
        val opt = (focus as? Fk.GuideKey)?.k?.takeIf { it.startsWith("opt:") }?.removePrefix("opt:")?.toIntOrNull()
        if (opt != null && guideOf(book)?.opts?.firstOrNull { it.n == opt }?.rid != id) return false     // another recipe for the step
        return selWait == 0 || SystemClock.uptimeMillis() - selWaitAt >= SEL_WAIT
    }

    /** X makes the recipe under the cursor: on the list's page it does nothing from the tabs, the filter or the search box (a finger on
     *  Create still works there: it names its recipe) */
    private fun xMakes(): Boolean = level != 2 || !(focus is Fk.Tab || focus == Fk.Filter || focus == Fk.Search)

    // what the room is waiting for from the game
    private var opening = 0; private var openingAt = 0L
    /** p28: the tracking tap in flight (the button's profession and index) and when; the last tracking refusal (the book's header) */
    private var gathering: Fk.Btn? = null; private var gatheringAt = 0L
    private var gatherWhy: String? = null; private var gatherWhyAt = 0L
    private var pendingTap = 0L                               // a Create / Create All / Track tap in flight: no second one
    /** FORGET's ask (the user's pick "Forget, then Tap again"): the profession whose button said "Tap again", and when */
    private var forgetAsk = 0; private var forgetAskAt = 0L
    private var selSentFor = 0; private var selSentAt = 0L
    private var message: String? = null; private var messageAt = 0L
    private var closingAt = 0L                                // the close cell was tapped on leaving; its answer is awaited
    private var leftByB = false                               // B closed it: the game did, and the controller already went back
    private var modeSent: String? = null; private var modeSentAt = 0L
    private var quietUntil = 0L                               // just entered: the game's own jumps are not followed (see enter())
    private var orphanFreeAt = -1_000_000L                    // the last `free` sent for a press made while the room was not shown
    private var bookSentAt = -1_000_000L                      // the room's own book tap (entering): a leave soon after closes
    private var bookPendingAt = 0L                            // entered: the book tap waits until the room HOLDS the controller
    private var openAnsweredAt = -1_000_000L                  // the addon's last answer to an open tap

    // the controller: where the glow is (a key that survives redraws), the last press seen, what B on the book does
    // COPYING THE GAME (user ruling 2026-09-30): the glow lands on a book card's LIVE buttons, never on a card. The user then
    // asked (2026-09-30 ~14:40) that the cursor reach the TABS too: the glow moves there, and a tab changes only on A
    private sealed class Fk {
        data class Btn(val id: Int, val i: Int) : Fk()
        data class Tab(val id: Int) : Fk()
        /** a rail entry (a category, M.FAVORITES, M.OTHER) */
        data class Cat(val id: Int) : Fk()
        data class Rec(val id: Int) : Fk()
        object Track : Fk(); object All : Fk(); object Count : Fk(); object Create : Fk()
        /** the page's search box (the voice design: a controller stop, A = the keyboard, X = voice) */
        object Search : Fk()
        /** the filter's button, and its menu's lines ([i]) while it is open */
        object Filter : Fk()
        data class FilterRow(val i: Int) : Fk()
        /** the open recipe's words when they are longer than their place: Up / Down scrolls them */
        object Text : Fk()
        /** a main card's Forget button (add-on p23) */
        data class Forget(val id: Int) : Fk()
        /** LevelSmith's guide card at the top of the recipe list (add-on LevelSmith_DSForever; PR 668 by its author); on the Guide tab
         *  (feat/levelsmith-hide) the step's recipe block */
        object Guide : Fk()
        /** the Guide tab's materials and its training: stops for the cursor (the page scrolls to them), nothing to press */
        object GuideMats : Fk(); object GuideTrain : Fk()
        /** the Guide tab's "Track guide" box ([TrackedTasks]): A turns it */
        object GuideTrack : Fk()
        /** a row or button of the Guide tab under the training: [k] = "pin", LevelSmith's key ("trainer", "opt:2", ...), or "row:n" (a
         *  stretch of the shopping list, a stop for scrolling only) */
        data class GuideKey(val k: String) : Fk()
        /** add-on p31 (a player's report on 1.0.60, "profession tooltips dont appear"): the made item's header and each reagent row
         *  ([i]: its place in the recipe's reagents) - the cursor on one (or a finger on it) shows the game's tooltip in a card */
        object Made : Fk()
        data class Reag(val i: Int) : Fk()
    }
    /** a stop of the detail pane that shows a tooltip card (p31) */
    private fun isTipStop(k: Fk?) = k == Fk.Made || k is Fk.Reag
    /** a stop in the list: a recipe, or a block of the Guide's page */
    private fun isRow(k: Fk?) = k == Fk.Guide || k is Fk.Rec || k == Fk.GuideMats || k == Fk.GuideTrain || k == Fk.GuideTrack || k is Fk.GuideKey
    private var focus: Fk? = null
    private var lastRow: Fk? = null
    private var lastPadN = -1
    /** B: MainActivity goes HOME (user ruling 23:12), which leaves the room (see [leave]) */
    var onLeave: () -> Unit = {}
    /**
     * ENCHANT, THEN PICK THE ITEM (#541): the game asks for the enchant's item (add-on p27's ack `pick`): the host shows the Bags room,
     * whose "Choose an item" lists what it can go on (worn first). The game's professions window stays open behind ([leave] lets the
     * controller go without its close: the pick is the enchant's own)
     */
    var onPickItem: () -> Boolean = { false }
    /** the Guide tab's "Pin on the map": the host pins the trainer's place, under these words, and shows the Map room */
    var onGuidePin: (M.GuideSpot, String) -> Unit = { _, _ -> }
    /** a Guide tab press on its way (LevelSmith's key), until its answer (the ack `guide`) or [GUIDE_WAIT] */
    private var guideKey: String? = null
    private var guideKeyAt = 0L
    /** the room was left ([leave]) and has not been shown since; true until it first shows (a list still open from before the app started) */
    private var gone = true
    private var shopShutAt = 0L

    /**
     * LevelSmith's shopping list ends with the page that shows it: left open, LevelSmith would go on working it out (its bridge looks
     * again on every bag change) and sending it, for nobody. ONE tap on its `shop:0` when the list is open and the Guide tab is not
     * what the player looks at: another rail entry or page, or the room left ([leaving]). Asked again on every document ([refresh]),
     * so a tap that got lost, or a list that opened after the player had left, ends with LevelSmith's next one. Never in a fight (a
     * room left sends nothing then: the documents after it ask), and not for a window that is only hidden (a minimize, the lid).
     */
    private fun shopSync(leaving: Boolean = false) {
        if (leaving) gone = true else if (isShown) gone = false
        val now = SystemClock.uptimeMillis()
        if (ProfessionsStore.guideShop(now) == null) return
        val ov = ProfessionsStore.overview
        if (ov?.combat == true || (shopShutAt != 0L && now - shopShutAt < SHOP_SHUT_WAIT)) return
        val book = if (viewed != 0) ProfessionsStore.book(viewed) else null
        val onTab = book != null && level >= 2 && railOf(book) == M.GUIDE && guideOf(book)?.done == false
        if (!gone && onTab) return
        if (send(M.guideTap(ov, "shop:0"))) shopShutAt = now
    }

    /**
     * The shopping list opened or closed under the cursor: the button it was on is gone. Its place is the other end of the same press
     * (the opened list's first stop, the button that opens it again), never the page's top; a row bought away: the last one left.
     * Null = nothing of the list is here (another tab): the page's own start.
     */
    private fun shopFocus(was: Fk?): Fk? {
        val k = (was as? Fk.GuideKey)?.k ?: return null
        fun has(s: String) = board.nav.any { it.key == Fk.GuideKey(s) }
        val inList = k == "shop:0" || k == SHOP_TOP || k.startsWith("row:")
        return when {
            k == "shop:1" && has(SHOP_TOP) -> Fk.GuideKey(SHOP_TOP)
            inList && has("shop:1") -> Fk.GuideKey("shop:1")
            k.startsWith("row:") -> board.nav.lastOrNull { (it.key as? Fk.GuideKey)?.k?.startsWith("row:") == true }?.key
                ?: Fk.GuideKey("shop:0").takeIf { has("shop:0") }
            else -> null
        }
    }
    /**
     * p29 MAKE SPACE'S DISENCHANT BUTTON (the user, 2026-12-07: "an optional button at the top of it to swap to disenchant if its
     * available on the charactor"): the host shows the Bags room's Disenchant grid; the game's window stays open behind (the pick's
     * way: [leave] lets the controller go, closes nothing) and the grid's B comes back here, which asks for room again ([spaceAfter])
     */
    var onDisenchant: () -> Boolean = { false }
    /** back from the Disenchant grid: once the room holds its page again, ONE ctl `space` tap (room = Create ready, else Make Space) */
    private var spaceAfter = false
    /** the next [leave] is the item pick's: the controller let go, the game's window left open */
    private var leaveForPick = false
    /**
     * the game's window is open for the enchant's item pick ([leave] for it let the controller go and closed nothing): coming back
     * ([enter]) keeps the enchant's page and its recipe ([M.keepsPickPage]); a pick that ended in another room closes it ([pickEndedAway])
     */
    private var pickOpen = false
    /** the game's window is left open on purpose: an item is being picked in the Bags room (LeftWindows) */
    val picking: Boolean get() = pickOpen

    /** RC3: B leaves for Home on the press, except while a craft runs (then B is the game's /stopcasting and the room stays: bstop) */
    override fun bLeadsHome(): Boolean = ProfessionsStore.overview?.bstop != true && !kbOpen    // voice: B closes the search keyboard first
        && SystemClock.uptimeMillis() - kbClosedAt > B_AFTER_KB_MS     // the very B that just closed the keyboard comes here too
        && !bOurs && !bComing()                                        // p31: B closes the tooltip card first; issue 752: it goes back a level
        // (review: what the add-on was TOLD, not whether a card shows: a card in a fight, or while the room does not hold the controller,
        // leaves B the game's, so B still leads Home on the press as before; a card gone without its nokbd yet (a redraw dropped the stop)
        // still has B the room's, so the press is the room's PAD2, which leaves since no card is up)

    // ------------------------------------------------------------ THE TOOLTIP CARD (add-on p31)
    // A player's report on 1.0.60: "profession tooltips dont appear" (the user's pick 2026-12-19: "732 profession tooltips"). The room
    // had the made item's lines inline above Reagents (the 2026-09-30 ruling) and nothing else: a reagent, tapped or under the cursor,
    // showed no tooltip, unlike Bags. Now the made item's header and every reagent row are stops of the cursor and touch targets; the
    // one the cursor is on (or the one tapped) shows the game's own tooltip in the shared card ([TipStack], the Bags room's), over the
    // detail pane under the row. B closes it (B the room's while it is up: the add-on's `kbd` take, the keyboard's own - no new key),
    // and so does a tap anywhere else (that tap then does what it always did: a recipe is still picked by one tap). A or a tap on the
    // row opens it again; moving to another stop shows that one's.
    private val tips by lazy { TipStack(board) }
    /** the stop whose card B or a tap elsewhere closed: not shown again until A / a tap on it, or the cursor moves */
    private var tipShut: Fk? = null
    /** the add-on was told `kbd`: B is the room's (the tooltip card, the filter's menu, an open category or recipe, the keyboard) */
    private var bOurs = false
    private var bToldAt = 0L
    /** B was given back to the game (`nokbd`) and the add-on has not said so yet: until then B is still relayed here ([bComing]); 0 = no */
    private var bGivenAt = 0L
    /** B is on its way back to the game: it leads nowhere that moment. Home on the press would leave with the game's window still open, and the
     *  room's own leave closes it by a click, which can break the game's next open (the add-on's p20 / p21 notes) */
    private fun bComing(): Boolean {
        if (bGivenAt == 0L) return false
        val ov = ProfessionsStore.overview
        if (ov?.held != true || SystemClock.uptimeMillis() - bGivenAt > B_TRUTH_MS || (ov.addon >= 24 && !ov.kbd && ProfessionsStore.overviewAt >= bToldAt)) bGivenAt = 0L
        return bGivenAt != 0L
    }
    /** ONE tap: B the room's ([on]; [typing] = for its keyboard, over a running craft too) or the game's again */
    private fun tellB(on: Boolean, typing: Boolean = false) {
        val ov = ProfessionsStore.overview
        val t = if (on && !typing) M.levelTap(ov) else M.kbdTap(ov, on)
        val was = bToldAt; bToldAt = System.currentTimeMillis()
        bGivenAt = if (on) 0L else SystemClock.uptimeMillis()
        if (t != null && send(t)) bOurs = on
        else { bToldAt = was; bGivenAt = 0L; if (!on) bOurs = false }
    }
    /** the main thread's queue (a View's post waits for a window; this one runs either way) */
    private val tipSync = android.os.Handler(android.os.Looper.getMainLooper())
    /** the WCPROF line last logged per book (p31: one per book document that changes what the tooltips are) */
    private val tipLogged = HashMap<Int, String>()
    /** the card's stop shown now, or null */
    private fun tipKey(): Fk? = focus?.takeIf { viewed != 0 && isTipStop(it) && it != tipShut && board.nav.any { n -> n.key == it } }
    /** A or a tap on a stop: its card */
    private fun openTip(k: Fk) { focus = k; tipShut = null; board.invalidate(); syncTipB() }
    /** B or a tap elsewhere: the card goes, the cursor stays */
    private fun closeTip() { tipShut = tipKey() ?: return; board.invalidate(); syncTipB() }
    /** B leads somewhere inside the room: a card or the filter's menu to close, an open category or recipe to go back from */
    private fun bWanted(ov: M.Overview?): Boolean = !hidden && ov?.held == true && (tipKey() != null || filterOpen || (viewed != 0 && level > minLevel()))
    /**
     * B the room's while it leads somewhere inside it (the add-on's kbd take), the game's again when it does not: ONE tap per change. Only
     * while the room holds the controller, never in a fight (the take cannot change then: what B does stays as it was until the fight ends),
     * never while the search keyboard has it. WHILE A CRAFT RUNS B is its cancel (the owner, 2026-12-24, asked about B while crafting in an
     * open category or recipe: "Cancel the craft"): add-on p34 does that by itself and gives B back at the craft's end, told or not that a
     * level is open ([M.levelTap]); an older one is told `nokbd` for as long as the craft runs.
     */
    private fun syncTipB() {
        if (kbOpen) return
        val ov = ProfessionsStore.overview
        if (ov?.combat == true) return
        // what the add-on itself says, once its answer to the last tap must be here (a lost tap, a /reload)
        if (ov?.held == true && ov.addon >= 24 && ProfessionsStore.overviewAt - bToldAt > B_TRUTH_MS) bOurs = ov.kbd
        var want = bWanted(ov)
        if (want && ov?.busy != null && !ov.stopsInLevels) want = false
        if (want != bOurs) tellB(want)
    }

    private val board = Board(c)
    private val search = EditText(c)
    /**
     * THE SEARCH'S CONTROLLER KEYBOARD (Chat's, as Bags' search has it) and its VOICE page (the user's pick 2026-11-16: "Professions search
     * (which gets controller A and X)"): A on the search box opens the keys, X the voice page; the words replace the search and the list
     * filters as they come. While it is up the add-on keeps B the room's (Professions.lua p24, ctl kbd), so B closes it, never the game's
     * window; the presses come from the app's own reader ([onPadKey]); Start is its Search key ([ownsStart]).
     */
    private val kb = ChatKeyboard(c, swap = false, voice = true).apply { visibility = View.GONE; sendWord = "Search"; voiceAppend = false; voiceMax = 64 }
    private var kbOpen = false
    /** it opened over a craft (or right after a Create): the add-on was told it is the keyboard, and is told again when it closes */
    private var kbOver = false
    private var kbClosedAt = -1_000_000L
    /** when the last Create / Create All went out: the craft's document may still be on its way */
    private var madeAt = -1_000_000L
    /** the keys the keyboard took from the app's own reader, whose copies the add-on relays a round trip later: each copy is dropped, also
     *  when the keyboard is gone by then (the press that closed it is not the room's) */
    private val owed = ArrayList<Pair<String, Long>>()
    private var micHit: RectF? = null

    init {
        addView(board, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        search.apply {
            // issue 752: quiet, a dark field with a thin line and the kit's glass
            background = UiKit.background { cv, r ->
                val b = RectF(r.left + 1f, r.top + 1f, r.right - 1f, r.bottom - 1f)
                QUIET.style = Paint.Style.FILL; QUIET.color = Color.argb(120, 0, 0, 0); cv.drawRoundRect(b, 8f, 8f, QUIET)
                QUIET.style = Paint.Style.STROKE; QUIET.strokeWidth = 2f; QUIET.color = Theme.bronzeDim; cv.drawRoundRect(b, 8f, 8f, QUIET)
                UiKit.tex("search_glass")?.let { QUIET.color = Color.BLACK; QUIET.alpha = 170
                    cv.drawBitmap(it, null, RectF(r.left + 17f, r.centerY() - 15f, r.left + 47f, r.centerY() + 15f), QUIET) }
            }
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f)
            ThemeLive.fg(this, Tok.TEXT); ThemeLive.hint(this, Tok.DIM)
            UiKit.asBody(this)
            setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
            // not the full-screen keyboard Android gives a wide screen: the list must stay in view while it filters (seen on the emulator)
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            gravity = Gravity.CENTER_VERTICAL
            setPadding(60, 0, 20, 0)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { searched(); board.invalidate() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            })
            setOnEditorActionListener { v, _, _ ->
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus(); true
            }
        }
        // the page is drawn RoomTabRow.DY lower (the tabs on top): the box at the page's right, 82, beside the filter
        addView(search, LayoutParams(340, 56, Gravity.TOP or Gravity.END).apply { rightMargin = 104; topMargin = 82 + RoomTabRow.DY.toInt() })
        search.visibility = GONE
        addView(kb, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        kb.text = { search.text?.toString() ?: "" }
        kb.onText = { t -> search.setText(t); search.setSelection(t.length) }
        kb.onSend = { closeKb() }
        kb.onClose = { closeKb() }
        // feat/text-input: a finger on the box places the caret; the strip's best picks are the open book's recipe names
        kb.bindEdit(search)
        kb.phrases = { ProfessionsStore.book(viewed)?.recipes?.map { it.name } ?: emptyList() }
        kb.spaceAfterPick = false
    }

    /** A (or X: [voice]) on the search box: the keyboard along the bottom, the add-on told (B the room's); never in a fight */
    private fun openKb(voice: Boolean) {
        val book = ProfessionsStore.book(viewed) ?: return
        val ov = ProfessionsStore.overview
        if (ov?.combat == true) { message = "After the fight"; messageAt = SystemClock.uptimeMillis(); board.postInvalidateDelayed(MESSAGE_MS + 50); return }
        if (!kbOpen) {
            pickNow()
            if (level == 3 || filterOpen) toLevel(minOf(level, 2), Fk.Search)    // the box is on the list's page
            // B the room's: told already by an open category, except over a running craft (B is its cancel until the add-on hears this)
            kbOver = ov?.busy != null || SystemClock.uptimeMillis() - madeAt < MADE_MS
            if (!bOurs || kbOver) tellB(true, typing = true)
            if (lists(book).short) focus = Fk.Search
            kbOpen = true; bOurs = true
            search.clearFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken, 0)
            kb.open(selectAll = true); kb.visibility = VISIBLE          // feat/text-input: opened again, its words selected
        }
        if (voice) kb.startVoice(fromKeys = false)
        board.invalidate(); invalidate()
    }

    /** the keyboard goes (its Search / B / the room left): the add-on gives B back to the game's close */
    private fun closeKb() {
        if (!kbOpen) return
        kbOpen = false; kbRepeat = null; removeCallbacks(kbTick)
        kbClosedAt = SystemClock.uptimeMillis()
        kb.stopVoice(restore = false)
        kb.visibility = GONE
        val ov = ProfessionsStore.overview
        val over = kbOver || ov?.busy != null; kbOver = false
        // over a running craft: B its cancel again (with a category open add-on p34 is told so, or B were the game's close at the craft's
        // end); anywhere else B stays the room's if a category is open, else it is the game's again
        if (over && ov != null && !ov.combat && (!bWanted(ov) || ov.stopsInLevels || ov.busy != null)) tellB(bWanted(ov) && ov.stopsInLevels)
        else syncTipB()
        board.invalidate(); invalidate()
    }

    /** p31: the room left or hidden: the card shut, B the game's again (a `free` resets it in the add-on as well) */
    private fun tipGone() {
        if (tipKey() != null) tipShut = focus
        if (bOurs && !kbOpen) tellB(false)
        bOurs = false
    }

    /** Start is the keyboard's Search while it is up (Home asks before the pause wheel takes Start, and after [onPadKey] had the press: the
     *  Start that just closed the keyboard is still its own) */
    fun ownsStart(): Boolean = isShown && (kbOpen || owed.lastOrNull()?.let { it.first == "PADFORWARD" && SystemClock.uptimeMillis() - it.second < B_AFTER_KB_MS } == true)

    private var kbRepeat: String? = null
    private val kbTick = object : Runnable {
        override fun run() { val k = kbRepeat ?: return; kb.press(k); postDelayed(this, KB_REPEAT_MS) }
    }

    /** a controller key from the app's own reader (the host's unclaimed route), only while the keyboard is up */
    fun onPadKey(k: String, down: Boolean) {
        if (!kbOpen || !isShown) return
        val dpad = k == "PADDUP" || k == "PADDDOWN" || k == "PADDLEFT" || k == "PADDRIGHT"
        if (!down) { if (kbRepeat == k) { kbRepeat = null; removeCallbacks(kbTick) }; return }
        val now = SystemClock.uptimeMillis()
        owed.removeAll { now - it.second > OWED_MS }; owed.add(k to now)
        kb.press(k)
        if (dpad && kbOpen) { kbRepeat = k; removeCallbacks(kbTick); postDelayed(kbTick, KB_REPEAT_FIRST_MS) }
    }

    /** the search box under the cursor: the gold box over the box itself, A with the keyboard and X with the microphone (on top) */
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        micHit = null
        boxLit = boxLights()
        if (!boxLit) return
        val r = RectF(search.left.toFloat(), search.top.toFloat(), search.right.toFloat(), search.bottom.toFloat())
        UiKit.focus(c, r)
        micHit = VoiceUi.boxGlyphs(c, r.right - 14f, r.centerY(), 40f, VoiceUi.micShown(context)).mic
    }

    /** the gold box is this view's own drawing, and the cursor's moves redraw only the board under it (a child's invalidate does not run
     *  this view's drawing again): the board compares after each drawing and asks for it ([Board.settled]) */
    private fun boxLights() = !kbOpen && !board.sliding && search.visibility == VISIBLE && ProfessionsStore.overview?.held == true && focus == Fk.Search
    private var boxLit = false

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        // the filter's menu closes on a touch anywhere else, also on the search box, which is no part of the board
        if (e.actionMasked == MotionEvent.ACTION_DOWN && filterOpen && search.visibility == VISIBLE
            && e.x >= search.left && e.x < search.right && e.y >= search.top && e.y < search.bottom) { shutFilter(); return true }
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !kbOpen && micHit?.contains(e.x, e.y) == true) { openKb(voice = true); return true }
        return super.dispatchTouchEvent(e)
    }

    // ------------------------------------------------------------ fed by MainActivity

    /** the store changed (a prof / profrec document, the bags); redraw, and keep the addon's selection in step */
    fun refresh() {
        val ov = ProfessionsStore.overview
        if (ov?.held == true && !heldSeen) { heldSeen = true; Log.i(TAG, "held: the room has the controller") }
        else if (ov?.held != true) heldSeen = false
        if (bookPendingAt != 0L && ov?.held == true) sendBook()            // held after a retry (another room let go)
        if (opening != 0 && (ov?.open == opening || SystemClock.uptimeMillis() - openingAt > OPEN_WAIT)) opening = 0
        if (ov?.busy == null && pendingTap != 0L && SystemClock.uptimeMillis() - pendingTap > 800) pendingTap = 0L
        // the add-on has the choice (its `sel` moved to it), or it never answered
        if (selWait != 0 && ((ov?.sel == selWait && selBefore != selWait) || SystemClock.uptimeMillis() - selWaitAt >= SEL_WAIT)) selWait = 0
        syncSelection()
        layoutSearch()
        if (level >= 2) rest()                                              // (LevelSmith's next step under the cursor)
        ov?.open?.let { id -> ProfessionsStore.book(id)?.let { b ->
            val line = M.tipLog(b)
            if (tipLogged[id] != line) { tipLogged[id] = line; Log.i(TAG, line) }
        } }
        syncTipB()
        shopSync()
        board.invalidate()
    }

    /** the addon's answer to a tap: a refusal (its reason, or the game's red text) shows 3 s at the foot; [live] = a current one (never
     *  a replayed backlog line: #541's pick hand-over only then) */
    fun onAck(msg: org.json.JSONObject, live: Boolean = true) {
        val op = msg.optString("op")
        if (op in listOf("make", "all", "track", "untrack", "ench")) pendingTap = 0L
        if (op == "select" && msg.optInt("id") == selWait) selWait = 0
        if (op == "nokbd") bGivenAt = 0L                                  // B is the game's from here on
        // #541: the enchant was cast and the game asks for its item: its pick in the Bags room
        if (live && op == "ench" && msg.optBoolean("ok") && msg.optBoolean("pick")) { leaveForPick = true; if (!onPickItem()) leaveForPick = false }
        // p29 FULL BAGS BEFORE A CRAFT: Make Space ended (`space`): "room" / "back" / "fight" = the recipe with Create under the cursor
        // (the craft is NEVER cast for the player: one hardware press per protected cast - their next A crafts); "de" = the Disenchant
        // grid first, then back here to ask again
        if (op == "space") {
            val res = msg.optString("res")
            if (live && res == "de") { leaveForPick = true; spaceAfter = true; if (!onDisenchant()) { leaveForPick = false; spaceAfter = false } }
            else if (res.isNotEmpty() && viewed != 0) {
                if (level < 2 && chosen[viewed] != null) toLevel(3, Fk.Create) else { pickNow(); focus = Fk.Create }
            }
        }
        if (live && spaceAfter && op == "page" && msg.optBoolean("ok")) { spaceAfter = false; send(M.spaceTap(ProfessionsStore.overview)) }
        if (op == "open") { openAnsweredAt = SystemClock.uptimeMillis(); if (!msg.optBoolean("ok")) opening = 0 }
        if (op == "close") closingAt = 0L
        if (op == "guide") {                                         // p32: LevelSmith answered (a refusal shows at the foot, below)
            guideKey = null
            // another recipe picked: its guide came just before this answer, so the count box starts at what the step needs of it
            val book = ProfessionsStore.book(viewed)
            val g = book?.let { guideOf(it) }
            if (g != null && msg.optString("key").startsWith("opt:") && !g.grey && g.crafts > 0)
                M.guideRecipe(g, book)?.takeIf { it.id == chosen[book.id] }?.let { count[it.id] = minOf(g.crafts, M.MAKE_MAX) }
        }
        if (op == "gather") {                                        // p28: the tracking tap answered; a refusal shows in the header
            gathering = null
            if (!msg.optBoolean("ok")) { gatherWhy = msg.optString("why").takeIf { it.isNotEmpty() && it[0].code > 3 }; gatherWhyAt = SystemClock.uptimeMillis() }
        }
        // the addon's answer to the entry: "open now" (or held) -> the ONE book tap; `noopen` (queued behind another room, or a fight's
        // pending take) -> never open the window then (p19)
        if (live && (op == "book" || op == "page"))
            Log.i(TAG, "hold answer: $op ok=${msg.optBoolean("ok")} why=${msg.optString("why")} await=${msg.optBoolean("await")} noopen=${msg.optBoolean("noopen")}")
        if ((op == "book" || op == "page") && msg.optBoolean("noopen")) bookPendingAt = 0L
        else if ((op == "book" || op == "page") && msg.optBoolean("ok")) sendBook()
        // Make Space's own ends (B, the Disenchant button, a fight) are no refusal to show
        if (!msg.optBoolean("ok") && op != "select" && op != "blocked" && !(op == "space" && msg.optString("res").isNotEmpty())) {
            message = msg.optString("why").takeIf { it.isNotEmpty() && it[0].code > 3 }
            messageAt = SystemClock.uptimeMillis()
            board.postInvalidateDelayed(MESSAGE_MS + 50)
        }
        board.invalidate()
    }

    /** the game opened a profession: its page (MainActivity shows the room first) */
    fun showProfession(id: Int) {
        // right after the player entered, the game's window may open a profession BY ITSELF (on a reopen the camelot window casts
        // its tabs' spells: Home's rounds 2 and 3, 2026-09-30, came up on Skinning). The room stays on the book the player entered
        if (SystemClock.uptimeMillis() < quietUntil) return
        goTo(id)
    }


    // ------------------------------------------------------------ the pieces the page needs

    private fun profession(id: Int): M.Profession? = ProfessionsStore.overview?.list?.firstOrNull { it.id == id }
    private fun live(id: Int) = ProfessionsStore.isLive(id)

    private fun filter() = M.Filter(search.text?.toString() ?: "", onlyMakeable, onlySkillUp)
    private fun rail(book: M.Book): List<M.RailEntry> = lists(book).rail
    /** LevelSmith's guide for this page (its profession, this character), or null: the card, and the rail's Guide entry */
    private fun guideOf(book: M.Book): M.Guide? = M.guideFor(ProfessionsStore.guide, profession(book.id), ProfessionsStore.who)
    /**
     * the entry shown: the one the player opened (kept per profession), else the chosen recipe's, else the first with recipes (M.railPick);
     * the search's hits while something is searched; a short book's one list
     */
    private fun railOf(book: M.Book, rail: List<M.RailEntry> = rail(book)): Int =
        if (lists(book).short) M.ALL else if (searching()) M.SEARCH
        else M.railPick(rail, railAt[book.id], book.recipe(chosen[book.id])?.let { entryOf(book, it) })

    /** the list: the shown entry's recipes; the Guide's are the ones its step can be done with */
    private fun rows(book: M.Book): List<M.Row> {
        val entry = railOf(book)
        val base: List<M.Row.Item> = if (entry == M.GUIDE) guideItems(book) else lists(book).items(entry)
        val id = (focus as? Fk.Rec)?.id?.takeIf { book.recipe(it) != null } ?: chosen[book.id] ?: 0
        if (level < 2 || id == 0) return base
        val at = base.indexOfFirst { it.recipe.id == id }
        if (at >= 0) { holdId = id; holdAt = at; return base }
        if (holdId != id && level < 3) return base
        val r = book.recipe(id) ?: return base
        return ArrayList<M.Row>(base).apply {
            add((if (holdId == id) holdAt else 0).coerceIn(0, size), M.Row.Item(r, M.canMake(r, ProfessionsStore.counts, live(book.id)), 0))
        }
    }
    private fun guideItems(book: M.Book): List<M.Row.Item> {
        val g = guideOf(book) ?: return emptyList()
        return (listOfNotNull(M.guideRecipe(g, book)) + g.opts.mapNotNull { book.recipe(it.rid) }).distinctBy { it.id }
            .map { M.Row.Item(it, M.canMake(it, ProfessionsStore.counts, live(book.id)), 0) }
    }

    /** the recipe the page is about: the one under the cursor (a moment later it is the chosen one, [rest]), else the chosen one while the
     *  list has it; an open recipe stays whatever the list does. Null = none: Create waits */
    private fun shownRecipe(book: M.Book, rows: List<M.Row>): M.Recipe? {
        if (level < 2) return null
        if (focus is Fk.Rec || focus == Fk.Guide) cursorRecipe(book)?.let { return book.recipe(it) }
        if (railOf(book) == M.GUIDE) return chosenRecipe(book)
        val r = book.recipe(chosen[book.id]) ?: return null
        return r.takeIf { level == 3 || rows.any { it is M.Row.Item && it.recipe === r } }
    }

    /** the chosen recipe; on the Guide with none chosen yet the step's own, its count at what the step still needs */
    private fun chosenRecipe(book: M.Book): M.Recipe? {
        book.recipe(chosen[book.id])?.let { return it }
        val g = guideOf(book)
        val gr = M.guideRecipe(g, book) ?: return null
        railAt[book.id] = M.GUIDE
        chosen[book.id] = gr.id
        if (g != null && !g.grey && g.crafts > 0 && count[gr.id] == null) count[gr.id] = minOf(g.crafts, M.MAKE_MAX)
        return gr
    }

    private fun goTo(id: Int) {
        if (viewed != id) { viewed = id; toTop() }
        layoutSearch()
        syncSelection()
        shopSync()
        syncTipB()
        board.invalidate()
    }

    private fun layoutSearch() {
        val show = viewed != 0 && ProfessionsStore.book(viewed) != null && level < 3      // on an open recipe: the glass over the list
        search.hint = ProfessionsStore.overview?.word("search", "Search") ?: "Search"
        search.visibility = if (show) VISIBLE else GONE
        if (!show) search.clearFocus()
    }

    // every tap behind GameInput's LIVE gate (refused while the log is only being replayed, or the game is not answering): the
    // lock, after a restart once tapped from backlog documents (2026-09-30); the geometry is still TapBridge's
    private fun send(t: M.Tap?): Boolean = t != null && (tapSink?.invoke(t) ?: GameInput.tap(context, ProfessionsStore.pad(), t.row, t.col))
    /** tests only (ProfessionsRailRoomTest): every tap the room sends, instead of the game; null in the app */
    var tapSink: ((M.Tap) -> Boolean)? = null

    /**
     * SELECTING a profession, the game's way (user ruling 2026-09-30): its tab, or its recipe button on the book. The room shows
     * its page, and when it is not the profession open in the game ONE tap on its secure cell casts its spell (the game's tab and
     * button do exactly that). Never a second cast while one is in flight: a cast of the open profession would close it.
     * 0 = the book (the game's Overview tab): no game action.
     */
    /**
     * p28 GATHERING TRACKING (issue 87's follow-up): a tracking button (Find Herbs, Find Minerals...) pressed - ONE tap to the opposite of
     * what the game shows, on that state's own cell (never a toggle); one in flight at a time; in a fight nothing is sent ("After the
     * fight", as the room's search keyboard says). The add-on's refusal shows by the button (gatherNote).
     */
    private fun gatherPress(p: M.Profession, i: Int, b: M.Btn) {
        val ov = ProfessionsStore.overview
        val now = SystemClock.uptimeMillis()
        if (ov?.combat == true) {
            gatherWhy = "After the fight"; gatherWhyAt = now; board.postInvalidateDelayed(MESSAGE_MS + 50); board.invalidate(); return
        }
        val key = Fk.Btn(p.id, i)
        if (gathering == key && now - gatheringAt < GATHER_WAIT) return
        if (send(M.gatherTap(ov, b, !b.on))) { gathering = key; gatheringAt = now; board.postInvalidateDelayed(GATHER_WAIT + 50) }
        board.invalidate()
    }

    /** Forget's two presses: the first asks (3 s), the second sends the add-on's forget tap */
    private fun forgetPress(p: M.Profession) {
        val now = SystemClock.uptimeMillis()
        if (forgetAsk == p.id && now - forgetAskAt < FORGET_ASK_MS) {
            forgetAsk = 0
            send(M.forgetTap(ProfessionsStore.overview, p))
        } else {
            forgetAsk = p.id; forgetAskAt = now
            board.postInvalidateDelayed(FORGET_ASK_MS + 50)
        }
        board.invalidate()
    }

    private fun select(id: Int) {
        goTo(id)
        if (id == 0) return
        val t = M.openTap(ProfessionsStore.overview, profession(id)) ?: return
        val now = SystemClock.uptimeMillis()
        if (opening == id && now - openingAt < OPEN_WAIT) return
        if (send(t)) {
            opening = id; openingAt = now; board.postInvalidateDelayed(OPEN_WAIT + 50)
            // not answered within a moment: the tap was lost on its way (user's answer, 2026-09-30): ONE more, never a third
            board.postDelayed({
                if (!isShown || viewed != id || opening != id) return@postDelayed
                send(M.retryOpen(ProfessionsStore.overview, profession(id), openAnsweredAt >= now))
            }, OPEN_RETRY)
        }
    }

    /**
     * LEVELSMITH'S PICK (add-on LevelSmith_DSForever, `{"type":"lspick"}`; PR 668 by LevelSmith's author): the player clicked a recipe
     * in LevelSmith on the top screen. On the Thor the recipe that gets crafted is the one chosen here (Create acts on it), so the room
     * chooses it too: the open profession's page (else the page shown), that recipe chosen (by id, else by name), its category shown,
     * the list scrolled to it. Nothing is crafted.
     * feat/levelsmith-hide: LevelSmith's window is hidden on the top screen now (Hub hub98), so this comes only from its /ls open or
     * its key binding; harmless as before (a choice, never a craft). The Guide tab picking its own step's recipe stays on the tab.
     */
    fun pickFromLevelSmith(rid: Int, name: String?, need: Int? = null) {
        val id = ProfessionsStore.overview?.open?.takeIf { it != 0 } ?: viewed
        if (id == 0) return
        val book = ProfessionsStore.book(id) ?: return
        val r = book.recipe(rid) ?: name?.let { n -> book.recipes.firstOrNull { it.name.equals(n, ignoreCase = true) } } ?: return
        if (viewed != id) goTo(id)
        if (need != null && need > 0) count[r.id] = minOf(need, M.MAKE_MAX)
        // the Guide's own step stays on the Guide; any other opens in its category
        if (railOf(book) != M.GUIDE || M.guideRecipe(guideOf(book), book)?.id != r.id) showRecipe(book, r.id)
        openAt(book, r.id)
    }

    /** recipe [rid] opened from outside the list (LevelSmith, the tracker): chosen, its page shown, the list at it */
    private fun openAt(book: M.Book, rid: Int) {
        cancelPick()
        chosen[book.id] = rid
        level = maxOf(level, 2)
        toLevel(3, Fk.Rec(rid))
        lastIn[book.id to railOf(book)] = rid
    }

    /**
     * the entry shown is recipe [rid]'s own, and the list has it: a search is ended, a filter that hides it is cleared
     */
    private fun showRecipe(book: M.Book, rid: Int) {
        val r = book.recipe(rid) ?: return
        if (searching()) { quietly(""); searchFrom = 0 }
        if (onlyMakeable || onlySkillUp) {
            if (lists(book).items(entryOf(book, r)).none { it.recipe.id == rid }) { onlyMakeable = false; onlySkillUp = false }
        }
        railAt[book.id] = entryOf(book, r); holdId = 0; listScroll = 0f; lastRow = null
    }

    /** the no-action tap that makes the addon select the recipe on screen; at most one every 2 s per recipe */
    private fun syncSelection() {
        if (!isShown || viewed == 0 || level < 2 || pendingPick != 0) return       // nothing is open, or the cursor is still moving
        val ov = ProfessionsStore.overview ?: return
        val book = ProfessionsStore.book(viewed) ?: return
        val r = shownRecipe(book, rows(book)) ?: return
        if (r.id != chosen[book.id]) return
        // another recipe's tap is still on its way: this one's follows it even when the add-on still says this one
        val t = M.selectTap(ov, book, r, again = selWait != 0 && selWait != r.id) ?: return
        val now = SystemClock.uptimeMillis()
        if (selSentFor == r.id && now - selSentAt < 2000) return
        if (send(t)) { selSentFor = r.id; selSentAt = now; selWait = r.id; selWaitAt = now; selBefore = ov.sel }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        // Android's microphone question (the voice page's Allow) hides the whole window until it closes: the search keyboard and its
        // voice page stay for the answer (as Chat's board does), never closed as a room left
        if (visibility != VISIBLE && kb.voiceAsking) { padNow.setActive(isShown); return }
        // BottomSync round 2: a park or a return flips the whole window (a minimize, the lid) - no room left: the filter list and the
        // search keyboard stay as they were (the press feedback still follows what shows)
        if (BottomSync.flipping) { padNow.setActive(isShown); return }
        hidden = visibility != VISIBLE
        if (!hidden) refresh() else { pickNow(); early.clear(); filterOpen = false; search.clearFocus(); closeKb(); tipGone() }
        padNow.setActive(isShown)
    }

    /** b117 (the user on b116: "the button push is delayed a moment after I push it"): [onPad] runs on the game's document, a
     *  round trip after the press. The app's own controller reader (PadHub, via Spells' PressFeedback) shows A / X / Y's button
     *  DOWN in the press's own frame; the drawing only, what the press does still comes from the document */
    private val padNow: PressFeedback by lazy {
        PressFeedback(board).apply {
            padTarget = { k ->
                if (ProfessionsStore.overview?.held != true) null
                else when (k) {
                    "PAD1" -> focus?.takeIf { f -> board.nav.any { it.key == f && it.act != null } }
                    "PAD3" -> if (!(focus == Fk.Search && VoiceUi.micShown(context)) && viewed != 0 && xMakes() && board.nav.any { it.key == Fk.Create && it.act != null }) Fk.Create else null
                    "PAD4" -> if (viewed != 0 && board.nav.any { it.key == Fk.Track && it.act != null }) Fk.Track else null
                    else -> null
                }
            }
        }
    }

    // ------------------------------------------------------------ the drawing and the touches
    private inner class Board(c: Context) : View(c) {

        /** [key] = the button the touch presses, for its pushed-in look (none on rows, tabs, the filter) */
        private inner class Hit(val r: RectF, val key: Fk? = null, val act: () -> Unit)
        private val hits = ArrayList<Hit>()

        // ---- PRESS FEEDBACK (the user, 2026-10-07: "Popups working, all other context buttons should have similar feedback"):
        // Interact's PressLook on the room's buttons (the book's live spell buttons, Create All, Create, Track). A finger shows its
        // button DOWN while on it and PRESS_MIN_MS after it lifts; A / X / Y show the button they perform DOWN at once (onPad), never
        // waiting for the game's document. Only the drawing changes: what a press does is untouched.
        private var fingerKey: Fk? = null
        private var pressKey: Fk? = null; private var pressUntil = 0L
        fun isDown(k: Fk) = fingerKey == k || (pressKey == k && SystemClock.uptimeMillis() < pressUntil) || padNow.isDown(k)
        fun flash(k: Fk?) {
            if (k == null) return
            pressKey = k; pressUntil = SystemClock.uptimeMillis() + PRESS_MIN_MS
            invalidate()
            postInvalidateDelayed(PRESS_MIN_MS + 10L)
        }
        /** every glow target of this frame, in the order drawn; [top] / [h] place a list row in the list's own space */
        inner class Nav(val key: Fk, val r: RectF, val act: (() -> Unit)?, val top: Float = 0f, val h: Float = 0f)
        val nav = ArrayList<Nav>()
        private fun nav(key: Fk, r: RectF, act: (() -> Unit)?, top: Float = 0f, h: Float = 0f) { nav.add(Nav(key, RectF(r), act, top, h)) }
        val listBox = RectF(); val railBox = RectF(); val detailBox = RectF()
        /** the open recipe's words (level 3) */
        val textBox = RectF()
        var listHeight = 0f; var detailHeight = 0f; private var railHeight = 0f

        // ---- the slide between two levels ([LevelSlide]); only on a hardware canvas and only while the system's animations are on
        private var slide: Any? = null
        private var slideFrom = 0                                 // the level the kept picture shows; 0 = none kept
        private var slideAt = 0L; private var slideUp = false; var sliding = false; private set
        /** the level changed and has not been drawn yet: the touch boxes and the cursor's stops are gone until it is */
        var stale = false; private set
        /** the next drawing brings the cursor into view */
        var seek = false

        fun fresh() { hits.clear(); nav.clear(); stale = true; seek = true; fingerKey = null }
        /** the page as it stands, kept for the slide; called before the level changes to [next] */
        fun snap(next: Int) {
            endSlide(); slideFrom = 0
            if (android.os.Build.VERSION.SDK_INT < 29 || stale || !isHardwareAccelerated || !isShown || width <= 0 || height <= 0 || kbOpen ||
                !android.animation.ValueAnimator.areAnimatorsEnabled()) return
            if (next == level) return
            slideFrom = level
            val s = (slide as? LevelSlide) ?: LevelSlide().also { slide = it }
            s.before(level > next, width, height) { paint(it); searchBox(it) }
        }
        fun endSlide() { if (sliding) { slides(false); invalidate() } }
        /** the search box is a view of its own over the pages: while they slide it goes with the page it belongs to (it is in the kept
         *  pictures, [searchBox]), or it would stand still over the recipe sliding under it */
        private fun slides(on: Boolean) { sliding = on; search.alpha = if (on) 0f else 1f }
        private fun searchBox(c: Canvas) {
            if (search.visibility != VISIBLE || search.width <= 0) return
            c.save(); c.translate(search.left - left - search.scrollX.toFloat(), search.top - top - search.scrollY.toFloat())
            search.draw(c)
            c.restore()
        }

        override fun onDraw(c: Canvas) {
            if (slideFrom != 0) startSlide()
            if (sliding && android.os.Build.VERSION.SDK_INT >= 29) {
                val k = (SystemClock.uptimeMillis() - slideAt) / SLIDE_MS
                if (k < 1f && c.isHardwareAccelerated) {
                    val e = 1f - (1f - k) * (1f - k)
                    (slide as LevelSlide).draw(c, if (slideUp) e else 1f - e)
                    postInvalidateOnAnimation()
                    return
                }
                slides(false)
            }
            settled(c)
        }

        private fun startSlide() {
            val from = slideFrom; slideFrom = 0
            if (android.os.Build.VERSION.SDK_INT < 29 || from == level || viewed == 0 || from + level < 3) return
            val s = slide as? LevelSlide ?: return
            slideUp = level > from
            val top = maxOf(from, level)
            s.after(slideUp, if (top == 3) LV_RECS else slimWidth(), if (top == 3) slimWidth() else 0f, 62f + RoomTabRow.DY) { settled(it); searchBox(it) }
            slideAt = SystemClock.uptimeMillis(); slides(true)
        }
        private fun slimWidth() = ProfessionsStore.book(viewed)?.let { if (lists(it).short) 0f else LV_CATS } ?: 0f

        /** the page drawn with the cursor in view, and the presses that waited for it */
        private fun settled(c: Canvas) {
            paint(c)
            if (seek) {
                seek = false
                val a = listScroll; val b = railScroll
                keepInView()
                if (a != listScroll || b != railScroll) paint(c)
            }
            stale = false
            if (boxLights() != boxLit) this@ProfessionsView.post { this@ProfessionsView.invalidate() }
            if (early.isNotEmpty()) post { if (!stale) { val l = early.toList(); early.clear(); for (k in l) pressed(k) } }
        }

        private fun paint(c: Canvas) {
            hits.clear(); nav.clear()
            val w = width.toFloat(); val h = height.toFloat()
            c.drawColor(Theme.ink)
            val ov = ProfessionsStore.overview
            val prof = if (viewed != 0) profession(viewed) else null
            if (viewed != 0 && prof == null) { viewed = 0; level = 1; cancelPick(); tipSync.post { layoutSearch(); syncTipB() } }   // unlearned since: back to the book
            val book = if (viewed != 0) ProfessionsStore.book(viewed) else null
            val title = if (viewed == 0) ov?.word("title", "Professions") ?: "Professions" else prof?.name ?: ""
            val note = if (viewed != 0) M.seenAgo(System.currentTimeMillis(), ProfessionsStore.seenAt(viewed), live(viewed)) else null
            UiKit.header(c, w, title, note)
            if (viewed == 0) gatherNote(c, ov, title, w)
            // THE TABS ON TOP (the user, 2026-11-25: "On all of the rooms that have the tabs on the right side we need to move the test
            // to the top and make them so that L and R shift the tabs left and right"): one row under the header (RoomTabRow), drawn
            // before the page (its top edge covers their feet); the page under it the whole width, drawn RoomTabRow.DY lower
            val ids = M.tabOrder(ov)
            tabRow.draw(c, w, ids.map { tabIcon(it) }, ids.indexOf(viewed).coerceAtLeast(0),
                (focus as? Fk.Tab)?.takeIf { ov?.held == true }?.let { f -> ids.indexOf(f.id).takeIf { it >= 0 } })
            c.save(); c.translate(0f, RoomTabRow.DY)
            val ph = h - RoomTabRow.DY
            val right = w
            if (viewed != 0) stone(c, right, ph) else UiKit.professionGround(c, RectF(0f, 62f, right, ph), page = false)
            drawTabs(ids, w)
            if (viewed == 0) drawBook(c, ov, right, ph)
            else if (prof != null) drawPage(c, ov, prof, book, right, ph)
            if (message != null && SystemClock.uptimeMillis() - messageAt > MESSAGE_MS) message = null
            drawGlow(c, ov)
            drawTipCard(c)
            c.restore()
            // the row was drawn before the glow came to rest: a cursor that moved onto / off a tab is lit on the next frame
            val lit = (focus as? Fk.Tab)?.takeIf { ov?.held == true }?.let { f -> ids.indexOf(f.id).takeIf { it >= 0 } }
            if (lit != tabRow.cursorDrawn) postInvalidateOnAnimation()
        }

        private val tabRow = RoomTabRow(this)

        /**
         * The glow round what the controller is on (SPEC 5), only while the room holds the controller. It is THERE from the start,
         * on what is selected (the user, 2026-09-30: "I hate that in the other menus I have to ress buttons a few times to make the
         * cursor appear, it should already be there"): no press is needed to show it.
         */
        private fun drawGlow(c: Canvas, ov: M.Overview?) {
            if (ov?.held != true) return
            if (focus == null || nav.none { it.key == focus }) {
                // the shopping list opened / closed under the cursor: it stays at that place, in view (seen on the next frame)
                val at = shopFocus(focus)
                focus = at ?: startTarget()
                if (focus is Fk.Rec || at != null) lastRow = focus
                keepInView()
                rest()
                if (focus != null) postInvalidateOnAnimation()
            }
            val f = focus ?: return
            val n = nav.firstOrNull { it.key == f } ?: return
            when (f) {
                is Fk.Btn -> {}                                        // professionButton(chosen) draws the game's own glow
                is Fk.Tab -> {}                                        // LATER 19: the tab draws its own cursor (sideTab cursor)
                is Fk.Rec, Fk.Guide, Fk.GuideMats, Fk.GuideTrain, Fk.GuideTrack, is Fk.GuideKey -> { c.save(); c.clipRect(listBox); UiKit.focus(c, n.r); c.restore() }
                is Fk.Cat -> { c.save(); c.clipRect(railBox); UiKit.focus(c, n.r); c.restore() }
                // over the search box itself (dispatchDraw); on an open recipe the glass is the board's own
                Fk.Search -> if (level == 3) UiKit.focus(c, n.r)
                else -> UiKit.focus(c, n.r)
            }
        }

        // ---- the tabs, in the row on top (drawn by [tabRow] before the page): the book, then every profession with a crafting page
        // (SPEC 2). Their boxes in the page's coordinates
        @Suppress("UNUSED_PARAMETER")
        private fun drawTabs(ids: List<Int>, w: Float) {
            for ((i, id) in ids.withIndex()) {
                val r = tabRow.pageBox(i) ?: continue
                hits.add(Hit(RectF(r.left - 4f, r.top, r.right + 4f, r.bottom)) { select(id) })
                nav(Fk.Tab(id), RectF(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - RoomTabRow.FEET), { select(id); focus = Fk.Tab(id) })
            }
        }

        private fun tabIcon(id: Int): Bitmap? = if (id == 0) UiKit.tex("prof_overview") else Icons.get(profession(id)?.icon)

        // ---- the book (SPEC 3)
        private fun drawBook(c: Canvas, ov: M.Overview?, right: Float, h: Float) {
            val byPos = ov?.cards?.associateBy { it.pos } ?: emptyMap()
            var y = 80f
            for (pos in 1..2) {
                val r = RectF(16f, y, right - 16f, y + 214f)
                val p = byPos[pos]
                if (p == null) emptyCard(c, r, false, ov, pos) else mainCard(c, r, p)
                y += 228f
            }
            val cw = (right - 32f - 28f) / 3f
            for ((i, pos) in listOf(5, 4, 3).withIndex()) {              // the game's book: Cooking, Fishing, First Aid
                val r = RectF(16f + i * (cw + 14f), y, 16f + i * (cw + 14f) + cw, h - 14f)
                val p = byPos[pos]
                if (p == null) emptyCard(c, r, true, ov, pos) else smallCard(c, r, p)
            }
        }

        private fun skillLabel(rank: Int, max: Int, mod: Int) = if (mod != 0) "$rank (+$mod) / $max" else "$rank / $max"
        private fun fill(rank: Int, max: Int) = if (max > 0) rank / max.toFloat() else 0f

        private fun noteOf(p: M.Profession): Pair<String, Int> = when (val n = M.cardRecipes(p, ProfessionsStore.book(p.id))) {
            is M.CardRecipes.Count -> when (n.n) { 0 -> "No recipes learned" to Theme.dim; 1 -> "1 recipe" to Theme.text; else -> "${n.n} recipes" to Theme.text }
            M.CardRecipes.None -> "No recipes" to Theme.dim
            M.CardRecipes.Unseen -> "Not seen yet" to Theme.dim
        }

        private fun mainCard(c: Canvas, r: RectF, p: M.Profession) {
            UiKit.professionCard(c, r, p.id)
            val bar = RectF(r.right - 560f, r.top + 28f, r.right - 40f, r.top + 74f)
            val pt = fitted(p.name, UiKit.titlePaint(46f), bar.left - 24f - (r.left + 28f), 36f)
            c.drawText(Tr.t(p.name), r.left + 28f, r.top + 50f - (pt.ascent() + pt.descent()) / 2f, pt)
            UiKit.skillBar(c, bar, fill(p.rank, p.max), skillLabel(p.rank, p.max, p.mod))
            val (note, colour) = noteOf(p)
            val pn = UiKit.bodyPaint(26f, colour).apply { textAlign = Paint.Align.RIGHT }
            c.drawText(Tr.t(note), r.right - 40f, r.top + 148f - (pn.ascent() + pn.descent()) / 2f, pn)
            for ((i, b) in p.btn.withIndex()) {
                spellButton(c, RectF(r.left + 20f + i * 330f, r.top + 92f, r.left + 20f + i * 330f + 316f, r.top + 203f), p, i, b)
            }
            forgetButton(c, RectF(r.right - 400f, r.top + 88f, r.right - 40f, r.top + 132f), p)
        }

        /**
         * FORGET (add-on p23; the user, 2026-11-09): the game's own book has an Unlearn button on each MAIN card only. The first press
         * turns it red, "Tap again to forget"; a second within [FORGET_ASK_MS] forgets the profession (the add-on calls the game's own
         * C_SkillInfo.AbandonSkill). It cannot be undone. Absent when the add-on has no key for it.
         */
        private fun forgetButton(c: Canvas, box: RectF, p: M.Profession) {
            val ov = ProfessionsStore.overview
            if (M.forgetTap(ov, p) == null) return
            val now = SystemClock.uptimeMillis()
            val asking = forgetAsk == p.id && now - forgetAskAt < FORGET_ASK_MS
            val key = Fk.Forget(p.id)
            val label = if (asking) "Tap again to forget" else "Forget"
            UiKit.button(c, box, Tr.t(label), if (isDown(key)) UiKit.Button.DOWN else UiKit.Button.UP, textSize = 26f)
            if (asking) c.drawRoundRect(box, 10f, 10f, FORGET_RED)
            if (ov?.held == true && focus == key) UiKit.focus(c, box)
            hits.add(Hit(RectF(box), key) { forgetPress(p) })
            nav(key, box, { forgetPress(p) })
        }

        private fun smallCard(c: Canvas, r: RectF, p: M.Profession) {
            UiKit.professionCard(c, r, p.id, small = true)
            val two = p.btn.size >= 2
            // TIGHT (the tabs on top took RoomTabRow.DY of the page, the small cards are 297 px, not 385): a card with two buttons (Cooking
            // and its Basic Campfire) packs its name, bar and note closer and its buttons a little shorter (the game's 88 px icons still
            // clear each other), so nothing overlaps; one button fits as before
            val tight = two && r.height() < SMALL_TWO_H
            val pt = fitted(p.name, UiKit.titlePaint(if (tight) 32f else 36f), r.width() - 24f, 26f).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(p.name), r.centerX(), r.top + (if (tight) 30f else 44f) - (pt.ascent() + pt.descent()) / 2f, pt)
            val bar = if (tight) RectF(r.left + 30f, r.top + 52f, r.right - 30f, r.top + 86f) else RectF(r.left + 30f, r.top + 78f, r.right - 30f, r.top + 120f)
            UiKit.skillBar(c, bar, fill(p.rank, p.max), skillLabel(p.rank, p.max, p.mod), if (tight) 22f else 24f)
            val (note, colour) = noteOf(p)
            val pn = UiKit.bodyPaint(if (tight) 22f else 26f, colour).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(note), r.centerX(), r.top + (if (tight) 100f else if (two) 140f else 152f) - (pn.ascent() + pn.descent()) / 2f, pn)
            if (tight) {
                val bh = (r.bottom - 10f - (r.top + 112f) - 4f) / 2f
                spellButton(c, RectF(r.left + 14f, r.bottom - 10f - 2 * bh - 4f, r.right - 14f, r.bottom - 10f - bh - 4f), p, 0, p.btn[0])
                spellButton(c, RectF(r.left + 14f, r.bottom - 10f - bh, r.right - 14f, r.bottom - 10f), p, 1, p.btn[1])
                return
            }
            val low = RectF(r.left + 14f, r.bottom - 125f, r.right - 14f, r.bottom - 14f)
            if (two) {
                spellButton(c, RectF(r.left + 14f, r.bottom - 236f, r.right - 14f, r.bottom - 125f), p, 0, p.btn[0])
                spellButton(c, low, p, 1, p.btn[1])
            } else p.btn.firstOrNull()?.let { spellButton(c, low, p, 0, it) }
        }

        /** a small card with two buttons needs this much height for the roomy layout (the note at 140, two 111 px buttons) */
        private val SMALL_TWO_H = 388f

        /**
         * One of the game's spell buttons. LIVE = the one that opens the profession's recipes (the game's own cast, through the
         * secure cell): a touch or A selects the profession, as the game's button does. Every other button is INERT (the user's
         * "no spell casting" ruling): shown dim, no touch, the glow skips it - except, since add-on p28, a TRACKING button the
         * character has (Find Herbs, Find Minerals...): live, checked while the game tracks it, a touch or A switches it (gatherPress).
         */
        private fun spellButton(c: Canvas, box: RectF, p: M.Profession, i: Int, b: M.Btn) {
            val ov = ProfessionsStore.overview
            val opens = b.opens && p.craft
            // p28: a tracking button (Find Herbs, Find Minerals...) the character has switches the game's own tracking; checked while on
            val gather = !opens && M.gatherLive(ov, b)
            val live = opens || gather
            val key = Fk.Btn(p.id, i)
            val chosen = live && ov?.held == true && focus == key
            val pushed = live && isDown(key)
            val waiting = gather && gathering == key && SystemClock.uptimeMillis() - gatheringAt < GATHER_WAIT
            val down = live && ((opens && opening == p.id) || pushed || waiting)
            UiKit.pressed(c, box, pushed) {
                UiKit.professionButton(c, box, Icons.get(b.icon), b.name, inert = !live, chosen = chosen, down = down, on = gather && b.on)
            }
            if (!live) return
            val act = if (gather) ({ gatherPress(p, i, b) }) else ({ select(p.id) })
            hits.add(Hit(RectF(box), key, act))
            nav(key, box, act)
        }

        /**
         * p28: the book's note while a card has a live tracking button (issue 87: the dots show on the game's own minimap on the TOP
         * screen, never on our map), and the setting that shows that minimap - two terse lines in the header beside the title, over the
         * cards (a two-button card such as Mining has no room for them); the add-on's refusal of the last tracking tap in their place
         * for 3 s
         */
        private fun gatherNote(c: Canvas, ov: M.Overview?, title: String, w: Float) {
            if (ov?.cards?.none { p -> p.btn.any { M.gatherLive(ov, it) } } != false) return
            val now = SystemClock.uptimeMillis()
            val msg = gatherWhy?.takeIf { now - gatherWhyAt <= MESSAGE_MS }
            val x = 24f + UiKit.titlePaint(62f * 0.8f).measureText(Tr.t(title)) + 28f
            val pt = UiKit.bodyPaint(20f, if (msg != null) Theme.text else Theme.dim)
            val width = w - 24f - x
            val lines = if (msg != null) listOf(fit(msg, pt, width))
                else listOf(fit(M.GATHER_NOTE, pt, width), fit(M.GATHER_WHERE, pt, width))
            var y = if (lines.size == 1) 38f else 26f
            for (l in lines) { c.drawText(l, x, y, pt); y += 25f }
        }

        /**
         * A place without a profession: the plain card and the game's own words. A small one as the game fills it (camelot book
         * templates: the profession's name as the header, then its own line; UI Art's SPEC 3, 2026-09-30); no bar, no button.
         */
        private fun emptyCard(c: Canvas, r: RectF, small: Boolean, ov: M.Overview?, pos: Int) {
            UiKit.professionCard(c, r, 0, small)
            if (small) {
                val key = when (pos) { 3 -> "faid"; 4 -> "fish"; else -> "cook" }        // GetProfessions: 3 First Aid, 4 Fishing, 5 Cooking
                val name = ov?.str?.get(key + "Name") ?: return
                val pt = fitted(name, UiKit.titlePaint(36f), r.width() - 24f, 28f).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t(name), r.centerX(), r.top + 44f - (pt.ascent() + pt.descent()) / 2f, pt)
                val line = ov.str[key + "Missing"] ?: return
                val pl = UiKit.bodyPaint(22f, Theme.text).apply { textAlign = Paint.Align.CENTER }
                var y = r.top + 84f - pl.ascent()
                for (l in wrap(line, pl, r.width() - 56f, 8)) { c.drawText(Tr.t(l), r.centerX(), y, pl); y += pl.fontSpacing }
                return
            }
            val head = ov?.str?.get(if (pos == 1) "first" else "second") ?: return
            val line = ov?.str?.get("missing")
            val p = UiKit.bodyPaint(26f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(head), r.centerX(), r.centerY() - (if (line != null) 18f else 0f) - (p.ascent() + p.descent()) / 2f, p)
            if (line != null) c.drawText(Tr.t(fit(line, p, r.width() - 60f)), r.centerX(), r.centerY() + 18f - (p.ascent() + p.descent()) / 2f, p)
        }

        // ---- a crafting page (SPEC 4; issue 752: in three levels)
        private var slimCats = LV_CATS
        private val flat = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val shade = Paint()
        private val plateLit by lazy { Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = android.graphics.ColorMatrixColorFilter(
            android.graphics.ColorMatrix().apply { setScale(1.55f, 1.45f, 1.25f, 1f) }) } }

        private fun qualityEdge(q: Int?): Int = if (q != null && q >= 2) Theme.quality(q) else 0

        private fun drawPage(c: Canvas, ov: M.Overview?, prof: M.Profession, book: M.Book?, w: Float, h: Float) {
            val skill = M.pageSkill(prof, book, book != null && live(book.id))
            // in the header (the page is drawn RoomTabRow.DY lower: the bar stays where the header is)
            UiKit.skillBar(c, RectF(w - 430f, 10f - RoomTabRow.DY, w - 20f, 52f - RoomTabRow.DY), fill(skill.rank, skill.max),
                skillLabel(skill.rank, skill.max, skill.mod), 24f)
            val foot = h - 158f                     // SPEC 4 (UI Art 3ccc4af): the foot ends 35 px over the bar, clear of Home's raised button
            listBox.setEmpty(); railBox.setEmpty(); detailBox.setEmpty(); textBox.setEmpty()
            if (book == null) {
                level = 1
                UiKit.emptyState(c, RectF(0f, 62f, w, foot), Icons.get(prof.icon), "${prof.name}'s recipes show here", "once it is open in the game")
                drawFoot(c, ov, prof, null, null, w, foot, 0f, 2)
                return
            }
            val ls = lists(book)
            slimCats = if (ls.short) 0f else LV_CATS
            if (level < 2 && ls.short) level = 2
            val rows = if (level >= 2) rows(book) else emptyList()
            var recipe = if (level >= 2) shownRecipe(book, rows) else null
            if (level == 3 && recipe == null) { level = 2; tipSync.post { layoutSearch(); syncTipB() } }       // forgotten meanwhile
            val cur = railOf(book, ls.rail)
            when (level) {
                1 -> { drawEntries(c, book, ls, w, h); drawStrip(c, ov, prof, skill, w, h) }
                2 -> {
                    if (slimCats > 0f) drawSlimEntries(c, ls, cur, h, ov)
                    if (cur == M.GUIDE && ls.guide != null) drawGuidePage(c, book, ls.guide, recipe, slimCats, w, foot)
                    else drawRecipes(c, book, rows, ls.rail.firstOrNull { it.id == cur }, cur, recipe, w)
                    // (a Guide page's step chosen while it was drawn)
                    if (recipe == null) recipe = shownRecipe(book, rows)
                    drawFoot(c, ov, prof, book, recipe, w, foot, slimCats, 2)
                }
                else -> {
                    drawSlimRecipes(c, book, rows, ls.rail.firstOrNull { it.id == cur }, cur, recipe!!, h, ov)
                    drawRecipe(c, ov, book, recipe, LV_RECS, w, foot)
                    drawFoot(c, ov, prof, book, recipe, w, foot, LV_RECS, 3)
                }
            }
            if (level < 3) {
                nav(Fk.Search, RectF(w - 444f, 82f, w - 104f, 138f), { openKb(voice = false) })
                filterButton(c, w - 58f, 110f, 58f)
            }
            if (filterOpen) drawFilter(c, ov, book, w)
        }

        private fun filterButton(c: Canvas, x: Float, y: Float, size: Float) {
            UiKit.trackerButton(c, "filter", x, y, size, filterOpen || isDown(Fk.Filter))
            if (onlyMakeable || onlySkillUp) { flat.style = Paint.Style.FILL; flat.color = Theme.gold; c.drawCircle(x + size * 0.36f, y - size * 0.36f, 6f, flat) }
            val r = RectF(x - size / 2f, y - size / 2f, x + size / 2f, y + size / 2f)
            val act = { filterOpen = true; if (ProfessionsStore.overview?.held == true) focus = Fk.FilterRow(0); syncTipB(); invalidate() }
            hits.add(Hit(RectF(r.left - 12f, r.top - 14f, r.right + 12f, r.bottom + 14f), Fk.Filter, act))
            nav(Fk.Filter, r, act)
        }

        /** the page's stone, plain: without its carved band at the top (its own stone turned up) and without its fold */
        private val wide = RectF()
        private fun stone(c: Canvas, w: Float, h: Float) {
            wide.set(0f, 62f, w * 2.3f, h)
            c.save(); c.clipRect(0f, 62f, w, h)
            UiKit.professionGround(c, wide, page = true)
            c.clipRect(0f, 62f, w, 150f); c.scale(1f, -1f, 0f, 150f)
            UiKit.professionGround(c, wide, page = true)
            c.restore()
        }

        /** a column's left edge: a thin bronze line, and its shadow on the column it lies over */
        private fun edge(c: Canvas, x: Float, h: Float) {
            if (shade.shader == null) shade.shader = android.graphics.LinearGradient(0f, 0f, 26f, 0f, 0, Color.argb(150, 0, 0, 0), android.graphics.Shader.TileMode.CLAMP)
            c.save(); c.translate(x - 26f, 0f); c.drawRect(0f, 62f, 26f, h, shade); c.restore()
            UiKit.divider(c, x, 62f, x, h)
        }

        private fun glass(c: Canvas, cx: Float, cy: Float, size: Float) {
            UiKit.tex("search_glass")?.let { flat.color = Color.BLACK; flat.alpha = 190
                c.drawBitmap(it, null, RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f), flat) }
        }

        /** B leads back here: its glyph before a shrunken column's name. Not while B is the craft's cancel */
        private fun backHead(c: Canvas, label: String, room: Float, ov: M.Overview?) {
            var x = 14f
            if (ov?.held == true && ov.bstop != true) { UiKit.pad(c, "rev_b", 30f, 110f, 34f); x = 56f }
            UiKit.fitted(label, 23f, 18f, room - x, two = true).draw(c, x, 110f, Theme.gold)
        }

        /** an entry's picture: the first of its recipes (the game has none of its own); Enchanting's by what is enchanted */
        private fun entryIcon(ls: Lists, e: M.RailEntry): Bitmap? =
            (if (ls.book.id == ENCHANTING) ENCHANT_KIND[e.id]?.let { Icons.get(it) } else null) ?: Icons.get(ls.items(e.id).firstOrNull()?.recipe?.icon)

        // ---- LEVEL 1: the entries own the page
        private fun drawEntries(c: Canvas, book: M.Book, ls: Lists, w: Float, h: Float) {
            drawSwitch(c)
            railBox.set(0f, 150f, w, h - STRIP_H)
            val n = ls.rail.size; val cols = if (ls.skill) 1 else 2
            // whole rows of cards, never the thin line of a cut one under them
            if (!ls.skill) railBox.bottom = CAT_TOP + maxOf(1, ((railBox.bottom - CAT_TOP) / CAT_PITCH).toInt()) * CAT_PITCH
            val seen = railBox.bottom - CAT_TOP
            // by skill all of it fits: four groups, the Guide and "Other" at most
            val pitch = if (ls.skill) minOf(158f, seen / maxOf(n, 1)) else CAT_PITCH
            railHeight = ((n + cols - 1) / cols) * pitch
            railScroll = railScroll.coerceIn(0f, maxOf(0f, railHeight - seen))
            val cw = if (ls.skill) w - 48f else (w - 68f) / 2f
            c.save(); c.clipRect(railBox)
            for ((i, e) in ls.rail.withIndex()) {
                val x = 24f + (i % cols) * (cw + 20f); val top = (i / cols) * pitch
                val r = RectF(x, CAT_TOP + top - railScroll, x + cw, CAT_TOP + top - railScroll + pitch - 16f)
                val id = e.id
                val opens = e.count > 0 || id == M.FAVORITES || id == M.GUIDE
                val act = if (opens) ({ openEntry(book, id) }) else null
                nav(Fk.Cat(id), r, act, top, pitch)
                if (r.bottom < railBox.top || r.top > railBox.bottom) continue
                UiKit.listLine(c, r, false)
                when {
                    id == M.GUIDE && ls.guide != null -> guideCard(c, r, ls.guide, book)
                    ls.skill -> skillCard(c, r, ls, e)
                    else -> {
                        val ic = 76f; val ix = r.left + 18f
                        if (id == M.FAVORITES) UiKit.favStar(c, ix + ic / 2f, r.centerY(), ic * 0.86f, book.fav.isNotEmpty(), if (book.fav.isNotEmpty()) 255 else 110)
                        else UiKit.slot(c, entryIcon(ls, e), ix, r.centerY() - ic / 2f, ic)
                        val num = UiKit.fitted(e.count.toString(), 26f, 22f, 90f)
                        num.draw(c, r.right - 28f, r.centerY(), Theme.textDim, Paint.Align.RIGHT)
                        val tx = ix + ic + 24f
                        UiKit.fitted(e.name, 33f, 22f, r.right - 28f - num.width - 14f - tx, two = true).draw(c, tx, r.centerY(), Theme.text)
                    }
                }
                if (act != null) addHit(railBox, r, Fk.Cat(id), act)
            }
            c.restore()
            if (railHeight > seen + 4f)
                UiKit.scrollBar(c, RectF(w - 18f, CAT_TOP, w - 6f, railBox.bottom), railScroll / railHeight, minOf(1f, (railScroll + seen) / railHeight), bright = true)
        }

        /** "By type" and "By skill", the one shown in gold over a thin line; Y (or a tap on the other) turns it */
        private fun drawSwitch(c: Canvas) {
            var x = 32f
            for ((k, word) in SORTS.withIndex()) {
                val on = bySkill == (k == 1)
                val t = UiKit.fitted(word, 32f, 24f, 260f)
                t.draw(c, x, 110f, if (on) Theme.gold else Theme.textDim)
                if (on) { flat.style = Paint.Style.FILL; flat.color = Theme.gold; c.drawRect(x, 135f, x + t.width, 138f, flat) }
                else hits.add(Hit(RectF(x - 14f, 66f, x + t.width + 14f, 150f)) { turnSort() })
                x += t.width + 40f
            }
            if (ProfessionsStore.overview?.held == true) UiKit.pad(c, "rev_y", x + 8f, 110f, 34f)
        }

        /** a group by skill: its colour, what its recipes do for the skill in plain words, some of them (the useful longest first), how many */
        private fun skillCard(c: Canvas, r: RectF, ls: Lists, e: M.RailEntry) {
            val d = M.SKILL - e.id; val some = e.count > 0; val cy = r.centerY()
            flat.style = Paint.Style.FILL; flat.color = diffColour(d); flat.alpha = if (some) 255 else 90
            c.drawCircle(r.left + 54f, cy, 13f, flat)
            UiKit.fitted(e.count.toString(), 32f, 24f, 80f).draw(c, r.right - 32f, cy, Theme.textDim, Paint.Align.RIGHT)
            val s = minOf(68f, r.height() - 18f)
            if (some) {
                val items = ls.items(e.id); val n = minOf(items.size, 6)
                for (k in 0 until n) UiKit.slot(c, Icons.get(items[k].recipe.icon), r.right - 116f - (n - k) * 78f, cy - s / 2f, s)
            }
            val tx = r.left + 94f
            UiKit.fitted(e.name, 34f, 22f, r.right - 116f - 6 * 78f - 16f - tx, two = true).draw(c, tx, cy, if (!some) Theme.dim else if (d in 0..3) diffColour(d) else Theme.text)
        }

        /** LEVELSMITH'S STEP on the first page (its add-on's bridge, PR 668 by its author): what to craft next, what is missing for it */
        private fun guideCard(c: Canvas, r: RectF, g: M.Guide, book: M.Book) {
            guideMark.color = Theme.gold
            c.drawRect(r.left + 4f, r.top + 10f, r.left + 9f, r.bottom - 10f, guideMark)
            val lines = M.guideLines(g); val ic = minOf(76f, r.height() - 16f)
            UiKit.slot(c, M.guideRecipe(g, book)?.let { Icons.get(it.icon) }, r.left + 18f, r.centerY() - ic / 2f, ic)
            val tx = r.left + 18f + 76f + 24f; val room = r.right - 20f - tx
            val low = lines.mats ?: lines.train
            val mid = r.centerY()
            UiKit.fitted(lines.head, 20f, 17f, room).draw(c, tx, mid - if (low != null) 30f else 16f, Theme.gold)
            UiKit.fitted(lines.main, 25f, 19f, room).draw(c, tx, mid + if (low != null) 0f else 14f, if (g.done) Theme.dim else Theme.text)
            if (low != null) UiKit.fitted(low, 20f, 17f, room).draw(c, tx, mid + 30f,
                if (lines.mats != null) (if (lines.matsShort) Theme.unusable else Theme.dim) else if (lines.trainNow) Theme.gold else Theme.dim)
        }

        /** the first page's bottom line: the running craft, the game's refusal, why nothing gives points, or that it is not open in the game */
        private fun drawStrip(c: Canvas, ov: M.Overview?, prof: M.Profession, skill: M.Skill, w: Float, h: Float) {
            val cy = h - STRIP_H / 2f - 2f
            val busy = ov?.busy?.takeIf { _ -> ov?.open == prof.id }
            val msg = message?.takeIf { SystemClock.uptimeMillis() - messageAt <= MESSAGE_MS }
            if (msg != null) { UiKit.reason(c, msg, 28f, cy, w - 56f, lacks = true); return }
            if (busy != null) {
                val t = UiKit.fitted("Making ${minOf(busy.made.coerceIn(0, busy.n) + 1, busy.n)} of ${busy.n}", 24f, 18f, 300f)
                t.draw(c, 28f, cy, Theme.text)
                val end = if (ov?.bstop == true) UiKit.hints(c, w - 24f, cy, "rev_b" to (ov.word("cancel", "Cancel"))) else w - 24f
                UiKit.progress(c, RectF(28f + t.width + 24f, cy - 15f, end - 24f, cy + 15f), M.craftFill(busy, System.currentTimeMillis() - ProfessionsStore.overviewAt))
                if ((busy.castMs ?: 0) > 0) redrawIn(50)
                return
            }
            val line = when {
                opening == prof.id -> "Opening…"
                bySkill && M.needsTrainer(skill) -> "A trainer has to raise your limit before anything gives points"
                ov?.open != prof.id -> M.notOpenLine(prof)
                else -> return
            }
            UiKit.reason(c, line, 28f, cy, w - 56f)
        }

        // ---- LEVEL 2: the entries in a slim column (a tap on it, or B, goes back), the open one's recipes
        private fun drawSlimEntries(c: Canvas, ls: Lists, cur: Int, h: Float, ov: M.Overview?) {
            backHead(c, if (ls.skill) "By skill" else "Categories", slimCats - 8f, ov)
            val at = ls.rail.indexOfFirst { it.id == cur }; val n = ls.rail.size
            // all of them when they fit, a little closer if need be; else whole rows round the open one, and an arrow when more follow
            val space = h - 20f - LIST_TOP
            val all = n * SLIM_LOW <= space
            val step = if (all) minOf(SLIM_ROW, space / n) else SLIM_ROW
            val fit = if (all) n else maxOf(1, ((h - 44f - LIST_TOP) / step).toInt())
            val first = (at - fit / 2).coerceIn(0, maxOf(0, n - fit))
            val box = RectF(0f, 150f, slimCats, LIST_TOP + fit * step)
            c.save(); c.clipRect(box)
            for ((i, e) in ls.rail.withIndex()) {
                if (i < first || i >= first + fit) continue
                val y = LIST_TOP + (i - first) * step
                val r = RectF(6f, y, slimCats - 8f, y + step - 6f); val on = e.id == cur
                if (on) UiKit.listLine(c, r, true)
                val num = UiKit.fitted(if (e.id == M.GUIDE) "" else e.count.toString(), 20f, 18f, 60f)
                num.draw(c, r.right - 14f, r.centerY(), Theme.textDim, Paint.Align.RIGHT)
                val skill = M.isSkill(e.id); val d = M.SKILL - e.id
                val tx = if (skill) r.left + 46f else r.left + 58f
                if (skill) {
                    flat.style = Paint.Style.FILL; flat.color = diffColour(d); flat.alpha = if (e.count > 0) 255 else 90
                    c.drawCircle(r.left + 24f, r.centerY(), 9f, flat)
                } else if (e.id == M.FAVORITES) UiKit.favStar(c, r.left + 25f, r.centerY(), 34f, ls.book.fav.isNotEmpty(), if (ls.book.fav.isNotEmpty()) 255 else 110)
                else UiKit.slot(c, if (e.id == M.GUIDE) M.guideRecipe(ls.guide, ls.book)?.let { Icons.get(it.icon) } else entryIcon(ls, e), r.left + 5f, r.centerY() - 20f, 40f)
                if (e.id == M.GUIDE) { guideMark.color = Theme.gold; c.drawRect(r.left + 1f, r.top + 8f, r.left + 5f, r.bottom - 8f, guideMark) }
                val word = if (d in 0..3 && skill) M.SKILL_SHORT[d] else e.name
                val colour = if (skill && d in 0..3) (if (e.count > 0) diffColour(d) else Theme.dim) else if (on) Theme.gold else Theme.text
                UiKit.fitted(word, 21f, 17f, r.right - 18f - num.width - 6f - tx, two = true).draw(c, tx, r.centerY(), colour, pitch = 21f)
            }
            c.restore()
            if (first + fit < n) UiKit.moveArrowsUpDown(c, RectF(0f, 500f, slimCats, h - 24f), up = false, down = true, size = 18f, width = 28f, around = true)
            hits.add(Hit(RectF(0f, 62f, slimCats, h)) { goBack() })
            edge(c, slimCats, h)
        }

        private fun drawRecipes(c: Canvas, book: M.Book, rows: List<M.Row>, entry: M.RailEntry?, cur: Int, recipe: M.Recipe?, w: Float) {
            val a = slimCats
            val name = if (cur == M.SEARCH) "Search results" else entry?.name ?: ""
            val head = UiKit.fitted(name, 32f, 22f, w - 460f - (a + 28f) - 70f)
            head.draw(c, a + 28f, 110f, Theme.gold)
            UiKit.fitted((if (cur == M.SEARCH) rows.size else entry?.count ?: rows.size).toString(), 28f, 24f, 60f).draw(c, a + 28f + head.width + 14f, 110f, Theme.textDim)
            listBox.set(a + 6f, 150f, w - 4f, LIST_TOP + LV_SEEN * LV_ROW)
            listHeight = rows.size * LV_ROW
            val seen = listBox.bottom - LIST_TOP
            listScroll = listScroll.coerceIn(0f, maxOf(0f, listHeight - seen))
            val guided = M.guideRecipe(guideOf(book), book)?.id
            val told = cur == M.ALL || M.isSkill(cur)                      // where it turns grey: what these lists are ordered by
            c.save(); c.clipRect(listBox)
            for ((i, row) in rows.withIndex()) {
                if (row !is M.Row.Item) continue
                val r = row.recipe; val id = r.id; val top = i * LV_ROW
                val y = LIST_TOP + top - listScroll
                val box = RectF(a + 14f, y, w - 36f, y + LV_ROW - 8f)
                nav(Fk.Rec(id), box, { openRecipe(book, id) }, top, LV_ROW)
                if (y > listBox.bottom || y + LV_ROW < listBox.top) continue
                UiKit.listLine(c, box, id == recipe?.id)
                if (id == guided) { guideMark.color = Theme.gold; c.drawRect(box.left + 2f, box.top + 10f, box.left + 7f, box.bottom - 10f, guideMark) }
                UiKit.slot(c, Icons.get(r.icon), a + 26f, box.centerY() - 36f, 72f, qualityEdge(r.out?.quality))
                // fix/professions-1610: the auction house's favourite column: every row's star; Select's glyph over the cursor's row's star
                val sx = box.right - 44f
                UiKit.favStar(c, sx, box.centerY(), 36f, id in book.fav, if (id in book.fav) 255 else 120)
                if (focus == Fk.Rec(id)) UiKit.pad(c, "rev_minus", sx, box.top + 14f, 28f)
                if (row.canMake > 0) UiKit.fitted("[${row.canMake}]", 30f, 24f, 90f).draw(c, box.right - 104f, box.centerY(), Color.WHITE, Paint.Align.RIGHT)
                val tx = a + 124f; val room = box.right - 190f - tx
                val sub = told && r.triv > 0
                UiKit.fitted(r.name, 30f, 22f, room).draw(c, tx, box.centerY() - if (sub) 15f else 0f, diffColour(r.diff))
                if (sub) UiKit.fitted("Grey at ${r.triv}", 21f, 18f, room).draw(c, tx, box.centerY() + 21f, Theme.textDim)
                addHit(listBox, box, Fk.Rec(id)) { openRecipe(book, id) }
                if (!book.foreign) addHit(listBox, RectF(box.right - 86f, box.top, box.right, box.bottom), Fk.Rec(id)) { favorite(id) }    // its star
            }
            c.restore()
            if (listHeight > seen + 4f) UiKit.scrollBar(c, RectF(w - 24f, LIST_TOP, w - 12f, listBox.bottom - 8f), listScroll / listHeight,
                minOf(1f, (listScroll + seen) / listHeight), bright = true)
            if (rows.isEmpty()) {
                val area = RectF(a, 150f, w, listBox.bottom)
                if (cur == M.FAVORITES && !onlyMakeable && !onlySkillUp) {
                    // no favorites yet: the hint (the user's ask: "with no favorites, the Favorites entry shows a short hint")
                    val cx = area.centerX(); val room = area.width() - 60f
                    UiKit.fitted("No favorites yet", 27f, 22f, room).draw(c, cx, 320f, Theme.text, Paint.Align.CENTER)
                    UiKit.fitted(Glyphs.say("Press %s on a recipe,", "select"), 23f, 18f, room).draw(c, cx, 362f, Theme.textDim, Paint.Align.CENTER)
                    UiKit.fitted("or hold it, to add it here", 23f, 18f, room).draw(c, cx, 392f, Theme.textDim, Paint.Align.CENTER)
                } else UiKit.fitted(if (book.recipes.isEmpty()) "No recipes" else "Nothing matches", 27f, 22f, area.width() - 60f)
                    .draw(c, area.centerX(), 340f, Theme.dim, Paint.Align.CENTER)
            }
        }

        // ---- LEVEL 3: the recipes in a slim column, the open one beside them
        private fun drawSlimRecipes(c: Canvas, book: M.Book, rows: List<M.Row>, entry: M.RailEntry?, cur: Int, recipe: M.Recipe, h: Float, ov: M.Overview?) {
            backHead(c, if (cur == M.SEARCH) "Search results" else entry?.name ?: "", LV_RECS - 104f, ov)
            // whole rows, and room for the arrow under them
            listBox.set(0f, 150f, LV_RECS - 4f, LIST_TOP + maxOf(1, ((h - 44f - LIST_TOP) / LV_ROW).toInt()) * LV_ROW)
            listHeight = rows.size * LV_ROW
            val seen = listBox.bottom - LIST_TOP
            listScroll = listScroll.coerceIn(0f, maxOf(0f, listHeight - seen))
            val guided = M.guideRecipe(guideOf(book), book)?.id
            c.save(); c.clipRect(listBox)
            for ((i, row) in rows.withIndex()) {
                if (row !is M.Row.Item) continue
                val r = row.recipe; val top = i * LV_ROW; val y = LIST_TOP + top - listScroll
                val box = RectF(6f, y, LV_RECS - 8f, y + LV_ROW - 8f)
                nav(Fk.Rec(r.id), box, null, top, LV_ROW)
                if (y > listBox.bottom || y + LV_ROW < listBox.top) continue
                if (r.id == recipe.id) UiKit.listLine(c, box, true)
                if (r.id == guided) { guideMark.color = Theme.gold; c.drawRect(box.left + 2f, box.top + 10f, box.left + 6f, box.bottom - 10f, guideMark) }
                UiKit.slot(c, Icons.get(r.icon), 16f, box.centerY() - 32f, 64f, qualityEdge(r.out?.quality))
                UiKit.fitted(r.name, 21f, 17f, box.right - 10f - 94f, two = true).draw(c, 94f, box.centerY(), diffColour(r.diff), pitch = 25f)
            }
            c.restore()
            if (listHeight - listScroll > seen + 4f)
                UiKit.moveArrowsUpDown(c, RectF(0f, 500f, LV_RECS, h - 24f), up = false, down = true, size = 18f, width = 28f, around = true)
            hits.add(Hit(RectF(0f, 62f, LV_RECS, h)) { goBack() })
            // the search and the filter, small: they belong to the list
            glass(c, LV_RECS - 26f, 110f, 30f)
            val gr = RectF(LV_RECS - 48f, 84f, LV_RECS - 4f, 136f)
            hits.add(Hit(RectF(gr.left, 66f, gr.right, 150f), Fk.Search) { openKb(voice = false) })
            nav(Fk.Search, gr, { openKb(voice = false) })
            filterButton(c, LV_RECS - 76f, 110f, 42f)
            edge(c, LV_RECS, h)
        }

        /** the open recipe between [l] and [right]: the item at the left (the owner: "with the Item on the left and reagents on the right") */
        private fun drawRecipe(c: Canvas, ov: M.Overview?, book: M.Book, r: M.Recipe, l: Float, right: Float, foot: Float) {
            val x0 = l + 30f; val x1 = right - 28f
            val half = (x1 - x0 - 36f) / 2f
            val m0 = x0 + half; val rx = x1 - half
            detailBox.set(l + 4f, 62f, right, foot - 4f)
            val out = r.out
            val name = out?.name ?: r.name
            val top = 84f
            UiKit.slot(c, Icons.get(out?.let { if (it.icon > 0) it.icon else null } ?: r.icon), x0, top, 104f, qualityEdge(out?.quality))
            val nx = x0 + 126f
            val words = wordsOf(ov, r, name, half, m0 - nx)
            UiKit.drawLines(c, words.name, words.nameAt.apply { color = Theme.quality(out?.quality) }, nx, top + 52f, words.nameAt.textSize * 1.12f)
            // p31: the made item's header is a stop and a touch target (its card: the made item's own lines)
            val made = RectF(x0 - 6f, top - 6f, m0, top + 110f)
            nav(Fk.Made, made, { openTip(Fk.Made) })
            hits.add(Hit(made, Fk.Made) { openTip(Fk.Made) })
            if (focus == Fk.Made) tipCard = TipCard(Fk.Made, "made ${r.id}", name, out?.quality ?: 1, r.tip, made)

            // WHAT IT MAKES (the user, 2026-09-30: "I have no idea what I am crafting because theirs no description on them either"): the game's
            // own lines, then what making it requires. More of them than fit: a stop of its own, Up / Down (or a finger) scrolls it
            val act = foot - 122f                                          // the two quiet lines under it
            val y0 = top + 126f
            textBox.set(x0 - 8f, y0 - 4f, m0 + 6f, act - 2f)
            detailHeight = words.lines.size * TEXT_PITCH + 8f
            detailScroll = detailScroll.coerceIn(0f, maxOf(0f, detailHeight - textBox.height()))
            c.save(); c.clipRect(textBox)
            var y = y0 - detailScroll
            val pl = words.body
            for (ln in words.lines) {
                if (y > textBox.bottom) break
                if (y + TEXT_PITCH > textBox.top) {
                    pl.textAlign = Paint.Align.LEFT
                    var x = x0
                    for (s in ln.said) { pl.color = s.colour; c.drawText(s.t, x, y - pl.ascent(), pl); x += s.wide }
                    ln.right?.let { s -> pl.color = s.colour; pl.textAlign = Paint.Align.RIGHT; c.drawText(s.t, m0 - 8f, y - pl.ascent(), pl) }
                }
                y += TEXT_PITCH
            }
            c.restore()
            if (detailHeight > textBox.height() + 4f) {
                val more = detailScroll + textBox.height() < detailHeight - 4f
                nav(Fk.Text, RectF(textBox), null)
                UiKit.scrollBar(c, RectF(m0 - 4f, textBox.top + 4f, m0 + 6f, textBox.bottom - 4f), detailScroll / detailHeight,
                    minOf(1f, (detailScroll + textBox.height()) / detailHeight), bright = true)
                // (under the cursor its gold box runs through that place, and the bar tells it)
                if (more && !(ov?.held == true && focus == Fk.Text)) UiKit.moveArrowsUpDown(c, RectF(x0, textBox.top, m0, textBox.bottom - 6f), up = false, down = true, size = 16f, width = 26f, around = true)
            }

            // two quiet lines: favourite (Select), Track recipe (Y)
            val held = ov?.held == true
            val fy = act + 28f; val ty = act + 84f
            val canFav = !book.foreign
            UiKit.favStar(c, x0 + 22f, fy, 40f, r.id in book.fav)
            if (held) UiKit.pad(c, "rev_minus", x0 + 70f, fy, 32f)
            val wx = x0 + if (held) 98f else 56f
            UiKit.fitted("Favorite", 24f, 19f, m0 - wx).draw(c, wx, fy, if (canFav) Theme.text else Theme.dim)
            if (canFav) hits.add(Hit(RectF(x0 - 4f, fy - 28f, m0, fy + 28f)) { favorite(r.id) })
            // Track recipe (fix/professions-1610; the user on test 1609: "The track recipe button should track it in our quests tracker"):
            // the check box puts the recipe in DS Forever's own tracker ([TrackedRecipes]: Home's map module lists it under the quests)
            // and takes it out; no game action, so on a page as last seen too. Per character (the add-on's name-realm)
            val tracked = TrackedRecipes.isTracked(ProfessionsStore.who, r.id)
            val canTrack = ProfessionsStore.who.isNotEmpty() && !book.foreign
            UiKit.pressed(c, RectF(x0, ty - 21f, x0 + 44f, ty + 21f), canTrack && isDown(Fk.Track)) { UiKit.check(c, x0 + 22f, ty, 42f, tracked, canTrack) }
            if (held) UiKit.pad(c, "rev_y", x0 + 70f, ty, 32f, if (canTrack) 255 else 110)
            UiKit.fitted(if (tracked) TrackedRecipes.UNTRACK_WORD else TrackedRecipes.TRACK_WORD, 24f, 19f, m0 - wx).draw(c, wx, ty, if (canTrack) Theme.text else Theme.dim)
            val row = RectF(x0 - 6f, ty - 27f, m0, ty + 27f)
            nav(Fk.Track, row, if (canTrack) ({ track(book, r, !tracked) }) else null)
            if (canTrack) hits.add(Hit(row, Fk.Track) { track(book, r, !tracked) })

            // the reagents, one under the other: six on tall tiles, more on lower ones, nothing scrolls
            val need = M.lines(r, countOf(r, book), ProfessionsStore.counts)
            if (need.isEmpty()) return
            val full = need.count { it.short == 0 }
            UiKit.sectionTitle(c, RectF(rx, 78f, x1, 120f), (ov?.word("reagents", "Reagents") ?: "Reagents").trimEnd(':', ' '),
                "$full / ${need.size}", if (full < need.size) Theme.unusable else Theme.ok)
            val step = minOf(92f, (foot - 14f - 134f) / need.size)
            for ((k, line) in need.withIndex()) {
                val g = line.reagent
                val tile = RectF(rx, 134f + k * step, x1, 134f + (k + 1) * step - if (step > 80f) 12f else 8f)
                reagentTile(c, tile, Icons.get(g.icon), g.name ?: "…", g.quality, line.have, line.need)
                // p31: an item reagent is a stop and a touch target; its card is the game's tooltip of the item (add-on `rtip`)
                if (g.item > 0) {
                    val key = Fk.Reag(k)
                    nav(key, tile, { openTip(key) })
                    hits.add(Hit(tile, key) { openTip(key) })
                    if (focus == key) tipCard = TipCard(key, "reag ${g.item}", g.name ?: "…", g.quality, M.reagentTip(book, g), tile)
                }
            }
        }

        /** a reagent: its picture flush at the left, on the plate beside it its name and have / need, red when short, green when enough */
        private fun reagentTile(c: Canvas, r: RectF, icon: Bitmap?, name: String, quality: Int, have: Int, need: Int) {
            val s = r.height(); val tall = s >= 70f
            val plate = RectF(r.left + s - 2f, r.top, r.right, r.bottom)
            val b = UiKit.tex("plate")
            if (b != null) c.drawBitmap(b, null, plate, plateLit) else { flat.style = Paint.Style.FILL; flat.color = Theme.raised; c.drawRect(plate, flat) }
            if (icon != null) { flat.color = Color.BLACK; c.drawBitmap(icon, null, RectF(r.left, r.top, r.left + s, r.bottom), flat) }
            flat.style = Paint.Style.STROKE; flat.strokeWidth = 3f; flat.color = qualityEdge(quality).takeIf { it != 0 } ?: Color.rgb(74, 66, 54)
            c.drawRect(r.left + 1.5f, r.top + 1.5f, r.left + s - 1.5f, r.bottom - 1.5f, flat)
            val x = r.left + s + 13f; val room = r.right - 10f - x
            val n = UiKit.fitted(name, 21f, 17f, room, two = tall)
            n.draw(c, x, r.top + s * if (n.lines.size > 1) 0.33f else 0.3f, if (quality >= 2) Theme.quality(quality) else Color.WHITE, pitch = 23f)
            val p = UiKit.numberPaint(if (tall) 25f else 22f, if (have < need) Theme.unusable else Theme.ok)
            c.drawText("$have / $need", x, r.top + s * (if (n.lines.size > 1) 0.8f else 0.72f) - (p.ascent() + p.descent()) / 2f, p)
        }

        // the open recipe's words, measured once per recipe (a craft redraws the page many times a second)
        private inner class Bit(val t: String, val colour: Int, val wide: Float)
        private inner class Said(val said: List<Bit>, val right: Bit? = null)
        private inner class Words(val r: M.Recipe, val lang: String, val ink: Int, val name: List<String>, val nameAt: Paint, val body: Paint, val lines: List<Said>)
        private var words: Words? = null
        private fun wordsOf(ov: M.Overview?, r: M.Recipe, name: String, w: Float, nameW: Float): Words {
            words?.let { if (it.r === r && it.lang == Tr.lang() && it.ink == Theme.text) return it }
            // the book comes again every few seconds and after every item: the words stay where they were scrolled to
            if (words?.r?.id != r.id) detailScroll = 0f
            val pn = UiKit.bodyPaint(31f); val said = Tr.t(name)
            var ls = wrap(said, pn, nameW, 9)
            while ((ls.size > 3 || ls.any { pn.measureText(it) > nameW }) && pn.textSize > 22f) { pn.textSize -= 1f; ls = wrap(said, pn, nameW, 9) }
            val p = UiKit.bodyPaint(23f); val room = w - 12f
            val out = ArrayList<Said>()
            fun add(t: String, colour: Int) { for (q in wrap(t, p, room, 40)) out.add(Said(listOf(Bit(q, colour, 0f)))) }
            r.out?.let { o -> if (!r.ench && o.max > 1) add(Tr.t(if (o.max > o.min) "Makes ${o.min}-${o.max}" else "Makes ${o.max}"), Theme.textDim) }
            val tip = M.tipShown(r)
            for (l in tip) {
                val right = l.r?.let { Tr.t(it) }
                if (right == null) add(Tr.t(l.t), hexColour(l.c, Color.WHITE))
                else out.add(Said(listOf(Bit(UiKit.fitEnd(Tr.t(l.t), p, room - p.measureText(right) - 16f), hexColour(l.c, Color.WHITE), 0f)), Bit(right, hexColour(l.rc, Color.WHITE), 0f)))
            }
            if (tip.isEmpty()) r.desc?.let { add(Tr.t(it.replace('\n', ' ')), Theme.text) }
            if (r.req.isNotEmpty()) {
                val head = Tr.t((ov?.word("requires", "Requires: %s") ?: "Requires: %s").substringBefore("%s"))
                var line = arrayListOf(Bit(head, Theme.textDim, p.measureText(head)))
                for ((k, q) in r.req.withIndex()) {
                    val t = Tr.t(q.name) + if (k < r.req.size - 1) ", " else ""
                    val tw = p.measureText(t)
                    if (line.isNotEmpty() && line.sumOf { it.wide.toDouble() } + tw > room) { out.add(Said(line)); line = ArrayList() }
                    line.add(Bit(t, if (q.met) Theme.text else Theme.unusable, tw))
                }
                out.add(Said(line))
            }
            if (r.cooldown > 0) add(Tr.t((ov?.word("cooldown", "Cooldown remaining:") ?: "Cooldown remaining:") + " " + M.duration(r.cooldown)), Theme.unusable)
            return Words(r, Tr.lang(), Theme.text, ls.take(3), pn, p, out).also { words = it }
        }

        private val guideMark = Paint().apply { style = Paint.Style.FILL }

        /**
         * THE GUIDE TAB'S BUTTONS (LevelSmith's own panel is off the top screen, Hub hub98, so its choices are here): the trainer on our map
         * and another trainer, the recipes the step can be done with, LevelSmith's advice followed or not, its shopping list. What needs
         * LevelSmith goes as one tap to its key (add-on p32; without it only the pin shows); the recipes only while the profession is
         * open in the game, as LevelSmith reads them from its window. Returns the page's next y.
         */
        private fun drawGuideKeys(c: Canvas, book: M.Book, g: M.Guide, gl: Float, gr0: Float, top: Float): Float {
            val x0 = gl + 6f; val x1 = gr0 - 6f
            var y = top
            val ov = ProfessionsStore.overview
            val now = SystemClock.uptimeMillis()
            val w = x1 - x0
            fun can(key: String) = M.guideTap(ov, key) != null
            fun waits(key: String) = guideKey == key && now - guideKeyAt < GUIDE_WAIT
            fun stop(k: String, r: RectF, act: (() -> Unit)?) {
                val key = Fk.GuideKey(k)
                if (act != null) addHit(listBox, r, key, act)
                nav(key, r, act, r.top + listScroll - LIST_TOP, r.height() + 8f)
            }
            fun head(t: String) {
                val p = UiKit.bodyPaint(21f, Theme.gold)
                c.drawText(fit(Tr.t(t), p, w), x0, y + 14f - (p.ascent() + p.descent()) / 2f, p)
                y += 36f
            }
            fun button(k: String, label: String, act: () -> Unit) {
                val r = RectF(x0, y, minOf(x1, x0 + GUIDE_BUTTON), y + 58f)     // (a page wide it would be a bar)
                UiKit.button(c, r, label, if (isDown(Fk.GuideKey(k))) UiKit.Button.DOWN else UiKit.Button.UP, textSize = 22f, waiting = waits(k))
                stop(k, r, act)
                y += 66f
            }
            /** a check box that says what it wants ([on] / [off] = LevelSmith's keys for each), never a toggle */
            fun box(on: String, off: String, label: String, isOn: Boolean) {
                val key = if (isOn) off else on
                val r = RectF(gl, y, gr0, y + 60f)
                val k = "box:$on"                                   // one place for the cursor, whichever way it goes
                UiKit.pressed(c, RectF(x0, y + 4f, x0 + 52f, y + 56f), isDown(Fk.GuideKey(k))) {
                    UiKit.check(c, x0 + 26f, y + 30f, 44f, if (waits(key)) !isOn else isOn, true)
                }
                val p = UiKit.bodyPaint(21f, Theme.text)
                val ls = wrap(Tr.t(label), p, w - 64f, 2)
                var ly = y + 30f - ls.size * 13f
                for (l in ls) { c.drawText(l, x0 + 64f, ly - p.ascent(), p); ly += 26f }
                stop(k, r) { guidePress(key) }
                y += 68f
            }
            // the trainer: a pin on our own map (nothing to the game), and the next one who teaches it
            g.train?.let { t ->
                t.spot?.let { sp -> button("pin", "Pin on the map") { onGuidePin(sp, listOfNotNull(t.trainer, t.zone).joinToString(", ")) } }
                if (t.more && can("trainer")) button("trainer", "Another trainer") { guidePress("trainer") }
                if (t.spot != null || t.more) y += 8f
            }
            // the recipes for this step
            if (!g.done && live(book.id) && (g.opts.any { can("opt:${it.n}") } || can("adv:1"))) {
                if (g.opts.size > 1 && g.opts.all { can("opt:${it.n}") }) {
                    head("Recipes for this step")
                    for (o in g.opts) {
                        val key = "opt:${o.n}"
                        val r = RectF(gl, y, gr0, y + 66f)
                        UiKit.listLine(c, r, o.cur || waits(key))
                        val pn = UiKit.bodyPaint(22f, book.recipe(o.rid)?.let { diffColour(it.diff) } ?: Theme.text)
                        c.drawText(fit(o.name, pn, w - 36f), x0 + 18f, y + 28f, pn)
                        // (LevelSmith's note is a few phrases joined by dots: each has its own words in es / fr)
                        val sub = if (o.guide) Tr.t("The guide's own") else o.tag?.split(" · ")?.joinToString(" · ") { Tr.t(it) }
                        sub?.let { s ->
                            val ps = UiKit.bodyPaint(18f, Theme.textDim)
                            fitted(s, ps, w - 36f, 15f)
                            c.drawText(fit(s, ps, w - 36f), x0 + 18f, y + 54f, ps)
                        }
                        stop(key, r) { guideOption(book, o) }
                        y += 70f
                    }
                    y += 6f
                }
                if (g.advice != null && can("adv:1")) box("adv:1", "adv:0", "Follow LevelSmith's advice", g.advice)
            }
            // another profession: LevelSmith's own picker opens on the top screen (asked for here, never by itself)
            if (can("picker")) button("picker", "Choose a profession") { guidePress("picker") }
            // the shopping list: LevelSmith works it out only while it is open here
            if (!g.done && can("shop:1")) {
                val shop = M.shopFor(ProfessionsStore.guideShop(now), g)
                if (shop == null) { button("shop:1", "Shopping list") { guidePress("shop:1") }; return y }
                head("Shopping list")
                val pd = UiKit.bodyPaint(19f, Theme.dim)
                c.drawText(fit(Tr.t("Until skill ${shop.until}"), pd, w), x0, y + 8f, pd)
                y += 22f
                box("scope:rank", "scope:all", "Only to the next training", shop.toNext)
                if (shop.rows.isEmpty()) {
                    val p = UiKit.bodyPaint(21f, Theme.text)
                    c.drawText(fit(Tr.t("Nothing left to buy"), p, w), x0, y + 22f, p)
                    y += 36f
                }
                for ((i, part) in shop.rows.chunked(SHOP_PART).withIndex()) {
                    val t0 = y
                    for (m in part) {
                        val pn = UiKit.numberPaint(20f, Theme.text).apply { textAlign = Paint.Align.RIGHT }
                        val sx = minOf(x1, x0 + GUIDE_LIST)
                        c.drawText("${m.n}", sx, y + 23f, pn)
                        val nw = sx - x0 - pn.measureText("${m.n}") - 14f
                        val p = UiKit.bodyPaint(20f, Theme.text)
                        val vendor = if (m.vendor) "  " + Tr.t("vendor") else ""
                        val pv = UiKit.bodyPaint(17f, Theme.dim)
                        val nm = fit(m.name ?: Tr.t("item ${m.item}"), p, nw - pv.measureText(vendor))
                        c.drawText(nm, x0, y + 23f, p)
                        if (m.vendor) c.drawText(vendor, x0 + p.measureText(nm), y + 23f, pv)
                        y += 32f
                    }
                    stop("row:$i", RectF(gl, t0 - 2f, gr0, y + 2f), null)
                    y += 4f
                }
                if (shop.more > 0) { c.drawText(fit(Tr.t("and ${shop.more} more"), pd, w), x0, y + 18f, pd); y += 28f }
                if (shop.cost > 0) {
                    val p = UiKit.bodyPaint(21f, Theme.text)
                    val word = Tr.t("Still to buy")
                    c.drawText(word, x0, y + 24f, p)
                    UiKit.money(c, shop.cost, x0 + p.measureText(word) + 14f, y + 17f, 22f, Theme.text)
                    y += 34f
                    if (shop.unpriced > 0) { c.drawText(fit(Tr.t("${shop.unpriced} without a price"), pd, w), x0, y + 16f, pd); y += 28f }
                }
                y += 4f
                button("shop:0", "Close the shopping list") { guidePress("shop:0") }
            }
            return y
        }

        /** the guided recipe is not in this book: why, at the foot (3 s) */
        private fun guideWhy(book: M.Book, g: M.Guide) {
            message = when {
                g.done -> Tr.t("LevelSmith: route complete")
                !g.learned -> g.get?.let { Tr.t("Learn it first: $it") } ?: Tr.t("Learn it first")
                else -> Tr.t("Not in this list yet: open ${book.name} in the game")
            }
            messageAt = SystemClock.uptimeMillis()
            postInvalidateDelayed(MESSAGE_MS + 50)
        }

        /**
         * THE GUIDE TAB (feat/levelsmith-hide; the user, 2026-12-10: "Level smith opens a window on the top screen. it should not do that
         * it should be hidden and integrated into a tab on the bottom screen"; the pick "Hide it + a Guide tab"; Hub hub98 hides
         * LevelSmith's window): the current step in full, in the list's place - the profession's skill bar and the step, the recipe to
         * craft with its icon, how many more and the step's skill range (or where to learn it), the game's grey note with LevelSmith's
         * advice, every material with have / need, the next training. A or a tap on the recipe chooses it beside the guide (the count
         * box at what the step still needs) and the tab stays; the materials and the training are cursor stops for scrolling only.
         */
        private fun drawGuidePage(c: Canvas, book: M.Book, g: M.Guide, recipe: M.Recipe?, a: Float, right: Float, listBot: Float) {
            val gl = a + 18f; val gr0 = right - 24f
            UiKit.fitted("Guide", 32f, 22f, 300f).draw(c, a + 28f, 110f, Theme.gold)
            listBox.set(a + 6f, 150f, right - 4f, listBot - 6f)
            listScroll = listScroll.coerceIn(0f, maxOf(0f, listHeight - listBox.height() + 20f))
            val page = M.guidePage(g)
            val gr = M.guideRecipe(g, book)
            val x0 = gl + 6f; val x1 = gr0 - 6f; val w = x1 - x0
            c.save(); c.clipRect(listBox)
            var y = LIST_TOP - listScroll
            // the head: LevelSmith, the step at the right; the profession's skill as LevelSmith counts it
            val ph = UiKit.bodyPaint(21f, Theme.gold)
            c.drawText("LevelSmith", x0, y + 20f - (ph.ascent() + ph.descent()) / 2f, ph)
            page.step?.let { t ->
                val ps = UiKit.bodyPaint(21f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
                fitted(t, ps, w - ph.measureText("LevelSmith") - 16f, 16f)
                c.drawText(t, x1, y + 20f - (ps.ascent() + ps.descent()) / 2f, ps)
            }
            y += 44f
            UiKit.skillBar(c, RectF(x0, y, x1, y + 36f), fill(g.skill, g.total), "${g.skill} / ${g.total}", 22f)
            y += 52f
            // the recipe: its icon, its name (two lines at most), how many more, the range, where to learn it
            val ic = 64f
            val tx = gl + 12f + ic + 16f
            val tw = gr0 - 14f - tx
            val pn = UiKit.bodyPaint(25f, if (gr != null) diffColour(gr.diff) else Theme.text)
            val name = g.recipe?.let { wrap(it, pn, tw, 2) } ?: emptyList()
            val pl = UiKit.bodyPaint(22f, Theme.text)
            val pd = UiKit.bodyPaint(21f, Theme.dim)
            val pu = UiKit.bodyPaint(21f, Theme.unusable)
            val sub = ArrayList<Pair<String, Paint>>()
            page.craft?.let { sub.add(it to pl) }
            page.range?.let { sub.add(it to UiKit.bodyPaint(21f, Theme.textDim)) }
            page.learn?.let { t -> for (l in wrap(t, pu, tw, 2)) sub.add(l to pu) }
            val bh = maxOf(ic + 24f, 14f + name.size * 31f + sub.size * 28f + 12f)
            val box = RectF(gl, y, gr0, y + bh)
            UiKit.listLine(c, box, gr != null && gr.id == recipe?.id)
            guideMark.color = Theme.gold
            c.drawRect(box.left + 2f, box.top + 8f, box.left + 7f, box.bottom - 8f, guideMark)
            UiKit.slot(c, gr?.let { Icons.get(it.icon) }, box.left + 14f, box.centerY() - ic / 2f, ic)
            var ly = box.top + 14f
            for (l in name) { c.drawText(l, tx, ly - pn.ascent(), pn); ly += 31f }
            for ((t, p) in sub) { c.drawText(fit(t, p, tw), tx, ly - p.ascent(), p); ly += 28f }
            val act = {
                if (gr != null) {
                    if (!g.grey && g.crafts > 0) count[gr.id] = minOf(g.crafts, M.MAKE_MAX)
                    railAt[book.id] = M.GUIDE                    // the tab stays (the recipe's own category otherwise)
                    openRecipe(book, gr.id)
                } else guideWhy(book, g)
                invalidate()
            }
            addHit(listBox, box, Fk.Guide, act)
            nav(Fk.Guide, box, act, y + listScroll - LIST_TOP, bh + 8f)
            y += bh + 12f
            // TRACK GUIDE (the user, 2026-12-10: "I think that it makes sense for us to be able to track things like the guied in
            // professions and that tracking should become the active focused ttask/quest on the home"): the check box puts this
            // profession's guide in DS Forever's own tracker ([TrackedTasks]; it follows LevelSmith's current step) and makes it Home's
            // focused task; again takes it out. A or a touch; nothing goes to the game. Per character (the add-on's name-realm)
            val who = ProfessionsStore.who
            val gTracked = TrackedTasks.isGuideTracked(who, g.prof)
            val canTrack = who.isNotEmpty() && !book.foreign
            val tRow = RectF(gl, y, gr0, y + 64f)
            UiKit.pressed(c, RectF(x0, y + 6f, x0 + 52f, y + 58f), canTrack && isDown(Fk.GuideTrack)) {
                UiKit.check(c, x0 + 26f, y + 32f, 48f, gTracked, canTrack)
            }
            val ptk = UiKit.bodyPaint(23f, if (canTrack) Theme.text else Theme.dim)
            val tw0 = x1 - (x0 + 64f)
            c.drawText(fit(Tr.t(if (gTracked) TrackedTasks.UNTRACK_WORD else TrackedTasks.TRACK_WORD), ptk, tw0), x0 + 64f,
                y + (if (gTracked) 22f else 32f) - (ptk.ascent() + ptk.descent()) / 2f, ptk)
            if (gTracked) {
                val pq = UiKit.bodyPaint(19f, Theme.dim)
                c.drawText(fit(Tr.t("In your quest tracker"), pq, tw0), x0 + 64f, y + 46f - (pq.ascent() + pq.descent()) / 2f, pq)
            }
            val tAct = { trackGuide(book, g, !gTracked) }
            if (canTrack) addHit(listBox, tRow, Fk.GuideTrack, tAct)
            nav(Fk.GuideTrack, tRow, if (canTrack) tAct else null, y + listScroll - LIST_TOP, 72f)
            y += 64f + 12f
            // the game shows it grey: no more points; LevelSmith's own advice under it
            page.grey?.let { t ->
                for (l in wrap(t, pu, w, 2)) { c.drawText(l, x0, y - pu.ascent(), pu); y += 27f }
                page.alt?.let { a -> for (l in wrap(a, pl, w, 4)) { c.drawText(l, x0, y - pl.ascent(), pl); y += 28f } }
                y += 10f
            }
            // the materials: each with its icon (the recipe's own reagent, when the book has it) and have / need
            if (g.mats.isNotEmpty() && !g.done) {
                val top = y
                val pt = UiKit.bodyPaint(21f, Theme.gold)
                c.drawText(Tr.t("Materials"), x0, y + 14f - (pt.ascent() + pt.descent()) / 2f, pt)
                y += 36f
                val icons = gr?.reag?.associate { it.item to it.icon } ?: emptyMap()
                for (m in g.mats) {
                    val ms = 44f
                    UiKit.slot(c, icons[m.item]?.let { Icons.get(it) }, x0, y, ms)
                    val short = m.have < m.need
                    val pc = UiKit.numberPaint(22f, if (short) Theme.unusable else Theme.ok).apply { textAlign = Paint.Align.RIGHT }
                    val cs = "${m.have}/${m.need}"
                    val mx = minOf(x1, x0 + GUIDE_LIST)                    // the numbers near their names
                    c.drawText(cs, mx, y + ms / 2f - (pc.ascent() + pc.descent()) / 2f, pc)
                    val nx = x0 + ms + 12f
                    val pm = UiKit.bodyPaint(22f, Theme.text)
                    val nm = m.name ?: Tr.t("item ${m.item}")
                    c.drawText(fit(nm, pm, mx - pc.measureText(cs) - 12f - nx), nx, y + ms / 2f - (pm.ascent() + pm.descent()) / 2f, pm)
                    y += ms + 8f
                }
                nav(Fk.GuideMats, RectF(gl, top - 4f, gr0, y), null, top - 4f + listScroll - LIST_TOP, y - top + 4f)
                y += 10f
            }
            // the next training
            page.train?.let { t ->
                val top = y
                val pt = UiKit.bodyPaint(21f, Theme.gold)
                c.drawText(Tr.t("Training"), x0, y + 14f - (pt.ascent() + pt.descent()) / 2f, pt)
                y += 36f
                val pr = UiKit.bodyPaint(22f, if (page.trainNow) Theme.gold else Theme.text)
                for (l in wrap(t, pr, w, 3)) { c.drawText(l, x0, y - pr.ascent(), pr); y += 29f }
                nav(Fk.GuideTrain, RectF(gl, top - 4f, gr0, y + 4f), null, top - 4f + listScroll - LIST_TOP, y - top + 8f)
                y += 8f
            }
            if (!book.foreign) y = drawGuideKeys(c, book, g, gl, gr0, y)
            c.restore()
            listHeight = y + listScroll - LIST_TOP
            val seen = listBox.bottom - LIST_TOP
            if (listHeight > seen + 4f) UiKit.scrollBar(c, RectF(right - 18f, LIST_TOP, right - 6f, listBox.bottom - 8f), listScroll / listHeight,
                minOf(1f, (listScroll + seen) / listHeight), bright = true)
        }

        private fun addHit(clip: RectF, r: RectF, key: Fk?, act: () -> Unit) {
            val vis = RectF(r); if (!vis.intersect(clip)) return
            hits.add(Hit(vis, key, act))
        }

        /** p31: what the cursor's tooltip stop holds this frame (set by drawRecipe), drawn over the pane by [drawTipCard] */
        inner class TipCard(val key: Fk, val id: String, val name: String, val quality: Int, val lines: List<M.Tip>, val row: RectF)
        var tipCard: TipCard? = null
        /** the card drawn this frame (its box: a tap on it keeps it), else null */
        var tipDrawn: RectF? = null

        /**
         * THE TOOLTIP CARD (p31): the shared item tooltip ([TipStack]: its quarter-second fade, its height cap and right-stick / finger
         * scroll) at the detail pane's right, under the row it belongs to, never over the foot (Create stays visible). No lines yet (the
         * add-on is still reading them): the name alone
         */
        private fun drawTipCard(c: Canvas) {
            val card = tipCard; tipCard = null; tipDrawn = null
            val shown = tipKey()
            // review: the stop can vanish in a draw (another recipe with fewer reagents: the focus is reset there), with no key or refresh
            // after it to give B back: the take follows on the next turn of the loop (syncTipB does nothing when it already agrees)
            if (!kbOpen && bWanted(ProfessionsStore.overview) != bOurs) tipSync.post { syncTipB() }
            if (card == null || shown == null || card.key != shown) { tips.forget(); return }
            val lines = org.json.JSONArray()
            for (l in card.lines) lines.put(org.json.JSONObject().put("t", l.t).put("c", l.c ?: org.json.JSONObject.NULL)
                .put("r", l.r ?: org.json.JSONObject.NULL).put("rc", l.rc ?: org.json.JSONObject.NULL))
            val doc = org.json.JSONObject().put("key", card.id).put("lines", lines)
            val w = minOf(TIP_W, detailBox.width() - 40f)
            val x = if (card.key == Fk.Made) card.row.left else detailBox.right - 20f - w
            val d = tips.draw(c, x, card.row.bottom + 6f, w, card.name, card.quality, doc, detailBox.top + 6f, detailBox.bottom - 6f, x,
                compareHeld = false, hint = false, touch = true)
            tipDrawn = d.window ?: d.box
        }

        // ---- the foot (SPEC 4.3)
        /** from [fx] on. [lv] 2 = the list's: what X makes without opening it, how many the materials are for or why not, and Create;
         *  3 = the open recipe's: Create All, the count, Create, and why Create is grey under it */
        private fun drawFoot(c: Canvas, ov: M.Overview?, prof: M.Profession, book: M.Book?, r: M.Recipe?, right: Float, foot: Float, fx: Float, lv: Int) {
            UiKit.divider(c, fx, foot, right, foot)
            val by = foot + 16f; val bh = 96f
            val createBox = RectF(right - 244f, by, right - 24f, by + bh)
            val barEnd = createBox.left - 40f
            val now = SystemClock.uptimeMillis()
            val msg = message?.takeIf { now - messageAt <= MESSAGE_MS }
            val counts = ProfessionsStore.counts
            val n = if (r != null && book != null) countOf(r, book) else 1
            val act = M.action(ov, prof, book, r, n, counts)
            if (act.kind == M.Kind.OPEN || act.kind == M.Kind.NONE && ov?.open != prof.id) {
                // not open in the game (copying the game: no Open button; selecting the tab opens it): one sentence, or the game's
                // red text, or why the tap cannot be sent
                val waiting = opening == prof.id
                val line = msg ?: when { waiting -> "Opening…"; !act.enabled && act.why != null -> act.why; else -> M.notOpenLine(prof) }
                UiKit.fitted(line, 26f, 20f, right - fx - 60f, two = true).draw(c, fx + 28f, by + 55f, if (msg != null) Theme.unusable else Theme.dim)
                return
            }
            val busy = ov?.busy
            val createWord = if (act.kind == M.Kind.ENCHANT) ov?.word("enchant", "Enchant") ?: "Enchant" else ov?.word("create", "Create") ?: "Create"
            if (busy != null) {
                // crafting: no Stop button (the game's window has none); B cancels (the user, 2026-09-30), said as the game's
                // controller bar says it, a glyph and the game's word
                val done = busy.made.coerceIn(0, busy.n)
                UiKit.fitted("Making ${minOf(done + 1, busy.n)} of ${busy.n}", 26f, 20f, 300f).draw(c, fx + 28f, by + 24f, Theme.text)
                if (ov?.bstop == true) UiKit.hints(c, barEnd, by + 24f, "rev_b" to (ov.word("cancel", "Cancel")))
                // the game's cast timer, like its own cast bar: redrawn while the current item's cast runs
                UiKit.progress(c, RectF(fx + 28f, by + 52f, barEnd, by + 90f), M.craftFill(busy, System.currentTimeMillis() - ProfessionsStore.overviewAt))
                if ((busy.castMs ?: 0) > 0) redrawIn(50)
                UiKit.button(c, createBox, createWord, "rev_x", UiKit.Button.DISABLED)
                nav(Fk.Create, createBox, null)
                if (msg != null) UiKit.reason(c, msg, right - 32f, by + 120f, right - fx - 60f, lacks = true, align = Paint.Align.RIGHT)
                return
            }
            if (r == null || book == null) {
                UiKit.button(c, createBox, createWord, "rev_x", UiKit.Button.DISABLED)
                nav(Fk.Create, createBox, null)
                if (msg != null) UiKit.reason(c, msg, fx + 28f, by + 48f, createBox.left - fx - 60f, lacks = true)
                return
            }
            val can = M.canMake(r, counts, live(book.id))
            val inFlight = pendingTap != 0L && now - pendingTap < TAP_WAIT
            // another recipe is under the cursor, or its choice has not come back from the game yet: Create stays grey that moment
            val may = mayMake(r.id)
            if (selWait != 0 && now - selWaitAt < SEL_WAIT) postInvalidateDelayed(SEL_WAIT - (now - selWaitAt) + 10L)
            if (lv == 3) {
                val all = M.createAll(ov, prof, book, r, counts)
                val allLabel = M.fill(ov?.word("createAllFmt", "%s (%d)") ?: "%s (%d)", Tr.t(ov?.word("createAll", "Create All") ?: "Create All"), can)
                val allBox = RectF(fx + 28f, by, fx + 248f, by + bh)
                val allGo = all.enabled && !inFlight && may
                // a press stays DOWN its PRESS_MIN_MS although the tap it sent greys the button at once (inFlight)
                UiKit.button(c, allBox, allLabel, when { all.enabled && isDown(Fk.All) -> UiKit.Button.DOWN; allGo -> UiKit.Button.UP
                                                         else -> UiKit.Button.DISABLED }, 25f)
                val doAll = { if (mayMake(r.id) && send(all.tap)) { pendingTap = SystemClock.uptimeMillis(); madeAt = pendingTap; postInvalidateDelayed(TAP_WAIT + 50) } }
                if (allGo) hits.add(Hit(RectF(allBox), Fk.All) { doAll() })
                nav(Fk.All, allBox, if (allGo) doAll else null)
                val range = if (r.ench) 1..1 else M.countRange(can)
                val canLess = can > 0 && n > range.first; val canMore = can > 0 && n < range.last
                val cx = (allBox.right + createBox.left) / 2f; val cy = by + bh / 2f
                UiKit.countBox(c, cx, cy, n, canLess, canMore)
                nav(Fk.Count, RectF(cx - 68f, cy - 52f, cx + 68f, cy + 52f), null)
                countStep = { d -> if ((d < 0 && canLess) || (d > 0 && canMore)) setCount(r, n + d) }
                if (canLess) hits.add(Hit(RectF(cx - 120f - 55.5f, cy - 55.5f, cx - 120f + 55.5f, cy + 55.5f)) { setCount(r, n - 1) })
                if (canMore) hits.add(Hit(RectF(cx + 120f - 55.5f, cy - 55.5f, cx + 120f + 55.5f, cy + 55.5f)) { setCount(r, n + 1) })
            }
            // an enchant's button says Enchant (#541: its press casts it and the Bags room picks the item)
            val go = act.enabled && !inFlight && may
            UiKit.button(c, createBox, createWord, "rev_x",
                when { act.enabled && isDown(Fk.Create) -> UiKit.Button.DOWN; go -> UiKit.Button.UP; else -> UiKit.Button.DISABLED })
            // asked again at the press: the cursor may have moved since this was drawn
            val doCreate = { if (mayMake(r.id) && send(act.tap)) { pendingTap = SystemClock.uptimeMillis(); madeAt = pendingTap; postInvalidateDelayed(TAP_WAIT + 50) } }
            if (go) hits.add(Hit(RectF(createBox), Fk.Create) { doCreate() })
            nav(Fk.Create, createBox, if (go) doCreate else null)
            // why Create is grey, in plain words; the game's red text in its place for 3 s. No "not in combat" of the room's own (SPEC_COMBAT 4,
            // the user's agreed spec): in a fight Create goes to the game, and the game decides; its refusal shows here and flashes red
            val grey = act.why?.takeIf { !act.enabled && it != "waiting for the game" && it != "crafting" }
                ?: if (can < 1 && !r.ench && r.reag.isNotEmpty()) "missing reagents" else null
            val why = msg ?: grey?.let { whyGrey(it, ov, r, n, counts) }
            if (lv == 2) {
                val room = createBox.left - fx - 60f
                UiKit.fitted(if (n > 1) "${Tr.t(r.name)} ×$n" else r.name, 28f, 21f, room).draw(c, fx + 28f, by + 28f, Theme.quality(r.out?.quality))
                if (why != null) UiKit.reason(c, why, fx + 28f, by + 70f, room, lacks = true)
                else if (r.reag.isNotEmpty()) UiKit.reason(c, "Materials for $can", fx + 28f, by + 70f, room)
            } else if (why != null) UiKit.reason(c, why, right - 32f, by + 120f, right - fx - 60f, lacks = true, align = Paint.Align.RIGHT)
        }

        private var greyKey: List<Any?>? = null
        private var greySaid = ""
        /** the model's reason as a sentence, translated; short reagents by their names when they fit on the line */
        private fun whyGrey(why: String, ov: M.Overview?, r: M.Recipe, n: Int, counts: Map<Int, Int>): String {
            val key = listOf(why, r, n, counts, Tr.lang())
            if (key == greyKey) return greySaid
            greyKey = key
            greySaid = when {
                why == "missing reagents" -> {
                    val short = M.lines(r, n, counts).filter { it.short > 0 }
                    val p = UiKit.bodyPaint(22f)
                    listOf(true, false).map { full -> Tr.t("Missing") + ": " + short.joinToString(", ") { (if (full) "${it.short} " else "") + Tr.t(it.reagent.name ?: "…") } }
                        .firstOrNull { short.isNotEmpty() && p.measureText(it) <= 620f } ?: Tr.t("Missing reagents")
                }
                why == "cooldown" -> Tr.t((ov?.word("cooldown", "Cooldown remaining:") ?: "Cooldown remaining:") + " " + M.duration(r.cooldown))
                why.startsWith("requires ") -> Tr.t((ov?.word("requires", "Requires: %s") ?: "Requires: %s").substringBefore("%s")) +
                    r.req.filter { !it.met }.joinToString(", ") { Tr.t(it.name) }
                else -> Tr.t(why.replaceFirstChar { it.uppercase() })
            }
            return greySaid
        }

        // ---- the filter's menu under its button: the game's lines (the item-slot line is not in this build). The cursor is on them while it
        // is open; B, or a tap anywhere else, closes it
        private fun drawFilter(c: Canvas, ov: M.Overview?, book: M.Book, w: Float) {
            val lines = listOf((ov?.word("skillUp", "Has skill up") ?: "Has skill up") to onlySkillUp,
                (ov?.word("makeable", "Have Materials") ?: "Have Materials") to onlyMakeable)
            val left = if (level == 3) 16f else w - 536f
            val box = RectF(left, 150f, left + 520f, 150f + 24f + lines.size * 92f)
            // a touch anywhere else closes it (added first, so the rows below win)
            hits.add(Hit(RectF(0f, -RoomTabRow.DY, width.toFloat(), height.toFloat())) { shutFilter() })   // the whole view
            val inner = UiKit.menu(c, box, solid = true)
            for ((i, l) in lines.withIndex()) {
                val r = RectF(inner.left, inner.top + i * 92f, inner.right, inner.top + (i + 1) * 92f)
                UiKit.check(c, r.left + 44f, r.centerY(), 52f, l.second)
                UiKit.fitted(l.first, 27f, 20f, r.width() - 110f, two = true).draw(c, r.left + 92f, r.centerY(), Theme.text)
                val act = { turnFilter(book, i) }
                hits.add(Hit(r, null, act))
                nav(Fk.FilterRow(i), r, act)
            }
        }

        // ---- touch: a tap is the topmost hit; a drag scrolls the pane it started in
        /** one less / one more on the count box, set by the foot's last drawing */
        var countStep: (Int) -> Unit = {}
        private var downX = 0f; private var downY = 0f; private var lastY = 0f
        private var dragging = false; private var dragPane = 0
        private var longDone = false
        private val longPress = Runnable {
            val k = fingerKey as? Fk.Rec ?: return@Runnable
            if (dragging) return@Runnable
            longDone = true
            flash(k)
            favorite(k.id)
        }
        /** a tap changed the level just now: the second tap of a double tap is not the new page's (it may lie on Create, a star, Track) */
        private var levelTapAt = -1_000_000L
        private var spent = false
        private val twice = ViewConfiguration.get(c).scaledDoubleTapSlop
        private val slop = ViewConfiguration.get(c).scaledTouchSlop

        /** a finger, in the page's coordinates (the page is drawn [RoomTabRow.DY] lower; the tab row's boxes are kept in the same ones) */
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            val e = MotionEvent.obtain(ev).apply { offsetLocation(0f, -RoomTabRow.DY) }
            try { return touch(e) } finally { e.recycle() }
        }

        private fun touch(e: MotionEvent): Boolean {
            // p31: a finger on the tooltip card is the card's (it scrolls a long one; a tap on it keeps it): nothing under it is pressed
            if (tipDrawn != null && tips.scroll.touch(e)) { invalidate(); return true }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    spent = SystemClock.uptimeMillis() - levelTapAt < DOUBLE_TAP_MS && Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) < twice
                    if (!spent) endSlide()
                    downX = e.x; downY = e.y; lastY = e.y; dragging = false
                    fingerKey = if (spent) null else hits.lastOrNull { it.r.contains(e.x, e.y) }?.key
                    if (fingerKey != null) invalidate()
                    dragPane = when { filterOpen -> 0; listBox.contains(e.x, e.y) -> 1; textBox.contains(e.x, e.y) -> 2
                        railBox.contains(e.x, e.y) -> 3; else -> 0 }
                    // a finger HELD on a recipe: it is marked / unmarked as a favorite (Select's touch twin); its tap does not follow
                    longDone = false
                    removeCallbacks(longPress)
                    if (!filterOpen && fingerKey is Fk.Rec) postDelayed(longPress, LONG_PRESS_MS)
                    if (search.hasFocus()) { search.clearFocus()
                        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0) }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && dragPane != 0 && Math.abs(e.y - downY) > slop) { dragging = true; fingerKey = null; removeCallbacks(longPress) }
                    if (dragging) {
                        val dy = lastY - e.y
                        // (each drawing keeps the scroll inside its list)
                        if (dragPane == 1) listScroll = maxOf(0f, listScroll + dy)
                        else if (dragPane == 3) railScroll = maxOf(0f, railScroll + dy)
                        else detailScroll = maxOf(0f, detailScroll + dy)
                        invalidate()
                    }
                    lastY = e.y
                }
                MotionEvent.ACTION_UP -> {
                    fingerKey = null
                    removeCallbacks(longPress)
                    if (!dragging && !longDone && !spent) {
                        val h = hits.lastOrNull { it.r.contains(e.x, e.y) }
                        // p31: a tap anywhere else closes the card, and then does what it always did (a recipe is picked by one tap)
                        if (tipKey() != null && h?.key != tipKey()) closeTip()
                        val was = level
                        h?.let { flash(it.key); it.act(); syncTipB() }
                        if (level != was) levelTapAt = SystemClock.uptimeMillis()
                    }
                    longDone = false
                    invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { fingerKey = null; removeCallbacks(longPress); longDone = false; invalidate() }
            }
            return true
        }
    }

    /**
     * THE SLIDE BETWEEN TWO LEVELS (the owner: "a menu that like, starts larger and shifts smaller to the left as each level is open"), 150 ms.
     * Stutter is the top priority, so both pages are recorded ONCE as layers, and a frame of the slide only moves, clips and fades those:
     * nothing is measured, laid out or made in it. The touches and the cursor are the new page's from its first frame.
     */
    @androidx.annotation.RequiresApi(29)
    private class LevelSlide {
        private var lower = android.graphics.RenderNode("prof lower")        // the level with the wider first column
        private var upper = android.graphics.RenderNode("prof upper")
        private val left = android.graphics.RenderNode("prof left")
        private var w = 0; private var h = 0; private var edge = 0f; private var shift = 0f; private var top = 0f
        init { lower.setUseCompositingLayer(true, null); upper.setUseCompositingLayer(true, null); left.setUseCompositingLayer(true, null) }

        private inline fun record(n: android.graphics.RenderNode, w: Int, h: Int, draw: (Canvas) -> Unit) {
            n.setPosition(0, 0, w, h)
            val c = n.beginRecording(w, h)
            try { draw(c) } finally { n.endRecording() }
        }
        /** the page as it stands, before the level changes; [isUpper] = it is the higher level of the two */
        fun before(isUpper: Boolean, w: Int, h: Int, draw: (Canvas) -> Unit) { this.w = w; this.h = h; record(if (isUpper) upper else lower, w, h, draw) }
        /** the page the level changed to; [edge] = where the higher level's right part begins, [shift] = how far the lower's column goes left */
        fun after(isUpper: Boolean, edge: Float, shift: Float, top: Float, draw: (Canvas) -> Unit) {
            this.edge = edge; this.shift = shift; this.top = top
            record(if (isUpper) upper else lower, w, h, draw)
            record(left, w, h) { c -> c.clipRect(0f, top, edge, h.toFloat()); c.drawRenderNode(upper) }
        }
        /** [k] 0 = the lower level alone, 1 = the higher one */
        fun draw(c: Canvas, k: Float) {
            val fw = w.toFloat(); val fh = h.toFloat(); val x = fw + (edge - fw) * k
            c.save(); c.clipRect(0f, 0f, fw, top); c.drawRenderNode(lower); c.restore()
            c.save(); c.clipRect(0f, top, x, fh); c.translate(-shift * k, 0f); c.drawRenderNode(lower); c.restore()
            c.save(); c.clipRect(0f, top, x, fh); left.setAlpha(k); c.drawRenderNode(left); c.restore()
            c.save(); c.clipRect(x, top, fw, fh); c.translate(x - edge, 0f); c.drawRenderNode(upper); c.restore()
        }
    }

    // ------------------------------------------------------------ the controller (SPEC 5)

    /** the room was entered: hold the controller (MainActivity calls this); one tap, never repeated within 1.5 s */
    fun enter() {
        hidden = false
        enterHold()
        // fix/professions-1610: entered from the tracker's recipe (A / a second touch on its row): its page, the recipe chosen
        wantRecipe?.let { (p, id) -> wantRecipe = null; applyRecipe(p, id) }
    }

    /** the recipe the tracker asked for, applied once the entry has run ([enter]) */
    private var wantRecipe: Pair<Int, Int>? = null

    /**
     * fix/professions-1610: THE TRACKER'S RECIPE (A on a tracked recipe's row, Home's map module): its profession's page (as last seen when
     * it is not open in the game: no game action), the recipe chosen and its category on the rail. [entering] = the host is showing the
     * room now (its entry, a frame later, picks the page first: the recipe is applied after it)
     */
    fun showRecipe(prof: Int, id: Int, entering: Boolean) {
        if (entering) wantRecipe = prof to id
        applyRecipe(prof, id)
    }

    /** feat/levelsmith-hide: profession [prof]'s Guide tab (A on the tracked guide's row, or on Home's focused guide), its step's recipe
     *  chosen beside it; a profession whose guide is not here shows its page as last chosen */
    fun showGuide(prof: Int, entering: Boolean) {
        if (entering) wantRecipe = prof to 0
        applyRecipe(prof, 0)
    }

    private fun applyRecipe(prof: Int, id: Int) {
        if (ProfessionsStore.book(prof) == null) return
        goTo(prof)
        val book = ProfessionsStore.book(prof) ?: return
        if (id == 0) {                          // the Guide (showGuide); a profession whose guide is not here: its page as last chosen
            if (guideOf(book) != null) { if (searching()) { quietly(""); searchFrom = 0 }; openEntry(book, M.GUIDE) }
            return
        }
        if (book.recipe(id) == null) return
        showRecipe(book, id)
        openAt(book, id)
    }

    private fun enterHold() {
        // #541: back from the enchant's item pick, the game's window still on the enchant's page: the room stays on that page, its
        // recipe chosen, its search and scroll (the hold below is the page's), and the window is never re-opened on its book
        val pickBack = M.keepsPickPage(pickOpen, viewed, ProfessionsStore.overview); pickOpen = false
        // feat/professions-pass (the user, 2026-12-07: "when opening leatherworking its opening the base professions tab instead of the
        // specific tradeskill window"): a profession the game has open is the page the room comes up on (the host's showProfession
        // ran a frame before this posted entry, which then put the room back on the book and its quiet window dropped the page)
        if (!pickBack) toTop()                             // the room comes up on a page's first level
        val page = if (pickBack) viewed else M.entryPage(ProfessionsStore.overview, closingAt != 0L)
        val t = M.enterTap(ProfessionsStore.overview, page == 0)
        if (t == null) { if (page != 0) goTo(page); return }
        val mode = if (page == 0) "book" else "page"
        val now = SystemClock.uptimeMillis()
        if (page != 0) goTo(page)                          // the page at once, whatever the hold's tap does
        if (mode == modeSent && now - modeSentAt < MODE_WAIT) return
        if (!send(t)) return
        modeSent = mode; modeSentAt = now
        // USER'S ANSWER (2026-09-30 ~14:45): entering the room opens the game's Professions window on its BOOK, hidden, with the
        // game's own Professions button (one touch = that one game action). The game readies its tab bar only when its window
        // first shows its book; straight onto a recipe page its tab code throws and its error window pops. Leaving closes it.
        // The game's button lands on its book only the first time after a reload; later it reopens its window where it was, and
        // its own show code may open a profession. The window is hidden, so the ROOM shows its book (the user's answer, "opens
        // the book"), and does not follow the game's own jumps for a moment. No extra game action.
        // ONLY ONCE THE ROOM HOLDS THE CONTROLLER (2026-09-30 22:49: the Calendar room still held it, the capture could not hide
        // the window and it showed on the top screen): the book tap waits for the addon's yes to the hold (or for `held` after
        // its retry), at most BOOK_WAIT; then never.
        if (pickBack) { quietUntil = now + ENTRY_QUIET; goTo(viewed); return }
        // the profession the game has open: its page, no book tap (the game's window is already on that page) and no quiet window
        if (page != 0) return
        goTo(0); quietUntil = now + ENTRY_QUIET
        bookPendingAt = now
    }

    /**
     * #541: the enchant's item pick ended while neither this room nor the Bags room shows (the item picked in the Character room, or
     * the pick stopped from Home): the game's window left open for it ([leave] for the pick closed nothing) is closed the leave's way,
     * ONE click of the room's close cell. The controller already went back on the pick (its `free`), so no second `free`: another
     * room may hold it now. Nothing when no window was left open. Returns true when the close tap went out.
     */
    fun pickEndedAway(): Boolean {
        if (!pickOpen) return false
        pickOpen = false
        val sent = send(M.closeTap(ProfessionsStore.overview))
        Log.i(TAG, "pickEndedAway: the enchant's pick ended in another room: close ${if (sent) "sent" else "NOT sent"}")
        return sent
    }

    /**
     * Issue 694 (and 669 / 670: "cant select proffesions", the log: "PROFESSIONS has no controller hold" and A going to the game): the
     * host's exit guard found the room shown with NOBODY holding the controller. Out of a fight (the host checks), every RETRY_MS, the
     * room asks for its hold again: ONLY the hold's tap (the add-on's ctl `book` / `page`, no game action). It never re-sends the book
     * tap (the entry's one game action): an entry still fresh sends it on the hold's yes as before; a stale one never does (the
     * add-on's await then takes after its moment, and a finger or A on a profession opens it). Returns true when the tap went out.
     */
    fun guardReask(): Boolean {
        val ov = ProfessionsStore.overview ?: return false
        if (!isShown || kbOpen || leaveForPick || ov.held) return false
        val t = M.enterTap(ov, viewed == 0) ?: return false
        if (!send(t)) return false
        modeSent = if (viewed == 0) "book" else "page"; modeSentAt = SystemClock.uptimeMillis()
        Log.i(TAG, "guard re-ask: no controller hold, asked again (${modeSent})")
        return true
    }

    /** uptime ms of the shared controller's last holder change (MainActivity); 0 = unknown */
    var lastHandOverAt: () -> Long = { 0L }

    /** the entry's book tap, once (see [enter]); only while the room is shown and the entry is fresh */
    private fun sendBook() {
        val at = bookPendingAt
        if (at == 0L) return
        val now = SystemClock.uptimeMillis()
        if (!isShown || now - at > BOOK_WAIT) { bookPendingAt = 0L; return }
        // b97 (Home as integrator; b94 23:41:54.801): a tap ~0.2 s after the bar let the controller go landed on the game's park
        // point and the window never opened. The book tap waits until the hand-over has settled (still ONE tap, never repeated)
        val settle = HANDOVER_SETTLE - (now - lastHandOverAt())
        if (settle in 1..HANDOVER_SETTLE) { postDelayed({ sendBook() }, settle); return }
        if (send(M.bookTap(ProfessionsStore.overview))) {
            bookPendingAt = 0L
            bookSentAt = now; quietUntil = now + ENTRY_QUIET
        }
    }

    /**
     * The room is being left, any way but B (MainActivity calls this): close the profession as the game would, with ONE secure
     * click on the game's own close button, which also hands the controller back; with nothing open, just hand it back (`free`).
     * If the close tap is not answered (a lost tap), the controller is handed back anyway: the game's window then shows and the
     * game's own B still closes it. A game action is never repeated.
     */
    fun leave() {
        shopSync(leaving = true)                                    // the Guide tab's shopping list ends with the room (B too)
        if (tipKey() != null) tipShut = focus
        bOurs = false; bGivenAt = 0L; bToldAt = System.currentTimeMillis()    // p31: the leave's `free` gives B back in the add-on too
        hidden = true; early.clear(); pickNow()
        modeSent = null
        bookPendingAt = 0L
        val forPick = leaveForPick; leaveForPick = false
        // IN A FIGHT the leave is Interact's (capture i81; Home taps its leave cell, which clicks this room's spec.leave = the game's
        // close button, so a craft keeps running): the room sends nothing of its own there, and never retries
        if (ProfessionsStore.overview?.combat == true) { leftByB = false; closingAt = 0L; return }
        if (leftByB) { leftByB = false; return }
        val ov = ProfessionsStore.overview
        // #541: into the Bags room for the enchant's item: the controller let go, never the game's close (the pick is the enchant's)
        if (forPick) { pickOpen = true; send(M.freeTap(ov)); return }
        val close = M.closeTap(ov, SystemClock.uptimeMillis() - bookSentAt < ENTRY_QUIET)
        if (close != null && send(close)) {
            val at = SystemClock.uptimeMillis(); closingAt = at
            board.postDelayed({ if (closingAt == at) { closingAt = 0L; send(M.freeTap(ProfessionsStore.overview)) } }, CLOSE_WAIT)
            return
        }
        send(M.freeTap(ov))
    }

    /**
     * THE GENERIC SELF-HEAL (tracking's yes under the user's delegation, 2026-09-30: "no room can keep the controller after it's
     * left"): Home calls this when a CURRENT interact document names "professions" as the holder while the room is not on screen
     * (at most once per 2 s). ONE `free` tap: the addon hands the shared capture back. NO GAME ACTION: it neither opens nor closes
     * the game's window and presses nothing in the game, whatever this view believes about held / shown. (If the game's window
     * was left open, it then shows on the top screen, and the game's own B closes it, as after a lost close tap.)
     * Returns true when the tap went out; one log line either way.
     */
    fun freeAgain(): Boolean {
        bookPendingAt = 0L; modeSent = null
        val sent = send(M.freeTap(ProfessionsStore.overview))
        Log.i(TAG, "freeAgain: free ${if (sent) "sent" else "NOT sent (no pad, no free column, or the live gate refused)"}")
        return sent
    }

    /**
     * A LIVE press relayed for this room while it is NOT shown (MainActivity checks both): the addon still holds the controller,
     * e.g. the app was killed while the room held it. The player's own press hands it back (M.orphanFree): one no-action tap.
     */
    fun orphanPress() {
        val now = SystemClock.uptimeMillis()
        if (send(M.orphanFree(ProfessionsStore.overview, now, orphanFreeAt))) orphanFreeAt = now
    }

    /** a press the addon relayed ({"type":"profpad"}); only while this room is shown (MainActivity checks) */
    fun onPad(msg: org.json.JSONObject) {
        val n = msg.optInt("n", -1)
        if (n == lastPadN) return                           // the same press seen twice
        lastPadN = n
        if (msg.has("lost")) {
            // capture v8 (Interact, 2026-10-01): in a fight the capture keeps the room's controller, and B leaves through the
            // capture itself ("lost" B), the same as B to Home. Leaving then closes the game's window the room's way (one secure
            // click), as every leave does: that is what the player's B meant
            if (msg.optString("lost") == "B") { onLeave(); return }
            board.invalidate(); return
        }
        val k = msg.optString("k")
        // B was the game's own close button: the game has closed its window and the controller went back with "B"
        // (a level opened just before: its `page` may still be on its way and would take the controller again for a room already left.
        // Taps go out in order, so this `free` lands after it)
        if (k == "BACK") {
            if (bOurs) send(M.freeTap(ProfessionsStore.overview))
            leftByB = true; closeKb(); onLeave(); return
        }
        // the keyboard (its voice page) is up: its presses are the app's own reader's ([onPadKey]); the relayed copy is dropped
        // each of them once, the one that closed it too, although the keyboard is gone when it comes ([owed])
        val now = SystemClock.uptimeMillis()
        owed.removeAll { now - it.second > OWED_MS }
        val mine = owed.indexOfFirst { it.first == k }
        if (mine >= 0) owed.removeAt(mine)
        if (kbOpen || mine >= 0) return
        // LB / RB: the next tab, as the game's own tab indicators (capture version 4); the host drops this relayed copy while the app's
        // own reader delivers them ([shoulder])
        if (k == "PADLSHOULDER" || k == "PADRSHOULDER") { shoulder(k == "PADRSHOULDER"); return }
        board.endSlide()
        // the level just changed and is not drawn yet: the press waits for it (B needs nothing of the page)
        if (early.isNotEmpty() || (board.stale && k != "PAD2")) { early.add(k); board.invalidate(); return }
        pressed(k)
    }

    private fun shutFilter() {
        filterOpen = false
        if (focus is Fk.FilterRow) focus = Fk.Filter
        syncTipB(); board.invalidate()
    }

    private fun pressed(k: String) {
        if (kbOpen) return
        if (filterOpen) {                                                 // its menu has the cursor
            val at = (focus as? Fk.FilterRow)?.i
            when (k) {
                "PADDUP", "PADDDOWN" -> { focus = Fk.FilterRow(if (at == null) 0 else (at + if (k == "PADDUP") -1 else 1).coerceIn(0, 1)); board.invalidate() }
                "PAD1" -> if (at != null) board.nav.firstOrNull { it.key == focus }?.act?.invoke() else { focus = Fk.FilterRow(0); board.invalidate() }
                "PAD2" -> shutFilter()
            }
            return
        }
        if (focus == null || board.nav.none { it.key == focus }) {       // not drawn yet (the glow is drawn from the start)
            focus = startTarget()
            if (focus is Fk.Rec) lastRow = focus
            keepInView(); rest()
        }
        when (k) {
            "PADDUP" -> moveOpen(0, -1); "PADDDOWN" -> moveOpen(0, 1); "PADDLEFT" -> moveOpen(-1, 0); "PADDRIGHT" -> moveOpen(1, 0)
            // A / X / Y: the button they perform shows DOWN at once (board.flash, the drawing only; the user 2026-10-07)
            "PAD1" -> { val f = focus; board.nav.firstOrNull { it.key == f }?.act?.let { board.flash(f); it() } }   // A
            // B: the tooltip card first (p31), then one level back (issue 752), from the page's first level Home
            "PAD2" -> if (tipKey() != null) closeTip() else if (viewed != 0 && level > minLevel()) goBack()
                else if (!bComing()) onLeave()          // (a B pressed before the add-on gave B back: the next one is the game's own close)
            // X on the search box: its voice page (Voice typing off: X is Create there too, as before)
            "PAD3" -> if (focus == Fk.Search && VoiceUi.micShown(context)) openKb(voice = true)
                else if (viewed != 0 && xMakes()) board.nav.firstOrNull { it.key == Fk.Create }?.act?.let { board.flash(Fk.Create); it() }   // X = Create
            // Y: By type / By skill on the first page, Track recipe on an open recipe
            "PAD4" -> if (viewed != 0 && level == 1 && ProfessionsStore.book(viewed) != null) turnSort() else if (viewed != 0) board.nav.firstOrNull { it.key == Fk.Track }?.act?.let { board.flash(Fk.Track); it() }     // Y = Track
            // Select (add-on p29 holds it for the room): the recipe under the cursor marked / unmarked as a favorite
            "PADBACK" -> (focus as? Fk.Rec)?.let { board.flash(it); favorite(it.id) }
                // fix/professions-1610: on the recipe's own side (Track, Create, the count) Select turns the header's star (its glyph shows
                // there); on the rail, the tabs or the search it does nothing, as before
                ?: (if (onDetail() && viewed != 0 && level >= 2) ProfessionsStore.book(viewed)?.let { b -> chosen[b.id] }?.let { favorite(it) } else null)
        }
        board.invalidate()
        syncTipB()
    }

    /**
     * L / R from the app's own reader (the host's direct route; a relayed LB / RB the same): the tab before / after, no wrap (the game's
     * tab indicators stop at the ends: [M.nextTab]), never while the keyboard is up. From the tab row the cursor moves with the tab;
     * from the page it goes to the new page's own start ([startTarget], at the next draw)
     */
    fun shoulder(right: Boolean) {
        if (kbOpen) return
        val to = M.nextTab(ProfessionsStore.overview, viewed, if (right) 1 else -1) ?: return
        val onRow = focus is Fk.Tab
        select(to)
        focus = if (RoomTabRow.lands(onRow, to) != null) Fk.Tab(to) else null
        board.invalidate()
    }

    /**
     * Where the glow starts (the user, LATER 19 via Home: "when opening to a page that has tabs and something already highlighted
     * because its selected, that feels like a really great natural starting point for the cursor"): on a page its chosen recipe
     * (the row the game shows selected), on the book the selected tab; else the first target, as before.
     */
    private fun startTarget(): Fk? {
        val nav = board.nav
        fun has(k: Fk) = nav.any { it.key == k }
        val book = if (viewed != 0) ProfessionsStore.book(viewed) else null
        if (book != null) {
            if (level == 1) Fk.Cat(railOf(book)).takeIf { has(it) }?.let { return it }
            else {
                if (level == 2 && has(Fk.Guide)) return Fk.Guide
                chosen[viewed]?.let { Fk.Rec(it) }?.takeIf { has(it) }?.let { return it }
                nav.firstOrNull { isRow(it.key) }?.let { return it.key }
            }
            // an empty list (no favorites yet, nothing found): never the tab row, a Left there would open the next tab
            if (has(Fk.Search)) return Fk.Search
        }
        return Fk.Tab(viewed).takeIf { has(it) } ?: firstTarget()
    }

    private fun firstTarget(): Fk? {
        val nav = board.nav
        return if (viewed == 0) nav.firstOrNull { it.key is Fk.Btn }?.key
        else (nav.firstOrNull { isRow(it.key) } ?: nav.firstOrNull { it.key is Fk.Cat }
            ?: nav.firstOrNull { it.key == Fk.Search } ?: nav.firstOrNull { it.key == Fk.Create })?.key
    }

    /** b117 (the user 2026-10-07 on Character: "the character tabs auto open to the tab that the cursor is on- I REALLY like this and want to make the other tabs consistent"): the cursor that lands on a tab opens it, as A did (one open per landing; select's own wait guards a repeat) */
    private fun moveOpen(dx: Int, dy: Int) {
        val was = focus
        move(dx, dy)
        val now = focus
        // the cursor stays on the tab it landed on (goTo forgets the page's cursor: its start would be the page's chosen recipe)
        if (now is Fk.Tab && now != was && now.id != viewed) { select(now.id); focus = now }
        else rest()                                        // a recipe the cursor rests on is chosen a moment later
    }

    private fun move(dx: Int, dy: Int) {
        val nav = board.nav
        val f = focus ?: return
        val rows = nav.filter { isRow(it.key) }
        val cats = nav.filter { it.key is Fk.Cat }
        fun has(k: Fk) = nav.any { it.key == k }
        fun toFoot() { focus = listOf(Fk.All, Fk.Create).firstOrNull { has(it) } ?: f }
        /** into the page: its open entry's card, or its list */
        fun toRows() {
            focus = if (level == 1 && viewed != 0) startTarget()?.takeIf { it is Fk.Cat } ?: cats.firstOrNull()?.key ?: f
                else lastRow?.takeIf { has(it) } ?: chosen[viewed]?.let { Fk.Rec(it) }?.takeIf { has(it) } ?: rows.firstOrNull()?.key ?: f
        }
        // THE TABS ON TOP (RoomTabRow): Up from the page's top reaches the open tab; nothing on the page leads sideways to them any more
        fun toTabs() { focus = Fk.Tab(viewed).takeIf { has(it) } ?: f }
        when (f) {
            is Fk.Btn -> {                                     // the book's live buttons, in the order drawn
                val btns = nav.filter { it.key is Fk.Btn }
                val i = btns.indexOfFirst { it.key == f }
                val next = btns.getOrNull(i + 1)?.key as? Fk.Btn
                when {
                    // right: its neighbour, else the card's Forget (p23)
                    // (a small card has none: the next small card's button beside it)
                    dx > 0 -> focus = if (next != null && next.id == f.id) next else Fk.Forget(f.id).takeIf { has(it) } ?: besideCard(f, 1) ?: f
                    dy > 0 -> btns.getOrNull(i + 1)?.let { focus = it.key }
                    dy < 0 -> btns.getOrNull(i - 1)?.let { focus = it.key } ?: toTabs()
                    (btns.getOrNull(i - 1)?.key as? Fk.Btn)?.id == f.id -> focus = btns[i - 1].key
                    else -> focus = besideCard(f, -1) ?: btns.getOrNull(i - 1)?.key ?: f
                }
            }
            is Fk.Forget -> {                                  // p23: a main card's Forget - left its card's buttons
                val forgets = nav.filter { it.key is Fk.Forget }
                val i = forgets.indexOfFirst { it.key == f }
                when {
                    dx < 0 -> focus = nav.lastOrNull { (it.key as? Fk.Btn)?.id == f.id }?.key ?: f
                    dy < 0 && i == 0 -> toTabs()
                    dy != 0 -> forgets.getOrNull(i + dy)?.let { focus = it.key }
                }
            }
            is Fk.Tab -> {                                     // the glow walks the row; landing opens the tab (moveOpen, b117)
                val tabs = nav.filter { it.key is Fk.Tab }
                val i = tabs.indexOfFirst { it.key == f }
                when {
                    dx != 0 -> tabs.getOrNull(i + dx)?.let { focus = it.key }          // along the row, no wrap
                    // Down into the page: the book's first button; a page's search box, else its list, else Track (Up: nothing)
                    dy > 0 -> focus = if (viewed == 0) nav.firstOrNull { it.key is Fk.Btn }?.key ?: f
                                      else if (has(Fk.Search)) Fk.Search else firstTarget() ?: f
                }
            }
            Fk.Search -> when {                                // the search box: down to the page, right to the filter, up to the tabs
                dy > 0 -> toRows()
                dy < 0 -> toTabs()
                dx > 0 && level < 3 -> focus = Fk.Filter
                dx < 0 && level == 3 -> focus = Fk.Filter      // (on an open recipe the filter stands before the glass)
                dx > 0 -> if (has(Fk.Made)) focus = Fk.Made
            }
            Fk.Filter -> when {
                dy > 0 -> toRows()
                dy < 0 -> toTabs()
                dx < 0 && level < 3 -> focus = Fk.Search
                dx > 0 && level == 3 -> focus = Fk.Search
            }
            is Fk.FilterRow -> {}                              // (pressed)
            // LEVEL 1: the entries, two columns by type, one by skill; Up from the top: the search box
            is Fk.Cat -> {
                val i = cats.indexOfFirst { it.key == f }; val cols = if (bySkill) 1 else 2
                when {
                    dy < 0 && i < cols -> focus = Fk.Search
                    dy < 0 -> focus = cats[i - cols].key
                    dy > 0 -> cats.getOrNull(i + cols)?.let { focus = it.key }
                        ?: run { if (i / cols < cats.lastIndex / cols) focus = cats.last().key }
                    dx > 0 && i % cols < cols - 1 -> cats.getOrNull(i + 1)?.let { focus = it.key }
                    dx < 0 && i % cols > 0 -> focus = cats[i - 1].key
                }
            }
            // LEVEL 2: Up / Down through the list, then the foot. LEVEL 3: they step through the recipes; Right goes into the open one
            is Fk.Rec, Fk.Guide, Fk.GuideMats, Fk.GuideTrain, Fk.GuideTrack, is Fk.GuideKey -> {
                val i = rows.indexOfFirst { it.key == f }
                when {
                    dy < 0 && i <= 0 -> { lastRow = f; if (has(Fk.Search)) focus = Fk.Search else toTabs() }
                    dy < 0 -> focus = rows[i - 1].key
                    dy > 0 -> { val next = rows.getOrNull(i + 1); if (next != null) focus = next.key else { lastRow = f; toFoot() } }
                    dx > 0 && level == 3 && has(Fk.Made) -> { lastRow = f; focus = Fk.Made }
                }
            }
            // LEVEL 3, the open recipe: the item, its words when they are longer than their place, the reagents, Track, the foot; Left goes
            // from the reagents to the item, from there to the list
            Fk.Made, Fk.Text, is Fk.Reag, Fk.Track -> {
                val stops = nav.filter { isTipStop(it.key) || it.key == Fk.Text || it.key == Fk.Track }
                    .sortedBy { when (it.key) { Fk.Made -> 0; Fk.Text -> 1; Fk.Track -> 3; else -> 2 } }
                val i = stops.indexOfFirst { it.key == f }
                val before = detailScroll
                if (f == Fk.Text && dy != 0) detailScroll = (detailScroll + dy * 3 * TEXT_PITCH).coerceIn(0f, maxOf(0f, board.detailHeight - board.textBox.height()))
                when {
                    detailScroll != before -> {}                                              // the words went a few lines on
                    dx < 0 && f is Fk.Reag -> focus = Fk.Made
                    dx < 0 -> toRows()
                    dx > 0 && f !is Fk.Reag -> stops.firstOrNull { it.key is Fk.Reag }?.let { focus = it.key }
                    dy < 0 -> stops.getOrNull(i - 1)?.let { focus = it.key } ?: toTabs()
                    dy > 0 -> stops.getOrNull(i + 1)?.let { focus = it.key } ?: toFoot()
                }
            }
            Fk.All -> when { dx > 0 && has(Fk.Count) -> focus = Fk.Count; dx < 0 || dy < 0 -> toRows() }
            Fk.Count -> when {                                 // left / right change the count; up leaves it (SPEC 5)
                dx != 0 -> board.countStep(dx)
                dy < 0 -> toRows()
                dy > 0 && has(Fk.Create) -> focus = Fk.Create  // my addition: the SPEC gives no other way from the count to Create
            }
            Fk.Create -> when { dx < 0 && has(Fk.Count) -> focus = Fk.Count; dy < 0 -> toRows() }
        }
        if (isRow(focus)) lastRow = focus
        if (focus != f) tipShut = null                     // p31: another stop: its card shows
        keepInView()
    }

    /** the Overview's small cards stand side by side (the three at the bottom): the first button of the one [dx] beside [f]'s card */
    private fun besideCard(f: Fk.Btn, dx: Int): Fk? {
        val at = board.nav.firstOrNull { it.key == f } ?: return null
        val row = board.nav.filter { it.key is Fk.Btn && (it.key as Fk.Btn).id != f.id && kotlin.math.abs(it.r.centerY() - at.r.centerY()) < 180f &&
            (if (dx > 0) it.r.left >= at.r.right else it.r.right <= at.r.left) }
        val next = (if (dx > 0) row.minByOrNull { it.r.left } else row.maxByOrNull { it.r.left })?.key as? Fk.Btn ?: return null
        return row.filter { (it.key as Fk.Btn).id == next.id }.minByOrNull { kotlin.math.abs(it.r.centerY() - at.r.centerY()) }?.key
    }

    /** scroll the list so the glow is in view */
    private fun keepInView() {
        val f = focus ?: return
        val n = board.nav.firstOrNull { it.key == f } ?: return
        if (isRow(f)) {
            val view = board.listBox.bottom - LIST_TOP
            if (n.top < listScroll) listScroll = n.top
            else if (n.top + n.h > listScroll + view) listScroll = n.top + n.h - view
        } else if (f is Fk.Cat) {
            val view = board.railBox.bottom - CAT_TOP
            if (n.top < railScroll) railScroll = n.top
            else if (n.top + n.h > railScroll + view) railScroll = n.top + n.h - view
        }
    }

    // ------------------------------------------------------------ actions

    /**
     * p29 FAVORITES: mark / unmark recipe [id] (Select on it, or a finger held on it). The add-on marks its SELECTED recipe, so the
     * recipe is chosen first (its select tap) and the mark goes only when the add-on has it selected or that tap went out. No game
     * action; the book comes back with its `fav`
     */
    private fun favorite(id: Int) {
        val book = ProfessionsStore.book(viewed) ?: return
        val ov = ProfessionsStore.overview
        val t = M.favTap(ov)
        if (t == null || book.foreign) { message = "unavailable"; messageAt = SystemClock.uptimeMillis(); board.invalidate(); return }
        // a finger on another row than the cursor's: the cursor comes to it (Create and the choice are the cursor's recipe)
        if (level == 2 && focus != Fk.Rec(id) && board.nav.any { it.key == Fk.Rec(id) }) { focus = Fk.Rec(id); lastRow = focus }
        if (chosen[book.id] != id) choose(book, id)
        if (ov?.sel != id && selSentFor != id) return
        send(t)
    }

    /** the cursor on the chosen recipe's side of the page (its Track box, its count, Create): Select turns the header's star */
    private fun onDetail(): Boolean = focus.let { it == Fk.Track || it == Fk.All || it == Fk.Count || it == Fk.Create || it == Fk.Text || isTipStop(it) }

    private fun choose(book: M.Book, id: Int) {
        cancelPick()
        chosen[book.id] = id
        lastIn[book.id to railOf(book)] = id
        detailScroll = 0f
        syncSelection()
        board.invalidate()
    }

    /** fix/professions-1610: the recipe into DS Forever's own tracker ([want]) or out of it; nothing is sent to the game.
     *  feat/levelsmith-hide: a recipe tracked here is the focused task (Home's card; latest wins, [TrackedTasks]) */
    private fun track(book: M.Book, r: M.Recipe, want: Boolean) {
        if (book.foreign) return
        if (TrackedRecipes.set(ProfessionsStore.who, book.id, r.id, r.name, r.icon, want) && want) TrackedTasks.focusRecipe(ProfessionsStore.who, r.id)
        board.invalidate()
    }

    /** ONE tap on LevelSmith's [key] (add-on p32), one in flight at a time. True = it went out */
    private fun guidePress(key: String): Boolean {
        val now = SystemClock.uptimeMillis()
        if (guideKey != null && now - guideKeyAt < GUIDE_WAIT) return false
        if (!send(M.guideTap(ProfessionsStore.overview, key))) {
            message = "unavailable"; messageAt = now; board.postInvalidateDelayed(MESSAGE_MS + 50); board.invalidate()
            return false
        }
        guideKey = key; guideKeyAt = now
        board.postInvalidateDelayed(GUIDE_WAIT + 50); board.invalidate()
        return true
    }

    /** another recipe for the step: LevelSmith told, and the room's own choice (what Create makes) with it; the tab stays */
    private fun guideOption(book: M.Book, o: M.GuideOpt) {
        if (o.cur || !guidePress("opt:${o.n}")) return
        railAt[book.id] = M.GUIDE
        if (book.recipe(o.rid) != null) choose(book, o.rid)
    }

    /** feat/levelsmith-hide: this profession's LevelSmith guide into DS Forever's own tracker ([want]: and Home's focused task) or out of it */
    private fun trackGuide(book: M.Book, g: M.Guide, want: Boolean) {
        if (book.foreign) return
        val icon = profession(book.id)?.icon ?: 0
        val doc = if (ProfessionsStore.guide === g) ProfessionsStore.guideDoc() else null
        TrackedTasks.setGuide(ProfessionsStore.who, book.id, g.prof, icon, doc, want)
        board.invalidate()
    }

    private fun countOf(r: M.Recipe, book: M.Book): Int {
        if (r.ench) return 1                                   // one press casts it once, on one item (M.action)
        val range = M.countRange(M.canMake(r, ProfessionsStore.counts, live(book.id)))
        return (count[r.id] ?: 1).coerceIn(range.first, range.last)
    }

    private fun setCount(r: M.Recipe, n: Int) { count[r.id] = n; board.invalidate() }

    // ------------------------------------------------------------ small helpers
    companion object {
        /**
         * BottomSync round 3 (the review, 2026-11-26): a rebuilt host whose Professions room is NOT laid back (the game's window closed
         * meanwhile: the adopt rule's Home) while the old one's search keyboard was up - the add-on still keeps B "the room's" (ctl kbd,
         * Professions.lua p24) for a keyboard no view draws any more: told "nokbd" once (its static ctl cell, no game action; the live
         * gate as every tap). True = the tap went out
         */
        fun kbdOff(ctx: Context): Boolean = M.kbdTap(ProfessionsStore.overview, false)?.let { t -> GameInput.tap(ctx, ProfessionsStore.pad(), t.row, t.col) } == true

        // the three levels (issue 752): the slim entries' and the slim recipes' width, where the first page's cards start and their pitch, a
        // recipe's row and how many of them level 2 shows, a slim entry's row (and the lowest it may be, so all fit), the first page's bottom line, a line of the item's words
        const val LV_CATS = 244f
        const val LV_RECS = 300f
        const val CAT_TOP = 164f
        const val CAT_PITCH = 124f
        const val LV_ROW = 104f
        const val LV_SEEN = 5
        const val SLIM_ROW = 64f
        const val SLIM_LOW = 56f
        const val STRIP_H = 48f
        const val TEXT_PITCH = 32f
        /** the Guide's page: how wide a button and a list of materials is at most */
        const val GUIDE_BUTTON = 440f
        const val GUIDE_LIST = 560f
        const val LIST_TOP = 156f
        const val PREFS = "professions_room"
        const val BY_SKILL = "by_skill"
        /** the cursor rests this long on a recipe before it is the chosen one (a quick walk down the list asks the game for none of them) */
        const val PICK_MS = 200L
        /** a select tap's answer is awaited this long before Create may go without it */
        const val SEL_WAIT = 2000L
        /** after this long what the add-on says about B counts, not what it was told */
        const val B_TRUTH_MS = 1500L
        /** the B that closed the keyboard, seen by the host a moment after the keyboard took it */
        const val B_AFTER_KB_MS = 400L
        /** a relayed copy of the keyboard's key comes at most this long after the press */
        const val OWED_MS = 1500L
        /** a Create's document is here by then */
        const val MADE_MS = 1500L
        /** the slide and as long again: a second tap that soon belongs to the first */
        const val DOUBLE_TAP_MS = 300L
        private const val SLIDE_MS = 150f
        private val SORTS = listOf("By type", "By skill")
        private val QUIET = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        /** Enchanting's categories by what is enchanted (its recipes all wear one picture): the game's category id -> an icon */
        private const val ENCHANTING = 333
        private val ENCHANT_KIND = mapOf(2495 to 132664, 2496 to 132606, 2500 to 132543, 2501 to 135280, 2502 to 135276, 2503 to 134952,
            2504 to 134333, 2505 to 133288, 2506 to 133763, 2497 to 132952)
        /** p31: the tooltip card's width over the detail pane */
        const val TIP_W = 470f
        const val LONG_PRESS_MS = 500L
        private const val TAG = "WCPROF"
        private const val MESSAGE_MS = 3000L
        /** a Guide tab press without an answer: the next one may go */
        private const val GUIDE_WAIT = 1500L
        /** the shopping list told to close: not told again for this long (its answer is on its way) */
        private const val SHOP_SHUT_WAIT = 2000L
        /** the open shopping list's first stop: its "Only to the next training" box */
        private const val SHOP_TOP = "box:scope:rank"
        /** the shopping list's rows between two stops of the cursor */
        private const val SHOP_PART = 6
        /** p28: a tracking tap's answer is awaited this long (the button shows pressed meanwhile) */
        private const val GATHER_WAIT = 1500L
        /** the search keyboard's D-pad repeat, as Bags' (DirectPad's rooms) */
        private const val KB_REPEAT_FIRST_MS = 280L
        private const val KB_REPEAT_MS = 70L
        /** Forget's "Tap again" window, and its red over the button (add-on p23) */
        private const val FORGET_ASK_MS = 3000L
        private val FORGET_RED = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 200, 30, 20) }
        private const val OPEN_WAIT = 6000L
        private const val TAP_WAIT = 3000L
        private const val CLOSE_WAIT = 1200L       // the close cell's answer; after it the controller is handed back anyway
        private const val MODE_WAIT = 1500L        // the same hold tap is not sent twice within this
        private const val ENTRY_QUIET = 3000L      // after entering, the game's own profession jumps are not followed
        private const val OPEN_RETRY = 1200L       // an open not answered by then is sent once more
        private const val BOOK_WAIT = 4000L        // the entry's book tap waits this long, at most, for the room to hold
        private const val HANDOVER_SETTLE = 450L   // b97: the book tap is never sent sooner than this after a holder change
        private const val PRESS_MIN_MS = 160L      // a press stays visibly DOWN at least this long (Interact's PressLook rule)

        private val DIFF = intArrayOf(Color.rgb(255, 128, 64), Color.rgb(255, 255, 0), Color.rgb(64, 191, 64), Color.rgb(128, 128, 128))
        fun diffColour(d: Int) = if (d in 0..3) DIFF[d] else Theme.text

        /** [p] made smaller, down to [min], until [text] fits [width] */
        fun fitted(text: String, p: Paint, width: Float, min: Float): Paint {
            while (p.measureText(text) > width && p.textSize > min) p.textSize = p.textSize - 1f
            return p
        }

        /** the game's colour "rrggbb" as sent by the addon, or [def] */
        fun hexColour(hex: String?, def: Int): Int =
            if (hex != null && hex.length == 6) runCatching { Color.parseColor("#$hex") }.getOrDefault(def) else def

        fun fit(text: String, p: Paint, width: Float): String =
            TextUtils.ellipsize(Tr.t(text), android.text.TextPaint(p), maxOf(width, 10f), TextUtils.TruncateAt.END).toString()

        /** words into at most [max] lines of [width]; the last one ellipsized */
        fun wrap(text: String, p: Paint, width: Float, max: Int): List<String> {
            val out = ArrayList<String>()
            var line = ""
            val words = text.split(' ')
            for ((i, word) in words.withIndex()) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (p.measureText(t) <= width || line.isEmpty()) { line = t; continue }
                out.add(line)
                if (out.size == max - 1) { out.add(fit(words.subList(i, words.size).joinToString(" "), p, width)); return out }
                line = word
            }
            if (line.isNotEmpty()) out.add(line)
            return out
        }
    }
}
