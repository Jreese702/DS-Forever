package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.sin

/**
 * AN ABANDONED QUEST BURNS AWAY (the user, 2026-11-30: "When abandoning a quest do a little animation of the spot burning up and
 * disappearing"). Once the game really dropped the quest - the row's quest is gone from the next list after its abandon was under way
 * (the Quest log full screen's wait, the Quests room's confirm) - its row is drawn once more where it stood: a fire edge sweeps across it
 * left to right, the words and the icon char dark behind it and dissolve into holes, embers and ash drift up from the edge ([BURN_MS]);
 * then the gap closes ([CLOSE_MS]). A refused abandon (a fight, the wrong slot: the quest still listed, or the refusal) burns nothing.
 * Only drawing: the abandon and the accept behind it never wait on it. Drawn in code (the row's own pixels, a dissolve mask and
 * particles); no art. The timings and the particles are pure ([frontAt], [heightFactor], [particle]); [paint] draws.
 */
object QuestBurn {
    const val BURN_MS = 620L
    const val CLOSE_MS = 260L
    const val TOTAL_MS = BURN_MS + CLOSE_MS
    /** fix/hold-delete-anim: the last ember's end (the latest born ~0.92 of the burn, the longest life 940 ms): [paint] draws until it */
    const val FX_MS = BURN_MS + 900L
    /** how long after the abandon got under way its quest may still leave the list (the add-on checks the log 1 s after the call) */
    const val EXPECT_MS = 10_000L
    /** the fire edge's width, and how far behind it the row is fully charred */
    const val EDGE_W = 26f
    const val CHAR_W = 70f
    /** the dissolve's cell (px) */
    const val CELL = 12f
    const val EMBERS = 22
    const val ASH = 10

    /** the app's curve, out (LootFx's) */
    fun ease(x: Float): Float { val k = 1f - x.coerceIn(0f, 1f); return 1f - k * k * k }

    /** the burn's progress 0..1 at [t] ms */
    fun progress(t: Long): Float = (t.toFloat() / BURN_MS).coerceIn(0f, 1f)

    /** the fire edge's x over a row from [left] to [right] at progress [p]: off the left at 0, past the right (with the char) at 1 */
    fun frontAt(left: Float, right: Float, p: Float): Float {
        val e = p * p * (3f - 2f * p) * 0.25f + p * 0.75f                 // a slow catch, then steady
        return left - EDGE_W + (right - left + EDGE_W + 2.4f * CHAR_W + EDGE_W) * e        // (the last cells' holes finish inside the burn)
    }

    /** the row's share of its height in the list: whole while it burns, closing to 0 after */
    fun heightFactor(t: Long): Float = if (t < BURN_MS) 1f else 1f - ease((t - BURN_MS).toFloat() / CLOSE_MS)

