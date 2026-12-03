package com.jrees.wowcompanion

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * SMART GRAPHICS' MENU (the user, 2026-12-02: "the Smart graphics REALLY has potential. we need to build menus for this into our addon";
 * then, the same day: "the smart mode settings are too complicated for me. I need you to simplify it majorly. I want smart graphics to just
 * have 2 options. Open world / City. under those options I want some presets ... that give it that Performance Vs Quality Scale"; the
 * picks: 5 steps, the numbers measured on both devices, the old FPS target / render scale / Find my best settings / city profile controls
 * gone from the menu - /fsg in the game still reaches everything). A "Smart Graphics" tile in Settings > Performance, shown only while
 * Forever Smart Graphics is installed and on: Smart graphics On / Off, an Open world row and a City row of five steps each
 * ([SmartPresets]: Performance .. Quality), and in TEST builds "Measure this spot" ([testOnly]).
 *
 * THE GAME'S OWN VALUES: what the band shows of the game is the add-on's "fsg" document (Hub hub91) - smart mode, the place kind, the
 * two presets the add-on holds, the game's frame rate and RenderScale - never just what the app last sent ([Doc]). The app works out
 * both rows' (target, lowest render) pairs from the device, frame generation and the frame limit ([wanted]) and sends them by the fourth
 * page's codes 30 / 31 (PadMapModel.fsgPresetsCells, Book b95) whenever the add-on holds other ones ([sync]: a pick, a frame generation
 * or frame limit change, a document that says otherwise); the ADD-ON applies the Open world or the City pair through Smart Graphics' own
 * SetTarget / SetFloor when the place kind changes (never in a fight). DS Forever writes no CVar for it.
 *
 * MEASURE THIS SPOT (test builds): code 32 starts the add-on's measurement (render scale held at 100 .. 33 % by a Smart Graphics profile
 * hold, the game's fps sampled at each); its "fsgm" document comes back here and is written to
 * Android/data/<app>/files/fsg_measure/<device>_<fg>_<place>_<time>.json ([onMeasure]): numbers only, no name, realm or character.
 */
object SmartGraphicsMenu {
    /** a document older than this (the heartbeat is 15 s) says nothing about now: the band's readout shows no numbers */
    const val STALE_MS = 40_000L
    /** a send the add-on has not taken yet is sent again after this long (a document still saying the old pair) */
    const val RESYNC_MS = 10_000L

    enum class Cal { NONE, RUNNING, READY }

    /** the add-on's last answer: [op] mode / ow / city / measure, [why] its word when refused, [n] its count (a new one) */
    data class Ack(val op: String, val ok: Boolean, val why: String?, val n: Int)

    /**
     * one "fsg" document; [at] its arrival (SystemClock.uptimeMillis). [place] Smart Graphics' place kind (city / outdoor / dungeon /
     * raid / battleground / arena); [ow] / [city] the (target, floor %) pairs the add-on holds (null = none yet); [measuring] the
     * measurement's step now (1..[measureOf], 0 = none)
     */
    data class Doc(val installed: Boolean, val on: Boolean = false, val target: Int = 60, val floor: Int = 75, val fps: Int? = null,
                   val scale: Int? = null, val cal: Cal = Cal.NONE, val ack: Ack? = null, val version: String = "", val at: Long = 0L,
                   val place: String? = null, val ow: Pair<Int, Int>? = null, val city: Pair<Int, Int>? = null,
                   val measuring: Int = 0, val measureOf: Int = 0,
                   /**
                    * feat/city-cpu (Hub hub94): where the graphics profile here comes from - Smart Graphics' own Location.ProfileFor:
                    * "held" / "place" (a place override) / "type" (the place kind's profile) / "default" (null = not read) - its name
                    * ([profileName]) and whether it IS the Default profile ([profileDefault])
                    */
                   val profileFrom: String? = null, val profileName: String? = null, val profileDefault: Boolean = true)

