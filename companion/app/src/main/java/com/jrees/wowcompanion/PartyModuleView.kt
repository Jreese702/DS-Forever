package com.jrees.wowcompanion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.jrees.wowcompanion.PartyLayout.Box
import kotlin.math.abs

/**
 * PARTY MODE'S HOME MODULE (party_design.md C and the user's decisions 2026-11-11; m134 THE PLAYER / PET ROW: you, with your pet on
 * your right while one is out, on the first row - you the big cell - and the party members under it by the adaptive rule among
 * themselves: [PartyLayout.module]) beside the Select tab, which always stands (off: the way in; on: lit, the B under it, the game's
 * small gold arrow at the pick; not bound: dim with a lock). NO health or mana here (the user: "give up on displaying HP/Mana down
 * there").
 *
 * A plate: the class stripe, the class / role icon, the name in class colour with the level after it, a skull (dead) or a plug
 * (offline); offline / out of range at 0.45 (the shared rng). The pet's
 * plate: its portrait and its name, no stripe and no green dot (m134). The PICKED plate wears the gold UiKit.focus box only - m134 (the
 * user, 2026-11-11: "the a button glyph on them needs to be removed since highlighting it should target and a will be whatever spell is
 * bound"): no A / X / Y chips and no LB + button glyph on the plates; the strip shows what each button casts.
 * TOUCH: a tap = the member's pick cell (the add-on decides: off = Target; another member = the pick moves AND targets it, m134; the
 * picked one = the Touch spell, else Target again); a long press = the player menu; a tap on the tab = on (off / not bound) or off (on).
 *
 * THE SELECT TAB (m134; the user, 2026-11-11: "The side panel around the select button looks like an AI border. It needs to use wow
 * assets and sit outside of the player brand look more like its attached to the side of the screen"): the game's side tab
 * ([UiKit.sideHandle]) flush on the screen's left edge, outside the member band; lit = the game's selected side tab over it.
 */
@SuppressLint("ViewConstructor")
class PartyModuleView(context: Context, private val live: PartyModel.State) : View(context) {
    /** Home sets these with every placement */
    var mode = PartyLayout.Mode.REST
    /** a tap on member [i]'s plate (unit index 0..4) */
    var onCellTap: ((Int) -> Unit)? = null
    /** a long press on member [i]'s plate */
    var onCellLong: ((Int) -> Unit)? = null
    /** the Select tab's tap: true = turn Party mode on, false = off */
    var onTag: ((Boolean) -> Unit)? = null

    /** HUNTER PET BUFFS (the user, 2026-11-30; PartyLayout.petBuffs): Home's answer "the buffs stand between you and your pet now" (a
     *  hunter, a pet out, the switch on, this module on Home's page) - the first row splits you | buffs | pet and the pet loses its
     *  name; false = as before (the single dock's, the previews') */
    var buffsHere: () -> Boolean = { false }
    /** the auras the strip draws (Home's own: the very list the small map drew) */
    var auras: HomeAuras? = null
    /** a tap on the strip: the buff's index in the shown buffs (Home opens the map's buff list on it) */
    var onBuffTap: ((Int) -> Unit)? = null

    /** the tab's look and motion */
    val tab = SelectTab()

    /** movable Home fix round 1: false while Home's edit mode runs - the picked row's gold box is not drawn (the party is never an edit
     *  stop: its box must not read as a second cursor beside edit mode's golden box) */
    var boxShown: () -> Boolean = { true }

    /** movable Home (SPEC section 6 item 9): the chat's column is on the right, so the Select tab stands on the RIGHT screen edge */
    var tabRight = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /** THE PARTY BARS FILL THE AREA (the user's ruling C, 11-22): true while Home's Top-screen slide moves this module's box (set by
     *  HomeView for the slide's length) - the rows follow the box's height every frame ([PartyLayout.rowsFit]), so the plates, their
     *  touches, the notch and the pick grow and shrink with it (no jump between the filled rows and a Party fight's / the rest's) */
    var stretch = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /** PARTY SIZING (2026-11-23): the rows' height Home laid for the player's picks when it is not [mode]'s own (88 at rest with Grows =
     *  Whenever Party mode is on, 64 in a fight with Same size or Grows = Off, 56 with Shrink), null = [mode]'s; such rows size their
     *  parts from their height (PartyLayout.fillIcon / fillName: the rest's look at 64, a Party fight's at 88) */
    var sizedH: Float? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    /** the plates' parts follow the rows' height (a Top fight's fill, a slide, or the picks' own height) */
    private fun sizedParts(): Boolean = PartyLayout.filledParts(mode, stretch) || sizedH != null

