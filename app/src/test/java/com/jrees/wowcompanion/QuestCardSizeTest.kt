package com.jrees.wowcompanion

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * r1556, HOME'S QUEST CARD'S THREE SIZES (the user, 2026-12-02: "I HATE that I cant minimioze the quests like I used to, give me a 3rd
 * option to make it be able to only show the quest name"; the pick "Tap cycles all 3"): full -> the name and its one line -> the name
 * only -> full; the old boolean fold read as the one line size; the edit menus' three words; Reset clears both keys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuestCardSizeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    /** the prefs HomeSettings holds (init keeps the first test's: write the very file it reads) */
    private fun prefs(): SharedPreferences =
        HomeSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.get(null) as SharedPreferences

    @Before fun fresh() {
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app)
        prefs().edit().clear().commit()
    }

    @Test fun aTapCyclesAllThree() {
        assertEquals(QuestCardSize.LINE, QuestCardSize.FULL.next())
        assertEquals(QuestCardSize.NAME, QuestCardSize.LINE.next())
        assertEquals(QuestCardSize.FULL, QuestCardSize.NAME.next())
        // the kit's flags: full = every line, one line = collapsed keeping its line, name = the title row only
        assertFalse(QuestCardSize.FULL.collapsed)
        assertTrue(QuestCardSize.LINE.collapsed && QuestCardSize.LINE.keepLine)
        assertTrue(QuestCardSize.NAME.collapsed && !QuestCardSize.NAME.keepLine)
        // through the setting, as the card's tap steps it
        assertEquals(QuestCardSize.FULL, HomeSettings.questSize)
        val seen = ArrayList<QuestCardSize>()
        repeat(4) { HomeSettings.questSize = HomeSettings.questSize.next(); seen.add(HomeSettings.questSize) }
        assertEquals(listOf(QuestCardSize.LINE, QuestCardSize.NAME, QuestCardSize.FULL, QuestCardSize.LINE), seen)
    }

    @Test fun theOldFoldReadsAsTheOneLineSize() {
        assertEquals(QuestCardSize.FULL, QuestCardSize.stored(null, false))
        assertEquals(QuestCardSize.LINE, QuestCardSize.stored(null, true))
        assertEquals(QuestCardSize.NAME, QuestCardSize.stored("NAME", true))
        assertEquals("a word it does not know: the old fold", QuestCardSize.LINE, QuestCardSize.stored("HUGE", true))
        // an install that folded the card under the boolean (b124 - 1555) comes up on the one line size, unfolded on full
        prefs().edit().putBoolean(HomeSettings.KEY_QUEST_MIN, true).commit()
        assertEquals(QuestCardSize.LINE, HomeSettings.questSize)
        prefs().edit().putBoolean(HomeSettings.KEY_QUEST_MIN, false).commit()
        assertEquals(QuestCardSize.FULL, HomeSettings.questSize)
        // written: the size, and the old fold beside it for an older build (name = folded)
        HomeSettings.questSize = QuestCardSize.NAME
        assertEquals("NAME", prefs().getString(HomeSettings.KEY_QUEST_SIZE, null))
        assertTrue(prefs().getBoolean(HomeSettings.KEY_QUEST_MIN, false))
        HomeSettings.questSize = QuestCardSize.FULL
        assertFalse(prefs().getBoolean(HomeSettings.KEY_QUEST_MIN, true))
        // once a size is stored the old key no longer decides
        prefs().edit().putBoolean(HomeSettings.KEY_QUEST_MIN, true).commit()
        assertEquals(QuestCardSize.FULL, HomeSettings.questSize)
    }

    @Test fun theBoxsEaseDrawsTheBiggerLookUntilItLands() {
        val line = 100f; val name = 60f
        assertEquals(QuestCardSize.FULL, QuestCardSize.FULL.look(60f, line, name))
        // one line: full while still shrinking from full, its own look once landed (or growing from the name)
        assertEquals(QuestCardSize.FULL, QuestCardSize.LINE.look(140f, line, name))
        assertEquals(QuestCardSize.LINE, QuestCardSize.LINE.look(100f, line, name))
        assertEquals(QuestCardSize.LINE, QuestCardSize.LINE.look(70f, line, name))
        // name: the one line look fading while the box eases down to the title row; the title row ALONE once it lands (no ghost line)
        assertEquals(QuestCardSize.LINE, QuestCardSize.NAME.look(90f, line, name))
        assertEquals(QuestCardSize.NAME, QuestCardSize.NAME.look(60f, line, name))
        assertEquals(QuestCardSize.NAME, QuestCardSize.NAME.look(60.4f, line, name))
        assertEquals(QuestCardSize.FULL, QuestCardSize.NAME.look(130f, line, name))
    }

    @Test fun theKitsHeightsStepDown() {
        val q = UiKit.QuestCard("Wolves Across the Border", 6, android.graphics.Color.WHITE,
            listOf("Den burned: 0/1" to false, "Torch lit: 0/1" to false), number = 1)
        val s = UiKit.CARD_HOME_SCALE
        val h = QuestCardSize.values().map { UiKit.questCardHeight(q, s, collapsed = it.collapsed, keepLine = it.keepLine) }
        assertTrue("full > one line > name ($h)", h[0] > h[1] && h[1] > h[2])
        assertEquals((UiKit.CARD_PAD * 2f + UiKit.CARD_TITLE) * s, h[2], 0.01f)
    }

    @Test fun theEditMenusOfferTheThreeSizes() {
        val v = HomeWidgetMenus.Values(cardSize = QuestCardSize.NAME)
        val l = HomeSettings.layout
        for (stop in listOf(EditStop.MAP, EditStop.QUEST)) {
            val row = HomeWidgetMenus.rows(stop, l, v).single { it.key == HomeEditModel.K_FOLD }
            assertEquals(listOf("Full", "One line", "Name"), row.words)
            assertEquals("the lit word is the size", QuestCardSize.NAME.ordinal, row.picked)
        }
        // a press: a word picks its size; -1 (Y on the card, as its tap) steps it
        assertEquals(QuestCardSize.LINE, HomeEditModel.foldPress(QuestCardSize.FULL, 1))
        assertEquals(QuestCardSize.NAME, HomeEditModel.foldPress(QuestCardSize.FULL, 2))
        assertEquals(QuestCardSize.FULL, HomeEditModel.foldPress(QuestCardSize.NAME, 0))
        assertEquals(QuestCardSize.NAME, HomeEditModel.foldPress(QuestCardSize.LINE, -1))
        assertEquals(QuestCardSize.FULL, HomeEditModel.foldPress(QuestCardSize.NAME, -1))
        assertEquals("an unknown word changes nothing", QuestCardSize.LINE, HomeEditModel.foldPress(QuestCardSize.LINE, 7))
    }

    @Test fun resetPutsTheCardBackToFull() {
        for (k in listOf(HomeSettings.KEY_QUEST_SIZE, HomeSettings.KEY_QUEST_MIN)) {
            val r = ResetPlan.ruleOf("home", k)
            assertEquals("$k is one of Home's layouts", ResetPlan.Kind.LAYOUTS, r?.kind)
        }
        val gone = ResetPlan.prefKeys("home", setOf(HomeSettings.KEY_QUEST_SIZE, HomeSettings.KEY_QUEST_MIN, "unrelated"),
            setOf(ResetPlan.Kind.LAYOUTS), null, true)
        assertTrue("both keys cleared by a layouts reset ($gone)", HomeSettings.KEY_QUEST_SIZE in gone && HomeSettings.KEY_QUEST_MIN in gone)
        // cleared: the card is full again
        HomeSettings.questSize = QuestCardSize.NAME
        prefs().edit().apply { for (k in gone) remove(k) }.commit()
        assertEquals(QuestCardSize.FULL, HomeSettings.questSize)
    }
}
