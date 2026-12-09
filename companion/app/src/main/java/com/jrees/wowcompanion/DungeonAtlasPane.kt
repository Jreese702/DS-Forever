package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/**
 * THE MAP ROOM'S DUNGEONS MODE (feat/dungeon-atlas; the user's picks, 2026-12-07): the list of dungeons, then a page per dungeon: its
 * floor plan (our baked interiors, [DungeonPlans]; a simple layout of its floors where none is baked), its bosses with this run's kills
 * ticked (the game's own ENCOUNTER_END / BOSS_KILL, Map.lua dg1) and its quests (QuestieDB's, when present). The room opens it on the
 * dungeon the player enters; the floor follows the subzone. No live player dot (the game gives no position inside).
 *
 * Drawn over the whole room by [WorldMapRoomView] while [on]; its keys ([key]) and touches ([touch]) are its own. B steps back: the
 * page to the list, the list to the map.
 *
 * 1616 (the user: "Can't we just use the in game map files???", then "Yes, build it"): a dungeon the game has map art for draws the
 * game's own floor pictures once [DungeonMapStep] has made them ([DungeonMaps]): the floor tabs are the game's floors (LB / RB), the
 * bosses' pins and the player placed with each floor's world box. Until they are made (or for a floor that did not read) the page
 * draws as before and says plainly that the game's map comes while WoW is closed; the dungeons the game has no art for are unchanged.
 */
