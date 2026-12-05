package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * SOUND PATH (the user's pick 2026-12-05, "Lighter sound path": GameNative PR 2476's GNAudio as a setting). Standard (PulseAudio) stays
 * exactly as before and is the default; Direct reaches the game as winealsa -> GNAudio's ALSA plugin -> AAudio, with no PulseAudio
 * daemon; a failed plugin install falls back to Standard for that start; the Memory band carries the row; the lab measures it.
 */
class SoundPathTest {
    private val root = listOf(File(".."), File(".")).first { File(it, "tools/build_release.py").isFile }
    private fun read(p: String) = File(root, p).readText()
    private val xserver by lazy { read("app/src/main/java/app/gamenative/ui/screen/xserver/XServerScreen.kt") }
    private val M = PerformanceTileModel

    @After fun forget() = SoundPath.forgetLaunchForTest()

    @Test fun standardIsTheDefaultAndUnknownValuesReadAsIt() {
        assertEquals(SoundPath.Choice.STANDARD, SoundPath.DEFAULT)
        assertEquals(SoundPath.Choice.STANDARD, SoundPath.resolve(null))
        assertEquals(SoundPath.Choice.STANDARD, SoundPath.resolve("garbage"))
        assertEquals(SoundPath.Choice.DIRECT, SoundPath.resolve("direct"))
        assertEquals(SoundPath.Choice.STANDARD, SoundPath.resolve("standard"))
        assertEquals(listOf("Standard", "Direct"), SoundPath.SEGMENTS)
    }

    @Test fun eachChoiceIsAContainerDriver() {
        // Standard is the driver every container had before (Container.DEFAULT_AUDIO_DRIVER); Direct is GameNative's stored value
        assertEquals("pulseaudio", SoundPath.Choice.STANDARD.driver)
        assertEquals("gnaudio", SoundPath.Choice.DIRECT.driver)
        assertEquals(SoundPath.Choice.DIRECT, SoundPath.ofDriver("gnaudio"))
        assertEquals(SoundPath.Choice.STANDARD, SoundPath.ofDriver("pulseaudio"))
        assertNull(SoundPath.ofDriver("alsa"))
        assertNull(SoundPath.ofDriver(null))
        val container = read("app/src/main/java/com/winlator/container/Container.java")
        assertTrue(container.contains("DEFAULT_AUDIO_DRIVER = \"pulseaudio\""))
        assertTrue(container.contains("AUDIO_DRIVER_GNAUDIO = \"gnaudio\""))
    }

    @Test fun aFailedInstallStartsStandard() {
        assertEquals(SoundPath.Choice.DIRECT, SoundPath.effective(SoundPath.Choice.DIRECT, installed = true))
        assertEquals(SoundPath.Choice.STANDARD, SoundPath.effective(SoundPath.Choice.DIRECT, installed = false))
        assertEquals(SoundPath.Choice.STANDARD, SoundPath.effective(SoundPath.Choice.STANDARD, installed = false))
        assertEquals("sound path: standard (PulseAudio daemon); direct chosen but the plugin did not install: fell back",
            SoundPath.startLine(SoundPath.Choice.DIRECT, SoundPath.Choice.STANDARD))
        assertEquals("sound path: direct (GNAudio to AAudio, no PulseAudio daemon)",
            SoundPath.startLine(SoundPath.Choice.DIRECT, SoundPath.Choice.DIRECT))
    }

    @Test fun wineReachesDirectThroughWinealsa() {
        // GNAudio is an ALSA PCM: Wine's driver is "alsa"; the other three exactly as XServerScreen wrote them before
        assertEquals("alsa", SoundPath.wineDriver("gnaudio"))
        assertEquals("alsa", SoundPath.wineDriver("alsa"))
        assertEquals("pulse", SoundPath.wineDriver("pulseaudio"))
        assertEquals("", SoundPath.wineDriver("disabled"))
        assertNull("an unknown driver leaves the registry alone", SoundPath.wineDriver("something"))
        val reg = xserver.substring(xserver.indexOf("private fun changeWineAudioDriver("), xserver.indexOf("private fun applySoundPath("))
        assertTrue(reg.contains("SoundPath.wineDriver(audioDriver)"))
        assertTrue(reg.contains("\"Audio\", it"))
    }

