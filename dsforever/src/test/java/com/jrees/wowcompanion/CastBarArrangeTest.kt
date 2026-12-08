package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * cb20 THE BAR'S OWN EDITS ON HOME (the user, 2026-12-06: "The tap + add skill and hold to move a skill"; the picks: "Tap an empty
 * slot's +", "Hold, then drag to a new slot", "Out of combat only"), the logic ([CastBarArrange]): the + slots, the gesture (tap /
 * scroll / hold to lift), the drop (swap, move, off the bar = remove), the cells sent (Book b100: 39, 38, 0, 15, slot, 20 + to), the
 * local preview, the fight's refusal and its hint, the edge scroll, Home's way back after the +'s put. tools/test_castbar_edit.py
 * proves the add-on half; CastBarEditShotsTest the real view.
 */
class CastBarArrangeTest {
    private fun bar(json: String) = CastStripModel.parse(JSONObject(json))!!
    private val A = CastBarArrange
    private val BOTH = CastStripModel.Side.BOTH
    private val L = CastStripModel.Side.LEFT

    /** slots 1, 2, 4 set; 3, 5-8 empty; slot 6 waiting (a fight's edit); fight slot 5 set; party slot 7 set */
    private val doc = """{"type":"castbar","v":"cb19","n":8,"any":1,"mac":1,"pick":8,"pp":[39,19],"fl":1,"show":1,"pl":1,"ps":1,"e":[
        {"s":1,"id":403,"i":136048,"c":0},{"s":2,"k":"item","id":118,"i":134829,"ct":7,"cons":1,"c":1},
        {"s":4,"k":"command","key":"TARGETNEARESTENEMY","i":132212,"c":3},{"s":6,"q":1}],
        "f":[{"s":5,"id":331,"i":136052,"c":13},{"s":1,"id":8042,"i":136026,"c":9}],
        "p":[{"s":7,"id":331,"i":136052,"c":23}]}"""

    @Test fun thePlusShowsOnlyWhereNothingShows() {
        val b = bar(doc)
        assertTrue(A.editable(b))
        assertEquals("the empty slots out of a fight (6 waits; 7 shows Party mode's only with Party mode on)", listOf(2, 4, 6, 7),
            (0 until 8).filter { A.plus(b, it) })
        assertEquals("Party mode on: slot 7 shows its party slot (no +)", listOf(2, 4, 7), (0 until 8).filter { A.plus(b, it, party = true) })
        assertEquals("a fight (Show on): slot 5 shows its fight slot (no +)", listOf(2, 6, 7), (0 until 8).filter { A.plus(b, it, fight = true) })
        val older = bar("""{"type":"castbar","v":"cb2b","n":12,"pick":12,"pp":[39,19],"e":[]}""")
        assertFalse("an add-on that takes no slot pick: no +", A.plus(older, 0))
        val spellsOnly = bar("""{"type":"castbar","v":"cb8","n":8,"pick":8,"pp":[39,19],"e":[]}""")
        assertFalse("nor one without the room's every-kind chooser (cb9)", A.plus(spellsOnly, 0))
        assertFalse(A.plus(null, 0))
    }

    @Test fun onlyTheShownOwnThingLifts() {
        val b = bar(doc)
        assertEquals(listOf(0, 1, 3), (0 until 8).filter { A.liftable(b, it) })
        assertEquals("a fight's slot 1 shows its fight thing: not lifted (the gestures act on the slot's own thing only)", listOf(1, 3),
            (0 until 8).filter { A.liftable(b, it, fight = true) })
        assertFalse("an empty slot", A.liftable(b, 2))
        assertFalse("a waiting slot", A.liftable(b, 5))
    }

