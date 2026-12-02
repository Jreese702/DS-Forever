package com.jrees.wowcompanion

import android.os.SystemClock
import org.json.JSONObject

/**
 * SMART GRAPHICS' MENU (the user, 2026-12-02: "the Smart graphics REALLY has potential. we need to build menus for this into our addon.
 * the main one for now is enabling the smart mode, setting a FPS target and render scale minimum. we might work on some city specific
 * profiles and also using the machine learning button as well but thats just for us"). The picks: a "Smart Graphics" tile in Settings >
 * Performance beside Frame limit and Render size, shown only while Forever Smart Graphics is installed and on; "Find my best settings"
 * and "Save as city profile" in TEST builds only ([testOnly]).
 *
 * THE GAME'S OWN VALUES: what the band shows is the add-on's "fsg" document (Hub hub90) - smart mode, its target, its lowest render scale,
 * the game's frame rate and RenderScale read in the game - never just what the app last sent ([Live]). The app's presses go to the
 * add-on by the fourth page's codes 29-33 (PadMapModel.fsg*Cells, Book b94) through the host's [send]; Smart Graphics makes every
 * graphics write through its own functions (the owner's ruling, "It takes over"): DS Forever writes no CVar for it.
 */
object SmartGraphicsMenu {
    const val TARGET_MIN = 20
    const val TARGET_MAX = 240
    const val TARGET_STEP = 5
    const val FLOOR_MIN = 33
    const val FLOOR_MAX = 100
    const val FLOOR_STEP = 5
    /** a document older than this (the heartbeat is 15 s) says nothing about now: the band's readout shows no numbers */
    const val STALE_MS = 40_000L
    /** a press's value waits this long for the add-on's word before the next step starts from the document's again */
    const val PENDING_MS = 3_000L

    enum class Cal { NONE, RUNNING, READY }

    /** the add-on's last answer: [op] mode / target / floor / find / save, [why] its word when refused, [n] its count (a new one) */
    data class Ack(val op: String, val ok: Boolean, val why: String?, val n: Int)

    /** one "fsg" document; [at] its arrival (SystemClock.uptimeMillis) */
    data class Doc(val installed: Boolean, val on: Boolean = false, val target: Int = 60, val floor: Int = 75, val fps: Int? = null,
                   val scale: Int? = null, val cal: Cal = Cal.NONE, val saved: Int = 0, val savedAt: String? = null, val ack: Ack? = null,
                   val version: String = "", val at: Long = 0L)

    fun parse(msg: JSONObject, now: Long = SystemClock.uptimeMillis()): Doc? {
        if (msg.optString("type") != "fsg") return null
        fun int(k: String): Int? = if (msg.has(k) && !msg.isNull(k)) msg.optDouble(k, Double.NaN).takeIf { !it.isNaN() }?.toInt() else null
        val a = msg.optJSONObject("a")?.let { Ack(it.optString("op"), it.optBoolean("ok", false), it.optString("why").ifEmpty { null }, it.optInt("n", 0)) }
        return Doc(installed = int("i") == 1, on = int("on") == 1,
            target = (int("t") ?: 60).coerceIn(TARGET_MIN, TARGET_MAX), floor = (int("f") ?: 75).coerceIn(FLOOR_MIN, FLOOR_MAX),
            fps = int("fps")?.coerceAtLeast(0), scale = int("rs")?.coerceAtLeast(0),
            cal = when (int("cal")) { 1 -> Cal.RUNNING; 2 -> Cal.READY; else -> Cal.NONE },
            saved = int("n") ?: 0, savedAt = msg.optString("sv").ifEmpty { null }, ack = a, version = msg.optString("v"), at = now)
    }

    // ---------------------------------------------------------------- the steppers (pure)

    /** the FPS target one step ([dir] -1 / +1) from [cur]: 5 fps steps on the fives, 20-240 */
    fun stepTarget(cur: Int, dir: Int): Int {
        val c = cur.coerceIn(TARGET_MIN, TARGET_MAX)
        val n = if (dir > 0) (c / TARGET_STEP + 1) * TARGET_STEP else ((c + TARGET_STEP - 1) / TARGET_STEP - 1) * TARGET_STEP
        return n.coerceIn(TARGET_MIN, TARGET_MAX)
    }

    /** the lowest render scale one step from [cur] %: 5 % steps on the fives, 33-100 (33 the bottom, then 35) */
    fun stepFloor(cur: Int, dir: Int): Int {
        val c = cur.coerceIn(FLOOR_MIN, FLOOR_MAX)
        val n = if (dir > 0) (c / FLOOR_STEP + 1) * FLOOR_STEP else ((c + FLOOR_STEP - 1) / FLOOR_STEP - 1) * FLOOR_STEP
        return n.coerceIn(FLOOR_MIN, FLOOR_MAX)
    }

    // ---------------------------------------------------------------- the live state

