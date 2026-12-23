package com.jrees.wowcompanion

import com.jrees.wowcompanion.FigureSays.Code
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** WHY THERE IS NO CHARACTER PICTURE: one short line for every state, in every language. */
class FigureSaysTest {
    @Test fun everyStateHasWords() {
        assertNull(FigureSays.words(FigureSays.Why(Code.FINE)))
        val said = Code.entries.filter { it != Code.FINE }.map { FigureSays.words(FigureSays.Why(it, 3, null))!! }
        assertEquals("each its own", said.size, said.toSet().size)
        for (s in said) assertTrue("short: $s", s.length <= 48)
        val files = listOf("es", "fr").map { l -> JSONObject(File("../companion/app/src/main/assets/companion/i18n/$l.json").takeIf { it.isFile }?.readText()
            ?: File("companion/app/src/main/assets/companion/i18n/$l.json").readText()).getJSONObject("templates") }
        val texts = said.map { it.replace("Files missing: 3", "Files missing: %s") } + "Cannot be drawn: %s" + FigurePane.UPDATES + BottomTiles.FIGURE_SAYS +
            FigureSays.settingWords(FigureSays.Why(Code.MISSING, 3), null)!!.replace(": 3.", ": %s.")
        for (f in files) for (t in texts) assertTrue(t, f.has(t))
    }

    @Test fun theLogsWordsBecomeAReason() {
        assertEquals(Code.MEMORY, FigureSays.codeOf("low memory (500 MB)")); assertEquals(Code.LIST, FigureSays.codeOf("a game table is not on this device (abc)"))
        assertEquals(Code.SERVERS, FigureSays.codeOf("the servers do not answer, the rest waits")); assertEquals(Code.DISK, FigureSays.codeOf("nothing can be saved (full)"))
        assertEquals(Code.NOTED, FigureSays.codeOf("the indoor maps still have the game files")); assertEquals(Code.AGAIN, FigureSays.codeOf("odd"))
    }

    @Test fun thePieceIsNamedAsTheGearNamesIt() {
        val name = { slot: Int?, item: Int? -> if (slot == 5) "Vest" else if (item == 77) "Helm" else null }
        assertEquals("Vest", FigureSays.piece("item 9 (slot 5): a texture is not in the game's tables", name))
        assertEquals("Helm", FigureSays.piece("shoulder 77 has no model for this race", name))
        assertNull(FigureSays.piece("race 4 is not one a player can be", name)); assertNotNull(FigureSays.words(FigureSays.Why(Code.CANNOT)))
    }

    /** the setting's line keeps what a download costs, and its usual words while nothing is wrong */
    @Test fun theSettingsLine() {
        assertNull(FigureSays.settingWords(FigureSays.Why(Code.NOTED), "x")); assertEquals("x", FigureSays.settingWords(FigureSays.Why(Code.WIFI), "x"))
        assertTrue("Wi-Fi only" in FigureSays.settingWords(FigureSays.Why(Code.MISSING, 2), "x")!!)
    }
}
