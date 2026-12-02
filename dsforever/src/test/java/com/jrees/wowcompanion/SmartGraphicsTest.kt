package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * FOREVER SMART GRAPHICS TAKES OVER (the owner, 2026-12-01: "It takes over: while it's installed, DS Forever's frame cap and render size
 * step aside"; "Installed for everyone in the test build: only in your test build, to measure it"). Off-device: the rule (installed and
 * switched on in the game's AddOns list), each of DS Forever's own writes stepping aside while it holds and coming back as before when
 * it does not, Settings > Performance's greyed rows, and the test / release build flag.
 */
class SmartGraphicsTest {
    private lateinit var tmp: File
    private val flavor get() = File(tmp, "_forever_")
    private val choices = HashMap<String, Boolean>()
    private val realTestBuild = ThirdPartyAddons.testBuild
    private val realBaseChoice = ThirdPartyAddons.baseChoice

    @Before fun up() {
        tmp = Files.createTempDirectory("smartgfx").toFile(); flavor.mkdirs()
        ThirdPartyAddons.baseChoice = { false }
        ThirdPartyAddons.noFetch = true
        ThirdPartyAddons.start(object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = choices[k] ?: d
            override fun put(k: String, v: Boolean) { choices[k] = v }
        }, File(tmp, "private"))
        SmartGraphics.store = object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = choices["sg.$k"] ?: d
            override fun put(k: String, v: Boolean) { choices["sg.$k"] = v }
        }
        SmartGraphics.launched = null
    }

    @After fun down() {
        tmp.deleteRecursively()
        choices.clear()                                     // no Install of this test's is left for the next test class
        ThirdPartyAddons.baseChoice = realBaseChoice
        ThirdPartyAddons.testBuild = realTestBuild
        ThirdPartyAddons.noFetch = false
        SmartGraphics.store = null; SmartGraphics.launched = null
    }

    private fun install(toc: Boolean = true) {
        val d = File(flavor, "Interface/AddOns/${SmartGraphics.FOLDER}").apply { mkdirs() }
        if (toc) File(d, "${SmartGraphics.FOLDER}.toc").writeText("## Interface: 16001\n## Version: v1.1.0-beta.3\n")
        File(d, "Core.lua").writeText("local x = 1\n")
    }
    private fun addonsTxt(rel: String, line: String) =
        File(flavor, "WTF/Account/FAKE1/$rel/AddOns.txt".replace("//", "/")).apply { parentFile.mkdirs() }.writeText("$line\n")

    // ---------------------------------------------------------------- the rule
    @Test fun inChargeOnlyWhileInstalledAndSwitchedOn() {
        assertTrue(SmartGraphics.inCharge(present = true, enabled = null))           // no AddOns.txt names it: the game's default, on
        assertTrue(SmartGraphics.inCharge(present = true, enabled = true))
        assertFalse(SmartGraphics.inCharge(present = true, enabled = false))
        assertFalse(SmartGraphics.inCharge(present = false, enabled = true))
        assertFalse(SmartGraphics.inCharge(present = false, enabled = null))
    }

    @Test fun readFromTheGameFolder() {
        assertFalse("not installed", SmartGraphics.read(flavor))
        install(toc = false)
        assertFalse("a folder without its .toc is not an add-on the game loads", SmartGraphics.read(flavor))
        install()
        assertTrue("installed, named by no AddOns.txt", SmartGraphics.read(flavor))
        addonsTxt("", "ForeverSmartGraphics: disabled")
        assertFalse("switched off in the game's AddOns list", SmartGraphics.read(flavor))
        addonsTxt("Realm/Char", "ForeverSmartGraphics: enabled")
        assertTrue("on for a character", SmartGraphics.read(flavor))
    }

    @Test fun theLaunchDecidesAndSettingsFollows() {
        val a = ThirdPartyAddons.SMART_GRAPHICS
        assertFalse(SmartGraphics.atLaunch(flavor)); assertEquals(false, SmartGraphics.launched)
        assertFalse("nothing wanted, nothing in: Settings unchanged", SmartGraphics.inChargeNext())
        install()
        assertTrue(SmartGraphics.atLaunch(flavor)); assertEquals(true, SmartGraphics.launched)
        assertTrue("a copy put in by hand, found in charge", SmartGraphics.inChargeNext())
        ThirdPartyAddons.setCore(a, true)
        assertTrue("its Install: in charge from the next start", SmartGraphics.inChargeNext())
        addonsTxt("", "ForeverSmartGraphics: disabled")
        assertFalse(SmartGraphics.atLaunch(flavor))
        assertFalse("switched off in the game: DS Forever's rows act again", SmartGraphics.inChargeNext())
        // the pure rule behind it
        assertTrue(SmartGraphics.nextStart(wanted = true, managed = false, offInGame = false, launched = null))
        assertFalse(SmartGraphics.nextStart(wanted = true, managed = true, offInGame = true, launched = true))
        assertFalse("Uninstall pressed: back at the next start", SmartGraphics.nextStart(wanted = false, managed = true, offInGame = false, launched = true))
        assertTrue(SmartGraphics.nextStart(wanted = false, managed = false, offInGame = false, launched = true))
        assertFalse(SmartGraphics.nextStart(wanted = false, managed = false, offInGame = false, launched = null))
    }

    // ---------------------------------------------------------------- the frame limit
    @Test fun theFrameLimitStepsAsideAndComesBack() {
        val F = FrameGen
        // in charge: the limiter Off, the player's limit kept aside
        assertEquals(FrameGen.Aside(0, 60), F.asideLimit(true, null, 60))
        assertEquals(FrameGen.Aside(0, 30), F.asideLimit(true, null, 30))
        // a later start in charge: nothing to write, the first limit still kept (never our own Off)
        assertEquals(FrameGen.Aside(null, 60), F.asideLimit(true, 60, 0))
        // the player had it Off already: Off kept aside, nothing written
        assertEquals(FrameGen.Aside(null, 0), F.asideLimit(true, null, 0))
        // gone: the kept limit back while the container is still at our Off, the record dropped
        assertEquals(FrameGen.Aside(60, null), F.asideLimit(false, 60, 0))
        assertEquals("a limit set in the quick menu meanwhile is the player's", FrameGen.Aside(null, null), F.asideLimit(false, 60, 40))
        assertEquals(FrameGen.Aside(null, null), F.asideLimit(false, 0, 0))
        // without it, ever: nothing at all (as today)
        assertEquals(FrameGen.Aside(null, null), F.asideLimit(false, null, 60))
        assertEquals(FrameGen.Aside(null, null), F.asideLimit(false, null, 0))
    }

    @Test fun theLauncherStepsAsideBeforeAnyLimitWrite() {
        val src = File("../app/src/main/java/app/gamenative/utils/LsfgVkManager.kt").readText()
        val fn = src.substringAfter("fun applyDsForever(container: Container) {").substringBefore("\n    }\n")
        val sg = fn.indexOf("SmartGraphics.launched == true")
        assertTrue(sg > 0)
        assertTrue("before the one-time defaults and the Settings pick", sg < fn.indexOf("fg.migrateLimit(") && sg < fn.indexOf("fg.takeAsk()"))
        val inCharge = fn.substringAfter("if (sg) {").substringBefore("\n        }\n")
        assertTrue(inCharge.contains("return"))
        assertFalse("no Settings pick taken while it is in charge", inCharge.contains("takeAsk"))
        assertFalse("Settings keeps the player's limit", inCharge.contains("noteContainer"))
        val launch = File("../app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText()
        val prep = launch.substringAfter("private fun prepareLaunch(").substringBefore("\n}\n")
        assertTrue("decided before the render size", prep.indexOf("SmartGraphics.atLaunch(") in 0 until prep.indexOf("withRenderSize(context, detected)"))
        assertTrue(prep.contains("graphicsAside = com.jrees.wowcompanion.SmartGraphics.launched == true"))
        val with = launch.substringAfter("private fun withRenderSize(").substringBefore("\n}\n")
        assertTrue("render size: the profile's own screen", with.substringBefore("Settings.renderSize").contains("SmartGraphics.launched == true") &&
            with.contains("return p\n"))
    }

    // ---------------------------------------------------------------- the game's FPS cap DS Forever adds
    @Test fun theGamesFpsCapIsNotAddedWhileItIsInCharge() {
        val f = File(tmp, "Config.wtf").apply { writeText("SET developerLog \"1\"\nSET InputDeviceInterfaceStyle \"1\"\n") }
        LauncherSetup.config(f, fpsAside = true)
        assertFalse(f.readText().contains("maxFPS"))
        LauncherSetup.config(f)
        assertTrue("without it, as before: 40 when the file has none", f.readText().contains("SET maxFPS \"40\"") && f.readText().contains("SET useMaxFPS \"1\""))
    }

    // ---------------------------------------------------------------- low-memory graphics in Config.wtf
    private val row = mapOf("Branch" to "us")
    private fun conf(root: File) = File(root, "${WowProduct.LAUNCH.flavorDir}/WTF/Config.wtf").readLines()
        .filter { it.startsWith("SET ") }.associate { l -> l.removePrefix("SET ").split(" ", limit = 2).let { it[0] to it[1] } }
    private fun pick(root: File, key: String, value: String) {
        val f = File(root, "${WowProduct.LAUNCH.flavorDir}/WTF/Config.wtf")
        f.writeText(f.readLines().map { if (it.startsWith("SET $key ")) "SET $key \"$value\"" else it }.joinToString("\n") + "\n")
    }

    @Test fun lowMemoryGraphicsStepAsideAndComeBack() {
        val root = File(tmp, "game")
        val wtf = File(root, "${WowProduct.LAUNCH.flavorDir}/WTF")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row)
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true, lowMemory8 = true)      // an 8 GB Thor, as today
        assertEquals("\"1\"", conf(root)["graphicsViewDistance"]); assertEquals("\"0\"", conf(root)["graphicsTextureResolution"])
        assertTrue(File(wtf, GameConfigWtf.LOW_MEMORY_8GB_SAVED).isFile); assertTrue(File(wtf, GameConfigWtf.LOW_MEMORY_ON).isFile)
        val record = File(wtf, GameConfigWtf.LOW_MEMORY_8GB_SAVED).readText()
        // Smart Graphics raises them in the game; DS Forever's start then writes none of its low values back
        pick(root, "graphicsViewDistance", "7"); pick(root, "graphicsTextureResolution", "2"); pick(root, "graphicsShadowQuality", "4")
        repeat(2) { GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true, lowMemory8 = true, graphicsAside = true) }
        assertEquals("\"7\"", conf(root)["graphicsViewDistance"]); assertEquals("\"2\"", conf(root)["graphicsTextureResolution"])
        assertEquals("\"4\"", conf(root)["graphicsShadowQuality"])
        assertEquals("the player's own values stay recorded for later", record, File(wtf, GameConfigWtf.LOW_MEMORY_8GB_SAVED).readText())
        assertTrue("the marker stays", File(wtf, GameConfigWtf.LOW_MEMORY_ON).isFile)
        // nor are they given back while it is in charge (the setting Off meanwhile: no restore under it either)
        pick(root, "graphicsViewDistance", "1")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = false, lowMemory8 = true, graphicsAside = true)
        assertEquals("\"1\"", conf(root)["graphicsViewDistance"])
        assertTrue(File(wtf, GameConfigWtf.LOW_MEMORY_8GB_SAVED).isFile)
        // removed: the next start is exactly today's
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true, lowMemory8 = true)
        assertEquals("\"1\"", conf(root)["graphicsViewDistance"]); assertEquals("\"0\"", conf(root)["graphicsTextureResolution"])
        assertEquals("\"0\"", conf(root)["graphicsShadowQuality"])
    }

    @Test fun aNewConfigWhileItIsInChargeGetsNoLowValues() {
        val root = File(tmp, "fresh")
        GameConfigWtf.ensure(root, WowProduct.LAUNCH, row, lowMemory = true, lowMemory8 = true, graphicsAside = true)
        val wtf = File(root, "${WowProduct.LAUNCH.flavorDir}/WTF")
        assertEquals("\"2\"", conf(root)["graphicsTextureResolution"])                // the default, not the low-memory 0
        assertNull(conf(root)["graphicsViewDistance"])
        assertFalse(File(wtf, GameConfigWtf.LOW_MEMORY_8GB_SAVED).exists())
        assertFalse(File(wtf, GameConfigWtf.LOW_MEMORY_ON).exists())
    }

    // ---------------------------------------------------------------- Settings > Performance
    @Test fun itsRowsAreGreyedWithANote() {
        val M = PerformanceTileModel
        val today = PerformanceTileModel.State(limit = 60, renderSize = 720, lowGfx = true)
        for (l in M.lines(M.LIMIT, today) + M.lines(M.MEM, today)) assertTrue("today: every button acts (${l.key})", l.off.isEmpty())
        assertEquals("60 fps", M.value(M.LIMIT, today)); assertEquals("", M.status(M.LIMIT, today))
        val sg = today.copy(smartGraphics = true)
        val limit = M.lines(M.LIMIT, sg)
        for (k in listOf(M.L_LIMIT, M.L_RENDER)) {
            val l = limit.first { it.key == k }
            assertEquals("$k: every button greyed", l.words.indices.toSet(), l.off)
            assertTrue("$k: the player's pick still shown", l.chosen >= 0)
        }
        val mem = M.lines(M.MEM, sg)
        assertEquals(setOf(0, 1), mem.first { it.key == M.L_LOWGFX }.off)
        for (l in mem.filter { it.key != M.L_LOWGFX }) assertTrue("${l.key} untouched", l.off.isEmpty())
        assertTrue("frame generation untouched", M.lines(M.FG, sg.copy(hasDll = true, fgOn = true)).all { it.off.isEmpty() || it.key == M.L_FLOW })
        assertEquals(M.SG_VALUE, M.value(M.LIMIT, sg))
        assertEquals("Smart Graphics is in charge", M.status(M.LIMIT, sg))
        assertEquals("Low-memory graphics: Smart Graphics is in charge", M.status(M.MEM, sg.copy(lighterFixed = true)))
    }

    // ---------------------------------------------------------------- test build vs release
    @Test fun installedForEveryoneOnlyInATestBuild() {
        val a = ThirdPartyAddons.SMART_GRAPHICS
        assertFalse("a unit-test build is made without -PdsfTestBuild=true", BuildConfig.TEST_BUILD)
        ThirdPartyAddons.testBuild = realTestBuild
        assertFalse(ThirdPartyAddons.testBuild())
        // release: never wanted by itself, never offered (its card only while a copy is there or on its way)
        assertFalse(ThirdPartyAddons.coreWanted(a)); assertFalse(ThirdPartyAddons.testDefault(a))
        assertFalse(SettingsTabs.shown(SettingsTabs.Block.ADDON_SMART_GRAPHICS))
        // test build: wanted for everyone, its card shown, until the player's Uninstall
        ThirdPartyAddons.testBuild = { true }
        assertTrue(ThirdPartyAddons.coreWanted(a)); assertTrue(ThirdPartyAddons.wanted(a, "core"))
        assertTrue(SettingsTabs.shown(SettingsTabs.Block.ADDON_SMART_GRAPHICS))
        assertFalse("never another add-on", ThirdPartyAddons.testDefault(ThirdPartyAddons.SPARKLES))
        ThirdPartyAddons.setCore(a, false)
        assertFalse("Uninstall stands", ThirdPartyAddons.coreWanted(a))
        // release again with the player's own Install: theirs
        ThirdPartyAddons.testBuild = { false }
        ThirdPartyAddons.setCore(a, true)
        assertTrue(ThirdPartyAddons.coreWanted(a)); assertTrue(SettingsTabs.shown(SettingsTabs.Block.ADDON_SMART_GRAPHICS))
        // how the flag is set: off unless the build asks for it
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("buildConfigField(\"boolean\", \"TEST_BUILD\", ((findProperty(\"dsfTestBuild\") as String?) == \"true\").toString())"))
        val br = File("../tools/build_release.py").readText()
        assertTrue(br.contains("parser.add_argument(\"--test-build\", action='store_true')"))
        assertTrue(br.contains("\"-PdsfTestBuild=\" + (\"true\" if args.test_build else \"false\")"))
    }
}
