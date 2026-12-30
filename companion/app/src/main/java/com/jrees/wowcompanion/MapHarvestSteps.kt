package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * MAP'S ART HARVEST STEPS (the user 2026-10-09, phase 1; [ArtHarvest]'s contract, Hub's): what the Map room and Home's map draw, built
 * on the device from the user's own game files into the app's private art folder, in the layout the PC chain wrote (the readers are
 * unchanged). The plans are [MapHarvest]'s (pure, tested off-device); this file reads, decodes, draws and writes.
 *   [WORLD_MAP]  "worldmap", before Play: worldmap/<uiMapID>/{base.webp, ov_<id>.webp, index.json}, worldmap/hl/<fid>.webp, manifest
 *   [POI_ICONS]  "poiicons", before Play: ui/poi_icons.png (the map's service icons, one 64 px cell each)
 *   [MINIMAP]    "minimap", in the background, nearest zone first: minimap/<continent>/<col>_<row>.webp + minimap/index.json
 * Our recipes (assets/harvest): worldmap.json (each map's world rect), poiicons.json (the strip's cells).
 */
object MapHarvestSteps {

    /**
     * Where the player is, for the minimap step's nearest-first order: (uiMapID, world X north, world Y west), from the last map / pos
     * document (Hub passes it). Null = continents in id order.
     */
    @Volatile var near: Triple<Int, Double, Double>? = null

    // 1.0.17 (the user's pick "Core only, rest in game": the maps build in the background, the player's zone first): the last place is
    // kept across a restart, so a build that starts before the game is up already knows where to begin
    private const val NEAR_PREFS = "dsf_art_near"
    /** the minimap's tiles per batch of missing-file fetches */
    const val PREFETCH_TILES = 60
    @Volatile private var nearSavedAt = 0L
    fun noteNear(ctx: android.content.Context, t: Triple<Int, Double, Double>) {
        near = t
        val now = System.currentTimeMillis()
        if (now - nearSavedAt < 60_000L) return
        nearSavedAt = now
        ctx.getSharedPreferences(NEAR_PREFS, android.content.Context.MODE_PRIVATE).edit().putString("near", "${t.first},${t.second},${t.third}").apply()
    }
    fun loadNear(ctx: android.content.Context) {
        if (near != null) return
        val s = ctx.getSharedPreferences(NEAR_PREFS, android.content.Context.MODE_PRIVATE).getString("near", null) ?: return
        val p = s.split(',')
        if (p.size == 3) runCatching { near = Triple(p[0].toInt(), p[1].toDouble(), p[2].toDouble()) }
    }

    /** the worldmap recipe's map rects (zones and continents; the terrain step keeps the zone-sized ones) */
    fun zoneRects(job: ArtHarvest.Job): Map<Int, MapHarvest.Rect> = rects(job)

    /** the continent map [uiMap] lies on, from the same recipe, read once (issue 778: [MapAsks]); null = none (a dungeon) */
    fun continentOf(ctx: android.content.Context, uiMap: Int): Int? = (contOf ?: runCatching {
        rects(ctx.assets.open("harvest/worldmap.json").use { JSONObject(it.readBytes().toString(Charsets.UTF_8)) }).mapValues { it.value.c }
    }.getOrElse { emptyMap() }.also { contOf = it })[uiMap]
    @Volatile private var contOf: Map<Int, Int>? = null

    private fun rects(job: ArtHarvest.Job): Map<Int, MapHarvest.Rect> = rects(job.recipe("worldmap"))

    private fun rects(recipe: JSONObject): Map<Int, MapHarvest.Rect> {
        val out = LinkedHashMap<Int, MapHarvest.Rect>()
        val o = recipe.optJSONObject("rects") ?: return out
        for (k in o.keys()) {
            val a = o.optJSONArray(k) ?: continue
            if (a.length() < 5) continue
            out[k.toIntOrNull() ?: continue] = MapHarvest.Rect(a.optInt(0), a.optDouble(1), a.optDouble(2), a.optDouble(3), a.optDouble(4))
        }
        return out
    }

    private fun Bitmap.lossless(): ByteArray = ByteArrayOutputStream().also { s ->
        @Suppress("DEPRECATION")
        val fmt = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP
        compress(fmt, 100, s)
    }.toByteArray()

    /** tiles at (col * [tile], row * [tile]) on one canvas, cropped to [w] x [h]; null when not one tile could be read. Memory relief 2
     *  (the user's picks, 2026-11-14: "lets go of the game files within one file ... and frees its buffers"): [check] before each tile's
     *  read (Job.checkpoint: it may stop the run); a stop frees the picture made so far at once (its pixels are native). 1616: the
     *  dungeon maps' step ([DungeonMapStep]) stitches its floors with it too */
    internal fun stitch(game: GameFiles, tiles: List<MapHarvest.Tile>, tile: Int, w: Int, h: Int, check: () -> Unit = {}): Bitmap? {
        val cols = (w + tile - 1) / tile; val rows = (h + tile - 1) / tile
        val canvas = Bitmap.createBitmap(maxOf(1, cols * tile), maxOf(1, rows * tile), Bitmap.Config.ARGB_8888)
        val cv = Canvas(canvas)
        var got = 0
        try {
            for (t in tiles) {
                check()
                val b = game.blp(t.fid) ?: continue
                cv.drawBitmap(b, (t.col * tile).toFloat(), (t.row * tile).toFloat(), null)
                b.recycle(); got++
            }
        } catch (e: Throwable) { canvas.recycle(); throw e }
        if (got == 0) { canvas.recycle(); return null }
        if (canvas.width == w && canvas.height == h) return canvas
        val out = Bitmap.createBitmap(canvas, 0, 0, minOf(w, canvas.width), minOf(h, canvas.height))
        if (out !== canvas) canvas.recycle()
        return out
    }

    // ---------------------------------------------------------------------------------------------- the world map set

    val WORLD_MAP = object : ArtHarvest.Step {
        override val id = "worldmap"
        override val version = 1
        override val beforePlay = false        // 1.0.17: the background (the user's pick "Core only, rest in game")
        override val weight = 700                       // ~60 maps, ~600 overlays, ~45 highlights
        override fun run(job: ArtHarvest.Job) {
            val g = job.game
            fun t(fid: Int) = g.db2(fid) ?: error("table $fid unreadable")
            val art = t(MapHarvest.DB_UIMAP_ART)
            val maps = MapHarvest.worldMaps(t(MapHarvest.DB_UIMAP).rows(setOf(0)), t(MapHarvest.DB_UIMAP_X_ART).rows(), art.rows(),
                art.copies(), t(MapHarvest.DB_ART_STYLE_LAYER).rows(), t(MapHarvest.DB_ART_TILE).rows(),
                t(MapHarvest.DB_OVERLAY).rows(), t(MapHarvest.DB_OVERLAY_TILE).rows())
            check(maps.isNotEmpty()) { "no map art in the tables" }
            val rects = rects(job)
            val manifest = JSONObject()
            val hlDone = HashSet<Int>()
            for ((i, m) in maps.withIndex()) {
                val dir = "worldmap/${m.uiMap}"
                // a map finished before a restart (this build): its manifest line from its own index, nothing made again
                if (job.finished("map ${m.uiMap}")) {
                    val done = runCatching { JSONObject(job.file("$dir/index.json").readText()) }.getOrNull()
                    if (done != null) {
                        if (done.has("hl")) hlDone.add(done.optInt("hl"))
                        manifest.put(m.uiMap.toString(), JSONObject().put("name", m.name).put("mapType", m.type).put("parent", m.parent)
                            .put("overlays", done.optJSONArray("overlays")?.length() ?: 0))
                        continue
                    }
                }
                job.progress(i, maps.size, m.name)
                // its game files fetched together, several at a time, when many are missing (after a game update; issue #10 / #11)
                val fids = m.tiles.map { it.fid } + m.overlays.flatMap { o -> o.tiles.map { it.fid } } + listOfNotNull(m.hl.takeIf { it != 0 })
                g.prefetch(fids, letGo = { job.letGoAsked() }) { d, n -> job.progress(i, maps.size, "${m.name}: game files $d of $n") }
                // issues #243 #262 #263 #264: the maps now run first in the background, so a Play press usually meets this step: a yield
                // point before each picture's reads (#207's rule), so the game files let go within one picture; a map paused part-way
                // is made again on the next pass (its resume mark comes only once it is whole)
                job.yieldPoint(i, maps.size, m.name)
                // memory relief 2: and before each of its tiles (a continent's base is dozens of them)
                stitch(g, m.tiles, m.tile, m.w, m.h) { job.checkpoint() }?.let { job.writeWebp("$dir/base.webp", it, 88); it.recycle() }
                val ovs = JSONArray()
                for (o in m.overlays) {
                    job.yieldPoint(i, maps.size, m.name)
                    val b = stitch(g, o.tiles, MapHarvest.OVERLAY_TILE_PX, o.w, o.h) { job.checkpoint() } ?: continue
                    job.writeWebp("$dir/ov_${o.id}.webp", b, 88); b.recycle()
                    ovs.put(JSONObject().put("id", o.id).put("fid", o.fid).put("fids", JSONArray(o.tiles.map { it.fid }))
                        .put("x", o.x).put("y", o.y).put("w", o.w).put("h", o.h).put("hit", JSONArray(o.hit.toList())))
                }
                val idx = JSONObject().put("uiMapID", m.uiMap).put("artID", m.artId).put("name", m.name).put("mapType", m.type)
                    .put("parent", m.parent).put("w", m.w).put("h", m.h).put("overlays", ovs)
                // the zone's highlight picture (drawn ADD on its continent; the box comes from Map.lua's maphl sweep at runtime)
                if (m.hl != 0) {
                    if (m.hl !in hlDone) job.yieldPoint(i, maps.size, m.name)
                    if (m.hl !in hlDone) g.blp(m.hl)?.let { job.writeBytes("worldmap/hl/${m.hl}.webp", it.lossless()); it.recycle(); hlDone.add(m.hl) }
                    if (m.hl in hlDone) idx.put("hl", m.hl)
                }
                rects[m.uiMap]?.let { r -> idx.put("rect", JSONArray(listOf(r.c, r.t, r.b, r.l, r.r))) }
                job.writeBytes("$dir/index.json", idx.toString().toByteArray())
                job.markFinished("map ${m.uiMap}")
                manifest.put(m.uiMap.toString(), JSONObject().put("name", m.name).put("mapType", m.type).put("parent", m.parent)
                    .put("overlays", ovs.length()))
            }
            job.writeBytes("worldmap/manifest.json", manifest.toString(1).toByteArray())
            job.progress(maps.size, maps.size)
        }
    }

    // ---------------------------------------------------------------------------------------------- the POI icon strip

    val POI_ICONS = object : ArtHarvest.Step {
        override val id = "poiicons"
        override val version = 2                  // gp1: + the guard's flag sheet (ui/kit/map_gossip_poi.png)
        override val beforePlay = true
        override val weight = 31
        override fun run(job: ArtHarvest.Job) {
            val r = job.recipe()
            val cellPx = r.optInt("cell", 64)
            val list = r.optJSONArray("cells") ?: error("the poiicons recipe has no cells")
            val cells = (0 until list.length()).mapNotNull { i ->
                val o = list.optJSONObject(i) ?: return@mapNotNull null
                MapHarvest.Cell(o.optString("src"), o.optString("name"), o.optInt("row"), o.optInt("col"))
            }
            val sheet = job.game.blpName(r.optString("objectIcons", "Interface\\Minimap\\ObjectIcons.blp"))
                ?: error("ObjectIcons unreadable")
            val cw = sheet.width / 8
            val strip = Bitmap.createBitmap(cellPx * cells.size, cellPx, Bitmap.Config.ARGB_8888)
            val cv = Canvas(strip)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val lost = ArrayList<String>()
            for ((i, cell) in cells.withIndex()) {
                job.progress(i, cells.size, cell.name)
                val src: Bitmap? = when (cell.src) {
                    "oi" -> Bitmap.createBitmap(sheet, cell.col * cw, cell.row * cw, cw, cw)
                    "ico" -> job.game.blpName("Interface\\Icons\\${cell.name}.blp")
                    "cur" -> job.game.blpName("Interface\\Cursor\\${cell.name}.blp")?.let { cut(it) }
                    "blp" -> job.game.blpName("${cell.name}.blp")
                    else -> null
                }
                // #35 #36 #38 review (2026-11-11): this before-Play step failed, and locked Play, for ONE unreadable cell; now the cell
                // gets the gold dot (as the NPC icons do: never an empty pin), logged with the reader's reason, and the step stamps degraded
                val pic = src ?: Bitmap.createBitmap(sheet, 3 * cw, 0, cw, cw).also {
                    val why = job.game.lastReadWhy ?: "read, but not a picture"
                    lost.add(why); android.util.Log.w("WCHARVEST", "placeholder for POI cell ${cell.src} ${cell.name}: $why")
                }
                cv.drawBitmap(pic, null, android.graphics.RectF(i * cellPx.toFloat(), 0f, (i + 1) * cellPx.toFloat(), cellPx.toFloat()), paint)
                if (pic !== sheet) pic.recycle()
            }
            sheet.recycle()
            if (lost.size > cells.size * KitBuild.TOO_MANY) error("${lost.size} of ${cells.size} POI cells did not read: the game's files look damaged")
            job.writePng("ui/poi_icons.png", strip)
            strip.recycle()
            gossipSheet(job, r)
            job.inputKey = KitSteps.degradedInputs(job, id, lost.size, lost.count { KitBuild.transient(it) })
        }

        /**
         * THE GUARD'S FLAG (gp1; the user, 2026-11-13: "when asking a guard for directions, it does not put the arrow and flag to what
         * I am looking for on our map"): the game's own POI sheet, Interface/Minimap/POIIcons, whole, as UI Art's kit picture
         * GuardFlag.ART; Home's map and the Map room cut its cell (GuardFlag.Flag.cut, the game's GetPOITextureCoords). Not one of the
         * map's must-haves: unreadable, it is logged and the flag is not drawn (as the map pin without its art).
         */
        private fun gossipSheet(job: ArtHarvest.Job, r: JSONObject) {
            val b = runCatching { job.game.blpName(r.optString("gossipPoi", "Interface\\Minimap\\POIIcons.blp")) }.getOrNull()
            if (b == null) {
                android.util.Log.w("WCHARVEST", "the guard's flag sheet (POIIcons) did not read: ${job.game.lastReadWhy ?: "not a picture"}")
                return
            }
            job.writePng("ui/kit/${GuardFlag.ART}.png", b)
            b.recycle()
        }

        /** a cursor icon with its pointer tip cut away (the top-left triangle) */
        private fun cut(b: Bitmap): Bitmap {
            val m = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true).also { b.recycle() }
            for (y in 0 until m.height) for (x in 0 until m.width) if (MapHarvest.cursorTip(x, y, m.width)) m.setPixel(x, y, 0)
            return m
        }
    }

    // ---------------------------------------------------------------------------------------------- the map's NPC icons

    /**
     * THE MAP'S NPC ICONS (the user, 2026-10-12, the signed-off picture: the game's own minimap tracking icons, the sack for vendors,
     * the anvil for repair, the class icon with the trainer book, the profession's icon; see NpcIcons): ui/npc_icons.png (one cell a
     * key, the recipe's order) + ui/npc_icons.json ("keys"). Sources by game path (the recipe, assets/harvest/npcicons.json):
     * "track" a tracking icon as it is; "oi" a cell of ObjectIcons; "icon" an Interface\Icons picture made a minimap blip (its frame
     * trimmed, round, a thin dark ring); "classbook" a class icon so, with the trainer book at its bottom right. A texture the game
     * does not have falls back to the cell's "or" path, else the gold dot: never an empty pin.
     */
    val NPC_ICONS = object : ArtHarvest.Step {
        override val id = "npcicons"
        override val version = 1
        override val beforePlay = true
        override val weight = 45

        override fun run(job: ArtHarvest.Job) {
            val r = job.recipe()
            val px = r.optInt("cell", 64)
            val list = r.optJSONArray("cells") ?: error("the npcicons recipe has no cells")
            val sheet = job.game.blpName(r.optString("objectIcons", "Interface\\Minimap\\ObjectIcons.blp"))
                ?: error("NPC ObjectIcons unreadable")
            val book = job.game.blpName(r.optString("trainerBook", "Interface\\Minimap\\Tracking\\Class.blp"))
                ?: error("NPC trainer book unreadable")
            val strip = Bitmap.createBitmap(px * list.length(), px, Bitmap.Config.ARGB_8888)
            val cv = Canvas(strip)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val keys = JSONArray()
            val missing = JSONArray()
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val key = o.optString("key")
                job.progress(i, list.length(), key)
                val cell = android.graphics.RectF(i * px.toFloat(), 0f, (i + 1) * px.toFloat(), px.toFloat())
                fun oi(row: Int, col: Int, scale: Float = 1f): Boolean {
                    val s = sheet
                    val cw = s.width / 8
                    val b = Bitmap.createBitmap(s, col * cw, row * cw, cw, cw)
                    fit(cv, b, cell, scale, paint)
                    if (b !== s) b.recycle()
                    return true
                }
                val path = o.optString("path", "")
                var ok = when (o.optString("src")) {
                    "track" -> job.game.blpName(path)?.let { fit(cv, it, cell, 1f, paint); it.recycle(); true } ?: false
                    "oi" -> oi(o.optInt("row"), o.optInt("col"), o.optDouble("scale", 1.0).toFloat())
                    "icon" -> job.game.blpName(path)?.let { round(cv, it, cell, paint); it.recycle(); true } ?: false
                    "classbook" -> job.game.blpName(path)?.let { cls ->
                        val k = px * 0.82f
                        round(cv, cls, android.graphics.RectF(cell.left, cell.top, cell.left + k, cell.top + k), paint)
                        cls.recycle()
                        fit(cv, book, android.graphics.RectF(cell.right - px * 0.56f, cell.bottom - px * 0.56f, cell.right, cell.bottom), 1f, paint)
                        true
                    } ?: false
                    else -> false
                }
                if (!ok && o.has("or")) ok = job.game.blpName(o.optString("or"))?.let { fit(cv, it, cell, 1f, paint); it.recycle(); true } ?: false
                if (!ok) { missing.put(key); oi(0, 3, 0.75f) }                       // the gold dot: never an empty pin
                keys.put(key)
            }
            sheet.recycle(); book.recycle()
            job.writePng("ui/npc_icons.png", strip)
            strip.recycle()
            job.writeBytes("ui/npc_icons.json", JSONObject().put("keys", keys).put("cell", px).put("missing", missing).toString().toByteArray())
            job.progress(list.length(), list.length())
        }

        /** [b] fitted into [box] (its shape kept), [scale] of it, centred */
        private fun fit(cv: Canvas, b: Bitmap, box: android.graphics.RectF, scale: Float, paint: Paint) {
            val s = scale * minOf(box.width() / b.width, box.height() / b.height)
            val w = b.width * s; val h = b.height * s
            cv.drawBitmap(b, null, android.graphics.RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2), paint)
        }

        /** an Interface\Icons picture as a minimap blip: its frame trimmed (1/12 a side), round, a thin dark ring */
        private fun round(cv: Canvas, b: Bitmap, box: android.graphics.RectF, paint: Paint) {
            val k = b.width / 12
            val inner = Bitmap.createBitmap(b, k, k, b.width - 2 * k, b.height - 2 * k)
            val pad = box.width() * 0.04f
            val r = android.graphics.RectF(box.left + pad, box.top + pad, box.right - pad, box.bottom - pad)
            cv.save()
            val clip = android.graphics.Path().apply { addOval(r, android.graphics.Path.Direction.CW) }
            cv.clipPath(clip)
            cv.drawBitmap(inner, null, r, paint)
            cv.restore()
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = box.width() * 0.06f; color = android.graphics.Color.argb(255, 20, 14, 8)
            }
            cv.drawOval(r, ring)
            if (inner !== b) inner.recycle()
        }
    }

    // ---------------------------------------------------------------------------------------------- the minimap tiles

    val MINIMAP = object : ArtHarvest.Step {
        override val id = "minimap"
        override val version = 2
        override val beforePlay = false        // 1.0.17: the background (the user's pick "Core only, rest in game")
        override val weight = 1500
        private val main = Handler(Looper.getMainLooper())

        override fun run(job: ArtHarvest.Job) {
            val g = job.game
            val rects = rects(job)
            check(rects.isNotEmpty()) { "the worldmap recipe has no rects" }
            val mapRows = (g.db2(MapHarvest.DB_MAP) ?: error("Map.db2 unreadable: ${g.lastReadWhy ?: "unknown reason"}"))
                .rows(setOf(MapHarvest.MAP_DIRECTORY)).associateBy { it.id }
            val maid = HashMap<Int, Map<Int, Int>>()
            val dirs = HashMap<Int, String>()
            for (c in rects.values.map { it.c }.toSortedSet()) {
                val row = mapRows[c] ?: error("Map.db2 has no continent $c")
                val wdt = g.read(row.int(MapHarvest.MAP_WDT))
                    ?: error("continent $c WDT unreadable: ${g.lastReadWhy ?: "unknown reason"}")
                maid[c] = MapHarvest.maidMinimap(wdt)
                    ?: error("continent $c WDT has no minimap tile references")
                dirs[c] = row.str(MapHarvest.MAP_DIRECTORY).lowercase()
            }
            val want = MapHarvest.wanted(rects.values, maid)
            check(want.isNotEmpty()) { "no readable minimap tile references were found" }
            val n = near
            val nearC = n?.let { rects[it.first]?.c }
            val order = MapHarvest.order(want, nearC, n?.second ?: 0.0, n?.third ?: 0.0)
            val names = names(job)
            // RESUME: an interrupted run (the app closed) goes on where it was, for the same game build; a new build makes them all again
            val made = job.file("minimap/made.txt")
            val done = HashSet<String>()
            runCatching { made.readLines() }.getOrNull()?.let { lines ->
                if (lines.firstOrNull() == g.buildKey) done.addAll(lines.drop(1))
            }
            if (done.isEmpty()) made.writeText(g.buildKey + "\n")
            val got = HashMap<Int, MutableList<Int>>()
            var missing = 0
            var where = ""                                 // the zone the last report named (the progress line)
            for ((i, ck) in order.withIndex()) {
                val (c, k) = ck
                val col = MapHarvest.colOf(k); val row = MapHarvest.rowOf(k)
                val name = "$c/${col}_$row"
                // 1.0.17: the next tiles' missing game files fetched several at once (a partial Data folder fetched them one by one)
                // memory relief 2: each download of the batch asks the stop first; a stop is the run's (ArtHarvest.tolerant), not swallowed
                if (i % PREFETCH_TILES == 0) ArtHarvest.tolerant {
                    g.prefetch(order.subList(i, minOf(order.size, i + PREFETCH_TILES)).mapNotNull { (cc, kk) ->
                        if ("$cc/${MapHarvest.colOf(kk)}_${MapHarvest.rowOf(kk)}" in done) null else maid[cc]?.get(kk)
                    }, letGo = { job.letGoAsked() })
                }
                if (name !in done) {
                    // issues #243 #262 #263 #264: Home's map is the second background step now (the maps first), so a Play press
                    // often meets it: a yield point before each tile's read (#207's rule); made.txt resumes at the tile
                    job.yieldPoint(i, order.size, where)
                    val b = g.blp(maid[c]!![k]!!)
                    if (b != null) {
                        b.setHasAlpha(false)                  // the PC saved them RGB: opaque
                        job.writeWebp("minimap/$name.webp", b, 82); b.recycle()
                        made.appendText(name + "\n"); done.add(name)
                    }
                }
                if (name in done) got.getOrPut(c) { ArrayList() }.add(k)
                else missing++
                if (i % 20 == 0) {
                    where = MapHarvest.zoneOf(c, k, rects)?.let { names[it] } ?: ""
                    job.progress(i, order.size, where)
                    main.post { MinimapTiles.refresh() }      // the map shows what is made so far
                }
            }
            val conts = JSONObject()
            for ((c, ks) in got) conts.put(c.toString(), JSONObject().put("dir", dirs[c] ?: c.toString())
                .put("tiles", JSONArray(ks.sortedWith(compareBy({ MapHarvest.colOf(it) }, { MapHarvest.rowOf(it) }))
                    .map { JSONArray(listOf(MapHarvest.colOf(it), MapHarvest.rowOf(it))) })))
            job.writeBytes("minimap/index.json", JSONObject().put("about", "minimap tiles, 512 px per ADT (533.333 yd), <continentId>/<col>_<row>.webp")
                .put("px", 512).put("adt", MapHarvest.ADT_YD).put("continents", conts).toString().toByteArray())
            main.post { MinimapTiles.refresh() }
            // 1.0.17 (issue #45: "1 minimap tiles could not be read; retry or resume" - one tile failed the whole step, every time): a
            // tile the game files do not give is left out (no picture there) and named in the log; the step is done
            if (missing > 0) android.util.Log.w("WCHARVEST", "minimap: $missing tiles could not be read; left out (the map shows none there)")
            job.progress(order.size, order.size)
        }

        /** the zone names the world-map step wrote (its manifest), for the progress line */
        private fun names(job: ArtHarvest.Job): Map<Int, String> = runCatching {
            val o = JSONObject(File(job.out, "worldmap/manifest.json").readText())
            o.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to (o.optJSONObject(k)?.optString("name") ?: "") } }.toMap()
        }.getOrElse { emptyMap() }
    }

    /** every Map step, for [ArtHarvest.STEPS] (Hub registers them) */
    /**
     * [TRANSPORTS] "transports", in the background: harvest/transports.json, the boats' / zeppelins' / trams' rides from the game's own
     * TaxiPathNode table (TransportRoutes; b-route-transports). Also the probe: WCMAP logs how much the table gave on this client.
     */
    val TRANSPORTS = object : ArtHarvest.Step {
        override val id = "transports"
        override val version = 5                    // 2: each ride's cost (yd) from the game's path; 3: its docks' towns; 4: the travel
                                                    // layer's data (b-travel-layer): the masters' names, the flight routes, boat or air;
                                                    // 5: the docks' exact place names (b-dock-names: AreaTable + the ground's areas)
        override val beforePlay = false
        override val weight = 5
        override fun run(job: ArtHarvest.Job) {
            val t = job.game.db2(TransportRoutes.DB_TAXI_PATH_NODE)
            if (t == null) {
                android.util.Log.i("WCMAP", "transports: the TaxiPathNode table did not read (${job.game.lastReadWhy})")
                error(job.game.lastReadWhy ?: "TaxiPathNode unreadable")
            }
            // fields (this build, measured on the PC client): 0 the position (3 floats), 1 the id, 2 the path, 3 the node's index,
            // 4 the continent, 5 the flags, 6 the delay
            val nodes = t.rows().mapNotNull { row ->
                val p = row.vec3(0) ?: return@mapNotNull null
                TransportRoutes.Node(row.int(2), row.int(3), row.int(4), row.int(5), row.int(6), p[0], p[1], p[2])
            }
            // the docks' towns (b-route-faction): the game's flight masters, Alliance / Horde / both (TaxiNodes: 1 the position, 5 the
            // continent, 8 the flags; measured on the PC client)
            // (0 the name; b-travel-layer)
            val masters = job.game.db2(TransportRoutes.DB_TAXI_NODES)?.rows(strings = setOf(0))?.mapNotNull { row ->
                val p = row.vec3(1) ?: return@mapNotNull null
                TransportRoutes.FlightMaster(row.int(5), p[0], p[1], row.int(8), row.id, row.str(0))
            } ?: emptyList<TransportRoutes.FlightMaster>().also { android.util.Log.i("WCMAP", "transports: TaxiNodes did not read (${job.game.lastReadWhy})") }
            // the game's flight routes (TaxiPath: 1 from, 2 to; measured on the PC client), for the known flights' lines
            val flights = job.game.db2(TransportRoutes.DB_TAXI_PATH)?.rows()?.map { intArrayOf(it.int(1), it.int(2)) }
                ?: emptyList<IntArray>().also { android.util.Log.i("WCMAP", "transports: TaxiPath did not read (${job.game.lastReadWhy})") }
            val rides = TransportRoutes.withFactions(TransportRoutes.rides(nodes), masters, placeNames(job))
            android.util.Log.i("WCMAP", "transports: ${masters.count { it.real }} flight masters, ${flights.size} flight routes; " +
                "docks: " + rides.joinToString(", ") { "${it.na ?: "?"} - ${it.nb ?: "?"}${if (it.air) " (air)" else ""}" })
            android.util.Log.i("WCMAP", TransportRoutes.summary(nodes, rides))
            fun town(f: Int) = when (f) { 1 -> "Alliance"; 2 -> "Horde"; 3 -> "both"; else -> "?" }
            for (rd in rides.take(40)) android.util.Log.i("WCMAP", "transports: path ${rd.path} ${rd.ca}:" +
                "${rd.a[0].toInt()},${rd.a[1].toInt()} (${town(rd.fa)}) -> ${rd.cb}:${rd.b[0].toInt()},${rd.b[1].toInt()} (${town(rd.fb)})")
            job.writeBytes("transports.json", TransportRoutes.toJson(nodes, rides, masters, flights).toString().toByteArray())
        }
    }

    /**
     * THE PLACE AT A SPOT (b-dock-names): AreaTable's names (1 the name, 3 the parent; measured on the PC client) and the root ADTs'
     * chunk areas (each continent's WDT from Map.db2, a tile read once); null when AreaTable or Map does not read (the docks keep the
     * other names)
     */
    private fun placeNames(job: ArtHarvest.Job): ((Int, Float, Float) -> String?)? {
        val g = job.game
        val areas = g.db2(PlaceNames.DB_AREA_TABLE)?.rows(strings = setOf(1))?.associate { it.id to PlaceNames.Area(it.str(1), it.int(3)) }
            ?: return null.also { android.util.Log.i("WCMAP", "transports: AreaTable did not read (${g.lastReadWhy})") }
        val mapRows = g.db2(MapHarvest.DB_MAP)?.rows()?.associateBy { it.id } ?: return null
        val roots = HashMap<Int, Map<Int, Int>>()
        val tiles = HashMap<Long, Map<Int, Int>>()
        fun areaAt(c: Int, wx: Double, wy: Double): Int? {
            val (tc, tr, ch) = PlaceNames.locate(wx, wy).let { Triple(it[0], it[1], it[2]) }
            if (tc !in 0..63 || tr !in 0..63) return null
            val root = roots.getOrPut(c) { mapRows[c]?.let { g.read(it.int(MapHarvest.MAP_WDT)) }?.let { Terrain.maidRoot(it) } ?: emptyMap() }
            val key = (c.toLong() shl 32) or MapHarvest.key(tc, tr).toLong()
            val chunks = tiles.getOrPut(key) { root[MapHarvest.key(tc, tr)]?.let { g.read(it) }?.let { PlaceNames.chunkAreas(it) } ?: emptyMap() }
            return chunks[ch]
        }
        return { c, x, y -> PlaceNames.nameAt(x.toDouble(), y.toDouble(), areas) { wx, wy -> areaAt(c, wx, wy) } }
    }

    /**
     * [WMO_MINIMAP] "wmominimap", in the background: THE PROBE for the game's own building art (b-interiors-game-art; the user's
     * COMBINE pick, 2026-10-17). Reads the client's WMOMinimapTexture table (WmoMinimap) and, for every building root the published
     * interiors snapshot shows, its WMO id: WCMAP logs how many have the game's art (and for how many of their groups), and a sample
     * of the tiles is read to prove they are on this device. harvest/wmominimap.json keeps those buildings' groups (their boxes) and
     * tiles, each tile's picture under wmomm/ (MapView draws them as a building's floor: b-interiors-game-art).
     */
    val WMO_MINIMAP = object : ArtHarvest.Step {
        override val id = "wmominimap"
        override val version = 2                    // 2: the tiles' pictures and the groups' boxes, for the drawing
        override val beforePlay = false
        override val weight = 5
        /**
         * fix 5 (2026-11-23, Ironforge "I cant see iron forges map at all"): the roots it collects for - the 4 capitals always (their
         * art is drawn by position, not only inside a built room) and every root the interiors builder has published - so it runs again
         * when that set grows; it could run before any Ironforge room existed and keep no city art for the whole game build
         */
        override fun inputs(ctx: android.content.Context, build: String): String? =
            WmoMinimap.rootsKey(WmoMinimap.wantedRoots(java.io.File(ArtHarvest.root(ctx), "interiors_sched/" + IndoorScheduler.ROOTS_FILE)))
        override fun run(job: ArtHarvest.Job) {
            // the stamp's inputs are the roots asked for as the step starts (a root published meanwhile runs it again later)
            val asked = WmoMinimap.wantedRoots(java.io.File(job.out, "interiors_sched/" + IndoorScheduler.ROOTS_FILE))
            job.inputKey = WmoMinimap.rootsKey(asked)
            val t = job.game.db2(WmoMinimap.DB_WMO_MINIMAP_TEXTURE)
            if (t == null) {
                android.util.Log.i("WCMAP", "wmo minimap: the WMOMinimapTexture table did not read (${job.game.lastReadWhy})")
                error(job.game.lastReadWhy ?: "WMOMinimapTexture unreadable")
            }
            val rows = t.rows()
            val by = WmoMinimap.byWmo(rows)
            android.util.Log.i("WCMAP", "wmo minimap: ${rows.size} tiles, ${by.size} buildings, " +
                "${by.values.sumOf { ts -> ts.map { it.group }.toSet().size }} groups in the table")
            // the published snapshot's roots, the builder's list of them, and the 4 capitals always (fix 5)
            val roots = WmoMinimap.snapshotRoots(java.io.File(job.out, "interiors")) + asked
            android.util.Log.i("WCMAP", "wmo minimap: ${roots.size} roots (the 4 capitals always; ${asked.size - WmoMinimap.CITY_ROOTS.size} " +
                "more from the published indoor maps)")
            val out = JSONObject()
            var withArt = 0; var groupsAll = 0; var groupsArt = 0; var unread = 0
            val none = ArrayList<Int>(); val sample = ArrayList<Int>()
            val sizes = HashMap<Int, IntArray>()
            for (fid in roots.sorted()) {
                val root = job.game.read(fid)
                if (root == null) { unread++; continue }
                val wmo = WmoMinimap.wmoId(root)
                if (wmo == null) { unread++; continue }
                val groups = WmoMinimap.groupCount(root) ?: 0
                groupsAll += groups
                val tiles = by[wmo]
                if (tiles.isNullOrEmpty()) { none.add(fid); continue }
                withArt++
                groupsArt += tiles.map { it.group }.toSet().size
                if (sample.size < 20) sample.add(tiles[tiles.size / 2].fid)
                // each tile's picture once (textures are shared between buildings); its size for the drawing
                out.put(fid.toString(), WmoMinimap.toJson(wmo, tiles, WmoMinimap.groupBoxes(root)) { tf ->
                    sizes.getOrPut(tf) {
                        val f = job.file(WmoMinimap.tileFile(tf))
                        val known = if (f.isFile) runCatching {
                            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeFile(f.path, o); if (o.outWidth > 0) intArrayOf(o.outWidth, o.outHeight) else null
                        }.getOrNull() else null
                        known ?: job.game.blp(tf)?.let { bm ->
                            job.writeBytes(WmoMinimap.tileFile(tf), bm.lossless()); intArrayOf(bm.width, bm.height).also { bm.recycle() }
                        } ?: intArrayOf(-1, -1)
                    }.takeIf { it[0] > 0 }
                })
            }
            var readable = 0
            for (f in sample) if ((sizes[f]?.get(0) ?: -1) > 0) readable++
            android.util.Log.i("WCMAP", "wmo minimap: of ${roots.size} interiors buildings $withArt have the game's art " +
                "($groupsArt of $groupsAll groups), ${none.size} have none, $unread roots unread; sample tiles readable $readable / ${sample.size}")
            if (none.isNotEmpty()) android.util.Log.i("WCMAP", "wmo minimap: no game art for roots " + none.take(60).joinToString(",") +
                if (none.size > 60) " (+${none.size - 60})" else "")
            android.util.Log.i("WCMAP", "wmo minimap: ${sizes.count { it.value[0] > 0 }} tile pictures kept, ${sizes.count { it.value[0] <= 0 }} unreadable")
            job.writeBytes("wmominimap.json", JSONObject().put("v", 2).put("roots", out).toString().toByteArray())
        }
    }

    /**
     * [TRAVEL_ICONS] "travelicons", in the background: the travel layer's pictures from the game's own art (b-travel-game-icons; the
     * user: "Can you like use better or in-game icons for that?"): ui/travel/<name>.png, each [TravelPaint.ART] atlas member cut from its
     * sheet (the world map's taxi node pins, the ferry pin, the cart, the flight map's route line) and the airship icon by name.
     */
    val TRAVEL_ICONS = object : ArtHarvest.Step {
        override val id = "travelicons"
        override val version = 1
        override val beforePlay = false
        override val weight = 3
        override fun run(job: ArtHarvest.Job) {
            val g = job.game
            val kb = KitBuild({ g.read(it) }, { rel, b -> job.writeBytes(rel, b) }, { null }, why = { g.lastReadWhy })
            val atlas = kb.atlas(JSONObject().put("atlas", TravelPaint.DB_ATLAS).put("element", TravelPaint.DB_ATLAS_ELEMENT)
                .put("member", TravelPaint.DB_ATLAS_MEMBER))
            var n = 0
            val sheets = HashMap<Int, KitImage?>()
            for ((file, member) in TravelPaint.ART) {
                val r = atlas.members[member.lowercase()] ?: run { android.util.Log.i("WCMAP", "travelicons: no atlas member $member"); null } ?: continue
                val im = sheets.getOrPut(r.fid) { kb.texture(r.fid) }?.crop(r.l, r.t, r.r, r.b) ?: continue
                job.writeBytes("ui/travel/$file.png", KitPng.encode(im)); n++
            }
            for ((file, path) in TravelPaint.ICONS) {
                val im = g.readName(path)?.let { Blp.decode(it) }?.let { KitImage.of(it) } ?: continue
                job.writeBytes("ui/travel/$file.png", KitPng.encode(im)); n++
            }
            android.util.Log.i("WCMAP", "travelicons: $n of ${TravelPaint.ART.size + TravelPaint.ICONS.size} pictures")
            check(n > 0) { "no travel picture read (${g.lastReadWhy})" }
        }
    }

    val STEPS: List<ArtHarvest.Step> = listOf(WORLD_MAP, DungeonMapStep, POI_ICONS, NPC_ICONS, MINIMAP, TRANSPORTS, TRAVEL_ICONS, WMO_MINIMAP, DangerStore.AREAS_STEP, DungeonAtlasStep, Terrain.STEP, Roads.STEP, Seamless.STEP, SafePath.ZONES_STEP, ClimbStep)
}
