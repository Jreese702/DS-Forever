package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * fix/professions-1610: RECIPES IN DS FOREVER'S OWN QUEST TRACKER (the user on test 1609, 2026-12-08: "The track recipe button should track it
 * in our quests tracker"). [TrackedRecipes] keeps the tracked recipes per character; the tracker's rows read each one's reagents from the
 * book as last seen and the counts from the bags; [MapList] lists them under the tracked quests; [MapCursor]'s A opens, X untracks.
 */
class TrackedRecipesTest {
    private val ME = "Hero-Realm"
    private val ALT = "Alt-Realm"

    private class FileStore : TrackedRecipes.Store {
        var text: String? = null
        override fun read(): String? = text
        override fun write(text: String) { this.text = text }
    }

    private fun book(): ProfessionsModel.Book {
        fun g(item: Int, need: Int, name: String) = JSONObject().put("item", item).put("need", need).put("name", name).put("icon", 1)
        val kit = JSONObject().put("id", 2152).put("name", "Light Armor Kit").put("cat", 1).put("icon", 133611)
            .put("reag", JSONArray().put(g(2318, 1, "Light Leather")))
        val vest = JSONObject().put("id", 2160).put("name", "Embossed Leather Vest").put("cat", 1).put("icon", 132719)
            .put("reag", JSONArray().put(g(2318, 8, "Light Leather")).put(g(2320, 4, "Coarse Thread")))
        return ProfessionsModel.parseBook(JSONObject().put("id", 165).put("name", "Leatherworking")
            .put("cats", JSONArray().put(JSONObject().put("id", 1).put("name", "Armor"))).put("r", JSONArray().put(kit).put(vest)))
    }

    @Before fun clean() { TrackedRecipes.reset() }

    @Test fun trackAndUntrackPerCharacter() {
        assertTrue(TrackedRecipes.set(ME, 165, 2160, "Embossed Leather Vest", 1, on = true))
        assertTrue(TrackedRecipes.isTracked(ME, 2160))
        assertFalse("another character has none of them", TrackedRecipes.isTracked(ALT, 2160))
        assertFalse("tracking it again changes nothing", TrackedRecipes.set(ME, 165, 2160, "Embossed Leather Vest", 1, on = true))
        assertTrue(TrackedRecipes.untrack(ME, 2160))
        assertFalse(TrackedRecipes.isTracked(ME, 2160))
        assertFalse("no character yet: refused", TrackedRecipes.set("", 165, 2160, "x", 1, on = true))
    }

    @Test fun severalAndCapped() {
        for (i in 1..TrackedRecipes.MAX + 2) TrackedRecipes.set(ME, 165, 1000 + i, "R$i", 1, on = true)
        val l = TrackedRecipes.list(ME)
        assertEquals(TrackedRecipes.MAX, l.size)
        assertEquals("the oldest went first", 1003, l.first().id)
    }

    @Test fun keptAcrossARestart() {
        val f = FileStore()
        TrackedRecipes.init(f)
        TrackedRecipes.set(ME, 165, 2152, "Light Armor Kit", 133611, on = true)
        TrackedRecipes.set(ALT, 164, 2662, "Copper Chain Pants", 2, on = true)
        TrackedRecipes.init(f)                    // the app starts again
        assertEquals(listOf(2152), TrackedRecipes.list(ME).map { it.id })
        assertEquals(listOf(2662), TrackedRecipes.list(ALT).map { it.id })
        assertEquals(165, TrackedRecipes.list(ME)[0].prof)
    }

    @Test fun rowsReadTheBookAndTheBags() {
        TrackedRecipes.set(ME, 165, 2152, "Light Armor Kit", 133611, on = true)
        TrackedRecipes.set(ME, 165, 2160, "Embossed Leather Vest", 132719, on = true)
        val counts = mapOf(2318 to 5, 2320 to 4)
        val rows = TrackedRecipes.rows(ME, { if (it == 165) book() else null }, { if (it == 165) 133611 else 0 }, counts)
        assertEquals("newest first", listOf(2160, 2152), rows.map { it.entry.id })
        val vest = rows[0]
        assertEquals("Embossed Leather Vest", vest.name)
        assertEquals(133611, vest.profIcon)
        assertEquals(listOf("5/8 Light Leather", "4/4 Coarse Thread"), vest.lines.map { it.text })
        assertEquals(listOf(false, true), vest.lines.map { it.done })
        assertEquals(0, vest.canMake)
        assertNull(TrackedRecipes.canMakeWord(vest.canMake))
        assertEquals(5, rows[1].canMake)
        assertEquals("Can make 5", TrackedRecipes.canMakeWord(rows[1].canMake))
    }

    @Test fun aRecipeWithNoBookShowsItsName() {
        TrackedRecipes.set(ME, 171, 2330, "Elixir of Minor Defense", 7, on = true)
        val r = TrackedRecipes.rows(ME, { null }, { 0 }, emptyMap()).single()
        assertEquals("Elixir of Minor Defense", r.name)
        assertTrue(r.lines.isEmpty())
    }

    @Test fun theTrackerListsThemUnderTheQuests() {
        val items = MapList.items(me = true, tracked = listOf(11, 12), groups = listOf("Elwynn" to listOf(13)), recipes = listOf(2160)) { false }
        val keys = items.map { it.key }
        val at = keys.indexOf(MapList.recipeKey(2160))
        assertTrue("after the tracked quests, before the Untracked section", at == 3 && items[4] is MapList.Item.Section)
        assertTrue(MapList.isRecipe(MapList.recipeKey(2160)))
        assertEquals(2160, MapList.recipeId(MapList.recipeKey(2160)))
        assertFalse("a recipe's key is no tab", MapList.isGroup(MapList.recipeKey(2160)))
        assertFalse(MapList.isRecipe(MapList.groupKey("Elwynn")))
        assertFalse(MapList.isRecipe(MapList.POLESTAR) || MapList.isRecipe(MapList.PIN) || MapList.isRecipe(MapList.ME))
        assertTrue("a cursor stop", MapList.recipeKey(2160) in MapList.stops(items))
    }

    @Test fun theCursorOpensAndUntracks() {
        val items = MapList.items(me = false, tracked = listOf(11), groups = emptyList(), recipes = listOf(2160)) { false }
        val stops = MapList.stops(items)
        val cur = MapCursor()
        cur.touched(MapList.recipeKey(2160), stops)
        assertEquals(MapCursor.Do.RecipeOpen(2160), cur.key("PAD1", stops, 0, false))
        assertEquals(MapCursor.Do.RecipeUntrack(2160), cur.key("PAD3", stops, 0, false))
        assertEquals(MapCursor.Do.Nothing, cur.key("PAD4", stops, 0, false))
    }
}
