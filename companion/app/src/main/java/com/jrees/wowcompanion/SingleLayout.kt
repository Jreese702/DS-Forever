package com.jrees.wowcompanion

import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import com.jrees.wowcompanion.SinglePlayLayout.Plan
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * SINGLE SCREEN MODE'S LAYOUT, BY HAND (the user, 2026-11-30: "I am really unhappy with the homescreen for single screen so I need you to
 * make me edit tools so that I can size everything (including fonts) to get it arranged in a way that makes sense for the default layout.
 * In those edit tools give me a home layout and combat layout to configure by hand"). TWO LAYOUTS - [Tab.HOME] (out of combat) and
 * [Tab.COMBAT] (in a fight) - and in each, per piece ([Part]): its box (null = the rule's own place: SinglePlayLayout / the hint plate's /
 * the breath bar's / the DS menu's stage), its text size ([Item.text], x the piece's own base size) and whether it shows at all
 * ([Item.hidden]); the add-on's Wings get a spread, a lift and a scale ([Wings], sent to the add-on: [wingsCells]).
 *
 * ONE LAYOUT PER INSTALL (the device's, not the character's: this is where single mode's own pieces stand on this screen, the same for every
 * character). Every piece reads it ([doc]: the editor's [draft] while it is open, else [live]): SingleDocks lays the docks through [apply]
 * (the glide between the two layouts is the docks' own), fork/TopWindow the hint plate through [hintBox], CompanionHost the breath bar
 * through [breathBox], SingleMenu its stage through [stageOr]; the chat, the party list, the quest card, the hint, the breath bar's label
 * and the DS menu's row labels their text through [text].
 *
 * THE SHIPPED DEFAULT: [baked] - the APK's assets/companion/single_layout_default.json when it is there ([parse] of what "Export as
 * default" writes: dropping that file in is the whole bake), else the rule alone. Reset (per layout) goes back to it.
 *
 * Every box is in 1080-line px of a 1920 x 1080 screen ([BASE_W] x [BASE_H]); [toScreen] scales it to the real one. Pure (no android.*):
 * SingleLayoutTest.
 */
object SingleLayout {
    const val BASE_W = 1920
    const val BASE_H = 1080
    /** the file "Export as default" writes, and the asset a baked default is read from (assets/companion/) */
    const val EXPORT_NAME = "ds_forever_single_layout.json"
    const val ASSET = "companion/single_layout_default.json"
    const val VERSION = 1

    /** the snap grid (SingleType's): edges [SingleType.EDGE] from the screen's, every edge on an [SingleType.GAP] step */
    const val SNAP = SingleType.GAP
    const val EDGE = SingleType.EDGE
    /** the least a piece may be (px) and the text multiplier's range */
    const val MIN_W = 48
    const val MIN_H = 24
    const val TEXT_MIN = 0.5f
    const val TEXT_MAX = 2.0f

    /** the two layouts: out of combat ("Home layout") and in a fight ("Combat layout") */
    enum class Tab(val label: String) { HOME("Home layout"), COMBAT("Combat layout") }

    /**
     * every piece the editor can reach: [label] its name on the editor, [base] its text's base size (px at the 1080-line scale; null = no
     * text of its own), [dock] its dock window (null = not a dock: the hint plate, the breath bar, the DS menu's stage, the Wings)
     */
    enum class Part(val label: String, val base: Float?, val dock: Piece?) {
        MAP("Map", null, Piece.MAP),
        QUEST("Quest card", SingleType.BODY, Piece.QUEST),
        CHAT("Chat", SingleType.BODY, Piece.CHAT),
        PARTY("Party list", SingleType.BODY, Piece.PARTY),
        ROW("Home row", null, Piece.ROW),
        CAST("Tap-to-cast bar", null, Piece.CAST),
        /** the vision (SingleVision): the right cast cluster, slots 5-8 ([CAST] is the left one) */
        CAST_R("Cast cluster (right)", null, Piece.CAST_R),
        BTN_L("Cast button", null, Piece.BTN_L),
        BTN_R("Swirl button", null, Piece.BTN_R),
        HINT("Hint plate", SingleType.BODY, null),
        BREATH("Breath bar", BREATH_TEXT, null),
        MENU("DS menu", SingleType.TITLE, null),
        WINGS("Wings", null, null);

        val hasText: Boolean get() = base != null
        /** the Wings are placed by spread / lift / scale (the add-on's), never by a box of ours */
        val boxed: Boolean get() = this != WINGS
        val key: String get() = name.lowercase()

        companion object {
            fun of(key: String): Part? = values().firstOrNull { it.key == key }
            fun of(p: Piece): Part? = values().firstOrNull { it.dock == p }
        }
    }

    /** the breath bar's label at the 1080-line scale (BreathBarView.mirrorWords: 0.66 x the bar's 26 px) */
    const val BREATH_TEXT = 17f

    /** one piece in one layout: [box] null = the rule's place; [text] x its base size; [hidden] = not shown in this layout */
    data class Item(val box: Box? = null, val text: Float = 1f, val hidden: Boolean = false) {
        val plain: Boolean get() = box == null && text == 1f && !hidden
    }

    /**
     * the add-on's Wings in one layout (ActionBar nbar37, PadMap m210): [spread] each half px further out (negative: closer), [lift] px up,
     * [scale] x their own size - each on the add-on's own place for that layout (the fight spot / the rest), in [WING_STEPS] steps
     */
    data class Wings(val spread: Int = 0, val lift: Int = 0, val scale: Float = 1f) {
        val plain: Boolean get() = spread == 0 && lift == 0 && scale == 1f
        /** the three wire values (0 .. 39, 20 = the add-on's own) */
        fun wire(): IntArray = intArrayOf(code(spread, SPREAD_STEP), code(lift, LIFT_STEP), (WING_MID + ((scale - 1f) / SCALE_STEP).roundToInt()).coerceIn(0, WING_MAX))
        fun clamp(): Wings = fromWire(wire())
        companion object {
            fun fromWire(n: IntArray): Wings = Wings((n[0] - WING_MID) * SPREAD_STEP, (n[1] - WING_MID) * LIFT_STEP, 1f + (n[2] - WING_MID) * SCALE_STEP)
            private fun code(v: Int, step: Int) = (WING_MID + Math.round(v / step.toFloat())).coerceIn(0, WING_MAX)
        }
    }
    const val SPREAD_STEP = 16
    const val LIFT_STEP = 8
    const val SCALE_STEP = 0.025f
    const val WING_MID = 20
    const val WING_MAX = 39

    data class Layout(val items: Map<Part, Item> = emptyMap(), val wings: Wings = Wings()) {
        fun item(p: Part): Item = items[p] ?: Item()
        fun with(p: Part, i: Item): Layout = copy(items = if (i.plain) items - p else items + (p to i))
    }

    data class Doc(val home: Layout = Layout(), val combat: Layout = Layout()) {
        fun of(t: Tab): Layout = if (t == Tab.HOME) home else combat
        fun with(t: Tab, l: Layout): Doc = if (t == Tab.HOME) copy(home = l) else copy(combat = l)
    }

    // ---------------------------------------------------------------- what is live

    /** the saved layout (the device's), and the shipped default ([baked]) */
    @Volatile var live: Doc = Doc()
    @Volatile var baked: Doc = Doc()
    /** the editor's draft while it is open (every piece shows it at once), null = closed */
    @Volatile var draft: Doc? = null
    /** the layout the editor shows (the docks laid as in a fight on [Tab.COMBAT], no fight needed), null = the game's own word */
    @Volatile var preview: Tab? = null
    /** the layout the pieces stand in now (the docks' arrangement: CompanionHost.playStep) */
    @Volatile var now: Tab = Tab.HOME

    /** listeners told when [live] / [draft] changes (the host re-lays the docks and redraws the text) */
    private val watchers = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    fun watch(f: () -> Unit) { watchers += f }
    fun unwatch(f: () -> Unit) { watchers -= f }
    fun changed() { for (w in watchers) runCatching { w() } }

    fun doc(): Doc = draft ?: live
    fun tab(): Tab = preview ?: now
    fun item(p: Part, t: Tab = tab()): Item = doc().of(t).item(p)
    /** the multiplier on [p]'s text in [t] (1 = its base) */
    fun text(p: Part, t: Tab = tab()): Float = item(p, t).text.coerceIn(TEXT_MIN, TEXT_MAX)
    /** [p]'s text size in px at the 1080-line scale in [t] */
    fun textPx(p: Part, t: Tab = tab()): Float = (p.base ?: 0f) * text(p, t)
    fun hidden(p: Part, t: Tab = tab()): Boolean = item(p, t).hidden
    fun wings(t: Tab, d: Doc = doc()): Wings = d.of(t).wings

    /** the tab for the docks' arrangement */
    fun tabOf(arr: SinglePlayLayout.Arr): Tab = if (arr == SinglePlayLayout.Arr.IN) Tab.COMBAT else Tab.HOME
    fun arrOf(t: Tab): SinglePlayLayout.Arr = if (t == Tab.COMBAT) SinglePlayLayout.Arr.IN else SinglePlayLayout.Arr.OUT

    /** tests */
    fun reset() { live = Doc(); baked = Doc(); draft = null; preview = null; now = Tab.HOME; watchers.clear() }

    // ---------------------------------------------------------------- the screen

    /** [b] (1920 x 1080 px) on a [w] x [h] screen */
    fun toScreen(b: Box, w: Int, h: Int): Box {
        if (w == BASE_W && h == BASE_H) return b
        val kx = w / BASE_W.toFloat(); val ky = h / BASE_H.toFloat()
        return Box(Math.round(b.l * kx), Math.round(b.t * ky), Math.round(b.r * kx), Math.round(b.b * ky))
    }
    /** a screen box back to the 1920 x 1080 one */
    fun toBase(b: Box, w: Int, h: Int): Box {
        if (w == BASE_W && h == BASE_H) return b
        val kx = BASE_W / w.toFloat(); val ky = BASE_H / h.toFloat()
        return Box(Math.round(b.l * kx), Math.round(b.t * ky), Math.round(b.r * kx), Math.round(b.b * ky))
    }

    // ---------------------------------------------------------------- the docks

    /**
     * the docks' arrangement [p] with the layout of its own [Plan.arr] laid over it (a [w] x [h] screen): every piece with a box of its own
     * there; a hidden one gone. A piece the rule leaves out now (no Party mode, no focused quest, the tap-to-cast bar shut, the row in a
     * fight) stays out: the layout places it, the rule still decides that it shows
     */
    fun apply(p: Plan, w: Int, h: Int, d: Doc = doc(), tab: Tab = preview ?: tabOf(p.arr)): Plan {
        val l = d.of(tab)
        if (l.items.isEmpty()) return p
        fun b(piece: Piece, rule: Box?): Box? {
            val part = Part.of(piece) ?: return rule
            val it = l.item(part)
            if (it.hidden) return null
            if (rule == null) return null
            return it.box?.let { toScreen(it, w, h) } ?: rule
        }
        // (a hidden map / chat keeps its box here: SingleDocks keeps it off through [hiddenDocks])
        return p.copy(map = b(Piece.MAP, p.map) ?: p.map, party = b(Piece.PARTY, p.party), chat = b(Piece.CHAT, p.chat) ?: p.chat,
            quest = b(Piece.QUEST, p.quest), row = b(Piece.ROW, p.row), cast = b(Piece.CAST, p.cast), btnL = b(Piece.BTN_L, p.btnL),
            btnR = b(Piece.BTN_R, p.btnR), castR = b(Piece.CAST_R, p.castR))
    }

    /** the pieces a layout hides altogether (the map and the chat have no null box in a Plan: SingleDocks keeps these off) */
    fun hiddenDocks(t: Tab, d: Doc = doc()): Set<Piece> =
        Part.values().filter { it.dock != null && d.of(t).item(it).hidden }.mapNotNull { it.dock }.toSet()

    /** the room row's drawn scale in [b] (the Strip laid at its own height, SinglePlayLayout.ROW_SRC_H) */
    fun rowScale(b: Box): Float = when {
        b.h <= 0 || b.h == Math.round(SinglePlayLayout.ROW_SRC_H * SinglePlayLayout.ROW_K) -> SinglePlayLayout.ROW_K
        else -> b.h / SinglePlayLayout.ROW_SRC_H.toFloat()
    }

    // ---------------------------------------------------------------- the other pieces' own places (the rule's: the editor shows them)

    /** the hint plate's place by the rule (fork/TopWindow: 640 wide, at y 216, [hh] high for its words), 1920 x 1080 px */
    fun hintRule(hh: Int = UiKit.SINGLE_HINT_H.toInt()): Box {
        val w = UiKit.SINGLE_HINT_W.toInt()
        val l = (BASE_W - w) / 2
        return Box(l, HINT_Y, l + w, HINT_Y + hh)
    }
    const val HINT_Y = 216

    /** the hint plate on a [w] x [h] screen for words [hh] px high at the plate's scale: the layout's box (its height at least the
     *  words'), else the rule's; null = hidden in this layout */
    fun hintBox(w: Int, h: Int, hh: Int, t: Tab = tab(), d: Doc = doc()): Box? {
        val it = d.of(t).item(Part.HINT)
        if (it.hidden) return null
        val k = h / BASE_H.toFloat()
        val own = it.box ?: return toScreen(hintRule(Math.round(hh / k)), w, h)
        val b = toScreen(own, w, h)
        return b.copy(b = b.t + maxOf(b.h, hh))
    }

    /** the breath bar's rule (BreathBarView.singleBox with no cast bar): 300 wide, centred, at y 760, one bar 26 px */
    fun breathRule(): Box {
        val w = BreathBarView.SINGLE_W.toInt(); val l = (BASE_W - w) / 2; val t = BreathBarView.SINGLE_Y.toInt()
        return Box(l, t, l + w, t + BreathBarView.BAR_H.toInt())
    }

    /** the breath bar's window for [n] bars on a [w] x [h] screen: the layout's box (its height = one bar's; the bars stack under it)
     *  else [rule] (BreathBarView.singleBox's); null = hidden. The second value: the bars' unit (px a frame px) */
    fun breathBox(rule: Box, n: Int, w: Int, h: Int, t: Tab = tab(), d: Doc = doc()): Pair<Box, Float>? {
        val it = d.of(t).item(Part.BREATH)
        if (it.hidden) return null
        val u = h / BASE_H.toFloat()
        val own = it.box ?: return rule to u
        val b = toScreen(own, w, h)
        val unit = b.h / BreathBarView.BAR_H
        val hh = (n * BreathBarView.BAR_H + (n - 1).coerceAtLeast(0) * BreathBarView.SEP) * unit
        return Box(b.l, b.t, b.r, b.t + Math.round(hh)) to unit
    }

    /** the DS menu's stage (SingleMenu.STAGE's px), the layout's in [t] or [rule] */
    fun stageOr(rule: SingleMenu.Box, t: Tab = tab(), d: Doc = doc()): SingleMenu.Box {
        val b = d.of(t).item(Part.MENU).box ?: return rule
        return SingleMenu.Box(b.l.toFloat(), b.t.toFloat(), b.r.toFloat(), b.b.toFloat())
    }

    // ---------------------------------------------------------------- the Wings (Book b91's fourth-page codes, PadMap m210)

    /** the Wings' halves at the add-on's own place for [t] at the default HUD (APPROXIMATE, the editor's stand-ins only: the add-on
     *  solves their real spot round the live HUD): at rest out of fights (inside K3), the fight spot in one; [w] laid over them as the
     *  add-on lays it (each half [Wings.spread] out, [Wings.lift] up, x [Wings.scale] about its own middle) */
    fun wingsPreview(t: Tab, w: Wings): Pair<Box, Box> {
        val (cx, cy, hw, hh) = if (t == Tab.HOME) listOf(510, 871, 210, 85) else listOf(450, 913, 262, 106)
        val sw = Math.round(hw * w.scale); val sh = Math.round(hh * w.scale)
        val lx = cx - w.spread; val rx = BASE_W - cx + w.spread; val y = cy - w.lift
        return Box(lx - sw, y - sh, lx + sw, y + sh) to Box(rx - sw, y - sh, rx + sw, y + sh)
    }

    /** the Wings' six wire values the add-on should hold: Home's spread / lift / scale, then Combat's ([PadMapModel.P4_WINGS_0] + i picks
     *  value i) */
    fun wingsWire(d: Doc = live): IntArray = d.home.wings.wire() + d.combat.wings.wire()

    /** the one field to send now ([want] vs the add-on's [have]; null = an add-on without it): its index, or null = nothing to send */
    fun wingsNext(want: IntArray, have: List<Int>?): Int? {
        if (have == null || have.size != want.size) return null
        return want.indices.firstOrNull { want[it] != have[it] }
    }

    /** the taps that set wire field [field] (0 .. 5) to [value] (0 .. 39): the fourth page's pick, then the value's column */
    fun wingsCells(field: Int, value: Int): List<Pair<String, Int>> =
        PadMapModel.page4(PadMapModel.P4_WINGS_0 + field.coerceIn(0, 5)) + (PadMapModel.ROW_PADTAB to value.coerceIn(0, WING_MAX))

    // ---------------------------------------------------------------- the snap grid

    /** one edge on the grid: an [SNAP] step, [EDGE] in from the screen's edges ([lo] / [hi]) when it comes that near */
    fun snapEdge(v: Int, lo: Int, hi: Int): Int {
        if (v <= lo + EDGE + SNAP / 2 && v >= lo - SNAP) return lo + EDGE
        if (v >= hi - EDGE - SNAP / 2 && v <= hi + SNAP) return hi - EDGE
        return Math.round(v / SNAP.toFloat()) * SNAP
    }

    /** [b] on the grid (1920 x 1080): its four edges, its size kept at least the minimum */
    fun snap(b: Box): Box {
        val l = snapEdge(b.l, 0, BASE_W); val t = snapEdge(b.t, 0, BASE_H)
        var r = snapEdge(b.r, 0, BASE_W); var bt = snapEdge(b.b, 0, BASE_H)
        if (r - l < MIN_W) r = l + MIN_W
        if (bt - t < MIN_H) bt = t + MIN_H
        return Box(l, t, r, bt)
    }

    /** [b] moved by its top-left only (a move keeps the size): the left / top edges on the grid, else the right / bottom when nearer an edge */
    fun snapMove(b: Box): Box {
        val l = snapEdge(b.l, 0, BASE_W); val t = snapEdge(b.t, 0, BASE_H)
        var dx = l - b.l; var dy = t - b.t
        val r = snapEdge(b.r, 0, BASE_W); val bt = snapEdge(b.b, 0, BASE_H)
        if (r == BASE_W - EDGE) dx = r - b.r
        if (bt == BASE_H - EDGE) dy = bt - b.b
        return b.shift(dx, dy)
    }

    /** [b] kept on the screen (1920 x 1080) and at least the minimum size */
    fun clamp(b: Box): Box {
        val w = b.w.coerceIn(MIN_W, BASE_W); val h = b.h.coerceIn(MIN_H, BASE_H)
        val l = b.l.coerceIn(0, BASE_W - w); val t = b.t.coerceIn(0, BASE_H - h)
        return Box(l, t, l + w, t + h)
    }

    // ---------------------------------------------------------------- the vision's one migration (SingleVision; no prompt)

    /** the saved layout's version that has the vision's pieces (the clusters, the swirl hub; text on the three steps) */
    const val VISION_V = 2
    /** ... and round 2's (one cast cluster bottom right, the chat bottom left) */
    const val ROUND2_V = 3

    /**
     * ROUND 2's ONE MIGRATION, NO PROMPT (the user on 1552: "move the touch cast to the bottom right ... move the chat to the bottom left
     * and make it slightly wider and smaller text"; "no prompt needed"): in each tab the cast cluster ([Part.CAST]: one, bottom right,
     * its page tab in it; [Part.CAST_R] gone) and the chat (its box and its text) take the default's ([baked]); a kept dock that would
     * crowd the cluster or the swirl takes the default's place (its text kept). Everything else stays the player's.
     */
    fun migrateRound2(d: Doc, shipped: Doc): Doc {
        fun tab(l: Layout, s: Layout): Layout {
            var out = l
            for (p in listOf(Part.CAST, Part.CAST_R, Part.CHAT)) out = out.with(p, s.item(p))
            val corners = listOf(Part.CAST, Part.BTN_R, Part.CHAT).mapNotNull { out.item(it).takeIf { i -> !i.hidden }?.box }
            for (p in listOf(Part.MAP, Part.QUEST, Part.PARTY)) {
                val b = out.item(p).box ?: continue
                if (corners.any { b.hits(it, SingleType.GAP - 1) }) out = out.with(p, out.item(p).copy(box = s.item(p).box))
            }
            // the Wings in a fight pulled in at least the default's (16 px off the cluster)
            return out.copy(wings = out.wings.copy(spread = minOf(out.wings.spread, s.wings.spread)))
        }
        return Doc(tab(d.home, shipped.home), tab(d.combat, shipped.combat))
    }

    /**
     * A SAVED LAYOUT MOVED ONTO THE VISION, ONCE, NO PROMPT (the user, 2026-12-01: "no prompt needed we just need to find a good default"):
     * in each tab the pieces the vision reshapes take the default's ([baked]) - the left cluster ([Part.CAST]: the old bar's box is no
     * 2 x 2 shape), the right cluster, the swirl hub ([Part.BTN_R]), the cast button and the home row (gone) - and every text multiplier
     * lands on its nearest step (SingleVision.step: halfway goes up). Everything else stays the player's: the map, the quest card, the
     * chat, the party list, the hint plate, the DS menu's stage, the Wings.
     */
    fun migrate(d: Doc, shipped: Doc): Doc {
        fun tab(l: Layout, s: Layout): Layout {
            var out = l
            for (p in listOf(Part.CAST, Part.CAST_R, Part.BTN_L, Part.BTN_R, Part.ROW)) out = out.with(p, s.item(p))
            // a kept dock that would crowd the new corners (the clusters, the swirl: 8 px apart) takes the default's place (its text kept)
            val corners = listOf(Part.CAST, Part.CAST_R, Part.BTN_R).mapNotNull { out.item(it).takeIf { i -> !i.hidden }?.box }
            for (p in listOf(Part.MAP, Part.QUEST, Part.CHAT, Part.PARTY)) {
                val b = out.item(p).box ?: continue
                if (corners.any { b.hits(it, SingleType.GAP - 1) }) out = out.with(p, out.item(p).copy(box = s.item(p).box))
            }
            for (p in Part.values()) if (p.hasText && p != Part.BREATH) {
                val it = out.item(p)
                val px = Math.round(p.base!! * it.text).toFloat()          // the px it shows (a saved 0.923 x 26 is 24: halfway, up)
                out = out.with(p, it.copy(text = SingleVision.step(px).px / p.base))
            }
            return out
        }
        return Doc(tab(d.home, shipped.home), tab(d.combat, shipped.combat))
    }

    // ---------------------------------------------------------------- reset, the file

    /** [d] with layout [t] back to the shipped default */
    fun reset(d: Doc, t: Tab, shipped: Doc = baked): Doc = d.with(t, shipped.of(t))

    private fun box(b: Box) = JSONArray().put(b.l).put(b.t).put(b.w).put(b.h)

    private fun layoutJson(l: Layout, full: Map<Part, Box>?): JSONObject {
        val o = JSONObject()
        for (p in Part.values()) {
            if (p == Part.WINGS) continue
            val it = l.item(p)
            val b = it.box ?: full?.get(p)
            if (it.plain && b == null) continue
            val j = JSONObject()
            if (b != null) j.put("box", box(b))
            if (it.box == null && b != null) j.put("rule", true)
            if (p.hasText) j.put("text", Math.round(it.text * 1000) / 1000.0).put("px", Math.round(it.text * p.base!!))
            if (it.hidden) j.put("hidden", true)
            o.put(p.key, j)
        }
        val w = l.wings
        o.put("wings", JSONObject().put("spread", w.spread).put("lift", w.lift).put("scale", Math.round(w.scale * 1000) / 1000.0))
        return o
    }

    /**
     * the file: { v, home: { <piece>: { box: [x, y, w, h], text, px, hidden }, wings: {...} }, combat: {...} } - 1920 x 1080 px. [full]
     * (the export) adds each rule-placed piece's box as it stands now with "rule": true - read back as the rule's (never pinned), so a
     * baked default keeps those pieces following the HUD; a box the player set is pinned
     */
    fun toJson(d: Doc, full: Map<Tab, Map<Part, Box>>? = null): JSONObject = JSONObject().put("v", VERSION).put("screen", JSONArray().put(BASE_W).put(BASE_H))
        .put("home", layoutJson(d.home, full?.get(Tab.HOME))).put("combat", layoutJson(d.combat, full?.get(Tab.COMBAT)))

    private fun layoutOf(o: JSONObject?): Layout {
        if (o == null) return Layout()
        val items = HashMap<Part, Item>()
        for (p in Part.values()) {
            if (p == Part.WINGS) continue
            val j = o.optJSONObject(p.key) ?: continue
            val a = j.optJSONArray("box")
            val b = if (a != null && a.length() == 4 && !j.optBoolean("rule", false)) {
                val x = a.optInt(0); val y = a.optInt(1); val w = a.optInt(2); val h = a.optInt(3)
                if (w > 0 && h > 0) clamp(Box(x, y, x + w, y + h)) else null
            } else null
            val t = if (j.has("text")) j.optDouble("text", 1.0).toFloat().coerceIn(TEXT_MIN, TEXT_MAX) else 1f
            val it = Item(b, t, j.optBoolean("hidden", false))
            if (!it.plain) items[p] = it
        }
        val w = o.optJSONObject("wings")
        val wings = if (w == null) Wings() else Wings(w.optInt("spread", 0), w.optInt("lift", 0), w.optDouble("scale", 1.0).toFloat()).clamp()
        return Layout(items, wings)
    }

    /** a file of [toJson]'s (the saved layout, an export, the baked default); null = not one */
    fun parse(s: String?): Doc? {
        if (s.isNullOrBlank()) return null
        val o = runCatching { JSONObject(s) }.getOrNull() ?: return null
        if (!o.has("home") && !o.has("combat")) return null
        return Doc(layoutOf(o.optJSONObject("home")), layoutOf(o.optJSONObject("combat")))
    }
}
