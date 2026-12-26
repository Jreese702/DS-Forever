package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.jrees.wowcompanion.SocialModel.Act
import com.jrees.wowcompanion.SocialModel.Row
import com.jrees.wowcompanion.SocialModel.Tab
import org.json.JSONObject

/**
 * THE SOCIAL ROOM (social session), drawn to UI Art's SPEC (`wow-companion-design/social/SPEC.md`) with kit calls only.
 * The user's picks (2026-09-28): ONE room; its pages as pictures down the right edge (Friends, Guild, Raid);
 * select a player, then ONE action (Whisper) and More (the game's player menu over the right-hand pane,
 * what cannot be undone red and asked first, naming the player); a raid of forty as eight groups of five, the leader
 * drags a member to another group. B that leaves the room goes HOME (user, 23:12).
 * No Who page (the user's answer 2026-09-30: "Only in Group Finder, like the game"): Who is the Group Finder room's tab 3.
 *
 * The data is [SocialModel] (the addon's `social` documents). Every game action is ONE tap on the shared pad, planned by
 * the model: a page touch = a view tap, a line touch = a pick tap (neither is a game action), an action = one act tap,
 * sent only when the addon's pick names the chosen player. When the pick has gone stale, the one touch sends a fresh pick
 * first and the act as soon as the addon names the player (the pick is no game action: the lock's "pick before the act").
 */
class SocialView(context: Context) : View(context), BLeadsHome, RoomKeep {

    val model = SocialModel()

    /** BottomSync round 2 (RoomKeep): the page (and the Ignore list) and each list's scroll, for a host made again */
    override fun keepUi(): Map<String, String> = buildMap {
        put("page", page.name)
        sub?.let { put("sub", it.name) }
        if (sub == Tab.IGNORE) put("ignore", "1")
        for ((k, v) in scroll) put("scroll.$k", v.toString())
        for ((k, v) in showOf) put("show.$k", v.name)
        for ((k, v) in sortOf) put("sort.$k", v.name)
    }
    /** that page again (its view tap: no game action - the add-on lists its rows), the scrolls laid back */
    override fun restoreUi(k: Map<String, String>) {
        val p = k["page"]?.let { n -> Page.values().firstOrNull { it.name == n } } ?: return
        goTo(p)
        val keptSub = k["sub"]?.let { n -> SUBS.firstOrNull { it.name == n } } ?: if (k["ignore"] == "1") Tab.IGNORE else null
        if (keptSub != null && page == Page.FRIENDS && sub == null && subShown(keptSub)) { sub = keptSub; chosen.remove(keptSub); sendView() }
        for ((key, v) in k) if (key.startsWith("scroll.")) v.toFloatOrNull()?.let { scroll[key.removePrefix("scroll.")] = it }
        for ((key, v) in k) if (key.startsWith("show.")) Show.values().firstOrNull { it.name == v }?.let { showOf[key.removePrefix("show.")] = it }
        for ((key, v) in k) if (key.startsWith("sort.")) Sort.values().firstOrNull { it.name == v }?.let { sortOf[key.removePrefix("sort.")] = it }
        if (!menuOpen && confirm == null) focus = Fk.Tab(page.ordinal)
        invalidate()
    }
    /** B that leaves the room, and the page's own way out: the activity shows Home */
    var onLeave: () -> Unit = {}
    /** Whisper: the Chat room with the name ready (the chat session's `whisperTo`); nothing is sent to the game */
    var onWhisper: (String) -> Unit = {}
    /** the chat session's `ChatNames.canWhisper`: a name typed chat cannot spell is not offered */
    var canWhisper: (String) -> Boolean = { true }

    private enum class Page(val tex: String) { FRIENDS("tab_friends"), GUILD("tab_guild"), RAID("tab_raid") }

    private var page = Page.FRIENDS
    /** the Friends page's sub-view opened from its header (the Ignore list; so16: Friend Requests, Recent Allies), else null */
    private var sub: Tab? = null
    /** the chosen player of each list, by the name the row shows (rows re-order; names do not) */
    private val chosen = HashMap<Tab, String>()
    private var menuOpen = false
    private var confirm: Act? = null
    private var confirmLabel: String? = null      // the confirmed row's id (Row.id: its label, or a request's row number)
    private val scroll = HashMap<String, Float>()
    private val content = HashMap<String, Float>()
    /** each list's visible height (its scroll stops at content - this: the Guild list starts lower than the Friends list) */
    private val viewH = HashMap<String, Float>()

    // THE FRIENDS SCREENS (2026-12-11, the user: "Make the friends screens better now. Also it doesnt even show my full friend or guild
    // list"; their picks: look like the game's window, easier to find people, bigger rows and less clutter, a friend card). The Friends and
    // Guild lists come in the game's two groups, Online and Offline, each with its count; Show (All / Online) and Sort (the game's own
    // order, Name, Level, Zone; the guild also Rank) per list, kept with the room
    private enum class Show(val word: String) { ALL("All"), ONLINE("Online") }
    private enum class Sort(val word: String) { STATUS("Default"), NAME("Name"), LEVEL("Level"), ZONE("Zone"), RANK("Rank") }
    private val showOf = HashMap<String, Show>()
    private val sortOf = HashMap<String, Sort>()
    /** the lines of the list on screen, top to bottom, by id: the controller's Up / Down walk it (rows off screen too) */
    private var listOrder: List<String> = emptyList()
    /** so17: the last slide of the add-on's pick window asked for (list, window, way): asked once until the window moves */
    private var lastSlide: String? = null

    /** an action waiting for its pick's reply: sent the moment the addon names the player (or dropped after 4 s) */
    private data class Pending(val act: Act, val label: String, val tab: Tab, val at: Long)
    private var pending: Pending? = null
    private var lastPickKey: String? = null

    // ---------------------------------------------------------------- the addon's documents

    /** a `social` or `socialack` document (MainActivity routes them here) */
    fun onDoc(msg: JSONObject) {
        val now = System.currentTimeMillis()
        if (!model.apply(msg, now)) return
        maybeOpen()
        runPending(now)
        syncPick()
        invalidate()
    }

    /** the room came on the screen: make the addon show this page's list (its rows then carry their pad columns). The cursor
     *  starts ON the page's selected tab (the user's LATER item 19: "something already highlighted because its selected ... a
     *  really great natural starting point for the cursor") */
    fun onShown() {
        sendView()
        openWanted = false                                 // a new visit: the next "can open" asks for the window
        sentBHome = null                                   // the first draw tells the addon where B leads now
        if (!menuOpen && confirm == null) focus = Fk.Tab(page.ordinal)
        invalidate()
    }

    /** the GAME opened its own window: show that page, the cursor on its tab */
    fun openPage(t: Tab) {
        closeOverlays()
        goTo(when (t) { Tab.GUILD -> Page.GUILD; Tab.RAID -> Page.RAID; else -> Page.FRIENDS })
        focus = Fk.Tab(page.ordinal)
        invalidate()
    }

    private fun send(t: SocialModel.Tap?): Boolean = t != null && TapBridge.tap(context, model.pad, t.row, t.col)

    /**
     * Home's self-heal (one rule for every room, tracking's yes under the user's delegation, 2026-09-30): the addon's `free` tap,
     * whatever this view believes. It is NO game action: Social.lua gives the shared controller capture back (the capture refuses
     * quietly when Social is not the holder) and stops asking for it again; no game window is opened or closed, nothing is pressed.
     * Home calls it when a CURRENT interact document names the holder "social" while the room is not on screen. True when a tap
     * went out; one log line either way.
     */
    fun freeAgain(): Boolean {
        val t = model.freeTap()
        val sent = send(t)
        Log.i(TAG, "free again: ${if (sent) "sent" else if (t == null) "not sent (no free code yet)" else "not sent"}")
        return sent
    }

    private fun listTab(): Tab = when (page) {
        Page.FRIENDS -> sub ?: Tab.FRIENDS
        Page.GUILD -> Tab.GUILD; Page.RAID -> Tab.RAID
    }

    private var lastView: Pair<Tab, Long>? = null
    /** the view tap for this page's list (no game action), not twice for the same list inside 2 s (the reply is on its way) */
    private fun sendView() {
        val t = listTab(); val now = System.currentTimeMillis()
        val lv = lastView
        if (lv != null && lv.first == t && now - lv.second < 2000) return
        if (send(model.tabTap(t))) lastView = t to now
    }

