package com.jrees.wowcompanion

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A FOREVER DUNGEON'S FLOOR, FROM ITS OWN GEOMETRY (feat/forever-dungeon-art; the user, 2026-12-09: "work on our versions of those
 * maps" - our own maps for Forever's new dungeons, which the game has no dungeon map for). Forever's dungeons are instanced terrain
 * maps (Ruins of Lordaeron, City of Dalaran): ADT tiles with the town's buildings placed on them. Everything here is read from the
 * player's own game files on the device (the map's root ADTs and obj0 ADTs, the placed WMOs' roots and groups) and kept in the app's
 * own storage; nothing game-derived ships.
 *
 * The plan is a grid of [Plan.cell] yard cells over the dungeon's PLAYABLE ground: the 33 yd chunks the map gives an area id (the
 * chunks outside the instance carry none), each cell one [Kind]: the terrain where it is walkable (its slope under [STEEP_DEG], no
 * hole), the placed buildings' floors (their groups' collision floors, the one nearest the ground there: a street, a room), water,
 * or steep ground. The buildings' walls are kept apart ([Plan.wall]): the wall triangles standing on the floor drawn there. Each
 * subzone of the map gets its name placed on its own ground ([Plan.labels]). Pure: bytes in, a plan out; the art is [ForeverDungeonArt].
 */
object ForeverDungeonPlan {
    /**
     * one ADT tile of the map: its column and row (the WDT's MAID), the root ADT's bytes and its obj0 ADT's (the WMO placements);
     * [tex] its baked ground texture (the WDT MAID's 6th id: the terrain's texture layers blended into one BLP), for the paths
     */
    class Tile(val col: Int, val row: Int, val root: ByteArray, val obj0: ByteArray?, val tex: ByteArray? = null)

    /** what a cell is */
    object Kind {
        const val OUT: Byte = 0          // outside the dungeon (no area id), or nothing read
        const val GROUND: Byte = 1       // walkable terrain
        const val ROOM: Byte = 2         // a building's interior floor
        const val WATER: Byte = 3
        const val STEEP: Byte = 4        // inside the dungeon, but no one walks there (a cliff, a hole, rock)
        const val PAVED: Byte = 5        // a building's outdoor floor (a street, a square, a rampart, a bridge)
        fun walkable(k: Byte) = k == GROUND || k == ROOM || k == WATER || k == PAVED
    }

    /** a subzone's name and where to write it (world yards) */
    class Label(val name: String, val wx: Double, val wy: Double, val area: Int, val cells: Int)

    /**
     * the plan: cell (i, j) (i east, j south, from the top-left corner [t] / [l] in world yards: x north, y west) at index j * nx + i.
     * [z] its surface height (NaN unknown), [zone] its area id, [wall] whether a wall stands there.
     */
    class Plan(val t: Double, val l: Double, val cell: Double, val nx: Int, val ny: Int, val kind: ByteArray, val z: FloatArray,
               val zone: IntArray, val wall: BooleanArray, val labels: List<Label>, val zoneId: Int,
               /** a built floor standing well above the ground (a rampart's walk, a tower's top): [RAISED_YD] */
               val raised: BooleanArray = BooleanArray(nx * ny),
               /** open ground the terrain's own texture paves (a cobbled or dirt path): [pathShare] */
               val path: BooleanArray = BooleanArray(nx * ny)) {
        fun wx(j: Int) = t - (j + 0.5) * cell
        fun wy(i: Int) = l - (i + 0.5) * cell
        /** world (x, y) as fractional cell (i, j) */
        fun ci(wy: Double) = (l - wy) / cell
        fun cj(wx: Double) = (t - wx) / cell
        fun count(k: Byte) = kind.count { it == k }
    }

    const val CELL_YD = 0.5
    const val STEEP_DEG = 50.0
    const val PAD_YD = 10.0
    /** the plan is never wider or taller than this many cells (a big map is read coarser) */
    const val MAX_CELLS = 2400
    private const val V = 128                                   // a tile's outer heights a side
    private const val ADT = MapHarvest.ADT_YD
    private const val S = ADT / V                               // yards between two outer heights
    private const val CHUNK = ADT / 16

