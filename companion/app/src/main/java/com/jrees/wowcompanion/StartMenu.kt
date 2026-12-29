package com.jrees.wowcompanion

import android.graphics.Canvas
import android.graphics.RectF

/**
 * THE MENU (the user 2026-11-01), on the waiting screen ([StartView]) and the chooser ([ChooserPanel]): Auto login's tick and Change login,
 * Forget login, Report issue, the controller's two settings; on the waiting screen also Stream settings or Restart game, Switch mode and
 * Exit game. The Menu button turned into an X, B or a touch outside shuts it. The host fills in the actions; one app, one menu. Main thread.
 *
 * BATTLE.NET SIGN-IN (the user, 2026-11-24: "Maybe we add a battlenet sign in setting to the menu"): one button beside Region on both
 * menus, the setting's name over its value ("Saved login" / "Blizzard's page"); a press switches it, as ABXY and Glyphs do. It IS
 * Settings' "Battle.net sign-in" row (Settings.browserLogin, one saved setting), from the next game start: while the running game
 * started the other way the start screen says to use Restart game (BrowserLogin.startHint); nothing restarts by itself.
 */
object StartMenu {
    /**
     * GRAPHICS DRIVER BEFORE PLAY (fix/duo-city-memory; the owner, 2026-12-02, the Retroid Pocket Duo: "Did we try the new video driver
     * on the duo? I cant turn it on before it crashes", then "The game before I can even get to the settings": a character parked in
     * Stormwind is killed within about 70 s, and the row was only in the Settings shown while the game runs). The chooser's Menu
     * (before Play, [driverRow]) has one more row: the driver button, the setting's name over its value, a press steps to the next
     * offered choice ([nextDriver]) - it IS Settings' "Graphics driver" row (Settings.graphicsDriver, one saved setting, from the next
     * Play) - with the row's own warning beside a test driver ([driverValue]; GraphicsDriver.warning: "Test may not start" on the
     * generic Adreno 7xx profile). It takes the bottom row's third place (Region, Battle.net sign-in, Graphics driver), as Exit game
     * does on the waiting screen: the bottom screen has no room for a fourth row.
     * Only where Settings shows the row (GraphicsDriver.rowShown); the waiting screen's Menu (a game running) is unchanged.
     */
    fun driverRow(game: Boolean, rowShown: Boolean = GraphicsDriver.rowShown()): Boolean = !game && rowShown

    /** the button's value: the choice's word, with the row's warning beside a test driver ("DD-Turnip 1.1.0 (Test may not start)");
     *  Recommended undoes it, so no warning there (pure but for the translation) */
    fun driverValue(chosen: GraphicsDriver.Choice, warning: String?): String =
        GraphicsDriver.words(chosen) + if (warning != null && chosen != GraphicsDriver.Choice.RECOMMENDED) " (${Tr.t(warning)})" else ""

    /** the choice after [chosen] among [list] (wrapping; a choice not listed: the first) (pure) */
    fun nextDriver(chosen: GraphicsDriver.Choice, list: List<GraphicsDriver.Choice>): GraphicsDriver.Choice =
        if (list.isEmpty()) chosen else list[(list.indexOf(chosen).let { if (it < 0) -1 else it } + 1) % list.size]

    /**
     * GRAPHICS BEFORE PLAY (fix/fsg-release-limits; the user, 2026-12-03: a Graphics section in the menu before starting the game, with
     * Frame limit, Render size, Low-memory graphics and Smart Graphics on / off): the chooser's Menu's Graphics button ([graphicsButton])
     * opens the section in the Menu's place, as Region opens its list ([PreGameGraphics]: the same settings as Settings > Performance,
     * from the next Play). Its buttons are the Menu's own hits, so the D-pad and touch move and press them as the Menu's; B back to the
     * Menu (the cursor on Graphics), the X shuts the Menu as on the region list.
     */
    var graphicsOpen = false
    /** the Graphics button: the chooser's Menu only (the waiting screen's runs a game: Settings > Performance is there) */
    fun graphicsButton(game: Boolean): Boolean = !game
    /** the cursor's place after the section shuts (the Graphics button), taken once by the host */
    private var cursorAfter: Int? = null
    fun takeCursor(): Int? = cursorAfter.also { cursorAfter = null }

