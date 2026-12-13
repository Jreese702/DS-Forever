package com.jrees.wowcompanion

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue 703 (1.0.54, "trying to start the game gets to launching game then immediately crashes"): every Play closed with status 1 in
 * about 0.2 s and the report said "its output: none". #577's capture (GuestOutput) was wired into GuestProgramLauncherComponent only,
 * while DS Forever starts the game through BionicProgramLauncherComponent: the game's start there must hand its output to GuestOutput
 * too, so the next such report says what box64 / Wine said.
 */
class GameStartOutputTest {
    private fun src(): String {
        val rel = "app/src/main/java/com/winlator/xenvironment/components/BionicProgramLauncherComponent.java"
        return listOf(File("../$rel"), File(rel)).first { it.canRead() }.readText()
    }

    @Test fun theBionicStartKeepsItsOutput() {
        val s = src()
        val start = s.substringAfter("// issue 703 (DS Forever)")
        assertTrue("a new run clears the last one's lines", "com.jrees.wowcompanion.GuestOutput.started();" in start)
        assertTrue("its lines go to GuestOutput", "output = com.jrees.wowcompanion.GuestOutput::line;" in start)
        assertTrue("the sink is passed to the game's exec", start.substringBefore("private String getFinalCommand").contains("}, output);"))
    }
}
