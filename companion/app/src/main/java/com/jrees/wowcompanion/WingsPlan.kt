package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject

/**
 * THE ADD-ON'S PLAN FOR THE WINGS (feat/app-wings, the pick "App draws both"): the add-on stays the LAYOUT AUTHORITY - it knows where the
 * game's HUD is and solves the Wings' spots (ActionBar NB.fightSolve: the HUD-safe solver, move before shrink, Party mode's centring) -
 * and says the result in a small "wingsplan" document whenever it changes (ActionBar nbar45 NB.planSend: never per frame). The app draws
 * the pieces there ([WingsSeam], [TopWings]) with the band's own art at the band's own size in mm.
 *
 * The document (1080-line px from the top screen's top-left; a piece = its centre and its box):
 *   {"type":"wingsplan","v":"nbar45","W":1920,"H":1080,"sl":1,"k":1,"s":1.75,"hud":[x,y,w,h],
 *    "p":{"dp":[cx,cy,w,h],"fa":[...],"pl":[...],"pr":[...],"zl":[...],"zr":[...]}}
 * `sl` = the add-on would SLIDE its Wings in (a clear lane under both halves and not the Nintendo bar's glide): only then does the app
 * take them over (a fade / a glide stays the add-on's). `k` = the solver's shrink (0.8..1). No plan yet: [fallback] (the add-on's own
 * default shape: the halves on the floor either side of the middle at the match size).
 *
 * Pure (org.json only): WingsPlanTest.
 */
object WingsPlan {
    /** the pieces, each with its wire key; [left] = the D-pad's half; [trig] = a plate or a chip (0.75 on the top screen) */
    enum class Piece(val key: String, val left: Boolean, val trig: Boolean) {
        DPAD("dp", true, false), FACE("fa", false, false), PLATE_L("pl", true, true), PLATE_R("pr", false, true),
        CHIP_L("zl", true, true), CHIP_R("zr", false, true)
    }

    /** a box by its centre ([cx], [cy]) and size, in the plan's px */
    data class Box(val cx: Double, val cy: Double, val w: Double, val h: Double)

    data class Plan(val w: Double, val h: Double, val slide: Boolean, val k: Double, val s: Double, val hud: Box?,
                    val pieces: Map<Piece, Box>, val v: String = "", val fallback: Boolean = false) {
        /** [p]'s centre on a top screen [tw] x [th] px (the plan's W x H scaled), or null */
        fun centreOn(p: Piece, tw: Double, th: Double): DoubleArray? = pieces[p]?.let { b -> doubleArrayOf(b.cx * tw / w, b.cy * th / h) }
        /** the same pieces at the same spots (a re-sent plan changes nothing on the screen) */
        fun sameSpots(o: Plan?, eps: Double = 0.5): Boolean = o != null && o.w == w && o.h == h && o.slide == slide &&
            WingsSeam.near(o.k, k, 0.001) && Piece.values().all { p ->
                val a = pieces[p]; val b = o.pieces[p]
                (a == null && b == null) || (a != null && b != null && WingsSeam.near(a.cx, b.cx, eps) && WingsSeam.near(a.cy, b.cy, eps))
            }
    }

    const val TYPE = "wingsplan"

    private fun box(a: JSONArray?): Box? {
        if (a == null || a.length() < 4) return null
        val v = DoubleArray(4) { a.optDouble(it, Double.NaN) }
        if (v.any { it.isNaN() || it.isInfinite() } || v[2] <= 0.0 || v[3] <= 0.0) return null
        return Box(v[0], v[1], v[2], v[3])
    }

