package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Interact i179, the app's half:
 *  - (the user 12-02: "The mailbox open all button stays gray" ... "I think it happens when I buy a ton off of the AH") the mailbox's
 *    tabs and Open All are reserved for the session on isell (tools/interact_tests/t_mailopenall.lua: right after a busy AH every iact
 *    column was taken or resting), so the app taps them there; the rest of the mailbox stays where it was;
 *  - (the user: "on the AH I want the Y glyph to be tied to the search bar instead of the reset button") Y's glyph is the search box's
 *    on the Buy tab with no item open and the Filter list shut (the add-on's own Y there); Reset keeps its row and its button.
 */
class MailAhI179Test {
    @Test fun theMailboxChromeIsTappedOnIsell() {
        assertEquals("isell", InteractRows.of("mailopenall"))
        assertEquals("isell", InteractRows.of("mailtab inbox"))
        assertEquals("isell", InteractRows.of("mailtab send"))
        // the rest of the mailbox where it was
        assertEquals("isell", InteractRows.of("mailall 3"))
        assertEquals("isell", InteractRows.of("mailtake 3 1"))
        assertEquals("ibuy", InteractRows.of("mail 3"))
        assertEquals("iact", InteractRows.of("mailback"))
        assertEquals("iact", InteractRows.of("mailsend"))
        assertEquals("iact", InteractRows.of("mailedit to"))
        assertEquals("iact", InteractRows.of("close"))
    }

    private fun au(tab: String = "browse", item: Boolean = false, filters: Boolean = false) = JSONObject().put("tab", tab)
        .put("search", JSONObject().put("text", "").put("open", filters)).apply { if (item) put("item", JSONObject().put("id", 1)) }

    @Test fun yIsTheSearchBoxOnTheBuyTab() {
        assertEquals("rev_y", AhSearchY.GLYPH)
        assertEquals("ahedit text", AhSearchY.CMD)
        assertEquals("the search box's own cell row", "iact", InteractRows.of(AhSearchY.CMD))
        assertTrue(AhSearchY.applies(au()))
        assertTrue("an older document with no tab: the Buy tab", AhSearchY.applies(JSONObject().put("search", JSONObject())))
        assertFalse("an item open: Y is its quantity (AhQty)", AhSearchY.applies(au(item = true)))
        assertFalse("the Filter list open", AhSearchY.applies(au(filters = true)))
        assertFalse("the Sell tab: Y is the quantity", AhSearchY.applies(au(tab = "sell")))
        assertFalse("your auctions", AhSearchY.applies(au(tab = "owned")))
        // Reset still has its row (a touch, or A on it)
        assertEquals("iact", InteractRows.of("ahreset"))
        // the player's button set draws it: Y's action in PlayStation's set is the triangle
        assertEquals("shp_triangle", Glyphs.translate(AhSearchY.GLYPH, CastSettings.ButtonLayout.PLAYSTATION))
    }
}
