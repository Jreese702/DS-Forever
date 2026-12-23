package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * THE DRESSING RULES of the character's picture. The game's tables are not ours to keep here, so the rules run on small tables made by
 * hand; [theTrialsTwentyFigures] compares with the PC trial's numbers when WC_FIGURE_TABLES names a folder with the player's own tables
 * (<file number>.db2, and files/<file number> for the models).
 */
class FigureRulesTest {
    /** a small world: one race (1) with its own gear, one (95) that borrows race 1's, a body with the usual parts */
    internal class World : FigureSource {
        val rows = HashMap<FigureTable, LinkedHashMap<Int, IntArray>>()
        val models = HashMap<Int, FigureModel>()
        private val made = HashMap<FigureTable, FigureRows>()
        fun put(t: FigureTable, id: Int, vararg v: Int) {
            assertEquals("$t's columns", t.fields.size + if (t.parents) 1 else 0, v.size)
            rows.getOrPut(t) { LinkedHashMap() }[id] = v
            made.remove(t)
        }
        override fun table(t: FigureTable) = made.getOrPut(t) {
            val r = rows[t].orEmpty().toList()
            FigureRows(IntArray(r.size) { r[it].first }, Array(t.fields.size + if (t.parents) 1 else 0) { c -> IntArray(r.size) { r[it].second[c] } })
        }
        override fun model(file: Int) = models[file] ?: throw FigureNotHere(FigureNeed(file, FigureKind.MODEL))

        fun body(vararg geosets: Int) = FigureModel(501, geosets.map { FigureModel.Piece(it, intArrayOf(1), intArrayOf(0)) }, geosets.toSet())
        /** an item: [slot values] = models, textures, six geoset values, helmet rules */
        fun item(id: Int, m: Int = 0, m2: Int = 0, t: Int = 0, geo: List<Int> = emptyList(), rule: Int = 0, kind: Int = 0, sheathe: Int = 0, cls: Int = 4, sub: Int = 0) {
            put(FigureTable.ITEM, id, cls, sub, kind, sheathe)
            put(FigureTable.ITEM_LOOK, id * 10, id, 0, id)
            put(FigureTable.APPEARANCE, id, id)
            put(FigureTable.DISPLAY, id, m, m2, t, 0, *IntArray(6) { geo.getOrElse(it) { 0 } }, rule, rule)
        }
        /** a texture resource with one file for everybody, the file = the resource */
        fun paint(res: Int) = put(FigureTable.TEXTURE, res, 0, res)
        /** a gear model for (race, sex) under resource [res] */
        fun gear(res: Int, file: Int, race: Int = 0, sex: Int = 3, side: Int = -1) {
            put(FigureTable.MODEL, file, res); put(FigureTable.MODEL_FOR, file, sex, 0, race, side)
            models[file] = FigureModel(file + 1, listOf(FigureModel.Piece(0, intArrayOf(2, 0), intArrayOf(0, 7000))), setOf(0))
        }

