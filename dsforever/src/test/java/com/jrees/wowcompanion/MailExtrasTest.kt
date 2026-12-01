package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 606's feature (the owner's picks 2026-12-01): ACCENTED LETTERS on the keyboard ("hold a letter for é, ñ, ü and so on") and the
 * To box's SUGGESTIONS ("friends, guild and recent mail names as tappable chips"). The rules: ChatKeys' accent picker, ChatStream's UTF-8
 * cells for a Latin accented letter, and MailNames' order and filter. All names here are made up.
 */
class MailExtrasTest {

    private fun keys(accents: Boolean) = ChatKeys(ChatKeys.Layout.NO_SWAP).apply { this.accents = accents; open() }

    /** the cursor onto letter [ch] of the letters page */
    private fun ChatKeys.at(ch: Char): Pair<Int, Int> {
        val rows = layoutRows()
        for ((r, row) in rows.withIndex()) for ((c, cell) in row.cells.withIndex()) if (cell.key == ChatKeys.Key.Ch(ch)) return r to c
        error("no key $ch")
    }

    // ---------------------------------------------------------------- the accent picker

    @Test fun aLetterOffersItsAccentsOnlyOnABoardThatCarriesThem() {
        val on = keys(true)
        val (r, c) = on.at('e')
        assertEquals("èéêë".toList(), on.accentsAt(r, c))
        assertEquals("ñ".toList(), on.accentsAt(on.at('n').first, on.at('n').second))
        assertTrue("a letter with none: nothing", on.accentsAt(on.at('q').first, on.at('q').second).isEmpty())
        val off = keys(false)
        assertTrue("a board whose owner carries ASCII only (sign-in, search, macros): nothing", off.accentsAt(r, c).isEmpty())
        assertFalse(off.openPick(r, c))
    }

    @Test fun thePadPicksAnAccentAndTypesIt() {
        val k = keys(true)
        val (r, c) = k.at('e')
        assertTrue(k.openPick(r, c))
        assertEquals(0, k.pickAt)
        assertEquals(ChatKeys.Act.Glow, k.press("PADDRIGHT", "Ren"))
        assertEquals(1, k.pickAt)
        val a = k.press("PAD1", "Ren")
        assertEquals(ChatKeys.Act.Text("René"), a)
        assertNull("the picker closes on a pick", k.pick)
        // Left wraps to the last letter
        k.openPick(r, c); k.press("PADDLEFT", "")
        assertEquals(3, k.pickAt)
        // B closes it without typing (the keyboard stays: B is the picker's)
        assertEquals(ChatKeys.Act.Glow, k.press("PAD2", "x"))
        assertNull(k.pick)
    }

    @Test fun shiftGivesTheCapitalsAndGoesOffAfterOne() {
        val k = keys(true)
        k.pressKey(ChatKeys.Key.Shift, "")                   // Shift once
        val (r, c) = k.at('o')
        assertEquals("ÒÓÔÖÕØŒ".toList(), k.accentsAt(r, c))
        k.openPick(r, c); k.press("PADDRIGHT", ""); k.press("PADDRIGHT", ""); k.press("PADDRIGHT", "")
        assertEquals(ChatKeys.Act.Text("Ö"), k.press("PAD1", ""))
        assertEquals(ChatKeys.Shift.OFF, k.shift)
        // ÿ's capital is Ÿ (outside Latin-1): typed all the same
        val (yr, yc) = k.at('y')
        k.pressKey(ChatKeys.Key.Shift, ""); k.openPick(yr, yc)
        assertEquals(ChatKeys.Act.Text("Ÿ"), k.choose(1, ""))
    }

    @Test fun aFingerPicksByIndexAndAnyOtherButtonClosesThePickerFirst() {
        val k = keys(true)
        val (r, c) = k.at('u')
        k.openPick(r, c)
        assertEquals(ChatKeys.Act.Text("Jü"), k.choose(3, "J"))
        // Space while the picker is up: it closes and the space is typed
        k.openPick(r, c)
        assertEquals(ChatKeys.Act.Text("a "), k.press("PAD4", "a"))
        assertNull(k.pick)
        // the board opening again never keeps a picker
        k.openPick(r, c); k.open()
        assertNull(k.pick)
    }

    @Test fun aBoardWithoutAccentsStillRefusesThem() {
        val k = keys(false)
        val (r, c) = k.at('e')
        // no picker can open, and typing stays ASCII as before (the refusal path is the ASCII rule)
        assertFalse(k.openPick(r, c))
        assertEquals(ChatKeys.Act.Text("e"), k.touch(r, c, ""))
    }

    // ---------------------------------------------------------------- the UTF-8 cells

