package com.jrees.wowcompanion

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * SANTIAGO REYES'S MAPS (feat/forever-dungeon-art; the user's pick, 2026-12-09: "His maps + ours for the rest"). Four Forever
 * dungeons are shown with the maps Santiago Reyes painted for his project "Atlas de Azeroth: Forever"; every other Forever dungeon
 * keeps ours ([ForeverDungeonArt]).
 *
 * THIRD-PARTY ART, NOT GAME-DERIVED: his own published images, downloaded from his official site (each map page's "Descargar",
 * https://sreyesmaps.com/mapas/...), shipped byte for byte as he published them (3000 x 2000 JPEG): his watermark and credits are
 * never cropped, recoloured or retouched; the page only scales the whole picture to fit. His terms
 * (https://sreyesmaps.com/post/proyecto-atlas-de-azeroth-forever, "PROCLAMA PARA ADDONS Y/O PROYECTOS INFORMATIVOS"): every project
 * and add-on may use the maps, free; keep the watermark and credits unaltered; credit him; no profiting from selling the maps or from
 * services the game's EULA bans. The credit line [CREDIT] shows under each of his maps. THIRD_PARTY_NOTICES and RELEASE_NOTICES.md
 * carry the entry; the zero-art check allows exactly [FILES] under [DIR], and SreyesMapsTest pins their sha256 to what he published.
 *
 * Boss pins on his maps are placed by hand by the player ([SreyesPins]: the page's edit mode); his picture is never drawn into.
 */
object SreyesMaps {
    const val DIR = "thirdparty/sreyes"
    const val CREDIT = "Map by Santiago Reyes \u2014 Atlas de Azeroth: Forever"
    /** the dungeons (DungeonAtlas ids) shown with his map, and the file of each */
    val FILES = mapOf(
        "lordaeron" to "ruins-of-lordaeron.jpg",
        "dalaran" to "city-of-dalaran.jpg",
        "thanes" to "hall-of-thanes.jpg",
        "wetdig" to "excavation-site-wetlands.jpg",
    )
    /** his published images' sha256, as downloaded from his site (E:/wc-research/sreyes-maps/SOURCES.md) */
    val SHA256 = mapOf(
        "ruins-of-lordaeron.jpg" to "6b31e400e1f1db1148b9adda91ad6b6fa60db15e5ef6297e8632d95a45ae8e34",
        "city-of-dalaran.jpg" to "8c8723723403c1675c01d7a3825a7498b56ae0a83b7ec8e7adc7cd5fb9d040de",
        "hall-of-thanes.jpg" to "6551586172ddf166bc9ecb087a423594c72c8dab026f7bd99ae3ce8b1790d1b5",
        "excavation-site-wetlands.jpg" to "b528135a3cc1962aea38584f64f4965a2e12cc9d18f0441d678bff6707198869",
    )

    fun has(id: String) = id in FILES
    fun asset(id: String): String? = FILES[id]?.let { "$DIR/$it" }

    /** his map of dungeon [id], decoded at half size (1500 x 1000: the page shows it far smaller; the whole picture, scaled) */
    fun load(assets: AssetManager, id: String): Bitmap? {
        val a = asset(id) ?: return null
        return runCatching {
            assets.open(a).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }
        }.getOrNull()
    }
}
