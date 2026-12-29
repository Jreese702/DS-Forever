package com.jrees.wowcompanion

/**
 * THE DRESSING RULES of the character's picture (the owner, 2026-12-22: "Yes, build it"): who it is and what they wear in, the drawing
 * library's description and the game files it needs out. Every rule is read from the game's own tables ([FigureTable]); the PC trial's 20
 * figures are the measure (FigureRulesTest). Pure: no Android, no files of its own. What cannot be told for certain is refused with a
 * reason, and the class emblem stays.
 */
object FigureRules {
    const val HEAD = 1; const val SHOULDER = 3; const val SHIRT = 4; const val CHEST = 5; const val WAIST = 6; const val LEGS = 7
    const val FEET = 8; const val WRIST = 9; const val HANDS = 10; const val BACK = 15; const val MAIN = 16; const val OFF = 17
    const val RANGED = 18; const val TABARD = 19

    /** a worn item; [look] = the ItemModifiedAppearance row the game really shows, null when not known; [left] = the left shoulder's own
     *  look, null when both show the same */
    class Worn(val item: Int, val look: Int? = null, val left: Int? = null)

    /** [sex]: 0 man, 1 woman ([sexOf]); [worn] by the game's slot number; [choices]: the player's face choices, or empty */
    class Look(val race: Int, val sex: Int, val cls: Int, val worn: Map<Int, Worn>, val helm: Boolean = true, val cloak: Boolean = true,
               val choices: Collection<Int> = emptyList(), val turn: Int = 20)

    sealed interface Answer
    /**
     * [text]: the description, its "#n" = [files] n. [leftOut]: slots that are worn but not in the picture (a helm with no model for this
     * race): never show such a picture as the player. [notes]: harmless differences, for the log. [choices]: the face that is drawn.
     * [plain]: what the picture is made without because it is not on this device, not in [files] either: a second texture (shine) a model
     * names itself (TEXTURE), or the face's own shape (BONE: all of the undead men's and two of the night elf women's are in no build).
     */
    class Figure(val text: String, val files: List<FigureNeed>, val choices: List<Int>, val leftOut: List<Int>, val notes: List<String>,
                 val plain: List<FigureNeed>,
                 /** what of [files] the picture cannot be made without: all but what would be in [plain] if it were not here (issue 774) */
                 val must: Set<FigureNeed> = files.toSet()) : Answer
    /** cannot be drawn (yet). [missing]: files that must be on the device before the rules can answer; empty = no download helps */
    class Refused(val why: String, val missing: List<FigureNeed> = emptyList()) : Answer

    /** one thing a player can choose about the face or body, with the choices open to this race and class in the game's order;
     *  [colours]: two per choice, the game's own swatch (0 = none); [name] and [names] (one per choice, "" = none): [FigureFace.named] */
    class Option(val id: Int, val choices: List<Int>, val default: Int, val colours: List<Int> = emptyList(), val name: String = "",
                 val names: List<String> = emptyList())

    /** UnitSex: 2 = man, 3 = woman; anything else is not known */
    fun sexOf(unitSex: Int): Int? = when (unitSex) { 2 -> 0; 3 -> 1; else -> null }

    /**
     * [has] = is this file on the device. Asked for a helm's files (one that cannot be drawn must not hide the hair) and for what the
     * trial and the drawing library do without ([Figure.plain]). Every file the answer lists is needed.
     * For a wish list (what a download would bring) ask with has = { true }: a helm that is only missing here is then in the files too.
     */
    fun dress(look: Look, src: FigureSource, has: (Int) -> Boolean = { true }): Answer =
        try { Dresser(look, src, has).run() } catch (e: FigureRefused) { Refused(e.message.orEmpty()) }

    /** what the player may choose; throws [FigureRefused] when the tables cannot say */
    fun options(race: Int, sex: Int, cls: Int, src: FigureSource): List<Option> {
        val model = bodyOf(race, sex, src)
        val options = src.table(FigureTable.OPTION); val choices = src.table(FigureTable.CHOICE)
        return options.where(1, model).sortedWith(compareBy({ options.at(it, 0) }, { options.id(it) })).mapNotNull { o ->
            val rows = choices.where(4, options.id(o)).sortedWith(compareBy({ choices.at(it, 1) }, { choices.id(it) }))
                .filter { open(choices.at(it, 0), race, cls, src) }.let { noColourGone(it, src) }
            val open = rows.map { choices.id(it) }
            if (open.isEmpty()) null else Option(options.id(o), open, firstOf(open, src), rows.flatMap { listOf(choices.at(it, 2), choices.at(it, 3)) })
        }
    }

