package com.jrees.wowcompanion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * ONE CHARACTER PICTURE, from the outfit to the pixels, with everything it needs handed in (the tests and the PC run it without a device).
 * The order keeps memory low: a body (28 MB) is cut down at once, the packed textures are read, the tables go, then the textures are
 * unpacked and drawn. [checkpoint] throws when the run must let go; it is asked before every file.
 */
class FigureMaker(private val readTable: (Int) -> ByteArray?, private val readFile: (Int) -> ByteArray?, private val native: Native,
                  private val freeMb: () -> Long?, private val checkpoint: () -> Unit,
                  private val decode: (ByteArray) -> Blp.Image? = Blp::decode,
                  private val goOnMb: Long = GO_ON_MB,
                  private val source: ((Int) -> ByteArray?, (Int) -> ByteArray?) -> FigureSource = ::FigureTables) {
    interface Native {
        fun slim(m2: ByteArray): ByteArray?
        fun needs(desc: String, blobs: Array<ByteArray>): IntArray?
        /** null = the reason in [lastError]; "stopped" = it was asked to let go */
        fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray?
        fun lastError(): String
    }

    sealed interface Result
    /** [argb]: premultiplied, w * h */
    class Made(val argb: IntArray, val files: Int, val notes: List<String>) : Result
    /** no picture. [missing]: files this device lacks; [again]: another day may do better; [later]: nothing is wrong with the outfit (memory) */
    class No(val why: String, val missing: List<FigureNeed> = emptyList(), val again: Boolean = missing.isNotEmpty(), val later: Boolean = false) : Result

    /** not now: nothing is wrong with what was asked */
    open class Low(why: String) : Exception(why)
    /** a table of the game that is not on this device */
    class NoTable(why: String) : Low(why)

    private val packed = HashMap<Int, ByteArray?>()
    /** a table was not here (a game update, a cleared cache): not the outfit's fault, so never a no for good */
    private var noTable = false
    private fun noMemory(said: String) = said == "out of memory" || said == "std::bad_alloc"
    /** a file as it is on the device (a body: cut down), read once; null = not here */
    private fun raw(id: Int): ByteArray? {
        if (packed.containsKey(id)) return packed[id]
        pause()
        var b = readFile(id)?.takeIf { it.isNotEmpty() }
        if (b != null && b.size > BIG) b = native.slim(b) ?: b
        packed[id] = b
        return b
    }
    private fun pause() { checkpoint(); freeMb()?.let { if (it < goOnMb) throw Low("low memory ($it MB)") } }

    /** a game update brings its changed tables with the game only: all that lack are named at once, so one download run is enough */
    private fun tablesNotHere(): List<FigureNeed> = FigureTable.entries.filter { pause(); readTable(it.file) == null }.map { FigureNeed(it.file, FigureKind.TABLE) }

    /** [options] is told what the player may choose for this race, sex and class, also when no picture comes of it */
    fun make(outfit: FigureOutfit, choices: List<Int>, w: Int = W, h: Int = H, options: (List<FigureRules.Option>) -> Unit = {}): Result = try {
        when (val a = dress(outfit, choices, options)) {
            is FigureRules.Refused -> (a.missing + if (noTable) tablesNotHere() else emptyList()).let { No(a.why, it, again = noTable || it.isNotEmpty()) }
            is FigureRules.Figure -> paint(a, w, h)
        }
    } catch (e: Low) { No(e.message!!, later = true) } finally { packed.clear() }

    /** the small heads ([FigureFace.pictured] options only, those a head shows a difference of), the rest of the face as [choices];
     *  null = none, the picker then has its names, colours and numbers. A choice whose files are not here is left out. Throws
     *  [Low] when nothing is wrong with them */
    fun heads(outfit: FigureOutfit, choices: List<Int>, options: List<FigureRules.Option>): FigureFace.Sheet? = try {
        val tables = source({ pause(); readTable(it) ?: throw NoTable("the game's table $it is not here") }, ::raw)
        val face = FigureFace.full(options, choices)
        val open = HashMap<Int, ByteArray?>()                                      // unpacked textures
        fun head(c: List<Int>, near: Boolean): IntArray? {
            val a = FigureRules.dress(outfit.copy(worn = emptyMap()).look(c), tables) { raw(it) != null } as? FigureRules.Figure ?: return null
            val blobs = a.files.map { n -> (if (n.kind == FigureKind.TEXTURE) open.getOrPut(n.file) { raw(n.file)?.let(::texture) } else raw(n.file)) ?: return null }
            pause()
            return native.draw(a.text + (if (near) "head 1.15\n" else "head 1.7\n"), blobs.toTypedArray(), FigureFace.PX, FigureFace.PX)
                .also { if (it == null) native.lastError().let { said -> if (said == "stopped") checkpoint(); if (said == "stopped" || noMemory(said)) throw Low(said) } }
        }
        val own = arrayOf(head(face, false), head(face, true))
        val keep = open.keys.toSet()
        val out = LinkedHashMap<Int, IntArray>()
        for ((i, o) in options.withIndex()) if (FigureFace.pictured(o)) {
            val near = FigureRules.onlyPainted(o, tables)
            val mine = own[if (near) 1 else 0] ?: break
            val l = LinkedHashMap<Int, IntArray>()
            for (c in o.choices) {
                (if (c == face[i]) mine else head(face.toMutableList().also { it[i] = c }, near))?.let { l[c] = it }
                (open.keys - keep).forEach { open.remove(it); packed.remove(it) }  // only what the next head shares stays
            }
            if (l.values.any { FigureFace.differ(it, mine) }) out += l
        }
        if (out.isEmpty()) null else FigureFace.sheet(out)
    } catch (e: FigureRefused) { null } catch (e: FigureNotHere) { null } finally { packed.clear() }

    private fun dress(outfit: FigureOutfit, choices: List<Int>, options: (List<FigureRules.Option>) -> Unit): FigureRules.Answer {
        val tables = source({ pause(); readTable(it).also { b -> if (b == null) noTable = true } }, ::raw)
        try { options(FigureFace.named(FigureRules.options(outfit.race, outfit.sex, outfit.cls, tables), readTable)) } catch (e: FigureRefused) { return FigureRules.Refused(e.message.orEmpty()) }
        val look = outfit.look(choices)
        val a = FigureRules.dress(look, tables) { raw(it) != null }
        if (a !is FigureRules.Figure) return a
        val gone = a.files.filter { raw(it.file) == null }
        if (a.leftOut.isEmpty()) return if (gone.isEmpty()) a else FigureRules.Refused("${gone.size} files are not on this device", gone)
        // a helm is left out: is it only not here, or can it never be drawn?
        val lacks = when (val all = FigureRules.dress(look, tables)) {
            is FigureRules.Refused -> all.missing                              // its model itself
            // never what a picture does without: an undead man's own face shape is in no build of the game, and asking the servers for it
            // ended the helm's download before it began (issue 774: "some art is not to be had yet. tries again", for good)
            is FigureRules.Figure -> if (all.leftOut.isEmpty()) all.files.filter { it in all.must && raw(it.file) == null } else emptyList()
        }
        return FigureRules.Refused("slot ${a.leftOut.joinToString()} cannot be shown", (gone + lacks).distinct())
    }

    private fun paint(a: FigureRules.Figure, w: Int, h: Int): Result {
        val blobs = ArrayList<ByteArray>()
        for (n in a.files) {
            val b = raw(n.file)!!
            blobs += if (n.kind == FigureKind.TEXTURE) texture(b) ?: return No("texture ${n.file} is not readable") else b
            if (n.kind == FigureKind.TEXTURE) packed.remove(n.file)              // unpacked now
        }
        // what the gear's models name themselves
        val text = StringBuilder(a.text)
        val asked = a.plain.map { it.file }.toHashSet()
        val lacks = ArrayList<FigureNeed>()
        for (round in 0 until 4) {
            val ids = (native.needs(text.toString(), blobs.toTypedArray()) ?: return native.lastError().let { No(it, again = noMemory(it)) }).filter { asked.add(Math.abs(it)) }
            if (ids.isEmpty()) break
            for (i in ids) {
                val id = Math.abs(i); val kind = if (i < 0) FigureKind.TEXTURE else FigureKind.SKIN
                val b = raw(id)?.let { if (i < 0) texture(it) else it }
                if (b == null) { lacks += FigureNeed(id, kind); continue }
                text.append("file $id #${blobs.size}\n"); blobs += b
            }
        }
        packed.clear()
        pause()
        val argb = native.draw(text.toString(), blobs.toTypedArray(), w, h)
        val said = native.lastError()
        if (argb == null) {
            if (said == "stopped") checkpoint()                                // throws the run's own reason
            return No(said.ifEmpty { "the drawing gave no picture" }, again = noMemory(said), later = said == "stopped")
        }
        val notes = said.lines().filter { it.isNotBlank() }
        // the rules leave out a texture a model names itself when it is not here; where it was the piece's main one it is needed after all
        val cut = notes.filter { it.startsWith("skipped") }
        if (cut.isNotEmpty()) return No(cut[0], (lacks + cut.mapNotNull { OWN_FILE.find(it)?.groupValues?.get(1)?.toIntOrNull() }.map { FigureNeed(it, FigureKind.TEXTURE) }).distinct())
        return Made(argb, blobs.size, a.notes + notes)
    }

    private fun texture(b: ByteArray): ByteArray? {
        pause()
        val i = decode(b) ?: return null
        val o = ByteBuffer.allocate(12 + i.w * i.h * 4).order(ByteOrder.LITTLE_ENDIAN).put("RGBA".toByteArray()).putInt(i.w).putInt(i.h)
        for (p in 0 until i.w * i.h) i.argb[p].let { o.putInt((it and 0xFF00FF00.toInt()) or (it ushr 16 and 0xFF) or (it and 0xFF shl 16)) }
        return o.array()
    }

    companion object {
        const val W = 420; const val H = 600
        /** the free memory to go on with, in MB (the indoor maps' own number) */
        const val GO_ON_MB = 384L
        /** to begin a picture with the game files open already (they are the big part) */
        const val OPEN_MB = 640L
        private val OWN_FILE = Regex("no texture file (\\d+)")
        /** before they are open: what is left must still do ([OPEN_MB]); opening takes 500 to 630 MB */
        const val START_MB = OPEN_MB + 640L
        private const val BIG = 4 shl 20
    }
}
