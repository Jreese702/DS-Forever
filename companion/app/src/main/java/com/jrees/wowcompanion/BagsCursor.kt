package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * THE BAGS ROOM'S CURSOR, AHEAD OF THE GAME (the user: "when I look around the bags at different items it lags a lot ... if I push
 * two fast it gets a little lost and inconsistent"; tracking's yes to (a)-(d), 2026-10-22). The add-on still owns the cursor and acts
 * on every press; the app reads the same presses (PadInput, read only: the game still gets every press) and moves its OWN copy at
 * once by the add-on's own rules ([step] = Bags.lua moveCursor), so the gold frame and the item's detail never wait for the round trip.
 * The add-on's documents reconcile it by bags.ctl.mv: each D-pad press on the grid is one move (mv + 1; bags-cur1, it was ctl.seq,
 * which every report bumps), so the presses the game has not answered yet are replayed from ITS cursor, and on any mismatch the game
 * wins at once. Pure.
 */
object BagsCursor {
    /** the grid's width: Bags.lua COLS, BagsView.Grid.COLS */
    const val COLS = 10
    /** no answer from the game this long after a press: the guess is dropped and the game's cursor shows (bags-cur1: the longest
     * wait; Predictor.staleMs is shorter once the answers' own delay is measured) */
    const val STALE_MS = 900L

    data class Bag(val id: Int, val slots: Int)

    val DPAD = setOf("PADDUP", "PADDDOWN", "PADDLEFT", "PADDRIGHT")

    /**
     * One D-pad step from [at] over the OPEN bags in order (Bags.lua moveCursor, line for line). null = the cursor leaves the grid
     * (Up from the top row onto the room's strip, nothing in the hand); the app does not guess the strip.
     */
    fun step(open: List<Bag>, at: Pair<Int, Int>, key: String, pick: Boolean): Pair<Int, Int>? {
        if (open.isEmpty()) return null
        var i = open.indexOfFirst { it.id == at.first }
        var slot = at.second
        if (i < 0) { i = 0; slot = 1 }
        val e = open[i]
        var s = slot.coerceIn(1, maxOf(1, e.slots))
        val row = (s - 1) / COLS; val col = (s - 1) % COLS
        val lastRow = (e.slots - 1) / COLS
        when (key) {
            "PADDLEFT" -> if (s > 1) s -= 1 else if (i > 0) { i -= 1; s = open[i].slots }
            "PADDRIGHT" -> if (s < e.slots) s += 1 else if (i < open.size - 1) { i += 1; s = 1 }
            "PADDUP" -> when {
                row > 0 -> s -= COLS
                i > 0 -> { i -= 1; val p = open[i]; s = minOf(((p.slots - 1) / COLS) * COLS + col + 1, p.slots) }
                !pick -> return null
            }
            "PADDDOWN" -> when {
                row < lastRow -> s = minOf(s + COLS, e.slots)
                i < open.size - 1 -> { i += 1; s = minOf(col + 1, open[i].slots) }
            }
        }
        return open[i].id to s
    }

    /**
     * The app's copy of the cursor. [game] takes each bags.ctl the add-on sends; [press] each press read from the controller.
     * [shown] = the cursor to draw (null = the game's own).
     *
     * bags-cur1 (issue 640, 1.0.43: "Moving through items in bag skip repeatedly if moving too fast"): it reconciles on the add-on's
     * MOVE counter, bags.ctl.mv (+1 only on Bags.lua moveCursor's path), no longer on ctl.seq, which every report bumps (the first
     * press after the hand-over is two reports, "taken" and the move; a note, a pick, a sort...): one such report between two fast
     * moves read as the answer to a move the game had not made yet, so the guess dropped it and the gold frame jumped back to the
     * game's older cursor, then forward again. Each answer is checked: when the game's cursor is not where the presses it answered
     * lead (a press the game did not get, the bags changed under it), the guess goes and the game's cursor shows AT ONCE (no replay
     * through the spot in between), the presses still on their way are not guessed until the game has answered them, and one WCBAGS
     * line ([log]) says guess against game. A press the game never answers is dropped after [staleMs]: three times the answers' own
     * measured delay (at least [SETTLE_MIN_MS]), [STALE_MS] until one is measured, so a missed press no longer holds the guess ahead
     * for most of a second.
     */
    class Predictor {
        /** the presses replayed over the game's cursor: the game's moves baseMv + 1 .. baseMv + moves.size */
        private val moves = ArrayList<String>()
        private var baseMv = -1
        private var gameMv = -1
        /** the game's mv once it has answered every D-pad press the app read (the guessed ones and the ones not guessed) */
        private var expectMv = -1
        /** when each press not yet answered was read (expectMv - gameMv of them, oldest first): the answers' delay */
        private val pressAt = ArrayDeque<Long>()
        private var gameCur: Pair<Int, Int>? = null
        private var open: List<Bag> = emptyList()
        private var pick = false
        private var ok = false
        /** a press the app does not guess (A / B / X / Y, Up onto the strip, a mismatch): no more guesses until the game has caught up */
        private var blocked = false
        private var lastAt = 0L
        /** the game's answer delay, smoothed (-1 = none measured yet) */
        private var delay = -1L
        var shown: Pair<Int, Int>? = null
            private set
        /** one line per mismatch (BagsView: WCBAGS) */
        var log: (String) -> Unit = {}
        /** mismatches so far (guess against game, or presses never answered) */
        var mismatches = 0
            private set

