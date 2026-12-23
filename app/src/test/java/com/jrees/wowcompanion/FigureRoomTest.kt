package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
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
 * THE CHARACTER ROOM with its own picture (Settings > Bottom screen > Character picture): off = the room as it was, nothing noted or kept;
 * on without a picture = the same emblem; on with one (made up here: a red bar) = the figure in the doll's middle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class FigureRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val dir: File = Files.createTempDirectory("figure").toFile()
    private val store = FigureStore(dir)

    @Before fun start() { Settings.init(app); Settings.characterPicture = false; FigureStore.useForTest(store); GameUi.character = "Sample-Realm" }
    @After fun end() { Settings.characterPicture = false; FigureStore.useForTest(null); GameUi.character = null; dir.deleteRecursively() }

    private fun later(ms: Long) { for (i in 0..7) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(if (i < 4) ms / 4 else 0L)); Thread.sleep(40) }; shadowOf(Looper.getMainLooper()).idle() }
    private fun figureOf(v: CharacterView): Any? = CharacterView::class.java.getDeclaredField("figure").also { it.isAccessible = true }.get(v)

    private fun gear(v: CharacterView, chest: Int) = v.updateBags(JSONObject().put("equipped", JSONObject().put("slots", JSONArray()
        .put(JSONObject().put("slot", 5).put("name", "Chest").put("id", chest).put("item", "Vest").put("icon", 132637).put("quality", 1).put("look", chest * 10)))))
    private fun room() = CharacterView(app).also { v ->
        gear(v, 1)
        v.update(JSONObject().put("type", "character").put("combat", false).put("c", JSONObject().put("who", JSONObject().put("name", "Sample").put("lvl", 34)
            .put("cls", "Druid").put("clsFile", "DRUID").put("race", "Night Elf").put("raceId", 4).put("sex", 3).put("helm", true).put("cloak", true))))
    }
    private fun draw(v: CharacterView): Bitmap {
        val w = 1240; val h = 1007
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
        Canvas(b).also { it.drawColor(Theme.ink); v.draw(it) }
        return b
    }
    private fun reds(b: Bitmap): Int { var n = 0; for (y in 0 until b.height step 6) for (x in 0 until b.width step 6) b.getPixel(x, y).let { if (Color.red(it) > 170 && Color.green(it) < 50 && Color.blue(it) < 50) n++ }; return n }
    private fun make() { val j = store.due("").single(); store.made(j) { f -> FigureStep.save(FigureMaker.Made(IntArray(FigureMaker.W * FigureMaker.H) {
        if (it % FigureMaker.W in 100..320) 0xFFD01010.toInt() else 0 }, 1, emptyList()), f) } }

    /** the room's own art and icons come from another thread: drawn until nothing new arrives for a while */
    private fun settled(v: CharacterView): Bitmap {
        var last = draw(v); var still = 0
        for (i in 0 until 40) { later(20); val now = draw(v); if (now.sameAs(last)) { if (++still == 3) break } else still = 0; last = now }
        return last
    }
    /** to the pixel; where not, the message says which part of the room */
    private fun same(a: Bitmap, b: Bitmap) {
        if (a.sameAs(b)) return
        val r = android.graphics.Rect(a.width, a.height, 0, 0)
        for (y in 0 until a.height) for (x in 0 until a.width) if (a.getPixel(x, y) != b.getPixel(x, y)) { r.left = minOf(r.left, x); r.top = minOf(r.top, y); r.right = maxOf(r.right, x); r.bottom = maxOf(r.bottom, y) }
        fail("differs in $r")
    }

    @Test fun offIsTheRoomAsItWas() {
        val v = room(); later(30_000); draw(v)
        assertNull(figureOf(v)); assertTrue("nothing kept, nothing written", dir.list()!!.isEmpty())
        val off = settled(v)
        // on, with no picture yet: the emblem and one line that says why
        Settings.characterPicture = true; later(4_000)
        assertNotNull(figureOf(v)); assertNotNull(store.wish("Sample-Realm"))
        val on = settled(v); assertFalse("silence is what failed", off.sameAs(on)); assertEquals("Comes the next time you start the game", FigureSays.line)
        Settings.characterPicture = false; later(20)
        assertNull(figureOf(v)); same(off, draw(v))
    }

    @Test fun theFigureInTheMiddle() {
        Settings.characterPicture = true
        val v = room(); later(4_000)
        val before = reds(draw(v))
        make(); later(20); draw(v); later(400)
        val whole = reds(draw(v)); assertTrue("the figure: $whole", whole > before + 300)
        // new gear: the picture before, smaller, over its line; then what cannot be drawn: the emblem
        gear(v, 2); later(4_000)
        val old = reds(draw(v)); assertTrue("$old", old in before + 200 until whole)
        store.failed(store.due("").single(), "no", emptyList(), again = false); later(20)
        assertTrue(reds(draw(v)) <= before + 5); assertEquals("This outfit cannot be drawn", FigureSays.line)
        // switched off: the emblem at once, and the pictures stay for the next time
        gear(v, 1); later(4_000); draw(v); later(400); reds(draw(v)).let { assertTrue("back again, faded in: $it", it > before + 300) }
        Settings.characterPicture = false; later(20)
        assertEquals(before, reds(draw(v))); assertFalse(dir.list()!!.none { it.endsWith(".webp") })
    }

    /** Y opens the picker only where its button is shown: not over a question, not while the cursor is on a slot, not in a room that was left */
    @Test fun yIsThePickersOnlyWhereItSaysSo() {
        Settings.characterPicture = true
        val v = room(); later(4_000); make()
        store.options(store.wish("Sample-Realm")!!, listOf(FigureRules.Option(31, listOf(1, 2, 3), 1, List(6) { 0 }, "Face", listOf("", "", ""))))
        var seq = 0
        fun doc(key: String = "", ask: Boolean = false, box: Boolean = false) = v.update(JSONObject().put("type", "character").put("combat", false).put("c", JSONObject()
            .put("win", JSONObject().put("open", true).put("ctl", true)).put("eqs", JSONObject().put("row", "eqset").put("mon", 3).put("moff", 4).put("yes", 1).put("no", 2).put("box", box)
                .also { if (ask) it.put("ask", JSONObject().put("id", 1).put("n", "Tank").put("text", "Save?")) })
            .also { if (key.isNotEmpty()) it.put("pad", JSONObject().put("seq", ++seq).put("k", key)) }))
        fun picker() = (figureOf(v) as FigurePane).pick
        fun y(ask: Boolean = false, box: Boolean = false): Boolean { doc("PAD4", ask, box); draw(v); later(20); return picker() != null }
        doc(); later(20); draw(v); later(400); draw(v)
        // the question is up
        doc(ask = true); draw(v); assertFalse(y(ask = true))
        // it came in the same breath as the press, before a frame showed it
        doc(); draw(v); assertFalse(y(ask = true)); doc(); draw(v); assertFalse(y(box = true))
        // it comes while the page is still being read, or over the page
        doc(); draw(v); doc("PAD4"); draw(v); doc(ask = true); later(20); assertNull(picker())
        doc(); draw(v); assertTrue(y()); doc(ask = true); assertNull(picker())
        // the cursor on a slot whose card a finger closed: Y is the slot's
        doc(); draw(v)
        fun set(f: String, x: Any?) = CharacterView::class.java.getDeclaredField(f).also { it.isAccessible = true }.set(v, x)
        set("focusKey", "slot:5"); set("chosenSlot", null); draw(v)
        assertEquals("no button for it", false, CharacterView::class.java.getDeclaredField("lookShown").also { it.isAccessible = true }.get(v)); y(); assertNull(picker())
        v.touchedOut(); set("focusKey", null); set("chosenSlot", null); draw(v)
        // left at once: the page being read never comes up, whatever the way out
        doc("PAD4"); draw(v); v.stopAsking(); later(20); assertNull(picker())
        draw(v); assertTrue(y()); v.stopAsking(); assertNull(picker())
    }

    /** the controller has the room: Y on the figure opens the picker, the pad is the picker's then, the add-on's B closes it and not the room */
    @Test fun theFacePickerOverTheRoom() {
        Settings.characterPicture = true
        val v = room(); later(4_000); make()
        store.options(store.wish("Sample-Realm")!!, listOf(FigureRules.Option(31, listOf(1, 2, 3), 1, List(6) { 0 }, "Face", listOf("", "", "")), FigureRules.Option(32, listOf(9), 9)))
        var seq = 0
        fun doc(key: String = "", more: Boolean = false) = v.update(JSONObject().put("type", "character").put("combat", false).put("c", JSONObject()
            .put("win", JSONObject().put("open", true).put("ctl", true)).put("eqs", JSONObject().put("row", "eqset").put("more", more).put("mon", 3).put("moff", 4))
            .also { if (key.isNotEmpty()) it.put("pad", JSONObject().put("seq", ++seq).put("k", key)) }))
        fun picker() = (figureOf(v) as FigurePane).pick
        doc(); later(20); draw(v); later(400); draw(v)
        assertFalse("nothing of its own open", v.stepBackByTouch())
        doc("PAD4"); draw(v); later(20); assertNotNull("Y", picker()); draw(v)
        doc(more = true); assertNotNull(picker())
        for (k in listOf("PADDRIGHT", "PADDRIGHT", "PAD1")) { doc(k, more = true); draw(v) }
        later(20); assertEquals(listOf(2, 9), store.choices("Sample-Realm"))
        doc(more = false); assertNull("B", picker())
        // a finger on the B disc: one step back, the same
        doc("PAD4"); draw(v); later(20); assertNotNull(picker()); assertTrue(v.stepBackByTouch()); assertNull(picker())
        // leaving the room takes it along
        draw(v); doc("PAD4"); draw(v); later(20); assertNotNull(picker()); v.touchedOut(); assertNull(picker())
    }

    /** the character's name and realm came after its documents: the outfit is noted all the same */
    @Test fun aCharacterKnownLate() {
        Settings.characterPicture = true; GameUi.character = null
        val v = room(); later(4_000); assertNull(store.wish("Sample-Realm"))
        GameUi.character = "Sample-Realm"; v.figureWho(); later(4_000)
        assertNotNull(store.wish("Sample-Realm"))
    }
}
