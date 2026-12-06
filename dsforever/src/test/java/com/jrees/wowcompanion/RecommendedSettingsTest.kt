package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * USE RECOMMENDED SETTINGS (feat/recommended-settings; the user, 2026-12-06: one button for their own setup, Smart Graphics only if they
 * have it, frame generation only if they have Lossless), off-device on its own stores: what one press sets in each case, Undo back to
 * exactly what the player had (a never-picked default stays never picked), the set forgotten once the player changes a value, the step
 * that gives the user's 50 fps / 90 %, and the confirm line's words. The real stores, the drawing and the pad: PreGameGraphicsRoomTest /
 * PerformanceTilesRoomTest (app module).
 */
class RecommendedSettingsTest {
    private val R = RecommendedSettings
    private val OW = SmartPresets.Place.OPEN_WORLD
    private val CITY = SmartPresets.Place.CITY

    /** the stores as maps: raw (stored) values beside what they act as */
    private class Fake(var sg: Boolean = false, var dll: Boolean = false, var dev: SmartPresets.Device = SmartPresets.Device.THOR) :
        RecommendedSettings.Stores {
        var ask: Int? = null; var note = true; var container = 60
        var render: Int? = null; var lowMem: Boolean? = null
        var pending: Boolean? = null; var last: Boolean? = null; var done = false
        val steps = HashMap<SmartPresets.Place, Int>()
        var gen = RecommendedSettings.Fg(false, 3, 0.55f, false)
        var synced = 0
        val logs = ArrayList<String>()
        override fun limitPick() = FrameGen.LimitPick(ask, note)
        override fun restoreLimitPick(p: FrameGen.LimitPick) { ask = p.ask; note = p.note }
        override fun askLimit(v: Int) { note = false; if (v != limitNow()) ask = v }
        override fun limitNow() = ask ?: container
        override fun renderStored() = render
        override fun setRenderStored(v: Int?) { render = v }
        override fun renderNow() = render ?: RenderSize.DEFAULT
        override fun lowMemStored() = lowMem
        override fun setLowMemStored(v: Boolean?) { lowMem = v }
        override fun lowMemNow() = lowMem ?: false
        override fun sgThere() = sg
        override fun device() = dev
        override fun smartPending() = pending
        override fun setSmartPending(v: Boolean?) { pending = v; if (v != null) done = true }
        override fun smartNext() = SmartGraphics.smartNext(pending, last)
        override fun defaultDone() = done
        override fun setDefaultDone(v: Boolean) { done = v }
        override fun step(place: SmartPresets.Place) = steps[place] ?: SmartPresets.DEFAULT_STEP
        override fun choose(place: SmartPresets.Place, i: Int) { steps[place] = i }
        override fun syncPresets() { synced++ }
        override fun hasLossless() = dll
        override fun fg() = gen
        override fun setFg(f: RecommendedSettings.Fg) { gen = f }
        var keep = false; var rAsk: GameConfigWtf.Resample? = null; var rOurs = false
        override fun keepLimit() = keep
        override fun setKeepLimit(v: Boolean) { keep = v }
        override fun resampleAsk() = rAsk
        override fun setResampleAsk(v: GameConfigWtf.Resample?) { rAsk = v }
        override fun resampleOurs() = rOurs
        /** the launcher's start: the frame limit pick and FidelityFX taken (Settings.resampleTaken) */
        fun start() { ask?.let { container = it }; ask = null; rAsk?.let { rOurs = it == GameConfigWtf.Resample.FSR }; rAsk = null }
        override fun log(line: String) { logs += line }
        fun raw() = listOf(ask, note, container, render, lowMem, pending, last, done, steps.toMap(), gen, keep, rAsk, rOurs)
    }

    @After fun forget() = R.reset()

    /** "Cap at 30 even with SG" (the user's pick 2026-12-06): the limit counted, the target 30 at the 90 % floor */
    @Test fun theStepIs30fpsAt90PercentOnTheThor() {
        for (fg in listOf(true, false)) {
            val i = R.stepFor(SmartPresets.Device.THOR, fg, OW)
            assertEquals("frame generation on: Balanced; off: Sharp (the first 90 % floor)", if (fg) 2 else 3, i)
            val s = SmartPresets.resolve(SmartPresets.Device.THOR, fg, 2, 30, OW, i, smart = false)
            assertEquals("frame generation $fg", 30 to 90, s.target to s.floor)
        }
        // the Thor's one row: the city uses the same step and pair
        assertEquals(listOf(OW), R.plan(true, true, SmartPresets.Device.THOR).steps.keys.toList())
        assertEquals(30 to 90, R.plan(true, true, SmartPresets.Device.THOR).sent)
        assertEquals(30 to 90, R.plan(true, false, SmartPresets.Device.THOR).sent)
    }