    @Test fun directStartsNoDaemon() {
        assertTrue(SoundPath.startsDaemon("pulseaudio", micEnabled = false))
        assertFalse(SoundPath.startsDaemon("gnaudio", micEnabled = false))
        assertFalse(SoundPath.startsDaemon("gnaudio", micEnabled = true))
        assertFalse(SoundPath.startsDaemon("alsa", micEnabled = false))
        assertTrue(SoundPath.startsDaemon("alsa", micEnabled = true))
        // the launcher's audio block: Direct's branch first, only env vars (no PulseAudioComponent, no ALSA server)
        val block = xserver.substring(xserver.indexOf("if (xServerState.value.audioDriver == Container.AUDIO_DRIVER_GNAUDIO) {"),
            xserver.indexOf("} else if (xServerState.value.audioDriver == \"alsa\") {"))
        assertTrue(block.contains("SoundPath.directEnv("))
        assertFalse(block.contains("addComponent"))
        assertFalse(block.contains("PULSE_SERVER"))
        // Standard's branch unchanged: the daemon with output on, its socket in PULSE_SERVER
        assertTrue(xserver.contains("} else if (xServerState.value.audioDriver == \"pulseaudio\") {\n" +
            "        envVars.put(\"PULSE_SERVER\", imageFs.getRootDir().getPath() + UnixSocketConfig.PULSE_SERVER_PATH)"))
    }

    @Test fun directEnvNamesTheStockConfigThenGnAudios() {
        val env = SoundPath.directEnv("/data/x/imagefs")
        assertEquals("/data/x/imagefs/usr/share/alsa/alsa.conf:/data/x/imagefs/usr/share/alsa/gamenative.conf", env["ALSA_CONFIG_PATH"])
        assertFalse("never the ALSA server's config", env["ALSA_CONFIG_PATH"]!!.contains("android_aserver"))
        assertEquals("/data/x/imagefs/usr/lib/alsa-lib", env["ALSA_PLUGIN_DIR"])
        assertEquals("0", env["GNAUDIO_LOW_LATENCY"])
        assertEquals("1", SoundPath.directEnv("/r", lowLatency = true)["GNAUDIO_LOW_LATENCY"])
        // the container's vars come after the launcher's own ALSA_CONFIG_PATH, so Direct's list wins (BionicProgramLauncherComponent)
        val launcher = read("app/src/main/java/com/winlator/xenvironment/components/BionicProgramLauncherComponent.java")
        assertTrue(launcher.indexOf("envVars.put(\"ALSA_CONFIG_PATH\"") < launcher.indexOf("envVars.putAll(this.envVars)"))
    }

    @Test fun theInstallComesBeforeTheRegistryWrite() {
        val i = xserver.indexOf("applySoundPath(context, xServerState)")
        assertTrue(i > 0 && i < xserver.indexOf("changeWineAudioDriver(xServerState.value.audioDriver, container, ImageFs.find(context))"))
        val fn = xserver.substring(xserver.indexOf("private fun applySoundPath("), xserver.indexOf("private fun setImagefsContainerVariant("))
        assertTrue(fn.contains("GnAudio.install(context)"))
        assertTrue("Standard takes the plugin out of the image", fn.contains("GnAudio.uninstall(context)"))
        assertTrue(fn.contains("SP.effective(com.jrees.wowcompanion.SoundPath.Choice.DIRECT, ok)"))
        assertTrue(fn.contains("SP.markLaunched(used)"))
        // the WoW container's driver is the setting's, written every start (so Direct -> Standard goes back too)
        val wow = read("app/src/main/java/app/gamenative/ui/screen/wow/WoWForeverScreen.kt")
        val cfg = wow.substring(wow.indexOf("private fun containerConfig("), wow.indexOf("private fun installBundledComponents("))
        assertTrue(cfg.contains("put(\"audioDriver\", runCatching { com.jrees.wowcompanion.Settings.soundPath }"))
        assertTrue(cfg.contains("put(\"containerVariant\", \"bionic\")"))
    }

    @Test fun aRestartWaitsOnlyWhileTheGameRunsTheOtherPath() {
        val D = SoundPath.Choice.DIRECT; val S = SoundPath.Choice.STANDARD
        assertFalse(SoundPath.needsRestart(null, D))
        assertFalse(SoundPath.needsRestart(D, D))
        assertTrue(SoundPath.needsRestart(S, D))
        assertTrue(SoundPath.waits(gameUp = true, restarting = false, launched = S, chosen = D))
        assertFalse(SoundPath.waits(gameUp = false, restarting = false, launched = S, chosen = D))
        assertFalse(SoundPath.waits(gameUp = true, restarting = true, launched = S, chosen = D))
        SoundPath.markLaunched(D)
        assertEquals(D, SoundPath.launched)
        assertEquals("Sound path: Direct chosen; this run's game start used it", SoundPath.reportLine(D, D))
        assertEquals("Sound path: Standard chosen; no game start in this run", SoundPath.reportLine(S, null))
        assertEquals("Sound path: Standard chosen; this run's game start used Direct; a restart is due", SoundPath.reportLine(S, D))
    }

