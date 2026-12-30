package com.jrees.wowcompanion

import android.content.Context
import java.io.File

/**
 * HOME'S MAP PICTURES AROUND THE PLAYER, WHILE THE GAME RUNS (issue 778, a 16 GB Thor: "map is blank unless fully zoomed out"; the
 * owner's pick 2026-12-29, "Build nearby while playing": "Only on 16 GB Thors, like the missing icons already do: a few map pictures
 * around you, in short bursts, only when you're not in a fight and memory is free ... 8 and 12 GB devices keep today's rule"). The
 * minimap step runs only while the game is closed, after ~30,000 icons; a player who always presses Play at once never got it.
 *
 * The gate is the asked icons' own ([IconAsks.reasonNow]: the model, in the world and calm, no fight, no memory warning, enough free);
 * the pass is ArtHarvest.mapPass, on the art worker's background thread. It writes the step's own files (minimap/<continent>/
 * <col>_<row>.webp and made.txt), so the step goes on from them later and writes its index; once that index is there nothing is asked.
 *
 * Pure but for [dueNow] and [target] (the tests).
 */
internal object MapAsks {
    /** a pass is due when a picture within this many tiles of the player's is missing (3 x 3: what the small map shows around them) */
    const val DUE_R = 1
    /** a pass makes the ones within this many tiles (7 x 7, about 1,900 yd each way): the next pass is a long walk away */
    const val BUILD_R = 3
    /** between two passes: each opens the game files (+500-630 MB native while it runs) */
    const val GAP_MS = 120_000L

    /** the player's tile and those within [r] of it, nearest first, on the 64 x 64 grid ([MapHarvest.key]) */
    fun around(x: Double, y: Double, r: Int): List<Int> {
        val pc = 32.0 - y / MapHarvest.ADT_YD; val pr = 32.0 - x / MapHarvest.ADT_YD
        val c0 = Math.floor(pc).toInt(); val r0 = Math.floor(pr).toInt()
        val out = ArrayList<Int>()
        for (row in r0 - r..r0 + r) for (col in c0 - r..c0 + r) if (col in 0..63 && row in 0..63) out.add(MapHarvest.key(col, row))
        return out.sortedBy { k ->
            val dc = MapHarvest.colOf(k) + 0.5 - pc; val dr = MapHarvest.rowOf(k) + 0.5 - pr
            dc * dc + dr * dr
        }
    }

    /** a picture next to the player is missing; [known] = on the device, or looked for in vain */
    fun wants(x: Double, y: Double, known: (Int) -> Boolean): Boolean = around(x, y, DUE_R).any { !known(it) }

    /** what a pass makes, nearest first */
    fun batch(x: Double, y: Double, known: (Int) -> Boolean): List<Int> = around(x, y, BUILD_R).filter { !known(it) }

    // ------------------------------------------------------------------ the live side

    /** where the player is, on a continent the recipe knows */
    class Spot(val c: Int, val x: Double, val y: Double)

    /** the last pass's start; the art worker's thread only, as [tried] */
    var passAt = Long.MIN_VALUE / 2
    /** continent and tile of the pictures the game's files do not have (the open sea), per game build */
    private val tried = HashSet<Pair<Int, Int>>()
    private var triedOf = ""
    fun noteBuild(build: String) { if (triedOf != build) { tried.clear(); triedOf = build } }
    fun noteMissing(c: Int, k: Int) { tried.add(c to k) }

    fun file(root: File, c: Int, k: Int) = File(root, "minimap/$c/${MapHarvest.colOf(k)}_${MapHarvest.rowOf(k)}.webp")
    fun known(root: File, c: Int): (Int) -> Boolean = { k -> (c to k) in tried || file(root, c, k).isFile }

    fun target(ctx: Context): Spot? {
        val n = MapHarvestSteps.near ?: return null
        return MapHarvestSteps.continentOf(ctx, n.first)?.let { Spot(it, n.second, n.third) }
    }

    /** a pass is due now (the parked worker asks every few seconds; the cheap questions first) */
    fun dueNow(ctx: Context, root: File, now: Long = System.currentTimeMillis()): Boolean =
        now - passAt >= GAP_MS && IconAsks.modelNow(now) && IconAsks.reasonNow(filesOpen = false, packs = 0) == null &&
            !File(root, MinimapTiles.INDEX).isFile && target(ctx)?.let { wants(it.x, it.y, known(root, it.c)) } == true
}
