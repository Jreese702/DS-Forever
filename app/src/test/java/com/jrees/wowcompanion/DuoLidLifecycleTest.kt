package com.jrees.wowcompanion

import android.view.Display
import com.jrees.wowcompanion.BottomParkLifecycleTest.LauncherHooksActivity
import com.jrees.wowcompanion.fork.DsForeverScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import java.util.Calendar

/**
 * THE DUO'S LID (the owner, 2026-12-01: closed the Retroid Pocket Duo's clamshell, and at the reopen the top screen showed "Launching the
 * game."; "I did not restart I just closed the duo"). The lid (its hall_switch) turns both panels off, and the bottom panel's display may
 * go away altogether and come back (with the same id or a new one). On the REAL DsForeverScreen / HostPresentation / CompanionHost driven
 * through the launcher MainActivity's own hooks (BottomParkLifecycleTest's activity), with the game attached: whatever the lid does to
 * the displays, inside this process the game stays attached (no detach, no stop, no new launch - LaunchLoad stays idle), the launcher's
 * activity is never finished or started again, and the bottom screen comes back on the bottom display once it is there again. The same
 * steps on the Thor's layout (1240 x 1080) give the same result: its path is unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class DuoLidLifecycleTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var root: File
    private lateinit var log: File
    private var seq = 0

    @Before fun up() {
        if (System.getenv("BOTTOM_PARK_LOG") != null) org.robolectric.shadows.ShadowLog.stream = System.out
        BottomSync.clear(); DocMemory.shared.clear()
        root = File(app.cacheDir, "wf-${System.nanoTime()}").apply { mkdirs() }
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageState(android.os.Environment.MEDIA_MOUNTED)
        org.robolectric.shadows.ShadowEnvironment.addExternalDir(File(root, "sdcard").path)
        app.getSharedPreferences(GameFiles.PREFS, android.content.Context.MODE_PRIVATE).edit().putString(GameFiles.KEY_GAME_PATH, root.path).commit()
        log = File(GamePaths.log(root.path)).apply { parentFile?.mkdirs(); writeText("") }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    @After fun down() {
        LauncherHooksActivity.onDisplay = null
        runCatching { DsForeverScreen.closeAll() }
        GameInput.away = false
        root.deleteRecursively()
    }

    private fun write(json: String) {
        val c = Calendar.getInstance()
        val stamp = "%d/%d %02d:%02d:%02d.%03d".format(c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY),
            c.get(Calendar.MINUTE), c.get(Calendar.SECOND), c.get(Calendar.MILLISECOND))
        log.appendText("$stamp  [N][Lua] WCB1|${++seq}|1/1|$json\r\n")
    }

    private fun field(o: Any, name: String): Any? {
        var c: Class<*>? = o.javaClass
        while (c != null) {
            runCatching { return c.getDeclaredField(name).apply { isAccessible = true }.get(o) }
            c = c.superclass
        }
        error("no field $name on ${o.javaClass}")
    }

    /** every activity started, with the elapsed time it was seen at (sampled at each settle step: H, the round-3 review) */
    private val started = ArrayList<Pair<Long, android.content.Intent>>()
    private var watched: android.app.Activity? = null

    private fun settle(ms: Long = 3_000, done: () -> Boolean = { false }) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(50)); ShadowLooper.idleMainLooper()
            watched?.let { a -> while (true) started.add(android.os.SystemClock.elapsedRealtime() to (shadowOf(a).nextStartedActivity ?: break)) }
            if (done()) return
            Thread.sleep(20)
        }
    }

    private fun display(id: Int, f: (org.robolectric.android.internal.DisplayConfig) -> Unit) {
        ShadowDisplayManager::class.java.getDeclaredMethod("changeDisplay", Int::class.javaPrimitiveType, org.robolectric.util.Consumer::class.java)
            .apply { isAccessible = true }
            .invoke(null, id, object : org.robolectric.util.Consumer<org.robolectric.android.internal.DisplayConfig> {
                override fun accept(t: org.robolectric.android.internal.DisplayConfig) = f(t)
            })
    }

    /** a built-in presentation panel of [qualifiers] (the Duo: w1280dp-h960dp; the Thor: w1240dp-h1080dp) */
    private fun bottomPanel(qualifiers: String): Int {
        val id = ShadowDisplayManager.addDisplay(qualifiers, Display.FLAG_PRESENTATION)
        display(id) { it.type = 1; it.flags = Display.FLAG_PRESENTATION }
        return id
    }

    private val sink = object : InputSink.Sink { override fun key(xKeycode: Int, down: Boolean) {}; override fun tap(fx: Float, fy: Float) {} }
    private fun screen() = DsForeverScreen.current!!
    private fun shown(): Any? = field(screen(), "shown")
    private fun shownDisplay(): Int? = shown()?.let { w -> w.javaClass.getMethod("getDisplayId").apply { isAccessible = true }.invoke(w) as Int }
    private fun host(): CompanionHost = field(shown()!!, "host") as CompanionHost
    private fun tail(h: CompanionHost): LogTail? = field(h, "tail") as? LogTail
    private fun offset(t: LogTail): Long = field(t, "offset") as Long
    private fun gameOn(): Boolean = field(screen(), "gameOn") as Boolean

    /**
     * the lid's ways with the bottom panel: only its state OFF / ON; the display removed and listed again (the same id, or a new one).
     * (A panel listed again only after the resume goes through the same update() - the display listener's onDisplayAdded - but
     * Robolectric's ShadowDisplayManager does not list a display added while the activity is resumed with its presentation flag, so
     * that order is left to the device test)
     */
    private enum class Lid { PANELS_OFF, BOTTOM_REMOVED, BOTTOM_REMOVED_NEW_ID }

    /** the game up on the top screen, DS Forever's bottom screen on [qualifiers]' panel; then the lid closed and opened [lid]'s way */
    private fun lidCloseAndOpen(qualifiers: String, lid: Lid) {
        val bottom = bottomPanel(qualifiers)
        write("""{"type":"quests","q":{"n":1}}""")
        val c = Robolectric.buildActivity(LauncherHooksActivity::class.java).setup()
        settle(6_000) { shown() != null && tail(host())?.let { offset(it) == log.length() } == true }
        assertNotNull("$lid: the bottom window is up", shown())
        assertEquals(bottom, shownDisplay())
        screen().attachGame(sink)
        LauncherHooks.gameStartSec = 1_000L
        val ds = screen()
        val launcher = c.get()
        watched = launcher
        assertEquals(LaunchLoad.Phase.IDLE, LaunchLoad.phase)

        // THE LID CLOSES: the screens off - the launcher's activity paused and stopped (no leave hint), the panels OFF
        c.pause().stop(); settle(300)
        display(bottom) { it.state = Display.STATE_OFF }; settle(300)
        when (lid) {
            Lid.PANELS_OFF -> {}
            else -> { ShadowDisplayManager.removeDisplay(bottom); settle(1_000) }
        }
        assertSame("$lid: the same DS Forever while the lid is shut", ds, DsForeverScreen.current)
        assertTrue("$lid: the game stays attached while the lid is shut", gameOn())
        assertFalse("$lid: the launcher's activity is never finished", launcher.isFinishing)

        // THE LID OPENS: the panel back (same id / a new id / only after the resume), the launcher's activity resumed
        var back = bottom
        when (lid) {
            Lid.PANELS_OFF -> display(bottom) { it.state = Display.STATE_ON }
            Lid.BOTTOM_REMOVED -> back = bottomPanel(qualifiers)
            Lid.BOTTOM_REMOVED_NEW_ID -> { bottomPanel("w10dp-h10dp").also { ShadowDisplayManager.removeDisplay(it) }; back = bottomPanel(qualifiers) }
        }
        settle(300)
        assertTrue("$lid: no activity started through the lid's close (${started.map { it.second.component }})", started.isEmpty())
        c.start().resume()
        val resumedAt = android.os.SystemClock.elapsedRealtime()
        settle(500)
        settle(8_000) { shownDisplay() == back && field(shown()!!, "up") == true && field(shown()!!, "parkedNow") == false }
        // H (the round-3 review): the check no longer rides on how long the wait above took. Nothing at all is started while the bottom
        // screen comes back; the ONLY start ever allowed after the lid is the bottom anchor, and only once the screens have settled
        // (BottomAnchor.RETURN_SETTLE_MS after the reopen) - the very rule under test, now asserted at the time each start was seen
        val anchorName = com.jrees.wowcompanion.fork.BottomAnchorActivity::class.java.name
        for ((at, intent) in started) {
            assertEquals("$lid: no activity started but the bottom anchor (no relaunch, no move)", anchorName, intent.component?.className)
            assertTrue("$lid: the anchor never before the settle (${at - resumedAt} ms after the reopen)",
                at - resumedAt >= com.jrees.wowcompanion.fork.BottomAnchor.RETURN_SETTLE_MS)
        }
        assertTrue("$lid: the anchor at most once (${started.size})", started.size <= 1)

        assertSame("$lid: the same DS Forever after the lid", ds, DsForeverScreen.current)
        assertTrue("$lid: the game still attached (the same run)", gameOn())
        assertEquals("$lid: the same game run", 1_000L, LauncherHooks.gameStartSec)
        assertEquals("$lid: no launch screen (no new launch)", LaunchLoad.Phase.IDLE, LaunchLoad.phase)
        assertFalse("$lid: the launcher's activity never finished", launcher.isFinishing)
        assertNull("$lid: no activity started (no relaunch, no move)", shadowOf(launcher).nextStartedActivity)
        // and the settle brings the anchor back by itself (the Duo's kill guard returns after the lid without a top loss)
        settle(10_000) { started.isNotEmpty() }
        assertEquals("$lid: the bottom anchor back by itself after the settle", anchorName, started.singleOrNull()?.second?.component?.className)
        assertTrue("$lid: after the settle", started.single().first - resumedAt >= com.jrees.wowcompanion.fork.BottomAnchor.RETURN_SETTLE_MS)
        assertEquals("$lid: DS Forever's bottom screen back on the bottom panel", back, shownDisplay())
        assertEquals("$lid: shown, not parked", false, field(shown()!!, "parkedNow"))
        c.pause().stop().destroy()
    }

    @Test fun theDuosLidPanelsOff() = lidCloseAndOpen(DUO, Lid.PANELS_OFF)
    @Test fun theDuosLidBottomDisplayRemovedAndBack() = lidCloseAndOpen(DUO, Lid.BOTTOM_REMOVED)
    @Test fun theDuosLidBottomDisplayBackWithANewId() = lidCloseAndOpen(DUO, Lid.BOTTOM_REMOVED_NEW_ID)

    @Test fun theThorsSleepUnchanged() = lidCloseAndOpen(THOR, Lid.PANELS_OFF)
    @Test fun theThorsBottomDisplayRemovedAndBackUnchanged() = lidCloseAndOpen(THOR, Lid.BOTTOM_REMOVED)
    @Test fun theThorsBottomDisplayBackWithANewIdUnchanged() = lidCloseAndOpen(THOR, Lid.BOTTOM_REMOVED_NEW_ID)

    private companion object {
        const val DUO = "w1280dp-h960dp"
        const val THOR = "w1240dp-h1080dp"
    }
}
