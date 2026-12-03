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
 * game's dispel type, the buffs as yours / from others / weapon enchants / food & flasks; the icon grid that shows them all at once (the
 * pick "the icon grid on top with details below"), its smaller icons before it scrolls, the pad's four directions in it; the time's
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

    /** a label's width: 12 px a letter (the view measures its own words) */
    private val lw: (AuraSheet.Group) -> Float = { it.word.length * 12f }

    @Test fun theDebuffsComeFirstGroupedByDispelType() {
        val e = AuraSheet.entries(buffs, debuffs)
        assertEquals("every aura once", 13, e.size)
        assertEquals("Magic, Poison, Curse, Disease, the rest; then yours, from others, the enchant, food & flasks, unknown",
            listOf(22, 26, 21, 24, 25, 23, 2, 6, 1, 100_016, 3, 4, 5), e.map { it.aura.id })
        assertEquals(listOf(AuraSheet.Group.MAGIC, AuraSheet.Group.POISON, AuraSheet.Group.CURSE, AuraSheet.Group.DISEASE,
            AuraSheet.Group.OTHER_DEBUFFS, AuraSheet.Group.MINE, AuraSheet.Group.OTHERS, AuraSheet.Group.ENCHANTS,
            AuraSheet.Group.CONSUMABLES, AuraSheet.Group.UNKNOWN), e.map { it.group }.distinct())
        assertTrue(AuraSheet.entries(emptyList(), emptyList()).isEmpty())
    }

    @Test fun theBuffsGroupsFollowTheUsersOrder() {
        assertEquals(AuraSheet.Group.ENCHANTS, AuraSheet.groupOf(aura(9, enchant = true, mine = true, kind = "food"), false))
        assertEquals("food and flasks before whose", AuraSheet.Group.CONSUMABLES, AuraSheet.groupOf(aura(9, mine = true, kind = "flask"), false))
        assertEquals(AuraSheet.Group.MINE, AuraSheet.groupOf(aura(9, mine = true), false))
        assertEquals(AuraSheet.Group.OTHERS, AuraSheet.groupOf(aura(9, mine = false), false))
        assertEquals("an older add-on says nothing: never guessed", AuraSheet.Group.UNKNOWN, AuraSheet.groupOf(aura(9), false))
        assertEquals("a debuff by its type alone", AuraSheet.Group.OTHER_DEBUFFS, AuraSheet.groupOf(aura(9, dispel = "Bleed", mine = true), true))
    }

    @Test fun theGridShowsEveryAuraAtOnceGroupsInline() {
        // the user's pick 2026-12-03 ("the icon grid on top with details below"): every icon in the grid's width, the groups inline
        val e = AuraSheet.entries(buffs, debuffs)
        val g = AuraSheet.grid(e, 1180f, 400f, lw)
        assertEquals("the biggest icons fit", 64f, g.size, 0f)
        assertEquals(e.map { it.aura.id }, g.cells.map { it.id })
        assertTrue("inside the width", g.cells.all { it.x >= 0f && it.x + it.size <= 1180f })
        assertTrue("within its box", g.height <= 400f)
        // each group's label over its first icon; groups share rows (fewer rows than groups), a gap between them
        assertEquals(e.map { it.group }.distinct(), g.labels.map { it.group })
        for (l in g.labels) assertEquals(l.x, g.cells.first { it.entry.group == l.group }.x, 0.01f)
        assertTrue("groups inline (${g.rowTops.size} rows)", g.rowTops.size < g.labels.size)
        // no two icons and no two labels overlap on a row
        for (r in g.rowTops.indices) {
            val xs = g.cells.filter { it.row == r }.sortedBy { it.x }
            xs.zipWithNext().forEach { (a, b) -> assertTrue(b.x >= a.x + a.size) }
            val ls = g.labels.filter { it.row == r }.sortedBy { it.x }
            ls.zipWithNext().forEach { (a, b) -> assertTrue("labels apart", b.x >= a.x + lw(a.group)) }
        }
    }

    @Test fun manyAurasShrinkTheIconsBeforeTheGridScrolls() {
        val many = (1..48).map { aura(it, mine = it % 2 == 0) }
        val few = AuraSheet.grid(AuraSheet.entries(many.take(8), emptyList()), 1180f, 300f, lw)
        assertEquals(64f, few.size, 0f)
        val g = AuraSheet.grid(AuraSheet.entries(many, emptyList()), 1180f, 350f, lw)
        assertEquals("one step smaller", AuraSheet.SIZES[1], g.size, 0f)
        assertTrue("still every aura in the box (${g.height})", g.height <= 350f)
        assertTrue("at 64 it did not fit", AuraSheet.layout(AuraSheet.entries(many, emptyList()), 1180f, 64f, lw).height > 350f)
        // more than even the smallest fits: the smallest, and it scrolls
        val huge = AuraSheet.grid(AuraSheet.entries((1..200).map { aura(it) }, emptyList()), 1180f, 300f, lw)
        assertEquals(AuraSheet.SIZES.last(), huge.size, 0f)
        assertTrue(huge.height > 300f)
        assertEquals("the scroll brings a low row in", huge.rowTops[5] + huge.rowH - 300f,
            AuraSheet.keepInView(huge, huge.cells.first { it.row == 5 }.id, 0f, 300f), 0.01f)
        assertEquals(huge.rowTops[1], AuraSheet.keepInView(huge, huge.cells.first { it.row == 1 }.id, 900f, 300f), 0.01f)
        assertEquals("in view: no scroll", 0f, AuraSheet.keepInView(huge, huge.cells.first().id, 0f, 300f), 0.01f)
    }

    @Test fun thePadWalksTheGridInFourDirections() {
        val e = AuraSheet.entries((1..30).map { aura(it, mine = true) }, emptyList())
        val g = AuraSheet.layout(e, 800f, 64f, lw)
        val perRow = g.cells.count { it.row == 0 }
        assertTrue("several rows ($perRow a row)", g.rowTops.size >= 3)
        // Left / Right along the order (on across a row's end), never past either end
        assertEquals(2, AuraSheet.move(g, 1, 1, 0)); assertEquals(1, AuraSheet.move(g, 2, -1, 0))
        assertNull(AuraSheet.move(g, 1, -1, 0)); assertNull(AuraSheet.move(g, 30, 1, 0))
        val endOfRow = g.cells.last { it.row == 0 }.id
        assertEquals("on across a row's end", g.cells.first { it.row == 1 }.id, AuraSheet.move(g, endOfRow, 1, 0))
        // Up / Down: the nearest icon of the row above / below
        val c = g.cells.first { it.row == 0 && it.x > 100f }
        val down = g.cell(AuraSheet.move(g, c.id, 0, 1))!!
        assertEquals(1, down.row); assertEquals(c.cx, down.cx, 1f)
        assertEquals(c.id, AuraSheet.move(g, down.id, 0, -1))
        assertNull("Up from the top row: none", AuraSheet.move(g, c.id, 0, -1))
        val last = g.cells.last()
        assertNull("Down from the last row: none (the details take the cursor)", AuraSheet.move(g, last.id, 0, 1))
        assertEquals("a cursor on a gone aura: the first", 1, AuraSheet.move(g, 999, 0, 1))
        assertNull(AuraSheet.move(AuraSheet.layout(emptyList(), 800f, 64f, lw), 1, 1, 0))
        // across a group boundary: Down from the debuffs' row lands in the buffs' row below
        val mixed = AuraSheet.layout(AuraSheet.entries((1..12).map { aura(it, mine = true) }, (40..51).map { aura(it, dispel = "Magic") }), 800f, 64f, lw)
        val d = mixed.cells.first { it.entry.debuff && it.row == 0 }
        val below = mixed.cell(AuraSheet.move(mixed, d.id, 0, 1))!!
        assertEquals(1, below.row)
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

    @Test fun theDetailsSayWhatItIsAndShowTheWholeTooltip() {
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
