package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ISSUE 654 (a Thor Max player: "Icons are mostly question marks"; the owner's ruling 2026-12-02, "16 GB: build in play"): the all-icons
 * step goes ahead of Home's map on every device, and on the 16 GB Thors only the icons ASKED FOR while the game runs build beside it
 * (on demand, small batches, the worker's low-priority thread, paused while the game loads / enters the world or memory is low).
 * Everything else keeps pausing while the game runs. The rules are pure (IconAsks, DeviceTier, ArtHarvest's order); the worker's
 * wiring is read as source (its pass needs the real game files), as WorldMapBesideTest does.
 */
class IconsInPlayTest {
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }

    /** ArtHarvest.STEPS' ids as the base build lists them (ArtMapsFirstTest's list; test 1613 added the dungeon read after areas) */
    private val base = listOf("kit", "cast", "icons", "allicons", "worldmap", "poiicons", "npcicons", "minimap", "transports",
        "travelicons", "wmominimap", "areas", "dungeons", "terrain", "groundtex", "seamless", "safepathzones", "climb", "interiors")

    private fun order(steps: List<String>) = ArtHarvest.dungeonsFirst(
        ArtHarvest.carryAfterMaps(ArtHarvest.iconsBeforeHomeMap(ArtHarvest.mapsFirst(steps) { it }) { it }, "interiorscarry") { it }) { it }

    // ------------------------------------------------------------------ the step order (every device)

    @Test fun theIconPacksGoAheadOfHomesMapOnEveryDevice() {
        val got = order(base)
        // fix/atlas-ready (2026-12-08, "Clear message + run it first"): the dungeon read ahead of the world map
        assertEquals(listOf("kit", "cast", "icons", "dungeons", "worldmap", "interiorscarry", "allicons", "minimap", "poiicons", "npcicons",
            "transports", "travelicons", "wmominimap", "areas", "terrain", "groundtex", "seamless", "safepathzones", "climb", "interiors"), got)
        assertTrue("all-icons before the minimap", got.indexOf("allicons") < got.indexOf("minimap"))
        assertTrue("the world map keeps its place first", got.indexOf("worldmap") < got.indexOf("allicons"))
        assertTrue("the carry-over never waits for ~30,000 icons", got.indexOf("interiorscarry") < got.indexOf("allicons"))
        assertEquals("nothing lost or doubled", (base + "interiorscarry").sorted(), got.sorted())
        assertEquals("every other step keeps its order", base.filter { it != "allicons" && it != "minimap" && it != "dungeons" },
            got.filter { it != "allicons" && it != "minimap" && it != "interiorscarry" && it != "dungeons" })
    }

    @Test fun theMoveIsPureAndLeavesOtherListsAlone() {
        assertEquals(listOf("worldmap", "allicons", "minimap"), ArtHarvest.iconsBeforeHomeMap(listOf("worldmap", "minimap", "allicons")) { it })
        assertEquals("already ahead", listOf("allicons", "minimap"), ArtHarvest.iconsBeforeHomeMap(listOf("allicons", "minimap")) { it })
        assertEquals("no minimap", listOf("kit", "allicons"), ArtHarvest.iconsBeforeHomeMap(listOf("kit", "allicons")) { it })
        assertEquals("no all-icons", listOf("kit", "minimap"), ArtHarvest.iconsBeforeHomeMap(listOf("kit", "minimap")) { it })
        // the carry-over's own cases (IndoorCarryPartsTest) still hold
        assertEquals(listOf("kit", "interiorscarry", "allicons"), ArtHarvest.carryAfterMaps(listOf("kit", "allicons"), "interiorscarry") { it })
        assertEquals(listOf("kit", "interiorscarry"), ArtHarvest.carryAfterMaps(listOf("kit"), "interiorscarry") { it })
        assertEquals(listOf("worldmap", "minimap", "interiorscarry", "allicons"),
            ArtHarvest.carryAfterMaps(listOf("worldmap", "minimap", "allicons"), "interiorscarry") { it })
    }

    @Test fun theRealStepListGoesThroughIt() {
        val a = File(src, "ArtHarvest.kt").readText()
        assertTrue(a.contains("dungeonsFirst(carryAfterMaps(iconsBeforeHomeMap(mapsFirst(listOf<Step>(KitSteps.Kit, KitSteps.Cast, KitSteps.Icons, AllIconsStep) + " +
            "MapHarvestSteps.STEPS + IndoorSchedulerStep) { it.id }) { it.id },"))
        assertTrue(a.contains("IndoorCarryStep) { it.id }) { it.id }"))
        assertTrue(File(src, "MapHarvestSteps.kt").readText().contains("override val id = \"minimap\""))
    }

    // ------------------------------------------------------------------ the 16 GB gate

    @Test fun onlyTheSixteenGigabyteThors() {
        assertTrue("the Thor Max as Android counts it", DeviceTier.playIconsModel(15_255L, lighter = false, manufacturer = "AYN"))
        assertTrue(DeviceTier.playIconsModel(DeviceTier.BESIDE_MB, false, "ayn "))
        assertFalse("the Thor Pro (12 GB)", DeviceTier.playIconsModel(11_265L, false, "AYN"))
        assertFalse("the Thor Base (8 GB)", DeviceTier.playIconsModel(7_191L, false, "AYN"))
        assertFalse("the Retroid Pocket Duo (7.2 GB, not an AYN)", DeviceTier.playIconsModel(7_372L, false, "Moorechip"))
        assertFalse("a 16 GB phone that is not a Thor", DeviceTier.playIconsModel(15_255L, false, "Moorechip"))
        assertFalse("no maker read", DeviceTier.playIconsModel(15_255L, false, null))
        assertFalse("the RAM not known yet", DeviceTier.playIconsModel(0L, false, "AYN"))
        assertFalse("lighter mode on: it waits like every other step", DeviceTier.playIconsModel(15_255L, lighter = true, manufacturer = "AYN"))
        assertEquals("another model never passes the gate", IconAsks.NOT_MODEL, reason(model = false))
    }

    // ------------------------------------------------------------------ the on-demand queue

    @Test fun theQueueKeepsEachIconOnceUpToItsCap() {
        val q = IconAsks.Queue(cap = 3, batch = 2, gatherMs = 1_000L, gapMs = 10_000L)
        assertTrue(q.ask(11, 0L)); assertFalse("once", q.ask(11, 5L))
        assertFalse("no id", q.ask(0, 5L)); assertFalse(q.ask(-4, 5L))
        assertTrue(q.ask(12, 10L)); assertTrue(q.ask(13, 20L))
        assertFalse("the cap", q.ask(14, 30L))
        assertEquals(3, q.size())
    }

    @Test fun aPassWaitsForTheRoomToGatherAndForTheGap() {
        val q = IconAsks.Queue(cap = 10, batch = 4, gatherMs = 3_000L, gapMs = 60_000L)
        assertFalse("nothing asked", q.due(100_000L))
        q.ask(1, 100_000L)
        assertFalse("the room's other icons gather", q.due(102_999L))
        assertTrue(q.due(103_000L))
        assertEquals(listOf(1), q.take(103_000L))
        q.ask(2, 104_000L)
        assertFalse("the gap since the last pass", q.due(110_000L))
        assertTrue(q.due(163_000L))
    }

    @Test fun aBatchIsSmallNewestFirstAndNeverAskedTwice() {
        val q = IconAsks.Queue(cap = 100, batch = 3, gatherMs = 0L, gapMs = 0L)
        for (id in 1..7) q.ask(id, id.toLong())
        assertEquals("the newest first (the room open now)", listOf(7, 6, 5), q.take(10L))
        assertEquals(4, q.size())
        assertFalse("tried: a missing icon does not ask on every frame", q.ask(7, 20L))
        assertTrue(q.tried(6))
        assertEquals("one already in a pack is dropped, not built", listOf(3, 2, 1), q.take(30L) { it == 4 })
        assertEquals(0, q.size())
        assertTrue(q.tried(4))
        q.clear()
        assertTrue("the icons step folded them in: asked again from scratch", q.ask(7, 40L))
        assertEquals(IconAsks.BATCH, IconAsks.Queue().let { big -> for (id in 1..500) big.ask(id, 0L); big.take(IconAsks.GAP_MS).size })
        assertTrue("small batches", IconAsks.BATCH in 1..64)
        assertTrue(IconAsks.MAX_QUEUE >= IconAsks.BATCH)
    }

    @Test fun aStoppedPassGivesItsBatchBack() {
        val q = IconAsks.Queue(cap = 4, batch = 4, gatherMs = 0L, gapMs = 60_000L)
        q.ask(1, 0L); q.ask(2, 0L)
        val batch = q.take(1_000L)
        assertEquals(0, q.size())
        q.giveBack(batch)
        assertEquals(2, q.size())
        assertFalse(q.tried(1))
        assertFalse("still the gap", q.due(30_000L))
        assertTrue(q.due(61_000L))
        q.ask(3, 1_000L); q.ask(4, 1_000L)
        q.giveBack(listOf(5, 6))
        assertEquals("never past the cap", 4, q.size())
    }

    @Test fun packNamesFollowTheBuild() {
        val a = IconAsks.packName("1.60.1.70685", 0)
        assertTrue(IconAsks.ofBuild(a, "1.60.1.70685"))
        assertFalse("another build's pack goes", IconAsks.ofBuild(a, "1.60.2.71000"))
        assertEquals(0, IconAsks.nextNumber(emptyList()))
        assertEquals(3, IconAsks.nextNumber(listOf(a, IconAsks.packName("1.60.1.70685", 2))))
    }

    // ------------------------------------------------------------------ the pauses (PlayGate / MemWatch signals)

    private fun reason(model: Boolean = true, gameUp: Boolean = true, streaming: Boolean = false, inWorld: Boolean = true,
                       loading: Boolean = false, calmMs: Long = PlayGate.BESIDE_CALM_MS, fight: Boolean = false, pressure: Boolean = false,
                       memMb: Long? = 4_000L, filesOpen: Boolean = false, indoorFiles: Boolean = false, failed: Boolean = false,
                       packs: Int = 0) =
        IconAsks.reason(model, gameUp, streaming, inWorld, loading, calmMs, fight, pressure, memMb, filesOpen, indoorFiles, failed, packs)

    @Test fun itBuildsOnlyInACalmWorldWithTheMemory() {
        assertNull("the Thor Max, in the world, calm, memory free", reason())
        assertEquals(IconAsks.GAME_CLOSED, reason(gameUp = false))
        assertEquals(IconAsks.STREAMING, reason(streaming = true))
        assertEquals("entering the world", PlayGate.PAUSED_LOADING, reason(inWorld = false))
        assertEquals("a loading screen", PlayGate.PAUSED_LOADING, reason(loading = true))
        assertEquals("the world's first minute", PlayGate.PAUSED_LOADING, reason(calmMs = PlayGate.BESIDE_CALM_MS - 1))
        assertEquals("Android warned running-low in this game", PlayGate.PAUSED_MEMORY, reason(pressure = true))
        assertEquals("MemAvailable unreadable: never opened", PlayGate.PAUSED_MEMORY, reason(memMb = null))
        assertEquals(PlayGate.PAUSED_MEMORY, reason(memMb = IconAsks.OPEN_MIN_MB - 1))
        assertNull(reason(memMb = IconAsks.OPEN_MIN_MB))
        assertEquals("the indoor maps' own game files: never two opens", IconAsks.INDOOR_FILES, reason(indoorFiles = true))
        assertEquals(PlayGate.PAUSED_FIGHT, reason(fight = true))
        assertEquals(IconAsks.FAILED, reason(failed = true))
        assertEquals(IconAsks.FULL, reason(packs = IconAsks.MAX_PACKS))
        // the indoor maps' 16 GB numbers
        assertEquals(2_560L, IconAsks.OPEN_MIN_MB); assertEquals(1_536L, IconAsks.RUN_MIN_MB)
    }

    @Test fun aRunningPassStopsForALoadOrLowMemoryButNotForAFight() {
        assertNull(reason(filesOpen = true, memMb = IconAsks.RUN_MIN_MB))
        assertEquals(PlayGate.PAUSED_MEMORY, reason(filesOpen = true, memMb = IconAsks.RUN_MIN_MB - 1))
        assertEquals(PlayGate.PAUSED_LOADING, reason(filesOpen = true, loading = true))
        assertEquals(PlayGate.PAUSED_MEMORY, reason(filesOpen = true, pressure = true))
        assertEquals("the game closed: the normal run takes over", IconAsks.GAME_CLOSED, reason(filesOpen = true, gameUp = false))
        assertNull("a fight only holds the open (the batch is seconds)", reason(filesOpen = true, fight = true))
    }

    // ------------------------------------------------------------------ the wiring (as source)

    private val harvest by lazy { File(src, "ArtHarvest.kt").readText() }
    private fun fn(text: String, name: String): String {
        val at = text.indexOf(name)
        assertTrue(name, at >= 0)
        return text.substring(at, text.indexOf("\n    }\n", at))
    }

    @Test fun onlyAnIconInNoPackIsAsked() {
        val get = fn(File(src, "Icons.kt").readText(), "fun get(fileID: Int?): Bitmap? {")
        assertTrue(get.contains("if (bytes == null) { IconAsks.ask(fileID); return null }"))
        assertEquals("one ask", 1, Regex("IconAsks\\.ask\\(").findAll(get).count())
        val ask = fn(File(src, "IconAsks.kt").readText(), "fun ask(id: Int) {")
        assertTrue("never on another model", ask.indexOf("if (!modelNow(now)) return") in 0 until ask.indexOf("queue.ask("))
        assertTrue(File(src, "Icons.kt").readText().contains("(packs(AllIcons.DIR) + packs(IconAsks.DIR))"))
    }

    @Test fun thePassRunsOnTheWorkersLowThreadInsideTheGameGate() {
        val work = fn(harvest, "private fun work(ctx: Context, onBeforePlayDone: (Boolean) -> Unit) {")
        val gate = work.indexOf("if (!PlayGate.artMayOpen(")
        val call = work.indexOf("asksPass(ctx)")
        val open = work.indexOf("GameFiles.open(ctx)")
        assertTrue("inside the game-up gate, before the run's own open", gate in 0 until call && call < open)
        assertTrue(work.contains("if (asksDue(ctx)) throw PausedForGame(if (asksPass(ctx)) \"asked icons (built beside the game)\" else null)"))
        assertEquals("one caller", 2, Regex("asksPass\\(").findAll(harvest).count())
        assertTrue("the worker's thread is lowered", harvest.contains("BgThreads.lower()                                  // the screen first"))
        val pass = fn(harvest, "private fun asksPass(ctx: Context): Boolean {")
        assertTrue("one decode thread", pass.contains("lenient = true, threads = 1, encode = KitSteps::webp"))
        assertTrue("the files close with it", pass.contains("game.use { g ->"))
        assertTrue("its pause frees what it held", pass.contains("openedFiles = true"))
        assertTrue("a damaged read beside the game is not marked", pass.contains("game.besideGame = { LauncherHooks.gameUp() && !PlayGate.streamingNow() }"))
        assertTrue("a failed open: no more passes in this game", pass.contains("IconAsks.failedFor = GameLife.startedAtMs"))
        assertTrue("a stop gives the batch back", pass.contains("IconAsks.queue.giveBack(ids)"))
        assertTrue(pass.contains("} finally { asksOn = false }"))
        assertTrue("logged", pass.contains("MemWatch.note(\"art beside the game: asked icons start (\$why)\")"))
        assertTrue(pass.contains("MemWatch.note(l)"))
    }

    @Test fun everyOtherStepStillPausesWhileTheGameRuns() {
        val stop = fn(harvest, "private fun checkStop() {")
        assertTrue(stop.contains("val beside = besideNow(active) || asksBeside(active)"))
        assertTrue(stop.contains("PlayGate.artMustPause(active, onWorker = Thread.currentThread() === worker, beside = beside)"))
        assertTrue("beside only while the pass runs and its gate is open",
            harvest.contains("active && asksOn && runCatching { IconAsks.reasonNow(filesOpen = true, packs = 0) == null }.getOrDefault(false)"))
        assertTrue(PlayGate.artMustPause(gameActive = true))
        assertTrue("the indoor maps wait for the pass", harvest.contains("fun workingNow(): Boolean = (state is State.Running && !parkedForGame) || asksOn"))
        val live = fn(File(src, "IconAsks.kt").readText(), "fun reasonNow(filesOpen: Boolean, packs: Int): String? {")
        for (s in listOf("GameLife.worldNow", "GameLife.loadingNow", "GameLife.calmMs(now)", "MemWatch.pressureSince(GameLife.startedAtMs)",
                "memNow(now)", "IndoorSchedulerStep.holdsFiles()", "PlayGate.streamingNow()", "LauncherHooks.gameUp()"))
            assertTrue(s, live.contains(s))
    }

    @Test fun theIconsStepFoldsTheAskedPacksIn() {
        val done = fn(harvest, "internal fun stepFinished(id: String) {")
        assertTrue(done.contains("if (id == KitSteps.Icons.id) runCatching { IconAsks.folded(rootDir?.let { File(it, IconAsks.DIR) }); Icons.refresh() }"))
        val d = java.nio.file.Files.createTempDirectory("asked").toFile()
        File(d, IconAsks.packName("b", 0)).writeText("x"); File(d, IconAsks.packName("b", 1)).writeText("x")
        IconAsks.queue.ask(77, 0L)
        IconAsks.folded(d)
        assertEquals(0, IconAsks.packs(d).size)
        assertEquals(0, IconAsks.queue.size())
    }
}
