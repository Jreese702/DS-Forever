package com.jrees.wowcompanion

import com.jrees.wowcompanion.fork.DuoSingleWarn
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * THE DUO'S SINGLE SCREEN WARNING ON THE HINT PLATE (the user's ruling, 2026-12-03: "Keep the launcher, warn"): its words fit the top
 * window's plate whole - two lines at most, nothing cut - in English, Spanish and French, with the vision's type and without.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DuoSingleWarnFitTest {
    @After fun down() { SingleVision.on = false; Tr.setChoice(RuntimeEnvironment.getApplication(), "auto") }

    @Test fun theWordsFitThePlateWhole() {
        for (l in listOf("en", "es", "fr")) {
            lang(l)
            if (l != "en") assertFalse("$l: translated", Tr.t(DuoSingleWarn.TEXT) == DuoSingleWarn.TEXT)
            for (vision in listOf(false, true)) {
                SingleVision.on = vision
                val (lines, _) = UiKit.singleHintFit(DuoSingleWarn.TEXT, 1f)
                assertTrue("$l vision $vision: two lines at most ($lines)", lines.size <= 2)
                assertTrue("$l vision $vision: nothing cut ($lines)", lines.joinToString(" ") == Tr.t(DuoSingleWarn.TEXT))
            }
        }
    }

    private fun lang(l: String) {
        val app = RuntimeEnvironment.getApplication()
        if (l != "en") listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
            .first { it.canRead() }.let { Tr.load(l, it.readText()) }
        Tr.setChoice(app, l)
    }
}
