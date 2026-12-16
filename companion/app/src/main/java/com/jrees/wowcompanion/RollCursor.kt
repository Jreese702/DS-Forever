package com.jrees.wowcompanion

/**
 * THE ROLL WINDOW'S CURSOR (the user, 2026-12-16: "I constantly accidentally click the wrong button, especially when im trying to make the
 * small loot window bigger after a fight. like maybe instead of loot buttons we minimize it with B and then tap it to make it big and then
 * we add a cursor with greed on default, and then make the player choose which one with the D-pad?"; their picks: "Cursor + A, taps
 * select", B minimises, "Keep growing after fights", "Same cursor everywhere").
 *
 * A highlight on ONE roll and ONE of its choices, in the game's order Need, Greed (or Transmogrification), Disenchant, Pass - only the
 * ones the game offers on that roll. It starts on Greed (Transmog where the game offers that in Greed's place; else the nearest offered).
 * D-pad Left / Right = the choice, Up / Down = the roll (the choice back on Greed), A = roll the highlighted choice, B = minimise the
 * window (NEVER Pass: Pass is a choice like the others). A finger on a choice only MOVES the highlight; a finger on the choice that is
 * already highlighted rolls it - but only when the highlight is ARMED there (review of 12-16: a finger's own tap or a D-pad Left / Right
 * put it on that very roll and choice; the default placement - Greed at the open, after a fight's grow, on the roll that took an answered
 * one's place - is never armed, so a second "make it bigger" tap on the default Greed only arms it), and never within [GUARD_MS] of a
 * change of the layout (a roll answered or gone, a new roll, the window opened / grown, the cursor moved by the layout): a tap then only
 * selects and does not arm, so a finger aimed at a button that just shifted never rolls. A (the pad) rolls whatever is highlighted.
 * An answered roll leaves: the cursor stays where it was in the list (the roll that took its place, else the one before), on Greed.
 *
 * Pure (RollCursorTest); DialogView draws it (UiKit.focus) and sends the rolls.
 */
class RollCursor {
    /** one shown roll, as the cursor needs it: what the game offers on it */
    data class Item(val id: Int, val need: Boolean, val greed: Boolean, val transmog: Boolean, val de: Boolean) {
        /** Greed's slot: Greed, else Transmogrification where the game offers that instead */
        val xKind: String get() = if (!greed && transmog) "transmog" else "greed"
        /** the four slots in the game's order, and whether the game offers each */
        val slots: List<Pair<String, Boolean>> get() = listOf("need" to need, xKind to (greed || transmog), "de" to de, "pass" to true)
        val offered: List<String> get() = slots.filter { it.second }.map { it.first }
        fun can(kind: String) = slots.any { it.first == kind && it.second }
    }

    sealed class Act {
        /** roll [kind] on roll [id] now (one press = one roll) */
        data class Roll(val id: Int, val kind: String) : Act()
        /** the highlight moved (or stayed): draw it, nothing else */
        object Select : Act()
        /** B: the window folds (the fight's small panel / the pill) - never a Pass */
        object Minimise : Act()
    }

    /** the highlighted roll (-1: none yet) and its highlighted choice */
    var rollId = -1
        private set
    var choice: String? = null
        private set
    /** the highlight was put on [rollId] / [choice] by the player (a finger's tap past the guard, a D-pad Left / Right): a finger on it
     *  rolls. Never by a default placement */
    var armed = false
        private set
    /** the clock ([now]'s) of the last change of the layout: taps only select until [GUARD_MS] after it */
    var changedAt = Long.MIN_VALUE / 2
        private set
    private var ids: List<Int> = emptyList()

    /**
     * The rolls on screen now, in their order, at [now]. A changed list (a roll answered, gone or new) is a layout change; a highlighted
     * roll that left gives the cursor to the one that took its place (else the one before), on Greed; a choice the game no longer offers
     * goes back to Greed.
     */
    fun sync(items: List<Item>, now: Long) {
        val newIds = items.map { it.id }
        if (newIds != ids) {
            changedAt = now
            if (items.isEmpty()) { rollId = -1; choice = null; armed = false }
            else if (newIds.indexOf(rollId) < 0) {
                val was = ids.indexOf(rollId)
                val at = if (was < 0) 0 else was.coerceAtMost(items.size - 1)
                rollId = items[at].id; choice = defaultOf(items[at]); armed = false
            }
            ids = newIds
        }
        val cur = items.firstOrNull { it.id == rollId } ?: return
        if (choice == null || !cur.can(choice!!)) { choice = defaultOf(cur); armed = false }
    }