    @Test fun theMemoryBandCarriesTheRow() {
        val s = PerformanceTileModel.State()
        val line = M.lines(M.MEM, s).last()
        assertEquals(M.L_SOUNDPATH, line.key)
        assertEquals("Sound path", line.label)
        assertEquals(listOf("Standard", "Direct"), line.words)
        assertEquals("Standard lit by default", 0, line.chosen)
        assertEquals(1, M.lines(M.MEM, s.copy(soundDirect = true)).last().chosen)
        assertEquals(SoundPath.NEXT_START, M.status(M.MEM, s.copy(soundChanged = true)))
        assertEquals(GameUiTiles.Badge.SENT, M.badge(M.MEM, s.copy(soundWaits = true)))
        assertNull(M.badge(M.MEM, s))
        // seven lines still stack in one column beside the picture
        val band = M.band(16f, 0f, 1208f, M.lines(M.MEM, s))
        assertEquals(7, band.lines.size)
        assertEquals(1, band.lines.map { it.label!!.l }.distinct().size)
        assertTrue(band.lines.first().label!!.l > band.picture.r)
        // translated; reset with the other settings
        for (f in listOf("es.json", "fr.json")) {
            val j = org.json.JSONObject(read("companion/app/src/main/assets/companion/i18n/$f")).getJSONObject("plain")
            for (w in listOf("Sound path", "Standard", "Direct", SoundPath.NEXT_START)) assertTrue("$f $w", j.has(w))
        }
        assertTrue(ResetPlan.PREFS.any { it.key == SoundPath.KEY && it.kind == ResetPlan.Kind.SETTINGS })
    }

    @Test fun theLabSaysThePathAndItsCpu() {
        assertTrue(SoundPath.audioThread("gnaudio-render"))
        assertTrue(SoundPath.audioThread("AudioTrack"))
        assertTrue(SoundPath.audioThread("winealsa"))
        assertFalse(SoundPath.audioThread("wow.exe"))
        assertFalse(SoundPath.audioThread("RenderThread"))
        assertTrue(SoundPath.isDaemon("/data/app/x/lib/arm64/libpulseaudio.so\u0000--system=false"))
        assertFalse(SoundPath.isDaemon("wow.exe"))
        assertEquals("audio standard: daemon 12.3%, game audio 1.0% (AudioTrack 1.0%)",
            SoundPath.labPart(SoundPath.Choice.STANDARD, 12.34, listOf("AudioTrack" to 1.0, "winepulse" to 0.0)))
        assertEquals("audio direct: daemon -, game audio 5.2% (gnaudio-render 4.2%, AudioTrack 1.0%)",
            SoundPath.labPart(SoundPath.Choice.DIRECT, null, listOf("AudioTrack" to 1.0, "gnaudio-render" to 4.2)))
        assertEquals("audio ?: daemon -, game audio 0.0%", SoundPath.labPart(null, null, emptyList()))
        val lab = read("companion/app/src/main/java/com/jrees/wowcompanion/StutterLab.kt")
        assertTrue(lab.contains("audioPart(g, t)"))
        assertTrue(xserver.contains("StutterLab.note(\"lab \$line\")"))
    }

    /** the payload is GameNative's, byte for byte (PR 2476's merge commit), and every notices file says so */
    @Test fun thePayloadIsPinnedAndCredited() {
        val asset = File(root, "app/src/main/assets/gnaudio-guest-20261130.tzst")
        val sha = MessageDigest.getInstance("SHA-256").digest(asset.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("c31153e6ddbfc14503d973a37917ee73629996553b7798d37fd9a5b0600877d8", sha)
        assertTrue(read("app/src/main/java/app/gamenative/audio/GnAudio.kt").contains("PAYLOAD_ASSET = \"gnaudio-guest-20261130.tzst\""))
        for (f in listOf("THIRD_PARTY_NOTICES", "app/src/main/assets/notices/THIRD_PARTY_NOTICES.txt", "SOURCE_PROVENANCE.md",
                "RELEASE_NOTICES.md", "app/src/main/assets/notices/RELEASE_NOTICES.md.txt")) {
            assertTrue(f, read(f).contains("gnaudio-guest-20261130.tzst"))
        }
        val notice = read("THIRD_PARTY_NOTICES")
        assertTrue(notice.contains("LGPL-2.1-or-later") && notice.contains("https://github.com/GameNative/gamenative-audio"))
        for (d in listOf("licenses/gnaudio", "app/src/main/assets/notices/licenses/gnaudio")) {
            assertTrue(d, read("$d/COPYING-LGPL-2.1.txt").contains("GNU LESSER GENERAL PUBLIC LICENSE"))
            assertTrue(d, read("$d/NOTICE.txt").contains("Copyright (C) 2026 GameNative"))
        }
    }
}
