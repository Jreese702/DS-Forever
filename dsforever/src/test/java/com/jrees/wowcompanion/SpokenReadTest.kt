package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Spoken's own Read quests on its card ([SpokenRead], Interact i207): the card shows what the game says, a press is ONE tap, a change
 * made inside Spoken is only shown (never pressed back), and what is not known is said. The add-on's side: tools/interact_tests/t_spokenread.lua.
 */
class SpokenReadTest {
    @Before fun up() = SpokenRead.forget()
    @After fun down() = SpokenRead.forget()

    private val taps = ArrayList<Int>()
    private var lands = true
    private fun doc(read: Boolean?, cells: Boolean = true) = JSONObject().put("type", "interact").put("pad", JSONObject()).put("spoken",
        JSONObject().put("close", true).put("accept", false).apply {
            if (read != null) { put("read", read); if (cells) put("readCells", JSONObject().put("on", 7).put("off", 8)) }
        })
    private fun press(on: Boolean, now: Long, up: Boolean = true) = SpokenRead.press(on, up, now) { _, col, _ -> taps += col; lands }
    private fun view(now: Long, up: Boolean = true) = SpokenRead.view(up, now)

    @Test fun whatIsNotKnownIsSaid() {
        assertEquals(SpokenRead.NO_GAME, view(1_000))
        SpokenRead.onDoc(doc(true), 1_000)
        assertEquals(SpokenRead.View(true, SpokenRead.PLAIN), view(1_000))
        assertEquals("the game is closed: its last word is not shown", SpokenRead.NO_GAME, view(1_000, up = false))
        assertEquals("nor an old one", SpokenRead.NO_GAME, view(1_001 + SpokenRead.FRESH_MS))
        SpokenRead.onDoc(doc(null), 50_000)                              // an older add-on, or Spoken's quests not loaded
        assertEquals(SpokenRead.NO_ANSWER, view(50_000))
        SpokenRead.onDoc(JSONObject().put("type", "interact"), 51_000)   // Spoken itself not loaded
        assertEquals(SpokenRead.NO_ANSWER, view(51_000))
        press(true, 51_000); press(false, 51_000)
        assertTrue("nothing to press", taps.isEmpty())
    }

    @Test fun aPressIsOneTapAndTheGameAnswers() {
        SpokenRead.onDoc(doc(false), 1_000)
        press(false, 1_100)
        assertTrue("Spoken has it already", taps.isEmpty())
        press(true, 1_200)
        assertEquals(listOf(7), taps)
        assertEquals("still Spoken's value", SpokenRead.View(false, "Waiting"), view(1_300))
        press(true, 1_400)
        assertEquals("one press at a time", listOf(7), taps)
        SpokenRead.onDoc(doc(true), 1_500)
        assertEquals(SpokenRead.View(true, SpokenRead.PLAIN), view(1_500))
        press(false, 1_600)
        assertEquals(listOf(7, 8), taps)
    }

    @Test fun aChangeInsideSpokenIsNeverPressedBack() {
        SpokenRead.onDoc(doc(false), 1_000)
        press(true, 1_100); SpokenRead.onDoc(doc(true), 1_200)
        var told = 0
        val off = SpokenRead.onChange { told++ }
        for (k in 1..5) SpokenRead.onDoc(doc(false), 1_200L + k * 10_000L)
        off()
        assertEquals("told once", 1, told)
        assertEquals(SpokenRead.View(false, SpokenRead.PLAIN), view(51_200))
        assertEquals("only the player's own press", listOf(7), taps)
    }