    /** the module in this view's own px: the view's left (or, [tabRight], its right) is the screen's edge (the tab's place, m134); a
     *  Party-mode Top fight ([PartyLayout.Mode.FIGHT_TOP]) or a slide ([stretch]): the rows fill the view's height */
    fun module(): PartyLayout.Module {
        val n = live.party?.view?.size ?: 1
        val pet = live.party?.viewPet == true
        val rowH = if ((mode == PartyLayout.Mode.FIGHT_TOP || stretch) && height > 0)
            PartyLayout.rowsFit(PartyModel.rows(n.coerceIn(1, PartyModel.MAX_N), pet).size, height.toFloat()) else sizedH ?: PartyLayout.plateH(mode)
        return PartyLayout.module(mode, n, pet = pet, top = 0f, left = 0f, right = width.toFloat(), tabRight = tabRight, rowH = rowH,
            petBuffs = pet && buffsHere(), filled = sizedParts())
    }

    /** m150: a short word over the module (Smart Res refused in a fight), [NOTE_MS] */
    fun note(s: String) { noteText = s; noteUntil = SystemClock.uptimeMillis() + NOTE_MS; invalidate() }
    private var noteText: String? = null
    private var noteUntil = 0L

    /** a Select press the app's reader saw: the pressed look for 120 ms */
    fun selectPressed() { tab.press(SystemClock.uptimeMillis()); invalidate() }
    /** Home's rest page opened: grouped, the tab's edge pulses (never in a fight) */
    fun homeOpened() { live.party?.let { tab.homeOpened(it.grp, it.fight, SystemClock.uptimeMillis()) }; invalidate() }

    // ------------------------------------------------------------------------------------------------ paint

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val r = RectF()

    private fun RectF.of(b: Box): RectF { set(b.l, b.t, b.r, b.b); return this }

    /** the 1535 polish (the user: "The party mode box ... solid backgrounds and it needs to be way more see through"): standing in single
     *  screen mode's party dock over the game - a see-through well and plates (the words and pictures as they are) */
    var dockGround = false
        set(v) { if (field != v) { field = v; invalidate() } }

    override fun onDraw(c: Canvas) {
        val p = live.party ?: return
        val now = SystemClock.uptimeMillis()
        val m = module()
        if (dockGround) UiKit.dockWell(c, RectF().of(m.well)) else UiKit.module(c, RectF().of(m.well))
        val on = p.onLive
        // m150: the box is counted over the add-on's entries; drawn over the view (a dead pet entry moves the party one on)
        val boxedAt = if (on) p.viewIndex(live.box.coerceIn(1, p.n) - 1) else -1
        val boxed = if (boxShown()) boxedAt else -1
        tab.setLook(SelectTab.lookOf(p), now)
        tab.setNotch(if (on) PartyLayout.notchY(m, boxedAt + 1) else null, now)
        tab.groupSeen(p.grp, p.fight, now)
        // m150: Smart Res armed counts as a res to cast (the soft green edge on a dead member)
        val resOn = p.res || live.cfg?.slots?.values?.any { it != null && it.res && it.k } == true
        val view = p.view
        petBare = m.buffs != null
        var pressing = false
        for ((k, cell) in m.cells.withIndex()) {
            val mem = view.getOrNull(k) ?: continue
            // m150 THE PRESS: the touched plate dips and wears a gold outline while held, easing back out when let go
            val depth = if (k == pressCell) PartyLayout.pressDepth(now, pressDownAt, pressUpAt) else 0f
            // animating only while it eases in or out (a held plate at full depth draws once)
            if (k == pressCell && ((pressUpAt == null && depth < 1f) || (pressUpAt != null && depth > 0f))) pressing = true
            // THE HOLD FILL: a held plate whose hold opens the radial fills over PartyLayout.HOLD_MS, draining when let go early
            val fill = if (k == pressCell) fillAt(now) else 0f
            if (k == pressCell && pressFills && ((pressUpAt == null && fill < 1f) || (pressUpAt != null && fill > 0f))) pressing = true
            val at = if (depth > 0f) PartyLayout.pressed(cell, depth) else cell
            val save = if (mem.dim) c.saveLayerAlpha(at.l, at.t, at.r, at.b, (255 * PartyModel.DIM).toInt()) else -1
            drawPlate(c, at, mem, k == boxed, resOn, fill)
            if (save >= 0) c.restoreToCount(save)
            if (depth > 0f) pressEdge(c, at, depth)
        }
        if (pressUpAt != null && PartyLayout.pressDepth(now, pressDownAt, pressUpAt) <= 0f && fillAt(now) <= 0f) pressCell = -1
        m.buffs?.let { drawBuffs(c, it) }
        drawTab(c, m.tag, now)
        noteText?.let { t -> if (now < noteUntil) drawNote(c, m, t) else noteText = null }
        if (tab.moving(now) || pressing || noteText != null) postInvalidateOnAnimation()
    }

