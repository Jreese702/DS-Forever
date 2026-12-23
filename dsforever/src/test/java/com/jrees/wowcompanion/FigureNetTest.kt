package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Collections
import java.util.zip.Deflater
import kotlin.concurrent.thread

/** THE CHARACTER PICTURE'S DOWNLOADS against a server on this machine only: what is asked for, what is refused, and when nothing is asked at all. */
class FigureNetTest {
    private val dir: File = Files.createTempDirectory("figure-net").toFile()
    private var now = 1_000_000_000_000L
    private var wifi = true
    private var on = true
    private val closing = ArrayList<() -> Unit>()
    @After fun end() { closing.forEach { it() }; dir.deleteRecursively() }

    private fun md5(b: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(b)
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private fun zip(b: ByteArray): ByteArray { val d = Deflater(); d.setInput(b); d.finish(); val o = ByteArray(b.size + 100); return o.copyOf(d.deflate(o)) }

    /** a file as the archives hold it: two blocks, one packed ([kinds]) */
    private fun pack(data: ByteArray, kinds: String = "NZ"): ByteArray {
        val parts = kinds.mapIndexed { i, k -> val p = data.copyOfRange(data.size * i / kinds.length, data.size * (i + 1) / kinds.length)
            (byteArrayOf(k.code.toByte()) + if (k == 'Z') zip(p) else p) to p.size }
        val h = ByteBuffer.allocate(12 + 24 * parts.size).put("BLTE".toByteArray()).putInt(12 + 24 * parts.size).putInt(0x0F000000 or parts.size)
        parts.forEach { (x, n) -> h.putInt(x.size).putInt(n).put(md5(x)) }
        return h.array() + parts.map { it.first }.reduce { a, b -> a + b }
    }
    private fun keys(data: ByteArray, packed: ByteArray) = FigureNet.Keys(hex(md5(data)), hex(md5(packed.copyOf(ByteBuffer.wrap(packed).getInt(4).let { if (it == 0) packed.size else it }))))

    private class Asked(val line: String, val heads: Map<String, String>)
    /** [answer] gets the asked range and gives the whole reply; null = it stays silent */
    private inner class Server(val slow: Boolean = false, val answer: (Asked, Int, Int) -> ByteArray?) {
        val asked: MutableList<Asked> = Collections.synchronizedList(ArrayList())
        private val s = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${s.localPort}"
        init {
            closing += { s.close() }
            thread(isDaemon = true) { while (true) { val c = try { s.accept() } catch (e: Exception) { break }
                closing += { c.close() }
                thread(isDaemon = true) { runCatching {
                    val r = c.getInputStream().bufferedReader(); val line = r.readLine()
                    val h = generateSequence { r.readLine().takeIf { !it.isNullOrEmpty() } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(": ") }
                    val a = Asked(line, h); asked += a
                    val (from, to) = h.getValue("range").removePrefix("bytes=").split('-').map { it.toInt() }
                    answer(a, from, to)?.let { b -> val o = c.getOutputStream()
                        if (slow) for (x in b.toList().chunked(20)) { o.write(x.toByteArray()); o.flush(); Thread.sleep(40) } else o.write(b)
                        o.flush(); c.close() }
                } } } }
        }
    }
    private fun reply(body: ByteArray, from: Int, code: Int = 206, length: Int = body.size, more: String = ""): ByteArray =
        ("HTTP/1.1 $code X\r\nContent-Length: $length\r\nContent-Range: bytes $from-${from + length - 1}/9999999\r\n${more}Connection: close\r\n\r\n").toByteArray() + body

    /** one archive with [n] files of [size] bytes in it, numbered from 1 */
    private inner class Archive(n: Int, size: Int = 3000, kinds: String = "NZ") {
        val name = "ab".repeat(16)
        val files = List(n) { i -> ByteArray(size) { (it * 31 + i * 7 + (it shr 7)).toByte() } }
        val packed = files.map { pack(it, kinds) }
        val keys = files.zip(packed) { a, b -> keys(a, b) }
        val at = packed.runningFold(100) { a, b -> a + b.size }
        val bytes = ByteArrayOutputStream().also { o -> o.write(ByteArray(100)); packed.forEach { o.write(it) } }.toByteArray()
        val need = List(n) { FigureNeed(it + 1, FigureKind.TEXTURE) }
        var looked = 0
        fun source(vararg urls: String, sized: Int? = null, known: (Int) -> Boolean = { true }) = object : FigureNet.Source {
            override fun keys(file: Int) = keys[file - 1].also { looked++ }
            override fun where(encoded: String) = keys.indexOfFirst { it.encoded == encoded }.takeIf { known(it + 1) }?.let { CdnArchives.Hit(name, sized ?: packed[it].size, at[it].toLong()) }
            override val servers = urls.toList()
            override val path = "tpr/wow"
        }
        fun good() = Server { _, a, b -> reply(bytes.copyOfRange(a, b + 1), a) }
    }

    private fun net(keep: Long = FigureNet.KEEP_BYTES, patience: Int = 3_000) = FigureNet(dir, { now }, { wifi }, { on }, keep, patience)
    private fun FigureNet.go(a: Archive, src: FigureNet.Source, outfit: String = "o", need: List<FigureNeed> = a.need, since: Long = 1, letGo: () -> Boolean = { false }, check: () -> Unit = {}) =
        bring(outfit, need, src, since, letGo, check)

    @Test fun rightFilesArriveAndStay() {
        val a = Archive(4); val s = a.good()
        val r = net().go(a, a.source(s.url)) as FigureNet.Brought
        assertEquals(4, r.files); assertEquals(a.packed.sumOf { it.size }.toLong(), r.bytes)
        assertEquals("one request a file", 4, s.asked.size)
        for (i in 0..3) assertArrayEquals(a.files[i], net().kept(a.keys[i].content))
        val q = s.asked[1]
        assertEquals("GET /tpr/wow/data/ab/ab/${a.name} HTTP/1.1", q.line)
        assertEquals("bytes=${a.at[1]}-${a.at[2] - 1}", q.heads["range"])
        assertEquals("a plain name", "DS-Forever", q.heads["user-agent"])
        assertEquals("nothing else is told", setOf("range", "user-agent", "accept-encoding"), q.heads.keys - setOf("host", "accept", "connection", "cache-control", "pragma"))
        // cut by a power loss: not used, and gone
        File(dir, a.keys[0].content).writeBytes(ByteArray(10)); assertNull(net().kept(a.keys[0].content)); assertFalse(File(dir, a.keys[0].content).exists())
        assertNull(net().kept(null))
    }

    @Test fun offAndWithoutWifiNothingIsAsked() {
        val a = Archive(2); val s = a.good()
        on = false; assertTrue(net().go(a, a.source(s.url)) is FigureNet.No)
        on = true; wifi = false; assertEquals(FigureNet.Waits, net().go(a, a.source(s.url)))
        assertEquals("not even looked up", 0, a.looked); assertEquals(0, s.asked.size); assertTrue("nothing written", dir.list()!!.isEmpty())
        // switched off, or the Wi-Fi gone, between two files
        val b = Archive(3); var n = 0
        wifi = true; val t = b.good(); net().go(b, b.source(t.url), check = { if (++n == 5) on = false }); assertEquals(1, t.asked.size)
        on = true; n = 0; assertEquals(FigureNet.Waits, net().go(b, b.source(t.url), "p", check = { if (++n == 5) wifi = false })); assertEquals(2, t.asked.size)
    }

    @Test fun aWrongOneIsThrownAway() {
        val a = Archive(1); val g = a.packed[0]
        fun bad(change: (ByteArray) -> Unit) = Server { _, f, t -> reply(a.bytes.copyOfRange(f, t + 1).also(change), f) }
        for ((k, change) in listOf<(ByteArray) -> Unit>({ it[g.size - 1]++ }, { it[13]++ }, { it[70]++ }, { it.fill(65) }).withIndex()) {
            val s = bad(change); val r = net().go(a, a.source(s.url), "o$k") as FigureNet.No
            assertTrue(r.why, "damaged" in r.why); assertEquals(1, s.asked.size)
            assertNull(net().kept(a.keys[0].content)); assertEquals(listOf("state.json"), dir.list()!!.toList())
        }
        // the other server has it right
        val s = bad { it[g.size - 1]++ }; val t = a.good()
        assertTrue(net().go(a, a.source(s.url, t.url), "p") is FigureNet.Brought); assertArrayEquals(a.files[0], net().kept(a.keys[0].content))
    }

    @Test fun otherAnswersAreNotTaken() {
        val a = Archive(1); val other = a.good()
        fun why(s: Server, k: String) = (net(patience = 300).go(a, a.source(s.url), k) as FigureNet.No).why
        val part = Server { _, f, t -> reply(a.bytes.copyOfRange(f, t - 50), f, length = t - f + 1) }
        why(part, "cut").let { assertTrue(it, "cut short" in it || "network error" in it) }
        val away = Server { _, f, _ -> reply(ByteArray(0), f, 302, more = "Location: ${other.url}/x\r\n") }
        assertTrue("HTTP 302" in why(away, "away")); assertEquals("never followed", 0, other.asked.size)
        assertTrue("HTTP 200" in why(Server { _, f, t -> reply(a.bytes.copyOfRange(f, t + 1), f, 200) }, "all"))
        assertTrue("another range" in why(Server { _, f, t -> reply(a.bytes.copyOfRange(f, t + 1), f + 1) }, "range"))
        assertTrue("more than asked" in why(Server { _, f, t -> reply(a.bytes.copyOfRange(f, t + 1) + 1, f).let { r -> String(r, Charsets.ISO_8859_1).replace("bytes $f-${t + 1}/", "bytes $f-$t/").toByteArray(Charsets.ISO_8859_1) } }, "more"))
        val t0 = System.nanoTime()
        assertTrue("timed out" in why(Server { _, _, _ -> null }, "silent")); assertTrue((System.nanoTime() - t0) / 1_000_000 < 3_000)
        assertNull(net().kept(a.keys[0].content))
        // a slow drip is no answer either: three times the patience for the whole file
        val drip = Server(slow = true) { _, f, t -> reply(a.bytes.copyOfRange(f, t + 1), f) }; val t1 = System.nanoTime()
        assertTrue("timed out" in why(drip, "drip")); assertTrue((System.nanoTime() - t1) / 1_000_000 < 3_000)
        assertTrue("no servers named", "names no servers" in (net().go(a, a.source(), "none") as FigureNet.No).why)
    }

    @Test fun threeFailuresAreEnough() {
        val a = Archive(6); val s = Server { _, f, _ -> reply(ByteArray(0), f, 503) }
        assertTrue(net().go(a, a.source(s.url)) is FigureNet.No); assertEquals(3, s.asked.size)
        val g = a.good()
        assertTrue("it rests, also after a restart", "rests" in (net().go(a, a.source(g.url)) as FigureNet.No).why); assertEquals(0, g.asked.size)
        assertTrue("another outfit does not", net().go(a, a.source(g.url), "next", a.need.take(2)) is FigureNet.Brought)
        assertTrue("asked and not delivered", (net().go(a, a.source(s.url), "third") as FigureNet.No).lost)
        now += 86_400_000L; assertTrue("a day later", net().go(a, a.source(g.url), "third") is FigureNet.Brought)
        assertTrue((net().go(a, a.source(s.url), "fourth") as FigureNet.No).lost)
        now += 5; assertTrue("switched off and on by the player", net().go(a, a.source(g.url), "fourth", since = now) is FigureNet.Brought)
    }

    @Test fun theLimitsHoldBeforeTheFirstRequest() {
        val a = Archive(41, 40); val s = a.good()
        assertTrue("more than 40 files" in (net().go(a, a.source(s.url)) as FigureNet.No).why)
        assertTrue(net().go(a, a.source(s.url), need = a.need.take(39)) is FigureNet.Brought); assertEquals(39, s.asked.size)
        assertTrue("both rounds count", net().go(a, a.source(s.url), need = a.need.takeLast(2)) is FigureNet.No); assertEquals(39, s.asked.size)
        val b = Archive(6, 990_000, "N"); val t = b.good()
        assertTrue("more than 5 MB" in (net().go(b, b.source(t.url), "b") as FigureNet.No).why); assertEquals(0, t.asked.size)
        // 25 MB a day
        for (i in 0..4) assertTrue("outfit $i", net().go(b, b.source(t.url), "b$i", b.need.take(5)) is FigureNet.Brought)
        assertTrue("one day" in (net().go(b, b.source(t.url), "c", b.need.take(2)) as FigureNet.No).why); assertEquals(25, t.asked.size)
        now += 86_400_000L; net().go(b, b.source(t.url), "c", b.need.take(2)).let { assertTrue((it as? FigureNet.No)?.why ?: "", it is FigureNet.Brought) }
        // a file no archive here has: nothing of the outfit is asked for
        val n = t.asked.size
        assertTrue("none of the archives" in (net().go(b, b.source(t.url, known = { it != 3 }), "d", b.need.take(4)) as FigureNet.No).why); assertEquals(n, t.asked.size)
    }

    @Test fun theOldestGo() {
        val a = Archive(6, 3000); val s = a.good(); val n = net(keep = 10_000)
        for (i in 0..2) { now += 10_000; n.go(a, a.source(s.url), "o$i", listOf(a.need[i])) }
        now += 10_000; assertNotNull("used again", n.kept(a.keys[0].content))
        now += 10_000; n.go(a, a.source(s.url), "o3", listOf(a.need[3]))
        assertEquals(listOf(true, false, true, true), (0..3).map { File(dir, a.keys[it].content).exists() })
        // the limit holds after a stop too
        class Paused : InterruptedException()
        now += 10_000; val b = Archive(4, 6000, "NN"); val t = b.good(); var asked = 0
        try { n.go(b, b.source(t.url), "o4", check = { if (++asked > 7) throw Paused() }); throw AssertionError("went on") } catch (_: Paused) { }
        assertEquals(3, t.asked.size); assertTrue(dir.listFiles()!!.filter { it.name != "state.json" }.sumOf { it.length() } <= 10_000)
    }

    @Test fun theGameStarts() {
        class Paused : InterruptedException()
        val a = Archive(3); var up = false
        // while a server is silent
        val s = Server { _, _, _ -> up = true; null }; val t0 = System.nanoTime()
        try { net(patience = 20_000).go(a, a.source(s.url), letGo = { up }, check = { if (up) throw Paused() }); throw AssertionError("went on") } catch (_: Paused) { }
        assertTrue("within a moment", (System.nanoTime() - t0) / 1_000_000 < 2_000); assertEquals(1, s.asked.size)
        // between two files: what came stays, and it is no failure
        up = false; val g = Server { _, f, t -> up = true; reply(a.bytes.copyOfRange(f, t + 1), f) }
        try { net().go(a, a.source(g.url), check = { if (up) throw Paused() }); throw AssertionError("went on") } catch (_: Paused) { }
        assertEquals(1, g.asked.size); up = false
        val left = a.need.filter { net().kept(a.keys[it.file - 1].content) == null }
        assertTrue(left.size >= 2); assertTrue(net().go(a, a.source(a.good().url), need = left) is FigureNet.Brought)
    }

    @Test fun theGamesPackedFiles() {
        val d = ByteArray(5000) { (it / 9).toByte() }
        fun open(p: ByteArray, k: FigureNet.Keys = keys(d, p)) = FigureNet.unpack(p, k)
        for (k in listOf("N", "Z", "NZZN")) assertArrayEquals(d, open(pack(d, k)))
        // without a header the key is the hash of it all
        val bare = "BLTE".toByteArray() + ByteArray(4) + 'Z'.code.toByte() + zip(d)
        assertArrayEquals(d, open(bare))
        fun no(what: String, f: () -> Unit) { try { f() } catch (e: java.io.IOException) { assertTrue("$e", what in e.message!!); return }; throw AssertionError("taken: $what") }
        no("content") { open(pack(d), keys(d, pack(d)).copy(content = "0".repeat(32))) }
        no("key") { open(pack(d), keys(d, pack(d)).copy(encoded = "0".repeat(32))) }
        no("locked") { open(pack(d, "E")) }; no("block kind") { open(pack(d, "Q")) }
        no("length") { open(pack(d) + 0) }; val k = keys(d, pack(d))
        no("header") { open(pack(d).copyOf(30), k) }; no("not BLTE") { open(ByteArray(3), k) }; no("header") { open(pack(d).also { it[4] = -1 }, k) }
        // a locked file is not asked for twice
        val a = Archive(1, kinds = "E"); val s = a.good()
        for (i in 0..1) assertTrue("locked" in (net().go(a, a.source(s.url), "o$i") as FigureNet.No).why)
        assertEquals(1, s.asked.size)
    }

    @Test fun onlyTheServersTheGameNames() {
        assertTrue(FigureNet.servers(null).isEmpty()); assertTrue(FigureNet.servers(mapOf("CDN Hosts" to " ", "CDN Servers" to "")).isEmpty())
        assertEquals(listOf("https://a.example"), FigureNet.servers(mapOf("CDN Hosts" to "b.example", "CDN Servers" to "http://c.example/?x=1 https://a.example/?maxhosts=4")))
        assertEquals(listOf("https://b.example"), FigureNet.servers(mapOf("CDN Hosts" to "b.example")))
        // plain HTTP servers alone: none, never the app's built-in ones
        assertTrue(FigureNet.servers(mapOf("CDN Hosts" to "", "CDN Servers" to "http://c.example/?x=1")).isEmpty())
    }

    @Test fun theStepAsksOnlyWhileTheSwitchIsOn() {
        val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion").map { File(it) }.first { it.isDirectory }
        val step = File(src, "FigureStep.kt").readText()
        assertEquals("one place brings files", 1, Regex("""\.bring\(""").findAll(step).count())
        assertTrue(step.contains("if (r.missing.isNotEmpty() && round < ROUNDS) {"))
        assertTrue("left for memory in the middle: the rest waits, or every start opened the files again", step.contains("if (r.later) return r.why") &&
            step.contains("one(ctx, store, g, j, read, checkpoint, letGoAsked)?.let { openFailed(it); return }"))
        assertTrue(step.contains("= store.due(build, Settings.characterArtSince, FigureNet.wifi(ctx))"))
        assertTrue("the switch off stops it", File(src, "FigureNet.kt").readText().contains("wanted = { Settings.characterPicture }"))
        assertEquals("nobody else does", listOf("FigureNet.kt", "FigureStep.kt", "LiveFigure.kt"), src.listFiles()!!.filter { Regex("""FigureNet\.(of|source)\(|fun bring\(""").containsMatchIn(it.readText()) }.map { it.name }.sorted())
        // the local reads stay local
        val g = File(src, "GameFiles.kt").readText()
        val keys = g.substring(g.indexOf("fun missingKeys("), g.indexOf("private fun readAsset("))
        assertFalse("fetch(" in keys || "read(fid" in keys.replace("readLocal(fid", ""))
    }

    /** a table after a game update: kept packed for the game file reader (parts of some are locked), with a limit of its own */
    @Test fun tablesComePacked() {
        val a = Archive(3, size = 2_600_000, kinds = "NE"); val s = a.good(); val kept = HashMap<String, ByteArray>()
        val need = a.need.map { FigureNeed(it.file, FigureKind.TABLE) }
        val src = object : FigureNet.Source by a.source(s.url) {
            override fun keepPacked(encoded: String, b: ByteArray) { kept[encoded] = b }
            override fun hasPacked(encoded: String) = encoded in kept
        }
        assertTrue("more than one outfit may bring", a.packed.sumOf { it.size } > FigureNet.OUTFIT_BYTES)
        assertEquals(3, (net().go(a, src, need = need) as FigureNet.Brought).files)
        for (i in 0..2) assertArrayEquals(a.packed[i], kept[a.keys[i].encoded])
        val n = s.asked.size; assertTrue("here and still not read: not again", net().go(a, src, need = need) is FigureNet.No); assertEquals(n, s.asked.size)
        // a damaged one is not kept
        kept.clear(); val bad = Server { _, x, y -> reply(a.bytes.copyOfRange(x, y + 1).also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }, x) }
        val src2 = object : FigureNet.Source by a.source(bad.url) { override fun keepPacked(encoded: String, b: ByteArray) { kept[encoded] = b } }
        assertTrue(net().go(a, src2, outfit = "p", need = need.take(1)) is FigureNet.No); assertTrue(kept.isEmpty())
    }

