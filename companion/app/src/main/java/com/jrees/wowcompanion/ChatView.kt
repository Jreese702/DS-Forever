package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.json.JSONObject
import com.jrees.wowcompanion.ChatPad.Board as Board
import com.jrees.wowcompanion.ChatPad.Focus as Focus

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** 48 dp, the touch floor, on this 369 dpi panel */
private const val TOUCH = 112

/**
 * The bottom bar's Home button stands 34 px over a room's lower edge, in the middle (x 550..690;
 * the user's ruling on the bar, 2026-09-28). The message bar's children end 12 px over the row's
 * lower edge, so with nothing under it the row is this much higher. Asked by UI Art.
 */
private const val HOME_CLEAR = 24

/** room at the right of the message field for the A / Y glyph, and at the right of a line for the A glyph */
private const val BAR_GLYPH_W = 60
private const val LINE_GLYPH_W = 66

/** UI Art's SHEET_chat_rework (kitpreview ChatReworkSample, art-kit d30bfb01): the header, the bar, the board's head */
private const val HEAD_H = 92            // the type row: tabs 14..84 (UI Art's ChatTabsSample)
/** the INPUT screen (UI Art's SHEET_chat_input): the type row 104 px tabs at 12 (full width), the bar two lines (168 px) */
private const val HEAD_H_IN = 120
private const val BAR_H_IN = 168
/** the input coming up / going: the log rises behind the row as the board comes up (UI Art: ~240 ms on the app's curve) */
private const val INPUT_MS = 240L
private const val BAR_H = 80
/** the type row (UiKit.TabGaps, UI Art's ChatTabsSample): 16 px in, at most 170 px a tab, to 150 px from the right (Start + funnel) */
private const val TAB_LEFT = 16f
private const val TAB_W = 170f
private const val TABS_RIGHT = 150f
/** issue 693: the narrowest a tab of the row gets before tabs are left out (ChatTabs.window) */
private const val TAB_MIN_W = 150f

private fun lp(w: Int, h: Int, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h).apply { if (weight > 0f) this.weight = weight }

/** One line of the log, as Chat.lua sent it. */
private class Line(o: JSONObject) {
    val ch: String = o.optString("ch", "other")
    // the addon's sentinels are control characters; a name that starts with one is not a name
    val who: String = o.optString("who", "").let { if (it.isNotEmpty() && it[0].code > 3) it else "" }
    val text: String = o.optString("text", "")
    val chan: String = o.optString("chan", "")
    val idx: Int = o.optInt("idx", 0)
    val cls: String = o.optString("cls", "")
    val style: String = o.optString("style", "")
    val out: Boolean = o.optString("dir", "") == "out"
    val me: Boolean = o.optBoolean("me", false)
    val hm: String = o.optString("hm", "")
    /** issue 716: Chat.lua marked this system line as the answer to the player's own whisper ("No player named ..."): it shows anyway */
    val bounce: Boolean = o.optBoolean("bounce", false)
    /** who the line is with, as the tabs and the whisper target keep them: a Battle.net friend by their key (issue 754), else [who] */
    val person: String = ChatNames.person(who, o.optString("bn", ""))
    /** what the text links (Chat.lua chat11: items, spells, quests, players), in the order they stand */
    val links: List<ChatLinks.Link> = o.optJSONArray("links")?.let { a ->
        (0 until a.length()).mapNotNull { k ->
            a.optJSONObject(k)?.let { l ->
                ChatLinks.Link(l.optString("k"), if (l.has("id")) l.optInt("id") else null, l.optString("n"),
                    if (l.has("p")) l.optString("p") else null)
            }
        }
    } ?: emptyList()
    /** every link's name and its own colour (Chat.lua chat16: the code the game put before it), in order */
    val lc: List<Pair<String, Int>> = o.optJSONArray("lc")?.let { a ->
        (0 until a.length()).mapNotNull { k ->
            a.optJSONObject(k)?.let { l ->
                val c = l.optString("c")
                if (c.length == 6) runCatching { l.optString("n") to Color.parseColor("#$c") }.getOrNull() else null
            }
        }
    } ?: emptyList()
    var drawn: CharSequence? = null
    var nameAt = -1             // where draw() put the sender's name, and the text
    var nameEnd = -1
    var textAt = 0
    var picks: List<Pick>? = null

    /** a line somebody ELSE wrote: the only kind a whisper can answer */
    val answerable: Boolean
        get() = who.isNotEmpty() && !me && ch !in NOT_PEOPLE

    companion object {
        // chat37's experience / honor / reputation / skill-up lines are the game's sentences, never a person's
        val NOT_PEOPLE = setOf("npc", "system", "loot", "money", "currency", "info", "error", "other", "xp", "honor", "rep", "skill")
    }
}

/** a thing on a selected line the cursor can pick: its sender, or what its text links; [range] = its words in the drawn line */
private class Pick(val link: ChatLinks.Link, val range: IntRange, val sender: Boolean)

/** one box of the filter checklist as drawn: its [ChatFilter] key, its words and its chat colour (the game's swatch) */
private class Box(val key: String, val label: String, val colour: Int)

/** a chat type the module sends on (ChatStream.TYPES' keys); [usable] = the player can talk there right now */
private class Kind(val key: String, val label: String, val colour: Int, val usable: Boolean = true)

/** the game's own limit on one chat message (the voice page's words stop there: feat/big-voice) */
private const val MAX_MESSAGE = 255

/** the bar's Send (quick chat): its width right of the field */
private const val SEND_W = 220

/** the 712 follow-up: the bar's Link button (the input screen): its width at the bar's right end */
private const val LINK_W = 190

/**
 * THE CHAT MODULE: the game's chat on the bottom screen, read and written without covering play.
 *
 * THE CHAT REWORK (the user, 2026-10-07; UI Art's SHEET_chat_rework, "we can build it as shown", without the Send by the bar):
 *  - a header with Select's (View) glyph and the Map room's funnel: Select opens the FILTER MENU (the filter row is gone; Start
 *    is Home's pause wheel in every room, the user 10-09), a CHECKLIST of the message types since 2026-11-16 ([ChatFilter]);
 *  - the log; a selected line offers its LINKS (its sender, then the items / spells / quests / players its text links): left /
 *    right picks one (the gold box round its words), A opens its view (the game's tooltip; a player's Whisper);
 *  - the message bar: the chat TYPE as three of the game's hanging tabs (LB / RB slide them; the X menu is gone), the field;
 *  - the field shows the game's edit box HEADER ("Say:", "Tell Name:", "2. Trade - City:") and the words in the type's colour
 *    ([ChatHeader], the user 2026-11-16);
 *  - under it THE BOARD, two pages X swaps: QUICK CHAT (11 phrases; since 2026-11-16 a phrase goes INTO THE BAR and the bar's Send,
 *    or Start, sends it) and the companion's KEYBOARD (Start = Send);
 *  - while the board is up the log also shows big on the TOP screen, see-through over the game: the ADD-ON draws it (Chat.lua
 *    chat13, the user: "can we make it part of the wow addon instead of an overlay?"); this view only says when.
 * The rules of the controller are [ChatPad]'s; this view draws them and does the acts.
 *
 * SENDING GOES THROUGH THE ADD-ON (the user, 2026-10-07: "Send from the add-on, like quick chat"; it replaced the 09-28 typed chat,
 * whose injected letters made Android's keyboard app pop up over this screen): [ChatStream] mirrors the message into Chat.lua's
 * buffer one pad tap a character as it is typed, checks it and sends with ONE tap on the add-on's Send cell. Nothing is typed into
 * the game, and no Android keyboard is ever raised: a finger on the field opens the companion's own keyboard too.
 *
 * THE LOG IS KEPT HERE, NOT IN THE ADDON. Chat.lua re-sends its whole ring with every document; lines are appended by (session,
 * line number), so a /reload keeps the history.
 */
class ChatView(c: Context, @Suppress("UNUSED_PARAMETER") onSend: (String) -> Unit = {}) : LinearLayout(c), RoomKeep {

    /**
     * BottomSync round 3 (RoomKeep; the review, 2026-11-26: "Chat's keyboard and typed text ... come back without their state" on the
     * bottom-grid return, a rebuild): what is written, where it goes (the type, the whisper's person) and the board, for a host made
     * again. Laid back after the room's own landing (its onShown sets the log first: posted after it), with no game action but the
     * add-on told the type again (as every landing does)
     */
    override fun keepUi(): Map<String, String> = buildMap {
        if (typed.isNotEmpty()) put("typed", typed)
        // issue 693: the tab open, All's own target, and this login's whisper partners (a whisper opened from another room has no line yet)
        put("tab", tabId)
        put("allTarget", allTarget.id)
        if (partners.list.isNotEmpty()) put("partners", partners.list.joinToString("\n"))
        if (board != Board.NONE) put("board", board.name)
        group?.let { put("group", it.name) }        // a rebuild is not a group change: a pick by hand while grouped stays
    }
    override fun restoreUi(k: Map<String, String>) {
        post {
            k["partners"]?.split("\n")?.asReversed()?.forEach { partners.touch(it) }
            k["allTarget"]?.let { id -> ChatTabs.Target.fromKey(id, chans = chans)?.let { allTarget = it } }
            // the tab only when it is still there (ChatTabs.find: gone = All; a whisper's always is)
            k["tab"]?.let { id -> tabId = ChatTabs.find(id, tabsNow(id)).id }
            k["typed"]?.let { typed = it }
            k["group"]?.let { g -> ChatGroupDefault.Group.values().firstOrNull { it.name == g }?.let { group = it } }
            syncTarget(tell = true)
            refill()
            val b = k["board"]?.let { n -> Board.values().firstOrNull { it.name == n } } ?: Board.NONE
            if (b != Board.NONE) { setBoard(b, animate = false); pad.focus = if (b == Board.QUICK) pad.quickFocus(scene()) else Focus.Field }
            showTyped(); invalidate()
        }
    }

    /** Whether the module may send: only while the game is provably in the world. */
    private var sendEnabled = false
        set(v) { if (field != v) { field = v; applySendState() } }

    // the game going live or quiet is learnt by looking, twice a second; the stream's unanswered sends time out on the same beat
    private val watch = object : Runnable {
        override fun run() {
            sendEnabled = GameInput.live()
            stream.tick()
            // issue 738 (2026-12-21): "Sending…" stays while it is true (a long message takes up to a minute to go out on a stream)
            if (noticeUntil != 0L && notice == "Sending…" && stream.sending) noticeUntil = System.currentTimeMillis() + 1000L
            if (noticeUntil in 1..System.currentTimeMillis()) { noticeUntil = 0; invalidate() }
            if (isAttachedToWindow && !watchPaused) postDelayed(this, 500)
        }
    }
    /** the bottom screen kept while away (CompanionHost.park, the review): the watch stops until [resumeWatch] (its window stays added) */
    private var watchPaused = false
    fun pauseWatch() { watchPaused = true; removeCallbacks(watch) }
    fun resumeWatch() { watchPaused = false; if (isAttachedToWindow) { removeCallbacks(watch); post(watch) } }

    // ---- the controller
    private val pad = ChatPad()
    private var lastPadN = -1
    private var lastLeadsHome: Boolean? = null
    private val glowRect = android.graphics.Rect()

    /** B with nothing open: the hub leaves the module for Home (and lets the controller go) */
    var onLeave: () -> Unit = {}

    /** whether B leads Home right now (true) or closes something first (false); called on a change */
    var onBackChanged: (Boolean) -> Unit = {}

    /**
     * The add-on's pad cells, for [ChatStream] (the hub sets it: TapBridge.tapsSpaced with its pad document). Until then nothing
     * can be sent, and the module says so.
     */
    var tapper: (List<Pair<String, Int>>, Long) -> Boolean = { _, _ -> false }

    /** Whether the controller's cursor is drawn when this view shows. */
    var cursorOnShow = true
        set(v) { field = v; if (!v) { pad.focus = null; adapter.notifyDataSetChanged(); invalidate() } }

    /** issue 622: this login's log only ([ChatSinceLogin]: a logout, a switch or a client restart clears it) */
    private val book = ChatSinceLogin<Line>()
    private val history get() = book.lines
    private val shown = ArrayList<Line>()
    private var selected: Line? = null
    /** the checklist's boxes (ChatFilter keys) where something for the player arrived unseen: a whisper or group chat */
    private val unread = HashSet<String>()

    private var addonS = 0L     // the addon session the last document came from
    private var lastS = 0L      // the addon session the last numbered line came from
    private var lastI = 0       // and its line number
    private var legacyN = -1    // an addon from before line numbers: the last document's count

    // ---- where the message goes
    /**
     * the composer's key now (SAY .. WHISPER, "CHANNEL:<n>"): ALWAYS what the open tab sends to ([syncTarget]: the tab's own target, or
     * on All its [allTarget]); hold to talk swaps it for its send and puts it back
     */
    private var type = "SAY"
    /** issue 693: the tab open ([ChatTabs.Tab.id]); All by default, a tab that went falls back to All */
    private var tabId = ChatTabs.ALL_ID
    /** All's own send target, chosen on the chip; the group moves it ([ChatGroupDefault]), never the tab; Say when it is not there */
    private var allTarget = ChatTabs.Target.SAY
    /** this login's whisper partners, newest first (whisper lines either way, a whisper opened from another room) */
    private val partners = ChatTabs.Partners()
    /** the tabs whose lines for the player arrived unseen: a dot on the tab until it is opened */
    private val tabUnread = HashSet<String>()
    /** the chip's picker is open (the All tab) */
    private var pickerOpen = false
    /** the 712 follow-up: the Link picker is open over the board (it has the buttons while open: [ChatLinkPick.Cursor]) */
    private var linkOpen = false
    private val linkCursor = ChatLinkPick.Cursor()
    /**
     * the 712 follow-up: the names the Link picker offers, from the documents the app already has (the host sets them): the quest log's
     * titles and the bags' item names (then worn gear's), the game's own (never translated); null = that document has not come yet
     */
    var linkQuests: () -> List<String>? = { null }
    var linkItems: () -> List<String>? = { null }
    private var replyTo = ""        // the last person who whispered the player (the add-on keeps its own for Reply)
    private var whisperName = ""    // the person the WHISPER type goes to (a selected line's sender, another room's door)
    private var canParty = true
    private var canGuild = true
    private var canRaid = false
    /** the group the last chat document said (null = none yet: the app's start, a new login); [groupChanged] */
    private var group: ChatGroupDefault.Group? = null
    /** the channels the player has joined (Chat.lua chat16 `can.chans`): their numbers and names */
    private var chans: List<Pair<Int, String>> = emptyList()

    private fun can() = ChatTabs.Can(canParty, canRaid, canGuild, chans)
    private fun tabsNow(open: String = tabId): List<ChatTabs.Tab> = ChatTabs.tabs(can(), partners.list, open)
    private fun tabNow(): ChatTabs.Tab = ChatTabs.find(tabId, tabsNow())
    private fun targetsNow(): List<ChatTabs.Target> = ChatTabs.targets(can(), partners.list, allTarget)
    /** the chip's picker shows the places as they were when it opened: someone writing meanwhile cannot put a channel under the cursor */
    private var picks: List<ChatTabs.Target> = emptyList()
    private fun picksNow(): List<ChatTabs.Target> = if (pickerOpen) picks else targetsNow()

    /** the tab row as drawn: each tab's words and colour ([Kind.key] = the tab's id) */
    private fun kinds(): List<Kind> = tabsNow().map { Kind(it.id, tabLabel(it), tabColour(it)) }

    private fun tabLabel(t: ChatTabs.Tab): String = when (t.kind) {
        ChatTabs.Kind.ALL -> "All"
        ChatTabs.Kind.CHANNEL -> chanLabel(t.name)
        ChatTabs.Kind.WHISPER -> ChatNames.label(t.name, partners.list)
        else -> t.kind.name.lowercase().replaceFirstChar { it.uppercase() }
    }

    private fun tabColour(t: ChatTabs.Tab): Int = t.target?.let { targetColour(it) } ?: Theme.text

    /** a target's words on the chip and in its picker: Say, Party, a channel's short name, "→ Name" */
    private fun targetLabel(t: ChatTabs.Target): String = when (t.type) {
        "CHANNEL" -> chanLabel(t.name)
        "WHISPER" -> "→ ${ChatNames.label(t.name, partners.list)}"
        else -> t.type.lowercase().replaceFirstChar { it.uppercase() }
    }

    /** a target's chat colour: a channel's by its number now (the log's), a whisper's pink */
    private fun targetColour(t: ChatTabs.Target): Int = when (t.type) {
        "CHANNEL" -> t.key(chans)?.substringAfter(":")?.toIntOrNull()?.let { NUMBERED[it] } ?: Color.rgb(255, 192, 192)
        else -> colour(t.type.lowercase())
    }

    /** a composer key's colour (hold to talk's tabs, the field's words) */
    private fun keyColour(t: String): Int = when {
        t == "WHISPER" || t == "REPLY" -> colour("whisper")
        t.startsWith("CHANNEL:") -> NUMBERED[t.substringAfter(":").toIntOrNull() ?: 0] ?: Color.rgb(255, 192, 192)
        else -> colour(t.lowercase())
    }

    /** where the open tab sends now */
    private fun targetNow(): ChatTabs.Target = ChatTabs.sendTarget(tabNow(), allTarget)

    /**
     * The player is writing (or speaking, or picking a phrase) to one person: only the player moves that to another chat. A character named, a
     * kept tab that is there at last, a logout or a /reload with the words still in the bar moved it to All or a kept Guild tab before, and
     * Send said in public what was written to a friend (2026-12-23)
     */
    private fun writingToPerson(): Boolean = writing() && targetNow().type == "WHISPER"

    /** words in the bar, or the keyboard / the phrases open: whatever they are for, no tab opens by itself under them (a guild message half
     *  typed on All went to the person whose remembered tab came back when they wrote; 2026-12-23) */
    private fun writing(): Boolean = typed.isNotBlank() || board != Board.NONE

