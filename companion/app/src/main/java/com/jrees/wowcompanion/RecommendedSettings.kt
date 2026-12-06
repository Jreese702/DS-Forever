package com.jrees.wowcompanion

import kotlin.math.abs

/**
 * USE RECOMMENDED SETTINGS (the user, 2026-12-06, on test build 1601: walking out of combat "every half second it kind of slows and
 * speeds up", and a 30 fps frame limit "completly solved the walking stutter issues"; then: "I think we need to make a recommended
 * settings option for just a one button 'use recommended graphical presets'... If they have lossless then i want to set my current
 * settings as the recommended as well as my current smart graphics if they have it. Low memory is also good"; placement picked: the
 * pre-game Graphics section and Settings > Performance). ONE PRESS, never by itself, sets the user's own setup through the stores the
 * settings' own buttons write (nothing new reaches the game):
 *  - Frame limit [LIMIT] 30 (FrameGen.askLimit: into the container at the next start);
 *  - Render size [RENDER] 720p (Settings.renderSize, next start);
 *  - Low-memory graphics on (Settings.lowMemGraphics, Config.wtf at the next start, as its own switch);
 *  - ONLY while Forever Smart Graphics is there (SmartGraphicsMenu.shown: a fresh document says so, else the next start's rule): smart
 *    mode on (SmartGraphics.setPending: the next start decides by it, sent to the add-on at the first fresh document out of a fight) and
 *    each row's step whose (target, lowest render) is the user's open world [SG_TARGET] fps / [SG_FLOOR] % ([stepFor]: on the Thor the
 *    Balanced step with frame generation on (100 shown), Sharp with it off; SmartPresets.choose, sent by SmartGraphicsMenu.sync as a
 *    pick is). Not there: left alone (never installed by this);
 *  - ONLY with the player's own Lossless.dll (FrameGen.hasDll): frame generation on, [FG_MULTIPLIER]x, performance mode on, flow scale at
 *    its default. Without it: untouched.
 * The confirm line ([confirm]) lists what it set, with Undo ([undo]): everything above back exactly as it was (a default stays a
 * default). The player's own later choices win: once any of these values is changed elsewhere the set no longer stands ([shown]) and the
 * confirm and Undo go. Pure on [Stores] (RecommendedSettingsTest); [Live] is the app's.
 *
 * WITH SMART MODE ON THE FRAME LIMIT STEPS ASIDE (SmartGraphics.limitAside, the user's 2026-12-03 rule, unchanged here): with Smart
 * Graphics there, the 30 is kept as the player's pick but the launcher's limiter is Off at those starts; the confirm line says so.
 */
object RecommendedSettings {
    const val LIMIT = 30
    const val RENDER = 720
    const val SG_TARGET = 50
    const val SG_FLOOR = 90
    const val FG_MULTIPLIER = 2

    /** frame generation's four values (FrameGen) */
    data class Fg(val enabled: Boolean, val multiplier: Int, val flow: Float, val performance: Boolean)

    /** Smart Graphics' part as stored: the pre-game choice (null = none), the test build's one-time default's record, the steps */
    data class Sg(val pending: Boolean?, val defaultDone: Boolean, val smartNext: Boolean, val steps: Map<SmartPresets.Place, Int>)

    /** everything the button touches, as stored (Undo's record) */
    data class Before(val limit: FrameGen.LimitPick, val limitNow: Int, val render: Int?, val lowMem: Boolean?, val sg: Sg?, val fg: Fg?)

    /** the values as they act (what "the set still stands" compares) */
    data class Effective(val limit: Int, val render: Int, val lowMem: Boolean, val smart: Boolean?, val steps: Map<SmartPresets.Place, Int>?,
                         val fg: Fg?)

    /** what one press sets: Smart Graphics' steps (empty = not there) and frame generation (Lossless there) */
    data class Plan(val sg: Boolean, val fg: Boolean, val steps: Map<SmartPresets.Place, Int>, val sent: Pair<Int, Int>?)

    /** the stores (the app's: [Live]; the tests' own) */
    interface Stores {
        fun limitPick(): FrameGen.LimitPick
        fun restoreLimitPick(p: FrameGen.LimitPick)
        fun askLimit(v: Int)
        fun limitNow(): Int
        fun renderStored(): Int?
        fun setRenderStored(v: Int?)
        fun renderNow(): Int
        fun lowMemStored(): Boolean?
        fun setLowMemStored(v: Boolean?)
        fun lowMemNow(): Boolean
        fun sgThere(): Boolean
        fun device(): SmartPresets.Device
        fun smartPending(): Boolean?
        fun setSmartPending(v: Boolean?)
        fun smartNext(): Boolean
        fun defaultDone(): Boolean
        fun setDefaultDone(v: Boolean)
        fun step(place: SmartPresets.Place): Int
        fun choose(place: SmartPresets.Place, i: Int)
        fun syncPresets()
        fun hasLossless(): Boolean
        fun fg(): Fg
        fun setFg(f: Fg)
        fun log(line: String)
    }

