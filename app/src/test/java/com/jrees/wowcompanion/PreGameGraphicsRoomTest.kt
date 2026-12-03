package com.jrees.wowcompanion

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * THE PRE-GAME GRAPHICS SECTION ON THE CHOOSER'S MENU (fix/fsg-release-limits; the user, 2026-12-03: a Graphics section in the menu
 * before starting the game, with Frame limit, Render size, Low-memory graphics and Smart Graphics on / off), as drawn and pressed on the
 * 1240 x 1080 bottom screen: the Graphics button on the chooser's Menu only, its section in the Menu's place (four buttons with Smart
 * Graphics, three without, the line under them), the pad's walk and A, a touch, B back to the Menu with the cursor on Graphics, and
 * every press written to Settings > Performance's own stores.
 *
 * PNGs when GRAPHICS_SHOTS_DIR is set (GRAPHICS_ART_ROOT = an art root laid out like the app's): the Menu with the Graphics button,
 * the section with and without Smart Graphics, smart mode on (the frame limit set aside), in English, Spanish and French.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreGameGraphicsRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out: File? = System.getenv("GRAPHICS_SHOTS_DIR")?.let { File(it) }
    private val rootField = ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }
    private var rootBefore: Any? = null
    private val roots = ArrayList<FrameLayout>()
    /** SmartGraphics' own prefs, emptied (its store is the app's "smartgraphics" file; internal to the companion module) */
    private fun smartFresh() {
        SmartGraphics::class.java.getDeclaredField("store").apply { isAccessible = true }.set(SmartGraphics, null)
        app.getSharedPreferences("smartgraphics", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        SmartGraphics.init(app)
    }

    @Before fun up() {
        Settings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(Settings, null)
        Settings.init(app)
        FrameGen.init(app)
        app.getSharedPreferences("framegen", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        smartFresh()
        SmartGraphics.launched = null
        rootBefore = rootField.get(null)
        System.getenv("GRAPHICS_ART_ROOT")?.let { root -> rootField.set(null, File(root)) }
        Tr.init(app)
        listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { File(it) }
            .firstOrNull { it.isDirectory }?.let { dir -> for (l in listOf("es", "fr")) Tr.load(l, File(dir, "$l.json").readText()) }
        StartMenu.region = { "us" }
        StartMenu.canForget = { true }                                       // a saved login: Forget login acts
    }

    @After fun down() {
        StartMenu.open = false; StartMenu.canForget = { false }
        smartFresh(); SmartGraphics.launched = null
        SetupBridge.publish(null)
        Tr.setChoice(app, "auto")
        ModeBridge.reset()
        rootField.set(null, rootBefore)
        for (h in roots) h.removeAllViews()
        roots.clear()
    }

    /** Smart Graphics found in charge at the last start (a copy in the game): the next start's rule shows its button */
    private fun smartInstalled(on: Boolean) { SmartGraphics.launched = on }

    private fun area(): Pair<RectF, RectF> {
        val footY = 1080f - ChooserPanel.MARGIN - ChooserPanel.BUTTON_H
        return RectF(ChooserPanel.MARGIN, ChooserPanel.MARGIN + 110f, 1240f - ChooserPanel.MARGIN, footY - ChooserPanel.GAP * 2) to
            RectF(ChooserPanel.MARGIN, footY, ChooserPanel.MARGIN + 220f, footY + ChooserPanel.BUTTON_H)
    }

    private fun menu(name: String?, game: Boolean = false, focus: Int? = null): List<Pair<RectF, Int>> {
        val b = Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(20, 24, 32))
        val hits = ArrayList<Pair<RectF, Int>>()
        val (a, x) = if (game) {
            val top = 1080f - StartView.ROW_DOWN - StartView.BUTTON_H
            val left = (1240f - StartMenu.WIDTH) / 2f
            RectF(left, StartView.GAP, left + StartMenu.WIDTH, top - StartView.GAP) to
                RectF(StartView.SIDE_M, top, StartView.SIDE_M + StartView.SIDE_W, top + StartView.BUTTON_H)
        } else area()
        StartMenu.draw(c, a, -1, hits, x, game)
        focus?.let { f -> hits.firstOrNull { it.second == f } }?.let { (r, _) -> UiKit.focus(c, RectF(r.left - 6f, r.top - 6f, r.right + 6f, r.bottom + 6f)) }
        if (name != null) out?.let { it.mkdirs(); File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        for ((r, id) in hits) if (id != 12) assertTrue("$name: button $id at $r leaves $a", r.top >= a.top - 0.5f && r.bottom <= a.bottom + 0.5f)
        val rects = hits.filter { it.second != 12 }.map { it.first }
        for (i in rects.indices) for (j in i + 1 until rects.size) assertFalse("$name: ${rects[i]} / ${rects[j]}", RectF.intersects(rects[i], rects[j]))
        return hits
    }

    private fun g(i: PreGameGraphics.Item) = StartMenu.G0 + i.ordinal

    @Test fun theGraphicsButtonIsOnTheChoosersMenuOnly() {
        val hits = menu(null)
        val gr = hits.single { it.second == StartMenu.GRAPHICS }.first
        val report = hits.single { it.second == 6 }.first
        val forget = hits.single { it.second == 8 }.first
        assertEquals("the second row, in thirds", report.top, gr.top, 0.5f)
        assertTrue(forget.right < report.left && report.right < gr.left)
        assertTrue("touch size", gr.height() >= StartView.BUTTON_H - 0.5f && gr.width() >= 280f)
        assertTrue("the waiting screen's Menu (a game running) has none", menu(null, game = true).none { it.second == StartMenu.GRAPHICS })
    }

    @Test fun theSectionHasFourButtonsWithSmartGraphicsThreeWithout() {
        StartMenu.open = true
        StartMenu.press(StartMenu.GRAPHICS)
        assertTrue(StartMenu.graphicsOpen)
        assertEquals(listOf(PreGameGraphics.Item.LIMIT, PreGameGraphics.Item.RENDER, PreGameGraphics.Item.LOWMEM).map { g(it) },
            menu(null).map { it.second }.filter { it >= StartMenu.G0 })
        smartInstalled(true)
        assertEquals(PreGameGraphics.Item.values().map { g(it) }, menu(null).map { it.second }.filter { it >= StartMenu.G0 })
        assertTrue("B: back to the Menu", StartMenu.back())
        assertFalse(StartMenu.graphicsOpen); assertTrue(StartMenu.open)
        assertEquals(StartMenu.GRAPHICS, StartMenu.takeCursor()); assertNull(StartMenu.takeCursor())
        assertFalse("nothing more to go back from: the Menu shuts", StartMenu.back())
        StartMenu.press(StartMenu.GRAPHICS)
        StartMenu.open = false
        assertFalse("the Menu shut shuts the section", StartMenu.graphicsOpen)
    }

    @Test fun eachPressWritesSettingsPerformancesOwnStore() {
        smartInstalled(true)
        StartMenu.open = true
        StartMenu.press(StartMenu.GRAPHICS)
        val limit = FrameGen.fpsLimit
        StartMenu.press(g(PreGameGraphics.Item.LIMIT))
        assertEquals(PreGameGraphics.next(limit, FrameGen.LIMITS), FrameGen.fpsLimit)
        val render = Settings.renderSize
        StartMenu.press(g(PreGameGraphics.Item.RENDER))
        assertEquals(PreGameGraphics.next(render, RenderSize.choices()), Settings.renderSize)
        assertTrue(Settings.renderSizePicked)
        val low = Settings.lowMemGraphics
        StartMenu.press(g(PreGameGraphics.Item.LOWMEM))
        assertEquals(!low, Settings.lowMemGraphics)
        // smart mode: never seen = off (the add-on's default); the press wants it on for the next start, sent at the first document
        assertFalse(SmartGraphics.smartNext())
        assertFalse(SmartGraphics.limitAsideNext())
        StartMenu.press(g(PreGameGraphics.Item.SMART))
        assertEquals(true, SmartGraphics.pending())
        assertTrue(SmartGraphics.smartNext())
        assertTrue("smart mode on: the frame limit set aside at the next start", SmartGraphics.limitAsideNext())
        assertEquals("Frame limit: set aside while smart mode is on", PreGameGraphics.note(PreGameGraphics.now()))
        assertTrue("the section stays", StartMenu.graphicsOpen && StartMenu.open)
        StartMenu.press(g(PreGameGraphics.Item.SMART))
        assertEquals(false, SmartGraphics.pending())
        assertEquals("From the next game start", PreGameGraphics.note(PreGameGraphics.now()))
    }

    private fun chooser(): ChooserPanel {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(act); act.setContentView(root); roots += root
        ModeBridge::class.java.getDeclaredField("route").apply { isAccessible = true }.set(ModeBridge, StartMode.Route.Chooser)
        SetupBridge.publish(SetupFlow.Inputs(path = "/storage/emulated/0/WoW Forever", folderFound = true, loginSaved = true,
            art = SetupFlow.Art.READY, addonsInstalled = true, client = "1.60.1.70685 (up to date)"))
        val p = ChooserPanel(act)
        root.addView(p, FrameLayout.LayoutParams(1240, 1080))
        ShadowLooper.idleMainLooper()
        assertEquals(View.VISIBLE, p.visibility)
        return p
    }
    private fun draw(p: ChooserPanel) {
        p.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        p.layout(0, 0, 1240, 1080)
        p.draw(Canvas(Bitmap.createBitmap(1240, 1080, Bitmap.Config.ARGB_8888)))
    }

    @Test fun thePadWalksIntoTheSectionAndBack() {
        smartInstalled(true)
        val p = chooser()
        StartMenu.open = true
        val cursor = ChooserPanel::class.java.getDeclaredField("menuCursor").apply { isAccessible = true }
        draw(p)
        assertEquals("the cursor starts on Auto login", 4, cursor.getInt(p))
        // down to the second row, then right to Graphics
        p.key(KeyEvent.KEYCODE_DPAD_DOWN, true); draw(p)
        assertEquals("Forget login", 8, cursor.getInt(p))
        for (k in 0 until 3) { if (cursor.getInt(p) == StartMenu.GRAPHICS) break; p.key(KeyEvent.KEYCODE_DPAD_RIGHT, true); draw(p) }
        assertEquals(StartMenu.GRAPHICS, cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_BUTTON_A, true); draw(p)
        assertTrue(StartMenu.graphicsOpen)
        assertEquals("the cursor on the section's first button", g(PreGameGraphics.Item.LIMIT), cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_DPAD_RIGHT, true); draw(p)
        assertEquals(g(PreGameGraphics.Item.RENDER), cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_DPAD_DOWN, true); draw(p)
        assertEquals(g(PreGameGraphics.Item.SMART), cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_DPAD_LEFT, true); draw(p)
        assertEquals(g(PreGameGraphics.Item.LOWMEM), cursor.getInt(p))
        val low = Settings.lowMemGraphics
        p.key(KeyEvent.KEYCODE_BUTTON_A, true); draw(p)
        assertEquals("A pressed it", !low, Settings.lowMemGraphics)
        assertEquals("the cursor stays on it", g(PreGameGraphics.Item.LOWMEM), cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_BUTTON_B, true); draw(p)
        assertFalse(StartMenu.graphicsOpen); assertTrue("B: back to the Menu, not out of it", StartMenu.open)
        assertEquals("the cursor back on Graphics", StartMenu.GRAPHICS, cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_BUTTON_B, true); draw(p)
        assertFalse("B again shuts the Menu", StartMenu.open)
    }

    @Test fun aTouchPressesASectionButton() {
        val p = chooser()
        StartMenu.open = true
        draw(p)
        val hits = ChooserPanel::class.java.getDeclaredField("menuHits").apply { isAccessible = true }.get(p) as ArrayList<*>
        fun at(id: Int): RectF = hits.map { @Suppress("UNCHECKED_CAST") (it as Pair<RectF, Int>) }.single { it.second == id }.first
        fun tap(r: RectF) {
            for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val e = MotionEvent.obtain(0L, 0L, a, r.centerX(), r.centerY(), 0)
                p.onTouchEvent(e); e.recycle()
            }
            draw(p)
        }
        tap(at(StartMenu.GRAPHICS))
        assertTrue(StartMenu.graphicsOpen)
        val render = Settings.renderSize
        tap(at(g(PreGameGraphics.Item.RENDER)))
        assertEquals(PreGameGraphics.next(render, RenderSize.choices()), Settings.renderSize)
    }

    // ---------------------------------------------------------------- the renders (GRAPHICS_SHOTS_DIR)

    @Test fun shots() {
        out ?: return
        // the kit's pieces decode on first use: one warm-up draw first, so every shot has the real art
        menu(null); Thread.sleep(400); ShadowLooper.idleMainLooper(); menu(null)
        StartMenu.open = true
        for (lang in listOf("en", "es", "fr")) {
            Tr.setChoice(app, if (lang == "en") "auto" else lang)
            smartInstalled(false)
            menu("menu_chooser_graphics_button_$lang", focus = StartMenu.GRAPHICS)
            StartMenu.press(StartMenu.GRAPHICS)
            menu("graphics_no_smart_$lang", focus = g(PreGameGraphics.Item.LIMIT))
            smartInstalled(true)
            SmartGraphics.clearPending()
            menu("graphics_smart_off_$lang", focus = g(PreGameGraphics.Item.SMART))
            SmartGraphics.setPending(true)
            menu("graphics_smart_on_limit_aside_$lang", focus = g(PreGameGraphics.Item.SMART))
            SmartGraphics.clearPending()
            StartMenu.back()
        }
        Tr.setChoice(app, "auto")
    }
}
