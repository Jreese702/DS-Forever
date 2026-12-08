package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * feat/professions-pass: THE CATEGORY RAIL (the user, 2026-12-07: "I HATE the collapsible tabs that we use in professions", then picking
 * option A of three mockups: "a but also let me mark favorites"). The list's categories stand down a rail at the left (nothing folds);
 * the recipes of the chosen one at the right; "Favorites" first on the rail lists the recipes this character marked here (add-on p29
 * `fav`, kept per character and per profession).
 */
class ProfessionsRailTest {
    private val M = ProfessionsModel

    private fun book(fav: List<Int> = emptyList()): ProfessionsModel.Book {
        val cats = JSONArray()
            .put(JSONObject().put("id", 1).put("name", "Materials").put("ord", 0))
            .put(JSONObject().put("id", 2).put("name", "Armor Kits").put("ord", 1))
            .put(JSONObject().put("id", 3).put("name", "Chest").put("ord", 2))
            .put(JSONObject().put("id", 9).put("name", "Empty").put("ord", 3))
        fun r(id: Int, name: String, cat: Int, triv: Int, n: Int = 0, diff: Int = 2) =
            JSONObject().put("id", id).put("name", name).put("cat", cat).put("triv", triv).put("n", n).put("diff", diff)
        val rs = JSONArray().put(r(10, "Light Leather", 1, 50, n = 4, diff = 3)).put(r(11, "Cured Light Hide", 1, 60))
            .put(r(20, "Light Armor Kit", 2, 70, n = 5)).put(r(21, "Medium Armor Kit", 2, 115, diff = 0))
            .put(r(30, "Handstitched Leather Vest", 3, 40))
        val p = JSONObject().put("id", 165).put("name", "Leatherworking").put("cats", cats).put("r", rs)
        if (fav.isNotEmpty()) p.put("fav", JSONArray(fav))
        return M.parseBook(p)
    }

    private val all = ProfessionsModel.Filter()

    @Test fun theBookReadsTheFavorites() {
        assertEquals(setOf(20, 30), book(listOf(20, 30)).fav)
        assertEquals(emptySet<Int>(), book().fav)
    }

    @Test fun favoritesFirstThenEveryCategoryWithRecipesInItsOrder() {
        val rail = M.rail(book(listOf(30)), emptyMap(), false, all)
        assertEquals(listOf(M.FAVORITES, 1, 2, 3), rail.map { it.id })          // "Empty" has no recipe: not on the rail
        assertEquals(listOf(1, 2, 2, 1), rail.map { it.count })
    }

    @Test fun favoritesStaysOnTheRailWithNone() {
        val rail = M.rail(book(), emptyMap(), false, all)
        assertEquals(M.FAVORITES, rail.first().id)
        assertEquals(0, rail.first().count)
        assertTrue(M.railItems(book(), M.FAVORITES, emptyMap(), false, all).isEmpty())
    }

    @Test fun aCategoryListsItsRecipesInTheGamesOrder() {
        // the game's order: the level it turns grey at, higher first
        assertEquals(listOf(21, 20), M.railItems(book(), 2, emptyMap(), false, all).map { it.recipe.id })
    }

    @Test fun favoritesListsTheMarkedRecipesFromEveryCategory() {
        val items = M.railItems(book(listOf(30, 10, 20)), M.FAVORITES, emptyMap(), false, all)
        assertEquals(setOf(10, 20, 30), items.map { it.recipe.id }.toSet())
        assertEquals(3, items.size)
    }

    @Test fun theSearchNarrowsTheRailAndItsLists() {
        val f = ProfessionsModel.Filter(query = "armor")
        val rail = M.rail(book(listOf(30)), emptyMap(), false, f)
        assertEquals(listOf(M.FAVORITES, 2), rail.map { it.id })
        assertEquals(0, rail.first().count)                                      // the vest is a favorite, but no match
        assertEquals(listOf(21, 20), M.railItems(book(), 2, emptyMap(), false, f).map { it.recipe.id })
    }

    @Test fun theRailKeepsItsPlaceElseTheChosenRecipesCategoryElseTheFirstWithRecipes() {
        val rail = M.rail(book(), emptyMap(), false, all)
        assertEquals("kept", 3, M.railPick(rail, current = 3, chosenCat = 2))
        assertEquals("favorites kept even when empty", M.FAVORITES, M.railPick(rail, current = M.FAVORITES, chosenCat = 2))
        assertEquals("nothing yet: the chosen recipe's category", 2, M.railPick(rail, current = null, chosenCat = 2))
        assertEquals("a category the search hid: the chosen recipe's", 2,
            M.railPick(M.rail(book(), emptyMap(), false, ProfessionsModel.Filter(query = "armor")), current = 1, chosenCat = 2))
        assertEquals("nothing chosen: the first category with recipes (never an empty Favorites)", 1, M.railPick(rail, null, null))
    }

    @Test fun theFavoriteTapIsTheCtlRowsFav() {
        val p = JSONObject().put("list", JSONArray()).put("ctl", JSONObject().put("fav", 39))
            .put("pad", JSONObject().put("rows", JSONObject().put(M.ROW_CTL, 1)))
        val t = M.favTap(M.parseOverview(p))!!
        assertEquals(M.ROW_CTL, t.row); assertEquals(39, t.col)
        assertNull("an older add-on: no favorites", M.favTap(M.parseOverview(p.put("ctl", JSONObject()))))
        assertNull(M.favTap(null))
    }
}