    @Test fun aPressWithoutAnAnswerSaysSo() {
        SpokenRead.onDoc(doc(false), 1_000)
        press(true, 1_000)
        assertEquals(SpokenRead.View(false, "No answer"), view(1_000 + SpokenRead.ASK_MS))
        assertEquals(SpokenRead.View(false, SpokenRead.PLAIN), view(1_000 + SpokenRead.SAY_MS))
        SpokenRead.onDoc(doc(false), 20_000)
        lands = false
        press(true, 20_000)
        assertEquals("the tap could not go", "No answer", view(20_000).value)
        SpokenRead.onDoc(doc(false, cells = false), 40_000)
        press(true, 40_000)
        assertEquals("no cell: no tap", 2, taps.size)
        assertEquals("No answer", view(40_000).value)
    }

    /** a fight: the add-on sends only its beat every 15 s (Core.lua core2), no interact document */
    @Test fun aLongFightKeepsTheWord() {
        SpokenRead.onDoc(doc(false), 1_000)
        var told = 0
        val off = SpokenRead.onChange { told++ }
        for (k in 1..20) {
            SpokenRead.beat(1_000L + k * 15_000L)
            assertEquals("${k * 15} s into the fight", SpokenRead.View(false, SpokenRead.PLAIN), view(1_000L + k * 15_000L + 14_900L))
        }
        assertEquals("nothing changed: nobody is woken", 0, told)
        press(true, 302_000)
        assertEquals("and its buttons work", listOf(7), taps)
        SpokenRead.beat(316_000)
        assertEquals("a beat is no answer", "No answer", view(316_000).value)
        assertEquals("no beat either: gone", SpokenRead.NO_GAME, view(316_001 + SpokenRead.FRESH_MS))
        SpokenRead.beat(400_000)
        off()
        assertEquals("the stream is back in the same fight", SpokenRead.View(false, SpokenRead.PLAIN), view(400_000))
        assertEquals("told", 1, told)
    }

    @Test fun aNewLoginStartsWithoutTheOldWord() {
        SpokenRead.beat(500)
        assertEquals("a beat alone says nothing", SpokenRead.NO_GAME, view(500))
        SpokenRead.onDoc(doc(true), 1_000)
        press(false, 1_100)
        var told = 0
        val off = SpokenRead.onChange { told++ }
        SpokenRead.gone(); SpokenRead.gone()                             // the logout's word, then the login's
        off()
        assertEquals("told once", 1, told)
        SpokenRead.beat(1_500)
        assertEquals(SpokenRead.NO_GAME, view(1_500))
        SpokenRead.onDoc(doc(true), 2_000)
        assertEquals("the old press waits no more", SpokenRead.View(true, SpokenRead.PLAIN), view(2_000))
    }

    // ---------------------------------------------------------------- Open compendium
    private fun bookDoc() = doc(true).apply { getJSONObject("spoken").put("book", 34) }
    private fun pressBook(now: Long) = SpokenRead.pressBook(true, now) { _, col, _ -> taps += col; lands }

    @Test fun theCompendiumOnlyWhenTheGameHasIt() {
        assertNull(SpokenRead.book(true, 1_000))
        SpokenRead.onDoc(doc(true), 1_000)
        assertNull("no compendium in this Spoken", SpokenRead.book(true, 1_000))
        pressBook(1_000); assertTrue(taps.isEmpty())
        var told = 0
        val off = SpokenRead.onChange { told++ }
        SpokenRead.onDoc(bookDoc(), 2_000); off()
        assertEquals("the line comes at once", 1, told)
        assertEquals("", SpokenRead.book(true, 2_000))
        assertNull("no game", SpokenRead.book(false, 2_000))
        assertNull("an old word", SpokenRead.book(true, 2_001 + SpokenRead.FRESH_MS))
    }

