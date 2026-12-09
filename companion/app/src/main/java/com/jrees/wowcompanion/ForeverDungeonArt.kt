package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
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
import kotlin.math.max
import kotlin.math.min

/**
 * OUR OWN MAP OF A FOREVER DUNGEON (feat/forever-dungeon-art; the user, 2026-12-09: "work on our versions of those maps"). Drawn here
 * from a [ForeverDungeonPlan] (the dungeon's own geometry, read from the player's files); every pixel is painted by this code - no
 * picture is copied from anywhere.
 *
 * ROUND 2 (the user on the first sample: "They need to look WAY more compatible to the official art. The background pictures can go
 * but the parchment color and hand drawn asthetic doesn't totally look great"): the look follows the game's own Classic dungeon maps,
 * studied side by side on the PC (never copied): a deep ochre parchment, mottled, darkening to burnt torn edges with gold corner pieces;
 * the floor a pale tan, painted flat with a soft inner shade, a thin dark brown edge and a brown halo sunk into the parchment around it
 * (no pen lines, no hatching); special areas only faintly tinted (green, gold, blue-grey); the area names in Friz Quadrata small capitals,
 * dark brown on a soft yellow glow; the title in widely spaced gold capitals on a pale scroll plaque; no sketches. The fonts are the
 * player's own game fonts when the art root has them ([UiKit.body]), else the system's serif.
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

    // the palette, measured off the game's own dungeon maps (values only)
    private val PARCH = Color.rgb(158, 122, 60)
    private val PARCH_DARK = Color.rgb(118, 88, 38)
    private val PARCH_LIGHT = Color.rgb(178, 142, 78)
    private val BURNT = Color.rgb(70, 46, 8)
    private val FLOOR = Color.rgb(196, 172, 120)
    private val EDGE = Color.rgb(84, 56, 20)
    private val HALO = Color.rgb(96, 64, 22)
    private val LABEL = Color.rgb(62, 42, 14)
    private val GLOW = Color.rgb(255, 226, 120)
    private val GOLD = Color.rgb(246, 196, 70)
    private val GOLD_DEEP = Color.rgb(196, 126, 22)
    /** the floor of each subzone, in turn: the main floor's tan first, then faint tints (green, gold, blue-grey, rose) */
    private val ZONES = intArrayOf(FLOOR, Color.rgb(170, 178, 112), Color.rgb(214, 178, 96), Color.rgb(170, 170, 148),
        Color.rgb(200, 160, 124), Color.rgb(186, 176, 128)).map { mix(FLOOR, it, 0.4f) }.toIntArray()
    private val ROOM = Color.rgb(202, 180, 132)
    private val PAVED = Color.rgb(190, 168, 122)
    private val WATER = Color.rgb(116, 136, 118)

    /**
     * the dungeon's map: [plan] fitted under the title, [title] on the plaque, [marks] its bosses (where placed); [titleFace] /
     * [bodyFace] the title's and the names' fonts
     */
    fun render(plan: ForeverDungeonPlan.Plan, title: String, marks: List<Mark> = emptyList(),
               titleFace: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD), bodyFace: Typeface = Typeface.SERIF,
               seed: Long = 1L): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        parchment(c, seed)
        // the plan's place: under the title, inside the torn edge, its shape kept
        val area = RectF(46f, 96f, W - 46f, H - 40f)
        val k = min(area.width() / plan.nx, area.height() / plan.ny)
        val dw = plan.nx * k; val dh = plan.ny * k
        val dst = RectF(area.centerX() - dw / 2f, area.centerY() - dh / 2f, area.centerX() + dw / 2f, area.centerY() + dh / 2f)
        ground(c, plan, dst, seed)
        val sx = { wy: Double -> dst.left + (plan.ci(wy) * k).toFloat() }
        val sy = { wx: Double -> dst.top + (plan.cj(wx) * k).toFloat() }
        labels(c, plan, sx, sy, bodyFace)
        for (m in marks) skull(c, sx(m.wy), sy(m.wx), 11f)
        plaque(c, title, titleFace, seed)
        edges(c, seed)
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

    // ---------------------------------------------------------------- noise

    /** a smooth value-noise field over [w] x [h] pixels, [octaves] from a [cell]-pixel lattice, 0..1 */
    private fun noise(w: Int, h: Int, cell: Int, octaves: Int, seed: Long): FloatArray {
        val out = FloatArray(w * h)
        var amp = 1f; var total = 0f; var cs = cell
        val rnd = java.util.Random(seed)
        repeat(octaves) {
            val gw = w / cs + 2; val gh = h / cs + 2
            val g = FloatArray(gw * gh) { rnd.nextFloat() }
            for (y in 0 until h) {
                val fy = y.toFloat() / cs; val y0 = fy.toInt(); val ty = fy - y0; val sy = ty * ty * (3 - 2 * ty)
                for (x in 0 until w) {
                    val fx = x.toFloat() / cs; val x0 = fx.toInt(); val tx = fx - x0; val sx = tx * tx * (3 - 2 * tx)
                    val a = g[y0 * gw + x0] + (g[y0 * gw + x0 + 1] - g[y0 * gw + x0]) * sx
                    val b = g[(y0 + 1) * gw + x0] + (g[(y0 + 1) * gw + x0 + 1] - g[(y0 + 1) * gw + x0]) * sx
                    out[y * w + x] += (a + (b - a) * sy) * amp
                }
            }
            total += amp; amp *= 0.5f; cs = max(2, cs / 2)
        }
        for (i in out.indices) out[i] /= total
        return out
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        return Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * u).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * u).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * u).toInt())
    }

    // ---------------------------------------------------------------- the sheet

    /** the parchment: deep ochre, mottled light and dark, a few darker blotches, darkening toward the edges */
    private fun parchment(c: Canvas, seed: Long) {
        val sw = W / 2; val sh = H / 2
        val n1 = noise(sw, sh, 90, 5, seed)
        val n2 = noise(sw, sh, 14, 2, seed * 7 + 3)
        val px = IntArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            val i = y * sw + x
            val m = (n1[i] - 0.5f) * 2.4f
            var col = if (m < 0) mix(PARCH, PARCH_DARK, -m) else mix(PARCH, PARCH_LIGHT, m)
            col = mix(col, PARCH_DARK, (n2[i] - 0.6f).coerceAtLeast(0f) * 0.9f)
            // toward the edges: browner, then burnt
            val dx = (x - sw / 2f) / (sw / 2f); val dy = (y - sh / 2f) / (sh / 2f)
            val d = max(Math.abs(dx), Math.abs(dy)) * 0.6f + (dx * dx + dy * dy) * 0.25f
            col = mix(col, Color.rgb(120, 84, 28), ((d - 0.72f) * 1.6f).coerceIn(0f, 0.6f))
            px[i] = col
        }
        val b = Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888)
        c.drawBitmap(b, null, RectF(0f, 0f, W.toFloat(), H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)); b.recycle()
        // a few age spots
        val rnd = java.util.Random(seed * 13 + 1)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(9) {
            val x = 60 + rnd.nextFloat() * (W - 120); val y = 60 + rnd.nextFloat() * (H - 120); val r = 18f + rnd.nextFloat() * 70f
            p.shader = RadialGradient(x, y, r, Color.argb(30 + rnd.nextInt(26), 92, 60, 16), Color.argb(0, 92, 60, 16), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
        p.shader = null
        repeat(5) { p.color = Color.argb(140, 60, 38, 10); c.drawCircle(60 + rnd.nextFloat() * (W - 120), 60 + rnd.nextFloat() * (H - 120), 1.5f + rnd.nextFloat() * 2f, p) }
    }

    /** the torn edge: a ragged border burnt dark brown, its shade bleeding inward; gold corner pieces at the four corners */
    private fun edges(c: Canvas, seed: Long) {
        val rnd = java.util.Random(seed * 17 + 5)
        val path = Path()
        val inset = 12f
        fun j() = (rnd.nextFloat() - 0.5f) * 10f + (if (rnd.nextFloat() < 0.08f) rnd.nextFloat() * 12f else 0f)
        val step = 14f
        var x = inset; path.moveTo(inset, inset)
        while (x < W - inset) { path.lineTo(x, inset + j()); x += step }
        var y = inset
        while (y < H - inset) { path.lineTo(W - inset + j(), y); y += step }
        x = W - inset
        while (x > inset) { path.lineTo(x, H - inset + j()); x -= step }
        y = H - inset
        while (y > inset) { path.lineTo(inset + j(), y); y -= step }
        path.close()
        val outside = Path().apply { addRect(0f, 0f, W.toFloat(), H.toFloat(), Path.Direction.CW); fillType = Path.FillType.EVEN_ODD; addPath(path) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // the shade bleeding in from the tear
        p.style = Paint.Style.STROKE; p.strokeWidth = 34f; p.color = Color.argb(150, 84, 54, 10)
        p.maskFilter = BlurMaskFilter(14f, BlurMaskFilter.Blur.NORMAL); c.drawPath(path, p); p.maskFilter = null
        p.strokeWidth = 3f; p.color = Color.argb(200, 60, 38, 8); c.drawPath(path, p)
        p.style = Paint.Style.FILL; p.color = BURNT; c.drawPath(outside, p)
        // the corner pieces: a gold scroll-curl in each corner
        for ((cx, cy) in listOf(0f to 0f, W.toFloat() to 0f, 0f to H.toFloat(), W.toFloat() to H.toFloat())) corner(c, cx, cy)
    }

    private fun corner(c: Canvas, cx: Float, cy: Float) {
        val sx = if (cx == 0f) 1f else -1f; val sy = if (cy == 0f) 1f else -1f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val arm = Path().apply {
            moveTo(cx, cy + sy * 70f); quadTo(cx + sx * 6f, cy + sy * 14f, cx + sx * 14f, cy + sy * 14f)
            quadTo(cx + sx * 14f, cy + sy * 6f, cx + sx * 70f, cy)
        }
        val curl = Path().apply {
            addCircle(cx + sx * 26f, cy + sy * 26f, 9f, Path.Direction.CW)
            moveTo(cx + sx * 14f, cy + sy * 14f); lineTo(cx + sx * 20f, cy + sy * 20f)
        }
        for ((w, col) in listOf(9f to Color.rgb(54, 34, 4), 6f to GOLD_DEEP, 2.5f to GOLD)) {
            p.strokeWidth = w; p.color = col; c.drawPath(arm, p); c.drawPath(curl, p)
        }
    }

    // ---------------------------------------------------------------- the plan

    /**
     * the plan's floor painted as the game's maps paint theirs: flat pale tan (each subzone faintly tinted, water a muted green-blue),
     * mottled, a soft shade inside along its edge, a thin dark brown edge, and a brown halo sunk into the parchment around it. Walls
     * are gaps in the floor, edged the same way. The dungeon's own square border (the chunks the map names) gets no edge: the floor fades
     * into the parchment there.
     */
    private fun ground(c: Canvas, plan: ForeverDungeonPlan.Plan, dst: RectF, seed: Long) {
        val nx = plan.nx; val ny = plan.ny; val n = nx * ny
        val kind = plan.kind
        // the floor, its specks smoothed away (a majority over each cell's neighbours, twice): the game's maps paint clean shapes
        // the walls cut the floor (a cell wider each way), so rooms and streets read as shapes
        val cut = BooleanArray(n)
        for (j in 0 until ny) for (i in 0 until nx) if (plan.wall[j * nx + i])
            for (dj in -1..1) for (di in -1..1) { val ii = i + di; val jj = j + dj; if (ii in 0 until nx && jj in 0 until ny) cut[jj * nx + ii] = true }
        var wf = FloatArray(n) { if (ForeverDungeonPlan.Kind.walkable(kind[it]) && !cut[it]) 1f else 0f }
        repeat(2) { val b = blur(wf, nx, ny, 2); wf = FloatArray(n) { if (b[it] >= 0.5f) 1f else 0f } }
        val walk = BooleanArray(n) { wf[it] > 0f }
        // the dungeon's border: a fade, a little ragged
        val inside = FloatArray(n) { if (plan.zone[it] != 0) 1f else 0f }
        val fr = max(3, (9.0 / plan.cell).toInt())
        val soft = blur(blur(inside, nx, ny, fr), nx, ny, fr)
        val nw = nx / 8 + 2
        val rnd = java.util.Random(seed * 3 + nx)
        val rough = FloatArray(nw * (ny / 8 + 2)) { rnd.nextFloat() }
        val fade = FloatArray(n) { idx -> (((soft[idx] - 0.5f) / 0.42f) + (rough[(idx / nx / 8) * nw + (idx % nx) / 8] - 0.5f) * 0.5f).coerceIn(0f, 1f) }
        // scale: one cell is this many pixels
        val ppc = dst.width() / nx
        fun cells(px: Float) = max(1, (px / ppc).toInt())
        val inner = blur(blur(wf, nx, ny, cells(2.5f)), nx, ny, cells(2.5f))        // the inner shade
        val halo = blur(blur(wf, nx, ny, cells(4.5f)), nx, ny, cells(4.5f))         // the halo outside
        // the colours
        val zoneCol = HashMap<Int, Int>()
        zoneCol[plan.zoneId] = ZONES[0]
        for (lb in plan.labels.sortedBy { it.area }) if (lb.area !in zoneCol) zoneCol[lb.area] = ZONES[zoneCol.size % ZONES.size]
        val mott = noise(nx / 4 + 1, ny / 4 + 1, 10, 3, seed * 5 + 9)
        val mw = nx / 4 + 1
        val px = IntArray(n)
        for (j in 0 until ny) for (i in 0 until nx) {
            val idx = j * nx + i
            val f = fade[idx]
            if (f <= 0f) continue
            if (walk[idx]) {
                var col = when (kind[idx]) {
                    ForeverDungeonPlan.Kind.ROOM -> ROOM
                    ForeverDungeonPlan.Kind.PAVED -> PAVED
                    ForeverDungeonPlan.Kind.WATER -> WATER
                    else -> zoneCol.getOrPut(plan.zone[idx]) { ZONES[zoneCol.size % ZONES.size] }
                }
                // a whisper of the ground's fall, the mottle, the inner shade near the edge
                if (kind[idx] != ForeverDungeonPlan.Kind.WATER) {
                    val z = plan.z
                    val zl = z[j * nx + max(0, i - 1)]; val zr = z[j * nx + min(nx - 1, i + 1)]
                    val zu = z[max(0, j - 1) * nx + i]; val zd = z[min(ny - 1, j + 1) * nx + i]
                    if (!zl.isNaN() && !zr.isNaN() && !zu.isNaN() && !zd.isNaN()) {
                        val g = (((zl - zr) + (zu - zd)) / (2f * plan.cell.toFloat())).coerceIn(-1f, 1f)
                        col = if (g > 0) mix(col, Color.rgb(222, 202, 150), g * 0.25f) else mix(col, Color.rgb(150, 124, 76), -g * 0.25f)
                    }
                }
                val m = mott[(j / 4) * mw + i / 4]
                col = if (m < 0.5f) mix(col, Color.rgb(160, 132, 80), (0.5f - m) * 0.55f) else mix(col, Color.rgb(214, 192, 140), (m - 0.5f) * 0.45f)
                col = mix(col, Color.rgb(130, 98, 48), ((1f - inner[idx]) * 1.3f).coerceIn(0f, 0.55f))
                px[idx] = (col and 0xFFFFFF) or ((255 * f).toInt() shl 24)
            } else {
                // the halo: brown sunk into the parchment beside the floor
                val h = (halo[idx] * 1.7f).coerceIn(0f, 0.62f) * f
                if (h > 0.01f) px[idx] = (HALO and 0xFFFFFF) or ((255 * h).toInt() shl 24)
            }
        }
        // the edge: a floor cell beside a gap (not beside the outside of the dungeon)
        val ink = IntArray(n)
        for (j in 0 until ny) for (i in 0 until nx) {
            val idx = j * nx + i
            if (!walk[idx]) continue
            var e = false
            for (dj in -1..1) for (di in -1..1) {
                val ii = i + di; val jj = j + dj
                if (ii !in 0 until nx || jj !in 0 until ny) continue
                val q = jj * nx + ii
                if (!walk[q] && plan.zone[q] != 0) e = true
            }
            if (e) ink[idx] = (EDGE and 0xFFFFFF) or ((215 * fade[idx]).toInt() shl 24)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val gb = Bitmap.createBitmap(px, nx, ny, Bitmap.Config.ARGB_8888)
        c.drawBitmap(gb, null, dst, paint); gb.recycle()
        val ib = Bitmap.createBitmap(ink, nx, ny, Bitmap.Config.ARGB_8888)
        c.drawBitmap(ib, null, dst, paint); ib.recycle()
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

    /** the subzones' names in small capitals, dark brown on a soft yellow glow, the bigger subzones first; one that would overlap is left out */
    private fun labels(c: Canvas, plan: ForeverDungeonPlan.Plan, sx: (Double) -> Float, sy: (Double) -> Float, face: Typeface) {
        val placed = ArrayList<RectF>()
        for (lb in plan.labels) {
            val size = 15f
            val w = smallCapsWidth(lb.name, size, face)
            val x = sx(lb.wy); val y = sy(lb.wx)
            val box = RectF(x - w / 2f - 6f, y - size, x + w / 2f + 6f, y + 6f)
            val r = box.right - W + 50f
            if (r > 0) box.offset(-r, 0f)
            if (box.left < 50f) box.offset(50f - box.left, 0f)
            if (placed.any { RectF.intersects(it, box) }) continue
            placed += box
            smallCaps(c, lb.name, box.centerX(), box.bottom - 6f, size, face)
        }
    }

    private fun smallCapsParts(t: String): List<Pair<String, Boolean>> {
        // runs of (text, big): a word's first letter big, the rest small capitals
        val out = ArrayList<Pair<String, Boolean>>()
        var start = true
        for (ch in t) {
            val big = (start && ch.isLetter()) || ch.isUpperCase() || !ch.isLetter()
            val s = ch.uppercaseChar().toString()
            if (out.isNotEmpty() && out.last().second == big) out[out.size - 1] = out.last().first + s to big else out += s to big
            start = ch == ' '
        }
        return out
    }
    private fun capsPaint(size: Float, face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face; letterSpacing = 0.03f }
    private fun smallCapsWidth(t: String, size: Float, face: Typeface): Float =
        smallCapsParts(t).sumOf { (s, big) -> capsPaint(if (big) size else size * 0.8f, face).measureText(s).toDouble() }.toFloat()
    private fun smallCaps(c: Canvas, t: String, cx: Float, base: Float, size: Float, face: Typeface) {
        val w = smallCapsWidth(t, size, face)
        for (pass in 0..2) {
            var x = cx - w / 2f
            for ((s, big) in smallCapsParts(t)) {
                val p = capsPaint(if (big) size else size * 0.8f, face)
                when (pass) {
                    0 -> { p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.strokeJoin = Paint.Join.ROUND; p.color = Color.argb(150, Color.red(GLOW), Color.green(GLOW), Color.blue(GLOW)); p.maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL) }
                    1 -> { p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.strokeJoin = Paint.Join.ROUND; p.color = Color.argb(120, 255, 236, 160) }
                    else -> p.color = LABEL
                }
                c.drawText(s, x, base, p)
                x += capsPaint(if (big) size else size * 0.8f, face).measureText(s)
            }
        }
    }

    // ---------------------------------------------------------------- the marks, the title

    /** a boss: a pale engraved skull, outlined dark, on a faint dark shadow (the game's maps paint theirs into the floor) */
    fun skull(c: Canvas, x: Float, y: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(90, 60, 38, 10); p.maskFilter = BlurMaskFilter(r * 0.5f, BlurMaskFilter.Blur.NORMAL)
        c.drawCircle(x, y + 1f, r * 1.05f, p); p.maskFilter = null
        val bone = Color.rgb(236, 222, 176)
        val head = Path().apply {
            addOval(RectF(x - r * 0.62f, y - r * 0.78f, x + r * 0.62f, y + r * 0.32f), Path.Direction.CW)
            addRoundRect(RectF(x - r * 0.36f, y, x + r * 0.36f, y + r * 0.66f), r * 0.12f, r * 0.12f, Path.Direction.CW)
        }
        p.color = Color.rgb(70, 46, 14); p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.22f; c.drawPath(head, p)
        p.style = Paint.Style.FILL; p.color = bone; c.drawPath(head, p)
        p.color = Color.rgb(70, 46, 14)
        c.drawOval(RectF(x - r * 0.44f, y - r * 0.3f, x - r * 0.08f, y + r * 0.08f), p)
        c.drawOval(RectF(x + r * 0.08f, y - r * 0.3f, x + r * 0.44f, y + r * 0.08f), p)
        c.drawPath(Path().apply { moveTo(x, y + r * 0.1f); lineTo(x - r * 0.08f, y + r * 0.26f); lineTo(x + r * 0.08f, y + r * 0.26f); close() }, p)
        p.strokeWidth = r * 0.08f; p.style = Paint.Style.STROKE
        for (t in -1..1) c.drawLine(x + t * r * 0.14f, y + r * 0.36f, x + t * r * 0.14f, y + r * 0.6f, p)
    }

    /** the title: widely spaced gold capitals with a dark edge, on a pale scroll plaque whose rolled ends curl down behind it */
    private fun plaque(c: Canvas, title: String, face: Typeface, seed: Long) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; typeface = face; textAlign = Paint.Align.CENTER; letterSpacing = 0.2f }
        val t = title.uppercase()
        val tw = tp.measureText(t)
        val half = max(120f, tw / 2f + 30f)
        val cx = W / 2f; val top = 28f; val bot = 76f
        val rnd = java.util.Random(seed * 11 + 2)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // the scroll's rolled ends, behind
        for (s in listOf(-1f, 1f)) {
            val x0 = cx + s * (half - 6f); val x1 = cx + s * (half + 64f)
            val roll = Path().apply {
                moveTo(x0, top + 14f); cubicTo(cx + s * (half + 30f), top + 4f, x1, top + 10f, x1, top + 26f)
                cubicTo(x1, top + 40f, cx + s * (half + 44f), top + 46f, cx + s * (half + 40f), top + 34f)
                cubicTo(cx + s * (half + 36f), top + 26f, cx + s * (half + 50f), top + 22f, cx + s * (half + 52f), top + 30f)
                lineTo(x0, bot + 4f); close()
            }
            p.shader = LinearGradient(0f, top, 0f, bot + 6f, Color.rgb(176, 136, 70), Color.rgb(110, 78, 30), Shader.TileMode.CLAMP)
            c.drawPath(roll, p); p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = Color.argb(200, 70, 46, 12); c.drawPath(roll, p); p.style = Paint.Style.FILL
        }
        // the plaque: pale tan, its edges a little ragged, a darker rim
        val pl = Path()
        var x = cx - half; pl.moveTo(x, top)
        while (x < cx + half) { pl.lineTo(x, top + (rnd.nextFloat() - 0.5f) * 3f); x += 12f }
        pl.lineTo(cx + half, top); pl.lineTo(cx + half + (rnd.nextFloat() - 0.5f) * 3f, bot)
        x = cx + half
        while (x > cx - half) { pl.lineTo(x, bot + (rnd.nextFloat() - 0.5f) * 3f); x -= 12f }
        pl.lineTo(cx - half, bot); pl.close()
        p.color = Color.argb(110, 40, 24, 4); p.maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
        c.save(); c.translate(0f, 4f); c.drawPath(pl, p); c.restore(); p.maskFilter = null
        p.shader = LinearGradient(0f, top, 0f, bot, intArrayOf(Color.rgb(212, 182, 122), Color.rgb(196, 164, 104), Color.rgb(168, 134, 76)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(pl, p); p.shader = null
        // its grain
        c.save(); c.clipPath(pl)
        repeat(26) {
            val gx = cx - half + rnd.nextFloat() * half * 2; val gy = top + rnd.nextFloat() * (bot - top); val gr = 6f + rnd.nextFloat() * 18f
            p.shader = RadialGradient(gx, gy, gr, Color.argb(36, 120, 86, 34), Color.argb(0, 120, 86, 34), Shader.TileMode.CLAMP)
            c.drawCircle(gx, gy, gr, p)
        }
        p.shader = null; c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = Color.argb(210, 96, 66, 22); c.drawPath(pl, p); p.style = Paint.Style.FILL
        // the name
        val base = (top + bot) / 2f - (tp.ascent() + tp.descent()) / 2f
        tp.color = Color.argb(150, 40, 22, 2); c.drawText(t, cx + 1.5f, base + 2f, tp)
        tp.style = Paint.Style.STROKE; tp.strokeWidth = 3f; tp.strokeJoin = Paint.Join.ROUND; tp.color = Color.rgb(70, 40, 6); c.drawText(t, cx, base, tp)
        tp.style = Paint.Style.FILL
        tp.shader = LinearGradient(0f, base + tp.ascent(), 0f, base, intArrayOf(Color.rgb(255, 226, 120), GOLD, GOLD_DEEP), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawText(t, cx, base, tp)
    }

}