    @Test fun aPlusTapOpensThePickerAndASetSlotStillCasts() {
        val b = bar(doc)
        // cb21: a blank slot's first tap shows its + (Arm), the second on that slot opens the chooser; another slot's + is no help
        assertEquals(CastBarArrange.Act.Arm(2), A.tap(b, 2, fight = false, party = false, locked = false))
        assertEquals(CastBarArrange.Act.Add(2), A.tap(b, 2, fight = false, party = false, locked = false, armed = 2))
        assertEquals(CastBarArrange.Act.Arm(2), A.tap(b, 2, fight = false, party = false, locked = false, armed = 4))
        assertEquals(2, A.armedAfter(CastBarArrange.Act.Arm(2)))
        assertEquals("the chooser opened: the + goes", -1, A.armedAfter(CastBarArrange.Act.Add(2)))
        assertEquals("a cast elsewhere: the + goes", -1, A.armedAfter(CastBarArrange.Act.Cast(0)))
        assertEquals("a fight: the hint, no + (armed or not)", CastBarArrange.Act.Fight, A.tap(b, 2, fight = true, party = false, locked = true, armed = 2))
        assertEquals(CastBarArrange.Act.Cast(0), A.tap(b, 0, fight = false, party = false, locked = false))
        assertEquals("a waiting slot: nothing", CastBarArrange.Act.None, A.tap(b, 5, fight = false, party = false, locked = false))
        // in a fight: a tap still casts; a + only the hint
        assertEquals(CastBarArrange.Act.Cast(0), A.tap(b, 0, fight = true, party = false, locked = true))
        assertEquals(CastBarArrange.Act.Fight, A.tap(b, 2, fight = true, party = false, locked = true))
        assertEquals("a fight slot over an empty slot casts in the fight", CastBarArrange.Act.Cast(4), A.tap(b, 4, fight = true, party = false, locked = true))
        assertTrue(A.locked(fighting = true, bar = b))
        assertTrue("the add-on's lockdown counts too", A.locked(false, bar(doc.replace("\"n\":8,", "\"n\":8,\"fight\":true,"))))
        assertFalse(A.locked(false, b))
        assertEquals("Not in a fight", A.FIGHT_HINT)
    }

    @Test fun theGesture() {
        val g = CastBarArrange.Gesture()
        // a quick tap
        g.down(2, 1000L)
        assertFalse(g.hold(1200L, liftable = true, locked = false))
        assertEquals(CastBarArrange.Gesture.Up.TAP, g.up())
        // a scroll before the hold: the strip's drag, never a lift
        g.down(2, 1000L)
        assertEquals(CastBarArrange.Gesture.Move.NONE, g.move(5f, 0f))
        assertEquals(CastBarArrange.Gesture.Move.SCROLL, g.move(CastStripModel.TAP_SLOP_PX + 1f, 0f))
        assertFalse("no lift once scrolling", g.hold(1600L, liftable = true, locked = false))
        assertEquals(CastBarArrange.Gesture.Up.NONE, g.up())
        // the hold: about 0.5 s, then it follows the finger and drops
        g.down(1, 1000L)
        assertFalse("not before 0.5 s", g.hold(1000L + A.HOLD_MS - 1, liftable = true, locked = false))
        assertTrue(g.hold(1000L + A.HOLD_MS, liftable = true, locked = false))
        assertTrue(g.lifted); assertEquals(1, g.slot)
        assertEquals(CastBarArrange.Gesture.Move.DRAG, g.move(200f, 0f))
        assertEquals(CastBarArrange.Gesture.Up.DROP, g.up())
        assertFalse(g.lifted)
        assertEquals("the user's 0.5 s", 500L, A.HOLD_MS)
        // a slot that cannot be lifted: the hold is nothing, the release is the tap
        g.down(2, 1000L)
        assertFalse(g.hold(1600L, liftable = false, locked = false))
        assertEquals(CastBarArrange.Gesture.Up.TAP, g.up())
    }

