package com.jrees.wowcompanion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * THE GEAR ART THAT IS ONLY ON BLIZZARD'S SERVERS, for the character picture (Settings.characterArt, off by default). One byte range per
 * file out of the game's archives, only from the servers the game's own .build.info names, never followed to another one, only on an
 * unmetered network, inside the art run and under its stops. What arrives must hash to its keys or it is thrown away. Kept decoded in the
 * app's own storage by content key, so a game update does not bring the same picture again. The art run's worker only.
 */
class FigureNet(private val dir: File, private val clock: () -> Long = { System.currentTimeMillis() }, private val wifi: () -> Boolean,
                private val wanted: () -> Boolean, private val keep: Long = KEEP_BYTES, private val patience: Int = PATIENCE_MS) {
    /** the MD5 of the file, and of its packed form as the archives hold it (hex) */
    data class Keys(val content: String, val encoded: String)
    /** what the open game files know about where a file is */
    interface Source {
        /** null = here, or not known to this build */
        fun keys(file: Int): Keys?
        /** null = in none of the archives this device has the index of (an index is never fetched for a picture) */
        fun where(encoded: String): CdnArchives.Hit?
        /** base URLs; empty = the game's .build.info names none */
        val servers: List<String>
        val path: String
    }

    sealed interface Answer
    class Brought(val files: Int, val bytes: Long) : Answer
    /** no Wi-Fi: nothing is held against the outfit */
    object Waits : Answer
    /** [lost]: the servers were asked and did not deliver */
    class No(val why: String, val lost: Boolean = false) : Answer

    private class Item(val file: Int, val keys: Keys, val hit: CdnArchives.Hit)
    private class Stopped : IOException("stopped")

    private val f = File(dir, "state.json")
    private val s: JSONObject by lazy { runCatching { JSONObject(f.readText()) }.getOrElse { JSONObject() } }
    private fun save() {
        dir.mkdirs()
        val t = File(f.path + ".part"); t.writeText(s.toString())
        if (!t.renameTo(f)) { f.delete(); if (!t.renameTo(f)) throw IOException("could not save") }
    }

    /** [kept] by the key the game files give; without anything brought yet it is not asked for */
    fun keptBy(key: () -> ByteArray?): ByteArray? = if (dir.isDirectory) key()?.let { kept(hex(it)) } else null

    /** a file brought before, whole and right, or null */
    fun kept(content: String?): ByteArray? {
        val x = File(dir, content ?: return null)
        if (!x.isFile) return null
        val b = try { x.readBytes() } catch (e: IOException) { return null }
        if (md5(b) != content) { x.delete(); return null }              // cut by a power loss
        x.setLastModified(clock())
        return b
    }

    /**
     * Brings what [outfit] (its picture's key) lacks: all of [need], or nothing is asked for when that cannot be (a file the archives do not
     * hold, a limit). [since]: when the player switched this on; a rest from before it is over. [checkpoint] throws the run's own stop,
     * [letGo] is the same question for the wait on a server.
     */
    fun bring(outfit: String, need: List<FigureNeed>, src: Source, since: Long, letGo: () -> Boolean, checkpoint: () -> Unit): Answer = try {
        if (!wanted()) No("switched off") else if (!wifi()) Waits
        else try { bringAll(outfit, need, src, since, letGo, checkpoint) } finally { trim() }      // also after a stop: what came until then counts
    } catch (e: IOException) { No("looking it up or saving failed (${e.message})") }

    private fun bringAll(outfit: String, need: List<FigureNeed>, src: Source, since: Long, letGo: () -> Boolean, checkpoint: () -> Unit): Answer {
        val o = outfits().optJSONObject(outfit) ?: JSONObject()
        if (since <= clock() && o.optLong("at") < since || clock() - o.optLong("at") !in 0 until REST_MS) o.put("fails", 0)
        if (o.optInt("fails") >= FAILS) return No("rests after $FAILS failures")
        val files = need.map { it.file }.distinct()
        if (o.optInt("files") + files.size > OUTFIT_FILES) return No("more than $OUTFIT_FILES files for one outfit")
        if (src.servers.isEmpty()) return No("the game's .build.info names no servers")
        val items = LinkedHashMap<String, Item>()
        for (n in files) {
            checkpoint()
            val k = src.keys(n) ?: return No("file $n is not known to the servers' index")
            if (k.encoded in bad()) return No("file $n is locked")
            val h = src.where(k.encoded) ?: return No("file $n is in none of the archives known here")
            items[k.content] = Item(n, k, h)
        }
        val bytes = items.values.sumOf { it.hit.size.toLong() }
        if (o.optLong("bytes") + bytes > OUTFIT_BYTES) return No("more than ${OUTFIT_BYTES shr 20} MB for one outfit")
        if (today() + bytes > DAY_BYTES) return No("more than ${DAY_BYTES shr 20} MB in one day")

        val servers = ArrayList(src.servers.take(SERVERS))
        var got = 0; var lost: String? = null
        for (i in items.values) {
            var why = "no server"; var data: ByteArray? = null
            o.put("files", o.optInt("files") + 1)
            for (server in servers.toList()) {
                checkpoint()
                if (!wanted()) return No("switched off")
                if (!wifi()) return Waits
                // a second server costs the same again: the limits hold for what is asked for, whatever comes of it
                val n = i.hit.size.toLong()
                if (o.optLong("bytes") + n > OUTFIT_BYTES || today() + n > DAY_BYTES) { why = "the limit is reached"; break }
                val day = today() + n
                o.put("bytes", o.optLong("bytes") + n).put("at", clock()); s.put("day", day()).put("dayBytes", day)
                note(outfit, o)
                try {
                    data = unpack(ask(server, src.path, i.hit, letGo), i.keys)
                    break
                } catch (e: Locked) {
                    s.put("bad", JSONArray((bad() + i.keys.encoded).takeLast(100))); save()
                    return No("file ${i.file} is locked")
                } catch (e: Stopped) { checkpoint(); return Waits
                } catch (e: IOException) {
                    CdnHttps.note(server, e)
                    why = "${CdnRetry.describe(e)} from ${server.substringAfter("://")}"
                    servers.remove(server); servers.add(server)        // the other one first from now on
                }
            }
            if (data != null) { store(i.keys.content, data); got++; continue }
            if (!wifi()) return Waits                                   // the network went, not the file
            lost = "file ${i.file}: $why"
            o.put("fails", o.optInt("fails") + 1).put("at", clock()); note(outfit, o)
            if (o.optInt("fails") >= FAILS) break
        }
        return if (lost == null) Brought(got, bytes) else No("$got of ${items.size} files came; $lost", lost = true)
    }

    // ---- what was asked for so far

    private fun outfits(): JSONObject = s.optJSONObject("outfits") ?: JSONObject().also { s.put("outfits", it) }
    private fun bad(): List<String> = s.optJSONArray("bad")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
    private fun day() = clock() / 86_400_000L
    private fun today(): Long = if (s.optLong("day") == day()) s.optLong("dayBytes") else 0L
    private fun note(outfit: String, o: JSONObject) {
        val p = outfits(); p.put(outfit, o)
        p.keys().asSequence().toList().sortedByDescending { p.getJSONObject(it).optLong("at") }.drop(OUTFITS).forEach { p.remove(it) }
        save()
    }

    // ---- the files

    private fun store(content: String, b: ByteArray) {
        dir.mkdirs()
        val t = File(dir, "$content.part"); val to = File(dir, content)
        try { t.writeBytes(b); if (!t.renameTo(to)) { to.delete(); if (!t.renameTo(to)) throw IOException("could not save") } } finally { t.delete() }
        to.setLastModified(clock())
    }
    /** the longest unused go first */
    private fun trim() {
        dir.listFiles { x -> x.name.endsWith(".part") }?.forEach { it.delete() }      // left by a kill
        var sum = 0L
        dir.listFiles { x -> KEY.matches(x.name) }.orEmpty().sortedByDescending { it.lastModified() }.forEach { sum += it.length(); if (sum > keep) it.delete() }
    }

    // ---- one request

    /** the range, asked for on a thread of its own: a silent server never holds the run's worker, which lets go within 50 ms */
    private fun ask(server: String, path: String, hit: CdnArchives.Hit, letGo: () -> Boolean): ByteArray {
        val done = AtomicReference<Any?>(); val drop = AtomicBoolean()
        val t = Thread({ done.set(try { range(server, path, hit, drop) } catch (e: Throwable) { e }) }, "figure-net").apply { isDaemon = true; start() }
        val end = System.nanoTime() + patience * 3_000_000L
        try {
            while (done.get() == null) {
                t.join(50)
                if (letGo()) throw Stopped()
                if (System.nanoTime() > end && done.get() == null) throw java.net.SocketTimeoutException()
            }
        } finally { drop.set(true) }
        return when (val r = done.get()) { is ByteArray -> r; is IOException -> throw r; else -> throw IOException("$r") }
    }

    private fun range(server: String, path: String, hit: CdnArchives.Hit, drop: AtomicBoolean): ByteArray {
        val a = hit.archive; val last = hit.offset + hit.size - 1
        val c = URL("$server/${path.trim('/')}/data/${a.take(2)}/${a.substring(2, 4)}/$a").openConnection() as HttpURLConnection
        var whole = false
        try {
            c.instanceFollowRedirects = false; c.useCaches = false
            c.connectTimeout = patience; c.readTimeout = patience
            // Android's own words here name the device and its build
            c.setRequestProperty("User-Agent", AGENT); c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("Range", "bytes=${hit.offset}-$last")
            if (c.responseCode != 206) throw IOException("HTTP ${c.responseCode}")
            if (c.getHeaderField("Content-Range")?.startsWith("bytes ${hit.offset}-$last/") != true) throw IOException("another range")
            val b = ByteArray(hit.size); var n = 0
            c.inputStream.use { i ->
                while (n < b.size) { if (drop.get()) throw Stopped(); val k = i.read(b, n, minOf(b.size - n, 1 shl 16)); if (k < 0) break; n += k }
                if (n < b.size) throw IOException("cut short ($n of ${b.size} bytes)")
                if (i.read() >= 0) throw IOException("more than asked for")
            }
            whole = true
            return b
        } finally { if (!whole) c.disconnect() }                       // a good one keeps its connection for the next file
    }

    /** a file the game keeps locked (encrypted): no picture comes of it */
    internal class Locked : IOException("locked")

    companion object {
        const val OUTFIT_FILES = 40
        const val OUTFIT_BYTES = 5L shl 20
        const val DAY_BYTES = 25L shl 20
        const val FAILS = 3
        const val REST_MS = 24 * 3_600_000L
        /** all brought files together */
        const val KEEP_BYTES = 48L shl 20
        private const val OUTFITS = 60
        private const val SERVERS = 2
        /** for the connection and for each silence; three times this for one whole file */
        private const val PATIENCE_MS = 8_000
        private const val AGENT = "DS-Forever"
        private const val UNPACKED_MAX = 32L shl 20
        private val KEY = Regex("[0-9a-f]{32}")

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        private fun md5(b: ByteArray, from: Int = 0, n: Int = b.size) = hex(MessageDigest.getInstance("MD5").apply { update(b, from, n) }.digest())

        /**
         * The file out of its packed form (BLTE), every hash checked: the packed form's key is the MD5 of its header, the header holds the
         * MD5 of each block (without a header: the MD5 of it all), and the file itself must hash to its content key. IOException = wrong.
         */
        internal fun unpack(b: ByteArray, keys: Keys): ByteArray {
            fun u32(at: Int) = (0..3).fold(0L) { v, i -> (v shl 8) or (b[at + i].toLong() and 0xff) }
            fun need(ok: Boolean, what: String) { if (!ok) throw IOException("a damaged file ($what)") }
            need(b.size > 8 && String(b, 0, 4, Charsets.ISO_8859_1) == "BLTE", "not BLTE")
            val head = u32(4)
            need(head == 0L || head in 12..b.size.toLong(), "header")
            need(md5(b, 0, if (head == 0L) b.size else head.toInt()) == keys.encoded, "key")
            val out = java.io.ByteArrayOutputStream()
            if (head == 0L) block(b, 8, b.size - 8, -1L, out)
            else {
                val n = (u32(8) and 0xFFFFFF).toInt()
                need(b[8].toInt() == 0x0F && n > 0 && head == 12L + 24L * n, "header")
                need((0 until n).sumOf { u32(12 + 24 * it) } == b.size - head, "length")
                need((0 until n).sumOf { u32(16 + 24 * it) } <= UNPACKED_MAX, "size")
                var at = head.toInt()
                for (i in 0 until n) {
                    val e = 12 + 24 * i; val packed = u32(e).toInt()
                    need(md5(b, at, packed) == hex(b.copyOfRange(e + 8, e + 24)), "block ${i + 1}")
                    block(b, at, packed, u32(e + 4), out)
                    at += packed
                }
            }
            return out.toByteArray().also { need(md5(it) == keys.content, "content") }
        }

        /** one block; [size] unpacked, -1 = not said */
        private fun block(b: ByteArray, at: Int, n: Int, size: Long, out: java.io.ByteArrayOutputStream) {
            if (n < 1) throw IOException("a damaged file (empty block)")
            val before = out.size()
            when (b[at].toInt().toChar()) {
                'N' -> out.write(b, at + 1, n - 1)
                'Z' -> {
                    val z = Inflater(); val buf = ByteArray(1 shl 16)
                    try {
                        z.setInput(b, at + 1, n - 1)
                        while (!z.finished()) {
                            val k = z.inflate(buf)
                            if (k == 0 && (z.needsInput() || z.needsDictionary())) throw IOException("a damaged file (cut block)")
                            out.write(buf, 0, k)
                            if (out.size() > UNPACKED_MAX) throw IOException("a damaged file (size)")
                        }
                    } catch (e: DataFormatException) { throw IOException("a damaged file (packing)") } finally { z.end() }
                }
                'E' -> throw Locked()
                else -> throw IOException("a damaged file (block kind)")
            }
            if (size >= 0 && out.size() - before != size.toInt()) throw IOException("a damaged file (block size)")
        }

        /** the servers a .build.info row names, over HTTPS; none named = none (never the app's built-in ones) */
        internal fun servers(row: Map<String, String>?): List<String> {
            val s = row?.get("CDN Servers"); val h = row?.get("CDN Hosts")
            // without a host and an https server [CdnHttps] would take its own
            if (h.isNullOrBlank() && s.orEmpty().split(' ').none { it.startsWith("https://", ignoreCase = true) && it.length > 8 }) return emptyList()
            return CdnHttps.usable(CdnHttps.servers(s, h))
        }

        /** [g]'s own answers; the archives' indexes are the ones the game or the other art has here already */
        fun source(ctx: Context, g: GameFiles): Source = object : Source {
            private val row = GameFiles.buildRow(g.root)
            private val cache = File(ctx.cacheDir, "casc")
            override val servers = Companion.servers(row)
            override val path = row?.get("CDN Path").orEmpty()
            override fun keys(file: Int) = g.missingKeys(file)?.let { Keys(it.first, it.second) }
            override fun where(encoded: String) = CdnArchives.locate(g.root, cache, row?.get("CDN Key").orEmpty(),
                encoded.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), { _, _ -> false })
        }

        /** a network that costs nothing and reaches the internet (a hotel's sign-in page does not); not sure = no */
        fun wifi(ctx: Context): Boolean = runCatching {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
            val c = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                !c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        }.getOrDefault(false)

        @Volatile private var one: FigureNet? = null
        fun of(ctx: Context): FigureNet = one ?: synchronized(this) { one ?: ctx.applicationContext.let { app ->
            FigureNet(File(app.noBackupFilesDir, "figure-art"), wifi = { wifi(app) }, wanted = { Settings.characterPicture && Settings.characterArt }) }.also { one = it } }
    }
}