    /** "no colour" among the colours of feathers or tattoos belongs to having none of them, which is a choice of its own: beside
     *  feathers it cannot be drawn. It has no swatch and brings nothing, all the others have one */
    private fun noColourGone(rows: List<Int>, src: FigureSource): List<Int> {
        val choices = src.table(FigureTable.CHOICE)
        val (none, colours) = rows.partition { choices.at(it, 2) == 0 && choices.at(it, 3) == 0 }
        return if (none.size == 1 && colours.size >= 2 && src.table(FigureTable.ELEMENT).where(0, choices.id(none[0])).isEmpty()) colours else rows
    }

    /** is an option only paint and the face's own shape (faces, marks): its picture may come close. Hair and horns need room */
    fun onlyPainted(o: Option, src: FigureSource): Boolean {
        val e = src.table(FigureTable.ELEMENT)
        return o.colours.all { it == 0 } && o.choices.all { c -> e.where(0, c).all { e.at(it, 2) == 0 && e.at(it, 3) == 0 } }
    }

    /** the first allowed choice, but not the bald head as the first picture of a hair style (group 0 is the hair; the option's name is translated) */
    private fun firstOf(open: List<Int>, src: FigureSource): Int {
        val elements = src.table(FigureTable.ELEMENT); val geosets = src.table(FigureTable.GEOSET)
        fun shapes(choice: Int) = elements.where(0, choice).map { elements.at(it, 2) }.filter { it != 0 }.map { geosets.row(it) }.filter { it >= 0 }
        if (open.none { c -> shapes(c).any { geosets.at(it, 0) == 0 } }) return open[0]
        return open.firstOrNull { c -> shapes(c).any { geosets.at(it, 0) != 0 || geosets.at(it, 1) != 0 } } ?: open[0]
    }

    /** is a choice open to a player of this race and class (0 = no requirement) */
    private fun open(req: Int, race: Int, cls: Int, src: FigureSource): Boolean {
        if (req == 0) return true
        val q = src.table(FigureTable.REQUIREMENT)
        val r = q.row(req)
        if (r < 0 || q.at(r, 0) and 1 == 0) return false                                    // not for players
        val classes = q.at(r, 1)
        if (cls > 0 && classes != 0 && classes != -1 && classes ushr (cls - 1) and 1 == 0) return false
        if (q.at(r, 2) != 0 || q.at(r, 3) != 0) return false                                // an achievement or an item unlocks it
        val races = (q.at(r, 4).toLong() and 0xFFFFFFFFL) or (q.at(r, 5).toLong() shl 32)
        val t = src.table(FigureTable.RACE)
        val bit = t.at(t.row(race), 1)
        return races == 0L || races == -1L || bit in 0..63 && races ushr bit and 1L == 1L
    }

    private fun bodyOf(race: Int, sex: Int, src: FigureSource): Int {
        val races = src.table(FigureTable.RACE)
        val r = races.row(race)
        if (r < 0 || races.at(r, 0) and 1 != 0) throw FigureRefused("race $race is not one a player can be")
        val t = src.table(FigureTable.RACE_MODEL)
        val m = t.where(0, race).firstOrNull { t.at(it, 2) == sex } ?: throw FigureRefused("race $race has no body for sex $sex")
        return t.at(m, 1)
    }

    /** the body's model file */
    fun bodyFile(race: Int, sex: Int, src: FigureSource): Int {
        fun Int.known(what: String) = if (this >= 0) this else throw FigureRefused("$what is not in the game's tables")
        val body = bodyOf(race, sex, src)
        val bodies = src.table(FigureTable.BODY); val creatures = src.table(FigureTable.CREATURE); val models = src.table(FigureTable.CREATURE_MODEL)
        val b = bodies.row(body).known("ChrModel $body")
        return models.at(models.row(creatures.at(creatures.row(bodies.at(b, 0)).known("the body's display"), 0)).known("the body's model"), 0)
    }

