package com.jrees.wowcompanion

/**
 * TYPING ON OUR OWN KEYBOARD (feat/text-input, the user 2026-12-07: "when reopening the search bar, it should highlight the previously
 * searched stuff to erase it", "when searching or typing in general I cant touch to move/place the cursor in the text", "I want to
 * implement auto correct and suggestions as typing options as well"). The rules, pure Kotlin (TypingTest); [ChatKeyboard] draws them.
 *
 *  - [Caret]: where the next key goes in a box's text, and the selection the next key replaces (a reopened search box: all of it, as a
 *    browser's address bar). Every board has one, so every box typed with our keyboard edits mid-text.
 *  - The word the caret ends ([wordStart]), the SUGGESTIONS for it ([suggest]: about three, from the board's own words - the item
 *    names the app already knows in a search box -, the game's words, the words the player typed before and Android's spell checker)
 *    and AUTOCORRECT's pick for a finished word ([correction]: a word the spell checker calls a typo; fix/autocorrect-spaces: a MISSING
 *    SPACE put back first, [split], and the app's own list's fix, [TypingDict.nearest], when the checker has no answer).
 *  - What is never corrected nor learned ([guarded]): a slash command line, a link, an address, numbers, player names, a capitalised word
 *    inside a sentence (a name), shouting (LFM, WTS).
 * On-device only: nothing here asks the network or needs a permission.
 */
object Typing {

    /** the caret in a box's text: [at] where the next key goes, [anchor] the selection's other end (the same = no selection) */
    class Caret {
        var at = 0; private set
        var anchor = 0; private set
        private var known: String? = null
        val start: Int get() = minOf(at, anchor)
        val end: Int get() = maxOf(at, anchor)
        val hasSel: Boolean get() = at != anchor

        /** the box's text now: a text this caret did not see (voice, a chip, the add-on's value, a reopen) puts the caret at its end */
        fun sync(text: String) {
            if (text != known) { known = text; at = text.length; anchor = at }
            else { at = at.coerceIn(0, text.length); anchor = anchor.coerceIn(0, text.length) }
        }
        fun toEnd(text: String) { known = text; at = text.length; anchor = at }
        /** all of [text] selected (a reopened search box): the first key replaces it */
        fun selectAll(text: String) { known = text; anchor = 0; at = text.length }
        /** a finger at [i]: the caret there ([extend]: the selection grows to it) */
        fun place(text: String, i: Int, extend: Boolean = false) {
            known = text; at = i.coerceIn(0, text.length); if (!extend) anchor = at
        }
        /** after an edit: the box holds [text], the caret at [i], nothing selected */
        fun set(text: String, i: Int) { known = text; at = i.coerceIn(0, text.length); anchor = at }
        fun before(text: String): String = text.substring(0, start.coerceIn(0, text.length))
        fun after(text: String): String = text.substring(end.coerceIn(0, text.length))
    }

    fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '\''

    /** where the word that ends at [caret] starts ([caret] itself when the caret is not after a word) */
    fun wordStart(text: String, caret: Int): Int {
        var i = caret.coerceIn(0, text.length)
        while (i > 0 && isWordChar(text[i - 1])) i--
        // an apostrophe does not start a word ("'tis" is rare; a quote is not part of the word)
        while (i < caret && text[i] == '\'') i++
        return i
    }

    /** the word that ends at [caret] ("" none) */
    fun wordAt(text: String, caret: Int): String = text.substring(wordStart(text, caret), caret.coerceIn(0, text.length))

    /** a word the caret is IN the middle of: its letters go on after the caret (a suggestion is not offered there) */
    fun midWord(text: String, caret: Int): Boolean = caret in 0 until text.length && isWordChar(text[caret])

