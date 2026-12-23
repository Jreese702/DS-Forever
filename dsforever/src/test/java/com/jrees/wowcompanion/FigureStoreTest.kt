package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

/** THE CHARACTER PICTURE'S PLUMBING without a device: the wish, the keys, the store, the gates and the order one picture is made in. */
class FigureStoreTest {
    private val dir: File = Files.createTempDirectory("figure").toFile()
    private var now = 1_000_000_000L
    private fun store() = FigureStore(dir) { now }
    @After fun clean() { dir.deleteRecursively() }

    private fun outfit(vararg worn: Pair<Int, Pair<Int, Int?>>, race: Int = 4, sex: Int = 1) = FigureOutfit(race, sex, 11, mapOf(*worn))
    private val a = outfit(5 to (100 to 1000), 16 to (200 to null))
    private val b = outfit(5 to (101 to 1001))
    private fun picture(f: File) = f.writeText("picture")

    // ---------------------------------------------------------------- the outfit

    private fun who(sex: Int? = 3, race: Int? = 4, helm: Boolean? = null, cloak: Boolean? = null) =
        CharWho("Sample", "", 34, "", "Druid", "DRUID", "Night Elf", "", "", race, sex, helm, cloak)
    private fun worn(vararg s: Triple<Int, Int, Int?>) = JSONObject().put("slots", JSONArray().also { l -> s.forEach { (slot, id, look) ->
        l.put(JSONObject().put("slot", slot).put("id", id).also { if (look != null) it.put("look", look) }) } }.put(JSONObject().put("slot", 7)))

    @Test fun outfitFromTheTwoDocuments() {
        val eq = worn(Triple(1, 10, 11), Triple(5, 50, null), Triple(15, 60, 61), Triple(11, 70, null))
        val o = FigureOutfit.of(who(), eq)!!
        assertEquals("rings are not on a figure, an empty slot neither", setOf(1, 5, 15), o.worn.keys)
        assertEquals(10 to 11, o.worn[1]); assertEquals("no answer: the item's own look later", 50 to null, o.worn[5])
        assertEquals("woman", 1, o.sex); assertEquals("a druid", 11, o.cls)
        assertEquals("hidden pieces are left out", setOf(5), FigureOutfit.of(who(helm = false, cloak = false), eq)!!.worn.keys)
        for (w in listOf(null, who(sex = null), who(sex = 1), who(race = null))) assertNull("not enough told", FigureOutfit.of(w, eq))
        assertNull(FigureOutfit.of(who(), null))
        assertEquals("saved and read the same", o, FigureOutfit.of(o.json()))
    }

    @Test fun theWishWaitsForTheLooksAndTheFight() {
        val all = outfit(5 to (100 to 1000)); val part = outfit(5 to (100 to 1000), 7 to (300 to null))
        val w = FigureWish()
        assertNull(w.step("A", all, false, 0))
        assertEquals(FigureWish.SETTLE_MS, w.waitMs(0, false))
        assertEquals(all, w.step("A", all, false, FigureWish.SETTLE_MS))
        // a piece without a look: the add-on may still be asking
        assertNull(w.step("A", part, false, 10_000)); assertNull(w.step("A", part, false, 20_000))
        assertEquals(part, w.step("A", part, false, 10_000 + FigureWish.ASKING_MS))
        // put on in a fight: nothing is wished in it, and the asking starts after it
        assertNull(w.step("A", part, true, 100_000)); assertNull(w.waitMs(100_000, true)); assertNull(w.step("A", part, true, 200_000))
        assertNull("the fight just ended", w.step("A", part, false, 200_001))
        val told = outfit(5 to (100 to 1000), 7 to (300 to 3000))
        assertNull(w.step("A", told, false, 205_000))
        assertEquals("the answer came: the look, not the item", told, w.step("A", told, false, 208_000))
        assertNull("another character starts over", w.step("B", told, false, 208_001))
        assertNull(w.step(null, null, false, 300_000)); assertNull(w.waitMs(300_000, false))
    }

    // ---------------------------------------------------------------- keys and pictures