    @Test fun anAccentedLatinLetterGoesAsItsUtf8Bytes() {
        // é = C3 A9: HI_B then the letter of (0xC3 & 0x3F) + 32 = '#', HI_A then (0xA9 & 0x3F) + 32 = 'I'
        assertEquals(listOf(ChatStream.HI_B, ChatStream.cellOf('#'), ChatStream.HI_A, ChatStream.cellOf('I')), ChatStream.cellsOf('é'))
        for (ch in ChatKeys.ACCENT_CHARS) assertNotNull("$ch is carried", ChatStream.cellsOf(ch))
        assertNotNull("a name's ł (Latin Extended-A)", ChatStream.cellsOf('ł'))
        assertNull("× is a sign, not a letter", ChatStream.cellsOf('×'))
        assertNull("an emoji still is not", ChatStream.cellsOf('\uD83D'))
        assertEquals("Zoë", ChatStream.carry("Zoë", 48))
        assertEquals("bytes: Zoë = 4", 4, ChatStream.bytes("Zoë"))
        assertEquals("never half a character at the limit", "Zo", ChatStream.carry("Zoë", 3))
        // voice still folds Latin accents to ASCII (its rule is unchanged)
        assertEquals("Zoe", Voice.clean("Zoë", 48))
    }

    @Test fun theFieldTypesAndDeletesAnAccentAsOneCharacter() {
        val sent = ArrayList<Pair<String, Int>>()
        val s = ChatStream({ cells, _ -> sent.addAll(cells); true }, now = { 0L }, field = true, maxLen = 48)
        s.startField("")
        s.setBody("Zoë")
        assertEquals(listOf(ChatStream.cellOf('Z'), ChatStream.cellOf('o')) + ChatStream.cellsOf('ë')!!, sent)
        sent.clear()
        s.setBody("Zo")
        assertEquals("one delete takes the whole ë (Chat.lua's dropLast)", listOf("chq" to ChatStream.BACK), sent)
    }

    // ---------------------------------------------------------------- the To suggestions

    private fun addon(vararg e: Pair<String, String>) =
        JSONArray().apply { for ((n, s) in e) put(JSONObject().put("n", n).put("s", s)) }

    @Test fun storedRecentsFirstThenTheAddOnsListEachNameOnce() {
        val a = MailNames.parse(addon("Thadrin" to "r", "Grukk" to "f", "Lunessa" to "g", "grukk" to "g"))
        val all = MailNames.merge(listOf("Zoë", "Thadrin"), a)
        assertEquals(listOf("Zoë", "Thadrin", "Grukk", "Lunessa"), all.map { it.n })
        assertEquals(listOf('r', 'r', 'f', 'g'), all.map { it.src })
    }

    @Test fun theChipsFollowWhatIsTypedCaseAndAccentsAside() {
        val all = MailNames.merge(emptyList(), MailNames.parse(addon("Zoë" to "r", "Grukk" to "f", "Gruntak" to "g", "Lunessa" to "g")))
        assertEquals("nothing typed: the first ones", listOf("Zoë", "Grukk", "Gruntak", "Lunessa"), MailNames.filter(all, "").map { it.n })
        assertEquals(listOf("Grukk", "Gruntak"), MailNames.filter(all, "gru").map { it.n })
        assertEquals("zoe finds Zoë", listOf("Zoë"), MailNames.filter(all, "zoe").map { it.n })
        assertTrue("the name typed in full is no chip", MailNames.filter(all, "grukk").isEmpty())
        val many = (0 until 20).map { MailNames.Name("Orc" + ('a' + it), 'g') }
        assertEquals("at most SHOWN", MailNames.SHOWN, MailNames.filter(many, "").size)
    }

    @Test fun aNameTheBoxCannotCarryIsNeverOffered() {
        val all = listOf(MailNames.Name("😀Smile", 'f'), MailNames.Name("Brakka", 'f'))
        assertEquals(listOf("Brakka"), MailNames.filter(all, "").map { it.n })
    }

    @Test fun recentsAreKeptPerCharacterNewestFirstAtMostTen() {
        assertEquals("mailRecent.Mirelle-Testrealm", MailNames.prefKey("Mirelle-Testrealm"))
        assertNull("no realm known: nothing kept", MailNames.prefKey("Mirelle-"))
        assertNull(MailNames.prefKey(null))
        var l = emptyList<String>()
        for (i in 0 until 12) l = MailNames.remember(l, "Alt" + ('a' + i))
        assertEquals(MailNames.KEEP, l.size)
        assertEquals("Altl", l.first())
        l = MailNames.remember(l, "altk")
        assertEquals("the same name again moves up, once", listOf("altk", "Altl"), l.take(2))
        assertEquals(MailNames.KEEP, l.size)
        assertEquals(l, MailNames.decode(MailNames.encode(l)))
    }
}