    /** slot -> the geoset groups its ItemDisplayInfo values speak for, in the table's order */
    private val SLOT_GROUPS = mapOf(HEAD to intArrayOf(27, 21), SHOULDER to intArrayOf(26), SHIRT to intArrayOf(8, 10),
        CHEST to intArrayOf(8, 10, 13, 22, 28), WAIST to intArrayOf(18), LEGS to intArrayOf(11, 9, 13), FEET to intArrayOf(5, 20),
        HANDS to intArrayOf(4, 23), BACK to intArrayOf(15), TABARD to intArrayOf(12))
    /** painted in this order, the later over the earlier */
    private val ORDER = intArrayOf(SHIRT, LEGS, FEET, CHEST, WRIST, HANDS, WAIST, TABARD, BACK, SHOULDER, HEAD)
    /** the groups gear decides; every other one is the character's own */
    private val GEAR = setOf(4, 5, 8, 9, 10, 11, 12, 13, 15, 18, 20, 22, 23, 26, 27, 28)
    // the game's attachment points
    private const val HAND_R = 1; private const val HAND_L = 2; private const val SHOULDER_R = 5; private const val SHOULDER_L = 6
    private const val HELM = 11; private const val BACK_R = 26; private const val BACK_L = 27; private const val SHIELD = 28
    private const val STAFF_R = 30; private const val STAFF_L = 31; private const val HIP_L = 32; private const val HIP_R = 33
    private const val CANVAS = 1; private const val CAPE = 2; private const val ITEM_SKIN = 2          // texture types of a body / of gear

    private class Dresser(val look: Look, val src: FigureSource, val has: (Int) -> Boolean) {
        val race = look.race; val sex = look.sex
        val display = src.table(FigureTable.DISPLAY)
        val files = LinkedHashMap<FigureNeed, Int>()
        val missing = LinkedHashSet<FigureNeed>()
        val notes = ArrayList<String>()
        val leftOut = ArrayList<Int>()
        val layers = ArrayList<String>()
        val types = LinkedHashMap<Int, Int>()                  // texture type of the body -> file
        val own = LinkedHashSet<Int>()                         // textures the models name themselves
        val parts = ArrayList<String>()
        val gear = HashMap<Int, Int>()                         // geoset group -> number, from the gear
        val points = HashSet<Int>()

        fun ref(file: Int, kind: FigureKind): String = "#" + files.getOrPut(FigureNeed(file, kind)) { files.size }