    @Test fun oneTapThenItsAnswer() {
        SpokenRead.onDoc(bookDoc(), 1_000)
        pressBook(1_100); pressBook(1_200)
        assertEquals("one tap", listOf(34), taps)
        assertEquals("Waiting", SpokenRead.book(true, 1_300))
        assertTrue("open: the host leaves the room", SpokenRead.bookAck(true, "", 1_400))
        assertEquals("", SpokenRead.book(true, 1_400))
        assertTrue("a second word of it is nobody's", !SpokenRead.bookAck(true, "", 1_500))
        pressBook(2_000)
        assertTrue(!SpokenRead.bookAck(false, "After the fight", 2_100))
        assertEquals("After the fight", SpokenRead.book(true, 2_200))
        assertEquals("", SpokenRead.book(true, 2_000 + SpokenRead.SAY_MS))
        SpokenRead.onDoc(bookDoc(), 30_000)
        pressBook(30_000)
        assertEquals("No answer", SpokenRead.book(true, 30_000 + SpokenRead.ASK_MS))
        lands = false; pressBook(35_000)
        assertEquals("the tap could not go", "No answer", SpokenRead.book(true, 35_000))
    }

    @Test fun theHostLeavesTheRoomForIt() {
        val dir = listOf("companion", "../companion").map { java.io.File(it, "app/src/main/java/com/jrees/wowcompanion") }.first { it.isDirectory }
        val ack = java.io.File(dir, "CompanionHost.kt").readText().substringAfter("            \"interactack\" -> {").take(1_400)
        assertTrue(ack.contains("if (current && SpokenRead.bookAck(") && ack.contains("room == Room.SETTINGS) {"))
        // one screen mode: never back to the DS menu's row, which would hold the controller over Spoken's window
        assertTrue(Regex("""menuNoFold = true\s+try \{ show\(Room\.HOME\) } finally \{ menuNoFold = false }""").containsMatchIn(ack))
    }

    /** the host passes the beat, the logout and the login on (its own code, as text: the host cannot run here) */
    @Test fun theHostPassesThemOn() {
        val dir = listOf("companion", "../companion").map { java.io.File(it, "app/src/main/java/com/jrees/wowcompanion") }.first { it.isDirectory }
        val host = java.io.File(dir, "CompanionHost.kt").readText()
        assertTrue(host.contains("if (current && msg.optString(\"type\") == \"beat\") SpokenRead.beat("))
        for (doc in listOf("bye", "hello")) assertTrue(doc, host.substringAfter("            \"$doc\" -> {").take(1_200).contains("SpokenRead.gone()"))
        assertTrue(java.io.File(dir, "GameLife.kt").readText().substringAfter("fun ended(status: Int").take(600).contains("SpokenRead.gone()"))
    }

    // ---------------------------------------------------------------- the card
    private fun installed(vararg keys: String, run: () -> Unit) {
        val f = ThirdPartyAddons::class.java.getDeclaredField("stateJ").apply { isAccessible = true }
        val was = f.get(ThirdPartyAddons)
        val a = ThirdPartyAddons.SPOKEN
        val j = JSONObject()
        for (k in keys) j.put("${a.id}/$k", JSONObject().put("in", a.pkgs().first { it.first == k }.second.tag))
        f.set(ThirdPartyAddons, j)
        try { run() } finally { f.set(ThirdPartyAddons, was) }
    }

    @Test fun theOffLineOnlyWhenThatIsWhy() {
        val a = ThirdPartyAddons.SPOKEN
        fun say(v: SpokenRead.View) = AddonCards.status(a, AddonCards.Env(gameRunning = true, reading = v))
        val off = SpokenRead.View(false, SpokenRead.PLAIN)
        installed("core", "quests") {
            assertEquals("Quest reading is off in Spoken", say(off))
            for (v in listOf(SpokenRead.View(true, SpokenRead.PLAIN), SpokenRead.NO_GAME, SpokenRead.NO_ANSWER)) assertEquals("", say(v))
            assertEquals("", AddonCards.status(ThirdPartyAddons.MANNERS, AddonCards.Env(gameRunning = true, reading = off)))
        }
        installed("core", "places") { assertEquals("no quest voices: not the reason", "", say(off)) }
        installed { assertNull(AddonCards.lines(a, AddonCards.Env()).firstOrNull { it.key == "read" }) }
    }
}