    /**
     * the plan of a dungeon map from its [tiles]; [read] a placed WMO's file (its root, then its groups) by fileDataID; [areas] the
     * game's AreaTable (its names and parents, read on the device). Null when no chunk of the tiles carries an area id.
     */
    fun build(tiles: List<Tile>, read: (Int) -> ByteArray?, areas: Map<Int, PlaceNames.Area>, cellYd: Double = CELL_YD): Plan? {
        // the chunks' area ids, by global chunk (column, row)
        val chunkArea = HashMap<Long, Int>()
        for (t in tiles) for ((ch, a) in PlaceNames.chunkAreas(t.root)) {
            if (a == 0) continue
            chunkArea[key(t.col * 16 + ch % 16, t.row * 16 + ch / 16)] = a
        }
        if (chunkArea.isEmpty()) return null
        val gxs = chunkArea.keys.map { (it shr 32).toInt() }; val gys = chunkArea.keys.map { (it and 0xFFFFFFFFL).toInt() }
        // the bounds: the area's chunks and a little around them
        val top = 32 * ADT - gys.min() * CHUNK + PAD_YD; val bottom = 32 * ADT - (gys.max() + 1) * CHUNK - PAD_YD
        val left = 32 * ADT - gxs.min() * CHUNK + PAD_YD; val right = 32 * ADT - (gxs.max() + 1) * CHUNK - PAD_YD
        val cell = max(cellYd, max(top - bottom, left - right) / MAX_CELLS)
        val nx = ceil((left - right) / cell).toInt(); val ny = ceil((top - bottom) / cell).toInt()

        // the terrain: heights, holes and water per tile
        val heights = HashMap<Long, FloatArray>(); val holes = HashMap<Long, BooleanArray>(); val water = HashMap<Long, FloatArray>()
        for (t in tiles) {
            val k = key(t.col, t.row)
            Terrain.tile(t.root)?.let { heights[k] = it.h }
            Terrain.holes(t.root)?.let { holes[k] = it }
            Terrain.water(t.root, Terrain.lethal)?.let { water[k] = it }
        }
        fun vertex(gr: Int, gc: Int): Float {
            val h = heights[key(Math.floorDiv(gc, V), Math.floorDiv(gr, V))] ?: return Float.NaN
            return h[Math.floorMod(gr, V) * V + Math.floorMod(gc, V)]
        }
        fun ground(wx: Double, wy: Double): Float {
            val fr = (32 * ADT - wx) / S; val fc = (32 * ADT - wy) / S
            val r0 = floor(fr).toInt(); val c0 = floor(fc).toInt(); val a = (fr - r0).toFloat(); val b = (fc - c0).toFloat()
            val h00 = vertex(r0, c0); val h01 = vertex(r0, c0 + 1); val h10 = vertex(r0 + 1, c0); val h11 = vertex(r0 + 1, c0 + 1)
            if (h00.isNaN()) return Float.NaN
            fun or(v: Float) = if (v.isNaN()) h00 else v
            return (h00 * (1 - a) * (1 - b) + or(h01) * (1 - a) * b + or(h10) * a * (1 - b) + or(h11) * a * b)
        }
        fun slopeDeg(wx: Double, wy: Double): Double {
            val fr = floor((32 * ADT - wx) / S).toInt(); val fc = floor((32 * ADT - wy) / S).toInt()
            val h00 = vertex(fr, fc); val h01 = vertex(fr, fc + 1); val h10 = vertex(fr + 1, fc); val h11 = vertex(fr + 1, fc + 1)
            if (h00.isNaN() || h01.isNaN() || h10.isNaN() || h11.isNaN()) return 0.0
            val dx = ((h01 - h00) + (h11 - h10)) / 2.0 / S; val dy = ((h10 - h00) + (h11 - h01)) / 2.0 / S
            return Math.toDegrees(Math.atan(sqrt(dx * dx + dy * dy)))
        }
        fun cellOf(m: Map<Long, *>, wx: Double, wy: Double): Pair<Long, Int>? {
            val fr = (32 * ADT - wx) / S; val fc = (32 * ADT - wy) / S
            val gr = floor(fr).toInt(); val gc = floor(fc).toInt()
            val k = key(Math.floorDiv(gc, V), Math.floorDiv(gr, V))
            return if (m.containsKey(k)) k to (Math.floorMod(gr, V) * V + Math.floorMod(gc, V)) else null
        }

        val n = nx * ny
        val kind = ByteArray(n); val z = FloatArray(n) { Float.NaN }; val zone = IntArray(n); val terrain = FloatArray(n) { Float.NaN }
        val floorZ = FloatArray(n) { Float.NaN }; val floorIn = BooleanArray(n); val raised = BooleanArray(n); val path = BooleanArray(n)
        val liquidZ = FloatArray(n) { Float.NaN }      // the buildings' own water (fountains, canals): its surface, highest
        for (j in 0 until ny) for (i in 0 until nx) {
            val wx = top - (j + 0.5) * cell; val wy = left - (i + 0.5) * cell
            val gx = floor((32 * ADT - wy) / CHUNK).toInt(); val gy = floor((32 * ADT - wx) / CHUNK).toInt()
            zone[j * nx + i] = chunkArea[key(gx, gy)] ?: 0
            terrain[j * nx + i] = ground(wx, wy)
        }

        // the paths: where the tile's baked ground texture shows path (cobble, dirt) rather than grass ([pathShare])
        val pathOf = HashMap<Long, Pair<Int, FloatArray>>()
        for (tl in tiles) { val im = tl.tex?.let { Blp.decode(it) } ?: continue; if (im.w == im.h) pathOf[key(tl.col, tl.row)] = im.w to pathShare(im) }
        val onPath = BooleanArray(n)
        if (pathOf.isNotEmpty()) for (j in 0 until ny) for (i in 0 until nx) {
            val wx = top - (j + 0.5) * cell; val wy = left - (i + 0.5) * cell
            val fc = (32 * ADT - wy) / ADT; val fr = (32 * ADT - wx) / ADT
            val (w, d) = pathOf[key(floor(fc).toInt(), floor(fr).toInt())] ?: continue
            val px = ((fc - floor(fc)) * w).toInt().coerceIn(0, w - 1); val py = ((fr - floor(fr)) * w).toInt().coerceIn(0, w - 1)
            onPath[j * nx + i] = d[py * w + px] >= PATH_SHARE
        }

        // the placed buildings' floors (the one nearest the terrain in each cell)
        val seen = HashSet<Int>()
        val placed = ArrayList<Pair<WorldBuildings.Placement, ByteArray>>()
        for (t in tiles) for (p in t.obj0?.let { WorldBuildings.placements(it, tilted = true) } ?: emptyList()) {
            if (!seen.add(p.uid)) continue
            val root = read(p.fid) ?: continue
            placed += p to root
        }
        class Wall(val tri: DoubleArray)                       // x0 y0 z0 x1 y1 z1 x2 y2 z2 (world)
        val walls = ArrayList<Wall>()
        for ((p, root) in placed) {
            val gs = WorldBuildings.groups(root); val files = WorldBuildings.groupFiles(root)
            if (gs.isEmpty() || files.size < gs.size) continue
            for ((k, g) in gs.withIndex()) {
                val bytes = files[k].takeIf { it != 0 }?.let(read) ?: continue
                val (fl, wl) = groupTris(bytes)
                val lq = groupLiquid(bytes)
                for (q in 0 until lq.size / 9) {
                    val w = DoubleArray(9)
                    for (c in 0..2) { val v = p.world(lq[q * 9 + c * 3].toDouble(), lq[q * 9 + c * 3 + 1].toDouble(), lq[q * 9 + c * 3 + 2].toDouble()); w[c * 3] = v[0]; w[c * 3 + 1] = v[1]; w[c * 3 + 2] = v[2] }
                    fillTri(w, top, left, cell, nx, ny) { idx, zz -> if (liquidZ[idx].isNaN() || zz > liquidZ[idx]) liquidZ[idx] = zz.toFloat() }
                }
                for (q in 0 until fl.size / 9) {
                    val w = DoubleArray(9)
                    for (c in 0..2) { val v = p.world(fl[q * 9 + c * 3].toDouble(), fl[q * 9 + c * 3 + 1].toDouble(), fl[q * 9 + c * 3 + 2].toDouble()); w[c * 3] = v[0]; w[c * 3 + 1] = v[1]; w[c * 3 + 2] = v[2] }
                    fillTri(w, top, left, cell, nx, ny) { idx, zz ->
                        val ref = terrain[idx].toDouble(); val cur = floorZ[idx].toDouble()
                        val better = when {
                            cur.isNaN() -> true
                            ref.isNaN() -> zz < cur
                            else -> abs(zz - ref) < abs(cur - ref) - 0.01
                        }
                        if (better) { floorZ[idx] = zz.toFloat(); floorIn[idx] = g.interior && !g.exterior }
                    }
                }
                for (q in 0 until wl.size / 9) {
                    val w = DoubleArray(9)
                    for (c in 0..2) { val v = p.world(wl[q * 9 + c * 3].toDouble(), wl[q * 9 + c * 3 + 1].toDouble(), wl[q * 9 + c * 3 + 2].toDouble()); w[c * 3] = v[0]; w[c * 3 + 1] = v[1]; w[c * 3 + 2] = v[2] }
                    if (w[0] > top + 5 && w[3] > top + 5 && w[6] > top + 5) continue
                    walls += Wall(w)
                }
            }
        }

        // each cell's kind and surface
        for (j in 0 until ny) for (i in 0 until nx) {
            val idx = j * nx + i
            if (zone[idx] == 0) continue
            val wx = top - (j + 0.5) * cell; val wy = left - (i + 0.5) * cell
            val tz = terrain[idx]; val fz = floorZ[idx]
            val hole = cellOf(holes, wx, wy)?.let { (k, c) -> holes[k]!![c] } ?: false
            val wet = cellOf(water, wx, wy)?.let { (k, c) -> water[k]!![c] } ?: Float.NaN
            val built = !fz.isNaN() && (tz.isNaN() || hole || fz >= tz - BURIED_YD)
            val lz = liquidZ[idx]
            val under = if (built) fz else tz
            when {
                !lz.isNaN() && !under.isNaN() && lz > under + LIQUID_YD && lz < under + 6 -> { kind[idx] = Kind.WATER; z[idx] = lz }
                built -> { kind[idx] = if (floorIn[idx]) Kind.ROOM else Kind.PAVED; z[idx] = fz; if (!tz.isNaN() && fz > tz + RAISED_YD) raised[idx] = true }
                tz.isNaN() || hole -> kind[idx] = Kind.STEEP
                !wet.isNaN() && wet > tz + WADE_YD -> { kind[idx] = Kind.WATER; z[idx] = wet }
                slopeDeg(wx, wy) >= STEEP_DEG -> { kind[idx] = Kind.STEEP; z[idx] = tz }
                else -> { kind[idx] = Kind.GROUND; z[idx] = tz; path[idx] = onPath[idx] }
            }
        }

        // the walls standing on the floor drawn there: their footprint's edges, where the wall spans that floor's head height
        val wall = BooleanArray(n)
        for (wl in walls) {
            val t = wl.tri
            val zlo = minOf(t[2], t[5], t[8]); val zhi = maxOf(t[2], t[5], t[8])
            for ((a, b) in listOf(0 to 1, 1 to 2, 2 to 0)) {
                val x0 = t[a * 3]; val y0 = t[a * 3 + 1]; val x1 = t[b * 3]; val y1 = t[b * 3 + 1]
                val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
                val steps = max(1, ceil(len / (cell * 0.5)).toInt())
                for (s in 0..steps) {
                    val f = s.toDouble() / steps
                    val i = floor((left - (y0 + (y1 - y0) * f)) / cell).toInt(); val j = floor((top - (x0 + (x1 - x0) * f)) / cell).toInt()
                    if (i !in 0 until nx || j !in 0 until ny) continue
                    val idx = j * nx + i
                    val sz = z[idx].takeIf { !it.isNaN() } ?: terrain[idx]
                    if (sz.isNaN() || zone[idx] == 0) continue
                    // a wall of this floor: it reaches from about the floor to above a head
                    if (zlo <= sz + WALL_FOOT_YD && zhi >= sz + WALL_HEAD_YD) wall[idx] = true
                }
            }
        }

        // the subzones' names, each over its own ground (its walkable cells' middle, moved onto the nearest of them)
        val labels = ArrayList<Label>()
        val sums = HashMap<Int, DoubleArray>()
        for (j in 0 until ny) for (i in 0 until nx) {
            val idx = j * nx + i; val a = zone[idx]
            if (a == 0 || !Kind.walkable(kind[idx])) continue
            val s = sums.getOrPut(a) { DoubleArray(3) }; s[0] += i.toDouble(); s[1] += j.toDouble(); s[2] += 1.0
        }
        val main = sums.keys.firstOrNull { areas[it]?.parent == 0 } ?: sums.keys.firstNotNullOfOrNull { areas[it]?.parent } ?: 0
        for ((a, s) in sums) {
            val ar = areas[a] ?: continue
            if (ar.parent == 0 || ar.name.isEmpty() || s[2] < MIN_LABEL_CELLS / (cell * cell)) continue
            val ci = s[0] / s[2]; val cj = s[1] / s[2]
            var best = -1; var bd = Double.MAX_VALUE
            for (j in 0 until ny step 2) for (i in 0 until nx step 2) {
                val idx = j * nx + i
                if (zone[idx] != a || !Kind.walkable(kind[idx])) continue
                val d = (i - ci) * (i - ci) + (j - cj) * (j - cj)
                if (d < bd) { bd = d; best = idx }
            }
            if (best < 0) continue
            labels += Label(ar.name, top - (best / nx + 0.5) * cell, left - (best % nx + 0.5) * cell, a, s[2].toInt())
        }
        labels.sortByDescending { it.cells }
        return Plan(top, left, cell, nx, ny, kind, z, zone, wall, labels, main, raised, path)
    }

