package com.jrees.wowcompanion

import android.content.Context
import org.json.JSONObject

/**
 * THE POLESTAR MENU, ONE FOR EVERY ROOM (pm1; the user, 2026-11-16: "The polestar option in the map room, I want x to open the polestar
 * menu and y to open skip options to go to the next or previous step"). The Quests room's Polestar tab (pg1) and the Map room's X
 * overlay are the same menu: the add-on's documents ([book]), the cursor ([cur]), the one frame in flight ([PolestarTab.Sender]), the
 * open / keep-alive / close frames (ops 13 / 14), the resting step's goals (op 22) and what a press does. One instance (QuestsView makes
 * it, the host hands it to the Map room), so the add-on sees one open state and one frame at a time; each room draws it with its own
 * [PolestarPane]. Only the player's press sends anything (leave no trace).
 */
class PolestarMenu(private val context: Context, private val pad: () -> JSONObject?) {
    /** pm2: the Next / Previous presses sent ([PolestarTab.NEXT] / [PolestarTab.PREV]), newest last, at most 8 (the off-device checks) */
    val steps = ArrayDeque<Int>()
    /** the add-on's Polestar documents, kept (the host routes pguide / pgsteps / pglist / pgstep / pgroute / pgop here) */
    val book = PolestarTab.Book()
    val cur = PolestarTab.Cursor()
    private val send = PolestarTab.Sender()
    private var openAt = 0L                          // when op 13 was last tapped (0 = the add-on is not told the menu is open)
    /** when the selection last moved (its goals are asked after REST_MS) */
    var selAt = 0L
    private var asked = ""                           // the step whose goals were asked last ("stamp:i")
    /**
     * fix/desk-click-switch (the user, 2026-11-19: "so why is it still clicking all over after that then?"; test 1497 sent the open
     * frame, its resend, then both again every 20-30 s, none answered): the frames in a row that got no answer at all. From
     * [PolestarTab.QUIET_AFTER] on, the menu's OWN frames (the keep-alive open, a resting step's goals) wait [quietMs] (doubling, capped)
     * after the last give-up; any answer, or the player's press, ends it. One line in the log when it starts ([log]).
     */
    private var unanswered = 0
    private var lostAt = 0L
    /** the player pressed in the menu (the host: the stream's Polestar hand-off is theirs from now on) */
    var onPress: () -> Unit = {}
    /** one terse log line (the host: Log.i) */
    var log: (String) -> Unit = {}
    /** the menu's own frames are held back now (none of the last frames was answered) */
    fun quiet(now: Long): Boolean = unanswered >= PolestarTab.QUIET_AFTER && now - lostAt < quietMs()
    private fun quietMs(): Long = (PolestarTab.KEEP_MS shl (unanswered - PolestarTab.QUIET_AFTER).coerceIn(0, 3)).coerceAtMost(PolestarTab.QUIET_MAX_MS)
    private var askedAt = 0L
    /** the room the menu shows in now (null: none) - a new guide re-enters the cursor only while it shows */
    var shownIn: String? = null
    /** a line from the menu (a refusal, a lost answer): the room that shows it says it */
    var note: (String) -> Unit = {}
    /** Map.lua pg4: the last guide start said ("Started guide: X"), by its stamp */
    private var startedSaid: Int? = null
    /** in a fight (D3) */
    var fight: () -> Boolean = { false }
    /** Skip ([prev] false) / Previous on Polestar's shown step: the host's one pnav tap; false = not sent */
    var onSkip: ((prev: Boolean) -> Boolean)? = null

    /** hub57: a frame is in flight (the host ticks the wait itself after a bound command's press, when no room draws the menu) */
    val busy: Boolean get() = send.busy
    /** the menu can show: Quest tracking is Polestar, Polestar loaded and answering */
    fun shows(): Boolean = Settings.questTracking == "polestar" && book.ready()
    fun rows() = PolestarTab.rows(book.guide, cur.foldOpen)
    fun picks() = PolestarTab.pickRows(book.guide, book.list, cur.folders)
    private fun selStep(): PolestarTab.Row.Step? = rows().firstOrNull { it.key == cur.sel } as? PolestarTab.Row.Step
    fun detail(): PolestarTab.StepDetail? = selStep()?.let { book.step(it.i) }

