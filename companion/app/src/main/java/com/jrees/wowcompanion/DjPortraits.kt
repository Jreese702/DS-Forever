package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * BOSS PORTRAITS, READ FROM THE PLAYER'S OWN ADD-ON (feat/dungeon-journal; the user's pick, 2026-12-10: "Read them from the add-on").
 * The third-party journal add-on keeps its boss pictures as TGA files in its own folder; the game runs inside DS Forever's own container
 * on the device, so that folder is right here: the game's Interface/AddOns (the folder ThirdPartyAddons / ImportedAddons install into:
 * [LauncherHooks.flavorRoot]). NOTHING of the add-on is in the APK or the repo: our Quests.lua (q85) sends, per boss, the path the
 * add-on ITSELF uses for that boss's picture (from its own tables at runtime), relative to AddOns; this reads that file, decodes it
 * ([TgaFile]) and keeps the bitmap in memory. Missing add-on / file / a bad picture: null - the page draws our own skull instead.
 *
 * Read only: nothing is written, nothing is copied out of the add-on's folder. A path from the game is taken only when it is plainly a
 * file under AddOns ([safe]: no "..", no absolute path, plain names). Reads run off the UI thread ([want]); the page redraws when one is
 * ready ([onReady]).
 */
object DjPortraits {
    /** the game's AddOns folder now (null: no game folder picked yet); the off-device tests set their own */
    @Volatile var root: () -> File? = { LauncherHooks.flavorRoot()?.let { File(it, "Interface/AddOns") } }
    /** decode on the caller's thread (the off-device renders) */
    @Volatile var sync = false
    /** a picture read and decoded: the rooms showing the journal redraw ([onReady]) */
    private val ready = CopyOnWriteArrayList<() -> Unit>()

    /**
     * [l] runs on the main thread when a picture was read and decoded; returns its removal, which the Map and Quests rooms hand to
     * their host's end (HostEnds). Before (12-10 to 12-15) they added to a public list and nothing took them off: every host that went
     * stayed whole in it, its rooms, Home, map and art (HostsReleasedTest)
     */
    fun onReady(l: () -> Unit): () -> Unit { ready.add(l); return { ready.remove(l) } }

    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = HashMap<String, Long>()
    private val loading = HashSet<String>()
    private val io by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "dj-portraits").apply { isDaemon = true } } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    /** a file not there is asked for again after this (the add-on installed meanwhile) */
    private const val RETRY_MS = 60_000L

    init { MemWatch.source("djportraits") { cache.snapshot().values.sumOf { it.byteCount.toLong() } } }

    /**
     * pure: [rel] (the add-on's own path, "/" or "\" separated, relative to AddOns, its ".tga" optional) as a safe relative file path,
     * or null when it is not plainly a picture file under AddOns
     */
    fun safe(rel: String?): String? {
        val s = rel?.trim()?.replace('\\', '/')?.trim('/') ?: return null
        if (s.isEmpty() || s.length > 200) return null
        val parts = s.split('/')
        if (parts.size < 2 || parts.size > 8) return null
        for (p in parts) if (p.isEmpty() || p == "." || p == ".." || !Regex("""[A-Za-z0-9 _.'()\-]+""").matches(p)) return null
        val last = parts.last()
        val ext = last.substringAfterLast('.', "")
        return when {
            ext.equals("tga", ignoreCase = true) -> s
            last.contains('.') && ext.isNotEmpty() && !ext.all { it.isDigit() } -> null       // another kind of file
            else -> "$s.tga"
        }
    }

    /** the decoded picture of [rel] if it is in memory; else null, and it is read in the background ([onReady] when it is there) */
    fun get(rel: String?): Bitmap? {
        val s = safe(rel) ?: return null
        cache.get(s)?.let { return it }
        synchronized(this) {
            missing[s]?.let { if (SystemClock.uptimeMillis() - it < RETRY_MS) return null else missing.remove(s) }
            if (sync) return readNow(s)
            if (!loading.add(s)) return null
        }
        io.execute {
            val ok = readNow(s) != null
            synchronized(this) { loading.remove(s) }
            if (ok) main.post { for (l in ready) runCatching { l() } }
        }
        return null
    }

    private fun readNow(s: String): Bitmap? {
        val dir = root() ?: run { synchronized(this) { missing[s] = SystemClock.uptimeMillis() }; return null }
        val bmp = runCatching {
            val f = File(dir, s)
            // a file under AddOns only, as said (a link out of it is not followed)
            if (!f.isFile || f.length() > MAX_BYTES || !f.canonicalPath.startsWith(dir.canonicalPath + File.separator)) null
            else TgaFile.decode(f.readBytes())?.let { Bitmap.createBitmap(it.argb, it.w, it.h, Bitmap.Config.ARGB_8888) }
        }.getOrNull()
        synchronized(this) { if (bmp == null) missing[s] = SystemClock.uptimeMillis() else cache.put(s, bmp) }
        return bmp
    }

    /** everything forgotten (the tests; a new add-on install) */
    @Synchronized fun clear() { cache.evictAll(); missing.clear() }

    /** a portrait file larger than this is not a portrait (128 x 128 x 4 is 64 KB) */
    private const val MAX_BYTES = 1L shl 20
}
