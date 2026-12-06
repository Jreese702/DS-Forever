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
 * FOREVER SMART GRAPHICS: ONLY THE FRAME LIMIT, ONLY WITH SMART MODE ON (the user, 2026-12-03: "the render size should not be affected
 * by the smart graphics at all, only the frame limit when smart mode is on"; was the 12-01 "It takes over"), installed by default only
 * in a test build, its card with Install in a release build ("show the card"). Off-device: the rule (installed and switched on in the
 * game's AddOns list, then smart mode), the frame limit and the FPS cap stepping aside only with smart mode on, render size never,
 * low-memory graphics applying, Settings > Performance's lines (never greyed), the pending smart mode sent once, and the build flag.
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
        SmartGraphics.launched = null; SmartGraphics.limitLaunched = null; SmartGraphics.lowMemLaunched = null
    }

    @After fun down() {
        tmp.deleteRecursively()
        choices.clear()                                     // no Install of this test's is left for the next test class
        ThirdPartyAddons.baseChoice = realBaseChoice
        ThirdPartyAddons.testBuild = realTestBuild
        ThirdPartyAddons.noFetch = false
        SmartGraphics.store = null; SmartGraphics.launched = null; SmartGraphics.limitLaunched = null; SmartGraphics.lowMemLaunched = null
        SmartGraphicsMenu.reset()
    }

    private fun install(toc: Boolean = true) {
        val d = File(flavor, "Interface/AddOns/${SmartGraphics.FOLDER}").apply { mkdirs() }
        if (toc) File(d, "${SmartGraphics.FOLDER}.toc").writeText("## Interface: 16001\n## Version: v1.1.0\n")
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
        val sg = fn.indexOf("SmartGraphics.limitLaunched == true")
        assertTrue(sg > 0)
        assertTrue("before the one-time defaults and the Settings pick", sg < fn.indexOf("fg.migrateLimit(") && sg < fn.indexOf("fg.takeAsk()"))
        val inCharge = fn.substringAfter("if (sg) {").substringBefore("\n        }\n")
        assertTrue(inCharge.contains("return"))
        assertFalse("no Settings pick taken while it is in charge", inCharge.contains("takeAsk"))
        assertFalse("Settings keeps the player's limit", inCharge.contains("noteContainer"))
        val launch = File("../app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText()
        val prep = launch.substringAfter("private fun prepareLaunch(").substringBefore("\n}\n")
        assertTrue("decided before the render size", prep.indexOf("SmartGraphics.atLaunch(") in 0 until prep.indexOf("withRenderSize(context, detected)"))
        assertTrue(prep.contains("graphicsAside = com.jrees.wowcompanion.SmartGraphics.lowMemLaunched == true"))
        val with = launch.substringAfter("private fun withRenderSize(").substringBefore("\n}\n")
        assertFalse("render size: never affected by Smart Graphics (2026-12-03)", with.contains("SmartGraphics.launched") ||
            with.contains("SmartGraphics.limitLaunched") || with.contains("return p\n"))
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

    // ---------------------------------------------------------------- THE RULES (2026-12-03)
    @Test fun theFrameLimitStepsAsideOnlyWithSmartModeOn() {
        assertTrue(SmartGraphics.limitAside(inCharge = true, smartOn = true))
        assertFalse("smart mode off: the player's frame limit applies", SmartGraphics.limitAside(inCharge = true, smartOn = false))
        assertFalse("not installed / switched off in the game", SmartGraphics.limitAside(inCharge = false, smartOn = true))
        assertFalse(SmartGraphics.limitAside(inCharge = false, smartOn = false))
    }

    @Test fun renderSizeIsNeverAsideAndLowMemoryApplies() {
        for (c in listOf(true, false)) for (m in listOf(true, false)) {
            assertFalse("render size never ($c, $m)", SmartGraphics.renderAside(c, m))
            assertFalse("low-memory graphics apply ($c, $m)", SmartGraphics.lowMemAside(c, m))
        }
    }

    @Test fun theStartDecidesFromTheLastSmartModeSeen() {
        install()
        // never seen: the add-on's default (Smart.lua v1.1.0 db.smart.enabled = false) - off
        assertFalse(SmartGraphics.ADDON_DEFAULT_ON)
        assertNull(SmartGraphics.smartLast())
        assertTrue(SmartGraphics.atLaunch(flavor))
        assertEquals(false, SmartGraphics.limitLaunched); assertEquals(false, SmartGraphics.lowMemLaunched)
        // a document says on: the next start sets the frame limit aside; low-memory graphics still apply
        assertTrue(SmartGraphicsMenu.onDoc(org.json.JSONObject("""{"type":"fsg","i":1,"on":1}"""), 1_000L))
        assertEquals(true, SmartGraphics.smartLast())
        assertTrue(SmartGraphics.limitAsideNext())
        assertTrue(SmartGraphics.atLaunch(flavor))
        assertEquals(true, SmartGraphics.limitLaunched); assertEquals(false, SmartGraphics.lowMemLaunched)
        assertTrue(SmartGraphics.limitAsideIn(flavor))
        // the switch pressed off (sent): remembered at the press
        SmartGraphicsMenu.send = { _, _ -> true }
        assertTrue(SmartGraphicsMenu.setMode(false, 2_000L))
        assertEquals(false, SmartGraphics.smartLast())
        SmartGraphics.atLaunch(flavor)
        assertEquals(false, SmartGraphics.limitLaunched)
        // a document of an add-on not loaded says nothing about smart mode
        SmartGraphicsMenu.onDoc(org.json.JSONObject("""{"type":"fsg","i":0,"on":1}"""), 3_000L)
        assertEquals(false, SmartGraphics.smartLast())
        // the pre-game choice wins over the last state seen
        SmartGraphics.setPending(true)
        assertTrue(SmartGraphics.smartNext())
        SmartGraphics.atLaunch(flavor)
        assertEquals(true, SmartGraphics.limitLaunched)
        // switched off in the game's AddOns list: nothing aside, smart mode or not
        addonsTxt("", "ForeverSmartGraphics: disabled")
        SmartGraphics.atLaunch(flavor)
        assertEquals(false, SmartGraphics.limitLaunched)
        // pure
        assertTrue(SmartGraphics.smartNext(pending = true, last = false))
        assertFalse(SmartGraphics.smartNext(pending = false, last = true))
        assertTrue(SmartGraphics.smartNext(pending = null, last = true))
        assertFalse(SmartGraphics.smartNext(pending = null, last = null))
    }

    // ---------------------------------------------------------------- the pre-game smart mode, sent once
    private fun doc(on: Boolean, installed: Boolean = true, cal: SmartGraphicsMenu.Cal = SmartGraphicsMenu.Cal.NONE) =
        SmartGraphicsMenu.Doc(installed = installed, on = on, cal = cal)

    @Test fun thePendingSmartModeIsSentOnceAtTheFirstFreshDocAndNeverInAFight() {
        val sent = ArrayList<Boolean>()
        var ok = true
        val send: (Boolean) -> Boolean = { sent += it; ok }
        assertEquals("nothing pending", SmartGraphics.Sent.NONE, SmartGraphics.pendingOnDoc(doc(false), true, false, send))
        SmartGraphics.setPending(true)
        assertEquals(true, choices["sg.${SmartGraphicsDefault.KEY_DONE}"])           // the test build's one-time default stands down
        assertEquals("in a fight: kept", SmartGraphics.Sent.WAIT, SmartGraphics.pendingOnDoc(doc(false), true, true, send))
        assertEquals("not live: kept", SmartGraphics.Sent.WAIT, SmartGraphics.pendingOnDoc(doc(false), false, false, send))
        assertEquals("Find my best settings runs: kept", SmartGraphics.Sent.WAIT,
            SmartGraphics.pendingOnDoc(doc(false, cal = SmartGraphicsMenu.Cal.RUNNING), true, false, send))
        assertEquals("the add-on not loaded: kept", SmartGraphics.Sent.WAIT, SmartGraphics.pendingOnDoc(doc(false, installed = false), true, false, send))
        assertTrue(sent.isEmpty())
        ok = false
        assertEquals("not sent (no pad): kept", SmartGraphics.Sent.WAIT, SmartGraphics.pendingOnDoc(doc(false), true, false, send))
        ok = true
        assertEquals(SmartGraphics.Sent.SENT, SmartGraphics.pendingOnDoc(doc(false), true, false, send))
        assertEquals("the no-pad try, then the send", listOf(true, true), sent)
        assertNull("cleared", SmartGraphics.pending())
        assertEquals("once: the next document sends nothing", SmartGraphics.Sent.NONE, SmartGraphics.pendingOnDoc(doc(false), true, false, send))
        assertEquals(2, sent.size)
        // the add-on already says the wanted state: cleared, nothing sent
        SmartGraphics.setPending(false)
        assertEquals(SmartGraphics.Sent.SAME, SmartGraphics.pendingOnDoc(doc(false), true, true, send))
        assertNull(SmartGraphics.pending()); assertEquals(2, sent.size)
        // the host's path: before the test build's default, and by the switch's own press
        val host = File("../companion/app/src/main/java/com/jrees/wowcompanion/CompanionHost.kt").readText()
        val fsg = host.substringAfter("\"fsg\" -> if (current && SmartGraphicsMenu.onDoc(msg))").substringBefore("\"acost\"")
        assertTrue(fsg.indexOf("SmartGraphics.pendingOnDoc(d, live, fighting)") in 0 until fsg.indexOf("SmartGraphicsDefault.onDoc("))
    }

    // ---------------------------------------------------------------- Settings > Performance
    @Test fun theFrameLimitLineSaysItIsAsideAndNothingIsGreyed() {
        val M = PerformanceTileModel
        val today = PerformanceTileModel.State(limit = 60, renderSize = 720, lowGfx = true)
        for (l in (M.lines(M.LIMIT, today) + M.lines(M.MEM, today)).filter { it.key != M.L_REC }) assertTrue("today: every button acts (${l.key})", l.off.isEmpty())
        assertEquals("60 fps", M.value(M.LIMIT, today)); assertEquals("", M.status(M.LIMIT, today))
        val aside = today.copy(limitAside = true)
        for (l in (M.lines(M.LIMIT, aside) + M.lines(M.MEM, aside)).filter { it.key != M.L_REC }) assertTrue("smart mode on: nothing greyed (${l.key})", l.off.isEmpty())
        assertEquals("the frame limit line stays (after Use recommended settings)", 1, M.lines(M.LIMIT, aside).indexOfFirst { it.key == M.L_LIMIT })
        assertTrue(M.lines(M.LIMIT, aside).first { it.key == M.L_LIMIT }.chosen >= 0)
        assertEquals(M.SG_VALUE, M.value(M.LIMIT, aside))
        assertEquals("Frame limit: set aside while smart mode is on", M.status(M.LIMIT, aside))
        assertEquals("low-memory graphics: no Smart Graphics line", "Lighter mode: always on for this Thor", M.status(M.MEM, aside.copy(lighterFixed = true)))
        // Settings reads the next start's rule (the frame limit only)
        val tiles = File("../companion/app/src/main/java/com/jrees/wowcompanion/PerformanceTiles.kt").readText()
        assertTrue(tiles.contains("SmartGraphics.limitAsideNext()"))
        assertTrue("render size waits as ever", tiles.contains("renderWaits = up && !restarting"))
    }

    // ---------------------------------------------------------------- test build vs release
    @Test fun installedForEveryoneOnlyInATestBuild() {
        val a = ThirdPartyAddons.SMART_GRAPHICS
        assertFalse("a unit-test build is made without -PdsfTestBuild=true", BuildConfig.TEST_BUILD)
        ThirdPartyAddons.testBuild = realTestBuild
        assertFalse(ThirdPartyAddons.testBuild())
        // release: never wanted by itself, but its card is offered with Install (the user, 2026-12-03: "show the card")
        assertFalse(ThirdPartyAddons.coreWanted(a)); assertFalse(ThirdPartyAddons.testDefault(a))
        assertTrue(SettingsTabs.shown(SettingsTabs.Block.ADDON_SMART_GRAPHICS))
        assertFalse("not installed by default", ThirdPartyAddons.wanted(a, "core"))
        assertTrue(SettingsTabs.Block.ADDON_SMART_GRAPHICS in SettingsTabs.blocks(SettingsTabs.Block.ADDON_SMART_GRAPHICS.group))
        assertEquals("the card's one action: Install", listOf("Install"), AddonCards.lines(a, AddonCards.Env()).first { it.key == "core" }.words)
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
        assertEquals("pressed: on its way, Cancel", listOf("Cancel"), AddonCards.lines(a, AddonCards.Env()).first { it.key == "core" }.words)
        // how the flag is set: off unless the build asks for it
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("buildConfigField(\"boolean\", \"TEST_BUILD\", ((findProperty(\"dsfTestBuild\") as String?) == \"true\").toString())"))
        val br = File("../tools/build_release.py").readText()
        assertTrue(br.contains("parser.add_argument(\"--test-build\", action='store_true')"))
        assertTrue(br.contains("\"-PdsfTestBuild=\" + (\"true\" if args.test_build else \"false\")"))
    }
}