    private fun classColour(m: PartyModel.Member): Int {
        m.col?.let { s -> runCatching { return (s.toLong(16) or 0xFF000000L).toInt() } }
        return Theme.classColourOf(m.c)
    }

    private val pEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** m150: the press's gold outline (the game's gold, 255 209 0), [depth] its strength */
    private fun pressEdge(c: Canvas, b: Box, depth: Float) {
        val a = (255 * depth).toInt().coerceIn(0, 255)
        pEdge.strokeWidth = 6f; pEdge.color = Color.argb(a * 80 / 255, 255, 190, 0)
        c.drawRoundRect(RectF(b.l - 1f, b.t - 1f, b.r + 1f, b.b + 1f), 7f, 7f, pEdge)
        pEdge.strokeWidth = 2.5f; pEdge.color = Color.argb(a, 255, 209, 0)
        c.drawRoundRect(RectF(b.l + 1f, b.t + 1f, b.r - 1f, b.b - 1f), 6f, 6f, pEdge)
    }
    private val pSweep = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    /** THE HOLD FILL: the plate's filled part in the theme's accent (soft), a brighter leading edge, clipped to the plate's round */
    private fun holdFill(c: Canvas, p: Box, f: Float) {
        val fb = PartyLayout.fillBox(p, f)
        if (fb.w <= 0f) return
        val acc = Theme.gold
        val rr = Color.red(acc); val gg = Color.green(acc); val bb = Color.blue(acc)
        c.save()
        clip.reset(); clip.addRoundRect(r.of(p), 6f, 6f, Path.Direction.CW); c.clipPath(clip)
        pSweep.shader = null; pSweep.style = Paint.Style.FILL; pSweep.color = Color.argb(64, rr, gg, bb)
        c.drawRect(fb.l, fb.t, fb.r, fb.b, pSweep)
        val edge = minOf(FILL_EDGE, fb.w)
        pSweep.shader = android.graphics.LinearGradient(fb.r - edge, 0f, fb.r, 0f, Color.argb(0, rr, gg, bb), Color.argb(150, rr, gg, bb),
            android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(fb.r - edge, fb.t, fb.r, fb.b, pSweep)
        pSweep.shader = null
        c.restore()
    }

    private val noteP by lazy { UiKit.bodyPaint(22f, Color.WHITE).apply { textAlign = Paint.Align.CENTER } }
    /** m150: the note, a dark pill over the well's foot */
    private fun drawNote(c: Canvas, m: PartyLayout.Module, t: String) {
        val s = Tr.t(t)
        val w = noteP.measureText(s) + 36f
        val cx = m.well.cx; val y = m.well.b - 30f
        pFill.shader = null; pFill.colorFilter = null; pFill.style = Paint.Style.FILL; pFill.color = Color.argb(225, 10, 8, 6)
        c.drawRoundRect(RectF(cx - w / 2f, y - 22f, cx + w / 2f, y + 22f), 10f, 10f, pFill)
        c.drawText(s, cx, y - (noteP.ascent() + noteP.descent()) / 2f, noteP)
    }

    private val nameP by lazy { UiKit.bodyPaint(24f, Color.WHITE) }

    /** this frame's pet cell is the bare portrait (the strip stands beside it) */
    private var petBare = false

    private val pIcon = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pAuraEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val pGrey = Paint().apply {
        colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
        alpha = 170
    }
    /** the drawn strip (its touch) */
    private var stripNow: PartyLayout.Strip? = null

    /**
     * HUNTER PET BUFFS: the small map's buff row, moved between you and your pet - the same auras (shown buffs, weapon enchants first),
     * the game's icons, the enchant's purple frame, the stacks, the time left under each (yellow, white in the last minute), greyed
     * before a fight as the map greys them, on the map's see-through plate. Sized to fit the room: one line, else two, else "+N".
     */
    private fun drawBuffs(c: Canvas, z: Box) {
        val a = auras ?: run { stripNow = null; return }
        val now = System.currentTimeMillis()
        val list = if (a.live(now)) a.shownBuffs else emptyList()
        val st = PartyLayout.buffStrip(z, list.size)
        stripNow = st
        if (st.cells.isEmpty()) return
        val l0 = st.cells.minOf { it.l }; val r0 = st.cells.maxOf { it.r }
        val t0 = st.cells.minOf { it.t }; val b0 = st.cells.maxOf { it.b } + st.time
        UiKit.seeThroughPlate(c, RectF(l0 - 4f, t0 - 3f, r0 + 4f, b0 + 2f), UiKit.CARD_OVER_MAP_ALPHA)
        val greyed = a.greyed
        var counting = false
        for ((k, b) in st.cells.withIndex()) {
            val rr = RectF(b.l, b.t, b.r, b.b)
            if (st.more > 0 && k == st.cells.size - 1) {
                val pm = UiKit.numberPaint(st.icon * 0.5f, Theme.text).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t("+${st.more}"), rr.centerX(), rr.centerY() - (pm.ascent() + pm.descent()) / 2f, pm)
                continue
            }
            val au = list[k]
            if (greyed) c.saveLayer(RectF(rr.left - 3f, rr.top - 3f, rr.right + 3f, rr.bottom + st.time), pGrey)
            val icon = Icons.get(if (au.hidden) Icons.QUESTION_MARK else au.icon)
            if (icon != null) c.drawBitmap(icon, null, rr, pIcon)
            else { pAuraEdge.color = Theme.bronzeDim; c.drawRect(rr, pAuraEdge) }
            if (au.enchant) { pAuraEdge.color = HomeView.ENCHANT_PURPLE; c.drawRect(rr, pAuraEdge) }
            if (au.stacks > 1) {
                val ps = UiKit.numberPaint(st.icon * 0.42f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(Tr.t(au.stacks.toString()), rr.right - 2f, rr.bottom - 3f, ps)
            }
            a.leftAt(au, now)?.toInt()?.let { left ->
                counting = true
                val pt = UiKit.numberPaint(st.time * 0.95f, if (left < 60) Color.WHITE else Theme.gold).apply { textAlign = Paint.Align.CENTER }
                c.drawText(Tr.t(PartyLayout.buffTime(left)), rr.centerX(), rr.bottom + st.time - 2f, pt)
            }
            if (greyed) c.restore()
        }
        if (counting) postInvalidateDelayed(1000L)                     // the times count down
    }

    /** the shown buff under ([x], [y]) on the strip (the "+N" cell: the first one it counts), else null */
    private fun buffAt(m: PartyLayout.Module, x: Float, y: Float): Int? {
        val z = m.buffs ?: return null
        if (!z.contains(x, y)) return null
        val st = stripNow ?: return 0
        val k = st.cells.indexOfFirst { x >= it.l - PartyLayout.BUFF_GAP / 2f && x < it.r + PartyLayout.BUFF_GAP / 2f && y >= it.t - 4f && y < it.b + st.time + 4f }
        return if (k < 0) 0 else k
    }
    private val lvP by lazy { UiKit.bodyPaint(18f, Theme.dim) }

    private fun drawPlate(c: Canvas, p: Box, mem: PartyModel.Member, picked: Boolean, resOn: Boolean, fill: Float = 0f) {
        pFill.shader = null; pFill.colorFilter = null; pFill.style = Paint.Style.FILL
        pFill.color = Color.argb(if (dockGround) SinglePlayLayout.PLATE_ALPHA else 230, 14, 12, 10)
        c.drawRoundRect(r.of(p), 6f, 6f, pFill)
        if (fill > 0f) holdFill(c, p, fill)                             // under the stripe, icon and name
        // m134 (the user, 2026-11-11: "the pet should ... not have the green dot"): a person's plate has the class stripe, the pet's none
        val col = if (mem.isPet) Theme.text else classColour(mem)
        if (!mem.isPet) {
            pFill.color = if (mem.dead) Color.rgb(110, 110, 110) else col
            c.drawRect(r.of(PartyLayout.stripe(p)), pFill)
        }
        if (picked) UiKit.focus(c, RectF().of(p))                      // the golden BOX (the user's ruling), under the words
        // a dead member and a res spell set: a soft green edge (the res is there to cast)
        if (mem.dead && resOn) {
            pFill.style = Paint.Style.STROKE; pFill.strokeWidth = 3f; pFill.color = Color.argb(170, 96, 214, 90)
            c.drawRoundRect(RectF(p.l + 1.5f, p.t + 1.5f, p.r - 1.5f, p.b - 1.5f), 6f, 6f, pFill)
            pFill.style = Paint.Style.FILL
        }
        // the 11-22 review (rulings C / D): a Top fight's filled rows and a Top-screen slide's size their parts from the row's height
        val sized = sizedParts()
        // HUNTER PET BUFFS: the pet's cell is its portrait alone (no name), centred
        val bare = mem.isPet && petBare
        val ib = if (bare) PartyLayout.petIcon(p, mode, sized) else PartyLayout.icon(p, mode, sized)
        // the pet: its portrait (the game's GetPetIcon, m134) or nothing - never a drawn dot; a person: the role, else the class icon
        val icon = if (mem.isPet) mem.ic?.let { Icons.get(it) } else {
            val roleArt = when (mem.role) { "TANK" -> "role_small_tank"; "HEALER" -> "role_small_heal"; "DAMAGER" -> "role_small_dps"; else -> null }
            roleArt?.let { UiKit.tex(it) } ?: mem.c.takeIf { it.isNotEmpty() }?.let { UiKit.classIcon(it) }
        }
        if (icon != null) bmp(c, icon, ib, if (mem.dead) 140 else 255)
        else if (!mem.isPet || bare) { pFill.color = col; c.drawCircle(ib.cx, ib.cy, ib.w * 0.34f, pFill) }
        if (bare) {
            // the name gone; a dead pet keeps its skull, small on the portrait's corner
            if (mem.dead) PartyArt.skull(c, Box(ib.r - 18f, ib.b - 18f, ib.r + 6f, ib.b + 6f))
            return
        }
        // m134 (the user, 2026-11-11: "the a button glyph on them needs to be removed since highlighting it should target"): no button
        // glyph on a plate - the game's LB + button targeting hint (an A on your own plate) is gone with the chips; the pick targets
        val nx = if (mem.isPet && icon == null) p.l + 14f else PartyLayout.nameX(p, mode, sized)
        val room = PartyLayout.nameRoom(p, mode, sized) + (PartyLayout.nameX(p, mode, sized) - nx)
        // the tidy pass (SingleType): in single mode's party dock the names at the docks' one body size, the level at the small one
        val dockType = dockGround && !sized
        // the single layout editor: the party list's text x its own size (SingleLayout)
        val dockK = if (dockType) SingleLayout.text(SingleLayout.Part.PARTY) else 1f
        nameP.textSize = if (dockType) SingleType.BODY * dockK else PartyLayout.nameSize(mode, p.h, sized)
        nameP.color = if (mem.dead) Color.rgb(150, 150, 150) else col
        // the pet: its short name alone (m134: "its portrait/icon + short name"); a person: the level after the name
        val lv = if (mem.isPet) "" else mem.lv?.let { " $it" } ?: ""
        lvP.textSize = if (dockType) SingleType.SMALL * dockK else PartyLayout.nameSize(mode, p.h, sized) * 0.72f
        val lvW = if (lv.isEmpty()) 0f else lvP.measureText(lv)
        // the skull / plug's room only when it is drawn
        val name = fit(Tr.t(mem.n), nameP, (room - lvW - (if (mem.dead || mem.off) 40f else 0f)).coerceAtLeast(40f))
        val baseY = p.cy - (nameP.ascent() + nameP.descent()) / 2f
        c.drawText(name, nx, baseY, nameP)
        var x = nx + nameP.measureText(name)
        if (lv.isNotEmpty()) { c.drawText(lv, x, baseY, lvP); x += lvW }
        val st = PartyLayout.state(p, x)
        if (mem.dead) PartyArt.skull(c, st) else if (mem.off) PartyArt.plug(c, st)
    }

    /** [s] cut to [room] px with an ellipsis (measured, so a narrow cell never draws past its edge) */
    private fun fit(s: String, p: Paint, room: Float): String {
        if (p.measureText(s) <= room) return s
        var k = s.length
        while (k > 1 && p.measureText(s, 0, k) + p.measureText("\u2026") > room) k--
        return s.substring(0, k).trimEnd() + "\u2026"
    }

    private fun bmp(c: Canvas, b: Bitmap, at: Box, alpha: Int) {
        pBmp.alpha = alpha; pBmp.colorFilter = null
        c.drawBitmap(b, null, RectF().of(at), pBmp)
        pBmp.alpha = 255
    }

    /**
     * THE SELECT TAB (party_design.md E; m134, the user 2026-11-11: "It needs to use wow assets and sit outside of the player brand look
     * more like its attached to the side of the screen"): the game's side tab as a drawer handle on the screen's left edge
     * ([UiKit.sideHandle]); the same rectangle in every state, no words, no drawn edge or glow. Off: the plain side tab, the Select glyph
     * and the gold arrow pointing into the band. On: the game's selected side tab lit over it (wiped in), the arrow turned to point out,
     * a small B, the game's small gold arrow on the tab's edge at the pick. Not bound: the glyph at 40 %, a lock. A group forming: the
     * lit art pulses twice; a Select press: the glyph pressed in.
     */
    private fun drawTab(c: Canvas, t: Box, now: Long) {
        val look = tab.look
        val w = tab.wipe(now)
        val pulse = tab.edgeAlpha(now)
        // the lit art: the wipe (on / off), else a pulse while it is off (a group formed: 0.5 .. 1 .. 0.5 shown as 0 .. 0.5 .. 0)
        val lit = if (w > 0f) w else if (pulse < 1f) (1f - pulse) else 0f
        // movable Home: on the right edge the handle's art, its arrow and its notch are the left one's mirror image (the glyphs read as usual)
        if (tabRight) { c.save(); c.scale(-1f, 1f, t.cx, 0f) }
        UiKit.sideHandle(c, RectF().of(t), lit, if (look == SelectTab.Look.UNBOUND) 170 else 255)
        if (tabRight) c.restore()
        val tp = PartyLayout.tabParts(t)
        val gs = tp.glyph * tab.glyphScale(now)
        val ga = if (look == SelectTab.Look.UNBOUND) (255 * 0.4f).toInt() else 255
        UiKit.pad(c, Glyphs.translate("rev_minus", CastSettings.buttonLayout), tp.glyphCx, tp.glyphCy, gs, ga)
        // the arrow: into the band (right) when off, turned 180 deg (out, left) when on; a short tab's On look shows the B in its
        // place (the user's decision 1, 2026-11-11: "B shown")
        val onLook = look == SelectTab.Look.ON
        if (!(onLook && tp.bOnArrow)) UiKit.tex("move_arrow_right")?.let { a ->
            c.save(); if (tabRight) c.scale(-1f, 1f, tp.glyphCx, 0f); c.rotate(tab.arrowDeg(now), tp.glyphCx, tp.arrowCy)
            bmp(c, a, Box(tp.glyphCx - tp.arrow / 2f, tp.arrowCy - tp.arrow / 2f, tp.glyphCx + tp.arrow / 2f, tp.arrowCy + tp.arrow / 2f), ga)
            c.restore()
        }
        if (onLook) UiKit.pad(c, Glyphs.translate("rev_b", CastSettings.buttonLayout), tp.glyphCx, tp.bCy, tp.b)
        if (look == SelectTab.Look.UNBOUND) UiKit.tex("talent_lock")?.let { l ->
            bmp(c, l, Box(tp.glyphCx - tp.lock / 2f, tp.lockCy - tp.lock / 2f, tp.glyphCx + tp.lock / 2f, tp.lockCy + tp.lock / 2f), 255)
        }
        // the pick on the tab's right edge (it slides with it): the game's small gold arrow (common-dropdown-icon-next), pointing in
        tab.notchY(now)?.let { ny ->
            UiKit.tex("menu_next")?.let { a ->
                if (tabRight) { c.save(); c.scale(-1f, 1f, t.cx, 0f) }
                bmp(c, a, Box(t.r - tp.notch * 0.35f, ny - tp.notch / 2f, t.r + tp.notch * 0.65f, ny + tp.notch / 2f), 255)
                if (tabRight) c.restore()
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ touch

    private var downCell = -1
    private var downTag = false
    /** the strip's buff under the finger's down (HUNTER PET BUFFS), null = not on the strip */
    private var downBuff: Int? = null
    private var downX = 0f
    private var downY = 0f
    private var longFired = false
    private val longPress = Runnable {
        val k = downCell
        // m157: only a plate whose hold opens a wheel asks for one (a dead pet's long hold: nothing, as before)
        if (k >= 0) { longFired = true; if (pressFills && pressCell == k) unitOf(k)?.let { onCellLong?.invoke(it) } }
    }

    /** m150: the drawn entry [k]'s unit index (the dead pet entry: the pet's, 5) */
    private fun unitOf(k: Int): Int? = live.party?.view?.getOrNull(k)?.i

    /** m150 THE PRESS: the plate under the finger (drawn index), since when, and when it was let go (null = still held) */
    private var pressCell = -1
    private var pressDownAt = 0L
    private var pressUpAt: Long? = null
    /** the held plate's hold opens a radial (it fills); set with the press */
    private var pressFills = false
    private fun pressStart(k: Int) {
        pressCell = k; pressDownAt = SystemClock.uptimeMillis(); pressUpAt = null
        val mem = live.party?.view?.getOrNull(k)
        pressFills = PartyLayout.holdOpens(mem?.i, mem?.dead == true, live.cfg?.pad?.pmenu != null); invalidate()
    }
    /** THE HOLD FILL of the pressed plate at [now] (0 = none): JVM-tested with the touch route (PartyHoldFillTest) */
    fun fillAt(now: Long = SystemClock.uptimeMillis()): Float =
        if (pressCell < 0 || !pressFills) 0f else PartyLayout.holdFill(now, pressDownAt, pressUpAt)
    private fun pressEnd() { if (pressCell >= 0 && pressUpAt == null) { pressUpAt = SystemClock.uptimeMillis(); invalidate() } }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (live.party == null) return false
                val m = module()
                downTag = PartyLayout.hitTag(m, e.x, e.y)
                downCell = if (downTag) -1 else PartyLayout.hit(m, e.x, e.y)
                downBuff = if (downTag || downCell >= 0) null else buffAt(m, e.x, e.y)
                if (!downTag && downCell < 0 && downBuff == null) return false     // the rest of the box: the page under it
                downX = e.x; downY = e.y; longFired = false
                if (downCell >= 0) { postDelayed(longPress, LONG_MS); pressStart(downCell) }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.x - downX) > SLOP || abs(e.y - downY) > SLOP) { removeCallbacks(longPress); downCell = -1; downTag = false; downBuff = null; pressEnd() }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                val m = module()
                // m133 (review): the tap follows what the tab SHOWS (`onLive`, the look's own value): drawn off = `on` (also a Party mode
                // only suspended by a prompt out of combat, a harmless `on`), drawn on = `off`; in a fight onLive is `on` alone (m132)
                if (downTag && PartyLayout.hitTag(m, e.x, e.y)) onTag?.invoke(PartyModel.tabWants(live.party))
                else if (downCell >= 0 && !longFired && PartyLayout.hit(m, e.x, e.y) == downCell) unitOf(downCell)?.let { onCellTap?.invoke(it) }
                else downBuff?.let { k -> if (buffAt(m, e.x, e.y) != null) onBuffTap?.invoke(k) }
                downCell = -1; downTag = false; downBuff = null; pressEnd()
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); downCell = -1; downTag = false; downBuff = null; pressEnd() }
        }
        return true
    }

    /** the tab is under ([x], [y]) in this view's px (Home keeps its bars' touch off it) */
    fun tagAt(x: Float, y: Float): Boolean = live.party != null && PartyLayout.hitTag(module(), x, y)

    companion object {
        /** the view's top is the well's (the tab stands inside it now) */
        const val RISE = 0f
        /** a long press: the class wheel's CLASS_LONG_MS; the hold fill runs over the same time */
        const val LONG_MS = PartyLayout.HOLD_MS
        /** the fill's bright leading edge, px */
        const val FILL_EDGE = 22f
        /** a tap moves no more than this */
        const val SLOP = 24f
        /** m150: the note's time on screen */
        const val NOTE_MS = 1600L
    }
}