    @Test fun aKeyIsEverythingThePictureShows() {
        val k = FigureStore.key("build1", a, listOf(1, 2))
        assertEquals("the choices' order says nothing", k, FigureStore.key("build1", a, listOf(2, 1)))
        val others = listOf(FigureStore.key("build2", a, listOf(1, 2)), FigureStore.key("build1", a, listOf(1, 3)), FigureStore.key("build1", a, emptyList()),
            FigureStore.key("build1", a.copy(race = 5), listOf(1, 2)), FigureStore.key("build1", a.copy(sex = 0), listOf(1, 2)), FigureStore.key("build1", b, listOf(1, 2)),
            FigureStore.key("build1", outfit(5 to (100 to 1000), 16 to (201 to null)), listOf(1, 2)))
        assertEquals(others.size + 1, (others + k).toSet().size)
        assertEquals("the same look on another item is the same picture", FigureStore.key("x", outfit(5 to (100 to 7)), emptyList()), FigureStore.key("x", outfit(5 to (999 to 7)), emptyList()))
        assertNotEquals("a weapon hangs where its item says", FigureStore.key("x", outfit(16 to (100 to 7)), emptyList()), FigureStore.key("x", outfit(16 to (999 to 7)), emptyList()))
    }

    @Test fun theRoomsPicture() {
        val s = store(); val me = "Sample-Realm"
        assertNull("nothing seen yet", s.view(me, "1").file); assertTrue(s.due("1").isEmpty())
        var told = 0; s.onChange { told++ }
        s.wish(me, a); s.wish(me, a)
        assertEquals("an outfit is written once", 1, told)
        assertNull("wished: the emblem", s.view(me, "1").file)
        val j = s.due("1").single()
        assertEquals(a, j.outfit)
        s.made(j, ::picture)
        s.view(me, "1").let { assertEquals(j.key, it.key); assertFalse(it.old); assertTrue(it.unchosen) }
        assertTrue(s.due("1").isEmpty())
        assertFalse("no name on the disk", dir.walk().filter { it.isFile }.any { "Sample" in it.name || "Sample" in it.readText() })
        // new gear: the picture before stays, and says so
        s.wish(me, b)
        s.view(me, "1").let { assertEquals(j.key, it.key); assertTrue(it.old) }
        // what cannot be drawn: the emblem
        s.failed(s.due("1").single(), "no", emptyList(), again = false)
        assertNull(s.view(me, "1").file); assertTrue(s.due("1").isEmpty())
        // back in the old gear: its picture at once, all of it after a restart too
        store().let { t -> t.wish(me, a); assertFalse(t.view(me, "1").old); assertEquals(j.key, t.view(me, "1").key); assertTrue(t.due("1").isEmpty()) }
        // a face, a new game build: another picture
        val t = store(); t.wish(me, a); t.choose(me, listOf(5, 6))
        assertEquals(listOf(5, 6), store().choices(me)); assertFalse(t.view(me, "1").unchosen); assertTrue(t.view(me, "1").old)
        assertEquals(listOf(5, 6), t.due("1").single().choices); assertEquals(1, t.due("2").size)
        // the same name with another race or sex is another person
        t.wish(me, a.copy(race = 5)); assertNull(t.view(me, "1").file)
    }

    @Test fun failuresAreNotTriedAtEveryClose() {
        val s = store(); s.wish("A", a); val hour = 3_600_000L
        val need = listOf(FigureNeed(7, FigureKind.TEXTURE), FigureNeed(8, FigureKind.MODEL))
        s.failed(s.due("1").single(), "2 files", need, again = true)
        assertTrue(s.due("1").isEmpty())
        now += hour; s.failed(s.due("1").single(), "2 files", need, again = true)
        now += hour; assertTrue("a day now", s.due("1").isEmpty())
        now += 24 * hour; assertEquals(1, s.due("1").size)
        for (i in 0 until 3) { s.failed(FigureStore.Job("x", s.due("1").first().key, a, emptyList()), "2 files", need, again = true); now += 200 * hour }
        assertTrue("given up", s.due("1").isEmpty())
        // downloads were switched on since: once more, then the waits are back
        assertEquals(1, s.due("1", since = now).size); assertTrue("a clock set back", s.due("1", since = now + 1).isEmpty())
        val on = now; now++; s.failed(s.due("1", on).single(), "2 files", need, again = true); assertTrue(s.due("1", on, wifi = true).isEmpty())
        // it only waits for a network: tried when there is one, as often as that takes, and nothing is counted
        for (i in 0..9) { s.failed(FigureStore.Job("x", FigureStore.key("1", a, emptyList()), a, emptyList()), "2 files", need, again = true, wifi = true); assertTrue(s.due("1", on).isEmpty()); assertEquals(1, s.due("1", on, wifi = true).size) }
        assertTrue("downloads off again", s.due("1").isEmpty())
        // a drawing that takes the app down twice is left alone; one that was only stopped is not
        s.wish("A", b); val k = s.due("1").single().key
        s.begin(k); s.end(k); s.begin(k); assertEquals(1, store().due("1").size)
        store().begin(k); assertTrue(store().due("1", now, wifi = true).isEmpty()); assertNull(store().view("A", "1").file)
    }

