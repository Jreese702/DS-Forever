package com.jrees.wowcompanion

import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import com.jrees.wowcompanion.SinglePod.Side
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SINGLE SCREEN MODE, THE POD FRAME (rollout step 1; the user's answers on the rooms study, 2026-12-06):
 *  - G1: the game behind a pod dimmed 0.12 (the chat sheet, the map sheet, the Quests and Map pods)
 *  - G2: per room, by content: lists and pages left, action rooms right
 *  - G3: in a fight only Bags, the Spellbook and Character open (a pick refused with a hint; ZL / ZR skip the rest)
 *  - G4: only the docks a pod covers step back (18 %, no touch); the rest stay live
 *  - Chat is the first pod: the Chat room routes to the chat sheet (a whisper and Edit filters keep the room)
 * Two screens: nothing changes (every hook is gated on single screen mode).
 */
class SinglePodTest {
    private fun src(name: String): String {
        val rel = "companion/app/src/main/java/com/jrees/wowcompanion/$name"
        return listOf(File(rel), File("../$rel"), File("../../$rel")).first { it.isFile }.readText()
    }

    @After fun reset() { SingleVision.round2 = false }

    @Test fun g1TheLightDim() {
        assertEquals(0.12f, SinglePod.DIM, 0f)
        SingleVision.round2 = true
        val chat = SingleLook.of(SingleLook.In(sheet = "chat"), vision = true)
        assertEquals("chat", chat.sheet); assertEquals(SingleLook.Frame.FULL, chat.frame); assertEquals(0.12f, chat.dim, 0f)
        assertTrue(chat.docks); assertFalse("the game keeps its touches round the pod", chat.touchable)
        // step 2: the map sheet goes with the Map pod - 0.12 too
        assertEquals(SinglePod.DIM, SingleLook.of(SingleLook.In(sheet = "map"), vision = true).dim, 0f)
        assertNull("two screens: no sheet", SingleLook.of(SingleLook.In(sheet = "chat"), vision = false).sheet)
    }

    @Test fun g2EveryRoomHasItsSide() {
        for (r in Room.values()) if (r != Room.HOME) {
            val s = SinglePod.SPECS[r]
            assertTrue("$r has a pod", s != null && s.boxes.isNotEmpty())
            for (b in s!!.boxes) assertTrue("$r: $b on the screen", b.inside(SinglePlayLayout.BASE_W, SinglePlayLayout.BASE_H))
            // never the full screen (the user's Q1): every box under half the screen
            assertTrue("$r: no full-screen stage", s.boxes.sumOf { it.area } < SinglePlayLayout.BASE_W.toLong() * SinglePlayLayout.BASE_H / 2)
        }
        val left = setOf(Room.QUESTS, Room.CONTROLLER, Room.MACROS, Room.CHAT)
        val right = setOf(Room.TALENTS, Room.PROFESSIONS, Room.GROUPFINDER, Room.SOCIAL, Room.SETTINGS, Room.CALENDAR, Room.SPELLBOOK)
        for (r in left) {
            assertEquals(r.name, Side.LEFT, SinglePod.SPECS.getValue(r).side)
            assertTrue("$r stands left", SinglePod.SPECS.getValue(r).boxes[0].l < SinglePlayLayout.BASE_W / 2 - SinglePod.SPECS.getValue(r).boxes[0].w / 2)
        }
        for (r in right) {
            assertEquals(r.name, Side.RIGHT, SinglePod.SPECS.getValue(r).side)
            assertTrue("$r stands right", SinglePod.SPECS.getValue(r).boxes[0].l > SinglePlayLayout.BASE_W / 2)
        }
        assertEquals(Side.CORNER, SinglePod.SPECS.getValue(Room.MAP).side)
        assertEquals(Side.BOTTOM_RIGHT, SinglePod.SPECS.getValue(Room.BAGS).side)
        assertEquals(Side.EDGES, SinglePod.SPECS.getValue(Room.CHARACTER).side)
        // Chat's pod is the chat sheet itself
        assertEquals(SingleVision.R2_CHAT_HEAD.union(SingleVision.R2_CHAT_SHEET), SinglePod.SPECS.getValue(Room.CHAT).boxes.single())
        assertEquals(setOf(Room.CHAT, Room.QUESTS, Room.MAP, Room.BAGS), SinglePod.LIVE)
    }

    @Test fun g3OnlyTheFightRoomsInAFight() {
        for (r in Room.values()) assertTrue("$r out of a fight", SinglePod.opensInFight(r, fight = false))
        val open = Room.values().filter { SinglePod.opensInFight(it, fight = true) }.toSet()
        assertEquals(setOf(Room.HOME, Room.BAGS, Room.SPELLBOOK, Room.CHARACTER), open)
        // ZL / ZR in a fight skip the refused rooms; out of a fight the row's own step
        val order = listOf(Room.HOME, Room.BAGS, Room.QUESTS, Room.MAP, Room.SPELLBOOK, Room.TALENTS, Room.CHARACTER, Room.SETTINGS)
        assertEquals(Room.SPELLBOOK, SinglePod.step(order, Room.BAGS, 1, fight = true))
        assertEquals(Room.CHARACTER, SinglePod.step(order, Room.SPELLBOOK, 1, fight = true))
        assertNull("nothing past Character in a fight", SinglePod.step(order, Room.CHARACTER, 1, fight = true))
        assertEquals(Room.BAGS, SinglePod.step(order, Room.SPELLBOOK, -1, fight = true))
        assertEquals(Room.QUESTS, SinglePod.step(order, Room.BAGS, 1, fight = false))
        assertEquals(SingleMenu.step(order, Room.TALENTS, -1), SinglePod.step(order, Room.TALENTS, -1, fight = false))
    }

    @Test fun g4OnlyTheCoveredDocksStepBack() {
        assertEquals(SingleVision.controllerAlpha(SingleVision.State.ROOM), SinglePod.STEP_A, 0f)
        // the rule itself: a box the pod meets steps back, one it misses stays, the pod's own pieces never
        val pod = listOf(Box(0, 0, 100, 100))
        val docks = mapOf(Piece.MAP to Box(500, 0, 600, 100), Piece.PARTY to Box(50, 50, 150, 150), Piece.CHAT to Box(0, 0, 100, 100),
            Piece.QUEST to null)
        assertEquals(setOf(Piece.PARTY), SinglePod.covered(pod, docks, SinglePod.own("chat")))
        // the chat pod on the real plans: the minimap and the right-hand cluster stay live, out of a fight and in one
        SingleVision.round2 = true
        for (arr in Arr.values()) {
            val p = SinglePlayLayout.sheet(SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true), "chat")
            val step = SinglePod.coveredBy("chat", p)
            assertFalse("$arr: the map stays live", Piece.MAP in step)
            assertFalse("$arr: the swirl stays live", Piece.BTN_R in step)
            assertFalse("$arr: the pod's own pieces", Piece.CHAT in step || Piece.SHEET in step || Piece.TALK in step)
            for (k in step) assertTrue("$arr: $k is under the pod", p.box(k)!!.hits(p.chat) || p.box(k)!!.hits(p.sheet!!))
            for ((k, b) in p.boxes()) if (b != null && k !in SinglePod.own("chat") && (b.hits(p.chat) || b.hits(p.sheet!!)))
                assertTrue("$arr: $k is covered, so it steps back", k in step)
        }
        // the docks pass: the map sheet is a pod too ("Map sheet: Yes, same rule") - only the docks its grown map and side column cover
        assertTrue(SinglePod.sheetIsPod("map")); assertTrue(SinglePod.sheetIsPod("chat")); assertFalse(SinglePod.sheetIsPod(null))
        for (arr in Arr.values()) {
            val p = SinglePlayLayout.sheet(SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true), "map")
            val step = SinglePod.coveredBy("map", p)
            assertFalse("$arr: the map sheet's own pieces", Piece.MAP in step || Piece.SHEET in step || Piece.TALK in step)
            for ((k, b) in p.boxes()) if (b != null && k !in SinglePod.own("map"))
                assertEquals("$arr: $k steps back exactly when the map sheet covers it", b.hits(p.map) || b.hits(p.sheet!!), k in step)
        }
    }

    @Test fun chatRoutesToItsPod() {
        assertTrue(SinglePod.chatToSheet(single = true, round2 = true, keepRoom = false))
        assertFalse("a whisper / Edit filters keep the room", SinglePod.chatToSheet(single = true, round2 = true, keepRoom = true))
        assertFalse("two screens: the Chat room as ever", SinglePod.chatToSheet(single = false, round2 = false, keepRoom = false))
        assertFalse(SinglePod.chatToSheet(single = false, round2 = true, keepRoom = false))
    }

    // ---------------------------------------------------------------- step 2: the pod frame for rooms; Quests and Map (R1 / R2 "A")

    @After fun visionOff() { SingleVision.on = false }

    @Test fun step2QuestsAndMapStandInTheirPods() {
        SingleVision.on = true
        val s = SinglePlayLayout.BASE_W / 1920f
        // Quests A: the list pod on the left (560 wide), the card beside it; the frame's title row and hint line round the room's view
        val q = SingleMenu.stageFor(Room.QUESTS)
        assertEquals(SingleMenu.Box(16f, 16f, 576f, 760f), q)
        assertEquals(SingleMenu.Box(16f, 76f, 1032f, 706f), SingleMenu.body(r = Room.QUESTS))
        val qp = SingleMenu.place(Room.QUESTS)
        assertEquals("true size: nothing shrunk", 1f, qp.k * s, 0f)
        assertEquals(1016, qp.colW); assertEquals(630, qp.cut)
        assertEquals("the column keeps its bar's height under the page", 630 + SingleMenu.COLUMN_H - SingleMenu.ROOM_H, qp.colH)
        assertEquals(SingleMenu.Box(16f, 76f, 1032f, 706f), qp.drawn)
        assertEquals(560, SinglePod.listW(Room.QUESTS))
        // Map A: the corner map grown in place, top right (864 wide), the map 16:9 under its title row
        assertEquals(SingleMenu.Box(1040f, 16f, 1904f, 640f), SingleMenu.stageFor(Room.MAP))
        val mp = SingleMenu.place(Room.MAP)
        assertEquals(864, mp.colW); assertEquals(510, mp.cut)
        assertEquals(SingleMenu.Box(1040f, 76f, 1904f, 586f), mp.drawn)
        // a wider screen: the same boxes, centred (the stage's own rule)
        val wq = SingleMenu.place(Room.QUESTS, 2400, 1080)
        assertEquals(1016, wq.colW); assertEquals(16f + 240f, wq.x, 0.01f)
        // every other room keeps today's stage
        for (r in Room.values()) if (r !in SinglePod.ROOM_PODS && r != Room.HOME) {
            assertEquals("$r keeps its stage", SingleMenu.ROOM_H, SingleMenu.place(r).cut)
            assertFalse(SinglePod.roomPod(r, true))
        }
        assertEquals(SingleMenu.stageBase(), SingleMenu.stageFor(Room.SETTINGS))
    }

    @Test fun step2TwoScreensAndTheOldStageNeverChange() {
        SingleVision.on = false
        for (r in SinglePod.ROOM_PODS) assertFalse(SinglePod.roomPod(r, SingleVision.on))
        for (r in listOf(Room.QUESTS, Room.MAP)) {                     // (Bags' two-screen stage is the wide one: step3)
            assertFalse(SinglePod.roomPod(r, SingleVision.on))
            assertEquals(SingleMenu.stageBase(), SingleMenu.stageFor(r))
            assertEquals(SingleMenu.ROOM_H, SingleMenu.place(r).cut)
            assertEquals(SingleMenu.PANEL_W, SingleMenu.place(r).colW)
        }
    }

    @Test fun step2TheDimBehindAPodRoom() {
        // G1: 0.12 behind Quests and Map; every other room keeps the stage's 0.40; the row alone its 0.30
        for (r in listOf("QUESTS", "MAP")) assertEquals(r, SinglePod.DIM, SingleLook.of(SingleLook.In(room = r), vision = true).dim, 0f)
        for (r in listOf("SPELLBOOK", "SETTINGS", "TALENTS")) assertEquals(r, SingleVision.DIM_ROOM, SingleLook.of(SingleLook.In(room = r), vision = true).dim, 0f)
        assertEquals(SingleVision.DIM_MENU, SingleLook.of(SingleLook.In(menuRow = true), vision = true).dim, 0f)
        // two screens: the look as ever
        assertEquals(SingleLook.of(SingleLook.In(room = "QUESTS")).dim, SingleLook.of(SingleLook.In(room = "QUESTS"), vision = false).dim, 0f)
        // G3 still holds: neither pod opens in a fight
        assertFalse(SinglePod.opensInFight(Room.QUESTS, fight = true)); assertFalse(SinglePod.opensInFight(Room.MAP, fight = true))
    }

    @Test fun step2TheFramesHead() {
        val h = SinglePod.Head("Quests", "12 / 25", listOf("Quests", "Polestar"), lit = 1)
        assertEquals(listOf("B" to "Back", "L" to "", "R" to "Tabs"), SinglePod.hints(h, fight = false))
        assertEquals(listOf("B" to "Game"), SinglePod.hints(SinglePod.Head("Map"), fight = true))
        assertEquals(listOf("B" to "Back"), SinglePod.hints(SinglePod.Head("Quests", tabs = listOf("Quests")), fight = false))
        assertEquals(listOf("B" to "Back"), SinglePod.hints(null, fight = false))
    }

    @Test fun step2Wired() {
        val menu = src("SingleMenu.kt")
        assertTrue(menu.contains("if (SinglePod.roomPod(r, SingleVision.on)) return fb(SinglePod.frame(r!!))"))
        assertTrue(menu.contains("if (SinglePod.roomPod(r, SingleVision.on)) return s.px(fb(SinglePod.content(r!!)))"))
        val view = src("SingleMenuView.kt")
        assertTrue("the pod draws its own frame", view.contains("if (pr != null && SinglePod.roomPod(pr, SingleVision.on)) { drawPod(c, pr, r, s, grown, alpha, fight); return }"))
        assertTrue("the row leaves B / Tabs to the pod's hint line", view.contains("if (r0 != null && SinglePod.roomPod(r0, SingleVision.on)) {"))
        val host = src("CompanionHost.kt")
        assertTrue(host.contains("menuPod(if (SinglePod.roomPod(room, SingleVision.on)) room else null)"))
        assertTrue("the column is cut at the pod's foot", host.contains("col.clipBounds = android.graphics.Rect(0, 0, place.colW, place.cut)"))
        
        val quests = src("QuestsView.kt")
        assertTrue("the page as ever off the pod", quests.contains("if (!pod) c.drawColor(Theme.ink)"))
        assertTrue(quests.contains("splitX = if (pod) podList else floor(w * 0.57f)"))
        assertTrue(quests.contains("UiKit.glass(c, RectF(splitX + SinglePod.GAP, bodyTop, w, h), SingleVision.Surface.SHEET)"))
    }

    @Test fun wiredInTheHostAndTheDocks() {
        val host = src("CompanionHost.kt")
        // the Chat room -> the chat sheet, gated on single screen mode; the whispers and Edit filters keep the room
        assertTrue(host.contains("SinglePod.chatToSheet(single != null, SingleVision.round2, chatKeepRoom)"))
        assertTrue("show keeps its signature (the lifecycle tests reach it)", host.contains("private fun show(r: Room, byB: Boolean = false, motion0: Boolean = true, adopt: Boolean = false) {"))
        // issue 712: the Bags and Quests "Link in Chat" picks open the room as well (6 whisper / Edit routes + 2 link routes)
        assertEquals("every whisper route, Edit filters and the link picks keep the room", 8, Regex("showChatRoom\\(\\); chatView").findAll(host).count())
        // G3 at the pick (single screen mode's vision only) and at ZL / ZR
        assertTrue(host.contains("if (podFightNo(r)) { single?.hint(SinglePod.FIGHT_NO, 2500L)"))
        assertTrue(host.contains("single != null && SingleVision.on && !SinglePod.opensInFight(r,"))
        assertTrue(host.contains("SinglePod.step(SingleMenu.order(strip.order), room, if (right) 1 else -1, fight)"))
        // the pod's FULL frame does not take the docks away
        assertTrue(host.contains("l?.frame == SingleLook.Frame.FULL && !SinglePod.sheetIsPod(l?.sheet) && pod == null"))
        val docks = src("SingleDocks.kt")
        assertTrue(docks.contains("SinglePod.coveredBy(it, p)"))
        assertTrue(docks.contains("if (SinglePod.sheetIsPod(it)) emptySet() else SinglePlayLayout.sheetHides(it)"))
        assertTrue(docks.contains("s.touchable(k !in podStep)"))
        assertTrue(docks.contains("if (k !in podStep) 1f else if (k in podUnder) SinglePod.UNDER_A else SinglePod.STEP_A"))
        assertTrue("the step is part of the arrangement's sameness", docks.contains("hide == off && step == podStep"))
    }
    // ---------------------------------------------------------------- the docks behind room pods (the pass before step 3)

    @Test fun roomPodsKeepThePlayDocks() {
        // a pod room's look keeps the docks up (0.12 behind it); every other room as before (no docks); two screens never
        for (r in listOf("QUESTS", "MAP")) SingleLook.of(SingleLook.In(room = r), vision = true).let { l ->
            assertTrue("$r keeps the docks", l.docks); assertEquals(SingleLook.Root.ROOM, l.root); assertEquals(SinglePod.DIM, l.dim, 0f) }
        for (r in listOf("SPELLBOOK", "SETTINGS", "CHAT")) assertFalse("$r: no docks", SingleLook.of(SingleLook.In(room = r), vision = true).docks)
        assertFalse("two screens", SingleLook.of(SingleLook.In(room = "QUESTS"), vision = false).docks)
    }

    @Test fun onlyTheDocksARoomPodCoversStepBack() {
        SingleVision.round2 = true
        assertEquals(Box(16, 16, 576, 760), SinglePod.px(Box(16, 16, 576, 760), 1920, 1080))
        assertEquals(Box(8, 8, 288, 380), SinglePod.px(Box(16, 16, 576, 760), 960, 540))
        assertEquals("the band: from the menu's band top to the foot", Box(0, 820, 1920, 1080), SinglePod.BAND)
        for (arr in Arr.values()) for (party in listOf(true, false)) {
            val p = SinglePlayLayout.plan(arr, partyMode = party, castBtn = true, vision = true, questH = 120)
            val tag = "$arr party=$party"
            // Quests A: the list left and its card beside it - the corner minimap and the quest card dock stay live
            val q = SinglePod.coveredByRoom(Room.QUESTS, p, 1920, 1080)
            assertFalse("$tag: the corner minimap stays live beside Quests", Piece.MAP in q)
            assertTrue("$tag: the chat under the list steps back", Piece.CHAT in q)
            // Map: its corner covers the minimap
            val m = SinglePod.coveredByRoom(Room.MAP, p, 1920, 1080)
            assertTrue("$tag: the Map pod covers the minimap", Piece.MAP in m)
            for (r in listOf(Room.QUESTS, Room.MAP)) {
                val c = SinglePod.coveredByRoom(r, p, 1920, 1080)
                val cover = SinglePod.surface(r, 1920, 1080) + SinglePod.BAND
                for ((k, b) in p.boxes()) if (b != null) assertEquals("$tag $r: $k", cover.any { it.hits(b) }, k in c)
            }
            // the swirl and the cluster stand in the menu's band: stepped back (as behind a room before), never out
            val surf = SinglePod.covered(SinglePod.surface(Room.QUESTS, 1920, 1080), p.boxes(), emptySet())
            assertFalse(Piece.BTN_R in surf); assertFalse(Piece.CAST in surf)
            assertTrue(Piece.BTN_R in q)
        }
    }

    @Test fun aCoveredDockNeverDrawsOverItsPod() {
        // every dock window stacks above the top window: over a ROOM pod's surface = out (UNDER_A); the band's step back to STEP_A
        assertEquals(0f, SinglePod.UNDER_A, 0f)
        assertTrue(SinglePod.drawsOver(Piece.CHAT, emptyList(), null, overSurface = true))
        assertFalse(SinglePod.drawsOver(Piece.CAST, emptyList(), null, overSurface = false))
        // a SHEET pod: the windows stack in the order first shown - a dock made before the sheet's windows stays under them (18 %), one
        // made after them would draw over the sheet (out)
        val made = listOf(Piece.MAP, Piece.CHAT, Piece.PARTY, Piece.CAST, Piece.SHEET, Piece.QUEST)
        assertFalse("made before the chat and its sheet", SinglePod.drawsOver(Piece.MAP, made, "chat", overSurface = true))
        assertTrue("made after the grown chat", SinglePod.drawsOver(Piece.PARTY, made, "chat", overSurface = true))
        assertTrue("made after the sheet", SinglePod.drawsOver(Piece.QUEST, made, "map", overSurface = false))
        assertTrue("never shown yet: it would come on top", SinglePod.drawsOver(Piece.TALK, made, "chat", overSurface = false))
        assertTrue("made after the side column's window", SinglePod.drawsOver(Piece.PARTY, listOf(Piece.SHEET, Piece.PARTY, Piece.MAP), "map", false))
        assertTrue("made after the grown map's window", SinglePod.drawsOver(Piece.PARTY, listOf(Piece.MAP, Piece.PARTY), "map", false))
        assertFalse("made before both (the sheet not shown yet: it comes on top)", SinglePod.drawsOver(Piece.PARTY, listOf(Piece.PARTY, Piece.MAP), "map", false))
    }

    @Test fun theDocksPassWired() {
        val host = src("CompanionHost.kt")
        assertTrue("Home keeps the minimap for a pod room", host.contains("homeView.giveBack(keepMap = podDocks(r))"))
        assertTrue(host.contains("private fun podDocks(r: Room): Boolean = single != null && SinglePod.roomPod(r, SingleVision.on)"))
        assertTrue(host.contains("val pod = l.docks && l.root == SingleLook.Root.ROOM && podDocks(room)"))
        assertTrue(host.contains("val play = l.docks && (room == Room.HOME || pod)"))
        assertTrue(host.contains("if (pod) homeView.keepMapForPod()"))
        assertTrue(host.contains("d.arrange(p, animate && before != null, hide, sheet = l?.sheet, pod = pod)"))
        assertTrue("the minimap fed under a pod", host.contains("if (room == Room.MAP || room == Room.HOME || podDocks(room)) mapView.update(lastMap,"))
        assertTrue("the quest's area", host.contains("mapView.roomQuest = if (pod == Room.QUESTS) questsView.podQuestId() else 0"))
        val home = src("HomeView.kt")
        assertTrue(home.contains("fun giveBack(keepMap: Boolean = false) {"))
        assertTrue(home.contains("if (keepMap) { for (l in loans.filter { it.view !== mapView }.asReversed()) giveBack(l.view); return }"))
        assertTrue(home.contains("if (lent(mapView) && !keepMap) {"))
        val map = src("MapView.kt")
        assertTrue(map.contains("val st = roomQuest.takeIf { it != 0 } ?: shownFocus()"))
        val docks = src("SingleDocks.kt")
        assertTrue(docks.contains("pod?.let { SinglePod.coveredByRoom(it, p, shell.screenW, shell.screenH) }"))
        assertTrue(docks.contains("if (was == null) { if (k !in made) made.add(k); s.shown(true) }"))
    }
    @Test fun theFadeKeepsThePodsTiming() {
        assertEquals(SingleMenu.UNFOLD_MS, SinglePod.fadeMs(null, Room.QUESTS, null, out = true))
        assertEquals(SingleMenu.SLIDE_MS, SinglePod.fadeMs(Room.QUESTS, Room.MAP, null, out = true))
        assertEquals(SingleMenu.ms(SingleMenu.Move.FOLD_DROP), SinglePod.fadeMs(Room.BAGS, null, null, out = false))
        assertEquals("a sheet: its own grow", 333L, SinglePod.fadeMs(null, null, 333L, out = true))
        assertEquals(SingleMenu.UNFOLD_MS, SinglePod.fadeMs(null, null, null, out = true))
        assertEquals(SingleMenu.FOLD_MS, SinglePod.fadeMs(null, null, null, out = false))
        val docks = src("SingleDocks.kt")
        assertTrue(docks.contains("fadeFrom(wasA, emptySet(), SinglePod.fadeMs(wasPod, pod, null, out = step.size >= wasStep.size))"))
        assertTrue(docks.contains("fadeFrom(wasA, glides.map { it.piece }.toSet(), SinglePod.fadeMs(wasPod, pod, ms, out = step.size >= wasStep.size))"))
    }

    // ---------------------------------------------------------------- step 3: Bags (R4 "A")

    @Test fun step3BagsStandsInItsCornerGrid() {
        assertTrue(Room.BAGS in SinglePod.ROOM_PODS); assertTrue(Room.BAGS in SinglePod.LIVE)
        assertTrue(SinglePod.roomPod(Room.BAGS, vision = true)); assertFalse(SinglePod.roomPod(Room.BAGS, vision = false))
        assertEquals(Side.BOTTOM_RIGHT, SinglePod.SPECS.getValue(Room.BAGS).side)
        assertEquals(Box(1272, 420, 1904, 960), SinglePod.frame(Room.BAGS))
        // the content: the tooltip's column left of the page, under the title row and over the hint line
        assertEquals(Box(760, 480, 1904, 906), SinglePod.content(Room.BAGS))
        assertEquals(632, SinglePod.pageW(Room.BAGS))
        assertEquals(Box(760, 520, 1256, 820), SinglePod.card(Room.BAGS))
        // Quests and Map as built in step 2 (the content's left is its boxes' leftmost)
        assertEquals(Box(16, 76, 1032, 706), SinglePod.content(Room.QUESTS))
        assertEquals(Box(592, 76, 1032, 706), SinglePod.card(Room.QUESTS))
        assertEquals(Box(1040, 76, 1904, 586), SinglePod.content(Room.MAP))
        assertEquals(null, SinglePod.card(Room.MAP))
        // only Bags reaches into the DS menu's band: the ring is out over it
        assertTrue(SinglePod.overBand(Room.BAGS)); assertFalse(SinglePod.overBand(Room.QUESTS)); assertFalse(SinglePod.overBand(Room.MAP))
        // G1 / G3: 0.12 behind it, and it opens in a fight; the docks stay up round it
        SingleLook.of(SingleLook.In(room = "BAGS"), vision = true).let { l -> assertEquals(SinglePod.DIM, l.dim, 0f); assertTrue(l.docks) }
        assertTrue(SinglePod.opensInFight(Room.BAGS, fight = true))
        // the menu lays it at true size in its content box, cut at the hint line
        SingleVision.on = true
        try {
            val p = SingleMenu.place(Room.BAGS)
            assertEquals(1144, p.colW); assertEquals(426, p.cut); assertEquals(1f, p.k, 0f); assertFalse(p.wideRoom)
            assertEquals(SingleMenu.Box(1272f, 420f, 1904f, 960f), SingleMenu.stageFor(Room.BAGS))
        } finally { SingleVision.on = false }
        // two screens: the wide stage as ever
        assertTrue(SingleMenu.place(Room.BAGS).wideRoom)
    }

    @Test fun step3BagsCoversOnlyItsCorner() {
        SingleVision.round2 = true
        for (arr in Arr.values()) {
            val p = SinglePlayLayout.plan(arr, partyMode = true, castBtn = true, vision = true, questH = 120)
            val c = SinglePod.coveredByRoom(Room.BAGS, p, 1920, 1080)
            assertFalse("$arr: the minimap stays live beside Bags", Piece.MAP in c)
            assertFalse("$arr: the party list stays live", Piece.PARTY in c)
            assertTrue("$arr: the cluster under the grid", Piece.CAST in c)
        }
    }

    @Test fun step3Wired() {
        val host = src("CompanionHost.kt")
        assertTrue(host.contains("m.podHead = { rm -> when (rm) { Room.QUESTS -> questsView.podHead(); Room.BAGS -> bagsView.podHead(); else -> null } }"))
        assertTrue(host.contains("bagsView.podPage = if (r == Room.BAGS) SinglePod.pageW(Room.BAGS) else 0"))
        assertTrue(host.contains("bagsView.onPodHead = { menu?.podSync() }"))
        val bags = src("BagsView.kt")
        assertTrue("the add-on's D-pad walk kept: 10 to a row", bags.contains("const val COLS = 10"))
        assertTrue("the tooltip left of the page", bags.contains("val right = width - st.podPage - SinglePod.GAP"))
        val view = src("SingleMenuView.kt")
        assertTrue("the ring out over a band pod", view.contains("val rk = rowK(i, hub) * ringK(d)"))
        assertTrue("no tap on a hidden disc", view.contains("discs().filter { ringK(it) > 0.5f }"))
    }
}
