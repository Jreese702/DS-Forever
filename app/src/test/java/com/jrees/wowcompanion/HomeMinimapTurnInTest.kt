package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * HOME'S SMALL MAP AND THE QUEST LOG (the user on test 1545):
 *  1. "Completed quests are not showing on my minimap in the home area unless I click into it (like just the gold ? On its own) if its
 *     not tracked specifically": an untracked quest ready to hand in draws the game's gold "?" on Home's small map, as on the open map.
 *  2. "the quests on the minimap take forever to update if it gets accepted it still shows on the minimap for like 30 seconds": the
 *     map's quest marks follow the Quests add-on's log document (0.25 s after QUEST_ACCEPTED / QUEST_TURNED_IN / QUEST_REMOVED), not
 *     the map's next full snapshot (the 15 s heartbeat; later after a fight). No new map document is fed between the steps below.
 *
 * The icon strip is a flat one (the "!" cell pure cyan, the "?" cell pure magenta), so a mark is counted by its colour. With
 * MMTURNIN_SHOTS_DIR set, [shots] renders Home's small map over the art root MMTURNIN_ART_ROOT (else the flat strip), its file names
 * tagged MMTURNIN_SHOTS_TAG (before / after).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeMinimapTurnInTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun art(root: File?) {
        val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, root)
        UiKit.root = UiKit.root
        MinimapTiles.refresh(); TerrainOverview.refresh()
    }

    @After fun noArt() = art(null)

    private val CELL = 16
    /** the poi_icons strip: every cell clear but the "!" (18, cyan) and the "?" (19, magenta) */
    private fun flatStrip(): Bitmap = Bitmap.createBitmap(CELL * 28, CELL, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.TRANSPARENT)
        for (x in 0 until CELL) for (y in 0 until CELL) { setPixel(18 * CELL + x, y, Color.CYAN); setPixel(19 * CELL + x, y, Color.MAGENTA) }
    }
    private fun strip(v: MapView, b: Bitmap) =
        MapView::class.java.getDeclaredField("iconSheetMemo").apply { isAccessible = true }.set(v, b)

    /** the map document: Dun Morogh, the player in the middle; [quests] its GetQuestsOnMap rows, [qg] the recorded givers, [on] map.me.on */
    private fun mapDoc(quests: JSONArray = JSONArray(), qg: JSONArray = JSONArray(), on: List<Int> = emptyList()) = JSONObject(
        """{"type":"map","ok":true,"mapID":1426,"zone":"Dun Morogh","subzone":"","x":0.5,"y":0.5,"cont":0,
        "wx":-5500.0,"wy":0.0,"facing":0.1,"rect":{"c":0,"t":-3500.0,"b":-7500.0,"l":2000.0,"r":-2000.0}}""")
        .put("quests", quests).put("qg", qg)
        .put("me", JSONObject().put("lvl", 10).put("race", 1).put("cls", 1).put("g", "Player-1-0001").put("on", JSONArray(on)))

    /** a ready quest's row: its turn-in [d] east of the player */
    private fun readyRow(id: Int, d: Double = 0.002) =
        JSONObject().put("questID", id).put("x", 0.5 + d).put("y", 0.5).put("done", true).put("tx", 0.5 + d).put("ty", 0.5)
    /** a giver the harvester recorded, [d] west of the player, offering [offer] */
    private fun giver(offer: Int, d: Double = 0.002) =
        JSONArray().put(JSONObject().put("x", 0.5 - d).put("y", 0.5).put("offer", JSONArray().put(offer)))

    /** the Quests add-on's log document: [log] (id, tracked, ready); a log entry's spot from [spots] */
    private fun questsDoc(vararg log: Triple<Int, Boolean, Boolean>, spots: Map<Int, Pair<Double, Double>> = emptyMap()): JSONObject {
        val a = JSONArray()
        for ((i, q) in log.withIndex()) {
            val e = JSONObject().put("id", q.first).put("title", "Quest ${q.first}").put("zone", "Dun Morogh").put("lv", 9).put("i", i + 1)
            if (q.second) e.put("watch", 1)
            if (q.third) e.put("done", true).put("ready", true)
            spots[q.first]?.let { e.put("x", it.first).put("y", it.second) }
            a.put(e)
        }
        return JSONObject().put("list", a).put("plv", 10).put("maxQ", 25).put("mapID", 1426)
    }

    private fun homeMap(compact: Boolean = true): MapView = MapView(app).apply {
        this.compact = compact
        MapView::class.java.getDeclaredField("zoom").apply { isAccessible = true }.setFloat(this, 3.0f)
    }

    private fun render(v: View, w: Int = 520, h: Int = 420): Bitmap {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    private fun count(b: Bitmap, col: Int): Int {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.count { Color.alpha(it) > 200 && Math.abs(Color.red(it) - Color.red(col)) < 40 &&
            Math.abs(Color.green(it) - Color.green(col)) < 40 && Math.abs(Color.blue(it) - Color.blue(col)) < 40 }
    }
    private fun questionMarks(b: Bitmap) = count(b, Color.MAGENTA)
    private fun bangs(b: Bitmap) = count(b, Color.CYAN)

    private fun markerIds(v: MapView, field: String): List<Int> {
        @Suppress("UNCHECKED_CAST")
        val list = MapView::class.java.getDeclaredField(field).apply { isAccessible = true }.get(v) as List<Any>
        return list.map { m -> m.javaClass.getDeclaredField("qid").apply { isAccessible = true }.getInt(m) }
    }

    // ---- 1. the untracked quest's "?"

    @Test fun anUntrackedQuestReadyToHandInShowsItsGoldQuestionMarkOnHomesSmallMap() {
        val v = homeMap()
        strip(v, flatStrip())
        v.update(mapDoc(quests = JSONArray().put(readyRow(500))), 0)
        v.onQuests(questsDoc(Triple(500, false, true), Triple(501, true, false)))      // 500 untracked and ready; 501 tracked
        val n = questionMarks(render(v))
        assertTrue("the gold \"?\" of untracked quest 500 on Home's small map ($n px)", n > 400)
    }

    @Test fun theOpenMapShowsItTooTheSameIcon() {
        val v = homeMap(compact = false)
        strip(v, flatStrip())
        v.update(mapDoc(quests = JSONArray().put(readyRow(500, 0.03))), 0)        // the open map is zoomed out: clear of the arrow
        v.onQuests(questsDoc(Triple(500, false, true), Triple(501, true, false)))
        val b = render(v, 1000, 800)
        assertTrue("the open map's \"?\" (${questionMarks(b)} px)", questionMarks(b) > 400)
    }

    @Test fun theTurnInsSwitchStillDecides() {
        val v = homeMap()
        strip(v, flatStrip())
        val layers = MapView::class.java.getDeclaredField("layers").apply { isAccessible = true }.get(v) as QuestLayers
        layers.toggle(QuestLayers.Layer.TURN_INS)
        try {
            v.update(mapDoc(quests = JSONArray().put(readyRow(500))), 0)
            v.onQuests(questsDoc(Triple(500, false, true)))
            assertEquals("Turn-ins off: no \"?\"", 0, questionMarks(render(v)))
        } finally { layers.toggle(QuestLayers.Layer.TURN_INS) }
    }

    @Test fun anUntrackedQuestInProgressStaysOffHomesSmallMap() {
        val v = homeMap()
        strip(v, flatStrip())
        v.update(mapDoc(quests = JSONArray().put(JSONObject().put("questID", 502).put("x", 0.502).put("y", 0.5))), 0)
        v.onQuests(questsDoc(Triple(502, false, false)))
        assertTrue("its objective is not a turn-in", 502 !in markerIds(v, "mkTurnIn"))
        assertEquals(0, questionMarks(render(v)))
    }

    // ---- 2. the log document, at once

    @Test fun anAcceptedQuestsGiverLosesItsBangWithTheLogDocument() {
        val v = homeMap()
        strip(v, flatStrip())
        v.update(mapDoc(qg = giver(700)), 0)                         // map.me.on: nothing yet
        v.onQuests(questsDoc(Triple(501, true, false)))
        assertTrue("before the accept: the giver's \"!\"", bangs(render(v)) > 400)
        v.onQuests(questsDoc(Triple(501, true, false), Triple(700, true, false)))       // accepted: 0.25 s later, no map snapshot yet
        assertEquals("the \"!\" goes with the log document", 0, bangs(render(v)))
    }

    @Test fun anAbandonedQuestsGiverGetsItsBangBackWithTheLogDocument() {
        val v = homeMap()
        strip(v, flatStrip())
        v.update(mapDoc(qg = giver(700), on = listOf(700)), 0)
        v.onQuests(questsDoc(Triple(700, true, false)))
        assertEquals(0, bangs(render(v)))
        v.onQuests(questsDoc())                                       // abandoned
        assertTrue("the \"!\" back with the log document", bangs(render(v)) > 400)
    }

    @Test fun aHandedInQuestsQuestionMarkGoesWithTheLogDocumentAndItsGiverDoesNotFlash() {
        val v = homeMap()
        strip(v, flatStrip())
        v.update(mapDoc(quests = JSONArray().put(readyRow(800)), qg = giver(800), on = listOf(800)), 0)
        v.onQuests(questsDoc(Triple(800, false, true)))
        render(v)
        assertTrue("ready: in the turn-ins", 800 in markerIds(v, "mkTurnIn"))
        v.onQuests(questsDoc())                                       // handed in
        val b = render(v)
        assertTrue("handed in: no \"?\" left", 800 !in markerIds(v, "mkTurnIn"))
        assertEquals(0, questionMarks(b))
        assertEquals("no \"!\" flash for the quest just handed in", 0, bangs(b))
    }

    @Test fun aJustTakenTrackedQuestsObjectiveShowsWithTheLogDocument() {
        val v = homeMap()
        strip(v, flatStrip())
        v.update(mapDoc(), 0)
        v.onQuests(questsDoc(Triple(702, true, false), spots = mapOf(702 to (0.503 to 0.5))))
        assertTrue("quest 702's objective at once", 702 in markerIds(v, "mkMid"))
    }

    @Test fun shots() {
        val dir = System.getenv("MMTURNIN_SHOTS_DIR")?.let { File(it) } ?: return
        val tag = System.getenv("MMTURNIN_SHOTS_TAG") ?: "after"
        dir.mkdirs()
        val root = System.getenv("MMTURNIN_ART_ROOT")?.let { File(it) }
        art(root)
        fun shoot(name: String, v: MapView) {
            render(v)
            val until = System.currentTimeMillis() + 1500
            while (System.currentTimeMillis() < until) { Thread.sleep(20); ShadowLooper.idleMainLooper() }
            val b = render(v)
            File(dir, "${tag}_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // the game's glyphs as stand-ins where the art root has no poi_icons strip: a gold "!" and a gold "?" with a dark outline
        val glyphs = Bitmap.createBitmap(64 * 28, 64, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 58f; typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = android.graphics.Paint.Align.CENTER
                color = Color.rgb(255, 209, 0)
            }
            val edge = android.graphics.Paint(fill).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 6f; color = Color.BLACK }
            for ((cell, t) in listOf(18 to "!", 19 to "?")) { c.drawText(t, cell * 64 + 32f, 54f, edge); c.drawText(t, cell * 64 + 32f, 54f, fill) }
        }
        fun map(): MapView = homeMap().also { if (root == null || !File(root, "ui/poi_icons.png").isFile) strip(it, glyphs) }
        // an untracked quest ready to hand in (500) beside a tracked one (501)
        val a = map()
        a.update(mapDoc(quests = JSONArray().put(readyRow(500, 0.003)).put(readyRow(501, -0.003))), 0)
        a.onQuests(questsDoc(Triple(500, false, true), Triple(501, true, true)))
        shoot("untracked_turnin", a)
        // a recorded giver's quest just accepted (the log document only)
        val b = map()
        b.update(mapDoc(qg = giver(700, 0.003)), 0)
        b.onQuests(questsDoc(Triple(501, true, false), Triple(700, true, false), spots = mapOf(700 to (0.5 to 0.503))))
        shoot("just_accepted", b)
    }
}