    /** one document; true = it was one of the menu's (the room redraws) */
    fun onDoc(d: JSONObject, now: Long = System.currentTimeMillis()): Boolean {
        PolestarTab.answer(d)?.let { a -> answer(a, now); return true }
        val before = book.guide?.stamp
        val shownBefore = book.guide?.shown
        val routeBefore = book.route?.stamp
        if (!book.onDoc(d, now)) return false
        // pg1 review: the path view opened before its choice came (Home's row, a notice): it lands on the chosen / recommended option
        // when the choice arrives, as it would have had it been there
        if (d.optString("type") == "pgroute" && cur.view == PolestarTab.View.PATH && routeBefore != book.route?.stamp) cur.openPath(book.route)
        if (d.optString("type") == "pguide") {
            // Map.lua pg4: a guide the add-on started between guides (a level up into its range) is said once per start
            book.guide?.let { g ->
                val n = g.startedStamp
                if (n != null && g.startedTitle != null && n != startedSaid) { startedSaid = n; note(PolestarTab.startedLine(g.startedTitle)) }
            }
            // a new guide (loaded, continued, chosen, chained on): the menu is entered afresh, on its shown step; else the cursor keeps
            // its step (on the shown step it follows the shown step: a Skip there leaves it on the next)
            // (D7: a flip from the guide bar keeps the cursor on the bar)
            if (before != book.guide?.stamp && shownIn != null) cur.enter(rows(), stayOnBar = cur.flipping && cur.sel == PolestarTab.Row.GuideRow.key)
            else cur.refresh(rows(), shownBefore, book.guide?.shown)
        } else cur.refresh(rows())
        return true
    }

    private fun answer(a: PolestarTab.Answer, now: Long) {
        if (unanswered >= PolestarTab.QUIET_AFTER) log("polestar menu: answered again, its own frames resume")
        unanswered = 0
        val after = send.onAnswer(a.op, a.ok, a.why, now)
        after.next?.let { tap(it) }
        if (!after.done && after.next != null) return                     // (garbled: sent once more)
        if (!a.ok && a.op != PolestarTab.OPEN && a.op != PolestarTab.CLOSE && a.op != PolestarTab.DESCRIBE) {
            PolestarTab.refusedLine(a.why)?.let { note(it) }
            if (a.why == "changed") open(now, force = true)               // the docs again: the menu shows what Polestar has now
        }
    }

    /** one framed command ([op], [stamp], [args]): now, or after the one in flight */
    fun frame(op: Int, stamp: Int, args: List<Int> = emptyList()) {
        val taps = PolestarTab.frame(op, stamp, args)
        if (taps.isEmpty()) { note(PolestarSkip.REFUSED_LINE); return }
        send.send(op, taps, System.currentTimeMillis(), PolestarTab.frameMs(taps))?.let { tap(it) }
    }
    private fun tap(o: PolestarTab.Sender.Out) {
        val p = pad()
        if (p?.optJSONObject("rows")?.has(PolestarNav.ROW) != true) { send.failed(); note("The game has not published its tap pad yet"); return }
        val ok = TapBridge.tapsSpaced(context, p, o.taps.map { PolestarNav.ROW to it }, PolestarTab.GAP_MS) { why ->
            android.os.Handler(android.os.Looper.getMainLooper()).post { send.failed(); note(why) } }
        if (!ok) send.failed()
    }