        /** the presses not yet answered by the game that the drawn cursor replays */
        val pending get() = moves.size
        /** D-pad presses read that the game has not answered yet (guessed or not) */
        val unanswered get() = maxOf(0, expectMv - gameMv)

        /** a mismatch was logged for the presses still on their way: their running out is not logged again */
        private var told = false

        private fun clear() { moves.clear(); blocked = false; shown = null; pressAt.clear(); expectMv = gameMv; told = false }

        private fun replay(from: Pair<Int, Int>?, keys: List<String>, open: List<Bag>, pick: Boolean): Pair<Int, Int>? {
            var c = from ?: return null
            for (k in keys) c = step(open, c, k, pick) ?: return c
            return c
        }

        private fun mismatch(what: String) {
            mismatches++; told = true
            log("cursor mismatch: $what")
        }

        /**
         * A document from the add-on: [grid] = it holds the controller on the grid (mode "grid", not on the strip, not equipping),
         * [mv] its ctl.mv (the moves it made), [cur] its cursor, [open] the open bags in order, [pick] something in the hand.
         */
        fun game(grid: Boolean, mv: Int, cur: Pair<Int, Int>?, open: List<Bag>, pick: Boolean, now: Long) {
            val wasMv = gameMv; val wasCur = gameCur; val wasOpen = this.open; val wasPick = this.pick
            gameMv = mv; gameCur = cur; this.open = open; this.pick = pick; ok = grid && cur != null
            if (!ok || expectMv < 0 || mv < wasMv) { clear(); return }     // off the grid, the first document, a /reload
            if (mv != wasMv) {
                lastAt = now
                var t = -1L
                repeat(minOf(mv - wasMv, pressAt.size)) { t = pressAt.removeFirst() }
                if (t >= 0) delay = if (delay < 0) now - t else (delay * 3 + (now - t)) / 4
            }
            if (mv > expectMv) {                                             // moves the app never read (a touch, a press it missed)
                if (moves.isNotEmpty()) mismatch("the game made ${mv - expectMv} move(s) more than the app read; game ${fmt(cur)} (mv $mv)")
                clear(); return
            }
            if (moves.isEmpty()) { shown = null; if (mv >= expectMv) blocked = false; return }
            val done = mv - baseMv
            if (done > 0 && done <= moves.size) {
                val guess = replay(wasCur, moves.subList(0, done), wasOpen, wasPick)
                if (guess != cur) {
                    mismatch("guess ${fmt(guess)} after $done move(s), game ${fmt(cur)} (mv $mv, ${expectMv - mv} unanswered): the game's cursor")
                    moves.clear(); shown = null; blocked = mv < expectMv
                    return
                }
            }
            if (done > 0) repeat(minOf(done, moves.size)) { moves.removeAt(0) }
            baseMv = mv
            if (moves.isEmpty()) { shown = null; if (mv >= expectMv) blocked = false; return }
            shown = replay(cur, moves, open, pick)
        }

        /** a press read from the controller; true when the drawn cursor moved */
        fun press(key: String, now: Long): Boolean {
            if (!ok) return false
            if (key !in DPAD) { if (moves.isNotEmpty() || expectMv > gameMv) blocked = true; return false }
            expectMv++; pressAt.addLast(now); lastAt = now
            if (blocked) return false
            if (moves.isEmpty()) baseMv = gameMv
            val before = shown ?: gameCur
            moves.add(key)
            var at = gameCur ?: return false
            for (k in moves) { val n = step(open, at, k, pick); if (n == null) { blocked = true; break }; at = n }
            shown = at
            return at != before
        }

