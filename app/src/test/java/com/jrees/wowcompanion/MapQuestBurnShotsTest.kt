package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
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
 * THE MAP MODULE'S ABANDON BURNS TOO (the user, 2026-11-30: "When abandoning a quest do a little animation of the spot burning up and
 * disappearing"), off-device: the REAL MapView list (Home's map module opened full, as the Map room's), its quest panel's Abandon
 * confirmed ([MapView.abandonSent], what the panel's confirm calls), then the game's quests document without the quest. Frames at 0 %,
 * 50 % and 100 % of [QuestBurn.TOTAL_MS] (and mid-burn). Checks: fire where the row stood mid-burn, the rows under it held in place
 * while it burns, and at the end the list is as a list that never had the quest; a refused abandon (questack abandon, ok false) and a
 * quest that leaves with no abandon under way burn nothing. QB_SHOTS_DIR = the pictures' folder; QB_ART_ROOT = an art root.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MapQuestBurnShotsTest {
    private val out: File? = System.getenv("QB_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var clock = 9_000_000L

    private class Q(val id: Int, val title: String, val zone: String, val lv: Int, val obj: String?)
    private val log = listOf(
        Q(7, "Kobold Camp Cleanup", "Elwynn Forest", 7, "Kobold Vermin slain: 4/10"),
        Q(33, "Wolves Across the Border", "Elwynn Forest", 6, "Tough Wolf Meat: 3/8"),
        Q(46, "Bounty on Murlocs", "Elwynn Forest", 10, "Torn Murloc Fin: 2/8"),
        Q(47, "Gold Dust Exchange", "Elwynn Forest", 9, "Gold Dust: 5/10"),
        Q(60, "Kobold Candles", "Elwynn Forest", 8, "Large Candle: 1/8"),
    )

    private fun questsDoc(without: Int? = null): JSONObject {
        val a = JSONArray()
        for ((slot, q) in log.withIndex()) {
            if (q.id == without) continue
            val e = JSONObject().put("id", q.id).put("title", q.title).put("zone", q.zone).put("lv", q.lv).put("slot", slot + 1).put("watch", 1)
            if (q.obj != null) e.put("obj", JSONArray().put(JSONObject().put("t", q.obj)))
            a.put(e)
        }
        return JSONObject().put("type", "quests").put("plv", 9).put("list", a)
            .put("me", JSONObject().put("n", "Brightwater").put("c", "SHAMAN").put("cl", "Shaman"))
    }
    private fun mapDoc() = JSONObject().put("ok", true).put("mapID", 1429).put("zone", "Elwynn Forest").put("subzone", "Goldshire")
        .put("x", 0.42).put("y", 0.65).put("facing", 0.0)

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    /** [n] frames 16 ms apart (the list's glide and the burn's clock both step) */
    private fun frames(v: MapView, n: Int = 45): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (i in 0 until n) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16)); clock += 16
            ShadowLooper.idleMainLooper()
            val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c)
        }
        return b
    }
    /** frames until the burn's clock reaches [t] */
    private fun until(v: MapView, t: Long): Bitmap = frames(v, ((t - clock) / 16L).toInt().coerceAtLeast(1))

    private fun map(without: Int? = null): MapView {
        System.getenv("QB_ART_ROOT")?.let { root -> ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.OFF
        val v = MapView(app)
        v.compact = false; v.showHeader = false; v.padHints = true
        v.fxClock = { clock }
        v.update(mapDoc(), 0L)
        v.onQuests(questsDoc(without))
        lay(v); frames(v); v.hostStart(); frames(v)
        return v
    }
    private fun rowOf(v: MapView, key: Int): RectF? {
        val f = MapView::class.java.getDeclaredField("trackerHits"); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") val hits = f.get(v) as List<Pair<RectF, MapList.Item>>
        return hits.firstOrNull { it.second.key == key && it.second !is MapList.Item.Section }?.first?.let { RectF(it) }
    }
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

    @Test fun theMapListRowBurns() {
        val v = map()
        val r46 = rowOf(v, 46)!!
        val r47 = rowOf(v, 47)!!
        val calm = warm(frames(v, 2), r46)                       // (the row's own warm pixels: its yellow words)
        v.abandonSent(46)                                        // the panel's confirm went out
        frames(v, 10)
        v.onQuests(questsDoc(without = 46))                      // the game dropped it
        val t0 = clock
        save("map_burn_000.png", frames(v, 1))
        val held = rowOf(v, 47)!!
        assertTrue("while it burns the row under it holds its place (${r47.top} -> ${held.top})", Math.abs(held.top - r47.top) < 2f)
        val edge = until(v, t0 + QuestBurn.BURN_MS / 2); save("map_burn_edge.png", edge)
        assertTrue("fire where the row stood mid-burn (${warm(edge, r46)} warm px, the row alone ${calm})", warm(edge, r46) > calm + 40)
        save("map_burn_050.png", until(v, t0 + QuestBurn.TOTAL_MS / 2))
        until(v, t0 + QuestBurn.TOTAL_MS)
        val end = frames(v, 40); save("map_burn_100.png", end)     // (the glide settles)
        val plain = map(without = 46)
        val base = frames(plain, 2)
        val list = RectF(0f, r46.top - 300f, r46.right, r46.bottom + 400f)
        assertTrue("at 100 % the list is as one that never had the quest (${diff(end, base, list)} px differ)", diff(end, base, list) < 30)
    }

    @Test fun aRefusedAbandonOrATurnInBurnsNothing() {
        val v = map()
        val r46 = rowOf(v, 46)!!
        v.abandonSent(46)
        v.onQuestAck(JSONObject().put("type", "questack").put("op", "abandon").put("id", 46).put("ok", false).put("why", "still in log after 1 s"))
        frames(v, 10)
        v.onQuests(questsDoc(without = 46))                      // later turned in: no abandon under way
        val mid = frames(v, (QuestBurn.BURN_MS / 2 / 16).toInt())
        assertTrue("no fire (${warm(mid, r46)} warm px)", warm(mid, r46) < 6 || rowOf(v, 47)?.let { Math.abs(it.top - r46.top) < 40f } == true)
        val plain = map(without = 46)
        val base = frames(plain, 2)
        frames(v, 40)
        assertTrue("as a list that never had it", diff(frames(v, 1), base, RectF(0f, r46.top - 300f, r46.right, r46.bottom + 400f)) < 30)
    }
}
