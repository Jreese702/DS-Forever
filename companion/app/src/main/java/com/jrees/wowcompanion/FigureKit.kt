package com.jrees.wowcompanion

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * WHAT A CHARACTER PICTURE NEEDS WITHOUT THE GAME'S 500 MB FILE LIST (the owner, 2026-12-23: "is there absolutely no way to make this
 * happen in game without a reload?"): made at the start screen while the game files are open anyway, read by [LiveFigure] beside the
 * running game. Some 20 MB in the app's own storage:
 * - the dressing rules' tables as they are ("t" + file number);
 * - the bodies of the characters the player has, cut down ("b" + file number; "who-race.sex" names it);
 * - "keys": file number -> content key and encoded key of all gear, skins, bones and textures, sorted.
 * - "lacks": the gear models that were not on this device then: what they name themselves is in "keys" only once they are read. One that
 *   comes later ([came]: "again") is looked into at the next start. "gone-race.sex": a body that is not here, and since when.
 * One folder per game build and renderer. Every file ends with its own MD5: one that a power loss cut is noticed, and the kit made anew.
 */
class FigureKit private constructor(private val dir: File) : java.io.Closeable {
    private val list = RandomAccessFile(File(dir, KEYS), "r")
    private val rows = ((list.length() - SEAL) / ROW).toInt()
    /** a file of the kit did not read whole: the kit goes with [close] and is made anew at the next start */
    var broken = false; private set

    fun table(file: Int): ByteArray? = sealed("t$file")
    fun body(file: Int): ByteArray? = if (File(dir, "b$file").isFile) sealed("b$file") else null
    private fun sealed(name: String): ByteArray? = unseal(File(dir, name)) ?: null.also { broken = true }

    fun has(race: Int, sex: Int): Boolean = bodyOf(dir, race, sex).let { it != null && it > 0 && File(dir, "b$it").isFile }

    /** null = a file this build does not know, or none a picture of today's gear can ask for */
    fun keys(file: Int): FigureNet.Keys? {
        val b = ByteArray(ROW)
        fun at(i: Int): Int { list.seek(i.toLong() * ROW); list.readFully(b); return le(b) }
        try {
            var lo = 0; var hi = rows
            while (lo < hi) { val m = (lo + hi) ushr 1; if (at(m) < file) lo = m + 1 else hi = m }
            if (lo < rows && at(lo) == file) return FigureNet.Keys(CascLocal.hex(b, 4, 16), CascLocal.hex(b, 20, 16))
        } catch (_: IOException) { return null }
        return null
    }
    fun came(files: Set<Int>) = came(dir, files)
    override fun close() { runCatching { list.close() }; if (broken) File(dir, KEYS).delete() }

    /** what it is made from: the open game files ([keys] = [GameFiles.keys]) and the library's own cut */
    class From(val table: (Int) -> ByteArray?, val file: (Int) -> ByteArray?, val keys: (IntArray) -> ByteArray?, val slim: (ByteArray) -> ByteArray?,
               val source: ((Int) -> ByteArray?, (Int) -> ByteArray?) -> FigureSource = ::FigureTables)