    @Test fun aFullDiskAndACutPicture() {
        val s = store(); s.wish("A", a); val j = s.due("1").single()
        // the picture does not fit: nothing of it stays, and the outfit is still to be drawn
        File(dir, "old.webp.part").writeText("left by a kill")
        try { s.made(j) { f -> f.writeText("half"); throw java.io.IOException("full") }; throw AssertionError("made") } catch (_: java.io.IOException) { }
        assertEquals(listOf("state.json"), dir.list()!!.toList())
        // not even the mark can be written: it does not count as a crash of the drawing
        File(dir, "state.json.part").mkdir()
        for (i in 0..3) try { s.begin(j.key); throw AssertionError("saved") } catch (_: java.io.IOException) { }
        File(dir, "state.json.part").delete()
        assertEquals(1, s.due("1").size)
        // a picture cut by a power loss goes and is made again
        s.made(j, ::picture); assertTrue(s.due("1").isEmpty())
        s.broken(j.key); assertNull(s.view("A", "1").file); assertEquals(j.key, s.due("1").single().key)
    }

    @Test fun onlyTheNewestStay() {
        val s = store()
        for (n in 1..30) { now += 5_000; val o = outfit(5 to (n to n)); s.wish("W${n % 3}", o); s.made(s.due("1").first { it.outfit == o }, ::picture) }
        assertEquals(FigureStore.PICTURES, dir.listFiles()!!.count { it.name.endsWith(".webp") })
        for (w in 0..2) assertFalse(s.view("W$w", "1").let { it.file == null || it.old })
        for (n in 1..40) { now += 1_000; s.wish("C$n", a.copy(race = n)) }
        assertNull("a character long gone", s.wish("C1")); assertEquals(a.copy(race = 40), s.wish("C40"))
        assertEquals("a few a run, the last seen first", FigureStore.PER_RUN, s.due("1").size); assertEquals(40, s.due("1").first().outfit.race)
    }

    @Test fun thePickersOptions() {
        val s = store(); assertTrue(s.options(4, 1, 11).isEmpty())
        s.options(a, listOf(FigureRules.Option(31, listOf(41), 41), FigureRules.Option(32, listOf(51, 55), 55)))
        val o = store().options(4, 1, 11)
        assertEquals(listOf(31, 32), o.map { it.id }); assertEquals(listOf(51, 55), o[1].choices); assertEquals(55, o[1].default)
        assertTrue(s.options(4, 0, 11).isEmpty())
    }

    @Test fun offAsksNothing() {
        fun no(): Nothing = throw AssertionError("asked while off")
        assertFalse(FigureStep.dueNow(false, false, { no() }, { no() }))
        assertFalse(FigureStep.dueNow(true, true, { no() }, { no() }))
        assertFalse("no library: no look at the wishes", FigureStep.dueNow(true, false, { false }, { no() }))
        assertFalse(FigureStep.dueNow(true, false, { true }, { 0 })); assertTrue(FigureStep.dueNow(true, false, { true }, { 1 }))
    }

    // ---------------------------------------------------------------- one picture

    private class Pen(var notes: String = "", var asks: List<Int> = emptyList(), var gives: IntArray? = intArrayOf(1, 2, 3, 4)) : FigureMaker.Native {
        var desc = ""; var blobs = emptyList<ByteArray>(); var slimmed = 0
        override fun slim(m2: ByteArray) = byteArrayOf(9).also { slimmed++ }
        override fun needs(desc: String, blobs: Array<ByteArray>) = asks.toIntArray()
        override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray? { this.desc = desc; this.blobs = blobs.toList(); return gives }
        override fun lastError() = notes
    }
    private class Stop : InterruptedException("stop")

    private fun maker(pen: Pen, here: (Int) -> Boolean = { true }, free: () -> Long? = { 2000 }, check: () -> Unit = {}, w: FigureRulesTest.World = FigureRulesTest.World()) =
        FigureMaker({ null }, { if (!here(it)) null else ByteArray(if (it == 500) 5 shl 20 else 4) }, pen, free, check, { Blp.Image(1, 1, intArrayOf(0x80112233.toInt())) }) { _, file ->
            object : FigureSource {
                override fun table(t: FigureTable) = w.table(t)
                override fun model(file: Int): FigureModel { file(file) ?: throw FigureNotHere(FigureNeed(file, FigureKind.MODEL)); return w.model(file) }
                private fun file(n: Int) = file.invoke(n)
            }
        }
    private val bare = FigureOutfit(1, 0, 1, emptyMap())

