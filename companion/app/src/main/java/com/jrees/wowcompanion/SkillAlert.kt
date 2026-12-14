package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos

/**
 * THE SKILL ALERT (feat/ctl-skill-gear; PadMap m230, ActionBar nbar48; the user, 2026-12-09: "in the combat version of those skill
 * settings, I want to add a skill alert, that has all of the variable settings (for how it looks, color or intensity) that basically
 * visually alerts the player when the skill is ready, and usable (or if its used for buffs then it should flash if they enter combat
 * and its missing since we cant see buffs in combat)").
 *
 * The add-on's `salert` document: every In-combat alert of this character by spell id ([looks]), the buffs its last OUT-of-combat read
 * did not have at the fight's start ([missing]; a fight's auras are secret - the buff's own cast in the fight clears it) and whether a
 * fight runs ([fight]). The bottom screen's buttons (Home's band by place and side: [forPlace]; tap to cast by spell) wear the look while
 * [fight] and the spell is usable and off its cooldown (the add-on's plain usable bit and NeverSecret cooldown flag), or - a buff's check - while it is missing. Main thread.
 */
object SkillAlert {
    /** [st] 1 glow / 2 pulse / 3 flash / 4 outline, [c] 1-6 the colour ([COLOURS]), [i] 1-3 the intensity, [sp] 1-3 the speed, [buff] a
     *  buff's check (else ready) */
    data class Look(val st: Int = 2, val c: Int = 1, val i: Int = 2, val sp: Int = 2, val buff: Boolean = false) {
        /** the op of the room's touch row for a step of [row] by [dir] (PadMap OV.alert.OPS): the next value round */
        fun opFor(row: String, dir: Int = 1): Int {
            fun rnd(x: Int, n: Int) = ((x - 1 + dir) % n + n) % n + 1
            return when (row) {
                ROW_STYLE -> 1 + rnd(st, 4)
                ROW_COLOUR -> 5 + rnd(c, 6)
                ROW_INTENSITY -> 11 + rnd(i, 3)
                ROW_SPEED -> 14 + rnd(sp, 3)
                ROW_TRIGGER -> if (buff) 18 else 19
                else -> 1
            }
        }
        /** this look after op [op] (the add-on's OV.alert.apply); null = off */
        fun apply(op: Int): Look? = when (op) {
            0 -> null
            in 2..5 -> copy(st = op - 1)
            in 6..11 -> copy(c = op - 5)
            in 12..14 -> copy(i = op - 11)
            in 15..17 -> copy(sp = op - 14)
            18 -> copy(buff = false)
            19 -> copy(buff = true)
            else -> this
        }
    }

    const val ROW_ON = "aon"; const val ROW_STYLE = "ast"; const val ROW_COLOUR = "acol"; const val ROW_INTENSITY = "aint"
    const val ROW_SPEED = "aspd"; const val ROW_TRIGGER = "atrig"
    /** the alert's rows on a skill's page, in the controller's order (PadTabCtl PT_ALERT) */
    val ROWS = listOf(ROW_ON, ROW_STYLE, ROW_COLOUR, ROW_INTENSITY, ROW_SPEED, ROW_TRIGGER)
    /** ActionBar's NB.AL_COL, the same order: gold, red, green, blue, purple, white */
    /** literal ARGB (never Color.rgb at class init: PadMapModel.parse loads this class in the plain JVM tests, where Color is a stub) */
    val COLOURS = intArrayOf(0xFFFFD140.toInt(), 0xFFFF4033.toInt(), 0xFF4DE659.toInt(), 0xFF4DA6FF.toInt(),
        0xFFBF66FF.toInt(), 0xFFFFFFFF.toInt())
    val COLOUR_WORDS = listOf("Gold", "Red", "Green", "Blue", "Purple", "White")
    val STYLE_WORDS = listOf("Glow", "Pulse", "Flash", "Outline")
    val INTENSITY_WORDS = listOf("Low", "Medium", "High")
    val SPEED_WORDS = listOf("Slow", "Normal", "Fast")
    private val ALPHA = floatArrayOf(0.45f, 0.7f, 1f)
    private val PERIOD_MS = longArrayOf(1400L, 900L, 500L)