        /** how long a press may wait for its answer: 3x the measured delay, [SETTLE_MIN_MS]..[STALE_MS] */
        fun staleMs(): Long = if (delay < 0) STALE_MS else (delay * 3).coerceIn(SETTLE_MIN_MS, STALE_MS)

        /** ms until [expire] may drop the guess (for the room's timer); -1 = nothing waits */
        fun staleIn(now: Long): Long = if (moves.isEmpty() && expectMv <= gameMv) -1 else maxOf(0L, lastAt + staleMs() - now)

        /** no answer in [staleMs]: the guess goes (true when it went) */
        fun expire(now: Long): Boolean {
            if (moves.isEmpty() && expectMv <= gameMv) return false
            if (now - lastAt < staleMs()) return false
            if (expectMv > gameMv && !told) mismatch("${expectMv - gameMv} press(es) not answered in ${staleMs()} ms; guess ${fmt(shown)}, game ${fmt(gameCur)} (mv $gameMv)")
            clear(); return true
        }

        private fun fmt(c: Pair<Int, Int>?) = c?.let { "${it.first}:${it.second}" } ?: "none"
    }

    /** the shortest wait for a press's answer (bags-cur1): above the game's frame plus the document's way even at 30 fps */
    const val SETTLE_MIN_MS = 250L

    /**
     * THE HOVER WAIT ONCE (d): the game's quarter second before the FIRST tooltip, then each new item's at once while the player keeps
     * looking (an empty slot between two items keeps it warm for [WARM_MS]). [alpha] = 0..255 for [key] (null = none this frame).
     */
    class WarmFade(private val delay: Long = UiKit.TipFade.DELAY, private val fade: Long = UiKit.TipFade.FADE) {
        private var key: Any? = null
        private var since = 0L
        private var lastShown = Long.MIN_VALUE / 2
        private var lastA = 0
        var animating = false
            private set

        fun alpha(key: Any?, now: Long): Int {
            if (key == null) { if (lastA > 0) lastShown = now; this.key = null; lastA = 0; animating = false; return 0 }
            if (key != this.key) {
                // a tooltip up now (however long ago it was drawn), or one gone only a moment ago: the new one at once
                val warm = lastA > 0 || now - lastShown <= WARM_MS
                this.key = key
                since = if (warm) now - delay - fade else now
            }
            val t = now - since - delay
            val a = if (t <= 0) 0 else if (t >= fade) 255 else (255 * t / fade).toInt()
            animating = a < 255
            lastA = a
            if (a > 0) lastShown = now
            return a
        }

        /** the room left / the controller handed back: the next tooltip waits again */
        fun cold() { key = null; lastA = 0; lastShown = Long.MIN_VALUE / 2; animating = false }

        companion object { const val WARM_MS = 1500L }
    }

    /**
     * THE ACTION ROW ALWAYS SHOWS (the user: "the tooltip on some of the gear in my bag is too big, so I can't see the button glyph
     * options"). The tooltip and its row of glyphs (A Move / X ... / Y More) stand in the room from [top] to [bottom]; [height] measures
     * the tooltip (and what is stacked under its row) at a scale. A tooltip that fits stays at full size; a taller one SHRINKS (down to
     * [MIN_SCALE]); one still too tall is cut at the room's foot with its row pinned there, and scrolls inside its box. The row is
     * never covered and never leaves the room.
     *
     * Returns the scale, the tooltip's top, its drawn height (cut or whole) and how far it can scroll.
     */
    data class Fit(val scale: Float, val y: Float, val h: Float, val scrollMax: Float)

    /**
     * THE RIGHT STICK SCROLLS A CUT TOOLTIP (the user's answer, 2026-10-22: "Right stick"; read only, the game still turns its camera):
     * past [STICK_DEADZONE] the vertical deflection [y] (down +, evdev's) scrolls smoothly, proportional, [STICK_SPEED] px a second at
     * full; [dtMs] since the last step; clamped to 0..[max]. A tooltip that fits ([max] 0) never scrolls.
     */
    const val STICK_DEADZONE = TipCap.DEADZONE
    const val STICK_SPEED = TipCap.SPEED
    fun stickScroll(scrolled: Float, max: Float, y: Float, dtMs: Long): Float = TipCap.stick(scrolled, max, y, dtMs)   // now shared

