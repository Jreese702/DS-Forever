package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Polestar (the user, 2026-10-17), now a third-party add-on of the registry (Map's word, 1.0.9): pinned (v0.5.1 since 2026-12-25, test 1701; v0.5.0.3 from 2026-12-21, test 1690; v0.5.0.2 from 2026-12-15, test 1673; v0.4.5.2 from 2026-12-13, test 1665; v0.4.4.2 from 2026-12-03, test 1573; v0.4.3.1 from 2026-11-27; its
 * size and sha256), its package's folders, switched by Map's "Quest tracking"; the SHA256SUMS reader stays DependencyAddons' own
 */
class DependencyPolestarTest {
    private val pole = ThirdPartyAddons.POLESTAR

    @Test fun pinnedTheZipNotTheRecorder() {
        assertEquals("Polestar-0.5.1.zip", pole.core.asset)
        assertEquals(78_527_894L, pole.core.bytes)
        assertTrue(pole.core.sha256.matches(Regex("[0-9a-f]{64}")))
        // 0.5.1's 25 add-on folders, as 0.5.0.2's (0.4.5.2's 27 less Arcade, now its own release, and GroupFinder, folded into Polestar),
        // Polestar first (its main one); the recorder is never among them
        assertEquals(25, pole.core.folders.size)
        assertTrue("Polestar_FreeMode" in pole.core.folders)
        assertTrue(listOf("Polestar_GroundTrail", "Polestar_Language", "Polestar_trTR").all { it in pole.core.folders })
        assertTrue(listOf("Polestar_Arcade", "Polestar_GroupFinder").none { it in pole.core.folders })
        assertEquals(listOf("Polestar", "Polestar_Nav"), pole.core.folders.take(2))
        assertTrue(pole.core.folders.none { it.contains("Recorder") })
        // 0.2's per-language guide and name packs, and 0.4.5.2's GroupFinder, go to the backup when 0.5 moves in; Arcade (now its
        // own release) stays where it is (the owner, 2026-12-15)
        assertEquals(19, pole.core.former.size)
        assertTrue("Polestar_GroupFinder" in pole.core.former && "Polestar_Arcade" !in pole.core.former)
        assertEquals(listOf("Polestar_Arcade"), pole.core.kept)
        assertTrue(pole.core.former.none { it in pole.core.folders })
        assertTrue(pole.modules.isEmpty() && pole.inUse != null)
        assertTrue(DependencyAddons.DEPS.none { it.folder == "Polestar" })        // one path in, never two
    }

    @Test fun theChecksumLine() {
        val a = "a".repeat(64); val b = "B".repeat(64)
        val sums = "$a  Polestar_Recorder-1.4.2.zip\n$b *Polestar-1.4.2.zip\n"
        assertEquals("b".repeat(64), DependencyAddons.sumFor(sums, "Polestar-1.4.2.zip"))
        assertNull(DependencyAddons.sumFor(sums, "Polestar-9.zip"))
    }

    @Test fun wantedOnlyWhenChosen() {
        // no settings (a fresh install, not asked yet): QuestieDB, and Polestar fetched ahead but not wanted in AddOns
        assertTrue(DependencyAddons.wanted(DependencyAddons.DEPS.first { it.folder == "QuestieDB" }))
        assertFalse(ThirdPartyAddons.coreWanted(pole))
        assertTrue(ThirdPartyAddons.prefetch(pole, "core"))
    }

    /** the user, 2026-11-12: Polestar in the base install (its own pinned official release, never in the APK), QuestTrail no longer a
     *  Quest tracking add-on (no "in use", no options mirror) */
    @Test fun polestarIsABaseAddOnQuestTrailIsRetired() {
        assertTrue(pole.base)
        assertEquals("fitzforge/polestar", pole.repo)
        assertEquals("GPL-3.0-only", pole.license)
        assertTrue(ThirdPartyAddons.ALL.filter { it.base } == listOf(pole))
        val qt = ThirdPartyAddons.QUESTTRAIL
        assertNull(qt.inUse); assertNull(qt.usedIn); assertNull(qt.settings); assertFalse(qt.base)
        assertTrue(qt in ThirdPartyAddons.ALL)                                  // an installed copy can still go out by its Uninstall
    }
    /** pg1 (the Polestar tab, design_polestar A3: "Engine is internal, not a documented API"): Map.lua's WC.pg calls Polestar's private
     *  Engine / Guides, checked name by name against the pinned v0.5.1 source by tools/test_polestar_tab.py's pin guard (run on
     *  0.4.3.1, 2026-11-27, on 0.4.4.2, 2026-12-03, on 0.4.5.2, 2026-12-13, on 0.5.0.2, 2026-12-15, on 0.5.0.3, 2026-12-21, and on 0.5.1, 2026-12-25: none missing). A pin bump fails here first: re-run that guard on the new source (POLESTAR_SRC) before moving
     *  this line. Every package is also checked on the device before it goes in ([ThirdPartyAddons.POLESTAR_NEEDS]; PR 628 by divinesitcom) */
    @Test fun thePolestarTabsNamesAreGuardedAtThisPin() {
        assertEquals("re-run tools/test_polestar_tab.py's pin guard on the new Polestar, then update this pin", "0.5.1", pole.version)
        assertEquals("v0.5.1", pole.core.tag)
        // the device's own check carries the pin guard's names (Engine / Guides / ns / Compat) and Map.lua's Nav API
        val needs = pole.needs.map { it.what }.toSet()
        for (n in listOf("Engine.GetWaypoint", "Engine.Skip", "Engine.SetGuide", "Guides.GuideMatches", "ns.On", "ns.Set", "Compat.MapName",
                "Nav.GetRouteGeometry", "API.Navigate", "API.Cancel", "API.Active", "PLAYER_SKIPPED_STEP", "PolestarNavArrow", "autoAccept"))
            assertTrue(n, n in needs)
    }
}
