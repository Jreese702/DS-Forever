package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import com.jrees.wowcompanion.SingleLayout.Doc
import com.jrees.wowcompanion.SingleLayout.Item
import com.jrees.wowcompanion.SingleLayout.Layout
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Box
import com.jrees.wowcompanion.SinglePlayLayout.Piece
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * SINGLE SCREEN MODE'S LAYOUT, HONOURED BY EVERY PIECE (SingleLayout; the user, 2026-11-30: "make me edit tools so that I can size
 * everything (including fonts)"): the REAL docks (SinglePlayStage: Home's own views lent to SingleDocks' windows) stand at each piece's
 * box of the layout - a test per piece that fails the moment a piece ignores it - hide when the layout hides them, glide between the Home
 * and the Combat layouts, and draw their text at the layout's size (the chat's lines, the party's names, the quest card, the breath
 * bar's label, the hint plate's words).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SingleLayoutPiecesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() = SingleLayout.reset()
    @After fun down() {
        SingleLayout.reset()
        PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun stage() = SinglePlayStage(app, partyOn = true, castBar = true)

    /** every dock piece at its own box, one piece at a time (the others the rule's) */
    @Test fun everyDockPieceStandsAtItsBoxOfTheLayout() {
        val s = stage()
        val rule = s.play(Arr.OUT, castOpen = true, rowAsk = true)
        s.settle(4)
        var i = 0
        for (part in Part.values()) {
            val piece = part.dock ?: continue
            if (piece == SinglePlayLayout.Piece.CAST_R) continue      // the vision's right cluster only (SingleVisionShotsTest.theVisionBuilt)
            val b = Box(200 + 24 * i, 120 + 16 * i, 200 + 24 * i + 360, 120 + 16 * i + 200); i++
            SingleLayout.live = Doc(home = Layout(mapOf(part to Item(b))))
            s.play(Arr.OUT, castOpen = true, rowAsk = true)
            s.settle(4)
            assertEquals("$part: its window at the layout's box", b, s.docks.windowNow(piece))
            assertEquals("$part: drawn at the layout's box", b, s.docks.boxNow(piece))
            val sub = s.sub(piece)!!
            assertEquals("$part: the top-screen window placed there", listOf(b.l, b.t, b.r, b.b), sub.bounds.toList())
            for (o in Piece.values()) if (o != piece && o != Piece.TALK)
                assertEquals("$o stays the rule's while $part moves", rule.box(o), s.docks.windowNow(o))
        }
    }

    @Test fun aHiddenPieceIsGoneInItsLayoutAndBackInTheOther() {
        val s = stage()
        SingleLayout.live = Doc(home = Layout(mapOf(Part.MAP to Item(hidden = true), Part.CHAT to Item(hidden = true), Part.BTN_R to Item(hidden = true))))
        s.play(Arr.OUT); s.settle(4)
        assertNull(s.docks.windowNow(Piece.MAP))
        assertNull(s.docks.windowNow(Piece.CHAT))
        assertNull(s.docks.windowNow(Piece.BTN_R))
        assertTrue(s.docks.windowNow(Piece.QUEST) != null)
        s.play(Arr.IN); s.settle(30)
        assertTrue("the Combat layout shows the map", s.docks.windowNow(Piece.MAP) != null)
        assertTrue(s.docks.windowNow(Piece.CHAT) != null)
    }

    @Test fun theGlideGoesFromTheHomeLayoutsBoxToTheCombatLayouts() {
        val s = stage()
        val home = Box(400, 300, 840, 600); val fight = Box(1200, 500, 1700, 900)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.CHAT to Item(home))), combat = Layout(mapOf(Part.CHAT to Item(fight))))
        s.play(Arr.OUT); s.settle(4)
        assertEquals(home, s.docks.boxNow(Piece.CHAT))
        s.play(Arr.IN, animate = true)
        assertEquals("the window grows to the union of both (one update)", home.union(fight), s.docks.windowNow(Piece.CHAT))
        // the glide itself runs from the Home layout's box to the Combat layout's (the animator's clock runs it to its end at once under
        // the paused looper: the steps say its way)
        val st = SinglePlayLayout.steps(mapOf(Piece.CHAT to home), mapOf(Piece.CHAT to fight), Arr.IN)
        assertTrue(st.contains(SinglePlayLayout.Step.Glide(Piece.CHAT, home, fight, SinglePlayLayout.GROW_MS)))
        s.settle(30)
        assertEquals(fight, s.docks.boxNow(Piece.CHAT))
        assertEquals(fight, s.docks.windowNow(Piece.CHAT))
    }

    @Test fun theEditorsPreviewShowsTheCombatLayoutWithNoFight() {
        val s = stage()
        val fight = Box(1200, 500, 1700, 900)
        SingleLayout.live = Doc(combat = Layout(mapOf(Part.CHAT to Item(fight))))
        SingleLayout.preview = Tab.COMBAT
        s.play(Arr.OUT); s.settle(4)
        assertEquals(fight, s.docks.windowNow(Piece.CHAT))
    }

    @Test fun theRowIsDrawnAtItsBoxsHeight() {
        val s = stage()
        val b = Box(400, 900, 400 + 1240, 900 + 145)
        SingleLayout.live = Doc(home = Layout(mapOf(Part.ROW to Item(b))))
        s.play(Arr.OUT, rowAsk = true); s.settle(4)
        assertEquals(b, s.docks.windowNow(Piece.ROW))
        assertEquals(1f, s.docks.row.scale, 0.001f)
        assertEquals(1f, s.strip.scaleX, 0.001f)
    }

    // ---------------------------------------------------------------- the text

    private fun field(o: Any, cls: Class<*>, name: String): Any? = cls.getDeclaredField(name).apply { isAccessible = true }.get(o)

    @Test fun theChatThePartyAndTheQuestCardDrawAtTheLayoutsTextSize() {
        val s = stage()
        SingleLayout.live = Doc(home = Layout(mapOf(Part.CHAT to Item(text = 1.5f), Part.PARTY to Item(text = 1.25f), Part.QUEST to Item(text = 0.8f))),
            combat = Layout(mapOf(Part.CHAT to Item(text = 0.75f))))
        s.play(Arr.OUT); s.settle(4)
        s.draw().recycle()
        val chatPane = field(s.home, HomeView::class.java, "chatPane")!!
        val tp = field(chatPane, chatPane.javaClass, "tp") as TextPaint
        assertEquals("the chat's lines", SingleType.BODY * 1.5f, tp.textSize, 0.01f)
        val party = field(s.home, HomeView::class.java, "partyView") as PartyModuleView
        val np = PartyModuleView::class.java.getDeclaredMethod("getNameP").apply { isAccessible = true }.invoke(party) as Paint
        assertEquals("the party's names", SingleType.BODY * 1.25f, np.textSize, 0.01f)
        assertEquals("the quest card", UiKit.CARD_DOCK_SCALE * 0.8f, s.home.dockCardScale(), 0.0001f)
        // into a fight: the Combat layout's chat size
        s.play(Arr.IN); s.settle(30)
        s.draw().recycle()
        assertEquals("the Combat layout's chat", SingleType.BODY * 0.75f, tp.textSize, 0.01f)
    }

    @Test fun theBreathBarsLabelAndTheHintPlatesWordsTakeTheLayoutsSize() {
        SingleLayout.live = Doc(home = Layout(mapOf(Part.BREATH to Item(text = 1.5f), Part.HINT to Item(text = 1.25f))))
        val p = Paint()
        val c = Canvas(Bitmap.createBitmap(400, 40, Bitmap.Config.ARGB_8888))
        BreathBarView.mirrorWords(c, RectF(0f, 0f, 300f, 26f), "Breath", "0:42", 255, false, p, SingleLayout.text(Part.BREATH))
        assertEquals(26f * 0.66f * 1.5f, p.textSize, 0.01f)
        val bar = BreathBarView(app, null)
        bar.textK = { SingleLayout.text(Part.BREATH) }
        assertEquals(1.5f, bar.textK(), 0f)
        Tr.init(app)
        val (_, size) = UiKit.singleHintFit("Tap the game", 1f, SingleLayout.text(Part.HINT))
        assertEquals(SingleType.BODY * 1.25f, size, 0.01f)
        assertTrue("its plate taller for the larger words", UiKit.singleHintH("Tap the game", 1f, 1.25f) > UiKit.SINGLE_HINT_H)
    }
}