    @Test fun aPictureFromStartToEnd() {
        val pen = Pen(); val said = ArrayList<Int>()
        val r = maker(pen).make(bare, listOf(41, 51)) { o -> said += o.map { it.id } } as FigureMaker.Made
        assertEquals(4, r.argb.size); assertEquals(listOf(31, 32), said)
        assertEquals("the body is cut down once", 1, pen.slimmed)
        val tex = pen.blobs.first { it.size == 16 }
        ByteBuffer.wrap(tex).order(ByteOrder.LITTLE_ENDIAN).let { b -> val h = ByteArray(4); b.get(h); assertEquals("RGBA", String(h)); assertEquals(1, b.int); assertEquals(1, b.int)
            assertEquals("R, G, B, A", listOf(0x11, 0x22, 0x33, 0x80), List(4) { b.get().toInt() and 0xFF }) }
        assertTrue(pen.desc.startsWith("figure 1\n"))
    }

    @Test fun filesTheModelsAskFor() {
        val pen = Pen(asks = listOf(-7001, 7002))
        maker(pen).make(bare, emptyList()) as FigureMaker.Made
        assertTrue(Regex("file 7001 #\\d+\nfile 7002 #\\d+\n$").containsMatchIn(pen.desc))
        // one that is not here costs a piece: no picture, and the file is named
        val r = maker(Pen("skipped part 1", listOf(-7001)), here = { it != 7001 }).make(bare, emptyList()) as FigureMaker.No
        assertEquals(listOf(FigureNeed(7001, FigureKind.TEXTURE)), r.missing); assertTrue(r.again)
        assertTrue("only its shine: a fine picture", maker(Pen("plain part 1", listOf(-7001)), here = { it != 7001 }).make(bare, emptyList()) is FigureMaker.Made)
    }

    @Test fun missingFilesAreNamedAndNothingIsHalfDressed() {
        val r = maker(Pen(), here = { it != 801 && it != 802 }).make(bare, emptyList()) as FigureMaker.No
        assertEquals(setOf(801, 802), r.missing.map { it.file }.toSet()); assertTrue(r.again); assertFalse(r.later)
        val b = maker(Pen(), here = { it != 500 }).make(bare, emptyList()) as FigureMaker.No
        assertEquals(listOf(FigureNeed(500, FigureKind.MODEL)), b.missing)
        // a helm that is only not here is named; one no race model exists for is a no for good
        val w = FigureRulesTest.World(); w.item(1, m = 700, t = 701); w.gear(700, 710); w.paint(701)
        val helm = bare.copy(worn = mapOf(1 to (1 to null)))
        assertEquals(listOf(710), (maker(Pen(), here = { it != 710 }, w = w).make(helm, emptyList()) as FigureMaker.No).missing.map { it.file })
        w.item(2, m = 799); val n = maker(Pen(), w = w).make(bare.copy(worn = mapOf(1 to (2 to null))), emptyList()) as FigureMaker.No
        assertTrue(n.missing.isEmpty()); assertFalse(n.again)
    }

    @Test fun aTableThatIsNotHereIsNoNoForGood() {
        fun no(table: (Int) -> ByteArray?) = FigureMaker(table, { null }, Pen(), { 2000 }, {}).make(bare, emptyList()) as FigureMaker.No
        assertTrue("the app's cache was cleared", no { null }.again)
        assertFalse("a table this version cannot read", no { ByteArray(64) }.again)
    }

    @Test fun lowMemoryAndStopsAreNotTheOutfitsFault() {
        assertTrue((maker(Pen(), free = { 200 }).make(bare, emptyList()) as FigureMaker.No).later)
        var n = 0
        val low = maker(Pen(), free = { if (++n > 3) 100 else 900 }).make(bare, emptyList()) as FigureMaker.No
        assertTrue("between two files too", low.later)
        n = 0
        try { maker(Pen(), check = { if (++n > 2) throw Stop() }).make(bare, emptyList()); throw AssertionError("went on") } catch (_: Stop) { }
        assertEquals("nothing is read after the stop", 3, n)
        assertTrue((maker(Pen("stopped", gives = null)).make(bare, emptyList()) as FigureMaker.No).later)
        (maker(Pen("bad mesh", gives = null)).make(bare, emptyList()) as FigureMaker.No).let { assertFalse(it.later); assertFalse(it.again); assertEquals("bad mesh", it.why) }
    }
}
