package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Issue 756 (a player on 1.0.63: "hitting repair all in the merchant ui hides the sell all junk button"): the vendor strip's left side. */
class VendorStripTest {
    private val left = 38f

    @Test fun sellJunkStaysWhereItIsAfterARepair() {
        // the free-slot cells take more or less of the strip; the two buttons' places hold in each
        for (right in listOf(560f, 600f, 675f, 780f, 924f)) {
            val before = VendorStrip.plan(left, right, canRepair = true, repair = true, junk = true)
            val after = VendorStrip.plan(left, right, canRepair = true, repair = false, junk = true)
            assertNotNull("both due: Repair all ($right)", before.repair)
            assertNotNull("both due: Sell junk ($right)", before.junk)
            assertNull(after.repair)
            assertEquals("the same box after the repair ($right)", before.junk, after.junk)
        }
    }

    @Test fun repairAllStaysAfterTheJunkIsSold() {
        val before = VendorStrip.plan(left, 675f, canRepair = true, repair = true, junk = true)
        val after = VendorStrip.plan(left, 675f, canRepair = true, repair = true, junk = false)
        assertEquals(before.repair, after.repair)
        assertNull(after.junk)
    }

    @Test fun theWordsNeverCoverAButton() {
        for (r in 300..1000 step 10) for (can in listOf(true, false)) for (rep in listOf(true, false)) for (junk in listOf(true, false)) {
            val p = VendorStrip.plan(left, r.toFloat(), can, rep, junk)
            val at = "$r $can $rep $junk"
            val rs = p.repair; val js = p.junk; val w = p.words
            if (rs != null && js != null) { assertTrue(at, rs.right <= js.left); assertNull("no free place: the bar above ($at)", w) }
            for (b in listOfNotNull(rs, js)) if (w != null) assertTrue(at, w.right <= b.left || w.left >= b.right)
            if (js != null) assertTrue(at, js.right <= r)
        }
    }

    @Test fun thePlacesOfTheWords() {
        val repaired = VendorStrip.plan(left, 675f, canRepair = true, repair = false, junk = true)
        assertTrue("Repaired: in Repair all's own place", repaired.words!!.right < repaired.junk!!.left)
        val plain = VendorStrip.plan(left, 675f, canRepair = false, repair = false, junk = true)
        assertEquals("a vendor who does not repair: Sell junk first, as before", left, plain.junk!!.left, 0f)
        assertTrue("its words right of it", plain.words!!.left > plain.junk!!.right)
        assertTrue("no buttons: the whole side", VendorStrip.plan(left, 675f, canRepair = true, repair = false, junk = false).words!!.width > 600f)
    }

    @Test fun theAnswerStartsPastALongButtonsWords() {
        val w = VendorStrip.Span(324f, 675f)
        assertEquals("French, past the box", VendorStrip.Span(381f, 675f), VendorStrip.after(w, left, 365f))
        assertEquals("words inside the box: as planned", w, VendorStrip.after(w, left, 260f))
        assertNull("too little left: the bar above", VendorStrip.after(w, left, 600f))
        val before = VendorStrip.Span(54f, 314f)
        assertEquals("in Repair all's place: untouched", before, VendorStrip.after(before, 330f, 657f))
    }

    @Test fun sellJunkIsNeverPushedOutByTheCounts() {
        for (r in 400..1000 step 10) for (rep in listOf(true, false))
            assertNotNull("$r $rep", VendorStrip.plan(left, r.toFloat(), canRepair = true, repair = rep, junk = true).junk)
        assertNotNull("too narrow for the two: there once nothing is left to repair",
            VendorStrip.plan(left, 300f, canRepair = true, repair = false, junk = true).junk)
    }

    @Test fun theWindowDrawsThemWhateverTheResultSays() {
        val f = listOf("../companion/app/src/main/java", "companion/app/src/main/java").map { File(it, "com/jrees/wowcompanion/InteractView.kt") }
            .first { it.isFile }
        val body = f.readText().substringAfter("private fun vendorWindow(").substringBefore("companion object")
        assertFalse("the strip's buttons no longer wait for the result line to end", body.contains("resultLine("))
        assertTrue(body.contains("VendorStrip.plan(") && body.contains("vendorResult("))
    }
}