    /**
     * THE STEP FOR [place], pure: the one whose (target, lowest render %) - with smart mode on, so the frame limit caps no step
     * (SmartPresets.resolve) - is the user's [SG_TARGET] / [SG_FLOOR]; a device whose table has no such step (the Duo) gets the nearest:
     * the lowest render closest to [SG_FLOOR] first, then the target closest to [SG_TARGET]
     */
    fun stepFor(device: SmartPresets.Device, fg: Boolean, place: SmartPresets.Place): Int =
        (0 until SmartPresets.STEPS).minByOrNull { i ->
            val s = SmartPresets.resolve(device, fg, FG_MULTIPLIER, LIMIT, place, i, smart = true)
            abs(s.floor - SG_FLOOR) * 1000 + abs(s.target - SG_TARGET)
        } ?: SmartPresets.DEFAULT_STEP

    /** what a press sets on [device], pure: Smart Graphics' rows only while it is there, frame generation only with Lossless.dll */
    fun plan(sgThere: Boolean, lossless: Boolean, device: SmartPresets.Device): Plan {
        if (!sgThere) return Plan(false, lossless, emptyMap(), null)
        val steps = SmartPresets.rows(device).associateWith { stepFor(device, lossless, it) }
        val ow = SmartPresets.resolve(device, lossless, FG_MULTIPLIER, LIMIT, SmartPresets.Place.OPEN_WORLD,
            steps[SmartPresets.Place.OPEN_WORLD] ?: SmartPresets.DEFAULT_STEP, smart = true)
        return Plan(true, lossless, steps, ow.target to ow.floor)
    }

    /** the press's record: what the player had, what was set, and the values as they acted right after */
    data class Applied(val before: Before, val plan: Plan, val after: Effective)

    /** the last press while its set stands; null = none (or undone, or a value changed since) */
    @Volatile var last: Applied? = null
        private set

    private fun before(s: Stores, sg: Boolean, fg: Boolean): Before = Before(s.limitPick(), s.limitNow(), s.renderStored(), s.lowMemStored(),
        if (sg) Sg(s.smartPending(), s.defaultDone(), s.smartNext(), SmartPresets.Place.values().associateWith { s.step(it) }) else null,
        if (fg) s.fg() else null)

    private fun effective(s: Stores, plan: Plan): Effective = Effective(s.limitNow(), s.renderNow(), s.lowMemNow(),
        if (plan.sg) s.smartNext() else null, if (plan.sg) plan.steps.keys.associateWith { s.step(it) } else null, if (plan.fg) s.fg() else null)

    /** THE PRESS: everything at once; the record for Undo */
    @Synchronized
    fun apply(s: Stores = Live): Plan {
        val plan = plan(runCatching { s.sgThere() }.getOrDefault(false), runCatching { s.hasLossless() }.getOrDefault(false), s.device())
        // a second press keeps the first record: Undo goes back to what the player had before either
        val b = last?.takeIf { stands(it, s) }?.before ?: before(s, plan.sg, plan.fg)
        s.askLimit(LIMIT)
        s.setRenderStored(RENDER)
        s.setLowMemStored(true)
        if (plan.sg) {
            s.setSmartPending(true)
            for ((place, i) in plan.steps) s.choose(place, i)
            runCatching { s.syncPresets() }
        }
        if (plan.fg) s.setFg(Fg(true, FG_MULTIPLIER, FrameGen.FLOW_DEFAULT, true))
        last = Applied(b, plan, effective(s, plan))
        s.log("graphics: recommended settings set (frame limit $LIMIT, render ${RENDER}p, low-memory graphics on" +
            (plan.sent?.let { ", smart graphics on: ${it.first} fps / ${it.second} %" } ?: ", no smart graphics") +
            (if (plan.fg) ", frame generation ${FG_MULTIPLIER}x performance" else ", no Lossless.dll") + ")")
        return plan
    }

    private fun stands(a: Applied, s: Stores): Boolean = runCatching { effective(s, a.plan) == a.after }.getOrDefault(false)

    /** the press whose set still stands (the confirm line and Undo); a value changed since: forgotten, the player's choice wins */
    fun shown(s: Stores = Live): Applied? {
        val a = last ?: return null
        if (stands(a, s)) return a
        last = null
        return null
    }

