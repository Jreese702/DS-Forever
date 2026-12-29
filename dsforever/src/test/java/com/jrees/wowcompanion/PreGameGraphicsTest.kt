package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE PRE-GAME GRAPHICS SECTION (the user, 2026-12-03, for 1.0.46: a Graphics section in the menu before starting the game with Frame
 * limit, Render size, Low-memory graphics and Smart Graphics on / off), off-device: the buttons and their words, the line under them,
 * the steps, and that each press writes Settings > Performance's own store (one store, not copies). The drawing, the pad and touch
 * are PreGameGraphicsRoomTest's (app module).
 */
class PreGameGraphicsTest {
    private val G = PreGameGraphics
    private fun src(name: String): String =
        listOf("../companion/app/src/main/java/com/jrees/wowcompanion/$name", "companion/app/src/main/java/com/jrees/wowcompanion/$name")
            .map { File(it) }.first { it.isFile }.readText().replace("\r\n", "\n")

    @Test fun fourButtonsWithSmartGraphicsThreeWithout() {
        val s = PreGameGraphics.State(limit = 60, render = 720, lowMem = true, smart = false, limitAside = false)
        assertEquals(listOf(PreGameGraphics.Item.LIMIT, PreGameGraphics.Item.RENDER, PreGameGraphics.Item.LOWMEM, PreGameGraphics.Item.SMART), G.items(s))
        assertEquals("not installed: no Smart graphics button", listOf(PreGameGraphics.Item.LIMIT, PreGameGraphics.Item.RENDER, PreGameGraphics.Item.LOWMEM), G.items(s.copy(smart = null)))
        assertEquals(listOf("Frame limit", "Render size", "Low-memory graphics", "Smart graphics", "Proton", "DXVK"), PreGameGraphics.Item.values().map { it.label })
        assertEquals("the Settings rows' own names", PerformanceTileModel.RENDER_LABEL, PreGameGraphics.Item.RENDER.label)
        assertEquals(PerformanceTileModel.SG_MODE, PreGameGraphics.Item.SMART.label)
    }

    @Test fun theValuesAndTheLine() {
        val s = PreGameGraphics.State(limit = 60, render = 720, lowMem = true, smart = false, limitAside = false)
        assertEquals("60 fps", G.value(PreGameGraphics.Item.LIMIT, s)); assertEquals("Off", G.value(PreGameGraphics.Item.LIMIT, s.copy(limit = 0)))
        assertEquals("720p", G.value(PreGameGraphics.Item.RENDER, s)); assertEquals("540p", G.value(PreGameGraphics.Item.RENDER, s.copy(render = 540)))
        assertEquals("On", G.value(PreGameGraphics.Item.LOWMEM, s)); assertEquals("Off", G.value(PreGameGraphics.Item.LOWMEM, s.copy(lowMem = false)))
        assertEquals("Off", G.value(PreGameGraphics.Item.SMART, s)); assertEquals("On", G.value(PreGameGraphics.Item.SMART, s.copy(smart = true)))
        assertEquals("From the next game start", G.note(s))
        assertEquals("smart mode on: the frame limit's button stays, the line says it is set aside",
            "Frame limit: set aside while smart mode is on", G.note(s.copy(smart = true, limitAside = true)))
        assertTrue(PreGameGraphics.Item.LIMIT in G.items(s.copy(smart = true, limitAside = true)))
    }

    /** the user, 2026-12-28, locked out by the new Proton: "I cant change it back because those settings are only in game lol" */
    @Test fun theTestSwitchesAreThereBeforePlayOnlyWhereOffered() {
        val s = PreGameGraphics.State(limit = 60, render = 720, lowMem = true, smart = true, limitAside = false)
        assertFalse("a published build", PreGameGraphics.Item.PROTON in G.items(s) || PreGameGraphics.Item.DXVK in G.items(s))
        val t = s.copy(proton = true, dxvk = false)
        assertEquals(PreGameGraphics.Item.values().toList(), G.items(t))
        assertEquals("New (test)", G.value(PreGameGraphics.Item.PROTON, t)); assertEquals("Standard", G.value(PreGameGraphics.Item.PROTON, t.copy(proton = false)))
        assertEquals("3.2.1 (test)", G.value(PreGameGraphics.Item.DXVK, t.copy(dxvk = true))); assertEquals("Standard", G.value(PreGameGraphics.Item.DXVK, t))
        assertTrue("ids below Use recommended settings", StartMenu.G0 + PreGameGraphics.Item.values().size <= StartMenu.REC)
    }

    @Test fun aPressStepsToTheNextValue() {
        assertEquals(60, G.next(40, FrameGen.LIMITS)); assertEquals(0, G.next(60, FrameGen.LIMITS)); assertEquals(30, G.next(0, FrameGen.LIMITS))
        assertEquals("a limit set in the quick menu: the first", 30, G.next(45, FrameGen.LIMITS))
        assertEquals("wrapping", 1080, G.next(720, RenderSize.choices(false)))
        assertEquals(900, G.next(1080, RenderSize.choices(false))); assertEquals(540, G.next(720, RenderSize.choices(true)))
        assertEquals(7, G.next(7, emptyList()))
    }

    @Test fun eachPressWritesSettingsPerformancesOwnStore() {
        val g = src("PreGameGraphics.kt")
        val press = g.substringAfter("fun press(i: Item) {").substringBefore("\n    }\n")
        assertTrue(press, "FrameGen.askLimit(it)" in press)
        assertTrue(press, "Settings.renderSize = it" in press)
        assertTrue(press, "Settings.lowMemGraphics = it" in press)
        assertTrue(press, "SmartGraphics.setPending(it)" in press)
        val now = g.substringAfter("fun now(): State {").substringBefore("\n    }\n")
        assertTrue(now, "FrameGen.fpsLimit" in now && "Settings.renderSize" in now && "Settings.lowMemGraphics" in now)
        assertTrue(now, "SmartGraphics.inChargeNext()" in now && "SmartGraphics.smartNext()" in now && "SmartGraphics.limitAsideNext()" in now)
        // Settings > Performance's presses write the same stores
        val tiles = src("PerformanceTiles.kt")
        assertTrue("M.L_LIMIT -> FrameGen.askLimit(" in tiles && "M.L_RENDER -> Settings.renderSize =" in tiles && "Settings.lowMemGraphics = k == 0" in tiles)
        // the Menu: the Graphics button on the chooser only, its section's presses through PreGameGraphics, B back
        assertTrue(StartMenu.graphicsButton(game = false)); assertFalse(StartMenu.graphicsButton(game = true))
        val menu = src("StartMenu.kt")
        assertTrue("GRAPHICS -> graphicsOpen = true" in menu)
        assertTrue("in G0 until G0 + PreGameGraphics.Item.values().size -> PreGameGraphics.press(PreGameGraphics.Item.values()[id - G0])" in menu)
        assertTrue("if (graphicsOpen) { graphicsOpen = false; cursorAfter = GRAPHICS; return true }" in menu)
        assertTrue("ids apart from the region rows", StartMenu.GRAPHICS > StartMenu.ROW0 + GameRegion.ALL.size)
        assertTrue(StartMenu.G0 + PreGameGraphics.Item.values().size <= 100)
        val chooser = src("ChooserPanel.kt")
        assertTrue("KeyEvent.KEYCODE_BUTTON_B -> if (!StartMenu.back()) StartMenu.open = false" in chooser)
    }
}
