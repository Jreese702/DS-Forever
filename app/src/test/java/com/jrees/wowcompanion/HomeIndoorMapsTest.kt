package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.zip.Deflater

/**
 * IRONFORGE ON BOTH MAPS (the user, 2026-11-23, on test 1523: "I cant see iron forges map at all when walking around in it. I feel like
 * our inside maps need work"). The real MapView, as Home's map column (compact) and as the open map, over a made-up Ironforge: one built
 * shop and one built room with floor only at its far end (our builder's plans), the game's own indoor art for one hall group
 * (wmominimap.json, a tile), the capitals' painted city maps in the art set (the Map room's), and the player indoors at:
 *  - a hall point inside the shop's WORLD box but outside its turned walls (fix 3: the shop is not picked);
 *  - a point in that room's own rect with no floor of it near (fix 3: passed over once its height field is read);
 *  - the hall (A: the game's tiles by position, no note);
 *  - inside the city but in no hall group (fix 4: "No indoor map here yet").
 * Everything new is read by reflection so the same file runs (and fails) on the code before the fix (0f57b547).
 *
 * 1526 (the user on test 1525, 2026-11-24: "Why can I see the actual map background in iron forge? ... it's weird and I hate it"; then
 * "I want it to look like its still part of the world around it. Will it show black when I zoom out or the mountain? Can't we just make
 * it seemless like with stormwind?"): the painted city map is never drawn (B is gone) and there is no dark rectangle over the footprint.
 * The outdoor map (made-up green tiles here) draws around and over the city as everywhere; the game's art is on it in the city's own
 * shape, the gaps inside that shape (the floor's groups' turned boxes) in the indoor dark (IndoorCityArt.BACKING), nothing dark outside
 * it; zoomed out to the open map's widest the floor is one picture (IndoorCityArt.Mosaic), never dropped. The note shows only where the
 * player stands on neither the game's art nor a plan. The Ruins of Lordaeron (Tirisfal's map) never get the Undercity's art or dark,
 * even where the game says indoors there (its throne room).
 *
 * Issue 741 (2026-12-21): two rooms of two floors beside the shop; a floor picked by its slab in one room never shows in the next.
 *
 * With IA_ART_ROOT (an art folder: interiors/, wmominimap.json, wmomm/, worldmap/, minimap/, ui/, fonts/) and IA_SHOTS_DIR, [shots]
 * draws Ironforge's ring, the Great Forge, an entrance hall, a shop and a spot no art covers, the Undercity and a Stormwind building on
 * both maps from the PC's own data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeIndoorMapsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val rootField = ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }
    private var was: Any? = null
    private lateinit var root: File
    private lateinit var game: File

    // Ironforge's root placement (the PC host bake) and its painted map's rect
    private val ox = -5008.526692708332; private val oy = -849.4290364583321
    private val cs = 0.6360782202777643; private val sn = -0.7716245833877197
    private val IF_RECT = doubleArrayOf(-4569.2412, -5096.8457, -713.5914, -1504.2164)      // top, bottom, left, right
    private fun wx(lx: Double, ly: Double) = ox - lx * cs + ly * sn
    private fun wy(lx: Double, ly: Double) = oy - lx * sn - ly * cs
    private val BUILD = "00000000000000000000000000000000"
    private val GEN = "g0123456789abcdef0123456789abcdef"
    private val BDIR = "b00000000000000000000000000000001"
    private val SHOP = "7801267_d0_r9"
    private val ROOM = "7801267_d0_r10"
    private val SHOP_RECT = doubleArrayOf(-320.0, -300.0, -10.0, 10.0)
    private val ROOM_RECT = doubleArrayOf(-280.0, -260.0, 40.0, 60.0)
    private val HALL = floatArrayOf(-400f, -100f, -5f, -250f, 100f, 80f)
    private val TILE_FID = 1000001
    // the Undercity's root placement (IndoorCityArt.CAPITALS), its painted map's rect, a hall point and a group box around it
    private val UC_RECT = doubleArrayOf(1877.9453, 1237.8412, 873.1926, -86.1824)
    private val UC_HALL = doubleArrayOf(1590.0, 240.0)
    private val UC_GROUP = floatArrayOf(-100f, -50f, -5f, 0f, 50f, 80f)
    /** Tirisfal Glades' map (the Ruins of Lordaeron, ABOVE the Undercity) and Dun Morogh's (out of Ironforge's gates): made-up rects */
    private val TIRISFAL_RECT = doubleArrayOf(3000.0, 500.0, 2500.0, -1500.0)
    private val DUN_MOROGH_RECT = doubleArrayOf(-3500.0, -6500.0, 1000.0, -2000.0)
    /** Stormwind's painted map's rect (IndoorCityArt.CAPITALS) and a point in its Trade District (no built room, no game art here) */
    private val SW_RECT = doubleArrayOf(-7995.8301, -9154.1699, 1722.92, -14.584)
    private val SW_SPOT = doubleArrayOf(-8830.0, 620.0)
    /** 1526: the made-up outdoor map's colour (its minimap tiles; decoded RGB_565) */
    private val OUT_GREEN = Color.rgb(66, 142, 57)
    private val HALL_RED = Color.rgb(170, 60, 60)

    @Before fun setUp() {
        was = rootField.get(null)
        val real = System.getenv("IA_ART_ROOT")
        root = if (real != null) File("build/tmp/ia-art").absoluteFile.also { r -> if (!File(r, "interiors").isDirectory) File(real).copyRecursively(r) }
            else java.nio.file.Files.createTempDirectory("ia-art").toFile().also { madeUp(it) }
        rootField.set(null, root)
        game = java.nio.file.Files.createTempDirectory("ia-game").toFile()
        File(game, ".build.info").writeText("Branch!STRING:0|Active!DEC:1|Build Key!HEX:16|Version!STRING:0|Product!STRING:0\nus|1|$BUILD|1.0|wowf\n")
        app.getSharedPreferences(GameFiles.PREFS, android.content.Context.MODE_PRIVATE).edit().putString(GameFiles.KEY_GAME_PATH, game.path).commit()
        if (!File(root, MinimapTiles.INDEX).isFile) File(root, MinimapTiles.INDEX).apply { parentFile?.mkdirs() }.writeText("""{"continents":{}}""")
        MinimapTiles.refresh()
        Settings.init(app)
        // 1524 audit: the kit pictures (UiKit.tex: the player's arrow mm_player among them) cached by an earlier class from ITS art
        // root are let go - this class's art root is its own (the real kit's arrow, kept from HomeEditShotsTest, drew its soft shadow on
        // the seam pages' flat floor: 6 "hairline" px in a full run, none alone). The setter drops every cached picture
        UiKit.root = UiKit.root
    }

    @After fun tearDown() {
        if (worldTilesUsed) forgetWorldTiles()
        rootField.set(null, was)
        UiKit.root = UiKit.root                                         // (the kit pictures read from this class's art root go too)
        MinimapTiles.refresh()
        game.deleteRecursively()
        if (System.getenv("IA_ART_ROOT") == null) root.deleteRecursively()
    }

    // ---------------------------------------------------------------- the made-up Ironforge

    private fun png(f: File, w: Int, h: Int, color: Int) {
        f.parentFile?.mkdirs()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun grid(nx: Int, ny: Int, floorAt: (Int, Int) -> Boolean): ByteArray {
        val raw = ByteArray(nx * ny * 4)
        for (j in 0 until ny) for (i in 0 until nx) if (floorAt(i, j)) raw[(j * nx + i) * 4] = 2
        val d = Deflater(); d.setInput(raw); d.finish()
        val buf = ByteArray(raw.size + 64); val n = d.deflate(buf); d.end()
        return buf.copyOf(n)
    }

    private fun place(key: String, r: DoubleArray, gridFile: String, nx: Int, ny: Int): Pair<JSONObject, JSONObject> {
        val level = JSONObject().put("z0", -1).put("z1", 6).put("zlo", 0).put("zhi", 1).put("img", "$BDIR--$key.png").put("outline", JSONObject.NULL)
            .put("lxmin", r[0]).put("lxmax", r[1]).put("lymin", r[2]).put("lymax", r[3]).put("w", 40).put("h", 40)
        val model = JSONObject().put("levels", JSONArray().put(level)).put("grid", JSONObject().put("file", "$BDIR--$gridFile").put("cell", 1.0)
            .put("nx", nx).put("ny", ny).put("lx0", r[0]).put("ly0", r[2]).put("zmin", 0).put("zscale", 1.0).put("slots", 4)).put("stairs", JSONArray())
        val xs = listOf(r[0], r[1]).flatMap { lx -> listOf(r[2], r[3]).map { ly -> wx(lx, ly) } }
        val ys = listOf(r[0], r[1]).flatMap { lx -> listOf(r[2], r[3]).map { ly -> wy(lx, ly) } }
        val pl = JSONObject().put("m", key).put("l2w", JSONArray(listOf(ox, oy, cs, sn)))
            .put("wxmin", xs.min()).put("wxmax", xs.max()).put("wymin", ys.min()).put("wymax", ys.max())
        return model to pl
    }

    private fun madeUp(r: File) {
        val snap = File(r, "interiors/snapshots/$GEN").apply { mkdirs() }
        val b = File(r, "interiors/buildings/$BDIR").apply { mkdirs() }
        png(File(b, "$SHOP.png"), 40, 40, Color.rgb(200, 170, 90)); png(File(b, "$ROOM.png"), 40, 40, Color.rgb(90, 170, 200))
        File(b, "shop.grid").writeBytes(grid(20, 20) { _, _ -> true })
        File(b, "room.grid").writeBytes(grid(20, 20) { i, _ -> i < 5 })            // floor only at its far end (lx < -275)
        val (sm, sp) = place(SHOP, SHOP_RECT, "shop.grid", 20, 20)
        val (rm, rp) = place(ROOM, ROOM_RECT, "room.grid", 20, 20)
        File(snap, "models_0.json").writeText(JSONObject().put(SHOP, sm).put(ROOM, rm).toString())
        File(snap, "places_0.json").writeText(JSONObject().put("0", JSONArray().put(sp).put(rp)).toString())
        File(r, "interiors/current.json").writeText(JSONObject().put("schema", 2).put("generation", GEN).put("build", BUILD)
            .put("continents", JSONArray().put(0)).toString())
        // the game's own art: one hall group with one tile (its texture 256 x 256)
        png(File(r, WmoMinimap.tileFile(TILE_FID)), 256, 256, HALL_RED)
        val g = JSONObject().put("t", JSONArray().put(JSONArray(listOf(0, 0, TILE_FID, 256, 256)))).put("bb", JSONArray(HALL.map { it.toDouble() }))
        File(r, "wmominimap.json").writeText(JSONObject().put("v", 2).put("roots", JSONObject()
            .put("7801267", JSONObject().put("wmo", 20884).put("groups", JSONObject().put("65", g)))).toString())
        // Ironforge's painted map (the Map room's art)
        File(r, "worldmap/1455").mkdirs()
        File(r, "worldmap/1455/index.json").writeText(JSONObject().put("uiMapID", 1455).put("name", "Ironforge").put("w", 1002).put("h", 668)
            .put("rect", JSONArray(listOf(0.0) + IF_RECT.toList())).put("overlays", JSONArray()).toString())
        png(File(r, "worldmap/1455/base.webp"), 1002, 668, Color.rgb(60, 120, 60))
        // the Undercity (1525, the pick "Ironforge + Undercity"): one hall group around UC_HALL's point, its painted map
        val ug = JSONObject().put("t", JSONArray().put(JSONArray(listOf(0, 0, TILE_FID, 256, 256)))).put("bb", JSONArray(UC_GROUP.map { it.toDouble() }))
        val roots = JSONObject(File(r, "wmominimap.json").readText())
        roots.getJSONObject("roots").put("7675285", JSONObject().put("wmo", 20900).put("groups", JSONObject().put("12", ug)))
        File(r, "wmominimap.json").writeText(roots.toString())
        File(r, "worldmap/1458").mkdirs()
        File(r, "worldmap/1458/index.json").writeText(JSONObject().put("uiMapID", 1458).put("name", "Undercity").put("w", 1002).put("h", 668)
            .put("rect", JSONArray(listOf(0.0) + UC_RECT.toList())).put("overlays", JSONArray()).toString())
        png(File(r, "worldmap/1458/base.webp"), 1002, 668, Color.rgb(60, 60, 120))
        // Stormwind's painted map (1526: the art set has it; never drawn under a building's indoor map)
        File(r, "worldmap/1453").mkdirs()
        File(r, "worldmap/1453/index.json").writeText(JSONObject().put("uiMapID", 1453).put("name", "Stormwind City").put("w", 1002).put("h", 668)
            .put("rect", JSONArray(listOf(0.0) + SW_RECT.toList())).put("overlays", JSONArray()).toString())
        png(File(r, "worldmap/1453/base.webp"), 1002, 668, Color.rgb(120, 60, 60))
    }

    /**
     * 1526: the outdoor map under and around Ironforge and the Undercity (flat green minimap tiles, continent 0), for the tests that look
     * for the world around the city (the older ones keep their own rig: the open map pans further with a continent's tiles)
     */
    private var worldTilesUsed = false
    private fun worldTiles() {
        if (System.getenv("IA_ART_ROOT") != null) return
        worldTilesUsed = true
        val tiles = JSONArray()
        for ((cols, rows) in listOf(32..35 to 39..42, 29..33 to 27..30)) for (col in cols) for (row in rows) {
            png(File(root, "minimap/0/${col}_$row.webp"), 512, 512, OUT_GREEN); tiles.put(JSONArray(listOf(col, row)))
        }
        File(root, MinimapTiles.INDEX).writeText(JSONObject().put("px", 512).put("adt", 533.33333)
            .put("continents", JSONObject().put("0", JSONObject().put("dir", "azeroth").put("tiles", tiles))).toString())
        MinimapTiles.refresh()
    }

    // ---------------------------------------------------------------- the rig

    private fun doc(wx: Double, wy: Double, indoors: Boolean = true, mapID: Int = 1455, zone: String = "Ironforge",
                    rect: DoubleArray = IF_RECT): JSONObject {
        val (t, bt, l, rr) = rect.toList()
        return JSONObject().put("type", "map").put("ok", true).put("mapID", mapID).put("zone", zone).put("subzone", "")
            .put("x", (l - wy) / (l - rr)).put("y", (t - wx) / (t - bt)).put("cont", 0).put("inst", false).put("indoors", indoors)
            .put("wx", wx).put("wy", wy).put("facing", 0.5)
            .put("rect", JSONObject().put("c", 0).put("t", t).put("b", bt).put("l", l).put("r", rr))
    }

    /** the map in an activity's window (its posts - the rooms, the art index - land only once it is attached) */
    private fun map(compact: Boolean, w: Int, h: Int, d: JSONObject): MapView {
        val act = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = MapView(act)
        act.setContentView(android.widget.FrameLayout(act).apply { addView(v, android.widget.FrameLayout.LayoutParams(w, h)) })
        ShadowLooper.idleMainLooper()
        v.compact = compact
        v.update(d, 0)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        return v
    }

    /** what a frame drew: its texts, the game tiles (a 256 px picture through a matrix), the painted city map (1002 x 668) */
    private class Rec(val b: Bitmap) : Canvas(b) {
        val texts = ArrayList<String>()
        var tiles = 0
        var painted = 0
        /** the width of every flat cyan tile drawn through a matrix (the review's test floors; a tile decoded at half size is half as wide) */
        val widths = ArrayList<Int>()
        /** issue 741: every rounded box's rim (the floor slabs among them) with its colour, in drawing order */
        val rims = ArrayList<Pair<RectF, Int>>()
        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            if (paint.style == Paint.Style.STROKE) rims += RectF(rect) to paint.color
            super.drawRoundRect(rect, rx, ry, paint)
        }
        override fun drawText(text: String, x: Float, y: Float, paint: Paint) { texts += text; super.drawText(text, x, y, paint) }
        override fun drawBitmap(bitmap: Bitmap, matrix: Matrix, paint: Paint?) {
            if (bitmap.width == bitmap.height && (bitmap.width == 256 || bitmap.width == 128)) tiles++
            if (bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) == Color.rgb(40, 200, 220)) widths += bitmap.width
            super.drawBitmap(bitmap, matrix, paint)
        }
        override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
            if (bitmap.width == 1002 && bitmap.height == 668) painted++
            super.drawBitmap(bitmap, src, dst, paint)
        }
    }

    private fun frame(v: MapView, w: Int, h: Int): Rec = Rec(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)).also { it.drawColor(Color.BLACK); v.draw(it) }

    /**
     * 1526: the share of the frame that is the indoor backing - the indoor scrim's own colour (MapView's 0x..100C08), opaque - each
     * channel within 1 (the map's ground, the theme's ink #0E0B08, is not it; nor the painted map under the scrim)
     */
    private fun backing(b: Bitmap): Double {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        return px.count { Math.abs(Color.red(it) - 0x10) <= 1 && Math.abs(Color.green(it) - 0x0C) <= 1 && Math.abs(Color.blue(it) - 0x08) <= 1 }
            .toDouble() / px.size
    }

    /**
     * MinimapTiles is one object for the whole run (HomeMapNoteViewTest's rule): the green tiles' loads in flight land here, then none of
     * them is kept for the classes after this one
     */
    private fun forgetWorldTiles() {
        fun field(f: String): Any? = MinimapTiles::class.java.getDeclaredField(f).apply { isAccessible = true }.get(null)
        val pending = field("pending") as MutableCollection<*>
        val until = System.currentTimeMillis() + 5_000L
        while (pending.isNotEmpty() && System.currentTimeMillis() < until) { Thread.sleep(5); ShadowLooper.idleMainLooper() }
        assertTrue("the outdoor tiles' loads landed", pending.isEmpty())
        for (f in listOf("cache", "small")) (field(f) as MutableMap<*, *>).clear()
        MinimapTiles.refresh()
    }

    /** 1526: the share of the frame within [tol] of [color] in every channel */
    private fun share(b: Bitmap, color: Int, tol: Int = 12): Double {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        return px.count { Math.abs(Color.red(it) - Color.red(color)) <= tol && Math.abs(Color.green(it) - Color.green(color)) <= tol &&
            Math.abs(Color.blue(it) - Color.blue(color)) <= tol }.toDouble() / px.size
    }
    private fun outdoor(b: Bitmap) = share(b, OUT_GREEN)

    /** frames until [done] (the rooms, the art index and the pictures read off the UI thread) */
    private fun settle(v: MapView, w: Int, h: Int, ms: Long = 6_000L, done: (Rec) -> Boolean): Rec {
        val until = System.currentTimeMillis() + ms
        var r = frame(v, w, h)
        while (!done(r) && System.currentTimeMillis() < until) { Thread.sleep(20); ShadowLooper.idleMainLooper(); r = frame(v, w, h) }
        return r
    }

    /** frames until the game's tiles drew, then a moment more for a painted city map to land (1526: it never may) */
    private fun settleArt(v: MapView, w: Int, h: Int): Rec {
        settle(v, w, h) { it.tiles > 0 }
        return settle(v, w, h, ms = 1_500L) { it.painted > 0 }
    }

    private val placeHere = MapView::class.java.getDeclaredMethod("placeHere", JSONObject::class.java).apply { isAccessible = true }
    private fun pickedKey(v: MapView, d: JSONObject): String? = placeHere.invoke(v, d)?.let { p ->
        p.javaClass.getDeclaredField("fid").apply { isAccessible = true }.get(p) as String
    }
    /** the rooms of continent 0 are read (MapView's own thread) */
    private fun roomsRead(v: MapView): Boolean = MapView::class.java.getDeclaredField("placesFor").apply { isAccessible = true }.getInt(v) == 0

    private fun waitRooms(v: MapView, d: JSONObject) {
        val until = System.currentTimeMillis() + 6_000L
        while (System.currentTimeMillis() < until) { pickedKey(v, d); frame(v, 520, 420); if (roomsRead(v)) break; Thread.sleep(20); ShadowLooper.idleMainLooper() }
        assertTrue("the rooms were read", roomsRead(v))
    }

    // ---------------------------------------------------------------- fix 3

    @Test fun aShopsWorldBoxNoLongerClaimsTheHallBesideIt() {
        // the shop's middle: the shop
        val inShop = doc(wx(-310.0, 0.0), wy(-310.0, 0.0))
        val v = map(true, 520, 420, inShop)
        waitRooms(v, inShop)
        assertEquals(SHOP, pickedKey(v, inShop))
        // a hall point in the corner of the shop's world box (the city is turned about 50 degrees), outside its walls
        val xs = listOf(SHOP_RECT[0], SHOP_RECT[1]).flatMap { lx -> listOf(SHOP_RECT[2], SHOP_RECT[3]).map { ly -> wx(lx, ly) } }
        val ys = listOf(SHOP_RECT[0], SHOP_RECT[1]).flatMap { lx -> listOf(SHOP_RECT[2], SHOP_RECT[3]).map { ly -> wy(lx, ly) } }
        val corner = doc(xs.min() + 1.0, ys.min() + 1.0)
        v.update(corner, 0)
        for (i in 0 until 20) { pickedKey(v, corner); Thread.sleep(10); ShadowLooper.idleMainLooper() }
        assertNull("the hall beside the shop is not the shop", pickedKey(v, corner))
    }

    @Test fun aRoomWithNoFloorNearThePlayerIsPassedOver() {
        // inside the room's own rect, 10 yd from its only floor: once its height field is read, not the room
        val d = doc(wx(-265.0, 50.0), wy(-265.0, 50.0))
        val v = map(true, 520, 420, d)
        waitRooms(v, d)
        val until = System.currentTimeMillis() + 4_000L
        var k = pickedKey(v, d)
        while (k != null && System.currentTimeMillis() < until) { Thread.sleep(20); ShadowLooper.idleMainLooper(); k = pickedKey(v, d) }
        assertNull("no floor of it here: no plan", k)
        // at its floor it is the room
        val at = doc(wx(-278.0, 50.0), wy(-278.0, 50.0))
        v.update(at, 0)
        assertEquals(ROOM, pickedKey(v, at))
    }

    // ---------------------------------------------------------------- A, B and fix 4 on both maps

    private fun hallCase(compact: Boolean, w: Int, h: Int) {
        val d = doc(wx(-350.0, -50.0), wy(-350.0, -50.0))
        val v = map(compact, w, h, d)
        waitRooms(v, d)
        val r = settleArt(v, w, h)
        assertTrue("the game's art for the hall by position (${r.tiles} tiles)", r.tiles > 0)
        assertEquals("1526: no painted city map under it", 0, r.painted)
        assertFalse("no note: there is a map here", r.texts.contains("No indoor map here yet"))
    }

    @Test fun theGamesArtShowsInAHallWithNoBuiltRoomHome() = hallCase(true, 520, 420)
    @Test fun theGamesArtShowsInAHallWithNoBuiltRoomOpenMap() = hallCase(false, 1240, 1000)

    // ---------------------------------------------------------------- review (2026-11-23): seams and blur

    private val SEAM_FID = 1000002
    private val SEAM_COLOR = Color.rgb(40, 200, 220)

    /** a 3 x 3 block group of one flat colour (a hall floor that runs across its tiles), away from the made-up hall */
    private fun seamGroup() {
        png(File(root, WmoMinimap.tileFile(SEAM_FID)), 256, 256, SEAM_COLOR)
        val t = JSONArray()
        for (by in 0..2) for (bx in 0..2) t.put(JSONArray(listOf(bx, by, SEAM_FID, 256, 256)))
        val g = JSONObject().put("t", t).put("bb", JSONArray(listOf(-384.0, -534.0, -5.0, 0.0, -150.0, 80.0)))
        val f = File(root, "wmominimap.json")
        val o = JSONObject(f.readText())
        o.getJSONObject("roots").getJSONObject("7801267").getJSONObject("groups").put("70", g)
        f.writeText(o.toString())
    }

    /**
     * the hairline pixels: off the tile's colour while the pixels 3 px to either side (or above and below) are the tile's colour - a
     * line inside the flat floor, not the floor's own outer edge. [hud]: the open map's own title bar, "N", buttons and scale line
     * are left out
     */
    private fun hairline(b: Bitmap, hud: Boolean = false): Int = hairlinePoints(b, hud).size

    private fun hairlinePoints(b: Bitmap, hud: Boolean = false): List<IntArray> {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        fun flat(c: Int) = Math.abs(Color.red(c) - 40) + Math.abs(Color.green(c) - 200) + Math.abs(Color.blue(c) - 220) <= 12
        val out = ArrayList<IntArray>()
        val top = if (hud) 120 else 3; val right = if (hud) 130 else 3; val bottom = if (hud) 40 else 3
        for (y in top until h - bottom) for (x in 3 until w - right) {
            val c = px[y * w + x]
            if (flat(c)) continue
            if ((flat(px[y * w + x - 3]) && flat(px[y * w + x + 3])) || (flat(px[(y - 3) * w + x]) && flat(px[(y + 3) * w + x]))) out.add(intArrayOf(x, y))
        }
        return out
    }

    private fun seamCase(compact: Boolean, w: Int, h: Int): Rec {
        if (System.getenv("IA_ART_ROOT") != null) return Rec(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
        seamGroup()
        // 7 yd from the tile edge at lx = -128, in the middle row: the floor runs on across the edge
        val d = doc(wx(-135.0, -342.0), wy(-135.0, -342.0))
        val v = map(compact, w, h, d)
        waitRooms(v, d)
        val r = settle(v, w, h) { it.tiles >= 2 }
        System.getenv("IA_SEAM_SHOTS")?.let { dir -> File(dir).mkdirs()
            File(dir, "seam_${if (compact) "home" else "openmap"}.png").outputStream().use { r.b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return r
    }

    /** a hall floor that runs across two of the game's tiles shows no line where they meet (it drew a dark hairline at every tile edge) */
    @Test fun theGamesTilesMeetWithoutASeamHome() {
        val r = seamCase(true, 520, 420)
        if (r.b.width == 1) return
        assertTrue("the tiles drew (${r.tiles})", r.tiles >= 2)
        assertEquals("no hairline where the tiles meet", 0, hairline(r.b))
    }

    /**
     * the open map shows a hall's tiles at their own resolution: with more than 12 in view they were decoded at HALF size, upscaled
     * about 5 x at the open map's ~5 px a yard (the blur on the open map in compare_*_openmap.png); half size only once the view is so
     * far out that a half-size tile still has a pixel a yard, or when very many are in view (memory)
     */
    @Test fun theOpenMapDrawsTheTilesAtFullSize() {
        if (System.getenv("IA_ART_ROOT") != null) return
        // a hall floor made of 64 small groups, one 128 px tile (64 yd) each: about 20 tiles in the open map's view
        val fid = 1000003
        png(File(root, WmoMinimap.tileFile(fid)), 128, 128, SEAM_COLOR)
        val f = File(root, "wmominimap.json")
        val o = JSONObject(f.readText())
        val groups = o.getJSONObject("roots").getJSONObject("7801267").getJSONObject("groups")
        for (j in 0 until 8) for (i in 0 until 8) {
            val x0 = -455.0 + i * 64; val y0 = -622.0 + j * 64
            groups.put("${100 + j * 8 + i}", JSONObject().put("t", JSONArray().put(JSONArray(listOf(0, 0, fid, 128, 128))))
                .put("bb", JSONArray(listOf(x0, y0, -5.0, x0 + 64, y0 + 64, 80.0))))
        }
        f.writeText(o.toString())
        val d = doc(wx(-135.0, -342.0), wy(-135.0, -342.0))
        val v = map(false, 1240, 1000, d)
        waitRooms(v, d)
        val r = settle(v, 1240, 1000) { it.widths.size > 12 && it.widths.all { w -> w == 128 } }
        val drawn = r.widths
        System.getenv("IA_SEAM_SHOTS")?.let { dir -> File(dir).mkdirs()
            File(dir, "fullsize_openmap.png").outputStream().use { r.b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        assertTrue("many tiles in view (${drawn.size})", drawn.size > 12)
        assertEquals("every one at full size, none upscaled from half: $drawn", drawn.size, drawn.count { it == 128 })
        assertEquals("no hairline where the tiles meet", 0, hairline(r.b, hud = true))
    }

    @Test fun theGamesTilesMeetWithoutASeamOpenMap() {
        val r = seamCase(false, 1240, 1000)
        if (r.b.width == 1) return
        assertTrue("the tiles drew (${r.tiles})", r.tiles >= 2)
        assertEquals("no hairline where the tiles meet", 0, hairline(r.b, hud = true))
    }

    private fun noMapCase(compact: Boolean, w: Int, h: Int) {
        worldTiles()
        val d = doc(wx(-150.0, 150.0), wy(-150.0, 150.0))
        val v = map(compact, w, h, d)
        waitRooms(v, d)
        val r = settle(v, w, h) { it.painted > 0 || (it.texts.contains("No indoor map here yet") && outdoor(it.b) > 0.3) }
        assertEquals("1526: no painted city map", 0, r.painted)
        assertTrue("1526: the outdoor map around, not a dark block (outdoor ${outdoor(r.b)}, dark ${backing(r.b)})",
            outdoor(r.b) > 0.3 && backing(r.b) < 0.5)
        assertTrue("the note: on none of the game's art here (${r.texts})", r.texts.contains("No indoor map here yet"))
    }

    @Test fun indoorsWithNoMapSaysSoHome() = noMapCase(true, 520, 420)
    @Test fun indoorsWithNoMapSaysSoOpenMap() = noMapCase(false, 1240, 1000)

    @Test fun outdoorsNothingChanges() {
        // out of Ironforge's gates: Dun Morogh's map (the game's own word for where the player is), outdoors, still inside the city's rect
        val d = doc(wx(-150.0, 150.0), wy(-150.0, 150.0), indoors = false, mapID = 1426, zone = "Dun Morogh", rect = DUN_MOROGH_RECT)
        val v = map(true, 520, 420, d)
        waitRooms(v, d)
        val r = settle(v, 520, 420, ms = 800L) { false }
        assertEquals(0, r.tiles); assertEquals("outdoors: the outdoor map as before", 0, r.painted)
        assertTrue("outdoors: no indoor dark (${backing(r.b)})", backing(r.b) < 0.01)
        assertFalse(r.texts.contains("No indoor map here yet"))
        assertEquals("the outdoor width", Settings.minimapYd, v.minimapYdNow())
    }

    // ---------------------------------------------------------------- 1525: Ironforge and the Undercity by position

    /** the open map's framing for [d] (MapView.computeFrame: centre x, centre y, zoom, anchors) */
    private fun frameZoom(v: MapView, d: JSONObject): Float {
        val m = MapView::class.java.getDeclaredMethod("computeFrame", JSONObject::class.java, Double::class.javaPrimitiveType, Double::class.javaPrimitiveType)
            .apply { isAccessible = true }
        return (m.invoke(v, d, d.getDouble("x"), d.getDouble("y")) as FloatArray)[2]
    }

    private fun ringCase(compact: Boolean, w: Int, h: Int) {
        // the device read of 2026-11-24: on Ironforge's ring the add-on says "indoors": false (mapID 1455) - the art shows anyway
        val d = doc(wx(-350.0, -50.0), wy(-350.0, -50.0), indoors = false)
        val v = map(compact, w, h, d)
        waitRooms(v, d)
        val r = settleArt(v, w, h)
        assertTrue("the game's art for the hall by position, the game saying outdoors (${r.tiles} tiles)", r.tiles > 0)
        assertEquals("1526: no painted city map under it", 0, r.painted)
        assertFalse(r.texts.contains("No indoor map here yet"))
    }

    @Test fun theRingSaysOutdoorsAndTheArtStillShowsHome() = ringCase(true, 520, 420)
    @Test fun theRingSaysOutdoorsAndTheArtStillShowsOpenMap() = ringCase(false, 1240, 1000)

    @Test fun theRingIsFramedAsIndoorsAndTheGatesAreNot() {
        val ring = doc(wx(-350.0, -50.0), wy(-350.0, -50.0), indoors = false)
        val v = map(true, 520, 420, ring)
        waitRooms(v, ring)
        assertEquals("Home's map: the indoor width in the city", Settings.minimapIndoorYd, v.minimapYdNow())
        val open = map(false, 1240, 1000, ring)
        waitRooms(open, ring)
        val said = doc(wx(-350.0, -50.0), wy(-350.0, -50.0), indoors = true)
        assertEquals("the open map frames the ring as it frames a hall the game calls indoors", frameZoom(open, said), frameZoom(open, ring), 1e-3f)
        // out through the gates onto Dun Morogh's map: the outdoor map and width again
        val gates = doc(wx(-350.0, -50.0), wy(-350.0, -50.0), indoors = false, mapID = 1426, zone = "Dun Morogh", rect = DUN_MOROGH_RECT)
        v.update(gates, 0)
        assertEquals("out of the city: the outdoor width", Settings.minimapYd, v.minimapYdNow())
        val r = settle(v, 520, 420, ms = 800L) { false }
        assertEquals(0, r.tiles); assertEquals(0, r.painted)
        assertFalse(r.texts.contains("No indoor map here yet"))
    }

    @Test fun theUndercityShowsByPositionButNotTheRuinsAboveIt() {
        val uc = doc(UC_HALL[0], UC_HALL[1], indoors = false, mapID = 1458, zone = "Undercity", rect = UC_RECT)
        val v = map(true, 520, 420, uc)
        val r = settleArt(v, 520, 420)
        assertTrue("the Undercity's art by position (${r.tiles} tiles)", r.tiles > 0)
        assertEquals("1526: not its painted map", 0, r.painted)
        assertEquals(Settings.minimapIndoorYd, v.minimapYdNow())
        // the same yards on the surface: the Ruins of Lordaeron are Tirisfal's map, outdoors - never the city's underground art
        val ruins = doc(UC_HALL[0], UC_HALL[1], indoors = false, mapID = 1420, zone = "Tirisfal Glades", rect = TIRISFAL_RECT)
        val w = map(true, 520, 420, ruins)
        val q = settle(w, 520, 420, ms = 1_500L) { false }
        assertEquals("the Ruins: no Undercity art", 0, q.tiles)
        assertEquals("the Ruins: no Undercity painted map", 0, q.painted)
        assertTrue("the Ruins: no indoor dark (${backing(q.b)})", backing(q.b) < 0.01)
        assertFalse(q.texts.contains("No indoor map here yet"))
        assertEquals("the Ruins: the outdoor width", Settings.minimapYd, w.minimapYdNow())
    }

    @Test fun aGryphonLeavingIronforgeShowsNoCityArt() {
        // review of 1525: on a taxi taking off from the Great Forge the game still says Ironforge's map; by position is never on a taxi,
        // and the game's art gate said yes there (the city's art over the outdoor map)
        val d = doc(wx(-350.0, -50.0), wy(-350.0, -50.0), indoors = false).put("onTaxi", 1)
        val v = map(true, 520, 420, d)
        waitRooms(v, d)
        val r = settle(v, 520, 420, ms = 3_000L) { it.tiles > 0 }
        assertEquals("on a taxi: none of the city's art (${r.tiles} tiles)", 0, r.tiles)
        assertEquals("nor its painted map", 0, r.painted)
        assertEquals("the outdoor width", Settings.minimapYd, v.minimapYdNow())
    }

    // ---------------------------------------------------------------- 1526: no painted map, the plain indoor dark

    private fun shopCase(compact: Boolean, w: Int, h: Int) {
        // in Ironforge's built shop (its storey drawn with the hall group's game art): in the city on the world around it, not on the
        // painted city map (it was drawn under the room) nor a dark rectangle
        worldTiles()
        val d = doc(wx(-310.0, 0.0), wy(-310.0, 0.0))
        val v = map(compact, w, h, d)
        waitRooms(v, d)
        assertEquals(SHOP, pickedKey(v, d))
        val r = settleArt(v, w, h)
        assertEquals("1526: no painted city map under the shop", 0, r.painted)
        assertTrue("the game's art around it (${r.tiles} tiles)", r.tiles > 0)
        System.getenv("IA_SEAM_SHOTS")?.let { dir -> File(dir).mkdirs()
            File(dir, "shop_${if (compact) "home" else "openmap"}.png").outputStream().use { r.b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        // (Home's column is mostly the hall's art; the open map shows the world beside it - no scrim, no dark rectangle)
        if (!compact) assertTrue("1526: around it the outdoor map (outdoor ${outdoor(r.b)}, dark ${backing(r.b)})",
            outdoor(r.b) > 0.15 && backing(r.b) < 0.5)
        assertFalse(r.texts.contains("No indoor map here yet"))
    }

    @Test fun aBuiltShopSitsInTheCityOnTheWorldHome() = shopCase(true, 520, 420)
    @Test fun aBuiltShopSitsInTheCityOnTheWorldOpenMap() = shopCase(false, 1240, 1000)

    private fun stormwindCase(compact: Boolean, w: Int, h: Int) {
        // inside a Stormwind building with no indoor map of ours or the game's: as every other indoor map - the note, never Stormwind's
        // painted map nor a dark rectangle over the city
        val d = doc(SW_SPOT[0], SW_SPOT[1], indoors = true, mapID = 1453, zone = "Stormwind City", rect = SW_RECT)
        val v = map(compact, w, h, d)
        waitRooms(v, d)
        val r = settle(v, w, h) { it.painted > 0 || it.texts.contains("No indoor map here yet") }
        val q = settle(v, w, h, ms = 800L) { it.painted > 0 }
        assertEquals(0, q.tiles)
        assertEquals("1526: not Stormwind's painted map", 0, q.painted)
        assertTrue("1526: no dark rectangle (${backing(q.b)})", backing(q.b) < 0.01)
        assertTrue("the note: ${q.texts}", q.texts.contains("No indoor map here yet"))
    }

    @Test fun insideAStormwindBuildingIsAnOrdinaryIndoorMapHome() = stormwindCase(true, 520, 420)
    @Test fun insideAStormwindBuildingIsAnOrdinaryIndoorMapOpenMap() = stormwindCase(false, 1240, 1000)

    // ---------------------------------------------------------------- 1526: part of the world around it

    /** the open map zoomed out as far as it goes (the controls' zoom out, many times: the zone, or the world with its art) */
    private fun zoomOutAll(v: MapView, w: Int, h: Int) {
        frame(v, w, h)
        repeat(12) { v.controlsKey("PADLSHOULDER"); frame(v, w, h) }
    }

    /**
     * the hall's gaps: its box (150 x 200 yd) holds one 128 yd tile; the rest of the box is the city's own shape with no art - dark - and
     * outside the box the outdoor map. The open map out at the zone (the whole hall in view): dark only within the box (at most the
     * box's share over the tile's, by the tile's own pixels), the outdoor map all around; never a dark rectangle over the footprint
     */
    @Test fun theGapsAreDarkOnlyInTheCitysOwnShape() {
        if (System.getenv("IA_ART_ROOT") != null) return
        worldTiles()
        val d = doc(wx(-350.0, -50.0), wy(-350.0, -50.0))
        val v = map(false, 1240, 1000, d)
        waitRooms(v, d)
        zoomOutAll(v, 1240, 1000)
        val r = settle(v, 1240, 1000) { share(it.b, HALL_RED, 2) > 0.005 && outdoor(it.b) > 0.3 }
        System.getenv("IA_SEAM_SHOTS")?.let { dir -> File(dir).mkdirs()
            File(dir, "shape_openmap.png").outputStream().use { r.b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val n = r.b.width * r.b.height
        val art = share(r.b, HALL_RED, 2) * n; val dark = backing(r.b) * n
        assertTrue("the hall's art (${art.toInt()} px)", art > 500)
        assertTrue("1526: the outdoor map all around the city (${outdoor(r.b)})", outdoor(r.b) > 0.3)
        // the box is 150 x 200 yd, the tile 128 x 128: the gap is 0.83 of the tile's area; its edge a pixel's slack
        val gap = (150.0 * 200 - 128.0 * 128) / (128.0 * 128)
        val edge = 4 * Math.sqrt(art) * 2
        assertTrue("1526: the gap inside the hall's box is dark ($dark px)", dark > art * gap * 0.5)
        assertTrue("1526: dark only inside the city's own shape ($dark px; the box's gap is ${(art * gap).toInt()} px)", dark <= art * gap * 1.1 + edge)
        assertEquals("no painted city map", 0, r.painted)
    }

    /** a floor of [n] x [n] groups, one 128 px tile (64 yd) each from local ([x0], [y0]), in [root] (the zoomed-out city) */
    private fun floorOf(root: String, n: Int, x0: Double, y0: Double) {
        val fid = 1000004
        png(File(this.root, WmoMinimap.tileFile(fid)), 128, 128, SEAM_COLOR)
        val f = File(this.root, "wmominimap.json")
        val o = JSONObject(f.readText())
        val groups = o.getJSONObject("roots").getJSONObject(root).getJSONObject("groups")
        for (j in 0 until n) for (i in 0 until n) {
            val gx = x0 + i * 64; val gy = y0 + j * 64
            groups.put("${200 + j * n + i}", JSONObject().put("t", JSONArray().put(JSONArray(listOf(0, 0, fid, 128, 128))))
                .put("bb", JSONArray(listOf(gx, gy, -5.0, gx + 64, gy + 64, 80.0))))
        }
        f.writeText(o.toString())
    }

    private val cityMosaicDrawn = MapView::class.java.methods.firstOrNull { it.name == "getCityMosaicDrawn" }
    @Suppress("UNCHECKED_CAST")
    private fun planCache(v: MapView) = MapView::class.java.getDeclaredField("planCache").apply { isAccessible = true }.get(v) as Map<String, Bitmap>

    /**
     * zoomed out to the open map's widest in a city with a whole floor of the game's art (100 tiles: past the 64 the tiles stop at): the
     * city's art is still drawn (one picture of the floor, built off the UI thread, within its memory bound), the outdoor map shows
     * around the city, nothing dark (the art covers the shape), no seam, no painted map. Before: past 64 tiles nothing over the dark.
     */
    private fun wideCase(root: String, d: JSONObject, x0: Double, y0: Double, name: String) {
        if (System.getenv("IA_ART_ROOT") != null) return
        worldTiles()
        floorOf(root, 10, x0, y0)
        val v = map(false, 1240, 1000, d)
        waitRooms(v, d)
        settle(v, 1240, 1000) { it.tiles > 0 }                         // the default view: the tiles themselves
        zoomOutAll(v, 1240, 1000)
        frame(v, 1240, 1000)
        val firstMosaic = cityMosaicDrawn?.invoke(v)
        val began = System.currentTimeMillis()
        val r = settle(v, 1240, 1000, ms = 8_000L) { share(it.b, SEAM_COLOR, 6) > 0.03 && cityMosaicDrawn?.invoke(v) == true }
        val took = System.currentTimeMillis() - began
        System.getenv("IA_SEAM_SHOTS")?.let { dir -> File(dir).mkdirs()
            File(dir, "wide_$name.png").outputStream().use { r.b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val art = share(r.b, SEAM_COLOR, 6)
        assertTrue("1526: zoomed out, the city's art is drawn ($art of the frame)", art > 0.03)
        assertTrue("1526: the outdoor map around the city (${outdoor(r.b)})", outdoor(r.b) > 0.05)
        assertTrue("1526: no dark block (${backing(r.b)})", backing(r.b) < 0.01)
        assertEquals("no painted city map", 0, r.painted)
        // no seam across the floor: the only lines inside it are the player's arrow, one small blob (a seam is a line across it)
        val hl = hairlinePoints(r.b, hud = true)
        val cx = hl.map { it[0] }.average(); val cy = hl.map { it[1] }.average()
        assertTrue("no seam in the floor: ${hl.size} px, ${hl.take(12).map { it.toList() }}",
            hl.size < 80 && hl.all { Math.hypot(it[0] - cx, it[1] - cy) < 40 })
        // the floor's one picture: drawn, built off the UI thread (not in the first frame that asked for it), in time, within its bound
        assertTrue("the floor's one picture is drawn", cityMosaicDrawn?.invoke(v) == true)
        assertEquals("built off the UI thread: not drawn by the frame that asked for it", false, firstMosaic)
        assertTrue("it landed in time ($took ms)", took < 6_000L)
        val mosaics = planCache(v).filterKeys { it.startsWith("citymosaic:") }
        assertTrue("in the plan cache: $mosaics", mosaics.isNotEmpty())
        for ((k, b) in mosaics) assertTrue("$k: ${b.byteCount} bytes", b.byteCount <= 4L * 1024 * 1024)            // (IndoorCityArt.Mosaic.MAX_BYTES)
        val planBytes = MapView::class.java.getDeclaredField("planBytes").apply { isAccessible = true }.getLong(v)
        assertTrue("the plans' budget holds ($planBytes)", planBytes <= 24L * 1024 * 1024)
    }

    @Test fun zoomedOutIronforgeStillShowsItsArt() =
        wideCase("7801267", doc(wx(-312.0, 30.0), wy(-312.0, 30.0)), -632.0, -290.0, "ironforge")

    @Test fun zoomedOutTheUndercityStillShowsItsArt() =
        wideCase("7675285", doc(UC_HALL[0], UC_HALL[1], indoors = false, mapID = 1458, zone = "Undercity", rect = UC_RECT), -411.0, -167.0, "undercity")

    /**
     * the Ruins of Lordaeron's throne room: the game says indoors there, on Tirisfal's map, inside the Undercity's footprint - the normal
     * indoor map of the Ruins (the outdoor map, the note), never the Undercity's underground art nor any dark of it
     */
    @Test fun theRuinsThroneRoomIsNotTheUndercity() {
        worldTiles()
        val ruins = doc(UC_HALL[0], UC_HALL[1], indoors = true, mapID = 1420, zone = "Tirisfal Glades", rect = TIRISFAL_RECT)
        val v = map(true, 520, 420, ruins)
        waitRooms(v, ruins)
        val r = settle(v, 520, 420, ms = 3_000L) { it.tiles > 0 }
        assertEquals("the Ruins: none of the Undercity's art (${r.tiles} tiles)", 0, r.tiles)
        assertTrue("the Ruins: none of its dark (${backing(r.b)})", backing(r.b) < 0.01)
        assertEquals(0, r.painted)
        val q = settle(v, 520, 420) { it.texts.contains("No indoor map here yet") }
        assertTrue("an ordinary indoor map: the note (${q.texts})", q.texts.contains("No indoor map here yet"))
        assertEquals("the game's indoors: the indoor width", Settings.minimapIndoorYd, v.minimapYdNow())
        val open = map(false, 1240, 1000, ruins)
        waitRooms(open, ruins)
        val o = settle(open, 1240, 1000, ms = 3_000L) { it.tiles > 0 }
        assertEquals("the open map too", 0, o.tiles)
        assertTrue(backing(o.b) < 0.01)
    }

    @Test fun stormwindsStreetsAndOtherIndoorMapsKeepTheirLook() {
        // Stormwind's streets (the game says outdoors; Stormwind keeps the indoors gate): the outdoor map, no dark, no note
        val streets = doc(SW_SPOT[0], SW_SPOT[1], indoors = false, mapID = 1453, zone = "Stormwind City", rect = SW_RECT)
        val v = map(true, 520, 420, streets)
        waitRooms(v, streets)
        val r = settle(v, 520, 420, ms = 800L) { false }
        assertEquals(0, r.painted)
        assertTrue("the streets: no indoor dark (${backing(r.b)})", backing(r.b) < 0.01)
        assertFalse(r.texts.contains("No indoor map here yet"))
        // indoors outside every capital (a Kharanos inn, Dun Morogh): as every other indoor map - the note, no capital's dark
        val inn = doc(-5601.0, -531.0, indoors = true, mapID = 1426, zone = "Dun Morogh", rect = DUN_MOROGH_RECT)
        val w = map(true, 520, 420, inn)
        waitRooms(w, inn)
        val q = settle(w, 520, 420) { it.texts.contains("No indoor map here yet") }
        assertEquals(0, q.painted)
        assertTrue("outside the capitals: no capital's dark (${backing(q.b)})", backing(q.b) < 0.01)
        assertTrue("the note: ${q.texts}", q.texts.contains("No indoor map here yet"))
    }

    // ---------------------------------------------------------------- issue 741: a floor picked by hand, then the next room

    private val INN = "7801267_d0_r11"
    private val HOUSE = "7801267_d0_r12"

    /** a house and an inn of two floors each, in a row with the one-floor shop (house | inn | shop), no open air between them */
    private fun twoFloorRooms() {
        val b = File(root, "interiors/buildings/$BDIR"); val snap = File(root, "interiors/snapshots/$GEN")
        val mf = File(snap, "models_0.json"); val pf = File(snap, "places_0.json")
        val models = JSONObject(mf.readText()); val places = JSONObject(pf.readText())
        for ((key, r) in listOf(INN to doubleArrayOf(-340.0, -320.0, -10.0, 10.0), HOUSE to doubleArrayOf(-360.0, -340.0, -10.0, 10.0))) {
            File(b, "$key.grid").writeBytes(grid(20, 20) { _, _ -> true })
            png(File(b, "$key.png"), 40, 40, Color.rgb(120, 90, 60)); png(File(b, "${key}_up.png"), 40, 40, Color.rgb(60, 90, 120))
            val (m, p) = place(key, r, "$key.grid", 20, 20)
            val floors = m.getJSONArray("levels")
            floors.put(JSONObject(floors.getJSONObject(0).toString()).put("z0", 6).put("z1", 13).put("zlo", 7).put("zhi", 8).put("img", "$BDIR--${key}_up.png"))
            models.put(key, m); places.getJSONArray("0").put(p)
        }
        mf.writeText(models.toString()); pf.writeText(places.toString())
    }

    /** the player in the middle of the house (-350), the inn (-330) or the shop (-310) */
    private fun at(lx: Double) = doc(wx(lx, 0.0), wy(lx, 0.0))

    private fun privateOf(v: MapView, name: String): Any? = MapView::class.java.getDeclaredField(name).apply { isAccessible = true }.get(v)
    private fun heightsRead(v: MapView, key: String) = (privateOf(v, "gridCache") as Map<*, *>).containsKey(key)
    @Suppress("UNCHECKED_CAST")
    private fun slabs(v: MapView) = privateOf(v, "spine") as List<RectF>

    /** the open map's floor slabs in a new frame, the highest floor first: which have the gold rim (the floor shown) */
    private fun gold(v: MapView): List<Boolean> {
        val rims = frame(v, 1240, 1000).rims
        return slabs(v).map { r -> rims.last { it.first == r }.second == Color.parseColor("#FFD100") }
    }

    /** a finger on slab [i] (0 = the highest floor) */
    private fun tapSlab(v: MapView, i: Int) {
        val r = slabs(v)[i]
        for (a in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            val t = android.os.SystemClock.uptimeMillis()
            val e = android.view.MotionEvent.obtain(t, t, a, r.centerX(), r.centerY(), 0)
            v.dispatchTouchEvent(e); e.recycle()
        }
    }

    private fun lay(v: MapView, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    /** the open map in the inn (its height file read, the player on the ground floor), floor 2 picked by its slab */
    private fun pickedUpstairs(): MapView {
        twoFloorRooms()
        val inn = at(-330.0)
        val v = map(false, 1240, 1000, inn)
        waitRooms(v, inn)
        assertEquals(INN, pickedKey(v, inn))
        settle(v, 1240, 1000) { heightsRead(v, INN) }
        v.update(inn, 0)
        assertEquals("the ground floor, by the tracker", listOf(false, true), gold(v))
        tapSlab(v, 0)
        assertEquals("floor 2, picked by hand", listOf(true, false), gold(v))
        return v
    }

    /**
     * the crash ("Index: 1, Size: 1"): floor 2 picked in the inn, then a step into the one-floor shop. The room is the shop at once, its
     * height file is still being read (the looper does not run here, so it cannot have landed): the next frame drew floor 2 of the shop
     */
    private fun nextRoomCase(compact: Boolean, w: Int, h: Int) {
        if (System.getenv("IA_ART_ROOT") != null) return
        val v = pickedUpstairs()
        if (compact) { v.compact = true; lay(v, w, h); frame(v, w, h) }          // the big map closed again: Home's small one
        val shop = at(-310.0)
        v.update(shop, 0)
        assertEquals(SHOP, pickedKey(v, shop))
        assertFalse("its height file is not read yet", heightsRead(v, SHOP))
        frame(v, w, h)
        frameZoom(v, shop)                                                        // the automatic zoom's framing asks for the floor too
        val floor = MapView::class.java.declaredMethods.first { it.name == "floorBlend" }.apply { isAccessible = true }
            .invoke(v, placeHere.invoke(v, shop)) as FloatArray
        assertEquals("the shop's own floor", listOf(0f, 0f), floor.take(2))
    }

    @Test fun aPickedFloorDoesNotCrashTheNextRoomHome() = nextRoomCase(true, 520, 420)
    @Test fun aPickedFloorDoesNotCrashTheNextRoomOpenMap() = nextRoomCase(false, 1240, 1000)

    /** a pick left from the inn is none in the house next to it: not shown there, and the first tap on floor 2 picks it (it said "off") */
    @Test fun aPickLeftFromTheLastRoomNeverTurnsTheNextTapIntoOff() {
        if (System.getenv("IA_ART_ROOT") != null) return
        val v = pickedUpstairs()
        val house = at(-350.0)
        v.update(house, 0)
        assertEquals(HOUSE, pickedKey(v, house))
        assertFalse("its height file is not read yet", heightsRead(v, HOUSE))
        assertEquals("nobody picked a floor in this room", listOf(false, true), gold(v))
        tapSlab(v, 0)
        assertEquals("the first tap picks floor 2", listOf(true, false), gold(v))
        // its height file lands and the position goes on: the pick was made in this room, so it stays
        settle(v, 1240, 1000) { heightsRead(v, HOUSE) }
        repeat(3) { v.update(house, 0) }
        assertEquals("still floor 2", listOf(true, false), gold(v))
        tapSlab(v, 0)
        assertEquals("a second tap: automatic again", listOf(false, true), gold(v))
    }

    /** as before: a pick holds while the player walks about its room, and goes with the room; the log says each once */
    @Test fun aPickHoldsInItsRoomAndGoesWithIt() {
        if (System.getenv("IA_ART_ROOT") != null) return
        fun said() = org.robolectric.shadows.ShadowLog.getLogsForTag("WCMAP").map { it.msg }.filter { it.startsWith("map: floor") }
        org.robolectric.shadows.ShadowLog.clear()
        val v = pickedUpstairs()
        val inn = at(-330.0); val shop = at(-310.0); val hall = doc(wx(-150.0, 150.0), wy(-150.0, 150.0))
        repeat(5) { v.update(inn, 0); ShadowLooper.idleMainLooper(); frame(v, 1240, 1000) }
        assertEquals("held", listOf(true, false), gold(v))
        assertEquals(listOf("map: floor 2 of 2 picked by hand ($INN)"), said())
        // into the shop, its height file read: let go there, and automatic again back in the inn
        v.update(shop, 0); settle(v, 1240, 1000) { heightsRead(v, SHOP) }; v.update(shop, 0)
        v.update(inn, 0)
        assertEquals("let go in the next room", listOf(false, true), gold(v))
        assertEquals(2, said().size)
        // out into the hall (no room of ours): the same
        tapSlab(v, 0)
        assertEquals(listOf(true, false), gold(v))
        v.update(hall, 0); v.update(inn, 0)
        assertEquals("let go outside the rooms", listOf(false, true), gold(v))
        assertEquals("one line a change: ${said()}", 4, said().size)
    }

    /** review: a room whose height file cannot be read is never tracked: outside it its pick was kept, and floor 2 was on again at the next visit */
    @Test fun aPickInARoomWithNoHeightFileGoesWithItToo() {
        if (System.getenv("IA_ART_ROOT") != null) return
        twoFloorRooms()
        assertTrue(File(root, "interiors/buildings/$BDIR/$INN.grid").delete())
        val inn = at(-330.0); val hall = doc(wx(-150.0, 150.0), wy(-150.0, 150.0))
        val v = map(false, 1240, 1000, inn)
        waitRooms(v, inn)
        assertEquals(INN, pickedKey(v, inn))
        assertEquals("nothing says which floor", listOf(false, false), gold(v))
        tapSlab(v, 0)
        assertEquals("floor 2, picked by hand", listOf(true, false), gold(v))
        v.update(hall, 0); v.update(inn, 0)
        assertEquals("let go outside the rooms", listOf(false, false), gold(v))
    }

    // ---------------------------------------------------------------- the shots (the PC's own data)

    private class Spot(val name: String, val wx: Double, val wy: Double, val map: Int = 1455, val zone: String = "Ironforge",
                       val indoors: Boolean = true)

    @Test fun shots() {
        val out = System.getenv("IA_SHOTS_DIR")?.let { File(it) } ?: return
        if (System.getenv("IA_ART_ROOT") == null) return
        out.mkdirs()
        /** a map's own rect from the art set (worldmap/<id>/index.json: continent, top, bottom, left, right) */
        fun rectOf(id: Int) = JSONObject(File(root, "worldmap/$id/index.json").readText()).getJSONArray("rect").let { a -> DoubleArray(4) { a.getDouble(it + 1) } }
        // (name, world x, y, map, indoors): Ironforge's (the game says outdoors on its ring: by position), 1526's spot no art covers, the
        // Undercity (by position too) and a Stormwind building (the game's indoors)
        val spots = listOf(Spot("ring", -4840.0, -1140.0), Spot("great_forge", -4910.0, -940.0), Spot("entrance_hall", -4799.0, -889.0),
            Spot("shop", -5028.0, -1127.0), Spot("uncovered", -4970.0, -1100.0),
            Spot("undercity", 1590.0, 240.0, 1458, "Undercity", indoors = false), Spot("undercity_shop", 1639.8, 256.2, 1458, "Undercity", indoors = false),
            Spot("stormwind_building", -8793.2, 696.7, 1453, "Stormwind City", indoors = true),
            Spot("ruins_throne_room", 1640.0, 240.0, 1420, "Tirisfal Glades", indoors = true))
        val log = StringBuilder()
        for (sp in spots) for ((mode, size) in listOf("home" to intArrayOf(520, 420), "openmap" to intArrayOf(1240, 1000),
                "openmap_widest" to intArrayOf(1240, 1000))) {
            val name = sp.name
            if (mode == "openmap_widest" && name !in setOf("ring", "great_forge", "uncovered", "undercity", "undercity_shop", "ruins_throne_room")) continue
            val d = doc(sp.wx, sp.wy, indoors = sp.indoors, mapID = sp.map, zone = sp.zone, rect = rectOf(sp.map))
            val v = map(mode == "home", size[0], size[1], d)
            waitRooms(v, d)
            if (mode == "openmap_widest") zoomOutAll(v, size[0], size[1])
            // a few position ticks for the storey tracker, then the pictures
            val trackFromMap = MapView::class.java.getDeclaredMethod("trackFromMap", JSONObject::class.java).apply { isAccessible = true }
            for (i in 0 until 30) { trackFromMap.invoke(v, d); Thread.sleep(20); ShadowLooper.idleMainLooper(); frame(v, size[0], size[1]) }
            var last = -1; var still = 0
            var r = frame(v, size[0], size[1])
            val until = System.currentTimeMillis() + 8_000L
            while (System.currentTimeMillis() < until) {
                Thread.sleep(40); ShadowLooper.idleMainLooper(); r = frame(v, size[0], size[1])
                val k = r.tiles * 1000 + r.painted + (if (cityMosaicDrawn?.invoke(v) == true) 500 else 0)
                if (k == last) { if (++still >= 8) break } else still = 0
                last = k
            }
            File(out, "${name}_$mode.png").outputStream().use { r.b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val mosaicBytes = planCache(v).filterKeys { it.startsWith("citymosaic:") }.values.sumOf { it.byteCount.toLong() }
            log.append("$name $mode: room ${pickedKey(v, d)}, game tiles ${r.tiles}, mosaic ${cityMosaicDrawn?.invoke(v)} ($mosaicBytes bytes), painted ${r.painted}, " +
                "dark ${"%.3f".format(backing(r.b))}, texts ${r.texts.filter { it.length > 8 }}\n")
        }
        // fix 4's note on a building with no indoor map (the Thunderbrew Distillery in Kharanos: none in this capitals-only snapshot)
        val dm = JSONObject(File(root, "worldmap/1426/index.json").readText()).getJSONArray("rect")
        val (t, bt, l, rr) = (1..4).map { dm.getDouble(it) }
        val kx = -5601.0; val ky = -531.0
        val nd = JSONObject().put("type", "map").put("ok", true).put("mapID", 1426).put("zone", "Dun Morogh").put("subzone", "Kharanos")
            .put("x", (l - ky) / (l - rr)).put("y", (t - kx) / (t - bt)).put("cont", 0).put("inst", false).put("indoors", true)
            .put("wx", kx).put("wy", ky).put("facing", 0.5).put("rect", JSONObject().put("c", 0).put("t", t).put("b", bt).put("l", l).put("r", rr))
        for ((mode, size) in listOf("home" to intArrayOf(520, 420), "openmap" to intArrayOf(1240, 1000))) {
            val v = map(mode == "home", size[0], size[1], nd)
            waitRooms(v, nd)
            var r = frame(v, size[0], size[1])
            val until = System.currentTimeMillis() + 6_000L
            while (System.currentTimeMillis() < until) { Thread.sleep(40); ShadowLooper.idleMainLooper(); r = frame(v, size[0], size[1]) }
            File(out, "note_kharanos_$mode.png").outputStream().use { r.b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            log.append("note_kharanos $mode: room ${pickedKey(v, nd)}, texts ${r.texts.filter { it.length > 8 }}\n")
        }
        File(out, "shots.txt").writeText(log.toString())
    }
}
