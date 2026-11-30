package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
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
 * THE WORLD MAP ROOM'S ABANDON BURNS TOO (the user, 2026-11-30: "When abandoning a quest do a little animation of the spot burning up
 * and disappearing"), off-device: the REAL WorldMapRoomView on a made-up Elwynn Forest, its quest list out; the quest panel's Abandon
 * confirmed ([WorldMapRoomView.abandonSent], what its confirm calls once the taps went), then the game's quests document without the
 * quest. Frames at 0 %, 50 % and 100 % of [QuestBurn.TOTAL_MS] (and mid-burn). Checks: fire where its row stood mid-burn, the row under
 * it held while it burns, at the end the list as one that never had the quest; a refused abandon (questack abandon, ok false) then a
 * turn-in burns nothing. QB_SHOTS_DIR = the pictures' folder; QB_ART_ROOT = an art root (ui, fonts).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class WorldMapQuestBurnShotsTest {
    private val out: File? = System.getenv("QB_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var clock = 11_000_000L

    private fun art() {
        val root = File("build/tmp/qburn-art").absoluteFile
        System.getenv("QB_ART_ROOT")?.let { src ->
            for (d in listOf("ui", "fonts")) if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
        }
        val wm = File(root, "worldmap/1429").apply { mkdirs() }
        File(root, "worldmap/manifest.json").writeText(JSONObject().put("1429", JSONObject()).toString())
        File(wm, "index.json").writeText(JSONObject().put("uiMapID", 1429).put("name", "Elwynn Forest").put("mapType", 3).put("parent", 0)
            .put("w", 1002).put("h", 668).toString())
        val pic = File(wm, "base.webp")
        if (!pic.isFile) {
            val b = Bitmap.createBitmap(1002, 668, Bitmap.Config.ARGB_8888)
            Canvas(b).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 1002f, 668f, Color.rgb(74, 96, 52), Color.rgb(40, 58, 34), Shader.TileMode.CLAMP) })
            pic.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
    }

    private val log = listOf(7 to "Kobold Camp Cleanup", 33 to "Wolves Across the Border", 46 to "Bounty on Murlocs", 47 to "Gold Dust Exchange")
    private fun questsDoc(without: Int? = null): JSONObject {
        val a = JSONArray()
        for ((slot, q) in log.withIndex()) {
            if (q.first == without) continue
            a.put(JSONObject().put("id", q.first).put("title", q.second).put("zone", "Elwynn Forest").put("lv", 8).put("slot", slot + 1).put("watch", 1)
                .put("obj", JSONArray().put(JSONObject().put("t", "Kobold Vermin slain: 4/10").put("have", 4).put("need", 10))))
        }
        return JSONObject().put("list", a).put("plv", 9).put("maxQ", 25)
    }

    private fun frames(v: View, n: Int = 4): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until n) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16)); clock += 16
            ShadowLooper.idleMainLooper()
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        }
        return b
    }
    private fun until(v: View, t: Long): Bitmap = frames(v, ((t - clock) / 16L).toInt().coerceAtLeast(1))

    private fun room(without: Int? = null): WorldMapRoomView {
        art()
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = WorldMapRoomView(act)
        act.setContentView(v)
        v.fxClock = { clock }
        v.loadArt()
        val until = System.currentTimeMillis() + 10_000L
        while (!field<Boolean>(v, "artReady") && System.currentTimeMillis() < until) { ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        v.onQuests(questsDoc(without))
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        v.onShown()
        frames(v)
        val pic = System.currentTimeMillis() + 5_000L
        while (v.pictureBytes == 0L && System.currentTimeMillis() < pic) { ShadowLooper.idleMainLooper(); Thread.sleep(10); frames(v, 1) }
        frames(v, 20)
        return v
    }
    private fun <T> field(v: WorldMapRoomView, name: String): T {
        val f = WorldMapRoomView::class.java.getDeclaredField(name); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(v) as T
    }
    /** quest [id]'s row as last drawn (rowHits holds list indices: the list's rows give the quest) */
    private fun rowOf(v: WorldMapRoomView, id: Int): RectF? {
        val m = WorldMapRoomView::class.java.getDeclaredMethod("listRows").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val rows = m.invoke(v) as List<MapQuestBook.Row>
        val i = rows.indexOfFirst { it is MapQuestBook.Row.Quest && it.id == id }
        return field<ArrayList<Pair<RectF, Int>>>(v, "rowHits").firstOrNull { it.second == i }?.first?.let { RectF(it) }
    }
    private fun panel(v: WorldMapRoomView): RectF = RectF(field<RectF>(v, "panelR"))
    private fun save(name: String, b: Bitmap) {
        val d = out ?: return
        d.mkdirs()
        File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun warm(b: Bitmap, r: RectF): Int {
        var n = 0
        var y = r.top.toInt().coerceAtLeast(0)
        while (y < r.bottom.toInt().coerceAtMost(b.height)) {
            var x = r.left.toInt().coerceAtLeast(0)
            while (x < r.right.toInt().coerceAtMost(b.width)) {
                val p = b.getPixel(x, y)
                if (Color.red(p) > 200 && Color.green(p) in 80..245 && Color.blue(p) < 110) n++
                x += 2
            }
            y += 2
        }
        return n
    }
    private fun diff(a: Bitmap, b: Bitmap, r: RectF): Int {
        var n = 0
        var y = r.top.toInt().coerceAtLeast(0)
        while (y < r.bottom.toInt().coerceAtMost(a.height)) {
            var x = r.left.toInt().coerceAtLeast(0)
            while (x < r.right.toInt().coerceAtMost(a.width)) {
                val p = a.getPixel(x, y); val q = b.getPixel(x, y)
                if (Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q)) > 24) n++
                x += 2
            }
            y += 2
        }
        return n
    }

    @Test fun theWorldMapRoomRowBurns() {
        val v = room()
        val r46 = rowOf(v, 46)!!
        val r47 = rowOf(v, 47)!!
        val calm = warm(frames(v, 1), r46)
        v.abandonSent(46)                                        // the panel's confirm went out
        frames(v, 10)
        v.onQuests(questsDoc(without = 46))                      // the game dropped it
        val t0 = clock
        save("worldmap_burn_000.png", frames(v, 1))
        val held = rowOf(v, 47)!!
        assertTrue("while it burns the row under it holds its place (${r47.top} -> ${held.top})", Math.abs(held.top - r47.top) < 2f)
        val edge = until(v, t0 + QuestBurn.BURN_MS / 2); save("worldmap_burn_edge.png", edge)
        assertTrue("fire where the row stood mid-burn (${warm(edge, r46)} warm px, the row alone $calm)", warm(edge, r46) > calm + 40)
        save("worldmap_burn_050.png", until(v, t0 + QuestBurn.TOTAL_MS / 2))
        until(v, t0 + QuestBurn.TOTAL_MS)
        val end = frames(v, 10); save("worldmap_burn_100.png", end)
        val base = frames(room(without = 46), 2)
        val p = panel(v)
        assertTrue("at 100 % the list is as one that never had the quest (${diff(end, base, p)} px differ)", diff(end, base, p) < 30)
    }

    @Test fun aRefusedAbandonThenATurnInBurnsNothing() {
        val v = room()
        v.abandonSent(46)
        v.onQuestAck(JSONObject().put("type", "questack").put("op", "abandon").put("id", 46).put("ok", false).put("why", "still in log after 1 s"))
        frames(v, 10)
        v.onQuests(questsDoc(without = 46))
        frames(v, (QuestBurn.BURN_MS / 2 / 16).toInt())
        val now = frames(v, 1)
        val base = frames(room(without = 46), 2)
        val p = panel(v)
        assertTrue("nothing burns: as a list that never had it (${diff(now, base, p)} px differ)", diff(now, base, p) < 30)
    }
}