    /** a stable 0..1 from a seed and two numbers */
    fun hash(seed: Int, a: Int, b: Int): Float {
        var h = seed * 374761393 + a * 668265263 + b * 2147483647
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    /** the edge's jag at height [y] (px; it flickers with [p]) */
    fun jag(seed: Int, y: Float, p: Float): Float =
        (hash(seed, (y / CELL).toInt(), 7) - 0.5f) * 22f + sin(y * 0.13f + p * 9f) * 5f

    /** one particle: where (from the row's top-left), how big, how bright (0..255), its colour */
    data class Particle(val x: Float, val y: Float, val size: Float, val alpha: Int, val color: Int)

    /**
     * Particle [k] (embers first, then [ASH] flakes) of row [w] x [h], seeded by [seed], at [t]: each is born where the edge is when its
     * turn comes, rises and drifts, cooling from yellow to a dark red (ash: grey, slower, swaying), and fades. null before or after it.
     */
    fun particle(k: Int, seed: Int, w: Float, h: Float, t: Long): Particle? {
        val ash = k >= EMBERS
        val n = if (ash) ASH else EMBERS
        val i = if (ash) k - EMBERS else k
        val born = (BURN_MS * 0.92f * (i + hash(seed, k, 1)) / n).toLong()
        val life = (if (ash) 700L else 460L) + (hash(seed, k, 2) * 240f).toLong()
        val age = t - born
        if (age < 0 || age >= life) return null
        val a = age.toFloat() / life
        val x0 = frontAt(0f, w, progress(born)) + (hash(seed, k, 3) - 0.5f) * 16f
        val y0 = h * (0.12f + 0.76f * hash(seed, k, 4))
        val rise = (if (ash) 60f else 120f) + 80f * hash(seed, k, 5)
        val drift = (hash(seed, k, 6) - 0.4f) * (if (ash) 50f else 36f)
        val x = x0 + drift * a + (if (ash) sin(a * 7f + k) * 6f else 0f)
        val y = y0 - rise * a * (age / 1000f + 0.4f)
        val size = if (ash) 3f + 3f * hash(seed, k, 8) else (2.5f + 3.5f * hash(seed, k, 8)) * (1f - 0.5f * a)
        val alpha = (255 * (if (a < 0.15f) a / 0.15f else 1f - (a - 0.15f) / 0.85f)).toInt().coerceIn(0, 255)
        val color = if (ash) rgb(120, 112, 104) else when {
            a < 0.3f -> mix(rgb(255, 236, 150), rgb(255, 150, 30), a / 0.3f)
            else -> mix(rgb(255, 150, 30), rgb(140, 24, 8), (a - 0.3f) / 0.7f)
        }
        return Particle(x, y, size, alpha, color)
    }

    /** an opaque colour (pure: the JVM tests run it) */
    private fun rgb(r: Int, g: Int, b: Int): Int = (255 shl 24) or (r shl 16) or (g shl 8) or b

    private fun mix(a: Int, b: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        return rgb(((a shr 16 and 255) + ((b shr 16 and 255) - (a shr 16 and 255)) * k).toInt(), ((a shr 8 and 255) + ((b shr 8 and 255) - (a shr 8 and 255)) * k).toInt(),
            ((a and 255) + ((b and 255) - (a and 255)) * k).toInt())
    }

    // ---------------------------------------------------------------- which row burns

    /** a row that burns: quest [id], its place [index] in the list it left, what it was drawn from ([row]), since [at] */
    class Ghost<T>(val id: Int, val index: Int, val row: T, val at: Long)

    /**
     * WHEN A ROW BURNS: [expect] names the quest whose abandon is under way (the add-on's wait, the confirm tap); a later list without it,
     * within [EXPECT_MS], is the game's word that it is gone - its row as last drawn burns from its old place. [refused] forgets the
     * quest (it stays: nothing burns). A quest that leaves with no abandon under way (turned in) never burns. Pure.
     */
    class Watch<T>(private val idOf: (T) -> Int) {
        private var want = 0
        private var wantAt = 0L
        private var last: List<T> = emptyList()
        val ghosts = ArrayList<Ghost<T>>()

        fun expect(id: Int, now: Long) { if (id > 0) { want = id; wantAt = now } }
        fun refused(id: Int = 0) { if (id == 0 || id == want) want = 0 }
        /** the abandon waited on, or 0 */
        val expected: Int get() = want

        /** the list now ([rows], in order) at [now]: a burn starts for the awaited quest that left it */
        fun onList(rows: List<T>, now: Long) {
            ghosts.removeAll { now - it.at >= TOTAL_MS }
            if (want != 0 && now - wantAt > EXPECT_MS) want = 0
            if (want != 0 && rows.none { idOf(it) == want }) {
                val i = last.indexOfFirst { idOf(it) == want }
                if (i >= 0) { ghosts.removeAll { it.id == want }; ghosts.add(Ghost(want, i, last[i], now)); want = 0 }
            }
            last = rows
        }

        /** the rows burning or closing at [now] */
        fun live(now: Long): List<Ghost<T>> = ghosts.filter { now - it.at in 0 until TOTAL_MS }
    }

    // ---------------------------------------------------------------- drawing

    // (lazy: the pure parts above run in the JVM tests, where no Paint can be made)
    private val charP by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val holeP by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) } }
    private val glowP by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val dotP by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    /**
     * Row [box] (its own drawing: [drawRow]) burning at [t] ms, seeded by [seed]: the row in a layer, charred and holed behind the edge,
     * the edge's glow over it, the particles on top. Past the burn only the embers and ash still in the air; nothing once [FX_MS] has
     * passed (fix/hold-delete-anim: the Quest log full screen's burn waits on the game's word past [TOTAL_MS]; the rooms' ghosts end there).
     */
    fun paint(c: Canvas, box: RectF, t: Long, seed: Int, drawRow: (Canvas) -> Unit) {
        if (t < 0 || t >= FX_MS) return
        val p = progress(t)
        val w = box.width(); val h = box.height()
        if (p < 1f) {
            val front = frontAt(box.left, box.right, p)
            val layer = c.saveLayer(box.left - 2f, box.top - 2f, box.right + 2f, box.bottom + 2f, null)
            drawRow(c)
            // the char: behind the edge the row darkens to a burnt brown-black, only where the row has pixels (SRC_ATOP)
            charP.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            charP.shader = LinearGradient(front - CHAR_W, 0f, front + 4f, 0f,
                intArrayOf(Color.argb(240, 16, 8, 4), Color.argb(200, 70, 24, 4), Color.argb(0, 90, 30, 0)), floatArrayOf(0f, 0.7f, 1f),
                Shader.TileMode.CLAMP)
            c.drawRect(box.left - 2f, box.top - 2f, (front + 30f).coerceAtMost(box.right + 2f), box.bottom + 2f, charP)
            charP.shader = null; charP.xfermode = null
            // the dissolve: holes behind the edge, more and bigger the longer ago it passed (each cell's own threshold)
            var y = box.top + CELL / 2f
            var j = 0
            while (y < box.bottom + CELL / 2f) {
                val fy = front + jag(seed, y - box.top, p)
                var x = box.left + CELL / 2f
                var i = 0
                while (x < box.right + CELL / 2f && x < fy) {
                    // (charred first: a cell holes 0.7..1.7 char widths behind the edge, opening over 30 px)
                    val behind = fy - x - CHAR_W * (0.7f + 1.0f * hash(seed, i, j + 100))
                    if (behind > 0f) {
                        val r = CELL * 0.82f * (behind / 30f).coerceAtMost(1f) + 0.5f
                        c.drawCircle(x, y, r, holeP)
                    }
                    x += CELL; i++
                }
                y += CELL; j++
            }
            c.restoreToCount(layer)
            // the fire edge: a glowing seam along the jagged front
            y = box.top + 2f
            while (y < box.bottom) {
                val fy = front + jag(seed, y - box.top, p)
                if (fy > box.left - EDGE_W && fy < box.right + EDGE_W) {
                    val rr = EDGE_W * (0.5f + 0.45f * hash(seed, (y / 5f).toInt(), 11))
                    glowP.shader = RadialGradient(fy, y, rr, intArrayOf(Color.argb(235, 255, 240, 170), Color.argb(170, 255, 130, 20),
                        Color.argb(0, 200, 40, 0)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
                    c.drawCircle(fy, y, rr, glowP)
                }
                y += 5f
            }
            glowP.shader = null
        }
        for (k in 0 until EMBERS + ASH) {
            val q = particle(k, seed, w, h, t) ?: continue
            dotP.color = q.color; dotP.alpha = q.alpha
            if (k < EMBERS) {                                              // an ember's own small halo
                dotP.alpha = q.alpha / 4
                c.drawCircle(box.left + q.x, box.top + q.y, q.size * 2.6f, dotP)
                dotP.alpha = q.alpha
            }
            c.drawCircle(box.left + q.x, box.top + q.y, q.size, dotP)
        }
    }
}
