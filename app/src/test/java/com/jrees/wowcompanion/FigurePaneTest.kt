package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.nio.file.Files
import java.time.Duration

/**
 * THE CHARACTER'S OWN PICTURE in the emblem's place, with made-up pictures: a red figure on a clear ground. Pictures of what is drawn only
 * when FIGURE_SHOTS_DIR is set (FIGURE_SHOTS_PICTURE = a raw 420 x 600 premultiplied ARGB file to show in the red one's place).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class FigurePaneTest {
    private val dir: File = Files.createTempDirectory("figure").toFile()
    private val store = FigureStore(dir)
    private val me = "Sample-Realm"
    private var redraws = 0
    private var pane = FigurePane(RuntimeEnvironment.getApplication(), store) { redraws++ }
    private val box = RectF(0f, 0f, 420f, 620f)
    private var emblems = 0
    private val taps = ArrayList<RectF>()

    @After fun clean() { FigureStep.resetForTest(); pane.end(); dir.deleteRecursively() }

    private fun who(name: String = "Sample") = CharWho(name, "", 34, "", "Druid", "DRUID", "Night Elf", "", "", 4, 3, true, true)
    private fun gear(chest: Int, look: Int? = chest * 10) = JSONObject().put("slots", JSONArray().put(JSONObject().put("slot", 5).put("id", chest).put("item", "Vest $chest").also { if (look != null) it.put("look", look) }))
    /** time goes by: the pane's own thread too */
    private fun later(ms: Long) { for (i in 0..7) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(if (i < 4) ms / 4 else 0L)); Thread.sleep(40) }; shadowOf(Looper.getMainLooper()).idle() }
    private fun red(): FigureMaker.Made {
        val own = System.getenv("FIGURE_SHOTS_PICTURE")?.let { File(it).readBytes() }
        val b = own?.let { java.nio.ByteBuffer.wrap(it).order(java.nio.ByteOrder.LITTLE_ENDIAN) }
        return FigureMaker.Made(IntArray(FigureMaker.W * FigureMaker.H) { i -> b?.getInt(i * 4) ?: if (i % FigureMaker.W in 150..270) 0xFFC02010.toInt() else 0 }, 1, emptyList())
    }
    private fun make() = store.due("").single().let { j -> store.made(j) { FigureStep.save(red(), it) }; j }

    /** true = the figure was drawn; [name]: kept as a picture when asked for */
    private var last: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private fun draw(name: String? = null): Boolean {
        taps.clear()
        last = Bitmap.createBitmap(420, 620, Bitmap.Config.ARGB_8888)
        val c = Canvas(last); c.drawColor(Color.BLACK)
        val ok = pane.draw(c, box, { emblems++ }) { r, _ -> taps += r }
        val out = System.getenv("FIGURE_SHOTS_DIR")
        if (out != null && name != null) File(out, "$name.png").outputStream().use { last.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return ok
    }
    private fun redAt(x: Int, y: Int) = last.getPixel(x, y).let { Color.red(it) > 150 && Color.blue(it) < 60 }

    /** the start screen after a restart: the game has told nobody, the outfit noted before still has its line in the setting */
    @Test fun theSettingBeforeTheGameTellsWho() {
        pane.note(me, who(), gear(1), false); later(4_000)
        store.failed(store.due("").single(), "2 files", listOf(FigureNeed(7, FigureKind.TEXTURE), FigureNeed(8, FigureKind.MODEL)), again = true)
        pane.end(); pane = FigurePane(RuntimeEnvironment.getApplication(), store) { }; later(20)
        assertEquals("Some art is not to be had yet, tries again", FigureSays.setting)
    }

    /** the app stays open over a game update: the picture made for the new build is the one that shows */
    @Test fun aGameUpdateWhileTheAppStaysOpen() {
        val game = File(dir, "game").apply { mkdirs() }
        fun build(b: String) = File(game, ".build.info").writeText("Branch!STRING:0|Active!DEC:1|Build Key!HEX:16|Product!STRING:0\neu|1|$b|wowf\n")
        RuntimeEnvironment.getApplication().getSharedPreferences("wow_forever", 0).edit().putString("game_path", game.path).apply()
        try {
            build("aa"); pane.note(me, who(), gear(1), false); later(4_000); draw(); later(20)
            build("bb"); val m = red(); store.made(store.due("bb").single()) { f -> FigureStep.save(m, f) }; later(400)
            assertTrue(draw()); assertNull("the new build's picture shows", FigureSays.line)
        } finally { RuntimeEnvironment.getApplication().getSharedPreferences("wow_forever", 0).edit().clear().apply() }
    }

    @Test fun fromTheEmblemToTheFigure() {
        pane.note(me, who(), gear(1), false)
        assertNull("not before the gear has settled", store.wish(me))
        assertEquals("The game has not told race and gear yet", FigureSays.line)
        later(4_000)
        assertEquals(1, store.wish(me)!!.worn.getValue(5).first)
        assertFalse("what is there is still being read: the emblem alone", draw()); later(20)
        assertTrue(draw("figure_noted")); assertEquals("the emblem, and why", "Comes the next time you start the game", FigureSays.line)
        make(); later(20)
        emblems = 0
        assertTrue(draw()); assertEquals("it fades in over the emblem", 1, emblems)
        later(400); emblems = 0
        assertTrue(draw("figure")); assertEquals(0, emblems); assertNull(FigureSays.line)
        if (System.getenv("FIGURE_SHOTS_PICTURE") == null) {
            assertTrue("the figure in the middle", redAt(210, 300)); assertFalse("its ground around it", redAt(40, 300))
            assertTrue("the whole height", redAt(210, 600))
        }
        assertTrue("no face picker: no button for it", taps.isEmpty())

        // new gear: the old figure stays a little smaller, with a line under it
        pane.note(me, who(), gear(2), false); later(4_000)
        assertTrue(draw("figure_old")); if (System.getenv("FIGURE_SHOTS_PICTURE") == null) assertFalse("room for the line", redAt(210, 605))
        // it cannot be drawn: the emblem
        store.failed(store.due("").single(), "item 2 (slot 5): a texture is not in the game's tables", emptyList(), again = false); later(20)
        emblems = 0; assertTrue(draw("figure_cannot")); assertEquals(1, emblems); assertEquals("Cannot be drawn: Vest 2", FigureSays.line)
        // the old gear again: its picture is still there
        pane.note(me, who(), gear(1), false); later(4_000)
        assertTrue(draw())
    }

    /** a build that draws during play: the line under the older picture says that the new one comes, and only then */
    @Test fun theOldPicturesLine() {
        pane.note(me, who(), gear(1), false); later(4_000); draw(); later(20); make(); later(400)
        pane.note(me, who(), gear(2), false); later(2_000); assertTrue(draw()); assertTrue(store.view(me, "").old)
        assertEquals("Updates at the next start", FigurePane.UPDATES); assertEquals(BottomTiles.FIGURE_SAYS, FigureSays.setting ?: BottomTiles.FIGURE_SAYS)
        assertTrue("nothing runs", Thread.getAllStackTraces().keys.none { it.name == "figure-live" })
        val was = LiveFigure.native
        try {
            LiveFigure.native = { _, _ -> object : FigureMaker.Native {
                override fun slim(m2: ByteArray) = null; override fun needs(desc: String, blobs: Array<ByteArray>) = null
                override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int) = null; override fun lastError() = "" } }
            assertTrue(LiveFigure.able(RuntimeEnvironment.getApplication()))
            pane.note(me, who(), gear(3), false); later(2_000); assertEquals("no game: the next start is true", "Updates at the next start", FigurePane.UPDATES)
            GameLife.started()
            pane.note(me, who(), gear(4), false); later(2_000); assertEquals("New picture on its way", FigurePane.UPDATES); assertEquals("New picture on its way", FigureSays.setting); assertTrue(draw("figure_coming"))
            // its room goes: nothing is left running
            pane.end(); for (i in 0 until 50) if (Thread.getAllStackTraces().keys.any { it.name == "figure-live" }) Thread.sleep(20)
            assertTrue(Thread.getAllStackTraces().keys.none { it.name == "figure-live" }); assertEquals("Updates at the next start", FigurePane.UPDATES)
        } finally { LiveFigure.native = was; GameLife.ended(0) }
    }

    @Test fun chooseYourLook() {
        pane.note(me, who(), gear(1), false); later(4_000); make(); draw(); later(400)
        var opened = 0
        pane.onChooseLook = { pane.openPick { opened++ } }
        assertTrue("nothing known to choose from: no button", draw()); assertTrue(taps.isEmpty())
        store.options(store.wish(me)!!, listOf(FigureRules.Option(31, listOf(1, 2, 3), 1), FigureRules.Option(32, listOf(9), 9)))
        store.wish("Other-Realm", store.wish(me)!!); later(20)
        assertTrue(draw("figure_choose")); assertEquals(1, taps.size)
        // the corner button, no words: 76 px drawn 12 in from the frame's corner, 104 for a finger; the picture keeps its whole height
        assertEquals(RectF(332f, 12f, 408f, 88f), pane.lookBox(box)); assertEquals(RectF(318f, -2f, 422f, 102f), taps[0])
        if (System.getenv("FIGURE_SHOTS_PICTURE") == null) assertTrue("no line under it", redAt(210, 605))
        // the page: a choice is kept at once and for this character only, B closes it
        pane.onChooseLook!!(); later(20); assertEquals(1, opened)
        val p = pane.pick!!; assertEquals("one allowed choice is none", 1, p.options.size)
        p.key("PADDRIGHT"); p.key("PADDRIGHT"); assertFalse(p.key("PAD1")); later(20)
        assertEquals("one choice for every option", listOf(2, 9), store.choices(me)); assertTrue(store.choices("Other-Realm").isEmpty())
        assertTrue(p.key("PAD2")); pane.closePick(); assertNull(pane.pick)
        assertTrue("the default face stays until the chosen one is drawn", draw("figure_choose_done")); assertEquals("the way back in stays", 1, taps.size)
        // the chosen face cannot be drawn: the emblem, but not without a way to choose again
        store.failed(store.due("").first { it.choices.isNotEmpty() }, "no", emptyList(), again = false); later(20)
        emblems = 0; assertTrue(draw("figure_choose_emblem")); assertEquals(1, emblems); assertEquals(1, taps.size)
        store.choose(me, emptyList()); later(20); assertTrue("reset: the first picture again", store.view(me, "").let { it.unchosen && !it.old && it.file != null })
        // another character: the page goes
        pane.onChooseLook!!(); later(20); pane.note("Third-Realm", who("Third"), gear(1), false); assertNull(pane.pick)
        assertNull("what the one before may choose says nothing about this one", pane.lookBox(box))
    }

    /** the room is left while the page is still being read: it does not come up behind the player's back */
    @Test fun aPageAskedForAndLeftStaysAway() {
        pane.note(me, who(), gear(1), false); later(4_000)
        store.options(store.wish(me)!!, listOf(FigureRules.Option(31, listOf(1, 2), 1)))
        pane.openPick { throw AssertionError("opened") }; pane.closePick(); later(20); assertNull(pane.pick)
        pane.openPick({ false }) { throw AssertionError("over something else") }; later(20); assertNull(pane.pick)
        var n = 0; pane.openPick { n++ }; later(20); assertNotNull(pane.pick); assertEquals(1, n)
    }

    /** a full disk is not the heads' fault; anything else is tried twice; the heads of the face before stay */
    @Test fun headsThatFail() {
        pane.note(me, who(), gear(1), false); later(4_000); make()
        val first = store.headsDue("").single(); store.headsMade(first, listOf(5)) { it.writeText("x") }
        store.choose(me, listOf(2)); make(); val k = store.headsDue("").single().key
        fun tryIt(e: Throwable) { store.begin(k); FigureStep.tried(store, k) { throw e } }
        repeat(3) { tryIt(java.io.IOException("full")); tryIt(FigureMaker.Low("low")); assertEquals(k, store.headsDue("").single().key) }
        tryIt(IllegalStateException("odd")); assertEquals(1, store.headsDue("").size)
        tryIt(IllegalStateException("odd")); assertTrue("not at every close", store.headsDue("").isEmpty())
        assertEquals(listOf(5), store.heads(me)!!.second)
        // a table that is not on the device may never come: the same
        store.choose(me, listOf(3)); make(); val t = store.headsDue("").single().key
        repeat(2) { assertTrue(FigureStep.begin(store, t)); FigureStep.tried(store, t) { throw FigureMaker.NoTable("no table") } }
        FigureStep.appExit(); assertTrue("the app's close does not take that mark away", store.headsDue("").isEmpty())
        try { FigureStep.save(IntArray(4), 2, 2, File(dir, "none/x.webp")); throw AssertionError("written") } catch (_: java.io.IOException) { }
    }

    /** opened, and too little is left to draw: the next return to the start screen does not open it all again */
    @Test fun lowMemoryAfterTheOpenRests() {
        FigureStep.resetForTest(); assertFalse(FigureStep.tooLittle(FigureMaker.OPEN_MB)); assertFalse(FigureStep.tooLittle(null)); assertFalse(FigureStep.resting)
        assertTrue(FigureStep.tooLittle(FigureMaker.OPEN_MB - 1)); assertTrue(FigureStep.resting)
    }

    @Test fun aFightAndAnotherCharacterWishNothing() {
        pane.note(me, who(), gear(1), true); later(60_000)
        assertNull(store.wish(me))
        pane.note("Other-Realm", who(), gear(1), false); later(60_000)
        assertNull("the document is another character's", store.wish("Other-Realm"))
        // no look told: the item's own, after the add-on had its time to ask
        pane.note(me, who(), gear(1, null), false); later(10_000)
        assertNull(store.wish(me))
        later(12_000); assertEquals(null, store.wish(me)!!.worn.getValue(5).second)
        pane.end(); assertFalse(draw()); assertNull(FigureSays.line)
    }
}