    @Test fun refusedInAFight() {
        val g = CastBarArrange.Gesture()
        g.down(0, 1000L)
        assertFalse("no lift in a fight", g.hold(1600L, liftable = true, locked = true))
        assertFalse(g.lifted)
        assertEquals("held and dragged in a fight: the hint (once), then the strip's own drag", CastBarArrange.Gesture.Move.HINT, g.move(60f, 0f))
        assertEquals(CastBarArrange.Gesture.Move.SCROLL, g.move(80f, 0f))
        assertEquals(CastBarArrange.Gesture.Up.NONE, g.up())
        g.down(0, 1000L)
        g.hold(1600L, liftable = true, locked = true)
        assertEquals("held in a fight and let go without moving: still the tap (it casts)", CastBarArrange.Gesture.Up.TAP, g.up())
        // the hint is short and fades
        assertEquals(0f, A.hintAlpha(-1L), 0f)
        assertEquals(1f, A.hintAlpha(A.HINT_IN_MS + 10L), 0f)
        assertTrue(A.hintAlpha(A.HINT_MS - 10L) in 0.001f..0.2f)
        assertEquals(0f, A.hintAlpha(A.HINT_MS), 0f)
        assertTrue("short: under 2 s", A.HINT_MS <= 2_000L)
    }

    @Test fun swapMoveAndRemove() {
        assertEquals(CastBarArrange.Act.Move(0, 3), A.drop(0, 3))
        assertEquals(CastBarArrange.Act.Remove(0), A.drop(0, -1))
        assertEquals("dropped on itself: nothing", CastBarArrange.Act.None, A.drop(2, 2))
        assertEquals(CastBarArrange.Act.None, A.drop(-1, 2))
        // the cells: padtab 39, 38, 0 (the fourth page), 15, the slot (1-8), then 20 + the slot it goes to / 20 off the bar
        val p = CastStripModel.PADTAB
        assertEquals(listOf(p to 39, p to 38, p to 0, p to 15, p to 1, p to 24), A.cells(CastBarArrange.Act.Move(0, 3)))
        assertEquals(listOf(p to 39, p to 38, p to 0, p to 15, p to 8, p to 21), A.cells(CastBarArrange.Act.Move(7, 0)))
        assertEquals(listOf(p to 39, p to 38, p to 0, p to 15, p to 3, p to 20), A.cells(CastBarArrange.Act.Remove(2)))
        assertNull(A.cells(CastBarArrange.Act.Add(2))); assertNull(A.cells(CastBarArrange.Act.Fight)); assertNull(A.cells(CastBarArrange.Act.Cast(1)))
        // no column twice in a row (TapPad's repeat guard) for any edit
        for (a in 0 until 8) for (b in -1 until 8) {
            val c = A.cells(A.drop(a, b)) ?: continue
            assertTrue("$a -> $b", c.zipWithNext().none { it.first == it.second })
            assertTrue(c.all { it.second in 0 until 40 })
        }
    }

    @Test fun thePreviewIsTheAddOnsOwnRule() {
        val b = bar(doc)
        val sw = A.preview(b, CastBarArrange.Act.Move(0, 1))
        assertEquals("a swap: slot 2 has Lightning Bolt", 403, sw.slots[1].id)
        assertEquals(CastStripModel.Kind.ITEM, sw.slots[0].kind); assertEquals(118, sw.slots[0].id)
        assertNull("no cell until the document says (nothing tapped meanwhile)", sw.slots[0].cell)
        assertNull(CastStripModel.tapCell(sw, 1))
        assertEquals("the fight layer untouched", b.fslots, sw.fslots)
        val mv = A.preview(b, CastBarArrange.Act.Move(3, 7))
        assertFalse(mv.slots[3].filled); assertEquals("TARGETNEARESTENEMY", mv.slots[7].key); assertEquals(7, mv.slots[7].index)
        val rm = A.preview(b, CastBarArrange.Act.Remove(0))
        assertFalse(rm.slots[0].filled); assertTrue(rm.slots[1].filled)
        assertEquals("an empty slot's move: as it was", b, A.preview(b, CastBarArrange.Act.Move(2, 0)))
        assertEquals(b, A.preview(b, CastBarArrange.Act.Add(2)))
    }

