package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
        assertEquals("the game says hidden for a helm that shows: what is worn is drawn", FigureOutfit.of(who(), eq), FigureOutfit.of(who(helm = false, cloak = false), eq))
        for (w in listOf(null, who(sex = null), who(sex = 1), who(race = null))) assertNull("not enough told", FigureOutfit.of(w, eq))
        assertNull(FigureOutfit.of(who(), null))
        assertEquals("saved and read the same", o, FigureOutfit.of(o.json()))
        // the left shoulder's own look: carried, saved, another picture; on the shoulders only
        val s = worn(Triple(3, 30, 31), Triple(5, 50, 51)); val both = FigureOutfit.of(who(), s)!!
        s.getJSONArray("slots").getJSONObject(0).put("look2", 32); val two = FigureOutfit.of(who(), s)!!
        assertNull(both.left); assertEquals(32, two.left); assertEquals(two, FigureOutfit.of(two.json()))
        assertEquals(listOf(32, null), two.look(emptyList()).worn.let { listOf(it.getValue(3).left, it.getValue(5).left) })
        assertNotEquals(FigureStore.key("b", both, emptyList()), FigureStore.key("b", two, emptyList()))
        assertNotEquals(FigureStore.key("b", two, emptyList()), FigureStore.key("b", two.copy(left = 33), emptyList()))
        s.getJSONArray("slots").getJSONObject(1).put("look2", 32); s.getJSONArray("slots").remove(0)
        assertNull(FigureOutfit.of(who(), s)!!.left)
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
        // "no other look" is an answer: that piece is not waited for
        val zero = FigureOutfit.of(who(), worn(Triple(5, 50, 51), Triple(7, 70, 0)))!!; val silent = FigureOutfit.of(who(), worn(Triple(5, 50, 51), Triple(7, 70, null)))!!
        assertEquals("the same picture either way", silent, zero); assertEquals(FigureStore.key("b", silent, emptyList()), FigureStore.key("b", zero, emptyList()))
        FigureWish().let { x -> assertNull(x.step("A", silent, false, 0)); assertNull(x.step("A", silent, false, 5_000)); assertEquals("told by now", zero, x.step("A", zero, false, 5_100)) }
        FigureWish().let { x -> x.step("A", zero, false, 0); assertTrue("a second or so", x.waitMs(0, false)!! in 1_000..1_500) }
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

    @Test fun anotherCharactersPictureOutlivesManyOutfits() {
        val s = store(); s.wish("Alt", a); s.made(s.due("1").single(), ::picture)
        for (i in 0 until FigureStore.PICTURES + 5) { now += 60_000; s.wish("Main", outfit(5 to (100 to 2000 + i))); s.made(s.due("1").single(), ::picture) }
        assertNotNull(s.view("Alt", "1").file); assertFalse(s.view("Alt", "1").old); assertNotNull(s.view("Main", "1").file)
        assertEquals(FigureStore.PICTURES, dir.listFiles()!!.count { it.name.endsWith(".webp") })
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

    /** Android's kill or an app update in the middle of a drawing leaves the same mark as a crash */
    @Test fun aCrashIsHeldAgainstAPictureForADay() {
        val s = store(); s.wish("A", a); val k = s.due("1").single().key; val hour = 3_600_000L
        s.begin(k); now += hour; s.begin(k); assertTrue(s.due("1").isEmpty())
        now += 23 * hour; assertTrue("not a day since the last", store().due("1").isEmpty())
        now += hour; assertEquals(1, store().due("1").size)
        // from the start again, and what lapsed goes from the file
        val t = store(); t.begin("other"); assertFalse(k in File(dir, "state.json").readText()); t.begin(k); assertEquals(1, t.due("1").size)
        t.begin(k); assertTrue(t.due("1").isEmpty())
        // the heads the same
        t.wish("B", b); t.made(t.due("1").single(), ::picture); val h = t.headsDue("1").single().key; t.begin(h); t.begin(h); assertTrue(t.headsDue("1").isEmpty())
        now += 25 * hour; assertEquals(h, t.headsDue("1").single().key)
    }

    @Test fun theAppsOwnCloseIsNoCrash() {
        val s = store(); s.wish("A", a); val k = s.due("1").single().key
        FigureStep.resetForTest()
        try {
            repeat(3) { assertTrue(FigureStep.begin(s, k)); FigureStep.appExit(); FigureStep.resetForTest() }
            assertEquals(1, store().due("1").size); assertFalse(k in File(dir, "state.json").readText())
            FigureStep.appExit(); assertFalse("nothing is begun while the app closes", FigureStep.begin(s, k)); assertFalse(k in File(dir, "state.json").readText())
        } finally { FigureStep.resetForTest() }
    }

    @Test fun theGameFilesAreOpenedOnceTheBuilderAndTheMemoryAllow() {
        var naps = 0; var held = 5; var free = 9
        fun ask(busy: () -> Boolean = { false }) = FigureStep.waitToOpen({ held > 0 }, { held <= 0 && free <= 0 }, busy) { naps++; if (held > 0) held-- else free-- }
        assertNull(ask()); assertEquals("first the builder's copy, then the memory", 14, naps)
        naps = 0; held = 1000; assertTrue(ask()!!.contains("indoor maps")); assertTrue("$naps", naps in 60..90)
        naps = 0; held = 0; free = 1000; assertEquals("low memory", ask()); assertTrue("$naps", naps in 80..100)
        naps = 0; held = 1000; ask { true }; assertEquals("the game's files are being written: at once", 0, naps)
        // opening costs up to 630 MB: with less than this an open could only be for nothing
        assertTrue(FigureMaker.START_MB - 630 >= FigureMaker.OPEN_MB)
    }

    /** Done in the picker with nothing changed: the same face, so the same picture and the same heads */
    @Test fun theDefaultsKeptOnPurposeAreTheSamePicture() {
        val s = store(); val me = "Sample-Realm"; s.wish(me, a)
        val j = s.due("1").single()                                          // keyed before anybody knows the options
        s.options(a, listOf(FigureRules.Option(31, listOf(1, 2, 3), 2), FigureRules.Option(32, listOf(9), 9)))
        s.made(j, ::picture); s.headsMade(s.headsDue("1").single(), listOf(1, 2), ::picture)
        fun same() = s.view(me, "1").let { !it.old && it.key == j.key } && s.due("1").isEmpty() && s.headsDue("1").isEmpty()
        assertTrue(same()); s.choose(me, listOf(2, 9)); assertTrue("Done", same()); assertFalse(s.view(me, "1").unchosen)
        s.choose(me, listOf(77, 9)); assertTrue("not allowed any more: drawn as the default", same())
        s.choose(me, listOf(3, 9)); assertTrue(s.view(me, "1").old); assertEquals(listOf(3, 9), s.due("1").single().choices)
        s.made(s.due("1").single(), ::picture); assertEquals(1, s.headsDue("1").size)
        s.choose(me, emptyList()); assertTrue("Reset", s.view(me, "1").let { it.key == j.key && it.unchosen })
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
        s.options(a, listOf(FigureRules.Option(31, listOf(41), 41), FigureRules.Option(32, listOf(51, 55), 55, listOf(1, 0, -2, 7), "Hair", listOf("", "Long"))))
        val o = store().options(4, 1, 11)
        assertEquals(listOf(31, 32), o.map { it.id }); assertEquals(listOf(51, 55), o[1].choices); assertEquals(55, o[1].default)
        assertEquals(listOf(1, 0, -2, 7), o[1].colours); assertEquals("Hair", o[1].name); assertEquals(listOf("", "Long"), o[1].names)
        assertTrue(s.options(4, 0, 11).isEmpty())
    }

    @Test fun theHeadsFollowTheFigure() {
        val s = store(); val me = "Sample-Realm"; s.wish(me, a)
        assertTrue("no figure, no door, no heads", s.headsDue("1").isEmpty())
        s.made(s.due("1").single(), ::picture)
        val j = s.headsDue("1").single(); assertTrue("without the gear", j.outfit.worn.isEmpty()); assertNull(s.heads(me))
        s.headsMade(j, listOf(5, 6), ::picture)
        assertTrue(s.headsDue("1").isEmpty()); assertTrue(store().headsDue("1").isEmpty()); assertEquals(listOf(5, 6), store().heads(me)!!.second)
        // other gear asks for no new ones; another face does, and the old ones serve until then
        s.wish(me, b); s.made(s.due("1").single(), ::picture); assertTrue(s.headsDue("1").isEmpty())
        s.choose(me, listOf(6)); s.made(s.due("1").single(), ::picture)
        val k = s.headsDue("1").single(); assertEquals(listOf(6), k.choices); assertEquals(listOf(5, 6), s.heads(me)!!.second)
        s.headsMade(k, listOf(5, 6, 7), ::picture); assertEquals("only the used sheet stays", 1, dir.list()!!.count { ".heads" in it })
        // a second character of the same race and sex sees them at once; one of another race does not
        s.wish("Two-Realm", a); assertEquals(listOf(5, 6, 7), s.heads("Two-Realm")!!.second)
        s.wish("Two-Realm", a.copy(race = 5)); assertNull(s.heads("Two-Realm"))
        // nothing to show, or it took the app down: not asked at every close
        s.wish("Two-Realm", a.copy(race = 5)); s.made(s.due("1").single(), ::picture)
        s.headsMade(s.headsDue("1").single(), emptyList()) { throw AssertionError("written") }; assertTrue(s.headsDue("1").isEmpty())
        s.choose(me, listOf(7)); s.made(s.due("1").single(), ::picture); val c = s.headsDue("1").single().key; s.begin(c); s.begin(c); assertTrue(s.headsDue("1").isEmpty())
        assertFalse("no name on the disk", dir.walk().filter { it.isFile }.any { "Sample" in it.readText() })
    }

    @Test fun whatThePickerShowsOfAChoice() {
        val faces = FigureRules.Option(1, listOf(11, 12), 11, listOf(0, 0, 0, 0)); val skins = FigureRules.Option(2, listOf(21, 22), 21, listOf(0x102030, 0, -1, 5))
        assertTrue(FigureFace.pictured(faces)); assertFalse("colours tell them apart", FigureFace.pictured(skins))
        assertTrue("two of one colour", FigureFace.pictured(FigureRules.Option(3, listOf(1, 2), 1, listOf(7, 0, 7, 0))))
        assertFalse("nothing to choose", FigureFace.pictured(FigureRules.Option(3, listOf(1), 1, listOf(0, 0))))
        assertEquals(0xFF102030.toInt() to 0xFF102030.toInt(), FigureFace.colour(skins, 0)); assertEquals(-1 to 0xFF000005.toInt(), FigureFace.colour(skins, 1)); assertNull(FigureFace.colour(faces, 0))
        assertEquals("not allowed any more: the default", listOf(12, 21), FigureFace.full(listOf(faces, skins), listOf(99, 12)))
        val n = FigureFace.PX * FigureFace.PX
        val sh = FigureFace.sheet((1..9).associateWith { v -> IntArray(n) { v } })
        assertEquals(2 * FigureFace.PX, sh.h); assertEquals(1, sh.argb[0]); assertEquals(2, sh.argb[FigureFace.PX]); assertEquals(9, sh.argb[FigureFace.PX * sh.w]); assertEquals(0, sh.argb.last())
        val x = IntArray(n); assertFalse(FigureFace.differ(x, x.clone().also { it[3] = -1 })); assertTrue(FigureFace.differ(x, x.clone().also { it.fill(-1, 0, 200) }))
        assertEquals("no tables: numbers", listOf("", ""), FigureFace.named(listOf(faces)) { null }[0].names)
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

    /** the rules call a texture a model names itself "only its shine"; the drawing knows when it was the piece's main one */
    @Test fun aMainTextureOfTheModelsOwnIsAskedFor() {
        val w = FigureRulesTest.World(); w.item(131, m = 130, t = 905, kind = 13, sheathe = 3, cls = 2); w.gear(130, 1300); w.paint(905)
        w.models[1300] = FigureModel(1301, listOf(FigureModel.Piece(0, intArrayOf(0, 0), intArrayOf(7000, 7003))), setOf(0))
        val armed = bare.copy(worn = mapOf(16 to (131 to null)))
        val r = maker(Pen("plain geoset 0 of a part: no texture file 7003\nskipped geoset 0 of a part: no texture file 7000", listOf(-7000, -7003)),
            here = { it != 7000 && it != 7003 }, w = w).make(armed, emptyList()) as FigureMaker.No
        assertEquals("the main one, not the shine", listOf(FigureNeed(7000, FigureKind.TEXTURE)), r.missing); assertTrue(r.again)
        val n = maker(Pen("skipped geoset 0 of a part: no texture type 5"), w = w).make(armed, emptyList()) as FigureMaker.No
        assertTrue("nothing a download could bring", n.missing.isEmpty() && !n.again)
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
        // issue 774: an undead man's face shape (600 here) is in no build of the game. With the helm still to be downloaded it was asked for
        // too, the servers did not know it, and nothing came ("some art is not to be had yet. tries again", for good)
        assertEquals("the helm alone, never the face shape", listOf(710),
            (maker(Pen(), here = { it != 710 && it != 600 }, w = w).make(helm, emptyList()) as FigureMaker.No).missing.map { it.file })
        assertTrue("the helm here: drawn without the shape", maker(Pen(), here = { it != 600 }, w = w).make(helm, emptyList()) is FigureMaker.Made)
        w.item(2, m = 799); val n = maker(Pen(), w = w).make(bare.copy(worn = mapOf(1 to (2 to null))), emptyList()) as FigureMaker.No
        assertTrue(n.missing.isEmpty()); assertFalse(n.again)
    }

    @Test fun aTableThatIsNotHereIsNoNoForGood() {
        fun no(table: (Int) -> ByteArray?) = FigureMaker(table, { null }, Pen(), { 2000 }, {}).make(bare, emptyList()) as FigureMaker.No
        no { null }.let { r -> assertTrue("a game update, a cleared cache", r.again)
            assertEquals("named, all at once, so they can be brought", FigureTable.entries.map { FigureNeed(it.file, FigureKind.TABLE) }, r.missing) }
        no { ByteArray(64) }.let { assertFalse("a table this version cannot read", it.again); assertTrue(it.missing.isEmpty()) }
    }

    @Test fun theSmallHeads() {
        val o = listOf(FigureRules.Option(31, listOf(41), 41, listOf(0, 0)), FigureRules.Option(32, listOf(51, 55, 56), 55, List(6) { 0 }))
        fun pen(gives: (Int) -> IntArray?) = object : FigureMaker.Native {
            val descs = ArrayList<String>()
            override fun slim(m2: ByteArray) = byteArrayOf(9)
            override fun needs(desc: String, blobs: Array<ByteArray>) = IntArray(0)
            override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray? { descs += desc; assertEquals(FigureFace.PX, w); return gives(descs.size) }
            override fun lastError() = "stopped"
        }
        val n = FigureFace.PX * FigureFace.PX
        fun of(p: FigureMaker.Native, here: (Int) -> Boolean = { true }, check: () -> Unit = {}): FigureMaker {
            val w = FigureRulesTest.World()
            return FigureMaker({ null }, { if (here(it)) ByteArray(4) else null }, p, { 2000 }, check, { Blp.Image(1, 1, intArrayOf(0)) }) { _, file -> object : FigureSource {
                override fun table(t: FigureTable) = w.table(t)
                override fun model(f: Int): FigureModel { file(f) ?: throw FigureNotHere(FigureNeed(f, FigureKind.MODEL)); return w.model(f) } } }
        }
        val p = pen { i -> IntArray(n) { i } }
        assertNull("no head shows a difference: names", of(p).heads(bare, emptyList(), o))
        assertTrue(p.descs.all { Regex("\nhead [0-9.]+\n$").containsMatchIn(it) }); assertEquals("the look itself (near and far), then two others", 4, p.descs.size)
        val q = pen { i -> IntArray(n) { if (i > 2) -1 else 0 } }
        assertEquals(listOf(51, 55, 56), of(q).heads(bare, emptyList(), o)!!.choices)
        assertEquals("one whose model is not here is left out", listOf(51, 55), of(pen { i -> IntArray(n) { if (i > 2) -1 else 0 } }, here = { it != 650 }).heads(bare, emptyList(), o)!!.choices)
        // asked to let go: the run's own reason, never "there are none"
        var stop = false
        try { of(pen { stop = true; null }, check = { if (stop) throw Stop() }).heads(bare, emptyList(), o); throw AssertionError("went on") } catch (_: Stop) { }
        try { FigureMaker({ null }, { null }, q, { 2000 }, {}).heads(bare, emptyList(), o); throw AssertionError("none for good") } catch (_: FigureMaker.NoTable) { }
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
        for (said in listOf("out of memory", "std::bad_alloc")) {
            (maker(Pen(said, gives = null)).make(bare, emptyList()) as FigureMaker.No).let { assertTrue("$said: another day", it.again); assertFalse(it.later) }
            val asks = object : FigureMaker.Native {
                override fun slim(m2: ByteArray) = m2
                override fun needs(desc: String, blobs: Array<ByteArray>): IntArray? = null
                override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray? = null
                override fun lastError() = said
            }
            val w = FigureRulesTest.World()
            fun of() = FigureMaker({ null }, { ByteArray(4) }, asks, { 2000 }, {}, { Blp.Image(1, 1, intArrayOf(0)) }) { _, _ -> w }
            assertTrue((of().make(bare, emptyList()) as FigureMaker.No).again)
            try { of().heads(bare, emptyList(), listOf(FigureRules.Option(31, listOf(41, 42), 41, listOf(0, 0)))); throw AssertionError("no heads for good") } catch (_: FigureMaker.Low) { }
        }
    }

    /** the owner saw the emblem and no reason: every state has one */
    @Test fun whyThereIsNoPicture() {
        val s = store(); val need = listOf(FigureNeed(7, FigureKind.TEXTURE), FigureNeed(8, FigureKind.MODEL))
        fun why(since: Long = 1) = s.why("A", "1", since)
        assertEquals(FigureSays.Code.GAME, why().code)
        s.wish("A", a); assertEquals(FigureSays.Code.NOTED, why().code)
        // Play took the turn: said, also after a restart, until another outfit is noted
        now++; s.ran(FigureSays.Code.PLAY, "Play came first"); assertEquals(FigureSays.Code.PLAY, why().code)
        assertEquals(FigureSays.Code.PLAY, store().why("A", "1", 1).code)
        now++; s.wish("A", b); assertEquals(FigureSays.Code.NOTED, why().code)
        now++; s.wish("A", a)
        s.failed(s.due("1").single(), "2 files", need, again = true)
        assertEquals(FigureSays.Why(FigureSays.Code.UNHAD, 2), why())
        assertEquals("switched on since: its turn comes", FigureSays.Code.NOTED, run { now++; why(now) }.code)
        val on = now; now++
        s.failed(s.due("1", on).single(), "2 files", need, again = true, wifi = true); assertEquals(FigureSays.Code.WIFI, why(on).code)
        s.failed(FigureStore.Job("x", FigureStore.key("1", a, emptyList()), a, emptyList()), "2 files", need, again = true, lost = true); assertEquals(FigureSays.Code.SERVERS, why(on).code)
        s.failed(FigureStore.Job("x", FigureStore.key("1", a, emptyList()), a, emptyList()), "item 9 has no look in the game's tables", emptyList(), again = false)
        assertEquals(FigureSays.Why(FigureSays.Code.CANNOT, piece = "item 9 has no look in the game's tables"), why())
        // nobody is known yet, at the start screen: the outfit noted last speaks
        assertEquals(FigureSays.Code.CANNOT, s.whyLast("1", 1).code); assertEquals(FigureSays.Code.GAME, FigureStore(File(dir, "none")).whyLast("1", 1).code)
        s.wish("A", b); s.made(s.due("1").single(), ::picture); assertEquals(FigureSays.Code.FINE, why().code)
    }

    /** Play waits for one picture twice at most, over restarts too */
    @Test fun playWaitsTwiceForAPicture() {
        assertTrue(store().grace("k")); assertTrue(store().grace("k")); assertFalse(store().grace("k")); assertTrue("another picture", store().grace("other"))
        assertTrue(ArtHarvest.graceOn(time = true, alive = true, resting = false, settled = false))
        assertFalse("20 seconds", ArtHarvest.graceOn(false, true, false, false)); assertFalse("the run ended", ArtHarvest.graceOn(true, false, false, false))
        assertFalse("it gave up", ArtHarvest.graceOn(true, true, true, false)); assertFalse("made", ArtHarvest.graceOn(true, true, false, true))
        val src = listOf("../companion", "companion").map { File(it, "app/src/main/java/com/jrees/wowcompanion/ArtHarvest.kt") }.first { it.isFile }.readText()
        assertTrue("once the pictures' turn is over the worker builds maps: no wait for those", "if (!Settings.characterPicture || !figureTurn ||" in src && "figureTurn && worker?.isAlive == true" in src)
        assertTrue("a file list that is gone comes back, on Wi-Fi", "GameFiles.openLocal(ctx) ?: openFetching(ctx)" in src && "Code.LIST || !FigureNet.wifi(ctx)) return null" in src)
        val s = store(); s.wish("A", a); val j = s.due("1").single(); assertFalse(s.settled(j.key, now))
        // it failed before and is tried again (Wi-Fi came): that old failure must not end the wait at once
        s.failed(j, "2 files", listOf(FigureNeed(7, FigureKind.TEXTURE)), again = true); now += 5; assertFalse(s.settled(j.key, now))
        now++; s.failed(j, "2 files", listOf(FigureNeed(7, FigureKind.TEXTURE)), again = true); assertTrue(s.settled(j.key, now - 1))
        s.made(j, ::picture); assertTrue(s.settled(j.key, now + 9))
    }

    @Test fun theReportTellsWhenAndWhyButNotWho() {
        val s = store(); assertEquals("Last outfit noted: none", s.report("1", 1) { "T" }.first())
        s.wish("Sample-Realm", a); s.ran(FigureSays.Code.PLAY, "Play came first")
        s.failed(s.due("1").single(), "2 files", listOf(FigureNeed(7, FigureKind.TABLE)), again = true)
        val t = s.report("1", 1) { "T" }.joinToString("\n")
        for (x in listOf("2 pieces, 1 looks told", "none (unhad)", "try 1: 2 files; 1 files missing: 7 table", "Last run: T: Play came first")) assertTrue("$x in $t", x in t)
        assertFalse("Sample" in t || "Realm" in t)
    }
}
