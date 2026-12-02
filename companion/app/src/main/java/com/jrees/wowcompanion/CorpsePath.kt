package com.jrees.wowcompanion

import kotlin.math.hypot

/**
 * THE WAY BACK TO THE BODY (r1557; the user, 2026-12-02: "I want the path back to my body to show with the polestar pathing except with
 * red arrows instead of blue"). While the player is a ghost with the corpse on the shown map (Map.lua's `corpse`), the maps draw the
 * walk back to it in Polestar's look - the marching gold dots, every 5th one a chevron along the way ([RouteArrows]) - with the
 * chevrons RED ([ARROW_RED]) instead of Polestar's light blue. Its source, in order ([source]):
 *  - POLESTAR: with Quest tracking on Polestar, the corpse is Polestar's goal ([goal]: the same Nav API GO the quests use, any map
 *    point), and the walking route it sends back is drawn - only once it is the corpse's ([endsAtCorpse]: the route's last point
 *    within [END_YD] of the corpse, all of it walked, on this continent), never the quest's route still on hand;
 *  - SAFEPATH: the old corpse run's leg (CorpseRoute; "safepath" tracking only - no longer a choice, kept for a restored setting);
 *  - STRAIGHT: no route (Vanilla tracking, Polestar not installed / refused / still planning): the same dots straight to the corpse.
 * The body comes first: no quest route of any source is drawn while a ghost (MapView's quest lines stand down on corpseKnown), and the
 * light blue Polestar row's "holds" word is held back ([holds]) so the add-on reads only OUR route (the corpse's), not Polestar's step.
 * Pure: the tests and MapView share it.
 */
object CorpsePath {
    /** where the corpse path comes from */
    enum class Src { POLESTAR, SAFEPATH, STRAIGHT }

    /** the corpse path's chevrons: red (the light blue's place; the rim arrow's red family, a touch lighter to read on the map) */
    const val ARROW_RED: Int = (0xFF shl 24) or (255 shl 16) or (60 shl 8) or 45
    /** the same red for the top-screen compass's path marker (Trail.lua C.PA.RED: 255, 60, 45) */
    val ARROW_RED_RGB = intArrayOf(255, 60, 45)
    /** Polestar's walk ends this near the corpse (yd) to be the corpse's route (Polestar ends a walk at the nearest walkable point) */
    const val END_YD = 40.0

    /** the chevrons' colour: red on the corpse path, [blue] (Polestar's light blue) on every other route */
    fun arrowColor(corpse: Boolean, blue: Int): Int = if (corpse) ARROW_RED else blue

    /** the corpse path's source: [mode] the Quest tracking mode, [onMap] a ghost with the corpse on the shown map, [polestarReady]
     *  Polestar's live route is the corpse's ([endsAtCorpse]), [safeLeg] the SafePath corpse leg is planned. Null = no corpse path */
    fun source(mode: String, onMap: Boolean, polestarReady: Boolean, safeLeg: Boolean): Src? = when {
        !onMap -> null
        mode == "polestar" && polestarReady -> Src.POLESTAR
        mode == "safepath" && safeLeg -> Src.SAFEPATH
        else -> Src.STRAIGHT
    }

    /** the SafePath corpse leg is planned only in its own mode (Polestar's mode never wakes SafePath's planners) */
    fun safeWanted(mode: String, onMap: Boolean): Boolean = onMap && mode == "safepath"

    /** Polestar's GO while a ghost: the corpse ([mapId], [x], [y]: the shown map's 0..1) in Polestar's mode, else null (the quest's) */
    fun goal(mode: String, onMap: Boolean, mapId: Int, x: Double, y: Double): DoubleArray? =
        if (mode == "polestar" && onMap && mapId != 0 && x in 0.0..1.0 && y in 0.0..1.0) doubleArrayOf(mapId.toDouble(), x, y) else null

    /** the light blue row's "holds" word to the add-on: held back while the corpse path shows (the body first) */
    fun holds(rowHolds: Boolean, corpseOnMap: Boolean): Boolean = rowHolds && !corpseOnMap

    /**
     * Polestar's [legs] are the way to the corpse: every leg a walk (a ghost takes no flight, boat or portal) on continent [cont] (a
     * leg's null = unknown, taken), and the last point - through [toMap] (world x, y -> the map's 0..1) - within [tolYd] of the corpse
     * ([cx], [cy]: 0..1; [w], [h]: the map's yards)
     */
    fun endsAtCorpse(legs: List<PolestarNav.Leg>?, cont: Int?, toMap: (Double, Double) -> DoubleArray, cx: Double, cy: Double,
                     w: Double, h: Double, tolYd: Double = END_YD): Boolean {
        if (legs.isNullOrEmpty()) return false
        for (l in legs) {
            if (l.kind != "walk") return false
            if (l.cont != null && cont != null && l.cont != cont) return false
        }
        val p = legs.last().pts
        if (p.size < 2) return false
        val e = toMap(p[p.size - 2], p[p.size - 1])
        return hypot((e[0] - cx) * w, (e[1] - cy) * h) <= tolYd
    }
}
