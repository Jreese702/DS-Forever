package com.jrees.wowcompanion

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * COOLDOWN NUMBERS (the user, 2026-12-05: "We need to add a setting to show cooldown numbers on both the tap to cast bar and action bar.
 * My preference is that it hides but others may want it"), off-device: the words ([CdNumbers]: whole seconds rounded up, minutes from
 * 60 s, nothing for the GCD), kept strings (nothing made per frame), the setting OFF by default and kept, its tile in Controller > Buttons,
 * and the add-on's rule the same (ActionBar nbar42's NB.cdnValue).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CdNumbersTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun theWords() {
        fun w(left: Double, total: Double) = CdNumbers.words(left, total)
        assertEquals("10", w(10.0, 20.0))
        assertEquals("10", w(9.2, 20.0))                 // rounded up: 9.2 s left reads 10
        assertEquals("9", w(9.0, 20.0))
        assertEquals("1", w(0.3, 20.0))
        assertEquals("59", w(58.4, 120.0))
        assertEquals("1m", w(59.5, 120.0))               // 60 s and more: minutes, rounded up
        assertEquals("1m", w(60.0, 120.0))
        assertEquals("2m", w(60.5, 120.0))
        assertEquals("2m", w(101.0, 300.0))
        assertEquals("5m", w(300.0, 300.0))
        assertEquals("999m", w(1e6, 1e6))                // capped
        assertNull("the GCD (1.5 s): none", w(1.2, 1.5))
        assertNull("a GCD shorter still: none", w(0.8, 1.0))
        assertEquals("a 1.6 s cooldown is its own", "2", w(1.6, 1.6))
        assertNull("nothing left", w(0.0, 20.0))
        assertNull("run out", w(-1.0, 20.0))
        assertNull("not a number", w(Double.NaN, 20.0))
        assertNull("no length", w(5.0, Double.NaN))
    }

    @Test fun theValues() {
        assertEquals(0, CdNumbers.value(0.0, 30.0))
        assertEquals(12, CdNumbers.value(11.01, 30.0))
        assertEquals(-3, CdNumbers.value(150.0, 300.0))
        assertEquals(0, CdNumbers.value(1.0, CdNumbers.GCD_S))
        assertNull(CdNumbers.text(0))
        assertEquals("7", CdNumbers.text(7))
        assertEquals("4m", CdNumbers.text(-4))
    }

    /** a redraw makes no string: the same instance every time */
    @Test fun theStringsAreKept() {
        assertSame(CdNumbers.words(12.5, 30.0), CdNumbers.words(12.1, 30.0))
        assertSame(CdNumbers.text(-2), CdNumbers.text(-2))
        assertSame(CdNumbers.text(45), CdNumbers.words(44.5, 90.0))
    }

    @Test fun offByDefaultAndKept() {
        assertFalse(CastSettings.CD_NUMBERS_DEFAULT)
        app.getSharedPreferences("cast", Context.MODE_PRIVATE).edit().clear().commit()
        CastSettings.init(app)
        CastSettings.resetDone()                          // (a kept value from another test read again)
        assertFalse("off by default", CastSettings.cdNumbers)
        var told = 0
        val end = CastSettings.onChange { told++ }
        try {
            CastSettings.cdNumbers = true
            assertTrue(CastSettings.cdNumbers)
            assertTrue("saved", app.getSharedPreferences("cast", Context.MODE_PRIVATE).getBoolean("cdNumbers", false))
            assertEquals("the bars told", 1, told)
            // a Reset settings run clears the file under it: read again
            app.getSharedPreferences("cast", Context.MODE_PRIVATE).edit().clear().commit()
            CastSettings.resetDone()
            assertFalse(CastSettings.cdNumbers)
            assertEquals("Reset settings lists it", ResetPlan.Kind.SETTINGS, ResetPlan.ruleOf("cast", "cdNumbers")?.kind)
        } finally {
            end()
            CastSettings.cdNumbers = false
        }
    }

    @Test fun itsTileAndItsWire() {
        assertTrue(SettingsTabs.Block.CONTROLLER.rows.contains("Cooldown numbers"))
        assertEquals(SettingsTabs.Group.BUTTONS, SettingsTabs.Block.CONTROLLER.group)
        assertEquals("Cooldown numbers", ControllerTiles.NAMES[ControllerPictures.CD_NUMBERS])
        assertTrue(ControllerPictures.CD_NUMBERS in ControllerPictures.IDS)
        // the add-on's fourth page: 39, 38, 0 then 35 off / 36 on
        assertEquals(listOf("padtab" to 39, "padtab" to 38, "padtab" to 0, "padtab" to 36), PadMapModel.cdNumbersCells(true))
        assertEquals(listOf("padtab" to 39, "padtab" to 38, "padtab" to 0, "padtab" to 35), PadMapModel.cdNumbersCells(false))
    }

    /** the add-on writes the same words (ActionBar nbar42: NB.cdnValue's rule, NB.CDN_GCD the same 1.5 s) */
    @Test fun theAddOnsRuleIsTheSame() {
        val ab = listOf(File("../companion/app/src/main/assets/companion/addons/WowCompanion/ActionBar.lua"),
            File("companion/app/src/main/assets/companion/addons/WowCompanion/ActionBar.lua")).first { it.isFile }.readText()
        assertTrue(ab.contains("NB.CDN_GCD = 1.5"))
        assertTrue(ab.contains("if s >= 60 then return -math.ceil(left / 60) end"))
        assertTrue(ab.contains("t = (v < 0) and (tostring(-v) .. \"m\") or tostring(v)"))
        assertFalse("no CVar in the add-on's numbers", ab.substringAfter("NB.CDN_GCD = 1.5").substringBefore("-- the tints:").contains("SetCVar"))
    }
}