    /**
     * Never corrected, never learned: the whole line a slash command ("/w Name ...", "/2 ...": a command's words are the player's own),
     * a link (the game's "|H...|h" codes, a "[...]" item link), an address ("://", "www.", "x.com"), a word with digits, a name the app
     * knows ([names], lower case), a capitalised word that does not start the sentence (a name), and SHOUTING (LFM, WTS).
     */
    fun guarded(text: String, ws: Int, word: String, names: Set<String>): Boolean {
        if (word.isEmpty()) return true
        if (text.trimStart().startsWith("/")) return true
        if ('|' in text) return true
        // inside [ ... ] (an item link written out)
        if (text.substring(0, ws.coerceIn(0, text.length)).let { b -> b.count { it == '[' } > b.count { it == ']' } }) return true
        // the run of non-spaces the word is in: an address
        var a = ws.coerceIn(0, text.length); while (a > 0 && !text[a - 1].isWhitespace()) a--
        var b = (ws + word.length).coerceIn(0, text.length); while (b < text.length && !text[b].isWhitespace()) b++
        val token = text.substring(a, b).lowercase()
        if ("://" in token || token.startsWith("www.") || Regex("[a-z]\\.[a-z]{2,}").containsMatchIn(token.trimEnd('.', ',', '!', '?'))) return true
        if (word.any { it.isDigit() }) return true
        if (word.lowercase() in names) return true
        if (word.length >= 2 && word.all { !it.isLetter() || it.isUpperCase() }) return true
        // a capital letter on a word that does not start a sentence: a name (Thrall, Stormwind, ...)
        if (word[0].isUpperCase()) {
            val prev = text.substring(0, ws.coerceIn(0, text.length)).trimEnd()
            if (prev.isNotEmpty() && prev.last() !in ".!?") return true
        }
        return false
    }