    /**
     * The composer's key from the open tab ([ChatTabs.sendTarget]): a tab that went falls back to All, All's target that went to Say.
     * [tell]: the add-on learns it (no game action) when it changed, or always when [always].
     */
    private fun syncTarget(tell: Boolean = true, always: Boolean = false) {
        val tab = tabNow()
        if (tab.id != tabId) { tabId = tab.id; if (!tab.filters) { menuOpen = false } }
        if (!tab.chipPressable) pickerOpen = false
        allTarget = ChatTabs.orSay(allTarget, can())
        // a hold-to-talk line stands in the composer's place ([talkKept]): the tab's own target after it ([talkBack]). Before (the 1690 review,
        // 2026-12-22) a tab opened under it moved the LINE, and its end put the old tab's chat back under the new tab
        if (talkKept != null) { talkResync = true; head.invalidate(); chip.requestLayout(); chip.invalidate(); showTyped(); return }
        val t = ChatTabs.sendTarget(tab, allTarget)
        val key = t.key(chans) ?: "SAY"
        val changed = key != type || (key == "WHISPER" && t.name != whisperName)
        type = key
        if (key == "WHISPER") whisperName = t.name
        if (tell && (changed || always)) tellType()
        head.invalidate()
        chip.requestLayout(); chip.invalidate()
        showTyped()
    }

    /** a tab opened (LB / RB, the D-pad, a finger, Home's pane): its lines, its target, its dot gone; kept per character ([ChatTabKeep]) */
    private fun openTab(id: String, save: Boolean = true) {
        val tab = ChatTabs.find(id, tabsNow(id))               // (a person picked on Home's list is there, however many wrote since it was drawn)
        if (save) { ChatTabKeep.pick(tab.id); wantedTab = null }
        val dot = tabUnread.remove(tab.id)
        if (tab.id == tabId) { head.invalidate(); if (dot) onTabs(); return }
        tabId = tab.id
        if (!tab.filters) menuOpen = false
        if (!tab.chipPressable) pickerOpen = false
        viewOpen = false
        syncTarget(tell = isShown, always = true)          // away (Home's pane picked it): the add-on learns it at the landing
        refill()
        if (selected?.let { s -> shown.none { it === s } } == true) select(null)
        list.setSelection(adapter.count - 1)
        onTabs()
    }

    /**
     * the character's kept tab ([ChatTabKeep]) that is not there yet (its group, its channel not learnt): opened once it is, unless the
     * player picks another first, or a target with the chip ([chooseType])
     */
    private var wantedTab: String? = null

    /** the kept tab changed (a character named, a pick on Home's pane): the room opens it, or waits for it ([wantedTab]) */
    private fun keptTabChanged() {
        val id = ChatTabKeep.tab
        if (id == tabId) return
        if (writing()) { wantedTab = null; return }
        if (ChatTabs.has(id, tabsNow())) openTab(id) else { wantedTab = id; if (tabId != ChatTabs.ALL_ID) openTab(ChatTabs.ALL_ID, save = false) }
    }

    /** the tab waited for is there now: it opens, unless the player writes meanwhile ([writing]) */
    private fun openWanted() {
        val w = wantedTab ?: return
        if (writing()) { wantedTab = null; return }
        if (ChatTabs.has(w, tabsNow())) openTab(w)
    }

    // ---- HOME'S CHAT PANE (issue 693, the owner: a button on the pane with the tab, a pop-up of the same tabs): it shows the room's tab

    /** one tab as Home's pop-up draws it */
    class TabFace(val id: String, val label: String, val colour: Int, val unread: Boolean)

    /** the tabs now, in their order, with their dots */
    fun tabFaces(): List<TabFace> = tabsNow().map { TabFace(it.id, tabLabel(it), tabColour(it), it.id in tabUnread) }

    /** the tab open now */
    fun tabFace(): TabFace = tabNow().let { TabFace(it.id, tabLabel(it), tabColour(it), false) }

    /** any tab but the open one has an unread dot */
    fun otherTabUnread(): Boolean = tabUnread.any { it != tabId }

    /** the chip's words and colour now (where the next message goes) */
    fun chipLabel(): String = targetLabel(targetNow())
    fun chipColour(): Int = targetColour(targetNow())

    /** a pick on Home's pop-up: the room's tab too (they stay in step) */
    fun pickTab(id: String) = openTab(id)

    /** a line of Home's pane shows on the tab open now (All: the checklist); issue 716: a [bounce] line also on All / a Whisper tab */
    fun tabShows(ch: String, chan: String, who: String, bounce: Boolean = false): Boolean =
        (bounce && bounceShows(tabNow())) || ChatTabs.shows(tabNow(), ch, chan, who) { c, n -> ChatFilter.shows(c, n) }

    /** issue 716: the game's "No player named ..." answer to the player's own whisper shows on All and the Whisper tabs, whatever the
     *  checklist says (System unticked included); every other system line follows the checklist */
    private fun bounceShows(tab: ChatTabs.Tab) = tab.kind == ChatTabs.Kind.ALL || tab.kind == ChatTabs.Kind.WHISPER

    /** the tabs, the tab open or a dot changed (Home's pane redraws) */
    var onTabs: () -> Unit = {}

    /** a channel's tab name: the game's long ones shortened (LocalDefense, LookingForGroup), a custom one as it is */
    private fun chanLabel(n: String): String = when (n.substringBefore(" - ")) {
        "LocalDefense" -> "Defense"
        "LookingForGroup" -> "LFG"
        "WorldDefense" -> "World"
        else -> n.substringBefore(" - ")
    }

    // ---- what is open
    private var board = Board.NONE
    private var menuOpen = false
    private var viewOpen = false

    // ---- the add-on's half
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val tips = ChatLinks.Tips<JSONObject>(300)
    private val tipWait = ChatLinks.TipWait()
    /** issue 747: the add-on asked for the links' tooltips (the host taps [ChatLinks.ASK]) */
    var tipAsker: () -> Unit = {}
    private val stream = ChatStream({ cells, gap -> tapper(cells, gap) }, streaming = { PlayGate.streamingNow() }, goingOut = { TapBridge.goingOut() })
    private var notice = ""
    private var noticeUntil = 0L

    /**
     * chat40 (the user, 2026-11-16: "the ! notice part should be a button to trigger the refresh"): Home's world-refresh notice and its
     * Battle.net notices, drawn over the top of the log (HomeView owns them and draws them, as on its chat pane). The "!" is touch here
     * and a controller stop ([ChatPad.Focus.Notice]: up from the top line, A presses it).
     */
    interface WorldNotice {
        /** the refresh notice (its "!") shows */
        fun live(): Boolean
        /** anything shows (the refresh notice or a Battle.net notice) */
        fun shows(): Boolean
        /** draws at the top of [r]; [bang] set to the "!" box (empty = none); [v] asked for the next frames. Returns the height used */
        fun draw(c: Canvas, r: RectF, focused: Boolean, bang: RectF, v: View): Float
        /** the "!" pressed: the game's Refresh now */
        fun go()
    }
    var world: WorldNotice? = null
    private val worldBang = RectF()
    private var onWorldBang = false
    /** the log's top inset under the notices (px), so no line hides under them */
    private var worldInset = 0

    /** Home's notices changed: the cursor leaves a "!" that went, and the log redraws */
    fun worldChanged() {
        if (pad.focus != null) { val was = pad.focus; pad.settle(scene()); if (pad.focus != was) refreshBack() }
        invalidate()
    }

    // ---- the parts
    private val head = Head(c)
    private val list = ListView(c)
    private val newest = GlyphButton(c, Glyph.DOWN, "")
    private val input = EditText(c)
    private val composer = LinearLayout(c)
    /** issue 693: the send-target chip left of the field */
    private val chip = Chip(c)
    private val boardBox = LinearLayout(c)
    private val quick = QuickTiles(c)
    // the companion's own keyboard (the user's pick 2026-09-30): what a controller types with; its VOICE page too (the user's pick
    // 2026-11-16: X starts voice in the message box; the words go after what is written, the channel's prefix before them)
    private val keyboard = ChatKeyboard(c, voice = true)
    /** the bar's Send while quick chat is up (the user, 2026-11-16: "add a send button to that menu to the right of the message bar") */
    private val barSend = BarSend(c)
    /** the 712 follow-up: the bar's Link button on the input screen (a finger, Select, or A on it beside quick chat's Send) */
    private val barLink = BarLink(c)
    private val logBox = FrameLayout(c)
    /** 0: the log screen; 1: the input screen (the board up, the log gone up behind the row); between: the move */
    private var inputK = 0f
    /** what is written: the field only SHOWS it (its end, when it needs more than the field's lines) */
    private var typed = ""
    /** the quick chat phrase the bar holds as it was picked (its preset), or -1: sent as it is by the add-on's own preset cell */
    private var quickFill = -1
    /** the phrase put in the bar last (-1: none) and the player's own words it went after: a second pick replaces that phrase only */
    private var quickPick = -1
    private var quickBase = ""
    /** where the caret stands in the field's text (after the header and what is written) */
    private var caretAt = 0
    /** feat/text-input: the index in what is written of the field's first shown letter (a long message shows its end after "…") */
    private var shownFrom = 0
    private var fieldKey = ""

