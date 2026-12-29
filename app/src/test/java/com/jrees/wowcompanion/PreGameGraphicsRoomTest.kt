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
        // each test its own frame generation prefs (a press in one test must not leak into the next: Use recommended settings)
        for (f in listOf("prefs", "dir")) FrameGen::class.java.getDeclaredField(f).apply { isAccessible = true }.set(FrameGen, null)
        FrameGen.init(app)
        app.getSharedPreferences("framegen", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        smartFresh()
        lab(false)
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
        RecommendedSettings.reset(); SmartGraphicsMenu.reset(); SmartPresets.reset()
        FrameGen.dllFile()?.delete()
        StartMenu.open = false; StartMenu.canForget = { false }
        LabWine.testBuild = testBuildBefore
        for (o in listOf(LabWine, LabDxvk)) o.javaClass.getDeclaredField("shippedMemo").apply { isAccessible = true }.set(null, null)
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

    private val testBuildBefore = LabWine.testBuild
    /** a test build that carries both files, or a published one */
    private fun lab(on: Boolean) {
        LabWine.testBuild = { on }
        for (o in listOf(LabWine, LabDxvk)) o.javaClass.getDeclaredField("shippedMemo").apply { isAccessible = true }.set(null, on)
    }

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
            menu(null).map { it.second }.filter { it in StartMenu.G0 until StartMenu.G0 + PreGameGraphics.Item.values().size })
        smartInstalled(true)
        assertEquals(PreGameGraphics.Item.values().take(4).map { g(it) }, menu(null).map { it.second }.filter { it in StartMenu.G0 until StartMenu.G0 + PreGameGraphics.Item.values().size })
        assertTrue("B: back to the Menu", StartMenu.back())
        assertFalse(StartMenu.graphicsOpen); assertTrue(StartMenu.open)
        assertEquals(StartMenu.GRAPHICS, StartMenu.takeCursor()); assertNull(StartMenu.takeCursor())
        assertFalse("nothing more to go back from: the Menu shuts", StartMenu.back())
        StartMenu.press(StartMenu.GRAPHICS)
        StartMenu.open = false
        assertFalse("the Menu shut shuts the section", StartMenu.graphicsOpen)
    }

    /** the user, 2026-12-28: locked out of the game by the new Proton, its switch only in the game */
    @Test fun aTestBuildsSwitchesAreHereAndFit() {
        lab(true)
        StartMenu.open = true
        StartMenu.press(StartMenu.GRAPHICS)
        for (smart in listOf(false, true)) {
            if (smart) smartInstalled(true)
            for (rec in listOf(false, true)) {
                if (rec) StartMenu.press(StartMenu.REC)
                val hits = menu("graphics_lab_smart_${smart}_rec_$rec")               // (inside the page, nothing overlapping: menu's own checks)
                for (i in listOf(PreGameGraphics.Item.PROTON, PreGameGraphics.Item.DXVK))
                    assertTrue("$i: a finger's size", hits.single { it.second == g(i) }.first.height() >= 84f)
                if (rec) StartMenu.press(StartMenu.REC_UNDO)
            }
        }
        Settings.labWine = true; Settings.labWineTries = 2
        StartMenu.press(g(PreGameGraphics.Item.PROTON))
        assertFalse(Settings.labWine); assertEquals(0, Settings.labWineTries)
        StartMenu.press(g(PreGameGraphics.Item.DXVK))
        assertTrue(Settings.labDxvk); assertFalse("one switch at a time", Settings.labWine)
        StartMenu.press(g(PreGameGraphics.Item.DXVK))
        assertFalse(Settings.labDxvk)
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

    // ---------------------------------------------------------------- USE RECOMMENDED SETTINGS (feat/recommended-settings)

    private fun lossless() { FrameGen.dllFile()!!.apply { parentFile!!.mkdirs(); writeBytes(ByteArray(2048) { 7 }) } }

    @Test fun theRecommendedButtonIsOnTopAndUndoBesideItAfterAPress() {
        RecommendedSettings.reset()
        StartMenu.open = true
        StartMenu.press(StartMenu.GRAPHICS)
        val hits = menu(null)
        val rec = hits.single { it.second == StartMenu.REC }.first
        assertTrue("above every setting", hits.filter { it.second in StartMenu.G0 until StartMenu.G0 + 4 }.all { it.first.top > rec.bottom })
        assertTrue("no Undo before a press", hits.none { it.second == StartMenu.REC_UNDO })
        assertEquals("the cursor still lands on Frame limit (the hits after the Menu's X)", g(PreGameGraphics.Item.LIMIT), hits[1].second)
        StartMenu.press(StartMenu.REC)
        val after = menu("graphics_recommended_set")
        val undo = after.single { it.second == StartMenu.REC_UNDO }.first
        assertEquals(after.single { it.second == StartMenu.REC }.first.top, undo.top, 0.5f)
        assertTrue("the section stays", StartMenu.graphicsOpen)
        StartMenu.press(StartMenu.REC_UNDO)
        assertTrue(menu(null).none { it.second == StartMenu.REC_UNDO })
    }

    /** Smart Graphics there and a Lossless.dll: everything, on the real stores; Undo back to exactly what was stored */
    @Test fun withSmartGraphicsAndLosslessEverythingThenUndo() {
        RecommendedSettings.reset()
        SmartPresets.init(app)
        app.getSharedPreferences("fsgpresets", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        SmartGraphicsMenu.device = { SmartPresets.Device.THOR }
        smartInstalled(true); lossless()
        SmartPresets.choose(SmartPresets.Place.OPEN_WORLD, 5)
        val limit = FrameGen.fpsLimit; val pick = FrameGen.limitPick()
        assertFalse(Settings.renderSizePicked); assertNull(Settings.lowMemGraphicsStored); assertNull(SmartGraphics.pending())
        val fg = FrameGen.snapshot()
        StartMenu.open = true; StartMenu.press(StartMenu.GRAPHICS)
        StartMenu.press(StartMenu.REC)
        assertEquals(30, FrameGen.fpsLimit); assertEquals(720, Settings.renderSize); assertTrue(Settings.renderSizePicked)
        assertTrue(Settings.lowMemGraphics)
        assertEquals("smart mode on for the next start (sent at the first document)", true, SmartGraphics.pending())
        assertEquals("30 fps / 90 % with frame generation: Balanced", 2, SmartPresets.chosen(SmartPresets.Place.OPEN_WORLD))
        assertEquals(FrameGen.Snapshot(true, 2, FrameGen.FLOW_DEFAULT, true), FrameGen.snapshot())
        // "Cap at 30 even with SG" (the user's pick 2026-12-06): the limit stays on with smart mode for this player
        assertTrue(FrameGen.keepLimitWithSg)
        assertFalse("smart mode on, the 30 kept on at the next start", SmartGraphics.limitAsideNext())
        assertEquals("From the next game start", PreGameGraphics.note(PreGameGraphics.now()))
        assertEquals("FidelityFX asked for the next start's Config.wtf", GameConfigWtf.Resample.FSR, Settings.resampleAsk)
        assertEquals(listOf("Set: 30 fps", "720p", "Low-memory on", "Smart Graphics 30 fps / 90 %", "Frame generation 2x",
            "Resample: FidelityFX", "From the next game start"), PreGameGraphics.confirm())
        menu("graphics_recommended_all")
        StartMenu.press(StartMenu.REC_UNDO)
        assertEquals(limit, FrameGen.fpsLimit); assertEquals(pick, FrameGen.limitPick())
        assertFalse("never picked again: the default", Settings.renderSizePicked); assertNull(Settings.lowMemGraphicsStored)
        assertNull(SmartGraphics.pending()); assertEquals(5, SmartPresets.chosen(SmartPresets.Place.OPEN_WORLD))
        assertEquals(fg, FrameGen.snapshot())
        assertFalse("the 12-03 rule back", FrameGen.keepLimitWithSg); assertFalse("smart mode back off: nothing aside", SmartGraphics.limitAsideNext())
        assertNull("never written: nothing asked", Settings.resampleAsk)
        assertNull(PreGameGraphics.confirm())
    }

    /** neither there: the three settings only - Smart Graphics and frame generation untouched */
    @Test fun withoutSmartGraphicsOrLosslessTheThreeOnly() {
        RecommendedSettings.reset()
        smartInstalled(false)
        val fg = FrameGen.snapshot()
        StartMenu.open = true; StartMenu.press(StartMenu.GRAPHICS)
        StartMenu.press(StartMenu.REC)
        assertEquals(30, FrameGen.fpsLimit); assertEquals(720, Settings.renderSize); assertTrue(Settings.lowMemGraphics)
        assertNull(SmartGraphics.pending()); assertEquals(fg, FrameGen.snapshot()); assertFalse(FrameGen.enabled)
        assertEquals(listOf("Set: 30 fps", "720p", "Low-memory on", "Resample: FidelityFX", "From the next game start"), PreGameGraphics.confirm())
        // the player's own pick after it wins: the set no longer stands, no Undo
        StartMenu.press(g(PreGameGraphics.Item.RENDER))
        assertNull(PreGameGraphics.confirm()); assertFalse(PreGameGraphics.canUndo())
    }

    @Test fun thePadReachesTheButtonFromFrameLimit() {
        val p = chooser()
        StartMenu.open = true
        StartMenu.press(StartMenu.GRAPHICS)
        val cursor = ChooserPanel::class.java.getDeclaredField("menuCursor").apply { isAccessible = true }
        draw(p)
        assertEquals(g(PreGameGraphics.Item.LIMIT), cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_DPAD_UP, true); draw(p)
        assertEquals(StartMenu.REC, cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_BUTTON_A, true); draw(p)
        assertEquals(30, FrameGen.fpsLimit)
        p.key(KeyEvent.KEYCODE_DPAD_RIGHT, true); draw(p)
        assertEquals("Undo beside it", StartMenu.REC_UNDO, cursor.getInt(p))
        p.key(KeyEvent.KEYCODE_BUTTON_A, true); draw(p)
        assertNull(RecommendedSettings.shown())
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
