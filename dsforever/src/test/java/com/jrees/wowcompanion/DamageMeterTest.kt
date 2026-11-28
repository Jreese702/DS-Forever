package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home's damage meter, off-device (a player, 2026-11-08): the `dmeter` documents as the add-on sends them (the meter block at the end
 * of Character's Auras.lua, d5; these are tools/test_dmeter.py's own outputs), the model Home keeps, the tap's steps, the module's size
 * and the words of its place in the three languages.
 */
class DamageMeterTest {
    private val fight = """{"dur":42,"me":{"d":300,"hd":38,"ht":1500,"n":3,"r":2,"t":12000},"st":"fight","type":"dmeter","v":"d5"}"""
    private val lag = """{"dur":42,"g":[{"c":"SHAMAN","d":310,"me":true,"n":"Korvash","r":2,"t":15000}],""" +
        """"h":[{"c":"SHAMAN","d":38,"me":true,"n":"Korvash","r":2,"t":1500}],"hid":3,""" +
        """"me":{"d":310,"hd":38,"ht":1500,"n":3,"r":2,"t":15000},"st":"done","type":"dmeter","v":"d5"}"""
    private val done = """{"dur":42,"g":[{"c":"WARRIOR","d":714,"n":"Grimtusk","r":1,"s":54,"t":30000},""" +
        """{"c":"SHAMAN","d":310,"me":true,"n":"Korvash","r":2,"s":27,"t":15000},{"c":"MAGE","d":214,"n":"Ellie-Stormrage","r":3,"s":16,"t":9000},""" +
        """{"d":29,"n":"Wolf","r":4,"s":2,"t":1200}],"h":[{"c":"PRIEST","d":524,"n":"Mender","r":1,"s":94,"t":22000},""" +
        """{"c":"SHAMAN","d":38,"me":true,"n":"Korvash","r":2,"s":6,"t":1500}],""" +
        """"me":{"d":310,"hd":38,"ht":1500,"n":5,"r":2,"t":15000},"st":"done","type":"dmeter","v":"d5"}"""
    private val solo = """{"dur":42,"g":[{"c":"WARRIOR","d":125,"me":true,"n":"Korvash","r":1,"s":100,"t":5000}],""" +
        """"me":{"d":125,"n":1,"r":1,"t":5000},"st":"done","type":"dmeter","v":"d5"}"""

    private fun doc(s: String) = DamageMeter.parse(JSONObject(s))!!

    @Test fun inAFightOnlyYourOwnRow() {
        val d = doc(fight)
        assertEquals(DamageMeter.State.FIGHT, d.state)
        assertEquals(DamageMeter.Me(dps = 300, total = 12000, hps = 38, healTotal = 1500, place = 2, of = 3), d.me)
        assertTrue(d.damage.isEmpty() && d.healing.isEmpty())
        assertEquals("d5", d.v)
        // the fight's first line (sent on the edge, before a read): no numbers yet
        val edge = doc("""{"st":"fight","type":"dmeter","v":"d5"}""")
        assertNull(edge.me)
        assertEquals(DamageMeter.ONE, DamageMeter.height(edge, DamageMeter.Page.DAMAGE, false))
    }

    /** the Thor's fight (2026-11-28, d5): the game hides your own numbers too, so the line is your place and the fight's length */
    @Test fun inAFightOnTheThorYourPlaceAndTheClock() {
        val d = doc("""{"dur":12,"me":{"n":5,"r":2},"st":"fight","type":"dmeter","v":"d5"}""")
        assertEquals(DamageMeter.State.FIGHT, d.state)
        assertEquals(DamageMeter.Me(dps = null, total = null, hps = null, healTotal = null, place = 2, of = 5), d.me)
        assertEquals(12, d.seconds)
        assertEquals("0:12", DamageMeter.clock(d.seconds!!))
        assertEquals("2nd of 5", DamageMeter.ownWords(d.me))
        assertEquals("2.º de 5", DamageMeter.ownWords(d.me, "es"))
        assertEquals(DamageMeter.ONE, DamageMeter.height(d, DamageMeter.Page.DAMAGE, false))
        // solo: "1st of 1" says nothing, so the line is the fight and its length alone
        val solo = doc("""{"dur":7,"me":{"n":1,"r":1},"st":"fight","type":"dmeter","v":"d5"}""")
        assertNull(DamageMeter.placeOf(solo.me))
        assertEquals("", DamageMeter.ownWords(solo.me))
        // a client that reads your row plain: its numbers too
        assertEquals("300 DPS  ·  2nd of 3  ·  38 HPS", DamageMeter.ownWords(doc(fight).me))
    }

