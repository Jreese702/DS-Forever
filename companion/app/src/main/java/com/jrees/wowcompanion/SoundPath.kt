package com.jrees.wowcompanion

import java.util.Locale

/**
 * SOUND PATH (the user's pick 2026-12-05, "Lighter sound path": port GameNative's GNAudio, utkarshdalal/GameNative PR 2476, merged
 * 2026-11-30). Settings > Performance > Memory > Sound path: Standard (the default: the PulseAudio daemon, exactly as before) or Direct
 * (lighter: GNAudio, an LGPL-2.1 ALSA plugin that plays straight to Android's AAudio from inside the game's own process; no daemon, no
 * socket). GameNative measured the audio path at 18.4 % -> 5.2 % of a core (Hades II, Retroid Pocket Nova).
 *
 * HOW DIRECT REACHES THE GAME (the launcher, app.gamenative.audio.GnAudio and XServerScreen): the container's audio driver is
 * [DRIVER_DIRECT] ("gnaudio"); Wine's HKCU\Software\Wine\Drivers "Audio" is "alsa" ([wineDriver]), so winealsa.drv is the game's
 * mmdevapi driver; the plugin (usr/lib/alsa-lib) and its config (usr/share/alsa/gamenative.conf, which makes it the default PCM) are
 * copied into the image at the start; the game's environment gets [directEnv] (ALSA_CONFIG_PATH = the stock alsa.conf, then
 * gamenative.conf: the android_aserver.conf of the other ALSA path is left out); the PulseAudio daemon is NOT started ([startsDaemon]).
 * Standard: the driver is "pulseaudio", the registry "pulse", the plugin and its config removed from the image - today's path.
 *
 * Read ONCE per game start (WoWForeverScreen.containerConfig); a change applies from the next game start ([needsRestart]). If the plugin
 * cannot be installed at a start, that start falls back to Standard ([effective]) and says so. No permission is needed: AAudio
 * playback needs none (the plugin opens output streams only; no RECORD_AUDIO). Pure, but for the volatile [launched].
 */
object SoundPath {
    /** the saved choice's key (Settings' prefs) */
    const val KEY = "soundPath"

    /** the row's label and its two buttons (English: the drawing translates) */
    const val ROW_ID = "Sound path"
    const val STANDARD_WORD = "Standard"
    const val DIRECT_WORD = "Direct"

    /** the container's audio driver for each path (Container.audioDriver) */
    const val DRIVER_STANDARD = "pulseaudio"
    const val DRIVER_DIRECT = "gnaudio"

    enum class Choice(val id: String, val words: String, val driver: String) {
        STANDARD("standard", STANDARD_WORD, DRIVER_STANDARD),
        DIRECT("direct", DIRECT_WORD, DRIVER_DIRECT);
    }

    /** the band's buttons, in [Choice] order */
    val SEGMENTS: List<String> = Choice.values().map { it.words }

    /** the default: Standard (the first test build is opt-in) */
    val DEFAULT = Choice.STANDARD

    /** a stored id -> its choice; null or unknown = [DEFAULT] (pure) */
    fun resolve(stored: String?): Choice = Choice.values().firstOrNull { it.id == stored } ?: DEFAULT

    /** a container's audio driver -> its choice; null = not one of ours (alsa, disabled) (pure) */
    fun ofDriver(driver: String?): Choice? = Choice.values().firstOrNull { it.driver == driver }

    /**
     * the start's choice: [chosen], unless Direct could not be installed ([installed] false) - then Standard for this start (a game must
     * never start without sound because a file copy failed) (pure)
     */
    fun effective(chosen: Choice, installed: Boolean): Choice = if (chosen == Choice.DIRECT && !installed) Choice.STANDARD else chosen

    /**
     * Wine's HKCU\Software\Wine\Drivers "Audio" value for a container audio driver: "alsa" for ALSA and for Direct (GNAudio IS an ALSA
     * PCM: winealsa reaches it), "pulse" for PulseAudio, "" for disabled; null = an unknown driver (the registry is left alone) (pure)
     */
    fun wineDriver(audioDriver: String?): String? = when (audioDriver) {
        "alsa", DRIVER_DIRECT -> "alsa"
        DRIVER_STANDARD -> "pulse"
        "disabled" -> ""
        else -> null
    }

    /** the PulseAudio daemon starts for this driver: PulseAudio always; ALSA only for the microphone; Direct never (pure) */
    fun startsDaemon(audioDriver: String?, micEnabled: Boolean): Boolean = when (audioDriver) {
        DRIVER_STANDARD -> true
        "alsa" -> micEnabled
        else -> false
    }

    /** where the plugin and its config go in the image (relative to its root) */
    const val PLUGIN_DIR = "usr/lib/alsa-lib"
    const val PLUGIN = "libasound_module_pcm_gamenative.so"
    const val CONFIG_DIR = "usr/share/alsa"
    const val CONFIG = "gamenative.conf"

