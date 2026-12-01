package com.jrees.wowcompanion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #536 (1.0.34: "AH room keeps reopening with a price text field focused and the keyboard open"): X or the Home disc hid the auction
 * window while its price box was being typed. The field stayed open in the add-on and the keyboard stayed up (Mail / the auction house
 * keep it on every refresh), so when the game kept its window open and ours came back (DISMISS_BACK_MS) it came back with the field
 * focused and the keyboard open, every time.
 */
class InteractFieldKbdTest {
    @Test fun closingTheWindowClosesItsField() {
        assertTrue("an open field goes with the window", InteractFieldKbd.closeWithWindow("ahspg"))
        assertFalse("no field: nothing to close", InteractFieldKbd.closeWithWindow(null))
    }

    @Test fun aHiddenWindowNeverOpensTheKeyboard() {
        assertFalse("dismissed: a document still naming the field opens nothing",
            InteractFieldKbd.mayOpen(current = true, name = "ahspg", open = null, dismissed = true))
        assertTrue("shown: the field the add-on opened opens the keyboard",
            InteractFieldKbd.mayOpen(current = true, name = "ahspg", open = null, dismissed = false))
        assertFalse("the same field: already open", InteractFieldKbd.mayOpen(current = true, name = "ahspg", open = "ahspg", dismissed = false))
        assertFalse("a replayed document", InteractFieldKbd.mayOpen(current = false, name = "ahspg", open = null, dismissed = false))
    }

    @Test fun theKeyboardStaysOnlyWhileMailOrTheAuctionHouseShows() {
        assertTrue(InteractFieldKbd.stays(mailOrAuction = true, shown = true))
        assertFalse("the window hidden: the keyboard goes too", InteractFieldKbd.stays(mailOrAuction = true, shown = false))
        assertFalse("another window: as before", InteractFieldKbd.stays(mailOrAuction = false, shown = true))
    }

    /**
     * Interact i177 (issue 606, a player 11-30: "when I type in a characters name, it disappears when I move to the subject line"): a
     * mail box's words reach the add-on only through the keyboard's Done; another box, Send, a tab or another box's microphone hands
     * them over first.
     */
    @Test fun aMailBoxHandsItsWordsOverBeforeTheNextBox() {
        assertTrue("To typed, Subject picked: To handed over first",
            InteractFieldKbd.mailCommits("mailto", "Bob", "act:mailedit subject|7"))
        assertTrue("the letter, then a money box", InteractFieldKbd.mailCommits("mailbody", "Hi there", "act:mailedit gold|9"))
        assertTrue("a money box, then To", InteractFieldKbd.mailCommits("mailgold", "5", "act:mailedit to|3"))
        assertTrue("another box's microphone", InteractFieldKbd.mailCommits("mailto", "Bob", "voice:mailsubject|mailedit subject|7"))
        assertFalse("the same box again: not a move", InteractFieldKbd.mailCommits("mailto", "Bob", "act:mailedit to|3"))
        assertFalse("its own microphone: not a move", InteractFieldKbd.mailCommits("mailsubject", "Hi", "voice:mailsubject|mailedit subject|7"))
    }

    @Test fun sendAndTheTabsHandTheWordsOverToo() {
        assertTrue("To typed, Send pressed: To handed over, then the Send", InteractFieldKbd.mailCommits("mailto", "Bob", "act:mailsend|12"))
        assertTrue("To typed, the Inbox tab", InteractFieldKbd.mailCommits("mailto", "Bob", "act:mailtab inbox|1"))
        assertFalse("nothing typed: nothing to hand over", InteractFieldKbd.mailCommits("mailto", "", "act:mailsend|12"))
        assertFalse("blank: nothing to hand over", InteractFieldKbd.mailCommits("mailto", "  ", "act:mailedit subject|7"))
        assertFalse("no box open", InteractFieldKbd.mailCommits(null, "Bob", "act:mailsend|12"))
        assertTrue("an empty box open: it goes first, then the Send", InteractFieldKbd.mailSendClosesFirst("mailsubject", ""))
        assertFalse("words in it: handed over instead", InteractFieldKbd.mailSendClosesFirst("mailsubject", "Hi"))
        assertFalse("no box", InteractFieldKbd.mailSendClosesFirst(null, ""))
    }

    @Test fun onlyMailBoxesAndOnlyMailHitsCommit() {
        assertFalse("the auction house's search keeps i167's own rule", InteractFieldKbd.mailCommits("ahtext", "sword", "act:mailsend|12"))
        assertFalse("a price box", InteractFieldKbd.mailCommits("ahspg", "5", "act:mailedit to|3"))
        assertFalse("anything else on the page (an attachment, C.O.D.) is not a move",
            InteractFieldKbd.mailCommits("mailto", "Bob", "act:mailcod on|4"))
        assertFalse("Cancel clears the letter on purpose", InteractFieldKbd.mailCommits("mailto", "Bob", "act:mailclear|5"))
        assertFalse("a reason shown", InteractFieldKbd.mailCommits("mailto", "Bob", "why:Type a subject"))
    }

    @Test fun bOnAChangedMailBoxKeepsItsWords() {
        assertTrue("To typed, B: the name kept (the controller's way to Subject is B, then the D-pad)",
            InteractFieldKbd.mailCloseCommits("mailto", "Bob", opened = "", fromVoice = false))
        assertFalse("unchanged: closes as before", InteractFieldKbd.mailCloseCommits("mailto", "Bob", opened = "Bob", fromVoice = false))
        assertFalse("emptied: closes as before (the value stays)", InteractFieldKbd.mailCloseCommits("mailto", "", opened = "Bob", fromVoice = false))
        assertFalse("the voice page's own cancel", InteractFieldKbd.mailCloseCommits("mailsubject", "Hi", opened = "", fromVoice = true))
        assertFalse("the auction house's boxes: B goes back (i167)", InteractFieldKbd.mailCloseCommits("ahspg", "5", opened = "", fromVoice = false))
        assertFalse("no box", InteractFieldKbd.mailCloseCommits(null, "Bob", opened = "", fromVoice = false))
    }
}