        init {
            for ((race, bit, lender) in listOf(Triple(1, 0, 0), Triple(95, 32, 1))) {
                val other = if (lender == 0) 255 else 0
                put(FigureTable.RACE, race, 4, bit, lender, other, lender, if (lender == 0) 255 else 1, lender, other, lender, if (lender == 0) 255 else 1)
                for (sex in 0..1) put(FigureTable.RACE_MODEL, race * 2 + sex, race, 1, sex)
            }
            put(FigureTable.RACE, 9, 1, 8, 0, 255, 0, 255, 0, 255, 0, 255)
            put(FigureTable.BODY, 1, 11, 21); put(FigureTable.CREATURE, 11, 12); put(FigureTable.CREATURE_MODEL, 12, 500)
            put(FigureTable.LAYOUT, 21, 1024, 512)
            put(FigureTable.SECTION, 1, 21, 0, 0, 0, 256, 128); put(FigureTable.SECTION, 2, 21, 9, 512, 0, 512, 512)
            models[500] = body(0, 1, 2, 3, 401, 402, 501, 502, 702, 802, 901, 902, 1101, 1201, 1202, 1301, 1302, 1501, 1502, 1801, 2001, 2002, 2005, 3001, 3202, 3301, 3401)
            // skin (always), then hair: bald first, one for another class, one for another race, one unlocked by an achievement, two free
            put(FigureTable.OPTION, 31, 1, 1); put(FigureTable.OPTION, 32, 2, 1)
            put(FigureTable.CHOICE, 41, 0, 1, 0, 0, 31)
            put(FigureTable.CHOICE, 51, 0, 1, 0, 0, 32); put(FigureTable.CHOICE, 52, 61, 2, 0, 0, 32); put(FigureTable.CHOICE, 53, 62, 3, 0, 0, 32)
            put(FigureTable.CHOICE, 54, 63, 4, 0, 0, 32); put(FigureTable.CHOICE, 56, 64, 6, 0, 0, 32); put(FigureTable.CHOICE, 55, 0, 5, 0, 0, 32)
            put(FigureTable.REQUIREMENT, 61, 1, 1 shl 3, 0, 0, 0, 0)
            put(FigureTable.REQUIREMENT, 62, 1, 0, 0, 0, 1 shl 5, 0)
            put(FigureTable.REQUIREMENT, 63, 1, 0, 777, 0, 0, 0)
            put(FigureTable.REQUIREMENT, 64, 1, -1, 0, 0, 1, 1)            // race bits 0 and 32
            put(FigureTable.ELEMENT, 1, 41, 0, 0, 0, 71, 81, 0)
            put(FigureTable.ELEMENT, 2, 51, 0, 91, 0, 0, 0, 0)
            put(FigureTable.ELEMENT, 3, 55, 0, 92, 0, 0, 0, 0); put(FigureTable.ELEMENT, 4, 55, 41, 0, 0, 72, 0, 0)
            put(FigureTable.ELEMENT, 5, 55, 999, 0, 0, 73, 0, 0)           // only beside a choice that is not made
            put(FigureTable.ELEMENT, 6, 56, 0, 93, 95, 0, 0, 0)
            put(FigureTable.GEOSET, 91, 0, 0); put(FigureTable.GEOSET, 92, 0, 2); put(FigureTable.GEOSET, 93, 0, 3)
            put(FigureTable.MATERIAL, 71, 1, 801); put(FigureTable.MATERIAL, 72, 10, 802); put(FigureTable.MATERIAL, 73, 1, 803)
            put(FigureTable.FACE_SHAPE, 81, 600)
            put(FigureTable.SECOND_MODEL, 95, 650, 34, 1)
            models[650] = FigureModel(651, listOf(FigureModel.Piece(3401, intArrayOf(6), intArrayOf(0))), setOf(3401))
            put(FigureTable.LAYER, 1, 6, 1, 1, -1, 10, 21); put(FigureTable.LAYER, 2, 1, 0, 1, -1, 1, 21)
            for (r in 801..803) paint(r)
        }
    }

    private fun answer(w: World, worn: Map<Int, Int>, race: Int = 1, sex: Int = 0, cls: Int = 1, helm: Boolean = true, cloak: Boolean = true,
                       choices: List<Int> = emptyList(), has: (Int) -> Boolean = { true }) =
        FigureRules.dress(FigureRules.Look(race, sex, cls, worn.mapValues { FigureRules.Worn(it.value) }, helm, cloak, choices), w, has)
    private fun figure(w: World, worn: Map<Int, Int>, race: Int = 1, sex: Int = 0, cls: Int = 1, helm: Boolean = true, cloak: Boolean = true,
                       choices: List<Int> = emptyList(), has: (Int) -> Boolean = { true }): FigureRules.Figure =
        when (val a = answer(w, worn, race, sex, cls, helm, cloak, choices, has)) {
            is FigureRules.Figure -> a
            is FigureRules.Refused -> throw AssertionError("refused: ${a.why}")
        }
    private fun why(a: FigureRules.Answer) = (a as FigureRules.Refused).why

    /** the description with the file numbers in place of the "#n" */
    private fun lines(f: FigureRules.Figure) = f.text.trim().lines().map { l ->
        l.split(' ').joinToString(" ") { if (it.startsWith("#")) f.files[it.drop(1).toInt()].file.toString() else it }
    }
    private fun geosets(f: FigureRules.Figure) = lines(f).first { it.startsWith("geosets ") }.drop(8).split(',').map { it.toInt() }
    private fun points(f: FigureRules.Figure) = lines(f).filter { it.startsWith("part ") }.map { it.split(' ')[3].toInt() }

