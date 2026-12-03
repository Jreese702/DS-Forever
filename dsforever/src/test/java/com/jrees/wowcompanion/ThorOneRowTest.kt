package com.jrees.wowcompanion

import com.jrees.wowcompanion.SmartPresets.Device
import com.jrees.wowcompanion.SmartPresets.Place
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * feat/city-cpu, the coordinator's second message (2026-12-02):
 * - THE THOR'S ONE ROW (the owner: "having a city distinction doesn't have any noticable improvement. We can remove those options and
 *   add a comment to the code for thor"): one row of six everywhere, the same pair sent for the open world and cities; the Duo keeps two;
 * - THE LEFTOVER PROFILE NOTICE (the owner's pick: "Yes, add it"): a place's or place kind's own profile named, "Use the default here"
 *   sent only on a fresh hub94 document with that notice; the add-on's refusals in words;
 * - the measure file's frame generation: the running game's (the quick menu's live change) said apart from the launch's; its spot.
 */
class ThorOneRowTest {
    private val sent = ArrayList<List<Pair<String, Int>>>()

    @Before fun wire() {
        SmartGraphicsMenu.device = { Device.THOR }
        SmartGraphicsMenu.frames = { SmartGraphicsMenu.Frames(false, 2, 0) }
        SmartGraphicsMenu.testOnly = { true }
        SmartGraphicsMenu.send = { c, _ -> sent += c; true }
    }

    @After fun forget() { SmartGraphicsMenu.reset(); SmartPresets.reset(); FrameGen.live = null }

    private fun doc(v: String, ps: String?, pn: String?, pd: Int, now: Long = 1_000L) {
        val j = JSONObject().put("type", "fsg").put("v", v).put("i", 1).put("on", 0).put("t", 60).put("f", 60)
            .put("ot", 60).put("of", 60).put("ct", 60).put("cf", 60)
        ps?.let { j.put("ps", it) }; pn?.let { j.put("pn", it) }; j.put("pd", pd)
        SmartGraphicsMenu.onDoc(j, now)
    }

    // ---- the Thor's one row

    @Test fun theThorHasOneRowTheDuoTwo() {
        assertEquals(listOf(Place.OPEN_WORLD), SmartPresets.rows(Device.THOR))
        assertEquals(listOf(Place.OPEN_WORLD, Place.CITY), SmartPresets.rows(Device.DUO))
        assertEquals(Place.OPEN_WORLD, SmartPresets.rowFor(Device.THOR, Place.CITY))
        assertEquals(Place.CITY, SmartPresets.rowFor(Device.DUO, Place.CITY))
        assertEquals(SmartPresets.steps(Device.THOR, false, Place.OPEN_WORLD), SmartPresets.steps(Device.THOR, false, Place.CITY))
        assertEquals(SmartPresets.steps(Device.THOR, true, Place.OPEN_WORLD), SmartPresets.steps(Device.THOR, true, Place.CITY))
        assertTrue(SmartPresets.steps(Device.DUO, false, Place.OPEN_WORLD) != SmartPresets.steps(Device.DUO, false, Place.CITY))
    }

    @Test fun theThorsMeasuredSteps() {
        assertEquals(listOf(60 to 50, 60 to 60, 55 to 75, 50 to 90, 50 to 95, 50 to 100),
            SmartPresets.steps(Device.THOR, false, Place.OPEN_WORLD).map { it.shownFps to it.floor })
        assertEquals(listOf(120 to 60, 110 to 75, 100 to 90, 95 to 90, 95 to 95, 95 to 100),
            SmartPresets.steps(Device.THOR, true, Place.OPEN_WORLD).map { it.shownFps to it.floor })
        for (fg in listOf(false, true)) {
            val s = SmartPresets.steps(Device.THOR, fg, Place.OPEN_WORLD)
            assertTrue("no floor under 50 %: no gain there (CPU-bound)", s.all { it.floor >= 50 })
            assertTrue("Performance to Native: fps never up", s.zipWithNext().all { (a, b) -> b.shownFps <= a.shownFps })
            assertTrue("Performance to Native: floor never down", s.zipWithNext().all { (a, b) -> b.floor >= a.floor })
        }
    }

    @Test fun aCityPickOnTheThorIsTheRowsPick() {
        SmartPresets.choose(Place.OPEN_WORLD, 0)
        assertEquals(0, SmartPresets.chosenFor(Device.THOR, Place.CITY))
        val (ow, city) = SmartGraphicsMenu.wanted()
        assertEquals("the same pair for both places", ow, city)
        assertEquals(SmartPresets.Sent(60, 60, 50), ow)
        // the frame limit still caps (the Thor's 60/50 under a 40 limit)
        val (capped, _) = SmartGraphicsMenu.wanted(SmartGraphicsMenu.Frames(false, 2, 40))
        assertEquals(40, capped.target)
        // the Duo: each row its own
        SmartGraphicsMenu.device = { Device.DUO }
        SmartPresets.choose(Place.CITY, 4)
        val (dOw, dCity) = SmartGraphicsMenu.wanted()
        assertTrue(dOw != dCity)
    }

    // ---- the leftover profile notice

    @Test fun theNotice() {
        fun d(ps: String?, pn: String?, pd: Int) = SmartGraphicsMenu.parse(JSONObject().put("type", "fsg").put("v", "hub94").apply {
            ps?.let { put("ps", it) }; pn?.let { put("pn", it) }; put("pd", pd) }, 0L)
        assertEquals("This place uses your Smart Graphics profile 'City low'", SmartGraphicsMenu.profileNotice(d("place", "City low", 0)))
        assertEquals("This place uses your Smart Graphics profile 'City low'", SmartGraphicsMenu.profileNotice(d("type", "City low", 0)))
        assertNull("Default", SmartGraphicsMenu.profileNotice(d("place", "Default", 1)))
        assertNull("a macro's hold", SmartGraphicsMenu.profileNotice(d("held", "City low", 0)))
        assertNull(SmartGraphicsMenu.profileNotice(d("default", "Default", 1)))
        assertNull("no name read", SmartGraphicsMenu.profileNotice(d("place", null, 0)))
        assertNull("an unknown source", SmartGraphicsMenu.profileNotice(d("elsewhere", "City low", 0)))
        assertNull("an older Hub: nothing sent", SmartGraphicsMenu.profileNotice(SmartGraphicsMenu.parse(JSONObject().put("type", "fsg"), 0L)))
        assertNull(SmartGraphicsMenu.profileNotice(null))
        val long = SmartGraphicsMenu.parse(JSONObject().put("type", "fsg").put("ps", "place").put("pd", 0).put("pn", "x".repeat(80)), 0L)!!
        assertEquals(40, long.profileName!!.length)
    }

    @Test fun useTheDefaultHereOnlyOnTheNoticeAndHub94() {
        val p = PadMapModel.ROW_PADTAB
        assertEquals(PadMapModel.page4(29) + (p to 2), PadMapModel.fsgDefaultHereCells())
        assertTrue(SmartGraphicsMenu.hubAtLeast("hub94", 94)); assertTrue(SmartGraphicsMenu.hubAtLeast("hub100", 94))
        assertFalse(SmartGraphicsMenu.hubAtLeast("hub93", 94)); assertFalse(SmartGraphicsMenu.hubAtLeast(null, 94))
        assertFalse(SmartGraphicsMenu.hubAtLeast("", 94)); assertFalse(SmartGraphicsMenu.hubAtLeast("x94", 94))
        assertFalse("no document", SmartGraphicsMenu.useDefaultHere(1_000L))
        doc("hub93", "place", "City low", 0); sent.clear()
        assertFalse("hub93 would read the 2 as smart mode Off", SmartGraphicsMenu.useDefaultHere(1_000L)); assertTrue(sent.isEmpty())
        doc("hub94", "held", "City low", 0); sent.clear()
        assertFalse(SmartGraphicsMenu.useDefaultHere(1_000L)); assertTrue(sent.isEmpty())
        doc("hub94", "place", "Default", 1); sent.clear()
        assertFalse(SmartGraphicsMenu.useDefaultHere(1_000L)); assertTrue(sent.isEmpty())
        doc("hub94", "place", "City low", 0); sent.clear()
        assertFalse("a stale document", SmartGraphicsMenu.useDefaultHere(1_000L + 3_600_000L)); assertTrue(sent.isEmpty())
        assertTrue(SmartGraphicsMenu.useDefaultHere(1_000L))
        assertEquals(listOf(PadMapModel.fsgDefaultHereCells()), sent)
    }

    @Test fun theAddOnsRefusalsInWords() {
        assertEquals("A macro holds this profile", SmartGraphicsMenu.refusal(SmartGraphicsMenu.Ack("default", false, "held", 1)))
        assertEquals("Already the default here", SmartGraphicsMenu.refusal(SmartGraphicsMenu.Ack("default", false, "default", 1)))
        assertEquals("Not in a fight", SmartGraphicsMenu.refusal(SmartGraphicsMenu.Ack("default", false, "combat", 1)))
        assertNull(SmartGraphicsMenu.refusal(SmartGraphicsMenu.Ack("default", true, null, 1)))
    }

    // ---- frame generation in the running game; the measure file

    @Test fun theQuickMenusLiveChange() {
        assertNull(FrameGen.live)
        assertEquals(SmartGraphicsMenu.FG_LAUNCH, SmartGraphicsMenu.fgFrom())
        FrameGen.noteLive(true, 9)
        assertEquals(FrameGen.Applied(true, FrameGen.sanitizeMultiplier(9)), FrameGen.live)
        assertEquals(SmartGraphicsMenu.FG_LIVE, SmartGraphicsMenu.fgFrom())
        FrameGen.noteLive(false, 3)
        assertEquals(FrameGen.OFF, FrameGen.live)
    }

    @Test fun theMeasureFileSaysItsSourceAndSpot() {
        val r = SmartGraphicsMenu.parseMeasure(JSONObject("""{"type":"fsgm","ok":true,"pk":"city","sp":"map:84","fg":0,"rows":[]}"""))!!
        assertEquals("city", r.place); assertEquals("map:84", r.spot)
        val live = SmartGraphicsMenu.measureJson(r, "thor", "AYN Thor", SmartGraphicsMenu.Frames(false, 2, 0), "t", SmartGraphicsMenu.FG_LIVE)
        assertEquals("live", live.getString("frameGenerationFrom")); assertEquals("map:84", live.getString("spot"))
        assertEquals("city", live.getString("place"))
        val atLaunch = SmartGraphicsMenu.measureJson(r, "thor", "AYN Thor", null, "t", SmartGraphicsMenu.FG_LAUNCH)
        assertEquals("atLaunch", atLaunch.getString("frameGenerationFrom"))
        val old = SmartGraphicsMenu.parseMeasure(JSONObject("""{"type":"fsgm","ok":true,"pk":"city","fg":0,"rows":[]}"""))!!
        assertNull(old.spot)
        assertFalse("an older Hub: no spot", SmartGraphicsMenu.measureJson(old, "thor", "m", null, "t").has("spot"))
        // the start records where frame generation came from
        FrameGen.noteLive(true, 2)
        assertTrue(SmartGraphicsMenu.measure(true))
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "fsgm-live-" + System.nanoTime())
        SmartGraphicsMenu.measureDir = { dir }; SmartGraphicsMenu.log = { }
        SmartGraphicsMenu.fileDevice = { "thor" }; SmartGraphicsMenu.model = { "AYN Thor" }
        val f = SmartGraphicsMenu.onMeasure(JSONObject("""{"type":"fsgm","ok":true,"pk":"city","sp":"map:84","fg":1,"rows":[]}"""))!!
        assertEquals("live", JSONObject(f.readText()).getString("frameGenerationFrom"))
        dir.deleteRecursively()
    }
}