    @Test fun whereALiftedSlotLands() {
        val w = 1220f; val h = 130f
        for (i in 0 until 8) {
            val r = CastStripModel.slotBox(BOTH, i, w, h)
            assertEquals(i, A.dropAt(BOTH, (r.l + r.r) / 2f, (r.t + r.b) / 2f, w, h, 0f))
        }
        val r3 = CastStripModel.slotBox(BOTH, 3, w, h)
        assertEquals("between slots: the nearest", 3, A.dropAt(BOTH, r3.r + 2f, h / 2f, w, h, 0f))
        assertEquals("just over the edge: still the bar", 3, A.dropAt(BOTH, (r3.l + r3.r) / 2f, -A.OFF_SLACK + 1f, w, h, 0f))
        assertEquals("off the bar (above it): removed", -1, A.dropAt(BOTH, (r3.l + r3.r) / 2f, -60f, w, h, 0f))
        assertEquals(-1, A.dropAt(BOTH, w + 40f, h / 2f, w, h, 0f))
        // a scrolling strip: only the slots in view, at the scroll it is at
        val lw = 600f
        val o = CastStripModel.maxScroll(L, lw)
        val r7 = CastStripModel.slotBox(L, 7, lw, h, o)
        assertEquals(7, A.dropAt(L, (r7.l + r7.r) / 2f, h / 2f, lw, h, o))
        assertTrue(A.dropAt(L, 2f, h / 2f, lw, h, 0f) == 0)
        // the 2 x 2 cluster
        val g = CastStripModel.gridBox(2, 6, 300f, 300f)
        assertEquals(6, A.gridDropAt(2, (g.l + g.r) / 2f, (g.t + g.b) / 2f, 300f, 300f))
        assertEquals(-1, A.gridDropAt(2, 150f, -80f, 300f, 300f))
    }

    @Test fun theStripScrollsUnderALiftedSlotAtItsEdge() {
        val w = 600f
        val (wl, wr) = CastStripModel.window(w)
        assertTrue("at the left edge: toward slot 1", A.edgeScroll(L, w, wl + 2f, 16f) < 0f)
        assertTrue("at the right edge: toward slot 8", A.edgeScroll(L, w, wr - 2f, 16f) > 0f)
        assertEquals("in the middle: still", 0f, A.edgeScroll(L, w, w / 2f, 16f), 0f)
        assertEquals("BOTH never scrolls", 0f, A.edgeScroll(BOTH, 1220f, 5f, 16f), 0f)
        assertEquals("off the bar: still", 0f, A.edgeScroll(L, w, wr - 2f, 16f, onBar = false), 0f)
        assertTrue("faster nearer the edge", A.edgeScroll(L, w, wr - 2f, 16f) > A.edgeScroll(L, w, wr - A.EDGE_W + 5f, 16f))
    }

    // ---------------------------------------------------------------- cb22 THE WIDE BAR (edit in place, no page)

    private val pw = 1240f
    private val ph = 960f
    private fun placed(side: CastStripModel.Side) = CastStripModel.place(side, pw, ph, 8f)!!

    @Test fun aHalfBarGoesFullSizeInPlace() {
        for (side in listOf(CastStripModel.Side.LEFT, CastStripModel.Side.RIGHT)) {
            val bar = placed(side)
            val lay = CastBarArrange.EditLay(pw, ph, bar)
            assertEquals("$side: its own row and height", bar.t, lay.wide.t, 0f); assertEquals(bar.b, lay.wide.b, 0f)
            assertEquals("$side: the whole width, the bar's own edge margin both sides", 8f, lay.wide.l, 0.01f)
            assertEquals(pw - 8f, lay.wide.r, 0.01f)
            val slots = (0 until 8).map { lay.slot(it) }
            assertTrue("$side: all eight in one row on the wide bar", slots.all { it.l >= lay.wide.l && it.r <= lay.wide.r && it.t >= lay.wide.t && it.b <= lay.wide.b })
            assertEquals(1, slots.map { it.t }.toSet().size)
            for (i in 0 until 7) assertTrue("in order, apart", slots[i].r <= slots[i + 1].l)
            val narrow = CastStripModel.slotBox(side, 0, bar.w, bar.h)
            assertTrue("$side: slots no smaller than the half bar's (${slots[0].w} vs ${narrow.w})", slots[0].w >= narrow.w - 0.5f)
            assertTrue("the can just above the bar, clear of it", lay.trash.b < lay.wide.t && lay.trash.b > lay.wide.t - 60f)
            assertTrue("Done on the can's row, apart from it", lay.done.l > lay.trash.r && lay.done.b < lay.wide.t)
        }
        // a Split's two halves together, and BOTH: already the whole width (no slide)
        val both = placed(CastStripModel.Side.BOTH)
        assertEquals(both, CastBarArrange.EditLay(pw, ph, both).wide)
        // a bar at the page's top: the can goes under it
        val top = CastStripModel.Box(8f, 8f, pw / 2f - 4f, 140f)
        val lt = CastBarArrange.EditLay(pw, ph, top)
        assertTrue(lt.trash.t > lt.wide.b && lt.done.t > lt.wide.b)
    }

