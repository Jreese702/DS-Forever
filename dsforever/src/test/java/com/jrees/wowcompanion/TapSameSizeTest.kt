package com.jrees.wowcompanion

import android.view.Display
import com.jrees.wowcompanion.stream.MoonInput
import com.jrees.wowcompanion.stream.StreamKeys
import org.json.JSONArray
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
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowLog
import java.io.File
import kotlin.math.abs
import kotlin.math.floor

/**
 * ISSUE 740 (2026-12-21; a Retroid Pocket 6 with the Dual Screen Add-on, both screens 1920x1080) and the tap half of issue 723 (a
 * handheld whose screen is 1200x720, the game 1280x800): every tap DS Forever sent was refused there. The REAL TapBridge on
 * Robolectric's displays: a pad cell's aim becomes the shell line it is sent as, InputSink.play turns that into the fraction the sink
 * gets, and the pixel the game sees has to be the cell's own.
 *  - local play: aimed by the game's own X screen wherever display 0's size or shape does not settle it;
 *  - streaming by touch (the real StreamKeys): two screens of one size taken, everything else as before;
 *  - the wrong read the guard was made for (2026-09-28, a Thor's display 0 answering with its bottom screen's 1240x1080) never misaims one;
 *  - the Thor's and the Duo's working taps: the very same display pixels as before, the new route not even asked;
 *  - (review) whatever size InputSink took at the launcher's start: a wide Fold opened or shut since then has another one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)                    // the JVM's own TLS stays (NvHttpTest)
class TapSameSizeTest {
    private val app get() = RuntimeEnvironment.getApplication()

    /** a device: display 0's panel, the other screens', the game's X screen there (PanelFit), and with Swap screens (null = no such);
     *  [was] = display 0's size before the Fold was opened or shut (null = it never changes) */
    private class Dev(val name: String, val d0: Pair<Int, Int>, val others: List<Pair<Int, Int>>, val game: Pair<Int, Int>, val swapped: Pair<Int, Int>?,
                      val was: Pair<Int, Int>? = null)
    private val thor = Dev("the Thor", 1920 to 1080, listOf(1240 to 1080), 1280 to 720, 1280 to 720)
    private val duo = Dev("the Duo", 1920 to 1080, listOf(1280 to 960), 1280 to 720, 1280 to 960)
    private val nova = Dev("a Nova + the add-on", 1280 to 960, listOf(1920 to 1080), 1280 to 960, 1280 to 720)
    private val rp6 = Dev("an RP6 + the add-on", 1920 to 1080, listOf(1920 to 1080), 1280 to 720, 1280 to 720)
    private val i723 = Dev("issue 723's handheld", 1200 to 720, listOf(960 to 720), 1280 to 800, 1280 to 960)
    private val fold = Dev("a Fold, open", 2160 to 1856, emptyList(), 1280 to 720, null, 2376 to 968)
    private val shut = Dev("a Fold, shut", 2376 to 968, emptyList(), 1280 to 720, null, 2160 to 1856)
    /** a wide Fold: its cover's shape is the 16:10 game's, its inner screen's the 4:3 game's, and neither is near-square */
    private val opened = Dev("a wide Fold, opened in the game", 2448 to 1848, emptyList(), 1280 to 800, null, 1972 to 1248)
    private val closed = Dev("a wide Fold, shut in the game", 1972 to 1248, emptyList(), 1280 to 960, null, 2448 to 1848)
    private val phone = Dev("a wide phone", 2400 to 1080, emptyList(), 1280 to 720, null)

    private val added = ArrayList<Int>()

    @Before fun fresh() { clean() }
    @After fun clean() {
        for (id in added) ShadowDisplayManager.removeDisplay(id)
        added.clear(); got.clear(); asked = 0
        InputSink.sink = null; InputSink.displayW = 0; InputSink.displayH = 0
        TapBridge.companionDisplayId = Display.INVALID_DISPLAY; TapBridge.forgetPanel()
        ScreenSwap.reset(); TapShape.reset(); DeskClicks.reset(); TapCal.reset()
        GameInput.gate.restart()
    }

    // ---------------------------------------------------------------- the device

    /** display 0 answers [d] from now on (its physical mode; portrait, as the Thor's own is) */
    private fun answers(d: Pair<Int, Int>) =
        ShadowDisplayManager.changeDisplay(Display.DEFAULT_DISPLAY, "w${minOf(d.first, d.second)}dp-h${maxOf(d.first, d.second)}dp-mdpi")
    private fun display0(d: Pair<Int, Int>) { answers(d); TapBridge.forgetPanel() }

    private fun screen(d: Pair<Int, Int>): Int = ShadowDisplayManager.addDisplay("w${d.first}dp-h${d.second}dp-mdpi").also { added += it }

    /**
     * [v] with its screens, as DsForeverScreen leaves TapBridge and ScreenSwap: [up] = DS Forever's window is there (Swap screens: its
     * activity on display 0, so no companion panel to compare with), else not yet. Display 0 answers [read], InputSink took [own] at the
     * launcher's start (both display 0's real size unless said)
     */
    private fun device(v: Dev, swap: Boolean = false, up: Boolean = true, read: Pair<Int, Int> = v.d0, own: Pair<Int, Int> = v.d0) {
        for (id in added) ShadowDisplayManager.removeDisplay(id)
        added.clear()
        val ids = v.others.map { screen(it) }
        display0(read)
        InputSink.displayW = own.first; InputSink.displayH = own.second
        ScreenSwap.gameDisplay = if (swap) ids.first() else ScreenSwap.MAIN
        TapBridge.companionDisplayId = if (!up || ids.isEmpty()) Display.INVALID_DISPLAY else if (swap) Display.DEFAULT_DISPLAY else ids.first()
    }

    // ---------------------------------------------------------------- the game

    /** the fractions the game got, (0..1 each way) */
    private val got = ArrayList<Pair<Double, Double>>()
    /** how often the game's X screen was asked for (the new route) */
    private var asked = 0

    /** the game here, in a [x] X screen: XServerScreen's sink behind ContainerKeys */
    private fun local(x: Pair<Int, Int>?) {
        TapSinks.wire(PlayMode.LOCAL, object : InputSink.Sink {
            override fun key(xKeycode: Int, down: Boolean) {}
            override fun tap(fx: Float, fy: Float) { got += fx.toDouble() to fy.toDouble() }
            override fun screen(): Pair<Int, Int>? { asked++; return x }
        }, null)
    }

    /** the game on the PC, streamed at 1080p, tapped by touch over the video */
    private fun stream() {
        TapSinks.wire(PlayMode.STREAM, null, StreamKeys(object : MoonInput {
            override fun key(vk: Int, down: Boolean, mods: Int) {}
            override fun mousePosition(x: Int, y: Int, refW: Int, refH: Int) { got += x / refW.toDouble() to y / refH.toDouble() }
            override fun mouseMove(dx: Int, dy: Int) {}
            override fun mouseButton(down: Boolean, button: Int) {}
        }, 1920, 1080, sleep = {}))
        assertTrue(PlayGate.streamingNow())
        assertEquals("no Desktop clicks: the touch path", DeskClicks.Route.STREAM_TOUCH, DeskClicks.route())
    }

    /** the add-on's pad for a [s] game screen: its own layout rule (40 columns of 6 x 2 px, y 12) */
    private fun pad(s: Pair<Int, Int>) = JSONObject().put("pw", s.first).put("ph", s.second).put("cw", 6).put("ch", 2).put("cols", 40)
        .put("x", floor((s.first - 240) / 2.0).toInt()).put("y", 12).put("rows", JSONObject().apply { for (r in 0 until 56) put("r$r", r) })

    private fun gx(p: JSONObject, col: Int) = p.getDouble("x") + (col + 0.5) * 6 + 0.5
    private fun gy(row: Int) = TapCal.cellY(12.0 + row * 2, 2.0, null)

    /** does fraction [f] of the game's picture hit cell [row], [col] of [p]: its own pixels, the row's own one ([TapRenderSizeTest]) */
    private fun hits(p: JSONObject, row: Int, col: Int, f: Pair<Double, Double>): Boolean {
        val x = floor(f.first * p.getInt("pw")).toInt(); val y = floor(f.second * p.getInt("ph")).toInt()
        val x0 = p.getInt("x") + col * 6
        return x in x0 until x0 + 6 && y == 12 + row * 2 + 1
    }

    private val CELLS = listOf(0 to 0, 0 to 39, 27 to 20, 55 to 1, 55 to 39)

    /** every cell of [p] tried goes all the way (TapBridge's aim, the tap line, InputSink.play, the sink) and lands on itself */
    private fun lands(what: String, p: JSONObject) {
        for ((row, col) in CELLS) {
            val at = TapBridge.cellCentre(app, p, "r$row", col)
            assertNotNull("$what: r$row:$col is sent", at)
            got.clear()
            assertEquals(0, InputSink.play(TapShape.tapLine(at!!.x, at.y)).exit)
            assertTrue("$what: r$row:$col lands on itself (${got.single()})", hits(p, row, col, got.single()))
        }
    }

    private fun refused(what: String, p: JSONObject) {
        for ((row, col) in CELLS) assertNull("$what: r$row:$col is refused", TapBridge.cellCentre(app, p, "r$row", col))
    }

    // ---------------------------------------------------------------- what the players hit

    /** Swap screens Off, On, and DS Forever's window not up yet; every render size */
    @Test fun twoScreensOfOneSizeTakeEveryTap() {
        for (swap in listOf(false, true)) for (up in listOf(true, false)) {
            device(rp6, swap, up)
            for (g in listOf(1280 to 720, 1600 to 900, 1920 to 1080)) {
                local(g)
                lands("an RP6 + the add-on, swap $swap, window up $up, the game $g", pad(g))
            }
        }
    }

    @Test fun aScreenThatIsNotTheGamesShapeTakesEveryTap() {
        // issue 723: the 16:10 game on a 1200x720 (1.67) screen
        device(i723); local(1280 to 800)
        lands(i723.name, pad(1280 to 800))
        // single screen mode, one screen: a wide phone, a Fold open and shut (near-square: since 1.0.62), the wide Fold's 4:3 game
        for (v in listOf(phone, fold, shut, Dev("a wide Fold, open", 2448 to 1848, emptyList(), 1280 to 960, null))) {
            device(v); local(v.game)
            lands(v.name, pad(v.game))
        }
    }

    /** a Thor in single screen mode (no window of ours on the bottom screen) or with Swap screens, and a TV of its top screen's own size */
    @Test fun aTvOfTheSameSizeTakesNothingAway() {
        val tv = Dev("the Thor + a 1080p TV", 1920 to 1080, listOf(1240 to 1080, 1920 to 1080), 1280 to 720, 1280 to 720)
        for (swap in listOf(false, true)) {
            device(tv, swap, up = swap); local(tv.game)
            lands("${tv.name}, swap $swap", pad(tv.game))
            stream()
            lands("${tv.name}, streaming, swap $swap", pad(1920 to 1080))
        }
    }

    @Test fun streamingByTouchOnTwoScreensOfOneSize() {
        for (swap in listOf(false, true)) for (up in listOf(true, false)) {
            device(rp6, swap, up); stream()
            for (pc in listOf(1920 to 1080, 2560 to 1440)) lands("an RP6 streaming a $pc PC, swap $swap, window up $up", pad(pc))
            // a PC game the 16:9 picture does not fill: as on every other device
            for (pc in listOf(2560 to 1600, 3440 to 1440)) refused("an RP6 streaming a $pc PC, swap $swap", pad(pc))
        }
        // the same pair in 4:3 (two 1280x960 screens): never by the wrong shape
        device(Dev("two 4:3 screens", 1280 to 960, listOf(1280 to 960), 1280 to 960, 1280 to 960)); stream()
        refused("two 4:3 screens streaming a 16:9 PC", pad(1920 to 1080))
    }

    // ---------------------------------------------------------------- what may never happen

    /** 2026-09-28: a Thor's display 0 answers with its bottom screen's 1240x1080 */
    @Test fun aWrongReadNeverMisaimsATap() {
        val bottom = 1240 to 1080
        for (swap in listOf(false, true)) for (up in listOf(true, false)) {
            // here the size is not needed: the tap lands where it should
            device(thor, swap, up, read = bottom); local(thor.game)
            lands("a wrong read, swap $swap, window up $up", pad(thor.game))
            device(thor, swap, up, read = bottom, own = bottom); local(thor.game)
            lands("InputSink read it wrong too, swap $swap, window up $up", pad(thor.game))
            // streaming there is nothing else to go by: refused, as before
            device(thor, swap, up, read = bottom); stream()
            refused("streaming, a wrong read, swap $swap, window up $up", pad(1920 to 1080))
            device(thor, swap, up, read = bottom, own = bottom); stream()
            refused("streaming, InputSink read it wrong too, swap $swap, window up $up", pad(1920 to 1080))
            // and the next right read is taken again
            device(thor, swap, up); stream()
            lands("streaming, read right again, swap $swap, window up $up", pad(1920 to 1080))
        }
    }

    /** the pad has to be the X screen's shape still (GitHub's issue 305: a 1542x1080 game window in a 1920x1080 screen), and known */
    @Test fun aGameThatDoesNotFillItsScreenIsStillRefused() {
        for (v in listOf(thor, duo, nova, rp6, i723, fold, shut, phone)) {
            for (x in listOf(1920 to 1080, v.game)) { device(v); local(x); refused("${v.name}: 1542x1080 in $x", pad(1542 to 1080)) }
            if (v !== thor && v !== duo && v !== nova) { device(v); local(null); refused("${v.name}: no X screen known", pad(v.game)) }
        }
    }

    /**
     * every device x Swap screens x our window up or not x display 0 read right, as another of its screens or as it was before a Fold
     * was opened or shut x InputSink's own size any of those too x here or streaming: whatever is sent lands on its own cell
     */
    @Test fun whateverIsSentIsAimedByTheRightSize() {
        var sent = 0; var no = 0
        for (v in listOf(thor, duo, nova, rp6, i723, fold, shut, opened, closed, phone))
            for (swap in if (v.swapped == null) listOf(false) else listOf(false, true)) for (up in listOf(true, false))
            for (read in sizes(v)) for (own in sizes(v)) {
                val what = "${v.name}, swap $swap, window up $up, display 0 read as $read, InputSink's $own"
                device(v, swap, up, read, own)
                fun each(how: String, p: JSONObject): Int {
                    var n = 0
                    for ((row, col) in CELLS) {
                        val at = TapBridge.cellCentre(app, p, "r$row", col) ?: continue
                        // InputSink.play's own arithmetic (its 20 ms rest a tap would make this minutes)
                        val line = TapShape.tapLine(at.x, at.y).split(" ")
                        val f = line[4].toDouble() / InputSink.displayW to line[5].toDouble() / InputSink.displayH
                        assertTrue("$what, $how: the pad's own fraction, x", abs(f.first - gx(p, col) / p.getInt("pw")) < 1e-5)
                        assertTrue("$what, $how: the pad's own fraction, y", abs(f.second - gy(row) / p.getInt("ph")) < 1e-5)
                        assertTrue("$what, $how: r$row:$col on itself", hits(p, row, col, f))
                        n++
                    }
                    assertTrue("$what, $how: all of the pad or none", n == 0 || n == CELLS.size)
                    if (n > 0) sent++ else no++
                    return n
                }
                val x = if (swap) v.swapped!! else v.game
                local(x)
                assertTrue("$what: a game here is always reached", each("here", pad(x)) > 0)
                stream()
                for (pc in listOf(1920 to 1080, 2560 to 1440, 1280 to 960, 2560 to 1600)) {
                    val n = each("streaming a $pc PC", pad(pc))
                    if (read != v.d0 && read in v.others && own == v.d0) assertEquals("$what: streaming, a wrong read is never used", 0, n)
                    if (v.d0 == 1920 to 1080 && read == v.d0 && pc.first * 9 == pc.second * 16) assertTrue("$what: streaming, a right one is", n > 0)
                }
            }
        assertTrue("both were met ($sent sent, $no refused)", sent > 100 && no > 100)
    }

    /** every size a read of [v]'s display 0 can have: its own, another screen's, its own before the Fold turned */
    private fun sizes(v: Dev): List<Pair<Int, Int>> = (listOf(v.d0) + v.others + listOfNotNull(v.was)).distinct()

    /**
     * a wide Fold opened or shut while the game runs: no display comes or goes and neither size is near-square, so TapBridge keeps the
     * one it read first; the launcher's activity is made again, or not, and InputSink takes the new size, or not. By TapBridge's own
     * the taps landed beside their cells (the diagnosis of 2026-12-21; nobody reported it)
     */
    @Test fun aWideFoldOpenedOrShutInTheGameKeepsItsTaps() {
        for (v in listOf(opened, closed)) for (remade in listOf(true, false)) {
            val was = v.was!!
            device(Dev("${v.name}, before", was, emptyList(), v.game, null)); local(v.game)
            lands("${v.name}, before", pad(v.game))
            answers(v.d0)
            TapBridge.displayChanged(app, Display.DEFAULT_DISPLAY)                              // DsForeverScreen's listener
            if (remade) { InputSink.displayW = v.d0.first; InputSink.displayH = v.d0.second }   // DsForeverScreen.start
            lands("${v.name}, the activity made again: $remade", pad(v.game))
        }
    }

    // ---------------------------------------------------------------- what stays as it was

    /** the taps that went before: the same display pixels to the bit, and the new route not asked for anything */
    @Test fun theThorTheDuoAndTheNovaAreAimedExactlyAsBefore() {
        for (v in listOf(thor, duo, nova)) for (swap in listOf(false, true)) for (up in listOf(true, false)) for (here in listOf(true, false)) {
            device(v, swap, up)
            val s = if (swap) v.swapped!! else v.game
            // the Duo swapped: the game on its 1280x960 screen, 4:3, over a 16:9 display 0; streaming, the PC's is 16:9
            val g = if (here) s else 1920 to 1080
            if (!here && v === nova && !swap) continue                      // a 4:3 screen streaming a 16:9 game: refused before and now
            if (here) local(s) else stream()
            val p = pad(g)
            for ((row, col) in CELLS) {
                val at = TapBridge.cellCentre(app, p, "r$row", col)
                val what = "${v.name}, swap $swap, window up $up, here $here, r$row:$col"
                assertNotNull(what, at)
                assertEquals(what, (gx(p, col) * v.d0.first / g.first).toFloat(), at!!.x, 0f)
                assertEquals(what, (gy(row) * v.d0.second / g.second).toFloat(), at.y, 0f)
            }
        }
        assertEquals("the game's X screen was never asked for", 0, asked)
    }

    /** no launcher around the app (a root shell's `input -d 0 tap`): display 0's own pixels or nothing, whatever InputSink was told */
    @Test fun withoutTheLauncherOnlyDisplay0sOwnSizeCounts() {
        device(thor, own = 1240 to 1080)
        val p = pad(thor.game)
        val at = TapBridge.cellCentre(app, p, "r0", 0)!!
        assertEquals((gx(p, 0) * 1920 / 1280).toFloat(), at.x, 0f)
        assertEquals((gy(0) * 1080 / 720).toFloat(), at.y, 0f)
        device(rp6); refused("two screens of one size, no launcher", pad(rp6.game))
    }

    /** the log had a line a tap ("refused: ...", 49 in 1.5 s in issue 723); taps that go now say it once */
    @Test fun aTapThatGoesIsNotLoggedAsRefused() {
        device(rp6); local(rp6.game)
        ShadowLog.clear()
        repeat(20) { for ((row, col) in CELLS) TapBridge.cellCentre(app, pad(rp6.game), "r$row", col) }
        val lines = ShadowLog.getLogsForTag("TapBridge").orEmpty().map { it.msg }
        assertTrue("no refusal logged for a tap that goes: $lines", lines.none { it.startsWith("refused") })
        assertTrue("display 0 not trusted is said once: $lines", lines.count { it.contains("1920x1080") } <= 1)
        // the report keeps WCLOG: one line says which way the taps go
        assertEquals(listOf("taps: aimed by the game's own screen, 1280x720 (display 0 read back the companion screen's 1920x1080)"),
            ShadowLog.getLogsForTag("WCLOG").orEmpty().map { it.msg }.filter { it.startsWith("taps:") })
    }

    // ---------------------------------------------------------------- the words

    /** Settings > Top screen's rows after a tap the screens refused: never "The game has not published its tap pad" (it had) */
    @Test fun theTopScreensRowsSayWhatIsTrue() {
        device(rp6); local(1920 to 1080)
        GameUi.init(app)
        fun hub(p: JSONObject?) = JSONObject().put("hub", JSONObject().put("boot", 740).put("n", 1).put("row", "ui")
            .put("els", JSONArray().put(JSONObject().put("id", "minimap").put("bit", 0).put("hidden", false)))
            .apply { if (p != null) put("pad", p.put("rows", JSONObject().put("ui", 1))) })
        try {
            assertTrue("the game is live", GameInput.note(JSONObject().put("_gt", GameInput.wallYearMs())))
            // issue 305's game window: 1542x1080 in the 1920x1080 X screen
            GameUi.onHub(hub(pad(1542 to 1080)), true)
            GameUi.onVisible(true)
            for (t in 0..2) {
                assertEquals("tick $t", "Can't tap the game: its picture doesn't fill the screen", GameUi.elementRow("minimap")!!.note)
                assertEquals("the !, never the hourglass", GameUiTiles.Badge.REFUSED, GameUiTiles.badge(GameUi.elementRow("minimap")))
                GameUi.tick()                                   // a second later: never "Sent", nothing was
            }
            // no pad at all: the old words are the true ones
            GameUi.onHub(hub(null), true)
            assertEquals("The game has not published its tap pad", GameUi.elementRow("minimap")!!.note)
            // streaming, display 0 read as another screen: the size is what is not known
            device(thor, read = 1240 to 1080); stream()
            GameUi.onHub(hub(pad(1920 to 1080)).apply { getJSONObject("hub").put("boot", 741) }, true)
            assertEquals("Can't tap the game: the screen size isn't known", GameUi.elementRow("minimap")!!.note)
        } finally {
            GameUi.onVisible(false)
            for (f in listOf("state", "pad", "sw", "castBarHidden", "prefs", "refusedWhy"))
                runCatching { GameUi::class.java.getDeclaredField(f).apply { isAccessible = true }.set(GameUi, null) }
        }
        // and the player's own language has them
        for (l in listOf("es", "fr")) {
            val plain = JSONObject(listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
                .first { it.canRead() }.readText()).getJSONObject("plain")
            for (w in listOf("Can't tap the game: its picture doesn't fill the screen", "Can't tap the game: the screen size isn't known"))
                assertTrue("$l: $w", plain.optString(w).isNotEmpty())
        }
    }

    /** every other room notes what a refused batch says: the screens' refusal too, not only "The game has not published its tap pad" */
    @Test fun aRefusedBatchTellsTheRoomWhy() {
        assertTrue("the game is live", GameInput.note(JSONObject().put("_gt", GameInput.wallYearMs())))
        val said = ArrayList<String>()
        device(rp6); local(1920 to 1080)
        assertFalse(TapBridge.taps(app, pad(1542 to 1080), listOf("r0" to 0, "r1" to 0)) { said += it })
        assertEquals("once a batch", listOf("Can't tap the game: its picture doesn't fill the screen"), said)
        // a row the pad does not have is not the screens' doing: the room's own words stay
        said.clear()
        assertFalse(TapBridge.tap(app, pad(1920 to 1080), "none", 0) { said += it })
        assertEquals(emptyList<String>(), said)
        // Home's buffs tap through GameInput, which takes no onFail: they read the reason themselves
        val home = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion/HomeView.kt"), File("companion/app/src/main/java/com/jrees/wowcompanion/HomeView.kt"))
            .first { it.canRead() }.readText()
        for (row in listOf("auracancel", "aurapick")) assertTrue(row, home.substringAfter("GameInput.tap(context, auras.pad, \"$row\"").lineSequence()
            .take(2).any { it.contains("ote(TapShape.note ?: \"The game has not published its tap pad\")") })
    }

    /** the problem report's own facts: both screens' sizes and the refusals by reason, and nothing but sizes and counts */
    @Test fun theReportHasTheSizesAndTheCounts() {
        device(rp6); local(rp6.game)
        for ((row, col) in CELLS) TapBridge.cellCentre(app, pad(rp6.game), "r$row", col)
        TapBridge.cellCentre(app, pad(1542 to 1080), "r0", 0)
        device(thor, read = 1240 to 1080); stream()
        repeat(2) { TapBridge.cellCentre(app, pad(1920 to 1080), "r0", 0) }
        device(rp6)
        val lines = ProblemReport.facts(app).settings
        assertEquals("Screen sizes: 1920x1080 (display 0), 1920x1080; taps refused: same size 2, shape 1, no size 0; " +
            "aimed by the game's own screen: 5", lines.singleOrNull { it.startsWith("Screen sizes") })
        // the line of before stays beside it
        assertTrue(lines.contains("Taps into the game refused for the screen's shape: 1 (the game's screen 1542x1080, the top screen 1920x1080)"))
    }
}
