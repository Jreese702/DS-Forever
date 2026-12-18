package com.jrees.wowcompanion

import com.jrees.wowcompanion.ChatLinkPick.Act
import com.jrees.wowcompanion.ChatLinkPick.Put
import com.jrees.wowcompanion.ChatLinkPick.Tab
import com.jrees.wowcompanion.ChatPad.Board
import com.jrees.wowcompanion.ChatPad.Focus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The 712 follow-up (the user's pick 12-18: "Link button in the chat room"): the Chat room's own Link button opens a picker of the
 * player's quests and items; a pick puts the same "[Exact Name]" token at the caret as 712's Link in Chat ([ChatLinkPick],
 * [ChatLinkToken]). Names are invented.
 */
class ChatLinkPickTest {
    private val root = listOf(File(".."), File(".")).first { File(it, "companion/app/src/main").isDirectory }
    private fun kt(name: String) = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/$name").readText()
    private fun i18n(lang: String) = JSONObject(File(root, "companion/app/src/main/assets/companion/i18n/$lang.json").readText()).getJSONObject("plain")

    // ---------------------------------------------------------------- the lists

    @Test fun questRowsKeepTheLogsOrderEachOnce() {
        assertEquals(listOf("Quest B", "Quest A", "Épée perdue"),
            ChatLinkPick.questRows(listOf("Quest B", " Quest A ", "Quest B", "", "Épée perdue")))
    }

    @Test fun namesChatCannotTypeOrStillLoadingAreLeftOut() {
        assertEquals(listOf("Linen Cloth"),
            ChatLinkPick.itemRows(listOf("Linen Cloth", "A [B]", "A|B", "Star 😀", "\u0001", "   ")))
    }

    @Test fun itemRowsAreAToZEachOnce() {
        assertEquals(listOf("apple", "Linen Cloth", "Mana Potion"),
            ChatLinkPick.itemRows(listOf("Mana Potion", "Linen Cloth", "apple", "Linen Cloth")))
    }

    @Test fun noDocumentYetIsNullNotEmpty() {
        assertNull(ChatLinkPick.questRows(null))
        assertNull(ChatLinkPick.itemRows(null))
        assertEquals(emptyList<String>(), ChatLinkPick.questRows(emptyList()))
    }

    @Test fun anEmptyTabSaysWhy() {
        assertEquals("No quests yet: open Quests once to fill this", ChatLinkPick.emptyWords(Tab.QUESTS, null))
        assertEquals("No items yet: open Bags once to fill this", ChatLinkPick.emptyWords(Tab.ITEMS, null))
        assertEquals("Your quest log is empty", ChatLinkPick.emptyWords(Tab.QUESTS, emptyList()))
        assertEquals("Your bags are empty", ChatLinkPick.emptyWords(Tab.ITEMS, emptyList()))
    }

    @Test fun theDocumentsNamesAreRead() {
        assertEquals(listOf("Quest A", "Quest B"),
            ChatLinkPick.questTitles(listOf(JSONObject().put("id", 1).put("title", "Quest A"), JSONObject().put("id", 2).put("title", "Quest B"))))
        val bag = listOf(JSONObject().put("bag", 0).put("slot", 1).put("id", 2589).put("name", "Linen Cloth"),
            JSONObject().put("bag", 0).put("slot", 2).put("id", 7).put("pending", true))           // a name still loading: none
        val worn = listOf(JSONObject().put("slot", 1).put("name", "Head").put("id", 100).put("item", "Iron Helm"),
            JSONObject().put("slot", 2).put("name", "Neck"))                                          // nothing worn there
        val names = ChatLinkPick.bagNames(bag, worn)
        assertEquals(listOf("Linen Cloth", "", "Iron Helm"), names)
        // a worn row's "name" is its SLOT's word, never offered
        assertEquals(listOf("Iron Helm", "Linen Cloth"), ChatLinkPick.itemRows(names))
    }

    // ---------------------------------------------------------------- putting it in

    @Test fun aPickGoesInAtTheCaretAs712Does() {
        assertEquals(Put.Ok("need help with [Quest A] ", 25), ChatLinkPick.put("need help with", 14, "Quest A"))
        assertEquals(Put.Ok("lf [Quest A] help", 12), ChatLinkPick.put("lf help", 2, "Quest A"))
        val (t, at) = ChatLinkToken.insert("lf help", 2, "[Quest A]")!!
        assertEquals(Put.Ok(t, at), ChatLinkPick.put("lf help", 2, "Quest A"))
    }

    @Test fun noCountCapTheAddOnLinksWhatItCanResolve() {
        // review fix: Chat.lua links the first 5 tokens it can RESOLVE and sends the rest as typed; hand-typed brackets are not links,
        // so the app never refuses a pick for the number of [..] groups (712's Quests / Bags Link in Chat included)
        val five = "LFG [Deadmines] [heal] [A] [B] [C] "
        assertTrue(ChatLinkPick.put(five, five.length, "F") is Put.Ok)
        val six = "[A] [B] [C] [D] [E] [F] "
        assertTrue(ChatLinkPick.put(six, six.length, "G") is Put.Ok)
    }

    @Test fun refusalsSayWhy() {
        assertEquals(Put.No("This name can't be typed in chat"), ChatLinkPick.put("", 0, "A]"))
        val long = "x".repeat(250)
        assertEquals(Put.No("No room for the link in this message"), ChatLinkPick.put(long, long.length, "Quest A"))
    }

    // ---------------------------------------------------------------- the picker's cursor

    @Test fun opensOnATabThatHasRows() {
        val c = ChatLinkPick.Cursor()
        c.open(quests = 0, items = 3)
        assertEquals(Tab.ITEMS, c.tab)
        c.open(quests = 2, items = 3)
        assertEquals("the tab used last", Tab.ITEMS, c.tab)
        c.open(quests = 2, items = 0)
        assertEquals(Tab.QUESTS, c.tab)
        c.open(quests = 0, items = 0)
        assertEquals("both empty: stays (and says why)", Tab.QUESTS, c.tab)
    }

    @Test fun upDownWalkTheRowsAndAPicks() {
        val c = ChatLinkPick.Cursor()
        c.open(3, 5)
        assertEquals(Act.Glow, c.press("PADDUP", 3, 5, 4))
        assertEquals(0, c.row)
        repeat(5) { c.press("PADDDOWN", 3, 5, 4) }
        assertEquals("stops at the end", 2, c.row)
        assertEquals(Act.Pick(Tab.QUESTS, 2), c.press("PAD1", 3, 5, 4))
    }

    @Test fun leftRightAndTheShouldersChangeTheTab() {
        val c = ChatLinkPick.Cursor()
        c.open(3, 5)
        c.press("PADDDOWN", 3, 5, 4)
        c.press("PADDRIGHT", 3, 5, 4)
        assertEquals(Tab.ITEMS, c.tab)
        assertEquals("a new tab starts at its top", 0, c.row)
        c.press("PADLSHOULDER", 3, 5, 4)
        assertEquals(Tab.QUESTS, c.tab)
        c.press("PADRSHOULDER", 3, 5, 4); c.press("PADDLEFT", 3, 5, 4)
        assertEquals(Tab.QUESTS, c.tab)
    }

    @Test fun aOnAnEmptyTabDoesNothing() {
        val c = ChatLinkPick.Cursor()
        c.open(0, 0)
        assertEquals(Act.Glow, c.press("PAD1", 0, 0, 4))
    }

    @Test fun bYAndSelectCloseWithoutInserting() {
        for (k in listOf("PAD2", "PAD4", "PADBACK")) {
            val c = ChatLinkPick.Cursor()
            c.open(3, 5)
            assertEquals(k, Act.Close, c.press(k, 3, 5, 4))
        }
    }

    @Test fun theCursorStaysInView() {
        val c = ChatLinkPick.Cursor()
        c.open(0, 20)
        repeat(6) { c.press("PADDDOWN", 0, 20, 4) }
        assertEquals(6, c.row)
        assertEquals("rows 3..6 shown", 3, c.top)
        repeat(5) { c.press("PADDUP", 0, 20, 4) }
        assertEquals(1, c.row); assertEquals(1, c.top)
        // a finger drags the list: the cursor is pulled along inside the shown rows
        c.scroll(10, 20, 4)
        assertEquals(11, c.top); assertEquals(11, c.row)
        c.scroll(100, 20, 4)
        assertEquals("never past the end", 16, c.top)
        // the list shrank under the open picker
        c.settle(0, 5, 4)
        assertEquals(4, c.row); assertEquals(1, c.top)
    }

    // ---------------------------------------------------------------- the bar's Link button (ChatPad)

    private fun scene(board: Board, linkBtn: Boolean = board != Board.NONE, filter: Boolean = true) =
        ChatPad.Scene(lines = 4, board = board, linkBtn = linkBtn, filter = filter)

    @Test fun selectOpensLinkOnTheInputScreen() {
        val p = ChatPad()
        for (b in listOf(Board.KEYS, Board.QUICK)) {
            p.show(scene(b))
            assertEquals(listOf<ChatPad.Act>(ChatPad.Act.LinkOpen), p.press("PADBACK", scene(b)))
        }
    }

    @Test fun selectOnTheLogScreenIsStillTheChecklist() {
        val p = ChatPad()
        p.show(scene(Board.NONE))
        assertEquals(listOf<ChatPad.Act>(ChatPad.Act.Menu(true)), p.press("PADBACK", scene(Board.NONE)))
    }

    @Test fun besideQuickChatLinkIsAStopRightOfSend() {
        val p = ChatPad()
        val s = scene(Board.QUICK)
        p.show(s)
        p.focus = Focus.Field
        p.press("PADDRIGHT", s)
        assertEquals(Focus.Send, p.focus)
        p.press("PADDRIGHT", s)
        assertEquals(Focus.LinkBtn, p.focus)
        assertEquals(listOf<ChatPad.Act>(ChatPad.Act.LinkOpen), p.press("PAD1", s))
        p.press("PADDLEFT", s)
        assertEquals(Focus.Send, p.focus)
        p.press("PADDRIGHT", s); p.press("PADDDOWN", s)
        assertTrue("down goes back to the tiles", p.focus is Focus.Quick)
    }

    @Test fun withoutTheButtonSendStaysTheEnd() {
        val p = ChatPad()
        val s = scene(Board.QUICK, linkBtn = false)
        p.show(s)
        p.focus = Focus.Send
        p.press("PADDRIGHT", s)
        assertEquals(Focus.Send, p.focus)
        p.focus = Focus.LinkBtn
        p.settle(scene(Board.KEYS))
        assertEquals("under the keyboard Link is no stop", Focus.Field, p.focus)
    }

    // ---------------------------------------------------------------- the wiring (source pins)

    @Test fun theRoomUsesThe712Rules() {
        val v = kt("ChatView.kt")
        val ins = v.substring(v.indexOf("fun insertLink(name: String)"), v.indexOf("private fun linkRows("))
        assertTrue(ins.contains("ChatLinkPick.put(typed, keyboard.caret.at, name)"))
        // Select gets past the keyboard to the Link button; the open picker has every button
        assertTrue(v.contains("if (linkOpen) { linkPress(k); return }"))
        assertTrue(v.contains("val linkKey = k == \"PADBACK\" && board == Board.KEYS && !keyboard.voiceShown"))
        assertTrue(v.contains("ChatPad.Act.LinkOpen -> setLinkPick(true)"))
        assertTrue(v.contains("fun bLeadsHome(): Boolean = !linkOpen && pad.leadsHome(scene())"))
    }

    @Test fun aPickIsFromTheRowsDrawnNotAFreshList() {
        // review fix: the open picker keeps the rows it opened with; a press picks by index from those, never a re-read document
        val v = kt("ChatView.kt")
        assertTrue(v.contains("private fun linkRows(tab: ChatLinkPick.Tab): List<String>? = linkSnap[tab]"))
        val open = v.substring(v.indexOf("private fun setLinkPick(open: Boolean)"), v.indexOf("private fun linkPress(k: String)"))
        assertTrue(open.contains("linkSnapAll()"))
        // only a tab with no rows yet reads its document again, as it draws
        assertTrue(v.contains("if (linkSnap[t].isNullOrEmpty()) linkSnap[t] = linkRowsNow(t)"))
        val pick = v.substring(v.indexOf("private fun linkPicked("), v.indexOf("fun openFilters()"))
        assertFalse(pick.contains("linkRowsNow"))
    }

    @Test fun aRefusalShowsInThePicker() {
        // review fix: with the picker open the log is hidden, so the refusal's words sit at the foot of the picker's frame
        val v = kt("ChatView.kt")
        val n = v.substring(v.indexOf("private fun drawNotice(c: Canvas)"))
        assertTrue(n.contains("val log = if (linkOpen) linkBox ?: logRect() else logRect()"))
        assertTrue(v.indexOf("drawLinkPick(canvas)") < v.indexOf("drawNotice(canvas)"))
    }

    @Test fun theHostFeedsTheDocumentsItHas() {
        val h = kt("CompanionHost.kt")
        assertTrue(h.contains("chatView.linkQuests = { questsView.linkTitles() }"))
        assertTrue(h.contains("chatView.linkItems = { bagsView.linkNames() }"))
    }

    @Test fun newWordsAreTranslated() {
        val words = listOf("Link", "No quests yet: open Quests once to fill this",
            "No items yet: open Bags once to fill this", "Your quest log is empty", "Your bags are empty", "Quests", "Items", "Close")
        for (lang in listOf("es", "fr")) {
            val j = i18n(lang)
            for (w in words) assertTrue("$lang: $w", j.optString(w).isNotBlank())
        }
    }
}