    fun parse(msg: JSONObject, now: Long = SystemClock.uptimeMillis()): Doc? {
        if (msg.optString("type") != "fsg") return null
        fun int(k: String): Int? = if (msg.has(k) && !msg.isNull(k)) msg.optDouble(k, Double.NaN).takeIf { !it.isNaN() }?.toInt() else null
        fun pair(t: String, f: String): Pair<Int, Int>? { val a = int(t); val b = int(f); return if (a != null && b != null) a to b else null }
        val a = msg.optJSONObject("a")?.let { Ack(it.optString("op"), it.optBoolean("ok", false), it.optString("why").ifEmpty { null }, it.optInt("n", 0)) }
        return Doc(installed = int("i") == 1, on = int("on") == 1,
            target = (int("t") ?: 60).coerceIn(SmartPresets.TARGET_MIN, SmartPresets.TARGET_MAX),
            floor = (int("f") ?: 75).coerceIn(SmartPresets.FLOOR_MIN, SmartPresets.FLOOR_MAX),
            fps = int("fps")?.coerceAtLeast(0), scale = int("rs")?.coerceAtLeast(0),
            cal = when (int("cal")) { 1 -> Cal.RUNNING; 2 -> Cal.READY; else -> Cal.NONE },
            ack = a, version = msg.optString("v"), at = now, place = msg.optString("pk").ifEmpty { null },
            ow = pair("ot", "of"), city = pair("ct", "cf"), measuring = (int("m") ?: 0).coerceAtLeast(0), measureOf = (int("mn") ?: 0).coerceAtLeast(0),
            profileFrom = msg.optString("ps").takeIf { it in PROFILE_FROM }, profileName = msg.optString("pn").ifEmpty { null }?.take(40),
            profileDefault = int("pd") != 0)
    }

    // ---------------------------------------------------------------- what the rows send

    /**
     * frame generation in the running game (else the next start's), the frame limit on the game's frames (0 = Off) and [smart] Smart
     * Graphics' smart mode on (the add-on's last document): while it is on the frame limit caps no step (the user's pick, 2026-12-02:
     * "Ignore the limit"; [SmartPresets.resolve])
     */
    data class Frames(val fg: Boolean, val multiplier: Int, val limit: Int, val smart: Boolean = false)

    /**
     * the running game's frame generation (FrameGen.live: the quick menu's change in the running game, feat/city-cpu - the launch's
     * value went stale after a mid-game toggle; else FrameGen.launched; before a start, what the next start uses) and the player's
     * frame limit: while Smart Graphics is in charge the launcher's limiter steps aside, and the player's own limit kept aside is the one
     * honoured (FrameGen.asideSaved), so a preset never asks for more than the player chose
     */
    fun framesNow(): Frames {
        val a = FrameGen.live ?: FrameGen.launched ?: FrameGen.current()
        val inCharge = SmartGraphics.launched ?: runCatching { SmartGraphics.inChargeNext() }.getOrDefault(false)
        val limit = if (inCharge) FrameGen.asideSaved ?: FrameGen.fpsLimit else FrameGen.launchedLimit ?: FrameGen.fpsLimit
        return Frames(a.on, if (a.on) a.multiplier else FrameGen.multiplier, limit.coerceAtLeast(0), doc?.on == true)
    }

    /** the inputs (lambdas for the off-device tests) */
    @Volatile var frames: () -> Frames = { framesNow() }
    @Volatile var device: () -> SmartPresets.Device = { SmartPresets.deviceNow() }

    /** [place]'s five steps as they go now */
    fun row(place: SmartPresets.Place, f: Frames = frames(), dev: SmartPresets.Device = device()): List<SmartPresets.Sent> =
        (0 until SmartPresets.STEPS).map { SmartPresets.resolve(dev, f.fg, f.multiplier, f.limit, place, it, f.smart) }

