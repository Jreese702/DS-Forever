package com.jrees.wowcompanion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 718 (a player: "when trading you cant select A to confirm. it keeps selecting items from bag"): Trade is X and Cancel is B
 * (the owner's i138 pick), A the cursor's pick. The trade strip now says so beside Trade, in the layout Settings chose; the add-on's
 * A / X routing stays as it was.
 */
class TradeStripHintTest {
    private fun kt(name: String): String {
        val roots = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        return roots.map { File(it, name) }.first { it.isFile }.readText()
    }

    @Test fun theTradeStripSaysWhatEachButtonDoes() {
        val v = kt("InteractView.kt")
        val trade = v.substring(v.indexOf("private fun tradeWindow("), v.indexOf("UiKit.windowFrame(c, r, \"Trade\""))
        assertTrue(trade.contains(
            "UiKit.hints(c, tradeB.left - 24f, cy, UiKit.xGlyph() to \"Trade\", UiKit.okGlyph() to \"Add item\", UiKit.backGlyph() to \"Cancel\")"))
        assertTrue("the status words keep to the room left of the hints", trade.contains("resultLine(c, inner.left + 24f, hl - 24f, cy, now)"))
        assertTrue("Trade keeps its X glyph", trade.contains("aCell0 >= 0, false, UiKit.xGlyph(), always = true)"))
        assertFalse("no fixed Nintendo glyphs on the new hint", trade.contains("\"rev_a\" to \"Add item\""))
    }

    @Test fun theAddOnsRoutingIsUnchanged() {
        val roots = listOf("../companion/app/src/main/assets/companion/addons/WowCompanionInteract/Interact.lua",
            "companion/app/src/main/assets/companion/addons/WowCompanionInteract/Interact.lua")
        val lua = roots.map { File(it) }.first { it.isFile }.readText()
        assertTrue("X presses the game's Trade, B its Cancel (i138)",
            lua.contains("WowCompanionTradeAccept") && lua.contains("WowCompanionTradeCancel"))
    }
}
