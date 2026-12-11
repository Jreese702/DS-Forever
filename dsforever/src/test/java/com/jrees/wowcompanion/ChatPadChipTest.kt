package com.jrees.wowcompanion

import com.jrees.wowcompanion.ChatPad.Act
import com.jrees.wowcompanion.ChatPad.Board
import com.jrees.wowcompanion.ChatPad.Focus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue 693: the send-target chip left of the message bar is a controller stop only on the All tab (left from the field, where All, the
 * first tab, had nothing to its left); A opens its picker, up / down walk it, A picks, B closes it. On any other tab the chip is no stop
 * and left from the field changes the tab as before. The checklist (Select) is the All tab's only.
 */
class ChatPadChipTest {
    private fun scene(chip: Boolean = true, picker: Boolean = false, picks: Int = 5, pickNow: Int = 0, board: Board = Board.NONE,
                      filter: Boolean = true, menu: Boolean = false) =
        ChatPad.Scene(lines = 4, board = board, chip = chip, picker = picker, picks = picks, pickNow = pickNow, filter = filter, menu = menu)

    @Test fun leftFromTheFieldOntoTheChipOnAll() {
        val p = ChatPad()
        p.show(scene())
        assertEquals(listOf<Act>(Act.Glow), p.press("PADDLEFT", scene()))
        assertEquals(Focus.Chip, p.focus)
        p.press("PADDRIGHT", scene())
        assertEquals(Focus.Field, p.focus)
        // right from the field still changes the tab
        assertEquals(listOf<Act>(Act.Type(1)), p.press("PADDRIGHT", scene()))
    }

    @Test fun onAnotherTabTheChipIsNoStop() {
        val p = ChatPad()
        p.show(scene(chip = false))
        assertEquals(listOf<Act>(Act.Type(-1)), p.press("PADDLEFT", scene(chip = false)))
        assertEquals(Focus.Field, p.focus)
        p.focus = Focus.Chip
        p.settle(scene(chip = false))
        assertEquals("the cursor leaves an inert chip", Focus.Field, p.focus)
        p.focus = Focus.Chip
        assertFalse("A never opens a picker there", p.press("PAD1", scene(chip = false)).any { it is Act.Picker })
    }

    @Test fun aOpensThePickerOnAllsTargetAndAPicks() {
        val p = ChatPad()
        p.show(scene())
        p.press("PADDLEFT", scene())
        assertEquals(listOf<Act>(Act.Picker(true)), p.press("PAD1", scene(pickNow = 2)))
        assertEquals(Focus.Pick(2), p.focus)
        val open = scene(picker = true, pickNow = 2)
        assertFalse("B closes the picker first, never Home", p.leadsHome(open))
        p.press("PADDDOWN", open)
        assertEquals(Focus.Pick(3), p.focus)
        p.press("PADDDOWN", open); p.press("PADDDOWN", open)
        assertEquals("stops at its end", Focus.Pick(4), p.focus)
        assertEquals(listOf(Act.Target(4), Act.Picker(false)), p.press("PAD1", open))
        assertEquals(Focus.Chip, p.focus)
    }

    @Test fun bClosesThePickerOntoTheChip() {
        val p = ChatPad()
        p.focus = Focus.Pick(1)
        assertEquals(listOf<Act>(Act.Picker(false)), p.press("PAD2", scene(picker = true)))
        assertEquals(Focus.Chip, p.focus)
        // LB / RB with it open: the picker closes and the tab changes
        p.focus = Focus.Pick(1)
        assertEquals(listOf(Act.Picker(false), Act.Type(1)), p.press("PADRSHOULDER", scene(picker = true)))
    }

    @Test fun thePickerTakesTheCursorWhenItOpens() {
        val p = ChatPad()
        p.focus = Focus.Field
        p.settle(scene(picker = true, pickNow = 3))
        assertEquals(Focus.Pick(3), p.focus)
        p.settle(scene(picker = false))
        assertEquals(Focus.Chip, p.focus)
    }

    @Test fun theChipUnderTheKeyboardIsNoStop() {
        val p = ChatPad()
        p.focus = Focus.Chip
        p.settle(scene(board = Board.KEYS))
        assertEquals(Focus.Field, p.focus)
        // with quick chat up: left from the field to the chip, down from the chip into the tiles
        p.press("PADDLEFT", scene(board = Board.QUICK))
        assertEquals(Focus.Chip, p.focus)
        p.press("PADDDOWN", scene(board = Board.QUICK))
        assertTrue(p.focus is Focus.Quick)
    }

    @Test fun selectOpensTheChecklistOnlyOnAll() {
        val p = ChatPad()
        p.show(scene())
        assertEquals(emptyList<Act>(), p.press("PADBACK", scene(filter = false)))
        assertEquals(Focus.Field, p.focus)
        assertTrue(p.press("PADBACK", scene()).contains(Act.Menu(true)))
    }
}
