package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Test

/** issue 694: the line the Talents room shows after A on a spec tab */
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
}