    private fun goTo(p: Page) {
        if (p == page && sub == null) return
        page = p; sub = null; lastSlide = null
        chosen.remove(listTab())                        // a page just opened chooses nobody (SPEC 5)
        focus = Fk.Tab(p.ordinal)                       // the cursor rests on the page's tab (LATER item 19)
        sendView()
        invalidate()
    }

    private fun chosenRow(): Row? {
        val t = listTab()
        val name = chosen[t] ?: return null
        return model.rows(t).firstOrNull { it.id == name }
    }

    private fun choose(r: Row) {
        chosen[r.tab] = r.id
        syncPick()
        invalidate()
    }

    /** the chosen line gets its pick tap once its list is the addon's shown one (no game action), once per choice */
    private fun syncPick() {
        val r = chosenRow() ?: return
        if (model.shown != r.tab) return
        if (r.slot == null) { slide(r); return }
        val key = "${r.tab}:${r.id}:${r.label}:${r.slot}"      // the label too: an ally whose name gained its realm is picked anew
        if (key == lastPickKey || model.pickMatches(r, Act.INVITE, System.currentTimeMillis())) return
        if (send(model.selectTap(r))) lastPickKey = key
    }

    /**
     * so17: the chosen player is past the add-on's 40 pick slots (a long guild or friends list): ONE slide tap (no game action) moves
     * the window 20 rows their way; the list comes back with new slots and the next document picks them (or slides again). Asked once
     * per window and way, so a window that cannot move further is not asked again.
     */
    private fun slide(r: Row) {
        val down = model.slideToward(r) ?: return
        val key = "${r.tab}:${model.slotBase(r.tab)}:$down"
        if (key == lastSlide) return
        if (send(model.slideTap(down))) {
            lastSlide = key
            pending = pending?.copy(at = System.currentTimeMillis())          // the action waiting for the pick waits for the slide too
        }
    }

    private fun runPending(now: Long) {
        val p = pending ?: return
        if (now - p.at > 4000) { pending = null; return }
        val r = model.rows(p.tab).firstOrNull { it.id == p.label } ?: return
        if (model.pickMatches(r, p.act, now)) { pending = null; send(model.actTapUnchecked(p.act)) }
    }

    /** ONE game action on the chosen player (or the Chat room for Whisper) */
    private fun perform(act: Act, r: Row) {
        val now = System.currentTimeMillis()
        if (act == Act.WHISPER) { r.tell?.let { if (canWhisper(it)) onWhisper(it) }; return }
        if (act.confirm && confirm == null) {
            confirm = act; confirmLabel = r.id; menuOpen = false
            if (!act.onRoom && !model.pickMatches(r, act, now)) { lastPickKey = null; if (!send(model.selectTap(r))) syncPick() }
            focus = Fk.Yes
            invalidate(); return
        }
        confirm = null
        // a confirmed ROOM action (Leave Group): the one tap, no pick
        if (act.onRoom) { send(model.actionTap(null, act, now)); menuOpen = false; invalidate(); return }
        if (model.pickMatches(r, act, now)) send(model.actionTap(r, act, now))
        else if (send(model.selectTap(r))) pending = Pending(act, r.id, r.tab, now)
        else if (model.slideToward(r) != null) { pending = Pending(act, r.id, r.tab, now); syncPick() }
        menuOpen = false
        invalidate()
    }

    private fun roomAction(act: Act) { send(model.actionTap(null, act, System.currentTimeMillis())) }

    private fun closeOverlays() {
        menuOpen = false; confirm = null; confirmLabel = null
    }

    // ---------------------------------------------------------------- words

    private fun className(file: String?): String = when (file) {
        null -> ""
        "DEATHKNIGHT" -> "Death Knight"; "DEMONHUNTER" -> "Demon Hunter"
        else -> file.lowercase().replaceFirstChar { it.uppercase() }
    }

    private fun ago(hours: Int): String = when {
        hours < 1 -> "less than an hour ago"
        hours < 24 -> if (hours == 1) "1 hour ago" else "$hours hours ago"
        hours < 24 * 30 -> (hours / 24).let { if (it == 1) "1 day ago" else "$it days ago" }
        else -> (hours / (24 * 30)).let { if (it == 1) "1 month ago" else "$it months ago" }
    }

    private fun lastOnline(r: Row): String? {
        val t = r.lastOnline ?: return r.hoursAgo?.let { ago(it) }
        if (t <= 0) return null
        return ago(((System.currentTimeMillis() / 1000 - t) / 3600).toInt().coerceAtLeast(0))
    }

    private fun gameName(g: String?): String? = when (g) {
        null, "", "WoW" -> null
        "BSAp", "App" -> "the Battle.net app"
        else -> g
    }

    private fun status(r: Row): String = when {
        !r.online -> "offline"; r.unsure -> ""; r.dnd -> "dnd"; r.afk -> "away"; else -> "online"
    }

    private fun nameColour(r: Row): Int = when {
        r.bnTag != null || r.tab == Tab.REQUESTS -> Theme.battleNet
        !r.online -> Theme.offline
        else -> Theme.classColourOf(r.cls)
    }

    private fun line2(r: Row): String = when (r.tab) {
        Tab.FRIENDS -> when {
            !r.online -> lastOnline(r)?.let { "Last online $it" } ?: "Offline"
            r.bnTag != null -> gameName(r.game)?.let { g -> listOfNotNull(r.actName?.substringBefore('-'), g).joinToString("   ") }
                ?: listOfNotNull(r.actName?.substringBefore('-'), r.level?.let { "Level $it" }, r.zone).joinToString("   ")
            else -> listOfNotNull(r.level?.let { "Level $it" }, r.zone).joinToString("   ")
        }
        Tab.GUILD -> if (r.online) listOfNotNull(r.level?.let { "Level $it" }, r.zone).joinToString("   ")
            else listOfNotNull(r.level?.let { "Level $it" }, r.hoursAgo?.let { "last online " + ago(it) }).joinToString("   ")
        Tab.RAID -> listOfNotNull(levelClassNoRace(r), r.zone).joinToString("   ")
        Tab.IGNORE -> ""
        Tab.REQUESTS -> listOfNotNull(r.days?.let { daysAgo(it) }, r.note).joinToString("   ")
        Tab.ALLIES -> listOfNotNull(levelClassNoRace(r), (if (r.online) r.zone else null) ?: r.hoursAgo?.let { ago(it) }).joinToString("   ")
    }

    private fun daysAgo(d: Int): String = when { d <= 0 -> "Today"; d == 1 -> "1 day ago"; else -> "$d days ago" }

    private fun levelClassNoRace(r: Row): String? =
        listOfNotNull(r.level?.let { "Level $it" }, r.cls?.let { className(it) }).joinToString(" ").takeIf { it.isNotEmpty() }