    private var touchX = 0f
    private var touchY = 0f

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(p: Int): Any = shown[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, convert: View?, parent: ViewGroup?): View {
            val tv = (convert as? TextView) ?: TextView(context).apply {
                textSize = 15f
                setLineSpacing(4f, 1f)
                setPadding(24, 11, LINE_GLYPH_W, 11)      // room at the right for the cursor's A glyph
                layoutParams = AbsListView.LayoutParams(MATCH, WRAP)
                // where a finger went down, so a tap on a selected line can open the link under it
                setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) { touchX = e.x; touchY = e.y }; false }
            }
            UiKit.asBody(tv)
            val l = shown[p]
            tv.text = l.drawn ?: draw(l).also { l.drawn = it }
            // the controller's cursor on this line: the kit's highlight UNDER the text; a selected line has the soft glow
            // (qlog_quest_glow, as the map's row link) and its chosen link the gold box (drawn over the list)
            val glowed = !morphOn && (pad.focus as? Focus.Line)?.i == p
            tv.background = when {
                glowed -> lineGlow(l === selected)
                l === selected -> selectedGlow()
                else -> null
            }
            return tv
        }
    }

    init {
        orientation = VERTICAL
        ThemeLive.bg(this, Tok.INK)
        isFocusable = true
        isFocusableInTouchMode = true

        // ---- the type row at the top (the user: "the L and R chat tabs to be at the top"), Start's glyph and the funnel
        head.onFunnel = { setMenu(!menuOpen) }
        addView(head, lp(MATCH, HEAD_H))

        // ---- the log
        list.adapter = adapter
        list.divider = null
        list.selector = ColorDrawable(Color.TRANSPARENT)
        list.isStackFromBottom = true
        // NORMAL: a new line scrolls into view only when the newest one was already showing, so reading back is not interrupted
        list.transcriptMode = AbsListView.TRANSCRIPT_MODE_NORMAL
        list.setOnItemClickListener { _, v, p, _ -> lineTapped(p, v as? TextView) }
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView?, state: Int) {}
            override fun onScroll(v: AbsListView?, first: Int, visible: Int, total: Int) {
                newest.visibility = if (total > 0 && first + visible < total) View.VISIBLE else View.GONE
                if (pad.focus is Focus.Line || pad.focus is Focus.Link || viewOpen) invalidate()   // the marks ride with their line
            }
        })
        newest.visibility = View.GONE
        newest.setOnClickListener { list.setSelection(adapter.count - 1) }
        logBox.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        logBox.addView(newest, FrameLayout.LayoutParams(TOUCH, TOUCH, Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = 18; bottomMargin = 14
        })
        // the log's ground (beautify 8.4; the user, 2026-11-17: "I do really like having the background image there"): the list pane's
        // art at 0.6 of the theme's pane light, readability first (OLED: dark, its blacks crushed to #000); drawn as it draws, so a
        // theme change follows with no copy
        logBox.background = UiKit.background { cv, r -> UiKit.pane(cv, r, light = 0.6f) }
        addView(logBox, lp(MATCH, 0, 1f))

        // ---- the message bar: just the field (the types went to the top; no Send by the bar: the user, "its redundant")
        composer.orientation = HORIZONTAL
        composer.gravity = Gravity.CENTER_VERTICAL
        ThemeLive.bg(composer, Tok.PANEL)
        composer.setPadding(0, 0, 16, HOME_CLEAR)
        ThemeLive.hint(input, Tok.DIM)
        ThemeLive.fg(input, Tok.TEXT)
        input.textSize = 16f
        input.isSingleLine = false
        input.maxLines = 2
        // NEVER Android's keyboard (it popped up over this screen): a finger on the field opens the companion's own
        input.isFocusable = false
        input.isFocusableInTouchMode = false
        input.isCursorVisible = false
        // a finger on the field is A on it (rooms the same on every route): the input the Settings name; with quick chat up, the keyboard
        input.setOnClickListener { if (board != Board.KEYS) { pad.focus = Focus.Field; press("PAD1") } }
        // feat/text-input (the user 2026-12-07: "when searching or typing in general I cant touch to move/place the cursor in the text"):
        // with the keyboard up, a finger on the field places the caret there (and follows a drag)
        input.setOnTouchListener { _, e ->
            if (board != Board.KEYS) return@setOnTouchListener false
            val off = input.getOffsetForPosition(e.x, e.y)
            if (off >= 0) {
                val h = headerNow().length
                val at = if (off <= h) 0 else if (shownFrom > 0) shownFrom + (off - h - 1).coerceAtLeast(0) else off - h
                keyboard.placeCaret(at.coerceIn(0, typed.length))
                pad.focus = Focus.Field
                restartBlink(); showTyped(); invalidate()
            }
            true
        }
        // the field only SHOWS (showTyped): what is written is cleaned by the stream, and the header (a whisper's name, "…") is not
        // chat text, so no filter stands between them and the field
        input.background = UiKit.background { cv, r -> UiKit.inputBox(cv, r) }
        insetField(BAR_H - 10)
        // what fits is measured on the field as it is: a field that changed width (the bar's Send comes and goes with quick chat) is
        // measured again, so the end of a long message stays in view
        input.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) main.post { showTyped() } }
        input.gravity = Gravity.CENTER_VERTICAL
        // issue 693: THE CHIP left of the field: where the message goes, in its colour; on All a finger (or A on it) opens its picker
        composer.addView(chip, lp(WRAP, MATCH).apply { leftMargin = 12; topMargin = 5; bottomMargin = 5 })
        composer.addView(input, lp(0, MATCH, 1f).apply { leftMargin = 8; topMargin = 5; bottomMargin = 5 })
        barSend.visibility = View.GONE
        barSend.setOnClickListener { pad.focus = Focus.Send; doSend(); afterAct() }
        composer.addView(barSend, lp(SEND_W, MATCH).apply { leftMargin = 2 })
        // the 712 follow-up: Link at the bar's right end while a board is up (the log screen's bar stays as it was)
        barLink.visibility = View.GONE
        barLink.setOnClickListener { if (board == Board.QUICK) pad.focus = Focus.LinkBtn; setLinkPick(!linkOpen); afterAct() }
        composer.addView(barLink, lp(LINK_W, MATCH).apply { leftMargin = 2 })
        addView(composer, lp(MATCH, BAR_H + HOME_CLEAR))

        // ---- THE BOARD under the bar: quick chat and the keyboard, two pages of one board (X turns the page)
        boardBox.orientation = VERTICAL
        ThemeLive.bg(boardBox, Tok.INK)
        boardBox.visibility = View.GONE
        boardBox.setPadding(0, 0, 0, HOME_CLEAR)
        // a finger on a tile is A on it: the phrase into the bar and the cursor onto the bar's Send, as the controller's A does
        quick.onTile = { t -> pad.focus = Focus.Quick(t); press("PAD1") }
        boardBox.addView(quick, lp(MATCH, MATCH))
        keyboard.text = { typed }
        keyboard.accents = true            // issue 606: a held letter offers its accents (ChatStream carries them as UTF-8)
        keyboard.words = { voiceNames() }  // feat/text-input: the names in this chat, offered on the strip and never corrected
        keyboard.onText = { t -> setTyped(t); restartBlink(); invalidate() }
        keyboard.onSend = { doSend() }
        keyboard.onClose = { setBoard(Board.NONE); pad.focus = Focus.Field; afterAct() }      // B: the input goes, the log again
        keyboard.onSwap = { setBoard(Board.QUICK); pad.focus = pad.quickFocus(scene()); afterAct() }
        keyboard.voiceAppend = true
        keyboard.voiceMax = MAX_MESSAGE
        keyboard.voicePrefix = { prefixFor(type) to keyColour(type) }
        keyboard.copyLeftMs = { stream.copyLeftMs() }
        keyboard.onVoice = { refreshBack() }
        boardBox.addView(keyboard, lp(MATCH, MATCH))
        addView(boardBox, lp(MATCH, 0))

        // the main thread's own queue, not the view's: a view's post waits for a window, and an answer must never wait for one
        stream.onEvent = { e -> main.post { onStream(e) } }
        // the checklist's ticks, per character (the app's prefs; Home's chat pane reads the same)
        val prefs = c.applicationContext.getSharedPreferences("chat_filter", Context.MODE_PRIVATE)
        ChatFilter.init(object : ChatFilter.Store {
            override fun read(): String? = prefs.getString("all", null)
            override fun write(s: String) { prefs.edit().putString("all", s).apply() }
        })
        // (the static listeners hold this view weakly: [weakly])
        context.atHostEnd(ChatFilter.onChange(weakly(this) { v -> if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) v.filterChanged() else v.main.post { v.filterChanged() } }))
        // hold to talk's last used chat, per character (the user's pick, 2026-11-16: "Remember per character"); never the words
        val talkPrefs = c.applicationContext.getSharedPreferences("chat_talk", Context.MODE_PRIVATE)
        TalkKeep.init(object : TalkKeep.Store {
            override fun read(): String? = talkPrefs.getString("all", null)
            override fun write(s: String) { talkPrefs.edit().putString("all", s).apply() }
        })
        context.atHostEnd(TalkKeep.onChange(weakly(this) { v -> v.main.post { v.onTalkChannel() } }))
        // issue 693: the tab picked, per character (the room and Home's pane share it)
        val tabPrefs = c.applicationContext.getSharedPreferences("chat_tabs", Context.MODE_PRIVATE)
        ChatTabKeep.init(object : ChatTabKeep.Store {
            override fun read(): String? = tabPrefs.getString("all", null)
            override fun write(s: String) { tabPrefs.edit().putString("all", s).apply() }
        })
        context.atHostEnd(ChatTabKeep.onChange(weakly(this) { v -> if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) v.keptTabChanged() else v.main.post { v.keptTabChanged() } }))
        applySendState()
        keptTabChanged()                                   // a room made again opens on the kept tab (or waits for it)
    }

    /**
     * THE TEXT CLEAR OF THE BOX'S EDGE (the user, 2026-11-16: "visually right now the text in the message box clips a bit with the border
     * art at the beginning of it"): the box's end pieces are drawn square at the field's height (UiKit.inputBox), so their metal edge
     * grows with the field (the input screen's is twice the log screen's). The words start where the game starts them in its own 32 px
     * edit box (SetTextInsets(15 + header, ...)): 15 / 32 of the height in, never less than before. Returns whether the inset changed
     * (what fits in the field is then measured again).
     */
    private fun insetField(h: Int): Boolean {
        val left = maxOf(26, Math.round(h * 15f / 32f))
        if (input.paddingLeft == left && input.paddingRight == 34 + BAR_GLYPH_W) return false
        input.setPadding(left, 0, 34 + BAR_GLYPH_W, 0)
        return true
    }

    /** the game's type (UI art, fonts step) on the views this room keeps */
    private fun fonts() { UiKit.asBody(input) }

    /** the field's words stop before its glyphs: A's, and X's microphone while voice is offered */
    private fun padField() {
        val g = 48f
        input.setPadding(26, 0, if (VoiceUi.micShown(context)) (34 + VoiceUi.glyphsWidth(g, true)).toInt() else 34 + BAR_GLYPH_W, 0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        fonts()
        padField()
        removeCallbacks(watch)
        if (!watchPaused) post(watch)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(watch)
        stream.setTop(false)
        super.onDetachedFromWindow()
    }

    // ---------------------------------------------------------------- the log

    fun update(chat: JSONObject) {
        chat.optJSONObject("can")?.let { can ->
            val party = can.optBoolean("party", false)
            val guild = can.optBoolean("guild", false)
            val raid = can.optBoolean("raid", false)
            val cs = can.optJSONArray("chans")?.let { a ->
                (0 until a.length()).mapNotNull { k -> a.optJSONObject(k)?.let { c -> c.optInt("i", 0).takeIf { it > 0 }?.let { it to c.optString("n") } } }
            } ?: emptyList()
            if (party != canParty || guild != canGuild || raid != canRaid || cs != chans) {
                canParty = party; canGuild = guild; canRaid = raid; chans = cs
                // a tab or a target that has just gone away cannot stay chosen: the tab falls back to All, All's target to Say
                val wasTab = tabId
                syncTarget(tell = isShown)
                if (tabId != wasTab) { refill(); onTabs() }
                openWanted()
                onTalkChannel()                                  // hold to talk's chat may be there now, or gone (Say)
            }
            groupChanged(ChatGroupDefault.of(party, raid))
            TalkKeep.group(ChatGroupDefault.of(party, raid))    // hold to talk's kept chat follows too ("Voice follows too")
        }
        val s = chat.optLong("s", 0L)
        if (s != 0L && s != addonS) { if (addonS != 0L) stream.addonGone(); addonS = s }      // a /reload nobody announced
        val lines = chat.optJSONArray("lines") ?: return
        val fresh = ArrayList<Line>()
        if (s == 0L) {
            // An addon from before line numbers. Its document IS the log, so it replaces it.
            val n = chat.optInt("n", -1)
            if (n == legacyN) return
            legacyN = n
            book.clear()
            select(null)
            for (k in 0 until lines.length()) lines.optJSONObject(k)?.let { book.add(0L, Line(it)) }
            lastS = 0L; lastI = 0
        } else {
            for (k in 0 until lines.length()) {
                val o = lines.optJSONObject(k) ?: continue
                val i = o.optInt("i", 0)
                if (s == lastS && i <= lastI) continue      // the ring again: already have it
                lastS = s; lastI = i
                val l = Line(o)
                if (book.add(s, l)) fresh.add(l)           // a session over (before a logout) adds nothing
            }
            if (fresh.isEmpty()) return
        }

        while (history.size > KEEP) {
            val gone = book.removeAt(0)
            if (gone === selected) select(null)
        }

        // A dot on the funnel means "something for you arrived where you were not looking". Only whispers and group chat earn one.
        val looking = isShown
        // issue 693: a whisper either way makes its person a partner (their tab, newest first)
        for (l in fresh) if (l.ch == "whisper" && l.who.isNotEmpty()) partners.touch(l.person)
        val tabs = tabsNow()
        // issue 754: a Battle.net friend on another character has another tab name: their dot goes along
        for (id in tabUnread.filter { ChatNames.bnKey(it) != null }) {
            val t = ChatTabs.find(id, tabs)
            if (t.id != id) { tabUnread.remove(id); if (t.kind == ChatTabs.Kind.WHISPER) tabUnread.add(t.id) }
        }
        val open = tabNow()
        for (l in fresh) {
            if (l.me || l.out) continue
            if (l.ch == "whisper" && l.who.isNotEmpty() && l.who != replyTo) {
                replyTo = l.who
                head.invalidate()
            }
            val key = ChatFilter.keyOf(l.ch, l.chan)
            if (key in ALERT && !(looking && ChatFilter.shows(l.ch, l.chan))) unread.add(key)
            // the tab dots: the line's own tabs (else All), not the one being looked at
            if (key in ALERT) tabUnread.addAll(ChatTabs.unreadFor(tabs, if (looking) open else null, l.ch, l.chan, l.person))
        }
        if (fresh.any { it.ch == "whisper" }) {
            syncTarget(tell = false)                                          // a new partner's tab
            openWanted()
        }
        onTabs()
        head.invalidate()
        refill()
        showTyped()                             // the header may name what changed (Reply's person, a channel's name)
    }

    /**
     * THE CHAT FOLLOWS THE GROUP ([ChatGroupDefault]; the user, 2026-12-08: "When joining a party the default chat should swap to party,
     * instead of say"): only a change of group moves the type (Party / Raid on joining, Say on leaving); a pick by hand stays until the
     * next change. The app's own type only: the add-on learns it as it learns any type (at once while the room shows, else at its next
     * landing or send). A hold-to-talk send on its way keeps the composer's type aside ([talkKept]): that one moves instead.
     */
    private fun groupChanged(now: ChatGroupDefault.Group) {
        val before = group
        if (before == now) return
        group = now
        // issue 693: All's own target moves, never the open tab (a Guild tab stays Guild)
        val t = ChatTabs.groupMove(before, now, allTarget) ?: return
        if (!ChatTabs.available(t, can())) return
        allTarget = t
        if (talkKept != null) { talkResync = true; return }      // a hold-to-talk send on its way: the composer follows when it is done
        syncTarget(tell = isShown)
    }

    /**
     * Issue 622: the character now (the host's CharKey, from each padmap; null = named with no key yet). A switch clears the old
     * character's lines ([ChatSinceLogin.character]); the new login's first lines stay.
     */
    fun character(key: String?) { if (book.character(key)) cleared() }

    /** the game's logout ("bye") or a client restart: the chat clears ([ChatSinceLogin.loggedOut]); the app's own reload never calls it */
    fun loggedOut() { book.loggedOut(); addonGone(); cleared() }

    /** the add-on goes (the app's own reload too): what it said it holds counts no more ([ChatStream.addonGone]) */
    fun addonGone() = stream.addonGone()

    /** a clear: the selection, the unread dots, Reply's person and the whisper target go with the lines (not the person being written to) */
    private fun cleared() {
        val writing = writingToPerson()
        select(null)
        unread.clear()
        replyTo = ""
        whisperName = ""
        group = null                            // the next login's group is learnt afresh (already grouped: Party)
        TalkKeep.forgetGroup()                  // hold to talk's too
        // the partners are this login's: only what is left of the log names them again (a whisper tab that went falls back to All)
        tabUnread.clear()
        partners.clear()
        for (l in history) if (l.ch == "whisper" && l.who.isNotEmpty()) partners.touch(l.person)
        if (!writing && !ChatTabs.has(tabId, tabsNow(ChatTabs.ALL_ID))) tabId = ChatTabs.ALL_ID
        val t = type
        syncTarget(tell = false)
        if (type != t) stream.setType(type)
        showTyped()
    }

    /** issue 693: the open tab's lines; the checklist only on All (the owner's pick: a specific tab shows all of its own) */
    private fun lineShows(l: Line, tab: ChatTabs.Tab = tabNow()): Boolean =
        (l.bounce && bounceShows(tab)) || ChatTabs.shows(tab, l.ch, l.chan, l.person) { ch, chan -> ChatFilter.shows(ch, chan) }

    private fun refill() {
        shown.clear()
        val tab = tabNow()
        for (l in history) if (lineShows(l, tab)) shown.add(l)
        adapter.notifyDataSetChanged()
    }

    /** the checklist changed (a tick here, another character's ticks): the list shows only the ticked types */
    private fun filterChanged() {
        unread.removeAll { ChatFilter.ticked(it) }
        if (selected?.let { !lineShows(it) } == true) select(null)
        head.invalidate()
        refill()
        list.setSelection(adapter.count - 1)
        if (pad.focus != null) pad.settle(scene())
        invalidate()
    }

    /** the checklist's columns: the game's Chat Settings groups, then the joined channels by name (in their log colours) */
    private fun menuColumns(): List<Pair<String, List<Box>>> {
        val groups = ChatFilter.GROUPS.map { g -> g.label to g.types.map { t -> Box(t.key, t.label, colour(t.chs.first())) } }
        val seen = HashSet<String>()
        val channels = chans.mapNotNull { (i, n) ->
            val key = ChatFilter.chanKey(n)
            if (!seen.add(key)) null else Box(key, chanLabel(n), NUMBERED[i] ?: Color.rgb(255, 192, 192))
        }
        return groups + (ChatFilter.CHANNELS to channels)
    }

    private fun menuBoxes(): List<Box> = menuColumns().flatMap { it.second }

    /** box [m] of the checklist ticked or unticked (0 = All: every box ticked, or when all were, every box unticked); the list follows
     *  ([filterChanged], ChatFilter's listener) */
    private fun toggleBox(m: Int) {
        val boxes = menuBoxes()
        if (m == 0) ChatFilter.toggleAll(boxes.map { it.key })
        else boxes.getOrNull(m - 1)?.let { ChatFilter.toggle(it.key) }
    }

    private fun select(l: Line?) {
        selected = if (l == null || l === selected) null else l
        viewOpen = false
        adapter.notifyDataSetChanged()
        refreshBack()
    }

    private fun selIndex(): Int? = selected?.let { s -> shown.indexOfFirst { it === s } }?.takeIf { it >= 0 }

    /** a finger on a line: selects it; on the selected line, a finger on a link opens it (a second tap elsewhere lets it go) */
    private fun lineTapped(p: Int, tv: TextView?) {
        val l = shown.getOrNull(p) ?: return
        if (l === selected && tv != null) {
            val off = tv.getOffsetForPosition(touchX, touchY)
            val k = picksOf(l).indexOfFirst { off in it.range }
            if (k >= 0) {
                pad.focus = Focus.Link(p, k)
                if (viewOpen && (pad.focus as? Focus.Link)?.k == k) viewOpen = false else openView()
                afterAct()
                return
            }
        }
        select(l)
        if (pad.focus != null) pad.focus = Focus.Line(p)      // the cursor follows the finger (onto the first link: settle)
        afterAct()
    }

    /**
     * WoW's own chat colours. Numbered channels are deliberately NOT all the same: Blizzard defaults every channel to the same
     * pink, which makes Trade, General and LFG indistinguishable in a merged window. Each channel index gets its own hue instead,
     * and the channel tag is shown so the mapping is legible.
     */
    private fun colourFor(l: Line): Int =
        if (l.ch == "channel") NUMBERED[l.idx] ?: Color.parseColor("#C5B9A0")
        else CHANNEL_COLOUR[l.ch] ?: Theme.textDim

    /** the sender's name in their CLASS colour -- the biggest readability win here */
    private fun nameColour(l: Line, fallback: Int): Int =
        if (l.cls.isNotEmpty()) Theme.classColourOf(l.cls) else fallback

    /** short tag for a numbered channel: "2. Trade - English" -> "Trade" */
    private fun tagFor(l: Line): String {
        val body = l.chan.substringAfter(". ", l.chan).substringBefore(" - ")
        return if (body.isBlank()) "ch${l.idx}" else body
    }

    private fun draw(l: Line): CharSequence {
        val sb = SpannableStringBuilder()
        val body = colourFor(l)
        fun put(s: String, colour: Int) {
            val a = sb.length
            sb.append(s)
            sb.setSpan(ForegroundColorSpan(colour), a, sb.length, 0)
        }
        fun name() { l.nameAt = sb.length; put(l.who, nameColour(l, body)); l.nameEnd = sb.length }
        // [Trade] tag, so a merged window stays legible; the group channels carry the game's own tags ("[Party] Name:")
        if (l.ch == "channel") put("[${tagFor(l)}] ", body)
        GROUP_TAG[l.ch]?.let { put("[$it] ", body) }
        val named = l.who.isNotEmpty() && l.style != "plain"
        when {
            !named -> {}
            l.out -> { put("To ", body); name(); put(": ", body) }
            l.ch == "whisper" -> { name(); put(" whispers: ", body) }
            l.style == "emote" -> { name(); put(" ", body) }
            else -> { name(); put(": ", body) }
        }
        l.textAt = sb.length
        put(l.text, body)
        // THE LINKS IN THEIR OWN COLOURS (the user: "the links in chat should have the different colors like they normally do"):
        // items by quality, spells, quests, achievements, players, as the game colours them (Chat.lua chat16)
        var from = 0
        for ((n, c) in l.lc) {
            val at = l.text.indexOf("[$n]", from)
            if (at < 0) continue
            sb.setSpan(ForegroundColorSpan(c), l.textAt + at, l.textAt + at + n.length + 2, 0)
            from = at + n.length + 2
        }
        return sb
    }

    /** what the cursor can pick on [l]: its sender (when a whisper can answer it), then its text's links that stand in the text */
    private fun picksOf(l: Line): List<Pick> {
        l.picks?.let { return it }
        if (l.drawn == null) l.drawn = draw(l)
        val out = ArrayList<Pick>()
        if (l.answerable && l.nameAt >= 0) out.add(Pick(ChatLinks.Link("player", null, l.who, l.who), l.nameAt until l.nameEnd, true))
        for ((i, s) in ChatLinks.spans(l.text, l.links).withIndex()) {
            if (s != null) out.add(Pick(l.links[i], (s.first + l.textAt)..(s.last + l.textAt), false))
        }
        l.picks = out
        return out
    }

    // ---------------------------------------------------------------- the type, the board, the menu, a link's view

    private fun colour(ch: String) = CHANNEL_COLOUR[ch] ?: Theme.text

    /** LB / RB: the next type the player can use, that way; at the end of the row it stays (the user: no cycling) */
    private fun stepType(step: Int) {
        val ts = tabsNow()
        val i = ts.indexOfFirst { it.id == tabId }.let { if (it < 0) 0 else it } + step
        if (i !in ts.indices) return
        openTab(ts[i].id)
    }

    /**
     * ALL'S TARGET picked (the chip's picker; [key] a composer key "SAY", "CHANNEL:2", or a target's id "WHISPER:Name"): only All's
     * target changes, the tab stays (the owner's pick), remembered for the session
     */
    private fun chooseType(key: String) {
        val t = ChatTabs.Target.fromKey(key, whisperName, chans) ?: return
        if (!ChatTabs.available(t, can())) return
        allTarget = t
        wantedTab = null                                    // they chose where to write: no remembered tab opens over it
        syncTarget(tell = true, always = true)
    }

    /** the picker's row [i] chosen */
    private fun chooseTarget(i: Int) {
        val t = picksNow().getOrNull(i) ?: return
        chooseType(t.id)
    }

    private fun setPicker(open: Boolean) {
        val on = open && tabNow().chipPressable
        if (on == pickerOpen) return
        if (on) picks = targetsNow()
        pickerOpen = on
        if (on) { menuOpen = false; viewOpen = false }
        invalidate()
        refreshBack()
    }

    /** the type to the add-on at once (no game action); a whisper spells its person first */
    private fun applyType() {
        tellType()
        head.invalidate()
        showTyped()                             // the field's header follows the type
    }

    /** the type to the add-on: a whisper spells its person, a channel its number (chq 11), the rest are one tap */
    private fun tellType() {
        when {
            type == "WHISPER" -> { stream.setTarget(ChatNames.forCommand(whisperName)); stream.setType("WHISPER") }
            type.startsWith("CHANNEL:") -> { stream.setTarget(type.substringAfter(":")); stream.setType("CHANNEL") }
            else -> stream.setType(type)
        }
    }

    /**
     * Make the module ready to whisper [name]: a player's view (the selected line's sender, a linked player) and THE DOOR FOR
     * OTHER ROOMS (asked by the Social session, 2026-09-28): another room has the hub open this module first and then calls this.
     * It only picks where the NEXT message goes: nothing is sent. Returns false, and changes nothing, for a name [ChatNames]
     * refuses. [keyboard]: the keyboard opens (the player asked to write).
     */
    fun whisperTo(name: String, keyboard: Boolean = true): Boolean {
        val who = name.trim()
        if (!ChatNames.canWhisper(who)) return false
        // issue 693: their whisper tab (first among the partners) opens
        partners.touch(who)
        openTab("WHISPER:$who")
        viewOpen = false
        if (keyboard && sendEnabled) { setBoard(Board.KEYS); pad.focus = Focus.Field }      // writing to a person: the keyboard
        afterAct()
        return true
    }

    /**
     * Issue 712: Link in Chat (the Quests room's More, the Bags room's Y): "[name]" into the composer at the caret, on the tab already
     * open (the player picks General / Guild with the chip as usual). The add-on swaps it for the game's link at Send. [name] is the
     * game's own (never translated). False (and a word why) when it cannot be typed or there is no room.
     */
    fun insertLink(name: String): Boolean {
        keyboard.caret.sync(typed)
        // the same rules for the Chat room's own Link picker (ChatLinkPick.put: typable, within the add-on's length limit)
        val (t, at) = when (val r = ChatLinkPick.put(typed, keyboard.caret.at, name)) {
            is ChatLinkPick.Put.No -> { say(r.why); return false }
            is ChatLinkPick.Put.Ok -> r.text to r.caret
        }
        linkOpen = false
        viewOpen = false
        quickFill = -1
        if (sendEnabled) { setBoard(Board.KEYS); pad.focus = Focus.Field }
        keyboard.caret.set(t, at)
        setTyped(t)
        afterAct()
        return true
    }

    /** the documents' rows now: the quest log's titles, the bags' items (null = that document has not come yet) */
    private fun linkRowsNow(tab: ChatLinkPick.Tab): List<String>? =
        if (tab == ChatLinkPick.Tab.QUESTS) ChatLinkPick.questRows(linkQuests()) else ChatLinkPick.itemRows(linkItems())

    /**
     * THE ROWS THE OPEN PICKER SHOWS, taken when it opens and kept while it is open: a press (A, a finger) picks by row from these, the
     * same list that was drawn, so a bags / quests document arriving under the open picker (nothing redraws the room for it) can never
     * shift the rows and link a name the player did not see. Only a tab with no rows yet is read again, as it draws (no row to mismatch).
     */
    private val linkSnap = HashMap<ChatLinkPick.Tab, List<String>?>()

    private fun linkRows(tab: ChatLinkPick.Tab): List<String>? = linkSnap[tab]

    private fun linkSnapAll() { for (t in ChatLinkPick.Tab.values()) linkSnap[t] = linkRowsNow(t) }

    /** the rows the open picker shows at once (its box's height: set as it draws) */
    private var linkVisible = 6

    /**
     * The 712 follow-up: THE LINK PICKER opens (or closes) over the board, on the input screen only (the bar's Link button shows there).
     * Nothing goes to the game: a pick only types "[Name]" at the caret ([insertLink]).
     */
    private fun setLinkPick(open: Boolean) {
        val on = open && board != Board.NONE && !keyboard.voiceShown
        if (on == linkOpen) return
        linkOpen = on
        if (on) {
            menuOpen = false; viewOpen = false; pickerOpen = false
            linkSnapAll()
            linkCursor.open(linkRows(ChatLinkPick.Tab.QUESTS)?.size ?: 0, linkRows(ChatLinkPick.Tab.ITEMS)?.size ?: 0)
        }
        barLink.invalidate()
        invalidate()
        refreshBack()
    }

    /** a press while the Link picker is open: it has every button (B / Y / Select close it, nothing typed) */
    private fun linkPress(k: String) {
        val q = linkRows(ChatLinkPick.Tab.QUESTS); val items = linkRows(ChatLinkPick.Tab.ITEMS)
        when (val a = linkCursor.press(k, q?.size ?: 0, items?.size ?: 0, linkVisible)) {
            ChatLinkPick.Act.Glow -> {}
            ChatLinkPick.Act.Close -> setLinkPick(false)
            is ChatLinkPick.Act.Pick -> linkPicked(a.tab, a.row)
        }
        afterAct()
    }

    /** row [row] of [tab] picked (A, a finger): its "[Name]" at the caret; the picker closes (a refusal says why and keeps it open) */
    private fun linkPicked(tab: ChatLinkPick.Tab, row: Int) {
        val name = linkRows(tab)?.getOrNull(row) ?: return
        val was = board
        if (!insertLink(name)) return
        setLinkPick(false)
        // beside quick chat the cursor stood on Link: insertLink took the field (the keyboard when the game can take it)
        if (was != board || pad.focus == Focus.LinkBtn) pad.focus = Focus.Field
    }

    /** MOVABLE HOME P2: Home's edit mode's chat menu, "Filters": the room opens on its checklist (on the All tab, its only home); what is
     *  being written to a person still goes to them (All's chip says so) */
    fun openFilters() {
        if (!tabNow().filters) { if (writingToPerson()) allTarget = targetNow(); openTab(ChatTabs.ALL_ID) }
        setMenu(true)
    }

    private fun setMenu(open: Boolean) {
        if (open && !tabNow().filters) return            // the checklist is All's only (the owner)
        if (open == menuOpen) return
        menuOpen = open
        if (open) { viewOpen = false; pickerOpen = false }
        head.invalidate()
        invalidate()
        refreshBack()
    }

    private fun openView() { viewOpen = true; tipWait.reset(); invalidate() }

    /** the open view's one action: a player's Whisper */
    private fun viewAction(k: Int) {
        val l = selected ?: return
        val p = picksOf(l).getOrNull(k) ?: return
        if (p.link.k != "player") return
        whisperTo(if (p.sender) l.person else (p.link.p ?: p.link.n))
    }

    private fun hint() = when {
        !sendEnabled -> "Waiting for the game"
        board == Board.QUICK -> "Pick a message"
        else -> "Message"
    }

    private fun applySendState() {
        // the field stays usable while the game is quiet: what is written is kept, and only the send waits
        showTyped()
        keyboard.sendEnabled = sendEnabled
        barSend.invalidate()
    }

    /**
     * The board under the bar: NONE, QUICK (quick chat) or KEYS (the keyboard). It slides up out of the bar and down into it
     * (UI Art's HARMONY_SPEC section 3, the user's "As in the clips": Motion.KEYBOARD_UP / DOWN); turning its page does not move it.
     */
    private fun setBoard(to: Board, animate: Boolean = true) {
        if (to == board) return
        val was = board
        board = to
        if (to == Board.KEYS) { keyboard.sendEnabled = sendEnabled; keyboard.open() }
        if (to != Board.NONE) { quick.visibility = if (to == Board.QUICK) View.VISIBLE else View.GONE
                                keyboard.visibility = if (to == Board.KEYS) View.VISIBLE else View.GONE }
        // the bar's Send: quick chat's (the keyboard has its own Send key)
        barSend.visibility = if (to == Board.QUICK) View.VISIBLE else View.GONE
        // the 712 follow-up: Link on the input screen (either board); the picker goes with the board
        barLink.visibility = if (to != Board.NONE) View.VISIBLE else View.GONE
        if (to == Board.NONE) linkOpen = false
        if ((was == Board.NONE) != (to == Board.NONE)) {
            val up = to != Board.NONE
            if (up) { menuOpen = false; viewOpen = false }
            // THE TOP SCREEN WHILE TYPING (the user, b121: "when opening the keyboard, the readable chat should all be on the top
            // screen"): the add-on's top chat rises in as the log here rises away behind the type row (Chat.lua chat15)
            stream.setTop(up && isShown)
            moveInput(if (up) 1f else 0f, animate)
        }
        showTyped()
        applySendState()
        refreshBack()
        restartBlink()
        invalidate()
    }

    /** A on the bar, a finger on the field: the input the Settings name (the keyboard unless the player chose quick chat) */
    private fun openInput() {
        val to = defaultBoard()
        setBoard(to)
        pad.focus = if (to == Board.QUICK) pad.quickFocus(scene()) else Focus.Field
    }

    /** the Settings choice (Home's row "Message input", Settings.chatDefaultInput): "quick" = quick chat, anything else the keyboard */
    private fun defaultBoard(): Board = try {
        if (context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("chatDefaultInput", "keys") == "quick")
            Board.QUICK else Board.KEYS
    } catch (_: Throwable) { Board.KEYS }

    private var inputAnim: android.animation.ValueAnimator? = null

    /** the move between the log screen (0) and the input screen (1) */
    private fun moveInput(to: Float, animate: Boolean) {
        inputAnim?.cancel()
        inputAnim = null
        if (to > 0f) boardBox.visibility = View.VISIBLE
        if (!animate || !isShown) { inputK = to; applyInput(); if (to == 0f) boardBox.visibility = View.GONE; return }
        var cancelled = false
        inputAnim = android.animation.ValueAnimator.ofFloat(inputK, to).apply {
            duration = INPUT_MS
            interpolator = Motion.curve()
            addUpdateListener { inputK = it.animatedValue as Float; applyInput() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (cancelled) return
                    if (to == 0f) boardBox.visibility = View.GONE
                    applyInput()
                }
            })
            start()
        }
    }

    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k

    /**
     * The parts' heights for [inputK]: the type row and the bar grow (UI Art: "the space should be filled by the message bar and the
     * tabs"), the board comes up to fill the rest, and the log in between gives way: its lines rise behind the row and are gone.
     */
    private fun applyInput() {
        val total = height
        if (total <= 0) return
        val k = inputK
        val headH = lerp(HEAD_H.toFloat(), HEAD_H_IN.toFloat(), k).toInt()
        val barH = lerp((BAR_H + HOME_CLEAR).toFloat(), BAR_H_IN.toFloat(), k).toInt()
        val boardFull = maxOf(0, total - HEAD_H_IN - BAR_H_IN)
        val boardH = (boardFull * k).toInt()
        val logH = maxOf(0, total - headH - barH - boardH)
        quick.fillHeight = boardFull - HOME_CLEAR
        keyboard.fillHeight = boardFull - HOME_CLEAR
        val barPad = ((1f - k) * HOME_CLEAR).toInt()
        composer.setPadding(0, 0, 16, barPad)
        // the field's height: the bar's, less its padding and margins; a new inset is less (or more) room, so what fits is measured again
        if (insetField(barH - barPad - 10)) showTyped()
        fun set(v: View, h: Int) { val p = v.layoutParams as LayoutParams; if (p.height != h || p.weight != 0f) { p.height = h; p.weight = 0f; v.layoutParams = p } }
        set(head, headH); set(logBox, logH); set(composer, barH); set(boardBox, boardH)
        head.k = k
        head.invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        post { applyInput() }
    }

    /**
     * THE MESSAGE BAR SLIDES IN with the room's glide from Home's chat pane (Thor batch7, the user: "the bottom row of text kind of
     * glitches up when the message box appears ... the message box sliding up and into place rather than appearing"): the pane has
     * no bar, its newest line sits at its bottom. [m] 0 = the bar just under the room's bottom edge and the log down with it (its
     * newest line where the pane has its own), 1 = both in place; between, the bar rises and pushes the lines up. Translations
     * only: the glide lays nothing out.
     */
    fun glideBar(m: Float) {
        val d = (1f - m.coerceIn(0f, 1f)) * composer.height
        composer.translationY = d
        logBox.translationY = d
        invalidate()
    }

    /**
     * The game's own chat-box header for the type (GlobalStrings CHAT_SAY_SEND "Say: ", CHAT_WHISPER_SEND "Tell %s: ", CHAT_CHANNEL_SEND
     * "%d. %s: " ...): the voice page's words start with it, in the type's colour
     */
    private fun prefixFor(t: String): String = when {
        // the type's word in the app's language, as its tab above shows it (review: "Say:" stood under the "Decir" tab); names as they are
        t == "WHISPER" -> "${Tr.t("Tell")} ${ChatNames.shown(whisperName)}: "
        t.startsWith("CHANNEL:") -> t.substringAfter(":").let { i -> "$i. ${chans.firstOrNull { it.first.toString() == i }?.second?.let { chanLabel(it) } ?: ""}: " }
        else -> Tr.t(t.lowercase().replaceFirstChar { it.uppercase() }.takeIf { t in setOf("SAY", "YELL", "PARTY", "RAID", "GUILD") } ?: "Say") + ": "
    }

    /** the names voice may hear here (the on-device recognizer's hints): who wrote lately, who is whispered; never logged */
    fun voiceNames(): List<String> =
        (listOf(ChatNames.shown(whisperName), replyTo) + history.takeLast(120).map { it.who }).filter { it.isNotEmpty() }.map { it.substringBefore('-').trim() }.distinct()

    /** X on the log screen (or a finger on the bar's microphone): the board comes up on its VOICE page, the cursor on the bar */
    private fun startVoice() {
        if (!VoiceUi.micShown(context)) return
        if (board != Board.KEYS) setBoard(Board.KEYS)
        pad.focus = Focus.Field
        if (!keyboard.startVoice(fromKeys = false)) setBoard(Board.NONE)
        afterAct()
    }

    /** what is written changed: to the add-on's buffer ([ChatStream]) and into the field */
    private fun setTyped(t: String) {
        typed = stream.clean(t)
        if (quickFill >= 0 && typed != ChatLinks.PRESETS.getOrNull(quickFill)) quickFill = -1     // changed: a message of its own now
        // the bar emptied under "Sending…" calls the message back, as it always did (the add-on had nothing to send then)
        if (typed.isEmpty() && sentText != null && talkDone == null && stream.canCallBack) {
            TapBridge.dropTyping(); stream.drop()
            sentText = null; sendingTo = null
            say(CALLED_BACK)
        } else stream.setBody(typed)
        showTyped()
    }

    /**
     * A QUICK CHAT PHRASE GOES INTO THE BAR, never straight out (the user, 2026-11-16: "after selecting the option I get surprised by it
     * auto sending"): the bar's Send (or Start) sends it. A phrase replaces the phrase picked before it; words of the player's own stay
     * and the phrase goes after them. Nothing reaches the add-on until the send: a phrase as it was picked goes by the add-on's own
     * preset cell (one tap, as before), anything else as a typed message.
     */
    private fun fillQuick(t: Int) {
        val phrase = ChatLinks.PRESETS.getOrNull(t) ?: return
        // the bar still holds the last pick as it was put there: that phrase goes, the words before it stay (else what is in the bar
        // now, the keyboard's changes included, is the player's own and the phrase goes after it)
        val last = ChatLinks.PRESETS.getOrNull(quickPick)?.let { withPhrase(quickBase, it) }
        if (last == null || typed != last) quickBase = typed
        typed = withPhrase(quickBase, phrase)
        quickPick = t
        quickFill = if (typed == phrase) t else -1
        showTyped()
        barSend.invalidate()
    }

    /** [phrase] after the player's own words [base] (alone when there are none), as chat can carry it */
    private fun withPhrase(base: String, phrase: String): String =
        stream.clean(if (base.isBlank()) phrase else base.trimEnd() + " " + phrase)

    /** the composer's type now as a kind of the row (its colour); the first when it is gone */
    private fun kindNow(): Kind = Kind(type, "", keyColour(type))

    /** the channel's name for the header: as the game's lines name it ("Trade - City"), else as the joined list does ("Trade") */
    private fun chanName(t: String): String {
        val i = t.substringAfter(":").toIntOrNull() ?: return ""
        val joined = chans.firstOrNull { it.first == i }?.second ?: ""
        // a line of THIS channel only: a number the game gave another channel before (one left, another joined) names that one
        val base = ChatFilter.chanBase(joined)
        history.lastOrNull { it.ch == "channel" && it.idx == i && it.chan.isNotEmpty() && (base.isEmpty() || ChatFilter.chanBase(it.chan) == base) }
            ?.let { l -> return l.chan.substringAfter(". ", l.chan) }
        return joined
    }

    /**
     * the game's edit box header for the type now (ChatHeader: "Say: ", "Tell Name: ", "2. Trade - City: "). Issue 693: the CHIP left of
     * the bar says where the message goes now (the owner: "a button to the left of the message bar that indicates where I am currently
     * typing"), so the field draws no header: its words only, in the target's colour
     */
    private fun headerNow(): String = ""

    /** the game's header for the target now (the chip's long form, the tests' check) */
    fun headerText(): String = ChatHeader.shown(type, if (type == "WHISPER") ChatNames.shown(whisperName) else "",
        if (type.startsWith("CHANNEL:")) chanName(type) else "") { Tr.t(it) }

    /**
     * The field shows THE GAME'S HEADER and then what is written, both in the type's chat colour (the user, 2026-11-16: "I want the added
     * prefix to the message for where I am about to send the message just like in game, also changing the color of that message
     * accordingly"; ChatFrameEditBoxMixin:UpdateHeader colours the header and the text in ChatTypeInfo's colour). With nothing written,
     * the hint after the header, dim. When it needs more than the field's lines (one on the log screen, two on the input screen: UI Art)
     * it shows the END, with "…" before it, so the caret is always where typing goes.
     */
    private fun showTyped() {
        val lines = if (board == Board.NONE) 1 else 2
        val room = input.width - input.totalPaddingLeft - input.totalPaddingRight
        val header = headerNow()
        val colour = kindNow().colour
        var body = typed
        var from = 0                                      // the index in what is written of the body's first letter (after "…")
        if (room > 0 && typed.isNotEmpty()) {
            val p = android.text.TextPaint(input.paint)
            fun fits(s: String) = android.text.StaticLayout.Builder.obtain(header + s, 0, header.length + s.length, p, room).build().lineCount <= lines
            if (!fits(typed)) {
                var lo = 0; var hi = typed.length          // the longest end that fits behind "…"
                while (lo < hi) { val mid = (lo + hi + 1) / 2; if (fits("\u2026" + typed.takeLast(mid))) lo = mid else hi = mid - 1 }
                body = "\u2026" + typed.takeLast(lo)
                from = typed.length - lo
            }
        }
        shownFrom = from
        val hintWords = if (body.isEmpty()) Tr.t(hint()) else ""
        val key = "$header|$body|$hintWords|$colour|$lines"
        // feat/text-input: the caret where the keyboard's caret is (a finger on the bar places it), not always after the words
        keyboard.caret.sync(typed)
        val c = keyboard.caret.at.coerceIn(0, typed.length)
        caretAt = if (body.isEmpty()) header.length else header.length + (if (from > 0) 1 + (c - from).coerceAtLeast(0) else c)
        if (key != fieldKey) {
            fieldKey = key
            val sb = SpannableStringBuilder()
            fun put(s: String, c: Int) { val a = sb.length; sb.append(s); sb.setSpan(ForegroundColorSpan(c), a, sb.length, 0) }
            put(header, colour)
            if (body.isNotEmpty()) put(body, colour) else put(hintWords, Theme.dim)
            input.setText(sb)
            // the selection where typing goes (an EditText's setText puts it at the start): a field that holds more than its lines keeps
            // that end in view, as before the header
            input.setSelection(caretAt.coerceIn(0, input.text.length))
        }
        input.maxLines = lines
    }

    // ---------------------------------------------------------------- sending (through the add-on)

    private fun doSend() {
        // fix/autocorrect-spaces: the last word is finished before it goes (the bar's Send, Start on the field), as the keyboard's Send does
        if (board == Board.KEYS) keyboard.finishWord()
        val text = typed
        if (text.isBlank()) return
        // asked at the moment of sending, not remembered: the text is kept if the game is not there
        if (!GameInput.live()) { sendEnabled = false; say("Waiting for the game"); return }
        // a spoken line still goes out (the 1690 review: Send did nothing, and nothing said why)
        // (its answer heard but not yet worked off here: the bar still has the line's chat, and this message would have gone there)
        if (stream.sending || talkDone != null) { if (talkDone != null) say("Sending…", 4000); return }
        if (talkDone == null) talkUnfill()                     // a spoken line waiting for A has the composer's place: this message goes to its own chat
        tellType()
        sendingTo = type to whisperName                        // hold to talk: the chat this send uses, kept once it went
        sentText = text
        // a quick chat phrase as it was picked: the add-on's own preset cell (one tap; the answer is QuickSent)
        val k = quickFill
        if (k >= 0 && text == ChatLinks.PRESETS.getOrNull(k)) { stream.quick(k); return }
        stream.setBody(text)
        if (stream.send()) say("Sending…", 4000)
    }

    /** a quick chat tile: its phrase into the bar (the cursor is on the bar's Send now); the bottom-right one is the Keyboard button */
    private fun quickTile(t: Int) {
        if (t == ChatLinks.KEYBOARD_TILE) { setBoard(Board.KEYS); pad.focus = Focus.Field; return }      // the way to the keyboard
        fillQuick(t)
    }

    // ---------------------------------------------------------------- hold to talk (the DS toolbar's Chat held: HoldTalk)

    /** the chat the player's last send went to (type, whisper name) as it is now: TalkKeep's, per character; Say until one went */
    private fun usedNow(): Pair<String, String> =
        TalkKeep.resolve(TalkKeep.used, targetsNow().filter { it.type != "CHANNEL" && it.type != "WHISPER" }.map { it.type }.toSet(), chans)
    /** the chat a send on its way uses (kept in TalkKeep once it went) */
    private var sendingTo: Pair<String, String>? = null
    /** the last used chat changed (hold to talk's microphone takes its colour) */
    var onTalkChannel: () -> Unit = {}
    /** a hold-to-talk send on its way: its answer goes here, not to the composer ([sent] / its notice) */
    private var talkDone: ((Boolean, String) -> Unit)? = null
    private var talkKept: Triple<String, String, String>? = null
    /** the chat a hold-to-talk send on its way goes to (the panel's tab): kept as the last used chat once it went */
    private var talkTo: Pair<String, String>? = null

    /**
     * HOLD TO TALK'S CHAT TABS (TalkTabs; the user, 2026-11-17: "pop up tabs to press L or R to change what chat that its for"): the
     * room's own list (kinds(): its order, names, colours, availability) as the panel's tabs; the whisper's tab is the last whispered
     * person (TalkKeep), else the room's whisper. Officer is not here: the room cannot send to it (no send cell), so no tab invents it.
     */
    fun talkTabs(): List<TalkTabs.Tab> {
        // issue 693: the chip's own list (Say, Yell, the group's, the channels, the recent whisper partners); the last whispered person too
        val ts = targetsNow().mapNotNull { t ->
            t.key(chans)?.let { k -> TalkTabs.Tab(k, targetLabel(t), targetColour(t), if (t.type == "WHISPER") t.name else "") }
        }
        val w = TalkKeep.used.takeIf { it.type == "WHISPER" }?.whisper?.takeIf { it.isNotEmpty() }
        return if (w == null || TalkTabs.whisperAt(ts, w) != null) ts
            else ts + TalkTabs.Tab("WHISPER", "→ ${ChatNames.label(w, partners.list)}", colour("whisper"), w)
    }

    /** the tab the hold starts on: the last used chat as it is now (a whisper by its person: [TalkTabs.Tab.id]) */
    fun talkStart(): String = usedNow().let { (t, w) -> if (t == "WHISPER") "WHISPER:$w" else t }

    /** the last used chat: its key, the game's header for it ("Party: ", "Tell Name: ") and its colour */
    fun talkChannel(): Triple<String, String, Int> = usedNow().let { (t, w) -> talkChannel(t, w) }

    /** chat [t] (its whisper person [usedW]): its key, the game's header for it and its colour */
    fun talkChannel(t: String, usedW: String): Triple<String, String, Int> {
        val keepW = whisperName
        if (t == "WHISPER") whisperName = usedW
        val prefix = prefixFor(t)
        whisperName = keepW
        val colour = keyColour(t)
        return Triple(t, prefix, colour)
    }

    /**
     * HOLD TO TALK'S SEND (the player's press: the release, or A on its line): [text] to the last used chat through the same add-on
     * path as the composer's Send (its type, the check, the ONE send tap; the add-on's rules refuse what the game would). The composer
     * keeps its own type and draft. [to] = the panel's chosen tab (type, whisper person; null = the last used chat); once it went it is
     * the last used chat (TalkKeep). [done] (main thread): sent, or the reason it was not. False = nothing went (the reason given).
     */
    fun talkSend(text: String, to: Pair<String, String>? = null, done: (Boolean, String) -> Unit): Boolean {
        val body = HoldTalk.body(text)
        if (body.isBlank()) { done(false, HoldTalk.NOT_HEARD); return false }
        if (!GameInput.live()) { done(false, "Waiting for the game"); return false }
        if (stream.sending || talkDone != null) { done(false, "Sending…"); return false }
        // a pre-filled line ([talkPrefill]) already kept the composer's own type and draft
        if (talkKept == null) talkKept = Triple(type, whisperName, typed)
        talkFilled = false
        val (usedT, usedW) = to ?: usedNow()
        talkTo = usedT to usedW
        type = usedT
        if (type == "WHISPER") whisperName = usedW
        talkDone = done
        tellType()
        stream.setBody(body)
        if (!stream.send()) { talkEnd(false, "The game is not ready"); return false }
        return true
    }

    /** the group moved All's target while a hold-to-talk line was on its way: the composer takes its tab's target after it */
    private var talkResync = false

    /** a hold's line done (sent, refused, dropped): the composer's own type is back; a group change meanwhile is followed now */
    private fun talkBack() {
        if (talkResync) { talkResync = false; syncTarget(tell = false) } else { head.invalidate(); chip.invalidate(); showTyped() }
    }

    /** the words of a waiting line are in the add-on's buffer ([talkPrefill]), not sent */
    private var talkFilled = false

    /**
     * ptt-speed (the user, 2026-11-18: "I see the message on screen and push A and there's a solid 5-6 seconds before it shows up in
     * chat"): the add-on's buffer takes one pad tap per character, [ChatStream.BATCH_GAP_MS] apart, so a 35-letter line was ~5 s of taps
     * AFTER A. While the line waits for A ("Show, then A sends") its words, type and target are typed into the buffer already; A then only
     * checks and sends. NOTHING IS SENT HERE: the add-on sends only on its Send cell (23), which only [talkSend] taps, on A. The
     * composer's own type and draft are kept as [talkSend] keeps them and come back with [talkUnfill] (the line dropped) or after the
     * send. Again on a tab change ([to]: the panel's tab); only what differs is tapped. False = nothing typed (the game not there, a send
     * on its way).
     */
    fun talkPrefill(text: String, to: Pair<String, String>? = null): Boolean {
        val body = HoldTalk.body(text)
        if (body.isBlank() || !GameInput.live() || stream.sending || talkDone != null) return false
        if (talkKept == null) talkKept = Triple(type, whisperName, typed)
        val (usedT, usedW) = to ?: usedNow()
        type = usedT
        if (type == "WHISPER") whisperName = usedW
        talkFilled = true
        tellType()
        return stream.setBody(body)
    }

    /** the pre-filled line went unsent (B, its time ran out, the room changed): the composer's type and draft back in the buffer */
    fun talkUnfill() {
        if (!talkFilled || talkDone != null) return
        talkFilled = false
        talkKept?.let { (t, w, _) -> type = t; whisperName = w; talkKept = null; talkBack(); talkTell() }
        talkKept = null
    }

    /**
     * After a line the add-on has the composer's own chat again. On screen: its type, person and what is in the bar NOW. Hidden (Home): the type
     * alone. The person and the draft wait for the room: typed here they stood in front of the hold's free - 2.3 s for a name, 5 s for 30 letters
     * with every button still the hold's. A dropped or refused line's letters still on their way stay here, for the same reason
     */
    private fun talkTell() {
        if (visibility == View.VISIBLE) { tellType(); stream.setBody(typed); return }
        if (stream.body.isNotEmpty()) { TapBridge.dropTyping(); stream.forget() }
        if (!type.startsWith("CHANNEL")) stream.setType(type)
        stream.setBody("")
    }

    /** the last send's timing (ms, never the words) for the host's DiagLog line */
    fun talkTimes(): String = "letters_left_ms=${stream.lastQueuedMs} check_ms=${stream.lastCheckMs} send_ms=${stream.lastSendMs} " +
        "retypes=${stream.lastRetypes}"

    /**
     * B while a hold-to-talk line is still going out (a long one on a stream: up to a minute with every button the hold's), or its room went:
     * the line is dropped. What is not typed yet stays untyped ([TapBridge.dropTyping]) and no Send goes. The composer's own type and draft
     * are back; the add-on learns them at the next Send, which clears what had landed
     */
    fun talkGiveUp() {
        // (nothing on its way: its answer is in, and the event it posted finishes the line - given up here, that event emptied the player's own bar)
        if (talkDone == null || !stream.sending) return
        talkDone = null
        talkTo = null
        TapBridge.dropTyping()
        stream.drop()
        talkKept?.let { (t, w, _) -> type = t; whisperName = w; talkKept = null; talkBack() }
        talkKept = null
    }

    /**
     * The Chat room is left (the host, before it lets the controller go) while a message or a spoken line is still being typed: the letters not
     * typed yet stay here, and Home says so. They stood in front of the controller's release - 16 s for 100 letters, 34 s for 200 - and the
     * message was refused after them all the same. A message's words are still in the bar. Its Send out already: it goes, nothing is stopped.
     * A long draft whose letters are still going out (voice, a link) the same way, without a word: the room types it again when it is opened
     */
    fun leaveSending() {
        leftAt = android.os.SystemClock.uptimeMillis()
        if (stream.phraseGoing) return                   // the phrase is out, behind its person's letters: stopped now, it went to a cut name
        if (!stream.sending && talkDone == null && stream.copyLeftMs() > LEAVE_MS) { TapBridge.dropTyping(); stream.forget(); return }
        if (!stream.canCallBack) return
        if (talkDone != null) { talkGiveUp(); noticeUntil = 0; onUnsent(ChatStream.LINE_DROPPED); return }
        if (sentText == null) return
        TapBridge.dropTyping(); stream.drop()
        sentText = null; sendingTo = null; noticeUntil = 0
        onUnsent(ChatStream.LEFT_EARLY)
    }

    /** the room was left just now: its leaving motion shows this view once more, which is no opening */
    private var leftAt = -10_000L

    /**
     * The Chat room HAS the controller (the host: its hold's answer, or the holder a document names): now the add-on learns the draft in the bar,
     * when it does not have it (a spoken line went through the same buffer), so Send needs not wait for it. Typed at the view's own showing it
     * was refused letter by letter in a fight, in front of the ENTER (14 s without the controller), and typed again as the room was left
     */
    fun held() {
        if (visibility == View.VISIBLE && cursorOnShow && talkDone == null && !stream.sending && quickFill < 0) { tellType(); stream.setBody(typed) }
    }

    /** a hold-to-talk send's answer: the composer's type and draft back, the host told */
    private fun talkEnd(ok: Boolean, why: String) {
        val d = talkDone ?: return
        talkDone = null
        talkTo = null
        talkKept?.let { (t, w, _) -> type = t; whisperName = w; talkKept = null; talkBack(); talkTell() }
        talkKept = null
        d(ok, why)
    }

    /** a send went to chat [t] ([w] its whisper person): kept per character (TalkKeep: the kind, the person, a channel's NAME) */
    private fun keepUsed(t: String, w: String) {
        val chan = if (t.startsWith("CHANNEL:")) chans.firstOrNull { it.first.toString() == t.substringAfter(":") }?.second ?: "" else ""
        TalkKeep.went(TalkKeep.Used(t, if (t == "WHISPER") w else "", chan))
    }

    private fun onStream(e: ChatStream.Event) {
        // issue 708: one WCCHAT line a refusal (reason, type, step, re-types, ms, stream or local; never the text), kept for the report
        // issue 714: under ProblemReport.CHAT_DIAG_TAG (the one chat tag the report keeps: only this line, codes and numbers), with the
        // press route at the time (Desktop clicks or touch on the stream) and the last answer heard before the give-up
        if (e is ChatStream.Event.Refused) stream.lastRefusal?.let { r ->
            val route = runCatching { ChatRefusals.routeWord(DeskClicks.route()) }.getOrDefault("")
            runCatching { Log.w(ProblemReport.CHAT_DIAG_TAG, "not sent: " + ChatRefusals.note(r, r.type.ifEmpty { stream.type }, route = route)) }
        }
        if (talkDone != null) {
            // the hold's own send: the chat it went to (the panel's tab) becomes the last used one; the composer is not touched
            when (e) {
                ChatStream.Event.Sent -> {
                    if (notice == "Sending…") { noticeUntil = 0; invalidate() }
                    talkTo?.let { (t, w) -> keepUsed(t, w) }; talkEnd(true, "")
                }
                // (the Chat room opened meanwhile: the hold on Home is over and says nothing any more, so the room does)
                is ChatStream.Event.Refused -> e.why.replaceFirstChar { it.uppercase() }.let { w ->
                    talkEnd(false, w)
                    if (visibility == View.VISIBLE) say("Not sent: $w")
                }
                is ChatStream.Event.QuickSent -> {}
            }
            return
        }
        if (e == ChatStream.Event.Sent || e is ChatStream.Event.QuickSent) {
            // kept per character (TalkKeep: the kind, the whisper's person, a channel's name; never the words); its listener redraws
            (sendingTo ?: (type to whisperName)).let { (t, w) -> keepUsed(t, w) }
        }
        sendingTo = null
        when (e) {
            ChatStream.Event.Sent -> sent()
            // the room left while it was on its way (the add-on takes nothing then): nobody would see the words here, so Home says them
            is ChatStream.Event.Refused -> ("Not sent: " + e.why.replaceFirstChar { it.uppercase() }).let { line ->
                sentText = null
                noticeUntil = 0                                  // "Sending…" is over on screen or not: Chat opened on Home's word starts without it
                // (a quick phrase's bar is empty by then: opening Chat would show nothing to send)
                if (visibility == View.VISIBLE) say(line) else onUnsent(if (e.why == NOT_OPEN && typed.isNotEmpty()) ChatStream.LEFT_EARLY else line)
            }
            // a phrase sent by its preset cell: the bar empties and the input goes, as after a typed send
            is ChatStream.Event.QuickSent -> { sent(); say("“" + ChatLinks.PRESETS[e.k] + "”", 1500) }
        }
    }

    /** the words of the send on its way ([doSend]) */
    private var sentText: String? = null
    /** a message was refused while the room was not on screen (its text is still in the bar): the host says so on Home */
    var onUnsent: (String) -> Unit = {}

    /** a message went: the bar empties and the input goes, as the game's chat box does (the user, 2026-09-28: "close after") */
    private fun sent() {
        noticeUntil = 0
        // written since Send was pressed (a long message on a stream is on its way for up to a minute): that is the next message, and it stays
        val was = sentText; sentText = null
        val rest = when {
            was == null || typed == was -> null
            typed.startsWith(was) -> typed.substring(was.length).trim().ifEmpty { null }       // added behind it: those words alone
            else -> typed
        }
        if (rest != null) { if (rest != typed) setTyped(rest) else showTyped(); invalidate(); return }
        quickFill = -1; quickPick = -1; quickBase = ""
        setTyped("")
        if (board != Board.NONE) setBoard(Board.NONE)
        pad.focus = Focus.Field
        afterAct()
    }

    /** a short word over the bottom of the log */
    private fun say(text: String, ms: Long = 3000) {
        notice = text
        noticeUntil = System.currentTimeMillis() + ms
        invalidate()
    }

    /**
     * An answer of the add-on's for this module, routed here by the hub: {"type":"chatt"} (typed), {"type":"chatq"} (quick chat,
     * the type), {"type":"chatlink"} (a link's tooltip, cached by its payload).
     */
    fun onDoc(msg: JSONObject) {
        when (val t = msg.optString("type")) {
            "chatt", "chatq" -> stream.heard(ChatStream.Heard(t, msg.optString("op"), msg.optBoolean("ok"),
                if (msg.has("why")) msg.optString("why") else null, msg.optString("ty", "SAY"),
                msg.optInt("len", -1), msg.optInt("h", -1), msg.optInt("tlen", -1), msg.optInt("th", -1), msg.optString("into"),
                if (msg.has("top")) msg.optBoolean("top") else null, msg.optBoolean("cmd", false), msg.optInt("n", -1)))
            "chatlink" -> {
                val key = msg.optString("key")
                val tip = msg.optJSONObject("tip") ?: return
                if (key.isEmpty()) return
                // "none" is not kept: the next opening asks again
                if ((tip.optJSONArray("lines")?.length() ?: 0) > 0) tips.put(key, tip) else tipWait.heardNone(key)
                if (viewOpen) invalidate()
            }
        }
    }

    // ---- Home's open / close of the module (Q1: it morphs out of Home's chat panel like the map module)
    private var morphOn = false

    /**
     * One frame of Home's open / close (Map's contract, asked by Home 2026-10-07): [k] 0..1 along Home's animator, 1 ends it (a
     * cancel too). Below 1 the module draws no cursor, caret, link box, view, menu or notice, and its frame (the header, the type
     * tabs and the field) fades with the glide, in when [opening] and out when closing, so the lines read as Home's chat panel
     * growing into the module. Home moves and sizes the view itself.
     */
    fun morph(k: Float, opening: Boolean = true) {
        val kk = k.coerceIn(0f, 1f)
        val on = kk < 1f
        val a = if (!on) 1f else if (opening) kk else 1f - kk
        head.alpha = a
        composer.alpha = a
        if (on && !morphOn) { menuOpen = false; viewOpen = false; pickerOpen = false; linkOpen = false; noticeUntil = 0 }
        if (on != morphOn) { morphOn = on; adapter.notifyDataSetChanged(); if (!on) restartBlink() }
        invalidate()
    }

    /**
     * The hub calls this when the module opens: the newest line into view (the keyboard opens only when asked for).
     */
    fun focusInput() {
        requestFocus()
        list.post { list.setSelection(adapter.count - 1) }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        // Android's microphone question (the voice page's Allow) hides the whole window and shows it again: the board stays as it was
        if (keyboard.voiceAsking) return
        // BottomSync round 2: a park or a return flips the whole window (a minimize, the lid) - no room left: the board, the menus, the
        // cursor and the top screen's chat stay as they were (the review: "while typing" came back with the keyboard closed); back, the
        // caret blinks again and the add-on (it may have reloaded meanwhile) learns the type again (no game action)
        if (BottomSync.flipping) {
            if (visibility == View.VISIBLE && isShown) { post { invalidate(); restartBlink() }; tellType() }
            return
        }
        if (visibility == View.VISIBLE && isShown) {
            if (talkDone != null && stream.sending) say("Sending…", 4000)       // opened to see whether the spoken line went: it is still going
            unread.removeAll { ChatFilter.ticked(it) }
            tabUnread.remove(tabId)         // the tab open is looked at now
            head.invalidate()
            padField()                      // Settings > Voice typing may have changed: the bar's microphone comes or goes
            // A new hold starts with B leading Home, so B's state is said again once the hub has asked for the controller
            lastLeadsHome = null
            // THE LOG FIRST (the user, b121: "I didn't mean that quick chat should immediately open when opening the chat module- it
            // should still open with A"): the input and the top screen's chat come with A
            setBoard(Board.NONE, animate = false)
            stream.setTop(false)
            // THE CURSOR IS THERE AT ONCE, in the message bar; posted so the list is laid out first
            post {
                if (cursorOnShow) pad.show(scene())
                adapter.notifyDataSetChanged()
                invalidate()
                refreshBack()
                restartBlink()
            }
            // the add-on may have reloaded: it learns the type again (no game action); the draft once the room has the controller ([held])
            if (cursorOnShow || android.os.SystemClock.uptimeMillis() - leftAt > 1_000L) tellType()
        } else if (visibility != View.VISIBLE) {
            setBoard(Board.NONE)
            menuOpen = false; viewOpen = false; pickerOpen = false; linkOpen = false
            stream.setTop(false)            // the add-on also hides it by itself when the module lets the controller go
            pad.focus = null
            lastPadN = -1       // the press counter starts again after a /reload
        }
    }

    // ---------------------------------------------------------------- the controller

    private fun scene(): ChatPad.Scene {
        val sel = selIndex()
        val picks = selected?.let { picksOf(it) } ?: emptyList()
        val k = (pad.focus as? Focus.Link)?.k
        return ChatPad.Scene(
            lines = shown.size,
            selected = sel,
            links = if (sel != null) picks.size else 0,
            board = board,
            menu = menuOpen,
            menuCols = menuColumns().map { it.second.size },
            view = viewOpen,
            viewAct = viewOpen && k != null && picks.getOrNull(k)?.link?.k == "player",
            quickTiles = ChatLinks.TILES,
            defaultBoard = defaultBoard(),
            voice = VoiceUi.micShown(context),
            notice = !morphOn && world?.live() == true,
            chip = tabNow().chipPressable,
            picker = pickerOpen,
            picks = picksNow().size,
            pickNow = ChatTabs.indexOf(picksNow(), allTarget).coerceAtLeast(0),
            filter = tabNow().filters,
            linkBtn = board != Board.NONE,
        )
    }

    /** D-pad left / right change the type right now: the log screen, the cursor on the bar or a line (not a selected line's links) */
    private fun typeOnDpad(): Boolean = board == Board.NONE && !menuOpen && inputK < 0.5f &&
        (pad.focus == null || pad.focus == Focus.Field || pad.focus is Focus.Line)

    /** true while B leads Home: nothing is open that B would close first */
    fun bLeadsHome(): Boolean = !linkOpen && pad.leadsHome(scene())

    private fun refreshBack() {
        val home = bLeadsHome()
        if (home == lastLeadsHome) return
        lastLeadsHome = home
        onBackChanged(home)
    }

    /**
     * A press the addon relayed ({"type":"guestpad","id":"chat"}) or the app's own reader saw; the hub calls this only while the
     * module shows. The same press seen twice is dropped by its number; a lost hold only redraws.
     */
    fun onPad(msg: JSONObject) {
        val n = msg.optInt("n", -1)
        if (n >= 0 && n == lastPadN) return
        lastPadN = n
        if (msg.has("lost")) { invalidate(); return }
        val k = msg.optString("k")
        if (k.isEmpty()) return
        press(k, msg.optBoolean("rel"))
    }

    /**
     * Start belongs to the room only while a BOARD is up: the keyboard's Send, and quick chat's (the bar's Send: the user, 2026-11-16);
     * everywhere else it opens Home's pause wheel (the user, 10-09). Home sends Start here only while this says so.
     */
    fun ownsStart(): Boolean = board != Board.NONE

    // ---------------------------------------------------------------- a connected keyboard (issue 766: HardKeys)

    private val hard = HardKeys()
    private var deadKey = 0           // an accent waiting for its letter (a layout's dead key)

    /** a connected keyboard's key; [open] = the room shows with nothing over it. True = it was the room's, the game never gets it */
    fun hardKey(e: KeyEvent, open: Boolean): Boolean {
        val down = when (e.action) { KeyEvent.ACTION_DOWN -> true; KeyEvent.ACTION_UP -> false; else -> return false }
        val typing = board == Board.KEYS
        // while the game is not there to send to (its login screen: a password), no key is the room's
        val act = hard.key(e.keyCode, down, e.repeatCount, e.unicodeChar, e.isShiftPressed, e.isCtrlPressed || e.isMetaPressed,
            open && sendEnabled, typing)
        if (act == HardKeys.Act.GAME) return false
        if (act == HardKeys.Act.NOTHING) return true
        if (linkOpen) setLinkPick(false)
        if (keyboard.voiceShown) { if (act == HardKeys.Act.STOP) press("PAD2"); return true }       // the voice page: Esc is its B
        when (act) {
            HardKeys.Act.START -> { deadKey = 0; setBoard(Board.KEYS); pad.focus = Focus.Field }
            HardKeys.Act.SEND -> if (typed.isBlank()) setBoard(Board.NONE) else keyboard.hardSend()
            HardKeys.Act.STOP -> setBoard(Board.NONE)
            HardKeys.Act.BACK -> keyboard.hardBack()
            HardKeys.Act.DELETE -> keyboard.hardDelete()
            HardKeys.Act.LEFT -> keyboard.hardMove(-1)
            HardKeys.Act.RIGHT -> keyboard.hardMove(1)
            HardKeys.Act.HOME -> keyboard.hardMove(Int.MIN_VALUE)
            HardKeys.Act.END -> keyboard.hardMove(Int.MAX_VALUE)
            HardKeys.Act.NEXT -> stepType(1)
            HardKeys.Act.PREV -> stepType(-1)
            HardKeys.Act.CHAR -> hardChar(e.unicodeChar)
            else -> {}
        }
        showTyped()                    // the caret moves without a change of the words
        afterAct()
        return true
    }

    private fun hardChar(u: Int) {
        if (u and android.view.KeyCharacterMap.COMBINING_ACCENT != 0) { deadKey = u and android.view.KeyCharacterMap.COMBINING_ACCENT_MASK; return }
        val c = if (deadKey != 0) android.view.KeyCharacterMap.getDeadChar(deadKey, u).takeIf { it != 0 } ?: u else u
        deadKey = 0
        if (c in 32..0xFFFF) keyboard.hardChar(c.toChar())
    }

    /** one controller key, from the addon's relay or from this window's own key events */
    /** issue 606's feature: a button let go (the direct route only): A's release types a held letter, or its accent picker is up */
    fun onPadUp(k: String) { if (board == Board.KEYS) { keyboard.release(k); invalidate() } }

    private fun press(k: String, holdable: Boolean = false) {
        // the 712 follow-up: the Link picker has every button while it is open
        if (linkOpen) { linkPress(k); return }
        // the keyboard has the buttons while it is up, but X / LB / RB (the room's: the page, the type) and Select (Link, the 712
        // follow-up; not on the voice page, whose buttons are its own)
        val linkKey = k == "PADBACK" && board == Board.KEYS && !keyboard.voiceShown
        if (board == Board.KEYS && !linkKey && keyboard.press(k, holdable)) { refreshBack(); invalidate(); return }
        for (act in pad.press(k, scene())) when (act) {
            ChatPad.Act.Glow -> {}
            is ChatPad.Act.Select -> shown.getOrNull(act.i)?.let { select(it) }
            ChatPad.Act.Deselect -> select(null)
            is ChatPad.Act.Type -> stepType(act.step)
            is ChatPad.Act.Board -> setBoard(act.to)
            is ChatPad.Act.Quick -> quickTile(act.t)
            is ChatPad.Act.Menu -> setMenu(act.open)
            is ChatPad.Act.Filter -> toggleBox(act.m)
            ChatPad.Act.Send -> doSend()
            is ChatPad.Act.Open -> openView()
            ChatPad.Act.CloseView -> { viewOpen = false; invalidate() }
            is ChatPad.Act.ViewAct -> viewAction(act.k)
            ChatPad.Act.Leave -> onLeave()
            ChatPad.Act.Voice -> startVoice()
            ChatPad.Act.NoticeGo -> world?.go()
            is ChatPad.Act.Picker -> setPicker(act.open)
            is ChatPad.Act.Target -> chooseTarget(act.i)
            ChatPad.Act.LinkOpen -> setLinkPick(true)
        }
        afterAct()
    }

    /** after any act: the cursor settles on what is there, and everything that shows it is redrawn */
    private fun afterAct() {
        pad.settle(scene())
        adapter.notifyDataSetChanged()          // a line's cursor is drawn by its row
        val i = when (val f = pad.focus) { is Focus.Line -> f.i; is Focus.Link -> f.i; else -> -1 }
        if (i >= 0 && (i < list.firstVisiblePosition || i > list.lastVisiblePosition - 1)) list.smoothScrollToPosition(i)
        quick.invalidate()
        barSend.invalidate()
        barLink.invalidate()
        chip.invalidate()
        head.invalidate()
        refreshBack()
        restartBlink()
        invalidate()
    }

    /**
     * BACK OR THE CONTROLLER'S B REACHING THIS WINDOW: Android turns an unhandled B into Back, which would send the app to the
     * background. Here it is the module's B: one step back, then Home.
     */
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) press("PAD2")
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    // ---------------------------------------------------------------- drawing over the parts

    /** a line's cursor: the kit's focus inside the row (a drawable cannot draw past its bounds) */
    private fun lineGlow(selectedToo: Boolean) = UiKit.background { cv, r ->
        if (selectedToo) selectedGround(cv, r)
        UiKit.focus(cv, RectF(r.left + 14f, r.top + 6f, r.right - 14f, r.bottom - 6f))
    }

    /** the selected line: the passive glow (the map's row link, qlog_quest_glow), or the old ground when the art is missing */
    private fun selectedGlow() = UiKit.background { cv, r -> selectedGround(cv, r) }

    private fun selectedGround(c: Canvas, r: RectF) {
        val g = UiKit.tex("qlog_quest_glow")
        if (g != null) c.drawBitmap(g, null, RectF(r.left + 10f, r.top, r.right - 10f, r.bottom), bmp)
        else c.drawColor(Theme.selected)
    }

    private val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
    private val menuRows = ArrayList<RectF>()
    private var menuBox: RectF? = null
    private var whisperCell: RectF? = null
    private var viewBox: RectF? = null
    /** the open link's view scrolled past the cap (feat/tooltip-scroll) */
    private val viewScroll by lazy { TipScroll(this) }

    private val fadePaint = Paint()

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        // the log's lines slide UNDER the type row: a 70 px fade from the row's ground (UI Art)
        logRect().let { r ->
            fadePaint.shader = android.graphics.LinearGradient(0f, r.top, 0f, r.top + 70f, Theme.ink, Color.TRANSPARENT,
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(r.left, r.top, r.right, r.top + 70f, fadePaint)
        }
        if (morphOn) { worldBang.setEmpty(); return }        // along Home's glide: the lines only
        barMarks(canvas)
        linkMarks(canvas)
        drawWorld(canvas)
        drawView(canvas)
        drawMenu(canvas)
        drawPicker(canvas)
        drawLinkPick(canvas)
        drawNotice(canvas)
    }

    /** the list's rect in this view's coordinates */
    private fun logRect(): RectF {
        list.getDrawingRect(glowRect)
        offsetDescendantRectToMyCoords(list, glowRect)
        return RectF(glowRect)
    }

    /** row [i]'s rect in this view's coordinates, or null when it is off screen */
    private fun rowRect(i: Int): Pair<TextView, RectF>? {
        val row = list.getChildAt(i - list.firstVisiblePosition) as? TextView ?: return null
        row.getDrawingRect(glowRect)
        offsetDescendantRectToMyCoords(row, glowRect)
        return row to RectF(glowRect)
    }

    /** the words of [range] on [tv] (whose rect is [r]): the first line they stand on */
    private fun wordsRect(tv: TextView, r: RectF, range: IntRange): RectF? {
        val lay = tv.layout ?: return null
        val a = range.first.coerceIn(0, tv.text.length)
        val b = (range.last + 1).coerceIn(a, tv.text.length)
        val line = lay.getLineForOffset(a)
        val x0 = lay.getPrimaryHorizontal(a)
        val x1 = if (lay.getLineForOffset(b) == line) lay.getPrimaryHorizontal(b) else lay.getLineRight(line)
        val ox = r.left + tv.totalPaddingLeft; val oy = r.top + tv.totalPaddingTop
        return RectF(ox + x0 - 6f, oy + lay.getLineTop(line) - 2f, ox + x1 + 6f, oy + lay.getLineBottom(line) + 2f)
    }

    // ---- the message bar and the line under the cursor (the user, 2026-09-30): the A button on the bar with the cursor
    // blinking, A opens the keyboard; on a selected message the A button, and the Y button back down on the bar
    private var caretOn = true
    private val blink = object : Runnable {
        override fun run() {
            caretOn = !caretOn
            invalidate()
            if (pad.focus == Focus.Field && isShown) postDelayed(this, 530)
        }
    }

    /** the caret blinks only while the cursor is on the bar, from fully shown */
    private fun restartBlink() {
        removeCallbacks(blink)
        caretOn = true
        if (pad.focus == Focus.Field) postDelayed(blink, 530)
    }

    private val caretPaint by themed { Paint().apply { color = Theme.gold; strokeWidth = 3f } }

    private fun barMarks(c: Canvas) {
        val f = pad.focus ?: return
        if (!input.isShown) return
        input.getDrawingRect(glowRect)
        offsetDescendantRectToMyCoords(input, glowRect)
        val fieldGlyph = when (f) {
            Focus.Field -> if (board == Board.KEYS) null else "rev_a"     // A here opens the keyboard
            is Focus.Line, is Focus.Link -> "rev_y"                      // Y comes back down here
            else -> null
        }
        micHit = null
        if (fieldGlyph != null) {
            val g = minOf(48f, glowRect.height() * 0.6f)
            // the box focused on the log screen: A with the keyboard, X with the microphone (the design: X shows while voice is offered)
            if (f == Focus.Field && board == Board.NONE && VoiceUi.micShown(context))
                micHit = VoiceUi.boxGlyphs(c, glowRect.right - 22f, glowRect.exactCenterY(), g, voice = true).mic
            else UiKit.pad(c, fieldGlyph, glowRect.right - 36f, glowRect.exactCenterY(), g)
        }
        if (f == Focus.Field && caretOn && board != Board.QUICK) {
            // the caret where typing goes: after the header and what is written (before the hint when nothing is)
            val lay = input.layout
            val at = caretAt.coerceIn(0, input.text.length)
            val start = glowRect.left + input.totalPaddingLeft - input.scrollX
            val x = if (lay != null && at > 0) start + lay.getPrimaryHorizontal(at) + 2f else start - 4f
            val h = input.lineHeight * 0.55f
            // on the line the text ends on (the input screen's field has two)
            val cy = if (lay != null && at > 0) {
                val line = lay.getLineForOffset(at)
                glowRect.top + input.totalPaddingTop - input.scrollY + (lay.getLineTop(line) + lay.getLineBottom(line)) / 2f
            } else glowRect.exactCenterY()
            c.drawLine(x, cy - h, x, cy + h, caretPaint)
        }
        if (f is Focus.Line) {
            val (_, r) = rowRect(f.i) ?: return
            val g = minOf(46f, r.height() * 0.7f)
            UiKit.pad(c, "rev_a", r.right - 16f - g / 2f, r.centerY(), g)   // A is this line's
        }
    }

    /** the chosen link on the selected line: THE gold box round its words, and what the buttons do here */
    private fun linkMarks(c: Canvas) {
        val f = pad.focus as? Focus.Link ?: return
        val l = selected ?: return
        val p = picksOf(l).getOrNull(f.k) ?: return
        val (tv, r) = rowRect(f.i) ?: return
        wordsRect(tv, r, p.range)?.let { UiKit.focus(c, it) }
        val log = logRect()
        UiKit.hints(c, log.right - 24f, log.bottom - 30f, "ltr_left" to "Links", "rev_a" to if (viewOpen) (if (p.link.k == "player") "Whisper" else "Close") else "Open",
            UiKit.backGlyph() to "Back")
    }

    private val tipLook = Runnable { if (viewOpen) invalidate() }

    /** issue 747: the open link has no tooltip here: asked for (see [ChatLinks.TipWait]); true once there is none to wait for */
    private fun tipMissing(l: ChatLinks.Link): Boolean {
        val key = l.tipKey ?: return true
        val now = android.os.SystemClock.uptimeMillis()
        if (tipWait.ask(key, now)) {
            android.util.Log.i("WCHOME", "chat link: no tooltip for this ${l.k} yet, asked")
            post { tipAsker() }
        }
        if (tipWait.over(now)) return true
        removeCallbacks(tipLook); postDelayed(tipLook, 1_000L)      // the second ask and the end of the wait come without a touch
        return false
    }

    /** the open link's view, just above its line: the game's tooltip (items, spells, quests), or a player's card and Whisper */
    private fun drawView(c: Canvas) {
        viewBox = null; whisperCell = null; viewScroll.clear()
        if (!viewOpen) return
        val f = pad.focus as? Focus.Link ?: return
        val l = selected ?: return
        val p = picksOf(l).getOrNull(f.k) ?: return
        val (tv, r) = rowRect(f.i) ?: return
        val words = wordsRect(tv, r, p.range) ?: r
        val log = logRect()
        val w = 520f
        val x = (words.left - 20f).coerceIn(16f, width - w - 16f)
        val name: String
        val nameColour: Int
        val lines: List<UiKit.TipLine>
        if (p.link.k == "player") {
            name = if (p.sender) l.who else p.link.n
            nameColour = if (p.sender && l.cls.isNotEmpty()) Theme.classColourOf(l.cls) else Theme.text
            lines = listOf(UiKit.TipLine(if (p.sender && l.cls.isNotEmpty()) l.cls.lowercase().replaceFirstChar { it.uppercase() } else "Player", Theme.dim))
        } else {
            val tip = tips[p.link.tipKey]
            val tl = tip?.optJSONArray("lines")
            val first = tl?.optJSONObject(0)
            name = p.link.n
            nameColour = first?.let { TipStack.colour(it.optString("c").takeIf { s -> s.isNotEmpty() }, Color.WHITE) }
                ?: if (p.link.k == "quest") Theme.gold else Color.WHITE
            lines = if (tip == null) listOf(UiKit.TipLine(if (tipMissing(p.link)) Tr.t("No tooltip from the game") else "…", Theme.dim))
                    else TipStack.lines(tl, first != null && TipStack.strip(first.optString("t")) == p.link.n)
        }
        val acts = if (p.link.k == "player") listOf<Pair<String?, String>>("rev_a" to "Whisper") else emptyList()
        // feat/tooltip-scroll: never taller than the cap (TipCap.MAX_H) or the log; a taller one is cut, the right stick (read) or a
        // finger scrolls it, from its top for each link
        val actH = if (acts.isEmpty()) 0f else 62f
        val tipH = UiKit.tooltip(c, 0f, -9999f, w, name, nameColour, lines, alpha = 0).height()
        val roomH = log.height() - 8f - actH
        val winH = TipCap.window(tipH, roomH)
        val over = TipCap.over(tipH, roomH)
        val h = winH + actH
        var y = words.top - h - 10f
        if (y < log.top + 4f) y = (words.bottom + 10f).coerceAtMost(log.bottom - h)
        val box = RectF(x, y, x + w, y + winH)
        val px = viewScroll.frame("${p.link.k} ${p.link.tipKey} ${p.link.n}", over, box)
        c.save(); c.clipRect(x - 4f, y, x + w + 4f, y + winH)
        UiKit.tooltip(c, x, y - px, w, name, nameColour, lines)
        if (over > 0f) TipCap.marks(c, x, y, x + w, y + winH, px, over, 255)
        c.restore()
        viewBox = box
        if (acts.isNotEmpty()) whisperCell = UiKit.tooltipActions(c, box, acts).firstOrNull()
    }

    /**
     * Select's FILTER CHECKLIST over the log (the user, 2026-11-16: "open a menu where I can check a radio box for all of the message
     * types that I care about seeing so that I can mix and match my preferences"), laid out as the game's Chat Settings window lays its
     * message types: a column per group (Chat, Combat, Other) and one for the joined channels, every box's word in its chat colour (the
     * game's colour swatch), All in the title row. A ticks the box under the cursor and the list stays open; Select or B closes it.
     */
    private fun drawMenu(c: Canvas) {
        menuRows.clear(); menuBox = null
        if (!menuOpen) return
        val cols = menuColumns()
        val keys = cols.flatMap { col -> col.second.map { it.key } }
        val box = RectF(16f, HEAD_H + 2f, width - 16f, composer.top + composer.translationY - 6f)
        menuBox = box
        val inner = UiKit.menu(c, box, solid = true)
        val cur = (pad.focus as? Focus.Menu)?.m
        // the title row: the menu's word, and All at its right
        val titleH = 78f
        val tp = UiKit.bodyPaint(32f, Theme.gold)
        c.drawText(Tr.t("Show"), inner.left + 26f, inner.top + titleH / 2f - (tp.ascent() + tp.descent()) / 2f, tp)
        val allR = RectF(inner.right - 250f, inner.top + 4f, inner.right - 10f, inner.top + titleH - 4f)
        checkRow(c, allR, "All", Theme.text, ChatFilter.allTicked(keys), cur == 0, false)
        menuRows.add(allR)
        UiKit.divider(c, inner.left + 16f, inner.top + titleH + 4f, inner.right - 16f, inner.top + titleH + 4f)
        // the columns, each under its group's heading; rows as tall as the longest column allows
        val hintsH = 66f
        val headH = 50f
        val top = inner.top + titleH + 14f
        val colW = (inner.width() - 20f) / cols.size
        val most = maxOf(1, cols.maxOf { it.second.size })
        val rowH = minOf(78f, (inner.bottom - hintsH - top - headH) / most)
        val hp = UiKit.bodyPaint(28f, Theme.textDim)
        for ((ci, col) in cols.withIndex()) {
            val x0 = inner.left + 10f + ci * colW
            c.drawText(Tr.t(col.first), x0 + 18f, top + headH / 2f - (hp.ascent() + hp.descent()) / 2f, hp)
            for ((ri, b) in col.second.withIndex()) {
                val r = RectF(x0, top + headH + ri * rowH, x0 + colW - 6f, top + headH + (ri + 1) * rowH)
                val on = ChatFilter.ticked(b.key)
                checkRow(c, r, b.label, b.colour, on, cur == menuRows.size, !on && b.key in unread)
                menuRows.add(r)
            }
        }
        UiKit.hints(c, inner.right - 24f, inner.bottom - hintsH / 2f, "rev_a" to "Tick", UiKit.backGlyph() to "Back")
    }

    private val pickRows = ArrayList<RectF>()
    private var pickerBox: RectF? = null

    private fun chipRect(): RectF {
        chip.getDrawingRect(glowRect)
        offsetDescendantRectToMyCoords(chip, glowRect)
        return RectF(glowRect)
    }

    /**
     * issue 693: THE CHIP'S PICKER, standing on the chip over the log (the menu's frame): every place All can send to now, each in its
     * chat colour; All's target now carries the gold mark. A or a finger picks it (the picker closes), B closes it.
     */
    private fun drawPicker(c: Canvas) {
        pickRows.clear(); pickerBox = null
        if (!pickerOpen) return
        val ts = picksNow()
        if (ts.isEmpty()) return
        val now = ChatTabs.indexOf(ts, allTarget)
        val anchor = chipRect()
        val bottom = composer.top + composer.translationY - 6f
        val titleH = 64f
        val log = logRect()
        val rowH = minOf(66f, (bottom - log.top - 8f - titleH - 40f) / ts.size).coerceAtLeast(34f)
        val h = titleH + rowH * ts.size + 40f
        val w = 420f
        val left = anchor.left.coerceIn(12f, width - w - 12f)
        val box = RectF(left, bottom - h, left + w, bottom)
        pickerBox = box
        val inner = UiKit.menu(c, box, solid = true)
        val tp = UiKit.bodyPaint(28f, Theme.gold)
        c.drawText(Tr.t("Send to"), inner.left + 22f, inner.top + titleH / 2f - (tp.ascent() + tp.descent()) / 2f, tp)
        UiKit.divider(c, inner.left + 14f, inner.top + titleH, inner.right - 14f, inner.top + titleH)
        val cur = (pad.focus as? Focus.Pick)?.i
        for ((i, t) in ts.withIndex()) {
            val r = RectF(inner.left + 6f, inner.top + titleH + 6f + i * rowH, inner.right - 6f, inner.top + titleH + 6f + (i + 1) * rowH)
            if (cur == i) UiKit.focus(c, RectF(r.left + 4f, r.top + 3f, r.right - 4f, r.bottom - 3f))
            val on = i == now
            if (on) { dot.color = Theme.gold; c.drawCircle(r.left + 26f, r.centerY(), 8f, dot) }
            val p = UiKit.bodyPaint(minOf(30f, rowH * 0.5f), targetColour(t))
            val words = android.text.TextUtils.ellipsize(Tr.t(targetLabel(t)), android.text.TextPaint(p), r.width() - 70f,
                android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(words, r.left + 50f, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
            pickRows.add(r)
        }
    }

    // ---- the 712 follow-up: the Link picker's touch boxes (set as it draws)
    private var linkBox: RectF? = null
    private val linkTabs = ArrayList<Pair<RectF, ChatLinkPick.Tab>>()
    private val linkRowBoxes = ArrayList<Pair<RectF, Int>>()
    private var linkRowH = 58f
    private var linkDownY = -1f
    private var linkDownTop = 0
    private var linkDragged = false
    /** a gesture that started on the Link button itself: it is the button's (its click closes the picker) */
    private var linkPassing = false

    /** the board's rect in this view's coordinates (the Link picker covers it) */
    private fun boardRect(): RectF {
        boardBox.getDrawingRect(glowRect)
        offsetDescendantRectToMyCoords(boardBox, glowRect)
        return RectF(glowRect).apply { offset(0f, boardBox.translationY) }
    }

    /**
     * The 712 follow-up: THE LINK PICKER over the board (the menu's frame, the chip picker's look): the Quests and Items tabs on top,
     * the open tab's names below (gold box on the cursor's), the buttons' words at the foot. An empty tab says why (no document yet: open
     * Quests / Bags once).
     */
    private fun drawLinkPick(c: Canvas) {
        linkBox = null; linkTabs.clear(); linkRowBoxes.clear()
        if (!linkOpen) return
        val b = boardRect()
        val box = RectF(b.left + 10f, b.top + 6f, b.right - 10f, b.bottom - HOME_CLEAR - 6f)
        if (box.height() < 200f) return
        linkBox = box
        val inner = UiKit.menu(c, box, solid = true)
        // the tabs
        val tabH = 66f
        var x = inner.left + 18f
        for (t in ChatLinkPick.Tab.values()) {
            val on = t == linkCursor.tab
            val p = UiKit.bodyPaint(30f, if (on) Theme.gold else Theme.dim)
            val w = Tr.t(if (t == ChatLinkPick.Tab.QUESTS) "Quests" else "Items")
            val tw = p.measureText(w)
            val r = RectF(x - 10f, inner.top + 4f, x + tw + 10f, inner.top + tabH)
            c.drawText(w, x, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
            if (on) { dot.color = Theme.gold; c.drawRect(x, r.bottom - 8f, x + tw, r.bottom - 4f, dot) }
            linkTabs.add(r to t)
            x += tw + 44f
        }
        UiKit.hints(c, inner.right - 16f, inner.top + tabH / 2f + 2f, "rev_a" to "Link", "rev_b" to "Close")
        UiKit.divider(c, inner.left + 14f, inner.top + tabH, inner.right - 14f, inner.top + tabH)
        // the rows (a tab still empty reads its document again: nothing on it to pick, so nothing can shift)
        for (t in ChatLinkPick.Tab.values()) if (linkSnap[t].isNullOrEmpty()) linkSnap[t] = linkRowsNow(t)
        val rows = linkRows(linkCursor.tab)
        val top = inner.top + tabH + 6f
        val room = inner.bottom - 6f - top
        linkRowH = minOf(60f, maxOf(44f, room / 6f))
        linkVisible = maxOf(1, (room / linkRowH).toInt())
        linkCursor.settle(linkRows(ChatLinkPick.Tab.QUESTS)?.size ?: 0, linkRows(ChatLinkPick.Tab.ITEMS)?.size ?: 0, linkVisible)
        if (rows.isNullOrEmpty()) {
            val p = UiKit.bodyPaint(28f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
            val words = android.text.TextUtils.ellipsize(Tr.t(ChatLinkPick.emptyWords(linkCursor.tab, rows)), android.text.TextPaint(p),
                inner.width() - 40f, android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(words, inner.centerX(), top + room / 2f - (p.ascent() + p.descent()) / 2f, p)
            return
        }
        val first = linkCursor.top
        for (i in first until minOf(rows.size, first + linkVisible)) {
            val y = top + (i - first) * linkRowH
            val r = RectF(inner.left + 6f, y, inner.right - 6f, y + linkRowH)
            if (i == linkCursor.row) UiKit.focus(c, RectF(r.left + 4f, r.top + 3f, r.right - 4f, r.bottom - 3f))
            val p = UiKit.bodyPaint(minOf(30f, linkRowH * 0.5f), Theme.text)
            // the name as the game has it (never translated: the add-on matches it), in the brackets it goes out in
            val words = android.text.TextUtils.ellipsize("[" + rows[i] + "]", android.text.TextPaint(p), r.width() - 40f,
                android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(words, r.left + 22f, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
            linkRowBoxes.add(r to i)
        }
        // more above / below: the small gold arrows at the right edge
        dot.color = Theme.gold
        if (first > 0) c.drawCircle(inner.right - 20f, top + 10f, 6f, dot)
        if (first + linkVisible < rows.size) c.drawCircle(inner.right - 20f, inner.bottom - 14f, 6f, dot)
    }

    /** a finger on the open Link picker: a tab, a row (picked on the lift unless the finger dragged the list), outside = it closes */
    private fun linkTouch(e: MotionEvent): Boolean {
        val box = linkBox ?: return false
        if (e.actionMasked != MotionEvent.ACTION_DOWN && linkPassing) {
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) linkPassing = false
            return false
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                linkPassing = false
                if (!box.contains(e.x, e.y)) {
                    val lb = RectF(); barLink.getDrawingRect(glowRect); offsetDescendantRectToMyCoords(barLink, glowRect); lb.set(glowRect)
                    if (lb.contains(e.x, e.y)) { linkPassing = true; return false }      // the Link button's own click closes it
                    setLinkPick(false); afterAct(); return true
                }
                linkDownY = e.y; linkDownTop = linkCursor.top; linkDragged = false
                linkTabs.firstOrNull { it.first.contains(e.x, e.y) }?.let { linkCursor.tab(it.second); linkDownY = -1f; afterAct() }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (linkDownY < 0f) return true
                val dy = linkDownY - e.y
                if (Math.abs(dy) > 18f) linkDragged = true
                if (linkDragged) {
                    val n = linkRows(linkCursor.tab)?.size ?: 0
                    val want = linkDownTop + (dy / linkRowH).toInt()
                    linkCursor.scroll(want - linkCursor.top, n, linkVisible)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (linkDownY >= 0f && !linkDragged) linkRowBoxes.firstOrNull { it.first.contains(e.x, e.y) }?.let { (_, i) ->
                    linkCursor.touch(i, linkRows(linkCursor.tab)?.size ?: 0)
                    linkPicked(linkCursor.tab, i)
                    afterAct()
                }
                linkDownY = -1f
                return true
            }
            MotionEvent.ACTION_CANCEL -> { linkDownY = -1f; return true }
        }
        return true
    }

    /** one box of the checklist: the game's check box, the word in the type's colour (dimmed when unticked); [dot]: unread waits */
    private fun checkRow(c: Canvas, r: RectF, label: String, colour: Int, on: Boolean, selected: Boolean, dot: Boolean) {
        if (selected) UiKit.focus(c, RectF(r.left + 4f, r.top + 5f, r.right - 4f, r.bottom - 5f))
        val box = minOf(46f, r.height() * 0.62f)
        UiKit.check(c, r.left + 14f + box / 2f, r.centerY(), box, on)
        val x = r.left + 26f + box
        val room = r.right - 14f - x - (if (dot) 22f else 0f)
        val col = if (on) colour else Color.argb(150, Color.red(colour), Color.green(colour), Color.blue(colour))
        val p = UiKit.bodyPaint(minOf(30f, r.height() * 0.42f), col)
        val words = Tr.t(label)
        while (p.measureText(words) > room && p.textSize > 20f) p.textSize -= 1f
        val line = android.text.TextUtils.ellipsize(words, android.text.TextPaint(p), room, android.text.TextUtils.TruncateAt.END).toString()
        c.drawText(line, x, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
        if (dot) { this.dot.color = Theme.gold; c.drawCircle(r.right - 18f, r.centerY(), 7f, this.dot) }
    }

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val noticePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val worldGround = Paint()

    /** chat40: Home's notices over the top of the log, on the log screen only (the input screen's board covers the log) */
    private fun drawWorld(c: Canvas) {
        val w = world
        val on = w != null && w.shows() && board == Board.NONE && inputK < 0.5f && list.visibility == View.VISIBLE
        var h = 0
        if (on) {
            val log = logRect()
            val r = RectF(log.left + 20f, log.top + 8f, log.right - 20f, log.bottom)
            worldGround.color = Theme.ink
            c.save(); c.clipRect(log)
            // the ground first (a line still under them before the log's inset lands), then the notices; their height is that inset
            if (worldInset > 0) c.drawRect(log.left, log.top, log.right, log.top + worldInset, worldGround)
            val used = w!!.draw(c, RectF(r), pad.focus == Focus.Notice, worldBang, this)
            c.restore()
            h = (used + 4f).toInt()
        } else worldBang.setEmpty()
        if (h != worldInset) {
            worldInset = h
            post { list.setPadding(list.paddingLeft, worldInset, list.paddingRight, list.paddingBottom) }
        }
    }

    private fun drawNotice(c: Canvas) {
        if (noticeUntil == 0L || notice.isEmpty()) return
        // the Link picker open: the log is behind the bar and the picker covers the board, so a refusal (a pick that would not fit)
        // shows at the foot of the picker's own frame, where the player is looking
        val log = if (linkOpen) linkBox ?: logRect() else logRect()
        val p = UiKit.bodyPaint(28f, Theme.gold).apply { textAlign = Paint.Align.CENTER }
        val tw = p.measureText(Tr.t(notice))
        val r = RectF(log.centerX() - tw / 2f - 24f, log.bottom - 64f, log.centerX() + tw / 2f + 24f, log.bottom - 14f)
        noticePaint.color = Color.argb(230, 9, 8, 8)
        c.drawRoundRect(r, 10f, 10f, noticePaint)
        c.drawText(Tr.t(notice), r.centerX(), r.centerY() + 10f, p)
    }

    /** where the bar's microphone was drawn (a finger on it = X) */
    private var micHit: RectF? = null

    /** a finger on the menu or a view's action; anywhere else with the menu open closes it */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        // chat40: a touch that starts on the world-refresh "!" is its press (the game's Refresh now), with a little slack round it
        if (e.actionMasked == MotionEvent.ACTION_DOWN) onWorldBang = !worldBang.isEmpty && world?.live() == true &&
            RectF(worldBang).apply { inset(-10f, -10f) }.contains(e.x, e.y)
        if (onWorldBang) {
            if (e.actionMasked == MotionEvent.ACTION_UP) { onWorldBang = false; world?.go() }
            if (e.actionMasked == MotionEvent.ACTION_CANCEL) onWorldBang = false
            return true
        }
        if (e.actionMasked == MotionEvent.ACTION_DOWN && board == Board.NONE && micHit?.contains(e.x, e.y) == true) { startVoice(); return true }
        if (linkOpen && linkTouch(e)) return true                       // the 712 follow-up: the Link picker over the board
        if (viewScroll.touch(e)) { invalidate(); return true }         // feat/tooltip-scroll: a finger drags a capped link view
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            menuBox?.let { box ->
                val i = menuRows.indexOfFirst { it.contains(e.x, e.y) }
                // a finger on a box ticks it; the list stays open (a finger outside it closes it)
                if (i >= 0) { pad.focus = Focus.Menu(i); toggleBox(i); afterAct(); return true }
                if (!box.contains(e.x, e.y) && !head.funnelHit(e.x, e.y - head.top)) { setMenu(false); afterAct(); return true }
                if (box.contains(e.x, e.y)) return true
            }
            pickerBox?.let { box ->
                val i = pickRows.indexOfFirst { it.contains(e.x, e.y) }
                if (i >= 0) { chooseTarget(i); setPicker(false); pad.focus = Focus.Chip; afterAct(); return true }
                if (box.contains(e.x, e.y)) return true
                if (!chipRect().contains(e.x, e.y)) { setPicker(false); afterAct(); return true }
            }
            whisperCell?.let { if (it.contains(e.x, e.y)) { (pad.focus as? Focus.Link)?.let { f -> viewAction(f.k) }; return true } }
            viewBox?.let { if (it.contains(e.x, e.y)) return true }
        }
        return super.dispatchTouchEvent(e)
    }

    // ---------------------------------------------------------------- the parts drawn by hand

    /**
     * THE TYPE ROW AT THE TOP (the user, b119: "I want the L and R chat tabs to be at the top, and I don't want them to cycle,
     * they should be in static positions"; UI Art's ChatTabsSample): every type in its own place as the game's hanging tabs, the
     * chosen one raised in its channel's colour, the others at 170 alpha of theirs, one the player cannot use greyed in place; the
     * gaps and the LB / RB glyphs round the chosen tab (UiKit.TabGaps; no L at the first usable type, no R at the last). At the
     * right end Select's (View) glyph and the Map room's funnel (the filter menu); a dot when unread waits behind it.
     */
    private inner class Head(context: Context) : View(context) {
        var onFunnel: () -> Unit = {}
        private val funnel = RectF()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val gaps = UiKit.TabGaps(vertical = false)
        private var boxes: List<RectF> = emptyList()
        private var keys: List<String> = emptyList()
        /** 0: the log screen's row; 1: the input screen's (104 px tabs, the full width, no Start / funnel: the user, b121) */
        var k = 0f

        /** the funnel (the checklist) is the All tab's only (the owner: "The chat filter should only show in the all tab") */
        fun funnelHit(x: Float, y: Float) = k < 0.5f && tabNow().filters &&
            RectF(funnel.left - 60f, 0f, width.toFloat(), height.toFloat()).contains(x, y)

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked != MotionEvent.ACTION_DOWN) return true
            if (funnelHit(e.x, e.y)) { onFunnel(); afterAct(); return true }
            val i = boxes.indexOfFirst { it.contains(e.x, e.y) }
            if (i >= 0) { openTab(keys[i]); afterAct() }
            return true
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            fill.color = Theme.panel
            c.drawRect(0f, 0f, w, height.toFloat(), fill)
            val all = kinds()
            val sel = all.indexOfFirst { it.key == tabId }.let { if (it < 0) 0 else it }
            // issue 693: a row too narrow for every tab keeps All and the chosen one (ChatTabs.window), the chosen one's neighbours after
            val right = w - lerp(TABS_RIGHT, 16f, k)
            val fit = ((right - TAB_LEFT - 120f) / TAB_MIN_W).toInt().coerceAtLeast(2)
            val idx = ChatTabs.window(all.size, sel, fit)
            val ks = idx.map { all[it] }
            keys = ks.map { it.key }
            val chosen = idx.indexOf(sel).coerceAtLeast(0)
            boxes = gaps.row(ks.size, TAB_LEFT, right, lerp(14f, 12f, k), lerp(70f, 104f, k), lerp(TAB_W, 200f, k), chosen, this)
            // ONE SIZE FOR THE ROW'S WORDS (UI Art, measured on the Thor: "General", "Defense", "Services" ran past their tabs while
            // only "TradeLocal" shrank): the hanging tab's art is ~35 px narrower than its box, so a word must fit the ART; every
            // label drops to the size where the longest fits (the chosen one too); a whisper's name is
            // left out of the rule and cut instead (one long name must not shrink the whole row)
            val fitW = (boxes.minOfOrNull { it.width() } ?: 0f) - 44f
            val probe = UiKit.bodyPaint(lerp(26f, 31f, this@Head.k), Color.WHITE)
            val rowLabels = ks.filter { !it.key.startsWith("WHISPER:") }.map { Tr.t(it.label) }
            while (rowLabels.any { probe.measureText(it) > fitW } && probe.textSize > 18f) probe.textSize -= 1f
            val rowSize = probe.textSize
            for ((i, k) in ks.withIndex()) {
                UiKit.tab(c, boxes[i], "", i == chosen, onTop = false)
                val col = when {
                    i == chosen -> k.colour
                    else -> Color.argb(170, Color.red(k.colour), Color.green(k.colour), Color.blue(k.colour))
                }
                // the chosen one at the SAME size (UI Art: the kit's tabs do; the lit tab, its gaps and the arrows mark it, and a
                // label that grows and shrinks as the choice moves jumps most in a crowded row)
                val p = UiKit.bodyPaint(rowSize, col).apply { textAlign = Paint.Align.CENTER }
                val label = android.text.TextUtils.ellipsize(Tr.t(k.label), android.text.TextPaint(p), fitW,
                    android.text.TextUtils.TruncateAt.END).toString()
                c.drawText(label, boxes[i].centerX(), boxes[i].centerY() + 10f, p)
                // unread for the player waits on this tab
                if (k.key in tabUnread && i != chosen) { fill.color = Theme.gold; c.drawCircle(boxes[i].right - 22f, boxes[i].top + 14f, 7f, fill) }
            }
            val canL = sel > 0
            val canR = sel < all.size - 1
            // THE GOLD ARROWS where the D-pad changes the type (the user: "im missing the gold arrows instead of L and R on the chat
            // tabs ... there are no obvious uses for Left and right D-pad when entering the room until selecting someones chat"):
            // the Controller room's arrows (no words) beside the chosen tab. Where left / right do something else (a selected line's
            // links, the input screen's keys and tiles) NOTHING: the user's tab ruling (10-07) took the L / R glyphs off tab rows,
            // LB / RB still work unlabelled as in every room, and the arrows coming back are the cue (UI Art)
            if (typeOnDpad()) UiKit.moveArrows(c, boxes[chosen], left = canL, right = canR, words = false)
            // L and R on the row's outsides, always (the user, 15 Oct: every tabbed room; it replaces 10-07's "no glyphs on tab rows")
            gaps.badges(c)
            // Select's glyph and the funnel: the log screen's only (no filters on the input screen: the user, b121); they fade with the move
            funnel.set(w - 84f, 18f, w - 22f, 80f)
            val fa = if (tabNow().filters) ((1f - k) * 255).toInt() else 0      // the checklist: the All tab's only
            if (fa > 0) {
                val layer = c.saveLayerAlpha(funnel.left - 60f, 0f, w, height.toFloat(), fa)
                UiKit.tex(if (menuOpen) "map_filter_btn_down" else "map_filter_btn")?.let { c.drawBitmap(it, null, funnel, bmp) }
                UiKit.pad(c, Glyphs.select(), funnel.left - 28f, funnel.centerY(), 44f)
                if (unread.isNotEmpty()) { fill.color = Theme.gold; c.drawCircle(funnel.right - 6f, funnel.top + 8f, 7f, fill) }
                c.restoreToCount(layer)
            }
        }
    }

    /**
     * ISSUE 693'S CHIP, left of the message bar (the owner: "a button to the left of the message bar that indicates where I am currently
     * typing to that can be changed if I don't have a tab selected"): where the message goes now, in its chat colour, on the keyboard's
     * dark key. On the All tab it is pressed (a finger, or A with the cursor on it) to open its picker, the small gold arrow says so; on
     * any other tab it is dimmed and inert (the tab is where it goes).
     */
    private inner class Chip(context: Context) : View(context) {
        private val arrow = Path()

        private fun words(): String = Tr.t(targetLabel(targetNow()))

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val p = UiKit.bodyPaint(CHIP_TEXT, Color.WHITE)
            val w = (p.measureText(words()) + 40f + (if (tabNow().chipPressable) 30f else 0f)).toInt().coerceIn(CHIP_MIN, CHIP_MAX)
            setMeasuredDimension(w, MeasureSpec.getSize(hSpec))
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!tabNow().chipPressable) return false
            if (e.actionMasked == MotionEvent.ACTION_UP) { pad.focus = Focus.Chip; setPicker(!pickerOpen); afterAct() }
            return true
        }

        override fun onDraw(c: Canvas) {
            val live = tabNow().chipPressable
            val r = RectF(8f, 8f, width - 8f, height - 8f)
            val layer = if (live) -1 else c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), 120)
            UiKit.keyCap(c, r, "", ChatKeyboard.LOOK, mod = true, on = pickerOpen)
            val t = targetNow()
            val p = UiKit.bodyPaint(CHIP_TEXT, targetColour(t)).apply { textAlign = Paint.Align.CENTER }
            val room = r.width() - 24f - (if (live) 26f else 0f)
            val line = android.text.TextUtils.ellipsize(words(), android.text.TextPaint(p), room, android.text.TextUtils.TruncateAt.END).toString()
            val cx = r.left + 12f + room / 2f
            c.drawText(line, cx, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
            if (live) {
                // the gold arrow: it opens (up, as the picker opens above it)
                val ax = r.right - 22f; val ay = r.centerY()
                arrow.reset(); arrow.moveTo(ax - 8f, ay + 4f); arrow.lineTo(ax + 8f, ay + 4f); arrow.lineTo(ax, ay - 6f); arrow.close()
                dot.color = Theme.gold; c.drawPath(arrow, dot)
            }
            if (layer >= 0) c.restoreToCount(layer)
            if (pad.focus == Focus.Chip && !morphOn) UiKit.focus(c, RectF(r.left + 2f, r.top + 2f, r.right - 2f, r.bottom - 2f))
        }
    }

    /**
     * QUICK CHAT: the board's first page: the 11 phrases as keys (the keyboard's own caps); A or a finger PUTS ONE IN THE BAR (the
     * user, 2026-11-16: "after selecting the option I get surprised by it auto sending") and the bar's Send sends it; the bottom-right
     * key opens the keyboard (the user: "make the keyboard one of the buttons in the bottom right (replace Inviting)"), the X glyph on
     * it as X does the same. Putting a phrase in the bar waits for nobody (as typing does): the tiles are never faint, the Send is.
     */
    private inner class QuickTiles(context: Context) : View(context) {
        var onTile: (Int) -> Unit = {}
        private val tiles = ArrayList<RectF>()

        /** the board's height at rest (the room's): drawn at it while it slides, so the tiles come up whole */
        var fillHeight = 0
            set(v) { if (field != v) { field = v; invalidate() } }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                val t = tiles.indexOfFirst { it.contains(e.x, e.y) }
                if (t >= 0) onTile(t)
            }
            return true
        }

        override fun onDraw(c: Canvas) {
            tiles.clear()
            val r = RectF(10f, 0f, width - 10f, (if (fillHeight > 0) fillHeight else height) - 8f)
            val cols = 3; val gap = 12f
            val kw = (r.width() - gap * (cols - 1)) / cols
            val rows = (ChatLinks.TILES + cols - 1) / cols
            val kh = (r.height() - gap * (rows - 1)) / rows
            for (i in 0 until ChatLinks.TILES) {
                val col = i % cols; val row = i / cols
                val k = RectF(r.left + col * (kw + gap), r.top + row * (kh + gap), r.left + col * (kw + gap) + kw, r.top + row * (kh + gap) + kh)
                // never faint: a phrase goes into the bar whether the game can take it now or not (the bar's Send is faint then)
                if (i == ChatLinks.KEYBOARD_TILE) UiKit.keyCap(c, k, "Keyboard", 1, mod = true, glyph = "rev_x")
                else UiKit.keyCap(c, k, ChatLinks.PRESETS[i], 1)
                if ((pad.focus as? Focus.Quick)?.t == i) UiKit.focus(c, k)
                tiles.add(k)
            }
        }
    }

    /**
     * THE BAR'S SEND while quick chat is up (the user, 2026-11-16: "I think we need to add a send button to that menu to the right of the
     * message bar"): the keyboard's own Send key (its Start glyph: Start sends here too), faint while there is nothing to send or the
     * game cannot take it; the gold box when the cursor is on it.
     */
    private inner class BarSend(context: Context) : View(context) {
        override fun onDraw(c: Canvas) {
            // the key 10 px inside the view: the gold box's edge stands 5 px out with an 8 px stroke, and a view draws only inside itself
            val r = RectF(10f, 10f, width - 10f, height - 10f)
            val can = sendEnabled && typed.isNotBlank()
            val layer = if (can) -1 else c.saveLayerAlpha(r.left, r.top, r.right, r.bottom, 110)
            UiKit.keyCap(c, r, "Send", ChatKeyboard.LOOK, mod = true, glyph = Glyphs.start(), icon = "enter")
            if (layer >= 0) c.restoreToCount(layer)
            if (pad.focus == Focus.Send && !morphOn) UiKit.focus(c, r)
        }
    }

    /**
     * THE 712 FOLLOW-UP'S LINK BUTTON at the bar's right end on the input screen (the user's pick 12-18: "Link button in the chat room"):
     * the keyboard's dark key with Select's glyph (Select opens it on either board); pressed in while the picker is open, the gold box
     * when the cursor is on it (beside quick chat's Send).
     */
    private inner class BarLink(context: Context) : View(context) {
        override fun onDraw(c: Canvas) {
            val r = RectF(10f, 10f, width - 10f, height - 10f)
            UiKit.keyCap(c, r, "Link", ChatKeyboard.LOOK, mod = true, on = linkOpen, glyph = Glyphs.select())
            if (pad.focus == Focus.LinkBtn && !morphOn) UiKit.focus(c, r)
        }
    }

    private companion object {

        const val KEEP = 500

        /** letters still on their way when the room is left: less than this lands in front of the controller's release, more stays here */
        const val LEAVE_MS = 700L
        /** Chat.lua's word for "nobody holds the chat" (notOpen) */
        const val NOT_OPEN = "the chat is not open"
        /** the bar emptied while the message was on its way */
        const val CALLED_BACK = "Not sent: the text was deleted"

        /** issue 693's chip: its words' size and its width's bounds */
        const val CHIP_TEXT = 26f
        const val CHIP_MIN = 120
        const val CHIP_MAX = 300

        /** the boxes whose lines earn the funnel's dot when they arrive unseen: whispers and group chat */
        val ALERT = setOf("whisper", "party", "raid", "guild", "officer")

        val CHANNEL_COLOUR: Map<String, Int> = mapOf(
            "say" to Color.parseColor("#FFFFFF"),
            "yell" to Color.parseColor("#FF4040"),
            "party" to Color.parseColor("#AAABFE"),
            "raid" to Color.parseColor("#FF7F00"),
            "guild" to Color.parseColor("#40FF40"),
            "officer" to Color.parseColor("#40C040"),
            "whisper" to Color.parseColor("#FF80FF"),
            "emote" to Color.parseColor("#FF8040"),
            "npc" to Color.parseColor("#FFFF9F"),
            // the game's ChatTypeInfo (UI Art): loot a darker green than an uncommon item, so a green link stands out of it
            "loot" to Color.parseColor("#00AA00"),
            "money" to Color.parseColor("#FFFF00"),
            "currency" to Color.parseColor("#00AA00"),
            "system" to Color.parseColor("#FFFF00"),
            "info" to Color.parseColor("#FFFF00"),
            "error" to Color.parseColor("#FF5050"),
            // Chat.lua chat37's own kinds, in the game's ChatTypeInfo colours (COMBAT_XP_GAIN, COMBAT_HONOR_GAIN,
            // COMBAT_FACTION_CHANGE, SKILL: the game's chat-cache COLORS)
            "xp" to Color.parseColor("#6F6FFF"),
            "honor" to Color.parseColor("#E0CA0A"),
            "rep" to Color.parseColor("#8080FF"),
            "skill" to Color.parseColor("#5555FF"),
        )
        val GROUP_TAG: Map<String, String> = mapOf("party" to "Party", "raid" to "Raid", "guild" to "Guild", "officer" to "Officer")

        val NUMBERED: Map<Int, Int> = mapOf(
            1 to Color.parseColor("#FFC0C0"),   // General
            2 to Color.parseColor("#F5A97A"),   // Trade
            3 to Color.parseColor("#B6D7A8"),   // LocalDefense
            4 to Color.parseColor("#9FC5E8"),   // LookingForGroup
            5 to Color.parseColor("#D5A6BD"),
        )
    }
}