    /** a floor this far under the terrain is a cellar under the ground drawn, not the ground's floor */
    const val BURIED_YD = 3.0f
    const val WADE_YD = 0.35f
    const val RAISED_YD = 2.5f
    const val WALL_FOOT_YD = 1.0
    const val WALL_HEAD_YD = 2.5
    const val MIN_LABEL_CELLS = 120.0

    private fun key(a: Int, b: Int) = (a.toLong() shl 32) or (b.toLong() and 0xFFFFFFFFL)

    /** the world triangle [w] (x y z three times) over the grid: [hit] each cell whose middle lies in it, with the height there */
    private inline fun fillTri(w: DoubleArray, top: Double, left: Double, cell: Double, nx: Int, ny: Int, hit: (Int, Double) -> Unit) {
        // grid space: u = (left - y) / cell, v = (top - x) / cell
        val u0 = (left - w[1]) / cell; val v0 = (top - w[0]) / cell
        val u1 = (left - w[4]) / cell; val v1 = (top - w[3]) / cell
        val u2 = (left - w[7]) / cell; val v2 = (top - w[6]) / cell
        val i0 = max(0, floor(min(u0, min(u1, u2)) - 0.5).toInt()); val i1 = min(nx - 1, ceil(max(u0, max(u1, u2)) - 0.5).toInt())
        val j0 = max(0, floor(min(v0, min(v1, v2)) - 0.5).toInt()); val j1 = min(ny - 1, ceil(max(v0, max(v1, v2)) - 0.5).toInt())
        if (i0 > i1 || j0 > j1) return
        val d = (v1 - v2) * (u0 - u2) + (u2 - u1) * (v0 - v2)
        if (abs(d) < 1e-12) return
        for (j in j0..j1) for (i in i0..i1) {
            val pu = i + 0.5; val pv = j + 0.5
            val a = ((v1 - v2) * (pu - u2) + (u2 - u1) * (pv - v2)) / d
            val b = ((v2 - v0) * (pu - u2) + (u0 - u2) * (pv - v2)) / d
            val c = 1 - a - b
            if (a < -1e-9 || b < -1e-9 || c < -1e-9) continue
            hit(j * nx + i, a * w[2] + b * w[5] + c * w[8])
        }
    }

