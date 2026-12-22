package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * DESKTOP CLICKS THE PAD (the user's pick 2026-11-18, "Desktop clicks on the PC"). While streaming, the companion's presses of the
 * add-on's hidden TapPad cells went as touches over the stream video (Moonlight touch -> Sunshine -> the PC's mouse), and the PC's WoW saw
 * each one +/- 1 px from where it was aimed (test 1496's taps.log: pnav aimed 15.5 seen 14.0, iact aimed 53.9 seen 54.0 = ibuy's)
 * whatever TapCal measured or nudged - the pad's rows are 2 px tall. Now, when DS Forever Desktop's welcome says "pad_click" (Desktop
 * 0.2.42) on a pinned wss connection, each batch goes to Desktop as ONE bridge message in the pad's own game px (the row's centre pixel,
 * the column's centre: [cellPoint]) with its waits, and Desktop clicks that exact pixel in the PC's WoW (PadClick.cs). The touch over
 * the video is no longer used for the pad; it stays only for an older Desktop (no caps) - [route]. Local is unchanged.
 *
 * NO CURSOR ON THE STREAM (the user, 2026-11-18: "the cursor is also visible for all of the clicks unlike when playing on the thor which
 * is really distracting"), and QUIET CLICKS ONLY (the user's ruling 2026-11-19: "Off once quiet clicks work"): Desktop only ever POSTS
 * the click to WoW's window - never SendInput, never a cursor move, never WoW brought to the front; the PC's own user keeps control.
 * There is no real-click fallback any more (fix/desk-click-switch removed the post -> input switch, its resends and its park). Every
 * batch is still checked against the add-on's own press ring (Hub's `rx`, TapPad pad23) by sequence ([check]); when [MISSES] posted
 * batches in a row go unseen, ONE terse line goes to the tap log and to Desktop's log ("pad_click_unseen") - nothing is pressed any
 * other way - and it is said again only after a posted press has been seen once more.
 * A press that lands on another row than meant is still TapCal's note ("tap landed off ... (desktop click)"): it should not happen.
 * Pure but for [link] (BridgeLog sets it) and the tap log.
 */
object DeskClicks {
    /** Desktop's bridge connection while it says "pad_click" on a pinned wss session; null = none (the touch path, or Local) */
    fun interface Link { fun send(text: String): Boolean }
    @Volatile var link: Link? = null
        set(v) {
            // issue 714 (diagnostics only): how often the link was set and dropped this run, and when it last changed, for the report
            synchronized(linkFacts) { if (v != null) linkSets++ else if (field != null) linkDrops++; linkChangedAt = System.currentTimeMillis() }
            field = v
        }

    // ---- issue 714: read-only facts for the problem report (the click route in use; nothing here is decided on them)
    private val linkFacts = Any()
    @Volatile var linkSets = 0; private set
    @Volatile var linkDrops = 0; private set
    /** wall clock of the last set or drop, 0 = never */
    @Volatile var linkChangedAt = 0L; private set
    /** Desktop's version and caps as its welcome said them ("" / empty = not said, or a Desktop that does not say them) */
    @Volatile var desktopVersion = ""; private set
    @Volatile var desktopCaps: List<String> = emptyList(); private set
    /** the bridge's welcome (BridgeLog): Desktop's version and caps, kept for the report only */
    fun welcomed(version: String, caps: List<String>) {
        desktopVersion = version.take(24).filter { it.isLetterOrDigit() || it == '.' || it == '-' }
        desktopCaps = caps.map { c -> c.take(24).filter { it.isLetterOrDigit() || it == '_' } }.filter { it.isNotEmpty() }.take(12)
    }
    /** the "posted presses not landing" line was said this run, and how many times */
    @Volatile var unseenSaidTotal = 0; private set
    /** the posted presses not seen in a row right now ([MISSES] = the line) */
    val missesNow: Int @Synchronized get() = misses

    enum class Route { LOCAL, DESKTOP, STREAM_TOUCH }

