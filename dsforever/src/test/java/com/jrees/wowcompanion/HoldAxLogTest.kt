package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PadMap m233 THE TRIGGER READ, SAID (fix/trig-code-mid; test 1636: "Button lights, nothing casts", mk=0 on every fire): the router's
 * read of the two triggers' axes rides its facecast / keep word as `ax`; HoldCast says it as one WCHOLD line per word - "ax pos=8 down
 * L5:6.3/R6:6.3/c6/h6" - so one device read shows where the launcher's code is lost. Only the add-on's plain word passes.
 */
class HoldAxLogTest {
    private val log0 = HoldCast.log
    @After fun clean() {
        HoldCast.log = log0
        HoldCast.padReset(true); HoldCast.release.cn = null; HoldCast.release.ft = null
        HoldCast.watch.reset(); HoldCast.watch.map = emptySet(); HoldCast.takeover.clear()
        HoldCast.clock = { android.os.SystemClock.uptimeMillis() }; HoldCast.bandClock = { android.os.SystemClock.elapsedRealtime() }
    }

    private fun lines(vararg msgs: JSONObject): List<String> {
        val out = ArrayList<String>()
        HoldCast.clock = { 10_000L }; HoldCast.bandClock = { 10_000L }
        HoldCast.log = { out += it }
        HoldCast.later = { _, _ -> }
        HoldCast.schedule = { }
        for (m in msgs) HoldCast.onFacecast(m)
        return out.filter { it.startsWith("ax ") }
    }

    @Test fun eachWordIsOneLine() {
        val down = JSONObject().put("type", "facecast").put("pos", 8).put("down", true).put("kind", "native").put("ax", "L5:6.3/R6:6.3/c6/h6")
        val keep = JSONObject().put("type", "facecast").put("pos", 5).put("hk", "keep").put("kind", "holdkeep").put("lay", "bare")
            .put("key", "PAD3").put("need", 3).put("ax", "L5:0/R6:0/c-/h7")
        val rel = JSONObject().put("type", "facecast").put("pos", 5).put("hk", "rel").put("kind", "slothold").put("ax", "L5:7.3/R6:7.3/c7/h7")
        assertEquals(listOf("ax pos=8 down L5:6.3/R6:6.3/c6/h6", "ax pos=5 keep L5:0/R6:0/c-/h7", "ax pos=5 rel L5:7.3/R6:7.3/c7/h7"),
            lines(down, keep, rel))
    }

    @Test fun theWordsShapes() {
        for (w in listOf("none", "L-/R-/c-/h6/a25.5,-51,0,0,6,6,255", "L5:?/R6:-255/c-/h-", "L5:40.7/R6:0/c41/h6", "L-/R-/c-/h6/a"))
            assertEquals(w, HoldCast.axWord(w))
        for (w in listOf("", "L5:6 R6:6", "L5:6/R6:6/c6/h6; rm -rf", "Korvash", "L5:6/R6:6/c6/h6/aX"))
            assertNull(w, HoldCast.axWord(w))
    }

    @Test fun noWordNoLine() {
        val down = JSONObject().put("type", "facecast").put("pos", 8).put("down", true).put("kind", "native")
        assertTrue(lines(down).isEmpty())
    }
}