    /**
     * a WMO group's collision triangles in its model frame (9 floats each), split into floors (no steeper than [Caves.FLOOR_DEG]) and
     * walls (steeper than [WALL_DEG]); the rule of [Caves]: a collision face, or a rendered one that is not detail
     */
    fun groupTris(group: ByteArray): Pair<FloatArray, FloatArray> {
        var o = 0
        while (o + 8 <= group.size) {
            val n = Db2.le32(group, o + 4); if (n < 0 || o + 8 + n > group.size) break
            if (tag(group, o) == "MOGP") return trisIn(group, o + 8 + 0x44, o + 8 + n)
            o += 8 + n
        }
        return FloatArray(0) to FloatArray(0)
    }
    const val WALL_DEG = 70.0
    /** a pixel of the baked ground is path when this share of the pixels about it are path-coloured ([pathShare]) */
    const val PATH_SHARE = 0.3f

    /**
     * each pixel of a tile's baked ground [im]: the share of the pixels within about 3 of it (at 512 a tile) that are path-coloured -
     * cobble or packed dirt: grey to grey-brown, blue about two thirds of green or more, red no more than green (so not the purple and
     * pink flowers), not dark. The grasses are yellow-green, their blue well under that. The cobble's checker needs the share, not the pixel.
     */
    fun pathShare(im: Blp.Image): FloatArray {
        val w = im.w; val h = im.h
        val p = FloatArray(w * h) { k ->
            val c = im.argb[k]; val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            if (g >= 70 && b * 100 >= g * 68 && r <= g + 8) 1f else 0f
        }
        val rad = max(1, w / 170)
        val t = FloatArray(w * h); val o = FloatArray(w * h); val d = (2 * rad + 1).toFloat()
        for (y in 0 until h) { var s = 0f; for (x in -rad..rad) s += p[y * w + x.coerceIn(0, w - 1)]
            for (x in 0 until w) { t[y * w + x] = s / d; s += p[y * w + (x + rad + 1).coerceIn(0, w - 1)] - p[y * w + (x - rad).coerceIn(0, w - 1)] } }
        for (x in 0 until w) { var s = 0f; for (y in -rad..rad) s += t[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) { o[y * w + x] = s / d; s += t[(y + rad + 1).coerceIn(0, h - 1) * w + x] - t[(y - rad).coerceIn(0, h - 1) * w + x] } }
        return o
    }
    /** a building's water shows where its surface stands this far above the floor under it */
    const val LIQUID_YD = 0.15

