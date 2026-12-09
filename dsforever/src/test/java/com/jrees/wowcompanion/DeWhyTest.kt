package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * fix/de-stuck (the user, 2026-12-08, on test 1611: "my disenchant button is suddenlyn not working most of the time, take a look"): the
 * WCDE line for the Disenchant grid's `why` (Bags.lua bags-de6) - once per new number, the add-on's flag names as they came.
 */
class DeWhyTest {
    private fun why(n: Int, k: String, f: String) = JSONObject().put("n", n).put("k", k).put("f", f)

    @Test fun waitClose() = assertEquals("de 3: press waits for the loot window to close (its disenchant then); flags: lootOpen lootMine owned empty",
        DeWhy.line(why(3, "wait-close", "lootOpen lootMine owned empty"), -1))

    @Test fun routedToLoot() = assertEquals("de 4: press routed to loot (Loot All); flags: lootOpen lootMine owned",
        DeWhy.line(why(4, "loot-take", "lootOpen lootMine owned"), 3))

    @Test fun refused() {
        assertEquals("de 5: press refused: busy; flags: cast pending", DeWhy.line(why(5, "refused-busy", "cast pending"), 4))
        assertEquals("de 6: press refused: edge; flags: aDown", DeWhy.line(why(6, "refused-edge", "aDown"), 5))
        assertEquals("de 7: press refused: loot; flags: none", DeWhy.line(why(7, "refused-loot", ""), 6))
    }

    // fix/de-nothing (the user, 2026-12-08, on 1.0.49: "More then half the time when I disenchanted its not working still again"): bags-de7
    @Test fun bagsDe7Words() {
        assertEquals("de 8: press tapped, voided at the click: moved (nothing cast); flags: cell",
            DeWhy.line(why(8, "void-moved", "cell"), 7))
        assertEquals("de 9: press refused: expired; flags: lootOpen lootMine auto", DeWhy.line(why(9, "refused-expired", "lootOpen lootMine auto"), 8))
        assertEquals("de 10: press refused: closed; flags: mode", DeWhy.line(why(10, "refused-closed", "mode"), 9))
    }

    @Test fun tapNotSent() {
        assertNull(DeWhy.tapLine("binv", 21, true))
        assertEquals("de: tap binv:21 not sent (the game not live, or the pad gives no place for it): no cast", DeWhy.tapLine("binv", 21, false))
    }

    @Test fun onceEach() {
        assertNull(DeWhy.line(why(3, "wait-close", "lootOpen"), 3))
        assertNull(DeWhy.line(null, -1))
        assertNull(DeWhy.line(JSONObject().put("k", "wait-close"), -1))
    }
}
