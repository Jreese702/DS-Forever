package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * fix/trade-currency (the player: "Unable to spend undermine reals in booty bay"), off-device: what [VendorCosts] reads from a merchant
 * row's `costs` (Interact i194 MERCH.costs: icon, n, name, cur / id, have) and how it decides the row is affordable; the new words are
 * translated and leave the vendor's older "Not enough ..." words alone.
 */
class VendorCostsTest {
    private fun cost(n: Long, name: String, have: Long? = null, icon: Int = 5000, cur: Int? = 3149) = JSONObject().apply {
        put("n", n); put("name", name); put("icon", icon)
        if (cur != null) put("cur", cur)
        if (have != null) put("have", have)
    }

    private fun row(vararg costs: JSONObject) =
        JSONObject().put("ext", true).put("price", 0).put("costs", JSONArray().apply { costs.forEach { put(it) } })

    @Test fun readsTheCosts() {
        val c = VendorCosts.of(row(cost(250, "Undermine Real", have = 400), cost(2, "Gold Coin", have = null, icon = 0, cur = null)))
        assertEquals(2, c.size)
        assertEquals(VendorCosts.Cost(5000, 250, "Undermine Real", 400), c[0])
        assertEquals(VendorCosts.Cost(0, 2, "Gold Coin", null), c[1])
    }

    @Test fun noCostsSentIsEmpty() {
        assertTrue(VendorCosts.of(JSONObject().put("price", 100)).isEmpty())
        assertTrue(VendorCosts.of(null).isEmpty())
        assertTrue(VendorCosts.of(row(cost(0, "Nothing"))).isEmpty())          // an amount of 0 is no cost
    }

    @Test fun shortAndAffordable() {
        val c = VendorCosts.of(row(cost(250, "Undermine Real", have = 400)))
        assertNull(VendorCosts.short(c, 1))
        assertEquals("Undermine Real", VendorCosts.short(c, 2)?.name)          // 500 > 400
        assertTrue(VendorCosts.affordable(c, 1, 0, 0))
        assertFalse(VendorCosts.affordable(c, 2, 0, 0))
        assertFalse(VendorCosts.affordable(c, 1, 10_000, 9_999))                // the money part counts too
        assertTrue(VendorCosts.affordable(c, 1, 10_000, 10_000))
        // a "have" the game did not give is never called short (the game refuses what cannot be paid)
        assertNull(VendorCosts.short(VendorCosts.of(row(cost(9_999, "Mystery", have = null))), 1))
        assertEquals("You need more Undermine Real", VendorCosts.shortWords(VendorCosts.short(c, 2)!!))
    }

    @Test fun amounts() {
        assertEquals("250", VendorCosts.num(250))
        assertEquals("99999", VendorCosts.num(99_999))
        assertEquals("125k", VendorCosts.num(125_999))
        assertEquals("12m", VendorCosts.num(12_500_000))
    }

    @Test fun theWordsAreTranslated() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { java.io.File(it) }.first { it.isDirectory }
        Tr.load("es", java.io.File(dir, "es.json").readText())
        Tr.load("fr", java.io.File(dir, "fr.json").readText())
        assertEquals("Necesitas más Undermine Real", Tr.t("You need more Undermine Real", "es"))
        assertEquals("Il vous faut plus de Undermine Real", Tr.t("You need more Undermine Real", "fr"))
        assertEquals("El juego pregunta primero", Tr.t("The game asks first", "es"))
        assertEquals("Le jeu demande d'abord", Tr.t("The game asks first", "fr"))
        assertEquals("No tienes suficiente dinero", Tr.t("Not enough money", "es"))     // the older words are untouched
    }
}
