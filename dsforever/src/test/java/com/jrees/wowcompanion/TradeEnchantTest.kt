package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 713 (the owner's pick 12-17: "713 enchant the other player's slot"; Interact i199, Bags bags-t7): while a spell waits for its
 * target in a trade, the partner's "Will not be traded" slot is a secure click of the game's own slot button (Interact's itrain col 3),
 * from the trade window (A / a finger) and from Bags' "Choose an item" list; B stops the pick (binv 19). The WCINT trade lines carry
 * whitelisted keys only, so no name can reach the log.
 */
class TradeEnchantTest {
    private fun kt(name: String): String {
        val roots = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        return roots.map { File(it, name) }.first { it.isFile }.readText()
    }

    @Test fun theTradeLineKeepsOnlyWhitelistedKeys() {
        val msg = JSONObject("""{"type":"cap","probe":"trade","v":"i199",
            "t":{"ev":"act","n":3,"c":"ench7","via":"a","ok":true,"who":"Somebody","name":"Their Sword","item":"Sword"}}""")
        val l = TradeDiag.line(msg)
        assertEquals("trade act c=ench7 via=a ok=true n=3 v=i199", l)
        assertFalse(l!!.contains("Somebody")); assertFalse(l.contains("Sword"))
        assertNull("another probe is not a trade line", TradeDiag.line(JSONObject("""{"type":"cap","probe":"corpse","t":{"ev":"act"}}""")))
        assertNull("not a cap", TradeDiag.line(JSONObject("""{"type":"interact","probe":"trade","t":{"ev":"act"}}""")))
        val ask = TradeDiag.line(JSONObject("""{"type":"cap","probe":"trade","t":{"ev":"ench7after","still":false,"ask":"TRADE_REPLACE_ENCHANT","enc":true,"click":true}}"""))
        assertEquals("trade ench7after still=false ask=TRADE_REPLACE_ENCHANT enc=true click=true", ask)
        val long = TradeDiag.line(JSONObject("""{"type":"cap","probe":"trade","t":{"ev":"act","why":"${"x".repeat(60)}"}}"""))
        assertEquals("a long word is dropped", "trade act", long)
    }

    @Test fun theReceiversSideIsLogged() {
        // Interact i200 (issue 713): the receiver's slot pick, the slot-7 list's cost and size, a game dialog's name, a game event
        val pick = TradeDiag.line(JSONObject("""{"type":"cap","probe":"trade","v":"i200","t":{"ev":"act","n":4,"c":"tradepick","k":7,"ok":true}}"""))
        assertEquals("trade act c=tradepick ok=true n=4 k=7 v=i200", pick)
        val coll = TradeDiag.line(JSONObject("""{"type":"cap","probe":"trade","t":{"ev":"collect","n":5,"ms":38,"len":42,"first":true,"name":"Iron Sword"}}"""))
        assertEquals("trade collect n=5 ms=38 len=42 first=true", coll)
        val ask = TradeDiag.line(JSONObject("""{"type":"cap","probe":"trade","t":{"ev":"ask","ask":"TRADE_POTENTIAL_BIND_ENCHANT","text":"Iron Sword will be bound"}}"""))
        assertEquals("trade ask ask=TRADE_POTENTIAL_BIND_ENCHANT", ask)
        val game = TradeDiag.line(JSONObject("""{"type":"cap","probe":"trade","t":{"ev":"game","c":"bind","on":true,"link":"[Iron Sword]"}}"""))
        assertEquals("trade game c=bind on=true", game)
        for (l in listOf(pick, coll, ask, game)) assertFalse(l!!.contains("Iron Sword"))
    }

    @Test fun theTradeRowAndTheUseGoToInteractsCell() {
        assertEquals("itrain" to 3, KitTarget.ofRow(JSONObject("""{"src":"trade","col":3,"sec":"itrain"}""")))
        assertEquals("itrain" to 3, KitTarget.ofUse(JSONObject("""{"t7":true,"seq":4}""")))
        assertNull("another column is never tapped by a stray number", KitTarget.ofRow(JSONObject("""{"src":"trade","col":2}""")))
        assertEquals("the stop still comes first", KitTarget.ROW to KitTarget.STOP_COL, KitTarget.ofUse(JSONObject("""{"stop":true,"t7":true}""")))
        assertEquals(3, InteractView.TRADE_ENCH_COL)
    }

    @Test fun theTradeWindowDrawsAndTapsIt() {
        val v = kt("InteractView.kt")
        val trade = v.substring(v.indexOf("private fun tradeWindow("), v.indexOf("UiKit.windowFrame(c, r, \"Trade\""))
        assertTrue("a finger on their seventh slot = the secure cell", trade.contains("hits.add(row to \"sec:itrain|\$TRADE_ENCH_COL\")"))
        assertTrue(trade.contains("\"Enchant their item\""))
        assertTrue("B's words while a spell waits", trade.contains("UiKit.backGlyph() to \"Stop\""))
        val sync = v.substring(v.indexOf("private fun tradeStopSync("), v.indexOf("private fun tradeWindow("))
        assertTrue("B's stop = one tap of binv 19", sync.contains("TapBridge.tap(context, msg.optJSONObject(\"pad\"), KitTarget.ROW, KitTarget.STOP_COL)"))
        assertTrue("never from a replayed document", sync.contains("current && was != null && s > was && !dryRun"))
        val bags = kt("BagsView.kt")
        assertTrue(bags.contains("\"trade\" -> \"Their item in the trade\""))
        val host = kt("CompanionHost.kt")
        assertTrue(host.contains("TradeDiag.line(msg)?.let { l -> Log.i(TradeDiag.TAG, l)"))
        assertTrue(ProblemReport.ourTag(TradeDiag.TAG))
    }

    @Test fun theNewWordsAreTranslated() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { File(it) }.first { it.isDirectory }
        Tr.load("es", File(dir, "es.json").readText())
        Tr.load("fr", File(dir, "fr.json").readText())
        assertEquals("Encantar su objeto", Tr.t("Enchant their item", "es"))
        assertEquals("Enchanter son objet", Tr.t("Enchant their item", "fr"))
        assertEquals("Usar en su objeto", Tr.t("Use on their item", "es"))
        assertEquals("Utiliser sur son objet", Tr.t("Use on their item", "fr"))
        assertEquals("Su objeto en el comercio", Tr.t("Their item in the trade", "es"))
        assertEquals("Son objet dans l'échange", Tr.t("Their item in the trade", "fr"))
        assertEquals("Detén el hechizo primero", Tr.t("Stop the spell first", "es"))
        assertEquals("Arrêtez d'abord le sort", Tr.t("Stop the spell first", "fr"))
        assertEquals("Detener", Tr.t("Stop", "es"))
    }
}
