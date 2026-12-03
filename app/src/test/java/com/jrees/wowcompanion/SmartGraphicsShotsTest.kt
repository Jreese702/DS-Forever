package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * SMART GRAPHICS' MENU IN SETTINGS > PERFORMANCE, off-device (feat/fsg-presets; the user, 2026-12-02: "I want smart graphics to just
 * have 2 options. Open world / City. under those options I want some presets"; the picks: 5 steps - 6 since fix/fsg-six-steps - the old detailed controls gone,
 * Measure this spot in test builds only): the room built as the host builds it, the tile hidden without the add-on, Smart graphics On /
 * Off and the two rows of six steps ("NN fps / min NN%", frame generation's table when it is on), a step's press kept and both pairs
 * sent as the fourth page's taps, Measure / Stop, nothing test-only in a release build, the controller's walk into the step rows, and
 * the launcher's frame limit ignored while smart mode is on (the user's pick, 2026-12-02: "Ignore the limit"; smart mode off: it caps).
 *
 * feat/city-cpu (the owner, 2026-12-02: "having a city distinction doesn't have any noticable improvement"; and "Yes, add it" to the
 * leftover profile notice): the two-row tests run on the Duo's table; the Thor's ONE row ("Everywhere", the same pair sent for both),
 * the notice naming a place's own Smart Graphics profile and its "Use the default here" press (hub94 or later only).
 *
 * With FSG_SHOTS_DIR set it renders the tab (perf_fsg.png: the tab with the band open in a test build; fsg_*.png the others;
 * fsg_6 / fsg_7 a 30 fps frame limit with smart mode on / off; fsg_8 the Thor's one row with the notice).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmartGraphicsShotsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private var n = 0
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val sent = ArrayList<List<Pair<String, Int>>>()

    private fun art(root: String? = System.getenv("THEME_ART_ROOT")) {
        val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, root?.let { File(it) })
        UiKit.root = UiKit.root
    }

    private fun room(): SettingsRoom {
        Settings.init(app); SettingsTabs.init(app); FrameGen.init(app)
        art()
        val v = SettingsView(app) { }
        v.gameRunning = { true }
        return SettingsRoom(app, v) { null }.also { it.show(SettingsTabs.Tab.PERFORMANCE); lay(it) }
    }

    private val scratch by lazy { Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888) }
    private fun lay(r: View) {
        for (k in 0..2) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            r.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
            r.layout(0, 0, W, H)
            r.draw(Canvas(scratch))
        }
    }

    private fun press(r: SettingsRoom, k: String) { r.pad.onPad(JSONObject().put("k", k).put("n", ++n)); lay(r) }
    private fun hold(r: SettingsRoom) {
        r.pad.enter(); r.show(SettingsTabs.Tab.PERFORMANCE, force = true)
        r.pad.onGuestAck(JSONObject().put("op", "hold").put("ok", true)); lay(r)
    }

    private fun tap(v: View, x: Float, y: Float) {
        val d = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0); v.dispatchTouchEvent(d); d.recycle()
        val u = MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, x, y, 0); v.dispatchTouchEvent(u); u.recycle()
    }

    private fun open(r: SettingsRoom, id: String) {
        val p = r.perf
        if (p.openTile == id) return
        val t = p.focusTargets()[p.tileIds().indexOf(id)]
        tap(p, t.centerX(), t.centerY()); lay(r)
    }

    /** the open band's buttons by line key: their boxes in the part's coordinates (a button that cannot act is not a stop) */
    private fun line(r: SettingsRoom, key: String): PerformanceTileModel.Line? = PerformanceTileModel.lines(PerformanceTileModel.SG, r.perf.state()).firstOrNull { it.key == key }

    private fun bandButtons(r: SettingsRoom) = r.perf.focusTargets().drop(r.perf.tileIds().size)

    private fun doc(on: Boolean = true, target: Int = 45, floor: Int = 70, fps: Int? = 52, scale: Int? = 72,
                    cal: Int = 0, installed: Boolean = true, presets: Boolean = false, measuring: Int = 0,
                    v: String = "hub91", ps: String? = null, pn: String? = null, pd: Int = 1) {
        val j = JSONObject().put("type", "fsg").put("v", v).put("i", if (installed) 1 else 0).put("on", if (on) 1 else 0)
            .put("t", target).put("f", floor).put("cal", cal).put("pk", "outdoor").put("m", measuring)
        ps?.let { j.put("ps", it).put("pd", pd) }; pn?.let { j.put("pn", it) }
        if (measuring > 0) j.put("mn", 7)
        if (presets) { val (ow, city) = SmartGraphicsMenu.wanted(); j.put("ot", ow.target).put("of", ow.floor).put("ct", city.target).put("cf", city.floor) }
        fps?.let { j.put("fps", it) }; scale?.let { j.put("rs", it) }
        assertTrue(SmartGraphicsMenu.onDoc(j, SystemClock.uptimeMillis()))
    }

    @Before fun wire() {
        SmartGraphicsMenu.reset(); SmartPresets.reset()
        SmartGraphicsMenu.send = { cells, _ -> sent += cells; true }
        SmartGraphicsMenu.testOnly = { true }
        // feat/city-cpu: the two-row menu is the Duo's (the Thor's one row: theThorHasOneRow)
        SmartGraphicsMenu.device = { SmartPresets.Device.DUO }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 0) }
    }

    @After fun forget() {
        SmartGraphicsMenu.reset(); SmartPresets.reset()
        Tr.setChoice(app, "auto")
    }

    @Test fun hiddenWithoutTheAddOn() {
        val r = room()
        assertFalse("no document, not wanted: no tile", r.perf.tileIds().contains(PerformanceTileModel.SG))
        doc(installed = false)
        r.perf.requestLayout(); lay(r)
        assertFalse("the game says it is not loaded: no tile", r.perf.tileIds().contains(PerformanceTileModel.SG))
        doc()
        org.robolectric.shadows.ShadowLooper.idleMainLooper(); r.perf.requestLayout(); lay(r)
        assertEquals("loaded: the tile after Stream settings", PerformanceTileModel.SG, r.perf.tileIds().last())
        assertEquals("Balanced", PerformanceTileModel.value(PerformanceTileModel.SG, r.perf.state()))
    }

    @Test fun theBandsStepsPickAndSend() {
        doc(presets = true)
        val r = room()
        open(r, PerformanceTileModel.SG)
        val s = r.perf.state()
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_OW, PerformanceTileModel.L_SG_CITY, PerformanceTileModel.L_SG_MEASURE),
            PerformanceTileModel.lines(PerformanceTileModel.SG, s).map { it.key })
        assertEquals(listOf("33 fps\nmin 33%", "32 fps\nmin 50%", "30 fps\nmin 60%", "28 fps\nmin 75%", "25 fps\nmin 90%", "25 fps\nmin 100%"),
            line(r, PerformanceTileModel.L_SG_OW)!!.words)
        assertEquals(2, line(r, PerformanceTileModel.L_SG_OW)!!.chosen)
        // the band's stops in order: Smart graphics On / Off, Open world's six, City's six, Measure
        val buttons = bandButtons(r)
        assertEquals(15, buttons.size)
        assertTrue("nothing sent while the add-on holds the pair", sent.isEmpty())
        // Open world's Performance: kept, and both pairs sent at once
        tap(r.perf, buttons[2].centerX(), buttons[2].centerY()); lay(r)
        assertEquals(0, SmartPresets.chosen(SmartPresets.Place.OPEN_WORLD))
        assertEquals(PadMapModel.fsgPresetsCells(33, 33, 30, 50), sent.last())
        assertEquals("Performance", line(r, PerformanceTileModel.L_SG_OW)!!.value)
        // City's Quality
        tap(r.perf, buttons[12].centerX(), buttons[12].centerY()); lay(r)
        assertEquals(PadMapModel.fsgPresetsCells(33, 33, 20, 75), sent.last())
        // City's Native (fix/fsg-six-steps): the sixth, right-most step, render scale never under 100 %
        tap(r.perf, buttons[13].centerX(), buttons[13].centerY()); lay(r)
        assertEquals(SmartPresets.NATIVE, SmartPresets.chosen(SmartPresets.Place.CITY))
        assertEquals(PadMapModel.fsgPresetsCells(33, 33, 20, 100), sent.last())
        assertEquals("Native", line(r, PerformanceTileModel.L_SG_CITY)!!.value)
        // Smart graphics Off
        tap(r.perf, buttons[1].centerX(), buttons[1].centerY()); lay(r)
        assertEquals(PadMapModel.fsgModeCells(false), sent.last())
        // Measure (test build)
        tap(r.perf, buttons[14].centerX(), buttons[14].centerY()); lay(r)
        assertEquals(PadMapModel.fsgMeasureCells(1), sent.last())
        doc(presets = true, measuring = 2)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(); lay(r)
        assertEquals(listOf("Stop"), line(r, PerformanceTileModel.L_SG_MEASURE)!!.words)
        tap(r.perf, buttons[14].centerX(), buttons[14].centerY()); lay(r)
        assertEquals(PadMapModel.fsgMeasureCells(0), sent.last())
    }

    @Test fun frameGenerationChangesTheSteps() {
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(true, 2, 0) }
        doc()
        val r = room()
        open(r, PerformanceTileModel.SG)
        assertEquals(listOf("80 fps\nmin 40%", "72 fps\nmin 50%", "68 fps\nmin 60%", "60 fps\nmin 75%", "55 fps\nmin 90%", "50 fps\nmin 100%"),
            line(r, PerformanceTileModel.L_SG_OW)!!.words)
        assertEquals("the targets the add-on gets are half the shown fps", PadMapModel.fsgPresetsCells(34, 60, 20, 50), sent.last())
        assertTrue(PerformanceTileModel.statusParts(PerformanceTileModel.SG, r.perf.state()).contains("Frame generation on: the game draws half"))
    }

    /** the live frames as framesNow builds them: a 30 fps limit, smart mode from the add-on's document */
    private fun limit30() { SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 30, SmartGraphicsMenu.doc?.on == true) } }

    @Test fun smartModeOnIgnoresTheFrameLimit() {
        limit30()
        doc(on = true)
        val r = room()
        open(r, PerformanceTileModel.SG)
        assertEquals("smart mode on: the table's own steps", listOf("33 fps\nmin 33%", "32 fps\nmin 50%", "30 fps\nmin 60%", "28 fps\nmin 75%",
            "25 fps\nmin 90%", "25 fps\nmin 100%"), line(r, PerformanceTileModel.L_SG_OW)!!.words)
        assertEquals(PadMapModel.fsgPresetsCells(30, 60, 30, 50), sent.last())
        assertFalse("no Frame limit note", PerformanceTileModel.statusParts(PerformanceTileModel.SG, r.perf.state()).any { it.startsWith("Frame limit") })
        // smart mode off: the limit caps the steps again (and the note says so)
        doc(on = false)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(); r.perf.requestLayout(); lay(r)
        assertEquals(listOf("30 fps\nmin 33%", "30 fps\nmin 50%", "30 fps\nmin 60%", "28 fps\nmin 75%", "25 fps\nmin 90%", "25 fps\nmin 100%"),
            line(r, PerformanceTileModel.L_SG_OW)!!.words)
        assertEquals(PadMapModel.fsgPresetsCells(30, 60, 30, 50), sent.last())
        assertTrue(PerformanceTileModel.statusParts(PerformanceTileModel.SG, r.perf.state()).contains("Frame limit 30"))
    }

    /**
     * THE THOR'S ONE ROW (feat/city-cpu; the owner, 2026-12-02: "having a city distinction doesn't have any noticable improvement. We
     * can remove those options"): "Everywhere", the measured steps, no City row; a pick sends the same pair for both places
     */
    @Test fun theThorHasOneRow() {
        SmartGraphicsMenu.device = { SmartPresets.Device.THOR }
        doc(presets = true)
        val r = room()
        open(r, PerformanceTileModel.SG)
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_OW, PerformanceTileModel.L_SG_MEASURE),
            PerformanceTileModel.lines(PerformanceTileModel.SG, r.perf.state()).map { it.key })
        val row = line(r, PerformanceTileModel.L_SG_OW)!!
        assertEquals(PerformanceTileModel.SG_ALL, row.label)
        assertEquals("Everywhere", row.label)
        assertEquals(listOf("60 fps\nmin 50%", "60 fps\nmin 60%", "55 fps\nmin 75%", "50 fps\nmin 90%", "50 fps\nmin 95%", "50 fps\nmin 100%"), row.words)
        assertTrue("the add-on holds Balanced for both: nothing sent", sent.isEmpty())
        val buttons = bandButtons(r)
        assertEquals("On / Off, six steps, Measure", 9, buttons.size)
        tap(r.perf, buttons[2].centerX(), buttons[2].centerY()); lay(r)
        assertEquals("Performance: the same pair for the open world and cities", PadMapModel.fsgPresetsCells(60, 50, 60, 50), sent.last())
        // frame generation on: the shown fps doubled
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(true, 2, 0) }
        r.perf.requestLayout(); lay(r)
        assertEquals(listOf("120 fps\nmin 60%", "110 fps\nmin 75%", "100 fps\nmin 90%", "95 fps\nmin 90%", "95 fps\nmin 95%", "95 fps\nmin 100%"),
            line(r, PerformanceTileModel.L_SG_OW)!!.words)
    }

    /**
     * THE LEFTOVER PROFILE NOTICE (feat/city-cpu; the owner's pick, "Yes, add it"): a place's own profile named, "Use the default here"
     * sends code 29's 2 (hub94 or later only); Default, a held profile or an older Hub: nothing
     */
    @Test fun theLeftoverProfileNotice() {
        SmartGraphicsMenu.device = { SmartPresets.Device.THOR }
        doc(presets = true, v = "hub94", ps = "place", pn = "City low", pd = 0)
        val r = room()
        open(r, PerformanceTileModel.SG)
        val keys = PerformanceTileModel.lines(PerformanceTileModel.SG, r.perf.state()).map { it.key }
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_OW, PerformanceTileModel.L_SG_DEFAULT,
            PerformanceTileModel.L_SG_MEASURE), keys)
        val notice = line(r, PerformanceTileModel.L_SG_DEFAULT)!!
        assertEquals("This place uses your Smart Graphics profile 'City low'", notice.label)
        assertEquals(listOf("Use the default here"), notice.words)
        val b = bandButtons(r)
        assertEquals(10, b.size)
        tap(r.perf, b[8].centerX(), b[8].centerY()); lay(r)
        assertEquals(PadMapModel.fsgDefaultHereCells(), sent.last())
        // the place kind's profile: the same notice
        doc(presets = true, v = "hub94", ps = "type", pn = "City low", pd = 0)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(); r.perf.requestLayout(); lay(r)
        assertNotNull(line(r, PerformanceTileModel.L_SG_DEFAULT))
        // an older Hub would read the 2 as smart mode Off: never sent
        doc(presets = true, v = "hub93", ps = "place", pn = "City low", pd = 0)
        val n = sent.size
        assertFalse(SmartGraphicsMenu.useDefaultHere())
        assertEquals(n, sent.size)
        // Default, a held profile, nothing read: no line
        for ((ps, pd) in listOf("place" to 1, "held" to 0, "default" to 1)) {
            doc(presets = true, v = "hub94", ps = ps, pn = "City low", pd = pd)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(); r.perf.requestLayout(); lay(r)
            assertNull("$ps $pd", line(r, PerformanceTileModel.L_SG_DEFAULT))
            assertFalse(SmartGraphicsMenu.useDefaultHere())
        }
    }

    @Test fun releaseBuildsHaveNoMeasure() {
        SmartGraphicsMenu.testOnly = { false }
        doc(presets = true)
        val r = room()
        open(r, PerformanceTileModel.SG)
        assertEquals(listOf(PerformanceTileModel.L_SG_MODE, PerformanceTileModel.L_SG_OW, PerformanceTileModel.L_SG_CITY),
            PerformanceTileModel.lines(PerformanceTileModel.SG, r.perf.state()).map { it.key })
        assertFalse("no measure even if asked", SmartGraphicsMenu.measure(true))
        assertTrue(sent.isEmpty())
    }

    @Test fun theControllerWalksIntoTheBand() {
        doc(presets = true)
        val r = room(); hold(r)
        r.perf.requestLayout(); lay(r)
        assertNotNull(r.perf.tileBox(PerformanceTileModel.SG))
        // the cursor onto the tile: down to the second row (Stream settings), right once (Smart Graphics)
        var guard = 0
        while (guard++ < 12 && r.perf.openTile == null) {
            val f = r.pad.focusBox()
            val sgNow = r.perf.focusTargets()[r.perf.tileIds().indexOf(PerformanceTileModel.SG)]
            val sgAt = android.graphics.RectF(sgNow)
            if (f != null && kotlin.math.abs(f.width() - sgAt.width()) < 1f && kotlin.math.abs(f.height() - sgAt.height()) < 1f &&
                f.left > sgAt.left - 1f && guard > 3) { press(r, "PAD1"); break }
            press(r, if (guard <= 3) "PADDDOWN" else "PADDRIGHT")
        }
        assertEquals("A on the tile opens its band", PerformanceTileModel.SG, r.perf.openTile)
        // down into the band, down again and again: the step rows; A on one picks it (sent)
        val rowTop = bandButtons(r)[2].top
        var g2 = 0
        while (g2++ < 6 && (r.pad.focusBox()?.top ?: 0f) < rowTop - 1f) press(r, "PADDDOWN")
        val f = r.pad.focusBox()!!
        assertTrue("Down: the cursor reaches the step rows (${f.top} vs $rowTop)", f.top >= rowTop - 1f && f.height() < GameUiTiles.TILE_H)
        val n = sent.size
        press(r, "PAD1")
        assertTrue("A on a step sends the presets", sent.size > n)
        press(r, "PAD2")                                             // B closes the band
        press(r, "PAD2")
        assertNull(r.perf.openTile)
    }

    @Test fun noLiveGameModeOffStepsKept() {
        SmartGraphicsMenu.set(SmartGraphicsMenu.parse(JSONObject().put("type", "fsg").put("i", 1).put("on", 1).put("t", 60).put("f", 75),
            SystemClock.uptimeMillis() - SmartGraphicsMenu.STALE_MS - 1))
        val s = PerformanceTileModel.State(sg = PerformanceTileModel.Sg(SmartGraphicsMenu.doc, live = false, test = true))
        val lines = PerformanceTileModel.lines(PerformanceTileModel.SG, s)
        assertEquals(setOf(0, 1), lines.first { it.key == PerformanceTileModel.L_SG_MODE }.off)
        assertEquals(setOf(0), lines.first { it.key == PerformanceTileModel.L_SG_MEASURE }.off)
        assertTrue(lines.filter { it.key in PerformanceTileModel.SG_ROWS }.all { it.off.isEmpty() })
        assertEquals(PerformanceTileModel.SG_OFFLINE, PerformanceTileModel.statusParts(PerformanceTileModel.SG, s).first())
        // a pick with no live game: kept, not sent
        assertFalse(SmartGraphicsMenu.pick(SmartPresets.Place.CITY, 1))
        assertEquals(1, SmartPresets.chosen(SmartPresets.Place.CITY))
    }

    // ---------------------------------------------------------------- the renders (FSG_SHOTS_DIR)

    @Test fun shots() {
        val out = System.getenv("FSG_SHOTS_DIR")?.let { File(it) } ?: return
        out.mkdirs()
        fun save(v: View, name: String, h: Int) {
            val b = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(Theme.ink)
            RoomGround.settings(c, android.graphics.RectF(0f, 0f, W.toFloat(), h.toFloat()))
            v.draw(c)
            File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
        doc(on = true, target = 45, floor = 60, fps = 52, scale = 72, presets = true)
        val r = room(); hold(r)
        r.perf.requestLayout(); lay(r)
        save(r, "fsg_1_tab", H)
        open(r, PerformanceTileModel.SG)
        repeat(2) { lay(r) }
        // the Performance tab's whole part with the band open (a page taller than the screen: the part drawn alone, its own height)
        val p = r.perf
        p.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        p.layout(0, 0, W, p.measuredHeight)
        save(p, "perf_fsg", p.measuredHeight)
        save(r, "fsg_2_band_room", H)
        SmartGraphicsMenu.testOnly = { false }
        p.requestLayout(); p.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        p.layout(0, 0, W, p.measuredHeight)
        save(p, "fsg_3_band_release", p.measuredHeight)
        SmartGraphicsMenu.testOnly = { true }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(true, 2, 0) }
        doc(on = false, target = 25, floor = 75, fps = 41, scale = 90, presets = true, measuring = 3)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        p.requestLayout(); p.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        p.layout(0, 0, W, p.measuredHeight)
        save(p, "fsg_4_band_fg_measuring", p.measuredHeight)
        Tr.setChoice(app, "es")
        p.requestLayout(); p.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        p.layout(0, 0, W, p.measuredHeight)
        save(p, "fsg_5_band_es", p.measuredHeight)
        // a 30 fps frame limit: smart mode on ignores it (the table's steps), off caps them (the muted "Frame limit 30")
        Tr.setChoice(app, "auto")
        FrameGen.askLimit(30)                                        // the Frame limit tile says the same 30
        limit30()
        for ((on, name) in listOf(true to "fsg_6_limit30_smart_on", false to "fsg_7_limit30_smart_off")) {
            doc(on = on, target = 45, floor = 60, fps = 52, scale = 72, presets = true)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            p.requestLayout(); p.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            p.layout(0, 0, W, p.measuredHeight)
            save(p, name, p.measuredHeight)
        }
        // feat/city-cpu: the Thor's one row and the leftover profile notice
        FrameGen.askLimit(0)
        SmartGraphicsMenu.device = { SmartPresets.Device.THOR }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 0) }
        doc(on = false, target = 55, floor = 75, fps = 20, scale = 33, presets = true, v = "hub94", ps = "place", pn = "City low", pd = 0)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        p.requestLayout(); p.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        p.layout(0, 0, W, p.measuredHeight)
        save(p, "fsg_8_thor_one_row_notice", p.measuredHeight)
    }
}