    /** the frame limit holds some step's fps under the table's (the band's muted line says so); never while smart mode is on */
    fun limited(f: Frames = frames(), dev: SmartPresets.Device = device()): Boolean = SmartPresets.Place.values().any { p ->
        (0 until SmartPresets.STEPS).any { i -> SmartPresets.step(dev, f.fg, p, i).shownFps > SmartPresets.resolve(dev, f.fg, f.multiplier, f.limit, p, i, f.smart).shown }
    }

    /**
     * both pairs as they go now (Open world, City): the chosen steps; on the Thor its ONE row's step for both (feat/city-cpu, the owner
     * 2026-12-02: no city distinction on the Thor), so the add-on applies the same pair in cities too
     */
    fun wanted(f: Frames = frames(), dev: SmartPresets.Device = device()): Pair<SmartPresets.Sent, SmartPresets.Sent> =
        row(SmartPresets.Place.OPEN_WORLD, f, dev)[SmartPresets.chosenFor(dev, SmartPresets.Place.OPEN_WORLD)] to
            row(SmartPresets.Place.CITY, f, dev)[SmartPresets.chosenFor(dev, SmartPresets.Place.CITY)]

    // ---------------------------------------------------------------- the live state

    @Volatile var doc: Doc? = null; private set
    private val watchers = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    /** [f] on every document; the returned function removes it (HostEnds) */
    fun onChange(f: () -> Unit): () -> Unit { watchers += f; return { watchers -= f } }
    /** the add-on's document (CompanionHost: "fsg"); the presets sent again when it holds other ones */
    fun onDoc(msg: JSONObject, now: Long = SystemClock.uptimeMillis()): Boolean {
        val d = parse(msg, now) ?: return false
        set(d)
        runCatching { noteDoc(d, now) }
        runCatching { sync("document", now = now) }
        return true
    }
    fun set(d: Doc?) {
        val was = doc
        doc = d
        if (d?.ack != null && d.ack.n != was?.ack?.n) ackAt = d.at
        for (w in watchers) runCatching { w() }
    }

    /** a document from the last [STALE_MS] */
    fun fresh(now: Long = SystemClock.uptimeMillis()): Doc? = doc?.takeIf { now - it.at <= STALE_MS }

    /** test builds only (BuildConfig.TEST_BUILD, ThirdPartyAddons.testBuild): Measure this spot */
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

    /** [quiet]: a document's own sync (its refusals not logged; the host still logs what it sends) */
    private fun go(cells: List<Pair<String, Int>>?, what: String, quiet: Boolean = false): Boolean {
        if (cells == null) { if (!quiet) refused(what, "no cells for these values"); return false }
        val s = send ?: run { if (!quiet) refused(what, "no host"); return false }
        return s(cells, what)
    }

    fun setMode(on: Boolean): Boolean = go(PadMapModel.fsgModeCells(on), "smart mode ${if (on) "on" else "off"}")

    // ---------------------------------------------------------------- THE PRESS LOG (fix/fsg-press-log, 1562)

    /**
     * THE PRESS LOG (the user, 2026-12-03, test build 1561 on the Retroid Pocket Duo: "pressing any of the buttons doesnt do anything";
     * the Duo's logcat rolls in minutes; the user's pick: "1562 also logs every Smart Graphics press and the add-on's answer to mem.txt").
     * Every press's outcome, the add-on's new answers and its state's changes go ONE line each into the game folder's mem.txt through
     * the same writer as "addon cost" ([MemWatch.note]: WCMEM's logcat, mem.log, and mem.txt through GameMemLog in a test build's game
     * session). [memNote] is the hook (the off-device tests swap it)
     */
    @Volatile var memNote: (String) -> Unit = { l -> MemWatch.note(l) }
    /** the minimum gap between two state lines */
    const val STATE_GAP_MS = 2_000L

    /** the host's outcomes of a send (CompanionHost.fsgSend) */
    enum class Sent { SENT, NOT_LIVE, BUSY_QUEUED, BUSY, GONE, FAILED }