    /** SPEC 5: the chosen player's rows, only those the feed can deliver */
    private fun details(r: Row): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        fun add(l: String, v: String?) { if (!v.isNullOrEmpty()) out += l to v }
        val lc = listOfNotNull(r.level?.toString(), r.cls?.let { className(it) }).joinToString(" ")
        when (r.tab) {
            Tab.FRIENDS -> if (r.bnTag != null) {
                add("Character", r.actName?.substringBefore('-')); add("Level", lc.takeIf { r.online })
                add("Zone", if (r.online) (r.zone ?: gameName(r.game)) else null); add("Game", if (r.online) gameName(r.game) ?: "World of Warcraft" else null)
                add("Note", r.note); add("Last online", if (!r.online) lastOnline(r) else null)
            } else { add("Level", lc); add("Zone", if (r.online) r.zone else null); add("Note", r.note) }
            Tab.GUILD -> { add("Level", lc); add("Zone", if (r.online) r.zone else null); add("Rank", r.rankName); add("Note", r.note)
                add("Officer", r.officerNote); add("Last online", if (!r.online) lastOnline(r) else null) }
            Tab.RAID -> { add("Level", lc); add("Race", r.race); add("Zone", r.zone)
                add("Role", when (r.role) { "TANK" -> "Tank"; "HEALER" -> "Healer"; "DAMAGER" -> "Damage"; else -> null })
                add("Guild", r.guild); add("Pet", r.pet?.ifEmpty { "Yes" }) }
            Tab.IGNORE -> {}
            Tab.REQUESTS -> { add("Sent", r.days?.let { daysAgo(it) }); add("Note", r.note) }
            Tab.ALLIES -> { add("Level", lc); add("Zone", if (r.online) r.zone else null); add("Activity", r.what)
                add("Last met", r.hoursAgo?.let { ago(it) }); add("Pinned", if (r.pinned) "Yes" else null); add("Note", r.note) }
        }
        return out
    }

    /** the ONE action: Whisper (Unignore on the ignore list), DISABLED when it cannot be done */
    private fun oneAction(r: Row): Pair<Act, Boolean> {
        val act = when (r.tab) { Tab.IGNORE -> Act.UNIGNORE; Tab.REQUESTS -> Act.ACCEPT; else -> Act.WHISPER }
        val allowed = act in model.actions(r) && (act != Act.WHISPER || r.tell?.let(canWhisper) == true)
        return act to allowed
    }

    private fun confirmText(act: Act, name: String): String = when (act) {
        Act.UNFRIEND -> "Remove $name from your friends list?"
        Act.IGNORE -> "Ignore $name?"
        Act.GUILD_REMOVE -> "Remove $name from the guild?"
        Act.LEADER -> "Make $name the group leader?"
        Act.UNINVITE -> "Remove $name from the group?"
        Act.LEAVE -> "Leave the group?"
        Act.DECLINE -> "Decline this friend request?"
        else -> "${act.word} $name?"
    }

    // ---------------------------------------------------------------- the controller's targets and the touch targets

    private sealed class Fk {
        data class Line(val label: String) : Fk()
        object More : Fk(); object Action : Fk(); object IgnoreBtn : Fk(); object Convert : Fk()
        object ReqBtn : Fk(); object AlliesBtn : Fk()
        object ShowBtn : Fk(); object SortBtn : Fk(); object InviteBtn : Fk(); object RemoveBtn : Fk()
        data class Tab(val i: Int) : Fk()
        data class MenuRow(val i: Int) : Fk()
        object Yes : Fk(); object No : Fk()
    }

    private class Nav(val key: Fk, val r: RectF, val act: () -> Unit)
    private val nav = ArrayList<Nav>()
    private val hits = ArrayList<Nav>()
    private var focus: Fk? = null

    // ---------------------------------------------------------------- press feedback (the user 2026-10-07, via tracking: "all other context
    // buttons should have similar feedback"; Interact's recipe; the push itself is the kit's: UiKit.button DOWN / UiKit.pressed, art-kit
    // efa4a089): a touched button shows pushed while the finger is on it and stays pushed
    // PRESS_MIN_MS after it lifts; a controller A / X / Y (B on a confirmation's No) pushes its button in the moment the press reaches the
    // app, before the action runs (the game's answer is never waited for)
    private var pressed: Fk? = null
    private var lingerUntil = 0L
    private fun pushable(k: Fk?): Boolean = when (k) {
        is Fk.MenuRow -> true
        Fk.Action, Fk.More, Fk.Convert, Fk.Yes, Fk.IgnoreBtn, Fk.ReqBtn, Fk.AlliesBtn,
        Fk.ShowBtn, Fk.SortBtn, Fk.InviteBtn, Fk.RemoveBtn -> true
        Fk.No -> confirm != null
        else -> false
    }
    private fun lingerPress(k: Fk?) {
        if (!pushable(k)) return
        pressed = k
        lingerUntil = System.currentTimeMillis() + PRESS_MIN_MS
        invalidate()
        postDelayed({ if (pressed == k && System.currentTimeMillis() >= lingerUntil) { pressed = null; invalidate() } }, PRESS_MIN_MS + 10L)
    }
    /** the button a controller key pushes now: A = the cursor's, X = the one action, Y = More, B = a confirmation's No */
    private fun padButton(k: String): Fk? = when (k) {
        "PAD1" -> focus
        "PAD3" -> if (!menuOpen && confirm == null) Fk.Action else null
        "PAD4" -> if (!menuOpen && confirm == null) Fk.More else null
        "PAD2" -> if (confirm != null) Fk.No else null
        else -> null
    }
    private fun isPushed(k: Fk): Boolean = pressed == k || padNow?.isDown(k) == true
    private fun btnState(k: Fk, enabled: Boolean = true) =
        if (!enabled) UiKit.Button.DISABLED else if (isPushed(k)) UiKit.Button.DOWN else UiKit.Button.UP

    // b117 (the user on b116: "the button push is delayed a moment after I push it, its working but it feels slow and laggy"): the relayed
    // press (onPad) arrives a game round trip after the press. The app's own controller reader (Spells' PressFeedback on the shared pad
    // reader) shows A / B / X / Y's button DOWN in the press's own frame while Social shows and holds the controller; the drawing only,
    // what the press does still comes from the relayed document.
    // nullable: the View constructor may report a visibility change before this class's own fields exist
    private var padNow: PressFeedback? = null
    init {
        padNow = PressFeedback(this).apply {
            padTarget = { k -> if (visibility != VISIBLE || !model.controllerHeld) null else padButton(k) }
        }
    }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        padNow?.setActive(isShown)
    }
    override fun onDetachedFromWindow() { padNow?.setActive(false); super.onDetachedFromWindow() }
    /** so7: the game's window was asked for on this visit; where the room's next B leads, as last told to the addon */
    private var openWanted = false
    private var sentBHome: Boolean? = null
    /** the last cursor move came from the controller: only then is the cursor's line kept in view (a touch scroll is not undone) */
    private var padSteered = false
    private var lastPadN = -1

    private fun target(key: Fk, r: RectF, act: () -> Unit) { val n = Nav(key, RectF(r), act); nav += n; hits += n }

    // ---------------------------------------------------------------- drawing

    private var listBox = RectF(); private var raidDrop: List<Pair<Int, RectF>> = emptyList()
    private val raidPlaces = HashMap<String, RectF>()

    private val tabRow = RoomTabRow(this)

    override fun onDraw(c: Canvas) {
        nav.clear(); hits.clear()
        val w = width.toFloat(); val h0 = height.toFloat()
        c.drawColor(Theme.ink)
        UiKit.header(c, w, "Social")
        // THE PAGES ON TOP (the user, 2026-11-25: "On all of the rooms that have the tabs on the right side we need to move the test to the
        // top and make them so that L and R shift the tabs left and right"): one row under the header (RoomTabRow), drawn before the page
        // (its top edge covers their feet); the page under it the whole width, drawn RoomTabRow.DY lower. The controller's cursor on a
        // tab is the tab lit (LATER 19), with the game's gold arrows beside it
        tabRow.draw(c, w, Page.values().map { UiKit.tex(it.tex) }, page.ordinal, (focus as? Fk.Tab)?.i)
        c.save(); c.translate(0f, RoomTabRow.DY)
        val h = h0 - RoomTabRow.DY
        val right = w
        val wide = page == Page.RAID && model.inRaid
        val split = right * 0.62f
        if (wide) UiKit.pane(c, RectF(0f, 62f, right, h))
        else {
            UiKit.pane(c, RectF(0f, 62f, split, h))
            UiKit.pane(c, RectF(split, 62f, right, h), right = true)
            UiKit.paneDivider(c, split, 62f, h)
        }
        for ((i, p) in Page.values().withIndex()) {
            val r = tabRow.pageBox(i) ?: continue
            target(Fk.Tab(i), RectF(r.left - 4f, r.top, r.right + 4f, r.bottom)) { closeOverlays(); goTo(p) }
        }
        val list = RectF(0f, 68f, split - 8f, h - 6f)
        val detail = RectF(split + 26f, 72f, right - 22f, h - 16f)
        listBox = list
        if (wide) raid(c, right, h, split)
        else {
            when (page) {
                Page.FRIENDS -> sub?.let { subList(c, list, it) } ?: friends(c, list)
                Page.GUILD -> guild(c, list)
                Page.RAID -> party(c, list, h)
            }
            val r = chosenRow()
            if (r != null) person(c, detail, r) else nobody(c, detail)
        }
        // the overlays take every touch and every press while they are open
        if (menuOpen) chosenRow()?.let { playerMenu(c, it, split, right, h) } ?: run { menuOpen = false }
        confirm?.let { dialog(c, it, w, h) }
        // the cursor is ALWAYS shown (the user 2026-09-30: "it should already be there"): when its target is gone it rests on
        // what is selected
        if (focus == null || nav.none { it.key == focus }) focus = restingTarget()
        // the gold box for everything but a tab (a tab lights itself up, above: never the box on a tab)
        nav.firstOrNull { it.key == focus && it.key !is Fk.Tab }?.let { UiKit.focus(c, it.r) }
        c.restore()
        // the row was drawn before the cursor came to rest: a cursor that moved onto / off a tab is lit on the next frame
        if ((focus as? Fk.Tab)?.i != tabRow.cursorDrawn) postInvalidateOnAnimation()
        syncB()
    }

    private fun centred(c: Canvas, text: String, cx: Float, cy: Float, p: Paint) {
        p.textAlign = Paint.Align.CENTER
        c.drawText(Tr.t(text), cx, cy - (p.ascent() + p.descent()) / 2f, p)
    }

    private fun head(c: Canvas, r: RectF, left: String, right: String?) {
        val pt = UiKit.titlePaint(38f)
        c.drawText(Tr.t(left), 24f, r.top + 28f - (pt.ascent() + pt.descent()) / 2f, pt)
        if (right != null) {
            val pc = UiKit.bodyPaint(23f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
            c.drawText(Tr.t(right), r.right - 20f, r.top + 30f - (pc.ascent() + pc.descent()) / 2f, pc)
        }
    }

    /** one entry of a list on screen: a group's head (Online / Offline and its count) or a player */
    private sealed class Item {
        class Head(val label: String, val n: Int) : Item()
        class Line(val row: Row) : Item()
    }

    /**
     * The Friends and Guild lists as the game's friends window groups them: Online, then Offline (Show: Online leaves the second out),
     * each sorted by the list's Sort (Default = the add-on's order, the game's own: favourites first)
     */
    private fun arranged(key: String, rows: List<Row>): List<Item> {
        val show = showOf[key] ?: Show.ALL
        val name = compareBy<Row> { it.label.lowercase() }
        val cmp: Comparator<Row>? = when (sortOf[key] ?: Sort.STATUS) {
            Sort.STATUS -> null
            Sort.NAME -> name
            Sort.LEVEL -> compareByDescending<Row> { it.level ?: -1 }.then(name)
            Sort.ZONE -> compareBy<Row>({ it.zone == null }, { it.zone?.lowercase() ?: "" }).then(name)
            Sort.RANK -> compareBy<Row> { it.rank }.then(name)
        }
        fun sorted(l: List<Row>) = if (cmp == null) l else l.sortedWith(cmp)
        val on = sorted(rows.filter { it.online }); val off = sorted(rows.filter { !it.online })
        val out = ArrayList<Item>(rows.size + 2)
        out += Item.Head("Online", on.size); on.forEach { out += Item.Line(it) }
        if (show == Show.ALL && off.isNotEmpty()) { out += Item.Head("Offline", off.size); off.forEach { out += Item.Line(it) } }
        return out
    }

    /**
     * The lines of a list from [top], clipped to the pane and dragged; each line chooses its player. [sections]: the Online / Offline
     * groups (Friends, Guild). Every line of the list is the controller's ([listOrder]): Down from the last one on screen scrolls the
     * next one in (the user 2026-12-11: the list "stops partway" - the cursor could only reach the lines already drawn).
     */
    private fun lines(c: Canvas, key: String, r: RectF, top: Float, rows: List<Row>,
                      word: (Row) -> String? = { null }, mark: (Row) -> String? = { null }, mark2: (Row) -> String? = { null },
                      nameMark: (Row) -> String? = { null }, sections: Boolean = false, classIcons: Boolean = false) {
        val items: List<Item> = if (sections) arranged(key, rows) else rows.map { Item.Line(it) }
        val clip = RectF(r.left, top, r.right, r.bottom)
        val ys = FloatArray(items.size)
        var all = 0f
        for ((i, it) in items.withIndex()) { ys[i] = all; all += if (it is Item.Head) HEAD_H else ROW_H }
        content[key] = all
        viewH[key] = clip.height()
        listOrder = items.mapNotNull { (it as? Item.Line)?.row?.id }
        scroll[key] = (scroll[key] ?: 0f).coerceIn(0f, maxOf(0f, all - clip.height()))     // a list that got shorter
        val sel = chosen[listTab()]
        // the cursor's line is kept in view when the controller moved it (the group's head above it comes along)
        (focus as? Fk.Line)?.takeIf { padSteered }?.let { f ->
            val i = items.indexOfFirst { it is Item.Line && it.row.id == f.label }
            if (i >= 0) {
                val s = scroll[key] ?: 0f
                val above = if (i > 0 && items[i - 1] is Item.Head) HEAD_H else 0f
                if (ys[i] - above < s) scroll[key] = ys[i] - above
                else if (ys[i] + ROW_H > s + clip.height()) scroll[key] = ys[i] + ROW_H - clip.height()
            }
        }
        val sc = scroll[key] ?: 0f
        c.save(); c.clipRect(clip)
        for ((i, it) in items.withIndex()) {
            val h = if (it is Item.Head) HEAD_H else ROW_H
            val y = top + ys[i] - sc
            if (y + h < clip.top || y > clip.bottom) continue
            when (it) {
                is Item.Head -> UiKit.listSection(c, RectF(12f, y, r.right - 12f, y + h), it.label, it.n)
                is Item.Line -> {
                    val row = it.row
                    val box = RectF(12f, y, r.right - 12f, y + h)
                    UiKit.playerLine(c, box, status(row), row.label, nameColour(row), line2(row), row.id == sel,
                        word = word(row), mark = mark(row), mark2 = mark2(row), nameMark = nameMark(row),
                        classFile = if (classIcons && row.online && row.actName != null) row.cls else null)
                    val vis = RectF(box.left, maxOf(box.top, clip.top), box.right, minOf(box.bottom, clip.bottom))
                    if (vis.height() > 20f) target(Fk.Line(row.id), vis) { choose(row) }
                }
            }
        }
        c.restore()
        // a long list's place: a thin bar at the pane's right edge
        if (all > clip.height() + 1f) {
            val track = clip.height() - 8f
            val len = maxOf(48f, track * clip.height() / all)
            val y0 = clip.top + 4f + (track - len) * (sc / (all - clip.height()))
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.gold; alpha = 150 }
            c.drawRoundRect(RectF(r.right - 7f, y0, r.right - 2f, y0 + len), 3f, 3f, p)
        }
    }

    /** the list's Show and Sort buttons, from [x] on at [y]; each touch (or A) steps to the next choice, the list back at its top */
    private fun listTools(c: Canvas, key: String, x: Float, y: Float, sorts: List<Sort>) {
        val show = showOf[key] ?: Show.ALL
        val sort = sortOf[key] ?: Sort.STATUS
        val b1 = RectF(x, y, x + 236f, y + 58f)
        UiKit.button(c, b1, "Show: ${show.word}", btnState(Fk.ShowBtn), 22f)
        target(Fk.ShowBtn, b1) { showOf[key] = if (show == Show.ALL) Show.ONLINE else Show.ALL; scroll[key] = 0f; invalidate() }
        val b2 = RectF(b1.right + 12f, y, b1.right + 12f + 236f, y + 58f)
        UiKit.button(c, b2, "Sort: ${sort.word}", btnState(Fk.SortBtn), 22f)
        target(Fk.SortBtn, b2) { sortOf[key] = sorts[(sorts.indexOf(sort) + 1).mod(sorts.size)]; scroll[key] = 0f; invalidate() }
    }

    private fun menuButton(c: Canvas, r: RectF, key: Fk, down: Boolean, act: () -> Unit) {
        val cx = r.right - 64f; val cy = r.top + 36f
        UiKit.trackerButton(c, "filter", cx, cy, 76f, down || isPushed(key))
        target(key, RectF(cx - 55f, cy - 55f, cx + 55f, cy + 55f), act)
    }

    private fun friends(c: Canvas, r: RectF) {
        // FOR UI ART: the SPEC puts the Ignore menu button over the first line; the Friends page gives it a head row of its
        // own so that nothing overlaps (reported in AGENT_LOG)
        val rows = model.rows(Tab.FRIENDS)
        val online = rows.count { it.online }
        // the count at the top (the user's pick): how many are on, of how many
        val pt = UiKit.bodyPaint(27f, Theme.gold)
        c.drawText(Tr.t("$online online"), 24f, r.top + 24f - (pt.ascent() + pt.descent()) / 2f, pt)
        val pc = UiKit.bodyPaint(21f, Theme.dim)
        c.drawText(Tr.t("of ${rows.size} friends"), 24f, r.top + 54f - (pc.ascent() + pc.descent()) / 2f, pc)
        friendsHeader(c, r)
        listTools(c, "friends", 16f, r.top + 80f, FRIEND_SORTS)
        // a favourite (the game's accountInfo.isFavorite) wears the game's own star RIGHT AFTER THE NAME, as the game's friends list
        // draws it (UI Art's kit: atlas friendslist-favorite -> mark_favourite; UiKit.playerLine nameMark). No picture yet = no star.
        lines(c, "friends", r, r.top + 148f, rows,
            nameMark = { if (it.favourite) "mark_favourite" else null }, sections = true, classIcons = true)
    }

    /**
     * The Friends page's header buttons (so16, issues 692 + 624: "Fully incorporated friends window into the Friends Room"): Requests (n)
     * with its count badge and Recent Allies left of the Ignore button, each opening its list IN the page the way Ignore does (no page
     * tab of its own); the open one shows pushed and a touch on it closes it. An add-on without the codes (older than so16) shows
     * neither; Recent Allies also hides while the game's system is off.
     */
    private fun friendsHeader(c: Canvas, r: RectF) {
        menuButton(c, r, Fk.IgnoreBtn, sub == Tab.IGNORE) { toggleSub(Tab.IGNORE) }
        var x = r.right - 130f
        val bw = 200f
        if (subShown(Tab.ALLIES)) {
            val b = RectF(x - bw, r.top + 8f, x, r.top + 66f)
            UiKit.button(c, b, "Recent Allies", if (sub == Tab.ALLIES) UiKit.Button.DOWN else btnState(Fk.AlliesBtn), 22f)
            target(Fk.AlliesBtn, b) { toggleSub(Tab.ALLIES) }
            x -= bw + 12f
        }
        if (subShown(Tab.REQUESTS)) {
            val n = model.requestCount
            val b = RectF(x - bw, r.top + 8f, x, r.top + 66f)
            UiKit.button(c, b, "Requests ($n)", if (sub == Tab.REQUESTS) UiKit.Button.DOWN else btnState(Fk.ReqBtn), 22f)
            if (n > 0) countBadge(c, b.right - 6f, b.top + 4f, n)
            target(Fk.ReqBtn, b) { toggleSub(Tab.REQUESTS) }
        }
    }

    /** the waiting count on the Requests button: the game's red dot with the number */
    private fun countBadge(c: Canvas, cx: Float, cy: Float, n: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.unusable }
        c.drawCircle(cx, cy, 17f, p)
        val t = UiKit.bodyPaint(20f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }
        c.drawText(if (n > 99) "99+" else "$n", cx, cy - (t.ascent() + t.descent()) / 2f, t)
    }

    /** can this sub-view be offered now (the add-on's code; Recent Allies: the game's system on) */
    private fun subShown(t: Tab): Boolean = when (t) {
        Tab.IGNORE -> true
        Tab.REQUESTS -> model.hasRequests
        Tab.ALLIES -> model.hasAllies
        else -> false
    }

    private fun subKey(t: Tab?): Fk? = when (t) { Tab.IGNORE -> Fk.IgnoreBtn; Tab.REQUESTS -> Fk.ReqBtn; Tab.ALLIES -> Fk.AlliesBtn; else -> null }

    /** open [t] in the Friends page (its view tap: no game action), or close it when it is the open one */
    private fun toggleSub(t: Tab) {
        if (sub == t) { closeSub(); return }
        sub = t; chosen.remove(t); focus = subKey(t); lastSlide = null; sendView(); invalidate()
    }

    private fun closeSub() {
        focus = subKey(sub) ?: focus
        sub = null; sendView(); invalidate()
    }

    private fun subList(c: Canvas, r: RectF, t: Tab) {
        // a sub-view the add-on no longer offers (Recent Allies switched off) closes itself
        if (!subShown(t)) { sub = null; friends(c, r); sendView(); return }
        if (t == Tab.IGNORE) head(c, r, "Ignored", null)
        else {
            val pc = UiKit.bodyPaint(25f, Theme.dim)
            c.drawText(Tr.t(if (t == Tab.REQUESTS) "Friend Requests" else "Recent Allies"), 24f, r.top + 32f - (pc.ascent() + pc.descent()) / 2f, pc)
        }
        friendsHeader(c, r)
        val rows = model.rows(t)
        when {
            t == Tab.ALLIES && model.alliesLoading -> message(c, r, "Loading")
            t == Tab.REQUESTS && rows.isEmpty() -> message(c, r, "No friend requests")
            t == Tab.ALLIES && rows.isEmpty() -> message(c, r, "No recent allies")
        }
        lines(c, t.part, r, r.top + 76f, rows, word = { if (it.pinned) "Pinned" else null })
        // issue 764 (a player: "Got friend request, but cannot see the name"): the game hides the sender from add-ons; say where it stands
        if (t == Tab.REQUESTS && rows.size in 1..3) {
            val p = UiKit.bodyPaint(24f, Theme.dim)
            centred(c, "The game hides the sender's name from add-ons.", r.centerX(), r.bottom - 78f, p)
            centred(c, "Its own friends list on the top screen shows it.", r.centerX(), r.bottom - 46f, p)
        }
    }

    private fun guild(c: Canvas, r: RectF) {
        if (!model.inGuild) { message(c, r, "You are not in a guild."); return }
        val g = model.guildName ?: "Guild"
        if (model.guildHidden) {
            head(c, r, g, null)
            message(c, r, "Hidden by the game right now"); return
        }
        head(c, r, g, "${model.guildMembers} members   ${model.guildOnline} online")
        model.guildMotd?.let { motd ->
            val sl = StaticLayout.Builder.obtain(Tr.span(motd), 0, Tr.span(motd).length, TextPaint(UiKit.bodyPaint(23f, Theme.motd)), (r.width() - 60f).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).setMaxLines(2)
                .setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            c.save(); c.translate(24f, r.top + 54f); sl.draw(c); c.restore()
        }
        listTools(c, "guild", 16f, r.top + 122f, GUILD_SORTS)
        lines(c, "guild", r, r.top + 190f, model.rows(Tab.GUILD), word = { it.rankName }, sections = true, classIcons = true)
    }

    private fun message(c: Canvas, r: RectF, text: String) {
        centred(c, text, r.centerX(), r.top + 380f, UiKit.bodyPaint(26f, Theme.dim))
    }

    private fun groupMark(r: Row): String? = when {
        r.ready == "ready" -> "ready_yes"; r.ready == "notready" -> "ready_no"; r.ready == "waiting" -> "ready_waiting"
        else -> when (r.role) { "TANK" -> "role_tank"; "HEALER" -> "role_heal"; "DAMAGER" -> "role_dps"; else -> null }
    }

    private fun party(c: Canvas, r: RectF, h: Float) {
        if (model.groupKind == "none") { message(c, r, "You are not in a group."); return }
        val rows = model.rows(Tab.RAID)
        head(c, r, "Party", "${rows.size} of 5")
        lines(c, "party", r, r.top + 62f, rows, mark = { groupMark(it) },
            mark2 = { if (it.rank == 2) "mark_leader" else if (it.rank == 1) "mark_assistant" else null })
        if (Act.TO_RAID in model.roomActions(Tab.RAID)) {
            val b = RectF(r.right - 342f, h - 127f, r.right - 12f, h - 16f)
            UiKit.button(c, b, "Convert to Raid", btnState(Fk.Convert), 28f)
            target(Fk.Convert, b) { roomAction(Act.TO_RAID) }
        }
    }

    private fun nobody(c: Canvas, r: RectF) {
        if (page == Page.RAID && model.groupKind == "none") return
        if (page == Page.GUILD && (!model.inGuild || model.guildHidden)) return
        centred(c, "Select a player", r.centerX(), r.top + 300f, UiKit.bodyPaint(25f, Theme.dim))
    }

    private fun person(c: Canvas, r: RectF, row: Row) {
        var y = UiKit.playerHead(c, r, row.cls ?: "", row.label, nameColour(row).let { if (row.bnTag != null) Theme.battleNet else it })
        for ((label, value) in details(row)) y = UiKit.detailRow(c, r.left, y, r.right, label, value)
        if (row.tab == Tab.FRIENDS || row.tab == Tab.GUILD || row.tab == Tab.ALLIES) { cardButtons(c, r, row); return }
        val (act, ok) = oneAction(row)
        val actBox = RectF(r.left, r.bottom - 111f, r.right, r.bottom)
        UiKit.button(c, actBox, act.word, "rev_x", btnState(Fk.Action, ok))
        target(Fk.Action, actBox) { if (ok) perform(act, row) }
        if (row.tab != Tab.IGNORE && model.menu(row).isNotEmpty()) {
            val moreBox = RectF(r.left, r.bottom - 236f, r.right, r.bottom - 125f)
            // so16: a friend request's second button is Decline itself (asked first), not a menu
            val declineOnly = row.tab == Tab.REQUESTS
            if (declineOnly && Act.DECLINE !in model.actions(row)) return
            UiKit.button(c, moreBox, if (declineOnly) Act.DECLINE.word else "More", "rev_y", btnState(Fk.More))
            target(Fk.More, moreBox) { openMenu() }
        }
    }

    /**
     * THE FRIEND CARD's buttons (the user's pick 2026-12-11: "picking someone opens a card with character, zone, note, and Whisper,
     * Invite and Remove buttons"): Whisper (X) and Invite always there, greyed when they cannot be done now; Remove (asked first, as
     * the menu's) where the game lets this player remove them; More (Y) for the rest of the game's menu. Each is ONE action, as before.
     */
    private fun cardButtons(c: Canvas, r: RectF, row: Row) {
        val acts = model.actions(row)
        val gap = 14f; val bh = 100f
        val half = (r.width() - gap) / 2f
        val (w, wOk) = oneAction(row)
        val third = when (row.tab) { Tab.FRIENDS -> Act.UNFRIEND; Tab.GUILD -> Act.GUILD_REMOVE; else -> Act.ADD_FRIEND }.takeIf { it in acts }
        val more = model.menu(row).any { it !in setOfNotNull(w, Act.INVITE, third) }
        // from the foot up: More (Y) the whole width when the game's menu holds more; Invite | Remove; Whisper (X) the whole width
        var bottom = r.bottom
        if (more) {
            val mb = RectF(r.left, bottom - bh, r.right, bottom)
            UiKit.button(c, mb, "More", "rev_y", btnState(Fk.More))
            target(Fk.More, mb) { openMenu() }
            bottom = mb.top - gap
        }
        val iOk = Act.INVITE in acts
        val ib = RectF(r.left, bottom - bh, if (third != null) r.left + half else r.right, bottom)
        UiKit.button(c, ib, Act.INVITE.word, btnState(Fk.InviteBtn, iOk))
        target(Fk.InviteBtn, ib) { if (iOk) perform(Act.INVITE, row) }
        if (third != null) {
            val tb = RectF(ib.right + gap, bottom - bh, r.right, bottom)
            UiKit.button(c, tb, if (third.confirm) "Remove" else third.word, btnState(Fk.RemoveBtn))
            target(Fk.RemoveBtn, tb) { perform(third, row) }
        }
        val wb = RectF(r.left, ib.top - gap - bh, r.right, ib.top - gap)
        UiKit.button(c, wb, w.word, "rev_x", btnState(Fk.Action, wOk))
        target(Fk.Action, wb) { if (wOk) perform(w, row) }
    }

    // ---------------------------------------------------------------- a raid (SPEC 6)

    private fun raidMark(r: Row): String? = when {
        r.ready == "ready" -> "ready_yes"; r.ready == "notready" -> "ready_no"; r.ready == "waiting" -> "ready_waiting"
        r.rank == 2 -> "mark_leader"; r.rank == 1 -> "mark_assistant"
        r.mainTank -> "mark_maintank"; r.mainAssist -> "mark_mainassist"
        else -> null
    }

    private fun raid(c: Canvas, right: Float, h: Float, split: Float) {
        val foot = h - 128f
        val gw = (right - 24f) / 4f
        val gh = (foot - 72f) / 2f
        val rh = (gh - 50f) / 5f
        val rows = model.rows(Tab.RAID)
        val sel = chosen[Tab.RAID]
        val drops = ArrayList<Pair<Int, RectF>>()
        raidPlaces.clear()
        for (g in 0 until 8) {
            val x = 12f + (g % 4) * gw; val y = 70f + (g / 4) * gh
            val box = RectF(x, y, x + gw, y + gh)
            UiKit.raidGroup(c, box, "Group ${g + 1}")
            drops += (g + 1) to box
            val members = rows.filter { (it.group ?: 1) == g + 1 }
            for (i in 0 until 5) {
                val place = RectF(x + 10f, y + 46f + i * rh, x + gw - 10f, y + 46f + (i + 1) * rh)
                val m = members.getOrNull(i)
                if (m == null) { UiKit.raidLine(c, place, null); continue }
                val colour = when { m.dead -> Theme.unusable; !m.online -> Theme.offline; else -> Theme.classColourOf(m.cls) }
                UiKit.raidLine(c, place, m.label, colour, m.label == sel, raidMark(m))
                raidPlaces[m.label] = RectF(place)
                target(Fk.Line(m.label), place) { choose(m) }
            }
        }
        raidDrop = drops
        dragging?.let { d -> drops.firstOrNull { it.second.contains(dragX, dragY) }?.let { UiKit.focus(c, it.second) }
            val p = UiKit.bodyPaint(26f, Theme.gold)
            c.drawText(Tr.t(d), dragX + 20f, dragY - 20f, p) }
        // the class-only line (the game's class buttons with counts, then Pets): left out with no pets and nobody marked
        val marked = rows.any { it.mainTank || it.mainAssist }
        if (model.pets > 0 || marked) {
            var x = 24f
            val cy = foot - 22f
            val p = UiKit.bodyPaint(22f, Theme.dim)
            for ((cls, n) in rows.groupingBy { it.cls ?: "" }.eachCount().filterKeys { it.isNotEmpty() }) {
                UiKit.classIcon(cls)?.let { c.drawBitmap(it, null, RectF(x, cy - 15f, x + 30f, cy + 15f), Paint(Paint.FILTER_BITMAP_FLAG)); x += 36f }
                c.drawText(Tr.t("$n"), x, cy - (p.ascent() + p.descent()) / 2f, p); x += p.measureText("$n") + 22f
            }
            if (model.pets > 0) c.drawText(Tr.t("Pets ${model.pets}"), x, cy - (p.ascent() + p.descent()) / 2f, p)
        }
        UiKit.divider(c, 0f, foot, right, foot)
        val r = chosenRow() ?: return
        r.cls?.let { cls -> UiKit.classIcon(cls)?.let { c.drawBitmap(it, null, RectF(24f, foot + 22f, 108f, foot + 106f), Paint(Paint.FILTER_BITMAP_FLAG)) } }
        val pn = UiKit.bodyPaint(32f, Theme.classColourOf(r.cls))
        c.drawText(Tr.t(r.label), 124f, foot + 46f - (pn.ascent() + pn.descent()) / 2f, pn)
        val p2 = UiKit.bodyPaint(23f, Theme.dim)
        c.drawText(Tr.t(listOfNotNull(levelClassNoRace(r), r.group?.let { "Group $it" }).joinToString("   ")), 124f,
            foot + 86f - (p2.ascent() + p2.descent()) / 2f, p2)
        // the player's own line: More holds Leave Group (no Whisper to yourself)
        if (r.me && model.menu(r).isNotEmpty()) {
            val more = RectF(right - 324f, foot + 10f, right - 24f, foot + 121f)
            UiKit.button(c, more, "More", "rev_y", btnState(Fk.More))
            target(Fk.More, more) { openMenu() }
        }
        if (!r.me) {
            val more = RectF(right - 588f, foot + 10f, right - 338f, foot + 121f)
            if (model.menu(r).isNotEmpty()) {
                UiKit.button(c, more, "More", "rev_y", btnState(Fk.More))
                target(Fk.More, more) { openMenu() }
            }
            val (act, ok) = oneAction(r)
            val wb = RectF(right - 324f, foot + 10f, right - 24f, foot + 121f)
            UiKit.button(c, wb, act.word, "rev_x", btnState(Fk.Action, ok))
            target(Fk.Action, wb) { if (ok) perform(act, r) }
        }
    }

    // ---------------------------------------------------------------- More: the game's player menu (SPEC 5)

    private var menuSel = 0

    private fun openMenu() {
        val r = chosenRow() ?: return
        if (model.menu(r).isEmpty()) return
        // so16: on a friend request Y / the second button IS Decline (confirmed first)
        if (r.tab == Tab.REQUESTS) { if (Act.DECLINE in model.actions(r)) perform(Act.DECLINE, r); return }
        menuOpen = true; menuSel = 0; focus = Fk.MenuRow(0)
        invalidate()
    }

    private fun playerMenu(c: Canvas, r: Row, split: Float, right: Float, h: Float) {
        nav.clear(); hits.clear()
        val acts = model.menu(r)
        val pf = Paint().apply { color = Color.rgb(18, 14, 9) }
        c.drawRect(split + 2f, 62f, right, h, pf)
        val box = RectF(split + 8f, 70f, right - 6f, 70f + 96f + acts.size * 112f + 24f + 70f)
        val inner = UiKit.menu(c, box, solid = true)
        r.cls?.let { cls -> UiKit.classIcon(cls)?.let { c.drawBitmap(it, null, RectF(box.left + 24f, box.top + 18f, box.left + 88f, box.top + 82f), Paint(Paint.FILTER_BITMAP_FLAG)) } }
        val pn = UiKit.bodyPaint(32f, nameColour(r))
        while (pn.textSize > 24f && pn.measureText(r.label) > box.right - 20f - (box.left + 104f)) pn.textSize -= 1f
        c.drawText(Tr.t(android.text.TextUtils.ellipsize(r.label, TextPaint(pn), box.right - 20f - (box.left + 104f), android.text.TextUtils.TruncateAt.END).toString()),
            box.left + 104f, box.top + 38f - (pn.ascent() + pn.descent()) / 2f, pn)
        val p2 = UiKit.bodyPaint(23f, Theme.dim)
        c.drawText(Tr.t(levelClassNoRace(r) ?: ""), box.left + 104f, box.top + 72f - (p2.ascent() + p2.descent()) / 2f, p2)
        UiKit.divider(c, box.left + 20f, box.top + 95f, box.right - 20f, box.top + 95f)
        for ((i, act) in acts.withIndex()) {
            val row = RectF(inner.left, box.top + 102f + i * 112f, inner.right, box.top + 102f + (i + 1) * 112f)
            val ok = act != Act.WHISPER || r.tell?.let(canWhisper) == true
            UiKit.pressed(c, row, ok && isPushed(Fk.MenuRow(i))) {
                UiKit.menuRow(c, row, act.word, (focus as? Fk.MenuRow)?.i == i, if (act.confirm) Theme.unusable else Theme.text, enabled = ok)
            }
            val n = Nav(Fk.MenuRow(i), row) { if (ok) { menuOpen = false; perform(act, r) } }
            nav += n; hits += n
        }
        UiKit.hints(c, box.right - 28f, box.bottom - 56f, "rev_a" to "Choose", "rev_b" to "Back")
        // a tap outside the box closes the menu
        // the whole view, the tab row above the page too (the page is drawn RoomTabRow.DY lower)
        hits.add(0, Nav(Fk.No, RectF(0f, -RoomTabRow.DY, width.toFloat(), height.toFloat())) { menuOpen = false; focus = Fk.More; invalidate() })
    }

    // ---------------------------------------------------------------- the confirmation (the game's dialog, naming the player)

    private fun dialog(c: Canvas, act: Act, w: Float, h: Float) {
        nav.clear(); hits.clear()
        val now = System.currentTimeMillis()
        val r = model.rows(listTab()).firstOrNull { it.id == confirmLabel }
        // the name the addon itself resolved; until it answers, the row's own name, and Yes waits
        val sure = r != null && (act.onRoom || model.pickMatches(r, act, now))      // a room action (Leave Group) needs no pick
        val name = if (sure) (model.pickedTag ?: model.pickedName ?: r!!.label) else (r?.label ?: confirmLabel ?: "")
        UiKit.cover(c, RectF(0f, -RoomTabRow.DY, w, h))          // the whole view: the page is drawn RoomTabRow.DY lower
        val text = confirmText(act, name)
        val tp = TextPaint(UiKit.bodyPaint(42f, Color.WHITE))
        val sl = StaticLayout.Builder.obtain(Tr.span(text), 0, Tr.span(text).length, tp, (1040f - 140f).toInt()).setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(14f, 1f).build()
        val boxH = sl.height + 40f + 111f + 2 * 50f + 36f
        val box = RectF(w / 2f - 520f, maxOf(30f, h / 2f - boxH / 2f), w / 2f + 520f, maxOf(30f, h / 2f - boxH / 2f) + boxH)
        val inner = UiKit.dialog(c, box)
        c.save(); c.translate(box.left + 70f, inner.top + 10f); sl.draw(c); c.restore()
        val by = inner.top + 10f + sl.height + 40f
        val yes = RectF(w / 2f - 14f - 380f, by, w / 2f - 14f, by + 111f)
        val no = RectF(w / 2f + 14f, by, w / 2f + 14f + 380f, by + 111f)
        UiKit.button(c, yes, "Yes", "rev_a", btnState(Fk.Yes, sure))
        UiKit.button(c, no, "No", "rev_b", btnState(Fk.No))
        val ny = Nav(Fk.Yes, yes) { if (r != null && sure) perform(act, r) }
        val nn = Nav(Fk.No, no) { confirm = null; confirmLabel = null; invalidate() }
        nav += ny; nav += nn; hits += ny; hits += nn
        if (!sure) postInvalidateDelayed(300)
    }

    // ---------------------------------------------------------------- touch

    private var downX = 0f; private var downY = 0f; private var lastY = 0f
    private var moved = false
    private var scrollKey: String? = null
    private var dragging: String? = null
    private var dragX = 0f; private var dragY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private fun paneKey(x: Float, y: Float): String? = when {
        menuOpen || confirm != null -> null
        page == Page.RAID && model.inRaid -> null
        !listBox.contains(x, y) -> null
        page == Page.FRIENDS -> sub?.part ?: "friends"
        page == Page.GUILD -> "guild"; else -> "party"
    }

    /** a finger, in the page's coordinates (the page is drawn [RoomTabRow.DY] lower; the tab row's boxes are kept in the same ones) */
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val e = MotionEvent.obtain(ev).apply { offsetLocation(0f, -RoomTabRow.DY) }
        try { return touch(e) } finally { e.recycle() }
    }

    private fun touch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastY = e.y; moved = false; dragging = null
                scrollKey = paneKey(e.x, e.y)
                padSteered = false
                // the button under the finger shows pushed while it is held
                hits.lastOrNull { it.r.contains(e.x, e.y) }?.key?.takeIf { pushable(it) }?.let { pressed = it; lingerUntil = 0L; invalidate() }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (Math.abs(e.y - downY) > slop || Math.abs(e.x - downX) > slop)) {
                    moved = true
                    if (pressed != null) { pressed = null; invalidate() }        // a drag is no press
                    // a leader's drag of a raid member onto another group (one drag = one game action)
                    if (page == Page.RAID && model.inRaid && !menuOpen && confirm == null) {
                        val who = raidPlaces.entries.firstOrNull { it.value.contains(downX, downY) }?.key
                        val row = who?.let { n -> model.rows(Tab.RAID).firstOrNull { it.label == n } }
                        if (row != null && model.canMove(row)) dragging = row.label
                    }
                }
                if (dragging != null) { dragX = e.x; dragY = e.y; invalidate() }
                else if (moved && scrollKey != null) {
                    val k = scrollKey ?: return true      // issues #91 / #85 / #77 sweep (2026-11-11): no !! in a touch handler
                    val view = viewH[k] ?: (listBox.height() - 80f)
                    scroll[k] = ((scroll[k] ?: 0f) + (lastY - e.y)).coerceIn(0f, maxOf(0f, (content[k] ?: 0f) - view))
                    invalidate()
                }
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                val d = dragging
                if (d != null) {
                    dragging = null
                    val g = raidDrop.firstOrNull { it.second.contains(e.x, e.y) }?.first
                    val row = model.rows(Tab.RAID).firstOrNull { it.label == d }
                    if (g != null && row != null && g != row.group) { chosen[Tab.RAID] = row.label; perform(Act.moveTo(g), row) }
                    invalidate()
                } else if (!moved) hits.lastOrNull { it.r.contains(e.x, e.y) }?.let { hit ->
                    // the cursor goes to what was touched, unless the touch put it somewhere itself (a menu, a dialog, a page)
                    val before = focus
                    lingerPress(hit.key)                      // stays pushed PRESS_MIN_MS after the finger lifts
                    hit.act()
                    if (focus == before && hit.key != Fk.No) focus = hit.key
                }
                if (pressed != null && System.currentTimeMillis() >= lingerUntil) pressed = null    // a press that did not land on its button
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = null; dragging = null; invalidate() }
        }
        return true
    }

    // ---------------------------------------------------------------- the controller (SPEC 7)

    /** a press the addon relayed ({"type":"socialpad"}); only while this room is shown (MainActivity checks) */
    fun onPad(msg: JSONObject) {
        val n = msg.optInt("n", -1)
        if (n == lastPadN) return                           // the same press seen twice
        lastPadN = n
        if (msg.has("lost")) { invalidate(); return }
        val k = msg.optString("k")
        // so7: B closed the game's own window (the capture's binding clicked its close) and the addon let go with "B": Home
        if (k == "BACK") { onLeave(); return }
        // so12: LB / RB = the previous / next page (the host drops this relayed copy while the app's own reader delivers them: [shoulder])
        if (k == "PADLSHOULDER" || k == "PADRSHOULDER") { shoulder(k == "PADRSHOULDER"); return }
        // the cursor is already shown, so every press acts (no "first press only shows the cursor": the user 2026-09-30)
        if (focus == null || nav.none { it.key == focus }) focus = restingTarget()
        padSteered = true
        padButton(k)?.let { lingerPress(it) }
        when (k) {
            "PADDUP" -> move(0, -1); "PADDDOWN" -> move(0, 1); "PADDLEFT" -> move(-1, 0); "PADDRIGHT" -> move(1, 0)
            "PAD1" -> nav.firstOrNull { it.key == focus }?.act?.invoke()                                   // A
            "PAD2" -> back()                                                                                // B
            "PAD3" -> if (!menuOpen && confirm == null)                                                    // X = the ONE action
                chosenRow()?.let { r -> oneAction(r).let { (a, ok) -> if (ok) perform(a, r) } }
            "PAD4" -> if (!menuOpen && confirm == null) openMenu()                                         // Y = More
        }
        invalidate()
    }

    /**
     * L / R from the app's own reader (the host's direct route; a relayed LB / RB the same): the page before / after (the Group Finder
     * and Professions rooms' rule: no wrap, not while the menu or a confirmation is open). From the tab row the cursor moves with the
     * page; from the page it goes to the new page's own resting place ([restingTarget]: a new page chooses nobody, so its tab)
     */
    fun shoulder(right: Boolean) {
        if (menuOpen || confirm != null) return
        val to = RoomTabRow.step(page.ordinal, Page.values().size, if (right) 1 else -1) ?: return
        val onRow = focus is Fk.Tab
        goTo(Page.values()[to])
        if (RoomTabRow.lands(onRow, to) == null) focus = null       // restingTarget at the next draw
        padSteered = true
        invalidate()
    }

    /** what is already selected: the dialog's Yes, the menu's first row, the chosen player, else the page's tab */
    private fun firstTarget(): Fk? = when {
        confirm != null -> Fk.Yes
        menuOpen -> Fk.MenuRow(0)
        else -> chosenRow()?.let { Fk.Line(it.id) } ?: Fk.Tab(page.ordinal)
    }

    /** where the cursor rests when its target is gone: what is selected if it is on screen, else the page's tab, else anything */
    private fun restingTarget(): Fk? {
        val want = firstTarget()
        val tab = Fk.Tab(page.ordinal)
        return when {
            want != null && nav.any { it.key == want } -> want
            nav.any { it.key == tab } -> tab
            else -> nav.firstOrNull()?.key
        }
    }

    /**
     * so7 / so8: open the game's own Friends window behind the room when the addon says it can (the room holds the controller, no
     * Social window is shown, its `wopen` cell is armed), once each time that becomes true: on entering, and again after a fight
     * froze the cell (it is re-armed at the fight's end). A window that did not open is not asked for again until it can again.
     * The addon's cell is the guard: it never toggles an open window shut.
     */
    private fun maybeOpen() {
        val can = visibility == VISIBLE && model.controllerHeld && !model.windowShown && model.openArmed
        if (can && !openWanted) send(model.openTap())
        openWanted = can
    }

    /** so7: B leads Home when nothing inside the room is left to step back from (the same order as back() below) */
    /** RC3: the app goes Home on the B press when the next B leaves the room (Social's own chain: [bHome]) */
    override fun bLeadsHome(): Boolean = bHome()

    private fun bHome(): Boolean = confirm == null && !menuOpen && sub == null && chosen[listTab()] == null

    /** tell the addon where B leads (no game action): while it leads Home, B closes the game's window through the capture */
    private fun syncB() {
        val home = bHome()
        if (home == sentBHome) return
        if (send(model.bTap(home))) sentBHome = home
    }

    /** B: the dialog, the menu, the ignore list, the chosen player; the last B leaves the room for HOME */
    private fun back() {
        when {
            confirm != null -> { confirm = null; confirmLabel = null; focus = Fk.More }
            menuOpen -> { menuOpen = false; focus = Fk.More }
            chosen[listTab()] != null -> { focus = chosenRow()?.let { Fk.Line(it.id) }; chosen.remove(listTab()) }
            sub != null -> closeSub()
            else -> onLeave()
        }
    }

    /** the glow moves to the nearest target that way; along the tab row on top Left / Right only, Down leaves it, Up from the page
     *  reaches it (RoomTabRow.mayLand); a move that lands on a tab opens that tab (b117, the user's rule for every room's tabs) */
    private fun move(dx: Int, dy: Int) {
        val f = focus ?: return
        // Up / Down on a list line: the next line of the LIST, on screen or not (lines() scrolls it in); off either end, the nearest
        // target that way as before (the Show / Sort buttons, the tabs)
        if (dx == 0 && f is Fk.Line && !menuOpen && confirm == null && !(page == Page.RAID && model.inRaid)) {
            val i = listOrder.indexOf(f.label)
            val j = i + dy
            if (i >= 0 && j in listOrder.indices) { focus = Fk.Line(listOrder[j]); return }
        }
        val cur = nav.firstOrNull { it.key == f } ?: return
        val cx = cur.r.centerX(); val cy = cur.r.centerY()
        var best: Nav? = null; var bestD = Float.MAX_VALUE
        for (n in nav) {
            if (n.key == f) continue
            if (!RoomTabRow.mayLand(f is Fk.Tab, n.key is Fk.Tab, dx, dy, toOpen = n.key == Fk.Tab(page.ordinal))) continue
            if (menuOpen && n.key is Fk.Tab) continue                  // the open menu keeps the cursor (B or a pick closes it)
            val ex = n.r.centerX() - cx; val ey = n.r.centerY() - cy
            val along = if (dx != 0) ex * dx else ey * dy
            if (along <= 4f) continue
            val across = if (dx != 0) Math.abs(ey) else Math.abs(ex)
            val d = along + across * 2.5f
            if (d < bestD) { bestD = d; best = n }
        }
        best?.let { focus = it.key }
        // b117, the user: "the character tabs auto open to the tab that the cursor is on- I REALLY like this and want to make the other
        // tabs consistent with this behavior": a move that LANDS on a tab opens its page at once (no A); the cursor stays on the tab.
        // Landing on the page already shown changes nothing (an open ignore list stays open).
        (focus as? Fk.Tab)?.let { t ->
            if (t.i != page.ordinal && !menuOpen && confirm == null) { goTo(Page.values()[t.i]); focus = Fk.Tab(t.i) }
        }
    }

    companion object {
        private const val TAG = "WCSOCIAL"
        private val SUBS = listOf(Tab.IGNORE, Tab.REQUESTS, Tab.ALLIES)
        /** a list's line and a group head (the user: "bigger rows"; 100 before) */
        const val ROW_H = 112f
        const val HEAD_H = 52f
        private val FRIEND_SORTS = listOf(Sort.STATUS, Sort.NAME, Sort.LEVEL, Sort.ZONE)
        private val GUILD_SORTS = listOf(Sort.STATUS, Sort.NAME, Sort.RANK, Sort.LEVEL, Sort.ZONE)
        const val PRESS_MIN_MS = 160L         // a press stays visibly DOWN at least this long (Interact's PRESS_MIN_MS)
    }
}
