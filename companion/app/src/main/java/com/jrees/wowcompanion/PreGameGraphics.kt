package com.jrees.wowcompanion

/**
 * THE PRE-GAME GRAPHICS SECTION (the user, 2026-12-03, for 1.0.46: a Graphics section in the menu BEFORE starting the game, with all
 * four they picked: Frame limit, Render size, Low-memory graphics, Smart Graphics on / off). The chooser's Menu ([StartMenu], before
 * Play) has a Graphics button; it opens this section in the Menu's place, as Region opens its list: four buttons, each the setting's
 * name over its value, a press steps to the next value (as Battle.net sign-in and Graphics driver do there), B back to the Menu.
 *
 * ONE STORE, NOT COPIES: each button IS Settings > Performance's row - FrameGen.askLimit (the frame limit's pick, written into the
 * container at the next start), Settings.renderSize, Settings.lowMemGraphics - and Smart graphics is the add-on's smart mode for the
 * next start ([SmartGraphics.setPending]: the start decides by it, and it is sent to the add-on at the first fresh "fsg" document after
 * login, never in a fight). Smart graphics shows only while Forever Smart Graphics will be in charge at the next start
 * ([SmartGraphics.inChargeNext]: installed or on its way, not switched off in the game); without it the section has three buttons.
 * While the frame limit is set aside (smart mode on, [SmartGraphics.limitAsideNext]) its button stays and the line under the buttons
 * says so. Pure but for [now] and [press] (PreGameGraphicsTest).
 */
object PreGameGraphics {
    enum class Item(val label: String) {
        LIMIT("Frame limit"), RENDER(PerformanceTileModel.RENDER_LABEL), LOWMEM("Low-memory graphics"), SMART(PerformanceTileModel.SG_MODE),
        // the test switches that can keep the game from starting (the user, 2026-12-28, locked out by the new Proton: "I cant change it
        // back because those settings are only in game lol"): Settings > General's own rows, before Play
        PROTON(LabWine.ROW_ID), DXVK(LabDxvk.ROW_ID)
    }

    /** the values shown: [proton] / [dxvk] null = not offered (a published build); [smart] null = no Smart graphics button (the add-on will not be in charge at the next start) */
    data class State(val limit: Int, val render: Int, val lowMem: Boolean, val smart: Boolean?, val limitAside: Boolean,
                     val proton: Boolean? = null, val dxvk: Boolean? = null)

    /** the buttons, in order (two a row) */
    fun items(s: State): List<Item> = Item.values().filter {
        when (it) { Item.SMART -> s.smart != null; Item.PROTON -> s.proton != null; Item.DXVK -> s.dxvk != null; else -> true }
    }

    /** a button's value (English: the drawing translates) */
    fun value(i: Item, s: State): String = when (i) {
        Item.LIMIT -> if (s.limit <= 0) "Off" else "${s.limit} fps"
        Item.RENDER -> RenderSize.label(s.render)
        Item.LOWMEM -> if (s.lowMem) "On" else "Off"
        Item.SMART -> if (s.smart == true) "On" else "Off"
        Item.PROTON -> LabWine.SEGMENTS[if (s.proton == true) 1 else 0]
        Item.DXVK -> LabDxvk.SEGMENTS[if (s.dxvk == true) 1 else 0]
    }

    /** the one muted line under the buttons: the frame limit set aside while smart mode is on, else when the choices apply */
    const val NOTE = "From the next game start"
    fun note(s: State): String = if (s.limitAside) PerformanceTileModel.SG_LIMIT else NOTE

    /** the value after [now] among [all] (wrapping; one not listed: the first) */
    fun <T> next(now: T, all: List<T>): T = if (all.isEmpty()) now else all[(all.indexOf(now).let { if (it < 0) -1 else it } + 1) % all.size]

    /** the values now (the same stores as Settings > Performance) */
    fun now(): State {
        val installed = runCatching { SmartGraphics.inChargeNext() }.getOrDefault(false)
        return State(limit = FrameGen.fpsLimit, render = Settings.renderSize, lowMem = Settings.lowMemGraphics,
            smart = if (installed) SmartGraphics.smartNext() else null,
            limitAside = runCatching { SmartGraphics.limitAsideNext() }.getOrDefault(false),
            proton = if (LabWine.offered(null)) Settings.labWine else null,
            dxvk = if (LabDxvk.offered(null)) Settings.labDxvk else null)
    }

    /**
     * USE RECOMMENDED SETTINGS (feat/recommended-settings, the user 2026-12-06; [RecommendedSettings]): the section's top button sets the
     * user's own setup into these same stores at once (never by itself); Undo beside it while the set stands puts every value back
     */
    fun recommend() { RecommendedSettings.apply() }
    fun undoRecommended() { RecommendedSettings.undo() }
    /** Undo is offered: a press whose values still stand (a value changed since: the player's choice wins, no Undo) */
    fun canUndo(): Boolean = RecommendedSettings.shown() != null
    /** the confirm line's parts while the set stands (in place of [note]: its words are the last part); null = none */
    fun confirm(): List<String>? = RecommendedSettings.shown()?.let { RecommendedSettings.confirm(it.plan, running = false) }

    /** [i] pressed: its next value, written where Settings' row writes it; one line in the diagnostics */
    fun press(i: Item) {
        val word = when (i) {
            Item.LIMIT -> next(FrameGen.fpsLimit, FrameGen.LIMITS).also { FrameGen.askLimit(it) }.let { if (it <= 0) "Off" else "$it fps" }
            Item.RENDER -> next(Settings.renderSize, RenderSize.choices()).also { Settings.renderSize = it }.let { RenderSize.label(it) }
            Item.LOWMEM -> (!Settings.lowMemGraphics).also { Settings.lowMemGraphics = it }.let { if (it) "on" else "off" }
            Item.SMART -> (!SmartGraphics.smartNext()).also { SmartGraphics.setPending(it) }.let { if (it) "smart mode on" else "smart mode off" }
            Item.PROTON -> (!Settings.labWine).also { Settings.labWine = it }.let { LabWine.SEGMENTS[if (it) 1 else 0] }
            Item.DXVK -> (!Settings.labDxvk).also { Settings.labDxvk = it }.let { LabDxvk.SEGMENTS[if (it) 1 else 0] }
        }
        runCatching { DiagLog.event("menu", "graphics: ${i.label} $word (from the next Play)") }
    }
}
