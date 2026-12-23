package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * THE FACE PICKER by controller and finger, with made-up heads. Pictures only when FIGURE_SHOTS_DIR is set (FIGURE_SHOTS_LOOKS = a folder
 * of real ones, kept on the PC).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FigurePickTest {
    private fun option(id: Int, name: String, n: Int, colours: Boolean = false, names: List<String> = emptyList()) = FigureRules.Option(id, List(n) { id * 100 + it }, id * 100,
        List(n * 2) { if (colours && it % 2 == 0) Color.rgb(20 * it % 255, 90, 160) else 0 }, name, List(n) { names.getOrElse(it) { "" } })
    private val options = listOf(option(1, "Skin Color", 9, colours = true), option(2, "Face", 9), option(3, "Ears", 1), option(4, "Hair Style", 30), option(5, "Body Tattoo", 3, names = listOf("None", "Bear", "Owl")))
    private val heads = options[1].choices + options[3].choices
    private val kept = ArrayList<List<Int>>()
    private fun sheet() = Bitmap.createBitmap(FigureFace.ACROSS * FigureFace.PX, 5 * FigureFace.PX, Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFF20A020.toInt()) }
    private fun page(chosen: List<Int> = emptyList(), withHeads: Boolean = true) =
        FigurePick(options, chosen, if (withHeads) sheet() else null, if (withHeads) heads else emptyList()) { kept += it }
    private fun draw(p: FigurePick, name: String? = null, figure: Bitmap? = null, w: Int = 1240): Bitmap {
        val b = Bitmap.createBitmap(w, 1007, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.BLACK); c.translate(0f, RoomTabRow.DY)
        p.draw(c, w.toFloat(), 1007f - RoomTabRow.DY, RoomTabRow.DY, figure, kept.isNotEmpty(), true)
        val out = System.getenv("FIGURE_SHOTS_DIR")
        if (out != null && name != null) File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }
    private fun FigurePick.keys(vararg k: String) = k.forEach { assertFalse(it, key(it)) }

    @Test fun byController() {
        val p = page(); draw(p)
        assertEquals("one ear is no choice", listOf(1, 2, 4, 5), p.options.map { it.id })
        p.keys("PADDUP", "PADDDOWN", "PADDRIGHT"); assertEquals(1, p.part); assertEquals(FigurePick.Zone.GRID, p.zone)
        p.keys("PADDRIGHT", "PADDDOWN", "PADDDOWN"); assertEquals("a short last row", 8, p.cell)
        p.keys("PADDDOWN"); assertEquals(8, p.cell); assertTrue("looking keeps nothing", kept.isEmpty())
        p.keys("PAD1"); assertEquals("every option, also the one without a choice", listOf(100, 208, 300, 400, 500), kept.single())
        p.keys("PAD1"); assertEquals("the same again is no news", 1, kept.size)
        // L / R from the grid: the next part, on what is chosen there
        p.step(true); assertEquals(2, p.part); assertEquals(0, p.cell); p.step(false); assertEquals(8, p.cell)
        p.keys("PADDUP", "PADDUP", "PADDLEFT"); assertEquals(FigurePick.Zone.PARTS, p.zone)
        for (i in 0..9) p.keys("PADDDOWN"); assertEquals(3, p.part)
        p.keys("PADDRIGHT", "PADDRIGHT", "PADDRIGHT"); assertEquals(FigurePick.Zone.BUTTONS, p.zone)
        p.keys("PADDDOWN", "PAD1"); assertEquals("reset: never chosen", emptyList<Int>(), kept.last()); assertEquals(200, p.face[1])
        p.keys("PADDUP"); assertTrue("Done closes", p.key("PAD1")); assertEquals("and the first face is the player's now", listOf(100, 200, 300, 400, 500), kept.last())
        assertTrue(p.key("PAD2"))
    }

    @Test fun aKeptFaceComesBackAndWhatIsNotAllowedDoesNot() {
        assertEquals(listOf(103, 200, 300, 412, 500), page(listOf(103, 999, 412)).face)
    }

    @Test fun byFingerAndLongLists() {
        val p = page(); val b = draw(p)
        assertTrue("no heads for colours", b.getPixel(620, 500) != 0xFF20A020.toInt())
        // the third part's row (66 px high), then a drag up the grid and a tap in it
        fun tap(x: Float, y: Float) = p.let { it.down(x, y); it.up(x, y) }
        assertFalse(tap(100f, 14f + 2.5f * 66f)); assertEquals(2, p.part)
        assertEquals(0xFF20A020.toInt(), draw(p).getPixel(430, 200))
        assertFalse(tap(430f, 100f - RoomTabRow.DY + 60f)); assertEquals(400, p.face[3])
        p.down(500f, 600f); p.move(500f); p.move(-900f); assertFalse("a drag is no tap", p.up(500f, 100f)); draw(p)
        assertFalse(tap(430f, 700f)); assertTrue("the end of the list: ${p.face[3]}", p.face[3] >= 420)
        assertFalse("beside everything", tap(700f, -80f))
        assertTrue("Back", tap(1200f, 1007f - RoomTabRow.DY - 30f))
        // without the heads yet: numbers to choose from
        page(withHeads = false).let { q -> q.step(true); draw(q); q.keys("PADDRIGHT", "PADDRIGHT", "PAD1"); assertEquals(201, q.face[1]) }
    }

    @Test fun shots() {
        val dir = System.getenv("FIGURE_SHOTS_LOOKS")?.let { File(it) } ?: return
        for (f in dir.listFiles { x -> x.name.startsWith("look_") }!!) {
            val l = f.readText().lines(); val (w, h) = l[0].split(' ').map { it.toInt() }
            // through the app's own file: what a device shows
            fun raw(name: String, w: Int, h: Int): Bitmap {
                val a = IntArray(w * h); java.nio.ByteBuffer.wrap(File(dir, name).readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(a)
                val t = File.createTempFile("look", ".webp"); FigureStep.save(a, w, h, t); println("$name: ${t.length() shr 10} KB")
                return android.graphics.BitmapFactory.decodeFile(t.path).also { t.delete() }
            }
            val o = org.json.JSONArray(l[2]).let { a -> List(a.length()) { a.getJSONObject(it) } }.map { j -> fun ints(k: String) = j.getJSONArray(k).let { a -> List(a.length()) { a.getInt(it) } }
                FigureRules.Option(j.getInt("id"), ints("c"), j.getInt("d"), ints("k"), j.getString("n"), j.getJSONArray("s").let { a -> List(a.length()) { a.getString(it) } }) }
            val key = f.name.removePrefix("look_"); val fig = raw("figure_$key.argb", FigureMaker.W, FigureMaker.H)
            val p = FigurePick(o, emptyList(), raw("sheet_$key.argb", w, h), l[1].split(',').map { it.toInt() }) { kept += it }
            kept.clear()
            for (i in p.options.indices) { draw(p, "pick_${key}_$i", fig); if (i == 1) { p.keys("PADDRIGHT", "PADDRIGHT", "PADDDOWN", "PAD1"); draw(p, "pick_${key}_picked", fig) }; p.step(true) }
        }
    }
}