    @Test fun aBareBodyIsTheWholeDescription() {
        val f = figure(World(), emptyMap())
        assertEquals(listOf("figure 1", "body 500 501 600", "geosets 0,2,401,501,702,901,1101,1201,1301,1501,1801,2001,3202,3301", "canvas 1024 512",
            "layer 801 0 0 1024 512 0", "tex 6 802", "turn 20"), lines(f))
        assertEquals("every file once, with its kind", listOf(FigureNeed(801, FigureKind.TEXTURE), FigureNeed(500, FigureKind.MODEL), FigureNeed(501, FigureKind.SKIN),
            FigureNeed(600, FigureKind.BONE), FigureNeed(802, FigureKind.TEXTURE)), f.files)
        assertEquals("the first hair that is not the bald head", listOf(41, 55), f.choices)
        assertTrue(f.leftOut.isEmpty())
    }

    @Test fun onlyChoicesOpenToThePlayer() {
        val w = World()
        fun hair(race: Int, cls: Int) = FigureRules.options(race, 0, cls, w).first { it.id == 32 }.choices
        assertEquals(listOf(51, 55, 56), hair(1, 1))
        assertEquals("class 4's own", listOf(51, 52, 55, 56), hair(1, 4))
        assertEquals("a race bit above 31", listOf(51, 55, 56), hair(95, 1))
        assertEquals("a choice that is not open falls back", listOf(41, 55), figure(w, emptyMap(), choices = listOf(53)).choices)
        assertEquals("bald when chosen", 1, geosets(figure(w, emptyMap(), choices = listOf(51))).count { it < 100 })
    }

    /** the Skyborne's feathers: "no colour" has no swatch and brings nothing; beside feathers it cannot be drawn */
    @Test fun noColourIsNotAColour() {
        val w = World(); fun of(o: Int) = FigureRules.options(1, 0, 1, w).first { it.id == o }
        w.put(FigureTable.OPTION, 33, 3, 1)
        w.put(FigureTable.CHOICE, 70, 0, 1, 0, 0, 33); w.put(FigureTable.CHOICE, 71, 0, 2, 5, 6, 33); w.put(FigureTable.CHOICE, 72, 0, 3, 7, 0, 33)
        assertEquals(listOf(71, 72), of(33).choices); assertEquals(71, of(33).default); assertEquals(listOf(5, 6, 7, 0), of(33).colours)
        // on and off (the undead's glowing eyes), and one without a swatch that does bring something, stay
        w.put(FigureTable.OPTION, 34, 4, 1); w.put(FigureTable.CHOICE, 80, 0, 1, 5, 0, 34); w.put(FigureTable.CHOICE, 81, 0, 2, 0, 0, 34)
        assertEquals(listOf(80, 81), of(34).choices)
        assertEquals(listOf(51, 55, 56), of(32).choices)
    }

    @Test fun gearShapesAndPaint() {
        val w = World()
        w.item(100, geo = listOf(0, 0, 1)); w.put(FigureTable.DISPLAY_PAINT, 1, 0, 901, 100); w.put(FigureTable.DISPLAY_PAINT, 2, 7, 902, 100)
        w.paint(901); w.paint(902)
        w.item(101, geo = listOf(1, 0)); w.item(102, geo = listOf(1)); w.item(103, geo = listOf(1)); w.item(104, geo = listOf(1, 1, 0))
        w.item(105, t = 903, geo = listOf(1)); w.paint(903)
        val plain = figure(w, mapOf(FigureRules.FEET to 101, FigureRules.HANDS to 102, FigureRules.LEGS to 104))
        assertTrue("boots: their tops and feet; no trouser cuffs under them", geosets(plain).let { 502 in it && 2002 in it && it.none { g -> g / 100 == 9 } })
        val robe = figure(w, mapOf(FigureRules.CHEST to 100, FigureRules.FEET to 101, FigureRules.TABARD to 103, FigureRules.BACK to 105))
        assertTrue("a robe hides trousers, boot tops and the tabard's tail", geosets(robe).let { 1302 in it && it.none { g -> g / 100 in setOf(5, 9, 11, 12) } })
        assertTrue("painted by its own alpha; a part this body has not is left alone", "layer 901 0 0 256 128 1" in lines(robe) && lines(robe).none { "902" in it })
        assertTrue("the cloak", "tex 2 903" in lines(robe) && 1502 in geosets(robe))
        val off = figure(w, mapOf(FigureRules.BACK to 105), cloak = false)
        assertTrue("cloak switched off", 1501 in geosets(off) && lines(off).none { it.startsWith("tex 2") })
    }