    /** THE SEND LINE, pure: "smart graphics: <what> sent" / "... not sent (the game is not live)" / ... */
    fun sendLine(what: String, out: Sent, why: String? = null): String = "smart graphics: $what " + when (out) {
        Sent.SENT -> "sent"
        Sent.NOT_LIVE -> "not sent (the game is not live)"
        Sent.BUSY_QUEUED -> "queued (another batch)"
        Sent.BUSY -> "not sent (another batch)"
        Sent.GONE -> "not sent (the screen is gone)"
        Sent.FAILED -> "not sent (${why?.takeIf { it.isNotBlank() }?.take(80) ?: "the taps were not sent"})"
    }

    /** one line to mem.txt (never throws) */
    fun note(l: String) { runCatching { memNote(l) } }

    /** a press that never reached the host's send: "smart graphics: <what> not sent (<why>)" */
    private fun refused(what: String, why: String) = note("smart graphics: $what not sent ($why)")

    /** THE ANSWER LINE, pure: "smart graphics answer: ow ok" / "smart graphics answer: mode refused (combat)" */
    fun answerLine(a: Ack): String = "smart graphics answer: ${a.op.ifEmpty { "?" }} " + if (a.ok) "ok" else "refused (${a.why ?: "?"})"

    /** THE STATE LINE, pure: "smart graphics state: installed 1, on 0, rs 50 %, place city, profile type 'City'" */
    fun stateLine(d: Doc): String = "smart graphics state: installed ${if (d.installed) 1 else 0}, on ${if (d.on) 1 else 0}, " +
        "rs ${d.scale?.let { "$it %" } ?: "?"}, place ${d.place ?: "?"}, profile ${d.profileFrom ?: "?"}" +
        (d.profileName?.let { " '$it'" } ?: "")

    private var ackNoted: Int? = null
    private var stateNoted: String? = null
    private var stateAt = Long.MIN_VALUE / 2

    /** a new document: its answer when new (n changed), its state when changed (one line, at most one per [STATE_GAP_MS]) */
    fun noteDoc(d: Doc, now: Long = d.at) {
        d.ack?.let { a -> if (a.n != ackNoted) { ackNoted = a.n; note(answerLine(a)) } }
        val st = stateLine(d)
        if (st != stateNoted && now - stateAt >= STATE_GAP_MS) { stateNoted = st; stateAt = now; note(st) }
    }

    // ---------------------------------------------------------------- A LEFTOVER PROFILE HERE (feat/city-cpu)

    /** the profile sources the add-on sends (Smart Graphics' Location.ProfileFor) */
    val PROFILE_FROM = setOf("held", "place", "type", "default")

    /**
     * THE LEFTOVER PROFILE NOTICE (feat/city-cpu; the owner's pick 2026-12-02, "Yes, add it"): the owner's Thor kept a very low render
     * scale in Stormwind with smart mode off and Quality picked - Forever Smart Graphics applied a city profile made long before
     * (v1.1.0 Location.ProfileFor: held > place override > the place kind's profile > Default). When the profile here is a place's or a
     * place kind's own and not Default, one terse line names it; null = nothing to say (a held one is the macros', never ours to undo)
     */
    fun profileNotice(d: Doc?): String? {
        if (d == null || d.profileDefault || (d.profileFrom != "place" && d.profileFrom != "type")) return null
        val name = d.profileName?.takeIf { it.isNotBlank() } ?: return null
        return "This place uses your Smart Graphics profile '$name'"
    }

    /**
     * "Use the default here" pressed (only then): the add-on calls Smart Graphics' OWN functions - a place's override set to Default
     * (Profiles.SetOverride) or the place kind's assignment back to Default (Profiles.Assign); never a profile deleted, never in a fight
     * (the add-on refuses: "combat"). Code 29 (smart mode) with the value 2: a Hub before hub94 would read it as smart mode Off, so it
     * goes only to a fresh document of hub94 or later ([hubAtLeast]); false = not sent
     */
    fun useDefaultHere(now: Long = SystemClock.uptimeMillis()): Boolean {
        val what = "use the default profile here"
        val d = fresh(now) ?: run { refused(what, "no fresh document"); return false }
        if (!hubAtLeast(d.version, 94)) { refused(what, "the Hub is older than hub94: '${d.version}'"); return false }
        if (profileNotice(d) == null) { refused(what, "no leftover profile here"); return false }
        return go(PadMapModel.fsgDefaultHereCells(), what)
    }