    /** the document, or null (another type, no size, no diamond); a piece that does not read is left out (the app keeps the rest) */
    fun parse(msg: JSONObject?): Plan? {
        if (msg == null || msg.optString("type") != TYPE) return null
        val w = msg.optDouble("W", Double.NaN); val h = msg.optDouble("H", Double.NaN)
        if (w.isNaN() || h.isNaN() || w < 100.0 || h < 100.0) return null
        val p = msg.optJSONObject("p") ?: return null
        val pieces = LinkedHashMap<Piece, Box>()
        for (pc in Piece.values()) box(p.optJSONArray(pc.key))?.let { pieces[pc] = it }
        if (Piece.DPAD !in pieces || Piece.FACE !in pieces) return null
        val k = msg.optDouble("k", 1.0).let { if (it.isNaN() || it <= 0.0) 1.0 else it.coerceIn(0.5, 1.0) }
        val s = msg.optDouble("s", MATCH_S).let { if (it.isNaN() || it <= 0.0) MATCH_S else it }
        return Plan(w, h, msg.optInt("sl", 1) == 1, k, s, box(msg.optJSONArray("hud")), pieces, msg.optString("v", ""))
    }

    // ---------------------------------------------------------------- the fallback: the add-on's own shape (ActionBar NB.outerGeo)

    /** ActionBar NB.TOP.MATCH_S: px a bar unit at 1080 lines (the band's size) */
    const val MATCH_S = 1.75
    private const val B = 46.0                       // NB.B, a square slot
    /** a slot's side in bar units (NB.B): the add-on's own Wings' button size at s px a unit (TopWings.diamondScale) */
    const val SLOT = B
    private const val OFF_X = 47.5; private const val OFF_Y = 25.0
    private const val PLATE_W = 62.0 * 0.75; private const val PLATE_H = 62.0 * 0.75 * 31.0 / 39.0
    private const val PLATE_GAP = 6.0; private const val OUTER_W = PLATE_W + 6.0
    private const val CHIP = 25.8 * 0.75; private const val CHIP_GAP = 4.86 * 0.75
    /** the floor under the halves (NB.TOP.FLOOR) and one half's reach under its diamond's centre (NB.halfBox: 72 units) */
    private const val FLOOR = 16.0
    private const val DOWN = 72.0
    /** the diamonds' centres' distance from the middle with no HUD known (px at 1080 lines: clear of a 2 x 360 px HUD block, the
     *  60 px HUD margin and a half's inner reach) */
    const val FALLBACK_DX = 520.0

    /** the add-on's outer column (x outward, y up from a diamond's centre, bar units): the plate's and the chip's centres */
    fun outer(): DoubleArray {
        val d2x = OFF_X + B / 2.0; val d2y = OFF_Y + B / 2.0
        val x = d2x + PLATE_GAP + OUTER_W / 2.0
        val plateY = d2y - PLATE_H / 2.0
        val chipY = plateY - PLATE_H / 2.0 - CHIP_GAP - CHIP / 2.0
        return doubleArrayOf(x, plateY, chipY)
    }

    /** the pieces around two diamond centres ([lx], [ly]) / ([rx], [ry]) at [s] px a unit */
    fun around(lx: Double, ly: Double, rx: Double, ry: Double, s: Double): Map<Piece, Box> {
        val g = outer()
        val dw = (2 * OFF_X + B) * s; val dh = (2 * OFF_Y + B) * s
        return linkedMapOf(
            Piece.DPAD to Box(lx, ly, dw, dh), Piece.FACE to Box(rx, ry, dw, dh),
            Piece.PLATE_L to Box(lx - g[0] * s, ly - g[1] * s, PLATE_W * s, PLATE_H * s),
            Piece.PLATE_R to Box(rx + g[0] * s, ry - g[1] * s, PLATE_W * s, PLATE_H * s),
            Piece.CHIP_L to Box(lx - g[0] * s, ly - g[2] * s, CHIP * s, CHIP * s),
            Piece.CHIP_R to Box(rx + g[0] * s, ry - g[2] * s, CHIP * s, CHIP * s))
    }

    /** no plan yet: the halves on the floor, [FALLBACK_DX] either side of the middle, at the match size, on a [w] x [h] screen */
    fun fallback(w: Double = 1920.0, h: Double = 1080.0): Plan {
        val px = h / 1080.0
        val s = MATCH_S * px
        val y = h - FLOOR * px - DOWN * s
        val dx = FALLBACK_DX * px
        return Plan(w, h, true, 1.0, s, null, around(w / 2.0 - dx, y, w / 2.0 + dx, y, s), "app", fallback = true)
    }
}