    @Test fun aHeldSkillDropsIntoASlotTheTrashOrNowhere() {
        val lay = CastBarArrange.EditLay(pw, ph, placed(CastStripModel.Side.LEFT))
        fun mid(b: CastStripModel.Box) = (b.l + b.r) / 2f to (b.t + b.b) / 2f
        for (i in 0 until 8) { val (x, y) = mid(lay.slot(i)); assertEquals(i, lay.target(x, y)) }
        val (tx, ty) = mid(lay.trash)
        assertEquals(A.TRASH, lay.target(tx, ty))
        assertEquals("high on the page: nowhere", A.NOWHERE, lay.target(pw / 2f, 40f))
        assertEquals("beside the can: nowhere", A.NOWHERE, lay.target(lay.trash.l - 120f, ty))
        assertTrue("the wide bar, the can and Done are the edit's; elsewhere ends it", lay.onEdit(pw - 40f, mid(lay.slot(7)).second) &&
            lay.onEdit(tx, ty) && !lay.onEdit(pw / 2f, 40f))
        // a held slot 1 (index 0): onto empty slot 3 = a move, onto set slot 2 = a swap (the add-on's CB.move does both)
        assertEquals(CastBarArrange.Act.Move(0, 2), A.editDrop(0, 2))
        assertEquals(CastBarArrange.Act.Move(0, 1), A.editDrop(0, 1))
        val b = bar(doc)
        val swapped = A.preview(b, A.editDrop(0, 1))
        assertEquals("the swap shown at once: 2 has 1's spell", 403, swapped.slots[1].id)
        assertEquals("... and 1 has 2's item", 118, swapped.slots[0].id)
        val moved = A.preview(b, A.editDrop(0, 2))
        assertEquals(403, moved.slots[2].id); assertFalse(moved.slots[0].filled)
        assertEquals("the trash: off the bar", CastBarArrange.Act.Remove(0), A.editDrop(0, A.TRASH))
        assertEquals("nowhere: nothing changes", CastBarArrange.Act.None, A.editDrop(0, A.NOWHERE))
        assertEquals("its own slot: nothing", CastBarArrange.Act.None, A.editDrop(0, 0))
        assertEquals(CastBarArrange.Act.None, A.editDrop(-1, 3))
        // the same codes as the bar's own edits (Book b100): nothing new for the add-on
        assertEquals(A.cells(CastBarArrange.Act.Move(0, 1)), PadMapModel.page4(15) + listOf(CastStripModel.PADTAB to 1, CastStripModel.PADTAB to 22))
        assertEquals(A.cells(CastBarArrange.Act.Remove(0)), PadMapModel.page4(15) + listOf(CastStripModel.PADTAB to 1, CastStripModel.PADTAB to 20))
    }

    @Test fun theHeldSkillShrinksOverTheTrash() {
        assertEquals(A.LIFT_SCALE, A.liftScale(null), 0f)
        assertEquals(A.LIFT_SCALE, A.liftScale(0L), 0f)
        assertEquals(A.TRASH_SCALE, A.liftScale(A.TRASH_SHRINK_MS), 1e-4f)
        assertEquals(A.TRASH_SCALE, A.liftScale(A.TRASH_SHRINK_MS * 5), 1e-4f)
        assertTrue("small enough that the can shows round it", A.TRASH_SCALE * 112f < CastBarArrange.EditLay.TRASH_H * 0.5f)
    }

