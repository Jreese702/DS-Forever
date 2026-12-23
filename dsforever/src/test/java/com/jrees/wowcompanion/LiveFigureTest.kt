package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest

/**
 * THE CHARACTER PICTURE WHILE THE GAME RUNS, with a made-up game: the kit made at the start screen ([FigureKit]) and the order of a picture
 * during play ([LiveRun]): when it may begin, what stops it, what is held against an outfit and what the room says meanwhile.
 */
class LiveFigureTest {
    private val dir: File = Files.createTempDirectory("figure-live").toFile()
    private val root = File(dir, "kits")
    private val store = FigureStore(File(dir, "store")) { env.at }
    private val env = Env()
    private val run = LiveRun(store, env)
    private val me = "Sample-Realm"
    @After fun clean() { dir.deleteRecursively() }

    // ---------------------------------------------------------------- the made-up game

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b)
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private fun chunk(tag: String, vararg v: Int) = ByteBuffer.allocate(8 + 4 * v.size).order(ByteOrder.LITTLE_ENDIAN).put(tag.toByteArray()).putInt(4 * v.size).also { b -> v.forEach { b.putInt(it) } }.array()
    private fun model(skin: Int, vararg textures: Int) = chunk("SFID", skin) + chunk("TXID", *textures)

    /** the world of [FigureRulesTest] with files behind it: body 500 (its skin 501), a chest piece 5 with texture 805, one more, 806 */
    private val world = FigureRulesTest.World().apply {
        item(5, t = 805); item(6, t = 806); listOf(801, 802, 803, 805, 806).forEach { paint(it) }
        put(FigureTable.DISPLAY_PAINT, 1, 0, 805, 5); put(FigureTable.DISPLAY_PAINT, 2, 0, 806, 6)
    }
    private val files = HashMap<Int, ByteArray>().apply {
        put(500, model(501)); put(501, "skin".toByteArray()); put(600, "bone".toByteArray()); put(650, model(651)); put(651, "skin2".toByteArray())
        listOf(801, 802, 803, 805, 806).forEach { put(it, "texture $it".toByteArray()) }
    }
    private fun keysOf(b: ByteArray) = FigureNet.Keys(hex(md5(b)), hex(md5(b + 1)))
    /** the rules' view: the tables from [world], a model only when both its files read; every table is asked for, as the real one does */
    private fun source(table: (Int) -> ByteArray?, file: (Int) -> ByteArray?) = object : FigureSource {
        override fun table(t: FigureTable): FigureRows { table(t.file) ?: throw FigureRefused("the game's table ${t.name} is not readable here"); return world.table(t) }
        override fun model(n: Int): FigureModel {
            val m = file(n) ?: throw FigureNotHere(FigureNeed(n, FigureKind.MODEL)); val s = FigureModel.skinOf(m)
            file(s) ?: throw FigureNotHere(FigureNeed(s, FigureKind.SKIN))
            return world.models.getValue(n)
        }
    }
    private var tableReads = 0
    private fun from(table: (Int) -> ByteArray? = { tableReads++; "table $it".toByteArray() }, file: (Int) -> ByteArray? = { files[it] }, slim: (ByteArray) -> ByteArray? = { it },
                     keys: (IntArray) -> ByteArray? = { ids -> ids.map { id -> files[id]?.let { f -> md5(f) + md5(f + 1) } ?: ByteArray(32) }.fold(ByteArray(0)) { a, b -> a + b } }) =
        FigureKit.From(table, file, keys, slim, ::source)
    private fun kit(build: String = "b", who: List<Pair<Int, Int>> = listOf(1 to 0), from: FigureKit.From = from(), check: () -> Unit = {}) = FigureKit.make(root, build, who, from, NOW, check)
    private fun due(who: List<Pair<Int, Int>> = listOf(1 to 0), at: Long = NOW) = FigureKit.due(root, "b", who, at)
    private val NOW = 5_000_000_000L

    private inner class Env : LiveRun.Env {
        override var on = true; override var able = true; override var game = true; override var world = true; override var loading = false
        override var calmMs = 100_000L; override var fight = false; override var warned = false; override var busy = false
        override var freeMb: Long? = 2_000; override var small = false; override var wifi = true
        var at = 1_000_000_000L
        val here = HashSet<String>(); val said = ArrayList<String>(); val fetched = ArrayList<List<Int>>(); var changes = 0; var asked = 0; var over = 0
        var answer: ((List<FigureNeed>) -> FigureNet.Answer)? = null
        /** what happens inside the drawing program; null = it draws */
        var drawing: (() -> String?)? = null
        override fun now() = at
        override fun build(): String? { asked++; return "b" }
        override fun kit(build: String) = FigureKit.of(root, build)
        override fun files() = CascLocal.Finder(File(dir, "no-game"))
        override fun native(stop: () -> Boolean): FigureMaker.Native? = object : FigureMaker.Native {
            var last = ""
            override fun slim(m2: ByteArray) = m2
            override fun needs(desc: String, blobs: Array<ByteArray>) = IntArray(0)
            override fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray? {
                last = drawing?.invoke() ?: if (stop()) "stopped" else ""
                return if (last.isEmpty()) IntArray(w * h) { blobs.size } else null
            }
            override fun lastError() = last
        }
        override fun kept(k: FigureNet.Keys) = this@LiveFigureTest.files.values.firstOrNull { keysOf(it) == k && k.content in here }
        override fun bring(key: String, need: List<FigureNeed>, known: (Int) -> FigureNet.Keys?, stop: () -> Boolean, checkpoint: () -> Unit): FigureNet.Answer {
            fetched += need.map { it.file }
            answer?.let { return it(need) }
            if (!wifi) return FigureNet.Waits
            need.forEach { here += known(it.file)!!.content }
            return FigureNet.Brought(need.size, 10)
        }
        override fun maker(table: (Int) -> ByteArray?, file: (Int) -> ByteArray?, native: FigureMaker.Native, free: () -> Long?, checkpoint: () -> Unit, goOnMb: Long) =
            FigureMaker(table, file, native, free, checkpoint, { Blp.Image(1, 1, intArrayOf(it.size)) }, goOnMb, ::source)
        override fun save(m: FigureMaker.Made, f: File) { f.writeText("picture of ${m.files} files") }
        override fun say(l: String) { said += l }
        override fun changed() { changes++ }
        override fun over() { over++ }
    }

    private fun outfit(item: Int = 5, look: Int? = null) = FigureOutfit(1, 0, 1, mapOf(5 to (item to look)))
    private fun wear(item: Int) { store.wish(me, outfit(item)); run.asked = true }
    private fun file(item: Int) = store.file(FigureStore.key("b", outfit(item), emptyList()))
    @Before fun begin() {
        // everything but the second chest piece is on the device
        files.forEach { (n, b) -> if (n != 806) env.here += keysOf(b).content }
        run.who = me
    }

    // ---------------------------------------------------------------- the kit

    @Test fun theKitHoldsWhatAPictureAsksFor() {
        assertFalse("nobody seen yet", FigureKit.due(root, "b", emptyList())); assertTrue(FigureKit.due(root, "b", listOf(1 to 0)))
        assertNull(FigureKit.of(root, "b"))
        kit()
        assertFalse(FigureKit.due(root, "b", listOf(1 to 0))); assertTrue("another body", FigureKit.due(root, "b", listOf(1 to 0, 1 to 1)))
        FigureKit.of(root, "b")!!.use { k ->
            assertTrue(k.has(1, 0)); assertFalse(k.has(1, 1))
            for (n in listOf(501, 600, 650, 651, 801, 805, 806)) assertEquals("file $n", keysOf(files.getValue(n)), k.keys(n))
            assertNull(k.keys(4)); assertNull(k.keys(999_999)); assertNull(k.keys(-1))
            assertTrue(files.getValue(500).contentEquals(k.body(500)!!)); assertNull(k.body(650))
            for (t in FigureTable.entries) assertEquals("table ${t.file}", String(k.table(t.file)!!))
            assertFalse(k.broken)
        }
        // one more character: its body only, no table read again
        val n = tableReads; kit(who = listOf(1 to 0, 1 to 1)); assertEquals(n, tableReads)
        FigureKit.of(root, "b")!!.use { assertTrue(it.has(1, 1)); assertNotNull(it.keys(806)) }
        // a game update: its own kit, and the older one goes
        assertTrue(FigureKit.due(root, "c", listOf(1 to 0))); assertNull(FigureKit.of(root, "c"))
        kit("c"); assertNull(FigureKit.of(root, "b")); assertEquals(1, root.list()!!.size)
    }

    @Test fun aStopKeepsWhatIsDone() {
        var left = 0
        for (stop in 1..200) {
            var n = 0
            try { kit { if (++n > stop) throw InterruptedException("Play") }; left = stop; break } catch (_: InterruptedException) { assertNull("never half a kit", FigureKit.of(root, "b")) }
        }
        assertTrue("done after some starts", left > 5)
        assertEquals("no table twice", FigureTable.entries.size, tableReads)
        FigureKit.of(root, "b")!!.use { assertEquals(keysOf(files.getValue(806)), it.keys(806)) }
        assertEquals(listOf(FigureKit.stamp("b")), root.list()!!.toList())
    }

    @Test fun aKitThatDoesNotReadIsMadeAnew() {
        kit(); val d = File(root, FigureKit.stamp("b"))
        // cut by a power loss: a table, found when it is asked for
        val t = File(d, "t${FigureTable.RACE.file}"); t.writeBytes(t.readBytes().copyOf(5))
        FigureKit.of(root, "b")!!.use { assertNull(it.table(FigureTable.RACE.file)); assertTrue(it.broken) }
        assertTrue(FigureKit.due(root, "b", listOf(1 to 0))); kit()
        FigureKit.of(root, "b")!!.use { assertNotNull(it.table(FigureTable.RACE.file)) }
        // the list itself
        val k = File(d, "keys"); k.writeBytes(k.readBytes().also { it[3] = 99 }); k.setLastModified(5_000)
        assertNull(FigureKit.of(root, "b")); assertTrue(FigureKit.due(root, "b", listOf(1 to 0)))
    }

    @Test fun aKitThatCannotBeMade() {
        try { kit(from = from(table = { null })); throw AssertionError() } catch (_: FigureMaker.NoTable) { }
        try { kit(from = from(keys = { null })); throw AssertionError() } catch (_: IllegalStateException) { }
        assertNull(FigureKit.of(root, "b"))
        // a body that is not here: the rest is made and nothing failed; it rests, and nobody else's waits for it. One that cannot be cut down is not asked again
        kit(from = from(file = { if (it == 500) null else files[it] }))
        FigureKit.of(root, "b")!!.use { assertFalse(it.has(1, 0)); assertNotNull(it.keys(806)) }
        assertFalse(due()); assertTrue("another character's", due(listOf(1 to 0, 1 to 1))); assertTrue("later", due(at = NOW + FigureKit.GONE_MS)); assertTrue("a clock set back", due(at = NOW - 1))
        kit(who = listOf(1 to 0, 1 to 1)); FigureKit.of(root, "b")!!.use { assertTrue(it.has(1, 1)); assertTrue("looked for along with it", it.has(1, 0)) }
        root.deleteRecursively()
        kit(from = from(slim = { null })); assertFalse(FigureKit.due(root, "b", listOf(1 to 0))); FigureKit.of(root, "b")!!.use { assertFalse(it.has(1, 0)) }
    }

    /** the kit is there and two new characters are to go in: wherever the run ends, a body counts as done only with its keys in the list */
    @Test fun aStopBetweenNewBodies() {
        val two = listOf(1 to 1, 1 to 0)
        fun sound() = FigureKit.of(root, "b")!!.use { k -> for ((r, s) in two) if (k.has(r, s)) assertNotNull("the skin of $r.$s", k.keys(501)) }
        kit(who = listOf(9 to 9)); assertTrue(due(two))
        try { kit(who = two) { if (root.walk().any { it.name == "who-1.1" }) throw InterruptedException("Play") }; throw AssertionError() } catch (_: InterruptedException) { }
        FigureKit.of(root, "b")!!.use { assertTrue(it.has(1, 1)); assertFalse(it.has(1, 0)) }; sound()
        // a kill before the piece is joined leaves no note, a full disk neither
        root.walk().filter { it.name.startsWith("who-1.") }.forEach { it.delete() }
        var asked = 0; try { kit(who = two, from = from(keys = { if (++asked == 1) throw IOException("full") else null })); throw AssertionError() } catch (_: IOException) { }
        assertTrue(due(two)); kit(who = two); assertFalse(due(two)); FigureKit.of(root, "b")!!.use { assertTrue(it.has(1, 0) && it.has(1, 1)) }; sound()
        assertTrue("no piece is left", root.walk().none { it.isFile && it.name[0] in "xm" })
    }

    /** cut by a power loss while the kit is being made: made again in the same run, no error of the disk */
    @Test fun aCutPieceIsMadeAgain() {
        for (cut in listOf("t${FigureTable.RACE.file}", "b500", "x500", "k0", "m0", "u0")) {
            root.deleteRecursively(); val part = File(root, FigureKit.stamp("b") + ".part")
            // up to the last question, when every piece is there
            try { kit { if (File(part, "u0").isFile) throw InterruptedException("Play") }; throw AssertionError() } catch (_: InterruptedException) { }
            File(part, cut).let { f -> f.writeBytes(f.readBytes().copyOf(3)) }
            kit(); FigureKit.of(root, "b")!!.use { k ->
                for (n in listOf(501, 651, 805)) assertEquals("$cut: file $n", keysOf(files.getValue(n)), k.keys(n))
                assertNotNull(k.table(FigureTable.RACE.file)); assertNotNull(k.body(500)); assertFalse(k.broken)
            }
        }
    }

    /** Play's wait is counted by what is to be made: a new character's body has its own, a body that rests has none */
    @Test fun everyWorkHasItsOwnWaits() {
        fun work(vararg w: Pair<Int, Int>) = FigureKit.work(root, "b", w.toList(), NOW)
        val first = work(1 to 0)!!; assertTrue(store.grace(first) && store.grace(first)); assertFalse(store.grace(work(1 to 0, 1 to 1)!!))
        kit(); assertNull(work(1 to 0))
        val body = work(1 to 0, 1 to 1)!!; assertTrue(store.grace(body) && store.grace(body)); assertFalse(store.grace(work(1 to 1, 1 to 0)!!))
        assertTrue("the next one", store.grace(work(1 to 1, 2 to 0)!!))
    }

    /** a weapon's model that was not here when the kit was made comes during play: the next start looks into it, and then it is drawn live */
    @Test fun aModelThatComesLater() {
        val without = from(file = { if (it == 650) null else files[it] })
        kit(from = without); assertFalse(due())
        FigureKit.of(root, "b")!!.use { assertNotNull(it.keys(650)); assertNull("only the model names it", it.keys(651)); it.came(setOf(805, 651)) }
        assertFalse("nothing the kit lacks", due())
        FigureKit.of(root, "b")!!.use { it.came(setOf(650)) }; assertTrue(due()); assertTrue(store.grace(FigureKit.work(root, "b", listOf(1 to 0), NOW)!!))
        // it is gone again (its place was needed): not asked for at every start
        kit(from = without); assertFalse(due())
        FigureKit.came(root, "b", setOf(650)); assertTrue(due())
        try { kit { throw InterruptedException("Play") } } catch (_: InterruptedException) { }; assertTrue("a stop loses nothing", due())
        kit(); assertFalse(due()); FigureKit.of(root, "b")!!.use { assertEquals(keysOf(files.getValue(651)), it.keys(651)); assertNotNull(it.keys(806)); it.came(setOf(650)) }
        assertFalse("known now", due())
    }

    // ---------------------------------------------------------------- a picture during play

    /** the same by the picture itself: what it read and the kit lacked is noted, also when it ends without a picture */
    @Test fun aPictureNotesTheModelItRead() {
        wear(5); kit(from = from(file = { if (it == 650) null else files[it] }))
        val reads = object : LiveRun.Env by env {
            override fun maker(table: (Int) -> ByteArray?, file: (Int) -> ByteArray?, native: FigureMaker.Native, free: () -> Long?, checkpoint: () -> Unit, goOnMb: Long): FigureMaker {
                val m = file(650)!!; file(FigureModel.skinOf(m)); return env.maker(table, file, native, free, checkpoint, goOnMb)
            }
        }
        LiveRun(store, reads).also { it.who = me }.step(); assertTrue(FigureKit.due(root, "b", listOf(1 to 0), NOW))
    }

    @Test fun theArchivesStayKnownForAWhile() {
        kit(); wear(6); run.step(); assertTrue(file(6).isFile); assertNull(run.step())
        assertEquals("the next piece may come soon", 0, env.over); assertEquals(LiveRun.WARM_MS, run.rest())
        env.at += LiveRun.WARM_MS - 1; assertNull(run.step()); assertEquals(1L, run.rest()); assertEquals(0, env.over)
        env.at += 1; assertNull(run.step()); assertNull(run.rest()); assertEquals(1, env.over); run.step(); assertEquals("once", 1, env.over)
        // at once when the game goes, Android warns or the memory is short
        for (set in listOf<(Boolean) -> Unit>({ env.game = !it }, { env.warned = it }, { env.on = !it }, { env.freeMb = if (it) 100 else 2_000 })) {
            wear(5); file(6).delete(); env.here -= keysOf(files.getValue(806)).content; wear(6); env.at += 10_000; val n = env.over
            run.step(); assertTrue(file(6).isFile); assertEquals(n, env.over)
            wear(7); set(true); run.step(); assertNull(run.rest()); assertEquals(n + 1, env.over); set(false)
        }
    }

    /** nothing waits, and yet the older picture's line is another one while the game runs ([LiveFigure.oldState]) */
    @Test fun theGameComesAndGoes() {
        env.world = false; run.step(); assertEquals(1, env.changes); run.step(); assertEquals(1, env.changes)
        env.game = false; run.step(); assertEquals(2, env.changes); assertNull(run.state); run.step(); assertEquals(2, env.changes)
    }

    @Test fun newGearIsDrawn() {
        kit(); wear(5)
        assertEquals(1L, run.step()); assertTrue(file(5).isFile)
        assertFalse(store.view(me, "b").old); assertNull(run.step()); assertNull(run.state)
        assertEquals("one line, no name in it", 1, env.said.size)
        env.said[0].let { l -> assertTrue(l, l.startsWith("live picture made") && listOf("ms", "lowest", "read", "fetched").all { it in l } && "Sample" !in l) }
        // the next one lacks a texture: brought, then drawn; not sooner than 5 s after the last
        wear(6); env.at += 1_000
        assertEquals(4_000L, run.step()); assertEquals(LiveRun.State.SOON, run.state); assertFalse(file(6).isFile)
        env.at += 4_000; run.step(); assertTrue(file(6).isFile); assertEquals(listOf(listOf(806)), env.fetched)
        // the old gear again: its picture is there
        wear(5); assertNull(run.step()); assertEquals(2, env.said.size)
    }

    @Test fun nothingRunsWhenItMayNot() {
        kit(); wear(5)
        fun waits(s: LiveRun.State?, set: () -> Unit, back: () -> Unit) { set(); val w = run.step(); assertFalse("$s", file(5).isFile); assertEquals(s, run.state); back(); if (s == null) env.asked = 0; assertTrue(w == null || w > 0) }
        waits(null, { env.on = false }, { env.on = true }); waits(null, { env.able = false }, { env.able = true }); waits(null, { env.game = false }, { env.game = true })
        assertEquals("off: not even the game's folder", 0, env.asked)
        waits(null, { run.who = null }, { run.who = me }); waits(null, { env.world = false }, { env.world = true })
        waits(LiveRun.State.FIGHT, { env.fight = true }, { env.fight = false })
        waits(LiveRun.State.LOADED, { env.loading = true }, { env.loading = false }); waits(LiveRun.State.LOADED, { env.calmMs = 59_999 }, { env.calmMs = 60_000 })
        waits(LiveRun.State.MEMORY, { env.warned = true }, { env.warned = false }); waits(LiveRun.State.WARNED, { env.warned = true; env.small = true }, { env.warned = false; env.small = false }); waits(LiveRun.State.SOON, { env.busy = true }, { env.busy = false })
        waits(LiveRun.State.MEMORY, { env.freeMb = 1_023 }, { env.freeMb = 2_000 }); waits(LiveRun.State.MEMORY, { env.freeMb = null }, { env.freeMb = 2_000 })
        waits(LiveRun.State.MEMORY, { env.small = true; env.freeMb = 767 }, { env.freeMb = 768 })
        waits(LiveRun.State.SOON, { run.notBefore = env.at + 1_200 }, { run.notBefore = 0 })
        assertTrue("waiting is not told in the log", env.said.isEmpty()); assertTrue(env.fetched.isEmpty())
        run.step(); assertTrue(file(5).isFile)
    }

    /** Android warns after a loading screen with 4 GB free: that is no reason to keep the old gear for the whole game */
    @Test fun aWarningLapses() {
        val start = 1_000_000L; val at = start + 90_000L; val min = 60_000L
        fun counts(small: Boolean, free: Long?, after: Long, warned: Long = at) = LiveRun.warnedNow(small, warned, start, free, at + after)
        assertFalse("none", counts(false, 100, 0, warned = 0)); assertFalse("none", counts(true, 100, 0, warned = 0))
        assertTrue(counts(false, 4_865, 0)); assertTrue(counts(false, 4_865, min - 1)); assertFalse("plenty free", counts(false, 4_865, min))
        assertTrue(counts(false, 2_047, 5 * min - 1)); assertTrue(counts(false, null, 5 * min - 1)); assertFalse(counts(false, 2_047, 5 * min))
        assertTrue("8 GB: this whole game", counts(true, 4_865, 600 * min)); assertFalse("the game before", counts(true, 100, 0, warned = start - 1))
        // the picture comes then without a new question
        kit(); wear(5); env.warned = true
        assertEquals(15_000L, run.step()); assertEquals(LiveRun.State.MEMORY, run.state)
        env.warned = false; env.at += 15_000; run.step(); assertTrue(file(5).isFile)
        wear(7); env.warned = true; env.small = true; assertNull(run.step()); assertEquals(LiveRun.State.WARNED, run.state)
    }

    @Test fun aStopHoldsNothingAgainstTheOutfit() {
        kit()
        for ((why, set) in listOf<Pair<String, (Boolean) -> Unit>>("a fight" to { env.fight = it }, "a loading screen" to { env.loading = it }, "Android's memory warning" to { env.warned = it },
            "the game's files are needed" to { env.busy = it }, "switched off" to { env.on = !it }, "the world closed" to { env.world = !it })) {
            wear(6); env.answer = { set(true); FigureNet.Waits }; env.at += 10_000
            val n = env.said.size; run.step(); set(false); env.answer = null
            assertEquals("$why: one line", n + 1, env.said.size); assertTrue(env.said.last(), env.said.last().startsWith("live picture stopped") && env.said.last().endsWith(why))
            // the same in the middle of the drawing
            env.here += keysOf(files.getValue(806)).content; env.drawing = { set(true); "stopped" }; env.at += 10_000
            run.step(); set(false); env.drawing = null; env.here -= keysOf(files.getValue(806)).content
            assertTrue(env.said.last(), env.said.last().endsWith(why)); assertFalse(file(6).isFile)
        }
        assertNotNull("still to be drawn", store.liveJob(me, "b")); assertEquals("and by the start screen", 1, store.due("b").size)
        env.at += 10_000; run.step(); assertTrue(file(6).isFile)
    }

    @Test fun theNewestOutfitWins() {
        kit(); wear(6); env.answer = { wear(5); FigureNet.Waits }
        assertEquals(1L, run.step()); assertTrue(env.said.last().endsWith("newer gear")); env.answer = null
        env.at += 5_000; run.step(); assertTrue(file(5).isFile); assertFalse(file(6).isFile)
        // the same outfit told once more stops nothing
        wear(6); env.answer = { run.asked = true; env.here += keysOf(files.getValue(806)).content; FigureNet.Brought(1, 5) }
        env.at += 5_000; run.step(); assertTrue(file(6).isFile)
    }

    @Test fun waitingIsNoFailure() {
        kit(); wear(5); run.step(); env.at += 9_000
        // no Wi-Fi: the older picture stays, with the reason; it goes on as soon as there is one
        env.wifi = false; wear(6); run.step(); run.step(); assertEquals(LiveRun.State.WIFI, run.state)
        assertTrue(store.view(me, "b").old); assertEquals("asked once, not over and over", 1, env.fetched.size)
        env.wifi = true; env.at += 5_000; run.step(); assertTrue(file(6).isFile)
        // memory goes low on the way
        file(5).delete(); wear(5); env.at += 9_000; var reads = 0
        val low = object : LiveRun.Env by env { override val freeMb: Long? get() = if (++reads > 4) 639 else 2_000 }
        val r = LiveRun(store, low).also { it.who = me }
        r.step(); r.step(); assertEquals(LiveRun.State.MEMORY, r.state); assertFalse(file(5).isFile); assertNotNull(store.liveJob(me, "b"))
        assertTrue(store.why(me, "b", 0).code == FigureSays.Code.NOTED)
    }

    @Test fun serversAndLimits() {
        kit(); wear(5); run.step(); wear(6); env.at += 9_000
        env.answer = { FigureNet.No("0 of 1 files came", lost = true) }; run.step(); run.step(); assertEquals(LiveRun.State.SERVERS, run.state)
        env.at += 11 * 60_000; env.answer = { FigureNet.No("more than 25 MB in one day") }; run.step(); assertNull("not again in this game", run.step()); assertEquals(LiveRun.State.UNHAD, run.state)
        assertTrue("the older picture stays", store.view(me, "b").old)
        run.newGame(); env.answer = null; env.at += 9_000; run.step(); assertTrue(file(6).isFile)
    }

    @Test fun withoutAKitTheNextStartBringsIt() {
        wear(5); run.step(); assertNull(run.step()); assertEquals(LiveRun.State.KIT, run.state); assertTrue(env.said.isEmpty()); assertNull(FigureSays.live(run.state))
        // a kit of the build before is none
        kit("a"); run.newGame(); env.at += 9_000; run.step(); run.step(); assertEquals(LiveRun.State.KIT, run.state)
        // another body than the kit's
        kit(); store.wish(me, outfit().copy(sex = 1)); run.newGame(); env.at += 9_000; run.step(); run.step(); assertEquals(LiveRun.State.KIT, run.state)
        assertFalse(root.walk().any { it.name.endsWith(".webp") })
    }

    @Test fun theProgramFails() {
        kit(); wear(5); env.drawing = { "the drawing helper did not start" }
        run.step(); assertNotNull(run.step()); assertEquals(LiveRun.State.FAILED, run.state); assertNotNull("not held against the outfit", store.liveJob(me, "b"))
        env.at += 31_000; run.step(); assertNull("twice, then not in this game", run.step())
        run.newGame(); env.drawing = null; env.at += 9_000; run.step(); assertTrue(file(5).isFile)
        // out of memory in there
        wear(6); env.drawing = { "out of memory" }; env.at += 9_000; run.step(); run.step(); assertNull(store.view(me, "b").takeIf { !it.old })
    }

    @Test fun whatTheRulesRefuseIsRemembered() {
        kit(); wear(77); run.step()
        assertNull(store.liveJob(me, "b")); assertNull(run.step()); assertEquals(FigureSays.Code.CANNOT, store.why(me, "b", 0).code); assertNull(run.state)
    }

    @Test fun aFullDisk() {
        kit(); wear(5)
        val full = object : LiveRun.Env by env { override fun save(m: FigureMaker.Made, f: File) = throw IOException("full") }
        val r = LiveRun(store, full).also { it.who = me }
        r.step(); r.step(); assertEquals(LiveRun.State.DISK, r.state)
    }

    @Test fun everyWaitHasItsWords() {
        for (s in LiveRun.State.entries) FigureSays.live(s)?.let { assertTrue(it, it.length <= 48 && "next start" !in it && "next time" !in it) }
        assertNull(FigureSays.live(null)); assertNull(FigureSays.live(LiveRun.State.WARNED))
    }

    /** this build has no drawing program until the app names one: nothing is asked, and nothing is made for it */
    @Test fun withoutAProgramNothingIsThere() { assertFalse(LiveFigure.able()); LiveFigure.ask(); assertTrue(Thread.getAllStackTraces().keys.none { it.name == "figure-live" }) }
}