    /**
     * the libasound config list for Direct (host paths: libasound is native code in the Android process): the stock alsa.conf first (the
     * image's libasound was built with a config directory that does not exist here), gamenative.conf second so its default PCM wins (pure)
     */
    fun alsaConfigPath(rootDir: String): String = "$rootDir/$CONFIG_DIR/alsa.conf:$rootDir/$CONFIG_DIR/$CONFIG"

    /**
     * the game's environment for Direct: the config list, the plugin directory (the launcher sets the same; said again so this path
     * never depends on it), and GNAudio's low-latency mode OFF (GameNative's default: the platform's usage and buffer) (pure)
     */
    fun directEnv(rootDir: String, lowLatency: Boolean = false): Map<String, String> = linkedMapOf(
        "ALSA_CONFIG_PATH" to alsaConfigPath(rootDir),
        "ALSA_PLUGIN_DIR" to "$rootDir/$PLUGIN_DIR",
        "GNAUDIO_LOW_LATENCY" to if (lowLatency) "1" else "0",
    )

    // ---- what the running game started with (the launcher, at each game start)

    /** the running game's start used this path (after any fallback); null = no game started in this process */
    @Volatile var launched: Choice? = null
        private set

    /** the launcher: this game start's sound path ([used], after any fallback) */
    fun markLaunched(used: Choice) { launched = used }

    /** the off-device tests' way back to "no game started in this process" */
    fun forgetLaunchForTest() { launched = null }

    /** a restart would change the running game's sound path */
    fun needsRestart(launched: Choice?, chosen: Choice): Boolean = launched != null && launched != chosen

    /** the Memory band's hourglass and its status line: the game runs, it started with the other path, no restart under way */
    fun waits(gameUp: Boolean, restarting: Boolean, launched: Choice?, chosen: Choice): Boolean =
        gameUp && !restarting && needsRestart(launched, chosen)

    /** the Memory band's status line after a change (terse; es / fr in the app's i18n) */
    const val NEXT_START = "Sound path: from the next game start"

    /** the start's log / lab line: "sound path: direct (GNAudio to AAudio, no PulseAudio daemon)" (pure) */
    fun startLine(chosen: Choice, used: Choice): String = "sound path: ${used.id} (" + when (used) {
        Choice.STANDARD -> "PulseAudio daemon"
        Choice.DIRECT -> "GNAudio to AAudio, no PulseAudio daemon"
    } + ")" + if (chosen != used) "; ${chosen.id} chosen but the plugin did not install: fell back" else ""

    /** the problem report's line: the choice and what this run's start used (pure) */
    fun reportLine(chosen: Choice, launched: Choice?): String =
        "Sound path: ${chosen.words} chosen; " + when (launched) {
            null -> "no game start in this run"
            chosen -> "this run's game start used it"
            else -> "this run's game start used ${launched.words}" + if (chosen == Choice.DIRECT) " (fallback or a restart is due)" else "; a restart is due"
        }

    // ---- the lab's 5 s sample (test builds): the audio path's CPU

    /** a game thread that carries audio (GNAudio's render thread, AAudio / AudioTrack callbacks, Wine's ALSA / Pulse threads) (pure) */
    fun audioThread(comm: String): Boolean = AUDIO_THREAD.containsMatchIn(comm)
    private val AUDIO_THREAD = Regex("^(gnaudio|AudioTrack|aaudio|AAudio|winealsa|winepulse|pulse|alsa)", RegexOption.IGNORE_CASE)

    /** the PulseAudio daemon's process: its command line carries the bundled binary's name (PulseAudioComponent's own test) (pure) */
    fun isDaemon(cmdline: String): Boolean = "libpulseaudio.so" in cmdline

    /**
     * the sys line's part: "audio direct: daemon -, game audio 3% (gnaudio-render 3%)" / "audio standard: daemon 12%, game audio 1%";
     * [path] null = unknown, [daemonPct] null = no daemon process found, [threads] the game's audio threads and their CPU % (pure)
     */
    fun labPart(path: Choice?, daemonPct: Double?, threads: List<Pair<String, Double>>): String {
        val game = threads.sumOf { it.second }
        val top = threads.sortedByDescending { it.second }.take(2).filter { it.second >= 0.5 }
        return "audio ${path?.id ?: "?"}: daemon " + (daemonPct?.let { "${pct(it)}%" } ?: "-") +
            ", game audio ${pct(game)}%" + if (top.isEmpty()) "" else " (" + top.joinToString(", ") { "${it.first.take(15)} ${pct(it.second)}%" } + ")"
    }

    private fun pct(v: Double) = String.format(Locale.US, "%.1f", v)
}