    /** the Menu shows; shutting it shuts the region list / card and the Graphics section with no change */
    var open = false
        set(v) { field = v; if (!v) { picker.close(); graphicsOpen = false } }
    var onReport: (() -> Unit)? = null
    var autoLogin: () -> Boolean = { true }
    var onAutoLogin: ((Boolean) -> Unit)? = null
    var onChangeLogin: (() -> Unit)? = null
    /** Exit game answers only while a game or a stream runs */
    var canExit: () -> Boolean = { false }
    var onExit: (() -> Unit)? = null
    var canForget: () -> Boolean = { false }
    var onForgetLogin: (() -> Unit)? = null
    var canRestart: () -> Boolean = { false }
    var onRestart: (() -> Unit)? = null
    var canSwitch: () -> Boolean = { false }
    var onSwitch: (() -> Unit)? = null
    /** the Battle.net sign-in switched from the Menu (true = Blizzard's page), after it is saved: the host's log line and start screen */
    var onSignIn: ((Boolean) -> Unit)? = null
    /** the game's region (GameRegion's code) and its change (the user, 2026-11-07: "There should be a change region option in the menu
     *  when starting the app"). The bottom row's Region button opens the list ([picker]; the user 2026-11-17: each press of the old
     *  button saved the next region at once and its build downloaded); [onRegion] is called ONLY by the card's Switch. The portal is
     *  written at the game's next start */
    var region: () -> String = { "us" }
    var onRegion: ((String) -> Unit)? = null
    /** the region list and its confirm card (pure); open while the Menu shows it in the panel's place */
    val picker = RegionPicker()
    /** the card asks what switching to a region would do (the launcher compares that region's build with the install's, off the main
     *  thread); the answer comes back through the callback, on any thread. Null = no such check (the card warns of a download) */
    var regionPreview: ((code: String, answer: (RegionPicker.Preview) -> Unit) -> Unit)? = null
    private var forgetArmedAt = -FORGET_ARM_MS