/**
 * THE PARTY ART NOT YET IN THE KIT, in ONE place so UI Art can swap it: the raid-target skull (`t_ui_raidtargetingicon_8`), the
 * offline plug, the pointing gauntlet (`t_cursor_point`) and Touch = Target's ring. Each draws the kit's picture when `UiKit.tex(name)`
 * has it, else a drawn one. Never a crash. (m129: the bar fills are gone with the bottom's health.)
 */
object PartyArt {
    const val SKULL = "t_ui_raidtargetingicon_8"
    const val GAUNTLET = "t_cursor_point"
    const val PLUG = "t_ui_disconnected"

    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()

    /** the role icon (kit role_small_tank / _heal / _dps); NONE = nothing */
    fun role(c: Canvas, b: Box, role: String) {
        val name = when (role) { "TANK" -> "role_small_tank"; "HEALER" -> "role_small_heal"; "DAMAGER" -> "role_small_dps"; else -> return }
        val bmp = UiKit.tex(name) ?: return
        p.colorFilter = null; p.shader = null
        c.drawBitmap(bmp, null, RectF(b.l, b.t, b.r, b.b), p)
    }

    /** the dead member's skull: the kit's raid-target skull, else a drawn one (a pale round head, two dark eyes, teeth) */
    fun skull(c: Canvas, b: Box) {
        UiKit.tex(SKULL)?.let { bmp -> p.colorFilter = null; p.shader = null; c.drawBitmap(bmp, null, RectF(b.l, b.t, b.r, b.b), p); return }
        val s = b.w
        p.shader = null; p.colorFilter = null; p.style = Paint.Style.FILL
        p.color = Color.rgb(226, 222, 210)
        c.drawCircle(b.cx, b.t + s * 0.42f, s * 0.40f, p)
        c.drawRoundRect(b.cx - s * 0.22f, b.t + s * 0.58f, b.cx + s * 0.22f, b.b - s * 0.04f, s * 0.06f, s * 0.06f, p)
        p.color = Color.rgb(20, 18, 16)
        c.drawCircle(b.cx - s * 0.15f, b.t + s * 0.44f, s * 0.11f, p)
        c.drawCircle(b.cx + s * 0.15f, b.t + s * 0.44f, s * 0.11f, p)
        path.reset(); path.moveTo(b.cx, b.t + s * 0.56f); path.lineTo(b.cx - s * 0.05f, b.t + s * 0.66f); path.lineTo(b.cx + s * 0.05f, b.t + s * 0.66f)
        path.close(); c.drawPath(path, p)
        p.strokeWidth = s * 0.03f; p.style = Paint.Style.STROKE
        for (k in -1..1) c.drawLine(b.cx + k * s * 0.08f, b.t + s * 0.74f, b.cx + k * s * 0.08f, b.b - s * 0.06f, p)
        p.style = Paint.Style.FILL
    }

