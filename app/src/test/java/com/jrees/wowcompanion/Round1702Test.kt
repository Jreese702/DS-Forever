package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** issues 763 (a bag item's second tap row) and 761 (the map's coordinates): the pure parts */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Round1702Test {
    @Test fun aBagItemsSecondRow() {
        assertEquals("ipick" to 12, InteractRows.second(JSONObject().put("xr", "ipick").put("xc", 12)))
        assertEquals("isell" to 0, InteractRows.second(JSONObject().put("xr", "isell").put("xc", 0)))
        assertNull("none said", InteractRows.second(JSONObject().put("slot", 3)))
        assertNull("a row we do not know", InteractRows.second(JSONObject().put("xr", "idlg").put("xc", 1)))
        assertNull("past the row", InteractRows.second(JSONObject().put("xr", "ipick").put("xc", 40)))
    }

    /** issue 153: the start screen's pop-up squeezed to a sliver kept the main thread in the border's tile loop for 5 s and more */
    @Test(timeout = 20_000) fun aNearlyFlatBoxDrawsNoBorder() {
        val tile = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        val f = UiKit::class.java.getDeclaredMethod("tiles", String::class.java)
        org.junit.Assert.assertNotNull(f)
        var n = 0
        val c = object : android.graphics.Canvas(android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)) {
            override fun drawBitmap(b: android.graphics.Bitmap, src: android.graphics.Rect?, dst: android.graphics.RectF, p: android.graphics.Paint?) { n++ }
        }
        val cache = UiKit::class.java.declaredFields.first { Map::class.java.isAssignableFrom(it.type) && it.name.contains("tile", true) }.apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") (cache.get(UiKit) as MutableMap<Any, Any?>)["border_gold"] = Array(8) { tile }
        for (h in listOf(0f, 0.00001f, 0.01f, 1.9f)) UiKit.border(c, android.graphics.RectF(100f, 50f, 1100f, 50f + h))
        assertEquals("nothing drawn", 0, n)
        UiKit.border(c, android.graphics.RectF(100f, 50f, 1100f, 350f))
        org.junit.Assert.assertTrue("a real box has its border: $n", n in 20..200)
        @Suppress("UNCHECKED_CAST") (cache.get(UiKit) as MutableMap<Any, Any?>).remove("border_gold")
    }

    @Test fun coordinatesAsPlayersWriteThem() {
        assertEquals("52.2, 32.0", MapCoords.words(0.522f, 0.3197f))
        assertNull(MapCoords.words(Float.NaN, 0.5f)); assertNull(MapCoords.words(1.2f, 0.5f)); assertNull("not said", MapCoords.words(0f, 0f))
    }
}
