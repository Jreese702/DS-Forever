package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View

/**
 * THE TALENTS ROOM (spells session), a page of the Spellbook room: UI Art's SPEC (wow-companion-design/talents/SPEC.md), built
 * with its kit calls and its numbers. The user's picks 2026-09-30: "A, one school at a time", "See and learn".
 *
 * The school tabs across the top, ONE school's talents on its own picture at finger size (84 px, all seven rows at once; a longer
 * tree scrolls), the chosen talent as a card on the right (its ranks, words, requirements) with its one action pair and one line that
 * says what waits or why a button is grey, Undo / Apply at the foot, and the two boxes (Apply, Undo) over the room. The look of issue
 * 752, approved from pictures by the user 2026-12-24; what only this room draws is in [TalentKit]. Every name, rank and text is the game's (the addon's `talents` / `talentsel`).
 *
 * WHO DECIDES WHAT: the addon holds the selection and the school on screen (a touch pick is a no-action tap it echoes; Add / Remove
 * wait for that echo, the pad owner's guard); the controller's place and its boxes are the addon's (`talentsctl`); a box opened by
 * TOUCH is this view's own until its A (the one game action) or its B. Taps go out through [onTap] (row, column).
 */
class TalentsView(
    context: Context,
    private val onTap: (row: String, col: Int) -> Unit,
) : View(context), BLeadsHome, RoomKeep {

    /** BottomSync round 2 (RoomKeep): the school shown and the tree's scroll, for a host made again (the add-on's `sch` still wins) */
    override fun keepUi(): Map<String, String> = mapOf("school" to school.toString(), "scroll" to scroll.toString())
    override fun restoreUi(k: Map<String, String>) {
        k["school"]?.toIntOrNull()?.takeIf { it in 1..3 }?.let { show(it) }
        k["scroll"]?.toFloatOrNull()?.let { scroll = it.coerceAtLeast(0f) }
        invalidate()
    }

    private var tree: TalentsModel.Tree? = null
    private var detail: TalentsModel.Detail? = null
    private var ctl: TalentsModel.Ctl? = null
    /** feat/legacy-room (the user's pick: "a door in the Talents room"): the Legacy door's touch; the host shows the Legacy room */
    var onLegacy: (() -> Unit)? = null

    /** the controller drives this page (the Spells room's guest holds it, on the Talents page) */
    var held = false
        set(v) { field = v; invalidate() }

    /** RC3 (Spells' condition, TalentsCtl.press's leaveB): not while the Apply / Undo box is up (B cancels it) */
    override fun bLeadsHome(): Boolean = held && ctl?.box == null

    private var school = 1                      // shown; the addon's echo (`sch`) wins when it comes
    private var touched: Int? = null            // a talent a finger chose, until the addon echoes it
    private var touchBox: String? = null        // "apply" / "undo" opened by touch
    private var applying = false                // an Apply sent by touch, until the game's verdict
    private var scroll = 0f

    // what the document says, worked out once per document and school, never on a draw
    private var placed: List<TalentsModel.Node> = emptyList()                                   // the school on screen
    private var ways: List<Triple<TalentsModel.Node, TalentsModel.Node, Boolean>> = emptyList() // its arrows
    private var ranks: List<String> = emptyList()                                               // "3/5", one per [placed]
    private var rows = 0                        // its rows
    private var maxRows = 0                     // the longest school's: the tiers stand at the same height in all three
    private var putOn = 0                       // points put on, all schools, not applied yet
    private var takenOut = 0                    // points taken out (the game's own window can), not applied yet

    private fun look(t: TalentsModel.Tree) {
        maxRows = (1..3).maxOf { TalentsModel.rows(t, it) }
        putOn = 0; takenOut = 0
        for (ch in TalentsModel.changes(t)) if (ch.to > ch.from) putOn += ch.to - ch.from else takenOut += ch.from - ch.to
        show(school)
    }

    /** the school on screen from now on */
    private fun show(to: Int) {
        school = to
        val t = tree ?: return
        placed = TalentsModel.school(t, to)
        ways = TalentsModel.arrows(t, to)
        ranks = placed.map { "${if (low()) 0 else it.rank}/${it.max}" }
        rows = TalentsModel.rows(t, to)
    }

    // ------------------------------------------------------------------------------------------ the documents

    fun update(t: TalentsModel.Tree) {
        tree = t
        look(t)
        if (touched != null && TalentsModel.find(t, touched!!) == null) touched = null
        clampScroll()
        invalidate()
    }

    fun onDetail(d: TalentsModel.Detail) {
        detail = d
        d.school?.let { show(it) }
        if (touched != null && d.id == touched) touched = null
        followCursor()
        invalidate()
    }

    fun onCtl(c: TalentsModel.Ctl) {
        ctl = c
        invalidate()
    }

    fun onAck(a: TalentsModel.Ack) {
        if (a.endsApply) {
            applying = false
            ctl = ctl?.copy(busy = false)               // the add-on says `busy` with the cursor only: its next move would be the first to clear it
        }
        // issue 694: the spec switch (A or a finger on Primary / Secondary) says what happened for a moment; so does a refused Apply
        val said = if (a.op == "spec") TalentsModel.specNote(a.ok, a.why, a.id) else TalentsModel.applyNote(a)
        if (said != null) {
            specNote = said
            specNoteAt = android.os.SystemClock.uptimeMillis()
            postInvalidateDelayed(SPEC_NOTE_MS + 50)
        }
        invalidate()
    }

    private var specNote: String? = null
    private var specNoteAt = 0L
    private val SPEC_NOTE_MS = 3_000L

    /** L / R step the school tabs across the top now (not while the Apply / Undo box is up: B cancels it) */
    fun shouldersFree(): Boolean = ctl?.box == null && touchBox == null

    /**
     * L / R (the user, 2026-11-25: "...make them so that L and R shift the tabs left and right"; every tabbed room alike): the school
     * before / after, no wrap (the Controller room's LB / RB), from the app's own reader. The same as a finger on that school's tab: the
     * room shows it and the add-on's cursor is told (its PAD_SCHOOL cell, no game action)
     */
    fun shoulder(right: Boolean) {
        val t = tree ?: return
        if (!shouldersFree()) return
        val to = RoomTabRow.step(school - 1, minOf(3, t.schools.size), if (right) 1 else -1) ?: return
        show(to + 1); scroll = 0f; touched = null
        onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_SCHOOL_1 + to)
        invalidate()
    }

    /** the page comes up or goes: nothing a finger left half done stays */
    fun reset() {
        touchBox = null; touched = null; applying = false
        invalidate()
    }

    // ------------------------------------------------------------------------------------------ the numbers (SPEC 2)

    private val size = 84f
    private val split = 700f
    private fun nx(col: Int) = 112f + col * 160f
    /** from row to row: as many rows as the longest school has fit the ground; 104 px at least (then it scrolls), 116 at most */
    private fun pitch() = (span() / (maxRows - 1).coerceAtLeast(1)).coerceIn(104f, 116f)
    /** from the first row's middle to the last one's, as far as the ground has room */
    private fun span() = height - 164f - 135f
    private fun ny(row: Int) = 214f + row * pitch() - scroll
    private fun ground() = RectF(10f, 158f, split - 10f, height - 6f)
    // NO DOOR (the user 2026-09-30: Talents has its own button on the bar): the school tabs span the row again (SPEC 2 as first written)
    // L / R step the schools (the user, 2026-11-25) and the row shows them, L far left and R far right (the user's pick, "Add them": the
    // tabs a little narrower, UiKit.TAB_END_W kept at each end for the glyph, as every tabbed room's row)
    private fun tabRect(i: Int): RectF {
        val x0 = 12f + UiKit.TAB_END_W
        val tw = (width - 2f * x0 - 16f) / 3f
        return RectF(x0 + i * (tw + 8f), 72f, x0 + i * (tw + 8f) + tw, 146f)
    }
    private val specRects = listOf(RectF(330f, 8f, 500f, 54f), RectF(512f, 8f, 762f, 54f))
    /** a finger's reach of a spec tab (they are 46 px tall): up to the edge, a little beside and below, clear of the school tabs and the door */
    private fun specTouch(i: Int) = specRects[i].let { RectF(it.left - 6f, 0f, it.right + 6f, it.bottom + 8f) }
    /** the Legacy door: a third tab right of the spec tabs (the controller's spec 3, TalentsCtl c5) */
    private val legacyDoor = RectF(774f, 8f, 944f, 54f)
    private fun x0() = split + 26f
    private fun x1() = width - 22f
    private fun addRect() = RectF(x0(), 620f, x0() + 245f, 720f)
    private fun removeRect() = RectF(x1() - 245f, 620f, x1(), 720f)
    private fun fy() = height - 118f
    private fun undoRect() = RectF(x0(), fy(), x0() + 245f, fy() + 100f)              // in the two columns of Add Point and Remove
    private fun applyRect() = RectF(x1() - 245f, fy(), x1(), fy() + 100f)

    private fun maxScroll(): Float = ((rows - 1) * pitch() - span()).coerceAtLeast(0f)
    private fun clampScroll() { scroll = scroll.coerceIn(0f, maxScroll()) }

    /** keep the cursor's row in view (SPEC 6: "The grid scrolls to keep the cursor's row in view") */
    private fun followCursor() {
        if (height == 0) return
        val r = cursorNode()?.row ?: return
        val top = r * pitch()
        if (top < scroll) scroll = top
        if (top > scroll + span()) scroll = top - span()
        clampScroll()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        clampScroll(); followCursor()               // both need the height
    }

    // ------------------------------------------------------------------------------------------ what may be done now

    /** the game's talent button is still disabled (no talent point earned): the whole page is greyed and answers nothing */
    private fun low() = tree?.usable == false
    private fun busy() = applying || (ctl?.busy == true)
    private fun blocked() = tree?.combat == true || tree?.editable == false || busy()
    private fun cursorId(): Int? = touched ?: detail?.id
    /** the chosen talent, when it is one of the school ON SCREEN: after a school change the add-on still names the one before */
    private fun cursorNode(): TalentsModel.Node? = tree?.let { t -> cursorId()?.let { TalentsModel.find(t, it) } }?.takeIf { it.school == school }
    /** Add / Remove wait for the echo of the talent a finger chose (the pad owner's guard) */
    private fun echoedHere(): Boolean = touched == null && detail?.id != null && detail?.school == school
    private fun canAdd(): Boolean = !blocked() && !low() && echoedHere() && cursorNode()?.canAdd == true
    /** a point not applied yet, nothing else (the user, 2026-12-24: applied points only come out at a class trainer), when the game lets it go */
    private fun canRemove(): Boolean = !blocked() && !low() && echoedHere() && cursorNode()?.let { it.pending == '+' && it.canRemove } == true
    private fun staged() = tree?.staged == true
    private fun canUndo() = !blocked() && staged()
    private fun canApply() = !blocked() && staged()
    private fun box(): String? = ctl?.box ?: touchBox

    private fun style(): SpellsModel.PadStyle = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> SpellsModel.PadStyle.LTR
        CastSettings.ButtonLayout.PLAYSTATION -> SpellsModel.PadStyle.SHP
        CastSettings.ButtonLayout.NINTENDO -> SpellsModel.PadStyle.REV
    }
    /** the glyph of a face button by the game's position: 5 left (X), 6 top (Y), 7 right (B), 8 bottom (A) */
    private fun glyph(pos: Int) = SpellsModel.combo(SpellsModel.PadSlot(0, 1, 1, pos), style()).button

    // ------------------------------------------------------------------------------------------ drawing

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Theme.ink)
        UiKit.header(c, w, "Talents")
        val t = tree
        val specGroups = t?.specGroups ?: 1
        val focus = if (held && !low()) ctl?.focus else null
        val specAt = ((ctl?.spec ?: 1) - 1).coerceIn(0, 2)
        UiKit.specTab(c, specRects[0], "Primary", active = (t?.specGroup ?: 1) == 1, cursor = focus == "specs" && specAt == 0)
        UiKit.specTab(c, specRects[1], "Secondary", active = t?.specGroup == 2, locked = specGroups < 2, cursor = focus == "specs" && specAt == 1)
        // the Legacy door (the user's pick): a finger or A on the controller's third spec place opens the Legacy room
        UiKit.specTab(c, legacyDoor, "Legacy", active = false, cursor = (held && ctl?.focus == "specs" && specAt == 2))
        UiKit.talentPool(c, w - 16f, 31f, if (low()) 0 else t?.pool?.have ?: 0)

        for (i in 0 until 3) {
            if (t == null) { TalentKit.emptyTab(c, tabRect(i)); continue }
            val s = t.schools.getOrNull(i)
            UiKit.schoolTab(c, tabRect(i), s?.let { Icons.get(it.icon) }, s?.name ?: "", if (low()) 0 else s?.spent ?: 0, i + 1 == school,
                cursor = focus == "schools" && (ctl?.tab ?: 1) == i + 1)
        }
        UiKit.tabEnds(c, tabRect(0), tabRect(2))                   // L / R on the row's outsides, always (the house rule, 15 Oct)

        val g = ground()
        TalentKit.ground(c, g, t?.cls ?: "", TalentsModel.schoolPicture(t?.cls, school) ?: "")
        if (t == null) {
            UiKit.searching(c, g.centerX(), g.centerY() - 120f, "Waiting for the game")
        } else {
            c.save(); c.clipRect(g)
            for ((a, b, lit) in ways) {
                if (a.row == b.row) UiKit.talentArrow(c, nx(a.col!!), ny(a.row!!), nx(b.col!!), ny(b.row!!), size, lit)
                else TalentKit.way(c, nx(b.col!!), ny(a.row!!), ny(b.row!!), size, lit)
            }
            val cursor = cursorId()
            for (i in placed.indices) {
                val n = placed[i]
                val cy = ny(n.row!!)
                // SPEC 2: "Draw a talent only while its square is inside ground"
                if (cy - size / 2f < g.top || cy + size / 2f > g.bottom) continue
                val st = when {
                    low() -> UiKit.Talent.LOCKED
                    n.pending == '+' -> UiKit.Talent.STAGED
                    else -> when (n.state) {
                        TalentsModel.State.FULL -> UiKit.Talent.FULL
                        TalentsModel.State.PART -> UiKit.Talent.PART
                        TalentsModel.State.OPEN -> UiKit.Talent.OPEN
                        TalentsModel.State.LOCKED -> UiKit.Talent.LOCKED
                        TalentsModel.State.GREY -> UiKit.Talent.GREY
                    }
                }
                // the room's ONE cursor: on the grid only (UI Art's sample: not while the tabs or the foot hold it), none below level 10
                val chosen = n.id == cursor && !low() && (focus == null || focus == "grid")
                TalentKit.talent(c, nx(n.col!!), cy, size, Icons.get(n.icon), ranks[i], st, chosen, removed = n.pending == '-')
            }
            // the arrows' heads last: over the talents and the cursor, so the way from one to the next is always seen
            for ((a, b, lit) in ways) {
                val y = ny(b.row!!) - size / 2f
                if (a.row != b.row && y - 20f > g.top && y + size <= g.bottom) TalentKit.wayHead(c, nx(b.col!!), y, lit)
            }
            c.restore()
            val all = maxScroll() + span()
            if (maxScroll() > 1f) UiKit.scrollBar(c, RectF(split - 30f, 170f, split - 16f, h - 18f), scroll / all, (scroll + span()) / all)
        }

        UiKit.pane(c, RectF(split, 158f, w, h), right = true)
        // the foot stands on a plate of its own: Undo and Apply are for the whole tree, not for the talent above
        TalentKit.fill(c, split, h - 135f, w, h, Theme.panel)
        TalentKit.fill(c, split, h - 136f, w, h - 134f, Theme.bronzeDim)
        UiKit.paneDivider(c, split, 158f, h)
        if (t != null && !low()) card(c, t)
        if (t != null) foot(c, focus)
        specLine(c, g)
        if (low()) lockedCover(c, w, h)

        when (box()) {
            "apply" -> applyBox(c, w, h)
            "undo" -> undoBox(c, w, h)
        }
    }

    /**
     * NOT OPEN YET (the user 2026-09-30, level 6 Shaman: "they should just be Greyed out until its actually available in the game otherwise
     * its confusing"): the page under the header greyed as the game's dialogs grey what is behind them, and the game's own line in the middle.
     * No cursor is drawn and no touch answers; the controller's presses are swallowed by the addon, B still leads Home.
     */
    private fun lockedCover(c: Canvas, w: Float, h: Float) {
        UiKit.cover(c, RectF(0f, 62f, w, h), 0.7f)
        val t = tree
        val line = t?.lockText ?: "This feature becomes available at level ${t?.unlockLevel ?: 10}."
        val r = RectF(w / 2f - 360f, h / 2f - 110f, w / 2f + 360f, h / 2f + 110f)
        UiKit.noteBox(c, r)
        UiKit.tex("talent_lock")?.let { c.drawBitmap(it, null, RectF(w / 2f - 25f, r.top + 28f, w / 2f + 25f, r.top + 98f), pPic) }
        UiKit.fitted(line, 32f, 26f, 640f, two = true).draw(c, w / 2f, r.top + 148f, Color.WHITE, Paint.Align.CENTER)
    }
    private val pPic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    // ------------------------------------------------------------------------------------------ the talent's card

    /** one requirement: its picture (the talent's before it, or the school's), the game's words, met or not */
    private class NeedRow(val icon: Int, val text: String, val met: Boolean)
    /** the chosen talent's words laid out once, until the talent, its rank, the language or the theme changes; [high] = all of it */
    private class Words(val d: TalentsModel.Detail, val n: TalentsModel.Node, val room: Int, val lang: String, val theme: ThemeSpec, val face: Typeface,
                        val now: StaticLayout?, val next: StaticLayout?, val needs: List<NeedRow>, val nextTitle: String, val high: Float)
    private var words: Words? = null
    private var wordScroll = 0f                 // a finger's, where even the small size is longer than its place

    private val wordsTop = 174f + UiKit.DETAIL_HEAD + 12f
    private val wordsEnd = 614f
    private val headH = 48f                     // a section's title
    private val gap = 14f                       // over it

    /** points of [n] wait for Apply */
    private fun changed(n: TalentsModel.Node) = n.active != null && n.active != n.rank

    private fun lay(s: String, size: Float, room: Int): StaticLayout {
        val said = Tr.span(s)
        return StaticLayout.Builder.obtain(said, 0, said.length, TextPaint(UiKit.bodyPaint(size)), room.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).build()
    }

    /** the words of [n]: 24 px, down to 20 for a long text */
    private fun wordsOf(t: TalentsModel.Tree, d: TalentsModel.Detail, n: TalentsModel.Node, room: Int): Words {
        words?.let {
            if (it.d === d && it.n === n && it.room == room && it.lang == Tr.lang() && it.theme === Theme.cur && it.face === UiKit.body) return it
            if (it.n.id != n.id) wordScroll = 0f
        }
        val needs = ArrayList<NeedRow>()
        for (need in d.needs) {
            val by = d.from.firstOrNull { f -> !f.name.isNullOrEmpty() && need.text.contains(f.name) }
            val icon = by?.let { TalentsModel.find(t, it.id)?.icon }
                ?: t.schools.firstOrNull { it.name.isNotEmpty() && need.text.contains(it.name) }?.icon ?: 0
            needs.add(NeedRow(icon, need.text, need.met))
        }
        // a talent before this one that no requirement line names
        for (f in d.from) if (!f.name.isNullOrEmpty() && d.needs.none { it.text.contains(f.name) })
            needs.add(NeedRow(TalentsModel.find(t, f.id)?.icon ?: 0, f.name, f.met))
        val coming = d.next?.takeIf { n.rank < n.max }              // no next rank once the last one is in
        // the game's "Next rank:", a title here: without its colon
        val nextTitle = Tr.t("Next rank:").trimEnd(':', ' ', '\u00a0')
        var size = 24f
        while (true) {
            val now = d.text?.let { lay(it, size, room) }
            val next = coming?.let { lay(it, size, room) }
            val all = (now?.height ?: 0) + (next?.let { gap + headH + 8f + it.height } ?: 0f) +
                (if (needs.isEmpty()) 0f else gap + headH + 6f + needs.size * TalentKit.NEED_ROW) +
                (if (changed(n)) gap + headH + 6f + 40f else if (n.rank >= n.max) gap + 30f else 0f)
            if (all <= wordsEnd - wordsTop || size <= 20f)
                return Words(d, n, room, Tr.lang(), Theme.cur, UiKit.body, now, next, needs, nextTitle, all).also { words = it }
            size -= 2f
        }
    }

    private fun section(c: Canvas, x0: Float, y: Float, x1: Float, title: String): Float {
        UiKit.sectionTitle(c, RectF(x0, y, x1, y + headH), title)
        return y + headH
    }

    /** this rank, the next one, what it still needs, the change that waits; a longer text than its place moves under a finger */
    private fun cardWords(c: Canvas, t: TalentsModel.Tree, d: TalentsModel.Detail, n: TalentsModel.Node, x0: Float, x1: Float) {
        val w = wordsOf(t, d, n, (x1 - x0).toInt())
        val over = (w.high - (wordsEnd - wordsTop)).coerceAtLeast(0f)
        wordScroll = wordScroll.coerceIn(0f, over)
        var y = wordsTop - wordScroll
        c.save(); c.clipRect(x0 - 8f, wordsTop - 4f, x1 + 8f, wordsEnd)
        w.now?.let { c.save(); c.translate(x0, y); it.draw(c); c.restore(); y += it.height }
        w.next?.let {
            y = section(c, x0, y + gap, x1, w.nextTitle) + 8f
            c.save(); c.translate(x0, y); it.draw(c); c.restore(); y += it.height
        }
        if (w.needs.isNotEmpty()) {
            y = section(c, x0, y + gap, x1, "Requirements") + 6f
            for (r in w.needs) { TalentKit.need(c, r.icon, r.text, r.met, x0, y, x1); y += TalentKit.NEED_ROW }
        }
        if (changed(n)) {
            y = section(c, x0, y + gap, x1, "Your change") + 6f
            val by = n.rank - (n.active ?: n.rank)
            val colour = if (by > 0) Theme.buffed else Theme.unusable
            val half = (x1 - x0) / 2f - 8f
            UiKit.fitted("Rank ${n.active} to ${n.rank}", 24f, 19f, half).draw(c, x0, y + 20f, colour)
            val said = when (by) { 1 -> "1 point added"; -1 -> "1 point taken out"; else -> if (by > 0) "$by points added" else "${-by} points taken out" }
            UiKit.fitted(said, 24f, 19f, half).draw(c, x1, y + 20f, colour, Paint.Align.RIGHT)
        } else if (n.rank >= n.max)
            UiKit.fitted("This talent is at its highest rank", 23f, 19f, x1 - x0).draw(c, x0, y + gap + 15f, Theme.gold)
        c.restore()
        if (over - wordScroll > 1f) UiKit.moreBelow(c, x0 - 8f, x1 + 8f, wordsEnd, if (Theme.classic) Color.rgb(38, 25, 18) else Theme.ink)
    }

    /** the chosen talent on the right: its head with the ranks, its words, Add Point / Remove and the one line under them */
    private fun card(c: Canvas, t: TalentsModel.Tree) {
        val x0 = x0(); val x1 = x1()
        val n = cursorNode()
        if (n == null) UiKit.emptyState(c, RectF(x0, 174f, x1, 608f), null, "Choose a talent")
        else {
            val cy = UiKit.detailHead(c, x0, 174f, x1, Icons.get(n.icon), n.name ?: "", Color.WHITE, steady = true)
            val inForce = n.active ?: n.rank
            val x = x0 + UiKit.DETAIL_WORDS
            val said = UiKit.fitted("Rank ${n.rank}/${n.max}", 23f, 19f, x1 - x)
            val end = TalentKit.rankCells(c, x, cy, n.rank, inForce, n.max, x1 - x - said.width - 14f)
            said.draw(c, end + 14f, cy, if (n.rank > inForce) Theme.buffed else if (n.rank < inForce) Theme.unusable else Theme.gold)
            // the texts are the selected talent's, from the addon's echo: shown once it is THIS talent's
            detail?.takeIf { it.id == n.id }?.let { cardWords(c, t, it, n, x0, x1) }
        }
        val s = UiKit.wordSize(addRect(), "Add Point", "Remove")
        UiKit.button(c, addRect(), "Add Point", glyph(8), press.state("add", canAdd()), words = s)
        UiKit.button(c, removeRect(), "Remove", glyph(6), press.state("remove", canRemove()), words = s)
        status(t, n)?.let { (line, colour) -> UiKit.reason(c, line, (x0 + x1) / 2f, 758f, x1 - x0, align = Paint.Align.CENTER, colour = colour) }
    }

    /** the one line under Add Point / Remove and its colour: what is under way, why nothing can be done, or what still waits for Apply */
    private fun status(t: TalentsModel.Tree, n: TalentsModel.Node?): Pair<String, Int>? = when {
        // the old add-on still runs: its cursor is on Reset, which this page no longer has, and A there takes every point out
        ctl?.focus == "foot" && ctl?.foot == 2 -> "Reload the game to finish the update" to Theme.gold
        busy() -> "Applying your talents" to Theme.textDim
        t.combat -> "Not in combat" to Theme.textDim
        t.editable == false -> t.whyNot?.let { it to Theme.textDim }
        putOn + takenOut > 0 -> waiting() to Theme.buffed
        n == null -> null
        n.rank < n.max && t.pool != null && t.pool.have == 0 -> "No talent points left" to Theme.unusable
        // both buttons grey on a full talent: where its points can come out (never on a talent that still takes a point)
        n.rank >= n.max && (n.active ?: n.rank) > 0 -> "Applied points only come out at a class trainer" to Theme.textDim
        else -> null
    }

    /** what waits for Apply, in words */
    private fun waiting() = when {
        putOn > 0 && takenOut > 0 -> "$putOn added, $takenOut taken out, not applied yet"
        putOn > 0 -> if (putOn == 1) "1 point not applied yet" else "$putOn points not applied yet"
        else -> if (takenOut == 1) "1 point taken out, not applied yet" else "$takenOut points taken out, not applied yet"
    }

    /** Undo (it takes back the points that wait for Apply, nothing else) and Apply, their words at one size */
    private fun foot(c: Canvas, focus: String?) {
        val u = undoRect(); val a = applyRect()
        val s = UiKit.wordSize(u, "Undo", "Apply")
        TalentKit.undo(c, u, press.state("undo", canUndo()), s)
        UiKit.button(c, a, "Apply", glyph(5), press.state("apply", canApply()), words = s)
        // a little inside the button: the cursor's frame stays clear of the other one
        if (focus == "foot") (when (ctl?.foot) { 1 -> u; 3 -> a; else -> null })?.let { it.inset(7f, 5f); UiKit.focus(c, it) }
    }

    /**
     * the answer to a press on a spec tab ([onAck]), at the foot of the talents' ground [g], on a dark plate (Chat's notice). Review of issue
     * 743 (2026-12-22): it was drawn before the two panes, and they covered it: a refused switch looked like no answer at all, A's too
     */
    private fun specLine(c: Canvas, g: RectF) {
        val line = specNote?.takeIf { android.os.SystemClock.uptimeMillis() - specNoteAt < SPEC_NOTE_MS } ?: return
        val said = UiKit.fitted(line, 26f, 18f, g.width() - 80f)
        val half = said.width / 2f + 24f
        val r = RectF(g.centerX() - half, g.bottom - 60f, g.centerX() + half, g.bottom - 12f)
        specPlate.color = Color.argb(230, 9, 8, 8)
        c.drawRoundRect(r, 10f, 10f, specPlate)
        said.draw(c, r.centerX(), r.centerY(), Theme.gold, Paint.Align.CENTER)
    }
    private val specPlate = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun boxButtons(r: RectF): Pair<RectF, RectF> {
        val cx = width / 2f
        val top = r.bottom - 50f - 111f
        return RectF(cx - 14f - 380f, top, cx - 14f, top + 111f) to RectF(cx + 14f, top, cx + 14f + 380f, top + 111f)
    }

    private fun applyBoxRect(lines: Int) = RectF((width - 1040f) / 2f, 150f, (width + 1040f) / 2f, 150f + 250f + lines * 52f + 150f)
    private fun undoBoxRect() = RectF((width - 1040f) / 2f, 230f, (width + 1040f) / 2f, 600f)

    /** the Apply box (SPEC 4): one line per changed talent in the tree's order, at most 6 then "and n more", the points */
    private fun applyBox(c: Canvas, w: Float, h: Float) {
        val t = tree ?: return
        UiKit.cover(c, RectF(0f, 0f, w, h))
        val all = TalentsModel.changes(t).sortedWith(compareBy(
            { TalentsModel.find(t, it.id)?.school ?: 9 }, { TalentsModel.find(t, it.id)?.row ?: 99 }, { TalentsModel.find(t, it.id)?.col ?: 9 }))
        val shown = all.take(6)
        val lines = shown.size + if (all.size > 6) 1 else 0
        val r = applyBoxRect(lines)
        UiKit.dialog(c, r)
        UiKit.fitted("Apply these talent changes?", 36f, 26f, r.width() - 120f).draw(c, w / 2f, r.top + 88f, Color.WHITE, Paint.Align.CENTER)
        var y = r.top + 170f
        val room = r.width() - 340f - 160f
        for (ch in shown) {
            TalentsModel.find(t, ch.id)?.let { UiKit.framed(c, Icons.get(it.icon), r.left + 108f, y - 23f, 46f) }
            UiKit.fitted(ch.name, 28f, 22f, room).draw(c, r.left + 170f, y, Theme.text)
            val pv = UiKit.numberPaint(28f, if (ch.to < ch.from) Theme.unusable else Theme.buffed).apply { textAlign = Paint.Align.RIGHT }
            c.drawText("${ch.from}  >  ${ch.to}", r.right - 170f, y - (pv.ascent() + pv.descent()) / 2f, pv)
            y += 52f
        }
        if (all.size > 6) {
            UiKit.fitted("and ${all.size - 6} more", 28f, 22f, room).draw(c, r.left + 170f, y, Theme.text)
            y += 52f
        }
        val left = t.pool?.have ?: 0
        val sum = if (takenOut > 0) "$putOn added, $takenOut taken out, $left left unspent"
            else "$putOn ${if (putOn == 1) "point" else "points"} spent, $left left unspent"
        UiKit.fitted(sum, 24f, 19f, r.width() - 120f).draw(c, w / 2f, y + 9f, Theme.dim, Paint.Align.CENTER)
        val (a, b) = boxButtons(r)
        UiKit.button(c, a, "Apply", glyph(8), press.state("boxA"))
        UiKit.button(c, b, "Cancel", glyph(7), press.state("boxB"))
    }

    /** the Undo box, in the game's own words (TALENT_FRAME_CONFIRM_CLOSE, CONTINUE / CANCEL) */
    private fun undoBox(c: Canvas, w: Float, h: Float) {
        val t = tree ?: return
        UiKit.cover(c, RectF(0f, 0f, w, h))
        val r = undoBoxRect()
        UiKit.dialog(c, r)
        UiKit.fitted("You will lose any pending changes if you continue.", 32f, 26f, r.width() - 120f, two = true)
            .draw(c, w / 2f, r.top + 99f, Color.WHITE, Paint.Align.CENTER)
        val names = t.nodes.filter { it.pending != null }.mapNotNull { it.name }.joinToString(", ")
        UiKit.fitted(names, 26f, 21f, r.width() - 120f).draw(c, w / 2f, r.top + 159f, Theme.dim, Paint.Align.CENTER)
        val (a, b) = boxButtons(r)
        UiKit.button(c, a, "Continue", glyph(8), press.state("boxA"))
        UiKit.button(c, b, "Cancel", glyph(7), press.state("boxB"))
    }

    // ------------------------------------------------------------------------------------------ touch

    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false

    // PRESS FEEDBACK (the user 2026-10-07, Interact's recipe): a button a finger holds is DOWN, and stays DOWN 160 ms after the tap;
    // the controller's press pushes in the button it works AT ONCE (TalentsCtl's keys: on the grid A Add Point, Y Remove; on the foot
    // A the chosen one; in a box A its yes, B Cancel). Display only.
    private val press = PressFeedback(this).also { it.padTarget = { key -> padButton(key) } }

    private fun padButton(key: String): String? {
        val c = ctl ?: return null
        if (!held || low()) return null
        if (box() != null) return when (key) { "PAD1" -> "boxA"; "PAD2" -> "boxB"; else -> null }
        return when (c.focus) {
            "grid" -> when (key) { "PAD1" -> if (canAdd()) "add" else null; "PAD4" -> if (canRemove()) "remove" else null; else -> null }
            "foot" -> if (key != "PAD1") null else when (c.foot) {
                1 -> if (canUndo()) "undo" else null
                3 -> if (canApply()) "apply" else null
                else -> null
            }
            else -> null
        }
    }

    /** the button under a finger (a box's two, or the page's four when they can act), or null */
    private fun buttonAt(x: Float, y: Float): String? {
        val t = tree ?: return null
        if (low()) return null
        box()?.let { which ->
            val n = TalentsModel.changes(t).size
            val r = if (which == "apply") applyBoxRect(n.coerceAtMost(6) + if (n > 6) 1 else 0) else undoBoxRect()
            val (a, b) = boxButtons(r)
            return if (a.contains(x, y)) "boxA" else if (b.contains(x, y)) "boxB" else null
        }
        return when {
            addRect().contains(x, y) && canAdd() -> "add"
            removeRect().contains(x, y) && canRemove() -> "remove"
            undoRect().contains(x, y) && canUndo() -> "undo"
            applyRect().contains(x, y) && canApply() -> "apply"
            else -> null
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastY = e.y; dragging = false; press.finger(buttonAt(e.x, e.y)); return true }
            MotionEvent.ACTION_MOVE -> {
                if (box() == null && !low() && (dragging || kotlin.math.abs(e.y - downY) > 24f)) {
                    if (ground().contains(downX, downY)) { dragging = true; scroll -= e.y - lastY; clampScroll(); invalidate() }
                    // a talent's words, where they are longer than their place (the draw keeps them in it)
                    else if (downX > split && downY in wordsTop..wordsEnd) { dragging = true; wordScroll -= e.y - lastY; invalidate() }
                }
                if (dragging || kotlin.math.abs(e.x - downX) > 24f || kotlin.math.abs(e.y - downY) > 24f) press.finger(null)
                lastY = e.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                val on = buttonAt(e.x, e.y)
                press.lift(!dragging && on != null)
                if (!dragging) tap(e.x, e.y)
                dragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> { press.finger(null); dragging = false; return true }
        }
        return super.onTouchEvent(e)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        press.setActive(isShown)
    }

    override fun onDetachedFromWindow() {
        press.setActive(false)
        super.onDetachedFromWindow()
    }

    private fun tap(x: Float, y: Float) {
        // the Legacy door answers even before talents open (Legacy says its own lock)
        if (box() == null && legacyDoor.contains(x, y)) { onLegacy?.invoke(); return }
        val t = tree ?: return
        if (low()) return                       // greyed: nothing on the page answers
        // a box over the room: only its two buttons answer
        box()?.let { which ->
            val r = if (which == "apply") applyBoxRect(TalentsModel.changes(t).size.coerceAtMost(6) + if (TalentsModel.changes(t).size > 6) 1 else 0)
                    else undoBoxRect()
            val (a, b) = boxButtons(r)
            if (a.contains(x, y)) {
                if (which == "apply") { applying = true; onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_APPLY) }
                else onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_UNDO)
                touchBox = null
            } else if (b.contains(x, y)) {
                if (ctl?.box != null) onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_CLOSE_BOX)
                touchBox = null
            }
            invalidate()
            return
        }
        // 2026-12-21, issue 743 (the tabs did not answer a finger): Primary / Secondary do what A on them does, at once; the add-on switches or
        // says why ([onAck]). It reads these columns as the tabs on its Talents page only, so a room that does not hold the controller asks
        // for that page first (as entering the room does; never in a fight)
        for (i in 0..1) if (specTouch(i).contains(x, y)) {
            if (!held && !t.combat) onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_OPEN)
            onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_SPEC_1 + i)
            return
        }
        for (i in 0 until 3) if (tabRect(i).contains(x, y) && i < t.schools.size) {
            if (school != i + 1) { show(i + 1); scroll = 0f; touched = null }
            onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_SCHOOL_1 + i)
            invalidate()
            return
        }
        val g = ground()
        if (g.contains(x, y)) {
            for (n in placed) {
                val cx = nx(n.col!!); val cy = ny(n.row!!)
                if (x in cx - size / 2f - 20f..cx + size / 2f + 20f && kotlin.math.abs(y - cy) <= minOf(size / 2f + 16f, pitch() / 2f)) {
                    val cell = TalentsModel.cell(n.col, n.row) ?: return
                    // chosen already and nothing on its way: the add-on need not say it again, the buttons stay live
                    if (touched != null || detail?.id != n.id || detail?.school != school) touched = n.id
                    onTap(TalentsModel.ROW_CELLS, cell)
                    invalidate()
                    return
                }
            }
            return
        }
        when {
            addRect().contains(x, y) && canAdd() -> onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_ADD)
            removeRect().contains(x, y) && canRemove() -> onTap(TalentsModel.ROW_ACTIONS, TalentsModel.PAD_REMOVE)
            undoRect().contains(x, y) && canUndo() -> touchBox = "undo"
            applyRect().contains(x, y) && canApply() -> touchBox = "apply"
        }
        invalidate()
    }
}
