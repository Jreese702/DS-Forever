package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.jrees.wowcompanion.SingleMenu.Phase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/**
 * THE DS MENU'S SWIRL ON THE TOP SCREEN (the user on test 1552, 2026-12-01: "for some reason when opening the down menu the gome button
 * retains the B glyph and has a progress bar on it for no reason?"): the real Strip's disc as the DS menu draws it (CompanionHost:
 * strip.menuRed = SingleMenu.swirlRed, menu.drawSwirl = strip.drawDiscAt) with the host's own state while the row is up out of a fight -
 * B leading Home (bGoesHome, the interact route's) and the bar cursor on Home (homeFocus). SWIRL_SHOTS = a folder for the frames.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SingleMenuSwirlShotsTest {
    private val out: File? = System.getenv("SWIRL_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() {
        System.getenv("HOME_LAYOUT_ART")?.let { root -> ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
        SingleVision.on = true
    }
    @After fun down() { SingleVision.on = false }

    private fun disc(s: Strip, name: String): Bitmap {
        val b = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(40, 34, 28))
        s.drawDiscAt(c, 120f, 120f, 168f)
        out?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    /** the B glyph's corner (lower left of the disc): how much of the glyph's white is drawn there */
    private fun bInk(b: Bitmap): Int {
        var n = 0
        for (y in 140 until 200) for (x in 40 until 100) { val p = b.getPixel(x, y); if (Color.red(p) > 225 && Color.green(p) > 225 && Color.blue(p) > 225) n++ }
        return n
    }

    @Test fun theMenusSwirlCarriesNoBOutOfAFight() {
        val s = Strip(app) { }
        s.previewNow = 1_000_000L
        // the host's state with the row up out of a fight: B leads Home, the cursor on Home
        s.bGoesHome = true
        s.homeFocus = true
        s.menuRed = SingleMenu.swirlRed(fight = false, phase = Phase.ROW)
        assertEquals("the row out of a fight: the swirl's own blue, never the B (the user on 1552)", false, s.menuRed)
        val rest = disc(s.apply { previewNow = 1_005_000L }, "row_out_of_fight")
        // in a fight: red with B, as before
        s.menuRed = SingleMenu.swirlRed(fight = true, phase = Phase.ROW)
        val fight = disc(s.apply { previewNow = 1_020_000L }, "row_in_fight")
        // (the pixels need the kit's art: HOME_LAYOUT_ART; without it the disc is the flat stand-in)
        val art = System.getenv("HOME_LAYOUT_ART") != null
        if (art) assertTrue("a fight still shows the B (${bInk(fight)} vs ${bInk(rest)})", bInk(rest) * 2 < bInk(fight))
        // a room open out of a fight: blue, no B
        s.menuRed = SingleMenu.swirlRed(fight = false, phase = Phase.ROOM)
        val room = disc(s.apply { previewNow = 1_040_000L }, "room_out_of_fight")
        if (art) assertTrue("a room: no B (${bInk(room)} vs ${bInk(fight)})", bInk(room) * 2 < bInk(fight))
        // the play docks' hub (closed menu): no B out of a fight either
        s.menuRed = SingleMenu.swirlRed(fight = false, phase = Phase.CLOSED)
        assertEquals(false, s.menuRed)
    }
}
