package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** issue 694: the line the Talents room shows after A (and, issue 743, a finger) on a spec tab */
class TalentSpecNoteTest {
    @Test fun saysWhatHappened() {
        assertEquals("Switching to your Secondary spec", TalentsModel.specNote(true, null, 2))
        assertEquals("Switching to your Primary spec", TalentsModel.specNote(true, null, 1))
        assertEquals("Can't switch specs in combat", TalentsModel.specNote(false, "combat", 2))
        assertEquals("Apply or Undo your talent changes first", TalentsModel.specNote(false, "staged", 2))
        assertEquals("Your Primary spec is already active", TalentsModel.specNote(false, "already", 1))
        assertEquals("Learn a second spec first", TalentsModel.specNote(false, "not learned", 2))
        assertEquals("The game didn't switch specs", TalentsModel.specNote(false, "refused", 2))
    }

    /** review of issue 743: a finger gets these lines too, so they have their Spanish and French words like every other (they had none) */
    @Test fun everyLineHasItsSpanishAndFrenchWords() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { java.io.File(it) }.first { it.isDirectory }
        for (l in listOf("es", "fr")) {
            val words = org.json.JSONObject(java.io.File(dir, "$l.json").readText()).getJSONObject("plain")
            for (id in 1..2) for (why in listOf(null, "combat", "staged", "already", "not learned", "page")) {
                val line = TalentsModel.specNote(why == null, why, id)
                assertTrue("$l: $line", words.optString(line).isNotEmpty() && words.optString(line) != line)
            }
        }
    }
}
