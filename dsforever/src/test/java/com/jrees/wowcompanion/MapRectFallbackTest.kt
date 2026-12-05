package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * fix/map-rect (build 1585 on the device, 2026-12-05: /wccheck said "no world rect" for uiMap 1437 and Home's bottom-screen map drew
 * only its grid): with no rect from the add-on, Home's map takes the art harvest's rect for the same uiMapID (worldmap/<id>/index.json
 * "rect" = [c, t, b, l, r], read into WorldMapModel), in the add-on's orientation; the add-on's own rect still wins; one WCMAP line.
 */
class MapRectFallbackTest {
    private val root = listOf("..", ".").map { File(it) }.first { File(it, "companion/app/src/main").isDirectory }

    /** Wetlands as the bundled worldmap recipe has it (the harvest copies these into index.json) */
    private fun wetlands(): WorldMapModel {
        val recipe = JSONObject(File(root, "companion/app/src/main/assets/harvest/worldmap.json").readText())
        val r = recipe.getJSONObject("rects").getJSONArray("1437")
        return WorldMapModel().apply {
            addIndex(JSONObject().put("uiMapID", 1437).put("name", "Wetlands").put("mapType", 3).put("parent", 1415)
                .put("w", 1002).put("h", 668).put("rect", JSONArray((0 until 5).map { r.get(it) })))
        }
    }

    @Test fun noAddonRectTakesTheHarvestRect() {
        val w = wetlands().world(1437)
        assertNotNull("the harvested index.json rect is read", w)
        val p = PoiStore.pickRect(null, w)
        assertEquals("harvest", p.src)
        val r = p.rect!!
        assertFalse("flagged as not the live client's", r.fromClient)
        assertTrue("valid: t > b and l > r, Coords.lua's orientation", r.valid && r.top > r.bottom && r.left > r.right)
        assertEquals(0, r.continent)
        assertEquals(-2147.9165, r.top, 1e-3); assertEquals(-4904.1665, r.bottom, 1e-3)
        assertEquals(-389.5833, r.left, 1e-3); assertEquals(-4525.0, r.right, 1e-3)
        // the same placement as the World it came from (nx fed by world Y, ny by world X)
        assertEquals(w!!.nx(-2000.0), r.nx(-2000.0), 1e-9); assertEquals(w.ny(-3500.0), r.ny(-3500.0), 1e-9)
    }

    @Test fun theAddonRectStillWins() {
        val addon = PoiStore.Rect.fromJson(JSONObject("""{"c":0,"t":-2100,"b":-4900,"l":-400,"r":-4500}"""))
        val p = PoiStore.pickRect(addon, wetlands().world(1437))
        assertEquals("add-on", p.src)
        assertTrue(p.rect!!.fromClient)
        assertEquals(-2100.0, p.rect!!.top, 0.0)
    }

    @Test fun anAddonRectWithoutItsContinentBorrowsTheHarvests() {
        val addon = PoiStore.Rect.fromJson(JSONObject("""{"t":-2100,"b":-4900,"l":-400,"r":-4500}"""))   // a secret continent: no c
        assertEquals(-1, addon!!.continent)
        val p = PoiStore.pickRect(addon, wetlands().world(1437))
        assertEquals("add-on", p.src)
        assertEquals(0, p.rect!!.continent)
        assertEquals(-2100.0, p.rect!!.top, 0.0)
        assertEquals(-1, PoiStore.pickRect(addon, null).rect!!.continent)
    }

    @Test fun neitherIsNone() {
        val p = PoiStore.pickRect(null, null)
        assertEquals("none", p.src); assertNull(p.rect)
        // a degenerate harvested rect is no rect
        assertNull(PoiStore.pickRect(null, WorldMapModel.World(0, 10.0, 10.0, 10.0, 10.0)).rect)
    }

    @Test fun homesMapIsWiredToIt() {
        val src = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/MapView.kt").readText()
        val body = src.substring(src.indexOf("private fun adoptRect("), src.indexOf("private fun adoptRect(") + 2500)
        assertTrue("adoptRect asks pickRect with the map's harvested World", "PoiStore.pickRect(fromClient, harvested)" in body &&
            "worldOf?.invoke(mapId)" in body)
        assertTrue("one WCMAP rect line, only when it changes", "if (rectLine != rectSaid)" in body && "\"rect: from \${pick.src}" in body)
        val host = File(root, "companion/app/src/main/java/com/jrees/wowcompanion/CompanionHost.kt").readText()
        assertTrue("worldOf reads the Map room's model", "mapView.worldOf = { id -> worldMapRoom.model.world(id) }" in host)
    }
}