// ---------------------------------------------------------------- drawn parts

private enum class Glyph { DOWN }

/** simple stroke glyphs on a 24-unit grid, the same hand as the strip's */
private fun glyph(c: Canvas, g: Glyph, cx: Float, cy: Float, size: Float, p: Paint) {
    val s = size / 24f
    fun x(v: Float) = cx + (v - 12f) * s
    fun y(v: Float) = cy + (v - 12f) * s
    val path = Path()
    when (g) {
        Glyph.DOWN -> {
            path.moveTo(x(12f), y(4.5f)); path.lineTo(x(12f), y(19f))
            path.moveTo(x(5.5f), y(12.5f)); path.lineTo(x(12f), y(19f)); path.lineTo(x(18.5f), y(12.5f))
        }
    }
    c.drawPath(path, p)
}

/** A button drawn as a glyph (the log's "newest" arrow). */
private class GlyphButton(context: Context, private val g: Glyph, private val text: String) : View(context) {
    var dim = false
        set(v) { field = v; invalidate() }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension(resolveSize(TOUCH, wSpec), resolveSize(TOUCH, hSpec))
    }

    override fun onDraw(c: Canvas) {
        if (UiKit.ready()) {
            val st = if (dim) UiKit.Button.DISABLED else UiKit.Button.UP
            UiKit.arrow(c, "down", width / 2f, height / 2f, minOf(width, height) + 10f, st)
            return
        }
        val box = RectF(1f, 1f, width - 1f, height - 1f)
        val r = height / 2f
        fill.color = Theme.raised
        c.drawRoundRect(box, r, r, fill)
        stroke.color = if (dim) Theme.bronzeDim else Theme.bronze
        stroke.strokeWidth = 1.6f
        c.drawRoundRect(box, r, r, stroke)
        stroke.color = if (dim) Theme.dim else Theme.gold
        stroke.strokeWidth = 2.8f
        glyph(c, g, width / 2f, height / 2f, 42f, stroke)
    }
}
