package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * feat/levelsmith-hide: THE TRACKED GUIDE AND THE FOCUSED TASK (the user, 2026-12-10: "I think that it makes sense for us to be able to
 * track things like the guied in professions and that tracking should become the active focused ttask/quest on the home").
 * [TrackedTasks]: per character, the guide follows LevelSmith's current step, the recipe / guide tracked last is the focus, a quest /
 * the pin picked later or untracking lets it go; [MapList] puts the focused task on top.
 */
class TrackedTasksTest {
    private val ME = "Hero-Realm"
    private val ALT = "Alt-Realm"

    private class Store : TrackedRecipes.Store {
        var text: String? = null
        override fun read(): String? = text
        override fun write(text: String) { this.text = text }
    }

    private fun doc(n: Int, rid: Int, name: String, prof: String = "Leatherworking", have: Int = 3, done: Boolean = false): JSONObject {
        val p = JSONObject().put("prof", prof).put("skill", 92).put("total", 300).put("done", done).put("n", n).put("of", 31)
        if (!done) p.put("step", JSONObject().put("n", 8).put("to", 100).put("learned", true).put("rid", rid).put("name", name))
            .put("mats", JSONArray().put(JSONObject().put("id", 2318).put("name", "Light Leather").put("need", 8).put("have", have)))
        return JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", ME).put("p", p)
    }
    private fun guide(o: JSONObject) = ProfessionsModel.parseGuide(o)!!

    private fun setWho(w: String) = ProfessionsStore::class.java.getDeclaredField("who").apply { isAccessible = true }.set(ProfessionsStore, w)

    @Before fun clean() { TrackedRecipes.reset(); TrackedTasks.reset(); CustomPin.reset() }
    @After fun done() { TrackedRecipes.reset(); TrackedTasks.reset(); CustomPin.reset() }

    @Test fun trackTheGuidePerCharacterAndItIsTheFocus() {
        val d = doc(6, 2152, "Light Armor Kit")
        assertTrue(TrackedTasks.setGuide(ME, 165, "Leatherworking", 133611, d.toString(), on = true))
        assertTrue(TrackedTasks.isGuideTracked(ME, "Leatherworking"))
        assertFalse(TrackedTasks.isGuideTracked(ALT, "Leatherworking"))
        assertEquals(TrackedTasks.Focus.Guide, TrackedTasks.focus(ME))
        assertNull(TrackedTasks.focus(ALT))
        assertTrue(TrackedTasks.setGuide(ME, 165, "Leatherworking", 0, null, on = false))
        assertNull("untracked: its focus goes too", TrackedTasks.focus(ME))
        assertFalse("nothing to untrack", TrackedTasks.setGuide(ME, 165, "Leatherworking", 0, null, on = false))
        assertFalse("no character, nothing", TrackedTasks.setGuide("", 165, "Leatherworking", 0, null, on = true))
    }

    @Test fun theGuideFollowsLevelSmithsCurrentStep() {
        TrackedTasks.setGuide(ME, 165, "Leatherworking", 133611, doc(6, 2152, "Light Armor Kit").toString(), on = true)
        val next = doc(7, 2165, "Medium Armor Kit")
        assertTrue(TrackedTasks.onGuide(ME, guide(next), next.toString()))
        assertEquals("Medium Armor Kit", TrackedTasks.guide(ME)!!.guide()!!.recipe)
        val other = doc(2, 2000, "Rough Sharpening Stone", prof = "Blacksmithing")
        assertFalse("another profession's step leaves it alone", TrackedTasks.onGuide(ME, guide(other), other.toString()))
        assertFalse("the same step again: no change", TrackedTasks.onGuide(ME, guide(next), next.toString()))
        assertFalse("another character's tracker", TrackedTasks.onGuide(ALT, guide(next), next.toString()))
    }

    @Test fun theCardsWords() {
        val e = TrackedTasks.GuideEntry(165, "Leatherworking", 133611, doc(6, 2152, "Light Armor Kit").toString())
        val k = TrackedTasks.card(e, e.guide())
        assertEquals("Light Armor Kit", k.title)
        assertEquals(listOf("Craft 8 more (to skill 100)" to false, "3/8 Light Leather" to false), k.lines)
        assertEquals("Step 6/31", k.tag)
        assertEquals("8/8 Light Leather" to true, TrackedTasks.card(e, guide(doc(6, 2152, "Light Armor Kit", have = 8))).lines[1])
        assertEquals("Route complete", TrackedTasks.card(e, guide(doc(31, 0, "", done = true))).title)
        val none = TrackedTasks.card(TrackedTasks.GuideEntry(165, "Leatherworking", 0, null), null)
        assertEquals("LevelSmith: Leatherworking", none.title)
    }

    @Test fun latestWinsAndUntrackingGivesTheFocusBack() {
        TrackedTasks.setGuide(ME, 165, "Leatherworking", 0, null, on = true)
        TrackedRecipes.set(ME, 165, 2160, "Embossed Leather Vest", 1, on = true)
        assertTrue(TrackedTasks.focusRecipe(ME, 2160))
        assertEquals("the recipe tracked later wins", TrackedTasks.Focus.Recipe(2160), TrackedTasks.focus(ME))
        TrackedRecipes.set(ME, 165, 2160, "Embossed Leather Vest", 1, on = false)
        assertNull("the focused recipe untracked: the game's quest again (not the guide)", TrackedTasks.focus(ME))
        assertTrue(TrackedTasks.isGuideTracked(ME, "Leatherworking"))
        TrackedTasks.setGuide(ME, 165, "Leatherworking", 0, null, on = true)
        assertEquals(TrackedTasks.Focus.Guide, TrackedTasks.focus(ME))
        assertTrue("a quest picked later", TrackedTasks.release(ME))
        assertNull(TrackedTasks.focus(ME))
        assertFalse("nothing holds", TrackedTasks.release(ME))
        // a focused recipe untracked elsewhere never holds a stale focus
        TrackedRecipes.set(ME, 165, 2152, "Light Armor Kit", 1, on = true)
        TrackedTasks.focusRecipe(ME, 2152)
        assertEquals(TrackedTasks.Focus.Recipe(2152), TrackedTasks.focus(ME, recipeTracked = { true }))
        assertNull(TrackedTasks.focus(ME, recipeTracked = { false }))
    }

    @Test fun thePinFocusedLaterWinsAndATaskTrackedLaterTakesTheFocusFromThePin() {
        CustomPin.character(ME)
        setWho(ME)
        try {
            TrackedTasks.setGuide(ME, 165, "Leatherworking", 0, null, on = true)
            CustomPin.set(CustomPin.Pin(0, -9000.0, 0.0, 1429, 0.5, 0.5, "Elwynn Forest", 0L))
            assertNull("the pin set later: the task lets go", TrackedTasks.focus(ME))
            assertTrue(CustomPin.focused)
            TrackedTasks.setGuide(ME, 165, "Leatherworking", 0, null, on = true)
            assertFalse("the guide tracked later: the pin lets go (it stays)", CustomPin.focused)
            assertTrue(CustomPin.pin != null)
            CustomPin.focus(true)
            assertNull(TrackedTasks.focus(ME))
        } finally { setWho("") }
    }

    @Test fun keptInTheAppsFileAcrossARestart() {
        val s = Store()
        TrackedTasks.init(s)
        TrackedTasks.setGuide(ME, 165, "Leatherworking", 133611, doc(6, 2152, "Light Armor Kit").toString(), on = true)
        TrackedTasks.init(s)                                       // a restart
        assertEquals(TrackedTasks.Focus.Guide, TrackedTasks.focus(ME))
        assertEquals("Light Armor Kit", TrackedTasks.guide(ME)!!.guide()!!.recipe)
        assertEquals(133611, TrackedTasks.guide(ME)!!.icon)
        TrackedRecipes.set(ME, 165, 2160, "Embossed Leather Vest", 1, on = true)
        TrackedTasks.focusRecipe(ME, 2160)
        TrackedTasks.init(s)
        assertEquals(TrackedTasks.Focus.Recipe(2160), TrackedTasks.focus(ME, recipeTracked = { true }))
        s.text = "not json"
        TrackedTasks.init(s)
        assertNull(TrackedTasks.guide(ME))
    }

    @Test fun theFocusedTaskStandsAboveTheQuests() {
        val all = MapList.items(me = true, tracked = listOf(7, 8), groups = emptyList(), recipes = listOf(2160, 2152), guide = true,
            task = MapList.recipeKey(2152)) { true }.map { it.key }
        assertEquals(listOf(MapList.ME, MapList.recipeKey(2152), 7, 8, MapList.GUIDE, MapList.recipeKey(2160)), all)
        val g = MapList.items(me = true, tracked = listOf(7), groups = emptyList(), recipes = listOf(2160), guide = true, task = MapList.GUIDE) { true }
            .map { it.key }
        assertEquals(listOf(MapList.ME, MapList.GUIDE, 7, MapList.recipeKey(2160)), g)
        assertFalse(MapList.isGroup(MapList.GUIDE))
        assertTrue(MapList.GUIDE in MapList.stops(MapList.items(me = false, tracked = emptyList(), groups = emptyList(), guide = true) { true }))
    }
}
