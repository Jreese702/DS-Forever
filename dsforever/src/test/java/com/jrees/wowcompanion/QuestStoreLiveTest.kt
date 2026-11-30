package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WHO IS ASKING, NOW (the user on test 1545: "the quests on the minimap take forever to update if it gets accepted it still shows on
 * the minimap for like 30 seconds"): the log document (0.25 s after the event) beats map.me (the next full snapshot, 15 s or more).
 */
class QuestStoreLiveTest {
    private fun me(on: Set<Int>, done: Set<Int> = emptySet()) = QuestStore.Me(10, 1, 1, on, done)

    @Test fun noLogDocumentYetMeansMapMe() {
        val m = me(setOf(1))
        assertSame(m, QuestStore.live(m, null, emptySet(), emptySet()))
    }

    @Test fun anAcceptedQuestHidesItsRecordedGiverAtOnce() {
        val stale = me(setOf(5))                                              // map.me from before the accept
        val now = QuestStore.live(stale, setOf(5, 700), setOf(5, 700), emptySet())
        assertFalse(QuestStore.offersRecorded(intArrayOf(700), now))
        assertTrue("before: the stale map.me still offered it", QuestStore.offersRecorded(intArrayOf(700), stale))
    }

    @Test fun anAbandonedQuestsGiverOffersItAgainAtOnce() {
        val stale = me(setOf(700))
        val now = QuestStore.live(stale, emptySet(), setOf(700), emptySet())
        assertTrue(QuestStore.offersRecorded(intArrayOf(700), now))
    }

    @Test fun aHandedInQuestCountsAsDoneUntilTheGameSaysSo() {
        val stale = me(setOf(700))
        val now = QuestStore.live(stale, emptySet(), setOf(700), setOf(700))
        assertFalse("no flash of the old \"!\"", QuestStore.offersRecorded(intArrayOf(700), now))
        assertTrue(700 in now.done)
    }

    @Test fun aHiddenQuestTheLogNeverListsKeepsMapMesWord() {
        val now = QuestStore.live(me(setOf(9, 5)), setOf(5), setOf(5), emptySet())
        assertEquals(setOf(9, 5), now.on)
    }
}
