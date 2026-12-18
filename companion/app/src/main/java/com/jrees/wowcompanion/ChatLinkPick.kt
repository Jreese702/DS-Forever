package com.jrees.wowcompanion

/**
 * THE CHAT ROOM'S OWN LINK PICKER (the 712 follow-up, the user's pick 12-18: "Link button in the chat room": Link in Chat inside the chat
 * room itself, not only from quests and bags). The input screen's Link button (a finger, Select, or A on it while quick chat is up) opens
 * a small picker over the board: two tabs, Quests (the quest log's titles, in the log's order) and Items (the bags' items, then worn gear,
 * A to Z). Picking a row puts the same "[Exact Name]" token at the caret as the Quests / Bags rooms' Link in Chat ([ChatLinkToken]); at
 * Send Chat.lua swaps it for the game's own link (WC.chatLinkSwap), exactly as for 712. No new wire message, no add-on change: the names
 * come from the documents the app already has (the quests document, the bags document). Pure, so it is unit-tested.
 */
object ChatLinkPick {

    /** the add-on links at most this many tokens in one message (Chat.lua WC.chatLink.MAX) */
    const val MAX_LINKS = 5

    enum class Tab { QUESTS, ITEMS }

    /** a game name the picker can offer: not a stand-in (a name still loading starts with a control byte), and typable as a token */
    private fun usable(n: String): Boolean = n.isNotEmpty() && n[0].code > 3 && ChatLinkToken.token(n) != null

    /** the quest log's titles as rows: trimmed, typable, each once, in the log's order; null = no quests document yet */
    fun questRows(titles: List<String>?): List<String>? =
        titles?.map { it.trim() }?.filter { usable(it) }?.distinct()

    /** the bags' item names (then worn gear's) as rows: trimmed, typable, each once, A to Z; null = no bags document yet */
    fun itemRows(names: List<String>?): List<String>? =
        names?.map { it.trim() }?.filter { usable(it) }?.distinct()?.sortedWith(String.CASE_INSENSITIVE_ORDER)

    /** the quests document's list (QuestsView's) -> the game's titles */
    fun questTitles(list: Iterable<org.json.JSONObject>): List<String> = list.map { it.optString("title") }

    /**
     * the bags document's items, then its worn gear (Bags.lua: a bag row's "name", a worn row's "item", both C_Item.GetItemNameByID) ->
     * the game's names; a worn slot with nothing in it (no id) has none
     */
    fun bagNames(items: Iterable<org.json.JSONObject>, worn: Iterable<org.json.JSONObject>): List<String> =
        items.map { it.optString("name") } + worn.filter { it.optInt("id", 0) > 0 }.map { it.optString("item") }

    /** what an empty tab says: no document yet (open the room once), or the room's own list is empty */
    fun emptyWords(tab: Tab, rows: List<String>?): String = when {
        tab == Tab.QUESTS && rows == null -> "No quests yet: open Quests once to fill this"
        tab == Tab.QUESTS -> "Your quest log is empty"
        rows == null -> "No items yet: open Bags once to fill this"
        else -> "Your bags are empty"
    }

    /** the result of putting a name in the composer */
    sealed class Put {
        /** the new text and the caret after the token and its space */
        data class Ok(val text: String, val caret: Int) : Put()
        /** refused, nothing changed: the words why (the room says them) */
        data class No(val why: String) : Put()
    }

    /**
     * "[name]" into [text] at [caret], the same rules as 712's Link in Chat ([ChatLinkToken.insert]): refused when the name cannot be
     * typed, when the message already holds [MAX_LINKS] links, or when it would be over the add-on's limit.
     */
    fun put(text: String, caret: Int, name: String): Put {
        val tok = ChatLinkToken.token(name) ?: return Put.No("This name can't be typed in chat")
        if (ChatLinkToken.count(text) >= MAX_LINKS) return Put.No("Up to 5 links in one message")
        val (t, at) = ChatLinkToken.insert(text, caret, tok) ?: return Put.No("No room for the link in this message")
        return Put.Ok(t, at)
    }

    /** what the room is to do after a press on the open picker */
    sealed class Act {
        object Glow : Act() { override fun toString() = "Glow" }
        /** row [row] of [tab] picked: its token into the composer (the picker closes) */
        data class Pick(val tab: Tab, val row: Int) : Act()
        /** B / Y / Select: the picker closes, nothing inserted */
        object Close : Act() { override fun toString() = "Close" }
    }

    /**
     * THE PICKER'S CURSOR. Up / down walk the tab's rows (no wrap), left / right and LB / RB change the tab, A picks, B / Y / Select close
     * it. [top] is the first row shown: the cursor's row always stays among the [visible] rows shown.
     */
    class Cursor {
        var tab = Tab.QUESTS; private set
        var row = 0; private set
        var top = 0; private set

        /** opening: on the tab used last, at its first row; an empty tab gives way to the other when that one has rows */
        fun open(quests: Int, items: Int) {
            if (count(tab, quests, items) == 0 && count(other(tab), quests, items) > 0) tab = other(tab)
            row = 0; top = 0
        }

        fun press(key: String, quests: Int, items: Int, visible: Int): Act {
            val n = count(tab, quests, items)
            return when (key) {
                "PADDUP" -> { row = maxOf(0, row - 1); keep(visible); Act.Glow }
                "PADDDOWN" -> { row = minOf(maxOf(0, n - 1), row + 1); keep(visible); Act.Glow }
                "PADDLEFT", "PADDRIGHT", "PADLSHOULDER", "PADRSHOULDER" -> { tab(other(tab)); Act.Glow }
                "PAD1" -> if (n > 0) Act.Pick(tab, row.coerceIn(0, n - 1)) else Act.Glow
                "PAD2", "PAD4", "PADBACK" -> Act.Close
                else -> Act.Glow
            }
        }

        /** a finger on a tab */
        fun tab(t: Tab) { if (t != tab) { tab = t; row = 0; top = 0 } }

        /** a finger on row [r] (shown): the cursor there */
        fun touch(r: Int, n: Int) { if (r in 0 until n) row = r }

        /** a finger dragging the list by [rows] rows (positive = further down the list) */
        fun scroll(rows: Int, n: Int, visible: Int) {
            top = (top + rows).coerceIn(0, maxOf(0, n - visible))
            row = row.coerceIn(top, maxOf(top, minOf(n - 1, top + visible - 1)))
        }

        /** the lists changed under the open picker: the cursor stays inside them */
        fun settle(quests: Int, items: Int, visible: Int) {
            val n = count(tab, quests, items)
            row = row.coerceIn(0, maxOf(0, n - 1))
            top = top.coerceIn(0, maxOf(0, n - visible))
            keep(visible)
        }

        private fun keep(visible: Int) {
            val v = maxOf(1, visible)
            if (row < top) top = row
            if (row >= top + v) top = row - v + 1
        }

        private fun other(t: Tab) = if (t == Tab.QUESTS) Tab.ITEMS else Tab.QUESTS
        private fun count(t: Tab, quests: Int, items: Int) = if (t == Tab.QUESTS) quests else items
    }
}
