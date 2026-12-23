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

    /** the art root before ANY test draws (the kit's pictures are cached at the first draw); only for the pictures ([shots]) */
    @Before fun art() { if (System.getenv("FIGURE_SHOTS_DIR") != null) System.getenv("THEME_ART_ROOT")?.let { r -> ArtHarvest::class.java.getDeclaredField("rootDir").also { it.isAccessible = true }.set(null, File(r)) } }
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

    private fun field(v: CharacterView, f: String) = CharacterView::class.java.getDeclaredField(f).also { it.isAccessible = true }
    private fun choices() = store.options(store.wish("Sample-Realm")!!, listOf(FigureRules.Option(31, listOf(1, 2, 3), 1, List(6) { 0 }, "Face", listOf("", "", "")))).also { store.wish("Other-Realm", store.wish("Sample-Realm")!!) }     // (a wish tells the room)
    /** every stop of the page and where each D-pad press leads from it ("slot:1 PADDRIGHT" -> its key, "-" = nowhere) */
    private fun moves(v: CharacterView): Map<String, String> {
        val stops = (field(v, "focusables").get(v) as List<*>).map { it!! }
        val key = stops[0].javaClass.getDeclaredField("key").also { it.isAccessible = true }
        val go = CharacterView::class.java.declaredMethods.single { it.name == "nearest" }.also { it.isAccessible = true }
        return stops.flatMap { s -> listOf("PADDUP", "PADDDOWN", "PADDLEFT", "PADDRIGHT").map { p -> "${key.get(s)} $p" to (go.invoke(v, s, p)?.let { key.get(it) as String } ?: "-") } }.toMap()
    }

    /** the look button stands between Head and Hands: every other move of the D-pad is the one it was, card or no card in the middle */
    @Test fun theDpadWithTheLookButton() {
        val v = room(); later(20); field(v, "active").set(v, true)
        fun at(slot: Int?) { field(v, "focusKey").set(v, slot?.let { "slot:$it" }); field(v, "chosenSlot").set(v, slot); draw(v) }
        at(null); val none = moves(v); at(1); assertEquals(none, moves(v))
        fun row(m: Map<String, String>, k: String) = listOf("PADDUP", "PADDDOWN", "PADDLEFT", "PADDRIGHT").joinToString(" ") { m.getValue("$k $it").removePrefix("slot:") }
        // up, down, left, right from every slot
        val table = mapOf(
            1 to "tab:0 2 - 10", 2 to "1 3 - 6", 3 to "2 15 - 7", 15 to "3 5 - 8", 5 to "15 4 - 11", 4 to "5 19 - 12", 19 to "4 9 - 16", 9 to "19 - - 16",
            10 to "tab:0 6 1 small:0", 6 to "10 7 2 small:0", 7 to "6 8 3 small:0", 8 to "7 11 15 small:0", 11 to "8 12 5 small:0", 12 to "11 13 4 small:0",
            13 to "12 14 18 small:0", 14 to "13 - 18 small:0", 16 to "19 - 9 17", 17 to "19 - 16 18", 18 to "13 - 17 14")
        assertEquals(table, table.keys.associateWith { row(none, "slot:$it") })
        assertEquals(listOf("slot:1", "slot:10", "slot:10", "small:0", "small:0", "small:1"), (0..5).map { none["tab:$it PADDDOWN"] })

        Settings.characterPicture = true; later(4_000); at(null); later(20); draw(v)
        assertEquals("nothing known to choose from: no button, no stop", none, moves(v))
        choices(); later(20); draw(v)
        val want = none + mapOf("slot:1 PADDRIGHT" to "look", "slot:10 PADDLEFT" to "look",
            "look PADDLEFT" to "slot:1", "look PADDRIGHT" to "slot:10", "look PADDUP" to "tab:0", "look PADDDOWN" to "slot:6")
        at(null); assertEquals(want, moves(v))
        for (s in listOf(1, 10, 5)) { at(s); assertEquals("its card in the middle", want, moves(v)) }

        // the walk itself: the card goes for the button, A opens the picker
        fun press(k: String) { CharacterView::class.java.getDeclaredMethod("press", String::class.java).also { it.isAccessible = true }.invoke(v, k); draw(v) }
        fun here() = field(v, "focusKey").get(v)
        at(1); assertEquals(false, field(v, "lookShown").get(v)); press("PADDRIGHT"); assertEquals("look", here()); assertNull(field(v, "chosenSlot").get(v)); assertEquals(true, field(v, "lookShown").get(v))
        press("PADDRIGHT"); assertEquals("slot:10", here()); assertEquals(10, field(v, "chosenSlot").get(v)); press("PADDLEFT"); assertEquals("look", here())
        press("PAD1"); later(20); assertNotNull((figureOf(v) as FigurePane).pick)
        // the button goes away under the cursor (the setting off): the room's own start, no stop that is not there
        Settings.characterPicture = false; later(20); draw(v); assertEquals(none, moves(v))
    }

    /** pictures of the room, the bottom screen's and single screen mode's wide page, with a made-up figure: only when FIGURE_SHOTS_DIR is set */
    @Test fun shots() {
        val out = File(System.getenv("FIGURE_SHOTS_DIR") ?: return)
        fun shot(v: CharacterView, name: String, wide: Boolean = false) {
            v.wideRight = if (wide) SingleMenu.PANEL_W else 0
            fun once(): Bitmap {
                val w = if (wide) 1888 else 1240; val h = if (wide) 1000 else 1007
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
                Canvas(b).also { it.drawColor(Theme.ink); v.draw(it) }
                return b
            }
            for (i in 0..5) { once(); later(80) }
            File(out, "$name.png").outputStream().use { once().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        fun person() { store.due("").first().let { j -> store.made(j) { f ->
            val b = Bitmap.createBitmap(FigureMaker.W, FigureMaker.H, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = android.graphics.Paint(1)
            fun box(col: Int, l: Float, t: Float, r: Float, e: Float, round: Float = 24f) { p.color = col; c.drawRoundRect(l, t, r, e, round, round, p) }
            box(0xFF5A4630.toInt(), 150f, 330f, 205f, 592f); box(0xFF5A4630.toInt(), 215f, 330f, 270f, 592f)
            box(0xFF6D7F4A.toInt(), 135f, 130f, 285f, 370f, 40f); box(0xFFB08A66.toInt(), 80f, 150f, 128f, 380f); box(0xFFB08A66.toInt(), 292f, 150f, 340f, 380f)
            box(0xFF8C9AA8.toInt(), 70f, 105f, 165f, 175f, 34f); box(0xFF8C9AA8.toInt(), 255f, 105f, 350f, 175f, 34f)
            p.color = 0xFFD0A880.toInt(); c.drawOval(165f, 14f, 255f, 128f, p)
            box(0xFFC8CCD2.toInt(), 352f, 20f, 366f, 420f, 6f)              // a weapon beside the head: what the button lies over
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            FigureStep.save(FigureMaker.Made(px, 1, emptyList()), f) } } }
        val v = room(); v.update(JSONObject().put("type", "character").put("combat", false).put("c", JSONObject().put("win", JSONObject().put("open", true).put("ctl", true))))
        Settings.characterPicture = true; later(4_000); shot(v, "room_waiting")
        choices(); later(20); shot(v, "room_emblem"); shot(v, "wide_emblem", true)
        person(); later(20); draw(v); later(400); shot(v, "room_unchosen"); shot(v, "wide_unchosen", true)
        field(v, "focusKey").set(v, "look"); shot(v, "room_cursor"); shot(v, "wide_cursor", true)
        store.choose("Sample-Realm", listOf(2)); later(20); shot(v, "room_older"); shot(v, "wide_older", true)
        person(); later(20); draw(v); later(400); field(v, "focusKey").set(v, null); shot(v, "room_chosen"); shot(v, "wide_chosen", true)
        field(v, "active").set(v, false); shot(v, "room_touch")
    }

    /** the character's name and realm came after its documents: the outfit is noted all the same */
    @Test fun aCharacterKnownLate() {
        Settings.characterPicture = true; GameUi.character = null
        val v = room(); later(4_000); assertNull(store.wish("Sample-Realm"))
        GameUi.character = "Sample-Realm"; v.figureWho(); later(4_000)
        assertNotNull(store.wish("Sample-Realm"))
    }
}
