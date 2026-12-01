package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE GENERIC ADRENO 7XX PROFILE'S PERFORMANCE DEFAULTS AND LINES (the owner, 2026-12-01, on the Retroid Pocket Duo's Adreno 722: "its
 * running on the retroid pocket duo technically but its not great. anything we can do to help performance?"), off-device: the Thor's
 * values are exactly as before (every flag false), the generic profile gets the 540p step, the one-time 30 fps, the test driver row
 * with its warning, and the perf lines (one per choice at a start, one per 30 s of frames).
 */
class GenericAdreno7xxPerfTest {
    private val root = listOf(File(".."), File(".")).first { File(it, "tools/build_release.py").isFile }
    private val ASSETS = setOf("turnip-wow-scheduler-test.zip", "turnip-test-mesa-26.3.1.zip")

    @After fun reset() {
        RenderSize.lowStep = false; FrameGen.genericProfile = false; GraphicsDriver.profileGeneric = false
        PerfDiag.enabled = false; PerfDiag.resetFrames(); PerfDiag.note = { MemWatch.note(it) }
    }

    // ---- the Thor: every new flag false = every value as before

    @Test fun theThorKeepsItsRenderSizesFrameLimitAndDriverRow() {
        RenderSize.lowStep = false
        assertEquals(listOf(1080, 900, 720), RenderSize.CHOICES)
        assertEquals(RenderSize.CHOICES, RenderSize.choices())
        assertEquals(720, RenderSize.DEFAULT)
        assertEquals("a stored 540 is not a Thor choice: the default", 720, RenderSize.chosen(540))
        for (l in RenderSize.CHOICES) assertEquals(l, RenderSize.chosen(l))
        assertEquals(720, RenderSize.chosen(null))
        assertEquals(listOf("1920x1080", "1600x900", "1280x720"), RenderSize.CHOICES.map { RenderSize.size(it) })
        // the frame limit: the Thor never runs the generic default (the launcher's call is behind genericProfile)
        assertFalse(FrameGen.genericProfile)
        assertEquals(60, FrameGen.LIMIT_DEFAULT)
        // the driver row: no warning, shown only where it was
        assertNull(GraphicsDriver.warning())
        assertTrue(GraphicsDriver.rowShown(true, ASSETS))
        // the perf lines: nothing at all
        var noted = 0
        PerfDiag.note = { noted++ }
        PerfDiag.start(listOf("x"))
        PerfDiag.frames(IntArray(201), IntArray(201).also { it[16] = 100 }, 30_000L)
        assertEquals(0, noted)
        assertTrue(PerfDiag.reportLines().isEmpty())
    }

    // ---- the generic Adreno 7xx profile

    @Test fun theGenericProfileOffersA540pStep() {
        RenderSize.lowStep = true
        assertEquals(listOf(1080, 900, 720, 540), RenderSize.choices())
        assertEquals(540, RenderSize.chosen(540))
        assertEquals("the default stays 720p", 720, RenderSize.chosen(null))
        assertEquals("960x540", RenderSize.size(540))
        assertEquals("540p", RenderSize.label(540))
        assertEquals(720, RenderSize.chosen(480))
        // Settings and the Performance band take the offered choices (540 only where offered)
        val st = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/Settings.kt").readText()
        assertTrue("if (v in RenderSize.choices() &&" in st)
        val pt = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/PerformanceTiles.kt").readText()
        assertTrue("RenderSize.choices().map { RenderSize.label(it) }, RenderSize.choices().indexOf(s.renderSize)" in pt)
        assertTrue("Settings.renderSize = RenderSize.choices()[k]" in pt)
        assertFalse(Regex("""RenderSize\.CHOICES""").containsMatchIn(pt))
    }

    @Test fun theGenericProfileDefaultsToThirtyOnceForAContainerStillAtTheDefault() {
        assertEquals(30, FrameGen.GENERIC_DEFAULT)
        assertTrue(FrameGen.GENERIC_DEFAULT in FrameGen.LIMITS)
        assertEquals(30, FrameGen.generic30(done = false, containerLimit = 60))
        assertNull("only once", FrameGen.generic30(done = true, containerLimit = 60))
        for (own in listOf(30, 40, 45, 0)) assertNull("a limit set before is kept: $own", FrameGen.generic30(false, own))
        // the launcher applies it only on the generic profile, after the 1529 move and before a pending Settings pick
        val lm = File(root, "app/src/main/java/app/gamenative/utils/LsfgVkManager.kt").readText().replace("\r\n", "\n")
        val apply = lm.substringAfter("fun applyDsForever(container: Container) {").substringBefore("\n    }\n")
        assertTrue("if (fg.genericProfile) {" in apply)
        assertTrue(apply.indexOf("fg.migrateLimit(before)") < apply.indexOf("fg.migrateGeneric(now)"))
        assertTrue(apply.indexOf("fg.migrateGeneric(now)") < apply.indexOf("fg.takeAsk()"))
        // Settings' value before that start says 30 on the generic profile only
        val fg = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/FrameGen.kt").readText()
        assertTrue("return if (genericProfile) generic30(p.getBoolean(KEY_GENERIC, false), base) ?: base else base" in fg)
    }

