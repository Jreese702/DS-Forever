package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * ISSUE 652 ("DS Forever keeps resetting certain settings": Texture quality back to Low, Resample quality back to Point at every
 * launch); the owner's ruling 2026-12-02, "Player's choice wins": a key the player changes in the game is never written again, our
 * default is written only where the player never set it AND we never wrote it before, keys match in any case (no duplicate line).
 */
class ConfigPlayerWinsTest {
    private val row = mapOf("Branch" to "us")
    private fun wtfDir(root: File) = File(root, "${WowProduct.LAUNCH.flavorDir}/WTF")
    private fun lines(root: File) = File(wtfDir(root), "Config.wtf").readLines()
    private fun conf(root: File) = lines(root).filter { it.startsWith("SET ", ignoreCase = true) }
        .associate { l -> l.drop(4).split(" ", limit = 2).let { it[0].lowercase() to it[1] } }
    private fun count(root: File, key: String) = lines(root).count { it.startsWith("SET $key ", ignoreCase = true) }
    private fun folder(vararg l: String): File = Files.createTempDirectory("cfgwins").toFile().also { root ->
        File(wtfDir(root), "Config.wtf").apply { parentFile.mkdirs() }.writeText(l.joinToString("\n") + "\n")
    }
    private fun fresh(): File = Files.createTempDirectory("cfgwins").toFile()
    /** the game's own save at its exit: [key] set to [value] (in any spelling the file has), or the line dropped (null) */
    private fun game(root: File, key: String, value: String?) {
        val f = File(wtfDir(root), "Config.wtf")
        val had = f.readLines()
        val out = had.mapNotNull { if (it.startsWith("SET $key ", ignoreCase = true)) value?.let { v -> "SET $key \"$v\"" } else it }
        f.writeText((if (value != null && out.none { it.startsWith("SET $key ", ignoreCase = true) }) out + "SET $key \"$value\"" else out)
            .joinToString("\n") + "\n")
    }

    // ------------------------------------------------------------------ Texture: Low-memory graphics on, the player picks Fair