        fun run(): Answer {
            if (sex !in 0..1) throw FigureRefused("sex $sex is not known")
            val body = bodyOf(race, sex, src)
            val worn = LinkedHashMap<Int, Int>()                                            // slot -> row in ItemDisplayInfo
            for (slot in ORDER) {
                val w = look.worn[slot] ?: continue
                if (slot == HEAD && !look.helm || slot == BACK && !look.cloak) continue
                val r = displayOf(w) ?: continue
                if (slot == TABARD && display.id(r) == GUILD_TABARD) { notes += "a guild's own tabard is left off: its crest is not known"; continue }
                worn[slot] = r
            }
            for ((slot, r) in worn) if (slot != HEAD && slot != SHOULDER && (display.at(r, 0) != 0 || display.at(r, 1) != 0)) {
                val item = "item ${look.worn[slot]?.item} (slot $slot)"
                // a shoulder's or a helm's model without its texture is a leftover of the tables (the Ahn'Qiraj class chests): the game shows none there
                if (display.at(r, 2) != 0 || display.at(r, 3) != 0) throw FigureRefused("$item carries a model of its own, not covered yet")
                notes += "$item: a model without a texture is left out"
            }

            val bodies = src.table(FigureTable.BODY)
            val b = bodies.row(body).known("ChrModel $body")
            val file = bodyFile(race, sex, src)
            val layout = bodies.at(b, 1)
            val layouts = src.table(FigureTable.LAYOUT)
            val size = layouts.row(layout).known("texture layout $layout").let { layouts.at(it, 0) to layouts.at(it, 1) }
            val st = src.table(FigureTable.SECTION)
            val sections = st.where(0, layout).associate { st.at(it, 1) to IntArray(4) { k -> st.at(it, 2 + k) } }

            // the character's own look
            val choices = options(race, sex, look.cls, src).map { o -> o.choices.firstOrNull { it in look.choices } ?: o.default }
            val self = Self(choices)
            paintSkin(self, layout, size, sections)
            for (slot in ORDER) {
                worn[slot]?.let { wear(slot, it, sections) }
                if (slot == SHOULDER) shoulders(worn[slot])
            }
            val helm = worn[HEAD]?.takeIf { HEAD !in leftOut }
            weapons()

            // what is shown
            val model = modelOf(file)
            val hides = if (helm == null) emptySet() else {
                val h = src.table(FigureTable.HELMET)
                h.where(2, display.at(helm, 10 + sex)).filter { h.at(it, 0) == 0 || h.at(it, 0) == race }.map { h.at(it, 1) }.toSet()
            }
            val shown = model?.let { geosets(self, it, FEET in worn, hides) }.orEmpty()
            model?.shown { it in shown }?.forEach { p ->
                own += p.files.filterIndexed { i, f -> p.types[i] == 0 && f != 0 }
                p.types.firstOrNull()?.let { if (it != 0 && it != CANVAS && it !in types) notes += "geoset ${p.geoset}: no texture of type $it" }
            }

            // a part of the look in a second model; the helm that hides its group hides it
            val second = LinkedHashMap<Int, ArrayList<Int>>()
            for (q in self.second) if (q[1] !in hides) {
                val g = q[1] * 100 + q[2]
                val m = modelOf(q[0]) ?: continue
                if (g !in m.geosets) { notes += "geoset $g is not in second model ${q[0]}"; continue }
                second.getOrPut(q[0]) { ArrayList() } += g
                m.shown { it == g }.forEach { p -> own += p.files.filterIndexed { i, f -> p.types[i] == 0 && f != 0 } }
            }
            if (missing.isNotEmpty()) return Refused("${missing.size} model files are not on this device", missing.toList())

            val out = StringBuilder("figure 1\nbody ${ref(file, FigureKind.MODEL)} ${ref(model!!.skin, FigureKind.SKIN)}")
            val plain = ArrayList<FigureNeed>()
            if (self.shape != 0) if (!has(self.shape)) plain += FigureNeed(self.shape, FigureKind.BONE) else out.append(' ').append(ref(self.shape, FigureKind.BONE))
            out.append('\n')
            for ((f, g) in second) out.append("second ${ref(f, FigureKind.MODEL)} ${ref(src.model(f).skin, FigureKind.SKIN)} ${g.distinct().sorted().joinToString(",")}\n")
            out.append("geosets ${shown.sorted().joinToString(",")}\ncanvas ${size.first} ${size.second}\n")
            layers.forEach { out.append(it).append('\n') }
            for ((t, f) in types.toSortedMap()) out.append("tex $t ${ref(f, FigureKind.TEXTURE)}\n")
            parts.forEach { out.append(it).append('\n') }
            val must = files.keys.filter { it.kind != FigureKind.BONE }.toSet()
            for (f in own.sorted()) if (!has(f)) plain += FigureNeed(f, FigureKind.TEXTURE) else out.append("file $f ${ref(f, FigureKind.TEXTURE)}\n")
            out.append("turn ${look.turn}\n")
            return Figure(out.toString(), files.keys.toList(), choices, leftOut, notes, plain, must)
        }

        /** the model's facts, or null when it must come to the device first (all of those are named at once) */
        fun modelOf(file: Int): FigureModel? = try { src.model(file) } catch (e: FigureNotHere) { missing += e.need; null }
        fun Int.known(what: String): Int = if (this >= 0) this else throw FigureRefused("$what is not in the game's tables")

        /** the shown look first; without one the item's first look (the lowest modifier). null = one of the game's hidden looks (a row
         *  with display 0): nothing is shown in that slot */
        fun displayOf(w: Worn): Int? {
            val looks = src.table(FigureTable.ITEM_LOOK)
            val row = if ((w.look ?: 0) > 0) looks.row(w.look!!)
                else looks.where(0, w.item).minWithOrNull(compareBy({ looks.at(it, 1) }, { looks.at(it, 2) })) ?: -1
            if (row < 0) throw FigureRefused("item ${w.item} has no look in the game's tables" + (w.look?.let { " (look $it)" } ?: ""))
            val a = src.table(FigureTable.APPEARANCE)
            val r = a.row(looks.at(row, 2))
            if (r >= 0 && a.at(r, 0) == 0) return null
            return (if (r < 0) -1 else display.row(a.at(r, 0))).known("the look of item ${w.item}")
        }