    /** Play during the lookup of the archives: the run's own stop, not one more failure of the outfit */
    @Test fun aStopDuringTheLookupIsNoFailure() {
        val a = Archive(1); val s = a.good(); var stop = false
        val src = object : FigureNet.Source by a.source(s.url) { override fun where(encoded: String): CdnArchives.Hit? { stop = true; return null } }
        try { net().bring("o", a.need, src, 0L, { stop }, { if (stop) throw InterruptedException("Play") }); throw AssertionError("not told") } catch (_: InterruptedException) { }
    }

    /** the list of the archives: a folder copied from a PC has none. Its name is its hash; the big indexes are never asked for */
    /** without the combined index every archive's own one is opened: a fight ends that walk at the next one */
    @Test fun aStopEndsTheWalkThroughTheArchives() {
        val root = File(dir, "game"); val cdn = "cd".repeat(16); val names = (1..9).map { "%032x".format(it) }; val key = "ee".repeat(16)
        File(root, "Data/config/cd/cd").mkdirs(); File(root, "Data/config/cd/cd/$cdn").writeText("archives = ${names.joinToString(" ")}\n")
        File(root, "Data/indices").mkdirs()
        for ((i, n) in names.withIndex()) {
            val k = if (i == 8) ByteArray(16) { 0xee.toByte() } else ByteArray(16) { 0xff.toByte() }
            val b = ByteBuffer.allocate(4096 + 24 + 28).put(k).putInt(70).putInt(5)
            b.position(4096); b.put(k).putLong(0).putLong(0).put(1).put(0).put(0).put(4).put(4).put(4).put(16).put(8).putInt(1).putLong(0)
            File(root, "Data/indices/$n.index").writeBytes(b.array())
        }
        fun go(stop: () -> Boolean) = CdnArchives.locate(root, dir, cdn, ByteArray(16) { 0xee.toByte() }, { _, _ -> throw AssertionError("nothing is fetched") }, stop = stop)
        assertEquals(key.length, 32); CdnArchives.forget()
        var asked = 0; assertNull(go { ++asked > 3 }); assertEquals("not one more", 4, asked)
        go { false }!!.let { assertEquals(names[8], it.archive); assertEquals(70, it.size); assertEquals(5L, it.offset) }
        CdnArchives.forget()
    }

