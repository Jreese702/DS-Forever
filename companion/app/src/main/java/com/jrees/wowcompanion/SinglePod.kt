package com.jrees.wowcompanion

import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece

/**
 * SINGLE SCREEN MODE: THE POD FRAME (the rooms study, int/1602; the user on Q1: "I dont want the single scree things to take up the full
 * screen. I want it all recreated for what makes sense in a single screen"). Every room becomes a POD: a compact, see-through surface on
 * one side or edge of the top screen, the game visible round it. His answers (2026-12-06):
 *  - G1: the game behind a pod gets a light dim, [DIM] (0.12);
 *  - G2: the side is per room, by content: lists and pages left (Quests, Controller, Macros, Chat), action rooms right ([SPECS]);
 *  - G3: in a fight only Bags, Spellbook and Character open ([opensInFight]); the rest are refused (the swirl is red then);
 *  - G4: only the docks a pod covers step back ([covered], to [STEP_A]); the rest stay live and take touch.
 *
 * Rollout step 1: the frame and CHAT, the first pod (the Chat room IS the chat sheet: [LIVE]); step 2: the frame for rooms (its title
 * row, tab chips and hint line: SingleMenuView.drawPod) with Quests and Map in it ([ROOM_PODS]). Every other room stays on today's stage
 * until its own pass lands; its [Spec] here is the study's box, refined at that pass. The docks pass (before step 3): the play docks stay
 * up round a room pod and round the map sheet, only the covered ones stepping back ([coveredByRoom], [drawsOver]). Single screen mode
 * only: nothing here is read with two screens. Pure (no android.*): SinglePodTest.
 */
object SinglePod {
    /** G1: the game's dim behind a pod */
    const val DIM = 0.12f
    /** G4: a covered dock's alpha (the vision's step back behind a room) */
    const val STEP_A = 0.18f

    /** where a pod stands (G2) */
    enum class Side { LEFT, RIGHT, CORNER, BOTTOM_RIGHT, EDGES }

    /** a room's pod: its side and its boxes on the 1920 x 1080 base (the pod, then its card / tooltip when it has one) */
    data class Spec(val room: Room, val side: Side, val boxes: List<Box>)

    private val RIGHT_POD = Box(1344, 16, 1904, 900)

    /** every room's pod (the study's frames; R1-R6 all "A") */
    val SPECS: Map<Room, Spec> = listOf(
        Spec(Room.CHAT, Side.LEFT, listOf(SingleVision.R2_CHAT_HEAD.union(SingleVision.R2_CHAT_SHEET))),
        Spec(Room.QUESTS, Side.LEFT, listOf(Box(16, 16, 576, 760), Box(592, 76, 1032, 470))),
        Spec(Room.CONTROLLER, Side.LEFT, listOf(Box(16, 16, 640, 900))),
        Spec(Room.MACROS, Side.LEFT, listOf(Box(16, 16, 576, 760))),
        Spec(Room.MAP, Side.CORNER, listOf(Box(1040, 16, 1904, 640))),
        Spec(Room.TALENTS, Side.RIGHT, listOf(RIGHT_POD)),
        // the 1610 merge: the two new rooms take the Talents room's study box (action rooms right, G2) until their own pass
        Spec(Room.LEGACY, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.COLLECTIONS, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.PROFESSIONS, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.GROUPFINDER, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.SOCIAL, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.SETTINGS, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.CALENDAR, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.SPELLBOOK, Side.RIGHT, listOf(RIGHT_POD)),
        Spec(Room.BAGS, Side.BOTTOM_RIGHT, listOf(Box(1272, 420, 1904, 960), Box(760, 520, 1256, 820))),
        Spec(Room.CHARACTER, Side.EDGES, listOf(Box(24, 96, 104, 1000), Box(1816, 96, 1896, 1000), Box(660, 780, 1260, 1000))),
    ).associateBy { it.room }

    /** step 2: the rooms laid in a pod frame instead of the DS menu's stage (SingleMenu.stageFor / body / place; R1 and R2 "A");
     *  step 3: Bags (R4 "A": the grid pod bottom right, the tooltip beside it) */
    val ROOM_PODS: Set<Room> = setOf(Room.QUESTS, Room.MAP, Room.BAGS)

    /** the rooms built as pods so far (step 1: Chat, the chat sheet; step 2: Quests, Map; step 3: Bags); the rest stay on today's stage */
    val LIVE: Set<Room> = setOf(Room.CHAT) + ROOM_PODS

    /** [r] stands in its pod frame now ([vision]: single screen mode's vision; two screens never) */
    fun roomPod(r: Room?, vision: Boolean): Boolean = vision && r != null && r in ROOM_PODS