        /** what the choices of the face and body bring */
        inner class Self(choices: List<Int>) {
            val geosets = HashMap<Int, Int>()                  // group -> number
            val materials = HashMap<Int, Int>()                // target -> texture resource
            val second = ArrayList<IntArray>()                 // file, group, number
            val swaps = ArrayList<IntArray>()                  // group, from, to
            var shape = 0
            init {
                val chosen = choices.toSet()
                val e = src.table(FigureTable.ELEMENT)
                fun row(t: FigureTable, id: Int) = src.table(t).row(id).known("${t.name} $id")
                for (c in choices) for (r in e.where(0, c)) {
                    if (e.at(r, 1) != 0 && e.at(r, 1) !in chosen) continue
                    e.at(r, 2).let { if (it != 0) { val t = src.table(FigureTable.GEOSET); val q = row(FigureTable.GEOSET, it); geosets[t.at(q, 0)] = t.at(q, 1) } }
                    e.at(r, 3).let { if (it != 0) { val t = src.table(FigureTable.SECOND_MODEL); val q = row(FigureTable.SECOND_MODEL, it); second += IntArray(3) { k -> t.at(q, k) } } }
                    e.at(r, 4).let { if (it != 0) { val t = src.table(FigureTable.MATERIAL); val q = row(FigureTable.MATERIAL, it); materials[t.at(q, 0)] = t.at(q, 1) } }
                    e.at(r, 5).let { if (it != 0) shape = src.table(FigureTable.FACE_SHAPE).at(row(FigureTable.FACE_SHAPE, it), 0) }
                    e.at(r, 6).let { if (it != 0) { val t = src.table(FigureTable.GEOSET_SWAP); val q = row(FigureTable.GEOSET_SWAP, it); swaps += IntArray(3) { k -> t.at(q, k) } } }
                }
            }
        }

        fun paint(file: Int, at: IntArray, blend: Int) {
            layers += "layer ${ref(file, FigureKind.TEXTURE)} ${at.joinToString(" ")} $blend"
        }

        fun paintSkin(self: Self, layout: Int, size: Pair<Int, Int>, sections: Map<Int, IntArray>) {
            val t = src.table(FigureTable.LAYER)
            for (r in t.where(5, layout).sortedBy { t.at(it, 1) }) {
                val res = self.materials[t.at(r, 4)] ?: continue
                val file = texture(res) ?: throw FigureRefused("a skin picture (resource $res) is not in the game's tables")
                if (t.at(r, 0) != CANVAS) { types[t.at(r, 0)] = file; continue }
                val blend = when (val b = t.at(r, 2)) {
                    0, 1 -> 0                                  // a plain copy
                    4, 6, 7 -> b
                    9, 15 -> 1                                 // by the picture's own alpha
                    else -> throw FigureRefused("a skin layer is mixed in a way this version does not know ($b)")
                }
                val mask = t.at(r, 3)
                if (mask == -1) paint(file, intArrayOf(0, 0, size.first, size.second), blend)
                else for (part in 0..15) if (mask ushr part and 1 == 1) sections[part]?.let { paint(file, it, blend) }
            }
        }

        fun wear(slot: Int, r: Int, sections: Map<Int, IntArray>) {
            val item = look.worn[slot]?.item
            val p = src.table(FigureTable.DISPLAY_PAINT)
            for (q in p.where(2, display.id(r)).sortedBy { p.at(it, 0) }) {
                val at = sections[p.at(q, 0)] ?: continue      // hooves: their layout has no feet to paint
                paint(texture(p.at(q, 1)) ?: throw FigureRefused("item $item (slot $slot): a texture is not in the game's tables"), at, 1)
            }
            SLOT_GROUPS[slot]?.forEachIndexed { i, g ->
                val v = display.at(r, 4 + i)
                // a robe is a robe, whether the chest or the legs say so
                if (v != 0 || i == 0 || g == 20) gear[g] = maxOf(v + 1, if (g == 13) gear[g] ?: 0 else 0)
            }
            when (slot) {
                BACK -> if (display.at(r, 2) != 0) types[CAPE] = texture(display.at(r, 2)) ?: throw FigureRefused("cloak $item: its texture is not in the game's tables")
                HEAD -> if (display.at(r, 0) != 0) {
                    // a display that names no texture: the model brings its own
                    val m = model(display.at(r, 0), null); val t = texture(display.at(r, 2)); val own = display.at(r, 2) == 0
                    if (m != null && has(m) && (if (t == null) own else has(t))) part("helm $item", m, t, HELM)
                    else { leftOut += HEAD; notes += "helm $item cannot be drawn: the hair is kept" }
                }
            }
        }

