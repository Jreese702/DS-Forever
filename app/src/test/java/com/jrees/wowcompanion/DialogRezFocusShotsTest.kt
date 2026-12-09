package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Dialogs d37 (the user, 2026-12-09: "the reserect prompt is defaulting with the - to use controller thing and I hate it I want it to try
 * to be a first"): the real DialogView with a player's res offer -
 *  1. as the add-on now sends it out of a fight (D.padSync took the controller as an OVERLAY over a holding room: focus, A on Accept,
 *     B on Decline): A / B on the buttons, no "focus the UI" line;
 *  2. in a fight with the app holding the pad (PadOwnerSync's room mode: fightPress answers A on the first button, B on the second): the
 *     same A / B glyphs, no "-" line (before d37 that line showed although A already worked);
 *  3. in a fight with the game holding the pad (the death pop-up alone: no ENTER) the game's own focus key still shows - the one honest way
 *     to answer it there, unchanged.
 * The checks run always; the pictures only when REZ_SHOTS_DIR is set (REZ_ART_ROOT = an art root laid out like the app's).
 *   REZ_SHOTS_DIR=<dir> REZ_ART_ROOT=<root> gradlew :app:testModernDebugUnitTest --tests "*DialogRezFocusShotsTest*"
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DialogRezFocusShotsTest {
    private val out: File? = System.getenv("REZ_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val w = 1240
    private val h = 1080

    private fun art() {
        val root = System.getenv("REZ_ART_ROOT") ?: return
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
    }

    private fun btn(k: Int, label: String, key: String?) =
        JSONObject().put("k", k).put("label", label).put("on", true).also { if (key != null) it.put("key", key) }

    /** the add-on's dialogs document with one res offer; [focus] = D.padSync's take (A / B keys) or the game's unfocused box (fkey) */
    private fun doc(focus: Boolean) = JSONObject().put("type", "dialogs").put("dv", "d37").put("mode", true).put("touch", true)
        .put("list", JSONArray().put(JSONObject().put("i", 1).put("which", "RESURRECT")
            .put("text", "A party member wants to resurrect you").put("left", 55)
            .put("buttons", JSONArray().put(btn(1, "Accept", if (focus) "PAD1" else null)).put(btn(2, "Decline", if (focus) "PAD2" else null)))
            .put("cells", JSONObject().put("b1", 0).put("b2", 1))
            .also { if (focus) it.put("focus", true).put("padAB", true) else it.put("fkey", "PADBACK") }))
        .put("life", JSONObject().put("col", 3).put("every", 5))
        .put("pad", JSONObject().put("rows", JSONObject().put("idlg", 18).put("iact", 14)))

    private fun view(appPad: Boolean): DialogView {
        art()
        Tr.init(app)
        val v = DialogView(app)
        v.dryRun = true
        v.appOwnsPad = { appPad }
        v.fightNow = { appPad }
        return v
    }

    private fun shot(v: DialogView, name: String): Bitmap {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (pass in 0..2) { val c = Canvas(b); c.drawColor(Theme.ink); v.draw(c); ShadowLooper.idleMainLooper(); Thread.sleep(40) }
        out?.let { d -> d.mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    private fun active(v: DialogView): Any =
        DialogView::class.java.getDeclaredMethod("active").apply { isAccessible = true }.invoke(v)!!
    private fun focusLine(v: DialogView, d: Any): String? =
        DialogView::class.java.declaredMethods.first { it.name == "focusLine" }.apply { isAccessible = true }.invoke(v, d) as String?
    @Suppress("UNCHECKED_CAST")
    private fun keys(v: DialogView, d: Any): List<String?> {
        val bs = d.javaClass.getDeclaredField("buttons").apply { isAccessible = true }.get(d) as List<Any>
        val m = DialogView::class.java.declaredMethods.first { it.name == "keyOn" }.apply { isAccessible = true }
        return bs.map { m.invoke(v, d, it) as String? }
    }

    @Test fun outOfAFightTheResOfferHasAOnAcceptAtOnce() {
        val v = view(appPad = false)
        v.update(doc(focus = true), true)
        shot(v, "1_res_offer_A_on_accept")
        val d = active(v)
        assertNull("no 'focus the UI' line", focusLine(v, d))
        assertEquals(listOf("PAD1", "PAD2"), keys(v, d))
    }

    @Test fun inAFightWithTheAppsPadTheBoxShowsAAndBNotTheFocusKey() {
        val v = view(appPad = true)
        v.update(doc(focus = false), true)
        shot(v, "2_res_offer_fight_app_pad_A_on_accept")
        val d = active(v)
        assertNull("the app answers A itself: no '-' line", focusLine(v, d))
        assertEquals("A = Accept, B = Decline (fightPress)", listOf("PAD1", "PAD2"), keys(v, d))
    }

    @Test fun theGamesPadAndNoFocusStillShowsItsKey() {
        val v = view(appPad = false)
        v.update(doc(focus = false), true)
        shot(v, "3_unchanged_game_pad_unfocused_focus_key")
        val d = active(v)
        assertNotNull("the game holds the pad and gave no focus: its focus key, as before", focusLine(v, d))
        assertEquals(listOf<String?>(null, null), keys(v, d))
    }
}
