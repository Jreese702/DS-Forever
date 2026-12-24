package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * READ ALOUD's rules (the owner, 2026-12-23: "A speaker button on quests in the Quests room (X) and at the NPC (Y). It appears only when
 * the quest has a recording, and turns into Stop while reading."): the state said by the add-ons, the cells, X in the Quests room.
 */
class SpokenAloudTest {
    @Test fun theStateIsTheAddonsWord() {
        assertEquals(SpokenAloud.State.NONE, SpokenAloud.state(null))
        assertEquals("an older add-on, or no recording", SpokenAloud.State.NONE, SpokenAloud.state(JSONObject("""{"id":33}""")))
        assertEquals(SpokenAloud.State.READY, SpokenAloud.state(JSONObject("""{"spk":1}""")))
        assertEquals(SpokenAloud.State.READING, SpokenAloud.state(JSONObject("""{"spk":2}""")))
    }

    @Test fun thePairOfCells() {
        fun pad(n: Int) = JSONObject("""{"rows":{"qpick":3,"pfocus":9},"sizes":{"qpick":40,"pfocus":$n}}""")
        assertEquals(listOf("qpick" to 5, "pfocus" to 33), SpokenAloud.cells(pad(36), 5))
        assertNull("an add-on before q87", SpokenAloud.cells(pad(33), 5))
        assertNull("no column", SpokenAloud.cells(pad(36), -1))
        assertNull("no pad", SpokenAloud.cells(null, 5))
        assertEquals("the NPC page's cell is on Quests' row", "pfocus", InteractRows.of(SpokenAloud.PAGE))
    }

    @Test fun xReadsTheSelectedQuestOnly() {
        val c = QuestCursor()
        val ids = listOf(33, 7)
        assertEquals(QuestCursor.Do.Read, c.key("PAD3", ids, 33, false, read = true))
        assertEquals("no recording: nothing", QuestCursor.Do.Nothing, c.key("PAD3", ids, 33, false))
        assertEquals("not in this list", QuestCursor.Do.Nothing, c.key("PAD3", ids, 99, false, read = true))
        assertEquals("on the rewards: nothing", QuestCursor.Do.Nothing, c.key("PAD3", ids, 33, false, reward = 0, rewards = 2, read = true))
    }

    @Test fun aRefusalInPlainWords() {
        assertEquals("Spoken could not play it", SpokenAloud.refused("Spoken could not play it"))
        assertEquals("No recording", SpokenAloud.refused("No recording"))
        assertEquals("Refused: stale", SpokenAloud.refused("stale"))
    }
}
