package com.jrees.wowcompanion

import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/**
 * SINGLE SCREEN MODE, THE DOCKS BEHIND ROOM PODS (the pass before step 3; the user, 2026-12-06: "When a pod room opens, only the docks
 * the pod covers fade, and the rest stay live. That includes Quests A's corner minimap, which stays and shows the quest's area." and
 * "Map sheet: Yes, same rule"): the REAL Home lent to the REAL SingleDocks (SinglePlayStage) with round 2's baked layout -
 *  - Quests' pod: the minimap and the quest card dock live (whole, touch); the docks under the list step out (they would draw over it);
 *    the swirl and the cluster under the DS menu's band step back to 18 % as behind a room before; none of the covered take touch;
 *  - Map's pod: the minimap under it out, the party list live (the chat under the menu's band at 18 %);
 *  - the map sheet: only the docks it covers step back, and none of them shows over the sheet's windows (the stacking check);
 *  - Home's hand-back: a pod room keeps the minimap lent and docked ([HomeView.giveBack] keepMap), any other room takes it back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SinglePodDocksTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() { SingleLayout.reset(); SingleVision.on = true; SingleVision.round2 = true }
    @After fun down() {
        SingleLayout.reset(); SingleVision.on = false; SingleVision.round2 = false
        PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)
    private fun baked(): SingleLayout.Doc =
        SingleLayout.parse(docFile("companion/app/src/main/assets/companion/single_layout_default.json").readText())!!

    private fun stage(): SinglePlayStage {
        val d = baked(); SingleLayout.baked = d; SingleLayout.live = d
        return SinglePlayStage(app, partyOn = true, castBar = true)
    }

    private fun alpha(s: SinglePlayStage, k: Piece): Float = when (k) {
        Piece.MAP -> s.docks.map.alpha; Piece.CHAT -> s.docks.chat.alpha; Piece.PARTY -> s.docks.party.alpha
        Piece.QUEST -> s.docks.quest.alpha; Piece.CAST -> s.docks.castBar.alpha
        else -> error("no slot view for $k here")
    }

    private fun live(s: SinglePlayStage, k: Piece, why: String) {
        assertNotNull("$why: $k laid", s.docks.boxNow(k))
        assertFalse("$why: $k not stepped back", k in s.docks.podStep)
        assertEquals("$why: $k whole", 1f, alpha(s, k), 0f)
        assertTrue("$why: $k takes touch", s.sub(k)!!.touch)
    }

    @Test fun onlyTheCoveredDocksFadeBehindARoomPod() {
        val s = stage()
        s.play(Arr.OUT); s.settle(30)
        for (k in listOf(Piece.MAP, Piece.CHAT, Piece.PARTY, Piece.CAST)) live(s, k, "playing")

        // ---- Quests A: the corner minimap stays (and the quest card dock); the list covers the chat and the party list
        s.play(Arr.OUT, pod = Room.QUESTS); s.settle(30)
        live(s, Piece.MAP, "Quests")
        if (s.docks.boxNow(Piece.QUEST) != null) live(s, Piece.QUEST, "Quests")
        val surf = SinglePod.surface(Room.QUESTS, 1920, 1080)
        for (k in listOf(Piece.CHAT, Piece.PARTY)) {
            assertTrue("Quests covers $k", k in s.docks.podStep)
            // over the list or the card: out (its window would draw over the pod); under the menu's band alone: 18 % as before
            val over = surf.any { it.hits(s.docks.boxNow(k)!!) }
            assertEquals("$k out exactly when it stands over the pod's surface", over, k in s.docks.podUnder)
            assertEquals("$k's alpha", if (over) SinglePod.UNDER_A else SinglePod.STEP_A, alpha(s, k), 0f)
            assertFalse("$k takes no touch", s.sub(k)!!.touch)
        }
        assertTrue("the party list stands under the list: out", Piece.PARTY in s.docks.podUnder)
        // the band's: the cluster steps back to 18 % (as behind a room before), no touch
        assertTrue(Piece.CAST in s.docks.podStep); assertFalse(Piece.CAST in s.docks.podUnder)
        assertEquals(SinglePod.STEP_A, alpha(s, Piece.CAST), 0f)
        assertFalse(s.sub(Piece.CAST)!!.touch)
        assertTrue(Piece.BTN_R in s.docks.podStep)
        // every covered dock is under the pod's surface or the band; every other laid dock is live
        val cover = SinglePod.surface(Room.QUESTS, 1920, 1080) + SinglePod.px(SinglePod.BAND, 1920, 1080)
        for (k in Piece.values()) s.docks.boxNow(k)?.let { b -> assertEquals("$k", cover.any { it.hits(b) }, k in s.docks.podStep) }

        // ---- Map: its corner covers the minimap; the chat and the party list live
        s.play(Arr.OUT, pod = Room.MAP); s.settle(30)
        assertTrue(Piece.MAP in s.docks.podUnder); assertEquals(SinglePod.UNDER_A, alpha(s, Piece.MAP), 0f)
        assertFalse(s.sub(Piece.MAP)!!.touch)
        live(s, Piece.PARTY, "Map")
        // the chat at the bottom left stands under the DS menu's band (the ring of rooms): 18 %, as behind a room before
        val mCover = SinglePod.surface(Room.MAP, 1920, 1080) + SinglePod.px(SinglePod.BAND, 1920, 1080)
        for (k in Piece.values()) s.docks.boxNow(k)?.let { b -> assertEquals("Map: $k", mCover.any { it.hits(b) }, k in s.docks.podStep) }

        // ---- back to the game: every dock whole again
        s.play(Arr.OUT); s.settle(30)
        assertTrue(s.docks.podStep.isEmpty()); assertTrue(s.docks.podUnder.isEmpty())
        for (k in listOf(Piece.MAP, Piece.CHAT, Piece.PARTY, Piece.CAST)) live(s, k, "back to play")

        // ---- in a fight the same rule (Quests never opens in one - G3 - but the rule holds whatever the arrangement)
        s.play(Arr.IN, pod = Room.QUESTS); s.settle(30)
        live(s, Piece.MAP, "Quests, fight arrangement")
        s.docks.close()
    }

    @Test fun theMapSheetFollowsTheSameRuleAndNothingDrawsOverIt() {
        val s = stage()
        s.play(Arr.OUT); s.settle(30)
        assertTrue("the map module opens", s.home.openMapModule()); s.settle(30)
        s.play(Arr.OUT, sheet = "map"); s.settle(30)
        assertEquals(SingleVision.R2_MAP_SHEET, s.docks.boxNow(Piece.MAP))
        assertEquals(SingleVision.R2_MAP_SIDE, s.docks.boxNow(Piece.SHEET))
        // only the covered docks step back - nothing is left out by the sheet any more
        val p = s.docks.plan!!
        for (k in Piece.values()) if (k !in SinglePod.own("map")) s.docks.boxNow(k)?.let { b ->
            assertEquals("$k steps back exactly when the sheet covers it", b.hits(p.map) || b.hits(p.sheet!!), k in s.docks.podStep) }
        assertTrue("the map sheet covers some docks", s.docks.podStep.isNotEmpty())
        // THE STACKING CHECK: the dock windows stack in the order first shown (fork/SingleSub); a covered dock above the grown map's or the
        // side column's window is out (it would draw over the sheet), one under both stays at 18 %
        val made = s.docks.made
        val sheetAt = listOf(Piece.MAP, Piece.SHEET).map { made.indexOf(it) }
        assertTrue("the sheet's windows were shown", sheetAt.all { it >= 0 })
        for (k in s.docks.podStep) {
            val above = made.indexOf(k).let { i -> i < 0 || sheetAt.any { i > it } }
            assertEquals("$k over the sheet = out", above, k in s.docks.podUnder)
            if (k in listOf(Piece.CHAT, Piece.PARTY, Piece.CAST, Piece.QUEST))
                assertEquals("$k's alpha", if (above) SinglePod.UNDER_A else SinglePod.STEP_A, alpha(s, k), 0f)
            assertFalse("$k takes no touch", s.sub(k)!!.touch)
        }
        // the minimap's window is the first a play lays: every covered dock stands above it, so none shows over the map sheet
        assertEquals(Piece.MAP, made.first())
        assertEquals(s.docks.podStep, s.docks.podUnder)
        s.play(Arr.OUT); s.settle(30)
        assertTrue(s.docks.podStep.isEmpty())
        s.docks.close()
    }

    @Test fun homeKeepsTheMinimapForAPodRoom() {
        val s = stage()
        s.home.borrow()                                                    // (the stage borrowed once already: a no-op for the map)
        s.play(Arr.OUT); s.settle(30)
        assertSame("the minimap in its dock", s.docks.map, s.map.parent)
        // a pod room opens (CompanionHost.show: giveBack(keepMap = true)): the minimap stays docked and compact
        s.home.giveBack(keepMap = true)
        assertSame("still docked", s.docks.map, s.map.parent)
        assertTrue("still the small map", s.map.compact)
        s.play(Arr.OUT, pod = Room.QUESTS); s.settle(30)
        assertSame(s.docks.map, s.map.parent)
        // the quest picked in the pod's list: the minimap draws its area (display only), 0 = the map's own focus again
        s.map.roomQuest = 33; s.draw().recycle()
        assertEquals(33, s.map.roomQuest)
        s.map.roomQuest = 0
        // any other room: the minimap goes home with the rest
        s.home.giveBack()
        assertSame("back with its room", s.holder, s.map.parent)
        assertFalse(s.map.compact)
        // a pod room after it: lent again and docked by the play wiring
        s.home.keepMapForPod()
        assertTrue(s.map.compact)
        s.play(Arr.OUT, pod = Room.QUESTS); s.settle(30)
        assertSame("docked again round the pod", s.docks.map, s.map.parent)
        s.home.reclaimFromDocks(); s.home.giveBack()
        assertSame(s.holder, s.map.parent)
        s.docks.close()
    }
    @Test fun theCoveredDocksFadeWithThePod() {
        // the user: "Add a fade" - out with the pod's unfold, back with its fold and drop, the same timing (SinglePod.fadeMs)
        val s = stage()
        s.play(Arr.OUT); s.settle(30)
        assertEquals(1f, alpha(s, Piece.PARTY), 0f)
        s.play(Arr.OUT, pod = Room.QUESTS)
        assertEquals("the fade starts where the dock stood", 1f, alpha(s, Piece.PARTY), 0f)
        assertTrue("a fade under way", s.docks.fading)
        assertEquals("the pod's unfold timing", SingleMenu.UNFOLD_MS, s.docks.fadeMsNow)
        assertFalse("no touch from the start", s.sub(Piece.PARTY)!!.touch)
        s.settle(30)
        assertEquals(SinglePod.UNDER_A, alpha(s, Piece.PARTY), 0f)
        assertEquals("the live minimap never fades", 1f, alpha(s, Piece.MAP), 0f)
        // back to the game: the covered docks fade back in over the fold and drop
        s.play(Arr.OUT)
        assertEquals("back from where it stood", SinglePod.UNDER_A, alpha(s, Piece.PARTY), 0f)
        assertTrue(s.docks.fading)
        assertEquals("the pod's fold and drop timing", SingleMenu.ms(SingleMenu.Move.FOLD_DROP), s.docks.fadeMsNow)
        s.settle(30)
        assertEquals(1f, alpha(s, Piece.PARTY), 0f)
        // the map sheet: the same fade, on the sheet's own grow
        assertTrue(s.home.openMapModule()); s.settle(30)
        s.play(Arr.OUT, animate = true, sheet = "map")
        assertEquals(1f, alpha(s, Piece.PARTY), 0f)
        s.settle(30)
        if (Piece.PARTY in s.docks.podStep) assertEquals(SinglePod.UNDER_A, alpha(s, Piece.PARTY), 0f)
        s.docks.close()
    }
}
