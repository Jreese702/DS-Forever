package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * issue 712 (link a quest or an item in chat): the Quests room's More > Link in Chat and the Bags room's Y > Link in Chat put a plain
 * "[Exact Name]" token into the Chat composer ([ChatLinkToken]); Chat.lua swaps it for the game's link at Send. Names are invented.
 */
class ChatLinkToken712Test {
    private val root = listOf(File(".."), File(".")).first { File(it, "companion/app/src/main").isDirectory }
    private fun kt(name: String) = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/$name").readText()
    private fun lua(name: String) = File(root, "companion/app/src/main/assets/companion/addons/WowCompanion/$name").readText()

    // ---------------------------------------------------------------- the token

    @Test fun aTypableNameIsItsToken() {
        assertEquals("[Quest A]", ChatLinkToken.token("Quest A"))
        assertEquals("[Linen Cloth]", ChatLinkToken.token("  Linen Cloth "))
        assertEquals("[Épée de cuivre]", ChatLinkToken.token("Épée de cuivre"))      // accented letters are typable
    }

    @Test fun aNameChatCannotTypeHasNoToken() {
        assertNull(ChatLinkToken.token(""))
        assertNull(ChatLinkToken.token("   "))
        assertNull(ChatLinkToken.token("A [B]"))
        assertNull(ChatLinkToken.token("A]"))
        assertNull(ChatLinkToken.token("A|B"))
        assertNull(ChatLinkToken.token("Star 😀"))                     // an emoji: no cell for it
    }

    // ---------------------------------------------------------------- inserting it

    @Test fun intoAnEmptyComposer() {
        assertEquals("[Quest A] " to 10, ChatLinkToken.insert("", 0, "[Quest A]"))
    }

    @Test fun atTheEndAfterWords() {
        val (t, at) = ChatLinkToken.insert("need help with", 14, "[Quest A]")!!
        assertEquals("need help with [Quest A] ", t)
        assertEquals(t.length, at)
    }

    @Test fun afterASpaceNoSecondSpace() {
        assertEquals("help [Quest A] " to 15, ChatLinkToken.insert("help ", 5, "[Quest A]"))
    }

    @Test fun inTheMiddle() {
        val (t, at) = ChatLinkToken.insert("lf help", 2, "[Quest A]")!!
        assertEquals("lf [Quest A] help", t)
        assertEquals("lf [Quest A]".length, at)
        val (t2, at2) = ChatLinkToken.insert("lfhelp", 2, "[Quest A]")!!
        assertEquals("lf [Quest A] help", t2)
        assertEquals("lf [Quest A] ".length, at2)
    }

    @Test fun atTheStart() {
        assertEquals("[Quest A] anyone" to 10, ChatLinkToken.insert("anyone", 0, "[Quest A]"))
    }

    @Test fun aCaretPastTheEndIsClamped() {
        assertEquals("hi [Quest A] " to 13, ChatLinkToken.insert("hi", 99, "[Quest A]"))
    }

    @Test fun overTheLimitIsRefused() {
        val long = "x".repeat(245)
        assertNull(ChatLinkToken.insert(long, long.length, "[Quest A]"))
        // UTF-8 bytes count, not characters
        val accents = "é".repeat(122)                          // 244 bytes (122 characters)
        assertNull(ChatLinkToken.insert(accents, accents.length, "[Quest AB]"))
        assertTrue(ChatLinkToken.insert("x".repeat(200), 200, "[Quest A]") != null)
    }

    @Test fun tokensAreCounted() {
        assertEquals(0, ChatLinkToken.count("no links"))
        assertEquals(2, ChatLinkToken.count("[Quest A] and [Linen Cloth]"))
        assertEquals(0, ChatLinkToken.count("[] [a|b]"))
    }

    // ---------------------------------------------------------------- the wiring (source pins)

    @Test fun questsMoreHasLinkInChatWithTheRawTitle() {
        val q = kt("QuestsView.kt")
        assertTrue(q.contains("MoreItem(\"link\", \"Link in Chat\""))
        assertTrue(q.contains("\"link\" -> { onLinkPicked?.invoke(q.optString(\"title\")); return }"))
    }

    @Test fun bagsMenuWordsFollowTheAddonsMenuOrder() {
        val m = Regex("local MENU = \\{([^}]*)\\}").find(lua("Bags.lua"))!!.groupValues[1]
        val names = Regex("\"(\\w+)\"").findAll(m).map { it.groupValues[1] }.toList()
        assertEquals(listOf("split", "bind", "compare", "link", "destroy"), names)
        // the app's rows (BagsView's private DragLayer), in the same order, and the touch prefix column the add-on reads
        val b = kt("BagsView.kt")
        val words = b.substring(b.indexOf("val MENU_WORDS = linkedMapOf("), b.indexOf("val MENU_TAP"))
        assertEquals(names, Regex("\"(\\w+)\" to \"").findAll(words).map { it.groupValues[1] }.toList())
        assertTrue(words.contains("\"link\" to \"Link in Chat\""))
        assertTrue(b.contains("\"link\" to LINK_TAP"))
        val col = Regex("const val LINK_COL = (\\d+)").find(b)!!.groupValues[1]
        assertTrue(lua("Bags.lua").contains("LINK_COL = $col,"))
    }

    @Test fun bothRoomsOpenChatWithTheToken() {
        val h = kt("CompanionHost.kt")
        assertTrue(h.contains("bagsView.onLinkPicked = { n -> ui.post { showChatRoom(); chatView.insertLink(n) } }"))
        assertTrue(h.contains("questsView.onLinkPicked = { n -> ui.post { showChatRoom(); chatView.insertLink(n) } }"))
        assertTrue(kt("BagsView.kt").contains("if (a.optString(\"k\") == \"link\")"))
    }

    @Test fun chatSwapsAfterTheEscapeAtSendOnly() {
        val c = lua("Chat.lua")
        val send = c.substring(c.indexOf("local function sendLine(text, kind)"), c.indexOf("\nend\n", c.indexOf("local function sendLine(")))
        val esc = send.indexOf("text:gsub(\"|\", \"||\")")
        val swap = send.indexOf("WC.chatLinkSwap(out)")
        assertTrue(esc >= 0 && swap > esc)
        assertTrue(send.contains("\"too long with the links\""))
    }
}
