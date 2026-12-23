package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The character picture's facts from the add-on (Character.lua c22, Bags.lua bags-look2): read when they come, harmless when they do not. */
class CharacterFigureTest {
    private fun who(json: String) = JSONObject("""{"type":"character","c":{"who":$json}}""")

    @Test fun raceSexHelmAndCloakAreRead() {
        val m = CharacterModel()
        m.update(who("""{"name":"A","race":"Skyborne","raceId":95,"sex":3,"helm":true,"cloak":false}"""))
        val w = m.who!!
        assertEquals(listOf<Any?>("Skyborne", 95, 3, true, false), listOf(w.race, w.raceId, w.sex, w.helm, w.cloak))
    }

    @Test fun anOlderAddOnLeavesThemUnknown() {
        val m = CharacterModel()
        m.update(who("""{"name":"A","race":"Orc","lvl":12}"""))
        val w = m.who!!
        assertEquals("Orc", w.race); assertEquals(12, w.level)
        assertNull(w.raceId); assertNull(w.sex); assertNull(w.helm); assertNull(w.cloak)
    }

    @Test fun whatTheGameHidesKeepsTheLastKnownForTheSameCharacterOnly() {
        val m = CharacterModel()
        m.update(who("""{"name":"A","raceId":2,"sex":2,"helm":false,"cloak":true}"""))
        m.update(who("""{"name":"A","cloak":false}"""))
        assertEquals(listOf<Any?>(2, 2, false, false), m.who!!.let { listOf(it.raceId, it.sex, it.helm, it.cloak) })
        m.update(who("""{"name":"B"}"""))
        assertNull(m.who!!.raceId); assertNull(m.who!!.helm)
    }

    @Test fun wrongKindsAreUnknown() {
        val m = CharacterModel()
        m.update(who("""{"name":"A","raceId":"x","sex":1,"helm":1,"cloak":"yes"}"""))
        assertEquals(listOf<Any?>(null, null, null, null), m.who!!.let { listOf(it.raceId, it.sex, it.helm, it.cloak) })
    }

    @Test fun theWornLooks() {
        val e = JSONObject("""{"slots":[{"slot":1,"id":100,"look":9001},{"slot":2,"id":7},{"slot":3},{"slot":5,"id":8,"look":0},
            {"slot":6,"id":9,"look":"x"},{"slot":16,"id":10,"look":77344}]}""")
        assertEquals(mapOf(1 to 9001, 16 to 77344), wornLooks(e))
        assertEquals(emptyMap<Int, Int>(), wornLooks(null))
        assertEquals(emptyMap<Int, Int>(), wornLooks(JSONObject("{}")))
    }

    @Test fun theLeftShouldersOwnLook() {
        fun of(rows: String) = wornLeftShoulder(JSONObject("""{"slots":[$rows]}"""))
        assertEquals(9103, of("""{"slot":1,"id":1},{"slot":3,"id":100,"look":9003,"look2":9103}"""))
        assertEquals("the right one shows the item's own", 9103, of("""{"slot":3,"id":100,"look2":9103}"""))
        for (r in listOf("", """{"slot":3,"id":100,"look":9003}""", """{"slot":3,"look2":5}""", """{"slot":3,"id":1,"look2":"x"}""", """{"slot":3,"id":1,"look2":0}""", """{"slot":5,"id":1,"look2":7}"""))
            assertNull(r, of(r))
        assertNull(wornLeftShoulder(null)); assertNull(wornLeftShoulder(JSONObject("{}")))
    }

    @Test fun theLoginsLogLine() {
        assertEquals("figure calls: race ok, sex ok, helm ok, cloak missing, looks 9 of 14, none 2, zero 2, secret 1", figureProbeLine(JSONObject(
            """{"type":"cap","probe":"figure","v":"c22","how":{"raceId":"ok","sex":"ok","helm":"ok","cloak":"missing"},
                "look":{"worn":14,"ok":9,"none":2,"zero":2,"secret":1,"reads":14}}""")))
        // only our own short words are written, never another string
        assertEquals("figure calls: race ?, sex ?, helm ?, cloak ?, looks ?", figureProbeLine(JSONObject(
            """{"type":"cap","probe":"figure","how":{"raceId":"Some Name","sex":"X"}}""")))
        assertNull(figureProbeLine(JSONObject("""{"type":"cap","probe":"trade"}""")))
    }
}