    /**
     * THE FULL TOOLTIP EVERY TIME (bags-tip1, the user 2026-11-13: "the tool tip shows one thing for a half second and has to load the
     * rest and reloads the tool tip. I want it to feel fast and load that tool tip as its full description each time";
     * E:/wow-build/bags_design_1113.md fix 1). The last FULL tooltip of each item is kept, keyed on bag, slot, item id and count
     * ([id]), so a document without one (a bags refresh, the heartbeat, an older add-on's stand-in time) never drops the card back to
     * the stand-in. [pick] chooses, in order: the game's tooltip for this item when it is complete; the kept one; the card shown last,
     * HELD up to [holdMs] after the last real card (warm: no stand-in flash between two items, nor while a fresh read is on its way);
     * the game's loading one; the stand-in (name, type, count) only when nothing ever came for the item. A tooltip with no lines,
     * none or loading is never kept. What is worn changing ([worn]) forgets the kept ones (their compare). Pure.
     */
    class TipMemory(private val holdMs: Long = HOLD_MS, private val max: Int = MAX) {
        /** what to draw: [tip] for the item [name] / [quality]; [held] = the previous card standing in (draw again soon) */
        data class Card(val key: String, val tip: JSONObject, val name: String, val quality: Int, val held: Boolean = false, val stand: Boolean = false)

        private val kept = object : LinkedHashMap<String, JSONObject>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONObject>?) = size > max
        }
        private var last: Card? = null
        private var lastAt = Long.MIN_VALUE / 2
        private var wornSig: String? = null

        val size get() = kept.size

        fun id(key: String, count: Int) = "$key x$count"

        /** a tooltip document [t] about item [key] (count [count]): kept when complete; true when it was */
        fun offer(t: JSONObject?, key: String, count: Int): Boolean {
            if (t == null || t.optString("key") != key || !complete(t)) return false
            kept[id(key, count)] = t
            return true
        }

        /** the signature of what is worn: a change forgets every kept tooltip (their "Currently Equipped" and stat changes) */
        fun worn(sig: String?) {
            if (sig == wornSig) return
            if (wornSig != null) kept.clear()
            wornSig = sig
        }

        fun forget() { kept.clear(); last = null; lastAt = Long.MIN_VALUE / 2 }

        /** bags-gear1 (D4a): the full tooltip kept for item [key] (count [count]), or null; the Character room's slide-out card */
        fun kept(key: String, count: Int): JSONObject? = kept[id(key, count)]

        fun pick(key: String, count: Int, live: JSONObject?, name: String, quality: Int, now: Long, stand: () -> JSONObject): Card {
            val mine = live?.takeIf { it.optString("key") == key }
            offer(mine, key, count)
            kept[id(key, count)]?.let { t -> return Card(key, t, name, quality).also { last = it; lastAt = now } }
            val l = last
            if (l != null && now - lastAt <= holdMs) return l.copy(held = true)
            if (mine != null && (mine.optJSONArray("lines")?.length() ?: 0) > 0 && !mine.optBoolean("none")) return Card(key, mine, name, quality)
            return Card(key, stand(), name, quality, stand = true)
        }

        companion object {
            /** the previous card stays this long while the next item's full tooltip is on its way (the design's "about 300 ms") */
            const val HOLD_MS = 300L
            /** kept tooltips: more than the bags hold (4 bags and the backpack are under 120 slots) */
            const val MAX = 160
            fun complete(t: JSONObject): Boolean =
                !t.optBoolean("none") && !t.optBoolean("loading") && (t.optJSONArray("lines")?.length() ?: 0) > 0
        }
    }

    const val MIN_SCALE = 0.62f
    private const val SCALE_STEP = 0.04f

    fun fit(top: Float, bottom: Float, rowY: Float, plateH: Float, maxH: Float = Float.MAX_VALUE, height: (Float) -> Float): Fit {
        // feat/tooltip-scroll ([maxH], TipCap.MAX_H): the tooltip itself is never taller than the cap; cut, its window stands by its row
        val room = minOf(bottom - top, maxH + plateH)
        var s = 1f
        while (true) {
            val h = height(s)
            if (h + plateH <= room) return Fit(s, maxOf(top, minOf(rowY, bottom - plateH - h)), h, 0f)
            if (s <= MIN_SCALE + 1e-4f) {
                val win = room - plateH
                return Fit(s, maxOf(top, minOf(rowY, bottom - plateH - win)), win, h - win)
            }
            s = maxOf(MIN_SCALE, s - SCALE_STEP)
        }
    }
}