    @Test fun theGenericProfileOffersTheTestDriverWithAPlainWarning() {
        GraphicsDriver.profileGeneric = true
        assertEquals("Test may not start", GraphicsDriver.warning())
        assertEquals(GraphicsDriver.GENERIC_WARNING, GraphicsDriver.warning(true))
        assertNull(GraphicsDriver.warning(false))
        // the row: the launcher says the profile takes tests (GpuProfilePickTest pins that line), the APK carries the Mesa zip
        assertTrue(GraphicsDriver.rowShown(true, ASSETS))
        // drawn beside the row, translated
        val gt = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/GeneralTiles.kt").readText()
        assertTrue("GraphicsDriver.warning()?.let { valueWord(c, it, cs[0].left - 20f, box.cy) }" in gt)
        val dir = File(root, "companion/app/src/main/assets/companion/i18n")
        for (l in listOf("es", "fr")) {
            Tr.load(l, File(dir, "$l.json").readText(Charsets.UTF_8))
            assertTrue(l, Tr.t(GraphicsDriver.GENERIC_WARNING, l) != GraphicsDriver.GENERIC_WARNING)
        }
    }

    // ---- the perf lines

    @Test fun theStartLinesAreOnePerChoiceAndNotedOnce() {
        val lines = PerfDiag.startLines(profile = "Generic Adreno 7xx (Adreno 722)", driver = "System", bcHint = null, bcn = "auto",
            renderLines = 720, renderPicked = false, screen = "1280x720", fpsLimit = 30, light8 = true, lowMemGraphics = true,
            lighterSetting = false, pageOut = true, totalMb = 7398)
        assertEquals(6, lines.size)
        assertEquals("perf start: profile Generic Adreno 7xx (Adreno 722); driver System", lines[0])
        assertTrue(lines[1].startsWith("perf start: textureCompressionBC not readable by the launcher"))
        assertTrue(lines[2].startsWith("perf start: BCn emulation auto (WRAPPER_EMULATE_BCN 3"))
        assertEquals("perf start: render size 720p (the default), container screen 1280x720", lines[3])
        assertEquals("perf start: frame limit 30 fps", lines[4])
        assertEquals("perf start: light8 on (RAM 7398 MB), low-memory graphics on, lighter mode setting off, compress idle memory on", lines[5])
        assertEquals("perf start: frame limit Off", PerfDiag.startLines("p", "d", "x", "none", 540, true, "960x540", 0, false, false, false,
            false, 1)[4])
        assertTrue(PerfDiag.bcnWords("none").startsWith("native"))
        val noted = ArrayList<String>()
        PerfDiag.note = { noted += it }
        PerfDiag.enabled = true
        PerfDiag.start(lines)
        assertEquals(lines, noted)
        assertEquals(lines, PerfDiag.reportLines())
    }

    @Test fun theFrameLineSaysAverageOnePercentLowWorstAndHitches() {
        val prev = IntArray(201)
        val cur = IntArray(201)
        cur[33] = 880; cur[50] = 10; cur[120] = 3; cur[200] = 1                 // 894 frames in 30 s
        val l = PerfDiag.summary(prev, cur, 30_000L)!!
        assertEquals("perf frames 30 s: avg 29.8 fps, 1% low 20 fps (50 ms), worst 200+ ms, 14 hitches over 50 ms (894 frames)", l)
        assertEquals(29.8, PerfDiag.avgOf(l)!!, 0.001)
        // the window's own frames only (the histogram is the session's, cumulative)
        val later = cur.copyOf().also { it[16] += 1800 }
        assertEquals("perf frames 30 s: avg 60.0 fps, 1% low 62 fps (16 ms), worst 16 ms, 0 hitches over 50 ms (1800 frames)",
            PerfDiag.summary(cur, later, 30_000L))
        assertNull("no frames: no line", PerfDiag.summary(cur, cur, 30_000L))
    }

    @Test fun framesAreNotedKeptAndAStaleWindowIsDropped() {
        val noted = ArrayList<String>()
        PerfDiag.note = { noted += it }
        PerfDiag.enabled = true
        val a = IntArray(201)
        val fast = IntArray(201).also { it[16] = 1800 }
        val slow = fast.copyOf().also { it[40] += 750 }
        PerfDiag.frames(a, fast, 30_000L)
        PerfDiag.frames(fast, slow, 30_000L)
        assertEquals(2, noted.size)
        assertTrue(PerfDiag.lastFrames.contains("avg 25.0 fps"))
        assertTrue(PerfDiag.lowestFrames.contains("avg 25.0 fps"))
        PerfDiag.frames(slow, slow.copyOf().also { it[16] += 10 }, PerfDiag.STALE_MS + 1)
        assertEquals("a paused game's long window says nothing", 2, noted.size)
        assertEquals(listOf("last: ${PerfDiag.lastFrames}", "lowest this run: ${PerfDiag.lowestFrames}"), PerfDiag.reportLines())
        // the report's GPU section carries them
        assertTrue("+ PerfDiag.reportLines()" in File(root, "companion/app/src/main/java/com/jrees/wowcompanion/StartupDiag.kt").readText())
        // the launcher's frame counter hands each window over only while it is enabled
        val fr = File(root, "app/src/main/java/com/winlator/widget/FrameRating.java").readText()
        assertTrue("if (!perf.getEnabled()) return;" in fr)
        assertTrue("perf.frames(perfPrev, frameHistMs, window);" in fr)
    }
}
