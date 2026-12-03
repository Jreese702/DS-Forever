package app.gamenative.ui.screen.wow

import app.gamenative.ui.screen.wow.auth.BattleNetBrowserLogin
import com.jrees.wowcompanion.GameApi
import com.winlator.core.ProcessHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DIRECTX 12 (EXPERIMENTAL), THE LAUNCH (feat/city-cpu; the owner, 2026-12-02, "Sure" to a test-build switch after "what about using
 * multi core processing?"): the game gets -d3d12 instead of -d3d11 on both routes - the container's execArgs (a saved login) and the
 * browser login's own command - only from [GameApi]'s pick at this start; and one "perf start" line says which.
 */
class GameApiLaunchTest {
    private val launcher by lazy { File("src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt").readText().replace("\r\n", "\n") }
    private fun configBody() = launcher.substringAfter("private fun containerConfig(").substringBefore("\n}\n")

    @After fun restore() { GameApi.launched = null; GameApi.testBuild = { com.jrees.wowcompanion.ThirdPartyAddons.testBuild() } }

    private fun args(command: String) = ProcessHelper.splitCommand("wine explorer /desktop=shell,1920x1080 $command").drop(3).toList()

    @Test fun theBrowserLoginCommandCarriesThisStartsApi() {
        val gamePath = "G:\\_forever_\\Wow-arm64.exe"
        // no start yet in this process: -d3d11, exactly as before
        GameApi.launched = null
        assertEquals(listOf("C:\\wow-session\\wow-session-bridge.exe", "C:\\wow-session\\request-1", gamePath, "-launcherlogin", "-uid", "wowf", "-d3d11"),
            args(BattleNetBrowserLogin.launchCommand("request-1", gamePath, "wowf")))
        // a test build with the switch on: this start chose -d3d12
        GameApi.testBuild = { true }
        GameApi.choose(true)
        assertEquals("-d3d12", args(BattleNetBrowserLogin.launchCommand("request-1", gamePath, "wowf")).last())
        assertFalse("-d3d11" in args(BattleNetBrowserLogin.launchCommand("request-1", gamePath, "wowf")))
        // switched off again (the next start)
        GameApi.choose(false)
        assertEquals("-d3d11", args(BattleNetBrowserLogin.launchCommand("request-1", gamePath, "wowf")).last())
        // a release build never passes -d3d12, whatever is stored
        GameApi.testBuild = { false }
        GameApi.choose(true)
        assertEquals("-d3d11", args(BattleNetBrowserLogin.launchCommand("request-1", gamePath, "wowf")).last())
        // an explicit argument wins
        assertEquals("-d3d12", args(BattleNetBrowserLogin.launchCommand("request-1", gamePath, "wowf", GameApi.D3D12)).last())
    }

    @Test fun theContainersExecArgsAreThisStartsApi() {
        val body = configBody()
        assertTrue("put(\"execArgs\", api)" in body)
        assertFalse("put(\"execArgs\", \"-d3d11\")" in body)
        // the pick is made once per start, before the container's config, from the setting through GameApi (a release build: -d3d11)
        val prep = launcher.substringAfter("val gfx = videoMemoryChoice(context, gpu)").substringBefore("val container = containerManager")
        assertTrue("val api = gameApi()" in prep)
        assertTrue("containerConfig(wineRoot, gpu," in prep && prep.trimEnd().endsWith("gfx, api)"))
        val pick = launcher.substringAfter("private fun gameApi(): String {").substringBefore("\n}\n")
        assertTrue("A.choose(com.jrees.wowcompanion.Settings.d3d12)" in pick)
        assertTrue("getOrDefault(A.D3D11)" in pick)
        // the perf start line, every profile (not only the generic one's perfStart)
        assertTrue("MemWatch.note(line)" in pick && "A.startLine(arg, A.shown())" in pick)
        // no other -d3d11 left hard-coded in the launcher's start
        assertFalse("\"-d3d11\"" in launcher)
    }
}
