package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ISSUE 717 SPLIT SCREEN'S ROW (the user's pick "Setting, offered on Folds"): General > Look > Split screen, Off / On, only where the
 * launcher found a near-square screen with no other screen (SplitScreen.offered); Off by default; a change while a game runs says
 * "From the next game start" beside the row. Everywhere else (the Thor, the Duo, a phone) the Look group is exactly today's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SplitScreenRowTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private var game = false

    @After fun clean() {
        Settings.splitScreen = false
        SplitScreen.offered = false
        SplitScreen.end()
        Tr.setChoice(app, "auto")
    }

    private fun room(offered: Boolean): Pair<SettingsRoom, GeneralTilesView> {
        Settings.init(app); SettingsTabs.init(app)
        SplitScreen.offered = offered
        val v = SettingsView(app) { }
        v.loginRow = true
        v.gameRunning = { game }
        val act = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val r = SettingsRoom(act, v) { null }
        act.setContentView(r)
        r.show(SettingsTabs.Tab.GENERAL)
        lay(r)
        return r to r.groupBoxes.first { it.group == SettingsTabs.Group.LOOK }.parts.single() as GeneralTilesView
    }

    private fun lay(r: View, w: Int = 1240, h: Int = 1080 - Strip.HEIGHT) {
        for (k in 0..2) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            r.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            r.layout(0, 0, w, h)
            r.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)))
        }
    }

    private fun tap(s: View, r: RectF) {
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY(), 0)
        val up = MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, r.centerX(), r.centerY(), 0)
        s.dispatchTouchEvent(down); s.dispatchTouchEvent(up)
    }

    @Test fun theRuleAlone() {
        val look = SettingsTabs.Group.LOOK
        assertEquals("today's Look rows", listOf(GeneralTiles.Row.LANGUAGE), GeneralTiles.rows(look, true, false, splitRow = false))
        assertEquals(listOf(GeneralTiles.Row.LANGUAGE, GeneralTiles.Row.SPLIT_SCREEN), GeneralTiles.rows(look, true, false, splitRow = true))
        // never in another group
        for (g in SettingsTabs.Group.values().filter { it != look })
            assertFalse(g.name, GeneralTiles.Row.SPLIT_SCREEN in GeneralTiles.rows(g, true, false, splitRow = true))
        SplitScreen.offered = false
        assertEquals("the default reads the launcher's answer", listOf(GeneralTiles.Row.LANGUAGE), GeneralTiles.rows(look, true, false))
    }

    /** the Thor, the Duo, a phone (never offered): the Look group exactly as today */
    @Test fun hiddenWhereNotOffered() {
        val (_, s) = room(offered = false)
        assertEquals(listOf(GeneralTiles.Row.LANGUAGE), s.rowIds())
        assertTrue(s.controlBoxes(GeneralTiles.Row.SPLIT_SCREEN).isEmpty())
    }

    @Test fun offeredOffByDefaultOnSaves() {
        val (r, s) = room(offered = true)
        assertEquals(listOf(GeneralTiles.Row.LANGUAGE, GeneralTiles.Row.SPLIT_SCREEN), s.rowIds())
        assertFalse("Off by default", Settings.splitScreen)
        val segs = s.controlBoxes(GeneralTiles.Row.SPLIT_SCREEN)
        assertEquals("Off / On", 2, segs.size)
        for (b in segs) assertTrue("the cursor stops on it", s.focusTargets().any { it == b })
        tap(s, segs[1])
        assertTrue(Settings.splitScreen)
        assertNull("no game: nothing to say (it applies at the start)", s.splitNote())
        lay(r)
        tap(s, s.controlBoxes(GeneralTiles.Row.SPLIT_SCREEN)[0])
        assertFalse(Settings.splitScreen)
    }

    @Test fun aChangeWhileTheGameRunsSaysWhenItApplies() {
        game = true
        Settings.init(app)
        Settings.splitScreen = false
        // the running game started with Off
        SplitScreen.begin(saved = false, fresh = true, d0w = 2160, d0h = 1856, otherScreen = false, swap = false, portrait = false)
        val (r, s) = room(offered = true)
        assertNull(s.splitNote())
        tap(s, s.controlBoxes(GeneralTiles.Row.SPLIT_SCREEN)[1])
        assertTrue(Settings.splitScreen)
        assertFalse("nothing changes in this game", SplitScreen.inUse)
        assertEquals(SplitScreen.NEXT_START, s.splitNote())
        lay(r)
        tap(s, s.controlBoxes(GeneralTiles.Row.SPLIT_SCREEN)[0])
        assertNull("back to the running game's choice", s.splitNote())
    }
}