    /** the document's Hub tag ("hub94") is [n] or later */
    fun hubAtLeast(v: String?, n: Int): Boolean = v?.removePrefix("hub")?.toIntOrNull()?.let { it >= n } ?: false

    /** a row's step picked: kept ([SmartPresets.choose]) and sent at once ([sync]) */
    fun pick(place: SmartPresets.Place, step: Int, now: Long = SystemClock.uptimeMillis()): Boolean {
        SmartPresets.choose(place, step)
        return sync("${place.key} ${SmartPresets.NAMES[step.coerceIn(0, SmartPresets.STEPS - 1)]}", force = true, now = now)
    }

    private var syncAt = Long.MIN_VALUE / 2
    private var syncKey: String? = null

    /**
     * THE PRESETS TO THE ADD-ON: both rows' (target, floor) pairs when a fresh document says it holds other ones; the same pair is not
     * sent again within [RESYNC_MS] unless [force] (a pick, a frame generation or frame limit change). true = sent now
     */
    fun sync(why: String, force: Boolean = false, now: Long = SystemClock.uptimeMillis()): Boolean {
        // fix/fsg-press-log: a forced sync is a press or a change - its skips are logged (a document's own sync stays quiet)
        val what = "presets ($why)"
        val d = fresh(now) ?: run { if (force) refused(what, "no fresh document"); return false }
        if (!d.installed) { if (force) refused(what, "Smart Graphics is not installed"); return false }
        val (ow, city) = wanted()
        if (d.ow == (ow.target to ow.floor) && d.city == (city.target to city.floor)) {
            if (force) refused(what, "the add-on holds these already: open world ${ow.target} fps / ${ow.floor} %, city ${city.target} fps / ${city.floor} %")
            return false
        }
        // the add-on refused a pair (an older Smart Graphics: "old"): not again by itself, only on the player's next pick or change
        if (!force && d.ack?.let { (it.op == "ow" || it.op == "city") && !it.ok } == true) return false
        val key = "${ow.target}/${ow.floor} ${city.target}/${city.floor}"
        if (!force && key == syncKey && now - syncAt < RESYNC_MS) return false
        val ok = go(PadMapModel.fsgPresetsCells(ow.target, ow.floor, city.target, city.floor),
            "presets ($why): open world ${ow.target} fps / ${ow.floor} %, city ${city.target} fps / ${city.floor} %", quiet = !force)
        if (ok) { syncAt = now; syncKey = key }
        return ok
    }

    // ---------------------------------------------------------------- MEASURE THIS SPOT (test builds)

    /** the frames when the last measurement started (its file's tag; the add-on echoes frame generation too) */
    @Volatile private var measureFrames: Frames? = null
    /** where that frame generation state came from: [FG_LIVE] the running game's (a quick menu change counts), [FG_LAUNCH] the start's */
    @Volatile private var measureFgFrom: String = FG_LAUNCH
    const val FG_LIVE = "live"
    const val FG_LAUNCH = "atLaunch"
    /** the frame generation source now (the tests swap it) */
    @Volatile var fgFrom: () -> String = { if (FrameGen.live != null) FG_LIVE else FG_LAUNCH }

    /** start ([start] true: the add-on's code 32 then 1 = frame generation off / 2 = on) or stop (0) a measurement; test builds only */
    fun measure(start: Boolean): Boolean {
        if (!testOnly()) { refused(if (start) "measure this spot" else "measure stop", "not a test build"); return false }
        val f = frames()
        val ok = go(PadMapModel.fsgMeasureCells(if (!start) 0 else if (f.fg) 2 else 1), if (start) "measure this spot" else "measure stop")
        if (ok && start) { measureFrames = f; measureFgFrom = runCatching { fgFrom() }.getOrDefault(FG_LAUNCH) }
        return ok
    }

