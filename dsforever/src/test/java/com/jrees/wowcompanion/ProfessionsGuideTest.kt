package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LevelSmith's guide card (add-on LevelSmith_DSForever, `{"type":"lsguide","v":"lsds1"}`): parsed, matched to its profession's page
 * and character, its recipe found in the book (by id, else by name), and its lines worded.
 */
class ProfessionsGuideTest {
    private val M = ProfessionsModel

    private fun guide(who: String = "Tess-Forever", prof: String = "Enchanting", done: Boolean = false, rid: Int? = 7795,
                      name: String? = "Runed Copper Rod", learned: Boolean = true, mats: JSONArray? = null,
                      train: JSONObject? = null): JSONObject {
        val p = JSONObject().put("prof", prof).put("skill", 140).put("total", 300).put("done", done).put("n", 12).put("of", 40)
        if (!done) {
            val s = JSONObject().put("n", 7).put("to", 145).put("learned", learned)
            if (rid != null) s.put("rid", rid); if (name != null) s.put("name", name)
            p.put("step", s)
            p.put("mats", mats ?: JSONArray().put(JSONObject().put("id", 2840).put("name", "Copper Bar").put("need", 7).put("have", 4)))
        }
        if (train != null) p.put("train", train)
        return JSONObject().put("type", "lsguide").put("v", "lsds1").put("who", who).put("p", p)
    }

    private fun prof(name: String) = M.parseOverview(JSONObject().put("list", JSONArray().put(
        JSONObject().put("pos", 1).put("id", 333).put("name", name).put("craft", true).put("main", true)))).list[0]

    private fun book(vararg recipes: Pair<Int, String>) = M.parseBook(JSONObject().put("id", 333).put("name", "Enchanting")
        .put("rank", 140).put("max", 150).put("r", JSONArray().apply {
            for ((id, n) in recipes) put(JSONObject().put("id", id).put("name", n))
        }))

    @Test fun parsesTheDocument() {
        val g = M.parseGuide(guide(train = JSONObject().put("rank", "Expert").put("st", "soon").put("at", 150).put("lvl", 20)))
        assertNotNull(g); g!!
        assertEquals("Enchanting", g.prof); assertEquals(140, g.skill); assertEquals(7795, g.rid); assertEquals(7, g.crafts)
        assertEquals(1, g.mats.size); assertEquals(3, g.mats[0].need - g.mats[0].have)
        assertEquals("Expert", g.train?.rank)
        assertNull(M.parseGuide(JSONObject().put("type", "prof")))
        assertNull(M.parseGuide(JSONObject().put("type", "lsguide").put("p", JSONObject())))          // no profession: nothing
    }

    @Test fun belongsToItsProfessionAndCharacter() {
        val g = M.parseGuide(guide())
        assertNotNull(M.guideFor(g, prof("Enchanting"), "Tess-Forever"))
        assertNotNull(M.guideFor(g, prof("enchanting"), ""))                    // the room does not know the character yet
        assertNull(M.guideFor(g, prof("Tailoring"), "Tess-Forever"))
        assertNull(M.guideFor(g, prof("Enchanting"), "Alt-Forever"))            // another character's guide is never shown
    }

    @Test fun findsItsRecipeByIdThenByName() {
        val b = book(7795 to "Runed Copper Rod", 7418 to "Enchant Bracer - Minor Health")
        assertEquals(7795, M.guideRecipe(M.parseGuide(guide()), b)?.id)
        assertEquals(7795, M.guideRecipe(M.parseGuide(guide(rid = 99999)), b)?.id)
        assertNull(M.guideRecipe(M.parseGuide(guide(rid = 99999, name = "Lesser Magic Wand")), b))
    }

    @Test fun wordsTheCard() {
        val l = M.guideLines(M.parseGuide(guide(train = JSONObject().put("rank", "Expert").put("st", "ready").put("at", 150)
            .put("who", "Kitta Firewind").put("zone", "Elwynn Forest")))!!)
        assertEquals("Craft Runed Copper Rod ×7 (to 145)", l.main)
        assertEquals("Need 3 Copper Bar", l.mats); assertTrue(l.matsShort)
        assertEquals("Train Expert now: Kitta Firewind, Elwynn Forest", l.train); assertTrue(l.trainNow)
        assertTrue(l.head.contains("Step 12/40"))
        val ready = M.guideLines(M.parseGuide(guide(mats = JSONArray().put(JSONObject().put("name", "Copper Bar").put("need", 2).put("have", 5))))!!)
        assertEquals("Materials ready", ready.mats); assertFalse(ready.matsShort); assertNull(ready.train)
        val book = M.guideLines(M.parseGuide(guide(train = JSONObject().put("rank", "Expert").put("st", "level").put("lvl", 20)
            .put("how", "Buy and read the Expert Cookbook")))!!)
        assertEquals("Buy and read the Expert Cookbook at level 20", book.train)
        val unlearned = M.guideLines(M.parseGuide(guide(learned = false))!!)
        assertTrue(unlearned.main.endsWith("(not learned)"))
        val greyDoc = guide(); greyDoc.getJSONObject("p").getJSONObject("step").put("grey", true).put("alt", "Grey now (no more points). Try Linen Bag (orange)")
        val grey = M.guideLines(M.parseGuide(greyDoc)!!)
        assertTrue(grey.main.endsWith("(grey)")); assertEquals("Grey now (no more points). Try Linen Bag (orange)", grey.mats); assertTrue(grey.matsShort)
        val done = M.guideLines(M.parseGuide(guide(done = true))!!)
        assertEquals("Route complete", done.main); assertNull(done.mats)
    }

    private fun asset(name: String): String {
        val rel = "companion/app/src/main/assets/companion/$name"
        return listOf(java.io.File(rel), java.io.File("../$rel"), java.io.File("../../$rel")).first { it.isFile }.readText()
    }

    /** the card's words in Spanish and French (DS Forever's i18n files: whole sentences, so a translation can reorder them) */
    @Test fun cardWordsTranslate() {
        Tr.load("es", asset("i18n/es.json")); Tr.load("fr", asset("i18n/fr.json"))
        assertEquals("Fabrica Runed Copper Rod ×7 (hasta 145)", Tr.t("Craft Runed Copper Rod ×7 (to 145)", "es"))
        assertEquals("Paso 12/40", Tr.t("Step 12/40", "es"))
        assertEquals("Faltan 3 Copper Bar", Tr.t("Need 3 Copper Bar", "es"))
        assertEquals("Entrena Expert ya: Kitta Firewind, Elwynn Forest", Tr.t(Tr.t("Train Expert", "es") + " now: Kitta Firewind, Elwynn Forest", "es"))
        assertEquals("Composants prêts", Tr.t("Materials ready", "fr"))
        assertEquals("Pas encore dans la liste : ouvrez Tailoring dans le jeu", Tr.t("Not in this list yet: open Tailoring in the game", "fr"))
        assertEquals("Apprenez-la d'abord : Pattern: Linen Bag", Tr.t("Learn it first: Pattern: Linen Bag", "fr"))
    }
}
