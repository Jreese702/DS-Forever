package com.jrees.wowcompanion

import com.jrees.wowcompanion.CastSettings.ButtonLayout.NINTENDO
import com.jrees.wowcompanion.CastSettings.ButtonLayout.PLAYSTATION
import com.jrees.wowcompanion.CastSettings.ButtonLayout.XBOX
import org.junit.Assert.assertEquals
import org.junit.Test

/** f-abxy-split, words follow too (the user 2026-10-15: "Text names match the chosen glyph set everywhere"): Glyphs.name per set */
class ButtonNamesTest {
    private fun names(layout: CastSettings.ButtonLayout) =
        listOf("a", "b", "x", "y", "lshoulder", "rshoulder", "ltrigger", "rtrigger", "select", "lstick", "rstick").map { Glyphs.name(it, layout) }

    @Test fun nintendo() = assertEquals(listOf("A", "B", "X", "Y", "L", "R", "ZL", "ZR", "Minus", "L Stick", "R Stick"), names(NINTENDO))
    @Test fun xbox() = assertEquals(listOf("A", "B", "X", "Y", "LB", "RB", "LT", "RT", "View", "L Stick", "R Stick"), names(XBOX))
    @Test fun playstation() = assertEquals(
        listOf("Cross", "Circle", "Square", "Triangle", "L1", "R1", "L2", "R2", "Share", "L Stick", "R Stick"), names(PLAYSTATION))

    @Test fun anUnknownActionComesBackAsItIs() = assertEquals("start", Glyphs.name("start", XBOX))

    /** no setting stored (tests have no prefs): today's Nintendo words, so existing text is unchanged */
    @Test fun theDefaultIsNintendo() = assertEquals("ZR", Glyphs.name("rtrigger"))

    /** a sentence with its buttons put in; its pattern is the translations' key, whatever set is chosen, a name with a word of its own too */
    @Test fun aSentenceNamesTheButton() {
        assertEquals("Press B to go back", Glyphs.say("Press %s to go back", "b"))
        assertEquals("L / R move the cursor, or tap", Glyphs.say("%s / %s move the cursor, or tap", "lshoulder", "rshoulder"))
        assertEquals("nothing to put in", Glyphs.say("nothing to put in", "b"))
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { java.io.File(it) }.first { it.isDirectory }
        for (l in listOf("es", "fr")) Tr.load(l, java.io.File(dir, "$l.json").readText(Charsets.UTF_8))
        assertEquals("Pulsa B para volver", Tr.t("Press B to go back", "es"))
        assertEquals("Pulsa C\u00edrculo para volver", Tr.t("Press Circle to go back", "es"))
        assertEquals("Appuyez sur Rond pour revenir", Tr.t("Press Circle to go back", "fr"))
        assertEquals("the word the preview shows alone", "Pulsa Vista en una receta,", Tr.t("Press View on a recipe,", "es"))
        assertEquals("Sin doble toque en L2 + R2", Tr.t("No double tap on L2 + R2", "es"))
        assertEquals("Press Circle to go back", Tr.t("Press Circle to go back", "en"))
    }

    /** the pressed looks are kept and looked up by one key: B's Decline was kept as "rev_b" and looked up as "shp_circle" */
    @Test fun oneKeyForAButtonInEverySet() {
        for (n in listOf("rev_b", "ltr_b", "shp_circle")) assertEquals("rev_b", Glyphs.key(n))
        for ((k, n) in listOf("PAD1" to "shp_cross", "PAD2" to "shp_circle", "PAD3" to "ltr_x", "PAD4" to "shp_triangle")) assertEquals(Glyphs.keyOfPad(k), Glyphs.key(n))
        assertEquals("gen_up", Glyphs.key("gen_up")); assertEquals("", Glyphs.keyOfPad("PADDUP"))
    }

    @Test fun theTriggerWordsOfEachStyle() {
        assertEquals("ZL" to "ZR", SpellsModel.triggerNames(SpellsModel.PadStyle.REV))
        assertEquals("LT" to "RT", SpellsModel.triggerNames(SpellsModel.PadStyle.LTR))
        assertEquals("L2" to "R2", SpellsModel.triggerNames(SpellsModel.PadStyle.SHP))
    }

}