    /** an offline member's plug: the kit's picture, else a drawn plug (two prongs and a body, grey) */
    fun plug(c: Canvas, b: Box) {
        UiKit.tex(PLUG)?.let { bmp -> p.colorFilter = null; p.shader = null; c.drawBitmap(bmp, null, RectF(b.l, b.t, b.r, b.b), p); return }
        val s = b.w
        p.shader = null; p.colorFilter = null; p.style = Paint.Style.FILL; p.color = Color.rgb(170, 170, 176)
        c.drawRect(b.cx - s * 0.18f, b.t + s * 0.08f, b.cx - s * 0.08f, b.t + s * 0.34f, p)
        c.drawRect(b.cx + s * 0.08f, b.t + s * 0.08f, b.cx + s * 0.18f, b.t + s * 0.34f, p)
        c.drawRoundRect(b.cx - s * 0.30f, b.t + s * 0.34f, b.cx + s * 0.30f, b.t + s * 0.70f, s * 0.08f, s * 0.08f, p)
        c.drawRect(b.cx - s * 0.06f, b.t + s * 0.70f, b.cx + s * 0.06f, b.b - s * 0.04f, p)
    }

    /** Touch = Target's picture: the game's "target a friend" green ring (the friendly reticle), drawn (no kit piece of its own) */
    fun targetRing(c: Canvas, cx: Float, cy: Float, r: Float) {
        p.shader = null; p.colorFilter = null; p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.28f; p.color = Color.rgb(20, 40, 20)
        c.drawCircle(cx, cy, r, p)
        p.strokeWidth = r * 0.18f; p.color = Color.rgb(96, 214, 90)
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.FILL
        for (k in 0 until 4) {
            c.save(); c.rotate(90f * k, cx, cy)
            c.drawRect(cx - r * 0.09f, cy - r * 1.25f, cx + r * 0.09f, cy - r * 0.78f, p)
            c.restore()
        }
    }

    /** the game's pointing gauntlet (the Touch row's glyph), else a drawn pointing hand */
    fun gauntlet(c: Canvas, cx: Float, cy: Float, size: Float) {
        UiKit.tex(GAUNTLET)?.let { bmp ->
            p.colorFilter = null; p.shader = null
            c.drawBitmap(bmp, null, RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f), p); return
        }
        val s = size
        p.shader = null; p.colorFilter = null; p.style = Paint.Style.FILL; p.color = Color.rgb(196, 200, 206)
        c.save(); c.rotate(-35f, cx, cy)
        c.drawRoundRect(cx - s * 0.08f, cy - s * 0.48f, cx + s * 0.08f, cy, s * 0.08f, s * 0.08f, p)
        c.drawRoundRect(cx - s * 0.22f, cy - s * 0.10f, cx + s * 0.22f, cy + s * 0.34f, s * 0.10f, s * 0.10f, p)
        p.color = Color.rgb(90, 92, 98); p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.03f
        c.drawRoundRect(cx - s * 0.22f, cy - s * 0.10f, cx + s * 0.22f, cy + s * 0.34f, s * 0.10f, s * 0.10f, p)
        p.style = Paint.Style.FILL
        c.restore()
    }
}
