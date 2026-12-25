package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View

/**
 * THE LEGACY ROOM (feat/legacy-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages."; the picks:
 * "Own room" with Trees / Challenges / Rewards, "All 3 pages, in steps"). Built with the kit's pieces in the Talents room's own numbers
 * (UI Art's SPEC for talents), so the two rooms read as one family:
 *   TREES       the three trees as tabs (the game's names, each with its points spent), ONE tree's talents on its 4 x 4 grid, the chosen
 *               talent's own words on the right with Add Point / Remove, Undo / Apply at the foot, the Apply / Undo boxes.
 *   CHALLENGES  the points line and bar (Legacy Points earned of all there are now), the categories on the left (the class's own open
 *               first), the category's challenges on the right (done = earned by THIS character, progress on the rest, 1 point each).
 *   REWARDS     the reward track as the game lays it (four cards at 12 / 38 / 63 / 88 %), the chosen card's words under it.
 * Greyed with the game's own line until Legacy is unlocked. Every word and number is the game's (the add-on's `legacy` documents).
 *
 * WHO DECIDES WHAT: the add-on holds the section, the tree, the chosen talent and category (a touch is a no-action pick it echoes; Add /
 * Remove wait for the echo, the Talents room's guard), and the controller's place and boxes (`legacyctl`). Touch taps go out through
 * [onTap] (the shared `talents` / `talentn` rows, the Legacy room's while the Spells guest is on its Legacy page = [held]); before that
 * a touch only asks the room to open ([onOpen]). A box opened by TOUCH is this view's own until its A or B.
 */
