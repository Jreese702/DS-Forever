package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import com.jrees.wowcompanion.CollectionsModel.State
import com.jrees.wowcompanion.CollectionsModel.Tab
import org.json.JSONObject

/**
 * THE COLLECTIONS ROOM (the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; their picks: "Own room, all
 * tabs" - Mounts, Pets, Toys, Heirlooms when the game shows that tab, Appearances - and "List + details" for Mounts and Pets, the grid for
 * Toys / Heirlooms / Appearances as the study's mock-ups). The game's Collections window rebuilt from the add-on's `coll` document
 * (CollectionsModel); the game's own window stays one button away ("Game window": the pause wheel's GameWindows route, [onGameWindow]).
 *
 * The controller: while the room shows it holds the controller as the add-on's guest "collections" (the fourth-page code 7 on
 * showing, 8 on leaving, Book b104; the user: "Legacy gives back 4": no game action); every press comes back relayed (`collpad`) and the cursor is the app's own. L / R step the tabs.
 * B backs out of the details / the filter / the looks grid, then leaves for Home.
 *
 * Filters are the APP's (Favorites only, and the search: the user's pick "Add search", by name): the game's journal filters and searches are
 * its window's saved settings and never touched. The search box is Professions' / Bags' own: A on it opens Chat's controller keyboard
 * (X its voice page), the words filter as they come, B / its Search key (Start) close it, a finger types it with Android's keyboard.
 */
class CollectionsView(context: Context) : FrameLayout(context), BLeadsHome {

    /** B that leaves the room: the activity shows Home */
    var onLeave: () -> Unit = {}
    /** the "Game window" button: the game's own Collections window (the host's GameWindows route); a refusal's line, or null = done */
    var onGameWindow: () -> String? = { null }
    /** in a fight (the host's word): Summon / Favorite wait for its end, as the add-on refuses them */
    var inFight: () -> Boolean = { false }
    /** the last refusal the add-on sent (`collack`) */
    var lastAck: CollectionsModel.Ack? = null
        private set

    var state: State? = null
        private set

    // ---------------------------------------------------------------- the app's own choices
    var tab: Tab = Tab.MOUNTS
        private set
    private val favOnly = HashMap<Tab, Boolean>()
    /** the search's words per tab (app-side only) */
    private val query = HashMap<Tab, String>()
    private val sel = HashMap<Tab, Int>()
    private val first = HashMap<Tab, Int>()
    private var lookSel = 0
    private var lookFirst = 0

    /** where the cursor is: the Favorites box, the search box, the list / grid, the looks grid (Appearances), the buttons */
    enum class Zone { FILTER, SEARCH, LIST, LOOKS, BUTTON }
    var zone = Zone.LIST
        private set
    private var btn = 0
    /** a line said for a while (a refusal of the Game window button) */
    private var said: String? = null
    private var saidAt = 0L

    // ---------------------------------------------------------------- showing and leaving (the hold)
    private var shown = false
    private var openSent = false
    private var openTapAt = -1_000_000L
    private var closeTapAt = -1_000_000L
    private var retries = 0
    private var lastPadN = -1
    private val recheck = Runnable { reconcile() }

    // ---------------------------------------------------------------- the search box and its keyboard (Professions' own pattern)
    private val search = EditText(context)
    /** Chat's controller keyboard with its voice page (A on the box: the keys, X: voice); the presses come from the host's own reader */
    private val kb = ChatKeyboard(context, swap = false, voice = true).apply { visibility = View.GONE; sendWord = "Search"; voiceAppend = false; voiceMax = 64 }
    var kbOpen = false
        private set
    /** a tab change lays the tab's own words in the box (not a new search: the cursor stays) */
    private var syncing = false
    /** the press that closed the keyboard (its relayed copy comes later and is dropped, never the room's), and when */
    private var swallow: String? = null
    private var swallowAt = -1_000_000L
    private var kbClosedAt = -1_000_000L
    private var micHit: RectF? = null

