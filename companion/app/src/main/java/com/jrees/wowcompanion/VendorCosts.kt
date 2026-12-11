package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * A VENDOR ITEM THAT COSTS MORE THAN MONEY (fix/trade-currency; the player: "Unable to spend undermine reals in booty bay"): the costs
 * Interact i194 sends on a merchant row (`costs`: per cost its `icon`, amount `n` for one purchase, `name`, `cur` = a currency id or
 * `id` = an item id, and `have` = what the player has of it, when the game gave it). The vendor window draws them (icon + amount) where a
 * money-only item draws its price, dimmed red when the player is short, and the Buy button says which cost is short. The purchase itself
 * goes through the game's own path (its question, when it asks, is the player's to answer). Pure (no android.*): checked off-device.
 */
object VendorCosts {
    /** one cost: [icon] a file id (0 = none came), [n] for one purchase, [name] the game's (currency or item), [have] null = unread */
    data class Cost(val icon: Int, val n: Long, val name: String, val have: Long?)

    /** the row's costs; empty = none sent (an older add-on, or a money-only item) */
    fun of(row: JSONObject?): List<Cost> {
        val a = row?.optJSONArray("costs") ?: return emptyList()
        val out = ArrayList<Cost>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val n = o.optLong("n", 0)
            if (n <= 0) continue
            out += Cost(o.optInt("icon", 0), n, o.optString("name", ""), if (o.has("have")) o.optLong("have") else null)
        }
        return out
    }

    /** the first cost the player has too little of for [k] purchases; null = all covered (an unread "have" is not called short) */
    fun short(costs: List<Cost>, k: Int = 1): Cost? = costs.firstOrNull { it.have != null && it.have < it.n * max1(k) }

    /** every cost covered for [k] purchases, and the money part ([price] each) within [purse] */
    fun affordable(costs: List<Cost>, k: Int, price: Long, purse: Long): Boolean =
        short(costs, k) == null && (price <= 0 || price * max1(k) <= purse)

    /** an amount as the row writes it: whole up to 99999, then thousands ("125k"), cut, never rounded up */
    fun num(n: Long): String = when {
        n < 100_000 -> n.toString()
        n < 10_000_000 -> "${n / 1000}k"
        else -> "${n / 1_000_000}m"
    }

    /** the Buy button's reason when a cost is short: "You need more Undermine Real" (a template: the name is the game's) */
    fun shortWords(c: Cost): String = "You need more ${c.name.ifEmpty { "currency" }}"

    private fun max1(k: Int) = if (k < 1) 1 else k
}
