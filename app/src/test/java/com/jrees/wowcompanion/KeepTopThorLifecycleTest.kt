package com.jrees.wowcompanion

import android.app.ActivityManager
import android.view.Display
import com.jrees.wowcompanion.fork.DsForeverScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowActivityManager
import org.robolectric.shadows.ShadowAppTask
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * ISSUE 56 (2026-12-21): THE IN-GAME GUARD ON THE AYN THOR, on the real DsForeverScreen with its real watch thread, driven through the
 * launcher's own callbacks: the bottom screen's home app takes Android's top from the game (its activity still resumed, its window still
 * focused, the rank 50) and the game's task is asked to the front; every way the top is rightly somewhere else, nothing moves - Home (the
 * top goes, then the pause), something over the game, typing, a picker, a TV, single screen mode, the game's end. Home right behind a loss
 * the guard answered too, and the lid. With the game back in front nothing more is asked, and a loss no move ends is asked about now and
 * then only. A stalled main thread leaves the word to Android. Off by hand for one game. Any other device: as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [KeepTopThorLifecycleTest.Moves::class])
@LooperMode(LooperMode.Mode.PAUSED)
class KeepTopThorLifecycleTest {
    /** what is asked of Android: the task moves, each with the (fake) time it came at */
    @Implements(ActivityManager::class)
    class Moves : ShadowActivityManager() {
        @Implementation fun moveTaskToFront(taskId: Int, flags: Int) { synchronized(asked) { asked.add(taskId to android.os.SystemClock.elapsedRealtime()) } }
        companion object { val asked = ArrayList<Pair<Int, Long>>() }
    }

    /** the launcher's MainActivity as DS Forever's screen sees it: a ComponentActivity (its lifecycle says "resumed") with the same hooks */
    class Launcher : androidx.activity.ComponentActivity() {
        /** Robolectric's activity context is not a display context; on a device it is display 0 here */
        @Suppress("DEPRECATION") override fun getDisplay(): Display = windowManager.defaultDisplay
        override fun onCreate(b: android.os.Bundle?) { super.onCreate(b); DsForeverScreen.begin(this) }
        override fun onResume() { super.onResume(); if (!DsForeverScreen.moveToTop(this, true)) DsForeverScreen.current?.show() }
        public override fun onUserLeaveHint() { DsForeverScreen.leaveHintFor(this); DsForeverScreen.hideFor(this); super.onUserLeaveHint() }
        override fun onTopResumedActivityChanged(top: Boolean) {
            super.onTopResumedActivityChanged(top)
            WinFocus.noteTop(top, android.os.SystemClock.elapsedRealtime())
            DsForeverScreen.topResumedFor(this, top)
        }
        override fun onPause() { DsForeverScreen.hideFor(this); super.onPause() }
        override fun onStop() { DsForeverScreen.hideFor(this); super.onStop() }
        override fun onDestroy() { DsForeverScreen.end(this); super.onDestroy() }
    }

    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var root: File
    private lateinit var c: ActivityController<Launcher>
    /** our own rank as the killer reads it (MemWatch.adjRead, the watch's one source) */
    @Volatile private var rank = 0
    private var rankFile: Any? = null

