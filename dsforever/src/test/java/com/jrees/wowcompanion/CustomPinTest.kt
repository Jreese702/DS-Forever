package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * THE CUSTOM PIN (the user, 2026-11-30: "On both maps I want to be able to press A in an empty space to set and focus a custom pin. I
 * want it to add it to my tracker list kind of like the polestar objective and be able to clear it if needed. It should also auto
 * clear itself when I get close to it"): the model, A on an empty spot against A on a thing, the auto-clear's reach, the kept pin per
 * character, and its row in both tracker lists with its keys.
 */
class CustomPinTest {
    private val kept = HashMap<String, String>()
    private val store = object : CustomPin.Store {
        override fun get(k: String): String? = kept[k]
        override fun put(k: String, v: String?) { if (v == null) kept.remove(k) else kept[k] = v }
    }
    private fun pin(wx: Double = -9000.0, wy: Double = 300.0, cont: Int = 0, zone: String = "Elwynn Forest") =
        CustomPin.Pin(cont, wx, wy, 1429, 0.42, 0.61, zone, 1L)

    @Before fun fresh() { CustomPin.reset(store); CustomPin.character("Thrall-Silvermoon") }
    @After fun done() { CustomPin.reset() }

    @Test fun aNewPinReplacesTheOldOneAndIsFocused() {
        assertNull(CustomPin.pin)
        CustomPin.set(pin(wx = -9000.0))
        assertTrue(CustomPin.focused)
        val v = CustomPin.version
        CustomPin.set(pin(wx = -8000.0))
        assertEquals("one pin: the new one", -8000.0, CustomPin.pin!!.wx, 0.0)
        assertTrue(CustomPin.version > v)
        CustomPin.focus(false)
        assertFalse(CustomPin.focused)
        assertNotNull("unfocused, still there", CustomPin.pin)
        CustomPin.clear()
        assertNull(CustomPin.pin)
        assertFalse(CustomPin.focused)
        CustomPin.focus(true)
        assertFalse("no pin, no focus", CustomPin.focused)
    }

    @Test fun aOnAnEmptySpotSetsOnAThingKeepsTodaysOnThePinClears() {
        assertEquals(CustomPin.Press.SET, CustomPin.press(thingUnder = false, onPin = false, canPlace = true))
        assertEquals("a quest's disc, a zone, a flight point: today's A", CustomPin.Press.PASS,
            CustomPin.press(thingUnder = true, onPin = false, canPlace = true))
        assertEquals("a thing over the pin still wins", CustomPin.Press.PASS, CustomPin.press(thingUnder = true, onPin = true, canPlace = true))
        assertEquals(CustomPin.Press.CLEAR, CustomPin.press(thingUnder = false, onPin = true, canPlace = true))
        assertEquals("no world position for this map", CustomPin.Press.PASS, CustomPin.press(thingUnder = false, onPin = false, canPlace = false))
        assertEquals("Set pin", CustomPin.pressWord(false, false, true))
        assertEquals("Clear pin", CustomPin.pressWord(false, true, true))
        assertNull(CustomPin.pressWord(true, false, true))
    }

    @Test fun reachedWithinTenYardsOnceThePlayerWasFartherAway() {
        assertEquals("GuardFlag's arrival reach", 10.0, CustomPin.ARRIVE_YD, 0.0)
        CustomPin.set(pin(wx = 0.0, wy = 0.0))
        // dropped at the player's feet: not reached until the player has walked away from it
        assertFalse(CustomPin.onPlayer(0, 3.0, 0.0))
        assertNotNull(CustomPin.pin)
        assertFalse(CustomPin.onPlayer(0, 40.0, 0.0))
        assertEquals(40.0, CustomPin.distance()!!, 1e-9)
        assertFalse("10.5 yd: not yet", CustomPin.onPlayer(0, 10.5, 0.0))
        assertNotNull(CustomPin.pin)
        assertTrue("10 yd: reached, cleared", CustomPin.onPlayer(0, 6.0, 8.0))
        assertNull(CustomPin.pin)
        assertFalse(CustomPin.onPlayer(0, 0.0, 0.0))
    }

    @Test fun anotherContinentKeepsThePinWithNoDistance() {
        CustomPin.set(pin(wx = 0.0, wy = 0.0, cont = 0))
        assertFalse(CustomPin.onPlayer(1, 0.0, 0.0))
        assertNotNull("kept on another continent", CustomPin.pin)
        assertNull(CustomPin.distance())
        assertEquals("Other zone", CustomPin.distanceLine(CustomPin.distance()))
        assertFalse("position not known", CustomPin.onPlayer(null, 0.0, 0.0))
        assertNotNull(CustomPin.pin)
        assertEquals("123 yd", CustomPin.distanceLine(123.4))
    }

    @Test fun keptPerCharacterAcrossRestarts() {
        CustomPin.set(pin(wx = -9001.5, zone = "Westfall"))
        CustomPin.focus(false)
        // an app restart: a fresh model over the same store, the same character
        CustomPin.reset(store)
        assertNull("nothing before the character is known", CustomPin.pin)
        CustomPin.character("Thrall-Silvermoon")
        assertEquals(-9001.5, CustomPin.pin!!.wx, 0.0)
        assertEquals("Westfall", CustomPin.pin!!.zone)
        assertEquals(1429, CustomPin.pin!!.map)
        assertFalse("the focus choice kept too", CustomPin.focused)
        // another character has its own (none)
        CustomPin.character("Jaina-Silvermoon")
        assertNull(CustomPin.pin)
        CustomPin.set(pin(wx = 5.0))
        CustomPin.character("Thrall-Silvermoon")
        assertEquals(-9001.5, CustomPin.pin!!.wx, 0.0)
        // a realm not known yet: no key, nothing read or written
        CustomPin.character(null)
        assertNull(CustomPin.pin)
        CustomPin.set(pin(wx = 77.0))
        assertFalse(kept.values.any { it.contains("77.0") })
        // cleared: gone from the store too
        CustomPin.character("Jaina-Silvermoon")
        CustomPin.clear()
        assertFalse(kept.containsKey("p:Jaina-Silvermoon"))
    }

    @Test fun homeListHoldsTheRowUnderPolestarsAboveTheTrackedQuests() {
        val items = MapList.items(true, listOf(1, 2), emptyList(), polestar = true, pin = true) { false }
        assertEquals(listOf(MapList.Item.Me, MapList.Item.Polestar, MapList.Item.Pin, MapList.Item.Tracked(1), MapList.Item.Tracked(2)), items)
        assertEquals(listOf(MapList.ME, MapList.POLESTAR, MapList.PIN, 1, 2), MapList.stops(items))
        assertFalse("the row is no tab", MapList.isGroup(MapList.PIN))
        assertFalse(MapList.items(true, listOf(1), emptyList()) { false }.contains(MapList.Item.Pin))
    }

    @Test fun homeListKeysOnTheRowFocusAndClear() {
        val c = MapCursor()
        val ids = listOf(MapList.ME, MapList.PIN, 7)
        c.touched(MapList.PIN, ids)
        assertEquals(MapCursor.Do.PinFocus, c.key("PAD1", ids, 7, false))
        assertEquals(MapCursor.Do.PinClear, c.key("PAD3", ids, 7, false))
        assertEquals(MapCursor.Do.Nothing, c.key("PAD4", ids, 7, false))
        // a quest row is as before
        c.touched(7, ids)
        assertEquals(MapCursor.Do.Unfocus(7), c.key("PAD1", ids, 7, false))
        assertEquals("the pin holds the focus: A on the game's quest focuses it again", MapCursor.Do.Focus(7),
            c.key("PAD1", ids, MapList.PIN, false))
    }

    @Test fun mapRoomAOnEmptySetsOnThePinClearsOnAThingAsBefore() {
        fun ctx(quest: Int? = null, city: Int? = null, other: Boolean = false, onPin: Boolean = false, can: Boolean = true) =
            MapRoomKeys.Ctx(MapRoomKeys.Region.MAP, zoneView = true, hoverZone = null, hoverQuest = quest, listQuest = null,
                hasParent = true, listHasQuests = true, hoverCity = city, hoverOther = other, pinUnder = onPin, pinCan = can)
        assertEquals(MapRoomKeys.Do.SetPin, MapRoomKeys.press("PAD1", ctx()))
        assertEquals(MapRoomKeys.Do.OpenQuest(46), MapRoomKeys.press("PAD1", ctx(quest = 46)))
        assertEquals(MapRoomKeys.Do.Open(1519), MapRoomKeys.press("PAD1", ctx(city = 1519)))
        assertEquals("a flight point / the guard's flag under it", MapRoomKeys.Do.None, MapRoomKeys.press("PAD1", ctx(other = true)))
        assertEquals(MapRoomKeys.Do.ClearPin, MapRoomKeys.press("PAD1", ctx(onPin = true)))
        assertEquals(MapRoomKeys.Do.None, MapRoomKeys.press("PAD1", ctx(can = false)))
        assertTrue(MapRoomKeys.Prompt.SET_PIN in MapRoomKeys.legend(ctx()))
        assertTrue(MapRoomKeys.Prompt.CLEAR_PIN in MapRoomKeys.legend(ctx(onPin = true)))
        assertFalse(MapRoomKeys.Prompt.SET_PIN in MapRoomKeys.legend(ctx(quest = 46)))
        // its row in the list: A focus / unfocus, X clear
        val list = MapRoomKeys.Ctx(MapRoomKeys.Region.LIST, true, null, null, null, true, true, listPin = true)
        assertEquals(MapRoomKeys.Do.PinFocus, MapRoomKeys.press("PAD1", list))
        assertEquals(MapRoomKeys.Do.PinClear, MapRoomKeys.press("PAD3", list))
        assertEquals(MapRoomKeys.Do.None, MapRoomKeys.press("PAD4", list))
    }

    @Test fun mapRoomBookHoldsTheRowUnderPolestars() {
        val b = MapQuestBook()
        val rows = b.rows(listOf(MapQuestBook.Entry(5, "Elwynn Forest")), polestar = true, pin = true)
        assertEquals(MapQuestBook.Row.Polestar, rows[0])
        assertEquals(MapQuestBook.Row.Pin, rows[1])
        assertEquals(MapQuestBook.Row.Pin, b.rows(emptyList(), pin = true).single())
    }
}
