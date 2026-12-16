package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MORE BARS (issue 653), resumed: the press-and-hold hint ("Hold a skill to edit", the one-time note of the first + ever shown) on bars
 * 2 and 3. The decision, from the code: the hold it names WORKS there - a held skill on a More bar opens the wide edit on THAT bar
 * (HomeView.castEditHand: its own slots), and the drop's move / remove goes out with that bar's global slots (page-4 code 15, 9-16 /
 * 17-24) - so the hint stays on bars 2 and 3 and its words are already right; nothing in it is bar 1's alone (no layer, no "bar 1").
 * These pin each step of what the hint promises, on a More bar.
 */
class MoreCastBarsHoldHintTest {
    private val A = CastBarArrange
    private val P = CastStripModel.PADTAB

    /** cb24: bar 1 with slot 1; bar 2 with slots 1 and 3 (cells 25, 27); bar 3 empty */
    private val doc = CastStripModel.parse(JSONObject("""{"type":"castbar","v":"cb24","n":8,"any":1,"mac":1,"pp":[39,19],"xl":1,
        "e":[{"s":1,"id":403,"i":136048,"c":0}],
        "x":[{"b":2,"e":[{"s":1,"id":331,"i":136052,"c":25},{"s":3,"id":8042,"i":136026,"c":27}]}]}"""))!!
    private val bar2 = CastStripModel.xbar(doc, 2)!!
    private val bar3 = CastStripModel.xbar(doc, 3)!!

    @Test fun theFirstPlusOnAMoreBarShowsTheHint() {
        // a blank slot's first tap arms its + - the moment the one-time note shows (HomeView.castHoldHint) - on bars 2 and 3 as on bar 1
        for (b in listOf(bar2, bar3)) {
            val a = A.tap(b, 1, fight = false, party = false, locked = false)
            assertEquals(CastBarArrange.Act.Arm(1), a)
            assertTrue(A.holdHintNow(a, hinted = false))
            assertFalse("once ever, whichever bar showed it", A.holdHintNow(a, hinted = true))
        }
        // in a fight the + is refused with the fight's hint: no hold hint
        assertEquals(CastBarArrange.Act.Fight, A.tap(bar3, 1, fight = false, party = false, locked = true))
    }

    @Test fun theHoldItNamesWorksOnAMoreBar() {
        // a held skill lifts (the wide edit takes it): the More bar's own set, no layer hides it
        assertTrue(A.editable(bar2))
        assertEquals(listOf(0, 2), (0 until 8).filter { A.liftable(bar2, it) })
        assertTrue("a Party mode / fight look never hides a More bar's own slot", A.liftable(bar2, 0, fight = true, party = true))
        assertTrue("an empty slot never lifts", (0 until 8).none { A.liftable(bar3, it) })
        // its drop goes out for THAT bar: the global slot first (bar 2's slot 1 = 9), the slot within the bar second
        val edit = PadMapModel.page4(CastBarArrange.P4_EDIT)
        assertEquals(edit + listOf(P to 9, P to CastBarArrange.TO0 + 3), A.cells(CastBarArrange.Act.Move(0, 2), bar = 2))
        assertEquals(edit + listOf(P to 19, P to CastBarArrange.TO0), A.cells(CastBarArrange.Act.Remove(2), bar = 3))
        // bar 1's stay 1-8, unchanged
        assertEquals(edit + listOf(P to 1, P to CastBarArrange.TO0 + 3), A.cells(CastBarArrange.Act.Move(0, 2)))
    }

    @Test fun theWordsNameNoBar() {
        assertEquals("Hold a skill to edit", CastBarArrange.HOLD_HINT)
        assertFalse(CastBarArrange.HOLD_HINT.contains("1"))
    }

    private fun src(name: String): String = listOf(File(name), File("../$name"), File("../../$name")).first { it.isFile }.readText()

    @Test fun homeWiresTheHintAndTheHoldOnTheMoreBars() {
        val home = src("companion/app/src/main/java/com/jrees/wowcompanion/HomeView.kt")
        // the More bars' strips get the same + (the hint) and the same hand (the hold's wide edit) as bar 1's
        assertTrue(home.contains("for (st in xstrips) { st.onEdit = { a -> castEdit(st, a) }; st.onArm = { _ -> castHoldHint(st) } }"))
        assertTrue(home.contains("init { for (st in strips + xstrips) st.editHand = castEditHand }"))
        // and the hand edits the held bar's own slots, sending that bar's cells
        assertTrue(home.contains("if (xb > 1) { editFrom = from; CastStripModel.xbar(CastStripModel.Live.bar, xb)?.let { ed.update(it) } }"))
        assertTrue(home.contains("val cells = CastBarArrange.cells(a, b) ?: return"))
    }
}
