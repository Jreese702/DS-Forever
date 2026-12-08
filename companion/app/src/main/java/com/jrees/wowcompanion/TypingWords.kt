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
        val m = learned ?: Typing.decode(runCatching { prefs(c).getString(KEY, null) }.getOrNull()).also { learned = it }
        return m.keys.toList()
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
    @Synchronized fun forget(c: Context) { learned = LinkedHashMap(); runCatching { prefs(c).edit().remove(KEY).apply() } }

    fun nameSet(): Set<String> = runCatching { names() }.getOrDefault(emptyList()).mapTo(HashSet()) { it.trim().lowercase() }

    // ---- Android's spell checker
    /** its answer for a word: [typo] = it looks like a typo; [sugg] = its suggestions */
    data class Verdict(val typo: Boolean, val sugg: List<String>)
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
        val attrs = info.suggestionsAttributes
        val typo = attrs and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO != 0 && attrs and SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY == 0
        val sugg = (0 until info.suggestionsCount.coerceAtLeast(0)).mapNotNull { info.getSuggestionAt(it) }
        val word = asking.remove(answerFor(asking.keys, info.sequence, info.cookie) ?: return) ?: return
        verdicts[word] = Verdict(typo, sugg)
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
    const val SUGGESTIONS = 3
    const val MAX_SEEN = 600
    const val WAIT_MS = 2000L
    /** a learned word is known (never corrected, never split) from this many sends */
    const val KNOWN_AT = 2
}