    /**
     * a WMO group's liquid (MLIQ) as triangles in the group's own space: two per wet tile (a tile's low nibble 0x0F = none); the
     * tiles are [LIQ_UNIT] yards, laid from the header's corner, each vertex carrying its own height
     */
    fun groupLiquid(group: ByteArray): FloatArray {
        var o = 0
        while (o + 8 <= group.size) {
            val n = Db2.le32(group, o + 4); if (n < 0 || o + 8 + n > group.size) break
            if (tag(group, o) == "MOGP") {
                var q = o + 8 + 0x44; val end = o + 8 + n
                while (q + 8 <= end) {
                    val m = Db2.le32(group, q + 4); if (m < 0 || q + 8 + m > end) break
                    if (tag(group, q) == "MLIQ" && m >= 0x1E) return liquidIn(group, q + 8, m)
                    q += 8 + m
                }
                return FloatArray(0)
            }
            o += 8 + n
        }
        return FloatArray(0)
    }
    const val LIQ_UNIT = 4.1666625f

    private fun liquidIn(b: ByteArray, at: Int, size: Int): FloatArray {
        fun f(o: Int) = java.lang.Float.intBitsToFloat(Db2.le32(b, o))
        val xv = Db2.le32(b, at); val yv = Db2.le32(b, at + 4); val xt = Db2.le32(b, at + 8); val yt = Db2.le32(b, at + 12)
        if (xv <= 0 || yv <= 0 || xt <= 0 || yt <= 0 || xv > 4096 || yv > 4096) return FloatArray(0)
        val cx = f(at + 16); val cy = f(at + 20)
        val verts = at + 0x1E; val tiles = verts + xv * yv * 8
        if (tiles + xt * yt > at + size) return FloatArray(0)
        fun h(i: Int, j: Int) = f(verts + (j * xv + i) * 8 + 4)
        val out = ArrayList<Float>()
        for (j in 0 until yt) for (i in 0 until xt) {
            if (b[tiles + j * xt + i].toInt() and 0x0F == 0x0F) continue
            if (i + 1 >= xv || j + 1 >= yv) continue
            val x0 = cx + i * LIQ_UNIT; val y0 = cy + j * LIQ_UNIT; val x1 = x0 + LIQ_UNIT; val y1 = y0 + LIQ_UNIT
            out.addAll(listOf(x0, y0, h(i, j), x1, y0, h(i + 1, j), x1, y1, h(i + 1, j + 1)))
            out.addAll(listOf(x0, y0, h(i, j), x1, y1, h(i + 1, j + 1), x0, y1, h(i, j + 1)))
        }
        return out.toFloatArray()
    }