    @Volatile var looks: Map<Int, Look> = emptyMap()
        private set
    @Volatile var missing: Set<Int> = emptySet()
        private set
    @Volatile var fight = false
        private set
    /** m231 EACH BUTTON ITS OWN (the user's pick, 2026-12-09): a controller place's looks on the page now - its press's ([m], spell
     *  [id]) and its hold's ([a], spell [ida]); p76: its In melee spell's ([xm], spell [idx]: worn while the face shows that spell, the
     *  swap on) */
    data class Place(val set: Int, val pos: Int, val id: Int, val ida: Int, val m: Look?, val a: Look?, val idx: Int = 0, val xm: Look? = null)
    @Volatile var places: Map<Int, Place> = emptyMap()
        private set

    fun parseLook(o: JSONObject?): Look? {
        if (o == null) return null
        return Look(o.optInt("st", 2).coerceIn(1, 4), o.optInt("c", 1).coerceIn(1, 6), o.optInt("i", 2).coerceIn(1, 3),
            o.optInt("sp", 2).coerceIn(1, 3), o.optInt("b", 0) == 1)
    }

    /** a `salert` document; true when anything changed */
    fun onDoc(msg: JSONObject): Boolean {
        if (msg.optString("type") != "salert") return false
        val next = HashMap<Int, Look>()
        msg.optJSONArray("a")?.let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { o ->
            val id = o.optInt("id", 0); val lk = parseLook(o)
            if (id > 0 && lk != null) next[id] = lk } }
        val ms = HashSet<Int>()
        msg.optJSONArray("ms")?.let { a -> for (k in 0 until a.length()) a.optInt(k, 0).takeIf { it > 0 }?.let { ms += it } }
        val f = msg.optBoolean("f", false)
        val pl = HashMap<Int, Place>()
        msg.optJSONArray("pl")?.let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { o ->
            val set = o.optInt("s", 0); val pos = o.optInt("p", 0)
            if (set in 1..4 && pos in 1..8) pl[set * 10 + pos] = Place(set, pos, o.optInt("id", 0), o.optInt("ida", 0),
                parseLook(o.optJSONObject("m")), parseLook(o.optJSONObject("a")), o.optInt("idx", 0), parseLook(o.optJSONObject("xm"))) } }
        if (next == looks && ms == missing && f == fight && pl == places) return false
        looks = next; missing = ms; fight = f; places = pl
        return true
    }

    /** m231 + THE SIDE (the user on test 1636, 2026-12-09: "I set one up on my alternate for my y button but I also happen to have that
     *  skill on my dpad down. The dpad down lit up but the small circle for my Y button did not"): the look a controller place's button
     *  ([set] 1-4, [pos] 1-8) wears now on ONE spot - its big face ([alt] false: the press's look, while the face shows the press's spell
     *  [id] and it is ready, or its buff check is missing) or its small hold circle ([alt] true: the hold's look, [id] the hold's spell,
     *  while ready or its buff check missing). Keyed by (button, side): never the other side's look, never another place's with the
     *  same spell, never the by-spell list. Null = none */
    fun forPlace(set: Int, pos: Int, alt: Boolean, id: Int, usable: Boolean, cooling: Boolean): Look? {
        if (!fight) return null
        val p = places[set * 10 + pos] ?: return null
        // p76 THE IN MELEE ROW'S GEAR (the user, 2026-12-13: "we still need a settings button on the melee one"): the big face showing
        // the place's In melee spell (the swap on: CastView's swapped face) wears that spell's own look
        if (!alt && p.xm != null && p.idx > 0 && id == p.idx) {
            val x = p.xm
            return if (x.buff) x.takeIf { p.idx in missing } else x.takeIf { usable && !cooling }
        }
        val lk = (if (alt) p.a else p.m) ?: return null
        val sid = if (alt) p.ida else p.id
        if (sid <= 0) return null
        if (lk.buff) return lk.takeIf { sid in missing }
        return lk.takeIf { sid == id && usable && !cooling }
    }

    /** the look spell [id] wears now (null = none): a fight, and ready ([usable] and not [cooling]: the GCD does not count) or a buff's
     *  check that is missing */
    fun now(id: Int, usable: Boolean, cooling: Boolean): Look? {
        if (!fight || id <= 0) return null
        val lk = looks[id] ?: return null
        return if (lk.buff) lk.takeIf { id in missing } else lk.takeIf { usable && !cooling }
    }

    /** the look's strength at [nowMs] (0..1, x the intensity): glow steady, pulse a wave, flash on / off; a missing buff always flashes
     *  (an outline stays an outline) */
    fun strength(lk: Look, nowMs: Long): Float {
        val per = PERIOD_MS[(lk.sp - 1).coerceIn(0, 2)]
        val ph = (nowMs % per).toFloat() / per
        val flash = if (ph < 0.5f) 1f else 0.08f
        val k = when {
            lk.buff && lk.st != 4 -> flash
            lk.st == 2 -> 0.35f + 0.65f * (0.5f + 0.5f * cos(ph * 2.0 * PI).toFloat())
            lk.st == 3 -> flash
            else -> 1f
        }
        return k * ALPHA[(lk.i - 1).coerceIn(0, 2)]
    }

    private val pGlow by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }                 // lazy: no Paint at class init (the plain JVM tests)
    private val pLine by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }

    /** the look drawn round a button of half-size [half] at ([cx], [cy]) ([circle] the face's round button): a soft halo of the colour
     *  (glow / pulse / flash) or a ring of it (outline). [small]: the small hold circle of radius [half] - a wider halo and a thicker ring
     *  for its size, so a few pixels' circle still shows it plainly. Redraw again in 33 ms while shown */
    fun draw(c: Canvas, cx: Float, cy: Float, half: Float, circle: Boolean, lk: Look, nowMs: Long, small: Boolean = false) {
        val col = COLOURS[(lk.c - 1).coerceIn(0, 5)]
        // the small hold circle's look toned down (the user on test 1637, 2026-12-10: "on the small alt pictures it looks like WAAAAY
        // too big and too much. It needs to be toned way down"): [SMALL_ALPHA] of the big face's strength, a thin halo, a thin ring
        val a = (strength(lk, nowMs) * (if (small) SMALL_ALPHA else 1f) * 255f).toInt().coerceIn(0, 255)
        if (lk.st == 4) {
            pLine.color = col; pLine.alpha = a; pLine.strokeWidth = half * (if (small) 0.16f else 0.16f)
            val r = half + half * (if (small) 0.10f else 0.12f)
            if (circle) c.drawCircle(cx, cy, r, pLine)
            else c.drawRoundRect(RectF(cx - r, cy - r, cx + r, cy + r), half * 0.3f, half * 0.3f, pLine)
            return
        }
        val r = half * (if (small) SMALL_GLOW else 1.55f)
        val solid = Color.argb(a, Color.red(col), Color.green(col), Color.blue(col))
        val clear = Color.argb(0, Color.red(col), Color.green(col), Color.blue(col))
        // a band of the colour round the button's edge (clear over the icon's middle: the spell stays readable); the small circle's band
        // starts at its own edge (1 / SMALL_GLOW of the halo) and is wider
        val stops = if (small) floatArrayOf(0f, 0.62f, 0.74f, 1f) else floatArrayOf(0f, 0.42f, 0.66f, 1f)
        pGlow.shader = RadialGradient(cx, cy, r, intArrayOf(clear, clear, solid, clear), stops, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, pGlow)
        pGlow.shader = null
    }
    /** the small hold circle's halo, x its radius */
    const val SMALL_GLOW = 1.5f
    /** the small hold circle's strength, x the big face's */
    const val SMALL_ALPHA = 0.55f

    /** tests */
    fun reset() { looks = emptyMap(); missing = emptySet(); fight = false; places = emptyMap() }
}
