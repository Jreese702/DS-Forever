package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import kotlin.math.abs

/**
 * r1557, THE WAY BACK TO THE BODY OFF THE DEVICE (the user, 2026-12-02: "I want the path back to my body to show with the polestar
 * pathing except with red arrows instead of blue"). The real HomeView and MapView in Polestar tracking, the same walk drawn twice:
 *  - alive, Polestar's walk to the quest: gold dots, light BLUE chevrons (as ever);
 *  - a ghost, the corpse Polestar's goal (MapView.polestarGoal), Polestar's walk to the corpse: the same dots, RED chevrons, no blue;
 * on Home's small map and on the map module opened full (the line the Map room's Polestar path would be: the Map room itself,
 * WorldMapRoomView, draws no route of any kind). Then the fallbacks: no Polestar route yet, or the quest's route still on hand (it
 * does not end at the corpse) -> straight to the corpse in red, never the quest's route; Vanilla -> straight, no GO.
 * The checks run always; the pictures only when CP_SHOTS_DIR is set (CP_ART_ROOT = an art root laid out like the app's).
 *   CP_SHOTS_DIR=<dir> CP_ART_ROOT=<root> gradlew :app:testModernDebugUnitTest --tests "*CorpsePathShotsTest*"
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CorpsePathShotsTest {
    private val out: File? = System.getenv("CP_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val ELWYNN = doubleArrayOf(-7939.583, -10254.166, 1535.4166, -1935.4166)      // t, b, l, r (continent 0)
    private val CORPSE = doubleArrayOf(0.56, 0.48)

    private fun blue(p: Int) = abs(Color.red(p) - 120) < 40 && abs(Color.green(p) - 200) < 40 && Color.blue(p) > 215
    private fun red(p: Int) = Color.red(p) > 215 && Color.green(p) < 110 && Color.blue(p) < 100

    private fun art() {
        val root = File("build/tmp/cp-art").absoluteFile
        System.getenv("CP_ART_ROOT")?.let { src ->
            for (d in listOf("ui", "fonts", "minimap", "worldmap", "seamless"))
                if (!File(root, d).isDirectory) File(src, d).takeIf { it.isDirectory }?.copyRecursively(File(root, d))
            if (!File(root, "icons.pak").isFile) File(src, "icons.pak").takeIf { it.isFile }?.copyTo(File(root, "icons.pak"))
        }
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, root)
    }
    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun mapDoc(ghost: Boolean) = JSONObject().put("ok", true).put("mapID", 1429).put("zone", "Elwynn Forest").put("subzone", "Goldshire")
        .put("x", 0.42).put("y", 0.62).put("facing", 2.4)
        .put("rect", JSONObject().put("c", 0).put("t", ELWYNN[0]).put("b", ELWYNN[1]).put("l", ELWYNN[2]).put("r", ELWYNN[3]))
        .also { if (ghost) it.put("ghost", true).put("corpse", JSONObject().put("x", CORPSE[0]).put("y", CORPSE[1])) }
    /** world (x, y) of a 0..1 place on Elwynn (PoiStore.Rect's swap: nx from world y, ny from world x) */
    private fun world(nx: Double, ny: Double) = doubleArrayOf(ELWYNN[0] - ny * (ELWYNN[0] - ELWYNN[1]), ELWYNN[2] - nx * (ELWYNN[2] - ELWYNN[3]))
    /** the walk both pictures draw: from the player north-east round a bend to [end] */
    private fun walk(end: DoubleArray): JSONObject {
        val p0 = world(0.42, 0.62); val p1 = world(0.47, 0.50); val p2 = world(end[0], end[1])
        return JSONObject().put("type", "pnavroute").put("legs", JSONArray().put(JSONObject().put("k", "walk").put("c", 0)
            .put("p", JSONArray(listOf(p0[0], p0[1], p1[0], p1[1], p2[0], p2[1])))))
    }

    @After fun forget() { Settings.polestarGuide = null }

    private class Page(val home: HomeView, val map: MapView, val room: WorldMapRoomView)
    private fun page(polestar: Boolean = true): Page {
        art()
        HomeSettings.init(app); Settings.init(app)
        Settings.polestarGuide = if (polestar) PolestarGuide.ON else PolestarGuide.OFF
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val top = FrameLayout(act)
        act.setContentView(top)
        val map = MapView(act); val cast = CastView(act) { }; val chat = ChatView(act) { }
        val holder = FrameLayout(act); holder.addView(map); holder.addView(cast); holder.addView(chat); top.addView(holder)
        val room = WorldMapRoomView(act).apply { visibility = View.GONE }
        top.addView(room)
        room.loadArt()
        for (i in 0 until 200) { Thread.sleep(10); ShadowLooper.idleMainLooper(); if (room.backdropRoot(1429) != null) break }
        map.worldArt = room.homeArt
        map.worldFull = { true }
        val home = HomeView(act, map, cast, chat) { }
        top.addView(home, FrameLayout.LayoutParams(W, H))
        home.borrow(); lay(home)
        return Page(home, map, room)
    }
    private fun feed(p: Page, ghost: Boolean) {
        val d = mapDoc(ghost)
        p.map.update(d, 0); p.room.update(d)
        p.home.tick(); settle(); lay(p.home)
    }
    private fun draw(home: HomeView): Bitmap {
        val bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        for (pass in 0..2) {
            val c = Canvas(bm); c.drawColor(Theme.ink); home.draw(c)
            ShadowLooper.idleMainLooper(); Thread.sleep(60); ShadowLooper.idleMainLooper()
        }
        return bm
    }
    /** blobs (>= 8 px) of [hue] pixels [with] has and [without] has not */
    private fun blobs(with: Bitmap, without: Bitmap, hue: (Int) -> Boolean): Int {
        val seen = BooleanArray(W * H)
        var n = 0
        for (y in 0 until H) for (x in 0 until W) {
            val i = y * W + x
            if (seen[i] || !hue(with.getPixel(x, y)) || hue(without.getPixel(x, y))) continue
            var size = 0
            val st = ArrayDeque<Int>(); st.add(i); seen[i] = true
            while (st.isNotEmpty()) {
                val j = st.removeLast(); val jx = j % W; val jy = j / W
                size++
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val kx = jx + dx; val ky = jy + dy
                    if (kx !in 0 until W || ky !in 0 until H) continue
                    val k = ky * W + kx
                    if (!seen[k] && hue(with.getPixel(kx, ky)) && !hue(without.getPixel(kx, ky))) { seen[k] = true; st.add(k) }
                }
            }
            if (size >= 8) n++
        }
        return n
    }
    private fun save(b: Bitmap, name: String) {
        val d = out ?: return
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun crop(p: Page, b: Bitmap): Bitmap {
        var x = p.map.left; var y = p.map.top
        var par = p.map.parent
        while (par is View && par !== p.home) { x += par.left; y += par.top; par = par.parent }
        val w = minOf(p.map.width, W - x); val h = minOf(p.map.height, H - y)
        return if (w > 0 && h > 0) Bitmap.createBitmap(b, x, y, w, h) else b
    }
    private val now get() = android.os.SystemClock.elapsedRealtime()

    /** alive: Polestar guiding the quest (the row holds), its walk; [full] = the map module opened */
    private fun questShot(full: Boolean): Pair<Bitmap, Bitmap> {
        val p = page()
        feed(p, ghost = false)
        if (full) { assertTrue(p.home.openMapModule()); settle(); lay(p.home) }
        val none = draw(p.home)
        p.map.polestar.tick(null, now, ps = true)
        p.map.polestar.onRoute(walk(CORPSE), now)
        settle(4)
        val with = draw(p.home)
        assertNull("alive: no corpse path", p.map.lastCorpseSrc)
        return none to with
    }
    /** a ghost: the corpse Polestar's goal (the GO), Polestar's walk to it; [full] = the map module opened */
    private fun corpseShot(full: Boolean): Triple<Page, Bitmap, Bitmap> {
        val p = page()
        feed(p, ghost = false)
        if (full) { assertTrue(p.home.openMapModule()); settle(); lay(p.home) }
        val none = draw(p.home)
        feed(p, ghost = true)
        val goal = p.map.polestarGoal()
        assertArrayEquals("a ghost: the corpse is Polestar's goal", doubleArrayOf(1429.0, CORPSE[0], CORPSE[1]), goal, 1e-9)
        val taps = p.map.polestar.tick(goal, now, p.map.polestarHolds())
        assertEquals("the GO sent to the corpse", PolestarNav.GO, taps.first())
        p.map.polestar.onRoute(walk(CORPSE), now)
        settle(4)
        val with = draw(p.home)
        assertEquals("Polestar's walk to the corpse drawn", CorpsePath.Src.POLESTAR, p.map.lastCorpseSrc)
        return Triple(p, none, with)
    }

    @Test fun homesSmallMapPolestarBlueThenTheCorpseRed() {
        val (none, quest) = questShot(full = false)
        val blueQ = blobs(quest, none, ::blue); val redQ = blobs(quest, none, ::red)
        assertTrue("alive: Polestar's walk wears blue chevrons ($blueQ)", blueQ >= 2)
        assertEquals("alive: no red chevrons", 0, redQ)
        val (p, none2, corpse) = corpseShot(full = false)
        val blueC = blobs(corpse, none2, ::blue); val redC = blobs(corpse, none2, ::red)
        assertTrue("a ghost: the walk to the body wears RED chevrons ($redC)", redC >= 2)
        assertEquals("a ghost: no blue chevrons", 0, blueC)
        save(quest, "1_home_small_polestar_blue"); save(corpse, "2_home_small_corpse_red")
        save(crop(p, quest), "1_home_small_polestar_blue_map"); save(crop(p, corpse), "2_home_small_corpse_red_map")
    }

    @Test fun theOpenMapPolestarBlueThenTheCorpseRed() {
        val (none, quest) = questShot(full = true)
        assertTrue("alive, the open map: blue chevrons", blobs(quest, none, ::blue) >= 2)
        assertEquals(0, blobs(quest, none, ::red))
        val (_, none2, corpse) = corpseShot(full = true)
        val redC = blobs(corpse, none2, ::red)
        assertTrue("a ghost, the open map: RED chevrons ($redC)", redC >= 2)
        assertEquals("a ghost, the open map: no blue chevrons", 0, blobs(corpse, none2, ::blue))
        save(quest, "3_open_map_polestar_blue"); save(corpse, "4_open_map_corpse_red")
    }

    @Test fun noCorpseRouteYetStraightInRedNeverTheQuestsRoute() {
        val p = page()
        feed(p, ghost = false)
        val none = draw(p.home)
        // Polestar's quest route still on hand (the row held), then the player dies: the quest's route does not end at the corpse
        p.map.polestar.tick(null, now, ps = true)
        p.map.polestar.onRoute(walk(doubleArrayOf(0.30, 0.30)), now)
        feed(p, ghost = true)
        assertFalse("the body first: the row's word held back", p.map.polestarHolds())
        val b = draw(p.home)
        assertEquals("the quest's route is not the corpse's: straight", CorpsePath.Src.STRAIGHT, p.map.lastCorpseSrc)
        assertTrue("red chevrons straight to the body", blobs(b, none, ::red) >= 1)
        assertEquals("the quest's blue route hidden while a ghost", 0, blobs(b, none, ::blue))
        save(b, "5_home_small_corpse_straight_meanwhile")
        // alive again: no corpse path, the quest's way back
        feed(p, ghost = false)
        draw(p.home)
        assertNull(p.map.lastCorpseSrc)
    }

    @Test fun vanillaStraightToTheBodyNoGo() {
        val p = page(polestar = false)
        feed(p, ghost = false)
        val none = draw(p.home)
        feed(p, ghost = true)
        assertNull("Vanilla: no Polestar GO", p.map.polestarGoal())
        val b = draw(p.home)
        assertEquals(CorpsePath.Src.STRAIGHT, p.map.lastCorpseSrc)
        assertTrue("red chevrons straight to the body", blobs(b, none, ::red) >= 1)
        save(b, "6_home_small_corpse_vanilla_straight")
    }

    // ---- cd1 (r1664; the user, 2026-12-09: "would it be possible to have the dead pathing use polestars paths instead of pointing
    // straight to my body?"; their pick: follow Polestar's own corpse run and say why). Polestar's death helper holds its arrow on the
    // faster of the corpse and the Spirit Healer (a dungeon's entrance for a corpse inside): Map.lua reads that held route and sends
    // the advice ("pdeath"); the map draws the route wherever it ends, red, and says why in one line.
    private fun adviceDoc(c: String, end: DoubleArray?, extra: (JSONObject) -> Unit = {}): JSONObject {
        val d = JSONObject().put("type", "pdeath").put("v", "cd1").put("c", c)
        end?.let { val w = world(it[0], it[1]); d.put("x", w[0]).put("y", w[1]).put("cn", 0) }
        extra(d)
        return d
    }

    @Test fun cd1PolestarHeldRunToTheSpiritHealerRedWithItsLine() {
        val p = page()
        feed(p, ghost = false)
        assertTrue(p.home.openMapModule()); settle(); lay(p.home)
        val none = draw(p.home)
        feed(p, ghost = true)
        val healer = doubleArrayOf(0.30, 0.40)
        // the corpse is the GO, but Polestar holds the Spirit Healer it found faster (its walk ends there, not at the corpse)
        p.map.polestar.tick(p.map.polestarGoal(), now, p.map.polestarHolds())
        p.map.polestar.death = CorpsePath.Advice.parse(adviceDoc("healer", healer) { it.put("s", 600).put("hy", 120).put("cy", 900) }, now)
        p.map.polestar.onRoute(walk(healer), now)
        settle(4)
        val b = draw(p.home)
        assertEquals("before cd1 this was STRAIGHT (the route does not end at the corpse): now Polestar's", CorpsePath.Src.POLESTAR,
            p.map.lastCorpseSrc)
        assertTrue("red chevrons along Polestar's walk", blobs(b, none, ::red) >= 2)
        assertEquals("no blue", 0, blobs(b, none, ::blue))
        assertEquals("Spirit Healer: faster, 10 min sickness", CorpsePath.note(p.map.polestar.deathNow(now)))
        save(b, "7_open_map_spirit_healer_red_with_line")
        save(crop(p, b), "7_open_map_spirit_healer_red_with_line_map")
    }

    @Test fun cd1PolestarHeldRunWithTheCorpseOffThisMap() {
        val p = page()
        feed(p, ghost = false)
        val none = draw(p.home)
        // a ghost whose corpse is in a dungeon (no corpse on this map): Polestar holds the entrance
        val d = mapDoc(false).put("ghost", true)
        p.map.update(d, 0); p.room.update(d); p.home.tick(); settle(); lay(p.home)
        val entrance = doubleArrayOf(0.70, 0.20)
        p.map.polestar.death = CorpsePath.Advice.parse(adviceDoc("corpse", entrance) { it.put("via", 1) }, now)
        assertNull("no quest GO while Polestar runs the corpse run", p.map.polestarGoal())
        p.map.polestar.onRoute(walk(entrance), now)
        settle(4)
        val b = draw(p.home)
        assertEquals("the corpse off this map: Polestar's held run still drawn", CorpsePath.Src.POLESTAR, p.map.lastCorpseSrc)
        assertTrue("red chevrons to the entrance", blobs(b, none, ::red) >= 2)
        assertEquals("Dungeon entrance: your body is inside", CorpsePath.note(p.map.polestar.deathNow(now)))
        save(b, "8_home_small_dungeon_entrance_red")
        // the advice goes (alive again): nothing drawn
        p.map.polestar.death = null
        feed(p, ghost = false)
        draw(p.home)
        assertNull(p.map.lastCorpseSrc)
    }
}
