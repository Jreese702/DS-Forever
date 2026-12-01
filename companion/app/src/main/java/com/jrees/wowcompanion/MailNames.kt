package com.jrees.wowcompanion

import org.json.JSONArray
import java.text.Normalizer
import java.util.Locale

/**
 * SEND MAIL'S TO SUGGESTIONS (issue 606's feature, the owner's pick 2026-12-01: "To suggestions: friends, guild and recent mail names as
 * tappable chips"). While the To box is typed the add-on (Interact i178) sends its names (doc.mail.send.names: { n, s }, s = "r" a recent
 * mail name - sent this session or an answerable sender in the inbox -, "f" a friend, "g" the guild; already in that order, online
 * first). The app keeps the names a letter went to per character ([remember], SharedPreferences "interact" on the device only: never
 * logged, never in a report) and puts them first. [filter] picks the chips for what is typed: a name starting with it, case and accents
 * aside ("zoe" finds "Zoë"); a name the box cannot carry (ChatStream's cells) is never offered.
 *
 * Pure (org.json, java.text): dsforever's MailNamesTest runs it.
 */
object MailNames {
    data class Name(val n: String, val src: Char)

    /** chips shown at most */
    const val SHOWN = 6
    /** recent names kept per character */
    const val KEEP = 10
    /** the To box's limit (Interact's MAIL.FIELD.to, UTF-8 bytes) */
    const val TO_MAX = 48

    /** the add-on's list (doc.mail.send.names), in its order; unknown entries dropped */
    fun parse(a: JSONArray?): List<Name> {
        if (a == null) return emptyList()
        val out = ArrayList<Name>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val n = o.optString("n").trim()
            if (n.isEmpty()) continue
            out += Name(n, o.optString("s", "r").firstOrNull() ?: 'r')
        }
        return out
    }

    /** the stored recent names first (newest first), then the add-on's, each name once (any case) */
    fun merge(stored: List<String>, addon: List<Name>): List<Name> {
        val seen = HashSet<String>()
        val out = ArrayList<Name>()
        for (n in stored) if (n.isNotBlank() && seen.add(key(n))) out += Name(n, 'r')
        for (e in addon) if (seen.add(key(e.n))) out += e
        return out
    }

    /** the chips for [typed]: names that start with it (case and accents aside), never the name typed itself, at most [max] */
    fun filter(all: List<Name>, typed: String, max: Int = SHOWN): List<Name> {
        val t = fold(typed.trim())
        return all.asSequence()
            .filter { ChatStream.carry(it.n, TO_MAX) == it.n }
            .filter { t.isEmpty() || fold(it.n).startsWith(t) }
            .filter { key(it.n) != key(typed) }
            .take(max).toList()
    }

    /** [stored] with [name] first (once, any case), at most [KEEP] */
    fun remember(stored: List<String>, name: String): List<String> {
        val n = name.trim()
        if (n.isEmpty()) return stored
        return (listOf(n) + stored.filter { key(it) != key(n) }).take(KEEP)
    }

    /** the stored list's preference key for character [ck] ("Name-Realm"), or null (no key known: nothing kept) */
    fun prefKey(ck: String?): String? = ck?.takeIf { CharKey.isKey(it) }?.let { "mailRecent.$it" }

    fun encode(l: List<String>): String = l.joinToString("\n")
    fun decode(s: String?): List<String> = s?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    private fun key(n: String) = n.trim().lowercase(Locale.ROOT)

    /** lower case without accents ("Zoë" -> "zoe"; ß -> ss, æ -> ae, ø -> o, as Voice.fold) */
    fun fold(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) when (ch) {
            'ß' -> sb.append("ss"); 'æ', 'Æ' -> sb.append("ae"); 'œ', 'Œ' -> sb.append("oe"); 'ø', 'Ø' -> sb.append('o')
            else -> for (d in Normalizer.normalize(ch.toString(), Normalizer.Form.NFD))
                if (Character.getType(d) != Character.NON_SPACING_MARK.toInt()) sb.append(d)
        }
        return sb.toString().lowercase(Locale.ROOT)
    }
}