    @Test fun aHelmHidesHairOnlyWhenItIsDrawn() {
        val w = World()
        w.item(110, m = 120, t = 904, rule = 5); w.paint(904); w.gear(120, 1200, race = 1, sex = 0)
        w.put(FigureTable.HELMET, 1, 1, 0, 5); w.put(FigureTable.HELMET, 2, 0, 34, 5); w.put(FigureTable.HELMET, 3, 2, 7, 5)
        val f = figure(w, mapOf(FigureRules.HEAD to 110), choices = listOf(56))
        assertTrue("the short cap; another race's rule does not count", geosets(f).let { 1 in it && 3 !in it && 702 in it })
        assertEquals("part 1200 1201 11 1", lines(f).first { it.startsWith("part") })
        assertTrue("its own second texture is named", "file 7000 7000" in lines(f) && "ptex 2 904" in lines(f))
        assertTrue("the second model's group is hidden with it", lines(f).none { it.startsWith("second") })
        assertTrue("without the helm it shows", "second 650 651 3401" in lines(figure(w, emptyMap(), choices = listOf(56))))
        for (g in listOf(figure(w, mapOf(FigureRules.HEAD to 110), sex = 1), figure(w, mapOf(FigureRules.HEAD to 110), has = { it != 1200 }))) {
            assertTrue("a helm that cannot be drawn hides nothing", 2 in geosets(g) && points(g).isEmpty())
            assertEquals("and the picture says so", listOf(FigureRules.HEAD), g.leftOut)
        }
        val shown = figure(w, mapOf(FigureRules.HEAD to 110), helm = false)
        assertTrue("helm switched off", 2 in geosets(shown) && shown.leftOut.isEmpty() && points(shown).isEmpty())
        assertEquals("a race with none of its own borrows", listOf(11), points(figure(w, mapOf(FigureRules.HEAD to 110), race = 95)))
    }

    @Test fun aShineThatIsNotHereIsLeftOutNotAskedFor() {
        val w = World()
        w.item(131, m = 130, t = 905, kind = 13, sheathe = 3, cls = 2); w.gear(130, 1300); w.paint(905)
        val f = figure(w, mapOf(FigureRules.MAIN to 131), has = { it != 7000 })
        assertTrue("the weapon is drawn", "part 1300 1301 32 1" in lines(f) && lines(f).none { it.startsWith("file ") })
        assertTrue("no needed file for it", f.files.none { it.file == 7000 })
        assertEquals(listOf(FigureNeed(7000, FigureKind.TEXTURE)), f.plain)
        assertTrue(figure(w, mapOf(FigureRules.MAIN to 131)).let { "file 7000 7000" in lines(it) && it.plain.isEmpty() })
    }

    @Test fun aFaceShapeNoBuildHasDoesNotStopThePicture() {
        val f = figure(World(), emptyMap(), has = { it != 600 })
        assertEquals("body 500 501", lines(f)[1])
        assertTrue(f.files.none { it.kind == FigureKind.BONE }); assertEquals(listOf(FigureNeed(600, FigureKind.BONE)), f.plain)
    }

    @Test fun weaponsHangWhereTheirSheatheTypeSays() {
        val w = World()
        w.gear(130, 1300); w.paint(905)
        fun arm(id: Int, kind: Int, sheathe: Int, sub: Int = 7) = w.item(id, m = 130, t = 905, kind = kind, sheathe = sheathe, cls = 2, sub = sub)
        arm(131, 13, 3); arm(132, 17, 1); arm(133, 17, 2); arm(134, 14, 4); arm(135, 23, 3); arm(136, 15, 0, sub = 2); arm(137, 26, 0, sub = 19); arm(138, 13, 0)
        fun at(vararg s: Pair<Int, Int>) = points(figure(w, mapOf(*s)))
        val main = FigureRules.MAIN; val off = FigureRules.OFF; val ranged = FigureRules.RANGED
        assertEquals(listOf(32, 33), at(main to 131, off to 131))
        assertEquals(listOf(26), at(main to 132)); assertEquals(listOf(30), at(main to 133))
        assertEquals(listOf(32, 28), at(main to 131, off to 134))
        assertEquals("held in the off hand", listOf(32, 2), at(main to 131, off to 135))
        assertEquals("no place on the body: in the hand", listOf(1), at(main to 138))
        assertEquals("a bow on a free back", listOf(32, 26), at(main to 131, ranged to 136))
        assertEquals("not two on one spot", listOf(26), at(main to 132, ranged to 136))
        assertEquals("a wand is not worn on the body", emptyList<Int>(), at(ranged to 137))
    }

