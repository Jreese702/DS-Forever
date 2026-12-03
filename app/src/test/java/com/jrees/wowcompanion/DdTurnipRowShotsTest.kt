package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Settings > General > Graphics driver on the Retroid Pocket Duo (int/1559, feat/dd-turnip-option; the owner, 2026-12-02: "yes download
 * dd-turnip and add it as an option"): the generic Adreno 7xx profile with both test drivers in the APK lists the three choices
 * (Recommended, Test: Mesa 26.3.1, DD-Turnip 1.1.0) with the "Test may not start" warning beside the row, at the Duo's bottom-screen
 * size (1280 x 960).
 *
 * With DRIVER_SHOTS_DIR set it renders the Graphics group alone (driver_row_duo.png) and the General tab scrolled to it
 * (driver_row_duo_room.png).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DdTurnipRowShotsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1280
    private val H = 960 - Strip.HEIGHT
    private val scratch: Bitmap by lazy { Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888) }

    private fun art(root: String? = System.getenv("THEME_ART_ROOT")) {
        val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, root?.let { File(it) })
        UiKit.root = UiKit.root
    }

    private fun duo() {
        GraphicsDriver.profileTakesTests = true
        GraphicsDriver.profileGeneric = true
        GraphicsDriver.profileA7xx = true
        GraphicsDriver.assets = setOf("turnip-test-mesa-26.3.1.zip", "dd-turnip-1.1.0.zip")
    }

    private fun lay(r: View) {
        for (k in 0..2) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            r.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
            r.layout(0, 0, W, H)
            r.draw(Canvas(scratch))
        }
    }

    private fun room(): SettingsRoom {
        Settings.init(app); SettingsTabs.init(app); Theme.init(app)
        art()
        val v = SettingsView(app) { }
        v.gameRunning = { false }
        val r = SettingsRoom(app, v) { null }
        r.show(SettingsTabs.Tab.GENERAL, force = true)
        lay(r)
        return r
    }

    @After fun forget() {
        GraphicsDriver.profileTakesTests = false
        GraphicsDriver.profileGeneric = false
        GraphicsDriver.profileA7xx = false
        GraphicsDriver.assets = emptySet()
        Theme.use("classic")
    }

    @Test fun theDuoListsThreeDriversWithTheWarning() {
        duo()
        assertTrue(GraphicsDriver.rowShown())
        assertEquals(listOf(GraphicsDriver.Choice.RECOMMENDED, GraphicsDriver.Choice.TEST_MESA, GraphicsDriver.Choice.DD_TURNIP), GraphicsDriver.offered())
        assertEquals(listOf("Recommended", "Test: Mesa 26.3.1", "DD-Turnip 1.1.0"), GraphicsDriver.offered().map { GraphicsDriver.words(it) })
        assertEquals("Test may not start", GraphicsDriver.warning())
        val r = room()
        assertTrue("the Graphics group has the driver row",
            r.groupBoxes.any { it.group == SettingsTabs.Group.GRAPHICS && it.parts.isNotEmpty() })
        // not an Adreno 7xx: DD-Turnip is not offered
        GraphicsDriver.profileA7xx = false
        assertEquals(listOf(GraphicsDriver.Choice.RECOMMENDED, GraphicsDriver.Choice.TEST_MESA), GraphicsDriver.offered())
    }

    @Test fun shots() {
        val out = System.getenv("DRIVER_SHOTS_DIR")?.let { File(it) } ?: return
        out.mkdirs()
        duo()
        val r = room()
        val box = r.groupBoxes.first { it.group == SettingsTabs.Group.GRAPHICS }
        val part = box.parts.single() as View
        fun save(v: View, name: String, h: Int) {
            val b = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(Theme.ink)
            RoomGround.settings(c, android.graphics.RectF(0f, 0f, W.toFloat(), h.toFloat()))
            v.draw(c)
            File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
        // the General tab scrolled so the Graphics group is in view
        val sc = SettingsRoom::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(r) as android.widget.ScrollView
        val content = sc.getChildAt(0)
        var y = 0; var cur: View = part
        while (cur !== content) { y += cur.top; cur = cur.parent as View }
        sc.scrollTo(0, maxOf(0, y - 200))
        lay(r)
        save(r, "driver_row_duo_room", H)
        // the Graphics group alone, its own height
        part.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        part.layout(0, 0, W, part.measuredHeight)
        save(part, "driver_row_duo", part.measuredHeight)
    }
}