/**
 * WHO DRAWS THE TOP SCREEN'S WINGS (feat/app-wings): Settings' "Top bar drawn by" ([By]: App, the default, or Game add-on) and the
 * hand-off. The app WANTS its own Wings ([want]) with App chosen, In fights = Top screen live (TopCombatBar.live: the add-on's `ct`),
 * two screens (never single screen mode, never Swap screens) and its top layer able to show. It tells the add-on (Book b99's fourth-page
 * code 33 and the value, PadMap m224's `aw` said back; a lease the app renews), and DRAWS only once the add-on SAYS it stepped back
 * ([draws]: `aw` 1) and the plan says the add-on would slide (a fade or the Nintendo bar's glide stays the add-on's). An add-on without
 * `aw` (older) = the add-on's Wings as before. The layer failing (no window, the display gone) = the wish off at once (in fights too:
 * display only), so the add-on's Wings show again. Pure: WingsHandoffTest.
 */
object WingsHandoff {
    enum class By(val word: String) { APP("App"), ADDON("Game add-on") }
    val WORDS: List<String> = By.values().map { it.word }

    /** the gap between two sends of the same wish (the add-on answers a tap with a padmap within a second) */
    const val RESEND_MS = 2_500L
    /** sends of one wish at most */
    const val TRIES = 5
    /** the lease's renewal (PadMap m224 R.AW_TTL 900 s: well inside it) */
    const val RENEW_MS = 600_000L

    fun want(by: By, live: Boolean, single: Boolean, swap: Boolean, layerOk: Boolean): Boolean =
        by == By.APP && live && !single && !swap && layerOk

    /** the app draws the Wings now: wanted, the add-on said it stepped back, and its plan slides (no plan yet: the fallback slides) */
    fun draws(want: Boolean, aw: Boolean?, plan: WingsPlan.Plan?): Boolean = want && aw == true && (plan?.slide != false)

    sealed class Act {
        object Matched : Act()
        object Wait : Act()
        data class Send(val on: Boolean) : Act()
    }

    /** [want] the app's wish, [aw] the add-on's word (null = an add-on without it: nothing ever sent), [sinceSendMs] since this wish's
     *  last send (null = none), [tries] its sends so far, [sinceRenewMs] since the lease was last sent on (null = never) */
    fun decide(want: Boolean, aw: Boolean?, sinceSendMs: Long?, tries: Int, sinceRenewMs: Long?): Act {
        if (aw == null) return Act.Wait
        if (aw == want) {
            // on and held: renewed before the lease ends
            if (want && sinceRenewMs != null && sinceRenewMs >= RENEW_MS && (sinceSendMs == null || sinceSendMs >= RESEND_MS)) return Act.Send(true)
            return Act.Matched
        }
        if (tries >= TRIES) return Act.Wait
        if (sinceSendMs != null && sinceSendMs < RESEND_MS) return Act.Wait
        return Act.Send(want)
    }
}

/** the top layer's cost for the stutter lab (feat/app-wings): one 5 s sample's counters and its "wings top ..." part (pure: WingsLabTest,
 *  tools/stutter_report.py parses it) */
object WingsLab {
    /** [frames] the halves' draws, [drawNs] their time on the UI thread (the pieces' paint, CastView.drawWing), [maxNs] the slowest,
     *  [upMs] the layer's visible time (a surface over the game), [shows] how often it came up */
    data class Lab(val frames: Int, val drawNs: Long, val maxNs: Long, val upMs: Long, val shows: Int)
    /** "wings top 41 frames, draw 12.3 ms max 0.91 ms, up 1840 ms, shows 1" */
    fun part(l: Lab): String = "wings top ${l.frames} frames, draw ${"%.1f".format(java.util.Locale.ROOT, l.drawNs / 1e6)} ms max " +
        "${"%.2f".format(java.util.Locale.ROOT, l.maxNs / 1e6)} ms, up ${l.upMs} ms, shows ${l.shows}"
}