    /** the add-on told the menu is open (at once, then every KEEP_MS while it shows). pg1 review: the first say (and a forced one: the
     *  picker, a "changed") is a fresh open, everything again; the later ones only keep it open ([PolestarTab.OPEN_KEEP]) */
    fun open(now: Long, force: Boolean = false) {
        if (!force && openAt != 0L && now - openAt < PolestarTab.KEEP_MS) return
        if (send.busy && !force) return
        if (!force && quiet(now)) return
        val keep = !force && openAt != 0L
        openAt = now
        frame(PolestarTab.OPEN, if (keep) PolestarTab.OPEN_KEEP else PolestarTab.OPEN_FRESH)
    }
    /** the add-on told the menu is closed (only when it was told it is open) */
    fun close() {
        if (openAt == 0L) return
        openAt = 0L
        frame(PolestarTab.CLOSE, PolestarTab.OPEN_FRESH)
    }

    /** entered: the cursor on the shown step, the add-on told at once */
    fun enter(now: Long = System.currentTimeMillis()) {
        cur.enter(rows()); selAt = now
        open(now, force = true)
    }
    /** pm2: Polestar's guide is there for Next / Previous step (the Map room's skip choice) */
    fun canStep(): Boolean = shows() && book.guide?.let { it.have && !it.none } == true
    /** pm2: Next ([next]) / Previous step on the player's press: Polestar's own Engine.Next / Engine.Prev (framed op 24 / 25, stamped
     *  with the guide), a look that skips nothing; false = no guide (nothing sent) */
    fun step(next: Boolean): Boolean {
        val g = book.guide?.takeIf { canStep() } ?: return false
        val op = if (next) PolestarTab.NEXT else PolestarTab.PREV
        steps.addLast(op); while (steps.size > 8) steps.removeFirst()
        frame(op, g.stamp)
        return true
    }
    /** ps8 (the user's pick, 2026-12-01: "Keep the row, read-only: Home keeps showing the live step with a 'looking back' mark"): A on
     *  Home's light blue row while Polestar looks at a done step - Polestar's own Back (framed op 16, stamped with the guide: the add-on
     *  calls Engine.Goto(live), the away banner's Back, or Unskip for a skipped step looked at) on the player's press only; false = no
     *  guide (nothing sent). Recorded in [steps] like Next / Previous (the off-device checks) */
    fun back(): Boolean {
        val g = book.guide?.takeIf { canStep() } ?: return false
        steps.addLast(PolestarTab.BACK); while (steps.size > 8) steps.removeFirst()
        frame(PolestarTab.BACK, g.stamp)
        return true
    }
    /** the path choice (Home's / the Map room's "Choose your path"): the view, and its options asked */
    fun openPath() { cur.openPath(book.route); book.guide?.let { frame(PolestarTab.ROUTE, it.stamp) } }

    /** while a room draws: the answer's wait; while the menu shows there ([active]) the open's keep-alive and the resting step's goals */
    fun tick(now: Long, active: Boolean) {
        send.tick(now)?.let { after ->
            after.next?.let { tap(it) }
            if (after.done && after.why == "lost") {
                note(PolestarTab.LOST_LINE)
                unanswered++; lostAt = now
                if (unanswered == PolestarTab.QUIET_AFTER) log("polestar menu: $unanswered frames unanswered; its own frames wait ${quietMs() / 1000} s")
            }
        }
        if (!active || !shows()) return
        if (quiet(now)) return
        open(now)
        val st = selStep() ?: return
        val g = book.guide ?: return
        if (send.busy || now - selAt < PolestarTab.REST_MS) return
        val key = "${g.stamp}:${st.i}"
        val have = book.stepAt(st.i)
        if (have != 0L && now - have < PolestarTab.STEP_FRESH_MS) return
        if (asked == key && now - askedAt < PolestarTab.STEP_FRESH_MS) return
        asked = key; askedAt = now
        frame(PolestarTab.DESCRIBE, g.stamp, PolestarTab.two(st.i))
    }

    /** what a press leaves to the room: nothing, B out of the menu's list (the room's own way back), Up from its first row */
    enum class Out { NONE, LEAVE, UP_TOP }

