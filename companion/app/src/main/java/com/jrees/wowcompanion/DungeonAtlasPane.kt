package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * THE DUNGEON JOURNAL (feat/dungeon-journal; the user, 2026-12-10, testing 1644: "in the maps why can we still place bosses? also it
 * needs their pictures- same thing in the journal tab- which should be named dungeon journal, everything in there needs a facelift its
 * missing boss pictures and icons. in side of the dingeons maps what purpose is the left bar serving? clicking on bosses and quests dont
 * do anything and the map is smaller... we ned to find a way to ties this together better likd dungeon journal because right now it
 * feels like a shit deadend, especially the quests"). Their picks: ONE Dungeon Journal - this view, the same instance and state in both
 * rooms: the Map room's Dungeons button (drawn over the whole room while [on]) and the Quests room's "Dungeon Journal" tab (drawn under
 * its tab row: [framed] false); boss PORTRAITS read from the journal add-on the player installed in the game ([DjPortraits]; our own
 * drawn skull without it); placing boss pins by hand REMOVED (pins sit on their default spots; spots a player moved before are kept).
 *
 * THE LIST: every dungeon of the atlas and of the journal ([DungeonJournal.entries]): the one the player is in, their level's, then
 * all; each with the journal's icon (else our own mark), its levels, Forever's tag, its boss and quest counts.
 * A DUNGEON'S PAGE: the MAP takes most of the page (feat/dungeon-atlas's drawings: the game's own floor maps, Santiago Reyes's maps for
 * the four he painted - his watermark and credit untouched - our Forever maps, the baked plan, the pins, the simple layout); a slim column
 * beside it lists the bosses (portrait, this run's kill) then the quests (the journal's and QuestieDB's, each once). The selected boss's
 * pin LIGHTS and a small card under the map says who it is and what it drops; A (or a finger on the row, or on its pin) opens its CARD:
 * portrait, name, level, its loot with item icons and quality colours (Up / Down walk it; its tooltip where the room shows them). A on a
 * quest opens ITS card: level, state, objective, the log's objectives while it is in the log, the start spot, rewards, and the buttons
 * Track (in the log) and Show on map (a start spot known). The keys: [DungeonAtlas.Nav]; B steps back one level everywhere.
 *
 * 1616 (the user: "Can't we just use the in game map files???", then "Yes, build it"): a dungeon the game has map art for draws the
 * game's own floor pictures once [DungeonMapStep] has made them ([DungeonMaps]): the floor tabs are the game's floors, the bosses'
 * pins with each floor's world box. Until they are made the page draws as before and says plainly that the game's map comes while WoW
 * is closed.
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
    /** the journal add-on's half (Quests.lua's djt / djtd documents: the Quests room routes them here, whichever room shows) */
    var journal = DjTab.Book()
    val nav = DungeonAtlas.Nav()
    /** the Map room's Dungeons mode is up (the Quests room's tab draws the view without it) */
    var on = false; private set
    /** the mode opened by itself (the player entered a dungeon): leaving it closes it again */
    var auto = false; private set
    var floor: String? = null; private set
    var storey = 0; private set

    /**
     * THE ROOM SHOWING THE VIEW NOW (each room hands its own before it draws): what the view cannot do itself - a quest's log entry and
     * Track, a start spot shown on the world map, the journal's item tooltips asked for and drawn, a line said
     */
    interface Host {
        fun logQuest(id: Int): JSONObject? = null
        fun tracked(id: Int): Boolean = logQuest(id)?.let { it.has("watch") && !it.isNull("watch") } ?: false
        fun track(id: Int, on: Boolean) {}
        fun showOnMap(spot: DjTab.Spot) {}
        /** dungeon [k]'s item tooltips wanted (the journal's numbering) */
        fun tips(k: Int) {}
        /** the game tooltip of [item] beside [box] inside [bounds]; null item = none under the cursor */
        fun itemTip(c: Canvas, item: DjTab.Item?, box: RectF?, bounds: RectF) {}
        /** the player's level (the journal's when the room knows none) */
        fun plv(): Int = 0
    }
    var host: Host = object : Host {}
    /** drawn under a room's own tab row (the Quests room): a crumb row instead of the header; [quiet] = the cursor is on that tab row */
    var framed = true
    var quiet = false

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

    // ---------------------------------------------------------------- the one list (the atlas joined with the journal)
    private var entriesKey: Any? = null
    private var entriesNow: List<DungeonJournal.Entry> = emptyList()
    /** every dungeon of both halves, joined ([DungeonJournal.entries]) */
    fun entries(): List<DungeonJournal.Entry> {
        val k = Triple(atlas, journal.rev, journal)
        if (k != entriesKey) { entriesNow = DungeonJournal.entries(atlas, journal); entriesKey = k }
        return entriesNow
    }
    /** the entry the player is in: the atlas's dungeon of this run, else the journal's "here" */
    fun hereEntry(): DungeonJournal.Entry? {
        val es = entries()
        DungeonAtlas.here(atlas, run)?.let { d -> return entryOf(d) }
        if (journal.why == "here" && journal.cur > 0) return es.firstOrNull { it.dj?.k == journal.cur }
        return null
    }
    private fun plv(): Int = host.plv().takeIf { it > 0 } ?: journal.plv
    /** the list's rows: headings and dungeons */
    fun listRows(): List<DungeonJournal.Row> = DungeonJournal.rows(entries(), hereEntry()?.key, plv())
    /** the list's dungeons in their order ([DungeonAtlas.Nav.sel] counts them) */
    fun listed(): List<DungeonJournal.Entry> = listRows().filterIsInstance<DungeonJournal.Row.Dg>().map { it.e }
    /** the entry of atlas dungeon [d]: the one joined by its very name first, else any joined to it, else its own (an unlisted one) */
    fun entryOf(d: DungeonAtlas.Dungeon): DungeonJournal.Entry {
        val es = entries().filter { it.atlas?.id == d.id }
        return es.firstOrNull { it.dj == null || DungeonAtlas.norm(it.dj.name) == DungeonAtlas.norm(d.name) } ?: es.firstOrNull()
            ?: DungeonJournal.Entry(d, DungeonJournal.djOf(d, journal))
    }

    /** the page's dungeon: its atlas id (null: a journal-only dungeon) and its entry's key */
    var shownId: String? = null; private set
    var shownKey: String? = null; private set
    /** the page's atlas dungeon (its map), null for a journal-only one */
    fun shown(): DungeonAtlas.Dungeon? = shownEntry()?.atlas ?: shownId?.let { atlas.byId(it) }
    fun shownEntry(): DungeonJournal.Entry? {
        val es = entries()
        es.firstOrNull { it.key == shownKey }?.let { return it }
        val id = shownId ?: return null
        val d = atlas.byId(id) ?: return null
        return entryOf(d).also { shownKey = it.key }
    }

    fun open(auto: Boolean = false) {
        on = true; this.auto = auto
        if (nav.view == DungeonAtlas.View.PAGE) shown()?.let { wantPlans(it) }
    }
    fun close() { on = false; auto = false; release() }
    /** the pictures let go (the mode closed, the Quests room's tab left) */
    fun release() { plans.release(); mapArt.release() }

    /** onto [d]'s page (the room opening on the player's dungeon, or A on the list) */
    fun openOn(d: DungeonAtlas.Dungeon, auto: Boolean) = openEntry(entryOf(d), auto)

    fun openEntry(e: DungeonJournal.Entry, auto: Boolean = false, openMode: Boolean = true) {
        val i = listed().indexOfFirst { it.key == e.key }
        nav.openOn(max(0, i))
        if (shownKey != e.key) { storey = 0; floor = null; gfloor = 0; mapArt.release(); pageScroll = 0f }
        shownKey = e.key; shownId = e.atlas?.id
        e.atlas?.let { d ->
            val inside = DungeonAtlas.here(atlas, run)?.id == d.id
            floor = if (inside) DungeonAtlas.floorFor(d, run.sub, floor) else (floor ?: d.floors[0].id)
            if (inside) gameFloorFromRun(d, run.sub)
        }
        if (openMode) open(auto)
        e.atlas?.let { wantPlans(it) }
        e.dj?.let { host.tips(it.k) }
    }

    /** the Quests room's tab entered: on the dungeon the player is in, once per dungeon they enter (backed out, the list stays) */
    private var enteredHere: String? = null
    fun enterHere() {
        val h = hereEntry()
        if (h != null && h.key != enteredHere) { enteredHere = h.key; openEntry(h, openMode = false); return }
        if (h == null) enteredHere = null
        if (nav.view == DungeonAtlas.View.PAGE) { if (shownEntry() == null) nav.view = DungeonAtlas.View.LIST else shown()?.let { wantPlans(it) } }
        settle()
    }
    /** the cursor kept on what is there (the list or the page changed under it) */
    fun settle() {
        val n = listed().size
        if (nav.sel >= n) nav.sel = max(0, n - 1)
        if (nav.view == DungeonAtlas.View.PAGE) {
            val e = shownEntry()
            if (e == null) { nav.view = DungeonAtlas.View.LIST; nav.closeCard(); return }
            val rows = bossesOf(e).size + questsOf(e).size
            if (nav.row >= rows) nav.row = max(0, rows - 1)
            if (rows == 0) nav.closeCard()
        }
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

    // ---------------------------------------------------------------- the page's rows
    private var rowsKey: Any? = null
    private var bossesNow: List<DungeonJournal.Boss> = emptyList()
    private var questsNow: List<DungeonJournal.Quest> = emptyList()
    private fun rowsOf(e: DungeonJournal.Entry) {
        val k = listOf(e.key, e.atlas, journal.rev, quests)
        if (k == rowsKey) return
        bossesNow = DungeonJournal.bosses(e, journal); questsNow = DungeonJournal.quests(e, journal, quests); rowsKey = k
    }
    fun bossesOf(e: DungeonJournal.Entry): List<DungeonJournal.Boss> { rowsOf(e); return bossesNow }
    fun questsOf(e: DungeonJournal.Entry): List<DungeonJournal.Quest> { rowsOf(e); return questsNow }
    /** the boss on the page's row [r] (null: a quest row) */
    private fun bossAt(e: DungeonJournal.Entry, r: Int): DungeonJournal.Boss? = bossesOf(e).getOrNull(r)
    private fun questAt(e: DungeonJournal.Entry, r: Int): DungeonJournal.Quest? = questsOf(e).getOrNull(r - bossesOf(e).size)
    /** [b] was killed on this run (its atlas dungeon's; by name) */
    private fun killed(e: DungeonJournal.Entry, b: DungeonJournal.Boss): Boolean {
        val d = e.atlas ?: return false
        return DungeonAtlas.killed(DungeonAtlas.Boss(b.name, ""), killsOf(d))
    }
    /** the atlas boss whose pin lights: the selected row's boss (-1: none) */
    private fun litAt(e: DungeonJournal.Entry): Int =
        if (nav.view == DungeonAtlas.View.PAGE && nav.row < bossesOf(e).size) bossAt(e, nav.row)?.at ?: -1 else -1

    /** a quest card's buttons: Track while the quest is in the log, Show on map when its start spot is known */
    fun questButtons(q: DungeonJournal.Quest?): List<String> = buildList {
        if (q == null) return@buildList
        if (q.id > 0 && host.logQuest(q.id) != null) add(BTN_TRACK)
        if (DjTab.pinnable(q.dj?.spot)) add(BTN_MAP)
    }

    // ---------------------------------------------------------------- the keys
    /** one press while [on] (the Map room); true = B on the list (back to the map) */
    fun key(k: String): Boolean {
        val d = press(k)
        if (d == DungeonAtlas.Do.Leave) { close(); return true }
        return false
    }

    /** one press (either room): what it asked of the room ([DungeonAtlas.Do.Leave] B on the list, [DungeonAtlas.Do.Top] Up past the top) */
    fun press(k: String): DungeonAtlas.Do {
        val l = listed()
        val e = if (nav.view == DungeonAtlas.View.PAGE) shownEntry() else null
        val nb = e?.let { bossesOf(it).size } ?: 0
        val rows = nb + (e?.let { questsOf(it).size } ?: 0)
        val items = if (e != null && nav.card == DungeonAtlas.Card.BOSS) bossAt(e, nav.row)?.drops?.size ?: 0 else 0
        val btns = if (e != null && nav.card == DungeonAtlas.Card.QUEST) questButtons(questAt(e, nav.row)).size else 0
        val d = nav.press(k, l.size, rows, nb, items, btns)
        when (d) {
            is DungeonAtlas.Do.Open -> l.getOrNull(d.index)?.let { openEntry(it, auto = false, openMode = on) }
            DungeonAtlas.Do.Back -> { release(); auto = false; pageScroll = 0f }
            is DungeonAtlas.Do.Floor -> stepFloor(d.d)
            DungeonAtlas.Do.Storey -> { val n = storeys().size; if (n > 1) storey = (storey + 1) % n }
            is DungeonAtlas.Do.Act -> e?.let { act(it, d.btn) }
            is DungeonAtlas.Do.Pick -> e?.let { picked(it) }
            else -> {}
        }
        return d
    }

    /** a row picked: a boss on another floor brings its floor (its lit pin is seen) */
    private fun picked(e: DungeonJournal.Entry) {
        val d = e.atlas ?: return
        val at = litAt(e).takeIf { it >= 0 } ?: return
        if (artOn(d)) bossFloorsOf(d, at)?.takeIf { it.isNotEmpty() && gfloor !in it }?.let { gfloor = it.first(); wingFromGame(d) }
        else d.bosses.getOrNull(at)?.floor?.takeIf { d.floors.size > 1 && it != floor }?.let { floor = it }
    }

    private fun stepFloor(step: Int) {
        val s = shown() ?: return
        val gf = gameFloors(s)
        // 1616: on the game's map the floor steps are its floors (the wing follows)
        if (artOn(s)) { if (gf.size > 1) { gfloor = ((gfloor + step) % gf.size + gf.size) % gf.size; wingFromGame(s) } }
        else if (s.floors.size > 1) floor = DungeonAtlas.stepFloor(s, floor, step)
    }

    /** a quest card's button [i] pressed */
    private fun act(e: DungeonJournal.Entry, i: Int) {
        val q = questAt(e, nav.row) ?: return
        when (questButtons(q).getOrNull(i)) {
            BTN_TRACK -> host.track(q.id, !host.tracked(q.id))
            BTN_MAP -> q.dj?.spot?.let { host.showOnMap(it) }
        }
    }

    /** the plan's storeys: its sheets grouped by height (each placed building's storey j together) */
    private fun storeys(): List<Int> = plans.sheets.map { it.storey }.distinct().sorted()

    // ---------------------------------------------------------------- drawing
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val pBmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val pGrey = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }); alpha = 170
    }
    private val mx = Matrix()
    private val src = FloatArray(6)
    private val dst = FloatArray(6)
    private val listHits = ArrayList<Pair<RectF, Int>>()
    private val tabHits = ArrayList<Pair<RectF, String>>()
    private val gtabHits = ArrayList<Pair<RectF, Int>>()
    private val rowHits = ArrayList<Pair<RectF, Int>>()
    private val itemHits = ArrayList<Pair<RectF, Int>>()
    private val btnHits = ArrayList<Pair<RectF, Int>>()
    /** the boss pins drawn this frame: (x, y) -> the atlas boss's place */
    private val pinHits = ArrayList<Triple<Float, Float, Int>>()
    private val backHit = RectF()
    private val storeyHit = RectF()
    private val mapHit = RectF()
    private val cardHit = RectF()
    private var listScroll = 0f
    private var pageScroll = 0f

    private fun ours(c: Canvas, s: String, x: Float, y: Float, p: Paint, w: Float = 4000f) = c.drawText(fit(p, Tr.t(s), w), x, y, p)
    private fun theirs(c: Canvas, s: String, x: Float, y: Float, p: Paint, w: Float) = c.drawText(fit(p, s, w), x, y, p)
    private fun mid(p: Paint, cy: Float) = cy - (p.ascent() + p.descent()) / 2f

    fun draw(c: Canvas, w: Float, h: Float, top: Float, bottom: Float) {
        pFill.color = Theme.ink; c.drawRect(0f, if (framed) 0f else top, w, h, pFill)
        listHits.clear(); tabHits.clear(); gtabHits.clear(); backHit.setEmpty(); storeyHit.setEmpty(); rowHits.clear(); itemHits.clear()
        btnHits.clear(); pinHits.clear(); mapHit.setEmpty(); cardHit.setEmpty()
        settle()
        val e = if (nav.view == DungeonAtlas.View.PAGE) shownEntry() else null
        if (e != null) drawPage(c, e, w, h, top, bottom) else { nav.view = DungeonAtlas.View.LIST; drawList(c, w, h, top, bottom) }
    }

    /** the top: the room's header (the Map room) or a crumb row under the Quests room's tabs; returns where the content starts */
    private fun drawTop(c: Canvas, w: Float, top: Float, title: String, note: String?, page: Boolean): Float {
        if (framed) {
            UiKit.header(c, w, title, note, top)
            backHit.set(0f, 0f, w * 0.4f, top)
            return top
        }
        val tp = UiKit.bodyPaint(24f, Color.WHITE)
        var x = 16f
        val crumb = Tr.t(DjTab.TAB)
        val r = RectF(x, top + 6f, x + tp.measureText(crumb) + 48f, top + CRUMB_H - 6f)
        UiKit.tab(c, r, crumb, active = !page, textSize = 24f)
        if (page) backHit.set(r)
        x = r.right + 18f
        if (page) {
            val t = fit(UiKit.titlePaint(28f), title, w * 0.5f)
            val r2 = RectF(x, top + 6f, min(w - 16f, x + UiKit.titlePaint(28f).measureText(t) + 48f), top + CRUMB_H - 6f)
            UiKit.tab(c, r2, t, active = true, textSize = 24f)
            x = r2.right + 18f
        }
        note?.let { theirs(c, it, x, mid(UiKit.bodyPaint(21f), top + CRUMB_H / 2f), UiKit.bodyPaint(21f, Theme.textDim), w - x - 16f) }
        pFill.color = Theme.bronzeDim; c.drawRect(0f, top + CRUMB_H - 1f, w, top + CRUMB_H, pFill)
        return top + CRUMB_H
    }

    /** the prompts at the foot: the room's legend; under the Quests room's tabs B's way back is said there too */
    private fun drawFoot(c: Canvas, w: Float, h: Float, bottom: Float, lg: List<Pair<List<String>, String>>, back: Boolean) {
        val all = if (!framed && back) lg + (listOf(glyph("b")) to "Back") else lg
        if (all.isNotEmpty()) legend(c, all, w / 2f, h - bottom / 2f)
        if (framed) headBack(c, w)
    }

    // ---------------------------------------------------------------- the list
    private fun drawList(c: Canvas, w: Float, h: Float, top: Float, bottom: Float) {
        val y0 = drawTop(c, w, top, Tr.t(DjTab.TAB), null, page = false) + 8f
        val y1 = h - bottom - 4f
        UiKit.pane(c, RectF(0f, y0 - 8f, w, y1 + 4f))
        val rows = listRows()
        val l = listed()
        val tp = UiKit.bodyPaint(30f, Theme.text); val dp = UiKit.bodyPaint(24f, Theme.dim)
        // the 1613 runtime split: the dungeons' names come from the player's own game files; until that read has run the list says
        // plainly what it waits for ([waitFor]; nothing opens by itself meanwhile: DungeonAtlas.here finds nothing)
        if (l.isEmpty()) {
            if (!atlas.ready && atlas.shipped > 0) {
                val (title, why) = words(waitFor(PlayGate.gameActiveNow(), ArtHarvest.currentStep,
                    ArtHarvest.state is ArtHarvest.State.Running, ArtHarvest.lastFailure?.first))
                c.drawText(fit(tp, Tr.t(title), w - 64f), 32f, y0 + 40f, tp)
                c.drawText(fit(dp, Tr.t(why), w - 64f), 32f, y0 + 84f, dp)
            } else ours(c, NO_TABLE, 32f, y0 + 40f, dp)
            drawFoot(c, w, h, bottom, emptyList(), back = true)
            return
        }
        nav.sel = nav.sel.coerceIn(0, l.size - 1)
        val selKey = l[nav.sel].key
        // the selected row kept in view (rows are laid out first, then scrolled)
        var y = 0f
        var selTop = 0f; var selBot = 0f
        for (r in rows) {
            val rh = if (r is DungeonJournal.Row.Head) LIST_HEAD_H else LIST_ROW_H
            if (r.key == selKey) { selTop = y; selBot = y + rh }
            y += rh
        }
        val view = y1 - y0
        if (selTop < listScroll) listScroll = selTop
        if (selBot > listScroll + view) listScroll = selBot - view
        listScroll = listScroll.coerceIn(0f, max(0f, y - view))
        c.save(); c.clipRect(0f, y0, w, y1)
        y = y0 - listScroll
        var stop = 0
        for (r in rows) {
            when (r) {
                is DungeonJournal.Row.Head -> {
                    if (y + LIST_HEAD_H > y0 && y < y1) {
                        ours(c, r.words, 30f, y + 32f, UiKit.titlePaint(26f), w * 0.6f)
                        val np = UiKit.numberPaint(22f, Theme.dim)
                        c.drawText(r.count.toString(), w - 30f - np.measureText(r.count.toString()), y + 32f, np)
                        UiKit.paneRule(c, 24f, y + LIST_HEAD_H - 14f, w - 24f)
                    }
                    y += LIST_HEAD_H
                }
                is DungeonJournal.Row.Dg -> {
                    val i = stop++
                    val box = RectF(20f, y + 4f, w - 20f, y + LIST_ROW_H - 4f)
                    if (box.bottom > y0 && box.top < y1) {
                        drawDungeonRow(c, box, r.e, r.here, i == nav.sel)
                        listHits += RectF(box.left, max(box.top, y0), box.right, min(box.bottom, y1)) to i
                    }
                    y += LIST_ROW_H
                }
            }
        }
        c.restore()
        if (listScroll + view < y - y0 - 1f) UiKit.moveArrowsUpDown(c, RectF(0f, y0, w, y1 - 8f), up = false, down = true, size = 18f, width = 26f, around = true)
        drawFoot(c, w, h, bottom, listOf(listOf(glyph("a")) to "Open"), back = true)
    }

    private fun drawDungeonRow(c: Canvas, box: RectF, e: DungeonJournal.Entry, here: Boolean, sel: Boolean) {
        pFill.color = Theme.raised; c.drawRoundRect(box, 8f, 8f, pFill)
        if (sel && !quiet) UiKit.focus(c, box) else if (sel) UiKit.selectedRow(c, box)
        val s = box.height() - 16f
        val ir = RectF(box.left + 12f, box.top + 8f, box.left + 12f + s, box.top + 8f + s)
        dungeonIcon(c, ir, e)
        val tx = ir.right + 18f
        val tp = UiKit.bodyPaint(28f, Theme.text)
        val right = box.right - 16f
        var tagW = 0f
        if (here) {
            val hp = UiKit.bodyPaint(22f, Theme.ok)
            val t = Tr.t(DungeonJournal.HERE)
            tagW = hp.measureText(t) + 20f
            c.drawText(t, right - hp.measureText(t), box.top + 38f, hp)
        }
        theirs(c, e.name, tx, box.top + 38f, tp, right - tagW - tx)
        val sub = buildList {
            if (e.levels().isNotEmpty()) add(Tr.t(LEVELS) + " " + e.levels())
            if (e.forever) add(Tr.t(FOREVER))
            val nb = e.dj?.bosses ?: e.atlas?.bosses?.size ?: 0
            if (nb > 0) add(Tr.t(DjTab.fill(DjTab.BOSSES_N, nb)))
            val nq = e.dj?.quests ?: 0
            if (nq > 0) add(Tr.t(DjTab.fill(DjTab.QUESTS_N, nq)))
        }.joinToString("  ·  ")
        c.drawText(fit(UiKit.bodyPaint(21f, Theme.textDim), sub, right - tx), tx, box.top + 70f, UiKit.bodyPaint(21f, Theme.textDim))
        e.dj?.place?.takeIf { it.isNotEmpty() && box.width() > 900f }?.let { pl ->
            val pp = UiKit.bodyPaint(20f, Theme.dim)
            val pw = min(pp.measureText(pl), box.width() * 0.32f)
            c.drawText(fit(pp, pl, pw), right - pw, box.top + 70f, pp)
        }
    }

    /** the journal's icon of the dungeon (the game's icon art), else our own mark: a gate under a crown of the level colour */
    private fun dungeonIcon(c: Canvas, r: RectF, e: DungeonJournal.Entry) {
        val b = Icons.get(e.icon)
        if (b != null) {
            UiKit.slot(c, b, r.left, r.top, r.width(), Theme.bronze)
            return
        }
        pFill.color = Color.argb(255, 26, 20, 14); c.drawRoundRect(r, 8f, 8f, pFill)
        val cx = r.centerX(); val bot = r.bottom - r.height() * 0.18f
        val gw = r.width() * 0.46f; val gh = r.height() * 0.52f
        val arch = Path().apply {
            moveTo(cx - gw / 2f, bot); lineTo(cx - gw / 2f, bot - gh * 0.55f)
            quadTo(cx - gw / 2f, bot - gh, cx, bot - gh); quadTo(cx + gw / 2f, bot - gh, cx + gw / 2f, bot - gh * 0.55f)
            lineTo(cx + gw / 2f, bot); close()
        }
        pFill.color = if (e.forever) Color.rgb(64, 38, 92) else Color.rgb(70, 46, 26); c.drawPath(arch, pFill)
        pLine.color = Theme.gold; pLine.strokeWidth = 2.5f; c.drawPath(arch, pLine)
        pLine.strokeWidth = 2f
        for (k in 1..2) { val x = cx - gw / 2f + gw * k / 3f; c.drawLine(x, bot - gh * 0.62f, x, bot, pLine) }
        pLine.strokeWidth = 3f
        pLine.color = Theme.bronzeDim; c.drawRoundRect(r, 8f, 8f, pLine)
    }

    // ---------------------------------------------------------------- a dungeon's page
    private fun drawPage(c: Canvas, e: DungeonJournal.Entry, w: Float, h: Float, top: Float, bottom: Float) {
        val d = e.atlas
        val note = listOfNotNull(e.levels().takeIf { it.isNotEmpty() }?.let { Tr.t(LEVELS) + " " + it },
            if (e.forever) Tr.t(FOREVER) else null).joinToString("  ")
        val y0 = drawTop(c, w, top, e.name, note.ifEmpty { null }, page = true)
        val y1 = h - bottom
        val lw = min(COLUMN_W, w * 0.3f)
        UiKit.pane(c, RectF(0f, y0, lw, y1))
        UiKit.paneDivider(c, lw, y0, y1)
        drawColumn(c, e, 0f, y0 + 6f, lw - 6f, y1 - 4f)
        // the map's side: floor tabs over it (several floors), the map, a card
        val area = RectF(lw + 12f, y0 + 10f, w - 12f, y1 - 6f)
        pFill.color = Theme.field; c.drawRoundRect(area, 10f, 10f, pFill)
        var mapTop = area.top
        val gf = if (d != null && artOn(d)) gameFloors(d) else emptyList()
        if (d != null) mapTop = drawFloorTabs(c, d, gf, area) ?: mapTop
        val card = nav.card
        val bigCard = card != DungeonAtlas.Card.NONE
        val sel = nav.row
        val selBoss = bossAt(e, sel)
        val selQuest = if (selBoss == null) questAt(e, sel) else null
        var mapR = RectF(area.left + 6f, mapTop + 6f, area.right - 6f, area.bottom - 6f)
        var cardR: RectF? = null
        if (bigCard) {
            // the open card: beside the map (the map keeps the rest, its lit pin in view)
            val cw = min(CARD_W, mapR.width() * 0.5f)
            cardR = RectF(mapR.right - cw, mapR.top, mapR.right, mapR.bottom)
            mapR = RectF(mapR.left, mapR.top, cardR.left - 12f, mapR.bottom)
        } else if ((selBoss != null || selQuest != null) && !quiet) {
            // the small card: in the room the picture leaves under it, else over the map's foot
            val asp = d?.let { pictureAspect(it, gf) }
            val picH = if (asp != null) min(mapR.height(), mapR.width() / asp) else mapR.height()
            val ch = PEEK_H
            cardR = if (mapR.height() - picH >= ch + 10f) {
                mapR = RectF(mapR.left, mapR.top, mapR.right, mapR.bottom - ch - 10f)
                RectF(mapR.left, mapR.bottom + 10f, mapR.right, mapR.bottom + 10f + ch)
            } else RectF(mapR.left + 10f, mapR.bottom - ch - 10f, mapR.right - 10f, mapR.bottom - 10f)
        }
        mapHit.set(mapR)
        val lit = litAt(e)
        if (d != null) {
            c.save(); c.clipRect(mapR.left - 4f, mapR.top - 4f, mapR.right + 4f, mapR.bottom + 4f)
            litNow = lit
            drawMap(c, d, mapR, gf)
            c.restore()
        } else drawNoMap(c, e, mapR)
        cardR?.let { r ->
            cardHit.set(r)
            when {
                bigCard && card == DungeonAtlas.Card.BOSS && selBoss != null -> bossCard(c, e, selBoss, r, RectF(0f, y0, w, y1))
                bigCard && card == DungeonAtlas.Card.QUEST && selQuest != null -> questCard(c, selQuest, r)
                selBoss != null -> bossPeek(c, e, selBoss, r)
                selQuest != null -> questPeek(c, selQuest, r)
            }
        }
        if (!(bigCard && card == DungeonAtlas.Card.BOSS)) host.itemTip(c, null, null, RectF())
        // the prompts
        val lg = ArrayList<Pair<List<String>, String>>()
        when (card) {
            DungeonAtlas.Card.BOSS -> {
                if ((selBoss?.drops?.size ?: 0) > 0) lg += listOf(glyph("up"), glyph("down")) to LOOT
                lg += listOf(glyph("b")) to (if (nav.item >= 0) "Back" else "Close")
            }
            DungeonAtlas.Card.QUEST -> {
                if (questButtons(selQuest).isNotEmpty()) lg += listOf(glyph("a")) to "Select"
                lg += listOf(glyph("b")) to "Close"
            }
            DungeonAtlas.Card.NONE -> {
                if (selBoss != null || selQuest != null) lg += listOf(glyph("a")) to DjTab.DETAILS
                val floors = if (gf.isNotEmpty()) gf.size else d?.floors?.size ?: 0
                if (floors > 1) lg += (if (framed) listOf(glyph("lb"), glyph("rb")) else listOf(glyph("left"), glyph("right"))) to FLOOR
                if (d != null && gf.isEmpty() && storeys().size > 1 && plans.map == d.map) lg += listOf(glyph("x")) to LEVEL
            }
        }
        drawFoot(c, w, h, bottom, lg, back = card == DungeonAtlas.Card.NONE)
    }

    /** the game's floors / the wings as tabs along the map's top (several only); returns the map's new top, null = none drawn */
    private fun drawFloorTabs(c: Canvas, d: DungeonAtlas.Dungeon, gf: List<DungeonMaps.Floor>, area: RectF): Float? {
        val n = if (gf.isNotEmpty()) gf.size else d.floors.size
        if (n <= 1) return null
        if (gf.isNotEmpty()) gfloor = gfloor.coerceIn(0, gf.size - 1)
        var labels = if (gf.isNotEmpty()) gf.indices.map { floorLabel(d, it) } else d.floors.map { d.floorName(it) }
        val tw = min(260f, (area.width() - 24f) / n)
        var ts = 22f
        fun longest(l: List<String>) = l.maxOf { UiKit.bodyPaint(ts, Theme.text).measureText(it) }
        var shared: String? = ""
        // too long for their tabs at a readable size (many floors: Blackrock Spire, Dire Maul, Shadowfang Keep): shortened, not
        // squeezed: the shared words said once beside the row ("Lower Spire" / "Floor"), the tabs their numbers
        fun fits(l: List<String>) = longest(l) <= (tw - 26f) * ts / TAB_MIN_TEXT
        if (gf.isNotEmpty() && !fits(labels)) {
            val opts = shortTabs(labels)
            val (short, sh) = opts.firstOrNull { fits(it.first) } ?: opts.last()
            labels = short; shared = sh
        }
        val lg = longest(labels)
        if (lg > tw - 26f) ts = max(13f, ts * (tw - 26f) / lg)
        var x = area.left + 12f
        if (shared != "") {
            val sp = UiKit.bodyPaint(20f, Theme.dim)
            val t = shared ?: Tr.t(FLOOR)
            c.drawText(t, x, mid(sp, area.top + 34f), sp); x += sp.measureText(t) + 14f
        }
        val tw2 = min(tw, (area.right - 12f - x) / n)
        for (i in 0 until n) {
            val r = RectF(x + i * tw2, area.top + 8f, x + (i + 1) * tw2 - 6f, area.top + 60f)
            if (gf.isNotEmpty()) { UiKit.tab(c, r, labels[i], active = i == gfloor, textSize = ts); gtabHits += r to i }
            else { val f = d.floors[i]; UiKit.tab(c, r, labels[i], active = f.id == floor, textSize = ts); tabHits += r to f.id }
        }
        return area.top + 64f
    }

    /** the shape of the picture the page draws for [d] (across / down), null = a drawing that fills its box */
    private fun pictureAspect(d: DungeonAtlas.Dungeon, gf: List<DungeonMaps.Floor>): Float? {
        if (gf.isNotEmpty()) return gf.getOrNull(gfloor)?.let { it.w.toFloat() / it.h }
        return when (drawingOf(d.forever, d.id)) {
            Drawing.SREYES -> sreyesArt(d.id)?.let { it.width.toFloat() / (it.height + 30f * it.height / 600f) }
            Drawing.OURS -> foreverArt(d.map)?.let { it.width.toFloat() / it.height }
            Drawing.PLAN -> null
        }
    }

    private fun drawMap(c: Canvas, d: DungeonAtlas.Dungeon, pr: RectF, gf: List<DungeonMaps.Floor>) {
        val show = showOf(d)
        if (show == DungeonMaps.Show.ART) drawArt(c, d, pr, gf)
        else {
            plans.want(d.map)                     // its plans (again every 30 s while none is baked: the bake builds it first now)
            drawOurs(c, d, pr)
            // 1616: the game has a map of this dungeon that is not made yet: said plainly, over today's drawing
            if (show == DungeonMaps.Show.BUILDING) note(c, pr, Tr.t(artWords(artWait(PlayGate.gameActiveNow(), ArtHarvest.currentStep,
                ArtHarvest.lastFailure?.first))))
        }
    }

    /** a journal-only dungeon (no map of ours): its icon large, its place, said plainly */
    private fun drawNoMap(c: Canvas, e: DungeonJournal.Entry, r: RectF) {
        val s = min(160f, r.height() * 0.3f)
        val ir = RectF(r.centerX() - s / 2f, r.centerY() - s, r.centerX() + s / 2f, r.centerY())
        dungeonIcon(c, ir, e)
        val tp = UiKit.titlePaint(30f).apply { textAlign = Paint.Align.CENTER }
        c.drawText(fit(tp, e.name, r.width() - 40f), r.centerX(), ir.bottom + 50f, tp)
        val dp = UiKit.bodyPaint(22f, Theme.textDim).apply { textAlign = Paint.Align.CENTER }
        e.dj?.place?.takeIf { it.isNotEmpty() }?.let { c.drawText(fit(dp, it, r.width() - 40f), r.centerX(), ir.bottom + 90f, dp) }
        c.drawText(fit(dp, Tr.t(NO_MAP), r.width() - 40f), r.centerX(), ir.bottom + 128f, UiKit.bodyPaint(21f, Theme.dim).apply { textAlign = Paint.Align.CENTER })
    }

    // ---------------------------------------------------------------- the slim column: bosses, then quests
    private fun drawColumn(c: Canvas, e: DungeonJournal.Entry, x0: Float, y0: Float, x1: Float, y1: Float) {
        val bosses = bossesOf(e)
        val qs = questsOf(e)
        val kills = e.atlas?.let { killsOf(it) }.orEmpty()
        val inRun = e.atlas != null && run.id == e.atlas.map
        data class Line(val kind: Int, val row: Int, val h: Float)     // kind 0 heading bosses, 1 boss, 2 heading quests, 3 quest, 4 note
        val lines = ArrayList<Line>()
        lines += Line(0, -1, COL_HEAD_H)
        if (bosses.isEmpty()) lines += Line(4, 0, 40f)
        bosses.indices.forEach { lines += Line(1, it, BOSS_ROW_H) }
        lines += Line(2, -1, COL_HEAD_H)
        if (qs.isEmpty()) lines += Line(4, 1, 40f)
        qs.indices.forEach { lines += Line(3, bosses.size + it, QUEST_ROW_H) }
        // the selected row kept in view
        var y = 0f
        for (l in lines) {
            if ((l.kind == 1 || l.kind == 3) && l.row == nav.row) {
                if (y < pageScroll) pageScroll = max(0f, y - COL_HEAD_H)
                if (y + l.h > pageScroll + (y1 - y0)) pageScroll = y + l.h - (y1 - y0)
            }
            y += l.h
        }
        pageScroll = pageScroll.coerceIn(0f, max(0f, y - (y1 - y0)))
        c.save(); c.clipRect(x0, y0, x1, y1)
        y = y0 - pageScroll
        val hp = UiKit.titlePaint(25f)
        val np = UiKit.numberPaint(21f, Theme.dim)
        for (l in lines) {
            if (y + l.h > y0 && y < y1) when (l.kind) {
                0 -> {
                    ours(c, BOSSES, x0 + 16f, y + 30f, hp, x1 - x0 - 90f)
                    if (bosses.isNotEmpty()) {
                        val t = if (inRun) "${bosses.count { killed(e, it) }}/${bosses.size}" else "${bosses.size}"
                        c.drawText(t, x1 - 12f - np.measureText(t), y + 30f, np)
                    }
                }
                2 -> {
                    ours(c, QUESTS, x0 + 16f, y + 30f, hp, x1 - x0 - 90f)
                    if (qs.isNotEmpty()) c.drawText("${qs.size}", x1 - 12f - np.measureText("${qs.size}"), y + 30f, np)
                }
                4 -> ours(c, if (l.row == 0) NO_BOSSES else if (e.dj != null && journal.detail(e.dj.k) == null) WAITING else NO_QUESTS,
                    x0 + 20f, y + 26f, UiKit.bodyPaint(19f, Theme.dim), x1 - x0 - 30f)
                1 -> bossRow(c, e, bosses[l.row], l.row, RectF(x0 + 6f, y + 2f, x1, y + l.h - 2f), kills)
                3 -> questRow(c, qs[l.row - bosses.size], l.row, RectF(x0 + 6f, y + 2f, x1, y + l.h - 2f))
            }
            if ((l.kind == 1 || l.kind == 3)) rowHits += RectF(x0, max(y, y0), x1, min(y + l.h, y1)) to l.row
            y += l.h
        }
        c.restore()
        if (pageScroll + (y1 - y0) < y - y0 + pageScroll - 1f) UiKit.moveArrowsUpDown(c, RectF(x0, y0, x1, y1 - 6f), up = false, down = true, size = 16f, width = 24f, around = true)
    }

    private fun rowFocus(c: Canvas, box: RectF, sel: Boolean) {
        if (!sel) return
        if (quiet || nav.card != DungeonAtlas.Card.NONE) UiKit.selectedRow(c, box) else UiKit.focus(c, box)
    }

    private fun bossRow(c: Canvas, e: DungeonJournal.Entry, b: DungeonJournal.Boss, row: Int, box: RectF, kills: List<DungeonAtlas.Kill>) {
        val sel = row == nav.row
        rowFocus(c, box, sel)
        val k = killed(e, b)
        val s = box.height() - 12f
        val pr = RectF(box.left + 6f, box.top + 6f, box.left + 6f + s, box.top + 6f + s)
        portrait(c, pr, b, k)
        val tx = pr.right + 12f
        val tp = UiKit.bodyPaint(23f, if (k) Theme.dim else Theme.text)
        val num = if (e.atlas?.orderKnown == true && b.at >= 0) "${b.at + 1}. " else ""
        c.drawText(fit(tp, num + b.name, box.right - 8f - tx), tx, box.top + 30f, tp)
        val sub = buildList {
            if (k) add(Tr.t(DjTab.KILLED))
            if (b.level > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, b.level)))
            if (b.drops.isNotEmpty()) add(Tr.t(DjTab.fill(DjTab.DROPS_N, b.drops.size)))
            if (b.at < 0 && e.atlas != null) add(Tr.t(NO_PIN))
        }.joinToString("  ·  ")
        val sp = UiKit.bodyPaint(18f, if (k) Theme.ok else Theme.textDim)
        c.drawText(fit(sp, sub, box.right - 8f - tx), tx, box.top + 56f, sp)
    }

    private fun questRow(c: Canvas, q: DungeonJournal.Quest, row: Int, box: RectF) {
        rowFocus(c, box, row == nav.row)
        val st = questState(q)
        questMark(c, box.left + 24f, box.centerY(), st)
        val tx = box.left + 48f
        val tp = UiKit.bodyPaint(22f, if (st == 2) Theme.dim else Theme.text)
        c.drawText(fit(tp, q.name, box.right - 8f - tx), tx, box.top + 27f, tp)
        val sub = buildList {
            if (q.level > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, q.level)))
            add(Tr.t(stWord(st)))
        }.joinToString("  ·  ")
        val sp = UiKit.bodyPaint(18f, Theme.textDim)
        c.drawText(fit(sp, sub, box.right - 8f - tx), tx, box.top + 50f, sp)
    }

    /** a quest's state: the journal's (2 done, 1 in the log, 0 not yet), the log's when the journal has none */
    private fun questState(q: DungeonJournal.Quest): Int = q.dj?.st ?: if (host.logQuest(q.id) != null) 1 else 0
    private fun stWord(st: Int) = when (st) { 2 -> DjTab.DONE; 1 -> DjTab.IN_LOG; else -> DjTab.NOT_YET }

    // ---------------------------------------------------------------- the pictures
    /**
     * a boss's portrait in [r]: the journal add-on's own picture of it (read from the player's install: [DjPortraits]), else the game
     * icon it shows for it, else our own skull; greyed with a tick once this run killed it
     */
    private fun portrait(c: Canvas, r: RectF, b: DungeonJournal.Boss, killed: Boolean) {
        val bmp = b.dj?.let { DjPortraits.get(it.portrait.ifEmpty { null }) ?: Icons.get(it.pic) }
        val rr = r.width() * 0.16f
        pFill.color = Color.argb(255, 14, 10, 8); c.drawRoundRect(r, rr, rr, pFill)
        if (bmp != null) {
            c.save()
            c.clipPath(Path().apply { addRoundRect(r, rr, rr, Path.Direction.CW) })
            c.drawBitmap(bmp, null, r, if (killed) pGrey else pBmp)
            c.restore()
        } else skull(c, r, killed)
        pLine.color = if (killed) Theme.bronzeDim else Theme.gold; pLine.strokeWidth = max(2f, r.width() / 28f)
        c.drawRoundRect(r, rr, rr, pLine); pLine.strokeWidth = 3f
        if (killed) {
            val cx = r.right - r.width() * 0.2f; val cy = r.bottom - r.height() * 0.2f; val s = r.width() * 0.16f
            pFill.color = Color.argb(230, 20, 40, 16); c.drawCircle(cx, cy, s * 1.25f, pFill)
            pLine.color = Theme.ok; pLine.strokeWidth = max(2.5f, s * 0.35f)
            c.drawPath(Path().apply { moveTo(cx - s * 0.6f, cy); lineTo(cx - s * 0.15f, cy + s * 0.5f); lineTo(cx + s * 0.7f, cy - s * 0.55f) }, pLine)
            pLine.strokeWidth = 3f
        }
    }

    /** our own skull (drawn: no art of the add-on's, none of the game's), for a boss without a portrait */
    private fun skull(c: Canvas, r: RectF, dim: Boolean) {
        val cx = r.centerX(); val s = r.width()
        val bone = if (dim) Color.rgb(120, 112, 98) else Color.rgb(226, 214, 186)
        val shade = Color.argb(255, 30, 22, 16)
        // a dim red ground
        pFill.color = if (dim) Color.rgb(40, 34, 30) else Color.rgb(72, 22, 16)
        c.drawCircle(cx, r.centerY(), s * 0.42f, pFill)
        // the cranium and the jaw
        pFill.color = bone
        c.drawOval(RectF(cx - s * 0.27f, r.top + s * 0.16f, cx + s * 0.27f, r.top + s * 0.66f), pFill)
        c.drawRoundRect(RectF(cx - s * 0.16f, r.top + s * 0.56f, cx + s * 0.16f, r.top + s * 0.8f), s * 0.05f, s * 0.05f, pFill)
        // the eyes and the nose
        pFill.color = shade
        c.drawOval(RectF(cx - s * 0.2f, r.top + s * 0.38f, cx - s * 0.05f, r.top + s * 0.52f), pFill)
        c.drawOval(RectF(cx + s * 0.05f, r.top + s * 0.38f, cx + s * 0.2f, r.top + s * 0.52f), pFill)
        c.drawPath(Path().apply { moveTo(cx, r.top + s * 0.53f); lineTo(cx - s * 0.04f, r.top + s * 0.61f); lineTo(cx + s * 0.04f, r.top + s * 0.61f); close() }, pFill)
        // the teeth
        pLine.color = shade; pLine.strokeWidth = max(1.5f, s / 40f)
        for (k in -1..1) { val x = cx + k * s * 0.06f; c.drawLine(x, r.top + s * 0.66f, x, r.top + s * 0.79f, pLine) }
        pLine.strokeWidth = 3f
    }

    /** an item's icon (the game's art from the icon pack), its quality's edge; a plain dark square while the icon is not there */
    private fun itemIcon(c: Canvas, x: Float, y: Float, s: Float, it: DjTab.Item) {
        val q = quality(it.quality)
        pFill.color = Color.argb(255, 18, 14, 10); c.drawRect(x, y, x + s, y + s, pFill)
        val b = if (it.icon > 0) Icons.get(it.icon) else null
        UiKit.slot(c, b, x, y, s, q)
    }

    private fun questMark(c: Canvas, cx: Float, cy: Float, st: Int) {
        when (st) {
            2 -> { pLine.color = Theme.ok; pLine.strokeWidth = 3.2f
                c.drawPath(Path().apply { moveTo(cx - 9f, cy); lineTo(cx - 3f, cy + 7f); lineTo(cx + 10f, cy - 8f) }, pLine); pLine.strokeWidth = 3f }
            1 -> { val p = Path().apply { moveTo(cx, cy - 11f); lineTo(cx + 11f, cy); lineTo(cx, cy + 11f); lineTo(cx - 11f, cy); close() }
                pFill.color = Theme.gold; c.drawPath(p, pFill) }
            else -> { val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 209, 0); isFakeBoldText = true
                textAlign = Paint.Align.CENTER; textSize = 32f; setShadowLayer(3f, 0f, 1f, Color.BLACK) }
                c.drawText("!", cx, mid(p, cy), p) }
        }
    }

    private fun quality(q: Int): Int = when (q) {
        0 -> Color.rgb(157, 157, 157); 1 -> Color.WHITE; 2 -> Color.rgb(30, 255, 0); 3 -> Color.rgb(0, 112, 221)
        4 -> Color.rgb(163, 53, 238); 5 -> Color.rgb(255, 128, 0); else -> Theme.text
    }

    // ---------------------------------------------------------------- the cards
    /** the small card of the selected boss: its portrait, name, level, state and its loot's icons */
    private fun bossPeek(c: Canvas, e: DungeonJournal.Entry, b: DungeonJournal.Boss, r: RectF) {
        val inner = UiKit.menu(c, r, solid = false)
        val k = killed(e, b)
        val s = inner.height() - 8f
        val pr = RectF(inner.left + 4f, inner.top + 4f, inner.left + 4f + s, inner.top + 4f + s)
        portrait(c, pr, b, k)
        val tx = pr.right + 16f
        theirs(c, b.name, tx, inner.top + 34f, UiKit.titlePaint(28f), inner.right - tx - 8f)
        val meta = buildList {
            if (b.level > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, b.level)))
            if (k) add(Tr.t(DjTab.KILLED))
            if (b.drops.isNotEmpty()) add(Tr.t(DjTab.fill(DjTab.DROPS_N, b.drops.size)))
        }.joinToString("  ·  ")
        c.drawText(fit(UiKit.bodyPaint(20f, Theme.textDim), meta, inner.right - tx - 8f), tx, inner.top + 62f, UiKit.bodyPaint(20f, Theme.textDim))
        val isz = 44f
        var x = tx
        val iy = inner.bottom - isz - 6f
        for (it in b.drops) {
            if (x + isz > inner.right - 6f) break
            itemIcon(c, x, iy, isz, it); x += isz + 8f
        }
        if (b.drops.isEmpty()) ours(c, DjTab.NO_DROPS, tx, inner.bottom - 22f, UiKit.bodyPaint(19f, Theme.dim), inner.right - tx)
    }

    /** the small card of the selected quest: its state, name, level and objective's first line */
    private fun questPeek(c: Canvas, q: DungeonJournal.Quest, r: RectF) {
        val inner = UiKit.menu(c, r, solid = false)
        val st = questState(q)
        questMark(c, inner.left + 26f, inner.top + 30f, st)
        val tx = inner.left + 52f
        theirs(c, q.name, tx, inner.top + 38f, UiKit.titlePaint(28f), inner.right - tx - 8f)
        val meta = questMeta(q, st)
        c.drawText(fit(UiKit.bodyPaint(20f, Theme.textDim), meta, inner.right - tx - 8f), tx, inner.top + 66f, UiKit.bodyPaint(20f, Theme.textDim))
        q.dj?.objective?.takeIf { it.isNotEmpty() }?.let { wrap(c, it, tx, inner.top + 76f, inner.right - tx - 8f, UiKit.bodyPaint(20f, Theme.text), 2) }
    }

    private fun questMeta(q: DungeonJournal.Quest, st: Int): String = buildList {
        if (q.level > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, q.level)))
        add(Tr.t(stWord(st)))
        if (q.min > 0) add(Tr.t(DjTab.fill(DjTab.MIN_LEVEL_N, q.min)))
        q.dj?.faction?.takeIf { it.isNotEmpty() }?.let { add(it) }
    }.joinToString("  ·  ")

    /** the open boss card: portrait, name, level, state; its loot as the game lists it (icon, quality name, slot), walked with Up / Down */
    private fun bossCard(c: Canvas, e: DungeonJournal.Entry, b: DungeonJournal.Boss, r: RectF, bounds: RectF) {
        val inner = UiKit.menu(c, r, solid = true)
        val k = killed(e, b)
        val ps = min(128f, inner.width() * 0.32f)
        val pr = RectF(inner.left + 8f, inner.top + 8f, inner.left + 8f + ps, inner.top + 8f + ps)
        portrait(c, pr, b, k)
        val tx = pr.right + 16f
        val tw = inner.right - tx - 8f
        val tp = UiKit.titlePaint(30f)
        var y = inner.top + 8f + wrapTitle(c, b.name, tx, inner.top + 8f, tw, tp)
        val meta = buildList {
            if (b.level > 0) add(Tr.t(DjTab.fill(DjTab.LEVEL_N, b.level)))
            if (k) add(Tr.t(DjTab.KILLED))
        }.joinToString("  ·  ")
        if (meta.isNotEmpty()) { c.drawText(fit(UiKit.bodyPaint(21f, Theme.textDim), meta, tw), tx, y + 24f, UiKit.bodyPaint(21f, Theme.textDim)); y += 34f }
        y = max(y, pr.bottom) + 14f
        ours(c, DjTab.DROPS, inner.left + 12f, y + 24f, UiKit.titlePaint(24f)); y += 34f
        UiKit.paneRule(c, inner.left + 8f, y - 6f, inner.right - 8f)
        if (b.drops.isEmpty()) { ours(c, DjTab.NO_DROPS, inner.left + 14f, y + 28f, UiKit.bodyPaint(20f, Theme.dim)); host.itemTip(c, null, null, bounds); return }
        val top = y + 4f
        val bot = inner.bottom - 4f
        val view = bot - top
        val at = nav.item
        var s = if (at >= 0) max(0f, (at + 1) * LOOT_H - view) else 0f
        s = s.coerceIn(0f, max(0f, b.drops.size * LOOT_H - view))
        c.save(); c.clipRect(inner.left, top, inner.right, bot)
        var tipItem: DjTab.Item? = null
        var tipBox: RectF? = null
        y = top - s
        for ((i, it) in b.drops.withIndex()) {
            val box = RectF(inner.left + 4f, y + 2f, inner.right - 4f, y + LOOT_H - 2f)
            if (box.bottom > top && box.top < bot) {
                if (i == at) { UiKit.focus(c, box); tipItem = it; tipBox = RectF(box) }
                val isz = LOOT_H - 12f
                itemIcon(c, box.left + 6f, box.top + 4f, isz, it)
                val nx = box.left + isz + 18f
                val sp = UiKit.bodyPaint(17f, Theme.dim)
                val slotW = if (it.slot.isNotEmpty()) min(sp.measureText(it.slot) + 10f, box.width() * 0.34f) else 0f
                theirs(c, it.name.ifEmpty { "…" }, nx, mid(UiKit.bodyPaint(21f), box.centerY()), UiKit.bodyPaint(21f, quality(it.quality)), box.right - nx - slotW - 10f)
                if (slotW > 0f) theirs(c, it.slot, box.right - slotW, mid(sp, box.centerY()), sp, slotW - 6f)
                itemHits += RectF(box.left, max(box.top, top), box.right, min(box.bottom, bot)) to i
            }
            y += LOOT_H
        }
        c.restore()
        if (b.drops.size * LOOT_H - s > view + 1f) UiKit.moveArrowsUpDown(c, RectF(inner.left, top, inner.right, bot - 4f), up = false, down = true, size = 16f, width = 24f, around = true)
        host.itemTip(c, tipItem, tipBox, bounds)
    }

    /** the open quest card: name, level / state / faction, objective, the log's objectives, start spot, rewards; Track / Show on map */
    private fun questCard(c: Canvas, q: DungeonJournal.Quest, r: RectF) {
        val inner = UiKit.menu(c, r, solid = true)
        val st = questState(q)
        val x = inner.left + 12f
        val tw = inner.width() - 24f
        var y = inner.top + 8f + wrapTitle(c, q.name, x, inner.top + 8f, tw, UiKit.titlePaint(30f))
        c.drawText(fit(UiKit.bodyPaint(21f, Theme.textDim), questMeta(q, st), tw), x, y + 22f, UiKit.bodyPaint(21f, Theme.textDim)); y += 36f
        UiKit.paneRule(c, inner.left + 8f, y, inner.right - 8f); y += 16f
        val btnTop = inner.bottom - BTN_H - 8f
        c.save(); c.clipRect(inner.left, y, inner.right, btnTop - 6f)
        q.dj?.objective?.takeIf { it.isNotEmpty() }?.let { y = wrap(c, it, x, y, tw, UiKit.bodyPaint(21f, Theme.text), 6) }
        // the log's objectives (the quest is in the log)
        host.logQuest(q.id)?.optJSONArray("obj")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val done = o.optInt("need", 0) > 0 && o.optInt("have", 0) >= o.optInt("need", 0)
                val t = o.optString("t")
                if (t.isEmpty()) continue
                questMark(c, x + 10f, y + 16f, if (done) 2 else 1)
                theirs(c, t, x + 30f, y + 24f, UiKit.bodyPaint(20f, if (done) Theme.dim else Theme.text), tw - 30f); y += 32f
            }
        }
        q.dj?.spot?.words?.let { theirs(c, it, x, y + 24f, UiKit.bodyPaint(19f, Theme.dim), tw); y += 36f }
        val rw = q.dj?.rewards.orEmpty()
        if (rw.isNotEmpty() || q.dj?.rewardWords?.isNotEmpty() == true) {
            ours(c, DjTab.REWARDS, x, y + 26f, UiKit.titlePaint(24f)); y += 36f
            q.dj?.rewardWords?.takeIf { it.isNotEmpty() }?.let { theirs(c, it, x, y + 18f, UiKit.bodyPaint(18f, Theme.textDim), tw); y += 28f }
            for (it in rw) {
                val isz = 40f
                itemIcon(c, x, y + 2f, isz, it)
                theirs(c, it.name.ifEmpty { "…" }, x + isz + 12f, mid(UiKit.bodyPaint(20f), y + 2f + isz / 2f), UiKit.bodyPaint(20f, quality(it.quality)), tw - isz - 14f)
                y += isz + 8f
            }
        }
        c.restore()
        // the buttons
        val btns = questButtons(q)
        if (btns.isEmpty()) return
        val gap = 10f
        val bw = (inner.width() - 16f - gap * (btns.size - 1)) / btns.size
        for ((i, key) in btns.withIndex()) {
            val br = RectF(inner.left + 8f + i * (bw + gap), btnTop, inner.left + 8f + i * (bw + gap) + bw, btnTop + BTN_H)
            val label = when (key) { BTN_TRACK -> if (host.tracked(q.id)) DjTab.UNTRACK else DjTab.TRACK; else -> DjTab.SHOW_ON_MAP }
            val focus = i == nav.btn.coerceIn(0, btns.size - 1) && !quiet
            if (focus) UiKit.button(c, br, label, glyph("a")) else UiKit.button(c, br, label)
            if (focus) UiKit.focus(c, br)
            btnHits += br to i
        }
    }

    /** a title over at most two lines; returns its height */
    private fun wrapTitle(c: Canvas, s: String, x: Float, y: Float, w: Float, p: Paint): Float {
        val tp = TextPaint(p)
        if (tp.measureText(s) <= w) { c.drawText(s, x, y + 30f, tp); return 40f }
        val end = wrap(c, s, x, y - 2f, w, tp, 2, step = 34f)
        return end - y
    }

    /** words over at most [lines] lines; returns the y under them */
    private fun wrap(c: Canvas, s: String, x: Float, y0: Float, tw: Float, p: Paint, lines: Int, step: Float = 28f): Float {
        val tp = TextPaint(p)
        var y = y0
        var rest = s.trim()
        var n = 0
        while (rest.isNotEmpty() && n < lines) {
            var cut = tp.breakText(rest, true, tw, null)
            if (cut < rest.length) { val sp = rest.lastIndexOf(' ', cut); if (sp > 0) cut = sp }
            val line = if (n == lines - 1 && cut < rest.length) TextUtils.ellipsize(rest, tp, tw, TextUtils.TruncateAt.END).toString() else rest.substring(0, cut)
            c.drawText(line, x, y + 24f, tp)
            rest = rest.substring(min(cut, rest.length)).trim(); n++; y += step
        }
        return y + 8f
    }

    /** the atlas boss whose pin is lit this frame (-1 none): the map's drawings read it */
    private var litNow = -1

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
     * the credit under it; the boss pins on their default spots ([SreyesPins]; a spot a player moved before the edit mode went is kept),
     * the selected boss's lit; the bosses with no spot counted
     */
    private fun drawSreyes(c: Canvas, d: DungeonAtlas.Dungeon, r: RectF, b: Bitmap) {
        val pad = 12f; val creditH = 30f
        val k = min((r.width() - 2 * pad) / b.width, (r.height() - 2 * pad - creditH) / b.height)
        val dw = b.width * k; val dh = b.height * k
        val top = r.top + pad + (r.height() - 2 * pad - creditH - dh) / 2f
        artRect.set(r.centerX() - dw / 2f, top, r.centerX() + dw / 2f, top + dh)
        sreyesRect.set(artRect)
        c.drawBitmap(b, null, artRect, pBmp)
        // his credit, whole, under his map (smaller rather than cut when the map is small: an open card beside it)
        val cp = UiKit.bodyPaint(19f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
        val cw = cp.measureText(SreyesMaps.CREDIT)
        if (cw > r.width() - 8f) cp.textSize = max(9f, 19f * (r.width() - 8f) / cw)
        c.drawText(SreyesMaps.CREDIT, r.centerX(), artRect.bottom + 22f, cp)
        // the way in: our own small marker (a green door arch)
        SreyesPins.entrance(d.id)?.let { (ex, ey) ->
            val x = fx(ex); val y = fy(ey)
            val path = Path().apply { moveTo(x - 9f, y + 9f); lineTo(x - 9f, y - 2f); quadTo(x - 9f, y - 11f, x, y - 11f)
                quadTo(x + 9f, y - 11f, x + 9f, y - 2f); lineTo(x + 9f, y + 9f); close() }
            pFill.color = ENTRANCE_GREEN; c.drawPath(path, pFill)
            pLine.color = Theme.gold; pLine.strokeWidth = 2f; c.drawPath(path, pLine); pLine.strokeWidth = 3f
        }
        // the pins: small, numbered as the list (the order not known: the boss's initial); the lit one last, over the others
        val placed = placedOf(d)
        val np = UiKit.numberPaint(13f, Theme.text).apply { textAlign = Paint.Align.CENTER }
        for ((i, bo) in d.bosses.withIndex()) {
            if (i == litNow) continue
            val p = placed[bo.name] ?: continue
            pin(c, fx(p.first), fy(p.second), i, d, DungeonAtlas.killed(bo, killsOf(d)), np, big = false)
        }
        d.bosses.getOrNull(litNow)?.let { bo ->
            placed[bo.name]?.let { p ->
                litMark(c, fx(p.first), fy(p.second), bo.name, artRect)
                pin(c, fx(p.first), fy(p.second), litNow, d, DungeonAtlas.killed(bo, killsOf(d)),
                    UiKit.numberPaint(17f, Theme.text).apply { textAlign = Paint.Align.CENTER }, big = true)
            }
        }
        val un = SreyesPins.unplaced(d.bosses.map { it.name }, placed)
        if (un > 0) c.drawText(Tr.t(UNPLACED) + " ($un)", r.left + 16f, r.bottom - 10f, UiKit.bodyPaint(18f, Theme.dim))
    }

    // ---------------------------------------------------------------- the pins on his maps (their default spots; read only)
    /** the spots ([SreyesPins.Store]: the defaults, a player's earlier own over them; set by the room) */
    var pins: SreyesPins.Store? = null
    private val sreyesRect = RectF()
    private fun fx(f: Double) = sreyesRect.left + (f * sreyesRect.width()).toFloat()
    private fun fy(f: Double) = sreyesRect.top + (f * sreyesRect.height()).toFloat()
    /** [d]'s spots on his map: the defaults, a player's own over them ([SreyesPins.defaultsOf] without a store) */
    fun placedOf(d: DungeonAtlas.Dungeon): Map<String, Pair<Double, Double>> = pins?.of(d.id) ?: SreyesPins.defaultsOf(d.id)
    private fun pin(c: Canvas, x: Float, y: Float, i: Int, d: DungeonAtlas.Dungeon, killed: Boolean, np: Paint, big: Boolean) {
        val rad = if (big) 15f else 10f
        pFill.color = if (killed) Color.argb(225, 60, 60, 60) else PIN_RED
        c.drawCircle(x, y, rad, pFill)
        pLine.color = Theme.gold; pLine.strokeWidth = if (big) 3f else 2f; c.drawCircle(x, y, rad, pLine); pLine.strokeWidth = 3f
        // the order not known (Forever's): the boss's initial, so two pins are told apart
        val t = if (d.orderKnown) "${i + 1}" else d.bosses.getOrNull(i)?.name?.firstOrNull { it.isLetter() }?.uppercase() ?: "!"
        c.drawText(t, x, y - (np.ascent() + np.descent()) / 2f, np)
        pinHits += Triple(x, y, i)
    }

    /** the lit pin's look: a glowing gold ring round it and the boss's name on a dark plate beside it (kept inside [bounds]) */
    private fun litMark(c: Canvas, x: Float, y: Float, name: String, bounds: RectF) {
        for ((rad, a) in listOf(34f to 60, 27f to 110)) { pFill.color = Color.argb(a, 255, 209, 80); c.drawCircle(x, y, rad, pFill) }
        pLine.color = Color.rgb(255, 224, 120); pLine.strokeWidth = 3f; c.drawCircle(x, y, 24f, pLine)
        val tp = UiKit.bodyPaint(20f, Color.WHITE)
        val t = fit(tp, name, 280f)
        val tw = tp.measureText(t)
        var lx = x + 32f
        if (lx + tw + 12f > bounds.right) lx = x - 32f - tw
        val ly = (y - 30f).coerceIn(bounds.top + 4f, bounds.bottom - 34f)
        pFill.color = Color.argb(225, 16, 11, 7); c.drawRoundRect(lx - 8f, ly, lx + tw + 8f, ly + 30f, 6f, 6f, pFill)
        pLine.color = Theme.gold; pLine.strokeWidth = 1.5f; c.drawRoundRect(lx - 8f, ly, lx + tw + 8f, ly + 30f, 6f, 6f, pLine); pLine.strokeWidth = 3f
        c.drawText(t, lx, ly + 22f, tp)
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
        var lit: Triple<Float, Float, String>? = null
        for ((i, b) in d.bosses.withIndex()) {
            val (x, y) = if (bossAt != null) bossAt(i, b) ?: continue
                else { val p = b.pin ?: continue; if (!on(p, b.floor)) continue; sx(p.y) to sy(p.x) }
            val k = DungeonAtlas.killed(b, killsOf(d))
            if (i == litNow) { lit = Triple(x, y, b.name); continue }
            pFill.color = if (k) Color.argb(220, 60, 60, 60) else Color.argb(235, 150, 20, 16)
            c.drawCircle(x, y, 17f, pFill)
            pLine.color = if (b.floor == floor) Theme.gold else Theme.bronzeDim; c.drawCircle(x, y, 17f, pLine)
            c.drawText(if (d.orderKnown) "${i + 1}" else "!", x, y - (np.ascent() + np.descent()) / 2f, np)
            pinHits += Triple(x, y, i)
        }
        for (t in d.rares) { val p = t.pin?.takeIf { on(it, t.floor) } ?: continue; pFill.color = Color.argb(230, 200, 170, 40); c.drawCircle(sx(p.y), sy(p.x), 9f, pFill) }
        for (t in d.objects) { val p = t.pin?.takeIf { on(it, t.floor) } ?: continue; pFill.color = Color.argb(230, 90, 170, 220); c.drawRect(sx(p.y) - 7f, sy(p.x) - 7f, sx(p.y) + 7f, sy(p.x) + 7f, pFill) }
        // the selected boss's pin lit, over everything
        lit?.let { (x, y, name) ->
            val b = d.bosses[litNow]
            litMark(c, x, y, name, RectF(c.clipBounds))
            pFill.color = if (DungeonAtlas.killed(b, killsOf(d))) Color.argb(230, 60, 60, 60) else Color.argb(245, 170, 24, 18)
            c.drawCircle(x, y, 21f, pFill)
            pLine.color = Color.rgb(255, 224, 120); c.drawCircle(x, y, 21f, pLine)
            val bp = UiKit.numberPaint(24f, Theme.text).apply { textAlign = Paint.Align.CENTER }
            c.drawText(if (d.orderKnown) "${litNow + 1}" else "!", x, y - (bp.ascent() + bp.descent()) / 2f, bp)
            pinHits += Triple(x, y, litNow)
        }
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
                // the selected boss: lit in gold
                if (j == litNow) { pFill.color = Color.argb(90, 255, 209, 80); c.drawRoundRect(b.left + 8f, y - 28f, b.right - 8f, y + 8f, 6f, 6f, pFill) }
                c.drawText((if (d.orderKnown) "${j + 1}. " else "") + bo.name, b.left + 52f, y, if (j == litNow) UiKit.bodyPaint(22f, Theme.gold) else if (k) dp else bp)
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

    /** a finger; true when it was the pane's (always: the room under it takes none) */
    fun touch(x: Float, y: Float): Boolean {
        if (backHit.contains(x, y)) { back(); return true }
        if (nav.view == DungeonAtlas.View.LIST) {
            listHits.firstOrNull { it.first.contains(x, y) }?.let { (_, i) -> nav.sel = i; listed().getOrNull(i)?.let { openEntry(it, openMode = on) } }
            return true
        }
        val e = shownEntry() ?: return true
        val nb = bossesOf(e).size
        btnHits.firstOrNull { it.first.contains(x, y) }?.let { (_, i) -> nav.btn = i; act(e, i); return true }
        itemHits.firstOrNull { it.first.contains(x, y) }?.let { (_, i) -> nav.item = if (nav.item == i) -1 else i; return true }
        rowHits.firstOrNull { it.first.contains(x, y) }?.let { (_, r) ->
            if (nav.row == r && nav.card != DungeonAtlas.Card.NONE) nav.closeCard() else { nav.pick(r, nb); picked(e) }
            return true
        }
        gtabHits.firstOrNull { it.first.contains(x, y) }?.let { (_, i) -> gfloor = i; shown()?.let { wingFromGame(it) }; return true }
        tabHits.firstOrNull { it.first.contains(x, y) }?.let { (_, f) -> floor = f; return true }
        if (storeyHit.contains(x, y)) { val n = storeys().size; if (n > 1) storey = (storey + 1) % n; return true }
        if (!cardHit.isEmpty && cardHit.contains(x, y)) {
            // the small card: a finger opens its row's card
            if (nav.card == DungeonAtlas.Card.NONE && nav.row < nb + questsOf(e).size) nav.pick(nav.row, nb)
            return true
        }
        if (mapHit.contains(x, y)) {
            // a boss's pin: its row picked; anywhere else on the map closes a card
            val near = pinHits.minByOrNull { (px, py, _) -> (px - x) * (px - x) + (py - y) * (py - y) }
                ?.takeIf { (px, py, _) -> (px - x) * (px - x) + (py - y) * (py - y) <= PIN_TOUCH * PIN_TOUCH }
            val row = near?.let { (_, _, at) -> bossesOf(e).indexOfFirst { it.at == at } } ?: -1
            if (row >= 0) nav.pick(row, nb) else nav.closeCard()
        }
        return true
    }

    /** a finger on the way back (the header / the crumb): the card closes, the page goes to the list, the list (Map room) to the map */
    private fun back() {
        when {
            nav.card != DungeonAtlas.Card.NONE -> nav.closeCard()
            nav.view == DungeonAtlas.View.PAGE -> { nav.view = DungeonAtlas.View.LIST; release(); auto = false; pageScroll = 0f }
            framed -> close()
        }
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
        // feat/dungeon-journal (the user, 2026-12-10): the one Dungeon Journal's words
        const val NO_MAP = "No map of this dungeon yet"
        const val NO_PIN = "No map spot"
        const val LOOT = "Loot"
        const val WAITING = "Waiting for the journal"
        const val BTN_TRACK = "track"
        const val BTN_MAP = "map"
        /** the slim column's width (the map takes the rest), its rows' heights */
        const val COLUMN_W = 340f
        const val COL_HEAD_H = 44f
        const val BOSS_ROW_H = 72f
        const val QUEST_ROW_H = 62f
        const val LIST_HEAD_H = 52f
        const val LIST_ROW_H = 92f
        const val CRUMB_H = 62f
        /** the small card under / over the map, the open card's width, a loot row, a card button */
        const val PEEK_H = 150f
        const val CARD_W = 460f
        const val LOOT_H = 54f
        const val BTN_H = 64f
        /** how near a finger finds a pin */
        const val PIN_TOUCH = 34f
        private const val ENTRANCE_GREEN = 0xEB2E7D46.toInt() // argb(235, 46, 125, 70): the entrance marker
        private const val PIN_RED = 0xEB961410.toInt()      // argb(235, 150, 20, 16): the pins' red (a plain int: the companion stays pure)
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
            READ_FAILED_WHY, "Open", "Back", "Close", "Select", FLOOR, ART_WHILE_CLOSED, ART_MAKING, ART_FAILED, ART_FLOOR_MISSING, ART_LOADING,
            NO_MAP, NO_PIN, LOOT, WAITING, DungeonJournal.HERE, DungeonJournal.FOR_LEVEL, DungeonJournal.ALL)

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
