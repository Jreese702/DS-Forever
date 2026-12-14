package com.jrees.wowcompanion

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * THE MAP ROOM'S CONTROLLER (pure: tools/map_test). The user's rulings, 2026-10-07 (via tracking, word for word in feedback memory):
 * B is Home everywhere ("B needs to be return to home for consistancy"); the quest panel is always out (not on Azeroth), every quest
 * under collapsible zone headers; D-pad right on the map = the quest list, left in the list = the map (after b106).
 * After b107 the GAME'S cursor is back: "lets bring back the map cursor instead. but I want it to look just like the one that wow
 * forver does, with the golden lines and cross hair", with the game's legend: "A/X change map, and then when hovering over a quest give
 * it the A Focus/Track(if its currently focused then dont list this option) and X track/Untrack". And the user's three picks: the D-pad
 * "up and down can also go up and down map layers. left does nothing."; the stick slows down over a marker, never jumps; Y = the
 * game's "More actions". Forever's own map (blizzard_worldmap.lua) binds A = GamepadMapClick (the hovered pin, then the zone under the
 * cursor) and X = GamepadMapUp (up a level) as ONE prompt "Change map", Y = More actions (the current area's drop-down), Start = the
 * filters. So now:
 *   MAP   the left stick: the free cursor (the view, [cursorStep]). A: open the zone / capital under it; on a quest marker track + focus
 *         it (nothing on the focused one). X: up a level; on a quest marker track / untrack it. D-pad right: the quest list; up,
 *         down, left: nothing (the user after b109). Y: the shown map's neighbours (More actions).
 *         B: Home. LB / RB: zoom out / in (the right stick up / down too, smoothly: the view). X: the quest side bar. Select / View: Show: (the game's own filter button; Start is the app's pause wheel
 *         from every room, the user 2026-10-09).
 *   LIST  D-pad up / down: the rows; left: back to the map. A: a header opens / closes its group, a quest is tracked + focused.
 *         X: track or untrack. Y on a quest: its options, the game's quest-log menu ([questOptions]; the user after b108: "When
 *         browsing the quests pane, Y should have a more options on the quest like with wow to share and abandon quests"). B: Home.
 *   THE QUEST PANEL (A on a quest marker; the view's QuestPanel): its A / X / Y on its own quest, B closes it. The D-pad is never its
 *         (fix/maplist-up, the user's pick "Always to the list" after 1.0.49's "Pressing up on the dpad in my map home menu is not
 *         letting me scroll up on the quests like it should?"): D-pad right is the quest list with it open too (no "Into the quest"),
 *         the panel follows the list's quest (a header row leaves it), and its text scrolls on the right stick while it is longer than
 *         its box (the zoom then; LB / RB still zoom).
 * A menu (Show:, More actions / a breadcrumb's list, a quest's options, Abandon's question) takes the keys first while it is open
 * (the view; [menuMove] for the lists).
 */
object MapRoomKeys {
    enum class Region { MAP, LIST }

    sealed class Do {
        object None : Do()
        object Home : Do()
        object Up : Do()
        object ShowMenu : Do()
        object MoreActions : Do()
        object ToMap : Do()
        object ToList : Do()
        data class ToggleGroup(val zone: String) : Do()
        object ZoomIn : Do()
        /** X on the map: the quest side bar collapsed / out, the map the room's whole width (the user after test12: "on the Show/Hide
         *  quests button I didnt mean the bubbles on the map, I meant the side bar to give more map space"; the bubbles keep Show:'s
         *  Quest Objectives) */
        object ToggleSideBar : Do()
        /** A on a quest circle: its quest panel (b-maproom-quests) */
        data class OpenQuest(val quest: Int) : Do()
        object ZoomOut : Do()
        data class Open(val zone: Int) : Do()
        data class TrackFocus(val quest: Int) : Do()
        data class ToggleTrack(val quest: Int) : Do()
        data class ListMove(val d: Int) : Do()
        data class QuestOptions(val quest: Int) : Do()
        /** A on an empty spot of a map with a world position ([CustomPin]): the custom pin there, focused */
        object SetPin : Do()
        /** A on the custom pin itself: it goes */
        object ClearPin : Do()
        /** A on the pin's list row: focus it / let its focus go */
        object PinFocus : Do()
        /** X on the pin's list row: it goes */
        object PinClear : Do()
        /** A on a party member's list row: the pin on them, following them (on them already: cleared) */
        data class MemberPin(val name: String) : Do()
        /** D-pad down on the map (feat/dungeon-atlas): the Dungeons mode ([DungeonAtlasPane]) */
        object Dungeons : Do()
    }

    /**
     * where the cursor is: [zoneView] = a zone (quest markers) rather than a continent / the world (zones); [hoverZone] / [hoverQuest] /
     * [hoverCity] = the zone / quest marker / map to open (a capital, or a neighbouring zone in a zone's art) under the map cursor (a
     * marker wins over a map around it); [hoverFocused] / [hoverTracked] = that quest is the focused one / tracked; [listQuest] /
     * [listHeader] = the list cursor's row; [hasParent] = there is a level up; [listHasQuests] = the quest list has a row to go to;
     * [sideBarHere] = this map has the quest side bar (all but the world), [sideBarOn] = the player keeps it out (X)
     */
    class Ctx(
        val region: Region, val zoneView: Boolean, val hoverZone: Int?, val hoverQuest: Int?, val listQuest: Int?,
        val hasParent: Boolean, val listHasQuests: Boolean,
        val listHeader: String? = null, val hoverCity: Int? = null, val hoverFocused: Boolean = false, val hoverTracked: Boolean = false,
        val sideBarOn: Boolean = true, val sideBarHere: Boolean = true,
        /** [CustomPin]: [hoverOther] = something else A or the cursor shows is under it (a flight point, the guard's flag); [pinUnder] =
         *  the custom pin is under the cursor; [pinCan] = the shown map turns a spot into world yards; [listPin] = the list cursor is on
         *  the pin's row */
        val hoverOther: Boolean = false, val pinUnder: Boolean = false, val pinCan: Boolean = false, val listPin: Boolean = false,
        /** the list cursor is on this party member's row */
        val listMember: String? = null,
    )

    fun press(k: String, c: Ctx): Do {
        if (k == "PADBACK") return Do.ShowMenu
        if (k == "PAD2") return Do.Home
        // the user after b107: Y on the map = the game's "More actions" (the shown map's drop-down of its neighbours; none on the
        // world); in the list (after b108) Y on a quest = its options (the game's OpenQuestOptions), on a header nothing
        if (c.region == Region.LIST && (c.listPin || c.listMember != null)) return when (k) {
            "PAD1" -> c.listMember?.let { Do.MemberPin(it) } ?: Do.PinFocus
            "PAD3" -> if (c.listMember != null) Do.None else Do.PinClear
            "PADDUP" -> Do.ListMove(-1)
            "PADDDOWN" -> Do.ListMove(1)
            "PADDLEFT" -> Do.ToMap
            "PADLSHOULDER" -> Do.ZoomOut
            "PADRSHOULDER" -> Do.ZoomIn
            else -> Do.None
        }
        if (k == "PAD4") return if (c.region == Region.LIST) c.listQuest?.takeIf { c.listHeader == null }?.let { Do.QuestOptions(it) } ?: Do.None
                                else if (c.hasParent) Do.MoreActions else Do.None
        if (c.region == Region.LIST) return when (k) {
            "PADDUP" -> Do.ListMove(-1)
            "PADDDOWN" -> Do.ListMove(1)
            "PADDLEFT" -> Do.ToMap
            // a zone header opens / closes its group; a quest: track + focus ("pressing A focuses")
            "PAD1" -> c.listHeader?.let { Do.ToggleGroup(it) } ?: c.listQuest?.let { Do.TrackFocus(it) } ?: Do.None
            "PAD3" -> c.listQuest?.let { Do.ToggleTrack(it) } ?: Do.None
            // one zoom on every map, the world to a city (test53: "zoom out all the way to continents ... all the way in to the cities")
            "PADLSHOULDER" -> Do.ZoomOut
            "PADRSHOULDER" -> Do.ZoomIn
            else -> Do.None
        }
        val quest = c.hoverQuest?.takeIf { c.zoneView }
        return when (k) {
            // the user after b109: "remove the up and down dpad for map level" (reversing b107's layers on up / down): the map's
            // layers change with A / X only, the game's way; up, down and left do nothing on the map (the game's up / down toggle its
            // full-screen map, which the room does not have)
            // feat/dungeon-atlas (the user, 2026-12-07: a Dungeons mode in the Map room): D-pad down opens it
            "PADDUP", "PADDLEFT" -> Do.None
            "PADDDOWN" -> Do.Dungeons
            "PADDRIGHT" -> if (c.listHasQuests) Do.ToList else Do.None
            // the user on test61: "Selecting a zone with A opens that zone's quests", "Selecting a quest with A opens that quest in the
            // quest panel" (Track / Focus are the panel's and the list's now); "Change X to show / hide quests" - the SIDE BAR (after
            // test12), so nothing on the world, which has none
            // the custom pin (CustomPin, the user 2026-11-30: "press A in an empty space to set and focus a custom pin"): only where
            // nothing else is under the cursor; on the pin itself A clears it
            "PAD1" -> if (quest != null) Do.OpenQuest(quest) else openable(c)?.let { Do.Open(it) } ?: when (pinPress(c)) {
                CustomPin.Press.SET -> Do.SetPin
                CustomPin.Press.CLEAR -> Do.ClearPin
                CustomPin.Press.PASS -> Do.None
            }
            "PAD3" -> if (c.sideBarHere) Do.ToggleSideBar else Do.None
            // one zoom on every map, the world to a city (test53: "zoom out all the way to continents ... all the way in to the cities")
            "PADLSHOULDER" -> Do.ZoomOut
            "PADRSHOULDER" -> Do.ZoomIn
            else -> Do.None
        }
    }

    /** A's pin press on the map side: nothing under the cursor that A or its tooltip already has */
    fun pinPress(c: Ctx): CustomPin.Press = CustomPin.press(
        thingUnder = c.hoverQuest?.takeIf { c.zoneView } != null || openable(c) != null || c.hoverOther, onPin = c.pinUnder, canPlace = c.pinCan)

    /** the map under the cursor that A opens: a capital in a zone, a zone on a continent / the world */
    private fun openable(c: Ctx): Int? = if (c.zoneView) c.hoverCity else c.hoverZone

    /** where the room's next B leads (the game's close while it leads Home: Map.lua's spec.back) */
    @Suppress("UNUSED_PARAMETER")
    fun bLeadsHome(c: Ctx): Boolean = true            // B is Home everywhere (the user after b104)

    /** the Zoom prompt's glyph: the right stick with the game's white arrows over and under it (UiKit.pad draws the pair as one) */
    const val ZOOM_GLYPH = "gen_rstickupdown"

    /** the legend's lines on the map side (the game's footer; the view draws them): which prompts show for [c] */
    /** pk1 / pm1: what a press does on the list's Polestar row: the Polestar menu, the skip choice, nothing (the press is the row's) or
     *  PASS (the list's usual) */
    enum class PsDo { MENU, SKIPS, NOTHING, PASS }

    /**
     * pm1 (the user, 2026-11-16: "The polestar option in the map room, I want x to open the polestar menu and y to open skip options to
     * go to the next or previous step"): a press [k] on the list's Polestar row. X opens the Polestar menu while it can show ([menu]: the
     * Quests room's Polestar tab, as an overlay), Y the skip choice while Polestar has a guide ([skips]; pm2: Next / Previous step, Polestar's
     * own Engine.Next / Prev; pk1's X Skip and Y "Undo my last skip" live on as the menu's own X / Y), A does nothing (the row's "Choose your path" A is the view's), else nothing; every other key is the
     * list's as on any row
     */
    fun polestarKey(k: String, menu: Boolean, skips: Boolean): PsDo = when (k) {
        "PAD3" -> if (menu) PsDo.MENU else PsDo.NOTHING
        "PAD4" -> if (skips) PsDo.SKIPS else PsDo.NOTHING
        "PAD1" -> PsDo.NOTHING
        else -> PsDo.PASS
    }

    /** pm2: the skip choice's rows, in order: Next step / Previous step - Polestar's own Engine.Next / Engine.Prev (framed ops 24 / 25,
     *  /polestar next / prev): one step forward / back, a look that skips nothing. Skip for good and "Undo my last skip" (pk1) stay in the
     *  Polestar menu (X) */
    enum class PsSkip(val word: String) { NEXT(NEXT_WORD), PREV(PREV_WORD) }
    /** "Next step" (Tr: es / fr in i18n) */
    const val NEXT_WORD = "Next step"
    /** pm3 (the user's pick, 2026-11-16: "Rename to 'Undo skip'" - "Previous step" kept for the real look-back): Polestar's Engine.Prev,
     *  never pk1's undo ([PolestarSkip.PREV_WORD] = "Undo skip") */
    const val PREV_WORD = "Previous step"
    /** Y's words on a Polestar row, the Map room's and Home's map's (Tr: es / fr in i18n) */
    const val STEPS_WORD = "Skip"
    /** the row can be pressed, from Polestar's shown step [shown] of [count] (null / 0: not known, both can): Next before the last step,
     *  Previous after the first */
    fun psSkipOn(s: PsSkip, shown: Int?, count: Int): Boolean =
        if (shown == null || count <= 0) true else if (s == PsSkip.NEXT) shown < count else shown > 1

    /** pm1: what a press does in the skip choice */
    sealed class SkipDo {
        object None : SkipDo()
        object Close : SkipDo()
        data class Move(val sel: Int) : SkipDo()
        data class Run(val skip: PsSkip) : SkipDo()
    }
    /** a press [k] in the skip choice on row [sel]: Up / Down move, A presses the row, B or Y again closes it */
    fun psSkipKey(k: String, sel: Int): SkipDo = when (k) {
        "PAD1" -> PsSkip.values().getOrNull(sel)?.let { SkipDo.Run(it) } ?: SkipDo.None
        "PAD2", "PAD4" -> SkipDo.Close
        "PADDUP", "PADDDOWN" -> SkipDo.Move(menuMove(sel, PsSkip.values().size, PsSkip.values().size, k))
        else -> SkipDo.None
    }

    enum class Prompt { CHANGE_MAP, FOCUS_TRACK, FOCUS, TRACK, UNTRACK, BACK, QUESTS, OPEN, OPEN_QUEST, SHOW_QUESTS, HIDE_QUESTS, MORE, ZOOM,
        SET_PIN, CLEAR_PIN }

    /** the map side's legend, the current mapping (the user on test61: "the glyphs need to be updated"): A Open / Open quest, X Show /
     *  Hide quests (the side bar; not on the world), Y More actions, the right stick up / down Zoom (LB / RB still step it; the
     *  user after test12: "the Right stick Icon with little white arrows over and under it"), D-pad right Quests */
    fun legend(c: Ctx): List<Prompt> {
        val out = ArrayList<Prompt>()
        val quest = c.hoverQuest?.takeIf { c.zoneView && c.region == Region.MAP }
        if (quest != null) out += Prompt.OPEN_QUEST else if (openable(c) != null) out += Prompt.OPEN
        else if (c.region == Region.MAP) when (pinPress(c)) {
            CustomPin.Press.SET -> out += Prompt.SET_PIN
            CustomPin.Press.CLEAR -> out += Prompt.CLEAR_PIN
            CustomPin.Press.PASS -> {}
        }
        if (c.sideBarHere) out += if (c.sideBarOn) Prompt.HIDE_QUESTS else Prompt.SHOW_QUESTS
        if (c.hasParent) out += Prompt.MORE
        out += Prompt.ZOOM
        // (no BACK: B is Home on the map, the room bar's swirl carries it; the user: "The back glyph in the map room is redundant")
        if (c.listHasQuests) out += Prompt.QUESTS
        return out
    }

    /**
     * A quest's A and X lines, map and list alike, as the user words them (after b107's look): "if its currently tracked, it should say
     * untrack, if its currently untracked it should say track / if its currently tracked but not focused, then the A option should just
     * say Focus." A: untracked = Focus/Track (it does both), tracked = Focus, focused = none (the user: "dont list this option").
     */
    fun questPrompts(tracked: Boolean, focused: Boolean): List<Prompt> {
        val out = ArrayList<Prompt>()
        if (!focused) out += if (tracked) Prompt.FOCUS else Prompt.FOCUS_TRACK
        out += if (tracked) Prompt.UNTRACK else Prompt.TRACK
        return out
    }

    /**
     * THE GAME'S CURSOR MOVE: Forever's SoftCursor moves at the stick's tilt times its top speed (SoftCursorMixin:OnGamePadStick:
     * speed = stick * maxSpeed), with no snapping. Here past a round dead-zone [dead] (rescaled, so the slowest crawl starts at the
     * zone's edge), [maxPxS] px a second at full tilt, over [dtS] seconds; the user's pick after b107: [overMarker] slows it to
     * [SLOW_OVER_MARKER] ("Slow down over a marker, never jump"). x right, y down; returns the move in px.
     */
    fun cursorStep(x: Float, y: Float, dtS: Float, maxPxS: Float, overMarker: Boolean, dead: Float = STICK_DEAD): Pair<Float, Float> {
        val m = Math.hypot(x.toDouble(), y.toDouble()).toFloat()
        if (m <= dead) return 0f to 0f
        val tilt = ((m - dead) / (1f - dead)).coerceIn(0f, 1f)
        val v = maxPxS * dtS * tilt * (if (overMarker) SLOW_OVER_MARKER else 1f) / m
        return x * v to y * v
    }
    const val STICK_DEAD = 0.15f
    const val SLOW_OVER_MARKER = 0.35f

    /**
     * THE RIGHT STICK'S ZOOM (the user, 2026-10-17: "use the right stick to zoom in and out"): while it is pushed up or down the map
     * zooms smoothly, exponentially (the same feel at every zoom), [ZOOM_STICK_RATE] e-folds a second at full tilt past the dead-zone.
     * [y] the stick (down +), over [dtS] seconds: the factor the zoom is multiplied by (> 1 = in, up), 1 inside the dead-zone. The Map
     * room's and Home's map controls' one rule (MapStickDriver).
     */
    fun stickZoom(y: Float, dtS: Float, dead: Float = STICK_DEAD): Float {
        if (abs(y) <= dead) return 1f
        val tilt = ((abs(y) - dead) / (1f - dead)).coerceIn(0f, 1f)
        return exp(-sign(y) * tilt * ZOOM_STICK_RATE * dtS)
    }
    /** e-folds a second at full tilt: 1x to the zone's 3.2x in about 0.7 s */
    const val ZOOM_STICK_RATE = 1.6f
    /** a frame's dt (s) for the sticks' moves: one frame's worth after a gap, never a jump (the idle-first-frame trap) */
    fun frameDt(now: Long, last: Long): Float = if (last == 0L) 1f / 60f else ((now - last) / 1000f).coerceIn(0f, 0.05f)

    /** the stick is pushed past the dead-zone (the cursor moves) */
    fun stickMoves(x: Float, y: Float, dead: Float = STICK_DEAD): Boolean = Math.hypot(x.toDouble(), y.toDouble()) > dead

    /** the point nearest ([x], [y]) within [r] (screen px, so a marker's own drawn size), or null */
    fun underPx(points: List<Triple<Int, Float, Float>>, x: Float, y: Float, r: Float): Int? =
        points.map { (id, px, py) -> id to Math.hypot((px - x).toDouble(), (py - y).toDouble()) }
            .filter { it.second <= r }.minByOrNull { it.second }?.first

    /**
     * The More actions list (a breadcrumb's neighbours, [n] of them, [perCol] a column, in column order) under the D-pad: up / down one
     * row (stopping at the ends), left / right a column. Returns the new row.
     */
    fun menuMove(sel: Int, n: Int, perCol: Int, k: String): Int {
        if (n <= 0) return 0
        val to = when (k) {
            "PADDUP" -> sel - 1
            "PADDDOWN" -> sel + 1
            "PADDLEFT" -> sel - perCol
            "PADDRIGHT" -> sel + perCol
            else -> sel
        }
        return if (to in 0 until n) to else sel
    }

    /** a quest's options (the game's QuestMapLogTitleButton_CreateContextMenu), in its order */
    enum class Opt { TRACK, UNTRACK, FOCUS, STOP_FOCUS, SHARE, ABANDON }

    /**
     * The game's quest-log menu for a quest: Track / Untrack Quest, Focus Quest / Stop Focusing (by its state), Share Quest (always
     * listed; the view greys it while the game would refuse: not in a party, or not shareable), Abandon Quest only when the game
     * lets it be abandoned. The game's own "Share in Chat" (gamepad mode) is left out: the room has no way to put a link in chat.
     */
    fun questOptions(tracked: Boolean, focused: Boolean, canAbandon: Boolean): List<Opt> {
        val out = arrayListOf(if (tracked) Opt.UNTRACK else Opt.TRACK, if (focused) Opt.STOP_FOCUS else Opt.FOCUS, Opt.SHARE)
        if (canAbandon) out += Opt.ABANDON
        return out
    }

    /**
     * THE EDGE PAN with the drawer out (the user after b108: "I dont like that the map slides back in as I move back left, I would
     * rather it slide left when I hit the left side of the map"): the map's slide [push] (px, -[maxPush]..0) stays while the point
     * kept in view ([x], on screen with the slide) is inside [left]..[right]; pushed past the right edge (the drawer's) the map
     * slides left with it, past the left edge it slides back. Returns the new slide.
     */
    fun edgePan(push: Float, x: Float, left: Float, right: Float, maxPush: Float): Float {
        var p = push
        if (x > right) p -= x - right else if (x < left) p += left - x
        return p.coerceIn(-maxPush, 0f)
    }

    /** the stick's sector (PadInput: 0 = up, clockwise, 8 of them) as a direction, y down */
    fun sectorDir(sector: Int): Pair<Float, Float>? = when (sector) {
        0 -> 0f to -1f; 1 -> 1f to -1f; 2 -> 1f to 0f; 3 -> 1f to 1f
        4 -> 0f to 1f; 5 -> -1f to 1f; 6 -> -1f to 0f; 7 -> -1f to -1f
        else -> null
    }

    /**
     * THE LEFT STICK IN THE QUEST LIST, ONE ROW PER PUSH (the user after b106: "behaves a bit more like the Dpad would have"): it
     * engages past [on] of full tilt (one step, as a D-pad press), lets go only under [off] (hysteresis: rolling around the edge never
     * steps again), and while it stays pushed its direction is what the D-pad's own hold-repeat steps along.
     */
    class StickSteps(private val on: Float = 0.65f, private val off: Float = 0.40f) {
        var engaged = false
            private set
        var dir: Pair<Float, Float>? = null
            private set

        /** a new stick vector (x right, y down, -1..1); true = step now (the push itself) */
        fun update(x: Float, y: Float): Boolean {
            val m = Math.hypot(x.toDouble(), y.toDouble()).toFloat()
            if (!engaged) {
                if (m < on) return false
                engaged = true; dir = dirOf(x, y)
                return true
            }
            if (m < off) { engaged = false; dir = null; return false }
            dir = dirOf(x, y)
            return false
        }

        companion object {
            /** the eight sectors (0 = up, clockwise) of a vector, as a direction */
            fun dirOf(x: Float, y: Float): Pair<Float, Float>? {
                val a = Math.toDegrees(Math.atan2(x.toDouble(), -y.toDouble()))
                val sector = (((a + 360.0 + 22.5) % 360.0) / 45.0).toInt() % 8
                return sectorDir(sector)
            }
        }
    }

    /**
     * A on a quest: track AND focus it (the user); what that takes from the game: WATCH while it is not tracked, FOCUS while it is
     * not the focused one; nothing = it is both already
     */
    fun trackFocusActs(tracked: Boolean, focused: Boolean): List<QuestPad.Act> {
        val out = ArrayList<QuestPad.Act>()
        if (!tracked) out.add(QuestPad.Act.WATCH)
        if (!focused) out.add(QuestPad.Act.FOCUS)
        return out
    }

    /** X on a quest: track or untrack it */
    fun toggleTrackAct(tracked: Boolean): QuestPad.Act = if (tracked) QuestPad.Act.UNWATCH else QuestPad.Act.WATCH
}