    @Test fun theSlideRunsBothWays() {
        assertEquals(0f, A.slide(0L, true), 0f); assertEquals(1f, A.slide(A.SLIDE_MS, true), 0f)
        assertEquals(1f, A.slide(0L, false), 0f); assertEquals(0f, A.slide(A.SLIDE_MS + 50L, false), 0f)
        val mid = A.slide(A.SLIDE_MS / 2, true)
        assertTrue("eased out: past half way at half time", mid > 0.5f && mid < 1f)
        val a = CastStripModel.Box(0f, 0f, 10f, 10f); val z = CastStripModel.Box(100f, 200f, 300f, 400f)
        assertEquals(a, A.lerp(a, z, 0f)); assertEquals(z, A.lerp(a, z, 1f))
        assertEquals(CastStripModel.Box(50f, 100f, 155f, 205f), A.lerp(a, z, 0.5f))
    }

    @Test fun homeComesBackOnceThePlusPutLands() {
        assertTrue(A.addDone(3, "put", true, 3, false))
        assertFalse("another slot", A.addDone(3, "put", true, 4, false))
        assertFalse("refused", A.addDone(3, "put", false, 3, false))
        assertFalse("a layer's put", A.addDone(3, "put", true, 3, true))
        assertFalse("not a put", A.addDone(3, "clear", true, 3, false))
        assertFalse("no + waiting", A.addDone(0, "put", true, 0, false))
    }

    /** the strip writes no words: the hint is Home's ("Not in a fight", translated); no new add-on edit kind beyond the bar's own */
    @Test fun theHintIsHomesAndTranslated() {
        val dir = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { java.io.File(it) }.first { it.isDirectory }
        val v = java.io.File(dir, "CastStripView.kt").readText()
        assertFalse(v.contains("Tr.t(")); assertFalse(v.contains("drawCircle")); assertFalse(v.contains("saveLayerAlpha"))
        val home = java.io.File(dir, "HomeView.kt").readText()
        assertTrue(home.contains("castHint(from, CastBarArrange.FIGHT_HINT)") && home.contains("val text = Tr.t(words)"))
        val i18n = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { java.io.File(it) }.first { it.isDirectory }
        for (l in listOf("es", "fr")) {
            Tr.load(l, java.io.File(i18n, "$l.json").readText(Charsets.UTF_8))
            assertTrue(l, Tr.t(A.FIGHT_HINT, l) != A.FIGHT_HINT)
            assertTrue("$l: the edit page's line", Tr.t(A.EDIT_HINT, l) != A.EDIT_HINT)            // cb21
            assertTrue("$l: the one-time hint", Tr.t(A.HOLD_HINT, l) != A.HOLD_HINT)          // cb23
        }
    }
    /** cb23 (the user's pick 2026-12-08, "Same edit there too"): the corner bar's full size = Home's BOTH bar, foot on the corner's foot */
    @Test fun theCornerWidensToTheFullBar() {
        val w = 1920f; val h = 1080f; val gap = 12f
        val corner = CastStripModel.Box(1500f, 800f, 1900f, 1060f)
        val wide = A.cornerWide(w, h, corner, gap)
        val p = CastStripModel.place(BOTH, w, h, gap)!!
        assertEquals(gap, wide.l, 0.01f)
        assertEquals(w - gap, wide.r, 0.01f)
        assertEquals(corner.b, wide.b, 0.01f)
        assertEquals(p.b - p.t, wide.b - wide.t, 0.01f)
        assertTrue("never above the page's top", A.cornerWide(w, h, CastStripModel.Box(0f, 0f, 10f, 5f), gap).t >= 0f)
    }

    /** cb23 (the user's pick 2026-12-08, "One-time hint"): only the first + ever, never again */
    @Test fun theHoldHintShowsOnce() {
        assertTrue(A.holdHintNow(CastBarArrange.Act.Arm(2), hinted = false))
        assertFalse(A.holdHintNow(CastBarArrange.Act.Arm(2), hinted = true))
        assertFalse(A.holdHintNow(CastBarArrange.Act.Add(2), hinted = false))
        assertFalse(A.holdHintNow(CastBarArrange.Act.None, hinted = false))
    }
}
