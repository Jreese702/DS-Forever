package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MORE BARS (issue 653), single screen mode's corner (the user's pick 2026-12-15: "via the page tab"): the page tab steps bar 1's
 * halves, then bar 2's, then bar 3's - and names WHICH bar it shows while More bars are on. Bar 1 alone: the old tab, word for word.
 */
class MoreCastBarsPageTabTest {
    @Test fun barOneAloneKeepsTheOldWords() {
        assertEquals("1-4", SingleRound2.pageWords(1))
        assertEquals("5-8", SingleRound2.pageWords(2))
        assertEquals("1-4", SingleRound2.pageWords(1, bar = 1, bars = 1))
        assertEquals("5-8", SingleRound2.pageWords(2, bar = 3, bars = 1))
    }

    @Test fun moreBarsOnNameTheBar() {
        assertEquals("Bar 1 · 1-4", SingleRound2.pageWords(1, 1, 2))
        assertEquals("Bar 2 · 5-8", SingleRound2.pageWords(2, 2, 3))
        assertEquals("Bar 3 · 1-4", SingleRound2.pageWords(1, 3, 3))
        // a bar past the ones on never shows a bar that is not there
        assertEquals("Bar 2 · 1-4", SingleRound2.pageWords(1, 3, 2))
        // translated through the one word
        assertEquals("Barra 2 · 5-8", SingleRound2.pageWords(2, 2, 3) { if (it == SingleRound2.BAR_WORD) "Barra %d" else it })
    }

    @Test fun thePageTabStepsEveryBarsHalves() {
        // three bars on: 1-4, 5-8 of bar 1, then bar 2's, then bar 3's, then round to bar 1
        var at = 1 to 1
        val seen = ArrayList<Pair<Int, Int>>()
        repeat(7) {
            seen += at
            val ask = if (at.first == 2) 1 else 2                    // CastStripView asks for the other half
            at = CastStripModel.cornerStep(at.first, at.second, 3, ask)
        }
        assertEquals(listOf(1 to 1, 2 to 1, 1 to 2, 2 to 2, 1 to 3, 2 to 3, 1 to 1), seen)
        // bar 1 alone: exactly the old two pages
        assertEquals(2 to 1, CastStripModel.cornerStep(1, 1, 1, 2))
        assertEquals(1 to 1, CastStripModel.cornerStep(2, 1, 1, 1))
        // More bars lowered under the corner: back to a bar that is on
        assertEquals(1 to 1, CastStripModel.cornerStep(1, 3, 1, 1))
        assertEquals(2 to 2, CastStripModel.cornerStep(1, 3, 2, 2))
    }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)

    @Test fun theBarWordIsInSpanishAndFrench() {
        for (lang in listOf("es", "fr")) {
            val plain = JSONObject(docFile("companion/app/src/main/assets/companion/i18n/$lang.json").readText()).getJSONObject("plain")
            val t = plain.optString(SingleRound2.BAR_WORD, "")
            assertTrue("$lang: $t", t.contains("%d") && t != SingleRound2.BAR_WORD)
        }
    }
}
