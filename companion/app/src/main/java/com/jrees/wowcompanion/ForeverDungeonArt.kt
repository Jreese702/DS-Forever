package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * OUR OWN MAP OF A FOREVER DUNGEON (feat/forever-dungeon-art; the user, 2026-12-09: "work on our versions of those maps"; the look
 * promised: the game's dungeon maps' frame and size, a scroll banner with the name in gold, muted green / tan / grey rooms with soft
 * inked edges, room names in small caps, skull boss marks, faint sketches in the empty corners). Drawn here from a [ForeverDungeonPlan]
 * (the dungeon's own geometry, read from the player's files): every stroke, the parchment, the banner, the sketches and the marks are
 * painted by this code - no picture is copied from anywhere. The fonts are the player's own game fonts when the art root has them
 * ([UiKit.title], [UiKit.body]), else the system's serif.
 *
 * One picture per dungeon, [W] x [H] (the game maps' size), made once on the device and kept as dungeonart/<map>.png ([file]).
 */
object ForeverDungeonArt {
    const val W = 1002
    const val H = 668
    const val DIR = "dungeonart"
    /** where [map]'s picture is kept (the art root; null before it is known) */
    fun file(map: Int): File? = ArtHarvest.rootDir?.let { File(it, "$DIR/$map.png") }

    /** a boss mark: its name and world spot */
    class Mark(val name: String, val wx: Double, val wy: Double)

    // the palette (muted, as a painted map: no pure colours)
    private val PARCH = Color.rgb(214, 192, 148)
    private val INK = Color.rgb(52, 36, 20)
    private val GOLD = Color.rgb(246, 206, 98)
    private val GOLD_DARK = Color.rgb(150, 104, 30)
    private val RIBBON = Color.rgb(104, 42, 30)
    private val RIBBON_DARK = Color.rgb(62, 22, 16)
    /** the ground of each subzone, in turn (greens, tans, greys) */
    private val ZONES = intArrayOf(
        Color.rgb(150, 160, 112), Color.rgb(192, 168, 120), Color.rgb(160, 156, 140), Color.rgb(132, 150, 116),
        Color.rgb(184, 160, 128), Color.rgb(146, 142, 120), Color.rgb(170, 168, 122),
    )
    private val ROOM = Color.rgb(178, 164, 140)
    private val PAVED = Color.rgb(168, 156, 132)
    private val WATER = Color.rgb(118, 140, 140)

    /**
     * the dungeon's map: [plan] fitted under the banner, [title] on the banner, [marks] its bosses (where placed); [titleFace] /
     * [bodyFace] the banner's and the names' fonts
     */
    fun render(plan: ForeverDungeonPlan.Plan, title: String, marks: List<Mark> = emptyList(),
               titleFace: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD), bodyFace: Typeface = Typeface.SERIF,
               seed: Long = 1L): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        parchment(c, seed)
        sketches(c, seed)
        // the plan's place: under the banner, inside the frame, its shape kept
        val area = RectF(34f, 92f, W - 34f, H - 30f)
        val k = min(area.width() / plan.nx, area.height() / plan.ny)
        val dw = plan.nx * k; val dh = plan.ny * k
        val dst = RectF(area.centerX() - dw / 2f, area.centerY() - dh / 2f, area.centerX() + dw / 2f, area.centerY() + dh / 2f)
        ground(c, plan, dst)
        val sx = { wy: Double -> dst.left + (plan.ci(wy) * k).toFloat() }
        val sy = { wx: Double -> dst.top + (plan.cj(wx) * k).toFloat() }
        labels(c, plan, sx, sy, bodyFace)
        for (m in marks) skull(c, sx(m.wy), sy(m.wx), 15f)
        banner(c, title, titleFace)
        frame(c)
        return out
    }

    /** a picture kept for [map] ([file]); null when none is made */
    fun load(map: Int): Bitmap? = runCatching { file(map)?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()

    fun save(map: Int, b: Bitmap) {
        val f = file(map) ?: return
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    // ---------------------------------------------------------------- the sheet

    /** the parchment: its colour, a soft grain, a few stains, the edges darkened */
    private fun parchment(c: Canvas, seed: Long) {
        c.drawColor(PARCH)
        val rnd = java.util.Random(seed)
        // grain: a small noise field drawn large and smooth, twice at two scales
        for ((cells, alpha) in listOf(24 to 46, 96 to 30)) {
            val gw = cells; val gh = cells * H / W
            val px = IntArray(gw * gh) { val v = rnd.nextInt(256); Color.argb(alpha * v / 255, 120, 90, 50) }
            val g = Bitmap.createBitmap(px, gw, gh, Bitmap.Config.ARGB_8888)
            c.drawBitmap(g, null, RectF(0f, 0f, W.toFloat(), H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            g.recycle()
        }
        // stains
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(7) {
            val x = rnd.nextFloat() * W; val y = rnd.nextFloat() * H; val r = 40f + rnd.nextFloat() * 140f
            p.shader = RadialGradient(x, y, r, Color.argb(26 + rnd.nextInt(20), 140, 104, 60), Color.argb(0, 140, 104, 60), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
        // the edges, darker
        p.shader = RadialGradient(W / 2f, H / 2f, W * 0.62f, intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(110, 92, 62, 30)),
            floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
    }

    /** faint pen sketches where the plan leaves the sheet empty: a compass rose, a tower, a sword and a shield (drawn first: the plan covers them) */
    private fun sketches(c: Canvas, seed: Long) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f; color = Color.argb(70, 82, 58, 32); strokeCap = Paint.Cap.ROUND }
        val rnd = java.util.Random(seed * 31 + 7)
        fun wob(v: Float) = v + (rnd.nextFloat() - 0.5f) * 1.6f
        // a compass rose, bottom right
        val cx = W - 104f; val cy = H - 104f
        c.drawCircle(cx, cy, 54f, p); c.drawCircle(cx, cy, 46f, p)
        for (a in 0 until 16) {
            val ang = a * PI / 8 - PI / 2; val r = if (a % 4 == 0) 70f else if (a % 2 == 0) 50f else 36f; val w = if (a % 4 == 0) 9f else 5f
            val tx = cx + (r * cos(ang)).toFloat(); val ty = cy + (r * sin(ang)).toFloat()
            val lx = cx + (w * cos(ang - PI / 2)).toFloat(); val ly = cy + (w * sin(ang - PI / 2)).toFloat()
            val rx = cx + (w * cos(ang + PI / 2)).toFloat(); val ry = cy + (w * sin(ang + PI / 2)).toFloat()
            c.drawLine(wob(lx), wob(ly), wob(tx), wob(ty), p); c.drawLine(wob(rx), wob(ry), wob(tx), wob(ty), p)
        }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 82, 58, 32); textSize = 20f; textAlign = Paint.Align.CENTER; typeface = Typeface.SERIF }
        c.drawText("N", cx, cy - 76f, tp)
        // a tower, bottom left
        val bx = 70f; val by = H - 46f
        val path = Path()
        path.moveTo(wob(bx), wob(by)); path.lineTo(wob(bx + 4f), wob(by - 120f)); path.lineTo(wob(bx + 56f), wob(by - 120f)); path.lineTo(wob(bx + 60f), wob(by))
        c.drawPath(path, p)
        for (m in 0 until 4) c.drawRect(wob(bx + 2f + m * 15f), wob(by - 134f), wob(bx + 10f + m * 15f), wob(by - 120f), p)
        c.drawArc(RectF(bx + 22f, by - 34f, bx + 40f, by - 2f), 180f, 180f, false, p)
        c.drawLine(bx + 22f, by - 18f, bx + 22f, by, p); c.drawLine(bx + 40f, by - 18f, bx + 40f, by, p)
        for (s in 0 until 6) c.drawLine(wob(bx - 30f + s * 22f), wob(by + 4f), wob(bx - 18f + s * 22f), wob(by + 2f), p)
        // a sword over a shield, top left (under the frame's corner)
        val sx = 86f; val sy = 150f
        val sh = Path().apply { moveTo(sx - 30f, sy - 34f); lineTo(sx + 30f, sy - 34f); lineTo(sx + 28f, sy + 6f); quadTo(sx + 20f, sy + 30f, sx, sy + 42f); quadTo(sx - 20f, sy + 30f, sx - 28f, sy + 6f); close() }
        c.drawPath(sh, p)
        c.drawLine(sx - 46f, sy + 52f, sx + 46f, sy - 56f, p); c.drawLine(sx - 40f, sy + 58f, sx + 50f, sy - 50f, p)
        c.drawLine(sx - 50f, sy + 36f, sx - 26f, sy + 66f, p)
        // a few loose pen lines, top right
        for (s in 0 until 5) {
            val y = 120f + s * 10f
            c.drawLine(wob(W - 190f + s * 6f), wob(y), wob(W - 70f - s * 9f), wob(y + 2f), p)
        }
    }

    // ---------------------------------------------------------------- the plan

    /** the plan's cells painted: each subzone's ground, the rooms, the streets, the water, shaded by the ground's fall; inked edges */
    private fun ground(c: Canvas, plan: ForeverDungeonPlan.Plan, dst: RectF) {
        val nx = plan.nx; val ny = plan.ny; val n = nx * ny
        val kind = plan.kind
        // the subzones' colours, the main zone first
        val zoneCol = HashMap<Int, Int>()
        zoneCol[plan.zoneId] = ZONES[0]
        for (lb in plan.labels) if (lb.area !in zoneCol) zoneCol[lb.area] = ZONES[zoneCol.size % ZONES.size]
        val px = IntArray(n)
        val z = plan.z
        for (j in 0 until ny) for (i in 0 until nx) {
            val idx = j * nx + i
            val base = when (kind[idx]) {
                ForeverDungeonPlan.Kind.GROUND -> zoneCol.getOrPut(plan.zone[idx]) { ZONES[zoneCol.size % ZONES.size] }
                ForeverDungeonPlan.Kind.ROOM -> ROOM
                ForeverDungeonPlan.Kind.PAVED -> PAVED
                ForeverDungeonPlan.Kind.WATER -> WATER
                ForeverDungeonPlan.Kind.STEEP -> Color.argb(70, 120, 92, 56)
                else -> 0
            }
            if (base == 0) continue
            // the light from the north-west: the fall of the surface between the neighbours
            var shade = 1f
            if (kind[idx] != ForeverDungeonPlan.Kind.WATER) {
                val zl = z[j * nx + max(0, i - 1)]; val zr = z[j * nx + min(nx - 1, i + 1)]
                val zu = z[max(0, j - 1) * nx + i]; val zd = z[min(ny - 1, j + 1) * nx + i]
                if (!zl.isNaN() && !zr.isNaN() && !zu.isNaN() && !zd.isNaN()) {
                    val g = ((zl - zr) + (zu - zd)) / (2f * plan.cell.toFloat())
                    shade = (1f + g * 0.22f).coerceIn(0.78f, 1.16f)
                }
            }
            px[idx] = Color.argb(Color.alpha(base), (Color.red(base) * shade).toInt().coerceIn(0, 255),
                (Color.green(base) * shade).toInt().coerceIn(0, 255), (Color.blue(base) * shade).toInt().coerceIn(0, 255))
        }
        // the edges: where walkable meets not, and the walls
        val walk = BooleanArray(n) { ForeverDungeonPlan.Kind.walkable(kind[it]) }
        val edge = FloatArray(n)
        val fade = FloatArray(n) { 1f }
        for (j in 0 until ny) for (i in 0 until nx) {
            val idx = j * nx + i
            if (plan.wall[idx] && walk[idx]) { edge[idx] = 1f; continue }
            if (!walk[idx]) continue
            var out = false
            for (dj in -1..1) for (di in -1..1) {
                val ii = i + di; val jj = j + dj
                if (ii !in 0 until nx || jj !in 0 until ny || !walk[jj * nx + ii]) out = true
            }
            if (out) edge[idx] = 1f
        }
        // the dungeon's own border (the chunks the map names, square): no ink there, the ground fades into the parchment instead, a
        // little ragged, as a painted map's edge
        val inside = FloatArray(n) { if (plan.zone[it] != 0) 1f else 0f }
        val fr = max(3, (9.0 / plan.cell).toInt())
        val soft = blur(blur(inside, nx, ny, fr), nx, ny, fr)
        val rnd = java.util.Random(nx * 31L + ny)
        val noise = FloatArray((nx / 8 + 2) * (ny / 8 + 2)) { rnd.nextFloat() }
        val nw = nx / 8 + 2
        for (j in 0 until ny) for (i in 0 until nx) {
            val idx = j * nx + i
            if (edge[idx] > 0f && !plan.wall[idx]) {
                // an edge only against the dungeon's own ground (steep rock, a hole): not against the outside
                var real = false
                for (dj in -1..1) for (di in -1..1) {
                    val ii = (i + di).coerceIn(0, nx - 1); val jj = (j + dj).coerceIn(0, ny - 1)
                    if (!walk[jj * nx + ii] && plan.zone[jj * nx + ii] != 0) real = true
                }
                if (!real) edge[idx] = 0f
            }
            val nz = noise[(j / 8) * nw + i / 8]
            val a = ((soft[idx] - 0.5f) / 0.42f + (nz - 0.5f) * 0.5f).coerceIn(0f, 1f)
            if (a < 1f) { fade[idx] = a }
        }
        // the rim's shadow: the edges blurred, inside the walkable ground only
        val r = max(2, (2.2 / plan.cell).toInt())
        val glow = blur(blur(edge, nx, ny, r), nx, ny, r)
        for (idx in 0 until n) {
            if (px[idx] == 0 || !walk[idx]) continue
            val g = (glow[idx] * 1.6f).coerceIn(0f, 0.55f)
            val b = px[idx]
            px[idx] = Color.argb(Color.alpha(b), (Color.red(b) * (1 - g) + 70 * g).toInt(), (Color.green(b) * (1 - g) + 50 * g).toInt(), (Color.blue(b) * (1 - g) + 30 * g).toInt())
        }
        for (idx in 0 until n) if (px[idx] != 0 && fade[idx] < 1f) px[idx] = (px[idx] and 0xFFFFFF) or ((Color.alpha(px[idx]) * fade[idx]).toInt() shl 24)
        val ink = IntArray(n) { if (edge[it] > 0f) Color.argb((235 * fade[it]).toInt(), Color.red(INK), Color.green(INK), Color.blue(INK)) else 0 }
        val fill = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val gb = Bitmap.createBitmap(px, nx, ny, Bitmap.Config.ARGB_8888)
        c.drawBitmap(gb, null, dst, fill); gb.recycle()
        val ib = Bitmap.createBitmap(ink, nx, ny, Bitmap.Config.ARGB_8888)
        c.drawBitmap(ib, null, dst, fill); ib.recycle()
    }

    /** a box blur of [a] ([w] x [h]) by [r] cells, both ways */
    private fun blur(a: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val t = FloatArray(a.size); val o = FloatArray(a.size); val d = 2f * r + 1f
        for (j in 0 until h) {
            var s = 0f
            for (i in -r..r) s += a[j * w + i.coerceIn(0, w - 1)]
            for (i in 0 until w) {
                t[j * w + i] = s / d
                s += a[j * w + (i + r + 1).coerceIn(0, w - 1)] - a[j * w + (i - r).coerceIn(0, w - 1)]
            }
        }
        for (i in 0 until w) {
            var s = 0f
            for (j in -r..r) s += t[j.coerceIn(0, h - 1) * w + i]
            for (j in 0 until h) {
                o[j * w + i] = s / d
                s += t[(j + r + 1).coerceIn(0, h - 1) * w + i] - t[(j - r).coerceIn(0, h - 1) * w + i]
            }
        }
        return o
    }

    /** the subzones' names in small caps, dark on a soft parchment halo, the bigger subzones first; a name that would overlap is left out */
    private fun labels(c: Canvas, plan: ForeverDungeonPlan.Plan, sx: (Double) -> Float, sy: (Double) -> Float, face: Typeface) {
        val placed = ArrayList<RectF>()
        for (lb in plan.labels) {
            val size = 19f
            val w = smallCapsWidth(lb.name, size, face)
            val x = sx(lb.wy); val y = sy(lb.wx)
            val box = RectF(x - w / 2f - 6f, y - size, x + w / 2f + 6f, y + 6f)
            val r = box.right - W + 40f
            if (r > 0) box.offset(-r, 0f)
            if (box.left < 40f) box.offset(40f - box.left, 0f)
            if (placed.any { RectF.intersects(it, box) }) continue
            placed += box
            smallCaps(c, lb.name, box.centerX(), box.bottom - 6f, size, face)
        }
    }

    private fun smallCapsParts(t: String): List<Pair<String, Boolean>> {
        // runs of (text, big): a capital (or a word's first letter) big, the rest small capitals
        val out = ArrayList<Pair<String, Boolean>>()
        var start = true
        for (ch in t) {
            val big = ch.isUpperCase() || (start && ch.isLetter()) || !ch.isLetter()
            val s = ch.uppercaseChar().toString()
            if (out.isNotEmpty() && out.last().second == big) out[out.size - 1] = out.last().first + s to big else out += s to big
            start = ch == ' '
        }
        return out
    }
    private fun capsPaint(size: Float, face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face; letterSpacing = 0.06f }
    private fun smallCapsWidth(t: String, size: Float, face: Typeface): Float =
        smallCapsParts(t).sumOf { (s, big) -> capsPaint(if (big) size else size * 0.78f, face).measureText(s).toDouble() }.toFloat()
    private fun smallCaps(c: Canvas, t: String, cx: Float, base: Float, size: Float, face: Typeface) {
        val w = smallCapsWidth(t, size, face)
        for (halo in listOf(true, false)) {
            var x = cx - w / 2f
            for ((s, big) in smallCapsParts(t)) {
                val p = capsPaint(if (big) size else size * 0.78f, face)
                if (halo) { p.style = Paint.Style.STROKE; p.strokeWidth = 4.5f; p.strokeJoin = Paint.Join.ROUND; p.color = Color.argb(200, 226, 208, 170) }
                else p.color = INK
                c.drawText(s, x, base, p)
                x += p.measureText(s)
            }
        }
    }

    // ---------------------------------------------------------------- the marks, the banner, the frame

    /** a boss: a skull in pale bone on a dark red disc, ringed in gold */
    fun skull(c: Canvas, x: Float, y: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(120, 20, 10, 4); c.drawCircle(x + 1.5f, y + 2f, r + 2f, p)
        p.shader = RadialGradient(x - r * 0.3f, y - r * 0.3f, r * 1.3f, Color.rgb(150, 40, 28), Color.rgb(70, 14, 10), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.14f; p.color = GOLD_DARK; c.drawCircle(x, y, r, p)
        p.strokeWidth = r * 0.06f; p.color = GOLD; c.drawCircle(x, y, r * 0.93f, p)
        p.style = Paint.Style.FILL
        val bone = Color.rgb(236, 226, 200)
        p.color = bone
        c.drawOval(RectF(x - r * 0.52f, y - r * 0.62f, x + r * 0.52f, y + r * 0.28f), p)          // the cranium
        c.drawRoundRect(RectF(x - r * 0.30f, y + r * 0.05f, x + r * 0.30f, y + r * 0.52f), r * 0.1f, r * 0.1f, p)  // the jaw
        p.color = Color.rgb(46, 14, 10)
        c.drawOval(RectF(x - r * 0.38f, y - r * 0.24f, x - r * 0.08f, y + r * 0.08f), p)          // the eyes
        c.drawOval(RectF(x + r * 0.08f, y - r * 0.24f, x + r * 0.38f, y + r * 0.08f), p)
        val nose = Path().apply { moveTo(x, y + r * 0.08f); lineTo(x - r * 0.07f, y + r * 0.22f); lineTo(x + r * 0.07f, y + r * 0.22f); close() }
        c.drawPath(nose, p)
        p.strokeWidth = r * 0.06f; p.style = Paint.Style.STROKE
        for (t in -1..1) c.drawLine(x + t * r * 0.12f, y + r * 0.3f, x + t * r * 0.12f, y + r * 0.5f, p)
    }

    /** the title on a scroll ribbon across the top: a dark red band, its ends folded back and rolled, the name in gold */
    private fun banner(c: Canvas, title: String, face: Typeface) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 38f; typeface = face; textAlign = Paint.Align.CENTER; letterSpacing = 0.04f }
        val tw = tp.measureText(title)
        val half = max(170f, tw / 2f + 46f)
        val cx = W / 2f; val top = 20f; val bot = 72f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // the folded-back tails
        for (s in listOf(-1f, 1f)) {
            val x0 = cx + s * (half - 8f); val x1 = cx + s * (half + 54f)
            val tail = Path().apply {
                moveTo(x0, top + 12f); lineTo(x1, top + 12f); lineTo(x1 - s * 16f, (top + bot) / 2f + 6f); lineTo(x1, bot + 12f); lineTo(x0, bot + 12f); close()
            }
            p.color = RIBBON_DARK; c.drawPath(tail, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = Color.argb(200, 30, 10, 6); c.drawPath(tail, p); p.style = Paint.Style.FILL
            // the fold
            val fold = Path().apply { moveTo(cx + s * half, bot); lineTo(cx + s * (half - 8f), bot + 12f); lineTo(cx + s * (half - 8f), bot); close() }
            p.color = Color.rgb(40, 12, 8); c.drawPath(fold, p)
        }
        // the band
        val band = Path().apply {
            moveTo(cx - half, top); quadTo(cx, top - 8f, cx + half, top); lineTo(cx + half, bot); quadTo(cx, bot - 8f, cx - half, bot); close()
        }
        p.shader = LinearGradient(0f, top, 0f, bot, intArrayOf(Color.rgb(140, 60, 42), RIBBON, RIBBON_DARK), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(band, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f; p.color = GOLD_DARK; c.drawPath(band, p)
        p.strokeWidth = 1f; p.color = Color.argb(160, 246, 206, 98)
        c.drawLine(cx - half + 10f, top + 6f, cx + half - 10f, top + 6f, p); c.drawLine(cx - half + 10f, bot - 7f, cx + half - 10f, bot - 7f, p)
        p.style = Paint.Style.FILL
        // the name: gold with a dark edge and a drop shadow
        val base = (top + bot) / 2f - (tp.ascent() + tp.descent()) / 2f - 3f
        tp.color = Color.argb(170, 0, 0, 0); c.drawText(title, cx + 2f, base + 2.5f, tp)
        tp.style = Paint.Style.STROKE; tp.strokeWidth = 3.5f; tp.strokeJoin = Paint.Join.ROUND; tp.color = Color.rgb(40, 16, 6); c.drawText(title, cx, base, tp)
        tp.style = Paint.Style.FILL
        tp.shader = LinearGradient(0f, base + tp.ascent(), 0f, base, intArrayOf(Color.rgb(255, 236, 160), GOLD, Color.rgb(214, 150, 50)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawText(title, cx, base, tp)
    }

    /** the sheet's border: a dark rule, a thin gold one inside, small corner pieces */
    private fun frame(c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        p.strokeWidth = 6f; p.color = Color.rgb(64, 44, 24); c.drawRect(3f, 3f, W - 3f, H - 3f, p)
        p.strokeWidth = 1.5f; p.color = Color.argb(200, 170, 128, 52); c.drawRect(10f, 10f, W - 10f, H - 10f, p)
        p.strokeWidth = 1f; p.color = Color.argb(140, 64, 44, 24); c.drawRect(14f, 14f, W - 14f, H - 14f, p)
        p.style = Paint.Style.FILL
        for ((x, y) in listOf(10f to 10f, W - 10f to 10f, 10f to H - 10f, W - 10f to H - 10f)) {
            val d = Path().apply { moveTo(x, y - 9f); lineTo(x + 9f, y); lineTo(x, y + 9f); lineTo(x - 9f, y); close() }
            p.color = GOLD_DARK; c.drawPath(d, p)
            p.color = Color.rgb(64, 44, 24); c.drawCircle(x, y, 3f, p)
        }
    }
}