    init {
        setWillNotDraw(false)
        search.apply {
            background = UiKit.background { cv, r -> UiKit.searchBox(cv, r, "", "") }
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 24f)
            ThemeLive.fg(this, Tok.TEXT); ThemeLive.hint(this, Tok.DIM)
            UiKit.asBody(this)
            hint = Tr.t("Search")
            setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            gravity = Gravity.CENTER_VERTICAL
            setPadding(66, 0, 16, 0)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(e: Editable?) { if (!syncing) setQuery(e?.toString() ?: "") }
                override fun beforeTextChanged(e: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(e: CharSequence?, a: Int, b: Int, d: Int) {}
            })
            setOnEditorActionListener { v, _, _ ->
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus(); true
            }
        }
        addView(search, LayoutParams(SEARCH_W.toInt(), SEARCH_H.toInt()).apply { leftMargin = SEARCH_X.toInt(); topMargin = SEARCH_Y.toInt() })
        addView(kb, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        kb.text = { search.text?.toString() ?: "" }
        kb.onText = { t -> search.setText(t); search.setSelection(t.length) }
        kb.onSend = { closeKb() }
        kb.onClose = { closeKb() }
        kb.bindEdit(search)
        kb.phrases = { names() }
        kb.spaceAfterPick = false
        layoutSearch()
    }

    /** the words typed for the tab now */
    private fun q(t: Tab = tab): String = if (CollectionsModel.hasSearch(t)) query[t] ?: "" else ""

    /** the search's words changed (the box, the keyboard, a finger): the list starts again at its top */
    fun setQuery(text: String) {
        if ((query[tab] ?: "") == text) return
        query[tab] = text
        if ((search.text?.toString() ?: "") != text) { syncing = true; search.setText(text); search.setSelection(text.length); syncing = false }
        sel[tab] = 0; first[tab] = 0
        wantPick()
        invalidate()
    }

    /** the tab's names (the keyboard's suggestion strip) */
    private fun names(): List<String> = when (tab) {
        Tab.MOUNTS -> state?.mounts.orEmpty().map { it.name }
        Tab.PETS -> state?.pets.orEmpty().map { it.name }
        Tab.TOYS -> state?.toys?.list.orEmpty().map { it.name }
        Tab.HEIRLOOMS -> state?.heir?.list.orEmpty().map { it.name }
        Tab.LOOKS -> emptyList()
    }.distinct()

    /** the box shows on the named tabs, with that tab's own words */
    private fun layoutSearch() {
        val show = CollectionsModel.hasSearch(tab)
        search.visibility = if (show) VISIBLE else GONE
        if (!show) search.clearFocus()
        val t = q()
        if ((search.text?.toString() ?: "") != t) { syncing = true; search.setText(t); syncing = false }
    }

    /** A (or X: [voice]) on the search box: the keyboard along the bottom; app-side only, so a fight does not stop it */
    fun openKb(voice: Boolean) {
        if (!CollectionsModel.hasSearch(tab)) return
        if (!kbOpen) {
            kbOpen = true
            search.clearFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken, 0)
            kb.open(selectAll = true); kb.visibility = VISIBLE
        }
        if (voice) kb.startVoice(fromKeys = false)
        invalidate()
    }

    /** the keyboard goes (its Search key, B, the room left): the words stay */
    fun closeKb() {
        if (!kbOpen) return
        kbOpen = false; kbRepeat = null; removeCallbacks(kbTick)
        kb.stopVoice(restore = false)
        kb.visibility = GONE
        kbClosedAt = SystemClock.uptimeMillis()
        invalidate()
    }

    /** Start is the keyboard's Search while it is up (the host asks before the pause wheel takes Start) */
    fun ownsStart(): Boolean = kbOpen && isShown

    private var kbRepeat: String? = null
    private val kbTick = object : Runnable {
        override fun run() { val k = kbRepeat ?: return; kb.press(k); postDelayed(this, KB_REPEAT_MS) }
    }

    /** a controller key from the host's own reader (its unclaimed route), only while the keyboard is up; the relayed copy is dropped */
    fun onPadKey(k: String, down: Boolean) {
        if (!kbOpen || !isShown) return
        val dpad = k == "PADDUP" || k == "PADDDOWN" || k == "PADDLEFT" || k == "PADDRIGHT"
        if (!down) { if (kbRepeat == k) { kbRepeat = null; removeCallbacks(kbTick) }; return }
        kb.press(k)
        if (!kbOpen) { swallow = k; swallowAt = SystemClock.uptimeMillis() }       // this press closed it: its relayed copy is the keyboard's
        if (dpad && kbOpen) { kbRepeat = k; removeCallbacks(kbTick); postDelayed(kbTick, KB_REPEAT_FIRST_MS) }
    }

    /** the search box under the cursor: the gold box over the box itself, and the microphone glyph (X) on it */
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        micHit = null
        if (kbOpen || search.visibility != VISIBLE || zone != Zone.SEARCH) return
        val r = RectF(search.left.toFloat(), search.top.toFloat(), search.right.toFloat(), search.bottom.toFloat())
        UiKit.focus(c, r)
        micHit = VoiceUi.boxGlyphs(c, r.right - 14f, r.centerY(), 36f, VoiceUi.micShown(context)).mic
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !kbOpen && micHit?.contains(e.x, e.y) == true) { openKb(voice = true); return true }
        return super.dispatchTouchEvent(e)
    }

    /** a `coll` document (the host routes it here); [live] = current, not replayed from the backlog */
    fun onDoc(msg: JSONObject, live: Boolean = true) {
        if (msg.optString("type") != "coll") return
        state = CollectionsModel.merge(state, msg)
        if (tab !in CollectionsModel.tabs(state)) { tab = Tab.MOUNTS; zone = Zone.LIST; layoutSearch() }
        if (live && shown && !openSent) sendOpen("on a document")
        if (live) { reconcile(); wantPick() }
        invalidate()
    }

    /** the room came on the screen: it takes the controller (page-4 code 7, no game action) */
    fun onShown() {
        shown = true; openSent = false; retries = 0; lastPadN = -1
        zone = Zone.LIST; said = null
        sendOpen("shown")
        reconcileLater()
        invalidate()
    }

    /** the room was left: the controller goes back (page-4 code 8, no game action) */
    fun onHidden() {
        if (shown) { val sent = tapDoor(close = true); if (sent) closeTapAt = SystemClock.uptimeMillis(); Log.i(TAG, "hidden: close ${if (sent) "sent" else "not sent"}") }
        shown = false; openSent = false; retries = 0
        removeCallbacks(pickRun); askedFor = null
        closeKb(); search.clearFocus()
        reconcileLater()
    }

    /** Home's self-heal: the add-on still holds for this room while it is not on screen; one close (page-4 code 8, no game action) */
    fun freeAgain(): Boolean {
        val sent = tapDoor(close = true)
        if (sent) closeTapAt = SystemClock.uptimeMillis()
        Log.i(TAG, "free again: ${if (sent) "sent" else "not sent"}")
        return sent
    }

    private fun sendOpen(why: String): Boolean {
        val sent = tapDoor(close = false)
        if (sent) { openSent = true; openTapAt = SystemClock.uptimeMillis() }
        Log.i(TAG, "open ($why): ${if (sent) "sent" else "not sent"}")
        return sent
    }

    private fun tapDoor(close: Boolean): Boolean {
        val d = state?.door ?: return false
        val code = (if (close) d.close else d.open) ?: return false
        return TapBridge.taps(context, d.pad, PadMapModel.page4(code)) { w -> Log.i(TAG, "door: refused ($w)") }
    }

    /** the add-on's own word (`ctl.want`) against the screen; a lost tap goes again after RETRY_MS, at most RETRY_MAX times */
    private fun reconcile() {
        removeCallbacks(recheck)
        val s = state ?: return
        val fix = when {
            shown && !s.ctl.want -> "open"
            !shown && s.ctl.want -> "close"
            else -> null
        }
        if (fix == null) { retries = 0; return }
        val since = SystemClock.uptimeMillis() - (if (fix == "open") openTapAt else closeTapAt)
        if (since < RETRY_MS) { postDelayed(recheck, RETRY_MS - since + 50); return }
        if (retries >= RETRY_MAX) return
        retries++
        val sent = if (fix == "open") sendOpen("again, try $retries") else freeAgain()
        if (sent) postDelayed(recheck, RETRY_MS + 50)
    }

    private fun reconcileLater() { removeCallbacks(recheck); postDelayed(recheck, RETRY_MS + 50) }

    // ---------------------------------------------------------------- B, L / R

    /** B leads Home only from the list itself (else it backs out of the box / the grid / the buttons first); never while the search's
     *  keyboard is up, nor for the very B that just closed it */
    override fun bLeadsHome(): Boolean = zone == Zone.LIST && !kbOpen && SystemClock.uptimeMillis() - kbClosedAt > B_AFTER_KB_MS

    /** L / R: the tab before / after (wraps), the cursor back on the list */
    fun shoulder(right: Boolean) {
        setTab(CollectionsModel.nextTab(state, tab, right))
    }

    fun setTab(t: Tab) {
        if (t == tab) return
        closeKb()
        tab = t; zone = Zone.LIST; btn = 0; said = null
        layoutSearch()
        wantPick()
        invalidate()
    }

    // ---------------------------------------------------------------- the lists as they show now

    private fun fav(t: Tab = tab) = favOnly[t] == true
    private fun n(t: Tab = tab) = CollectionsModel.count(state, t, fav(t), q(t))
    private fun index(t: Tab = tab): Int = (sel[t] ?: 0).coerceIn(0, maxOf(0, n(t) - 1))
    private fun lookCat(): CollectionsModel.LookCat? = state?.looks?.getOrNull(index(Tab.LOOKS))

    private fun fight(): Boolean = inFight() || state?.combat == true

    /** the buttons of the details pane, in order (CollectionsModel.buttons: the actions, then the game's own window) */
    private fun buttons(): List<CollectionsModel.Btn> = CollectionsModel.buttons(state, tab, fav(), index(), fight(), q())

    /** a button pressed (A on it, a finger, or its face button): ONE tap on its cell = ONE call in the game */
    private fun press(b: CollectionsModel.Btn) {
        if (b.key == CollectionsModel.WIN) { onGameWindow()?.let { say(it) }; return }
        if (!b.enabled) {
            say(Tr.t(when {
                fight() -> "After the fight"
                state?.keys?.on != true -> "Waiting for the room's row"
                b.waiting -> "One moment"
                else -> "Not here"
            }))
            return
        }
        val cell = CollectionsModel.actCell(state, b.key) ?: return
        val sent = TapBridge.tap(context, state?.door?.pad, cell.first, cell.second) { w -> Log.i(TAG, "${b.key}: refused ($w)") }
        Log.i(TAG, "${b.key} ${if (sent) "sent" else "not sent"} (${cell.first} ${cell.second})")
    }
    private fun pressKey(key: String) { buttons().firstOrNull { it.key == key }?.let { press(it) } }

    // ---------------------------------------------------------------- the pick (co2): the entry under the cursor, told to the add-on

    private var askedFor: String? = null
    private var askedAt = -1_000_000L
    private val pickRun = Runnable { sendPick() }

    /** the cursor rests on an entry the add-on has not echoed: its pick goes after PICK_REST_MS (one at a time) */
    private fun wantPick() {
        removeCallbacks(pickRun)
        if (!shown || state?.keys?.on != true) return
        val k = CollectionsModel.kind(tab) ?: return
        val tg = CollectionsModel.target(state, tab, fav(), index(), q()) ?: return
        if (CollectionsModel.echoed(state, k, tg.first)) return
        postDelayed(pickRun, PICK_REST_MS)
    }

    private fun sendPick() {
        val k = CollectionsModel.kind(tab) ?: return
        val tg = CollectionsModel.target(state, tab, fav(), index(), q()) ?: return
        if (CollectionsModel.echoed(state, k, tg.first)) return
        val now = SystemClock.uptimeMillis()
        val what = "$k:${tg.first}"
        if (what == askedFor && now - askedAt < RETRY_MS) { postDelayed(pickRun, RETRY_MS - (now - askedAt) + 50); return }
        val cells = CollectionsModel.pickCells(state, k, tg.second) ?: return
        val sent = TapBridge.tapsSpaced(context, state?.door?.pad, cells, PICK_GAP_MS) { w -> Log.i(TAG, "pick: refused ($w)") }
        if (sent) { askedFor = what; askedAt = now }
        Log.i(TAG, "pick $what (#${tg.second}) ${if (sent) "sent" else "not sent"}")
    }

    /** the add-on's answer to a tap (`collack`): a refusal says why, in the game's own words where it gave them */
    fun onAck(msg: JSONObject) {
        val a = CollectionsModel.parseAck(msg) ?: return
        lastAck = a
        if (a.op != "pick") CollectionsModel.ackLine(a)?.let { say(it) }
        invalidate()
    }

    private fun say(line: String) { said = line; saidAt = SystemClock.uptimeMillis(); invalidate(); postDelayed({ invalidate() }, SAY_MS + 50) }

    // ---------------------------------------------------------------- the controller

    /** a press the add-on relayed ({"type":"collpad"}); only while this room shows (the host checks) */
    fun onPad(msg: JSONObject) {
        val n = msg.optInt("n", -1)
        if (n == lastPadN) return
        lastPadN = n
        if (msg.has("lost")) { invalidate(); return }
        val k = msg.optString("k")
        // the search's keyboard has the presses (from the host's own reader): their relayed copies are dropped, the closing one too
        if (kbOpen) return
        if (swallow != null && SystemClock.uptimeMillis() - swallowAt < SWALLOW_MS) { if (swallow == k) { swallow = null; return } } else swallow = null
        onKey(k)
    }

    /** one press (relayed, or a test's) */
    fun onKey(k: String) {
        when (k) {
            "PADLSHOULDER", "PADRSHOULDER" -> { shoulder(k == "PADRSHOULDER"); return }
            "PADDUP", "PADDDOWN", "PADDLEFT", "PADDRIGHT" -> move(k)
            "PAD1" -> a()
            "PAD2" -> back()
            "PAD4" -> if (zone == Zone.LIST || zone == Zone.BUTTON) pressKey("fav")                  // Y: Favorite / Unfavorite
            // X: on the search box its voice page; else the random favorite (a mount, or a pet: the user's pick "Add random pet")
            "PAD3" -> when {
                zone == Zone.SEARCH -> if (VoiceUi.micShown(context)) openKb(voice = true)
                zone != Zone.LIST && zone != Zone.BUTTON -> {}
                tab == Tab.MOUNTS -> pressKey("rnd")
                tab == Tab.PETS -> pressKey("rp")
            }
        }
        wantPick()
        invalidate()
    }

    private fun move(k: String) {
        val cols = CollectionsModel.cols(tab)
        when (zone) {
            Zone.LIST -> {
                val next = CollectionsModel.step(index(), n(), cols, k)
                if (next != null) { sel[tab] = next; return }
                when (k) {
                    "PADDUP" -> zone = when {
                        CollectionsModel.hasFavFilter(tab) -> Zone.FILTER
                        CollectionsModel.hasSearch(tab) -> Zone.SEARCH
                        else -> zone
                    }
                    "PADDRIGHT" -> zone = if (tab == Tab.LOOKS && (lookCat()?.looks?.isNotEmpty() == true)) Zone.LOOKS else Zone.BUTTON
                }
            }
            // the filter row: Favorites only | the search box
            Zone.FILTER -> when (k) {
                "PADDDOWN" -> zone = Zone.LIST
                "PADDRIGHT" -> zone = if (CollectionsModel.hasSearch(tab)) Zone.SEARCH else Zone.BUTTON
            }
            Zone.SEARCH -> when (k) {
                "PADDDOWN" -> zone = Zone.LIST
                "PADDLEFT" -> if (CollectionsModel.hasFavFilter(tab)) zone = Zone.FILTER
                "PADDRIGHT" -> zone = Zone.BUTTON
            }
            Zone.LOOKS -> {
                val l = lookCat()?.looks.orEmpty()
                val next = CollectionsModel.step(lookSel, l.size, CollectionsModel.LOOK_COLS, k)
                if (next != null) { lookSel = next; return }
                when (k) {
                    "PADDLEFT" -> zone = Zone.LIST
                    "PADDDOWN" -> zone = Zone.BUTTON
                }
            }
            Zone.BUTTON -> {
                val b = buttons()
                val pair = paired(b)
                val looks = tab == Tab.LOOKS && lookCat()?.looks?.isNotEmpty() == true
                when (k) {
                    // the paired first row (Summon | Favorite) is ONE row for up / down
                    "PADDUP" -> when {
                        pair && btn <= 1 -> {}
                        pair && btn == 2 -> btn = 0
                        btn > 0 -> btn--
                        looks -> zone = Zone.LOOKS
                    }
                    "PADDDOWN" -> when {
                        pair && btn <= 1 -> btn = 2
                        btn < b.size - 1 -> btn++
                    }
                    "PADDRIGHT" -> if (pair && btn == 0) btn = 1
                    "PADDLEFT" -> if (pair && btn == 1) btn = 0 else zone = if (looks) Zone.LOOKS else Zone.LIST
                }
            }
        }
    }

    private fun a() {
        when (zone) {
            Zone.FILTER -> toggleFav()
            Zone.SEARCH -> openKb(voice = false)
            Zone.LIST -> if (tab == Tab.LOOKS && lookCat()?.looks?.isNotEmpty() == true) { zone = Zone.LOOKS; lookSel = 0 } else listA()
            Zone.LOOKS -> {}
            Zone.BUTTON -> buttons().getOrNull(btn)?.let { press(it) }
        }
    }

    /** A on the list itself: the tab's first action (Summon / Dismiss, Use) */
    private fun listA() {
        when (tab) {
            Tab.MOUNTS, Tab.PETS -> pressKey("sum")
            Tab.TOYS -> pressKey("use")
            else -> {}
        }
    }

    private fun back() {
        when (zone) {
            Zone.LIST -> onLeave()
            else -> zone = Zone.LIST
        }
    }

    private fun toggleFav() {
        favOnly[tab] = !fav()
        sel[tab] = 0; first[tab] = 0
        wantPick()
        invalidate()
    }

    // ---------------------------------------------------------------- drawing

    private val hits = ArrayList<Pair<RectF, () -> Unit>>()
    private var listBox = RectF()
    private var lookBox = RectF()
    private val bmp = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun cy(p: Paint, y: Float) = y - (p.ascent() + p.descent()) / 2f
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int = Theme.text, max: Float = 9999f, right: Boolean = false) {
        val p = UiKit.bodyPaint(size, col).apply { if (right) textAlign = Paint.Align.RIGHT }
        c.drawText(cut(s, p, max), x, cy(p, y), p)
    }
    /** [s] cut to [max] with an ellipsis, measured with the paint that draws it (a long heirloom name ran off the pane) */
    private fun cut(s: String, p: Paint, max: Float): String {
        if (p.measureText(s) <= max) return s
        var n = s.length
        while (n > 0 && p.measureText(s, 0, n) + p.measureText("…") > max) n--
        return s.substring(0, n).trimEnd() + "…"
    }
    /** a wrapped paragraph (new lines kept) up to [maxY]; returns the y under it */
    private fun para(c: Canvas, s: String, x: Float, y: Float, w: Float, size: Float, col: Int = Theme.text, maxY: Float = Float.MAX_VALUE): Float {
        val p = UiKit.bodyPaint(size, col)
        var yy = y
        for (block in s.split("\n")) {
            var line = ""
            for (word in block.split(" ")) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (p.measureText(t) > w && line.isNotEmpty()) {
                    if (yy > maxY) return yy
                    c.drawText(line, x, yy, p); yy += size * 1.3f; line = word
                } else line = t
            }
            if (line.isNotEmpty()) { if (yy > maxY) return yy; c.drawText(line, x, yy, p); yy += size * 1.3f }
        }
        return yy
    }
    private fun icon(id: Int) = Icons.get(id.takeIf { it > 0 } ?: Icons.QUESTION_MARK) ?: Icons.get(Icons.QUESTION_MARK)

    override fun onDraw(c: Canvas) {
        hits.clear()
        val w = width.toFloat().takeIf { it > 0f } ?: 1240f
        val h = height.toFloat().takeIf { it > 0f } ?: (1080 - Strip.HEIGHT).toFloat()
        c.drawColor(Theme.ink)
        val s = state
        UiKit.header(c, w, Tr.t("Collections"), CollectionsModel.note(s, tab, fav(), q()))
        tabRow(c, w)
        val bottom = h - 70f
        if (s == null || !CollectionsModel.loaded(s, tab)) {
            text(c, Tr.t("Waiting for the game's collections"), w / 2f - 260f, 400f, 28f, Theme.dim)
            drawButtons(c, RectF(w - 400f, bottom - 110f, w - 30f, bottom - 10f))
        } else when (tab) {
            Tab.MOUNTS, Tab.PETS -> listAndDetails(c, s, w, bottom)
            Tab.TOYS, Tab.HEIRLOOMS -> gridAndDetails(c, s, w, bottom)
            Tab.LOOKS -> looks(c, s, w, bottom)
        }
        val line = said?.takeIf { SystemClock.uptimeMillis() - saidAt < SAY_MS }
        if (line != null) text(c, line, 30f, h - 34f, 24f, Theme.gold, w / 2f)
        if (kbOpen) return                                  // the keyboard covers the bottom (its own hints)
        UiKit.hints(c, w - 22f, h - 34f, "rev_rshoulder" to Tr.t("Tabs"), UiKit.backGlyph() to Tr.t(if (zone == Zone.LIST) "Home" else "Back"))
    }

    private fun tabRow(c: Canvas, w: Float) {
        val tabs = CollectionsModel.tabs(state)
        val x0 = 12f + UiKit.TAB_END_W
        val tw = (w - 2f * x0 - 8f * (tabs.size - 1)) / tabs.size
        val rs = tabs.indices.map { RectF(x0 + it * (tw + 8f), 72f, x0 + it * (tw + 8f) + tw, 146f) }
        for ((i, t) in tabs.withIndex()) {
            UiKit.tab(c, rs[i], CollectionsModel.tabWord(state, t), t == tab)
            hits += RectF(rs[i]) to { setTab(t) }
        }
        UiKit.tabEnds(c, rs.first(), rs.last())
    }

    private fun favBox(c: Canvas, y: Float) {
        val on = fav()
        UiKit.check(c, 40f, y, 30f, on)
        text(c, Tr.t("Favorites only"), 66f, y, 24f)
        val r = RectF(14f, y - 26f, 300f, y + 26f)
        if (zone == Zone.FILTER) UiKit.focus(c, r)
        hits += r to { zone = Zone.FILTER; toggleFav() }
    }

    /** the details pane's buttons stacked in [r] from its bottom up */
    /** the first two buttons share a row when they are the entry's two actions (Summon / Use beside Favorite), as the mock-up */
    private fun paired(b: List<CollectionsModel.Btn>) = b.size >= 3 && b[0].key in setOf("sum", "use") && b[1].key == "fav"
    private fun rowsOf(b: List<CollectionsModel.Btn>) = if (paired(b)) b.size - 1 else b.size
    private fun btnTop(bottom: Float) = bottom - 10f - rowsOf(buttons()) * BTN_PITCH

    private fun drawButtons(c: Canvas, r: RectF) {
        val b = buttons()
        val rows = rowsOf(b)
        btn = btn.coerceIn(0, maxOf(0, b.size - 1))
        for ((i, x) in b.withIndex()) {
            val rowI = if (paired(b) && i >= 1) i - 1 else i
            val top = r.bottom - (rows - rowI) * BTN_PITCH + 14f
            val half = paired(b) && i <= 1
            val left = if (half && i == 1) r.centerX() + 7f else r.left
            val right = if (half && i == 0) r.centerX() - 7f else r.right
            val br = RectF(left, top, right, top + BTN_PITCH - 14f)
            val st = if (x.enabled) UiKit.Button.UP else UiKit.Button.DISABLED
            if (x.glyph != null) UiKit.button(c, br, x.label, x.glyph, st, waiting = x.waiting) else UiKit.button(c, br, Tr.t(x.label), st)
            if (zone == Zone.BUTTON && btn == i) UiKit.focus(c, br)
            hits += br to { zone = Zone.BUTTON; btn = i; press(x) }
        }
    }

    // ---------------------------------------------------------------- Mounts / Pets: the list + details (coll_1_mounts)

    private fun listAndDetails(c: Canvas, s: State, w: Float, bottom: Float) {
        val split = 640f
        favBox(c, 186f)
        UiKit.pane(c, RectF(10f, 222f, split - 6f, bottom))
        val rowH = 74f
        val visible = ((bottom - 228f) / rowH).toInt()
        val count = n()
        val at = index()
        val f = CollectionsModel.scrollFor(at, first[tab] ?: 0, visible, count)
        first[tab] = f
        listBox = RectF(10f, 222f, split - 6f, bottom)
        if (count == 0) text(c, Tr.t(if (q().isNotBlank()) "No match" else if (fav()) "No favorites" else "None collected"), 40f, 270f, 24f, Theme.dim)
        for (k in 0 until visible) {
            val i = f + k
            if (i >= count) break
            val y = 228f + k * rowH
            val r = RectF(14f, y, split - 10f, y + 72f)
            UiKit.listLine(c, r, i == at)
            val (name, ic, isFav, dim, active) = if (tab == Tab.MOUNTS) {
                val m = CollectionsModel.mounts(s, fav(), q())[i]
                Row(m.name, m.icon, m.fav, CollectionsModel.mountRefused(s, m), s.ms.active == m.id)
            } else {
                val p = CollectionsModel.pets(s, fav(), q())[i]
                Row(p.name, p.icon, p.fav, CollectionsModel.petRefused(s, p), s.ps.summoned == p.guid)
            }
            UiKit.slot(c, icon(ic), r.left + 12f, r.top + 8f, 56f, dim = dim)
            text(c, name, r.left + 88f, r.centerY(), 26f, if (dim) Theme.dim else Color.WHITE, 400f)
            if (active) text(c, Tr.t("Summoned"), r.right - 60f, r.centerY(), 20f, GREEN, right = true)
            if (isFav) text(c, STAR, r.right - 20f, r.centerY(), 30f, GOLD_STAR, right = true)
            if (zone == Zone.LIST && i == at) UiKit.focus(c, r)
            hits += r to { zone = Zone.LIST; sel[tab] = i }
        }
        UiKit.pane(c, RectF(split, 156f, w, bottom), right = true)
        UiKit.paneDivider(c, split, 156f, bottom)
        val x0 = split + 30f
        val btnTop = btnTop(bottom)
        if (count > 0) {
            if (tab == Tab.MOUNTS) {
                val m = CollectionsModel.mounts(s, fav(), q())[at]
                details(c, w, x0, m.icon, m.name, listOfNotNull(if (m.fav) "$STAR ${Tr.t("Favorite")}" else null).joinToString("  "),
                    CollectionsModel.mountLine(s, m), CollectionsModel.mountRefused(s, m), m.source, m.desc, btnTop)
            } else {
                val p = CollectionsModel.pets(s, fav(), q())[at]
                val sub = listOfNotNull(if (p.level > 0) "${Tr.t("Level")} ${p.level}" else null,
                    if (p.fav) "$STAR ${Tr.t("Favorite")}" else null).joinToString("  ")
                details(c, w, x0, p.icon, p.name, sub, CollectionsModel.petLine(s, p), CollectionsModel.petRefused(s, p), p.source, p.desc, btnTop,
                    species = p.species)
            }
        }
        drawButtons(c, RectF(x0, btnTop, w - 30f, bottom - 10f))
    }

    private data class Row(val name: String, val icon: Int, val fav: Boolean, val dim: Boolean, val active: Boolean)

    /** the details: the framed icon, the name, a gold line, a state line (green, or the game's refusal in red), the source, the text */
    private fun details(c: Canvas, w: Float, x0: Float, ic: Int, name: String, sub: String?, state: String?, refused: Boolean,
                        source: String?, desc: String?, maxY: Float, iconSize: Float = 150f, species: String? = null) {
        UiKit.framed(c, icon(ic), x0, 190f, iconSize)
        val tx = x0 + iconSize + 22f
        text(c, name, tx, 226f, 32f, Color.WHITE, w - tx - 30f)
        var y = 270f
        if (!species.isNullOrEmpty()) { text(c, species, tx, y, 22f, Theme.text, w - tx - 30f); y += 36f }
        if (!sub.isNullOrEmpty()) { text(c, sub, tx, y, 22f, Theme.gold, w - tx - 30f); y += 38f }
        if (!state.isNullOrEmpty()) text(c, state, tx, y, 22f, if (refused) RED else GREEN, w - tx - 30f)
        var py = 190f + iconSize + 50f
        if (!source.isNullOrEmpty()) py = para(c, source, x0, py, w - x0 - 30f, 23f, Theme.gold, maxY - 40f) + 8f
        if (!desc.isNullOrEmpty()) para(c, desc, x0, py, w - x0 - 30f, 23f, Theme.dim, maxY - 40f)
    }

    // ---------------------------------------------------------------- Toys / Heirlooms: the grid + details (coll_2_toys)

    private fun gridAndDetails(c: Canvas, s: State, w: Float, bottom: Float) {
        val split = 700f
        if (tab == Tab.TOYS) favBox(c, 186f)
        val top = 222f                                      // the filter row above: Favorites only (Toys) and the search box
        UiKit.pane(c, RectF(10f, top, split - 6f, bottom))
        val cols = CollectionsModel.TOY_COLS
        val sz = 88f; val pitch = 108f
        val caveat = if (tab == Tab.TOYS) CollectionsModel.toyFilterLine(s) else
            if (s.heir?.partial == true) Tr.t("Only what the game's own heirloom filter shows") else null
        val gridBottom = bottom - (if (caveat != null) 80f else 10f)
        val visible = ((gridBottom - top - 26f) / pitch).toInt().coerceAtLeast(1)
        val count = n()
        val rows = (count + cols - 1) / cols
        val at = index()
        val f = CollectionsModel.scrollFor(at / cols, first[tab] ?: 0, visible, rows)
        first[tab] = f
        listBox = RectF(10f, top, split - 6f, gridBottom)
        if (count == 0) text(c, Tr.t(if (q().isNotBlank()) "No match" else if (fav()) "No favorites" else "None here"), 40f, top + 50f, 24f, Theme.dim)
        for (k in 0 until visible * cols) {
            val i = f * cols + k
            if (i >= count) break
            val x = 36f + (k % cols) * pitch; val y = top + 26f + (k / cols) * pitch
            val (ic, has) = if (tab == Tab.TOYS) CollectionsModel.toys(s, fav(), q())[i].let { it.icon to it.has }
                else CollectionsModel.heirlooms(s, q())[i].let { it.icon to it.has }
            UiKit.slot(c, icon(ic), x, y, sz, dim = !has)
            val r = RectF(x - 6f, y - 6f, x + sz + 6f, y + sz + 6f)
            if (i == at && zone == Zone.LIST) UiKit.focus(c, r)
            hits += r to { zone = Zone.LIST; sel[tab] = i }
        }
        if (caveat != null) para(c, caveat, 36f, bottom - 56f, split - 70f, 21f, Theme.dim)
        UiKit.pane(c, RectF(split, 156f, w, bottom), right = true)
        UiKit.paneDivider(c, split, 156f, bottom)
        val x0 = split + 30f
        val btnTop = btnTop(bottom)
        if (count > 0) {
            if (tab == Tab.TOYS) {
                val t = CollectionsModel.toys(s, fav(), q())[at]
                val sub = listOfNotNull(Tr.t("Toy"), if (t.fav) "$STAR ${Tr.t("Favorite")}" else null).joinToString("  ")
                details(c, w, x0, t.icon, t.name, sub, if (t.has) null else Tr.t("Not collected"), !t.has, null,
                    t.tip.joinToString("\n").ifEmpty { null }, btnTop, iconSize = 130f)
            } else {
                val e = CollectionsModel.heirlooms(s, q())[at]
                details(c, w, x0, e.icon, e.name, Tr.t("Heirloom"), if (e.has) Tr.t("Collected") else Tr.t("Not collected"), !e.has,
                    e.source, null, btnTop, iconSize = 130f)
            }
        }
        drawButtons(c, RectF(x0, btnTop, w - 30f, bottom - 10f))
    }

    // ---------------------------------------------------------------- Appearances: the categories + the looks (coll_3_appearances)

    private fun looks(c: Canvas, s: State, w: Float, bottom: Float) {
        val split = 330f
        UiKit.pane(c, RectF(10f, 156f, split - 6f, bottom))
        val cats = s.looks.orEmpty()
        val rowH = 57f
        val visible = ((bottom - 160f) / rowH).toInt()
        val at = index()
        val f = CollectionsModel.scrollFor(at, first[tab] ?: 0, visible, cats.size)
        first[tab] = f
        listBox = RectF(10f, 156f, split - 6f, bottom)
        if (cats.isEmpty()) text(c, Tr.t("None collected"), 40f, 200f, 24f, Theme.dim)
        for (k in 0 until visible) {
            val i = f + k
            if (i >= cats.size) break
            val y = 160f + k * rowH
            val r = RectF(14f, y, split - 10f, y + 56f)
            UiKit.listLine(c, r, i == at)
            text(c, cats[i].name, r.left + 20f, r.centerY(), 24f, Color.WHITE, 220f)
            text(c, "${cats[i].count}", r.right - 16f, r.centerY(), 22f, Theme.dim, right = true)
            if (zone == Zone.LIST && i == at) UiKit.focus(c, r)
            hits += r to { zone = Zone.LIST; if (sel[tab] != i) { sel[tab] = i; lookSel = 0; lookFirst = 0 } }
        }
        UiKit.pane(c, RectF(split, 156f, w, bottom), right = true)
        UiKit.paneDivider(c, split, 156f, bottom)
        val cat = cats.getOrNull(at)
        val btnTop = btnTop(bottom)
        if (cat != null) {
            text(c, "${cat.name}: ${cat.count} ${Tr.t("looks collected")}", split + 30f, 190f, 28f, Theme.gold, w - split - 60f)
            val cols = CollectionsModel.LOOK_COLS
            val sz = 150f; val px = 172f; val py = 200f
            val gridTop = 236f
            val gridBottom = btnTop - 70f
            val vis = ((gridBottom - gridTop) / py).toInt().coerceAtLeast(1)
            val l = cat.looks
            lookSel = lookSel.coerceIn(0, maxOf(0, l.size - 1))
            lookFirst = CollectionsModel.scrollFor(lookSel / cols, lookFirst, vis, (l.size + cols - 1) / cols)
            lookBox = RectF(split, gridTop - 10f, w, gridBottom)
            for (k in 0 until vis * cols) {
                val i = lookFirst * cols + k
                if (i >= l.size) break
                val x = split + 40f + (k % cols) * px; val y = gridTop + (k / cols) * py
                UiKit.framed(c, icon(l[i].icon), x, y, sz)
                if (l[i].visual in cat.worn) text(c, Tr.t("Worn"), x + sz / 2f - 26f, y + sz + 22f, 20f, GREEN)
                val r = RectF(x - 4f, y - 4f, x + sz + 4f, y + sz + 4f)
                if (zone == Zone.LOOKS && i == lookSel) UiKit.focus(c, r)
                hits += r to { zone = Zone.LOOKS; lookSel = i }
            }
            val cap = CollectionsModel.lookCapLine(cat)
            val words = Tr.t("Looks are changed at a Transmogrifier, in the game's own window.") + (cap?.let { "  $it." } ?: "")
            para(c, words, split + 30f, btnTop - 40f, w - split - 60f, 22f, Theme.dim)
        }
        drawButtons(c, RectF(w - 400f, btnTop, w - 30f, bottom - 10f))
    }

    // ---------------------------------------------------------------- touch

    private var downY = 0f
    private var lastY = 0f
    private var downX = 0f
    private var moved = false
    private var dragAcc = 0f
    private var dragLooks = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastY = e.y; moved = false; dragAcc = 0f; dragLooks = lookBox.contains(e.x, e.y) && tab == Tab.LOOKS }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (Math.abs(e.y - downY) > slop || Math.abs(e.x - downX) > slop)) moved = true
                if (moved) {
                    dragAcc += lastY - e.y
                    val step = if (dragLooks) 200f else if (tab == Tab.TOYS || tab == Tab.HEIRLOOMS) 108f else 74f
                    while (Math.abs(dragAcc) >= step) {
                        val d = if (dragAcc > 0) 1 else -1
                        dragAcc -= d * step
                        scrollBy(d)
                    }
                    invalidate()
                }
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) hits.lastOrNull { it.first.contains(e.x, e.y) }?.second?.invoke()
                wantPick()
                invalidate()
            }
        }
        return true
    }

    /** a finger's drag: the selection moves a row (the list follows it) */
    private fun scrollBy(rows: Int) {
        if (dragLooks) {
            val l = lookCat()?.looks.orEmpty()
            lookSel = (lookSel + rows * CollectionsModel.LOOK_COLS).coerceIn(0, maxOf(0, l.size - 1))
        } else {
            sel[tab] = (index() + rows * CollectionsModel.cols(tab)).coerceIn(0, maxOf(0, n() - 1))
        }
    }

    companion object {
        const val TAG = "WCCOLL"
        const val PICK_REST_MS = 250L
        const val PICK_GAP_MS = 120L
        const val BTN_PITCH = 104f
        const val RETRY_MS = 1500L
        const val RETRY_MAX = 3
        const val SAY_MS = 4000L
        /** the search box on the filter row (beside Favorites only; the same place on every named tab) */
        const val SEARCH_X = 318f
        const val SEARCH_Y = 156f
        const val SEARCH_W = 300f
        const val SEARCH_H = 60f
        /** the keyboard's D-pad repeat (Professions' / Bags') */
        const val KB_REPEAT_FIRST_MS = 280L
        const val KB_REPEAT_MS = 70L
        /** the B that closed the keyboard is not also a B Home, and its relayed copy is dropped within this */
        const val B_AFTER_KB_MS = 400L
        const val SWALLOW_MS = 3000L
        const val STAR = "★"
        val GOLD_STAR = Color.rgb(255, 210, 0)
        val GREEN = Color.rgb(30, 255, 0)
        val RED = Color.rgb(255, 72, 64)
    }
}