    @Volatile var doc: Doc? = null; private set
    private val watchers = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    /** [f] on every document; the returned function removes it (HostEnds) */
    fun onChange(f: () -> Unit): () -> Unit { watchers += f; return { watchers -= f } }
    /** the add-on's document (CompanionHost: "fsg") */
    fun onDoc(msg: JSONObject, now: Long = SystemClock.uptimeMillis()): Boolean {
        val d = parse(msg, now) ?: return false
        set(d)
        return true
    }
    fun set(d: Doc?) {
        val was = doc
        doc = d
        if (d?.ack != null && d.ack.n != was?.ack?.n) ackAt = d.at
        d?.let { if (pendingTarget?.first == it.target) pendingTarget = null; if (pendingFloor?.first == it.floor) pendingFloor = null }
        for (w in watchers) runCatching { w() }
    }

    /** a document from the last [STALE_MS] */
    fun fresh(now: Long = SystemClock.uptimeMillis()): Doc? = doc?.takeIf { now - it.at <= STALE_MS }

    /** test builds only (BuildConfig.TEST_BUILD, ThirdPartyAddons.testBuild): Find my best settings and Save as city profile */
    var testOnly: () -> Boolean = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }

    /**
     * THE TILE IS THERE: a fresh document says whether Smart Graphics is loaded in the game (installed and on); without one (the game not
     * running) the next start's rule (SmartGraphics.inChargeNext: its Install, or a copy found at the last start, not switched off)
     */
    fun shown(now: Long = SystemClock.uptimeMillis(), next: () -> Boolean = { runCatching { SmartGraphics.inChargeNext() }.getOrDefault(false) }): Boolean =
        fresh(now)?.installed ?: next()

    // ---------------------------------------------------------------- the presses

    /** the host's sender (CompanionHost: the fourth page's taps); false = not sent (the game not live, no pad yet). Null = no host */
    @Volatile var send: ((List<Pair<String, Int>>, String) -> Boolean)? = null

    private var pendingTarget: Pair<Int, Long>? = null
    private var pendingFloor: Pair<Int, Long>? = null

    /** the value the next step starts from: a press still waiting for the add-on's word, else the document's */
    fun baseTarget(now: Long = SystemClock.uptimeMillis()): Int =
        pendingTarget?.takeIf { now - it.second < PENDING_MS }?.first ?: doc?.target ?: 60
    fun baseFloor(now: Long = SystemClock.uptimeMillis()): Int =
        pendingFloor?.takeIf { now - it.second < PENDING_MS }?.first ?: doc?.floor ?: 75

    private fun go(cells: List<Pair<String, Int>>?, what: String): Boolean = cells != null && (send?.invoke(cells, what) ?: false)

    fun setMode(on: Boolean): Boolean = go(PadMapModel.fsgModeCells(on), "smart mode ${if (on) "on" else "off"}")
    fun stepTargetBy(dir: Int, now: Long = SystemClock.uptimeMillis()): Boolean {
        val v = stepTarget(baseTarget(now), dir)
        val ok = go(PadMapModel.fsgValueCells(PadMapModel.P4_FSG_TARGET, v), "target $v fps")
        if (ok) pendingTarget = v to now
        return ok
    }
    fun stepFloorBy(dir: Int, now: Long = SystemClock.uptimeMillis()): Boolean {
        val v = stepFloor(baseFloor(now), dir)
        val ok = go(PadMapModel.fsgValueCells(PadMapModel.P4_FSG_FLOOR, v), "lowest render $v %")
        if (ok) pendingFloor = v to now
        return ok
    }
    /** test builds only: 0 start / 1 finish / 2 stop */
    fun find(op: Int): Boolean = testOnly() && go(PadMapModel.fsgFindCells(op), "find my best settings $op")
    fun saveCity(): Boolean = testOnly() && go(PadMapModel.fsgSaveCells(), "save as city profile")

    // ---------------------------------------------------------------- words (terse; es / fr in the app's i18n)

    /** the band's readout: "Now: 52 fps · render 72 %" as its two parts (Tr.t per part); none without a fresh document */
    fun readout(d: Doc?): List<String> {
        if (d == null) return listOf("Now: no reading")
        return listOfNotNull(d.fps?.let { "Now: $it fps" } ?: "Now: no reading", d.scale?.let { "render $it %" })
    }

    /** when the last NEW answer came (a refusal is shown for [ACK_MS] after it) */
    private var ackAt = Long.MIN_VALUE / 2
    const val ACK_MS = 8_000L
    /** the refusal to show now, or null */
    fun refusalNow(now: Long = SystemClock.uptimeMillis()): String? = if (now - ackAt <= ACK_MS) refusal(doc?.ack) else null

    /** the last answer's words when the add-on refused (a fresh answer only) */
    fun refusal(a: Ack?): String? = if (a == null || a.ok) null else when (a.why) {
        "busy" -> "Smart mode waits for Find my best settings"
        "combat" -> "Not in a fight"
        "missing" -> "Smart Graphics is not loaded"
        "old" -> "Update Smart Graphics"
        "nowhere" -> "No place to save"
        else -> "Refused"
    }

    /** the tests: forget everything */
    fun reset() { doc = null; ackAt = Long.MIN_VALUE / 2; pendingTarget = null; pendingFloor = null; send = null; testOnly = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) } }
}
