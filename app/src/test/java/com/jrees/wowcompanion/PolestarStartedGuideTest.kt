package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Map.lua pg4 (the user, 2026-11-30: "When between polestar guides and I get into the level range of the next guied it should
 * automatically start tracking that guide"): a guide the add-on started between guides comes in pguide as `as` (its title) and `an`
 * (that start's stamp) for a short while; the one Polestar menu says "Started guide: X" once per start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PolestarStartedGuideTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun guide(asTitle: String? = null, an: Int? = null) = JSONObject().put("type", "pguide").put("v", "pg4").put("have", true)
        .put("gid", "forever/alliance/20-30/redridge").put("gs", 700).put("t", "Redridge").put("n", 25).put("s", 1).put("l", 1)
        .also { if (asTitle != null) it.put("as", asTitle) }.also { if (an != null) it.put("an", an) }

    @Test fun aStartedGuideIsSaidOncePerStart() {
        Settings.init(app)
        Settings.polestarGuide = PolestarGuide.ON
        val q = QuestsView(app, { null }, { })
        val said = ArrayList<String>()
        q.psMenu.note = { said.add(it) }
        q.onPolestarDoc(guide())
        assertEquals("no start: nothing said", emptyList<String>(), said)
        q.onPolestarDoc(guide("Redridge", 1234))
        assertEquals(listOf("Started guide: Redridge"), said)
        q.onPolestarDoc(guide("Redridge", 1234))
        q.onPolestarDoc(guide())
        assertEquals("the same start (its resends, then gone): said once", listOf("Started guide: Redridge"), said)
        q.onPolestarDoc(guide("Duskwood", 5678))
        assertEquals(listOf("Started guide: Redridge", "Started guide: Duskwood"), said)
        assertEquals("Redridge", PolestarTab.Guide.parse(guide("Redridge", 1234))!!.startedTitle)
    }
}
