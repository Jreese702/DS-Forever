package com.jrees.wowcompanion

import com.jrees.wowcompanion.HomeLayout.XDock as X
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MORE BARS (issue 653), resumed: the "no room" note outside Edit Home. Bar 1 says nothing about room outside Edit Home (it falls back
 * or slides away), so a placed More bar Home cannot lay - on ANY tab - is named on Settings' More bars line instead of its help.
 */
class MoreCastBarsNoRoomTest {
    private val S = HomeLayoutSolver

    @Test fun theSettingsLine() {
        assertEquals(HomeWidgetMenus.MORE_BARS_HELP, HomeWidgetMenus.moreBarsLine(true, emptySet()))
        assertEquals(HomeWidgetMenus.MORE_BARS_NOTE, HomeWidgetMenus.moreBarsLine(false, setOf(2)))
        assertEquals("Bar 2 has no room on Home. Move it in Edit Home.", HomeWidgetMenus.moreBarsLine(true, setOf(2)))
        assertEquals("Bar 3 has no room on Home. Move it in Edit Home.", HomeWidgetMenus.moreBarsLine(true, setOf(3)))
        assertEquals("Bars 2 and 3 have no room on Home. Move them in Edit Home.", HomeWidgetMenus.moreBarsLine(true, setOf(3, 2)))
        assertEquals("bar 1 is never a More bar", HomeWidgetMenus.MORE_BARS_HELP, HomeWidgetMenus.moreBarsLine(true, setOf(1)))
    }

    /** a short page with bars 1-3 crowding one column: some More bar finds no room there (the solver's own answer) */
    private fun crowded(): Pair<HomeLayout, HomeLayoutSolver.State>? {
        for (h in listOf(700f, 600f, 520f, 450f, 400f)) for (d in listOf(X.UNDER_CHAT, X.ABOVE_CHAT, X.ACROSS, X.ACROSS_TOP)) {
            val l = HomeLayout(cast = HomeLayout.CastDock.UNDER_CHAT, card = HomeLayout.CardDock.ABOVE_CHAT)
                .copy(moreBars = 2, cast2 = d, cast3 = d)
            val s = HomeLayoutSolver.State(h = h, card = true, cardH = 118.75f)
            if (S.places(l, s).xUnlaid.isNotEmpty()) return l to s
        }
        return null
    }

    @Test fun aBarWithNoRoomOnAnyTabIsNamed() {
        val (l, s) = crowded() ?: run { assertNotNull("a crowded page exists", null); return }
        val unlaid = S.places(l, s).xUnlaid
        assertTrue(S.xNoRoom(l, s).containsAll(unlaid))
        // More bars None: nothing, whatever is placed
        assertTrue(S.xNoRoom(l.copy(moreBars = 0), s).isEmpty())
        // the bars taken off every tab: nothing
        val off = l.copy(cast2 = X.OFF, cast3 = X.OFF)
        assertTrue(S.xNoRoom(off, s).isEmpty())
        // the same places on the In combat tab alone: named from that tab (the takeover's page), the Out of combat tab has none
        val combat = off.onTab(HomeTab.COMBAT) { it.withXdock(2, l.cast2).withXdock(3, l.cast3) }
        val want = S.places(combat.forTab(HomeTab.COMBAT), s.copy(takeover = true)).xUnlaid
        assertEquals(want, S.xNoRoom(combat, s))
        assertTrue(S.places(combat.forTab(HomeTab.OUT), s).xUnlaid.isEmpty())
    }

    @Test fun aRoomyPageNamesNothing() {
        for (d in X.values()) {
            val l = HomeLayout(cast = HomeLayout.CastDock.UNDER_CHAT).withMoreBars(1).onTab(HomeTab.OUT) { it.withXdock(2, d) }
            assertTrue("$d", S.xNoRoom(l, HomeLayoutSolver.State()).isEmpty())
        }
    }

    private fun docFile(name: String): File = listOf(File(name), File("../$name"), File("../../$name")).firstOrNull { it.isFile } ?: File(name)

    @Test fun theNotesAreInSpanishAndFrench() {
        for (lang in listOf("es", "fr")) {
            val plain = JSONObject(docFile("companion/app/src/main/assets/companion/i18n/$lang.json").readText()).getJSONObject("plain")
            for (w in HomeWidgetMenus.X_NO_ROOM_WORDS.values) assertTrue("$lang: $w", plain.optString(w, "").let { it.isNotEmpty() && it != w })
        }
    }
}
