package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE AURA SHEET (the user, 2026-12-03: "I also want to rework the buffs pop up list, its really hard to see what im doing in it and get
 * a good basis of what I am looking at"), its pure half ([AuraSheet]): the debuffs first, then the buffs; the debuffs grouped by the
 * game's dispel type, the buffs as yours / from others / weapon enchants / food & flasks; the cursor's walk through both; the time's
 * words ("No limit" for a permanent aura) and the bar that drains; the add-on's a10 fields read; every word in Spanish and French.
 */
class AuraSheetTest {
    private fun aura(id: Int, name: String? = "Aura $id", dispel: String? = null, mine: Boolean? = null, kind: String? = null,
                     enchant: Boolean = false, duration: Double = 600.0, left: Double? = 300.0, tip: List<String> = emptyList()) =
        HomeAura(id = id, name = name, icon = 1, stacks = 0, spellId = null, duration = duration, left = left, dispel = dispel, tip = tip,
            index = null, enchant = enchant, mine = mine, kind = kind)

    private val debuffs = listOf(aura(21, dispel = "Poison"), aura(22, dispel = "Magic"), aura(23), aura(24, dispel = "Curse"),
        aura(25, dispel = "Disease"), aura(26, dispel = "Magic"))
    private val buffs = listOf(aura(1, mine = false), aura(2, mine = true), aura(3, kind = "food", mine = true),
        aura(100_016, name = null, enchant = true), aura(4, kind = "flask"), aura(5), aura(6, mine = true))

    @Test fun theDebuffsComeFirstGroupedByDispelType() {
        val lines = AuraSheet.lines(buffs, debuffs)
        val t = lines.first() as AuraSheet.Line.Title
        assertTrue("the debuffs' title first", t.debuff); assertEquals(6, t.count)
        val heads = lines.filterIsInstance<AuraSheet.Line.Head>().map { it.group }
        assertEquals(listOf(AuraSheet.Group.MAGIC, AuraSheet.Group.POISON, AuraSheet.Group.CURSE, AuraSheet.Group.DISEASE,
            AuraSheet.Group.OTHER_DEBUFFS, AuraSheet.Group.MINE, AuraSheet.Group.OTHERS, AuraSheet.Group.ENCHANTS,
            AuraSheet.Group.CONSUMABLES, AuraSheet.Group.UNKNOWN), heads)
        // within a group the game's own order; the rows: every debuff, then every buff
        val ids = AuraSheet.rows(lines).map { it.aura.id }
        assertEquals(listOf(22, 26, 21, 24, 25, 23, 2, 6, 1, 100_016, 3, 4, 5), ids)
        val buffsTitle = lines.indexOfFirst { it is AuraSheet.Line.Title && !it.debuff }
        assertTrue("the buffs' title after the last debuff", buffsTitle > lines.indexOfLast { it is AuraSheet.Line.Row && it.debuff })
        assertEquals("each heading counts its rows", listOf(2, 1, 1, 1, 1, 2, 1, 1, 2, 1),
            lines.filterIsInstance<AuraSheet.Line.Head>().map { it.count })
    }

    @Test fun theBuffsGroupsFollowTheUsersOrder() {
        assertEquals(AuraSheet.Group.ENCHANTS, AuraSheet.groupOf(aura(9, enchant = true, mine = true, kind = "food"), false))
        assertEquals("food and flasks before whose", AuraSheet.Group.CONSUMABLES, AuraSheet.groupOf(aura(9, mine = true, kind = "flask"), false))
        assertEquals(AuraSheet.Group.MINE, AuraSheet.groupOf(aura(9, mine = true), false))
        assertEquals(AuraSheet.Group.OTHERS, AuraSheet.groupOf(aura(9, mine = false), false))
        assertEquals("an older add-on says nothing: never guessed", AuraSheet.Group.UNKNOWN, AuraSheet.groupOf(aura(9), false))
        assertEquals("a debuff by its type alone", AuraSheet.Group.OTHER_DEBUFFS, AuraSheet.groupOf(aura(9, dispel = "Bleed", mine = true), true))
        // one section only: no other title
        val only = AuraSheet.lines(buffs, emptyList())
        assertTrue(only.none { it is AuraSheet.Line.Title && it.debuff })
        assertTrue(AuraSheet.lines(emptyList(), emptyList()).isEmpty())
    }

    @Test fun theCursorWalksEveryRowOfBothSections() {
        val lines = AuraSheet.lines(buffs, debuffs)
        val rows = AuraSheet.rows(lines).map { it.aura.id }
        var cur: Int? = null
        val seen = ArrayList<Int>()
        repeat(rows.size + 2) { cur = AuraSheet.step(lines, cur, +1); if (seen.lastOrNull() != cur) seen += cur!! }
        assertEquals("down: from the first debuff to the last buff, stopping there", rows, seen)
        assertEquals("up from the first buff: the last debuff", 23, AuraSheet.step(lines, 2, -1))
        assertEquals("up at the top: stays", 22, AuraSheet.step(lines, 22, -1))
        assertEquals("a cursor on a gone aura: the first row", 22, AuraSheet.step(lines, 999, +1))
        assertNull(AuraSheet.step(emptyList(), 1, +1))
    }

    @Test fun theListScrollsTheCursorAndItsHeadingIntoView() {
        val lines = AuraSheet.lines(buffs, debuffs)
        val visible = 3 * AuraSheet.ROW_H
        // down to the first buff of "Yours": the row lands whole at the foot
        val top = AuraSheet.topOf(lines, 2)
        val s = AuraSheet.keepInView(lines, 2, 0f, visible)
        assertEquals(top + AuraSheet.ROW_H - visible, s, 0.01f)
        // up onto it from below: its heading and the buffs' title come into view with it
        val up = AuraSheet.keepInView(lines, 2, AuraSheet.height(lines) - visible, visible)
        assertEquals("its heading and the section's title too", top - AuraSheet.HEAD_H - AuraSheet.TITLE_H, up, 0.01f)
        // back to the first debuff: the top
        assertEquals(0f, AuraSheet.keepInView(lines, 22, s, visible), 0.01f)
        // a row in view: no move
        assertEquals(s, AuraSheet.keepInView(lines, 2, s, visible), 0.01f)
        assertEquals(AuraSheet.height(lines) - visible, AuraSheet.keepInView(lines, 5, 0f, visible), 0.01f)
    }

    @Test fun theTimeSaysItAndTheBarDrains() {
        val a = aura(1, duration = 3600.0)
        assertEquals("1 h", AuraSheet.timeText(a, 3600.0))
        assertEquals("1 h 1 m", AuraSheet.timeText(a, 3700.0))
        assertEquals("12 m", AuraSheet.timeText(a, 725.0))
        assertEquals("4:05", AuraSheet.timeText(a, 245.0))
        assertEquals("45 s", AuraSheet.timeText(a, 45.9))
        assertEquals(0.5f, AuraSheet.fraction(a, 1800.0)!!, 0.001f)
        assertEquals("never past full", 1f, AuraSheet.fraction(a, 9000.0)!!, 0.001f)
        val forever = aura(2, duration = 0.0, left = null)
        assertEquals("No limit", AuraSheet.timeText(forever, null))
        assertNull("no bar to drain", AuraSheet.fraction(forever, null))
        assertTrue(AuraSheet.permanent(forever))
        val hidden = aura(3, name = null, duration = 0.0, left = null)
        assertEquals("a hidden aura's time is not known (not \"No limit\")", "", AuraSheet.timeText(hidden, null))
    }

    @Test fun theSidePaneSaysWhatItIsAndShowsTheWholeTooltip() {
        assertEquals("Magic debuff", AuraSheet.kindWord(aura(1, dispel = "Magic"), true))
        assertEquals("Your buff", AuraSheet.kindWord(aura(1, mine = true), false))
        assertEquals("A buff from someone else", AuraSheet.kindWord(aura(1, mine = false), false))
        assertEquals("Flask", AuraSheet.kindWord(aura(1, kind = "flask"), false))
        assertEquals("Food", AuraSheet.kindWord(aura(1, kind = "food"), false))
        val long = (1..14).map { "Line $it of a long tooltip." }
        assertEquals("every line, none cut", long.joinToString("\n"), AuraSheet.tipText(aura(1, tip = long), false, false))
        assertEquals("Hidden by the game in combat", AuraSheet.tipText(aura(1), false, true))
        assertEquals("Debuffs cannot be removed", AuraSheet.tipText(aura(1), true, false))
    }

    @Test fun theAddonsWhoseAndKindAreRead() {
        val m = HomeAuras()
        m.update(JSONObject("""{"type":"auras","v":"a10","now":100,"b":[{"id":1,"n":"Fortitude","dur":600,"exp":400,"me":false},
            {"id":2,"n":"Well Fed","dur":3600,"exp":3000,"me":true,"k":"food"},{"id":3,"n":"Old"}],"d":[],"e":[]}"""), true, 0L)
        assertEquals(listOf(false, true, null), m.shownBuffs.map { it.mine })
        assertEquals(listOf(null, "food", null), m.shownBuffs.map { it.kind })
        // an older add-on's document (a9): no field, nothing guessed
        val o = HomeAuras()
        o.update(JSONObject("""{"type":"auras","v":"a9","now":100,"b":[{"id":1,"n":"Fortitude","dur":600,"exp":400}],"d":[],"e":[]}"""), true, 0L)
        assertNull(o.shownBuffs.single().mine); assertNull(o.shownBuffs.single().kind)
        assertEquals(AuraSheet.Group.UNKNOWN, AuraSheet.groupOf(o.shownBuffs.single(), false))
    }

    @Test fun everyWordInSpanishAndFrench() {
        val i18n = listOf(File("../companion/app/src/main/assets/companion/i18n"), File("companion/app/src/main/assets/companion/i18n"))
            .first { it.isDirectory }
        for (l in listOf("es", "fr")) {
            val text = File(i18n, "$l.json").readText()
            val plain = JSONObject(text).getJSONObject("plain")
            for (w in AuraSheet.WORDS) assertTrue("$l: $w", plain.has(w))
            assertTrue("$l keeps CRLF", text.contains("\r\n"))
        }
    }
}