    /** where the files go (CompanionHost: the app's external files dir + fsg_measure); null = nowhere (not written) */
    @Volatile var measureDir: (() -> File?)? = null
    /** the one summary line (logcat DSFORK) */
    @Volatile var log: (String) -> Unit = { m -> runCatching { android.util.Log.i("DSFORK", m) } }
    /** the measure files' device word (thor / duo / other) */
    @Volatile var fileDevice: () -> String = {
        SmartPresets.fileDevice(android.os.Build.MANUFACTURER, android.os.Build.BRAND, runCatching { DeviceTier.isLite() }.getOrDefault(false),
            android.os.Build.MODEL)
    }
    @Volatile var model: () -> String = { "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}" }

    /** one measured render scale: [scale] % asked, [read] % the game's RenderScale read, the median and the 10th percentile fps */
    data class Row(val scale: Int, val read: Int?, val median: Double, val p10: Double, val n: Int)

    /**
     * the add-on's "fsgm" document (hub91): its rows and how it ended. [place] the place KIND the presets use (Location's key: city /
     * outdoor / ...), [spot] the place itself (Location's overrideKey: "map:84", "instance:36"; feat/city-cpu, Hub hub94)
     */
    data class Result(val ok: Boolean, val why: String?, val place: String, val fg: Boolean, val rows: List<Row>, val spot: String? = null)

    fun parseMeasure(msg: JSONObject): Result? {
        if (msg.optString("type") != "fsgm") return null
        val rows = ArrayList<Row>()
        val a = msg.optJSONArray("rows") ?: JSONArray()
        for (i in 0 until a.length()) {
            val r = a.optJSONObject(i) ?: continue
            val s = r.optInt("s", -1).takeIf { it in 1..200 } ?: continue
            rows += Row(s, if (r.has("rs")) r.optInt("rs") else null, r.optDouble("med", 0.0), r.optDouble("p10", 0.0), r.optInt("n", 0))
        }
        return Result(msg.optBoolean("ok", false), msg.optString("why").ifEmpty { null }, msg.optString("pk").ifEmpty { "unknown" },
            msg.optInt("fg", 0) == 1, rows, msg.optString("sp").ifEmpty { null }?.take(24))
    }

    /** the file's words, pure: numbers only (no name, realm or character) */
    fun measureJson(r: Result, device: String, model: String, f: Frames?, time: String, fgFrom: String = FG_LIVE): JSONObject = JSONObject().apply {
        put("device", device); put("model", model); put("time", time)
        // feat/city-cpu: frame generation as the running game had it at the start (the quick menu's live change counts); its source said
        put("frameGeneration", r.fg); put("frameGenerationFrom", fgFrom)
        f?.let { put("multiplier", if (r.fg) it.multiplier else 1); put("frameLimit", it.limit) }
        put("place", r.place); r.spot?.let { put("spot", it) }; put("complete", r.ok); r.why?.let { put("stopped", it) }
        put("rows", JSONArray().apply {
            for (x in r.rows) put(JSONObject().put("renderScale", x.scale).apply { x.read?.let { put("renderScaleRead", it) } }
                .put("median", x.median).put("p10", x.p10).put("samples", x.n))
        })
    }

    /** the file's name: <device>_<fg|nofg>_<place>_<time>.json (safe characters only) */
    fun measureName(device: String, fg: Boolean, place: String, time: String): String =
        listOf(device, if (fg) "fg" else "nofg", place, time).joinToString("_") { it.replace(Regex("[^A-Za-z0-9-]"), "") } + ".json"