class LegacyView(
    context: Context,
    private val onTap: (row: String, col: Int) -> Unit,
    private val onOpen: () -> Unit,
) : View(context), BLeadsHome {

    private var room: LegacyModel.Room? = null
    private var detail: LegacyModel.Detail? = null
    private var ctl: LegacyModel.Ctl? = null
    /** the controller drives this room (the Spells guest holds it, on its Legacy page): touch taps reach the Legacy room then */
    var held = false
        set(v) { field = v; invalidate() }

    override fun bLeadsHome(): Boolean = held && ctl?.box == null

    private var touched: Int? = null            // a talent a finger chose, until the add-on echoes it
    private var touchBox: String? = null        // "apply" / "undo" opened by touch
    private var applying = false
    private var cardPick: Int? = null           // a reward card a finger chose (display only)
    private var itemPick: Int? = null           // a challenge a finger chose (display only)
    private var catScroll = 0f
    private var listScroll = 0f

    // ------------------------------------------------------------------------------------------ the documents

    fun update(r: LegacyModel.Room) {
        val sectionMoved = room?.section != r.section
        room = r
        if (touched != null && LegacyModel.find(r, touched!!) == null) touched = null
        if (sectionMoved) { itemPick = null; cardPick = null }
        invalidate()
    }

    fun onDetail(d: LegacyModel.Detail) {
        detail = d
        if (touched != null && d.id == touched) touched = null
        invalidate()
    }

    fun onCtl(c: LegacyModel.Ctl) {
        if (ctl?.item != c.item || ctl?.focus != c.focus) itemPick = null
        if (ctl?.card != c.card || ctl?.focus != c.focus) cardPick = null
        ctl = c
        followCursor()
        invalidate()
    }

    fun onAck(a: LegacyModel.Ack) {
        if (a.endsApply) {
            applying = false
            ctl = ctl?.copy(busy = false)               // the add-on says `busy` with the cursor only: its next move would be the first to clear it
            // a refused Apply says so for a moment (a fight has its own line there already)
            if (!a.ok && a.why != "combat") {
                refused = TalentsModel.applyRefused(a.why)
                refusedAt = android.os.SystemClock.uptimeMillis()
                postInvalidateDelayed(NOTE_MS + 50)
            }
        }
        invalidate()
    }

    private var refused: String? = null
    private var refusedAt = 0L
    private val NOTE_MS = 3_000L

    fun shouldersFree(): Boolean = box() == null

    /** L / R: the section before / after, no wrap (every tabbed room's rule), as a finger on that tab */
    fun shoulder(right: Boolean) {
        val r = room ?: return
        if (!shouldersFree() || !held || low()) return
        val to = RoomTabRow.step(r.section - 1, 3, if (right) 1 else -1) ?: return
        onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_SECTION_1 + to)
    }

    /** the room comes up or goes: nothing a finger left half done stays */
    fun reset() {
        touchBox = null; touched = null; applying = false; cardPick = null; itemPick = null
        invalidate()
    }

    // ------------------------------------------------------------------------------------------ the numbers

    private val size = 92f
    private val split = 700f
    private val catSplit = 430f
    private fun tabRect(i: Int): RectF {
        val x0 = 12f + UiKit.TAB_END_W
        val tw = (width - 2f * x0 - 16f) / 3f
        return RectF(x0 + i * (tw + 8f), 72f, x0 + i * (tw + 8f) + tw, 146f)
    }
    private fun treeTab(i: Int): RectF {
        val tw = (split - 20f - 16f) / 3f
        return RectF(10f + i * (tw + 8f), 156f, 10f + i * (tw + 8f) + tw, 230f)
    }
    private fun ground() = RectF(10f, 240f, split - 10f, height - 6f)
    private fun nx(col: Int) = ground().left + 110f + col * 160f
    private fun ny(row: Int) = ground().top + 90f + row * 150f
    private fun x0() = split + 26f
    private fun x1() = width - 22f
    private fun addRect() = RectF(x0(), 620f, x0() + 245f, 720f)
    private fun removeRect() = RectF(x1() - 245f, 620f, x1(), 720f)
    private fun fy() = height - 118f
    private fun undoRect() = RectF(x0(), fy(), x0() + 100f, fy() + 100f)
    private fun applyRect() = RectF(x1() - 260f, fy(), x1(), fy() + 100f)
    // challenges
    private val catTop = 214f
    private val catH = 62f
    private fun catBox() = RectF(10f, catTop, catSplit - 6f, height - 70f)
    private fun catRect(i: Int) = RectF(14f, catTop + 8f + i * catH - catScroll, catSplit - 10f, catTop + 8f + i * catH + 60f - catScroll)
    private fun listBox() = RectF(catSplit, catTop, width - 10f, height - 70f)
    private val itemH = 160f
    private fun itemRect(i: Int) = RectF(catSplit + 16f, catTop + 18f + i * itemH - listScroll, width - 26f, catTop + 18f + i * itemH + 150f - listScroll)
    // rewards
    private fun bar() = RectF(40f, 330f, width - 40f, 366f)
    private fun cardRect(i: Int): RectF {
        val cx = bar().left + bar().width() * LegacyModel.CARD_AT.getOrElse(i) { 0.5f }
        return RectF(cx - 135f, 400f, cx + 135f, 700f)
    }

    private fun followCursor() {
        val c = ctl ?: return
        if (c.focus == "cats") {
            val top = (c.row - 1) * catH
            val view = catBox().height() - 20f
            if (top < catScroll) catScroll = top
            if (top + catH > catScroll + view) catScroll = top + catH - view
        }
        if (c.focus == "list") {
            val top = (c.item - 1) * itemH
            val view = listBox().height() - 30f
            if (top < listScroll) listScroll = top
            if (top + itemH > listScroll + view) listScroll = top + itemH - view
        }
        clampScrolls()
    }
    private fun clampScrolls() {
        val r = room
        catScroll = catScroll.coerceIn(0f, ((r?.cats?.size ?: 0) * catH - (catBox().height() - 20f)).coerceAtLeast(0f))
        listScroll = listScroll.coerceIn(0f, ((r?.challenges?.size ?: 0) * itemH - (listBox().height() - 30f)).coerceAtLeast(0f))
    }

    // ------------------------------------------------------------------------------------------ what may be done now

    private fun low() = room?.unlocked == false
    private fun busy() = applying || ctl?.busy == true
    private fun blocked() = room?.editable == false || busy()
    /** a fight (the user's pick 2026-12-08: "Allow staging, block Apply"): Add, Remove and Undo still go; Apply waits (a finger on it
     *  asks the add-on anyway, which answers with the red pulse) */
    private fun fight() = room?.combat == true
    private fun cursorId(): Int? = touched ?: detail?.id
    private fun cursorNode(): LegacyModel.Node? = room?.let { r -> cursorId()?.let { LegacyModel.find(r, it) } }
    private fun echoed(): Boolean = touched == null && detail?.id != null
    private fun canAdd() = held && !blocked() && !low() && echoed() && cursorNode()?.canAdd == true
    /** a point not applied yet, nothing else (the user, 2026-12-24: an applied one comes out "only at a trainer"), when the game lets it go */
    private fun canRemove() = held && !blocked() && !low() && echoed() && cursorNode()?.let { unapplied(it) && it.canRemove } == true
    /** (a choice talent's first pick may carry no mark, only a rank over the one in force) */
    private fun unapplied(n: LegacyModel.Node) = n.pending == '+' || (n.pending == null && n.rank > (n.active ?: n.rank))
    private fun staged() = room?.staged == true
    private fun canUndo() = held && !blocked() && staged()
    private fun canApply() = held && !blocked() && !fight() && staged()
    private fun box(): String? = ctl?.box ?: touchBox
    private fun section(): Int = room?.section ?: 1

    private fun style(): SpellsModel.PadStyle = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> SpellsModel.PadStyle.LTR
        CastSettings.ButtonLayout.PLAYSTATION -> SpellsModel.PadStyle.SHP
        CastSettings.ButtonLayout.NINTENDO -> SpellsModel.PadStyle.REV
    }
    /** the glyph of a face button by the game's position: 5 left (X), 6 top (Y), 7 right (B), 8 bottom (A) */
    private fun glyph(pos: Int) = SpellsModel.combo(SpellsModel.PadSlot(0, 1, 1, pos), style()).button

    // ------------------------------------------------------------------------------------------ drawing

    private val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
    private fun cy(p: Paint, y: Float) = y - (p.ascent() + p.descent()) / 2f
    private fun line(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int = Theme.text, max: Float = 9999f, right: Boolean = false,
                     center: Boolean = false) {
        val p = UiKit.bodyPaint(size, col).apply { textAlign = if (right) Paint.Align.RIGHT else if (center) Paint.Align.CENTER else Paint.Align.LEFT }
        c.drawText(TextUtils.ellipsize(Tr.t(s), p, max, TextUtils.TruncateAt.END).toString(), x, cy(p, y), p)
    }
    private fun para(c: Canvas, s: String, x: Float, y: Float, w: Float, p: Paint): Float {
        val sp = Tr.span(s)
        val sl = StaticLayout.Builder.obtain(sp, 0, sp.length, TextPaint(p), w.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).build()
        c.save(); c.translate(x, y); sl.draw(c); c.restore()
        return y + sl.height
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Theme.ink)
        UiKit.header(c, w, "Legacy")
        val r = room
        UiKit.talentPool(c, w - 16f, 31f, if (low()) 0 else r?.pool?.have ?: 0, "Legacy Points")
        val focus = if (held && !low()) ctl?.focus else null
        for (i in 0 until 3) UiKit.tab(c, tabRect(i), LegacyModel.SECTIONS[i], i + 1 == section(), cursor = focus == "sections" && section() == i + 1)
        UiKit.tabEnds(c, tabRect(0), tabRect(2))
        if (r == null) {
            UiKit.searching(c, w / 2f, h / 2f - 60f, "Waiting for the game")
            return
        }
        when (section()) {
            1 -> trees(c, r, focus)
            2 -> challenges(c, r, focus)
            else -> rewards(c, r, focus)
        }
        if (low()) lockedCover(c, w, h)
        when (box()) {
            "apply" -> applyBox(c, w, h)
            "undo" -> undoBox(c, w, h)
        }
    }

    private fun lockedCover(c: Canvas, w: Float, h: Float) {
        UiKit.cover(c, RectF(0f, 62f, w, h), 0.7f)
        val text = room?.lockText ?: LegacyModel.LOCKED_FALLBACK
        UiKit.tex("talent_lock")?.let { c.drawBitmap(it, null, RectF(w / 2f - 27f, h / 2f - 120f, w / 2f + 27f, h / 2f - 42f), bmp) }
        UiKit.fitted(text, 34f, 24f, w - 120f, two = true).draw(c, w / 2f, h / 2f, Color.WHITE, Paint.Align.CENTER)
    }

    // ---------------------------------------------------------------- TREES

    private fun trees(c: Canvas, r: LegacyModel.Room, focus: String?) {
        for (i in 0 until 3) {
            val t = r.trees.getOrNull(i)
            UiKit.schoolTab(c, treeTab(i), t?.let { Icons.get(it.icon) }, t?.name ?: "", if (low()) 0 else t?.spent ?: 0, i + 1 == r.tree,
                cursor = focus == "trees" && r.tree == i + 1)
        }
        val g = ground()
        UiKit.talentGround(c, g, "", "")
        c.save(); c.clipRect(g)
        for ((a, b, lit) in LegacyModel.arrows(r, r.tree)) UiKit.talentArrow(c, nx(a.col!!), ny(a.row!!), nx(b.col!!), ny(b.row!!), size, lit)
        val cursor = cursorId()
        for (n in LegacyModel.tree(r, r.tree)) {
            val st = when {
                low() -> UiKit.Talent.LOCKED
                n.pending == '+' -> UiKit.Talent.STAGED
                else -> when (n.state) {
                    LegacyModel.State.FULL -> UiKit.Talent.FULL
                    LegacyModel.State.PART -> UiKit.Talent.PART
                    LegacyModel.State.OPEN -> UiKit.Talent.OPEN
                    LegacyModel.State.LOCKED -> UiKit.Talent.LOCKED
                    LegacyModel.State.GREY -> UiKit.Talent.GREY
                }
            }
            val chosen = n.id == cursor && !low() && (focus == null || focus == "grid")
            UiKit.talentNode(c, nx(n.col!!), ny(n.row!!), size, Icons.get(n.icon), if (low()) 0 else n.rank, n.max, st, chosen)
        }
        c.restore()
        UiKit.pane(c, RectF(split, 156f, width.toFloat(), height.toFloat()), right = true)
        UiKit.paneDivider(c, split, 156f, height.toFloat())
        if (!low()) detailPane(c)
        foot(c, focus)
    }

    private fun detailPane(c: Canvas) {
        val x0 = x0(); val x1 = x1()
        // the old add-on still runs: its cursor is on Reset, which this page no longer has, and A there takes every point out
        val old = ctl?.focus == "foot" && ctl?.foot == 2
        if (old) UiKit.reason(c, "Reload the game to finish the update", (x0 + x1) / 2f, 748f, x1 - x0, align = Paint.Align.CENTER, colour = Theme.gold)
        val n = cursorNode() ?: return
        Icons.get(n.icon)?.let { c.drawBitmap(it, null, RectF(x0, 178f, x0 + 80f, 258f), bmp) }
        UiKit.fitted(n.name ?: "", 30f, 20f, x1 - x0 - 100f).draw(c, x0 + 100f, 200f, Color.WHITE)
        val notApplied = if (n.pending == '+') n.rank - (n.active ?: 0) else 0
        line(c, "Rank ${n.rank}/${n.max}" + if (notApplied > 0) "  ($notApplied not applied yet)" else "", x0 + 100f, 236f, 22f,
            if (notApplied > 0) Color.rgb(30, 255, 0) else Theme.gold, x1 - x0 - 100f)
        val d = detail
        if (d != null && d.id == n.id) {
            var y = 288f
            d.text?.let { y = para(c, it, x0, y, x1 - x0, UiKit.bodyPaint(24f)) + 18f }
            d.next?.let {
                y = para(c, "Next rank:", x0, y, x1 - x0, UiKit.bodyPaint(23f, Theme.gold)) + 4f
                y = para(c, it, x0, y, x1 - x0, UiKit.bodyPaint(24f)) + 18f
            }
            for (need in d.needs) y = para(c, need.text, x0, y, x1 - x0, UiKit.bodyPaint(21f, if (need.met) Theme.dim else Color.rgb(255, 32, 32))) + 6f
        }
        UiKit.button(c, addRect(), "Add Point", glyph(8), press.state("add", canAdd()))
        UiKit.button(c, removeRect(), "Remove", glyph(6), press.state("remove", canRemove()))
        val said = refused?.takeIf { android.os.SystemClock.uptimeMillis() - refusedAt < NOTE_MS }
        when {
            old -> {}
            fight() -> UiKit.reason(c, "In combat: Apply waits", (x0 + x1) / 2f, 748f, x1 - x0, align = Paint.Align.CENTER)
            said != null -> UiKit.reason(c, said, (x0 + x1) / 2f, 748f, x1 - x0, align = Paint.Align.CENTER, colour = Theme.gold)
            // both buttons grey on a full talent: where its points can come out (never on a talent that still takes a point)
            n.rank >= n.max && n.rank == (n.active ?: n.rank) ->
                UiKit.reason(c, "Applied points only come out at a trainer", (x0 + x1) / 2f, 748f, x1 - x0, align = Paint.Align.CENTER)
        }
    }

    private fun foot(c: Canvas, focus: String?) {
        UiKit.iconButton(c, undoRect(), "talent_undo", press.state("undo", canUndo()))
        UiKit.button(c, applyRect(), "Apply", glyph(5), press.state("apply", canApply()))
        if (focus == "foot") when (ctl?.foot) { 1 -> UiKit.focus(c, undoRect()); 3 -> UiKit.focus(c, applyRect()) }
    }

    private fun boxButtons(r: RectF): Pair<RectF, RectF> {
        val cx = width / 2f
        val top = r.bottom - 50f - 111f
        return RectF(cx - 14f - 380f, top, cx - 14f, top + 111f) to RectF(cx + 14f, top, cx + 14f + 380f, top + 111f)
    }
    private fun applyBoxRect(lines: Int) = RectF((width - 1040f) / 2f, 150f, (width + 1040f) / 2f, 150f + 250f + lines * 52f + 150f)
    private fun undoBoxRect() = RectF((width - 1040f) / 2f, 230f, (width + 1040f) / 2f, 600f)
    private fun applyLines(): Int { val n = room?.let { LegacyModel.changes(it).size } ?: 0; return n.coerceAtMost(6) + if (n > 6) 1 else 0 }

    /** the Apply box: one line per changed talent (its tree's order), at most 6 then "and n more", the points left */
    private fun applyBox(c: Canvas, w: Float, h: Float) {
        val r = room ?: return
        UiKit.cover(c, RectF(0f, 0f, w, h))
        val all = LegacyModel.changes(r).sortedWith(compareBy(
            { LegacyModel.find(r, it.id)?.tree ?: 9 }, { LegacyModel.find(r, it.id)?.row ?: 99 }, { LegacyModel.find(r, it.id)?.col ?: 9 }))
        val shown = all.take(6)
        val box = applyBoxRect(applyLines())
        UiKit.dialog(c, box)
        UiKit.fitted("Apply these Legacy changes?", 36f, 26f, box.width() - 120f).draw(c, w / 2f, box.top + 100f, Color.WHITE, Paint.Align.CENTER)
        var y = box.top + 170f
        val pv = UiKit.numberPaint(28f, Color.rgb(30, 255, 0)).apply { textAlign = Paint.Align.RIGHT }
        for (ch in shown) {
            line(c, ch.name, box.left + 170f, y, 28f, Theme.text, box.width() - 500f)
            c.drawText(Tr.t("${ch.from}  >  ${ch.to}"), box.right - 170f, cy(pv, y), pv)
            y += 52f
        }
        if (all.size > 6) { line(c, "and ${all.size - 6} more", box.left + 170f, y, 28f); y += 52f }
        line(c, "Legacy Points left after this: ${r.pool?.have ?: 0}", w / 2f, y + 18f, 24f, Theme.dim, center = true)
        val (a, b) = boxButtons(box)
        UiKit.button(c, a, "Apply", glyph(8), press.state("boxA"))
        UiKit.button(c, b, "Cancel", glyph(7), press.state("boxB"))
    }

    /** the Undo box, in the game's own words (TALENT_FRAME_CONFIRM_CLOSE) */
    private fun undoBox(c: Canvas, w: Float, h: Float) {
        val r = room ?: return
        UiKit.cover(c, RectF(0f, 0f, w, h))
        val box = undoBoxRect()
        UiKit.dialog(c, box)
        UiKit.fitted("You will lose any pending changes if you continue.", 32f, 26f, box.width() - 120f, two = true)
            .draw(c, w / 2f, box.top + 105f, Color.WHITE, Paint.Align.CENTER)
        line(c, r.nodes.filter { it.pending != null }.mapNotNull { it.name }.joinToString(", "), w / 2f, box.top + 168f, 26f, Theme.dim,
            box.width() - 120f, center = true)
        val (a, b) = boxButtons(box)
        UiKit.button(c, a, "Continue", glyph(8), press.state("boxA"))
        UiKit.button(c, b, "Cancel", glyph(7), press.state("boxB"))
    }

    // ---------------------------------------------------------------- CHALLENGES

    private fun challenges(c: Canvas, r: LegacyModel.Room, focus: String?) {
        val w = width.toFloat()
        line(c, LegacyModel.pointsLine(r), 24f, 180f, 26f, Theme.gold, 280f)
        UiKit.progress(c, RectF(320f, 164f, w - 24f, 196f), if ((r.cap ?: 0) > 0) (r.renown.toFloat() / r.cap!!).coerceIn(0f, 1f) else 0f)
        UiKit.pane(c, catBox())
        c.save(); c.clipRect(catBox())
        for ((i, cat) in r.cats.withIndex()) {
            val rr = catRect(i)
            if (rr.bottom < catBox().top || rr.top > catBox().bottom) continue
            UiKit.listLine(c, rr, cat.id == r.cat)
            val sub = cat.depth > 0
            line(c, (if (cat.kids != null) (if (cat.open) "- " else "+ ") else "") + cat.name, rr.left + 20f + if (sub) 26f else 0f, rr.centerY(), 25f,
                if (sub) Theme.text else Theme.gold, 280f)
            if (cat.count > 0) line(c, "${cat.done}/${cat.count}", rr.right - 16f, rr.centerY(), 22f, Theme.dim, right = true)
            if (focus == "cats" && ctl?.row == i + 1) UiKit.focus(c, rr)
        }
        c.restore()
        UiKit.pane(c, listBox(), right = true)
        if (r.challenges.isEmpty()) {
            line(c, "There are no results with your current filters.", listBox().centerX(), listBox().top + 80f, 24f, Theme.dim, center = true)
        }
        c.save(); c.clipRect(listBox())
        val chosen = itemPick ?: if (focus == "list") ctl?.item else null
        for ((i, ch) in r.challenges.withIndex()) {
            val rr = itemRect(i)
            if (rr.bottom < listBox().top || rr.top > listBox().bottom) continue
            UiKit.listLine(c, rr, chosen == i + 1)
            UiKit.framed(c, Icons.get(ch.icon), rr.left + 10f, rr.top + 22f, 104f, dim = !ch.done)
            line(c, ch.name, rr.left + 132f, rr.top + 38f, 28f, if (ch.done) Color.WHITE else Theme.gold, rr.width() - 260f)
            ch.text?.let { para(c, it, rr.left + 132f, rr.top + 64f, rr.width() - 260f, UiKit.bodyPaint(22f)) }
            if (!ch.done && ch.have != null && ch.need != null && ch.need > 0) {
                UiKit.progress(c, RectF(rr.left + 132f, rr.top + 118f, rr.right - 140f, rr.top + 138f), ch.have.toFloat() / ch.need)
                line(c, "${ch.have} / ${ch.need}", rr.right - 132f, rr.top + 128f, 20f, Theme.dim, right = true)
            }
            val pn = UiKit.numberPaint(34f, if (ch.done) Color.rgb(255, 210, 0) else Theme.dim).apply { textAlign = Paint.Align.CENTER }
            c.drawText("1", rr.right - 60f, cy(pn, rr.top + 60f), pn)
            line(c, "point", rr.right - 60f, rr.top + 98f, 18f, Theme.dim, center = true)
            if (ch.done) UiKit.check(c, rr.right - 60f, rr.top + 128f, 30f, true)
            if (focus == "list" && ctl?.item == i + 1) UiKit.focus(c, rr)
        }
        c.restore()
        UiKit.hints(c, w - 22f, height - 34f, UiKit.backGlyph() to "Home")
    }

    // ---------------------------------------------------------------- REWARDS

    private fun rewards(c: Canvas, r: LegacyModel.Room, focus: String?) {
        val w = width.toFloat()
        line(c, "Progress Track", 24f, 190f, 30f, Theme.gold)
        line(c, LegacyModel.pointsLine(r), w - 24f, 190f, 24f, Theme.dim, right = true)
        val bar = bar()
        val levels = r.rewards.map { it.level }
        val fill = LegacyModel.trackFill(levels, r.renown)
        UiKit.progress(c, bar, fill)
        val chosen = cardPick ?: if (focus == "cards") ctl?.card else null
        val tick = Paint().apply { color = Theme.gold; strokeWidth = 4f }
        for ((i, rw) in r.rewards.take(4).withIndex()) {
            val box = cardRect(i)
            UiKit.card(c, box)
            val got = r.renown >= rw.level
            UiKit.framed(c, Icons.get(rw.icon), box.centerX() - 60f, box.top + 24f, 120f, dim = !got)
            val pn = UiKit.bodyPaint(24f, if (got) Color.WHITE else Theme.dim).apply { textAlign = Paint.Align.CENTER }
            para2(c, rw.name ?: "", box, pn)
            val pa = UiKit.numberPaint(26f, Theme.gold).apply { textAlign = Paint.Align.CENTER }
            c.drawText("${rw.level}", box.centerX(), box.bottom - 24f, pa)
            if (got) UiKit.check(c, box.right - 30f, box.top + 30f, 32f, true)
            if (chosen == i + 1) UiKit.focus(c, box)
            c.drawLine(box.centerX(), bar.top - 10f, box.centerX(), bar.bottom + 10f, tick)
        }
        val pn = UiKit.numberPaint(30f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }
        c.drawText("${r.renown}", bar.left + bar.width() * fill, bar.top - 22f, pn)
        val pane = RectF(16f, 730f, w - 16f, height - 70f)
        UiKit.pane(c, pane, right = true)
        r.rewards.getOrNull((chosen ?: 1) - 1)?.let { rw ->
            var y = 760f
            line(c, rw.name ?: "", 40f, y + 14f, 28f, Color.WHITE, w - 80f)
            y += 46f
            rw.text?.let { para(c, it, 40f, y, w - 80f, UiKit.bodyPaint(24f)) }
        }
        UiKit.hints(c, w - 22f, height - 34f, UiKit.backGlyph() to "Home")
    }

    /** a reward's name, wrapped inside its card under the icon */
    private fun para2(c: Canvas, s: String, box: RectF, p: Paint) {
        val lines = mutableListOf("")
        for (word in Tr.t(s).split(" ")) {
            val t = if (lines.last().isEmpty()) word else lines.last() + " " + word
            if (p.measureText(t) > box.width() - 30f && lines.last().isNotEmpty()) lines.add(word) else lines[lines.size - 1] = t
        }
        var y = box.top + 180f
        for (l in lines.take(3)) { c.drawText(l, box.centerX(), y, p); y += 30f }
    }

    // ------------------------------------------------------------------------------------------ touch

    private val press = PressFeedback(this).also { it.padTarget = { key -> padButton(key) } }

    private fun padButton(key: String): String? {
        val c = ctl ?: return null
        if (!held || low()) return null
        if (box() != null) return when (key) { "PAD1" -> "boxA"; "PAD2" -> "boxB"; else -> null }
        return when (c.focus) {
            "grid" -> when (key) { "PAD1" -> if (canAdd()) "add" else null; "PAD4" -> if (canRemove()) "remove" else null; else -> null }
            "foot" -> if (key != "PAD1") null else when (c.foot) { 1 -> if (canUndo()) "undo" else null
                3 -> if (canApply()) "apply" else null; else -> null }
            else -> null
        }
    }

    private fun buttonAt(x: Float, y: Float): String? {
        if (room == null || low()) return null
        box()?.let { which ->
            val (a, b) = boxButtons(if (which == "apply") applyBoxRect(applyLines()) else undoBoxRect())
            return if (a.contains(x, y)) "boxA" else if (b.contains(x, y)) "boxB" else null
        }
        if (section() != 1) return null
        return when {
            addRect().contains(x, y) && canAdd() -> "add"
            removeRect().contains(x, y) && canRemove() -> "remove"
            undoRect().contains(x, y) && canUndo() -> "undo"
            applyRect().contains(x, y) && canApply() -> "apply"
            else -> null
        }
    }

    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastY = e.y; dragging = false; press.finger(buttonAt(e.x, e.y)); return true }
            MotionEvent.ACTION_MOVE -> {
                if (box() == null && section() == 2 && (dragging || kotlin.math.abs(e.y - downY) > 24f)) {
                    dragging = true
                    if (catBox().contains(downX, downY)) catScroll -= e.y - lastY else if (listBox().contains(downX, downY)) listScroll -= e.y - lastY
                    clampScrolls()
                    invalidate()
                }
                if (dragging || kotlin.math.abs(e.x - downX) > 24f || kotlin.math.abs(e.y - downY) > 24f) press.finger(null)
                lastY = e.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                press.lift(!dragging && buttonAt(e.x, e.y) != null)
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

    /** a finger's tap; true when it went to the add-on (for the tests) */
    fun tap(x: Float, y: Float): Boolean {
        val r = room ?: run { onOpen(); return true }
        if (low()) return false
        // the shared rows are the Legacy room's only while the Spells guest is on its Legacy page: until then a touch asks to open
        if (!held) { onOpen(); return true }
        box()?.let { which ->
            val (a, b) = boxButtons(if (which == "apply") applyBoxRect(applyLines()) else undoBoxRect())
            if (a.contains(x, y)) {
                if (which == "apply") { applying = true; onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_APPLY) }
                else onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_UNDO)
                touchBox = null
            } else if (b.contains(x, y)) {
                if (ctl?.box != null) onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_CLOSE_BOX)
                touchBox = null
            }
            invalidate()
            return true
        }
        for (i in 0 until 3) if (tabRect(i).contains(x, y)) {
            if (section() != i + 1) onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_SECTION_1 + i)
            return true
        }
        when (section()) {
            1 -> {
                for (i in 0 until 3) if (treeTab(i).contains(x, y) && i < r.trees.size) {
                    if (r.tree != i + 1) touched = null
                    onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_TREE_1 + i)
                    invalidate()
                    return true
                }
                if (ground().contains(x, y)) {
                    for (n in LegacyModel.tree(r, r.tree)) {
                        val cx = nx(n.col!!); val cyy = ny(n.row!!)
                        if (x in cx - size / 2f - 20f..cx + size / 2f + 20f && y in cyy - size / 2f - 16f..cyy + size / 2f + 16f) {
                            val cell = LegacyModel.cell(n.col, n.row) ?: return false
                            // chosen already and nothing on its way: the add-on need not say it again, the buttons stay live
                            if (touched != null || detail?.id != n.id) touched = n.id
                            onTap(TalentsModel.ROW_CELLS, cell)
                            invalidate()
                            return true
                        }
                    }
                    return false
                }
                when {
                    addRect().contains(x, y) && canAdd() -> onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_ADD)
                    removeRect().contains(x, y) && canRemove() -> onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_REMOVE)
                    undoRect().contains(x, y) && canUndo() -> touchBox = "undo"
                    applyRect().contains(x, y) && canApply() -> touchBox = "apply"
                    // a fight: the add-on refuses it with the combat answer (Home's red pulse), no game call
                    held && !blocked() && fight() && applyRect().contains(x, y) && staged() -> onTap(TalentsModel.ROW_ACTIONS, LegacyModel.OP_APPLY)
                    else -> return false
                }
                invalidate()
                return true
            }
            2 -> {
                if (catBox().contains(x, y)) {
                    for (i in r.cats.indices) if (catRect(i).contains(x, y)) {
                        val col = LegacyModel.catCell(i) ?: return false
                        onTap(TalentsModel.ROW_CELLS, col)
                        return true
                    }
                    return false
                }
                if (listBox().contains(x, y)) {
                    for (i in r.challenges.indices) if (itemRect(i).contains(x, y)) { itemPick = i + 1; invalidate(); return false }
                }
                return false
            }
            else -> {
                for (i in 0 until minOf(4, r.rewards.size)) if (cardRect(i).contains(x, y)) { cardPick = i + 1; invalidate(); return false }
                return false
            }
        }
    }
}
