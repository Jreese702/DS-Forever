package app.gamenative.audio

import android.content.Context
import com.jrees.wowcompanion.SoundPath
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.ImageFs
import timber.log.Timber
import java.io.File

/**
 * GNAUDIO, THE DIRECT SOUND PATH (Settings > Performance > Memory > Sound path: Direct; SoundPath). Ported from GameNative PR 2476
 * (utkarshdalal/GameNative, merged 2026-11-30, app/gamenative/audio/GameNativeAudio.kt): GNAudio (github.com/GameNative/gamenative-audio,
 * LGPL-2.1-or-later) is an ALSA PCM plugin that plays to Android's AAudio from inside the game's own process. The asset [PAYLOAD_ASSET]
 * is GameNative's own payload, byte for byte (THIRD_PARTY_NOTICES: "GNAudio"): two files, the plugin and its ALSA config.
 *
 * DS Forever's changes to GameNative's version: the payload is unpacked into DS Forever's own files dir ([STAGE_DIR]), never into the
 * shared Proton folder; the plugin is a separate file loaded by the image's libasound at run time (LGPL-2.1 section 6 (b)), never linked
 * into the app; [install] says false on any failure so the start falls back to Standard (SoundPath.effective).
 */
object GnAudio {
    /** GameNative's payload (gamenative-audio-guest.tzst at their merge commit c1dc119e), renamed with its date */
    const val PAYLOAD_ASSET = "gnaudio-guest-20261130.tzst"

    /** where the payload is unpacked (DS Forever's files dir), before the two files are copied into the image */
    private const val STAGE_DIR = "gnaudio"

    private fun pluginIn(root: File) = File(File(root, SoundPath.PLUGIN_DIR), SoundPath.PLUGIN)
    private fun configIn(root: File) = File(File(root, SoundPath.CONFIG_DIR), SoundPath.CONFIG)

    /** the libasound config list for the game's environment (host paths) */
    @JvmStatic
    fun configPath(context: Context): String = SoundPath.alsaConfigPath(ImageFs.find(context).rootDir.path)

    /**
     * Direct's two files into the image (usr/lib/alsa-lib/libasound_module_pcm_gamenative.so, usr/share/alsa/gamenative.conf), from the
     * APK's payload (unpacked each start, so the APK's asset is what runs; a file already the same is not rewritten). False = Direct
     * cannot run this start (logged): the caller starts Standard instead.
     */
    @JvmStatic
    fun install(context: Context): Boolean = try {
        val stage = File(context.filesDir, STAGE_DIR)
        stage.mkdirs()
        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context.assets, PAYLOAD_ASSET, stage)) {
            Timber.w("GNAudio: could not unpack %s", PAYLOAD_ASSET)
            false
        } else {
            val plugin = File(File(stage, "alsa-lib"), SoundPath.PLUGIN)
            val config = File(stage, SoundPath.CONFIG)
            if (!plugin.isFile || !config.isFile) {
                Timber.w("GNAudio: the payload has no %s or no %s", SoundPath.PLUGIN, SoundPath.CONFIG)
                false
            } else {
                val root = ImageFs.find(context).rootDir
                copyInto(plugin, pluginIn(root))
                copyInto(config, configIn(root))
                Timber.i("GNAudio: installed; ALSA_CONFIG_PATH=%s", configPath(context))
                true
            }
        }
    } catch (e: Exception) {
        Timber.w(e, "GNAudio: install failed")
        false
    }

    /** Standard (or any other driver): the two files out of the image, so libasound never sees the plugin's default PCM */
    @JvmStatic
    fun uninstall(context: Context) {
        runCatching {
            val root = ImageFs.find(context).rootDir
            val a = pluginIn(root).delete()
            val b = configIn(root).delete()
            if (a || b) Timber.i("GNAudio: removed from the image")
        }.onFailure { Timber.w(it, "GNAudio: remove failed") }
    }

    private fun copyInto(source: File, target: File) {
        if (target.isFile && target.length() == source.length() && target.readBytes().contentEquals(source.readBytes())) return
        target.parentFile?.mkdirs()
        source.inputStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        target.setReadable(true, false)
        target.setExecutable(true, false)
    }
}
