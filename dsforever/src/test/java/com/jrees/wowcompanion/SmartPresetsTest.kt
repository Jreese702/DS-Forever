package com.jrees.wowcompanion

import com.jrees.wowcompanion.SmartPresets.Device
import com.jrees.wowcompanion.SmartPresets.Place
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SMART GRAPHICS' PRESETS, pure (feat/fsg-presets; the user, 2026-12-02: "I want smart graphics to just have 2 options. Open world / City
 * ... presets ... affected by the current frame generation settings ... for both the Thor and the Retroid duo"): the table's lookup, the
 * frame generation division (shown fps vs the game's), the frame limit's cap with smart mode off and no cap at all while smart mode is on
 * (the user's pick, 2026-12-02: "Ignore the limit"), the unknown device's fallback to the Duo's table, the rows' steps (Balanced by
 * default).
 */
class SmartPresetsTest {
    @After fun forget() = SmartPresets.reset()

    @Test fun theTable() {
        // feat/city-cpu: the Thor's measured row (one row everywhere: its City lookups are the same row)
        assertEquals(SmartPresets.Step(60, 50), SmartPresets.step(Device.THOR, false, Place.OPEN_WORLD, 0))
        assertEquals(SmartPresets.Step(50, 95), SmartPresets.step(Device.THOR, false, Place.OPEN_WORLD, 4))
        assertEquals(SmartPresets.Step(50, 100), SmartPresets.step(Device.THOR, false, Place.OPEN_WORLD, 5))
        assertEquals(SmartPresets.Step(55, 75), SmartPresets.step(Device.THOR, false, Place.CITY, 2))
        assertEquals(SmartPresets.Step(95, 90), SmartPresets.step(Device.THOR, true, Place.OPEN_WORLD, 3))
        assertEquals(SmartPresets.Step(95, 95), SmartPresets.step(Device.THOR, true, Place.CITY, 4))
        assertEquals(SmartPresets.Step(95, 100), SmartPresets.step(Device.THOR, true, Place.CITY, 5))
        assertEquals(SmartPresets.Step(32, 50), SmartPresets.step(Device.DUO, false, Place.OPEN_WORLD, 1))
        assertEquals(SmartPresets.Step(20, 75), SmartPresets.step(Device.DUO, false, Place.CITY, 4))
        assertEquals(SmartPresets.Step(80, 40), SmartPresets.step(Device.DUO, true, Place.OPEN_WORLD, 0))
        assertEquals(SmartPresets.Step(30, 80), SmartPresets.step(Device.DUO, true, Place.CITY, 4))
        assertEquals(SmartPresets.Step(30, 100), SmartPresets.step(Device.DUO, true, Place.CITY, 5))
        assertEquals(SmartPresets.Step(25, 100), SmartPresets.step(Device.DUO, false, Place.OPEN_WORLD, 5))
        assertEquals(SmartPresets.Step(50, 100), SmartPresets.step(Device.DUO, true, Place.OPEN_WORLD, 5))
        assertEquals(SmartPresets.Step(20, 100), SmartPresets.step(Device.DUO, false, Place.CITY, 5))
        assertEquals("a step past the ends: the end", SmartPresets.step(Device.DUO, true, Place.CITY, 5), SmartPresets.step(Device.DUO, true, Place.CITY, 9))
        // every row: six steps, Performance (lowest floor, most fps) .. Native (floor 100 %), each distinct, in Smart Graphics' bounds
        for (d in Device.values()) for (fg in listOf(false, true)) for (p in Place.values()) {
            val s = SmartPresets.steps(d, fg, p)
            assertEquals(6, s.size)
            assertEquals("$d $fg $p: six different steps", 6, s.toSet().size)
            assertEquals("$d $fg $p: Native is 100 %", 100, s[SmartPresets.NATIVE].floor)
            assertTrue("$d $fg $p: only Native is at 100 %", s.dropLast(1).all { it.floor < 100 })
            assertTrue("$d $fg $p: the floor rises to Native", s.zipWithNext().all { (a, b) -> b.floor >= a.floor })
            assertTrue("$d $fg $p: the fps falls to Native", s.zipWithNext().all { (a, b) -> b.shownFps <= a.shownFps })
            assertTrue(s.all { it.floor in 33..100 && it.shownFps in 20..240 })
        }
        assertEquals(listOf("Performance", "Smooth", "Balanced", "Sharp", "Quality", "Native"), SmartPresets.NAMES)
        assertEquals(SmartPresets.STEPS, SmartPresets.NAMES.size)
        assertEquals("Balanced", SmartPresets.NAMES[SmartPresets.DEFAULT_STEP])
    }

    @Test fun frameGenerationDividesTheTarget() {
        // off: the target is the fps shown
        assertEquals(SmartPresets.Sent(60, 60, 50), SmartPresets.resolve(Device.THOR, false, 2, 0, Place.OPEN_WORLD, 0))
        // on x2: the game draws half (120 shown = 60 target)
        assertEquals(SmartPresets.Sent(120, 60, 60), SmartPresets.resolve(Device.THOR, true, 2, 0, Place.OPEN_WORLD, 0))
        assertEquals(SmartPresets.Sent(95, 48, 90), SmartPresets.resolve(Device.THOR, true, 2, 0, Place.OPEN_WORLD, 3))
        assertEquals(SmartPresets.Sent(95, 48, 100), SmartPresets.resolve(Device.THOR, true, 2, 0, Place.OPEN_WORLD, 5))
        // x3 / x4: a third / a quarter, never under Smart Graphics' 20
        assertEquals(40, SmartPresets.resolve(Device.THOR, true, 3, 0, Place.OPEN_WORLD, 0).target)
        assertEquals(30, SmartPresets.resolve(Device.THOR, true, 4, 0, Place.OPEN_WORLD, 0).target)
        assertEquals("80 shown x3 = 26.7", 27, SmartPresets.resolve(Device.DUO, true, 3, 0, Place.OPEN_WORLD, 0).target)
        assertEquals(SmartPresets.Sent(30, 20, 80), SmartPresets.resolve(Device.DUO, true, 2, 0, Place.CITY, 4))
        assertEquals("30 shown x4 = 7.5: Smart Graphics' least, 20", 20, SmartPresets.resolve(Device.DUO, true, 4, 0, Place.CITY, 4).target)
        // the multiplier counts only with generation on
        assertEquals(SmartPresets.resolve(Device.DUO, false, 2, 0, Place.CITY, 1), SmartPresets.resolve(Device.DUO, false, 4, 0, Place.CITY, 1))
    }

    @Test fun theFrameLimitCaps() {
        // the launcher's limit caps the GAME's frames: off, the shown fps (and the target) never past it
        assertEquals(SmartPresets.Sent(30, 30, 33), SmartPresets.resolve(Device.DUO, false, 2, 30, Place.OPEN_WORLD, 0))
        assertEquals(SmartPresets.Sent(40, 40, 50), SmartPresets.resolve(Device.THOR, false, 2, 40, Place.OPEN_WORLD, 0))
        assertEquals("under the limit: as the table", SmartPresets.Sent(50, 50, 100), SmartPresets.resolve(Device.THOR, false, 2, 50, Place.OPEN_WORLD, 5))
        // on x2 with a 30 limit: 60 shown, 30 drawn - the limit is the game's half
        assertEquals(SmartPresets.Sent(60, 30, 40), SmartPresets.resolve(Device.DUO, true, 2, 30, Place.OPEN_WORLD, 0))
        // on x2 with a 20 limit: 40 shown at most, 20 drawn
        assertEquals(SmartPresets.Sent(40, 20, 40), SmartPresets.resolve(Device.DUO, true, 2, 20, Place.OPEN_WORLD, 0))
        // the target never past the limit
        for (d in Device.values()) for (fg in listOf(false, true)) for (m in 2..4) for (lim in listOf(30, 40, 60)) for (p in Place.values()) for (i in 0 until SmartPresets.STEPS) {
            val s = SmartPresets.resolve(d, fg, m, lim, p, i)
            assertTrue("$d $fg x$m limit $lim $p $i", s.target <= maxOf(lim, SmartPresets.TARGET_MIN) && s.shown <= lim * (if (fg) m else 1))
        }
        assertEquals("Off: no cap", 60, SmartPresets.resolve(Device.THOR, false, 2, 0, Place.OPEN_WORLD, 0).shown)
        assertEquals("smart mode off said out loud: the same cap", SmartPresets.Sent(30, 30, 33),
            SmartPresets.resolve(Device.DUO, false, 2, 30, Place.OPEN_WORLD, 0, smart = false))
    }

    @Test fun smartModeOnIgnoresTheLimit() {
        // the user's pick (2026-12-02, "Ignore the limit"): while smart mode is on the launcher's frame limit caps no step
        assertEquals(SmartPresets.Sent(60, 60, 50), SmartPresets.resolve(Device.THOR, false, 2, 30, Place.OPEN_WORLD, 0, smart = true))
        assertEquals(SmartPresets.Sent(33, 33, 33), SmartPresets.resolve(Device.DUO, false, 2, 30, Place.OPEN_WORLD, 0, smart = true))
        // generation on x2 with a 20 limit: the table's 80 shown, 40 drawn (off: 40 shown, 20 drawn)
        assertEquals(SmartPresets.Sent(80, 40, 40), SmartPresets.resolve(Device.DUO, true, 2, 20, Place.OPEN_WORLD, 0, smart = true))
        assertEquals(SmartPresets.Sent(40, 20, 40), SmartPresets.resolve(Device.DUO, true, 2, 20, Place.OPEN_WORLD, 0, smart = false))
        // every limit, every step: exactly what no limit gives
        for (d in Device.values()) for (fg in listOf(false, true)) for (m in 2..4) for (lim in listOf(0, 20, 30, 40, 60)) for (p in Place.values()) for (i in 0 until SmartPresets.STEPS)
            assertEquals("$d $fg x$m limit $lim $p $i", SmartPresets.resolve(d, fg, m, 0, p, i), SmartPresets.resolve(d, fg, m, lim, p, i, smart = true))
    }

    @Test fun theDevice() {
        assertEquals(Device.THOR, SmartPresets.device("AYN", lite = false))
        assertEquals(Device.THOR, SmartPresets.device(" ayn ", lite = false))
        assertEquals("the Thor Lite (Adreno 650): the safer table", Device.DUO, SmartPresets.device("AYN", lite = true))
        assertEquals(Device.DUO, SmartPresets.device("Retroid", lite = false))
        assertEquals("unknown: the Duo's table", Device.DUO, SmartPresets.device("Samsung", lite = false))
        assertEquals(Device.DUO, SmartPresets.device(null, lite = false))
        assertEquals("thor", SmartPresets.fileDevice("AYN", "AYN", false))
        assertEquals("duo", SmartPresets.fileDevice("Retroid", "Retroid", false))
        assertEquals("duo", SmartPresets.fileDevice("unknown", "RETROID", false))
        assertEquals("other", SmartPresets.fileDevice("Samsung", "samsung", false))
        assertEquals("other", SmartPresets.fileDevice("AYN", "AYN", true))
        assertEquals("duo", SmartPresets.fileDevice("Moorechip", "Retroid", false, "Retroid Pocket Duo"))
        assertEquals("duo", SmartPresets.fileDevice("Moorechip", "Moorechip", false, "Retroid Pocket Duo"))
    }

    @Test fun theRowsSteps() {
        assertEquals(2, SmartPresets.chosen(Place.OPEN_WORLD)); assertEquals(2, SmartPresets.chosen(Place.CITY))
        var seen = 0
        SmartPresets.onChange { seen++ }
        SmartPresets.choose(Place.CITY, 4)
        assertEquals(4, SmartPresets.chosen(Place.CITY)); assertEquals("the other row stays", 2, SmartPresets.chosen(Place.OPEN_WORLD))
        SmartPresets.choose(Place.OPEN_WORLD, 9)
        assertEquals("past the end: Native", SmartPresets.NATIVE, SmartPresets.chosen(Place.OPEN_WORLD))
        SmartPresets.choose(Place.OPEN_WORLD, -3)
        assertEquals(0, SmartPresets.chosen(Place.OPEN_WORLD))
        assertEquals(3, seen)
    }

    /** fix/fsg-six-steps: a step a five-step build kept ("fsgpresets" 0-4) is the same step, by the same name, on the six-step scale */
    @Test fun aFiveStepBuildsPickStays() {
        val old = listOf("Performance", "Smooth", "Balanced", "Sharp", "Quality")
        for (i in old.indices) {
            SmartPresets.choose(Place.OPEN_WORLD, i)
            assertEquals(i, SmartPresets.chosen(Place.OPEN_WORLD))
            assertEquals(old[i], SmartPresets.NAMES[SmartPresets.chosen(Place.OPEN_WORLD)])
        }
        SmartPresets.choose(Place.OPEN_WORLD, SmartPresets.NATIVE)
        assertEquals("Native", SmartPresets.NAMES[SmartPresets.chosen(Place.OPEN_WORLD)])
        assertEquals(100, SmartPresets.step(Device.THOR, false, Place.OPEN_WORLD, SmartPresets.chosen(Place.OPEN_WORLD)).floor)
    }
}
