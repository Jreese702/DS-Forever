package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * THE LEGACY ROOM's model (feat/legacy-room; the user, 2026-12-08: "We need to develope the collection and legacy talent pages."): the
 * documents, the reward track, the wheel slice's grey line, the probe's once-per-run test-build rule, the pad cells and the hand-over.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LegacyModelTest {

    @Test fun parsesTheRoom() {
        val r = LegacyModel.parse(JSONObject(LegacyFixture.room(section = 1, staged = true)))
        assertNotNull(r); r!!
        assertTrue(r.unlocked)
        assertEquals(3, r.trees.size)
        assertEquals("Professions", r.trees[0].name)
        assertTrue(r.staged)
        assertEquals(12, r.renown)
        val t1 = LegacyModel.tree(r, 1)
        assertTrue(t1.isNotEmpty())
        assertTrue("top row first", t1.zipWithNext().all { (a, b) -> a.row!! < b.row!! || (a.row == b.row && a.col!! <= b.col!!) })
        val ch = LegacyModel.changes(r)
        assertEquals(listOf(LegacyFixture.STAGED_ID), ch.map { it.id })
        assertEquals(0, ch[0].from); assertEquals(1, ch[0].to)
        assertEquals("Legacy Points 12 / 40", LegacyModel.pointsLine(r))
        assertTrue(LegacyModel.arrows(r, 1).isNotEmpty())
    }

    @Test fun otherDocumentsAreNotTheRoom() {
        assertNull(LegacyModel.parse(JSONObject("""{"type":"talents","t":{}}""")))
        assertNull(LegacyModel.parseSel(JSONObject("""{"type":"legacy","l":{}}""")))
        assertNull(LegacyModel.parseAck(JSONObject("""{"type":"legacyack"}""")))
        val ack = LegacyModel.parseAck(JSONObject("""{"type":"legacyack","op":"add","ok":false,"why":"combat","id":5}"""))!!
        assertEquals("add", ack.op); assertFalse(ack.ok); assertEquals("combat", ack.why); assertEquals(5, ack.id)
        val ctl = LegacyModel.parseCtl(JSONObject("""{"type":"legacyctl","v":"c6","c":{"focus":"grid","sec":9,"box":"nope"}}"""))!!
        assertEquals("grid", ctl.focus); assertEquals(3, ctl.section); assertNull("only apply / undo boxes", ctl.box)
        val d = LegacyModel.parseSel(JSONObject(LegacyFixture.detail(LegacyFixture.STAGED_ID)))!!
        assertEquals(LegacyFixture.STAGED_ID, d.id); assertEquals(2, d.needs.size)
    }

    @Test fun lockedRoomGreysTheWheelSlice() {
        val locked = LegacyModel.parse(JSONObject(LegacyFixture.locked()))!!
        assertFalse(locked.unlocked)
        assertEquals(LegacyFixture.LOCK_LINE, LegacyModel.wheelOff(locked))
        val open = LegacyModel.parse(JSONObject(LegacyFixture.room()))!!
        assertNull(LegacyModel.wheelOff(open))
        assertNull("no document yet: the slice stays live (an older set opens the room, which then waits)", LegacyModel.wheelOff(null))
        val noLine = LegacyModel.parse(JSONObject("""{"type":"legacy","v":"l2","l":{"u":false}}"""))!!
        assertEquals(LegacyModel.LOCKED_FALLBACK, LegacyModel.wheelOff(noLine))

        val f = HomePauseModel.Flow()
        fun slice(): HomePauseModel.Slice? {
            f.reset()
            repeat(HomePauseModel.PAGES.size) { f.slices().firstOrNull { it?.key == HomePauseModel.LEGACY_KEY }?.let { return it }; f.turn(1) }
            return null
        }
        assertTrue("the slice is live", slice()!!.enabled)
        f.legacyOff = LegacyModel.wheelOff(locked)
        val s = slice()!!
        assertFalse(s.enabled); assertEquals(LegacyFixture.LOCK_LINE, s.offLine)
        assertEquals("LEGACY", s.room)
    }

    @Test fun rewardTrackFill() {
        val lv = listOf(5, 10, 20, 30)
        assertEquals(0f, LegacyModel.trackFill(emptyList(), 9), 0f)
        assertEquals(0.12f * 2 / 5, LegacyModel.trackFill(lv, 2), 1e-4f)
        assertEquals(0.12f, LegacyModel.trackFill(lv, 5), 1e-4f)
        assertEquals((0.38f + 0.63f) / 2f, LegacyModel.trackFill(lv, 15), 1e-4f)
        assertEquals(0.88f, LegacyModel.trackFill(lv, 30), 1e-4f)
        assertEquals("past the last card the fill stays on it", 0.88f, LegacyModel.trackFill(lv, 99), 1e-4f)
        assertEquals("two cards: the last reached is pos[1]", 0.38f, LegacyModel.trackFill(listOf(5, 10), 10), 1e-4f)
    }

    @Test fun probeOnlyInATestBuildOncePerRun() {
        assertTrue(LegacyModel.probeDue(testBuild = true, askedThisRun = false))
        assertFalse(LegacyModel.probeDue(testBuild = true, askedThisRun = true))
        assertFalse("never in a release", LegacyModel.probeDue(testBuild = false, askedThisRun = false))
    }

    @Test fun padCells() {
        val open = LegacyModel.opCells(LegacyModel.OP_OPEN)
        assertEquals(PadMapModel.page4(PadMapModel.P4_LEGACY) + (PadMapModel.ROW_PADTAB to 0), open)
        assertEquals(PadMapModel.ROW_PADTAB to LegacyModel.OP_PROBE, LegacyModel.opCells(LegacyModel.OP_PROBE).last())
        assertEquals(0, LegacyModel.cell(0, 0)); assertEquals(15, LegacyModel.cell(3, 3)); assertNull(LegacyModel.cell(4, 0))
        assertEquals(16, LegacyModel.catCell(0)); assertEquals(35, LegacyModel.catCell(19)); assertNull(LegacyModel.catCell(20))
        val all = PadMapModel.PAGE4_CODES.values.flatMap { it.toList() }
        assertEquals("page-4 codes stay apart", all.size, all.toSet().size)
        assertEquals("the user's pick \"Legacy gives back 4\": code 6 only", 6..6, PadMapModel.PAGE4_CODES["legacy"])
        // the 1610 merge: 7-10 went to the Collections room (the user: "Legacy keeps page-4 code 6 only; Collections owns 7-10")
        assertEquals("the Collections room owns 7-10", 7..10, PadMapModel.PAGE4_CODES["collections"])
        for (c in 7..10) assertTrue("code $c is not Legacy's", c !in PadMapModel.PAGE4_CODES["legacy"]!!)
    }

    @Test fun handOverOpensAndClosesTheLegacyPage() {
        val none = RoomHandOver.Held(spells = false, talentsPage = false)
        val onLegacy = RoomHandOver.Held(spells = true, talentsPage = false, legacyPage = true)
        val onTalents = RoomHandOver.Held(spells = true, talentsPage = true)
        assertEquals(listOf(RoomHandOver.Tap.LEGACY_OPEN), RoomHandOver.enter(RoomHandOver.Kind.OTHER, RoomHandOver.Kind.LEGACY, false, none))
        assertEquals("from Talents' door the page moves", listOf(RoomHandOver.Tap.LEGACY_OPEN), RoomHandOver.enter(RoomHandOver.Kind.TALENTS, RoomHandOver.Kind.LEGACY, false, onTalents))
        assertEquals(emptyList<RoomHandOver.Tap>(), RoomHandOver.enter(RoomHandOver.Kind.OTHER, RoomHandOver.Kind.LEGACY, false, onLegacy))
        assertEquals(listOf(RoomHandOver.Tap.LEGACY_CLOSE), RoomHandOver.leave(RoomHandOver.Kind.LEGACY, RoomHandOver.Kind.OTHER, false, onLegacy))
        assertEquals("to Talents the guest stays", emptyList<RoomHandOver.Tap>(), RoomHandOver.leave(RoomHandOver.Kind.LEGACY, RoomHandOver.Kind.TALENTS, false, onLegacy))
        assertEquals("the book opens anew off the Legacy page", listOf(RoomHandOver.Tap.SPELLS_OPEN), RoomHandOver.enter(RoomHandOver.Kind.LEGACY, RoomHandOver.Kind.SPELLBOOK, false, onLegacy))
        assertEquals(listOf(RoomHandOver.Tap.TALENTS_OPEN), RoomHandOver.enter(RoomHandOver.Kind.LEGACY, RoomHandOver.Kind.TALENTS, false, onLegacy))
    }
}