    /**
     * the panel centred in [area]; [menuButton] = where the Menu button is, the X now; [hits] gets what a touch or the cursor can press,
     * [pressed] the id held down. [game] = the waiting screen, with what acts on a running game or mode (Stream settings or Restart, Switch mode, Exit game)
     */
    fun draw(c: Canvas, area: RectF, pressed: Int, hits: ArrayList<Pair<RectF, Int>>, menuButton: RectF, game: Boolean) {
        hits.clear()
        if (picker.open) { drawPicker(c, area, pressed, hits, menuButton); return }
        if (graphicsOpen && graphicsButton(game)) { drawGraphics(c, area, pressed, hits, menuButton); return }
        val bh = StartView.BUTTON_H; val gap = StartView.GAP
        val drv = driverRow(game)
        val rows = if (game) 4 else 3
        val height = PAD * 2 + bh * rows + CONTROLLER_H + gap * rows
        val top = (area.centerY() - height / 2f).coerceAtLeast(area.top)
        val panel = RectF(area.left, top, area.right, top + height)
        UiKit.module(c, panel)
        val inL = panel.left + PAD; val inR = panel.right - PAD
        val mid = (inL + inR) / 2f
        var y = panel.top + PAD
        fun half(right: Boolean, h2: Float = bh) = RectF(if (right) mid + gap / 2f else inL, y, if (right) inR else mid - gap / 2f, y + h2)
        fun down(id: Int) = if (pressed == id) UiKit.Button.DOWN else UiKit.Button.UP
        fun put(r: RectF, word: String, id: Int, on: Boolean) {
            if (!on) { UiKit.button(c, r, word, UiKit.Button.DISABLED); return }
            UiKit.button(c, r, word, down(id))
            hits += r to id
        }
        val w3 = (inR - inL - gap * 2) / 3f
        fun third(i: Int) = RectF(inL + i * (w3 + gap), y, inL + i * (w3 + gap) + w3, y + bh)
        UiKit.button(c, menuButton, "X", StartView.GLYPH_B, down(CLOSE))
        hits += RectF(menuButton) to CLOSE
        val auto = half(false)
        UiKit.check(c, auto.left + CHECK / 2f, auto.centerY(), CHECK, autoLogin())
        val words = UiKit.bodyPaint(StartView.LINE_SIZE)
        UiKit.outlined(c, "Auto login", (auto.left + CHECK + auto.right) / 2f, auto.centerY() - (words.ascent() + words.descent()) / 2f, StartView.LINE_SIZE, Theme.text)
        hits += auto to AUTO
        put(half(true), "Change login", CHANGE, true)
        y += bh + gap
        val armed = android.os.SystemClock.uptimeMillis() - forgetArmedAt < FORGET_ARM_MS
        if (game || !graphicsButton(game)) put(half(false), if (armed) "Tap again" else "Forget login", FORGET, canForget())
        if (game) {
            if (SetupBridge.streamSettings != null) put(half(true), "Stream settings", STREAM, true)
            else put(half(true), "Restart game", RESTART, canRestart())
            y += bh + gap
            put(half(false), "Report issue", REPORT, true)
            put(half(true), "Switch mode", SWITCH, canSwitch())
        } else if (graphicsButton(game)) {
            // fix/fsg-release-limits: the chooser's second row in thirds, Graphics the third (no room for another row)
            put(third(0), if (armed) "Tap again" else "Forget login", FORGET, canForget())
            put(third(1), "Report issue", REPORT, true)
            put(third(2), "Graphics", GRAPHICS, true)
        } else put(half(true), "Report issue", REPORT, true)
        y += bh + gap

        // the controller, one object: its two buttons on the left, what they make on the right
        val box = RectF(inL, y, inR, y + CONTROLLER_H)
        UiKit.border(c, box)
        val inner = RectF(box.left + INSET, box.top + INSET, box.left + box.width() * 0.62f, box.bottom - INSET)
        val rowH = (inner.height() - gap) / 2f
        put(RectF(inner.left, inner.top, inner.right, inner.top + rowH), "ABXY: ${CastSettings.abxyLocation.label}", ABXY, true)
        put(RectF(inner.left, inner.bottom - rowH, inner.right, inner.bottom), "Glyphs: ${CastSettings.buttonLayout.label}", GLYPHS, true)
        faceDiamond(c, RectF(inner.right, box.top, box.right, box.bottom))
        y += CONTROLLER_H + gap
        // the bottom row: Region and the Battle.net sign-in beside it (both screens), and Exit game after them on the waiting screen (in
        // thirds there: the waiting screen's Menu has no room for another row on the 1080 px bottom screen)
        val rg = GameRegion.ALL.firstOrNull { it.code == region() } ?: GameRegion.ALL[0]
        val rWord = "${Tr.t("Region")}: ${Tr.t(rg.short)}"
        val sign = if (game || drv) third(1) else half(true)
        put(if (game || drv) third(0) else half(false), rWord, REGION, true)
        signInButton(c, sign, down(SIGNIN))
        hits += sign to SIGNIN
        if (game) put(third(2), "Exit game", EXIT, canExit())
        // fix/duo-city-memory: the chooser's Menu, the Graphics driver in the third place (no room for a fourth row on the bottom screen)
        if (drv) {
            val d = third(2)
            twoLineButton(c, d, GraphicsDriver.ROW_ID, driverValue(Settings.graphicsDriver, GraphicsDriver.warning()), down(DRIVER))
            hits += d to DRIVER
        }
    }

