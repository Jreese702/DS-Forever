package com.jrees.wowcompanion

import android.content.Context
import java.io.File

/**
 * THE GAME'S OWN DUNGEON MAPS, BUILT ON THE DEVICE (1616; the user: "Can't we just use the in game map files???", then "Yes, build it").
 * A background art step, the world-map step's kind ([MapHarvestSteps.WORLD_MAP]): each floor of the recipe ([DungeonMaps], assets/
 * harvest/dungeonmap.json) stitched from the player's own game files into dungeonmap/<uiMap>/base.webp (its missing tiles fetched from
 * the CDN as the world map's are), and dungeonmap/index.json: the floors made and each floor's room names (the game's WMOAreaTable, read
 * here: the floor follows the subzone the game names). Never shipped. After the world map, before the indoor maps
 * ([ArtHarvest.dungeonMapsAfterWorld]); paused while the game runs, as all background art ([PlayGate]).
 *
 * Its inputs are the recipe's fingerprint, and [run] stamps them ([ArtHarvest.Job.inputKey]; the 1615 lesson, d7ba24bce: a step that
 * declares inputs and does not stamp them stays stale and runs again at every game close). A floor that does not read is left out (the
 * page draws today's plan for it); not one floor read fails the step (tried again later).
 */
object DungeonMapStep : ArtHarvest.Step {
    const val ID = DungeonMaps.RECIPE
    private const val WMO_NAME = 0

    override val id = ID
    override val version = 1
    override val beforePlay = false
    override val weight = 70                         // 68 floors of 12 tiles

    override fun inputs(ctx: Context, build: String): String? = runCatching {
        DungeonMaps.fingerprint(ctx.assets.open(DungeonMaps.ASSET).use { it.readBytes() })
    }.getOrNull()

    override fun run(job: ArtHarvest.Job) {
        val g = job.game
        val bytes = job.ctx.assets.open(DungeonMaps.ASSET).use { it.readBytes() }
        job.inputKey = DungeonMaps.fingerprint(bytes)
        val r = DungeonMaps.parse(bytes.toString(Charsets.UTF_8))
        val floors = r.all
        check(floors.isNotEmpty()) { "the dungeon map recipe did not read" }
        // the rooms' names (one table; unreadable = none: the floor then follows the wings and LB / RB)
        val keys = floors.flatMapTo(HashSet()) { it.wmo }
        val names = ArtHarvest.tolerant {
            g.db2(DungeonAtlasStep.DB_WMO_AREA_TABLE)?.rows(strings = setOf(WMO_NAME))?.filter { it.id in keys }?.associate { it.id to it.str(WMO_NAME) }
        } ?: emptyMap<Int, String>().also { android.util.Log.i("WCMAP", "dungeon maps: WMOAreaTable did not read (${g.lastReadWhy})") }
        val made = LinkedHashSet<Int>()
        val lost = ArrayList<Int>()
        for ((i, f) in floors.withIndex()) {
            val rel = f.file()
            // a floor made before a restart (this build): kept
            if (job.finished("floor ${f.ui}") && job.file(rel).isFile) { made.add(f.ui); continue }
            job.progress(i, floors.size)
            ArtHarvest.tolerant { g.prefetch(f.tiles.map { it.fid }, letGo = { job.letGoAsked() }) }
            job.yieldPoint(i, floors.size)                  // the game files let go within one floor
            val b = MapHarvestSteps.stitch(g, f.tiles, f.tile, f.w, f.h) { job.checkpoint() }
            if (b == null) { lost.add(f.ui); continue }
            job.writeWebp(rel, b, 88); b.recycle()
            made.add(f.ui)
            job.markFinished("floor ${f.ui}")
        }
        if (made.isEmpty()) error("no dungeon map floor could be read (${g.lastReadWhy ?: "unknown reason"})")
        job.writeBytes(DungeonMaps.INDEX, DungeonMaps.Index(made, DungeonMaps.subsOf(r, names)).toJson().toString().toByteArray())
        android.util.Log.i("WCMAP", "dungeon maps: ${made.size} of ${floors.size} floors made, ${names.size} room names" +
            if (lost.isEmpty()) "" else "; not read: ${lost.joinToString(",")}")
        job.progress(floors.size, floors.size)
    }

    /** what the step made on this device, or null (not yet) */
    fun read(root: File? = ArtHarvest.rootDir): DungeonMaps.Index? {
        val f = root?.let { File(it, DungeonMaps.INDEX) }?.takeIf { it.isFile } ?: return null
        return DungeonMaps.Index.of(f.readText())
    }
}