    /** where a pad press goes: Local = the launcher (unchanged); streaming = Desktop when it clicks, else the old touch over the video */
    fun route(streaming: Boolean, linked: Boolean): Route = when { !streaming -> Route.LOCAL; linked -> Route.DESKTOP; else -> Route.STREAM_TOUCH }
    fun route(): Route = route(PlayGate.streamingNow(), link != null)

    const val VERIFY_MS = 3_500L
    const val MISSES = 2
    /** (the 1690 review: 16 forgot a long batch once 16 single letters waited behind it, and the taps after them went too early: "stale") */
    const val KEEP = 64
    /** always "post": quiet clicks only (the user's ruling 2026-11-19, "Off once quiet clicks work") */
    const val mode = "post"
    @Volatile var postSeen = false
        private set
    private var misses = 0
    /** the "not landing" line was said and no posted press has been seen since */
    private var unseenSaid = false

    /** one cell's aim: game px (the pixel's middle) and its row (for TapCal's landing check) */
    data class Cell(val gx: Double, val gy: Double, val top: Double, val ch: Double)

    /**
     * Cell [op, col]'s point in the pad's own game px, or null (unknown cell, no geometry, outside the pad's screen): the column's
     * centre and the row's CENTRE PIXEL's middle (top + ch/2 + 0.5 = TapCal.cellY with no fit; a 2-px row's own pixel, never the edge it
     * shares). The row's top is the add-on's own word (pad23 `off`) when it names the row, else the grid's.
     */
    fun cellPoint(pad: JSONObject?, op: String, col: Int): Cell? {
        if (pad == null) return null
        val rows = pad.optJSONObject("rows") ?: return null
        if (!rows.has(op)) return null
        val row = rows.optInt(op, -1)
        val cw = pad.optDouble("cw", 0.0); val ch = pad.optDouble("ch", 0.0)
        val pw = pad.optDouble("pw", 0.0); val ph = pad.optDouble("ph", 0.0)
        if (row < 0 || cw <= 0 || ch <= 0 || pw <= 0 || ph <= 0) return null
        if (col < 0 || col >= pad.optInt("cols", 0)) return null
        val real = pad.optJSONObject("off")?.let { o -> if (o.has(op)) o.optDouble(op, Double.NaN).takeIf { !it.isNaN() } else null }
        val top = real ?: (pad.optDouble("y", 0.0) + row * ch)
        val gx = pad.optDouble("x", 0.0) + (col + 0.5) * cw + 0.5
        val gy = TapCal.cellY(top, ch, null)
        if (gx < 0 || gy < 0 || gx >= pw || gy >= ph) return null
        return Cell(gx, gy, top, ch)
    }

    /** a game point (a game control's own box) inside the pad's screen, or null */
    fun gamePoint(pad: JSONObject?, gx: Double, gy: Double): Pair<Double, Double>? {
        val pw = pad?.optDouble("pw", 0.0) ?: 0.0; val ph = pad?.optDouble("ph", 0.0) ?: 0.0
        if (pw <= 0 || ph <= 0 || gx < 0 || gy < 0 || gx >= pw || gy >= ph) return null
        return gx to gy
    }

    /** the "pad_click" message (pure): [taps] = (game x, game y, ms before it); always posted, never a park */
    fun message(id: Long, pw: Double, ph: Double, taps: List<Triple<Double, Double, Long>>): JSONObject {
        val a = JSONArray()
        for ((x, y, w) in taps) a.put(JSONObject().put("x", r2(x)).put("y", r2(y)).put("w", w.coerceIn(0L, 1000L)))
        return JSONObject().put("t", "pad_click").put("id", id).put("mode", mode).put("park", false).put("pw", pw).put("ph", ph)
            .put("taps", a)
    }

    /** the one "posted presses not landing" note for Desktop's log (pure) */
    fun unseenMessage(n: Int): JSONObject = JSONObject().put("t", "pad_click_unseen").put("n", n)
    private fun r2(v: Double) = Math.round(v * 100.0) / 100.0