    /**
     * THE GRAPHICS SECTION in the Menu's place ([graphicsOpen]): its title, the four settings two by two (each its name over its value,
     * [twoLineButton]; Smart graphics only while the add-on will be in charge, [PreGameGraphics.items]) and one muted line under them
     * ([PreGameGraphics.note]: the frame limit set aside while smart mode is on, else "From the next game start")
     */
    private fun drawGraphics(c: Canvas, area: RectF, pressed: Int, hits: ArrayList<Pair<RectF, Int>>, menuButton: RectF) {
        fun down(id: Int) = if (pressed == id) UiKit.Button.DOWN else UiKit.Button.UP
        UiKit.button(c, menuButton, "X", StartView.GLYPH_B, down(CLOSE))
        hits += RectF(menuButton) to CLOSE
        val st = PreGameGraphics.now()
        val items = PreGameGraphics.items(st)
        val rows = (items.size + 1) / 2
        // feat/recommended-settings: the confirm line (what it set, when it applies) in the note's place, on two lines at most
        val confirm = PreGameGraphics.confirm()
        val undo = confirm != null
        val lineH = if (confirm != null) LINE_H * 1.6f else LINE_H
        // a test build's third row (Proton, DXVK): tighter gaps and lower buttons when the full sizes have no room, as the region list
        val full = PAD * 2 + TITLE_H + StartView.BUTTON_H * (rows + 1) + StartView.GAP * (rows + 1) + lineH
        val gap = if (full > area.height()) GAP_TIGHT else StartView.GAP
        val bh = if (full > area.height()) minOf(StartView.BUTTON_H, (area.height() - PAD * 2 - TITLE_H - lineH - gap * (rows + 1)) / (rows + 1)) else StartView.BUTTON_H
        val height = PAD * 2 + TITLE_H + bh + gap + bh * rows + gap * (rows - 1) + gap + lineH
        val top = (area.centerY() - height / 2f).coerceAtLeast(area.top)
        val panel = RectF(area.left, top, area.right, top + height)
        UiKit.module(c, panel)
        val title = UiKit.titlePaint(TITLE_SIZE).apply { textAlign = android.graphics.Paint.Align.CENTER }
        c.drawText(Tr.t("Graphics"), panel.centerX(), panel.top + PAD + TITLE_H * 0.62f, title)
        val inL = panel.left + PAD; val inR = panel.right - PAD
        val mid = (inL + inR) / 2f
        var y = panel.top + PAD + TITLE_H
        // feat/recommended-settings: Use recommended settings across the top (Undo beside it while its set stands); its hits after the
        // settings' own, so the cursor still lands on Frame limit (the pad's Up reaches it)
        val rec = if (undo) RectF(inL, y, mid - gap / 2f, y + bh) else RectF(inL, y, inR, y + bh)
        val und = if (undo) RectF(mid + gap / 2f, y, inR, y + bh) else null
        UiKit.button(c, rec, RecommendedSettings.BUTTON, down(REC))
        und?.let { UiKit.button(c, it, RecommendedSettings.UNDO, down(REC_UNDO)) }
        y += bh + gap
        for ((n, item) in items.withIndex()) {
            val right = n % 2 == 1
            val r = RectF(if (right) mid + gap / 2f else inL, y, if (right) inR else mid - gap / 2f, y + bh)
            val id = G0 + item.ordinal
            twoLineButton(c, r, item.label, PreGameGraphics.value(item, st), down(id))
            hits += r to id
            if (right) y += bh + gap
        }
        if (items.size % 2 == 1) y += bh + gap
        hits += rec to REC
        und?.let { hits += it to REC_UNDO }
        if (confirm != null) { confirmLines(c, confirm, panel, y, lineH); return }
        val line = Tr.t(PreGameGraphics.note(st))
        val p = UiKit.bodyPaint(StartView.LINE_SIZE)
        while (p.measureText(line) > panel.width() - PAD * 2 && p.textSize > StartView.LINE_MIN) p.textSize -= 1f
        UiKit.outlined(c, line, panel.centerX(), y + LINE_H / 2f - (p.ascent() + p.descent()) / 2f, p.textSize, Theme.textDim)
    }