    /** one press [k] while the menu shows */
    fun press(k: String, now: Long = System.currentTimeMillis()): Out {
        onPress()
        val g = book.guide
        when (val d = cur.key(k, rows(), picks(), book.route, detail(), g, fight())) {
            PolestarTab.Do.Nothing, PolestarTab.Do.GoalsIn -> {}
            PolestarTab.Do.ToTabs -> return Out.UP_TOP
            PolestarTab.Do.Leave -> return Out.LEAVE
            is PolestarTab.Do.Sel -> selAt = now
            is PolestarTab.Do.Look -> g?.let { frame(PolestarTab.LOOK, it.stamp, PolestarTab.two(d.i)) }
            PolestarTab.Do.Back -> g?.let { frame(PolestarTab.BACK, it.stamp) }
            PolestarTab.Do.Skip -> if (onSkip?.invoke(false) != true) note(PolestarSkip.NO_STEP_LINE)
            PolestarTab.Do.Prev -> if (onSkip?.invoke(true) != true) note(PolestarSkip.NOTHING_LINE)
            PolestarTab.Do.Picker -> { cur.openPicker(picks()); open(now, force = true) }
            PolestarTab.Do.Path -> openPath()
            PolestarTab.Do.AskReset -> cur.openConfirm()
            PolestarTab.Do.Reset -> { g?.let { frame(PolestarTab.RESET, it.stamp) }; cur.toList() }
            PolestarTab.Do.Fold -> { cur.foldOpen = !cur.foldOpen; cur.refresh(rows()) }
            is PolestarTab.Do.Load -> book.list?.let { l -> frame(PolestarTab.LOAD, l.stamp, PolestarTab.two(d.k)); cur.toList() }
            is PolestarTab.Do.Cont -> g?.tabs?.getOrNull(d.t - 1)?.let { t -> frame(PolestarTab.CONTINUE, t.stamp, listOf(d.t)); cur.toList() }
            is PolestarTab.Do.Flip -> g?.tabs?.getOrNull(d.t - 1)?.let { t -> frame(PolestarTab.CONTINUE, t.stamp, listOf(d.t)) }
            is PolestarTab.Do.Choose -> book.route?.let { r -> frame(PolestarTab.CHOOSE, r.stamp, listOf(d.o)); cur.toList() }
            is PolestarTab.Do.Tick -> g?.let { frame(PolestarTab.TICK, it.stamp, PolestarTab.two(d.i) + d.g) }
            is PolestarTab.Do.ToggleFolder -> { if (!cur.folders.add(d.f)) cur.folders.remove(d.f) }
            PolestarTab.Do.Out -> cur.toList()
            is PolestarTab.Do.Refused -> note(d.line)
        }
        return Out.NONE
    }

    /** a touch on one of the pane's rows ([PolestarPane.rowHits]' key): a pick / an option / a goal in its view, the guide bar's
     *  buttons (D7: "bar:change" / "bar:prev" / "bar:next" - the bar selected, then its A / Left / Right), else a list row */
    fun touchRow(key: String, now: Long = System.currentTimeMillis()) {
        when {
            key.startsWith("bar:") -> {
                if (cur.view != PolestarTab.View.LIST && cur.view != PolestarTab.View.GOALS) return
                cur.select(PolestarTab.Row.GuideRow.key); selAt = now
                press(when (key) { "bar:prev" -> "PADDLEFT"; "bar:next" -> "PADDRIGHT"; else -> "PAD1" }, now)
            }
            key.startsWith("p:") -> { if (cur.view != PolestarTab.View.PICKER) return; cur.pickSel(key.removePrefix("p:")) }
            key.startsWith("o:") -> cur.pathSel(key.removePrefix("o:").toIntOrNull() ?: 0)
            key.startsWith("g:") -> { if (cur.view == PolestarTab.View.LIST) cur.toGoals(); cur.goalSel(key.removePrefix("g:").toIntOrNull() ?: 0) }
            else -> { cur.select(key); selAt = now }
        }
    }
}
