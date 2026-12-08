package com.jrees.wowcompanion

import android.content.Context
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager

/**
 * WHERE THE KEYBOARD'S SUGGESTIONS COME FROM (feat/text-input; the rules are [Typing]'s). On the device only - no permission, no network:
 *  - the GAME's words the app already has ([game]: the names in chat, the bags' item names; the host fills it, as Voice's hints) and the
 *    names that are never corrected ([names]);
 *  - the item names this session's auction house showed ([seenItems], memory only: the search box's best picks);
 *  - the PLAYER's own words: learned from what was sent ([learn]), kept in this app's own preferences, never logged; a password board
 *    never learns;
 *  - ANDROID's spell checker (TextServicesManager / SpellCheckerSession: the device's own, no permission), asked word by word as it is
 *    typed ([ask]); its answers kept by word ([verdict]). A device without one: suggestions from the rest, and no autocorrect.
 */
object TypingWords {
    /** the game's words now (chat names, bag item names ...); the host's */
    @Volatile var game: () -> List<String> = { emptyList() }
    /** the player names the app knows (never corrected; lower case is compared) */
    @Volatile var names: () -> List<String> = { emptyList() }

    // ---- the auction house's item names, this session
    private val seen = LinkedHashSet<String>()
    @Synchronized fun sawItems(n: List<String>) {
        for (s in n) { val t = s.trim(); if (t.length in 2..64 && !t.startsWith("Loading")) { seen.remove(t); seen.add(t) } }
        while (seen.size > MAX_SEEN) seen.remove(seen.first())
    }
    @Synchronized fun seenItems(): List<String> = seen.toList().asReversed()

    // ---- the player's own words
    private var learned: LinkedHashMap<String, Int>? = null
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @Synchronized fun learnedWords(c: Context): List<String> {
        val m = learned ?: load(c).also { learned = it }
        return m.keys.toList()
    }
    /**
     * the kept words from the app's preferences. ONCE (fix/autocorrect-finger): words counted before [LEARNED_V] (1609 counted every sent
     * word, typos too, and 1610's first sends of an uncorrected "higuys" with them) go back to one send each, so none is KNOWN from
     * those counts and a typo sent before is corrected again; they are still offered on the strip. Sent twice more, or kept, they are the
     * player's again.
     */
    private fun load(c: Context): LinkedHashMap<String, Int> {
        val p = runCatching { prefs(c) }.getOrNull() ?: return LinkedHashMap()
        val m = Typing.decode(runCatching { p.getString(KEY, null) }.getOrNull())
        if (runCatching { p.getInt(KEY_V, 0) }.getOrDefault(0) >= LEARNED_V) return m
        val out = Typing.resetCounts(m)
        runCatching { p.edit().putString(KEY, Typing.encode(out)).putInt(KEY_V, LEARNED_V).apply() }
        return out
    }
    /**
     * the player's words that count as KNOWN (never corrected, never split; fix/autocorrect-spaces): sent twice or more, or kept against
     * autocorrect ([keep]). One send is not enough: 1609 learned every sent word at once, so a typo sent once ("higuys") was never fixed
     * again.
     */
    @Synchronized fun knownLearned(c: Context): Set<String> {
        learnedWords(c)
        return (learned ?: return emptySet()).filterValues { it >= KNOWN_AT }.keys
    }
    /** a line was sent: its words counted (the caller says it is not a password board) */
    @Synchronized fun learn(c: Context, text: String) {
        val w = Typing.learnable(text, nameSet())
        if (w.isEmpty()) return
        learnedWords(c)
        val m = Typing.remember(learned ?: LinkedHashMap(), w)
        learned = m
        runCatching { prefs(c).edit().putString(KEY, Typing.encode(m)).apply() }
    }
    /** a word the player kept against autocorrect (Back right after it): it is theirs now (known at once: [KNOWN_AT]) */
    fun keep(c: Context, word: String) { if (word.length in 2..24) learnSilently(c, word.lowercase()) }
    @Synchronized private fun learnSilently(c: Context, w: String) {
        learnedWords(c)
        val have = learned?.get(w) ?: 0
        val m = Typing.remember(learned ?: LinkedHashMap(), List((KNOWN_AT - have).coerceAtLeast(1)) { w })
        learned = m
        runCatching { prefs(c).edit().putString(KEY, Typing.encode(m)).apply() }
    }
    /** Reset settings (the player's words go too) */
    @Synchronized fun forget(c: Context) { learned = LinkedHashMap(); runCatching { prefs(c).edit().remove(KEY).putInt(KEY_V, LEARNED_V).apply() } }

    fun nameSet(): Set<String> = runCatching { names() }.getOrDefault(emptyList()).mapTo(HashSet()) { it.trim().lowercase() }