class DungeonAtlasPane(
    private val plans: DungeonPlans,
    /** the room's legend: (glyph names, words) prompts centred at (cx, cy) */
    private val legend: (Canvas, List<Pair<List<String>, String>>, Float, Float) -> Unit,
    private val glyph: (String) -> String,
) {
    /** fix/room-glyphs: "B Back" at the header's right end (the room's sub-view look, as its Polestar menu): B steps back here, the
     *  page to the list, the list to the map - not the room bar's B (Home), so it is said, but in the header, not over the bar */
    var headBack: (Canvas, Float) -> Unit = { _, _ -> }
    var atlas: DungeonAtlas.Atlas = DungeonAtlas.EMPTY
    var run: DungeonAtlas.Run = DungeonAtlas.Run.NONE; private set
    var quests: DungeonAtlas.Quests = DungeonAtlas.Quests.NONE
    val nav = DungeonAtlas.Nav()
    var on = false; private set
    /** the mode opened by itself (the player entered a dungeon): leaving it closes it again */
    var auto = false; private set
    var floor: String? = null; private set
    var storey = 0; private set

    // ---------------------------------------------------------------- 1616: the game's own dungeon maps
    /** the recipe (assets/harvest/dungeonmap.json) and what [DungeonMapStep] made on this device (null: nothing yet) */
    var maps: DungeonMaps.Recipe = DungeonMaps.NONE
    var mapIndex: DungeonMaps.Index? = null
    /** the shown game floor's picture */
    val mapArt = DungeonMapArt()
    /** the game floor shown (an index of the shown dungeon's [gameFloors]) */
    var gfloor = 0; private set
    /** the player's last world spot (its map, x, y) and when ([onPos]): the game gives none inside a dungeon on this client, so it is
     *  drawn only when one comes */
    private var me: DoubleArray? = null
    private var meAt = 0L

    fun onPos(map: Int, x: Double, y: Double) { me = doubleArrayOf(map.toDouble(), x, y); meAt = android.os.SystemClock.uptimeMillis() }
    /** [d]'s floors with game art (the recipe's; empty = none) */
    fun gameFloors(d: DungeonAtlas.Dungeon): List<DungeonMaps.Floor> = maps.floors(d.map)
    /** what [d]'s page draws (DungeonMaps.show) */
    fun showOf(d: DungeonAtlas.Dungeon): DungeonMaps.Show = DungeonMaps.show(maps, mapIndex, d.map)
    private fun artOn(d: DungeonAtlas.Dungeon) = showOf(d) == DungeonMaps.Show.ART
    private fun wingsFn(d: DungeonAtlas.Dungeon): (DungeonMaps.Floor) -> List<String> = { f -> DungeonMaps.wingsOf(f, d) }
    /** the game floors a pin of [wing] is drawn on ([DungeonMaps.pinFloors]; the wing counts only where the dungeon has several) */
    fun pinFloorsOf(d: DungeonAtlas.Dungeon, p: DungeonAtlas.Pin, wing: String?): List<Int> =
        DungeonMaps.pinFloors(gameFloors(d), p.x, p.y, p.z, wing?.takeIf { d.floors.size > 1 }, wingsFn(d))
    /** 1616 hand placements: the game floors boss [i] is drawn on (ours first; [DungeonMaps.bossFloors]; null = unplaced) */
    fun bossFloorsOf(d: DungeonAtlas.Dungeon, i: Int): List<Int>? =
        DungeonMaps.bossFloors(maps, d, i, gameFloors(d), d.bosses.getOrNull(i)?.floor?.takeIf { d.floors.size > 1 }, wingsFn(d))
    /** a game floor's tab: the wing it is (where the dungeon has several and the floor's rooms name one), else "Floor N" */
    fun floorLabel(d: DungeonAtlas.Dungeon, i: Int): String {
        val gf = gameFloors(d)
        val w = gf.getOrNull(i)?.let { DungeonMaps.wingsOf(it, d).firstOrNull() }?.takeIf { d.floors.size > 1 }?.let { d.floor(it) }
            ?: return Tr.t(FLOOR) + " ${i + 1}"
        val same = gf.indices.filter { j -> DungeonMaps.wingsOf(gf[j], d).firstOrNull() == w.id }
        return d.floorName(w) + if (same.size > 1) " ${same.indexOf(i) + 1}" else ""
    }
    /** the wing ([floor]) follows the game floor shown, when its rooms name one */
    private fun wingFromGame(d: DungeonAtlas.Dungeon) {
        gameFloors(d).getOrNull(gfloor)?.let { DungeonMaps.wingsOf(it, d).firstOrNull() }?.let { floor = it }
    }
    /** the game floor follows the player: the subzone's floor, else the wing's ([DungeonMaps.floorFor]) */
    private fun gameFloorFromRun(d: DungeonAtlas.Dungeon, sub: String?) {
        val gf = gameFloors(d)
        if (gf.isEmpty()) return
        gfloor = DungeonMaps.floorFor(gf, mapIndex?.subs.orEmpty(), sub, floor?.takeIf { d.floors.size > 1 }, gfloor, wingsFn(d))
    }
    /** the baked plans are read only where the game's picture is not drawn */
    private fun wantPlans(d: DungeonAtlas.Dungeon) { if (!artOn(d)) plans.want(d.map) }

    fun listed(): List<DungeonAtlas.Dungeon> = atlas.listed()
    /** the page's dungeon (the list's row; one not listed, an unconfirmed Forever dungeon the player is in, is shown too) */
    var shownId: String? = null; private set
    fun shown(): DungeonAtlas.Dungeon? = shownId?.let { atlas.byId(it) }

    fun open(auto: Boolean = false) {
        on = true; this.auto = auto
        if (nav.view == DungeonAtlas.View.PAGE) shown()?.let { wantPlans(it) }
    }
    fun close() { on = false; auto = false; plans.release(); mapArt.release() }

    /** onto [d]'s page (the room opening on the player's dungeon, or A on the list) */
    fun openOn(d: DungeonAtlas.Dungeon, auto: Boolean) {
        val i = listed().indexOfFirst { it.id == d.id }
        nav.openOn(max(0, i))
        if (shownId != d.id) { storey = 0; floor = null; gfloor = 0; mapArt.release() }
        shownId = d.id
        val inside = DungeonAtlas.here(atlas, run)?.id == d.id
        floor = if (inside) DungeonAtlas.floorFor(d, run.sub, floor) else (floor ?: d.floors[0].id)
        if (inside) gameFloorFromRun(d, run.sub)
        open(auto)
        wantPlans(d)
    }

    /**
     * Map.lua's "dungeon" document. Into a dungeon of the atlas: the mode opens on it ([DungeonAtlas.opensOn]); inside the shown one the
     * floor follows the subzone, else the last kill's boss's floor; out of the dungeon a mode that opened by itself closes. Returns
     * true when the room should draw again.
     */
    fun onRun(r: DungeonAtlas.Run, roomShown: Boolean): Boolean {
        val before = run
        run = r
        DungeonAtlas.opensOn(atlas, before, r)?.let { d -> openOn(d, auto = true); if (!roomShown) plans.release(); return true }
        val here = DungeonAtlas.here(atlas, r)
        if (here != null && here.id == shownId) {
            floor = DungeonAtlas.floorFor(here, r.sub, floor)
            gameFloorFromRun(here, r.sub)
            if (r.ev == "kill") {
                DungeonAtlas.lastKillFloor(here, r.kills)?.let { floor = it }
                // 1616: the game floor of the last kill's boss pin, when it is on one
                val k = r.kills.lastOrNull()?.n
                here.bosses.indexOfFirst { k != null && DungeonAtlas.norm(it.name) == DungeonAtlas.norm(k) }.takeIf { it >= 0 }?.let { bi ->
                    bossFloorsOf(here, bi)?.firstOrNull()?.let { gfloor = it }
                }
            }
        }
        if (here == null && auto && on) close()
        return true
    }

    /** a run restored from the device after a restart: its kills only, never "inside" (the game tells that again) */
    fun restore(r: DungeonAtlas.Run) { if (run == DungeonAtlas.Run.NONE) run = r.copy(inst = false) }

    /** this run's kills, when the run is in [d] (another dungeon's page ticks nothing) */
    fun killsOf(d: DungeonAtlas.Dungeon): List<DungeonAtlas.Kill> = if (run.id == d.map) run.kills else emptyList()

    private fun pageRows(d: DungeonAtlas.Dungeon?): Int = if (d == null) 0 else d.bosses.size + quests.of(d).size

    /** one press while [on]; true = B on the list (back to the map) */
    fun key(k: String): Boolean {
        val l = listed()
        when (val d = nav.press(k, l.size, pageRows(shown()))) {
            DungeonAtlas.Do.Leave -> { close(); return true }
            is DungeonAtlas.Do.Open -> l.getOrNull(d.index)?.let { openOn(it, auto = false) }
            DungeonAtlas.Do.Back -> { plans.release(); mapArt.release(); auto = false }
            is DungeonAtlas.Do.Floor -> shown()?.let { s ->
                val gf = gameFloors(s)
                // 1616: on the game's map LB / RB step its floors (the wing follows)
                if (artOn(s)) { if (gf.size > 1) { gfloor = ((gfloor + d.d) % gf.size + gf.size) % gf.size; wingFromGame(s) } }
                else if (s.floors.size > 1) floor = DungeonAtlas.stepFloor(s, floor, d.d)
            }
            DungeonAtlas.Do.Storey -> { val n = storeys().size; if (n > 1) storey = (storey + 1) % n }
            DungeonAtlas.Do.None -> {}
        }
        return false
    }

    /** the plan's storeys: its sheets grouped by height (each placed building's storey j together) */
    private fun storeys(): List<Int> = plans.sheets.map { it.storey }.distinct().sorted()

    // ---------------------------------------------------------------- drawing
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val pBmp = Paint(Paint.FILTER_BITMAP_FLAG)
    private val mx = Matrix()
    private val src = FloatArray(6)
    private val dst = FloatArray(6)
    private val listHits = ArrayList<Pair<RectF, Int>>()
    private val tabHits = ArrayList<Pair<RectF, String>>()
    private val gtabHits = ArrayList<Pair<RectF, Int>>()
    private val backHit = RectF()
    private val storeyHit = RectF()
    private var listTop = 0                   // the list's first drawn row
    private var pageTop = 0                   // the page's first drawn row

    fun draw(c: Canvas, w: Float, h: Float, top: Float, bottom: Float) {
        pFill.color = Theme.ink; c.drawRect(0f, 0f, w, h, pFill)
        listHits.clear(); tabHits.clear(); gtabHits.clear(); backHit.setEmpty(); storeyHit.setEmpty()
        val d = shown()
        if (nav.view == DungeonAtlas.View.PAGE && d != null) drawPage(c, d, w, h, top, bottom) else drawList(c, w, h, top, bottom)
    }

    private fun drawList(c: Canvas, w: Float, h: Float, top: Float, bottom: Float) {
        UiKit.header(c, w, DUNGEONS, null, top)
        backHit.set(0f, 0f, w * 0.4f, top)
        val l = listed()
        val here = DungeonAtlas.here(atlas, run)
        val rowH = 62f
        val y0 = top + 12f
        val n = max(1, ((h - bottom - y0) / rowH).toInt())
        if (nav.sel < listTop) listTop = nav.sel
        if (nav.sel >= listTop + n) listTop = nav.sel - n + 1
        listTop = listTop.coerceIn(0, max(0, l.size - n))
        val tp = UiKit.bodyPaint(30f, Theme.text); val dp = UiKit.bodyPaint(24f, Theme.dim); val gp = UiKit.bodyPaint(24f, Theme.gold)
        // the 1613 runtime split: the dungeons' names come from the player's own game files; until that read has run the list says
        // plainly what it waits for ([waitFor]; nothing opens by itself meanwhile: DungeonAtlas.here finds nothing)
        if (l.isEmpty()) {
            if (!atlas.ready && atlas.shipped > 0) {
                val (title, why) = words(waitFor(PlayGate.gameActiveNow(), ArtHarvest.currentStep,
                    ArtHarvest.state is ArtHarvest.State.Running, ArtHarvest.lastFailure?.first))
                c.drawText(fit(tp, Tr.t(title), w - 64f), 32f, y0 + 40f, tp)
                c.drawText(fit(dp, Tr.t(why), w - 64f), 32f, y0 + 84f, dp)
            } else c.drawText(Tr.t(NO_TABLE), 32f, y0 + 40f, dp)
        }
        for (i in listTop until min(l.size, listTop + n)) {
            val d = l[i]
            val r = RectF(24f, y0 + (i - listTop) * rowH, w - 24f, y0 + (i - listTop + 1) * rowH - 6f)
            // the user, 2026-12-08: "the highlight cursor bar is like waaaaaaay too big" - checkedGlow is the item SLOT's glow (it
            // grows by a fifth of the width on every side: ~240 px on a list row); a list row takes the room lists' own highlight bar
            pFill.color = Theme.raised
            c.drawRoundRect(r, 8f, 8f, pFill)
            if (i == nav.sel) UiKit.focus(c, r)
            val ty = r.centerY() - (tp.ascent() + tp.descent()) / 2f
            c.drawText(d.name, r.left + 20f, ty, tp)
            var x = r.left + 32f + tp.measureText(d.name)
            if (d.forever) { c.drawText(Tr.t(FOREVER), x, ty, gp); x += gp.measureText(Tr.t(FOREVER)) + 16f }
            if (here?.id == d.id) c.drawText(Tr.t(YOU_ARE_HERE), x, ty, UiKit.bodyPaint(24f, Theme.ok))
            val lv = d.levels().ifEmpty { "-" }
            val lw = dp.measureText(lv)
            c.drawText(Tr.t(lv), r.right - 20f - lw, ty, dp)
            listHits += r to i
        }
        val pr = ArrayList<Pair<List<String>, String>>()
        if (l.isNotEmpty()) pr += listOf(glyph("a")) to "Open"
        if (pr.isNotEmpty()) legend(c, pr, w / 2f, h - bottom / 2f)
        headBack(c, w)
    }

    private fun drawPage(c: Canvas, d: DungeonAtlas.Dungeon, w: Float, h: Float, top: Float, bottom: Float) {
        val note = listOfNotNull(d.levels().takeIf { it.isNotEmpty() }?.let { Tr.t(LEVELS) + " " + it },
            if (d.forever) Tr.t(FOREVER) else null).joinToString("  ")
        UiKit.header(c, w, d.name, note.ifEmpty { null }, top)
        backHit.set(0f, 0f, w * 0.4f, top)
        val lw = min(600f, w * 0.42f)
        var y = top + 14f
        // 1616: the game's floors as tabs where its map is drawn
        val gf = if (artOn(d)) gameFloors(d) else emptyList()
        if (gf.isNotEmpty()) gfloor = gfloor.coerceIn(0, gf.size - 1)
        if (gf.size > 1) {
            val tw = (lw - 24f) / gf.size
            var ts = if (gf.size > 3) 19f else 22f
            var labels = gf.indices.map { floorLabel(d, it) }
            fun longest(l: List<String>) = l.maxOf { UiKit.bodyPaint(ts, Theme.text).measureText(it) }
            // too long for their tabs at a readable size (many floors: Blackrock Spire, Dire Maul, Shadowfang Keep): shortened, not
            // squeezed: the shared words said once above the row ("Lower Spire" / "Floor"), the tabs their numbers
            fun fits(l: List<String>) = longest(l) <= (tw - 26f) * ts / TAB_MIN_TEXT
            if (!fits(labels)) {
                val opts = shortTabs(labels)
                val (short, shared) = opts.firstOrNull { fits(it.first) } ?: opts.last()
                labels = short
                if (shared != "") { c.drawText(shared ?: Tr.t(FLOOR), 20f, y + 22f, UiKit.bodyPaint(21f, Theme.dim)); y += 30f }
            }
            val lg = longest(labels)
            if (lg > tw - 26f) ts = max(13f, ts * (tw - 26f) / lg)
            for (i in gf.indices) {
                val r = RectF(16f + i * tw, y, 16f + (i + 1) * tw - 6f, y + 52f)
                UiKit.tab(c, r, labels[i], active = i == gfloor, textSize = ts)
                gtabHits += r to i
            }
            y += 64f
        }
        // the floors (wings) as tabs, when there are more than one
        else if (gf.isEmpty() && d.floors.size > 1) {
            val tw = (lw - 24f) / d.floors.size
            // the wings' names fit their tabs (the 1613 names are ours: "Graveyard wing" ...): the size steps down to the longest
            var ts = if (d.floors.size > 3) 19f else 22f
            val longest = d.floors.maxOf { UiKit.bodyPaint(ts, Theme.text).measureText(d.floorName(it)) }
            if (longest > tw - 26f) ts = max(13f, ts * (tw - 26f) / longest)
            for ((i, f) in d.floors.withIndex()) {
                val r = RectF(16f + i * tw, y, 16f + (i + 1) * tw - 6f, y + 52f)
                UiKit.tab(c, r, d.floorName(f), active = f.id == floor, textSize = ts)
                tabHits += r to f.id
            }
            y += 64f
        }
        // the rows: bosses (a tick when this run killed it), then quests
        val qs = quests.of(d)
        val bossesHere = d.bosses
        val rowH = 44f
        val avail = max(1, ((h - bottom - y - 2 * 40f) / rowH).toInt())
        if (nav.row < pageTop) pageTop = nav.row
        if (nav.row >= pageTop + avail) pageTop = nav.row - avail + 1
        val hp = UiKit.titlePaint(26f); val tp = UiKit.bodyPaint(25f, Theme.text); val dp = UiKit.bodyPaint(24f, Theme.dim)
        val kills = killsOf(d)
        val inRun = run.id == d.map
        var idx = 0
        fun visible(i: Int) = i >= pageTop && i < pageTop + avail
        c.drawText(Tr.t(BOSSES) + if (inRun) "  ${bossesHere.count { DungeonAtlas.killed(it, kills) }}/${bossesHere.size}" else "",
            20f, y + 30f, hp)
        y += 40f
        if (bossesHere.isEmpty()) { c.drawText(Tr.t(NO_BOSSES), 28f, y + 28f, dp); y += rowH }
        for ((i, b) in bossesHere.withIndex()) {
            if (visible(idx)) {
                val r = RectF(12f, y, lw, y + rowH - 4f)
                if (idx == nav.row) { pFill.color = Theme.selected; c.drawRoundRect(r, 6f, 6f, pFill) }
                val k = DungeonAtlas.killed(b, kills)
                UiKit.check(c, 36f, r.centerY(), 30f, k)
                // 1616: on the game's map a boss is on another floor when its pin is drawn on others only (its tab's name beside it)
                val onGame = if (gf.size > 1) bossFloorsOf(d, d.bosses.indexOf(b))?.takeIf { it.isNotEmpty() } else null
                val other = if (gf.isNotEmpty()) onGame != null && gfloor !in onGame else b.floor != floor && d.floors.size > 1
                // on none of the game's floors (no spot, or Upper Blackrock Spire, which the art has no floor of): dimmed, as unplaced
                val nowhere = gf.isNotEmpty() && bossFloorsOf(d, d.bosses.indexOf(b)).isNullOrEmpty()
                val p = if (k || other || nowhere) dp else tp
                val fn = if (!other) null else if (onGame != null) floorLabel(d, onGame.first()) else d.floor(b.floor)?.name
                val fw = fn?.let { dp.measureText(it) + 16f } ?: 0f
                val t = fit(p, (if (d.orderKnown) "${i + 1}. " else "") + b.name, lw - 12f - fw - 62f)
                c.drawText(t, 62f, r.centerY() - (p.ascent() + p.descent()) / 2f, p)
                if (fn != null) c.drawText(fn, lw - 12f - fw + 16f, r.centerY() - (dp.ascent() + dp.descent()) / 2f, dp)
                y += rowH
            }
            idx++
        }
        if (!d.orderKnown && bossesHere.isNotEmpty()) { c.drawText(Tr.t(ORDER_UNKNOWN), 28f, y + 24f, UiKit.bodyPaint(20f, Theme.dim)); y += 30f }
        y += 8f
        c.drawText(Tr.t(QUESTS), 20f, y + 30f, hp)
        y += 40f
        if (qs.isEmpty()) c.drawText(Tr.t(NO_QUESTS), 28f, y + 28f, dp)
        for (q in qs) {
            if (visible(idx) && y + rowH <= h - bottom) {
                val r = RectF(12f, y, lw, y + rowH - 4f)
                if (idx == nav.row) { pFill.color = Theme.selected; c.drawRoundRect(r, 6f, 6f, pFill) }
                val lv = if (q.level > 0) "[${q.level}] " else ""
                c.drawText(fit(tp, lv + q.name, lw - 40f), 28f, r.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
                y += rowH
            }
            idx++
        }
        // the plan
        val pr = RectF(lw + 16f, top + 14f, w - 16f, h - bottom - 8f)
        pFill.color = Theme.field; c.drawRoundRect(pr, 10f, 10f, pFill)
        val show = showOf(d)
        if (show == DungeonMaps.Show.ART) drawArt(c, d, pr, gf)
        else {
            plans.want(d.map)                     // its plans (again every 30 s while none is baked: the bake builds it first now)
            drawOurs(c, d, pr)
            // 1616: the game has a map of this dungeon that is not made yet: said plainly, over today's drawing
            if (show == DungeonMaps.Show.BUILDING) note(c, pr, Tr.t(artWords(artWait(PlayGate.gameActiveNow(), ArtHarvest.currentStep,
                ArtHarvest.lastFailure?.first))))
        }
        // the legend
        val lg = ArrayList<Pair<List<String>, String>>()
        if (if (gf.isNotEmpty()) gf.size > 1 else d.floors.size > 1) lg += listOf(glyph("lb"), glyph("rb")) to "Floor"
        if (gf.isEmpty() && storeys().size > 1 && plans.map == d.map) lg += listOf(glyph("x")) to "Level"
        if (lg.isNotEmpty()) legend(c, lg, w / 2f, h - bottom / 2f)
        headBack(c, w)
    }

    /**
     * today's drawing: Santiago Reyes's map of the four Forever dungeons he painted ([SreyesMaps], the user's pick "His maps + ours
     * for the rest"), else our own map of a Forever dungeon when made, else the baked plan, else the pins where they stand, else the simple layout */
    private fun drawOurs(c: Canvas, d: DungeonAtlas.Dungeon, pr: RectF) {
        val pick = drawingOf(d.forever, d.id)
        val sr = if (pick == Drawing.SREYES) sreyesArt(d.id) else null
        val fa = if (pick == Drawing.OURS) foreverArt(d.map) else null
        if (sr != null) drawSreyes(c, d, pr, sr)
        else if (fa != null) drawForever(c, d, pr, fa)
        else if (plans.map == d.map && plans.sheets.isNotEmpty()) drawPlan(c, d, pr)
        else if (d.bosses.any { it.pin != null }) drawPinMap(c, d, pr) else drawSimple(c, d, pr)
    }

    /**
     * 1616: THE GAME'S OWN MAP of the shown game floor, fitted into [r] (its shape kept), the pins on it placed with the floor's world box
     * ([DungeonMaps.place]); a floor whose picture did not read draws today's drawing with a line saying so
     */
    private fun drawArt(c: Canvas, d: DungeonAtlas.Dungeon, r: RectF, gf: List<DungeonMaps.Floor>) {
        val f = gf.getOrNull(gfloor) ?: return
        if (mapIndex?.made?.contains(f.ui) != true) {
            plans.want(d.map); drawOurs(c, d, r); note(c, r, Tr.t(ART_FLOOR_MISSING)); return
        }
        mapArt.want(f)
        val pad = 12f
        val k = min((r.width() - 2 * pad) / f.w, (r.height() - 2 * pad) / f.h)
        val dw = f.w * k; val dh = f.h * k
        val left = r.centerX() - dw / 2f; val top = r.centerY() - dh / 2f
        artRect.set(left, top, left + dw, top + dh)
        val b = mapArt.bmp
        if (b != null && mapArt.ui == f.ui) c.drawBitmap(b, null, artRect, pBmp)
        else {
            val p = UiKit.bodyPaint(24f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(if (mapArt.missing) ART_FLOOR_MISSING else ART_LOADING), r.centerX(), r.centerY(), p)
        }
        val box = f.box
        if (box != null) {
            fun sx(wy: Double) = left + ((box[2] - wy) / (box[2] - box[3]) * dw).toFloat()
            fun sy(wx: Double) = top + ((box[0] - wx) / (box[0] - box[1]) * dh).toFloat()
            c.save(); c.clipRect(r)
            // the bosses: our hand placement on its floor's picture, else the pin by the box (the floors it lands on)
            drawPins(c, d, ::sx, ::sy, bossAt = { i, b ->
                val h = maps.hand(d, i)
                when {
                    h != null -> if (h.ui == f.ui) (left + (h.x * dw).toFloat()) to (top + (h.y * dh).toFloat()) else null
                    b.pin != null && gfloor in (bossFloorsOf(d, i) ?: emptyList()) -> sx(b.pin.y) to sy(b.pin.x)
                    else -> null
                }
            }) { p, wing -> gfloor in pinFloorsOf(d, p, wing) }
            // the player, when the game gives a place here (it gives none inside a dungeon on this client: nothing is drawn then)
            val m = me
            if (m != null && m[0].toInt() == d.map && android.os.SystemClock.uptimeMillis() - meAt < ME_FRESH_MS && DungeonMaps.inBox(f, m[1], m[2])) {
                val x = sx(m[2]); val y = sy(m[1])
                pFill.color = Color.argb(255, 250, 220, 60); c.drawCircle(x, y, 11f, pFill)
                pLine.color = Color.argb(255, 20, 14, 8); c.drawCircle(x, y, 11f, pLine)
            }
            c.restore()
        }
        // what is on none of the game's floors (no spot, or ours says the art has no room for it: Upper Blackrock Spire) is said
        val un = d.bosses.indices.count { bossFloorsOf(d, it).isNullOrEmpty() } + d.rares.count { it.pin == null } + d.objects.count { it.pin == null }
        if (un > 0) {
            val p = UiKit.bodyPaint(20f, Theme.dim)
            c.drawText(Tr.t(UNPLACED) + " ($un)", r.left + 16f, r.bottom - 16f, p)
        }
    }
    private val artRect = RectF()

    // ---------------------------------------------------------------- feat/forever-dungeon-art: our own maps of Forever's dungeons
    private var fArtMap = 0
    private var fArtStamp = 0L
    private var fArt: Bitmap? = null
    /** our map of [map] ([ForeverDungeonArt]: made on this device from the dungeon's own geometry), read again when its file changes */
    private fun foreverArt(map: Int): Bitmap? {
        val f = ForeverDungeonArt.file(map)
        val stamp = if (f != null && f.isFile) f.lastModified() else 0L
        if (map != fArtMap || stamp != fArtStamp) {
            fArt?.recycle()
            fArt = if (stamp != 0L) ForeverDungeonArt.load(map) else null
            fArtMap = map; fArtStamp = stamp
        }
        return fArt
    }
    /** the app's assets, for [SreyesMaps] (set by the room) */
    var assets: android.content.res.AssetManager? = null
    private var srId: String? = null
    private var sr: Bitmap? = null
    /** Santiago Reyes's map of dungeon [id] ([SreyesMaps]), null for every other dungeon */
    private fun sreyesArt(id: String): Bitmap? {
        if (!SreyesMaps.has(id)) return null
        if (id != srId) { sr?.recycle(); sr = assets?.let { SreyesMaps.load(it, id) }; srId = id }
        return sr
    }
    /**
     * his map fitted into [r] above its credit line (the whole picture scaled, its shape kept: his watermark and credits untouched),
     * the credit under it; no boss pins on it for now, the bosses still to place counted
     */
    private fun drawSreyes(c: Canvas, d: DungeonAtlas.Dungeon, r: RectF, b: Bitmap) {
        val pad = 12f; val creditH = 30f
        val k = min((r.width() - 2 * pad) / b.width, (r.height() - 2 * pad - creditH) / b.height)
        val dw = b.width * k; val dh = b.height * k
        val top = r.top + pad + (r.height() - 2 * pad - creditH - dh) / 2f
        artRect.set(r.centerX() - dw / 2f, top, r.centerX() + dw / 2f, top + dh)
        c.drawBitmap(b, null, artRect, pBmp)
        val cp = UiKit.bodyPaint(19f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
        c.drawText(SreyesMaps.CREDIT, r.centerX(), artRect.bottom + 22f, cp)
        val un = d.bosses.size + d.rares.count { it.pin == null }
        if (un > 0) c.drawText(Tr.t(UNPLACED) + " ($un)", r.left + 16f, r.bottom - 10f, UiKit.bodyPaint(18f, Theme.dim))
    }

    /** our map fitted into [r] (its shape kept); the bosses it has no spot for are counted under it */
    private fun drawForever(c: Canvas, d: DungeonAtlas.Dungeon, r: RectF, b: Bitmap) {
        val pad = 12f
        val k = min((r.width() - 2 * pad) / b.width, (r.height() - 2 * pad) / b.height)
        val dw = b.width * k; val dh = b.height * k
        artRect.set(r.centerX() - dw / 2f, r.centerY() - dh / 2f, r.centerX() + dw / 2f, r.centerY() + dh / 2f)
        c.drawBitmap(b, null, artRect, pBmp)
        val un = d.bosses.count { it.pin == null } + d.rares.count { it.pin == null }
        if (un > 0) c.drawText(Tr.t(UNPLACED) + " ($un)", r.left + 16f, r.bottom - 16f, UiKit.bodyPaint(20f, Theme.dim))
    }

    /** a plain line over the drawing's top left, on a dark plate */
    private fun note(c: Canvas, r: RectF, t: String) {
        val p = UiKit.bodyPaint(21f, Theme.text)
        val s = fit(p, t, r.width() - 48f)
        val box = RectF(r.left + 12f, r.top + 12f, r.left + 12f + p.measureText(s) + 24f, r.top + 50f)
        pFill.color = Color.argb(215, 8, 6, 4); c.drawRoundRect(box, 6f, 6f, pFill)
        c.drawText(s, box.left + 12f, box.centerY() - (p.ascent() + p.descent()) / 2f, p)
    }

    /** the baked storeys framed into [r] (north up: screen x from -worldY, y from -worldX); the chosen storey full, the others faint */
    private fun drawPlan(c: Canvas, d: DungeonAtlas.Dungeon, r: RectF) {
        val sh = plans.sheets
        val st = storeys()
        val cur = st.getOrNull(storey.coerceIn(0, max(0, st.size - 1)))
        val fr = DungeonAtlas.frame(doubleArrayOf(sh.minOf { it.wxmin }, sh.maxOf { it.wxmax }, sh.minOf { it.wymin }, sh.maxOf { it.wymax }),
            DungeonAtlas.floorPins(d, floor), d.floors.size)
        val xmin = fr[0]; val xmax = fr[1]; val ymin = fr[2]; val ymax = fr[3]
        val pad = 20f
        val k = min((r.width() - 2 * pad) / max(1.0, ymax - ymin).toFloat(), (r.height() - 2 * pad) / max(1.0, xmax - xmin).toFloat())
        val ox = r.centerX() - ((ymax - ymin).toFloat() * k) / 2f
        val oy = r.centerY() - ((xmax - xmin).toFloat() * k) / 2f
        fun sx(wy: Double) = ox + ((ymax - wy) * k).toFloat()
        fun sy(wx: Double) = oy + ((xmax - wx) * k).toFloat()
        c.save(); c.clipRect(r)
        for (pass in 0..1) for (s in sh) {
            val mine = s.storey == cur
            if ((pass == 0) == mine) continue                 // the faint ones first, the chosen storey over them
            val b = s.bmp ?: continue
            src[0] = 0f; src[1] = 0f; src[2] = b.width.toFloat(); src[3] = 0f; src[4] = 0f; src[5] = b.height.toFloat()
            for (i in 0..2) { dst[i * 2] = sx(s.wy[i]); dst[i * 2 + 1] = sy(s.wx[i]) }
            mx.setPolyToPoly(src, 0, dst, 0, 3)
            pBmp.alpha = if (mine) 255 else 60
            c.drawBitmap(b, mx, pBmp)
        }
        pBmp.alpha = 255
        drawPins(c, d, ::sx, ::sy)
        c.restore()
        // what has no position is said, never drawn somewhere made up
        val un = DungeonAtlas.unplaced(d)
        if (un > 0) {
            val p = UiKit.bodyPaint(20f, Theme.dim)
            c.drawText(Tr.t(UNPLACED) + " ($un)", r.left + 16f, r.bottom - 16f, p)
        }
        if (st.size > 1) {
            val p = UiKit.bodyPaint(22f, Theme.text)
            val t = Tr.t(LEVEL) + " ${st.indexOf(cur) + 1}/${st.size}"
            storeyHit.set(r.right - 24f - p.measureText(t) - 16f, r.top + 12f, r.right - 12f, r.top + 52f)
            pFill.color = Color.argb(200, 8, 6, 4); c.drawRoundRect(storeyHit, 6f, 6f, pFill)
            c.drawText(t, storeyHit.left + 12f, storeyHit.centerY() - (p.ascent() + p.descent()) / 2f, p)
        }
    }

    /** the placed bosses / rares / objects over the plan (phase 2; an "unplaced" one has no pin and is not drawn) */
    private fun drawPins(c: Canvas, d: DungeonAtlas.Dungeon, sx: (Double) -> Float, sy: (Double) -> Float,
                         bossAt: ((Int, DungeonAtlas.Boss) -> Pair<Float, Float>?)? = null,
                         on: (DungeonAtlas.Pin, String?) -> Boolean = { _, _ -> true }) {
        val np = UiKit.numberPaint(20f, Theme.text).apply { textAlign = Paint.Align.CENTER }
        for ((i, b) in d.bosses.withIndex()) {
            val (x, y) = if (bossAt != null) bossAt(i, b) ?: continue
                else { val p = b.pin ?: continue; if (!on(p, b.floor)) continue; sx(p.y) to sy(p.x) }
            val k = DungeonAtlas.killed(b, killsOf(d))
            pFill.color = if (k) Color.argb(220, 60, 60, 60) else Color.argb(235, 150, 20, 16)
            c.drawCircle(x, y, 17f, pFill)
            pLine.color = if (b.floor == floor) Theme.gold else Theme.bronzeDim; c.drawCircle(x, y, 17f, pLine)
            c.drawText(if (d.orderKnown) "${i + 1}" else "!", x, y - (np.ascent() + np.descent()) / 2f, np)
        }
        for (t in d.rares) { val p = t.pin?.takeIf { on(it, t.floor) } ?: continue; pFill.color = Color.argb(230, 200, 170, 40); c.drawCircle(sx(p.y), sy(p.x), 9f, pFill) }
        for (t in d.objects) { val p = t.pin?.takeIf { on(it, t.floor) } ?: continue; pFill.color = Color.argb(230, 90, 170, 220); c.drawRect(sx(p.y) - 7f, sy(p.x) - 7f, sx(p.y) + 7f, sy(p.x) + 7f, pFill) }
    }

    /**
     * NO BAKED PLAN BUT PLACED PINS (phase 2): the pins on the field in their true places (north up, world yards), framed on the
     * current floor's as the plan is ([DungeonAtlas.frame]), each boss named beside its disc; the current floor's in gold. A simple
     * layout that is still the dungeon's real shape.
     */
    private fun drawPinMap(c: Canvas, d: DungeonAtlas.Dungeon, r: RectF) {
        val all = d.bosses.mapNotNull { it.pin } + d.rares.mapNotNull { it.pin } + d.objects.mapNotNull { it.pin }
        val bound = doubleArrayOf(all.minOf { it.x } - 40.0, all.maxOf { it.x } + 40.0, all.minOf { it.y } - 40.0, all.maxOf { it.y } + 40.0)
        val fr = DungeonAtlas.frame(bound, DungeonAtlas.floorPins(d, floor), d.floors.size)
        val pad = 40f
        val k = min((r.width() - 2 * pad) / max(1.0, fr[3] - fr[2]).toFloat(), (r.height() - 2 * pad) / max(1.0, fr[1] - fr[0]).toFloat())
        val ox = r.centerX() - ((fr[3] - fr[2]).toFloat() * k) / 2f
        val oy = r.centerY() - ((fr[1] - fr[0]).toFloat() * k) / 2f
        fun sx(wy: Double) = ox + ((fr[3] - wy) * k).toFloat()
        fun sy(wx: Double) = oy + ((fr[1] - wx) * k).toFloat()
        c.save(); c.clipRect(r)
        val lp = UiKit.bodyPaint(19f, Theme.text)
        val dp = UiKit.bodyPaint(19f, Theme.dim)
        // names beside their discs where they fit: right, left, above, below; a name that would cover another's or a disc is left
        // out (the disc's number still matches the list): bosses that stand close together stay readable
        val discs = d.bosses.mapNotNull { it.pin }.map { RectF(sx(it.y) - 18f, sy(it.x) - 18f, sx(it.y) + 18f, sy(it.x) + 18f) }
        val taken = ArrayList<RectF>()
        val fm = lp.fontMetrics
        for (b in d.bosses) {
            val p = b.pin ?: continue
            val cx = sx(p.y); val cy = sy(p.x)
            val t = fit(lp, b.name, 220f)
            val tw = lp.measureText(t)
            val spots = listOf(cx + 22f to cy + 7f, cx - 22f - tw to cy + 7f, cx - tw / 2f to cy - 24f, cx - tw / 2f to cy + 38f)
            val at = spots.map { (x, y) -> RectF(x - 2f, y + fm.ascent, x + tw + 2f, y + fm.descent) }.firstOrNull { box ->
                box.left >= r.left + 4f && box.right <= r.right - 4f && box.top >= r.top && box.bottom <= r.bottom - 68f &&
                    taken.none { RectF.intersects(it, box) } &&
                    discs.none { o ->
                        !(o.centerX() == cx && o.centerY() == cy) && RectF.intersects(o, box) }
            } ?: continue
            taken.add(at)
            c.drawText(t, at.left + 2f, at.top - fm.ascent, if (b.floor == floor || d.floors.size == 1) lp else dp)
        }
        drawPins(c, d, ::sx, ::sy)
        c.restore()
        val p = UiKit.bodyPaint(20f, Theme.dim)
        val un = DungeonAtlas.unplaced(d)
        c.drawText(fit(p, Tr.t(NO_PLAN_PINS), r.width() - 32f), r.left + 16f, r.bottom - 16f, p)
        if (un > 0) c.drawText(Tr.t(UNPLACED) + " ($un)", r.left + 16f, r.bottom - 44f, p)
    }

    /** NO BAKED PLAN (the user's pick: "a simple layout where none exists"): the floors as boxes in a row, the current one lit, each
     *  with its bosses (their order numbers, a tick for this run's kills) */
    private fun drawSimple(c: Canvas, d: DungeonAtlas.Dungeon, r: RectF) {
        val n = d.floors.size
        val gap = 18f
        val cols = if (n <= 3) n else 2
        val rows = (n + cols - 1) / cols
        val bw = (r.width() - gap * (cols + 1)) / cols
        val bh = min(420f, (r.height() - 70f - gap * (rows + 1)) / rows)
        val tp = UiKit.titlePaint(26f); val bp = UiKit.bodyPaint(22f, Theme.text); val dp = UiKit.bodyPaint(20f, Theme.dim)
        for ((i, f) in d.floors.withIndex()) {
            val cx = i % cols; val cy = i / cols
            val b = RectF(r.left + gap + cx * (bw + gap), r.top + gap + cy * (bh + gap), r.left + gap + cx * (bw + gap) + bw, r.top + gap + cy * (bh + gap) + bh)
            pFill.color = if (f.id == floor) Theme.selected else Theme.raised
            c.drawRoundRect(b, 10f, 10f, pFill)
            pLine.color = if (f.id == floor) Theme.gold else Theme.bronzeDim
            c.drawRoundRect(b, 10f, 10f, pLine)
            c.drawText(d.floorName(f), b.left + 16f, b.top + 36f, tp)
            var y = b.top + 72f
            for ((j, bo) in d.bosses.withIndex()) {
                if (bo.floor != f.id) continue
                if (y > b.bottom - 10f) break
                val k = DungeonAtlas.killed(bo, killsOf(d))
                UiKit.check(c, b.left + 30f, y - 8f, 24f, k)
                c.drawText((if (d.orderKnown) "${j + 1}. " else "") + bo.name, b.left + 52f, y, if (k) dp else bp)
                y += 32f
            }
            tabHits += b to f.id
        }
        val t = Tr.t(if (plans.loading && plans.map == d.map) PLAN_LOADING else NO_PLAN)
        c.drawText(t, r.left + 20f, r.bottom - 22f, dp)
    }

    /** [t] cut with an ellipsis to [w] px */
    private fun fit(p: Paint, t: String, w: Float): String {
        if (p.measureText(t) <= w) return t
        var n = t.length
        while (n > 1 && p.measureText(t, 0, n) + p.measureText("…") > w) n--
        return t.substring(0, n).trimEnd() + "…"
    }

    /** a finger; true when it was the pane's (always, while on: the map under it takes none) */
    fun touch(x: Float, y: Float): Boolean {
        if (!on) return false
        if (backHit.contains(x, y)) {
            if (nav.view == DungeonAtlas.View.PAGE) { nav.view = DungeonAtlas.View.LIST; plans.release(); mapArt.release(); auto = false } else close()
            return true
        }
        if (nav.view == DungeonAtlas.View.LIST) {
            listHits.firstOrNull { it.first.contains(x, y) }?.let { (_, i) -> nav.sel = i; listed().getOrNull(i)?.let { openOn(it, auto = false) } }
            return true
        }
        gtabHits.firstOrNull { it.first.contains(x, y) }?.let { (_, i) -> gfloor = i; shown()?.let { wingFromGame(it) }; return true }
        tabHits.firstOrNull { it.first.contains(x, y) }?.let { (_, f) -> floor = f; return true }
        if (storeyHit.contains(x, y)) { key("PAD3"); return true }
        return true
    }

    /** what the list waits for before the runtime read ([DungeonAtlasStep]) has run */
    enum class Wait { CLOSE_GAME, READING, FAILED }
    /** 1616: what a page with the game's map still to make says ([artWait]) */
    enum class ArtWait { WHILE_CLOSED, MAKING, FAILED }

    /** a Forever dungeon's drawing ([drawingOf]): his map, ours, or (not Forever) the plan / the game's map as before */
    enum class Drawing { SREYES, OURS, PLAN }

    companion object {
        /** pure: Santiago Reyes's map for the four he painted, ours for every other Forever dungeon, the plan for the rest */
        fun drawingOf(forever: Boolean, id: String): Drawing = when {
            forever && SreyesMaps.has(id) -> Drawing.SREYES
            forever -> Drawing.OURS
            else -> Drawing.PLAN
        }
        const val DUNGEONS = "Dungeons"
        const val FOREVER = "Forever"
        const val YOU_ARE_HERE = "You are here"
        const val LEVELS = "Levels"
        const val BOSSES = "Bosses"
        const val QUESTS = "Quests"
        const val NO_BOSSES = "Bosses not known yet"
        const val ORDER_UNKNOWN = "Order not known yet"
        const val NO_QUESTS = "No quests known (QuestieDB)"
        const val NO_PLAN = "No floor plan baked yet: a simple layout"
        const val PLAN_LOADING = "Loading the floor plan"
        const val LEVEL = "Level"
        const val NO_TABLE = "No dungeon table"
        // fix/atlas-ready (the user, 2026-12-08: "How does this atlas button work? Its just blank?"; their pick "Clear message + run it
        // first"): the read waits for the game to close (PlayGate) and now runs first of the background art, so the list says that
        const val WAIT_CLOSE = "Dungeons will be ready after the game closes"
        const val WAIT_CLOSE_WHY = "Close WoW once and their names are read from your game files (a few seconds)"
        const val READING = "Reading the dungeons now"
        const val READING_WHY = "Their names come from your game files (a few seconds)"
        const val READ_FAILED = "The dungeons could not be read"
        const val READ_FAILED_WHY = "They are read again the next time WoW closes"
        const val UNPLACED = "Not placed yet"
        const val NO_PLAN_PINS = "No floor plan baked yet: the pins where they stand"
        // 1616 (the user: "Can't we just use the in game map files???"): the game's own map, while it is still to be made
        const val ART_WHILE_CLOSED = "The game's map of this dungeon is made while WoW is closed"
        const val ART_MAKING = "Making the game's map of this dungeon now"
        const val ART_FAILED = "The game's map could not be made: it is tried again when WoW closes"
        const val ART_FLOOR_MISSING = "This floor's game map did not read: our plan instead"
        const val ART_LOADING = "Loading the game's map"
        const val FLOOR = "Floor"
        /** a player's place older than this is not drawn */
        const val ME_FRESH_MS = 10_000L
        /** every word the pane shows (i18n: es.json / fr.json carry each) */
        val WORDS = listOf(DUNGEONS, FOREVER, YOU_ARE_HERE, LEVELS, BOSSES, QUESTS, NO_BOSSES, ORDER_UNKNOWN, NO_QUESTS, NO_PLAN,
            PLAN_LOADING, LEVEL, NO_TABLE, UNPLACED, NO_PLAN_PINS, WAIT_CLOSE, WAIT_CLOSE_WHY, READING, READING_WHY, READ_FAILED,
            READ_FAILED_WHY, "Open", "Back", FLOOR, ART_WHILE_CLOSED, ART_MAKING, ART_FAILED, ART_FLOOR_MISSING, ART_LOADING)

        /**
         * Pure, for the tests. [failure] = ArtHarvest.lastFailure's text: the dungeon step's own ("could not build dungeons: ...") and
         * not running again now = it failed. Else, with the game closed ([gameActive] false), the dungeon step running ([step]) or any
         * art running ([artRunning]: the dungeons are next, the first background step) = it is being read now. Else close the game.
         */
        fun waitFor(gameActive: Boolean, step: String?, artRunning: Boolean, failure: String?): Wait = when {
            step != DungeonAtlasStep.ID && failure?.startsWith("could not build ${DungeonAtlasStep.ID}:") == true -> Wait.FAILED
            !gameActive && (step == DungeonAtlasStep.ID || artRunning) -> Wait.READING
            else -> Wait.CLOSE_GAME
        }

        /**
         * 1616, pure: [failure] the dungeon map step's own and it not running now = it failed; the game closed and that step running =
         * it is being made now; else it is made while WoW is closed (the background art waits for the game to close: PlayGate)
         */
        fun artWait(gameActive: Boolean, step: String?, failure: String?): ArtWait = when {
            step != DungeonMapStep.ID && failure?.startsWith("could not build ${DungeonMapStep.ID}:") == true -> ArtWait.FAILED
            !gameActive && step == DungeonMapStep.ID -> ArtWait.MAKING
            else -> ArtWait.WHILE_CLOSED
        }
        /** a floor tab's text below this size is shortened rather than squeezed */
        const val TAB_MIN_TEXT = 19f
        /**
         * tab labels too long for their row, the shorter forms to try in order: the words they all share before a number said once
         * ("Lower Spire 1".."6" -> "1".."6", "Lower Spire"); the word they all end with dropped ("Graveyard wing" -> "Graveyard", the
         * word not said again); last just the numbers (null: the caller says "Floor")
         */
        fun shortTabs(labels: List<String>): List<Pair<List<String>, String?>> {
            val out = ArrayList<Pair<List<String>, String?>>()
            val m = labels.map { Regex("""^(.*\S)\s+(\d+)$""").find(it.trim()) }
            if (m.all { it != null } && m.map { it!!.groupValues[1] }.distinct().size == 1)
                out += m.map { it!!.groupValues[2] } to m[0]!!.groupValues[1]
            val words = labels.map { it.trim().split(Regex("""\s+""")) }
            if (words.all { it.size > 1 } && words.map { it.last() }.distinct().size == 1) {
                val cut = words.map { it.dropLast(1).joinToString(" ") }
                if (cut.distinct().size == cut.size) out += cut to ""
            }
            out += labels.indices.map { "${it + 1}" } to null
            return out
        }
        fun artWords(w: ArtWait): String = when (w) {
            ArtWait.WHILE_CLOSED -> ART_WHILE_CLOSED
            ArtWait.MAKING -> ART_MAKING
            ArtWait.FAILED -> ART_FAILED
        }

        /** the title and the line for [w] (English: drawn through Tr) */
        fun words(w: Wait): Pair<String, String> = when (w) {
            Wait.CLOSE_GAME -> WAIT_CLOSE to WAIT_CLOSE_WHY
            Wait.READING -> READING to READING_WHY
            Wait.FAILED -> READ_FAILED to READ_FAILED_WHY
        }
    }
}
