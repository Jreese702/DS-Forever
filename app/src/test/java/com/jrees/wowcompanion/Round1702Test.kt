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

    @Test fun coordinatesAsPlayersWriteThem() {
        assertEquals("52.2, 32.0", MapCoords.words(0.522f, 0.3197f))
        assertNull(MapCoords.words(Float.NaN, 0.5f)); assertNull(MapCoords.words(1.2f, 0.5f)); assertNull("not said", MapCoords.words(0f, 0f))
    }
}
