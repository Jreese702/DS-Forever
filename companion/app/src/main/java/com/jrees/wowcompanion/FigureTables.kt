package com.jrees.wowcompanion

/** The picture cannot be made, and why (plain words for the log and the reports; the player sees the class emblem). */
class FigureRefused(why: String) : Exception(why) {
    override fun fillInStackTrace(): Throwable = this          // an answer, not an accident: no stack to pay for
}

/** A file the rules must look into is not on this device: it has to come first, the rest of the answer follows then. */
class FigureNotHere(val need: FigureNeed) : Exception() {
    override fun fillInStackTrace(): Throwable = this
}

/** TABLE: one of the game's tables ([FigureTable]) */
enum class FigureKind { MODEL, SKIN, BONE, TEXTURE, TABLE }

/** one game file of a picture: its number, and what it is (TEXTURE = handed on decoded, the rest raw) */
data class FigureNeed(val file: Int, val kind: FigureKind)

/**
 * THE GAME'S TABLES THE DRESSING RULES READ, each with the layout the field numbers below were read from. Another layout number = the
 * game changed the table: refused by name, never guessed. [fields] are the columns kept, in this order ([Db2.item] for one of an array).
 */
enum class FigureTable(val file: Int, val layout: Int, val fields: IntArray, val parents: Boolean = false) {
    /** 0 item, 1 modifier, 2 ItemAppearance */
    ITEM_LOOK(982457, 0x03a6c979, intArrayOf(1, 2, 3)),
    /** 0 ItemDisplayInfo */
    APPEARANCE(982462, 0x481c4281, intArrayOf(1)),
    /** 0 class, 1 subclass, 2 inventory type, 3 sheathe type */
    ITEM(841626, 0x9a2a4834.toInt(), intArrayOf(0, 1, 3, 4)),
    /** 0-1 models, 2-3 their textures, 4-9 geoset groups, 10-11 helmet rule for men / women */
    DISPLAY(1266429, 0x9f3ab8a9.toInt(), intArrayOf(Db2.item(10, 0), Db2.item(10, 1), Db2.item(11, 0), Db2.item(11, 1), Db2.item(13, 0),
        Db2.item(13, 1), Db2.item(13, 2), Db2.item(13, 3), Db2.item(13, 4), Db2.item(13, 5), Db2.item(15, 0), Db2.item(15, 1))),
    /** 0 part of the body sheet, 1 texture resource, 2 ItemDisplayInfo */
    DISPLAY_PAINT(1280614, 0xaa462c0e.toInt(), intArrayOf(0, 1), true),
    /** id = file; 0 use (0 = colour), 1 texture resource */
    TEXTURE(982459, 0xbd7c74c2.toInt(), intArrayOf(1, 2)),
    /** id = file; 0 sex (2, 3 = any), 1 class, 2 race (0 = any) */
    TEXTURE_FOR(1278239, 0xb32b030a.toInt(), intArrayOf(0, 1, 2)),
    /** id = file; 0 model resource */
    MODEL(1337833, 0x2ae4e788, intArrayOf(4)),
    /** id = file; 0 sex (2, 3 = any), 1 class, 2 race (0 = any), 3 side (-1 = any, 0 left, 1 right) */
    MODEL_FOR(1349053, 0xad90d87a.toInt(), intArrayOf(0, 1, 2, 3)),
    /** 0 flags (bit 0 = not playable), 1 bit in a choice's race mask, 2-9 whose gear it borrows: model man, woman, texture man, woman (race, sex) */
    RACE(1305311, 0x4f44c796, intArrayOf(15, 28, 41, 42, 43, 44, 45, 46, 47, 48)),
    /** 0 race, 1 ChrModel, 2 sex */
    RACE_MODEL(3490304, 0xa203bc29.toInt(), intArrayOf(0, 1, 2)),
    /** 0 CreatureDisplayInfo, 1 texture layout */
    BODY(3384313, 0x03fab755, intArrayOf(4, 5)),
    /** 0 CreatureModelData */
    CREATURE(1108759, 0x7275f5f6, intArrayOf(1)),
    /** 0 file */
    CREATURE_MODEL(1365368, 0x0f5449f8, intArrayOf(2)),
    /** 0 width, 1 height */
    LAYOUT(1360262, 0x0b9af134, intArrayOf(0, 1)),
    /** 0 layout, 1 part, 2-5 x y w h */
    SECTION(1360263, 0x2173ba71, intArrayOf(0, 1, 2, 3, 4, 5)),
    /** 0 texture type, 1 order, 2 blend, 3 mask of parts, 4 target, 5 layout */
    LAYER(3548976, 0xd0583fb4.toInt(), intArrayOf(0, 1, 3, 4, Db2.item(7, 0)), true),
    /** 0 order, 1 ChrModel */
    OPTION(3384247, 0xdcc2a86e.toInt(), intArrayOf(11), true),
    /** 0 requirement, 1 order, 2-3 the colours of its swatch (0 = none), 4 option */
    CHOICE(3450554, 0x9559c358.toInt(), intArrayOf(3, 5, Db2.item(10, 0), Db2.item(10, 1)), true),
    /** 0 kind (bit 0 = players), 1 class mask, 2 achievement, 3 item, 4-5 race mask */
    REQUIREMENT(3450453, 0xca154412.toInt(), intArrayOf(1, 2, 5, 7, Db2.item(8, 0), Db2.item(8, 1))),
    /** 0 choice, 1 only beside this choice, 2 geoset, 3 second model, 4 material, 5 face shape, 6 geoset swap */
    ELEMENT(3512765, 0x6483c37e, intArrayOf(0, 1, 2, 3, 4, 5, 8)),
    /** 0 group, 1 number */
    GEOSET(3456171, 0xbf55f2fb.toInt(), intArrayOf(0, 1)),
    /** 0 target, 1 texture resource */
    MATERIAL(3459652, 0xbe9767e9.toInt(), intArrayOf(0, 1)),
    /** 0 the .bone file */
    FACE_SHAPE(3460181, 0xcc2cff6e.toInt(), intArrayOf(0)),
    /** 0 file, 1 geoset group, 2 number */
    SECOND_MODEL(3460183, 0x4c32aa8a, intArrayOf(0, 1, 2)),
    /** 0 group, 1 from, 2 to */
    GEOSET_SWAP(3952714, 0x2986e1f3, intArrayOf(0, 1, 2)),
    /** 0 race (0 = any), 1 hidden group, 2 helmet rule */
    HELMET(2821752, 0x103b3b37, intArrayOf(0, 1), true),
}