    /** the summary line: "fsg measure thor nofg outdoor complete: 100% 41/35, 90% 44/38 ..." */
    fun summary(r: Result, device: String): String =
        "fsg measure $device ${if (r.fg) "fg" else "nofg"} ${r.place} ${if (r.ok) "complete" else "stopped (${r.why ?: "?"})"}: " +
            r.rows.joinToString(", ") { "${it.scale}% ${Math.round(it.median)}/${Math.round(it.p10)}" }

    /** the add-on's "fsgm" document (CompanionHost): its file written, one log line; the file (null = not written) */
    fun onMeasure(msg: JSONObject, now: java.util.Date = java.util.Date()): File? {
        val r = parseMeasure(msg) ?: return null
        val dev = runCatching { fileDevice() }.getOrDefault("other")
        val time = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(now)
        val json = measureJson(r, dev, runCatching { model() }.getOrDefault(""), measureFrames, time, measureFgFrom)
        val dir = runCatching { measureDir?.invoke() }.getOrNull()
        val file = dir?.let { d -> runCatching { d.mkdirs(); File(d, measureName(dev, r.fg, r.place, time)).also { it.writeText(json.toString(2)) } }.getOrNull() }
        log(summary(r, dev) + (file?.let { " -> ${it.absolutePath}" } ?: " (no file)"))
        return file
    }

    // ---------------------------------------------------------------- words (terse; es / fr in the app's i18n)

    /** the band's readout: "Now: 52 fps · render 72 %" as its two parts (Tr.t per part); none without a fresh document */
    fun readout(d: Doc?): List<String> {
        if (d == null) return listOf("Now: no reading")
        return listOfNotNull(d.fps?.let { "Now: $it fps" } ?: "Now: no reading", d.scale?.let { "render $it %" })
    }

    /** the muted frame generation line: the steps' fps are what the player sees */
    fun fgNote(f: Frames): String = if (!f.fg) "Frame generation off" else when (f.multiplier) {
        3 -> "Frame generation 3x: the game draws a third"
        4 -> "Frame generation 4x: the game draws a quarter"
        else -> "Frame generation on: the game draws half"
    }

    /** when the last NEW answer came (a refusal is shown for [ACK_MS] after it) */
    private var ackAt = Long.MIN_VALUE / 2
    const val ACK_MS = 8_000L
    /** the refusal to show now, or null */
    fun refusalNow(now: Long = SystemClock.uptimeMillis()): String? = if (now - ackAt <= ACK_MS) refusal(doc?.ack) else null

    /** the last answer's words when the add-on refused (a fresh answer only) */
    fun refusal(a: Ack?): String? = if (a == null || a.ok) null else when (a.why) {
        "busy" -> "Smart Graphics is busy"
        "combat" -> "Not in a fight"
        "moved" -> "Measuring stopped: you moved"
        "place" -> "Measuring stopped: the place changed"
        "switching" -> "Turn on Smart Graphics' profiles first"
        "missing" -> "Smart Graphics is not loaded"
        "old" -> "Update Smart Graphics"
        // feat/city-cpu, "Use the default here": a macro's held profile (theirs to undo), or already Default
        "held" -> "A macro holds this profile"
        "default" -> "Already the default here"
        else -> "Refused"
    }

    /** the tests: forget everything */
    fun reset() {
        doc = null; ackAt = Long.MIN_VALUE / 2; send = null; syncAt = Long.MIN_VALUE / 2; syncKey = null; measureFrames = null
        measureFgFrom = FG_LAUNCH; fgFrom = { if (FrameGen.live != null) FG_LIVE else FG_LAUNCH }
        testOnly = { runCatching { ThirdPartyAddons.testBuild() }.getOrDefault(false) }
        frames = { framesNow() }; device = { SmartPresets.deviceNow() }; measureDir = null
        log = { m -> runCatching { android.util.Log.i("DSFORK", m) } }
        memNote = { l -> MemWatch.note(l) }; ackNoted = null; stateNoted = null; stateAt = Long.MIN_VALUE / 2
    }
}
