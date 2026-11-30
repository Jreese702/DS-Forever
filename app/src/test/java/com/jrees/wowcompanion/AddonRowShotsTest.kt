package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 1545, DRAWN (the user: "Why does the screen show addons complete while downloading addons? It should show a progress bar there"): the
 * start screen's top box with Polestar 0.4.3.1 mid-download. BEFORE = the row as 1545 drew it (our set in, so "Add-ons" with the tick);
 * AFTER = the row with the worker's bytes, all its words and the gold bar the game art and indoor maps rows use, in English, Spanish and
 * French, plus a big Spoken pack and an unpack in the background step. The row's words fit the box (wrapped, at most two lines). PNGs
 * when ADDON_ROW_SHOTS_DIR is set; PARTY_ART_ROOT = an art root laid out like the app's (the game's fonts).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddonRowShotsTest {
    private val out: File? = System.getenv("ADDON_ROW_SHOTS_DIR")?.let { File(it) }

    private fun artRoot() {
        val root = System.getenv("PARTY_ART_ROOT") ?: return
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root))
    }

    private fun lang(l: String) {
        val app = RuntimeEnvironment.getApplication()
        if (l != "en") listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
            .firstOrNull { it.canRead() }?.let { Tr.load(l, it.readText()) }
        Tr.setChoice(app, l)
    }

    private fun render(v: View, name: String): Bitmap {
        v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1920, 1080)
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        out?.let { d -> d.mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    private val base = SetupFlow.Inputs(path = "/storage/emulated/0/WoW Forever", folderFound = true, loginSaved = true,
        art = SetupFlow.Art.READY, addonsInstalled = true, client = "1.60.1.70685 (up to date)", maps = true,
        appLine = "DS Forever 1.0.43: up to date", iconsLine = "Icons: all icons ready")
    private val polestar = SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.DOWNLOADING, "Polestar 0.4.3.1", 42_000_000, 95_241_337, more = 1)

    private fun addonsRow(i: SetupFlow.Inputs) = SetupFlow.checks(i).indexOfFirst { it.label.startsWith("Add-ons") || it.label.startsWith("Installing add-ons") }

    @Test fun theAddOnsRowMidDownload() {
        artRoot()
        LoadingScene.pin(LoadingMath.EVERY + 2.0f, 11L, 1)
        val app = RuntimeEnvironment.getApplication()
        val room = LoadingTopView.PANEL_W - (LoadingTopView.ROW_X + 64f + 60f)
        val p = UiKit.bodyPaint(32f, Theme.text)
        val after = base.copy(addonsGet = polestar)
        val spoken = base.copy(art = SetupFlow.Art.RUNNING, artPercent = 63, artWhat = "Icons",
            addonsGet = SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.DOWNLOADING, "Spoken Quests 2.5.0", 612_000_000, 1_479_966_451, more = 3))
        val unpack = base.copy(dependencies = ThirdPartyAddons.backgroundLine("Installing add-ons: Spoken Quests 42%..."))
        try {
            // BEFORE: the row 1545 drew with Polestar downloading behind it (our set in): its name and the tick, no bar
            lang("en")
            val before = SetupFlow.checks(base)[addonsRow(base)]
            assertEquals(SetupFlow.Mark.OK, before.mark)
            assertEquals("Add-ons", SetupFlow.terse(listOf(before)).single().label)
            SetupBridge.publish(base)
            render(LoadingTopView(app), "A0_before_polestar_downloading_en")
            for (l in listOf("en", "es", "fr")) {
                lang(l)
                for ((inputs, name) in listOf(after to "A1_after_polestar_downloading", spoken to "A2_after_spoken_pack_art_running",
                        unpack to "A3_after_unpacking")) {
                    SetupBridge.publish(inputs)
                    val full = SetupFlow.checks(inputs)
                    val n = addonsRow(inputs)
                    val row = SetupFlow.terse(full)[n]
                    assertEquals(SetupFlow.Mark.WAIT, row.mark)                                // never the tick mid-download
                    assertEquals(full[n].label, row.label)                                     // all its words on the top box
                    assertNotNull("$name: a bar under the row", SetupFlow.bar(full[n], inputs))
                    val lines = SetupPanel.wrap(Tr.t(row.label), p, room)
                    assertTrue("$l $name: ${lines.size} lines: $lines", lines.size <= 2 && lines.all { p.measureText(it) <= room + 1f })
                    if (l != "en") assertNotEquals("$l: translated", row.label, Tr.t(row.label))
                    render(LoadingTopView(app), "${name}_$l")
                }
            }
            lang("en")
            assertEquals("Add-ons: still downloading Polestar 0.4.3.1 +1: 42 of 95 MB", SetupFlow.checks(after)[addonsRow(after)].label)
            assertEquals("Add-ons: downloading Spoken Quests 2.5.0 +3: 0.6 of 1.5 GB", SetupFlow.checks(spoken)[addonsRow(spoken)].label)
        } finally {
            SetupBridge.publish(null); lang("en")
        }
    }
}
