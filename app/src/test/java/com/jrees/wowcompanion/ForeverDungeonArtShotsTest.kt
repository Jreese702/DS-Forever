package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * feat/forever-dungeon-art: OUR MAP OF A FOREVER DUNGEON from its own geometry, off-device. FDA_FILES names a folder of THIS PC's own
 * game files for the dungeon maps (outside the repo: the maps' root and obj0 ADTs, their placed WMOs' roots and groups, each named by
 * its fileDataID, a manifest.json of the tiles and an areas.json of the AreaTable's names), exactly what the device reads from the
 * player's install. The real [ForeverDungeonPlan.build] and [ForeverDungeonArt.render] make each map; it is then shown on the Map room's
 * Dungeons page through the real WorldMapRoomView. Without FDA_FILES the test does nothing (no game data in the repo). FDA_SHOTS_DIR =
 * the pictures' folder; FDA_ART_ROOT = an art root (ui, fonts: the player's own game fonts).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ForeverDungeonArtShotsTest {
    private val files: File? = System.getenv("FDA_FILES")?.let { File(it) }?.takeIf { it.isDirectory }
    private val out: File? = System.getenv("FDA_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private fun save(name: String, b: Bitmap) {
        val d = out ?: return
        d.mkdirs()
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun artRoot(): File {
        val root = File("build/tmp/fdart-art").absoluteFile
        System.getenv("FDA_ART_ROOT")?.let { src ->
            for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
        }
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
        val dst = File(root, DungeonAtlasStep.FILE)
        val src = listOf(File("../dsforever/src/test/resources/dungeon-fixtures/runtime.json"), File("dsforever/src/test/resources/dungeon-fixtures/runtime.json"))
            .first { it.isFile }
        dst.parentFile?.mkdirs(); src.copyTo(dst, overwrite = true)
        return root
    }

    private fun plan(name: String): ForeverDungeonPlan.Plan? {
        val f = files!!
        val man = JSONObject(File(f, "manifest.json").readText()).getJSONObject(name)
        val ts = man.getJSONArray("tiles")
        val tiles = (0 until ts.length()).map { ts.getJSONObject(it) }.filter { it.optBoolean("ok") }.map {
            ForeverDungeonPlan.Tile(it.getInt("col"), it.getInt("row"), File(f, it.getInt("root").toString()).readBytes(),
                File(f, it.getInt("obj0").toString()).takeIf { o -> o.isFile }?.readBytes(),
                it.optInt("tex").takeIf { t -> t != 0 }?.let { t -> File(f, t.toString()).takeIf { o -> o.isFile }?.readBytes() })
        }
        val aj = JSONObject(File(f, "areas.json").readText())
        val areas = aj.keys().asSequence().associate { k -> val a = aj.getJSONArray(k); k.toInt() to PlaceNames.Area(a.getString(0), a.getInt(1)) }
        val t0 = System.nanoTime()
        val p = ForeverDungeonPlan.build(tiles, { fid -> File(f, fid.toString()).takeIf { it.isFile }?.readBytes() }, areas)
        println("FDA plan $name: ${p?.nx}x${p?.ny} cells of ${p?.cell} yd in ${(System.nanoTime() - t0) / 1_000_000} ms; ground ${p?.count(ForeverDungeonPlan.Kind.GROUND)}" +
            " rooms ${p?.count(ForeverDungeonPlan.Kind.ROOM)} paved ${p?.count(ForeverDungeonPlan.Kind.PAVED)} water ${p?.count(ForeverDungeonPlan.Kind.WATER)}" +
            " steep ${p?.count(ForeverDungeonPlan.Kind.STEEP)} walls ${p?.wall?.count { it }} path ${p?.path?.count { it }} labels ${p?.labels?.map { it.name }}")
        if (p != null) {
            // each area's cells: how many, and their bounding box in fractions of the plan (to check the names' places)
            val by = HashMap<Int, IntArray>()
            for (j in 0 until p.ny) for (i in 0 until p.nx) {
                val a = p.zone[j * p.nx + i]; if (a == 0) continue
                val r = by.getOrPut(a) { intArrayOf(0, Int.MAX_VALUE, -1, Int.MAX_VALUE, -1, 0, 0) }
                r[0]++; r[1] = minOf(r[1], i); r[2] = maxOf(r[2], i); r[3] = minOf(r[3], j); r[4] = maxOf(r[4], j); r[5] += i; r[6] += j
            }
            for ((a, r) in by) println("FDA area $name $a ${areas[a]?.name}: ${r[0]} cells, x ${r[1] * 100 / p.nx}-${r[2] * 100 / p.nx}%, y ${r[3] * 100 / p.ny}-${r[4] * 100 / p.ny}%, centre ${r[5].toLong() * 100 / r[0] / p.nx}%,${r[6].toLong() * 100 / r[0] / p.ny}%")
            for (l in p.labels) println("FDA label $name ${l.name} at ${(p.ci(l.wy) * 100 / p.nx).toInt()}%,${(p.cj(l.wx) * 100 / p.ny).toInt()}%")
        }
        return p
    }

    private fun frames(v: View, k: Int = 4): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until k) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            ShadowLooper.idleMainLooper()
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        }
        return b
    }

    @Test fun ruinsOfLordaeronAndDalaran() {
        assumeTrue("FDA_FILES: this PC's own game files for the sample (never in the repo)", files != null)
        artRoot()
        for ((name, map, title) in listOf(Triple("lordaeron", 2999, "Ruins of Lordaeron"), Triple("dalaran", 2959, "City of Dalaran"))) {
            val p = plan(name) ?: continue
            assertTrue("$name: walkable ground read", p.kind.count { ForeverDungeonPlan.Kind.walkable(it) } > 1000)
            val t0 = System.nanoTime()
            val b = ForeverDungeonArt.render(p, title, emptyList(), UiKit.body, UiKit.body, seed = map.toLong())
            println("FDA art $name: ${(System.nanoTime() - t0) / 1_000_000} ms")
            save("${name}_map_1002x668.png", b)
            ForeverDungeonArt.save(map, b)
            // the skull's look only: two marks at MADE-UP spots (Forever's bosses are not placed yet), saved apart and never kept
            if (name == "lordaeron") {
                val l = p.labels
                val made = l.take(2).mapIndexed { i, lb -> ForeverDungeonArt.Mark(if (i == 0) "Rath'mael" else "The Baron", lb.wx - 18, lb.wy + 10) }
                save("${name}_style_preview_MADE_UP_skull_spots.png", ForeverDungeonArt.render(p, title, made, UiKit.body, UiKit.body, seed = map.toLong()))
            }
        }
        // the Dungeons page with Ruins of Lordaeron shown
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = WorldMapRoomView(act)
        act.setContentView(v)
        v.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while (v.dungeons.atlas.shipped == 0 && System.currentTimeMillis() < until) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        v.onShown()
        frames(v, 6)
        // his map for his four (SreyesMaps), ours / the plan for every other Forever dungeon (dfc: no map of ours made on this PC)
        for ((id, shot) in listOf("lordaeron" to "lordaeron_dungeons_page.png", "dalaran" to "dalaran_dungeons_page.png",
                "thanes" to "thanes_dungeons_page.png", "wetdig" to "wetdig_dungeons_page.png", "dfc" to "dfc_dungeons_page.png")) {
            val d = v.dungeons.atlas.byId(id) ?: continue
            v.dungeons.openOn(d, auto = false)
            save(shot, frames(v, 4))
        }
    }
}