        /** a display's first model is the left shoulder's, its second the right one's ([right] = the row of the look, null = hidden) */
        fun shoulders(right: Int?) {
            val w = look.worn[SHOULDER] ?: return
            val left = if ((w.left ?: 0) > 0) displayOf(Worn(w.item, w.left)) else right
            // what a shoulder paints on the body is one picture for both sides
            if (painted(left) != painted(right)) throw FigureRefused("shoulder ${w.item}: its two looks paint the body differently")
            for ((i, r) in listOf(left, right).withIndex()) if (r != null && display.at(r, i) != 0) {
                val skin = display.at(r, 2 + i).takeIf { it != 0 } ?: display.at(r, 2)
                part("shoulder ${w.item}", model(display.at(r, i), i) ?: throw FigureRefused("shoulder ${w.item} has no model for this race"), texture(skin), if (i == 0) SHOULDER_L else SHOULDER_R)
            }
        }
        private fun painted(r: Int?): Set<Pair<Int, Int>> {
            val p = src.table(FigureTable.DISPLAY_PAINT)
            return if (r == null) emptySet() else p.where(2, display.id(r)).map { p.at(it, 0) to p.at(it, 1) }.toSet()
        }

        fun part(what: String, model: Int, texture: Int?, point: Int) {
            points += point
            val m = modelOf(model) ?: return
            for (p in m.shown { true }) {
                val first = p.types.firstOrNull() ?: continue
                if (first != 0 && (first != ITEM_SKIN || texture == null)) throw FigureRefused("$what asks for a texture of type $first that its tables do not give")
                own += p.files.filterIndexed { i, f -> p.types[i] == 0 && f != 0 }
            }
            parts += "part ${ref(model, FigureKind.MODEL)} ${ref(m.skin, FigureKind.SKIN)} $point 1"
            if (texture != null) parts += "ptex $ITEM_SKIN ${ref(texture, FigureKind.TEXTURE)}"
        }

        /** put away where the item's own sheathe type says; what has no such place is in the hand */
        fun weapons() {
            val items = src.table(FigureTable.ITEM)
            for (slot in intArrayOf(MAIN, OFF, RANGED)) {
                val w = look.worn[slot] ?: continue
                val it = items.row(w.item)
                if (slot == RANGED) {                          // idols, wands and thrown weapons are not worn on the body; a bow only on a free back
                    val bow = it >= 0 && items.at(it, 0) == 2 && items.at(it, 1) in BOWS
                    if (!bow || BACK_R in points) { notes += "ranged item ${w.item} is not shown"; continue }
                }
                it.known("item ${w.item}")
                val r = displayOf(w) ?: continue
                val off = slot == OFF
                val kind = items.at(it, 2)
                val point = when {
                    slot == RANGED -> BACK_R
                    kind == 14 -> SHIELD
                    kind == 23 -> HAND_L                       // held in the off hand
                    else -> when (items.at(it, 3)) {
                        3 -> if (off) HIP_R else HIP_L
                        2 -> if (off) STAFF_L else STAFF_R
                        1, 7 -> if (off) BACK_L else BACK_R
                        else -> if (off) HAND_L else HAND_R
                    }
                }
                val m = display.at(r, 0).takeIf { it != 0 }?.let { model(it, null) } ?: throw FigureRefused("weapon ${w.item} has no model in the game's tables")
                part("weapon ${w.item}", m, texture(display.at(r, 2)), point)
            }
        }