    /** the frame's title row (TITLE 30, its tab chips, L / R) and its hint line, base px */
    const val HEAD_H = 60
    const val FOOT_H = 54
    /** Quests: the gap between the list and the quest's card */
    const val GAP = 16

    /** the pod's frame: its glass, the title row at its top, the hint line at its foot (the spec's first box) */
    fun frame(r: Room): Box = SPECS.getValue(r).boxes[0]

    /** where the room's own view stands, base px: under the title row, over the hint line, as wide as all its boxes (Quests' card
     *  stands beside its list, on its own SHEET card; Bags' tooltip left of its grid) */
    fun content(r: Room): Box {
        val f = frame(r)
        val bs = SPECS.getValue(r).boxes
        return Box(bs.minOf { it.l }, f.t + HEAD_H, bs.maxOf { it.r }, f.b - FOOT_H)
    }

    /** the room's card beside its frame, base px (null = none): Quests' card the content's full height (the user: "Full height is
     *  fine"), Bags' tooltip its study box */
    fun card(r: Room): Box? {
        val c = SPECS.getValue(r).boxes.getOrNull(1) ?: return null
        val k = content(r)
        return if (r == Room.QUESTS) Box(c.l, k.t, c.r, k.b) else c
    }

    /** Bags: its page's width (the frame's: the bag bar, the search and the grid), right of the tooltip's column */
    fun pageW(r: Room): Int = frame(r).w

    /** the pod's frame reaches down into the DS menu's band (Bags): in the room the band shows the swirl hub only, never the ring of
     *  rooms over the pod (SingleMenuView; ZL / ZR still step rooms) */
    fun overBand(r: Room): Boolean = frame(r).b > SingleMenu.BAND_TOP

    /** Quests: the list's width in the pod (the list's glass is the frame's); the card from [GAP] beyond it */
    fun listW(r: Room): Int = frame(r).w

    /** the frame's title row: the room's name, a count beside it, its tab chips (the lit one, the cursor on the row), the room's note */
    data class Head(val title: String, val count: String? = null, val tabs: List<String> = emptyList(), val lit: Int = 0,
                    val onTabs: Boolean = false, val note: String? = null, val noteOk: Boolean = true)

    /** the hint line: B (Back, or the game in a fight: B goes straight back to it), and L / R while the room has tabs. Glyph names "B",
     *  "L", "R" (the view draws the player's own button set) */
    fun hints(h: Head?, fight: Boolean): List<Pair<String, String>> = buildList {
        add("B" to (if (fight) "Game" else "Back"))
        if (h != null && h.tabs.size > 1) { add("L" to ""); add("R" to "Tabs") }
    }

    /** G3: the rooms that open in a fight */
    val FIGHT: Set<Room> = setOf(Room.BAGS, Room.SPELLBOOK, Room.CHARACTER)

    /** G3: [r] may open now ([fight]: the player is in one); Home always (B goes Home) */
    fun opensInFight(r: Room, fight: Boolean): Boolean = !fight || r == Room.HOME || r in FIGHT

    /** the hint a refused room shows */
    const val FIGHT_NO = SingleScreen.NOT_FIGHT

    /** ZL / ZR (SingleMenu.step) in a fight: the next room that opens, skipping the refused ones (null = none that way) */
    fun step(order: List<Room>, r: Room, dir: Int, fight: Boolean): Room? {
        var at = r
        while (true) {
            val n = SingleMenu.step(order, at, dir) ?: return null
            if (opensInFight(n, fight)) return n
            at = n
        }
    }

    /** the Chat room routes to the chat sheet (single screen mode's round 2 on; a whisper and Edit filters keep the room: the game's
     *  chat box cannot be typed into with a "/") */
    fun chatToSheet(single: Boolean, round2: Boolean, keepRoom: Boolean): Boolean = single && round2 && !keepRoom

    /** a docks sheet of [kind] that is a pod (G4's rule, not "every dock goes"): the chat sheet, and the map sheet since the docks pass
     *  (the user, 2026-12-06: "Map sheet: Yes, same rule") */
    fun sheetIsPod(kind: String?): Boolean = kind == "chat" || kind == "map"

    /** a pod's own pieces (never stepped back) */
    fun own(kind: String): Set<Piece> = setOf(if (kind == "map") Piece.MAP else Piece.CHAT, Piece.SHEET, Piece.TALK)

    /** G4: the docks the pod's [pod] boxes cover (the rest stay live); [own] never */
    fun covered(pod: List<Box>, docks: Map<Piece, Box?>, own: Set<Piece>): Set<Piece> =
        docks.filter { (k, b) -> b != null && k !in own && pod.any { it.hits(b) } }.keys

