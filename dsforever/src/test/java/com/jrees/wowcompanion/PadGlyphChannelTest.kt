package com.jrees.wowcompanion

import com.jrees.wowcompanion.CastSettings.AbxyLocation
import com.jrees.wowcompanion.CastSettings.ButtonLayout
import com.jrees.wowcompanion.PadMapModel.Tell
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * THE BUTTON GLYPHS AND THE ABXY LOCATION TOLD TO THE ADD-ON (issue 699; a player on 1.0.62, 2026-12-22: "the orientation of the bars gets
 * twisted b/a get swapped and they are nintendo buttons not ps buttons again"): the fourth page's code 33, then 10-12 the glyphs, 13 / 14
 * the location; dpadState says both back (`gs`, `pl`); when a word goes, waits or stays unsent.
 */
class PadGlyphChannelTest {
    private fun dpad(extra: String) =
        PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m250","m":{"page":1,"sets":[],"dpad":{"on":true,"want":true$extra}}}"""))!!.dpad!!

    @Test fun theCells() {
        val pick = PadMapModel.page4(PadMapModel.P4_APP_WINGS)
        for ((l, col) in listOf(ButtonLayout.NINTENDO to 10, ButtonLayout.XBOX to 11, ButtonLayout.PLAYSTATION to 12))
            assertEquals(pick + (PadMapModel.ROW_PADTAB to col), PadMapModel.glyphCells(PadMapModel.glyphCode(l)))
        for ((l, col) in listOf(AbxyLocation.NINTENDO to 13, AbxyLocation.XBOX to 14))
            assertEquals(pick + (PadMapModel.ROW_PADTAB to col), PadMapModel.posCells(PadMapModel.posCode(l)))
    }

    @Test fun theWordsBack() {
        assertEquals(1, dpad(""","gs":2,"pl":1""").pl); assertEquals(2, dpad(""","gs":2,"pl":1""").gs)
        assertEquals(0, dpad(""","gs":-1,"pl":0""").pl)
        assertNull("an older add-on: null", dpad(""","gs":2""").pl)
    }

    /** a player who only picked PlayStation glyphs has the Xbox positions by itself: an add-on on Nintendo's is told */
    @Test fun onlyTheGlyphsPicked() {
        val want = PadMapModel.posCode(CastSettings.locationFor(null, ButtonLayout.PLAYSTATION.name))
        assertEquals(1, want)
        assertEquals(Tell.SEND, PadMapModel.tell(dpad(""","pl":0""").pl, want, 0, 3, null, 4000L, false))
        assertEquals("nothing chosen: Nintendo, nothing sent", Tell.NONE,
            PadMapModel.tell(0, PadMapModel.posCode(CastSettings.locationFor(null, null)), 0, 3, null, 4000L, false))
    }

    @Test fun whenAWordGoes() {
        fun t(have: Int? = 0, want: Int = 1, tries: Int = 0, since: Long? = null, busy: Boolean = false) =
            PadMapModel.tell(have, want, tries, 3, since, 4000L, busy)
        assertEquals(Tell.SEND, t())
        assertEquals("an older add-on", Tell.NONE, t(have = null))
        assertEquals("said back", Tell.NONE, t(have = 1))
        assertEquals("three tries at most", Tell.NONE, t(tries = 3))
        assertEquals("the last one just went", Tell.WAIT, t(tries = 1, since = 3999L))
        assertEquals(Tell.SEND, t(tries = 1, since = 4000L))
        assertEquals("another batch, or the game not taking input", Tell.WAIT, t(busy = true))
        assertEquals(Tell.NONE, t(have = 1, busy = true))
    }

    @Test fun theHostAsksEveryTime() {
        val h = listOf(java.io.File("../companion/app/src/main/java/com/jrees/wowcompanion/CompanionHost.kt"),
            java.io.File("companion/app/src/main/java/com/jrees/wowcompanion/CompanionHost.kt")).first { it.canRead() }.readText()
        assertTrue("at every current padmap", h.contains("glyphCheck(d); posCheck(d) }"))
        assertTrue("at a setting's change", h.contains("h.glyphCheck(it); h.posCheck(it) }"))
        assertTrue("never beside another batch", h.contains("\"gs\" to gsSentAt, \"pl\" to plSentAt)"))
        assertTrue("its retry ends with the host", h.contains("thAgain, gsAgain, plAgain)"))
    }
}