    @Test fun afterTheFightTheGroup() {
        val d = doc(done)
        assertEquals(DamageMeter.State.DONE, d.state)
        assertEquals(42, d.seconds)
        assertEquals(0, d.hidden)
        assertEquals(listOf("Grimtusk", "Korvash", "Ellie", "Wolf"), d.damage.map { it.name })     // a player's realm dropped
        assertEquals(listOf("WARRIOR", "SHAMAN", "MAGE", null), d.damage.map { it.cls })
        assertEquals(listOf(714L, 310L, 214L, 29L), d.damage.map { it.perSec })
        assertEquals(listOf(30000L, 15000L, 9000L, 1200L), d.damage.map { it.total })
        assertEquals(listOf(54, 27, 16, 2), d.damage.map { it.share })
        assertEquals(listOf(false, true, false, false), d.damage.map { it.me })
        assertEquals(listOf(1, 2, 3, 4), d.damage.map { it.place })
        assertEquals(listOf("Mender", "Korvash"), d.healing.map { it.name })
        assertEquals(DamageMeter.Me(310, 15000, 38, 1500, 2, 5), d.me)
    }

    @Test fun rowsStillSecretHaveNoShare() {
        val d = doc(lag)
        assertEquals(3, d.hidden)
        assertEquals(listOf("Korvash"), d.damage.map { it.name })
        assertTrue(d.damage.all { it.share == null } && d.healing.all { it.share == null })
    }

    @Test fun noMeterNoModule() {
        val none = doc("""{"st":"none","type":"dmeter","v":"d5"}""")
        val off = doc("""{"st":"off","type":"dmeter","v":"d5","why":"api"}""")
        assertEquals(DamageMeter.State.NONE, none.state)
        assertEquals(DamageMeter.State.OFF, off.state)
        assertEquals("api", off.why)
        for (d in listOf(none, off, null)) for (fold in listOf(true, false))
            assertEquals(0f, DamageMeter.height(d, DamageMeter.Page.DAMAGE, fold))
        assertNull(DamageMeter.parse(JSONObject("""{"type":"auras","st":"done"}""")))
        assertNull(DamageMeter.parse(JSONObject("""{"type":"dmeter","st":"later"}""")))
        // a row with nothing readable still parses (a name the add-on could not read is "?")
        val odd = doc("""{"st":"done","type":"dmeter","g":[{"r":1,"t":10}],"hid":-2}""")
        assertEquals("?", odd.damage.single().name)
        assertEquals(0, odd.hidden)
    }

    @Test fun replayedFightLineIsNotTaken() {
        val live = DamageMeterLive()
        assertFalse(live.note(JSONObject(fight), current = false))           // the log read again at the app's start: an old fight
        assertNull(live.doc)
        assertTrue(live.note(JSONObject(done), current = false))             // the last fight's result is fine from a replay
        assertFalse(live.note(JSONObject(done), current = true))             // the same again: nothing to redraw
        live.page = DamageMeter.Page.HEALING
        assertTrue(live.note(JSONObject(fight), current = true))
        assertEquals(DamageMeter.Page.DAMAGE, live.page)                       // a new fight goes back to the damage list
        assertFalse(live.note(JSONObject("""{"type":"pvp"}"""), current = true))
    }

    @Test fun aTapSteps() {
        val d = doc(done)
        var view = DamageMeter.Page.DAMAGE to false
        val seen = ArrayList<Pair<DamageMeter.Page, Boolean>>()
        repeat(4) { view = DamageMeter.next(d, view.first, view.second); seen += view }
        assertEquals(listOf(DamageMeter.Page.HEALING to false, DamageMeter.Page.DAMAGE to true, DamageMeter.Page.DAMAGE to false,
            DamageMeter.Page.HEALING to false), seen)
        // nobody healed: Damage <-> folded
        val s = doc(solo)
        assertEquals(DamageMeter.Page.DAMAGE to true, DamageMeter.next(s, DamageMeter.Page.DAMAGE, false))
        assertEquals(DamageMeter.Page.DAMAGE to false, DamageMeter.next(s, DamageMeter.Page.DAMAGE, true))
        assertEquals(DamageMeter.Page.DAMAGE, DamageMeter.pageOf(s, DamageMeter.Page.HEALING))
        // in a fight it is one line: a tap changes nothing
        assertEquals(DamageMeter.Page.HEALING to false, DamageMeter.next(doc(fight), DamageMeter.Page.HEALING, false))
    }