    @Test fun shouldersBySide() {
        val w = World()
        w.item(140, m = 141, m2 = 141, t = 906); w.paint(906); w.gear(141, 1410, side = 0); w.gear(141, 1412, side = 1)
        assertEquals(listOf("part 1410 1411 6 1", "part 1412 1413 5 1"), lines(figure(w, mapOf(FigureRules.SHOULDER to 140))).filter { it.startsWith("part") })
    }

    /** the game's own answer has the left shoulder's look apart from the right one's */
    @Test fun twoShoulderLooks() {
        val w = World()
        for ((id, m, t) in listOf(Triple(140, 141, 906), Triple(142, 143, 907))) { w.item(id, m = m, m2 = m, t = t); w.paint(t); w.gear(m, m * 10, side = 0); w.gear(m, m * 10 + 2, side = 1) }
        w.put(FigureTable.ITEM_LOOK, 77343, 999, 0, 24531); w.put(FigureTable.APPEARANCE, 24531, 0)
        fun on(look: Int?, left: Int?) = FigureRules.dress(FigureRules.Look(1, 0, 1, mapOf(FigureRules.SHOULDER to FigureRules.Worn(140, look, left))), w)
        fun parts(look: Int?, left: Int?) = lines(on(look, left) as FigureRules.Figure).filter { it.startsWith("part") || it.startsWith("ptex") }
        val left = listOf("part 1410 1411 6 1", "ptex 2 906"); val right = listOf("part 1412 1413 5 1", "ptex 2 906")
        assertEquals("the item's own on both", left + right, parts(null, null))
        assertEquals("another one on the left", listOf("part 1430 1431 6 1", "ptex 2 907") + right, parts(1400, 1420))
        assertEquals("another one on the right", left + listOf("part 1432 1433 5 1", "ptex 2 907"), parts(1420, 1400))
        assertEquals("the left one hidden", right, parts(1400, 77343))
        assertEquals("the right one hidden", left, parts(77343, 1400))
        assertEquals("both hidden", emptyList<String>(), parts(77343, null))
        w.put(FigureTable.DISPLAY_PAINT, 9, 0, 906, 142)
        assertTrue("one paints the body, the other does not: not told apart by the tables", "differently" in why(on(1400, 1420)))
        assertEquals("both the same one that paints", 2, parts(1420, null).count { it.startsWith("part") })
    }

    /** the game's hidden looks have an ItemAppearance row whose display is 0 */
    @Test fun aHiddenLookShowsNothing() {
        val w = World()
        w.item(110, m = 120, t = 904, rule = 5); w.paint(904); w.gear(120, 1200); w.put(FigureTable.HELMET, 1, 0, 0, 5)
        w.item(100, geo = listOf(0, 0, 1)); w.put(FigureTable.DISPLAY_PAINT, 1, 0, 904, 100)
        w.put(FigureTable.ITEM_LOOK, 77344, 999, 0, 29124); w.put(FigureTable.APPEARANCE, 29124, 0)
        fun on(look: Int?) = FigureRules.dress(FigureRules.Look(1, 0, 1, mapOf(FigureRules.HEAD to FigureRules.Worn(110, look), FigureRules.CHEST to FigureRules.Worn(100, look))), w)
        assertTrue("worn: the hair is hidden", 2 !in geosets(on(null) as FigureRules.Figure))
        val f = on(77344) as FigureRules.Figure
        assertEquals("as with nothing worn", lines(figure(w, emptyMap())), lines(f)); assertTrue(f.leftOut.isEmpty())
        w.put(FigureTable.APPEARANCE, 29124, 4711)
        assertTrue("a display the tables do not have is still refused", "not in the game's tables" in why(on(77344)))
        w.rows[FigureTable.APPEARANCE]!!.remove(29124); w.put(FigureTable.APPEARANCE, 1, 1)
        assertTrue("so is an appearance they do not have", "not in the game's tables" in why(on(77344)))
    }

