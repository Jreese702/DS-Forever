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
    }
    override fun restoreUi(k: Map<String, String>) {
        post {
            onlyMakeable = k["makeable"] == "1"; onlySkillUp = k["skillup"] == "1"
            k["search"]?.let { t -> search.setText(t); search.setSelection(t.length) }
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
    /** a stop in the list at the right: a recipe, the guide card, or a block of the Guide tab */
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
        val onTab = book != null && railOf(book) == M.GUIDE && guideOf(book)?.done == false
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
        && !tipBOn                                                                             // p31: B closes the tooltip card first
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
    /** the add-on was told `kbd` for the card (B the room's) */
    private var tipBOn = false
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
    /** B the room's while a card is up (the add-on's kbd take), the game's again when it goes; only while the room holds the controller and
     *  never in a fight (the take cannot change then: B leaves the room as before), never while the search keyboard has it */
    private fun syncTipB() {
        if (kbOpen) return
        val ov = ProfessionsStore.overview
        val want = tipKey() != null && ov?.held == true && ov?.combat != true
        if (want == tipBOn) return
        val t = M.kbdTap(ov, want)
        if (t != null && send(t)) tipBOn = want else if (!want) tipBOn = false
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
    private var micHit: RectF? = null

    init {
        addView(board, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        search.apply {
            background = UiKit.background { cv, r -> UiKit.searchBox(cv, r, "", "") }
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f)
            ThemeLive.fg(this, Tok.TEXT); ThemeLive.hint(this, Tok.DIM)
            UiKit.asBody(this)
            setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
            // not the full-screen keyboard Android gives a wide screen: the list must stay in view while it filters (seen on the emulator)
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            gravity = Gravity.CENTER_VERTICAL
            setPadding(70, 0, 20, 0)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { listScroll = 0f; board.invalidate() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            })
            setOnEditorActionListener { v, _, _ ->
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus(); true
            }
        }
        // the page is drawn RoomTabRow.DY lower (the tabs on top): the box at the page's 74
        addView(search, LayoutParams(SPLIT.toInt() - 134 - 16, 72).apply { leftMargin = 16; topMargin = 74 + RoomTabRow.DY.toInt() })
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
        if (viewed == 0 || search.visibility != VISIBLE) return
        val ov = ProfessionsStore.overview
        if (ov?.combat == true) { message = "After the fight"; messageAt = SystemClock.uptimeMillis(); board.postInvalidateDelayed(MESSAGE_MS + 50); return }
        if (!kbOpen) {
            send(M.kbdTap(ov, true))
            kbOpen = true; tipBOn = false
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
        kb.stopVoice(restore = false)
        kb.visibility = GONE
        send(M.kbdTap(ProfessionsStore.overview, false))
        tipBOn = false                                              // p31: that nokbd gave B back to the game for the card too
        board.invalidate(); invalidate()
    }

    /** p31: the room left or hidden: the card shut, B the game's again (a `free` resets it in the add-on as well) */
    private fun tipGone() {
        if (tipKey() != null) tipShut = focus
        if (tipBOn && !kbOpen) send(M.kbdTap(ProfessionsStore.overview, false))
        tipBOn = false
    }

    /** Start is the keyboard's Search while it is up (Home asks before the pause wheel takes Start) */
    fun ownsStart(): Boolean = kbOpen && isShown

    private var kbRepeat: String? = null
    private val kbTick = object : Runnable {
        override fun run() { val k = kbRepeat ?: return; kb.press(k); postDelayed(this, KB_REPEAT_MS) }
    }

    /** a controller key from the app's own reader (the host's unclaimed route), only while the keyboard is up */
    fun onPadKey(k: String, down: Boolean) {
        if (!kbOpen || !isShown) return
        val dpad = k == "PADDUP" || k == "PADDDOWN" || k == "PADDLEFT" || k == "PADDRIGHT"
        if (!down) { if (kbRepeat == k) { kbRepeat = null; removeCallbacks(kbTick) }; return }
        kb.press(k)
        if (dpad && kbOpen) { kbRepeat = k; removeCallbacks(kbTick); postDelayed(kbTick, KB_REPEAT_FIRST_MS) }
    }

    /** the search box under the cursor: the gold box over the box itself, A with the keyboard and X with the microphone (on top) */
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        micHit = null
        if (kbOpen || search.visibility != VISIBLE || ProfessionsStore.overview?.held != true || focus != Fk.Search) return
        val r = RectF(search.left.toFloat(), search.top.toFloat(), search.right.toFloat(), search.bottom.toFloat())
        UiKit.focus(c, r)
        micHit = VoiceUi.boxGlyphs(c, r.right - 14f, r.centerY(), 40f, VoiceUi.micShown(context)).mic
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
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
        syncSelection()
        layoutSearch()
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
        // #541: the enchant was cast and the game asks for its item: its pick in the Bags room
        if (live && op == "ench" && msg.optBoolean("ok") && msg.optBoolean("pick")) { leaveForPick = true; if (!onPickItem()) leaveForPick = false }
        // p29 FULL BAGS BEFORE A CRAFT: Make Space ended (`space`): "room" / "back" / "fight" = the recipe with Create under the cursor
        // (the craft is NEVER cast for the player: one hardware press per protected cast - their next A crafts); "de" = the Disenchant
        // grid first, then back here to ask again
        if (op == "space") {
            val res = msg.optString("res")
            if (live && res == "de") { leaveForPick = true; spaceAfter = true; if (!onDisenchant()) { leaveForPick = false; spaceAfter = false } }
            else if (res.isNotEmpty() && viewed != 0) focus = Fk.Create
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
    private fun rail(book: M.Book): List<M.RailEntry> = M.rail(book, ProfessionsStore.counts, live(book.id), filter(), guideOf(book))
    /** LevelSmith's guide for this page (its profession, this character), or null: the card, and the rail's Guide entry */
    private fun guideOf(book: M.Book): M.Guide? = M.guideFor(ProfessionsStore.guide, profession(book.id), ProfessionsStore.who)
    /**
     * the rail entry shown: the one the player picked (kept per profession; a search that hides it shows another meanwhile and gives
     * it back after), else the chosen recipe's category, else the first with recipes (M.railPick). Only a pick is kept
     */
    private fun railOf(book: M.Book, rail: List<M.RailEntry> = rail(book)): Int =
        M.railPick(rail, railAt[book.id], book.recipe(chosen[book.id])?.cat)
    /** the list at the right: the shown rail entry's recipes */
    private fun rows(book: M.Book): List<M.Row> = M.railItems(book, railOf(book), ProfessionsStore.counts, live(book.id), filter())

    /** the chosen recipe of the viewed page; the first of the list when none is chosen yet, as the game does */
    private fun chosenRecipe(book: M.Book, rows: List<M.Row>): M.Recipe? {
        book.recipe(chosen[book.id])?.let { return it }
        // the Guide tab (no recipes of its own): the step's recipe beside it, the tab kept (it is the recipe's category otherwise)
        if (railOf(book) == M.GUIDE) {
            val g = guideOf(book)
            val gr = M.guideRecipe(g, book) ?: return null
            railAt[book.id] = M.GUIDE
            chosen[book.id] = gr.id
            if (g != null && !g.grey && g.crafts > 0 && count[gr.id] == null) count[gr.id] = minOf(g.crafts, M.MAKE_MAX)
            return gr
        }
        val first = rows.firstOrNull { it is M.Row.Item } as? M.Row.Item ?: return null
        chosen[book.id] = first.recipe.id
        return first.recipe
    }

    private fun goTo(id: Int) {
        if (viewed != id) { viewed = id; listScroll = 0f; railScroll = 0f; detailScroll = 0f; filterOpen = false; search.setText(""); lastRow = null; focus = null }
        layoutSearch()
        syncSelection()
        shopSync()
        board.invalidate()
    }

    private fun layoutSearch() {
        val show = viewed != 0 && ProfessionsStore.book(viewed) != null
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
        if (railOf(book) == M.GUIDE && M.guideRecipe(guideOf(book), book)?.id == r.id) {
            choose(book, r.id); focus = Fk.Guide; lastRow = focus; board.invalidate(); return
        }
        showRecipe(book, r.id)
        choose(book, r.id)
        focus = Fk.Rec(r.id); lastRow = focus
        board.postDelayed({ keepInView(); board.invalidate() }, 60)
    }

    /**
     * the rail entry and the list show recipe [rid]: a search or filter that hides it is cleared, and a picked rail entry without it
     * gives way to the recipe's own category (railOf falls back to the chosen recipe's category)
     */
    private fun showRecipe(book: M.Book, rid: Int) {
        if (rows(book).any { it is M.Row.Item && it.recipe.id == rid }) return
        if (filter().query.isNotBlank() || onlyMakeable || onlySkillUp) { search.setText(""); onlyMakeable = false; onlySkillUp = false }
        railAt.remove(book.id); listScroll = 0f; lastRow = null
    }

    /** the no-action tap that makes the addon select the recipe on screen; at most one every 2 s per recipe */
    private fun syncSelection() {
        if (!isShown || viewed == 0) return
        val ov = ProfessionsStore.overview ?: return
        val book = ProfessionsStore.book(viewed) ?: return
        val r = chosenRecipe(book, rows(book)) ?: return
        val t = M.selectTap(ov, book, r) ?: return
        val now = SystemClock.uptimeMillis()
        if (selSentFor == r.id && now - selSentAt < 2000) return
        if (send(t)) { selSentFor = r.id; selSentAt = now }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        // Android's microphone question (the voice page's Allow) hides the whole window until it closes: the search keyboard and its
        // voice page stay for the answer (as Chat's board does), never closed as a room left
        if (visibility != VISIBLE && kb.voiceAsking) { padNow.setActive(isShown); return }
        // BottomSync round 2: a park or a return flips the whole window (a minimize, the lid) - no room left: the filter list and the
        // search keyboard stay as they were (the press feedback still follows what shows)
        if (BottomSync.flipping) { padNow.setActive(isShown); return }
        if (visibility == VISIBLE) refresh() else { filterOpen = false; search.clearFocus(); closeKb(); tipGone() }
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
                    "PAD3" -> if (focus != Fk.Search && viewed != 0 && board.nav.any { it.key == Fk.Create && it.act != null }) Fk.Create else null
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
        var listBox = RectF(); var railBox = RectF(); var detailBox = RectF(); var trackTop = 0f
        private var listHeight = 0f; private var detailHeight = 0f; private var railHeight = 0f

        override fun onDraw(c: Canvas) {
            hits.clear(); nav.clear()
            val w = width.toFloat(); val h = height.toFloat()
            c.drawColor(Theme.ink)
            val ov = ProfessionsStore.overview
            val prof = if (viewed != 0) profession(viewed) else null
            if (viewed != 0 && prof == null) viewed = 0                 // unlearned since: back to the book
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
            UiKit.professionGround(c, RectF(0f, 62f, right, ph), page = viewed != 0)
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
                if (at != null) { keepInView(); postInvalidateOnAnimation() }
            }
            val f = focus ?: return
            val n = nav.firstOrNull { it.key == f } ?: return
            when (f) {
                is Fk.Btn -> {}                                        // professionButton(chosen) draws the game's own glow
                is Fk.Tab -> {}                                        // LATER 19: the tab draws its own cursor (sideTab cursor)
                is Fk.Rec, Fk.Guide, Fk.GuideMats, Fk.GuideTrain, Fk.GuideTrack, is Fk.GuideKey -> { c.save(); c.clipRect(listBox); UiKit.focus(c, n.r); c.restore() }
                is Fk.Cat -> { c.save(); c.clipRect(railBox); UiKit.focus(c, n.r); c.restore() }
                is Fk.Track, Fk.Made, is Fk.Reag -> { c.save(); c.clipRect(detailBox); UiKit.focus(c, n.r); c.restore() }
                Fk.Search -> {}                                        // drawn over the search box itself (dispatchDraw)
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

        // ---- a crafting page (SPEC 4)
        private fun drawPage(c: Canvas, ov: M.Overview?, prof: M.Profession, book: M.Book?, right: Float, h: Float) {
            val (rank, max, mod) = M.pageSkill(prof, book, book != null && live(book.id))
            // in the header (the page is drawn RoomTabRow.DY lower: the bar stays where the header is)
            UiKit.skillBar(c, RectF(right - 430f, 10f - RoomTabRow.DY, right - 20f, 52f - RoomTabRow.DY), fill(rank, max), skillLabel(rank, max, mod), 24f)
            val foot = h - 158f                     // SPEC 4 (UI Art 3ccc4af): the foot ends 35 px over the bar, clear of Home's raised button
            UiKit.paneDivider(c, SPLIT, 62f, foot)
            val rows = if (book != null) rows(book) else emptyList()
            val recipe = if (book != null) chosenRecipe(book, rows) else null
            // the list
            val fx = SPLIT - 72f; val fy = 110f
            if (book != null) {
                // the search box: a stop of the cursor's (A the keyboard, X voice)
                if (search.visibility == VISIBLE) nav(Fk.Search, RectF(16f, 74f, SPLIT - 134f, 146f), { openKb(voice = false) })
                UiKit.trackerButton(c, "filter", fx, fy, 76f, filterOpen)
                hits.add(Hit(RectF(fx - 55.5f, fy - 55.5f, fx + 55.5f, fy + 55.5f)) { filterOpen = !filterOpen; invalidate() })
                drawList(c, book, rows, recipe, foot)
            } else {
                val p = UiKit.bodyPaint(26f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t("${prof.name}'s recipes show here"), SPLIT / 2f, 380f, p)       // UI Art's SPEC (2026-09-30: no Open button)
                c.drawText(Tr.t("once it is open in the game"), SPLIT / 2f, 416f, p)
            }
            if (recipe != null && book != null) drawDetail(c, ov, book, recipe, right, foot)
            drawFoot(c, ov, prof, book, recipe, right, foot)
            if (filterOpen && book != null) drawFilter(c, ov, prof, foot)
        }

        /**
         * THE CATEGORY RAIL (the user's pick, 2026-12-07: option A, "a but also let me mark favorites"): the rail at the left (Favorites
         * first, then every category with recipes; nothing folds), the shown entry's recipes at the right, a favorite's small gold star
         * on its icon in every list it is in. D-pad: Up / Down on the rail changes the entry at once, Right goes into its recipes, Left
         * back to the rail; Select (or a finger held on a recipe) marks / unmarks it (add-on p29 ctl `fav`, kept per character)
         */
        private fun drawList(c: Canvas, book: M.Book, rows: List<M.Row>, recipe: M.Recipe?, foot: Float) {
            val listBot = foot - HINT_H
            railBox = RectF(0f, 150f, RAIL_W + 4f, listBot)
            listBox = RectF(RAIL_W + 12f, 150f, SPLIT - 8f, listBot)
            val rail = rail(book)
            val cur = railOf(book, rail)
            c.save(); c.clipRect(railBox)
            var y = LIST_TOP - railScroll
            for (e in rail) {
                val r = RectF(8f, y, RAIL_W, y + RAIL_ROW - 6f)
                val on = e.id == cur
                UiKit.listLine(c, r, on)
                var tx = r.left + 14f
                // fix/professions-1610 (the user: "It needs to be more obvious with the star like in the ah"): the auction house's own
                // Favorites star (UiKit.favStar, i172) - gold with favorites, grey with none
                if (e.id == M.FAVORITES) { UiKit.favStar(c, r.left + 28f, r.centerY() - 1f, 30f, book.fav.isNotEmpty(), if (book.fav.isNotEmpty()) 255 else 110); tx = r.left + 52f }
                // feat/levelsmith-hide: the Guide entry wears the card's gold mark and the step for a count
                val gd = if (e.id == M.GUIDE) guideOf(book) else null
                if (e.id == M.GUIDE) { guideMark.color = Theme.gold; c.drawRect(r.left + 2f, r.top + 10f, r.left + 7f, r.bottom - 10f, guideMark) }
                val pc = UiKit.numberPaint(20f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
                val cs = if (e.id != M.GUIDE) e.count.toString() else gd?.takeIf { it.steps > 0 && !it.done }?.let { "${it.stepNo}/${it.steps}" } ?: ""
                c.drawText(cs, r.right - 12f, r.centerY() - (pc.ascent() + pc.descent()) / 2f, pc)
                val room = r.right - 12f - pc.measureText(cs) - 8f - tx
                val label = Tr.t(e.name)
                val pn = fitted(label, UiKit.bodyPaint(23f, if (on) Theme.gold else Theme.text), room, 17f)
                c.drawText(fit(label, pn, room), tx, r.centerY() - (pn.ascent() + pn.descent()) / 2f, pn)
                val id = e.id
                val pick = { pickRail(book, id) }
                addHit(railBox, r, Fk.Cat(id), pick)
                nav(Fk.Cat(id), r, pick, y + railScroll - LIST_TOP, RAIL_ROW)
                y += RAIL_ROW
            }
            c.restore()
            railHeight = y + railScroll - LIST_TOP
            UiKit.paneDivider(c, RAIL_W + 8f, 150f, listBot)
            val guide = guideOf(book)
            if (cur == M.GUIDE && guide != null) { drawGuidePage(c, book, guide, recipe, listBot); return }
            c.save(); c.clipRect(listBox)
            y = LIST_TOP - listScroll
            // LevelSmith's card (its add-on's bridge; only for this profession and character): the list's first row
            val guideRec = M.guideRecipe(guide, book)
            if (guide != null) y += drawGuide(c, book, guide, guideRec, recipe, y) + 8f
            for (row in rows) {
                if (row !is M.Row.Item) continue
                val box = RectF(RAIL_W + 18f, y, SPLIT - 16f, y + REC_ROW - 6f)
                val r = row.recipe
                UiKit.listLine(c, box, r.id == recipe?.id)
                if (r.id == guideRec?.id) { guideMark.color = Theme.gold; c.drawRect(box.left + 2f, box.top + 10f, box.left + 7f, box.bottom - 10f, guideMark) }
                val ic = 60f
                UiKit.slot(c, Icons.get(r.icon), box.left + 12f, box.centerY() - ic / 2f, ic)
                // fix/professions-1610: the auction house's favourite column (InteractView's result rows, i172): every row's star, gold when
                // marked, a faint outline when not; Select's glyph over the cursor's row's star (i172b) - Select or a touch on it turns it
                val sx = box.left + 12f + ic + 26f
                UiKit.favStar(c, sx, box.centerY(), 34f, r.id in book.fav)
                if (focus == Fk.Rec(r.id)) UiKit.pad(c, "rev_minus", sx, box.top + 12f, 30f)
                var nameRight = box.right - 16f
                if (row.canMake > 0) {
                    val pc = UiKit.numberPaint(26f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                    val cs = "[${row.canMake}]"
                    c.drawText(Tr.t(cs), nameRight, box.centerY() - 1f - (pc.ascent() + pc.descent()) / 2f, pc)
                    nameRight -= pc.measureText(cs) + 12f
                }
                val colour = diffColour(r.diff)
                val ups = if (r.ups > 1) r.ups.toString() else null
                val pu = UiKit.numberPaint(22f, colour)
                val upsW = if (ups != null) pu.measureText(ups) + 8f else 0f
                val nx = box.left + 12f + ic + 54f
                val pn = fitted(r.name, UiKit.bodyPaint(25f, colour), nameRight - nx - upsW, 19f)
                val name = fit(r.name, pn, nameRight - nx - upsW)
                val cy = box.centerY() - 1f - (pn.ascent() + pn.descent()) / 2f
                c.drawText(Tr.t(name), nx, cy, pn)
                if (ups != null) c.drawText(Tr.t(ups), nx + pn.measureText(name) + 8f, cy, pu)
                val id = r.id
                addHit(listBox, box, Fk.Rec(id)) { choose(book, id) }
                addHit(listBox, RectF(sx - 26f, box.top, sx + 26f, box.bottom), Fk.Rec(id)) { favorite(id) }     // its star: a touch turns it
                nav(Fk.Rec(id), box, { choose(book, id) }, y + listScroll - LIST_TOP, REC_ROW)
                y += REC_ROW
            }
            c.restore()
            listHeight = y + listScroll - LIST_TOP
            if (rows.isEmpty()) {
                val cx = listBox.centerX()
                val p = UiKit.bodyPaint(25f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
                if (cur == M.FAVORITES && filter().query.isBlank()) {
                    // no favorites yet: the hint (the user's ask: "with no favorites, the Favorites entry shows a short hint")
                    c.drawText(Tr.t("No favorites yet"), cx, 300f, p)
                    val ph = UiKit.bodyPaint(21f, Theme.textDim).apply { textAlign = Paint.Align.CENTER }
                    c.drawText(Tr.t(Glyphs.say("Press %s on a recipe,", "select")), cx, 340f, ph)
                    c.drawText(Tr.t("or hold it, to add it here"), cx, 368f, ph)
                } else c.drawText(Tr.t(if (book.recipes.isEmpty()) "No recipes" else "Nothing matches"), cx, 300f, p)
            }
            // the favorite press, under the list (Select's glyph in the player's button set)
            val hy = listBot + HINT_H / 2f
            UiKit.pad(c, "rev_minus", 34f, hy, 38f)
            val ph = UiKit.bodyPaint(21f, Theme.textDim)
            c.drawText(Tr.t("Favorite"), 58f, hy - (ph.ascent() + ph.descent()) / 2f, ph)
        }

        private val guideMark = Paint().apply { style = Paint.Style.FILL }

        /**
         * LEVELSMITH'S CARD (add-on LevelSmith_DSForever, PR 668 by LevelSmith's author, rebased onto the rail layout): what to craft
         * next, what is still missing, the next training. A tap or A chooses its recipe (its category shown, the count box at what the
         * step still needs); one not in the book says why at the foot. B is the room's own B (Home), as on any row. Returns its height.
         */
        private fun drawGuide(c: Canvas, book: M.Book, g: M.Guide, gr: M.Recipe?, recipe: M.Recipe?, y: Float): Float {
            val lines = M.guideLines(g)
            val h = 92f + (if (lines.mats != null) 30f else 0f) + (if (lines.train != null) 30f else 0f)
            val box = RectF(RAIL_W + 18f, y, SPLIT - 16f, y + h)
            guideMark.color = Theme.gold
            UiKit.listLine(c, box, gr != null && gr.id == recipe?.id)
            c.drawRect(box.left + 2f, box.top + 8f, box.left + 7f, box.bottom - 8f, guideMark)
            val x = box.left + 22f; val w = box.right - 16f - x
            // the card's lines are already in the player's language (guideLines): shrunk a little, then cut with a measured "…"
            fun line(t: String, p: Paint, min: Float, ly: Float) {
                fitted(t, p, w, min)
                val s = if (p.measureText(t) <= w) t
                    else t.substring(0, p.breakText(t, true, maxOf(0f, w - p.measureText("…")), null)).trimEnd() + "…"
                c.drawText(s, x, ly, p)
            }
            line(lines.head, UiKit.bodyPaint(20f, Theme.gold), 17f, box.top + 32f)
            line(lines.main, UiKit.bodyPaint(26f, if (g.done) Theme.dim else Theme.text), 19f, box.top + 68f)
            var ly = box.top + 68f
            lines.mats?.let { t ->
                ly += 30f
                line(t, UiKit.bodyPaint(21f, if (lines.matsShort) Theme.unusable else Theme.dim), 17f, ly)
            }
            lines.train?.let { t ->
                ly += 30f
                line(t, UiKit.bodyPaint(21f, if (lines.trainNow) Theme.gold else Theme.dim), 17f, ly)
            }
            val act = {
                if (gr != null) {
                    // the count box starts at what the step still needs (capped by what can be made: countOf)
                    if (!g.grey && g.crafts > 0) count[gr.id] = minOf(g.crafts, M.MAKE_MAX)
                    showRecipe(book, gr.id)
                    choose(book, gr.id)
                    // the cursor onto the guided recipe, as the add-on's own pick does (pickFromLevelSmith)
                    focus = Fk.Rec(gr.id); lastRow = focus
                    postDelayed({ keepInView(); invalidate() }, 60)
                } else guideWhy(book, g)
                invalidate()
            }
            addHit(listBox, box, Fk.Guide, act)
            nav(Fk.Guide, box, act, y + listScroll - LIST_TOP, h + 8f)
            return h
        }

        /**
         * THE GUIDE TAB'S BUTTONS (LevelSmith's own panel is off the top screen, Hub hub98, so its choices are here): the trainer on our map
         * and another trainer, the recipes the step can be done with, LevelSmith's advice followed or not, its shopping list. What needs
         * LevelSmith goes as one tap to its key (add-on p32; without it only the pin shows); the recipes only while the profession is
         * open in the game, as LevelSmith reads them from its window. Returns the page's next y.
         */
        private fun drawGuideKeys(c: Canvas, book: M.Book, g: M.Guide, x0: Float, x1: Float, top: Float): Float {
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
                val r = RectF(x0, y, x1, y + 58f)
                UiKit.button(c, r, label, if (isDown(Fk.GuideKey(k))) UiKit.Button.DOWN else UiKit.Button.UP, textSize = 22f, waiting = waits(k))
                stop(k, r, act)
                y += 66f
            }
            /** a check box that says what it wants ([on] / [off] = LevelSmith's keys for each), never a toggle */
            fun box(on: String, off: String, label: String, isOn: Boolean) {
                val key = if (isOn) off else on
                val r = RectF(RAIL_W + 18f, y, SPLIT - 16f, y + 60f)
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
                        val r = RectF(RAIL_W + 18f, y, SPLIT - 16f, y + 66f)
                        UiKit.listLine(c, r, o.cur || waits(key))
                        val pn = UiKit.bodyPaint(22f, book.recipe(o.rid)?.let { diffColour(it.diff) } ?: Theme.text)
                        c.drawText(fit(o.name, pn, w - 12f), x0 + 6f, y + 28f, pn)
                        // (LevelSmith's note is a few phrases joined by dots: each has its own words in es / fr)
                        val sub = if (o.guide) Tr.t("The guide's own") else o.tag?.split(" · ")?.joinToString(" · ") { Tr.t(it) }
                        sub?.let { s ->
                            val ps = UiKit.bodyPaint(18f, Theme.dim)
                            fitted(s, ps, w - 12f, 15f)
                            c.drawText(fit(s, ps, w - 12f), x0 + 6f, y + 54f, ps)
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
                        c.drawText("${m.n}", x1, y + 23f, pn)
                        val nw = w - pn.measureText("${m.n}") - 14f
                        val p = UiKit.bodyPaint(20f, Theme.text)
                        val vendor = if (m.vendor) "  " + Tr.t("vendor") else ""
                        val pv = UiKit.bodyPaint(17f, Theme.dim)
                        val nm = fit(m.name ?: Tr.t("item ${m.item}"), p, nw - pv.measureText(vendor))
                        c.drawText(nm, x0, y + 23f, p)
                        if (m.vendor) c.drawText(vendor, x0 + p.measureText(nm), y + 23f, pv)
                        y += 32f
                    }
                    stop("row:$i", RectF(RAIL_W + 18f, t0 - 2f, SPLIT - 16f, y + 2f), null)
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
        private fun drawGuidePage(c: Canvas, book: M.Book, g: M.Guide, recipe: M.Recipe?, listBot: Float) {
            val page = M.guidePage(g)
            val gr = M.guideRecipe(g, book)
            val x0 = RAIL_W + 24f; val x1 = SPLIT - 22f; val w = x1 - x0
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
            val tx = RAIL_W + 18f + 12f + ic + 16f
            val tw = SPLIT - 16f - 14f - tx
            val pn = UiKit.bodyPaint(25f, if (gr != null) diffColour(gr.diff) else Theme.text)
            val name = g.recipe?.let { wrap(it, pn, tw, 2) } ?: emptyList()
            val pl = UiKit.bodyPaint(22f, Theme.text)
            val pd = UiKit.bodyPaint(21f, Theme.dim)
            val pu = UiKit.bodyPaint(21f, Theme.unusable)
            val sub = ArrayList<Pair<String, Paint>>()
            page.craft?.let { sub.add(it to pl) }
            page.range?.let { sub.add(it to pd) }
            page.learn?.let { t -> for (l in wrap(t, pu, tw, 2)) sub.add(l to pu) }
            val bh = maxOf(ic + 24f, 14f + name.size * 31f + sub.size * 28f + 12f)
            val box = RectF(RAIL_W + 18f, y, SPLIT - 16f, y + bh)
            UiKit.listLine(c, box, gr != null && gr.id == recipe?.id)
            guideMark.color = Theme.gold
            c.drawRect(box.left + 2f, box.top + 8f, box.left + 7f, box.bottom - 8f, guideMark)
            UiKit.slot(c, gr?.let { Icons.get(it.icon) }, box.left + 12f, box.top + 12f, ic)
            var ly = box.top + 14f
            for (l in name) { c.drawText(l, tx, ly - pn.ascent(), pn); ly += 31f }
            for ((t, p) in sub) { c.drawText(fit(t, p, tw), tx, ly - p.ascent(), p); ly += 28f }
            val act = {
                if (gr != null) {
                    if (!g.grey && g.crafts > 0) count[gr.id] = minOf(g.crafts, M.MAKE_MAX)
                    railAt[book.id] = M.GUIDE                    // the tab stays (the recipe's own category otherwise)
                    choose(book, gr.id)
                    focus = Fk.Guide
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
            val tRow = RectF(RAIL_W + 18f, y, SPLIT - 16f, y + 64f)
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
                    c.drawText(cs, x1, y + ms / 2f - (pc.ascent() + pc.descent()) / 2f, pc)
                    val nx = x0 + ms + 12f
                    val pm = UiKit.bodyPaint(22f, Theme.text)
                    val nm = m.name ?: Tr.t("item ${m.item}")
                    c.drawText(fit(nm, pm, x1 - pc.measureText(cs) - 12f - nx), nx, y + ms / 2f - (pm.ascent() + pm.descent()) / 2f, pm)
                    y += ms + 8f
                }
                nav(Fk.GuideMats, RectF(RAIL_W + 18f, top - 4f, SPLIT - 16f, y), null, top - 4f + listScroll - LIST_TOP, y - top + 4f)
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
                nav(Fk.GuideTrain, RectF(RAIL_W + 18f, top - 4f, SPLIT - 16f, y + 4f), null, top - 4f + listScroll - LIST_TOP, y - top + 8f)
                y += 8f
            }
            if (!book.foreign) y = drawGuideKeys(c, book, g, x0, x1, y)
            c.restore()
            listHeight = y + listScroll - LIST_TOP
            // under the list: A chooses the step's recipe
            val hy = listBot + HINT_H / 2f
            UiKit.pad(c, "rev_a", 34f, hy, 38f)
            val pk = UiKit.bodyPaint(21f, Theme.textDim)
            c.drawText(Tr.t("Choose the step's recipe"), 58f, hy - (pk.ascent() + pk.descent()) / 2f, pk)
        }

        private fun addHit(clip: RectF, r: RectF, key: Fk?, act: () -> Unit) {
            val vis = RectF(r); if (!vis.intersect(clip)) return
            hits.add(Hit(vis, key, act))
        }

        /** p31: what the cursor's tooltip stop holds this frame (set by drawDetail), drawn over the pane by [drawTipCard] */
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
            if ((shown != null) != tipBOn && !kbOpen) tipSync.post { syncTipB() }
            if (card == null || shown == null || card.key != shown) { tips.forget(); return }
            val lines = org.json.JSONArray()
            for (l in card.lines) lines.put(org.json.JSONObject().put("t", l.t).put("c", l.c ?: org.json.JSONObject.NULL)
                .put("r", l.r ?: org.json.JSONObject.NULL).put("rc", l.rc ?: org.json.JSONObject.NULL))
            val doc = org.json.JSONObject().put("key", card.id).put("lines", lines)
            val w = minOf(TIP_W, detailBox.width() - 40f)
            val x = detailBox.right - 20f - w
            val d = tips.draw(c, x, card.row.bottom + 6f, w, card.name, card.quality, doc, detailBox.top + 6f, detailBox.bottom - 6f, x,
                compareHeld = false, hint = false, touch = true)
            tipDrawn = d.window ?: d.box
        }

        private fun drawDetail(c: Canvas, ov: M.Overview?, book: M.Book, r: M.Recipe, right: Float, foot: Float) {
            val x0 = SPLIT + 28f; val x1 = right - 24f
            detailBox = RectF(SPLIT + 8f, 62f, right, foot)
            c.save(); c.clipRect(detailBox)
            c.translate(0f, -detailScroll)
            val out = r.out
            UiKit.framed(c, Icons.get(out?.let { if (it.icon > 0) it.icon else null } ?: r.icon), x0, 84f, 116f)
            if (out != null && out.min > 1) {
                val pq = UiKit.numberPaint(28f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(Tr.t(if (out.max > out.min) "${out.min}-${out.max}" else "${out.min}"), x0 + 116f - 12f, 84f + 116f - 14f, pq)
            }
            val nameColour = Theme.quality(out?.quality)
            val nameText = out?.name ?: r.name
            val pn = UiKit.bodyPaint(34f, nameColour)
            // fix/professions-1610: THE FAVORITE STAR on the recipe, as the auction house's item header has it (InteractView.favHeader):
            // gold when marked, a faint outline when not, at the header's right; Select's glyph beside it while the cursor is on the recipe's
            // side (Track, Create, the count: Select turns it there); a touch on it turns it
            val favCx = x1 - 26f
            val favOn = r.id in book.fav
            UiKit.favStar(c, favCx, 120f, 44f, favOn)
            val glyph = onDetail()
            if (glyph) UiKit.pad(c, "rev_minus", favCx - 54f, 120f, 36f)
            val favW = if (glyph) 112f else 60f
            val favRow = RectF(favCx - 34f, 120f - 40f - detailScroll, favCx + 30f, 120f + 40f - detailScroll)
            if (!book.foreign && favRow.intersect(detailBox)) hits.add(Hit(favRow, null) { favorite(r.id) })
            val lines = wrap(nameText, pn, x1 - favW - (x0 + 136f), 2)
            if (lines.size == 1) c.drawText(Tr.t(lines[0]), x0 + 136f, 120f - (pn.ascent() + pn.descent()) / 2f, pn)
            else { c.drawText(Tr.t(lines[0]), x0 + 136f, 104f - (pn.ascent() + pn.descent()) / 2f, pn)
                   c.drawText(Tr.t(lines[1]), x0 + 136f, 140f - (pn.ascent() + pn.descent()) / 2f, pn) }
            // p31: the made item's header is a stop and a touch target (its card: the made item's own lines, the inline ones)
            val madeRow = RectF(x0 - 8f, 76f - detailScroll, favCx - 40f, 208f - detailScroll)
            nav(Fk.Made, madeRow, { openTip(Fk.Made) }, 76f, 132f)
            addHit(detailBox, madeRow, Fk.Made) { openTip(Fk.Made) }
            if (focus == Fk.Made) tipCard = TipCard(Fk.Made, "made ${r.id}", nameText, out?.quality ?: 1, r.tip, madeRow)
            val pm = UiKit.bodyPaint(24f, Theme.dim)
            val makes = out?.let { if (it.max > it.min) "Makes ${it.min}-${it.max}" else "Makes ${maxOf(it.min, 1)}" } ?: "Makes 1"
            c.drawText(Tr.t(makes), x0 + 136f, 164f - (pm.ascent() + pm.descent()) / 2f, pm)
            UiKit.paneRule(c, x0, 214f, x1)
            var shift = 0f
            var y = 236f
            // WHAT IT MAKES, above the reagents (the user, 2026-09-30: "for half the Items in professions, I have no idea what I am
            // crafting because theirs no description on them either- which honestly could just be above the reagents"): the game's
            // own tooltip lines for the item, in the game's colours, a two-sided line with its right text at the right edge. The
            // recipe's description stands in only where the game gives no tooltip (an enchant).
            val tip = M.tipShown(r)
            if (tip.isNotEmpty()) {
                for (l in tip) {
                    val pl = UiKit.bodyPaint(23f, hexColour(l.c, Color.WHITE))
                    if (l.r != null) {
                        val pr = UiKit.bodyPaint(23f, hexColour(l.rc, Color.WHITE)).apply { textAlign = Paint.Align.RIGHT }
                        c.drawText(Tr.t(fit(l.t, pl, x1 - x0 - pr.measureText(l.r) - 16f)), x0, y - pl.ascent(), pl)
                        c.drawText(Tr.t(l.r), x1, y - pr.ascent(), pr)
                        y += pl.fontSpacing
                    } else for (s in wrap(l.t, pl, x1 - x0, 4)) { c.drawText(Tr.t(s), x0, y - pl.ascent(), pl); y += pl.fontSpacing }
                }
                shift += (y - 236f) + 12f
            } else r.desc?.let { d ->
                val pd = UiKit.bodyPaint(23f, Theme.text)
                val dl = wrap(d.replace('\n', ' '), pd, x1 - x0, 4)
                for (l in dl) { c.drawText(Tr.t(l), x0, y - pd.ascent(), pd); y += pd.fontSpacing }
                shift += (y - 236f) + 12f
            }
            y = 236f + shift
            if (r.req.isNotEmpty()) {
                val tmpl = ov?.word("requires", "Requires: %s") ?: "Requires: %s"
                val head = tmpl.substringBefore("%s")
                var x = x0
                val pr = UiKit.bodyPaint(24f, Theme.dim)
                val base = y - pr.ascent()
                c.drawText(Tr.t(head), x, base, pr); x += pr.measureText(head)
                for ((i, q) in r.req.withIndex()) {
                    val pq = UiKit.bodyPaint(24f, if (q.met) Theme.text else Theme.unusable)
                    val s = q.name + if (i < r.req.size - 1) ", " else ""
                    c.drawText(Tr.t(s), x, base, pq); x += pq.measureText(s)
                }
                y += pr.fontSpacing + 8f; shift = y - 236f + 12f
            }
            if (r.cooldown > 0) {
                val pc = UiKit.bodyPaint(24f, Theme.unusable)
                val words = (ov?.word("cooldown", "Cooldown remaining:") ?: "Cooldown remaining:") + " " + M.duration(r.cooldown)
                c.drawText(Tr.t(words), x0, y - pc.ascent(), pc)
                y += pc.fontSpacing + 8f; shift = y - 236f + 12f
            }
            val pr = UiKit.bodyPaint(28f, Theme.gold)
            val reagWord = (ov?.word("reagents", "Reagents") ?: "Reagents").trimEnd(':', ' ')
            c.drawText(Tr.t(reagWord), x0, 252f + shift - (pr.ascent() + pr.descent()) / 2f, pr)
            y = 284f + shift
            val n = countOf(r, book)
            for ((i, line) in M.lines(r, n, ProfessionsStore.counts).withIndex()) {
                val g = line.reagent
                // p31: an item reagent is a stop and a touch target; its card is the game's tooltip of the item (add-on `rtip`)
                if (g.item > 0) {
                    val key = Fk.Reag(i)
                    val rr = RectF(x0 - 8f, y - 2f - detailScroll, x1, y + 82f - detailScroll)
                    nav(key, rr, { openTip(key) }, y - 2f, 84f)
                    addHit(detailBox, rr, key) { openTip(key) }
                    if (focus == key) tipCard = TipCard(key, "reag ${g.item}", g.name ?: "…", g.quality, M.reagentTip(book, g), rr)
                }
                UiKit.slot(c, Icons.get(g.icon), x0 + 4f, y + 4f, 72f)
                val p1 = UiKit.bodyPaint(27f, Color.WHITE)
                c.drawText(Tr.t(fit(g.name ?: "…", p1, x1 - (x0 + 96f))), x0 + 96f, y + 26f - (p1.ascent() + p1.descent()) / 2f, p1)
                val p2 = UiKit.numberPaint(28f, if (line.short > 0) Theme.unusable else Theme.text)
                c.drawText(Tr.t("${line.have} / ${line.need}"), x0 + 96f, y + 60f - (p2.ascent() + p2.descent()) / 2f, p2)
                y += 92f
            }
            // Track recipe (fix/professions-1610; the user on test 1609: "The track recipe button should track it in our quests tracker"):
            // the check box puts the recipe in DS Forever's own tracker ([TrackedRecipes]: Home's map module lists it under the quests)
            // and takes it out; no game action, so on a page as last seen too. Per character (the add-on's name-realm)
            val who = ProfessionsStore.who
            val tracked = TrackedRecipes.isTracked(who, r.id)
            val canTrack = who.isNotEmpty() && !book.foreign
            UiKit.pressed(c, RectF(x0 + 4f, y + 21f, x0 + 60f, y + 77f), canTrack && isDown(Fk.Track)) {
                UiKit.check(c, x0 + 32f, y + 49f, 56f, tracked, canTrack)
            }
            val pt = UiKit.bodyPaint(25f, if (canTrack) Theme.text else Theme.dim)
            c.drawText(Tr.t(if (tracked) TrackedRecipes.UNTRACK_WORD else TrackedRecipes.TRACK_WORD), x0 + 74f, y + 49f - (pt.ascent() + pt.descent()) / 2f, pt)
            if (tracked) {
                val pq = UiKit.bodyPaint(21f, Theme.dim)
                c.drawText(Tr.t("In your quest tracker"), x0 + 74f, y + 80f - (pq.ascent() + pq.descent()) / 2f, pq)
            }
            val row = RectF(x0, y + 49f - 55.5f - detailScroll, x1, y + 49f + 55.5f - detailScroll)
            trackTop = y + 49f - 55.5f
            nav(Fk.Track, row, if (canTrack) ({ track(book, r, !tracked) }) else null)
            if (canTrack && row.intersect(detailBox)) hits.add(Hit(row, Fk.Track) { track(book, r, !tracked) })
            y += 111f
            c.restore()
            detailHeight = y - 62f
        }

        // ---- the foot (SPEC 4.3)
        private fun drawFoot(c: Canvas, ov: M.Overview?, prof: M.Profession, book: M.Book?, r: M.Recipe?, right: Float, foot: Float) {
            UiKit.divider(c, 0f, foot, right, foot)
            val by = foot + 12f
            val createBox = RectF(right - 330f, by, right - 24f, by + 111f)
            val now = SystemClock.uptimeMillis()
            val msg = message?.takeIf { now - messageAt <= MESSAGE_MS }
            val counts = ProfessionsStore.counts
            val act = M.action(ov, prof, book, r, if (r != null && book != null) countOf(r, book) else 1, counts)
            if (act.kind == M.Kind.OPEN || act.kind == M.Kind.NONE && ov?.open != prof.id) {
                // not open in the game (copying the game: no Open button; selecting the tab opens it): one sentence, or the game's
                // red text, or why the tap cannot be sent
                val waiting = opening == prof.id
                val line = msg ?: when { waiting -> "Opening…"; !act.enabled && act.why != null -> act.why; else -> M.notOpenLine(prof) }
                val pl = UiKit.bodyPaint(26f, if (msg != null) Theme.unusable else Theme.dim)
                c.drawText(Tr.t(fit(line, pl, right - 60f)), 28f, by + 55f - (pl.ascent() + pl.descent()) / 2f, pl)
                return
            }
            val busy = ov?.busy
            if (busy != null) {
                // crafting: no Stop button (the game's window has none); B cancels (the user, 2026-09-30), said as the game's
                // controller bar says it, a glyph and the game's word
                val done = busy.made.coerceIn(0, busy.n)
                val pl = UiKit.bodyPaint(26f, Theme.text)
                c.drawText(Tr.t("Making ${minOf(done + 1, busy.n)} of ${busy.n}"), 28f, by + 30f - (pl.ascent() + pl.descent()) / 2f, pl)
                if (ov?.bstop == true) UiKit.hints(c, 560f, by + 28f, "rev_b" to (ov.word("cancel", "Cancel")))
                // the game's cast timer, like its own cast bar: redrawn while the current item's cast runs
                UiKit.progress(c, RectF(28f, by + 56f, 560f, by + 96f), M.craftFill(busy, System.currentTimeMillis() - ProfessionsStore.overviewAt))
                if ((busy.castMs ?: 0) > 0) redrawIn(50)
                UiKit.button(c, createBox, ov?.word("create", "Create") ?: "Create", "rev_x", UiKit.Button.DISABLED)
                nav(Fk.Create, createBox, null)
                return
            }
            if (r == null || book == null) {
                UiKit.button(c, createBox, ov?.word("create", "Create") ?: "Create", "rev_x", UiKit.Button.DISABLED)
                nav(Fk.Create, createBox, null)
                return
            }
            val can = M.canMake(r, counts, live(book.id))
            val n = countOf(r, book)
            val all = M.createAll(ov, prof, book, r, counts)
            val allLabel = M.fill(ov?.word("createAllFmt", "%s (%d)") ?: "%s (%d)", ov?.word("createAll", "Create All") ?: "Create All", can)
            val allBox = RectF(24f, by, 354f, by + 111f)
            val inFlight = pendingTap != 0L && now - pendingTap < TAP_WAIT
            // a press stays DOWN its PRESS_MIN_MS although the tap it sent greys the button at once (inFlight)
            val allDown = all.enabled && isDown(Fk.All)
            // the kit's press: UiKit.button pushes itself in when DOWN (art-kit)
            UiKit.button(c, allBox, allLabel, when { allDown -> UiKit.Button.DOWN; all.enabled && !inFlight -> UiKit.Button.UP
                                                     else -> UiKit.Button.DISABLED }, 30f)
            val doAll = { if (send(all.tap)) { pendingTap = SystemClock.uptimeMillis(); postInvalidateDelayed(TAP_WAIT + 50) } }
            if (all.enabled && !inFlight) hits.add(Hit(RectF(allBox), Fk.All) { doAll() })
            nav(Fk.All, allBox, if (all.enabled && !inFlight) doAll else null)
            val range = M.countRange(can)
            val canLess = can > 0 && n > range.first; val canMore = can > 0 && n < range.last
            UiKit.countBox(c, 610f, by + 55f, n, canLess, canMore)
            nav(Fk.Count, RectF(610f - 68f, by + 55f - 52f, 610f + 68f, by + 55f + 52f), null)
            countStep = { d -> if ((d < 0 && canLess) || (d > 0 && canMore)) setCount(r, n + d) }
            if (canLess) hits.add(Hit(RectF(610f - 120f - 55.5f, by + 55f - 55.5f, 610f - 120f + 55.5f, by + 55f + 55.5f)) { setCount(r, n - 1) })
            if (canMore) hits.add(Hit(RectF(610f + 120f - 55.5f, by + 55f - 55.5f, 610f + 120f + 55.5f, by + 55f + 55.5f)) { setCount(r, n + 1) })
            val createDown = act.enabled && isDown(Fk.Create)
            // an enchant's button says Enchant (#541: its press casts it and the Bags room picks the item)
            val createWord = if (act.kind == M.Kind.ENCHANT) ov?.word("enchant", "Enchant") ?: "Enchant" else ov?.word("create", "Create") ?: "Create"
            UiKit.button(c, createBox, createWord, "rev_x",
                when { createDown -> UiKit.Button.DOWN; act.enabled && !inFlight -> UiKit.Button.UP; else -> UiKit.Button.DISABLED })
            val doCreate = { if (send(act.tap)) { pendingTap = SystemClock.uptimeMillis(); postInvalidateDelayed(TAP_WAIT + 50) } }
            if (act.enabled && !inFlight) hits.add(Hit(RectF(createBox), Fk.Create) { doCreate() })
            nav(Fk.Create, createBox, if (act.enabled && !inFlight) doCreate else null)
            // a line over Create: the game's red text for 3 s. No "not in combat" of the room's own (SPEC_COMBAT 4, the user's agreed
            // spec): in a fight Create goes to the game, and the game decides; its refusal shows here and flashes red
            val over = msg
            if (over != null) {
                val po = UiKit.bodyPaint(24f, Theme.unusable).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t(fit(over, po, 900f)), createBox.centerX() - 200f, by - 22f - (po.ascent() + po.descent()) / 2f, po)
            }
        }

        // ---- the filter's menu over the list: the game's lines (the item-slot line is not in this build)
        private fun drawFilter(c: Canvas, ov: M.Overview?, prof: M.Profession, foot: Float) {
            val lines = listOf(
                Triple(ov?.word("skillUp", "Has skill up") ?: "Has skill up", onlySkillUp) { onlySkillUp = !onlySkillUp },
                Triple(ov?.word("makeable", "Have Materials") ?: "Have Materials", onlyMakeable) { onlyMakeable = !onlyMakeable })
            val box = RectF(16f, 156f, SPLIT - 16f, 156f + 24f + lines.size * 111f)
            // a touch anywhere else closes it (added first, so the rows below win)
            hits.add(Hit(RectF(0f, -RoomTabRow.DY, width.toFloat(), height.toFloat())) { filterOpen = false; invalidate() })   // the whole view
            val inner = UiKit.menu(c, box, solid = true)
            for ((i, l) in lines.withIndex()) {
                val r = RectF(inner.left, inner.top + i * 111f, inner.right, inner.top + (i + 1) * 111f)
                UiKit.check(c, r.left + 44f, r.centerY(), 56f, l.second)
                val p = UiKit.bodyPaint(27f, Theme.text)
                c.drawText(Tr.t(l.first), r.left + 92f, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
                hits.add(Hit(r) { l.third(); listScroll = 0f; invalidate() })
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
                    downX = e.x; downY = e.y; lastY = e.y; dragging = false
                    fingerKey = hits.lastOrNull { it.r.contains(e.x, e.y) }?.key
                    if (fingerKey != null) invalidate()
                    dragPane = when { filterOpen -> 0; listBox.contains(e.x, e.y) -> 1; detailBox.contains(e.x, e.y) -> 2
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
                        if (dragPane == 1) listScroll = (listScroll + dy).coerceIn(0f, maxOf(0f, listHeight - listBox.height() + 20f))
                        else if (dragPane == 3) railScroll = (railScroll + dy).coerceIn(0f, maxOf(0f, railHeight - railBox.height() + 20f))
                        else detailScroll = (detailScroll + dy).coerceIn(0f, maxOf(0f, detailHeight - detailBox.height()))
                        invalidate()
                    }
                    lastY = e.y
                }
                MotionEvent.ACTION_UP -> {
                    fingerKey = null
                    removeCallbacks(longPress)
                    if (!dragging && !longDone) {
                        val h = hits.lastOrNull { it.r.contains(e.x, e.y) }
                        // p31: a tap anywhere else closes the card, and then does what it always did (a recipe is picked by one tap)
                        if (tipKey() != null && h?.key != tipKey()) closeTip()
                        h?.let { flash(it.key); it.act() }
                    }
                    longDone = false
                    invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { fingerKey = null; removeCallbacks(longPress); longDone = false; invalidate() }
            }
            return true
        }
    }

    // ------------------------------------------------------------ the controller (SPEC 5)

    /** the room was entered: hold the controller (MainActivity calls this); one tap, never repeated within 1.5 s */
    fun enter() {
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
        if (id == 0) {                          // the Guide tab (showGuide)
            goTo(prof)
            railAt[prof] = M.GUIDE; chosen.remove(prof)
            listScroll = 0f; detailScroll = 0f; lastRow = null; focus = null
            syncSelection()
            board.invalidate()
            return
        }
        goTo(prof)
        chosen[prof] = id
        railAt.remove(prof)                     // the chosen recipe's category is the rail entry shown
        listScroll = 0f; detailScroll = 0f; lastRow = null
        syncSelection()
        shopSync()
        board.invalidate()
    }

    private fun enterHold() {
        // #541: back from the enchant's item pick, the game's window still on the enchant's page: the room stays on that page, its
        // recipe chosen, its search and scroll (the hold below is the page's), and the window is never re-opened on its book
        val pickBack = M.keepsPickPage(pickOpen, viewed, ProfessionsStore.overview); pickOpen = false
        // feat/professions-pass (the user, 2026-12-07: "when opening leatherworking its opening the base professions tab instead of the
        // specific tradeskill window"): a profession the game has open is the page the room comes up on (the host's showProfession
        // ran a frame before this posted entry, which then put the room back on the book and its quiet window dropped the page)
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
        tipBOn = false                                              // p31: the leave's `free` gives B back in the add-on too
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
        if (k == "BACK") { leftByB = true; closeKb(); onLeave(); return }
        // the keyboard (its voice page) is up: its presses are the app's own reader's ([onPadKey]); the relayed copy is dropped
        if (kbOpen) return
        // LB / RB: the next tab, as the game's own tab indicators (capture version 4); the host drops this relayed copy while the app's
        // own reader delivers them ([shoulder])
        if (k == "PADLSHOULDER" || k == "PADRSHOULDER") { shoulder(k == "PADRSHOULDER"); return }
        if (focus == null || board.nav.none { it.key == focus }) {       // not drawn yet (the glow is drawn from the start)
            focus = startTarget()
            if (focus is Fk.Rec) lastRow = focus
            keepInView()
        }
        when (k) {
            "PADDUP" -> moveOpen(0, -1); "PADDDOWN" -> moveOpen(0, 1); "PADDLEFT" -> moveOpen(-1, 0); "PADDRIGHT" -> moveOpen(1, 0)
            // A / X / Y: the button they perform shows DOWN at once (board.flash, the drawing only; the user 2026-10-07)
            "PAD1" -> { val f = focus; board.nav.firstOrNull { it.key == f }?.act?.let { board.flash(f); it() } }   // A
            "PAD2" -> if (tipKey() != null) closeTip() else onLeave()             // B: the tooltip card first (p31); else Home
            // X on the search box: its voice page (Voice typing off: X is Create there too, as before)
            "PAD3" -> if (focus == Fk.Search && VoiceUi.micShown(context)) openKb(voice = true)
                else if (viewed != 0) board.nav.firstOrNull { it.key == Fk.Create }?.act?.let { board.flash(Fk.Create); it() }   // X = Create
            "PAD4" -> if (viewed != 0) board.nav.firstOrNull { it.key == Fk.Track }?.act?.let { board.flash(Fk.Track); it() }     // Y = Track
            // Select (add-on p29 holds it for the room): the recipe under the cursor marked / unmarked as a favorite
            "PADBACK" -> (focus as? Fk.Rec)?.let { board.flash(it); favorite(it.id) }
                // fix/professions-1610: on the recipe's own side (Track, Create, the count) Select turns the header's star (its glyph shows
                // there); on the rail, the tabs or the search it does nothing, as before
                ?: (if (onDetail() && viewed != 0) ProfessionsStore.book(viewed)?.let { b -> chosen[b.id] }?.let { favorite(it) } else null)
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
        if (viewed != 0) chosen[viewed]?.let { Fk.Rec(it) }?.takeIf { has(it) }?.let { return it }
        // the Guide tab: its recipe block (feat/levelsmith-hide)
        if (viewed != 0 && has(Fk.Guide) && ProfessionsStore.book(viewed)?.let { railOf(it) } == M.GUIDE) return Fk.Guide
        // the chosen recipe not on screen (an empty Favorites, another entry shown): the shown rail entry, never the tab row (a Left there
        // would open the next tab)
        if (viewed != 0) ProfessionsStore.book(viewed)?.let { Fk.Cat(railOf(it)) }?.takeIf { has(it) }?.let { return it }
        return Fk.Tab(viewed).takeIf { has(it) } ?: firstTarget()
    }

    private fun firstTarget(): Fk? {
        val nav = board.nav
        return if (viewed == 0) nav.firstOrNull { it.key is Fk.Btn }?.key
        else (nav.firstOrNull { isRow(it.key) } ?: nav.firstOrNull { it.key is Fk.Cat }
            ?: nav.firstOrNull { it.key == Fk.All } ?: nav.firstOrNull { it.key == Fk.Create })?.key
    }

    /** b117 (the user 2026-10-07 on Character: "the character tabs auto open to the tab that the cursor is on- I REALLY like this and want to make the other tabs consistent"): the cursor that lands on a tab opens it, as A did (one open per landing; select's own wait guards a repeat) */
    private fun moveOpen(dx: Int, dy: Int) {
        val was = focus
        move(dx, dy)
        val now = focus
        // the cursor stays on the tab it landed on (goTo forgets the page's cursor: its start would be the page's chosen recipe)
        if (now is Fk.Tab && now != was && now.id != viewed) { select(now.id); focus = now }
    }

    private fun move(dx: Int, dy: Int) {
        val nav = board.nav
        val f = focus ?: return
        val rows = nav.filter { isRow(it.key) }
        val shown = ProfessionsStore.book(viewed)?.let { Fk.Cat(railOf(it)) }
        fun has(k: Fk) = nav.any { it.key == k }
        fun toFoot() { focus = listOf(Fk.All, Fk.Create).firstOrNull { has(it) } ?: f }
        fun toRows() { focus = lastRow?.takeIf { has(it) } ?: rows.firstOrNull()?.key ?: shown?.takeIf { has(it) } ?: f }
        // THE TABS ON TOP (RoomTabRow): Up from the page's top reaches the open tab; nothing on the page leads sideways to them any more
        fun toTabs() { focus = Fk.Tab(viewed).takeIf { has(it) } ?: f }
        when (f) {
            is Fk.Btn -> {                                     // the book's live buttons, in the order drawn
                val btns = nav.filter { it.key is Fk.Btn }
                val i = btns.indexOfFirst { it.key == f }
                val next = btns.getOrNull(i + 1)?.key as? Fk.Btn
                when {
                    // right: its neighbour, else the card's Forget (p23)
                    dx > 0 -> focus = if (next != null && next.id == f.id) next else Fk.Forget(f.id).takeIf { has(it) } ?: f
                    dy > 0 -> btns.getOrNull(i + 1)?.let { focus = it.key }
                    dy < 0 -> btns.getOrNull(i - 1)?.let { focus = it.key } ?: toTabs()
                    else -> btns.getOrNull(i - 1)?.let { focus = it.key }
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
                                      else if (has(Fk.Search)) Fk.Search else rows.firstOrNull()?.key
                                          ?: if (has(Fk.Track)) Fk.Track else firstTarget() ?: f
                }
            }
            Fk.Search -> when {                                // the search box: down to the list, right to Track, up to the tabs
                dy > 0 -> toRows()
                dy < 0 -> toTabs()
                dx > 0 -> if (has(Fk.Track)) focus = Fk.Track
            }
            // the rail: Up / Down walks it and SHOWS the entry at once; Right into its recipes; Up from the top: the search box
            is Fk.Cat -> {
                val cats = nav.filter { it.key is Fk.Cat }
                val i = cats.indexOfFirst { it.key == f }
                when {
                    dy < 0 && i == 0 -> if (has(Fk.Search)) focus = Fk.Search else toTabs()
                    dy != 0 -> cats.getOrNull(i + dy)?.let { n ->
                        focus = n.key
                        ProfessionsStore.book(viewed)?.let { b -> pickRail(b, (n.key as Fk.Cat).id) }
                    } ?: run { if (dy > 0) toFoot() }
                    dx > 0 -> { lastRow = null; rows.firstOrNull()?.let { focus = it.key } }
                }
            }
            is Fk.Rec, Fk.Guide, Fk.GuideMats, Fk.GuideTrain, Fk.GuideTrack, is Fk.GuideKey -> {
                val i = rows.indexOfFirst { it.key == f }
                when {
                    dy < 0 && i == 0 && has(Fk.Search) -> { lastRow = f; focus = Fk.Search }
                    dy < 0 && i == 0 -> { lastRow = f; toTabs() }
                    dy < 0 -> rows.getOrNull(i - 1)?.let { focus = it.key }
                    dy > 0 -> { val next = rows.getOrNull(i + 1); if (next != null) focus = next.key else { lastRow = f; toFoot() } }
                    dx < 0 -> { lastRow = f; focus = shown?.takeIf { has(it) } ?: f }
                    dx > 0 -> if (has(Fk.Track)) { lastRow = f; focus = Fk.Track }
                }
            }
            Fk.Track -> when {
                dx < 0 -> toRows()
                dy < 0 -> nav.lastOrNull { isTipStop(it.key) }?.let { focus = it.key } ?: toTabs()      // p31: up the reagents first
                dy > 0 -> toFoot()
            }
            // p31: the made item's header, then its reagents, then Track: Up / Down walks them, Left back to the list
            Fk.Made, is Fk.Reag -> {
                val stops = nav.filter { isTipStop(it.key) }
                val i = stops.indexOfFirst { it.key == f }
                when {
                    dx < 0 -> toRows()
                    dy < 0 -> stops.getOrNull(i - 1)?.let { focus = it.key } ?: toTabs()
                    dy > 0 -> stops.getOrNull(i + 1)?.let { focus = it.key } ?: run { focus = if (has(Fk.Track)) Fk.Track else f }
                }
            }
            Fk.All -> when { dx > 0 && has(Fk.Count) -> focus = Fk.Count; dy < 0 -> toRows() }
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

    /** scroll the list (or the detail) so the glow is in view */
    private fun keepInView() {
        val f = focus ?: return
        val n = board.nav.firstOrNull { it.key == f } ?: return
        if (isRow(f)) {
            val view = board.listBox.bottom - LIST_TOP
            if (n.top < listScroll) listScroll = n.top
            else if (n.top + n.h > listScroll + view) listScroll = n.top + n.h - view
        } else if (f is Fk.Cat) {
            val view = board.railBox.bottom - LIST_TOP
            if (n.top < railScroll) railScroll = n.top
            else if (n.top + n.h > railScroll + view) railScroll = n.top + n.h - view
        } else if (isTipStop(f)) {                           // p31: the header / a reagent row in the detail pane's own space
            val view = board.detailBox.height()
            val top = n.top - 62f
            if (top < detailScroll) detailScroll = maxOf(0f, top)
            else if (top + n.h > detailScroll + view) detailScroll = top + n.h - view
        } else if (f == Fk.Track) {
            val view = board.detailBox.height()
            val top = board.trackTop - 62f
            if (top < detailScroll) detailScroll = top
            else if (top + 111f > detailScroll + view) detailScroll = top + 111f - view
        }
    }

    // ------------------------------------------------------------ actions

    /** a rail entry chosen (A / a finger on it, or the cursor walking the rail): its recipes at the right, from their top */
    private fun pickRail(book: M.Book, id: Int) {
        if (railOf(book) != id) { listScroll = 0f; lastRow = null }
        railAt[book.id] = id
        shopSync()
        board.invalidate()
    }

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
        if (chosen[book.id] != id) choose(book, id)
        if (ov?.sel != id && selSentFor != id) return
        send(t)
    }

    /** the cursor on the chosen recipe's side of the page (its Track box, its count, Create): Select turns the header's star */
    private fun onDetail(): Boolean = focus.let { it == Fk.Track || it == Fk.All || it == Fk.Count || it == Fk.Create || isTipStop(it) }

    private fun choose(book: M.Book, id: Int) {
        chosen[book.id] = id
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

        const val SPLIT = 600f
        // the category rail (feat/professions-pass): its width, a rail row, a recipe row, where both lists start, the hint line under them
        const val RAIL_W = 196f
        const val RAIL_ROW = 64f
        const val REC_ROW = 90f
        const val LIST_TOP = 156f
        /** p31: the tooltip card's width over the detail pane */
        const val TIP_W = 470f
        const val HINT_H = 44f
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
