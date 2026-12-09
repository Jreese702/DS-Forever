package com.jrees.wowcompanion

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * feat/levelsmith (PR 668 by tsnider92, rebased by us onto 1.0.49's Professions room): LEVELSMITH'S GUIDE CARD in the real room,
 * attached and drawn, its taps recorded instead of sent:
 *  - the card sits above the recipes of the shown category; Up from the first recipe reaches it;
 *  - A on the card: the guided recipe's category on the rail, the recipe chosen (its select tap) and the cursor on it;
 *  - B on the card goes Home like on any row (BLeadsHome; the room's onLeave), with no tap to the game;
 *  - Down from the card reaches the recipes, Up from the first recipe comes back.
 * With LS_SHOTS_DIR set, the card is drawn in English, Spanish and French into that folder (PROF_ART_ROOT = an art root).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ProfessionsGuideRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val M = ProfessionsModel
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val taps = ArrayList<Pair<String, Int>>()
    private var padN = 0
    private var left = 0
    private val out: File? = System.getenv("LS_SHOTS_DIR")?.let { File(it) }

    private val recipes = listOf(
        Triple(2881, "Light Leather", 1), Triple(3816, "Cured Light Hide", 1), Triple(3817, "Cured Medium Hide", 1),
        Triple(2152, "Light Armor Kit", 2), Triple(2165, "Medium Armor Kit", 2),
        Triple(7126, "Handstitched Leather Vest", 3), Triple(2160, "Embossed Leather Vest", 3))
    private fun slotOf(id: Int) = recipes.indexOfFirst { it.first == id } + 1

    @Before fun store() {
        Tr.init(app); Settings.init(app); Tr.setChoice(app, "en")
        System.getenv("PROF_ART_ROOT")?.let { root ->                    // the room's art for the pictures (as ProfessionsTrackFavShotsTest)
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
            UiKit.root = UiKit.root
        }
        val now = System.currentTimeMillis()
        val lw = JSONObject().put("pos", 1).put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150).put("main", true).put("craft", true)
        ProfessionsStore.onProf(JSONObject().put("type", "prof").put("v", "p29").put("list", JSONArray().put(lw))
            .put("open", 165).put("openListed", true).put("held", true).put("mode", "page").put("tabs", true)
            .put("ctl", JSONObject().put("page", 31).put("make:1", 5).put("space", 38).put("fav", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put(M.ROW_CTL, 1).put(M.ROW_SEL, 2).put(M.ROW_OPEN, 3))), now)
        val cats = JSONArray()
        for ((k, n) in listOf("Materials", "Armor Kits", "Chest").withIndex()) cats.put(JSONObject().put("id", k + 1).put("name", n).put("ord", k))
        val rs = JSONArray()
        for ((id, name, cat) in recipes) rs.put(JSONObject().put("id", id).put("name", name).put("cat", cat).put("diff", 2).put("slot", slotOf(id)))
        ProfessionsStore.onBook(JSONObject().put("type", "profrec").put("id", 165).put("name", "Leatherworking").put("rank", 92).put("max", 150)
            .put("cats", cats).put("r", rs), now)
        val p = JSONObject().put("prof", "Leatherworking").put("skill", 92).put("total", 300).put("done", false).put("n", 6).put("of", 31)
            .put("step", JSONObject().put("n", 8).put("to", 100).put("learned", true).put("rid", 2152).put("name", "Light Armor Kit"))
            .put("mats", JSONArray().put(JSONObject().put("id", 2318).put("name", "Light Leather").put("need", 8).put("have", 3)))
            .put("train", JSONObject().put("rank", "Journeyman").put("st", "ready").put("who", "Adele Fielder").put("zone", "Elwynn Forest"))
        ProfessionsStore.onGuide(JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", "").put("p", p))
    }

    /** the store is one object for the whole test run: the guide goes, or the rail room's tests would see the card */
    @After fun clean() {
        Tr.setChoice(app, "en")
        for (f in listOf("guide", "guideJson")) ProfessionsStore::class.java.getDeclaredField(f).apply { isAccessible = true }.set(ProfessionsStore, null)
    }

    /** Up until the card (it sits above the first recipe); the room's cursor starts on the chosen / remembered recipe */
    private fun toCard(v: ProfessionsView) {
        repeat(6) { if (!onCard(v)) press(v, "PADDUP") }
    }

    /** the room on screen on Leatherworking, Materials shown (not the guided recipe's category) */
    private fun room(): ProfessionsView {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val v = ProfessionsView(act)
        v.tapSink = { t -> taps.add(t.row to t.col); true }
        v.onLeave = { left++ }
        @Suppress("UNCHECKED_CAST")
        (field("railAt").get(v) as HashMap<Int, Int>)[165] = 1
        ProfessionsView::class.java.getDeclaredMethod("goTo", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(v, 165)
        act.setContentView(v)
        ShadowLooper.idleMainLooper()
        draw(v)
        taps.clear()
        return v
    }

    private fun field(name: String) = ProfessionsView::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun focus(v: ProfessionsView) = field("focus").get(v)?.toString() ?: "null"
    private fun onCard(v: ProfessionsView) = focus(v).contains("Guide")
    @Suppress("UNCHECKED_CAST")
    private fun rail(v: ProfessionsView) = ProfessionsView::class.java.getDeclaredMethod("railOf", ProfessionsModel.Book::class.java, List::class.java)
        .apply { isAccessible = true }.invoke(v, ProfessionsStore.book(165), ProfessionsModel.rail(ProfessionsStore.book(165)!!, ProfessionsStore.counts, true, ProfessionsModel.Filter())) as Int

    private fun draw(v: ProfessionsView, shot: String? = null) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        ShadowLooper.idleMainLooper()
        if (shot != null) out?.let { d -> d.mkdirs(); File(d, "$shot.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun press(v: ProfessionsView, k: String) {
        v.onPad(JSONObject().put("type", "profpad").put("k", k).put("n", ++padN))
        draw(v)
    }

    @Test fun theCursorStartsOnTheCardAndAPicksTheGuidedRecipe() {
        val v = room()
        assertEquals("Materials shown", 1, rail(v))
        toCard(v)
        taps.clear()
        assertTrue("Up reaches the card (${focus(v)})", onCard(v))
        draw(v, "1-card-materials-shown")
        press(v, "PAD1")
        assertEquals("A: the guided recipe's category (Armor Kits) shown", 2, rail(v))
        assertEquals("... the cursor on the guided recipe", "Rec(id=2152)", focus(v))
        assertTrue("... and the game's selection follows it ($taps)", taps.contains(M.ROW_SEL to slotOf(2152)))
        draw(v, "2-after-A")
    }

    @Test fun bOnTheCardGoesHomeLikeAnyRow() {
        val v = room()
        toCard(v)
        assertTrue(onCard(v))
        taps.clear()
        press(v, "PAD2")
        assertEquals("B on the card: Home (the room's leave), once", 1, left)
        assertTrue("... and no tap to the game ($taps)", taps.isEmpty())
    }

    @Test fun downLeavesTheCardAndUpComesBack() {
        val v = room()
        toCard(v)
        assertTrue(onCard(v))
        press(v, "PADDDOWN")
        assertTrue("Down: a recipe (${focus(v)})", focus(v).startsWith("Rec(id="))
        press(v, "PADDUP")
        assertTrue("Up from the first recipe: the card (${focus(v)})", onCard(v))
    }

    @Test fun theCardInSpanishAndFrench() {
        for (lang in listOf("es", "fr")) {
            Tr.setChoice(app, lang)
            val v = room()
            toCard(v)
            draw(v, "3-card-$lang")
            assertTrue(onCard(v))
        }
    }
}