    // ---- Android's spell checker
    /**
     * its answer for a word: [typo] = it looks like a typo; [sugg] = its suggestions; [known] = it is IN ITS DICTIONARY (a real word: never
     * split nor corrected). fix/autocorrect-finger: NOT a typo is not the same as a word. A checker that cannot tell (no dictionary for the
     * language, still loading, a sentence checker's empty place-holder) answers with neither flag; 1610 took that as "a word" and so never
     * split nor corrected anything on such a device ("higuys" stayed "higuys").
     */
    data class Verdict(val typo: Boolean, val sugg: List<String>, val known: Boolean = !typo)
    private val verdicts = object : LinkedHashMap<String, Verdict>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Verdict>?) = size > 400
    }
    private var session: SpellCheckerSession? = null
    private var sessionTried = false
    /** the words asked and not answered yet, by their request's sequence number */
    private val asking = HashMap<Int, String>()
    private var seq = 0
    /** an answer came: the boards redraw (their strip) */
    @Volatile var onAnswer: () -> Unit = {}
    /** the tests' own spell checker (null = Android's) */
    @Volatile var probe: ((String) -> Verdict?)? = null

    @Synchronized fun verdict(word: String): Verdict? = probe?.invoke(word) ?: verdicts[word.lowercase()]

    /** a question about [word] went to the spell checker in the last [WAIT_MS] and its answer has not come (a strip redraws for it) */
    @Synchronized fun waiting(word: String): Boolean {
        val k = word.lowercase()
        val n = asking.entries.firstOrNull { it.value == k }?.key ?: return false
        return android.os.SystemClock.uptimeMillis() - (askedAt[n] ?: 0L) < WAIT_MS
    }
    private val askedAt = HashMap<Int, Long>()

    /** ask the device's spell checker about [word] (once; its answer comes later, [onAnswer]) */
    fun ask(c: Context, word: String) {
        if (probe != null || word.length < 2 || word.any { it.isDigit() }) return
        val key = word.lowercase()
        val n: Int
        synchronized(this) {
            if (verdicts.containsKey(key) || key in asking.values) return
            if (asking.size > 8) asking.clear()                  // answers that never came: asked again later
            n = ++seq; asking[n] = key; askedAt[n] = android.os.SystemClock.uptimeMillis()
            if (askedAt.size > 32) askedAt.keys.retainAll(asking.keys)
        }
        val s = session(c) ?: synchronized(this) { asking.remove(n); return }
        runCatching { s.getSentenceSuggestions(arrayOf(TextInfo(word, n, n)), SUGGESTIONS) }.onFailure { synchronized(this) { asking.remove(n) } }
    }

    private fun session(c: Context): SpellCheckerSession? {
        synchronized(this) { if (sessionTried) return session; sessionTried = true }
        val tsm = runCatching { c.applicationContext.getSystemService(Context.TEXT_SERVICES_MANAGER_SERVICE) as? TextServicesManager }.getOrNull()
            ?: return null
        val listener = object : SpellCheckerSession.SpellCheckerSessionListener {
            override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {}
            override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>?) {
                results ?: return
                for (r in results) for (i in 0 until r.suggestionsCount) {
                    val info = r.getSuggestionsInfoAt(i) ?: continue
                    took(info)
                }
                onAnswer()
            }
        }
        val s = runCatching { tsm.newSpellCheckerSession(null, null, listener, true) }.getOrNull()
        synchronized(this) { session = s }
        return s
    }

    /** one answer: the word it is for is the request's (its sequence number; one word a request) */
    @Synchronized private fun took(info: SuggestionsInfo) {
        val sugg = (0 until info.suggestionsCount.coerceAtLeast(0)).mapNotNull { info.getSuggestionAt(it) }
        val v = verdictOf(info.suggestionsAttributes, sugg)
        // an answer that says nothing (no flag, no suggestion: a sentence checker's place-holder has sequence 0) is taken only by its own
        // number, never as "the only open question" - it would stand for the real answer still on its way
        val n = if (v.typo || v.known || sugg.isNotEmpty()) answerFor(asking.keys, info.sequence, info.cookie)
                else listOf(info.sequence, info.cookie).firstOrNull { it in asking.keys }
        val word = asking.remove(n ?: return) ?: return
        verdicts[word] = v
    }

    /** the checker's flags as a verdict (fix/autocorrect-finger): [Verdict.known] only with IN_THE_DICTIONARY */
    fun verdictOf(attrs: Int, sugg: List<String>): Verdict {
        val known = attrs and SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY != 0
        val typo = attrs and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO != 0 && !known
        return Verdict(typo, sugg, known)
    }

    /**
     * which question an answer is for (fix/autocorrect-spaces): its sequence number; else its cookie (both are the question's number; a
     * checker that splits a sentence may hand back its own sequence); else the only question still open. Null = not one of ours.
     */
    fun answerFor(open: Set<Int>, sequence: Int, cookie: Int): Int? = when {
        sequence in open -> sequence
        cookie in open -> cookie
        open.size == 1 -> open.first()
        else -> null
    }

    const val PREFS = "typing"
    const val KEY = "learned"
    /** the kept words' format: 2 = counted under KNOWN_AT (fix/autocorrect-finger: older counts reset once, [load]) */
    const val KEY_V = "learnedV"
    const val LEARNED_V = 2
    const val SUGGESTIONS = 3
    const val MAX_SEEN = 600
    const val WAIT_MS = 2000L
    /** a learned word is known (never corrected, never split) from this many sends */
    const val KNOWN_AT = 2
}
