package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QUESTIEDB'S ORE AND HERB SPOTS AS THE APP READS THEM (Quests.lua q86, 2026-12-21): the GROUP a spot comes in picks its picture on both maps
 * (UiKit.spawnSpot: the game's pickaxe or herb), never the kind's name. So a kind the app has never heard of (Forever's Poor Copper Vein) and
 * a spot past the document's thirty names (its bits 0) are ore and herbs like any other.
 */
class QdbNodesTest {
    private fun nodes(kinds: String, ore: String, herb: String = "") =
        QdbPins.nodes(JSONObject("""{"type":"qdbnodes","v":"q86","m":1412,"set":7,"kinds":[$kinds],"herb":[$herb],"ore":[$ore],"chest":[]}"""))!!

    @Test fun aNewKindAndANamelessSpotStayInTheirGroup() {
        val n = nodes(""""Copper Vein","Poor Copper Vein"""", "[0.305,0.4,1],[0.4125,0.8373,2],[0.5,0.5,3],[0.6,0.6,0]", "[0.44,0.8,0]")
        assertEquals(4, n.ore.size); assertEquals(1, n.herb.size)
        assertEquals(listOf(listOf("Copper Vein"), listOf("Poor Copper Vein"), listOf("Copper Vein", "Poor Copper Vein"), emptyList()),
            n.ore.map { QdbPins.names(n, it.mask) })
    }

    @Test fun theThirtiethKindIsTheLastBit() {
        val n = nodes((1..30).joinToString(",") { "\"Kind $it\"" }, "[0.1,0.1,536870912],[0.2,0.2,1073741823]")
        assertEquals(listOf("Kind 30"), QdbPins.names(n, n.ore[0].mask))
        assertEquals(30, QdbPins.names(n, n.ore[1].mask).size)
    }
}