    @Before fun up() {
        BottomSync.clear(); DocMemory.shared.clear()
        root = File(app.cacheDir, "wf-${System.nanoTime()}").apply { mkdirs() }
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageState(android.os.Environment.MEDIA_MOUNTED)
        org.robolectric.shadows.ShadowEnvironment.addExternalDir(File(root, "sdcard").path)
        app.getSharedPreferences(GameFiles.PREFS, android.content.Context.MODE_PRIVATE).edit().putString(GameFiles.KEY_GAME_PATH, root.path).commit()
        File(GamePaths.log(root.path)).apply { parentFile?.mkdirs(); writeText("") }
        synchronized(Moves.asked) { Moves.asked.clear() }
        adjRead().let { f -> rankFile = f.get(null); f.set(null, { "$rank\n" }) }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    @After fun down() {
        runCatching { DsForeverScreen.closeAll() }
        runCatching { SingleScreen::class.java.getDeclaredMethod("reset").apply { isAccessible = true }.invoke(SingleScreen) }
        rankFile?.let { adjRead().set(null, it) }
        ScreenSwap.take(false)
        WinFocus.noteTop(true, 0L)
        GameInput.away = false
        DiagLog.onEndedByItself = null                                   // the bottom screen's host leaves it set: ProblemReportTest saved a report by itself
        root.deleteRecursively()
    }

    private fun adjRead() = MemWatch::class.java.getDeclaredField("adjRead").apply { isAccessible = true }
    private fun asTheThor() {
        org.robolectric.shadows.ShadowBuild.setManufacturer("AYN")
        org.robolectric.shadows.ShadowBuild.setModel("AYN Thor")
        assertTrue(com.jrees.wowcompanion.fork.PadFocus.thor(android.os.Build.MANUFACTURER, android.os.Build.MODEL))
    }

    private fun display(id: Int, f: (org.robolectric.android.internal.DisplayConfig) -> Unit) {
        ShadowDisplayManager::class.java.getDeclaredMethod("changeDisplay", Int::class.javaPrimitiveType, org.robolectric.util.Consumer::class.java)
            .apply { isAccessible = true }
            .invoke(null, id, object : org.robolectric.util.Consumer<org.robolectric.android.internal.DisplayConfig> {
                override fun accept(t: org.robolectric.android.internal.DisplayConfig) = f(t)
            })
    }
    /** a presentation screen: the Thor's bottom panel ([type] 1, built in), a TV (2, external) */
    private fun panel(qualifiers: String, type: Int) {
        val id = ShadowDisplayManager.addDisplay(qualifiers, Display.FLAG_PRESENTATION)
        display(id) { it.type = type; it.flags = Display.FLAG_PRESENTATION }
    }

    /** [ms] go by, for the main thread (fake time, [step] ms at a time) and for the watch thread (its sleeps are real) alike */
    private fun live(ms: Long, main: Boolean = true, step: Long = 10) {
        var t = 0L
        while (t < ms) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(step))
            if (main) ShadowLooper.idleMainLooper()
            Thread.sleep(10); t += step
        }
    }
    private fun moves(): List<Pair<Int, Long>> = synchronized(Moves.asked) { Moves.asked.toList() }
    private fun now() = android.os.SystemClock.elapsedRealtime()
    private fun lines() = ShadowLog.getLogsForTag("WCMEM").map { it.msg }.filter { it.startsWith("keep top: ") }

    private val sink = object : InputSink.Sink { override fun key(xKeycode: Int, down: Boolean) {}; override fun tap(fx: Float, fy: Float) {} }
    private fun screen() = DsForeverScreen.current!!
    private fun shown(): Any? = DsForeverScreen::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(screen())

    /** in the game: the launcher in front, DS Forever's window on the bottom panel, the rank 0 */
    private fun play(tv: Boolean = false) {
        panel("w1240dp-h1080dp", 1)
        if (tv) panel("w1920dp-h1080dp", 2)
        c = Robolectric.buildActivity(Launcher::class.java).setup()
        c.topActivityResumed(true); c.windowFocusChanged(true)
        assertTrue("the game's window has the top screen's focus", c.get().hasWindowFocus())
        var t = 0; while (shown() == null && t++ < 600) live(20)
        assertNotNull("DS Forever's window is on the bottom screen", shown())
        screen().attachGame(sink)
        live(600)
        assertEquals("nothing to win back yet", emptyList<Any>(), moves())
    }
    /** Android's word that another app's activity is the top one now, and what follows from it: the rank */
    private fun theTopGoes() { c.topActivityResumed(false); rank = 50 }
    private fun theTopIsBack() { c.topActivityResumed(true); rank = 0 }
    private fun home() { c.get().onUserLeaveHint(); c.pause().stop() }

    // ---------------------------------------------------------------- the case it is for

    @Test fun theBottomScreensHomeAppTakesTheTopAndTheGameGetsItBack() {
        asTheThor(); play()
        val lost = now()
        theTopGoes()
        live(80)
        assertEquals("not before the main thread has looked again", emptyList<Any>(), moves())
        live(400)
        assertTrue("the game's task asked to the front", moves().isNotEmpty() && moves().all { it.first == c.get().taskId })
        val first = moves().first().second - lost
        assertTrue("$first ms after the loss", first >= com.jrees.wowcompanion.fork.PadFocus.GAME_LOOK_MS)
        assertTrue("in the memory log: ${lines()}", lines().any { it.startsWith("keep top: the top went at ") } &&
            lines().any { it.startsWith("keep top: DS Forever's rank 0 -> 50 at ") } && lines().any { it.contains("the game's task to the front asked from the watch at ") })
        theTopIsBack()
        live(300)
        assertTrue(lines().any { it.startsWith("keep top: DS Forever's rank 50 -> 0 at ") })
        // the game has the top again: the open guard only reads, it asks for nothing (a move then could meet a Home press and undo it)
        val won = moves().size
        live(1_500)
        assertEquals("nothing to win back", won, moves().size)
        // so the last four lines, all a kill report has room for (MemWatch.TOP_LINES), tell the whole loss
        val four = listOf("the top went at ", "DS Forever's rank 0 -> 50 at ", "rank 50: the game's task to the front asked from the watch at ",
            "DS Forever's rank 50 -> 0 at ")
        // (in any order: the watch may write the rank before the main thread's look writes the loss, each with its own time)
        lines().takeLast(4).let { l -> for (f in four) assertTrue("$f in $l", l.any { it.startsWith("keep top: $f") }) }
        // taken again while the guard is open (a storm restarts that app over and over): at once, no second word of the main thread
        val n = moves().size
        theTopGoes()
        live(400, main = false)
        assertTrue("no second wait", moves().size > n)
        theTopIsBack()
        // and quiet again once it is over (4 s after the last loss)
        live(4_600); val quiet = moves().size
        live(1_000)
        assertEquals(quiet, moves().size)
    }

    /** something insists on the top, or Android never gives it back (issue 697: on an AYANEO no move ever did) */
    @Test fun aLossNoMoveEndsIsAskedAboutNowAndThenOnly() {
        asTheThor(); play()
        theTopGoes(); live(400)
        assertTrue(moves().isNotEmpty())
        // (the guard kept open by hand and three times the clock's speed: only to make the test short)
        DsForeverScreen::class.java.getDeclaredField("guardUntil").apply { isAccessible = true }.setLong(screen(), Long.MAX_VALUE)
        var n: Int; var t = 0
        do { n = moves().size; live(3_000, step = 30) } while (moves().size > n && t++ < 8)
        assertTrue("not several times a second for the rest of the game: $n, then ${moves().size}", n in 40..41 && moves().size == n)
        assertTrue("and the memory log keeps its room: ${lines()}", lines().count { it.contains("asked from the watch") } <= 4)
        live(5_500, step = 30)
        assertTrue("still asked now and then: ${moves().size}", moves().size in n + 1..n + 2)
        // the top came back after all: the next loss is a new one
        theTopIsBack(); live(300)
        val back = moves().size
        theTopGoes(); live(1_000)
        assertTrue("${moves().size - back}", moves().size >= back + 3)
    }

    // ---------------------------------------------------------------- never against the player

    @Test fun homeIsNeverTakenBack() {
        asTheThor(); play()
        // Android takes the top first, the pause comes a moment behind it (Recents and another app on the top screen: the same two)
        theTopGoes()
        live(20)
        home()
        live(1_500)
        assertEquals("the player left: nothing moves", emptyList<Any>(), moves())
        assertFalse("and it is no lost top in play: ${lines()}", lines().any { it.startsWith("keep top: the top went at ") })
        // back in the game, the bottom screen still the top one: won back, once the main thread has said so
        c.start().resume(); c.windowFocusChanged(true)
        live(2_500)
        assertTrue("the return: the game gets the top", moves().isNotEmpty())
    }

    @Test fun theLidShutAndOpenedAgain() {
        asTheThor(); play()
        // the lid, the power button, the sleep: the top goes, then the pause - no leave hint this time
        theTopGoes()
        live(20)
        c.pause().stop()
        live(1_500)
        assertEquals("asleep: nothing moves", emptyList<Any>(), moves())
        assertFalse("the four lines of a kill report are not for lids: ${lines()}", lines().any { it.startsWith("keep top: the top went at ") })
        c.start().resume(); theTopIsBack(); c.windowFocusChanged(true)
        live(2_000)
        assertEquals("awake with the game on top: nothing to win back", emptyList<Any>(), moves())
    }

    @Test fun homeRightBehindALossOfTheBottomScreen() {
        asTheThor(); play()
        theTopGoes(); live(400)
        assertTrue("the guard is open", moves().isNotEmpty())
        theTopIsBack(); live(200)
        theTopGoes(); home()
        Thread.sleep(60)                                                 // (a move the watch had begun)
        val n = moves().size
        live(1_500)
        assertEquals("an open guard ends with the launcher", n, moves().size)
    }

    @Test fun nothingWhileSomethingLiesOverTheGame() {
        asTheThor(); play()
        // the shade, a panel, a floating or split app on the top screen: the game's window has lost its own screen's focus
        c.windowFocusChanged(false)
        theTopGoes()
        live(1_500)
        assertEquals(emptyList<Any>(), moves())
        assertTrue("and the log says why: ${lines()}", lines().any { it.contains("no move (") && it.endsWith("focus 0 third 0)") })
        // it closed, but the bottom screen has the top
        c.windowFocusChanged(true)
        live(700)
        assertTrue(moves().isNotEmpty())
    }

    @Test fun nothingWhileThePlayerTypesOrPicksOnTheBottomScreen() {
        asTheThor(); play()
        // the browser sign-in's page (and any text field there) holds the keys on purpose
        screen().browserPage { android.view.View(it) }
        theTopGoes()
        live(1_500)
        assertEquals("typing", emptyList<Any>(), moves())
        screen().browserPage(null)
        live(700)
        assertTrue("typing done: the controller is the game's again", moves().isNotEmpty())
        theTopIsBack(); live(400)
        // our file picker / the microphone question over the bottom screen
        val n = moves().size
        (shown() as HostShell).hostHeld(true, AddonImportActivity::class.java)
        theTopGoes()
        live(1_500)
        assertEquals("a picker", n, moves().size)
        (shown() as HostShell).hostHeld(false, null)
        live(700)
        assertTrue("the picker closed", moves().size > n)
    }

    @Test fun nothingWithATvConnected() {
        asTheThor(); play(tv = true)
        theTopGoes()
        live(1_500)
        assertEquals("an app on the TV may be the player's", emptyList<Any>(), moves())
        assertTrue(lines().any { it.contains("no move (") && it.endsWith("focus 1 third 1)") })
    }

    @Test fun inSingleScreenModeTheWatchStandsBy() {
        asTheThor(); play()
        SingleScreen.request?.invoke(true, "the test")
        live(1_500)
        assertTrue("one screen", SingleScreen.inUse)
        val said = lines().size
        theTopGoes()
        live(1_500)
        assertEquals("the bottom screen is Android's then: that mode's own rule alone (keysTop)", said, lines().size)
    }

    @Test fun withSwapScreensTheWatchStandsBy() {
        asTheThor(); play()
        ScreenSwap.take(true)                                            // (a start takes the setting; here in the game, for the watch alone)
        live(1_500)
        val said = lines().size
        theTopGoes()
        live(1_500)
        assertEquals("that mode brings the game's task forward by its own rule (gameToFront)", said, lines().size)
        assertEquals(emptyList<Any>(), moves())
    }

    @Test fun theGamesEndEndsIt() {
        asTheThor(); play()
        screen().detachGame()
        theTopGoes()
        live(1_000)
        assertEquals("exited or crashed", emptyList<Any>(), moves())
        assertFalse("no watch thread left", Thread.getAllStackTraces().keys.any { it.name == "DSF-keeptop" && it.isAlive })
    }

    // ---------------------------------------------------------------- the main thread stalled: Android's own word

    private fun androidShowsTheGame(yes: Boolean) {
        val info = ActivityManager.RecentTaskInfo()
        info.taskId = c.get().taskId
        android.app.TaskInfo::class.java.getDeclaredField("isVisible").apply { isAccessible = true }.setBoolean(info, yes)
        val task = ShadowAppTask.newInstance()
        org.robolectric.shadow.api.Shadow.extract<ShadowAppTask>(task).setTaskInfo(info)
        shadowOf(app.getSystemService(ActivityManager::class.java)).setAppTasks(listOf(task))
    }

    @Test fun aStalledMainThreadIsNoReasonToGiveUpTheTop() {
        asTheThor(); play()
        androidShowsTheGame(true)
        theTopGoes()
        live(900, main = false)
        assertEquals("a Home press would not be known yet", emptyList<Any>(), moves())
        live(900, main = false)
        assertTrue("the game still on its screen: asked to the front", moves().isNotEmpty())
        assertTrue("${lines()}", lines().any { it.contains("the main thread silent") })
    }

    @Test fun aStalledMainThreadWithTheGameHiddenIsAHomePress() {
        asTheThor(); play()
        androidShowsTheGame(false)
        theTopGoes()
        live(2_000, main = false)
        assertEquals(emptyList<Any>(), moves())
    }

    @Test fun aFrozenGameCanBeLeft() {
        asTheThor(); play()
        androidShowsTheGame(true)
        // the bottom screen's home app takes the top while the main thread hangs: won back by Android's word, and it hangs on
        theTopGoes()
        live(1_400, main = false)
        assertTrue(moves().isNotEmpty())
        rank = 0
        live(6_000, main = false, step = 30)
        val n = moves().size
        // now the player presses Home. Android shows the game until the home app has drawn: too early to ask, a move would undo the press
        rank = 50
        live(800, main = false)
        androidShowsTheGame(false)
        live(1_500, main = false)
        assertEquals("the Home press stands", n, moves().size)
    }

    // ---------------------------------------------------------------- the switch by hand, and every other device

    @Test fun offByHandForOneGame() {
        asTheThor()
        ShadowLog.setLoggable("WCTOPOFF", android.util.Log.DEBUG)
        play()
        theTopGoes()
        live(1_000)
        assertEquals(emptyList<Any>(), moves())
        assertEquals("the log says which game was played without it", listOf("keep top: off by hand for this game (log.tag.WCTOPOFF)"), lines())
        // the property put back: the next game has it again
        theTopIsBack()
        ShadowLog.setLoggable("WCTOPOFF", android.util.Log.INFO)
        screen().detachGame(); screen().attachGame(sink)
        live(600); theTopGoes(); live(500)
        assertTrue(moves().isNotEmpty())
    }

    @Test fun otherTwoScreenDevicesMoveAtOnceAsBefore() {
        play()
        c.windowFocusChanged(false)                                      // no focus of its own on each screen there: it goes with the top
        theTopGoes()
        live(400, main = false)
        assertTrue("without the main thread's word", moves().isNotEmpty())
        // won back: the open guard's moves go on there as before; they change nothing, so they are not in the log (they took all four of
        // the lines a kill report has room for)
        theTopIsBack(); live(300)
        val n = moves().size; val said = lines().size
        live(1_500)
        assertTrue("${moves().size - n}", moves().size >= n + 2)
        assertEquals(said, lines().size)
    }
}
