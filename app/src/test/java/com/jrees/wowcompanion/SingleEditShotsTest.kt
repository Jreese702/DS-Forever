package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import com.jrees.wowcompanion.SingleLayout.Part
import com.jrees.wowcompanion.SingleLayout.Tab
import com.jrees.wowcompanion.SinglePlayLayout.Arr
import com.jrees.wowcompanion.SinglePlayLayout.Box
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
 * THE SINGLE LAYOUT EDITOR'S PICTURES (SingleEditView over the REAL docks, SinglePlayStage): the Home layout tab, the Combat layout tab
 * (the docks in the fight's arrangement with no fight), an edit under way (the chat moved, its text larger, the buttons' row's cursor)
 * and the Wings picked - each a full 1920 x 1080 top-screen frame over the game's picture, and sheet.png (the four at half size).
 * SINGLE_EDIT_SHOTS = the folder (none: only the checks); SINGLE_TOP_PLAY = the game's frame (default the CORE shots' _bg_sharp.png).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SingleEditShotsTest {
    private val out: File? = System.getenv("SINGLE_EDIT_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun up() = SingleLayout.reset()
    @After fun down() {
        SingleLayout.reset()
        PartyModel.live.javaClass.getDeclaredField("party").apply { isAccessible = true }.set(PartyModel.live, null)
        HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    private fun game(): Bitmap {
        val f = File(System.getenv("SINGLE_TOP_PLAY") ?: "C:/dsf-work/r1533-shots/single/core/_bg_sharp.png")
        val g = if (f.isFile) BitmapFactory.decodeFile(f.path) else null
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (g != null) c.drawBitmap(g, null, Rect(0, 0, 1920, 1080), Paint(Paint.FILTER_BITMAP_FLAG)) else c.drawColor(Color.rgb(40, 60, 48))
        return b
    }

    /** the rule's places as CompanionHost.singleEditRule works them out (the party list as Party mode lays it, the bar open, the row up) */
    private fun rule(s: SinglePlayStage, t: Tab): Map<Part, Box> {
        val arr = SingleLayout.arrOf(t)
        val p = SinglePlayLayout.plan(arr, true, SinglePlayLayout.Hud(), 1920, 1080, s.home.dockPartyH(),
            questH = s.home.dockQuestH(fold = arr == Arr.IN) ?: 180, castH = s.home.dockCastH() ?: SinglePlayLayout.CAST_H_DEF, rowAsk = true)
        val m = HashMap<Part, Box>()
        for (part in Part.values()) part.dock?.let { d -> p.box(d)?.let { m[part] = it } }
        m[Part.HINT] = SingleLayout.hintRule()
        m[Part.BREATH] = SingleLayout.breathRule()
        val st = SingleMenu.STAGE
        m[Part.MENU] = Box(st.l.toInt(), st.t.toInt(), st.r.toInt(), st.b.toInt())
        return m
    }

    private fun frame(s: SinglePlayStage, v: View, name: String): Bitmap {
        for (n in 0 until 6) { s.draw().recycle(); s.settle(2) }
        val b = game()
        val c = Canvas(b)
        val docks = s.draw()
        c.drawBitmap(docks, 0f, 0f, null)
        docks.recycle()
        s.lay(v, 1920, 1080)
        v.draw(c)
        out?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    @Test fun theEditorOnTheHomeAndTheCombatLayouts() {
        val s = SinglePlayStage(app, partyOn = true, castBar = true)
        val m = SingleEditModel(SingleLayout.live, { t -> rule(s, t) })
        fun sync(arr: Arr) {
            SingleLayout.draft = m.draft; SingleLayout.preview = m.tab
            s.play(arr, castOpen = true, rowAsk = if (arr == Arr.IN) true else null)
            s.settle(30)
        }
        val v = SingleEditView(app)
        v.model = m
        v.live = { p -> p.dock?.let { s.docks.windowNow(it) != null } ?: false }
        sync(Arr.OUT)
        val home = frame(s, v, "editor_home")
        val homeMap = s.docks.windowNow(SinglePlayLayout.Piece.MAP)

        // L / R: the Combat layout, laid as a fight lays it with no fight
        m.key("PADRSHOULDER")
        assertEquals(Tab.COMBAT, m.tab)
        sync(Arr.IN)
        assertNotEquals("the map in the fight's arrangement", homeMap, s.docks.windowNow(SinglePlayLayout.Piece.MAP))
        val combat = frame(s, v, "editor_combat")

        // an edit under way on the Home layout: the chat lifted, moved and resized, its text two px larger, the row's cursor on Save
        m.key("PADLSHOULDER")
        repeat(Part.values().size) { if (m.sel != Part.CHAT) m.key("PADDRIGHT") }
        m.key("PAD1")
        repeat(4) { m.key("PADDRIGHT") }
        repeat(2) { m.key("PADDDOWN") }
        m.key(DirectPadKeys.RT)
        m.key("PADRSTICK"); m.key("PADRSTICK")
        sync(Arr.OUT)
        val chat = m.boxOf(Part.CHAT)!!
        assertEquals("the docks show the draft at once", chat, s.docks.windowNow(SinglePlayLayout.Piece.CHAT))
        assertEquals(28, m.textPx(Part.CHAT))
        val edited = frame(s, v, "editor_edit")

        // the Wings picked, spread and lifted; the buttons' row's cursor on Export (A puts the lifted chat down first: the D-pad walks again)
        m.key("PAD1")
        assertTrue(!m.lifted)
        repeat(Part.values().size) { if (m.sel != Part.WINGS) m.key("PADDRIGHT") }
        assertEquals(Part.WINGS, m.sel)
        m.key("PAD1"); m.key("PADDRIGHT"); m.key("PADDUP"); m.key("PAD1")
        m.key("PADBACK"); repeat(5) { m.key("PADDRIGHT") }
        assertEquals(SingleEditModel.Btn.EXPORT.ordinal, m.bar)
        sync(Arr.OUT)
        val wings = frame(s, v, "editor_wings")

        // the editor's chrome is drawn: gold round the picked piece (the Wings' left half's top edge)
        val (lh, _) = SingleLayout.wingsPreview(Tab.HOME, m.wings())
        val px = wings.getPixel((lh.l + lh.r) / 2, lh.t)
        assertTrue("gold on the picked piece's frame", Color.red(px) > 150 && Color.green(px) > 110 && Color.blue(px) < 140)

        // the sheet: the four at half size, labelled
        val sheet = Bitmap.createBitmap(1920, 1080 + 2 * 44, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(Color.rgb(18, 16, 14))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 28f }
        val shots = listOf(home to "Home layout", combat to "Combat layout (preview, no fight)", edited to "Chat lifted, moved, bigger, text 28 px",
            wings to "Wings: spread +16, lift +8; buttons' row on Export")
        for ((i, p) in shots.withIndex()) {
            val x = (i % 2) * 960; val y = (i / 2) * (540 + 44)
            c.drawText(p.second, x + 12f, y + 32f, tp)
            c.drawBitmap(p.first, null, Rect(x, y + 44, x + 960, y + 44 + 540), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        out?.let { d -> File(d, "sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
