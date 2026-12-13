package com.jrees.wowcompanion

import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * THE CUSTOM PIN (the user, 2026-11-30: "On both maps I want to be able to press A in an empty space to set and focus a custom pin. I
 * want it to add it to my tracker list kind of like the polestar objective and be able to clear it if needed. It should also auto
 * clear itself when I get close to it").
 *
 * ONE pin, the app's own: nothing is written to the game (no C_Map.SetUserWaypoint, no taps; the game's waypoint was ruled out before:
 * RouteWaypoint.PIN_ON). It stands in WORLD yards ([Pin.cont] = the continent / instance the add-on's rects name, [Pin.wx] / [Pin.wy]),
 * with the map it was set on ([Pin.map], [Pin.x] / [Pin.y] on that map's 0..1) and that map's name ([Pin.zone]):
 *   - A on an empty spot of Home's map (its controls page cursor) or the Map room (its cursor) sets it there and focuses it; a new
 *     pin replaces the old one. A on a thing (a quest's disc, a zone, a capital, a flight point, the guard's flag) does what it did.
 *     A on the pin itself clears it. Touch: a long press on an empty spot / on the pin (a tap already pans or moves the cursor).
 *   - It is a row of the tracker list ([MapList.Item.Pin], the Map room's [MapQuestBook.Row.Pin]): "Custom pin", the zone, the
 *     distance in yards ("Other zone" on another continent or instance). A on the row focuses / unfocuses it, X clears it, a long
 *     press clears it. Focused, Home's card is its card and the map's rim arrow and dotted way lead to it.
 *   - Reached: within [ARRIVE_YD] of it (GuardFlag's arrival, the same reach), once the player has been farther than that since it
 *     was set ([Model.armed]: a pin dropped at the player's feet is not "reached" at once), it goes, with "Pin reached".
 *   - Kept per character (the per-character ruling: under the "Name-Realm" key, [CharKey]); no key yet = held in memory only.
 * Pure: no Android types ([Store] is SharedPreferences on the device, a map in the tests).
 */
object CustomPin {
    /** the row's title and the map's word for it (Tr: es / fr in i18n) */
    const val WORD = "Custom pin"
    /** A's word over an empty spot / over the pin */
    const val SET_WORD = "Set pin"
    const val CLEAR_WORD = "Clear pin"
    /** the lines said on the map */
    const val SET_LINE = "Pin set"
    const val REACHED_LINE = "Pin reached"
    const val CANT_LINE = "This map cannot hold a pin"
    /** the distance's place while the pin is on another continent or instance */
    const val OTHER_ZONE = "Other zone"
    /** the reach that counts as arriving: the guard's flag's (GuardFlag.ARRIVE_YD, 10 yd) */
    const val ARRIVE_YD = GuardFlag.ARRIVE_YD
    /** the gold of the pin's art and its card */
    const val GOLD = 0xFFFFD100.toInt()

    /** [who] (2026-12-12, the party's rows: [MapList.Item.Member]): the party member the pin follows, null = a spot of the map */
    class Pin(val cont: Int, val wx: Double, val wy: Double, val map: Int, val x: Double, val y: Double, val zone: String, val at: Long,
              val who: String? = null) {
        fun json(): JSONObject = JSONObject().put("c", cont).put("wx", wx).put("wy", wy).put("m", map).put("x", x).put("y", y)
            .put("z", zone).put("at", at).apply { if (who != null) put("w", who) }

        companion object {
            /** a kept pin, or null (none, or not a whole one) */
            fun parse(o: JSONObject?): Pin? {
                if (o == null || !o.has("c")) return null
                val wx = o.optDouble("wx", Double.NaN); val wy = o.optDouble("wy", Double.NaN)
                if (wx.isNaN() || wy.isNaN()) return null
                return Pin(o.optInt("c"), wx, wy, o.optInt("m", 0), o.optDouble("x", Double.NaN), o.optDouble("y", Double.NaN),
                    o.optString("z", ""), o.optLong("at", 0L), o.optString("w", "").ifEmpty { null })
            }
        }
    }

    /** yards from the player ([cont], [wx], [wy]) to [p]; null when there is no pin, the player is not known, or the pin is on
     *  another continent / instance */
    fun distanceYd(p: Pin?, cont: Int?, wx: Double, wy: Double): Double? {
        if (p == null || cont == null || cont != p.cont || wx.isNaN() || wy.isNaN()) return null
        return hypot(p.wx - wx, p.wy - wy)
    }

    /** the row's distance line: "123 yd", or [OTHER_ZONE] */
    fun distanceLine(d: Double?): String = if (d == null) OTHER_ZONE else "${d.roundToInt()} yd"

    // ---- A PIN ON A PARTY MEMBER (the user, 2026-12-12: "can we add party members to my list of things below myself in my map module.
    // I want to be able to select them as a custom pin"): the pin stands where they are and moves with them - not every step (each move
    // is said again to the compass and to Polestar, taps on the add-on's row): once they are [FOLLOW_YD] from it, at most every
    // [FOLLOW_MS]. On another continent / instance, or gone from the party, it stays where they were last seen.
    const val FOLLOW_YD = 20.0
    const val FOLLOW_MS = 8_000L

    /** the pin following someone should move to where they are now ([cont], [wx], [wy]); [sinceMs] since it last moved */
    fun shouldFollow(p: Pin?, cont: Int?, wx: Double, wy: Double, sinceMs: Long): Boolean {
        if (p?.who == null || cont == null || cont != p.cont || wx.isNaN() || wy.isNaN()) return false
        return sinceMs >= FOLLOW_MS && hypot(p.wx - wx, p.wy - wy) >= FOLLOW_YD
    }

    /** the card's line for a pin on [who] */
    fun followLine(who: String): String = "Following $who"

    /** what A (or a long press) on a map spot does */
    enum class Press { PASS, SET, CLEAR }

    /**
     * A on a map spot: [thingUnder] = something A already acts on (it keeps today's behaviour, even over the pin); [onPin] = the pin is
     * under the cursor (A clears it); [canPlace] = the map can turn the spot into world yards; else nothing.
     */
    fun press(thingUnder: Boolean, onPin: Boolean, canPlace: Boolean): Press = when {
        thingUnder -> Press.PASS
        onPin -> Press.CLEAR
        canPlace -> Press.SET
        else -> Press.PASS
    }

    /** A's word for the hint line over that spot (null: no pin word) */
    fun pressWord(thingUnder: Boolean, onPin: Boolean, canPlace: Boolean): String? = when (press(thingUnder, onPin, canPlace)) {
        Press.SET -> SET_WORD
        Press.CLEAR -> CLEAR_WORD
        Press.PASS -> null
    }

    /** where the pins live */
    interface Store { fun get(k: String): String?; fun put(k: String, v: String?) }

    /** the rules over one store */
    class Model(private val store: Store) {
        private var char: String? = null
        var pin: Pin? = null
            private set
        /** the pin is the focus (Home's card, the rim arrow, the way) */
        var focused = false
            private set
        /** the player has been farther than [ARRIVE_YD] from it since it was set (or kept): only then does reaching it clear it */
        var armed = false
            private set
        /** bumped on every change: a view that drew an older one looks again */
        var version = 0
            private set
        /** the player's last place ([onPlayer]) */
        var cont: Int? = null; private set
        var pwx = Double.NaN; private set
        var pwy = Double.NaN; private set

        private fun key(c: String) = "p:$c"
        private fun save() {
            val c = char ?: return
            store.put(key(c), pin?.let { it.json().put("f", focused).toString() })
        }
        private fun changed() { version++ }

        /** the character now ("Name-Realm"; null = not known: nothing kept for it) - its own pin is read */
        fun character(k: String?) {
            if (k == char) return
            char = k
            val o = k?.let { store.get(key(it)) }?.let { runCatching { JSONObject(it) }.getOrNull() }
            pin = Pin.parse(o)
            focused = pin != null && o?.optBoolean("f", true) != false
            armed = false
            changed()
        }

        /** a new pin (it replaces the old one), focused */
        fun set(p: Pin) {
            pin = p; focused = true; armed = false
            save(); changed()
        }

        fun clear() {
            if (pin == null) return
            pin = null; focused = false; armed = false
            save(); changed()
        }

        /** the followed member moved ([shouldFollow]): the pin goes with them, its focus and arming kept */
        fun move(p: Pin) {
            if (pin == null) return
            pin = p
            save(); changed()
        }

        fun focus(on: Boolean) {
            val f = on && pin != null
            if (f == focused) return
            focused = f
            save(); changed()
        }

        /** yards to the pin from the player's last place, null as [distanceYd] */
        fun distance(): Double? = distanceYd(pin, cont, pwx, pwy)

        /**
         * the player's place ([cont] null = not known). True = the pin was reached and cleared now (the caller says [REACHED_LINE]).
         */
        fun onPlayer(cont: Int?, wx: Double, wy: Double): Boolean {
            this.cont = cont; pwx = wx; pwy = wy
            val d = distance() ?: return false
            if (d > ARRIVE_YD) { if (!armed) armed = true; return false }
            if (!armed) return false
            clear()
            return true
        }
    }

    private val mem = object : Store {
        private val m = HashMap<String, String>()
        override fun get(k: String): String? = m[k]
        override fun put(k: String, v: String?) { if (v == null) m.remove(k) else m[k] = v }
    }
    private var model = Model(mem)
    private var inited = false

    /** the device's store (once); before it, an in-memory one */
    @Synchronized fun init(store: Store) { if (inited) return; inited = true; model = Model(store) }
    /** the tests: a fresh model over [store] */
    @Synchronized fun reset(store: Store = mem) { inited = false; model = Model(store) }

    @Synchronized fun character(k: String?) = model.character(k)
    // feat/levelsmith-hide: a pin set or focused later wins over a focused task (a tracked recipe / guide: TrackedTasks), latest wins
    @Synchronized fun set(p: Pin) { model.set(p); TrackedTasks.releaseNow() }
    @Synchronized fun clear() = model.clear()
    @Synchronized fun move(p: Pin) = model.move(p)
    @Synchronized fun focus(on: Boolean) { model.focus(on); if (on && model.focused) TrackedTasks.releaseNow() }
    @Synchronized fun onPlayer(cont: Int?, wx: Double, wy: Double): Boolean = model.onPlayer(cont, wx, wy)
    val pin: Pin? @Synchronized get() = model.pin
    /** the pin is the focus */
    val focused: Boolean @Synchronized get() = model.focused && model.pin != null
    val version: Int @Synchronized get() = model.version
    @Synchronized fun distance(): Double? = model.distance()
}