    @Test fun aHelmThatBringsItsOwnTexture() {
        val w = World(); w.item(110, m = 120); w.gear(120, 1200)
        assertTrue("its model wants a texture nobody names", "texture of type 2" in why(answer(w, mapOf(FigureRules.HEAD to 110))))
        w.models[1200] = FigureModel(1201, listOf(FigureModel.Piece(0, intArrayOf(0), intArrayOf(7000))), setOf(0))
        val f = figure(w, mapOf(FigureRules.HEAD to 110))
        assertEquals(listOf("part 1200 1201 11 1"), lines(f).filter { it.startsWith("p") }); assertTrue(f.leftOut.isEmpty())
        w.item(110, m = 120, t = 999)
        assertEquals("one that names a texture without a file", listOf(FigureRules.HEAD), figure(w, mapOf(FigureRules.HEAD to 110)).leftOut)
    }

    @Test fun theGuildsOwnTabardIsLeftOff() {
        val w = World(); w.paint(904); w.item(103, geo = listOf(1)); w.item(104, geo = listOf(1))
        w.put(FigureTable.APPEARANCE, 104, FigureRules.GUILD_TABARD); w.put(FigureTable.DISPLAY, FigureRules.GUILD_TABARD, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0)
        w.put(FigureTable.DISPLAY_PAINT, 1, 0, 904, FigureRules.GUILD_TABARD)
        assertTrue("another tabard is drawn", 1202 in geosets(figure(w, mapOf(FigureRules.TABARD to 103))))
        val f = figure(w, mapOf(FigureRules.TABARD to 104))
        assertEquals("the rest of the figure stays", lines(figure(w, emptyMap())), lines(f)); assertTrue(f.leftOut.isEmpty() && "crest" in f.notes.single())
    }

    @Test fun theShownLookBeatsTheItem() {
        val w = World()
        w.item(150, geo = listOf(0)); w.item(151, geo = listOf(1))
        fun hands(look: Int?) = FigureRules.dress(FigureRules.Look(1, 0, 1, mapOf(FigureRules.HANDS to FigureRules.Worn(150, look))), w)
        assertTrue(401 in geosets(hands(null) as FigureRules.Figure))
        assertTrue(402 in geosets(hands(1510) as FigureRules.Figure))
        assertTrue("a look nobody knows is not guessed", "no look" in why(hands(9999)))
    }

    @Test fun whatIsNotKnownIsRefused() {
        val w = World()
        assertTrue("not playable", "race 9" in why(answer(w, emptyMap(), race = 9)))
        assertTrue("race 77" in why(answer(w, emptyMap(), race = 77)))
        assertTrue("sex" in why(answer(w, emptyMap(), sex = 2)))
        assertTrue("an item without a look", "item 160" in why(answer(w, mapOf(FigureRules.CHEST to 160))))
        w.item(161, m = 5, t = 901)
        assertTrue("a chest with a model of its own", "a model of its own" in why(answer(w, mapOf(FigureRules.CHEST to 161))))
        w.item(161, m = 5, m2 = 5)
        assertEquals("one that names no texture for it is a chest like any other", lines(figure(w, emptyMap())), lines(figure(w, mapOf(FigureRules.CHEST to 161))))
        w.item(162); w.put(FigureTable.DISPLAY_PAINT, 9, 0, 999, 162)
        assertTrue("a texture no table names", "texture" in why(answer(w, mapOf(FigureRules.CHEST to 162))))
        w.item(163, m = 164, t = 907, kind = 17, sheathe = 1, cls = 2); val g = World().also { it.item(163, m = 164, kind = 17, sheathe = 1, cls = 2); it.gear(164, 1640) }
        assertTrue("a weapon that wants a texture it has not", "texture of type 2" in why(answer(g, mapOf(FigureRules.MAIN to 163))))
        w.put(FigureTable.MODEL, 1640, 164); w.models.remove(500)
        val a = answer(w, mapOf(FigureRules.MAIN to 163)) as FigureRules.Refused
        assertEquals("all the missing models at once", listOf(1640, 500), a.missing.map { it.file })
        assertNull(FigureRules.sexOf(1)); assertEquals(0, FigureRules.sexOf(2)); assertEquals(1, FigureRules.sexOf(3))
    }