    /** the confirm line's parts (each translated) joined with " · ", on two lines at most, shrunk to fit [h] (muted, centred) */
    private fun confirmLines(c: Canvas, parts: List<String>, panel: RectF, y: Float, h: Float) {
        val room = panel.width() - PAD * 2
        val words = parts.map { Tr.t(it) }
        val p = UiKit.bodyPaint(StartView.LINE_SIZE)
        fun split(): List<String> {
            val out = ArrayList<String>(); var cur = ""
            for (w in words) { val n = if (cur.isEmpty()) w else "$cur · $w"; if (cur.isEmpty() || p.measureText(n) <= room) cur = n else { out += cur; cur = w } }
            if (cur.isNotEmpty()) out += cur
            return out
        }
        var rows = split()
        while ((rows.size > 2 || rows.any { p.measureText(it) > room }) && p.textSize > LINE_SMALL) { p.textSize -= 1f; rows = split() }
        if (rows.size > 2) rows = listOf(rows[0], rows.drop(1).joinToString(" · "))
        val lh = p.textSize * 1.2f
        var cy = y + h / 2f - (rows.size - 1) * lh / 2f
        for (r in rows) { UiKit.outlined(c, r, panel.centerX(), cy - (p.ascent() + p.descent()) / 2f, p.textSize, Theme.textDim); cy += lh }
    }

    /** the Battle.net sign-in's button: the setting's name (small, gold) over its value, each shrunk to fit; translated here */
    private fun signInButton(c: Canvas, r: RectF, state: UiKit.Button) =
        twoLineButton(c, r, BrowserLogin.ROW_ID, BrowserLogin.words(Settings.browserLogin), state)

    /** a setting's button: its name (small, gold) over its value, each shrunk to fit; translated here */
    private fun twoLineButton(c: Canvas, r: RectF, name: String, value: String, state: UiKit.Button) {
        UiKit.button(c, r, "", state)
        UiKit.pressed(c, r, state == UiKit.Button.DOWN) {
            val room = r.width() - SIGN_PAD * 2
            val nudge = if (state == UiKit.Button.DOWN) r.height() * 0.03f else 0f
            fun line(words: String, size: Float, colour: Int, cy: Float) {
                val p = UiKit.bodyPaint(size, colour).apply { textAlign = android.graphics.Paint.Align.CENTER }
                val w = p.measureText(words)
                if (w > room && w > 0f) p.textSize = size * room / w
                c.drawText(words, r.centerX() + nudge, cy + nudge - (p.ascent() + p.descent()) / 2f, p)
            }
            line(Tr.t(name), SIGN_NAME, Theme.gold, r.top + r.height() * 0.35f)
            line(Tr.t(value), SIGN_VALUE, Theme.btnLabel, r.top + r.height() * 0.66f)
        }
    }