    /** the limit stays on with smart mode only for a player who pressed it; everyone else keeps the 12-03 rule */
    @Test fun theLimitStaysOnWithSmartModeOnlyAfterThePress() {
        assertTrue("12-03: in charge and smart mode on = aside", SmartGraphics.limitAside(true, true))
        assertTrue(SmartGraphics.limitAside(true, true, keep = false))
        assertFalse("the recommended set: the limit stays on", SmartGraphics.limitAside(true, true, keep = true))
        assertFalse(SmartGraphics.limitAside(true, false, keep = false))
        val f = Fake(sg = true)
        assertFalse(f.keep)
        R.apply(f); assertTrue(f.keep)
        R.undo(f); assertFalse("Undo: the 12-03 rule back", f.keep)
        // the presets' frames count the limit while it stays on (SmartGraphicsMenu.framesNow's smart flag)
        val dir = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        assertTrue("doc?.on == true && !SmartGraphics.keepLimit()" in File(dir, "SmartGraphicsMenu.kt").readText())
        val sg = File(dir, "SmartGraphics.kt").readText()
        for (call in listOf("limitLaunched = limitAside(v, smart, keepLimit())", "limitAside(read(flavorRoot), smartNext(), keepLimit())",
            "limitAside(inChargeNext(), smartNext(), keepLimit())")) assertTrue(call, call in sg)
    }

    @Test fun theDuoGetsTheNearestStep() {
        // the Duo's table has no 50 fps step: the lowest render 90 % first, then the target
        val p = R.plan(true, true, SmartPresets.Device.DUO)
        assertEquals(setOf(OW, CITY), p.steps.keys)
        assertEquals(4, p.steps[OW]); assertEquals(3, p.steps[CITY])
        assertEquals(28 to 90, p.sent)
        assertEquals(4, R.plan(true, false, SmartPresets.Device.DUO).steps[OW])
    }

    @Test fun withoutSmartGraphicsOrLosslessOnlyTheThreeSettings() {
        val f = Fake(sg = false, dll = false)
        val fgBefore = f.gen
        val p = R.apply(f)
        assertFalse(p.sg); assertFalse(p.fg)
        assertEquals(30, f.limitNow()); assertEquals(720, f.render); assertEquals(true, f.lowMem)
        assertNull("Smart Graphics left alone", f.pending); assertTrue(f.steps.isEmpty()); assertEquals(0, f.synced); assertFalse(f.done)
        assertEquals("frame generation untouched", fgBefore, f.gen)
        assertEquals(listOf("Set: 30 fps", "720p", "Low-memory on", "Resample: FidelityFX", "From the next game start"), R.confirm(p, running = false))
        assertEquals("FidelityFX asked for the next start", GameConfigWtf.Resample.FSR, f.rAsk)
    }

    @Test fun withSmartGraphicsAndLosslessEverything() {
        val f = Fake(sg = true, dll = true)
        val p = R.apply(f)
        assertTrue(p.sg && p.fg)
        assertEquals(true, f.pending); assertTrue(f.smartNext()); assertEquals(2, f.steps[OW]); assertEquals(1, f.synced)
        assertEquals(RecommendedSettings.Fg(true, 2, FrameGen.FLOW_DEFAULT, true), f.gen)
        assertEquals(listOf("Set: 30 fps", "720p", "Low-memory on", "Smart Graphics 30 fps / 90 %", "Frame generation 2x", "Resample: FidelityFX",
            "From the next game start"), R.confirm(p, running = false))
        assertEquals("in the game: Smart Graphics goes now, the rest at a restart", "Smart Graphics now, the rest after a restart",
            R.confirm(p, running = true).last())
        assertEquals("Restart the game to apply", R.confirm(R.plan(false, true, SmartPresets.Device.THOR), running = true).last())
        assertTrue("no set-aside words any more", R.confirm(p, running = false).none { "set aside" in it })
        assertTrue(f.logs.single().startsWith("graphics: recommended settings set"))
    }

    @Test fun smartGraphicsOnlyFrameGenerationOnly() {
        val a = Fake(sg = true, dll = false)
        val fg = a.gen
        assertTrue(R.apply(a).sg); assertEquals("no Lossless: frame generation untouched", fg, a.gen); assertEquals(true, a.pending)
        R.reset()
        val b = Fake(sg = false, dll = true)
        assertTrue(R.apply(b).fg); assertTrue(b.gen.enabled); assertNull(b.pending)
    }

    @Test fun undoPutsBackExactlyWhatThePlayerHad() {
        val f = Fake(sg = true, dll = true)
        f.steps[OW] = 5; f.last = false
        val raw = f.raw()
        R.apply(f)
        assertTrue(R.shown(f) != null)
        assertTrue(R.undo(f))
        assertEquals("every stored value as it was (never-picked defaults stay unset)", raw, f.raw())
        assertNull(R.shown(f)); assertFalse("nothing more to undo", R.undo(f))
        assertTrue(f.logs.last().contains("undone"))
    }

