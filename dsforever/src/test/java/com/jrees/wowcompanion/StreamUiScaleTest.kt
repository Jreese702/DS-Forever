package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * ISSUE 647 ("UI does not adjust when moving from Local to Streaming"); the owner's ruling 2026-12-02, "Thor's scale wins": the hello
 * says the scale the Thor's game really shows at its Render size, as the box on (useUiScale 1), so the PC's stream shows the UI at the
 * same proportion of the screen whatever the PC's resolution: the Thor's default scale is sent too, and the default is mapped by the
 * Thor's lines (768 / lines, at most 1). Fake account lines only.
 */
class StreamUiScaleTest {
    private fun scale(s: String) = mapOf("useUiScale" to "1", "uiScale" to s)

    @Test fun theThorsDefaultIsSentMappedByItsLines() {
        val none = listOf("SET accountName \"SECRET_ACCT_ONE\"", "SET RenderScale \"1\"")
        assertEquals("720p (the Render size default): the game's 1.0", scale("1"), GameConfigWtf.streamUiScale(none, 720))
        assertEquals(scale("0.8533"), GameConfigWtf.streamUiScale(none, 900))
        assertEquals("1080p: pixel-sized, 768 / 1080", scale("0.7111"), GameConfigWtf.streamUiScale(none, 1080))
        assertEquals(scale("1"), GameConfigWtf.streamUiScale(none, 540))
        assertEquals("no Config.wtf at all: the default too", scale("1"), GameConfigWtf.streamUiScale(emptyList<String>(), 720))
    }

    @Test fun theThorsOwnSliderIsSentAsIs() {
        val own = listOf("SET useUiScale \"1\"", "SET uiScale \"0.85\"")
        assertEquals(scale("0.85"), GameConfigWtf.streamUiScale(own, 720))
        assertEquals("one proportion at any resolution", scale("0.85"), GameConfigWtf.streamUiScale(own, 1080))
        assertEquals("the box on, no slider line: the game's 1.0", scale("1"), GameConfigWtf.streamUiScale(listOf("SET useUiScale \"1\""), 1080))
        // a slider left behind with the box off: the game uses its default, so does the PC
        assertEquals(scale("0.7111"), GameConfigWtf.streamUiScale(listOf("SET useUiScale \"0\"", "SET uiScale \"0.64\""), 1080))
    }

    @Test fun anUnknownHeightSaysWhatItAlwaysSaid() {
        assertNull(GameConfigWtf.streamUiScale(emptyList<String>(), 0))
        assertEquals(mapOf("useUiScale" to "0", "uiScale" to "0.64"),
            GameConfigWtf.streamUiScale(listOf("SET useUiScale \"0\"", "SET uiScale \"0.64\""), 0))
        assertNull(GameConfigWtf.autoUiScale(-1))
        assertEquals("0.7111", GameConfigWtf.scaleText(768.0 / 1080))
    }

    @Test fun readFromTheGameFolder() {
        val root = Files.createTempDirectory("uiscale647").toFile()
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, mapOf("Branch" to "us"))
        assertEquals(scale("0.7111"), GameConfigWtf.streamUiScale(root, 1080))
        File(root, "${WowProduct.LAUNCH.flavorDir}/WTF/Config.wtf").appendText("SET useUiScale \"1\"\nSET uiScale \"0.9\"\n")
        assertEquals(scale("0.9"), GameConfigWtf.streamUiScale(root, 1080))
        assertEquals("no game folder: the default at the Thor's lines", scale("1"), GameConfigWtf.streamUiScale(File(root, "gone"), 720))
    }
}
