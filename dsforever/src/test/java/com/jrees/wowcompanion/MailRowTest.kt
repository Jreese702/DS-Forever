package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Interact i180 (the user's pick: "Yes, fix the letters"): every letter is pressed on one of the mailbox's two session-held isell cells,
 * its number by the iqty cell first (lo = letters 1..40, hi = 41..80), so a finger's Open is lit right after a busy auction house and
 * letters 41-50 can be opened; a letter with its own cell (an older add-on) keeps it.
 */
class MailRowTest {
    @Test fun aLetterIsPressedOnTheSharedCells() {
        assertEquals(AhList.Press("mailrow lo", 3, 1), MailRow.press("mail 1", -1, 3, 4))
        assertEquals(AhList.Press("mailrow lo", 3, 40), MailRow.press("mail 40", -1, 3, 4))
        assertEquals(AhList.Press("mailrow hi", 4, 1), MailRow.press("mail 41", -1, 3, 4))
        assertEquals(AhList.Press("mailrow hi", 4, 10), MailRow.press("mail 50", -1, 3, 4))
        assertEquals("an older add-on's own cell", AhList.Press("mail 7", 20, 0), MailRow.press("mail 7", 20, 3, 4))
        assertNull("no hi cell: 41 has none", MailRow.press("mail 41", -1, 3, -1))
        assertNull("not a letter", MailRow.press("mailall 3", -1, 3, 4))
        assertNull(MailRow.press("mail 81", -1, 3, 4))
    }

    @Test fun theCellsAndTheRows() {
        assertEquals(3, MailRow.cell(-1, 3, 4, 12))
        assertEquals(4, MailRow.cell(-1, 3, 4, 49))
        assertEquals(9, MailRow.cell(9, 3, 4, 49))
        assertEquals(-1, MailRow.cell(-1, -1, -1, 2))
        assertEquals("isell", InteractRows.of("mailrow lo"))
        assertEquals("isell", InteractRows.of("mailrow hi"))
        assertEquals("ibuy", InteractRows.of("mail 3"))
        assertTrue(MailRow.waiting("mailrow hi", "mail 45"))
        assertTrue(MailRow.waiting("mail 4", "mail 4"))
        assertFalse(MailRow.waiting("mailopenall", "mail 4"))
    }
}