    @Test fun undoAfterTheAddOnTookSmartModeTellsItBack() {
        val f = Fake(sg = true, dll = false)
        f.last = false
        R.apply(f)
        // the add-on's document: the pre-game choice sent, cleared, smart mode on seen
        f.pending = null; f.last = true
        assertTrue(R.undo(f))
        assertEquals("sent back off by the same path", false, f.pending)
        assertFalse(f.smartNext())
    }

    /** FidelityFX's Undo: not written yet = the ask as it was; written at a start = the line back at the next start */
    @Test fun fidelityFxUndoBranches() {
        val a = Fake()
        R.apply(a); assertEquals(GameConfigWtf.Resample.FSR, a.rAsk)
        assertTrue(R.undo(a)); assertNull("never written: nothing to give back", a.rAsk); assertFalse(a.rOurs)
        R.reset()
        val b = Fake()
        R.apply(b); b.start()
        assertTrue(b.rOurs); assertNotNull("the set still stands after the start", R.shown(b))
        assertTrue(R.undo(b)); assertEquals("written: the line back as it was at the next start", GameConfigWtf.Resample.RESTORE, b.rAsk)
        R.reset()
        // an Undo still waiting when the button is pressed again: Undo goes back to that same restore
        val c = Fake(); c.rOurs = true; c.rAsk = GameConfigWtf.Resample.RESTORE
        R.apply(c); assertEquals(GameConfigWtf.Resample.FSR, c.rAsk)
        assertTrue(R.undo(c)); assertEquals(GameConfigWtf.Resample.RESTORE, c.rAsk)
    }

    @Test fun undoAfterAGameStartTookTheLimit() {
        val f = Fake()
        f.container = 60
        R.apply(f)
        // the start wrote the pick into the container and noted it
        f.container = 30; f.ask = null
        assertTrue(R.undo(f))
        assertEquals("the player's 60 asked for again", 60, f.limitNow())
    }

    @Test fun thePlayersLaterChoiceWins() {
        val f = Fake(sg = true, dll = true)
        R.apply(f)
        f.render = 1080                                                  // the player's own pick after
        assertNull("the set no longer stands: no confirm, no Undo", R.shown(f))
        assertFalse(R.undo(f)); assertEquals(1080, f.render)
        R.apply(f)
        f.steps[OW] = 0
        assertNull(R.shown(f))
    }

    @Test fun aSecondPressKeepsTheFirstRecord() {
        val f = Fake()
        f.render = 900
        R.apply(f); R.apply(f)
        assertTrue(R.undo(f)); assertEquals(900, f.render)
    }

    @Test fun neverAppliedByItselfAndTheButtonsWords() {
        // only the two presses call it (the pre-game section, Settings > Performance's line)
        val root = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
            .map { File(it) }.first { it.isDirectory }
        val callers = root.listFiles()!!.filter { it.name.endsWith(".kt") && it.name != "RecommendedSettings.kt" &&
            "RecommendedSettings.apply(" in it.readText() }.map { it.name }.sorted()
        assertEquals(listOf("PerformanceTiles.kt", "PreGameGraphics.kt"), callers)
        assertTrue("M.L_REC -> if (k == 0) RecommendedSettings.apply() else RecommendedSettings.undo()" in File(root, "PerformanceTiles.kt").readText())
        assertTrue("REC -> PreGameGraphics.recommend()" in File(root, "StartMenu.kt").readText())
        val line = PerformanceTileModel.lines(PerformanceTileModel.LIMIT, PerformanceTileModel.State()).first()
        assertEquals(PerformanceTileModel.L_REC, line.key)
        assertEquals(listOf("Use recommended settings", "Undo"), line.words)
        assertEquals("no Undo before a press", setOf(1), line.off)
        val after = PerformanceTileModel.State(rec = listOf("Set: 30 fps", "720p"))
        assertTrue(PerformanceTileModel.lines(PerformanceTileModel.LIMIT, after).first().off.isEmpty())
        assertEquals(listOf("Set: 30 fps", "720p"), PerformanceTileModel.statusParts(PerformanceTileModel.LIMIT, after))
    }

    @Test fun everyWordIsTranslated() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n").map { File(it) }
            .first { it.isDirectory }
        for (l in listOf("es", "fr")) {
            val text = File(dir, "$l.json").readText()
            assertTrue("$l.json keeps CRLF", text.contains("\r\n") && text.replace("\r\n", "").none { it == '\n' })
            Tr.load(l, text)
            val words = R.confirm(R.plan(true, true, SmartPresets.Device.THOR), running = true) +
                R.confirm(R.plan(false, false, SmartPresets.Device.THOR), running = true) +
                listOf(R.NEXT_START, R.BUTTON, R.UNDO)
            for (w in words.filter { it != R.SET_RENDER }) assertTrue("$l: $w", Tr.t(w, l) != w || w.startsWith("Smart Graphics 30"))
            assertEquals("Smart Graphics 28 fps / 90 %", Tr.t("Smart Graphics 28 fps / 90 %", l))
        }
    }
}