    @Test fun theModulesSize() {
        val d = doc(done)
        val one = DamageMeter.PAD + DamageMeter.LINE + DamageMeter.PAD
        assertEquals(one, DamageMeter.ONE)
        assertEquals(one + 4 * DamageMeter.ROW, DamageMeter.height(d, DamageMeter.Page.DAMAGE, false))
        assertEquals(one + 2 * DamageMeter.ROW, DamageMeter.height(d, DamageMeter.Page.HEALING, false))
        assertEquals(one, DamageMeter.height(d, DamageMeter.Page.DAMAGE, true))
        assertEquals(one, DamageMeter.height(doc(fight), DamageMeter.Page.DAMAGE, false))
        assertEquals(4, DamageMeter.rowsFit(one + 4 * DamageMeter.ROW))
        assertEquals(3, DamageMeter.rowsFit(242f))
        assertEquals(0, DamageMeter.rowsFit(one))
    }

    /** what Home asks the solver for: nothing while Settings' switch is Off (the default) or the game's meter is empty; Edit Home's
     *  stand-in is one line at the least, so the widget can be placed before any fight */
    @Test fun theHeightHomeAsksFor() {
        val d = doc(done)
        val full = DamageMeter.height(d, DamageMeter.Page.DAMAGE, false)
        for (editing in listOf(false, true)) assertEquals(0f, DamageMeter.wanted(false, d, DamageMeter.Page.DAMAGE, false, editing))
        assertEquals(full, DamageMeter.wanted(true, d, DamageMeter.Page.DAMAGE, false, editing = false))
        assertEquals(full, DamageMeter.wanted(true, d, DamageMeter.Page.DAMAGE, false, editing = true))
        assertEquals(0f, DamageMeter.wanted(true, null, DamageMeter.Page.DAMAGE, false, editing = false))
        assertEquals(DamageMeter.ONE, DamageMeter.wanted(true, null, DamageMeter.Page.DAMAGE, false, editing = true))
        assertEquals(DamageMeter.ONE, DamageMeter.wanted(true, doc("""{"st":"none","type":"dmeter"}"""), DamageMeter.Page.DAMAGE, false, true))
    }

    @Test fun aRaidShowsTheTopAndYou() {
        val rows = (1..12).map { DamageMeter.Row(it, "P$it", "ROGUE", 100L - it, 1000L - it, me = it == 9, share = null) }
        assertEquals(listOf(1, 2, 3, 4, 9), DamageMeter.shown(rows).map { it.place })
        assertEquals(listOf(1, 2, 3, 4, 5), DamageMeter.shown(rows.map { it.copy(me = it.place == 3) }).map { it.place })
        val ten = (1..10).joinToString(",") { "{\"r\":$it,\"n\":\"P$it\",\"c\":\"MAGE\",\"d\":1,\"t\":${100 - it}}" }
        val big = "{\"st\":\"done\",\"type\":\"dmeter\",\"g\":[$ten]}"
        assertEquals(DamageMeter.ONE + DamageMeter.MAX_SHOWN * DamageMeter.ROW, DamageMeter.height(doc(big), DamageMeter.Page.DAMAGE, false))
    }

    @Test fun numbersTheMetersWay() {
        assertEquals(listOf("0", "845", "1.2k", "30.0k", "99.9k", "123k", "1.2M", "45.7M", "250M", "-1.5k"),
            listOf(0L, 845L, 1234L, 30_000L, 99_949L, 123_456L, 1_234_567L, 45_678_901L, 250_000_000L, -1_500L).map { DamageMeter.short(it) })
        assertEquals(listOf("0:42", "3:05", "61:00"), listOf(42, 185, 3660).map { DamageMeter.clock(it) })
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "111th"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 111).map { DamageMeter.ordinal(it) })
        assertEquals("Ellie", DamageMeter.name("Ellie-Stormrage", player = true))
        assertEquals("Spirit-Wolf", DamageMeter.name("Spirit-Wolf", player = false))    // not a player: left whole
    }

    /** your place in the page's language: each one's own ordinal (no Tr template could hold it) */
    @Test fun thePlaceInThreeLanguages() {
        assertEquals("2nd of 5", DamageMeter.place(2, 5))
        assertEquals("2.º de 5", DamageMeter.place(2, 5, "es"))
        assertEquals("1er sur 5", DamageMeter.place(1, 5, "fr"))
        assertEquals("3e sur 5", DamageMeter.place(3, 5, "fr"))
        assertEquals("11th of 12", DamageMeter.place(11, 12, "en"))
    }
}