    /**
     * fix/desk-click-switch (test 1497's taps.log, 01:03:40-45: the posted pnav presses WERE in the add-on's "# landed n=12" ring, yet
     * the app had switched to real clicks at 01:03:44, a second before that report came, and the real clicks then mostly went unseen):
     * a batch is judged by SEQUENCE, not by a guess at how late a report is. Its result says when Desktop pressed it ([Batch.doneAt]);
     * the ring's presses are matched to the OLDEST batch holding the cell (presses happen in order); a pressed batch counts as unseen
     * only once the ring shows a press of a LATER batch (it has moved past it) or, while nothing lands at all, once a report comes
     * [VERIFY_MS] after its press; a ring that moved by more presses than it lists ([ringGap]) leaves the older batches unknown.
     */
    private class Batch(val id: Long, val at: Long, val cells: List<Pair<String, Int>>?, val retry: Boolean,
                        val onFail: (String) -> Unit, val taps: Int = cells?.size ?: 0, val waits: List<Long> = emptyList(),
                        /** issue 738: the cells of the later parts of the same batch, not sent yet ([sendSplit]) */
                        var rest: List<Pair<String, Int>> = emptyList()) {
        /** issue 738: Desktop answered it ([sendSplit] waits for this before the next part) */
        val answered = CountDownLatch(1)
        /** its own time on the PC: its waits, its presses' holds and the rest after it */
        val ownMs: Long = waits.sum() + taps * HOLD_MS + TAIL_MS
        val seen = HashSet<Int>()               // the indexes of its cells the ring showed
        val landed: Boolean get() = seen.isNotEmpty()
        var result: String? = null
        var doneAt = 0L
        var checked = false
        var unknown = false
    }
    private val batches = object : LinkedHashMap<Long, Batch>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Batch>?) = size > KEEP
    }
    /** partial batches' unpressed cells, sent once more ([takePartials]) */
    private val partials = ArrayList<Pair<Long, List<Pair<String, Int>>>>()

    /**
     * Batch [id] to Desktop now (TapBridge's worker, after the quiet pad): [cells] = the pad cells (null = game points: never checked
     * against the ring, never sent again), [pts] their game px, [waits] the ms before each. False = no link (nothing sent).
     */
    fun send(id: Long, cells: List<Pair<String, Int>>?, pts: List<Pair<Double, Double>>, waits: List<Long>, pw: Double, ph: Double,
             retry: Boolean, now: Long, onFail: (String) -> Unit): Boolean = post(id, cells, pts, waits, pw, ph, retry, now, emptyList(), onFail) != null

    private fun post(id: Long, cells: List<Pair<String, Int>>?, pts: List<Pair<Double, Double>>, waits: List<Long>, pw: Double, ph: Double,
                     retry: Boolean, now: Long, rest: List<Pair<String, Int>>, onFail: (String) -> Unit): Batch? {
        val l = link ?: return null
        val w = pts.indices.map { waits.getOrElse(it) { 0L } }
        val b = Batch(id, now, cells, retry, onFail, pts.size, w, rest)
        synchronized(this) { batches[id] = b }
        val msg = message(id, pw, ph, pts.mapIndexed { i, p -> Triple(p.first, p.second, w[i]) })
        val ok = runCatching { l.send(msg.toString()) }.getOrDefault(false)
        if (!ok) { synchronized(this) { batches.remove(id) }; return null }
        return b
    }

    // ---- issue 738 (the player, 1.0.61: "Cannot send message via chat"; a long Guild message, streaming with Desktop clicks): Desktop
    // refuses a WHOLE pad_click batch, nothing pressed, when it holds more than PadClick.MaxTaps (32) taps ("too_many"), or when its taps
    // plus the clicks of the last second pass PadClick.MaxPerSecond (25) ("rate") - so ANY batch over 25 taps was refused, and a chat
    // resync (target, clear, every letter again) of a message near 30 letters never went: every retype refused again, the message stuck.
    // Desktop is not changed (the fix works with every Desktop already out): the Thor sends a long batch as consecutive pad_click batches
    // that fit both limits, each with its own id, one after the other on TapBridge's worker, each only once the one before was answered
    // (Desktop drops a batch that waited 2.5 s in its queue, so they are never all sent at once). The first part keeps the batch's lead
    // wait; every later part's first tap keeps the in-batch spacing, so the waits between taps are the batch's own. A part Desktop
    // refuses (or cuts short, or never answers) stops the rest: never half a message typed and then more letters after a gap.

    /** Desktop's PadClick.MaxTaps (desktop/src/DsfDesktop.Core/Wow/PadClick.cs): a batch with more taps is refused whole ("too_many") */
    const val MAX_TAPS = 32
    /** Desktop's PadClick.MaxPerSecond: a batch is refused whole ("rate") when its taps and the clicks of the second before it pass this */
    const val MAX_PER_SECOND = 25
    /** Desktop's PadClick.HoldMs and TailMs: a press is held this long, and the rest after a batch (the press times' estimate) */
    private const val HOLD_MS = 16L
    private const val TAIL_MS = 30L
    /** a part not answered within its own taps' time and this: the rest is not sent */
    const val PART_ANSWER_MS = 4_000L
    /** how long a part waits at most for Desktop's per-second limit before it goes all the same (Desktop then decides) */
    const val RATE_HOLD_MS = 3_000L
    /** a batch not answered after this no longer counts toward the per-second estimate */
    private const val PENDING_MS = 8_000L
    /** issue 738 (2026-12-21): a batch goes to Desktop only once the ones before it need at most this much longer. Desktop drops a batch that
     *  waited more than 2.5 s in its queue (PadClick.StaleS), so the chat's check right behind a retype's last part of 15 taps or more was
     *  never pressed. Held here it is pressed at the same moment, straight after them (a second to spare: the PC's own waits can run long) */
    private const val AHEAD_MS = 1_500L
    /** when Desktop pressed each recent click, estimated from its answers (late rather than early: the estimate only ever holds back) */
    private val pressedAt = ArrayList<Long>()

    /** batch [b]'s [n] presses, answered "[state]" at [now] (under the lock): the last one the tail before a "done" answer (Desktop
     *  notes a press AFTER its hold, so no hold here; a cut-short batch answers with no tail: none), each earlier one its wait and a hold
     *  before the next. Review (issue 738): never earlier than Desktop's own note - one 16 ms early let a press drop out of the Thor's
     *  second while Desktop still counted it, and on a quick LAN the next part was refused "rate" (DeskClicksSplitTest's sweep) */
    private fun pressed(b: Batch, n: Int, state: String, now: Long) {
        pressedAt.removeAll { it <= now - 2_000L }
        var t = now - if (state == "done") TAIL_MS else 0L
        for (i in (minOf(n, b.taps) - 1) downTo 0) { pressedAt += t; t -= b.waits.getOrElse(i) { 0L } + HOLD_MS }
    }

    /** the clicks Desktop's per-second check would count for a batch starting at [now]: the estimated presses of the last second and
     *  every tap of a batch sent and not answered yet (it runs first) */
    @Synchronized fun rateUsed(now: Long): Int {
        pressedAt.removeAll { it <= now - 1_000L }
        return pressedAt.size + batches.values.sumOf { if (it.result == null && now - it.at < PENDING_MS) it.taps else 0 }
    }

    /** issue 738 (2026-12-21): how long Desktop still presses the batches it has and has not answered, one after the other, by their own time
     *  (0 = none; one past its time counts nothing, so a PC that never answers is not waited for) */
    @Synchronized fun leftMs(now: Long): Long {
        var end = 0L
        for (b in batches.values) {
            if (b.at > now) continue                                    // (the clock was set back)
            end = if (b.result != null) maxOf(end, b.doneAt) else maxOf(end, b.at) + b.ownMs
        }
        return (end - now).coerceAtLeast(0L)
    }

    /** what [sendSplit] did: [ok] = every part handed over, [parts] sent, [tailMs] = the last part's own time (its waits and presses) */
    data class Split(val ok: Boolean, val parts: Int, val ids: List<Long>, val tailMs: Long)

    /**
     * Batch [firstId] to Desktop (TapBridge's worker, after the quiet pad), in parts that fit Desktop's limits (above): each part the
     * most taps the per-second estimate allows ([rateUsed]; up to [MAX_TAPS]), held up to [RATE_HOLD_MS] while none fit or the batches
     * before it still need more than [AHEAD_MS]; the next part only once Desktop answered this one "done". [nextId] gives each later part
     * its id, [onPart] is told each part before it goes.
     * Every stop reaches [onFail] once (a refusal through [onResult], as before), the player's own ([stop]) none. Blocks the calling thread
     * while it waits for answers.
     */
    fun sendSplit(firstId: Long, nextId: () -> Long, cells: List<Pair<String, Int>>?, pts: List<Pair<Double, Double>>, waits: List<Long>,
                  pw: Double, ph: Double, retry: Boolean, onFail: (String) -> Unit,
                  onPart: (id: Long, cells: List<Pair<String, Int>>?) -> Unit = { _, _ -> },
                  clock: () -> Long = { System.currentTimeMillis() }, sleep: (Long) -> Unit = { Thread.sleep(it) },
                  answerMs: Long = PART_ANSWER_MS, stop: () -> Boolean = { false }): Split {
        val n = pts.size
        val ids = ArrayList<Long>()
        var s = 0
        while (s < n) {
            // given up by the player (a spoken line, hold to talk's B): the parts not gone yet stay here; what Desktop has it still presses
            if (stop()) return Split(false, ids.size, ids, 0L)
            val heldFrom = clock()
            var room = MAX_PER_SECOND - rateUsed(heldFrom)
            while ((room < 1 || leftMs(clock()) > AHEAD_MS) && clock() - heldFrom < RATE_HOLD_MS) { sleep(50L); room = MAX_PER_SECOND - rateUsed(clock()) }
            if (room < 1) room = MAX_PER_SECOND
            val e = s + minOf(MAX_TAPS, room, n - s)
            val id = if (ids.isEmpty()) firstId else nextId()
            val part = cells?.subList(s, e)?.toList()
            val rest = if (cells != null && e < n) cells.subList(e, n).toList() else emptyList()
            val w = (s until e).map { waits.getOrElse(it) { 0L } }
            onPart(id, part)
            val b = post(id, part, pts.subList(s, e), w, pw, ph, retry, clock(), rest, onFail)
            if (b == null) {
                onFail(if (ids.isEmpty()) "The PC's connection dropped: nothing was sent" else "The PC's connection dropped: the rest was not sent")
                return Split(false, ids.size, ids, 0L)
            }
            ids += id
            val own = b.ownMs
            if (e >= n) return Split(true, ids.size, ids, own)
            runCatching { b.answered.await(own + answerMs, TimeUnit.MILLISECONDS) }
            // no answer in time: the rest is forgotten here (a late "partial" never sends it either)
            val state = synchronized(this) { b.result.also { if (it == null) b.rest = emptyList() } }
            if (state == null) { onFail("The PC didn't answer: the rest was not sent"); return Split(false, ids.size, ids, 0L) }
            // refused / failed: said through onResult; partial: its unpressed cells and the rest go once more, whole ([takePartials])
            if (state != "done") return Split(false, ids.size, ids, 0L)
            s = e
        }
        return Split(true, ids.size, ids, 0L)
    }

    /**
     * Desktop's "pad_click_result" at [now]: a refusal goes to the caller's onFail; a partial batch's unpressed cells go once more
     * ([takePartials]; never a retry's own); the tap log's note, or null
     */
    fun onResult(o: JSONObject, now: Long = System.currentTimeMillis()): String? {
        val id = o.optLong("id", -1L)
        val state = o.optString("state")
        val why = o.optString("why")
        val n = o.optInt("n", 0)
        var again = false
        val b = synchronized(this) {
            batches[id]?.also {
                it.result = state; it.doneAt = now
                val c = it.cells
                // issue 738: a part of a split batch: the later parts' cells go with its own unpressed ones, in order
                if (state == "partial" && c != null && !it.retry && n in 0 until c.size) { partials += id to (c.drop(n) + it.rest); again = true }
                pressed(it, n, state, now)
            }
        } ?: return null
        b.answered.countDown()
        if (state == "done") return null
        if (state == "refused" || state == "failed") runCatching { b.onFail(failText(why)) }
        val dropped = if (!again && state != "done") b.rest.size else 0
        return "desktop click: batch $id $state" + (if (why.isNotEmpty()) " ($why)" else "") + ", $n pressed" +
            (if (again) ", the rest sent again" else "") + if (dropped > 0) ", $dropped later taps not sent" else ""
    }

    fun failText(why: String): String = when (why) {
        "not_streaming" -> "The PC isn't streaming: nothing was pressed"
        "no_wow" -> "WoW isn't running on the PC: nothing was pressed"
        "outside", "no_client" -> "The game's window on the PC doesn't fit the pad: nothing was pressed"
        "rate", "busy", "stale" -> "Too many presses at once: nothing was pressed"
        "not_pinned" -> "The PC's connection isn't secured: nothing was pressed"
        else -> "The PC didn't press it" + if (why.isNotEmpty()) " ($why)" else ""
    }

    /**
     * the add-on saw a press of [op]:[col] (call in the ring's order, oldest first): the OLDEST recent batch holding that cell, not yet
     * seen there, is seen - posting works (the misses start again; a later stop is said once more). The tap log's note, or null.
     */
    @Synchronized fun landed(op: String, col: Int, now: Long): String? {
        for (b in batches.values) {
            val c = b.cells ?: continue
            if (now - b.at > VERIFY_MS * 6) continue
            val i = c.indices.firstOrNull { it !in b.seen && c[it] == (op to col) } ?: continue
            b.seen += i
            b.unknown = false
            misses = 0
            postSeen = true
            if (unseenSaid) { unseenSaid = false; return "desktop clicks: posted presses landing again ($op:$col)" }
            return null
        }
        return null
    }

    /**
     * the ring moved by [hidden] more presses than it lists (never shown): every batch sent before [now] not seen yet may have been one
     * of them - unknown, never counted unseen
     */
    @Synchronized fun ringGap(hidden: Int, now: Long) {
        if (hidden <= 0) return
        for (b in batches.values) if (!b.landed && b.at <= now) b.unknown = true
    }

    /**
     * After each current hub document ([verifiable] = the add-on reports its presses: pad24's strip is in the pad): the batches Desktop
     * pressed ("done") that the ring has moved past, or that a report [VERIFY_MS] after their press still does not show. [MISSES] in a
     * row = posted presses are not landing: ONE line (the tap log, and Desktop's log through [link]), never a fallback, never a resend;
     * said again only after a press was seen. The notes.
     */
    @Synchronized fun check(now: Long, verifiable: Boolean): List<String> {
        if (!verifiable) return emptyList()
        val out = ArrayList<String>()
        val list = batches.values.toList()
        for ((k, b) in list.withIndex()) {
            if (b.checked || b.landed || b.cells == null || b.result != "done" || b.unknown) continue
            val movedPast = list.subList(k + 1, list.size).any { it.landed }
            if (!movedPast && now - b.doneAt < VERIFY_MS) continue
            b.checked = true
            misses++
            if (misses >= MISSES && !unseenSaid) {
                unseenSaid = true
                unseenSaidTotal++
                out += "desktop clicks: posted presses not landing ($misses batches unseen); no fallback"
                link?.let { l -> runCatching { l.send(unseenMessage(misses).toString()) } }
            }
        }
        return out
    }

    /** partial batches' unpressed cells, to send once more (as retries); forgets them */
    @Synchronized fun takePartials(): List<Pair<Long, List<Pair<String, Int>>>> { val l = partials.toList(); partials.clear(); return l }

    /** tests: forget everything */
    @Synchronized fun reset() {
        link = null; postSeen = false; misses = 0; unseenSaid = false; batches.clear(); partials.clear(); pressedAt.clear()
        linkSets = 0; linkDrops = 0; linkChangedAt = 0L; desktopVersion = ""; desktopCaps = emptyList(); unseenSaidTotal = 0
    }
}
