package com.jrees.wowcompanion

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import java.io.File

/**
 * SINGLE SCREEN MODE'S LAYOUT ON THE DEVICE (SingleLayout): one per install - the device's own prefs ("single_layout"), never per
 * character (this is where single mode's pieces stand on THIS screen). The shipped default is the APK's assets/[SingleLayout.ASSET]
 * when it is there (a file "Export as default" wrote, dropped in: the bake), else the rule alone.
 *
 * EXPORT AS DEFAULT ([export]): both layouts as [SingleLayout.toJson] writes them, to three places, each tried on its own:
 *  - the app's files dir (filesDir/[SingleLayout.EXPORT_NAME]: `adb shell run-as` reaches it on a debuggable build);
 *  - the app's external files dir (/sdcard/Android/data/<package>/files/: `adb pull` reaches it, no permission needed);
 *  - Download/[SingleLayout.EXPORT_NAME] through the MediaStore (Android 10+: an app may add its OWN files there with no permission;
 *    an earlier export of ours is replaced, never a "(1)" copy) - the developer finds it in Files, or `adb pull /sdcard/Download/...`.
 */
object SingleLayoutStore {
    private const val TAG = "SingleLayout"
    private const val PREFS = "single_layout"
    private const val KEY = "doc"
    /** the saved layout's version ([SingleLayout.VISION_V] once migrated; none = 1) */
    private const val KEY_V = "v"
    @Volatile private var inited = false

    /** the baked default from the assets and the saved layout (once a process; the first host) */
    fun init(ctx: Context) {
        if (inited) return
        inited = true
        val baked = runCatching { ctx.assets.open(SingleLayout.ASSET).use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        SingleLayout.baked = SingleLayout.parse(baked) ?: SingleLayout.Doc()
        if (baked != null) Log.i(TAG, "the baked default read (${SingleLayout.ASSET})")
        val prefs = runCatching { ctx.getSharedPreferences(PREFS, 0) }.getOrNull()
        val saved = runCatching { prefs?.getString(KEY, null) }.getOrNull()
        var doc = SingleLayout.parse(saved)
        // the vision's one migration (SingleLayout.migrate; no prompt): a layout saved before it takes the clusters, the swirl hub and
        // the text steps from the default, once, and is saved so
        val v = prefs?.getInt(KEY_V, 1) ?: 1
        if (doc != null && v < SingleLayout.ROUND2_V) {
            if (v < SingleLayout.VISION_V) doc = SingleLayout.migrate(doc, SingleLayout.baked)
            // round 2 (the user's picks on 1552): the one cast cluster bottom right and the chat bottom left, once, no prompt
            doc = SingleLayout.migrateRound2(doc, SingleLayout.baked)
            runCatching { prefs?.edit()?.putString(KEY, SingleLayout.toJson(doc).toString())?.putInt(KEY_V, SingleLayout.ROUND2_V)?.apply() }
            Log.i(TAG, "the saved layout moved onto the vision's round 2 (from v$v: the cast cluster, the chat)")
        }
        SingleLayout.live = doc ?: SingleLayout.baked
        SingleLayout.changed()
    }

    /** [d] saved as the device's layout, live at once */
    fun save(ctx: Context, d: SingleLayout.Doc) {
        runCatching { ctx.getSharedPreferences(PREFS, 0).edit().putString(KEY, SingleLayout.toJson(d).toString()).putInt(KEY_V, SingleLayout.ROUND2_V).apply() }
            .onFailure { Log.w(TAG, "save: ${it.message}") }
        SingleLayout.live = d
        SingleLayout.changed()
    }

    /** the export's text: both layouts, each rule-placed piece's box as it stands now ([full]) beside the pinned ones */
    fun exportText(d: SingleLayout.Doc, full: Map<SingleLayout.Tab, Map<SingleLayout.Part, SinglePlayLayout.Box>>?): String =
        SingleLayout.toJson(d, full).toString(1)

    /** writes the export to every place it can; returns the places written (for the editor's word and the log) */
    fun export(ctx: Context, text: String): List<String> {
        val out = ArrayList<String>()
        val bytes = text.toByteArray(Charsets.UTF_8)
        runCatching { File(ctx.filesDir, SingleLayout.EXPORT_NAME).writeBytes(bytes); out += File(ctx.filesDir, SingleLayout.EXPORT_NAME).path }
            .onFailure { Log.w(TAG, "export (files): ${it.message}") }
        runCatching { ctx.getExternalFilesDir(null)?.let { d -> File(d, SingleLayout.EXPORT_NAME).writeBytes(bytes); out += File(d, SingleLayout.EXPORT_NAME).path } }
            .onFailure { Log.w(TAG, "export (external files): ${it.message}") }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { if (downloads(ctx, bytes)) out += "/sdcard/Download/${SingleLayout.EXPORT_NAME}" }
            .onFailure { Log.w(TAG, "export (Download): ${it.message}") }
        Log.i(TAG, "exported to ${out.joinToString()}")
        return out
    }

    /** Download/[SingleLayout.EXPORT_NAME] through the MediaStore: our earlier one replaced, else a new one (no permission: our own) */
    private fun downloads(ctx: Context, bytes: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val cr = ctx.contentResolver
        val coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        var uri: android.net.Uri? = null
        cr.query(coll, arrayOf(MediaStore.Downloads._ID), "${MediaStore.Downloads.DISPLAY_NAME} = ?", arrayOf(SingleLayout.EXPORT_NAME), null)?.use { c ->
            if (c.moveToFirst()) uri = android.content.ContentUris.withAppendedId(coll, c.getLong(0))
        }
        if (uri == null) {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, SingleLayout.EXPORT_NAME)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/")
            }
            uri = cr.insert(coll, v)
        }
        val u = uri ?: return false
        cr.openOutputStream(u, "wt")?.use { it.write(bytes) } ?: return false
        return true
    }

    /** tests */
    internal fun forget() { inited = false }
}