    @Test fun theListOfTheArchives() {
        val b = "archives = ${"ab".repeat(16)}\n".toByteArray(); val name = hex(md5(b)); val rel = "config/${name.take(2)}/${name.substring(2, 4)}/$name"
        val asked = ArrayList<String>(); var body = b
        val s = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")); closing += { s.close() }
        thread(isDaemon = true) { while (true) { val c = try { s.accept() } catch (e: Exception) { break }
            val r = c.getInputStream().bufferedReader(); asked += r.readLine(); while (!r.readLine().isNullOrEmpty()) { }
            c.getOutputStream().write("HTTP/1.1 200 X\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray() + body); c.close() } }
        val url = listOf("http://127.0.0.1:${s.localPort}"); val to = File(dir, "x/list")
        assertFalse(FigureNet.list(url, "tpr/wow", "data/ab/ab/x.index", to)); assertTrue(asked.isEmpty())
        body = ByteArray(9); assertFalse("a damaged one", FigureNet.list(url, "tpr/wow", rel, to)); assertFalse(to.exists())
        body = b; assertTrue(FigureNet.list(url, "tpr/wow", rel, to)); assertArrayEquals(b, to.readBytes()); assertEquals("GET /tpr/wow/$rel HTTP/1.1", asked.last())
        to.delete(); assertFalse("the run must let go", FigureNet.list(url, "tpr/wow", rel, to, letGo = { true })); assertFalse(to.exists())
    }
}
