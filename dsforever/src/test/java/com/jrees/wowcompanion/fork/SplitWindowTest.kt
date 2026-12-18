package com.jrees.wowcompanion.fork

import android.app.Activity
import com.jrees.wowcompanion.SingleScreen
import com.jrees.wowcompanion.SplitScreen
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * ISSUE 717 SPLIT SCREEN, single screen mode's window (TopWindow) as the host sees it: with the split in use it is the bottom half
 * (2160 x 928 on an unfolded Fold) and its rooms the panel of that half; every other case - the Thor, a wide phone, the Fold with the
 * setting Off, the split ended - the very size and panel of today. The window's own placement and the small windows' offset need a
 * device (Dialogs on the launcher's activity): their code is pinned here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SplitWindowTest {
    @Before fun clean() { SplitScreen.reset(); SingleScreen.reset() }
    @After fun after() { SplitScreen.reset(); SingleScreen.reset() }

    private fun window(w: Int, h: Int): TopWindow {
        RuntimeEnvironment.setQualifiers("w${w}dp-h${h}dp-mdpi")
        val a = Robolectric.buildActivity(OnDisplay0::class.java).setup().get()
        return TopWindow(a, DsForeverScreen(a))
    }

    /** Robolectric's activity context is not a display context (ContextImpl.getDisplay throws); on a device it is display 0 here */
    class OnDisplay0 : Activity() {
        @Suppress("DEPRECATION") override fun getDisplay(): android.view.Display = windowManager.defaultDisplay
    }

    private fun oneScreen() = SingleScreen.set(true, SingleScreen.Why.DEVICE, 1L)
    private fun splitOn() = SplitScreen.begin(true, true, 2160, 1856, otherScreen = false, swap = false, portrait = false)

    @Test fun theFoldSplit() {
        oneScreen(); splitOn()
        val t = window(2160, 1856)
        assertEquals(2160, t.screenW)
        assertEquals(928, t.screenH)
        assertArrayEquals(intArrayOf(547, 0, 1612, 928), t.box)
        assertFalse(t.stale())
    }

    @Test fun theFoldWithTheSettingOffIsToday() {
        oneScreen()
        SplitScreen.begin(false, true, 2160, 1856, otherScreen = false, swap = false, portrait = false)
        val t = window(2160, 1856)
        assertEquals(2160, t.screenW)
        assertEquals(1856, t.screenH)
        assertArrayEquals(SingleScreen.panelBox(2160, 1856), t.box)
        assertFalse(t.stale())
    }

    @Test fun theThorAndAWidePhoneAreToday() {
        for ((w, h) in listOf(1920 to 1080, 2400 to 1080)) {
            SplitScreen.reset(); SingleScreen.reset()
            oneScreen()
            // the setting On cannot start there (not near-square): today's window
            SplitScreen.begin(true, true, w, h, otherScreen = false, swap = false, portrait = false)
            val t = window(w, h)
            assertEquals(w, t.screenW)
            assertEquals(h, t.screenH)
            assertArrayEquals(SingleScreen.panelBox(w, h), t.box)
        }
    }

    @Test fun theThorsButtonNeverSplits() {
        // single screen mode by the wheel's button (a two-screen device): never the split, even with the split latched somehow
        SingleScreen.set(true, SingleScreen.Why.USER, 1L)
        splitOn()
        val t = window(1920, 1080)
        assertEquals(1080, t.screenH)
        assertArrayEquals(SingleScreen.panelBox(1920, 1080), t.box)
        assertFalse(t.stale())
    }

    @Test fun theSplitsStartAndEndMakeTheWindowAgain() {
        oneScreen()
        val before = window(2160, 1856)
        assertFalse(before.stale())
        splitOn()
        assertTrue("the game started split: the whole-screen window goes", before.stale())
        val split = window(2160, 1856)
        assertFalse(split.stale())
        SplitScreen.fallBack(SplitScreen.OTHER_SCREEN)
        assertTrue("fell back: the split window goes", split.stale())
    }

    @Test fun pinnedTheWindowIsTheBottomHalfAndTheSmallWindowsFollow() {
        fun code(rel: String) = listOf(File(rel), File("../$rel")).first { it.isFile }.readText()
        val top = code("dsforever/src/main/java/com/jrees/wowcompanion/fork/TopWindow.kt")
        val create = top.substringAfter("override fun onCreate(savedInstanceState: Bundle?) {").substringBefore("\n    }\n")
        assertTrue(create.contains("a.x = 0; a.y = p.splitY; a.width = p.w; a.height = p.bottomH"))
        assertTrue("only while split", create.contains("split?.let { p ->"))
        assertTrue(top.contains("SubWindow(activity, id, split?.splitY ?: 0)"))
        val sub = code("dsforever/src/main/java/com/jrees/wowcompanion/fork/SingleSub.kt")
        assertTrue(sub.contains("a.x = bounds[0]; a.y = bounds[1] + dy"))
        assertTrue(sub.contains("a.x = l; a.y = t + dy;"))
        assertTrue("no offset by default", sub.contains("private val dy: Int = 0"))
    }
}
