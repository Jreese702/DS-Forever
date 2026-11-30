package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * SMART Y'S PET ROWS AND THE INLINE "OR" (PadMap m210; the user, a hunter, 2026-11-30: "I dont see the revive pet in my smart y list, I
 * also want the call pet to be an option if my pet is alive and not summoned. When selecting an or in smart y the options appear at
 * the bottom of the list and its confusing"), off-device: the Controller room's Smart Y list as a sub-page -
 * - a Hunter's list shows Revive Pet and Call Pet (kind rows: no Or), Add offers them back by their own select cells (sel0 + 4 / + 5);
 *   a class the add-on sends no pet cells for is never offered them;
 * - an "Or" opens its choices and their Cancel RIGHT UNDER the row being edited, the cursor on the first choice; a choice (or Cancel)
 *   puts the cursor back on that row's Or.
 *
 * With SMARTY_PETS_SHOTS_DIR set it renders the list (SMARTY_PETS_BEFORE=1: as the add-on before m210 sent it, no pet rows);
 * THEME_ART_ROOT = an art root laid out like the app's (ui/kit, fonts, icons.pak).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmartYPetsShotsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private var doc: SmartYModel.Doc? = null
    private var n = 0
    private val sent = ArrayList<List<Pair<String, Int>>>()
    private val before = System.getenv("SMARTY_PETS_BEFORE") == "1"

    private fun art(root: String? = System.getenv("THEME_ART_ROOT")) {
        val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, root?.let { File(it) })
        UiKit.root = UiKit.root
        for (nm in listOf("castCache", "castMissing")) when (val o = UiKit::class.java.getDeclaredField(nm).apply { isAccessible = true }.get(UiKit)) {
            is MutableMap<*, *> -> o.clear(); is MutableSet<*> -> o.clear()
        }
    }

    private fun lay(r: View) {
        for (k in 0..2) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            r.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
            r.layout(0, 0, W, H)
            r.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        }
    }

    private val buffs = listOf(SmartYModel.Buff(1, "Aspect of the Hawk", 136076, false), SmartYModel.Buff(2, "Aspect of the Monkey", 132159, false),
        SmartYModel.Buff(3, "Aspect of the Cheetah", 132242, false), SmartYModel.Buff(4, "Trueshot Aura", 132329, false))

    /** a Hunter's list as the add-on sends it after m211: the pet rows at its TOP (the user's pick), their cells and pictures */
    private fun hunterDoc(rows: List<SmartYModel.Row> = listOf(SmartYModel.Row("revive"), SmartYModel.Row("callpet"),
        SmartYModel.Row("food"), SmartYModel.Row("drink"), SmartYModel.Row("buff", listOf(1)), SmartYModel.Row("buff", listOf(2, 3)),
        SmartYModel.Row("fire")), pets: Boolean = true) =
        SmartYModel.Doc(
            rows = rows, list = buffs, at = null, row = "gamemenu", pad = true, sel0 = 8,
            ops = mapOf("remove" to 24, "up" to 25, "down" to 26, "add" to 27, "addor" to 28, "out" to 29),
            on = true, manners = false,
            kinds = mapOf("food" to 8, "drink" to 9, "manners" to 10, "fire" to 11) + (if (pets) mapOf("revive" to 12, "callpet" to 13) else emptyMap()),
            icons = mapOf("food" to 133964, "drink" to 132794, "fire" to 135805) + (if (pets) mapOf("revive" to 132163, "callpet" to 132161) else emptyMap()))

    private fun room(): SettingsRoom {
        Settings.init(app); SettingsTabs.init(app); GameUi.init(app); HomeSettings.init(app); CastSettings.init(app)
        art()
        val act = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = SettingsView(act) { }
        v.smartDoc = { doc }
        v.smartTaps = { t -> sent.add(t); true }
        v.smartSpellCells = { listOf("spells" to 30, "spells" to 31) }
        return SettingsRoom(act, v) { null }.also { act.setContentView(it); it.show(SettingsTabs.Tab.CONTROLLER); lay(it) }
    }

    private fun press(r: SettingsRoom, k: String) { r.pad.onPad(JSONObject().put("k", k).put("n", ++n)); lay(r) }

    /** the room holds the pad (the cursor shows), then the list opens and the cursor goes into it */
    private fun holdAndOpen(r: SettingsRoom) {
        r.pad.enter(); r.pad.onGuestAck(JSONObject().put("op", "hold").put("ok", true)); lay(r)
        openList(r)
        press(r, "PADDDOWN")
    }

    private fun openList(r: SettingsRoom) {
        r.ctlTiles.first { "smarty" in it.tileIds() }.press("smarty", ControllerTiles.LIST, 0); lay(r)
        assertEquals(View.VISIBLE, r.smartYPage.visibility)
    }

    /** the list's rows as drawn: each stop's words, top to bottom */
    private fun rows(r: SettingsRoom): List<String> {
        val l = r.smartYPage.list
        return l.focusTargets().sortedBy { it.centerY() }.mapNotNull { b -> l.rowAt(24f, b.centerY()) }.distinct()
    }

    private fun tap(v: View, x: Float, y: Float) {
        val d = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0); v.dispatchTouchEvent(d); d.recycle()
        val u = MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, x, y, 0); v.dispatchTouchEvent(u); u.recycle()
    }

    private fun rowBox(r: SettingsRoom, label: String) =
        r.smartYPage.list.focusTargets().first { r.smartYPage.list.rowAt(24f, it.centerY()) == label }

    /** the row's small buttons (X, Or, Down, Up), right to left */
    private fun buttons(r: SettingsRoom, label: String): List<RectF> {
        val box = rowBox(r, label)
        return r.smartYPage.list.focusTargets().filter { it.centerY() > box.top && it.centerY() < box.bottom && it.width() < 100f }
            .sortedByDescending { it.right }
    }

    private fun contentTop(r: SettingsRoom, v: View): Float {
        val sc = SettingsRoom::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(r) as android.widget.ScrollView
        val content = sc.getChildAt(0)
        var y = 0f; var cur: View = v
        while (cur !== content) { y += cur.top; cur = cur.parent as View }
        return y
    }

    /** [b] (the list's own coordinates) in the page's content coordinates, as the pad's focus box */
    private fun inPage(r: SettingsRoom, b: RectF) = RectF(b).apply { offset(0f, contentTop(r, r.smartYPage.list)) }

    @After fun forget() {
        GameUi.character = null
        Tr.setChoice(app, "auto")
    }

    @Test fun aHuntersListHasThePetRows() {
        doc = hunterDoc()
        val r = room(); openList(r)
        val shown = rows(r)
        assertTrue(shown.toString(), shown.containsAll(listOf("Revive Pet", "Call Pet")))
        assertEquals(shown.indexOf("Revive Pet") + 1, shown.indexOf("Call Pet"))
        assertTrue("on top", shown.indexOf("Revive Pet") < shown.indexOf("Food"))
        // a kind row: X and Up / Down, no Or (Revive Pet is first: its Up greyed, no stop)
        assertEquals(2, buttons(r, "Revive Pet").size)
        assertEquals(3, buttons(r, "Call Pet").size)
        val x = buttons(r, "Call Pet").first()
        tap(r.smartYPage.list, x.centerX(), x.centerY()); lay(r)
        assertEquals(listOf("gamemenu" to 9, "gamemenu" to 24), sent.last())     // the 2nd row: sel0 + 1, then Remove
    }

    @Test fun addOffersThePetRowsBack() {
        doc = hunterDoc(listOf(SmartYModel.Row("food"), SmartYModel.Row("fire")))
        val r = room(); openList(r)
        val add = rowBox(r, "Add a buff")
        tap(r.smartYPage.list, add.centerX(), add.centerY()); lay(r)
        assertTrue(rows(r).containsAll(listOf("Revive Pet", "Call Pet")))
        val b = rowBox(r, "Call Pet")
        tap(r.smartYPage.list, b.centerX(), b.centerY()); lay(r)
        assertEquals(listOf("gamemenu" to 27, "gamemenu" to 13), sent.last())    // Add, then Call Pet's own select cell
    }

    @Test fun noPetRowsForAClassWithoutPets() {
        doc = hunterDoc(listOf(SmartYModel.Row("food"), SmartYModel.Row("buff", listOf(1))), pets = false)
        val r = room(); openList(r)
        val add = rowBox(r, "Add a buff")
        tap(r.smartYPage.list, add.centerX(), add.centerY()); lay(r)
        val shown = rows(r)
        assertFalse(shown.toString(), shown.contains("Revive Pet") || shown.contains("Call Pet"))
        assertTrue(shown.contains("Water"))
    }

    @Test fun orChoicesOpenUnderTheirRow() {
        doc = hunterDoc()
        val r = room(); holdAndOpen(r)
        val or = buttons(r, "Aspect of the Hawk")[1]                         // X, then Or
        tap(r.smartYPage.list, or.centerX(), or.centerY()); lay(r)
        val shown = rows(r)
        val at = shown.indexOf("Aspect of the Hawk")
        // the choices (every buff not on the row) and Cancel right under it; the next row after them
        assertEquals(shown.toString(), listOf("Aspect of the Monkey", "Aspect of the Cheetah", "Trueshot Aura", "Cancel"), shown.subList(at + 1, at + 5))
        assertEquals("Aspect of the Monkey or Aspect of the Cheetah", shown[at + 5])
        // the cursor on the first choice
        assertEquals(inPage(r, rowBox(r, "Aspect of the Monkey")), r.pad.focusBox())
        // A takes it: the row's pick, Or, the spell's taps; the cursor back on the row's Or
        press(r, "PAD1")
        assertEquals(listOf("gamemenu" to 12, "gamemenu" to 28, "spells" to 30, "spells" to 31), sent.last())   // the 5th row: sel0 + 4
        assertFalse(rows(r).contains("Cancel"))
        assertEquals(inPage(r, buttons(r, "Aspect of the Hawk")[1]), r.pad.focusBox())
        // Cancel: the same way back
        val or2 = buttons(r, "Aspect of the Hawk")[1]
        tap(r.smartYPage.list, or2.centerX(), or2.centerY()); lay(r)
        val cancel = rowBox(r, "Cancel")
        tap(r.smartYPage.list, cancel.centerX(), cancel.centerY()); lay(r)
        assertFalse(rows(r).contains("Cancel"))
        assertEquals(inPage(r, buttons(r, "Aspect of the Hawk")[1]), r.pad.focusBox())
    }

    // ---------------------------------------------------------------- the renders (SMARTY_PETS_SHOTS_DIR)

    @Test fun shots() {
        val out = System.getenv("SMARTY_PETS_SHOTS_DIR")?.let { File(it) } ?: return
        out.mkdirs()
        val tag = if (before) "before" else "after"
        val oldRows = listOf(SmartYModel.Row("food"), SmartYModel.Row("drink"), SmartYModel.Row("buff", listOf(1)),
            SmartYModel.Row("buff", listOf(2, 3)), SmartYModel.Row("fire"))
        doc = if (before) hunterDoc(oldRows, pets = false) else hunterDoc()
        var r = room()
        fun shot(name: String) {
            lay(r); Thread.sleep(250); lay(r)
            val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(Theme.ink); r.draw(c)
            File(out, "${tag}_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        holdAndOpen(r); shot("1_hunter_list")
        // scrolled to the end of the list
        val sc = SettingsRoom::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(r) as android.widget.ScrollView
        sc.scrollTo(0, 10_000); shot("2_hunter_list_end")
        sc.scrollTo(0, 0)
        r = room(); holdAndOpen(r)
        val or = buttons(r, "Aspect of the Hawk")[1]
        tap(r.smartYPage.list, or.centerX(), or.centerY()); shot("3_or_open")
        doc = if (before) hunterDoc(listOf(SmartYModel.Row("food"), SmartYModel.Row("fire")), pets = false)
              else hunterDoc(listOf(SmartYModel.Row("food"), SmartYModel.Row("fire")))
        r = room(); openList(r)
        val add = rowBox(r, "Add a buff")
        tap(r.smartYPage.list, add.centerX(), add.centerY()); shot("4_add_offers")
        doc = if (before) hunterDoc(oldRows, pets = false) else hunterDoc()
        for (l in listOf("es", "fr")) {
            listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
                .firstOrNull { it.canRead() }?.let { Tr.load(l, it.readText()) }
            Tr.setChoice(app, l)
            r = room(); openList(r); sc.let { }
            (SettingsRoom::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(r) as android.widget.ScrollView).scrollTo(0, 10_000)
            shot("5_$l")
        }
    }
}