/** The kept columns of one table (the parent id, when kept, is the last one), found by id or by a column's value without boxing. */
class FigureRows(private val ids: IntArray, private val cols: Array<IntArray>) {
    constructor(c: Db2.Columns) : this(c.ids, c.parents?.let { c.cols + it } ?: c.cols)

    private val sorted = arrayOfNulls<LongArray>(cols.size)
    private val byId by lazy(LazyThreadSafetyMode.NONE) { index(ids) }
    val size get() = ids.size

    fun id(row: Int) = ids[row]
    fun at(row: Int, col: Int) = cols[col][row]
    /** the row of [id], or -1 */
    fun row(id: Int): Int = range(byId, id).let { if (it.isEmpty()) -1 else byId[it.last].toInt() }
    /** the rows whose [col] is [value], in the table's own order */
    fun where(col: Int, value: Int): IntArray {
        val ix = sorted[col] ?: index(cols[col]).also { sorted[col] = it }
        val r = range(ix, value)
        return IntArray(r.count()) { ix[r.first + it].toInt() }
    }

    // value in the high half, row in the low half: sorted by value, then by the table's order
    private fun index(c: IntArray) = LongArray(c.size) { (c[it].toLong() shl 32) or it.toLong() }.also { it.sort() }
    private fun range(ix: LongArray, v: Int): IntRange {
        fun from(k: Long) = ix.binarySearch(k).let { if (it < 0) -it - 1 else it }
        val lo = from(v.toLong() shl 32)
        val hi = from((v.toLong() shl 32) or 0xFFFFFFFFL)          // no row has that number
        return lo until hi
    }
}

/**
 * What the rules must know of a model file: which geosets it has, and which textures each of its pieces asks for. Read from the .m2 (or
 * the drawing library's cut-down copy) and its .skin.
 */
class FigureModel(val skin: Int, private val pieces: List<Piece>, val geosets: Set<Int>) {
    /** a drawn piece: its geoset; per texture its type and, for type 0, the file the model names itself (0 = none) */
    class Piece(val geoset: Int, val types: IntArray, val files: IntArray)

    fun shown(geoset: (Int) -> Boolean): List<Piece> = pieces.filter { geoset(it.geoset) }

