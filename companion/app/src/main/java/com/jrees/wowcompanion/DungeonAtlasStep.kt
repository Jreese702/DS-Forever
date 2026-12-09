package com.jrees.wowcompanion

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * THE DUNGEON ATLAS'S RUNTIME READ (test 1613; the user's pick after the zero-art check flagged the shipped table: "Rework the atlas so
 * those names are read from the player's own game files at runtime"; their words then: "Start the atlas"). A background art step: the
 * player's own Map (each dungeon map's name, InstanceType, AreaTableID), AreaTable (each area's map) and WMOAreaTable (the wings'
 * subzone names) joined to the shipped table's keys ([DungeonAtlas.build]) and written to [FILE] in the app's own storage, as the
 * other harvests do. Never shipped. The fields were measured on the PC client (tools/dungeon_atlas_build.py reads the same ones and
 * checks every dungeon lands on its map). Runs again for another game build, or when the shipped table changes ([inputs]).
 */
object DungeonAtlasStep : ArtHarvest.Step {
    const val ID = "dungeons"
    const val FILE = "dungeons/runtime.json"
    const val ASSET = "dungeons/dungeons.json"
    const val DB_WMO_AREA_TABLE = 1355528
    const val MAP_NAME = 1
    const val MAP_TYPE = 8
    const val MAP_AREA = 10
    const val AREA_MAP = 2
    const val WMO_NAME = 0

    override val id = ID
    override val version = 1
    override val beforePlay = false
    override val weight = 1

    /** the shipped table's hash: a new table reads the game's again */
    override fun inputs(ctx: Context, build: String): String? = runCatching {
        inputsOf(ctx.assets.open(ASSET).use { it.readBytes() })
    }.getOrNull()

    /** the shipped table's fingerprint ([inputs]; pure, for the tests) */
    fun inputsOf(shippedBytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(shippedBytes).joinToString("") { "%02x".format(it) }

    override fun run(job: ArtHarvest.Job) {
        val g = job.game
        val bytes = job.ctx.assets.open(ASSET).use { it.readBytes() }
        // the 1614 Thor read (2026-12-08): stamped without its inputs, the step stayed stale ([ArtHarvest.inputsStale]) and ran again at
        // every game close; the stamp now carries the same fingerprint [inputs] compares against
        job.inputKey = inputsOf(bytes)
        val shipped = DungeonAtlas.parse(bytes.toString(Charsets.UTF_8))
        check(shipped.isNotEmpty()) { "the shipped dungeon table did not read" }
        val maps = g.db2(MapHarvest.DB_MAP)?.rows(strings = setOf(MAP_NAME))
            ?.map { DungeonAtlas.MapRow(it.id, it.str(MAP_NAME), it.int(MAP_TYPE), it.int(MAP_AREA)) }
            ?: error("Map unreadable: ${g.lastReadWhy}")
        job.progress(1, 3)
        val areaMap = g.db2(PlaceNames.DB_AREA_TABLE)?.rows()?.associate { it.id to it.int(AREA_MAP) }
            ?: error("AreaTable unreadable: ${g.lastReadWhy}")
        job.progress(2, 3)
        val want = shipped.flatMapTo(HashSet()) { d -> d.floors.flatMap { it.keys } }
        val wmo = if (want.isEmpty()) emptyMap() else (g.db2(DB_WMO_AREA_TABLE)?.rows(strings = setOf(WMO_NAME))
            ?.filter { it.id in want }?.associate { it.id to it.str(WMO_NAME) } ?: error("WMOAreaTable unreadable: ${g.lastReadWhy}"))
        val rt = DungeonAtlas.build(shipped, maps, areaMap, wmo)
        job.writeBytes(FILE, rt.toJson().toString().toByteArray())
        job.progress(3, 3)
        android.util.Log.i("WCMAP", "dungeons: ${rt.byId.size} of ${shipped.size} resolved, ${rt.maps.size} dungeon maps")
    }

    /** the runtime read on this device, or null (not made yet) */
    fun read(root: File? = ArtHarvest.rootDir): DungeonAtlas.Runtime? {
        val f = root?.let { File(it, FILE) }?.takeIf { it.isFile } ?: return null
        return runCatching { DungeonAtlas.Runtime.of(f.readText()) }.getOrNull()
    }
}
