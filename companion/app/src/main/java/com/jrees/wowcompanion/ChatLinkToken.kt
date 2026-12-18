package com.jrees.wowcompanion

/**
 * Issue 712 (a player: link a quest or an item in chat, to ask General or Guild for help with an elite quest): the Quests room's
 * More > Link in Chat and the Bags room's Y > Link in Chat put a plain token "[Exact Name]" into the Chat composer. The app types it like
 * any other text (so the add-on's length + hash check is unchanged); at Send, Chat.lua swaps each token for the game's own link of that
 * name (WC.chatLinkSwap), never typed by a key. A token the add-on cannot match goes out as typed. Pure, so it is unit-tested.
 */
object ChatLinkToken {
    /** "[name]" for a game name chat can type, else null (blank, a bracket or bar in it, or a character the chat pad cannot type) */
    fun token(name: String): String? {
        val n = name.trim()
        if (n.isEmpty() || n.any { it == '[' || it == ']' || it == '|' }) return null
        if (ChatStream.carry(n, ChatStream.MAX) != n) return null
        return "[$n]"
    }

    /**
     * [token] into [text] at [caret] (clamped), a space before it when it would touch a word, and one after it (typing goes on after
     * it): (the new text, the caret after the token and its space). Null when the result is over [max] UTF-8 bytes (the add-on's limit).
     */
    fun insert(text: String, caret: Int, token: String, max: Int = ChatStream.MAX): Pair<String, Int>? {
        val at = caret.coerceIn(0, text.length)
        val before = text.substring(0, at)
        val after = text.substring(at)
        val pre = if (at > 0 && !before.last().isWhitespace()) " " else ""
        val post = if (after.isEmpty() || !after.first().isWhitespace()) " " else ""
        val out = before + pre + token + post + after
        if (ChatStream.bytes(out) > max) return null
        return out to (before.length + pre.length + token.length + post.length)
    }

    private val TOKEN = Regex("\\[[^\\[\\]|]+]")

    /** how many tokens [text] holds (the add-on links at most 5 and checks the real length) */
    fun count(text: String): Int = TOKEN.findAll(text).count()
}