    /** the edit distance (optimal string alignment: a swap of two letters counts one), case-insensitive */
    fun distance(a0: String, b0: String): Int {
        val a = a0.lowercase(); val b = b0.lowercase()
        if (a == b) return 0
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
            d[i][j] = v
        }
        return d[a.length][b.length]
    }

    /** [word] in the case the player typed: a typed capital first letter capitalises it; all lower typed keeps the word's own case */
    fun matchCase(typed: String, word: String): String =
        if (typed.isNotEmpty() && typed[0].isUpperCase() && word.isNotEmpty() && word[0].isLowerCase()) word[0].uppercaseChar() + word.substring(1)
        else word

    /** one suggestion: [text]; [phrase] = it replaces the whole box (an item name in a search box), else the word at the caret */
    data class Sugg(val text: String, val phrase: Boolean = false)

    /** the words of [lines] (game names, item names): letters and apostrophes, two letters or more */
    fun wordsOf(lines: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (l in lines) for (w in l.split(Regex("[^\\p{L}']+"))) { val t = w.trim('\''); if (t.length >= 2) out.add(t) }
        return out.toList()
    }

    /**
     * THE STRIP's words (at most [max]) for the box's [text] with the caret at [caret]:
     *  1. [phrases] (the board's whole-box picks: the item names a search box knows) that start with what is typed, then those holding
     *     every typed word - when the caret is at the end;
     *  2. the word at the caret completed: Android's spell checker's answers for it first when it called it a typo ([spell]), then
     *     [words] (the board's and the game's words, then the player's own, in that order) that start with it.
     * The typed word itself is never offered; nothing while the caret is inside a word; nothing on an empty box.
     */
    fun suggest(text: String, caret: Int, phrases: List<String>, words: List<String>, spell: List<String>, typo: Boolean, max: Int = 3,
                split: String? = null): List<Sugg> {
        val out = ArrayList<Sugg>()
        val seen = HashSet<String>()
        fun add(s: Sugg) { if (out.size < max && seen.add(s.text.lowercase())) out.add(s) }
        val c = caret.coerceIn(0, text.length)
        if (midWord(text, c)) return out
        // fix/autocorrect-spaces: the word at the caret with its missing space put back ("higuys" -> "hi guys") leads the strip
        if (!split.isNullOrBlank() && wordAt(text, c).isNotEmpty()) add(Sugg(split))
        val typed = text.trim()
        if (typed.isNotEmpty() && c >= text.trimEnd().length && phrases.isNotEmpty()) {
            val low = typed.lowercase()
            val parts = low.split(' ').filter { it.isNotEmpty() }
            val ok = phrases.filter { it.isNotBlank() && it.lowercase() != low }
            ok.filter { it.lowercase().startsWith(low) }.sortedBy { it.length }.forEach { add(Sugg(it, phrase = true)) }
            ok.filter { p -> val pl = p.lowercase(); parts.all { it in pl } }.sortedBy { it.length }.forEach { add(Sugg(it, phrase = true)) }
        }
        val w = wordAt(text, c)
        if (w.isEmpty()) return out
        val wl = w.lowercase()
        if (typo) spell.filter { it.isNotBlank() && it.lowercase() != wl && ' ' !in it }.forEach { add(Sugg(matchCase(w, it))) }
        words.filter { it.length > w.length && it.lowercase().startsWith(wl) }.forEach { add(Sugg(matchCase(w, it))) }
        return out
    }

    /**
     * AUTOCORRECT's pick for [word] on Space; null = leave it. Only a word Android's spell checker called a typo ([typo]) and never a
     * word the player or the game uses ([known], lower case). The pick: one of [local] (the game's and the player's words) one edit
     * away (two for a long word), else the spell checker's first answer when it is that close.
     */
    fun correction(word: String, typo: Boolean, spell: List<String>, local: List<String>, known: Set<String>): String? {
        if (!typo || word.length < 2 || word.lowercase() in known) return null
        val most = if (word.length >= 7) 2 else 1
        local.firstOrNull { it.length >= 2 && ' ' !in it && it.lowercase() != word.lowercase() && distance(word, it) <= most }
            ?.let { return matchCase(word, it) }
        val s = spell.firstOrNull { it.isNotBlank() && ' ' !in it } ?: return null
        return if (distance(word, s) <= most + 1 && s.lowercase() != word.lowercase()) matchCase(word, s) else null
    }

    /**
     * MISSING SPACES (fix/autocorrect-spaces; the user, 2026-12-08: "I put higuys expecting it to add a space for me and it didn't. Spaces
     * missing are like my biggest mistake"): [word] split into two or three words ("higuys" -> "hi guys", "thankyou" -> "thank you",
     * "whereareyou" -> "where are you"); null = leave it.
     *
     * [piece] gives a piece's rank (the list's place, lower = likelier; null = never a piece: [TypingDict.pieceRank]); the likeliest split
     * wins (the sum of the pieces' log ranks, a small cost a piece, more for a one-letter "a" / "i"). Never: a word [known] says is a word
     * (the list's, slang, the player's, a name, the game's words), a word under four letters, one with digits, an apostrophe or anything
     * but plain letters, or a capital past its first letter ("McDonald", "iPhone"). Two short pieces ("isit", "alot") must both be
     * everyday words. The pieces keep the typed word's first capital ("Thankyou" -> "Thank you").
     */
    fun split(word: String, piece: (String) -> Int?, known: (String) -> Boolean, maxParts: Int = 3): String? {
        if (word.length !in 4..24 || !word.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
        if (word.substring(1).any { it.isUpperCase() }) return null
        val w = word.lowercase()
        if (known(w)) return null
        val n = w.length
        val inf = Double.MAX_VALUE
        val best = Array(n + 1) { DoubleArray(maxParts + 1) { inf } }
        val back = Array(n + 1) { IntArray(maxParts + 1) { -1 } }
        val rank = HashMap<String, Int?>()
        fun r(p: String): Int? = rank.getOrPut(p) { piece(p) }
        best[0][0] = 0.0
        for (i in 1..n) for (j in 0 until i) {
            val pr = r(w.substring(j, i)) ?: continue
            val cost = kotlin.math.ln(pr + 30.0) + 0.5 + (if (i - j == 1) 2.0 else 0.0)
            for (k in 1..maxParts) {
                val b = best[j][k - 1]
                if (b == inf) continue
                if (b + cost < best[i][k]) { best[i][k] = b + cost; back[i][k] = j }
            }
        }
        var k = -1
        for (kk in 2..maxParts) if (best[n][kk] < inf && (k < 0 || best[n][kk] < best[n][k])) k = kk
        if (k < 0) return null
        val parts = ArrayList<String>()
        var i = n
        while (k > 0) { val j = back[i][k]; parts.add(w.substring(j, i)); i = j; k-- }
        parts.reverse()
        return matchCase(word, parts.joinToString(" "))
    }

    /** a character that ends a word for autocorrect (Space is the other; a full stop is not: "wowhead.com", "5.30") */
    fun endsWord(c: Char): Boolean = c == ',' || c == '!' || c == '?'

    /** [text] with [from, to) replaced by [rep], then one space unless [space] is off or one follows; the new caret (after it) */
    fun replace(text: String, from: Int, to: Int, rep: String, space: Boolean): Pair<String, Int> {
        val a = from.coerceIn(0, text.length); val b = to.coerceIn(a, text.length)
        val tail = text.substring(b)
        val gap = if (space && !tail.startsWith(" ")) " " else ""
        val t = text.substring(0, a) + rep + gap + tail
        return t to (a + rep.length + (if (space) 1 else 0)).coerceAtMost(t.length)
    }

    // ---- A ONE-LINE BOX's WORDS AROUND THE CARET (ChatKeyboard.drawField)

    /**
     * the part of [text] a box [maxW] wide shows with the caret at [at]: [first, second) of the text, an ellipsis ("…") before it when
     * first > 0 and after it when second < the text's length. The end of the text while the caret is in it (as before: typing goes on at
     * the end); else the caret's part, the caret near its right.
     */
    fun window(text: String, at: Int, maxW: Float, measure: (String) -> Float): Pair<Int, Int> {
        if (measure(text) <= maxW) return 0 to text.length
        val e = "…"
        fun fits(a: Int, b: Int) = measure((if (a > 0) e else "") + text.substring(a, b) + (if (b < text.length) e else "")) <= maxW
        val c = at.coerceIn(0, text.length)
        var s = text.length
        while (s > 0 && fits(s - 1, text.length)) s--
        if (c >= s) return s to text.length
        var a = c
        while (a > 0 && fits(a - 1, c)) a--
        var b = c
        while (b < text.length && fits(a, b + 1)) b++
        return a to b
    }

    /** the index in [shown] nearest a finger [x] from its left (the gap between two letters the finger is nearest) */
    fun offsetAt(shown: String, x: Float, measure: (String) -> Float): Int {
        if (x <= 0f) return 0
        var best = shown.length; var bestD = Float.MAX_VALUE
        for (i in 0..shown.length) {
            val d = kotlin.math.abs(measure(shown.substring(0, i)) - x)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    // ---- THE PLAYER'S OWN WORDS (learned from what was sent; never from a password board): kept on the device only

    /** the words of a sent line worth keeping: letters (and apostrophes), 2..24 long, not [guarded] */
    fun learnable(text: String, names: Set<String>): List<String> {
        if (text.trimStart().startsWith("/") || '|' in text) return emptyList()
        val out = ArrayList<String>()
        val re = Regex("[\\p{L}']+")
        for (m in re.findAll(text)) {
            val w = m.value.trim('\'')
            if (w.length !in 2..24) continue
            if (guarded(text, m.range.first, w, names)) continue
            out.add(w.lowercase())
        }
        return out
    }

    /** the kept words: "word:count,..." (most used first) */
    fun decode(s: String?): LinkedHashMap<String, Int> {
        val m = LinkedHashMap<String, Int>()
        if (s.isNullOrEmpty()) return m
        for (p in s.split(',')) {
            val i = p.lastIndexOf(':')
            if (i <= 0) continue
            val w = p.substring(0, i); val n = p.substring(i + 1).toIntOrNull() ?: continue
            if (w.isNotEmpty()) m[w] = n
        }
        return m
    }

    fun encode(m: Map<String, Int>): String = m.entries.joinToString(",") { "${it.key}:${it.value}" }

    /** [words] counted into [m]; the most used [MAX_LEARNED] kept, most used first */
    fun remember(m: Map<String, Int>, words: List<String>): LinkedHashMap<String, Int> {
        val n = HashMap(m)
        for (w in words) if (',' !in w && ':' !in w) n[w] = (n[w] ?: 0) + 1
        val out = LinkedHashMap<String, Int>()
        n.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(MAX_LEARNED).forEach { out[it.key] = it.value }
        return out
    }

    /** [m] with every count at most one (the words kept, in their order; fix/autocorrect-finger: [TypingWords]' one-time reset) */
    fun resetCounts(m: Map<String, Int>): LinkedHashMap<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for ((w, n) in m) out[w] = n.coerceAtMost(1)
        return out
    }

    const val MAX_LEARNED = 1500
}
