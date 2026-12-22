package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 747 ("Links in chat do not populate tooltip of item"): the open link's view asks the add-on for a tooltip it does not have
 * ([ChatLinks.TipWait]) and says so when there is none, instead of three dots forever. The add-on's half: tools/test_chat_tips.py.
 */
class ChatTip747Test {
    @Test fun aMissingTipIsAskedForAtOnceAndOnceMore() {
        val w = ChatLinks.TipWait()
        assertTrue("the first look asks", w.ask("item:101", 1_000L))
        assertFalse("not at every frame", w.ask("item:101", 1_016L))
        assertFalse(w.ask("item:101", 1_000L + ChatLinks.TipWait.AGAIN_MS - 1))
        assertTrue("once more: a tap can be lost", w.ask("item:101", 1_000L + ChatLinks.TipWait.AGAIN_MS))
        assertFalse(w.over(1_000L + ChatLinks.TipWait.GIVE_UP_MS - 1))
        assertFalse("never a third time", w.ask("item:101", 1_000L + ChatLinks.TipWait.GIVE_UP_MS))
        assertTrue("then it says so", w.over(1_000L + ChatLinks.TipWait.GIVE_UP_MS))
    }

    @Test fun anotherLinkOrAnotherOpeningStartsAnew() {
        val w = ChatLinks.TipWait()
        assertTrue(w.ask("item:101", 0L))
        assertTrue("the next link", w.ask("item:102", 10L))
        w.heardNone("item:101")
        assertFalse("another link's none", w.over(20L))
        w.heardNone("item:102")
        assertTrue("the game has none: said at once", w.over(20L))
        assertFalse(w.ask("item:102", 60_000L))
        w.reset()
        assertTrue("opened again", w.ask("item:102", 60_000L))
        assertFalse(w.over(60_000L))
    }

    @Test fun theAskIsNoLetterOfAMessage() {
        assertEquals("chcmd" to 4, ChatLinks.ASK)
        assertFalse(ProblemReport.letterCell(ChatLinks.ASK.first, ChatLinks.ASK.second))
    }
}
