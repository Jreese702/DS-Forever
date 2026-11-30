package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * ISSUE 636 (a Druid on 1.0.43: "Bare X: shows the game's default face action instead of Maul"; "ZR+X and ZR+Up: show the Caster spells,
 * or nothing. Pressing them still casts the Bear spells"): the real [CastView] band (Diamonds) in Bear Form in a fight, wired from the
 * add-on's padmap exactly as HomeView does it (onPadMap's fight faces, applyDpad's D-pad / trigger pictures, ids and ranks), held on the
 * bare layer and on ZR. Each must be pixel-for-pixel the band drawn with the pictures of what each press casts (the fixture's `casts`:
 * tools/dump_form_fight_fixture.py, the real add-on's router). FORM636_SHOTS_DIR: the renders (CLOCK_ART_ROOT: the art root).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeBarFormShotsTest {
    private val out: File? = System.getenv("FORM636_SHOTS_DIR")?.let { File(it).also { d -> d.mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val ww = 1240
    private val hh = 354

    @Before fun up() {
        System.getenv("CLOCK_ART_ROOT")?.let { root ->
            val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, File(root))
        }
        HomeSettings.init(app); CastSettings.init(app)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    private fun save(b: Bitmap, name: String) { out?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    /** the stub's icon for spell id x is 130000 + x; the shots use the game's real icons for the Druid's spells */
    private val real = mapOf(6807 to 132136, 33917 to 132135, 779 to 134296, 99 to 132121, 5176 to 136006, 8921 to 136096)
    private fun icon(id: Int) = real[id] ?: (130000 + id)

    private val fx: JSONObject by lazy {
        val f = listOf(File("../dsforever/src/test/resources/form-fixtures/issue636_druid.json"),
            File("dsforever/src/test/resources/form-fixtures/issue636_druid.json")).first { it.canRead() }
        var t = f.readText()
        for ((id, ic) in real) t = t.replace("\"i\": ${130000 + id}", "\"i\": $ic")
        JSONObject(t)
    }
    private fun map(k: String) = PadMapModel.parse(fx.getJSONObject(k).getJSONObject("padmap"))!!
    private fun casts(k: String): Map<Pair<Int, Int>, Int> = fx.getJSONObject(k).getJSONObject("casts").let { c ->
        c.keys().asSequence().associate { key -> key.split(":").let { (s, p) -> (s.toInt() to p.toInt()) } to c.getInt(key) }
    }

    /** the band with the game's own bar under it (Bear Form's bar: Wrath left on D-pad Left by WoW Defaults, the four fixed faces, the
     *  trigger layers empty: the caster's In-combat spells are the router's, nothing in the game's slots), on [rt] or the bare layer */
    private fun band(rt: Boolean, wire: (CastView) -> Unit): Bitmap {
        val cast = CastView(app) { }
        cast.layout = CastView.Layout.DIAMONDS
        cast.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
        cast.layout(0, 0, ww, hh)
        fun empty() = JSONArray().apply { for (p in 1..8) put(JSONObject().put("p", p).put("k", "")) }
        val bare = JSONArray().apply {
            put(JSONObject().put("p", 1).put("k", "spell").put("id", 5176).put("i", 136006))
            for (p in 2..4) put(JSONObject().put("p", p).put("k", ""))
            put(JSONObject().put("p", 5).put("k", "fixed").put("fx", "interact"))
            put(JSONObject().put("p", 6).put("k", "fixed").put("fx", "inspect"))
            put(JSONObject().put("p", 7).put("k", "fixed").put("fx", "back"))
            put(JSONObject().put("p", 8).put("k", "fixed").put("fx", "jump"))
        }
        val hud = JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1).put("pages", JSONArray().put(true).put(true).put(true))
            .put("L", JSONObject().put("n", bare).put("lt", empty()).put("rt", empty()).put("lr", empty())))
        cast.update(hud)
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }
        cast.update(hud)
        cast.update(JSONObject().put("hudS", JSONObject().put("g", 500.0).put("c", true)))
        wire(cast)
        CastView::class.java.getDeclaredMethod("onPad", Boolean::class.java, Boolean::class.java, Boolean::class.java, Boolean::class.java)
            .apply { isAccessible = true }.invoke(cast, false, rt, false, false)
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))                          // past the layer switch's focus flash
        cast.draw(Canvas(Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)))     // asks for the pictures' icons...
        for (i in 0 until 20) { Thread.sleep(25); ShadowLooper.idleMainLooper() }    // ...which load off the drawing thread
        val b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        cast.draw(c)
        return b
    }

    /** HomeView's own wiring of a padmap in a fight (onPadMap + applyDpad) */
    private fun home(map: PadMapModel.Map): (CastView) -> Unit = { cast ->
        cast.fightFace = HomeFightFace.icons(map)
        cast.fightFaceOn = HomeFightFace.on(map)
        cast.fightDpad = HomeFightFace.dpadIcons(map, map.fight)
        cast.fightIds = HomeFightFace.ids(map, map.fight)
        cast.fightItems = HomeFightFace.items(map, map.fight)
        cast.trigFights = HomeFightFace.trigFights(map, map.fight)
        cast.fightRanks = HomeFightFace.rankIds(map, map.fight)
        cast.trigRanks = HomeFightFace.trigRankIds(map, map.fight)
        cast.commands = HomeFightFace.commandIcons(map)
    }

    /** the pictures of what each press casts (the fixture's router), nothing else */
    private fun truth(k: String): (CastView) -> Unit = { cast ->
        val c = casts(k).filterValues { it > 0 }
        val faces = c.filterKeys { it.first == 1 && it.second >= 5 }.entries.associate { (sp, id) -> sp.second to icon(id) }
        cast.fightFace = faces
        cast.fightFaceOn = faces.isNotEmpty()
        cast.fightDpad = c.filterKeys { it.first == 1 && it.second <= 4 }.entries.associate { (sp, id) -> sp.second to icon(id) }
        cast.fightIds = c.filterKeys { it.first == 1 }.entries.associate { (sp, id) -> sp.second to id }
        cast.fightRanks = cast.fightIds
        cast.trigFights = c.filterKeys { it.first > 1 }.entries.associate { (sp, id) -> HomeFightFace.cmdKey(sp.first, sp.second) to (icon(id) to id) }
        cast.trigRanks = c.filterKeys { it.first > 1 }.entries.associate { (sp, id) -> HomeFightFace.cmdKey(sp.first, sp.second) to id }
    }

    private fun diff(a: Bitmap, b: Bitmap): Int {
        var n = 0
        for (x in 0 until a.width step 2) for (y in 0 until a.height step 2) if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    private fun layer(k: String, rt: Boolean, name: String) {
        val home = band(rt, home(map(k)))
        val want = band(rt, truth(k))
        save(home, "${name}_home")
        save(want, "${name}_casts")
        assertEquals("$name: Home's band is what each press casts (pixels that differ, every 2nd)", 0, diff(home, want))
    }

    @Test fun bearInAFightBareLayer() = layer("bearFight", rt = false, name = "bear_bare")

    @Test fun bearInAFightZr() = layer("bearFight", rt = true, name = "bear_zr")

    @Test fun casterInAFightBareLayer() = layer("casterFight", rt = false, name = "caster_bare")

    @Test fun casterInAFightZr() = layer("casterFight", rt = true, name = "caster_zr")
}