    /** UNDO: every value back exactly as the player had it; false = nothing to undo */
    @Synchronized
    fun undo(s: Stores = Live): Boolean {
        val a = shown(s) ?: return false
        val b = a.before
        s.restoreLimitPick(b.limit)
        // a game start since took the pick into the container: the player's own limit asked for again (a quick-menu value no Settings
        // choice can name stays as the container holds it)
        if (s.limitNow() != b.limitNow && b.limitNow in FrameGen.LIMITS) s.askLimit(b.limitNow)
        s.setRenderStored(b.render)
        s.setLowMemStored(b.lowMem)
        b.sg?.let { g ->
            // still waiting for the add-on: the choice as it was; already sent: the add-on told back (the same path, at its next document)
            if (s.smartPending() != null) s.setSmartPending(g.pending)
            else if (s.smartNext() != g.smartNext) s.setSmartPending(g.smartNext)
            s.setDefaultDone(g.defaultDone)
            for (place in a.plan.steps.keys) g.steps[place]?.let { s.choose(place, it) }
            runCatching { s.syncPresets() }
        }
        b.fg?.let { s.setFg(it) }
        last = null
        s.log("graphics: recommended settings undone (the player's own values back)")
        return true
    }

    /** the tests: forget the record */
    fun reset() { last = null }

    // ---------------------------------------------------------------- the confirm line (terse; es / fr in the app's i18n)

    const val BUTTON = "Use recommended settings"
    const val UNDO = "Undo"
    const val SET_LIMIT = "Set: $LIMIT fps"
    const val SET_RENDER = "${RENDER}p"
    const val SET_LOWMEM = "Low-memory on"
    const val SET_FG = "Frame generation ${FG_MULTIPLIER}x"
    /** "Smart Graphics 50 fps / 90 %" (a template: the Duo's table gives other numbers) */
    fun setSg(target: Int, floor: Int): String = "Smart Graphics $target fps / $floor %"
    const val NEXT_START = PreGameGraphics.NOTE
    const val RESTART = "Restart the game to apply"
    const val RESTART_SG = "Smart Graphics now, the rest after a restart"

    /**
     * the confirm line's parts (Tr.t per part), pure: what it set, then when it applies - the game not running: from the next start;
     * running: a restart (frame limit, render size, low-memory graphics and frame generation apply at a start; Smart Graphics' mode and
     * presets go to the add-on in the running game) - and, with smart mode on, that the frame limit is set aside
     */
    fun confirm(plan: Plan, running: Boolean, limitAside: Boolean): List<String> = listOfNotNull(
        SET_LIMIT, SET_RENDER, SET_LOWMEM, plan.sent?.let { setSg(it.first, it.second) }, SET_FG.takeIf { plan.fg },
        if (!running) NEXT_START else if (plan.sg) RESTART_SG else RESTART,
        PerformanceTileModel.SG_LIMIT.takeIf { limitAside })

    // ---------------------------------------------------------------- the app's stores

    object Live : Stores {
        override fun limitPick() = FrameGen.limitPick()
        override fun restoreLimitPick(p: FrameGen.LimitPick) = FrameGen.restoreLimitPick(p)
        override fun askLimit(v: Int) = FrameGen.askLimit(v)
        override fun limitNow() = FrameGen.fpsLimit
        override fun renderStored() = Settings.renderSizeStored
        override fun setRenderStored(v: Int?) { Settings.renderSizeStored = v }
        override fun renderNow() = Settings.renderSize
        override fun lowMemStored() = Settings.lowMemGraphicsStored
        override fun setLowMemStored(v: Boolean?) { Settings.lowMemGraphicsStored = v }
        override fun lowMemNow() = Settings.lowMemGraphics
        override fun sgThere() = SmartGraphicsMenu.shown()
        override fun device() = runCatching { SmartGraphicsMenu.device() }.getOrDefault(SmartPresets.Device.DUO)
        override fun smartPending() = SmartGraphics.pending()
        override fun setSmartPending(v: Boolean?) { if (v == null) SmartGraphics.clearPending() else SmartGraphics.setPending(v) }
        override fun smartNext() = SmartGraphics.smartNext()
        override fun defaultDone() = SmartGraphics.store?.get(SmartGraphicsDefault.KEY_DONE, false) ?: false
        override fun setDefaultDone(v: Boolean) { SmartGraphics.store?.put(SmartGraphicsDefault.KEY_DONE, v) }
        override fun step(place: SmartPresets.Place) = SmartPresets.chosen(place)
        override fun choose(place: SmartPresets.Place, i: Int) = SmartPresets.choose(place, i)
        override fun syncPresets() { SmartGraphicsMenu.sync("recommended settings", force = true) }
        override fun hasLossless() = FrameGen.hasDll()
        override fun fg() = FrameGen.snapshot().let { Fg(it.enabled, it.multiplier, it.flowScale, it.performance) }
        override fun setFg(f: Fg) {
            FrameGen.enabled = f.enabled; FrameGen.multiplier = f.multiplier; FrameGen.flowScale = f.flow; FrameGen.performance = f.performance
        }
        override fun log(line: String) { runCatching { DiagLog.event("menu", line) } }
    }
}