    private fun trisIn(b: ByteArray, from: Int, end: Int): Pair<FloatArray, FloatArray> {
        var mopy = -1; var nPoly = 0; var stride = 2; var movi = -1; var nIdx = 0; var movt = -1; var nVert = 0
        var o = from
        while (o + 8 <= end) {
            val n = Db2.le32(b, o + 4); if (n < 0 || o + 8 + n > end) break
            when (tag(b, o)) {
                "MOPY" -> { mopy = o + 8; nPoly = n / 2; stride = 2 }
                "MPY2" -> { mopy = o + 8; nPoly = n / 4; stride = 4 }
                "MOVI" -> { movi = o + 8; nIdx = n / 2 }
                "MOVT" -> { movt = o + 8; nVert = n / 12 }
            }
            o += 8 + n
        }
        if (mopy < 0 || movi < 0 || movt < 0) return FloatArray(0) to FloatArray(0)
        val minUp = Math.cos(Math.toRadians(Caves.FLOOR_DEG)); val maxUp = Math.cos(Math.toRadians(WALL_DEG))
        val floors = ArrayList<Float>(); val walls = ArrayList<Float>()
        fun v(i: Int, c: Int) = java.lang.Float.intBitsToFloat(Db2.le32(b, movt + i * 12 + c * 4))
        for (t in 0 until minOf(nPoly, nIdx / 3)) {
            val fl = b[mopy + t * stride].toInt() and 0xFF
            val render = fl and 0x20 != 0 && fl and 0x04 == 0
            if (fl and 0x08 == 0 && !render) continue
            val ix = IntArray(3) { (b[movi + (t * 3 + it) * 2].toInt() and 0xFF) or ((b[movi + (t * 3 + it) * 2 + 1].toInt() and 0xFF) shl 8) }
            if (ix.any { it >= nVert }) continue
            val ax = v(ix[1], 0) - v(ix[0], 0); val ay = v(ix[1], 1) - v(ix[0], 1); val az = v(ix[1], 2) - v(ix[0], 2)
            val bx = v(ix[2], 0) - v(ix[0], 0); val by = v(ix[2], 1) - v(ix[0], 1); val bz = v(ix[2], 2) - v(ix[0], 2)
            val nx = ay * bz - az * by; val ny = az * bx - ax * bz; val nz = ax * by - ay * bx
            val len = sqrt((nx * nx + ny * ny + nz * nz).toDouble()); if (len < 1e-9) continue
            val up = abs(nz) / len
            val into = when { up >= minUp -> floors; up <= maxUp -> walls; else -> null } ?: continue
            for (k in ix) for (c in 0..2) into.add(v(k, c))
        }
        return floors.toFloatArray() to walls.toFloatArray()
    }

    private fun tag(b: ByteArray, o: Int) = String(charArrayOf(b[o + 3].toInt().toChar(), b[o + 2].toInt().toChar(), b[o + 1].toInt().toChar(), b[o].toInt().toChar()))
}