    /**
     * THE REGION LIST and THE CONFIRM CARD in the panel's place (the user, 2026-11-17). The list: every region, the one in use ticked,
     * the cursor's row boxed by the host ([focusId]). The card: "Switch to EU?", what it does ("Downloads the EU game" / "Uses this
     * install"), Cancel and Switch (Cancel focused first).
     */
    private fun drawPicker(c: Canvas, area: RectF, pressed: Int, hits: ArrayList<Pair<RectF, Int>>, menuButton: RectF) {
        val bh = StartView.BUTTON_H; val gap = StartView.GAP
        fun down(id: Int) = if (pressed == id) UiKit.Button.DOWN else UiKit.Button.UP
        UiKit.button(c, menuButton, "X", StartView.GLYPH_B, down(CLOSE))
        hits += RectF(menuButton) to CLOSE
        val title = UiKit.titlePaint(TITLE_SIZE).apply { textAlign = android.graphics.Paint.Align.CENTER }
        if (picker.stage == RegionPicker.Stage.LIST) {
            // the rows fit the host's area (five regions since China (mainland) left the chooser's last row past its panel): the gaps
            // close first (down to ROW_GAP_MIN), then the rows (down to ROW_H_MIN); the label keeps its full-row size throughout
            val n = picker.regions.size
            val room = area.height() - PAD * 2 - TITLE_H
            val rowGap = if (n < 2) gap else ((room - bh * n) / (n - 1)).coerceIn(ROW_GAP_MIN, gap)
            val rowH = ((room - rowGap * (n - 1)) / n).coerceIn(ROW_H_MIN, bh)
            val height = PAD * 2 + TITLE_H + rowH * n + rowGap * (n - 1)
            val top = (area.centerY() - height / 2f).coerceAtLeast(area.top)
            val panel = RectF(area.left, top, area.right, top + height)
            UiKit.module(c, panel)
            c.drawText(Tr.t("Region"), panel.centerX(), panel.top + PAD + TITLE_H * 0.62f, title)
            var y = panel.top + PAD + TITLE_H
            for ((i, code) in picker.regions.withIndex()) {
                val r = RectF(panel.left + PAD, y, panel.right - PAD, y + rowH)
                UiKit.button(c, r, label(code), down(ROW0 + i), textSize = bh * 0.34f)
                if (code == picker.current) UiKit.check(c, r.left + CHECK / 2f + 14f, r.centerY(), CHECK * 0.8f, true)
                hits += r to ROW0 + i
                y += rowH + rowGap
            }
            return
        }
        val t = picker.target ?: return
        val height = PAD * 2 + TITLE_H + LINE_H + gap + bh
        val top = (area.centerY() - height / 2f).coerceAtLeast(area.top)
        val panel = RectF(area.left, top, area.right, top + height)
        UiKit.module(c, panel)
        c.drawText(Tr.t("Switch to ${Tr.t(label(t))}?"), panel.centerX(), panel.top + PAD + TITLE_H * 0.62f, title)
        UiKit.outlined(c, previewLine(t, picker.preview), panel.centerX(), panel.top + PAD + TITLE_H + LINE_H / 2f, StartView.LINE_SIZE, Theme.text)
        val y = panel.top + PAD + TITLE_H + LINE_H + gap
        val mid = panel.centerX()
        val cancel = RectF(panel.left + PAD, y, mid - gap / 2f, y + bh)
        val switch = RectF(mid + gap / 2f, y, panel.right - PAD, y + bh)
        UiKit.button(c, cancel, "Cancel", down(REGION_CANCEL)); hits += cancel to REGION_CANCEL
        UiKit.button(c, switch, "Switch", down(REGION_SWITCH)); hits += switch to REGION_SWITCH
    }

    /** a region's name as the list shows it (English: the drawing translates) */
    fun label(code: String): String = (GameRegion.ALL.firstOrNull { it.code == code } ?: GameRegion.ALL[0]).label

    /** the card's second line for the region [code] (English: the drawing translates); terse. Pure */
    fun previewLine(code: String, p: RegionPicker.Preview): String = when (p) {
        RegionPicker.Preview.CHECKING -> "Checking..."
        RegionPicker.Preview.INSTALL -> "Uses this install"
        // no answer (no network): the plain warning, as a download may follow
        RegionPicker.Preview.DOWNLOAD, RegionPicker.Preview.UNKNOWN -> "Downloads the ${Tr.t(label(code))} game"
    }

    /** the hit the pad's cursor is on while the list or card shows (the host boxes it); null = the Menu's own cursor */
    fun focusId(): Int? = when (picker.stage) {
        RegionPicker.Stage.LIST -> ROW0 + picker.cursor
        RegionPicker.Stage.CONFIRM -> if (picker.switchFocused) REGION_SWITCH else REGION_CANCEL
        RegionPicker.Stage.CLOSED -> null
    }

    /** the D-pad while the list or card shows (true = taken) */
    fun pickerMove(dx: Int, dy: Int): Boolean { if (!picker.open) return false; picker.move(dx, dy); return true }

    /** A while the list or card shows (true = taken) */
    fun pickerA(): Boolean { if (!picker.open) return false; handle(picker.a()); return true }

