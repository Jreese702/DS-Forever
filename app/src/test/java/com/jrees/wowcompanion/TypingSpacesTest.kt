package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * fix/autocorrect-spaces (the user, 2026-12-08, on test 1609: "The autocorrect doesnt work from what I can tell. I put higuys expecting it
 * to add a space for me and it didn't. Spaces missing are like my biggest mistake."): the missing-space split ([Typing.split] over the
 * app's own list, [TypingDict]) on real chat cases and the words it must never touch; the keyboard driven as Chat drives it - Space, a
 * comma / "!" / "?", Send, the host's own Send ([ChatKeyboard.finishWord]), Back undoing it, the strip offering it first - with NO answer
 * from a spell checker (the device may have none: 1609 then did nothing), with one that calls the word right, and the learned words.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TypingSpacesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    /** Settings keeps the first app's preferences it was given: dropped, so each test (and the next class) binds its own */
    private fun unbindSettings() { Settings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(Settings, null) }
    private var text = ""
    private var sent = ArrayList<String>()

    private fun board(initial: String = ""): ChatKeyboard {
        text = initial
        val kb = ChatKeyboard(app, swap = false)
        kb.text = { text }
        kb.onText = { t -> text = t }
        kb.onSend = { sent.add(text) }
        kb.open()
        return kb
    }

    @Before fun setUp() {
        unbindSettings(); Settings.init(app)
        Settings.autocorrect = true
        Settings.typingSuggestions = true
        TypingWords.forget(app)
        TypingWords.game = { emptyList() }
        TypingWords.names = { emptyList() }
        TypingWords.probe = { null }                       // no spell checker answer (a device without one, or not answered yet)
        text = ""; sent.clear()
    }

    @After fun tearDown() {
        TypingWords.probe = null; TypingWords.game = { emptyList() }; TypingWords.names = { emptyList() }
        TypingWords.forget(app)
        unbindSettings()                       // the next test's Settings.init binds its own app's settings
    }

    private fun split(w: String) = Typing.split(w, TypingDict::pieceRank, { TypingDict.isWord(it) })

    // ---- the rule, on its own

    @Test fun missingSpacesInRealChat() {
        val cases = linkedMapOf(
            "higuys" to "hi guys", "thankyou" to "thank you", "Thankyou" to "Thank you", "noone" to "no one", "alot" to "a lot",
            "goodluck" to "good luck", "inthe" to "in the", "ofthe" to "of the", "letsgo" to "lets go", "seeyou" to "see you",
            "needhelp" to "need help", "wantto" to "want to", "isthere" to "is there", "whereareyou" to "where are you",
            "anyonewant" to "anyone want", "goodjob" to "good job", "imgoing" to "im going", "canyou" to "can you",
            "doyouwant" to "do you want", "nothanks" to "no thanks", "howmuch" to "how much", "ineed" to "i need", "ithink" to "i think",
            "rightnow" to "right now", "onmyway" to "on my way", "okthanks" to "ok thanks", "atthe" to "at the", "isit" to "is it",
            "soundsgood" to "sounds good", "letmeknow" to "let me know", "gotit" to "got it", "Higuys" to "Hi guys",
            "needatank" to "need a tank", "anyoneup" to "anyone up", "brbsoon" to "brb soon", "ggwell" to "gg well")
        val wrong = cases.filter { (w, want) -> split(w) != want }.map { (w, want) -> "$w -> ${split(w)} (want $want)" }
        assertTrue("splits: $wrong", wrong.isEmpty())
    }

    @Test fun neverSplit() {
        val words = listOf(
            // slang and WoW's words
            "lfg", "lfm", "wts", "wtb", "brb", "afk", "gg", "ty", "np", "ok", "dps", "heal", "lfgroup", "lmao", "omw", "ilvl", "rdy",
            "deadmines", "hearthstone", "stormwind", "ironforge", "frostbolt", "warlock", "healer", "dungeon", "wowhead",
            // words made of two shorter words
            "together", "however", "something", "everyone", "nowhere", "therapist", "without", "another", "notable", "cannot", "today",
            "sometimes", "carpet", "bargain", "passage", "manage", "campus", "outlet", "offend", "island", "season", "itself", "behold",
            "upset", "update", "teammate", "weekend", "bedroom", "become", "before", "behind", "anyway", "alright", "maybe", "inside",
            "often", "legit", "asking", "forget", "forgot", "upon", "into", "onto", "awhile", "alone", "along", "about", "aside",
            "padlock", "habitat", "toppings", "hilltop", "inability", "overran", "spinoff", "waterway", "cookout", "beaver",
            // too short, not plain letters, capitals inside
            "abc", "lf2m", "McDonald", "iPhone", "don't", "123")
        val split = words.mapNotNull { w -> split(w)?.let { "$w -> $it" } }
        assertTrue("split: $split", split.isEmpty())
        assertNull("the player's word", Typing.split("higuys", TypingDict::pieceRank, { it == "higuys" }))
    }

    @Test fun theListsOwnFix() {
        assertEquals("the", TypingDict.nearest("teh"))
        assertEquals("just", TypingDict.nearest("jsut"))
        assertEquals("what", TypingDict.nearest("waht"))
        assertEquals("because", TypingDict.nearest("becuase"))
        assertEquals("thanks", TypingDict.nearest("thnks"))
        for (w in listOf("lfg", "rdy", "lool", "yeet", "the", "guys", "dps", "heals", "omw", "kk", "x", "lf2m", "ofc"))
            assertNull("never: $w", TypingDict.nearest(w))
    }

    @Test fun anAnswerFindsItsQuestion() {
        assertEquals(4, TypingWords.answerFor(setOf(3, 4), 4, 9))
        assertEquals("the cookie when the checker sent its own sequence", 3, TypingWords.answerFor(setOf(3, 4), 77, 3))
        assertEquals("the only open question", 5, TypingWords.answerFor(setOf(5), 77, 0))
        assertNull(TypingWords.answerFor(setOf(3, 4), 77, 0))
    }

    // ---- on the keyboard

    @Test fun spaceSplitsAndBackUndoesIt() {
        val kb = board("higuys")
        kb.press("PAD4")
        assertEquals("hi guys ", text)
        assertEquals(text.length, kb.caret.at)
        kb.press("PADLTRIGGER")
        assertEquals("Back right after: the word as typed", "higuys ", text)
        // kept: the player's own word now, never split again
        text = "higuys"; kb.open(); kb.press("PAD4")
        assertEquals("higuys ", text)
    }

    @Test fun midSentenceAndCapitalAtTheStart() {
        val kb = board("hey higuys")
        kb.press("PAD4")
        assertEquals("hey hi guys ", text)
        text = "Thankyou"; kb.open(); kb.press("PAD4")
        assertEquals("Thank you ", text)
    }

    @Test fun sendFinishesTheLastWord() {
        val kb = board("thankyou")
        kb.press("PADFORWARD")
        assertEquals(listOf("thank you"), sent)
        // the host's own Send (Chat's bar Send, Start on the field)
        text = "ok higuys"; kb.open()
        assertTrue(kb.finishWord())
        assertEquals("ok hi guys", text)
        assertFalse("finished already", kb.finishWord())
    }

    @Test fun punctuationFinishesAWord() {
        val kb = board("higuys")
        val edit = ChatKeyboard::class.java.declaredMethods.first { it.name == "edit" && it.parameterCount == 2 }.apply { isAccessible = true }
        edit.invoke(kb, null, { b: String -> ChatKeys.Act.Text("$b!") } as (String) -> ChatKeys.Act)
        assertEquals("hi guys!", text)
        kb.press("PADLTRIGGER")
        assertEquals("Back right after", "higuys!", text)
        text = "goodluck"; kb.open()
        edit.invoke(kb, null, { b: String -> ChatKeys.Act.Text("$b,") } as (String) -> ChatKeys.Act)
        assertEquals("good luck,", text)
        text = "see wowhead"; kb.open()
        edit.invoke(kb, null, { b: String -> ChatKeys.Act.Text("$b.") } as (String) -> ChatKeys.Act)
        assertEquals("a full stop is not an end (an address)", "see wowhead.", text)
    }

    @Test fun theListFixesASlipWithNoChecker() {
        val kb = board("i jsut")
        kb.press("PAD4")
        assertEquals("i just ", text)
        text = "becuase"; kb.open(); kb.press("PAD4")
        assertEquals("because ", text)
    }

    @Test fun neverOnTheKeyboard() {
        val kb = board()
        fun type(t: String): String { text = t; kb.open(); kb.press("PAD4"); return text }
        assertEquals("lfg ", type("lfg"))
        assertEquals("lfgroup ", type("lfgroup"))
        assertEquals("wtb ", type("wtb"))
        assertEquals("/w Bob higuys ", type("/w Bob higuys"))
        assertEquals("[Copper higuys ", type("[Copper higuys"))
        assertEquals("go to Stormwind ", type("go to Stormwind"))
        assertEquals("together ", type("together"))
        TypingWords.names = { listOf("Higuys") }
        assertEquals("a name the app knows", "hey higuys ", type("hey higuys"))
        TypingWords.names = { emptyList() }
        // the device's spell checker says it is a word: left alone
        TypingWords.probe = { w -> if (w == "higuys") TypingWords.Verdict(false, emptyList()) else null }
        assertEquals("higuys ", type("higuys"))
        TypingWords.probe = { null }
        Settings.autocorrect = false
        assertEquals("Autocorrect Off", "higuys ", type("higuys"))
    }

    @Test fun aWordSentOnceIsStillSplitTwiceIsTheirs() {
        TypingWords.learn(app, "higuys")
        val kb = board("higuys")
        kb.press("PAD4")
        assertEquals("one send (1609 learned it at once) is not a word yet", "hi guys ", text)
        TypingWords.learn(app, "higuys")
        text = "higuys"; kb.open(); kb.press("PAD4")
        assertEquals("sent twice: the player's word", "higuys ", text)
    }

    // ---- fix/autocorrect-finger (the user, 2026-12-08, on test 1610: "it didnt work" - "higuys" typed by finger, Space, stayed "higuys")

    @Test fun aCheckerThatCannotTellIsNoWord() {
        // the device's checker answered "higuys" with neither LOOKS_LIKE_TYPO nor IN_THE_DICTIONARY (no dictionary for the language, still
        // loading, a sentence checker's place-holder): 1610 read that as "a word" and left it; it is no word
        val unsure = TypingWords.verdictOf(0, emptyList())
        assertFalse(unsure.typo); assertFalse("not flagged is not known", unsure.known)
        val known = TypingWords.verdictOf(android.view.textservice.SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, emptyList())
        assertTrue(known.known); assertFalse(known.typo)
        val typo = TypingWords.verdictOf(android.view.textservice.SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO, listOf("hi guys"))
        assertTrue(typo.typo); assertFalse(typo.known)
        TypingWords.probe = { w -> if (w == "higuys") unsure else null }
        val kb = board("higuys")
        kb.press("PAD4")
        assertEquals("hi guys ", text)
        text = "higuys"; kb.open()
        assertEquals("the strip offers it too", "hi guys", kb.strip().firstOrNull()?.text)
        text = "ok higuys"; kb.open()
        assertTrue("and Send", kb.finishWord())
        assertEquals("ok hi guys", text)
        // the list's fix too ("jsut": 1610 left it when the checker could not tell)
        TypingWords.probe = { unsure }
        text = "i jsut"; kb.open(); kb.press("PAD4")
        assertEquals("i just ", text)
        // a checker that KNOWS the word still keeps it ("carpet" is not "car pet")
        TypingWords.probe = { w -> if (w == "higuys") known else null }
        text = "higuys"; kb.open(); kb.press("PAD4")
        assertEquals("higuys ", text)
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun anEmptyAnswerNeverStandsForTheRealOne() {
        TypingWords.probe = null
        val cls = TypingWords::class.java
        val asking = cls.getDeclaredField("asking").apply { isAccessible = true }.get(TypingWords) as HashMap<Int, String>
        val verdicts = cls.getDeclaredField("verdicts").apply { isAccessible = true }.get(TypingWords) as MutableMap<String, TypingWords.Verdict>
        val took = cls.getDeclaredMethod("took", android.view.textservice.SuggestionsInfo::class.java).apply { isAccessible = true }
        synchronized(TypingWords) { asking.clear(); verdicts.remove("higuys"); asking[41] = "higuys" }
        try {
            // a sentence checker's place-holder (no flags, no words, sequence 0): not taken for the only open question
            took.invoke(TypingWords, android.view.textservice.SuggestionsInfo(0, arrayOf(), 0, 0))
            assertNull(TypingWords.verdict("higuys"))
            assertEquals("still open", "higuys", asking[41])
            // the real answer, by its number
            took.invoke(TypingWords, android.view.textservice.SuggestionsInfo(android.view.textservice.SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO,
                arrayOf("hi guys"), 41, 41))
            assertEquals(true, TypingWords.verdict("higuys")?.typo)
        } finally { synchronized(TypingWords) { asking.clear(); verdicts.remove("higuys") } }
    }

    @Test fun wordsCountedBefore1610AreNoLongerKnown() {
        // 1609 counted every sent word at once (typos too): "higuys" sent twice there was the player's word for good under 1610's rule
        val cls = TypingWords::class.java
        val cache = cls.getDeclaredField("learned").apply { isAccessible = true }
        val p = app.getSharedPreferences(TypingWords.PREFS, android.content.Context.MODE_PRIVATE)
        p.edit().putString(TypingWords.KEY, "higuys:3,raid:5").remove(TypingWords.KEY_V).commit()
        cache.set(TypingWords, null)
        assertTrue("none known", TypingWords.knownLearned(app).isEmpty())
        assertEquals("still offered", setOf("higuys", "raid"), TypingWords.learnedWords(app).toSet())
        assertEquals(TypingWords.LEARNED_V, p.getInt(TypingWords.KEY_V, 0))
        val kb = board("higuys")
        kb.press("PAD4")
        assertEquals("hi guys ", text)
        // once only: counted from here on as 1610 counts
        TypingWords.learn(app, "raid")
        cache.set(TypingWords, null)
        assertEquals(setOf("raid"), TypingWords.knownLearned(app))
    }

    @Test fun theLogSaysWhyNeverTheWord() {
        org.robolectric.shadows.ShadowLog.clear()
        val kb = board("higuys")
        kb.press("PAD4")
        text = "raid"; kb.open(); kb.press("PAD4")
        val lines = org.robolectric.shadows.ShadowLog.getLogsForTag(ChatKeyboard.TYPE_TAG).map { it.msg }
        assertTrue(lines.toString(), lines.any { it == "autocorrect fired (6 -> 7 letters, a space)" })
        assertTrue(lines.toString(), lines.any { it.startsWith("autocorrect skipped: a known word") })
        assertTrue("never the words: $lines", lines.none { "higuys" in it || "raid" in it || "guys" in it })
    }

    @Test fun theStripOffersTheSplitFirst() {
        val kb = board("higuys")
        val s = kb.strip()
        assertEquals("hi guys", s.firstOrNull()?.text)
        kb.pickSuggestion(s[0])
        assertEquals("hi guys ", text)
        text = "hi"; kb.open()
        assertTrue("a known word: no split offered", kb.strip().none { ' ' in it.text })
        Settings.autocorrect = false
        text = "thankyou"; kb.open()
        assertEquals("the strip offers it with Autocorrect Off too", "thank you", kb.strip().firstOrNull()?.text)
    }
}