    companion object {
        /** the .skin file (the full detail one) an .m2 names, or 0 */
        fun skinOf(m2: ByteArray): Int = chunk(m2, "SFID")?.let { (at, n) -> if (n >= 4) i32(m2, at) else 0 } ?: 0

        /** the textures an .m2 names itself, without the zeros */
        fun texturesOf(m2: ByteArray): List<Int> = chunk(m2, "TXID")?.let { (at, n) -> List(n / 4) { i32(m2, at + 4 * it) }.filter { it > 0 } }.orEmpty()

        /** null = not a model this reader knows */
        fun of(m2: ByteArray, skin: ByteArray): FigureModel? = try { parse(m2, skin) } catch (_: IndexOutOfBoundsException) { null }

        private fun parse(d: ByteArray, k: ByteArray): FigureModel? {
            val (base, size) = chunk(d, "MD21") ?: return null
            if (size < 0x98 || !tag(d, base, "MD20") || !tag(k, 0, "SKIN")) return null
            val names = chunk(d, "TXID")
            fun list(o: Int, width: Int): IntArray {               // (count, offset) of an array, checked against its block
                val n = i32(d, base + o); val at = i32(d, base + o + 4)
                if (n < 0 || at < 0 || at + n.toLong() * width > size) throw IndexOutOfBoundsException()
                return intArrayOf(n, base + at)
            }
            val (tn, ta) = list(0x50, 16)
            val (ln, la) = list(0x80, 2)
            val types = IntArray(tn) { i32(d, ta + it * 16) }
            val files = IntArray(tn) { if (names != null && it < names.second / 4) i32(d, names.first + it * 4) else 0 }
            fun part(o: Int, width: Int): IntArray {
                val n = i32(k, o); val at = i32(k, o + 4)
                if (n < 0 || at < 0 || at + n.toLong() * width > k.size) throw IndexOutOfBoundsException()
                return intArrayOf(n, at)
            }
            val (sn, sa) = part(28, 48)
            val (bn, ba) = part(36, 24)
            val sub = IntArray(sn) { u16(k, sa + it * 48) }
            val pieces = List(bn) { b ->
                val at = ba + b * 24
                val first = u16(k, at + 16)
                val look = (0 until minOf(u16(k, at + 14), 3)).filter { first + it < ln }.map { u16(d, la + (first + it) * 2) }
                Piece(sub[u16(k, at + 4)], IntArray(look.size) { types[look[it]] }, IntArray(look.size) { files[look[it]] })
            }
            return FigureModel(skinOf(d), pieces, sub.toSet())
        }

        /** (start, length) of a block of the file, or null */
        private fun chunk(d: ByteArray, name: String): Pair<Int, Int>? {
            var o = 0
            while (o >= 0 && o + 8 <= d.size) {
                val n = i32(d, o + 4)
                if (n < 0 || n > d.size - o - 8) return null
                if (tag(d, o, name)) return (o + 8) to n
                o += 8 + n
            }
            return null
        }
        private fun tag(d: ByteArray, o: Int, t: String) = o + 4 <= d.size && t.indices.all { d[o + it] == t[it].code.toByte() }
        private fun u16(d: ByteArray, o: Int) = (d[o].toInt() and 0xFF) or ((d[o + 1].toInt() and 0xFF) shl 8)
        private fun i32(d: ByteArray, o: Int) = Db2.le32(d, o)
    }
}

/** Where [FigureRules] reads from: the tests put small tables of their own here. */
interface FigureSource {
    /** throws [FigureRefused] when the table is not readable or not in the known layout */
    fun table(t: FigureTable): FigureRows
    /** throws [FigureNotHere] when the model or its .skin is not on this device, [FigureRefused] when it is not a model we can read */
    fun model(file: Int): FigureModel
}

/**
 * The player's own game files as a [FigureSource]. Both readers must never download (GameFiles.readLocalTable, GameFiles.readLocal). One
 * table's bytes are held at a time; only the needed columns stay, about 14 MB when all are read. For one thread; let it go after the run.
 */
class FigureTables(private val readTable: (Int) -> ByteArray?, private val readFile: (Int) -> ByteArray?) : FigureSource {
    private val rows = HashMap<FigureTable, FigureRows>()
    private val models = HashMap<Int, FigureModel>()

    override fun table(t: FigureTable): FigureRows = rows.getOrPut(t) {
        val bytes = readTable(t.file) ?: throw FigureRefused("the game's table ${t.name} (${t.file}) is not readable here")
        val c = try {
            val db = Db2(bytes, t.name)
            if (db.layoutHash != t.layout) throw FigureRefused("the game's table ${t.name} has a new layout (%08x)".format(db.layoutHash))
            db.columns(t.fields, t.parents)
        } catch (e: RuntimeException) {
            throw FigureRefused("the game's table ${t.name} is not readable: ${e.message}")
        }
        FigureRows(c)
    }

    override fun model(file: Int): FigureModel = models.getOrPut(file) {
        val m2 = readFile(file) ?: throw FigureNotHere(FigureNeed(file, FigureKind.MODEL))
        val skin = FigureModel.skinOf(m2)
        if (skin == 0) throw FigureRefused("model $file is not one this version can read")
        val k = readFile(skin) ?: throw FigureNotHere(FigureNeed(skin, FigureKind.SKIN))
        FigureModel.of(m2, k) ?: throw FigureRefused("model $file is not one this version can read")
    }
}