    /** B: one step back in the list / card (no change), or out of the Graphics section; true = taken; false = nothing of the region's
     *  or the section's open (the Menu shuts) */
    fun back(): Boolean {
        if (picker.open) { handle(picker.b()); return true }
        if (graphicsOpen) { graphicsOpen = false; cursorAfter = GRAPHICS; return true }
        return false
    }

    private fun handle(r: RegionPicker.Result) {
        when (r) {
            is RegionPicker.Result.Ask -> {
                val ask = regionPreview
                if (ask == null) picker.preview = RegionPicker.Preview.UNKNOWN
                else ask(r.code) { p -> if (picker.target == r.code) picker.preview = p }
            }
            // the one change: the Menu shuts on purpose, then it is saved (a new build may download: the setup page says so, with Stop)
            is RegionPicker.Result.Apply -> { open = false; onRegion?.invoke(r.code) }
            RegionPicker.Result.Closed, RegionPicker.Result.None -> {}
        }
    }

    /** the four face buttons where they sit: Nintendo's X top and A right, Xbox's Y top and B right */
    private fun faceDiamond(c: Canvas, r: RectF) {
        val cx = r.centerX(); val cy = r.centerY()
        val nintendo = CastSettings.abxyLocation == CastSettings.AbxyLocation.NINTENDO
        UiKit.pad(c, if (nintendo) "rev_x" else "rev_y", cx, cy - ARM, FACE)
        UiKit.pad(c, if (nintendo) "rev_a" else "rev_b", cx + ARM, cy, FACE)
        UiKit.pad(c, if (nintendo) "rev_b" else "rev_a", cx, cy + ARM, FACE)
        UiKit.pad(c, if (nintendo) "rev_y" else "rev_x", cx - ARM, cy, FACE)
    }

    /** the cursor's next place from ([x], [y]) on a D-pad press ([dx], [dy] = its direction, one of them 0): the nearest in that direction,
     *  off to the side counting double; null = nothing there. A place on the same line (no step to the side) comes first: Region's
     *  right is the Battle.net sign-in beside it, not Glyphs over it (2026-11-24). Left / right only: up / down goes to the nearest
     *  (fix/fsg-release-limits: the chooser's second row in thirds - Auto login's down is Forget login under it, not Region two rows
     *  further that shares its column) */
    fun nearest(places: List<Triple<Int, Float, Float>>, x: Float, y: Float, dx: Int, dy: Int): Int? = places
        .filter { (_, px, py) -> (px - x) * dx + (py - y) * dy > 1f }
        .let { ahead -> if (dx == 0) ahead
            else ahead.filter { (_, px, py) -> kotlin.math.abs((px - x) * dy) + kotlin.math.abs((py - y) * dx) < 1f }.ifEmpty { ahead } }
        .minByOrNull { (_, px, py) ->
            val along = kotlin.math.abs((px - x) * dx + (py - y) * dy)
            val side = kotlin.math.abs((px - x) * dy) + kotlin.math.abs((py - y) * dx)
            along + side * 2f
        }?.first

    private fun <T> next(all: Array<T>, now: T): T = all[(all.indexOf(now) + 1) % all.size]