    /** the window opened or grew (a fight's end, the player's tap): the cursor on Greed, and the guard from [now] */
    fun reset(items: List<Item>, now: Long) {
        sync(items, now)
        changedAt = now
        items.firstOrNull { it.id == rollId }?.let { choice = defaultOf(it) }
        armed = false
    }

    /** the window shows roll [id] for a reason of the game's (its bind confirm asks): the cursor goes there; a layout change */
    fun force(id: Int, items: List<Item>, now: Long) {
        if (id == rollId) return
        val it = items.firstOrNull { x -> x.id == id } ?: return
        rollId = id; choice = defaultOf(it); changedAt = now; armed = false
    }

    /** the strip changed under the finger without the list changing (a bind confirm came or went on the shown roll): the guard from [now] */
    fun changed(now: Long) { changedAt = now }

    /** a tap made now ([now]) is inside the guard: it may only select */
    fun guarded(now: Long) = now - changedAt < GUARD_MS

    /** a finger on a roll's card: that roll, on Greed (never a roll) */
    fun pick(id: Int, items: List<Item>): Act {
        val it = items.firstOrNull { x -> x.id == id } ?: return Act.Select
        if (id != rollId) { rollId = id; choice = defaultOf(it); armed = false }
        return Act.Select
    }

    /** a finger on choice [kind] of roll [id] at [now]: the highlighted AND armed one, past the guard, rolls; anything else only selects
     *  (past the guard it arms the highlight there; inside it the highlight moves unarmed) */
    fun tap(id: Int, kind: String, items: List<Item>, now: Long): Act {
        val it = items.firstOrNull { x -> x.id == id } ?: return Act.Select
        if (!it.can(kind)) return Act.Select
        val inGuard = guarded(now)
        if (id == rollId && kind == choice && armed && !inGuard) return Act.Roll(id, kind)
        rollId = id; choice = kind; armed = !inGuard
        return Act.Select
    }

    /** a press of the pad's [key] (the game's names: PAD1 A, PAD2 B, PADDLEFT ...): null = not the window's */
    fun key(key: String, items: List<Item>): Act? {
        if (key == "PAD2") return Act.Minimise
        if (items.isEmpty()) return null
        val i = items.indexOfFirst { it.id == rollId }.let { if (it < 0) 0 else it }
        val cur = items[i]
        if (rollId != cur.id || choice == null || !cur.can(choice!!)) { rollId = cur.id; choice = defaultOf(cur); armed = false }
        return when (key) {
            "PAD1" -> Act.Roll(cur.id, choice!!)
            "PADDLEFT", "PADDRIGHT" -> {
                val off = cur.offered
                val at = off.indexOf(choice).coerceAtLeast(0)
                choice = off[(at + if (key == "PADDLEFT") -1 else 1).coerceIn(0, off.size - 1)]
                armed = true                        // the player put it here: a finger on it rolls
                Act.Select
            }
            "PADDUP", "PADDDOWN" -> {
                val to = items[(i + if (key == "PADDUP") -1 else 1).coerceIn(0, items.size - 1)]
                if (to.id != rollId) { rollId = to.id; choice = defaultOf(to); armed = false }   // the new roll's default: not armed
                Act.Select
            }
            else -> null
        }
    }

    companion object {
        /** after a change of the layout a tap only selects for this long (a finger aimed at a button that just moved never rolls) */
        const val GUARD_MS = 350L

        /** the choice the cursor starts on: Greed's slot (Greed / Transmog) when offered, else the nearest offered (the later one on a
         *  tie: Disenchant before Need, Pass last) */
        fun defaultOf(it: Item): String {
            val slots = it.slots
            if (slots[1].second) return slots[1].first
            for (d in 1..3) {
                val hi = 1 + d; val lo = 1 - d
                if (hi < slots.size && slots[hi].second) return slots[hi].first
                if (lo >= 0 && slots[lo].second) return slots[lo].first
            }
            return "pass"
        }
    }
}