    /** a sheet pod's covered docks in plan [p] (its grown chat or map and its own piece - the chips' head, the map's side column - as
     *  SinglePlayLayout.sheet lays them) */
    fun coveredBy(kind: String, p: SinglePlayLayout.Plan): Set<Piece> {
        if (!sheetIsPod(kind)) return emptySet()
        return covered(listOfNotNull(if (kind == "map") p.map else p.chat, p.sheet), p.boxes(), own(kind))
    }

    // ---------------------------------------------------------------- the docks behind ROOM pods (the docks pass, before step 3)
    //
    // The user, 2026-12-06: "When a pod room opens, only the docks the pod covers fade, and the rest stay live. That includes Quests A's
    // corner minimap, which stays and shows the quest's area." The play docks stay up under a room pod; the docks its frame, its card and
    // the DS menu's band (the ring of rooms under it) cover step back, the rest stay live and take touch.

    /** a [b] on the 1920 x 1080 base as a [w] x [h] screen's px (the menu's scale: by height, centred; SingleMenu's Screen) */
    fun px(b: Box, w: Int, h: Int): Box {
        val k = if (h > 0) h / 1080f else 1f
        val dx = (w - 1920 * k) / 2f
        return Box(Math.round(b.l * k + dx), Math.round(b.t * k), Math.round(b.r * k + dx), Math.round(b.b * k))
    }

    /** the DS menu's band under a room (its ring of rooms, the hint line): from SingleMenu.BAND_TOP to the screen's foot */
    val BAND = Box(0, SingleMenu.BAND_TOP.toInt(), 1920, 1080)

    /** room pod [r]'s own surface on a [w] x [h] screen: its frame and its card (Quests' beside the list, Bags' tooltip) */
    fun surface(r: Room, w: Int, h: Int): List<Box> = listOfNotNull(frame(r), card(r)).map { px(it, w, h) }

    /** G4 for a room pod: the docks [r]'s surface or the menu's band cover, in plan [p] on a [w] x [h] screen (never a sheet's pieces) */
    fun coveredByRoom(r: Room, p: SinglePlayLayout.Plan, w: Int, h: Int): Set<Piece> =
        covered(surface(r, w, h) + px(BAND, w, h), p.boxes(), emptySet())

    /**
     * THE FADE (the user, 2026-12-06: "Add a fade"): the covered docks fade out and back with the pod's own open and close, the same
     * timing - a room pod opening (the DS menu's unfold, SingleMenu.UNFOLD_MS), one pod to the next (its slide), the pod closing to the
     * game (its fold and drop); a sheet with its own grow / shrink ([glideMs], the docks' glide), else the unfold / fold by direction
     * ([out]: stepping back)
     */
    fun fadeMs(wasPod: Room?, pod: Room?, glideMs: Long?, out: Boolean): Long = when {
        wasPod == null && pod != null -> SingleMenu.ms(SingleMenu.Move.RISE_UNFOLD)
        wasPod != null && pod != null -> if (wasPod != pod) SingleMenu.ms(SingleMenu.Move.SLIDE) else SingleMenu.ms(SingleMenu.Move.UNFOLD)
        wasPod != null -> SingleMenu.ms(SingleMenu.Move.FOLD_DROP)
        glideMs != null -> glideMs
        else -> if (out) SingleMenu.UNFOLD_MS else SingleMenu.FOLD_MS
    }

    /** a covered dock that would draw OVER its pod: its alpha [UNDER_A] instead of [STEP_A] */
    const val UNDER_A = 0f

    /**
     * Which covered docks would draw over their pod. Every dock is a window of its own (fork/SingleSub: a Dialog, added the first time
     * it shows and stacked in that order ever after), every one ABOVE the top window, so:
     *  - a ROOM pod (drawn in the top window): the docks over its surface ([coveredByRoom] minus the band's alone) - the band's (the
     *    cast cluster, the swirl) step back over the ring as before;
     *  - a SHEET pod (its own SHEET window, the grown chat / map in theirs): a covered dock first shown after the sheet's window and
     *    after the grown piece's ([made]: the order the dock windows were first shown).
     */
    fun drawsOver(k: Piece, made: List<Piece>, sheet: String?, overSurface: Boolean): Boolean {
        if (sheet == null) return overSurface
        val i = made.indexOf(k)
        if (i < 0) return true                                           // (made after everything already shown)
        val grown = if (sheet == "map") Piece.MAP else Piece.CHAT
        return listOf(Piece.SHEET, grown).any { val j = made.indexOf(it); j >= 0 && i > j }
    }
}