    fun press(id: Int) {
        when (id) {
            CLOSE -> open = false
            ABXY -> CastSettings.abxyLocation = next(CastSettings.AbxyLocation.values(), CastSettings.abxyLocation)
            GLYPHS -> CastSettings.buttonLayout = next(CastSettings.ButtonLayout.values(), CastSettings.buttonLayout)
            AUTO -> onAutoLogin?.invoke(!autoLogin())
            FORGET -> {
                val at = android.os.SystemClock.uptimeMillis()
                if (at - forgetArmedAt < FORGET_ARM_MS) { forgetArmedAt = -FORGET_ARM_MS; onForgetLogin?.invoke() } else forgetArmedAt = at
            }
            CHANGE -> { open = false; onChangeLogin?.invoke() }
            STREAM -> { open = false; SetupBridge.openStreamSettings?.invoke() }
            RESTART -> { open = false; onRestart?.invoke() }
            SWITCH -> { open = false; onSwitch?.invoke() }
            REPORT -> { open = false; onReport?.invoke() }
            EXIT -> { open = false; onExit?.invoke() }
            // the one setting (Settings' row too); the Menu stays, its button showing the new value
            SIGNIN -> { Settings.browserLogin = !Settings.browserLogin; onSignIn?.invoke(Settings.browserLogin) }
            // fix/duo-city-memory: the Graphics driver row's next choice, before Play (Settings' row: the same saved setting)
            DRIVER -> {
                Settings.graphicsDriver = nextDriver(Settings.graphicsDriver, GraphicsDriver.offered())
                runCatching { DiagLog.event("menu", "graphics driver: ${Settings.graphicsDriver.label} (from the next Play)") }
            }
            // fix/fsg-release-limits: the Graphics section in the Menu's place; a press there steps its setting (the Menu stays)
            GRAPHICS -> graphicsOpen = true
            in G0 until G0 + PreGameGraphics.Item.values().size -> PreGameGraphics.press(PreGameGraphics.Item.values()[id - G0])
            // feat/recommended-settings: one press sets them all (the section stays, its buttons and line showing it); Undo puts them back
            REC -> PreGameGraphics.recommend()
            REC_UNDO -> PreGameGraphics.undoRecommended()
            // the list, the cursor on the region in use: nothing changes until the card's Switch (the user, 2026-11-17)
            REGION -> picker.open(region())
            REGION_CANCEL -> handle(picker.cancel())
            REGION_SWITCH -> handle(picker.switch())
            in ROW0 until ROW0 + picker.regions.size -> handle(picker.pick(id - ROW0))
        }
    }

    private const val AUTO = 4
    private const val CHANGE = 5
    private const val REPORT = 6
    private const val EXIT = 7
    private const val FORGET = 8
    private const val STREAM = 9
    private const val RESTART = 10
    private const val SWITCH = 11
    private const val CLOSE = 12
    private const val ABXY = 13
    private const val GLYPHS = 14
    const val REGION = 15
    const val REGION_CANCEL = 16
    const val REGION_SWITCH = 17
    /** the Battle.net sign-in's button */
    const val SIGNIN = 18
    /** fix/duo-city-memory: the Graphics driver's button (the chooser's Menu only) */
    const val DRIVER = 19
    /** the list's rows: ROW0 + the region's index in GameRegion.ALL */
    const val ROW0 = 20
    /** fix/fsg-release-limits: the Graphics button (the chooser's Menu) and its section's buttons, G0 + PreGameGraphics.Item.ordinal */
    const val GRAPHICS = 40
    const val G0 = 41
    /** feat/recommended-settings: the Graphics section's Use recommended settings and its Undo */
    const val REC = 48
    const val REC_UNDO = 49
    private const val TITLE_SIZE = 52f
    private const val TITLE_H = 90f
    private const val LINE_H = 70f
    /** the Graphics section's gap when its rows are lowered to fit */
    private const val GAP_TIGHT = 14f
    /** the confirm line's smallest size (two lines in the section) */
    private const val LINE_SMALL = 20f
    private const val FORGET_ARM_MS = 4000L
    const val WIDTH = 1000f
    private const val PAD = 32f
    private const val CHECK = 76f
    /** the region list's tightest gap and shortest row (its label stays at a full row's size: StartView.BUTTON_H * 0.34) */
    private const val ROW_GAP_MIN = 8f
    private const val ROW_H_MIN = 84f
    private const val CONTROLLER_H = 270f
    private const val INSET = 18f
    private const val FACE = 72f
    private const val ARM = 72f
    /** the sign-in button: its two lines' sizes (the name over the value) and their room from the button's ends */
    private const val SIGN_NAME = 22f
    private const val SIGN_VALUE = 31f
    private const val SIGN_PAD = 34f
}