    @Test fun thePlayersTexturePickStaysWithLowMemoryGraphicsOn() {
        val root = fresh()
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)              // an 8 / 12 GB Thor: Low at the first start
        assertEquals("\"0\"", conf(root)["graphicstextureresolution"])
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)              // nothing changed in the game: still ours
        assertEquals("\"0\"", conf(root)["graphicstextureresolution"])
        // the player picks Fair in the game's options (the game moves its sub-setting with it)
        game(root, "graphicsTextureResolution", "1"); game(root, "worldBaseMip", "1")
        repeat(3) { GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true) }
        assertEquals("Fair stays", "\"1\"", conf(root)["graphicstextureresolution"])
        assertEquals("\"1\"", conf(root)["worldbasemip"])
        assertEquals("the whole Texture group is theirs", "\"1\"", conf(root)["componenttexturelevel"])
        assertEquals("the raid Texture, never touched in the game, is still lowered", "\"0\"", conf(root)["raidgraphicstextureresolution"])
    }

    @Test fun aTexturePickAtTheGamesOwnDefaultLineGoneStaysToo() {
        val root = fresh()
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)
        game(root, "graphicsTextureResolution", null)                                   // the game drops a setting at its own default
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)
        assertNull("neither lowered nor added back", conf(root)["graphicstextureresolution"])
    }

    @Test fun aFolderFromBeforeTheRuleKeepsTheFairPickedLastSession() {
        // the reporter's case: an older app wrote Low at every start (its marker there), the player picked Fair, no record yet
        val root = fresh()
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)
        File(wtfDir(root), GameConfigWtf.CONFIG_OURS).delete()
        game(root, "graphicsTextureResolution", "1")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)
        assertEquals("\"1\"", conf(root)["graphicstextureresolution"])
        assertEquals("\"1\"", conf(root)["componenttexturelevel"])
    }

    @Test fun turningLowMemoryGraphicsOnAgainIsThePlayersChoiceToo() {
        val root = fresh()
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)
        game(root, "graphicsTextureResolution", "1")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)
        assertEquals("\"1\"", conf(root)["graphicstextureresolution"])
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = false)           // off: the player's Fair is not "put back"
        assertEquals("\"1\"", conf(root)["graphicstextureresolution"])
        assertEquals("the raid one, still ours at Low, goes back to the default", "\"2\"", conf(root)["raidgraphicstextureresolution"])
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)            // on again in Settings: Low once more
        assertEquals("\"0\"", conf(root)["graphicstextureresolution"])
        game(root, "graphicsTextureResolution", "3")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true)
        assertEquals("and the next pick in the game wins again", "\"3\"", conf(root)["graphicstextureresolution"])
    }

    // ------------------------------------------------------------------ Resample: our Point never replaces or doubles the player's

    @Test fun resampleIsWrittenOnceThenThePlayersLineGoneStaysGone() {
        val root = fresh()
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row)
        assertEquals("a new file: our default", "\"0\"", conf(root)["resamplequality"])
        game(root, "ResampleQuality", null)                       // the player picks the game's own default (FidelityFX): no line
        repeat(2) { GameConfigWtf.ensure(root, WowProduct.LAUNCH, row) }
        assertNull("Point is not added back", conf(root)["resamplequality"])
        game(root, "ResampleQuality", "3")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row)
        assertEquals("\"3\"", conf(root)["resamplequality"])
    }

    @Test fun anOlderFolderWithNoResampleLineGetsNoPoint() {
        // a folder DS Forever ran in before (#293's marker): every start added the missing default, so a missing line was dropped by
        // the game - the player's pick
        val root = folder("SET gxApi \"D3D11\"", "SET RenderScale \"0.75\"")
        File(wtfDir(root), GameConfigWtf.LEGACY_DONE).writeText("")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row)
        assertNull(conf(root)["resamplequality"])
        assertEquals("\"0.75\"", conf(root)["renderscale"])
        // a folder DS Forever never ran in: the player never set it, we never wrote it - the default goes in once
        val never = folder("SET gxApi \"D3D11\"")
        GameConfigWtf.ensure(root = never, product = WowProduct.LAUNCH, row = row)
        assertEquals("\"0\"", conf(never)["resamplequality"])
    }

    @Test fun keysMatchInAnyCaseSoNoDuplicateLine() {
        val root = folder("SET resampleQuality \"3\"", "SET GxMaximize \"1\"", "SET renderscale \"0.8\"")
        repeat(2) { GameConfigWtf.ensure(root, WowProduct.LAUNCH, row) }
        assertEquals(1, count(root, "ResampleQuality")); assertEquals("\"3\"", conf(root)["resamplequality"])
        assertEquals(1, count(root, "RenderScale")); assertEquals("\"0.8\"", conf(root)["renderscale"])
        assertEquals("the game's spelling, no second gxMaximize", 1, count(root, "gxMaximize"))
    }

    @Test fun theDuplicateAnOlderStartAppendedGoesThePlayersValueStays() {
        val root = folder("SET resampleQuality \"3\"", "SET gxApi \"D3D11\"", "SET ResampleQuality \"0\"")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row)
        assertEquals(1, count(root, "ResampleQuality"))
        assertEquals("\"3\"", conf(root)["resamplequality"])
    }

    // ------------------------------------------------------------------ the pure parts

    @Test fun theRecordSaysWhoseEachKeyIs() {
        val ours = mapOf<String, String?>("ResampleQuality" to "\"0\"", "graphicsTextureResolution" to "\"0\"")
        val p = GameConfigWtf.playersOf(ours, mapOf("ResampleQuality" to "\"0\"", "graphicsTextureResolution" to "\"1\""),
            lowMem = true, lowStart = false, lowWasOn = false, ranBefore = true)
        assertFalse("still our value", "ResampleQuality" in p)
        assertTrue("graphicsTextureResolution" in p && "worldBaseMip" in p && "componentTextureLevel" in p)
        assertFalse("RAIDworldBaseMip" in p)
        assertTrue("1.000 is 1", GameConfigWtf.sameValue("\"1.000\"", "1"))
        assertFalse(GameConfigWtf.sameValue(null, "\"0\""))
        val again = GameConfigWtf.playersOf(mapOf("graphicsTextureResolution" to GameConfigWtf.PLAYERS), emptyMap(),
            lowMem = true, lowStart = true, lowWasOn = false, ranBefore = true)
        assertFalse("Low-memory graphics turned on: ours again", "graphicsTextureResolution" in again)
    }
}