        fun geosets(self: Self, m: FigureModel, boots: Boolean, hides: Set<Int>): Set<Int> {
            for ((g, from, to) in self.swaps) if (gear[g] == from && g * 100 + to in m.geosets) gear[g] = to       // undead bones under cloak and tabard
            val groups = m.geosets.filter { it >= 100 }.map { it / 100 }.toSet()
            val on = hashSetOf(0)
            for (g in groups) when {
                g in self.geosets -> on += g * 100 + self.geosets.getValue(g)
                g in GEAR -> on += g * 100 + (gear[g] ?: 1)
                g == 33 -> on += 3301                          // the eyes; without them the sockets are empty
                g == 7 -> on += 702                            // ears
                g == 32 -> on += if (3202 in m.geosets) 3202 else 3201                      // the plain face
            }
            for ((g, v) in gear) if (v > 1 && g * 100 + v !in m.geosets) notes += "geoset ${g * 100 + v} is not in the body"
            val hair = self.geosets[0] ?: 1                    // 0 = the bald style
            on += hair
            if (20 in groups) { on.removeAll { it / 100 == 20 }; on += 2000 + if (boots) maxOf(gear[20] ?: 1, 2) else 1 }
            // a robe's skirt stands in for trousers, boot tops and the tabard's tail
            if ((gear[13] ?: 1) >= 2) on.removeAll { it / 100 in ROBE_HIDES && it != 1201 }
            if ((gear[4] ?: 1) > 1) on.removeAll { it / 100 == 8 }                          // glove cuffs over sleeves
            if ((gear[5] ?: 1) > 1) on.removeAll { it / 100 == 9 }                          // boot tops over trouser cuffs
            for (g in hides) {
                if (g == 0) { on.removeAll { it in 1..99 }; on += if (hair != 0) 1 else 0 } // hidden hair = the short cap
                else on.removeAll { it / 100 == g }
            }
            on.retainAll { it == 0 || it in m.geosets }
            return on
        }

        /** how well a file made for (sex, race) fits; -1 = made for somebody else */
        fun fit(fileSex: Int, fileRace: Int, r: Int, s: Int): Int =
            if (fileRace != 0 && fileRace != r || fileSex != s && fileSex != 2 && fileSex != 3) -1
            else 2 + (if (fileSex == s) 2 else 0) + (if (fileRace == r) 4 else 0)

        /** whose gear this race borrows when it has none of its own (the Skyborne: the blood elves'), as (race, sex) */
        fun lender(texture: Boolean): Pair<Int, Int>? {
            val t = src.table(FigureTable.RACE)
            val at = 2 + (if (texture) 4 else 0) + 2 * sex
            val r = t.row(race)
            return (t.at(r, at) to t.at(r, at + 1)).takeIf { it.first != 0 && it.second != 255 }
        }

        /** a texture resource's file for this race and sex, or null */
        fun texture(res: Int): Int? {
            if (res == 0) return null
            val t = src.table(FigureTable.TEXTURE); val of = src.table(FigureTable.TEXTURE_FOR)
            val rows = t.where(1, res)
            var r = race; var s = sex
            lender(true)?.let { (lr, ls) ->
                val made = rows.map { f -> of.row(t.id(f)).let { if (it < 0) 0 else of.at(it, 2) } }
                if (race !in made && lr in made) { r = lr; s = ls }
            }
            var best = 0; var score = Int.MIN_VALUE
            for (q in rows) if (t.at(q, 0) == 0) {
                val f = t.id(q); val c = of.row(f)
                val v = if (c < 0) 1 else fit(of.at(c, 0), of.at(c, 2), r, s)
                if (v > score || v == score && f > best) { score = v; best = f }
            }
            return best.takeIf { it != 0 }
        }

        /** a model resource's file for this race, sex and side, or null */
        fun model(res: Int, side: Int?): Int? = modelFor(res, race, sex, side) ?: lender(false)?.let { (r, s) -> modelFor(res, r, s, side) }
        private fun modelFor(res: Int, r: Int, s: Int, side: Int?): Int? {
            val t = src.table(FigureTable.MODEL); val of = src.table(FigureTable.MODEL_FOR)
            var best: Int? = null; var score = -1
            for (q in t.where(0, res)) {
                val f = t.id(q); val c = of.row(f)
                val v = when {
                    c < 0 -> 1
                    side != null && of.at(c, 3) != -1 && of.at(c, 3) != side -> -1
                    else -> fit(of.at(c, 0), of.at(c, 2), r, s)
                }
                if (v > score) { score = v; best = f }
            }
            return best
        }
    }
    /** the ItemDisplayInfo row of the tabard that shows the guild's crest: neither the crest nor its colours are told by the game's tables */
    const val GUILD_TABARD = 736793
    private val ROBE_HIDES = setOf(5, 9, 11, 12)
    private val BOWS = setOf(2, 3, 18)                         // bow, gun, crossbow
}