    // ---- the readers

    private fun ints(vararg v: Int): ByteArray = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putInt(it) } }.array()
    private fun shorts(vararg v: Int): ByteArray = ByteBuffer.allocate(v.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putShort(it.toShort()) } }.array()

    /** ids 5 and 6, a signed 16-bit field and a pair out of the palette; 7 copies 5, 8 copies a row that is not there; parents 50, 60 */
    private fun db2(layout: Int, locked: Boolean = false): ByteArray {
        val o = ByteArrayOutputStream()
        o.write("WDC5".toByteArray()); o.write(ByteArray(0x88 - 4))
        o.write(ints(2, 2, 3, 0, 0, layout, 5, 8, 0)); o.write(shorts(0, 0)); o.write(ints(2, 0, 0, 48, 0, 16, if (locked) 2 else 1))
        val at = 0xCC + 40 + 8 + 48 + 16 + if (locked) 40 + 12 else 0
        o.write(ints(0, 0, at, 2, 0, 0, 8, 12 + 16, 0, 2))
        if (locked) o.write(ints(7, 7, 0, 1, 0, 0, 4, 0, 0, 1))                      // one row and one copy behind a key
        o.write(shorts(16, 0, 24, 2)); o.write(shorts(0, 16)); o.write(ints(0, Db2.ST_SIGNED, 0, 0, 0)); o.write(shorts(16, 8)); o.write(ints(16, Db2.ST_INDEXED_ARRAY, 0, 0, 2))
        o.write(ints(10, 11, 20, -21))
        if (locked) o.write(ints(2, 90, 91))                                          // the row's id and the copy's
        o.write(shorts(-3)); o.write(1); o.write(shorts(4)); o.write(0)
        o.write(ints(5, 6)); o.write(ints(7, 5, 8, 99)); o.write(ints(2, 5, 6, 50, 0, 60, 1))
        return o.toByteArray()
    }

    @Test fun columnsWithCopiesArraysAndParents() {
        val c = Db2(db2(1)).columns(intArrayOf(0, Db2.item(1, 1)), parents = true)
        assertEquals(listOf(5, 6, 7), c.ids.toList())
        assertEquals(listOf(-3, 4, -3), c.cols[0].toList()); assertEquals(listOf(-21, 11, -21), c.cols[1].toList())
        assertEquals(listOf(50, 60, 50), c.parents!!.toList())
        val r = FigureRows(c)
        assertEquals(2, r.row(7)); assertEquals(-1, r.row(9)); assertEquals(listOf(0, 2), r.where(0, -3).toList()); assertEquals(listOf(1), r.where(2, 60).toList())
        assertEquals("a locked section with a copy is skipped, not an error", listOf(5, 6, 7), Db2(db2(1, locked = true)).columns(intArrayOf(0)).ids.toList())
        assertTrue("cut short is refused, never zeros", db2(1).let { t -> runCatching { Db2(t.copyOf(t.size - 1)).columns(intArrayOf(0)) } }.isFailure)
        assertTrue("no such element", runCatching { Db2(db2(1)).columns(intArrayOf(Db2.item(1, 2))) }.isFailure)
    }

    @Test fun aNewLayoutIsRefusedByName() {
        val t = FigureTables({ db2(0x1234) }, { null })
        val e = runCatching { t.table(FigureTable.RACE) }.exceptionOrNull()
        assertTrue("$e", e is FigureRefused && "RACE" in e.message!! && "new layout (00001234)" in e.message!!)
        assertTrue(runCatching { FigureTables({ null }, { null }).table(FigureTable.RACE) }.exceptionOrNull() is FigureRefused)
        assertTrue(runCatching { FigureTables({ ByteArray(300) }, { null }).table(FigureTable.RACE) }.exceptionOrNull() is FigureRefused)
        assertTrue("the rules answer it, they do not throw", FigureRules.dress(FigureRules.Look(1, 0, 1, emptyMap()), t) is FigureRules.Refused)
    }

    @Test fun aModelsPiecesAndTheirTextures() {
        val head = ByteArray(0xA0).also { "MD20".toByteArray().copyInto(it); ints(2, 0xA0).copyInto(it, 0x50); ints(2, 0xC0).copyInto(it, 0x80) }
        val md = head + ints(1, 0, 0, 0) + ints(0, 0, 0, 0) + shorts(1, 0)
        fun block(t: String, d: ByteArray) = t.toByteArray() + ints(d.size) + d
        val m2 = block("MD21", md) + block("SFID", ints(77, 78)) + block("TXID", ints(0, 4242))
        val skin = ByteArray(48).also { "SKIN".toByteArray().copyInto(it); ints(2, 48).copyInto(it, 28); ints(1, 48 + 96).copyInto(it, 36) } +
            shorts(401, *IntArray(23)) + shorts(1302, *IntArray(23)) + shorts(0, 0, 1, 0, 0, 0, 0, 2, 0, 0, 0, 0)
        assertEquals(77, FigureModel.skinOf(m2))
        val m = FigureModel.of(m2, skin)!!
        assertEquals(setOf(401, 1302), m.geosets)
        val p = m.shown { it == 1302 }.single()
        assertEquals(listOf(0, 1), p.types.toList()); assertEquals(listOf(4242, 0), p.files.toList())
        for (n in intArrayOf(0, 7, 60, 150, m2.size - 1)) assertNull("cut at $n", FigureModel.of(m2.copyOf(n), skin)?.takeIf { n < 170 })
        assertNull(FigureModel.of(m2, skin.copyOf(150)))
    }

    // ---- against the PC trial

    @Test fun theTrialsTwentyFigures() {
        val dir = System.getenv("WC_FIGURE_TABLES")?.let { File(it) }
        assumeTrue("no folder of the game's tables named", dir != null)
        val fixture = listOf(File("src/test/resources/figure-fixtures/trial20.txt"), File("dsforever/src/test/resources/figure-fixtures/trial20.txt")).first { it.isFile }
        assertEquals(20, compare(dir!!, fixture))
        System.getenv("WC_FIGURE_MORE")?.let { println("more figures equal: ${compare(dir, File(it))}") }          // outfits kept on the PC only
    }

    private fun compare(dir: File, fixture: File): Int {
        val src = FigureTables({ File(dir, "$it.db2").takeIf(File::isFile)?.readBytes() }, { File(dir, "files/$it").takeIf(File::isFile)?.readBytes() })
        val bad = ArrayList<String>()
        val all = fixture.readText().split("== ").drop(1)
        for (block in all) {
            val l = block.trim().lines()
            fun of(k: String) = l.first { it.startsWith("$k ") || it == k }.drop(k.length).trim()
            val (race, sex, cls) = of("in").split(' ').map { it.toInt() }
            val worn = of("worn").split(' ').filter { it.isNotEmpty() }.associate { q -> q.split(':').let { it[0].toInt() to FigureRules.Worn(it[1].toInt()) } }
            val given = of("given").split(',').filter { it.isNotEmpty() }.map { it.toInt() }
            val want = listOf("figure 1") + l.dropWhile { !it.startsWith("body ") }.filter { !it.startsWith("!") }
            when (val a = FigureRules.dress(FigureRules.Look(race, sex, cls, worn, choices = given), src)) {
                is FigureRules.Refused -> if ("! refused" !in l) bad += "${l[0]}: refused: ${a.why} ${a.missing.take(3)}"
                is FigureRules.Figure -> {
                    val got = lines(a)
                    if ("! refused" in l) bad += "${l[0]}: drawn, though the trial lacked a file"
                    if (a.choices.joinToString(",") != of("choices")) bad += "${l[0]}: choices ${a.choices} not ${of("choices")}"
                    if (got != want) bad += "${l[0]}: only here ${got - want.toSet()}; only in the trial ${want - got.toSet()}; ${a.notes}"
                    if (a.leftOut.isNotEmpty() != l.any { "helm not drawable" in it }) bad += "${l[0]}: left out ${a.leftOut}"
                }
            }
        }
        assertTrue("${bad.size} of ${all.size} differ:\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
        return all.size
    }
}