    companion object {
        private const val FORMAT = 1
        private const val KEYS = "keys"
        private const val PART = ".part"
        private const val SEAL = 16
        private const val ROW = 36
        /** files whose keys are asked for at once, and models looked into for one saved piece */
        private const val PIECE = 4_000
        private const val MODELS = 250
        private const val LACKS = "lacks"
        private const val AGAIN = "again"
        /** a body that is not here is looked for again after this: the game brings it itself once the character is played */
        const val GONE_MS = 6 * 3_600_000L

        /** its folder's name; also the key its tries and Play's wait for it are counted by */
        fun stamp(build: String) = "kit-" + CascLocal.hex(MessageDigest.getInstance("MD5").digest("$FORMAT|${FigureStore.RENDERER}|$build".toByteArray()), 0, 12)

        /** the kit of [build], or null = none that is whole */
        fun of(root: File, build: String): FigureKit? {
            val d = File(root, stamp(build)); val k = File(d, KEYS)
            if (!k.isFile) return null
            // its MD5 once in a run of the app
            if (whole != k.path to k.lastModified()) { if (unseal(k) == null) { k.delete(); return null }; whole = k.path to k.lastModified() }
            return try { FigureKit(d) } catch (_: IOException) { null }
        }
        @Volatile private var whole: Pair<String, Long>? = null

        /** is there anything to make for these characters (race, sex)? Cheap: a few small files */
        fun due(root: File, build: String, who: Collection<Pair<Int, Int>>, now: Long = System.currentTimeMillis()): Boolean = work(root, build, who, now) != null
        /** what there is to make, as the key Play's wait for it is counted by: the whole kit, or what a finished one lacks. A new character's
         *  body is other work than the kit was, and has waits of its own. null = nothing */
        fun work(root: File, build: String, who: Collection<Pair<Int, Int>>, now: Long = System.currentTimeMillis()): String? {
            if (who.isEmpty()) return null
            val d = File(root, stamp(build))
            if (!File(d, KEYS).isFile) return stamp(build)
            val l = who.distinct().filter { (r, s) -> bodyOf(d, r, s) == null && !resting(d, r, s, now) }.map { "${it.first}.${it.second}" }.sorted() + ints(File(d, AGAIN)).map { "$it" }
            return if (l.isEmpty()) null else stamp(build) + "+" + l.joinToString("+")
        }
        private fun resting(d: File, race: Int, sex: Int, now: Long): Boolean =
            unseal(File(d, "gone-$race.$sex"))?.takeIf { it.size == 8 }?.let { now - ByteBuffer.wrap(it).getLong() in 0 until GONE_MS } == true

        /** [files] were read for a picture: a model among them that the kit could not look into is noted for the next start */
        fun came(root: File, build: String, files: Set<Int>) = came(File(root, stamp(build)), files)
        private fun came(d: File, files: Set<Int>) {
            val new = ints(File(d, LACKS)).filter { it in files }.ifEmpty { return }
            val had = ints(File(d, AGAIN))
            if (!had.containsAll(new)) runCatching { seal(File(d, AGAIN), int(*(had + new).distinct().sorted().toIntArray())) }
        }

        /** the problem report's words */
        fun say(root: File, build: String): String = File(root, stamp(build)).let { d ->
            val l = d.listFiles().orEmpty()
            if (l.none { it.name == KEYS }) "none for this game build" + (File(d.path + PART).list()?.let { " (begun, ${it.size} pieces)" } ?: "")
            else "made, ${l.count { it.name[0] == 'b' && it.length() > SEAL }} bodies, ${l.sumOf { it.length() } shr 20} MB, not here: ${l.count { it.name.startsWith("gone-") }} bodies, ${ints(File(d, LACKS)).size} gear models"
        }

        /** the body's file by its note: null = not looked for yet, 0 = this one cannot be had */
        private fun bodyOf(d: File, race: Int, sex: Int): Int? = unseal(File(d, "who-$race.$sex"))?.let { le(it) }

        /**
         * Makes what is missing, piece by piece: what a stop ([checkpoint] throws it) leaves is taken up at the next start. The tables
         * first, the player's own bodies, then the long list. It becomes [of]'s only when all of it is there; the older kits go then. A piece
         * that a power loss cut is made again here. Throws [FigureMaker.NoTable] when a table is not on this device; a body that is not
         * is no failure: it is noted and rests ([GONE_MS]).
         */
        fun make(root: File, build: String, who: Collection<Pair<Int, Int>>, from: From, now: Long = System.currentTimeMillis(), checkpoint: () -> Unit) {
            val done = File(root, stamp(build)); val ready = unseal(File(done, KEYS)) != null
            if (!ready && done.isDirectory) done.deleteRecursively()                                    // a broken one
            val d = if (ready) done else File(root, stamp(build) + PART)
            root.listFiles { f -> f.name.endsWith(PART) && f != d }?.forEach { it.deleteRecursively() }
            if (!d.isDirectory && !d.mkdirs()) throw IOException("no folder for the kit")
            d.listFiles { f -> f.name.endsWith(TMP) }?.forEach { it.delete() }

            fun whole(n: String) = unseal(File(d, n)) != null
            for (t in FigureTable.entries) if (!whole("t${t.file}")) {
                checkpoint()
                seal(File(d, "t${t.file}"), from.table(t.file) ?: throw FigureMaker.NoTable("the game's table ${t.file} is not here"))
            }
            val tables = from.source({ checkpoint(); File(d, "t$it").let { f -> unseal(f) ?: run { f.delete(); throw IOException("a table of the kit is cut") } } }, { null })
            for ((race, sex) in who.distinct()) {
                val has = bodyOf(d, race, sex)
                if (has != null && (ready || has == 0 || whole("b$has") && whole("x$has"))) continue
                checkpoint()
                val f = try { FigureRules.bodyFile(race, sex, tables) } catch (_: FigureRefused) { 0 }
                val m2 = if (f == 0) null else from.file(f)
                val gone = File(d, "gone-$race.$sex")
                // one that is not on this device yet is looked for again; one that cannot be cut down is not
                if (m2 == null && f != 0) { seal(gone, ByteBuffer.allocate(8).putLong(now).array()); continue }
                val b = m2?.let { from.slim(it) }
                if (b != null) {
                    seal(File(d, "b$f"), b)
                    val x = File(d, "x$f"); piece(x, listOf(FigureModel.skinOf(b)) + FigureModel.texturesOf(b), from)
                    if (ready) join(d, listOf(x, File(d, KEYS)))
                }
                // last: with this note the body is never looked at again, so all of it must be in its place
                seal(File(d, "who-$race.$sex"), int(if (b == null) 0 else f)); gone.delete()
            }
            if (ready) return again(d, from, checkpoint)

            val (files, models) = wanted(tables)
            for ((i, l) in files.chunked(PIECE).withIndex()) if (!whole("k$i")) { checkpoint(); piece(File(d, "k$i"), l, from) }
            for ((i, l) in models.chunked(MODELS).withIndex()) if (!whole("m$i") || !whole("u$i")) seal(File(d, "u$i"), int(*look(File(d, "m$i"), l, from, checkpoint).toIntArray()))
            checkpoint()
            val unread = d.listFiles { f -> f.name[0] == 'u' }.orEmpty()
            seal(File(d, LACKS), int(*unread.flatMap { ints(it) }.sorted().toIntArray()))
            join(d, d.listFiles { f -> f.name[0] in "kmx" && f.name != KEYS }.orEmpty().toList())
            unread.forEach { it.delete() }
            if (!d.renameTo(done)) throw IOException("the kit could not be put in its place")
            root.listFiles { f -> f.name.startsWith("kit-") && f != done }?.forEach { it.deleteRecursively() }
        }

        /** a model's skin and its own textures are named nowhere but in it: looks into [models], with what they name in [to]. The ones that are not here */
        private fun look(to: File, models: List<Int>, from: From, checkpoint: () -> Unit): List<Int> {
            val inner = LinkedHashSet<Int>(); val lacks = ArrayList<Int>()
            for (m in models) { checkpoint(); val b = from.file(m); if (b == null) lacks += m else { inner += FigureModel.skinOf(b); inner += FigureModel.texturesOf(b) } }
            piece(to, inner.toList(), from)
            return lacks
        }
        /** the models that came since, into a finished kit; the others that were not here are asked for along with them, as far as it gets */
        private fun again(d: File, from: From, checkpoint: () -> Unit) {
            val came = ints(File(d, AGAIN)).ifEmpty { return }
            var lacks = ints(File(d, LACKS))
            for (l in (came + (lacks - came.toSet())).chunked(MODELS)) {
                val m = File(d, "m"); val still = look(m, l, from, checkpoint).toSet()
                join(d, listOf(m, File(d, KEYS)))
                lacks = lacks.filter { it !in l || it in still }
                seal(File(d, LACKS), int(*lacks.toIntArray()))
                File(d, AGAIN).delete()                                   // after the first round: those that came are in it
            }
        }

        /** every file gear or a face can ask for by the tables: all of them, and the models of them */
        private fun wanted(t: FigureSource): Pair<List<Int>, List<Int>> {
            val shown = t.table(FigureTable.DISPLAY)
            val res = HashSet<Int>(); val shapes = HashSet<Int>()
            for (r in 0 until shown.size) { shapes += shown.at(r, 0); shapes += shown.at(r, 1); res += shown.at(r, 2); res += shown.at(r, 3) }
            t.table(FigureTable.DISPLAY_PAINT).let { for (r in 0 until it.size) res += it.at(r, 1) }
            t.table(FigureTable.MATERIAL).let { for (r in 0 until it.size) res += it.at(r, 1) }
            val out = java.util.TreeSet<Int>(); val models = java.util.TreeSet<Int>()
            t.table(FigureTable.TEXTURE).let { for (r in 0 until it.size) if (it.at(r, 0) == 0 && it.at(r, 1) != 0 && it.at(r, 1) in res) out += it.id(r) }
            t.table(FigureTable.MODEL).let { for (r in 0 until it.size) if (it.at(r, 0) != 0 && it.at(r, 0) in shapes) models += it.id(r) }
            t.table(FigureTable.SECOND_MODEL).let { for (r in 0 until it.size) if (it.at(r, 0) != 0) models += it.at(r, 0) }
            t.table(FigureTable.FACE_SHAPE).let { for (r in 0 until it.size) if (it.at(r, 0) != 0) out += it.at(r, 0) }
            out += models
            return out.toList() to models.toList()
        }

        private fun piece(to: File, files: List<Int>, from: From) {
            val ids = files.filter { it > 0 }.distinct().toIntArray()
            val k = from.keys(ids)?.takeIf { it.size == 32 * ids.size } ?: throw IllegalStateException("the game file reader names no keys")
            val b = ByteBuffer.allocate(ROW * ids.size).order(ByteOrder.LITTLE_ENDIAN)
            for (i in ids.indices) if ((0 until 16).any { k[32 * i + it].toInt() != 0 } && (16 until 32).any { k[32 * i + it].toInt() != 0 }) b.putInt(ids[i]).put(k, 32 * i, 32)
            seal(to, b.array().copyOf(b.position()))
        }

        /** the pieces as one sorted list in [KEYS]' place; they go */
        private fun join(d: File, pieces: List<File>) {
            val all = pieces.map { p -> unseal(p) ?: run { p.delete(); throw IOException("a piece of the kit is cut") } }
            // (number, piece, row) in one long: sorted by the number
            val at = LongArray(all.sumOf { it.size / ROW }); var n = 0
            for ((p, b) in all.withIndex()) for (r in 0 until b.size / ROW) at[n++] = (le(b, r * ROW).toLong() shl 32) or (p.toLong() shl 20) or r.toLong()
            at.sort()
            val out = ByteBuffer.allocate(at.size * ROW); var last = 0
            for (v in at) { val id = (v ushr 32).toInt(); if (id == last) continue; last = id; out.put(all[(v ushr 20 and 0xFFF).toInt()], (v and 0xFFFFF).toInt() * ROW, ROW) }
            seal(File(d, KEYS), out.array().copyOf(out.position()))
            pieces.forEach { if (it.name != KEYS) it.delete() }
        }

        private const val TMP = ".tmp"
        private fun le(b: ByteArray, o: Int = 0) = Db2.le32(b, o)
        private fun int(vararg v: Int) = ByteBuffer.allocate(4 * v.size).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putInt(it) } }.array()
        private fun ints(f: File): List<Int> = if (!f.isFile) emptyList() else unseal(f)?.let { b -> List(b.size / 4) { le(b, 4 * it) } }.orEmpty()
        private fun seal(to: File, b: ByteArray) {
            val t = File(to.path + TMP)
            try {
                t.outputStream().use { it.write(b); it.write(MessageDigest.getInstance("MD5").digest(b)) }
                if (!t.renameTo(to)) { to.delete(); if (!t.renameTo(to)) throw IOException("could not save the kit") }
            } finally { t.delete() }
        }
        private fun unseal(f: File): ByteArray? = try {
            RandomAccessFile(f, "r").use { r ->
                if (r.length() < SEAL) return null
                val b = ByteArray((r.length() - SEAL).toInt()); val s = ByteArray(SEAL)
                r.readFully(b); r.readFully(s)
                b.takeIf { MessageDigest.getInstance("MD5").digest(b).contentEquals(s) }
            }
        } catch (_: IOException) { null }
    }
}
